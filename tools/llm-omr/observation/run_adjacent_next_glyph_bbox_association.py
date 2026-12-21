#!/usr/bin/env python3
"""R213 p04/p05 r10: pixel-anchored association of model-labelled glyphs.

The r9 glyph inventory separated shape recognition from association, but it
used the model's coarse self-reported glyph centre for the vertical match.
That failed on flats: the glyph's visible ink extends upward from the bowl, so
its bbox centre sits well above the notehead it modifies.  Re-reading the
same r9 responses with pixels gives the missing geometric step:

* use each model-reported glyph only as a candidate shape/type observation;
* inside the already-frozen chord image, find the actual ink fragment(s)
  supporting that glyph: tall complete glyphs remain one component, while
  staff-line cuts are bridged by unioning nearby fragments whose vertical span
  contains the reported x position;
* for flat use the bowl anchor ``bbox_bottom - 0.25 * bbox_height``; for sharp
  and natural use the bbox centre;
* associate each glyph anchor to the vertically nearest measured chord head,
  one-to-one, and fill unassigned heads with none.

The model's reported y is only a search seed for the local ink; the final
association uses program-measured pixels and measured head centres.  No
crop, pitch or candidate selection comes from model bbox output.

Inputs are the frozen r8 prediction (p05 m63 and p04 m60 chord 1 already
resolved), r9 responses/targets/crops, and the r8 votes for the edge-doubt
release.  No new provider call is made, and truth is never loaded.
"""

from __future__ import annotations

import argparse
import copy
import json
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from run_adjacent_next_contextual_accidental import _edge_crop_doubt
from run_adjacent_recovery import _auto, convert_all
from run_p01 import sha256_file


def _components(image: np.ndarray) -> list[dict[str, Any]]:
    """Ink components after removing long staff lines only."""
    ink = (image < 180).astype(np.uint8)
    lines = cv2.morphologyEx(
        ink,
        cv2.MORPH_OPEN,
        cv2.getStructuringElement(cv2.MORPH_RECT, (80, 1)),
    )
    clean = ink.copy()
    clean[lines > 0] = 0
    count, _, stats, centroids = cv2.connectedComponentsWithStats(clean, 8)
    out: list[dict[str, Any]] = []
    for index in range(1, count):
        x, y, w, h, area = map(int, stats[index])
        if area < 25 or h < 5 or w < 3:
            continue
        out.append(
            {
                "index": index,
                "x0": x,
                "y0": y,
                "x1": x + w,
                "y1": y + h,
                "w": w,
                "h": h,
                "area": area,
                "cx": float(centroids[index][0]),
                "cy": float(centroids[index][1]),
            }
        )
    return out


def _bbox_from_components(items: list[dict[str, Any]]) -> tuple[int, int, int, int]:
    return (
        min(c["x0"] for c in items),
        min(c["y0"] for c in items),
        max(c["x1"] for c in items),
        max(c["y1"] for c in items),
    )


def _resolve_pixel_bbox(
    image: np.ndarray, components: list[dict[str, Any]], glyph: dict[str, Any]
) -> dict[str, Any] | None:
    """Find the actual ink support for one model-reported glyph.

    The model's x,y are approximate.  We keep components whose x interval
    contains the reported x (with a small tolerance).  If one tall complete
    glyph (natural/flat) is present there, use only that component; otherwise
    union the nearby fragments split by staff lines.  Thin horizontal residue
    is already excluded by min height.
    """
    height, width = image.shape[:2]
    px = float(glyph["x"]) * width
    py = float(glyph["y"]) * height
    local: list[dict[str, Any]] = []
    for c in components:
        contains_x = c["x0"] - 4 <= px <= c["x1"] + 4
        near_y = abs(c["cy"] - py) <= 180.0
        if contains_x and near_y:
            local.append(c)
    if not local:
        return None
    complete = [
        c
        for c in local
        if c["h"] >= 120 and c["h"] / max(1, c["w"]) >= 1.7
    ]
    if complete:
        chosen = min(
            complete,
            key=lambda c: (abs(c["cy"] - py), abs(c["cx"] - px)),
        )
        items = [chosen]
    else:
        # The local staff-line cuts can leave flat/natural/sharp in 2..4
        # vertically aligned fragments.  Union only fragments that overlap
        # this reported x column.
        items = local
    x0, y0, x1, y1 = _bbox_from_components(items)
    h = y1 - y0
    glyph_type = str(glyph["glyph"])
    if glyph_type == "flat":
        # A flat's stem rises above its bowl; the bowl (lower quarter) is the
        # part aligned with the notehead on the staff.
        anchor_y = y1 - 0.25 * h
        anchor_name = "flat_bowl_bottom_minus_quarter_height"
    else:
        anchor_y = (y0 + y1) / 2.0
        anchor_name = "bbox_vertical_centre"
    return {
        "glyph": glyph_type,
        "model_xy": [float(glyph["x"]), float(glyph["y"])],
        "bbox_px": [int(x0), int(y0), int(x1), int(y1)],
        "bbox_wh": [int(x1 - x0), int(y1 - y0)],
        "anchor_y_px": round(float(anchor_y), 2),
        "anchor_rule": anchor_name,
        "component_indices": [int(c["index"]) for c in items],
        "component_areas": [int(c["area"]) for c in items],
    }


def _associate_read(
    image: np.ndarray,
    components: list[dict[str, Any]],
    glyphs: list[dict[str, Any]],
    target: dict[str, Any],
) -> dict[str, Any]:
    """Map one read's model-labelled glyphs to program-measured chord heads."""
    heads = target["heads"]
    # All head centres in the 2x detail crop are measured cy * 2; the detail
    # crop retains the full measure height, so its scale is exactly 2.
    head_points = [
        {
            "slot": h["slot"],
            "candidate_id": h["candidate_id"],
            "y": float(h["cy"]) * 2.0,
        }
        for h in heads
    ]
    head_x = float(np.mean([h["cx"] for h in heads])) * 2.0 - float(
        target["detail_crop"]["rect_in_measure"][0]
    ) * 2.0
    # Drop only glyphs clearly to the right of the target chord (they belong
    # to a following chord; this is where r9's stray x=.90 sharp is removed).
    filtered = [
        g for g in glyphs if float(g["x"]) * image.shape[1] < head_x - 0.04 * image.shape[1]
    ]
    resolved: list[dict[str, Any]] = []
    for glyph in filtered:
        item = _resolve_pixel_bbox(image, components, glyph)
        if item is None:
            return {
                "ok": False,
                "reason": "model_glyph_has_no_supporting_ink_in_its_x_column",
                "glyph": glyph,
            }
        resolved.append(item)
    used: set[str] = set()
    assignments: list[dict[str, Any]] = []
    labels = {h["slot"]: "none" for h in heads}
    # Process the clearest (smallest vertical distance) first; reject a
    # collision instead of silently stealing another head's glyph.
    ordered = sorted(
        resolved,
        key=lambda g: min(abs(g["anchor_y_px"] - h["y"]) for h in head_points),
    )
    for item in ordered:
        candidate_heads = sorted(
            head_points,
            key=lambda h: (abs(item["anchor_y_px"] - h["y"]), h["slot"]),
        )
        best = candidate_heads[0]
        dist = abs(item["anchor_y_px"] - best["y"])
        if dist > 85.0:
            return {
                "ok": False,
                "reason": "glyph_anchor_too_far_from_any_measured_head",
                "resolved": resolved,
                "best_distance": round(dist, 2),
            }
        if best["slot"] in used:
            return {
                "ok": False,
                "reason": "two_glyphs_claim_same_measured_head",
                "slot": best["slot"],
                "resolved": resolved,
            }
        used.add(best["slot"])
        labels[best["slot"]] = item["glyph"]
        assignments.append(
            {
                "slot": best["slot"],
                "candidate_id": best["candidate_id"],
                "glyph": item["glyph"],
                "anchor_y_px": item["anchor_y_px"],
                "head_y_px": round(best["y"], 2),
                "abs_y_delta_px": round(dist, 2),
                "bbox_px": item["bbox_px"],
                "model_xy": item["model_xy"],
                "anchor_rule": item["anchor_rule"],
                "component_indices": item["component_indices"],
            }
        )
    return {
        "ok": True,
        "labels": labels,
        "filtered_glyphs": filtered,
        "resolved_glyphs": resolved,
        "assignments": assignments,
    }


def _r8_head_unanimous(
    r8_summary: dict[str, Any], target_name: str, slot: str
) -> bool:
    vote = next(v for v in r8_summary["votes"] if v["name"] == target_name)
    labels = []
    for parsed in vote["parsed"]:
        if parsed is None:
            return False
        labels.append(parsed.get(slot))
    return len(labels) == 3 and len(set(labels)) == 1


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r8-contextual-chord-accidentals/prediction.json",
    )
    parser.add_argument(
        "--r8-summary",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r8-contextual-chord-accidentals/summary.json",
    )
    parser.add_argument(
        "--r9",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r9-glyph-inventory-association",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r10-pixel-anchored-glyph-association",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))
    r8_summary = json.loads(args.r8_summary.read_text(encoding="utf-8"))
    r9_summary = json.loads((args.r9 / "summary.json").read_text(encoding="utf-8"))
    r9_targets = {t["name"]: t for t in r9_summary["targets"]}
    r9_votes = {v["name"]: v for v in r9_summary["votes"]}

    # p05 m63 and p04 m60 chord 1 stay at the r8 baseline.  Only chords 2-4
    # are re-associated because r9 was run on the four m60 chords and chord 1
    # contains the system key-signature sharp that is not a local accidental.
    selected = ["p04-m60-c2", "p04-m60-c3", "p04-m60-c4"]
    votes: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    for name in selected:
        target = r9_targets[name]
        image_path = args.r9 / "crops" / f"{name}-chord.png"
        image = cv2.imread(str(image_path), cv2.IMREAD_GRAYSCALE)
        if image is None:
            raise FileNotFoundError(image_path)
        components = _components(image)
        r9_vote = r9_votes[name]
        associations = []
        for glyphs in r9_vote["parsed_glyphs"]:
            if glyphs is None:
                associations.append({"ok": False, "reason": "unparsable_r9_response"})
                continue
            associations.append(_associate_read(image, components, glyphs, target))
        all_ok = all(a.get("ok") for a in associations)
        labels = [a.get("labels") for a in associations if a.get("ok")]
        unanimous = all_ok and len(labels) == 3 and all(x == labels[0] for x in labels)
        votes.append(
            {
                "name": name,
                "image": str(image_path.relative_to(args.r9)),
                "image_sha256": sha256_file(image_path),
                "associations": associations,
                "unanimous": unanimous,
                "admitted": bool(unanimous),
                "admitted_labels": labels[0] if unanimous else None,
            }
        )
        if not unanimous:
            changes.append(
                {
                    "name": name,
                    "admitted": False,
                    "reason": "three_reads_not_same_valid_pixel_anchored_mapping",
                }
            )

    rows: list[dict[str, Any]] = []
    row_by_key = {}
    for original in base["records"]:
        row = copy.deepcopy(original)
        key = (row["page"], int(row["measure"]))
        row_by_key[key] = row
        if key == ("p04", 60):
            by_target = {v["name"]: v for v in votes}
            for name in selected:
                target = r9_targets[name]
                vote = by_target[name]
                if not vote["admitted"]:
                    continue
                for head in target["heads"]:
                    note = next(
                        n
                        for n in row["notes"]
                        if n.get("candidate_id") == head["candidate_id"]
                    )
                    before_label = str(note.get("accidental") or "none")
                    before_pitch = note.get("pitch")
                    before_uncertain = bool(note.get("uncertain"))
                    new_label = vote["admitted_labels"][head["slot"]]
                    note["accidental"] = new_label
                    released = False
                    if before_uncertain and _edge_crop_doubt(note):
                        r8_unanimous = _r8_head_unanimous(
                            r8_summary, name, head["slot"]
                        )
                        if r8_unanimous:
                            note["uncertain"] = False
                            note["r10_contextual_uncertainty_release"] = {
                                "reason": "r8_three_identical_confident_head_labels_plus_r10_pixel_association",
                                "original_raw_doubt": (note.get("raw") or {}).get("doubt"),
                                "r10_slot": head["slot"],
                                "r10_label": new_label,
                            }
                            released = True
                    if (
                        before_label != new_label
                        or before_pitch != note.get("pitch")
                        or before_uncertain != bool(note.get("uncertain"))
                    ):
                        changes.append(
                            {
                                "page": row["page"],
                                "measure": row["measure"],
                                "name": name,
                                "admitted": True,
                                "candidate_id": head["candidate_id"],
                                "slot": head["slot"],
                                "before_accidental": before_label,
                                "after_accidental": new_label,
                                "before_pitch_unconverted": before_pitch,
                                "uncertainty_released": released,
                            }
                        )
            row["r10_pixel_anchored_votes"] = votes
        rows.append(row)

    for row in rows:
        if row["page"] == "p04" and int(row["measure"]) == 60:
            row["notes"] = convert_all(
                row["notes"],
                float(row["staff_top_in_crop"]),
                float(row["staff_bottom_in_crop"]),
            )
            auto = _auto(row["notes"])
            row["predicted"] = [note["pitch"] for note in auto]
            row["automatic"] = len(auto)

    for change in changes:
        if not change.get("page"):
            continue
        row = row_by_key[(change["page"], int(change["measure"]))]
        note = next(
            n for n in row["notes"] if n.get("candidate_id") == change["candidate_id"]
        )
        change["after_pitch"] = note.get("pitch")

    summary = {
        "run": "R213 p04/p05 r10 pixel-anchored association of r9 glyph labels",
        "network_calls_for_replay": 0,
        "new_network_calls": 0,
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "r9_summary": str(args.r9 / "summary.json"),
        "r9_summary_sha256": sha256_file(args.r9 / "summary.json"),
        "truth_used": False,
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "admission_rule": "reuse r9 three model glyph-inventory reads; resolve each reported glyph to program ink fragments in the frozen chord crop; anchor flat at bbox_bottom - 0.25*height, sharp/natural at bbox centre; assign one-to-one to nearest measured head (<=85 px); admit chord only if all three reads give identical mapping; otherwise leave at r8",
        "context": "r9 two unannotated images: complete measure crop + 2x full-staff-height whole-chord crop",
        "selected_targets": selected,
        "targets": [r9_targets[n] for n in selected],
        "votes": votes,
        "admitted_chords": sum(1 for v in votes if v["admitted"]),
        "changes": changes,
        "final_automatic": sum(len(row["predicted"]) for row in rows),
        "per_measure": [
            {
                "page": r["page"],
                "measure": r["measure"],
                "automatic": r["automatic"],
                "predicted": r["predicted"],
            }
            for r in rows
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "admitted_chords": summary["admitted_chords"],
                "labels": {
                    v["name"]: v["admitted_labels"] for v in votes if v["admitted"]
                },
                "changes": changes,
                "final_automatic": summary["final_automatic"],
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
