package com.guitarscore.app.omr

import com.guitarscore.app.llm.recognizeWithLlm
import com.guitarscore.contract.BoundingBox
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.NoteProvenance
import com.guitarscore.contract.OmrPageResult
import com.guitarscore.contract.PageQuality
import com.guitarscore.contract.RasterPage
import com.guitarscore.contract.RawAsset
import com.guitarscore.contract.RawAssetKind
import com.guitarscore.contract.RecognizedNote
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.core.llmomr.RecognitionOutcome
import com.guitarscore.core.musicxml.MusicXmlScoreParser

/** 校对页承载的识别页（R213：大模型链路，不再携带旧 homr 的指法候选）。 */
data class RecognitionProofreadingPage(val page: OmrPageResult)

/** R213：大模型程序化识别结果 → 既有 Score / OMR 契约与校对模型，不经过 homr。 */
internal object LlmOmrAdapter {
    fun toProofreadingPage(
        outcome: RecognitionOutcome,
        rawRgb: ByteArray, width: Int, height: Int,
        page: RasterPage, pageIndex: Int, elapsedMs: Long, rawAssetSha256: String,
        modelName: String, finalEffort: String, warningsIn: List<String> = emptyList(),
    ): RecognitionProofreadingPage {
        val xml = outcome.musicXml ?: error("识别未通过，不能生成校对页")
        val parsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val score = parsed.copy(
            source = parsed.source.copy(
                provenance = SourceProvenance.OMR,
                type = SourceType.IMAGE,
                source_file_ref = page.page_id,
                musicxml_version = null,
                raw_assets = listOf(RawAsset(
                    asset_id = "page-${page.page_id}", kind = RawAssetKind.ORIGINAL, file_ref = page.page_id,
                    sha256 = rawAssetSha256, width_px = width, height_px = height,
                )),
            ),
        )
        val drafts = outcome.measures.sortedBy { it.number }
        val recognized = ArrayList<RecognizedNote>()
        for ((mi, measure) in score.measures.withIndex()) {
            val draft = drafts.getOrNull(mi)
            val box = draft?.bbox?.takeIf { it.size == 4 }?.let { b ->
                val x = minOf(b[0], b[2]).coerceIn(0.0, 1.0); val y = minOf(b[1], b[3]).coerceIn(0.0, 1.0)
                val x1 = maxOf(b[0], b[2]).coerceIn(x, 1.0); val y1 = maxOf(b[1], b[3]).coerceIn(y, 1.0)
                BoundingBox(x, y, (x1 - x).coerceAtLeast(0.01).coerceAtMost(1.0 - x), (y1 - y).coerceAtLeast(0.01).coerceAtMost(1.0 - y))
            } ?: BoundingBox(0.0, (mi.toDouble() / score.measures.size.coerceAtLeast(1)).coerceIn(0.0, 0.99), 1.0, 0.05)
            for (voice in measure.voices) for (event in voice.events) {
                if (event.is_rest) continue
                recognized += RecognizedNote(
                    note_id = event.note_id, bbox = box, confidence = 1.0,
                    provenance = NoteProvenance.PRINTED, is_handwritten_fingering = false,
                )
            }
        }
        val warnings = warningsIn + listOf(
            "R213 程序化大模型链路（$modelName，终审推理=$finalEffort）：初识→独立盲读→差异校准→终审→独立复核→硬校验",
        ) + outcome.changes.map { "修正 m${it.measure} ${it.location}：${it.before} → ${it.after}（依据：${it.evidence}）" }
        val result = OmrPageResult(
            version = CONTRACT_VERSION, page_index = pageIndex, score = score,
            recognized_notes = recognized, unparsed_symbols = emptyList(),
            quality = PageQuality(1.0, emptyList()), warnings = warnings, elapsed_ms = elapsedMs,
            engine_version = "llm-omr/$modelName",
        )
        return RecognitionProofreadingPage(page = result)
    }

    suspend fun recognize(
        decoded: DecodedPageImage, title: String, onProgress: (String) -> Unit,
    ): RecognitionOutcome = recognizeWithLlm(title, decoded.width, decoded.height, decoded.rgb, onProgress = onProgress)
}
