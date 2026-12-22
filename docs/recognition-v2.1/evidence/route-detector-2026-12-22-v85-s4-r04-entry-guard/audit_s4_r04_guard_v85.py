#!/usr/bin/env python3
"""Read-only evidence for V21-203/S5 v85 (W-C eighth segment).

Checks the S4 entry guard that keeps every page containing an R-04 violation
out of automatic S4 review while Q-06 is unresolved. It verifies fixed input
hashes, the guard code and ordering, focused test evidence, and JUnit counts.
It never runs Gradle/Kotlin, calls a model, or writes in the workspace.
"""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "cf4489f46db4c0c68831a653ac2509c2a1270bcffbe63413e9588d658c131f66",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt":
        "5d09bc7366fab1b2116596953f6a5f7d3dbf86b8a3730323f8657e709e58759a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt":
        "502035bec4da7be89cb5c064898112555b66a51947c061dd3473b3addacf21e6",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt":
        "9e357325e205d259f7c3db365264eccfb7779abe703a1c5e0850d0e57fae4af8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "contracts/recognition/schema/line-result-1.1.schema.json":
        "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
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

    engine_path = next(k for k in INPUTS if k.endswith("/S4VerificationEngine.kt"))
    test_path = next(k for k in INPUTS if k.endswith("/S4VerificationEngineTest.kt"))
    engine = text(engine_path)
    tests = text(test_path)

    require("object S4AutomaticReviewGuard {" in engine, "entry guard object missing")
    require("const val R04_PENDING_REASON: String =" in engine, "fixed pending reason missing")
    require("Q-06 待决：R-04 印刷观察一致性不自动校核或结案，保留人工复核" in engine,
            "R-04 pending reason text changed")
    require("violations.any { it.code == \"R-04\" }" in engine,
            "guard must use only the existing R-04 rule code")
    require("fun blocksAutomaticReview(violations: List<Violation>): Boolean" in engine,
            "guard signature missing")
    require(engine.count("blocksAutomaticReview(") == 2,
            "expected exactly one declaration and one S4 entry call")

    initial_validation = engine.index("val initialRules = validator.validateLine(")
    initial_collect = engine.index("val initialRedPoints = collector.collect(")
    guard_at = engine.index("if (S4AutomaticReviewGuard.blocksAutomaticReview(workingViolations))")
    return_at = engine.index("return S4VerificationOutcome(", guard_at)
    calls_at = engine.index("val calls = mutableListOf<EvidenceCall>()", guard_at)
    reviewer_at = engine.index("reviewer.review(request)")
    resolved_at = engine.index("if (resolvedByCurrentState(redPoint, workingLine, workingViolations))")
    require(initial_validation < initial_collect < guard_at < return_at < reviewer_at,
            "guard must run after initial S3/red points and before reviewer calls")
    require(guard_at < resolved_at, "guard must run before automatic resolvedByCurrentState")
    require(engine.count("reviewer.review(request)") == 1,
            "there must remain exactly one real reviewer call site in the engine")

    guarded = engine[guard_at:calls_at]
    require("PendingItem(" in guarded, "guard does not produce pending items")
    require("reason = S4AutomaticReviewGuard.R04_PENDING_REASON" in guarded,
            "guard pending reasons can be bypassed")
    require("pendingList = guardedPending" in guarded, "guard does not return all red points pending")
    require("line = workingLine" in guarded, "guard must leave the workline unchanged")
    require("violations = workingViolations" in guarded, "guard must preserve complete S3 violations")
    require("budgetExhausted = false" in guarded, "guard must not claim budget exhaustion")
    for empty in ("attempts = emptyList()", "corrections = emptyList()",
                  "calls = emptyList()", "resolvedRedPointIds = emptyList()",
                  "ruleFalsePositiveViolationIds = emptyList()"):
        require(empty in guarded, f"guard ledger is not empty: missing {empty}")
    require("reviewer" not in guarded and "S4ReviewResult" not in guarded and
            "S4ReviewUsage" not in guarded, "guard chunk references reviewer/result/usage")

    test_count = len(re.findall(r"@Test\b", tests))
    require(test_count == 18, f"expected 18 engine tests, saw {test_count}")
    new_name = "r04BlocksWholePageBeforeReviewerAndPreservesWorklineViolationsAsPending"
    require(f"fun {new_name}()" in tests, "new R-04 guard test missing")
    new_test = tests[tests.index(f"fun {new_name}()"):]
    new_test = new_test[:new_test.index("\n    }\n}")] if "\n    }\n}" in new_test else new_test
    for assertion in (
        "assertEquals(0, reviewerCalls)",
        "assertTrue(outcome.ledger.calls.isEmpty())",
        "assertTrue(outcome.ledger.attempts.isEmpty())",
        "assertTrue(outcome.ledger.corrections.isEmpty())",
        "assertTrue(outcome.ledger.resolvedRedPointIds.isEmpty())",
        "assertTrue(outcome.ledger.ruleFalsePositiveViolationIds.isEmpty())",
        "assertEquals(inputLine, outcome.line)",
        "assertEquals(before, outcome.violations)",
        "assertEquals(outcome.initialRedPoints.size, outcome.pendingList.size)",
        "it.reason == S4AutomaticReviewGuard.R04_PENDING_REASON",
        "assertFalse(outcome.fullyResolved)",
        "assertFalse(outcome.budgetExhausted)",
    ):
        require(assertion in new_test, f"new guard test misses assertion: {assertion}")
    require("it.code == \"R-04\"" in new_test and "it.code != \"R-04\"" in new_test,
            "new guard test does not prove mixed R-04 and non-R-04 red points")
    require(tests.count('AccidentalObservation("o-acc", M1, 0.9, listOf("n1"), "natural")') == 2,
            "the two observation-subject tests should use a consistent natural glyph")

    core_counts = junit_counts("core/recognition/build/test-results/jvmTest")
    app_counts = junit_counts("ios/app/build/test-results/jvmTest")
    require(core_counts == (29, 354, 0, 0, 0), f"core JUnit counts changed: {core_counts}")
    require(app_counts == (108, 877, 0, 0, 0), f"App JUnit counts changed: {app_counts}")
    suite_file = (ROOT / "core/recognition/build/test-results/jvmTest/"
                         "TEST-com.guitarscore.core.recognition.verify.S4VerificationEngineTest.xml")
    require(suite_file.is_file(), "engine JUnit XML missing")
    suite = ET.parse(suite_file).getroot()
    require(suite.attrib.get("tests") == "18" and suite.attrib.get("failures") == "0" and
            suite.attrib.get("errors") == "0" and suite.attrib.get("skipped") == "0",
            "S4VerificationEngineTest did not pass 18/18")
    names = sorted(case.attrib["name"] for case in suite.findall("testcase"))
    require(f"{new_name}[jvm]" in names, "JUnit XML lacks new R-04 guard test")

    route = text("docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md")
    q06_line = next(line for line in route.splitlines() if line.startswith("| Q-06 "))
    require("待裁定" in q06_line and "不接真实模型" in q06_line,
            "Q-06 pending/real-model gate changed")

    return {
        "check": "V21-203-S5-WC-S4-Q06-GUARD-v85",
        "result": "pass",
        "checks_passed": checks,
        "fixed_inputs_sha256": INPUTS,
        "facts": {
            "guard_object": "S4AutomaticReviewGuard",
            "guard_rule_scope": "all R-04 violations on the page",
            "guard_runs_before_reviewer_and_resolvedByCurrentState": True,
            "guard_reviewer_calls": 0,
            "guard_applies_any_patch": False,
            "guard_preserves_workline_and_violations": True,
            "guard_all_initial_redpoints_pending": True,
            "guard_ledger_all_empty": True,
            "guard_budget_exhausted": False,
            "engine_tests": test_count,
            "new_guard_test": new_name,
            "core_junit_suites_tests_failures_errors_skipped": list(core_counts),
            "app_junit_suites_tests_failures_errors_skipped": list(app_counts),
            "q06_still_pending": True,
            "real_s4_unlocked": False,
        },
    }


if __name__ == "__main__":
    print(json.dumps(main(), ensure_ascii=False, separators=(",", ":")))
