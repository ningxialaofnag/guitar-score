#!/usr/bin/env python3
"""Read-only evidence for V21-203/S5 v86 (one-shot S4 request factory).

It checks the new pure-KMP request construction helper for the v81 protocol,
does not run Gradle/Kotlin, never sends a model request, and writes nothing in
the workspace. The helper is not wired to any reviewer or product entry.
"""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactory.kt":
        "5755ba4505384b94e07006bd81fe05d48422b078ecfcfc4beecddb99eb5d80f3",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactoryTest.kt":
        "c4f2740b07dc912d6d8da8800a5a90d7b68fb27ed1f365c07525f41f61b16bcd",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "cf4489f46db4c0c68831a653ac2509c2a1270bcffbe63413e9588d658c131f66",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageResultJson.kt":
        "3fbac6369f9f74fddf0182e7a16b4d4b1a6a191e83153252d9ee53caea6ee3fa",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageCanonical.kt":
        "132f7d91d5088bc8fd1391ce7638c93392f8461f267998ed4c43309d80c6ac00",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/StrictJson.kt":
        "0955d278502989d099472c4b2c6fa5e5eea8802055e890a0a5cf2ca25fef87c1",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt":
        "c7fdc2af02053688f39860d764de139c6e91192c0319e77f7ff972f6f9f17dca",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt":
        "91c99ec54b708505bebebf982e11dc4113e0b72b01169133d8f5e78f2e3bd149",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/AgentSystemRecognizer.kt":
        "4bddcc901f4833f5b98c05ad5e7fc3a83c22cefca4b125c9817a705172940455",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt":
        "502035bec4da7be89cb5c064898112555b66a51947c061dd3473b3addacf21e6",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt":
        "9e357325e205d259f7c3db365264eccfb7779abe703a1c5e0850d0e57fae4af8",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md":
        "9d4d91569aba432bb85d6c495f757b37a6df637efe49a08be87442234e4fe65a",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-Q06-GUARD-v85.md":
        "f01f80d28d04a87f8cce4e33f034dfa1f606a767bfe0b46ad512d5c9fb542f54",
    "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md":
        "50f48ad5f28555c9d28542f7ae72741b959923dbb69481d0190e793aee46f72a",
}

FACTORY = next(k for k in INPUTS if k.endswith("/S4OneShotRequestFactory.kt"))
FACTORY_TEST = next(k for k in INPUTS if k.endswith("/S4OneShotRequestFactoryTest.kt"))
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


def main() -> dict:
    for path, expected in INPUTS.items():
        require(sha256((ROOT / path).read_bytes()) == expected, f"input changed: {path}")

    factory_raw = text(FACTORY)
    factory = code_only(factory_raw)
    tests = text(FACTORY_TEST)
    types = code_only(text(next(k for k in INPUTS if k.endswith("/S4VerificationTypes.kt"))))
    engine = code_only(text(next(k for k in INPUTS if k.endswith("/S4VerificationEngine.kt"))))
    cache = code_only(text(next(k for k in INPUTS if k.endswith("/RecognitionCache.kt"))))

    # Public surface is only the offline config/prepared-request value objects and the pure factory.
    require(factory.startswith("package com.guitarscore.core.recognition.verify\n"), "factory package changed")
    require(not re.search(r"\b(expect|actual)\b", factory), "factory must not use platform-specific declarations")
    require("import java." not in factory and "import javax." not in factory and
            "import android." not in factory, "factory must stay pure commonMain")
    require("data class S4OneShotRequestConfig(" in factory, "request config missing")
    require("data class S4OneShotPreparedRequest(" in factory, "prepared request missing")
    require("object S4OneShotRequestFactory {" in factory, "request factory object missing")
    require("fun prepare(" in factory, "prepare entry missing")
    require("val request: RecognitionModelRequest" in factory, "prepared request is not a model request")
    require("RecognitionModelResponse" not in factory, "factory must not touch model responses")

    # This is construction only: no provider, reviewer, engine, result, usage or evidence path in code.
    for forbidden in (
        "RecognitionModelTransport", "S4RedPointReviewer", "S4VerificationEngine", "S4ReviewResult",
        "S4ReviewUsage", "S4VerificationOutcome", "RecognitionEvidence", "S4AttemptRecord",
        "CachingS4RedPointReviewer", "PageFinalizer", "Dispatchers", "Coroutine", "Thread", "ProcessBuilder",
    ):
        require(forbidden not in factory, f"factory code must not reference {forbidden}")
    require(".complete(" not in factory and "S4OneShotProposalParser.parse(" not in factory,
            "factory must not call transport or response parser")
    for sym in ("S4OneShotRequestConfig", "S4OneShotPreparedRequest", "S4OneShotRequestFactory"):
        for root_name in ("core/recognition/src/commonMain", "ios/app/src/commonMain", "tools/recognition-cli/src/main"):
            root = ROOT / root_name
            if not root.exists():
                continue
            for path in root.rglob("*.kt"):
                if path == ROOT / FACTORY:
                    continue
                require(sym not in path.read_text(encoding="utf-8"),
                        f"{sym} unexpectedly referenced from production file {path.relative_to(ROOT)}")
    require("S4OneShotRequestFactory.prepare(" not in "".join(
        p.read_text(encoding="utf-8") for root_name in
        ("core/recognition/src/commonMain", "ios/app/src/commonMain", "tools/recognition-cli/src/main")
        if (ROOT / root_name).exists() for p in (ROOT / root_name).rglob("*.kt") if p != ROOT / FACTORY
    ), "factory already has a production caller")

    # Fixed protocol versions and exact input sources.
    require('const val PROMPT_VERSION: String = "v21-s4-one-shot-1.0.0"' in factory, "new S4 prompt version missing")
    require('const val REQUEST_VERSION: String = "guitar-score.recognition.s4-one-shot-request/1"' in factory,
            "v81 request protocol version missing")
    require("v21-s2-pitch-1.0.0" not in factory, "factory must not reuse the S2 prompt")
    require("PageLineCanonicalJson.write(this, line)" in factory,
            "factory must reuse the existing canonical LineResult encoder")
    require("import com.guitarscore.core.recognition.page.PageLineCanonicalJson" in factory,
            "factory does not import the canonical line encoder")
    require("PageCanonical.appendField" in factory and "PageCanonical.appendString" in factory,
            "request data is not built with canonical JSON primitives")

    # One user message, no tools, one unchanged PNG, and no ASSISTANT/TOOL continuation.
    require("tools = emptyList()" in factory, "tools must be the empty list")
    require(factory.count("RecognitionModelRequest(") == 1, "expected exactly one model request construction")
    require(factory.count("RecognitionMessage(") == 1, "expected exactly one message construction")
    require(factory.count("RecognitionImagePart(") == 1, "expected exactly one image construction")
    require("role = MessageRole.USER" in factory, "the only message must be USER")
    require("mediaType = \"image/png\"" in factory, "image must be PNG")
    require("bytes = crop.pngBytes" in factory, "PNG bytes must be copied unchanged")
    require("width = crop.pixels.width" in factory and "height = crop.pixels.height" in factory,
            "image dimensions must come from crop pixels")
    require("messages = listOf(" in factory, "model messages must not include continuations")
    require("maxOutputTokens = config.maxOutputTokens" in factory and "temperature = config.temperature" in factory,
            "actual model parameters must be sent from config")
    # Validation is before building a request; bindings cannot silently fall through.
    for check in (
        'require(crop.redPointId == redPoint.id)',
        'require(crop.pageIndex == redPoint.pageIndex)',
        'require(crop.systemId == redPoint.systemId)',
        'require(line.systemId == redPoint.systemId)',
        'require(crop.pixels.width == crop.pixelBox.width && crop.pixels.height == crop.pixelBox.height)',
        'require(redPoint.id.isNotBlank())',
        'require(redPoint.pageIndex >= 0)',
        'require(review.round > 0)',
        'require(review.remainingBudgetCalls >= 0)',
        'require(review.preprocessVersion.isNotBlank())',
        'require(crop.pngBytes.isNotEmpty())',
        'require(Sha256.hex(crop.pngBytes) == crop.pngSha256)',
        'require(crop.pixelsSha256 == Sha256.hex(crop.pixels.pixels))',
    ):
        require(check in factory, f"missing pre-request binding check: {check}")

    user_start = factory.index("val userData = buildString")
    user_end = factory.index("val promptHash", user_start)
    user_data = factory[user_start:user_end]
    top_fields = (
        "protocol_version", "stage", "round", "remaining_budget_calls", "preprocess_version",
        "red_point", "line", "image_width", "image_height", "included_measures",
    )
    for field in top_fields:
        require(f'"{field}"' in user_data, f"user data field missing: {field}")
    positions = [user_data.index(f'"{field}"') for field in top_fields]
    require(positions == sorted(positions), "user data fields must be emitted in the documented order")
    for field in ("manifest", "context", "carry", "is_final_line", "violations", "attempts", "details", "models", "tools"):
        require(f'"{field}"' not in user_data, f"user data must not invent/provide {field}")
    require("crop.includedMeasures.forEachIndexed" in user_data, "included measures must come from crop")
    require("PageLineCanonicalJson.write(this, line)" in user_data, "line field must be the full canonical snapshot")
    red_start = factory.index("private fun writeRedPoint(")
    red_end = factory.index("private fun writeBBox", red_start)
    red_code = factory[red_start:red_end]
    for field in ("id", "page_index", "system_id", "measure", "event_id", "bbox_in_page", "triggers"):
        require(f'"{field}"' in red_code, f"red point field missing: {field}")
    for field in ("source", "reference_id", "severity", "message", "event_id", "measure", "rule_code"):
        require(f'"{field}"' in red_code, f"trigger field missing: {field}")
    for field in ("details", "observation_id", "subcase"):
        require(f'"{field}"' not in red_code, f"red point must not invent {field}")

    # Model profile: identity/effort unchanged; protocol prompt/params hashes computed from actual material.
    require("val effectiveProfile = review.model.copy(" in factory,
            "factory must copy the supplied profile, not accept model self-report")
    require("promptVersion = PROMPT_VERSION" in factory and "promptHash = promptHash" in factory and
            "paramsHash = config.paramsHash" in factory, "effective profile hash fields not bound")
    require("modelId =" not in factory and "modelVersion =" not in factory and "reasoningEffort =" not in factory,
            "factory must not rewrite model identity or reasoning effort")
    require('"recognition-s4-one-shot-prompt/1\\nversion="' in factory,
            "versioned S4 prompt digest domain missing")
    require("append(SYSTEM_PROMPT)" in factory and "append(userData)" in factory and
            "system_length=" in factory and "user_length=" in factory,
            "prompt digest must cover the actual system and per-call user text")
    require('"recognition-s4-one-shot-params/1\\n"' in factory, "versioned S4 params digest domain missing")
    require('"max_output_tokens=$maxOutputTokens' in factory and '"temperature=$temperature"' in factory,
            "params digest must cover both actual model parameters")
    require("Sha256.hex(" in factory, "factory must compute digests")
    require("S4OneShotPreparedRequest(PROMPT_VERSION, promptHash, request)" in factory,
            "prepared result does not carry the effective prompt version/hash")

    # Tests: 5 positive/negative cases, with exact key, binding, determinism and refusal assertions.
    test_names = re.findall(r"@Test\s+fun\s+(\w+)\s*\(\)", tests)
    require(len(test_names) == 5, f"expected 5 factory tests, saw {len(test_names)}")
    for required_name in (
        "preparesOneToolFreeUserMessageWithBoundImageAndCanonicalLine",
        "userMessageIsExactCanonicalProtocolDataWithoutInventedContext",
        "isDeterministicAndPromptHashChangesWithPerCallReviewData",
        "explicitParamsAreValidatedAndBoundIntoEffectiveModelProfile",
        "rejectsUnboundOrTamperedCropAndInvalidCallFactsBeforeBuildingARequest",
    ):
        require(required_name in test_names, f"factory test missing: {required_name}")
    for assertion in (
        "assertTrue(request.tools.isEmpty())",
        "assertEquals(1, request.messages.size)",
        "assertEquals(MessageRole.USER, message.role)",
        "assertTrue(message.toolCalls.isEmpty())",
        "assertTrue(image.bytes.contentEquals(png))",
        "assertEquals(text, StrictJson.stringify(root)",
        'assertFalse(text.contains("\\"details\\""),',
        "assertNotEquals(first.promptHash, nextRound.promptHash",
        "assertEquals(config.paramsHash, prepared.request.model.paramsHash)",
        "assertFailsWith<IllegalArgumentException>",
        'crop.copy(pngSha256 = "d".repeat(64))',
        'crop.copy(pixelsSha256 = "d".repeat(64))',
        'crop.copy(redPointId = "rp-other")',
        'review.copy(round = 0)',
    ):
        require(assertion in tests, f"factory tests miss assertion: {assertion}")

    # S4 engine/types still untouched and offline helper has no production caller.
    require("object S4AutomaticReviewGuard {" in engine, "v85 R-04 guard disappeared")
    require(engine.count("blocksAutomaticReview(workingViolations)") == 1, "v85 R-04 guard call changed")
    require(types.count("data class S4ReviewRequest(") == 1 and types.count("val model: ModelProfile,") >= 1,
            "S4 request model profile field changed")
    require(types.count("data class S4ReviewResult(") == 1 and types.count("data class S4ReviewUsage(") == 1,
            "S4 result/usage types changed")
    require(engine.count("reviewer.review(request)") == 1, "engine reviewer call count changed")
    require(engine.count("S4ReviewResult") >= 1 and engine.count("reviewer.review(request)") == 1,
            "engine result use or reviewer call count changed")
    for root_name in ("core/recognition/src/commonMain", "ios/app/src/commonMain", "tools/recognition-cli/src/main"):
        root = ROOT / root_name
        if not root.exists():
            continue
        for path in root.rglob("*.kt"):
            body = code_only(path.read_text(encoding="utf-8")).replace("data class ", "")
            if path.name == "S4VerificationEngine.kt":
                require(body.count("S4ReviewRequest(") == 1, "expected one engine S4ReviewRequest construction")
                require(body.count("S4ReviewUsage(") == 1, "expected one existing engine placeholder usage construction")
            if path.name == "S4VerificationTypes.kt":
                require(body.count("S4ReviewResult(") == 1 and body.count("S4ReviewUsage(") == 1 and
                        body.count("S4ReviewRequest(") == 1, "S4 types file must contain one declaration of each type")
    require(cache.count(") : S4RedPointReviewer {") == 1, "caching reviewer implementation changed")
    require(".review(request)" not in factory and ".complete(request)" not in factory,
            "factory must not invoke reviewer or transport")

    # The factory computes an effective profile, but existing engine evidence/cache still reads request.model.
    # This is a remaining wiring gap (W-G11), not a call path introduced here.
    require("promptHash = request.model.promptHash" in engine and "paramsHash = request.model.paramsHash" in engine,
            "engine evidence call profile source changed; revisit W-G11")
    require("S4ReviewCacheKeys.keyFor(request)" in engine, "engine cache key no longer derives from request profile")
    require("model = model,\n            remainingBudgetCalls = config.maxCalls - callIndex," in engine,
            "engine S4ReviewRequest construction no longer supplies the caller's profile")
    require("private fun buildCall(" in engine and "request: S4ReviewRequest," in engine,
            "engine buildCall signature changed; revisit W-G11")

    core_counts = junit_counts("core/recognition/build/test-results/jvmTest")
    app_counts = junit_counts("ios/app/build/test-results/jvmTest")
    require(core_counts == (30, 359, 0, 0, 0), f"core JUnit counts changed: {core_counts}")
    require(app_counts == (108, 877, 0, 0, 0), f"App JUnit counts changed: {app_counts}")
    suite_file = (ROOT / "core/recognition/build/test-results/jvmTest/TEST-com.guitarscore.core.recognition.verify.S4OneShotRequestFactoryTest.xml")
    require(suite_file.is_file(), "factory JUnit XML missing")
    suite = ET.parse(suite_file).getroot()
    require(suite.attrib.get("tests") == "5" and suite.attrib.get("failures") == "0" and
            suite.attrib.get("errors") == "0" and suite.attrib.get("skipped") == "0",
            "S4OneShotRequestFactoryTest did not pass 5/5")
    junit_names = sorted(case.attrib["name"] for case in suite.findall("testcase"))
    require(junit_names == sorted(f"{name}[jvm]" for name in test_names),
            "JUnit test names differ from the five source @Test names")

    route = text("docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md")
    q06_line = next(line for line in route.splitlines() if line.startswith("| Q-06 "))
    require("待裁定" in q06_line and "不接真实模型" in q06_line, "Q-06 pending/real-model gate changed")
    v85_doc = text("docs/recognition-v2.1/V21-203-S5-WC-S4-Q06-GUARD-v85.md")
    require("不声明用户选了 D" in v85_doc or "不是用户已选择 D" in v85_doc or "不宣称用户选了 D" in v85_doc,
            "v85 Q-06 guard report no longer records that it is not a user choice")
    require("下一轮 v86" in v85_doc and "S4 一次性无工具请求" in v85_doc,
            "v85 next-step scope no longer matches this factory")

    return {
        "check": "V21-203-S5-WC-S4-ONE-SHOT-REQUEST-FACTORY-v86",
        "result": "pass",
        "checks_passed": checks,
        "fixed_inputs_sha256": INPUTS,
        "facts": {
            "new_symbols": ["S4OneShotRequestConfig", "S4OneShotPreparedRequest", "S4OneShotRequestFactory"],
            "prompt_version": "v21-s4-one-shot-1.0.0",
            "request_version": "guitar-score.recognition.s4-one-shot-request/1",
            "source_line_canonical_encoder_reused": "PageLineCanonicalJson.write",
            "tools_empty": True,
            "single_user_message": True,
            "single_png_image": True,
            "model_identity_and_effort_preserved": True,
            "profile_hash_fields_bound": ["promptVersion", "promptHash", "paramsHash"],
            "params_hash_material": ["max_output_tokens", "temperature"],
            "default_max_output_tokens": 4096,
            "default_temperature": 0.0,
            "factory_test_cases": test_names,
            "factory_tests_passed": 5,
            "core_junit_suites_tests_failures_errors_skipped": list(core_counts),
            "app_junit_suites_tests_failures_errors_skipped": list(app_counts),
            "new_production_callers": 0,
            "new_reviewer_implementations": 0,
            "uses_transport_or_network": False,
            "constructs_review_result_usage_or_evidence": False,
            "q06_still_pending": True,
            "real_s4_unlocked": False,
            "remaining_profile_propagation_gap": "W-G11: effective profile returned for the model request is not propagated back to S4VerificationEngine.buildCall/cache key",
        },
    }


if __name__ == "__main__":
    print(json.dumps(main(), ensure_ascii=False, separators=(",", ":")))
