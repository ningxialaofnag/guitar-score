#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v77 / W-B third segment (S2 -> EvidenceCall candidate).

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
SOURCE = "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjection.kt"
TEST = "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjectionTest.kt"
HOST_SOURCE = "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt"
JUNIT_DIR = ROOT / "ios/app/build/test-results/jvmTest"
JUNIT_NEW = JUNIT_DIR / "TEST-com.guitarscore.app.recognition.v21.S2HostEvidenceProjectionTest.xml"

EXPECTED_HASHES = {
    SOURCE: "9c22ec6307108f12b2263f50c48539077611e45fdcb4287139ed3587bb463634",
    TEST: "4426cc4009abeed793af8c1ef0d3e6bbbc81900ec7254f77fe7faef56a29378b",
}

HOST_CHANGED = {
    HOST_SOURCE: "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
}

ANCHORED_UNCHANGED = {
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/AgentSystemRecognizer.kt":
        "4bddcc901f4833f5b98c05ad5e7fc3a83c22cefca4b125c9817a705172940455",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt":
        "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageEvidenceJson.kt":
        "43c63eaeacc9be7eb3b4dd3b63dd1a6684724abb28f9c18c75d4d81e799c8d5d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt":
        "21653e80e2b06445b2326959428eb392f6c174fd7892250117c7145d012b52d9",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt":
        "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/build.gradle.kts":
        "bc30aa3530ea3c5f52763cfa5c29f1825d0d101b9a0d4e06ba4038bd306e002e",
}

EXPECTED_TESTCASES = sorted([
    "onlyExplicitKindTableIsAllowedAndBlindStageIsNeverInvented[jvm]",
    "mergeRejectsDuplicateAndCollidingAttemptIds[jvm]",
    "knownZeroUsageIsKeptAsZeroAndUnknownCostRemainsNull[jvm]",
    "transportFailureWithoutResponseOrUsageBlocksWholeProjection[jvm]",
    "mergeRejectsNullOrUnknownS4System[jvm]",
    "traceObservationMismatchBlocksInsteadOfTrustingEitherSide[jvm]",
    "mergeIsBlockedWhenAnyS2CallIsUnrepresentable[jvm]",
    "invalidTimeLatencyIdentityAndHashesBlock[jvm]",
    "callIndexesMustStartAtOneAndSystemsMustBeContiguous[jvm]",
    "multipleSystemsKeepOrderAndDeterministicUniqueAttemptIds[jvm]",
    "observedResponseWithErrorIsRepresentableAndKeepsNonNullError[jvm]",
    "followUpKindsShareS2LineStageWhileSourceLedgerKeepsExactKinds[jvm]",
    "mergePlacesS2BeforeS4PerSystemInS2SystemOrder[jvm]",
    "mergeAllowsNoS4Calls[jvm]",
    "initialCallMapsAllFieldsWithoutInventingObservedValues[jvm]",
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


def check_hashes() -> tuple[dict[str, str], dict[str, str], dict[str, str]]:
    actual_new: dict[str, str] = {}
    for rel, expected in EXPECTED_HASHES.items():
        require((ROOT / rel).is_file(), f"missing new file: {rel}")
        actual = sha256(ROOT / rel)
        require(actual == expected, f"new file hash mismatch: {rel}: {actual}")
        actual_new[rel] = actual
    actual_changed: dict[str, str] = {}
    for rel, expected in HOST_CHANGED.items():
        require((ROOT / rel).is_file(), f"missing changed host file: {rel}")
        actual = sha256(ROOT / rel)
        require(actual == expected, f"changed host file hash mismatch: {rel}: {actual}")
        actual_changed[rel] = actual
    actual_unchanged: dict[str, str] = {}
    for rel, expected in ANCHORED_UNCHANGED.items():
        require((ROOT / rel).is_file(), f"missing anchored file: {rel}")
        actual = sha256(ROOT / rel)
        require(actual == expected, f"anchored file changed unexpectedly: {rel}: {actual}")
        actual_unchanged[rel] = actual
    return actual_new, actual_changed, actual_unchanged


def check_contract_facts() -> dict:
    schema = json.loads(read("contracts/recognition/schema/recognition-evidence.schema.json"))
    defs = schema["defs"] if "defs" in schema else schema["$defs"]
    call = defs["call"]
    totals = defs["totals"]
    require(len(call["required"]) == 20 and call["additionalProperties"] is False,
            "EvidenceCall must remain 20-field closed object")
    require(
        call["properties"]["stage"]["enum"] == [
            "s2_initial", "s2_blind", "s2_line", "s4_review", "s4_final", "s4_second_opinion",
        ],
        "stage enum changed",
    )
    require(call["properties"]["raw_response_sha256"] == {"$ref": "#/$defs/hex64"},
            "raw_response_sha256 must remain mandatory non-null hex64")
    require(defs["hex64"]["pattern"] == "^[0-9a-f]{64}$", "hex64 shape changed")
    require(call["properties"]["token_in"] == {"type": "integer", "minimum": 0}, "token_in changed")
    require(call["properties"]["token_out"] == {"type": "integer", "minimum": 0}, "token_out changed")
    require(call["properties"]["cost_usd"] == {"type": ["number", "null"], "minimum": 0}, "cost changed")
    require(set(call["properties"]["error"]["type"]) == {"string", "null"}, "error nullability changed")
    require(totals["properties"]["cost_usd"] == {"type": ["number", "null"], "minimum": 0}, "totals cost changed")

    contracts = read("core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt")
    start = contracts.index("data class EvidenceCall(")
    end = contracts.index("\n)\n", start) + 2
    block = contracts[start:end]
    fields = [
        "attemptId", "stage", "systemId", "cropSha256", "modelId", "modelVersion",
        "promptVersion", "promptHash", "reasoningEffort", "paramsHash", "cacheKey",
        "cacheHit", "startedAt", "latencyMs", "tokenIn", "tokenOut", "costUsd",
        "rawResponseSha256", "stopReason", "error",
    ]
    for field in fields:
        require(f"val {field}:" in block, f"EvidenceCall field missing: {field}")
    require("val rawResponseSha256: String," in block, "raw hash DTO field must be non-null")
    require("val costUsd: Double?," in block, "cost DTO field must be nullable")

    finalizer = read("core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt")
    require("fun S4VerificationOutcome.toPageLineOutcome(): PageLineOutcome = PageLineOutcome(" in finalizer,
            "S4 toPageLineOutcome missing")
    require("calls = ledger.calls" in finalizer, "S4 toPageLineOutcome must still use its own ledger calls")
    require("checkDuplicateIds(calls.map { it.attemptId }, \"attempt_id\")" in finalizer,
            "finalizer must reject duplicate attempt ids")
    require("val totalCost = if (calls.any { it.costUsd == null }) null else calls.sumOf { it.costUsd ?: 0.0 }" in finalizer,
            "finalizer null cost policy changed")

    s4_types = read("core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt")
    s4_to_evidence = s4_types[s4_types.index("fun toRecognitionEvidence("):]
    require("val calls = ledger.calls" in s4_to_evidence, "toRecognitionEvidence call source changed")
    require("costUsd = cost" in s4_to_evidence, "toRecognitionEvidence cost aggregation changed")
    return {
        "evidence_call_fields": 20,
        "stage_enum": call["properties"]["stage"]["enum"],
        "raw_response_sha256_required_non_null_hex64": True,
        "token_integer_minimum": 0,
        "token_unknown_representable": False,
        "cost_nullable": True,
        "error_nullable": True,
        "totals_cost_nullable": True,
        "duplicate_attempt_id_rejected_by_finalizer": True,
        "s4_to_page_line_outcome_only_ledger_calls": True,
        "s4_to_recognition_evidence_only_ledger_calls": True,
        "schema_or_dto_changed": False,
    }


def check_source() -> dict:
    src = read(SOURCE)
    test = read(TEST)
    host = read(HOST_SOURCE)
    required = [
        "internal enum class S2HostEvidenceBlockerCode",
        "internal data class S2HostEvidenceBlocker(",
        "internal sealed interface S2HostEvidenceCallProjection",
        "data class Admitted(val calls: List<EvidenceCall>)",
        "data class Blocked(val blockers: List<S2HostEvidenceBlocker>)",
        "internal data class S2HostEvidenceMergeCandidate",
        "internal sealed interface S2HostEvidenceMergeResult",
        "internal object S2HostEvidenceProjector",
        "internal object S2HostEvidenceMerger",
        "fun stageForTraceKind(kind: String): String? = when (kind)",
        "\"initial\" -> \"s2_initial\"",
        "\"tool_continue\", \"parse_retry\" -> \"s2_line\"",
        "fun attemptId(systemId: String, stage: String, callIndex: Int): String",
        "\"s2-$systemId-$stage-c$callIndex\"",
        "MISSING_RAW_RESPONSE_SHA256",
        "MISSING_OBSERVED_USAGE",
        "return if (blockers.isEmpty())",
        "S2HostEvidenceCallProjection.Admitted(calls)",
        "S2HostEvidenceCallProjection.Blocked(blockers)",
        "stage = stage,",
        "cacheHit = record.hostCacheHit,",
        "startedAt = record.startedAt,",
        "latencyMs = trace.latencyMs,",
        "tokenIn = observedUsage.inputTokens,",
        "tokenOut = observedUsage.outputTokens,",
        "costUsd = record.costUsd,",
        "rawResponseSha256 = observedRaw,",
        "stopReason = trace.stopReason,",
        "error = trace.error,",
        "S2HostEvidenceMergeResult.Blocked(p.blockers)",
        "s4BySystem.getOrPut(systemId) { mutableListOf() } += call",
        "merged += projection.filter { it.systemId == systemId }",
        "s4BySystem[systemId]?.let { merged += it }",
        "if (blockers.isNotEmpty()) return S2HostEvidenceMergeResult.Blocked(blockers)",
    ]
    for token in required:
        require(token in src, f"required source fact missing: {token}")
    require('-> "s2_blind"' not in src, "candidate must never emit s2_blind")
    require("S2HostUtcFormat.isValid(record.startedAt)" in src, "must reuse strict UTC validation")
    require("internal object S2HostUtcFormat" in host, "only visibility change expected in host file")
    require("private object S2HostUtcFormat" not in host, "old private UTC validator still present")
    for token in [
        "PageFinalizationRequest", "RecognitionPageFinalizer", "PageLineOutcome(",
        "S5CapturedPage", "RecognitionEvidence(", "AcceptedPage(", "Score(", "EvidenceBundleFile(",
        "File(", "writeText", "println(", "print(", "System.out", "System.err",
        "platformPostJson", "java.net.", "HttpClient", "URL(", "okhttp", "https://", "http://",
        "Cookie", "Authorization",
    ]:
        require(token not in src, f"forbidden side effect/frozen-object token in source: {token}")
    require("?: 0" not in src and "?: 0L" not in src, "must not fill unknown token or time with zero")
    require("repeat(64)" not in src, "must not synthesize all-zero/placeholder hashes")
    require("mock" not in src and "fake" not in src, "production source must not embed test doubles")

    production_roots = [
        ROOT / "ios/app/src/commonMain", ROOT / "ios/app/src/androidMain",
        ROOT / "ios/app/src/iosMain", ROOT / "ios/app/src/jvmMain",
        ROOT / "core/llmomr/src/commonMain", ROOT / "core/recognition/src/commonMain",
    ]
    symbols = [
        "S2HostEvidenceBlockerCode", "S2HostEvidenceBlocker", "S2HostEvidenceCallProjection",
        "S2HostEvidenceMergeCandidate", "S2HostEvidenceMergeResult", "S2HostEvidenceProjector",
        "S2HostEvidenceMerger",
    ]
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
        require(paths == [SOURCE], f"{symbol} escapes declaration file: {paths}")
    utc_occurrences: list[str] = []
    for base in production_roots:
        for path in sorted(base.rglob("*.kt")):
            if "S2HostUtcFormat" in path.read_text(encoding="utf-8"):
                utc_occurrences.append(path.relative_to(ROOT).as_posix())
    require(sorted(utc_occurrences) == sorted([HOST_SOURCE, SOURCE]),
            f"S2HostUtcFormat visibility must only serve the new adapter: {utc_occurrences}")

    require(test.count("@Test") == 15, "expected 15 @Test methods in new suite")
    for token in [
        "transportFailureWithoutResponseOrUsageBlocksWholeProjection",
        "MISSING_RAW_RESPONSE_SHA256",
        "MISSING_OBSERVED_USAGE",
        "mergePlacesS2BeforeS4PerSystemInS2SystemOrder",
        "mergeRejectsDuplicateAndCollidingAttemptIds",
        "knownZeroUsageIsKeptAsZeroAndUnknownCostRemainsNull",
    ]:
        require(token in test, f"required test fact missing: {token}")
    for token in ["java.net.", "HttpClient", "URL(", "okhttp", "ServerSocket", "platformPostJson", "java.io.File("]:
        require(token not in test, f"tests unexpectedly use real network/file token: {token}")
    return {
        "actual_network_or_model_calls_by_audit": 0,
        "policy": {
            "stage_map": {
                "initial": "s2_initial",
                "tool_continue": "s2_line",
                "parse_retry": "s2_line",
            },
            "unmapped_kind": "whole projection Blocked; no partial calls",
            "s2_blind_emitted": False,
            "source_kind_retained_outside_contract": "S2HostCallRecord.traceCall.kind remains in the host ledger",
            "attempt_id": "s2-<systemId>-<stage>-c<callIndex>; deterministic and not hostRecordId",
            "latency_ms": "traceCall.latencyMs (transport); hostElapsedMs is not written into the contract field",
            "token": "observed usage only; known 0 preserved, unknown or transport failure blocks",
            "raw_response_sha256": "observed response hash, rechecked against trace; missing/invalid blocks",
            "cost_usd": "null preserved; no zero or partial sum invented",
            "cache_hit": "hostCacheHit",
            "failure_with_observed_response": "representable with non-null error/stop reason; transport failure without response or usage blocks",
            "merge_order": "S2 systems first-appearance order; within each system S2 calls then that system's S4 calls in input order",
            "merge_rejections": [
                "any unrepresentable S2 call", "S4 attempt id blank or duplicate",
                "S4 system id null or not a S2 system on this page", "attempt id collision between S2 and S4",
            ],
        },
        "source_checks": {
            "source_sha256": EXPECTED_HASHES[SOURCE],
            "test_sha256": EXPECTED_HASHES[TEST],
            "host_source_sha256": HOST_CHANGED[HOST_SOURCE],
            "host_change": "S2HostUtcFormat private -> internal only; no behavior change",
            "source_lines": len(src.splitlines()),
            "test_lines": len(test.splitlines()),
            "only_new_symbols_declared": True,
            "product_callsites_outside_declaration": 0,
            "no_network_file_sink_or_finalizer_calls": True,
            "no_zero_or_hash_fallback": True,
            "production_kotlin_files_scanned": scanned,
            "declaration_paths": occurrences,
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
    require((suites, tests, failures, errors, skipped) == (107, 863, 0, 0, 0),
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
    require((new_summary["tests"], new_summary["failures"], new_summary["errors"], new_summary["skipped"]) == (15, 0, 0, 0),
            f"unexpected new suite counts: {new_summary}")
    require(all(tc.find("failure") is None and tc.find("error") is None and tc.find("skipped") is None
                for tc in new_root.findall("testcase")), "new suite has a non-passing testcase")
    return summary, new_summary


def main() -> int:
    try:
        new_hashes, changed_hashes, unchanged_hashes = check_hashes()
        contract = check_contract_facts()
        source = check_source()
        app_jvm, new_suite = check_tests()
    except (AuditError, OSError, KeyError, ET.ParseError, json.JSONDecodeError) as e:
        print(f"v77 audit failed: {e}", file=sys.stderr)
        return 1
    report = {
        "audit": "V21-203 W-B third segment v77 S2 host call ledger to EvidenceCall projection and S2+S4 merge candidate",
        "anchored_unchanged": unchanged_hashes,
        "changed_s2_host_file": changed_hashes,
        "implementation_and_tests": new_hashes,
        "contract_facts": contract,
        "boundary": {
            "inputs": "List<S2HostCallRecord> plus optional List<EvidenceCall> from an explicitly supplied S4 ledger",
            "output": "internal List<EvidenceCall> or internal merged List<EvidenceCall>; no RecognitionEvidence, page bundle, finalizer request/outcome, AcceptedPage, Score or MusicXML",
            "frozen_contract_changed": False,
            "new_dependencies": [],
            "product_path_switched": False,
            "writes_files_or_network": False,
            "calls_finalizer_or_runner": False,
            "real_model_called": False,
            "claim": "bounded offline DTO projection and merge candidate only",
            "not_claimed": [
                "a complete page RecognitionEvidence or evidence bundle", "real S2 recognition or model call",
                "proof of S3/S4/S5 or finalizer acceptance", "W-G05 closed across product capture and persistence",
                "W-G06, W-G07, W-G08, W-G09, W-G10 implemented", "accuracy, speed or K1-K6 acceptance",
                "native/Android tests or tri-platform tests",
            ],
        },
        "policy": source["policy"],
        "source_checks": source["source_checks"],
        "status": "bounded_s2_evidence_call_projection_and_merge_candidate_implemented_and_tested_offline_not_wired",
        "tests": {
            "app_jvm": app_jvm,
            "new_projection_suite": new_suite,
            "source": "ios/app/build/test-results/jvmTest (read by audit; produced by ./gradlew :ios:app:jvmTest --rerun-tasks)",
            "note": "audit does not run Gradle; full App JVM suite only. Core/CLI tests were not rerun this round; native/Android tests were not run (D-090). Multiplatform compile was run separately and is not certified by JUnit XML.",
        },
    }
    sys.stdout.write(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
