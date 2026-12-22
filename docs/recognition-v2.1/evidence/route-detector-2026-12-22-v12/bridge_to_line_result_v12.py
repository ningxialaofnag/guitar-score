#!/usr/bin/env python3
"""Research bridge: project v12 pitch candidates onto the frozen LineResult JSON.

This is an offline adapter proof, not product S2 integration.  It consumes the
already-produced predictions.json (no detector re-run, no new recognition) and
emits one strict contracts/recognition/schema/line-result.schema.json object per
system.  The existing recognition-cli score-pitch then parses and evaluates
those files.  Unknown rhythm/voice/text fields remain explicit placeholders.

Coordinate note: v12 candidate bbox values are already local to the system crop
(the runner offsets nothing when it serializes a candidate).  Divide by the
crop PNG dimensions to get LineResult's line_crop_normalized coordinates.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import struct
from pathlib import Path


LINE_RESULT_SCHEMA = "recognition.line_result/1.0"
PITCH_TRUTH_SCHEMA = "recognition-pitch-truth/1.0"
PITCH_SCOPE = "printed_pitched_notehead_sequence_only"
SYSTEM_ID = re.compile(r"^p[0-9]{3}-s[0-9]{2}$")
PITCH = re.compile(r"^([A-G])([#b]?)([0-9])$")
NOTE_KEYS = (
    "id", "kind", "step", "alter", "octave", "duration", "type", "dots",
    "rest", "grace", "voice", "staff", "onset", "tie", "slur", "tuplet",
    "notehead", "finger_left", "finger_right", "tech", "bbox", "confidence",
)


def png_size(path: Path) -> tuple[int, int]:
    with path.open("rb") as f:
        head = f.read(24)
    if len(head) != 24 or head[:8] != b"\x89PNG\r\n\x1a\n" or head[12:16] != b"IHDR":
        raise ValueError(f"not a PNG: {path}")
    w, h = struct.unpack(">II", head[16:24])
    if w <= 0 or h <= 0:
        raise ValueError(f"invalid PNG size: {w}x{h} in {path}")
    return w, h


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def pitch_parts(token: str) -> tuple[str, int, int]:
    m = PITCH.fullmatch(token)
    if not m:
        raise ValueError(f"not a printed pitch token: {token!r}")
    step, acc, octave = m.groups()
    return step, {"": 0, "#": 1, "b": -1}[acc], int(octave)


def norm_bbox(raw: list[float], crop_w: int, crop_h: int) -> list[float]:
    if len(raw) != 4:
        raise ValueError(f"bbox must have four numbers: {raw!r}")
    x0, y0, x1, y1 = (round(float(v), 6) for v in raw)
    # The candidate box must belong to the crop.  Do not move a box into the
    # image if v12 gave a coordinates-space bug: fail the bridge instead.
    if not (0 <= x0 < x1 <= crop_w and 0 <= y0 < y1 <= crop_h):
        raise ValueError(f"bbox {raw!r} outside crop {crop_w}x{crop_h}")
    out = [round(x0 / crop_w, 6), round(y0 / crop_h, 6),
           round(x1 / crop_w, 6), round(y1 / crop_h, 6)]
    if not (0 <= out[0] < out[2] <= 1 and 0 <= out[1] < out[3] <= 1):
        raise ValueError(f"normalized bbox invalid: {out!r}")
    return out


def blank_note() -> dict:
    """Frozen event shape; all fields are present, unidentified ones null/placeholder."""
    return {
        "id": "", "kind": "note", "step": None, "alter": None, "octave": None,
        "duration": None, "type": None, "dots": 0, "rest": False, "grace": False,
        "voice": "unspecified", "staff": 1, "onset": None, "tie": None,
        "slur": None, "tuplet": None, "notehead": None, "finger_left": None,
        "finger_right": None, "tech": None, "bbox": [0, 0, 0, 0], "confidence": 0,
    }


def confidence_of(candidate: dict) -> float:
    # morph-only candidates have no detector confidence.  Do not invent one:
    # zero is the conservative value, and the event is also in uncertainties.
    raw = candidate.get("det_conf")
    if raw is None:
        return 0.0
    v = float(raw)
    if not (0.0 <= v <= 1.0):
        raise ValueError(f"detector confidence outside [0,1]: {raw!r}")
    return v


def convert(predictions: dict, meta: dict, systems_dir: Path, out_dir: Path) -> dict:
    """Returns counts and system ids; writes strict JSON files into out_dir."""
    if predictions.get("schema") != "guitar-score.recognition.route-detector-v12.candidates/1":
        raise ValueError(f"unexpected predictions schema: {predictions.get('schema')!r}")

    expected_ids: set[str] = set()
    summaries: dict[str, dict] = {}
    out_dir.mkdir(parents=True, exist_ok=True)
    for page_key in sorted(predictions["pages"], key=int):
        page = int(page_key)
        systems = predictions["pages"][page_key]["systems"]
        meta_systems = meta[page_key]
        if len(systems) != len(meta_systems):
            raise ValueError(f"page {page}: prediction/meta system count mismatch")
        for sys_no in systems:
            system_id = f"p{page - 1:03d}-s{sys_no:02d}"
            if not SYSTEM_ID.fullmatch(system_id):
                raise ValueError(system_id)
            if system_id in expected_ids:
                raise ValueError(f"duplicate system_id {system_id}")
            expected_ids.add(system_id)
            png = systems_dir / f"page-{page:02d}-sys{sys_no}.png"
            if not png.is_file():
                raise FileNotFoundError(png)
            crop_w, crop_h = png_size(png)
            if crop_h != int(meta_systems[sys_no - 1]["bottom"] - meta_systems[sys_no - 1]["top"]):
                raise ValueError(f"{system_id}: meta height differs from crop PNG height")

            candidates = [c for c in predictions["pages"][page_key]["candidates"]
                          if int(c["system"]) == int(sys_no)]
            events: list[dict] = []
            uncertainties: list[dict] = []
            for i, candidate in enumerate(candidates, 1):
                step, alter, octave = pitch_parts(candidate["pitch"])
                event_id = f"n{i:03d}"
                bbox = norm_bbox(candidate["bbox"], crop_w, crop_h)
                event = blank_note()
                event.update({
                    "id": event_id, "step": step, "alter": alter, "octave": octave,
                    "bbox": bbox, "confidence": confidence_of(candidate),
                })
                events.append(event)
                if candidate.get("review") is True:
                    flags = ",".join(candidate.get("flags", [])) or "unspecified"
                    uncertainties.append({
                        "id": f"u{i:03d}", "measure": 0, "event_id": event_id,
                        "bbox": bbox, "reason": f"v12 review flag: {flags}",
                        "kind": "ambiguous",
                    })

            result = {
                "schema_version": LINE_RESULT_SCHEMA,
                "system_id": system_id,
                "crop_sha256": sha256_file(png),
                "model_id": "copisteria/copista-28m+v12-geometry",
                "model_version": "v12",
                "prompt_version": "no-llm-prompt/v2.3-v12",
                "coordinate_space": "line_crop_normalized",
                # v12's G.pitch_from_step is a treble-clef geometry table.  Key
                # and time are REQUIRED placeholders at this pitch-only milestone;
                # they are NOT recognition claims.  uncertainty reasons and
                # measure warnings say so; K1/K2 must not consume these fields.
                "clef": {"sign": "G", "line": 2, "octave_change": 0},
                "key": {"fifths": 0, "mode": None},
                "time": {"beats": 4, "beat_type": 4},
                "measures": [{
                    "number": 0, "barline_end": "unknown", "attributes": None,
                    "events": events, "texts": [], "unknown_symbols": [],
                    "warnings": [
                        "milestone_pitch_only", "pipeline_v2.3_v12_research",
                        "treble_only", "key_time_clef_placeholders_not_claims",
                    ],
                }],
                "uncertainties": uncertainties,
            }
            if list(result) != ["schema_version", "system_id", "crop_sha256", "model_id", "model_version",
                                "prompt_version", "coordinate_space", "clef", "key", "time", "measures",
                                "uncertainties"]:
                raise AssertionError("root field order/name drift")
            if any(tuple(e) != NOTE_KEYS for e in events):
                raise AssertionError("event field set drift")
            target = out_dir / f"{system_id}.json"
            target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            summaries[system_id] = {
                "crop_size": [crop_w, crop_h], "events": len(events),
                "review_uncertainties": len(uncertainties),
                "candidate_ordering_from_v12_unchanged": True,
            }
    return {"systems_written": len(expected_ids), "systems": dict(sorted(summaries.items()))}


def write_pitch_truth(details: dict, truth_file: Path, out_file: Path) -> dict:
    """Turn v12's flat page truth + per-glyph sys/detail into the CLI truth shape.

    The notes are copied in their original vector-truth order per system; this
    function does not read predictions and cannot align truth to output.
    """
    flat = json.loads(truth_file.read_text(encoding="utf-8"))
    systems = []
    for page_key in sorted(details, key=int):
        page = int(page_key)
        rows = details[page_key]
        by_system: dict[int, list[str]] = {}
        for row in rows:
            by_system.setdefault(int(row["sys"]), []).append(row["pitch"])
        if [p for s in sorted(by_system) for p in by_system[s]] != flat[page_key]:
            raise ValueError(f"page {page}: details order does not reproduce flat truth")
        for order, sys_no in enumerate(sorted(by_system), 1):
            pitches = by_system[sys_no]
            if not pitches:
                raise ValueError(f"page {page} system {sys_no}: empty truth system")
            for p in pitches:
                pitch_parts(p)
            systems.append({
                "system_id": f"p{page - 1:03d}-s{sys_no:02d}",
                "page_number": page, "order_in_page": sys_no, "notes": pitches,
            })
    doc = {
        "schema": PITCH_TRUTH_SCHEMA, "scope": PITCH_SCOPE,
        "reference_sha256": sha256_file(truth_file), "systems": systems,
    }
    out_file.parent.mkdir(parents=True, exist_ok=True)
    out_file.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return {"systems": len(systems), "notes": sum(len(s["notes"]) for s in systems),
            "reference_sha256": doc["reference_sha256"]}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--predictions", type=Path, required=True)
    ap.add_argument("--systems-dir", type=Path, required=True)
    ap.add_argument("--meta", type=Path, required=True)
    ap.add_argument("--results-dir", type=Path, required=True)
    ap.add_argument("--truth", type=Path, required=True)
    ap.add_argument("--details", type=Path, required=True)
    ap.add_argument("--pitch-truth", type=Path, required=True)
    ap.add_argument("--report", type=Path, required=True)
    args = ap.parse_args()
    result_report = convert(
        json.loads(args.predictions.read_text(encoding="utf-8")),
        json.loads(args.meta.read_text(encoding="utf-8")),
        args.systems_dir, args.results_dir,
    )
    truth_report = write_pitch_truth(
        json.loads(args.details.read_text(encoding="utf-8")), args.truth, args.pitch_truth,
    )
    report = {
        "scope": "offline projection of v12 pitch-only candidates onto frozen LineResult; research bridge, not product",
        "predictions_sha256": sha256_file(args.predictions), "truth_sha256": sha256_file(args.truth),
        **result_report, "pitch_truth": truth_report,
    }
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"systems_written": report["systems_written"], "pitch_truth": truth_report}))


if __name__ == "__main__":
    main()
