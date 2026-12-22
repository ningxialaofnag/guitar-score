#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v76 / W-B second segment (S2 host execution + ledger).

Reads repository files and already-produced JUnit XML only. Does not run Gradle, open sockets,
call a model, instantiate application code, or write the workspace. Run from any directory.
Exit 0 iff every anchored fact holds.
"""
from __future__ import annotations

import hashlib
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SOURCE = "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt"
TEST = "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecutionTest.kt"
JUNIT_DIR = ROOT / "ios/app/build/test-results/jvmTest"
JUNIT_NEW = JUNIT_DIR / "TEST-com.guitarscore.app.recognition.v21.S2HostPageExecutionTest.xml"

EXPECTED_HASHES = {
    SOURCE: "daeca8a5ee316e17c76683274ce5861d1eec3bf077a4f4e3c6785af83ec9d279",
    TEST: "a20db280916fc2cdf48a66337585c65aa6f71ff14f6ee8b47c3c490450cd7f1a",
}

ANCHORED_UNCHANGED = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/AgentSystemRecognizer.kt":
        "4bddcc901f4833f5b98c05ad5e7fc3a83c22cefca4b125c9817a705172940455",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/PitchLinePromptFactory.kt":
        "dc5660f2371e80129ba5016b3a13090e2318c827b3eb700d96ac2ae1628c5269",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt":
        "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt":
        "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt":
        "21653e80e2b06445b2326959428eb392f6c174fd7892250117c7145d012b52d9",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt":
        "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/build.gradle.kts":
        "bc30aa3530ea3c5f52763cfa5c29f1825d0d101b9a0d4e06ba4038bd306e002e",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
}

EXPECTED_TESTCASES = sorted([
    "parseExhaustionKeepsActualUsageButReturnsFailedNotCompleted[jvm]",
    "invalidManifestAndCropBindingsAreRejectedBeforeAnyCall[jvm]",
    "passPageRunsSystemsInManifestOrderAndCarriesOnlyPreviousResultAttributes[jvm]",
    "transportFailureStopsPageKeepsCompletedPrefixButNeverExposesPartialLines[jvm]",
    "toolRoundParseRetryAndAcceptedCallAreAllInHostLedger[jvm]",
    "invalidClockAndModelIdentityAreNeverSilentlyAccepted[jvm]",
    "skippedOrRejectedOrEmptyPagesNeverStartS2[jvm]",
    "realS1OutputFeedsSequentialS2AndCompletesWithoutClaimingProductAcceptance[jvm]",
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
        require(actual == expected, f"new file hash mismatch: {rel}: {actual}")
        actual_new[rel] = actual
    actual_unchanged: dict[str, str] = {}
    for rel, expected in ANCHORED_UNCHANGED.items():
        require((ROOT / rel).is_file(), f"missing anchored file: {rel}")
        actual = sha256(ROOT / rel)
        require(actual == expected, f"anchored file changed unexpectedly: {rel}: {actual}")
        actual_unchanged[rel] = actual
    return actual_new, actual_unchanged


def check_source() -> dict:
    src = read(SOURCE)
    test = read(TEST)
    required = [
        "internal fun interface S2HostUtcClock",
        "internal data class S2HostModelIdentity(",
        "internal data class S2HostCallRecord(",
        "val costUsd: Double? get() = null",
        "internal data class S2HostRecognizedSystem(",
        "internal sealed interface S2HostPageRun",
        "internal class S2HostPageExecutor(",
        "private val transport: RecognitionModelTransport",
        "private val promptFactory: IdentifyPromptFactory",
        "private val clock: S2HostUtcClock",
        "suspend fun recognizePage(page: S1RealPageOutput): S2HostPageRun",
        "if (typed.quality.status != \"pass\")",
        "if (typed.noStaff || typed.systems.isEmpty())",
        "for (item in prepared.systems)",
        "model = model.requestProfile()",
        "AgentSystemRecognizer(observingTransport, promptFactory, config)",
        "LineAttributes(outcome.result.clef, outcome.result.key, outcome.result.time)",
        "inherited = LineAttributes(outcome.result.clef, outcome.result.key, outcome.result.time)",
        "return S2HostPageRun.Failed(",
        "return S2HostPageRun.Completed(",
        "val lines: List<LineResult> get() = systems.map { it.outcome.result }",
        "val costUsd: Double? get() = null",
        "hostCacheHit = false",
        "if (observed.rawResponseSha256 != null)",
        "require(call.rawResponseSha256 == null && call.tokenIn == 0 && call.tokenOut == 0)",
        "if (!validClock)",
        "t::class.simpleName ?: \"Throwable\"",
        "Sha256.hex(response.rawResponse.encodeToByteArray())",
        "Sha256.hex(raw) != page.manifestSha256",
        "PageManifestJson.encode(typed) != page.manifestJson",
        "!expectedPng.contentEquals(png)",
    ]
    for token in required:
        require(token in src, f"required source fact missing: {token}")
    require("sortedBy" not in src and "sortedWith" not in src, "systems must stay in manifest order")
    forbidden = [
        "startMeasure", "G/4/4", "PageFinalizationRequest", "RecognitionPageFinalizer",
        "S5CapturedPage", "EvidenceCall(", "AcceptedPage(", "Score(", "File(", "writeText",
        "println(", "print(", "System.out", "System.err", "platformPostJson", "java.net.",
        "HttpClient", "URL(", "okhttp", "https://", "http://", "Cookie", "Authorization",
    ]
    for token in forbidden:
        require(token not in src, f"forbidden side effect/frozen-contract/route token in source: {token}")
    require(src.count("recognition/v21/S2HostPageExecution.kt") == 0, "source should not contain own path")
    require(src.count("recognizePage(page: S1RealPageOutput") == 1, "single page entry expected")
    require(src.count("delegate.complete(request)") == 1, "only the injected transport may be called")
    require(src.count("mock") == 0 and src.count("fake") == 0, "production source must not embed test doubles")
    require("Local`" not in src, "unexpected local ad-hoc path")

    production_roots = [
        ROOT / "ios/app/src/commonMain", ROOT / "ios/app/src/androidMain",
        ROOT / "ios/app/src/iosMain", ROOT / "ios/app/src/jvmMain",
        ROOT / "core/llmomr/src/commonMain", ROOT / "core/recognition/src/commonMain",
    ]
    symbols = ["S2HostPageExecutor", "S2HostCallRecord", "S2HostPageRun", "S2HostModelIdentity", "S2HostUtcClock"]
    occurrences: dict[str, list[str]] = {s: [] for s in symbols}
    scanned = 0
    for base in production_roots:
        for path in sorted(base.rglob("*.kt")):
            scanned += 1
            rel = path.relative_to(ROOT).as_posix()
            text = path.read_text(encoding="utf-8")
            for symbol in symbols:
                if symbol in text:
                    occurrences[symbol].append(rel)
    require(scanned >= 100, f"unexpectedly small production source scan: {scanned}")
    for symbol, paths in occurrences.items():
        require(paths == [SOURCE], f"{symbol} escapes declaration file into production code: {paths}")
    require("internal " in src, "new boundary must stay internal")
    require("suspend fun recognizePage" in src and "@Test" in test, "entry/test missing")

    require("private class ScriptedTransport(" in test and ") : RecognitionModelTransport {" in test,
            "test double must implement the frozen transport interface in memory")
    require("runBlocking" in test, "suspend entry must run in runBlocking")
    require("S1RealPageProducer.produce(inspection)" in test, "real W-A output integration case missing")
    require("assertEquals(listOf(\"p000-s01\", \"p000-s02\"), systems.map { it.systemId })" in test,
            "S1 integration fixture must produce two systems")
    for token in ["java.net.", "HttpClient", "URL(", "okhttp", "ServerSocket", "platformPostJson", "java.io.File("]:
        require(token not in test, f"tests unexpectedly use real network/file token: {token}")
    require("RecognitionModelTransportException(" in test, "transport failure fixture missing")
    require("RecognitionToolCall(\"t1\", \"get_line_hint\", \"{}\")" in test, "tool round fixture missing")
    require(test.count("@Test") == 8, "expected 8 @Test methods in new suite")

    return {
        "actual_network_or_model_calls_by_audit": 0,
        "boundary": {
            "class": "com.guitarscore.app.recognition.v21.S2HostPageExecutor",
            "inputs": "S1RealPageOutput + explicit model identity + injected prompt factory + injected transport + injected UTC clock",
            "only_completed_has_lines": True,
            "failure_has_partial_lines": False,
            "per_system": "manifest.systems original order; first inherited=null; later inherited=only previous real S2 LineResult clef/key/time",
            "precall_rejections": [
                "manifest hash / strict parse / canonical bytes mismatch",
                "quality.status != pass", "no systems / noStaff",
                "duplicate systemId", "missing crop or PNG", "crop size / GrayPng bytes / manifest crop hash mismatch",
            ],
            "call_ledger": "S2HostCallRecord preserves unchanged IdentifyCallRecord plus hostRecordId/systemId/cropSha256/startedAt/hostElapsedMs/hostCacheHit/observedUsage/observedRawResponseSha256; costUsd is always null",
            "failure_usage_unknown": "observedUsage=null and observedRawResponseSha256=null; trace's zero tokens/raw-null placeholders are never passed off as measured usage",
            "cache_policy": "hostCacheHit=false only for this uncached host boundary; no S2 cache wrapper",
            "frozen_evidence_or_contract_changed": False,
            "new_dependencies": [],
            "product_path_switched": False,
            "production_callsites_outside_declaration": occurrences,
            "production_kotlin_files_scanned": scanned,
            "test_double": "ScriptedTransport : RecognitionModelTransport in memory; UTC clock supplied by test; no HTTP/model/file/network",
            "not_claimed": [
                "real endpoint/provider or model call", "real recognition accuracy or speed", "K1-K6 or product acceptance",
                "S3/S4/context/carry/reviewer", "S5 capture, page evidence, bundle, Score or MusicXML",
                "W-G05 final EvidenceCall mapping (stage/attempt_id policy)", "native/Android tests or tri-platform tests",
            ],
        },
        "source_checks": {
            "inherits_actual_previous_result_not_hardcoded": True,
            "only_injected_transport_invoked": True,
            "trace_and_host_observations_reconciled": True,
            "invalid_clock_blocks_delegate": True,
            "manifest_and_crop_binding_checked_before_any_call": True,
            "no_file_network_print_or_finalizer_calls_in_source": True,
            "source_sha256": EXPECTED_HASHES[SOURCE],
            "test_sha256": EXPECTED_HASHES[TEST],
            "source_lines": len(src.splitlines()),
            "test_lines": len(test.splitlines()),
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
    require((suites, tests, failures, errors, skipped) == (106, 848, 0, 0, 0),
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
    require((new_summary["tests"], new_summary["failures"], new_summary["errors"], new_summary["skipped"]) == (8, 0, 0, 0),
            f"unexpected new suite counts: {new_summary}")
    require(new_root.findall("testcase/system-out") == [] and new_root.findall("testcase/system-err") == [],
            "JUnit shows test output; audit expects clean silent tests")
    require(all(tc.find("failure") is None and tc.find("error") is None and tc.find("skipped") is None
                for tc in new_root.findall("testcase")), "new suite has a non-passing testcase")
    return summary, new_summary


def main() -> int:
    try:
        new_hashes, unchanged_hashes = check_hashes()
        source = check_source()
        app_jvm, new_suite = check_tests()
    except (AuditError, OSError, KeyError, ET.ParseError) as e:
        print(f"v76 audit failed: {e}", file=sys.stderr)
        return 1
    report = {
        "audit": "V21-203 W-B second segment v76 S2 host page sequence and call-ledger carrier",
        "anchored_unchanged": unchanged_hashes,
        "boundary": source["boundary"],
        "implementation_and_tests": new_hashes,
        "source_checks": source["source_checks"],
        "status": "bounded_s2_host_sequence_and_call_ledger_implemented_and_tested_offline_not_wired_into_product",
        "tests": {
            "app_jvm": app_jvm,
            "new_host_execution_suite": new_suite,
            "source": "ios/app/build/test-results/jvmTest (read by audit; produced by ./gradlew :ios:app:jvmTest --rerun-tasks)",
            "note": "audit does not run Gradle; full App JVM suite only. Core/CLI tests not rerun this round; native/Android tests not run (D-090). Multiplatform compile was run separately and is not certified by JUnit XML.",
        },
    }
    sys.stdout.write(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
