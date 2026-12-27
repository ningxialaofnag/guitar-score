#!/usr/bin/env python3
"""First real printed-observation producer for the local detector worker.

The adapter returns a strict LineResult 1.0 pitch-only result.  This module adds
only observations that have an independent, same-kind detector candidate:

* accidental: a v12-accepted ``accid_*`` raw row with its own detector score,
  its original whole-glyph box and a geometrically attached accepted note.
* glissando: a short solid straight slanted stroke proven from the normalized
  crop pixels between two noteheads (RFC-2026-015).  It is a pure printed mark:
  it never claims a guitar technique, string, fret or slide kind.  A stroke that
  exits/enters a system with only one notehead is emitted as an open ``start`` /
  ``stop`` fragment; page-level pairing is left to explicit evidence and
  unpaired fragments stay uncertainty, never a second mark.

It does not copy semantic event fields, guess a missing kind, or emit the other
seven observation kinds.  The other absent kinds remain explicitly absent until
their same-kind producers exist (Q-01 O-01..O-04).  Raw detector classes are
not calibrated truth: known detector errors are not repaired here.
"""
from __future__ import annotations

import importlib.util
import json
import math
import sys
from pathlib import Path
from typing import Any


LINE_RESULT_10 = "recognition.line_result/1.0"
LINE_RESULT_11 = "recognition.line_result/1.1"
ACCIDENTAL_CLASS_TO_GLYPH = {
    "accid_sharp": "sharp",
    "accid_flat": "flat",
    "accid_natural": "natural",
    "accid_dsharp": "double_sharp",
}
_GLYPHS = set(ACCIDENTAL_CLASS_TO_GLYPH.values()) | {"double_flat"}


class ProducerError(Exception):
    """Typed producer failure; the worker maps it to OUTPUT_INVALID."""


def _finite_number(value: Any, label: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ProducerError(f"{label} must be a number")
    out = float(value)
    if not math.isfinite(out):
        raise ProducerError(f"{label} must be finite")
    return out


def _round6(value: float) -> float:
    return round(value, 6)


def _valid_box(raw: Any) -> list[float] | None:
    if not isinstance(raw, list) or len(raw) != 4:
        return None
    try:
        x0, y0, x1, y1 = (_finite_number(v, "bbox") for v in raw)
    except ProducerError:
        return None
    if x1 <= x0 or y1 <= y0:
        return None
    return [x0, y0, x1, y1]


def map_raw_accidental_class(cls: Any) -> str | None:
    """Map only explicit raw detector classes; never infer a glyph."""
    return ACCIDENTAL_CLASS_TO_GLYPH.get(cls) if isinstance(cls, str) else None


def assemble_observations(
    line_result: dict[str, Any],
    candidates: list[dict[str, Any]],
    bars: list[float],
    width: float,
    height: float,
    spacing_px: float,
    glissando_findings: dict[str, Any] | None = None,
    tenuto_findings: dict[str, Any] | None = None,
) -> dict[str, Any]:
    """Add accidental observations to a pitch-only 1.0 result.

    ``candidates`` must already have been accepted for the accidental class by
    the existing detector path.  Each item carries ``glyph``, the same-kind
    ``confidence`` and its original ``bbox_px``.  Attachment mirrors v12's
    geometry: a note to the right of the glyph, before the next barline, within
    5 staff spaces horizontally and 0.9 spaces vertically.  Among the earliest
    note column, the vertically nearest note is the referenced event.
    """
    if line_result.get("schema_version") != LINE_RESULT_10:
        raise ProducerError("observation producer requires LineResult 1.0 input")
    if not math.isfinite(width) or width <= 0 or not math.isfinite(height) or height <= 0:
        raise ProducerError("detector dimensions must be positive finite")
    if not math.isfinite(spacing_px) or spacing_px <= 0:
        raise ProducerError("staff spacing must be positive finite")
    bar_values = sorted({float(b) for b in bars if math.isfinite(float(b))})

    events: list[dict[str, Any]] = []
    for measure in line_result.get("measures", []):
        for event in measure.get("events", []):
            if event.get("kind") != "note":
                continue
            box = _valid_box(event.get("bbox"))
            eid = event.get("id")
            if box is None or not isinstance(eid, str) or not eid:
                continue
            x = (box[0] + box[2]) * 0.5 * width
            y = (box[1] + box[3]) * 0.5 * height
            events.append({"id": eid, "x": x, "y": y})

    prepared: list[dict[str, Any]] = []
    for candidate in candidates:
        glyph = candidate.get("glyph")
        if glyph not in _GLYPHS:
            raise ProducerError(f"unsupported accidental glyph {glyph!r}")
        conf = _finite_number(candidate.get("confidence"), "confidence")
        if conf < 0.0 or conf > 1.0:
            raise ProducerError("confidence outside [0,1]")
        box = _valid_box(candidate.get("bbox_px"))
        if box is None or box[0] < 0 or box[1] < 0 or box[2] > width or box[3] > height:
            continue
        prepared.append({"glyph": glyph, "confidence": conf, "bbox": box})

    prepared.sort(key=lambda c: (c["glyph"], c["bbox"][0], c["bbox"][1], c["bbox"][2], c["bbox"][3], c["confidence"]))
    observations: list[dict[str, Any]] = []
    for candidate in prepared:
        x0, y0, x1, y1 = candidate["bbox"]
        ax, ay = (x0 + x1) * 0.5, (y0 + y1) * 0.5
        end = min((bar for bar in bar_values if bar > ax + 2.0), default=float("inf"))
        attached = [
            event for event in events
            if ax + 0.5 < event["x"] < end
            and event["x"] - ax <= 5.0 * spacing_px
            and abs(event["y"] - ay) <= 0.9 * spacing_px
        ]
        if not attached:
            continue
        first_x = min(event["x"] for event in attached)
        at_first_column = [event for event in attached if event["x"] <= first_x + 1.0]
        target = min(at_first_column, key=lambda event: (abs(event["y"] - ay), event["x"], event["id"]))
        normalized = [_round6(v) for v in (x0 / width, y0 / height, x1 / width, y1 / height)]
        if not all(0.0 <= v <= 1.0 for v in normalized):
            continue
        observations.append({
            "id": f"obs-accidental-{len(observations) + 1:03d}",
            "kind": "accidental",
            "bbox": normalized,
            "confidence": candidate["confidence"],
            "event_ids": [target["id"]],
            "glyph": candidate["glyph"],
        })

    if glissando_findings:
        for item in glissando_findings.get("observations", []):
            observations.append(item)

    out = dict(line_result)
    out["schema_version"] = LINE_RESULT_11
    out["observations"] = observations
    added_uncertainties: list[dict[str, Any]] = []
    if glissando_findings and glissando_findings.get("uncertainties"):
        added_uncertainties.extend(glissando_findings["uncertainties"])
    if tenuto_findings and tenuto_findings.get("uncertainties"):
        added_uncertainties.extend(tenuto_findings["uncertainties"])
    if added_uncertainties:
        out["uncertainties"] = list(line_result.get("uncertainties") or []) + added_uncertainties
    return out


def apply_tenuto_annotations(
    line_result: dict[str, Any],
    annotations: list[dict[str, Any]],
) -> dict[str, Any]:
    """Return a copy of line_result with proven tenuto tokens added to events.

    Only events named by a unique geometric annotation are copied; every other
    object keeps its previous shape.  Existing articulations are preserved and
    the token is never duplicated.  The input payload is not mutated.
    """
    if not annotations:
        return line_result
    by_event: dict[str, list[dict[str, Any]]] = {}
    for item in annotations:
        event_id = item.get("event_id")
        if isinstance(event_id, str) and event_id:
            by_event.setdefault(event_id, []).append(item)
    if not by_event:
        return line_result
    measures_out: list[Any] = []
    changed = False
    for measure in line_result.get("measures", []) or []:
        if not isinstance(measure, dict):
            measures_out.append(measure)
            continue
        events_out: list[Any] = []
        for event in measure.get("events", []) or []:
            if not isinstance(event, dict) or event.get("id") not in by_event:
                events_out.append(event)
                continue
            existing = event.get("articulations")
            if existing is None:
                values: list[str] = []
            elif isinstance(existing, list):
                values = [str(v) for v in existing]
            else:
                values = []
            for annotation in by_event.get(str(event.get("id")), []):
                value = annotation.get("value")
                if isinstance(value, str) and value and value not in values:
                    values.append(value)
            copied = dict(event)
            copied["articulations"] = values
            events_out.append(copied)
            changed = True
        if events_out != list(measure.get("events", []) or []):
            copied_measure = dict(measure)
            copied_measure["events"] = events_out
            measures_out.append(copied_measure)
        else:
            measures_out.append(measure)
    if not changed:
        return line_result
    out = dict(line_result)
    out["measures"] = measures_out
    return out


def _line_fit(pts: Any) -> tuple[float, float, Any, Any] | None:
    import numpy as np

    mean = pts.mean(0)
    cov = np.cov((pts - mean).T)
    evals, evecs = np.linalg.eigh(cov)
    v = evecs[:, 1]
    if v[0] < 0:
        v = -v
    if abs(v[0]) < 1e-6:
        return None
    slope = float(v[1] / v[0])
    nx, ny = -v[1], v[0]
    resid = (pts - mean) @ np.array([nx, ny])
    rms = float(np.sqrt(np.mean(resid ** 2)))
    return slope, rms, mean, v


def _sagitta(pts: Any, mean: Any, v: Any) -> float:
    import numpy as np

    tt = (pts - mean) @ v
    rp = (pts - mean) @ np.array([-v[1], v[0]])
    span = float(tt.max() - tt.min())
    if span <= 1e-6:
        return 99.0
    try:
        coef = np.polyfit(tt, rp, 2)
        return float(abs(coef[0]) * span * span / 4.0)
    except Exception:
        return 99.0



def _centre_chord_support(
    mask: Any,
    left_box: tuple[float, float, float, float],
    right_box: tuple[float, float, float, float],
    spacing: float,
) -> float | None:
    """Return the chord slope when ink fills the straight chord in the gap.

    Short printed slide strokes are often cut by the notehead masks into a
    small remnant whose principal-line slope and sagitta are biased by the
    leftover glyph and ledger pixels.  A printed glissando runs from one
    notehead centre to the next, so its straight centre-to-centre chord is
    inked all over the gap between the two boxes.  A bowed slur/tie leaves that
    chord empty and a horizontal rule (ledger line/beam) crosses it only
    partly.  Pure pixel geometry; returns None on any ambiguity.  ``mask`` is
    the already-cleaned 0/1 ink mask.
    """
    import numpy as np

    lx, ly = (left_box[0] + left_box[2]) / 2.0, (left_box[1] + left_box[3]) / 2.0
    rx, ry = (right_box[0] + right_box[2]) / 2.0, (right_box[1] + right_box[3]) / 2.0
    dx, dy = rx - lx, ry - ly
    if abs(dx) < 1e-6:
        return None
    slope = dy / dx
    if abs(slope) < 0.10 or abs(slope) > 2.3:
        return None
    sample_count = max(2, int(abs(dx) * 2))
    samples: list[tuple[float, float]] = []
    for i in range(sample_count + 1):
        t = i / sample_count
        x = lx + dx * t
        y = ly + dy * t
        if (left_box[0] - 1.0 <= x <= left_box[2] + 1.0
                and left_box[1] - 1.0 <= y <= left_box[3] + 1.0):
            continue
        if (right_box[0] - 1.0 <= x <= right_box[2] + 1.0
                and right_box[1] - 1.0 <= y <= right_box[3] + 1.0):
            continue
        samples.append((x, y))
    if len(samples) < 6:
        return None
    ink_y, ink_x = np.where(mask > 0)
    if len(ink_x) == 0:
        return None
    radius = max(1.0, 0.07 * spacing)
    radius_sq = radius * radius
    hits = 0
    for x, y in samples:
        if ((ink_x - x) ** 2 + (ink_y - y) ** 2).min() <= radius_sq:
            hits += 1
    if hits / len(samples) < 0.60:
        return None
    return slope


def _flat_horizontal_rule(
    mask: Any, x: int, y: int, w: int, h: int, spacing: float,
) -> bool:
    """True when a horizontal opening component is a flat, thin printed rule.

    A beam/ledger/staff fragment has constant top and bottom ink rows along
    its horizontal run.  A shallow slanted wedge (glissando or slur remnant)
    also yields long row runs after the opening, but its ink boundaries drift
    by more than one pixel across the run, so it is not a horizontal rule.
    """
    import numpy as np

    height = mask.shape[0]
    top_lo = top_hi = bottom_lo = bottom_hi = None
    thickness: list[int] = []
    for cx in range(x, x + w):
        lo = max(0, y - 1)
        hi = min(height, y + h + 1)
        column = mask[:, cx]
        rows = np.flatnonzero(column[lo:hi])
        if rows.size == 0:
            continue
        top = int(rows.min()) + lo
        bottom = int(rows.max()) + lo
        while top > 0 and column[top - 1]:
            top -= 1
        while bottom + 1 < height and column[bottom + 1]:
            bottom += 1
        if top_hi is None:
            top_lo = top_hi = top
            bottom_lo = bottom_hi = bottom
        else:
            top_lo = min(top_lo, top)
            top_hi = max(top_hi, top)
            bottom_lo = min(bottom_lo, bottom)
            bottom_hi = max(bottom_hi, bottom)
        if top_hi - top_lo > 1 or bottom_hi - bottom_lo > 1:
            return False
        thickness.append(bottom - top + 1)
    if len(thickness) < max(2, int(w * 0.5)):
        return False
    return float(np.median(thickness)) <= max(3.0, 0.30 * spacing)


def _long_rule_mask(mask: Any, spacing: float) -> Any:
    """Return the boolean pixels of long axis-aligned thin printed rules.

    Vertical rules (stems/barlines) use the 2.2-spacing opening.  Horizontal
    rules (beams/ledger fragments) use the 1.3-spacing opening but must also
    be flat and thin across their whole run: that opening alone also selects
    row-runs inside shallow slanted glissando wedges, and deleting those
    regresses existing printed slides.  The caller passes the mask AFTER the
    event glyph boxes were cleared, so glyph-derived horizontal runs cannot
    bridge into a rule either.
    """
    import cv2
    import numpy as np

    rule = np.zeros(mask.shape, dtype=bool)
    vertical_kernel = max(1, int(round(2.2 * spacing)))
    vertical = cv2.morphologyEx(
        mask, cv2.MORPH_OPEN,
        cv2.getStructuringElement(cv2.MORPH_RECT, (1, vertical_kernel)),
    )
    if vertical.any():
        ext = vertical.astype(bool).copy()
        ext[:, 1:] |= vertical[:, :-1].astype(bool)
        ext[:, :-1] |= vertical[:, 1:].astype(bool)
        rule |= ext
    horizontal_kernel = max(1, int(round(1.3 * spacing)))
    horizontal = cv2.morphologyEx(
        mask, cv2.MORPH_OPEN,
        cv2.getStructuringElement(cv2.MORPH_RECT, (horizontal_kernel, 1)),
    )
    if horizontal.any():
        n, labels, stats, _ = cv2.connectedComponentsWithStats(horizontal, 8)
        max_height = max(2, int(round(0.25 * spacing)))
        keep = np.zeros(mask.shape, dtype=np.uint8)
        for i in range(1, n):
            x, y, w, h = (int(v) for v in stats[i, :4])
            if h > max_height:
                continue
            if _flat_horizontal_rule(mask, x, y, w, h, spacing):
                keep[labels == i] = 1
        if keep.any():
            ext = keep.astype(bool).copy()
            ext[1:] |= keep[:-1].astype(bool)
            ext[:-1] |= keep[1:].astype(bool)
            rule |= ext
    return rule


def detect_glissando_observations(
    line_result: dict[str, Any],
    image_path: Path,
    width: float,
    height: float,
    spacing_px: float,
) -> dict[str, Any]:
    """Detect solid straight slanted glissando/slide strokes from crop pixels.

    The rule is geometric and independent of page, system or truth coordinates:
    full-width staff rows and all event glyph boxes are removed first, then
    long vertical rules and flat thin horizontal rules; remaining connected
    components are fitted with a principal line and only thin, straight,
    slanted fragments are kept.  A completed mark must attach to two different
    notehead columns; an open fragment must attach to the last (``start``) or
    first (``stop``) notehead column of the line.  Curved slur/tie arcs are
    rejected by a quadratic sagitta test and by these attachment rules.
    Ambiguous strokes are omitted.
    """
    result: dict[str, Any] = {"observations": [], "uncertainties": []}
    try:
        import cv2
        import numpy as np
    except ImportError:
        return result
    if not (math.isfinite(width) and width > 0 and math.isfinite(height) and height > 0):
        return result
    if not (math.isfinite(spacing_px) and spacing_px > 0):
        return result
    try:
        image = cv2.imread(str(image_path), cv2.IMREAD_GRAYSCALE)
    except Exception:
        return result
    if image is None:
        return result
    image_height, image_width = image.shape[:2]
    if image_width <= 0 or image_height <= 0:
        return result
    spacing = spacing_px * image_width / float(width)
    if spacing <= 0:
        return result
    mask = (image < 180).astype(np.uint8)
    # Remove the five full-width staff rows and their 1px anti-aliased fringe.
    coverage = mask.sum(1) / float(image_width)
    staff_rows = coverage >= 0.5
    if staff_rows.any():
        ext = staff_rows.copy()
        ext[1:] |= staff_rows[:-1]
        ext[:-1] |= staff_rows[1:]
        mask[ext] = 0
    note_targets: list[tuple[float, float, float, float, str, bool, bool]] = []
    measure_of_event: dict[str, int | None] = {}
    for measure in line_result.get("measures", []) or []:
        for event in (measure.get("events") or []) if isinstance(measure, dict) else []:
            if not isinstance(event, dict):
                continue
            box = _valid_box(event.get("bbox"))
            if box is None:
                continue
            x0, y0, x1, y1 = (box[0] * image_width, box[1] * image_height,
                              box[2] * image_width, box[3] * image_height)
            if x1 <= x0 or y1 <= y0:
                continue
            # Every accepted event glyph is masked out BEFORE rule removal so
            # a stroke touching a notehead/rest is separated from it (including
            # grace slashes) and glyph ink cannot lengthen a rule run into it.
            cv2.rectangle(
                mask, (int(x0 - 1), int(y0 - 1)), (int(x1 + 1), int(y1 + 1)), 0, -1,
            )
            is_note = event.get("kind") == "note" and not event.get("rest")
            is_grace = bool(event.get("grace"))
            if is_note:
                note_targets.append((x0, y0, x1, y1, str(event.get("id") or ""), is_grace, bool(event.get("grace_slash"))))
                measure_of_event[str(event.get("id") or "")] = (
                    int(measure.get("number")) if isinstance(measure.get("number"), int) else None
                )
    rule_pixels = _long_rule_mask(mask, spacing)
    if rule_pixels.any():
        mask[rule_pixels] = 0
    n, labels, stats, _ = cv2.connectedComponentsWithStats(mask, 8)
    fragments: list[dict[str, Any]] = []
    for i in range(1, n):
        area = int(stats[i, cv2.CC_STAT_AREA])
        if area < 8:
            continue
        x, y, w, h = (int(v) for v in stats[i, :4])
        if w < 3:
            continue
        ys, xs = np.where(labels[y:y + h, x:x + w] == i)
        pts = np.stack([xs + x, ys + y], 1).astype(np.float64)
        fit0 = _line_fit(pts)
        if fit0 is None:
            continue
        slope, rms, mean, v = fit0
        length = w * math.sqrt(1.0 + slope * slope)
        thick = area / max(length, 1.0)
        if w < 0.3 * spacing:
            continue
        if abs(slope) < 0.05 or abs(slope) > 2.5:
            continue
        if thick > 0.7 * spacing or rms > 2.4:
            continue
        fragments.append({
            "pts": pts, "slope": slope, "rms": rms, "area": area,
            "x0": float(x), "y0": float(y), "x1": float(x + w), "y1": float(y + h),
            "mean": mean, "sag": _sagitta(pts, mean, v),
        })
    # Join collinear fragments cut by a removed staff row/stem/notehead.  The
    # allowed gap grows for shallow lines because a removed row cuts them over
    # a longer horizontal span.
    changed = True
    while changed and len(fragments) > 1:
        changed = False
        best: tuple[float, int, int, Any, float, float, float] | None = None
        for i in range(len(fragments)):
            for j in range(i + 1, len(fragments)):
                a, b = fragments[i], fragments[j]
                if abs(a["slope"] - b["slope"]) > 0.5:
                    continue
                d = a["mean"] - b["mean"]
                collinear = True
                for frag in (a, b):
                    vv = np.array([1.0, frag["slope"]])
                    vv /= np.linalg.norm(vv)
                    perp = abs(d[0] * (-vv[1]) + d[1] * vv[0])
                    if perp > max(3.0, 0.30 * spacing):
                        collinear = False
                        break
                if not collinear:
                    continue
                pa = np.vstack([a["pts"], b["pts"]])
                f = _line_fit(pa)
                if f is None:
                    continue
                slope, rms, mean, v = f
                if rms > 2.6:
                    continue
                tproj = float(d[0] * v[0] + d[1] * v[1])
                exta = (a["x1"] - a["x0"]) * abs(v[0])
                extb = (b["x1"] - b["x0"]) * abs(v[0])
                gap = abs(tproj) - (exta + extb) / 2.0
                gap_limit = min(
                    2.4 * spacing,
                    max(6.0, 0.7 * spacing, 5.5 / max(math.sin(math.atan(abs(slope))), 0.05)),
                )
                if gap > gap_limit:
                    continue
                if best is None or gap < best[0]:
                    best = (gap, i, j, pa, slope, rms, float(_sagitta(pa, mean, v)))
        if best is not None:
            _, i, j, pa, slope, rms, sag = best
            x0, x1 = float(pa[:, 0].min()), float(pa[:, 0].max() + 1)
            y0, y1 = float(pa[:, 1].min()), float(pa[:, 1].max() + 1)
            fragments[i] = {
                "pts": pa, "slope": slope, "rms": rms, "sag": sag, "area": len(pa),
                "x0": x0, "y0": y0, "x1": x1, "y1": y1, "mean": pa.mean(0),
            }
            fragments.pop(j)
            changed = True
    def distance_to_box(px: float, py: float, box: tuple[float, float, float, float]) -> float:
        x0, y0, x1, y1 = box
        dx = max(x0 - px, 0.0, px - x1)
        dy = max(y0 - py, 0.0, py - y1)
        return math.hypot(dx, dy)
    observations: list[dict[str, Any]] = []
    uncertainties: list[dict[str, Any]] = []
    for frag in fragments:
        area = len(frag["pts"])
        horiz = frag["x1"] - frag["x0"]
        slope = frag["slope"]
        length = horiz * math.sqrt(1.0 + slope * slope)
        thick = area / max(length, 1.0)
        geometry_ok = True
        if horiz < 0.30 * spacing or abs(slope) > 2.3:
            geometry_ok = False
        if abs(slope) < 0.10:
            geometry_ok = False
        if horiz < 1.2 * spacing and abs(slope) < 0.45:
            geometry_ok = False
        if horiz < 2.2 * spacing and abs(slope) < 0.18:
            geometry_ok = False
        if thick / spacing < 0.05 or thick / spacing > 0.40:
            geometry_ok = False
        if frag["rms"] > 2.4 or frag["sag"] > 2.5:
            geometry_ok = False
        cx = (frag["x0"] + frag["x1"]) / 2.0
        cy = (frag["y0"] + frag["y1"]) / 2.0
        xl = frag["x0"]
        yl = cy + slope * (xl - cx)
        xr = frag["x1"]
        yr = cy + slope * (xr - cx)
        def nearest(px: float, py: float) -> tuple[float, str, float, bool, tuple[float, float, float, float]] | None:
            best_target: tuple[float, str, float, bool, tuple[float, float, float, float]] | None = None
            for x0, y0, x1, y1, eid, is_grace, slash in note_targets:
                d = distance_to_box(px, py, (x0, y0, x1, y1))
                if best_target is None or d < best_target[0]:
                    best_target = (d, eid, (x0 + x1) / 2.0, is_grace, (x0, y0, x1, y1))
            return best_target
        left = nearest(xl, yl)
        right = nearest(xr, yr)
        if left is None or right is None:
            continue
        # grace notes (and their slashes) are never glissando endpoints.
        if left[3] or right[3]:
            continue
        if any(
            is_grace and abs((x0 + x1) / 2.0 - cx) <= 1.2 * spacing
            and abs((y0 + y1) / 2.0 - cy) <= 2.2 * spacing
            for x0, y0, x1, y1, _eid, is_grace, _slash in note_targets
        ):
            continue
        tolerance = 0.65 * spacing
        att_l = left[0] <= tolerance
        att_r = right[0] <= tolerance
        column_xs = [((x0 + x1) / 2.0) for x0, _y0, x1, _y1, _eid, _g, _s in note_targets]
        if not column_xs:
            continue
        min_col, max_col = min(column_xs), max(column_xs)
        attachment: str | None = None
        event_ids: list[str] = []
        if att_l and att_r and left[1] != right[1] and abs(left[2] - right[2]) > 0.8 * spacing:
            attachment = "complete"
            event_ids = [left[1], right[1]]
        elif att_l and not att_r and abs(left[2] - max_col) <= 1.2 * spacing and xr > left[2]:
            attachment = "start"
            event_ids = [left[1]]
        elif att_r and not att_l and abs(right[2] - min_col) <= 1.2 * spacing and xl < right[2]:
            attachment = "stop"
            event_ids = [right[1]]
        if attachment is None:
            continue
        if not geometry_ok:
            # A fragment cut short by the notehead masks is still a straight
            # printed slide when the ink fills the centre-to-centre chord
            # between the two attached noteheads over the whole gap.  Accept
            # only that complete two-notehead case and take its slope from the
            # chord (the remnant's own principal fit is mask-biased).
            if attachment != "complete":
                continue
            if thick / spacing < 0.05 or thick / spacing > 0.40:
                continue
            chord_slope = _centre_chord_support(mask, left[4], right[4], spacing)
            if chord_slope is None:
                continue
            slope = chord_slope
        box = [
            round(frag["x0"] / image_width, 6), round(frag["y0"] / image_height, 6),
            round(frag["x1"] / image_width, 6), round(frag["y1"] / image_height, 6),
        ]
        if not all(0.0 <= v <= 1.0 for v in box):
            continue
        confidence = max(0.5, min(0.95, 0.95 - 0.08 * float(frag["rms"]) - 1.5 * abs(thick / spacing - 0.2)))
        observation = {
            "id": f"obs-glissando-{len(observations) + 1:03d}",
            "kind": "glissando",
            "bbox": box,
            "confidence": round(confidence, 6),
            "event_ids": event_ids,
            "direction": "ascending" if slope < 0 else "descending",
            "attachment": attachment,
            "slope": round(float(slope), 6),
        }
        observations.append(observation)
        if attachment in ("start", "stop"):
            attached = event_ids[0]
            uncertainties.append({
                "id": f"sem-glissando-open-{len(uncertainties) + 1:03d}",
                "measure": measure_of_event.get(attached),
                "event_id": attached,
                "bbox": box,
                "reason": (
                    "printed glissando/slide line is open at the system boundary "
                    f"({attachment}); cross-system pairing requires page-level "
                    "evidence and this fragment alone is not an independent mark"
                ),
                "kind": "ambiguous",
            })
    result["observations"] = observations
    result["uncertainties"] = uncertainties
    return result


def detect_tenuto_annotations(
    line_result: dict[str, Any],
    image_path: Path,
    width: float,
    height: float,
    spacing_px: float,
    *,
    staff_top: float | None = None,
    staff_bottom: float | None = None,
) -> dict[str, Any]:
    """Detect printed tenuto short strokes from the normalized S1 system crop.

    The rule is purely geometric and never reads truth/page/system coordinates:
    full-width staff rows are removed; a candidate is a thin, solid, nearly
    horizontal component 1.4..4.2 spacings wide and at most 0.45 spacing thick;
    components inside any notehead box (halves left after a staff row was cut)
    are rejected; every ledger-line position required by the notes of this line
    is computed from the note boxes and staff geometry and a candidate there is
    rejected (this removes both lower ledger lines of high notes and upper
    ledger lines of low notes); finally the stroke must sit 0..0.55 spacing
    directly below a notehead, horizontally centred in that notehead's box.
    The smallest vertical gap wins; equal gaps are ordered by the notehead
    centre x then event id (two unison noteheads sharing one tenuto bind to the
    left/reading-order head).  Anything ambiguous is omitted and recorded as
    uncertainty.

    Only ``tenuto`` is emitted.  No truth, page id or fixed system id is used.
    """
    result: dict[str, Any] = {"annotations": [], "uncertainties": []}
    try:
        import cv2
        import numpy as np
    except ImportError:
        return result
    if not (math.isfinite(width) and width > 0 and math.isfinite(height) and height > 0):
        return result
    if not (math.isfinite(spacing_px) and spacing_px > 0):
        return result
    try:
        image = cv2.imread(str(image_path), cv2.IMREAD_GRAYSCALE)
    except Exception:
        return result
    if image is None:
        return result
    image_height, image_width = image.shape[:2]
    if image_width <= 0 or image_height <= 0:
        return result
    raw_scale = image_width / float(width)
    spacing = float(spacing_px) * raw_scale
    if staff_top is not None and staff_bottom is not None:
        try:
            top_px = float(staff_top) * raw_scale
            bottom_px = float(staff_bottom) * raw_scale
        except (TypeError, ValueError):
            top_px = bottom_px = float("nan")
        if math.isfinite(top_px) and math.isfinite(bottom_px) and bottom_px - top_px >= 4.0:
            spacing = (bottom_px - top_px) / 4.0
    if not (math.isfinite(spacing) and spacing > 0):
        return result
    mask = (image < 180).astype(np.uint8)
    coverage = mask.sum(1) / float(image_width)
    staff_rows = coverage >= 0.5
    if staff_rows.any():
        ext = staff_rows.copy()
        ext[1:] |= staff_rows[:-1]
        ext[:-1] |= staff_rows[1:]
        mask[ext] = 0
    events: list[tuple[dict[str, Any], float, float, float, float]] = []
    for measure in line_result.get("measures", []) or []:
        if not isinstance(measure, dict):
            continue
        for event in measure.get("events", []) or []:
            if not isinstance(event, dict) or event.get("kind") != "note" or event.get("rest") is True:
                continue
            box = _valid_box(event.get("bbox"))
            if box is None:
                continue
            events.append((
                event, box[0] * image_width, box[1] * image_height,
                box[2] * image_width, box[3] * image_height,
            ))
    if not events:
        return result
    # Ledger-line positions required by the recognized notes of this line.
    ledgers: list[tuple[float, float, float]] = []
    for event, ex0, ey0, ex1, ey1 in events:
        if event.get("grace") is True:
            continue
        cy = (ey0 + ey1) * 0.5
        if staff_top is None or staff_bottom is None:
            continue
        bottom_line = float(staff_bottom) * raw_scale
        step = int(round(2.0 * (bottom_line - cy) / spacing))
        if step > 8:
            for line_step in range(10, step + 1, 2):
                ledgers.append((bottom_line - line_step * spacing / 2.0, ex0, ex1))
        elif step < 0:
            start = step if step % 2 == 0 else step + 1
            for line_step in range(start, -1, 2):
                ledgers.append((bottom_line - line_step * spacing / 2.0, ex0, ex1))
    count, labels, stats, _ = cv2.connectedComponentsWithStats(mask, 8)
    candidates: list[dict[str, Any]] = []
    for index in range(1, count):
        area = int(stats[index, cv2.CC_STAT_AREA])
        if area < 8:
            continue
        x, y, w, h = (int(v) for v in stats[index, :4])
        if w < 1.4 * spacing or w > 4.2 * spacing:
            continue
        if h > 0.45 * spacing or w < 4.0 * max(h, 1):
            continue
        fill = area / float(max(1, w * h))
        if fill < 0.42:
            continue
        ys, xs = np.where(labels[y:y + h, x:x + w] == index)
        pts = np.stack([xs + x, ys + y], 1).astype(np.float64)
        mean = pts.mean(0)
        try:
            cov = np.cov((pts - mean).T)
            evals, evecs = np.linalg.eigh(cov)
            direction = evecs[:, 1]
        except Exception:
            continue
        if abs(direction[0]) < 1e-6:
            continue
        slope = abs(float(direction[1] / direction[0]))
        if slope > 0.12:
            continue
        normal = np.array([-direction[1], direction[0]])
        rms = float(np.sqrt(np.mean(((pts - mean) @ normal) ** 2)))
        cx = x + w / 2.0
        top = float(y)
        bottom = float(y + h)
        right = float(x + w)
        # A component inside a notehead box is the sliver left when a staff row
        # split that notehead; it is not an articulation.
        inside_notehead = False
        for _event, ex0, ey0, ex1, ey1 in events:
            if top < ey1 - 0.5 and bottom > ey0 + 0.5 and x < ex1 + 0.5 and right > ex0 - 0.5:
                inside_notehead = True
                break
        if inside_notehead:
            continue
        centre_y = (top + bottom) / 2.0
        is_ledger = False
        for line_y, lx0, lx1 in ledgers:
            if abs(line_y - centre_y) <= max(2.5, 0.28 * spacing) and x <= lx1 + 0.5 * spacing and lx0 - 0.5 * spacing <= right:
                is_ledger = True
                break
        if is_ledger:
            continue
        attached: list[tuple[float, float, str, dict[str, Any]]] = []
        for event, ex0, ey0, ex1, ey1 in events:
            if event.get("rest") is True:
                continue
            gap = top - ey1
            horizontal = max(ex0 - cx, cx - ex1, 0.0)
            if -0.02 * spacing <= gap <= 0.55 * spacing and horizontal <= 0.55 * spacing:
                attached.append((gap, (ex0 + ex1) / 2.0, str(event.get("id") or ""), event))
        if not attached:
            continue
        attached.sort(key=lambda item: (round(item[0], 6), round(item[1], 6), item[2]))
        best = attached[0]
        if len(attached) > 1 and abs(attached[1][0] - best[0]) <= 1e-9 and abs(attached[1][1] - best[1]) <= 1e-9:
            result["uncertainties"].append({
                "id": f"sem-articulation-unmatched-{len(result['uncertainties']) + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": "printed tenuto candidate has two equivalent nearest noteheads; left unbound",
                "kind": "ambiguous",
            })
            continue
        confidence = max(
            0.5,
            min(0.95, 0.95 - 0.10 * rms - 1.2 * abs((area / float(max(w, 1))) / spacing - 0.18)),
        )
        candidates.append({
            "event_id": best[2],
            "event": best[3],
            "value": "tenuto",
            "bbox": [
                round(x / float(image_width), 6), round(y / float(image_height), 6),
                round(right / float(image_width), 6), round(bottom / float(image_height), 6),
            ],
            "confidence": round(float(confidence), 6),
        })
    by_event: dict[str, list[dict[str, Any]]] = {}
    for candidate in candidates:
        by_event.setdefault(candidate["event_id"], []).append(candidate)
    for event_id, group in sorted(by_event.items()):
        if len(group) != 1:
            result["uncertainties"].append({
                "id": f"sem-articulation-conflict-{len(result['uncertainties']) + 1:03d}",
                "measure": None, "event_id": event_id, "bbox": None,
                "reason": "multiple printed tenuto candidates share one note; left unbound",
                "kind": "ambiguous",
            })
            continue
        result["annotations"].append({
            "event_id": event_id,
            "value": group[0]["value"],
            "bbox": group[0]["bbox"],
            "confidence": group[0]["confidence"],
        })
    result["annotations"].sort(key=lambda item: (item["bbox"][1], item["bbox"][0], item["event_id"]))
    return result


def _load_v12(v12_runner: Path) -> Any:
    """Load the frozen research runner only for its existing v7/v9 gates."""
    if not v12_runner.is_file():
        raise ProducerError(f"v12 runner missing: {v12_runner}")
    name = "guitar_score_v12_observation_gate"
    if name in sys.modules:
        return sys.modules[name]
    spec = importlib.util.spec_from_file_location(name, v12_runner)
    if spec is None or spec.loader is None:
        raise ProducerError("cannot load v12 runner")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    try:
        spec.loader.exec_module(module)
    except Exception as exc:  # dependency/import failures are typed
        sys.modules.pop(name, None)
        raise ProducerError(f"v12 gate import failed: {type(exc).__name__}: {exc}") from exc
    return module


def select_accidentals_with_v12(
    raw_rows: list[dict[str, Any]],
    image_path: Path,
    meta_row: dict[str, Any],
    v12_runner: Path,
    detector_width: int,
) -> tuple[list[dict[str, Any]], list[float], int, int, float]:
    """Select raw accidentals through v12's existing v7/v9 shape gates.

    The existing gates use the normalized detector image and staff geometry.
    We keep only candidates they accept, then reattach the original raw row to
    retain its whole bbox and same-class detector confidence.
    """
    try:
        import cv2  # type: ignore
    except Exception as exc:
        raise ProducerError(f"cv2 unavailable for v12 shape gates: {type(exc).__name__}") from exc
    image = cv2.imread(str(image_path), cv2.IMREAD_GRAYSCALE)
    if image is None:
        raise ProducerError(f"cannot read normalized detector image: {image_path}")
    h, w = image.shape[:2]
    if int(w) != int(detector_width):
        raise ProducerError(f"normalized image width {w} != detector width {detector_width}")
    top = _finite_number(meta_row.get("top", 0), "meta.top")
    staff_top = _finite_number(meta_row.get("staff_top"), "meta.staff_top") - top
    staff_bottom = _finite_number(meta_row.get("staff_bottom"), "meta.staff_bottom") - top
    spacing = (staff_bottom - staff_top) / 4.0
    if spacing <= 0:
        raise ProducerError("invalid staff spacing")

    v12 = _load_v12(v12_runner)
    try:
        _, _, accepted, bars = v12.detect_notation_state(raw_rows, staff_top, staff_bottom, spacing, image)
    except Exception as exc:
        raise ProducerError(f"v12 accidental gate failed: {type(exc).__name__}: {exc}") from exc

    used: set[int] = set()
    candidates: list[dict[str, Any]] = []
    for item in accepted:
        kind = item.get("kind")
        ax = float(item.get("x"))
        ay = float(item.get("y"))
        conf = float(item.get("conf"))
        match: tuple[int, list[float]] | None = None
        for index, row in enumerate(raw_rows):
            if index in used or not isinstance(row, dict):
                continue
            if map_raw_accidental_class(row.get("cls")) != kind:
                continue
            box = _valid_box(row.get("xyxy"))
            if box is None:
                continue
            cx, cy = (box[0] + box[2]) * 0.5, (box[1] + box[3]) * 0.5
            try:
                row_conf = _finite_number(row.get("conf"), "raw.conf")
            except ProducerError:
                continue
            if abs(cx - ax) <= 1e-6 and abs(cy - ay) <= 1e-6 and abs(row_conf - conf) <= 1e-9:
                match = (index, box)
                break
        if match is None:
            continue
        index, box = match
        used.add(index)
        if box[0] < 0 or box[1] < 0 or box[2] > w or box[3] > h:
            continue
        glyph = map_raw_accidental_class(raw_rows[index].get("cls"))
        if glyph is None:
            continue
        candidates.append({"glyph": glyph, "confidence": conf, "bbox_px": box})
    return candidates, [float(b) for b in bars], int(w), int(h), spacing


def enrich_from_detector_files(
    line_result: dict[str, Any],
    work_dir: Path,
    *,
    order: int,
    detector_width: int,
    v12_runner: Path,
) -> dict[str, Any]:
    """Enrich a 1.0 adapter result when the adapter produced raw evidence.

    Adapter paths are deterministic for the worker's single-page manifest:
    detector page 1, raw-adaptive page-01-sys{order}.json.  If no raw file was
    produced (for example a minimal fake adapter), the original 1.0 object is
    returned unchanged.  A partially present evidence directory is an error,
    never a silently invented observation.
    """
    raw_path = work_dir / "detector-raw" / "raw-adaptive" / f"page-01-sys{int(order)}.json"
    if not raw_path.is_file():
        return line_result
    normalized_dir = work_dir / "normalized-systems"
    meta_path = normalized_dir / "meta.json"
    image_path = normalized_dir / f"page-01-sys{int(order)}.png"
    if not meta_path.is_file() or not image_path.is_file():
        raise ProducerError("raw accidental input exists but normalized evidence is missing")
    try:
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        raw_rows = json.loads(raw_path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ProducerError(f"cannot read detector evidence: {exc}") from exc
    if not isinstance(raw_rows, list) or not all(isinstance(row, dict) for row in raw_rows):
        raise ProducerError("raw-adaptive detections must be a JSON list of objects")
    rows = meta.get("1") if isinstance(meta, dict) else None
    if not isinstance(rows, list):
        raise ProducerError("normalized meta missing detector page 1")
    meta_row = next((r for r in rows if isinstance(r, dict) and r.get("sys") == int(order)), None)
    if meta_row is None:
        raise ProducerError(f"normalized meta missing system order {order}")
    candidates, bars, width, height, spacing = select_accidentals_with_v12(
        raw_rows, image_path, meta_row, v12_runner, detector_width,
    )
    glissando_findings = detect_glissando_observations(
        line_result, image_path, width, height, spacing,
    )
    staff_top = meta_row.get("staff_top")
    staff_bottom = meta_row.get("staff_bottom")
    top_offset = meta_row.get("top", 0)
    if (
        isinstance(staff_top, (int, float)) and not isinstance(staff_top, bool)
        and isinstance(staff_bottom, (int, float)) and not isinstance(staff_bottom, bool)
        and isinstance(top_offset, (int, float)) and not isinstance(top_offset, bool)
    ):
        staff_top = float(staff_top) - float(top_offset)
        staff_bottom = float(staff_bottom) - float(top_offset)
    else:
        staff_top = staff_bottom = None
    tenuto_findings = detect_tenuto_annotations(
        line_result, image_path, width, height, spacing,
        staff_top=staff_top, staff_bottom=staff_bottom,
    )
    line_result = apply_tenuto_annotations(
        line_result, tenuto_findings["annotations"],
    )
    return assemble_observations(
        line_result, candidates, bars, width, height, spacing,
        glissando_findings=glissando_findings,
        tenuto_findings=tenuto_findings,
    )
