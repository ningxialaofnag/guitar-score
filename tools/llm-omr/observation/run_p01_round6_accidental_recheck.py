#!/usr/bin/env python3
"""R213 p01 round 6: independent local check of printed accidentals.

Only ordinary measures m01-m22 are in scope. Starting from the frozen round-5
baseline (round-4b geometry + dense v2 replay), every already-automatic chord
column or column containing a reported non-default accidental is re-observed
in a narrow, unmarked source strip. The specialist view asks only for the
printed accidental immediately left of each visible notehead; it does not
judge filled/hollow and cannot add coverage. Only non-uncertain readings that
map to an already-automatic note in the triggering column may change that
note's accidental field. Pitch is then recomputed by the same deterministic
key-signature/measure-scope rules; no truth or music memory is supplied.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import assign_observations_to_candidates, shape_candidates
from pitch_rules import convert_snapped_notes
from run_p01 import KEY_FIFTHS, MAX_TOKENS, P01_LAYOUT, THINKING, load_provider, sha256_file, truth_by_measure
from run_p01_round2 import cached_response, physical_truth_by_measure, score
from run_p01_round3 import summarize

ACCIDENTAL_RECHECK_MARGIN = 115
ACCIDENTAL_GROUP_MAX_X = 12.0
ALLOWED_ACCIDENTALS = {"none", "sharp", "flat", "natural"}


def prompt_accidental(measure: int, width: int, height: int) -> str:
    """Narrow-field local task; generic wording, no expected truth value."""
    return f"""这是五线谱 p01 第 {measure} 小节的一张原像素局部图（宽 {width}、高 {height}）。这次只复核紧贴符头左侧的印刷临时变音记号，不需要判断符头是实心还是空心。请对本图中每个可见的印刷有音高符头，记录其近似位置 x,y，并判断有没有 sharp(升号)/flat(降号)/natural(还原号) 紧贴在该符头左侧、作用于它；没有就写 none。指法数字0/1/2/3/4、圈起来的数字、弦号或弯曲的手写痕迹不是变音记号；其他音符的变音号也不要挪给不相干的音。按符头中心 x 从左到右、同列从上到下逐枚记录。uncertain 只表示这一个符头的临时变音是否存在或类型看不清，与实心/空心形状无关；看得清就 false。不要用乐理或作品记忆补变音。只输出 JSON: {{"measure":{measure},"notes":[{{"x":0.2,"y":0.3,"accidental":"none","uncertain":false}}]}}"""


def trigger_columns(rows: dict[int, dict[str, Any]]) -> list[dict[str, Any]]:
    """Select only from frozen automatic reports; truth is not consulted."""
    targets: list[dict[str, Any]] = []
    for measure in range(1, 23):
        auto = [
            n
            for n in rows[measure]["notes"]
            if n.get("pitch") and not n.get("uncertain")
        ]
        groups: list[list[dict[str, Any]]] = []
        for note in sorted(auto, key=lambda n: (float(n["cx"]), float(n["cy"]))):
            if groups and float(note["cx"]) - float(groups[-1][-1]["cx"]) <= ACCIDENTAL_GROUP_MAX_X:
                groups[-1].append(note)
            else:
                groups.append([note])
        part = 0
        for group in groups:
            nondefault = sorted(
                {
                    str(n.get("accidental", "none"))
                    for n in group
                    if str(n.get("accidental", "none")) != "none"
                }
            )
            if len(group) < 2 and not nondefault:
                continue
            part += 1
            centre = sum(float(n["cx"]) for n in group) / len(group)
            targets.append(
                {
                    "measure": measure,
                    "part": part,
                    "view_id": f"m{measure:02d}-a{part:02d}",
                    "x_centre": round(centre, 2),
                    "target_candidate_ids": [n["candidate_id"] for n in group],
                    "trigger": {
                        "stacked_note_count": len(group),
                        "reported_nondefault_accidentals": nondefault,
                    },
                }
            )
    return targets


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r5",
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
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r6",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    (args.out / ".gitignore").write_text(".working/\n", encoding="utf-8")
    provider = load_provider(args.provider) if args.provider else None
    baseline = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    base_rows = {int(r["measure"]): r for r in baseline["records"]}
    targets = trigger_columns(base_rows)

    # Prepare source crops and freeze the plan before any truth access.
    prepared: dict[str, dict[str, Any]] = {}
    for target in targets:
        m = int(target["measure"])
        row = base_rows[m]
        system = int(row["system"])
        left, top, right, bottom = map(int, row["source_rect"])
        system_image = cv2.imread(
            str(args.preprocess_dir / f"system-{system:02d}.png"), cv2.IMREAD_GRAYSCALE
        )
        if system_image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        image = system_image[top:bottom, left:right]
        height, width = image.shape
        start = max(0, round(float(target["x_centre"]) - ACCIDENTAL_RECHECK_MARGIN))
        end = min(width, round(float(target["x_centre"]) + ACCIDENTAL_RECHECK_MARGIN))
        target.update(
            {
                "window": [start, end],
                "width": end - start,
                "height": height,
                "image_width": width,
                "image_height": height,
            }
        )
        prepared[target["view_id"]] = {
            "image": image,
            "staff_top": float(P01_LAYOUT[system][0] - top),
            "staff_bottom": float(P01_LAYOUT[system][1] - top),
            "candidates": shape_candidates(image),
        }
    plan = {
        "run": "R213 observation-first p01 off round6 accidental recheck",
        "scope": "ordinary measures m01-m22 already-automatic notes only",
        "selection_input": "frozen round5 automatic notes: chord columns >=2 or reported non-default accidental",
        "truth_used_for_selection": False,
        "model": provider.get("model", "deepseek-flash") if provider else "deepseek-flash",
        "thinking": THINKING,
        "max_tokens": MAX_TOKENS,
        "margin_px": ACCIDENTAL_RECHECK_MARGIN,
        "group_max_x_px": ACCIDENTAL_GROUP_MAX_X,
        "base_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "targets": targets,
    }
    plan_path = args.out / "recheck-plan.json"
    if plan_path.exists() and not args.force:
        old_plan = json.loads(plan_path.read_text(encoding="utf-8"))
        if old_plan.get("targets") != targets:
            raise RuntimeError("existing accidental recheck plan differs")
    plan_path.write_text(json.dumps(plan, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"planned {len(targets)} local accidental rechecks", flush=True)

    # Observation phase, all calls before loading truth.
    evidence: list[dict[str, Any]] = []
    new_calls = cache_hits = 0
    for target in targets:
        view_id = target["view_id"]
        m = int(target["measure"])
        data = prepared[view_id]
        start, end = target["window"]
        tile = data["image"][:, start:end]
        tile_path = args.out / ".working" / f"{view_id}.png"
        tile_path.parent.mkdir(parents=True, exist_ok=True)
        cv2.imwrite(str(tile_path), tile)
        cache_path = args.out / "responses" / f"{view_id}.json"
        prompt = prompt_accidental(m, int(tile.shape[1]), int(tile.shape[0]))
        existed = cache_path.exists() and not args.force
        response = cached_response(provider, cache_path, prompt, tile_path, force=args.force)
        if existed:
            cache_hits += 1
        else:
            new_calls += 1
            print(f"called {view_id} ({new_calls})", flush=True)
        parsed = json.loads(response["text"].strip().removeprefix("```json").removesuffix("```").strip())
        notes = list(parsed.get("notes", []))
        observations: list[dict[str, Any]] = []
        for note in notes:
            copied = dict(note)
            local_x = float(copied.pop("x", 0.0))
            copied["x"] = (start + local_x * (end - start)) / int(target["image_width"])
            copied["_view"] = f"acc-{view_id}"
            copied["kind"] = "filled"  # not asked from specialist; kind is ignored on admission
            observations.append(copied)
        assigned = assign_observations_to_candidates(
            observations,
            data["candidates"],
            int(target["image_width"]),
            int(target["image_height"]),
        )
        mapped = []
        for item in assigned:
            raw = item["raw"]
            mapped.append(
                {
                    "candidate_id": item["candidate_id"],
                    "cx": item["candidate"]["cx"] if item["candidate"] else None,
                    "cy": item["candidate"]["cy"] if item["candidate"] else None,
                    "models_local": {
                        "x": raw["x"],
                        "y": raw["y"],
                        "accidental": raw.get("accidental"),
                        "uncertain": bool(raw.get("uncertain", False)),
                    },
                }
            )
        evidence.append(
            {
                **target,
                "prompt_sha256": hashlib.sha256(prompt.encode("utf-8")).hexdigest(),
                "image_sha256": sha256_file(tile_path),
                "response_file": str(cache_path.relative_to(root)),
                "response_sha256": sha256_file(cache_path),
                "notes": notes,
                "mapped": mapped,
                "usage": response.get("usage", {}),
                "latency_s": response.get("latency_s"),
            }
        )

    # Scoring/adjudication phase. Apply only confident readings on the exact
    # automatic notes that triggered each local crop.
    truth_xml = truth_by_measure(args.truth)
    truth_phys = physical_truth_by_measure(args.truth)
    rows: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    # evidence entries hold all readings; index them by (measure, candidate).
    parsed_after: dict[int, list[dict[str, Any]]] = defaultdict(list)
    for item in evidence:
        m = int(item["measure"])
        target_ids = set(item["target_candidate_ids"])
        for mapped in item["mapped"]:
            if mapped["candidate_id"] not in target_ids:
                continue
            report = mapped["models_local"]
            acc = str(report.get("accidental") or "none").lower()
            if acc not in ALLOWED_ACCIDENTALS or report.get("uncertain"):
                continue
            parsed_after[m].append(
                {
                    "candidate_id": mapped["candidate_id"],
                    "acc": acc,
                    "view_id": item["view_id"],
                    "model_x": report["x"],
                    "model_y": report["y"],
                }
            )

    totals_base_phys: Counter[str] = Counter()
    totals_base_xml: Counter[str] = Counter()
    totals_phys: Counter[str] = Counter()
    totals_xml: Counter[str] = Counter()
    per_measure: list[dict[str, Any]] = []
    for m in range(1, 26):
        base = base_rows[m]
        row = copy.deepcopy(base)
        totals_base_phys.update(base["score_physical"])
        totals_base_xml.update(base["score_xml"])
        if m <= 22:
            auto = [
                n for n in row["notes"] if n.get("pitch") and not n.get("uncertain")
            ]
            auto_by_id = {n["candidate_id"]: n for n in auto}
            proposed: dict[str, tuple[str, str]] = {}
            for report in parsed_after[m]:
                cid = report["candidate_id"]
                if cid not in auto_by_id:
                    continue
                old = str(auto_by_id[cid].get("accidental") or "none").lower()
                new = report["acc"]
                if new != old:
                    proposed[cid] = (new, report["view_id"])
            if proposed:
                for cid, (new, view_id) in proposed.items():
                    note = auto_by_id[cid]
                    old = str(note.get("accidental") or "none").lower()
                    old_pitch = note["pitch"]
                    note["accidental"] = new
                    note.setdefault("accidental_recheck", []).append(
                        {
                            "source": "round6_local_specialist",
                            "old": old,
                            "new": new,
                            "old_pitch": old_pitch,
                            "view_id": view_id,
                        }
                    )
                # Re-apply deterministic key/accidental-scope conversion in
                # reading order after all accepted field changes in this measure.
                data = prepared[
                    next(t["view_id"] for t in targets if int(t["measure"]) == m)
                ]
                converted = convert_snapped_notes(
                    row["notes"],
                    float(data["staff_top"]),
                    float(data["staff_bottom"]),
                    KEY_FIFTHS,
                )
                row["notes"] = converted
                row["predicted"] = [
                    n["pitch"] for n in converted if n.get("pitch") and not n.get("uncertain")
                ]
                for cid, (new, view_id) in proposed.items():
                    note = next(n for n in converted if n.get("candidate_id") == cid)
                    # Recover old pitch from the last audit entry.
                    audit = note["accidental_recheck"][-1]
                    changes.append(
                        {
                            "measure": m,
                            "candidate_id": cid,
                            "cx": note["cx"],
                            "cy": note["cy"],
                            "old_accidental": audit["old"],
                            "new_accidental": new,
                            "old_pitch": audit["old_pitch"],
                            "new_pitch": note["pitch"],
                            "view_id": audit["view_id"],
                        }
                    )
            sc_xml = score(row["predicted"], truth_xml[m])
            sc_phys = score(row["predicted"], truth_phys[m])
            row["score_xml"] = sc_xml
            row["score_physical"] = sc_phys
            row["r6_mode"] = "round5_plus_local_accidental_recheck"
            per_measure.append(
                {
                    "measure": m,
                    "base_predicted": base["predicted"],
                    "after_predicted": row["predicted"],
                    "changes": [c["candidate_id"] for c in changes if c["measure"] == m],
                    "base_score_physical": base["score_physical"],
                    "after_score_physical": sc_phys,
                }
            )
        else:
            sc_xml = row["score_xml"]
            sc_phys = row["score_physical"]
        totals_xml.update(sc_xml)
        totals_phys.update(sc_phys)
        rows.append(row)

    base_summary = json.loads((args.base_out / "summary.json").read_text(encoding="utf-8"))
    summary = {
        "run": "R213 observation-first p01 off round6 accidental recheck",
        "scope": "printed pitched noteheads; local non-default/stacked-column accidental audit only",
        "model": provider.get("model", "deepseek-flash") if provider else "deepseek-flash",
        "thinking": THINKING,
        "base_r5_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "truth_source_sha256": sha256_file(args.truth),
        "recheck_plan_sha256": sha256_file(plan_path),
        "local_recheck_calls": len(targets),
        "baseline_physical_summary": base_summary["physical_unique_truth_summary"],
        "physical_unique_truth_summary": summarize(totals_phys),
        "baseline_xml_summary": base_summary["xml_truth_summary"],
        "xml_truth_summary": summarize(totals_xml),
        "changes": changes,
        "per_measure": per_measure,
    }
    for key in ("physical", "xml"):
        before = base_summary[f"{key}_unique_truth_summary"] if key == "physical" else base_summary["xml_truth_summary"]
        after = summary["physical_unique_truth_summary" if key == "physical" else "xml_truth_summary"]
        summary[f"delta_{key}"] = {
            k: after[k] - before[k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "recheck-observations.json").write_text(
        json.dumps({"views": evidence}, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(json.dumps({"calls": len(targets), "changes": changes, "physical": summary["physical_unique_truth_summary"], "xml": summary["xml_truth_summary"], "new_this_run": new_calls, "cached_this_run": cache_hits}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
