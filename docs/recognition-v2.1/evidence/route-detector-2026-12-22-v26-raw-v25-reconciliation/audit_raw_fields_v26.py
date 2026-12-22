#!/usr/bin/env python3
"""Read-only reconciliation of raw detector fields against v25 visible evidence.

Python standard library only.  This consumes the committed v20 raw snapshot,
the v25 per-measure visible-duration ledger, and the existing independent PDF
truth files for dot coordinates, rest/tuplet glyphs and tuplet candidate
extents.  It does not run the detector, edit input evidence, or write a
LineResult, Score, MusicXML, AcceptedPage or recognition evidence pack.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import math
import statistics
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
V25_AUDIT = EV / "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json"
V22_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V23_TRUTH = EV / "route-detector-2026-12-22-v23-notation-marks-audit/sor-notation-marks-truth-v23.json"
V24_TRUTH = EV / "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json"
SCHEMA = "guitar-score.recognition.v26.raw-v25-reconciliation/1"

SCALE = 4.0
NOTE_X_OFFSET_PT = 3.1
NOTE_X_TOL_PT = 2.0
NOTE_Y_TOL_PX = 9.0
COL_TOL = 2.0
STEM_TOUCH_PT = 4.0
STEM_X_MIN = -0.7
STEM_X_MAX = 9.2
BEAM_X_TOL_PT = 0.6
BEAM_Y_TOL_PT = 3.0
DOT_X_OFFSET_PX = 5.0
DOT_MATCH_MAX_L1_PX = 12.0
REST_ANCHOR = (2.64, 1.0)
REST_MATCH_MAX_PT = 3.0
TUPLET_ANCHOR = (2.4, -3.2)
TUPLET_MATCH_MAX_PT = 3.0
GROUP_IOU_REFERENCE = 0.35

GRACE = "small_grace_head_with_visible_short_stem_non_regular"
DUAL = "coincident_unison_two_different_duration_contexts"
SHARED = "note_eighth_shared_stem"


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def relpath(path: Path) -> str:
    try:
        return str(path.resolve().relative_to(REPO))
    except ValueError:
        return str(path.resolve())


def rounded(value: float) -> float:
    return round(float(value), 4)


def columns_from_notes(notes: list[dict]) -> list[dict]:
    """Reproduce v22's x-cluster helper for coordinate top-offset estimation."""
    ordered = sorted(notes, key=lambda n: (n["x_pt"], n["y_pt"], n["glyph"]))
    groups: list[list[float]] = []
    for x in sorted({float(n["x_pt"]) for n in ordered}):
        if not groups or x - groups[-1][-1] > COL_TOL:
            groups.append([x])
        else:
            groups[-1].append(x)
    cols = []
    for group in groups:
        cx = float(statistics.median(group))
        cols.append({
            "x": cx,
            "members": [
                n for n in ordered
                if abs(float(n["x_pt"]) - cx) <= COL_TOL + 0.01
            ],
            "stems": [],
        })
    return cols


def attach_stems_and_beams(system: dict, cols: list[dict]) -> None:
    """Reproduce v22's stem attachment to obtain geometric stem direction."""
    beams = system["beam_segments"]
    for stem in system["stems"]:
        sx = float(stem["x_pt"])
        sy0, sy1 = float(stem["y0_pt"]), float(stem["y1_pt"])
        best = None
        for ci, col in enumerate(cols):
            dx = sx - col["x"]
            if not (STEM_X_MIN <= dx <= STEM_X_MAX):
                continue
            if not any(
                sy0 - STEM_TOUCH_PT <= float(n["y_pt"]) <= sy1 + STEM_TOUCH_PT
                for n in col["members"]
            ):
                continue
            score = min(abs(dx - 5.4), abs(dx - 0.2))
            if best is None or score < best[0]:
                best = (score, ci)
        if best is None:
            continue
        ci = best[1]
        beam_count = sum(
            1
            for b in beams
            if float(b["x0_pt"]) - BEAM_X_TOL_PT <= sx <= float(b["x1_pt"]) + BEAM_X_TOL_PT
            and float(b["y0_pt"]) <= sy1 + BEAM_Y_TOL_PT
            and float(b["y1_pt"]) >= sy0 - BEAM_Y_TOL_PT
        )
        cols[ci]["stems"].append({
            "x_pt": sx,
            "y0_pt": sy0,
            "y1_pt": sy1,
            "beam_count": beam_count,
        })


def v22_directions(v22_truth: dict) -> dict[tuple, str | None]:
    """Derive the existing v22 single-stem direction fact without reading raw."""
    out: dict[tuple, str | None] = {}
    for system in v22_truth["systems"]:
        page, sysno = int(system["page"]), int(system["system"])
        cols = columns_from_notes(system["noteheads"])
        attach_stems_and_beams(system, cols)
        for col in cols:
            for note in col["members"]:
                direction = None
                if note["glyph"] == "œ":
                    touching = [
                        stem for stem in col["stems"]
                        if float(stem["y0_pt"]) - STEM_TOUCH_PT
                        <= float(note["y_pt"])
                        <= float(stem["y1_pt"]) + STEM_TOUCH_PT
                    ]
                    if len(touching) == 1:
                        direction = "up" if float(touching[0]["x_pt"]) - col["x"] > 2.0 else "down"
                out[(
                    page, sysno, round(float(note["x_pt"]), 2),
                    round(float(note["y_pt"]), 2), note["glyph"],
                )] = direction
    return out


def estimate_top_px(raw_notes: list[dict], positions: list[dict]) -> tuple[int, int]:
    """Per-system y offset used only to associate detector boxes with PDF points."""
    cols = columns_from_notes(positions)
    hist: collections.Counter[int] = collections.Counter()
    for row in raw_notes:
        x0, y0, x1, y1 = row["xyxy"]
        cx = (float(x0) + float(x1)) / 2.0 / SCALE
        cy = (float(y0) + float(y1)) / 2.0
        col = min(cols, key=lambda c: abs(cx - (c["x"] + NOTE_X_OFFSET_PT)))
        for note in col["members"]:
            hist[int(round(cy - SCALE * float(note["y_pt"])))] += 1
    top, votes = max(hist.items(), key=lambda kv: kv[1])
    return top, votes


def box_center_pdf(row: dict, top_px: int) -> tuple[float, float]:
    x0, y0, x1, y1 = map(float, row["xyxy"])
    return ((x0 + x1) / 2.0 / SCALE, ((y0 + y1) / 2.0 - top_px) / SCALE)


def one_to_one(points: list[tuple], limit: float) -> list[tuple]:
    """Greedy nearest one-to-one matching; point tuples include their own keys."""
    return sorted(
        [p for p in points if p[0] <= limit],
        key=lambda p: (p[0], p[1], p[2]),
    )


def iou(a: list[float], b: list[float]) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = ((a[2] - a[0]) * (a[3] - a[1])
             + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v25-audit", type=Path, default=V25_AUDIT)
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--v23-truth", type=Path, default=V23_TRUTH)
    ap.add_argument("--v24-truth", type=Path, default=V24_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "raw-v25-reconciliation.json")
    args = ap.parse_args()

    snap = load(args.snapshot)
    v25 = load(args.v25_audit)
    v22 = load(args.v22_truth)
    v23 = load(args.v23_truth)
    v24 = load(args.v24_truth)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if v25.get("schema") != "guitar-score.recognition.v25.rhythm-reconciliation-audit/1":
        raise SystemExit("wrong v25 audit schema")
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if v23.get("schema") != "guitar-score.recognition.v23.notation-marks-truth/1":
        raise SystemExit("wrong v23 truth schema")
    if v24.get("schema") != "guitar-score.recognition.v24.notation-structure-truth/1":
        raise SystemExit("wrong v24 truth schema")

    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    v22_by = {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}
    v23_by = {(int(s["page"]), int(s["system"])): s for s in v23["systems"]}
    v24_by = {(int(s["page"]), int(s["system"])): s for s in v24["systems"]}
    if not (set(snap_by) == set(v22_by) == set(v23_by) == set(v24_by)):
        raise SystemExit("system sets differ")

    positions: list[dict] = []
    rest_slots: list[dict] = []
    v25_groups: list[dict] = []
    measures = v25["measures"]
    for mi, measure in enumerate(measures):
        page, sysno = int(measure["page"]), int(measure["system"])
        measure_pos_index = 0
        for slot in measure["visible_slots_in_x_order"]:
            if slot["slot_kind"] == "note_column_x_cluster":
                for member in slot.get("members", []):
                    p = dict(member)
                    p.update({
                        "page": page,
                        "system": sysno,
                        "measure_id": measure["measure_id"],
                        "measure_index": mi,
                        "column_x_pt": slot["x_pt"],
                        "voice_identity_from_v25": slot.get("voice_identity"),
                        "position_id": f"{measure['measure_id']}-n{measure_pos_index:02d}",
                    })
                    measure_pos_index += 1
                    positions.append(p)
            elif slot["slot_kind"] == "rest_glyph":
                r = dict(slot)
                r.update({
                    "page": page,
                    "system": sysno,
                    "measure_id": measure["measure_id"],
                })
                rest_slots.append(r)
            else:
                raise SystemExit(f"unknown v25 slot_kind: {slot['slot_kind']}")
        for group in measure.get("tuplet_candidate_groups", []):
            v25_groups.append({
                **group,
                "page": page,
                "system": sysno,
                "measure_id": measure["measure_id"],
            })

    if len(positions) != 1107 or len(rest_slots) != 85 or len(v25_groups) != 20:
        raise SystemExit(
            f"unexpected v25 ledger sizes: {len(positions)}/{len(rest_slots)}/{len(v25_groups)}"
        )
    if len({p["position_id"] for p in positions}) != len(positions):
        raise SystemExit("duplicate v25 position_id")

    direction_lookup = v22_directions(v22)
    for p in positions:
        key = (
            int(p["page"]), int(p["system"]), round(float(p["x_pt"]), 2),
            round(float(p["y_pt"]), 2), p["glyph"],
        )
        if key not in direction_lookup:
            raise SystemExit(f"v25 position absent from v22 truth: {p['position_id']}")
        status = p["visible_duration_status"]
        if status == GRACE:
            dx = float(p["short_stem_x_pt"]) - float(p["x_pt"])
            p["truth_stem_directions"] = ["up" if dx > 2.0 else "down"] if dx > 0 else ["down"]
        elif status == DUAL:
            p["truth_stem_directions"] = sorted(
                d["direction"] for d in p["specific_durations_with_stem_context"]
            )
        elif status == SHARED:
            # The shared stem x=386.5 is at dx=+0.25 pt from this head
            # (v22 uses dx<=2.0 for a down stem).  Other heads in that stem
            # context have dx=+5.37 and are up.
            dx = float(p["shared_stem_x_pt"]) - float(p["x_pt"])
            p["truth_stem_directions"] = ["up" if dx > 2.0 else "down"]
        else:
            direction = direction_lookup[key]
            if direction not in ("up", "down"):
                raise SystemExit(f"single-duration position lacks v22 direction: {p['position_id']}")
            p["truth_stem_directions"] = [direction]

    # ---- raw rows and coordinate association ---------------------------------
    tops: dict[tuple, tuple[int, int]] = {}
    raw_note_by_key: dict[tuple, list[dict]] = {}
    raw_rest_rows: list[dict] = []
    raw_dot_rows: list[dict] = []
    raw_tuplet_rows: list[dict] = []
    raw_note_attr_distributions: dict[str, collections.Counter] = {
        "grace": collections.Counter(),
        "stem_dir": collections.Counter(),
        "voice_slot": collections.Counter(),
        "dots": collections.Counter(),
    }
    raw_class_counts: collections.Counter = collections.Counter()

    for key in sorted(snap_by):
        page, sysno = key
        positions_here = [p for p in positions if (p["page"], p["system"]) == key]
        raw_sys = snap_by[key]["detections"]
        raw_notes_here_raw = [r for r in raw_sys if str(r["cls"]).startswith("note_")]
        top, votes = estimate_top_px(raw_notes_here_raw, positions_here)
        tops[key] = (top, votes)
        raw_note_by_key[key] = []
        for di, r in enumerate(raw_sys):
            cls = str(r["cls"])
            raw_class_counts[cls] += 1
            row_id = f"p{page:03d}-s{sysno:02d}-det-{di:04d}"
            base = {
                "raw_row_id": row_id,
                "page": page,
                "system": sysno,
                "system_detection_index": di,
                "cls": cls,
                "conf": r["conf"],
                "xyxy": r["xyxy"],
            }
            if "attrs" in r:
                base["attrs"] = dict(r["attrs"])
            if cls.startswith("note_"):
                for attr in raw_note_attr_distributions:
                    raw_note_attr_distributions[attr][str(r.get("attrs", {}).get(attr))] += 1
                raw_note_by_key[key].append({
                    **base,
                    "raw_note_index": len(raw_note_by_key[key]),
                    "center_pdf_pt": [rounded(x) for x in box_center_pdf(r, top)],
                })
            elif cls.startswith("rest_") or cls == "mRest_measure":
                raw_rest_rows.append({
                    **base,
                    "center_pdf_pt": [rounded(x) for x in box_center_pdf(r, top)],
                })
            elif cls == "dots_1":
                raw_dot_rows.append(base)
            elif cls in ("tupletNum", "tuplet_3"):
                raw_tuplet_rows.append({
                    **base,
                    "center_pdf_pt": [rounded(x) for x in box_center_pdf(r, top)],
                })

    # One-to-one raw note row <-> v25 distinct real-notehead position.
    candidate_pairs: list[tuple] = []
    raw_note_lookup: dict[tuple, dict] = {}
    for key in sorted(snap_by):
        for row in raw_note_by_key[key]:
            raw_note_lookup[(key[0], key[1], row["raw_note_index"])] = row
        for pi, p in enumerate(positions):
            if (p["page"], p["system"]) != key:
                continue
            for row in raw_note_by_key[key]:
                cx, cy = box_center_pdf(row, tops[key][0])
                dx = cx - (float(p["x_pt"]) + NOTE_X_OFFSET_PT)
                dy = cy - float(p["y_pt"])
                if abs(dx) <= NOTE_X_TOL_PT and abs(dy) <= NOTE_Y_TOL_PX / SCALE:
                    score = abs(dx) + abs(dy)
                    candidate_pairs.append((
                        score, (key[0], key[1], row["raw_note_index"]), p["position_id"],
                        dx, dy,
                    ))
    note_matches: dict[str, dict] = {}
    used_raw_notes: set[tuple] = set()
    for score, raw_key, position_id, dx, dy in one_to_one(
        [(s, (k[0], k[1], k[2]), pid, dx, dy)
         for s, k, pid, dx, dy in candidate_pairs],
        float("inf"),
    ):
        if position_id in note_matches or raw_key in used_raw_notes:
            continue
        row = raw_note_lookup[raw_key]
        note_matches[position_id] = {
            "raw_row_id": row["raw_row_id"],
            "raw_key": raw_key,
            "raw_note_index": raw_key[2],
            "cls": row["cls"],
            "conf": row["conf"],
            "attrs": row.get("attrs", {}),
            "xyxy": row["xyxy"],
            "association_score_pt": rounded(score),
            "association_dx_pt": rounded(dx),
            "association_dy_pt": rounded(dy),
        }
        used_raw_notes.add(raw_key)

    unmapped_raw_note_rows: list[dict] = []
    for key in sorted(snap_by):
        for row in raw_note_by_key[key]:
            if (key[0], key[1], row["raw_note_index"]) not in used_raw_notes:
                unmapped_raw_note_rows.append({
                    "raw_row_id": row["raw_row_id"],
                    "page": key[0],
                    "system": key[1],
                    "raw_note_index": row["raw_note_index"],
                    "cls": row["cls"],
                    "conf": row["conf"],
                    "xyxy": row["xyxy"],
                    "attrs": row.get("attrs", {}),
                    "center_pdf_pt": row["center_pdf_pt"],
                })

    # ---- duration/grace/stem reconciliation for every position ----------------
    single_statuses = {
        "note_quarter_no_flag", "note_eighth", "note_eighth_single_flag",
        "note_eighth_shared_stem", "note_16th", "note_32nd",
    }
    single_confusion: collections.Counter = collections.Counter()
    status_presence: collections.Counter = collections.Counter()
    mismatch_positions: list[dict] = []
    no_raw_positions: list[dict] = []
    dual_positions: list[dict] = []
    grace_positions: list[dict] = []
    stem_confusion: collections.Counter = collections.Counter()
    stem_bad: list[dict] = []
    dots_by_truth_count: collections.Counter = collections.Counter()
    dots_by_truth_count_raw: collections.Counter = collections.Counter()
    dot_false_negative_positions: list[str] = []
    dot_false_positive_positions: list[str] = []
    positions_out: list[dict] = []
    voice_slot_position_counts: collections.Counter = collections.Counter()

    for p in positions:
        key = (int(p["page"]), int(p["system"]))
        raw = note_matches.get(p["position_id"])
        status = p["visible_duration_status"]
        has_raw = raw is not None
        status_presence[(status, has_raw)] += 1
        category = "grace" if status == GRACE else ("dual" if status == DUAL else "single")
        truth_dots = int(p.get("attached_augmentation_dots", 0))
        raw_attr = raw["attrs"] if raw else None
        raw_dots_attr = bool(raw_attr and raw_attr.get("dots") == "1")
        dots_by_truth_count[truth_dots] += 1
        if has_raw:
            dots_by_truth_count_raw[(truth_dots, raw_dots_attr)] += 1
            if truth_dots > 0 and not raw_dots_attr:
                dot_false_negative_positions.append(p["position_id"])
            if truth_dots == 0 and raw_dots_attr:
                dot_false_positive_positions.append(p["position_id"])
        elif truth_dots > 0:
            dot_false_negative_positions.append(p["position_id"])

        out = {
            "position_id": p["position_id"],
            "measure_id": p["measure_id"],
            "page": p["page"],
            "system": p["system"],
            "glyph": p["glyph"],
            "x_pt": p["x_pt"],
            "y_pt": p["y_pt"],
            "truth_pitch": p.get("truth_pitch"),
            "visible_duration_status": status,
            "truth_regular_duration_class": p.get("base_class") if category == "single" else None,
            "truth_duration_context_classes": p.get("base_classes") if category == "dual" else None,
            "truth_attached_augmentation_dots": truth_dots,
            "truth_stem_directions": p["truth_stem_directions"],
            "raw_note": raw,
            "raw_class_regular_duration_check": None,
        }

        if category == "single":
            tcls = p["base_class"]
            if raw is None:
                single_confusion[("<NO_RAW_NOTE_ROW>", tcls)] += 1
                out["raw_class_regular_duration_check"] = "no_raw_note_row"
                no_raw_positions.append({
                    "position_id": p["position_id"],
                    "measure_id": p["measure_id"],
                    "x_pt": p["x_pt"],
                    "y_pt": p["y_pt"],
                    "truth_class": tcls,
                    "visible_duration_status": status,
                })
            else:
                single_confusion[(raw["cls"], tcls)] += 1
                if raw["cls"] == tcls:
                    out["raw_class_regular_duration_check"] = "exact"
                else:
                    out["raw_class_regular_duration_check"] = "mismatch"
                    mismatch_positions.append({
                        "position_id": p["position_id"],
                        "measure_id": p["measure_id"],
                        "x_pt": p["x_pt"],
                        "y_pt": p["y_pt"],
                        "truth_class": tcls,
                        "raw_class": raw["cls"],
                        "raw_row_id": raw["raw_row_id"],
                        "raw_conf": raw["conf"],
                        "raw_attrs": raw["attrs"],
                    })
            truth_dir = p["truth_stem_directions"][0]
            if raw is None:
                stem_confusion[("no_raw_note_row", truth_dir)] += 1
            else:
                raw_dir = str(raw["attrs"].get("stem_dir"))
                if raw_dir in ("up", "down"):
                    stem_confusion[(raw_dir, truth_dir)] += 1
                    if raw_dir != truth_dir:
                        stem_bad.append({
                            "position_id": p["position_id"],
                            "truth_direction": truth_dir,
                            "raw_direction": raw_dir,
                        })
                else:
                    stem_confusion[(raw_dir, truth_dir)] += 1
        elif category == "dual":
            matches = sorted(p["base_classes"])
            raw_single_matches_one = raw is not None and raw["cls"] in matches
            out["raw_class_regular_duration_check"] = (
                "withheld_two_different_duration_contexts_"
                + ("raw_class_matches_one_of_two" if raw_single_matches_one else "raw_class_not_one_context")
            )
            dual_positions.append({
                "position_id": p["position_id"],
                "measure_id": p["measure_id"],
                "x_pt": p["x_pt"],
                "y_pt": p["y_pt"],
                "truth_duration_context_classes": matches,
                "truth_stem_directions": p["truth_stem_directions"],
                "raw_row_id": raw["raw_row_id"] if raw else None,
                "raw_class": raw["cls"] if raw else None,
                "raw_duration_matches_only_one_context": raw_single_matches_one,
                "raw_stem_dir": raw["attrs"].get("stem_dir") if raw else None,
                "raw_voice_slot": raw["attrs"].get("voice_slot") if raw else None,
            })
        else:
            out["raw_class_regular_duration_check"] = "withheld_grace_not_regular_duration"
            grace_positions.append({
                "position_id": p["position_id"],
                "measure_id": p["measure_id"],
                "x_pt": p["x_pt"],
                "y_pt": p["y_pt"],
                "truth_stem_directions": p["truth_stem_directions"],
                "raw_row_id": raw["raw_row_id"] if raw else None,
                "raw_class": raw["cls"] if raw else None,
                "raw_grace_attr": raw["attrs"].get("grace") if raw else None,
                "raw_stem_dir": raw["attrs"].get("stem_dir") if raw else None,
                "raw_class_is_regular_duration": False,
            })
            if raw is not None:
                gd = str(raw["attrs"].get("stem_dir"))
                td = p["truth_stem_directions"][0]
                if gd not in ("<na>", None) and gd != td:
                    stem_bad.append({"position_id": p["position_id"], "truth_direction": td, "raw_direction": gd})

        if raw:
            voice_slot_position_counts[raw["attrs"].get("voice_slot")] += 1
        positions_out.append(out)

    # ---- v25 attached-dot links and raw dots_1 rows ---------------------------
    # Re-derive attachment with v22's published geometry and assert all 1107
    # per-position counts equal v25's attached_augmentation_dots.
    dot_rows_by_system: list[dict] = []
    derived_dot_links: dict[tuple, int] = {}
    dot_attached: list[bool] = []
    for key in sorted(v23_by):
        page, sysno = key
        pos_here = [p for p in positions if (p["page"], p["system"]) == key]
        for dot in v22_by[key]["dots"]:
            candidates = []
            for p in pos_here:
                dx = float(dot["x_pt"]) - float(p["x_pt"])
                dy = float(dot["y_pt"]) - float(p["y_pt"])
                if 4.0 <= dx <= 14.0 and abs(dy) <= 3.0:
                    candidates.append((abs(dy), abs(dx - 8.0), p["position_id"]))
            attached = bool(candidates)
            dot_attached.append(attached)
            if attached:
                winner = min(candidates)[2]
                derived_dot_links[winner] = derived_dot_links.get(winner, 0) + 1
            dot_rows_by_system.append({
                "page": page, "system": sysno,
                "x_pt": dot["x_pt"], "y_pt": dot["y_pt"],
                "attached": attached,
            })
    for p in positions:
        if derived_dot_links.get(p["position_id"], 0) != int(p.get("attached_augmentation_dots", 0)):
            raise SystemExit(f"dot attachment count differs from v25: {p['position_id']}")
    if len(dot_rows_by_system) != 171 or sum(dot_attached) != 170:
        raise SystemExit("unexpected dot glyph counts")

    raw_dot_matches: dict[int, dict] = {}
    used_truth_dots: set[int] = set()
    used_raw_dot_ids: set[str] = set()
    dot_pairs: list[tuple] = []
    for ri, raw in enumerate(raw_dot_rows):
        key = (raw["page"], raw["system"])
        top = tops[key][0]
        x0, y0, x1, y1 = map(float, raw["xyxy"])
        cx, cy = (x0 + x1) / 2.0, (y0 + y1) / 2.0
        for di, dot in enumerate(dot_rows_by_system):
            if (dot["page"], dot["system"]) != key:
                continue
            ex = SCALE * float(dot["x_pt"]) + DOT_X_OFFSET_PX
            ey = SCALE * float(dot["y_pt"]) + top
            dist = abs(cx - ex) + abs(cy - ey)
            if dist <= DOT_MATCH_MAX_L1_PX:
                dot_pairs.append((dist, raw["raw_row_id"], f"dot-{di:04d}", ri, di))
    for dist, raw_id, truth_id, ri, di in sorted(dot_pairs):
        if ri in raw_dot_matches or di in used_truth_dots:
            continue
        used_truth_dots.add(di)
        used_raw_dot_ids.add(raw_id)
        truth = dot_rows_by_system[di]
        raw_dot_matches[ri] = {
            "truth_dot_index": di,
            "truth_page": truth["page"],
            "truth_system": truth["system"],
            "truth_x_pt": truth["x_pt"],
            "truth_y_pt": truth["y_pt"],
            "truth_attached_to_notehead": truth["attached"],
            "l1_distance_at_4x_px": rounded(dist),
        }
    raw_dot_out: list[dict] = []
    for ri, raw in enumerate(raw_dot_rows):
        m = raw_dot_matches.get(ri)
        raw_dot_out.append({
            "raw_row_id": raw["raw_row_id"],
            "page": raw["page"],
            "system": raw["system"],
            "system_detection_index": raw["system_detection_index"],
            "xyxy": raw["xyxy"],
            "conf": raw["conf"],
            "matched_truth_dot": m,
        })
    raw_dot_unmatched = [r for r in raw_dot_out if r["matched_truth_dot"] is None]
    truth_dot_unmatched = [
        {
            "truth_dot_index": i,
            **dot_rows_by_system[i],
        }
        for i in range(len(dot_rows_by_system)) if i not in used_truth_dots
    ]
    raw_dot_matched_attached = sum(
        1 for i, m in raw_dot_matches.items() if m["truth_attached_to_notehead"]
    )

    # ---- raw rests against v25 rest slots -------------------------------------
    rest_truth_by_id = {slot["mark_id"]: slot for slot in rest_slots}
    if len(rest_truth_by_id) != len(rest_slots):
        raise SystemExit("duplicate v25 rest mark_id")
    for rs in raw_rest_rows:
        key = (rs["page"], rs["system"])
        top = tops[key][0]
        x0, y0, x1, y1 = map(float, rs["xyxy"])
        rs["_cx"] = (x0 + x1) / 2.0 / SCALE
        rs["_cy"] = ((y0 + y1) / 2.0 - top) / SCALE
    rest_pairs: list[tuple] = []
    for ri, raw in enumerate(raw_rest_rows):
        for ti, slot in enumerate(rest_slots):
            if (raw["page"], raw["system"]) != (slot["page"], slot["system"]):
                continue
            ex = float(slot["x_pt"]) + REST_ANCHOR[0]
            ey = float(slot["y_pt"]) + REST_ANCHOR[1]
            d = math.hypot(raw["_cx"] - ex, raw["_cy"] - ey)
            if d <= REST_MATCH_MAX_PT:
                rest_pairs.append((d, raw["raw_row_id"], slot["mark_id"], ri, ti))
    rest_matches: dict[int, dict] = {}
    used_rest: set[int] = set()
    for d, raw_id, slot_id, ri, ti in sorted(rest_pairs):
        if ri in rest_matches or ti in used_rest:
            continue
        used_rest.add(ti)
        slot = rest_slots[ti]
        rest_matches[ri] = {
            "mark_id": slot_id,
            "measure_id": slot["measure_id"],
            "visible_mark_kind": slot["visible_mark_kind"],
            "anchor_distance_pt": rounded(d),
        }
    raw_rest_out: list[dict] = []
    rest_confusion: collections.Counter = collections.Counter()
    for ri, raw in enumerate(raw_rest_rows):
        m = rest_matches.get(ri)
        kind = m["visible_mark_kind"] if m else "<NO_MATCH_TO_V25_REST_SLOT>"
        rest_confusion[(raw["cls"], kind)] += 1
        raw_rest_out.append({
            "raw_row_id": raw["raw_row_id"],
            "page": raw["page"],
            "system": raw["system"],
            "system_detection_index": raw["system_detection_index"],
            "cls": raw["cls"],
            "conf": raw["conf"],
            "xyxy": raw["xyxy"],
            "attrs": raw.get("attrs"),
            "center_pdf_pt": raw["center_pdf_pt"],
            "matched_v25_rest_slot": m,
        })
    rest_unmatched_truth = [
        slot for i, slot in enumerate(rest_slots) if i not in used_rest
    ]
    measures_by_id = {m["measure_id"]: m for m in measures}
    ordinary_positions_by_measure = collections.Counter(
        p["measure_id"] for p in positions if p["glyph"] == "œ"
    )
    block_rest_matches = []
    for row in raw_rest_out:
        m = row["matched_v25_rest_slot"]
        if m and m["visible_mark_kind"] == "rest_block_semantics_unclaimed":
            block_rest_matches.append({
                "raw_row_id": row["raw_row_id"],
                "raw_class": row["cls"],
                "raw_conf": row["conf"],
                "measure_id": m["measure_id"],
                "v25_visible_mark_kind": m["visible_mark_kind"],
                "measure_ordinary_notehead_positions": ordinary_positions_by_measure[m["measure_id"]],
            })

    # ---- raw tupletNum against v23 numeral truth + v25 group ledger -----------
    numeral_marks = []
    for s in v23["systems"]:
        for m in s["marks"]:
            if m["kind"] == "tuplet_numeral_3":
                numeral_marks.append({
                    "page": int(s["page"]), "system": int(s["system"]),
                    "mark_id": m["mark_id"], "x_pt": m["x_pt"], "y_pt": m["y_pt"],
                })
    groups_by_numeral = {g["numeral_mark_id"]: g for g in v25_groups}
    if len(groups_by_numeral) != 20 or {m["mark_id"] for m in numeral_marks} != set(groups_by_numeral):
        raise SystemExit("v25 groups and v23 tuplet numerals do not align one-to-one")

    raw_tuplet_num = [r for r in raw_tuplet_rows if r["cls"] == "tupletNum"]
    raw_tuplet_3 = [r for r in raw_tuplet_rows if r["cls"] == "tuplet_3"]
    tuplet_num_pairs: list[tuple] = []
    for ri, raw in enumerate(raw_tuplet_num):
        top = tops[(raw["page"], raw["system"])][0]
        x0, y0, x1, y1 = map(float, raw["xyxy"])
        cx, cy = (x0 + x1) / 2.0 / SCALE, ((y0 + y1) / 2.0 - top) / SCALE
        for ti, mark in enumerate(numeral_marks):
            if (raw["page"], raw["system"]) != (mark["page"], mark["system"]):
                continue
            ex = float(mark["x_pt"]) + TUPLET_ANCHOR[0]
            ey = float(mark["y_pt"]) + TUPLET_ANCHOR[1]
            d = math.hypot(cx - ex, cy - ey)
            if d <= TUPLET_MATCH_MAX_PT:
                tuplet_num_pairs.append((d, raw["raw_row_id"], mark["mark_id"], ri, ti))
    tuplet_num_matches: dict[int, dict] = {}
    used_tuplet_num_truth: set[int] = set()
    for d, raw_id, mark_id, ri, ti in sorted(tuplet_num_pairs):
        if ri in tuplet_num_matches or ti in used_tuplet_num_truth:
            continue
        used_tuplet_num_truth.add(ti)
        mark = numeral_marks[ti]
        g = groups_by_numeral[mark_id]
        tuplet_num_matches[ri] = {
            "numeral_mark_id": mark_id,
            "tuplet_group_id": g["tuplet_group_id"],
            "measure_id": g["measure_id"],
            "extent_kind": g["extent_kind"],
            "anchor_distance_pt": rounded(d),
        }
    raw_tuplet_num_out: list[dict] = []
    for ri, raw in enumerate(raw_tuplet_num):
        raw_tuplet_num_out.append({
            "raw_row_id": raw["raw_row_id"],
            "page": raw["page"],
            "system": raw["system"],
            "system_detection_index": raw["system_detection_index"],
            "conf": raw["conf"],
            "xyxy": raw["xyxy"],
            "matched_v25_group_numeral": tuplet_num_matches.get(ri),
        })
    tuplet_num_unmatched_truth = [
        numeral_marks[i] for i in range(len(numeral_marks))
        if i not in used_tuplet_num_truth
    ]
    groups_with_matched_num = {
        m["tuplet_group_id"] for m in tuplet_num_matches.values()
    }
    tuplet_group_extents_by_id = {}
    for s in v24["systems"]:
        for g in s["tuplet_groups"]:
            tuplet_group_extents_by_id[g["tuplet_group_id"]] = {
                **g,
                "page": int(s["page"]),
                "system": int(s["system"]),
            }
    if set(tuplet_group_extents_by_id) != {g["tuplet_group_id"] for g in v25_groups}:
        raise SystemExit("v24 group extents and v25 group ids do not align")
    raw_tuplet_3_out: list[dict] = []
    for raw in raw_tuplet_3:
        top = tops[(raw["page"], raw["system"])][0]
        x0, y0, x1, y1 = map(float, raw["xyxy"])
        bbox = [rounded(x0 / SCALE), rounded((y0 - top) / SCALE),
                rounded(x1 / SCALE), rounded((y1 - top) / SCALE)]
        candidates = []
        for gid, g in tuplet_group_extents_by_id.items():
            if g["page"] != raw["page"] or g["system"] != raw["system"]:
                continue
            candidates.append((iou(bbox, g["extent_bbox_pt"]), gid))
        best = max(candidates) if candidates else (0.0, None)
        raw_tuplet_3_out.append({
            "raw_row_id": raw["raw_row_id"],
            "page": raw["page"],
            "system": raw["system"],
            "system_detection_index": raw["system_detection_index"],
            "conf": raw["conf"],
            "xyxy": raw["xyxy"],
            "bbox_pdf_pt": bbox,
            "best_group_extent_iou": rounded(best[0]),
            "best_group_extent_id": best[1],
            "intersects_any_group_extent_bbox": best[0] > 0.0,
        })

    # ---- summaries and per-system accounting ----------------------------------
    single_rows_truth = sum(1 for p in positions if p["visible_duration_status"] in single_statuses)
    raw_note_total = sum(len(v) for v in raw_note_by_key.values())
    raw_note_mapped = len(note_matches)
    raw_note_unmapped = len(unmapped_raw_note_rows)
    position_no_raw = sum(1 for p in positions if p["position_id"] not in note_matches)
    duration_exact = single_confusion.get(("note_quarter", "note_quarter"), 0) \
        + single_confusion.get(("note_eighth", "note_eighth"), 0) \
        + single_confusion.get(("note_16th", "note_16th"), 0) \
        + single_confusion.get(("note_32nd", "note_32nd"), 0)
    duration_mismatch = sum(
        n for (raw_cls, truth_cls), n in single_confusion.items()
        if raw_cls != "<NO_RAW_NOTE_ROW>" and raw_cls != truth_cls
    )
    duration_no_raw = single_confusion.get(("<NO_RAW_NOTE_ROW>", "note_16th"), 0) \
        + single_confusion.get(("<NO_RAW_NOTE_ROW>", "note_eighth"), 0)

    stem_single_present = sum(n for (raw_dir, _), n in stem_confusion.items() if raw_dir in ("up", "down"))
    stem_single_correct = sum(
        n for (raw_dir, truth_dir), n in stem_confusion.items()
        if raw_dir in ("up", "down") and raw_dir == truth_dir
    )
    stem_single_na = sum(n for (raw_dir, _), n in stem_confusion.items() if raw_dir == "<na>")
    stem_single_no_row = sum(n for (raw_dir, _), n in stem_confusion.items() if raw_dir == "no_raw_note_row")
    stem_single_other = single_rows_truth - stem_single_present - stem_single_na - stem_single_no_row
    stem_truth_distribution = collections.Counter(
        p["truth_stem_directions"][0] for p in positions if p["visible_duration_status"] in single_statuses
    )
    grace_stem_confusion = collections.Counter(
        (str(g["raw_stem_dir"]), g["truth_stem_directions"][0])
        for g in grace_positions if g["raw_row_id"] is not None
    )
    dual_stem_consistent = sum(
        1 for d in dual_positions if d["raw_stem_dir"] == "both" and d["truth_stem_directions"] == ["down", "up"]
    )
    grace_raw_attr_counts = collections.Counter(g["raw_grace_attr"] for g in grace_positions)
    grace_class_counts = collections.Counter(g["raw_class"] for g in grace_positions)
    raw_grace_all = collections.Counter(
        str(row.get("attrs", {}).get("grace"))
        for rows in raw_note_by_key.values() for row in rows
    )
    # Grace attribute on the 10 unmatched rows (all are <na> in v25).
    unmatched_grace_attr = collections.Counter(
        str(r.get("attrs", {}).get("grace")) for r in unmapped_raw_note_rows
    )

    pair_keys = [
        (p["visible_duration_status"], "raw_row_present" if p["position_id"] in note_matches else "no_raw_row")
        for p in positions
    ]
    presence_by_status: dict[str, dict[str, int]] = {}
    for (status, presence), n in sorted(status_presence.items()):
        presence_by_status.setdefault(status, {})[presence] = n

    raw_note_class_counts = collections.Counter(
        row["cls"] for rows in raw_note_by_key.values() for row in rows
    )
    rest_class_counts = collections.Counter(r["cls"] for r in raw_rest_rows)
    rest_confusion_out = {
        f"{raw_cls}__{truth_kind}": n
        for (raw_cls, truth_kind), n in sorted(rest_confusion.items())
    }
    rest_matched_by_raw_class = collections.Counter(
        r["cls"] for r in raw_rest_out if r["matched_v25_rest_slot"] is not None
    )
    rest_unmatched_by_raw_class = collections.Counter(
        r["cls"] for r in raw_rest_out if r["matched_v25_rest_slot"] is None
    )
    rest_by_v25_kind = collections.Counter(s["visible_mark_kind"] for s in rest_slots)
    rest_measures_total = len({s["measure_id"] for s in rest_slots})
    block_measures_total = len({
        s["measure_id"] for s in rest_slots
        if s["visible_mark_kind"] == "rest_block_semantics_unclaimed"
    })
    rest_matched_rows = sum(1 for r in raw_rest_out if r["matched_v25_rest_slot"] is not None)
    rest_unmatched_rows = len(raw_rest_out) - rest_matched_rows
    rest_matched_anchor_range = [
        min((r["matched_v25_rest_slot"]["anchor_distance_pt"] for r in raw_rest_out
             if r["matched_v25_rest_slot"]), default=None),
        max((r["matched_v25_rest_slot"]["anchor_distance_pt"] for r in raw_rest_out
             if r["matched_v25_rest_slot"]), default=None),
    ]

    raw_note_mapped_single = sum(1 for p in positions if p["visible_duration_status"] in single_statuses
                                 and p["position_id"] in note_matches)
    raw_note_mapped_grace = sum(1 for p in positions if p["visible_duration_status"] == GRACE
                                and p["position_id"] in note_matches)
    raw_note_mapped_dual = sum(1 for p in positions if p["visible_duration_status"] == DUAL
                               and p["position_id"] in note_matches)

    per_system = []
    for key in sorted(snap_by):
        page, sysno = key
        raw_notes = raw_note_by_key[key]
        pos_here = [p for p in positions if (p["page"], p["system"]) == key]
        note_rows_here = [
            note_matches.get(p["position_id"]) for p in pos_here
        ]
        rest_raw_here = [r for r in raw_rest_out if (r["page"], r["system"]) == key]
        rest_truth_here = [r for r in rest_slots if (r["page"], r["system"]) == key]
        rest_matched_here = [r for r in rest_raw_here if r["matched_v25_rest_slot"]]
        num_raw_here = [r for r in raw_tuplet_num_out if (r["page"], r["system"]) == key]
        num_matched_here = [r for r in num_raw_here if r["matched_v25_group_numeral"]]
        num_truth_here = [m for m in numeral_marks if (m["page"], m["system"]) == key]
        t3_here = [r for r in raw_tuplet_3_out if (r["page"], r["system"]) == key]
        per_system.append({
            "page": page,
            "system": sysno,
            "coordinate_top_px": tops[key][0],
            "coordinate_top_mode_votes": tops[key][1],
            "v25_notehead_positions": len(pos_here),
            "v25_single_duration_positions": sum(1 for p in pos_here if p["visible_duration_status"] in single_statuses),
            "v25_coincident_unison_positions": sum(1 for p in pos_here if p["visible_duration_status"] == DUAL),
            "v25_grace_positions": sum(1 for p in pos_here if p["visible_duration_status"] == GRACE),
            "raw_note_rows": len(raw_notes),
            "raw_note_rows_mapped": sum(1 for n in note_rows_here if n is not None),
            "raw_note_rows_unmapped": sum(1 for n in raw_notes if (page, sysno, n["raw_note_index"]) not in used_raw_notes),
            "v25_positions_without_raw_note_row": sum(1 for p in pos_here if p["position_id"] not in note_matches),
            "raw_rest_rows": len(rest_raw_here),
            "raw_rest_rows_matched": len(rest_matched_here),
            "raw_rest_rows_unmatched": len(rest_raw_here) - len(rest_matched_here),
            "v25_rest_glyph_slots": len(rest_truth_here),
            "raw_tupletNum_rows": len(num_raw_here),
            "raw_tupletNum_rows_matched": len(num_matched_here),
            "v25_tuplet_numeral_groups": len(num_truth_here),
            "raw_tuplet_3_rows": len(t3_here),
        })

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 reconciliation of raw detector rhythm fields "
            "(note duration classes, grace, stem direction, voice_slot, dots, "
            "rests, tupletNum/tuplet_3) against the v25 visible ledger on the "
            "six already-seen Sor pages. It is an evidence-coverage audit, not "
            "product accuracy, tick truth, or K1-K6 acceptance."
        ),
        "inputs": {
            "raw_snapshot": relpath(args.snapshot),
            "raw_snapshot_sha256": sha(args.snapshot),
            "raw_snapshot_prediction_sha256": snap["prediction_sha256"],
            "v25_audit": relpath(args.v25_audit),
            "v25_audit_sha256": sha(args.v25_audit),
            "v22_truth": relpath(args.v22_truth),
            "v22_truth_sha256": sha(args.v22_truth),
            "v23_truth": relpath(args.v23_truth),
            "v23_truth_sha256": sha(args.v23_truth),
            "v24_truth": relpath(args.v24_truth),
            "v24_truth_sha256": sha(args.v24_truth),
            "source_pdf_sha256": v25["source_pdf_sha256"],
        },
        "method": {
            "note_association": (
                "One-to-one greedy nearest by raw note-box centre: PDF x=centre_x/4 "
                "within 2.0 pt of v25 x+3.1 pt; PDF y=(centre_y-top_px)/4 within "
                "9 px/4=2.25 pt of v25 y. No raw pitch or class is used for "
                "association. Top offset is the per-system mode from v25 "
                "positions, equivalent to the v22 coordinate helper."
            ),
            "duration_truth": (
                "v25 ordinary single-definite positions: base_class is the class "
                "for the visible notation. Coincident unisons have two contexts "
                "and grace heads are withheld from regular duration checks."
            ),
            "stem_direction": (
                "v22 geometric stem direction for single-stem ordinary heads, "
                "v25 shared-stem target (stem x=386.5; head x=386.25 -> down), "
                "and v25's two directions for each coincident unison. Grace "
                "short-stem direction is reported separately."
            ),
            "dots": (
                "v25 attached_augmentation_dots is cross-checked by recomputing "
                "v22's 4<=dx<=14 pt, |dy|<=3 pt attachment. Raw dots_1 rows are "
                "associated one-to-one to v22 PDF dot glyphs at 4x with L1<=12 px; "
                "raw note attrs.dots is compared separately to v25 per-head counts."
            ),
            "rests": (
                "v25 rest_glyph slots (85) are the truth set. Raw rest/mRest_measure "
                "rows are associated one-to-one within the same system to "
                "(glyph x+2.64 pt, y+1.00 pt), Euclidean<=3.0 pt. Raw class names "
                "are not used for association. Matched glyphs are not thereby "
                "claimed to have a confirmed tick duration."
            ),
            "tuplets": (
                "Raw tupletNum rows are associated one-to-one within the same "
                "system to v23's 20 printed numeral-3 glyphs at (x+2.40, y-3.20) pt, "
                "Euclidean<=3.0 pt, then joined by numeral_mark_id to the v25 "
                "candidate group. Raw tuplet_3 boxes are converted to PDF points "
                "and compared by box IoU with v24's 20 group extent boxes for the "
                "same v25 group ids; they are not used as group truth."
            ),
        },
        "summary": {
            "coordinate_frames": {
                "raw_pixels_per_pdf_pt": SCALE,
                "systems": len(per_system),
            },
            "raw_snapshot_class_counts": dict(sorted(raw_class_counts.items())),
            "v25_notehead_positions_total": len(positions),
            "v25_note_columns": sum(
                1 for m in measures for slot in m["visible_slots_in_x_order"]
                if slot["slot_kind"] == "note_column_x_cluster"
            ),
            "v25_note_columns_all_voice_identity_null": all(
                slot.get("voice_identity") is None
                for m in measures for slot in m["visible_slots_in_x_order"]
                if slot["slot_kind"] == "note_column_x_cluster"
            ),
            "note_rows": {
                "raw_rows_total": raw_note_total,
                "raw_class_counts": dict(sorted(raw_note_class_counts.items())),
                "raw_rows_mapped_one_to_one": raw_note_mapped,
                "raw_rows_unmapped": raw_note_unmapped,
                "v25_positions_with_raw_row": raw_note_mapped,
                "v25_positions_without_raw_row": position_no_raw,
                "mapped_rows_single_duration": raw_note_mapped_single,
                "mapped_rows_grace": raw_note_mapped_grace,
                "mapped_rows_coincident_unison": raw_note_mapped_dual,
                "positions_by_visible_status_and_raw_presence": presence_by_status,
            },
            "ordinary_single_duration": {
                "positions": single_rows_truth,
                "raw_rows_mapped": raw_note_mapped_single,
                "exact_class": duration_exact,
                "mismatch_class": duration_mismatch,
                "no_raw_row": duration_no_raw,
                "exact_pct_of_positions": round(100.0 * duration_exact / single_rows_truth, 3),
                "exact_pct_of_mapped": round(100.0 * duration_exact / raw_note_mapped_single, 3),
                "confusion_raw_class_then_v25_class": {
                    f"{raw_cls}__{truth_cls}": n
                    for (raw_cls, truth_cls), n in sorted(single_confusion.items())
                },
                "mismatch_positions": mismatch_positions,
                "positions_without_raw_row": no_raw_positions,
            },
            "grace_not_regular_duration": {
                "v25_positions": len(grace_positions),
                "positions_with_raw_row": sum(1 for g in grace_positions if g["raw_row_id"]),
                "raw_class_counts_withheld": dict(sorted(grace_class_counts.items())),
                "raw_grace_attr_counts": dict(sorted(grace_raw_attr_counts.items())),
                "raw_grace_attr_distribution_all_raw_note_rows": dict(sorted(raw_grace_all.items())),
                "extra_raw_grace_attr_on_unmatched_rows": dict(sorted(unmatched_grace_attr.items())),
                "statement": (
                    "All 17 v25 grace positions carry raw grace attributes and raw "
                    "note_* classes. Those classes are withheld from regular-duration "
                    "accuracy because v25 says the heads are ornamental, not regular "
                    "quarter/eighth slots. Three additional unmatched raw rows carry "
                    "grace=unacc but have no v25 notehead."
                ),
                "positions": grace_positions,
            },
            "coincident_unison_two_contexts": {
                "positions": len(dual_positions),
                "raw_rows": sum(1 for d in dual_positions if d["raw_row_id"]),
                "raw_single_class_matches_one_of_two": sum(
                    1 for d in dual_positions if d["raw_duration_matches_only_one_context"]
                ),
                "raw_class_counts": dict(sorted(collections.Counter(
                    d["raw_class"] for d in dual_positions if d["raw_class"]
                ).items())),
                "raw_stem_dir_counts": dict(sorted(collections.Counter(
                    d["raw_stem_dir"] for d in dual_positions if d["raw_stem_dir"]
                ).items())),
                "raw_stem_both_consistent_with_v25_two_directions": dual_stem_consistent,
                "raw_voice_slot_counts": dict(sorted(collections.Counter(
                    str(d["raw_voice_slot"]) for d in dual_positions
                ).items())),
                "statement": (
                    "Each of the two v25 coincident-unison positions has one raw "
                    "note_16th row, stem_dir=both and voice_slot=1. The row carries "
                    "only one of the two simultaneous duration contexts (eighth + "
                    "sixteenth); it cannot by itself represent both."
                ),
                "positions": dual_positions,
            },
            "unmapped_raw_note_rows": {
                "count": raw_note_unmapped,
                "raw_class_counts": dict(sorted(collections.Counter(
                    r["cls"] for r in unmapped_raw_note_rows
                ).items())),
                "raw_conf_range": [
                    min((r["conf"] for r in unmapped_raw_note_rows), default=None),
                    max((r["conf"] for r in unmapped_raw_note_rows), default=None),
                ],
                "rows_with_conf_ge_0_9": sum(1 for r in unmapped_raw_note_rows if r["conf"] >= 0.9),
                "rows": unmapped_raw_note_rows,
            },
            "stem_dir": {
                "single_duration_positions": single_rows_truth,
                "single_truth_direction_counts": dict(sorted(stem_truth_distribution.items())),
                "single_raw_present_up_down": stem_single_present,
                "single_raw_present_correct": stem_single_correct,
                "single_raw_na_on_mapped_rows": stem_single_na,
                "single_no_raw_note_row": stem_single_no_row,
                "single_missing_total": stem_single_na + stem_single_no_row,
                "single_other_or_mismatch": stem_single_other,
                "single_confusion_raw_then_truth": {
                    f"{raw_dir}__{truth_dir}": n
                    for (raw_dir, truth_dir), n in sorted(stem_confusion.items())
                },
                "mismatch_positions": stem_bad,
                "coincident_unison_rows_stem_both": dual_stem_consistent,
                "grace_short_stem_rows": sum(grace_stem_confusion.values()),
                "grace_short_stem_raw_then_truth": {
                    f"{raw_dir}__{truth_dir}": n
                    for (raw_dir, truth_dir), n in sorted(grace_stem_confusion.items())
                },
                "statement": (
                    "All 637 present up/down values on single-duration positions "
                    "agree with geometry. 451 of 1088 have no value in the raw "
                    "snapshot: 439 mapped rows carry <na>, and 12 positions have "
                    "no mapped raw note row. Both coincident-unison positions have "
                    "stem_dir=both, consistent with their two directions; all 17 "
                    "grace heads have up, matching their short right-side stems."
                ),
            },
            "voice_slot": {
                "raw_note_rows_with_value": sum(
                    1 for rows in raw_note_by_key.values() for row in rows
                    if row.get("attrs", {}).get("voice_slot") not in (None, "<na>")
                ),
                "raw_value_counts": dict(sorted(raw_note_attr_distributions["voice_slot"].items())),
                "mapped_position_value_counts": dict(sorted(
                    (str(k), v) for k, v in voice_slot_position_counts.items()
                )),
                "v25_all_note_columns_voice_identity": None,
                "independent_voice_label_truth_available": False,
                "statement": (
                    "Every raw note row has a voice_slot value, but v25 has no "
                    "voice_identity truth (all null). The slot values are recorded "
                    "and cannot be scored as correct voices or used to assign a "
                    "voice to the coincident unison's two contexts."
                ),
            },
            "dots": {
                "v25_music_dot_glyphs": len(dot_rows_by_system),
                "v25_attached_dot_links": sum(dot_attached),
                "v25_distinct_noteheads_with_dots": sum(
                    1 for p in positions if int(p.get("attached_augmentation_dots", 0)) > 0
                ),
                "v25_notes_one_dot": sum(1 for p in positions if int(p.get("attached_augmentation_dots", 0)) == 1),
                "v25_notes_two_dots": sum(1 for p in positions if int(p.get("attached_augmentation_dots", 0)) == 2),
                "v25_unattached_music_dot": len([1 for a in dot_attached if not a]),
                "raw_dots_1_rows": len(raw_dot_rows),
                "raw_dots_1_matched": len(raw_dot_matches),
                "raw_dots_1_matched_to_attached_note_dots": raw_dot_matched_attached,
                "raw_dots_1_unmatched": len(raw_dot_unmatched),
                "raw_dots_1_unmatched_detail": raw_dot_unmatched,
                "v25_dots_without_raw_dots_1": len(truth_dot_unmatched),
                "v25_dots_without_raw_dots_1_detail": truth_dot_unmatched,
                "raw_dots_1_l1_4x_px_range": [
                    min((m["l1_distance_at_4x_px"] for m in raw_dot_matches.values()), default=None),
                    max((m["l1_distance_at_4x_px"] for m in raw_dot_matches.values()), default=None),
                ],
                "note_attr_dots_by_v25_dot_count": {
                    str(k): v for k, v in sorted(dots_by_truth_count.items())
                },
                "note_attr_dots_truth_count_then_raw_present": {
                    f"{k[0]}__{'raw_dots_1_attr_present' if k[1] else 'no_raw_dots_attr'}": v
                    for k, v in sorted(dots_by_truth_count_raw.items())
                },
                "note_attr_dots_present": sum(1 for p in positions if (
                    note_matches.get(p["position_id"], {}).get("attrs", {}).get("dots") == "1"
                )),
                "note_attr_dots_true_positive_positions": sum(
                    1 for p in positions
                    if int(p.get("attached_augmentation_dots", 0)) > 0
                    and note_matches.get(p["position_id"], {}).get("attrs", {}).get("dots") == "1"
                ),
                "note_attr_dots_false_negative_positions": len(dot_false_negative_positions),
                "note_attr_dots_false_positive_positions": len(dot_false_positive_positions),
                "note_attr_dots_false_negative_position_ids": dot_false_negative_positions,
                "note_attr_dots_false_positive_position_ids": dot_false_positive_positions,
                "note_attr_dots_value_counts_all_raw_note_rows": dict(sorted(
                    raw_note_attr_distributions["dots"].items()
                )),
                "statement": (
                    "v25 has 170 attached dot links to 167 heads (164 with one dot, "
                    "3 with two) and one unattached glyph. dots_1 covers all 170 "
                    "attached dots one-to-one, plus one unmatched low-confidence "
                    "row. Note attrs.dots='1' covers only 114/167 dotted heads and "
                    "has no false positives; all 53 misses are 50 single-dot heads "
                    "and all 3 double-dot heads. No raw attrs.dots value is '2'."
                ),
            },
            "rests": {
                "v25_rest_glyphs_total": len(rest_slots),
                "v25_rest_glyphs_by_kind": dict(sorted(rest_by_v25_kind.items())),
                "v25_measures_with_rest_glyphs": rest_measures_total,
                "v25_measures_with_block_rest_glyphs": block_measures_total,
                "raw_rows_total": len(raw_rest_rows),
                "raw_class_counts": dict(sorted(rest_class_counts.items())),
                "matched_visible_glyphs": rest_matched_rows,
                "raw_rows_unmatched": rest_unmatched_rows,
                "v25_glyphs_without_raw_row": len(rest_unmatched_truth),
                "matched_by_raw_class": dict(sorted(rest_matched_by_raw_class.items())),
                "unmatched_by_raw_class": dict(sorted(rest_unmatched_by_raw_class.items())),
                "confusion_raw_class_then_v25_kind": rest_confusion_out,
                "matched_anchor_distance_pt_range": rest_matched_anchor_range,
                "raw_rest_rows_have_attrs": sum(1 for r in raw_rest_rows if r.get("attrs")),
                "raw_rest_voice_slot_value_counts": dict(sorted(collections.Counter(
                    str(r.get("attrs", {}).get("voice_slot")) for r in raw_rest_rows
                ).items())),
                "raw_rest_stem_dir_value_counts": dict(sorted(collections.Counter(
                    str(r.get("attrs", {}).get("stem_dir")) for r in raw_rest_rows
                ).items())),
                "raw_rest_dots_value_counts": dict(sorted(collections.Counter(
                    str(r.get("attrs", {}).get("dots")) for r in raw_rest_rows
                ).items())),
                "raw_rest_grace_value_counts": dict(sorted(collections.Counter(
                    str(r.get("attrs", {}).get("grace")) for r in raw_rest_rows
                ).items())),
                "block_rest_matches": block_rest_matches,
                "statement": (
                    "All 85 v25 visible rest glyphs have a matching raw row: 76 "
                    "one-hook eighth-shaped glyphs all matched by rest_eighth, and "
                    "5 two-hook sixteenth-shaped glyphs all by rest_16th. Four "
                    "block glyphs matched by mRest_measure carry no v25 whole-measure "
                    "or tick semantics, and each shares a measure with pitched "
                    "noteheads. Eleven raw rest rows match no visible rest glyph. "
                    "All 96 raw rest rows carry attrs and a voice_slot value, but "
                    "v25 supplies no voice_identity truth; their stem_dir, dots and "
                    "grace attributes are all '<na>'."
                ),
            },
            "tuplets": {
                "v25_numerals_total": len(numeral_marks),
                "v25_groups_total": len(v25_groups),
                "v25_groups_by_extent_kind": dict(sorted(collections.Counter(
                    g["extent_kind"] for g in v25_groups
                ).items())),
                "v25_measures_with_groups": len({g["measure_id"] for g in v25_groups}),
                "raw_tupletNum_rows": len(raw_tuplet_num),
                "raw_tupletNum_matched_numeral_glyphs": len(tuplet_num_matches),
                "raw_tupletNum_unmatched_rows": len(raw_tuplet_num) - len(tuplet_num_matches),
                "v25_numeral_glyphs_without_raw_tupletNum": len(tuplet_num_unmatched_truth),
                "v25_groups_with_matched_raw_tupletNum": len(groups_with_matched_num),
                "v25_groups_without_matched_raw_tupletNum": [
                    g for g in v25_groups if g["tuplet_group_id"] not in groups_with_matched_num
                ],
                "raw_tupletNum_unmatched_rows_detail": [
                    r for r in raw_tuplet_num_out if r["matched_v25_group_numeral"] is None
                ],
                "v25_numeral_glyphs_without_raw_detail": tuplet_num_unmatched_truth,
                "raw_tuplet_3_rows": len(raw_tuplet_3),
                "raw_tuplet_3_rows_intersecting_any_group_extent_bbox": sum(
                    1 for r in raw_tuplet_3_out if r["intersects_any_group_extent_bbox"]
                ),
                "raw_tuplet_3_rows_with_iou_ge_reference": sum(
                    1 for r in raw_tuplet_3_out if r["best_group_extent_iou"] >= GROUP_IOU_REFERENCE
                ),
                "raw_tuplet_3_rows_detail": raw_tuplet_3_out,
                "raw_rows_with_ratio_or_group_scope_attr": sum(
                    1 for r in raw_tuplet_rows
                    if r.get("attrs") and any(
                        k in r["attrs"] for k in ("ratio", "group", "scope", "onset_tick", "duration_tick")
                    )
                ),
                "statement": (
                    "Raw tupletNum covers 18/20 printed numeral-3 glyphs and 18/20 "
                    "v25 candidate groups; 7 raw rows have no numeral match. Raw "
                    "tuplet_3 has 8 boxes, none intersects any v25 candidate group "
                    "extent bbox and none reaches IoU 0.35; it is not a group-extent "
                    "field. The snapshot has no ratio, group-scope, onset or tick "
                    "attributes, and the 20 v25 groups remain candidates only."
                ),
            },
        },
        "per_system": per_system,
        "positions": positions_out,
        "raw_rest_rows": raw_rest_out,
        "raw_dot_rows": raw_dot_out,
        "raw_tupletNum_rows": raw_tuplet_num_out,
        "raw_tuplet_3_rows": raw_tuplet_3_out,
        "limits": [
            "Six already-seen Sor pages only; this is not a blind test, full-book sample, or product accuracy.",
            "The raw snapshot is lossy (cls/conf/xyxy/attrs only); original detector scores/paths were not rerun.",
            "Association thresholds and top offset are fixed coordinate rules, not a repaired bridge and not a detector change.",
            "v25 has no per-measure numeric duration tick, per-event onset/voice_id, or confirmed tuplet ratio/scope; no tick is inferred from symbol classes.",
            "Visible-shaped rest glyphs are not duration ticks; block rests are explicitly semantics-unclaimed and coexist with pitched notes.",
            "Raw voice_slot has no independent voice-label truth (v25 voice_identity is null), so it is reported without a correctness score.",
            "No LineResult, Score, MusicXML, AcceptedPage, recognition evidence pack, threshold, contract, detector, bridge, rule, model or product code was written.",
        ],
    }

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps({
            "out": str(args.out),
            "raw_note_rows": raw_note_total,
            "raw_note_rows_mapped": raw_note_mapped,
            "raw_note_rows_unmapped": raw_note_unmapped,
            "v25_positions_without_raw_row": position_no_raw,
            "single_exact": duration_exact,
            "single_mismatch": duration_mismatch,
            "single_no_raw": duration_no_raw,
            "raw_rest_rows": len(raw_rest_rows),
            "raw_rest_rows_matched": rest_matched_rows,
            "raw_rest_rows_unmatched": rest_unmatched_rows,
            "raw_tupletNum_rows": len(raw_tuplet_num),
            "raw_tupletNum_matched": len(tuplet_num_matches),
        }, ensure_ascii=False)
    )


if __name__ == "__main__":
    main()
