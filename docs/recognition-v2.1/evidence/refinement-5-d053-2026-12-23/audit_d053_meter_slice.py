#!/usr/bin/env python3
"""Audit D-053's measure-specific in-system meter-change slice.

Not closure and not G-A/G-B: this checks only that printed 3/4 -> 2/4 inside
one real system is bound to its own measures, that an unknown opening meter is
not backfilled, and that the meter in force at line end is carried forward.
"""
from __future__ import annotations

from fractions import Fraction
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice3"
AFTER = HERE / "artifacts/after-slice4"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"
TIME_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
TIME_INHERITED = "time_signature_inherited_from_previous_detected_system"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [e for m in doc["measures"] for e in m["events"]]


def warnings(doc):
    return {warning for measure in doc["measures"] for warning in measure.get("warnings", [])}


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


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    old = [load(OLD / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    new = [load(AFTER / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    d050 = load(AFTER / "d050/p002-s01.json")
    old_d050 = load(OLD / "d050/p002-s01.json")
    r160_rows = {}
    for path in sorted((AFTER / "r160").glob("p*-s*.json")):
        r160_rows[path.name] = load(path) == load(OLD / "r160" / path.name)
    identity = load(AFTER / "logs/identity-p000.json")
    lock = load(LOCK)
    identity_keys = (
        "protocol_version", "model_id", "model_version", "prompt_version",
        "source_sha256", "weights_sha256", "params_hash", "device",
    )
    schema_rows = []
    for doc in new + [d050] + [load(p) for p in sorted((AFTER / "r160").glob("p*-s*.json"))]:
        errors = list(validator.iter_errors(doc))
        schema_rows.append({"system_id": doc["system_id"], "valid": not errors, "errors": len(errors)})

    s03, s04 = new[2], new[3]
    s03_attrs = [m["attributes"]["time"] if m["attributes"] else None for m in s03["measures"]]
    s04_attrs = [m["attributes"]["time"] if m["attributes"] else None for m in s04["measures"]]
    raw3 = load(AFTER / "raw-evidence/page-01-sys3.json")
    raw_meter_rows = [
        {"cls": r["cls"], "conf": r["conf"], "xyxy": r["xyxy"]}
        for r in raw3
        if str(r.get("cls", "")).startswith("meterSig_")
    ]
    result = {
        "scope": "D-053 measure-specific in-system meter changes; not closure, not G-A/G-B, not iPad",
        "source_identity": identity.get("source_sha256"),
        "identity_matches_lock": all(identity.get(k) == lock.get(k) for k in identity_keys),
        "schema_sha256": sha(SCHEMA_11),
        "raw_sys3_meters": raw_meter_rows,
        "p000_regression": {
            "s01_exact_equal_to_slice3": old[0] == new[0],
            "s02_exact_equal_to_slice3": old[1] == new[1],
            "s03_events_exact_equal_to_slice3": events(old[2]) == events(new[2]),
            "s04_events_exact_equal_to_slice3": events(old[3]) == events(new[3]),
            "s03_event_count": len(events(s03)),
            "s04_event_count": len(events(s04)),
        },
        "p000_s03_meter_change": {
            "top_level_time": s03["time"],
            "measure_attributes_time": s03_attrs,
            "measure_warnings": [m["warnings"] for m in s03["measures"]],
            "time_uncertainty_ids": [u["id"] for u in s03["uncertainties"] if u["id"].startswith("sem-time-")],
            "events_unchanged_from_slice3": events(old[2]) == events(s03),
            "still_missing_duration": sum(e.get("duration") is None for e in events(s03)),
            "still_missing_onset": sum(e.get("onset") is None for e in events(s03)),
            "measure_total_max_quarters_from_onsets": measure_total_max(s03),
        },
        "p000_s04_inherits_final_meter": {
            "top_level_time": s04["time"],
            "measure_attributes_time": s04_attrs,
            "measure_warnings": [m["warnings"] for m in s04["measures"]],
            "time_uncertainty_ids": [u["id"] for u in s04["uncertainties"] if u["id"].startswith("sem-time-")],
            "events_unchanged_from_slice3": events(old[3]) == events(s04),
            "measure_total_max_quarters_from_onsets": measure_total_max(s04),
        },
        "p000_s02_measure3_still_unfit": {
            "time": new[1]["time"],
            "measure_total_max_quarters_from_onsets": measure_total_max(new[1]),
        },
        "d050_unchanged_from_slice3": d050 == old_d050,
        "r160_unchanged_from_slice3": {
            "systems": len(r160_rows),
            "all_exact_equal_to_slice3": all(r160_rows.values()),
            "per_system": r160_rows,
        },
        "strict_schema": {
            "valid": sum(row["valid"] for row in schema_rows),
            "total": len(schema_rows),
            "per_result": schema_rows,
        },
        "remaining_blockers": [
            "p000-s02 measure 3 detected durations still sum to 7/4 against the inherited 2/4",
            "p000-s03 still has missing durations/onsets; p000-s04 totals still include 29/8, 19/4, 31/8 quarter lengths",
            "tuplet numerals/groups are not yet projected and per-voice clocks are not yet independent",
            "key signature remains a flagged line default across p000 (no printed key signature detected)",
            "no context across pages when a page starts with an unprinted attribute",
            "tie/slur/tuplet producer and fixed independent-truth scoring remain open",
        ],
        "acceptance_claimed": False,
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
