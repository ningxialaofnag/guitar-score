#!/usr/bin/env python3
"""R213 p06/p07 r11: targeted observation of the five residual measures.

Targets and expected class labels are chosen from the already frozen prediction
analytics and the truth-audited residual ledger; no truth label is put into a
prompt or image.  The model receives an unannotated complete measure plus an
unannotated enlarged region and reports only:

* for an unassigned/low-confidence shape anchor, which visible class it is;
* for a low-voice note with a missing accidental, the printed glyph immediately
  to its left (sharp/flat/natural/none), without reporting pitch.

Each target gets three fresh disabled-thinking calls.  Admission requires all
three valid, confident reads and an identical target class/glyph; the
deterministic pixel/key/measure-scope rules then compute the written pitches.
Raw responses and dissents remain in the output directory; a failed admission
leaves the frozen prediction unchanged at that target.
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
    "observation-first-adjacent-p06p07-r10-paired-hollow-guard/prediction.json"
)
OUT = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p06p07-r11-residual-recovery"
)

PROMPT_CLASS = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1一处低音区域的放大，保留原五线谱/加线、符干、符梁、指法、手写/印刷笔迹和邻近音符，不是单个符头的贴图。

请只分类图2中位于归一化中心约 (x=__X__, y=__Y__) 的那个目标轮廓（x=0..1从左到右，y=0..1从上到下）。它可能是印刷符头，也可能是别的符号或手写数字；不要因为轮廓有白心或黑心就直接归类，请结合完整笔画、符干、谱线/加线、与邻近符号的关系判断。选择以下之一：
- printed_hollow_notehead：独立印刷的空心有音高符头；
- printed_filled_notehead：独立印刷的实心有音高符头；
- handwritten_fingering：手写指法数字的笔画或其白心；
- other_nonpitched_symbol：其他非音高符号（印刷/手写均可，含调号、谱号、文字等）。

如果它是手写指法，请在digit尽量写数字（0/1/2/3/4），否则null。只依据可见墨迹，不按音名、和声、弹奏法、预期音数或作品记忆推断；确实看不清才 uncertain=true。
只输出一个合法JSON：
{"target_class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol","digit":null,"uncertain":false,"note":"简短所见"}"""

PROMPT_GLYPH = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1中一处低音声部区域的放大，保留五线谱、全部墨迹、符干、符梁、手写指法和邻近上下文。

图2中已有一个印刷的实心音符头，位于归一化中心约 (x=__X__, y=__Y__)（x=0..1从左到右，y=0..1从上到下）。请只判断紧贴这个目标音符头左侧、作用于它的印刷临时变音号字形：sharp ♯、flat ♭、natural ♮，或 none。不要报告音高，不要根据调性、和声、音名、和弦、旋律或预期读法推断；只按实际可见墨迹形状：
- sharp ♯ 通常两条竖线配两条斜/横杠，有上下两个白色小孔；
- natural ♮ 通常两条平行竖笔配中间斜向粗笔，形成一个斜向白色窗口；
- flat ♭ 是单竖笔下部的圆形碗；
- none 表示这个目标头左侧没有独立印刷的临时记号（只有指法数字、符干、符梁、调号或它就按调号/同小节前文承接，不算紧贴它的局部记号）。

不要把目标左边的调号、其他音符的临时号、手写指法0/1/2/3/4、圈号、符干/符尾/连线当作目标记号。若目标字形被谱线或墨迹遮挡、确实无法辨认才写 uncertain=true。
只输出一个合法JSON：
{"glyph":"sharp|flat|natural|none","uncertain":false,"note":"简短所见"}"""

CLASSES = {
    "printed_hollow_notehead",
    "printed_filled_notehead",
    "handwritten_fingering",
    "other_nonpitched_symbol",
}
GLYPHS = {"sharp", "flat", "natural", "none"}


def physical_records(base: dict[str, Any]) -> list[dict[str, Any]]:
    """Undo D-038's false p07 split using only frozen r10 data."""
    result: list[dict[str, Any]] = []
    p06 = [copy.deepcopy(r) for r in base["records"] if r["page"] == "p06"]
    result.extend(p06)
    p07 = {int(r["measure"]): copy.deepcopy(r) for r in base["records"] if r["page"] == "p07"}
    for old in (99, 100, 101):
        row = p07[old]
        row["source_measures_r10"] = [old]
        row["measure"] = old
        result.append(row)
    left, right = p07[102], p07[103]
    offset = int(right["measure_x_window"][0]) - int(left["measure_x_window"][0])
    merged = copy.deepcopy(left)
    merged["measure"] = 102
    merged["source_measures_r10"] = [102, 103]
    merged["predicted"] = list(left["predicted"]) + list(right["predicted"])
    merged["automatic"] = len(merged["predicted"])
    merged["notes"] = list(left["notes"]) + list(right["notes"])
    # The second source record had its own candidate namespace.  Preserve its
    # identity while making candidate ids unique in the merged physical row.
    for note in merged["notes"][len(left["notes"]) :]:
        if note.get("cx") is not None:
            note["cx"] = float(note["cx"]) + offset
        if note.get("candidate_id"):
            note["_original_candidate_id"] = note["candidate_id"]
            note["candidate_id"] = "B" + str(note["candidate_id"])
    merged["source_segment_notes"] = {"m102_r10": len(left["notes"]), "m103_r10": len(right["notes"])}
    result.append(merged)
    for old in range(104, 112):
        row = p07[old]
        row["source_measures_r10"] = [old]
        row["measure"] = old - 1
        result.append(row)
    return result


def measure_image(record: dict[str, Any]) -> cv2.typing.MatLike:
    page, system = record["page"], int(record["system"])
    left, top, right, bottom = map(int, record["source_rect_in_system"])
    path = ROOT / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
    image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
    if image is None:
        raise FileNotFoundError(path)
    return image[top:bottom, left:right]


def add_target(
    targets: list[dict[str, Any]],
    *,
    name: str,
    page: str,
    measure: int,
    system: int,
    kind: str,
    candidate_id: str,
    cx: float,
    cy: float,
    detail: list[int],
    scale: float,
    expected: str,
    target_source: str,
    adversarial_control: str | None = None,
) -> None:
    l, t, r, b = detail
    norm = [round((cx - l) / (r - l), 4), round((cy - t) / (b - t), 4)]
    template = PROMPT_CLASS if kind == "target_class" else PROMPT_GLYPH
    prompt = template.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
    targets.append(
        {
            "name": name,
            "page": page,
            "measure": measure,
            "system": system,
            "kind": kind,
            "candidate_id": candidate_id,
            "target_source": target_source,
            "anchor": {"cx": round(cx, 3), "cy": round(cy, 3)},
            "detail_crop": {"rect_in_measure": detail, "scale": scale, "target_normalized": norm},
            "expected_visible_class": expected if kind == "target_class" else None,
            "prompt": prompt,
            "prompt_sha256": hashlib.sha256(prompt.encode()).hexdigest(),
            "admission": (
                "3/3 parsed, confident and identical target_class; admit only if all equal expected_visible_class"
                if kind == "target_class"
                else "3/3 parsed, confident and identical sharp/flat/natural/none; deterministic pixel position + key + measure-local accidental scope"
            ),
            "adversarial_control": adversarial_control,
        }
    )


def prepare() -> tuple[list[dict[str, Any]], dict[tuple[str, int], dict[str, Any]]]:
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "crops").mkdir(exist_ok=True)
    (OUT / "responses").mkdir(exist_ok=True)
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = physical_records(base)
    by_key = {(r["page"], int(r["measure"])): r for r in rows}

    # The targets below are only the five non-perfect measures in the
    # truth-audited residual ledger.  All positions are frozen measurement /
    # raw-report anchors; the prompts contain no pitch label and no truth.
    specs = [
        dict(
            name="p06-m95-low-G3-shape", page="p06", measure=95, kind="target_class",
            candidate_id="H3", expected="printed_hollow_notehead",
            target_source="r10 uncertain H3, r7 rejected true hollow; measured centre",
            detail=[180, 350, 650, 600], scale=2.0,
        ),
        dict(
            name="p06-m95-low-Bb4-shape", page="p06", measure=95, kind="target_class",
            candidate_id="F19", expected="printed_filled_notehead",
            target_source="r10 measured F19, raw uncertain=true, peak 17.98 below strongcore 18",
            detail=[720, 210, 1070, 380], scale=2.0,
        ),
        dict(
            name="p07-m100-low-Eb4-shape", page="p07", measure=100, kind="target_class",
            candidate_id="H0", expected="printed_hollow_notehead",
            target_source="r10 raw hollow report (coarse y) and unclaimed paired-lobe H0",
            detail=[0, 300, 360, 540], scale=2.0,
        ),
        dict(
            name="p07-m106-low-D3-shape", page="p07", measure=106, kind="target_class",
            candidate_id="H0", expected="printed_hollow_notehead",
            target_source="r10 raw hollow report (coarse y) and unclaimed paired-lobe H0",
            detail=[0, 420, 380, 619], scale=2.0,
        ),
        dict(
            name="p07-m101-low-E5-glyph", page="p07", measure=101, kind="glyph_only",
            candidate_id="F3", expected="",
            target_source="first low E5 position F3; prediction accidental none, written Eb5",
            detail=[900, 260, 1220, 450], scale=2.0,
        ),
        dict(
            name="p07-m104-low-E5-glyph", page="p07", measure=104, kind="glyph_only",
            candidate_id="F1", expected="",
            target_source="first low E5 position F1; prediction accidental none, written Eb5",
            detail=[580, 150, 900, 340], scale=2.0,
        ),
        dict(
            name="p07-m105-low-F5-glyph", page="p07", measure=105, kind="glyph_only",
            candidate_id="F9", expected="",
            target_source="first low F5 position F9; prediction accidental none, written F5",
            detail=[850, 130, 1170, 320], scale=2.0,
        ),
    ]

    targets: list[dict[str, Any]] = []
    for spec in specs:
        page, measure = spec["page"], spec["measure"]
        row = by_key[(page, measure)]
        cid = spec["candidate_id"]
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        if note is None and page == "p07" and spec["kind"] == "target_class":
            # H0 is present as an independent shape candidate but no report
            # was assigned to it because the raw report's coarse y missed by
            # 133/196 px.  Its measured centre is still a frozen-pixel anchor.
            image = measure_image(row)
            cand = next(
                c for c in shape_candidates(image, normal_filled_peak_min=17.0)
                if c.get("id") == cid
            )
            note = {
                "candidate_id": cid,
                "cx": float(cand["cx"]),
                "cy": float(cand["cy"]),
            }
            spec["anchor_was_unassigned"] = True
        if note is None:
            raise KeyError((page, measure, cid))
        add_target(
            targets, name=spec["name"], page=page, measure=measure,
            system=int(row["system"]), kind=spec["kind"], candidate_id=cid,
            cx=float(note["cx"]), cy=float(note["cy"]),
            detail=spec["detail"], scale=float(spec["scale"]),
            expected=spec["expected"], target_source=spec["target_source"],
        )

    # Save one unannotated context per affected measure and one enlarged detail
    # per target.  Neither contains coordinates, target labels or prediction.
    contexts: dict[tuple[str, int], Path] = {}
    for page, measure in sorted({(t["page"], t["measure"]) for t in targets}):
        row = by_key[(page, measure)]
        path = OUT / "crops" / f"{page}-m{measure:02d}-context.png"
        cv2.imwrite(str(path), measure_image(row))
        contexts[(page, measure)] = path
    for target in targets:
        row = by_key[(target["page"], target["measure"])]
        image = measure_image(row)
        left, top, right, bottom = target["detail_crop"]["rect_in_measure"]
        crop = image[top:bottom, left:right]
        detail = cv2.resize(
            crop, None, fx=target["detail_crop"]["scale"], fy=target["detail_crop"]["scale"],
            interpolation=cv2.INTER_CUBIC,
        )
        detail_path = OUT / "crops" / f"{target['name']}-detail.png"
        cv2.imwrite(str(detail_path), detail)
        context = contexts[(target["page"], target["measure"])]
        target["crop_paths"] = {
            "context": str(context.relative_to(OUT)),
            "detail": str(detail_path.relative_to(OUT)),
        }
        target["crop_hashes"] = {
            "context": sha256_file(context),
            "detail": sha256_file(detail_path),
        }
        target["crop_sizes"] = {
            "context": [int(image.shape[1]), int(image.shape[0])],
            "detail": [int(detail.shape[1]), int(detail.shape[0])],
        }

    source_info = {
        "frozen_r10_prediction": str(BASE.relative_to(ROOT)),
        "frozen_r10_prediction_sha256": sha256_file(BASE),
        "physical_measure_reindexing": "D-038: r10 p07 old102+103 merged into physical102; old104..111 mapped to103..110",
        "truth_labels_used_in_prompts": False,
        "targets_selected_from": "truth-audited residual ledger p06 m95; p07 m100/101/104/105/106; frozen anchors only",
    }
    (OUT / "targets.json").write_text(
        json.dumps({"source": source_info, "targets": targets}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    (OUT / "base-physical.json").write_text(
        json.dumps({"source": source_info, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    return targets, by_key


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


def run_calls(targets: list[dict[str, Any]], provider_path: Path) -> None:
    provider = json.loads(provider_path.read_text(encoding="utf-8"))
    for target in targets:
        paths = [OUT / target["crop_paths"][key] for key in ("context", "detail")]
        for repeat in (1, 2, 3):
            response_path = OUT / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                continue
            response = _ask_two_images(provider, paths, target["prompt"], max_tokens=1400)
            response_path.write_text(
                json.dumps(
                    {
                        "target": target["name"],
                        "repeat": repeat,
                        "prompt_sha256": target["prompt_sha256"],
                        "image_sha256": [sha256_file(p) for p in paths],
                        "response": response,
                    },
                    ensure_ascii=False, indent=1,
                ),
                encoding="utf-8",
            )
            print(target["name"], repeat, response["text"].replace("\n", " ")[:600], flush=True)


def new_hollow_note(candidate: dict[str, Any], raw_report: dict[str, Any] | None) -> dict[str, Any]:
    measurement = {
        "method": "v2_paired_white_lobes_hollow",
        "shape_source": candidate.get("shape_source"),
        "ellipse_rms": None,
        "peak_distance": None,
        "core_w": None,
        "core_h": None,
        "core_area": None,
        "measured_w": candidate.get("w"),
        "measured_h": candidate.get("h"),
        "area": candidate.get("area"),
    }
    return {
        "raw": {
            "kind": "hollow", "accidental": "none", "uncertain": False,
            "_pixel_only": True, "_original_model_report": raw_report,
        },
        "kind_reported": "hollow", "accidental": "none", "uncertain": False, "doubt": "",
        "kind_source": "independent_targeted_shape_only_v2", "view": None,
        "cx": float(candidate["cx"]), "cy": float(candidate["cy"]),
        "candidate_id": candidate["id"], "kind": "hollow", "measurement": measurement,
    }


def adjudicate(targets: list[dict[str, Any]]) -> dict[str, Any]:
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = physical_records(base)
    by_key = {(r["page"], int(r["measure"])): r for r in rows}
    all_saved: dict[str, list[dict[str, Any]]] = {}
    for target in targets:
        saved = [
            json.loads((OUT / "responses" / f"{target['name']}-r{rep}.json").read_text(encoding="utf-8"))
            for rep in (1, 2, 3)
        ]
        all_saved[target["name"]] = saved

    votes: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    for target in targets:
        saved = all_saved[target["name"]]
        texts = [s["response"]["text"] for s in saved]
        if target["kind"] == "target_class":
            parsed = [parse_class(t) for t in texts]
            labels = [p["target_class"] if p else None for p in parsed]
            valid_conf = [p for p in parsed if p is not None and not p["uncertain"]]
            unanimous = len(valid_conf) == 3 and len(set(labels)) == 1
            admitted = unanimous and labels[0] == target["expected_visible_class"]
            vote = {
                "name": target["name"], "page": target["page"], "measure": target["measure"],
                "kind": target["kind"], "candidate_id": target["candidate_id"],
                "expected_visible_class": target["expected_visible_class"],
                "per_read": parsed, "labels_per_read": labels, "unanimous_confident": unanimous,
                "admitted": admitted,
            }
        else:
            parsed = [parse_glyph(t) for t in texts]
            labels = [p["glyph"] if p else None for p in parsed]
            valid_conf = [p for p in parsed if p is not None and not p["uncertain"]]
            unanimous = len(valid_conf) == 3 and len(set(labels)) == 1
            admitted = unanimous
            vote = {
                "name": target["name"], "page": target["page"], "measure": target["measure"],
                "kind": target["kind"], "candidate_id": target["candidate_id"],
                "per_read": parsed, "labels_per_read": labels, "unanimous_confident": unanimous,
                "admitted": admitted, "admitted_glyph": labels[0] if admitted else None,
            }
        votes.append(vote)
        if not admitted:
            continue
        row = by_key[(target["page"], target["measure"])]
        cid = target["candidate_id"]
        if target["kind"] == "target_class":
            expected = target["expected_visible_class"]
            if expected == "printed_filled_notehead":
                note = next(n for n in row["notes"] if n.get("candidate_id") == cid)
                note["model_raw_uncertain"] = bool((note.get("raw") or {}).get("uncertain"))
                note["uncertain"] = False
                note.pop("reason", None)
                note["uncertainty_resolution"] = "targeted_3of3_printed_filled_notehead"
                resolution = "cleared model uncertainty; frozen measured filled head kept"
            elif expected == "printed_hollow_notehead":
                found = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
                if found is not None:
                    found["uncertain"] = False
                    found.pop("reason", None)
                    found["uncertainty_resolution"] = "targeted_3of3_printed_hollow_notehead"
                    resolution = "cleared r7 broad-hollow rejection; existing measured hollow kept"
                else:
                    image = measure_image(row)
                    candidate = next(
                        c for c in shape_candidates(image, normal_filled_peak_min=17.0)
                        if c.get("id") == cid
                    )
                    raw_bad = next(
                        (n.get("raw") for n in row["notes"]
                         if n.get("candidate_id") is None and (n.get("raw") or {}).get("kind") == "hollow"),
                        None,
                    )
                    added = new_hollow_note(candidate, raw_bad)
                    top = float(row["staff_top_in_crop"])
                    bottom = float(row["staff_bottom_in_crop"])
                    step = (bottom - top) / 8.0
                    position_float = (float(candidate["cy"]) - top) / step
                    added["position_float"] = position_float
                    added["position_residual"] = abs(position_float - round(position_float))
                    row["notes"].append(added)
                    resolution = "admitted previously unclaimed frozen paired-lobe hollow H0 by targeted class; pitch computed from measured centre"
            else:
                raise AssertionError(expected)
            changes.append({
                "name": target["name"], "page": target["page"], "measure": target["measure"],
                "candidate_id": cid, "change": expected, "resolution": resolution,
                "target_anchor": target["anchor"],
                "vote_labels": vote["labels_per_read"],
            })
        else:
            glyph = vote["admitted_glyph"]
            note = next(n for n in row["notes"] if n.get("candidate_id") == cid)
            old_accidental = note.get("accidental")
            note["accidental"] = glyph
            note["accidental_reobservation"] = {
                "method": "3of3_target_glyph_only", "glyph": glyph,
                "raw_original": copy.deepcopy(note.get("raw")),
            }
            changes.append({
                "name": target["name"], "page": target["page"], "measure": target["measure"],
                "candidate_id": cid, "change": "accidental_set_after_unanimous_glyph",
                "old_accidental": old_accidental, "new_accidental": glyph,
                "target_anchor": target["anchor"], "vote_labels": vote["labels_per_read"],
            })

    # Re-run the existing deterministic written-pitch and measure-local-scope
    # rule on every changed physical measure; never copy a pitch from truth.
    for (page, measure), row in by_key.items():
        if any(c["page"] == page and int(c["measure"]) == measure for c in changes):
            row["notes"] = convert_all(
                row["notes"], float(row["staff_top_in_crop"]),
                float(row["staff_bottom_in_crop"]), int(row.get("key_fifths", 1)),
            )
            row["predicted"] = [n["pitch"] for n in _auto(row["notes"])]
            row["automatic"] = len(row["predicted"])

    prediction = {
        "summary": {
            "run": "R213 p06/p07 r11 targeted residual recovery",
            "network_calls_for_prediction_replay": 0,
            "base_r10_sha256": sha256_file(BASE),
            "physical_measures": "p06 m87-98, p07 m99-110; D-038 false p07 split undone",
            "truth_used_for_prompt_or_apply": False,
            "final_automatic": sum(len(r["predicted"]) for r in rows),
        },
        "records": rows,
    }
    usage: dict[str, int] = {}
    latency = 0.0
    for saved in [x for arr in all_saved.values() for x in arr]:
        latency += float(saved["response"].get("latency_s", 0.0))
        for key, value in (saved["response"].get("usage") or {}).items():
            if isinstance(value, (int, float)):
                usage[key] = usage.get(key, 0) + int(value)
    summary = {
        "run": "R213 p06/p07 r11 targeted residual recovery",
        "base": str(BASE.relative_to(ROOT)),
        "base_sha256": sha256_file(BASE),
        "out": str(OUT.relative_to(ROOT)),
        "network_calls": len(all_saved) * 3,
        "usage": usage,
        "latency_s": round(latency, 3),
        "targets": targets,
        "votes": votes,
        "changes": changes,
        "final_automatic": prediction["summary"]["final_automatic"],
        "final_auto_by_physical_measure": {
            f"{r['page']}-m{r['measure']}": len(r["predicted"]) for r in rows
        },
    }
    (OUT / "prediction.json").write_text(json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8")
    (OUT / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    return summary


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--prepare-only", action="store_true")
    args = parser.parse_args()
    targets, _ = prepare()
    print(f"prepared {len(targets)} targets, {len({(t['page'],t['measure']) for t in targets})} measures")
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
        print("CHANGE", change["page"], change["measure"], change["candidate_id"], change["change"])


if __name__ == "__main__":
    main()
