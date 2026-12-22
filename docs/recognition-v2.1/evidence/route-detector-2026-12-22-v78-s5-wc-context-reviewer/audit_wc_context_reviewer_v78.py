#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v78 / W-C first segment.

Checks the current S3 ValidationContext sources/consumers, the S4 real
collector/crop/engine/reviewer inputs, and the Q-06 code paths that must remain
disabled before a user decision. It reads repository files only: no Gradle,
network, model call, application code execution, or workspace write.

Run from any directory. Exit 0 iff every anchored fact holds.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt":
        "c7fdc2af02053688f39860d764de139c6e91192c0319e77f7ff972f6f9f17dca",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt":
        "91c99ec54b708505bebebf982e11dc4113e0b72b01169133d8f5e78f2e3bd149",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
    "contracts/recognition/README.md":
        "9c6c1a60656224a96763c698dee9ad0c77e62627b07f99b979884113c6e3f81a",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt":
        "21653e80e2b06445b2326959428eb392f6c174fd7892250117c7145d012b52d9",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt":
        "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjection.kt":
        "9c22ec6307108f12b2263f50c48539077611e45fdcb4287139ed3587bb463634",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/build.gradle.kts":
        "bc30aa3530ea3c5f52763cfa5c29f1825d0d101b9a0d4e06ba4038bd306e002e",
    "docs/recognition-v2.1/V21-203-Q06-S4-GUARD-MATRIX.md":
        "bfca69cc7b356f78ab71e033a4654be8de3714d4dc4967f2e2d7ff2ebdb3d990",
    "docs/recognition-v2.1/S3-RULES.md":
        "68e459f3823c71883abe080de1bda6c12869ab6f0f31ce6ebc5271b9fe115dea",
    "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md":
        "50f48ad5f28555c9d28542f7ae72741b959923dbb69481d0190e793aee46f72a",
}

SERVICES = next(k for k in INPUTS if k.endswith("/RecognitionServices.kt"))
VALIDATOR = next(k for k in INPUTS if k.endswith("/RecognitionRuleValidator.kt"))
REDPOINTS = next(k for k in INPUTS if k.endswith("/RedPoints.kt"))
CROP = next(k for k in INPUTS if k.endswith("/EvidenceCrop.kt"))
S4_TYPES = next(k for k in INPUTS if k.endswith("/S4VerificationTypes.kt"))
S4_ENGINE = next(k for k in INPUTS if k.endswith("/S4VerificationEngine.kt"))
S4_CACHE = next(k for k in INPUTS if k.endswith("/RecognitionCache.kt"))
CONTRACTS = next(k for k in INPUTS if k.endswith("/RecognitionContracts.kt"))
S1_OUTPUT = next(k for k in INPUTS if k.endswith("/S1RealPageProducer.kt"))
S2_HOST = next(k for k in INPUTS if k.endswith("/S2HostPageExecution.kt"))
ROUTE_BRIEF = next(k for k in INPUTS if k.endswith("/V21-ROUTE-DECISION-BRIEF.md"))
PRODUCTION_DIRS = (
    "core/recognition/src/commonMain",
    "ios/app/src/commonMain",
    "tools/recognition-cli/src/main",
)


class AuditError(Exception):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise AuditError(message)


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def line_of(rel: str, needle: str, occurrence: int = 1) -> int:
    text = read(rel)
    start = 0
    for _ in range(occurrence):
        at = text.find(needle, start)
        require(at >= 0, f"missing anchor {needle!r} in {rel} occurrence {occurrence}")
        start = at + 1
    return text.count("\n", 0, at) + 1


def balanced_after(text: str, start: int, open_ch: str, close_ch: str) -> str:
    i = text.index(open_ch, start)
    depth = 0
    in_string = False
    escape = False
    for j in range(i, len(text)):
        ch = text[j]
        if in_string:
            if escape:
                escape = False
            elif ch == "\\":
                escape = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
        elif ch == open_ch:
            depth += 1
        elif ch == close_ch:
            depth -= 1
            if depth == 0:
                return text[i + 1:j]
    raise AuditError(f"unclosed {open_ch} at offset {i}")


def data_fields(rel: str, name: str) -> tuple[list[str], str]:
    marker = f"data class {name}("
    text = read(rel)
    at = text.find(marker)
    require(at >= 0, f"missing data class {name} in {rel}")
    block = balanced_after(text, at + len(marker) - 1, "(", ")")
    fields = re.findall(r"\bval\s+([A-Za-z_]\w*)\s*:", block)
    require(len(fields) == len(set(fields)), f"duplicate field parsed for {name}")
    return fields, block


def production_files() -> list[Path]:
    files: list[Path] = []
    for rel in PRODUCTION_DIRS:
        base = ROOT / rel
        require(base.is_dir(), f"missing production source directory: {rel}")
        files.extend(sorted(p for p in base.rglob("*.kt") if "/build/" not in p.as_posix()))
    return files


def hits(pattern: str) -> list[dict]:
    rx = re.compile(pattern)
    out: list[dict] = []
    for path in production_files():
        text = path.read_text(encoding="utf-8")
        for match in rx.finditer(text):
            out.append({
                "file": path.relative_to(ROOT).as_posix(),
                "line": text.count("\n", 0, match.start()) + 1,
                "match": match.group(0),
            })
    return out


def check_inputs() -> dict:
    actual: dict[str, dict] = {}
    for rel, expected in INPUTS.items():
        path = ROOT / rel
        require(path.is_file(), f"missing anchored input: {rel}")
        digest = sha256(path)
        require(digest == expected, f"anchored input changed: {rel}: {digest}")
        raw = path.read_bytes()
        actual[rel] = {
            "sha256": digest,
            "bytes": len(raw),
            "lines": raw.count(b"\n") + (0 if raw.endswith(b"\n") else 1),
        }
    return actual


def check_s3() -> dict:
    context_fields, context_block = data_fields(SERVICES, "ValidationContext")
    require(context_fields == [
        "pageIndex", "expectedStartMeasure", "initialAttributes", "previousLineEndAttributes",
    ], f"ValidationContext fields changed: {context_fields}")
    require("previousLineEndAttributes: LineAttributes? = null" in context_block,
            "previousLineEndAttributes no longer defaults to null")

    carry_fields, _ = data_fields(VALIDATOR, "RuleCarry")
    require(carry_fields == ["openTies", "openSlurs"], f"RuleCarry changed: {carry_fields}")
    manifest_fields, _ = data_fields(CONTRACTS, "PageManifest")
    system_fields, _ = data_fields(CONTRACTS, "ManifestSystem")
    line_fields, _ = data_fields(CONTRACTS, "LineResult")
    s1_fields, _ = data_fields(S1_OUTPUT, "S1RealPageOutput")
    preprocess_fields, _ = data_fields(SERVICES, "PreprocessOutcome")
    s2_completed_fields, _ = data_fields(S2_HOST, "Completed")
    s2_recognized_fields, _ = data_fields(S2_HOST, "S2HostRecognizedSystem")

    for label, fields in [
        ("PageManifest", manifest_fields),
        ("ManifestSystem", system_fields),
        ("LineResult", line_fields),
        ("S1RealPageOutput", s1_fields),
        ("PreprocessOutcome", preprocess_fields),
        ("S2HostPageRun.Completed", s2_completed_fields),
        ("S2HostRecognizedSystem", s2_recognized_fields),
    ]:
        require(not {"expectedStartMeasure", "initialAttributes", "previousLineEndAttributes"}.intersection(fields),
                f"{label} now carries independent ValidationContext fields")
        require("carry" not in fields and "isFinalLine" not in fields, f"{label} now carries S3 state")

    validator = read(VALIDATOR)
    engine = read(S4_ENGINE)
    normalized_validator = re.sub(r"\s+", " ", validator)
    normalized_engine = re.sub(r"\s+", " ", engine)
    require(
        "override fun validateSystem(result: LineResult, context: ValidationContext): List<Violation> = "
        "validateLine(result, context, RuleCarry(), isFinalLine = true).violations" in normalized_validator,
        "validateSystem no longer equals empty carry + final line",
    )
    require("val expected = context.expectedStartMeasure + index" in validator,
            "R-02 no longer uses explicit expectedStartMeasure")
    require("(measure.number == 0 || context.expectedStartMeasure <= 1)" in validator,
            "R-01 pickup branch no longer uses explicit expectedStartMeasure")
    require("val expected = context.initialAttributes" in validator,
            "R-13 no longer compares against explicit initialAttributes")
    require("val changedAtCaller = prev != null && context.initialAttributes != prev" in validator,
            "previousLineEndAttributes is no longer only a diagnostic flag")
    require("pageNumber != context.pageIndex" in validator,
            "R-09 no longer checks result page prefix against context.pageIndex")
    require("bboxInPage = null" in validator,
            "S3 Violation bboxInPage is no longer null before S4 mapping")
    require("isFinalLine: Boolean = true," in engine,
            "S4 verify isFinalLine no longer defaults to true")
    require("validator.validateLine(workingLine, context, workingCarry, isFinalLine)" in engine,
            "S4 initial S3 call no longer forwards carry/isFinalLine")
    require("validator.validateLine(applied.line, context, currentCarry, isFinalLine)" in engine,
            "S4 revalidation no longer forwards carry/isFinalLine")
    require("newCarry = if (passed) revalidation.carry else null" in engine,
            "S4 no longer stores the revalidated carry")
    require("carry: RuleCarry = RuleCarry()," in engine,
            "S4 verify no longer defaults to empty carry")

    return {
        "validation_context_fields": context_fields,
        "validation_context_previous_default_null": True,
        "rule_carry_fields": carry_fields,
        "existing_output_constructor_fields": {
            "PageManifest": manifest_fields,
            "ManifestSystem": system_fields,
            "LineResult": line_fields,
            "S1RealPageOutput": s1_fields,
            "PreprocessOutcome": preprocess_fields,
            "S2HostPageRun.Completed": s2_completed_fields,
            "S2HostRecognizedSystem": s2_recognized_fields,
        },
        "context_fields_absent_from_existing_outputs": True,
        "no_carry_or_is_final_line_in_existing_outputs": True,
        "consumers": {
            "pageIndex": [
                "R-09: result.systemId page prefix versus context.pageIndex",
                "Violation.pageIndex (Emitter)",
            ],
            "expectedStartMeasure": [
                "R-01: pickup allowance when first physical measure is 0 or expectedStartMeasure <= 1",
                "R-02: printed measure number must equal expectedStartMeasure + physical index",
            ],
            "initialAttributes": [
                "R-13: compares line.clef/key/time against this expected value",
            ],
            "previousLineEndAttributes": [
                "R-13 details only: previousLineEnd and callerMarkedLineStartChange diagnostics",
            ],
        },
        "validateSystem_means_empty_carry_plus_final_line": True,
        "cross_line_requires_validateLine_with_previous_outcome_carry": True,
        "isFinalLine_controls_whether_open_tie_slur_is_error_and_cleared": True,
        "s4_engine_passes_carry_and_isFinalLine": True,
        "s1_output_lacks_original_gray_page": (
            "S1RealPageOutput has outcome(manifest,crops,cropPngs)/manifestJson/manifestSha256/"
            "sourceByteBasis/s1ElapsedMs; no original GrayPage field"
        ),
        "anchors": {
            "ValidationContext": line_of(SERVICES, "data class ValidationContext("),
            "validateSystem": line_of(VALIDATOR, "override fun validateSystem("),
            "R01_pickup": line_of(VALIDATOR, "(measure.number == 0 || context.expectedStartMeasure <= 1)"),
            "R02_expected": line_of(VALIDATOR, "val expected = context.expectedStartMeasure + index"),
            "R13_expected": line_of(VALIDATOR, "val expected = context.initialAttributes"),
            "R13_previous_diagnostic": line_of(
                VALIDATOR, "val changedAtCaller = prev != null && context.initialAttributes != prev",
            ),
            "S3_bbox_null": line_of(VALIDATOR, "bboxInPage = null"),
            "S4_verify": line_of(S4_ENGINE, "suspend fun verify("),
            "S4_isFinalLine_default": line_of(S4_ENGINE, "isFinalLine: Boolean = true,"),
            "S4_initial_validation": line_of(
                S4_ENGINE, "validator.validateLine(workingLine, context, workingCarry, isFinalLine)",
            ),
            "S4_revalidation": line_of(
                S4_ENGINE, "validator.validateLine(applied.line, context, currentCarry, isFinalLine)",
            ),
            "S1RealPageOutput": line_of(S1_OUTPUT, "internal data class S1RealPageOutput("),
            "S2HostCompleted": line_of(S2_HOST, "data class Completed("),
        },
        "missing_or_not_provable_from_existing_outputs": [
            "expectedStartMeasure has no field in PageManifest, ManifestSystem, LineResult, S1RealPageOutput or S2HostPageRun; tests supply literals",
            "initialAttributes is an independent expected value; copying the current LineResult.clef/key/time would make R-13 tautological",
            "previousLineEndAttributes needs prior validated line effective end and explicit knowledge of a printed line-start change; not carried by S2HostPageRun",
            "RuleCarry needs the previous S3 RuleLineOutcome; S2HostRecognizedSystem.inherited is only S2's previous clef/key/time, not S3 tie/slur carry",
            "isFinalLine needs a caller-declared validation-sequence terminal; last system of a page is not necessarily the score's final line when carry continues across pages",
            "S4 later needs the original full-page GrayPage for EvidenceCropPlanner; neither S1RealPageOutput nor S2HostPageRun carries it",
        ],
    }


def check_s4_and_q06() -> dict:
    trigger_fields, _ = data_fields(REDPOINTS, "RedPointTrigger")
    red_input_fields, _ = data_fields(REDPOINTS, "RedPointInput")
    external_fields, _ = data_fields(REDPOINTS, "ExternalRedPointSignal")
    config_fields, config_block = data_fields(S4_TYPES, "S4Config")
    request_fields, _ = data_fields(S4_TYPES, "S4ReviewRequest")
    result_fields, _ = data_fields(S4_TYPES, "S4ReviewResult")
    usage_fields, _ = data_fields(S4_TYPES, "S4ReviewUsage")
    engine = read(S4_ENGINE)
    normalized_engine = re.sub(r"\s+", " ", engine)

    require(trigger_fields == [
        "source", "referenceId", "severity", "message", "eventId", "measure", "ruleCode",
    ], f"RedPointTrigger fields changed: {trigger_fields}")
    require("details" not in trigger_fields, "RedPointTrigger now carries structured details")
    require(red_input_fields == [
        "manifest", "lines", "violations", "missingRecall", "blindDifferences", "finalReviews",
    ], f"RedPointInput fields changed: {red_input_fields}")
    require(external_fields == [
        "pageIndex", "systemId", "measure", "eventId", "bboxInPage", "referenceId", "severity", "message",
    ], f"ExternalRedPointSignal fields changed: {external_fields}")
    require("highestReasoningEffort" in config_fields and
            "highestReasoningEffort: String," in config_block,
            "S4Config.highestReasoningEffort no longer required without a default")
    require("require(finalModel.reasoningEffort == config.highestReasoningEffort)" in engine,
            "final review no longer requires exact highest reasoning effort match")
    require("highestReasoningEffort.isNotBlank()" in engine or
            "highestReasoningEffort.isNotBlank()" in read(S4_TYPES),
            "highestReasoningEffort blank guard missing")
    require(request_fields == [
        "redPoint", "line", "crop", "round", "stage", "preprocessVersion", "model", "remainingBudgetCalls",
    ], f"S4ReviewRequest fields changed: {request_fields}")
    require(result_fields == [
        "action", "patch", "reason", "evidenceCropSha256", "usage",
    ], f"S4ReviewResult fields changed: {result_fields}")
    require(usage_fields == [
        "startedAt", "latencyMs", "tokenIn", "tokenOut", "costUsd", "rawResponseSha256",
        "stopReason", "error", "cacheHit",
    ], f"S4ReviewUsage fields changed: {usage_fields}")
    require("page.width == manifest.source.widthPx && page.height == manifest.source.heightPx" in
            re.sub(r"\s+", " ", read(CROP)),
            "EvidenceCropPlanner no longer binds the full original page dimensions")
    require("val cropped = page.crop(px0, py0, px1, py1)" in read(CROP),
            "EvidenceCropPlanner no longer crops the original GrayPage")
    require("GrayPng.encode(cropped)" in read(CROP),
            "EvidenceCropPlanner no longer produces deterministic PNG")
    require("lines = listOf(workingLine)" in engine,
            "S4 no longer builds collector input from the single current working line")
    require("collector = RedPointCollector(redPointConfig)" in engine,
            "S4 collector construction changed")
    require("cropPlanner = EvidenceCropPlanner(" in engine,
            "S4 crop planner construction changed")
    require("cropPlanner.crop(page, manifest, workingLine, redPoint)" in engine,
            "S4 crop call changed")
    require("S4Patch" in read(S4_TYPES), "S4Patch missing")
    types_block = read(S4_TYPES)
    patch_start = types_block.index("sealed interface S4Patch")
    patch_end = types_block.index("/** 单次模型调用实际发生的账目", patch_start)
    patch_block = types_block[patch_start:patch_end]
    patch_types = re.findall(r"data class ([A-Za-z_]\w*)\s*\(", patch_block)
    require(patch_types == ["ReplaceEvent", "InsertEvent", "RemoveEvent", "RemoveUnknownSymbol"],
            f"S4Patch whitelist changed: {patch_types}")
    require("Observation" not in "".join(patch_types), "observation patch type appeared")
    require("ReplaceObservation" not in types_block and "RemoveObservation" not in types_block,
            "observation patch symbol appeared")

    normalized = normalized_engine
    require(
        "val observationBlocker = line.observations.firstOrNull { patch.eventId in it.eventIds && "
        "it.noteSubjectsOnly && replacement.kind != \"note\" }" in normalized,
        "ReplaceEvent no longer only blocks observed note -> non-note",
    )
    require(
        "val observationRefs = line.observations.filter { patch.eventId in it.eventIds }" in engine,
        "RemoveEvent no longer checks observation references",
    )
    require("if (observationRefs.isNotEmpty())" in engine,
            "RemoveEvent no longer rejects referenced event")
    require("message = \"${v.code} ${v.message}\"" in engine or
            "message = \"${v.code} ${v.message}\"" in read(REDPOINTS),
            "S3 trigger message mapping missing")
    reds = read(REDPOINTS)
    require('message = "${v.code} ${v.message}"' in reds, "S3 trigger no longer flattens message")
    require("redPoint.triggers.any { it.source != RedPointSource.S3_VIOLATION }" in normalized,
            "RULE_FALSE_POSITIVE no longer limits group to pure S3")
    require("redPoint.triggers.any { it.referenceId.isNullOrBlank() }" in normalized,
            "RULE_FALSE_POSITIVE no longer requires violation ids")
    branch_start = engine.index("VerificationAction.RULE_FALSE_POSITIVE ->")
    branch_end = engine.index("VerificationAction.CORRECTED ->", branch_start)
    fp_branch = engine[branch_start:branch_end]
    require("validator.validateLine" not in fp_branch, "RULE_FALSE_POSITIVE branch now revalidates")
    require("observations =" not in fp_branch and "workingLine =" not in fp_branch,
            "RULE_FALSE_POSITIVE branch now mutates working data")
    require("resolved = true" in fp_branch and "suppressedViolationIds = ids" in fp_branch,
            "RULE_FALSE_POSITIVE no longer marks resolved/suppressed")
    require(engine.count("it.code == code && (t.measure == null || it.measure == t.measure)") == 2,
            "coarse S3 code+measure closure checks changed")
    require("val activeViolations = workingViolations.filter { v ->" in engine,
            "active violation suppressor filter missing")
    require("fp !in falsePositiveFingerprints" in engine,
            "active violation filter no longer uses suppressed fingerprints")
    require("t.ruleCode == v.code && t.measure == v.measure &&" in normalized and
            't.message == "${v.code} ${v.message}"' in normalized,
            "triggerMatchesViolation no longer uses ruleCode/measure/message")
    require("private fun fingerprint(v: Violation)" in engine,
            "violation fingerprint missing")
    require(
        "data class ViolationFingerprint( val code: String, val measure: Int?, val severity: String, "
        "val message: String, )" in normalized,
        "violation fingerprint fields changed",
    )
    require("rawResponseSha256 = S4ReviewUsage.ZERO_SHA" in engine and
            "tokenIn = 0, tokenOut = 0" in engine and
            'error = "reviewer_error:' in engine,
            "S4 reviewer exception placeholder no longer uses zero hash/token")
    require("val calls = ledger.calls" in engine or "val calls = ledger.calls" in read(S4_TYPES),
            "S4 evidence call source changed")

    production_reviewer_implementations = hits(r"class\s+CachingS4RedPointReviewer\b[^{]*:\s*S4RedPointReviewer")
    production_result_constructors = hits(r"(?<!class )\bS4ReviewResult\s*\(")
    production_external_signal_constructors = hits(r"(?<!class )\bExternalRedPointSignal\s*\(")
    app_common_main_files = sorted((ROOT / "ios/app/src/commonMain").rglob("*.kt"))
    symbols = [
        "ValidationContext", "RecognitionRuleValidator", "S4VerificationEngine", "S4RedPointReviewer",
        "S4ReviewRequest", "S4ReviewResult", "S4Config", "ExternalRedPointSignal",
    ]
    app_references = {}
    for symbol in symbols:
        occurrences = []
        for path in app_common_main_files:
            text = path.read_text(encoding="utf-8")
            for match in re.finditer(rf"\b{symbol}\b", text):
                occurrences.append({
                    "file": path.relative_to(ROOT).as_posix(),
                    "line": text.count("\n", 0, match.start()) + 1,
                })
        app_references[symbol] = occurrences
    require(all(len(v) == 0 for v in app_references.values()),
            f"unexpected application commonMain reference: {app_references}")
    require(len(production_reviewer_implementations) == 1,
            f"expected exactly one production reviewer class, got {production_reviewer_implementations}")
    require(production_result_constructors == [],
            f"production S4ReviewResult constructor found: {production_result_constructors}")
    require(production_external_signal_constructors == [],
            f"production ExternalRedPointSignal constructor found: {production_external_signal_constructors}")
    require("private val delegate: S4RedPointReviewer" in read(S4_CACHE),
            "caching reviewer no longer delegates")
    require("val result = delegate.review(request)" in read(S4_CACHE),
            "caching reviewer no longer calls injected delegate")
    require("Q-06 **S4 策略（待裁定）**" in read(ROUTE_BRIEF),
            "Q-06 no longer recorded as pending")

    return {
        "s4_config_fields": config_fields,
        "final_requires_exact_highest_reasoning_effort": True,
        "review_request_fields": request_fields,
        "review_result_fields": result_fields,
        "review_usage_fields": usage_fields,
        "patch_whitelist": patch_types,
        "observation_patch_types_present": False,
        "redpoint_trigger_fields": trigger_fields,
        "redpoint_trigger_details_field_present": False,
        "redpoint_input_fields": red_input_fields,
        "external_signal_fields": external_fields,
        "engine_collects_only_current_single_working_line": True,
        "collector_contract_and_engine_inputs": {
            "manifest": "S1 PageManifest",
            "line": "current LineResult; collector lines=listOf(workingLine)",
            "violations": "current S3 revalidation list",
            "external_signals": "missingRecall/blindDifferences/finalReviews; defaults empty, no production producer",
        },
        "crop_contract": {
            "page": "original full-page GrayPage, width/height must equal manifest.source",
            "geometry": "manifest system transform maps normalized line boxes; red-point bbox union; padding lineSpacing",
            "output": "inclusive neighbor measures, pixelBox, GrayPage pixels, deterministic GrayPng bytes and sha256",
            "full_page_in_s1_or_s2_output": False,
        },
        "reviewer_boundary": {
            "interface": "S4RedPointReviewer.review(S4ReviewRequest): S4ReviewResult",
            "production_concrete_classes": production_reviewer_implementations,
            "only_concrete_class": "CachingS4RedPointReviewer is a cache decorator requiring an injected delegate",
            "production_constructors_of_S4ReviewResult": production_result_constructors,
            "production_external_signal_constructors": production_external_signal_constructors,
            "application_common_main_references": app_references,
            "missing": [
                "no real model-backed S4RedPointReviewer delegate or S4 prompt/tool/result parser",
                "no production S4Config/S4VerificationEngine construction",
                "no production producers for missingRecall, blindDifferences or finalReviews",
            ],
        },
        "q06": {
            "decision_state": "pending_not_adjudicated",
            "decision_brief_anchor": line_of(ROUTE_BRIEF, "Q-06 **S4 策略（待裁定）**"),
            "subcase_identity": "not structured: Violation.evidence.details is dropped; trigger identity uses flattened code+message",
            "false_positive_path": {
                "accepts_pure_s3_group": True,
                "no_observation_subcase_guard": True,
                "no_revalidation_or_data_mutation": True,
                "suppresses_matched_ids_and_code_measure_severity_message_fingerprints": True,
                "group_suppressor_can_hide_old_scope_and_new_consistency_r04_together": True,
            },
            "corrected_replace_event_path": {
                "note_to_note_allowed_by_observation_guard": True,
                "revalidation_uses_s3_only": True,
                "generic_code_plus_measure_target_gone_and_new_error_checks": True,
                "can_change_only_event_alter_to_satisfy_an_observation": True,
            },
            "other_guards": {
                "remove_note_referenced_by_observation_rejected": True,
                "remove_unreferenced_event_allowed": True,
                "replace_observed_note_with_non_note_rejected": True,
            },
            "disabled_before_decision": [
                "real model S4 must not accept RULE_FALSE_POSITIVE for any red-point group containing the accidental-observation consistency subcase",
                "event-only ReplaceEvent auto-closure (especially changing alter/step/octave) must not be treated as a correction for that subcase",
                "resolvedByCurrentState / triggersResolved generic R-04+measure disappearance must not mark that subcase resolved",
                "no automatic observation rewrite/delete: no such patch exists and no O-05/O-06 policy extension is authorized",
                "empty pendingList / fullyResolved must not be used to report this subcase accepted while its policy is undecided",
            ],
            "missing_before_selective_guard": "structured subcase identity and an agreed Q-06 option (A/B/C/D); current trigger lacks details",
        },
        "failure_evidence_boundary": {
            "current_behavior": "reviewer exception catch creates EvidenceCall with ZERO_SHA raw_response_sha256, tokenIn=0 tokenOut=0 and reviewer_error text",
            "constraint": "v77 page-evidence policy rejects fabricated zero/unknown usage; real W-C wiring must not treat this placeholder as observed usage or whole-page cost evidence (W-G05/W-G07)",
        },
        "anchors": {
            "RedPointTrigger": line_of(REDPOINTS, "data class RedPointTrigger("),
            "RedPointInput": line_of(REDPOINTS, "data class RedPointInput("),
            "ExternalRedPointSignal": line_of(REDPOINTS, "data class ExternalRedPointSignal("),
            "RedPointCollector": line_of(REDPOINTS, "class RedPointCollector("),
            "EvidenceCropPlanner": line_of(CROP, "class EvidenceCropPlanner("),
            "S4Config": line_of(S4_TYPES, "data class S4Config("),
            "S4ReviewRequest": line_of(S4_TYPES, "data class S4ReviewRequest("),
            "S4RedPointReviewer": line_of(S4_TYPES, "fun interface S4RedPointReviewer"),
            "S4VerificationEngine": line_of(S4_ENGINE, "class S4VerificationEngine("),
            "highest_reasoning_check": line_of(
                S4_ENGINE, "require(finalModel.reasoningEffort == config.highestReasoningEffort)",
            ),
            "collector_call": line_of(S4_ENGINE, "val initialRedPoints = collector.collect("),
            "crop_call": line_of(S4_ENGINE, "val crop = cropPlanner.crop(page, manifest, workingLine, redPoint)"),
            "reviewer_call": line_of(S4_ENGINE, "reviewer.review(request)"),
            "false_positive_branch": line_of(S4_ENGINE, "VerificationAction.RULE_FALSE_POSITIVE ->"),
            "replace_event_branch": line_of(S4_ENGINE, "is S4Patch.ReplaceEvent ->"),
            "observation_guard": line_of(S4_ENGINE, "val observationBlocker = line.observations.firstOrNull {"),
            "coarse_target_gone": line_of(
                S4_ENGINE, "if (violations.any { it.code == code && (t.measure == null || it.measure == t.measure) }) return false",
                2,
            ),
            "trigger_match": line_of(S4_ENGINE, "private fun triggerMatchesViolation("),
            "caching_reviewer": line_of(S4_CACHE, "class CachingS4RedPointReviewer("),
            "reviewer_error_zero": line_of(S4_ENGINE, "rawResponseSha256 = S4ReviewUsage.ZERO_SHA"),
        },
    }


def main() -> int:
    try:
        inputs = check_inputs()
        s3 = check_s3()
        s4 = check_s4_and_q06()
    except (AuditError, OSError, KeyError, ValueError) as e:
        print(f"v78 audit failed: {e}", file=sys.stderr)
        return 1

    report = {
        "audit": "V21-203 W-C first segment v78 read-only S3 context and S4 reviewer/Q-06 boundary audit",
        "status": "read_only_audit_completed_no_code_contract_model_or_product_change",
        "inputs": inputs,
        "production_scan": {
            "directories": list(PRODUCTION_DIRS),
            "application_commonMain_references_to_wc_new_chain_symbols": "see s4.reviewer_boundary.application_common_main_references",
            "validation_context_constructors_in_production_main": hits(
                r"(?<!class )\bValidationContext\s*\("
            ),
            "s4_verification_engine_constructors_in_production_main": hits(
                r"(?<!class )\bS4VerificationEngine\s*\("
            ),
            "rule_validator_constructors_in_production_main": hits(
                r"(?<!class )\bRecognitionRuleValidator\s*\("
            ),
            "concrete_s4_reviewer_implementations": hits(
                r"class\s+CachingS4RedPointReviewer\b[^{]*:\s*S4RedPointReviewer"
            ),
        },
        "s3": s3,
        "s4": s4,
        "determinable_internal_boundaries": [
            "A pure internal S3 input/run guard may bind one Completed S2HostPageRun to the same S1RealPageOutput manifest, page index, ordered system ids and crop hashes without changing S3 or contracts.",
            "It must take explicit host-supplied expectedStartMeasure, initialAttributes/previousLineEndAttributes and validation-sequence terminal information; missing inputs block instead of copying the candidate line or inventing defaults.",
            "It can chain RuleCarry only from each actual S3 RuleLineOutcome to the next system; empty carry is legal only for an explicitly declared sequence start.",
            "It can surface S3 Violations and RuleLineOutcome without calling S4, a reviewer or a model, and without creating a captured page/bundle/Score.",
            "The original full-page GrayPage needed later by S4 can be retained by the host and dimension-checked against the same manifest; this is a host input requirement, not data S1RealPageOutput currently returns.",
        ],
        "must_wait": [
            "real model-backed S4RedPointReviewer delegate, S4 prompt/tool/result mapping and explicit highest-reasoning configuration (W-G07)",
            "Q-06 user decision or a separately approved structured guard/observation whitelist; current S4 must stay unwired for this auto-closure subcase",
            "production producers for missingRecall/blindDifferences/finalReviews (no constructor exists in production main)",
            "resolved S4 failure-evidence policy for unknown usage/no-response placeholders (W-G05/W-G07)",
            "product capture, page evidence, Score/MusicXML acceptable result, W-D finalizer handoff, K1-K6 and product switching",
        ],
        "boundary": {
            "changed_kmp_cli_contract_rules_model_product": False,
            "new_kmp_tests": 0,
            "gradle_run": False,
            "real_model_called": False,
            "network_access": False,
            "page_evidence_written": False,
            "new_product_d_count": 0,
            "q02_q06_remain_pending": True,
            "existing_d_range_retained": "D-046..D-095 unrepaired; no new D added",
            "claim": "read-only source and document audit; identifies currently provable S3 context gaps and S4/Q-06 boundaries",
            "not_claimed": [
                "S3 real producer wired", "S4 real reviewer implemented", "Q-06 decided or guarded in code",
                "W-G05 or W-G06 or W-G07 or W-G08 closed", "real recognition accuracy/speed or K1-K6",
                "any tri-platform or native test run",
            ],
        },
    }
    sys.stdout.write(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
