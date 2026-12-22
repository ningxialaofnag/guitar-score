package com.guitarscore.app.omr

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
import com.guitarscore.contract.UnparsedSymbol
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.RecognitionEvent

/**
 * M1：新识别（v2.1 行结果的纯音高子集）到现有校对页数据结构的适配输入。
 *
 * 本对象只携带新识别自己的行结果，不读取旧 `RecognitionOutcome`、草稿或 MusicXML。
 * 新识别目前只确定有音高符头；时值/小节/声部等尚未识别，适配层用明确标注的
 * 占位四分音符生成结构合法的校对页草稿（每一小节 4/4，余位补四分休止）。
 */
internal data class NewRecognitionPageDraft(
    val lines: List<LineResult>,
    val manifest: PageManifest? = null,
    val warnings: List<String> = emptyList(),
)

internal object NewRecognitionAdapter {
    private data class SourceNote(
        val lineIndex: Int,
        val line: LineResult,
        val event: RecognitionEvent,
    )

    fun toProofreadingPage(
        draft: NewRecognitionPageDraft,
        page: RasterPage,
        pageIndex: Int,
        elapsedMs: Long,
        rawAssetSha256: String,
        width: Int,
        height: Int,
        title: String = "识别乐谱",
    ): RecognitionProofreadingPage {
        require(draft.lines.isNotEmpty()) { "新识别没有返回任何系统行" }
        draft.manifest?.let { manifest ->
            require(manifest.pageIndex == pageIndex) {
                "新识别页号不一致：manifest=${manifest.pageIndex}，入口=$pageIndex"
            }
        }

        val notes = ArrayList<SourceNote>()
        val unparsed = ArrayList<UnparsedSymbol>()
        for ((lineIndex, line) in draft.lines.withIndex()) {
            require(line.systemId.isNotBlank()) { "新识别系统缺少 system_id" }
            for (measure in line.measures) {
                for (event in measure.events) {
                    if (event.kind == "note" && !event.rest && event.step != null && event.octave != null) {
                        notes += SourceNote(lineIndex, line, event)
                    } else if (!event.rest && event.kind != "rest") {
                        unparsed += UnparsedSymbol(
                            symbol_id = "new-${line.systemId}-${event.id}",
                            bbox = pageBox(draft.manifest, line, lineIndex, draft.lines.size, event.bbox),
                            raw_label = event.kind,
                            confidence = event.confidence.coerceIn(0.0, 1.0),
                            reason = "新识别事件缺少可写入校对谱面的音高或类型",
                        )
                    }
                }
            }
            for (uncertainty in line.uncertainties) {
                unparsed += UnparsedSymbol(
                    symbol_id = "new-${line.systemId}-${uncertainty.id}",
                    bbox = pageBox(
                        draft.manifest, line, lineIndex, draft.lines.size,
                        uncertainty.bbox ?: BBox(0.0, 0.0, 1.0, 1.0),
                    ),
                    raw_label = "uncertainty:${uncertainty.kind}",
                    confidence = 0.0,
                    reason = uncertainty.reason,
                )
            }
        }
        require(notes.isNotEmpty()) { "新识别结果没有可写入校对页的有音高音符" }

        val xml = buildPitchPlaceholderXml(title, notes)
        val parsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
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
                        width_px = width,
                        height_px = height,
                    )
                ),
            ),
        )
        val parsedNotes = score.measures.flatMap { measure ->
            measure.voices.flatMap { voice -> voice.events.filter { !it.is_rest } }
        }
        check(parsedNotes.size == notes.size) {
            "新识别占位 MusicXML 往返后音符数变化：输入=${notes.size}，解析=${parsedNotes.size}"
        }
        val recognized = notes.mapIndexed { index, source ->
            val parsedEvent = parsedNotes[index]
            RecognizedNote(
                note_id = parsedEvent.note_id,
                bbox = pageBox(
                    draft.manifest, source.line, source.lineIndex, draft.lines.size, source.event.bbox,
                ),
                confidence = source.event.confidence.coerceIn(0.0, 1.0),
                provenance = NoteProvenance.PRINTED,
                is_handwritten_fingering = false,
            )
        }

        val models = draft.lines.map { line ->
            listOfNotNull(line.modelId, line.modelVersion).joinToString("/")
        }.distinct()
        val engine = if (models.size == 1) models.single() else "mixed(${models.joinToString(",")})"
        val warnings = LinkedHashSet<String>()
        warnings += draft.warnings
        warnings += "新识别链路：${draft.lines.size} 行 / ${notes.size} 个有音高音符；模型=$engine"
        warnings += "新识别当前只识别印刷有音高符头；时值、小节、声部、休止、指法、奏法为占位，不代表真实乐谱语义"
        draft.lines.forEach { line ->
            line.measures.forEach { measure ->
                measure.warnings.forEach { warnings += "新识别 ${line.systemId} m${measure.number}：$it" }
            }
            line.uncertainties.forEach { warnings += "新识别待确认 ${line.systemId} ${it.id}：${it.reason}" }
        }
        val confidence = notes.map { it.event.confidence.coerceIn(0.0, 1.0) }.average().coerceIn(0.0, 1.0)
        val result = OmrPageResult(
            version = CONTRACT_VERSION,
            page_index = pageIndex,
            score = score,
            recognized_notes = recognized,
            unparsed_symbols = unparsed,
            quality = PageQuality(confidence, emptyList()),
            warnings = warnings.toList(),
            elapsed_ms = elapsedMs,
            engine_version = "recognition-v21/$engine",
        )
        return RecognitionProofreadingPage(page = result)
    }

    /**
     * 新识别当前里程碑的 LineResult 只有印刷有音高符头。为了让现有校对页解析器能
     * 得到非空、结构合法的 Score，本函数按原行/原事件顺序每 4 个音放一小节，全部
     * 记为四分音符，余位补四分休止。它是占位适配，不是对真实节奏的识别结果。
     */
    private fun buildPitchPlaceholderXml(title: String, notes: List<SourceNote>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<score-partwise version=\"4.0\">\n")
        append("  <work><work-title>").append(xmlEscape(title)).append("</work-title></work>\n")
        append("  <part-list><score-part id=\"P1\"><part-name>Guitar</part-name></score-part></part-list>\n")
        append("  <part id=\"P1\">\n")
        var measureNumber = 1
        for (chunk in notes.chunked(4)) {
            append("    <measure number=\"").append(measureNumber++).append("\">\n")
            if (measureNumber == 2) {
                append("      <attributes><divisions>480</divisions>")
                append("<key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>")
                append("<clef><sign>G</sign><line>2</line></clef></attributes>\n")
            }
            for (source in chunk) {
                val event = source.event
                append("      <note><pitch><step>").append(event.step!!).append("</step>")
                val alter = event.alter ?: 0
                if (alter != 0) append("<alter>").append(alter).append("</alter>")
                append("<octave>").append(event.octave!!).append("</octave></pitch>")
                append("<duration>480</duration><voice>1</voice><type>quarter</type></note>\n")
            }
            repeat(4 - chunk.size) {
                append("      <note><rest/><duration>480</duration><voice>1</voice><type>quarter</type></note>\n")
            }
            append("    </measure>\n")
        }
        append("  </part>\n</score-partwise>\n")
    }

    private fun pageBox(
        manifest: PageManifest?,
        line: LineResult,
        lineIndex: Int,
        lineCount: Int,
        local: BBox,
    ): BoundingBox {
        val system = manifest?.systems?.firstOrNull { it.systemId == line.systemId }
        if (manifest != null && system != null &&
            manifest.source.widthPx > 0 && manifest.source.heightPx > 0 &&
            system.bboxInPage.width > 0.0 && system.bboxInPage.height > 0.0
        ) {
            val width = manifest.source.widthPx.toDouble()
            val height = manifest.source.heightPx.toDouble()
            val x0 = (system.bboxInPage.x0 + local.x0.coerceIn(0.0, 1.0) * system.bboxInPage.width) / width
            val x1 = (system.bboxInPage.x0 + local.x1.coerceIn(0.0, 1.0) * system.bboxInPage.width) / width
            val y0 = (system.bboxInPage.y0 + local.y0.coerceIn(0.0, 1.0) * system.bboxInPage.height) / height
            val y1 = (system.bboxInPage.y0 + local.y1.coerceIn(0.0, 1.0) * system.bboxInPage.height) / height
            return clampBox(x0, y0, x1, y1)
        }
        val bandTop = lineIndex.toDouble() / lineCount.coerceAtLeast(1)
        val bandHeight = 1.0 / lineCount.coerceAtLeast(1)
        val x0 = local.x0.coerceIn(0.0, 1.0)
        val x1 = local.x1.coerceIn(0.0, 1.0)
        val y0 = bandTop + local.y0.coerceIn(0.0, 1.0) * bandHeight
        val y1 = bandTop + local.y1.coerceIn(0.0, 1.0) * bandHeight
        return clampBox(x0, y0, x1, y1)
    }

    private fun clampBox(x0: Double, y0: Double, x1: Double, y1: Double): BoundingBox {
        val left = minOf(x0, x1).coerceIn(0.0, 0.999)
        val top = minOf(y0, y1).coerceIn(0.0, 0.999)
        val right = maxOf(x0, x1).coerceIn(left, 1.0)
        val bottom = maxOf(y0, y1).coerceIn(top, 1.0)
        val width = (right - left).coerceAtLeast(0.001).coerceAtMost(1.0 - left)
        val height = (bottom - top).coerceAtLeast(0.001).coerceAtMost(1.0 - top)
        return BoundingBox(left, top, width, height)
    }

    private fun xmlEscape(value: String): String = buildString(value.length) {
        for (ch in value) when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(ch)
        }
    }
}
