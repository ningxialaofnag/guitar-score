#!/usr/bin/env python3
"""R213 p10 r4: tighter localization after r3 non-admissions.

The r3 responses stay frozen.  This round gives the residual p10 targets a
fresh three-read round on tighter, target-centred details that exclude the
adjacent handwritten fingering or accidental which distracted r3.  One target
is a tiny filled core on the rim of the already counted hollow G3; unanimous
r3 reads called that point a printed hollow head and geometry shows it is the
same H4 head already present, so it is screened as a duplicate fragment
rather than accepted as a second note.

No truth label, pitch, expected answer or candidate id appears in a prompt.
Split or contrary votes leave the r3 state unchanged.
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
from run_adjacent_next_p10_recovery import (
    BASE as R2_BASE,
    OUT as R3_OUT,
    ROOT,
    _auto,
    convert_all,
    new_candidate_note,
    parse_class,
    record_image,
    sha256_file,
)
from run_p01 import sha256_file as _sha256_file


BASE = R3_OUT / "prediction.json"
OUT = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r4-localization-refinement"
)

PROMPT_LOCAL = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1中紧贴目标的一小块高倍局部放大，里面可能同时出现邻近的手写指法、变音号或邻音。

请只分类图2中位于归一化中心约 (x=__X__, y=__Y__) 的那个局部目标（x=0..1从左到右，y=0..1从上到下）。请以该坐标所在的轮廓为准，不要把紧邻的、更显眼的数字、变音号或邻近符头当作目标。选择以下之一：
- printed_hollow_notehead：一个独立印刷的空心有音高符头；
- printed_filled_notehead：一个独立印刷的实心有音高符头（含独立实心菱形符头）；
- handwritten_fingering：手写指法数字的笔画或其白心；
- other_nonpitched_symbol：其他非音高符号（印刷/手写均可，含调号、升/降/还原号、谱号、文字、休止符等）；
- blank_gap_not_symbol：目标位置只是空白，或由邻近谱线/符干/符梁围成，或只是某个既有符头的边缘/内孔，不是独立的印刷/手写音符或符号。

印刷的实心/空心菱形符头可能被五线谱、加线或符干穿过或遮住一小段边缘；若综合完整轮廓仍可确认它是独立的音高符头，请选对应的 printed_*_notehead，而不要仅因附近有横线或像某种变音号就误归为非音高。手写指法0/1/2/3/4是细长单笔或弯笔，不是倾斜的实心菱形块。
只依据可见墨迹，不按音名、和声、弹奏法、预期音数或作品记忆推断；确实看不清才 uncertain=true。
只输出一个合法JSON：
{"target_class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol|blank_gap_not_symbol","digit":null,"uncertain":false,"note":"简短所见"}"""


# name, measure, candidate id, role, tight rect [left, top, right, bottom]
SPECS = [
    ("p10-m137-F0-local", 137, "F0", "admit", [585, 335, 685, 445]),
    ("p10-m138-F11-local", 138, "F11", "admit", [1290, 130, 1415, 250]),
    ("p10-m138-F17-local", 138, "F17", "admit", [1450, 145, 1555, 255]),
    ("p10-m141-F13-local", 141, "F13", "admit", [1140, 140, 1235, 240]),
    ("p10-m143-H2-local", 143, "H2", "resolve", [315, 535, 400, 630]),
    ("p10-m144-H1-gap", 144, "H1", "screen", [625, 350, 680, 420]),
    ("p10-m146-X1-local", 146, "X1", "admit", [20, 110, 170, 230]),
]

# Same hollow G3 symbol, already represented by automatic H4:
# r3 3/3 called F176's ink a printed hollow notehead; centre distance is
# 16.80 px while one staff step is 19.00 px and F176 is only a tiny rim core
# (15x9 px, area 72).  It is not an independent second head.
DUPLICATE_FRAGMENT = {
    "name": "p10-m137-F176-duplicate-fragment",
    "measure": 137,
    "candidate_id": "F176",
    "neighbor_existing_hollow_id": "H4",
    "max_center_distance_px": 17.0,
    "max_candidate_area_px": 80,
}


def _r3_candidate(name: str) -> dict[str, Any] | None:
    p = R3_OUT / "targets.json"
    if not p.exists():
        return None
    data = json.loads(p.read_text(encoding="utf-8"))
    for target in data["targets"]:
        if target["name"] == name:
            return copy.deepcopy(target["candidate"])
    return None


def prepare() -> list[dict[str, Any]]:
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "crops").mkdir(exist_ok=True)
    (OUT / "responses").mkdir(exist_ok=True)
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {int(r["measure"]): r for r in base["records"]}
    targets: list[dict[str, Any]] = []
    for name, measure, cid, role, rect in SPECS:
        row = rows[measure]
        image = record_image(row)
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        if role == "admit":
            if note is not None:
                raise AssertionError((name, "already admitted in r3"))
            candidates = {c["id"]: c for c in shape_candidates(image, normal_filled_peak_min=17.0)}
            candidate = candidates.get(cid) or _r3_candidate(name) or _r3_candidate(name.replace("-local", ""))
            if candidate is None:
                raise AssertionError((name, "missing candidate"))
        else:
            if note is None:
                raise AssertionError((name, "no existing note"))
            candidate = note
        cx, cy = float(candidate["cx"]), float(candidate["cy"])
        left, top, right, bottom = rect
        if not (left <= cx < right and top <= cy < bottom):
            raise AssertionError((name, "target outside tight rect", cx, cy, rect))
        norm = [round((cx - left) / (right - left), 4), round((cy - top) / (bottom - top), 4)]
        prompt = PROMPT_LOCAL.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
        ctx_path = OUT / "crops" / f"p10-m{measure:03d}-context.png"
        if not ctx_path.exists():
            cv2.imwrite(str(ctx_path), image)
        detail = cv2.resize(
            image[top:bottom, left:right],
            None,
            fx=6.0,
            fy=6.0,
            interpolation=cv2.INTER_CUBIC,
        )
        detail_path = OUT / "crops" / f"{name}-detail.png"
        cv2.imwrite(str(detail_path), detail)
        target = {
            "name": name,
            "page": "p10",
            "measure": measure,
            "candidate_id": cid,
            "role": role,
            "candidate_kind": ("filled" if role == "admit" else ("hollow" if role == "resolve" else "hollow")),
            "shape_source": candidate.get("shape_source"),
            "candidate": candidate,
            "candidate_cx_in_frame": round(cx, 3),
            "candidate_cy_in_frame": round(cy, 3),
            "coordinate_frame": "frozen r3 source measure crop",
            "detail_crop_in_frame": rect,
            "target_normalized": norm,
            "detail_scale": 6.0,
            "prompt": prompt,
            "prompt_sha256": hashlib.sha256(prompt.encode()).hexdigest(),
            "admission": "fresh 3/3 parsed confident identical; no contrary/split admission",
            "why_tight": "r3 localizer was distracted by adjacent handwritten fingering or accidental",
            "crop_paths": {
                "context": str(ctx_path.relative_to(OUT)),
                "detail": str(detail_path.relative_to(OUT)),
            },
            "crop_hashes": {
                "context": sha256_file(ctx_path),
                "detail": sha256_file(detail_path),
            },
        }
        targets.append(target)
    (OUT / "targets.json").write_text(
        json.dumps(
            {
                "source": {
                    "frozen_r3_prediction": str(BASE.relative_to(ROOT)),
                    "frozen_r3_prediction_sha256": sha256_file(BASE),
                },
                "targets": targets,
                "deterministic_duplicate_fragment": DUPLICATE_FRAGMENT,
            },
            ensure_ascii=False,
            indent=1,
        ),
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
            print(target["name"], repeat, response["text"].replace("\n", " ")[:300], flush=True)


def adjudicate(targets: list[dict[str, Any]]) -> dict[str, Any]:
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {int(r["measure"]): copy.deepcopy(r) for r in base["records"]}
    votes_by_target: dict[str, list[dict[str, Any]]] = {}
    vote_records: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    touched: set[int] = set()
    for target in targets:
        vs = []
        for repeat in (1, 2, 3):
            path = OUT / "responses" / f"{target['name']}-r{repeat}.json"
            vs.append(json.loads(path.read_text(encoding="utf-8")))
        votes_by_target[target["name"]] = vs
        texts = [v["response"]["text"] for v in vs]
        parsed = [parse_class(t) for t in texts]
        labels = [p["target_class"] if p else None for p in parsed]
        valid = [p for p in parsed if p is not None and not p["uncertain"]]
        unanimous = len(valid) == 3 and len(set(labels)) == 1
        verdict = labels[0] if unanimous else None
        record = {
            "name": target["name"],
            "role": target["role"],
            "measure": target["measure"],
            "candidate_id": target["candidate_id"],
            "per_read": parsed,
            "labels_per_read": labels,
            "unanimous_confident": unanimous,
            "admitted": False,
            "verdict": verdict,
        }
        if not unanimous:
            vote_records.append(record)
            continue
        row = rows[int(target["measure"])]
        cid = target["candidate_id"]
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        if target["role"] == "admit":
            if note is not None or verdict != "printed_filled_notehead":
                vote_records.append(record)
                continue
            row["notes"].append(new_candidate_note(target["candidate"], row, target["name"]))
            change_kind = "admit_existing_candidate_tight_localization"
        elif target["role"] == "resolve":
            if note is None or verdict != "printed_hollow_notehead":
                vote_records.append(record)
                continue
            note["model_raw_uncertain"] = bool((note.get("raw") or {}).get("uncertain"))
            note["uncertain"] = False
            note.pop("reason", None)
            note["uncertainty_resolution"] = "targeted_r4_3of3 " + verdict
            change_kind = "resolve_uncertain_hollow"
        elif target["role"] == "screen":
            if note is None or verdict not in {
                "handwritten_fingering", "other_nonpitched_symbol", "blank_gap_not_symbol"
            }:
                vote_records.append(record)
                continue
            note["screened_out_nonpitched"] = {
                "targeted_class": verdict,
                "original_pitch": note.get("pitch"),
                "original_filled_fields": copy.deepcopy(note),
            }
            note["uncertain"] = True
            note["reason"] = "targeted_r4_nonpitched_or_duplicate_fragment"
            change_kind = "screen_nonpitched_or_duplicate_fragment"
        else:
            raise AssertionError(target["role"])
        touched.add(int(target["measure"]))
        record["admitted"] = True
        record["apply"] = change_kind
        vote_records.append(record)
        changes.append(
            {
                "name": target["name"],
                "measure": target["measure"],
                "candidate_id": cid,
                "change": change_kind,
                "verdict": verdict,
                "votes": labels,
            }
        )

    # Deterministic duplicate-fragment guard, based on r3 unanimous semantics
    # plus the already admitted hollow note and pixel geometry.
    r3_summary = json.loads((R3_OUT / "summary.json").read_text(encoding="utf-8"))
    r3_votes = {v["name"]: v for v in r3_summary["votes"]}
    f176_vote = r3_votes["p10-m137-F176"]
    if not (
        f176_vote["unanimous_confident"]
        and f176_vote["verdict"] == "printed_hollow_notehead"
    ):
        raise AssertionError("r3 F176 semantic check missing")
    row = rows[int(DUPLICATE_FRAGMENT["measure"])]
    frag = next(
        (n for n in row["notes"] if n.get("candidate_id") == DUPLICATE_FRAGMENT["candidate_id"]),
        None,
    )
    hollow = next(
        (n for n in row["notes"] if n.get("candidate_id") == DUPLICATE_FRAGMENT["neighbor_existing_hollow_id"]),
        None,
    )
    if frag is None or hollow is None or frag.get("uncertain") or hollow.get("uncertain"):
        raise AssertionError("duplicate fragment state changed")
    distance = ((float(frag["cx"]) - float(hollow["cx"])) ** 2 + (float(frag["cy"]) - float(hollow["cy"])) ** 2) ** 0.5
    area = int((frag.get("measurement") or {}).get("core_area") or 999)
    if not (distance <= DUPLICATE_FRAGMENT["max_center_distance_px"] and area <= DUPLICATE_FRAGMENT["max_candidate_area_px"]):
        raise AssertionError(("duplicate geometry no longer holds", distance, area))
    frag["screened_out_nonpitched"] = {
        "targeted_class": "duplicate_fragment_on_existing_hollow",
        "original_pitch": frag.get("pitch"),
        "original_filled_fields": copy.deepcopy(frag),
        "center_distance_to_existing_hollow_px": round(distance, 3),
        "core_area": area,
        "r3_votes_all_printed_hollow": True,
    }
    frag["uncertain"] = True
    frag["reason"] = "duplicate_tiny_core_on_same_hollow_head"
    touched.add(int(DUPLICATE_FRAGMENT["measure"]))
    changes.append(
        {
            "name": DUPLICATE_FRAGMENT["name"],
            "measure": DUPLICATE_FRAGMENT["measure"],
            "candidate_id": DUPLICATE_FRAGMENT["candidate_id"],
            "change": "screen_duplicate_fragment",
            "verdict": "same_head_as_existing_H4",
            "votes": f176_vote["labels_per_read"],
            "center_distance_px": round(distance, 3),
        }
    )

    for measure in sorted(touched):
        row = rows[measure]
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
            "run": "R213 p10 r4 tighter localization refinement",
            "network_calls_for_prediction_replay": 0,
            "base_r3_sha256": sha256_file(BASE),
            "truth_used_for_prompt_or_apply": False,
            "final_automatic": sum(len(r["predicted"]) for r in rows.values()),
        },
        "records": [rows[m] for m in sorted(rows)],
    }
    (OUT / "prediction.json").write_text(
        json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    usage: dict[str, int] = {}
    latency = 0.0
    for arr in votes_by_target.values():
        for saved in arr:
            latency += float(saved["response"].get("latency_s", 0.0))
            for key, value in (saved["response"].get("usage") or {}).items():
                if isinstance(value, (int, float)):
                    usage[key] = usage.get(key, 0) + int(value)
    summary = {
        "run": "R213 p10 r4 tighter localization refinement",
        "base": str(BASE.relative_to(ROOT)),
        "base_sha256": sha256_file(BASE),
        "out": str(OUT.relative_to(ROOT)),
        "network_calls": len(targets) * 3,
        "usage": usage,
        "latency_s": round(latency, 3),
        "targets_count": len(targets),
        "votes": vote_records,
        "changes": changes,
        "final_automatic": prediction["summary"]["final_automatic"],
    }
    (OUT / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    return summary


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--prepare-only", action="store_true")
    args = parser.parse_args()
    targets = prepare()
    print(f"prepared {len(targets)} tighter targets", flush=True)
    if args.prepare_only:
        return
    if args.provider:
        run_calls(targets, args.provider)
    expected = len(targets) * 3
    got = len(list((OUT / "responses").glob("*.json")))
    if got != expected:
        raise FileNotFoundError(f"responses incomplete: {got}/{expected}")
    summary = adjudicate(targets)
    print(
        json.dumps(
            {
                k: summary[k]
                for k in ("network_calls", "usage", "latency_s", "final_automatic")
            },
            ensure_ascii=False,
        )
    )
    for vote in summary["votes"]:
        print(vote["name"], vote["labels_per_read"], vote["admitted"])
    for change in summary["changes"]:
        print("CHANGE", change)


if __name__ == "__main__":
    main()
