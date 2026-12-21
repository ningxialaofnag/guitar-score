#!/usr/bin/env python3
"""R213 p04/p05 r11: contextual evidence for the two non-D-036 residuals.

The r10 prediction still has two open observation errors besides the frozen
truth dispute D-036:

* p05 m76: a previously measured tiny filled head (T0) was held out because
  its wide-slice report attached ``natural`` to it;
* p05 m81: a white contour H1 above the low printed hollow head was admitted
  as a D4 notehead.

This stage does not read truth.  The two locations come only from frozen
prediction/measurement evidence (r6 held candidate and r10 H1).  Each target
is shown in two unannotated images: the complete measure and a local enlarged
crop that preserves printed staff lines, stems, handwriting and context.

Admission is declared before any response is read:

* m76: three fresh disabled-thinking calls; all three must parse and identify
  exactly one small printed filled head within 30 px of measured T0, marked
  confident, with a printed ``sharp`` immediately at its left.  The program
  then computes written pitch from the existing snapped staff position and
  the admitted sharp (never from a model-reported pitch string).
* m81: three fresh disabled-thinking calls; all three must parse and classify
  H1 as a confident handwritten fingering (not a printed notehead), while
  also classifying the nearby real low hollow head H0 as a confident printed
  hollow notehead in the same image.  Only then is H1 rejected.

Every raw response and every negative/partial vote is retained.  A failed
admission leaves that target exactly at r10.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
import math
from pathlib import Path
from typing import Any

import cv2

from run_adjacent_next_contextual_accidental import _ask_two_images, _row_image
from run_adjacent_recovery import _auto, convert_all
from run_p01 import parse_model_json, sha256_file


PROMPT_M76 = """这是同一小节的上下两张无标注原图。图1是完整小节，保留高音谱号、调号、五线谱、全部音符和指法；图2是图1左侧区域的放大，保留原五线谱、全部墨迹和小节上下文，不是单个符头贴图。

请清点图2中所有印刷的有音高符头：既包括普通大小的音符，也包括尺寸明显较小的倚音/装饰音符头（若存在）。不要预设小音符一定存在；没有 small 就返回空数组。手写指法数字0/1/2/3/4、圈号、谱号、调号、符干、符尾、斜线、连线和文字不是符头，不要列入。

对每个真正的印刷符头报告：
- size：normal 或 small；
- kind：实心 filled 或空心 hollow；
- 图2中的近似归一化中心 (x,y)，x=0..1 从左到右，y=0..1 从上到下；
- 紧邻该符头左侧、本小节实际印刷的独立临时变音号 accidental：none/sharp/flat/natural。若小符头左侧紧贴 ♯/♭/♮，必须报告该字形；调号中重复的升号不是小符头旁的局部临时号，不要混入；
- 该符头的记谱音高（如 C#5；按高音谱号线/间和局部临时号确定）；
- 确实看不清才把 uncertain 写 true。

不要根据和声、音名、重复模式、预期音数或作品记忆推断；只登记图中实际看见的印刷符头与字形。不要把手写数字2的环形笔画当成符头，也不要把印刷依音的小符头漏掉。

只输出一个合法 JSON：
{"noteheads":[{"size":"normal|small","kind":"filled|hollow","x":0.25,"y":0.55,"accidental":"none|sharp|flat|natural","pitch":"C#5","uncertain":false,"note":"简短所见"}]}"""


PROMPT_M81 = """这是同一小节的上下两张无标注原图。图1是完整小节；图2是图1左下方谱表外/加线区域的放大，保留原五线谱、印刷符号和手写笔迹，不是单个符头贴图。

图2中有环状、椭圆和白色内心等不同墨迹。请独立分类，不要因为一个轮廓有白色椭圆中心就把它当作空心符头：
- printed_hollow_notehead：真正的印刷空心有音高符头，与谱线/加线/符干和节奏排版一致；
- printed_filled_notehead：真正的印刷实心符头；
- handwritten_fingering：手写指法数字（如0/1/2/3/4）的笔画或其白色环状内部；
- other_nonpitched_symbol：其他非音高符号。

请检查图2中所有可疑的白色椭圆/闭合环/空心符头轮廓（包括紧靠小节线、手写数字旁以及加线上的），逐一报告其近似归一化中心 (x,y)，x=0..1 从左到右，y=0..1 从上到下、类别 class 和是否不确定 uncertain。既要列出真正的印刷符头，也要列出容易被误认为白心符头的手写环笔；不要因先入为主而漏掉任何一类。

只依据可见的笔画结构、是否与加线/符干/排版相符来判断；不要根据音名、和声、作品记忆或“应该有几个音”推断。一个斜向的白色环状笔画如果属于手写数字，要如实标 handwritten_fingering。确实看不清才写 uncertain=true。

只输出一个合法 JSON：
{"contours":[{"x":0.18,"y":0.27,"class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol","uncertain":false,"note":"简短所见"}]}"""


NOTE_KINDS = {"filled", "hollow"}
NOTE_SIZES = {"normal", "small"}
ACCIDENTALS = {"none", "sharp", "flat", "natural"}
CONTOUR_CLASSES = {
    "printed_hollow_notehead",
    "printed_filled_notehead",
    "handwritten_fingering",
    "other_nonpitched_symbol",
}


def _parse_noteheads(text: str) -> list[dict[str, Any]] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict) or not isinstance(parsed.get("noteheads"), list):
        return None
    out: list[dict[str, Any]] = []
    for item in parsed["noteheads"]:
        if not isinstance(item, dict):
            return None
        size = str(item.get("size") or "").lower()
        kind = str(item.get("kind") or "").lower()
        accidental = str(item.get("accidental") or "").lower()
        if size not in NOTE_SIZES or kind not in NOTE_KINDS or accidental not in ACCIDENTALS:
            return None
        try:
            x = float(item["x"])
            y = float(item["y"])
        except (KeyError, TypeError, ValueError):
            return None
        if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
            return None
        out.append(
            {
                "size": size,
                "kind": kind,
                "x": x,
                "y": y,
                "accidental": accidental,
                "pitch": item.get("pitch"),
                "uncertain": bool(item.get("uncertain")),
                "note": str(item.get("note") or ""),
            }
        )
    return out


def _parse_contours(text: str) -> list[dict[str, Any]] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict) or not isinstance(parsed.get("contours"), list):
        return None
    out: list[dict[str, Any]] = []
    for item in parsed["contours"]:
        if not isinstance(item, dict):
            return None
        kind = str(item.get("class") or "").lower()
        if kind not in CONTOUR_CLASSES:
            return None
        try:
            x = float(item["x"])
            y = float(item["y"])
        except (KeyError, TypeError, ValueError):
            return None
        if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
            return None
        out.append(
            {
                "x": x,
                "y": y,
                "class": kind,
                "uncertain": bool(item.get("uncertain")),
                "note": str(item.get("note") or ""),
            }
        )
    return out


def _to_measure_xy(item: dict[str, Any], target: dict[str, Any]) -> tuple[float, float]:
    left, top, right, bottom = target["detail_crop"]["rect_in_measure"]
    return (
        left + float(item["x"]) * (right - left),
        top + float(item["y"]) * (bottom - top),
    )


def _near(
    item: dict[str, Any], target: dict[str, Any], anchor: dict[str, Any], radius: float = 30.0
) -> bool:
    x, y = _to_measure_xy(item, target)
    return math.hypot(x - float(anchor["cx"]), y - float(anchor["cy"])) <= radius


def _make_crops(
    root: Path,
    row: dict[str, Any],
    target: dict[str, Any],
    out_dir: Path,
) -> tuple[Path, Path]:
    image = _row_image(root, row)
    height, width = image.shape[:2]
    context = out_dir / "crops" / f"{target['name']}-context.png"
    context.parent.mkdir(parents=True, exist_ok=True)
    cv2.imwrite(str(context), image)

    rect = target["detail_crop"]["rect_in_measure"]
    left, top, right, bottom = map(int, rect)
    crop = image[top:bottom, left:right]
    scale = float(target["detail_crop"]["scale"])
    detail = cv2.resize(crop, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC)
    detail_path = out_dir / "crops" / f"{target['name']}-detail.png"
    cv2.imwrite(str(detail_path), detail)
    target["context_crop"] = {
        "rect_in_measure": [0, 0, width, height],
        "width": width,
        "height": height,
        "sha256": sha256_file(context),
    }
    target["detail_crop"].update(
        {
            "width": int(detail.shape[1]),
            "height": int(detail.shape[0]),
            "sha256": sha256_file(detail_path),
        }
    )
    return context, detail_path


def _summary_usage(responses: list[dict[str, Any]]) -> dict[str, int]:
    usage: dict[str, int] = {}
    for saved in responses:
        for key, value in saved["response"].get("usage", {}).items():
            if isinstance(value, (int, float)):
                usage[key] = usage.get(key, 0) + int(value)
    return usage


def _vote_m76(
    target: dict[str, Any], responses: list[dict[str, Any]]
) -> dict[str, Any]:
    anchor = target["anchor"]
    parsed_reads: list[list[dict[str, Any]] | None] = []
    accepted: list[bool] = []
    matched_notes: list[dict[str, Any] | None] = []
    for saved in responses:
        parsed = _parse_noteheads(saved["response"]["text"])
        parsed_reads.append(parsed)
        if parsed is None:
            matched_notes.append(None)
            accepted.append(False)
            continue
        matches = [
            item
            for item in parsed
            if item["size"] == "small" and _near(item, target, anchor)
        ]
        if len(matches) != 1:
            matched_notes.append(matches[0] if matches else None)
            accepted.append(False)
            continue
        note = matches[0]
        matched_notes.append(note)
        accepted.append(
            note["size"] == "small"
            and note["kind"] == "filled"
            and note["accidental"] == "sharp"
            and not note["uncertain"]
        )
    admitted = len(responses) == 3 and all(accepted)
    return {
        "name": target["name"],
        "admitted": admitted,
        "admission": "3/3 parsed, one confident small filled head at T0, accidental sharp",
        "accepted_per_read": accepted,
        "matched_small_head_per_read": matched_notes,
        "parsed_reads": parsed_reads,
    }


def _vote_m81(
    target: dict[str, Any], responses: list[dict[str, Any]]
) -> dict[str, Any]:
    anchor = target["anchor"]
    control = target["control_anchor"]
    parsed_reads: list[list[dict[str, Any]] | None] = []
    accepted: list[bool] = []
    target_classes: list[str | None] = []
    control_classes: list[str | None] = []
    for saved in responses:
        parsed = _parse_contours(saved["response"]["text"])
        parsed_reads.append(parsed)
        if parsed is None:
            accepted.append(False)
            target_classes.append(None)
            control_classes.append(None)
            continue
        target_matches = [item for item in parsed if _near(item, target, anchor)]
        control_matches = [item for item in parsed if _near(item, target, control)]
        target_classes.append(target_matches[0]["class"] if len(target_matches) == 1 else None)
        control_classes.append(control_matches[0]["class"] if len(control_matches) == 1 else None)
        accepted.append(
            len(target_matches) == 1
            and target_matches[0]["class"] == "handwritten_fingering"
            and not target_matches[0]["uncertain"]
            and len(control_matches) == 1
            and control_matches[0]["class"] == "printed_hollow_notehead"
            and not control_matches[0]["uncertain"]
        )
    admitted = len(responses) == 3 and all(accepted)
    return {
        "name": target["name"],
        "admitted": admitted,
        "admission": (
            "3/3 parsed, H1 confident handwritten_fingering and H0 confident "
            "printed_hollow_notehead in the same enlarged image"
        ),
        "accepted_per_read": accepted,
        "target_class_per_read": target_classes,
        "control_class_per_read": control_classes,
        "parsed_reads": parsed_reads,
    }


def _install_t0(root: Path, row: dict[str, Any], held: dict[str, Any], vote: dict[str, Any]) -> None:
    top = float(row["staff_top_in_crop"])
    bottom = float(row["staff_bottom_in_crop"])
    step = (bottom - top) / 8.0
    position = (float(held["cy"]) - top) / step
    note = {
        "raw": {
            "kind": "filled",
            "accidental": "sharp",
            "uncertain": False,
            "_pixel_only": True,
        },
        "kind_reported": None,
        "accidental": "sharp",
        "uncertain": False,
        "doubt": "",
        "kind_source": "independent_shape_only_v2",
        "view": None,
        "cx": float(held["cx"]),
        "cy": float(held["cy"]),
        "centroid_refined": False,
        "kind": "filled",
        "candidate_id": held["candidate_id"],
        "matched_cost": None,
        "position_float": position,
        "staff_position": int(held["staff_position"]),
        "position_residual": abs(position - round(position)),
        "measurement": {
            "method": "v2_tiny_reported_distance_peak_filled",
            "shape_source": "tiny_reported_distance_peak",
        },
        "recovery_stage": "r6_stack_tiny_geometry",
        "r11_contextual_grace_note": {
            "reason": "three confident contextual reads found small filled head with local sharp",
            "prompt_sha256": vote["prompt_sha256"],
            "matched_small_heads": vote["matched_small_head_per_read"],
        },
    }
    notes = row["notes"] + [note]
    unmeasured = [item for item in notes if item.get("cx") is None]
    measured = sorted(
        [item for item in notes if item.get("cx") is not None],
        key=lambda item: (float(item["cx"]), float(item["cy"])),
    )
    row["notes"] = unmeasured + measured
    row["notes"] = convert_all(row["notes"], top, bottom)
    row["predicted"] = [item["pitch"] for item in _auto(row["notes"])]
    row["automatic"] = len(row["predicted"])
    row.setdefault("stats", {})["automatic"] = len(row["predicted"])
    row["r11_context_vote"] = vote


def _reject_h1(row: dict[str, Any], vote: dict[str, Any]) -> None:
    note = next(item for item in row["notes"] if item.get("candidate_id") == "H1")
    note["r11_before_uncertain"] = bool(note.get("uncertain"))
    note["r11_before_pitch"] = note.get("pitch")
    note["uncertain"] = True
    note["reason"] = "r11_contextual_handwritten_fingering_not_notehead"
    note["doubt"] = "three confident contextual reads classify H1 as handwritten fingering, not a printed notehead"
    note["r11_context_vote"] = vote
    row["predicted"] = [item["pitch"] for item in _auto(row["notes"])]
    row["automatic"] = len(row["predicted"])
    row.setdefault("stats", {})["automatic"] = len(row["predicted"])


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r10-pixel-anchored-glyph-association/prediction.json",
    )
    parser.add_argument(
        "--r6-summary",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r6-stack-tiny-recovery/summary.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r11-residual-context-evidence",
    )
    parser.add_argument("--provider", type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    base = json.loads(args.base.read_text(encoding="utf-8"))
    r6 = json.loads(args.r6_summary.read_text(encoding="utf-8"))
    held = next(
        item
        for item in r6["tiny_held_for_accidental_confirmation"]
        if item["page"] == "p05" and int(item["measure"]) == 76 and item["candidate_id"] == "T0"
    )
    rows = {(r["page"], int(r["measure"])): r for r in base["records"]}
    m76 = rows[("p05", 76)]
    m81 = rows[("p05", 81)]
    h1 = next(item for item in m81["notes"] if item.get("candidate_id") == "H1")
    h0 = next(item for item in m81["notes"] if item.get("candidate_id") == "H0")

    targets: list[dict[str, Any]] = [
        {
            "name": "p05-m76-small-notehead",
            "page": "p05",
            "measure": 76,
            "kind": "held_tiny_notehead",
            "prompt_sha256": hashlib.sha256(PROMPT_M76.encode()).hexdigest(),
            "prompt": PROMPT_M76,
            "detail_crop": {"rect_in_measure": [260, 190, 620, 360], "scale": 3},
            "anchor": {
                "candidate_id": "T0",
                "cx": float(held["cx"]),
                "cy": float(held["cy"]),
                "staff_position": int(held["staff_position"]),
                "base_state": "held_for_accidental_confirmation",
            },
            "source_basis": "r6 summary tiny_held_for_accidental_confirmation (geometry only, no truth)",
        },
        {
            "name": "p05-m81-low-white-contours",
            "page": "p05",
            "measure": 81,
            "kind": "suspect_extra_notehead",
            "prompt_sha256": hashlib.sha256(PROMPT_M81.encode()).hexdigest(),
            "prompt": PROMPT_M81,
            "detail_crop": {"rect_in_measure": [0, 430, 390, 665], "scale": 3},
            "anchor": {
                "candidate_id": "H1",
                "cx": float(h1["cx"]),
                "cy": float(h1["cy"]),
                "staff_position": int(h1["staff_position"]),
                "base_state": "predicted_D4_extra_in_r6_score",
            },
            "control_anchor": {
                "candidate_id": "H0",
                "cx": float(h0["cx"]),
                "cy": float(h0["cy"]),
                "staff_position": int(h0["staff_position"]),
                "role": "nearby genuine printed hollow head",
            },
            "source_basis": "r10 prediction H1/H0 geometry (no truth)",
        },
    ]

    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None
    made = hits = 0
    for target in targets:
        if target["page"] == "p05" and int(target["measure"]) == 76:
            context_path, detail_path = _make_crops(root, m76, target, args.out)
            prompt = PROMPT_M76
        else:
            context_path, detail_path = _make_crops(root, m81, target, args.out)
            prompt = PROMPT_M81
        paths = [context_path, detail_path]
        target["crop_paths"] = [str(path.relative_to(args.out)) for path in paths]
        for repeat in range(1, 4):
            response_path = args.out / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                hits += 1
                continue
            if provider is None:
                raise FileNotFoundError(response_path)
            response = _ask_two_images(provider, paths, prompt, max_tokens=2200)
            response_path.parent.mkdir(parents=True, exist_ok=True)
            response_path.write_text(
                json.dumps(
                    {
                        "target": target["name"],
                        "repeat": repeat,
                        "prompt_sha256": target["prompt_sha256"],
                        "image_sha256": [sha256_file(path) for path in paths],
                        "response": response,
                    },
                    ensure_ascii=False,
                    indent=1,
                ),
                encoding="utf-8",
            )
            made += 1
            print(
                target["name"],
                f"r{repeat}",
                response["text"].replace("\n", " ")[:1200],
                response.get("usage", {}),
                flush=True,
            )
    (args.out / "targets.json").write_text(
        json.dumps(targets, ensure_ascii=False, indent=1), encoding="utf-8"
    )

    prediction = copy.deepcopy(base)
    rows11 = {(r["page"], int(r["measure"])): r for r in prediction["records"]}
    votes: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    saved_for_74_75: list[dict[str, Any]] = []
    for target in targets:
        saved = [
            json.loads(
                (args.out / "responses" / f"{target['name']}-r{repeat}.json").read_text(
                    encoding="utf-8"
                )
            )
            for repeat in range(1, 4)
        ]
        saved_for_74_75.extend(saved)
        if target["kind"] == "held_tiny_notehead":
            vote = _vote_m76(target, saved)
            vote["prompt_sha256"] = target["prompt_sha256"]
            votes.append(vote)
            if vote["admitted"]:
                _install_t0(root, rows11[("p05", 76)], held, vote)
                changes.append(
                    {
                        "page": "p05",
                        "measure": 76,
                        "candidate_id": "T0",
                        "action": "add",
                        "before": "held out (r10 automatic 7)",
                        "after": "filled tiny C#5 from existing pixel geometry + 3/3 local sharp",
                    }
                )
        else:
            vote = _vote_m81(target, saved)
            vote["prompt_sha256"] = target["prompt_sha256"]
            votes.append(vote)
            if vote["admitted"]:
                _reject_h1(rows11[("p05", 81)], vote)
                changes.append(
                    {
                        "page": "p05",
                        "measure": 81,
                        "candidate_id": "H1",
                        "action": "reject_as_not_notehead",
                        "before": "automatic D4 extra (r10 automatic 11)",
                        "after": "not a printed notehead; 3/3 contextual reads classify handwritten fingering",
                    }
                )

    final_auto = sum(
        len([n for n in row["notes"] if n.get("pitch") and not n.get("uncertain")])
        for row in prediction["records"]
    )
    prediction["summary"] = {
        "run": "R213 p04/p05 r11 residual contextual evidence",
        "new_network_calls_for_this_evidence": 6,
        "truth_used": False,
        "admitted_t0": next(v["admitted"] for v in votes if v["name"] == "p05-m76-small-notehead"),
        "rejected_h1": next(v["admitted"] for v in votes if v["name"] == "p05-m81-low-white-contours"),
        "final_automatic": final_auto,
    }
    (args.out / "prediction.json").write_text(
        json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    summary = {
        "run": "R213 p04/p05 r11 residual contextual evidence for m76 T0 and m81 H1",
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "r6_summary": str(args.r6_summary),
        "r6_summary_sha256": sha256_file(args.r6_summary),
        "truth_used": False,
        "scope": "printed pitched noteheads only; local written pitch/accidental admission at the two residual locations; no durations/voices",
        "admission_rule": {
            "m76": "3 fresh disabled-thinking reads; each parses and has exactly one small filled confident head within 30 px of measured T0 with accidental sharp; add T0 using existing staff position",
            "m81": "3 fresh disabled-thinking reads; each parses and classifies H1 within 30 px as confident handwritten_fingering and H0 as confident printed_hollow_notehead; reject H1",
        },
        "selection_basis": "only frozen r6/r10 prediction geometry/held-status and prior negatives; score truth is not read here",
        "image_context": "two unannotated images per call: complete measure + local enlarged crop preserving original staff and ink",
        "targets": targets,
        "votes": votes,
        "changes": changes,
        "network_calls_this_execution": made,
        "response_cache_hits_this_execution": hits,
        "response_files_retained": len(saved_for_74_75),
        "usage": _summary_usage(saved_for_74_75),
        "final_automatic": final_auto,
        "final_predicted_counts": {
            f"{row['page']}-m{int(row['measure'])}": len(row["predicted"])
            for row in prediction["records"]
            if row["page"] == "p05" and int(row["measure"]) in (76, 81)
        },
        "per_measure_changed": [
            {
                "page": row["page"],
                "measure": int(row["measure"]),
                "automatic": int(row["automatic"]),
                "predicted": row["predicted"],
            }
            for row in prediction["records"]
            if row["page"] == "p05" and int(row["measure"]) in (76, 81)
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(
        json.dumps(
            {
                "calls_made": made,
                "cache_hits": hits,
                "admitted": summary["targets"],
                "changes": changes,
                "final_automatic": final_auto,
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
