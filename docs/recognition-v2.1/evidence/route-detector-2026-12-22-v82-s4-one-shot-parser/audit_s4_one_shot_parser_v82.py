#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v82 / W-C fifth segment.

Checks the bounded pure-Kotlin strict proposal parser added in v82: its fixed
source hashes, closed grammar constants, rejection-code test coverage, JUnit
counts, unchanged S4 engine/contracts, and absence of any reviewer/transport/
usage/engine wiring. It does not run Gradle or contact any network/model.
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
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt":
        "502035bec4da7be89cb5c064898112555b66a51947c061dd3473b3addacf21e6",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParserTest.kt":
        "5f11378cf94f9a6895e70377571d8d831ec73e366b0653bfadd8a6e322031eb1",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/StrictJson.kt":
        "0955d278502989d099472c4b2c6fa5e5eea8802055e890a0a5cf2ca25fef87c1",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/LineResultParser.kt":
        "5b69975db87bf3ce1d1623a4e99566a4aa3ab774ec425acc45379bdb500142f7",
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
        actual = sha256((ROOT / path).read_bytes())
        require(actual == expected, f"input changed: {path}")

    parser_path = next(k for k in INPUTS if k.endswith("/S4OneShotProposalParser.kt"))
    test_path = next(k for k in INPUTS if k.endswith("/S4OneShotProposalParserTest.kt"))
    strict_path = next(k for k in INPUTS if k.endswith("/StrictJson.kt"))
    line_parser_path = next(k for k in INPUTS if k.endswith("/LineResultParser.kt"))
    parser = text(parser_path)
    parser_code = strip_comments(parser)
    test = text(test_path)
    strict = text(strict_path)
    line_parser = text(line_parser_path)
    v81 = text("docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md")

    require('const val RESPONSE_VERSION: String = "guitar-score.recognition.s4-one-shot-response/1"' in parser,
            "respond version differs from v81")
    require("guitar-score.recognition.s4-one-shot-response/1" in v81,
            "v81 does not contain the response version")
    require('setOf("protocol_version", "red_point_id", "action", "patch", "reason")' in parser,
            "root keys changed")
    require('setOf("kind", "measure_number", "event_id", "replacement")' in parser,
            "replace_event keys changed")
    require('setOf("kind", "measure_number", "index", "event")' in parser,
            "insert_event keys changed")
    require('setOf("kind", "measure_number", "event_id")' in parser,
            "remove_event keys changed")
    require('setOf("kind", "measure_number", "symbol_id")' in parser,
            "remove_unknown_symbol keys changed")
    for kind in ["replace_event", "insert_event", "remove_event", "remove_unknown_symbol"]:
        require(f'"{kind}"' in parser, f"missing patch kind {kind}")
    require("data class S4ProposalV1(" in parser and "sealed interface S4ProposalPatchV1" in parser,
            "proposal DTO missing")
    require("LineResultParser.decodeEvent(value, path)" in parser,
            "parser does not reuse the frozen event decoder")
    require("StrictJson.parse(text, maxChars = maxChars)" in parser,
            "parser does not reuse strict JSON")
    require("expectedRedPointId" in parser and "redPointId.value != expectedRedPointId" in parser,
            "redPoint binding check missing")
    require('fields.keys != ROOT_KEYS' in parser and "fields.keys == expected" in parser,
            "closed-object check missing")
    require("INTEGER_LEXEME" in parser_code and '"1.0"' not in parser_code,
            "strict integer lexeme gate missing")
    require('require(expectedRedPointId.isNotBlank())' in parser,
            "blank expected redPointId is not rejected as caller error")
    require('data class Num(val value: Double, val raw: String? = null)' in strict,
            "StrictJson raw lexeme is missing")
    require('return RJson.Num(d, raw)' in strict,
            "StrictJson does not preserve raw number lexeme")
    require('internal fun decodeEvent(v: RJson, path: String): RecognitionEvent' in line_parser,
            "LineResultParser.decodeEvent visibility changed")

    code_rejections = set(re.findall(r"S4ProposalRejectionCode\.([A-Z_]+)", parser))
    enum_match = re.search(r"enum class S4ProposalRejectionCode\s*\{(.*?)\}", parser, flags=re.S)
    require(enum_match is not None, "rejection code enum missing")
    enum_codes = [x.strip() for x in enum_match.group(1).split(",") if x.strip()]
    require(len(enum_codes) == 15 and set(enum_codes) == code_rejections,
            "rejection enum/codes inconsistent")
    tested_codes = set(re.findall(r"S4ProposalRejectionCode\.([A-Z_]+)", test))
    require(tested_codes == set(enum_codes), "test does not cover every rejection code")

    test_count = len(re.findall(r"@Test\b", test))
    require(test_count == 17, f"expected 17 tests, saw {test_count}")
    require("assertIs<S4ProposalParseResult.Accepted>" in test and
            "assertIs<S4ProposalParseResult.Rejected>" in test,
            "test does not assert both parser result branches")
    require("RULE_FALSE_POSITIVE" in test and
            "ruleFalsePositiveIsOnlyParsedAsSyntaxNotAsExecutionPermission" in test,
            "test does not pin RULE_FALSE_POSITIVE as syntax only")
    require("12.0" in test and "1e0" in test and "2147483648" in test,
            "test does not pin strict integer lexemes/ranges")
    require("StrictJson.parse" in test and "RJson.Num" in test,
            "test does not exercise raw number lexeme")

    forbidden_tokens = [
        "S4ReviewResult", "S4ReviewRequest", "S4ReviewUsage", "S4VerificationEngine",
        "S4RedPointReviewer", "S4Patch", "RecognitionModelRequest", "RecognitionModelResponse",
        "RecognitionModelTransport", "ModelProfile", "Http", "CachingS4", "kotlinx", "java.",
    ]
    forbidden_hits = {token: parser_code.count(token) for token in forbidden_tokens if parser_code.count(token)}
    require(not forbidden_hits, f"parser code references forbidden layer: {forbidden_hits}")

    production_roots = [
        "core/recognition/src/commonMain",
        "ios/app/src/commonMain",
        "tools/recognition-cli/src/main",
    ]
    production_files = [
        path for base in production_roots for path in sorted((ROOT / base).rglob("*.kt"))
    ]
    new_symbols = [
        "S4OneShotProposalParser", "S4ProposalV1", "S4ProposalPatchV1",
        "S4ProposalRejectionCode", "S4ProposalRejected", "S4ProposalParseResult",
    ]
    external_symbol_hits = []
    for path in production_files:
        rel = path.relative_to(ROOT).as_posix()
        if rel == parser_path:
            continue
        source = path.read_text(encoding="utf-8")
        for symbol in new_symbols:
            if symbol in source:
                external_symbol_hits.append({"path": rel, "symbol": symbol})
    require(not external_symbol_hits, f"new parser symbols referenced elsewhere: {external_symbol_hits}")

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
    require(core_counts == (28, 347, 0, 0, 0), f"core JUnit counts changed: {core_counts}")
    require(app_counts == (108, 877, 0, 0, 0), f"App JUnit counts changed: {app_counts}")
    suite_file = ROOT / "core/recognition/build/test-results/jvmTest/TEST-com.guitarscore.core.recognition.verify.S4OneShotProposalParserTest.xml"
    require(suite_file.is_file(), "new parser JUnit XML missing")
    suite = ET.parse(suite_file).getroot()
    require(suite.attrib.get("name") == "S4OneShotProposalParserTest[jvm]",
            "new parser suite name differs")
    require(suite.attrib.get("tests") == "17" and suite.attrib.get("failures") == "0" and
            suite.attrib.get("errors") == "0" and suite.attrib.get("skipped") == "0",
            "new parser suite did not pass 17/17")
    test_names = sorted(case.attrib["name"] for case in suite.findall("testcase"))
    require(len(test_names) == 17 and len(set(test_names)) == 17,
            "new parser suite case names unexpected")

    return {
        "check": "V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82",
        "result": "pass",
        "checks_passed": checks,
        "fixed_inputs_sha256": INPUTS,
        "facts": {
            "parser_source_sha256": INPUTS[parser_path],
            "parser_test_source_sha256": INPUTS[test_path],
            "parser_rejection_codes": enum_codes,
            "parser_tests_each_code_covered": True,
            "parser_test_count": test_count,
            "parser_uses_strict_json": True,
            "parser_reuses_frozen_event_decoder": True,
            "strict_json_preserves_number_lexeme": True,
            "core_junit_suites_tests_failures_errors_skipped": list(core_counts),
            "app_junit_suites_tests_failures_errors_skipped": list(app_counts),
            "parser_test_names": test_names,
            "parser_code_mentions_reviewer_result_usage_engine": False,
            "new_symbol_references_outside_own_file": 0,
            "production_s4_review_request_constructions": request_calls,
            "production_s4_review_result_constructions": result_constructions,
            "production_s4_verification_engine_constructions": engine_constructions,
            "production_s4_config_constructions": config_constructions,
            "q06_status": "pending_user_decision",
            "real_model_s4_enabled": False,
            "s4_engine_and_types_unchanged": True,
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
