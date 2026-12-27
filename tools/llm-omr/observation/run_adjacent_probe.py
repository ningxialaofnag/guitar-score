#!/usr/bin/env python3
"""R213 adjacent-page probe: image-only layout, beam-group views, v2 measurement.

The p01 prototype had hand-locked system geometry and hand-locked measure
boundaries.  This probe applies the same observation-first route to p02/p03
(printed measures 26-49) without using truth coordinates:

* staff lines, the interior barline and beam-group extents come from pixels;
* the model sees one fresh-context beam-group crop at a time and reports only
  visible printed heads, approximate position, explicit accidental and doubt;
* the program measures the reported shapes on the whole-measure pixels;
* scoring is done only after predictions are frozen, against the adjudicated
  adjacent-page truth.  Both physical-head and XML-event denominators are kept.
"""

from __future__ import annotations

import argparse
import json
import math
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from notehead_measure_v2 import measure_shape_first_v2
from run_p01 import KEY_FIFTHS, parse_model_json, sha256_file
from run_p01_round2 import beam_top_y, cached_response, score
from run_p01_round3 import parse_measures, summarize


PAGES = {
    "p02": {"first_measure": 26, "key_fifths": 1},
    "p03": {"first_measure": 38, "key_fifths": 1},
}
GROUPS_PER_MEASURE = 6
SAFE_MIN_POSITION = -12
SAFE_MAX_POSITION = 20
GROUP_PADDING = 40
NOTEHEAD_MIN_SPAN_STAFF_SPACES = 0.55
NOTEHEAD_ATTACHMENT_WIDTH_MARGIN = 6


def _row_runs(mask: np.ndarray) -> list[tuple[int, int]]:
    runs: list[tuple[int, int]] = []
    start: int | None = None
    for index, value in enumerate(mask):
        if value and start is None:
            start = index
        if not value and start is not None:
            runs.append((start, index - 1))
            start = None
    if start is not None:
        runs.append((start, len(mask) - 1))
    return runs


def detect_staff_lines(image: np.ndarray) -> tuple[list[tuple[int, int, int]], float, float]:
    """Find the five staff lines from long horizontal ink runs.

    Ledger lines only cover local repeated figures on p02/p03 and are shorter
    than a staff line; the staff is the bottommost coherent five-line stack.
    """
    height, width = image.shape
    ink = image < 160
    row_count = ink.sum(axis=1)
    raw = _row_runs(row_count > width * 0.6)
    merged: list[tuple[int, int, int]] = []
    for start, end in raw:
        if merged and start - merged[-1][1] <= 3:
            merged[-1] = (merged[-1][0], end, max(merged[-1][2], int(row_count[start : end + 1].max())))
        else:
            merged.append((start, end, int(row_count[start : end + 1].max())))
    stacks = [r for r in merged if r[2] > width * 0.8 and 3 <= r[1] - r[0] + 1 <= 25]
    if len(stacks) < 5:
        raise AssertionError(f"only {len(stacks)} coherent staff-line rows found: {merged}")
    staff = [(a, b) for a, b, _ in stacks[-5:]]
    centres = [(a + b) / 2.0 for a, b in staff]
    gaps = [b - a for a, b in zip(centres, centres[1:])]
    if not all(25 <= gap <= 55 for gap in gaps):
        raise AssertionError(f"non-staff five-row stack: {staff}, gaps={gaps}")
    rows = [(a, b, int(row_count[a : b + 1].max())) for a, b in staff]
    return rows, centres[0], centres[-1]


def _overlapping_ink_run_width(row: np.ndarray, start: int, end: int) -> int:
    """Widest contiguous ink run on one row that intersects [start, end]."""
    width = len(row)
    best = 0
    x = start
    while x <= end:
        if not row[x]:
            x += 1
            continue
        left = x
        while left > 0 and row[left - 1]:
            left -= 1
        right = x
        while right + 1 < width and row[right + 1]:
            right += 1
        if left <= end and right >= start:
            best = max(best, right - left + 1)
        x = right + 1
    return best


def _attached_notehead_span(
    image: np.ndarray,
    candidate: dict[str, Any],
    staff_rows: list[tuple[int, int, int]],
) -> tuple[int, list[tuple[int, int]]]:
    """Vertical span of wide ink directly connected beside a candidate line.

    A stem that survives the full-staff-height test is joined to a filled
    notehead: at non-staff rows its horizontal ink run extends well beyond
    the stem's own columns, and the connected notehead spans about one staff
    space vertically.  Slurs/beams crossing a real barline may also widen a
    few rows, but stay much shorter.  Staff-line rows are skipped (not reset)
    so a notehead sitting across a staff line remains one vertical run.
    """
    ink = image < 160
    start, end = int(candidate["start"]), int(candidate["end"])
    own_width = end - start + 1
    excluded = np.zeros(image.shape[0], dtype=bool)
    for line_start, line_end, _ in staff_rows:
        excluded[max(0, line_start - 2) : line_end + 3] = True
    runs: list[tuple[int, int]] = []
    run_start: int | None = None
    run_end: int | None = None
    for y in range(int(candidate["lo"]), int(candidate["hi"]) + 1):
        if excluded[y]:
            continue
        wide = _overlapping_ink_run_width(ink[y], start, end) > (
            own_width + NOTEHEAD_ATTACHMENT_WIDTH_MARGIN
        )
        if wide:
            if run_start is None:
                run_start = y
            run_end = y
        elif run_start is not None and run_end is not None:
            runs.append((run_start, run_end))
            run_start = run_end = None
    if run_start is not None and run_end is not None:
        runs.append((run_start, run_end))
    return max((b - a + 1 for a, b in runs), default=0), runs


def detect_interior_barlines(image: np.ndarray, staff_top: float, staff_bottom: float) -> list[dict[str, Any]]:
    """Find full-height barlines, then merge the two bars of a repeat boundary."""
    height, width = image.shape
    ink = image < 160
    staff_rows, _, _ = detect_staff_lines(image)
    staff_space = (staff_bottom - staff_top) / 4.0
    # A printed filled notehead is about 0.7 staff-space tall.  A stem joined
    # to one is rejected; a slur/beam crossing a true barline is much shorter.
    min_notehead_span = NOTEHEAD_MIN_SPAN_STAFF_SPACES * staff_space
    band = ink[int(round(staff_top)) - 2 : int(round(staff_bottom)) + 3, :]
    fraction = band.sum(axis=0) / float(band.shape[0])
    candidates: list[dict[str, Any]] = []
    for a, b in _row_runs(fraction > 0.88):
        if b - a < 1:
            continue
        x = (a + b) // 2
        if x < width * 0.15 or x > width * 0.95:
            continue
        dark = ink[:, a : b + 1].any(axis=1)
        mid = int((staff_top + staff_bottom) / 2.0)
        lo = hi = mid
        while lo > 0 and dark[lo - 1]:
            lo -= 1
        while hi + 1 < height and dark[hi + 1]:
            hi += 1
        # A barline covers the whole staff and stops there.  Stems continue
        # into beams or extra ledger strokes and are rejected by this guard.
        if lo <= staff_top and hi >= staff_bottom and staff_top - lo <= 8 and hi - staff_bottom <= 8:
            candidate = {"start": a, "end": b, "x": x, "lo": lo, "hi": hi}
            attached_span, _ = _attached_notehead_span(image, candidate, staff_rows)
            if attached_span >= min_notehead_span:
                # D-038: a filled notehead joined at non-staff rows means this
                # full-height stroke is a stem, not a barline.
                continue
            candidates.append(candidate)
    clusters: list[list[dict[str, Any]]] = []
    for candidate in candidates:
        if clusters and candidate["start"] - clusters[-1][-1]["end"] <= 60:
            clusters[-1].append(candidate)
        else:
            clusters.append([candidate])
    result = []
    for cluster in clusters:
        start = min(c["start"] for c in cluster)
        end = max(c["end"] for c in cluster)
        result.append({"x": (start + end) // 2, "parts": cluster})
    return result


def detect_beam_groups(image: np.ndarray, staff_top: float) -> list[tuple[int, int]]:
    """Six beam spans in one dense measure; long volta brackets are ignored."""
    ink = (image < 160).astype(np.uint8) * 255
    region = ink[: max(1, int(staff_top) - 6), :]
    horizontal = cv2.morphologyEx(
        region,
        cv2.MORPH_OPEN,
        cv2.getStructuringElement(cv2.MORPH_RECT, (70, 1)),
    )
    count, _, stats, _ = cv2.connectedComponentsWithStats(horizontal, 8)
    spans = []
    for index in range(1, count):
        x, _, width, height, _ = map(int, stats[index])
        if 80 <= width <= 450 and height <= 50:
            spans.append((x, x + width))
    spans.sort()
    merged: list[list[int]] = []
    for start, end in spans:
        if merged and start <= merged[-1][1] + 10:
            merged[-1][1] = max(merged[-1][1], end)
        else:
            merged.append([start, end])
    return [(a, b) for a, b in merged if b - a >= 80]


def build_page_layout(page: str, root: Path) -> dict[str, Any]:
    preprocess = root / f"docs/quality/evidence/R213/runs/{page}/preprocess"
    meta = json.loads((preprocess / "preprocess-meta.json").read_text(encoding="utf-8"))
    systems = []
    for saved in meta["systems"]:
        sid = int(saved["id"])
        path = preprocess / f"{page}-system-{sid:02d}.png"
        image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
        if image is None:
            raise FileNotFoundError(path)
        rows, top, bottom = detect_staff_lines(image)
        bars = detect_interior_barlines(image, top, bottom)
        if len(bars) != 1:
            raise AssertionError(f"{page} system {sid}: expected one interior boundary, got {bars}")
        systems.append(
            {
                "system": sid,
                "image": str(path),
                "sha256": sha256_file(path),
                "shape": list(image.shape),
                "staff_rows": rows,
                "staff_top": top,
                "staff_bottom": bottom,
                "interior_boundary": bars[0],
                "measure_window_right": int(image.shape[1] - 45),
            }
        )
    if len(systems) != 6:
        raise AssertionError(f"{page}: expected six systems, got {len(systems)}")
    layout = {
        "page": page,
        "source_preprocess_meta": str(preprocess / "preprocess-meta.json"),
        "source_preprocess_meta_sha256": sha256_file(preprocess / "preprocess-meta.json"),
        "staff_and_bar_detection": "image pixels only; no model bbox or truth coordinates",
        "systems": systems,
    }
    out = root / f"docs/quality/evidence/R213/runs/{page}/autolayout.json"
    out.write_text(json.dumps(layout, ensure_ascii=False, indent=1), encoding="utf-8")
    return layout


def physical_truth_by_measure(path: Path, first: int = 26, last: int = 49) -> dict[int, list[str]]:
    """Unique printed pitched heads from the frozen event-level MusicXML.

    The XML records shared heads once per voice.  For pitch multiset scoring
    that physical view counts one record per (time cursor, written pitch).
    The source XML is untouched.
    """
    root = ET.parse(path).getroot()
    divisions = int(root.findtext("part/measure/attributes/divisions") or 24)
    out: dict[int, list[str]] = {}
    for measure in root.findall("part/measure"):
        number = int(measure.attrib["number"])
        if not first <= number <= last:
            continue
        cursor = 0
        last_onset = 0
        seen: set[tuple[int, str, int, int]] = set()
        pitches: list[str] = []
        for element in measure:
            if element.tag == "backup":
                cursor -= int(element.findtext("duration") or 0)
                continue
            if element.tag == "forward":
                cursor += int(element.findtext("duration") or 0)
                continue
            if element.tag != "note":
                continue
            pitch = element.find("pitch")
            duration = int(element.findtext("duration") or 0)
            chord = element.find("chord") is not None
            onset = last_onset if chord else cursor
            if not chord:
                cursor = onset + duration
                last_onset = onset
            if pitch is None:
                continue
            step = pitch.findtext("step") or ""
            alter = int(pitch.findtext("alter") or 0)
            octave = int(pitch.findtext("octave") or 0)
            key = (onset, step, alter, octave)
            if key in seen:
                continue
            seen.add(key)
            accidental = "#" if alter == 1 else "b" if alter == -1 else ""
            pitches.append(f"{step}{accidental}{octave}")
        out[number] = pitches
    return out


def event_truth_by_measure(path: Path, first: int = 26, last: int = 49) -> dict[int, list[str]]:
    root = ET.parse(path).getroot()
    out: dict[int, list[str]] = {}
    for measure in root.findall("part/measure"):
        number = int(measure.attrib["number"])
        if not first <= number <= last:
            continue
        pitches = []
        for note in measure.iter("note"):
            pitch = note.find("pitch")
            if pitch is None:
                continue
            alter = int(pitch.findtext("alter") or 0)
            accidental = "#" if alter == 1 else "b" if alter == -1 else ""
            pitches.append(f"{pitch.findtext('step')}{accidental}{pitch.findtext('octave')}")
        out[number] = pitches
    return out


def prompt_group(page: str, measure: int, part: int, total: int, width: int, height: int) -> str:
    return f"""这是五线谱 {page} 第 {measure} 小节按像素切出的第 {part}/{total} 个连梁局部高清图（不是整页，本图宽 {width}、高 {height}）。图里是一个高音谱号、一个升号调号的小节中的一组音符。只登记本图中印刷的有音高符头，普通实心、空心都算，包括上方反复出现的高音符头、下方与它们共享竖向位置的起始符头、以及为低音声部另行印出的空心符头，全部逐个数；不要只数每组的三个高音。

不要把符干、符梁、加线、符尾、连音线、变音号、附点、谱号、调号、拍号、小节编号、指法数字、带圈的手指或弦号、把位文字、重音、休止符、渲染划线或上方括线本身当作符头。图边缘被截断只露出一部分的符号不要报；若仅看到相邻组的局部也不要报。真实印刷的符头即使与谱线、指法或符干相接也要报。

读序严格固定：按符头中心 x 从左到右；同一时间列若有多个符头，从上到下。每个印刷符头恰一条记录，不重不漏。坐标 x,y 是相对本张裁图的 0..1 归一化位置，只需接近，程序会在整小节原图量准。kind: filled（实心）或 hollow（空心，含菱形）。accidental: 本小节印在该符头旁的临时记号 none/sharp/flat/natural；不要把页首调号算成临时记号；没有印在旁边的临时记号就写 none，程序会按小节作用域继承。确实看不清才把 uncertain 写 true 并用中文 doubt 说明位置；能看清就 false。

不要用乐理、和弦名称、作品记忆或重复模式补音。只输出一个合法 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument("--pages", default="p02,p03")
    parser.add_argument("--measures", default="26-49")
    parser.add_argument("--provider", type=Path)
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-adjacent-r1",
    )
    parser.add_argument("--layout-only", action="store_true")
    args = parser.parse_args()
    pages = [x.strip() for x in args.pages.split(",") if x.strip()]
    wanted = parse_measures(args.measures)
    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None
    args.out.mkdir(parents=True, exist_ok=True)
    truth_path = root / "docs/quality/evidence/R213/truth/truth-r213-p02p03.musicxml"
    physical = physical_truth_by_measure(truth_path)
    events = event_truth_by_measure(truth_path)
    layouts = {page: build_page_layout(page, root) for page in pages}
    if args.layout_only:
        print(json.dumps(layouts, ensure_ascii=False, indent=1))
        return
    if any(len(v) != 24 for v in physical.values()) or len(physical) != 24:
        raise AssertionError({k: len(v) for k, v in physical.items()})
    if any(len(v) != 30 for v in events.values()) or len(events) != 24:
        raise AssertionError({k: len(v) for k, v in events.items()})

    records: list[dict[str, Any]] = []
    totals_physical: Counter[str] = Counter()
    totals_event: Counter[str] = Counter()
    totals_stats: Counter[str] = Counter()
    total_usage: Counter[str] = Counter()
    for page in pages:
        layout = layouts[page]
        first = int(PAGES[page]["first_measure"])
        key_fifths = int(PAGES[page]["key_fifths"])
        for index in range(12):
            measure = first + index
            if measure not in wanted:
                continue
            system = layout["systems"][index // 2]
            half = index % 2
            image = cv2.imread(system["image"], cv2.IMREAD_GRAYSCALE)
            if image is None:
                raise FileNotFoundError(system["image"])
            top_abs = float(system["staff_top"])
            bottom_abs = float(system["staff_bottom"])
            step = (bottom_abs - top_abs) / 8.0
            boundary = int(system["interior_boundary"]["x"])
            if half == 0:
                left, right = 60, boundary
            else:
                left, right = boundary, int(system["measure_window_right"])
            full = image[:, left:right]
            beam_top = beam_top_y(full, top_abs)
            top = max(0, int(math.floor(top_abs - 11 * step - 10)))
            if beam_top is not None:
                top = min(top, max(0, beam_top - 12))
            bottom = min(image.shape[0], int(math.ceil(bottom_abs + 10 * step + 20)))
            crop = full[top:bottom, :]
            staff_top = top_abs - top
            staff_bottom = bottom_abs - top
            height, width = crop.shape
            groups = detect_beam_groups(crop, staff_top)
            if len(groups) != GROUPS_PER_MEASURE:
                raise AssertionError(f"{page} m{measure}: expected 6 beam groups, got {groups}")

            observations: list[dict[str, Any]] = []
            views: list[dict[str, Any]] = []
            for part, (gx0, gx1) in enumerate(groups, start=1):
                # The first shared/low head of a group can sit a little left
                # of the beam span, and its explicit accidental farther left.
                # Extend into the inter-group gap up to five pixels beyond
                # the preceding group's ink; never include the prior head.
                if part == 1:
                    view_start = max(0, gx0 - 90)
                else:
                    view_start = max(0, groups[part - 2][1] + 5)
                view_end = min(width, gx1 + GROUP_PADDING)
                tile = crop[:, view_start:view_end]
                tile_path = args.out / "crops" / f"{page}-m{measure:02d}-g{part:02d}.png"
                tile_path.parent.mkdir(parents=True, exist_ok=True)
                cv2.imwrite(str(tile_path), tile)
                prompt = prompt_group(page, measure, part, len(groups), int(tile.shape[1]), int(tile.shape[0]))
                response = cached_response(
                    provider,
                    args.out / "responses" / f"{page}-m{measure:02d}-g{part:02d}.json",
                    prompt,
                    tile_path,
                    force=False,
                )
                parsed = parse_model_json(response["text"])
                notes = list(parsed.get("notes", []))
                views.append(
                    {
                        "part": part,
                        "beam_x": [gx0, gx1],
                        "view_x": [view_start, view_end],
                        "tile_size": [int(tile.shape[1]), int(tile.shape[0])],
                        "reported": notes,
                    }
                )
                total_usage.update({k: int(v) for k, v in response.get("usage", {}).items() if isinstance(v, (int, float))})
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
                key_fifths=key_fifths,
                safe_min_staff_position=SAFE_MIN_POSITION,
                safe_max_staff_position=SAFE_MAX_POSITION,
            )
            auto = [item for item in final if item.get("pitch") and not item.get("uncertain")]
            predicted = [item["pitch"] for item in auto]
            sc_physical = score(predicted, physical[measure])
            sc_event = score(predicted, events[measure])
            totals_physical.update(sc_physical)
            totals_event.update(sc_event)
            totals_stats.update(stats)
            records.append(
                {
                    "page": page,
                    "measure": measure,
                    "system": system["system"],
                    "half": half,
                    "source_rect_in_page_preprocess": [left, top, right, bottom],
                    "staff_top_in_crop": staff_top,
                    "staff_bottom_in_crop": staff_bottom,
                    "image_shape": [height, width],
                    "beam_groups": [list(g) for g in groups],
                    "views": views,
                    "notes": final,
                    "predicted": predicted,
                    "score_physical": sc_physical,
                    "score_event": sc_event,
                    "stats": dict(stats),
                    "truth_physical": physical[measure],
                    "truth_event": events[measure],
                }
            )
            print(f"{page} m{measure}: pred={len(predicted)} exact={sc_physical['exact_matches']}/{sc_physical['truth']} stats={dict(stats)}", flush=True)

    if not records:
        raise AssertionError("no measures selected")
    summary = {
        "run": "R213 observation-first adjacent pages, first whole-page probe",
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "model": (provider or {}).get("model", "deepseek-flash"),
        "thinking": "disabled",
        "key_fifths": 1,
        "layout": {page: {"layout_json": f"docs/quality/evidence/R213/runs/{page}/autolayout.json", "systems": len(layouts[page]["systems"])} for page in pages},
        "truth_source": str(truth_path),
        "truth_source_sha256": sha256_file(truth_path),
        "truth_denominators": {
            "physical_unique_printed_heads": "one per measure-time and written pitch; shared heads across voices counted once",
            "xml_event_roles": "original event-level truth, includes the shared head in each voice; diagnostic only",
        },
        "measurement": {
            "engine": "shape-first v2, unchanged detector/association thresholds",
            "safe_staff_position_range": [SAFE_MIN_POSITION, SAFE_MAX_POSITION],
            "why_range": "p02/p03 contain A6 at position -9; p01's -8 ceiling is narrower than the printed range on these pages",
            "six_disjoint_padded_beam_group_views": True,
            "group_padding_px": GROUP_PADDING,
        },
        "physical_unique_truth_summary": summarize(totals_physical),
        "xml_event_truth_summary": summarize(totals_event),
        "automatic_totals": dict(totals_stats),
        "token_and_latency_usage_reported": dict(total_usage),
        "per_measure": [
            {
                "page": r["page"],
                "measure": r["measure"],
                "predicted": r["predicted"],
                "score_physical": r["score_physical"],
                "score_event": r["score_event"],
                "stats": r["stats"],
            }
            for r in records
        ],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: summary[k] for k in ["physical_unique_truth_summary", "xml_event_truth_summary", "automatic_totals", "token_and_latency_usage_reported"]}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
