#!/usr/bin/env python3
"""Independent audit for D-053's cross-system clef/key/time carry slice.

Not closure: this slice only checks that an unprinted attribute on a later
physical system may inherit the immediately preceding detector-recognized
value, while printed evidence wins and a fallback/derived value is not carried.
"""
from __future__ import annotations

from fractions import Fraction
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice3"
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


def note_identity(doc):
    return {
        e["id"]: (e["kind"], e.get("step"), e.get("alter"), e.get("octave"), e["bbox"], e["confidence"])
        for e in events(doc)
        if e["kind"] == "note"
    }


def meter_total_max(doc):
    out = []
    for measure in doc["measures"]:
        ends = [
            Fraction(event["onset"]) + Fraction(event["duration"])
            for event in measure["events"]
            if event.get("onset") is not None
            and event.get("duration") is not None
            and not event.get("grace")
        ]
        out.append(max(ends) if ends else None)
    return out


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    p000 = [load(AFTER / "p000" / f"p000-s0{i}.json") for i in range(1, 5)]
    before_s02 = load(AFTER / "before-p000-s02.json")
    after_s02 = p000[1]
    d050 = load(AFTER / "d050/p002-s01.json")
    previous_d050 = load(HERE / "artifacts/after-slice2/d050-p002-s01.json")
    r160_old = HERE / "artifacts/after-slice2/r160"
    r160_rows = {}
    for path in sorted((AFTER / "r160").glob("p*-s*.json")):
        current = load(path)
        previous = load(r160_old / path.name)
        r160_rows[path.name] = {
            "exact_equal_to_after_slice2": current == previous,
            "events": len(events(current)),
            "time": current["time"],
        }
    schema_rows = []
    for doc in p000 + [d050] + [load(p) for p in sorted((AFTER / "r160").glob("p*-s*.json"))]:
        errors = list(validator.iter_errors(doc))
        schema_rows.append({"system_id": doc["system_id"], "valid": not errors, "errors": len(errors)})
    identity_summary = load(AFTER / "logs/identity-from-p000-stdout.json")
    lock = load(LOCK)
    identity_keys = (
        "protocol_version", "model_id", "model_version", "prompt_version",
        "source_sha256", "weights_sha256", "params_hash", "device",
    )
    p000_attributes = []
    for doc in p000:
        flags = warnings(doc)
        p000_attributes.append({
            "system_id": doc["system_id"],
            "time": doc["time"],
            "key": doc["key"],
            "time_observed_here": TIME_FALLBACK not in flags and TIME_DERIVED not in flags and TIME_INHERITED not in flags,
            "time_inherited": TIME_INHERITED in flags,
            "time_fallback": TIME_FALLBACK in flags,
            "key_fallback": any("key_signature_not_observed" in flag for flag in flags),
            "measure_end_max_quarters": [None if x is None else str(x) for x in meter_total_max(doc)],
            "missing_duration": sum(e.get("duration") is None for e in events(doc)),
            "missing_onset": sum(e.get("onset") is None for e in events(doc)),
        })
    result = {
        "scope": "D-053 cross-system attribute carry slice; not closure, not G-A/G-B, not iPad",
        "source_identity": identity_summary.get("source_sha256"),
        "identity_matches_lock": all(identity_summary.get(k) == lock.get(k) for k in identity_keys),
        "schema_sha256": sha(SCHEMA_11),
        "p000_s02_before": {
            "time": before_s02["time"],
            "fallback": TIME_FALLBACK in warnings(before_s02),
            "key": before_s02["key"],
            "notes": sum(e["kind"] == "note" for e in events(before_s02)),
        },
        "p000_after": p000_attributes,
        "p000_s02_after": {
            "time": after_s02["time"],
            "inherited": TIME_INHERITED in warnings(after_s02),
            "fallback": TIME_FALLBACK in warnings(after_s02),
            "measure_warning": TIME_INHERITED in after_s02["measures"][0]["warnings"],
            "uncertainty": [
                u for u in after_s02["uncertainties"] if u["id"] == "sem-time-inherited-001"
            ],
            "pitch_identity_unchanged": note_identity(before_s02) == note_identity(after_s02),
            "event_count_unchanged": len(events(before_s02)) == len(events(after_s02)),
        },
        "d050_single_system_unchanged": {
            "exact_equal_to_after_slice2": d050 == previous_d050,
            "time": d050["time"],
            "time_derived": TIME_DERIVED in warnings(d050),
            "events": len(events(d050)),
            "measures": len(d050["measures"]),
        },
        "r160_two_page_unchanged": {
            "systems": len(r160_rows),
            "all_exact_equal_to_after_slice2": all(
                row["exact_equal_to_after_slice2"] for row in r160_rows.values()
            ),
            "events": sum(row["events"] for row in r160_rows.values()),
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
            "key signature remains a flagged line default across p000 (no printed key signature detected)",
            "no context across pages when a page starts with an unprinted attribute",
            "tie/slur/tuplet producer and fixed independent-truth scoring remain open",
        ],
        "acceptance_claimed": False,
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
