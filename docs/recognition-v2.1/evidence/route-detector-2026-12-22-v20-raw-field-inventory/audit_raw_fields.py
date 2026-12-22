#!/usr/bin/env python3
"""Read-only inventory of the local detector's pre-bridge fields (v20).

This is a research audit, not product recognition.  The v12 bridge kept only
pitch heads; this script looks at the detector's raw rows, which still exist
before that bridge, and reports which fields are present and how a naive
measure partition behaves.  It does not run a detector, change a model or
produce a Score/MusicXML/AcceptedPage.

Two reproducible forms:
  # republish the compact snapshot from the original raw-adaptive directory
  python3 audit_raw_fields.py --import-raw /tmp/v12-sor-final-raw/raw-adaptive \
      --snapshot-out raw-field-snapshot.json --out /tmp/audit-a.json
  # audit the committed snapshot (Python standard library only)
  python3 audit_raw_fields.py --snapshot raw-field-snapshot.json \
      --out raw-field-audit.json
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
PRED = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12/sor-final/predictions.json"
SNAPSHOT_SCHEMA = "guitar-score.recognition.v20.raw-field-snapshot/1"
AUDIT_SCHEMA = "guitar-score.recognition.v20.raw-field-audit/1"
EXPECTED_PAGES = 6
EXPECTED_SYSTEMS = 35
EXPECTED_EVENTS = 1108


def sha_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def stable_json(obj) -> str:
    return json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"), indent=2) + "\n"


def prediction_index() -> tuple[dict, dict]:
    data = json.loads(PRED.read_text())
    expected = {}
    for pg, page in data["pages"].items():
        p = int(pg)
        for s in page["systems"]:
            expected[(p, int(s))] = {
                "candidates": [
                    {"index": int(c["index"]), "x": float(c["x"]), "y": float(c["y"])}
                    for c in page["candidates"]
                    if int(c["system"]) == int(s)
                ]
            }
    return data, expected


def rows_from_raw(path: Path) -> tuple[list[dict], str]:
    raw_bytes = path.read_bytes()
    raw = json.loads(raw_bytes)
    rows = []
    for d in raw:
        row = {
            "cls": d.get("cls"),
            "conf": round(float(d.get("conf", 0.0)), 3),
            "xyxy": [round(float(v), 1) for v in d.get("xyxy", [])],
        }
        attrs = d.get("attrs")
        if isinstance(attrs, dict):
            row["attrs"] = {str(k): str(v) for k, v in sorted(attrs.items())}
        rows.append(row)
    return rows, sha_bytes(raw_bytes)


def import_raw(raw_dir: Path, snapshot_out: Path) -> dict:
    _, expected = prediction_index()
    systems = []
    for (pg, s), meta in sorted(expected.items()):
        src = raw_dir / f"page-{pg:02d}-sys{s}.json"
        if not src.is_file():
            raise SystemExit(f"missing raw detector file: {src}")
        rows, digest = rows_from_raw(src)
        systems.append({
            "page": pg,
            "system": s,
            "source_file": src.name,
            "source_sha256": digest,
            "detections": rows,
        })
    snap = {
        "schema": SNAPSHOT_SCHEMA,
        "scope": (
            "Lossy read-only projection of raw-adaptive detector rows used by the v12 Sor six-page final run. "
            "Only cls/conf/xyxy/attrs retained; not product output and not a Score."
        ),
        "prediction_source": str(PRED.relative_to(REPO)),
        "prediction_sha256": sha_bytes(PRED.read_bytes()),
        "system_count": len(systems),
        "detection_count": sum(len(x["detections"]) for x in systems),
        "systems": systems,
    }
    snapshot_out.parent.mkdir(parents=True, exist_ok=True)
    snapshot_out.write_text(stable_json(snap))
    return snap


def bar_centers(rows: list[dict], min_height: int = 20) -> list[float]:
    """Same dedupe rule as v12 detect_notation_state, over barLine* rows."""
    bars: list[float] = []
    for d in rows:
        if not str(d["cls"]).startswith("barLine"):
            continue
        x0, y0, x1, y1 = d["xyxy"]
        cx = (x0 + x1) / 2
        if y1 - y0 > min_height and not any(abs(cx - b) < 3 for b in bars):
            bars.append(cx)
    return sorted(bars)


def measure_boxes(rows: list[dict]) -> list[list[float]]:
    return sorted(d["xyxy"] for d in rows if d["cls"] == "measure")


def audit(snap: dict) -> dict:
    pred, expected = prediction_index()
    systems = snap["systems"]
    if snap["schema"] != SNAPSHOT_SCHEMA:
        raise SystemExit("wrong snapshot schema")
    keys = [(int(s["page"]), int(s["system"])) for s in systems]
    if len(systems) != EXPECTED_SYSTEMS or len(set(keys)) != len(keys):
        raise SystemExit("snapshot must contain exactly 35 distinct Sor systems")
    if set(keys) != set(expected):
        raise SystemExit("snapshot system keys do not match the v12 predictions")
    if snap.get("prediction_sha256") != sha_bytes(PRED.read_bytes()):
        raise SystemExit("prediction source digest mismatch")

    class_counts: collections.Counter = collections.Counter()
    note_attr_values: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
    per_system = []
    total_candidates = 0
    total_bars = 0
    total_boxes = 0
    total_empty_segments = 0
    systems_with_empty_segments = 0
    total_after_last_bar = 0
    inside_box = outside_box = multi_box = 0
    all_bars = []

    for sys in systems:
        pg, s = int(sys["page"]), int(sys["system"])
        rows = sys["detections"]
        cls: collections.Counter = collections.Counter(d["cls"] for d in rows)
        class_counts.update(cls)
        cdata = expected[(pg, s)]["candidates"]
        total_candidates += len(cdata)
        bars = bar_centers(rows)
        all_bars.extend({"page": pg, "system": s, "x": round(b, 3), "cls": [
            d["cls"] for d in rows
            if str(d["cls"]).startswith("barLine") and abs((d["xyxy"][0] + d["xyxy"][2]) / 2 - b) < 3
        ]} for b in bars)
        # Naive policy, deliberately not a fix: use all v12-consumed bar centers
        # as separators.  Counts show why this is evidence, not an assembly.
        segment_counts = [0] * len(bars)
        after = 0
        for c in cdata:
            k = sum(1 for b in bars if b < c["x"])
            if k >= len(bars):
                after += 1
            else:
                segment_counts[k] += 1
        empty = sum(1 for n in segment_counts if n == 0)
        total_bars += len(bars)
        total_empty_segments += empty
        systems_with_empty_segments += int(empty > 0)
        total_after_last_bar += after
        boxes = measure_boxes(rows)
        total_boxes += len(boxes)
        box_counts = [0] * len(boxes)
        for c in cdata:
            ix = [i for i, b in enumerate(boxes) if b[0] <= c["x"] <= b[2]]
            if len(ix) == 1:
                inside_box += 1
                box_counts[ix[0]] += 1
            elif len(ix) == 0:
                outside_box += 1
            else:
                multi_box += 1

        for d in rows:
            if str(d["cls"]).startswith("note_"):
                attrs = d.get("attrs", {})
                for key in ("staff_position", "stem_dir", "dots", "grace", "voice_slot"):
                    note_attr_values[key][str(attrs.get(key, "<absent>"))] += 1

        per_system.append({
            "page": pg,
            "system": s,
            "system_id": f"p{pg - 1:03d}-s{s:02d}",
            "source_sha256": sys["source_sha256"],
            "raw_detection_count": len(rows),
            "predicted_pitch_event_count": len(cdata),
            "raw_note_class_count": sum(v for k, v in cls.items() if k.startswith("note_")),
            "raw_rest_class_count": sum(v for k, v in cls.items() if k.startswith("rest_")),
            "measure_box_count": len(boxes),
            "barline_center_count": len(bars),
            "all_events_before_last_bar": after == 0,
            "events_after_last_bar": after,
            "naive_bar_segment_event_counts": segment_counts,
            "naive_bar_empty_segments": empty,
            "measure_box_pitch_counts": box_counts,
            "raw_classes": dict(sorted(cls.items())),
        })

    if total_candidates != EXPECTED_EVENTS:
        raise SystemExit(f"prediction candidate count {total_candidates} != {EXPECTED_EVENTS}")
    note_classes = sorted(k for k in class_counts if k.startswith("note_"))
    rest_classes = sorted(k for k in class_counts if k.startswith("rest_") or k == "mRest_measure")
    bar_classes = sorted(k for k in class_counts if k.startswith("barLine"))
    explicit_finger = sorted(k for k in class_counts if "fing" in k.lower())
    explicit_text = sorted(
        k for k in class_counts
        if any(t in k.lower() for t in ("text", "lyric", "dynamic", "dynam", "tempo"))
    )
    result = {
        "schema": AUDIT_SCHEMA,
        "scope": (
            "Field-presence and naive-segmentation feasibility audit of raw-adaptive local detections. "
            "No accuracy/recall, no K1-K6, no S5 or MusicXML result."
        ),
        "inputs": {
            "prediction_source": str(PRED.relative_to(REPO)),
            "prediction_sha256": sha_bytes(PRED.read_bytes()),
            "snapshot_schema": snap["schema"],
            "snapshot_detection_count": snap["detection_count"],
        },
        "system_count": len(systems),
        "raw_detection_count": sum(class_counts.values()),
        "distinct_raw_classes": len(class_counts),
        "raw_class_counts": dict(sorted(class_counts.items())),
        "predicted_pitch_event_count": total_candidates,
        "raw_note_class_count": sum(class_counts[k] for k in note_classes),
        "raw_note_duration_classes": {k: class_counts[k] for k in note_classes},
        "raw_rest_class_count": sum(class_counts[k] for k in rest_classes),
        "raw_rest_classes": {k: class_counts[k] for k in rest_classes},
        "raw_note_attribute_values": {k: dict(sorted(v.items())) for k, v in sorted(note_attr_values.items())},
        "rhythm_soft_fields": {
            "dots_1": class_counts["dots_1"],
            "note_rows_with_dot_attribute": sum(v for k, v in note_attr_values["dots"].items() if k not in ("<na>", "<absent>")),
            "note_rows_with_grace_attribute": sum(v for k, v in note_attr_values["grace"].items() if k not in ("<na>", "<absent>")),
            "beam": class_counts["beam"],
            "flag": class_counts["flag"],
            "tupletNum": class_counts["tupletNum"],
            "tuplet_3": class_counts["tuplet_3"],
            "note_classes_from_rows": all(
                k in class_counts for k in ("note_quarter", "note_eighth", "note_16th", "note_32nd")
            ),
        },
        "measure_boundary_fields": {
            "barline_class_counts": {k: class_counts[k] for k in bar_classes},
            "barline_centers_total": total_bars,
            "measure_boxes_total": total_boxes,
            "systems_with_at_least_one_barline_center": sum(1 for x in per_system if x["barline_center_count"] > 0),
            "systems_with_at_least_one_measure_box": sum(1 for x in per_system if x["measure_box_count"] > 0),
            "v12_style_all_barline_centers": {
                "events_assigned_before_last_bar": total_candidates - total_after_last_bar,
                "events_after_last_bar": total_after_last_bar,
                "naive_segments_total": total_bars,
                "naive_empty_segments": total_empty_segments,
                "systems_with_empty_segment": systems_with_empty_segments,
                "note": "Naive separator count only; repeat-start boxes and false bars make this not an assembly policy.",
            },
            "raw_measure_boxes": {
                "predicted_events_uniquely_inside_one_box": inside_box,
                "predicted_events_outside_every_box": outside_box,
                "predicted_events_in_multiple_boxes": multi_box,
                "note": "Only membership; boxes may overlap or omit a measure. Not validated as real measures.",
            },
            "meter_signature_counts": {
                k: class_counts[k] for k in sorted(class_counts) if k.startswith("meterSig_")
            },
            "clef_counts": {k: class_counts[k] for k in sorted(class_counts) if k.startswith("clef_")},
            "key_signature_counts": {k: class_counts[k] for k in sorted(class_counts) if k.startswith("keySig_")},
        },
        "explicit_field_absence": {
            "classes_matching_fingering": explicit_finger,
            "classes_matching_text_lyric_dynamic_tempo": explicit_text,
            "note": "Raw class names only; absent classes do not prove the marks are absent from the page.",
        },
        "per_system": per_system,
        "limits": [
            "Presence and counts only: no independent measure/duration/voice truth was checked.",
            "Raw note rows are detector hypotheses; v12 applies later shape/semantic gates, so raw row count is not final candidate count.",
            "v12 final pitch events include high-resolution/morph paths with no raw note-class row; raw duration availability per final event was not established.",
            "The broad barline class includes repeat-start boxes which a naive center split treats as separators; 17 empty segments/11 systems are a warning, not a repair instruction.",
            "No frozen contract, detector, model, threshold, S1-S5 product code, Score, AcceptedPage or RecognitionEvidence was changed or produced.",
        ],
    }
    return result


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, help="audit this committed compact raw-row snapshot")
    ap.add_argument("--import-raw", type=Path, help="build a snapshot from original raw-adaptive JSON files")
    ap.add_argument("--snapshot-out", type=Path, help="where to write the imported snapshot")
    ap.add_argument("--out", type=Path, required=True, help="audit JSON output")
    args = ap.parse_args()
    if args.snapshot and args.import_raw:
        raise SystemExit("choose --snapshot or --import-raw, not both")
    if args.import_raw:
        if not args.snapshot_out:
            raise SystemExit("--import-raw requires --snapshot-out")
        snap = import_raw(args.import_raw, args.snapshot_out)
    else:
        if not args.snapshot:
            raise SystemExit("--snapshot is required unless --import-raw is used")
        snap = json.loads(args.snapshot.read_text())
    result = audit(snap)
    out_bytes = stable_json(result).encode()
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(out_bytes)
    print(f"systems={result['system_count']} detections={result['raw_detection_count']} "
          f"classes={result['distinct_raw_classes']} events={result['predicted_pitch_event_count']} "
          f"audit_sha256={sha_bytes(out_bytes)}")


if __name__ == "__main__":
    main()
