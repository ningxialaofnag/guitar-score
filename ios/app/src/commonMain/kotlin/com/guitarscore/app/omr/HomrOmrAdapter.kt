/*
 * P3 adapter: converts the Kotlin homr page result into the contract OMR result
 * (Score + per-note normalized bboxes + candidate handwritten fingerings).
 *
 * The auto-generated score never receives handwritten fingering data. Fingering
 * candidates stay in HomrProofreadingPage.fingeringMatches (source: detector)
 * and are not applied to any Event field.
 */
package com.guitarscore.app.omr

import com.guitarscore.contract.BoundingBox
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.ImageFormat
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
import com.guitarscore.contract.UnparsedSymbol
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.omr.homr.HomrFingeringMatch
import com.guitarscore.core.omr.homr.HomrGeneratedNote
import com.guitarscore.core.omr.homr.HomrRecognitionResult
import com.guitarscore.core.omr.homr.HomrRightHandFingeringMatch
import com.guitarscore.core.omr.homr.HomrStringNumberMatch
import com.guitarscore.core.omr.homr.HomrUncircledFingerMatch

/** The proofreading page: contract OMR result plus unapplied handwritten fingering candidates. */
data class HomrProofreadingPage(
    val page: OmrPageResult,
    val fingeringMatches: List<HomrFingeringMatch>,
    /** 圈内 5–6 弦号候选（按音符挂接）；5–6 不可能是左手指，只提供「弦N」采用。 */
    val stringNumberMatches: List<HomrStringNumberMatch> = emptyList(),
    /** 右手 p/i/m/a 字母候选（未圈，按音符挂接）；仅候选，不写入事件。 */
    val rightHandMatches: List<HomrRightHandFingeringMatch> = emptyList(),
    /** 未圈左手数字 0–4 候选（按音符挂接）；仅候选，不写入事件。0=空弦（契约用 left_finger=null）。 */
    val uncircledFingerMatches: List<HomrUncircledFingerMatch> = emptyList(),
)

class HomrOmrAdapter {
    /**
     * @param rawAssetSha256 SHA-256 of [page] bytes; the platform layer computes it
     * (core SHA-256 is internal to :core:musicxml). Tests may leave the placeholder.
     */
    fun toOmrPageResult(
        result: HomrRecognitionResult,
        page: RasterPage,
        pageIndex: Int,
        elapsedMs: Long,
        rawAssetSha256: String = "0".repeat(64),
        pageWarnings: List<String> = emptyList(),
        /** 默认自动修复后的 XML；「撤销自动修复」时传入修复前的 XML。 */
        musicXml: String = result.musicXml,
        /** 与 [musicXml] 配套的 token 映射；默认自动修复后的映射。 */
        generatedNotes: List<HomrGeneratedNote> = result.generatedNotes,
    ): OmrPageResult {
        val parsed = MusicXmlScoreParser().parse(musicXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val score = parsed.copy(
            source = parsed.source.copy(
                provenance = SourceProvenance.OMR,
                type = SourceType.IMAGE,
                source_file_ref = page.page_id,
                musicxml_version = null,
                raw_assets = listOf(
                    RawAsset(
                        asset_id = "page-${page.page_id}",
                        kind = RawAssetKind.ORIGINAL,
                        file_ref = page.page_id,
                        sha256 = rawAssetSha256,
                        width_px = page.width_px,
                        height_px = page.height_px,
                    ),
                ),
            ),
        )
        val generated = generatedNotes.associateBy { it.noteId }
        val warnings = ArrayList<String>(pageWarnings)
        val recognized = ArrayList<RecognizedNote>()
        val width = page.width_px.toDouble()
        val height = page.height_px.toDouble()
        val unparsed = ArrayList<UnparsedSymbol>()
        for (measure in score.measures) for (voice in measure.voices) for (event in voice.events) {
            val gen = generated[event.note_id]
            val symbol = gen?.symbol
            if (event.is_rest) {
                val box = symbol?.imageBox ?: continue
                unparsed.add(
                    UnparsedSymbol(
                        symbol_id = "rest-${event.note_id}",
                        bbox = normalize(box.left.toDouble(), box.top.toDouble(), box.width.toDouble(), box.height.toDouble(), width, height),
                        raw_label = symbol.rhythm,
                        confidence = 1.0,
                        reason = "recognized rest",
                    ),
                )
                continue
            }
            var box = symbol?.imageBox
            if (box == null) {
                warnings += "音符 ${event.note_id} 缺少原图 bbox（${symbol?.rhythm ?: "未映射 token"}）"
                val c = symbol?.imageCoordinates
                val cx = c?.first?.toDouble() ?: (width / 2)
                val cy = c?.second?.toDouble() ?: (height / 2)
                val r = 0.01 * width
                box = com.guitarscore.core.omr.homr.HomrImageBox(
                    (cx - r).toFloat(), (cy - r).toFloat(), (cx + r).toFloat(), (cy + r).toFloat(),
                )
            }
            recognized.add(
                RecognizedNote(
                    note_id = event.note_id,
                    bbox = normalize(box.left.toDouble(), box.top.toDouble(), box.width.toDouble(), box.height.toDouble(), width, height),
                    confidence = 1.0, // homr exposes no per-token confidence
                    provenance = NoteProvenance.PRINTED,
                    is_handwritten_fingering = false,
                ),
            )
        }
        if (result.fingerings.isNotEmpty()) {
            warnings += "检测到圈号候选 ${result.fingerings.size} 个（出版谱里可能是弦号，项目排版约定为指法）：仅作为候选，未写入自动识别结果"
        }
        if (result.circledStringNumbers.isNotEmpty()) {
            warnings += "检测到圈内弦号候选 ${result.circledStringNumbers.size} 个（⑤/⑥，只可能是弦号）：仅作为候选，未写入自动识别结果"
        }
        if (result.rightHandFingerings.isNotEmpty()) {
            val circled = result.rightHandFingerings.count { it.circled }
            warnings += "检测到右手字母候选 ${result.rightHandFingerings.size} 个（p/i/m/a" +
                (if (circled > 0) "，其中圈内 $circled 个" else "") +
                "，仅作为候选，未写入自动识别结果；力度记号 p/mf 等也可能被识别，请校对确认）"
        }
        if (result.uncircledFingers.isNotEmpty()) {
            warnings += "检测到未圈左手数字候选 ${result.uncircledFingers.size} 个（0–4；出版谱常用作左手指法，" +
                "仅作为候选，未写入自动识别结果，请在校对页确认）"
        }
        val quality = if (warnings.isEmpty()) PageQuality(1.0, emptyList()) else PageQuality(1.0, warnings)
        return OmrPageResult(
            version = CONTRACT_VERSION,
            page_index = pageIndex,
            score = score,
            recognized_notes = recognized,
            unparsed_symbols = unparsed,
            quality = quality,
            warnings = warnings,
            elapsed_ms = elapsedMs,
            engine_version = "homr-kotlin/1.0.0",
        )
    }

    fun toProofreadingPage(
        result: HomrRecognitionResult,
        page: RasterPage,
        pageIndex: Int,
        elapsedMs: Long,
        rawAssetSha256: String = "0".repeat(64),
        pageWarnings: List<String> = emptyList(),
        musicXml: String = result.musicXml,
        generatedNotes: List<HomrGeneratedNote> = result.generatedNotes,
    ): HomrProofreadingPage = HomrProofreadingPage(
        page = toOmrPageResult(
            result, page, pageIndex, elapsedMs, rawAssetSha256, pageWarnings,
            musicXml = musicXml, generatedNotes = generatedNotes,
        ),
        fingeringMatches = result.fingeringMatches,
        stringNumberMatches = result.stringNumberMatches,
        rightHandMatches = result.rightHandFingeringMatches,
        uncircledFingerMatches = result.uncircledFingerMatches,
    )

    private fun normalize(left: Double, top: Double, w: Double, h: Double, pageW: Double, pageH: Double): BoundingBox {
        val x = (left / pageW).coerceIn(0.0, 1.0)
        val y = (top / pageH).coerceIn(0.0, 1.0)
        return BoundingBox(
            x = x,
            y = y,
            width = (w / pageW).coerceIn(0.0, 1.0 - x),
            height = (h / pageH).coerceIn(0.0, 1.0 - y),
        )
    }
}
