#!/usr/bin/env python3
"""Independent audit for D-053's raw-rest projection slice (not closure)."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice2"
OLD_R160 = HERE / "artifacts/after-slice-r160"
BASE_V13 = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [e for m in doc["measures"] for e in m["events"]]


def note_map(doc):
    return {e["id"]: e for e in events(doc) if e["kind"] == "note"}


def same_note_identity(old, new):
    a, b = note_map(old), note_map(new)
    keys = ("kind", "step", "alter", "octave", "bbox", "confidence")
    return set(a) == set(b) and all(all(a[i].get(k) == b[i].get(k) for k in keys) for i in a)


def rest_summary(doc):
    return [
        {k: e.get(k) for k in ("id", "kind", "type", "duration", "dots", "grace", "voice", "onset", "confidence", "bbox")}
        for e in events(doc) if e["kind"] == "rest"
    ]


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    before = load(HERE / "artifacts/baseline/p002-s01.json")
    after = load(AFTER / "d050-p002-s01.json")
    d050_events = events(after)

    r160 = {}
    for path in sorted((AFTER / "r160").glob("p*-s*.json")):
        doc = load(path)
        previous = load(OLD_R160 / path.name)
        ev = events(doc)
        r160[path.name] = {
            "events": len(ev),
            "notes": sum(e["kind"] == "note" for e in ev),
            "rests": sum(e["kind"] == "rest" for e in ev),
            "measures": len(doc["measures"]),
            "missing_duration": sum(e.get("duration") is None for e in ev),
            "missing_onset": sum(e.get("onset") is None for e in ev),
            "exactly_equal_to_previous_after_slice": doc == previous,
        }

    p004 = load(AFTER / "sor-p004/p004-s01.json")
    p004_events = events(p004)
    p004_rests = rest_summary(p004)
    p001 = load(AFTER / "sor-p001-partial/p001-s01.json")
    p001_events = events(p001)

    after_docs = [after] + [load(p) for p in sorted((AFTER / "r160").glob("p*-s*.json"))]
    after_docs += [load(p) for p in sorted((AFTER / "sor-p001-partial").glob("p*-s*.json"))]
    after_docs += [p004]
    strict = []
    for doc in after_docs:
        errors = list(validator.iter_errors(doc))
        strict.append({"system_id": doc["system_id"], "errors": len(errors), "valid": not errors})

    identity = load(AFTER / "identity-final.json")
    lock = load(LOCK)
    lock_keys = ("protocol_version", "model_id", "model_version", "prompt_version",
                 "source_sha256", "weights_sha256", "params_hash", "device")
    result = {
        "scope": "D-053 raw-rest projection slice; not closure, not G-A/G-B, not iPad",
        "source_identity": identity.get("source_sha256"),
        "identity_matches_lock": all(identity.get(k) == lock.get(k) for k in lock_keys),
        "schema_sha256": sha(SCHEMA_11),
        "d050": {
            "baseline_notes": sum(e["kind"] == "note" for e in events(before)),
            "after_notes": sum(e["kind"] == "note" for e in d050_events),
            "after_rests": sum(e["kind"] == "rest" for e in d050_events),
            "measures": len(after["measures"]),
            "all_duration_type_onset_present": all(
                e.get("duration") is not None and e.get("type") is not None and e.get("onset") is not None
                for e in d050_events
            ),
            "pitch_identity_unchanged": same_note_identity(before, after),
            "low_confidence_rest_kept_out": sum(e["kind"] == "rest" for e in d050_events) == 0,
            "low_confidence_rest_uncertainty": [
                u for u in after["uncertainties"] if u["id"].startswith("sem-rest-low-confidence-")
            ],
        },
        "r160": {
            "systems": len(r160),
            "events": sum(x["events"] for x in r160.values()),
            "notes": sum(x["notes"] for x in r160.values()),
            "rests": sum(x["rests"] for x in r160.values()),
            "measures": sum(x["measures"] for x in r160.values()),
            "all_exact_equal_to_previous_after_slice": all(
                x["exactly_equal_to_previous_after_slice"] for x in r160.values()
            ),
            "per_system": r160,
        },
        "sor_p004_s01_real_rest": {
            "events": len(p004_events),
            "notes": sum(e["kind"] == "note" for e in p004_events),
            "rests": p004_rests,
            "measures": len(p004["measures"]),
            "all_duration_type_onset_present": all(
                e.get("duration") is not None and e.get("type") is not None and e.get("onset") is not None
                for e in p004_events
            ),
            "pitch_identity_unchanged_from_v13": same_note_identity(load(BASE_V13 / "p004-s01.json"), p004),
            "time": p004["time"],
            "key": p004["key"],
            "time_fallback": any(u["id"] == "sem-time-fallback-001" for u in p004["uncertainties"]),
            "key_fallback": any(u["id"] == "sem-key-fallback-001" for u in p004["uncertainties"]),
            "measure_warning_flag": "rest_projected_from_high_confidence_raw_rows" in p004["measures"][0]["warnings"],
            "app_jvm_real_input_test": "realRestProjectionCarriesQuarterRestIntoProofreadingScore",
            "app_jvm_observed_blocking_issue": "MEASURE_DURATION_MISMATCH on measure 2 because the time default is still unverified",
        },
        "sor_p001_s01_partial_sample": {
            "events": len(p001_events),
            "notes": sum(e["kind"] == "note" for e in p001_events),
            "rests": rest_summary(p001),
            "missing_duration": sum(e.get("duration") is None for e in p001_events),
            "missing_onset": sum(e.get("onset") is None for e in p001_events),
            "all_duration_type_onset_present": all(
                e.get("duration") is not None and e.get("type") is not None and e.get("onset") is not None
                for e in p001_events
            ),
            "uncertainty_ids": [u["id"] for u in p001["uncertainties"]],
        },
        "strict_schema": {
            "valid": sum(1 for x in strict if x["valid"]),
            "total": len(strict),
            "per_result": strict,
        },
        "acceptance_claimed": False,
        "remaining_for_D053": [
            "r160 key signature still not observed in 8/8 systems; line default retained and flagged",
            "r160 time signature still not observed; 7 retained line default and 1 derived from durations, both flagged",
            "sor p004-s01 real quarter rest round-trips through App JVM but measure 2 is still blocked by unverified 4/4 fallback",
            "sor p001-s01 projects two high-confidence rests but still has 1 missing duration and 45 null onsets from unmatched raw note rows",
            "mRest_measure/block rests are deliberately not asserted; tie/slur/tuplet producers still missing",
            "no fixed-independent-truth full-field score yet",
            "not run through final simulator/iPad product entry yet",
        ],
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
