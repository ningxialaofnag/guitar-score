#!/usr/bin/env python3
"""R213 p01 round 4b: tighter local zoom for targets left unexplained by 4a.

Round 4a showed the full-height, 180 px strips only resolved two of the
unexplained v2 shape candidates.  The remaining candidates are re-observed
one at a time in a small untouched rectangle centred on the shape, with both
horizontal and vertical context; no target marker, kind, pitch or truth is
supplied to the model.  Only new reports that land on a still-unresolved
candidate are admitted.  Frozen inputs and round-4a outputs are left intact.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import measure_shape_first_v2, shape_candidates
from run_p01 import (
    KEY_FIFTHS,
    MAX_TOKENS,
    P01_LAYOUT,
    THINKING,
    load_provider,
    parse_model_json,
    sha256_file,
    truth_by_measure,
)
from run_p01_round2 import cached_response, physical_truth_by_measure, score
from run_p01_round3 import summarize
from run_p01_round4_gapcheck import (
    GAP_LOCAL_RADIUS,
    plan_gap_views,
    reconstruct_observations,
)

ZOOM_RX = 75
ZOOM_RY = 45
# An isolated tight rectangle can make a clef/letter loop look like an empty
# notehead. Only a strong compact filled core (not the low-confidence tiny
# channel) is admitted from this minimal-context stage. Hollow reports from
# this stage stay in evidence as red/not admitted; round-4a gave the
# context-bearing strip for hollow shapes.
ZOOM_ADMIT_SHAPES = frozenset({"normal_distance_peak", "diamond_core"})


def prompt_tight_view(
    measure: int,
    part: int,
    total: int,
    x0: int,
    x1: int,
    y0: int,
    y1: int,
    width: int,
    height: int,
) -> str:
    return f"""这是五线谱 p01 第 {measure} 小节的一张纵向局部高清图（从整小节原图横向像素 {x0}..{x1}、纵向像素 {y0}..{y1} 截取，本图宽 {width}、高 {height}；本小节共有 {total} 张这种局部图，本张第 {part} 张，图之间有重叠）。请独立观察本图，不参考其他图的结论。只数本图中符头中心完整可见的印刷有音高符头：普通实心、普通空心、菱形泛音空心都算。图左右或上下边缘只露出一部分、中心不完整的符头不要报；其余位置的所有符头都要报，包括上方叠置和下方低音声部，不能只数最高音。

不要把符干、符梁、附点、连线、谱号、拍号、调号、临时变音记号本身、指法数字、圈起来的手指编号/弦号、把位文字或章节编号当作符头，也不要把谱号、数字或文字围出的白洞当成空心符头。严格按符头中心 x 从左到右，同列叠置从上到下，每个印刷符头恰一条记录，不重不漏。x,y 是相对本张裁图的 0..1 归一化位置，只需接近，程序会在整小节原图量准。kind: filled 或 hollow（菱形也写 hollow）；accidental 只写紧贴该符头实际印出的临时记号：none/sharp/flat/natural（本页调号一个升号 F♯；不要把调号、指法数字、圈号或文字当成临时记号）；确有遮挡或线位无法判定才把 uncertain 写 true，并在 doubt 用中文说明具体位置；能看清就 false。

不要用乐理、和弦或作品记忆补音，不要跳过被指法数字夹住或被符干穿过的符头。只输出 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--round3-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r3",
    )
    parser.add_argument(
        "--base-v2-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r3-v2",
    )
    parser.add_argument(
        "--r4a-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r4",
    )
    parser.add_argument(
        "--preprocess-dir",
        type=Path,
        default=root / "docs/quality/evidence/R213/runs/p01/preprocess",
    )
    parser.add_argument(
        "--truth",
        type=Path,
        default=root / "docs/quality/evidence/R213/truth/truth-r213-p01.musicxml",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r4b",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    (args.out / ".gitignore").write_text(".working/\n", encoding="utf-8")
    provider = load_provider(args.provider) if args.provider else None
    r4a_plan = json.loads((args.r4a_out / "gap-plan.json").read_text(encoding="utf-8"))
    r4a_obs = json.loads(
        (args.r4a_out / "gap-observations.json").read_text(encoding="utf-8")
    )
    r4a_admitted_by_measure: dict[int, set[str]] = {}
    for row in r4a_obs["admitted_predictions"]:
        r4a_admitted_by_measure.setdefault(int(row["measure"]), set()).add(
            row["candidate_id"]
        )
    measures = list(range(1, 23))
    geometry, _ = plan_gap_views(args.round3_out, args.preprocess_dir, measures)
    targets_by_measure: dict[int, set[str]] = {m: set() for m in measures}
    for view in r4a_plan["views"]:
        targets_by_measure[int(view["measure"])].update(view["target_candidate_ids"])
    for m in measures:
        # Candidate ids such as H3 are local to their measure; never subtract
        # an admitted id from another measure.
        targets_by_measure[m] -= r4a_admitted_by_measure.get(m, set())

    # Keep round-4a supplementary observations in their original order.
    r4a_supplemental: dict[int, list[dict[str, Any]]] = {m: [] for m in measures}
    measure_width = {m: int(geometry[m]["width"]) for m in measures}
    for view in r4a_obs["views"]:
        m = int(view["measure"])
        start, end = view["window"]
        for note in view["notes"]:
            copied = dict(note)
            local_x = float(copied.pop("x", 0.0))
            copied["x"] = (start + local_x * (end - start)) / measure_width[m]
            copied["_view"] = f"gap-{view['view_id']}"
            r4a_supplemental[m].append(copied)

    views: list[dict[str, Any]] = []
    for m in measures:
        data = geometry[m]
        candidates = {c["id"]: c for c in shape_candidates(data["image"])}
        selected = sorted(
            (candidates[cid] for cid in targets_by_measure[m]),
            key=lambda c: (c["cx"], c["cy"]),
        )
        for part, candidate in enumerate(selected, start=1):
            cx, cy = float(candidate["cx"]), float(candidate["cy"])
            start = max(0, round(cx - ZOOM_RX))
            end = min(data["width"], round(cx + ZOOM_RX))
            y0 = max(0, round(cy - ZOOM_RY))
            y1 = min(data["height"], round(cy + ZOOM_RY))
            views.append(
                {
                    "view_id": f"m{m:02d}-z{part:02d}",
                    "measure": m,
                    "part": part,
                    "total": len(selected),
                    "target_candidate_id": candidate["id"],
                    "candidate_bbox_xy": [
                        start,
                        y0,
                        end,
                        y1,
                    ],
                    "window_x": [start, end],
                    "window_y": [y0, y1],
                    "width": end - start,
                    "height": y1 - y0,
                }
            )
    plan_payload = {
        "run": "R213 observation-first p01 off round4b tight local zoom",
        "scope": "printed pitched noteheads only; coverage + written pitch",
        "measurement_version": "shape_first_v2_local_gapcheck_then_tight_zoom",
        "selection_input": "shape candidates still unresolved after frozen round4a reports",
        "truth_used_for_selection": False,
        "model": provider.get("model", "deepseek-flash") if provider else "deepseek-flash",
        "thinking": THINKING,
        "max_tokens": MAX_TOKENS,
        "zoom_rx_px": ZOOM_RX,
        "zoom_ry_px": ZOOM_RY,
        "tight_zoom_admission_shapes": sorted(ZOOM_ADMIT_SHAPES),
        "r4a_gap_plan_sha256": sha256_file(args.r4a_out / "gap-plan.json"),
        "r4a_gap_observations_sha256": sha256_file(
            args.r4a_out / "gap-observations.json"
        ),
        "views": views,
    }
    plan_path = args.out / "zoom-plan.json"
    if plan_path.exists() and not args.force:
        previous = json.loads(plan_path.read_text(encoding="utf-8"))
        if previous.get("views") != views:
            raise RuntimeError("existing zoom plan differs; inspect before replacing")
    plan_path.write_text(
        json.dumps(plan_payload, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(f"planned {len(views)} tight zoom views", flush=True)

    # Observation phase: model calls finish before truth is read.
    supplemental: dict[int, list[dict[str, Any]]] = {m: [] for m in measures}
    view_evidence: list[dict[str, Any]] = []
    new_calls = 0
    cache_hits = 0
    for view in views:
        m = int(view["measure"])
        data = geometry[m]
        start, end = view["window_x"]
        y0, y1 = view["window_y"]
        tile = data["image"][y0:y1, start:end]
        tile_path = args.out / ".working" / f"{view['view_id']}.png"
        tile_path.parent.mkdir(parents=True, exist_ok=True)
        cv2.imwrite(str(tile_path), tile)
        cache_path = args.out / "responses" / f"{view['view_id']}.json"
        prompt = prompt_tight_view(
            m,
            int(view["part"]),
            int(view["total"]),
            start,
            end,
            y0,
            y1,
            int(tile.shape[1]),
            int(tile.shape[0]),
        )
        existed = cache_path.exists() and not args.force
        response = cached_response(
            provider, cache_path, prompt, tile_path, force=args.force
        )
        if existed:
            cache_hits += 1
        else:
            new_calls += 1
            print(f"called {view['view_id']} ({new_calls})", flush=True)
        parsed = parse_model_json(response["text"])
        notes = list(parsed.get("notes", []))
        for note in notes:
            copied = dict(note)
            local_x = float(copied.pop("x", 0.0))
            local_y = float(copied.get("y", 0.0))
            copied["x"] = (start + local_x * (end - start)) / data["width"]
            copied["y"] = (y0 + local_y * (y1 - y0)) / data["height"]
            copied["_view"] = f"zoom-{view['view_id']}"
            supplemental[m].append(copied)
        view_evidence.append(
            {
                **{k: v for k, v in view.items() if k != "candidate_bbox_xy"},
                "prompt_sha256": hashlib.sha256(prompt.encode("utf-8")).hexdigest(),
                "image_sha256": sha256_file(tile_path),
                "response_file": str(cache_path.relative_to(root)),
                "response_sha256": sha256_file(cache_path),
                "notes": notes,
                "usage": response.get("usage", {}),
                "latency_s": response.get("latency_s"),
            }
        )

    # Evaluation after all supplementary responses are frozen.
    truth_xml = truth_by_measure(args.truth)
    truth_physical = physical_truth_by_measure(args.truth)
    baseline = json.loads((args.r4a_out / "prediction.json").read_text(encoding="utf-8"))
    base_rows = {int(row["measure"]): row for row in baseline["records"]}
    base_summary = json.loads((args.r4a_out / "summary.json").read_text(encoding="utf-8"))
    v2_summary = json.loads((args.base_v2_out / "summary.json").read_text(encoding="utf-8"))
    rows_out: list[dict[str, Any]] = []
    totals_xml: Counter[str] = Counter()
    totals_phys: Counter[str] = Counter()
    totals_base_xml: Counter[str] = Counter()
    totals_base_phys: Counter[str] = Counter()
    admitted_evidence: list[dict[str, Any]] = []
    per_measure: list[dict[str, Any]] = []
    for m in range(1, 26):
        base_row = base_rows[m]
        if m > 22:
            rows_out.append(copy.deepcopy(base_row))
            totals_base_xml.update(base_row["score_xml"])
            totals_base_phys.update(base_row["score_physical"])
            totals_xml.update(base_row["score_xml"])
            totals_phys.update(base_row["score_physical"])
            continue
        data = geometry[m]
        combined = (
            data["observations"] + r4a_supplemental[m] + supplemental[m]
        )
        final_comb, _ = measure_shape_first_v2(
            data["image"],
            combined,
            top=float(data["staff_top"]),
            bottom=float(data["staff_bottom"]),
            key_fifths=KEY_FIFTHS,
        )
        base_auto = [
            n for n in base_row["notes"] if n.get("pitch") and not n.get("uncertain")
        ]
        comb_by_id = {
            n["candidate_id"]: n for n in final_comb if n.get("candidate_id")
        }
        for old in base_auto:
            cur = comb_by_id.get(old["candidate_id"])
            if cur is None or cur.get("pitch") != old["pitch"]:
                raise AssertionError(f"m{m}: round4a baseline changed after tight zoom")
        eligible = targets_by_measure[m]
        raw_admitted = sorted(
            [n for n in final_comb if n.get("candidate_id") in eligible],
            key=lambda n: (float(n["cx"]), float(n["cy"])),
        )
        admitted_all = [
            n
            for n in raw_admitted
            if n.get("measurement", {}).get("shape_source") in ZOOM_ADMIT_SHAPES
        ]
        withheld_by_shape_rule = [
            {
                "candidate_id": n["candidate_id"],
                "pitch": n.get("pitch"),
                "cx": n.get("cx"),
                "cy": n.get("cy"),
                "shape_source": n.get("measurement", {}).get("shape_source"),
                "reason": "minimal-context hollow or tiny core not auto-admitted",
            }
            for n in raw_admitted
            if n not in admitted_all
        ]
        admitted_auto = [
            n for n in admitted_all if n.get("pitch") and not n.get("uncertain")
        ]
        base_auto_ids = {n["candidate_id"] for n in base_auto}
        extra_non_target = [
            n
            for n in final_comb
            if n.get("pitch")
            and not n.get("uncertain")
            and n.get("candidate_id") not in base_auto_ids
            and n.get("candidate_id") not in eligible
        ]
        merged_notes = sorted(
            copy.deepcopy(base_row["notes"]) + admitted_all,
            key=lambda n: (
                float(n["cx"]) if n.get("cx") is not None else -1.0,
                float(n["cy"]) if n.get("cy") is not None else -1.0,
            ),
        )
        merged_pred = [
            n["pitch"] for n in merged_notes if n.get("pitch") and not n.get("uncertain")
        ]
        if Counter(merged_pred) - Counter(n["pitch"] for n in admitted_auto) != Counter(
            base_row["predicted"]
        ):
            raise AssertionError(f"m{m}: tight zoom changed round4a baseline")
        sc_xml = score(merged_pred, truth_xml[m])
        sc_phys = score(merged_pred, truth_physical[m])
        totals_base_xml.update(base_row["score_xml"])
        totals_base_phys.update(base_row["score_physical"])
        totals_xml.update(sc_xml)
        totals_phys.update(sc_phys)
        new_row = copy.deepcopy(base_row)
        new_row["v2_mode"] = "shape_first_v2_round4b_tight_gapcheck"
        new_row["notes"] = merged_notes
        new_row["predicted"] = merged_pred
        new_row["score_xml"] = sc_xml
        new_row["score_physical"] = sc_phys
        new_row["gapcheck_tight_zoom"] = {
            "remaining_candidate_ids": sorted(eligible),
            "supplemental_report_count": len(supplemental[m]),
            "admitted": [
                {
                    "candidate_id": n["candidate_id"],
                    "pitch": n.get("pitch"),
                    "cx": n.get("cx"),
                    "cy": n.get("cy"),
                    "automatic": bool(n.get("pitch") and not n.get("uncertain")),
                    "uncertain": bool(n.get("uncertain")),
                    "shape_source": n.get("measurement", {}).get("shape_source"),
                    "view": n.get("view"),
                    "matched_cost": n.get("matched_cost"),
                }
                for n in admitted_all
            ],
            "accepted_automatic": len(admitted_auto),
            "withheld_by_shape_rule": withheld_by_shape_rule,
            "non_target_new_candidates_not_admitted": [
                {
                    "candidate_id": n.get("candidate_id"),
                    "pitch": n.get("pitch"),
                    "cx": n.get("cx"),
                    "cy": n.get("cy"),
                }
                for n in extra_non_target
            ],
        }
        rows_out.append(new_row)
        for note in admitted_all:
            admitted_evidence.append(
                {
                    "prediction_id": f"m{m:02d}-{note['candidate_id']}",
                    "measure": m,
                    "candidate_id": note["candidate_id"],
                    "cx": note["cx"],
                    "cy": note["cy"],
                    "pitch": note.get("pitch"),
                    "kind": note.get("kind"),
                    "automatic": bool(note.get("pitch") and not note.get("uncertain")),
                    "shape_source": note.get("measurement", {}).get("shape_source"),
                    "view": note.get("view"),
                }
            )
        per_measure.append(
            {
                "measure": m,
                "base_correct": base_row["score_physical"]["exact_matches"],
                "merged_correct": sc_phys["exact_matches"],
                "delta_correct": sc_phys["exact_matches"]
                - base_row["score_physical"]["exact_matches"],
                "base_predicted": base_row["predicted"],
                "merged_predicted": merged_pred,
                "supplemental_reports": len(supplemental[m]),
                "admitted_candidate_ids": [
                    n["candidate_id"] for n in admitted_all
                ],
                "accepted_automatic": len(admitted_auto),
            }
        )
    summary = {
        "run": "R213 observation-first p01 off round4b tight local zoom",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "shape_first_v2_local_gapcheck_then_tight_zoom",
        "model": provider.get("model", "deepseek-flash")
        if provider
        else "deepseek-flash",
        "thinking": THINKING,
        "replay_measure_range": [1, 22],
        "dense_carry_forward_measures": [23, 24, 25],
        "model_observation_calls": len(views),
        "planned_tight_zoom_views": len(views),
        "zoom_rx_px": ZOOM_RX,
        "zoom_ry_px": ZOOM_RY,
        "tight_zoom_admission_shapes": sorted(ZOOM_ADMIT_SHAPES),
        "round3_prediction_sha256": sha256_file(args.round3_out / "prediction.json"),
        "base_v2_prediction_sha256": sha256_file(args.base_v2_out / "prediction.json"),
        "r4a_prediction_sha256": sha256_file(args.r4a_out / "prediction.json"),
        "zoom_plan_sha256": sha256_file(plan_path),
        "truth_source_sha256": sha256_file(args.truth),
        "v2_physical_summary": v2_summary["physical_unique_truth_summary"],
        "r4a_physical_summary": base_summary["physical_unique_truth_summary"],
        "baseline_physical_summary": base_summary["physical_unique_truth_summary"],
        "physical_unique_truth_summary": summarize(totals_phys),
        "v2_xml_summary": v2_summary["xml_truth_summary"],
        "r4a_xml_summary": base_summary["xml_truth_summary"],
        "baseline_xml_summary": base_summary["xml_truth_summary"],
        "xml_truth_summary": summarize(totals_xml),
        "admitted_automatic_this_stage": len(admitted_evidence),
        "per_measure": per_measure,
    }
    for key in ("physical", "xml"):
        before = base_summary[f"{key}_unique_truth_summary"] if key == "physical" else base_summary["xml_truth_summary"]
        after = summary["physical_unique_truth_summary" if key == "physical" else "xml_truth_summary"]
        v2before = v2_summary[f"{key}_unique_truth_summary"] if key == "physical" else v2_summary["xml_truth_summary"]
        keys = ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        summary[f"delta_{key}_vs_r4a"] = {k: after[k] - before[k] for k in keys}
        summary[f"delta_{key}_vs_v2"] = {k: after[k] - v2before[k] for k in keys}
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps(
            {"summary": summary, "records": rows_out},
            ensure_ascii=False,
            indent=1,
        ),
        encoding="utf-8",
    )
    (args.out / "zoom-observations.json").write_text(
        json.dumps(
            {"views": view_evidence, "admitted_predictions": admitted_evidence},
            ensure_ascii=False,
            indent=1,
        ),
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "physical": summary["physical_unique_truth_summary"],
                "xml": summary["xml_truth_summary"],
                "admitted": len(admitted_evidence),
                "new_this_run": new_calls,
                "cached_this_run": cache_hits,
            },
            ensure_ascii=False,
            indent=1,
        ),
        flush=True,
    )


if __name__ == "__main__":
    main()
