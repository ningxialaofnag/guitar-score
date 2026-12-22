#!/usr/bin/env python3
"""Audit raw detector rhythm-adjacent fields against independent PDF truth.

Python standard library only.  Reads the committed v20 raw-field snapshot and
v22 PDF-vector/glyph truth.  It is a research feasibility audit for V21-203:
it checks a bounded subset (augmentation dots, beamed note duration classes,
stem direction) and writes no LineResult, Score, MusicXML or evidence pack.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import statistics
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
TRUTH = HERE / "sor-rhythm-truth-v22.json"
SCHEMA = "guitar-score.recognition.v22.rhythm-field-audit/1"
SCALE_X_OFFSET_PT = 3.1
DOT_X_OFFSET_PX = 5.0
DOT_MATCH_MAX_L1_PX = 12.0
RAW_Y_TOL_PX = 9.0
COL_TOL = 2.0
STEM_TOUCH_PT = 4.0
STEM_X_MIN = -0.7
STEM_X_MAX = 9.2
BEAM_X_TOL_PT = 0.6
BEAM_Y_TOL_PT = 3.0


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def columns_truth(system: dict) -> list[dict]:
    notes = [
        dict(note, key=(round(note["x_pt"], 2), round(note["y_pt"], 2), note["glyph"]))
        for note in system["noteheads"]
    ]
    notes.sort(key=lambda n: (n["x_pt"], n["y_pt"], n["glyph"]))
    raw_groups: list[list[float]] = []
    for x in sorted({n["x_pt"] for n in notes}):
        if not raw_groups or x - raw_groups[-1][-1] > COL_TOL:
            raw_groups.append([x])
        else:
            raw_groups[-1].append(x)
    cols = []
    for group in raw_groups:
        cx = float(statistics.median(group))
        members = [n for n in notes if abs(n["x_pt"] - cx) <= COL_TOL + 0.01]
        cols.append({"x": cx, "members": members, "stems": []})
    return cols


def attach_stems_and_beams(system: dict, cols: list[dict]) -> None:
    beams = system["beam_segments"]
    for stem in system["stems"]:
        sx = float(stem["x_pt"])
        sy0, sy1 = float(stem["y0_pt"]), float(stem["y1_pt"])
        best = None
        for ci, col in enumerate(cols):
            dx = sx - col["x"]
            if not (STEM_X_MIN <= dx <= STEM_X_MAX):
                continue
            if not any(sy0 - STEM_TOUCH_PT <= n["y_pt"] <= sy1 + STEM_TOUCH_PT for n in col["members"]):
                continue
            # Up stems sit about 5.4 pt right of the head origin; down stems
            # sit about 0.2 pt right of it in this engraving.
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


def touching_stems(note: dict, col: dict) -> list[dict]:
    y = float(note["y_pt"])
    return [
        s for s in col["stems"]
        if float(s["y0_pt"]) - STEM_TOUCH_PT <= y <= float(s["y1_pt"]) + STEM_TOUCH_PT
    ]


def note_truth(system: dict) -> tuple[list[dict], dict, dict]:
    cols = columns_truth(system)
    attach_stems_and_beams(system, cols)
    truth_by_note: dict[tuple, dict] = {}
    beam_class = {1: "note_eighth", 2: "note_16th", 3: "note_32nd"}
    for col in cols:
        for note in col["members"]:
            if note["glyph"] != "œ":
                continue
            touch = touching_stems(note, col)
            item = {"col_x": col["x"], "touching_stems": len(touch)}
            if len(touch) == 1:
                stem = touch[0]
                item["stem"] = stem
                item["direction"] = "up" if stem["x_pt"] - col["x"] > 2.0 else "down"
                item["beam_count"] = stem["beam_count"]
                item["duration_class"] = beam_class.get(stem["beam_count"])
            else:
                item["direction"] = None
                item["beam_count"] = None
                item["duration_class"] = None
            truth_by_note[note["key"]] = item
    return cols, truth_by_note, {
        "normal_noteheads": sum(1 for n in system["noteheads"] if n["glyph"] == "œ"),
        "grace_noteheads": sum(1 for n in system["noteheads"] if n["glyph"] == "ä"),
    }


def dot_attachment(system: dict) -> tuple[set[tuple], list[dict]]:
    attached_keys: set[tuple] = set()
    details = []
    for dot in system["dots"]:
        candidates = []
        for note in system["noteheads"]:
            dx = float(dot["x_pt"]) - float(note["x_pt"])
            dy = float(dot["y_pt"]) - float(note["y_pt"])
            if 4.0 <= dx <= 14.0 and abs(dy) <= 3.0:
                key = (round(note["x_pt"], 2), round(note["y_pt"], 2), note["glyph"])
                candidates.append((abs(dy), abs(dx - 8.0), key))
        if candidates:
            best = min(candidates)
            attached_keys.add(best[2])
            details.append({"attached": True, "note_key": list(best[2])})
        else:
            details.append({"attached": False, "note_key": None})
    return attached_keys, details


def estimate_top_px(raw_rows: list[dict], cols: list[dict], scale: float) -> tuple[int, int]:
    hist: collections.Counter[int] = collections.Counter()
    for row in raw_rows:
        x0, y0, x1, y1 = row["xyxy"]
        cx = (float(x0) + float(x1)) / 2.0 / scale
        cy = (float(y0) + float(y1)) / 2.0
        col = min(cols, key=lambda c: abs(cx - (c["x"] + SCALE_X_OFFSET_PT)))
        for note in col["members"]:
            hist[int(round(cy - scale * float(note["y_pt"])))] += 1
    top, count = max(hist.items(), key=lambda kv: kv[1])
    return top, count


def map_raw_note(row: dict, cols: list[dict], top_px: int, scale: float):
    x0, y0, x1, y1 = row["xyxy"]
    cx = (float(x0) + float(x1)) / 2.0 / scale
    cy_abs = (float(y0) + float(y1)) / 2.0 - top_px
    best = None
    for col in cols:
        dx = cx - (col["x"] + SCALE_X_OFFSET_PT)
        if abs(dx) > 2.0:
            continue
        for note in col["members"]:
            dy = cy_abs - scale * float(note["y_pt"])
            if abs(dy) <= RAW_Y_TOL_PX:
                score = abs(dx) + abs(dy) / scale
                if best is None or score < best[0]:
                    best = (score, col, note)
    if best is None:
        return None
    return {"col": best[1], "note": best[2]}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "rhythm-field-audit.json")
    args = ap.parse_args()

    snapshot = json.loads(args.snapshot.read_text())
    truth = json.loads(args.truth.read_text())
    if snapshot.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if truth.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong rhythm truth schema")
    scale = float(truth["pdf_px_per_pt"])
    snapshot_by_key = {(int(s["page"]), int(s["system"])): s for s in snapshot["systems"]}
    truth_by_key = {(int(s["page"]), int(s["system"])): s for s in truth["systems"]}
    if set(snapshot_by_key) != set(truth_by_key):
        raise SystemExit("snapshot/truth system sets differ")

    dot_total = dot_attached = dot_unique_notes = 0
    raw_dot_total = raw_dot_matched = raw_dot_matched_attached = 0
    duration_confusion: collections.Counter[tuple[str, str]] = collections.Counter()
    duration_withheld: collections.Counter[str] = collections.Counter()
    stem_confusion: collections.Counter[tuple[str, str]] = collections.Counter()
    voice_by_direction: collections.Counter[tuple[str, str]] = collections.Counter()
    attr_dot_confusion: collections.Counter[tuple[bool, bool]] = collections.Counter()
    mismatch_duration = []
    raw_dot_unmatched = []
    truth_dot_unmatched = []
    per_system = []

    for key in sorted(truth_by_key):
        page, system_no = key
        ts = truth_by_key[key]
        rs = snapshot_by_key[key]
        cols, truth_notes, glyph_counts = note_truth(ts)
        attached_keys, dot_details = dot_attachment(ts)
        dot_total += len(ts["dots"])
        dot_attached += sum(1 for d in dot_details if d["attached"])
        dot_unique_notes += len(attached_keys)
        raw_rows = rs["detections"]
        raw_notes = [r for r in raw_rows if str(r["cls"]).startswith("note_")]
        raw_dots = [r for r in raw_rows if r["cls"] == "dots_1"]
        raw_dot_total += len(raw_dots)
        top_px, top_votes = estimate_top_px(raw_notes, cols, scale)

        # -- dots: one-to-one greedy matching by mapped PDF dot centre --
        pairs = []
        for ri, row in enumerate(raw_dots):
            x0, y0, x1, y1 = row["xyxy"]
            cx = (float(x0) + float(x1)) / 2.0
            cy = (float(y0) + float(y1)) / 2.0
            for di, dot in enumerate(ts["dots"]):
                ex = scale * float(dot["x_pt"]) + DOT_X_OFFSET_PX
                ey = scale * float(dot["y_pt"]) + top_px
                dist = abs(cx - ex) + abs(cy - ey)
                if dist <= DOT_MATCH_MAX_L1_PX:
                    pairs.append((dist, ri, di))
        used_raw: set[int] = set()
        used_truth: set[int] = set()
        dot_matches_this_system = 0
        for _dist, ri, di in sorted(pairs):
            if ri in used_raw or di in used_truth:
                continue
            used_raw.add(ri)
            used_truth.add(di)
            dot_matches_this_system += 1
            raw_dot_matched += 1
            if dot_details[di]["attached"]:
                raw_dot_matched_attached += 1
        for ri, row in enumerate(raw_dots):
            if ri not in used_raw:
                raw_dot_unmatched.append({
                    "page": page, "system": system_no, "raw_dots_index": ri,
                    "box": row["xyxy"], "conf": row["conf"],
                })
        for di, dot in enumerate(ts["dots"]):
            if di not in used_truth:
                truth_dot_unmatched.append({
                    "page": page, "system": system_no,
                    "x_pt": dot["x_pt"], "y_pt": dot["y_pt"],
                    "note_attached": dot_details[di]["attached"],
                })

        # -- raw notes mapped to noteheads by x/y geometry; then three checks --
        raw_mapped = raw_unmapped = 0
        dur_eval = dur_ok = stem_eval = stem_present = stem_present_ok = 0
        stem_missing = 0
        for ri, row in enumerate(raw_rows):
            if not str(row["cls"]).startswith("note_"):
                continue
            mapped = map_raw_note(row, cols, top_px, scale)
            if mapped is None:
                raw_unmapped += 1
                continue
            raw_mapped += 1
            note = mapped["note"]
            note_key = note["key"]
            assert note_key in truth_notes or note["glyph"] == "ä"
            attrs = row.get("attrs", {})

            is_dotted = note_key in attached_keys
            raw_attr_dot = attrs.get("dots") == "1"
            attr_dot_confusion[(is_dotted, raw_attr_dot)] += 1

            if note["glyph"] == "ä" or attrs.get("grace") not in ("<na>", None):
                duration_withheld["grace"] += 1
                continue
            item = truth_notes[note_key]
            duration_class = item.get("duration_class")
            if duration_class is not None:
                dur_eval += 1
                duration_confusion[(duration_class, str(row["cls"]))] += 1
                if duration_class == row["cls"]:
                    dur_ok += 1
                else:
                    stem = item["stem"]
                    mismatch_duration.append({
                        "page": page, "system": system_no,
                        "raw_detection_index": ri,
                        "raw_box": row["xyxy"],
                        "raw_class": row["cls"],
                        "truth_class": duration_class,
                        "truth_beam_count": item["beam_count"],
                        "truth_note_pt": [note["x_pt"], note["y_pt"]],
                        "column_x_pt": item["col_x"],
                        "stem_pt": [stem["x_pt"], stem["y0_pt"], stem["y1_pt"]],
                        "raw_attrs": attrs,
                    })
            elif item["touching_stems"] == 0:
                duration_withheld["no_touching_stem"] += 1
            elif item["touching_stems"] > 1:
                duration_withheld["multiple_touching_stems"] += 1
            elif item["beam_count"] == 0:
                duration_withheld["zero_beam_quarter_vs_unflagged_eighth"] += 1
            else:
                duration_withheld["other_no_unambiguous_beam_class"] += 1

            # Stem direction may be checked even for a zero-beam stem.
            if item.get("direction") is not None:
                stem_eval += 1
                raw_value = str(attrs.get("stem_dir"))
                stem_confusion[(item["direction"], raw_value)] += 1
                voice_by_direction[(item["direction"], str(attrs.get("voice_slot")))] += 1
                if raw_value in ("up", "down"):
                    stem_present += 1
                    if raw_value == item["direction"]:
                        stem_present_ok += 1
                else:
                    stem_missing += 1

        per_system.append({
            "page": page, "system": system_no,
            "raw_note_rows": len(raw_notes),
            "raw_notes_mapped_to_truth_notehead": raw_mapped,
            "raw_notes_unmapped": raw_unmapped,
            "coordinate_top_px": top_px,
            "coordinate_top_mode_votes": top_votes,
            "glyph_counts": glyph_counts,
            "truth_dots": len(ts["dots"]),
            "truth_dots_attached_to_noteheads": sum(1 for d in dot_details if d["attached"]),
            "raw_dots_1_rows": len(raw_dots),
            "raw_dots_1_matched_to_truth_dot": dot_matches_this_system,
            "duration_evaluable_rows": dur_eval,
            "duration_correct_rows": dur_ok,
            "stem_direction_evaluable_rows": stem_eval,
            "stem_direction_raw_present": stem_present,
            "stem_direction_raw_present_correct": stem_present_ok,
            "stem_direction_raw_missing": stem_missing,
        })

    total_correct = sum(
        v for (t, r), v in duration_confusion.items() if t == r
    )
    duration_evaluable = sum(duration_confusion.values())
    stem_eval = sum(stem_confusion.values())
    stem_present = sum(v for (_, r), v in stem_confusion.items() if r in ("up", "down"))
    stem_present_ok = sum(v for (t, r), v in stem_confusion.items() if t == r and r in ("up", "down"))
    stem_missing = stem_eval - stem_present
    raw_note_rows = sum(s["raw_note_rows"] for s in per_system)
    mapped_note_rows = sum(s["raw_notes_mapped_to_truth_notehead"] for s in per_system)
    tp = attr_dot_confusion[(True, True)]
    fn = attr_dot_confusion[(True, False)]
    fp = attr_dot_confusion[(False, True)]
    tn = attr_dot_confusion[(False, False)]

    result = {
        "schema": SCHEMA,
        "scope": (
            "Research feasibility audit for V21-203 rhythm-adjacent raw fields on "
            "the six seen Sor pages. A bounded PDF-glyph/geometry subset only; "
            "not full rhythm, voice, rest, tie/slur or K1-K6 acceptance."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "rhythm_truth": str(args.truth.relative_to(REPO)),
            "rhythm_truth_sha256": sha(args.truth),
            "source_pdf_sha256": truth["source_pdf_sha256"],
            "raw_snapshot_prediction_sha256": snapshot["prediction_sha256"],
        },
        "method": {
            "scale": "truth PDF points to v20 raw pixels = 4.0 (2380 px / 595 pt)",
            "system_y_offset": (
                "per-system mode of raw-note-centre-y minus 4*PDF-note-y; "
                "used only for geometric association"
            ),
            "raw_note_columns": "PDF notehead x origins clustered within 2.0 pt",
            "stem_to_note": (
                "vertical PDF stroke item (0.5-pt stroke, 10–70 pt long) within "
                "-0.7..9.2 pt right of column x and touching a notehead y; "
                "expanded from multi-segment stroke objects"
            ),
            "beam_count": (
                "number of PDF black filled 1-/4-item beam segments (4–15 pt band) "
                "crossing the stem x and overlapping its vertical range"
            ),
            "duration_truth_subset": (
                "normal filled notehead + exactly one touching PDF stem + beam count "
                "1/2/3 -> eighth/16th/32nd; beam count 0 is withheld"
            ),
            "augmentation_dot_truth": (
                "Type3 music-font '.' glyph to the right of a notehead: "
                "4 <= dx <= 14 pt and |dy| <= 3 pt; nearest such head"
            ),
            "raw_dot_match": (
                "one-to-one greedy by nearest mapped glyph centre; expected raw "
                "centre=(4*x_pt+5px, 4*y_pt+top_px); L1 threshold 12 px"
            ),
            "raw_note_to_truth": (
                "raw note-box centre x within 2 pt of column_x+3.1 pt and y residual "
                "<=9 px; no pitch/class label used for association"
            ),
        },
        "summary": {
            "systems": len(per_system),
            "pdf_notehead_glyph_counts": truth["counts"]["noteheads_by_glyph"],
            "raw_note_rows_total": raw_note_rows,
            "raw_note_rows_mapped_to_pdf_notehead": mapped_note_rows,
            "duration": {
                "evaluable_rows": duration_evaluable,
                "correct_rows": total_correct,
                "mismatch_rows": duration_evaluable - total_correct,
                "evaluable_correct_pct": round(100.0 * total_correct / duration_evaluable, 3),
                "coverage_of_raw_note_rows_pct": round(100.0 * duration_evaluable / raw_note_rows, 3),
                "confusion_truth_class_then_raw_class": {
                    f"{t}__{r}": v for (t, r), v in sorted(duration_confusion.items())
                },
                "withheld": dict(sorted(duration_withheld.items())),
                "mismatches": mismatch_duration,
                "not_claimed": (
                    "Only beamed-unambiguous filled-note classes are evaluated. "
                    "Zero-beam quarter-vs-unflagged-eighth, grace, ties, tuplets "
                    "and all non-beamed durations remain unvalidated."
                ),
            },
            "augmentation_dots": {
                "pdf_music_dot_glyphs": dot_total,
                "pdf_dots_attached_to_noteheads": dot_attached,
                "pdf_dots_not_attached_to_noteheads": dot_total - dot_attached,
                "unique_noteheads_with_dot": dot_unique_notes,
                "raw_dots_1_rows": raw_dot_total,
                "raw_dots_1_matched_to_pdf_dot": raw_dot_matched,
                "raw_dots_1_matched_to_note_attached_dot": raw_dot_matched_attached,
                "raw_dots_1_unmatched": raw_dot_unmatched,
                "pdf_dots_unmatched": truth_dot_unmatched,
                "note_attr_dots_vs_pdf_note_dot": {
                    "mapped_note_rows": tp + fn + fp + tn,
                    "true_dotted_notes": tp + fn,
                    "raw_attr_dots1_true_positive": tp,
                    "raw_attr_dots1_false_negative": fn,
                    "raw_attr_dots1_false_positive": fp,
                    "raw_attr_dots1_true_negative": tn,
                    "recall_pct": round(100.0 * tp / (tp + fn), 3) if tp + fn else None,
                    "precision_pct": round(100.0 * tp / (tp + fp), 3) if tp + fp else None,
                },
                "note_attr_vs_pdf_confusion": {
                    "truth_dotted__raw_dots1": tp,
                    "truth_dotted__raw_not_dots1": fn,
                    "truth_not_dotted__raw_dots1": fp,
                    "truth_not_dotted__raw_not_dots1": tn,
                },
            },
            "stem_direction": {
                "evaluable_rows": stem_eval,
                "raw_present_up_or_down": stem_present,
                "raw_present_and_correct": stem_present_ok,
                "raw_missing": stem_missing,
                "confusion_truth_direction_then_raw_value": {
                    f"{t}__{r}": v for (t, r), v in sorted(stem_confusion.items())
                },
                "voice_slot_by_truth_direction": {
                    f"{t}__voice_slot_{v}": n
                    for (t, v), n in sorted(voice_by_direction.items())
                },
                "voice_slot_claim": (
                    "Descriptive contingency only. No independent voice-number "
                    "truth was extracted; these counts do not validate voice_slot as voice identity."
                ),
            },
        },
        "per_system": per_system,
        "limits": [
            "The six pages are the already-seen Sor slice pages, not a new blind set or full book.",
            "Truth is read from the original PDF glyphs/drawings independently of the local detector, but shares the source PDF with v12 pitch truth.",
            "Only filled notehead glyphs appear in these six pages; half/whole-note or hollow-head truth is not covered.",
            "Beamed duration is validated for 845 unambiguous raw rows only; 260 other raw note rows are withheld for stated causes, including zero-beam quarter-vs-eighth ambiguity.",
            "Stem direction and beam layers are visual geometry, not known voice numbers. Raw voice_slot is only cross-tabulated.",
            "One PDF music-dot glyph is not attached to a notehead and is left without a rest-dot claim.",
            "Rests, ties/slurs, tuplets, time signatures, measure total duration and complete S3/S5 rhythm semantics are not verified.",
            "No frozen contract, detector/v12 bridge, threshold, product code, LineResult, Score, AcceptedPage or RecognitionEvidence was changed or produced.",
        ],
    }
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(
        f"duration={total_correct}/{duration_evaluable} "
        f"dots_raw_matched={raw_dot_matched}/{raw_dot_total} "
        f"dots_note_attr={tp}/{tp + fn} "
        f"stem_present={stem_present_ok}/{stem_present} missing={stem_missing}"
    )


if __name__ == "__main__":
    main()
