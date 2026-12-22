#!/usr/bin/env python3
"""Read-only evidence for V21-203/S5 v88 (Q-06 automatic R-04 correction).

Checks structured R-04 subcases, the v2 one-shot observation patch protocol,
the engine's targeted acceptance/rollback behaviour, and the test evidence.
Does not run Gradle/Kotlin, send a request, or write files.
"""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/R04Subcase.kt":
        "a2a161d37e280232f1eff23f5dd47502848f05761ae4e0ff25e405d85f4642df",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "c69e05a61d3cdfd05ef6721210b58ee63520c5447a66cf643706ec1790c1636a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "1c58d44cd17512e1f9c804b68ccedccb840eec76fc7aa131f2985bc6fec7d3bf",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "2b8a97a175a22b0896a3453da474c3a190ab3408059d3dc9209c5850e7302428",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt":
        "85a9568d227040c6e7fb10a990936dfc4d4c3c4278de108d3c8a078514c2cebc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt":
        "bf9c5bec27bdd25c458051dcd392821b3e0c299feb84f513fd4ceed0063b9e13",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactory.kt":
        "c6edbf9b566ddbc28b6a4148752f1b4f8baacdf22f4adb4516898c049a431e21",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "4b4d0f83884f32b910bc84436ea66f3349bead187487b5c39e311c62ec4d77e2",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/LineResultParser.kt":
        "4281188011e8e48dae5a8358f7e2970f79689466398daad934a535bc0224530d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ReviewModelBinding.kt":
        "d97d70f9f791870069c51bcffc74a1e26a7c1f63e78f11b7407d7ec043528a04",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt":
        "2b9b234d10a0224b7ea465971eca4a8d7b5af205bc2afe6f2476c71a97da7f58",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParserTest.kt":
        "4ff4ed9a830348cda7bd536f445d8ebba51abba72ad8f0e2d2dcc004bd88d664",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapperTest.kt":
        "b8a1d2a65cdfe686cb8571b8cc23fe83bad1f638112cd488fd730a4ca17c07b8",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactoryTest.kt":
        "5343d313b269bc67841603375cd0883a265196eb528974bf1158bf87ab270a84",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidatorTest.kt":
        "e9e9bb849be903433b77e661e6b4b403e3b053e39ad51a19820588aae0c43d04",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/RedPointsAndCropTest.kt":
        "e3862f118749a2544cf3e00372f4dc813bb37f7ea092a146f0a917ef088506d3",
    "contracts/recognition/schema/line-result-1.1.schema.json":
        "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e",
    "contracts/recognition/schema/violation.schema.json":
        "97ef1a3db0ae7abbf463ea4899910fb79de2e0d8d23330078e8ad8c9797bec01",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
}

checks = 0


def require(condition: bool, message: str) -> None:
    global checks
    checks += 1
    if not condition:
        raise AssertionError(message)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def text(name: str) -> str:
    return (ROOT / name).read_text(encoding="utf-8")


def code_only(source: str) -> str:
    source = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return re.sub(r"//[^\n]*", "", source)


def named(suffix: str) -> str:
    hits = [k for k in INPUTS if k.endswith(suffix)]
    require(len(hits) == 1, f"expected one input ending {suffix}")
    return hits[0]


def junit_counts(base: str) -> tuple[int, int, int, int, int]:
    files = sorted((ROOT / base).glob("TEST-*.xml"))
    values = [0, 0, 0, 0]
    for file in files:
        root = ET.parse(file).getroot()
        for i, key in enumerate(("tests", "failures", "errors", "skipped")):
            values[i] += int(root.attrib.get(key, "0"))
    return (len(files), *values)


def junit_one(name: str) -> tuple[int, int, int, int]:
    base = "core/recognition/build/test-results/jvmTest"
    files = sorted((ROOT / base).glob(f"TEST-*{name}.xml"))
    require(len(files) == 1, f"expected one JUnit report for {name}")
    root = ET.parse(files[0]).getroot()
    return tuple(int(root.attrib.get(k, "0")) for k in ("tests", "failures", "errors", "skipped"))


def main() -> dict:
    for path, expected in INPUTS.items():
        require(sha256((ROOT / path).read_bytes()) == expected, f"input changed: {path}")

    subcase = code_only(text(named("/R04Subcase.kt")))
    validator = code_only(text(named("/RecognitionRuleValidator.kt")))
    redpoints = code_only(text(named("/RedPoints.kt")))
    types = code_only(text(named("/S4VerificationTypes.kt")))
    parser = code_only(text(named("/S4OneShotProposalParser.kt")))
    mapper = code_only(text(named("/S4ProposalPatchMapper.kt")))
    factory_raw = text(named("/S4OneShotRequestFactory.kt"))
    factory = code_only(factory_raw)
    engine = code_only(text(named("/S4VerificationEngine.kt")))
    event_parser = code_only(text(named("/identify/LineResultParser.kt")))
    all_production = ""
    for base in ("core/recognition/src/commonMain", "ios/app/src/commonMain", "tools/recognition-cli/src/main"):
        root = ROOT / base
        if root.exists():
            all_production += "\n".join(
                p.read_text(encoding="utf-8") for p in root.rglob("*.kt")
            )

    # 1. Structured R-04 identity only, derived from model fields, not message text.
    require("sealed interface R04Subcase" in subcase, "R04Subcase sealed interface missing")
    require("data class AccidentalScope(" in subcase, "scope subcase missing")
    require("val firstEventId: String" in subcase and "val changedEventId: String" in subcase,
            "scope identity fields missing")
    require("data class AccidentalObservationConflict(" in subcase, "observation subcase missing")
    require("val observationId: String" in subcase and "val targetEventId: String" in subcase,
            "observation identity fields missing")
    require("data class R04ViolationSubcase(" in subcase, "violation-to-subcase binding missing")
    require("message" not in subcase.lower() and "details" not in subcase.lower(),
            "subcase identity must not depend on message/details text")
    require("Regex" not in subcase and "substring" not in subcase and "contains(" not in subcase,
            "subcase identity must not parse strings")
    require("val r04Subcases: List<R04ViolationSubcase> = emptyList()" in validator,
            "RuleLineOutcome must expose subcases")
    require("e.r04Subcases" in validator, "validator must return emitter bindings")
    require("subcase = R04Subcase.AccidentalScope(" in validator, "scope add not bound")
    require("subcase = R04Subcase.AccidentalObservationConflict(" in validator,
            "observation add not bound")
    require("if (subcase != null) r04Subcases += R04ViolationSubcase(id, subcase)" in validator,
            "violation id binding missing")

    # 2. Collector propagates identity and never merges distinct R-04 subcases.
    require("val r04Subcase: R04Subcase? = null" in redpoints, "trigger is missing identity")
    require("val r04Subcases: List<R04ViolationSubcase> = emptyList()" in redpoints,
            "RedPointInput is missing subcases")
    require("r04Subcases.associateBy { it.violationId }" in redpoints,
            "collector must bind subcase by violation id")
    require("if (g.r04Subcase != null && c.r04Subcase != null && g.r04Subcase != c.r04Subcase) return false"
            in redpoints, "distinct R-04 subcases could merge")
    require("RedPointTrigger(source, referenceId, severity, message, eventId, measure, ruleCode, r04Subcase)"
            in redpoints, "trigger must carry r04Subcase")
    require("r04Subcases = initialRules.r04Subcases" in engine,
            "engine must pass initial structured subcases to collector")
    require("var workingR04Subcases: Set<R04Subcase> = initialRules.r04Subcases.map { it.subcase }.toSet()"
            in engine, "engine working subcase set missing")
    require("workingR04Subcases = outcome.newR04Subcases ?: emptySet()" in engine,
            "engine must refresh subcase set after accepted correction")

    # 3. Protocol v2: two narrowly scoped accidental-observation patches.
    require('RESPONSE_VERSION: String = "guitar-score.recognition.s4-one-shot-response/2"' in parser,
            "parser response version not bumped")
    require('PROMPT_VERSION: String = "v21-s4-one-shot-2.0.0"' in factory,
            "request prompt version not bumped")
    require('REQUEST_VERSION: String = "guitar-score.recognition.s4-one-shot-request/2"' in factory,
            "request protocol version not bumped")
    require('recognition-s4-one-shot-prompt/2' in factory, "prompt hash domain not bumped")
    require("data class ReplaceAccidentalObservation(" in parser and
            "data class RemoveAccidentalObservation(" in parser, "proposal observation DTOs missing")
    require('"replace_accidental_observation"' in parser and '"remove_accidental_observation"' in parser,
            "observation wire kinds missing")
    require("OBSERVATION_INVALID" in parser, "observation rejection code missing")
    for key in ('"observation_id"', '"replacement"'):
        require(key in parser, f"observation patch key {key} missing")
    require("REPLACE_ACCIDENTAL_OBSERVATION_KEYS" in parser and
            "setOf(\"kind\", \"measure_number\", \"observation_id\", \"replacement\")" in parser,
            "replace observation keys are not closed")
    require("REMOVE_ACCIDENTAL_OBSERVATION_KEYS" in parser and
            "setOf(\"kind\", \"measure_number\", \"observation_id\")" in parser,
            "remove observation keys are not closed")
    require("if (observation.eventIds.isEmpty())" in parser, "empty observation references not rejected")
    require("LineResultParser.decodeAccidentalObservation(value, path)" in parser,
            "parser must reuse strict LineResult observation decoder")
    require("internal fun decodeAccidentalObservation(" in event_parser, "strict observation helper missing")
    require("if (decoded !is AccidentalObservation)" in event_parser,
            "strict helper must reject other observation kinds")
    require("data class ReplaceAccidentalObservation(" in types and
            "data class RemoveAccidentalObservation(" in types, "S4Patch observation variants missing")
    for variant in ("ReplaceAccidentalObservation", "RemoveAccidentalObservation"):
        require(f"is S4ProposalPatchV1.{variant} -> S4Patch.{variant}(" in mapper,
                f"mapper missing {variant}")
    require("replace_accidental_observation" in factory_raw and
            "remove_accidental_observation" in factory_raw, "prompt missing observation kinds")
    require("不得输出其它 observation 补丁" in factory_raw, "prompt must keep other observation patches closed")
    require("只允许修正 glyph" in factory_raw, "prompt must limit replacement to glyph")
    require("不得选择 RULE_FALSE_POSITIVE" in factory_raw, "prompt must forbid R-04 false positive")
    require("无法确定用 UNCERTAIN" in factory_raw and "证据不足时只让这一个红点保持 pending" in factory_raw,
            "prompt must keep uncertain as a single pending red point")
    require("private fun writeR04Subcase(out: StringBuilder, subcase: R04Subcase)" in factory,
            "request must serialize structured subcase")
    for name in ("accidental_scope", "accidental_observation_conflict", "first_event_id",
                 "changed_event_id", "observation_id", "target_event_id"):
        require(name in factory, f"subcase wire field {name} missing")

    # 4. Engine: old whole-page block gone, R-04 false-positive silenced, targeted edits only.
    for forbidden in ("S4AutomaticReviewGuard", "blocksAutomaticReview", "Q-06 待决"):
        require(forbidden not in engine, f"old guard remains: {forbidden}")
        require(forbidden not in all_production, f"old guard remains in production: {forbidden}")
    require("object S4R04ReviewPolicy" in engine, "new R-04 policy missing")
    require("fun isR04(trigger: RedPointTrigger)" in engine and
            "fun hasR04(redPoint: RedPoint)" in engine, "R-04 classification helpers missing")
    require('"R-04 不能按规则误报整组消音；请修正目标音符或 accidental observation，证据不足用 UNCERTAIN"'
            in engine, "false-positive rejection text missing")
    require("if (S4R04ReviewPolicy.hasR04(redPoint))" in engine,
            "false-positive branch lacks R-04 guard")
    require("val r04Subcases: List<R04Subcase> = if (S4R04ReviewPolicy.hasR04(redPoint))" in engine,
            "applyPatch lacks structured R-04 branch")
    require("if (bound.size != r04Triggers.size)" in engine and
            "S4R04ReviewPolicy.MISSING_SUBCASE_REJECTION" in engine,
            "missing structured identity must fail closed")
    require("if (patch.eventId in targets) null" in engine,
            "ReplaceEvent must be restricted to subcase target")
    require("it.measure == patch.measureNumber && it.observationId == patch.observationId" in engine,
            "observation patch must match subcase measure/id")
    require("is S4Patch.InsertEvent, is S4Patch.RemoveEvent, is S4Patch.RemoveUnknownSymbol ->" in engine,
            "R-04 must reject unrelated insert/remove")
    require("accidental observation 补丁仅允许用于 R-04 单引用一致性红点" in engine,
            "observation patches must not apply to other red points")
    require("if (replacement.id != original.id)" in engine, "observation id must be immutable")
    require("if (replacement.bbox != original.bbox)" in engine, "observation bbox must be immutable")
    require("if (replacement.eventIds != original.eventIds)" in engine,
            "observation replacement must not rebind events")
    require('if ("glyph" !in changed)' in engine, "observation replacement must change glyph")
    require("val newR04Subcases = revalidation.r04Subcases.map { it.subcase }.toSet()" in engine,
            "revalidation must recompute structured subcases")
    require("val targetGone = triggersResolved(redPoint, applied.line, revalidation.violations, newR04Subcases)"
            in engine, "target resolution must use recomputed subcases")
    require(engine.count("if (subcase in currentR04Subcases) return false") == 2,
            "both current-state check and revalidation check must use subcase identity")
    require("newR04Subcases = if (passed) newR04Subcases else null" in engine,
            "accepted correction must carry new subcase set")
    require("return PatchApplication.Rejected(\"替换 accidental observation 必须改变 glyph\")" in engine,
            "observation replacement must require a real glyph change")

    # Parser/mapper still pure offline; no real reviewer or production parser/mapper caller appears.
    for forbidden in ("S4ReviewResult", "S4ReviewUsage", "S4VerificationEngine", "RecognitionModelTransport"):
        require(forbidden not in parser, f"parser must not reference {forbidden}")
        require(forbidden not in mapper, f"mapper must not reference {forbidden}")
    require("S4OneShotProposalParser.parse(" not in all_production.replace(
        "object S4OneShotProposalParser", ""), "parser is called in production")
    require("S4ProposalPatchMapper.map(" not in all_production.replace(
        "object S4ProposalPatchMapper", ""), "mapper is called in production")
    require("S4ReviewResult(" not in engine, "engine must not construct fake review results")

    # 5. Source-level new test names and JUnit evidence.
    engine_tests = text(named("/S4VerificationEngineTest.kt"))
    engine_test_names = [
        "r04ObservationConflictAutoCorrectsTheNoteAndRevalidates",
        "r04ObservationConflictAutoCorrectsWrongPrintedGlyph",
        "r04SpuriousPrintedAccidentalCanBeRemovedAutomatically",
        "r04CannotBeSilencedByRuleFalsePositiveAndRemainsOnePending",
        "r04RejectsAnUnrelatedNotePatchWithoutApplyingIt",
        "r04WrongNoteCorrectionFailsRevalidationAndRollsBack",
        "r04ScopeConflictIsAutoCorrectedByChangingItsTargetNote",
        "r04SubcasesAreIndependentAndDoNotBlockOtherRedPoints",
        "r04TwoObservationSubcasesAreReviewedAndCorrectedSeparately",
    ]
    for name in engine_test_names:
        require(f"fun {name}()" in engine_tests, f"missing engine test {name}")
    require("r04BlocksWholePageBeforeReviewerAndPreservesWorklineViolationsAsPending" not in engine_tests,
            "old whole-page guard test must be removed")
    require("r04_exposesStructuredSubcaseIdentityIndependentOfMessageText" in
            text(named("/RecognitionRuleValidatorTest.kt")), "subcase validator test missing")
    require("r04StructuredSubcasesRouteToTargetEventAndNeverShareOneRedPoint" in
            text(named("/RedPointsAndCropTest.kt")), "redpoint route test missing")
    require("acceptedAccidentalObservationReplaceAndRemoveUseClosedStrictShapes" in
            text(named("/S4OneShotProposalParserTest.kt")), "parser accepted obs test missing")
    require("rejectsMalformedOrNonAccidentalObservationPatches" in
            text(named("/S4OneShotProposalParserTest.kt")), "parser rejected obs test missing")
    require("accidentalObservationReplaceAndRemoveMapStrictlyWithoutChangingIdentity" in
            text(named("/S4ProposalPatchMapperTest.kt")), "mapper observation test missing")
    require("r04StructuredSubcaseIsSerializedInsideTheSpecificTriggerOnly" in
            text(named("/S4OneShotRequestFactoryTest.kt")), "request subcase serialization test missing")

    core = junit_counts("core/recognition/build/test-results/jvmTest")
    app = junit_counts("ios/app/build/test-results/jvmTest")
    require(core == (30, 376, 0, 0, 0), f"core JUnit counts unexpected: {core}")
    require(app == (108, 877, 0, 0, 0), f"app JUnit counts unexpected: {app}")
    for name, expected in {
        "S4VerificationEngineTest": (27, 0, 0, 0),
        "S4OneShotProposalParserTest": (19, 0, 0, 0),
        "S4ProposalPatchMapperTest": (8, 0, 0, 0),
        "S4OneShotRequestFactoryTest": (7, 0, 0, 0),
        "RecognitionRuleValidatorTest": (46, 0, 0, 0),
        "RedPointsAndCropTest": (9, 0, 0, 0),
        "RecognitionEvidenceCacheTest": (10, 0, 0, 0),
    }.items():
        require(junit_one(name) == expected, f"unexpected counts for {name}")

    return {
        "audit": "v88-r04-automatic-correction",
        "date": "2026-12-22",
        "status": "read_only_audit_of_offline_implementation",
        "checks": checks,
        "inputs": INPUTS,
        "core_junit": {"suites": core[0], "tests": core[1], "failures": core[2],
                       "errors": core[3], "skipped": core[4]},
        "app_junit": {"suites": app[0], "tests": app[1], "failures": app[2],
                      "errors": app[3], "skipped": app[4]},
        "q06_direction": "automatic correction first; only rare uncertain single points manual",
        "old_whole_page_guard": False,
        "r04_false_positive_allowed": False,
        "r04_patch_variants": ["ReplaceEvent", "ReplaceAccidentalObservation", "RemoveAccidentalObservation"],
        "r04_subcase_kinds": ["AccidentalScope", "AccidentalObservationConflict"],
        "protocol": {"request": "guitar-score.recognition.s4-one-shot-request/2",
                     "response": "guitar-score.recognition.s4-one-shot-response/2",
                     "prompt": "v21-s4-one-shot-2.0.0"},
        "production_parser_calls": 0,
        "production_mapper_calls": 0,
        "real_model_calls": 0,
        "real_reviewer_implementations_added": 0,
    }


if __name__ == "__main__":
    print(json.dumps(main(), ensure_ascii=False, separators=(",", ":"), sort_keys=True))
