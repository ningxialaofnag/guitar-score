#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v80 / W-C third segment.

Checks the current S4 reviewer boundary, what an adapter could send over the
existing S2 transport, every present source of the "highest" reasoning effort,
and the Q-06 code paths that must remain closed before a user decision.

This script reads repository files only. It does not run Gradle, contact a
network, call a model, execute application code, or write the workspace.
Run it from any directory; exit 0 iff every anchored fact below holds.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt":
        "c7fdc2af02053688f39860d764de139c6e91192c0319e77f7ff972f6f9f17dca",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/RecognitionTools.kt":
        "b4b8ea31e8a4794198547f399b4ad1c809ad54aca59ac3930cf93fe6f639c24b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/PitchLinePromptFactory.kt":
        "dc5660f2371e80129ba5016b3a13090e2318c827b3eb700d96ac2ae1628c5269",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt":
        "91c99ec54b708505bebebf982e11dc4113e0b72b01169133d8f5e78f2e3bd149",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt":
        "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt":
        "373f498b667b13f0bf7dc0f3228df245ba330e3c39ab08fb6386698d004f4c3e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/ModelProviderEditor.kt":
        "d393918306dfe69e013a84e0162036b806065c60814ffb2e41c5955fd69cc30e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/ModelProviderScreen.kt":
        "a177dbeece1c86acec9243c72c191b1473b85eb1b2cd790914a411d032951cc8",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt":
        "caa9bf5acf4bdb218fb4286f5f449764634e9e00a5df7fe0379f3973e846d593",
    "contracts/recognition/schema/recognition-evidence.schema.json":
        "861535df59373f608d972a7854b35732b8952c770664d907396698c86a4bdd75",
    "docs/recognition-v2.1/V21-203-Q06-S4-GUARD-MATRIX.md":
        "bfca69cc7b356f78ab71e033a4654be8de3714d4dc4967f2e2d7ff2ebdb3d990",
    "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md":
        "50f48ad5f28555c9d28542f7ae72741b959923dbb69481d0190e793aee46f72a",
    "docs/recognition-v2.1/V21-203-S5-S3-HOST-RUNNER-v79.md":
        "d6a24f2538f82d16aeae433321e2a848a7955771061fb8f0b7746a06dfbcab06",
}

S4_TYPES = next(k for k in INPUTS if k.endswith("/S4VerificationTypes.kt"))
S4_ENGINE = next(k for k in INPUTS if k.endswith("/S4VerificationEngine.kt"))
RED_POINTS = next(k for k in INPUTS if k.endswith("/RedPoints.kt"))
CROP = next(k for k in INPUTS if k.endswith("/EvidenceCrop.kt"))
PROTOCOL = next(k for k in INPUTS if k.endswith("/RecognitionModelProtocol.kt"))
TOOLS = next(k for k in INPUTS if k.endswith("/RecognitionTools.kt"))
S2_PROMPT = next(k for k in INPUTS if k.endswith("/PitchLinePromptFactory.kt"))
VALIDATOR = next(k for k in INPUTS if k.endswith("/RecognitionRuleValidator.kt"))
CONTRACTS = next(k for k in INPUTS if k.endswith("/RecognitionContracts.kt"))
S4_CACHE = next(k for k in INPUTS if k.endswith("/RecognitionCache.kt"))
SERVICES = next(k for k in INPUTS if k.endswith("/RecognitionServices.kt"))
S2_HOST = next(k for k in INPUTS if k.endswith("/S2HostPageExecution.kt"))
TRANSPORT = next(k for k in INPUTS if k.endswith("/RecognitionModelHttpTransport.kt"))
LLM_RUNTIME = next(k for k in INPUTS if k.endswith("/LlmRuntime.kt"))
PROVIDER_EDITOR = next(k for k in INPUTS if k.endswith("/ModelProviderEditor.kt"))
PROVIDER_SCREEN = next(k for k in INPUTS if k.endswith("/ModelProviderScreen.kt"))
LLM_MODEL_TYPES = next(k for k in INPUTS if k.endswith("/core/llmomr/ModelTypes.kt"))
EVIDENCE_SCHEMA = next(k for k in INPUTS if k.endswith("/recognition-evidence.schema.json"))
Q06_MATRIX = next(k for k in INPUTS if k.endswith("/V21-203-Q06-S4-GUARD-MATRIX.md"))
ROUTE_BRIEF = next(k for k in INPUTS if k.endswith("/V21-ROUTE-DECISION-BRIEF.md"))
V79_REPORT = next(k for k in INPUTS if k.endswith("/V21-203-S5-S3-HOST-RUNNER-v79.md"))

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


def constructor_fields(rel: str, name: str, declaration: str = "data class") -> tuple[list[str], str]:
    marker = f"{declaration} {name}("
    text = read(rel)
    at = text.find(marker)
    require(at >= 0, f"missing {declaration} {name} in {rel}")
    block = balanced_after(text, at + len(marker) - 1, "(", ")")
    fields = re.findall(r"\b(?:private\s+)?val\s+([A-Za-z_]\w*)\s*:", block)
    require(len(fields) == len(set(fields)), f"duplicate field parsed for {name}")
    return fields, block


def block_after(rel: str, marker: str, open_ch: str = "{", close_ch: str = "}") -> str:
    text = read(rel)
    at = text.find(marker)
    require(at >= 0, f"missing block marker {marker!r} in {rel}")
    return balanced_after(text, at + len(marker) - 1, open_ch, close_ch)


def between(text: str, start_marker: str, end_marker: str) -> str:
    start = text.index(start_marker)
    end = text.index(end_marker, start + len(start_marker))
    return text[start:end]


def normalize(text: str) -> str:
    return re.sub(r"\s+", " ", text)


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


def check_s4_boundary() -> dict:
    request_fields, _ = constructor_fields(S4_TYPES, "S4ReviewRequest")
    result_fields, _ = constructor_fields(S4_TYPES, "S4ReviewResult")
    usage_fields, _ = constructor_fields(S4_TYPES, "S4ReviewUsage")
    config_fields, config_block = constructor_fields(S4_TYPES, "S4Config")
    require(request_fields == [
        "redPoint", "line", "crop", "round", "stage", "preprocessVersion", "model",
        "remainingBudgetCalls",
    ], f"S4ReviewRequest fields changed: {request_fields}")
    require(result_fields == ["action", "patch", "reason", "evidenceCropSha256", "usage"],
            f"S4ReviewResult fields changed: {result_fields}")
    require(usage_fields == [
        "startedAt", "latencyMs", "tokenIn", "tokenOut", "costUsd", "rawResponseSha256",
        "stopReason", "error", "cacheHit",
    ], f"S4ReviewUsage fields changed: {usage_fields}")
    require(config_fields == [
        "highestReasoningEffort", "maxCalls", "maxReviewRoundsBeforeFinal", "maxFinalRounds",
        "lowConfidenceBelow", "mergeIouRatio", "neighborMeasures",
        "horizontalPaddingLineSpacings", "verticalPaddingLineSpacings",
    ], f"S4Config fields changed: {config_fields}")
    require("val highestReasoningEffort: String," in config_block,
            "S4Config.highestReasoningEffort acquired a default")

    patch_block = block_after(S4_TYPES, "sealed interface S4Patch")
    patch_variants = re.findall(r"\bdata class (\w+)\s*\(", patch_block)
    require(patch_variants == ["ReplaceEvent", "InsertEvent", "RemoveEvent", "RemoveUnknownSymbol"],
            f"S4Patch variants changed: {patch_variants}")

    trigger_fields, _ = constructor_fields(RED_POINTS, "RedPointTrigger")
    redpoint_fields, _ = constructor_fields(RED_POINTS, "RedPoint")
    crop_fields, _ = constructor_fields(CROP, "EvidenceCrop")
    require(trigger_fields == [
        "source", "referenceId", "severity", "message", "eventId", "measure", "ruleCode",
    ], f"RedPointTrigger fields changed: {trigger_fields}")
    require(redpoint_fields == [
        "id", "pageIndex", "systemId", "measure", "eventId", "bboxInPage", "triggers",
    ], f"RedPoint fields changed: {redpoint_fields}")
    require(crop_fields == [
        "redPointId", "pageIndex", "systemId", "pixelBox", "bboxInPage", "includedMeasures",
        "pixels", "pixelsSha256", "pngBytes", "pngSha256",
    ], f"EvidenceCrop fields changed: {crop_fields}")

    implementations: list[dict] = []
    resolved = re.compile(
        r"(?m)^\s*(?:(?:internal|private|public|open|abstract|sealed)\s+)*"
        r"class\s+([A-Za-z_]\w*)\s*\("
    )
    for path in production_files():
        text = path.read_text(encoding="utf-8")
        for match in resolved.finditer(text):
            brace = text.find("{", match.end())
            if brace < 0:
                continue
            header = text[match.start():brace]
            if re.search(r"\)\s*:\s*[^{]*\bS4RedPointReviewer\b", header):
                implementations.append({
                    "file": path.relative_to(ROOT).as_posix(),
                    "line": text.count("\n", 0, match.start()) + 1,
                    "name": match.group(1),
                    "needs_injected_delegate": "delegate: S4RedPointReviewer" in header,
                })
    require([x["name"] for x in implementations] == ["CachingS4RedPointReviewer"],
            f"S4RedPointReviewer concrete implementations changed: {implementations}")
    require(implementations[0]["needs_injected_delegate"],
            "the only production S4RedPointReviewer no longer requires a delegate")

    result_constructions = [
        h for h in hits(r"\bS4ReviewResult\s*\(")
        if "data class S4ReviewResult" not in read(h["file"]).splitlines()[h["line"] - 1]
    ]
    request_constructions = [
        h for h in hits(r"\bS4ReviewRequest\s*\(")
        if "data class S4ReviewRequest" not in read(h["file"]).splitlines()[h["line"] - 1]
    ]
    engine_constructions = [
        h for h in hits(r"\bS4VerificationEngine\s*\(")
        if "class S4VerificationEngine" not in read(h["file"]).splitlines()[h["line"] - 1]
    ]
    config_constructions = [
        h for h in hits(r"\bS4Config\s*\(")
        if "data class S4Config" not in read(h["file"]).splitlines()[h["line"] - 1]
    ]
    require(result_constructions == [], f"a production S4ReviewResult now exists: {result_constructions}")
    require(len(request_constructions) == 1 and request_constructions[0]["file"] == S4_ENGINE,
            f"S4ReviewRequest construction sites changed: {request_constructions}")
    require(engine_constructions == [], f"a production S4VerificationEngine now exists: {engine_constructions}")
    require(config_constructions == [], f"a production S4Config now exists: {config_constructions}")
    engine = read(S4_ENGINE)
    require("reviewerModel: ModelProfile," in engine and "finalModel: ModelProfile," in engine,
            "S4 engine no longer accepts separate reviewerModel and finalModel profiles")
    s4_refs = hits(
        r"\b(?:S4ReviewRequest|S4ReviewResult|S4ReviewUsage|S4VerificationEngine|"
        r"S4RedPointReviewer|S4Config)\b"
    )
    s4_reference_files = sorted({h["file"] for h in s4_refs})
    require(set(s4_reference_files) == {S4_TYPES, S4_ENGINE, S4_CACHE},
            f"unexpected production references to S4 boundary: {s4_reference_files}")

    return {
        "s4review_request_fields": request_fields,
        "s4review_request_absent_fields": sorted(set([
            "manifest", "originalPage", "s3Violations", "context", "carry", "isFinalLine",
            "previousAttempts", "prompt", "tools", "responseSchema", "systemPrompt",
        ]) - set(request_fields)),
        "s4review_result_fields": result_fields,
        "s4review_usage_fields": usage_fields,
        "s4config_fields": config_fields,
        "s4config_highest_effort_has_default": "=" in re.search(
            r"\bval\s+highestReasoningEffort\s*:[^,\n]+", config_block).group(0),
        "s4patch_variants": patch_variants,
        "s4patch_has_observation_patch": any("observation" in x.lower() for x in patch_variants),
        "red_point_trigger_fields": trigger_fields,
        "red_point_fields": redpoint_fields,
        "evidence_crop_fields": crop_fields,
        "s4_reviewer_implementations": implementations,
        "s4_review_result_production_constructions": len(result_constructions),
        "s4_review_request_production_constructions": request_constructions,
        "s4_engine_production_constructions": len(engine_constructions),
        "s4_config_production_constructions": len(config_constructions),
        "s4_boundary_production_reference_files": s4_reference_files,
        "s4_review_request_constructed_by": "S4VerificationEngine.attempt",
        "request_construction_line": line_of(S4_ENGINE, "val request = S4ReviewRequest("),
        "reviewer_and_final_models_are_separate_caller_inputs": True,
        "only_production_reviewer_is_cache_wrapper": True,
        "actual_model_reviewer_production_count": 0,
        "crop_png_available_for_message": "pngBytes" in crop_fields,
    }


def check_protocol_and_tools() -> dict:
    request_fields, _ = constructor_fields(PROTOCOL, "RecognitionModelRequest")
    response_fields, _ = constructor_fields(PROTOCOL, "RecognitionModelResponse")
    message_fields, _ = constructor_fields(PROTOCOL, "RecognitionMessage")
    tool_spec_fields, _ = constructor_fields(PROTOCOL, "RecognitionToolSpec")
    image_fields, _ = constructor_fields(PROTOCOL, "RecognitionImagePart")
    require(request_fields == [
        "model", "systemPrompt", "messages", "tools", "maxOutputTokens", "temperature",
    ], f"RecognitionModelRequest fields changed: {request_fields}")
    require(response_fields == [
        "text", "toolCalls", "stopReason", "inputTokens", "outputTokens", "latencyMs",
        "rawResponse",
    ], f"RecognitionModelResponse fields changed: {response_fields}")
    require(message_fields == [
        "role", "text", "images", "toolCallId", "toolName", "toolCalls",
    ], f"RecognitionMessage fields changed: {message_fields}")
    require(tool_spec_fields == ["name", "description", "parametersJsonSchema"],
            f"RecognitionToolSpec fields changed: {tool_spec_fields}")
    require(image_fields == ["mediaType", "bytes", "width", "height"],
            f"RecognitionImagePart fields changed: {image_fields}")

    roles_block = block_after(PROTOCOL, "enum class MessageRole")
    roles = re.findall(r"\b(USER|ASSISTANT|TOOL)\b", roles_block)
    require(roles == ["USER", "ASSISTANT", "TOOL"], f"message roles changed: {roles}")

    tool_names_block = block_after(TOOLS, "object RecognitionToolNames")
    allowed_names = re.findall(r'const val \w+ = "([^"]+)"', tool_names_block)
    require(allowed_names == ["crop_zoom", "get_line_hint", "symbol_table_lookup", "report_uncertain"],
            f"S2 tool names changed: {allowed_names}")
    tool_ctor_fields, _ = constructor_fields(TOOLS, "ProgramRecognitionTools", "class")
    require(tool_ctor_fields == [
        "crop", "inherited", "symbolTable", "maxArgumentChars", "maxOutputPixels",
    ], f"ProgramRecognitionTools constructor changed: {tool_ctor_fields}")
    specs_count = read(TOOLS).split("override val specs:", 1)[1].split(
        "override suspend fun execute", 1)[0].count("RecognitionToolSpec(")
    require(specs_count == 4, f"S2 offered tool spec count changed: {specs_count}")

    prompt = read(S2_PROMPT)
    require('PROMPT_VERSION: String = "v21-s2-pitch-1.0.0"' in prompt,
            "S2 pitch prompt version changed")
    require('MILESTONE_WARNING: String = "milestone_pitch_only"' in prompt,
            "S2 milestone warning changed")
    require("只登记五线谱上有音高的印刷椭圆符头及其顺序" in prompt,
            "S2 prompt is no longer the pitch-only milestone prompt")

    transport = read(TRANSPORT)
    checks = {
        "request_model_must_equal_config_model":
            "if (request.model.modelId != config.model)" in transport,
        "nonempty_extra_body_rejected":
            "if (config.extraBody?.fields?.isNotEmpty() == true)" in transport,
        "openai_requires_send_reasoning_effort":
            "if (!config.sendReasoningEffort)" in transport,
        "openai_efforts_low_high_max":
            'if (effort !in setOf("low", "high", "max"))' in transport,
        "anthropic_efforts_off_low_high_max":
            'if (effort !in setOf("off", "low", "high", "max"))' in transport,
        "openai_sends_reasoning_effort":
            'body["reasoning_effort"] = JsonValue.Str(request.model.reasoningEffort)' in transport,
        "anthropic_sends_output_config_effort":
            'body["output_config"] = obj("effort" to JsonValue.Str(request.model.reasoningEffort))' in transport,
        "anthropic_off_disables_thinking":
            'body["thinking"] = obj("type" to JsonValue.Str("disabled"))' in transport,
        "raw_response_preserved":
            "rawResponse = raw" in transport,
        "openai_tool_result_images_rejected":
            "OpenAI Chat Completions 的 tool 消息只映射文本，不支持携带图片" in transport,
        "no_s4_symbols_in_transport": "S4Review" not in transport and "S4Patch" not in transport,
    }
    for name, passed in checks.items():
        require(passed, f"transport boundary check failed: {name}")

    outside = [
        h for h in hits(r"\b(?:RecognitionModelHttpTransport|currentV21ModelTransport)\b")
        if h["file"] != TRANSPORT
    ]
    require(outside == [], f"v21 transport now referenced by another production file: {outside}")
    s4_tool_or_prompt_symbols = hits(r"\bS4(?:Review)?(?:Prompt|Tool|Parser)\w*\b")
    require(s4_tool_or_prompt_symbols == [],
            f"a production S4 prompt/tool/parser symbol now exists: {s4_tool_or_prompt_symbols}")
    require("internal fun currentV21ModelTransport(config: ModelConfig = currentLlmModelConfig()): RecognitionModelTransport" in transport,
            "v21 transport factory no longer defaults to the current provider config")
    return {
        "recognition_model_request_fields": request_fields,
        "recognition_model_response_fields": response_fields,
        "recognition_message_fields": message_fields,
        "recognition_message_roles": roles,
        "recognition_tool_spec_fields": tool_spec_fields,
        "recognition_image_part_fields": image_fields,
        "transport_checks": checks,
        "transport_other_production_references": outside,
        "factory_defaults_to_current_provider_config": True,
        "single_transport_config_binds_one_model_id": True,
        "transport_s4_review_result_reference_count": transport.count("S4ReviewResult"),
        "s2_tool_allowed_names": allowed_names,
        "s2_tool_spec_count": specs_count,
        "program_recognition_tools_constructor_fields": tool_ctor_fields,
        "s2_prompt_version": "v21-s2-pitch-1.0.0",
        "s2_prompt_milestone_warning": "milestone_pitch_only",
        "s4_prompt_tool_parser_symbols": s4_tool_or_prompt_symbols,
        "concrete_reuse_scope": "HTTP wire mapping only; not the S2 prompt, toolset, dispatcher or result semantics",
        "s4_review_request_contains_crop_image_bytes": True,
        "s4_review_request_contains_tool_list": False,
    }


def check_reasoning_effort_source() -> dict:
    effort_values = re.findall(r'\b(?:OFF|LOW|HIGH|MAX)\("([^"]+)"\)',
                               block_after(LLM_MODEL_TYPES, "enum class ReasoningEffort"))
    require(effort_values == ["off", "low", "high", "max"],
            f"ReasoningEffort values changed: {effort_values}")
    model_config_fields, _ = constructor_fields(LLM_MODEL_TYPES, "ModelConfig", "data class")
    require("finalEffort" in model_config_fields and "extraBody" in model_config_fields,
            "ModelConfig effort fields disappeared")
    provider_fields, _ = constructor_fields(PROVIDER_EDITOR, "ModelProviderDraft")
    require("sendReasoningEffort" in provider_fields and "originalFields" in provider_fields,
            "provider draft no longer preserves original fields")
    require(not any(x in provider_fields for x in ["effortInitial", "effortReview", "effortFinal",
                                                   "highestReasoningEffort"]),
            "ModelProviderDraft now explicitly models per-role effort values")
    editor = read(PROVIDER_EDITOR)
    require("originalFields 保存未在 UI 暴露的字段（extra_headers、effort、pricing 等）" in editor,
            "provider editor no longer documents hidden effort fields")
    require("originalFields = fields" in editor,
            "provider editor no longer preserves hidden effort fields")

    runtime = read(LLM_RUNTIME)
    normalized_runtime = normalize(runtime)
    require("fun effort(name: String, default: ReasoningEffort)" in runtime,
            "model config effort parser disappeared")
    for value in ["off", "low", "high", "max"]:
        require(f'"{value}" -> ReasoningEffort.{value.upper()}' in runtime,
                f"model config no longer parses effort {value}")
    require('initialEffort = effort("effort_initial", ReasoningEffort.HIGH)' in runtime,
            "default initial effort changed")
    require('reviewEffort = effort("effort_review", ReasoningEffort.HIGH)' in runtime,
            "default review effort changed")
    require('finalEffort = effort("effort_final", ReasoningEffort.MAX)' in runtime,
            "default final effort changed")
    require('sendReasoningEffort = o.bool("send_reasoning_effort", false)' in runtime,
            "default send_reasoning_effort changed")
    require("sendReasoningEffort = o.bool" in normalized_runtime,
            "sendReasoningEffort mapping disappeared")

    screen = read(PROVIDER_SCREEN)
    require("已开启：发送 reasoning_effort" in screen and "未发送的档位不会被当成已调用最高推理" in screen,
            "provider effort guidance changed")
    require("effort_final" not in screen and "highestReasoningEffort" not in screen,
            "provider screen now exposes a final/highest effort field")
    require("effort_initial" not in screen and "effort_review" not in screen,
            "provider screen now exposes per-role efforts")

    highest_hits = hits(r"\bhighestReasoningEffort\b")
    require({h["file"] for h in highest_hits} == {S4_TYPES, S4_ENGINE},
            f"highestReasoningEffort has an unexpected production source: {highest_hits}")
    engine = read(S4_ENGINE)
    require("require(finalModel.reasoningEffort == config.highestReasoningEffort)" in engine,
            "S4 engine no longer enforces effort string equality")
    require("终审必须用真实最高推理档" in engine,
            "S4 highest-effort diagnostic changed")

    transport = read(TRANSPORT)
    require('if (effort !in setOf("low", "high", "max"))' in transport and
            'if (effort !in setOf("off", "low", "high", "max"))' in transport,
            "transport effort allowlists changed")

    return {
        "reasoning_effort_values": effort_values,
        "model_config_fields": model_config_fields,
        "model_provider_draft_fields": provider_fields,
        "provider_editor_documents_hidden_effort_fields": True,
        "provider_screen_exposes_final_effort": False,
        "llm_runtime_parses_four_labels": True,
        "llm_runtime_defaults": {
            "effort_initial": "high",
            "effort_review": "high",
            "effort_final": "max",
            "send_reasoning_effort": False,
        },
        "highest_effort_production_occurrences": highest_hits,
        "s4_engine_check": "finalModel.reasoningEffort == config.highestReasoningEffort (exact string equality only)",
        "s4_config_value_source": "caller passes a nonblank string; no default",
        "provider_capability_source": "NONE",
        "verified_provider_highest_effort_available": False,
        "transport_openai_can_send_when_enabled": "low/high/max",
        "transport_anthropic_can_send": "off/low/high/max",
        "transport_extra_body_native_effort_allowed": False,
        "equality_is_not_proof_of_vendor_maximum": True,
    }


def check_q06_paths() -> dict:
    trigger_fields, _ = constructor_fields(RED_POINTS, "RedPointTrigger")
    require(trigger_fields == [
        "source", "referenceId", "severity", "message", "eventId", "measure", "ruleCode",
    ], f"RedPointTrigger fields changed: {trigger_fields}")
    require("details" not in trigger_fields, "RedPointTrigger now carries structured details")
    redpoints = read(RED_POINTS)
    require("v.evidence" not in redpoints, "collector now forwards Violation.evidence/details")
    require('message = "${v.code} ${v.message}"' in redpoints,
            "collector no longer flattens a Violation to code + message")
    require("ruleCode = v.code" in redpoints,
            "collector no longer maps ruleCode from v.code")
    validator = read(VALIDATOR)
    require("rule=accidental_observation_consistency; observation=${obs.id}; glyph=${obs.glyph};" in validator,
            "accidental-observation consistency evidence marker changed")
    require('e.add(\n                "R-04", measureNumber,' in validator,
            "R-04 consistency branch no longer emits the same rule code")

    engine = read(S4_ENGINE)
    false_positive = between(
        engine,
        "VerificationAction.RULE_FALSE_POSITIVE ->",
        "VerificationAction.CORRECTED ->",
    )
    replace_event = between(
        engine,
        "is S4Patch.ReplaceEvent ->",
        "is S4Patch.InsertEvent ->",
    )
    remove_event = between(
        engine,
        "is S4Patch.RemoveEvent ->",
        "is S4Patch.RemoveUnknownSymbol ->",
    )
    resolved_fn = between(
        engine,
        "private fun resolvedByCurrentState",
        "private fun triggersResolved",
    )
    triggers_fn = between(
        engine,
        "private fun triggersResolved",
        "private fun applyPatch",
    )

    require("redPoint.triggers.any { it.source != RedPointSource.S3_VIOLATION }" in false_positive,
            "RULE_FALSE_POSITIVE S3-only guard disappeared")
    require("redPoint.triggers.any { it.referenceId.isNullOrBlank() }" in false_positive,
            "RULE_FALSE_POSITIVE reference guard disappeared")
    require("val matched = currentViolations.filter" in false_positive and
            "triggerMatchesViolation(it, v)" in false_positive,
            "RULE_FALSE_POSITIVE no longer scans current violations by trigger key")
    require("val ids = matched.map { it.id }.distinct()" in false_positive and
            "val fingerprints = matched.map { fingerprint(it) }.distinct()" in false_positive and
            "suppressedFingerprints = fingerprints" in false_positive,
            "RULE_FALSE_POSITIVE no longer suppresses all matched ids/fingerprints")
    require("validateLine" not in false_positive and "accidental_observation_consistency" not in false_positive,
            "RULE_FALSE_POSITIVE gained revalidation or a consistency subtype gate")
    require("targetGone" not in false_positive,
            "RULE_FALSE_POSITIVE gained a target-state check")

    require('replacement.kind != "note"' in replace_event and "noteSubjectsOnly" in replace_event,
            "ReplaceEvent no longer limits observation protection to note-only kind changes")
    require("replacement.alter" not in replace_event,
            "ReplaceEvent now compares replacement.alter")
    require("line.copy(measures = newMeasures)" in replace_event,
            "ReplaceEvent no longer changes only measures")
    require("line.observations" in replace_event,
            "ReplaceEvent no longer consults observations at all")
    require("observationRefs.isNotEmpty()" in remove_event and
            "仍被观察项" in remove_event,
            "RemoveEvent no longer forbids deleting a referenced event")
    require("accidental_observation_consistency" not in replace_event + remove_event,
            "event patch paths gained a consistency subtype gate")

    norm_resolved = normalize(resolved_fn)
    norm_triggers = normalize(triggers_fn)
    require('it.code == code && (t.measure == null || it.measure == t.measure)' in norm_resolved,
            "resolvedByCurrentState coarse S3 matching changed")
    require('it.code == code && (t.measure == null || it.measure == t.measure)' in norm_triggers,
            "triggersResolved coarse S3 matching changed")
    require("newError == null && targetGone" in normalize(engine),
            "CORRECTED acceptance no longer uses new-error + target-gone")
    require("private fun violationKey(v: Violation): Triple<String, Int?, String> = Triple(v.code, v.measure, v.message)" in engine,
            "new-error comparison no longer uses code+measure+message")
    require("private fun fingerprint(v: Violation) = ViolationFingerprint(v.code, v.measure, v.severity, v.message)" in engine,
            "suppressed violation fingerprint changed")
    require("val fullyResolved: Boolean get() = pendingList.isEmpty()" in read(S4_TYPES),
            "fullyResolved no longer just means pendingList empty")

    require("rawResponseSha256 = S4ReviewUsage.ZERO_SHA" in engine and
            "tokenIn = 0, tokenOut = 0" in engine and
            'error = "reviewer_error:${t::class.simpleName ?: "Throwable"}"' in engine,
            "reviewer exception zero usage placeholder changed")
    require("data class ViolationEvidence(val expected: Any?, val actual: Any?, val details: String?)" in
            read(CONTRACTS),
            "ViolationEvidence is no longer an unstructured details string")
    require("subcase" not in block_after(S4_TYPES, "sealed interface S4Patch").lower(),
            "S4Patch unexpectedly gained a subcase field")

    route_brief = read(ROUTE_BRIEF)
    require("| Q-06 **S4 策略（待裁定）**" in route_brief,
            "Q-06 no longer recorded as pending in the route decision brief")
    q06_matrix = read(Q06_MATRIX)
    require("**仍待用户裁定**：Q-06 选 A/B/C/D" in q06_matrix,
            "Q-06 decision state in the guard matrix changed")

    return {
        "q06_user_decision_recorded": False,
        "trigger_has_structured_details": False,
        "collector_forwards_violation_evidence": False,
        "violation_evidence_type": "ViolationEvidence(expected, actual, details: String?)",
        "consistency_marker_is_inside_details_string": True,
        "s4review_request_has_s3_violation_evidence": False,
        "rule_false_positive_branch": {
            "only_source_s3": True,
            "matches_by_code_measure_severity_message": True,
            "revalidates": False,
            "uses_consistency_subtype": False,
            "checks_target_state": False,
            "suppresses_all_matched_ids_and_fingerprints": True,
        },
        "replace_event_branch": {
            "blocks_only_referenced_note_to_non_note": True,
            "note_to_note_alter_change_allowed_until_revalidation": True,
            "modifies_observations": False,
            "uses_consistency_subtype": False,
        },
        "remove_event_branch_blocks_referenced_event": True,
        "observation_patch_variants": 0,
        "resolved_by_current_state_s3_match": "code + optional measure only",
        "triggers_resolved_s3_match": "code + optional measure only",
        "corrected_acceptance": "newError == null && targetGone; newError uses code+measure+message",
        "fully_resolved_definition": "pendingList.isEmpty()",
        "pending_empty_is_page_acceptance": False,
        "reviewer_exception_placeholder": {
            "raw_response_sha256": "0" * 64,
            "token_in": 0,
            "token_out": 0,
            "latency_ms": 0,
            "stop_reason": None,
            "may_be_published_as_observed_usage": False,
        },
        "selective_q06_gate_possible_in_current_request": False,
        "hard_refusals_before_q06": [
            "DISABLE_ALL_REAL_MODEL_S4_WIRING_UNTIL_Q06_DECISION_AND_STRUCTURED_GATE",
            "DO_NOT_ACCEPT_RULE_FALSE_POSITIVE_FOR_OBSERVATION_CONSISTENCY_R04",
            "DO_NOT_ACCEPT_REPLACE_EVENT_TO_ONLY_MATCH_OBSERVATION_GLYPH",
            "DO_NOT_USE_RESOLVED_BY_CURRENT_STATE_OR_TRIGGERS_RESOLVED_TO_CLOSE_THE_CONSISTENCY_CASE",
            "DO_NOT_MUTATE_OR_DELETE_OBSERVATIONS_WITHOUT_AUTHORIZED_PATCH",
            "DO_NOT_TREAT_PENDING_LIST_EMPTY_OR_FULLY_RESOLVED_AS_ACCEPTED_PAGE",
            "DO_NOT_PUBLISH_ZERO_SHA_ZERO_TOKEN_PLACEHOLDER_AS_OBSERVED_USAGE",
        ],
    }


def main() -> int:
    try:
        anchors = check_inputs()
        report = {
            "schema": "guitar-score.recognition.v21-203.v80-s4-reviewer-protocol-audit/1",
            "date_local": "2026-12-22",
            "read_only": True,
            "network_calls": 0,
            "model_calls": 0,
            "gradle_runs": 0,
            "new_dynamic_tests": 0,
            "workspace_writes": 0,
            "product_calls": 0,
            "approved_by_this_report": False,
            "anchored_inputs": anchors,
            "s4_reviewer_boundary": check_s4_boundary(),
            "s2_protocol_and_tools": check_protocol_and_tools(),
            "highest_reasoning_effort": check_reasoning_effort_source(),
            "q06_paths": check_q06_paths(),
            "conclusions": {
                "real_model_s4_wiring_allowed": False,
                "s4_real_reviewer_prompt_tool_parser_exist": False,
                "s2_http_wire_reusable_with_adapter": True,
                "s2_prompt_or_tools_reusable_as_s4_unchanged": False,
                "verified_provider_highest_effort_available": False,
                "max_label_or_default_is_proof_of_vendor_highest": False,
                "q06_user_decided": False,
                "q06_selective_gate_available_in_current_types": False,
                "safe_current_state": "keep real model S4 wiring disabled; no S4 page evidence or product switch",
                "not_real_recognition": True,
                "not_k1_k6": True,
            },
        }
        # Re-check the Q-06 state and all frozen anchors after every derivation.
        require(not report["conclusions"]["real_model_s4_wiring_allowed"],
                "real S4 wiring unexpectedly allowed")
        require(not report["q06_paths"]["q06_user_decision_recorded"],
                "Q-06 unexpectedly decided")
        check_inputs()
        sys.stdout.write(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n")
        return 0
    except (AuditError, AssertionError, KeyError, ValueError) as exc:
        sys.stderr.write(f"audit failed: {exc}\n")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
