#!/usr/bin/env python3
"""Fresh-context accidental-only rereads of the frozen adjacent-page group crops.

No truth is read here.  Every request sees one unmarked group image already
used in the initial probe and is asked only for the explicit accidental
immediately left of every visible printed pitched head.  Responses are mapped
back to the same shape candidates used by measurement v2; this pass does not
invent heads, change staff positions, or select targets from the truth.
"""

from __future__ import annotations

import argparse
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import assign_observations_to_candidates, shape_candidates
from run_p01 import parse_model_json, sha256_file
from run_p01_round2 import cached_response

ALLOWED = {"none", "sharp", "flat", "natural"}


def prompt(page: str, measure: int, part: int, width: int, height: int) -> str:
    return f"""这是五线谱 {page} 第 {measure} 小节第 {part} 个连梁组的原像素局部图（宽 {width}、高 {height}）。这次只复核印刷的临时变音记号，不判断音高、不判断实心空心、不数声部。

请逐枚列出图中每一个完整可见的印刷有音高符头（包括上方反复出现的高音符头和下方与它们共享位置的起始符头、另行印出的低音）。对每个符头，看紧贴它左侧、明确作用于它的临时记号：sharp（升号♯）/ flat（降号♭）/ natural（还原号♮）；没有这样的印刷记号就写 none。尤其检查每组较低的首音，以及一组高音里第一枚的左侧；后面同音重复若没有再印记号就写 none。图最左端页首的一个升号是调号，不是临时记号，不能写到任何符头上；在组内出现、紧贴某枚符头的升/降/还原才是临时记号。

指法数字 0/1/2/3/4、圈起来的数字、弦号、把位文字（如 CV、C VII）、弯曲笔迹、符干、符梁、加线、附点、连线、括线、休止符都不是变音记号；其他音符的变音号不要挪给不相干的音。只凭看到的字形回答，不用乐理、和弦或作品记忆推断。按符头中心从左到右、同列从上到下逐枚给出近似坐标 x,y（相对本图0..1）。只有该符头左侧是否有临时记号、是什么类型确实看不清时把 uncertain 写 true 并用中文 doubt 说明；看得清 false。只输出合法 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"accidental":"none","uncertain":false}}]}}。空的 notes 也合法。"""


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument("--baseline-out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-adjacent-r1")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--normal-filled-peak-min", type=float, default=17.0)
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    args.baseline_out = args.baseline_out.resolve()
    args.out = args.out.resolve()
    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None
    args.out.mkdir(parents=True, exist_ok=True)
    baseline = json.loads((args.baseline_out / "prediction.json").read_text(encoding="utf-8"))
    rows: list[dict[str, Any]] = []
    usage: Counter[str] = Counter()
    calls = cache_hits = 0
    for record in baseline["records"]:
        page = record["page"]
        measure = int(record["measure"])
        sysno = int(record["system"])
        left, top, right, bottom = record["source_rect_in_page_preprocess"]
        image = cv2.imread(str(root / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{sysno:02d}.png"), cv2.IMREAD_GRAYSCALE)[top:bottom, left:right]
        height, width = image.shape
        # The same detector/grade as the measurement replay.  This script does
        # not use candidate labels to decide any response, only to map them.
        candidates = shape_candidates(image, normal_filled_peak_min=args.normal_filled_peak_min)
        for view in record["views"]:
            part = int(view["part"])
            tile_path = args.baseline_out / "crops" / f"{page}-m{measure:02d}-g{part:02d}.png"
            if not tile_path.exists():
                raise FileNotFoundError(tile_path)
            tile = cv2.imread(str(tile_path), cv2.IMREAD_GRAYSCALE)
            if tile is None:
                raise FileNotFoundError(tile_path)
            if list(tile.shape) != [int(view["tile_size"][1]), int(view["tile_size"][0])]:
                raise AssertionError(f"tile shape drift: {tile_path}")
            cache_path = args.out / "responses" / f"{tile_path.stem}.json"
            existed = cache_path.exists() and not args.force
            response = cached_response(provider, cache_path, prompt(page, measure, part, int(tile.shape[1]), int(tile.shape[0])), tile_path, force=args.force)
            if existed:
                cache_hits += 1
            else:
                calls += 1
                print(f"called {tile_path.stem} ({calls})", flush=True)
            usage.update({k: int(v) for k, v in response.get("usage", {}).items() if isinstance(v, (int, float))})
            parsed = parse_model_json(response["text"])
            reports = list(parsed.get("notes", []))
            obs: list[dict[str, Any]] = []
            for note in reports:
                copied = dict(note)
                local_x = float(copied.pop("x", 0.0))
                copied["x"] = (float(view["view_x"][0]) + local_x * (float(view["view_x"][1]) - float(view["view_x"][0]))) / width
                copied["_view"] = part
                copied["kind"] = "filled"
                obs.append(copied)
            assigned = assign_observations_to_candidates(obs, candidates, width, height, dummy_cost=4.0)
            mapped = []
            for item in assigned:
                raw = item["raw"]
                label = str(raw.get("accidental") or "none").strip().lower()
                mapped.append({
                    "candidate_id": item["candidate_id"],
                    "label": label if label in ALLOWED else "invalid",
                    "uncertain": bool(raw.get("uncertain", False)),
                    "doubt": raw.get("doubt", ""),
                    "raw_x_full": raw.get("x"),
                    "raw_y_full": raw.get("y"),
                    "matched_cost": item.get("matched_cost"),
                })
            rows.append({
                "page": page,
                "measure": measure,
                "part": part,
                "image_sha256": sha256_file(tile_path),
                "response_file": str(cache_path.relative_to(root)),
                "response_sha256": sha256_file(cache_path),
                "raw_reports": reports,
                "mapped": mapped,
            })
        print(f"mapped {page} m{measure}", flush=True)
    summary = {
        "run": "R213 adjacent pages accidental-only fresh reread",
        "scope": "read explicit printed accidentals next to visible pitched heads; no pitch/hollow judgment; no truth access",
        "model": (provider or {}).get("model", "deepseek-flash"),
        "thinking": "disabled",
        "baseline_prediction_sha256": sha256_file(args.baseline_out / "prediction.json"),
        "normal_filled_peak_min_for_mapping": args.normal_filled_peak_min,
        "calls_made": calls,
        "cache_hits": cache_hits,
        "usage": dict(usage),
        "group_reads": len(rows),
        "group_rows": rows,
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: summary[k] for k in ["calls_made", "cache_hits", "usage", "group_reads"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
