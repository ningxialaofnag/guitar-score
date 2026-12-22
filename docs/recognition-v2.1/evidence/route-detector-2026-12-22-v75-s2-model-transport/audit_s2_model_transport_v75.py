#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v75 / W-B first segment (S2 host HTTP transport).

The script reads repository files and the already-produced JUnit XML only. It does not run
Gradle, create or modify files, open sockets, call a model, or import application code.
Run from any working directory: python3 <this script>. Exit 0 iff every anchored fact holds.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
TRANSPORT = "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt"
TEST = "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransportTest.kt"
JUNIT_DIR = ROOT / "ios/app/build/test-results/jvmTest"
JUNIT_NEW = JUNIT_DIR / "TEST-com.guitarscore.app.recognition.v21.RecognitionModelHttpTransportTest.xml"

EXPECTED_HASHES = {
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransportTest.kt":
        "f0c7ae0a59a9e609832dc5910c6228125df4e16af5809647bd730623e6a4ee58",
}

# Unchanged files whose bytes anchor that the old LLM path, W-A, product entry and frozen
# protocol were not edited. ios/app/build.gradle.kts anchors that no dependency was added.
ANCHORED_UNCHANGED = {
    "ios/app/build.gradle.kts":
        "bc30aa3530ea3c5f52763cfa5c29f1825d0d101b9a0d4e06ba4038bd306e002e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt":
        "caa9bf5acf4bdb218fb4286f5f449764634e9e00a5df7fe0379f3973e846d593",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/OpenAiCompatibleTransport.kt":
        "9c6baba166a2583eb2c770b0580ec909621d6103ffbe5a4adb81a5e5fe7b993d",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/AnthropicMessagesTransport.kt":
        "97a7cfc5a400584b373687eea1a86b264a491eb847207886b1aad9f94cf9b02c",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt":
        "373f498b667b13f0bf7dc0f3228df245ba330e3c39ab08fb6386698d004f4c3e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt":
        "21653e80e2b06445b2326959428eb392f6c174fd7892250117c7145d012b52d9",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt":
        "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
}

EXPECTED_TESTCASES = sorted([
    "anthropicOffExplicitlyDisablesThinkingWithoutOutputConfig[jvm]",
    "anthropicMergesParallelToolResultsIntoOneUserTurnAndCarriesToolImages[jvm]",
    "openAiToolCallResponseAndContinuationRoundTripArgumentsExactly[jvm]",
    "openAiMapsSystemMultimodalUserToolsEffortAndPreservesRawResponse[jvm]",
    "anthropicMapsSystemMultimodalUserToolsEffortAndResponseBlocks[jvm]",
    "httpErrorsKeepRetryabilityButRedactTokenInMessage[jvm]",
    "malformedSuccessResponsesAreRejectedNotDefaultedToZeroTokensOrDroppedToolCalls[jvm]",
    "networkFailureIsSanitizedAndNotRetriedByTransport[jvm]",
    "malformedRequestsRejectedBeforeHttp[jvm]",
    "openAiRejectsToolImagesAndUnsupportedConfigurationsBeforeAnyHttpCall[jvm]",
])


class AuditError(Exception):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise AuditError(message)


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def check_hashes() -> tuple[dict[str, str], dict[str, str]]:
    actual_new: dict[str, str] = {}
    for rel, expected in EXPECTED_HASHES.items():
        require((ROOT / rel).is_file(), f"missing new file: {rel}")
        actual = sha256(ROOT / rel)
        require(actual == expected, f"new-file hash drift: {rel}: {actual} != {expected}")
        actual_new[rel] = actual
    actual_unchanged: dict[str, str] = {}
    for rel, expected in ANCHORED_UNCHANGED.items():
        require((ROOT / rel).is_file(), f"missing anchored file: {rel}")
        actual = sha256(ROOT / rel)
        require(actual == expected, f"anchored unchanged-file drift: {rel}: {actual} != {expected}")
        actual_unchanged[rel] = actual
    return actual_new, actual_unchanged


def check_source() -> dict:
    src = read(TRANSPORT)
    test = read(TEST)
    require("internal class RecognitionModelHttpTransport(" in src, "transport class missing")
    require(") : RecognitionModelTransport {" in src, "transport does not implement the frozen interface")
    require("override suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse" in src,
            "complete override signature missing")
    required_symbols = [
        "private fun openAiRequestBody(request: RecognitionModelRequest): JsonValue.Obj",
        "private fun parseOpenAiResponse(raw: String, latencyMs: Long): RecognitionModelResponse",
        "private fun anthropicRequestBody(request: RecognitionModelRequest): JsonValue.Obj",
        "private fun parseAnthropicResponse(raw: String, latencyMs: Long): RecognitionModelResponse",
        "class RecognitionModelTransportException(",
        "internal fun currentV21ModelTransport(config: ModelConfig = currentLlmModelConfig()): RecognitionModelTransport",
    ]
    for symbol in required_symbols:
        require(symbol in src, f"source symbol missing: {symbol}")

    required_wire_tokens = [
        "https-not-present",  # placeholder replaced below: source must not hard-code a provider URL
        '"tool_use"', '"tool_result"', '"input_schema"', '"thinking"', '"output_config"',
        '"tool_calls"', '"tool_call_id"', '"reasoning_effort"', '"image_url"', '"input_tokens"',
        '"output_tokens"', '"prompt_tokens"', '"completion_tokens"', "rawResponse = raw",
        "config.token.isBlank()", "[REDACTED]", "config.extraBody", "data:$mediaType;base64,${base64.encode(bytes)}",
    ]
    for token in required_wire_tokens:
        if token == "https-not-present":
            require("https://" not in src and "http://" not in src, "transport source hard-codes a URL")
        else:
            require(token in src, f"wire mapping token missing: {token}")

    forbidden_in_transport = [
        "println(", "print(", "writeText", "File(", "saveLlmRunEvidenceJson", "System.out", "System.err",
        "RecognizeThis", "LlmRecognitionEngine(", "AgentSystemRecognizer(",
    ]
    for token in forbidden_in_transport:
        require(token not in src, f"transport unexpectedly contains side effect/flow token: {token}")
    require(src.count("rawResponse = raw") == 2, "both successful protocol parsers must return rawResponse verbatim")
    require(src.count("strictNonNegativeInt(usage.raw(") == 4, "both protocols must require both token counts")
    require("recognition-model-request" not in src, "transport must not invent S2 request hashes")

    # Product-wiring zero: new symbols appear only in this new production file, nowhere else in product source.
    production_roots = [
        ROOT / "ios/app/src/commonMain", ROOT / "ios/app/src/androidMain",
        ROOT / "ios/app/src/iosMain", ROOT / "ios/app/src/jvmMain",
        ROOT / "core/llmomr/src/commonMain", ROOT / "core/recognition/src/commonMain",
    ]
    occurrences: dict[str, list[str]] = {"RecognitionModelHttpTransport": [], "currentV21ModelTransport": []}
    scanned = 0
    for base in production_roots:
        for path in sorted(base.rglob("*.kt")):
            scanned += 1
            rel = path.relative_to(ROOT).as_posix()
            text = path.read_text(encoding="utf-8")
            for symbol in occurrences:
                if symbol in text:
                    occurrences[symbol].append(rel)
    require(scanned >= 100, f"unexpectedly small production source scan: {scanned}")
    require(occurrences["RecognitionModelHttpTransport"] == [TRANSPORT],
            f"transport class escapes declaration file: {occurrences['RecognitionModelHttpTransport']}")
    require(occurrences["currentV21ModelTransport"] == [TRANSPORT],
            f"new transport factory is called by product/other source: {occurrences['currentV21ModelTransport']}")

    # The test double is in memory and goes through the same HttpWireTransport.suspend boundary.
    require("private class RecordingHttp(" in test and ") : HttpWireTransport {" in test,
            "test HTTP stand-in must implement HttpWireTransport in memory")
    require("override suspend fun post(" in test, "test HTTP stand-in missing post override")
    require("HttpWireTransport" in test and ".complete(" in test, "tests must call transport through interface")
    forbidden_test_network = ["java.net.", "HttpClient", "URL(", "okhttp", "ServerSocket", "platformPostJson"]
    for token in forbidden_test_network:
        require(token not in test, f"tests unexpectedly use real network/token: {token}")
    require("TEST_TOKEN" in test and "assertFalse(http.body.contains(TEST_TOKEN)" in test,
            "token-not-in-body assertion missing")
    require("assertNull(e.cause" in test, "network error cause sanitization assertion missing")
    require(test.count("@Test") == 10, "expected 10 @Test methods in new suite")
    require("runBlocking" in test, "suspend transport must be executed with runBlocking in tests")

    return {
        "boundary": {
            "actual_network_or_model_calls_by_audit": 0,
            "class": "com.guitarscore.app.recognition.v21.RecognitionModelHttpTransport",
            "factory": "currentV21ModelTransport(config) (internal; call sites outside own file = 0)",
            "frozen_contract_changed": False,
            "implements": "com.guitarscore.core.recognition.identify.RecognitionModelTransport",
            "new_dependencies": [],
            "old_product_path_unchanged": True,
            "product_path_switched": False,
            "production_callsites_outside_declaration": occurrences,
            "production_kotlin_files_scanned": scanned,
            "test_http_double": "RecordingHttp : HttpWireTransport (in-memory request capture, no sockets)",
            "wire_protocols": ["anthropic (Messages API)", "openai (Chat Completions)"],
            "not_claimed": [
                "real endpoint/provider compatibility", "real model recognition", "accuracy or speed",
                "S2 host per-system executor wiring", "S2 call evidence/ledger W-G05", "page capture or Score",
                "native/Android tests or K1-K6",
            ],
        },
        "source_checks": {
            "both_protocols_keep_raw_response_verbatim": True,
            "both_protocols_require_explicit_nonnegative_input_output_tokens": True,
            "hard_coded_provider_url_in_transport": False,
            "no_file_log_print_or_old_recognizer_call_in_transport": True,
            "token_redacted_in_error_messages_and_not_written_to_body": True,
        },
    }


def check_tests() -> tuple[dict, dict]:
    require(JUNIT_DIR.is_dir(), f"missing JUnit directory: {JUNIT_DIR}")
    suites = tests = failures = errors = skipped = 0
    for xml in sorted(JUNIT_DIR.glob("TEST-*.xml")):
        root = ET.parse(xml).getroot()
        require(root.tag == "testsuite", f"unexpected JUnit root in {xml.name}")
        suites += 1
        tests += int(root.attrib["tests"])
        failures += int(root.attrib["failures"])
        errors += int(root.attrib["errors"])
        skipped += int(root.attrib["skipped"])
    summary = {"suites": suites, "tests": tests, "failures": failures, "errors": errors, "skipped": skipped}
    require((suites, tests, failures, errors, skipped) == (105, 840, 0, 0, 0),
            f"unexpected full App JVM JUnit counts: {summary}")
    require(JUNIT_NEW.is_file(), f"missing new suite XML: {JUNIT_NEW}")
    new_root = ET.parse(JUNIT_NEW).getroot()
    actual_names = sorted(tc.attrib["name"] for tc in new_root.findall("testcase"))
    require(actual_names == EXPECTED_TESTCASES, f"new suite testcase names differ: {actual_names}")
    new_summary = {
        "name": new_root.attrib["name"],
        "tests": int(new_root.attrib["tests"]),
        "failures": int(new_root.attrib["failures"]),
        "errors": int(new_root.attrib["errors"]),
        "skipped": int(new_root.attrib["skipped"]),
        "testcases": actual_names,
    }
    require((new_summary["tests"], new_summary["failures"], new_summary["errors"], new_summary["skipped"]) == (10, 0, 0, 0),
            f"unexpected new suite counts: {new_summary}")
    require(new_root.findall("testcase/system-out") == [] and new_root.findall("testcase/system-err") == [],
            "JUnit shows test output; audit expects clean silent tests")
    return summary, new_summary


def main() -> int:
    try:
        new_hashes, unchanged_hashes = check_hashes()
        source = check_source()
        app_jvm, new_suite = check_tests()
    except (AuditError, OSError, KeyError, ET.ParseError) as e:
        print(f"v75 audit failed: {e}", file=sys.stderr)
        return 1
    report = {
        "adapter": {
            "anthropic": "Messages API: system, user/assistant content blocks, tool_use input object, tool_result text+images, tools input_schema, thinking/output_config effort, strict text/tool_use/usage; parallel tool results merged in one user turn",
            "openai": "Chat Completions: system, user text+image_url data URL, assistant tool_calls with raw arguments string, tool text-only result, tools function schema, explicit reasoning_effort when enabled; strict content/tool_calls/usage",
            "common": "request modelId == config.model; endpoint helpers reused; timeout passed; successful rawResponse verbatim; latency measured by monotonic clock; auth headers only in memory and token sanitized from errors",
            "fail_closed": [
                "nonempty extra_body rejected (W-G09)", "OpenAI reasoning_effort requires sendReasoningEffort=true and low/high/max (request effort outside set is INVALID_REQUEST)",
                "OpenAI tool result with images rejected, not dropped (W-G10)", "blank/mismatched model, empty messages, duplicate/blank tool names, non-object schemas/Anthropic tool inputs rejected before POST",
                "malformed or missing success fields rejected as BAD_RESPONSE; no invented zero usage or dropped unknown tool blocks",
            ],
            "new_wiring_gaps": ["W-G09", "W-G10"],
            "exception": "RecognitionModelTransportException(code,message,retryable,httpStatus) in app.v21; old S2 budget remains owner of retries",
            "source": TRANSPORT,
            "tests": TEST,
        },
        "anchored_unchanged": unchanged_hashes,
        "audit": "V21-203 W-B first segment v75 S2 host model transport",
        "boundary": source["boundary"],
        "implementation_and_tests": new_hashes,
        "status": "bounded_host_model_transport_implemented_and_tested_offline_not_wired_into_product",
        "tests": {
            "app_jvm": app_jvm,
            "new_transport_suite": new_suite,
            "source": "ios/app/build/test-results/jvmTest (read by audit; produced by ./gradlew :ios:app:jvmTest --rerun-tasks)",
            "note": "audit does not run Gradle; full App JVM suite only. Core/CLI tests not rerun this round; native/Android tests not run (D-090). Multiplatform compile was run separately and is not certified by JUnit XML.",
        },
    }
    sys.stdout.write(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
