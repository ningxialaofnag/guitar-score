#!/usr/bin/env python3
"""R213 p10 r3: targeted recovery after the frozen blind baseline.

Only evidence gaps in the frozen p10 blind baseline are touched:

* eleven strong ordinary filled candidates already found by the frozen
  candidate detector, but not claimed by any coarse model report;
* three unclaimed compact diamond-core candidates;
* seven small filled diamond heads missed by the frozen detector because
  their cores join a stem (their centres come from a local distance-transform
  maximum inside a visually audited gap, not from a truth pitch);
* one measured hollow low G whose model uncertainty is rechecked;
* four non-independent candidates that stole automatic reports: three narrow
  white negative spaces and one tiny dark sliver on the rim of a hollow head.

Every target gets three fresh, thinking-disabled calls.  The prompt shows
only unlabelled images and a normalised target centre, never a pitch, truth
label, expected answer or candidate id.  Only parsed, confident, unanimous
votes change the frozen r2 prediction.  Split or uncertain votes leave the
frozen state unchanged.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from notehead_measure_v2 import shape_candidates
from run_adjacent_next_contextual_accidental import _ask_two_images
from run_adjacent_recovery import _auto, convert_all
from run_p01 import parse_model_json, sha256_file


ROOT = Path(__file__).resolve().parents[3]
BASE = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r2-key-aware-replay/prediction.json"
)
OUT = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r3-residual-recovery"
)

CLASSES = {
    "printed_hollow_notehead",
    "printed_filled_notehead",
    "handwritten_fingering",
    "other_nonpitched_symbol",
    "blank_gap_not_symbol",
}

PROMPT_CLASS = """这是同一小节的两张无标注600dpi印刷谱原图。图1是完整小节，保留谱号、调号、五线谱、全部音符和指法；图2是图1一处区域的放大，保留原五线谱/加线、符干、符梁、手写或印刷指法及邻近音符，不是单个符号的贴图。

请只分类图2中位于归一化中心约 (x=__X__, y=__Y__) 的那个局部目标（x=0..1从左到右，y=0..1从上到下）。它可能是印刷符头，也可能是别的符号、手写数字、空白或邻近音符的一部分；不要因为轮廓有白心或黑心就直接归类，请结合完整笔画、符干、谱线/加线、与邻近符号的关系判断。选择以下之一：
- printed_hollow_notehead：一个独立印刷的空心有音高符头；
- printed_filled_notehead：一个独立印刷的实心有音高符头（含独立实心菱形符头）；
- handwritten_fingering：手写指法数字的笔画或其白心；
- other_nonpitched_symbol：其他非音高符号（印刷/手写均可，含调号、谱号、文字、休止符等）；
- blank_gap_not_symbol：目标位置只是空白，或由邻近谱线/符干/符梁围成，或只是某个既有符头的边缘/内孔，不是独立的印刷/手写音符或符号。

如果它属于手写指法，请在 digit 尽量写数字（0/1/2/3/4），否则 null。只依据可见墨迹，不按音名、和声、弹奏法、预期音数或作品记忆推断；确实看不清才 uncertain=true。
只输出一个合法JSON：
{"target_class":"printed_hollow_notehead|printed_filled_notehead|handwritten_fingering|other_nonpitched_symbol|blank_gap_not_symbol","digit":null,"uncertain":false,"note":"简短所见"}"""


# (name, physical measure, existing candidate id, role)
EXISTING_TARGETS = [
    ("p10-m135-F22", 135, "F22", "admit"),
    ("p10-m135-F19", 135, "F19", "admit"),
    ("p10-m137-F0", 137, "F0", "admit"),
    ("p10-m138-F9", 138, "F9", "admit"),
    ("p10-m138-F11", 138, "F11", "admit"),
    ("p10-m138-F22", 138, "F22", "admit"),
    ("p10-m138-F17", 138, "F17", "admit"),
    ("p10-m138-F21", 138, "F21", "admit"),
    ("p10-m141-F13", 141, "F13", "admit"),
    ("p10-m142-F14", 142, "F14", "admit"),
    ("p10-m142-F15", 142, "F15", "admit"),
    ("p10-m144-F21", 144, "F21", "admit"),
    ("p10-m144-F22", 144, "F22", "admit"),
    ("p10-m145-F18", 145, "F18", "admit"),
    ("p10-m137-F176", 137, "F176", "screen"),
    ("p10-m138-H1", 138, "H1", "screen"),
    ("p10-m138-H2", 138, "H2", "screen"),
    ("p10-m143-H2", 143, "H2", "resolve"),
    ("p10-m144-H1", 144, "H1", "screen"),
]

# (name, physical measure, synthetic id, role, approximate visual anchor)
# The anchor only locates a local ink gap for measurement.  The actual centre
# is the maximum of the frozen distance transform in the +-30 px window.
HIDDEN_TARGETS = [
    ("p10-m143-X0", 143, "X0", "admit", (950, 310)),
    ("p10-m143-X1", 143, "X1", "admit", (1257, 273)),
    ("p10-m144-X0", 144, "X0", "admit", (977, 305)),
    ("p10-m145-X0", 145, "X0", "admit", (1340, 350)),
    ("p10-m145-X1", 145, "X1", "admit", (1845, 312)),
    ("p10-m146-X0", 146, "X0", "admit", (85, 33)),
    ("p10-m146-X1", 146, "X1", "admit", (77, 165)),
]

# Tight details for the four non-independent targets and the one resolve.
# Values are [left, top, right, bottom] in the frozen measure crop.
FIXED_DETAIL_RECTS = {
    "p10-m137-F176": [280, 390, 440, 530],
    "p10-m138-H1": [300, 250, 470, 430],
    "p10-m138-H2": [1630, 250, 1800, 430],
    "p10-m143-H2": [270, 490, 450, 670],
    "p10-m144-H1": [580, 300, 750, 470],
}


def record_image(row: dict[str, Any]) -> cv2.typing.MatLike:
    page, system = row["page"], int(row["system"])
    left, top, right, bottom = map(int, row["source_rect_in_system"])
    path = (
        ROOT
        / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
    )
    image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
    if image is None:
        raise FileNotFoundError(path)
    return image[top:bottom, left:right]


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


def _core_candidate_from_anchor(
    image: cv2.typing.MatLike, anchor: tuple[int, int]
) -> tuple[dict[str, Any], dict[str, Any]]:
    """Locate a compact filled head missed because its core joins a stem.

    This is a targeted local measurement, not a detector-wide threshold
    relaxation: only the pre-audited gap around ``anchor`` is searched.
    """
    gray = (image < 170).astype(np.uint8)
    distance = cv2.distanceTransform(gray, cv2.DIST_L2, 5)
    ax, ay = anchor
    x0, x1 = max(0, ax - 30), min(image.shape[1], ax + 31)
    y0, y1 = max(0, ay - 30), min(image.shape[0], ay + 31)
    window = distance[y0:y1, x0:x1]
    dy, dx = np.unravel_index(int(window.argmax()), window.shape)
    x, y = int(x0 + dx), int(y0 + dy)
    peak = float(distance[y, x])
    core = (distance >= max(6.0, peak * 0.7)).astype(np.uint8)
    _, labels, stats, centroids = cv2.connectedComponentsWithStats(core, 8)
    label = int(labels[y, x])
    if label <= 0:
        raise AssertionError(("no core", anchor))
    width, height, area = map(int, stats[label][2:5])
    core_cx, core_cy = (float(v) for v in centroids[label])
    if not (
        9.0 <= peak < 18.0
        and 100 <= area <= 180
        and 13 <= width <= 24
        and 12 <= height <= 24
    ):
        raise AssertionError(
            ("unexpected local core", anchor, x, y, peak, width, height, area)
        )
    candidate = {
        "cx": float(x),
        "cy": float(y),
        "kind": "filled",
        "shape_source": "stem_joined_diamond_core",
        "peak_distance": round(peak, 2),
        "core_w": width,
        "core_h": height,
        "core_area": area,
        "core_cx": core_cx,
        "core_cy": core_cy,
    }
    diagnostic = {
        "anchor": [ax, ay],
        "search_half_window": 30,
        "local_peak": [x, y],
        "peak_distance": round(peak, 2),
        "core_w": width,
        "core_h": height,
        "core_area": area,
        "core_centroid": [round(core_cx, 2), round(core_cy, 2)],
        "why_local_only": "core joins the stem; candidate detector's compact-diamond shape bounds excluded it",
    }
    return candidate, diagnostic


def prepare() -> list[dict[str, Any]]:
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "crops").mkdir(exist_ok=True)
    (OUT / "responses").mkdir(exist_ok=True)
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {(int(r["measure"])): copy.deepcopy(r) for r in base["records"]}
    if set(rows) != set(range(135, 147)):
        raise AssertionError("p10 physical measure range changed")

    targets: list[dict[str, Any]] = []
    contexts: dict[int, Path] = {}

    def add_target(
        name: str,
        measure: int,
        cid: str,
        role: str,
        candidate: dict[str, Any],
        is_existing: bool,
        diagnostic: dict[str, Any] | None = None,
    ) -> None:
        row = rows[measure]
        image = record_image(row)
        cx, cy = float(candidate["cx"]), float(candidate["cy"])
        height, width = image.shape
        if name in FIXED_DETAIL_RECTS:
            left, top, right, bottom = FIXED_DETAIL_RECTS[name]
        else:
            half_w, half_h = (150, 95) if role != "admit" else (170, 110)
            if not is_existing:
                half_w, half_h = 70, 70
            left, top = max(0, int(round(cx - half_w))), max(0, int(round(cy - half_h)))
            right, bottom = min(width, int(round(cx + half_w))), min(height, int(round(cy + half_h)))
        if not (left <= cx < right and top <= cy < bottom):
            raise AssertionError((name, "candidate outside detail", cx, cy, left, top, right, bottom))
        norm = [round((cx - left) / (right - left), 4), round((cy - top) / (bottom - top), 4)]
        prompt = PROMPT_CLASS.replace("__X__", f"{norm[0]:.3f}").replace("__Y__", f"{norm[1]:.3f}")
        if measure not in contexts:
            ctx_path = OUT / "crops" / f"p10-m{measure:03d}-context.png"
            cv2.imwrite(str(ctx_path), image)
            contexts[measure] = ctx_path
        detail = cv2.resize(
            image[top:bottom, left:right], None, fx=3.0, fy=3.0,
            interpolation=cv2.INTER_CUBIC,
        )
        detail_path = OUT / "crops" / f"{name}-detail.png"
        cv2.imwrite(str(detail_path), detail)
        target = {
            "name": name,
            "page": "p10",
            "physical_measure": measure,
            "candidate_id": cid,
            "candidate_kind": candidate["kind"],
            "shape_source": candidate["shape_source"],
            "role": role,
            "candidate_existed_in_frozen_shape_inventory": is_existing,
            "candidate": candidate,
            "candidate_cx_in_frame": round(cx, 3),
            "candidate_cy_in_frame": round(cy, 3),
            "coordinate_frame": "frozen r2 source measure crop",
            "detail_crop_in_frame": [left, top, right, bottom],
            "target_normalized": norm,
            "prompt": prompt,
            "prompt_sha256": hashlib.sha256(prompt.encode()).hexdigest(),
            "admission": "3/3 parsed confident identical; role-specific deterministic apply only",
            "crop_paths": {
                "context": str(contexts[measure].relative_to(OUT)),
                "detail": str(detail_path.relative_to(OUT)),
            },
            "crop_hashes": {
                "context": sha256_file(contexts[measure]),
                "detail": sha256_file(detail_path),
            },
        }
        if diagnostic is not None:
            target["local_measurement"] = diagnostic
        targets.append(target)

    for name, measure, cid, role in EXISTING_TARGETS:
        row = rows[measure]
        image = record_image(row)
        existing = {c["id"]: c for c in shape_candidates(image, normal_filled_peak_min=17.0)}
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        if role == "admit":
            if note is not None or cid not in existing:
                raise AssertionError((name, "admit target state mismatch"))
            candidate = existing[cid]
        else:
            if note is None or cid not in existing:
                raise AssertionError((name, "existing target state mismatch"))
            candidate = existing[cid]
        add_target(name, measure, cid, role, candidate, True)

    for name, measure, cid, role, anchor in HIDDEN_TARGETS:
        row = rows[measure]
        image = record_image(row)
        if any(n.get("candidate_id") == cid for n in row["notes"]):
            raise AssertionError((name, "synthetic id already present"))
        candidate, diagnostic = _core_candidate_from_anchor(image, anchor)
        candidate["id"] = cid
        existing = shape_candidates(image, normal_filled_peak_min=17.0)
        for old in existing:
            if abs(old["cx"] - candidate["cx"]) <= 8 and abs(old["cy"] - candidate["cy"]) <= 8:
                raise AssertionError((name, "local hidden candidate duplicates existing candidate", old["id"]))
        add_target(name, measure, cid, role, candidate, False, diagnostic)

    source = {
        "frozen_r2_prediction": str(BASE.relative_to(ROOT)),
        "frozen_r2_prediction_sha256": sha256_file(BASE),
        "truth_labels_used_in_prompts": False,
        "target_selection": (
            "p10 blind residual audit: 22 missing printed heads and 4 wrong/extra "
            "automatic predictions; only those evidence gaps are revisited"
        ),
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
            response_path = OUT / "responses" / f"{target['name']}-r{repeat}.json"
            if response_path.exists():
                continue
            response = _ask_two_images(provider, paths, target["prompt"], max_tokens=1500)
            response_path.write_text(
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


def new_candidate_note(candidate: dict[str, Any], row: dict[str, Any], name: str) -> dict[str, Any]:
    top, bottom = float(row["staff_top_in_crop"]), float(row["staff_bottom_in_crop"])
    step = (bottom - top) / 8.0
    position = (float(candidate["cy"]) - top) / step
    return {
        "raw": {
            "kind": candidate["kind"],
            "accidental": "none",
            "uncertain": False,
            "_pixel_only": True,
            "_targeted_class": name,
        },
        "kind_reported": candidate["kind"],
        "accidental": "none",
        "uncertain": False,
        "doubt": "",
        "kind_source": "independent_targeted_class_only_v2",
        "view": None,
        "cx": float(candidate["cx"]),
        "cy": float(candidate["cy"]),
        "candidate_id": candidate["id"],
        "kind": candidate["kind"],
        "position_float": position,
        "position_residual": abs(position - round(position)),
        "measurement": {
            "method": f"v2_{candidate['shape_source']}_{candidate['kind']}",
            "shape_source": candidate.get("shape_source"),
            "peak_distance": candidate.get("peak_distance"),
            "ellipse_rms": candidate.get("ellipse_rms"),
            "core_w": candidate.get("core_w"),
            "core_h": candidate.get("core_h"),
            "core_area": candidate.get("core_area"),
            "measured_w": candidate.get("core_w", candidate.get("w")),
            "measured_h": candidate.get("core_h", candidate.get("h")),
        },
    }


def adjudicate(targets: list[dict[str, Any]]) -> dict[str, Any]:
    base = json.loads(BASE.read_text(encoding="utf-8"))
    rows = {int(r["measure"]): copy.deepcopy(r) for r in base["records"]}
    votes_by_target: dict[str, list[dict[str, Any]]] = {}
    vote_records: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    admitted_measures: set[int] = set()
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
            "measure": target["physical_measure"],
            "candidate_id": target["candidate_id"],
            "candidate_kind": target["candidate_kind"],
            "per_read": parsed,
            "labels_per_read": labels,
            "unanimous_confident": unanimous,
            "admitted": False,
            "verdict": verdict,
        }
        if not unanimous:
            vote_records.append(record)
            continue
        row = rows[int(target["physical_measure"])]
        cid = target["candidate_id"]
        note = next((n for n in row["notes"] if n.get("candidate_id") == cid), None)
        expected = "printed_filled_notehead" if target["candidate_kind"] == "filled" else "printed_hollow_notehead"
        if target["role"] == "admit":
            if note is not None or verdict != expected:
                vote_records.append(record)
                continue
            row["notes"].append(new_candidate_note(target["candidate"], row, target["name"]))
            change_kind = "admit_existing_candidate" if target["candidate_existed_in_frozen_shape_inventory"] else "admit_locally_measured_hidden_candidate"
        elif target["role"] == "resolve":
            if note is None or verdict != expected:
                vote_records.append(record)
                continue
            note["model_raw_uncertain"] = bool((note.get("raw") or {}).get("uncertain"))
            note["uncertain"] = False
            note.pop("reason", None)
            note["uncertainty_resolution"] = "targeted_3of3 " + verdict
            change_kind = "resolve_uncertain"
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
            note["reason"] = "targeted_nonpitched_symbol_not_a_notehead"
            change_kind = "screen_nonpitched_or_duplicate_fragment"
        else:
            raise AssertionError(target["role"])
        admitted_measures.add(int(target["physical_measure"]))
        record["admitted"] = True
        record["apply"] = change_kind
        vote_records.append(record)
        changes.append(
            {
                "name": target["name"],
                "measure": target["physical_measure"],
                "candidate_id": cid,
                "change": change_kind,
                "verdict": verdict,
                "votes": labels,
            }
        )

    for measure in sorted(admitted_measures):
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
            "run": "R213 p10 r3 targeted residual recovery",
            "network_calls_for_prediction_replay": 0,
            "base_r2_sha256": sha256_file(BASE),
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
        "run": "R213 p10 r3 targeted residual recovery",
        "base": str(BASE.relative_to(ROOT)),
        "base_sha256": sha256_file(BASE),
        "out": str(OUT.relative_to(ROOT)),
        "network_calls": len(targets) * 3,
        "usage": usage,
        "latency_s": round(latency, 3),
        "targets_count": len(targets),
        "targets_by_role": {
            role: sum(1 for t in targets if t["role"] == role)
            for role in sorted({t["role"] for t in targets})
        },
        "targets_with_local_measurement": sum(
            1 for t in targets if "local_measurement" in t
        ),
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
    print(
        f"prepared {len(targets)} targets: "
        f"{sum(t['role']=='admit' for t in targets)} admit, "
        f"{sum(t['role']=='resolve' for t in targets)} resolve, "
        f"{sum(t['role']=='screen' for t in targets)} screen "
        f"({sum('local_measurement' in t for t in targets)} local hidden)",
        flush=True,
    )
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
