#!/usr/bin/env python3
"""Read-only v72 audit: real LLM page path vs the S5 P0 page-capture boundary proposal."""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

# The report, proposal and evidence are documentation only. These 24 source/contract
# files are the audited inputs; pinning their bytes makes accidental drift visible.
EXPECTED_UNCHANGED = {
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt": "cf4f39791515ae8d62a5c8bd910c4015e0486480ba964a4264066a2636fd80fd",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt": "caa9bf5acf4bdb218fb4286f5f449764634e9e00a5df7fe0379f3973e846d593",
    "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Preprocess.kt": "deab770df0db66e47fe7569e70e2831bc023f554d50281b79e0c5c9028fc2870",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt": "373f498b667b13f0bf7dc0f3228df245ba330e3c39ab08fb6386698d004f4c3e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt": "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt": "88812c6d7f61bf853fbb6997cb9cc4b154a4076f34703dabf4db69a1111754ad",
    "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlParser.kt": "858713a78bb431c6c5fb591291b3362c866e8a18081f062021a60cb2ba577c17",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt": "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/LineResultParser.kt": "589925b87c2b245eaa2e7212daae3ee8e14e727c6e80c3b43d3bc8d5e6b77241",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/S1PagePreprocessor.kt": "8155422e1dda04ff26dc1a41a9d10e15f2363e5080d40d031417a4cb0f656381",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt": "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt": "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt": "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt": "803f3e8af915bd7f930d8785921d2bb713c2239ea4d3c40829fb72237d4e3457",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt": "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5SnapshotBinding.kt": "58538a02ee9da786151ab5175a0ccfca434072cee2ecc9bf615a4ca99901b548",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5PageSemantics.kt": "1a3b41b2bd11a5d02f907faef041878fb7d0e90769f9cf84946b1a213cb4d7ab",
    "tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/Main.kt": "8f8fef0e695abd9441f76b75ebf25858de6727c5bfd6dc541e22cd3a93f94e1d",
    "contracts/schema/score.schema.json": "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
    "contracts/recognition/schema/line-result.schema.json": "cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101",
    "contracts/recognition/schema/line-result-1.1.schema.json": "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e",
    "contracts/recognition/schema/page-manifest.schema.json": "f52c69fee0ac78bf2753246b118dec6fc6414eb08700b1ec855fdd8a10c71722",
    "contracts/recognition/schema/page-result.schema.json": "d68303888e16039a2e1951ab3b464841f75e56ec0ef034963dd922d2c52666d0",
    "contracts/recognition/schema/page-evidence-bundle.schema.json": "2a57e00e2bf52dc9a3e87ac72bf36cf1d97d7c7d8eef5ffd2680456bc80ef158",
}

ENGINE = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt"
TYPES = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt"
PREPROCESS = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Preprocess.kt"
RUNTIME = "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt"
PROOFREADING = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt"
ADAPTER = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt"
CONTRACTS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt"
S4_TYPES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt"
S1 = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/S1PagePreprocessor.kt"
SERVICES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt"
PAGE_MODELS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt"
FINALIZER = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt"
MANIFEST_JSON = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt"
LINE_PARSER = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/LineResultParser.kt"
S5_PAGE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5PageSemantics.kt"
CLI_MAIN = "tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/Main.kt"
DOC = "docs/recognition-v2.1/V21-203-S5-CAPTURE-BOUNDARY-v72.md"

GAP_CODES = [f"P0-G{i:02d}" for i in range(1, 14)]
REAL_PATH_MARKERS = [
    "S1PagePreprocessor", "PageManifest", "LineResult", "S4VerificationOutcome",
    "RecognitionPageFinalizer", "S5SnapshotBinding",
]
CAPTURE_MARKERS = ["S5CapturedPage", "S5CapturedLine", "captureId"]
TRACE_TO_EVIDENCE_UNMAPPED = [
    "attemptId", "systemId", "cropSha256", "modelVersion", "promptVersion", "promptHash",
    "paramsHash", "cacheKey", "cacheHit", "startedAt", "costUsd", "rawResponseSha256",
]


def text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def digest(rel: str) -> str:
    return hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v72 audit failed: " + message)


def constructor_fields(source: str, name: str) -> list[str]:
    start = source.index("data class " + name + "(")
    match = re.search(r"^\s*\)", source[start:], re.MULTILINE)
    require(match is not None, f"unterminated constructor: {name}")
    return re.findall(r"^\s*val\s+(\w+)\s*:", source[start:start + match.start()], re.MULTILINE)


def main() -> None:
    for rel, expected in EXPECTED_UNCHANGED.items():
        require(digest(rel) == expected, f"SHA-256 changed: {rel}")

    engine = text(ENGINE)
    types = text(TYPES)
    preprocess = text(PREPROCESS)
    runtime = text(RUNTIME)
    proofreading = text(PROOFREADING)
    adapter = text(ADAPTER)
    contracts = text(CONTRACTS)
    services = text(SERVICES)
    page_models = text(PAGE_MODELS)
    finalizer = text(FINALIZER)
    s4_types = text(S4_TYPES)
    s1 = text(S1)
    line_parser = text(LINE_PARSER)
    s5_page = text(S5_PAGE)
    cli_main = text(CLI_MAIN)
    manifest_json = text(MANIFEST_JSON)

    fields = {
        "DraftEvent": constructor_fields(types, "DraftEvent"),
        "DraftMeasure": constructor_fields(types, "DraftMeasure"),
        "DraftChange": constructor_fields(types, "DraftChange"),
        "ModelCallTrace": constructor_fields(engine, "ModelCallTrace"),
        "RecognitionOutcome": constructor_fields(engine, "RecognitionOutcome"),
        "RecognitionSnapshot": constructor_fields(engine, "RecognitionSnapshot"),
        "EvidenceCall": constructor_fields(contracts, "EvidenceCall"),
        "PageLineOutcome": constructor_fields(page_models, "PageLineOutcome"),
        "PageFinalizationRequest": constructor_fields(page_models, "PageFinalizationRequest"),
        "S4VerificationOutcome": constructor_fields(s4_types, "S4VerificationOutcome"),
        "PreprocessOutcome": constructor_fields(services, "PreprocessOutcome"),
    }
    expected = {
        "DraftEvent": ["voice", "staff", "onset", "duration", "rest", "step", "alter", "octave", "grace",
                       "notehead", "tieStart", "tieStop", "slurStart", "slurStop", "tupletActual",
                       "tupletNormal", "tremoloStrokes", "tremoloType"],
        "DraftMeasure": ["number", "attributes", "events", "bbox"],
        "DraftChange": ["measure", "location", "before", "after", "evidence", "cropId"],
        "ModelCallTrace": ["stage", "round", "systemIndex", "label", "effort", "model", "requestSystem",
                           "requestUser", "imageIds", "responseText", "thinking", "usage", "latencyMs",
                           "requestId", "stopReason", "parsed", "error"],
        "RecognitionOutcome": ["status", "message", "initialAttributes", "measures", "uncertainties",
                               "validation", "musicXml", "changes", "traces", "snapshots"],
        "RecognitionSnapshot": ["stage", "round", "measures", "initialAttributes", "uncertainties",
                                "validation", "provisionalXml"],
        "EvidenceCall": ["attemptId", "stage", "systemId", "cropSha256", "modelId", "modelVersion",
                         "promptVersion", "promptHash", "reasoningEffort", "paramsHash", "cacheKey",
                         "cacheHit", "startedAt", "latencyMs", "tokenIn", "tokenOut", "costUsd",
                         "rawResponseSha256", "stopReason", "error"],
        "PageLineOutcome": ["line", "calls", "violations", "corrections", "pendingList"],
        "PageFinalizationRequest": ["manifest", "manifestJson", "outcomes", "cachePolicyVersion",
                                    "pageWallMs", "stageTimings"],
        "S4VerificationOutcome": ["manifest", "line", "carry", "violations", "pendingList", "ledger",
                                  "initialRedPoints", "budgetExhausted"],
        "PreprocessOutcome": ["manifest", "crops", "cropPngs"],
    }
    require(fields == expected, f"field inventory changed: {fields}")
    require(len(fields["RecognitionOutcome"]) == 10, "RecognitionOutcome must have 10 fields")
    require(len(fields["DraftMeasure"]) == 4, "DraftMeasure must have 4 fields")
    require(len(fields["DraftEvent"]) == 18, "DraftEvent must have 18 fields")
    require(len(fields["ModelCallTrace"]) == 17, "ModelCallTrace must have 17 fields")
    require(len(fields["EvidenceCall"]) == 20, "EvidenceCall must have 20 fields")

    # Real path: core/llmomr plus the three app call-chain files.
    real_path_files = sorted((ROOT / "core/llmomr/src/commonMain/kotlin").rglob("*.kt")) + [
        ROOT / rel for rel in (RUNTIME, PROOFREADING, ADAPTER)
    ]
    marker_hits = {marker: [] for marker in REAL_PATH_MARKERS + CAPTURE_MARKERS}
    for path in real_path_files:
        body = path.read_text(encoding="utf-8")
        for marker in marker_hits:
            if marker in body:
                marker_hits[marker].append(str(path.relative_to(ROOT)))
    for marker, hits in marker_hits.items():
        require(not hits, f"unexpected real-path occurrence of {marker}: {hits}")

    # P0-G01: proposed capture types do not exist anywhere in product/CLI/recognition source.
    capture_hits = []
    for base in ("core", "ios/app/src", "android", "ohos", "tools"):
        directory = ROOT / base
        if not directory.exists():
            continue
        for path in directory.rglob("*.kt"):
            body = path.read_text(encoding="utf-8")
            for marker in ("S5CapturedPage", "S5CapturedLine"):
                if marker in body:
                    capture_hits.append({"marker": marker, "file": str(path.relative_to(ROOT))})
    require(not capture_hits, f"capture proposal unexpectedly implemented: {capture_hits}")

    # P0-G02/G03/G04/G05: actual preprocessing and page identity sequence.
    require("val prepared = PagePreprocessor.prepare(gray)" in runtime, "LLM runtime preprocess call changed")
    require("fun prepare(raw: GrayImage): PreparedGrayPage" in preprocess, "legacy preprocess entry changed")
    require("data class PreparedGrayPage(" in preprocess and "derivedSha256" in preprocess,
            "PreparedGrayPage fields changed")
    require("return PreparedGrayPage(raw.width, raw.height, angle, bbox, clean, systems)" in preprocess,
            "legacy prepare now supplies derived hashes")
    recognize_sig = re.search(r"(?:internal |private )?suspend fun recognizeWithLlm\((.*?)\): RecognitionOutcome \{",
                              runtime, re.DOTALL)
    require(recognize_sig is not None, "recognizeWithLlm signature not found")
    require("pageIndex" not in recognize_sig.group(1), "recognizeWithLlm now accepts pageIndex")
    require("PageRecognitionInput(title, 0, firstMeasure, initialAttributes, systems, AppEvidenceCropper(prepared))" in runtime,
            "engine input no longer hard-codes page 0")
    call_pos = proofreading.index("val outcome = com.guitarscore.app.llm.recognizeWithLlm(")
    raster_pos = proofreading.index('page_id = "${file.name}#p${pageIndex + 1}"')
    sha_pos = proofreading.index("val assetSha = sha256Hex(file.bytes)")
    require(call_pos < raster_pos < sha_pos, "page identity/hash is no longer after recognition")
    require('page_id = "${file.name}#p${pageIndex + 1}"' in proofreading, "real page id convention changed")
    require("val assetSha = sha256Hex(file.bytes)" in proofreading, "real asset hash input changed")
    require('val pageId = "p" + pageIndex.toString().padStart(3, \'0\')' in s1,
            "S1 pNNN page id convention changed")
    require('val full = ModelImage("s${pad}-full"' in runtime and
            'ModelImage("s${pad}-left"' in runtime and 'ModelImage("s${pad}-right"' in runtime,
            "legacy model image ids changed")
    require("PageCanonical.SYSTEM_ID.matches(systemId)" in manifest_json,
            "manifest system id check missing")
    require('pageId = PageJsonRead.stringField(root, "page_id", "$")' in manifest_json and
            'PAGE_ID.matches(pageId)' in manifest_json, "manifest page id check missing")

    # P0-G06/G07/G08/G09: flattened drafts versus final page/verification objects.
    require("private var systemRanges: LinkedHashMap<Int, IntRange>" in engine,
            "engine-private systemRanges changed")
    require("systemRanges" not in fields["RecognitionOutcome"], "outcome unexpectedly exposes systemRanges")
    for absent in ("id", "bbox", "confidence", "observations"):
        require(absent not in fields["DraftEvent"], f"DraftEvent unexpectedly has {absent}")
    for absent in ("line", "systemId", "cropSha256", "schemaVersion", "coordinateSpace", "systemRanges"):
        require(absent not in fields["RecognitionOutcome"], f"outcome unexpectedly has {absent}")
    require("val validation: ValidationReport" in engine and "val changes: List<DraftChange>" in engine,
            "outcome no longer uses internal ValidationReport/DraftChange")
    require("ledger" not in fields["RecognitionOutcome"], "outcome unexpectedly exposes S4 ledger")

    # P0-G10: adapter presentation values, not measured page-finalizer evidence.
    require("confidence = 1.0" in adapter, "adapter confidence placeholder changed")
    require("quality = PageQuality(1.0, emptyList())" in adapter, "adapter quality placeholder changed")
    require("elapsed_ms = elapsedMs" in adapter, "adapter elapsed_ms mapping changed")
    require("fun toProofreadingPage(" in adapter, "adapter entry changed")
    for absent in ("RecognitionPageFinalizer", "cachePolicyVersion", "stageTimings"):
        require(absent not in adapter, f"adapter unexpectedly contains {absent}")
    require("S4VerificationOutcome" not in adapter and "S4VerificationOutcome" not in runtime,
            "real path unexpectedly builds S4 outcome")

    # P0-G11: list trace fields that cannot be copied from a ModelCallTrace.
    for missing in TRACE_TO_EVIDENCE_UNMAPPED:
        require(missing in fields["EvidenceCall"], f"unmapped list references absent EvidenceCall field {missing}")
        require(missing not in fields["ModelCallTrace"], f"{missing} now exists in ModelCallTrace")
    require("traces" in fields["RecognitionOutcome"] and "calls" not in fields["RecognitionOutcome"],
            "outcome traces/calls distinction changed")
    require("val calls: List<EvidenceCall>" in s4_types,
            "S4 ledger no longer owns the frozen EvidenceCall list")
    # P0-G12: raw manifest JSON is encoded only by the CLI tool, not the real path or S1 outcome.
    require("manifestJson" not in fields["PreprocessOutcome"], "PreprocessOutcome now carries raw manifestJson")
    for base in ("core/llmomr/src", "ios/app/src"):
        for path in (ROOT / base).rglob("*.kt"):
            require("ManifestJson.encode" not in path.read_text(encoding="utf-8"),
                    f"real path unexpectedly encodes manifest JSON: {path.relative_to(ROOT)}")
    require("object ManifestJson" in cli_main and "fun encode(m: PageManifest): String" in cli_main,
            "CLI-only ManifestJson encoder changed")
    encoder_callsites = []
    for base in ("core", "ios/app/src", "android", "ohos", "tools"):
        directory = ROOT / base
        if not directory.exists():
            continue
        for path in directory.rglob("*.kt"):
            if "/src/test/" in path.as_posix():
                continue
            if "ManifestJson.encode" in path.read_text(encoding="utf-8"):
                encoder_callsites.append(str(path.relative_to(ROOT)))
    require(encoder_callsites == [CLI_MAIN], f"ManifestJson.encode production callsites changed: {encoder_callsites}")
    require("PageManifestJson.parse(request.manifestJson)" in finalizer,
            "finalizer no longer strictly parses raw manifestJson")
    require("if (manifest != request.manifest)" in finalizer,
            "finalizer no longer compares typed manifest with parsed raw JSON")

    # P0-G13: parser map loses duplicate event ids; S5 rejects duplicates later.
    require("val eventKinds = measures.flatMap { it.events }.associate { it.id to it.kind }" in line_parser,
            "LineResultParser duplicate-erasing map changed")
    require('reject("duplicate_local_event_id"' in s5_page,
            "S5 duplicate local event id rejection missing")

    doc = text(DOC)
    for gap in GAP_CODES:
        require(gap in doc, f"proposal/report omits gap {gap}")

    report = {
        "audit": "v72-s5-page-capture-boundary",
        "date": "2026-12-22",
        "status": "read_only_spec_and_audit_not_implemented",
        "anchored_files": {rel: digest(rel) for rel in EXPECTED_UNCHANGED},
        "field_counts": {name: len(values) for name, values in fields.items()},
        "api_fields": fields,
        "gaps": GAP_CODES,
        "trace_to_evidence_call": {
            "listed_fields_without_direct_trace_source": TRACE_TO_EVIDENCE_UNMAPPED,
            "completeness_claimed": False,
        },
        "invariants": {
            "real_path_uses_core_llmomr_page_preprocessor_not_s1": True,
            "real_path_does_not_pass_page_index_into_recognize_with_llm": True,
            "real_path_assigns_raster_page_after_recognition": True,
            "legacy_preprocess_supplies_no_derived_hashes": True,
            "outcome_systems_ranges_are_private_and_absent_in_dto": True,
            "draft_event_has_no_id_bbox_confidence_observations": True,
            "adapter_confidence_and_quality_are_placeholders": True,
            "real_path_has_no_capture_pipeline_type_markers": True,
            "proposed_capture_types_absent_in_kotlin_sources": True,
            "manifest_json_encoder_only_in_cli_tool": True,
            "finalizer_requires_raw_manifest_and_typed_equality": True,
            "line_result_parser_map_does_not_reject_duplicate_event_ids": True,
            "s5_page_semantics_rejects_duplicate_local_event_ids": True,
        },
        "real_path_marker_hits": marker_hits,
        "real_path_files_scanned": [str(path.relative_to(ROOT)) for path in real_path_files],
        "capture_proposal_hits": capture_hits,
        "doc_gap_codes_present": GAP_CODES,
        "test_execution": {"gradle_runs": 0, "new_kmp_tests": 0},
        "boundary": "read-only audit and in-memory proposal; no KMP/CLI/product/model/storage change, no real page capture or accepted page",
    }
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))


if __name__ == "__main__":
    main()
