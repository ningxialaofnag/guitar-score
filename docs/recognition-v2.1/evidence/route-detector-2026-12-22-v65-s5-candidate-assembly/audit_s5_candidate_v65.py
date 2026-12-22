#!/usr/bin/env python3
"""v65 S5 Phase-C evidence audit (read-only). Run from anywhere with the repo's /tmp jsonschema."""
from __future__ import annotations

import copy
import glob
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
sys.path.insert(0, "/tmp/gs-jsonschema")

from jsonschema import Draft202012Validator  # noqa: E402
from referencing import Registry, Resource  # noqa: E402
from referencing.jsonschema import DRAFT202012  # noqa: E402

EXPECTED_FROZEN = {
    "contracts/schema/score.schema.json": "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
    "contracts/schema/event.schema.json": "667b41a6feca91f3c0be0c12e4a231bd1b2e13f4a272a8137635b63062ab985d",
    "contracts/idl/Model.kt": "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def junit(pattern: str) -> list[dict]:
    suites = []
    for filename in sorted(glob.glob(str(ROOT / pattern))):
        root = ET.parse(filename).getroot()
        cases = []
        for case in root.findall("testcase"):
            failed = case.find("failure") is not None or case.find("error") is not None
            skipped = case.find("skipped") is not None
            cases.append({"name": case.attrib["name"], "passed": not failed and not skipped})
        suites.append({
            "suite": root.attrib.get("name", Path(filename).stem),
            "tests": int(root.attrib.get("tests", "0")),
            "failures": int(root.attrib.get("failures", "0")),
            "errors": int(root.attrib.get("errors", "0")),
            "skipped": int(root.attrib.get("skipped", "0")),
            "cases": cases,
        })
    assert suites, f"no JUnit XML matched {pattern}"
    return suites


def main() -> int:
    frozen = {rel: sha(ROOT / rel) for rel in EXPECTED_FROZEN}
    assert frozen == EXPECTED_FROZEN, "frozen contract bytes changed"

    core = junit("core/recognition/build/test-results/jvmTest/*.xml")
    cli = junit("tools/recognition-cli/build/test-results/test/*.xml")
    core_total = sum(s["tests"] for s in core)
    cli_total = sum(s["tests"] for s in cli)
    assert all(s["failures"] == 0 and s["errors"] == 0 and s["skipped"] == 0 for s in core + cli)
    core_cases = [c for s in core for c in s["cases"]]
    cli_cases = [c for s in cli for c in s["cases"]]

    e2e = {}
    for case in core_cases + cli_cases:
        m = re.match(r"^(s5ctx\d\d)_", case["name"])
        if m:
            key = m.group(1).upper().replace("S5CTX", "S5CTX-")
            assert key not in e2e, f"duplicate e2e case {key}"
            e2e[key] = case["passed"]
    expected_ids = [f"S5CTX-{i:02d}" for i in range(1, 31)]
    assert sorted(e2e) == expected_ids, sorted(e2e)
    assert all(e2e.values()), e2e

    supplements = {}
    for key, prefix in (("I-05", "i05_"), ("I-14", "i14_")):
        found = [c for c in core_cases if c["name"].startswith(prefix)]
        assert len(found) == 1 and found[0]["passed"], (key, found)
        supplements[key] = True

    score_schema = json.loads((ROOT / "contracts/schema/score.schema.json").read_text(encoding="utf-8"))
    event_schema = json.loads((ROOT / "contracts/schema/event.schema.json").read_text(encoding="utf-8"))
    Draft202012Validator.check_schema(score_schema)
    Draft202012Validator.check_schema(event_schema)
    registry = Registry().with_resources([
        (score_schema["$id"], Resource.from_contents(score_schema, default_specification=DRAFT202012)),
        (event_schema["$id"], Resource.from_contents(event_schema, default_specification=DRAFT202012)),
    ])
    validator = Draft202012Validator(score_schema, registry=registry)

    probe_dir = ROOT / "core/recognition/build/s5-v65-schema-probe"
    artifacts = {}
    for name in ("minimal-valid-candidate", "all-optional-fields-valid-candidate"):
        path = probe_dir / f"{name}.json"
        instance = json.loads(path.read_text(encoding="utf-8"))
        errors = list(validator.iter_errors(instance))
        details = [{"path": "/".join(map(str, e.absolute_path)) or "$", "message": e.message} for e in errors]
        assert not details, (name, details[:5])
        artifacts[name] = {
            "path": str(path.relative_to(ROOT)),
            "sha256": sha(path),
            "bytes": path.stat().st_size,
            "frozen_schema_errors": details,
        }

    minimal = json.loads((probe_dir / "minimal-valid-candidate.json").read_text(encoding="utf-8"))
    witness = copy.deepcopy(minimal)
    witness["harmonies"] = [{
        "measure_index": 0, "tick_in_measure": 0, "text": "C", "root_step": "C",
        "root_alter": 0, "kind": "major", "kind_text": None, "bass_step": None,
        "bass_alter": None, "frame": None,
    }]
    try:
        list(validator.iter_errors(witness))
        raise AssertionError("D-092 witness unexpectedly validated")
    except AssertionError:
        raise
    except Exception as exc:  # the frozen schema's own dangling local ref surfaces as PointerToNowhere
        defect_error = f"{type(exc).__name__}: {exc}"
        defect_error = defect_error[:500]

    assert "PointerToNowhere" in defect_error and "$defs/pitch_step" in defect_error
    harmony_def = score_schema["$defs"]["harmony_mark"]["properties"]
    dangling = []

    def collect_refs(node):
        found = []
        if isinstance(node, dict):
            if isinstance(node.get("$ref"), str):
                found.append(node["$ref"])
            for value in node.values():
                found.extend(collect_refs(value))
        elif isinstance(node, list):
            for value in node:
                found.extend(collect_refs(value))
        return found

    for key in ("root_step", "bass_step"):
        refs = collect_refs(harmony_def[key])
        assert refs == ["#/$defs/pitch_step"], (key, refs)
        if "pitch_step" not in score_schema.get("$defs", {}):
            dangling.append(f"$defs.harmony_mark.properties.{key} -> {refs[0]}")
    assert len(dangling) == 2

    report = {
        "audit_id": "v21.203.s5.candidate-phase-c/65",
        "date": "2026-12-22",
        "frozen_contract_sha256": frozen,
        "frozen_contracts_unchanged": True,
        "junit": {
            "core_recognition": {"suites": len(core), "tests": core_total, "failed": 0, "errors": 0, "skipped": 0},
            "tools_recognition_cli": {"suites": len(cli), "tests": cli_total, "failed": 0, "errors": 0, "skipped": 0},
            "suites": [{"suite": s["suite"], "tests": s["tests"], "failures": s["failures"], "errors": s["errors"], "skipped": s["skipped"]} for s in core + cli],
        },
        "s5ctx": {
            "planned": 30,
            "executed": len(e2e),
            "passed": sum(1 for v in e2e.values() if v),
            "cases": e2e,
            "task30_test_suite": next(s["suite"] for s in core for c in s["cases"] if c["name"].startswith("s5ctx30_")),
        },
        "acceptance_supplements": supplements,
        "schema_acceptance": {
            "validator": "jsonschema Draft202012Validator with frozen score.schema.json + event.schema.json (Draft 2020-12)",
            "candidates": artifacts,
            "harmony_bearing_candidates_not_validated_due_to": "D-092",
        },
        "frozen_schema_defect": {
            "id": "D-092",
            "status": "registered_unfixed",
            "dangling_refs": dangling,
            "instance_witness": "minimal candidate plus one valid HarmonyMark without frame",
            "validator_exception": defect_error,
            "schema_modified": False,
        },
        "scope": {
            "candidate_assembler": "S5CandidateScoreAssembler (new internal S5 object)",
            "failclosed_score_assembler_changed": False,
            "product_or_cli_path_changed": False,
            "real_recognition_used": False,
            "note": "30 real assertions use synthetic explicit evidence and the actual unchanged ScoreSemantics.validate; this is S5 candidate/acceptance infrastructure, not product recognition accuracy or availability.",
        },
        "next_round": "v66 Phase D: real upstream adapter design/implementation from verified page evidence to S5 explicit evidence, preserving missing/gap blockers; FailClosed remains null until proven.",
    }
    text = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    out = HERE / "s5-candidate-v65-audit.json"
    out.write_text(text, encoding="utf-8")
    sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
