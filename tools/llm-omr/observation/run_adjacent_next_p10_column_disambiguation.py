#!/usr/bin/env python3
"""R213 p10 r5: isolate the remaining m146 diamond head from nearby marks.

r3/r4 both had two confident printed-notehead votes and one contrary vote for
the second diamond in the final left chord column.  r4's six-times crop still
included the neighbouring printed "1".  This round keeps all r1-r4 evidence
frozen and shows only a fresh tighter detail around the dark diamond itself,
inside the full-measure context.  The 3/3 parsed-confident-unanimous rule is
unchanged and only a unanimous printed_filled_notehead result admits it.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from pathlib import Path
from typing import Any

import cv2

from run_adjacent_next_contextual_accidental import _ask_two_images
from run_adjacent_next_p10_recovery import (
    ROOT,
    _auto,
    convert_all,
    new_candidate_note,
    parse_class,
    record_image,
    sha256_file,
)
from run_adjacent_next_p10_refinement import PROMPT_LOCAL


BASE = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r4-localization-refinement/prediction.json"
)
R3_TARGETS = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r3-residual-recovery/targets.json"
)
OUT = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r5-column-disambiguation"
)
RECT = [55, 120, 125, 205]
NAME = "p10-m146-X1-isolated"


def prepare() -> dict[str, Any]:
    (OUT / "crops").mkdir(parents=True, exist_ok=True)
    (OUT / "responses").mkdir(exist_ok=True)
    base = json.loads(BASE.read_text(encoding="utf-8"))
    row = next(r for r in base["records"] if int(r["measure"]) == 146)
    image = record_image(row)
    old = json.loads(R3_TARGETS.read_text(encoding="utf-8"))
    candidate = copy.deepcopy(
        next(t["candidate"] for t in old["targets"] if t["name"] == "p10-m146-X1")
    )
    cx, cy = float(candidate["cx"]), float(candidate["cy"])
    left, top, right, bottom = RECT
    if not (left <= cx < right and top <= cy < bottom):
        raise AssertionError("target outside isolated rect")
    norm = [round((cx - left) / (right - left), 4), round((cy - top) / (bottom - top), 4)]
    prompt = PROMPT_LOCAL.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
    ctx = OUT / "crops" / "p10-m146-context.png"
    detail = OUT / "crops" / f"{NAME}-detail.png"
    cv2.imwrite(str(ctx), image)
    detail_img = cv2.resize(
        image[top:bottom, left:right], None, fx=8.0, fy=8.0, interpolation=cv2.INTER_CUBIC
    )
    cv2.imwrite(str(detail), detail_img)
    target = {
        "name": NAME,
        "page": "p10",
        "measure": 146,
        "candidate_id": "X1",
        "candidate": candidate,
        "role": "admit",
        "candidate_cx_in_frame": round(cx, 3),
        "candidate_cy_in_frame": round(cy, 3),
        "detail_crop_in_frame": RECT,
        "target_normalized": norm,
        "detail_scale": 8.0,
        "prompt": prompt,
        "prompt_sha256": hashlib.sha256(prompt.encode()).hexdigest(),
        "why_this_round": (
            "r3/r4 had 2/3 confident printed_filled_notehead and one contrary "
            "read; this crop removes the adjacent printed 1 and most neighbouring marks"
        ),
        "crop_paths": {
            "context": str(ctx.relative_to(OUT)),
            "detail": str(detail.relative_to(OUT)),
        },
        "crop_hashes": {"context": sha256_file(ctx), "detail": sha256_file(detail)},
    }
    (OUT / "targets.json").write_text(
        json.dumps(
            {
                "source": {
                    "frozen_r4_prediction": str(BASE.relative_to(ROOT)),
                    "frozen_r4_prediction_sha256": sha256_file(BASE),
                    "prior_r3_r4_votes_remain_frozen": True,
                },
                "targets": [target],
            },
            ensure_ascii=False,
            indent=1,
        ),
        encoding="utf-8",
    )
    return target


def ask(provider: dict[str, Any], target: dict[str, Any]) -> None:
    paths = [OUT / target["crop_paths"][k] for k in ("context", "detail")]
    for repeat in (1, 2, 3):
        path = OUT / "responses" / f"{NAME}-r{repeat}.json"
        if path.exists():
            continue
        response = _ask_two_images(provider, paths, target["prompt"], max_tokens=1500)
        path.write_text(
            json.dumps(
                {
                    "target": NAME,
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
        print(NAME, repeat, response["text"].replace("\n", " ")[:400], flush=True)


def adjudicate(target: dict[str, Any]) -> dict[str, Any]:
    base = json.loads(BASE.read_text(encoding="utf-8"))
    row = next(r for r in base["records"] if int(r["measure"]) == 146)
    votes = [
        json.loads((OUT / "responses" / f"{NAME}-r{repeat}.json").read_text(encoding="utf-8"))
        for repeat in (1, 2, 3)
    ]
    parsed = [parse_class(v["response"]["text"]) for v in votes]
    labels = [p["target_class"] if p else None for p in parsed]
    valid = [p for p in parsed if p is not None and not p["uncertain"]]
    unanimous = len(valid) == 3 and len(set(labels)) == 1
    verdict = labels[0] if unanimous else None
    applied = bool(unanimous and verdict == "printed_filled_notehead")
    if applied:
        if any(n.get("candidate_id") == "X1" for n in row["notes"]):
            raise AssertionError("X1 already present in r4 prediction")
        row["notes"].append(new_candidate_note(target["candidate"], row, NAME))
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
            "run": "R213 p10 r5 isolated-diamond disambiguation",
            "network_calls_for_prediction_replay": 0,
            "base_r4_sha256": sha256_file(BASE),
            "truth_used_for_prompt_or_apply": False,
            "final_automatic": sum(len(r["predicted"]) for r in base["records"]),
        },
        "records": base["records"],
    }
    (OUT / "prediction.json").write_text(
        json.dumps(prediction, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    usage: dict[str, int] = {}
    latency = 0.0
    for saved in votes:
        latency += float(saved["response"].get("latency_s", 0.0))
        for key, value in (saved["response"].get("usage") or {}).items():
            if isinstance(value, (int, float)):
                usage[key] = usage.get(key, 0) + int(value)
    summary = {
        "run": "R213 p10 r5 isolated-diamond disambiguation",
        "base": str(BASE.relative_to(ROOT)),
        "base_sha256": sha256_file(BASE),
        "out": str(OUT.relative_to(ROOT)),
        "network_calls": 3,
        "usage": usage,
        "latency_s": round(latency, 3),
        "per_read": parsed,
        "labels_per_read": labels,
        "unanimous_confident": unanimous,
        "applied": applied,
        "verdict": verdict,
        "change": (
            "admit hidden stem-joined diamond candidate X1 in m146"
            if applied
            else "none; frozen r4 prediction unchanged"
        ),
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
    target = prepare()
    print("prepared p10 m146 isolated diamond target", flush=True)
    if args.prepare_only:
        return
    if args.provider:
        ask(json.loads(args.provider.read_text(encoding="utf-8")), target)
    got = len(list((OUT / "responses").glob("*.json")))
    if got != 3:
        raise FileNotFoundError(f"responses incomplete: {got}/3")
    summary = adjudicate(target)
    print(json.dumps(summary, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
