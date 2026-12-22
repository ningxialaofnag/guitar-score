#!/usr/bin/env python3
"""Read-only v73 audit: where the real decoded page can enter the new v2.1 producer chain.

The script reads source files only. It edits nothing, calls no model and creates no
LineResult, page capture, Score, page bundle or evidence package.
"""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

# Audited inputs are pinned by bytes so drift is visible. All are existing implementations
# or frozen contracts; v73 itself changes none of them.
EXPECTED_UNCHANGED = {
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt": "caa9bf5acf4bdb218fb4286f5f449764634e9e00a5df7fe0379f3973e846d593",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt": "cf4f39791515ae8d62a5c8bd910c4015e0486480ba964a4264066a2636fd80fd",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Preprocess.kt": "deab770df0db66e47fe7569e70e2831bc023f554d50281b79e0c5c9028fc2870",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt": "373f498b667b13f0bf7dc0f3228df245ba330e3c39ab08fb6386698d004f4c3e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt": "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt": "88812c6d7f61bf853fbb6997cb9cc4b154a4076f34703dabf4db69a1111754ad",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/PageRecognition.kt": "42ff178fab3278cdcecfc18fe7aa62630cc5bb9f9262a147eb22a2f355c0ec1d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt": "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/S1PagePreprocessor.kt": "8155422e1dda04ff26dc1a41a9d10e15f2363e5080d40d031417a4cb0f656381",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/PageImage.kt": "648c0d1f02b6a167508e42a7f10f688dfda5a7677179da70983ee29ce7a7f36b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt": "803f3e8af915bd7f930d8785921d2bb713c2239ea4d3c40829fb72237d4e3457",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt": "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt": "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
    "tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/Main.kt": "8f8fef0e695abd9441f76b75ebf25858de6727c5bfd6dc541e22cd3a93f94e1d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/AgentSystemRecognizer.kt": "4bddcc901f4833f5b98c05ad5e7fc3a83c22cefca4b125c9817a705172940455",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt": "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/PitchLinePromptFactory.kt": "dc5660f2371e80129ba5016b3a13090e2318c827b3eb700d96ac2ae1628c5269",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt": "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt": "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt": "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt": "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5SnapshotBinding.kt": "58538a02ee9da786151ab5175a0ccfca434072cee2ecc9bf615a4ca99901b548",
    "contracts/recognition/schema/page-manifest.schema.json": "f52c69fee0ac78bf2753246b118dec6fc6414eb08700b1ec855fdd8a10c71722",
    "contracts/recognition/schema/line-result.schema.json": "cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101",
    "contracts/recognition/schema/page-result.schema.json": "d68303888e16039a2e1951ab3b464841f75e56ec0ef034963dd922d2c52666d0",
}

LLM_RUNTIME = "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt"
PROOFREADING = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt"
PAGE_RECOGNITION = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/PageRecognition.kt"
LLM_ADAPTER = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt"
OLD_TYPES = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt"
SERVICES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt"
S1 = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/S1PagePreprocessor.kt"
PAGE_IMAGE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/PageImage.kt"
PAGE_MODELS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt"
FINALIZER = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt"
MANIFEST_JSON = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt"
AGENT = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/AgentSystemRecognizer.kt"
PROTOCOL = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt"
PROMPT = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/PitchLinePromptFactory.kt"
RULE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt"
S4_ENGINE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt"
S4_TYPES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt"
CONTRACTS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt"
CACHE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt"
CLI_MAIN = "tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/Main.kt"
DOC = "docs/recognition-v2.1/V21-203-S5-REAL-PRODUCER-WIRING-v73.md"

WORK_STAGES = ["W-A", "W-B", "W-C", "W-D"]
GAP_CODES = [f"W-G{i:02d}" for i in range(1, 9)]


def text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def digest(rel: str) -> str:
    return hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v73 audit failed: " + message)


def constructor_fields(source: str, name: str, kind: str = "data class") -> list[str]:
    start = source.index(kind + " " + name + "(")
    # All audited constructors put the closing ) at line start except GrayPage (checked separately).
    match = re.search(r"^\s*\)", source[start:], re.MULTILINE)
    require(match is not None, f"unterminated constructor: {name}")
    return re.findall(r"^\s*val\s+(\w+)\s*:", source[start:start + match.start()], re.MULTILINE)


def production_sources() -> list[Path]:
    paths: list[Path] = []
    for base in ("core", "ios/app/src", "android", "ohos", "tools"):
        directory = ROOT / base
        if not directory.exists():
            continue
        for path in directory.rglob("*.kt"):
            posix = path.relative_to(ROOT).as_posix()
            if "/src/commonMain/" in posix or "/src/jvmMain/" in posix or "/src/main/" in posix or posix.startswith("ios/app/src/commonMain/") or posix.startswith("android/app/src/main/"):
                paths.append(path)
    return sorted(paths)


def files_matching(paths: list[Path], pattern: str) -> list[str]:
    rx = re.compile(pattern)
    return [path.relative_to(ROOT).as_posix() for path in paths if rx.search(path.read_text(encoding="utf-8"))]


def main() -> None:
    for rel, expected in EXPECTED_UNCHANGED.items():
        require(digest(rel) == expected, f"SHA-256 changed: {rel}")

    runtime = text(LLM_RUNTIME)
    proofreading = text(PROOFREADING)
    page_recognition = text(PAGE_RECOGNITION)
    adapter = text(LLM_ADAPTER)
    old_types = text(OLD_TYPES)
    services = text(SERVICES)
    s1 = text(S1)
    page_image = text(PAGE_IMAGE)
    page_models = text(PAGE_MODELS)
    finalizer = text(FINALIZER)
    manifest_json = text(MANIFEST_JSON)
    agent = text(AGENT)
    protocol = text(PROTOCOL)
    prompt = text(PROMPT)
    rule = text(RULE)
    s4_engine = text(S4_ENGINE)
    s4_types = text(S4_TYPES)
    contracts = text(CONTRACTS)
    cache = text(CACHE)
    cli_main = text(CLI_MAIN)
    doc = text(DOC)
    prod = production_sources()

    # ---- Legacy product path: still the only page-recognition route in the app. ----
    require("val prepared = PagePreprocessor.prepare(gray)" in runtime, "legacy LLM preprocess call changed")
    require("LlmRecognitionEngine(cfg, currentLlmTransport(cfg), onProgress).recognize(" in runtime,
            "legacy LLM engine call changed")
    require("PageRecognitionInput(title, 0, firstMeasure, initialAttributes, systems, AppEvidenceCropper(prepared))" in runtime,
            "legacy engine input no longer hard-codes page 0")
    call_pos = proofreading.index("val outcome = com.guitarscore.app.llm.recognizeWithLlm(")
    decode_pos = proofreading.index("val decoded = checked.decoded")
    raster_pos = proofreading.index('page_id = "${file.name}#p${pageIndex + 1}"')
    require(decode_pos < call_pos < raster_pos, "real decode/legacy call/raster page order changed")
    require("val assetSha = sha256Hex(file.bytes)" in proofreading, "real whole-file asset hash changed")
    require("fun toProofreadingPage(" in adapter, "legacy adapter entry changed")
    require("S4VerificationOutcome" not in runtime and "RecognitionPageFinalizer" not in runtime,
            "legacy runtime unexpectedly owns new S3/S4/finalizer objects")
    legacy_markers = ["S1PagePreprocessor", "AgentSystemRecognizer", "RecognitionRuleValidator", "S4VerificationEngine",
                      "S4VerificationOutcome", "PageFinalizationRequest", "RecognitionPageFinalizer", "S5CapturedPage"]
    app_prod_paths = [p for p in prod if p.relative_to(ROOT).as_posix().startswith("ios/app/src/commonMain/")]
    app_new_chain_hits = {m: files_matching(app_prod_paths, m) for m in legacy_markers}
    require(all(not hits for hits in app_new_chain_hits.values()), f"app unexpectedly calls new chain: {app_new_chain_hits}")

    # ---- Real decoded page inputs. ----
    decoded_fields = constructor_fields(page_recognition, "DecodedPageImage", "class")
    inspection_fields = constructor_fields(proofreading, "PageInspection", "class")
    require(decoded_fields == ["bitmap", "width", "height", "rgb"], f"DecodedPageImage fields changed: {decoded_fields}")
    require("dpi" not in decoded_fields, "DecodedPageImage unexpectedly carries DPI")
    require(inspection_fields == ["file", "pageIndex", "pageCount", "decoded", "quality"],
            f"PageInspection fields changed: {inspection_fields}")
    require("class GrayPage(val width: Int, val height: Int, val pixels: ByteArray)" in page_image,
            "GrayPage shape changed")
    require("val isPdf: Boolean get()" in page_recognition, "PickedRecognitionFile.isPdf changed")
    require("data class PreprocessOutcome(" in services and "val manifestJson" not in constructor_fields(services, "PreprocessOutcome"),
            "PreprocessOutcome unexpectedly carries manifestJson")
    require("return GrayImage(width, height, out)" in runtime and "((77 * r + 150 * g + 29 * b) shr 8)" in runtime,
            "existing deterministic RGB-to-gray formula changed")

    # ---- S1 exists and is pure code, but is not called by the app; no raw manifest encoder in core. ----
    require("class S1PagePreprocessor : PagePreprocessor" in s1, "S1 class changed")
    require("fun preprocess(\n        raw: GrayPage," in s1 and "originalBytes: ByteArray? = null" in s1 and "sourceDpi: Double? = null" in s1,
            "S1 preprocess inputs changed")
    require("val pageId = \"p\" + pageIndex.toString().padStart(3, '0')" in s1, "S1 pNNN page id changed")
    require("val sourceBytes = originalBytes ?: GrayPng.encode(raw)" in s1, "S1 originalBytes fallback changed")
    require("val dpi = sourceDpi ?: config.targetRenderDpi" in s1 and "renderDpi = dpi" in s1 and "dpi = sourceDpi" in s1,
            "S1 DPI semantics changed")
    require("PreprocessOutcome(" in s1 and "crops = crops" in s1 and "cropPngs = pngs" in s1,
            "S1 outcome no longer returns manifest/crops/pngs")
    require("object ManifestJson" in cli_main and "fun encode(m: PageManifest): String" in cli_main,
            "CLI-only manifest encoder changed")
    require("fun parse(" in manifest_json and "fun encode(" not in manifest_json,
            "core PageManifestJson now unexpectedly has encode or lost parse")
    encoder_callsites = files_matching(prod, r"ManifestJson\.encode")
    require(encoder_callsites == [CLI_MAIN], f"manifest encoder production callsites changed: {encoder_callsites}")
    s1_prod = files_matching(prod, r"\bS1PagePreprocessor\s*\(")
    require(s1_prod == [CLI_MAIN], f"S1 production construction sites changed: {s1_prod}")

    # ---- Old transport cannot be losslessly reused as new S2 transport. ----
    old_request = constructor_fields(old_types, "ModelRequest")
    old_response = constructor_fields(old_types, "ModelResponse")
    new_request = constructor_fields(protocol, "RecognitionModelRequest")
    new_response = constructor_fields(protocol, "RecognitionModelResponse")
    require(old_request == ["model", "system", "userText", "images", "effort", "maxTokens", "temperature"],
            f"legacy ModelRequest fields changed: {old_request}")
    require(old_response == ["text", "thinking", "usage", "stopReason", "requestId", "latencyMs"],
            f"legacy ModelResponse fields changed: {old_response}")
    require(new_request == ["model", "systemPrompt", "messages", "tools", "maxOutputTokens", "temperature"],
            f"new RecognitionModelRequest fields changed: {new_request}")
    require(new_response == ["text", "toolCalls", "stopReason", "inputTokens", "outputTokens", "latencyMs", "rawResponse"],
            f"new RecognitionModelResponse fields changed: {new_response}")
    require("fun interface RecognitionModelTransport" in protocol and "suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse" in protocol,
            "RecognitionModelTransport declaration changed")
    old_impls = files_matching(prod, r"\)\s*:\s*RecognitionModelTransport\b|\bobject\s*:\s*RecognitionModelTransport\b")
    require(old_impls == [], f"production RecognitionModelTransport implementation unexpectedly exists: {old_impls}")
    all_kt = sorted((ROOT / "core").rglob("*.kt")) + sorted((ROOT / "ios").rglob("*.kt"))
    test_transport_impls = files_matching(all_kt, r"\)\s*:\s*RecognitionModelTransport\b")
    require(test_transport_impls and all(("/src/commonTest/" in p or "/src/jvmTest/" in p or "/src/test/" in p) for p in test_transport_impls),
            f"unexpected non-test transport implementation: {test_transport_impls}")

    # ---- S2 implementation exists; only tests instantiate its transport; app does not compose it. ----
    require("class AgentSystemRecognizer(" in agent and ") : SystemRecognizer {" in agent,
            "AgentSystemRecognizer class changed")
    require("suspend fun recognizeSystemWithTrace(request: SystemRecognitionRequest): IdentifyOutcome" in agent,
            "S2 trace entry changed")
    agent_sites = files_matching(prod, r"\bAgentSystemRecognizer\s*\(")
    require(agent_sites == [AGENT], f"AgentSystemRecognizer production construction sites changed: {agent_sites}")
    require("class PitchLinePromptFactory : IdentifyPromptFactory" in prompt, "PitchLinePromptFactory declaration changed")
    require('const val PROMPT_VERSION: String = "v21-s2-pitch-1.0.0"' in prompt and 'milestone_pitch_only' in prompt,
            "pitch-only milestone prompt marker changed")
    require("duration=null" in prompt and "尚未识别/不要求的字段使用以下明确的未识别占位值" in prompt,
            "pitch-only prompt no longer states placeholder fields")

    # ---- S3/S4 API, context/carry/reviewer are not constructed in production. ----
    require("fun validateLine(" in rule and "): RuleLineOutcome" in rule and "interface SystemValidator" in services,
            "S3 validateLine/SystemValidator API changed")
    require("require(context.pageIndex == manifest.pageIndex)" in s4_engine and
            "require(finalModel.reasoningEffort == config.highestReasoningEffort)" in s4_engine,
            "S4 verify context/final-effort guards changed")
    require("val initialRules = validator.validateLine(workingLine, context, workingCarry, isFinalLine)" in s4_engine,
            "S4 no longer runs shared S3 validateLine internally")
    context_builder_sites = files_matching(prod, r"\bValidationContext\s*\(")
    require(context_builder_sites == [SERVICES], f"production ValidationContext construction unexpectedly exists: {context_builder_sites}")
    reviewer_impls = files_matching(prod, r"\)\s*:\s*S4RedPointReviewer\b|\bobject\s+\w+\s*:\s*S4RedPointReviewer\b")
    require(reviewer_impls == [CACHE], f"production S4 reviewer implementers changed: {reviewer_impls}")
    require("class CachingS4RedPointReviewer(" in cache and "private val delegate: S4RedPointReviewer" in cache,
            "only production implementer is no longer the delegate-requiring cache decorator")
    reviewer_lambdas = files_matching(all_kt, r"S4RedPointReviewer\s*\{\s*[A-Za-z_]\w*\s*->")
    require(reviewer_lambdas and all(("/src/commonTest/" in p or "/src/jvmTest/" in p or "/src/test/" in p) for p in reviewer_lambdas),
            f"S4RedPointReviewer lambda outside tests: {reviewer_lambdas}")

    # ---- S2 trace cannot yet be placed in page evidence: only S4 ledger.calls is projected. ----
    evidence_call_fields = constructor_fields(contracts, "EvidenceCall")
    identify_fields = constructor_fields(protocol, "IdentifyCallRecord")
    require(evidence_call_fields == ["attemptId", "stage", "systemId", "cropSha256", "modelId", "modelVersion",
                                     "promptVersion", "promptHash", "reasoningEffort", "paramsHash", "cacheKey",
                                     "cacheHit", "startedAt", "latencyMs", "tokenIn", "tokenOut", "costUsd",
                                     "rawResponseSha256", "stopReason", "error"], f"EvidenceCall fields changed: {evidence_call_fields}")
    require(identify_fields == ["callIndex", "kind", "modelId", "modelVersion", "promptVersion", "promptHash",
                                "reasoningEffort", "paramsHash", "requestSha256", "rawResponseSha256", "cacheKey",
                                "latencyMs", "tokenIn", "tokenOut", "stopReason", "error"],
            f"IdentifyCallRecord fields changed: {identify_fields}")
    missing_from_identify = [f for f in evidence_call_fields if f not in identify_fields]
    require(missing_from_identify == ["attemptId", "stage", "systemId", "cropSha256", "cacheHit", "startedAt", "costUsd"],
            f"IdentifyCallRecord -> EvidenceCall missing list changed: {missing_from_identify}")
    require("fun S4VerificationOutcome.toPageLineOutcome(): PageLineOutcome = PageLineOutcome(\n    line = line,\n    calls = ledger.calls," in finalizer,
            "toPageLineOutcome no longer maps only ledger.calls")
    require("val calls: List<EvidenceCall>" in s4_types and "data class S4AuditLedger(" in s4_types,
            "S4 ledger calls changed")

    # ---- P0 capture types stay unimplemented; current docs/contracts unchanged. ----
    capture_hits = files_matching(all_kt, r"\bS5CapturedPage\b|\bS5CapturedLine\b")
    require(capture_hits == [], f"capture proposal unexpectedly implemented: {capture_hits}")
    for stage in WORK_STAGES:
        require(stage in doc, f"design omits stage {stage}")
    for gap in GAP_CODES:
        require(gap in doc, f"design omits gap {gap}")
    require("第一处可落地的真实生产者边界是 S1 真实页输出" in doc and "P0 最终页捕获点不变" in doc,
            "design first boundary/final capture conclusion changed")
    require("未改/新增 KMP、CLI、契约、规则、模型、存储或产品代码" in doc, "design scope statement changed")

    report = {
        "audit": "v73-s5-real-producer-wiring",
        "date": "2026-12-22",
        "status": "read_only_wiring_design_not_implemented",
        "anchored_files": {rel: digest(rel) for rel in EXPECTED_UNCHANGED},
        "first_implementable_producer_boundary": "W-A: real decoded page -> S1 manifest + canonical manifestJson + crops/cropPngs",
        "final_page_capture_boundary": "after per-system final LineResult and complete S4VerificationOutcome, before proofreading Score/MusicXML",
        "work_stages": WORK_STAGES,
        "design_gaps": GAP_CODES,
        "inventory": {
            "real_app_chain": ["decode", "PagePreprocessor.prepare (legacy)", "LlmRecognitionEngine", "LlmOmrAdapter", "proofreading Score"],
            "decoded_page_fields": decoded_fields,
            "page_inspection_fields": inspection_fields,
            "preprocess_outcome_fields": constructor_fields(services, "PreprocessOutcome"),
            "legacy_model_request_fields": old_request,
            "legacy_model_response_fields": old_response,
            "new_model_request_fields": new_request,
            "new_model_response_fields": new_response,
            "evidence_call_fields": evidence_call_fields,
            "identify_call_record_fields": identify_fields,
            "identify_to_evidence_missing_direct_fields": missing_from_identify,
            "production_recognition_model_transport_implementations": old_impls,
            "production_agent_system_recognizer_construction_sites": agent_sites,
            "production_validation_context_construction_sites": context_builder_sites,
            "production_s4_reviewer_implementers": reviewer_impls,
            "s4_reviewer_lambda_test_files_count": len(reviewer_lambdas),
            "production_manifest_encoder_callsites": encoder_callsites,
            "production_s1_construction_sites": s1_prod,
            "app_new_chain_reference_hits": app_new_chain_hits,
            "s5_capture_proposal_hits": capture_hits,
        },
        "invariants": {
            "legacy_path_still_only_product_recognition": True,
            "s1_can_return_manifest_crops_pngs_without_model": True,
            "s1_original_bytes_defaults_to_canonical_gray_png": True,
            "s1_render_dpi_falls_back_to_config_target_not_measured_source_dpi": True,
            "manifest_json_encoder_only_in_cli": True,
            "old_transport_cannot_carry_tool_messages_or_tool_calls": True,
            "new_transport_has_no_production_implementation": True,
            "agent_s2_has_no_production_construction_site": True,
            "pitch_prompt_is_explicitly_milestone_only_with_placeholders": True,
            "s4_internally_calls_shared_s3_validate_line": True,
            "no_production_validation_context_builder": True,
            "only_s4_reviewer_implementer_is_delegate_cache_decorator": True,
            "page_line_outcome_takes_only_s4_ledger_calls": True,
            "s2_identify_calls_not_in_page_evidence": True,
            "p0_capture_types_not_implemented": True,
        },
        "test_execution": {"gradle_runs": 0, "new_kmp_tests": 0, "new_audit_script_is_source_read_only": True},
        "boundary": "read-only wiring design; no code/contract/model/product change; no real recognition or page/Score/evidence accepted",
    }
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))


if __name__ == "__main__":
    main()
