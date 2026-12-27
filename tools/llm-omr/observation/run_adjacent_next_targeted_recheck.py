#!/usr/bin/env python3
"""R213 p04/p05: tight single-target visual recheck of residual ambiguities.

Targets are chosen from the r6 *prediction/geometry* only, never from truth:

* all twelve measured high-chord heads in p04 m60 (including the still-red
  measured head F23), where the wide-slice pass gave conflicting accidentals;
* p05 m63 H4, a hollow head that inherited a sharp attributed to the key
  signature;
* p05 m76 T0, the newly recovered model-supported tiny head whose wide-slice
  report said ``natural``;
* p05 m81 H1, the single white contour that produced the extra D4 and sits
  in the handwritten fingering area left of the chord.

A 255x140 px crop puts the target's measured pixel centre at x=170, y=70
(roughly two thirds across, vertically centred), matching the established
r5 tight-accidental prompt.  The crop is enlarged 2x with cubic interpolation.
Only the tight image is shown; no truth, pitch or surrounding measure labels
are included.  Responses are cached per target and replayable offline.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import json
import time
import urllib.request
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from run_p01 import sha256_file

PROMPT = """这是从五线谱原图紧贴单个目标符头裁出的放大片段。目标音符是位于画面水平约三分之二、垂直正中的印刷实心或空心符头。请只检查它左侧、可能相隔最多约一个符头宽度的临时记号；它不一定碰到符头。还要排除只属于更靠左的另一个音符的记号，以及指法数字0/1/2/3/4、圈号、谱号、符干、连线、休止符、文字等非变音形状。

请仔细区分三种形状：sharp 是♯（常见四条笔画交叉，有上下两个近方形的空腔）；flat 是♭；natural 是♮（常见两条平行竖笔配斜向粗笔，像小梯子）。扫描目标左侧后，回答紧邻该目标符头、对它起作用的那个印刷记号是什么；没有就 none。不要根据调号、音名、和弦、重复规律推断，只按可见字形。若有两种字形靠得很近，选离目标符头最近且作用于它的变音号。

只输出JSON：{"target_kind":"filled|hollow|not_notehead","accidental":"none|sharp|flat|natural","uncertain":false,"doubt":""}"""
SYSTEM = "你是严谨的乐谱印刷符号观察员。只依据图像中可见的墨迹形状，不猜。只输出一个合法 JSON。"


def _targets(records: list[dict[str, Any]]) -> list[dict[str, Any]]:
    targets: list[dict[str, Any]] = []
    for row in records:
        page = row["page"]
        measure = int(row["measure"])
        if page == "p04" and measure == 60:
            for note in row["notes"]:
                if note.get("cx") is None or note.get("cy") is None:
                    continue
                if float(note["cy"]) >= 300.0:
                    continue
                cid = str(note.get("candidate_id"))
                targets.append(
                    {
                        "name": f"p04-m60-{cid}",
                        "page": page,
                        "measure": measure,
                        "candidate_id": cid,
                        "cx": float(note["cx"]),
                        "cy": float(note["cy"]),
                        "before_pitch": note.get("pitch"),
                        "before_uncertain": bool(note.get("uncertain")),
                        "why_targeted": "m60 dense high chords: wide-slice accidentals conflicted with printed glyphs",
                    }
                )
        elif page == "p05" and measure == 63:
            note = next(n for n in row["notes"] if n.get("candidate_id") == "H4")
            targets.append(
                {
                    "name": "p05-m63-H4",
                    "page": page,
                    "measure": measure,
                    "candidate_id": "H4",
                    "cx": float(note["cx"]),
                    "cy": float(note["cy"]),
                    "before_pitch": note.get("pitch"),
                    "before_uncertain": bool(note.get("uncertain")),
                    "why_targeted": "a sharp was inherited at D5 from the system-start key signature",
                }
            )
        elif page == "p05" and measure == 76:
            note = next(n for n in row["notes"] if n.get("candidate_id") == "T0")
            targets.append(
                {
                    "name": "p05-m76-T0",
                    "page": page,
                    "measure": measure,
                    "candidate_id": "T0",
                    "cx": float(note["cx"]),
                    "cy": float(note["cy"]),
                    "before_pitch": note.get("pitch"),
                    "before_uncertain": bool(note.get("uncertain")),
                    "why_targeted": "newly recovered tiny head; wide-slice report said natural",
                }
            )
        elif page == "p05" and measure == 81:
            note = next(n for n in row["notes"] if n.get("candidate_id") == "H1")
            targets.append(
                {
                    "name": "p05-m81-H1",
                    "page": page,
                    "measure": measure,
                    "candidate_id": "H1",
                    "cx": float(note["cx"]),
                    "cy": float(note["cy"]),
                    "before_pitch": note.get("pitch"),
                    "before_uncertain": bool(note.get("uncertain")),
                    "why_targeted": "single white contour in handwritten fingering area that produced the D4 extra",
                }
            )
    return targets


def _crop(root: Path, row: dict[str, Any], target: dict[str, Any]) -> np.ndarray:
    left, top, right, bottom = map(int, row["source_rect_in_system"])
    page = row["page"]
    system = int(row["system"])
    image = cv2.imread(
        str(
            root
            / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
        ),
        cv2.IMREAD_GRAYSCALE,
    )[top:bottom, left:right]
    x, y = int(round(target["cx"])), int(round(target["cy"]))
    left_pad, right_pad, top_pad, bottom_pad = 170, 85, 70, 70
    canvas = np.full((top_pad + bottom_pad, left_pad + right_pad), 255, np.uint8)
    x0 = max(0, x - left_pad)
    y0 = max(0, y - top_pad)
    x1 = min(image.shape[1], x + right_pad)
    y1 = min(image.shape[0], y + bottom_pad)
    canvas[
        y0 - (y - top_pad) : y1 - (y - top_pad),
        x0 - (x - left_pad) : x1 - (x - left_pad),
    ] = image[y0:y1, x0:x1]
    return cv2.resize(canvas, None, fx=2, fy=2, interpolation=cv2.INTER_CUBIC)


def _ask(provider: dict[str, Any], image_path: Path, max_tokens: int = 1024) -> dict[str, Any]:
    encoded = base64.b64encode(image_path.read_bytes()).decode("ascii")
    body: dict[str, Any] = {
        "model": provider.get("model", "deepseek-flash"),
        "stream": False,
        "max_tokens": max_tokens,
        "system": SYSTEM,
        "messages": [
            {
                "role": "user",
                "content": [
                    {
                        "type": "image",
                        "source": {
                            "type": "base64",
                            "media_type": "image/png",
                            "data": encoded,
                        },
                    },
                    {"type": "text", "text": PROMPT},
                ],
            }
        ],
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
    headers[provider.get("auth_header", "x-api-key")] = provider.get("auth_prefix", "") + provider.get("token", "")
    headers.update(provider.get("extra_headers", {}))
    started = time.time()
    request = urllib.request.Request(
        url, data=json.dumps(body).encode(), headers=headers, method="POST"
    )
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
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r7-targeted-accidental-stack-audit",
    )
    parser.add_argument("--provider", type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    prediction = json.loads(args.base.read_text(encoding="utf-8"))
    by_key = {(r["page"], int(r["measure"])): r for r in prediction["records"]}
    targets = _targets(prediction["records"])
    (args.out / "targets.json").write_text(
        json.dumps(targets, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    provider = json.loads(args.provider.read_text(encoding="utf-8")) if args.provider else None
    made = hits = 0
    for target in targets:
        crop = args.out / "crops" / f"{target['name']}.png"
        crop.parent.mkdir(parents=True, exist_ok=True)
        if not crop.exists():
            cv2.imwrite(str(crop), _crop(root, by_key[(target["page"], target["measure"])], target))
        response_path = args.out / "responses" / f"{target['name']}.json"
        if response_path.exists():
            hits += 1
            continue
        if provider is None:
            raise FileNotFoundError(response_path)
        response = _ask(provider, crop)
        response_path.parent.mkdir(parents=True, exist_ok=True)
        response_path.write_text(
            json.dumps(
                {
                    "target": target["name"],
                    "prompt_sha256": hashlib.sha256(PROMPT.encode()).hexdigest(),
                    "image_sha256": hashlib.sha256(crop.read_bytes()).hexdigest(),
                    "response": response,
                },
                ensure_ascii=False,
                indent=1,
            ),
            encoding="utf-8",
        )
        made += 1
        print(target["name"], response["text"].replace("\n", " "), response.get("usage", {}), flush=True)
    print(json.dumps({"targets": len(targets), "calls_made": made, "cache_hits": hits}))


if __name__ == "__main__":
    main()
