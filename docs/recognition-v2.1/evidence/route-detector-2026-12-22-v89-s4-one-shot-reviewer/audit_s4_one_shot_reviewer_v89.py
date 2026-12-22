#!/usr/bin/env python3
"""Read-only evidence for V21-203/S5 v89 (bounded one-shot S4 reviewer adapter).

Checks the adapter's profile binding, single transport call, strict response
gates, host-filled usage and lack of real wiring.  Does not run Gradle/Kotlin,
send a request, or write files.
"""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S4OneShotReviewer.kt":
        "9a0726bfcf5152e18b4df1182d7341ee6d522bcbce78ffc3ab70d62880f5a693",
    "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S4OneShotReviewerTest.kt":
        "3687c81fa4c8845478d307cb3a34b3396f921cfe13ef23cf6f2d9c468d9178d7",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt":
        "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "4b4d0f83884f32b910bc84436ea66f3349bead187487b5c39e311c62ec4d77e2",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactory.kt":
        "c6edbf9b566ddbc28b6a4148752f1b4f8baacdf22f4adb4516898c049a431e21",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt":
        "85a9568d227040c6e7fb10a990936dfc4d4c3c4278de108d3c8a078514c2cebc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt":
        "bf9c5bec27bdd25c458051dcd392821b3e0c299feb84f513fd4ceed0063b9e13",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ReviewModelBinding.kt":
        "d97d70f9f791870069c51bcffc74a1e26a7c1f63e78f11b7407d7ec043528a04",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "2b8a97a175a22b0896a3453da474c3a190ab3408059d3dc9209c5850e7302428",
}

ADAPTER = next(k for k in INPUTS if k.endswith("/S4OneShotReviewer.kt"))
ADAPTER_TEST = next(k for k in INPUTS if k.endswith("/S4OneShotReviewerTest.kt"))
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


def code_only(source: str) -> str:
    source = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return re.sub(r"//[^\n]*", "", source)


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


def junit_one(base: str, suffix: str) -> tuple[int, int, int, int]:
    files = sorted((ROOT / base).glob(f"TEST-*{suffix}*.xml"))
    require(len(files) == 1, f"expected one JUnit report for {suffix}, got {len(files)}")
    root = ET.parse(files[0]).getroot()
    return tuple(int(root.attrib.get(k, "0")) for k in ("tests", "failures", "errors", "skipped"))


def main() -> dict:
    for path, expected in INPUTS.items():
        require(sha256((ROOT / path).read_bytes()) == expected, f"input changed: {path}")

    raw = text(ADAPTER)
    adapter = code_only(raw)
    test_raw = text(ADAPTER_TEST)
    test = code_only(test_raw)

    # Pure offline host adapter: one injected transport, no HTTP/config/platform wiring.
    require(raw.startswith("package com.guitarscore.app.recognition.v21\n"), "adapter package changed")
    require("internal class S4OneShotReviewer(" in adapter, "adapter class missing")
    require(") : S4RedPointReviewer {" in adapter, "adapter does not implement reviewer interface")
    require("private val transport: RecognitionModelTransport" in adapter, "transport injection missing")
    require("private val clock: S2HostUtcClock" in adapter, "host UTC clock injection missing")
    require("private val config: S4OneShotRequestConfig = S4OneShotRequestConfig()" in adapter,
            "adapter config must default to the existing one-shot config")
    for forbidden in ("RecognitionModelHttpTransport", "currentV21ModelTransport", "currentLlmModelConfig",
                      "PlatformHttp", "http", "Http", "okhttp", "ktor", "java.net", "android."):
        require(forbidden not in adapter, f"adapter must not wire network/platform: {forbidden}")
    require("Dispatchers" not in adapter and "Thread" not in adapter and "ProcessBuilder" not in adapter,
            "adapter must not create threading/process machinery")

    # Effective profile is checked before any clock/transport side effect.
    require(adapter.count("S4OneShotRequestFactory.prepare(request, config)") == 1,
            "adapter must prepare exactly once through the same config")
    require("if (prepared.request.model != request.model)" in adapter,
            "adapter must compare prepared effective profile with engine-bound request")
    require('throw S4OneShotReviewException("profile_mismatch")' in adapter,
            "profile mismatch must fail closed")
    prepare_at = adapter.index("S4OneShotRequestFactory.prepare(request, config)")
    mismatch_at = adapter.index("if (prepared.request.model != request.model)")
    clock_at = adapter.index("val startedAt = clock.nowUtc()")
    transport_at = adapter.index("transport.complete(prepared.request)")
    require(prepare_at < mismatch_at < clock_at < transport_at,
            "profile/clock checks must precede the only transport call")
    require(adapter.count("transport.complete(") == 1, "transport must be called exactly once")
    require(adapter.count("S4OneShotProposalParser.parse(") == 1, "response parser must be called once")
    require(adapter.count("S4ProposalPatchMapper::map") == 1, "mapper must be used once")
    require("S4ProposalParseResult.Rejected -> throw S4OneShotReviewException(" in adapter,
            "parser rejection must throw, not fabricate UNCERTAIN")
    require("is S4ProposalParseResult.Accepted -> parsed.proposal" in adapter,
            "accepted proposal branch missing")

    # Strict stop/tool/raw/usage gates.
    require("if (response.toolCalls.isNotEmpty())" in adapter, "tool call rejection missing")
    require('throw S4OneShotReviewException("tool_calls")' in adapter, "tool call classification missing")
    require("val stopReason = response.stopReason" in adapter and
            "if (stopReason == null || stopReason !in acceptedStopReasons)" in adapter,
            "stop reason allowlist gate missing")
    require('throw S4OneShotReviewException("stop_reason")' in adapter, "stop reason rejection missing")
    require("if (response.rawResponse.isEmpty())" in adapter, "empty raw response gate missing")
    require("if (response.inputTokens <= 0 || response.outputTokens <= 0)" in adapter,
            "zero/unknown usage gate missing")
    require('throw S4OneShotReviewException("usage_unknown")' in adapter, "usage rejection missing")
    require('DEFAULT_ACCEPTED_STOP_REASONS: Set<String> = setOf("stop", "end_turn", "stop_sequence")' in adapter,
            "accepted stop reasons changed")
    require("val startedAt = clock.nowUtc()" in adapter and "if (!S2HostUtcFormat.isValid(startedAt))" in adapter,
            "host UTC validation missing")
    require('throw S4OneShotReviewException("invalid_clock")' in adapter, "invalid clock rejection missing")
    require("catch (e: CancellationException) {\n            throw e" in adapter,
            "cancellation must propagate")
    require('throw S4OneShotReviewException("transport_failed", cause = t)' in adapter,
            "transport failure must be categorized")
    require("catch (t: Throwable)" in adapter and 'throw t' not in adapter.split("catch (t: Throwable)")[1][:300],
            "transport failure must not leak raw exception as a result")

    # Host-filled usage/evidence facts; no model self-report, no fake cost/cache.
    for needle in (
        "evidenceCropSha256 = request.crop.pngSha256",
        "startedAt = startedAt",
        "latencyMs = response.latencyMs",
        "tokenIn = response.inputTokens",
        "tokenOut = response.outputTokens",
        "costUsd = null",
        "rawResponseSha256 = Sha256.hex(response.rawResponse.encodeToByteArray())",
        "stopReason = stopReason",
        "error = null",
        "cacheHit = false",
        "action = proposal.action",
        "patch = proposal.patch?.let(S4ProposalPatchMapper::map)",
        "reason = proposal.reason",
    ):
        require(needle in adapter, f"host field missing/wrong: {needle}")
    require("response.usage" not in adapter and "response.evidence" not in adapter and "response.model" not in adapter,
            "adapter must not trust model self-reported host fields")

    # Production wiring remains absent; only self-declaration uses the adapter symbol.
    prod_files = []
    for base in ("core/recognition/src/commonMain", "ios/app/src/commonMain", "tools/recognition-cli/src/main"):
        root = ROOT / base
        if root.exists():
            prod_files += [p for p in root.rglob("*.kt") if p != ROOT / ADAPTER]
    require("S4OneShotReviewer(" not in "\n".join(p.read_text(encoding="utf-8") for p in prod_files),
            "adapter has a production construction/caller")
    require("S4OneShotReviewer(" not in code_only(text(next(k for k in INPUTS if k.endswith("/S2HostPageExecution.kt")))),
            "S2 host unexpectedly calls S4 adapter")
    require("RecognitionModelHttpTransport" not in test_raw, "test must use only a scripted transport")
    require("ScriptedS4Transport" in test_raw, "scripted transport fixture missing")
    require("transport.calls" in test and "assertEquals(1, transport.calls)" in test,
            "test must assert exactly one transport call")

    # Test intent and real JUnit outputs.
    for name in (
        "adapterAndEngineAutoCorrectR04ThroughOneStrictOfflineCall",
        "requiresSameConfigBoundProfileBeforeCallingTransport",
        "invalidClockIsRejectedBeforeTransport",
        "unsafeOrUnknownResponsesAreRejectedWithoutFabricatingAReviewResult",
        "transportFailureIsCategorizedWithoutLeakingItsMessageAsAResult",
    ):
        require(f"fun {name}()" in test_raw, f"test missing: {name}")
    for needle in (
        "val adapter = s4Reviewer(transport)",
        "val engine = S4VerificationEngine(",
        "assertEquals(1, transport.calls)",
        "assertEquals(sent.model.promptHash, call.promptHash)",
        "assertEquals(Sha256.hex(raw.encodeToByteArray()), call.rawResponseSha256)",
        "assertEquals(123, call.tokenIn)",
        "assertEquals(45, call.tokenOut)",
        'assertEquals("natural", (outcome.line.observations.single() as AccidentalObservation).glyph)',
        "assertTrue(outcome.fullyResolved)",
        'assertEquals("profile_mismatch", mismatch.code)',
        'assertEquals("invalid_clock", ex.code)',
        '"tool_calls" to base.copy',
        '"stop_reason" to base.copy(stopReason = "max_tokens")',
        '"usage_unknown" to base.copy(inputTokens = 0)',
        'assertEquals("proposal_rejected", parserEx.code)',
        "S4ProposalRejectionCode.JSON_SYNTAX",
        "S4ProposalRejectionCode.ROOT_KEYS",
    ):
        require(needle in test_raw, f"test assertion missing: {needle}")

    core = junit_counts("core/recognition/build/test-results/jvmTest")
    app = junit_counts("ios/app/build/test-results/jvmTest")
    require(core == (30, 376, 0, 0, 0), f"unexpected core counts: {core}")
    require(app == (109, 882, 0, 0, 0), f"unexpected app counts: {app}")
    reviewer_junit = junit_one("ios/app/build/test-results/jvmTest", "S4OneShotReviewerTest")
    require(reviewer_junit == (5, 0, 0, 0), f"unexpected S4OneShotReviewerTest counts: {reviewer_junit}")

    return {
        "audit": "v89-s4-one-shot-reviewer",
        "date": "2026-12-22",
        "status": "read_only_audit_of_offline_adapter",
        "checks": checks,
        "inputs": INPUTS,
        "core_junit": {"suites": core[0], "tests": core[1], "failures": core[2],
                       "errors": core[3], "skipped": core[4]},
        "app_junit": {"suites": app[0], "tests": app[1], "failures": app[2],
                      "errors": app[3], "skipped": app[4]},
        "adapter_test_junit": {"tests": reviewer_junit[0], "failures": reviewer_junit[1],
                               "errors": reviewer_junit[2], "skipped": reviewer_junit[3]},
        "transport_calls_per_review": 1,
        "real_transport_wiring": 0,
        "production_adapter_callers": 0,
        "accepted_stop_reasons": ["stop", "end_turn", "stop_sequence"],
        "failure_ledger_policy": "throws; W-G05 still open, never fabricate a successful S4ReviewResult",
        "real_model_calls": 0,
    }


if __name__ == "__main__":
    print(json.dumps(main(), ensure_ascii=False, separators=(",", ":"), sort_keys=True))
