#!/usr/bin/env python3
"""R213 p01 round 4: controlled local re-look at unexplained shape candidates.

The round-3 slices and the v2 pixel measurements are frozen inputs.  Before
looking at truth, the program compares the independent shape candidates with
the candidates already claimed by any round-3 report.  A compact candidate
that is not claimed and not part of an already claimed head becomes a local
gap-check target.  One narrow, untouched pixel strip around each group of
nearby targets is sent back to the same model for a fresh, ordinary notehead
observation.  Positions of the targets are never drawn on the image and the
prompt does not mention a target, its kind, its pitch or any truth value.

Only reports that land on one of those previously-unclaimed targets are
admitted as supplemental observations.  Original observations are kept first
and unchanged.  The script reports both the frozen baseline and the merged
result, and never edits the frozen truth, original responses, prompts of the
earlier rounds, or production recognition code.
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

from notehead_measure_v2 import (
    assign_observations_to_candidates,
    measure_shape_first_v2,
    shape_candidates,
)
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
from run_p01_round3 import slice_windows, summarize

GAP_LOCAL_RADIUS = 90
GAP_CLUSTER_X = 90
GAP_CLAIM_DX = 18
GAP_CLAIM_DY = 15


def prompt_gap_view(
    measure: int,
    part: int,
    total: int,
    view_start: int,
    view_end: int,
    width: int,
    height: int,
) -> str:
    """Fresh-context prompt for one narrow, unmarked local source strip."""
    return f"""这是五线谱 p01 第 {measure} 小节的一张纵向局部高清图（横向从整小节原图截取，本图宽 {width}、高 {height}；本小节共有 {total} 张这种局部图，本张第 {part} 张，图之间有重叠）。请独立观察本图，不参考其他图的结论。只数本图中符头中心完整可见的印刷有音高符头：普通实心、普通空心、菱形泛音空心都算。图左右边缘只露出一部分、中心不完整的符头不要报；其余位置的所有符头都要报，包括上方叠置和下方低音声部，不能只数最高音。

不要把符干、符梁、附点、连线、谱号、拍号、调号、临时变音记号本身、指法数字、圈起来的手指编号/弦号、把位文字或章节编号当作符头，也不要把谱号、数字或文字围出的白洞当成空心符头。

严格按符头中心 x 从左到右，同列叠置从上到下，每个印刷符头恰一条记录，不重不漏。x,y 是相对本张裁图的 0..1 归一化位置，只需接近，程序会在整小节原图量准。kind: filled 或 hollow（菱形也写 hollow）；accidental 只写紧贴该符头实际印出的临时记号：none/sharp/flat/natural（本页调号一个升号 F♯；不要把调号、指法数字、圈号或文字当成临时记号）；确有遮挡或线位无法判定才把 uncertain 写 true，并在 doubt 用中文说明具体位置；能看清就 false。

不要用乐理、和弦或作品记忆补音，不要跳过被指法数字夹住或被符干穿过的符头。只输出 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def reconstruct_observations(
    round3_out: Path, measure: int, width: int
) -> list[dict[str, Any]]:
    observations: list[dict[str, Any]] = []
    for part, (_, _, view_start, view_end) in enumerate(
        slice_windows(width), start=1
    ):
        response_path = round3_out / "responses" / f"m{measure:02d}-s{part:02d}.json"
        saved = json.loads(response_path.read_text(encoding="utf-8"))
        parsed = parse_model_json(saved["response"]["text"])
        for note in parsed.get("notes", []):
            copied = dict(note)
            local_x = float(copied.pop("x", 0.0))
            copied["x"] = (
                view_start + local_x * (view_end - view_start)
            ) / width
            copied["_view"] = part
            observations.append(copied)
    return observations


def plan_gap_views(
    round3_out: Path,
    preprocess_dir: Path,
    measures: list[int],
) -> tuple[dict[int, dict[str, Any]], list[dict[str, Any]]]:
    """Build local views without using truth or calling the model."""
    frozen = json.loads((round3_out / "prediction.json").read_text(encoding="utf-8"))
    rows = {int(row["measure"]): row for row in frozen["records"]}
    geometry: dict[int, dict[str, Any]] = {}
    views: list[dict[str, Any]] = []
    for measure in measures:
        old = rows[measure]
        system = int(old["system"])
        left, top, right, bottom = map(int, old["source_rect"])
        image = cv2.imread(
            str(preprocess_dir / f"system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )
        if image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        image = image[top:bottom, left:right]
        height, width = image.shape
        observations = reconstruct_observations(round3_out, measure, width)
        candidates = shape_candidates(image)
        assigned = assign_observations_to_candidates(
            observations, candidates, width, height
        )
        used_ids = {a["candidate_id"] for a in assigned if a["candidate_id"]}
        used = [a["candidate"] for a in assigned if a["candidate"] is not None]
        unresolved = [
            candidate
            for candidate in candidates
            if candidate["id"] not in used_ids
            and not any(
                abs(float(candidate["cx"]) - float(other["cx"])) <= GAP_CLAIM_DX
                and abs(float(candidate["cy"]) - float(other["cy"])) <= GAP_CLAIM_DY
                for other in used
            )
        ]
        unresolved.sort(key=lambda c: (c["cx"], c["cy"]))
        groups: list[list[dict[str, Any]]] = []
        for candidate in unresolved:
            if (
                groups
                and float(candidate["cx"]) - float(groups[-1][-1]["cx"])
                <= GAP_CLUSTER_X
            ):
                groups[-1].append(candidate)
            else:
                groups.append([candidate])
        geometry[measure] = {
            "image": image,
            "system": system,
            "source_rect": [left, top, right, bottom],
            "staff_top": float(P01_LAYOUT[system][0] - top),
            "staff_bottom": float(P01_LAYOUT[system][1] - top),
            "width": width,
            "height": height,
            "observations": observations,
            "candidates": candidates,
            "used_ids": used_ids,
            "unresolved": unresolved,
        }
        for part, group in enumerate(groups, start=1):
            min_cx = min(float(c["cx"]) for c in group)
            max_cx = max(float(c["cx"]) for c in group)
            start = max(0, round(min_cx - GAP_LOCAL_RADIUS))
            end = min(width, round(max_cx + GAP_LOCAL_RADIUS))
            if end <= start:
                raise AssertionError("empty gap-check window")
            view_id = f"m{measure:02d}-k{part:02d}"
            views.append(
                {
                    "view_id": view_id,
                    "measure": measure,
                    "part": part,
                    "total": len(groups),
                    "window": [start, end],
                    "width": end - start,
                    "height": height,
                    "target_candidate_ids": [c["id"] for c in group],
                    "targets": [
                        {
                            "id": c["id"],
                            "kind": c["kind"],
                            "shape_source": c["shape_source"],
                            "cx": round(float(c["cx"]), 2),
                            "cy": round(float(c["cy"]), 2),
                        }
                        for c in group
                    ],
                }
            )
    return geometry, views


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
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r4",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    (args.out / ".gitignore").write_text(".working/\n", encoding="utf-8")
    provider = load_provider(args.provider) if args.provider else None
    measures = list(range(1, 23))
    geometry, views = plan_gap_views(args.round3_out, args.preprocess_dir, measures)

    plan_payload = {
        "run": "R213 observation-first p01 off round4 gap-check",
        "scope": "printed pitched noteheads only; coverage + written pitch",
        "measurement_version": "shape_first_v2_plus_local_gapcheck",
        "selection_input": "round3 reports + independent v2 shapes only",
        "truth_used_for_selection": False,
        "model": provider.get("model", "deepseek-flash") if provider else "deepseek-flash",
        "thinking": THINKING,
        "max_tokens": MAX_TOKENS,
        "local_radius_px": GAP_LOCAL_RADIUS,
        "cluster_max_x_gap_px": GAP_CLUSTER_X,
        "already_claimed_head_exclusion_dx_dy_px": [GAP_CLAIM_DX, GAP_CLAIM_DY],
        "round3_prediction_sha256": sha256_file(args.round3_out / "prediction.json"),
        "base_v2_prediction_sha256": sha256_file(args.base_v2_out / "prediction.json"),
        "views": views,
    }
    plan_path = args.out / "gap-plan.json"
    if plan_path.exists() and not args.force:
        previous = json.loads(plan_path.read_text(encoding="utf-8"))
        if previous.get("views") != views:
            raise RuntimeError("existing gap plan differs; inspect before replacing")
    plan_path.write_text(
        json.dumps(plan_payload, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(f"planned {len(views)} local gap-check views", flush=True)

    # Observation phase: all new model work happens before truth is loaded.
    supplemental: dict[int, list[dict[str, Any]]] = {m: [] for m in measures}
    view_evidence: list[dict[str, Any]] = []
    new_calls = 0
    cache_hits = 0
    for view in views:
        measure = int(view["measure"])
        image = geometry[measure]["image"]
        start, end = view["window"]
        tile = image[:, start:end]
        tile_path = args.out / ".working" / f"{view['view_id']}.png"
        tile_path.parent.mkdir(parents=True, exist_ok=True)
        cv2.imwrite(str(tile_path), tile)
        cache_path = args.out / "responses" / f"{view['view_id']}.json"
        prompt = prompt_gap_view(
            measure,
            int(view["part"]),
            int(view["total"]),
            start,
            end,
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
        width = geometry[measure]["width"]
        for note in notes:
            copied = dict(note)
            local_x = float(copied.pop("x", 0.0))
            copied["x"] = (start + local_x * (end - start)) / width
            copied["_view"] = f"gap-{view['view_id']}"
            supplemental[measure].append(copied)
        view_evidence.append(
            {
                **{k: v for k, v in view.items() if k != "targets"},
                "prompt_sha256": hashlib.sha256(prompt.encode("utf-8")).hexdigest(),
                "image_sha256": sha256_file(tile_path),
                "response_file": str(cache_path.relative_to(root)),
                "response_sha256": sha256_file(cache_path),
                "notes": notes,
                "usage": response.get("usage", {}),
                "latency_s": response.get("latency_s"),
            }
        )

    # Evaluation phase: truth is read only after all responses are frozen.
    truth_xml = truth_by_measure(args.truth)
    truth_physical = physical_truth_by_measure(args.truth)
    baseline = json.loads(
        (args.base_v2_out / "prediction.json").read_text(encoding="utf-8")
    )
    base_rows = {int(row["measure"]): row for row in baseline["records"]}
    merged_rows: list[dict[str, Any]] = []
    totals_base_xml: Counter[str] = Counter()
    totals_base_phys: Counter[str] = Counter()
    totals_after_xml: Counter[str] = Counter()
    totals_after_phys: Counter[str] = Counter()
    accepted_evidence: list[dict[str, Any]] = []
    per_measure: list[dict[str, Any]] = []
    eligible_all = {
        int(view["measure"]): set(view["target_candidate_ids"]) for view in views
    }
    for measure in range(1, 26):
        base_row = base_rows[measure]
        if measure > 22:
            row = copy.deepcopy(base_row)
            row["gapcheck"] = {"mode": "dense_measures_not_in_scope"}
            merged_rows.append(row)
            totals_base_xml.update(row["score_xml"])
            totals_base_phys.update(row["score_physical"])
            totals_after_xml.update(row["score_xml"])
            totals_after_phys.update(row["score_physical"])
            per_measure.append(
                {
                    "measure": measure,
                    "in_scope": False,
                    "base_correct": row["score_physical"]["exact_matches"],
                    "merged_correct": row["score_physical"]["exact_matches"],
                }
            )
            continue

        data = geometry[measure]
        original_obs = data["observations"]
        new_obs = supplemental[measure]
        combined = original_obs + new_obs
        final_comb, _ = measure_shape_first_v2(
            data["image"],
            combined,
            top=float(data["staff_top"]),
            bottom=float(data["staff_bottom"]),
            key_fifths=KEY_FIFTHS,
        )
        # Original views were supplied first, so the ordinary automatic
        # baseline must survive the combined measurement byte-for-pitch.
        base_auto = [
            n
            for n in base_row["notes"]
            if n.get("pitch") and not n.get("uncertain")
        ]
        comb_by_candidate = {
            n["candidate_id"]: n for n in final_comb if n.get("candidate_id")
        }
        for old in base_auto:
            current = comb_by_candidate.get(old["candidate_id"])
            if current is None or current.get("pitch") != old["pitch"]:
                raise AssertionError(
                    f"m{measure} baseline changed after adding local views"
                )
        eligible = eligible_all.get(measure, set())
        admitted_all = sorted(
            [n for n in final_comb if n.get("candidate_id") in eligible],
            key=lambda n: (float(n["cx"]), float(n["cy"])),
        )
        admitted_auto = [
            n for n in admitted_all if n.get("pitch") and not n.get("uncertain")
        ]
        non_target_new_auto = [
            n
            for n in final_comb
            if n.get("pitch")
            and not n.get("uncertain")
            and n.get("candidate_id") not in {old["candidate_id"] for old in base_auto}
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
            n["pitch"]
            for n in merged_notes
            if n.get("pitch") and not n.get("uncertain")
        ]
        if Counter(base_row["predicted"]) != Counter(
            [
                n["pitch"]
                for n in base_row["notes"]
                if n.get("pitch") and not n.get("uncertain")
            ]
        ):
            raise AssertionError(f"m{measure} baseline notes and prediction disagree")
        if Counter(merged_pred) - Counter(admitted_auto_pitch(admitted_auto)) != Counter(
            base_row["predicted"]
        ):
            raise AssertionError(f"m{measure} supplemental merge changed baseline")
        sc_xml = score(merged_pred, truth_xml[measure])
        sc_physical = score(merged_pred, truth_physical[measure])
        totals_base_xml.update(base_row["score_xml"])
        totals_base_phys.update(base_row["score_physical"])
        totals_after_xml.update(sc_xml)
        totals_after_phys.update(sc_physical)
        row = copy.deepcopy(base_row)
        row["v2_mode"] = "shape_first_v2_plus_local_gapcheck"
        row["notes"] = merged_notes
        row["predicted"] = merged_pred
        row["score_xml"] = sc_xml
        row["score_physical"] = sc_physical
        row["gapcheck"] = {
            "eligible_candidate_ids": sorted(eligible),
            "supplemental_report_count": len(new_obs),
            "admitted": [
                {
                    "candidate_id": n.get("candidate_id"),
                    "pitch": n.get("pitch"),
                    "cx": n.get("cx"),
                    "cy": n.get("cy"),
                    "kind": n.get("kind"),
                    "automatic": bool(n.get("pitch") and not n.get("uncertain")),
                    "uncertain": bool(n.get("uncertain")),
                    "view": n.get("view"),
                    "matched_cost": n.get("matched_cost"),
                }
                for n in admitted_all
            ],
            "accepted_automatic": len(admitted_auto),
            "non_target_new_candidates_not_admitted": [
                {
                    "candidate_id": n.get("candidate_id"),
                    "pitch": n.get("pitch"),
                    "cx": n.get("cx"),
                    "cy": n.get("cy"),
                }
                for n in non_target_new_auto
            ],
        }
        merged_rows.append(row)
        for index, note in enumerate(admitted_all, start=1):
            entry = {
                "prediction_id": f"m{measure:02d}-{note['candidate_id']}",
                "measure": measure,
                "supplemental_index": index,
                "candidate_id": note["candidate_id"],
                "cx": note.get("cx"),
                "cy": note.get("cy"),
                "pitch": note.get("pitch"),
                "automatic": bool(note.get("pitch") and not note.get("uncertain")),
                "shape_source": note.get("measurement", {}).get("shape_source"),
                "view": note.get("view"),
            }
            accepted_evidence.append(entry)
        per_measure.append(
            {
                "measure": measure,
                "in_scope": True,
                "base_correct": base_row["score_physical"]["exact_matches"],
                "merged_correct": sc_physical["exact_matches"],
                "delta_correct": sc_physical["exact_matches"]
                - base_row["score_physical"]["exact_matches"],
                "base_predicted": base_row["predicted"],
                "merged_predicted": merged_pred,
                "supplemental_reports": len(new_obs),
                "admitted_candidate_ids": [
                    n["candidate_id"] for n in admitted_all
                ],
                "accepted_automatic": len(admitted_auto),
            }
        )

    base_summary = json.loads(
        (args.base_v2_out / "summary.json").read_text(encoding="utf-8")
    )
    summary = {
        "run": "R213 observation-first p01 off round4 local gap-check",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "shape_first_v2_plus_local_gapcheck",
        "model": provider.get("model", "deepseek-flash")
        if provider
        else "deepseek-flash",
        "thinking": THINKING,
        "replay_measure_range": [1, 22],
        "dense_carry_forward_measures": [23, 24, 25],
        "model_observation_calls": len(views),
        "planned_local_views": len(views),
        "local_radius_px": GAP_LOCAL_RADIUS,
        "cluster_max_x_gap_px": GAP_CLUSTER_X,
        "already_claimed_head_exclusion_dx_dy_px": [GAP_CLAIM_DX, GAP_CLAIM_DY],
        "round3_prediction_sha256": sha256_file(args.round3_out / "prediction.json"),
        "base_v2_prediction_sha256": sha256_file(args.base_v2_out / "prediction.json"),
        "gap_plan_sha256": sha256_file(plan_path),
        "truth_source_sha256": sha256_file(args.truth),
        "baseline_physical_summary": base_summary["physical_unique_truth_summary"],
        "physical_unique_truth_summary": summarize(totals_after_phys),
        "baseline_xml_summary": base_summary["xml_truth_summary"],
        "xml_truth_summary": summarize(totals_after_xml),
        "admitted_automatic_total": len(accepted_evidence),
        "per_measure": per_measure,
    }
    for side in ("physical_unique_truth_summary", "xml_truth_summary"):
        before = summary["baseline_" + ("physical_summary" if side.startswith("physical") else "xml_summary")]
        after = summary[side]
        summary["delta_" + ("physical" if side.startswith("physical") else "xml")] = {
            key: after[key] - before[key]
            for key in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        }
    summary_path = args.out / "summary.json"
    serialized = json.dumps(summary, ensure_ascii=False, indent=1)
    summary_path.write_text(serialized, encoding="utf-8")
    (args.out / "prediction.json").write_text(
        json.dumps(
            {"summary": summary, "records": merged_rows},
            ensure_ascii=False,
            indent=1,
        ),
        encoding="utf-8",
    )
    (args.out / "gap-observations.json").write_text(
        json.dumps(
            {"views": view_evidence, "admitted_predictions": accepted_evidence},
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
                "admitted": len(accepted_evidence),
                "new_this_run": new_calls,
                "cached_this_run": cache_hits,
            },
            ensure_ascii=False,
            indent=1,
        ),
        flush=True,
    )


def admitted_auto_pitch(notes: list[dict[str, Any]]) -> list[str]:
    """Pitches of the newly admitted automatic observations."""
    return [n["pitch"] for n in notes if n.get("pitch") and not n.get("uncertain")]


if __name__ == "__main__":
    main()
