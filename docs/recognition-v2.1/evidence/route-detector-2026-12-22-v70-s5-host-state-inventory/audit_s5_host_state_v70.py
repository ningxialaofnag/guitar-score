#!/usr/bin/env python3
"""Read-only v70 audit: which v69 host inputs the real product/recognition states can provide."""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

LLM_ENGINE = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt"
MODEL_TYPES = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt"
EMITTER = "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/MusicXmlEmitter.kt"
ADAPTER = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt"
PROOFREADING = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt"
PAGE_INPUT = "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/PageRecognition.kt"
USER_LIBRARY = "ios/app/src/commonMain/kotlin/com/guitarscore/app/UserLibrary.kt"
BOOK_PERSISTENCE = "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookPersistence.kt"
BOOK_MERGER = "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookMerger.kt"
APP = "ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt"
PARSER = "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlParser.kt"
EXPORTER = "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlExporter.kt"
MODEL_CONTRACT = "contracts/idl/Model.kt"
SCORE_SCHEMA = "contracts/schema/score.schema.json"
COMPOSITION = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateComposition.kt"
PRODUCT_ADAPTER = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapter.kt"
PROJECTION = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamProjection.kt"
SUPPLEMENTS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamSupplements.kt"
CONTEXT = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreContext.kt"
CANDIDATE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreAssembly.kt"
PAGE_MODELS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt"
PAGE_BUNDLE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageEvidenceBundle.kt"
V69_REPORT = "docs/recognition-v2.1/V21-203-S5-PRODUCT-CANDIDATE-v69.md"
V69_AUDIT = "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v69-s5-product-candidate-composition/s5-product-candidate-v69-audit.json"
V69_SCRIPT = "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v69-s5-product-candidate-composition/audit_s5_product_candidate_v69.py"
DEFECTS = "docs/DEFECTS.md"

EXPECTED_HASHES = {
    COMPOSITION: "e88e54511f1ebd7b9caefb7ebbd586569a002ad93ad980e51bbbbb8739e527a4",
    PRODUCT_ADAPTER: "107256f04ba73c1192941b3508389172d7832561b407022d4ad4a8a866171fde",
    PROJECTION: "1867c8b72de5c2fd122b6e2123cf6ac4d675c0f33481033055ff1ac4614c40f9",
    SUPPLEMENTS: "37d40b0361976c05f18a33541906f81e28173ea8d901b6be03afd44ac7ab79c4",
    CONTEXT: "9670347fa3e9734fda321ccdc63fe182c8dea715c27faf6652ba9ccfcdc2289b",
    CANDIDATE: "a30d9fce31e8ae472b8a8888e4c4302f998525d1941b445f4339891186f85a8e",
    PAGE_MODELS: "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    PAGE_BUNDLE: "d8f9931bde051a79e5dee3ee95db1d077855c50d59e6cbbf1a91a85bfdfa464e",
    LLM_ENGINE: "cf4f39791515ae8d62a5c8bd910c4015e0486480ba964a4264066a2636fd80fd",
    MODEL_TYPES: "caa9bf5acf4bdb218fb4286f5f449764634e9e00a5df7fe0379f3973e846d593",
    EMITTER: "5aa23f3f072adb0966cf7bc516016a87c6f185cf8032050bec6fce96106d6926",
    PARSER: "858713a78bb431c6c5fb591291b3362c866e8a18081f062021a60cb2ba577c17",
    EXPORTER: "661e8da49730ae4e6e01bcf0a232a4094376fb8567e3372435a878243863c486",
    ADAPTER: "88812c6d7f61bf853fbb6997cb9cc4b154a4076f34703dabf4db69a1111754ad",
    PROOFREADING: "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    PAGE_INPUT: "42ff178fab3278cdcecfc18fe7aa62630cc5bb9f9262a147eb22a2f355c0ec1d",
    USER_LIBRARY: "d5272ca039194b2132cda0586bda397f25faa7bb7f6934b410043f8e71b3bd3e",
    BOOK_PERSISTENCE: "7898ab94f7835302ab14bfbe1fb25b62544144c2f0bd007406666b69268af7f8",
    BOOK_MERGER: "35c83c8b9e06f36a516a5f93dcaaca93d981511ea27344577d341285bb352548",
    APP: "a530458053f56dd86ac5e7bacc16a911a8290f2366c51b2b0d4b3c5eda87c60f",
    MODEL_CONTRACT: "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
    SCORE_SCHEMA: "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
}

INPUT_HASHES = {
    V69_REPORT: "2c9175ee5f3759553f4a852c15b630f34ae850a538973f3aa7e9f3cc0d43e7a3",
    V69_AUDIT: "c228805721533e8fd12f1779cd27ba74b8e5fc441bce1bdd2aa857d20c3757d5",
    V69_SCRIPT: "e6c0767def70356187fcc6bd88fc20ac9dc6b5c8c6647fc86e094c8f94daf8d4",
}


def content(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def sha(rel: str) -> str:
    return hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v70 audit failed: " + message)


def constructor_fields(rel: str, marker: str) -> list[str]:
    source = content(rel)
    start = source.index(marker)
    end = source.index("\n)", start)
    return re.findall(r"^\s*val\s+(\w+)\s*:", source[start:end], re.MULTILINE)


def anchor_map(spec: dict[str, list[str]]) -> dict[str, list[dict[str, object]]]:
    result: dict[str, list[dict[str, object]]] = {}
    for rel, needles in spec.items():
        source_lines = content(rel).splitlines()
        result[rel] = []
        for needle in needles:
            hits = [i + 1 for i, line in enumerate(source_lines) if needle in line]
            require(bool(hits), f"missing anchor: {rel}: {needle}")
            result[rel].append({"needle": needle, "lines": hits[:10]})
    return result


ANCHORS = {
    LLM_ENGINE: [
        "data class RecognitionOutcome(",
        "val musicXml: String?,",
        "if (!changed && validation.passed && uncertainties.isEmpty())",
        "pageInitialAttributes, measures, emptyList(), validation, xml, changes.toList(), traces.toList(), snapshots.toList()",
    ],
    MODEL_TYPES: [
        "data class DraftMeasure(",
        "data class DraftEvent(",
        "val voice: String,",
    ],
    EMITTER: [
        "fun emit(",
        "<part-name>Guitar</part-name>",
        "if (e.tieStart) sb.append(",
    ],
    ADAPTER: [
        "fun toProofreadingPage(",
        "val parsed = MusicXmlScoreParser().parse",
        "provenance = SourceProvenance.OMR",
        "raw_assets = listOf(RawAsset(",
        "sha256 = rawAssetSha256",
        "width_px = width, height_px = height",
        "confidence = 1.0",
        "quality = PageQuality(1.0, emptyList())",
        "return RecognitionProofreadingPage(page = result)",
    ],
    PROOFREADING: [
        "class ProofreadingModel(",
        "val score: Score get() = proof.page.score",
        "fun withScore(newScore: Score): ProofreadingModel",
        "class QueuedProofreading(",
        "fun ProofreadingModel.withoutDecoded(): QueuedProofreading",
        "suspend fun recognizePickedFile(",
        "val assetSha = sha256Hex(file.bytes)",
        "val proof = LlmOmrAdapter.toProofreadingPage(",
        "rawAssetSha256 = assetSha",
    ],
    PAGE_INPUT: [
        "class PickedRecognitionFile(",
        "val bytes: ByteArray,",
        "expect fun decodeRecognitionPage(bytes: ByteArray, name: String, pageIndex: Int): DecodedPageImage",
    ],
    USER_LIBRARY: [
        "fun writeRecognitionPage(originalId: String, pageIndex: Int, score: Score): Boolean",
        "val bytes = MusicXmlWriter.write(score.copy(score_id = id)).encodeToByteArray()",
        "fun readRecognitionPage(originalId: String, pageIndex: Int): Score?",
        "return runCatching { parse(bytes) }.getOrNull()",
    ],
    BOOK_PERSISTENCE: [
        "library.readRecognitionPage(originalId, page)",
        "val merged: Score = OmrBookMerger.merge(",
        "library.importScore(MusicXmlWriter.write(published).encodeToByteArray())",
    ],
    BOOK_MERGER: [
        "fun merge(originalId: String, pages: List<Score>, title: String? = null): Score?",
        "score_revision = maxOf(1L, first.score_revision)",
        "raw_assets = pages.flatMap { it.source.raw_assets }",
        "revision_history = pages.flatMap { it.revision_history }",
    ],
    APP: [
        "suspend fun runQueueJob(job: RecognitionJob<QueuedProofreading>)",
        "val model = recognizePickedFile(",
        "library.writeRecognitionPage(originalId, job.pageIndex, model.score)",
        "finalizeBookIfComplete(originalId)",
        "library.writeRecognitionPage(",
        "savedModel.score,",
        "finalizeBookIfComplete(",
        "rebuild = true,",
    ],
    PARSER: [
        "provenance = SourceProvenance.IMPORT",
        "type = SourceType.MUSICXML",
        "source_file_ref = null",
        "raw_assets = emptyList()",
        "revision_history = emptyList()",
        "val scoreId = misc[\"guitarscore.score_id\"] ?: (\"mx-\" + Sha256.hexDigest(bytes).take(32))",
    ],
    EXPORTER: [
        "writeMiscField(\"guitarscore.score_id\", score.score_id)",
        "writeMiscField(\"guitarscore.score_revision\", score.score_revision.toString())",
        "writeMiscField(\"guitarscore.capo\", score.capo.toString())",
        "writeMiscField(\"guitarscore.tuning_id\", score.tuning.tuning_id)",
    ],
    COMPOSITION: [
        "fun assemble(",
        "val adaptation = S5ProductContextAdapter.adapt(score, contextEvidence)",
        "val upstream = S5UpstreamCandidateEntry.assemble(context, verifiedPages, supplements)",
    ],
    PRODUCT_ADAPTER: [
        "enum class S5ProductStateScope",
        "WHOLE_SCORE,",
        "data class S5ProductContextEvidence(",
        "enum class S5ProductEmptyCollection(val field: String)",
    ],
    PROJECTION: [
        "object S5UpstreamProjection",
        "List<PageBundleVerificationResult.Verified>?",
        "val CONTEXT_NOT_ESTABLISHED: List<String>",
    ],
    SUPPLEMENTS: [
        "data class S5UpstreamSupplements(",
        "object S5UpstreamCandidateEntry",
    ],
    CONTEXT: [
        "data class S5ScoreAssemblyContext(",
        "val emptyAttestation: String? = null,",
    ],
    CANDIDATE: [
        "data class S5ScoreEvidence(",
        "data class S5ScoreCandidateResult(",
    ],
    PAGE_MODELS: [
        "data class RecognitionPageResult(",
        "data class PageFinalizationRequest(",
        "sealed interface PageFinalizationOutcome",
        "sealed interface PageBundleVerificationResult",
        "data class Verified(",
    ],
    PAGE_BUNDLE: [
        "object RecognitionPageEvidenceBundleBuilder",
    ],
    MODEL_CONTRACT: [
        "data class OmrPageResult(",
        "data class RawAsset(",
    ],
}


def main() -> None:
    require(ROOT.name == "guitar-score", "run from the guitar-score workspace")

    anchors = anchor_map(ANCHORS)

    # 1. The model-loop result is draft/line-output material, not a verified page or Score.
    outcome_fields = constructor_fields(LLM_ENGINE, "data class RecognitionOutcome(")
    require(
        outcome_fields == [
            "status", "message", "initialAttributes", "measures", "uncertainties",
            "validation", "musicXml", "changes", "traces", "snapshots",
        ],
        "RecognitionOutcome field inventory changed",
    )
    outcome_source = content(LLM_ENGINE)
    require("RecognitionPageResult" not in outcome_source, "RecognitionOutcome must not carry a page result")
    require("RecognitionEvidence" not in outcome_source, "RecognitionOutcome must not carry page evidence")
    require("PageManifest" not in outcome_source, "RecognitionOutcome must not carry a page manifest")
    require("LineResult" not in outcome_source, "RecognitionOutcome must not carry a LineResult")
    require("PageBundleVerificationResult" not in outcome_source, "RecognitionOutcome must not carry verified pages")
    draft_measure_fields = constructor_fields(MODEL_TYPES, "data class DraftMeasure(")
    draft_event_fields = constructor_fields(MODEL_TYPES, "data class DraftEvent(")
    require(draft_measure_fields == ["number", "attributes", "events", "bbox"], "DraftMeasure fields changed")
    require("id" not in draft_event_fields and "note_id" not in draft_event_fields, "DraftEvent unexpectedly has a stable id")
    require("accidental" not in draft_event_fields and "dots" not in draft_event_fields, "DraftEvent unexpectedly has printed semantics")
    require("reviewStatus" not in draft_event_fields and "fingerLeft" not in draft_event_fields, "DraftEvent unexpectedly has review/fingering semantics")

    # 2. The page proofreading object has one page Score and OmrPageResult, not the verified page handoff.
    proof_fields = constructor_fields(PROOFREADING, "class ProofreadingModel(")
    queued_fields = constructor_fields(PROOFREADING, "class QueuedProofreading(")
    require(proof_fields == [
        "file", "pageIndex", "pageCount", "decoded", "proof", "issues", "elapsedMs", "quality", "autoRepair",
    ], "ProofreadingModel field inventory changed")
    require(queued_fields == [
        "file", "pageIndex", "pageCount", "proof", "issues", "elapsedMs", "quality", "autoRepair",
    ], "QueuedProofreading field inventory changed")
    proof_source = content(PROOFREADING)
    require("val score: Score get() = proof.page.score" in proof_source, "page score accessor missing")
    require("class QueuedProofreading(" in proof_source, "queue type missing")
    require("PageBundleVerificationResult" not in proof_source, "proofreading unexpectedly references verified page bundles")
    require("RecognitionPageResult" not in proof_source, "proofreading unexpectedly builds a page result")
    omr_page_fields = constructor_fields(MODEL_CONTRACT, "data class OmrPageResult(")
    require("recognized_notes" in omr_page_fields and "warnings" in omr_page_fields, "OmrPageResult shape changed")
    adapter_source = content(ADAPTER)
    require("val parsed = MusicXmlScoreParser().parse" in adapter_source, "real Score is parsed from model XML")
    require("confidence = 1.0" in adapter_source and "quality = PageQuality(1.0, emptyList())" in adapter_source,
            "hard-coded 1.0 page confidence/quality anchors missing")
    require("val outcome" in content(PROOFREADING), "recognition outcome is not retained by name in the function signature")
    require("RecognitionOutcome" not in "\n".join(proof_fields), "ProofreadingModel must not retain RecognitionOutcome")
    require("RecognitionOutcome" not in "\n".join(queued_fields), "QueuedProofreading must not retain RecognitionOutcome")

    # 3. Persistence is page MusicXML -> parser IMPORT, and book merge starts from that imported page.
    parser_source = content(PARSER)
    require(parser_source.count("provenance = SourceProvenance.IMPORT") == 1, "parser import provenance changed")
    require("raw_assets = emptyList()" in parser_source and "revision_history = emptyList()" in parser_source,
            "parser drop of source assets/history anchors missing")
    exporter_source = content(EXPORTER)
    require("raw_assets" not in exporter_source and "source_file_ref" not in exporter_source
            and "SourceProvenance" not in exporter_source,
            "exporter unexpectedly writes source provenance/raw assets")
    require("revision_history" not in exporter_source, "exporter unexpectedly writes revision history")
    library_source = content(USER_LIBRARY)
    require("MusicXmlWriter.write(score.copy(score_id = id))" in library_source, "page cache writer changed")
    require("return runCatching { parse(bytes) }.getOrNull()" in library_source, "page cache read parser changed")
    persistence_source = content(BOOK_PERSISTENCE)
    require(persistence_source.index("library.readRecognitionPage(originalId, page)") < persistence_source.index("OmrBookMerger.merge("),
            "book merge no longer reads page cache first")
    require("raw_assets = pages.flatMap { it.source.raw_assets }" in content(BOOK_MERGER),
            "book merger asset copy anchor changed")
    require("revision_history = pages.flatMap { it.revision_history }" in content(BOOK_MERGER),
            "book merger history copy anchor changed")

    # 4. The real LLM path's original-file digest is attached to each page's RawAsset.
    proof_source_lines = proof_source.splitlines()
    digest_lines = [i + 1 for i, line in enumerate(proof_source_lines) if "val assetSha = sha256Hex(file.bytes)" in line]
    require(len(digest_lines) == 1, "original-file digest anchor missing or duplicated")
    require("val bytes: ByteArray," in content(PAGE_INPUT), "raw selected bytes availability anchor missing")
    require("raw_assets = listOf(RawAsset(" in adapter_source, "RawAsset creation anchor missing")
    require("sha256 = rawAssetSha256" in adapter_source, "RawAsset uses passed digest")
    require("width_px = width, height_px = height" in adapter_source, "RawAsset uses decoded page dimensions")

    # 5. The S5 handoff has four inputs plus an explicit (currently absent) host snapshot binding.
    composition_source = content(COMPOSITION)
    require("score: Score?" in composition_source and "contextEvidence: S5ProductContextEvidence" in composition_source,
            "v69 score/context parameters changed")
    require("verifiedPages: List<PageBundleVerificationResult.Verified>?" in composition_source,
            "v69 verified-pages parameter changed")
    require("supplements: S5UpstreamSupplements?" in composition_source, "v69 supplements parameter changed")
    require("snapshot" not in composition_source.lower(), "v69 unexpectedly claims to enforce a snapshot binding")
    projection_source = content(PROJECTION)
    for token in (
        "data class S5UpstreamSupplements(",
        "val ties: List<S5TieEvidence>? = null",
        "val slurs: List<S5SlurEvidence>? = null",
        "val unresolvedItems: S5VerifiedList<S5UnresolvedEvidence>? = null",
    ):
        require(token in content(SUPPLEMENTS), f"v67 supplement token missing: {token}")
    require("val CONTEXT_NOT_ESTABLISHED: List<String>" in projection_source, "v66 context gap list missing")

    # 6. No product/CLI caller exists for the internal S5 entries or page finalizer/bundle.
    product_sources = list((ROOT / "ios/app/src/commonMain").rglob("*.kt"))
    cli_sources = list((ROOT / "tools/recognition-cli/src/main").rglob("*.kt"))
    entry_tokens = ("S5ProductCandidateEntry", "S5ProductContextAdapter", "S5UpstreamCandidateEntry")
    page_tokens = ("RecognitionPageFinalizer", "RecognitionPageEvidenceBundleBuilder")
    for file in product_sources + cli_sources:
        source = file.read_text(encoding="utf-8", errors="ignore")
        for token in entry_tokens:
            require(token not in source, f"unexpected product/CLI S5 caller: {file.relative_to(ROOT)}:{token}")
    for file in product_sources:
        source = file.read_text(encoding="utf-8", errors="ignore")
        for token in page_tokens:
            require(token not in source, f"unexpected product page-finalizer caller: {file.relative_to(ROOT)}:{token}")

    # 7. Baseline hashes and prior evidence must stay untouched.
    hashes = {rel: sha(rel) for rel in EXPECTED_HASHES}
    require(hashes == EXPECTED_HASHES, "an audited source or frozen contract changed")
    for rel, expected in INPUT_HASHES.items():
        require(sha(rel) == expected, f"v69 input changed: {rel}")

    # 8. This round registers D-094; it must be present in the ledger, not fixed in source.
    defects = content(DEFECTS)
    require("| D-094 |" in defects, "D-094 is not registered in docs/DEFECTS.md")
    require("rawAssetSha256" not in defects or "未修" in defects, "D-094 should remain unfixed")

    node_inventory = [
        {
            "id": "recognition_outcome_accepted",
            "where": "LlmRecognitionEngine.recognize -> RecognitionOutcome (before LlmOmrAdapter)",
            "lifetime": "transient return value; not retained by ProofreadingModel",
            "direct_values": [
                "status, message",
                "initialAttributes (DraftAttributes)",
                "measures: List<DraftMeasure> with per-measure bbox and DraftEvent list",
                "uncertainties (ACCEPTED branch passes emptyList())",
                "validation",
                "musicXml: String",
                "changes, traces, snapshots",
            ],
            "not_present": [
                "Score",
                "LineResult 1.0/1.1 per system",
                "PageManifest",
                "RecognitionPageResult",
                "RecognitionEvidence",
                "AcceptedPage",
                "PageBundleVerificationResult.Verified",
                "S4 outcome / corrections / pendingList / violations",
                "stable page/system event ids tied to a source line",
                "supplements",
            ],
            "v69_fit": "draft model-loop output only; cannot be one of the four v69 inputs",
        },
        {
            "id": "proofreading_model",
            "where": "recognizePickedFile -> ProofreadingModel / RecognitionProofreadingPage / OmrPageResult",
            "lifetime": "one in-memory proofreading page; decoded RGB/bitmap retained",
            "direct_values": [
                "page-level Score via proof.page.score (parsed from model MusicXML, mx-<hash>, revision from XML/default 1)",
                "proof.page: OmrPageResult with recognized_notes, warnings, quality, elapsed_ms, engine_version",
                "file, pageIndex, pageCount, decoded, issues, elapsedMs, quality, autoRepair",
                "in-memory Score.source overwritten to OMR/IMAGE with one ORIGINAL RawAsset",
            ],
            "not_present": [
                "whole-book stable Score and its identity/snapshot",
                "PageManifest, per-system LineResult, RecognitionPageResult, RecognitionEvidence",
                "PageBundleVerificationResult.Verified",
                "tuning-basis attestation, per-part written-to-sounding offsets",
                "nine empty-collection attestations",
                "supplements (measure duration, voice binding, event facts, tie/slur pairs, unresolved attestation)",
                "immutable snapshot binding",
            ],
            "v69_fit": "only a page scope; not the four inputs; recognized_notes confidence and page quality are hard-coded 1.0 placeholders, not evidence",
        },
        {
            "id": "queued_proofreading",
            "where": "ProofreadingModel.withoutDecoded -> QueuedProofreading in recognitionQueue",
            "lifetime": "in-memory job result for this process; lighter because decoded image is dropped",
            "direct_values": [
                "file, pageIndex, pageCount, proof, issues, elapsedMs, quality, autoRepair",
                "the same page-level Score and OmrPageResult as the proofreading model",
            ],
            "not_present": [
                "decoded image (intentionally dropped)",
                "whole-book snapshot",
                "verified page bundle or evidence",
                "everything listed as not_present under proofreading_model",
            ],
            "v69_fit": "one queue item is a page, not a whole-score candidate input",
        },
        {
            "id": "rqp_page_cache_read",
            "where": "UserLibrary.writeRecognitionPage -> rqp- MusicXML; UserLibrary.readRecognitionPage -> parse",
            "lifetime": "per-page file; survives restarts until page deletion",
            "direct_values": [
                "persisted page MusicXML",
                "read-back Score with score_id=rqp-<originalId>-<pageIndex>, saved revision/capo/tuning",
                "metrics such as measures/parts/events as reconstructed by MusicXmlParser",
            ],
            "not_present": [
                "OMR provenance: parser returns IMPORT/MUSICXML",
                "raw_assets: parser returns emptyList()",
                "revision_history: parser returns emptyList()",
                "page manifest/result/evidence/verified bundle",
                "whole-book scope or identity",
                "host attestations/supplements",
            ],
            "v69_fit": "cannot supply context.source evidence; v68/v69 fail closed (D-093). This is a cached page Score, not a Verified page",
        },
        {
            "id": "merged_book_ephemeral",
            "where": "rebuildRecognitionBookInLibrary -> OmrBookMerger.merge",
            "lifetime": "local only inside rebuildRecognitionBookInLibrary before MusicXML write",
            "direct_values": [
                "merged Score with score_id=mx-book-<originalId>, revision=max(1, first.revision)",
                "measures/voices/events rewritten with page offsets and prefixes",
                "source_file_ref=originalId; raw_assets concatenated from input pages",
                "all lists copied/merged from input pages",
            ],
            "not_present": [
                "input pages are already MusicXML read-back without OMR provenance/assets/history",
                "whole book's original per-page OMR source evidence",
                "verified page bundle list",
                "context attestations, supplements, snapshot token",
                "loss accounting for merge-time normalization/drops (not a verified source representation)",
            ],
            "v69_fit": "its inputs were already D-093-lossy; no admissible four-part handoff exists at this point",
        },
        {
            "id": "library_book_read",
            "where": "rebuildRecognitionBookInLibrary -> MusicXmlWriter.write -> UserLibrary.importScore -> parse",
            "lifetime": "persistent library book file; UI may override title/composer for display",
            "direct_values": [
                "parsed Score with stable mx-book-* id, revision, meta, measures and other Score fields",
                "entries()/readScore() display accessors (not source evidence)",
            ],
            "not_present": [
                "OMR provenance (becomes IMPORT/MUSICXML)",
                "raw_assets (empty) and original page asset evidence",
                "revision_history (empty)",
                "same-snapshot verified page bundles",
                "host context evidence/supplements",
            ],
            "v69_fit": "cannot be used to bypass D-093; fails the unchanged S5 Phase A source gates",
        },
    ]

    handoff = [
        {
            "input": "score (whole-book Score)",
            "needed_by_v69": "whole Score with OMR source and stable identity",
            "outcome": "absent (only musicXml + drafts)",
            "proofreading_model": "page Score only; no book snapshot",
            "rqp_read": "present only as IMPORT page cache; D-093",
            "book_read": "present as IMPORT book; D-093",
            "admissible_complete_supply": False,
        },
        {
            "input": "contextEvidence (S5ProductContextEvidence)",
            "needed_by_v69": "stateScope=WHOLE_SCORE, tuning basis, per-part offsets, nine empty attestations",
            "outcome": "absent",
            "proofreading_model": "absent",
            "rqp_read": "absent",
            "book_read": "absent",
            "admissible_complete_supply": False,
        },
        {
            "input": "verifiedPages (ordered PageBundleVerificationResult.Verified list)",
            "needed_by_v69": "same-snapshot verified page bundles from finalizer/bundle/verifier",
            "outcome": "absent (draft/XML only; no LineResult/manifest/evidence)",
            "proofreading_model": "absent (OmrPageResult is a proofreading display DTO, not Verified)",
            "rqp_read": "absent (MusicXML page Score, not Verified)",
            "book_read": "absent (merged book Score, not Verified pages)",
            "admissible_complete_supply": False,
        },
        {
            "input": "supplements (S5UpstreamSupplements)",
            "needed_by_v69": "explicit measure/event/tie/slur/unresolved evidence keyed to page addresses",
            "outcome": "partial draft facts exist but no stable event ids or page projection; cannot fill v67 addresses",
            "proofreading_model": "absent as independent evidence",
            "rqp_read": "absent as independent evidence",
            "book_read": "absent as independent evidence",
            "admissible_complete_supply": False,
        },
        {
            "input": "same-snapshot binding",
            "needed_by_v69": "one snapshot id binding whole Score ids/revisions to ordered page bundle identities",
            "outcome": "absent",
            "proofreading_model": "absent (ephemeral page; revision 1; no capture id)",
            "rqp_read": "absent (cache page id is rewritten; no immutable capture id)",
            "book_read": "absent (merge sets score id/revision without an immutable capture id)",
            "admissible_complete_supply": False,
        },
    ]

    context_summary = {
        "total_v68_context_fields": 18,
        "carried_directly_from_score": [
            "score_id", "score_revision", "meta", "source", "revision_history", "capo",
            "ticks_per_quarter", "parts", "playback_map", "slurs", "tempo_map",
            "key_signatures", "time_signatures", "rehearsal_marks", "unparsed_nodes", "harmonies",
        ],
        "host_only_not_in_score": ["tuning (basis)", "writtenToSoundingSemitonesByPart"],
        "empty_attestations_required": [
            "revision_history", "playback_map", "slurs", "tempo_map", "key_signatures",
            "time_signatures", "rehearsal_marks", "unparsed_nodes", "harmonies",
        ],
        "present_in_product_score_values": 16,
        "admissible_as_v69_context_in_current_product": 0,
        "why": (
            "16 structural values can be mapped by v68 only after the host supplies stateScope and the two "
            "explicit facts; all nine empty attestations are absent, and page cache/book read-back drops "
            "source provenance/assets/history (D-093). The page-level tuning value being the default is not "
            "a substitute for an explicit host basis."
        ),
    }

    supplement_coverage = {
        "measure_duration_quarters": "not present as an explicit verified measure fact; DraftMeasure has time attributes/bbox, not a verified S5 supplement",
        "measure_voice_bindings": "product Score has part_id/staff_index/voice_index, but those are target-model fields, not independent v67 evidence addressed from a verified page",
        "event_voice": "DraftEvent has voice/staff strings; no page-local event id/LineResult address; cannot fill v67 map directly",
        "event_accidental_display": "not in DraftEvent; LineResult 1.1 observations are separate evidence and are not in this product LLM path",
        "event_property_fields": "partial draft attributes (onset, duration, grace, ties/slur flags, tuplet, notehead, tremolo) exist; no chord/beam group ids, dotted-type facts, articulations/ornaments/techniques/dynamics/velocity/stem/fingering/reviewStatus",
        "ties": "DraftEvent has tie_start/tie_stop booleans only; no paired S5TieEvidence/group id/source event ids",
        "slurs": "DraftEvent has slur_start/slur_stop numbers only; no paired S5SlurEvidence or correspondence to the v66 page event ids",
        "unresolved_items": "RecognitionOutcome ACCEPTED has empty uncertainties, but page pending/violations evidence and host empty attestation are absent after conversion",
    }

    defect = {
        "id": "D-094",
        "status": "registered, not fixed",
        "summary": (
            "For a multi-page PDF, the in-memory OMR Score RawAsset uses the whole picked file's SHA-256 "
            "while claiming a page-level file_ref/asset_id and page width/height. "
            "S5 Phase A checks only shape, so this does not prove the digest identifies the page image."
        ),
        "source_anchors": {
            PROOFREADING: anchors[PROOFREADING],
            ADAPTER: anchors[ADAPTER],
            PAGE_INPUT: anchors[PAGE_INPUT],
        },
    }

    preconditions = [
        {
            "id": "P0",
            "requirement": "Capture real accepted per-system line results and page identity/source/preprocess facts at the recognition boundary before LlmOmrAdapter converts to Score.",
            "current_gap": "RecognitionOutcome has drafts/XML/traces only; product has no LineResult or PageManifest from the LLM path.",
            "owner_surface": "future product/S2-S4 wiring; no frozen contract change",
        },
        {
            "id": "P1",
            "requirement": "Feed those line outcomes through the existing page finalizer/bundle builder/independent verifier and retain the resulting Verified page bundles (four files plus root checked outside the bundle).",
            "current_gap": "proofreading/rqp/book states contain only OmrPageResult/Score/MusicXML; product has zero finalizer/bundle builder calls.",
            "owner_surface": "product host + existing pure-KMP page layer",
        },
        {
            "id": "P2",
            "requirement": "At one defined whole-book snapshot, assemble or load an in-memory whole Score plus its original OMR source/assets/revision history without a lossy MusicXML round-trip; otherwise preserve sidecar source evidence and reattach it explicitly.",
            "current_gap": "cache/book round-trip is IMPORT/MUSICXML with empty raw_assets/history (D-093); in-memory page Score is only one page and has page-level asset hash issue (D-094).",
            "owner_surface": "product host persistence/API; do not silently relabel IMPORT as OMR",
        },
        {
            "id": "P3",
            "requirement": "Have the host state each explicit S5 fact: WHOLE_SCORE scope, tuning basis from the verified printed score, per-part written-to-sounding semitone offsets, nine separate empty-collection attestations, and empty unresolved attestation where applicable.",
            "current_gap": "none of these host attestations exists in product state; Score defaults/empty lists are not attestations. Do not default -12/0/480 or clear unresolved.",
            "owner_surface": "host capture + v68 explicit evidence object",
        },
        {
            "id": "P4",
            "requirement": "Build explicit S5UpstreamSupplements from captured page/source facts keyed to projected page/system/measure/event addresses; conflicts and missing facts stay blocking.",
            "current_gap": "no verified page addresses exist; product Score fields are target-model output and would be circular source evidence; drafts lack stable ids and many fields.",
            "owner_surface": "pure-KMP adapter after P0/P1; no rewriting source facts",
        },
        {
            "id": "P5",
            "requirement": "Bind whole Score id/revision to ordered page bundle identities/manifest/result/evidence hashes with an immutable snapshot token, then call S5ProductCandidateEntry.assemble once and keep all failures as score=null.",
            "current_gap": "v69 takes explicit values but accepts no snapshot token and cannot prove same-snapshot identity; product has no snapshot id.",
            "owner_surface": "new pure-KMP guard/adapter possible first; host must supply token",
        },
    ]

    kmp_candidates = [
        {
            "id": "K-A",
            "name": "same-snapshot handoff binding guard",
            "why_first": "v69's composition explicitly says same-snapshot binding is a host obligation and its signature has no token; a pure KMP internal check can be added without product/contract changes and tested with synthetic Score + Verified pages.",
            "inputs": "explicit snapshot id + whole-book score_id/score_revision + ordered page identities/result/evidence/manifest hashes, next to the existing v69 inputs",
            "output": "admit only when all supplied identities/hashes agree; otherwise deterministic rejection and score=null",
            "not_claimed": "it does not create missing page evidence or fix D-093/D-094 and does not wire product",
        },
        {
            "id": "K-B",
            "name": "recognition-outcome to page-line capture adapter",
            "why_later": "RecognitionOutcome currently has no LineResult/PageManifest and no stable page-local event ids; implementing an adapter before P0 would only convert drafts into guessed evidence.",
            "requires": ["P0", "future accepted S2/S3/S4 line output", "page identity contract"],
        },
        {
            "id": "K-C",
            "name": "verified-page to S5 supplements builder",
            "why_later": "can map source facts only after real verified page bundles exist (P1) and v66 projection exposes stable addresses; would never read the candidate Score back as evidence.",
            "requires": ["P1", "v66 projection", "source fact/attestation policy"],
        },
    ]

    report = {
        "audit_id": "v21.203.s5.host-state-inventory/70",
        "date": "2026-12-22",
        "scope": "read-only source inventory; no model call, product mutation or new KMP tests",
        "inputs": {
            "v69_report_sha256": INPUT_HASHES[V69_REPORT],
            "v69_audit_sha256": INPUT_HASHES[V69_AUDIT],
            "v69_script_sha256": INPUT_HASHES[V69_SCRIPT],
        },
        "model_loop_result": {
            "fields": outcome_fields,
            "draft_measure_fields": draft_measure_fields,
            "draft_event_fields": draft_event_fields,
            "has_score": False,
            "has_line_result": False,
            "has_page_manifest": False,
            "has_recognition_page_result": False,
            "has_recognition_evidence": False,
            "has_verified_pages": False,
            "note": "ACCEPTED branch has uncertainties=[] and musicXml non-null by check; blocked branch has musicXml=null and is rejected in the product adapter",
        },
        "page_proofreading": {
            "fields": proof_fields,
            "queued_fields": queued_fields,
            "omr_page_result_fields": omr_page_fields,
            "confidence_and_quality_hardcoded_to_1": True,
            "score_is_single_page": True,
            "verified_page_bundle_referenced": False,
        },
        "host_nodes": node_inventory,
        "v69_handoff_inputs": handoff,
        "v69_context_summary": context_summary,
        "v67_supplement_coverage": supplement_coverage,
        "new_defect": defect,
        "minimal_prewire_preconditions": preconditions,
        "pure_kmp_candidates": kmp_candidates,
        "source_anchors": anchors,
        "unchanged_source_sha256": hashes,
        "new_kmp_tests_executed": 0,
        "unit_tests_rerun": False,
        "acceptance_scope": "read-only host inventory; 0/4 v69 inputs are admissible as a complete handoff; no real recognition/accuracy/speed/K1-K6",
    }
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))


if __name__ == "__main__":
    main()
