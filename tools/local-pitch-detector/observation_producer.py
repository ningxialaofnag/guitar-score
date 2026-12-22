#!/usr/bin/env python3
"""First real printed-observation producer for the local detector worker.

The adapter returns a strict LineResult 1.0 pitch-only result.  This module adds
only observations that have an independent, same-kind detector candidate:

* accidental: a v12-accepted ``accid_*`` raw row with its own detector score,
  its original whole-glyph box and a geometrically attached accepted note.

It does not copy semantic event fields, guess a missing kind, or emit the other
seven observation kinds.  The seven absent kinds remain explicitly absent until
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

    out = dict(line_result)
    out["schema_version"] = LINE_RESULT_11
    out["observations"] = observations
    return out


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
    return assemble_observations(line_result, candidates, bars, width, height, spacing)
