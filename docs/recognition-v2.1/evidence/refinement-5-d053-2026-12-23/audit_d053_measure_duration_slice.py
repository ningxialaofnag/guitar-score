#!/usr/bin/env python3
"""Audit D-053's inherited-meter/complete-measure duration conflict diagnostic.

This is not D-053 closure, G-A/G-B, or iPad acceptance.  It checks that the
real p000-s02 third-measure conflict is now explicit without rewriting any
event, duration, onset, or meter; that only the intended warning/uncertainty
changed; and that the real regressions stayed byte-identical.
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
OLD = HERE / "artifacts/after-slice5"
AFTER = HERE / "artifacts/after-slice6"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
WARNING = "inherited_meter_conflicts_with_complete_detected_measure_duration"
UNCERTAINTY_ID = "sem-measure-duration-conflict-003"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [e for m in doc["measures"] for e in m["events"]]


def png_size(path: Path):
    with open(path, "rb") as fh:
        head = fh.read(24)
    return struct.unpack(">II", head[16:24])


def measure_total(doc):
    out = []
    for measure in doc["measures"]:
        ends = [
            Fraction(event["onset"]) + Fraction(event["duration"])
            for event in measure["events"]
            if isinstance(event.get("onset"), str)
            and isinstance(event.get("duration"), str)
            and not event.get("grace")
        ]
        out.append(max(ends) if ends else None)
    return out


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    old = [load(OLD / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    new = [load(AFTER / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    old_d050 = load(OLD / "d050/p002-s01.json")
    d050 = load(AFTER / "d050/p002-s01.json")
    new_r160 = {}
    for pg in ("r160-p000", "r160-p001"):
        for path in sorted((AFTER / pg).glob("p*-s*.json")):
            new_r160[path.name] = load(path)
    old_r160 = {}
    for pg in ("r160-p000", "r160-p001"):
        for path in sorted((OLD / pg).glob("p*-s*.json")):
            old_r160[path.name] = load(path)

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

    old_s02, new_s02 = old[1], new[1]
    old_events = {e["id"]: e for e in events(old_s02)}
    new_events = {e["id"]: e for e in events(new_s02)}
    event_fields_unchanged = old_events == new_events
    event_id_order_unchanged = (
        [e["id"] for e in events(old_s02)] == [e["id"] for e in events(new_s02)]
    )
    measure_events_unchanged = all(
        [e["events"] for e in old_s02["measures"]][i]
        == [e["events"] for e in new_s02["measures"]][i]
        for i in range(3)
    )
    totals_before = measure_total(old_s02)
    totals_after = measure_total(new_s02)
    m3 = new_s02["measures"][2]
    m3_counts = Counter(e["type"] for e in m3["events"])
    m3_warning_added = [
        w for w in m3["warnings"] if w not in old_s02["measures"][2]["warnings"]
    ]
    warnings_only_on_m3 = (
        m3_warning_added == [WARNING]
        and all(WARNING not in m["warnings"] for m in new_s02["measures"][:2])
        and all(
            old_m["warnings"] == new_m["warnings"]
            for i, (old_m, new_m) in enumerate(zip(old_s02["measures"], new_s02["measures"]))
            if i != 2
        )
    )
    new_uncertainties = [
        u for u in new_s02["uncertainties"]
        if u["id"] not in {old_u["id"] for old_u in old_s02["uncertainties"]}
    ]
    removed_uncertainties = [
        u["id"] for u in old_s02["uncertainties"]
        if u["id"] not in {new_u["id"] for new_u in new_s02["uncertainties"]}
    ]
    only_one_new_uncertainty = (
        len(new_uncertainties) == 1
        and new_uncertainties[0]["id"] == UNCERTAINTY_ID
        and new_uncertainties[0]["measure"] == 3
        and new_uncertainties[0]["event_id"] is None
        and new_uncertainties[0]["bbox"] is None
        and new_uncertainties[0]["kind"] == "ambiguous"
        and "2 quarter notes" in new_uncertainties[0]["reason"]
        and "5/2 quarter notes" in new_uncertainties[0]["reason"]
        and not removed_uncertainties
    )

    raw = load(AFTER / "raw-evidence/page-01-sys2.json")
    width, height = png_size(AFTER / "raw-evidence/page-01-sys2.png")
    raw_notes = [
        row for row in raw
        if str(row.get("cls", "")).startswith("note_")
    ]
    raw_meters = [row for row in raw if "meter" in str(row.get("cls", ""))]
    raw_barlines = sorted(
        (row["xyxy"][0] + row["xyxy"][2]) * 0.5
        for row in raw if str(row.get("cls", "")).startswith("barLine_")
    )
    raw_measures = sorted(
        [
            {
                "confidence": row.get("conf"),
                "xyxy": row.get("xyxy"),
                "extends_right_of_crop": row["xyxy"][2] > width,
            }
            for row in raw if row.get("cls") == "measure"
        ],
        key=lambda row: row["xyxy"][0],
    )
    crop_meta = load(AFTER / "m3-source-crop.meta.json")
    crop_size = png_size(AFTER / "m3-source-crop.png")
    crop_evidence_ok = (
        crop_meta["source_sha256"] == "19574e2827f6c5870f95887f80b8332284d2452c4865c4013d21cb01d390d473"
        and crop_meta["source_size_px"] == [4885, 474]
        and crop_meta["crop_box_px"] == [3101, 0, 4885, 474]
        and crop_meta["crop_size_px"] == list(crop_size)
        and crop_meta["crop_sha256"] == sha(AFTER / "m3-source-crop.png")
    )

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
        "source_identity_is_new_lock": lock.get("source_sha256") == (
            "373103810ee4588cc84262ee383badc4541999a4d7cd159b3a6ba0bde586aa7d"
        ),
        "s02_events_completely_unchanged": event_fields_unchanged and measure_events_unchanged,
        "s02_event_id_order_unchanged": event_id_order_unchanged,
        "s02_totals_before_after": (
            [str(v) for v in totals_before] == ["2", "2", "5/2"]
            and [str(v) for v in totals_after] == ["2", "2", "5/2"]
        ),
        "m3_is_12_thirtyseconds_plus_2_eighths": (
            dict(m3_counts) == {"32nd": 12, "eighth": 2}
            and len(m3["events"]) == 14
        ),
        "warning_only_added_to_m3": warnings_only_on_m3,
        "exactly_one_new_ambiguous_uncertainty": only_one_new_uncertainty,
        "meter_and_attributes_unchanged": (
            new_s02["time"] == old_s02["time"] == {"beats": 2, "beat_type": 4}
            and [m.get("attributes") for m in new_s02["measures"]]
            == [m.get("attributes") for m in old_s02["measures"]]
        ),
        "s02_other_measures_and_systems_unchanged": (
            old[0] == new[0] and old[2] == new[2] and old[3] == new[3]
            and old_s02["measures"][0] == new_s02["measures"][0]
            and old_s02["measures"][1] == new_s02["measures"][1]
            and old_s02["time"] == new_s02["time"]
        ),
        "d050_and_r160_eight_systems_exact_equal": (
            d050 == old_d050 and len(new_r160) == 8 and new_r160 == old_r160
        ),
        "raw_has_no_meter_row_for_s02": len(raw_meters) == 0,
        "raw_m3_frame_low_confidence_overlaps_and_extends_past_crop": (
            len(raw_measures) == 3
            and raw_measures[2]["confidence"] == 0.196
            and raw_measures[2]["extends_right_of_crop"] is True
            and raw_measures[2]["xyxy"][0] < raw_measures[1]["xyxy"][2]
        ),
        "raw_three_measures_and_four_barlines": (
            len(raw_measure_boxes := [r for r in raw if r.get("cls") == "measure"]) == 3
            and len(raw_barlines) == 4
            and len(raw_notes) == 34
        ),
        "source_crop_metadata_and_hash_ok": crop_evidence_ok,
        "strict_schema_13_of_13": len(schema_rows) == 13 and all(row["valid"] for row in schema_rows),
        "tests_green_51_python": (
            validation["python_unittest"] == {"ran": 51, "status": "OK"}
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
        "scope": "D-053 inherited-meter versus complete-measure duration conflict diagnostic; not closure, not G-A/G-B, not iPad",
        "source_identity": lock.get("source_sha256"),
        "identity_checks": identities,
        "schema_sha256": sha(SCHEMA_11),
        "measure_duration_audit": {
            "p000_s02_measure_totals_quarters_before": [str(v) for v in totals_before],
            "p000_s02_measure_totals_quarters_after": [str(v) for v in totals_after],
            "m3_event_count": len(m3["events"]),
            "m3_type_counts": dict(sorted(m3_counts.items())),
            "m3_events_all_fields_unchanged": event_fields_unchanged,
            "all_s02_event_ids_order_unchanged": event_id_order_unchanged,
            "s02_inherited_meter": new_s02["time"],
            "new_warning": WARNING,
            "m3_warnings_added": m3_warning_added,
            "new_uncertainties": new_uncertainties,
            "removed_uncertainties": removed_uncertainties,
            "interpretation": (
                "The complete m3 notated content is 12 thirty-seconds plus 2 eighths = 5/2 quarter notes "
                "(5/8-equivalent duration), while the line has no printed meter and inherits 2/4 (2 quarters). "
                "The output now reports this local ambiguity; it does not rewrite the meter, durations, notes, "
                "or claim D-053 closure."
            ),
        },
        "raw_evidence": {
            "sha256": sha(AFTER / "raw-evidence/page-01-sys2.json"),
            "normalized_image_sha256": sha(AFTER / "raw-evidence/page-01-sys2.png"),
            "normalized_width": width,
            "normalized_height": height,
            "raw_note_row_count": len(raw_notes),
            "raw_meter_row_count": len(raw_meters),
            "raw_barline_centers_px": raw_barlines,
            "raw_measure_rows": raw_measures,
            "source_crop_metadata": crop_meta,
        },
        "regressions": {
            "p000_s01_exact_equal_to_slice5": old[0] == new[0],
            "p000_s02_other_measures_equal_to_slice5": (
                old_s02["measures"][0] == new_s02["measures"][0]
                and old_s02["measures"][1] == new_s02["measures"][1]
            ),
            "p000_s03_exact_equal_to_slice5": old[2] == new[2],
            "p000_s04_exact_equal_to_slice5": old[3] == new[3],
            "d050_exact_equal_to_slice5": d050 == old_d050,
            "r160_systems": len(new_r160),
            "r160_all_exact_equal_to_slice5": new_r160 == old_r160,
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
            "The newly explicit m3 conflict is unresolved: notated 5/2 quarters versus inherited 2/4 (2 quarters). D-053 stays running.",
            "p000-s03 still has 8 missing durations and 29 null onsets; p000-s04 totals and multi-voice/tuplet semantics remain unresolved.",
            "The raw m3 measure frame is low-confidence (0.196), overlaps the prior frame, and extends beyond the crop; the barline/duration conflict needs independent score-level truth before closure.",
            "key signature remains a flagged line default on p000; cross-page context, tie/slur/tuplet producer, fixed independent-truth field scoring, final simulator/iPad entry and G-A/G-B remain open.",
        ],
        "expectations_pass": all(expectations.values()),
        "expectations": expectations,
        "acceptance_claimed": False,
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
