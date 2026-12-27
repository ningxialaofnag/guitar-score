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
import com.guitarscore.core.recognition.contracts.GlissandoObservation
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
    private const val DEFAULT_DIVISIONS = 480L
    /** MusicXmlParser's exact tick resolution ceiling (score.schema.json 24..3840). */
    private const val MAX_EXACT_DIVISIONS = 3840L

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

    private data class TupletNotation(
        val start: Boolean,
        val stop: Boolean,
        val bracket: Boolean?,
    )

    /** RFC-2026-015 printed glissando/slide role on one note (MusicXML `<glissando>`). */
    private data class GlissandoNotation(
        val start: Boolean,
        val stop: Boolean,
        val number: Int,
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

        // Keep every existing 480-TPQ result byte-for-byte familiar.  A real
        // printed 9:8 tuplet has rational durations/onsets with denominator 9
        // (1/9 quarter, ...), which 480 cannot express as integer ticks.  Use
        // the smallest multiple of 480 divisible by every supplied denominator
        // that stays within the frozen Score contract's 3840-TPQ ceiling.
        val divisions = requireNotNull(exactDivisions(sources)) {
            "新识别结果的时值或 onset 超出 3840 TPQ 可精确表示的范围，拒绝量化失真"
        }

        // D-053 fail-closed: never synthesize default rhythm/voice/onset.
        for (source in sources) {
            val event = source.event
            val duration = rationalTicks(event.duration, divisions)
            val onset = rationalTicks(event.onset, divisions)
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

        val built = buildMusicXml(title, draft.lines, sources, divisions)
        val parsed = MusicXmlScoreParser().parse(built.xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val glissandoCount = parsed.glissandos.size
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
        if (glissandoCount > 0) warnings += "印刷滑音/滑奏线：$glissandoCount 条（仅印刷直线事实，不声明弦/品/演奏技法）; 未配对开口片段不写成独立标记"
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
        divisions: Long,
    ): BuiltXml {
        val writtenNotes = ArrayList<SourceNote>()
        val glissandoRoles = buildGlissandoRoles(lines)
        val builtPart = buildPart(lines, sources, writtenNotes, divisions, glissandoRoles)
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
        divisions: Long,
        glissandoRoles: Map<Pair<Int, String>, List<GlissandoNotation>>,
    ): Pair<String, Int> {
        var writtenRests = 0
        val byMeasure = sources.groupBy { it.measureOrdinal }
        val out = StringBuilder()
        var globalMeasure = 0
        var previousAttributes: AttributeState? = null
        // RFC-2026-019: one MusicXML <wedge number> per printed hairpin on the
        // page; the parser pairs start and stop by that number.
        val hairpinNumbers = HashMap<Pair<Int, String>, Int>()
        var hairpinNumber = 0
        lines.forEachIndexed { lineIndex, line ->
            for (hairpin in line.hairpins) hairpinNumbers[lineIndex to hairpin.id] = ++hairpinNumber
        }
        // RFC-2026-023: a printed technique text is a <words>+<dashes start>
        // pair; the parser pairs start/stop by this page-unique number.
        val techniqueNumbers = HashMap<Pair<Int, String>, Int>()
        var techniqueNumber = 0
        lines.forEachIndexed { lineIndex, line ->
            for (text in line.techniqueTexts) {
                techniqueNumbers[lineIndex to text.id] = ++techniqueNumber
            }
        }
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
                    if (globalMeasure == 0) out.append("<divisions>").append(divisions).append("</divisions>")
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
                // RFC-2026-018: printed metronome mark -> a visible <metronome>
                // direction (+ <words> qualifier) and the quarter-normalised
                // <sound tempo>; the parser maps these back to Score.tempo_map.
                measure.tempo?.let { tempo ->
                    out.append("      <direction placement=\"above\"><direction-type><metronome><beat-unit>")
                        .append(xmlEscape(tempo.beatUnit)).append("</beat-unit><per-minute>")
                        .append(formatTempoNumber(tempo.bpm)).append("</per-minute></metronome>")
                    val qualifier = tempo.qualifier?.trim()
                    if (!qualifier.isNullOrEmpty()) {
                        out.append("<words>").append(xmlEscape(qualifier)).append("</words>")
                    }
                    out.append("</direction-type><sound tempo=\"")
                        .append(formatTempoNumber(quarterBpm(tempo.bpm, tempo.beatUnit)))
                        .append("\"/></direction>\n")
                }
                // RFC-2026-017: LineResult.texts(kind=instruction) -> standalone
                // MusicXML <words>; the parser maps these back to Score.expression_texts.
                for (text in measure.texts) {
                    if (text.kind == "instruction" && text.text.isNotBlank()) {
                        out.append("      <direction placement=\"above\"><direction-type><words>")
                            .append(xmlEscape(text.text))
                            .append("</words></direction-type></direction>\n")
                    }
                    // RFC-2026-021: a printed section mark maps to the frozen
                    // MusicXML <rehearsal> direction -> Score.rehearsal_marks.
                    if (text.kind == "section_mark" && text.text.isNotBlank()) {
                        out.append("      <direction placement=\"above\"><direction-type><rehearsal>")
                            .append(xmlEscape(text.text))
                            .append("</rehearsal></direction-type></direction>\n")
                    }
                }
                val measureSources = byMeasure[globalMeasure].orEmpty()
                // RFC-2026-019 printed hairpins: emit <wedge> start/stop at the
                // ticks inferred from the printed x anchors (piecewise linear
                // over this measure's own event columns).  Written before the
                // voices; forward/backup returns the cursor to 0 afterwards.
                val wedgeDirections = ArrayList<Triple<Long, String, Int>>()
                for (hairpin in line.hairpins) {
                    val number = hairpinNumbers[lineIndex to hairpin.id] ?: continue
                    if (hairpin.fromMeasureIndex == measureIndexInLine) {
                        val tick = hairpinTickForX(measureSources, hairpin.fromX, divisions) ?: 0L
                        wedgeDirections += Triple(tick, hairpin.kind, number)
                    }
                    if (hairpin.toMeasureIndex == measureIndexInLine) {
                        val tick = hairpinTickForX(measureSources, hairpin.toX, divisions) ?: 0L
                        wedgeDirections += Triple(tick, "stop", number)
                    }
                }
                if (wedgeDirections.isNotEmpty()) {
                    val ordered = wedgeDirections.sortedWith(
                        compareBy({ it.first }, { if (it.second == "stop") 0 else 1 }, { it.third }),
                    )
                    var markerCursor = 0L
                    for ((tick, type, number) in ordered) {
                        if (tick > markerCursor) {
                            out.append("      <forward><duration>").append(tick - markerCursor)
                                .append("</duration></forward>\n")
                            markerCursor = tick
                        }
                        out.append("      <direction placement=\"below\"><direction-type><wedge type=\"")
                            .append(xmlEscape(type)).append("\" number=\"").append(number)
                            .append("\"/></direction-type></direction>\n")
                    }
                    if (markerCursor > 0) {
                        out.append("      <backup><duration>").append(markerCursor)
                            .append("</duration></backup>\n")
                    }
                }
                // RFC-2026-023 printed technique text + dashed span: <words>
                // and a numbered <dashes type="start"> at from_x, then the
                // paired <dashes type="stop"> at to_x.  Both ticks come from
                // the same event-column x interpolation as the hairpins.
                val techniqueDirections = ArrayList<Triple<Long, String, Int>>()
                val techniqueStarts = HashMap<Int, String>()
                for (text in line.techniqueTexts) {
                    val number = techniqueNumbers[lineIndex to text.id] ?: continue
                    if (text.fromMeasureIndex == measureIndexInLine) {
                        val tick = hairpinTickForX(measureSources, text.fromX, divisions) ?: 0L
                        techniqueDirections += Triple(tick, "start", number)
                        techniqueStarts[number] = text.text
                    }
                    if (text.toMeasureIndex == measureIndexInLine) {
                        val tick = hairpinTickForX(measureSources, text.toX, divisions) ?: 0L
                        techniqueDirections += Triple(tick, "stop", number)
                    }
                }
                if (techniqueDirections.isNotEmpty()) {
                    val ordered = techniqueDirections.sortedWith(
                        compareBy({ it.first }, { if (it.second == "stop") 0 else 1 }, { it.third }),
                    )
                    var techniqueCursor = 0L
                    for ((tick, type, number) in ordered) {
                        if (tick > techniqueCursor) {
                            out.append("      <forward><duration>").append(tick - techniqueCursor)
                                .append("</duration></forward>\n")
                            techniqueCursor = tick
                        }
                        if (type == "start") {
                            out.append("      <direction placement=\"below\"><direction-type><words>")
                                .append(xmlEscape(techniqueStarts[number] ?: ""))
                                .append("</words><dashes type=\"start\" number=\"").append(number)
                                .append("\"/></direction-type></direction>\n")
                        } else {
                            out.append("      <direction placement=\"below\"><direction-type><dashes type=\"stop\" number=\"")
                                .append(number).append("\"/></direction-type></direction>\n")
                        }
                    }
                    if (techniqueCursor > 0) {
                        out.append("      <backup><duration>").append(techniqueCursor)
                            .append("</duration></backup>\n")
                    }
                }
                val voices = measureSources.groupBy { it.event.voice }.toList()
                    .sortedWith(compareBy<Pair<String, List<SourceEvent>>> { voiceOrder(it.first) }.thenBy { it.first })
                var voiceIndex = 0
                for ((voiceToken, voiceSources) in voices) {
                    val planned = voiceSources.mapNotNull { source ->
                        val event = source.event
                        val onset = rationalTicks(event.onset, divisions)!!
                        val duration = rationalTicks(event.duration, divisions)!!
                        PlannedVoiceEvent(source, onset, duration, voiceToken)
                    }.sortedWith(compareBy<PlannedVoiceEvent> { it.onsetTicks }
                        .thenBy { if (it.source.event.grace) 0 else 1 }
                        .thenBy { it.source.event.id })
                    if (planned.isEmpty()) continue
                    val tupletNotations = tupletNotations(planned)
                    // One printed dynamic per note column.  A chord may sort
                    // its members differently here than in the LineResult, so
                    // resolve the column symbol by onset and emit it once
                    // before the first (non-chord) note of that onset.
                    val dynamicByOnset = linkedMapOf<Long, String>()
                    val dynamicConflictOnsets = HashSet<Long>()
                    for (item in planned) {
                        val symbol = musicXmlDynamicSymbol(item.source.event.dynamic) ?: continue
                        val previous = dynamicByOnset[item.onsetTicks]
                        if (previous == null) {
                            dynamicByOnset[item.onsetTicks] = symbol
                        } else if (previous != symbol) {
                            dynamicConflictOnsets += item.onsetTicks
                        }
                    }
                    val writtenDynamicOnsets = HashSet<Long>()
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
                            appendMusicXmlEvent(
                                out, event, item.durationTicks, voiceIndex + 1, false, null,
                                glissandoRoles[item.source.lineIndex to item.source.event.id],
                            )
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
                            if (
                                !event.grace &&
                                item.onsetTicks !in dynamicConflictOnsets &&
                                writtenDynamicOnsets.add(item.onsetTicks)
                            ) {
                                dynamicByOnset[item.onsetTicks]?.let { symbol ->
                                    out.append("      <direction placement=\"below\"><direction-type><dynamics><")
                                        .append(symbol)
                                        .append("/></dynamics></direction-type></direction>\n")
                                }
                            }
                        } else if (item.onsetTicks + item.durationTicks > bucketEnd) {
                            bucketEnd = item.onsetTicks + item.durationTicks
                            cursor = maxOf(cursor, bucketEnd)
                        }
                        appendMusicXmlEvent(
                            out, event, item.durationTicks, voiceIndex + 1, isChordMember,
                            if (isChordMember) null else tupletNotations[event.id],
                            glissandoRoles[item.source.lineIndex to item.source.event.id],
                        )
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
        tupletNotation: TupletNotation?,
        glissandoNotations: List<GlissandoNotation>? = null,
    ) {
        out.append("      <note>")
        if (chordMember) out.append("<chord/>")
        if (event.grace) out.append(musicXmlGraceTag(event.graceSlash))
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
        if (event.tie != null || event.slur != null || event.tuplet != null || tupletNotation != null ||
            event.fingerLeft != null || event.fingerRight != null ||
            !glissandoNotations.isNullOrEmpty() || !event.articulations.isNullOrEmpty()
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
            glissandoNotations.orEmpty().forEach { glissando ->
                if (glissando.stop) out.append("<glissando number=\"")
                    .append(glissando.number).append("\" type=\"stop\"/>")
            }
            glissandoNotations.orEmpty().forEach { glissando ->
                if (glissando.start) out.append("<glissando number=\"")
                    .append(glissando.number).append("\" type=\"start\"/>")
            }
            tupletNotation?.let {
                if (it.start) {
                    out.append("<tuplet type=\"start\" number=\"1\"")
                    when (it.bracket) {
                        true -> out.append(" bracket=\"yes\"")
                        false -> out.append(" bracket=\"no\"")
                        null -> Unit
                    }
                    out.append("/>")
                }
                if (it.stop) out.append("<tuplet type=\"stop\" number=\"1\"/>")
            }
            val articulations = musicXmlArticulationSymbols(event.articulations)
            if (articulations.isNotEmpty()) {
                out.append("<articulations>")
                articulations.forEach { out.append("<").append(it).append("/>") }
                out.append("</articulations>")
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

    /**
     * RFC-2026-015：从同一页系统的 glissando observations 生成每个音符上的
     * MusicXML `<glissando>` 角色。`complete` 直接使用两个端点；跨系统的
     * `start`/`stop` 只在相邻系统方向一致、斜率一致且唯一匹配时配成一条，
     * 配不上（0 或多候选）保持不写（fail-closed），绝不把两个片段当两条。
     */
    private fun buildGlissandoRoles(
        lines: List<LineResult>,
    ): Map<Pair<Int, String>, List<GlissandoNotation>> {
        val byLine = lines.map { line ->
            line.observations.filterIsInstance<GlissandoObservation>()
        }
        val roles = LinkedHashMap<Pair<Int, String>, MutableList<GlissandoNotation>>()
        var number = 0
        val usedStops = HashSet<Pair<Int, Int>>()
        fun add(lineIndex: Int, eventId: String, notation: GlissandoNotation) {
            roles.getOrPut(lineIndex to eventId) { ArrayList() } += notation
        }
        for ((lineIndex, observations) in byLine.withIndex()) {
            for (observation in observations) {
                when (observation.attachment) {
                    "complete" -> {
                        if (observation.eventIds.size != 2) continue
                        number++
                        add(lineIndex, observation.eventIds[0], GlissandoNotation(true, false, number))
                        add(lineIndex, observation.eventIds[1], GlissandoNotation(false, true, number))
                    }
                    "start" -> {
                        if (observation.eventIds.size != 1) continue
                        val next = byLine.getOrNull(lineIndex + 1) ?: continue
                        val matches = next.withIndex().filter { (index, candidate) ->
                            candidate.attachment == "stop" && candidate.eventIds.size == 1 &&
                                candidate.direction == observation.direction &&
                                kotlin.math.abs(candidate.slope - observation.slope) <= 0.15 &&
                                (lineIndex + 1 to index) !in usedStops
                        }
                        if (matches.size != 1) continue
                        val (stopIndex, stop) = matches.single()
                        usedStops += (lineIndex + 1) to stopIndex
                        number++
                        add(lineIndex, observation.eventIds[0], GlissandoNotation(true, false, number))
                        add(lineIndex + 1, stop.eventIds[0], GlissandoNotation(false, true, number))
                    }
                    "stop" -> Unit
                }
            }
        }
        return roles
    }

    /**
     * Tuplet notation is attached only to the first base note of a chord
     * column.  A group contains at most `actual` successive main columns
     * with the same tuplet fields and consecutive onsets.  A bare printed
     * tuplet numeral (bracket=false) followed by its own grace note belongs
     * to that single rhythmic member; consecutive bare members without an
     * intervening grace note remain one group.
     */
    private fun tupletNotations(planned: List<PlannedVoiceEvent>): Map<String, TupletNotation> {
        val columns = ArrayList<PlannedVoiceEvent>()
        var previousOnset: Long? = null
        for (item in planned) {
            val event = item.source.event
            if (event.grace || event.tuplet == null) continue
            if (previousOnset != item.onsetTicks) {
                columns += item
                previousOnset = item.onsetTicks
            }
        }
        val roles = LinkedHashMap<String, TupletNotation>()
        val graceOnsets = planned.asSequence()
            .filter { it.source.event.grace }
            .map { it.onsetTicks }
            .toSet()
        var index = 0
        while (index < columns.size) {
            val first = columns[index]
            val tuplet = first.source.event.tuplet!!
            var end = index + 1
            val limit = minOf(columns.size, index + tuplet.actual.coerceAtLeast(1))
            while (end < limit) {
                val next = columns[end]
                val nextTuplet = next.source.event.tuplet
                if (
                    nextTuplet?.actual != tuplet.actual ||
                    nextTuplet.normal != tuplet.normal ||
                    nextTuplet.bracket != tuplet.bracket
                ) {
                    break
                }
                if (tuplet.bracket == false && next.onsetTicks in graceOnsets) break
                val expected = first.onsetTicks + (end - index).toLong() * first.durationTicks
                if (next.onsetTicks != expected) break
                end++
            }
            if (end - 1 == index) {
                roles[first.source.event.id] = TupletNotation(true, true, tuplet.bracket)
            } else {
                roles[first.source.event.id] = TupletNotation(true, false, tuplet.bracket)
                val last = columns[end - 1]
                roles[last.source.event.id] = TupletNotation(false, true, tuplet.bracket)
            }
            index = end
        }
        return roles
    }

    private fun voiceOrder(token: String): Int = token.toIntOrNull() ?: Int.MAX_VALUE

    /**
     * RFC-2026-019: convert a printed normalized x in this measure to a tick.
     * Anchors are the measure's own event columns (bbox centre x ↔ onset
     * tick) in tick order; the map is piecewise linear between adjacent
     * columns and clamps to the first/last column tick outside them.
     */
    private fun hairpinTickForX(
        measureSources: List<SourceEvent>,
        x: Double,
        divisions: Long,
    ): Long? {
        val columns = LinkedHashMap<Long, Pair<Double, Double>>()
        for (source in measureSources) {
            val event = source.event
            val onset = rationalTicks(event.onset, divisions) ?: continue
            val centre = (event.bbox.x0 + event.bbox.x1) / 2.0
            val current = columns[onset]
            columns[onset] = if (current == null) {
                centre to centre
            } else {
                minOf(current.first, centre) to maxOf(current.second, centre)
            }
        }
        val cols = columns.entries.sortedBy { it.key }
            .map { it.key to (it.value.first + it.value.second) / 2.0 }
        if (cols.isEmpty()) return null
        if (x <= cols.first().second) return cols.first().first
        if (x >= cols.last().second) return cols.last().first
        for (i in 0 until cols.size - 1) {
            val a = cols[i]
            val b = cols[i + 1]
            if (x >= a.second && x <= b.second) {
                if (b.second <= a.second) return a.first
                val fraction = (x - a.second) / (b.second - a.second)
                return a.first + kotlin.math.round(fraction * (b.first - a.first)).toLong()
            }
        }
        return cols.last().first
    }

    private fun attributeState(attributes: com.guitarscore.core.recognition.contracts.LineAttributes): AttributeState =
        AttributeState(
            attributes.clef.sign, attributes.clef.line, attributes.clef.octaveChange,
            attributes.key.fifths, attributes.key.mode,
            attributes.time.beats, attributes.time.beatType,
        )

    /**
     * Smallest TPQ at or above the historical 480, a multiple of 480, and
     * divisible by every finite supplied duration/onset denominator.  Returns
     * null instead of rounding when exact representation exceeds 3840 TPQ.
     */
    private fun exactDivisions(sources: List<SourceEvent>): Long? {
        var lcm = DEFAULT_DIVISIONS
        fun include(text: String?) {
            if (text == null) return
            val slash = text.indexOf('/')
            if (slash < 0) return
            val denominator = text.substring(slash + 1).toLongOrNull() ?: return
            if (denominator <= 0) return
            var a = lcm
            var b = denominator
            while (b != 0L) {
                val remainder = a % b
                a = b
                b = remainder
            }
            lcm = lcm / a * denominator
        }
        for (source in sources) {
            include(source.event.duration)
            include(source.event.onset)
        }
        return if (lcm in DEFAULT_DIVISIONS..MAX_EXACT_DIVISIONS) lcm else null
    }

    /** Quarter-unit rational duration/onset -> exact integer ticks at [divisions] TPQ. */
    private fun rationalTicks(text: String?, divisions: Long): Long? {
        if (text == null) return null
        val slash = text.indexOf('/')
        val numer = (if (slash < 0) text else text.substring(0, slash)).toLongOrNull() ?: return null
        if (numer < 0) return null
        val denominator = if (slash < 0) 1L else text.substring(slash + 1).toLongOrNull() ?: return null
        if (denominator <= 0) return null
        val scaled = numer * divisions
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

    private fun formatTempoNumber(value: Double): String {
        val rounded = kotlin.math.round(value)
        return if (kotlin.math.abs(value - rounded) < 1e-9) rounded.toLong().toString() else value.toString()
    }

    /** MusicXML <sound tempo> is quarter notes per minute. */
    private fun quarterBpm(bpm: Double, beatUnit: String): Double = bpm * when (beatUnit) {
        "whole" -> 0.25
        "half" -> 0.5
        "quarter" -> 1.0
        "eighth" -> 2.0
        "16th" -> 4.0
        "32nd" -> 8.0
        "64th" -> 16.0
        else -> 1.0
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

/**
 * MusicXML grace tag for a recognized grace event (RFC-2026-012):
 * true writes `slash="yes"`, false writes `slash="no"`, and legacy unknown
 * (null) keeps a bare `<grace/>` instead of fabricating a slash value.
 */
/** MusicXML dynamics element names this adapter may write; everything else is rejected. */
internal val MUSIC_XML_DYNAMIC_SYMBOLS = setOf("p", "pp", "ppp", "mp", "mf", "f", "ff", "fff")

/**
 * MusicXML `<notations><articulations>` element names this adapter may write
 * (RFC-2026-016). Anything outside this fixed vocabulary is dropped rather
 * than injected into the XML; the current pixel producer only emits tenuto.
 */
internal val MUSIC_XML_ARTICULATION_SYMBOLS =
    setOf("tenuto", "staccato", "accent", "strong-accent", "marcato", "staccatissimo")

internal fun musicXmlArticulationSymbols(values: List<String>?): List<String> =
    values.orEmpty().filter { it in MUSIC_XML_ARTICULATION_SYMBOLS }.distinct()

internal fun musicXmlDynamicSymbol(dynamic: String?): String? =
    dynamic?.takeIf { it in MUSIC_XML_DYNAMIC_SYMBOLS }

internal fun musicXmlGraceTag(graceSlash: Boolean?): String = when (graceSlash) {
    true -> "<grace slash=\"yes\"/>"
    false -> "<grace slash=\"no\"/>"
    null -> "<grace/>"
}
