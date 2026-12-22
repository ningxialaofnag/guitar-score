#!/usr/bin/env python3
"""v52 read-only audit of the synthetic two-system aggregation fixture.

- Recomputes the expected ordered aggregation leaves independently from fixture
  inputs and checks the stored hand expectations byte-for-structure.
- Validates synthetic manifest/lines/violation/evidence fragments against frozen
  schemas with Draft 2020-12 jsonschema (optional external test dependency only).
- Parses the two synthetic 1.1 lines with the installed KMP LineResultParser via
  a tiny Java harness, to prove the fixture lines are actually parser-usable.
This does NOT implement or exercise a page finalizer/bundle, call a model, make
a real recognition result, or change KMP/contracts/product files.
"""
from __future__ import annotations

import copy
from decimal import Decimal
import hashlib
from importlib.metadata import version as package_version
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
FIXTURE = HERE / "multisystem-aggregation-fixture-v52.json"
BUILDER = HERE / "build_multisystem_fixture_v52.py"
HARNESS = HERE / "ParseFixtureLines.java"
AUDIT_OUT = HERE / "aggregation-fixture-audit-v52.json"
DEFAULT_LIB_DIR = REPO / "tools/recognition-cli/build/install/recognition-cli/lib"
LINE_SCHEMA = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
MANIFEST_SCHEMA = REPO / "contracts/recognition/schema/page-manifest.schema.json"
EVIDENCE_SCHEMA = REPO / "contracts/recognition/schema/recognition-evidence.schema.json"
VIOLATION_SCHEMA = REPO / "contracts/recognition/schema/violation.schema.json"

# The installed system python lacks jsonschema; v43 used this temporary,
# test-only checkout. It is never a product dependency.
for _candidate in (Path("/tmp/gs-jsonschema"),):
    if _candidate.exists() and str(_candidate) not in sys.path:
        sys.path.insert(0, str(_candidate))
try:
    import jsonschema
    from jsonschema import Draft202012Validator
except ImportError as exc:  # pragma: no cover - explanatory failure
    raise SystemExit("需要 jsonschema 4.x 测试依赖（v43 用法：PYTHONPATH=/tmp/gs-jsonschema python3 ...）") from exc


def sha_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha_file(path: Path) -> str:
    return sha_bytes(path.read_bytes())


def tool(name: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / name
        if candidate.exists():
            return str(candidate)
    fallback = Path("/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home/bin") / name
    if fallback.exists():
        return str(fallback)
    raise RuntimeError(f"找不到 {name}；请设置 JAVA_HOME 到 JDK 21")


def schema_errors(validator, instance) -> list[str]:
    return sorted(f"{list(e.absolute_path)}: {e.message}" for e in validator.iter_errors(instance))


def main() -> int:
    lib_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_LIB_DIR
    jars = sorted(lib_dir.glob("*.jar"))
    if not jars:
        raise RuntimeError(f"没有已安装 jar: {lib_dir}")
    cp = os.pathsep.join(str(p) for p in jars)

    fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
    assert fixture["synthetic_only"] is True and fixture["not_contract"] is True
    manifest = fixture["page_manifest"]
    lines = fixture["lines"]
    outcomes = fixture["outcome_projections"]
    expected = fixture["expected_aggregate_leaves"]

    manifest_ids = [s["system_id"] for s in sorted(manifest["systems"], key=lambda s: s["order"])]
    assert manifest_ids == ["p000-s01", "p000-s02"]
    assert [o["system_id"] for o in outcomes] == manifest_ids
    assert [o["line_system_id"] for o in outcomes] == manifest_ids
    assert [x["system_id"] for x in lines] == manifest_ids

    # 1) Frozen JSON Schema checks for fixture inputs and aggregate leaves.
    manifest_schema = json.loads(MANIFEST_SCHEMA.read_text(encoding="utf-8"))
    line_schema = json.loads(LINE_SCHEMA.read_text(encoding="utf-8"))
    evidence_schema = json.loads(EVIDENCE_SCHEMA.read_text(encoding="utf-8"))
    violation_schema = json.loads(VIOLATION_SCHEMA.read_text(encoding="utf-8"))
    manifest_errs = schema_errors(Draft202012Validator(manifest_schema), manifest)
    line_errs = {
        x["system_id"]: schema_errors(Draft202012Validator(line_schema), x) for x in lines
    }
    assert not manifest_errs, manifest_errs
    assert all(not errs for errs in line_errs.values()), line_errs

    violation_validator = Draft202012Validator(violation_schema)
    correction_validator = Draft202012Validator({
        "$schema": evidence_schema["$schema"], "$defs": evidence_schema["$defs"], "$ref": "#/$defs/correction",
    })
    pending_validator = Draft202012Validator({
        "$schema": evidence_schema["$schema"], "$defs": evidence_schema["$defs"], "$ref": "#/$defs/pending",
    })
    call_validator = Draft202012Validator({
        "$schema": evidence_schema["$schema"], "$defs": evidence_schema["$defs"], "$ref": "#/$defs/call",
    })
    totals_validator = Draft202012Validator({
        "$schema": evidence_schema["$schema"], "$defs": evidence_schema["$defs"], "$ref": "#/$defs/totals",
    })

    # 2) Parse both synthetic LineResult 1.1 docs using the already installed KMP parser.
    java = tool("java")
    javac = tool("javac")
    with tempfile.TemporaryDirectory(prefix="v52-fixture-") as td:
        tdp = Path(td)
        classes = tdp / "classes"
        classes.mkdir()
        comp = subprocess.run(
            [javac, "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), str(HARNESS)],
            cwd=REPO, text=True, capture_output=True, timeout=120,
        )
        if comp.returncode != 0:
            print(comp.stdout, comp.stderr, file=sys.stderr)
            raise RuntimeError("ParseFixtureLines.java 编译失败")
        paths = []
        for idx, doc in enumerate(lines, 1):
            p = tdp / f"synthetic-line-{idx}.json"
            p.write_text(json.dumps(doc, ensure_ascii=False), encoding="utf-8")
            paths.append(str(p))
        parsed_outputs = []
        for _ in range(2):
            run = subprocess.run(
                [java, "-Djava.awt.headless=true", "-cp", os.pathsep.join([str(classes), cp]), "ParseFixtureLines", *paths],
                cwd=REPO, text=True, capture_output=True, timeout=120,
            )
            if run.returncode != 0:
                print(run.stdout, run.stderr, file=sys.stderr)
                raise RuntimeError("KMP LineResultParser 未接受合成夹具行")
            parsed_outputs.append(run.stdout)
    assert parsed_outputs[0] == parsed_outputs[1]

    kmp_rows = []
    for raw, expected_line in zip(parsed_outputs[0].splitlines(), lines):
        cols = raw.split("\t")
        assert len(cols) == 8, cols
        basename, sysid, version, crop, events, uncertainties, obs_ids, obs_kinds = cols
        assert sysid == expected_line["system_id"]
        assert version == "recognition.line_result/1.1"
        assert crop == expected_line["crop_sha256"] == next(
            s["crop_sha256"] for s in manifest["systems"] if s["system_id"] == sysid
        )
        row = {
            "systemId": sysid, "schemaVersion": version, "cropSha256": crop,
            "eventIds": [] if events == "-" else events.split(","),
            "uncertaintyIds": [] if uncertainties == "-" else uncertainties.split(","),
            "observationIds": [] if obs_ids == "-" else obs_ids.split(","),
            "observationKinds": [] if obs_kinds == "-" else obs_kinds.split(","),
        }
        exp = fixture["expected_line_preservation"][sysid]
        assert row["schemaVersion"] == exp["schema_version"]
        assert row["eventIds"] == exp["event_ids"]
        assert row["uncertaintyIds"] == exp["uncertainty_ids"]
        assert row["observationIds"] == exp["observation_ids"]
        assert row["observationKinds"] == exp["observation_kinds"]
        kmp_rows.append(row)

    # 3) Independent recomputation of ordered aggregate leaves and explicit Decimal totals.
    def flatten(outcomes_, key):
        result = []
        for outcome in outcomes_:
            result.extend(copy.deepcopy(outcome[key]))
        return result

    contract_totals = {
        "wall_ms": fixture["page_inputs"]["wall_ms"],
        "calls": len(flatten(outcomes, "calls")),
        "token_in": sum(c["token_in"] for c in flatten(outcomes, "calls")),
        "token_out": sum(c["token_out"] for c in flatten(outcomes, "calls")),
    }
    assert contract_totals == {"wall_ms": 1250, "calls": 4, "token_in": 100, "token_out": 50}
    assert sum(c["latency_ms"] for c in flatten(outcomes, "calls")) == 1000
    assert contract_totals["wall_ms"] == 1250 and contract_totals["wall_ms"] != 1000

    ids = {
        "attempt_id": [c["attempt_id"] for c in flatten(outcomes, "calls")],
        "violation_id": [v["id"] for v in flatten(outcomes, "violations")],
        "correction_id": [c["correction_id"] for c in flatten(outcomes, "corrections")],
        "pending_id": [p["id"] for p in flatten(outcomes, "pending_list")],
    }
    for kind, values in ids.items():
        assert len(values) == len(set(values)), (kind, values)
    assert ids["attempt_id"] == ["attempt-s01-review", "attempt-s01-final", "attempt-s02-review", "attempt-s02-final"]
    assert ids["violation_id"] == ["s01-violation-1", "s02-violation-1"]
    assert ids["correction_id"] == ["s02-corr-1"]
    assert ids["pending_id"] == ["s01-pending-1", "s02-pending-1"]

    for outcome in outcomes:
        sysid = outcome["system_id"]
        ms = next(s for s in manifest["systems"] if s["system_id"] == sysid)
        for c in outcome["calls"]:
            assert c["system_id"] == sysid and c["crop_sha256"] == ms["crop_sha256"]
        for v in outcome["violations"]:
            assert not schema_errors(violation_validator, v), v["id"]
            assert v["page_index"] == manifest["page_index"] and v["system_id"] == sysid
        for c in outcome["corrections"]:
            assert not schema_errors(correction_validator, c), c
        for p in outcome["pending_list"]:
            assert not schema_errors(pending_validator, p), p

    scenario_results = []
    for name in ("all_known", "one_unknown"):
        spec = fixture["cost_scenarios"][name]
        calls = flatten(outcomes, "calls")
        by_id = {c["attempt_id"]: c for c in calls}
        overrides = spec["call_cost_overrides"]
        assert set(overrides) <= set(by_id), (set(overrides), set(by_id))
        for cid, cost in overrides.items():
            by_id[cid]["cost_usd"] = cost
        violations = flatten(outcomes, "violations")
        corrections = flatten(outcomes, "corrections")
        pendings = flatten(outcomes, "pending_list")

        costs = [None if c["cost_usd"] is None else Decimal(str(c["cost_usd"])) for c in calls]
        computed_cost = float(sum(costs)) if calls and all(c is not None for c in costs) else None
        computed_totals = {
            "wall_ms": fixture["page_inputs"]["wall_ms"],
            "calls": len(calls),
            "token_in": sum(c["token_in"] for c in calls),
            "token_out": sum(c["token_out"] for c in calls),
            "cost_usd": computed_cost,
        }
        exp = expected[name]
        assert exp["calls"] == calls, f"{name}: ordered calls or fields differ"
        assert exp["violations"] == violations
        assert exp["corrections"] == corrections
        assert exp["pending_list"] == pendings
        assert exp["totals"] == computed_totals, (name, exp["totals"], computed_totals)
        for c in exp["calls"]:
            assert not schema_errors(call_validator, c), c["attempt_id"]
        for v in exp["violations"]:
            assert not schema_errors(violation_validator, v), v["id"]
        for c in exp["corrections"]:
            assert not schema_errors(correction_validator, c)
        for p in exp["pending_list"]:
            assert not schema_errors(pending_validator, p)
        assert not schema_errors(totals_validator, exp["totals"]), name
        scenario_results.append({
            "scenario": name,
            "callOrder": [c["attempt_id"] for c in exp["calls"]],
            "callCount": len(exp["calls"]),
            "violationIds": [v["id"] for v in exp["violations"]],
            "correctionIds": [c["correction_id"] for c in exp["corrections"]],
            "pendingIds": [p["id"] for p in exp["pending_list"]],
            "totals": computed_totals,
            "zeroCostCallPreserved": any(c["cost_usd"] == 0.0 for c in exp["calls"]),
            "costAllKnown": computed_totals["cost_usd"] is not None,
        })

    known, unknown = scenario_results
    assert known == {
        "scenario": "all_known", "callOrder": ids["attempt_id"], "callCount": 4,
        "violationIds": ids["violation_id"], "correctionIds": ids["correction_id"], "pendingIds": ids["pending_id"],
        "totals": {"wall_ms": 1250, "calls": 4, "token_in": 100, "token_out": 50, "cost_usd": 0.06},
        "zeroCostCallPreserved": True, "costAllKnown": True,
    }
    assert unknown == {
        "scenario": "one_unknown", "callOrder": ids["attempt_id"], "callCount": 4,
        "violationIds": ids["violation_id"], "correctionIds": ids["correction_id"], "pendingIds": ids["pending_id"],
        "totals": {"wall_ms": 1250, "calls": 4, "token_in": 100, "token_out": 50, "cost_usd": None},
        "zeroCostCallPreserved": True, "costAllKnown": False,
    }

    identity = expected["identity"]
    assert identity == {
        "page_index": 0, "page_id": "p000", "source_hash": manifest["source"]["file_hash"],
        "preprocess_version": manifest["preprocess_version"],
        "cache_policy_version": fixture["page_inputs"]["cache_policy_version"],
        "schema_version": "recognition.evidence/1.0",
        "stage_timings": fixture["page_inputs"]["stage_timings"],
    }
    assert "result_json_sha256" not in identity
    assert "result_json_sha256" not in expected["all_known"] and "result_json_sha256" not in expected["one_unknown"]
    assert fixture["not_in_expected_aggregate"]["result_json_sha256"].startswith("NOT SET")
    assert fixture["not_in_expected_aggregate"]["bundle_fingerprint"].startswith("NOT SET")
    assert [p["id"] for p in fixture["open_policy_questions"]] == ["POL-01", "POL-02", "POL-03", "POL-04", "POL-05", "POL-06"]

    result = {
        "audit": "V21-203/S5-Q-02 v52 synthetic two-system aggregation fixture and hand-expectation audit",
        "date": "2026-12-22",
        "mode": "read-only; synthetic design data only; no finalizer/page bundle implemented or invoked; no real recognition/evidence/Score produced",
        "inputs": {
            "fixture": str(FIXTURE.relative_to(REPO)),
            "fixture_sha256": sha_file(FIXTURE),
            "builder": str(BUILDER.relative_to(REPO)),
            "builder_sha256": sha_file(BUILDER),
            "harness": str(HARNESS.relative_to(REPO)),
            "harness_sha256": sha_file(HARNESS),
            "line_result_1_1_schema_sha256": sha_file(LINE_SCHEMA),
            "page_manifest_schema_sha256": sha_file(MANIFEST_SCHEMA),
            "evidence_schema_sha256": sha_file(EVIDENCE_SCHEMA),
            "violation_schema_sha256": sha_file(VIOLATION_SCHEMA),
            "jsonschema_version": package_version("jsonschema"),
            "classpath_jars": {p.name: sha_file(p) for p in jars},
        },
        "schema_checks": {
            "validator": "Draft 2020-12 jsonschema (test-only external dependency)",
            "page_manifest_valid": True,
            "line_results_valid": {sysid: True for sysid in line_errs},
            "violation_objects_valid": True,
            "aggregate_calls_corrections_pending_totals_fragments_valid": True,
            "complete_evidence_wrapper_validated": False,
            "why_not_complete_wrapper": "result_json_sha256/canonical result bytes are intentionally pending Q-02-G3/A0; a fake hash is not inserted",
        },
        "kmp_line_fixture_parse": {
            "using": "installed KMP LineResultParser.INSTANCE.parse(json, maxChars=1000000); strict JSON/version decode",
            "repetitions": 2,
            "stdout_identical": True,
            "rows": kmp_rows,
            "both_lines_strictly_parsed": True,
            "scope": "Only proves the two synthetic LineResult 1.1 inputs are parser-usable and their observation/uncertainty ids are retained on parse; it does not test a page result serializer or finalizer.",
        },
        "independent_expected_checks": {
            "orderedCallsViolationsCorrectionsPendingMatchStoredGolden": True,
            "allKnownTotalsMatch": True,
            "oneUnknownCostTotalNullAndTokensStillKnown": True,
            "explicitKnownZeroCostPreserved": True,
            "wallMsExplicitNotSumOfCallLatency": True,
            "sumCallLatencyMs": 1000,
            "scenarios": scenario_results,
        },
        "identityAndOpenBoundary": {
            "expectedPageIdentity": identity,
            "unresolvedFields": fixture["not_in_expected_aggregate"],
            "openPolicyQuestions": fixture["open_policy_questions"],
        },
        "conclusion": "Two parser-usable synthetic 1.1 lines and two logically projected outcomes yield hand-checked ordered aggregation leaves: 4 calls, violations [s01-violation-1,s02-violation-1], correction [s02-corr-1], pending [s01-pending-1,s02-pending-1]. All-known cost $0.06; one unknown cost remains null while calls=4/tokens=100/50. No finalizer was run; result hash, stage_timings policy, zero-call cost and bundle are not defined by this fixture.",
    }
    rendered = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    AUDIT_OUT.write_text(rendered, encoding="utf-8")
    print(json.dumps({
        "output": str(AUDIT_OUT), "sha256": sha_bytes(rendered.encode("utf-8")),
        "kmpParsed": [r["systemId"] for r in kmp_rows],
        "scenarios": scenario_results,
        "openPolicyQuestions": len(fixture["open_policy_questions"]),
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
