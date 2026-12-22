#!/usr/bin/env python3
"""Read-only evidence for V21-203/S5 v87 (effective S4 profile propagation).

Checks that the engine binds the v86 one-shot request factory's effective
ModelProfile before calling a reviewer and uses the same request for evidence
and cache keys.  Does not run Gradle/Kotlin, send a request, or write files.
"""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ReviewModelBinding.kt":
        "d97d70f9f791870069c51bcffc74a1e26a7c1f63e78f11b7407d7ec043528a04",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "60f6e4ce1015867cc55de7c9ff6cbf0882235a4f7d6a8c735bddd5537279a6c2",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactory.kt":
        "5755ba4505384b94e07006bd81fe05d48422b078ecfcfc4beecddb99eb5d80f3",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt":
        "91c99ec54b708505bebebf982e11dc4113e0b72b01169133d8f5e78f2e3bd149",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt":
        "0bfdc703ab5bc0af1fde6cab25f4a8b5f51c71b79065b39793d9433af4d6f0ea",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactoryTest.kt":
        "1f47374d3f9ae62617f4858357a13c97d985ecc1f444ccc6b4f21e6a1f52fddc",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceCacheTest.kt":
        "ae97c69e76d95f24b03ba76bc54ed40cc9d2654a8d176f5c0c5d7b3e9d8cdfc6",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-REQUEST-FACTORY-v86.md":
        "510ba789d4ac2d680898fff8e27adf83ef12fbd35692b835670b74e8d29c47ed",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-Q06-GUARD-v85.md":
        "f01f80d28d04a87f8cce4e33f034dfa1f606a767bfe0b46ad512d5c9fb542f54",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md":
        "9d4d91569aba432bb85d6c495f757b37a6df637efe49a08be87442234e4fe65a",
}

BINDING = next(k for k in INPUTS if k.endswith("/S4ReviewModelBinding.kt"))
ENGINE = next(k for k in INPUTS if k.endswith("/S4VerificationEngine.kt"))
ENGINE_TEST = next(k for k in INPUTS if k.endswith("/S4VerificationEngineTest.kt"))
FACTORY_TEST = next(k for k in INPUTS if k.endswith("/S4OneShotRequestFactoryTest.kt"))
CACHE_TEST = next(k for k in INPUTS if k.endswith("/RecognitionEvidenceCacheTest.kt"))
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


def junit_one(base: str, name: str) -> tuple[int, int, int, int]:
    files = sorted((ROOT / base).glob(f"TEST-*{name}.xml"))
    require(len(files) == 1, f"expected one JUnit report for {name}, got {len(files)}")
    root = ET.parse(files[0]).getroot()
    return tuple(int(root.attrib.get(k, "0")) for k in ("tests", "failures", "errors", "skipped"))


def main() -> dict:
    for path, expected in INPUTS.items():
        require(sha256((ROOT / path).read_bytes()) == expected, f"input changed: {path}")

    binding_raw = text(BINDING)
    binding = code_only(binding_raw)
    engine = code_only(text(ENGINE))
    factory = code_only(text(next(k for k in INPUTS if k.endswith("/S4OneShotRequestFactory.kt"))))
    engine_tests = text(ENGINE_TEST)
    factory_tests = text(FACTORY_TEST)
    cache_tests = text(CACHE_TEST)

    # New boundary is pure commonMain and exposes only a profile-producing function.
    require(binding_raw.startswith("package com.guitarscore.core.recognition.verify\n"),
            "binding package changed")
    require(not re.search(r"\b(expect|actual)\b", binding), "binding must not use platform declarations")
    require("import java." not in binding and "import javax." not in binding and
            "import android." not in binding, "binding must stay pure commonMain")
    require("fun interface S4ReviewModelBinder" in binding, "binder interface missing")
    require("fun bind(request: S4ReviewRequest): ModelProfile" in binding,
            "binder signature must return only ModelProfile")
    require("class S4OneShotReviewModelBinder(" in binding, "one-shot binder missing")
    require("override fun bind(request: S4ReviewRequest): ModelProfile" in binding,
            "one-shot binder override missing")
    require(binding.count("S4OneShotRequestFactory.prepare(") == 1,
            "binder must call the one-shot factory exactly once")
    require("S4OneShotRequestFactory.prepare(request, config).request.model" in binding,
            "binder must return the prepared request's effective ModelProfile")
    require("data class S4OneShotRequestConfig(" not in binding,
            "binder must reuse the existing one-shot config")
    for forbidden in (
        "RecognitionModelTransport", "S4RedPointReviewer", "S4VerificationEngine", "S4ReviewResult",
        "S4ReviewUsage", "S4VerificationOutcome", "RecognitionEvidence", "S4AttemptRecord",
        "CachingS4RedPointReviewer", "PageFinalizer", "RecognitionModelRequest", "RecognitionModelResponse",
        "Dispatchers", "Coroutine", "Thread", "ProcessBuilder", ".complete(",
    ):
        require(forbidden not in binding, f"binder code must not reference {forbidden}")
    require(".copy(" not in binding and ".line" not in binding and ".crop" not in binding and ".redPoint" not in binding,
            "binder must not rewrite or read back request parts")
    require("config: S4OneShotRequestConfig = S4OneShotRequestConfig()" in binding,
            "one-shot binder default must be the existing default config")

    # Engine binds before the only reviewer call, then passes that exact request everywhere.
    require("private val modelBinder: S4ReviewModelBinder = S4OneShotReviewModelBinder()" in engine,
            "engine default one-shot binder missing")
    require(engine.count("modelBinder.bind(") == 1, "engine must bind exactly once per attempt")
    require(engine.count("reviewer.review(") == 1, "engine must keep one reviewer call")
    require(engine.count("S4ReviewRequest(") == 1, "engine must keep one S4ReviewRequest construction")
    require("val unboundRequest = S4ReviewRequest(" in engine, "unbound request missing")
    require("val request = unboundRequest.copy(model = modelBinder.bind(unboundRequest))" in engine,
            "bound request must carry the effective profile before review")
    bind_at = engine.index("modelBinder.bind(unboundRequest)")
    review_at = engine.index("reviewer.review(request)")
    require(bind_at < review_at, "profile must be bound before calling reviewer")
    bound_line_at = engine.index("val request = unboundRequest.copy(model = modelBinder.bind(unboundRequest))")
    require("unboundRequest" not in engine[engine.index("\n", bound_line_at):],
            "unbound request must not be used after binding")
    require("val call: EvidenceCall = buildCall(" not in engine, "unexpected duplicate buildCall")
    require("val call = buildCall(\n                callIndex, request," in engine,
            "successful call evidence must use bound request")
    require(engine.count("buildCall(") == 3, "expected buildCall declaration plus two call sites")
    require("val cacheKey = S4ReviewCacheKeys.keyFor(request)" in engine,
            "cache key must come from bound request")
    require("promptVersion = request.model.promptVersion" in engine and
            "promptHash = request.model.promptHash" in engine and
            "paramsHash = request.model.paramsHash" in engine,
            "EvidenceCall must copy bound profile hashes")
    require("reviewer.modelVersion = " not in engine and "model.modelId = " not in engine,
            "must not take model self-report fields")
    for literal in ("S4ReviewModelBinder", "S4OneShotReviewModelBinder"):
        for root_name in ("core/recognition/src/commonMain", "ios/app/src/commonMain",
                          "tools/recognition-cli/src/main"):
            root = ROOT / root_name
            if not root.exists():
                continue
            for path in root.rglob("*.kt"):
                if path in (ROOT / BINDING, ROOT / ENGINE):
                    continue
                require(literal not in path.read_text(encoding="utf-8"),
                        f"{literal} unexpectedly referenced from {path.relative_to(ROOT)}")
    require("S4OneShotRequestFactory" not in code_only(text(ENGINE)),
            "engine must only bind via the interface, not construct requests itself")

    # The existing factory remains the single source of the v86 protocol and effective profile.
    require("const val PROMPT_VERSION: String = \"v21-s4-one-shot-1.0.0\"" in factory,
            "v86 prompt version changed")
    require("val effectiveProfile = review.model.copy(" in factory,
            "factory effective profile computation changed")
    require("PageLineCanonicalJson.write(this, line)" in factory,
            "factory canonical line reuse changed")
    require("require(review.round > 0)" in factory and
            "require(crop.redPointId == redPoint.id)" in factory and
            "require(Sha256.hex(crop.pngBytes) == crop.pngSha256)" in factory,
            "factory preconditions changed")

    # Q-06 conservative guard is still in place in v87; v87 does not silently unlock S4.
    require("object S4AutomaticReviewGuard" in engine, "R-04 guard missing")
    require('violations.any { it.code == "R-04" }' in engine, "guard rule code changed")
    require("if (S4AutomaticReviewGuard.blocksAutomaticReview(workingViolations))" in engine,
            "guard call missing")
    guard_at = engine.index("if (S4AutomaticReviewGuard.blocksAutomaticReview(workingViolations))")
    loop_at = engine.index("for (redPoint in initialRedPoints)")
    require(guard_at < loop_at < review_at, "guard must run before redpoint loop and reviewer")
    require('const val R04_PENDING_REASON: String =' in engine, "guard pending reason missing")
    require("Q-06 待决" in engine, "guard must still record Q-06 pending in v87")

    # Unchanged public S4/frozen model surfaces are explicitly anchored by content.
    types = code_only(text(next(k for k in INPUTS if k.endswith("/S4VerificationTypes.kt"))))
    require("data class S4ReviewRequest(" in types and "data class S4ReviewResult(" in types and
            "data class S4ReviewUsage(" in types, "S4 public data classes changed")
    require("sealed interface S4Patch" in types and types.count("data class ", types.index("sealed interface S4Patch"),
            types.index("data class S4ReviewUsage")) >= 4, "S4 patch variants changed")
    require("observ" not in code_only(types[types.index("sealed interface S4Patch"):types.index("data class S4ReviewUsage")]).lower(),
            "v87 must not add observation patch")
    cache = code_only(text(next(k for k in INPUTS if k.endswith("/RecognitionCache.kt"))))
    require("fun keyFor(request: S4ReviewRequest): String = materialFor(request).keyHex()" in cache,
            "cache key derivation changed")
    require("promptHash = request.model.promptHash" in cache and
            "paramsHash = request.model.paramsHash" in cache,
            "cache key must include bound effective profile")

    # New tests and updated inherited expectations.
    require("fun defaultOneShotBinderKeepsReviewerRequestEvidenceAndCacheProfileAligned()" in engine_tests,
            "engine binding regression test missing")
    for needle in (
        "assertEquals(prepared.request.model, request.model",
        "assertEquals(request.model.promptVersion, call.promptVersion)",
        "assertEquals(request.model.promptHash, call.promptHash)",
        "assertEquals(request.model.paramsHash, call.paramsHash)",
        "assertEquals(S4ReviewCacheKeys.keyFor(request), call.cacheKey)",
        "assertNotEquals(reviewerModel.promptHash, request.model.promptHash",
    ):
        require(needle in engine_tests, f"engine binding assertion missing: {needle}")
    require("fun modelBinderReturnsOnlyTheEffectiveProfileAndUsesTheSameConfiguration()" in factory_tests,
            "binder config regression test missing")
    for needle in (
        "S4OneShotReviewModelBinder(config)",
        "assertEquals(S4OneShotRequestFactory.prepare(review, config).request.model, profile)",
        "assertEquals(config.paramsHash, profile.paramsHash)",
        "assertEquals(review.model, review.model",
        "assertEquals(profile, binder.bind(rebound)",
    ):
        require(needle in factory_tests, f"binder config assertion missing: {needle}")
    require("引擎必须把本次实际摘要绑定到缓存/账目" in cache_tests,
            "cache test must assert bound effective profile")
    require("assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, capturedModel.promptVersion)" in cache_tests,
            "cache test must assert new prompt version")

    core = junit_counts("core/recognition/build/test-results/jvmTest")
    app = junit_counts("ios/app/build/test-results/jvmTest")
    require(core == (30, 361, 0, 0, 0), f"unexpected core JUnit counts: {core}")
    require(app == (108, 877, 0, 0, 0), f"unexpected app JUnit counts: {app}")
    require(junit_one("core/recognition/build/test-results/jvmTest", "S4VerificationEngineTest") == (19, 0, 0, 0),
            "S4VerificationEngineTest counts changed")
    require(junit_one("core/recognition/build/test-results/jvmTest", "S4OneShotRequestFactoryTest") == (6, 0, 0, 0),
            "S4OneShotRequestFactoryTest counts changed")
    require(junit_one("core/recognition/build/test-results/jvmTest", "RecognitionEvidenceCacheTest") == (10, 0, 0, 0),
            "RecognitionEvidenceCacheTest counts changed")

    out = {
        "audit": "v87-s4-effective-profile-propagation",
        "date": "2026-12-22",
        "status": "read_only_audit_of_offline_implementation",
        "checks": checks,
        "inputs": INPUTS,
        "core_junit": {"suites": core[0], "tests": core[1], "failures": core[2],
                       "errors": core[3], "skipped": core[4]},
        "app_junit": {"suites": app[0], "tests": app[1], "failures": app[2],
                      "errors": app[3], "skipped": app[4]},
        "new_symbols": ["S4ReviewModelBinder", "S4OneShotReviewModelBinder"],
        "binding_default": "S4OneShotReviewModelBinder()",
        "factory_production_call_sites": 1,
        "reviewer_implementations_added": 0,
        "real_model_calls": 0,
        "r04_guard_retained": True,
        "q06_user_direction": "automatic correction first; only rare uncertain single points remain manual "
                              "(implementation starts v88; v87 does not change R-04 guard)",
    }
    return out


if __name__ == "__main__":
    print(json.dumps(main(), ensure_ascii=False, separators=(",", ":"), sort_keys=True))
