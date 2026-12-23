package com.guitarscore.app.omr

import com.guitarscore.contract.BoundingBox
import com.guitarscore.app.BoundaryCurveDirection
import com.guitarscore.app.BoundaryCurveHint
import com.guitarscore.app.OmrCrossPageTieResolver
import com.guitarscore.app.SystemBoundaryCurveHint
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
 * M1/D-053：把新识别自己的严格 LineResult 接入校对页。
 *
 * 不再合成“每 4 个音一小节、全部四分音符、余位补休止”的占位谱。
 * MusicXML 的时值、休止、附点、声部、onset、小节、拍号/调号/谱号与
 * 谱面语义只从 LineResult 的已给字段投影；关键字段缺失时明确拒绝，
 * 不补默认值。检测器候选字段的准确率仍由后续精修条目逐项验收。
 */
internal data class NewRecognitionPageDraft(
    val lines: List<LineResult>,
    val manifest: PageManifest? = null,
    val warnings: List<String> = emptyList(),
)

internal object NewRecognitionAdapter {
    private const val DIVISIONS = 480L

    private data class SourceEvent(
        val lineIndex: Int,
        val line: LineResult,
        val event: RecognitionEvent,
        val measureOrdinal: Int,
    )

    private data class SourceNote(
        val lineIndex: Int,
        val line: LineResult,
        val event: RecognitionEvent,
    )

    private data class AttributeState(
        val clefSign: String,
        val clefLine: Int,
        val clefOctave: Int,
        val fifths: Int,
        val mode: String?,
        val beats: Int,
        val beatType: Int,
    )

    private data class PlannedVoiceEvent(
        val source: SourceEvent,
        val onsetTicks: Long,
        val durationTicks: Long,
        val voiceToken: String,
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

        val sources = ArrayList<SourceEvent>()
        val unparsed = ArrayList<UnparsedSymbol>()
        var measureOrdinal = 0
        for ((lineIndex, line) in draft.lines.withIndex()) {
            require(line.systemId.isNotBlank()) { "新识别系统缺少 system_id" }
            require(line.measures.isNotEmpty()) { "新识别系统 ${line.systemId} 没有真实小节" }
            for (measure in line.measures) {
                val localOrdinal = measureOrdinal++
                for (event in measure.events) {
                    val pitched = event.kind == "note" && !event.rest &&
                        event.step != null && event.octave != null
                    val rest = event.kind == "rest" || event.rest
                    if (pitched || rest) {
                        sources += SourceEvent(lineIndex, line, event, localOrdinal)
                    } else {
                        unparsed += UnparsedSymbol(
                            symbol_id = "new-${line.systemId}-${event.id}",
                            bbox = pageBox(draft.manifest, line, lineIndex, draft.lines.size, event.bbox),
                            raw_label = event.kind,
                            confidence = event.confidence.coerceIn(0.0, 1.0),
                            reason = "新识别事件类型未映射到音高或休止，未写入谱面",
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
        val notes = sources.filter {
            it.event.kind == "note" && !it.event.rest && it.event.step != null && it.event.octave != null
        }.map { SourceNote(it.lineIndex, it.line, it.event) }
        require(notes.isNotEmpty()) { "新识别结果没有可写入校对页的有音高音符" }
        require(sources.isNotEmpty()) { "新识别结果没有可写入谱面的音符或休止" }

        // D-053 fail-closed: never synthesize default rhythm/voice/onset.
        for (source in sources) {
            val event = source.event
            val duration = rationalTicks(event.duration)
            val onset = rationalTicks(event.onset)
            require(duration != null) {
                "新识别事件 ${source.line.systemId}/${event.id} 缺少可解析时值，拒绝合成占位谱"
            }
            require(onset != null) {
                "新识别事件 ${source.line.systemId}/${event.id} 缺少可解析 onset，拒绝合成占位谱"
            }
            require(event.type != null) {
                "新识别事件 ${source.line.systemId}/${event.id} 缺少时值类型，拒绝合成占位谱"
            }
            require(event.voice.isNotBlank() && event.voice != "unspecified" && event.voice != "unassigned") {
                "新识别事件 ${source.line.systemId}/${event.id} 缺少声部，拒绝合成占位谱"
            }
        }

        val built = buildMusicXml(title, draft.lines, sources)
        val parsed = MusicXmlScoreParser().parse(built.xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val pendingBoundaryHints = OmrCrossPageTieResolver.collectCandidates(draft.lines)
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
        check(parsedNotes.size == built.writtenNotes.size) {
            "新识别 MusicXML 往返后音符数变化：输入=${built.writtenNotes.size}，解析=${parsedNotes.size}"
        }
        val recognized = built.writtenNotes.mapIndexed { index, source ->
            val parsedEvent = parsedNotes[index]
            check(parsedEvent.is_rest == false)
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
        val noteIdBySource = built.writtenNotes.zip(parsedNotes)
            .associate { (source, parsedEvent) ->
                (source.lineIndex to source.event.id) to parsedEvent.note_id
            }
        val systemHints = pendingBoundaryHints.mapNotNull { pending ->
            val noteId = noteIdBySource[pending.lineIndex to pending.eventId] ?: return@mapNotNull null
            SystemBoundaryCurveHint(
                pending.lineIndex, pending.direction, noteId, pending.sourceVoice,
                pending.noteheadSide,
            )
        }
        val resolvedScore = OmrCrossPageTieResolver.resolveWithinPage(
            score,
            draft.lines.map { it.measures.size },
            systemHints,
        )
        // 跨页 resolver 只能看到页面首/末行的边界证据；页内相邻系统的 hint
        // 已在上面的 Score 中成对写回，不能再次当作整页边界使用。
        val boundaryCurveHints = systemHints
            .filter { hint ->
                (hint.direction == BoundaryCurveDirection.INCOMING_FROM_LEFT &&
                    hint.lineIndex == 0) ||
                    (hint.direction == BoundaryCurveDirection.OUTGOING_TO_RIGHT &&
                        hint.lineIndex == draft.lines.lastIndex)
            }
            .map { hint ->
                BoundaryCurveHint(
                    hint.direction, hint.noteId, hint.sourceVoice, hint.noteheadSide,
                )
            }

        val models = draft.lines.map { line ->
            listOfNotNull(line.modelId, line.modelVersion).joinToString("/")
        }.distinct()
        val engine = if (models.size == 1) models.single() else "mixed(${models.joinToString(",")})"
        val warnings = LinkedHashSet<String>()
        warnings += draft.warnings
        warnings += "新识别链路：${draft.lines.size} 行 / ${notes.size} 个有音高音符 / ${built.writtenRestCount} 个休止；模型=$engine"
        warnings += "时值、小节、声部、拍号/调号来自 LineResult 的检测器候选字段；缺失字段明确拒绝，不合成默认值，候选准确率仍待固定真值评分"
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
            score = resolvedScore,
            recognized_notes = recognized,
            unparsed_symbols = unparsed,
            quality = PageQuality(confidence, emptyList()),
            warnings = warnings.toList(),
            elapsed_ms = elapsedMs,
            engine_version = "recognition-v21/$engine",
        )
        return RecognitionProofreadingPage(page = result, boundaryCurveHints = boundaryCurveHints)
    }

    private data class BuiltXml(val xml: String, val writtenNotes: List<SourceNote>, val writtenRestCount: Int)

    private fun buildMusicXml(
        title: String,
        lines: List<LineResult>,
        sources: List<SourceEvent>,
    ): BuiltXml {
        val writtenNotes = ArrayList<SourceNote>()
        val builtPart = buildPart(lines, sources, writtenNotes)
        val xml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<score-partwise version=\"4.0\">\n")
            append("  <work><work-title>").append(xmlEscape(title)).append("</work-title></work>\n")
            append("  <part-list><score-part id=\"P1\"><part-name>Guitar</part-name></score-part></part-list>\n")
            append("  <part id=\"P1\">\n")
            append(builtPart.first)
            append("  </part>\n</score-partwise>\n")
        }
        return BuiltXml(xml, writtenNotes, builtPart.second)
    }

    private fun buildPart(
        lines: List<LineResult>,
        sources: List<SourceEvent>,
        writtenNotes: MutableList<SourceNote>,
    ): Pair<String, Int> {
        var writtenRests = 0
        val byMeasure = sources.groupBy { it.measureOrdinal }
        val out = StringBuilder()
        var globalMeasure = 0
        var previousAttributes: AttributeState? = null
        for ((lineIndex, line) in lines.withIndex()) {
            for ((measureIndexInLine, measure) in line.measures.withIndex()) {
                val attrs = measure.attributes?.let { attributeState(it) } ?: AttributeState(
                    line.clef.sign, line.clef.line, line.clef.octaveChange,
                    line.key.fifths, line.key.mode,
                    line.time.beats, line.time.beatType,
                )
                out.append("    <measure number=\"").append(globalMeasure + 1).append("\">\n")
                if (globalMeasure == 0 || attrs != previousAttributes) {
                    out.append("      <attributes>")
                    if (globalMeasure == 0) out.append("<divisions>").append(DIVISIONS).append("</divisions>")
                    out.append("<key><fifths>").append(attrs.fifths).append("</fifths>")
                    if (attrs.mode != null) out.append("<mode>").append(attrs.mode).append("</mode>")
                    out.append("</key><time><beats>").append(attrs.beats).append("</beats><beat-type>")
                        .append(attrs.beatType).append("</beat-type></time><clef><sign>")
                        .append(attrs.clefSign).append("</sign><line>").append(attrs.clefLine).append("</line>")
                    if (attrs.clefOctave != 0) {
                        out.append("<clef-octave-change>").append(attrs.clefOctave).append("</clef-octave-change>")
                    }
                    out.append("</clef></attributes>\n")
                    previousAttributes = attrs
                }
                val measureSources = byMeasure[globalMeasure].orEmpty()
                val voices = measureSources.groupBy { it.event.voice }.toList()
                    .sortedWith(compareBy<Pair<String, List<SourceEvent>>> { voiceOrder(it.first) }.thenBy { it.first })
                var voiceIndex = 0
                for ((voiceToken, voiceSources) in voices) {
                    val planned = voiceSources.mapNotNull { source ->
                        val event = source.event
                        val onset = rationalTicks(event.onset)!!
                        val duration = rationalTicks(event.duration)!!
                        PlannedVoiceEvent(source, onset, duration, voiceToken)
                    }.sortedWith(compareBy<PlannedVoiceEvent> { it.onsetTicks }
                        .thenBy { if (it.source.event.grace) 0 else 1 }
                        .thenBy { it.source.event.id })
                    if (planned.isEmpty()) continue
                    var cursor = 0L
                    var bucketOnset = -1L
                    var bucketEnd = -1L
                    for (item in planned) {
                        val event = item.source.event
                        if (item.onsetTicks > cursor) {
                            out.append("      <forward><duration>").append(item.onsetTicks - cursor)
                                .append("</duration></forward>\n")
                            cursor = item.onsetTicks
                        }
                        if (event.grace) {
                            // MusicXML 的 <grace/> 不带 <duration>，解析器会保持
                            // 当前时钟并把它归到同一 onset 的主音之前。它不能
                            // 开启和弦桶或推进单声部时钟，否则同一组的正常音
                            // 会被误判为重叠。
                            appendMusicXmlEvent(out, event, item.durationTicks, voiceIndex + 1, false)
                            if (event.kind == "note" && !event.rest && event.step != null && event.octave != null) {
                                writtenNotes += SourceNote(item.source.lineIndex, item.source.line, event)
                            } else {
                                writtenRests++
                            }
                            continue
                        }
                        val isChordMember = bucketOnset == item.onsetTicks &&
                            !event.rest
                        if (!isChordMember) {
                            if (item.onsetTicks < cursor) {
                                throw IllegalArgumentException(
                                    "新识别同声部事件 ${event.id} 的 onset 与前一事件重叠，无法无失真写入单声部 MusicXML",
                                )
                            }
                            bucketOnset = item.onsetTicks
                            bucketEnd = maxOf(bucketEnd, item.onsetTicks + item.durationTicks)
                        } else if (item.onsetTicks + item.durationTicks > bucketEnd) {
                            bucketEnd = item.onsetTicks + item.durationTicks
                            cursor = maxOf(cursor, bucketEnd)
                        }
                        appendMusicXmlEvent(out, event, item.durationTicks, voiceIndex + 1, isChordMember)
                        if (!isChordMember) {
                            cursor = bucketEnd
                        }
                        if (event.kind == "note" && !event.rest && event.step != null && event.octave != null) {
                            writtenNotes += SourceNote(item.source.lineIndex, item.source.line, event)
                        } else {
                            writtenRests++
                        }
                    }
                    if (voiceIndex < voices.size - 1) {
                        val end = planned.maxOfOrNull { it.onsetTicks + it.durationTicks } ?: 0L
                        if (end > 0) {
                            out.append("      <backup><duration>").append(end).append("</duration></backup>\n")
                        }
                    }
                    voiceIndex++
                }
                out.append("    </measure>\n")
                globalMeasure++
            }
        }
        return out.toString() to writtenRests
    }

    private fun appendMusicXmlEvent(
        out: StringBuilder,
        event: RecognitionEvent,
        durationTicks: Long,
        voiceNumber: Int,
        chordMember: Boolean,
    ) {
        out.append("      <note>")
        if (chordMember) out.append("<chord/>")
        if (event.grace) out.append("<grace/>")
        if (event.kind == "rest" || event.rest) {
            out.append("<rest/>")
        } else {
            out.append("<pitch><step>").append(event.step).append("</step>")
            val alter = event.alter ?: 0
            if (alter != 0) out.append("<alter>").append(alter).append("</alter>")
            out.append("<octave>").append(event.octave).append("</octave></pitch>")
        }
        if (!event.grace) out.append("<duration>").append(durationTicks).append("</duration>")
        event.tie?.let {
            if (it.start) out.append("<tie type=\"start\"/>")
            if (it.stop) out.append("<tie type=\"stop\"/>")
        }
        out.append("<voice>").append(voiceNumber).append("</voice>")
        if (event.type != null) out.append("<type>").append(event.type).append("</type>")
        repeat(event.dots.coerceIn(0, 3)) { out.append("<dot/>") }
        event.tuplet?.let {
            out.append("<time-modification><actual-notes>").append(it.actual)
                .append("</actual-notes><normal-notes>").append(it.normal)
                .append("</normal-notes></time-modification>")
        }
        if (event.tie != null || event.slur != null || event.tuplet != null ||
            event.fingerLeft != null || event.fingerRight != null
        ) {
            out.append("<notations>")
            event.tie?.let {
                if (it.start) out.append("<tied type=\"start\"/>")
                if (it.stop) out.append("<tied type=\"stop\"/>")
            }
            event.slur?.let {
                if (it.start) out.append("<slur type=\"start\"/>")
                if (it.stop) out.append("<slur type=\"stop\"/>")
            }
            if (event.fingerLeft != null || event.fingerRight != null) {
                out.append("<technical>")
                if (event.fingerLeft != null) out.append("<fingering>").append(event.fingerLeft).append("</fingering>")
                if (event.fingerRight != null) out.append("<pluck>").append(event.fingerRight).append("</pluck>")
                out.append("</technical>")
            }
            out.append("</notations>")
        }
        out.append("</note>\n")
    }

    private fun voiceOrder(token: String): Int = token.toIntOrNull() ?: Int.MAX_VALUE

    private fun attributeState(attributes: com.guitarscore.core.recognition.contracts.LineAttributes): AttributeState =
        AttributeState(
            attributes.clef.sign, attributes.clef.line, attributes.clef.octaveChange,
            attributes.key.fifths, attributes.key.mode,
            attributes.time.beats, attributes.time.beatType,
        )

    /** Quarter-unit rational duration/onset -> integer divisions at 480 TPQ. */
    private fun rationalTicks(text: String?): Long? {
        if (text == null) return null
        val slash = text.indexOf('/')
        val numer = (if (slash < 0) text else text.substring(0, slash)).toLongOrNull() ?: return null
        if (numer < 0) return null
        val denominator = if (slash < 0) 1L else text.substring(slash + 1).toLongOrNull() ?: return null
        if (denominator <= 0) return null
        val scaled = numer * DIVISIONS
        if (scaled % denominator != 0L) return null
        return scaled / denominator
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
