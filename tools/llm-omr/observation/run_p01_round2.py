#!/usr/bin/env python3
"""R213 p01 round 2: local zoom registration + pixel-measured noteheads.

The first closed loop (``run_p01.py``) sent one whole-measure crop and then
only accepted a report if a connected-component candidate existed for it.
This round keeps that first round as the independent whole-measure pass and
adds:

* a second, independent fresh-context read of dense measures on beam-group
  crops (no model bbox is used; group boundaries come from horizontal beam
  pixels and the locked measure geometry);
* local measurement against the original pixels: hollow noteheads use their
  enclosed white interior, filled heads use the nearest row-band oval, which
  may split around a staff line;
* one-to-one deduplication by measured pixel position when independent views
  report the same physical head.

Only printed pitched noteheads and written pitch are in scope.  Reasoning is
still disabled for every model request.
"""

from __future__ import annotations

import argparse
import json
import math
from collections import Counter
from fractions import Fraction
from pathlib import Path
from typing import Any
import xml.etree.ElementTree as ET

import cv2
import numpy as np

from notehead_measure import (
    dedupe_measured_notes,
    hollow_hole_candidates,
    measure_reported_note,
    notehead_residual,
)
from pitch_rules import convert_snapped_notes
from run_p01 import (
    KEY_FIFTHS,
    MAX_TOKENS,
    P01_LAYOUT,
    THINKING,
    ask,
    load_provider,
    parse_model_json,
    sha256_file,
    truth_by_measure,
)


SAFE_MIN_STAFF_POSITION = -8
SAFE_MAX_STAFF_POSITION = 17
MAX_POSITION_RESIDUAL = 0.48
BEAM_MIN_WIDTH = 80
BEAM_MIN_COMPONENT_WIDTH = 70


def beam_group_bounds(image: np.ndarray, staff_top: float) -> list[tuple[int, int]]:
    """Return horizontal extents of cohesive beam groups above a staff.

    Only a printed beam row span is used: long ink runs are opened with a
    horizontal kernel, split into connected components, and merged only when
    their x extents overlap (or nearly touch).  It never uses a model-reported
    bbox.  The result is empty for ordinary non-beamed measures.
    """
    ink = (image < 160).astype(np.uint8) * 255
    region = ink[: max(1, int(staff_top) - 6), :]
    horizontal = cv2.morphologyEx(
        region,
        cv2.MORPH_OPEN,
        cv2.getStructuringElement(cv2.MORPH_RECT, (BEAM_MIN_COMPONENT_WIDTH, 1)),
    )
    count, _, stats, _ = cv2.connectedComponentsWithStats(horizontal, 8)
    spans: list[tuple[int, int]] = []
    for index in range(1, count):
        x, _, width, height, _ = map(int, stats[index])
        if width >= BEAM_MIN_WIDTH and height <= 50:
            spans.append((x, x + width))
    spans.sort()
    merged: list[list[int]] = []
    for start, end in spans:
        if merged and start <= merged[-1][1] + 10:
            merged[-1][1] = max(merged[-1][1], end)
        else:
            merged.append([start, end])
    return [(a, b) for a, b in merged if b - a >= BEAM_MIN_WIDTH]


def beam_top_y(image: np.ndarray, staff_top: float) -> int | None:
    """Topmost long horizontal beam stroke above the staff, if present."""
    ink = (image < 160).astype(np.uint8) * 255
    region = ink[: max(1, int(staff_top) - 6), :]
    horizontal = cv2.morphologyEx(
        region,
        cv2.MORPH_OPEN,
        cv2.getStructuringElement(cv2.MORPH_RECT, (BEAM_MIN_COMPONENT_WIDTH, 1)),
    )
    count, _, stats, _ = cv2.connectedComponentsWithStats(horizontal, 8)
    candidates = [
        int(stats[index][1])
        for index in range(1, count)
        if int(stats[index][2]) >= BEAM_MIN_WIDTH and int(stats[index][3]) <= 50
    ]
    return min(candidates) if candidates else None


def music_vertical_crop(
    image: np.ndarray, staff_top: float, staff_bottom: float
) -> tuple[int, int]:
    """Tight vertical band covering all p01 pitches without cropping beams."""
    step = (staff_bottom - staff_top) / 8.0
    # p01's extremes are F#6 (position -7) and D3 (position +16).  Include a
    # margin and any higher beam strokes; below the bottom staff line there
    # is no lower note than those, so text/pedal marks can be excluded.
    top_by_pitch = staff_top - 7.0 * step - 14.0
    beam_top = beam_top_y(image, staff_top)
    content_top = top_by_pitch if beam_top is None else min(top_by_pitch, beam_top - 10.0)
    bottom_by_pitch = staff_bottom + 9.5 * step + 20.0
    return max(0, int(math.floor(content_top))), min(
        int(image.shape[0]), int(math.ceil(bottom_by_pitch))
    )


def tile_boundaries(image: np.ndarray, staff_top: float) -> list[tuple[int, int]]:
    """Return beam-group ownership windows, or one whole-measure window."""
    groups = beam_group_bounds(image, staff_top)
    if len(groups) < 2:
        return [(0, int(image.shape[1]))]
    bounds = [0]
    for left, right in zip(groups, groups[1:]):
        bounds.append(int((left[1] + right[0]) / 2))
    bounds.append(int(image.shape[1]))
    return list(zip(bounds, bounds[1:]))


def prompt_zoom(measure: int, part: int, total: int, width: int, height: int) -> str:
    """Prompt for one beam-group crop; coordinates are local to that crop."""
    return f"""这是五线谱 p01 第 {measure} 小节按固定读序切出的第 {part}/{total} 个节奏组局部高清图（原图横向像素区间的一段，本图宽 {width}、高 {height}）。图以上述节奏组为主体，左右边缘可能带出相邻组的一小部分；只数本图中符头中心完整落在图内的印刷有音高符头，普通实心、普通空心、菱形泛音空心都算。注意同一节奏组中可能有上方连梁的重复音，也有较低的起始音或低音声部，全部都要逐个数；不要把符干、符梁、指法数字、圈起来的手指编号/弦号、把位文字、附点、连线、谱号、拍号、调号、临时变音记号本身当作符头。

严格按符头中心 x 从左到右，同列叠置从上到下，每个符头恰一条记录，不重不漏。坐标 x,y 是相对本张裁图的 0..1 归一化位置，只需接近，程序会在原图量准。kind: filled 或 hollow（菱形也写 hollow）；accidental: none/sharp/flat/natural（本页一个升号 F♯；不要把调号算作临时记号）；确有遮挡或线位无法判定才把 uncertain 写 true，并在 doubt 用中文说明具体位置；能看清就 false。

不要用乐理、和弦或作品记忆补音，不要跳过被指法数字夹住的符头。只输出 JSON：{{"measure":{measure},"part":{part},"notes":[{{"x":0.2,"y":0.3,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def prompt_whole_measure(measure: int, width: int, height: int) -> str:
    """Whole-measure first round on the tight, pixel-preserving crop."""
    return f"""这是五线谱 p01 第 {measure} 小节的完整原像素图（宽 {width}、高 {height}）。只登记图中印刷的有音高符头：普通实心、普通空心、菱形泛音空心都算。图上方、下方或旁侧可能有指法、把位、圈起来的手指/弦号、拍号、调号、文字或章节编号，以及符干、符梁、附点、连线、临时变音记号本身——这些都不是符头，不要计入。

读序严格固定：按符头中心 x 从左到右；同一时间列（x 基本相同）的多个符头从上到下。每个印刷符头恰一条记录，不重不漏；同列叠置的每个音单独列。

字段：
- x,y：符头中心在本张原像素图中的归一化坐标，x=0..1 从左到右，y=0..1 从上到下。只需尽量接近，程序会在原图上量准。
- kind：filled（实心）或 hollow（空心，菱形也写 hollow）。
- accidental：本小节在符头旁实际印出的临时记号：none / sharp / flat / natural。本页调号一个升号（F 升高）；不要把调号本身算作临时记号，也不要把临时记号算到别的音上。
- uncertain：只有图中确有遮挡或线位无法判定时写 true，并在 doubt 里用中文写具体位置；能看清就 false。

先从左到右逐个看并数符头，再回看叠置与加线；不要根据乐理、和弦名称、作品记忆补音或猜。看不清的位置宁标 uncertain。只输出 JSON：{{"measure":{measure},"notes":[{{"x":0.12,"y":0.45,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def physical_truth_by_measure(path: Path) -> dict[int, list[str]]:
    """Derive unique physical heads from the frozen MusicXML for diagnostics.

    The frozen R213 truth counts one note element per voice.  At 24 positions
    in measures 21–25 two voices share the same pitch at the same onset and
    the engraving prints only one head.  This function keeps the original
    truth untouched; it only builds a second, explicitly-labelled view for
    reporting.  Grace notes are always kept as distinct printed events.
    """
    root = ET.parse(path).getroot()
    divisions = 24
    result: dict[int, list[str]] = {}
    for measure in root.findall("part/measure")[:25]:
        cursor = Fraction(0)
        last = Fraction(0)
        seen: set[tuple[Any, ...]] = set()
        notes: list[str] = []
        grace_seq = 0
        for element in measure:
            if element.tag == "backup":
                cursor -= Fraction(int(element.findtext("duration")), divisions)
                continue
            if element.tag == "forward":
                cursor += Fraction(int(element.findtext("duration")), divisions)
                continue
            if element.tag != "note":
                continue
            pitch = element.find("pitch")
            if pitch is None:
                continue
            onset = last if element.find("chord") is not None else cursor
            if element.find("chord") is None:
                cursor = onset + Fraction(int(element.findtext("duration") or 0), divisions)
            last = onset
            step = pitch.findtext("step") or ""
            alter = int(pitch.findtext("alter") or 0)
            octave = int(pitch.findtext("octave") or 0)
            if element.find("grace") is not None:
                grace_seq += 1
                key: tuple[Any, ...] = ("grace", grace_seq, step, alter, octave)
            else:
                key = (str(onset), step, alter, octave)
            if key in seen:
                continue
            seen.add(key)
            accidental = "#" if alter == 1 else "b" if alter == -1 else ""
            notes.append(f"{step}{accidental}{octave}")
        result[int(measure.attrib["number"])] = notes
    return result


def measure_and_convert(
    image: np.ndarray,
    raw_notes: list[dict[str, Any]],
    *,
    top: float,
    bottom: float,
    kind: str,
    view_offset_x: int = 0,
    view_width: int | None = None,
    shared: dict[str, Any] | None = None,
) -> tuple[list[dict[str, Any]], Counter[str]]:
    """Map coarse reports to full-measure coordinates and measure each head."""
    height, width = image.shape[:2]
    if shared is None:
        shared = {
            "residual": notehead_residual(image),
            "holes": hollow_hole_candidates(image),
        }
    # Pair hollow reports and measured white interiors one-to-one inside each
    # independent view.  Without this, a report for an undetected upper head
    # can steal the nearby interior belonging to another reported head, and
    # both reports end up pointing at the same lower measurement.  Different
    # overlapping views remain independent; their identical measurements are
    # collapsed by the pixel-centre dedupe below.
    by_view: dict[Any, list[tuple[int, float, float]]] = {}
    for report_index, original in enumerate(raw_notes):
        if (original.get("kind") or "").lower() != "hollow":
            continue
        report_x = float(original.get("x", 0.0)) * width
        if view_width is not None:
            report_x = view_offset_x + float(original.get("x", 0.0)) * view_width
        report_y = float(original.get("y", 0.0)) * height
        by_view.setdefault(original.get("_view"), []).append(
            (report_index, report_x, report_y)
        )
    hollow_assignment: dict[int, dict[str, Any]] = {}
    for reports in by_view.values():
        pairs: list[tuple[float, int, int]] = []
        for report_index, report_x, report_y in reports:
            for hole_index, hole in enumerate(shared["holes"]):
                dx = abs(hole["cx"] - report_x)
                dy = abs(hole["cy"] - report_y)
                if dx <= 95 and dy <= 170:
                    distance = (dx / 55.0) ** 2 + (dy / 100.0) ** 2
                    pairs.append((distance, report_index, hole_index))
        pairs.sort()
        used_reports: set[int] = set()
        used_holes: set[int] = set()
        for _, report_index, hole_index in pairs:
            if report_index in used_reports or hole_index in used_holes:
                continue
            used_reports.add(report_index)
            used_holes.add(hole_index)
            hollow_assignment[report_index] = shared["holes"][hole_index]
    step = (bottom - top) / 8.0
    measured: list[dict[str, Any]] = []
    stats: Counter[str] = Counter()
    for index, original in enumerate(raw_notes):
        raw = dict(original)
        if view_width is not None:
            raw["x"] = (view_offset_x + float(raw.get("x", 0.0)) * view_width) / width
        if index in hollow_assignment:
            hole = hollow_assignment[index]
            pred_x = float(raw.get("x", 0.0)) * width
            pred_y = float(raw.get("y", 0.0)) * height
            found = {
                **hole,
                "method": "hollow_hole",
                "measured_w": hole["w"],
                "measured_h": hole["h"],
                "offset_x": hole["cx"] - pred_x,
                "offset_y": hole["cy"] - pred_y,
            }
        else:
            # An unpaired hollow report may still be measured by the filled
            # ink channel (some thick printed open heads have no clean white
            # contour); do not let it steal a hole already owned by another
            # report in this same view.
            found = measure_reported_note(
                image,
                raw,
                residual=shared["residual"],
                hollow_candidates=[] if (raw.get("kind") or "").lower() == "hollow" else shared["holes"],
            )
        base = {
            "note_index": index,
            "raw": original,
            "kind": raw.get("kind"),
            "accidental": raw.get("accidental", "none"),
            "uncertain": bool(raw.get("uncertain", False)),
            "doubt": raw.get("doubt", ""),
            "kind_source": kind,
            "view": original.get("_view"),
        }
        if found is None:
            stats["model_reported"] += 1
            stats["pending_no_measurement"] += 1
            base.update(
                uncertain=True,
                reason="no_measured_notehead",
                pitch=None,
                measurement=None,
            )
            measured.append(base)
            continue
        cx, cy = float(found["cx"]), float(found["cy"])
        position = (cy - top) / step
        rounded = int(round(position))
        residual = abs(position - rounded)
        base.update(
            cx=cx,
            cy=cy,
            position_float=position,
            staff_position=rounded,
            position_residual=residual,
            measurement={
                key: found[key]
                for key in (
                    "method",
                    "measured_w",
                    "measured_h",
                    "offset_x",
                    "offset_y",
                )
                if key in found
            },
        )
        stats["model_reported"] += 1
        stats["measured"] += 1
        if not (SAFE_MIN_STAFF_POSITION <= rounded <= SAFE_MAX_STAFF_POSITION):
            base.update(uncertain=True, reason="outside_staff_range", pitch=None)
        elif residual > MAX_POSITION_RESIDUAL:
            base.update(uncertain=True, reason="position_not_on_staff_step", pitch=None)
        elif base["uncertain"]:
            base["reason"] = "model_uncertain"
        measured.append(base)

    # Deduplicate repeated observations of exactly the same physical centre.
    keep_candidates = [item for item in measured if item.get("cx") is not None]
    unique = dedupe_measured_notes(keep_candidates)
    unique_ids = {id(item) for item in unique}
    measured = [item for item in measured if item.get("cx") is None or id(item) in unique_ids]
    stats["deduped_away"] = len(keep_candidates) - len(unique)
    measured.sort(key=lambda item: (item.get("cx", -1), item.get("cy", -1)))
    convertible = [
        {**item, "cx": item["cx"], "cy": item["cy"]}
        for item in measured
        if item.get("cx") is not None
    ]
    converted = convert_snapped_notes(convertible, top, bottom, KEY_FIFTHS)
    iterator = iter(converted)
    final: list[dict[str, Any]] = []
    for item in measured:
        if item.get("cx") is None:
            final.append(item)
        else:
            conversion = next(iterator)
            item.update(conversion)
            if item.get("uncertain"):
                item["pitch"] = None
            final.append(item)
            stats["automatic"] += int(not item.get("uncertain"))
    return final, stats


def score(pitches: list[str], truth: list[str]) -> dict[str, int]:
    common = sum((Counter(pitches) & Counter(truth)).values())
    return {
        "predicted": len(pitches),
        "truth": len(truth),
        "exact_matches": common,
        "wrong_automatic_or_extra": len(pitches) - common,
        "unmatched_truth": len(truth) - common,
    }


def cached_response(
    provider: dict[str, Any] | None,
    cache_path: Path,
    prompt: str,
    image_path: Path,
    *,
    force: bool,
) -> dict[str, Any]:
    if cache_path.exists() and not force:
        saved = json.loads(cache_path.read_text(encoding="utf-8"))
        return saved["response"]
    if provider is None:
        raise FileNotFoundError(f"missing cached response: {cache_path}")
    response = ask(provider, prompt, image_path)
    cache_path.parent.mkdir(parents=True, exist_ok=True)
    cache_path.write_text(
        json.dumps(
            {
                "prompt_sha256": __import__("hashlib").sha256(prompt.encode("utf-8")).hexdigest(),
                "image_sha256": sha256_file(image_path),
                "response": response,
            },
            ensure_ascii=False,
            indent=1,
        ),
        encoding="utf-8",
    )
    return response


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
        "--round1-responses",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off/model-responses.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r2",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument(
        "--fresh-round1",
        action="store_true",
        help="re-read all 25 tight measure crops instead of remapping the old full-height round1",
    )
    parser.add_argument(
        "--zoom-measures", default="23,24,25", help="comma-separated 1-based measures for the zoom pass"
    )
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    provider = load_provider(args.provider) if args.provider else None
    round1_saved = json.loads(args.round1_responses.read_text(encoding="utf-8"))
    truth_xml = truth_by_measure(args.truth)
    truth_physical = physical_truth_by_measure(args.truth)
    zoom_measures = {int(value) for value in args.zoom_measures.split(",") if value.strip()}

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
        if args.fresh_round1:
            whole_path = args.out / ".working" / f"round1-m{measure:02d}.png"
            whole_path.parent.mkdir(parents=True, exist_ok=True)
            cv2.imwrite(str(whole_path), image)
            round1 = cached_response(
                provider,
                args.out / "responses" / f"round1-m{measure:02d}.json",
                prompt_whole_measure(measure, width, height),
                whole_path,
                force=args.force,
            )
            round1_note_list = list(parse_model_json(round1["text"]).get("notes", []))
            round1_source = "fresh_tight_crop"
        else:
            round1 = round1_saved[measure - 1]["response"]
            round1_note_list = list(parse_model_json(round1["text"]).get("notes", []))
            # The saved first-round reports were normalized against the full
            # system-height measure image.  Re-map their coarse y to this
            # tighter (but otherwise identical, pixel-preserving) crop.
            full_height = full_image.shape[0]
            for item in round1_note_list:
                item["y"] = (float(item.get("y", 0.0)) * full_height - crop_top) / height
            round1_source = "saved_full_height_remapped"
        r1_final, r1_stats = measure_and_convert(
            image,
            round1_note_list,
            top=top,
            bottom=bottom,
            kind="round1_whole_measure",
            shared=shared,
        )

        zoom_final: list[dict[str, Any]] | None = None
        zoom_stats: Counter[str] | None = None
        zoom_responses: list[dict[str, Any]] = []
        if measure in zoom_measures:
            windows = tile_boundaries(image, top)
            if len(windows) < 2:
                raise AssertionError(f"measure {measure} has no beam-group split")
            zoom_notes: list[dict[str, Any]] = []
            for part, (core_start, core_end) in enumerate(windows, start=1):
                # The low starting head of a beamed group often sits to the
                # left of the beam's x extent; a hard cut at the midpoint can
                # bisect it.  Add a small overlapping margin on both sides
                # and deduplicate repeated observations only after measuring
                # their exact full-measure pixel centre.
                view_start = max(0, core_start - 80)
                view_end = min(width, core_end + 80)
                tile = image[:, view_start:view_end]
                tile_path = args.out / ".working" / f"m{measure:02d}-g{part:02d}.png"
                tile_path.parent.mkdir(parents=True, exist_ok=True)
                cv2.imwrite(str(tile_path), tile)
                response = cached_response(
                    provider,
                    args.out / "responses" / f"m{measure:02d}-g{part:02d}.json",
                    prompt_zoom(
                        measure,
                        part,
                        len(windows),
                        int(tile.shape[1]),
                        int(tile.shape[0]),
                    ),
                    tile_path,
                    force=args.force,
                )
                parsed = parse_model_json(response["text"])
                notes = list(parsed.get("notes", []))
                zoom_responses.append(
                    {
                        "measure": measure,
                        "part": part,
                        "core_window": [core_start, core_end],
                        "window": [view_start, view_end],
                        "note_count": len(notes),
                        "response": response,
                    }
                )
                for note in notes:
                    zoom_notes.append(
                        {
                            **note,
                            "_view": part,
                            "_view_x0": view_start,
                            "_view_width": view_end - view_start,
                        }
                    )
            # Keep measurement on the full measure pixels: a notehead clipped
            # by a tile boundary is still measured from complete source ink.
            normalised_for_full: list[dict[str, Any]] = []
            for note in zoom_notes:
                copied = dict(note)
                local_x = float(copied.pop("x", 0.0))
                copied["x"] = (copied.pop("_view_x0") + local_x * copied.pop("_view_width")) / width
                normalised_for_full.append(copied)
            zoom_final, zoom_stats = measure_and_convert(
                image,
                normalised_for_full,
                top=top,
                bottom=bottom,
                kind="round2_zoom_fresh_context",
                shared=shared,
            )

        chosen = zoom_final if zoom_final is not None else r1_final
        chosen_stats = zoom_stats if zoom_stats is not None else r1_stats
        auto = [item for item in chosen if item.get("pitch") and not item.get("uncertain")]
        predicted = [item["pitch"] for item in auto]
        sc_xml = score(predicted, truth_xml[measure])
        sc_physical = score(predicted, truth_physical[measure])
        totals_xml.update(
            {
                "truth": sc_xml["truth"],
                "predicted": sc_xml["predicted"],
                "exact_matches": sc_xml["exact_matches"],
                "wrong_automatic_or_extra": sc_xml["wrong_automatic_or_extra"],
                "unmatched_truth": sc_xml["unmatched_truth"],
            }
        )
        totals_physical.update(
            {
                "truth": sc_physical["truth"],
                "predicted": sc_physical["predicted"],
                "exact_matches": sc_physical["exact_matches"],
                "wrong_automatic_or_extra": sc_physical["wrong_automatic_or_extra"],
                "unmatched_truth": sc_physical["unmatched_truth"],
            }
        )
        totals_auto.update(chosen_stats)
        records.append(
            {
                "measure": measure,
                "system": system,
                "source_rect": [left, crop_top, right, crop_top + height],
                "truth_xml": truth_xml[measure],
                "truth_physical": truth_physical[measure],
                "truth_xml_count": len(truth_xml[measure]),
                "truth_physical_count": len(truth_physical[measure]),
                "round1": {
                    "source": round1_source,
                    "stats": dict(r1_stats),
                    "predicted": [
                        item["pitch"] for item in r1_final if item.get("pitch") and not item.get("uncertain")
                    ],
                    "notes": r1_final,
                    "score_xml": score(
                        [item["pitch"] for item in r1_final if item.get("pitch") and not item.get("uncertain")],
                        truth_xml[measure],
                    ),
                    "score_physical": score(
                        [item["pitch"] for item in r1_final if item.get("pitch") and not item.get("uncertain")],
                        truth_physical[measure],
                    ),
                },
                "selected_strategy": "zoom" if zoom_final is not None else "round1",
                "selected_stats": dict(chosen_stats),
                "notes": chosen,
                "predicted": predicted,
                "score_xml": sc_xml,
                "score_physical": sc_physical,
                "zoom": (
                    {
                        "stats": dict(zoom_stats),
                        "responses": zoom_responses,
                        "notes": zoom_final,
                    }
                    if zoom_final is not None
                    else None
                ),
            }
        )

    def summary(stats: Counter[str]) -> dict[str, Any]:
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

    summary_xml = summary(totals_xml)
    summary_physical = summary(totals_physical)
    out = {
        "run": "R213 observation-first p01 off round2",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "model": provider.get("model", "deepseek-flash") if provider else "deepseek-flash",
        "thinking": THINKING,
        "max_tokens": MAX_TOKENS,
        "round1_source": str(args.round1_responses),
        "round1_source_sha256": sha256_file(args.round1_responses),
        "truth_source": str(args.truth),
        "truth_source_sha256": sha256_file(args.truth),
        "layout": "locked P01_LAYOUT; beam groups from image pixels only",
        "zoom_measures_requested": sorted(zoom_measures),
        "xml_truth_summary": summary_xml,
        "physical_unique_truth_summary": summary_physical,
        "automatic_totals": dict(totals_auto),
        "physical_unique_truth_note": (
            "Diagnostic only: at 24 positions in m21-25 two voices share one printed head; "
            "the frozen 243-event truth is untouched and both denominators are reported."
        ),
        "per_measure": [
            {
                "measure": row["measure"],
                "selected_strategy": row["selected_strategy"],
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
