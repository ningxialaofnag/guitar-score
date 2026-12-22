#!/usr/bin/env python3
"""Validate the v2.1 recognition contracts (stdlib only).

Usage:
    python3 contracts/recognition/validate_recognition_schemas.py

Checks:
1. each schema is JSON, draft 2020-12, has a semver `version`, an `$id`, and root type object;
2. every local/relative `$ref` resolves;
3. every object-with-properties forbids additional properties;
4. required sentinel fields exist for PageManifest, LineResult, Violation, RecognitionEvidence.

Exit 0 = pass; 1 = failure. No network, no third-party packages.
"""
from __future__ import annotations

import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent / "schema"
DRAFT = "https://json-schema.org/draft/2020-12/schema"
SEMVER = re.compile(r"^\d+\.\d+\.\d+$")
EXPECTED = {
    "page-manifest.schema.json",
    "line-result.schema.json",
    "line-result-1.1.schema.json",
    "page-result.schema.json",
    "page-evidence-bundle.schema.json",
    "violation.schema.json",
    "recognition-evidence.schema.json",
}
failures: list[str] = []


def fail(msg: str) -> None:
    failures.append(msg)


def load_all() -> dict[str, dict]:
    docs: dict[str, dict] = {}
    for path in sorted(ROOT.glob("*.schema.json")):
        try:
            docs[path.name] = json.loads(path.read_text(encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001
            fail(f"{path.name}: invalid JSON: {exc}")
    missing = EXPECTED - docs.keys()
    if missing:
        fail(f"missing schemas: {sorted(missing)}")
    return docs


def check_top(name: str, doc: dict) -> None:
    if doc.get("$schema") != DRAFT:
        fail(f"{name}: $schema must be {DRAFT}")
    if not isinstance(doc.get("version"), str) or not SEMVER.match(doc["version"]):
        fail(f"{name}: top-level version must be semver")
    if not doc.get("$id"):
        fail(f"{name}: missing $id")
    if doc.get("type") != "object":
        fail(f"{name}: root type must be object")
    if not doc.get("required"):
        fail(f"{name}: root required must be non-empty")


def walk(node, name: str, path: str = "$") -> None:
    if isinstance(node, dict):
        if node.get("type") == "object" and "properties" in node:
            if node.get("additionalProperties") is not False:
                fail(f"{name}: {path} must set additionalProperties:false")
        ref = node.get("$ref")
        if isinstance(ref, str) and not ref.startswith(("http://", "https://", "#", "urn:")):
            target = ref.split("#", 1)[0]
            if not (ROOT / target).is_file():
                fail(f"{name}: {path} $ref points to missing {target}")
        for key, value in node.items():
            walk(value, name, f"{path}.{key}")
    elif isinstance(node, list):
        for i, value in enumerate(node):
            walk(value, name, f"{path}[{i}]")


def need(doc: dict, keys: set[str], where: str) -> None:
    missing = keys - set(doc.get("required", []))
    if missing:
        fail(f"{where}: required missing {sorted(missing)}")


def check_sentinels(docs: dict[str, dict]) -> None:
    pm = docs.get("page-manifest.schema.json", {})
    need(pm, {"schema_version", "page_index", "page_id", "source", "systems", "no_staff", "quality", "render_dpi", "preprocess_version", "original_preserved"}, "page-manifest root")
    if pm.get("properties", {}).get("schema_version", {}).get("const") != "recognition.page_manifest/1.0":
        fail("page-manifest: schema_version const mismatch")
    system = pm.get("$defs", {}).get("system", {})
    need(system, {"system_id", "order", "bbox_in_page", "crop_ref", "crop_sha256", "crop_size_px", "transform", "line_spacing_px"}, "page-manifest system")
    transform = pm.get("$defs", {}).get("transform", {})
    need(transform, {"offset_x", "offset_y", "scale_x", "scale_y", "rotation_deg", "perspective"}, "page-manifest transform")
    if pm.get("properties", {}).get("original_preserved", {}).get("const") is not True:
        fail("page-manifest: original_preserved must be const true")

    lr = docs.get("line-result.schema.json", {})
    need(lr, {"schema_version", "system_id", "crop_sha256", "model_id", "model_version", "prompt_version", "coordinate_space", "clef", "key", "time", "measures", "uncertainties"}, "line-result root")
    if lr.get("properties", {}).get("schema_version", {}).get("const") != "recognition.line_result/1.0":
        fail("line-result: schema_version const mismatch")
    measure = lr.get("$defs", {}).get("measure", {})
    need(measure, {"number", "barline_end", "attributes", "events", "texts", "unknown_symbols", "warnings"}, "line-result measure")
    event = lr.get("$defs", {}).get("event", {})
    need(event, {"id", "kind", "step", "alter", "octave", "duration", "type", "dots", "rest", "grace", "voice", "staff", "onset", "tie", "slur", "tuplet", "notehead", "finger_left", "finger_right", "tech", "bbox", "confidence"}, "line-result event")
    unc = lr.get("$defs", {}).get("uncertainty", {})
    need(unc, {"id", "measure", "event_id", "bbox", "reason", "kind"}, "line-result uncertainty")
    if "line_crop_normalized" not in json.dumps(lr.get("properties", {}).get("coordinate_space", {})):
        fail("line-result: coordinate_space must pin line_crop_normalized")

    lr11 = docs.get("line-result-1.1.schema.json", {})
    need(lr11, {"schema_version", "system_id", "crop_sha256", "model_id", "model_version", "prompt_version", "coordinate_space", "clef", "key", "time", "measures", "uncertainties", "observations"}, "line-result-1.1 root")
    if lr11.get("properties", {}).get("schema_version", {}).get("const") != "recognition.line_result/1.1":
        fail("line-result-1.1: schema_version const mismatch")
    obs = lr11.get("$defs", {}).get("observation", {})
    refs = [x.get("$ref") for x in obs.get("oneOf", []) if isinstance(x, dict)]
    expected_refs = {
        "#/$defs/accidentalObservation", "#/$defs/stemObservation",
        "#/$defs/fingerLeftObservation", "#/$defs/fingerRightObservation",
        "#/$defs/barreObservation", "#/$defs/voltaObservation",
        "#/$defs/tupletGroupObservation", "#/$defs/octaveShiftObservation",
    }
    if set(refs) != expected_refs or len(refs) != 8:
        fail("line-result-1.1: observation oneOf must have the eight Q-01 kinds")
    for def_name, required_fields in {
        "accidentalObservation": {"id", "kind", "bbox", "confidence", "event_ids", "glyph"},
        "stemObservation": {"id", "kind", "bbox", "confidence", "event_ids", "direction"},
        "fingerLeftObservation": {"id", "kind", "bbox", "confidence", "event_ids", "value"},
        "fingerRightObservation": {"id", "kind", "bbox", "confidence", "event_ids", "value"},
        "barreObservation": {"id", "kind", "bbox", "confidence", "event_ids", "fret", "from_string", "to_string", "position_label"},
        "voltaObservation": {"id", "kind", "bbox", "confidence", "event_ids", "ending_number"},
        "tupletGroupObservation": {"id", "kind", "bbox", "confidence", "event_ids", "actual", "normal"},
        "octaveShiftObservation": {"id", "kind", "bbox", "confidence", "event_ids", "direction", "octaves"},
    }.items():
        need(lr11.get("$defs", {}).get(def_name, {}), required_fields, f"line-result-1.1 {def_name}")
    for def_name, kind in {
        "accidentalObservation": "accidental", "stemObservation": "stem",
        "fingerLeftObservation": "finger_left", "fingerRightObservation": "finger_right",
        "barreObservation": "barre", "voltaObservation": "volta",
        "tupletGroupObservation": "tuplet_group", "octaveShiftObservation": "octave_shift",
    }.items():
        if lr11["$defs"][def_name]["properties"]["kind"].get("const") != kind:
            fail(f"line-result-1.1: {def_name} kind const mismatch")

    v = docs.get("violation.schema.json", {})
    need(v, {"schema_version", "id", "code", "severity", "page_index", "system_id", "measure", "bbox_in_page", "message", "evidence"}, "violation root")
    codes = set(v.get("properties", {}).get("code", {}).get("enum", []))
    expected_codes = {f"R-{i:02d}" for i in range(1, 14)}
    if codes != expected_codes:
        fail(f"violation: code enum must be R-01..R-13, got {sorted(codes)}")
    need(v.get("properties", {}).get("evidence", {}), {"expected", "actual", "details"}, "violation evidence")

    ev = docs.get("recognition-evidence.schema.json", {})
    need(ev, {"schema_version", "page_index", "page_id", "source_hash", "preprocess_version", "cache_policy_version", "calls", "stage_timings", "violations", "corrections", "pending_list", "totals", "result_json_sha256"}, "evidence root")
    if ev.get("properties", {}).get("schema_version", {}).get("const") != "recognition.evidence/1.0":
        fail("evidence: schema_version const mismatch")
    call = ev.get("$defs", {}).get("call", {})
    need(call, {"attempt_id", "stage", "system_id", "crop_sha256", "model_id", "model_version", "prompt_version", "prompt_hash", "reasoning_effort", "params_hash", "cache_key", "cache_hit", "started_at", "latency_ms", "token_in", "token_out", "cost_usd", "raw_response_sha256", "stop_reason", "error"}, "evidence call")
    corr = ev.get("$defs", {}).get("correction", {})
    need(corr, {"correction_id", "round", "trigger", "event_id", "measure", "bbox_in_page", "before", "after", "reason", "evidence_crop_sha256", "model_id", "reasoning_effort", "applied_at", "revalidation_passed"}, "evidence correction")
    pending = ev.get("$defs", {}).get("pending", {})
    need(pending, {"id", "kind", "measure", "bbox_in_page", "reason", "detail"}, "evidence pending")

    pr = docs.get("page-result.schema.json", {})
    need(pr, {"schema_version", "page_index", "page_id", "source_hash", "preprocess_version", "manifest_sha256", "lines"}, "page-result root")
    if pr.get("properties", {}).get("schema_version", {}).get("const") != "recognition.page_result/1.0":
        fail("page-result: schema_version const mismatch")
    if pr.get("properties", {}).get("lines", {}).get("minItems") != 1:
        fail("page-result: lines must require at least one line")
    line_refs = [x.get("$ref") for x in pr.get("properties", {}).get("lines", {}).get("items", {}).get("oneOf", []) if isinstance(x, dict)]
    if set(line_refs) != {
        "urn:guitar-score:recognition:schema:line-result:1.0",
        "urn:guitar-score:recognition:schema:line-result:1.1",
    }:
        fail("page-result: lines must accept complete LineResult 1.0 or 1.1 only")

    pb = docs.get("page-evidence-bundle.schema.json", {})
    need(pb, {"schema_version", "files"}, "page-evidence-bundle root")
    if pb.get("properties", {}).get("schema_version", {}).get("const") != "recognition.page_evidence_bundle/1":
        fail("page-evidence-bundle: schema_version const mismatch")
    files_schema = pb.get("properties", {}).get("files", {})
    if files_schema.get("minItems") != 3 or files_schema.get("maxItems") != 3:
        fail("page-evidence-bundle: files must have exactly three payload entries")
    entry = pb.get("$defs", {}).get("entry", {})
    need(entry, {"name", "bytes", "sha256"}, "page-evidence-bundle entry")
    names = entry.get("properties", {}).get("name", {}).get("enum", [])
    if names != ["manifest.json", "result.json", "evidence.json"]:
        fail("page-evidence-bundle: files enum/order mismatch")


def main() -> int:
    if not ROOT.is_dir():
        fail(f"directory missing: {ROOT}")
    docs = load_all()
    for name, doc in docs.items():
        check_top(name, doc)
        walk(doc, name)
    check_sentinels(docs)
    if failures:
        print("recognition contract validation FAILED:", file=sys.stderr)
        for item in failures:
            print(f"  x {item}", file=sys.stderr)
        return 1
    print(f"recognition contracts OK: {len(docs)} schema(s): draft 2020-12, refs resolved, sentinels present")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
