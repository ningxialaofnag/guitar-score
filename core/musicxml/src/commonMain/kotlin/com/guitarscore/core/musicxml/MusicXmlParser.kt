package com.guitarscore.core.musicxml

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.ExpressionText
import com.guitarscore.contract.Hairpin
import com.guitarscore.contract.TechniqueText
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.ChordFrame
import com.guitarscore.contract.ChordFrameBarre
import com.guitarscore.contract.ChordFrameString
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Glissando
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Part
import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreParser
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.Tick
import com.guitarscore.contract.TieState
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.VibratoTechnique
import com.guitarscore.contract.Voice
import com.guitarscore.contract.Volta
import com.guitarscore.contract.bridge.toContractTuning
import com.guitarscore.core.model.HarmonicNodes
import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning as ModelTuning

/**
 * MusicXML → 统一 [Score] 的解析器（契约 [ScoreParser] 的唯一实现）。
 *
 * ## 覆盖范围（第一版）
 *
 * 结构：`score-partwise` / `part-list` / `score-part` / `part` / `measure` /
 * `attributes`（`divisions` / `key` / `time` / `staves` / `clef` / `staff-details`）/
 * `note`（`rest` / `pitch` / `unpitched` / `chord` / `grace` / `duration` / `type` /
 * `dot` / `time-modification` / `accidental` / `tie` / `stem` / `beam` / `notations` /
 * `lyric` / `staff` / `voice`）/ `backup` / `forward` /
 * `direction`（`dynamics` / `rehearsal` / `metronome` / `words` / `segno` / `coda`）/
 * `sound`（`dacapo` / `dalsegno` / `tocoda` / `fine` / `segno` / `coda` / `tempo`）/
 * `barline`（`repeat` / `ending` / `segno` / `coda`）。
 *
 * ## 三处容易做错的地方（口径写死在这里）
 *
 * 1. **延音线与连音线分开（F-03）**：`<tie>` / `<tied>` 只写 [Event.tie]；
 *    `<slur>` 与 `<technical>` 的 hammer-on / pull-off / slide 只写 [Score.slurs]
 *    与 [Event.slur_ids]。同一跨度上两者同时出现时 technical 优先，避免重复建对象。
 * 2. **书写拼写 vs 发声音高**：`step/alter/octave/pitch_name` 保存谱面书写拼写；
 *    `pitch_midi` 是发声音高。`G2 + clef-octave-change=-1` 的移八度谱号让
 *    sounding = written - 12。`pitch_name` 必须写**书写音名**（书写 C5 →
 *    "C5"，而不是发音的 "C4"）：`core/layout` 的 `VerticalMapper.staffY` 优先
 *    按它定位，反推发声音名会让整页低一个八度。
 * 3. **八度谱号没有模型字段**：`<clef>` 原文进 `unparsed_nodes`（契约缺口），
 *    但它的 `clef-octave-change` 参与音高换算；导出按路径放回原文，所以往返稳定。
 *
 * ## H2：不丢节点
 *
 * 无法映射的元素一律进 [Score.unparsed_nodes]：父路径（XPath 风格、下标 1 起）、
 * 同父顺序（0 起）、原始片段（源文本 substring，不摘要）、原因。导出器按
 * `parent_path` 把片段放回父元素内（顺序按 `order_index`）。
 * `unparsed_nodes` 按 `(parent_path, order_index)` 排序，保证「解析 → 导出 → 解析」
 * 两次结果可直接逐字段比较。
 *
 * ## 错误策略
 *
 * 只有完全无法产出 [Score] 才抛 [ParseException]（空输入、截断、编码、无小节、
 * 损坏的 `.mxl`/MIDI）。可恢复的坏节点进 `unparsed_nodes`，不抛。
 */
class MusicXmlScoreParser : ScoreParser {

    override fun parse(bytes: ByteArray, format: ScoreFormat): Score {
        // 压缩 MusicXML 也是 MusicXML。先只取出 container.xml 声明的根文件，
        // 之后所有校验、哈希与往返都基于同一份未压缩 XML，不让两种来源分成两套结果。
        val musicXmlBytes = if (format == ScoreFormat.MUSICXML) {
            MusicXmlMxl.unwrapIfNeeded(bytes)
        } else {
            bytes
        }
        return MusicXmlImporter(musicXmlBytes, format).importScore()
    }
}

/** 契约 `ticks_per_quarter` 的建议值，也是导入时选择 tick 分辨率的下界。 */
internal const val DEFAULT_TICKS_PER_QUARTER: Int = 480

/** `ticks_per_quarter` 的契约上界（score.schema.json: 24..3840）。 */
internal const val MAX_TICKS_PER_QUARTER: Int = 3840

// ─────────────────────────────────────────────────────────────────────────────
// 导入流程
// ─────────────────────────────────────────────────────────────────────────────

private class MusicXmlImporter(
    private val bytes: ByteArray,
    private val format: ScoreFormat,
) {

    // ── 全局状态 ────────────────────────────────────────────────────────────

    private lateinit var source: String
    private lateinit var root: XmlElement
    private var ticksPerQuarter: Int = DEFAULT_TICKS_PER_QUARTER

    /** 未解析节点，按发现顺序暂存；最后按 (path, 发现顺序) 排序编号。 */
    private val pendingUnparsed = ArrayList<PendingUnparsed>()

    /** 延音链：key = "part:staff:midi" → tie_group_id。 */
    private val tieChains = LinkedHashMap<String, String>()

    /** 连音线跨度（slur + technical）；解析结束后统一去重、编号。 */
    private val slurSpans = ArrayList<SlurSpan>()

    /** 印刷滑音/滑奏线跨度（`<notations><glissando>`）；解析结束后统一编号。 */
    private val glissandoSpans = ArrayList<Pair<String, String>>()

    /** noteId → builder，用于把 Slur 引用回填到两端事件。 */
    private val buildersByNoteId = LinkedHashMap<String, EventBuilder>()

    /** technical 连音的 start/stop 栈。 */
    private val technicalStarts = LinkedHashMap<String, ArrayDeque<String>>()

    /**
     * 进行中的 wavy-line：value 为 true 表示这是 trill（同一音符带 `<trill-mark/>`），
     * false 表示 vibrato。MusicXML 的 wavy-line 没有深度/速度，H-15 只看是否非空。
     */
    private val activeWavyLines = HashMap<WavyLineKey, Boolean>()

    private val measureAccs = ArrayList<MeasureAccumulator>()
    private val partAccs = ArrayList<PartAccumulator>()

    private val keyByMeasure = LinkedHashMap<Int, KeySignature>()
    private val timeByMeasure = LinkedHashMap<Int, TimeSignature>()
    private val tempoMarks = ArrayList<TempoMark>()
    private val rehearsalMarks = ArrayList<RehearsalMark>()
    private val expressionTexts = ArrayList<ExpressionText>()
    private val harmonyMarks = ArrayList<HarmonyMark>()

    /** RFC-2026-019：进行中的 <wedge> start（按 MusicXML number 配对）与已配对跨度。 */
    private val pendingWedges = LinkedHashMap<String, PendingWedge>()
    private val hairpinSpans = ArrayList<Hairpin>()

    /** RFC-2026-023：进行中的 <dashes type="start">（按 MusicXML number 配对）与已配对跨度。 */
    private val pendingTechniqueTexts = LinkedHashMap<String, PendingTechniqueText>()
    private val techniqueTextSpans = ArrayList<TechniqueText>()

    private val rawRepeats = ArrayList<RepeatCandidate>()
    private val rawEndingRanges = ArrayList<EndingRange>()
    private val segnoMarkers = ArrayList<SegnoMarker>()
    private val codaMarkers = ArrayList<CodaMarker>()
    private val fineMarkers = ArrayList<Int>()
    private val replayJumps = ArrayList<ReplayJumpCandidate>()
    private val toCodaPoints = ArrayList<ToCodaCandidate>()

    /** 谱号八度位移：partIndex → (staffIndex → octaveChange)。 */
    private val clefShiftByPart = HashMap<Int, HashMap<Int, Int>>()

    private var parsedMeasures: Int = 0
    private var globalNoteOrder: Long = 0L

    // ── 入口 ────────────────────────────────────────────────────────────────

    fun importScore(): Score {
        checkFormatAndSize()
        val doc = parseXml()
        source = doc.source
        root = doc.root
        checkRoot()

        ticksPerQuarter = resolveTicksPerQuarter(collectDivisions(root))
        readHeader()

        val partListEl = root.child("part-list")
        val partEls = root.childrenOf("part")
        val scoreParts = partListEl?.childrenOf("score-part").orEmpty()
        if (partEls.isEmpty()) {
            throw ParseException(ParseErrorCode.NO_SCORE, "MusicXML 里没有任何 <part> 元素")
        }

        buildParts(partEls, scoreParts, partListEl)
        if (parsedMeasures == 0) {
            throw ParseException(ParseErrorCode.NO_SCORE, "MusicXML 里没有任何小节")
        }
        abandonPendingWedges()
        abandonPendingTechniqueTexts()
        inferOmittedAccidentals()

        // 先给 builder 回填 slur_ids，再 build 成不可变 Event；顺序反过来引用会丢。
        val slurs = assembleSlurs()
        val glissandos = assembleGlissandos()
        val misc = readMiscFields()
        val measures = applyFingeringSources(assembleMeasures(), misc)
        val repeats = assembleRepeats(measures.size)
        val scoreId = misc["guitarscore.score_id"] ?: ("mx-" + Sha256.hexDigest(bytes).take(32))
        val revision = misc["guitarscore.score_revision"]?.toLongOrNull()?.coerceAtLeast(1L) ?: 1L
        val capo = misc["guitarscore.capo"]?.toIntOrNull()?.coerceIn(0, 24) ?: 0

        return Score(
            version = CONTRACT_VERSION,
            score_id = scoreId,
            score_revision = revision,
            meta = readMeta(),
            source = ScoreSource(
                provenance = SourceProvenance.IMPORT,
                type = SourceType.MUSICXML,
                source_file_ref = null,
                musicxml_version = root.attr("version")?.trim()?.takeIf { it.isNotEmpty() },
                raw_assets = emptyList(),
            ),
            tuning = readTuning(misc),
            capo = capo,
            ticks_per_quarter = ticksPerQuarter,
            parts = partAccs.map { it.toPart() },
            measures = measures,
            playback_map = PlaybackStructure(
                repeats = repeats,
                voltas = assembleVoltas(measures.size, repeats),
                jumps = assembleJumps(measures.size),
            ),
            slurs = slurs,
            glissandos = glissandos,
            tempo_map = tempoMarks.sortedWith(
                compareBy({ it.measure_index }, { it.tick_in_measure }, { it.bpm }),
            ),
            key_signatures = keyByMeasure.values.sortedBy { it.measure_index },
            time_signatures = timeByMeasure.values.sortedBy { it.measure_index },
            rehearsal_marks = rehearsalMarks
                .distinctBy { it.measure_index to it.text }
                .sortedWith(compareBy({ it.measure_index }, { it.text })),
            expression_texts = expressionTexts
                .distinct()
                .sortedWith(compareBy({ it.measure_index }, { it.tick_in_measure }, { it.text })),
            hairpins = assembleHairpins(),
            technique_texts = assembleTechniqueTexts(),
            harmonies = harmonyMarks
                .distinct()
                .sortedWith(
                    compareBy(
                        { it.measure_index },
                        { it.tick_in_measure },
                        { it.text },
                        { it.kind },
                    ),
                ),
            revision_history = emptyList(),
            unparsed_nodes = buildUnparsedNodes(),
        )
    }

    /**
     * R132：恢复 [MusicXmlExporter] 写出的指法来源。键里的序号就是写盘时
     * 小节内 `<note>` 的顺序，解析时由 note_id 反查回同一音；坏键/坏值/找不到音
     * 一律忽略，不打断其余谱面。
     */
    private fun applyFingeringSources(
        measures: List<Measure>,
        misc: Map<String, String>,
    ): List<Measure> {
        val sources = LinkedHashMap<String, FingeringSource>()
        for ((name, wire) in misc) {
            if (!name.startsWith(FINGERING_SOURCE_PREFIX)) continue
            val match = FINGERING_SOURCE_KEY.matchEntire(name) ?: continue
            val source = FingeringSource.entries.firstOrNull { it.wire == wire } ?: continue
            val partIndex = match.groupValues[1].toIntOrNull() ?: continue
            val measureIndex = match.groupValues[2].toIntOrNull() ?: continue
            val seq = match.groupValues[3].toIntOrNull() ?: continue
            sources[noteId(partIndex, measureIndex, seq)] = source
        }
        if (sources.isEmpty()) return measures
        return measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            sources[event.note_id]?.let { event.copy(fingering_source = it) } ?: event
                        },
                    )
                },
            )
        }
    }

    // ── 补出记谱者省略的 <accidental> ───────────────────────────────────────

    /**
     * MusicXML 的 `<accidental>` 是可选元素；`<pitch><alter>` 才是绝对音高。
     * 源文件没写记号、但书写 alter 与该音在当前作用域下的期望值不一致时，
     * 按书写 alter 补出 `accidental_display`（口径与 `core/semantic` 的
     * `AccidentalResolver` 一致，见 [AccidentalInference] 的说明）。
     *
     * 必须跑在 [buildParts] 之后、`assembleMeasures` 之前：那时所有事件（含延音链）
     * 都已解析，但还没有 build 成不可变 [com.guitarscore.contract.Event]。
     *
     * 只补**缺**的记号：源文件写了的一律保留（含提醒性记号、以及与 alter 矛盾的源数据，
     * 后者交给 `validate` 报，导入层不改写源数据）。
     */
    private fun inferOmittedAccidentals() {
        if (measureAccs.isEmpty()) return
        val keys = keyByMeasure.values.sortedWith(compareBy({ it.measure_index }))
        // 书写顺序与 AccidentalResolver.orderedEventsOf 相同：
        // 小节升序，小节内 (onset, 装饰音优先, 声部, note_id)。
        val writtenOrder = measureAccs.flatMap { orderedBuildersOf(it) }
        // R5：每条延音链的链首（书写顺序第一个）。
        val tieChainFirst = LinkedHashMap<String, EventBuilder>()
        for (builder in writtenOrder) {
            val group = builder.tie?.tie_group_id ?: continue
            tieChainFirst.getOrPut(group) { builder }
        }

        // note_id → 解析后的最终 alter，供下一小节的延音链播种。
        val resolvedAlter = HashMap<String, Int>()

        for (acc in measureAccs) {
            val measureIndex = acc.index
            val fifths = AccidentalInference.fifthsAt(keys, measureIndex)
            val state = HashMap<AccidentalScopeKey, Int>()
            val ordered = orderedBuildersOf(acc)

            // R5：跨小节延音线在终点所在小节开头把链首的 alter 种进状态。
            for (builder in ordered) {
                val tie = builder.tie ?: continue
                if (!tie.is_tie_stop) continue
                val stepIndex = builder.stepIndex ?: continue
                val octave = builder.octave ?: continue
                val first = tieChainFirst[tie.tie_group_id] ?: continue
                if (first.measureIndex >= measureIndex) continue
                val carried = resolvedAlter[first.noteId] ?: continue
                val key = AccidentalScopeKey(stepIndex, octave)
                if (state.containsKey(key)) continue
                state[key] = carried
            }

            for (builder in ordered) {
                // 休止符没有音高，不参与作用域（与 AccidentalResolver 一致）。
                if (builder.isRest) continue
                val stepIndex = builder.stepIndex ?: continue
                val octave = builder.octave ?: continue
                val key = AccidentalScopeKey(stepIndex, octave)
                val previous = state[key]
                val expected = previous ?: AccidentalInference.keyAlterOf(stepIndex, fifths)
                val writtenSymbol = builder.accidentalDisplay
                    ?.let { AccidentalInference.absoluteAlterOf(it) }

                if (writtenSymbol != null) {
                    // 源文件写了记号：保留原样，并让它覆盖本小节的状态（R4）。
                    state[key] = writtenSymbol
                    resolvedAlter[builder.noteId] = writtenSymbol
                    continue
                }
                if (builder.alter != expected) {
                    // 记谱者的省略：补出显式记号，并让它像写出来的一样参与后续继承。
                    val inferred = AccidentalInference.displayOfAlter(builder.alter)
                    if (inferred != null) {
                        builder.accidentalDisplay = inferred
                        state[key] = builder.alter
                        resolvedAlter[builder.noteId] = builder.alter
                        continue
                    }
                }
                // alter 与作用域值一致：不需要记号，也不改状态。
                resolvedAlter[builder.noteId] = expected
            }
        }
    }

    /** 小节内事件的解析顺序：`onset → 装饰音优先 → 声部 → note_id`（与语义层同口径）。 */
    private fun orderedBuildersOf(acc: MeasureAccumulator): List<EventBuilder> {
        val indexed = ArrayList<IndexedBuilder>()
        acc.voices.forEachIndexed { voiceIndex, voice ->
            for (builder in voice.events) indexed += IndexedBuilder(voiceIndex, builder)
        }
        indexed.sortWith(
            compareBy<IndexedBuilder>(
                { it.builder.onsetTick },
                { if (it.builder.isGrace) 0 else 1 },
                { it.voiceIndex },
                { it.builder.noteId },
            ),
        )
        return indexed.map { it.builder }
    }

    // ── 输入校验 / XML ──────────────────────────────────────────────────────

    private fun checkFormatAndSize() {
        if (format != ScoreFormat.MUSICXML) {
            throw ParseException(
                ParseErrorCode.INVALID_FORMAT,
                "不支持：本实现只接受 MusicXML（format=musicxml），收到 format=${format.wire}。" +
                    "MIDI 与图片通道不属于 ScoreParser 的 MusicXML 实现。",
            )
        }
        if (bytes.isEmpty()) {
            throw ParseException(ParseErrorCode.INVALID_FORMAT, "空输入：0 字节")
        }
        if (bytes.size > XmlLite.MAX_BYTES) {
            throw ParseException(
                ParseErrorCode.TOO_LARGE,
                "输入 ${bytes.size} 字节，超过 MusicXML 硬上限 ${XmlLite.MAX_BYTES}",
            )
        }
        if (looksLikeZip(bytes)) {
            throw ParseException(
                ParseErrorCode.INVALID_FORMAT,
                "输入仍是 ZIP 容器（PK 头）；压缩 MusicXML 的根文件不是可读取的 MusicXML。",
            )
        }
        if (looksLikeMidi(bytes)) {
            throw ParseException(
                ParseErrorCode.INVALID_FORMAT,
                "不支持：输入是 MIDI（MThd 头）；MusicXML 解析器不处理 MIDI。",
            )
        }
    }

    private fun parseXml(): XmlDocument =
        try {
            XmlLite.parse(bytes)
        } catch (e: XmlSyntaxException) {
            val code = when (e.kind) {
                XmlErrorKind.INVALID -> ParseErrorCode.INVALID_FORMAT
                XmlErrorKind.TRUNCATED -> ParseErrorCode.TRUNCATED
                XmlErrorKind.ENCODING -> ParseErrorCode.ENCODING
                XmlErrorKind.TOO_LARGE -> ParseErrorCode.TOO_LARGE
            }
            throw ParseException(code, e.message ?: "XML 解析失败", charOffsetToByteOffset(e.charOffset), e)
        }

    private fun charOffsetToByteOffset(charOffset: Int): Long? {
        if (charOffset < 0) return null
        // XML/解码阶段就失败时 source 还没赋值，此时只能给 null（契约允许 offset 未知）。
        if (!this::source.isInitialized) return null
        val safe = charOffset.coerceAtMost(source.length)
        return source.substring(0, safe).encodeToByteArray().size.toLong()
    }

    private fun checkRoot() {
        when (root.localName) {
            "score-partwise" -> Unit
            "score-timewise" -> throw ParseException(
                ParseErrorCode.UNSUPPORTED_VERSION,
                "不支持：score-timewise（按时间排列的 MusicXML 变体）；请导出为 score-partwise。",
            )

            "opus" -> throw ParseException(
                ParseErrorCode.NO_SCORE,
                "输入是 <opus> 合集清单，不含乐谱内容",
            )

            else -> throw ParseException(
                ParseErrorCode.INVALID_FORMAT,
                "根元素是 <${root.qname}>，不是 MusicXML 的 <score-partwise>",
            )
        }
    }

    // ── tick 分辨率 ─────────────────────────────────────────────────────────

    private fun collectDivisions(el: XmlElement, out: MutableSet<Int> = LinkedHashSet()): Set<Int> {
        if (el.localName == "divisions") {
            el.trimmedText.toIntOrNull()?.let { if (it > 0) out += it }
        }
        for (child in el.children) collectDivisions(child, out)
        return out
    }

    // ── 声部与小节 ──────────────────────────────────────────────────────────

    private fun buildParts(
        partEls: List<XmlElement>,
        scoreParts: List<XmlElement>,
        partListEl: XmlElement?,
    ) {
        val infoById = LinkedHashMap<String, PartInfo>()
        scoreParts.forEachIndexed { index, sp ->
            val id = sp.attr("id")?.trim().orEmpty().ifEmpty { "P${index + 1}" }
            val name = sp.textOf("part-name").orEmpty().ifEmpty { id }
            val instrument = sp.child("score-instrument")?.textOf("instrument-name").orEmpty()
            infoById[id] = PartInfo(id = id, name = name, instrument = instrument)
            val path = pathScorePart(index)
            for (child in sp.children) {
                when (child.localName) {
                    "part-name" -> Unit
                    "score-instrument" -> for (ic in child.children) {
                        if (ic.localName != "instrument-name") {
                            recordUnparsed(
                                path,
                                ic,
                                "score-instrument 的子元素没有模型字段（Part.instrument 只存乐器名）",
                            )
                        }
                    }

                    else -> recordUnparsed(
                        path,
                        child,
                        "score-part 的子元素没有模型字段（名称/乐器之外的信息）",
                    )
                }
            }
        }

        val used = BooleanArray(partEls.size)
        val ordered = ArrayList<Pair<PartInfo, XmlElement?>>()
        if (scoreParts.isNotEmpty()) {
            for (info in infoById.values) {
                val index = partEls.indices.firstOrNull { i -> !used[i] && partIdOf(partEls[i]) == info.id } ?: -1
                if (index >= 0) {
                    used[index] = true
                    ordered += info to partEls[index]
                } else {
                    ordered += info to null
                }
            }
        }
        partEls.forEachIndexed { index, el ->
            if (!used[index]) {
                // <part> 没有 id 时给一个稳定的兜底 id：Part.part_id 的 schema 要求非空。
                val id = partIdOf(el).ifEmpty { "P${ordered.size + 1}" }
                ordered += (infoById[id] ?: PartInfo(id = id, name = id, instrument = "")) to el
            }
        }

        if (partListEl != null) {
            for (child in partListEl.children) {
                if (child.localName == "score-part") continue
                recordUnparsed(
                    pathPartList(),
                    child,
                    "part-list/${child.localName}（谱表括号组等）没有模型字段",
                )
            }
        }

        ordered.forEachIndexed { partIndex, pair ->
            val acc = PartAccumulator(partIndex = partIndex, info = pair.first)
            partAccs += acc
            pair.second?.let { parsePart(acc, it) }
        }
    }

    private fun parsePart(part: PartAccumulator, partEl: XmlElement) {
        val path = pathPart(part.partIndex)
        for (child in partEl.children) {
            if (child.localName != "measure") {
                recordUnparsed(path, child, "part 下除 measure 外的元素没有模型字段")
            }
        }
        val state = PartState()
        val measureEls = partEl.childrenOf("measure")
        measureEls.forEachIndexed { measureIndex, measureEl ->
            while (measureAccs.size <= measureIndex) {
                measureAccs += MeasureAccumulator(index = measureAccs.size)
            }
            parseMeasure(part, measureAccs[measureIndex], state, measureEl, measureIndex)
            part.measureCount = measureIndex + 1
            parsedMeasures = maxOf(parsedMeasures, measureAccs.size)
        }
        part.staffCount = state.staves.coerceIn(1, 2)
        part.measuredTuning = state.tuning
    }

    private fun parseMeasure(
        part: PartAccumulator,
        acc: MeasureAccumulator,
        state: PartState,
        measureEl: XmlElement,
        measureIndex: Int,
    ) {
        val number = measureEl.attr("number")?.trim().orEmpty().ifEmpty { (measureIndex + 1).toString() }
        if (acc.number == null) acc.number = number

        val measurePath = pathMeasure(part.partIndex, measureIndex)
        val cursor = Cursor()
        val voiceMap = LinkedHashMap<VoiceKey, VoiceAccumulator>()
        val pendingDynamics = ArrayList<PendingDynamics>()
        val beamState = HashMap<VoiceKey, BeamState?>()
        val suspiciousBeams = HashMap<String, Pair<String, XmlElement>>()

        for (child in measureEl.children) {
            when (child.localName) {
                "attributes" -> handleAttributes(
                    child, part, state, measureIndex, "$measurePath/attributes",
                    notesEmitted = cursor.noteSeq > 0,
                )

                "note" -> {
                    cursor.noteSeq += 1
                    handleNote(
                        note = child,
                        part = part,
                        state = state,
                        measureIndex = measureIndex,
                        measurePath = measurePath,
                        seq = cursor.noteSeq,
                        cursor = cursor,
                        voiceMap = voiceMap,
                        pendingDynamics = pendingDynamics,
                        beamState = beamState,
                        suspiciousBeams = suspiciousBeams,
                    )
                }

                "backup" -> {
                    val ticks = durationTicks(child, state.divisions)
                    cursor.cursor = (cursor.cursor - ticks).coerceAtLeast(0L)
                    cursor.lastNoteOnset = cursor.cursor
                }

                "forward" -> {
                    cursor.cursor += durationTicks(child, state.divisions)
                    cursor.lastNoteOnset = cursor.cursor
                }

                "direction" -> handleDirection(
                    child, measureIndex, measurePath, cursor, pendingDynamics,
                )

                "harmony" -> handleHarmony(
                    child, measureIndex, measurePath, cursor, state,
                )

                "sound" -> handleSound(child, measureIndex, cursor.cursor)
                "barline" -> handleBarline(child, part, measureIndex, measurePath)
                "print" -> recordUnparsed(
                    measurePath,
                    child,
                    "print（排版/分页/换行指令）没有模型字段；H2 要求保留原文",
                )

                else -> recordUnparsed(measurePath, child, "measure 的未知子元素")
            }
        }

        var contentEnd = 0L
        for (voice in voiceMap.values) {
            for (builder in voice.events) {
                contentEnd = maxOf(contentEnd, builder.onsetTick + builder.durationTick)
            }
        }
        acc.contentEnd = maxOf(acc.contentEnd, contentEnd)

        // 单音 beam 组（begin 后没有 end）无法用 beam_group_id 表达，退回未解析片段。
        for ((groupId, entry) in suspiciousBeams) {
            val members = voiceMap.values.sumOf { voice -> voice.events.count { it.beamGroupId == groupId } }
            val values = beamValues(voiceMap, groupId)
            if (members < 2 || values.size < 2) {
                for (voice in voiceMap.values) {
                    for (builder in voice.events) {
                        if (builder.beamGroupId == groupId) builder.beamGroupId = null
                    }
                }
                recordUnparsed(entry.first, entry.second, "beam 组不含 begin..end（只有 1 个音或钩形符尾），无法表达")
            }
        }

        applyDynamics(voiceMap, pendingDynamics)
        markChordGroups(voiceMap)

        for (voice in voiceMap.values) acc.voices += voice
    }

    private fun beamValues(voiceMap: Map<VoiceKey, VoiceAccumulator>, groupId: String): Set<String> =
        voiceMap.values.flatMap { voice ->
            voice.events.filter { it.beamGroupId == groupId }.map { it.noteId }
        }.toSet()

    // ── attributes ──────────────────────────────────────────────────────────

    private fun handleAttributes(
        el: XmlElement,
        part: PartAccumulator,
        state: PartState,
        measureIndex: Int,
        attributesPath: String,
        notesEmitted: Boolean,
    ) {
        for (child in el.children) {
            when (child.localName) {
                "divisions" -> child.trimmedText.toIntOrNull()?.let { if (it > 0) state.divisions = it }
                "key" -> handleKey(child, measureIndex, attributesPath)
                "time" -> handleTime(child, measureIndex, attributesPath)
                "staves" -> {
                    val staves = child.trimmedText.toIntOrNull() ?: 1
                    if (staves > 2) {
                        recordUnparsed(
                            attributesPath,
                            child,
                            "staves=$staves 超出模型上限 2（Part.staff_count ≤ 2）；按 2 处理并保留原文",
                        )
                        state.staves = 2
                    } else {
                        state.staves = staves.coerceAtLeast(1)
                    }
                }

                "clef" -> {
                    handleClef(child, part, notesEmitted)
                    recordUnparsed(
                        attributesPath,
                        child,
                        "Score 没有谱号集合（contracts/idl/Model.kt 无 clef 字段）；" +
                            "已解析 sign/line/clef-octave-change 参与音高换算，原文保留以便往返",
                    )
                }

                "staff-details" -> handleStaffDetails(child, state, attributesPath)
                "transpose", "directive", "measure-style", "for-part", "part-symbol", "instruments" ->
                    recordUnparsed(
                        attributesPath,
                        child,
                        "attributes/${child.localName} 没有模型字段（相关语义未建模）",
                    )

                else -> recordUnparsed(attributesPath, child, "attributes 的未知子元素")
            }
        }
    }

    private fun handleKey(el: XmlElement, measureIndex: Int, attributesPath: String) {
        val fifths = el.textOf("fifths")?.toIntOrNull()
        val modeText = el.textOf("mode")?.lowercase()
        if (fifths == null || fifths !in -7..7) {
            recordUnparsed(attributesPath, el, "key 的 fifths 缺失或超出 -7..7；无法映射为 KeySignature")
            return
        }
        if (modeText != null && modeText != "major" && modeText != "minor") {
            recordUnparsed(attributesPath, el, "key/mode=\"$modeText\" 不是 major/minor；无法映射")
            return
        }
        val mode = if (modeText == "minor") KeyMode.MINOR else KeyMode.MAJOR
        val signature = KeySignature(measure_index = measureIndex, fifths = fifths, mode = mode)
        val existing = keyByMeasure[measureIndex]
        when {
            existing == null -> keyByMeasure[measureIndex] = signature
            existing == signature -> Unit
            else -> recordUnparsed(
                attributesPath,
                el,
                "同一小节的其他声部声明了不同调号（${fifths}/${mode.wire} vs " +
                    "${existing.fifths}/${existing.mode.wire}）；Score.key_signatures 没有 part 字段",
            )
        }
    }

    private fun handleTime(el: XmlElement, measureIndex: Int, attributesPath: String) {
        val beatsEls = el.childrenOf("beats")
        val beatTypeEls = el.childrenOf("beat-type")
        if (beatsEls.isEmpty() || beatsEls.size != beatTypeEls.size) {
            recordUnparsed(attributesPath, el, "time 的 beats/beat-type 不成对；无法映射")
            return
        }
        val pairs = beatsEls.indices.map { i ->
            (beatsEls[i].trimmedText.toIntOrNull() ?: -1) to
                (beatTypeEls[i].trimmedText.toIntOrNull() ?: -1)
        }
        if (pairs.any { (b, bt) -> b !in 1..64 || bt !in setOf(1, 2, 4, 8, 16, 32, 64) }) {
            recordUnparsed(attributesPath, el, "time 的 beats/beat-type 超出模型范围；无法映射")
            return
        }
        if (pairs.size > 1) {
            val allSameBeatType = pairs.map { it.second }.distinct().size == 1
            if (allSameBeatType) {
                recordUnparsed(
                    attributesPath,
                    el,
                    "复合拍号（${pairs.joinToString("+") { "${it.first}/${it.second}" }}）合并为 " +
                        "${pairs.sumOf { it.first }}/${pairs.first().second}；分组信息没有字段",
                )
            } else {
                recordUnparsed(attributesPath, el, "多个不同分母的拍号无法映射为单个 TimeSignature")
                return
            }
        }
        val beats = if (pairs.size > 1) pairs.sumOf { it.first } else pairs.first().first
        val beatType = pairs.first().second
        val signature = TimeSignature(measure_index = measureIndex, beats = beats, beat_type = beatType)
        val existing = timeByMeasure[measureIndex]
        when {
            existing == null -> timeByMeasure[measureIndex] = signature
            existing == signature -> Unit
            else -> recordUnparsed(
                attributesPath,
                el,
                "同一小节的其他声部声明了不同拍号；Score.time_signatures 没有 part 字段",
            )
        }
    }

    private fun handleClef(el: XmlElement, part: PartAccumulator, notesEmitted: Boolean) {
        val number = el.attr("number")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val sign = el.textOf("sign")?.uppercase()
        val octaveChange = el.textOf("clef-octave-change")?.toIntOrNull() ?: 0
        if (sign != null && sign !in setOf("G", "F", "C", "PERCUSSION", "TAB")) return
        if (octaveChange !in -3..3) return
        // 小节中途换谱号：模型没有位置字段；为了让「解析→导出→解析」自洽，
        // 只让小节开头（还没有音符）的谱号参与音高换算。已知限制，见汇报。
        if (notesEmitted) return
        clefShiftByPart.getOrPut(part.partIndex) { HashMap() }[number - 1] = octaveChange
    }

    private fun handleStaffDetails(el: XmlElement, state: PartState, attributesPath: String) {
        for (child in el.children) {
            when (child.localName) {
                "staff-tuning" -> {
                    val line = child.attr("line")?.toIntOrNull()
                    val stepIndex = child.textOf("tuning-step")?.let { PitchCodec.stepIndex(it) }
                    val alter = child.textOf("tuning-alter")?.toIntOrNull() ?: 0
                    val octave = child.textOf("tuning-octave")?.toIntOrNull()
                    val midi = if (line in 1..6 && stepIndex != null && octave != null) {
                        PitchCodec.midiOf(stepIndex, alter, octave)
                    } else {
                        null
                    }
                    if (line == null || line !in 1..6 || midi == null) {
                        recordUnparsed(
                            "$attributesPath/staff-details",
                            child,
                            "staff-tuning 的 line/step/octave 不完整或音高超出 MIDI 0..127；无法映射",
                        )
                    } else {
                        state.tuning[line] = midi
                    }
                }

                else -> recordUnparsed(
                    "$attributesPath/staff-details",
                    child,
                    "staff-details/${child.localName} 没有模型字段（TAB 线数、把位标记等）",
                )
            }
        }
    }

    // ── note ────────────────────────────────────────────────────────────────

    @Suppress("LongParameterList", "LongMethod")
    private fun handleNote(
        note: XmlElement,
        part: PartAccumulator,
        state: PartState,
        measureIndex: Int,
        measurePath: String,
        seq: Int,
        cursor: Cursor,
        voiceMap: MutableMap<VoiceKey, VoiceAccumulator>,
        pendingDynamics: MutableList<PendingDynamics>,
        beamState: MutableMap<VoiceKey, BeamState?>,
        suspiciousBeams: MutableMap<String, Pair<String, XmlElement>>,
    ) {
        val notePath = "$measurePath/note[$seq]"
        val noteId = noteId(part.partIndex, measureIndex, seq)
        val isChord = note.child("chord") != null
        val graceElement = note.child("grace")
        val isGrace = graceElement != null
        val isCue = note.child("cue") != null

        val staffIndex = resolveStaffIndex(note, notePath)
        val voiceString = note.textOf("voice") ?: "1"
        val voiceKey = VoiceKey(part.partIndex, voiceString, staffIndex)

        val onset = if (isChord) cursor.lastNoteOnset else cursor.cursor
        if (!isChord && !isGrace) {
            cursor.lastNoteOnset = onset
            cursor.cursor += 0L
        }

        // ── 时值 ──
        val durationUnits = note.textOf("duration")?.toLongOrNull()
        val rawTicks = durationUnits?.let { ticksOf(it, state.divisions) }
        val notated = notatedTicks(note)
        // 印刷的附点个数（L-D6d / 契约 1.1.0 Event.dots）：直接数 <dot/> 子元素。
        // 无法与 type/duration 对齐时仍如实记录印刷信息，同时按既有规则把原始
        // <type>/<dot> 片段放进 unparsed_nodes；导出时由片段路径写回，避免重复。
        val printedDots = note.childrenOf("dot").size
        if (!isGrace && rawTicks != null && rawTicks > 0L && notated != null && notated != rawTicks) {
            note.child("type")?.let {
                recordUnparsed(
                    notePath,
                    it,
                    "type/dot/time-modification 推得时值 $notated 与 <duration> $rawTicks 不一致；" +
                        "按 duration 处理并保留原文",
                )
            }
            for (dot in note.childrenOf("dot")) {
                recordUnparsed(notePath, dot, "与 <type> 一起无法与 duration 对齐的附点")
            }
            note.child("time-modification")?.let {
                recordUnparsed(notePath, it, "与 <type> 一起无法与 duration 对齐的连音记号")
            }
        }
        // L-D6l / 契约 1.2.0：装饰音的 <type> 与 <grace slash>。
        // 装饰音 duration_tick 恒为 0，无法从时值反推类型；解析时直接保存印刷类型
        // 与斜杠语义，排版层据此画符尾/是否画斜杠。非装饰音两个字段恒为 null。
        val graceType: String? = if (isGrace) {
            note.child("type")?.let { typeElement ->
                val raw = typeElement.trimmedText.lowercase()
                if (raw in GRACE_NOTE_TYPES) {
                    raw
                } else {
                    recordUnparsed(
                        notePath,
                        typeElement,
                        "装饰音 type=\"${typeElement.trimmedText}\" 无对应模型值；装饰音类型缺失",
                    )
                    null
                }
            }
        } else {
            null
        }
        val graceSlash: Boolean? = if (isGrace) {
            when (val slashAttr = graceElement.attr("slash")) {
                // MusicXML 规范：slash 属性缺省即 no。
                null -> false
                "yes" -> true
                "no" -> false
                else -> {
                    recordUnparsed(
                        notePath,
                        graceElement,
                        "grace slash=\"$slashAttr\" 无对应模型值；按未携带处理",
                    )
                    null
                }
            }
        } else {
            null
        }
        val durationTick = when {
            isGrace -> 0L
            rawTicks != null -> rawTicks
            notated != null -> notated
            else -> 0L
        }
        if (!isChord && !isGrace) cursor.cursor += durationTick

        // voiceMap 的插入顺序 = 声部首次出现的顺序，也就是 voice_index 的分配顺序。
        val voice = voiceMap.getOrPut(voiceKey) {
            VoiceAccumulator(partId = part.info.id, staffIndex = staffIndex)
        }

        // ── 音高 ──
        val restEl = note.child("rest")
        val unpitchedEl = note.child("unpitched")
        val pitchEl = note.child("pitch")
        var isRest = restEl != null
        var stepIndex: Int? = null
        var alter = 0
        var octave: Int? = null
        var pitchMidi: Int? = null

        if (isRest && pitchEl != null) {
            recordUnparsed(notePath, pitchEl, "休止符同时带 <pitch>；按休止处理并保留原文")
        } else if (isRest && unpitchedEl != null) {
            recordUnparsed(
                notePath,
                unpitchedEl,
                "无音高音符（unpitched）在统一模型里只能落成休止；原片段保留",
            )
        } else if (!isRest && pitchEl != null) {
            val stepText = pitchEl.textOf("step")
            val parsedStep = stepText?.let { PitchCodec.stepIndex(it) }
            val parsedAlter = pitchEl.textOf("alter")?.toIntOrNull() ?: 0
            val parsedOctave = pitchEl.textOf("octave")?.toIntOrNull()
            val invalid = parsedStep == null || parsedOctave == null ||
                parsedOctave !in -1..9 || parsedAlter !in -2..2
            if (invalid) {
                recordUnparsed(
                    notePath,
                    pitchEl,
                    "pitch 的 step/alter/octave 不完整或越界" +
                        "（step=$stepText alter=$parsedAlter octave=$parsedOctave）；按休止处理并保留原文",
                )
                isRest = true
            } else {
                val written = PitchCodec.midiOf(parsedStep, parsedAlter, parsedOctave)
                if (written == null) {
                    recordUnparsed(notePath, pitchEl, "书写音高超出 MIDI 0..127；按休止处理")
                    isRest = true
                } else {
                    val shift = clefShiftByPart[part.partIndex]?.get(staffIndex) ?: 0
                    val sounding = written + 12 * shift
                    if (sounding in 0..127) {
                        stepIndex = parsedStep
                        alter = parsedAlter
                        octave = parsedOctave
                        pitchMidi = sounding
                    } else {
                        recordUnparsed(
                            notePath,
                            pitchEl,
                            "发声音高 $sounding 超出 MIDI 0..127（谱号八度位移 $shift）；按休止处理",
                        )
                        isRest = true
                    }
                }
            }
        } else if (!isRest && unpitchedEl != null) {
            recordUnparsed(
                notePath,
                unpitchedEl,
                "无音高音符（unpitched）在统一模型里只能落成休止；原片段保留",
            )
            isRest = true
        } else if (!isRest && pitchEl == null) {
            recordUnparsed(
                measurePath,
                note,
                "note 既没有 <pitch> 也没有 <rest>/<unpitched>；无法映射为事件，整条保留",
            )
            return
        }

        if (isCue) {
            note.child("cue")?.let { recordUnparsed(notePath, it, "cue（提示音）没有模型字段；按普通音解析") }
        }
        // 休止符的 display-step/display-octave（决定休止符画在哪条线）没有模型字段。
        restEl?.children?.forEach { child ->
            recordUnparsed(
                "$notePath/rest",
                child,
                "rest/${child.localName}（休止符显示位置）没有模型字段",
            )
        }

        var accidentalDisplay: AccidentalDisplay? = null
        note.child("accidental")?.let { accidental ->
            val wire = PitchCodec.ACCIDENTALS[accidental.trimmedText]
            if (wire == null) {
                recordUnparsed(notePath, accidental, "accidental=\"${accidental.trimmedText}\" 无对应枚举值")
            } else {
                accidentalDisplay = AccidentalDisplay.valueOf(
                    when (wire) {
                        "natural" -> "NATURAL"
                        "sharp" -> "SHARP"
                        "flat" -> "FLAT"
                        "double_sharp" -> "DOUBLE_SHARP"
                        "double_flat" -> "DOUBLE_FLAT"
                        else -> "NATURAL"
                    },
                )
            }
        }

        val tie = parseTieState(note, notePath, part.partIndex, staffIndex, noteId, pitchMidi, isRest)

        val builder = EventBuilder(
            noteId = noteId,
            seq = seq,
            order = globalNoteOrder++,
            measureIndex = measureIndex,
            partIndex = part.partIndex,
            staffIndex = staffIndex,
            voiceKey = voiceKey,
            onsetTick = onset,
            durationTick = if (isGrace) 0L else durationTick,
            isRest = isRest,
            isGrace = isGrace,
            openMidiByString = (1..6).associateWith { stringId ->
                state.tuning[stringId] ?: STANDARD_OPEN_MIDI_BY_STRING.getValue(stringId)
            },
        )
        builder.stepIndex = stepIndex
        builder.alter = alter
        builder.octave = octave
        builder.pitchMidi = pitchMidi
        builder.accidentalDisplay = accidentalDisplay
        builder.tie = tie
        builder.dots = printedDots
        builder.graceType = graceType
        builder.graceSlash = graceSlash
        builder.chordGroupId = if (isChord) cursor.lastNonChordNoteId ?: noteId else noteId
        if (!isChord) cursor.lastNonChordNoteId = noteId
        note.child("grace")?.attr("steal-time-previous")?.toDoubleOrNull()?.let {
            builder.graceStealTime = it.coerceIn(0.0, 1.0)
        }

        handleNoteChildren(note, builder, notePath, beamState, suspiciousBeams)
        applyWavyLineState(builder, isChord)

        voice.events += builder
        buildersByNoteId[noteId] = builder
    }

    private fun resolveStaffIndex(note: XmlElement, notePath: String): Int {
        val staffText = note.textOf("staff") ?: return 0
        val number = staffText.toIntOrNull()
        if (number != null && number in 1..2) return number - 1
        note.child("staff")?.let {
            recordUnparsed(notePath, it, "staff=\"$staffText\" 超出模型 staff_index 0..1")
        }
        return 0
    }

    private fun parseTieState(
        note: XmlElement,
        notePath: String,
        partIndex: Int,
        staffIndex: Int,
        noteId: String,
        pitchMidi: Int?,
        isRest: Boolean,
    ): TieState? {
        if (isRest) {
            for (tieEl in note.childrenOf("tie")) {
                recordUnparsed(notePath, tieEl, "休止符上的 <tie> 没有语义；保留原文")
            }
            return null
        }
        var isStart = false
        var isStop = false
        for (el in note.childrenOf("tie")) {
            when (el.attr("type")) {
                "start" -> isStart = true
                "stop" -> isStop = true
                "continue" -> {
                    isStart = true
                    isStop = true
                }

                else -> recordUnparsed(notePath, el, "tie/type=\"${el.attr("type")}\" 无法识别")
            }
        }
        for (notations in note.childrenOf("notations")) {
            for (tied in notations.childrenOf("tied")) {
                when (tied.attr("type")) {
                    "start" -> isStart = true
                    "stop" -> isStop = true
                    "continue" -> {
                        isStart = true
                        isStop = true
                    }

                    else -> recordUnparsed(notePath, tied, "tied/type=\"${tied.attr("type")}\" 无法识别")
                }
            }
        }
        if (!isStart && !isStop) return null
        val midi = pitchMidi ?: return null
        val key = "$partIndex:$staffIndex:$midi"
        val resolved = when {
            isStart && isStop -> tieChains.getOrPut(key) { "t$noteId" }
            isStart -> "t$noteId".also { tieChains[key] = it }
            else -> tieChains.remove(key) ?: "t$noteId"
        }
        return TieState(is_tie_start = isStart, is_tie_stop = isStop, tie_group_id = resolved)
    }

    private fun handleNoteChildren(
        note: XmlElement,
        builder: EventBuilder,
        notePath: String,
        beamState: MutableMap<VoiceKey, BeamState?>,
        suspiciousBeams: MutableMap<String, Pair<String, XmlElement>>,
    ) {
        note.child("stem")?.let { stem ->
            when (stem.trimmedText) {
                "up" -> builder.stemDirection = StemDirection.UP
                "down" -> builder.stemDirection = StemDirection.DOWN
                else -> recordUnparsed(notePath, stem, "stem=\"${stem.trimmedText}\" 无对应枚举值")
            }
        }

        val beams = note.childrenOf("beam")
        if (beams.isNotEmpty()) {
            val primary = beams.firstOrNull { (it.attr("number") ?: "1") == "1" } ?: beams.first()
            val value = primary.trimmedText
            val voiceKey = builder.voiceKey
            val fallbackId = "b${builder.partIndex + 1}-${builder.measureIndex}-${builder.seq}"
            when (value) {
                "begin" -> {
                    beamState[voiceKey] = BeamState(fallbackId)
                    builder.beamGroupId = fallbackId
                    suspiciousBeams[fallbackId] = notePath to primary
                }

                "continue" -> {
                    val state = beamState[voiceKey] ?: BeamState(fallbackId).also { beamState[voiceKey] = it }
                    builder.beamGroupId = state.groupId
                    suspiciousBeams[state.groupId] = notePath to primary
                }

                "end" -> {
                    val state = beamState[voiceKey] ?: BeamState(fallbackId)
                    builder.beamGroupId = state.groupId
                    suspiciousBeams[state.groupId] = notePath to primary
                    beamState[voiceKey] = null
                }

                else -> recordUnparsed(notePath, primary, "beam=\"$value\"（钩形/未知值）无法表达")
            }
        }

        for (notations in note.childrenOf("notations")) {
            for (child in notations.children) {
                when (child.localName) {
                    "slur" -> handleSlurElement(child, builder, notePath)
                    "glissando" -> handleGlissandoElement(child, builder, notePath)
                    "tied" -> Unit
                    "articulations" -> for (articulation in child.children) {
                        builder.articulations += articulation.localName
                    }

                    "ornaments" -> for (ornament in child.children) {
                        builder.ornaments += ornament.localName
                        if (ornament.localName == "wavy-line") {
                            val type = ornament.attr("type")
                            if (type != null) {
                                builder.wavyLines += WavyLineEvent(
                                    type = type,
                                    number = ornament.attr("number") ?: "1",
                                )
                            }
                        }
                    }

                    "technical" -> handleTechnical(child, builder, notePath)
                    "dynamics" -> child.children.firstOrNull()?.let { builder.dynamics = it.localName }
                    "fermata" -> builder.articulations += "fermata"
                    "tuplet" -> recordUnparsed(
                        "$notePath/notations",
                        child,
                        "tuplet（连音括号位置）没有模型字段；连音时值已由 duration/type 表达",
                    )

                    "arpeggiate", "non-arpeggiate", "slide", "accidental-mark",
                    "other-notation",
                    -> recordUnparsed(
                        "$notePath/notations",
                        child,
                        "notations/${child.localName} 没有模型字段",
                    )

                    else -> recordUnparsed("$notePath/notations", child, "notations 的未知子元素")
                }
            }
        }

        val handled = setOf(
            "chord", "grace", "cue", "rest", "pitch", "unpitched", "duration", "tie", "voice",
            "type", "dot", "accidental", "time-modification", "stem", "beam", "notations",
            "staff", "instrument", "time-modification",
        )
        for (child in note.children) {
            when (child.localName) {
                in handled -> Unit
                "lyric" -> recordUnparsed(
                    notePath,
                    child,
                    "歌词（lyric）不在冻结字段集 F-01 里，Score 没有承载字段；原文保留",
                )

                else -> recordUnparsed(notePath, child, "note/${child.localName} 没有模型字段")
            }
        }
    }

    private fun handleSlurElement(el: XmlElement, builder: EventBuilder, notePath: String) {
        val number = el.attr("number") ?: "1"
        when (el.attr("type")) {
            "start" -> technicalStart("slur:$number", builder.noteId)
            "stop" -> {
                val from = technicalStop("slur:$number")
                if (from == null) {
                    recordUnparsed("$notePath/notations", el, "slur stop 没有配对的 start；保留原文")
                } else {
                    addSlurSpan(from, builder.noteId, SlurKind.LEGATO)
                }
            }

            "continue" -> Unit
            else -> recordUnparsed("$notePath/notations", el, "slur/type=\"${el.attr("type")}\" 无法识别")
        }
    }

    private fun handleGlissandoElement(el: XmlElement, builder: EventBuilder, notePath: String) {
        val number = el.attr("number") ?: "1"
        val key = "glissando:$number"
        when (el.attr("type")) {
            "start" -> technicalStart(key, builder.noteId)
            "stop" -> {
                val from = technicalStop(key)
                if (from == null) {
                    recordUnparsed("$notePath/notations", el, "glissando stop 没有配对的 start；保留原文")
                } else if (from != builder.noteId) {
                    glissandoSpans += from to builder.noteId
                }
            }
            "continue" -> Unit
            else -> recordUnparsed("$notePath/notations", el, "glissando/type=\"${el.attr("type")}\" 无法识别")
        }
    }

    private fun handleTechnical(el: XmlElement, builder: EventBuilder, notePath: String) {
        for (child in el.children) {
            when (child.localName) {
                "string" -> {
                    val value = child.trimmedText.toIntOrNull()
                    if (value != null && value in 1..6) builder.stringId = value
                    else recordUnparsed("$notePath/notations/technical", child, "technical/string 超出 1..6")
                }

                "fret" -> {
                    val value = child.trimmedText.toIntOrNull()
                    if (value != null && value in 0..19) builder.fret = value
                    else recordUnparsed("$notePath/notations/technical", child, "technical/fret 超出 0..19")
                }

                "finger", "fingering" -> {
                    val value = child.trimmedText.toIntOrNull()
                    if (value != null && value in 1..4) builder.leftFinger = value
                    else recordUnparsed("$notePath/notations/technical", child, "technical/${child.localName} 超出 1..4（F-07）")
                }

                "pluck" -> {
                    val value = child.trimmedText.lowercase()
                    if (value in setOf("p", "i", "m", "a")) builder.rightFinger = value
                    else recordUnparsed("$notePath/notations/technical", child, "technical/pluck=\"${child.trimmedText}\" 不是 p/i/m/a")
                }

                "hammer-on" -> handleTechnicalSpan(child, builder, notePath, SlurKind.HAMMER_ON)
                "pull-off" -> handleTechnicalSpan(child, builder, notePath, SlurKind.PULL_OFF)
                "slide" -> handleTechnicalSpan(child, builder, notePath, SlurKind.SLIDE)
                "harmonic" -> handleHarmonic(child, builder, notePath)
                else -> recordUnparsed(
                    "$notePath/notations/technical",
                    child,
                    "technical/${child.localName} 没有模型字段或未实现解析",
                )
            }
        }
    }

    private fun handleTechnicalSpan(
        el: XmlElement,
        builder: EventBuilder,
        notePath: String,
        kind: SlurKind,
    ) {
        val key = "tech:${kind.wire}:${el.attr("number") ?: "1"}"
        when (el.attr("type")) {
            "start" -> technicalStart(key, builder.noteId)
            "stop" -> {
                val from = technicalStop(key)
                if (from == null) {
                    recordUnparsed(
                        "$notePath/notations/technical",
                        el,
                        "${kind.wire} stop 没有配对的 start（technical 连音）；保留原文",
                    )
                } else {
                    addSlurSpan(from, builder.noteId, kind)
                }
            }

            "continue" -> Unit
            else -> recordUnparsed("$notePath/notations/technical", el, "technical/${el.localName} 缺少 type")
        }
    }

    private fun handleHarmonic(el: XmlElement, builder: EventBuilder, notePath: String) {
        when {
            el.childrenOf("natural").isNotEmpty() -> builder.harmonicKind = HarmonicKind.NATURAL
            el.childrenOf("artificial").isNotEmpty() -> builder.harmonicKind = HarmonicKind.ARTIFICIAL
            else -> recordUnparsed("$notePath/notations/technical", el, "harmonic 既没有 natural 也没有 artificial；无法映射")
        }
        for (child in el.children) {
            if (child.localName == "natural" || child.localName == "artificial") continue
            recordUnparsed(
                "$notePath/notations/technical",
                child,
                "harmonic/${child.localName} 未换算为 node/left_fret/right_node",
            )
        }
    }

    /**
     * 把 wavy-line 的 start/stop 跨度映射成事件上的 [EventBuilder.vibrato]。
     *
     * - `trill-mark` 与 wavy-line start 在同一音符：这是颤音，不是 vibrato；
     * - 只有 wavy-line（没有 trill-mark）：这是 vibrato，开始音到结束音都标；
     * - 和弦只在承载 wavy-line 的音符上标；小节内后续和弦成员不重复标，
     *   避免把伴奏空弦也按 H-15 强行按成非空弦。
     */
    private fun applyWavyLineState(builder: EventBuilder, isChord: Boolean) {
        val trillOnNote = builder.ornaments.contains("trill-mark")
        for (line in builder.wavyLines) {
            if (line.type == "start") {
                activeWavyLines[WavyLineKey(builder.voiceKey, line.number)] = trillOnNote
            }
        }
        val activeVibrato = activeWavyLines.any { (key, isTrill) ->
            !isTrill && key.voiceKey == builder.voiceKey
        }
        val carriesWavyLine = builder.wavyLines.isNotEmpty()
        if (activeVibrato && !builder.isRest && !builder.isGrace && (!isChord || carriesWavyLine)) {
            builder.vibrato = true
            // wavy-line 已由 vibrato 字段表达；导出时按跨度重新生成 start/stop。
            builder.ornaments.removeAll { it == "wavy-line" }
        }
        for (line in builder.wavyLines) {
            if (line.type == "stop") {
                activeWavyLines.remove(WavyLineKey(builder.voiceKey, line.number))
            }
        }
    }

    private fun technicalStart(key: String, noteId: String) {
        technicalStarts.getOrPut(key) { ArrayDeque() }.addLast(noteId)
    }

    private fun technicalStop(key: String): String? = technicalStarts[key]?.removeLastOrNull()

    private fun addSlurSpan(from: String, to: String, kind: SlurKind) {
        if (from == to) return
        val order = buildersByNoteId[from]?.order ?: 0L
        slurSpans += SlurSpan(from, to, kind, order)
    }

    /**
     * `<harmony>` → [HarmonyMark]（契约 1.3.0）。
     *
     * 映射 `root` / `kind` / `bass` / `offset` 与六弦 `<frame>`；`<degree>`、`<staff>`
     * 等没有模型字段，整条 `<harmony>` 原文进 unparsed_nodes（不生成半个和弦标记），
     * 保证 H2 往返不丢。根音/低音的升降只接受 -2..2，超出同样整条保留。
     *
     * `tick_in_measure` 取解析到该元素时的 `cursor + offset`：绝大多数 MusicXML 把
     * `<harmony>` 写在音符前且不带 offset，结果就是 0；带 offset 的按 divisions 换算。
     */
    private fun handleHarmony(
        el: XmlElement,
        measureIndex: Int,
        measurePath: String,
        cursor: Cursor,
        state: PartState,
    ) {
        fun reject(reason: String) {
            recordUnparsed(measurePath, el, reason)
        }

        val unsupported = el.children.filter {
            it.localName !in setOf("root", "kind", "bass", "offset", "frame")
        }
        if (unsupported.isNotEmpty()) {
            reject(
                "harmony/${unsupported.map { it.localName }.distinct().joinToString(",")} " +
                    "没有模型字段；整条 <harmony> 保留原文",
            )
            return
        }

        val offsetEls = el.childrenOf("offset")
        if (offsetEls.size > 1) {
            reject("harmony 有多个 <offset>；无法确定小节内位置")
            return
        }
        val offsetUnits = offsetEls.singleOrNull()?.let { offsetEl ->
            offsetEl.trimmedText.trim().toLongOrNull()
        }
        if (offsetEls.isNotEmpty() && offsetUnits == null) {
            reject("harmony/<offset> 不是整数；无法换算为 tick")
            return
        }

        val rootEl = el.child("root")
        val kindEl = el.child("kind")
        if (rootEl == null || kindEl == null) {
            reject("harmony 缺少 root 或 kind；无法映射为 HarmonyMark")
            return
        }
        val root = parseHarmonyPitch(rootEl, "root-step", "root-alter")
        if (root == null) {
            reject("harmony/root 的音名或升降非法（step 需 A–G，alter 需 -2..2）")
            return
        }

        val kindValue = kindEl.trimmedText.trim()
        if (kindValue.isEmpty()) {
            reject("harmony/<kind> 为空；无法映射为 HarmonyMark")
            return
        }
        val kindText = kindEl.attr("text")?.trim()?.takeIf { it.isNotEmpty() }

        val bassEl = el.child("bass")
        val bass = if (bassEl == null) {
            null
        } else {
            val parsed = parseHarmonyPitch(bassEl, "bass-step", "bass-alter")
            if (parsed == null) {
                reject("harmony/bass 的音名或升降非法（step 需 A–G，alter 需 -2..2）")
                return
            }
            parsed
        }

        val frameEls = el.childrenOf("frame")
        if (frameEls.size > 1) {
            reject("harmony 有多个 <frame>；无法确定指板图")
            return
        }
        val parsedFrame = frameEls.singleOrNull()?.let { parseChordFrame(it) }
        if (parsedFrame?.error != null) {
            reject(parsedFrame.error!!)
            return
        }

        val tick = (
            cursor.cursor + ticksOf(offsetUnits ?: 0L, state.divisions)
            ).coerceAtLeast(0L)
        val text = HarmonyText.format(
            rootStep = root.first,
            rootAlter = root.second,
            kind = kindValue,
            kindText = kindText,
            bassStep = bass?.first,
            bassAlter = bass?.second,
        )
        if (text.isEmpty()) {
            reject("harmony 的显示名为空；无法映射为 HarmonyMark")
            return
        }
        harmonyMarks += HarmonyMark(
            measure_index = measureIndex,
            tick_in_measure = tick,
            text = text,
            root_step = root.first,
            root_alter = root.second,
            kind = kindValue,
            kind_text = kindText,
            bass_step = bass?.first,
            bass_alter = bass?.second,
            frame = parsedFrame?.frame,
        )
    }

    /** `<frame>` → [ChordFrame]；失败时 [error] 说明为何整条 harmony 不能映射。 */
    private data class ParsedChordFrame(val frame: ChordFrame?, val error: String? = null)

    private data class FrameBarreMark(val fret: Int, val string: Int, val type: String)

    /**
     * 解析 MusicXML 六弦吉他指板图（契约 1.4.0）。
     *
     * 只接受六弦；未出现在 `<frame-note>` 里的弦按 MusicXML 语义表示闷音/不弹，
     * `fret = 0` 表示空弦。`<barre type="start|stop">` 必须在同一品位成对，
     * 且起止弦确实按在该品上；否则整条 harmony 进 unparsed，不保留半个图。
     */
    private fun parseChordFrame(frameEl: XmlElement): ParsedChordFrame {
        fun fail(message: String): ParsedChordFrame = ParsedChordFrame(null, message)

        val unknown = frameEl.children.filter {
            it.localName !in setOf("frame-strings", "frame-frets", "first-fret", "frame-note")
        }
        if (unknown.isNotEmpty()) {
            return fail(
                "harmony/frame/${unknown.map { it.localName }.distinct().joinToString(",")} " +
                    "没有模型字段；整条 <harmony> 保留原文",
            )
        }

        fun singleChild(name: String): Pair<XmlElement?, String?> {
            val matches = frameEl.childrenOf(name)
            if (matches.size > 1) return null to "harmony/frame 有多个 <$name>"
            return matches.singleOrNull() to null
        }

        val stringsElResult = singleChild("frame-strings")
        if (stringsElResult.second != null) return fail(stringsElResult.second!!)
        val stringsEl = stringsElResult.first ?: return fail("harmony/frame 缺少 <frame-strings>")
        val stringCount = stringsEl.trimmedText.trim().toIntOrNull()
            ?: return fail("harmony/frame/<frame-strings> 不是整数")
        if (stringCount != 6) {
            return fail("harmony/frame 只支持六弦吉他，实际 <frame-strings>=$stringCount")
        }

        val fretsElResult = singleChild("frame-frets")
        if (fretsElResult.second != null) return fail(fretsElResult.second!!)
        val fretsEl = fretsElResult.first ?: return fail("harmony/frame 缺少 <frame-frets>")
        val fretCount = fretsEl.trimmedText.trim().toIntOrNull()
            ?: return fail("harmony/frame/<frame-frets> 不是整数")
        if (fretCount !in 1..24) return fail("harmony/frame/<frame-frets> 必须在 1..24")

        val firstFretElResult = singleChild("first-fret")
        if (firstFretElResult.second != null) return fail(firstFretElResult.second!!)
        val firstFretText = firstFretElResult.first?.trimmedText?.trim()
        val firstFret = if (firstFretText.isNullOrEmpty()) {
            1
        } else {
            firstFretText.toIntOrNull() ?: return fail("harmony/frame/<first-fret> 不是整数")
        }
        if (firstFret !in 1..24) return fail("harmony/frame/<first-fret> 必须在 1..24")
        if (firstFret + fretCount - 1 > 24) {
            return fail("harmony/frame 的起始品位 + 品数超过 24")
        }
        val lastFret = firstFret + fretCount - 1

        val noteEls = frameEl.childrenOf("frame-note")
        if (noteEls.isEmpty()) return fail("harmony/frame 没有 <frame-note>")
        val parsedStrings = ArrayList<ChordFrameString>(noteEls.size)
        val stringToFret = HashMap<Int, Int>()
        val barreMarks = ArrayList<FrameBarreMark>()
        for (noteEl in noteEls) {
            val noteUnknown = noteEl.children.filter {
                it.localName !in setOf("string", "fret", "fingering", "barre")
            }
            if (noteUnknown.isNotEmpty()) {
                return fail(
                    "harmony/frame/frame-note/${noteUnknown.map { it.localName }.distinct().joinToString(",")} " +
                        "没有模型字段",
                )
            }
            val noteStringEls = noteEl.childrenOf("string")
            val noteFretEls = noteEl.childrenOf("fret")
            if (noteStringEls.size != 1 || noteFretEls.size != 1) {
                return fail("harmony/frame/frame-note 必须恰好有一个 <string> 和一个 <fret>")
            }
            val stringNumber = noteStringEls.single().trimmedText.trim().toIntOrNull()
                ?: return fail("harmony/frame/frame-note/<string> 不是整数")
            if (stringNumber !in 1..6) return fail("harmony/frame/frame-note/<string> 必须在 1..6")
            if (stringNumber in stringToFret) {
                return fail("harmony/frame 中弦 $stringNumber 出现了多次")
            }
            val fret = noteFretEls.single().trimmedText.trim().toIntOrNull()
                ?: return fail("harmony/frame/frame-note/<fret> 不是整数")
            if (fret !in 0..24) return fail("harmony/frame/frame-note/<fret> 必须在 0..24")
            if (fret > 0 && fret !in firstFret..lastFret) {
                return fail(
                    "harmony/frame/frame-note 的品位 $fret 超出图示范围 " +
                        "$firstFret..$lastFret",
                )
            }

            val fingeringEls = noteEl.childrenOf("fingering")
            if (fingeringEls.size > 1) return fail("harmony/frame/frame-note 有多个 <fingering>")
            val finger = fingeringEls.singleOrNull()?.let { fingerEl ->
                val value = fingerEl.trimmedText.trim().toIntOrNull()
                    ?: return fail("harmony/frame/frame-note/<fingering> 不是整数")
                if (value !in 1..5) return fail("harmony/frame/frame-note/<fingering> 必须在 1..5")
                value
            }

            val barreEls = noteEl.childrenOf("barre")
            if (barreEls.size > 1) return fail("harmony/frame/frame-note 有多个 <barre>")
            barreEls.singleOrNull()?.let { barreEl ->
                if (fret == 0) return fail("harmony/frame 的空弦不能带横按")
                val type = barreEl.attr("type")?.trim()
                if (type != "start" && type != "stop") {
                    return fail("harmony/frame/frame-note/<barre> 的 type 必须是 start 或 stop")
                }
                barreMarks.add(FrameBarreMark(fret, stringNumber, type))
            }

            parsedStrings.add(ChordFrameString(stringNumber, fret, finger))
            stringToFret[stringNumber] = fret
        }

        val barres = ArrayList<ChordFrameBarre>()
        // start 记在低音弦（弦号大），stop 记在高音弦（弦号小）。MusicXML 文档里
        // 两者不一定按弦的书写顺序排列，所以按品位分组、分别排序后配对；嵌套横按
        // 同一品位本来就不成立（两个手指压同一品同一段弦）。
        for ((fret, marks) in barreMarks.groupBy { it.fret }.toList().sortedBy { it.first }) {
            val starts = marks.filter { it.type == "start" }.map { it.string }.sortedDescending()
            val stops = marks.filter { it.type == "stop" }.map { it.string }.sortedDescending()
            if (starts.size != stops.size) {
                return fail("harmony/frame 的横按 start/stop 数量不一致（fret=$fret）")
            }
            for (index in starts.indices) {
                val from = starts[index]
                val to = stops[index]
                if (from <= to) {
                    return fail("harmony/frame 的横按必须从低音弦（弦号大）到高音弦（弦号小）")
                }
                if (stringToFret[from] != fret || stringToFret[to] != fret) {
                    return fail("harmony/frame 的横按起止弦没有按在该品上")
                }
                barres.add(ChordFrameBarre(fret = fret, from_string = from, to_string = to))
            }
        }

        return ParsedChordFrame(
            ChordFrame(
                first_fret = firstFret,
                fret_count = fretCount,
                strings = parsedStrings.sortedBy { it.string },
                barres = barres,
            ),
        )
    }

    /** 只接受 `<xxx-step>` + 可选 `<xxx-alter>`，其余子元素视为无法映射。 */
    private fun parseHarmonyPitch(
        holder: XmlElement,
        stepName: String,
        alterName: String,
    ): Pair<PitchStep, Int>? {
        if (holder.children.any { it.localName != stepName && it.localName != alterName }) {
            return null
        }
        val stepText = holder.child(stepName)?.trimmedText?.trim() ?: return null
        val step = PitchStep.values().firstOrNull { it.wire == stepText } ?: return null
        val alterText = holder.child(alterName)?.trimmedText?.trim()
        val alter = if (alterText.isNullOrEmpty()) 0 else alterText.toIntOrNull() ?: return null
        if (alter !in -2..2) return null
        return step to alter
    }

    // ── direction / sound / barline ─────────────────────────────────────────

    private fun handleDirection(
        el: XmlElement,
        measureIndex: Int,
        measurePath: String,
        cursor: Cursor,
        pendingDynamics: MutableList<PendingDynamics>,
    ) {
        val staffIndex = el.textOf("staff")?.toIntOrNull()?.minus(1)?.takeIf { it in 0..1 }
        val directionPath = "$measurePath/direction"
        val directionTypePath = "$directionPath/direction-type"
        var wordsText: String? = null
        var metronome: XmlElement? = null

        for (child in el.children) {
            when (child.localName) {
                "direction-type" -> for (typeChild in child.children) {
                    when (typeChild.localName) {
                        "words" -> wordsText = typeChild.trimmedText
                        "metronome" -> metronome = typeChild
                        else -> Unit
                    }
                }

                "sound" -> handleSound(child, measureIndex, cursor.cursor)
                "offset" -> recordUnparsed(
                    "$measurePath/direction",
                    child,
                    "direction/offset（记号在小节内的微调位置）没有模型字段",
                )

                "staff", "voice" -> Unit
                else -> recordUnparsed("$measurePath/direction", child, "direction 的未知子元素")
            }
        }

        var metronomeHandled = false
        val hasDashes = el.children.any { child ->
            child.localName == "direction-type" && child.children.any { it.localName == "dashes" }
        }
        for (child in el.children) {
            if (child.localName != "direction-type") continue
            for (typeChild in child.children) {
                when (typeChild.localName) {
                    "dynamics" -> {
                        val value = typeChild.children.firstOrNull()?.localName
                        if (value == null) {
                            recordUnparsed(directionTypePath, typeChild, "空的 <dynamics> 没有力度值")
                        } else {
                            pendingDynamics += PendingDynamics(cursor.cursor, staffIndex, value)
                        }
                    }

                    "rehearsal" -> {
                        val text = typeChild.trimmedText
                        if (text.isEmpty()) {
                            recordUnparsed(directionTypePath, typeChild, "空的 <rehearsal> 没有文字")
                        } else {
                            rehearsalMarks += RehearsalMark(measureIndex, text)
                        }
                    }

                    "segno" -> segnoMarkers += SegnoMarker(measureIndex, null)
                    "coda" -> codaMarkers += CodaMarker(measureIndex, null)
                    "metronome" -> {
                        if (!metronomeHandled) {
                            metronomeHandled = true
                            val bpm = metronomeBpm(typeChild)
                            if (bpm == null) {
                                recordUnparsed(
                                    directionTypePath,
                                    typeChild,
                                    "metronome 无法换算为 bpm（缺 beat-unit/per-minute 或复合速度）",
                                )
                            } else {
                                addTempo(measureIndex, cursor.cursor, bpm, wordsText)
                            }
                        }
                    }

                    "words" -> if (metronome == null && !hasDashes) {
                        val text = typeChild.trimmedText
                        if (text.isEmpty()) {
                            recordUnparsed(directionTypePath, typeChild, "空的独立 <words> 没有可承载文字")
                        } else {
                            expressionTexts += ExpressionText(measureIndex, cursor.cursor, text)
                        }
                    }

                    "dashes" -> handleDashes(
                        typeChild, measureIndex, cursor.cursor,
                        "$directionTypePath/dashes", wordsText,
                    )

                    "wedge" -> handleWedge(typeChild, measureIndex, cursor.cursor, "$directionTypePath/wedge")

                    "octave-shift", "pedal", "bracket", "harp-pedals",
                    "damp", "eyeglasses", "string-mute", "scordatura", "accordion",
                    "staff-divide", "symbol", "percussion", "principal-percussion", "click",
                    "tap", "other-direction",
                    -> recordUnparsed(
                        directionTypePath,
                        typeChild,
                        "direction-type/${typeChild.localName} 没有模型字段",
                    )

                    else -> recordUnparsed(directionTypePath, typeChild, "direction-type 的未知子元素")
                }
            }
        }
    }

    /**
     * RFC-2026-019 printed hairpin: MusicXML pairs a `<wedge type="crescendo|
     * diminuendo">` start with `<wedge type="stop">` under the same `number`
     * (default 1).  A start/stop is recorded at the current measure cursor;
     * unmatched or unsupported wedges are preserved in unparsed_nodes.
     */
    private fun handleWedge(el: XmlElement, measureIndex: Int, tick: Tick, path: String) {
        val type = el.attr("type")?.trim()?.lowercase().orEmpty()
        val number = el.attr("number")?.trim()?.takeIf { it.isNotEmpty() } ?: "1"
        when (type) {
            "crescendo", "diminuendo" -> {
                if (pendingWedges.containsKey(number)) {
                    recordUnparsed(path, el, "wedge number=\"$number\" 已有一个未结束的开始，无法配对")
                    return
                }
                pendingWedges[number] = PendingWedge(type, measureIndex, tick, path, el)
            }
            "stop" -> {
                val start = pendingWedges.remove(number)
                if (start == null) {
                    recordUnparsed(path, el, "wedge stop number=\"$number\" 没有配对的开始")
                    return
                }
                if (start.measureIndex > measureIndex ||
                    (start.measureIndex == measureIndex && start.tick > tick)
                ) {
                    recordUnparsed(path, el, "wedge stop number=\"$number\" 早于开始位置")
                    pendingWedges[number] = start
                    return
                }
                hairpinSpans += Hairpin(
                    hairpin_id = "pending",
                    kind = start.kind,
                    from_measure_index = start.measureIndex,
                    from_tick_in_measure = start.tick,
                    to_measure_index = measureIndex,
                    to_tick_in_measure = tick,
                )
            }
            else -> recordUnparsed(path, el, "wedge/type=\"$type\" 无法识别（只支持 crescendo/diminuendo/stop）")
        }
    }

    private fun abandonPendingWedges() {
        for (start in pendingWedges.values) {
            recordUnparsed(start.path, start.element, "wedge number start 没有配对的 stop，无法成为跨度")
        }
        pendingWedges.clear()
    }

    /**
     * RFC-2026-023 printed technique text: a `<words>…</words>` plus
     * `<dashes type="start" number="N"/>` in the same direction starts a span;
     * a later `<dashes type="stop" number="N"/>` ends it.  Unmatched,
     * duplicate or reversed pairs stay in unparsed_nodes.
     */
    private fun handleDashes(
        el: XmlElement,
        measureIndex: Int,
        tick: Tick,
        path: String,
        wordsText: String?,
    ) {
        val type = el.attr("type")?.trim()?.lowercase().orEmpty()
        val number = el.attr("number")?.trim()?.takeIf { it.isNotEmpty() } ?: "1"
        when (type) {
            "start" -> {
                val text = wordsText?.trim().orEmpty()
                if (text.isEmpty()) {
                    recordUnparsed(path, el, "dashes start number=\"$number\" 缺少 <words> 技法文字")
                    return
                }
                if (pendingTechniqueTexts.containsKey(number)) {
                    recordUnparsed(path, el, "dashes number=\"$number\" 已有一个未结束的开始，无法配对")
                    return
                }
                pendingTechniqueTexts[number] = PendingTechniqueText(
                    text, measureIndex, tick, path, el,
                )
            }
            "stop" -> {
                val start = pendingTechniqueTexts.remove(number)
                if (start == null) {
                    recordUnparsed(path, el, "dashes stop number=\"$number\" 没有配对的开始")
                    return
                }
                if (start.measureIndex > measureIndex ||
                    (start.measureIndex == measureIndex && start.tick > tick)
                ) {
                    recordUnparsed(path, el, "dashes stop number=\"$number\" 早于开始位置")
                    pendingTechniqueTexts[number] = start
                    return
                }
                techniqueTextSpans += TechniqueText(
                    technique_text_id = "pending",
                    text = start.text,
                    from_measure_index = start.measureIndex,
                    from_tick_in_measure = start.tick,
                    to_measure_index = measureIndex,
                    to_tick_in_measure = tick,
                )
            }
            else -> recordUnparsed(path, el, "dashes/type=\"$type\" 无法识别（只支持 start/stop）")
        }
    }

    private fun abandonPendingTechniqueTexts() {
        for (start in pendingTechniqueTexts.values) {
            recordUnparsed(start.path, start.element, "dashes number start 没有配对的 stop，无法成为跨度")
        }
        pendingTechniqueTexts.clear()
    }

    private fun assembleTechniqueTexts(): List<TechniqueText> {
        if (techniqueTextSpans.isEmpty()) return emptyList()
        val sorted = techniqueTextSpans.distinct()
            .sortedWith(
                compareBy(
                    { it.from_measure_index }, { it.from_tick_in_measure },
                    { it.to_measure_index }, { it.to_tick_in_measure },
                    { it.text },
                ),
            )
        return sorted.mapIndexed { index, mark ->
            mark.copy(technique_text_id = "technique-text-${index + 1}")
        }
    }

    private fun assembleHairpins(): List<Hairpin> {
        if (hairpinSpans.isEmpty()) return emptyList()
        val sorted = hairpinSpans.distinct()
            .sortedWith(
                compareBy(
                    { it.from_measure_index }, { it.from_tick_in_measure },
                    { it.to_measure_index }, { it.to_tick_in_measure },
                    { it.kind },
                ),
            )
        return sorted.mapIndexed { index, hairpin ->
            hairpin.copy(hairpin_id = "hairpin-${index + 1}")
        }
    }

    private fun metronomeBpm(el: XmlElement): Double? {
        val beatUnit = el.textOf("beat-unit")?.lowercase() ?: return null
        val perMinute = el.textOf("per-minute")?.toDoubleOrNull() ?: return null
        val quartersPerBeatUnit = when (beatUnit) {
            "maxima" -> 0.015625
            "long" -> 0.0625
            "breve" -> 0.125
            "whole" -> 0.25
            "half" -> 0.5
            "quarter" -> 1.0
            "eighth" -> 2.0
            "16th" -> 4.0
            "32nd" -> 8.0
            "64th" -> 16.0
            "128th" -> 32.0
            "256th" -> 64.0
            else -> return null
        }
        val dotted = el.child("beat-unit-dot") != null
        // per-minute 是「每分钟多少拍」，bpm 统一为「每分钟四分音符数」。
        return perMinute * quartersPerBeatUnit * (if (dotted) 1.5 else 1.0)
    }

    private fun addTempo(measureIndex: Int, tick: Tick, bpm: Double, text: String?) {
        if (bpm <= 0.0) return
        val existing = tempoMarks.firstOrNull { it.measure_index == measureIndex && it.tick_in_measure == tick }
        if (existing == null) {
            tempoMarks += TempoMark(measure_index = measureIndex, tick_in_measure = tick, bpm = bpm, text = text)
        } else if (existing.text == null && text != null) {
            tempoMarks[tempoMarks.indexOf(existing)] = existing.copy(text = text)
        }
    }

    private fun handleSound(el: XmlElement, measureIndex: Int, tick: Tick) {
        val dacapo = el.attr("dacapo") == "yes"
        val dalsegno = el.attr("dalsegno")?.trim()?.takeIf { it.isNotEmpty() }
        val tocoda = el.attr("tocoda")?.trim()?.takeIf { it.isNotEmpty() }
        val fine = el.attr("fine") == "yes"
        val segno = el.attr("segno")?.trim()?.takeIf { it.isNotEmpty() }
        val coda = el.attr("coda")?.trim()?.takeIf { it.isNotEmpty() }
        val tempo = el.attr("tempo")?.toDoubleOrNull()

        if (tempo != null) addTempo(measureIndex, tick, tempo, null)
        if (segno != null) segnoMarkers += SegnoMarker(measureIndex, segno)
        if (coda != null) codaMarkers += CodaMarker(measureIndex, coda)
        if (fine) fineMarkers += measureIndex

        when {
            dacapo -> replayJumps += ReplayJumpCandidate(JumpKind.DC, measureIndex, null, tocoda)
            dalsegno != null -> replayJumps +=
                ReplayJumpCandidate(JumpKind.DS, measureIndex, dalsegno, tocoda)

            tocoda != null -> toCodaPoints += ToCodaCandidate(measureIndex, tocoda)
        }
    }

    private fun handleBarline(
        el: XmlElement,
        part: PartAccumulator,
        measureIndex: Int,
        measurePath: String,
    ) {
        val location = el.attr("location") ?: "right"
        for (child in el.children) {
            when (child.localName) {
                "repeat" -> when (child.attr("direction")) {
                    "forward" -> rawRepeats += RepeatCandidate(
                        from = if (location == "right") measureIndex + 1 else measureIndex,
                        to = null,
                        times = child.attr("times")?.toIntOrNull(),
                        partIndex = part.partIndex,
                    )

                    "backward" -> rawRepeats += RepeatCandidate(
                        from = null,
                        to = if (location == "right") measureIndex else measureIndex - 1,
                        times = child.attr("times")?.toIntOrNull(),
                        partIndex = part.partIndex,
                    )

                    else -> recordUnparsed("$measurePath/barline", child, "repeat 缺少合法 direction")
                }

                "ending" -> handleEnding(child, location, measureIndex, part, measurePath)
                "segno" -> segnoMarkers += SegnoMarker(measureIndex, null)
                "coda" -> codaMarkers += CodaMarker(measureIndex, null)
                "sound" -> handleSound(child, measureIndex, 0L)
                "bar-style" -> recordUnparsed(
                    "$measurePath/barline",
                    child,
                    "bar-style（小节线样式）是排版信息，没有模型字段；保留原文",
                )

                else -> recordUnparsed("$measurePath/barline", child, "barline 的未知子元素")
            }
        }
    }

    private fun handleEnding(
        el: XmlElement,
        location: String,
        measureIndex: Int,
        part: PartAccumulator,
        measurePath: String,
    ) {
        val numbers = parseEndingNumbers(el.attr("number"))
        if (numbers.isEmpty()) {
            recordUnparsed("$measurePath/barline", el, "ending 缺少 number；无法确定第几房")
            return
        }
        when (el.attr("type")) {
            "start" -> rawEndingRanges += EndingRange(
                partIndex = part.partIndex,
                from = if (location == "right") measureIndex + 1 else measureIndex,
                to = null,
                passes = numbers,
            )

            "stop", "discontinue" -> {
                val index = rawEndingRanges.indexOfLast { it.partIndex == part.partIndex && it.to == null }
                if (index < 0) {
                    recordUnparsed("$measurePath/barline", el, "ending stop 没有配对的 start")
                } else {
                    val to = if (location == "right") measureIndex else measureIndex - 1
                    rawEndingRanges[index] = rawEndingRanges[index].copy(to = to)
                }
            }

            else -> recordUnparsed("$measurePath/barline", el, "ending/type=\"${el.attr("type")}\" 无法识别")
        }
    }

    private fun parseEndingNumbers(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        val result = LinkedHashSet<Int>()
        for (piece in raw.split(',')) {
            val text = piece.trim()
            if (text.isEmpty()) continue
            val range = Regex("""^(\d+)\s*-\s*(\d+)$""").find(text)
            if (range != null) {
                val start = range.groupValues[1].toIntOrNull() ?: continue
                val end = range.groupValues[2].toIntOrNull() ?: continue
                if (start <= end) for (n in start..end) result += n else for (n in end..start) result += n
            } else {
                text.toIntOrNull()?.let { if (it >= 1) result += it }
            }
        }
        return result.sorted()
    }

    // ── 事件后处理 ──────────────────────────────────────────────────────────

    private fun applyDynamics(
        voiceMap: Map<VoiceKey, VoiceAccumulator>,
        pending: List<PendingDynamics>,
    ) {
        if (pending.isEmpty()) return
        val all = voiceMap.values.flatMap { it.events }
        for (direction in pending.sortedBy { it.tick }) {
            val candidates = all.filter {
                it.onsetTick >= direction.tick &&
                    (direction.staffIndex == null || direction.staffIndex == it.staffIndex)
            }.sortedWith(compareBy({ it.onsetTick }, { it.order }))
            val target = candidates.firstOrNull() ?: continue
            for (builder in candidates) {
                if (builder.onsetTick != target.onsetTick) break
                if (builder.dynamics == null) builder.dynamics = direction.value
            }
        }
    }

    /** 和弦组共享 chord_id（单音为 null）。 */
    private fun markChordGroups(voiceMap: Map<VoiceKey, VoiceAccumulator>) {
        val all = voiceMap.values.flatMap { it.events }
        val sizes = all.groupingBy { it.chordGroupId }.eachCount()
        for (builder in all) {
            builder.chordId = builder.chordGroupId?.takeIf { (sizes[it] ?: 0) > 1 }
        }
    }

    // ── 组装 ────────────────────────────────────────────────────────────────

    private fun assembleMeasures(): List<Measure> {
        val measures = ArrayList<Measure>(measureAccs.size)
        var startTick = 0L
        for (index in measureAccs.indices) {
            val acc = measureAccs[index]
            val duration = resolveMeasureDuration(acc, index)
            val voices = ArrayList<Voice>()
            for (voice in acc.voices) {
                val events = voice.events
                    .sortedWith(compareBy<EventBuilder>({ it.onsetTick }, { it.noteId }))
                    .map { it.build(voices.size) }
                voices += Voice(
                    voice_index = voices.size,
                    part_id = voice.partId,
                    staff_index = voice.staffIndex,
                    events = events,
                )
            }
            if (voices.isEmpty()) {
                voices += Voice(
                    voice_index = 0,
                    part_id = partAccs.firstOrNull()?.info?.id ?: "P1",
                    staff_index = 0,
                    events = emptyList(),
                )
            }
            measures += Measure(
                measure_index = index,
                number = acc.number ?: (index + 1).toString(),
                start_tick = startTick,
                duration_ticks = duration,
                voices = voices,
            )
            startTick += duration
        }
        return measures
    }

    private fun resolveMeasureDuration(acc: MeasureAccumulator, index: Int): Long {
        if (acc.contentEnd > 0L) return acc.contentEnd
        val signature = timeByMeasure.values.lastOrNull { it.measure_index <= index }
        val beats = signature?.beats ?: 4
        val beatType = signature?.beat_type ?: 4
        if (beatType <= 0) return 4L * ticksPerQuarter
        return beats.toLong() * 4L * ticksPerQuarter / beatType
    }

    private fun assembleSlurs(): List<Slur> {
        if (slurSpans.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<Pair<String, String>, MutableList<SlurSpan>>()
        for (span in slurSpans) grouped.getOrPut(span.fromNoteId to span.toNoteId) { ArrayList() } += span

        val kept = ArrayList<SlurSpan>()
        for (group in grouped.values) {
            val technical = group.filter { it.kind != SlurKind.LEGATO }.distinctBy { it.kind }
            if (technical.isNotEmpty()) kept += technical else kept += group.first()
        }
        kept.sortBy { span -> buildersByNoteId[span.fromNoteId]?.order ?: 0L }

        val usedIds = HashMap<String, Int>()
        val result = ArrayList<Slur>(kept.size)
        for (span in kept) {
            val base = "s${span.fromNoteId}"
            val count = (usedIds[base] ?: 0) + 1
            usedIds[base] = count
            val id = if (count == 1) base else "$base#$count"
            result += Slur(
                slur_id = id,
                from_note_id = span.fromNoteId,
                to_note_id = span.toNoteId,
                kind = span.kind,
            )
            buildersByNoteId[span.fromNoteId]?.slurIds?.add(id)
            buildersByNoteId[span.toNoteId]?.slurIds?.add(id)
        }
        return result
    }

    private fun assembleGlissandos(): List<Glissando> {
        if (glissandoSpans.isEmpty()) return emptyList()
        val kept = glissandoSpans.distinct().sortedWith(
            compareBy<Pair<String, String>>(
                { buildersByNoteId[it.first]?.order ?: 0L },
                { buildersByNoteId[it.second]?.order ?: 0L },
            ),
        )
        val result = ArrayList<Glissando>(kept.size)
        kept.forEachIndexed { index, (from, to) ->
            result += Glissando(
                glissando_id = "g${index + 1}",
                from_note_id = from,
                to_note_id = to,
            )
        }
        return result
    }

    private fun assembleRepeats(measureCount: Int): List<Repeat> {
        // 多声部谱面每个 part 都会重复写一遍反复记号；按 part 分栈配对，
        // 再按区间去重，避免 A 声部的「|:」与 B 声部的「:|」被错配。
        val stacks = HashMap<Int, ArrayDeque<Int>>()
        val found = LinkedHashMap<Pair<Int, Int>, Repeat>()
        for (candidate in rawRepeats) {
            val stack = stacks.getOrPut(candidate.partIndex) { ArrayDeque() }
            val from = candidate.from
            val to = candidate.to
            when {
                from != null -> stack.addLast(from)
                to != null -> {
                    val start = stack.removeLastOrNull() ?: 0
                    val lo = minOf(start, to).coerceIn(0, measureCount - 1)
                    val hi = maxOf(start, to).coerceIn(0, measureCount - 1)
                    val times = (candidate.times ?: 2).coerceAtLeast(2)
                    val existing = found[lo to hi]
                    found[lo to hi] = if (existing == null || existing.times < times) {
                        Repeat(from_measure_index = lo, to_measure_index = hi, times = times)
                    } else {
                        existing
                    }
                }
            }
        }
        // R110：OMR 会把同一个反复起点重复标几次；按栈配对后会得到同起点、不同终点的
        // 嵌套 Repeat（0–36、0–37…），展开时内层反复会被重复重新进入，超过 H3 的 4×
        // 事件上限后整首谱加载失败。记谱上一个反复起点只应对应一个反复；同起点时保留
        // 最远终点（覆盖整段），遍数取最大值，避免识别噪声把时间轴撑爆。
        val byStart = LinkedHashMap<Int, Repeat>()
        for (repeat in found.values.sortedWith(compareBy({ it.from_measure_index }, { it.to_measure_index }))) {
            val old = byStart[repeat.from_measure_index]
            byStart[repeat.from_measure_index] = if (old == null || repeat.to_measure_index > old.to_measure_index) {
                repeat.copy(times = maxOf(repeat.times, old?.times ?: repeat.times))
            } else {
                old.copy(times = maxOf(old.times, repeat.times))
            }
        }
        return byStart.values.sortedWith(compareBy({ it.from_measure_index }, { it.to_measure_index }))
    }

    private fun assembleVoltas(measureCount: Int, repeats: List<Repeat>): List<Volta> {
        val ranges = rawEndingRanges.map { range ->
            val from = range.from.coerceIn(0, measureCount - 1)
            val to = (range.to ?: (measureCount - 1)).coerceIn(0, measureCount - 1)
            RangeWithPasses(minOf(from, to), maxOf(from, to), range.passes)
        }.distinctBy { Triple(it.from, it.to, it.passes) }
            .sortedWith(compareBy({ it.from }, { it.to }))

        // 一房与二房在 MusicXML 里是两个 <ending> 区间，但语义上属于同一个「二房组」。
        // 归属规则与 ScoreValidator.owningRepeat 一致：包住区间起点、区间最小的那个反复。
        fun owner(range: RangeWithPasses): Pair<Int, Int>? = repeats
            .filter { it.from_measure_index <= range.from && range.from <= it.to_measure_index + 1 }
            .minWithOrNull(
                compareBy({ it.to_measure_index - it.from_measure_index }, { it.from_measure_index }),
            )
            ?.let { it.from_measure_index to it.to_measure_index }

        val groupIds = LinkedHashMap<String, String>()
        var nextGroup = 0
        val result = ArrayList<Volta>()
        for (range in ranges) {
            val key = owner(range)?.let { "repeat:${it.first}-${it.second}" }
                ?: "range:${range.from}-${range.to}-${range.passes}"
            val groupId = groupIds.getOrPut(key) {
                nextGroup += 1
                "v$nextGroup"
            }
            for (pass in range.passes) {
                result += Volta(
                    volta_group_id = groupId,
                    pass_number = pass,
                    from_measure_index = range.from,
                    to_measure_index = range.to,
                )
            }
        }
        return result
    }

    private fun assembleJumps(measureCount: Int): List<Jump> {
        fun resolveSegno(ref: String?, from: Int): Int? {
            if (ref != null) {
                segnoMarkers.firstOrNull { it.id == ref }?.let { return it.measure }
            }
            val candidates = segnoMarkers.map { it.measure }.distinct().sorted()
            return candidates.lastOrNull { it <= from } ?: candidates.firstOrNull()
        }

        fun resolveCoda(ref: String?): Int? {
            if (ref != null) {
                codaMarkers.firstOrNull { it.id == ref }?.let { return it.measure }
            }
            return codaMarkers.map { it.measure }.distinct().sorted().singleOrNull()
        }

        val jumps = ArrayList<Jump>()
        val resolvedToCoda = ArrayList<Int>()
        for (point in toCodaPoints) {
            val codaMeasures = codaMarkers.map { it.measure }.distinct().sorted()
            val target = resolveCoda(point.codaRef)
                ?: codaMeasures.firstOrNull { it >= point.fromMeasure }
                ?: codaMeasures.lastOrNull()
            if (target != null) resolvedToCoda += target
            jumps += Jump(
                kind = JumpKind.TO_CODA,
                from_measure_index = point.fromMeasure.coerceIn(0, measureCount - 1),
                target_measure_index = target?.coerceIn(0, measureCount - 1),
                fine_measure_index = null,
                coda_measure_index = target?.coerceIn(0, measureCount - 1),
            )
        }

        for (candidate in replayJumps) {
            val target = if (candidate.kind == JumpKind.DC) {
                0
            } else {
                resolveSegno(candidate.segnoRef, candidate.fromMeasure)
            }
            var coda = candidate.codaRef?.let { resolveCoda(it) }
            if (coda == null) coda = resolvedToCoda.firstOrNull()
            if (coda == null) coda = resolveCoda(null)
            val fine = if (coda == null) fineMarkers.minOrNull() else null
            jumps += Jump(
                kind = candidate.kind,
                from_measure_index = candidate.fromMeasure.coerceIn(0, measureCount - 1),
                target_measure_index = target?.coerceIn(0, measureCount - 1),
                fine_measure_index = fine?.coerceIn(0, measureCount - 1),
                coda_measure_index = coda?.coerceIn(0, measureCount - 1),
            )
        }

        for (measure in fineMarkers.distinct()) {
            jumps += Jump(
                kind = JumpKind.FINE,
                from_measure_index = measure.coerceIn(0, measureCount - 1),
                target_measure_index = null,
                fine_measure_index = null,
                coda_measure_index = null,
            )
        }
        for (marker in codaMarkers.distinctBy { it.measure }) {
            jumps += Jump(
                kind = JumpKind.CODA,
                from_measure_index = marker.measure.coerceIn(0, measureCount - 1),
                target_measure_index = null,
                fine_measure_index = null,
                coda_measure_index = null,
            )
        }

        return jumps
            .distinctBy { Triple(it.kind, it.from_measure_index, it.target_measure_index) }
            .sortedWith(compareBy({ it.from_measure_index }, { it.kind.ordinal }))
    }

    private fun buildUnparsedNodes(): List<UnparsedNode> {
        val sorted = pendingUnparsed
            .mapIndexed { index, node -> index to node }
            .sortedWith(compareBy({ it.second.parentPath }, { it.first }))
        val counters = HashMap<String, Int>()
        return sorted.map { (_, node) ->
            val order = counters[node.parentPath] ?: 0
            counters[node.parentPath] = order + 1
            UnparsedNode(
                node_id = "u:${node.parentPath}#$order",
                parent_path = node.parentPath,
                order_index = order,
                source_format = ScoreFormat.MUSICXML.wire,
                raw_fragment = node.raw,
                reason = node.reason,
            )
        }
    }

    private fun recordUnparsed(parentPath: String, element: XmlElement, reason: String) {
        pendingUnparsed += PendingUnparsed(parentPath, element.raw(source), reason)
    }

    // ── 元数据 / 定弦 ───────────────────────────────────────────────────────

    /**
     * 读 score-partwise 的非音乐内容，并把「模型表达不了的子元素」记录为未解析节点。
     *
     * 这一步很容易被忽略：`<defaults>`、`<credit>`、`<work-number>`、未知 `<creator>`、
     * `<encoding-date>`、`<supports>`、未知 `<miscellaneous-field>` 都不在模型里，
     * 按 H2 必须保留原文，否则编辑器一存盘就永久丢信息。
     */
    private fun readHeader() {
        for (child in root.children) {
            when (child.localName) {
                "work" -> {
                    val path = "$SCORE_ROOT/work"
                    for (workChild in child.children) {
                        if (workChild.localName != "work-title") {
                            recordUnparsed(path, workChild, "work/${workChild.localName} 没有模型字段")
                        }
                    }
                }

                "movement-title", "part-list", "part" -> Unit
                "identification" -> readIdentification(child)
                else -> recordUnparsed(
                    SCORE_ROOT,
                    child,
                    "score-partwise/${child.localName}（defaults/credit 等排版信息）没有模型字段",
                )
            }
        }
    }

    private fun readIdentification(el: XmlElement) {
        val path = "$SCORE_ROOT/identification"
        for (child in el.children) {
            when (child.localName) {
                "creator" -> {
                    val type = child.attr("type")
                    if (type != "composer" && type != "arranger") {
                        recordUnparsed(
                            path,
                            child,
                            "creator type=\"$type\" 没有模型字段（ScoreMeta 只收 composer/arranger）",
                        )
                    }
                }

                "rights" -> Unit
                "encoding" -> {
                    val encodingPath = "$path/encoding"
                    for (encodingChild in child.children) {
                        if (encodingChild.localName != "software") {
                            recordUnparsed(
                                encodingPath,
                                encodingChild,
                                "encoding/${encodingChild.localName} 没有模型字段",
                            )
                        }
                    }
                }

                "miscellaneous" -> {
                    val miscPath = "$path/miscellaneous"
                    for (miscChild in child.children) {
                        if (miscChild.localName != "miscellaneous-field") {
                            recordUnparsed(
                                miscPath,
                                miscChild,
                                "miscellaneous/${miscChild.localName} 没有模型字段",
                            )
                            continue
                        }
                        val name = miscChild.attr("name")
                        if (name !in KNOWN_MISC_FIELDS && name?.startsWith(FINGERING_SOURCE_PREFIX) != true) {
                            recordUnparsed(
                                miscPath,
                                miscChild,
                                "未识别的 miscellaneous-field（name=$name）；原样保留",
                            )
                        }
                    }
                }

                else -> recordUnparsed(path, child, "identification/${child.localName} 没有模型字段")
            }
        }
    }

    private fun readMeta(): ScoreMeta {
        val identification = root.child("identification")
        val work = root.child("work")
        val title = root.textOf("movement-title") ?: work?.textOf("work-title")
        val creators = identification?.childrenOf("creator").orEmpty()
        return ScoreMeta(
            title = title?.takeIf { it.isNotEmpty() },
            composer = creators.firstOrNull { it.attr("type") == "composer" }?.trimmedText
                ?.takeIf { it.isNotEmpty() },
            arranger = creators.firstOrNull { it.attr("type") == "arranger" }?.trimmedText
                ?.takeIf { it.isNotEmpty() },
            copyright = identification?.textOf("rights")?.takeIf { it.isNotEmpty() },
            source_note = identification?.child("encoding")?.textOf("software")?.takeIf { it.isNotEmpty() },
        )
    }

    private fun readMiscFields(): Map<String, String> {
        val misc = root.child("identification")?.child("miscellaneous") ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (field in misc.childrenOf("miscellaneous-field")) {
            val name = field.attr("name") ?: continue
            result[name] = field.trimmedText
        }
        return result
    }

    private fun readTuning(misc: Map<String, String>): Tuning {
        val parsed = partAccs.firstOrNull { it.measuredTuning.isNotEmpty() }?.measuredTuning
        if (parsed == null || parsed == STANDARD_TUNING_MIDI) return standardTuning()
        val tuningId = misc["guitarscore.tuning_id"] ?: "custom"
        val name = misc["guitarscore.tuning_name"] ?: tuningId
        val strings = (1..6).map { stringId ->
            val midi = parsed[stringId] ?: STANDARD_TUNING_MIDI.getValue(stringId)
            val pitch = Pitch(midi)
            StringTuning(
                string_id = stringId,
                open_pitch_midi = midi,
                open_pitch_name = pitch.fullName,
                open_string_label = "$stringId 弦 ${pitch.name}",
            )
        }
        return Tuning(version = CONTRACT_VERSION, tuning_id = tuningId, name = name, strings = strings)
    }

    private fun standardTuning(): Tuning =
        ModelTuning.Standard.toContractTuning(tuningId = "standard")

    // ── 路径 ────────────────────────────────────────────────────────────────

    private fun pathPartList(): String = "$SCORE_ROOT/part-list"
    private fun pathScorePart(index: Int): String = "${pathPartList()}/score-part[${index + 1}]"
    private fun pathPart(partIndex: Int): String = "$SCORE_ROOT/part[${partIndex + 1}]"
    private fun pathMeasure(partIndex: Int, measureIndex: Int): String =
        "${pathPart(partIndex)}/measure[${measureIndex + 1}]"

    // ── 小工具 ──────────────────────────────────────────────────────────────

    private fun ticksOf(units: Long, divisions: Int): Long {
        if (divisions <= 0) return units
        return (units * ticksPerQuarter + divisions / 2) / divisions
    }

    private fun durationTicks(el: XmlElement, divisions: Int): Long {
        val duration = el.textOf("duration")?.toLongOrNull() ?: return 0L
        return ticksOf(duration, divisions)
    }

    /** 由 `<type>/<dot>/<time-modification>` 推得的时值；缺 type 返回 null。 */
    private fun notatedTicks(note: XmlElement): Long? {
        val base = notatedType(note.textOf("type") ?: return null) ?: return null
        var num = base.first
        var den = base.second
        val dots = note.childrenOf("dot").size
        if (dots > 0) {
            num *= (1L shl (dots + 1)) - 1L
            den *= (1L shl dots)
        }
        note.child("time-modification")?.let { tm ->
            val actual = tm.textOf("actual-notes")?.toLongOrNull()
            val normal = tm.textOf("normal-notes")?.toLongOrNull()
            if (actual != null && normal != null && actual > 0 && normal > 0) {
                num *= normal
                den *= actual
            }
        }
        if (den <= 0L) return null
        return num * ticksPerQuarter / den
    }

    private fun notatedType(type: String): Pair<Long, Long>? = when (type.trim().lowercase()) {
        "maxima" -> 32L to 1L
        "long" -> 16L to 1L
        "breve" -> 8L to 1L
        "whole" -> 4L to 1L
        "half" -> 2L to 1L
        "quarter" -> 1L to 1L
        "eighth" -> 1L to 2L
        "16th" -> 1L to 4L
        "32nd" -> 1L to 8L
        "64th" -> 1L to 16L
        "128th" -> 1L to 32L
        "256th" -> 1L to 64L
        else -> null
    }

    private fun noteId(partIndex: Int, measureIndex: Int, seq: Int): String =
        "n${partIndex + 1}-$measureIndex-$seq"

    private fun partIdOf(el: XmlElement): String = el.attr("id")?.trim().orEmpty()

    private companion object {
        val KNOWN_MISC_FIELDS: Set<String> = setOf(
            "guitarscore.score_id",
            "guitarscore.score_revision",
            "guitarscore.capo",
            "guitarscore.tuning_id",
            "guitarscore.tuning_name",
        )
        const val FINGERING_SOURCE_PREFIX: String = "guitarscore.fingering_source."
        val FINGERING_SOURCE_KEY: Regex = Regex(
            """^guitarscore\.fingering_source\.p(\d+)\.m(\d+)\.n(\d+)$""",
        )

        /** 标准定弦 MIDI，按 1..6 弦（细→粗）。 */
        val STANDARD_TUNING_MIDI: Map<Int, Int> = mapOf(
            1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 内部数据结构
// ─────────────────────────────────────────────────────────────────────────────

private const val SCORE_ROOT = "/score-partwise"

/** 品位上限；与指板表一致（0 空弦，19 最高品）。 */
private const val STANDARD_MAX_FRET: Int = 19

/** 标准定弦 1..6 弦空弦 MIDI；EventBuilder 是顶层类，不能直接读 Parser 的私有 companion。 */
private val STANDARD_OPEN_MIDI_BY_STRING: Map<Int, Int> = mapOf(
    1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40,
)

private class PendingUnparsed(
    val parentPath: String,
    val raw: String,
    val reason: String,
)

private data class SlurSpan(
    val fromNoteId: String,
    val toNoteId: String,
    val kind: SlurKind,
    val startOrder: Long,
)

private data class VoiceKey(
    val partIndex: Int,
    val voiceString: String,
    val staffIndex: Int,
)

private data class WavyLineKey(val voiceKey: VoiceKey, val number: String)

private class WavyLineEvent(val type: String, val number: String)

private data class PartInfo(
    val id: String,
    val name: String,
    val instrument: String,
)

private class PartAccumulator(
    val partIndex: Int,
    val info: PartInfo,
) {
    var measureCount: Int = 0
    var staffCount: Int = 1
    var measuredTuning: Map<Int, Int> = emptyMap()

    fun toPart(): Part = Part(
        part_id = info.id,
        name = info.name,
        instrument = info.instrument,
        staff_count = staffCount.coerceIn(1, 2),
    )
}

private class PartState {
    var divisions: Int = 1
    var staves: Int = 1
    val tuning: MutableMap<Int, Int> = LinkedHashMap()
}

private class MeasureAccumulator(val index: Int) {
    var number: String? = null
    var contentEnd: Long = 0L
    val voices: MutableList<VoiceAccumulator> = ArrayList()
}

private class VoiceAccumulator(
    val partId: String,
    val staffIndex: Int,
) {
    val events: MutableList<EventBuilder> = ArrayList()
}

private class Cursor {
    var cursor: Long = 0L
    var lastNoteOnset: Long = 0L
    var lastNonChordNoteId: String? = null
    var noteSeq: Int = 0
}

private class PendingDynamics(
    val tick: Tick,
    val staffIndex: Int?,
    val value: String,
)

private class PendingWedge(
    val kind: String,
    val measureIndex: Int,
    val tick: Tick,
    val path: String,
    val element: XmlElement,
)

private class PendingTechniqueText(
    val text: String,
    val measureIndex: Int,
    val tick: Tick,
    val path: String,
    val element: XmlElement,
)

private class BeamState(val groupId: String)

/** 补记号的 pass 需要建造时的声部序号，而 `voice_index` 要到 assemble 阶段才分配。 */
private class IndexedBuilder(val voiceIndex: Int, val builder: EventBuilder)

/** 变音作用域的状态键：契约 §5 的 `(音名, 八度)`，没有声部/谱表维度（多声部共享）。 */
private data class AccidentalScopeKey(val stepIndex: Int, val octave: Int)

private class RepeatCandidate(
    val from: Int?,
    val to: Int?,
    val times: Int?,
    val partIndex: Int,
)

private data class EndingRange(
    val partIndex: Int,
    val from: Int,
    val to: Int?,
    val passes: List<Int>,
)

private class RangeWithPasses(val from: Int, val to: Int, val passes: List<Int>)

private class SegnoMarker(val measure: Int, val id: String?)

private class CodaMarker(val measure: Int, val id: String?)

private class ReplayJumpCandidate(
    val kind: JumpKind,
    val fromMeasure: Int,
    val segnoRef: String?,
    val codaRef: String?,
)

private class ToCodaCandidate(val fromMeasure: Int, val codaRef: String?)

/** 解析过程中可变的事件；最后 [build] 成契约 [Event]。 */
private class EventBuilder(
    val noteId: String,
    val seq: Int,
    val order: Long,
    val measureIndex: Int,
    val partIndex: Int,
    val staffIndex: Int,
    val voiceKey: VoiceKey,
    val onsetTick: Tick,
    val durationTick: Tick,
    val isRest: Boolean,
    val isGrace: Boolean,
    /** 解析时的定弦快照（1..6 弦空弦 MIDI）；用于反推人工泛音触弦节点。 */
    val openMidiByString: Map<Int, Int>,
) {
    var stepIndex: Int? = null
    var alter: Int = 0
    var octave: Int? = null
    var pitchMidi: Int? = null
    var accidentalDisplay: AccidentalDisplay? = null
    var tie: TieState? = null
    /** L-D6d：MusicXML `<dot>` 个数；无附点为 0（不是 null）。 */
    var dots: Int? = null
    /** L-D6l：装饰音的 <type>（小写，与 MusicXML 一致）；非装饰音恒为 null。 */
    var graceType: String? = null
    /** L-D6l：装饰音是否印刷斜杠（<grace slash>）；非装饰音恒为 null。 */
    var graceSlash: Boolean? = null
    var graceStealTime: Double? = null
    var dynamics: String? = null
    var stemDirection: StemDirection? = null
    var beamGroupId: String? = null
    var chordGroupId: String? = null
    var chordId: String? = null
    var stringId: Int? = null
    var fret: Int? = null
    var leftFinger: Int? = null
    var rightFinger: String? = null
    var harmonicKind: HarmonicKind? = null
    val slurIds: MutableList<String> = ArrayList()
    val articulations: MutableList<String> = ArrayList()
    val ornaments: MutableList<String> = ArrayList()
    val wavyLines: MutableList<WavyLineEvent> = ArrayList()
    var vibrato: Boolean = false

    fun build(voiceIndex: Int): Event {
        val sounding = !isRest
        val midi = if (sounding) pitchMidi else null
        val writtenStep = if (sounding) stepIndex else null
        val writtenOctave = if (sounding) octave else null
        val step = if (writtenStep != null) PitchCodec.stepAt(writtenStep) else null
        // pitch_name 是**书写拼写**，不是发声音名：谱号八度位移只改 pitch_midi。
        // 用 sounding MIDI 反推名字会把 G2 8vb 下的书写 C5 写成 "C4"，排版层照它
        // 定位就整页低一个八度（T-0103 回归）。这里与 step/alter/octave 同源。
        val writtenName = if (writtenStep != null && writtenOctave != null) {
            PitchCodec.writtenName(writtenStep, alter, writtenOctave)
        } else {
            null
        }
        return Event(
            note_id = noteId,
            measure_index = measureIndex,
            voice_index = voiceIndex,
            staff_index = staffIndex,
            onset_tick = onsetTick,
            duration_tick = if (isGrace) 0L else durationTick,
            pitch_midi = midi,
            pitch_name = writtenName,
            step = step,
            alter = if (sounding && step != null) alter else null,
            octave = if (sounding && step != null) octave else null,
            accidental_display = if (sounding) accidentalDisplay else null,
            is_rest = isRest,
            is_grace = isGrace,
            grace_steal_time = if (isGrace) graceStealTime else null,
            grace_type = if (isGrace) graceType else null,
            grace_slash = if (isGrace) graceSlash else null,
            chord_id = chordId,
            tie = tie,
            slur_ids = slurIds.distinct().sorted(),
            articulations = articulations.distinct(),
            ornaments = ornaments.distinct(),
            techniques = if (harmonicKind != null || vibrato) {
                Techniques(
                    harmonic = harmonicKind?.let { kind ->
                        when (kind) {
                            // 自然泛音：MusicXML 的 <fret> 通常就是触弦节点。只在它是合法节点时
                            // 采用；不是节点则留 null，让引擎按 12/7/5/4 枚举。
                            HarmonicKind.NATURAL -> HarmonicTechnique(
                                kind = kind,
                                node = fret?.takeIf { it in HarmonicNodes.intervalsByNode },
                                left_fret = null,
                                right_node = null,
                            )

                            // 人工泛音：<fret> 是左手按弦品；触弦节点 MusicXML 没有数值字段，
                            // 但可由「实际发声音高 −（该弦空弦 + 按弦品）」反推 12/7/5/4。
                            HarmonicKind.ARTIFICIAL -> {
                                val left = fret?.takeIf { it in 1..STANDARD_MAX_FRET }
                                val right = if (left != null && stringId != null && midi != null) {
                                    openMidiByString[stringId]?.let { open ->
                                        HarmonicNodes.inferArtificialNode(midi, open, left)
                                    }
                                } else {
                                    null
                                }
                                HarmonicTechnique(
                                    kind = kind,
                                    node = null,
                                    left_fret = left,
                                    right_node = right,
                                )
                            }
                        }
                    },
                    tremolo = null,
                    // MusicXML 的 wavy-line 不携带深度/速度；契约字段必填，0 表示未指定。
                    vibrato = if (vibrato) VibratoTechnique(depth = 0.0, rate = 0.0) else null,
                    barre = null,
                    rasgueado = null,
                    percussive = null,
                    pizzicato = null,
                )
            } else {
                null
            },
            dynamics = dynamics,
            velocity = null,
            stem_direction = stemDirection,
            beam_group_id = beamGroupId,
            string_id = if (sounding) stringId else null,
            fret = if (sounding) fret else null,
            left_finger = if (sounding) leftFinger else null,
            right_finger = if (sounding) rightFinger else null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
            dots = dots,
        )
    }
}

/**
 * 装饰音 `<type>` 的 MusicXML 取值（契约 1.2.0 `Event.grace_type`，L-D6l）。
 * 大小写按 MusicXML 规范为小写；解析时统一转小写。
 */
internal val GRACE_NOTE_TYPES: Set<String> = setOf(
    "1024th", "512th", "256th", "128th", "64th", "32nd", "16th",
    "eighth", "quarter", "half", "whole", "breve", "long", "maxima",
)

// ─────────────────────────────────────────────────────────────────────────────
// 格式识别与 tick 分辨率（导入/导出共用）
// ─────────────────────────────────────────────────────────────────────────────

internal fun looksLikeZip(bytes: ByteArray): Boolean {
    if (bytes.size < 4) return false
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    val b2 = bytes[2].toInt() and 0xFF
    val b3 = bytes[3].toInt() and 0xFF
    if (b0 != 0x50 || b1 != 0x4B) return false
    return (b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06) || (b2 == 0x07 && b3 == 0x08)
}

internal fun looksLikeMidi(bytes: ByteArray): Boolean {
    if (bytes.size < 4) return false
    return bytes[0] == 'M'.code.toByte() && bytes[1] == 'T'.code.toByte() &&
        bytes[2] == 'h'.code.toByte() && bytes[3] == 'd'.code.toByte()
}

/**
 * 由 `<divisions>` 集合选择 `ticks_per_quarter`：取所有 divisions 的公倍数，
 * 且落在 480..3840；这样 `duration * tpq / divisions` 恒为整数。
 */
internal fun resolveTicksPerQuarter(values: Set<Int>): Int {
    if (values.isEmpty()) return DEFAULT_TICKS_PER_QUARTER
    var lcm = 1L
    for (value in values) {
        if (value <= 0) continue
        lcm = lcmOf(lcm, value.toLong())
        if (lcm > 1_000_000L) return MAX_TICKS_PER_QUARTER
    }
    val multiplier = if (lcm >= DEFAULT_TICKS_PER_QUARTER) 1L else
        (DEFAULT_TICKS_PER_QUARTER + lcm - 1) / lcm
    val candidate = lcm * multiplier
    return when {
        candidate in DEFAULT_TICKS_PER_QUARTER.toLong()..MAX_TICKS_PER_QUARTER.toLong() -> candidate.toInt()
        candidate > MAX_TICKS_PER_QUARTER -> MAX_TICKS_PER_QUARTER
        else -> DEFAULT_TICKS_PER_QUARTER
    }
}

private fun gcd(a: Long, b: Long): Long {
    var x = a
    var y = b
    while (y != 0L) {
        val t = x % y
        x = y
        y = t
    }
    return if (x == 0L) 1L else x
}

private fun lcmOf(a: Long, b: Long): Long {
    val result = a / gcd(a, b) * b
    return if (result <= 0L) 1_000_001L else result
}
