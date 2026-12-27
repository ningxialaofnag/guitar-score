#!/usr/bin/env python3
"""R213 next-pages blind probe: p04/p05, variable measures, fresh local slices.

This applies the already-established observation-first method to the next two
pages of the same ten-page Un Sueño PDF.  It intentionally does not read the
MusicXML truth: page geometry, measure boundaries, slice ownership and
measurement come from the untouched 600 dpi images only.  A separate scorer
compares the frozen prediction with both truth denominators afterwards.

The p02/p03 probe could assume two measures per system and six beam groups per
measure.  These pages do not have that regularity, so their boundaries are
derived from every full-height interior barline and the model sees overlapping
local horizontal slices instead.  The pixel measurement is the same frozen
shape-first v2 channel, with the final audited p02/p03 configuration enabled
without fitting it to p04/p05.
"""

from __future__ import annotations

import argparse
import json
import math
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import measure_shape_first_v2
from run_adjacent_probe import detect_interior_barlines, detect_staff_lines
from run_p01 import parse_model_json, sha256_file
from run_p01_round2 import beam_top_y, cached_response
from run_p01_round3 import slice_windows


PAGES = ("p04", "p05")
FIRST_MEASURE = 50
KEY_FIFTHS = 1
SAFE_MIN_POSITION = -12
SAFE_MAX_POSITION = 20
NORMAL_FILLED_PEAK_MIN = 17.0
MATCH_DUMMY_COST = 4.0
LEFT_MARGIN = 60
RIGHT_MARGIN = 45


def build_page_layout(page: str, root: Path) -> dict[str, Any]:
    """Detect all interior barlines and keep every resulting measure window."""
    preprocess = root / f"docs/quality/evidence/R213/runs/{page}/preprocess"
    meta = json.loads((preprocess / "preprocess-meta.json").read_text(encoding="utf-8"))
    systems: list[dict[str, Any]] = []
    for saved in meta["systems"]:
        sid = int(saved["id"])
        path = preprocess / f"{page}-system-{sid:02d}.png"
        image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
        if image is None:
            raise FileNotFoundError(path)
        rows, top, bottom = detect_staff_lines(image)
        bars = detect_interior_barlines(image, top, bottom)
        if not bars:
            raise AssertionError(f"{page} system {sid}: no interior barline found")
        width = int(image.shape[1])
        # A system can end with a double bar followed only by a courtesy
        # key/time-signature change for the next system.  That is not a new
        # measure.  On this corpus the shortest genuine measure is 618 px;
        # a final barline leaving a <500 px suffix is such a courtesy zone.
        excluded_trailing: list[dict[str, Any]] = []
        if width - int(bars[-1]["x"]) < 500:
            excluded_trailing.append(
                {
                    **bars.pop(),
                    "reason": "trailing_suffix_under_500px_is_courtesy_signature_not_measure",
                }
            )
        boundaries = [LEFT_MARGIN] + [int(bar["x"]) for bar in bars] + [width - RIGHT_MARGIN]
        if any(b <= a for a, b in zip(boundaries, boundaries[1:])):
            raise AssertionError(f"{page} system {sid}: non-increasing measure boundaries {boundaries}")
        measures = []
        for left, right in zip(boundaries, boundaries[1:]):
            if right - left < 250:
                raise AssertionError(f"{page} system {sid}: suspiciously narrow measure {left}..{right}")
            measures.append({"left": left, "right": right, "width": right - left})
        systems.append(
            {
                "system": sid,
                "image": str(path),
                "sha256": sha256_file(path),
                "shape": list(image.shape),
                "staff_rows": rows,
                "staff_top": top,
                "staff_bottom": bottom,
                "interior_barlines": bars,
                "excluded_trailing_barlines": excluded_trailing,
                "measure_boundaries": boundaries,
                "measures": measures,
            }
        )
    if len(systems) != 6:
        raise AssertionError(f"{page}: expected six systems from preprocessing, got {len(systems)}")
    layout = {
        "page": page,
        "source_preprocess_meta": str(preprocess / "preprocess-meta.json"),
        "source_preprocess_meta_sha256": sha256_file(preprocess / "preprocess-meta.json"),
        "staff_and_bar_detection": "image pixels only; no model bbox or truth coordinates",
        "measure_count": sum(len(system["measures"]) for system in systems),
        "systems": systems,
    }
    out = root / f"docs/quality/evidence/R213/runs/{page}/autolayout.json"
    out.write_text(json.dumps(layout, ensure_ascii=False, indent=1), encoding="utf-8")
    return layout


def numbered_measures(
    layouts: dict[str, dict[str, Any]],
    pages: tuple[str, ...] | None = None,
    first_measure: int | None = None,
) -> list[dict[str, Any]]:
    """Assign consecutive printed-number space from the first page's label."""
    selected_pages = pages or PAGES
    number = FIRST_MEASURE if first_measure is None else int(first_measure)
    rows: list[dict[str, Any]] = []
    for page in selected_pages:
        for system in layouts[page]["systems"]:
            for index, measure in enumerate(system["measures"], start=1):
                rows.append(
                    {
                        "page": page,
                        "measure": number,
                        "system": int(system["system"]),
                        "measure_in_system": index,
                        **measure,
                    }
                )
                number += 1
    return rows


def prompt_slice(
    page: str,
    measure: int,
    part: int,
    total: int,
    view_start: int,
    view_end: int,
    width: int,
    height: int,
) -> str:
    return f"""这是五线谱 {page} 第 {measure} 小节的一张横向局部高清图（不是节奏组；整小节横向等宽分段，相邻图有重叠，本图是第 {part}/{total} 段，取自原图横向像素 {view_start}..{view_end}，本图宽 {width}、高 {height}）。只数本图中完整可见的印刷有音高符头：普通实心、普通空心、菱形泛音符头、小号倚音符头都算；同列叠置的每个和弦符头、连续重复写出的每个符头都要逐个数，实际印出几个就报几个，不要按震音、连音、拍号或重复规律推算、省略或补齐。图左右边缘只露出一部分、中心不完整的符头不要报；其余位置的所有符头都要报，包括上方叠置、下方低音声部和小音符，不能只数最高音或主要旋律。

不要把符干、符梁、附点、震音斜线、连线、谱号、拍号、调号、临时变音记号本身、休止符、指法数字、圈起来的手指编号/弦号、把位文字、章节编号、小节编号或上方括线当作符头。

严格按符头中心 x 从左到右，同列叠置从上到下，每个印刷符头恰一条记录，不重不漏。x,y 是相对本张裁图的 0..1 归一化位置，只需接近，程序会在整小节原图量准。kind: filled（实心）或 hollow（空心，含菱形）；accidental: none/sharp/flat/natural（只写紧邻该符头、本小节实际印出的临时记号；不要把页首调号算作临时记号）；确有遮挡或线位无法判定才把 uncertain 写 true，并在 doubt 用中文说明具体位置；能看清就 false。

不要用乐理、和弦、作品记忆或重复模式补音。只输出一个合法 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r1",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--layout-only", action="store_true")
    parser.add_argument(
        "--pages",
        default=",".join(PAGES),
        help="comma-separated page ids; default remains the frozen p04,p05 replay",
    )
    parser.add_argument(
        "--first-measure",
        type=int,
        default=FIRST_MEASURE,
        help="number assigned to the first detected measure; default remains p04=50",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    selected_pages = tuple(item.strip() for item in args.pages.split(",") if item.strip())
    if not selected_pages or any(page not in {f"p{i:02d}" for i in range(1, 11)} for page in selected_pages):
        raise ValueError(f"invalid --pages value: {args.pages}")
    layouts = {page: build_page_layout(page, root) for page in selected_pages}
    entries = numbered_measures(layouts, pages=selected_pages, first_measure=args.first_measure)
    if args.layout_only:
        print(
            json.dumps(
                [
                    {
                        "page": page,
                        "systems": len(layouts[page]["systems"]),
                        "measures": layouts[page]["measure_count"],
                        "per_system": [len(s["measures"]) for s in layouts[page]["systems"]],
                    }
                    for page in selected_pages
                ],
                ensure_ascii=False,
                indent=1,
            )
        )
        return

    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None
    # Truth is deliberately not opened in the prediction stage.
    records: list[dict[str, Any]] = []
    total_usage: Counter[str] = Counter()
    totals_stats: Counter[str] = Counter()
    for entry in entries:
        page = entry["page"]
        measure = int(entry["measure"])
        layout = layouts[page]
        system = layout["systems"][int(entry["system"]) - 1]
        image = cv2.imread(system["image"], cv2.IMREAD_GRAYSCALE)
        if image is None:
            raise FileNotFoundError(system["image"])
        top_abs = float(system["staff_top"])
        bottom_abs = float(system["staff_bottom"])
        step = (bottom_abs - top_abs) / 8.0
        left, right = int(entry["left"]), int(entry["right"])
        full = image[:, left:right]
        crop_top = max(0, int(math.floor(top_abs - 11 * step - 10)))
        beam_top = beam_top_y(full, top_abs)
        if beam_top is not None:
            crop_top = min(crop_top, max(0, beam_top - 12))
        crop_bottom = min(image.shape[0], int(math.ceil(bottom_abs + 10 * step + 20)))
        crop = full[crop_top:crop_bottom, :]
        staff_top = top_abs - crop_top
        staff_bottom = bottom_abs - crop_top
        height, width = crop.shape
        windows = slice_windows(width)
        observations: list[dict[str, Any]] = []
        views: list[dict[str, Any]] = []
        for part, (core_start, core_end, view_start, view_end) in enumerate(windows, start=1):
            tile = crop[:, view_start:view_end]
            tile_path = args.out / "crops" / f"{page}-m{measure:02d}-s{part:02d}.png"
            tile_path.parent.mkdir(parents=True, exist_ok=True)
            cv2.imwrite(str(tile_path), tile)
            prompt = prompt_slice(
                page, measure, part, len(windows), view_start, view_end, int(tile.shape[1]), int(tile.shape[0])
            )
            cache_path = args.out / "responses" / f"{page}-m{measure:02d}-s{part:02d}.json"
            response = cached_response(provider, cache_path, prompt, tile_path, force=False)
            parsed = parse_model_json(response["text"])
            notes = list(parsed.get("notes", []))
            views.append(
                {
                    "part": part,
                    "core": [core_start, core_end],
                    "view": [view_start, view_end],
                    "tile_size": [int(tile.shape[1]), int(tile.shape[0])],
                    "reported": notes,
                }
            )
            total_usage.update(
                {k: int(v) for k, v in response.get("usage", {}).items() if isinstance(v, (int, float))}
            )
            for note in notes:
                copied = dict(note)
                local_x = float(copied.pop("x", 0.0))
                copied["x"] = (view_start + local_x * (view_end - view_start)) / width
                copied["_view"] = part
                observations.append(copied)

        final, stats = measure_shape_first_v2(
            crop,
            observations,
            top=staff_top,
            bottom=staff_bottom,
            key_fifths=KEY_FIFTHS,
            safe_min_staff_position=SAFE_MIN_POSITION,
            safe_max_staff_position=SAFE_MAX_POSITION,
            normal_filled_peak_min=NORMAL_FILLED_PEAK_MIN,
            dummy_cost=MATCH_DUMMY_COST,
            refine_normal_centroid=True,
        )
        auto = [item for item in final if item.get("pitch") and not item.get("uncertain")]
        predicted = [item["pitch"] for item in auto]
        totals_stats.update(stats)
        records.append(
            {
                "page": page,
                "measure": measure,
                "system": entry["system"],
                "measure_in_system": entry["measure_in_system"],
                "source_rect_in_system": [left, crop_top, right, crop_bottom],
                "measure_x_window": [left, right],
                "staff_top_in_crop": staff_top,
                "staff_bottom_in_crop": staff_bottom,
                "image_shape": [height, width],
                "beam_groups": [],
                "views": views,
                "notes": final,
                "predicted": predicted,
                "stats": dict(stats),
            }
        )
        print(
            f"{page} m{measure}: reports={len(observations)} auto={len(predicted)} "
            f"pending={stats['pending_no_measurement']} uncertain={len(final)-len(auto)}",
            flush=True,
        )

    if not records:
        raise AssertionError("no measures selected")
    summary = {
        "run": "R213 observation-first next adjacent pages p04/p05, initial blind local-slice probe",
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "model": (provider or {}).get("model", "deepseek-flash"),
        "thinking": "disabled",
        "key_fifths": KEY_FIFTHS,
        "pages": list(selected_pages),
        "layout": {
            page: {
                "layout_json": f"docs/quality/evidence/R213/runs/{page}/autolayout.json",
                "systems": len(layouts[page]["systems"]),
                "measures": layouts[page]["measure_count"],
            }
            for page in selected_pages
        },
        "truth_loaded_during_prediction": False,
        "truth_scored_separately": True,
        "measurement": {
            "engine": "shape-first v2 with the final audited p02/p03 configuration",
            "normal_filled_peak_min": NORMAL_FILLED_PEAK_MIN,
            "dummy_cost": MATCH_DUMMY_COST,
            "safe_staff_position_range": [SAFE_MIN_POSITION, SAFE_MAX_POSITION],
            "refine_normal_centroid": True,
            "window_core_max_width": 450,
            "window_overlap_px": 70,
            "why_slices": "p04/p05 have variable measure widths, chords and ornamentation; no six-group assumption and no truth coordinates",
        },
        "automatic_totals": dict(totals_stats),
        "token_and_latency_usage_reported": dict(total_usage),
        "per_measure": [
            {
                "page": r["page"],
                "measure": r["measure"],
                "predicted": r["predicted"],
                "stats": r["stats"],
            }
            for r in records
        ],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(json.dumps({k: summary[k] for k in ["layout", "automatic_totals", "token_and_latency_usage_reported"]}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
