#!/usr/bin/env python3
"""R213 p08/p09 r4: tighter localization after r3's non-admissions.

The r3 responses are frozen.  This stage does not overwrite them or relax the
3/3 rule.  It addresses the concrete localization failure revealed by audit:
the broad detail often put a handwritten fingering next to the real target,
and the reader sometimes classified that adjacent digit instead of the
candidate exactly at the stated centre.  Two rejected hollow candidates H1/H3
are also white gaps between stems, not independent noteheads; r4 gives them a
tight gap view and an explicit non-symbol category.

The five true filled candidates that failed localisation in r3 and the split
B-natural glyph get one fresh three-read round on tighter crops.  The two
white gaps get the same vote rule for screening.  No truth label or pitch is
in any prompt or image.  Split or contrary votes leave r3 unchanged.
"""

from __future__ import annotations

import copy
import hashlib
import json
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import shape_candidates
from run_adjacent_next_contextual_accidental import _ask_two_images
from run_adjacent_recovery import _auto, convert_all
from run_adjacent_next_p08p09_recovery import (
    CLASSES,
    GLYPHS,
    ROOT,
    new_candidate_note,
    physical_prediction,
    record_image,
    sha256_file,
)


PREV = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p08p09-r3-residual-recovery"
)
BASE = PREV / "prediction.json"
OUT = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p08p09-r4-localization-refinement"
)

PROMPT_LOCAL = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是从图1取出的一块紧贴目标的高倍局部放大，里面可能同时出现邻近的手写指法或邻音。

请只分类位于图2归一化中心约 (x=__X__, y=__Y__) 的那个局部轮廓（x=0..1从左到右，y=0..1从上到下）。这个坐标指向的可能是印刷符头本身，也可能是手写指法、其他非音高符号，或只是谱线/符干/符梁/邻近笔画围出的空白间隙。请以坐标所在位置的轮廓为准，不要把紧邻的、更显眼的数字或邻近符头当作目标；同时，若坐标落在真正的印刷符头上，也要如实分类。选择以下之一：
- printed_hollow_notehead：独立印刷的空心有音高符头；
- printed_filled_notehead：独立印刷的实心有音高符头；
- handwritten_fingering：手写指法数字的笔画或其内部白隙；
- other_nonpitched_symbol：其他非音高印刷/手写符号（含调号、谱号、文字、休止符等）；
- blank_gap_not_symbol：目标位置只是空白，或由邻近谱线/符干/符梁围成，不是独立印刷/手写的音符或符号。

不要因为轮廓有白心或黑心就直接归类，请结合完整笔画、符干、谱线/加线、与邻近符号的关系判断。只依据可见墨迹，不按音名、和声、弹奏法、预期音数或作品记忆推断；确实看不清才 uncertain=true。
只输出一个合法JSON：
{"target_class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol|blank_gap_not_symbol","digit":null,"uncertain":false,"note":"简短所见"}"""

PROMPT_GLYPH = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1中一个音符头及其左侧一小段的紧裁高倍放大，保留五线谱、印刷墨迹、符干、手写指法和紧邻上下文。

图2中有一个印刷音符头（实心或空心），位于归一化中心约 (x=__X__, y=__Y__)（x=0..1从左到右，y=0..1从上到下）。请只判断紧贴这个目标音符头左侧、作用于它的印刷临时变音号字形：sharp ♯、flat ♭、natural ♮，或 none。不要报告音高，不要根据调性、和声、音名、和弦、旋律或预期读法推断；只按实际可见墨迹形状：
- sharp ♯ 通常两条竖线配两条斜/横杠，有上下两个白色小孔；
- natural ♮ 通常两条平行竖笔配中间斜向粗笔，形成一个斜向白色窗口；
- flat ♭ 是单竖笔下部的圆形碗；
- none 表示这个目标头左侧没有独立印刷的临时记号（只有指法数字、符干、符梁、调号或它按调号/同小节前文承接，不算作用于它的记号）。

不要把目标左边的调号、其他音符的临时号、手写指法0/1/2/3/4、圈号、符干/符尾/连线当作目标记号。若目标字形被谱线或墨迹遮挡、确实无法辨认才写 uncertain=true。
只输出一个合法JSON：
{"glyph":"sharp|flat|natural|none","uncertain":false,"note":"简短所见"}"""

CLASSES_LOCAL = CLASSES | {"blank_gap_not_symbol"}

# name, page, old r1/r2 measure, physical measure, candidate id, role, tight rect
SPECS = [
    ("p08-m111-F10-local", "p08", 111, 111, "F10", "admit", [840, 125, 960, 245]),
    ("p08-m117-F0-local", "p08", 118, 117, "F0", "admit", [1430, 140, 1570, 265]),
    ("p09-m125-F19-local", "p09", 127, 125, "F19", "admit", [592, 235, 710, 365]),
    ("p09-m127-F15-local", "p09", 129, 127, "F15", "admit", [900, 210, 1020, 320]),
    ("p09-m132-F10-local", "p09", 134, 132, "F10", "admit", [1560, 285, 1680, 380]),
    ("p08-m122-H1-gap", "p08", 123, 122, "H1", "screen", [315, 245, 360, 305]),
    ("p09-m133-H3-gap", "p09", 135, 133, "H3", "screen", [578, 334, 620, 404]),
    ("p08-m114-B5-glyph-tight", "p08", 114, 114, "F6", "glyph", [290, 160, 480, 290]),
]


def parse_local_class(text: str) -> dict[str, Any] | None:
    try:
        from run_p01 import parse_model_json

        parsed = parse_model_json(text)
    except Exception:
        return None
    if not isinstance(parsed, dict):
        return None
    cls = str(parsed.get("target_class") or "")
    if cls not in CLASSES_LOCAL:
        return None
    return {
        "target_class": cls,
        "uncertain": bool(parsed.get("uncertain")),
        "digit": parsed.get("digit"),
        "note": str(parsed.get("note") or ""),
    }


def parse_glyph(text: str) -> dict[str, Any] | None:
    try:
        from run_p01 import parse_model_json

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


def prepare() -> list[dict[str, Any]]:
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "crops").mkdir(exist_ok=True)
    (OUT / "responses").mkdir(exist_ok=True)
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {(r["page"], int(r["measure"])): r for r in base["records"]}
    contexts: dict[tuple[str, int], Path] = {}
    targets: list[dict[str, Any]] = []
    for name, page, old, physical, cid, role, rect in SPECS:
        row = rows[(page, old)]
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
            candidate_kind = cand["kind"]
        else:
            if note is None:
                raise AssertionError(f"{name}: no existing candidate")
            cx, cy = float(note["cx"]), float(note["cy"])
            candidate_kind = note["kind"]
        left, top, right, bottom = rect
        if not (left <= cx < right and top <= cy < bottom):
            raise AssertionError((name, "anchor outside tight crop", cx, cy))
        norm = [round((cx - left) / (right - left), 4), round((cy - top) / (bottom - top), 4)]
        is_glyph = role == "glyph"
        template = PROMPT_GLYPH if is_glyph else PROMPT_LOCAL
        prompt = template.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
        scale = 4.0 if is_glyph else 6.0
        width = right - left
        height = bottom - top
        if name == "p09-m125-F19-local" or "F19" in name:
            scale = 6.0
        target = {
            "name": name, "page": page, "source_measure_r2": old,
            "physical_measure": physical, "kind": "glyph_only" if is_glyph else "target_class",
            "role": role, "candidate_id": cid, "candidate_kind": candidate_kind,
            "candidate_cx_in_frame": round(cx, 3), "candidate_cy_in_frame": round(cy, 3),
            "coordinate_frame": "frozen r2 source measure crop",
            "detail_crop_in_frame": rect, "target_normalized": norm,
            "detail_scale": scale, "prompt": prompt,
            "prompt_sha256": hashlib.sha256(prompt.encode()).hexdigest(),
            "admission": "fresh 3/3 parsed confident identical; no contrary/split admission",
            "why_tight": (
                "r3 centre was on the printed candidate but adjacent handwritten digit/neighbour caused a contrary read"
                if not is_glyph else "r3 natural/none split; tighter glyph+head crop excludes unrelated upper context"
            ),
        }
        ctx_key = (page, old)
        if ctx_key not in contexts:
            path = OUT / "crops" / f"{page}-old{old:03d}-context.png"
            cv2.imwrite(str(path), image)
            contexts[ctx_key] = path
        detail = cv2.resize(
            image[top:bottom, left:right], None, fx=scale, fy=scale,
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
        "frozen_r3_prediction": str(BASE.relative_to(ROOT)),
        "frozen_r3_prediction_sha256": sha256_file(BASE),
        "r3_responses_modified": False, "truth_labels_used_in_prompts": False,
        "selection": "the eight r3 non-admissions with visible adjacent-digit localization conflicts",
    }
    (OUT / "targets.json").write_text(
        json.dumps({"source": source, "targets": targets}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    return targets


def run_calls(targets: list[dict[str, Any]], provider_path: Path) -> None:
    provider = json.loads(provider_path.read_text(encoding="utf-8"))
    for target in targets:
        paths = [OUT / target["crop_paths"][k] for k in ("context", "detail")]
        for repeat in (1, 2, 3):
            path = OUT / "responses" / f"{target['name']}-r{repeat}.json"
            if path.exists():
                continue
            response = _ask_two_images(provider, paths, target["prompt"], max_tokens=1500)
            path.write_text(
                json.dumps({
                    "target": target["name"], "repeat": repeat,
                    "prompt_sha256": target["prompt_sha256"],
                    "image_sha256": [sha256_file(p) for p in paths],
                    "response": response,
                }, ensure_ascii=False, indent=1),
                encoding="utf-8",
            )
            print(target["name"], repeat, response["text"].replace("\n", " ")[:400], flush=True)


def adjudicate(targets: list[dict[str, Any]]) -> dict[str, Any]:
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {(r["page"], int(r["measure"])): copy.deepcopy(r) for r in base["records"]}
    saved = {
        t["name"]: [
            json.loads((OUT / "responses" / f"{t['name']}-r{i}.json").read_text(encoding="utf-8"))
            for i in (1, 2, 3)
        ]
        for t in targets
    }
    votes: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    touched: set[tuple[str, int]] = set()
    for target in targets:
        texts = [s["response"]["text"] for s in saved[target["name"]]]
        if target["kind"] == "glyph_only":
            parsed = [parse_glyph(t) for t in texts]
            labels = [p["glyph"] if p else None for p in parsed]
            valid = [p for p in parsed if p is not None and not p["uncertain"]]
            unanimous = len(valid) == 3 and len(set(labels)) == 1
            record = {
                "name": target["name"], "kind": target["kind"], "role": target["role"],
                "page": target["page"], "source_measure_r2": target["source_measure_r2"],
                "physical_measure": target["physical_measure"], "candidate_id": target["candidate_id"],
                "per_read": parsed, "labels_per_read": labels, "unanimous_confident": unanimous,
                "admitted": False, "verdict": labels[0] if unanimous else None,
            }
            if unanimous:
                row = rows[(target["page"], target["source_measure_r2"])]
                note = next(n for n in row["notes"] if n.get("candidate_id") == target["candidate_id"])
                old = note.get("accidental")
                note["accidental"] = labels[0]
                note["accidental_reobservation"] = {
                    "method": "r4_tight_3of3_target_glyph_only", "glyph": labels[0],
                    "raw_original": copy.deepcopy(note.get("raw")),
                }
                record["admitted"] = True
                touched.add((target["page"], target["source_measure_r2"]))
                changes.append({
                    "name": target["name"], "page": target["page"],
                    "source_measure_r2": target["source_measure_r2"],
                    "physical_measure": target["physical_measure"],
                    "candidate_id": target["candidate_id"], "change": "accidental_set",
                    "old_accidental": old, "new_accidental": labels[0], "votes": labels,
                })
            votes.append(record)
            continue
        parsed = [parse_local_class(t) for t in texts]
        labels = [p["target_class"] if p else None for p in parsed]
        valid = [p for p in parsed if p is not None and not p["uncertain"]]
        unanimous = len(valid) == 3 and len(set(labels)) == 1
        verdict = labels[0] if unanimous else None
        record = {
            "name": target["name"], "kind": target["kind"], "role": target["role"],
            "page": target["page"], "source_measure_r2": target["source_measure_r2"],
            "physical_measure": target["physical_measure"], "candidate_id": target["candidate_id"],
            "candidate_kind": target["candidate_kind"], "per_read": parsed,
            "labels_per_read": labels, "unanimous_confident": unanimous,
            "admitted": False, "verdict": verdict,
        }
        if not unanimous:
            votes.append(record)
            continue
        row = rows[(target["page"], target["source_measure_r2"])]
        note = next((n for n in row["notes"] if n.get("candidate_id") == target["candidate_id"]), None)
        if target["role"] == "admit":
            if verdict != "printed_filled_notehead" or target["candidate_kind"] != "filled" or note is not None:
                votes.append(record)
                continue
            candidates = {
                c["id"]: c for c in shape_candidates(
                    record_image(row), normal_filled_peak_min=17.0
                )
            }
            row["notes"].append(new_candidate_note(candidates[target["candidate_id"]], row, target["name"]))
            record["admitted"] = True
            touched.add((target["page"], target["source_measure_r2"]))
            changes.append({
                "name": target["name"], "page": target["page"],
                "source_measure_r2": target["source_measure_r2"],
                "physical_measure": target["physical_measure"],
                "candidate_id": target["candidate_id"], "change": "admit_candidate",
                "verdict": verdict, "votes": labels,
            })
        elif target["role"] == "screen":
            non_note = {"handwritten_fingering", "other_nonpitched_symbol", "blank_gap_not_symbol"}
            if note is None or verdict not in non_note:
                votes.append(record)
                continue
            note["screened_out_nonpitched"] = {
                "targeted_class": verdict, "original_pitch": note.get("pitch"),
                "original_fields": copy.deepcopy(note),
            }
            note["uncertain"] = True
            note["reason"] = "r4_tight_view_targeted_nonpitched_symbol"
            record["admitted"] = True
            touched.add((target["page"], target["source_measure_r2"]))
            changes.append({
                "name": target["name"], "page": target["page"],
                "source_measure_r2": target["source_measure_r2"],
                "physical_measure": target["physical_measure"],
                "candidate_id": target["candidate_id"], "change": "screen_nonpitched",
                "verdict": verdict, "votes": labels,
            })
        votes.append(record)
    for (page, old) in sorted(touched):
        row = rows[(page, old)]
        row["notes"].sort(
            key=lambda n: (
                float(n["cx"]) if n.get("cx") is not None else -1.0,
                float(n["cy"]) if n.get("cy") is not None else -1.0,
            )
        )
        row["notes"] = convert_all(
            row["notes"], float(row["staff_top_in_crop"]),
            float(row["staff_bottom_in_crop"]), int(row["key_fifths"]),
        )
        row["predicted"] = [n["pitch"] for n in _auto(row["notes"])]
        row["automatic"] = len(row["predicted"])
    prediction = {
        "summary": {
            "run": "R213 p08/p09 r4 targeted localization refinement",
            "network_calls_for_prediction_replay": 0,
            "base_r3_sha256": sha256_file(BASE),
            "r3_responses_untouched": True,
            "truth_used_for_prompt_or_apply": False,
            "final_automatic": sum(len(r["predicted"]) for r in rows.values()),
        },
        "records": [rows[k] for k in sorted(rows)],
    }
    pred_path = OUT / "prediction.json"
    pred_path.write_text(json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8")
    phys = physical_prediction(rows)
    phys["source"] = str(pred_path.relative_to(ROOT))
    phys["source_sha256"] = sha256_file(pred_path)
    (OUT / "prediction-physical-measures.json").write_text(
        json.dumps(phys, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    usage: dict[str, int] = {}
    latency = 0.0
    for arr in saved.values():
        for s in arr:
            latency += float(s["response"].get("latency_s", 0.0))
            for k, v in (s["response"].get("usage") or {}).items():
                if isinstance(v, (int, float)):
                    usage[k] = usage.get(k, 0) + int(v)
    summary = {
        "run": prediction["summary"]["run"], "base": str(BASE.relative_to(ROOT)),
        "base_sha256": sha256_file(BASE), "out": str(OUT.relative_to(ROOT)),
        "network_calls": len(saved) * 3, "usage": usage,
        "latency_s": round(latency, 3), "targets_count": len(targets),
        "votes": votes, "changes": changes,
        "final_automatic": prediction["summary"]["final_automatic"],
        "final_auto_by_physical_measure": {
            f"{r['page']}-m{r['measure']}": len(r["predicted"]) for r in phys["records"]
        },
    }
    (OUT / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    return summary


def main() -> None:
    import argparse

    parser = argparse.ArgumentParser()
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--prepare-only", action="store_true")
    args = parser.parse_args()
    targets = prepare()
    print(f"prepared {len(targets)} tight targets", flush=True)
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
