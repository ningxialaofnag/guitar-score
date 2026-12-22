#!/usr/bin/env python3
"""Extract read-only PDF evidence for v25 remaining heads and printed meter.

The script reads the six-page Sor PDF with PyMuPDF, plus the frozen v22/v23/v24
records only for coordinate anchors and prior inventories.  It does not read
detector raw rows, change thresholds/contracts/product code, or create a
LineResult/Score/MusicXML/AcceptedPage/RecognitionEvidence.

It records three visible-evidence questions:
1. the 17 small heads: short stems, aring grace glyphs or shared beam/slash;
2. the one shifted-second head sharing a stem with two other heads;
3. the two coincident unison heads whose two stems carry different beam counts;
and inventories stacked music-font time-signature digit pairs at system starts.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import math
from pathlib import Path

import pymupdf

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V22 = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V23 = EV / "route-detector-2026-12-22-v23-notation-marks-audit/measure-event-columns-v23.json"
V24_TRUTH = EV / "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json"
V24_AUDIT = EV / "route-detector-2026-12-22-v24-notation-association-audit/notation-association-audit-v24.json"
PDF_SHA = "e416dca7b0ebb0f4fa2fab84a9fd82d1178bf651c4a5c1ba95e4876b81788507"
SCHEMA = "guitar-score.recognition.v25.rhythm-reconciliation-truth/1"
STEM_TOUCH_PT = 4.0
BEAM_X_TOL_PT = 0.6
BEAM_Y_TOL_PT = 3.0
UP_STEM_OFFSET_PT = 5.4
DOWN_STEM_OFFSET_PT = 0.2


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r(value: float, digits: int = 3) -> float:
    return round(float(value), digits)


def path_record(item) -> dict:
    kind = item[0]
    if kind == "l":
        return {
            "kind": "l",
            "from": [r(item[1].x), r(item[1].y)],
            "to": [r(item[2].x), r(item[2].y)],
        }
    if kind == "re":
        rect = item[1]
        return {
            "kind": "re",
            "x": r(rect.x0),
            "y": r(rect.y0),
            "width": r(rect.width),
            "height": r(rect.height),
        }
    return {"kind": str(kind)}


def music_chars(page) -> list[dict]:
    out = []
    for block in page.get_text("rawdict")["blocks"]:
        for line in block.get("lines", []):
            for span in line.get("spans", []):
                font = str(span.get("font", ""))
                if not font.startswith("T") or font.startswith("Times"):
                    continue
                for ch in span["chars"]:
                    out.append(
                        {
                            "char": str(ch["c"]),
                            "font": font,
                            "font_size": r(span["size"]),
                            "origin_pt": [r(ch["origin"][0]), r(ch["origin"][1])],
                            "bbox_pt": [r(v) for v in ch["bbox"]],
                            "span_text": "".join(c["c"] for c in span["chars"]),
                        }
                    )
    return out


def vertical_line_candidates(doc) -> list[dict]:
    """All short/long thin vertical stroke items, including non-stem decoys."""
    out = []
    for page_no, page in enumerate(doc, 1):
        for drawing_index, drawing in enumerate(page.get_drawings()):
            if drawing["type"] != "s":
                continue
            width = float(drawing.get("width") or 0.0)
            if not (0.35 <= width <= 0.70):
                continue
            for item_index, item in enumerate(drawing["items"]):
                if item[0] != "l":
                    continue
                a, b = item[1], item[2]
                if abs(float(a.x) - float(b.x)) >= 0.05:
                    continue
                y0, y1 = sorted((float(a.y), float(b.y)))
                length = y1 - y0
                if not (8.0 <= length <= 70.0):
                    continue
                out.append(
                    {
                        "page": page_no,
                        "drawing_index": drawing_index,
                        "item_index": item_index,
                        "x_pt": r(a.x),
                        "y0_pt": r(y0),
                        "y1_pt": r(y1),
                        "length_pt": r(length, 4),
                        "width_pt": r(width, 4),
                        "drawing_type": str(drawing["type"]),
                        "drawing_item_count": len(drawing["items"]),
                    }
                )
    return out


def stem_system_map(v22: dict) -> dict[tuple[int, int], dict]:
    return {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}


def old_stem_keys(v22: dict) -> set[tuple]:
    return {
        (int(s["page"]), int(s["system"]), r(stem["x_pt"]), r(stem["y0_pt"]), r(stem["y1_pt"]))
        for s in v22["systems"]
        for stem in s["stems"]
    }


def beam_count_for_stem(system: dict, stem: dict) -> int:
    sx = float(stem["x_pt"])
    sy0, sy1 = float(stem["y0_pt"]), float(stem["y1_pt"])
    return sum(
        1
        for beam in system["beam_segments"]
        if float(beam["x0_pt"]) - BEAM_X_TOL_PT <= sx <= float(beam["x1_pt"]) + BEAM_X_TOL_PT
        and float(beam["y0_pt"]) <= sy1 + BEAM_Y_TOL_PT
        and float(beam["y1_pt"]) >= sy0 - BEAM_Y_TOL_PT
    )


def duration_from_beams(count: int) -> tuple[str | None, str | None]:
    return {
        0: (None, "zero_beam_needs_flag_or_no_flag_evidence"),
        1: ("note_eighth", "one_visible_beam_layer"),
        2: ("note_16th", "two_visible_beam_layers"),
        3: ("note_32nd", "three_visible_beam_layers"),
    }.get(count, (None, "beam_count_not_in_single_stem_regular_range"))


def grace_drawing_index(candidates: list[dict], page: int, x: float, y: float) -> list[dict]:
    return [
        c
        for c in candidates
        if c["page"] == page
        and 2.5 <= c["x_pt"] - x <= 4.5
        and 8.0 <= c["length_pt"] <= 11.0
        and abs(c["y1_pt"] - y) <= 0.05
    ]


def slanted_strokes_near(doc, page_no: int, x0: float, x1: float, y_lo: float, y_hi: float) -> list[dict]:
    """Thin non-vertical stroke items crossing the grace stems' upper region."""
    out = []
    page = doc[page_no - 1]
    for drawing_index, drawing in enumerate(page.get_drawings()):
        if drawing["type"] != "s":
            continue
        width = float(drawing.get("width") or 0.0)
        if not (0.6 <= width <= 0.9):
            continue
        for item_index, item in enumerate(drawing["items"]):
            if item[0] != "l":
                continue
            a, b = item[1], item[2]
            lo_x, hi_x = sorted((float(a.x), float(b.x)))
            lo_y, hi_y = sorted((float(a.y), float(b.y)))
            if hi_x <= x0 or lo_x >= x1:
                continue
            if lo_y < y_lo or hi_y > y_hi:
                continue
            if abs(float(a.x) - float(b.x)) >= 0.5:
                out.append(
                    {
                        "drawing_index": drawing_index,
                        "item_index": item_index,
                        "width_pt": r(width, 3),
                        "from_pt": [r(a.x), r(a.y)],
                        "to_pt": [r(b.x), r(b.y)],
                    }
                )
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, required=True)
    ap.add_argument("--v22", type=Path, default=V22)
    ap.add_argument("--v23", type=Path, default=V23)
    ap.add_argument("--v24-truth", type=Path, default=V24_TRUTH)
    ap.add_argument("--v24-audit", type=Path, default=V24_AUDIT)
    ap.add_argument("--out", type=Path, default=HERE / "sor-rhythm-reconciliation-truth-v25.json")
    args = ap.parse_args()

    pdf_sha = sha(args.pdf)
    if pdf_sha != PDF_SHA:
        raise SystemExit(f"unexpected PDF SHA-256: {pdf_sha}")
    v22 = json.loads(args.v22.read_text())
    v23 = json.loads(args.v23.read_text())
    v24_truth = json.loads(args.v24_truth.read_text())
    v24_audit = json.loads(args.v24_audit.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if v23.get("schema") != "guitar-score.recognition.v23.measure-event-columns/1":
        raise SystemExit("wrong v23 columns schema")
    if v24_truth.get("schema") != "guitar-score.recognition.v24.notation-structure-truth/1":
        raise SystemExit("wrong v24 truth schema")
    if v24_audit.get("schema") != "guitar-score.recognition.v24.notation-association-audit/1":
        raise SystemExit("wrong v24 audit schema")
    if any(
        x.get("source_pdf_sha256") != pdf_sha
        for x in (v22, v24_truth)
    ) or v23.get("inputs", {}).get("source_pdf_sha256") != pdf_sha:
        raise SystemExit("input truth is not bound to the selected PDF")

    doc = pymupdf.open(args.pdf)
    by_system = stem_system_map(v22)
    v23_by_system = {(int(s["page"]), int(s["system"])): s for s in v23["systems"]}
    unresolved = v24_audit["summary"]["zero_beam_single_flag_coverage"]["remaining_unresolved_notes"]
    if len(unresolved) != 20:
        raise SystemExit("expected the 20 v24 unresolved heads")
    candidates = vertical_line_candidates(doc)
    old_keys = old_stem_keys(v22)
    # Compare by (page,system,x,y0,y1); systems come from the same PDF staff map.
    def candidate_key(c: dict) -> tuple:
        system = min(
            (s for s in v22["systems"] if int(s["page"]) == c["page"]),
            key=lambda s: abs(
                (c["y0_pt"] + c["y1_pt"]) / 2.0
                - (float(s["staff_top_pt"]) + float(s["staff_bottom_pt"])) / 2.0
            ),
        )
        return (c["page"], int(system["system"]), r(c["x_pt"]), r(c["y0_pt"]), r(c["y1_pt"]))

    for c in candidates:
        c["candidate_key"] = list(candidate_key(c))
        c["in_v22_stems"] = tuple(c["candidate_key"]) in old_keys
    fresh_candidates = [c for c in candidates if not c["in_v22_stems"]]

    # Flatten music characters per page once.
    chars_by_page = {p: music_chars(doc[p - 1]) for p in range(1, len(doc) + 1)}

    grace_rows = []
    for item in unresolved:
        if item["glyph"] != "ä":
            continue
        page_no = int(item["page"])
        system_no = int(item["system"])
        x, y = float(item["x_pt"]), float(item["y_pt"])
        system = by_system[(page_no, system_no)]
        stems = grace_drawing_index(candidates, page_no, x, y)
        if len(stems) != 1:
            raise SystemExit(f"grace head does not have one short stem: {item} -> {stems}")
        stem = stems[0]
        aring = [
            c
            for c in chars_by_page[page_no]
            if c["char"] == "å"
            and abs(c["origin_pt"][0] - x) < 5.0
            and abs(c["origin_pt"][1] - y) < 12.0
        ]
        beam_count = beam_count_for_stem(
            system,
            {"x_pt": stem["x_pt"], "y0_pt": stem["y0_pt"], "y1_pt": stem["y1_pt"]},
        )
        # Visible following principal column in the already-frozen v23 order.
        frame = v23_by_system[(page_no, system_no)]
        owner_measure = None
        following = []
        for measure in frame["measures"]:
            for event in measure["events"]:
                if event["event_kind"] != "note_column":
                    continue
                for member in event["ordered_noteheads_top_to_bottom"]:
                    if (
                        abs(float(member["x_pt"]) - x) <= 0.011
                        and abs(float(member["y_pt"]) - y) <= 0.011
                        and member["glyph"] == "ä"
                    ):
                        owner_measure = int(measure["measure_index_in_system_0based"])
                if any(m["glyph"] == "œ" for m in event["ordered_noteheads_top_to_bottom"]) and float(
                    event["column_x_pt"]
                ) > x:
                    following.append((float(event["column_x_pt"]), measure))
        following.sort(key=lambda z: z[0])
        if not following or owner_measure is None:
            raise SystemExit(f"grace owner/following principal column missing: {item}")
        next_x, next_measure = following[0]
        if int(next_measure["measure_index_in_system_0based"]) != owner_measure:
            raise SystemExit(f"grace next principal column is in another measure: {item}")
        row = {
            "page": page_no,
            "system": system_no,
            "measure_index_in_system_0based": owner_measure,
            "head_x_pt": r(x),
            "head_y_pt": r(y),
            "glyph": "ä",
            "short_stem": {
                **stem,
                "x_offset_from_head_pt": r(stem["x_pt"] - x),
                "in_v22_stem_inventory": stem["in_v22_stems"],
            },
            "short_stem_drawing_group": stem["drawing_index"],
            "aring_glyphs": aring,
            "stem_beam_count": beam_count,
            "following_principal_column_x_pt": r(next_x),
            "following_principal_dx_pt": r(next_x - x),
            "same_measure_as_following_principal_column": True,
            "cross_stem_slash_strokes": [],
            "visible_head_role": "small_grace_ornament_head_with_visible_short_stem",
            "regular_measure_duration_status": "not_a_regular_measured_slot_grace_tick_unresolved",
            "tick_semantics": "unresolved; no grace tick/steal-time/onset claim",
        }
        if aring:
            row["visible_grace_mark_kind"] = "single_aring_music_glyph_adjacent_to_stem_top_no_beam"
        else:
            slash = slanted_strokes_near(
                doc,
                page_no,
                float(stem["x_pt"]) - 0.5,
                float(stem["x_pt"]) + 0.5,
                float(stem["y0_pt"]) - 2.0,
                float(stem["y0_pt"]) + 7.0,
            )
            row["cross_stem_slash_strokes"] = slash
            row["visible_grace_mark_kind"] = "small_grace_in_shared_beam_group_with_cross_stem_slash"
        grace_rows.append(row)

    if len(grace_rows) != 17:
        raise SystemExit(f"expected 17 small heads, got {len(grace_rows)}")

    # Group small heads that share one drawn short-stem stroke (the only pair).
    grace_groups: dict[tuple, list[dict]] = collections.defaultdict(list)
    for row in grace_rows:
        grace_groups[(row["page"], row["system"], row["short_stem_drawing_group"])].append(row)
    grace_group_rows = []
    for gi, group_key in enumerate(sorted(grace_groups), 1):
        members = sorted(grace_groups[group_key], key=lambda z: z["head_x_pt"])
        if not all(m["stem_beam_count"] == (1 if len(members) == 2 else 0) for m in members):
            raise SystemExit("unexpected grace beam grouping")
        if len(members) == 2:
            stems = [m["short_stem"] for m in members]
            x0 = min(float(s["x_pt"]) for s in stems)
            x1 = max(float(s["x_pt"]) for s in stems)
            y_lo = min(float(s["y0_pt"]) for s in stems) - 2.0
            y_hi = max(float(s["y0_pt"]) for s in stems) + 7.0
            slash = slanted_strokes_near(doc, group_key[0], x0, x1, y_lo, y_hi)
            for member in members:
                member["cross_stem_slash_strokes"] = slash
        grace_group_rows.append(
            {
                "grace_group_id": f"p{group_key[0]:03d}-s{group_key[1]:02d}-grace-group-{gi:02d}",
                "page": group_key[0],
                "system": group_key[1],
                "stem_drawing_index": group_key[2],
                "head_count": len(members),
                "stem_count": len(members),
                "shared_beam_count": members[0]["stem_beam_count"],
                "head_positions_pt": [
                    [m["head_x_pt"], m["head_y_pt"]] for m in members
                ],
                "aring_glyph_count": sum(len(m["aring_glyphs"]) for m in members),
                "cross_stem_slash_count": len(members[0]["cross_stem_slash_strokes"]),
                "relation_to_following_principal_column": "within the same local physical measure",
            }
        )

    # One normal-size head whose printed x is shifted across a shared stem.
    shared_rows = []
    for item in unresolved:
        if item["status"] != "no_touching_stem":
            continue
        page_no, system_no = int(item["page"]), int(item["system"])
        x, y = float(item["x_pt"]), float(item["y_pt"])
        system = by_system[(page_no, system_no)]
        touching = []
        for c in candidates:
            if c["page"] != page_no:
                continue
            dx = c["x_pt"] - x
            if not (
                (0.05 <= dx <= 0.50 or 5.0 <= dx <= 5.8)
                and float(c["y0_pt"]) - STEM_TOUCH_PT <= y <= float(c["y1_pt"]) + STEM_TOUCH_PT
            ):
                continue
            # Keep only this system's head-to-stem y locality.
            if not (float(system["staff_top_pt"]) - 30.0 <= c["y0_pt"] <= float(system["staff_bottom_pt"]) + 30.0):
                continue
            touching.append(c)
        if len(touching) != 1:
            raise SystemExit(f"no-stem head should have one shared stem: {item} -> {touching}")
        stem = touching[0]
        heads_on_stem = []
        for note in system["noteheads"]:
            if note["glyph"] != "œ":
                continue
            dx = float(stem["x_pt"]) - float(note["x_pt"])
            if not (0.05 <= dx <= 0.50 or 5.0 <= dx <= 5.8):
                continue
            if not (
                float(stem["y0_pt"]) - STEM_TOUCH_PT
                <= float(note["y_pt"])
                <= float(stem["y1_pt"]) + STEM_TOUCH_PT
            ):
                continue
            heads_on_stem.append(
                {
                    "x_pt": r(note["x_pt"], 2),
                    "y_pt": r(note["y_pt"], 2),
                    "x_offset_from_stem_pt": r(dx, 3),
                    "visible_side": "left_of_stem_up_stroke" if dx > 2.0 else "right_of_stem_down_stroke",
                }
            )
        if len(heads_on_stem) != 3:
            raise SystemExit(f"expected three heads on shared stem, got {heads_on_stem}")
        beam_count = beam_count_for_stem(system, stem)
        duration, reason = duration_from_beams(beam_count)
        if duration != "note_eighth":
            raise SystemExit(f"expected shared eighth stem, got {beam_count}")
        shared_rows.append(
            {
                "page": page_no,
                "system": system_no,
                "target_head": {"x_pt": r(x, 2), "y_pt": r(y, 2), "glyph": "œ"},
                "shared_stem": {
                    **stem,
                    "in_v22_stem_inventory": stem["in_v22_stems"],
                },
                "heads_touching_this_shared_stem": heads_on_stem,
                "beam_count_at_shared_stem": beam_count,
                "duration_class_from_shared_stem": duration,
                "duration_basis": reason,
                "prior_column_only_stem_assignment": (
                    "v22 attach_stems_and_beams assigns the stem to the x=381.13 column by "
                    "its smaller predicted up-stem offset; the target is in the separate "
                    "x-clustered x=386.25 column and therefore received 0 attached stems."
                ),
                "visible_relation": "staggered written second sharing one stem with two left-side heads",
            }
        )

    if len(shared_rows) != 1:
        raise SystemExit(f"expected one shared-stem head, got {len(shared_rows)}")

    coincident_rows = []
    for item in unresolved:
        if item["status"] != "multiple_touching_stems":
            continue
        page_no, system_no = int(item["page"]), int(item["system"])
        x, y = float(item["x_pt"]), float(item["y_pt"])
        system = by_system[(page_no, system_no)]
        occurrences = [
            c
            for c in chars_by_page[page_no]
            if c["char"] == "œ" and c["origin_pt"] == [r(x, 2), r(y, 2)]
        ]
        if len(occurrences) != 2:
            raise SystemExit(f"coincident head needs two PDF glyph draws: {item} -> {len(occurrences)}")
        stems = []
        for c in candidates:
            if c["page"] != page_no:
                continue
            dx = c["x_pt"] - x
            if not (0.05 <= dx <= 0.50 or 5.0 <= dx <= 5.8):
                continue
            if not (
                float(c["y0_pt"]) - STEM_TOUCH_PT <= y <= float(c["y1_pt"]) + STEM_TOUCH_PT
            ):
                continue
            if not (float(system["staff_top_pt"]) - 30.0 <= c["y0_pt"] <= float(system["staff_bottom_pt"]) + 30.0):
                continue
            beam_count = beam_count_for_stem(system, c)
            duration, reason = duration_from_beams(beam_count)
            stems.append(
                {
                    **c,
                    "x_offset_from_head_pt": r(dx, 3),
                    "direction": "up" if dx > 2.0 else "down",
                    "beam_count": beam_count,
                    "duration_class": duration,
                    "duration_basis": reason,
                }
            )
        stems.sort(key=lambda s: (s["x_pt"]))
        if len(stems) != 2 or {s["direction"] for s in stems} != {"up", "down"}:
            raise SystemExit(f"coincident unison needs one up and one down stem: {stems}")
        if sorted(s["duration_class"] for s in stems) != ["note_16th", "note_eighth"]:
            raise SystemExit(f"unexpected unison durations: {stems}")
        coincident_rows.append(
            {
                "page": page_no,
                "system": system_no,
                "visible_position_pt": [r(x, 2), r(y, 2)],
                "glyph": "œ",
                "raw_pdf_glyph_draw_count_same_origin_and_bbox": len(occurrences),
                "raw_pdf_glyph_draws": occurrences,
                "prior_v22_distinct_position_count": 1,
                "stem_contexts": stems,
                "specific_duration_classes_at_this_position": sorted(
                    s["duration_class"] for s in stems
                ),
                "attribution": (
                    "two coincident PDF notehead glyph draws overprinted at one visible position, "
                    "with one up-stem and one down-stem carrying different definite beam classes; "
                    "this is consistent with two coincident unison voice heads, but voice identity "
                    "remains null and no single duration may be assigned to the position"
                ),
                "voice_identity": None,
                "tick_semantics": "unresolved; the two durations share one visible head position",
            }
        )

    if len(coincident_rows) != 2:
        raise SystemExit(f"expected two coincident unison heads, got {len(coincident_rows)}")

    fresh_grace_keys = {
        (row["page"], row["short_stem"]["drawing_index"], row["short_stem"]["item_index"])
        for row in grace_rows
        if not row["short_stem"]["in_v22_stem_inventory"]
    }
    fresh_other = [
        c
        for c in fresh_candidates
        if (c["page"], c["drawing_index"], c["item_index"]) not in fresh_grace_keys
    ]

    # Scan large music-font digit glyphs and stack them vertically by system.
    digit_chars = []
    for page_no in range(1, len(doc) + 1):
        for c in chars_by_page[page_no]:
            if c["char"].strip() and c["font_size"] >= 14.0:
                nearest = min(
                    v22["systems"],
                    key=lambda s: abs(
                        c["origin_pt"][1]
                        - (float(s["staff_top_pt"]) + float(s["staff_bottom_pt"])) / 2.0
                    )
                    if int(s["page"]) == page_no
                    else 1e9,
                )
                d = dict(c)
                d["page"] = page_no
                d["system"] = int(nearest["system"])
                if c["char"].isdigit():
                    d["vertical_distance_to_staff_center_pt"] = r(
                        abs(
                            c["origin_pt"][1]
                            - (float(nearest["staff_top_pt"]) + float(nearest["staff_bottom_pt"])) / 2.0
                        )
                    )
                    digit_chars.append(d)
    if len(digit_chars) != 4:
        raise SystemExit(f"expected four large music digit glyphs, got {digit_chars}")

    pairs_by_system: dict[tuple[int, int], list[dict]] = collections.defaultdict(list)
    for c in digit_chars:
        pairs_by_system[(int(c["page"]), int(c["system"]))].append(c)
    time_signatures = []
    for gi, key in enumerate(sorted(pairs_by_system), 1):
        chars = sorted(pairs_by_system[key], key=lambda c: c["origin_pt"][1])
        if [c["char"] for c in chars] != ["3", "8"]:
            raise SystemExit(f"unexpected large digit pair: {chars}")
        page_no, system_no = key
        system = by_system[key]
        top, bottom = chars
        if abs(top["origin_pt"][0] - bottom["origin_pt"][0]) > 0.5:
            raise SystemExit(f"digits not vertically stacked: {chars}")
        first_note_x = min(float(n["x_pt"]) for n in system["noteheads"])
        if not (top["origin_pt"][0] < first_note_x):
            raise SystemExit("time signature not left of first note")
        time_signatures.append(
            {
                "time_signature_id": f"p{page_no:03d}-s{system_no:02d}-meter-glyph-pair-{gi:02d}",
                "page": page_no,
                "system": system_no,
                "numerator_digit": top["char"],
                "denominator_digit": bottom["char"],
                "display_text": f"{top['char']}/{bottom['char']}",
                "font": top["font"],
                "font_size": top["font_size"],
                "numerator_origin_pt": top["origin_pt"],
                "denominator_origin_pt": bottom["origin_pt"],
                "x_origin_delta_between_digits_pt": r(
                    float(top["origin_pt"][0]) - float(bottom["origin_pt"][0])
                ),
                "combined_glyph_bbox_pt": [
                    r(min(v for c in chars for v in (c["bbox_pt"][0], c["bbox_pt"][2]))),
                    r(min(v for c in chars for v in (c["bbox_pt"][1], c["bbox_pt"][3]))),
                    r(max(v for c in chars for v in (c["bbox_pt"][0], c["bbox_pt"][2]))),
                    r(max(v for c in chars for v in (c["bbox_pt"][1], c["bbox_pt"][3]))),
                ],
                "staff_top_pt": r(system["staff_top_pt"], 2),
                "staff_bottom_pt": r(system["staff_bottom_pt"], 2),
                "first_note_column_x_pt": r(first_note_x, 2),
                "left_of_first_note_column": True,
                "both_digit_origins_within_staff_vertical_band": (
                    float(top["origin_pt"][1]) >= float(system["staff_top_pt"]) - 5.1
                    and float(bottom["origin_pt"][1]) <= float(system["staff_bottom_pt"]) + 5.1
                ),
                "visible_evidence": "two large vertically stacked Type3 music digits 3 above 8",
                "scope_limit": (
                    "visible printed glyph pair only; beat unit/grouping, tempo, grace timing, "
                    "tuplet ratio and any unprinted inherited meter are not supplied by this pair"
                ),
            }
        )

    if len(time_signatures) != 2:
        raise SystemExit(f"expected two printed time signatures, got {time_signatures}")

    header_chars = collections.Counter()
    notehead_glyph_draws = collections.Counter(
        c["char"]
        for page_chars in chars_by_page.values()
        for c in page_chars
        if c["char"] in ("œ", "ä")
    )
    if notehead_glyph_draws != {"œ": 1092, "ä": 17}:
        raise SystemExit(f"unexpected PDF notehead glyph draw inventory: {notehead_glyph_draws}")
    for system in v22["systems"]:
        page_no, system_no = int(system["page"]), int(system["system"])
        first_note_x = min(float(n["x_pt"]) for n in system["noteheads"])
        for c in chars_by_page[page_no]:
            if c["char"].strip() and abs(
                c["origin_pt"][1] - (float(system["staff_top_pt"]) + 20.0)
            ) <= 25.0 and c["origin_pt"][0] < first_note_x and c["font_size"] >= 14.0:
                header_chars[c["char"]] += 1

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 PDF evidence for 17 small grace heads, one shifted-second "
            "shared-stem head and two coincident-unison heads; plus explicit stacked meter "
            "digit pairs. Not a Score/LineResult/AcceptedPage/evidence pack and not tick truth."
        ),
        "source_pdf_sha256": pdf_sha,
        "inputs": {
            "v22_truth_sha256": sha(args.v22),
            "v23_columns_sha256": sha(args.v23),
            "v24_truth_sha256": sha(args.v24_truth),
            "v24_audit_sha256": sha(args.v24_audit),
            "pdf_px_per_pt": float(v22["pdf_px_per_pt"]),
        },
        "method": (
            "PyMuPDF reads Type3 text glyphs and vector stroke items directly from the "
            "six-page PDF. Wide vertical-stroke scan (width 0.35–0.70 pt, length 8–70 pt) "
            "adds short grace stems missed by the prior >=10 pt / >=0.4 pt filter; the scan "
            "is only compared and associated geometrically, never used to rewrite v22. "
            "Beam counts use the frozen v22 black-filled beam segments and the prior geometric "
            "overlap rule. Coordinates are PDF points at 4 px/pt."
        ),
        "limits": [
            "Six seen Sor pages only; deterministic convenience sample, not a blind or general accuracy test.",
            "Heads/beam counts are visible glyph geometry; they do not encode time signature applicability, beats, tuplets, ties, voice IDs or ticks.",
            "Small grace heads are classified by visible grace writing only; their performed timing/steal time is not established.",
            "Two coincident unison heads occupy one printed position; duplicates and voice mapping remain explicit evidence gaps.",
            "Time-signature scan finds large vertically stacked music-font digit pairs; it does not claim that absence means a measure has no inherited meter.",
            "No detector rows, thresholds, contracts, rules, models, product code, LineResult, Score or RecognitionEvidence were read/changed/written.",
        ],
        "stem_inventory_check": {
            "broad_vertical_stroke_candidates": len(candidates),
            "same_coordinate_key_as_v22_stems": len(candidates) - len(fresh_candidates),
            "additional_candidates_not_in_v22": len(fresh_candidates),
            "additional_candidate_breakdown": {
                "grace_short_stems": len(fresh_grace_keys),
                "unrelated_short_vertical_stroke_not_attached_to_remaining_heads": len(fresh_other),
            },
            "additional_candidates": fresh_candidates,
            "grace_short_stems_total": len(grace_rows),
            "grace_short_stems_already_in_v22_inventory": sum(
                1 for row in grace_rows if row["short_stem"]["in_v22_stem_inventory"]
            ),
            "grace_short_stems_absent_from_v22_inventory": sum(
                1 for row in grace_rows if not row["short_stem"]["in_v22_stem_inventory"]
            ),
        },
        "small_grace_heads": grace_rows,
        "small_grace_groups": grace_group_rows,
        "shared_stem_shifted_second_heads": shared_rows,
        "coincident_unison_heads": coincident_rows,
        "time_signature_scan": {
            "rule": "music Type3 characters only (Times text excluded), font size >=14 pt; keep all digit characters then stack by system",
            "large_digit_characters": digit_chars,
            "stacked_time_signature_pairs": time_signatures,
            "system_header_music_character_inventory": dict(sorted(header_chars.items())),
            "header_rule": "non-space music-font chars with font size >=14 left of the first v22 note column and within 25 pt of the staff vertical band",
        },
        "counts": {
            "unresolved_v24_heads_examined": len(unresolved),
            "small_grace_heads": len(grace_rows),
            "small_grace_groups": len(grace_group_rows),
            "small_grace_single_groups": sum(1 for g in grace_group_rows if g["head_count"] == 1),
            "small_grace_beamed_pair_groups": sum(1 for g in grace_group_rows if g["head_count"] == 2),
            "small_grace_heads_with_exactly_one_short_stem": len(grace_rows),
            "small_grace_heads_with_aring_glyph": sum(1 for row in grace_rows if row["aring_glyphs"]),
            "small_grace_heads_with_explicit_cross_stem_slash": sum(
                1 for row in grace_rows if row["cross_stem_slash_strokes"]
            ),
            "small_grace_heads_beamed": sum(1 for row in grace_rows if row["stem_beam_count"] == 1),
            "shared_stem_shifted_second_heads": len(shared_rows),
            "shared_stem_heads_total_on_one_stem": sum(
                len(row["heads_touching_this_shared_stem"]) for row in shared_rows
            ),
            "coincident_unison_positions": len(coincident_rows),
            "coincident_unison_raw_pdf_glyph_draws": sum(
                row["raw_pdf_glyph_draw_count_same_origin_and_bbox"] for row in coincident_rows
            ),
            "coincident_unison_stem_contexts": sum(len(row["stem_contexts"]) for row in coincident_rows),
            "time_signature_glyph_pairs": len(time_signatures),
            "time_signature_digit_glyphs": len(digit_chars),
            "raw_music_notehead_glyph_draws": dict(sorted(notehead_glyph_draws.items())),
            "raw_music_notehead_glyph_draws_total": sum(notehead_glyph_draws.values()),
        },
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n")
    print(json.dumps({"out": str(args.out), "counts": result["counts"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
