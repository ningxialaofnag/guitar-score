#!/usr/bin/env python3
"""Zero-call D-041 recheck on the frozen p10 r2 views/images.

The frozen baseline is the key-aware r2 replay (D-038 physical remap was
separate).  Current shape v2 includes the D-039 association fix and this
D-041 detector/rim fix; the public frozen prediction files are not modified.
"""

from __future__ import annotations

import json
import sys
from collections import Counter
from pathlib import Path

import cv2


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
sys.path.insert(0, str(ROOT / "tools/llm-omr/observation"))

from notehead_measure_v2 import measure_shape_first_v2, shape_candidates  # noqa: E402


EVIDENCE = ROOT / "docs/quality/evidence/R213"
BASE = EVIDENCE / "observation-first-adjacent-p10-r2-key-aware-replay/prediction.json"
TRUTH = EVIDENCE / "truth-dispute-p10/print-literal-p10.json"
D039 = EVIDENCE / "p04b-d039-cross-kind-association/recheck.json"


def read_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def record_and_image(row: dict) -> tuple[cv2.typing.MatLike, list[dict]]:
    system = int(row["system"])
    left, top, right, bottom = map(int, row["source_rect_in_system"])
    image = cv2.imread(
        str(EVIDENCE / "runs/p10/preprocess" / f"p10-system-{system:02d}.png"),
        cv2.IMREAD_GRAYSCALE,
    )[top:bottom, left:right]
    height, width = image.shape
    observations = []
    for view in row["views"]:
        start, end = map(float, view["view"])
        for note in view["reported"]:
            copied = dict(note)
            copied["x"] = (
                start + float(copied.pop("x", 0.0)) * (end - start)
            ) / width
            copied["_view"] = view["part"]
            observations.append(copied)
    return image, observations


def replay(rows: list[dict]) -> list[dict]:
    out = []
    for row in rows:
        image, observations = record_and_image(row)
        final, _ = measure_shape_first_v2(
            image,
            observations,
            top=float(row["staff_top_in_crop"]),
            bottom=float(row["staff_bottom_in_crop"]),
            key_fifths=int(row["key_fifths"]),
            safe_min_staff_position=-12,
            safe_max_staff_position=20,
            normal_filled_peak_min=17.0,
            dummy_cost=4.0,
            refine_normal_centroid=True,
        )
        auto = [n for n in final if n.get("pitch") and not n.get("uncertain")]
        out.append(
            {
                "page": "p10",
                "measure": int(row["measure"]),
                "predicted": [n["pitch"] for n in auto],
                "notes": final,
            }
        )
    return out


def score(rows: list[dict]) -> dict:
    truth = read_json(TRUTH)["physical_by_measure"]
    total: Counter = Counter()
    for row in rows:
        predicted = Counter(row["predicted"])
        target = Counter(truth[str(row["measure"])])
        exact = sum((predicted & target).values())
        total.update(
            {
                "truth": sum(target.values()),
                "predicted": sum(predicted.values()),
                "exact_matches": exact,
                "wrong_or_extra": sum(predicted.values()) - exact,
                "unmatched_truth": sum(target.values()) - exact,
            }
        )
    return dict(total)


def deltas(old: list[dict], new: list[dict]) -> list[dict]:
    result = []
    for a, b in zip(old, new, strict=True):
        if a["predicted"] == b["predicted"]:
            continue
        old_counts, new_counts = Counter(a["predicted"]), Counter(b["predicted"])
        result.append(
            {
                "measure": a["measure"],
                "before_auto": len(a["predicted"]),
                "after_auto": len(b["predicted"]),
                "removed_pitch_counts": dict(old_counts - new_counts),
                "added_pitch_counts": dict(new_counts - old_counts),
            }
        )
    return result


def main() -> None:
    frozen = read_json(BASE)
    rows = frozen["records"]
    old = [
        {"page": "p10", "measure": int(r["measure"]), "predicted": list(r["predicted"])}
        for r in rows
    ]
    new = replay(rows)

    new_candidates = []
    tiny_after = []
    for row in rows:
        image, _ = record_and_image(row)
        candidates = shape_candidates(image, normal_filled_peak_min=17.0)
        for c in candidates:
            if c.get("shape_source") == "stem_joined_diamond_core":
                new_candidates.append(
                    {
                        "measure": int(row["measure"]),
                        "candidate_id": c["id"],
                        "cx": round(c["cx"], 1),
                        "cy": round(c["cy"], 1),
                        "peak_distance": c["peak_distance"],
                        "core_w": c["core_w"],
                        "core_h": c["core_h"],
                        "core_area": c["core_area"],
                    }
                )
            if c.get("shape_source") == "tiny_distance_peak":
                tiny_after.append(
                    {
                        "measure": int(row["measure"]),
                        "candidate_id": c["id"],
                        "cx": round(c["cx"], 1),
                        "cy": round(c["cy"], 1),
                        "head_pitch": None,
                    }
                )
    assert len(new_candidates) == 7
    # All seven audited local peaks now exist as ordinary detector candidates.
    audited = read_json(
        EVIDENCE
        / "observation-first-adjacent-p10-r3-residual-recovery/targets.json"
    )["targets"]
    mappings = []
    for target in audited:
        if not str(target.get("candidate_id", "")).startswith("X"):
            continue
        lm = target["local_measurement"]
        x, y = lm["local_peak"]
        measure = int(target["name"].split("-m")[1].split("-")[0])
        match = [
            c
            for c in new_candidates
            if c["measure"] == measure and abs(c["cx"] - x) <= 1 and abs(c["cy"] - y) <= 1
        ]
        assert len(match) == 1, (target["name"], x, y, match)
        mappings.append(
            {
                "audited_name": target["name"],
                "audit_peak": [x, y],
                "new_candidate_id": match[0]["candidate_id"],
                "new_measure": match[0]["measure"],
                "new_peak": [match[0]["cx"], match[0]["cy"]],
                "core_wh_area": [
                    match[0]["core_w"], match[0]["core_h"], match[0]["core_area"]
                ],
                "peak_distance": match[0]["peak_distance"],
            }
        )
    assert len(mappings) == 7
    # The only remaining tiny candidate on p10 is F35 (m139 x144,y172), a
    # legitimate tiny note; all rim duplicates including F176 are gone.
    assert [(c["measure"], c["cx"], c["cy"]) for c in tiny_after] == [
        (139, 144.0, 172.0)
    ]
    assert all(c["candidate_id"] != "F176" for c in new_candidates)
    # F176 no longer appears in the new p10 m137 notes.
    m137 = next(r for r in new if r["measure"] == 137)
    assert not any(n.get("candidate_id") == "F176" for n in m137["notes"])
    # Four of the seven newly detected diamonds receive an existing raw report
    # in the fixed replay; three have no report and remain unclaimed.
    special_auto = []
    for r in new:
        for n in r["notes"]:
            if (
                n.get("pitch")
                and not n.get("uncertain")
                and (n.get("measurement") or {}).get("shape_source")
                == "stem_joined_diamond_core"
            ):
                special_auto.append(
                    {
                        "measure": r["measure"],
                        "candidate_id": n["candidate_id"],
                        "pitch": n["pitch"],
                        "matched_cost": n["matched_cost"],
                        "kind_reported": n.get("kind_reported"),
                    }
                )
    assert len(special_auto) == 4
    assert {(x["measure"], x["candidate_id"], x["pitch"]) for x in special_auto} == {
        (143, "F23", "G5"),
        (143, "F19", "B5"),
        (146, "F5", "B6"),
        (146, "F4", "Bb5"),
    }
    special_ids = {(r["measure"], r["candidate_id"]) for r in special_auto}
    unclaimed = [
        {"measure": c["measure"], "candidate_id": c["candidate_id"],
         "peak": [c["cx"], c["cy"]]}
        for c in new_candidates
        if (c["measure"], c["candidate_id"]) not in special_ids
    ]
    assert len(unclaimed) == 3

    after = score(new)
    d039_after = read_json(D039)["p10"]["after"]
    before = score(old)
    result = {
        "defect": "D-041",
        "date": "2026-12-22",
        "authorization": "P-04 A third repair: stem-joined diamond detection + hollow-rim tiny duplicate",
        "new_model_calls": 0,
        "predictions_truth_thresholds_modified": False,
        "before_frozen_r2": before,
        "after_d039_only": d039_after,
        "after_d039_plus_d041": after,
        "changed_measures_vs_frozen_r2": deltas(old, new),
        "stem_joined_candidate_mappings": mappings,
        "stem_joined_automatic": special_auto,
        "stem_joined_unclaimed": unclaimed,
        "tiny_candidates_after_rim_guard": tiny_after,
        "f176_removed_from_candidates_and_notes": True,
        "limitation": (
            "Diagnostic replay of frozen p10 r2 views on the same preprocessed "
            "images with current shape v2 (includes D-039 and D-041 fixes). "
            "No new model call; frozen r2/scorecards/history remain unchanged."
        ),
    }
    (HERE / "recheck.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
    )
    print(
        json.dumps(
            {
                "before": before,
                "d039": d039_after,
                "after_all": after,
                "deltas": deltas(old, new),
                "special_auto": special_auto,
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
