#!/usr/bin/env python3
"""R213 p01: observation-first, off-reasoning, one-measure-at-a-time prototype.

Program responsibilities:
  * fixed p01 system / measure geometry (the locked x positions below);
  * crop each measure from the unchanged 600 dpi system image;
  * measure notehead centres from image pixels;
  * convert staff position + key signature + accidentals to written pitch;
  * compare the frozen result with the independent frozen truth and keep
    automatic / pending / wrong / missed counts separate.

The model is asked for visible noteheads only (approximate x/y/kind/accidental).
Its exact staff-position guess is not used.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import json
import time
import urllib.request
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure import extract_notehead_candidates, snap_notes
from pitch_rules import convert_snapped_notes

KEY_FIFTHS = 1
MAX_TOKENS = 12000
THINKING = "disabled"

# Fixed, visually verified p01 geometry in the 4100 px system images.
# Each entry: staff top/bottom line centres, then right edges of measures.
# The left edge of every system is 60 (right of the opening brace/clef gutter).
P01_LAYOUT = {
    1: (330.5, 481.0, [1014, 1772, 2541, 3347, 4036]),
    2: (239.0, 389.5, [1011, 1534, 2040, 2724, 3372, 4037]),
    3: (291.5, 443.0, [1071, 1798, 2534, 3146, 3928]),
    4: (295.0, 446.5, [1346, 2260, 3281, 3928]),
    5: (335.0, 487.0, [1059, 1703, 4054]),
    6: (312.0, 463.5, [2165, 4056]),
}

SYSTEM = "你是五线谱观察员，只报告图中看得见的印刷符号，不作曲、不补全、不猜。只输出一个合法 JSON 对象。"


def prompt_for(measure: int) -> str:
    return f"""这是五线谱 p01 的第 {measure} 小节局部图。只登记图中印刷的有音高符头（实心或空心），三类都算：普通实心、普通空心、菱形泛音空心。不要把休止符、符干、符梁、指法数字、圈起来的手指编号、弦号、把位文字、连线、附点、谱号、拍号、调号、临时变音记号本身当成符头。

读序严格固定：按符头中心 x 从左到右；同一时间列（x 基本相同）的多个符头从上到下。每个印刷符头恰一条记录，不重不漏；和弦的每个音都要单独列。

字段：
- x,y：符头中心在整张裁剪图中的归一化坐标，x=0..1 从左到右，y=0..1 从上到下。只需尽量接近，程序会按你的位置在原图量准。
- kind：filled（实心）或 hollow（空心，菱形也写 hollow）。
- accidental：本小节在符头旁实际印出的临时记号：none / sharp / flat / natural。本页调号是一个升号（F 升高）；不要把调号本身算作临时记号，也不要把临时记号算到别的音上。
- uncertain：只有图中确有遮挡或线位无法判定时写 true，并在 doubt 里用中文写具体位置；能看清就 false。

先从左到右逐个看并数符头，再回看每个和弦叠置与加线，不要根据乐理、和弦名称或记忆补音；看不清的位置宁标 uncertain 也不猜。
只输出 JSON：{{"measure":{measure},"notes":[{{"x":0.12,"y":0.45,"kind":"filled","accidental":"none","uncertain":false}}]}}。空的 notes 也为合法。"""


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def load_provider(path: Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def ask(provider: dict[str, Any], prompt: str, image_path: Path) -> dict[str, Any]:
    encoded = base64.b64encode(image_path.read_bytes()).decode("ascii")
    body = {
        "model": provider.get("model", "deepseek-flash"),
        "stream": False,
        "max_tokens": MAX_TOKENS,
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
                    {"type": "text", "text": prompt},
                ],
            }
        ],
        "thinking": {"type": THINKING},
    }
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
        url, data=json.dumps(body).encode("utf-8"), headers=headers, method="POST"
    )
    started = time.time()
    with urllib.request.urlopen(request, timeout=provider.get("request_timeout_ms", 300000) / 1000.0) as response:
        payload = json.loads(response.read())
    texts = [b.get("text", "") for b in payload.get("content", []) if b.get("type") == "text"]
    return {
        "text": "".join(texts),
        "usage": payload.get("usage", {}),
        "stop_reason": payload.get("stop_reason", ""),
        "latency_s": round(time.time() - started, 3),
    }


def parse_model_json(text: str) -> dict[str, Any]:
    text = text.strip()
    if text.startswith("```"):
        text = text.split("\n", 1)[1].rsplit("```", 1)[0]
    return json.loads(text)


def truth_by_measure(path: Path) -> dict[int, list[str]]:
    import xml.etree.ElementTree as ET

    root = ET.parse(path).getroot()
    result: dict[int, list[str]] = {}
    for measure in root.findall("part/measure")[:25]:
        notes: list[str] = []
        for note in measure.iter("note"):
            pitch = note.find("pitch")
            if pitch is None:
                continue
            step = pitch.findtext("step")
            alter = int(pitch.findtext("alter") or 0)
            octave = int(pitch.findtext("octave"))
            accidental = "#" if alter == 1 else "b" if alter == -1 else ""
            notes.append(f"{step}{accidental}{octave}")
        result[int(measure.attrib["number"])] = notes
    return result


def crop_plan():
    for system, (top, bottom, rights) in P01_LAYOUT.items():
        left = 60
        for right in rights:
            yield system, left, right
            left = right


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument("--preprocess-dir", type=Path, default=root / "docs/quality/evidence/R213/runs/p01/preprocess")
    parser.add_argument("--truth", type=Path, default=root / "docs/quality/evidence/R213/truth/truth-r213-p01.musicxml")
    parser.add_argument("--out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-p01-off")
    parser.add_argument("--provider", type=Path)
    parser.add_argument("--responses-dir", type=Path, help="reuse raw responses mNN.json from a previous run")
    args = parser.parse_args()
    if not args.responses_dir and not args.provider:
        parser.error("give --provider or --responses-dir")
    args.out.mkdir(parents=True, exist_ok=True)
    provider = load_provider(args.provider) if args.provider else None
    truth = truth_by_measure(args.truth)
    records: list[dict[str, Any]] = []
    responses: list[dict[str, Any]] = []
    stats: Counter[str] = Counter()
    crop_list = list(crop_plan())
    if len(crop_list) != 25:
        raise AssertionError(f"layout must produce 25 measures, got {len(crop_list)}")
    for measure, (system, left, right) in enumerate(crop_list, start=1):
        system_image = cv2.imread(str(args.preprocess_dir / f"system-{system:02d}.png"), cv2.IMREAD_GRAYSCALE)
        if system_image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        crop = system_image[:, left:right]
        height, width = crop.shape
        if args.responses_dir:
            saved = json.loads((args.responses_dir / f"m{measure:02d}.json").read_text())
            response = saved["response"]
        else:
            assert provider is not None
            # Image bytes must be a real PNG file.  Keep a temporary one inside
            # the output folder while asking, then remove it.
            temp_dir = args.out / ".crops"
            temp_dir.mkdir(exist_ok=True)
            temp_image = temp_dir / f"m{measure:02d}.png"
            cv2.imwrite(str(temp_image), crop)
            response = ask(provider, prompt_for(measure), temp_image)
            temp_image.unlink()
        parsed = parse_model_json(response["text"])
        notes = list(parsed.get("notes", []))
        candidates = extract_notehead_candidates(crop)
        snapped = snap_notes(notes, candidates, width, height)
        by_index = {item["note_index"]: item for item in snapped}
        # Accidentals and staff state are applied in fixed read order, using
        # the program-measured centre, never the model's staff field.
        measured_inputs = [
            {
                **by_index[i]["note"],
                "cx": by_index[i]["cx"],
                "cy": by_index[i]["cy"],
            }
            for i in sorted(by_index)
        ]
        top, bottom, _ = P01_LAYOUT[system]
        converted = convert_snapped_notes(measured_inputs, top, bottom, KEY_FIFTHS)
        measured_by_index = {
            item["note_index"]: note for item, note in zip(snapped, converted)
        }
        final_notes: list[dict[str, Any]] = []
        for index, original in enumerate(notes):
            if index in measured_by_index:
                item = measured_by_index[index]
                item = dict(item)
                item["model_uncertain"] = bool(item.get("uncertain", False))
                if item["model_uncertain"]:
                    item["uncertain"] = True
                    item["reason"] = "model_uncertain"
                else:
                    item["uncertain"] = False
            else:
                item = dict(original)
                item.update(
                    uncertain=True,
                    reason="no_measured_notehead",
                    pitch=None,
                )
            final_notes.append(item)
        automatic = [n for n in final_notes if n.get("pitch") and not n.get("uncertain")]
        pending = [n for n in final_notes if n not in automatic]
        predicted = [n["pitch"] for n in automatic]
        truth_values = truth[measure]
        common = sum((Counter(predicted) & Counter(truth_values)).values())
        extra = len(predicted) - common
        missed = len(truth_values) - common
        stats["truth"] += len(truth_values)
        stats["model_reported"] += len(notes)
        stats["snapped"] += len(snapped)
        stats["automatic"] += len(automatic)
        stats["pending"] += len(pending)
        stats["pending_no_measured"] += sum(1 for n in pending if n.get("reason") == "no_measured_notehead")
        stats["pending_model_uncertain"] += sum(1 for n in pending if n.get("reason") == "model_uncertain")
        stats["automatic_exact"] += common
        stats["automatic_wrong"] += extra
        stats["unmatched_truth"] += missed
        records.append(
            {
                "measure": measure,
                "system": system,
                "source_rect": [left, 0, right, int(height)],
                "candidate_count": len(candidates),
                "model_reported": len(notes),
                "snapped": len(snapped),
                "automatic_confirmed": len(automatic),
                "pending": len(pending),
                "exact_matches": common,
                "wrong_automatic": extra,
                "truth": truth_values,
                "predicted": predicted,
                "notes": final_notes,
            }
        )
        responses.append(
            {
                "measure": measure,
                "effort": "off",
                "response": response,
                "parsed_note_count": len(notes),
            }
        )
    summary = {
        "run": "R213 observation-first p01 off",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "model": "deepseek-flash",
        "thinking": THINKING,
        "max_tokens": MAX_TOKENS,
        "layout": "locked p01 geometry in run_p01.py; not model bbox",
        "truth_sha256": sha256_file(args.truth),
        "input_raw_sha256": sha256_file(root / "docs/quality/evidence/R213/runs/p01/input-raw.png"),
        "stats": dict(stats),
        "coverage_percent": round(100.0 * stats["automatic_exact"] / stats["truth"], 2),
        "automatic_pitch_precision_percent": round(
            100.0 * stats["automatic_exact"] / stats["automatic"], 2
        )
        if stats["automatic"]
        else 0.0,
        "per_measure": [
            {
                key: row[key]
                for key in (
                    "measure",
                    "model_reported",
                    "snapped",
                    "automatic_confirmed",
                    "pending",
                    "exact_matches",
                    "wrong_automatic",
                )
            }
            for row in records
        ],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "model-responses.json").write_text(json.dumps(responses, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
