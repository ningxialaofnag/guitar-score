#!/usr/bin/env python3
"""Zero-call D-039 recheck: legacy frozen baselines vs fixed association."""

from __future__ import annotations

import json
import sys
from collections import Counter
from pathlib import Path

import cv2


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
sys.path.insert(0, str(ROOT / "tools/llm-omr/observation"))

import notehead_measure_v2 as notehead_v2  # noqa: E402
from notehead_measure_v2 import measure_shape_first_v2  # noqa: E402


EVIDENCE = ROOT / "docs/quality/evidence/R213"
FILES = {
    "p08p09_r2": "observation-first-adjacent-p08p09-r2-key-aware-replay/prediction.json",
    "p10_r2": "observation-first-adjacent-p10-r2-key-aware-replay/prediction.json",
}


def read_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def _pre_d041_shape_candidates(
    image,
    *,
    pair_min_area: float = notehead_v2.HOLLOW_PAIR_MIN_AREA,
    normal_filled_peak_min: float = notehead_v2.NORMAL_FILLED_PEAK_MIN,
):
    """The frozen pre-D041 inventory, reconstructed for this isolated check.

    D-041 later added stem_joined_diamond_core and removed hollow-rim tiny
    candidates.  This script measures only the D-039 association change, so
    it replays the shape inventory that existed when D-039's baselines were
    frozen: the two D-041-only transformations are undone on the candidate
    list without touching any frozen file.
    """
    filled = notehead_v2.filled_core_candidates_v2(
        image, normal_peak_min=normal_filled_peak_min
    )
    filled = [
        c for c in filled if c.get("shape_source") != "stem_joined_diamond_core"
    ]
    hollow = notehead_v2.hollow_hole_candidates_v2(
        image, pair_min_area=pair_min_area
    )
    for index, candidate in enumerate(hollow):
        candidate["id"] = f"H{index}"
        candidate["kind"] = "hollow"
    return filled + hollow


def replay(path: Path) -> list[dict]:
    """Recompute the v2 measurement from frozen views with the fixed rule."""
    data = read_json(path)
    results = []
    for original in data["records"]:
        row = original
        page = row["page"]
        system = int(row["system"])
        left, crop_top, right, crop_bottom = map(int, row["source_rect_in_system"])
        image = cv2.imread(
            str(EVIDENCE / "runs" / page / "preprocess" / f"{page}-system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )[crop_top:crop_bottom, left:right]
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
        final, _ = measure_shape_first_v2(
            image,
            observations,
            top=float(row["staff_top_in_crop"]),
            bottom=float(row["staff_bottom_in_crop"]),
            key_fifths=int(row.get("key_fifths", 1)),
            safe_min_staff_position=-12,
            safe_max_staff_position=20,
            normal_filled_peak_min=17.0,
            dummy_cost=4.0,
            refine_normal_centroid=True,
        )
        auto = [n for n in final if n.get("pitch") and not n.get("uncertain")]
        results.append(
            {
                "page": page,
                "measure": int(row["measure"]),
                "predicted": [n["pitch"] for n in auto],
                "notes": final,
            }
        )
    return results


def add_score(counter: Counter, predicted: list[str], truth: list[str]) -> None:
    p, t = Counter(predicted), Counter(truth)
    exact = sum((p & t).values())
    counter.update(
        {
            "truth": len(truth),
            "predicted": len(predicted),
            "exact_matches": exact,
            "wrong_or_extra": len(predicted) - exact,
            "unmatched_truth": len(truth) - exact,
        }
    )


def score_p08p09(records: list[dict]) -> dict:
    truth = read_json(EVIDENCE / "truth-dispute-p08p09/print-literal-p08p09.json")[
        "physical_by_measure"
    ]
    remap = read_json(
        EVIDENCE / "truth-dispute-p08p09/prediction-physical-measures.json"
    )["records"]
    by = {(r["page"], int(r["measure"])): r["predicted"] for r in records}
    total: Counter = Counter()
    for row in remap:
        predicted = []
        for old in row["source_measures_r2"]:
            predicted.extend(by[(row["page"], int(old))])
        add_score(total, predicted, truth[str(row["measure"])])
    return dict(total)


def score_p10(records: list[dict]) -> dict:
    truth = read_json(EVIDENCE / "truth-dispute-p10/print-literal-p10.json")[
        "physical_by_measure"
    ]
    total: Counter = Counter()
    for row in records:
        add_score(total, row["predicted"], truth[str(row["measure"])])
    return dict(total)


def changed(old: list[dict], new: list[dict]) -> list[dict]:
    out = []
    for a, b in zip(old, new, strict=True):
        if a["predicted"] == b["predicted"]:
            continue
        ac, bc = Counter(a["predicted"]), Counter(b["predicted"])
        out.append(
            {
                "page": a["page"],
                "r2_measure": a["measure"],
                "before_auto": len(a["predicted"]),
                "after_auto": len(b["predicted"]),
                "removed_pitch_counts": dict(ac - bc),
                "added_pitch_counts": dict(bc - ac),
            }
        )
    return out


def auto_cross_kind(records: list[dict]) -> list[dict]:
    found = []
    for r in records:
        for n in r["notes"]:
            if (
                n.get("pitch")
                and not n.get("uncertain")
                and (n.get("kind_reported") or "").lower() == "filled"
                and n.get("kind") == "hollow"
            ):
                m = n.get("measurement") or {}
                found.append(
                    {
                        "page": r["page"],
                        "measure": r["measure"],
                        "candidate_id": n.get("candidate_id"),
                        "pitch": n.get("pitch"),
                        "w": m.get("measured_w"),
                        "h": m.get("measured_h"),
                    }
                )
    return found


def main() -> None:
    original_shape_candidates = notehead_v2.shape_candidates
    notehead_v2.shape_candidates = _pre_d041_shape_candidates
    try:
        main_with_pre_d041_inventory()
    finally:
        notehead_v2.shape_candidates = original_shape_candidates


def main_with_pre_d041_inventory() -> None:
    old08 = read_json(EVIDENCE / FILES["p08p09_r2"])["records"]
    new08 = replay(EVIDENCE / FILES["p08p09_r2"])
    old10 = read_json(EVIDENCE / FILES["p10_r2"])["records"]
    new10 = replay(EVIDENCE / FILES["p10_r2"])

    before08, after08 = score_p08p09(old08), score_p08p09(new08)
    before10, after10 = score_p10(old10), score_p10(new10)

    # D-039's five false automatic matches must be gone; their raw filled
    # reports are either pending or redirected to a compatible filled shape.
    cases = []
    for page, measure, cid, old_pitch, size in [
        ("p08", 123, "H1", "E5", [26, 32]),
        ("p09", 135, "H3", "C5", [21, 35]),
        ("p10", 138, "H1", "A4", [30, 34]),
        ("p10", 138, "H2", "A4", [30, 33]),
        ("p10", 144, "H1", "E5", [21, 32]),
    ]:
        new = new08 if page != "p10" else new10
        old = old08 if page != "p10" else old10
        row = next(r for r in new if r["page"] == page and r["measure"] == measure)
        old_row = next(r for r in old if r["page"] == page and r["measure"] == measure)
        assert cid in [n.get("candidate_id") for n in old_row["notes"]]
        assert cid not in [n.get("candidate_id") for n in row["notes"]]
        assert not any(
            n.get("pitch") and not n.get("uncertain") and n.get("kind") == "hollow"
            and n.get("kind_reported") == "filled" and (n["measurement"]["measured_w"] or 0) <= (n["measurement"]["measured_h"] or 0)
            for n in row["notes"]
        )
        cases.append(
            {
                "page": page,
                "r2_measure": measure,
                "candidate_id": cid,
                "old_false_pitch": old_pitch,
                "hollow_size_wh": size,
                "after_auto": False,
                "after_kind": "no_assignment_or_filled_candidate",
            }
        )

    # p10 m144 re-associates the raw report to compatible diamond F21 (G5),
    # which is a true printed pitch; check it explicitly.
    m144 = next(r for r in new10 if r["page"] == "p10" and r["measure"] == 144)
    f21 = next(n for n in m144["notes"] if n.get("candidate_id") == "F21")
    assert (f21["pitch"], f21["kind"], f21["uncertain"], f21["matched_cost"]) == (
        "G5", "filled", False, 2.5917
    )

    # Legitimate raw-filled -> horizontal-hollow matches from p01 r12 remain
    # permitted by the rule; they are explicitly listed in the rule test too.
    p01 = read_json(EVIDENCE / "observation-first-p01-off-r12/prediction.json")["records"]
    preserved = []
    for r in p01:
        for n in r.get("notes", []):
            if (
                n.get("pitch")
                and not n.get("uncertain")
                and (n.get("kind_reported") or "").lower() == "filled"
                and n.get("kind") == "hollow"
            ):
                m = n.get("measurement") or {}
                preserved.append(
                    {
                        "measure": r["measure"],
                        "candidate_id": n.get("candidate_id"),
                        "pitch": n.get("pitch"),
                        "w": m.get("measured_w"),
                        "h": m.get("measured_h"),
                    }
                )
    assert len(preserved) == 6
    assert all(int(p["w"]) > int(p["h"]) for p in preserved)

    result = {
        "defect": "D-039",
        "date": "2026-12-22",
        "authorization": "P-04 A second repair: cross-morphology association",
        "rule": (
            "a raw filled report cannot be assigned to a hollow candidate whose "
            "white interior is not a horizontal notehead oval (width <= height); "
            "same-kind hollow reports and wide cross-kind legitimate cases stay"
        ),
        "new_model_calls": 0,
        "predictions_truth_thresholds_modified": False,
        "p08p09": {
            "frozen_baseline": FILES["p08p09_r2"],
            "before": before08,
            "after": after08,
            "changed_measures": changed(old08, new08),
            "auto_cross_kind_after": len(auto_cross_kind(new08)),
        },
        "p10": {
            "frozen_baseline": FILES["p10_r2"],
            "before": before10,
            "after": after10,
            "changed_measures": changed(old10, new10),
            "auto_cross_kind_after": len(auto_cross_kind(new10)),
        },
        "avoided_false_cases": cases,
        "p10_m144_recovered_compatible_filled_F21": {
            "pitch": f21["pitch"],
            "kind": f21["kind"],
            "matched_cost": f21["matched_cost"],
            "uncertain": f21["uncertain"],
        },
        "preserved_p01_r12_cross_kind": {
            "count": len(preserved),
            "all_wide": True,
            "cases": preserved,
        },
        "limitation": (
            "Replays the frozen p08/p09 and p10 r2 raw views on the same "
            "preprocessed images; it is a diagnostic recheck, not a new model "
            "run and not a replacement for the frozen baseline/scorecards."
        ),
    }
    (HERE / "recheck.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
    )
    print(
        json.dumps(
            {
                "p08p09": {"before": before08, "after": after08},
                "p10": {"before": before10, "after": after10},
                "changed_08": changed(old08, new08),
                "changed_10": changed(old10, new10),
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
