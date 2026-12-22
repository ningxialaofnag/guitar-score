#!/usr/bin/env python3
"""Audit D-053's isolated single-flag raw-evidence duration slice.

This is not D-053 closure, not G-A/G-B, and not an iPad/UI acceptance.  It
checks that the two real p000-s02 notes whose raw short-note class conflicts
with their own isolated single flag become eighths, that only the intended
events/onsets/warnings move, and that the existing real regressions stay
identical.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import struct

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice4"
AFTER = HERE / "artifacts/after-slice5"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
FLAG_WARNING = "short_note_duration_reconciled_from_isolated_single_flag_raw_evidence"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [e for m in doc["measures"] for e in m["events"]]


def measure_total_max(doc):
    out = []
    for measure in doc["measures"]:
        ends = [
            Fraction(event["onset"]) + Fraction(event["duration"])
            for event in measure["events"]
            if event.get("onset") is not None
            and event.get("duration") is not None
            and not event.get("grace")
        ]
        out.append(str(max(ends)) if ends else None)
    return out


def center_distance_px(raw_box, event_doc_box, width, height):
    raw_x = (raw_box[0] + raw_box[2]) * 0.5
    raw_y = (raw_box[1] + raw_box[3]) * 0.5
    ev_x = (event_doc_box[0] + event_doc_box[2]) * 0.5 * width
    ev_y = (event_doc_box[1] + event_doc_box[3]) * 0.5 * height
    return abs(raw_x - ev_x) + abs(raw_y - ev_y)


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    old = [load(OLD / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    new = [load(AFTER / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    d050 = load(AFTER / "d050/p002-s01.json")
    old_d050 = load(OLD / "d050/p002-s01.json")
    new_r160 = {}
    for pg in ("r160-p000", "r160-p001"):
        for path in sorted((AFTER / pg).glob("p*-s*.json")):
            new_r160[path.name] = load(path)
    old_r160 = {
        path.name: load(path)
        for path in sorted((OLD / "r160").glob("p*-s*.json"))
    }

    lock = load(LOCK)
    identity_keys = (
        "protocol_version", "model_id", "model_version", "prompt_version",
        "source_sha256", "weights_sha256", "params_hash", "device",
    )
    identities = {}
    for name in ("p000", "d050", "r160-p000", "r160-p001"):
        identity = load(AFTER / "logs" / f"identity-{name}.json")
        stdout = load(AFTER / "logs" / f"{name}.stdout")
        result_hashes_ok = True
        result_count = 0
        for system in stdout["systems"]:
            result = AFTER / name / f"{system['system_id']}.json"
            result_count += 1
            result_hashes_ok = result_hashes_ok and sha(result) == system["result_sha256"]
        identities[name] = {
            "matches_lock": all(identity.get(k) == lock.get(k) for k in identity_keys),
            "source_sha256": identity.get("source_sha256"),
            "weights_sha256_unchanged": identity.get("weights_sha256") == load(
                OLD / "logs/identity-p000.json"
            ).get("weights_sha256"),
            "params_hash_unchanged": identity.get("params_hash") == load(
                OLD / "logs/identity-p000.json"
            ).get("params_hash"),
            "result_files_checked": result_count,
            "result_sha256_all_match_stdout": result_hashes_ok,
        }

    raw = load(AFTER / "raw-evidence/page-01-sys2.json")
    with open(AFTER / "raw-evidence/page-01-sys2.png", "rb") as fh:
        head = fh.read(24)
    width, height = struct.unpack(">II", head[16:24])
    raw_notes = [
        row for row in raw
        if str(row.get("cls", "")).startswith("note_") and isinstance(row.get("xyxy"), list)
    ]
    flags = [row for row in raw if row.get("cls") == "flag" and isinstance(row.get("xyxy"), list)]
    beams = [row for row in raw if row.get("cls") == "beam" and isinstance(row.get("xyxy"), list)]

    # Independently re-derive the raw companion evidence (not by importing the
    # producer): one confident flag anchored to a short note, no beam crossing.
    targets = []
    for note in raw_notes:
        cls = note.get("cls", "")
        attrs = note.get("attrs") if isinstance(note.get("attrs"), dict) else {}
        if cls not in ("note_32nd", "note_64th") or attrs.get("grace") not in (None, "", "<na>"):
            continue
        if note.get("conf", 0) < 0.5:
            continue
        box = [float(v) for v in note["xyxy"]]
        stem = attrs.get("stem_dir")
        attached = []
        for flag in flags:
            if flag.get("conf", 0) < 0.5:
                continue
            fb = [float(v) for v in flag["xyxy"]]
            if stem == "up":
                ok = abs(fb[0] - box[2]) <= 5.0 and 0.0 <= box[1] - fb[3] <= 40.0
            elif stem == "down":
                ok = abs(fb[0] - box[0]) <= 5.0 and 0.0 <= fb[1] - box[3] <= 40.0
            else:
                ok = False
            if ok:
                attached.append(flag)
        if len(attached) != 1:
            continue
        if any(b["xyxy"][0] <= box[2] and b["xyxy"][2] >= box[0] for b in beams):
            continue
        targets.append((note, attached[0], box))

    new_s02, old_s02 = new[1], old[1]
    target_rows = []
    for note, flag, box in targets:
        candidates = [
            e for e in events(new_s02)
            if center_distance_px(box, e["bbox"], width, height) <= 3.0
        ]
        if len(candidates) != 1:
            target_rows.append({
                "raw_note_class": note["cls"], "raw_box": box,
                "detector_flag_box": flag["xyxy"], "matched_event_ids": [e["id"] for e in candidates],
            })
            continue
        event = candidates[0]
        before = next(e for e in events(old_s02) if e["id"] == event["id"])
        target_rows.append({
            "raw_note_class": note["cls"],
            "raw_note_confidence": note.get("conf"),
            "raw_note_box": box,
            "raw_note_attrs": note.get("attrs"),
            "detector_flag_confidence": flag.get("conf"),
            "detector_flag_box": flag["xyxy"],
            "beam_rows_covering_note": 0,
            "matched_event_id": event["id"],
            "event_center_offset_px": round(center_distance_px(box, event["bbox"], width, height), 3),
            "before_type_duration": [before["type"], before["duration"], before["onset"]],
            "after_type_duration": [event["type"], event["duration"], event["onset"]],
        })
    target_rows.sort(key=lambda row: row.get("matched_event_id", ""))

    old_events = {e["id"]: e for e in events(old_s02)}
    new_events = {e["id"]: e for e in events(new_s02)}
    changed_type_or_duration = [
        eid for eid in new_events
        if (old_events[eid].get("type"), old_events[eid].get("duration"))
        != (new_events[eid].get("type"), new_events[eid].get("duration"))
    ]
    changed_onset = [
        eid for eid in new_events if old_events[eid].get("onset") != new_events[eid].get("onset")
    ]
    other_fields = (
        "kind", "step", "alter", "octave", "dots", "rest", "grace", "voice", "staff",
        "tie", "slur", "tuplet", "notehead", "finger_left", "finger_right", "tech",
        "bbox", "confidence",
    )
    non_rhythm_unchanged = all(
        all(old_events[eid].get(k) == new_events[eid].get(k) for k in other_fields)
        for eid in new_events
    )
    expected_m3_onsets = []
    running = Fraction(0)
    for e in new_s02["measures"][2]["events"]:
        expected_m3_onsets.append(str(running))
        running += Fraction(e["duration"])
    old_counts = Counter(e["type"] for e in events(old_s02))
    new_counts = Counter(e["type"] for e in events(new_s02))
    old_m3_warnings = old_s02["measures"][2]["warnings"]
    new_m3_warnings = new_s02["measures"][2]["warnings"]

    schema_rows = []
    for doc in new + [d050] + list(new_r160.values()):
        errors = list(validator.iter_errors(doc))
        schema_rows.append({"system_id": doc["system_id"], "valid": not errors, "errors": len(errors)})
    validation = load(AFTER / "validation-summary.json")
    expectations = {
        "identity": all(
            row["matches_lock"] and row["weights_sha256_unchanged"]
            and row["params_hash_unchanged"] and row["result_sha256_all_match_stdout"]
            for row in identities.values()
        ),
        "raw_evidence_two_targets": len(targets) == 2,
        "both_targets_mapped_to_events": all(
            "matched_event_id" in row
            and row["before_type_duration"][:2] == ["32nd", "1/8"]
            and row["after_type_duration"][:2] == ["eighth", "1/2"]
            for row in target_rows
        ),
        "exactly_n025_n030_changed_type_duration": changed_type_or_duration == ["n025", "n030"],
        "only_expected_downstream_onsets_changed": changed_onset == [
            f"n{i:03d}" for i in range(26, 35)
        ],
        "non_rhythm_event_fields_unchanged": non_rhythm_unchanged,
        "corrected_onsets_follow_durations": (
            [e["onset"] for e in new_s02["measures"][2]["events"]] == expected_m3_onsets
        ),
        "flag_warning_only_measure3": (
            FLAG_WARNING in new_m3_warnings
            and FLAG_WARNING not in old_m3_warnings
            and all(FLAG_WARNING not in m["warnings"] for m in new_s02["measures"][:2])
        ),
        "p000_s01_s03_s04_and_d050_unchanged": (
            old[0] == new[0] and old[2] == new[2] and old[3] == new[3] and d050 == old_d050
        ),
        "r160_eight_systems_unchanged": len(new_r160) == 8 and new_r160 == old_r160,
        "strict_schema_13_of_13": len(schema_rows) == 13 and all(row["valid"] for row in schema_rows),
        "tests_green": (
            validation["python_unittest"] == {"ran": 48, "status": "OK"}
            and validation["app_jvmTest"]["failures"] == 0
            and validation["app_jvmTest"]["errors"] == 0
            and validation["app_jvmTest"]["skipped"] == 0
            and validation["recognition_cli_test"]["failures"] == 0
            and validation["recognition_cli_test"]["errors"] == 0
            and validation["recognition_cli_test"]["skipped"] == 0
            and validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
        ),
    }

    result = {
        "scope": "D-053 isolated single-flag raw evidence duration reconciliation; not closure, not G-A/G-B, not iPad",
        "source_identity": lock.get("source_sha256"),
        "identity_checks": identities,
        "schema_sha256": sha(SCHEMA_11),
        "raw_evidence": {
            "sha256": sha(AFTER / "raw-evidence/page-01-sys2.json"),
            "normalized_image_sha256": sha(AFTER / "raw-evidence/page-01-sys2.png"),
            "normalized_width": width,
            "normalized_height": height,
            "raw_flag_count": len(flags),
            "raw_beam_count": len(beams),
            "isolated_single_flag_short_note_count": len(targets),
            "targets": target_rows,
        },
        "p000_s02_reconciliation": {
            "event_count": len(events(new_s02)),
            "event_id_order_unchanged": [e["id"] for e in events(old_s02)] == [e["id"] for e in events(new_s02)],
            "type_and_duration_changed_event_ids": changed_type_or_duration,
            "changed_type_duration": 2,
            "type_counts_before": dict(sorted(old_counts.items())),
            "type_counts_after": dict(sorted(new_counts.items())),
            "onset_changed_event_ids": changed_onset,
            "other_event_fields_unchanged": non_rhythm_unchanged,
            "measure_total_max_quarters_before": measure_total_max(old_s02),
            "measure_total_max_quarters_after": measure_total_max(new_s02),
            "new_measure3_onsets_match_corrected_durations": (
                [e["onset"] for e in new_s02["measures"][2]["events"]] == expected_m3_onsets
            ),
            "flag_warning_added_only_to_measure3": (
                FLAG_WARNING in new_m3_warnings
                and FLAG_WARNING not in old_m3_warnings
                and all(FLAG_WARNING not in m["warnings"] for m in new_s02["measures"][:2])
            ),
            "new_measure3_warnings_added": [
                w for w in new_m3_warnings if w not in old_m3_warnings
            ],
        },
        "regressions": {
            "p000_s01_exact_equal_to_slice4": old[0] == new[0],
            "p000_s03_exact_equal_to_slice4": old[2] == new[2],
            "p000_s04_exact_equal_to_slice4": old[3] == new[3],
            "d050_exact_equal_to_slice4": d050 == old_d050,
            "r160_systems": len(new_r160),
            "r160_all_exact_equal_to_slice4": new_r160 == old_r160,
        },
        "strict_schema": {
            "valid": sum(row["valid"] for row in schema_rows),
            "total": len(schema_rows),
            "per_result": schema_rows,
        },
        "tests": {
            "python": validation["python_unittest"],
            "app_jvm": validation["app_jvmTest"],
            "cli": validation["recognition_cli_test"],
            "ios_simulator_compile": validation["ios_simulator_compile"],
        },
        "remaining_blockers": [
            "p000-s02 measure 3 now totals 5/2 quarter notes after the two flag corrections; it still does not match the inherited 2/4 (2 quarters), so D-053 stays open",
            "p000-s03 still has missing durations/onsets; p000-s04 totals still include 29/8, 19/4, 31/8 quarter lengths",
            "tuplet numerals/groups are not yet projected and per-voice clocks are not yet independent",
            "key signature remains a flagged line default across p000 (no printed key signature detected)",
            "no context across pages when a page starts with an unprinted attribute",
            "tie/slur/tuplet producer, fixed independent-truth field scoring, final simulator/iPad entry and G-A/G-B remain open",
        ],
        "expectations_pass": all(expectations.values()),
        "expectations": expectations,
        "acceptance_claimed": False,
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
