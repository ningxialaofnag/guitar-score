#!/usr/bin/env python3
"""Read-only closing audit for v81-v83 S4 one-shot work (V21-203 v84).

Verifies the fixed source/contract/report hashes, the three bounded offline
pieces, absence of any production caller, the still-closed real S4 gates and
the existing test XML snapshot. It never runs Gradle, executes Kotlin, calls a
model or writes in the workspace. The test counts are from the v83 run that
remains on disk; v84 did not rerun Gradle.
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
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt":
        "9e357325e205d259f7c3db365264eccfb7779abe703a1c5e0850d0e57fae4af8",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapperTest.kt":
        "1f6a790e28163eb3f2b7ce8d2017bc59b06a51ed7170811ff8b9a535a7c96a51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt":
        "91c99ec54b708505bebebf982e11dc4113e0b72b01169133d8f5e78f2e3bd149",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt":
        "21653e80e2b06445b2326959428eb392f6c174fd7892250117c7145d012b52d9",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt":
        "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjection.kt":
        "9c22ec6307108f12b2263f50c48539077611e45fdcb4287139ed3587bb463634",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S3HostPageExecution.kt":
        "7380da6ebd482b3b8b10af6685382855d3c5e2020c349f0f9505540443749118",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt":
        "373f498b667b13f0bf7dc0f3228df245ba330e3c39ab08fb6386698d004f4c3e",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md":
        "fc56bad45b94e0db42e55dc6d6649c5d93da7a2448e2f8856c1039ed7ed49c64",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md":
        "9d4d91569aba432bb85d6c495f757b37a6df637efe49a08be87442234e4fe65a",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md":
        "7260b3e4c51962a32905402b387df44a34cf2cd383cf26ce59b1e6496b7c7552",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-PATCH-MAPPER-v83.md":
        "a6605236b8c3a67e4b604633ae66e8da815e8a52316b230f2a4549aca9471765",
    "docs/recognition-v2.1/V21-203-S5-S1-REAL-PAGE-OUTPUT-v74.md":
        "8acec05a8818b7c02f7f7795df534f82e0f7db437fffb0a566cc9d245c0d48ff",
    "docs/recognition-v2.1/V21-203-S5-S2-EVIDENCE-PROJECTION-v77.md":
        "403603af2be212d3ff4a7f55b3a3491625ebee6d902fb9617bf286e9c04bf43b",
    "docs/recognition-v2.1/V21-203-S5-S3-HOST-RUNNER-v79.md":
        "d6a24f2538f82d16aeae433321e2a848a7955771061fb8f0b7746a06dfbcab06",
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

    def text(path: str) -> str:
        return (ROOT / path).read_text(encoding="utf-8")

    def path_ending(suffix: str) -> str:
        return next(path for path in INPUTS if path.endswith(suffix))

    parser_path = path_ending("/S4OneShotProposalParser.kt")
    parser_test_path = path_ending("/S4OneShotProposalParserTest.kt")
    mapper_path = path_ending("/S4ProposalPatchMapper.kt")
    mapper_test_path = path_ending("/S4ProposalPatchMapperTest.kt")
    types_path = path_ending("/S4VerificationTypes.kt")
    engine_path = path_ending("/S4VerificationEngine.kt")
    redpoints_path = path_ending("/RedPoints.kt")
    validator_path = path_ending("/RecognitionRuleValidator.kt")
    cache_path = path_ending("/RecognitionCache.kt")
    v81_path = path_ending("/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md")
    v82_path = path_ending("/V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md")
    v83_path = path_ending("/V21-203-S5-WC-S4-PATCH-MAPPER-v83.md")

    parser = text(parser_path)
    parser_code = strip_comments(parser)
    parser_test = text(parser_test_path)
    mapper = text(mapper_path)
    mapper_code = strip_comments(mapper)
    mapper_test = text(mapper_test_path)
    v81 = text(v81_path)
    v82 = text(v82_path)
    v83 = text(v83_path)
    types = strip_comments(text(types_path))
    engine = strip_comments(text(engine_path))
    redpoints = strip_comments(text(redpoints_path))
    validator = strip_comments(text(validator_path))
    cache = strip_comments(text(cache_path))

    production_roots = [
        "core/recognition/src/commonMain",
        "ios/app/src/commonMain",
        "tools/recognition-cli/src/main",
    ]
    production = {
        path.relative_to(ROOT).as_posix(): strip_comments(path.read_text(encoding="utf-8"))
        for base in production_roots for path in sorted((ROOT / base).rglob("*.kt"))
    }
    combined = "\n".join(production.values())

    # v81: proposal only. The candidate request version never became code.
    require("guitar-score.recognition.s4-one-shot-request/1" in v81 and
            "guitar-score.recognition.s4-one-shot-request/1" not in combined,
            "v81 is no longer proposal-only or request version appeared in production")
    require("状态：只读协议提案，未实现、未接线" in v81 and
            "不能替代 Q-06 裁定" in v81 and
            "不能解决 W-G05" in v81 and "W-G07" in v81,
            "v81 proposal status/hard-gate wording changed")

    # v82: strict parser exists; it accepts/rejects only and has no model/engine layer.
    require('const val RESPONSE_VERSION: String = "guitar-score.recognition.s4-one-shot-response/1"' in parser,
            "parser response version differs from v81")
    require("guitar-score.recognition.s4-one-shot-response/1" in v81,
            "v81 response version missing")
    require("sealed interface S4ProposalParseResult" in parser and
            "data class Accepted(val proposal: S4ProposalV1)" in parser and
            "data class Rejected(val rejection: S4ProposalRejected)" in parser,
            "parser Accepted/Rejected boundary changed")
    enum = re.search(r"enum class S4ProposalRejectionCode\s*\{(.*?)\}", parser, flags=re.S)
    require(enum is not None, "parser rejection enum missing")
    rejection_codes = [item.strip() for item in enum.group(1).split(",") if item.strip()]
    require(len(rejection_codes) == 15 and len(set(rejection_codes)) == 15,
            "parser rejection code count changed")
    require("fun parse(\n        text: String,\n        expectedRedPointId: String," in parser,
            "parser entry signature changed")
    require("StrictJson.parse(text, maxChars = maxChars)" in parser and
            "LineResultParser.decodeEvent(value, path)" in parser,
            "parser no longer reuses strict JSON/event decoding")
    require("fun map(patch: S4ProposalPatchV1): S4Patch = when (patch)" in mapper,
            "v83 mapper signature changed")
    require(len(re.findall(r"\bdata class (?:ReplaceEvent|InsertEvent|RemoveEvent|RemoveUnknownSymbol)\s*\([^)]*\)\s*:\s*S4ProposalPatchV1\b",
                           parser, flags=re.S)) == 4,
            "proposal patch DTO no longer has four variants")
    require(len(re.findall(r"@Test\b", parser_test)) == 17 and
            len(re.findall(r"@Test\b", mapper_test)) == 6,
            "offline test counts changed")
    require("S4ReviewResult" not in parser_code and "S4ReviewResult" not in mapper_code and
            "S4ReviewUsage" not in parser_code and "S4ReviewUsage" not in mapper_code,
            "parser/mapper now references result or usage")

    # No production caller of the new parser/mapper or of bounded upstream pieces.
    # Mapper consumes the parser's patch DTO; otherwise all new symbols stay in their own file.
    owned_symbols = {
        "S4OneShotProposalParser": {parser_path},
        "S4ProposalV1": {parser_path},
        "S4ProposalPatchV1": {parser_path, mapper_path},
        "S4ProposalRejectionCode": {parser_path},
        "S4ProposalRejected": {parser_path},
        "S4ProposalParseResult": {parser_path},
        "S4ProposalPatchMapper": {mapper_path},
    }
    external_new_refs: dict[str, list[str]] = {}
    for symbol, own_paths in owned_symbols.items():
        hits = [
            path for path, code in production.items()
            if path not in own_paths and re.search(rf"\b{re.escape(symbol)}\b", code)
        ]
        if hits:
            external_new_refs[symbol] = hits
    require(not external_new_refs,
            f"v82/v83 symbols referenced outside own files: {external_new_refs}")
    require("S4OneShotProposalParser.parse(" not in combined and
            "S4ProposalPatchMapper.map(" not in combined,
            "parser or mapper has a production call site")

    upstream_components = {
        "S1RealPageProducer": path_ending("/S1RealPageProducer.kt"),
        "S2HostPageExecutor": path_ending("/S2HostPageExecution.kt"),
        "RecognitionModelHttpTransport": path_ending("/RecognitionModelHttpTransport.kt"),
        "S2HostEvidenceProjector": path_ending("/S2HostEvidenceProjection.kt"),
        "S2HostEvidenceMerger": path_ending("/S2HostEvidenceProjection.kt"),
        "S3HostPageExecutor": path_ending("/S3HostPageExecution.kt"),
    }
    external_upstream_refs: dict[str, list[str]] = {}
    for symbol, own_path in upstream_components.items():
        hits = [
            path for path, code in production.items()
            if path != own_path and re.search(rf"\b{re.escape(symbol)}\b", code)
        ]
        if hits:
            external_upstream_refs[symbol] = hits
    require(not external_upstream_refs,
            f"bounded upstream component exported outside own file: {external_upstream_refs}")

    # Existing S4 engine remains unwired and still has the old Q-06-sensitive branches.
    request_constructions = combined.count("S4ReviewRequest(") - 1
    result_constructions = combined.count("S4ReviewResult(") - 1
    usage_constructions = combined.count("S4ReviewUsage(") - 1
    engine_constructions = combined.count("S4VerificationEngine(") - 1
    config_constructions = combined.count("S4Config(") - 1
    require(request_constructions == 1, f"S4ReviewRequest constructions {request_constructions} != 1")
    require(result_constructions == 0, f"S4ReviewResult constructions {result_constructions} != 0")
    # The only construction is the engine's reviewer_error placeholder, checked below.
    require(usage_constructions == 1, f"S4ReviewUsage constructions {usage_constructions} != 1")
    require(engine_constructions == 0, f"S4VerificationEngine constructions {engine_constructions} != 0")
    require(config_constructions == 0, f"S4Config constructions {config_constructions} != 0")
    require("class CachingS4RedPointReviewer(" in cache and
            "private val delegate: S4RedPointReviewer" in cache and
            len(re.findall(r":\s*S4RedPointReviewer\s*\{", combined)) == 1,
            "real reviewer implementation appeared outside the caching wrapper")
    require(not re.search(r"\b(?:class|object)\s+\w*S4\w*Prompt\w*", combined) and
            "guitar-score.recognition.s4-one-shot-request/1" not in combined,
            "an S4 prompt or request adapter appeared in production")

    trigger_field = re.search(r"data class RedPointTrigger\s*\((.*?)\n\)", redpoints, flags=re.S)
    require(trigger_field is not None, "RedPointTrigger declaration missing")
    require("details" not in trigger_field.group(1) and
            "observation" not in trigger_field.group(1).lower(),
            "RedPointTrigger gained structured subcase/details")
    require("RedPointTrigger(source, referenceId, severity, message, eventId, measure, ruleCode)" in redpoints,
            "RedPointCollector trigger projection changed")
    require("rule=accidental_observation_consistency; observation=${obs.id}" in validator and
            "expectedAlter" in validator,
            "R-04 accidental observation subcase is no longer in details string")
    require("private fun checkR04SingleReferenceAccidentalObservations" in validator,
            "R-04 single-reference consistency rule missing")

    false_positive = engine.split("VerificationAction.RULE_FALSE_POSITIVE ->", 1)[1].split(
        "VerificationAction.CORRECTED ->", 1
    )[0]
    require("triggerMatchesViolation" in false_positive and
            "resolved = true" in false_positive and
            "validateLine(" not in false_positive,
            "RULE_FALSE_POSITIVE no longer suppresses the whole matched group without revalidation")
    require("patch.eventId in it.eventIds && it.noteSubjectsOnly && replacement.kind != \"note\"" in engine and
            "line = line.copy(measures = newMeasures)" in engine,
            "ReplaceEvent observation guard or retained-observations copy changed")
    corrected = engine.split("VerificationAction.CORRECTED ->", 1)[1].split(
        "VerificationAction.UNCERTAIN ->", 1
    )[0]
    require("validator.validateLine(applied.line, context, currentCarry, isFinalLine)" in corrected and
            "val targetGone = triggersResolved(redPoint, applied.line, revalidation.violations)" in corrected and
            "val passed = newError == null && targetGone" in corrected,
            "CORRECTED revalidation/coarse targetGone path changed")
    resolved_current = engine.split("private fun resolvedByCurrentState", 1)[1].split(
        "private fun triggersResolved", 1
    )[0]
    resolved_after = engine.split("private fun triggersResolved", 1)[1].split(
        "private fun applyPatch", 1
    )[0]
    coarse = "it.code == code && (t.measure == null || it.measure == t.measure)"
    require(coarse in resolved_current and coarse in resolved_after and
            "details" not in resolved_current and "details" not in resolved_after,
            "coarse S3 auto-resolution no longer matches code+measure only")
    require("val fullyResolved: Boolean get() = pendingList.isEmpty()" in types,
            "S4 fullyResolved no longer means pendingList empty")
    require("val calls = ledger.calls" in types,
            "S4 toRecognitionEvidence no longer uses only S4 ledger calls")

    # W-G05: failure gets a placeholder; frozen EvidenceCall cannot express unknown raw/tokens.
    failure_block = engine.split("S4ReviewUsage(\n                    startedAt = clock()", 1)[1].split(
        "return AttemptOutcome(", 1
    )[0]
    require("rawResponseSha256 = S4ReviewUsage.ZERO_SHA" in failure_block and
            "latencyMs = 0" in failure_block and
            "tokenIn = 0" in failure_block and "tokenOut = 0" in failure_block,
            "S4 reviewer failure placeholder changed")
    evidence_schema = json.loads(text(path_ending("/recognition-evidence.schema.json")))
    call_schema = evidence_schema["$defs"]["call"]
    required_call = set(call_schema["required"])
    require({"token_in", "token_out", "raw_response_sha256", "error", "cost_usd"} <= required_call and
            call_schema["properties"]["token_in"]["type"] == "integer" and
            call_schema["properties"]["token_in"]["minimum"] == 0 and
            call_schema["properties"]["token_out"]["type"] == "integer" and
            call_schema["properties"]["token_out"]["minimum"] == 0 and
            call_schema["properties"]["raw_response_sha256"] == {"$ref": "#/$defs/hex64"},
            "frozen EvidenceCall no longer requires non-null raw hash and nonnegative tokens")
    require("S2HostEvidenceProjector" in production[path_ending("/S2HostEvidenceProjection.kt")] and
            "S2HostEvidenceMerger" in production[path_ending("/S2HostEvidenceProjection.kt")] and
            "internal object S2HostEvidenceProjector" in production[path_ending("/S2HostEvidenceProjection.kt")] and
            "internal object S2HostEvidenceMerger" in production[path_ending("/S2HostEvidenceProjection.kt")],
            "internal S2 evidence projection/merger declaration missing")

    # W-G07+W-G09: only local labels/whitelists, no provider capability proof, extra_body rejected.
    require("val highestReasoningEffort: String," in types and
            "val highestReasoningEffort: String =" not in types,
            "highestReasoningEffort gained a default")
    require("require(finalModel.reasoningEffort == config.highestReasoningEffort)" in engine,
            "S4 final tier check is no longer string equality")
    transport = production[path_ending("/RecognitionModelHttpTransport.kt")]
    require("config.extraBody?.fields?.isNotEmpty() == true" in transport and
            'effort !in setOf("low", "high", "max")' in transport and
            'effort !in setOf("off", "low", "high", "max")' in transport and
            "if (!config.sendReasoningEffort)" in transport,
            "transport tier/extra_body strict checks changed")
    runtime = text(path_ending("/LlmRuntime.kt"))
    require('finalEffort = effort("effort_final", ReasoningEffort.MAX)' in runtime,
            "local default effort_final no longer demonstrates default MAX label")

    # Q-06 remains pending; no real-page capture or S4 reviewer may be enabled.
    route_text = text("docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md")
    q06_line = next(line for line in route_text.splitlines() if line.startswith("| Q-06 "))
    require("待裁定" in q06_line and "不接真实模型" in q06_line,
            "Q-06 pending/real-model gate changed")
    require("W-G05" in v83 and "W-G07" in v83 and "Q-06" in v83,
            "v83 report no longer states pending gates")

    # Test snapshot: v83 XML only, not rerun by v84.
    core_counts = junit_counts("core/recognition/build/test-results/jvmTest")
    app_counts = junit_counts("ios/app/build/test-results/jvmTest")
    require(core_counts == (29, 353, 0, 0, 0), f"core JUnit snapshot changed: {core_counts}")
    require(app_counts == (108, 877, 0, 0, 0), f"App JUnit snapshot changed: {app_counts}")
    for name, expected_tests in [
        ("S4OneShotProposalParserTest", 17),
        ("S4ProposalPatchMapperTest", 6),
    ]:
        suite_path = (ROOT / "core/recognition/build/test-results/jvmTest/"
                             f"TEST-com.guitarscore.core.recognition.verify.{name}.xml")
        require(suite_path.is_file(), f"existing JUnit suite missing: {name}")
        suite = ET.parse(suite_path).getroot()
        require(suite.attrib.get("tests") == str(expected_tests) and
                suite.attrib.get("failures") == "0" and suite.attrib.get("errors") == "0" and
                suite.attrib.get("skipped") == "0",
                f"existing JUnit suite no longer green: {name}")

    return {
        "check": "V21-203-S5-WC-S4-CLOSING-GATES-v84",
        "result": "pass",
        "checks_passed": checks,
        "fixed_inputs_sha256": INPUTS,
        "facts": {
            "v81_status": "proposal_only_not_implemented",
            "v82_parser_rejection_codes": len(rejection_codes),
            "v82_parser_tests": 17,
            "v82_parser_accepts_is_not_execution": True,
            "v83_mapper_tests": 6,
            "v83_mapper_only_maps_non_null_patch": True,
            "new_symbols_referenced_outside_own_files": 0,
            "parser_or_mapper_production_call_sites": 0,
            "bounded_upstream_components_referenced_outside_own_files": 0,
            "production_s4_review_request_constructions": request_constructions,
            "production_s4_review_result_constructions": result_constructions,
            "production_s4_review_usage_constructions": usage_constructions,
            "production_s4_verification_engine_constructions": engine_constructions,
            "production_s4_config_constructions": config_constructions,
            "s4_reviewer_implementation_classes": ["CachingS4RedPointReviewer"],
            "s4_prompt_or_request_adapter_in_production": False,
            "q06_status": "pending_user_decision",
            "q06_redpoint_trigger_fields": 7,
            "q06_structured_details_in_trigger": False,
            "q06_r04_subcase_still_only_details_string": True,
            "q06_false_positive_branch_revalidates": False,
            "q06_replace_event_note_to_note_guard_present": False,
            "q06_auto_resolution_matches_code_and_measure_only": True,
            "fully_resolved_still_only_pending_list_empty": True,
            "w_g05_engine_failure_uses_zero_sha_zero_tokens_placeholder": True,
            "w_g05_frozen_evidence_call_requires_nonnull_raw_hash_and_tokens": True,
            "w_g05_s2_projection_is_internal_only": True,
            "w_g07_highest_effort_is_caller_string_with_no_default": True,
            "w_g07_local_default_effort_final_is_max_label_only": True,
            "w_g09_transport_rejects_nonempty_extra_body": True,
            "blocking_gates": ["Q-06", "W-G05", "W-G07", "W-G06"],
            "later_or_conditional_gates": ["W-G08", "W-G09", "W-G10"],
            "core_junit_existing_snapshot": list(core_counts),
            "app_junit_existing_snapshot": list(app_counts),
            "junit_rerun_in_v84": False,
            "real_model_s4_enabled": False,
            "s4_engine_rules_contract_and_product_unchanged": True,
        },
    }


if __name__ == "__main__":
    try:
        result = main()
    except Exception as error:  # noqa: BLE001 - emit a stable failing report
        print(json.dumps({"result": "fail", "error": str(error)}, ensure_ascii=False, sort_keys=True))
        sys.exit(1)
    print(json.dumps(result, ensure_ascii=False, separators=(",", ":"), sort_keys=True))
