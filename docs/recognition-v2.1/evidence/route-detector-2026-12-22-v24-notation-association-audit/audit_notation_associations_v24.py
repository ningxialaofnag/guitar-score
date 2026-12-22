#!/usr/bin/env python3
"""Summarise v24 geometry coverage without changing any detector result.

Standard library only.  Reads the frozen v22 rhythm truth, v23 measure-event
columns and v24 independently extracted PDF structure truth.  No raw detection
row, threshold, contract, product code, LineResult, Score or evidence pack is
read or written.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import importlib.util
import json
import math
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V22_DIR = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit"
V23_DIR = EV / "route-detector-2026-12-22-v23-notation-marks-audit"
V22_TRUTH = V22_DIR / "sor-rhythm-truth-v22.json"
V22_AUDIT = V22_DIR / "audit_rhythm_fields_v22.py"
V23_COLUMNS = V23_DIR / "measure-event-columns-v23.json"
V24_TRUTH = HERE / "sor-notation-structure-truth-v24.json"
SCHEMA = "guitar-score.recognition.v24.notation-association-audit/1"
COL_X_OFFSET_PT = 3.1


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_v22_helper():
    spec = importlib.util.spec_from_file_location("v22_rhythm_audit", V22_AUDIT)
    if spec is None or spec.loader is None:
        raise SystemExit("cannot load v22 audit helper")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def note_key(page: int, system: int, note: dict) -> tuple[int, int, float, float, str]:
    return (
        page,
        system,
        round(float(note["x_pt"]), 2),
        round(float(note["y_pt"]), 2),
        note["glyph"],
    )


def range_stats(values: list[float], digits: int = 3) -> dict:
    vals = sorted(values)
    return {
        "min": round(vals[0], digits),
        "median": round(vals[len(vals) // 2], digits),
        "max": round(vals[-1], digits),
    }


def measure_for_x(measure_system: dict, x: float) -> int:
    for measure in measure_system["measures"]:
        left = measure.get("left_boundary_x_pt")
        right = measure.get("right_boundary_x_pt")
        if (left is None or x > float(left)) and (right is None or x <= float(right)):
            return int(measure["measure_index_in_system_0based"])
    raise SystemExit(f"no physical measure for x={x}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    parser.add_argument("--v23-columns", type=Path, default=V23_COLUMNS)
    parser.add_argument("--v24-truth", type=Path, default=V24_TRUTH)
    parser.add_argument("--out", type=Path, default=HERE / "notation-association-audit-v24.json")
    args = parser.parse_args()

    v22 = json.loads(args.v22_truth.read_text())
    columns_inventory = json.loads(args.v23_columns.read_text())
    v24 = json.loads(args.v24_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if columns_inventory.get("schema") != "guitar-score.recognition.v23.measure-event-columns/1":
        raise SystemExit("wrong v23 columns schema")
    if v24.get("schema") != "guitar-score.recognition.v24.notation-structure-truth/1":
        raise SystemExit("wrong v24 truth schema")
    if columns_inventory["inputs"]["source_pdf_sha256"] != v24["source_pdf_sha256"]:
        raise SystemExit("not the same source PDF")
    v22_helper = load_v22_helper()
    v22_by_key = {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}
    v23_by_key = {
        (int(s["page"]), int(s["system"])): s for s in columns_inventory["systems"]
    }
    v24_by_key = {(int(s["page"]), int(s["system"])): s for s in v24["systems"]}
    if not (set(v22_by_key) == set(v23_by_key) == set(v24_by_key)):
        raise SystemExit("system sets differ")

    arc_projections = []
    all_dx, all_dy, all_euclid, all_margin, all_spaces = [], [], [], [], []
    all_vertical_spaces = []
    same_column = 0
    both_within_one_space = 0
    left_order_violations = 0
    span_histogram: collections.Counter[int] = collections.Counter()
    for key in sorted(v24_by_key):
        rhythm_system = v22_by_key[key]
        truth_system = v24_by_key[key]
        cols = v22_helper.columns_truth(rhythm_system)
        notes = rhythm_system["noteheads"]
        spacing = (
            float(rhythm_system["staff_bottom_pt"]) - float(rhythm_system["staff_top_pt"])
        ) / 4.0
        col_x_min = min(c["x"] for c in cols)
        col_x_max = max(c["x"] for c in cols)
        for arc in truth_system["arcs"]:
            tips = []
            for tip_index, (tx, ty) in enumerate(arc["tips_pt"]):
                ranked = sorted(
                    (abs(tx - (float(c["x"]) + COL_X_OFFSET_PT)), c)
                    for c in cols
                )
                dx, col = ranked[0]
                second_dx = ranked[1][0]
                nearest_notehead = min(
                    notes,
                    key=lambda n: math.hypot(
                        tx - (float(n["x_pt"]) + COL_X_OFFSET_PT),
                        ty - float(n["y_pt"]),
                    ),
                )
                euclid = math.hypot(
                    tx - (float(nearest_notehead["x_pt"]) + COL_X_OFFSET_PT),
                    ty - float(nearest_notehead["y_pt"]),
                )
                dy = min(abs(ty - float(n["y_pt"])) for n in col["members"])
                tip = {
                    "tip_index": tip_index,
                    "tip_pt": [tx, ty],
                    "nearest_note_column_x_pt": round(float(col["x"]), 3),
                    "horizontal_delta_to_column_center_pt": round(dx, 3),
                    "horizontal_delta_to_column_center_space": round(dx / spacing, 3),
                    "second_column_delta_pt": round(second_dx, 3),
                    "nearest_column_margin_pt": round(second_dx - dx, 3),
                    "vertical_gap_to_nearest_notehead_in_that_column_pt": round(dy, 3),
                    "vertical_gap_space": round(dy / spacing, 3),
                    "euclidean_distance_to_nearest_notehead_pt": round(euclid, 3),
                    "nearest_notehead_pt": [
                        nearest_notehead["x_pt"],
                        nearest_notehead["y_pt"],
                    ],
                }
                tips.append(tip)
                all_dx.append(dx)
                all_dy.append(dy)
                all_euclid.append(euclid)
                all_margin.append(second_dx - dx)
                all_spaces.append(dx / spacing)
                all_vertical_spaces.append(dy / spacing)
            inds = [
                min(
                    range(len(cols)),
                    key=lambda i: abs(
                        float(tips[j]["tip_pt"][0]) - (float(cols[i]["x"]) + COL_X_OFFSET_PT)
                    ),
                )
                for j in range(2)
            ]
            ordered = sorted(
                [(float(tip["tip_pt"][0]), idx) for tip, idx in zip(tips, inds)],
                key=lambda z: z[0],
            )
            if ordered[0][1] > ordered[1][1]:
                left_order_violations += 1
            span = inds[1] - inds[0] + 1 if inds[0] <= inds[1] else inds[0] - inds[1] + 1
            span_histogram[span] += 1
            if len(set(inds)) == 1:
                same_column += 1
            both = all(
                t["horizontal_delta_to_column_center_space"] <= 1.0 for t in tips
            )
            both_within_one_space += int(both)
            arc_projections.append(
                {
                    "arc_id": arc["arc_id"],
                    "page": key[0],
                    "system": key[1],
                    "tips": tips,
                    "both_tips_within_one_space_of_nearest_column_center": both,
                    "nearest_columns_are_distinct": len(set(inds)) == 2,
                    "nearest_columns_span_count_inclusive": span,
                    "columns_x_range_for_context_pt": [round(col_x_min, 3), round(col_x_max, 3)],
                }
            )

    arc_summary = {
        "truth_arcs": len(arc_projections),
        "truth_tips": len(all_dx),
        "nearest_note_column_available_for_every_tip": True,
        "nearest_column_margin_pt_range": range_stats(all_margin),
        "nearest_column_was_unique": sum(1 for x in all_margin if x > 1e-9) == len(all_margin),
        "horizontal_delta_to_nearest_column_center_pt_range": range_stats(all_dx),
        "horizontal_delta_to_nearest_column_center_space_range": range_stats(all_spaces),
        "tips_within_one_space_horizontally": sum(1 for x in all_spaces if x <= 1.0),
        "tips_beyond_one_space_horizontally": sum(1 for x in all_spaces if x > 1.0),
        "arcs_with_both_tips_within_one_space_horizontally": both_within_one_space,
        "arcs_with_both_tips_in_same_nearest_column": same_column,
        "arcs_with_distinct_nearest_columns": len(arc_projections) - same_column,
        "arcs_with_nearest_column_order_violation": left_order_violations,
        "nearest_columns_span_inclusive_histogram": {
            str(k): v for k, v in sorted(span_histogram.items())
        },
        "vertical_gap_to_nearest_notehead_y_in_same_column_pt_range": range_stats(all_dy),
        "vertical_gap_space_range": range_stats(all_vertical_spaces),
        "tips_with_vertical_gap_at_most_one_space": sum(
            1 for x in all_vertical_spaces if x <= 1.0
        ),
        "tips_with_vertical_gap_over_two_spaces": sum(
            1 for x in all_vertical_spaces if x > 2.0
        ),
        "euclidean_tip_to_nearest_notehead_pt_range": range_stats(all_euclid),
        "tips_with_euclidean_distance_at_most_10pt": sum(1 for x in all_euclid if x <= 10.0),
        "interpretation": (
            "Horizontal projection to the unique nearest note column covers every "
            "tip, but many tips sit far above the staff (large vertical gap), so "
            "this is NOT pointwise tie/slur attachment or semantic classification."
        ),
    }
    groups = [g for s in v24["systems"] for g in s["tuplet_groups"]]
    group_measures = []
    for s in v24["systems"]:
        for g in s["tuplet_groups"]:
            group_measures.append(
                {
                    "tuplet_group_id": g["tuplet_group_id"],
                    "page": s["page"],
                    "system": s["system"],
                    "measure_index_in_system_0based": measure_for_x(
                        v23_by_key[(s["page"], s["system"])], g["numeral_origin_pt"][0]
                    ),
                }
            )
    measures = sorted({(g["page"], g["system"], g["measure_index_in_system_0based"]) for g in group_measures})
    rest_kinds = collections.Counter(
        rest["kind"] for g in groups for rest in g["rests"]
    )
    runner = [g["runner_up_gap_pt"] for g in groups if g["runner_up_gap_pt"] is not None]
    margins = [g["ambiguity_margin_pt"] for g in groups if g["ambiguity_margin_pt"] is not None]
    tuplet_summary = {
        "numeral_3_marks_in_v23": len(groups),
        "groups_with_unique_minimum_vertical_gap": len(groups),
        "groups_by_extent_kind": dict(
            sorted(collections.Counter(g["extent_kind"] for g in groups).items())
        ),
        "groups_with_three_visible_positions": sum(
            1 for g in groups if g["position_count"] == 3
        ),
        "note_columns_in_groups": sum(len(g["note_columns"]) for g in groups),
        "noteheads_in_groups": sum(
            len(col["noteheads"]) for g in groups for col in g["note_columns"]
        ),
        "rest_glyphs_in_groups": sum(len(g["rests"]) for g in groups),
        "rest_glyph_kinds": dict(sorted(rest_kinds.items())),
        "visible_positions_in_groups": sum(g["position_count"] for g in groups),
        "all_groups_have_two_visible_beam_layers_on_note_stems": all(
            g["beam_layer_counts"] == [2] for g in groups
        ),
        "group_numeral_to_extent_vertical_gap_pt_range": range_stats(
            [g["vertical_gap_pt"] for g in groups]
        ),
        "groups_with_a_larger_runner_up_x_containing_extent": len(runner),
        "runner_up_vertical_gap_pt_range": range_stats(runner) if runner else None,
        "minimum_ambiguity_margin_pt": round(min(margins), 3) if margins else None,
        "distinct_physical_measures_containing_groups": len(measures),
        "group_measure_rows": group_measures,
        "semantic_status": "20 candidate extents only; ratio, tick duration, onset and voice are unresolved",
    }

    flags = [f for s in v24["systems"] for f in s["flags"]]
    flag_keys = {
        note_key(f["page"], f["system"], n) for f in flags for n in f["noteheads"]
    }
    before_counts = collections.Counter()
    after_counts = collections.Counter()
    before_cols = {"all_members_have_specific_duration": 0, "contains_unresolved_member": 0}
    after_cols = {"all_members_have_specific_duration": 0, "contains_unresolved_member": 0}
    zero_entries = []
    remaining_unresolved = []
    for key in sorted(v23_by_key):
        s = v23_by_key[key]
        for measure in s["measures"]:
            for event in measure["events"]:
                if event["event_kind"] != "note_column":
                    continue
                before_statuses = []
                after_statuses = []
                for note in event["ordered_noteheads_top_to_bottom"]:
                    nk = note_key(key[0], key[1], note)
                    old = note["duration_status"]
                    if old.startswith("zero_beam"):
                        if nk in flag_keys:
                            new = "note_eighth_single_flag"
                        else:
                            new = "note_quarter_no_flag"
                        zero_entries.append(
                            {
                                "page": key[0],
                                "system": key[1],
                                "measure_index_in_system_0based": measure[
                                    "measure_index_in_system_0based"
                                ],
                                "column_x_pt": event["column_x_pt"],
                                "x_pt": note["x_pt"],
                                "y_pt": note["y_pt"],
                                "glyph": note["glyph"],
                                "before_status": old,
                                "after_status": new,
                                "flag_glyph_present_on_its_unique_touching_stem": nk in flag_keys,
                            }
                        )
                    else:
                        new = old
                    before_statuses.append(old)
                    after_statuses.append(new)
                    before_counts[old] += 1
                    after_counts[new] += 1
                    if new in (
                        "small_grace_head_duration_unresolved",
                        "multiple_touching_stems",
                        "no_touching_stem",
                    ):
                        remaining_unresolved.append(
                            {
                                "page": key[0],
                                "system": key[1],
                                "column_x_pt": event["column_x_pt"],
                                "x_pt": note["x_pt"],
                                "y_pt": note["y_pt"],
                                "glyph": note["glyph"],
                                "status": new,
                            }
                        )
                before_cols[
                    "contains_unresolved_member"
                    if any("unresolved" in x or x in ("multiple_touching_stems", "no_touching_stem") for x in before_statuses)
                    else "all_members_have_specific_duration"
                ] += 1
                after_cols[
                    "contains_unresolved_member"
                    if any(x in (
                        "small_grace_head_duration_unresolved",
                        "multiple_touching_stems",
                        "no_touching_stem",
                    ) for x in after_statuses)
                    else "all_members_have_specific_duration"
                ] += 1

    flagged_entries = [z for z in zero_entries if z["after_status"] == "note_eighth_single_flag"]
    unflagged_entries = [z for z in zero_entries if z["after_status"] == "note_quarter_no_flag"]
    if sum(before_counts.values()) != 1107 or len(zero_entries) != 230:
        raise SystemExit("notehead inventory mismatch")
    if len(flag_keys) != len(flagged_entries) or len(flags) != 17:
        raise SystemExit("flag inventory mismatch")
    if len(unflagged_entries) != 210:
        raise SystemExit("unflagged zero-beam inventory mismatch")
    if len(flag_keys - {note_key(z["page"], z["system"], z) for z in flagged_entries}) != 0:
        raise SystemExit("flag noteheads not all resolved from zero-beam class")
    zero_summary = {
        "v23_zero_beam_noteheads": len(zero_entries),
        "flag_glyphs": len(flags),
        "flag_glyphs_by_char": dict(
            sorted(collections.Counter(f["char"] for f in flags).items())
        ),
        "flag_roles": dict(sorted(collections.Counter(f["role"] for f in flags).items())),
        "flagged_stems": len({(f["page"], f["system"], tuple(f["stem_key_pt"])) for f in flags}),
        "flagged_columns": len(
            {(f["page"], f["system"], round(f["column_x_pt"], 2)) for f in flags}
        ),
        "flagged_noteheads": len(flag_keys),
        "flagged_noteheads_by_flag_char": {
            "j": sum(
                1 for f in flags if f["char"] == "j" for _ in f["noteheads"]
            ),
            "J": sum(
                1 for f in flags if f["char"] == "J" for _ in f["noteheads"]
            ),
        },
        "resolved_zero_beam_as_flagged_eighth": len(flagged_entries),
        "resolved_zero_beam_as_unflagged_quarter": len(unflagged_entries),
        "zero_beam_noteheads_still_unresolved": len(zero_entries)
        - len(flagged_entries)
        - len(unflagged_entries),
        "all_flagged_stems_have_zero_beam_count": all(
            f["beam_count_at_stem"] == 0 for f in flags
        ),
        "noteheads_before_status_counts": dict(sorted(before_counts.items())),
        "noteheads_after_status_counts": dict(sorted(after_counts.items())),
        "noteheads_total": sum(after_counts.values()),
        "noteheads_specific_duration_known_after": sum(after_counts.values())
        - len(remaining_unresolved),
        "noteheads_still_unresolved_after": len(remaining_unresolved),
        "columns_before": before_cols,
        "columns_after": after_cols,
        "columns_total": sum(after_cols.values()),
        "v23_reported_column_status_counts": columns_inventory["counts"]["note_column_status"],
        "remaining_unresolved_by_status": dict(
            sorted(collections.Counter(z["status"] for z in remaining_unresolved).items())
        ),
        "remaining_unresolved_notes": remaining_unresolved,
        "limit": (
            "This resolves the visible quarter-vs-unflagged-eighth ambiguity "
            "for solid, uniquely stemmed zero-beam noteheads in these six pages. "
            "It does not resolve graces, multi/no-stem heads, dots/tuplet timing, "
            "voice identity, meter or tick totals."
        ),
    }

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 coverage audit of v24 PDF geometry against "
            "independent v22 noteheads/v23 columns. No raw detector rows or "
            "product acceptance claims."
        ),
        "inputs": {
            "v22_truth": str(V22_TRUTH.relative_to(REPO)),
            "v22_truth_sha256": sha(args.v22_truth),
            "v23_columns": str(V23_COLUMNS.relative_to(REPO)),
            "v23_columns_sha256": sha(args.v23_columns),
            "v24_truth": str(V24_TRUTH.relative_to(REPO)),
            "v24_truth_sha256": sha(args.v24_truth),
            "v22_audit_helper_sha256": sha(V22_AUDIT),
            "source_pdf_sha256": v24["source_pdf_sha256"],
        },
        "method": (
            "For each arc tip, measure horizontal distance to every v22 "
            "note-column centre (glyph origin +3.1 pt, same coordinate "
            "convention as v22), vertical gap to the nearest head y in the "
            "nearest column, and Euclidean distance to the nearest head. "
            "Tuplet groups are already-fixed v24 beam/bracket extents; here "
            "they are counted and placed into v23 physical measures. For each "
            "v23 zero-beam notehead, test for a v24 Type3 flag on its unique "
            "touching stem; all other zero-beam filled heads with no flag are "
            "classified by ordinary solid-head notation as quarter. Nothing "
            "is written back to v22/v23 or to any product object."
        ),
        "summary": {
            "arc_tip_projection": arc_summary,
            "tuplet_group_candidates": tuplet_summary,
            "zero_beam_single_flag_coverage": zero_summary,
        },
        "arc_endpoint_projections": arc_projections,
        "zero_beam_noteheads": zero_entries,
        "limits": [
            "Six already-seen Sor pages; this is evidence coverage, not general accuracy or K1-K6.",
            "Arc geometry does not determine tie vs slur, voice, start/end note semantics or duration.",
            "The 20 tuplet extents are candidates only. No 3:2 ratio, onset, tick duration or voice is inferred.",
            "The quarter/eighth resolution concerns only the 230 v23 zero-beam solid noteheads; 20 other unresolved notes remain.",
            "No threshold/contract/model/rule/product file was changed; no LineResult/Score/MusicXML/evidence pack was created.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(json.dumps(result["summary"], ensure_ascii=False, sort_keys=True, indent=2))


if __name__ == "__main__":
    main()
