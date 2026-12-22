#!/usr/bin/env python3
"""Build a non-authoritative LineResult 1.1 observation test-case matrix.

Uses the existing v37 proposal schema and one existing v13 1.0 fixture as a base.
Only validates JSON Schema + reference invariants; writes no LineResult under
contracts/ and changes no KMP code. Every case is a synthetic schema fixture.
"""
import copy
import hashlib
import json
import os
import sys
from pathlib import Path

from jsonschema import Draft202012Validator

ROOT = (Path(os.environ["V43_ROOT"]).resolve() if os.environ.get("V43_ROOT")
        else Path(__file__).resolve().parents[4])
OUT = (Path(sys.argv[1]).resolve() if len(sys.argv) > 1
       else Path(__file__).resolve().parent / "observation-fixture-matrix-v43.json")
BASE = ROOT / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results/p000-s01.json"
CURRENT = ROOT / "contracts/recognition/schema/line-result.schema.json"
PROPOSAL = ROOT / "docs/recognition-v2.1/proposals/line-result-1.1.proposal.schema.json"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


base = load(BASE)
cur_schema, prop_schema = load(CURRENT), load(PROPOSAL)
assert base["schema_version"] == "recognition.line_result/1.0"
assert sha(CURRENT) == "cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101"
assert sha(PROPOSAL) == "b3a65065e0a91f9839c05474f4f769373a50a532ac67575129a7f4f4f8fe1720"
cur_valid = Draft202012Validator(cur_schema)
prop_valid = Draft202012Validator(prop_schema)
assert not list(cur_valid.iter_errors(base)), "base 1.0 fixture must be valid against frozen 1.0"


def eight_kind_doc():
    doc = copy.deepcopy(base)
    doc["schema_version"] = "recognition.line_result/1.1"
    eid = [e["id"] for m in doc["measures"] for e in m["events"]][0]
    b = [0.01, 0.01, 0.05, 0.08]
    doc["observations"] = [
        {"id": "fixture-acc-1", "kind": "accidental", "bbox": b, "confidence": 0.9,
         "glyph": "sharp", "event_ids": [eid]},
        {"id": "fixture-stem-1", "kind": "stem", "bbox": b, "confidence": 0.9,
         "direction": "up", "event_ids": [eid]},
        {"id": "fixture-fl-1", "kind": "finger_left", "bbox": b, "confidence": 0.9,
         "value": "2", "event_ids": [eid]},
        {"id": "fixture-fr-1", "kind": "finger_right", "bbox": b, "confidence": 0.9,
         "value": "i", "event_ids": [eid]},
        {"id": "fixture-barre-1", "kind": "barre", "bbox": b, "confidence": 0.9,
         "fret": 2, "from_string": 1, "to_string": 6, "position_label": "II", "event_ids": [eid]},
        {"id": "fixture-volta-1", "kind": "volta", "bbox": b, "confidence": 0.9,
         "ending_number": 1, "event_ids": [eid]},
        {"id": "fixture-tuplet-1", "kind": "tuplet_group", "bbox": b, "confidence": 0.9,
         "actual": 3, "normal": 2, "event_ids": [eid]},
        {"id": "fixture-oct-1", "kind": "octave_shift", "bbox": b, "confidence": 0.9,
         "direction": "down", "octaves": 1, "event_ids": [eid]},
    ]
    return doc


def schema_errors(validator, doc):
    return sorted(f"{list(e.absolute_path)}: {e.message}" for e in validator.iter_errors(doc))


def semantic_issues(doc):
    """Reference invariants not expressible in JSON Schema; fixture expectations only."""
    out = []
    obs = doc.get("observations", [])
    if not isinstance(obs, list):
        return out
    seen = set()
    for o in obs:
        oid = o.get("id")
        if oid in seen:
            out.append(f"duplicate_observation_id:{oid}")
        seen.add(oid)
    known = {e["id"] for m in doc["measures"] for e in m["events"]}
    for o in obs:
        for eid in o.get("event_ids", []):
            if eid not in known:
                out.append(f"dangling_event_id:{o.get('id')}:{eid}")
    return sorted(out)


cases = []


def add(name, mutate, expect_valid, expect_issues=(), decision=None, note=""):
    doc = mutate()
    errs = schema_errors(prop_valid, doc)
    valid = not errs
    issues = semantic_issues(doc)
    assert valid == expect_valid, (name, valid, errs)
    assert issues == sorted(expect_issues), (name, issues)
    row = {"name": name, "schema_valid": valid, "semantic_issues": issues,
           "expected": "accept" if expect_valid and not issues else "reject",
           "fixture_only": True}
    if errs:
        row["schema_errors"] = errs
    if decision:
        row["decision_ref"] = decision
    if note:
        row["note"] = note
    cases.append(row)


add("valid_empty_observations", lambda: {
    **copy.deepcopy(base), "schema_version": "recognition.line_result/1.1", "observations": []}, True)
add("valid_all_eight_kinds_fixture", eight_kind_doc, True)


def barre_empty():
    d = eight_kind_doc(); d["observations"][4]["event_ids"] = []; return d


add("valid_barre_empty_event_ids", barre_empty, True)


def remove_required():
    d = eight_kind_doc(); d["observations"][0].pop("event_ids"); return d


add("schema_accidental_missing_event_ids", remove_required, False)


def both_direction():
    d = eight_kind_doc(); d["observations"][1]["direction"] = "both"; return d


add("schema_stem_direction_both", both_direction, False)


def extra_prop():
    d = eight_kind_doc(); d["observations"][0]["extra"] = 1; return d


add("schema_extra_observation_property", extra_prop, False)


def missing_obs():
    d = eight_kind_doc(); d.pop("observations"); return d


add("schema_missing_observations", missing_obs, False)


def old_with_obs():
    d = eight_kind_doc(); d["schema_version"] = "recognition.line_result/1.0"; return d


add("old_1_0_with_observations", old_with_obs, False)


def duplicate_obs_id():
    d = eight_kind_doc(); d["observations"][1]["id"] = d["observations"][0]["id"]; return d


add("semantic_duplicate_observation_id", duplicate_obs_id, True,
    ("duplicate_observation_id:fixture-acc-1",))


def dangling():
    d = eight_kind_doc(); d["observations"][0]["event_ids"] = ["missing-event"]; return d


add("semantic_dangling_event_id", dangling, True,
    ("dangling_event_id:fixture-acc-1:missing-event",))


def dup_event_ref():
    d = eight_kind_doc(); d["observations"][0]["event_ids"] = [d["observations"][0]["event_ids"][0]] * 2; return d


add("schema_duplicate_event_id_in_observation", dup_event_ref, False)


def tuplet_empty():
    d = eight_kind_doc(); d["observations"][6]["event_ids"] = []; return d


add("schema_tuplet_empty_event_ids", tuplet_empty, False)


def s4_remove_referenced():
    d = eight_kind_doc(); target = d["observations"][0]["event_ids"][0]
    for m in d["measures"]:
        m["events"] = [e for e in m["events"] if e["id"] != target]
    return d


s4_target = [e["id"] for m in base["measures"] for e in m["events"]][0]
add("semantic_s4_remove_referenced_event", s4_remove_referenced, True,
    tuple(sorted(f"dangling_event_id:{oid}:{s4_target}" for oid in (
        "fixture-acc-1", "fixture-stem-1", "fixture-fl-1", "fixture-fr-1",
        "fixture-barre-1", "fixture-volta-1", "fixture-tuplet-1", "fixture-oct-1"))),
    "O-05", "Simulates S4 RemoveEvent without an observation patch; future S3 revalidation must reject/rollback.")


def unknown_root():
    d = eight_kind_doc(); d["extra_root"] = True; return d


add("schema_unknown_root_field", unknown_root, False)


def obs_null():
    d = eight_kind_doc(); d["observations"] = None; return d


add("schema_observations_null", obs_null, False)

# A 1.0 document with observations must fail the frozen schema as well.
assert schema_errors(cur_valid, old_with_obs())
assert not schema_errors(cur_valid, base)
assert len(cases) == 15

report = {
    "schema": "guitar-score.recognition.q01-fixture-matrix/1",
    "scope": "Synthetic schema/reference fixture matrix for v37 draft only; not recognition output, contract approval or product acceptance.",
    "inputs_sha256": {
        "base_v13_1_0_fixture": sha(BASE), "frozen_1_0_schema": sha(CURRENT),
        "v37_proposal_schema": sha(PROPOSAL),
    },
    "summary": {
        "cases": len(cases), "schema_valid_cases": sum(c["schema_valid"] for c in cases),
        "semantic_reject_cases": sum(bool(c["semantic_issues"]) for c in cases),
        "accept_cases": sum(c["expected"] == "accept" for c in cases),
        "fixture_only": True, "q01_approved": False,
        "note": "All observations here are synthetic schema fixtures built on one old 1.0 line; none is a verified image observation or a real result.",
    },
    "cases": cases,
    "fixture_observations_are_not_truth": True,
    "boundary": {"contract_changed": False, "kmp_changed": False,
                 "line_result_written": False, "q01_approved": False},
}
OUT.write_text(json.dumps(report, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
print(json.dumps({"report": OUT.name, "sha256": sha(OUT), "cases": len(cases)}, ensure_ascii=False))
