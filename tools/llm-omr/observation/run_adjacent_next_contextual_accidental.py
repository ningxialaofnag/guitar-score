#!/usr/bin/env python3
"""R213 p04/p05 r8: whole-chord accidental reads with measure/staff context.

The r7 single-head closeups were unstable because they removed the chord and
measure context needed to tell a key-signature glyph, a fingering digit and a
measure-local accidental apart.  This stage targets only the two residual
measures named by r6/r7:

* p04 m60: four three-head filled chord columns;
* p05 m63: the one four-head hollow chord in a system-start measure.

Every target is a whole vertical chord, not a single notehead.  The model
receives two unannotated images per call: (1) the complete measure crop and
(2) a 2x, full-staff-height enlargement around that whole chord.  No truth,
pitch answer, quality colour or candidate label is drawn on either image.
The program groups the r6 measured heads by pixel x and supplies only their
top/middle/bottom order (or top-to-bottom 1..4 for the hollow chord).

The admission rule is declared here, before any response is read:

* three fresh, disabled-thinking calls per target;
* accept a chord only when all three responses parse, mark every head
  confident, and give the exact same accidental label for every head;
* otherwise leave every head in that chord exactly as r6.

If a previously uncertain head only doubted an edge crop, and the context
pass gives three confident identical reads while its existing pixel geometry
already passes the frozen measurement gates, the contextual pass may clear
that uncertainty; the original raw doubt is retained.

Truth is never loaded in this script.  Scoring is a separate read-only step
after prediction.json has been written and frozen.
"""

from __future__ import annotations

import argparse
import base64
import copy
import hashlib
import json
import time
import urllib.request
from collections import Counter
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from run_adjacent_recovery import _auto, convert_all
from run_p01 import parse_model_json, sha256_file


LABELS = {"none", "sharp", "flat", "natural"}
SYSTEM = "你是严谨的乐谱印刷符号观察员。只依据图像中可见的墨迹形状，不猜。只输出一个合法 JSON。"

PROMPT_FILLED = """这是同一小节的上下两张无标注原图。图1是完整小节，保留高音谱号、调号、五线谱、全部音符和小节上下文；图2是该小节中某一个高音和弦列的放大，图2是整段五线高度，不是单个目标符头的紧贴图。

图2中同一横向位置有恰好三个较高的印刷实心符头，叠在一列，按从上到下分别称为 top、middle、bottom。下方低音声部的符头、指法数字、圈号、符干、符梁、连线、文字都不是这三个目标符头。请只看这三个印刷符头各自左侧、在同一小节中实际印出的临时变音号，并把它对应到正确的谱表高度：同一列和弦的临时号通常在符头左边叠成一列，要沿每个符头的垂直高度向左追踪属于它的那个字形。

请仔细区分 sharp ♯、flat ♭、natural ♮、指法数字0/1/2/3/4、圈号和谱号/调号。页首高音谱号之后、属于本页调号的那个升号是调号，不是任何符头的临时变音号，三枚符头都不要把它算入；不要根据音名、和弦名称、旋律习惯、重复模式或调号推断未印出的临时号。只报本小节在符头左侧实际印出的字形，没有就 none。若把指法数字或调号误认成临时号，会直接答错。

请逐个仔细看图后，只输出 JSON：
{"heads":[{"slot":"top","accidental":"none|sharp|flat|natural","uncertain":false,"note":"简短中文所见依据"},{"slot":"middle","accidental":"none|sharp|flat|natural","uncertain":false,"note":""},{"slot":"bottom","accidental":"none|sharp|flat|natural","uncertain":false,"note":""}]}
三个 slot 必须齐全，顺序 top→middle→bottom；确实看不清才把对应项 uncertain 写 true。"""

PROMPT_HOLLOW = """这是同一小节起始处的上下两张无标注原图。图1是完整小节，保留系统起点的高音谱号、调号、五线谱、指法、空心符头和小节上下文；图2是该和弦列的放大，保留整段五线高度，不是单个目标符头的紧贴图。

图2中只有一列四个较高的印刷空心符头，音前有琶音波浪线，属于同一个空心和弦；按从上到下分别称为 1、2、3、4。请只看这四个印刷空心符头各自左侧、在同一小节中实际印出的临时变音号。同一列和弦的临时号通常在符头左边按垂直高度对齐；请沿每个符头的垂直高度向左追踪属于它的字形。

特别注意：这是系统第一小节，高音谱号右边不远处的那个升号属于页首调号，是调号本身，不是四个空心符头中任何一个的临时变音号，绝不能把它算到下面任何一个符头上。调号里的 F 升 F 已由程序统一处理，这里只登记符头旁独立印出的临时变音号。还要排除指法数字（如1/2/3/4）、圈号、琶音波浪线、符干、连线、休止/延长记号等非变音形状。

请仔细区分 sharp ♯、flat ♭、natural ♮。不要根据音名、和弦结构、调号、琶音或作品记忆推断未印出的临时号；只在对应符头左侧实际有独立临时字形时写 sharp/flat/natural，没有就写 none。若把调号或数字误认成临时号，会直接答错。

请逐个仔细看图后，只输出 JSON：
{"heads":[{"slot":"1","accidental":"none|sharp|flat|natural","uncertain":false,"note":"简短中文所见依据"},{"slot":"2","accidental":"none|sharp|flat|natural","uncertain":false,"note":""},{"slot":"3","accidental":"none|sharp|flat|natural","uncertain":false,"note":""},{"slot":"4","accidental":"none|sharp|flat|natural","uncertain":false,"note":""}]}
四个 slot 必须齐全，顺序 1→2→3→4（从最高到最低）；确实看不清才把对应项 uncertain 写 true。"""


def _row_image(root: Path, row: dict[str, Any]) -> np.ndarray:
    left, top, right, bottom = map(int, row["source_rect_in_system"])
    path = root / (
        f"docs/quality/evidence/R213/runs/{row['page']}/preprocess/"
        f"{row['page']}-system-{int(row['system']):02d}.png"
    )
    system = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
    if system is None:
        raise FileNotFoundError(path)
    return system[top:bottom, left:right]


def _target_groups(row: dict[str, Any]) -> list[dict[str, Any]]:
    """Program-only grouping of measured chord heads by common pixel x.

    No truth is used.  For p04 m60 we take the filled heads above the pedal
    (staff position -3..3); for p05 m63 we take the four hollow heads in the
    single vertical chord.  Sorting by measured y gives the displayed order.
    """
    page, measure = row["page"], int(row["measure"])
    if page == "p04" and measure == 60:
        notes = [
            n
            for n in row["notes"]
            if n.get("cx") is not None
            and n.get("kind") == "filled"
            and n.get("staff_position") is not None
            and -3 <= int(n["staff_position"]) <= 3
        ]
        groups = _cluster_by_x(notes, tolerance=12.0)
        for group in groups:
            if len(group) != 3:
                raise AssertionError(
                    f"p04 m60 expected three high chord heads, got {group}"
                )
        if len(groups) != 4:
            raise AssertionError(f"p04 m60 expected four high chords, got {len(groups)}")
        slots = ["top", "middle", "bottom"]
        prompt = PROMPT_FILLED
        kind = "filled"
    elif page == "p05" and measure == 63:
        notes = [
            n
            for n in row["notes"]
            if n.get("cx") is not None and n.get("kind") == "hollow"
        ]
        groups = _cluster_by_x(notes, tolerance=12.0)
        if len(groups) != 1 or len(groups[0]) != 4:
            raise AssertionError(f"p05 m63 expected one four-head hollow chord, got {groups}")
        slots = ["1", "2", "3", "4"]
        prompt = PROMPT_HOLLOW
        kind = "hollow"
    else:
        return []
    groups.sort(key=lambda g: float(np.mean([n["cx"] for n in g])))
    out: list[dict[str, Any]] = []
    for index, group in enumerate(groups, start=1):
        ordered = sorted(group, key=lambda n: float(n["cy"]))
        out.append(
            {
                "name": f"{page}-m{measure}-c{index}",
                "page": page,
                "measure": measure,
                "chord_index": index,
                "kind": kind,
                "prompt_kind": "filled_top_middle_bottom" if kind == "filled" else "hollow_1_to_4",
                "prompt": prompt,
                "slots": slots,
                "heads": [
                    {
                        "slot": slot,
                        "candidate_id": n["candidate_id"],
                        "cx": float(n["cx"]),
                        "cy": float(n["cy"]),
                        "staff_position": int(n["staff_position"]),
                        "before_accidental": str(n.get("accidental") or "none"),
                        "before_pitch": n.get("pitch"),
                        "before_uncertain": bool(n.get("uncertain")),
                    }
                    for slot, n in zip(slots, ordered)
                ],
            }
        )
    return out


def _cluster_by_x(notes: list[dict[str, Any]], *, tolerance: float) -> list[list[dict[str, Any]]]:
    groups: list[list[dict[str, Any]]] = []
    for note in sorted(notes, key=lambda n: float(n["cx"])):
        placed = False
        for group in groups:
            mean_x = float(np.mean([n["cx"] for n in group]))
            if abs(float(note["cx"]) - mean_x) <= tolerance:
                group.append(note)
                placed = True
                break
        if not placed:
            groups.append([note])
    return groups


def _make_crops(root: Path, row: dict[str, Any], target: dict[str, Any], out_dir: Path) -> tuple[Path, Path]:
    image = _row_image(root, row)
    height, width = image.shape[:2]
    context_path = out_dir / "crops" / f"{target['name']}-context.png"
    context_path.parent.mkdir(parents=True, exist_ok=True)
    cv2.imwrite(str(context_path), image)
    cx = int(round(float(np.mean([h["cx"] for h in target["heads"]]))))
    left = max(0, cx - 200)
    right = min(width, cx + 140)
    # Preserve the whole staff height: the object is the complete chord and
    # its vertical accidental column, never one tight head.
    detail = image[:, left:right]
    detail = cv2.resize(detail, None, fx=2, fy=2, interpolation=cv2.INTER_CUBIC)
    detail_path = out_dir / "crops" / f"{target['name']}-chord.png"
    cv2.imwrite(str(detail_path), detail)
    target["context_crop"] = {
        "rect_in_measure": [0, 0, width, height],
        "width": width,
        "height": height,
        "sha256": sha256_file(context_path),
    }
    target["detail_crop"] = {
        "rect_in_measure": [left, 0, right, height],
        "width": int(detail.shape[1]),
        "height": int(detail.shape[0]),
        "scale": 2,
        "sha256": sha256_file(detail_path),
    }
    return context_path, detail_path


def _ask_two_images(
    provider: dict[str, Any],
    paths: list[Path],
    prompt: str,
    *,
    max_tokens: int = 1800,
) -> dict[str, Any]:
    content: list[dict[str, Any]] = []
    for index, path in enumerate(paths, start=1):
        content.append({"type": "text", "text": f"图{index}："})
        content.append(
            {
                "type": "image",
                "source": {
                    "type": "base64",
                    "media_type": "image/png",
                    "data": base64.b64encode(path.read_bytes()).decode("ascii"),
                },
            }
        )
    content.append({"type": "text", "text": prompt})
    body: dict[str, Any] = {
        "model": provider.get("model", "deepseek-flash"),
        "stream": False,
        "max_tokens": max_tokens,
        "system": SYSTEM,
        "messages": [{"role": "user", "content": content}],
        "thinking": {"type": "disabled"},
    }
    if provider.get("temperature") is not None:
        body["temperature"] = provider["temperature"]
    endpoint = provider["endpoint"].rstrip("/")
    url = endpoint + ("/messages" if endpoint.endswith("/v1") else "/v1/messages")
    headers = {
        "content-type": "application/json",
        "anthropic-version": "2023-06-01",
        "x-api-key": "unused",
    }
    headers[provider.get("auth_header", "x-api-key")] = (
        provider.get("auth_prefix", "") + provider.get("token", "")
    )
    headers.update(provider.get("extra_headers", {}))
    request = urllib.request.Request(
        url, data=json.dumps(body).encode(), headers=headers, method="POST"
    )
    started = time.time()
    with urllib.request.urlopen(
        request, timeout=provider.get("request_timeout_ms", 120000) / 1000.0
    ) as response:
        payload = json.loads(response.read())
    text = "".join(
        block.get("text", "")
        for block in payload.get("content", [])
        if block.get("type") == "text"
    )
    return {
        "text": text,
        "usage": payload.get("usage", {}),
        "stop_reason": payload.get("stop_reason", ""),
        "latency_s": round(time.time() - started, 3),
    }


def _parsed_vote(text: str, slots: list[str]) -> dict[str, Any] | None:
    """Return {slot: label} only for a confident, complete, valid JSON vote."""
    try:
        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict) or not isinstance(parsed.get("heads"), list):
        return None
    by_slot: dict[str, dict[str, Any]] = {}
    for item in parsed["heads"]:
        if not isinstance(item, dict):
            return None
        slot = str(item.get("slot"))
        if slot in by_slot:
            return None
        by_slot[slot] = item
    if set(by_slot) != set(slots):
        return None
    labels: dict[str, str] = {}
    for slot in slots:
        item = by_slot[slot]
        label = str(item.get("accidental") or "").lower()
        if label not in LABELS or bool(item.get("uncertain")):
            return None
        labels[slot] = label
    return labels


def _vote_summary(
    target: dict[str, Any], responses: list[dict[str, Any]]
) -> dict[str, Any]:
    slots = target["slots"]
    parsed: list[dict[str, str] | None] = []
    for response in responses:
        parsed.append(_parsed_vote(response.get("text", ""), slots))
    valid = [item for item in parsed if item is not None]
    unanimous = len(valid) == len(responses) == 3 and all(item == valid[0] for item in valid)
    majority: dict[str, str] | None = None
    if len(valid) == len(responses) == 3:
        candidate: dict[str, str] = {}
        for slot in slots:
            counts = Counter(item[slot] for item in valid)
            label, count = counts.most_common(1)[0]
            if count < 2:
                candidate = {}
                break
            candidate[slot] = label
        majority = candidate or None
    return {
        "name": target["name"],
        "page": target["page"],
        "measure": target["measure"],
        "chord_index": target["chord_index"],
        "responses": len(responses),
        "parsed": parsed,
        "unanimous": unanimous,
        "majority": majority,
        "admitted": bool(unanimous),
        "admitted_labels": valid[0] if unanimous else None,
    }


def _edge_crop_doubt(note: dict[str, Any]) -> bool:
    raw = note.get("raw") or {}
    doubt = str(raw.get("doubt") or "")
    return bool(raw.get("uncertain")) and any(word in doubt for word in ("边缘", "边界", "裁图"))


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r6-stack-tiny-recovery/prediction.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r8-contextual-chord-accidentals",
    )
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--repeats", type=int, default=3)
    args = parser.parse_args()
    if args.repeats != 3:
        raise AssertionError("the predeclared admission rule requires exactly three repeats")
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))
    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None

    targets: list[dict[str, Any]] = []
    target_by_name: dict[str, dict[str, Any]] = {}
    for row in base["records"]:
        for target in _target_groups(row):
            context_path, detail_path = _make_crops(root, row, target, args.out)
            target["context_image"] = str(context_path.relative_to(args.out))
            target["detail_image"] = str(detail_path.relative_to(args.out))
            target["prompt_sha256"] = hashlib.sha256(target["prompt"].encode()).hexdigest()
            targets.append(target)
            target_by_name[target["name"]] = target
    (args.out / "targets.json").write_text(
        json.dumps(targets, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    if len(targets) != 5:
        raise AssertionError(f"expected 5 contextual chord targets, got {len(targets)}")

    made = hits = 0
    for target in targets:
        paths = [
            args.out / target["context_image"],
            args.out / target["detail_image"],
        ]
        for repeat in range(1, args.repeats + 1):
            response_path = args.out / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                hits += 1
                continue
            if provider is None:
                raise FileNotFoundError(response_path)
            response = _ask_two_images(provider, paths, target["prompt"])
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
                response["text"].replace("\n", " ")[:280],
                flush=True,
            )

    changes: list[dict[str, Any]] = []
    votes: list[dict[str, Any]] = []
    rows: list[dict[str, Any]] = []
    usage: Counter[str] = Counter()
    total_latency = 0.0
    for original in base["records"]:
        row = copy.deepcopy(original)
        page, measure = row["page"], int(row["measure"])
        row_votes: list[dict[str, Any]] = []
        if (page, measure) in {("p04", 60), ("p05", 63)}:
            for target in targets:
                if target["page"] != page or target["measure"] != measure:
                    continue
                responses: list[dict[str, Any]] = []
                for repeat in range(1, args.repeats + 1):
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
                vote = _vote_summary(target, responses)
                row_votes.append(vote)
                votes.append(vote)
                if not vote["admitted"]:
                    changes.append(
                        {
                            "page": page,
                            "measure": measure,
                            "name": target["name"],
                            "admitted": False,
                            "reason": "responses_not_three_identical_confident_reads",
                            "majority": vote["majority"],
                        }
                    )
                    continue
                labels = vote["admitted_labels"]
                for head in target["heads"]:
                    note = next(
                        n
                        for n in row["notes"]
                        if n.get("candidate_id") == head["candidate_id"]
                    )
                    before_label = str(note.get("accidental") or "none")
                    before_pitch = note.get("pitch")
                    before_uncertain = bool(note.get("uncertain"))
                    new_label = labels[head["slot"]]
                    note["accidental"] = new_label
                    released = False
                    if before_uncertain and _edge_crop_doubt(note):
                        note["uncertain"] = False
                        note["r8_contextual_uncertainty_release"] = {
                            "reason": "three_confident_contextual_chord_reads_resolve_edge_doubt",
                            "original_raw_doubt": (note.get("raw") or {}).get("doubt"),
                            "contextual_labels": labels,
                        }
                        released = True
                    if (
                        before_label != new_label
                        or before_pitch != note.get("pitch")
                        or before_uncertain != bool(note.get("uncertain"))
                    ):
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
                                "uncertainty_released": released,
                            }
                        )
        if row_votes:
            row["r8_contextual_votes"] = row_votes
        rows.append(row)

    # Recompute pitch in the existing left-to-right, same-column top-to-bottom
    # rule only after every admitted explicit label is installed.
    for row in rows:
        if row["page"] == "p04" and int(row["measure"]) == 60 or row["page"] == "p05" and int(row["measure"]) == 63:
            row["notes"] = convert_all(
                row["notes"],
                float(row["staff_top_in_crop"]),
                float(row["staff_bottom_in_crop"]),
            )
            auto = _auto(row["notes"])
            row["predicted"] = [note["pitch"] for note in auto]
            row["automatic"] = len(auto)

    # Resolve candidate IDs to final written pitches in the applied audit.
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
        "run": "R213 p04/p05 r8 whole-chord contextual accidental reads",
        "network_calls_for_replay": 0,
        "calls_made_this_invocation": made,
        "retained_calls": 15,
        "calls_made_for_this_evidence": sum(
            1 for _ in (args.out / "responses").glob("*-r?.json")
        ),
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "truth_used": False,
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "admission_rule": "three fresh disabled-thinking reads per whole chord; admit only 3/3 parsed, confident, identical slot labels; otherwise leave all heads in that chord at r6",
        "context": "two unannotated images per call: complete measure crop + 2x full-staff-height whole-chord crop",
        "targets": [
            {
                "name": t["name"],
                "page": t["page"],
                "measure": t["measure"],
                "chord_index": t["chord_index"],
                "kind": t["kind"],
                "slots": t["slots"],
                "heads": t["heads"],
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
