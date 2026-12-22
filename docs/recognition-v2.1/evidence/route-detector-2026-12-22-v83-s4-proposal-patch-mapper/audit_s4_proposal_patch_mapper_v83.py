#!/usr/bin/env python3
"""Read-only evidence for V21-203/S5 v83 / W-C sixth segment.

Checks the pure S4ProposalPatchV1 -> S4Patch mapper added in v83: fixed
source/contract hashes, exhaustive four-branch field mapping, no value
normalisation or additional state, six passing mapper tests, no product/engine
wiring, and the unchanged Q-06 pending gate. It never runs Gradle, executes
Kotlin, calls a model or writes in the workspace.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt":
        "9e357325e205d259f7c3db365264eccfb7779abe703a1c5e0850d0e57fae4af8",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapperTest.kt":
        "1f6a790e28163eb3f2b7ce8d2017bc59b06a51ed7170811ff8b9a535a7c96a51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt":
        "502035bec4da7be89cb5c064898112555b66a51947c061dd3473b3addacf21e6",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt":
        "c7fdc2af02053688f39860d764de139c6e91192c0319e77f7ff972f6f9f17dca",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "contracts/recognition/schema/line-result.schema.json":
        "cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101",
    "contracts/recognition/schema/line-result-1.1.schema.json":
        "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md":
        "9d4d91569aba432bb85d6c495f757b37a6df637efe49a08be87442234e4fe65a",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md":
        "7260b3e4c51962a32905402b387df44a34cf2cd383cf26ce59b1e6496b7c7552",
    "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md":
        "50f48ad5f28555c9d28542f7ae72741b959923dbb69481d0190e793aee46f72a",
}

checks = 0


def require(condition: bool, message: str) -> None:
    global checks
    checks += 1
    if not condition:
        raise AssertionError(message)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def text(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


def strip_comments(source: str) -> str:
    without_block = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return re.sub(r"//[^\n]*", "", without_block)


def junit_counts(base: str) -> tuple[int, int, int, int, int]:
    files = sorted((ROOT / base).glob("TEST-*.xml"))
    tests = failures = errors = skipped = 0
    for file in files:
        root = ET.parse(file).getroot()
        tests += int(root.attrib.get("tests", "0"))
        failures += int(root.attrib.get("failures", "0"))
        errors += int(root.attrib.get("errors", "0"))
        skipped += int(root.attrib.get("skipped", "0"))
    return len(files), tests, failures, errors, skipped


def main() -> dict:
    for path, expected in INPUTS.items():
        require(sha256((ROOT / path).read_bytes()) == expected, f"input changed: {path}")

    mapper_path = next(k for k in INPUTS if k.endswith("/S4ProposalPatchMapper.kt"))
    test_path = next(k for k in INPUTS if k.endswith("/S4ProposalPatchMapperTest.kt"))
    types_path = next(k for k in INPUTS if k.endswith("/S4VerificationTypes.kt"))
    parser_path = next(k for k in INPUTS if k.endswith("/S4OneShotProposalParser.kt"))
    mapper = text(mapper_path)
    mapper_code = strip_comments(mapper)
    test = text(test_path)
    types = text(types_path)
    parser = text(parser_path)

    require("/commonMain/" in mapper_path and "/commonTest/" in test_path,
            "mapper/test are not in KMP common source sets")
    require("import " not in mapper_code, "mapper unexpectedly imports platform or network libraries")
    require("fun map(patch: S4ProposalPatchV1): S4Patch = when (patch)" in mapper_code,
            "master mapper signature differs from pure patch-to-patch function")
    require(len(re.findall(r"\bfun\b", mapper_code)) == 1 and
            len(re.findall(r"\bobject\b", mapper_code)) == 1,
            "mapper must contain exactly one object and one function")
    require(not re.search(r"\b(var|mutableListOf|mutableMapOf|mutableSetOf)\b", mapper_code),
            "mapper introduces mutable state")

    expected_branches = {
        "ReplaceEvent": [
            ("measureNumber", "patch.measureNumber"),
            ("eventId", "patch.eventId"),
            ("replacement", "patch.replacement"),
        ],
        "InsertEvent": [
            ("measureNumber", "patch.measureNumber"),
            ("index", "patch.index"),
            ("event", "patch.event"),
        ],
        "RemoveEvent": [
            ("measureNumber", "patch.measureNumber"),
            ("eventId", "patch.eventId"),
        ],
        "RemoveUnknownSymbol": [
            ("measureNumber", "patch.measureNumber"),
            ("symbolId", "patch.symbolId"),
        ],
    }
    mapped_branches: dict[str, list[tuple[str, str]]] = {}
    for kind, expected in expected_branches.items():
        match = re.search(
            rf"is S4ProposalPatchV1\.{kind} -> S4Patch\.{kind}\((.*?)\n\s*\)",
            mapper_code,
            flags=re.S,
        )
        require(match is not None, f"missing exhaustive mapper branch {kind}")
        actual = re.findall(r"(\w+)\s*=\s*([^,\n]+),", match.group(1))
        actual = [(name, value.strip()) for name, value in actual]
        require(actual == expected, f"{kind} mapping changed: {actual}")
        mapped_branches[kind] = actual

    patch_kinds = re.findall(r"data class (\w+)\s*\([^)]*\)\s*:\s*S4Patch\b", types, flags=re.S)
    require(set(patch_kinds) == set(expected_branches) and len(patch_kinds) == 4,
            f"existing S4Patch variants changed: {patch_kinds}")
    property_dto_kinds = re.findall(r"data class (\w+)\s*\([^)]*\)\s*:\s*S4ProposalPatchV1\b",
                                     parser, flags=re.S)
    require(set(property_dto_kinds) == set(expected_branches) and len(property_dto_kinds) == 4,
            f"proposal DTO variants changed: {property_dto_kinds}")

    forbidden_tokens = [
        "S4ReviewResult", "S4ReviewRequest", "S4ReviewUsage", "S4VerificationEngine",
        "S4RedPointReviewer", "S4Config", "S4AuditLedger", "S4OneShotProposalParser",
        "RecognitionModelRequest", "RecognitionModelResponse", "RecognitionModelTransport",
        "ModelProfile", "Http", "CachingS4", "kotlinx", "java.",
    ]
    token_hits = {token: len(re.findall(rf"(?<![\w]){re.escape(token)}(?![\w])", mapper_code))
                  for token in forbidden_tokens}
    token_hits = {token: count for token, count in token_hits.items() if count}
    require(not token_hits, f"mapper reaches a forbidden semantic/runtime layer: {token_hits}")
    require(not re.search(r"\bS4ProposalV1\b", mapper_code),
            "mapper interprets whole proposal/action instead of only its patch")
    require(not re.search(r"\b(throw|require|check)\s*\(", mapper_code),
            "mapper added validation/action gates instead of being structural mapping")

    test_count = len(re.findall(r"@Test\b", test))
    require(test_count == 6, f"expected 6 mapper tests, saw {test_count}")
    for kind in expected_branches:
        require(f"assertIs<S4ProposalPatchV1.{kind}>" in test and
                f"assertIs<S4Patch.{kind}>" in test,
                f"mapper test does not cover both sides for {kind}")
    require(test.count("S4ProposalPatchMapper.map(") == 7,
            "mapper invocation count differs from the six test scenarios")
    require("S4OneShotProposalParser.parse(response, \"rp-1\")" in test,
            "tests do not exercise the accepted v82 parser response")
    require("assertSame(dto.replacement, replace.replacement)" in test and
            "assertSame(dto.event, insert.event)" in test,
            "tests do not prove event object preservation")
    forbidden_test_tokens = [
        "S4ReviewResult", "S4ReviewUsage", "S4VerificationEngine", "S4Config",
        "S4RedPointReviewer", "S4AuditLedger", "S4ReviewRequest", "RecognitionModelTransport",
        "RecognitionModelRequest", "CachingS4", "Http",
    ]
    test_hits = {token: test.count(token) for token in forbidden_test_tokens if token in test}
    require(not test_hits, f"mapper tests construct/use a forbidden layer: {test_hits}")

    production_roots = [
        "core/recognition/src/commonMain",
        "ios/app/src/commonMain",
        "tools/recognition-cli/src/main",
    ]
    production_files = [
        path for base in production_roots for path in sorted((ROOT / base).rglob("*.kt"))
    ]
    external_symbol_hits = []
    for path in production_files:
        rel = path.relative_to(ROOT).as_posix()
        if rel == mapper_path:
            continue
        if "S4ProposalPatchMapper" in path.read_text(encoding="utf-8"):
            external_symbol_hits.append(rel)
    require(not external_symbol_hits,
            f"new mapper referenced outside its own main source: {external_symbol_hits}")

    combined = "\n".join(path.read_text(encoding="utf-8") for path in production_files)
    request_calls = combined.count("S4ReviewRequest(") - 1
    result_constructions = combined.count("S4ReviewResult(") - 1
    engine_constructions = combined.count("S4VerificationEngine(") - 1
    config_constructions = combined.count("S4Config(") - 1
    require(request_calls == 1, f"S4ReviewRequest construction count {request_calls} != 1")
    require(result_constructions == 0, f"S4ReviewResult construction count {result_constructions} != 0")
    require(engine_constructions == 0, f"S4VerificationEngine construction count {engine_constructions} != 0")
    require(config_constructions == 0, f"S4Config construction count {config_constructions} != 0")

    route_text = text("docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md")
    q06_line = next(line for line in route_text.splitlines() if line.startswith("| Q-06 "))
    require("待裁定" in q06_line and "不接真实模型" in q06_line,
            "Q-06 pending/real-model gate changed")

    core_counts = junit_counts("core/recognition/build/test-results/jvmTest")
    app_counts = junit_counts("ios/app/build/test-results/jvmTest")
    require(core_counts == (29, 353, 0, 0, 0), f"core JUnit counts changed: {core_counts}")
    require(app_counts == (108, 877, 0, 0, 0), f"App JUnit counts changed: {app_counts}")
    suite_file = (ROOT / "core/recognition/build/test-results/jvmTest/"
                         "TEST-com.guitarscore.core.recognition.verify.S4ProposalPatchMapperTest.xml")
    require(suite_file.is_file(), "new mapper JUnit XML missing")
    suite = ET.parse(suite_file).getroot()
    require(suite.attrib.get("name") == "S4ProposalPatchMapperTest[jvm]",
            "new mapper suite name differs")
    require(suite.attrib.get("tests") == "6" and suite.attrib.get("failures") == "0" and
            suite.attrib.get("errors") == "0" and suite.attrib.get("skipped") == "0",
            "new mapper suite did not pass 6/6")
    test_names = sorted(case.attrib["name"] for case in suite.findall("testcase"))
    require(len(test_names) == 6 and len(set(test_names)) == 6,
            "new mapper suite case names unexpected")

    return {
        "check": "V21-203-S5-WC-S4-PROPOSAL-PATCH-MAPPER-v83",
        "result": "pass",
        "checks_passed": checks,
        "fixed_inputs_sha256": INPUTS,
        "facts": {
            "mapper_source_sha256": INPUTS[mapper_path],
            "mapper_test_source_sha256": INPUTS[test_path],
            "mapper_branches": mapped_branches,
            "existing_s4_patch_variants": sorted(patch_kinds),
            "proposal_patch_variants": sorted(property_dto_kinds),
            "mapper_tests": test_count,
            "mapper_calls_in_tests": 7,
            "mapper_pure_kmp_no_imports_no_mutable_state": True,
            "mapper_code_mentions_reviewer_result_usage_engine_model": False,
            "mapper_interprets_action_or_validates": False,
            "new_symbol_references_outside_own_file": 0,
            "core_junit_suites_tests_failures_errors_skipped": list(core_counts),
            "app_junit_suites_tests_failures_errors_skipped": list(app_counts),
            "mapper_test_names": test_names,
            "production_s4_review_request_constructions": request_calls,
            "production_s4_review_result_constructions": result_constructions,
            "production_s4_verification_engine_constructions": engine_constructions,
            "production_s4_config_constructions": config_constructions,
            "q06_status": "pending_user_decision",
            "real_model_s4_enabled": False,
            "s4_engine_and_types_unchanged": True,
            "s4_parser_unchanged": True,
            "frozen_contracts_and_schemas_unchanged": True,
        },
    }


if __name__ == "__main__":
    try:
        result = main()
    except Exception as error:  # noqa: BLE001 - emit a stable failing report
        print(json.dumps({"result": "fail", "error": str(error)}, ensure_ascii=False, sort_keys=True))
        sys.exit(1)
    print(json.dumps(result, ensure_ascii=False, separators=(",", ":"), sort_keys=True))
