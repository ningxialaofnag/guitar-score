#!/usr/bin/env python3
"""Build a non-authoritative LineResult 1.1 proposal and validate it.

This script never edits contracts/. It reads the frozen 1.0 schema, writes a
separate proposal under docs/recognition-v2.1/proposals/, and records schema
compatibility checks. Requires jsonschema (Draft 2020-12).
"""
from __future__ import annotations

import copy
import hashlib
import json
from pathlib import Path

from jsonschema import Draft202012Validator

ROOT = Path(__file__).resolve().parents[4]
CONTRACT_SCHEMA = ROOT / "contracts/recognition/schema/line-result.schema.json"
PROPOSAL_SCHEMA = ROOT / "docs/recognition-v2.1/proposals/line-result-1.1.proposal.schema.json"
REPORT = Path(__file__).resolve().parent / "contract-proposal-validation-v37.json"

FROZEN_SCHEMA_SHA256 = "cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101"
OLD_RESULT_GLOBS = (
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12/bridge/line-results/*.json",
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results/*.json",
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v14-host-boundary/artifacts/line-results/*.json",
)


def sha256_text(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def obs_schema(kind: str, extra_required: list[str], extra_props: dict, event_min: int = 1) -> dict:
    props = {
        "id": {"type": "string", "minLength": 1},
        "kind": {"const": kind},
        "bbox": {"$ref": "#/$defs/box"},
        "confidence": {"type": "number", "minimum": 0, "maximum": 1},
        "event_ids": {
            "type": "array",
            "items": {"type": "string", "minLength": 1},
            "uniqueItems": True,
            "minItems": event_min,
        },
    }
    props.update(copy.deepcopy(extra_props))
    return {
        "type": "object",
        "additionalProperties": False,
        "required": ["id", "kind", "bbox", "confidence", "event_ids", *extra_required],
        "properties": props,
    }


def build_proposal_schema(base: dict) -> dict:
    schema = copy.deepcopy(base)
    schema["$id"] = "urn:guitar-score:recognition:proposal:line-result:1.1"
    schema["title"] = "Recognition LineResult v1.1 proposal (draft, not frozen)"
    schema["version"] = "1.1.0-proposal"
    schema["properties"]["schema_version"] = {"const": "recognition.line_result/1.1"}
    schema["required"].append("observations")
    schema["properties"]["observations"] = {
        "type": "array",
        "items": {"$ref": "#/$defs/observation"},
    }
    schema["$defs"].update(
        {
            "observation": {
                "oneOf": [
                    {"$ref": "#/$defs/accidentalObservation"},
                    {"$ref": "#/$defs/stemObservation"},
                    {"$ref": "#/$defs/fingerLeftObservation"},
                    {"$ref": "#/$defs/fingerRightObservation"},
                    {"$ref": "#/$defs/barreObservation"},
                    {"$ref": "#/$defs/voltaObservation"},
                    {"$ref": "#/$defs/tupletGroupObservation"},
                    {"$ref": "#/$defs/octaveShiftObservation"},
                ]
            },
            "accidentalObservation": obs_schema(
                "accidental",
                ["glyph"],
                {
                    "glyph": {
                        "type": "string",
                        "enum": ["sharp", "flat", "natural", "double_sharp", "double_flat"],
                    }
                },
            ),
            "stemObservation": obs_schema(
                "stem",
                ["direction"],
                {"direction": {"type": "string", "enum": ["up", "down"]}},
            ),
            "fingerLeftObservation": obs_schema(
                "finger_left",
                ["value"],
                {"value": {"type": "string", "enum": ["1", "2", "3", "4"]}},
            ),
            "fingerRightObservation": obs_schema(
                "finger_right",
                ["value"],
                {"value": {"type": "string", "enum": ["p", "i", "m", "a"]}},
            ),
            "barreObservation": obs_schema(
                "barre",
                ["fret", "from_string", "to_string", "position_label"],
                {
                    "fret": {"type": ["integer", "null"], "minimum": 0, "maximum": 20},
                    "from_string": {"type": ["integer", "null"], "minimum": 1, "maximum": 6},
                    "to_string": {"type": ["integer", "null"], "minimum": 1, "maximum": 6},
                    "position_label": {"type": ["string", "null"]},
                },
                event_min=0,
            ),
            "voltaObservation": obs_schema(
                "volta",
                ["ending_number"],
                {"ending_number": {"type": "integer", "minimum": 1, "maximum": 64}},
                event_min=0,
            ),
            "tupletGroupObservation": obs_schema(
                "tuplet_group",
                ["actual", "normal"],
                {
                    "actual": {"type": "integer", "minimum": 1, "maximum": 64},
                    "normal": {"type": "integer", "minimum": 1, "maximum": 64},
                },
            ),
            "octaveShiftObservation": obs_schema(
                "octave_shift",
                ["direction", "octaves"],
                {
                    "direction": {"type": "string", "enum": ["up", "down"]},
                    "octaves": {"type": "integer", "minimum": 1, "maximum": 2},
                },
            ),
        }
    )
    return schema


def load_old_results() -> list[Path]:
    paths: list[Path] = []
    for pattern in OLD_RESULT_GLOBS:
        paths.extend(sorted(ROOT.glob(pattern)))
    return sorted(set(paths))


def sample_doc(base_doc: dict) -> dict:
    doc = copy.deepcopy(base_doc)
    doc["schema_version"] = "recognition.line_result/1.1"
    event_ids = [e["id"] for m in doc["measures"] for e in m["events"]]
    assert event_ids, "sample base has no events"
    eid = event_ids[0]
    bbox = [0.01, 0.01, 0.05, 0.08]
    doc["observations"] = [
        {"id": "fixture-acc-1", "kind": "accidental", "bbox": bbox, "confidence": 0.9,
         "glyph": "sharp", "event_ids": [eid]},
        {"id": "fixture-stem-1", "kind": "stem", "bbox": bbox, "confidence": 0.9,
         "direction": "up", "event_ids": [eid]},
        {"id": "fixture-fl-1", "kind": "finger_left", "bbox": bbox, "confidence": 0.9,
         "value": "2", "event_ids": [eid]},
        {"id": "fixture-fr-1", "kind": "finger_right", "bbox": bbox, "confidence": 0.9,
         "value": "i", "event_ids": [eid]},
        {"id": "fixture-barre-1", "kind": "barre", "bbox": bbox, "confidence": 0.9,
         "fret": 2, "from_string": 1, "to_string": 6, "position_label": "II", "event_ids": [eid]},
        {"id": "fixture-volta-1", "kind": "volta", "bbox": bbox, "confidence": 0.9,
         "ending_number": 1, "event_ids": [eid]},
        {"id": "fixture-tuplet-1", "kind": "tuplet_group", "bbox": bbox, "confidence": 0.9,
         "actual": 3, "normal": 2, "event_ids": [eid]},
        {"id": "fixture-oct-1", "kind": "octave_shift", "bbox": bbox, "confidence": 0.9,
         "direction": "down", "octaves": 1, "event_ids": [eid]},
    ]
    return doc


def errors(validator: Draft202012Validator, document: dict) -> list[str]:
    return [e.message for e in validator.iter_errors(document)]


def validate_event_ids(doc: dict) -> list[str]:
    known = {e["id"] for m in doc["measures"] for e in m["events"]}
    return [obs["id"] for obs in doc.get("observations", []) if any(e not in known for e in obs.get("event_ids", []))]


def main() -> None:
    frozen_bytes = CONTRACT_SCHEMA.read_text(encoding="utf-8")
    assert hashlib.sha256(frozen_bytes.encode("utf-8")).hexdigest() == FROZEN_SCHEMA_SHA256, "frozen schema hash changed"
    base = json.loads(frozen_bytes)
    proposal = build_proposal_schema(base)
    Draft202012Validator.check_schema(base)
    Draft202012Validator.check_schema(proposal)
    PROPOSAL_SCHEMA.parent.mkdir(parents=True, exist_ok=True)
    proposal_text = json.dumps(proposal, ensure_ascii=False, indent=2) + "\n"
    PROPOSAL_SCHEMA.write_text(proposal_text, encoding="utf-8")

    old_validator = Draft202012Validator(base)
    new_validator = Draft202012Validator(proposal)
    paths = load_old_results()
    old_valid = 0
    old_under_new = 0
    unique_by_sha: dict[str, Path] = {}
    for p in paths:
        raw = p.read_bytes()
        obj = json.loads(raw)
        if not list(old_validator.iter_errors(obj)):
            old_valid += 1
        if not list(new_validator.iter_errors(obj)):
            old_under_new += 1
        unique_by_sha.setdefault(hashlib.sha256(raw).hexdigest(), p)
    assert paths and old_valid == len(paths), "existing 1.0 docs failed old schema"
    assert old_under_new == 0, "1.1 proposal unexpectedly accepts an old 1.0 doc unchanged"

    base_doc = json.loads(paths[0].read_text(encoding="utf-8"))
    sample = sample_doc(base_doc)
    assert not errors(new_validator, sample), errors(new_validator, sample)
    assert validate_event_ids(sample) == []
    assert errors(old_validator, sample), "1.0 schema must reject 1.1 observations"

    mutations = {}
    def record(name: str, doc: dict, should_pass: bool = False) -> None:
        got = not errors(new_validator, doc)
        assert got == should_pass, (name, errors(new_validator, doc))
        mutations[name] = {"passed_schema": got, "expected": should_pass}

    record("valid_fixture_with_eight_observation_kinds", sample, True)
    no_version_bump = copy.deepcopy(sample)
    no_version_bump["schema_version"] = "recognition.line_result/1.0"
    assert errors(old_validator, no_version_bump), "old schema should reject observations"
    record("wrong_schema_version", no_version_bump)
    no_obs = copy.deepcopy(sample); no_obs.pop("observations")
    record("missing_observations", no_obs)
    bad = copy.deepcopy(sample); bad["observations"][0].pop("event_ids")
    record("accidental_missing_event_ids", bad)
    bad = copy.deepcopy(sample); bad["observations"][1]["direction"] = "both"
    record("stem_invalid_direction", bad)
    bad = copy.deepcopy(sample); bad["observations"][2]["value"] = "i"
    record("left_finger_wrong_domain", bad)
    bad = copy.deepcopy(sample); bad["observations"][3]["value"] = "1"
    record("right_finger_wrong_domain", bad)
    bad = copy.deepcopy(sample); bad["observations"][4]["from_string"] = 7
    record("barre_string_out_of_range", bad)
    bad = copy.deepcopy(sample); bad["observations"][0]["extra"] = 1
    record("observation_extra_property", bad)
    bad = copy.deepcopy(sample); bad["observations"][6]["event_ids"] = []
    record("tuplet_group_without_events", bad)
    bad = copy.deepcopy(sample); bad["observations"][0]["event_ids"] = ["missing-event"]
    assert validate_event_ids(bad) == ["fixture-acc-1"], "custom reference check did not catch missing event"

    report = {
        "schema": "recognition.contract-proposal-validation/1",
        "scope": "Q-01 proposal validation only; not a contract change, not recognition output or product acceptance",
        "inputs": {
            "frozen_line_result_schema": "contracts/recognition/schema/line-result.schema.json",
            "frozen_line_result_schema_sha256": hashlib.sha256(frozen_bytes.encode("utf-8")).hexdigest(),
            "proposal_schema": "docs/recognition-v2.1/proposals/line-result-1.1.proposal.schema.json",
            "proposal_schema_sha256": sha256_text(proposal_text),
            "old_result_path_count": len(paths),
            "unique_old_result_byte_count": len(unique_by_sha),
        },
        "checks": {
            "frozen_schema_sha256_matches_v32": True,
            "frozen_1_0_documents_valid_against_1_0_schema": old_valid,
            "frozen_1_0_documents_valid_unmodified_against_1_1_proposal": old_under_new,
            "proposal_schema_draft_2020_12_valid": True,
            "sample_with_8_observation_kinds_valid_against_proposal": True,
            "sample_is_schema_fixture_only_not_recognition_result": True,
            "sample_rejected_by_frozen_1_0_schema": True,
            "event_id_references_are_not_checked_by_json_schema": True,
            "custom_reference_check_detected_dangling_event_id": True,
            "mutations": mutations,
        },
        "decision_state": {
            "contract_changed": False,
            "parser_changed": False,
            "line_result_written": False,
            "s5_implemented": False,
            "rfc_2026_008_status": "draft only; user/A0 approval not yet given",
        },
    }
    report_text = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    REPORT.write_text(report_text, encoding="utf-8")
    print(json.dumps({"report": str(REPORT.relative_to(ROOT)), "old_valid": old_valid,
                      "old_under_new": old_under_new, "mutations": len(mutations),
                      "report_sha256": sha256_text(report_text)}, ensure_ascii=False))


if __name__ == "__main__":
    main()
