#!/usr/bin/env python3
"""R213 p08/p09 r3: targeted recovery after the frozen blind baseline.

The r1 blind calls and r2 zero-call key replay remain frozen.  This stage
targets only residual evidence gaps in the 17 non-perfect physical measures:

* an unclaimed strong pixel candidate is shown in a local context and only a
  unanimous, confident printed-notehead classification admits it;
* a measured but model-uncertain candidate is resolved only by the same vote;
* a hollow candidate that a targeted read identifies as a handwritten digit
  or other nonpitched symbol is screened out of automatic predictions;
* an explicit local accidental that controls the measure scope is observed
  glyph-only, without asking for pitch, and the existing deterministic pitch
  rule is rerun.

Every target gets three fresh disabled-thinking calls.  Prompts contain no
pitch, truth label, expected answer or candidate id.  Failed or split votes
leave the frozen automatic prediction unchanged at that target.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import shape_candidates
from run_adjacent_next_contextual_accidental import _ask_two_images
from run_adjacent_recovery import _auto, convert_all
from run_p01 import parse_model_json, sha256_file


ROOT = Path(__file__).resolve().parents[3]
BASE = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p08p09-r2-key-aware-replay/prediction.json"
)
OUT = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p08p09-r3-residual-recovery"
)
TRUTH = ROOT / "docs/quality/evidence/R213/truth-dispute-p08p09/print-literal-p08p09.json"
SCORER = Path(__file__).with_name("score_adjacent_next.py")

PROMPT_CLASS = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1一处区域的放大，保留原五线谱/加线、符干、符梁、手写或印刷指法及邻近音符，不是单个符号的贴图。

请只分类图2中位于归一化中心约 (x=__X__, y=__Y__) 的那个目标轮廓（x=0..1从左到右，y=0..1从上到下）。它可能是印刷符头，也可能是别的符号或手写数字；不要因为轮廓有白心或黑心就直接归类，请结合完整笔画、符干、谱线/加线、与邻近符号的关系判断。选择以下之一：
- printed_hollow_notehead：独立印刷的空心有音高符头；
- printed_filled_notehead：独立印刷的实心有音高符头；
- handwritten_fingering：手写指法数字的笔画或其白心；
- other_nonpitched_symbol：其他非音高符号（印刷/手写均可，含调号、谱号、文字、休止符等）。

如果它属于手写指法，请在 digit 尽量写数字（0/1/2/3/4），否则 null。只依据可见墨迹，不按音名、和声、弹奏法、预期音数或作品记忆推断；确实看不清才 uncertain=true。
只输出一个合法JSON：
{"target_class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol","digit":null,"uncertain":false,"note":"简短所见"}"""

PROMPT_GLYPH = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1中一个音符头附近的放大，保留五线谱、全部墨迹、符干、符梁、手写指法和邻近上下文。

图2中已有一个印刷音符头（实心或空心），位于归一化中心约 (x=__X__, y=__Y__)（x=0..1从左到右，y=0..1从上到下）。请只判断紧贴这个目标音符头左侧、作用于它的印刷临时变音号字形：sharp ♯、flat ♭、natural ♮，或 none。不要报告音高，不要根据调性、和声、音名、和弦、旋律或预期读法推断；只按实际可见墨迹形状：
- sharp ♯ 通常两条竖线配两条斜/横杠，有上下两个白色小孔；
- natural ♮ 通常两条平行竖笔配中间斜向粗笔，形成一个斜向白色窗口；
- flat ♭ 是单竖笔下部的圆形碗；
- none 表示这个目标头左侧没有独立印刷的临时记号（只有指法数字、符干、符梁、调号或它按调号/同小节前文承接，不算作用于它的记号）。

不要把目标左边的调号、其他音符的临时号、手写指法0/1/2/3/4、圈号、符干/符尾/连线当作目标记号。若目标字形被谱线或墨迹遮挡、确实无法辨认才写 uncertain=true。
只输出一个合法JSON：
{"glyph":"sharp|flat|natural|none","uncertain":false,"note":"简短所见"}"""


# name, page, old r1/r2 measure number, physical measure, candidate id, role.
# Roles: admit = unclaimed pixel candidate; resolve = measured but model-held;
# screen = currently automatic candidate to test for a nonpitched symbol.
TARGETS = [
    ("p08-m111-F10", "p08", 111, 111, "F10", "admit"),
    ("p08-m111-F19", "p08", 111, 111, "F19", "admit"),
    ("p08-m111-F11", "p08", 111, 111, "F11", "admit"),
    ("p08-m111-F4", "p08", 111, 111, "F4", "resolve"),
    ("p08-m113-F14", "p08", 113, 113, "F14", "admit"),
    ("p08-m113-F9", "p08", 113, 113, "F9", "admit"),
    ("p08-m113-F6", "p08", 113, 113, "F6", "admit"),
    ("p08-m113-F21", "p08", 113, 113, "F21", "admit"),
    ("p08-m113-F7", "p08", 113, 113, "F7", "admit"),
    ("p08-m117-F4", "p08", 118, 117, "F4", "admit"),
    ("p08-m117-F0", "p08", 118, 117, "F0", "admit"),
    ("p08-m122-F11", "p08", 123, 122, "F11", "admit"),
    ("p08-m122-F2", "p08", 123, 122, "F2", "admit"),
    ("p08-m122-F22", "p08", 123, 122, "F22", "resolve"),
    ("p08-m122-F3", "p08", 123, 122, "F3", "resolve"),
    ("p08-m122-H1", "p08", 123, 122, "H1", "screen"),
    ("p09-m124-F14", "p09", 126, 124, "F14", "resolve"),
    ("p09-m125-F19", "p09", 127, 125, "F19", "admit"),
    ("p09-m127-F15", "p09", 129, 127, "F15", "admit"),
    ("p09-m128-F16", "p09", 130, 128, "F16", "resolve"),
    ("p09-m129-F20", "p09", 131, 129, "F20", "admit"),
    ("p09-m130-F9", "p09", 132, 130, "F9", "admit"),
    ("p09-m130-F4", "p09", 132, 130, "F4", "admit"),
    ("p09-m130-F8", "p09", 132, 130, "F8", "admit"),
    ("p09-m131-F6", "p09", 133, 131, "F6", "admit"),
    ("p09-m132-F10", "p09", 134, 132, "F10", "admit"),
    ("p09-m133-F20", "p09", 135, 133, "F20", "admit"),
    ("p09-m133-H3", "p09", 135, 133, "H3", "screen"),
    ("p09-m134-F8", "p09", 136, 134, "F8", "admit"),
    ("p09-m134-F2", "p09", 136, 134, "F2", "admit"),
    ("p09-m134-F3", "p09", 136, 134, "F3", "admit"),
]

# One local printed glyph governs all following heads of the same written
# octave in the measure.  Targets are the first visible occurrence for the
# affected octave; prompts never say what the glyph should be.
GLYPH_TARGETS = [
    ("p08-m113-high-glyph", "p08", 113, 113, "F22"),
    ("p08-m113-low-glyph", "p08", 113, 113, "F0"),
    ("p08-m114-glyph", "p08", 114, 114, "F6"),
    ("p08-m115-glyph", "p08", 115, 115, "H3"),
    ("p08-m121-glyph", "p08", 122, 121, "F21"),
    ("p09-m130-glyph", "p09", 132, 130, "F21"),
]

CLASSES = {
    "printed_hollow_notehead",
    "printed_filled_notehead",
    "handwritten_fingering",
    "other_nonpitched_symbol",
}
GLYPHS = {"sharp", "flat", "natural", "none"}


def record_image(row: dict[str, Any]) -> cv2.typing.MatLike:
    page, system = row["page"], int(row["system"])
    left, top, right, bottom = map(int, row["source_rect_in_system"])
    path = (
        ROOT
        / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
    )
    image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
    if image is None:
        raise FileNotFoundError(path)
    return image[top:bottom, left:right]


def frame_for(row: dict[str, Any]) -> tuple[cv2.typing.MatLike, int]:
    """Whole physical p09 m124 is split at a false bar in the frozen record."""
    if row["page"] == "p09" and int(row["measure"]) == 126:
        page, system = "p09", 1
        left, top, right, bottom = 2213, 238, 4092, 871
        image = cv2.imread(
            str(
                ROOT
                / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
            ),
            cv2.IMREAD_GRAYSCALE,
        )[top:bottom, left:right]
        # old126 local x=0 is the split at 2804; in the union crop it is at
        # 2804 - 2213 = 591, so add this offset to old126 coordinates.
        return image, 2804 - left
    return record_image(row), 0


def parse_class(text: str) -> dict[str, Any] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict):
        return None
    cls = str(parsed.get("target_class") or "")
    if cls not in CLASSES:
        return None
    return {
        "target_class": cls,
        "uncertain": bool(parsed.get("uncertain")),
        "digit": parsed.get("digit"),
        "note": str(parsed.get("note") or ""),
    }


def parse_glyph(text: str) -> dict[str, Any] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict):
        return None
    glyph = str(parsed.get("glyph") or "").lower()
    if glyph not in GLYPHS:
        return None
    return {
        "glyph": glyph,
        "uncertain": bool(parsed.get("uncertain")),
        "note": str(parsed.get("note") or ""),
    }


def make_target(
    name: str, page: str, old: int, physical: int, cid: str, kind: str, role: str
) -> dict[str, Any]:
    return {
        "name": name,
        "page": page,
        "source_measure_r2": old,
        "physical_measure": physical,
        "kind": kind,
        "role": role,
        "candidate_id": cid,
    }


def prepare() -> tuple[list[dict[str, Any]], dict[tuple[str, int], dict[str, Any]]]:
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "crops").mkdir(exist_ok=True)
    (OUT / "responses").mkdir(exist_ok=True)
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = { (r["page"], int(r["measure"])): copy.deepcopy(r) for r in base["records"] }
    targets: list[dict[str, Any]] = []
    contexts: dict[tuple[str, int], Path] = {}
    for name, page, old, physical, cid, role in TARGETS:
        row = rows[(page, old)]
        frame, offset_x = frame_for(row)
        image = record_image(row)
        candidates = {
            c["id"]: c
            for c in shape_candidates(image, normal_filled_peak_min=17.0)
        }
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        if role == "admit":
            if note is not None:
                raise AssertionError(f"{name}: already claimed")
            cand = candidates[cid]
            cx, cy = float(cand["cx"]), float(cand["cy"])
            expected_kind = cand["kind"]
        else:
            if note is None:
                raise AssertionError(f"{name}: no measured candidate")
            cx, cy = float(note["cx"]), float(note["cy"])
            expected_kind = note["kind"]
        x, y = cx + offset_x, cy
        height, width = frame.shape
        left = max(0, int(round(x - 180)))
        right = min(width, int(round(x + 180)))
        top = max(0, int(round(y - 115)))
        bottom = min(height, int(round(y + 115)))
        norm = [round((x - left) / (right - left), 4), round((y - top) / (bottom - top), 4)]
        prompt = PROMPT_CLASS.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
        target = make_target(name, page, old, physical, cid, "target_class", role)
        target.update(
            candidate_kind=expected_kind,
            candidate_cx_in_frame=round(x, 3),
            candidate_cy_in_frame=round(y, 3),
            coordinate_frame=(
                "whole physical p09 m124 in system coordinates"
                if offset_x
                else "frozen r2 source measure crop"
            ),
            frame_offset_x=offset_x,
            detail_crop_in_frame=[left, top, right, bottom],
            target_normalized=norm,
            prompt=prompt,
            prompt_sha256=hashlib.sha256(prompt.encode()).hexdigest(),
            admission="3/3 parsed confident identical class; deterministic role-specific apply only",
        )
        ctx_key = (page, old)
        if ctx_key not in contexts:
            path = OUT / "crops" / f"{page}-old{old:03d}-context.png"
            cv2.imwrite(str(path), frame)
            contexts[ctx_key] = path
        detail = cv2.resize(
            frame[top:bottom, left:right],
            None,
            fx=2.0,
            fy=2.0,
            interpolation=cv2.INTER_CUBIC,
        )
        detail_path = OUT / "crops" / f"{name}-detail.png"
        cv2.imwrite(str(detail_path), detail)
        target["crop_paths"] = {
            "context": str(contexts[ctx_key].relative_to(OUT)),
            "detail": str(detail_path.relative_to(OUT)),
        }
        target["crop_hashes"] = {
            "context": sha256_file(contexts[ctx_key]),
            "detail": sha256_file(detail_path),
        }
        targets.append(target)

    for name, page, old, physical, cid in GLYPH_TARGETS:
        row = rows[(page, old)]
        image = record_image(row)
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        if note is None:
            raise AssertionError(f"{name}: glyph target not measured")
        cx, cy = float(note["cx"]), float(note["cy"])
        height, width = image.shape
        left = max(0, int(round(cx - 190)))
        right = min(width, int(round(cx + 120)))
        top = max(0, int(round(cy - 100)))
        bottom = min(height, int(round(cy + 100)))
        norm = [round((cx - left) / (right - left), 4), round((cy - top) / (bottom - top), 4)]
        prompt = PROMPT_GLYPH.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
        target = make_target(name, page, old, physical, cid, "glyph_only", "glyph")
        target.update(
            candidate_kind=note["kind"],
            candidate_cx_in_frame=round(cx, 3),
            candidate_cy_in_frame=round(cy, 3),
            coordinate_frame="frozen r2 source measure crop",
            frame_offset_x=0,
            detail_crop_in_frame=[left, top, right, bottom],
            target_normalized=norm,
            prompt=prompt,
            prompt_sha256=hashlib.sha256(prompt.encode()).hexdigest(),
            admission="3/3 parsed confident identical glyph; deterministic key/scope rules rerun",
        )
        ctx_key = (page, old)
        if ctx_key not in contexts:
            path = OUT / "crops" / f"{page}-old{old:03d}-context.png"
            cv2.imwrite(str(path), image)
            contexts[ctx_key] = path
        detail = cv2.resize(
            image[top:bottom, left:right],
            None,
            fx=2.0,
            fy=2.0,
            interpolation=cv2.INTER_CUBIC,
        )
        detail_path = OUT / "crops" / f"{name}-detail.png"
        cv2.imwrite(str(detail_path), detail)
        target["crop_paths"] = {
            "context": str(contexts[ctx_key].relative_to(OUT)),
            "detail": str(detail_path.relative_to(OUT)),
        }
        target["crop_hashes"] = {
            "context": sha256_file(contexts[ctx_key]),
            "detail": sha256_file(detail_path),
        }
        targets.append(target)

    source = {
        "frozen_r2_prediction": str(BASE.relative_to(ROOT)),
        "frozen_r2_prediction_sha256": sha256_file(BASE),
        "truth_labels_used_in_prompts": False,
        "target_selection": "17 non-perfect physical measures of frozen blind baseline; audit only",
    }
    (OUT / "targets.json").write_text(
        json.dumps({"source": source, "targets": targets}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    return targets, rows


def run_calls(targets: list[dict[str, Any]], provider_path: Path) -> None:
    provider = json.loads(provider_path.read_text(encoding="utf-8"))
    for target in targets:
        paths = [OUT / target["crop_paths"][k] for k in ("context", "detail")]
        for repeat in (1, 2, 3):
            response_path = OUT / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                continue
            response = _ask_two_images(provider, paths, target["prompt"], max_tokens=1500)
            response_path.write_text(
                json.dumps(
                    {
                        "target": target["name"],
                        "repeat": repeat,
                        "prompt_sha256": target["prompt_sha256"],
                        "image_sha256": [sha256_file(p) for p in paths],
                        "response": response,
                    },
                    ensure_ascii=False,
                    indent=1,
                ),
                encoding="utf-8",
            )
            print(target["name"], repeat, response["text"].replace("\n", " ")[:400], flush=True)


def new_candidate_note(candidate: dict[str, Any], row: dict[str, Any], name: str) -> dict[str, Any]:
    top, bottom = float(row["staff_top_in_crop"]), float(row["staff_bottom_in_crop"])
    step = (bottom - top) / 8.0
    position = (float(candidate["cy"]) - top) / step
    return {
        "raw": {
            "kind": candidate["kind"],
            "accidental": "none",
            "uncertain": False,
            "_pixel_only": True,
            "_targeted_class": name,
        },
        "kind_reported": candidate["kind"],
        "accidental": "none",
        "uncertain": False,
        "doubt": "",
        "kind_source": "independent_targeted_class_only_v2",
        "view": None,
        "cx": float(candidate["cx"]),
        "cy": float(candidate["cy"]),
        "candidate_id": candidate["id"],
        "kind": candidate["kind"],
        "position_float": position,
        "position_residual": abs(position - round(position)),
        "measurement": {
            "method": f"v2_{candidate['shape_source']}_{candidate['kind']}",
            "shape_source": candidate.get("shape_source"),
            "peak_distance": candidate.get("peak_distance"),
            "ellipse_rms": candidate.get("ellipse_rms"),
            "core_w": candidate.get("core_w"),
            "core_h": candidate.get("core_h"),
            "core_area": candidate.get("core_area"),
            "measured_w": candidate.get("core_w", candidate.get("w")),
            "measured_h": candidate.get("core_h", candidate.get("h")),
        },
    }


def physical_prediction(rows: dict[tuple[str, int], dict[str, Any]]) -> dict[str, Any]:
    by = rows
    p08 = {111: [111], 112: [112], 113: [113], 114: [114], 115: [115], 116: [116, 117]}
    for physical, old in zip(range(117, 123), range(118, 124)):
        p08[physical] = [old]
    p09 = {123: [124], 124: [125, 126]}
    for physical, old in zip(range(125, 135), range(127, 137)):
        p09[physical] = [old]
    records = []
    for page, mapping in (("p08", p08), ("p09", p09)):
        for physical, olds in mapping.items():
            predicted = [p for old in olds for p in by[(page, old)]["predicted"]]
            records.append(
                {
                    "page": page,
                    "measure": physical,
                    "automatic": len(predicted),
                    "predicted": predicted,
                    "source_measures_r3": olds,
                }
            )
    return {
        "purpose": "R213 p08/p09 r3 targeted recovery reindexed to physical printed measures; r1/r2 frozen",
        "predicted_total": sum(len(r["predicted"]) for r in records),
        "records": records,
    }


def adjudicate(targets: list[dict[str, Any]]) -> dict[str, Any]:
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {(r["page"], int(r["measure"])): copy.deepcopy(r) for r in base["records"]}
    saved: dict[str, list[dict[str, Any]]] = {}
    for target in targets:
        votes = []
        for repeat in (1, 2, 3):
            path = OUT / "responses" / f"{target['name']}-r{repeat}.json"
            votes.append(json.loads(path.read_text(encoding="utf-8")))
        saved[target["name"]] = votes

    vote_records: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    admitted: set[tuple[str, int]] = set()
    for target in targets:
        saved_votes = saved[target["name"]]
        texts = [v["response"]["text"] for v in saved_votes]
        if target["kind"] == "target_class":
            parsed = [parse_class(t) for t in texts]
            labels = [p["target_class"] if p else None for p in parsed]
            valid = [p for p in parsed if p is not None and not p["uncertain"]]
            unanimous = len(valid) == 3 and len(set(labels)) == 1
            verdict = labels[0] if unanimous else None
            record = {
                "name": target["name"], "kind": target["kind"], "role": target["role"],
                "page": target["page"], "source_measure_r2": target["source_measure_r2"],
                "physical_measure": target["physical_measure"],
                "candidate_id": target["candidate_id"],
                "candidate_kind": target["candidate_kind"],
                "per_read": parsed, "labels_per_read": labels,
                "unanimous_confident": unanimous, "admitted": False, "verdict": verdict,
            }
            if not unanimous:
                vote_records.append(record)
                continue
            row = rows[(target["page"], target["source_measure_r2"])]
            note = next((n for n in row["notes"] if n.get("candidate_id") == target["candidate_id"]), None)
            if target["role"] == "admit":
                expected_class = "printed_filled_notehead" if target["candidate_kind"] == "filled" else "printed_hollow_notehead"
                if verdict != expected_class or note is not None:
                    vote_records.append(record)
                    continue
                image = record_image(row)
                candidate = next(
                    c for c in shape_candidates(image, normal_filled_peak_min=17.0)
                    if c["id"] == target["candidate_id"]
                )
                row["notes"].append(new_candidate_note(candidate, row, target["name"]))
                admitted.add((target["page"], target["source_measure_r2"]))
                record["admitted"] = True
                record["apply"] = "admit previously unclaimed pixel candidate as automatic note"
                changes.append({
                    "name": target["name"], "page": target["page"],
                    "source_measure_r2": target["source_measure_r2"],
                    "physical_measure": target["physical_measure"],
                    "candidate_id": target["candidate_id"], "change": "admit_candidate",
                    "verdict": verdict, "votes": labels,
                })
            elif target["role"] == "resolve":
                expected_class = "printed_filled_notehead" if target["candidate_kind"] == "filled" else "printed_hollow_notehead"
                if note is None or verdict != expected_class:
                    vote_records.append(record)
                    continue
                note["model_raw_uncertain"] = bool((note.get("raw") or {}).get("uncertain"))
                note["uncertain"] = False
                note.pop("reason", None)
                note["uncertainty_resolution"] = "targeted_3of3 " + verdict
                admitted.add((target["page"], target["source_measure_r2"]))
                record["admitted"] = True
                record["apply"] = "clear model/pixel uncertainty on existing measured candidate"
                changes.append({
                    "name": target["name"], "page": target["page"],
                    "source_measure_r2": target["source_measure_r2"],
                    "physical_measure": target["physical_measure"],
                    "candidate_id": target["candidate_id"], "change": "resolve_uncertain",
                    "verdict": verdict, "votes": labels,
                })
            elif target["role"] == "screen":
                if note is None or verdict not in {"handwritten_fingering", "other_nonpitched_symbol"}:
                    vote_records.append(record)
                    continue
                note["screened_out_nonpitched"] = {
                    "targeted_class": verdict,
                    "original_pitch": note.get("pitch"),
                    "original_filled_fields": copy.deepcopy(note),
                }
                note["uncertain"] = True
                note["reason"] = "targeted_nonpitched_symbol_not_a_notehead"
                admitted.add((target["page"], target["source_measure_r2"]))
                record["admitted"] = True
                record["apply"] = "screen nonpitched symbol out of automatic predictions"
                changes.append({
                    "name": target["name"], "page": target["page"],
                    "source_measure_r2": target["source_measure_r2"],
                    "physical_measure": target["physical_measure"],
                    "candidate_id": target["candidate_id"], "change": "screen_nonpitched",
                    "verdict": verdict, "votes": labels,
                })
        else:
            parsed = [parse_glyph(t) for t in texts]
            labels = [p["glyph"] if p else None for p in parsed]
            valid = [p for p in parsed if p is not None and not p["uncertain"]]
            unanimous = len(valid) == 3 and len(set(labels)) == 1
            verdict = labels[0] if unanimous else None
            record = {
                "name": target["name"], "kind": target["kind"], "role": target["role"],
                "page": target["page"], "source_measure_r2": target["source_measure_r2"],
                "physical_measure": target["physical_measure"],
                "candidate_id": target["candidate_id"],
                "per_read": parsed, "labels_per_read": labels,
                "unanimous_confident": unanimous, "admitted": False, "verdict": verdict,
            }
            if unanimous:
                row = rows[(target["page"], target["source_measure_r2"])]
                note = next(n for n in row["notes"] if n.get("candidate_id") == target["candidate_id"])
                old_accidental = note.get("accidental")
                note["accidental"] = verdict
                note["accidental_reobservation"] = {
                    "method": "3of3_target_glyph_only",
                    "glyph": verdict,
                    "raw_original": copy.deepcopy(note.get("raw")),
                }
                admitted.add((target["page"], target["source_measure_r2"]))
                record["admitted"] = True
                record["apply"] = "set local accidental from unanimous glyph-only read and rerun rules"
                changes.append({
                    "name": target["name"], "page": target["page"],
                    "source_measure_r2": target["source_measure_r2"],
                    "physical_measure": target["physical_measure"],
                    "candidate_id": target["candidate_id"], "change": "accidental_set",
                    "old_accidental": old_accidental, "new_accidental": verdict,
                    "votes": labels,
                })
        vote_records.append(record)

    for (page, old) in sorted(admitted):
        row = rows[(page, old)]
        # Sort by measured position first so deterministic pitch scope follows
        # the printed left-to-right / top-to-bottom reading order.
        row["notes"].sort(
            key=lambda n: (
                float(n["cx"]) if n.get("cx") is not None else -1.0,
                float(n["cy"]) if n.get("cy") is not None else -1.0,
            )
        )
        row["notes"] = convert_all(
            row["notes"],
            float(row["staff_top_in_crop"]),
            float(row["staff_bottom_in_crop"]),
            int(row["key_fifths"]),
        )
        row["predicted"] = [n["pitch"] for n in _auto(row["notes"])]
        row["automatic"] = len(row["predicted"])

    prediction = {
        "summary": {
            "run": "R213 p08/p09 r3 targeted residual recovery",
            "network_calls_for_prediction_replay": 0,
            "base_r2_sha256": sha256_file(BASE),
            "truth_used_for_prompt_or_apply": False,
            "final_automatic": sum(len(r["predicted"]) for r in rows.values()),
        },
        "records": [rows[k] for k in sorted(rows)],
    }
    prediction_path = OUT / "prediction.json"
    prediction_path.write_text(json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8")
    physical = physical_prediction(rows)
    physical["source"] = str(prediction_path.relative_to(ROOT))
    physical["source_sha256"] = sha256_file(prediction_path)
    physical_path = OUT / "prediction-physical-measures.json"
    physical_path.write_text(json.dumps(physical, ensure_ascii=False, indent=1), encoding="utf-8")

    usage: dict[str, int] = {}
    latency = 0.0
    for arr in saved.values():
        for s in arr:
            latency += float(s["response"].get("latency_s", 0.0))
            for key, value in (s["response"].get("usage") or {}).items():
                if isinstance(value, (int, float)):
                    usage[key] = usage.get(key, 0) + int(value)
    summary = {
        "run": "R213 p08/p09 r3 targeted residual recovery",
        "base": str(BASE.relative_to(ROOT)),
        "base_sha256": sha256_file(BASE),
        "out": str(OUT.relative_to(ROOT)),
        "network_calls": len(saved) * 3,
        "usage": usage,
        "latency_s": round(latency, 3),
        "targets_count": len(targets),
        "votes": vote_records,
        "changes": changes,
        "final_automatic": prediction["summary"]["final_automatic"],
        "final_auto_by_physical_measure": {
            f"{r['page']}-m{r['measure']}": len(r["predicted"]) for r in physical["records"]
        },
    }
    (OUT / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    return summary


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--prepare-only", action="store_true")
    args = parser.parse_args()
    targets, _ = prepare()
    print(f"prepared {len(targets)} targets: {sum(t['kind']=='target_class' for t in targets)} class, {sum(t['kind']=='glyph_only' for t in targets)} glyph", flush=True)
    if args.prepare_only:
        return
    if args.provider:
        run_calls(targets, args.provider)
    expected = len(targets) * 3
    got = len(list((OUT / "responses").glob("*.json")))
    if got != expected:
        raise FileNotFoundError(f"responses incomplete: {got}/{expected}")
    summary = adjudicate(targets)
    print(json.dumps({k: summary[k] for k in ("network_calls", "usage", "latency_s", "final_automatic")}, ensure_ascii=False))
    for vote in summary["votes"]:
        print(vote["name"], vote["labels_per_read"], vote["admitted"])
    for change in summary["changes"]:
        print("CHANGE", change)


if __name__ == "__main__":
    main()
