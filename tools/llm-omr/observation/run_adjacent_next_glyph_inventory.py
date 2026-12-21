#!/usr/bin/env python3
"""R213 p04/p05 r9: separate accidental inventory from vertical assignment.

The r8 whole-chord contextual pass fixed p05 m63 and p04 m60 chord 3, but its
direct top/middle/bottom answers still assigned staggered accidentals to the
wrong chord members in chords 2 and 4.  The visual recognition was often
right; the model was reading the staggered glyph row left-to-right instead of
comparing each glyph's vertical position with the measured notehead positions.

This stage keeps the same two unannotated context images but changes only the
division of labour:

* the model lists every independent printed accidental glyph in the enlarged
  chord image with its approximate normalised glyph centre and glyph class;
* the program, using its already measured head centres, matches each listed
  glyph to the vertically nearest chord head (one-to-one) and fills unmatched
  heads with none.

Model coordinates are NOT used for cropping, pitch calculation or as a
substitute for pixel measurement; they only carry the model's visible-glyph
observation into a deterministic vertical association with program-measured
head centres.  Three fresh disabled-thinking calls are required per chord and
all three must yield the same slot->label mapping with every glyph matched.
Otherwise the chord is left exactly at the r8 baseline.

Input is the r8 prediction (p05 m63 already resolved); truth is not loaded.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import itertools
import json
from collections import Counter
from pathlib import Path
from typing import Any

from run_adjacent_next_contextual_accidental import (
    _ask_two_images,
    _make_crops,
    _row_image,
    _target_groups,
)
from run_adjacent_recovery import _auto, convert_all
from run_p01 import parse_model_json, sha256_file


GLYPHS = {"sharp", "flat", "natural"}
PROMPT = """这是同一小节的两张无标注原图。图1是完整小节，保留高音谱号、调号、五线谱、全部音符和小节上下文；图2是图1中某一个高音和弦列的放大，保留整段五线高度，不是单个目标符头的紧贴图。

本步只做“临时变音号清点”，不要判断临时号属于哪个符头，也不要按从左到右的顺序把它们当成上、中、下。请在图2中找出所有独立印刷的临时变音号 sharp ♯、flat ♭、natural ♮，并逐一报告每个字形在图2中的近似归一化中心坐标 (x,y)，x=0..1 从左到右，y=0..1 从上到下。图2的右半部有三个上下叠置的目标实心符头；只清点位于这三个符头左侧、垂直高度与这三个符头相当的临时变音号。图2最右边缘可能带入别的音符记号，不要列；指法数字0/1/2/3/4、圈号、谱号、符干、符梁、连线、琶音、休止/延长记号、文字都不是临时变音号。

重要：图1是系统起始小节，高音谱号后面的那个升号是页首调号，不是临时变音号，不要列入。图1上下文只用来帮助排除调号与指法；请报告图2坐标系中的变音号。某音没有临时号就不要为它编造条目，允许 glyphs 为空数组。不要根据音名、和弦、调性、重复模式推断；只列图2中实际可见的独立 ♯/♭/♮ 字形。

只输出一个合法 JSON：
{"glyphs":[{"glyph":"sharp|flat|natural","x":0.25,"y":0.35}]}
每个实际可见的临时变音号恰一条，不带 slot、不给音名。"""
SYSTEM = "你是严谨的乐谱印刷符号观察员。只依据图像中可见的墨迹形状和位置，不猜。只输出一个合法 JSON。"


def _head_positions(target: dict[str, Any]) -> list[dict[str, Any]]:
    """Measured head normalised positions in the enlarged chord image."""
    rect = target["detail_crop"]["rect_in_measure"]
    left = float(rect[0])
    right = float(rect[2])
    height = float(target["context_crop"]["height"])
    return [
        {
            "slot": head["slot"],
            "candidate_id": head["candidate_id"],
            # x is constant for the vertical chord; use its mean for filtering.
            "x": (float(head["cx"]) - left) / (right - left),
            "y": float(head["cy"]) / height,
            "cy": float(head["cy"]),
        }
        for head in target["heads"]
    ]


def _parse_glyph_list(text: str) -> list[dict[str, Any]] | None:
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict) or not isinstance(parsed.get("glyphs"), list):
        return None
    out: list[dict[str, Any]] = []
    for item in parsed["glyphs"]:
        if not isinstance(item, dict):
            return None
        glyph = str(item.get("glyph") or "").lower()
        if glyph not in GLYPHS:
            return None
        try:
            x = float(item["x"])
            y = float(item["y"])
        except (KeyError, TypeError, ValueError):
            return None
        if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
            return None
        out.append({"glyph": glyph, "x": x, "y": y})
    return out


def _associate(
    glyphs: list[dict[str, Any]],
    target: dict[str, Any],
) -> dict[str, Any] | None:
    """Deterministically assign glyphs to vertically nearest measured heads.

    The enlarged chord image is full measure height, so a head's normalised y
    is its measured cy divided by the measure crop height.  Filter only to
    glyphs left of the chord and within two staff steps above/below the head
    span.  Then try every one-to-one assignment of the listed glyphs to the
    heads and accept only the unique minimum-cost assignment where every
    glyph is used and every distance is <= 0.055 normalised units.
    """
    heads = _head_positions(target)
    head_y = [h["y"] for h in heads]
    head_x = sum(h["x"] for h in heads) / len(heads)
    relevant = [
        dict(g)
        for g in glyphs
        if g["x"] < head_x - 0.025
        and g["x"] >= 0.005
        and min(head_y) - 0.065 <= g["y"] <= max(head_y) + 0.065
    ]
    if len(relevant) > len(heads):
        return {
            "ok": False,
            "reason": "more_relevant_glyphs_than_heads",
            "relevant": relevant,
            "raw_glyphs": glyphs,
        }
    best: list[tuple[float, tuple[int, ...], tuple[int, ...]]] = []
    for chosen in itertools.combinations(range(len(heads)), len(relevant)):
        for perm in itertools.permutations(range(len(relevant))):
            cost = sum(
                abs(relevant[gi]["y"] - heads[hi]["y"])
                for gi, hi in zip(perm, chosen)
            )
            best.append((cost, chosen, perm))
    best.sort(key=lambda item: item[0])
    if not best:
        labels = {h["slot"]: "none" for h in heads}
        return {
            "ok": True,
            "labels": labels,
            "relevant": relevant,
            "assignments": [],
        }
    cost, chosen, perm = best[0]
    # Require a unique optimum and a tight vertical association.
    if len(best) > 1 and abs(best[1][0] - cost) < 1e-9:
        return {
            "ok": False,
            "reason": "ambiguous_equal_cost_assignment",
            "relevant": relevant,
            "raw_glyphs": glyphs,
        }
    assignments: list[dict[str, Any]] = []
    labels: dict[str, str] = {h["slot"]: "none" for h in heads}
    for gi, hi in zip(perm, chosen):
        distance = abs(relevant[gi]["y"] - heads[hi]["y"])
        if distance > 0.055:
            return {
                "ok": False,
                "reason": "glyph_too_far_from_measured_head",
                "distance": distance,
                "relevant": relevant,
                "raw_glyphs": glyphs,
            }
        labels[heads[hi]["slot"]] = relevant[gi]["glyph"]
        assignments.append(
            {
                "glyph": relevant[gi]["glyph"],
                "glyph_xy": [relevant[gi]["x"], relevant[gi]["y"]],
                "head_slot": heads[hi]["slot"],
                "head_candidate_id": heads[hi]["candidate_id"],
                "measured_head_y": heads[hi]["y"],
                "abs_y_delta": round(distance, 5),
            }
        )
    return {
        "ok": True,
        "labels": labels,
        "relevant": relevant,
        "assignments": assignments,
        "cost": round(cost, 5),
    }


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r8-contextual-chord-accidentals/prediction.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r9-glyph-inventory-association",
    )
    parser.add_argument("--provider", type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))
    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None

    targets: list[dict[str, Any]] = []
    for row in base["records"]:
        if row["page"] != "p04" or int(row["measure"]) != 60:
            continue
        for target in _target_groups(row):
            context_path, detail_path = _make_crops(root, row, target, args.out)
            target["context_image"] = str(context_path.relative_to(args.out))
            target["detail_image"] = str(detail_path.relative_to(args.out))
            target["prompt_sha256"] = hashlib.sha256(PROMPT.encode()).hexdigest()
            target["head_positions_in_detail"] = _head_positions(target)
            targets.append(target)
    if len(targets) != 4:
        raise AssertionError(f"expected four p04 m60 chords, got {len(targets)}")
    (args.out / "targets.json").write_text(
        json.dumps(targets, ensure_ascii=False, indent=1), encoding="utf-8"
    )

    made = hits = 0
    for target in targets:
        paths = [
            args.out / target["context_image"],
            args.out / target["detail_image"],
        ]
        for repeat in range(1, 4):
            response_path = args.out / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                hits += 1
                continue
            if provider is None:
                raise FileNotFoundError(response_path)
            response = _ask_two_images(provider, paths, PROMPT, max_tokens=1400)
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
                response["text"].replace("\n", " ")[:360],
                flush=True,
            )

    votes: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    rows: list[dict[str, Any]] = []
    usage: Counter[str] = Counter()
    total_latency = 0.0
    for original in base["records"]:
        row = copy.deepcopy(original)
        page, measure = row["page"], int(row["measure"])
        row_votes: list[dict[str, Any]] = []
        if page == "p04" and measure == 60:
            for target in targets:
                responses: list[dict[str, Any]] = []
                for repeat in range(1, 4):
                    saved = json.loads(
                        (
                            args.out
                            / "responses"
                            / f"{target['name']}-r{repeat}.json"
                        ).read_text(encoding="utf-8")
                    )
                    response = saved["response"]
                    responses.append(response)
                    usage.update(
                        {
                            k: int(v)
                            for k, v in response.get("usage", {}).items()
                            if isinstance(v, (int, float))
                        }
                    )
                    total_latency += float(response.get("latency_s", 0.0))
                parsed_lists = [
                    _parse_glyph_list(response.get("text", "")) for response in responses
                ]
                associations = [
                    _associate(glyphs, target) if glyphs is not None else None
                    for glyphs in parsed_lists
                ]
                all_ok = all(item is not None and item.get("ok") for item in associations)
                labels = [item.get("labels") for item in associations if item and item.get("ok")]
                unanimous = all_ok and len(labels) == 3 and all(item == labels[0] for item in labels)
                vote = {
                    "name": target["name"],
                    "page": page,
                    "measure": measure,
                    "chord_index": target["chord_index"],
                    "parsed_glyphs": parsed_lists,
                    "associations": associations,
                    "unanimous": unanimous,
                    "admitted": bool(unanimous),
                    "admitted_labels": labels[0] if unanimous else None,
                }
                row_votes.append(vote)
                votes.append(vote)
                if not unanimous:
                    changes.append(
                        {
                            "page": page,
                            "measure": measure,
                            "name": target["name"],
                            "admitted": False,
                            "reason": "three_repeats_did_not_yield_same_valid_assignment",
                        }
                    )
                    continue
                for head in target["heads"]:
                    note = next(
                        n
                        for n in row["notes"]
                        if n.get("candidate_id") == head["candidate_id"]
                    )
                    before_label = str(note.get("accidental") or "none")
                    before_pitch = note.get("pitch")
                    new_label = vote["admitted_labels"][head["slot"]]
                    note["accidental"] = new_label
                    if before_label != new_label:
                        changes.append(
                            {
                                "page": page,
                                "measure": measure,
                                "name": target["name"],
                                "admitted": True,
                                "candidate_id": head["candidate_id"],
                                "slot": head["slot"],
                                "before_accidental": before_label,
                                "after_accidental": new_label,
                                "before_pitch_unconverted": before_pitch,
                            }
                        )
        if row_votes:
            row["r9_glyph_inventory_votes"] = row_votes
        rows.append(row)

    for row in rows:
        if row["page"] == "p04" and int(row["measure"]) == 60:
            row["notes"] = convert_all(
                row["notes"],
                float(row["staff_top_in_crop"]),
                float(row["staff_bottom_in_crop"]),
            )
            auto = _auto(row["notes"])
            row["predicted"] = [note["pitch"] for note in auto]
            row["automatic"] = len(auto)

    for change in changes:
        if not change.get("admitted") or not change.get("candidate_id"):
            continue
        note = next(
            n
            for row in rows
            if row["page"] == change["page"] and int(row["measure"]) == change["measure"]
            for n in row["notes"]
            if n.get("candidate_id") == change["candidate_id"]
        )
        change["after_pitch"] = note.get("pitch")

    summary = {
        "run": "R213 p04/p05 r9 glyph inventory with program vertical association",
        "network_calls_for_replay": 0,
        "calls_made_this_invocation": made,
        "retained_calls": 12,
        "calls_made_for_this_evidence": sum(
            1 for _ in (args.out / "responses").glob("*-r?.json")
        ),
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "truth_used": False,
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "admission_rule": "three fresh disabled-thinking calls per p04 m60 chord; model lists visible glyphs with approximate centre; program filters to left of chord and vertical head span, finds unique minimum-cost one-to-one vertical assignment (<=0.055 normalised), and admits only if all three repeats produce the same valid slot->label mapping; otherwise leaves chord at r8",
        "context": "same two unannotated images as r8: complete measure crop + 2x full-staff-height whole-chord crop",
        "targets": [
            {
                "name": t["name"],
                "page": t["page"],
                "measure": t["measure"],
                "chord_index": t["chord_index"],
                "heads": t["heads"],
                "head_positions_in_detail": t["head_positions_in_detail"],
                "context_crop": t["context_crop"],
                "detail_crop": t["detail_crop"],
                "prompt_sha256": t["prompt_sha256"],
            }
            for t in targets
        ],
        "votes": votes,
        "admitted_chords": sum(1 for v in votes if v["admitted"]),
        "changes": changes,
        "final_automatic": sum(len(row["predicted"]) for row in rows),
        "usage": dict(usage),
        "latency_s_sum": round(total_latency, 3),
        "per_measure": [
            {
                "page": r["page"],
                "measure": r["measure"],
                "automatic": r["automatic"],
                "predicted": r["predicted"],
            }
            for r in rows
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "calls_made_this_invocation": made,
                "cache_hits": hits,
                "admitted_chords": summary["admitted_chords"],
                "changes": changes,
                "final_automatic": summary["final_automatic"],
                "usage": summary["usage"],
                "latency_s_sum": summary["latency_s_sum"],
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
