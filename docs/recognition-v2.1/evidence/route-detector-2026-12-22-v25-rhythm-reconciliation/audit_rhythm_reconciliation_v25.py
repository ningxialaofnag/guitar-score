#!/usr/bin/env python3
"""Build a read-only per-measure visible-duration ledger for V21-203.

Standard library only.  Consumes the frozen v22/v23/v24 truth plus v25's
independent PDF evidence.  It does not read detector raw rows, change a
threshold/contract/product file, or write a LineResult/Score/MusicXML/
AcceptedPage/RecognitionEvidence.  Ticks are never derived or claimed.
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
V22_DIR = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit"
V22 = V22_DIR / "sor-rhythm-truth-v22.json"
V22_AUDIT = V22_DIR / "audit_rhythm_fields_v22.py"
V23 = EV / "route-detector-2026-12-22-v23-notation-marks-audit/measure-event-columns-v23.json"
V24_TRUTH = EV / "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json"
V24_AUDIT = EV / "route-detector-2026-12-22-v24-notation-association-audit/notation-association-audit-v24.json"
V25_TRUTH = HERE / "sor-rhythm-reconciliation-truth-v25.json"
SCHEMA = "guitar-score.recognition.v25.rhythm-reconciliation-audit/1"
SINGLE_CLASSES = {
    "note_quarter": 32,
    "note_eighth": 16,
    "note_16th": 8,
    "note_32nd": 4,
}
SINGLE_STATUS_TO_CLASS = {
    "note_eighth": "note_eighth",
    "note_16th": "note_16th",
    "note_32nd": "note_32nd",
    "note_eighth_single_flag": "note_eighth",
    "note_quarter_no_flag": "note_quarter",
    "note_eighth_shared_stem": "note_eighth",
}
DOT_MULTIPLIER = {0: (1, 1), 1: (3, 2), 2: (7, 4)}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_v22_helper():
    spec = importlib.util.spec_from_file_location("v22_rhythm_audit", V22_AUDIT)
    if spec is None or spec.loader is None:
        raise SystemExit("cannot load v22 audit helper")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def note_key(page: int, system: int, note: dict) -> tuple:
    return (
        int(page),
        int(system),
        round(float(note["x_pt"]), 2),
        round(float(note["y_pt"]), 2),
        str(note["glyph"]),
    )


def measure_for_x(system: dict, x: float) -> int:
    for measure in system["measures"]:
        left = measure.get("left_boundary_x_pt")
        right = measure.get("right_boundary_x_pt")
        if (left is None or float(x) > float(left)) and (right is None or float(x) <= float(right)):
            return int(measure["measure_index_in_system_0based"])
    raise SystemExit(f"x={x} outside physical measures")


def visible_status(p25: dict) -> str:
    if p25["kind"] == "grace":
        return "small_grace_head_with_visible_short_stem_non_regular"
    if p25["kind"] == "shared":
        return "note_eighth_shared_stem"
    if p25["kind"] == "coincident":
        return "coincident_unison_two_different_duration_contexts"
    raise SystemExit(f"unknown v25 evidence kind {p25['kind']}")


def member_evidence(
    note: dict, page: int, system: int, override: dict, dot_counts: dict
) -> dict:
    key = note_key(page, system, note)
    p25 = override.get(key)
    status = visible_status(p25) if p25 is not None else str(note["duration_status"])
    dots = int(dot_counts.get(key, 0))
    out = {
        "x_pt": round(float(note["x_pt"]), 3),
        "y_pt": round(float(note["y_pt"]), 3),
        "truth_pitch": note.get("truth_pitch"),
        "glyph": note["glyph"],
        "visible_duration_status": status,
        "attached_augmentation_dots": dots,
    }
    if p25 is not None and p25["kind"] == "grace":
        out.update(
            {
                "evidence_role": "small_grace_ornament",
                "base_class": None,
                "nominal_128th_note_units_if_regular": None,
                "nominal_units_are_not_tick_durations": True,
                "grace_group_id": p25["grace_group_id"],
                "short_stem_x_pt": p25["short_stem_x_pt"],
                "aring_glyph_present": p25["aring_glyph_present"],
                "stem_beam_count": p25["stem_beam_count"],
                "tick_semantics": "not a regular measured slot; grace tick/steal-time/onset unresolved",
            }
        )
        return out
    if p25 is not None and p25["kind"] == "coincident":
        classes = p25["specific_duration_classes_at_this_position"]
        out.update(
            {
                "evidence_role": "ordinary_coincident_unison",
                "base_classes": classes,
                "nominal_128th_note_units_if_regular": [SINGLE_CLASSES[c] for c in classes],
                "specific_durations_with_stem_context": p25["stem_contexts"],
                "raw_pdf_glyph_draw_count": p25["raw_pdf_glyph_draw_count_same_origin_and_bbox"],
                "tick_semantics": "two simultaneous definite stem classes at one position; no voice label or tick assigned",
            }
        )
        return out
    if status not in SINGLE_STATUS_TO_CLASS:
        raise SystemExit(f"duration evidence still not classified: {key} -> {status}")
    base = SINGLE_STATUS_TO_CLASS[status]
    base_units = SINGLE_CLASSES[base]
    if dots not in DOT_MULTIPLIER:
        raise SystemExit(f"unexpected attached dot count {dots} for {key}")
    num, den = DOT_MULTIPLIER[dots]
    if base_units * num % den != 0:
        raise SystemExit("non-integral symbolic 128th units")
    units = base_units * num // den
    out.update(
        {
            "evidence_role": "ordinary_regular_notehead",
            "base_class": base,
            "base_128th_note_units": base_units,
            "nominal_128th_note_units_if_regular": units,
            "notation_convention_applied": "one beam eighth; two beams sixteenth; three beams 32nd; single flag eighth; no-beam unflagged quarter; attached dots multiply by 3/2 once or 7/4 twice",
            "tick_semantics": "symbolic nominal units only; onset/duration ticks unresolved",
        }
    )
    if p25 is not None and p25["kind"] == "shared":
        out.update(
            {
                "shared_stem_x_pt": p25["shared_stem_x_pt"],
                "shared_stem_heads_count": p25["heads_sharing_stem"],
                "shared_stem_beam_count": p25["beam_count_at_shared_stem"],
                "shared_stem_basis": p25["visible_relation"],
            }
        )
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--v22", type=Path, default=V22)
    ap.add_argument("--v23", type=Path, default=V23)
    ap.add_argument("--v24-truth", type=Path, default=V24_TRUTH)
    ap.add_argument("--v24-audit", type=Path, default=V24_AUDIT)
    ap.add_argument("--v25-truth", type=Path, default=V25_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "rhythm-reconciliation-audit-v25.json")
    args = ap.parse_args()

    v22 = json.loads(args.v22.read_text())
    v22_helper = load_v22_helper()
    v23 = json.loads(args.v23.read_text())
    v24 = json.loads(args.v24_truth.read_text())
    v24_audit = json.loads(args.v24_audit.read_text())
    v25 = json.loads(args.v25_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 schema")
    if v23.get("schema") != "guitar-score.recognition.v23.measure-event-columns/1":
        raise SystemExit("wrong v23 columns schema")
    if v24.get("schema") != "guitar-score.recognition.v24.notation-structure-truth/1":
        raise SystemExit("wrong v24 truth schema")
    if v24_audit.get("schema") != "guitar-score.recognition.v24.notation-association-audit/1":
        raise SystemExit("wrong v24 audit schema")
    if v25.get("schema") != "guitar-score.recognition.v25.rhythm-reconciliation-truth/1":
        raise SystemExit("wrong v25 truth schema")
    hashes = {
        x.get("source_pdf_sha256")
        for x in (v22, v24, v25)
        if x.get("source_pdf_sha256")
    } | {v23.get("inputs", {}).get("source_pdf_sha256")}
    if len(hashes) != 1:
        raise SystemExit(f"input PDF hashes differ: {hashes}")

    v22_by = {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}
    v24_by = {(int(s["page"]), int(s["system"])): s for s in v24["systems"]}
    v23_by = {(int(s["page"]), int(s["system"])): s for s in v23["systems"]}
    if not (set(v22_by) == set(v24_by) == set(v23_by)):
        raise SystemExit("system sets differ")

    # Visible dot-to-note attachments: 170 dots attach to 167 distinct heads,
    # 164 once and 3 twice; one dot has no note attachment and is not used.
    dot_counts: dict[tuple, int] = {}
    unattached_dots = []
    for key in sorted(v22_by):
        system = v22_by[key]
        _attached, details = v22_helper.dot_attachment(system)
        for di, detail in enumerate(details):
            if detail["attached"]:
                nk = tuple(detail["note_key"])
                k = (key[0], key[1], round(float(nk[0]), 2), round(float(nk[1]), 2), nk[2])
                dot_counts[k] = dot_counts.get(k, 0) + 1
            else:
                dot = system["dots"][di]
                unattached_dots.append(
                    {
                        "page": key[0],
                        "system": key[1],
                        "music_dot_x_pt": round(float(dot["x_pt"]), 2),
                        "music_dot_y_pt": round(float(dot["y_pt"]), 2),
                        "counted_as_augmentation_dot": False,
                    }
                )

    override: dict[tuple, dict] = {}
    for row in v25["small_grace_heads"]:
        key = (row["page"], row["system"], round(row["head_x_pt"], 2), round(row["head_y_pt"], 2), row["glyph"])
        member = next(
            g
            for g in v25["small_grace_groups"]
            if g["page"] == row["page"]
            and g["system"] == row["system"]
            and [row["head_x_pt"], row["head_y_pt"]] in g["head_positions_pt"]
        )
        override[key] = {
            "kind": "grace",
            "grace_group_id": member["grace_group_id"],
            "short_stem_x_pt": row["short_stem"]["x_pt"],
            "aring_glyph_present": bool(row["aring_glyphs"]),
            "stem_beam_count": row["stem_beam_count"],
        }
    for row in v25["shared_stem_shifted_second_heads"]:
        t = row["target_head"]
        key = (row["page"], row["system"], round(t["x_pt"], 2), round(t["y_pt"], 2), t["glyph"])
        override[key] = {
            "kind": "shared",
            "shared_stem_x_pt": row["shared_stem"]["x_pt"],
            "heads_sharing_stem": len(row["heads_touching_this_shared_stem"]),
            "beam_count_at_shared_stem": row["beam_count_at_shared_stem"],
            "visible_relation": row["visible_relation"],
        }
    for row in v25["coincident_unison_heads"]:
        x, y = row["visible_position_pt"]
        key = (row["page"], row["system"], round(float(x), 2), round(float(y), 2), row["glyph"])
        override[key] = {
            "kind": "coincident",
            "specific_duration_classes_at_this_position": row["specific_duration_classes_at_this_position"],
            "stem_contexts": row["stem_contexts"],
            "raw_pdf_glyph_draw_count_same_origin_and_bbox": row["raw_pdf_glyph_draw_count_same_origin_and_bbox"],
        }

    v24_zero = {
        (z["page"], z["system"], round(float(z["x_pt"]), 2), round(float(z["y_pt"]), 2), z["glyph"]): z
        for z in v24_audit["zero_beam_noteheads"]
    }
    if len(v24_zero) != 230 or len(override) != 20:
        raise SystemExit("v24/v25 evidence inventories are not the expected sizes")

    meter_by_system = {
        (t["page"], t["system"]): t for t in v25["time_signature_scan"]["stacked_time_signature_pairs"]
    }
    tuplets_by_id: dict[str, dict] = {}
    for key in sorted(v23_by):
        frame = v23_by[key]
        for group in v24_by[key]["tuplet_groups"]:
            xs = [float(n["x_pt"]) for c in group["note_columns"] for n in c["noteheads"]]
            xs += [float(r["x_pt"]) for r in group["rests"]]
            xs += [float(group["numeral_origin_pt"][0])]
            mxs = {measure_for_x(frame, x) for x in xs}
            if len(mxs) != 1:
                raise SystemExit(f"tuplet group crosses visible measure spans: {group['tuplet_group_id']} {mxs}")
            tuplets_by_id[group["tuplet_group_id"]] = {
                "page": key[0],
                "system": key[1],
                "measure_index_in_system_0based": next(iter(mxs)),
                "extent_kind": group["extent_kind"],
                "numeral_mark_id": group["numeral_mark_id"],
                "visible_position_count": group["position_count"],
                "semantic_status": group["semantic_status"],
            }

    status_counts = collections.Counter()
    single_base_counts = collections.Counter()
    single_dotted_counts = collections.Counter()
    single_units_counts = collections.Counter()
    rest_counts = collections.Counter()
    column_categories = collections.Counter()
    measures_out = []
    measures_seen = 0

    for key in sorted(v23_by):
        page_no, system_no = key
        frame = v23_by[key]
        for measure in frame["measures"]:
            measures_seen += 1
            mx = int(measure["measure_index_in_system_0based"])
            visible_slots = []
            ordinary_single_counts = collections.Counter()
            rest_counts_local = collections.Counter()
            rest_units_counts = collections.Counter()
            dots_in_measure = 0
            grass_in_measure = []
            coincident_in_measure = []
            shared_in_measure = []
            rest_units_local = collections.Counter()
            single_units_local = collections.Counter()
            note_columns_in_measure = 0
            ordinary_positions_in_measure = 0
            single_positions_in_measure = 0
            grace_positions_in_measure = 0
            multiple_duration_positions_in_measure = 0
            for event in measure["events"]:
                if event["event_kind"] == "note_column":
                    note_columns_in_measure += 1
                    members = []
                    for note in event["ordered_noteheads_top_to_bottom"]:
                        nk = note_key(page_no, system_no, note)
                        p25 = override.get(nk)
                        updated_note = dict(note)
                        if p25 is not None:
                            updated_note["duration_status"] = visible_status(p25)
                        elif nk in v24_zero:
                            updated_note["duration_status"] = v24_zero[nk]["after_status"]
                        else:
                            updated_note["duration_status"] = note["duration_status"]
                        ev = member_evidence(updated_note, page_no, system_no, override, dot_counts)
                        members.append(ev)
                        status_counts[ev["visible_duration_status"]] += 1
                        dots_in_measure += int(ev["attached_augmentation_dots"])
                        if ev["evidence_role"] == "small_grace_ornament":
                            grace_positions_in_measure += 1
                            grass_in_measure.append([ev["x_pt"], ev["y_pt"]])
                        else:
                            ordinary_positions_in_measure += 1
                            if ev["evidence_role"] == "ordinary_coincident_unison":
                                multiple_duration_positions_in_measure += 1
                                coincident_in_measure.append([ev["x_pt"], ev["y_pt"]])
                            else:
                                single_positions_in_measure += 1
                                base = ev["base_class"]
                                single_base_counts[base] += 1
                                ordinary_single_counts[base] += 1
                                single_dotted_counts[ev["attached_augmentation_dots"]] += 1
                                single_units_counts[ev["nominal_128th_note_units_if_regular"]] += 1
                                single_units_local[ev["nominal_128th_note_units_if_regular"]] += 1
                                if "shared_stem_x_pt" in ev:
                                    shared_in_measure.append([ev["x_pt"], ev["y_pt"]])
                    roles = [m["evidence_role"] for m in members]
                    if all(r == "ordinary_regular_notehead" for r in roles):
                        category = "all_members_have_single_definite_regular_duration"
                    elif all(r == "ordinary_coincident_unison" for r in roles):
                        category = "all_members_are_coincident_unison_with_two_specific_durations"
                    elif all(r == "small_grace_ornament" for r in roles):
                        category = "only_small_grace_ornament_heads"
                    else:
                        category = "mixed_member_roles"
                    column_categories[category] += 1
                    visible_slots.append(
                        {
                            "slot_kind": "note_column_x_cluster",
                            "x_pt": event["column_x_pt"],
                            "column_category": category,
                            "member_count": len(members),
                            "members": members,
                            "attached_augmentation_dots_sum_members": sum(
                                m["attached_augmentation_dots"] for m in members
                            ),
                            "voice_identity": None,
                        }
                    )
                elif event["event_kind"] == "rest_glyph":
                    kind = event["visible_mark_kind"]
                    symbol_class = {
                        "rest_eighth_one_hook": "rest_eighth_symbol",
                        "rest_sixteenth_two_hooks": "rest_sixteenth_symbol",
                        "rest_block_semantics_unclaimed": "block_rest_symbol_semantics_unclaimed",
                    }[kind]
                    units = {
                        "rest_eighth_symbol": 16,
                        "rest_sixteenth_symbol": 8,
                        "block_rest_symbol_semantics_unclaimed": None,
                    }[symbol_class]
                    rest_counts[symbol_class] += 1
                    rest_counts_local[symbol_class] += 1
                    if units is not None:
                        rest_units_local[units] += 1
                    visible_slots.append(
                        {
                            "slot_kind": "rest_glyph",
                            "x_pt": event["x_pt"],
                            "y_pt": event["y_pt"],
                            "mark_id": event["mark_id"],
                            "visible_mark_kind": kind,
                            "visible_symbol_class": symbol_class,
                            "nominal_128th_note_units_if_conventional_rest": units,
                            "attached_augmentation_dots": 0,
                            "tick_semantics": "visible rest kind only; voice placement/onset/duration in ticks unresolved",
                        }
                    )
                else:
                    raise SystemExit(f"unexpected v23 event kind {event['event_kind']}")
            visible_slots.sort(
                key=lambda e: (
                    float(e["x_pt"]),
                    0 if e["slot_kind"] == "note_column_x_cluster" else 1,
                    float(e.get("y_pt", 0.0)),
                )
            )
            groups_here = [
                {
                    "tuplet_group_id": gid,
                    **{k: v for k, v in row.items() if k not in ("page", "system", "measure_index_in_system_0based")},
                }
                for gid, row in sorted(tuplets_by_id.items())
                if row["page"] == page_no
                and row["system"] == system_no
                and row["measure_index_in_system_0based"] == mx
            ]
            system_meter = meter_by_system.get(key)
            local_meter = system_meter if mx == 0 else None
            blockers = [
                "all_voice_identity_values_are_null_no_voice_labels",
                "visible_durations_are_symbolic_not_tick_events",
                "no_ticks_per_quarter_or_score_timeline_chosen",
                "tie_slur_semantics_not_classified_arcs_geometry_only",
            ]
            if system_meter is None:
                blockers.append("no_printed_meter_glyph_on_this_system")
            else:
                blockers.append("printed_meter_glyph_does_not_define_beat_or_tempo_or_event_ticks")
            if dots_in_measure:
                blockers.append("attached_augmentation_dots_only_give_nominal_symbolic_augmentation")
            if grace_positions_in_measure:
                blockers.append("small_grace_ornament_timing_and_steal_time_unresolved")
            if multiple_duration_positions_in_measure:
                blockers.append("coincident_unison_two_duration_contexts_and_no_voice_mapping")
            if shared_in_measure:
                blockers.append("staggered_second_heads_share_a_stem_and_are_not_separate_voice_slots")
            if any(e["slot_kind"] == "rest_glyph" for e in visible_slots):
                blockers.append("rest_voice_placement_and_onset_unresolved")
            if any(e["slot_kind"] == "rest_glyph" and e["nominal_128th_note_units_if_conventional_rest"] is None for e in visible_slots):
                blockers.append("block_rest_glyph_duration_semantics_unclaimed")
            if groups_here:
                blockers.append("tuplet_ratio_scope_onset_and_tick_conversion_unresolved")
            if frame["crescent_arcs_geometry_only"]:
                blockers.append("same_system_has_arc_geometry_without_tie_slur_labels")
            # Empty-membership blocker because no bar has a proven voice identity.
            measures_out.append(
                {
                    "measure_id": f"p{page_no:03d}-s{system_no:02d}-m{mx:02d}",
                    "page": page_no,
                    "system": system_no,
                    "measure_index_in_system_0based": mx,
                    "left_boundary_x_pt": measure.get("left_boundary_x_pt"),
                    "right_boundary_x_pt": measure.get("right_boundary_x_pt"),
                    "interval_rule": measure.get("interval_rule"),
                    "system_printed_time_signature_glyph_ids": (
                        [system_meter["time_signature_id"]] if system_meter else []
                    ),
                    "system_printed_time_signature_display": (
                        system_meter["display_text"] if system_meter else None
                    ),
                    "printed_time_signature_glyph_ids": (
                        [local_meter["time_signature_id"]] if local_meter else []
                    ),
                    "visible_time_signature_display": (
                        local_meter["display_text"] if local_meter else None
                    ),
                    "counts": {
                        "visible_note_columns_x_clusters": note_columns_in_measure,
                        "ordinary_notehead_positions": ordinary_positions_in_measure,
                        "ordinary_single_duration_positions": single_positions_in_measure,
                        "coincident_unison_multi_duration_positions": multiple_duration_positions_in_measure,
                        "small_grace_ornament_heads": grace_positions_in_measure,
                        "ordinary_single_duration_base_class_counts": dict(sorted(ordinary_single_counts.items())),
                        "attached_augmentation_dots_sum_members": dots_in_measure,
                    "rest_glyph_symbol_counts": dict(sorted(rest_counts_local.items())),
                    "tuplet_candidate_group_count": len(groups_here),
                },
                    "ordinary_single_duration_nominal_128th_unit_histogram": {
                        str(k): v for k, v in sorted(single_units_local.items())
                    },
                    "rest_symbol_nominal_128th_unit_histogram": {
                        str(k): v for k, v in sorted(rest_units_local.items())
                    },
                    "tuplet_candidate_groups": groups_here,
                    "visible_slots_in_x_order": visible_slots,
                    "reconciliation_checks": {
                        "printed_meter_pair_visible_on_this_system": local_meter is not None,
                        "ordinary_positions_have_visible_stem_or_beam_evidence": True,
                        "all_voice_identity_values_null": True,
                        "single_numeric_measure_duration_tick": None,
                        "ticks_proven_for_this_measure": False,
                    },
                    "tick_blockers_and_unproven_semantics": sorted(set(blockers)),
                }
            )

    if measures_seen != 151 or len(measures_out) != 151:
        raise SystemExit(f"expected 151 physical measures, got {measures_seen}")
    if sum(m["counts"]["visible_note_columns_x_clusters"] for m in measures_out) != 629:
        raise SystemExit("note column inventory mismatch")
    if sum(m["counts"]["ordinary_notehead_positions"] + m["counts"]["small_grace_ornament_heads"] for m in measures_out) != 1107:
        raise SystemExit("notehead inventory mismatch")
    if sum(single_base_counts.values()) != 1088:
        raise SystemExit(f"single-duration ordinary heads mismatch: {single_base_counts}")
    if status_counts["coincident_unison_two_different_duration_contexts"] != 2:
        raise SystemExit(f"coincident head status mismatch: {status_counts}")
    if status_counts["small_grace_head_with_visible_short_stem_non_regular"] != 17:
        raise SystemExit(f"grace status mismatch: {status_counts}")
    if sum(rest_counts.values()) != 85:
        raise SystemExit(f"rest inventory mismatch: {rest_counts}")
    if sum(dot_counts.values()) != 170 or len(dot_counts) != 167 or len(unattached_dots) != 1:
        raise SystemExit("dot attachment inventory mismatch")
    if len(tuplets_by_id) != 20:
        raise SystemExit("tuplet candidate inventory mismatch")

    measure_feature_counts = {
        "measures_with_local_printed_meter_glyph": sum(bool(x["printed_time_signature_glyph_ids"]) for x in measures_out),
        "measures_on_systems_with_printed_meter_glyph": sum(bool(x["system_printed_time_signature_glyph_ids"]) for x in measures_out),
        "printed_meter_display": dict(sorted(collections.Counter(x["visible_time_signature_display"] or "none_on_this_system" for x in measures_out).items())),
        "measures_with_grace_heads": sum(x["counts"]["small_grace_ornament_heads"] > 0 for x in measures_out),
        "measures_with_coincident_unison_multi_duration_positions": sum(x["counts"]["coincident_unison_multi_duration_positions"] > 0 for x in measures_out),
        "measures_with_any_attached_dots": sum(x["counts"]["attached_augmentation_dots_sum_members"] > 0 for x in measures_out),
        "measures_with_any_rest_glyph": sum(bool(x["counts"]["rest_glyph_symbol_counts"]) for x in measures_out),
        "measures_with_block_rest_unclaimed": sum("block_rest_symbol_semantics_unclaimed" in x["counts"]["rest_glyph_symbol_counts"] for x in measures_out),
        "measures_with_tuplet_candidate_groups": sum(x["counts"]["tuplet_candidate_group_count"] > 0 for x in measures_out),
        "measures_with_shared_stem_staggered_second": sum("staggered_second_heads_share_a_stem_and_are_not_separate_voice_slots" in x["tick_blockers_and_unproven_semantics"] for x in measures_out),
        "measures_with_no_local_meter_glyph": sum(not x["printed_time_signature_glyph_ids"] for x in measures_out),
        "measures_with_proven_event_ticks": 0,
        "measures_with_single_numeric_duration_tick": 0,
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 per-measure visible-duration ledger and printed-meter reconciliation. "
            "It resolves visible stem evidence for v24's 20 heads and inventories symbolic slots; "
            "it is not a Score, MusicXML, LineResult, recognition evidence pack or tick-accurate rhythm truth."
        ),
        "source_pdf_sha256": v25["source_pdf_sha256"],
        "inputs": {
            "v22_truth_sha256": sha(args.v22),
            "v23_columns_sha256": sha(args.v23),
            "v24_truth_sha256": sha(args.v24_truth),
            "v24_audit_sha256": sha(args.v24_audit),
            "v25_truth_sha256": sha(args.v25_truth),
        },
        "method": (
            "Start from the frozen v23 physical-measure/x-order ledger; apply v24's 230 zero-beam "
            "statuses and v25's 20 directly extracted notehead/stem statuses; attach the 170 "
            "music dots using the unchanged v22 geometric rule. Count only visible/graphic "
            "classes and symbolic nominal units. Never sum across simultaneous voices/heads "
            "as a measure total and assign no tick/onset/voice/time signature beyond the two "
            "explicitly printed glyph pairs."
        ),
        "limits": [
            "Six seen Sor pages only; no new accuracy percentage or blind set.",
            "A1128th-note unit here is only a symbolic rational bookkeeping scale for base symbols and attached dots, not a tick duration.",
            "No ticks_per_quarter was selected; no tempo map, beat grouping, grace steal time, tuplet ratio or tie extension is inferred.",
            "Voice identity remains null everywhere; do not sum a chord or parallel voices into one sequential measure total.",
            "Only two local measures have an explicit printed 3/8 glyph pair. No inherited signature, signature change or symbol meter is inferred for the other systems.",
            "The source PDF visual glyphs/vectors do not carry an explicit Score timeline; independently proven means visible evidence only.",
        ],
        "time_signatures": v25["time_signature_scan"]["stacked_time_signature_pairs"],
        "printed_meter_summary": {
            "music_type3_stacked_digit_pairs": len(v25["time_signature_scan"]["stacked_time_signature_pairs"]),
            "pairs_by_display": dict(sorted(collections.Counter(t["display_text"] for t in v25["time_signature_scan"]["stacked_time_signature_pairs"]).items())),
            "systems_with_explicit_pair": [f"p{t['page']:03d}-s{t['system']:02d}" for t in v25["time_signature_scan"]["stacked_time_signature_pairs"]],
            "measures_whose_system_starts_with_explicit_pair": measure_feature_counts["measures_on_systems_with_printed_meter_glyph"],
            "measures_with_own_immediately_preceding_pair": measure_feature_counts["measures_with_local_printed_meter_glyph"],
            "system_header_music_character_inventory": v25["time_signature_scan"]["system_header_music_character_inventory"],
            "no_numeric_measure_duration_derived_from_pair": True,
        },
        "notehead_resolution_summary": {
            "previous_v24_specific_single_duration_positions": 1087,
            "after_v25_single_definite_duration_positions": sum(single_base_counts.values()),
            "visible_duration_status_counts_after": dict(sorted(status_counts.items())),
            "single_duration_base_class_counts": dict(sorted(single_base_counts.items())),
            "single_duration_attached_dot_count_histogram": {str(k): v for k, v in sorted(single_dotted_counts.items())},
            "single_duration_symbolic_128th_unit_histogram": {str(k): v for k, v in sorted(single_units_counts.items())},
            "single_duration_positions_by_base_class": dict(sorted(single_base_counts.items())),
            "coincident_unison_two_duration_positions": 2,
            "coincident_unison_specific_duration_set_each": ["note_eighth", "note_16th"],
            "small_grace_ornament_head_positions": 17,
            "ordinary_positions_total": 1090,
            "ordinary_positions_with_definite_visible_stem_evidence": 1090,
            "ordinary_positions_with_one_single_duration": 1088,
            "ordinary_positions_with_two_different_durations": 2,
            "raw_pdf_music_notehead_glyph_draws": v25["counts"]["raw_music_notehead_glyph_draws"],
            "raw_pdf_total": v25["counts"]["raw_music_notehead_glyph_draws_total"],
            "raw_pdf_duplicate_ordinary_draws_from_coincident_unisons": 2,
            "v22_distinct_print_positions": 1107,
            "note_on_single_head_individually_proven_tick": False,
        },
        "visible_dot_summary": {
            "music_dot_glyphs": 171,
            "attached_to_distinct_noteheads": len(dot_counts),
            "attached_dot_to_note_links": sum(dot_counts.values()),
            "notes_with_one_attached_dot": sum(1 for v in dot_counts.values() if v == 1),
            "notes_with_two_attached_dots": sum(1 for v in dot_counts.values() if v == 2),
            "unattached_music_dots_not_used": len(unattached_dots),
            "unattached_detail": unattached_dots,
            "limit": "attachment is geometric; nominal dot augmentation is conventional symbol arithmetic, not tick duration",
        },
        "visible_rest_summary": {
            "rest_glyphs_total": sum(rest_counts.values()),
            "by_visible_symbol": dict(sorted(rest_counts.items())),
            "block_rest_glyphs_no_duration_claim": rest_counts["block_rest_symbol_semantics_unclaimed"],
            "rests_not_converted_to_ticks": True,
        },
        "tuplet_summary": {
            "numerals_3": 20,
            "candidate_groups": len(tuplets_by_id),
            "candidate_group_extent_kinds": dict(sorted(collections.Counter(t["extent_kind"] for t in tuplets_by_id.values()).items())),
            "candidate_groups_in_measures": measure_feature_counts["measures_with_tuplet_candidate_groups"],
            "all_ratio_scope_onset_tick_semantics_unresolved": True,
        },
        "measure_feature_counts": measure_feature_counts,
        "tick_reconciliation_summary": {
            "physical_measures": len(measures_out),
            "measures_with_a_numeric_duration_tick_claimed": 0,
            "measures_with_a_numeric_start_tick_claimed": 0,
            "measures_with_proven_voice_count": 0,
            "measures_with_all_blockers_removed": 0,
            "tick_truth_status": (
                "not derivable from these visible glyphs alone: meter glyphs cover only two local measures, "
                "voice identities and polyphonic slot allocation are null, tuplets/ties/grace timing are unresolved, "
                "and no ticks_per_quarter/Score timeline has been constructed"
            ),
        },
        "measures": measures_out,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n")
    print(
        json.dumps(
            {
                "out": str(args.out),
                "time_signatures": len(result["time_signatures"]),
                "noteheads": result["notehead_resolution_summary"]["visible_duration_status_counts_after"],
                "measure_features": result["measure_feature_counts"],
                "column_categories": dict(sorted(column_categories.items())),
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
