#!/usr/bin/env python3
"""R213 p04/p05 r12: shape-only adjudication after the r11 context pass.

r11 confirmed a small printed filled head at measured T0 (3/3) but all three
reads called its local accidental ``natural`` instead of the ``sharp`` the
predeclared rule required.  Its m81 pass called H1 ``handwritten_fingering``
3/3, but the deliberately strict positive-control rule rejected that pass
because one of three reads also misclassified the nearby genuine hollow H0.

This follow-up uses new, narrowly scoped prompts on the same frozen crops:

* m76: ignore pitch and all neighbouring marks; identify only the printed
  accidental immediately left of the already-confirmed small head.  Admit the
  glyph only when all three fresh disabled-thinking reads parse, are
  confident and agree on one of sharp/flat/natural/none.  The program then
  computes pitch from measured staff position plus the admitted glyph.
* m81: inspect only the top-left slanted white ring at H1's recorded location;
  classify it as printed head versus handwriting/other.  Reject H1 only when
  all three fresh disabled-thinking reads are confident and none calls it a
  printed notehead.

No truth is loaded and no crop/label is selected from truth.  The r11 crops
and responses remain unchanged.  A failed or dissenting vote leaves r10/r11
exactly as it was.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from pathlib import Path
from typing import Any

from run_adjacent_next_contextual_accidental import _ask_two_images
from run_adjacent_next_residual_context import (
    _reject_h1,
    _summary_usage,
)
from run_adjacent_recovery import _auto, convert_all
from run_p01 import parse_model_json, sha256_file


PROMPT_M76_SHAPE = """这是同一小节的上下两张无标注原图。图1是完整小节；图2是图1开头/装饰音区域的放大，保留原五线谱、全部墨迹、符干、手写指法和小节上下文。

图2中有一个小号实心音符头，位于画面中部偏左、约归一化 (x=0.28,y=0.50)，右上方有向上符干和斜线，左下方有手写数字2。请只判断紧贴这个小号符头左侧的独立印刷临时变音号字形：sharp ♯、flat ♭、natural ♮，或 none。不要报告音高，不要根据调性、和声、音名、和弦或预期旋律推断；只看实际可见的墨迹拓扑：
- sharp ♯ 通常由两条竖线、两条横杠构成，可见上下两个白色小孔；
- natural ♮ 通常形成中间一个斜向白色窗口；
- flat ♭ 是下部的单个圆形碗；
- none 表示该小符头左侧没有作用于它的印刷临时记号。

目标只是这个小符头左侧的独立符号。不要把它上方的符干/符尾/斜线、下方手写数字2、更左侧的调号升号或普通指法笔画当成目标。如果目标字形被谱线遮挡，确实无法辨认再写 uncertain=true。

只输出一个合法 JSON：
{"glyph":"sharp|flat|natural|none","uncertain":false,"note":"简短所见"}"""

PROMPT_M81_TARGET = """这是同一小节的上下两张无标注原图。图1是完整小节；图2是图1左下低位加线区域的放大，保留原五线谱、印刷符号和手写笔迹。

请只判断图2左上部一个指定的斜向白色椭圆环：它的近似归一化中心为 (x=0.19,y=0.20)，紧靠小节线和大写横线下方，位于另一枚低处空心符头的上方。它可能是印刷空心符头，也可能只是手写指法数字的一段环形笔画。请结合完整笔画、符干、加线及它与手写数字的关系判断，不要因为内部是白色就认定符头。

把该指定轮廓分到以下一类：
- printed_hollow_notehead：独立印刷的空心有音高符头；
- printed_filled_notehead：独立印刷的实心有音高符头；
- handwritten_fingering：手写指法数字的笔画或环状内部；
- other_nonpitched_symbol：其它非音高符号。

若它是手写指法，请尽量写数字 digit（0/1/2/3/4），否则 null。不要按音名、和声、预期音数或作品记忆推断；确实看不清才 uncertain=true。

只输出一个合法 JSON：
{"target_class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol","digit":null,"uncertain":false,"note":"简短所见"}"""


SHAPE_LABELS = {"sharp", "flat", "natural", "none"}
NON_NOTEHEAD_CLASSES = {"handwritten_fingering", "other_nonpitched_symbol"}


def _parse_shape(text: str) -> dict[str, Any] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict):
        return None
    glyph = str(parsed.get("glyph") or "").lower()
    if glyph not in SHAPE_LABELS:
        return None
    return {
        "glyph": glyph,
        "uncertain": bool(parsed.get("uncertain")),
        "note": str(parsed.get("note") or ""),
    }


def _parse_target(text: str) -> dict[str, Any] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict):
        return None
    value = str(parsed.get("target_class") or "").lower()
    if value not in {
        "printed_hollow_notehead",
        "printed_filled_notehead",
        "handwritten_fingering",
        "other_nonpitched_symbol",
    }:
        return None
    digit = parsed.get("digit")
    return {
        "target_class": value,
        "digit": None if digit is None else str(digit),
        "uncertain": bool(parsed.get("uncertain")),
        "note": str(parsed.get("note") or ""),
    }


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
        "--r11",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r11-residual-context-evidence",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r12-residual-adjudication",
    )
    parser.add_argument("--provider", type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    base = json.loads(args.base.read_text(encoding="utf-8"))
    r6 = json.loads(args.r6_summary.read_text(encoding="utf-8"))
    r11_targets = json.loads((args.r11 / "targets.json").read_text(encoding="utf-8"))
    r11_by_name = {item["name"]: item for item in r11_targets}
    held = next(
        item
        for item in r6["tiny_held_for_accidental_confirmation"]
        if item["page"] == "p05" and int(item["measure"]) == 76 and item["candidate_id"] == "T0"
    )
    rows = {(r["page"], int(r["measure"])): r for r in base["records"]}
    h1 = next(item for item in rows[("p05", 81)]["notes"] if item.get("candidate_id") == "H1")

    targets: list[dict[str, Any]] = [
        {
            "name": "p05-m76-accidental-shape",
            "page": "p05",
            "measure": 76,
            "kind": "glyph_shape_only",
            "prompt": PROMPT_M76_SHAPE,
            "prompt_sha256": hashlib.sha256(PROMPT_M76_SHAPE.encode()).hexdigest(),
            "target_source": "r6 measured T0 and r11 3/3 small-head confirmation",
            "anchor": {
                "candidate_id": "T0",
                "cx": float(held["cx"]),
                "cy": float(held["cy"]),
                "staff_position": int(held["staff_position"]),
            },
            "crop_source": r11_by_name["p05-m76-small-notehead"]["crop_paths"],
            "admission": "3/3 parse, confident, same glyph among sharp/flat/natural/none; compute pitch from measured staff position + glyph",
        },
        {
            "name": "p05-m81-h1-class",
            "page": "p05",
            "measure": 81,
            "kind": "targeted_contour_class_only",
            "prompt": PROMPT_M81_TARGET,
            "prompt_sha256": hashlib.sha256(PROMPT_M81_TARGET.encode()).hexdigest(),
            "target_source": "r10 measured H1",
            "anchor": {
                "candidate_id": "H1",
                "cx": float(h1["cx"]),
                "cy": float(h1["cy"]),
                "staff_position": int(h1["staff_position"]),
            },
            "crop_source": r11_by_name["p05-m81-low-white-contours"]["crop_paths"],
            "admission": "3/3 parse, confident, all three classify H1 as handwritten_fingering or other_nonpitched_symbol; otherwise no change",
        },
    ]

    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None
    made = hits = 0
    for target in targets:
        paths = [args.r11 / item for item in target["crop_source"]]
        prompt = target["prompt"]
        for repeat in range(1, 4):
            response_path = args.out / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                hits += 1
                continue
            if provider is None:
                raise FileNotFoundError(response_path)
            response = _ask_two_images(provider, paths, prompt, max_tokens=1400)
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

    saved_by_name: dict[str, list[dict[str, Any]]] = {}
    for target in targets:
        saved_by_name[target["name"]] = [
            json.loads(
                (args.out / "responses" / f"{target['name']}-r{repeat}.json").read_text(
                    encoding="utf-8"
                )
            )
            for repeat in range(1, 4)
        ]

    shape_saved = saved_by_name["p05-m76-accidental-shape"]
    shape_reads = [_parse_shape(item["response"]["text"]) for item in shape_saved]
    shape_glyphs = [item["glyph"] if item else None for item in shape_reads]
    shape_admitted = (
        len(shape_reads) == 3
        and all(item is not None and not item["uncertain"] for item in shape_reads)
        and len(set(shape_glyphs)) == 1
    )
    admitted_glyph = shape_glyphs[0] if shape_admitted else None

    target_saved = saved_by_name["p05-m81-h1-class"]
    target_reads = [_parse_target(item["response"]["text"]) for item in target_saved]
    target_classes = [item["target_class"] if item else None for item in target_reads]
    h1_rejected = (
        len(target_reads) == 3
        and all(
            item is not None
            and not item["uncertain"]
            and item["target_class"] in NON_NOTEHEAD_CLASSES
            for item in target_reads
        )
    )

    prediction = copy.deepcopy(base)
    rows12 = {(r["page"], int(r["measure"])): r for r in prediction["records"]}
    votes: list[dict[str, Any]] = [
        {
            "name": "p05-m76-accidental-shape",
            "admitted": shape_admitted,
            "admitted_glyph": admitted_glyph,
            "glyphs_per_read": shape_glyphs,
            "parsed_reads": shape_reads,
            "prompt_sha256": targets[0]["prompt_sha256"],
        },
        {
            "name": "p05-m81-h1-class",
            "admitted_as_not_notehead": h1_rejected,
            "target_class_per_read": target_classes,
            "parsed_reads": target_reads,
            "prompt_sha256": targets[1]["prompt_sha256"],
        },
    ]
    changes: list[dict[str, Any]] = []
    if shape_admitted:
        current = rows12[("p05", 76)]
        before_digest = [item.get("pitch") for item in current["notes"] if item.get("cx") is not None]
        # Reuse the measured T0 installer, but first set the admitted glyph so
        # pitch is computed by the same snapped-position/key-signature rules.
        # This is done on the copied row only.
        original_accidental = admitted_glyph
        # Inline a minimal copy of the installer's note construction so the
        # final accidental comes from this vote rather than r11's sharp-only
        # admission path.
        top = float(current["staff_top_in_crop"])
        bottom = float(current["staff_bottom_in_crop"])
        step = (bottom - top) / 8.0
        position = (float(held["cy"]) - top) / step
        note = {
            "raw": {
                "kind": "filled",
                "accidental": original_accidental,
                "uncertain": False,
                "_pixel_only": True,
            },
            "kind_reported": None,
            "accidental": original_accidental,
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
            "r12_shape_only_glyph": {
                "admitted_glyph": admitted_glyph,
                "per_read": shape_glyphs,
                "prompt_sha256": targets[0]["prompt_sha256"],
                "basis": "r11 3/3 confirmed the small filled printed head; r12 3/3 shape-only reads admit its local accidental",
            },
        }
        notes = current["notes"] + [note]
        unmeasured = [item for item in notes if item.get("cx") is None]
        measured = sorted(
            [item for item in notes if item.get("cx") is not None],
            key=lambda item: (float(item["cx"]), float(item["cy"])),
        )
        current["notes"] = convert_all(unmeasured + measured, top, bottom)
        current["predicted"] = [item["pitch"] for item in _auto(current["notes"])]
        current["automatic"] = len(current["predicted"])
        current.setdefault("stats", {})["automatic"] = len(current["predicted"])
        current["r12_shape_vote"] = votes[0]
        after_digest = [item.get("pitch") for item in current["notes"] if item.get("cx") is not None]
        changes.append(
            {
                "page": "p05",
                "measure": 76,
                "candidate_id": "T0",
                "action": "add",
                "before": before_digest,
                "after": after_digest,
                "admitted_glyph": admitted_glyph,
            }
        )
    if h1_rejected:
        _reject_h1(rows12[("p05", 81)], votes[1])
        changes.append(
            {
                "page": "p05",
                "measure": 81,
                "candidate_id": "H1",
                "action": "reject_as_not_notehead",
                "target_classes_per_read": target_classes,
            }
        )

    final_auto = sum(
        len([n for n in row["notes"] if n.get("pitch") and not n.get("uncertain")])
        for row in prediction["records"]
    )
    prediction["summary"] = {
        "run": "R213 p04/p05 r12 residual shape-only adjudication",
        "new_network_calls_for_this_evidence": 6,
        "truth_used": False,
        "admitted_glyph": admitted_glyph,
        "rejected_h1": h1_rejected,
        "final_automatic": final_auto,
    }
    (args.out / "prediction.json").write_text(
        json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    summary = {
        "run": "R213 p04/p05 r12 residual shape-only adjudication",
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "r11_targets": str(args.r11 / "targets.json"),
        "r11_targets_sha256": sha256_file(args.r11 / "targets.json"),
        "r6_summary": str(args.r6_summary),
        "r6_summary_sha256": sha256_file(args.r6_summary),
        "truth_used": False,
        "scope": "local shape classification at T0/h1 only; written pitch computed by existing snapped-staff rules",
        "selection_basis": "r10 prediction, r6 held T0 measurement, r11 crops/partial votes; no truth read",
        "admission_rule": {
            "m76": "3/3 parse, confident and same glyph among sharp/flat/natural/none; add measured T0 with that glyph",
            "m81": "3/3 parse, confident and target class in handwritten_fingering/other_nonpitched_symbol; reject H1",
        },
        "targets": targets,
        "votes": votes,
        "changes": changes,
        "network_calls_this_execution": made,
        "response_cache_hits_this_execution": hits,
        "response_files_retained": sum(len(items) for items in saved_by_name.values()),
        "usage": _summary_usage(
            [item for items in saved_by_name.values() for item in items]
        ),
        "final_automatic": final_auto,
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
                "admitted_glyph": admitted_glyph,
                "rejected_h1": h1_rejected,
                "changes": changes,
                "final_automatic": final_auto,
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
