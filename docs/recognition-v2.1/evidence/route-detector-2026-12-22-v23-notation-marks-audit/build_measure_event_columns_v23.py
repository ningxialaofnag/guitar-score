#!/usr/bin/env python3
"""Build a read-only measure/event-column inventory from independent PDF truth.

This is a feasibility/research manifest for V21-203.  It is deliberately NOT
a LineResult, Score, MusicXML, AcceptedPage or RecognitionEvidence.  It groups
already-extracted PDF geometry by real barline intervals and measures how much
event-duration/voice/arc semantics remains unresolved.  It does not read or
change detector outputs and does not write product or contract files.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import importlib.util
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
RHYTHM_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
RHYTHM_AUDIT = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/audit_rhythm_fields_v22.py"
MEASURE_TRUTH = EV / "route-detector-2026-12-22-v21-measure-boundary-audit/sor-measure-truth.json"
MARKS_TRUTH = HERE / "sor-notation-marks-truth-v23.json"
PITCH_TRUTH = EV / "route-detector-2026-12-22-v12/sor-final/truth-details.json"
SCHEMA = "guitar-score.recognition.v23.measure-event-columns/1"
BARLINE_GROUP_GAP_PT = 8.0
UNRESOLVED_CLASS = "unresolved"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_rhythm_audit():
    spec = importlib.util.spec_from_file_location("v22_audit", RHYTHM_AUDIT)
    if spec is None or spec.loader is None:
        raise SystemExit("cannot load v22 audit helpers")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def group_x(values: list[float], gap: float = BARLINE_GROUP_GAP_PT) -> list[list[float]]:
    out: list[list[float]] = []
    for x in sorted(float(v) for v in values):
        if out and x - out[-1][-1] <= gap:
            out[-1].append(x)
        else:
            out.append([x])
    return out


def measure_spans(
    barline_strokes: list[float], first_note_x: float
) -> tuple[list[tuple[float | None, float, str]], bool]:
    """Turn v21 vector barline groups into true local measure intervals.

    In eight systems the first grouped barline is an opening system barline
    with no note to its left; it begins measure 0 and is not an extra measure.
    In the other systems the first group is the closing barline of measure 0.
    """
    boundaries = [min(g) for g in group_x(barline_strokes)]
    if not boundaries:
        raise SystemExit("system without truth barlines")
    opening = first_note_x > boundaries[0]
    if opening:
        spans = [
            (boundaries[i], boundaries[i + 1], f"interval_{i}_between_barlines")
            for i in range(len(boundaries) - 1)
        ]
    else:
        spans = [(None, boundaries[0], "interval_before_first_closing_barline")]
        spans += [
            (boundaries[i], boundaries[i + 1], f"interval_{i + 1}_between_barlines")
            for i in range(len(boundaries) - 1)
        ]
    return spans, opening


def measure_index_for_x(
    x: float, spans: list[tuple[float | None, float, str]]
) -> int:
    for i, (lo, hi, _label) in enumerate(spans):
        if (lo is None or lo <= x) and x < hi:
            return i
    raise SystemExit(f"x={x} outside all truth measure spans")


def note_duration_status(note: dict, item: dict) -> str:
    if note.get("glyph") == "ä":
        return "small_grace_head_duration_unresolved"
    if item.get("touching_stems") == 0:
        return "no_touching_stem"
    if int(item.get("touching_stems", 0)) > 1:
        return "multiple_touching_stems"
    if item.get("duration_class"):
        return str(item["duration_class"])
    if item.get("beam_count") == 0 and item.get("touching_stems") == 1:
        return "zero_beam_quarter_vs_unflagged_eighth_unresolved"
    return "other_beam_touch_pattern_unresolved"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--rhythm-truth", type=Path, default=RHYTHM_TRUTH)
    ap.add_argument("--measure-truth", type=Path, default=MEASURE_TRUTH)
    ap.add_argument("--marks-truth", type=Path, default=MARKS_TRUTH)
    ap.add_argument("--pitch-truth", type=Path, default=PITCH_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "measure-event-columns-v23.json")
    args = ap.parse_args()

    rhythm = json.loads(args.rhythm_truth.read_text())
    measure = json.loads(args.measure_truth.read_text())
    marks = json.loads(args.marks_truth.read_text())
    pitch_rows = json.loads(args.pitch_truth.read_text())
    v22 = load_rhythm_audit()
    if rhythm.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong rhythm truth schema")
    if measure.get("schema") != "guitar-score.recognition.v21.measure-truth/1":
        raise SystemExit("wrong measure truth schema")
    if marks.get("schema") != "guitar-score.recognition.v23.notation-marks-truth/1":
        raise SystemExit("wrong marks truth schema")
    if rhythm.get("source_pdf_sha256") != measure.get("source_pdf_sha256"):
        raise SystemExit("v21/v22 truth source PDF mismatch")
    if rhythm.get("source_pdf_sha256") != marks.get("source_pdf_sha256"):
        raise SystemExit("v22/v23 truth source PDF mismatch")

    pitch_by_key: dict[tuple[int, int, float, float], str] = {}
    for pg, rows in pitch_rows.items():
        for n in rows:
            pitch_by_key[
                (int(pg), int(n["sys"]), round(float(n["x"]), 2), round(float(n["y"]), 2))
            ] = str(n["pitch"])

    rhythm_by_key = {(int(s["page"]), int(s["system"])): s for s in rhythm["systems"]}
    marks_by_key = {(int(s["page"]), int(s["system"])): s for s in marks["systems"]}
    measure_by_key = {
        (int(p["page"]), int(s["system"])): s
        for p in measure["pages"]
        for s in p["systems"]
    }
    if not (set(rhythm_by_key) == set(marks_by_key) == set(measure_by_key)):
        raise SystemExit("truth system sets differ")

    counts = collections.Counter()
    note_status_counts = collections.Counter()
    column_status_counts = collections.Counter()
    rest_kind_counts = collections.Counter()
    per_system_out = []
    total_arcs = 0
    total_marks = 0
    missing_pitches = []

    for key in sorted(rhythm_by_key):
        page, system_no = key
        rs = rhythm_by_key[key]
        ms = measure_by_key[key]
        ts = marks_by_key[key]
        cols, truth_by_note, _glyph_counts = v22.note_truth(rs)
        attached_keys, _dot_details = v22.dot_attachment(rs)
        x_positions = sorted({float(c["x"]) for c in cols})
        if not x_positions:
            raise SystemExit(f"system {key} has no note columns")
        strokes = [float(x) for x in ms["barline_vertical_stroke_x_pt"]]
        spans, opening = measure_spans(strokes, x_positions[0])
        measures = [
            {
                "page": page,
                "system": system_no,
                "measure_index_in_system_0based": i,
                "left_boundary_x_pt": None if lo is None else round(float(lo), 3),
                "right_boundary_x_pt": round(float(hi), 3),
                "interval_rule": label,
                "events": [],
                "tuplet_numeral_3_marks": [],
            }
            for i, (lo, hi, label) in enumerate(spans)
        ]

        for col in cols:
            mx = measure_index_for_x(float(col["x"]), spans)
            members = []
            member_statuses = []
            for n in col["members"]:
                if n.get("glyph") == "ä":
                    # note_truth only builds duration items for ordinary glyphs.
                    status = "small_grace_head_duration_unresolved"
                    item = truth_by_note.get(n["key"], {})
                else:
                    item = truth_by_note[n["key"]]
                    status = note_duration_status(n, item)
                member_statuses.append(status)
                pitch_key = (
                    page, system_no, round(float(n["x_pt"]), 2), round(float(n["y_pt"]), 2)
                )
                truth_pitch = pitch_by_key.get(pitch_key)
                if truth_pitch is None:
                    missing_pitches.append(list(pitch_key))
                members.append({
                    "glyph": n["glyph"],
                    "x_pt": round(float(n["x_pt"]), 3),
                    "y_pt": round(float(n["y_pt"]), 3),
                    "truth_pitch": truth_pitch,
                    "duration_status": status,
                    "truth_stem_touching_count": item.get("touching_stems"),
                    "truth_stem_direction_geometry": item.get("direction"),
                    "truth_beam_count": item.get("beam_count"),
                    "truth_dotted": n["key"] in attached_keys,
                })
                note_status_counts[status] += 1
                counts["noteheads"] += 1
            # Column-level exact beam-class status only when every member has
            # the same known class. Dots are recorded but not converted to ticks.
            known_classes = {"note_eighth", "note_16th", "note_32nd"}
            if all(s in known_classes for s in member_statuses) and len(set(member_statuses)) == 1:
                col_status = member_statuses[0]
                column_status_counts["beam_class_known"] += 1
            else:
                col_status = UNRESOLVED_CLASS
                column_status_counts["unresolved"] += 1
            event = {
                "event_kind": "note_column",
                "column_x_pt": round(float(col["x"]), 3),
                "ordered_noteheads_top_to_bottom": sorted(members, key=lambda n: n["y_pt"]),
                "member_count": len(members),
                "beam_duration_class": None if col_status == UNRESOLVED_CLASS else col_status,
                "column_duration_status": col_status,
                "attached_dots_count": sum(1 for m in col["members"] if m["key"] in attached_keys),
                "voice_identity": None,
            }
            measures[mx]["events"].append(event)
            counts["note_columns"] += 1

        for m in ts["marks"]:
            mk = str(m["kind"])
            mx = measure_index_for_x(float(m["x_pt"]), spans)
            if mk.startswith("rest_"):
                rest_kind_counts[mk] += 1
                measures[mx]["events"].append({
                    "event_kind": "rest_glyph",
                    "mark_id": m["mark_id"],
                    "x_pt": m["x_pt"],
                    "y_pt": m["y_pt"],
                    "glyph_name": m["glyph_name"],
                    "visible_mark_kind": mk,
                    "duration_semantics": (
                        "one_hook_eighth_rest_glyph"
                        if mk == "rest_eighth_one_hook"
                        else "two_hook_sixteenth_rest_glyph"
                        if mk == "rest_sixteenth_two_hooks"
                        else "block_rest_glyph_duration_semantics_unclaimed"
                    ),
                    "augmentation_dots": None,
                    "tick_duration": None,
                })
                counts["rest_glyphs"] += 1
            elif mk == "tuplet_numeral_3":
                measures[mx]["tuplet_numeral_3_marks"].append({
                    "mark_id": m["mark_id"],
                    "x_pt": m["x_pt"],
                    "y_pt": m["y_pt"],
                    "glyph_name": m["glyph_name"],
                })
                counts["tuplet_numeral_3_marks"] += 1
            else:
                raise SystemExit(f"unhandled truth mark kind {mk}")
            total_marks += 1

        for measure_row in measures:
            measure_row["events"].sort(
                key=lambda e: (
                    float(e.get("column_x_pt", e.get("x_pt", 0.0))),
                    0 if e["event_kind"] == "note_column" else 1,
                    float(e.get("y_pt", 0.0)),
                )
            )
            if not any(e["event_kind"] == "note_column" for e in measure_row["events"]):
                raise SystemExit(
                    f"true measure has no note columns: p{page}s{system_no} "
                    f"m{measure_row['measure_index_in_system_0based']}"
                )
            counts["measures"] += 1

        arcs = sorted(
            ts["crescent_arcs"], key=lambda a: (a["bbox_pt"][0], a["bbox_pt"][1], a["arc_id"])
        )
        total_arcs += len(arcs)
        for a in arcs:
            counts["crescent_arcs"] += 1
        per_system_out.append({
            "page": page,
            "system": system_no,
            "truth_vertical_barline_strokes": len(strokes),
            "truth_barline_groups": len(spans) + int(opening),
            "first_group_is_opening_system_barline": opening,
            "barline_group_representative_x_pt": [
                round(float(x), 3) for x in sorted(min(g) for g in group_x(strokes))
            ],
            "measure_count": len(measure_spans(strokes, x_positions[0])[0]),
            "measures": measures,
            "crescent_arcs_geometry_only": arcs,
        })

    if missing_pitches:
        raise SystemExit(f"noteheads without v12 truth pitch: {len(missing_pitches)}")

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only independent PDF-truth measure/event-column inventory "
            "for V21-203. It is not a Score, LineResult, MusicXML, AcceptedPage, "
            "RecognitionEvidence or product recognition result."
        ),
        "inputs": {
            "rhythm_truth_sha256": sha(args.rhythm_truth),
            "measure_truth_sha256": sha(args.measure_truth),
            "marks_truth_sha256": sha(args.marks_truth),
            "pitch_truth_sha256": sha(args.pitch_truth),
            "v22_audit_helper_sha256": sha(RHYTHM_AUDIT),
            "source_pdf_sha256": rhythm["source_pdf_sha256"],
        },
        "method": {
            "barlines": (
                "v21 vector barline strokes grouped at <=8 pt; first group is an "
                "opening system barline iff all pitched note columns lie to its "
                "right. No raw barline confidence gate is used here."
            ),
            "event_columns": (
                "v22 PDF noteheads grouped by x within 2.0 pt; members ordered "
                "top-to-bottom. Dots attached by v22 right-side glyph rule. "
                "Column beam class known only if every member has one touching "
                "PDF stem and the same 1/2/3 beam-layer class; otherwise unresolved."
            ),
            "measure_assignment": (
                "Event x is assigned to the unique truth barline interval; "
                "measure_index is zero-based within each system and is not a "
                "printed score measure number."
            ),
            "rests": (
                "v23 independently extracted Type3 rest glyphs are placed by x "
                "in their truth measure. One-/two-hook glyphs are named by the "
                "visible glyph; the solid block's duration semantics are withheld."
            ),
            "tuplets_and_arcs": (
                "Tuplet numeral-3 glyphs and filled crescent arcs are recorded "
                "as annotations only. No group extent, ratio, tie/slur label or "
                "voice assignment is inferred."
            ),
        },
        "counts": {
            "systems": len(per_system_out),
            "truth_vertical_barline_strokes": sum(
                int(s["truth_vertical_barline_strokes"]) for s in per_system_out
            ),
            "truth_barline_groups": sum(
                int(s["truth_barline_groups"]) for s in per_system_out
            ),
            "systems_with_opening_system_barline": sum(
                1 for s in per_system_out if s["first_group_is_opening_system_barline"]
            ),
            "measures": counts["measures"],
            "noteheads": counts["noteheads"],
            "note_columns": counts["note_columns"],
            "notehead_duration_status": dict(sorted(note_status_counts.items())),
            "notehead_beam_duration_known": sum(
                v for k, v in note_status_counts.items()
                if k in {"note_eighth", "note_16th", "note_32nd"}
            ),
            "notehead_duration_unresolved": sum(
                v for k, v in note_status_counts.items()
                if k not in {"note_eighth", "note_16th", "note_32nd"}
            ),
            "note_column_status": dict(sorted(column_status_counts.items())),
            "rest_glyphs": counts["rest_glyphs"],
            "rest_glyphs_by_kind": dict(sorted(rest_kind_counts.items())),
            "tuplet_numeral_3_marks": counts["tuplet_numeral_3_marks"],
            "crescent_arcs_geometry_only": counts["crescent_arcs"],
        },
        "unresolved_coverage": {
            "notehead_duration_unresolved": (
                "zero-beam quarter-vs-unflagged-eighth, small grace heads, and "
                "the multi/no-touching-stem cases are listed by cause in counts"
            ),
            "note_column_duration_unresolved": int(column_status_counts["unresolved"]),
            "rest_block_semantics": (
                "4 solid block rest glyphs; whole-rest/measure-rest duration is not claimed "
                "here (the six-page sample places such blocks in measures that also contain pitched notes)"
            ),
            "tuplet_group_extent_ratio_and_timing": (
                "20 numeral-3 glyphs recorded; group membership, ratio, onset and duration "
                "not independently established"
            ),
            "tie_vs_slur_semantics": (
                "75 filled crescent arcs recorded as geometry only; not labeled tie/slur"
            ),
            "voice_identity": "not established; voice_identity is null for every event column",
            "augmentation_dots_to_ticks": (
                "attached dot count recorded on note columns; dot increments are not "
                "converted to tick durations in this inventory"
            ),
            "meter_and_measure_tick_totals": "not evaluated; no TimeSignature or total-duration claim",
        },
        "systems": per_system_out,
        "limits": [
            "Independent PDF-derived truth, but shares the original six Sor pages and is not a fresh blind set.",
            "151 local physical measure spans from 159 barline groups: eight systems have an opening system barline; no printed measure numbers are invented.",
            "All 1107 noteheads join v12 truth pitch; this manifest is still not a Score or LineResult.",
            "No frozen contract, rule, engine, threshold, product code, Score/MusicXML, evidence pack or model was changed or produced.",
        ],
    }
    if counts["rest_glyphs"] + counts["tuplet_numeral_3_marks"] != total_marks:
        raise SystemExit("mark accounting mismatch")
    if counts["crescent_arcs"] != total_arcs:
        raise SystemExit("arc accounting mismatch")

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(
        f"systems={result['counts']['systems']} measures={result['counts']['measures']} "
        f"note_columns={result['counts']['note_columns']} "
        f"noteheads={result['counts']['noteheads']} "
        f"column_status={result['counts']['note_column_status']} "
        f"rests={result['counts']['rest_glyphs']} arcs={result['counts']['crescent_arcs_geometry_only']}"
    )


if __name__ == "__main__":
    main()
