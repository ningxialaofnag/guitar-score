#!/usr/bin/env python3
"""Independent audit for the first D-053 semantic-projection slice.

This is NOT a closure receipt: it records exactly which fields are now
detector-derived and which attributes still fall back to the line default.
"""
from __future__ import annotations

import glob
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
SCHEMA_10 = REPO / "contracts/recognition/schema/line-result.schema.json"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
OLD_R160 = REPO / "docs/recognition-v2.1/evidence/refinement-1-d098-2026-12-23/artifacts/line-results"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def flat_events(doc):
    return [e for m in doc["measures"] for e in m["events"]]


def main() -> None:
    schema_10, schema_11 = load(SCHEMA_10), load(SCHEMA_11)
    try:
        from jsonschema import Draft202012Validator
    except ImportError:
        Draft202012Validator = None

    before_path = HERE / "artifacts/baseline/p002-s01.json"
    after_path = HERE / "artifacts/after-slice/p002-s01.json"
    before, after = load(before_path), load(after_path)
    be, ae = flat_events(before), flat_events(after)

    def same_pitch_identity(old, new):
        old_map = {e["id"]: e for e in flat_events(old)}
        new_map = {e["id"]: e for e in flat_events(new)}
        if set(old_map) != set(new_map):
            return False
        return all(
            all(old_map[i].get(k) == new_map[i].get(k) for k in ("kind", "step", "alter", "octave", "bbox", "confidence"))
            for i in old_map
        )

    strict = {}
    docs = {"baseline/p002": before, "after/p002": after}
    for path in sorted((HERE / "artifacts/after-slice-r160").glob("p*-s*.json")):
        docs["after-r160/" + path.name] = load(path)
    for name, doc in docs.items():
        if Draft202012Validator is not None:
            schema = schema_11 if doc["schema_version"] == "recognition.line_result/1.1" else schema_10
            errors = list(Draft202012Validator(schema).iter_errors(doc))
            strict[name] = {"valid": not errors, "errors": len(errors)}
        else:
            strict[name] = {"valid": None, "errors": None}

    r160_after = {}
    for path in sorted((HERE / "artifacts/after-slice-r160").glob("p*-s*.json")):
        doc = load(path)
        old = load(OLD_R160 / path.name)
        ev = flat_events(doc)
        r160_after[path.name] = {
            "schema_version": doc["schema_version"],
            "measures": len(doc["measures"]),
            "events": len(ev),
            "missing_duration": sum(e.get("duration") is None for e in ev),
            "missing_type": sum(e.get("type") is None for e in ev),
            "missing_onset": sum(e.get("onset") is None for e in ev),
            "unassigned_voice": sum(e.get("voice") in (None, "", "unspecified", "unassigned") for e in ev),
            "pitch_identity_unchanged": same_pitch_identity(old, doc),
            "uncertainty_ids": [u["id"] for u in doc.get("uncertainties", [])],
            "warnings_first_measure": doc["measures"][0]["warnings"],
        }
    all_ev = [e for doc in docs.values() if doc is not before for e in flat_events(doc)]
    result = {
        "scope": "D-053 first semantic-projection slice; not closure, not G-A/G-B, not 真机",
        "schema_sha256": {"1.0": sha(SCHEMA_10), "1.1": sha(SCHEMA_11)},
        "input_hashes": {
            str(before_path.relative_to(HERE)): sha(before_path),
            str(after_path.relative_to(HERE)): sha(after_path),
        },
        "baseline": {
            "schema_version": before["schema_version"],
            "measures": len(before["measures"]),
            "measure_numbers": [m["number"] for m in before["measures"]],
            "events": len(be),
            "null_duration": sum(e.get("duration") is None for e in be),
            "null_type": sum(e.get("type") is None for e in be),
            "null_onset": sum(e.get("onset") is None for e in be),
            "voices": sorted({str(e.get("voice")) for e in be}),
            "barline_end": sorted({m["barline_end"] for m in before["measures"]}),
        },
        "after_p002": {
            "schema_version": after["schema_version"],
            "measures": len(after["measures"]),
            "measure_numbers": [m["number"] for m in after["measures"]],
            "events": len(ae),
            "durations": sorted({str(e.get("duration")) for e in ae}),
            "types": sorted({str(e.get("type")) for e in ae}),
            "onsets_present": sum(e.get("onset") is not None for e in ae),
            "voices": sorted({str(e.get("voice")) for e in ae}),
            "time": after["time"],
            "key": after["key"],
            "key_fallback": any(u["id"] == "sem-key-fallback-001" for u in after["uncertainties"]),
            "time_derived_from_durations": any(u["id"] == "sem-time-derived-001" for u in after["uncertainties"]),
            "pitch_identity_unchanged": same_pitch_identity(before, after),
        },
        "after_r160": r160_after,
        "all_after_events": len(all_ev),
        "all_after_duration_type_onset_present": all(
            e.get("duration") is not None and e.get("type") is not None and e.get("onset") is not None
            for e in all_ev
        ),
        "strict_schema": strict,
        "acceptance_claimed": False,
        "remaining_for_D053": [
            "r160 key signature not observed in raw for 8/8 systems; line default retained and flagged",
            "r160 time signature not observed in raw for 8/8 systems; 7 retained line default and 1 derived from uniform durations, both flagged",
            "no tie/slur/tuplet semantic producer in this slice",
            "no raw rest row projection yet; rests still absent",
            "no fixed-truth full-field field-by-field score yet",
            "not run through final simulator/iPad product entry",
        ],
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
