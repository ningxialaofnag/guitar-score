#!/usr/bin/env python3
"""R213 p01 round 3: independent local horizontal slices for ordinary measures.

Round 2 proved local beam-group views on m23–m25, but left the ordinary
measures on their first whole-measure read.  This round applies the same
observation/measurement discipline to every ordinary measure without relying
on beam detection:

* split the unchanged full-height measure crop into equal-width horizontal
  ownership cores purely from image width (no model bbox, no music theory);
* give each core a fresh-context view with a fixed 70 px overlap on each side;
  adjacent views repeat only an overlap band, and measured pixel centres are
  deduplicated after the fact;
* measure every reported head on the original full-measure pixels and score
  against the same frozen truth, both XML-event and unique-printed-head views.

Only printed pitched noteheads and written pitch are in scope.  Reasoning stays
disabled.  Dense measures already handled by round-2 beam-group zoom are
carried forward unchanged unless explicitly included.
"""

from __future__ import annotations

import argparse
import json
import math
from collections import Counter
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from notehead_measure import hollow_hole_candidates, notehead_residual
from run_p01 import KEY_FIFTHS, MAX_TOKENS, P01_LAYOUT, THINKING, load_provider, parse_model_json, sha256_file, truth_by_measure
from run_p01_round2 import (
    cached_response,
    measure_and_convert,
    music_vertical_crop,
    physical_truth_by_measure,
    score,
)


SLICE_CORE_MAX_WIDTH = 450
SLICE_OVERLAP = 70


def slice_windows(width: int) -> list[tuple[int, int, int, int]]:
    """Return (core_start, core_end, view_start, view_end) pixel windows.

    Core windows partition [0,width) with no gap.  Each view extends the core
    by up to 70 px of the untouched full-height image on both sides, so a head
    clipped by one view's edge can still be complete in its neighbour.
    """
    if width < 2:
        raise ValueError("measure crop is too narrow to slice")
    count = max(2, int(math.ceil(width / SLICE_CORE_MAX_WIDTH)))
    bounds = [round(index * width / count) for index in range(count + 1)]
    windows: list[tuple[int, int, int, int]] = []
    for core_start, core_end in zip(bounds, bounds[1:]):
        if core_end <= core_start:
            continue
        windows.append(
            (
                core_start,
                core_end,
                max(0, core_start - SLICE_OVERLAP),
                min(width, core_end + SLICE_OVERLAP),
            )
        )
    return windows


def prompt_slice(
    measure: int,
    part: int,
    total: int,
    view_start: int,
    view_end: int,
    width: int,
    height: int,
) -> str:
    """Fresh-context prompt for one overlapping horizontal local view."""
    return f"""这是五线谱 p01 第 {measure} 小节的一张横向局部高清图（不是节奏组；整小节横向等宽分段，相邻图有重叠，本图是第 {part}/{total} 段，取自原图横向像素 {view_start}..{view_end}，本图宽 {width}、高 {height}）。只数本图中完整可见的印刷有音高符头：普通实心、普通空心、菱形泛音空心都算。图左右边缘只露出一部分、中心不完整的符头不要报；其余位置的所有符头都要报，包括上方叠置和下方低音声部，不能只数最高音。

不要把符干、符梁、附点、连线、谱号、拍号、调号、临时变音记号本身、指法数字、圈起来的手指编号/弦号、把位文字或章节编号当作符头。

严格按符头中心 x 从左到右，同列叠置从上到下，每个印刷符头恰一条记录，不重不漏。x,y 是相对本张裁图的 0..1 归一化位置，只需接近，程序会在整小节原图量准。kind: filled 或 hollow（菱形也写 hollow）；accidental: none/sharp/flat/natural（本页一个升号 F♯；不要把调号算作临时记号）；确有遮挡或线位无法判定才把 uncertain 写 true，并在 doubt 用中文说明具体位置；能看清就 false。

不要用乐理、和弦或作品记忆补音，不要跳过被指法数字夹住或被符干穿过的符头。只输出 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def parse_measures(spec: str) -> set[int]:
    selected: set[int] = set()
    for chunk in spec.split(","):
        chunk = chunk.strip()
        if not chunk:
            continue
        if "-" in chunk:
            left, right = chunk.split("-", 1)
            selected.update(range(int(left), int(right) + 1))
        else:
            selected.add(int(chunk))
    return selected


def summarize(stats: Counter[str]) -> dict[str, Any]:
    truth_count = stats["truth"]
    exact = stats["exact_matches"]
    return {
        "truth": truth_count,
        "predicted": stats["predicted"],
        "exact_matches": exact,
        "coverage_percent": round(100.0 * exact / truth_count, 2) if truth_count else 0.0,
        "automatic_precision_percent": round(100.0 * exact / stats["predicted"], 2)
        if stats["predicted"]
        else 0.0,
        "wrong_automatic_or_extra": stats["wrong_automatic_or_extra"],
        "unmatched_truth": stats["unmatched_truth"],
    }


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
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
        "--round2-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r2",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r3",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument(
        "--slice-measures",
        default="1-22",
        help="comma-separated measures/ranges to re-read with local slices",
    )
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    slice_measures = parse_measures(args.slice_measures)
    provider = load_provider(args.provider) if args.provider else None

    round2 = json.loads((args.round2_out / "prediction.json").read_text(encoding="utf-8"))
    round2_by_measure = {int(row["measure"]): row for row in round2["records"]}
    truth_xml = truth_by_measure(args.truth)
    truth_physical = physical_truth_by_measure(args.truth)

    crop_list = [
        (system, left, right)
        for system, (_, _, rights) in P01_LAYOUT.items()
        for left, right in zip([60] + rights, rights)
    ]
    if len(crop_list) != 25:
        raise AssertionError("layout must yield 25 measure windows")

    records: list[dict[str, Any]] = []
    totals_xml: Counter[str] = Counter()
    totals_physical: Counter[str] = Counter()
    totals_auto: Counter[str] = Counter()
    for measure, (system, left, right) in enumerate(crop_list, start=1):
        old_row = round2_by_measure[measure]
        if measure not in slice_measures:
            row = dict(old_row)
            row["round3_mode"] = "round2_carry_forward"
            records.append(row)
            totals_xml.update(row["score_xml"])
            totals_physical.update(row["score_physical"])
            totals_auto.update(row["selected_stats"])
            continue

        system_image = cv2.imread(
            str(args.preprocess_dir / f"system-{system:02d}.png"), cv2.IMREAD_GRAYSCALE
        )
        if system_image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        top, bottom, _ = P01_LAYOUT[system]
        full_image = system_image[:, left:right]
        crop_top, crop_bottom = music_vertical_crop(full_image, top, bottom)
        image = full_image[crop_top:crop_bottom]
        top = top - crop_top
        bottom = bottom - crop_top
        height, width = image.shape
        shared = {
            "residual": notehead_residual(image),
            "holes": hollow_hole_candidates(image),
        }

        windows = slice_windows(width)
        notes_for_full: list[dict[str, Any]] = []
        slice_responses: list[dict[str, Any]] = []
        for part, (core_start, core_end, view_start, view_end) in enumerate(windows, start=1):
            tile = image[:, view_start:view_end]
            tile_path = args.out / ".working" / f"m{measure:02d}-s{part:02d}.png"
            tile_path.parent.mkdir(parents=True, exist_ok=True)
            cv2.imwrite(str(tile_path), tile)
            response = cached_response(
                provider,
                args.out / "responses" / f"m{measure:02d}-s{part:02d}.json",
                prompt_slice(
                    measure,
                    part,
                    len(windows),
                    view_start,
                    view_end,
                    int(tile.shape[1]),
                    int(tile.shape[0]),
                ),
                tile_path,
                force=args.force,
            )
            parsed = parse_model_json(response["text"])
            parsed_notes = list(parsed.get("notes", []))
            slice_responses.append(
                {
                    "measure": measure,
                    "part": part,
                    "core_window": [core_start, core_end],
                    "window": [view_start, view_end],
                    "note_count": len(parsed_notes),
                    "response": response,
                }
            )
            for note in parsed_notes:
                copied = dict(note)
                local_x = float(copied.pop("x", 0.0))
                copied["x"] = (view_start + local_x * (view_end - view_start)) / width
                copied["_view"] = part
                notes_for_full.append(copied)

        final, stats = measure_and_convert(
            image,
            notes_for_full,
            top=top,
            bottom=bottom,
            kind="round3_horizontal_slice_fresh_context",
            shared=shared,
        )
        auto = [item for item in final if item.get("pitch") and not item.get("uncertain")]
        predicted = [item["pitch"] for item in auto]
        sc_xml = score(predicted, truth_xml[measure])
        sc_physical = score(predicted, truth_physical[measure])
        totals_xml.update(sc_xml)
        totals_physical.update(sc_physical)
        totals_auto.update(stats)
        records.append(
            {
                "measure": measure,
                "system": system,
                "source_rect": [left, crop_top, right, crop_top + height],
                "truth_xml": truth_xml[measure],
                "truth_physical": truth_physical[measure],
                "truth_xml_count": len(truth_xml[measure]),
                "truth_physical_count": len(truth_physical[measure]),
                "round3_mode": "horizontal_slice_zoom",
                "selected_strategy": "slice_zoom",
                "selected_stats": dict(stats),
                "notes": final,
                "predicted": predicted,
                "score_xml": sc_xml,
                "score_physical": sc_physical,
                "slice_zoom": {
                    "stats": dict(stats),
                    "windows": [
                        {
                            "part": index,
                            "core": [a, b],
                            "view": [c, d],
                        }
                        for index, (a, b, c, d) in enumerate(windows, start=1)
                    ],
                    "responses": slice_responses,
                    "notes": final,
                },
            }
        )

    out = {
        "run": "R213 observation-first p01 off round3",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "model": provider.get("model", "deepseek-flash") if provider else "deepseek-flash",
        "thinking": THINKING,
        "max_tokens": MAX_TOKENS,
        "round2_source": str(args.round2_out / "prediction.json"),
        "round2_source_sha256": sha256_file(args.round2_out / "prediction.json"),
        "truth_source": str(args.truth),
        "truth_source_sha256": sha256_file(args.truth),
        "slice_core_max_width": SLICE_CORE_MAX_WIDTH,
        "slice_overlap_px": SLICE_OVERLAP,
        "slice_measures_requested": sorted(slice_measures),
        "xml_truth_summary": summarize(totals_xml),
        "physical_unique_truth_summary": summarize(totals_physical),
        "automatic_totals": dict(totals_auto),
        "physical_unique_truth_note": (
            "Diagnostic only: at 24 positions in m21-25 two voices share one printed head; "
            "the frozen 243-event truth is untouched and both denominators are reported."
        ),
        "per_measure": [
            {
                "measure": row["measure"],
                "selected_strategy": row["selected_strategy"],
                "round3_mode": row["round3_mode"],
                "truth_xml_count": row["truth_xml_count"],
                "truth_physical_count": row["truth_physical_count"],
                "predicted": row["predicted"],
                "score_xml": row["score_xml"],
                "score_physical": row["score_physical"],
                "selected_stats": row["selected_stats"],
            }
            for row in records
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": out, "records": records}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(json.dumps(out, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
