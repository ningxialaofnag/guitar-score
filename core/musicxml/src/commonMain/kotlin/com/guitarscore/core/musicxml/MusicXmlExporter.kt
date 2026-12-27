package com.guitarscore.core.musicxml

import com.guitarscore.contract.Event
import com.guitarscore.contract.ExpressionText
import com.guitarscore.contract.Hairpin
import com.guitarscore.contract.ChordFrame
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Part
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.Voice
import com.guitarscore.contract.Volta
import com.guitarscore.core.model.Pitch

/**
 * [Score] → MusicXML 文本（`score-partwise`）。
 *
 * ## 为什么解析器旁边必须有一个导出器
 *
 * 契约只声明了 `parse`，但 H2 的验法是「导入 → 导出 → 再导入：未解析节点数量与顺序
 * 不变」，没有导出器这条就测不了。本对象是 [MusicXmlScoreParser] 的对偶：按
 * `UnparsedNode.parent_path` 把原始片段放回父元素（顺序按 `order_index`），使
 * `parse(write(parse(x)))` 与 `parse(x)` 逐字段相等。
 *
 * ## 往返的确定性做法
 *
 * - **音符顺序**：优先按 `note_id`（`n{part}-{measure}-{seq}`）还原源文档顺序，
 *   这样 note 级未解析片段的父路径（`note[k]`）仍然对得上；手工构造的 Score
 *   没有该格式，退化为 `(onset, voice, 和弦组, note_id)`。
 * - **游标**：用 `<forward>` / `<backup>` 把每个音的绝对 `onset_tick` 重新摆好，
 *   所以声部交错、backup 分段、和弦都能稳定还原；`<chord/>` 仍按和弦组写。
 * - **divisions**：全曲写 `score.ticks_per_quarter`，所以 `<duration>` 就是 tick 数。
 * - **可推导元素**：`<type>` / `<dot>` / `<time-modification>` 由 `duration_tick`
 *   推出（`<type>` 是可选元素，推不出精确值时省略）。若该 note 上已有
 *   type/dot/time-modification 的未解析片段，则不写推导值，避免与原文叠加。
 *
 * ## 不写什么
 *
 * 不写 `<bar-style>`、`<print>`、`<defaults>` 这类纯排版元素，也不写属性级排版
 * （`default-x` 等）：它们不在模型里。源文件里若有对应的**元素**，会作为未解析
 * 片段原样放回。分页、记号位置、表情文字定位属于契约 §4 明确允许的往返差异。
 */
object MusicXmlWriter {

    /** 导出为文本（UTF-8；调用方决定写文件还是传字节）。 */
    fun write(score: Score): String = Writer(score).build()

    /** 导出为字节；与 [MusicXmlScoreParser.parse] 配对使用。 */
    fun writeBytes(score: Score): ByteArray = write(score).encodeToByteArray()
}

private class Writer(private val score: Score) {

    private val sb = StringBuilder(64 * 1024)

    private val fragments: Map<String, List<UnparsedNode>> = score.unparsed_nodes
        .groupBy { it.parent_path }
        .mapValues { (_, nodes) -> nodes.sortedBy { it.order_index } }
    private val inserted = HashSet<String>()

    private val slurNumbers: Map<String, Int> =
        score.slurs.mapIndexed { index, slur -> slur.slur_id to index + 1 }.toMap()
    private val slurStarts: Map<String, List<Slur>> = score.slurs.groupBy { it.from_note_id }
    private val slurStops: Map<String, List<Slur>> = score.slurs.groupBy { it.to_note_id }
    private val glissandoNumbers: Map<String, Int> =
        score.glissandos.mapIndexed { index, glissando -> glissando.glissando_id to index + 1 }.toMap()
    private val glissandoStarts =
        score.glissandos.groupBy { it.from_note_id }
    private val glissandoStops =
        score.glissandos.groupBy { it.to_note_id }

    /** vibrato 跨度的首尾音：MusicXML 用 wavy-line start/stop 表达，每段跨度只写一次。 */
    private val vibratoBoundaries: Pair<Set<String>, Set<String>> = computeVibratoBoundaries()
    private val vibratoStarts: Set<String> = vibratoBoundaries.first
    private val vibratoStops: Set<String> = vibratoBoundaries.second

    private val repeatsByFrom: Map<Int, List<Repeat>> =
        score.playback_map.repeats.groupBy { it.from_measure_index }
    private val repeatsByTo: Map<Int, List<Repeat>> =
        score.playback_map.repeats.groupBy { it.to_measure_index }
    private val voltasByStart: Map<Int, List<Volta>> =
        score.playback_map.voltas.groupBy { it.from_measure_index }
    private val voltasByStop: Map<Int, List<Volta>> =
        score.playback_map.voltas.groupBy { it.to_measure_index }
    private val jumpsByMeasure: Map<Int, List<Jump>> =
        score.playback_map.jumps.groupBy { it.from_measure_index }
    private val jumps: List<Jump> = score.playback_map.jumps
    private val keysByMeasure: Map<Int, KeySignature> =
        score.key_signatures.groupBy { it.measure_index }.mapValues { it.value.last() }
    private val timesByMeasure: Map<Int, TimeSignature> =
        score.time_signatures.groupBy { it.measure_index }.mapValues { it.value.last() }
    private val temposByMeasure: Map<Int, List<TempoMark>> =
        score.tempo_map.groupBy { it.measure_index }
    private val rehearsalsByMeasure: Map<Int, List<String>> = score.rehearsal_marks
        .groupBy { it.measure_index }
        .mapValues { (_, marks) -> marks.map { it.text }.distinct() }
    private val expressionsByMeasure: Map<Int, List<ExpressionText>> = score.expression_texts
        .groupBy { it.measure_index }
        .mapValues { (_, marks) ->
            marks.distinct().sortedWith(compareBy({ it.tick_in_measure }, { it.text }))
        }
    private val harmoniesByMeasure: Map<Int, List<HarmonyMark>> = score.harmonies
        .groupBy { it.measure_index }
        .mapValues { (_, marks) ->
            marks.sortedWith(compareBy({ it.tick_in_measure }, { it.text }, { it.kind }))
        }

    /** 跳转目标小节集合：segno 目标、coda 目标、fine 目标。 */
    private val segnoTargets: Set<Int> =
        jumps.filter { it.kind == JumpKind.DS }.mapNotNull { it.target_measure_index }.toSet()
    private val codaTargets: Set<Int> = buildSet {
        jumps.filter { it.kind == JumpKind.CODA }.forEach { add(it.from_measure_index) }
        jumps.forEach { jump -> jump.coda_measure_index?.let { add(it) } }
        jumps.filter { it.kind == JumpKind.TO_CODA }.forEach { jump ->
            jump.target_measure_index?.let { add(it) }
        }
    }
    private val fineTargets: Set<Int> = buildSet {
        jumps.filter { it.kind == JumpKind.FINE }.forEach { add(it.from_measure_index) }
        jumps.forEach { jump -> jump.fine_measure_index?.let { add(it) } }
    }

    private var cursorTick: Long = 0L

    fun build(): String {
        line(0, """<?xml version="1.0" encoding="UTF-8"?>""")
        line(
            0,
            """<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" """ +
                """"http://www.musicxml.org/dtds/partwise.dtd">""",
        )
        line(
            0,
            """<score-partwise version="${XmlEscape.attribute(score.source.musicxml_version ?: "4.0")}">""",
        )
        writeWork()
        writeMovementTitle()
        writeIdentification()
        appendFragments(PATH_ROOT, 1)
        writePartList()
        score.parts.forEachIndexed { index, part -> writePart(index, part) }
        appendLeftovers()
        line(0, "</score-partwise>")
        return sb.toString()
    }

    // ── 谱面头部 ────────────────────────────────────────────────────────────

    private fun writeWork() {
        val path = "$PATH_ROOT/work"
        if (!fragments.containsKey(path)) return
        line(1, "<work>")
        appendFragments(path, 2)
        line(1, "</work>")
    }

    private fun writeMovementTitle() {
        val title = score.meta.title ?: return
        line(1, "<movement-title>${XmlEscape.text(title)}</movement-title>")
    }

    private fun writeIdentification() {
        val identificationPath = "$PATH_ROOT/identification"
        val encodingPath = "$identificationPath/encoding"
        val miscPath = "$identificationPath/miscellaneous"
        val meta = score.meta

        line(1, "<identification>")
        meta.composer?.let { line(2, """<creator type="composer">${XmlEscape.text(it)}</creator>""") }
        meta.arranger?.let { line(2, """<creator type="arranger">${XmlEscape.text(it)}</creator>""") }
        meta.copyright?.let { line(2, "<rights>${XmlEscape.text(it)}</rights>") }
        if (meta.source_note != null || fragments.containsKey(encodingPath)) {
            line(2, "<encoding>")
            meta.source_note?.let { line(3, "<software>${XmlEscape.text(it)}</software>") }
            appendFragments(encodingPath, 3)
            line(2, "</encoding>")
        }
        line(2, "<miscellaneous>")
        writeMiscField("guitarscore.score_id", score.score_id)
        writeMiscField("guitarscore.score_revision", score.score_revision.toString())
        if (score.capo != 0) writeMiscField("guitarscore.capo", score.capo.toString())
        if (!isStandardTuning(score.tuning)) {
            writeMiscField("guitarscore.tuning_id", score.tuning.tuning_id)
            writeMiscField("guitarscore.tuning_name", score.tuning.name)
        }
        writeFingeringSources()
        appendFragments(miscPath, 3)
        line(2, "</miscellaneous>")
        appendFragments(identificationPath, 2)
        line(1, "</identification>")
    }

    /**
     * 指法来源不是 MusicXML 的标准字段，但它是产品自己的编辑语义：
     * 「用户确认过」和「求解器可以重算」必须区分，否则写盘再打开时校对好的
     * 弦/品/左右手会被自动解覆盖。
     *
     * 这里存在 identification/miscellaneous 的隐藏元数据里，不往音符可见内容里
     * 加任何标签。键按实际写出的小节内音符序号定位（与解析器的 note_id 同口径；
     * 整本页前缀 note_id 写盘时会被重新编号，所以不能直接用旧 note_id 做键）。
     */
    private fun writeFingeringSources() {
        for ((partIndex, part) in score.parts.withIndex()) {
            score.measures.forEachIndexed { measureIndex, measure ->
                val events = orderEvents(
                    measure.voices.filter { it.part_id == part.part_id }.flatMap { it.events },
                )
                events.forEachIndexed { index, event ->
                    val source = event.fingering_source ?: return@forEachIndexed
                    writeMiscField(
                        "guitarscore.fingering_source.p$partIndex.m$measureIndex.n${index + 1}",
                        source.wire,
                    )
                }
            }
        }
    }

    private fun writeMiscField(name: String, value: String) {
        line(
            3,
            """<miscellaneous-field name="${XmlEscape.attribute(name)}">${XmlEscape.text(value)}</miscellaneous-field>""",
        )
    }

    private fun writePartList() {
        val partListPath = "$PATH_ROOT/part-list"
        line(1, "<part-list>")
        appendFragments(partListPath, 2)
        score.parts.forEachIndexed { index, part ->
            val path = "$partListPath/score-part[${index + 1}]"
            line(2, """<score-part id="${XmlEscape.attribute(part.part_id)}">""")
            line(3, "<part-name>${XmlEscape.text(part.name)}</part-name>")
            if (part.instrument.isNotEmpty()) {
                line(3, """<score-instrument id="${XmlEscape.attribute(part.part_id)}-I1">""")
                line(4, "<instrument-name>${XmlEscape.text(part.instrument)}</instrument-name>")
                line(3, "</score-instrument>")
            }
            appendFragments(path, 3)
            line(2, "</score-part>")
        }
        line(1, "</part-list>")
    }

    // ── 声部 / 小节 ─────────────────────────────────────────────────────────

    private fun writePart(partIndex: Int, part: Part) {
        val partPath = "$PATH_ROOT/part[${partIndex + 1}]"
        line(1, """<part id="${XmlEscape.attribute(part.part_id)}">""")
        score.measures.forEachIndexed { measureIndex, measure ->
            writeMeasure(partIndex, part, measure, measureIndex)
        }
        appendFragments(partPath, 2)
        line(1, "</part>")
    }

    private fun writeMeasure(partIndex: Int, part: Part, measure: Measure, measureIndex: Int) {
        val measurePath = "$PATH_ROOT/part[${partIndex + 1}]/measure[${measureIndex + 1}]"
        line(2, """<measure number="${XmlEscape.attribute(measure.number)}">""")
        writeAttributes(partIndex, part, measureIndex, measurePath)
        writeHarmonies(measureIndex)
        writeMeasureStartMarkers(measureIndex)
        writeRehearsals(measureIndex)
        writeExpressionTexts(measureIndex)
        cursorTick = 0L
        writeNotes(partIndex, part, measure, measureIndex, measurePath)
        writeMeasureEndMarkers(measureIndex)
        writeMeasureFragmentContainers(measurePath)
        appendFragments(measurePath, 3)
        line(2, "</measure>")
    }

    private fun writeAttributes(
        partIndex: Int,
        part: Part,
        measureIndex: Int,
        measurePath: String,
    ) {
        val attributesPath = "$measurePath/attributes"
        val key = keysByMeasure[measureIndex]
        val time = timesByMeasure[measureIndex]
        val isFirst = measureIndex == 0
        val hasFragments = fragments.containsKey(attributesPath)
        val staffDetailsPath = "$attributesPath/staff-details"
        val hasStaffDetailsFragments = fragments.containsKey(staffDetailsPath)
        val needsStaffDetails = isFirst && partIndex == 0 && !isStandardTuning(score.tuning)
        if (!isFirst && key == null && time == null && !hasFragments && !hasStaffDetailsFragments) return

        line(3, "<attributes>")
        if (isFirst) line(4, "<divisions>${score.ticks_per_quarter}</divisions>")
        key?.let {
            line(4, "<key>")
            line(5, "<fifths>${it.fifths}</fifths>")
            line(5, "<mode>${it.mode.wire}</mode>")
            line(4, "</key>")
        }
        time?.let {
            line(4, "<time>")
            line(5, "<beats>${it.beats}</beats>")
            line(5, "<beat-type>${it.beat_type}</beat-type>")
            line(4, "</time>")
        }
        if (isFirst && part.staff_count > 1) line(4, "<staves>${part.staff_count}</staves>")
        if (needsStaffDetails) writeStaffDetails()
        if (hasStaffDetailsFragments) {
            line(4, "<staff-details>")
            appendFragments(staffDetailsPath, 5)
            line(4, "</staff-details>")
        }
        appendFragments(attributesPath, 4)
        line(3, "</attributes>")
    }

    private fun writeStaffDetails() {
        line(4, "<staff-details>")
        for (stringId in 1..6) {
            val midi = score.tuning.strings.firstOrNull { it.string_id == stringId }?.open_pitch_midi
                ?: continue
            val pitch = Pitch(midi)
            val alter = if (pitch.name.contains('#')) 1 else 0
            line(5, """<staff-tuning line="$stringId">""")
            line(6, "<tuning-step>${pitch.letter}</tuning-step>")
            if (alter != 0) line(6, "<tuning-alter>$alter</tuning-alter>")
            line(6, "<tuning-octave>${pitch.octave}</tuning-octave>")
            line(5, "</staff-tuning>")
        }
        line(4, "</staff-details>")
    }

    private fun writeMeasureStartMarkers(measureIndex: Int) {
        // 反复起点：同一起点可能嵌套多个反复，按 to 降序写，配合解析器的 LIFO 栈。
        val forwards = repeatsByFrom[measureIndex].orEmpty().sortedByDescending { it.to_measure_index }
        for (repeat in forwards) {
            line(3, """<barline location="left">""")
            line(4, """<repeat direction="forward"/>""")
            line(3, "</barline>")
        }
        for (groupId in voltasByStart[measureIndex].orEmpty().map { it.volta_group_id }.distinct()) {
            val numbers = voltasByStart[measureIndex].orEmpty()
                .filter { it.volta_group_id == groupId }
                .map { it.pass_number }
                .distinct()
                .sorted()
                .joinToString(",")
            line(3, """<barline location="left">""")
            line(4, """<ending number="$numbers" type="start"/>""")
            line(3, "</barline>")
        }

        for (jump in jumpsByMeasure[measureIndex].orEmpty()) {
            when (jump.kind) {
                JumpKind.DC -> line(3, """<sound dacapo="yes"/>""")
                JumpKind.DS -> {
                    val target = jump.target_measure_index
                    val segnoAttr = if (target != null) """dalsegno="gs-segno-$target"""" else """dalsegno="segno""""
                    val codaAttr = jump.coda_measure_index?.let { """ tocoda="gs-coda-$it"""" } ?: ""
                    line(3, """<sound $segnoAttr$codaAttr/>""")
                }

                JumpKind.FINE -> line(3, """<sound fine="yes"/>""")
                JumpKind.TO_CODA -> jump.target_measure_index?.let {
                    line(3, """<sound tocoda="gs-coda-$it"/>""")
                }

                JumpKind.CODA -> Unit
            }
        }

        if (measureIndex in segnoTargets) {
            line(3, "<direction placement=\"above\">")
            line(4, "<direction-type><segno/></direction-type>")
            line(4, """<sound segno="gs-segno-$measureIndex"/>""")
            line(3, "</direction>")
        }
        if (measureIndex in codaTargets) {
            line(3, "<direction placement=\"above\">")
            line(4, "<direction-type><coda/></direction-type>")
            line(4, """<sound coda="gs-coda-$measureIndex"/>""")
            line(3, "</direction>")
        }
        val hasFineJumpHere = jumps.any { it.kind == JumpKind.FINE && it.from_measure_index == measureIndex }
        if (measureIndex in fineTargets && !hasFineJumpHere) {
            line(3, """<sound fine="yes"/>""")
        }
    }

    private fun writeMeasureEndMarkers(measureIndex: Int) {
        for (groupId in voltasByStop[measureIndex].orEmpty().map { it.volta_group_id }.distinct()) {
            val numbers = voltasByStop[measureIndex].orEmpty()
                .filter { it.volta_group_id == groupId }
                .map { it.pass_number }
                .distinct()
                .sorted()
                .joinToString(",")
            line(3, """<barline location="right">""")
            line(4, """<ending number="$numbers" type="stop"/>""")
            line(3, "</barline>")
        }
        for (repeat in repeatsByTo[measureIndex].orEmpty().distinctBy { it.from_measure_index to it.times }) {
            line(3, """<barline location="right">""")
            if (repeat.times != 2) {
                line(4, """<repeat direction="backward" times="${repeat.times}"/>""")
            } else {
                line(4, """<repeat direction="backward"/>""")
            }
            line(3, "</barline>")
        }
    }

    /**
     * 未解析片段原本可能嵌在 `<direction>` / `<direction-type>` / `<barline>` 里。
     * 这些容器本身没有模型字段，导出时按父路径重建一个只装片段的最小容器，
     * 这样再解析时父路径与 reason 与第一次完全一致（H2 的往返要求）。
     */
    private fun writeMeasureFragmentContainers(measurePath: String) {
        val directionPath = "$measurePath/direction"
        val directionTypePath = "$directionPath/direction-type"
        val barlinePath = "$measurePath/barline"
        if (fragments.containsKey(directionTypePath)) {
            line(3, "<direction placement=\"above\">")
            line(4, "<direction-type>")
            appendFragments(directionTypePath, 5)
            line(4, "</direction-type>")
            line(3, "</direction>")
        }
        if (fragments.containsKey(directionPath)) {
            line(3, "<direction placement=\"above\">")
            appendFragments(directionPath, 4)
            line(3, "</direction>")
        }
        if (fragments.containsKey(barlinePath)) {
            line(3, "<barline location=\"right\">")
            appendFragments(barlinePath, 4)
            line(3, "</barline>")
        }
    }

    /**
     * 和弦标记（契约 1.4.0）：写在小节开头、音符之前；`tick_in_measure > 0` 时用
     * `<offset>` 定位（单位 divisions；导出时 divisions == ticks_per_quarter，所以
     * offset 就是 tick 数）。显式指板图按 MusicXML `<frame>` 写回；没有时保持没有，
     * 排版层自动推导的图不落盘。解析器在 cursor=0 时读 offset，可逐字段往返。
     */
    private fun writeHarmonies(measureIndex: Int) {
        val harmonies = harmoniesByMeasure[measureIndex] ?: return
        for (harmony in harmonies) {
            if (harmony.text.isBlank()) continue
            line(3, "<harmony>")
            line(4, "<root>")
            line(5, "<root-step>${XmlEscape.text(harmony.root_step.wire)}</root-step>")
            if (harmony.root_alter != 0) {
                line(5, "<root-alter>${harmony.root_alter}</root-alter>")
            }
            line(4, "</root>")
            val kindTextAttr = harmony.kind_text?.let {
                " text=\"" + XmlEscape.attribute(it) + "\""
            } ?: ""
            line(4, "<kind$kindTextAttr>${XmlEscape.text(harmony.kind)}</kind>")
            val bassStep = harmony.bass_step
            if (bassStep != null) {
                line(4, "<bass>")
                line(5, "<bass-step>${XmlEscape.text(bassStep.wire)}</bass-step>")
                val bassAlter = harmony.bass_alter ?: 0
                if (bassAlter != 0) {
                    line(5, "<bass-alter>$bassAlter</bass-alter>")
                }
                line(4, "</bass>")
            }
            harmony.frame?.let { writeChordFrame(it) }
            if (harmony.tick_in_measure > 0) {
                line(4, "<offset>${harmony.tick_in_measure}</offset>")
            }
            line(3, "</harmony>")
        }
    }

    /** 写六弦 `<frame>`（契约 1.4.0）；未出现的弦按 MusicXML 语义即闷音/不弹。 */
    private fun writeChordFrame(frame: ChordFrame) {
        line(4, "<frame>")
        line(5, "<frame-strings>6</frame-strings>")
        line(5, "<frame-frets>${frame.fret_count}</frame-frets>")
        if (frame.first_fret != 1) {
            line(5, "<first-fret>${frame.first_fret}</first-fret>")
        }
        // 低音弦在前（6→1），让 <barre type="start"> 先于 stop 出现，和 MusicXML
        // 示例/多数制谱软件的输出一致，方便其它软件消费。
        for (string in frame.strings.sortedByDescending { it.string }) {
            line(5, "<frame-note>")
            line(6, "<string>${string.string}</string>")
            line(6, "<fret>${string.fret}</fret>")
            string.finger?.let { line(6, "<fingering>$it</fingering>") }
            val barre = when {
                frame.barres.any { it.fret == string.fret && it.from_string == string.string } -> "start"
                frame.barres.any { it.fret == string.fret && it.to_string == string.string } -> "stop"
                else -> null
            }
            if (barre != null) line(6, "<barre type=\"$barre\"/>")
            line(5, "</frame-note>")
        }
        line(4, "</frame>")
    }

    private fun writeRehearsals(measureIndex: Int) {
        for (text in rehearsalsByMeasure[measureIndex].orEmpty()) {
            line(3, "<direction placement=\"above\">")
            line(4, "<direction-type><rehearsal>${XmlEscape.text(text)}</rehearsal></direction-type>")
            line(3, "</direction>")
        }
    }

    private fun writeExpressionTexts(measureIndex: Int) {
        for (mark in expressionsByMeasure[measureIndex].orEmpty()) {
            line(3, "<direction placement=\"above\">")
            line(4, "<direction-type><words>${XmlEscape.text(mark.text)}</words></direction-type>")
            line(3, "</direction>")
        }
    }

    // ── 音符 ────────────────────────────────────────────────────────────────

    private fun writeNotes(
        partIndex: Int,
        part: Part,
        measure: Measure,
        measureIndex: Int,
        measurePath: String,
    ) {
        val partVoices: List<Voice> = measure.voices.filter { it.part_id == part.part_id }
        val events = orderEvents(partVoices.flatMap { it.events })
        val beamRoles = beamRoles(events)
        val tempos = if (partIndex == 0) {
            temposByMeasure[measureIndex].orEmpty().sortedBy { it.tick_in_measure }
        } else {
            emptyList()
        }
        var tempoCursor = 0
        // RFC-2026-023: a printed technique text is a <words>+<dashes start>
        // direction at its from tick and a <dashes stop> at its to tick.  Write
        // them before the notes with their own forward/backup cursor; the
        // per-note marker timeline below still starts at tick 0.
        val techniqueMarkers: List<TechniqueMarker> = if (partIndex == 0) {
            val list = ArrayList<TechniqueMarker>()
            score.technique_texts.forEachIndexed { index, mark ->
                if (mark.from_measure_index == measureIndex) {
                    list += TechniqueMarker(mark.from_tick_in_measure, "start", index + 1, mark.text)
                }
                if (mark.to_measure_index == measureIndex) {
                    list += TechniqueMarker(mark.to_tick_in_measure, "stop", index + 1, null)
                }
            }
            list.sortedWith(
                compareBy({ it.tick }, { if (it.type == "stop") 0 else 1 }, { it.number }),
            )
        } else {
            emptyList()
        }
        if (techniqueMarkers.isNotEmpty()) {
            var techniqueCursor = 0L
            for (marker in techniqueMarkers) {
                if (marker.tick > techniqueCursor) {
                    line(3, "<forward><duration>${marker.tick - techniqueCursor}</duration></forward>")
                    techniqueCursor = marker.tick
                }
                writeTechniqueText(marker)
            }
            if (techniqueCursor > 0) {
                line(3, "<backup><duration>$techniqueCursor</duration></backup>")
            }
        }
        // RFC-2026-019: a printed hairpin is a pair of <wedge> directions at
        // its two measured ticks (start type crescendo/diminuendo, then stop).
        val wedgeMarkers: List<WedgeMarker> = if (partIndex == 0) {
            val list = ArrayList<WedgeMarker>()
            score.hairpins.forEachIndexed { index, hairpin ->
                if (hairpin.from_measure_index == measureIndex) {
                    list += WedgeMarker(hairpin.from_tick_in_measure, hairpin.kind, index + 1)
                }
                if (hairpin.to_measure_index == measureIndex) {
                    list += WedgeMarker(hairpin.to_tick_in_measure, "stop", index + 1)
                }
            }
            list.sortedWith(compareBy({ it.tick }, { if (it.type == "stop") 0 else 1 }, { it.number }))
        } else {
            emptyList()
        }
        var wedgeCursor = 0
        val writtenDynamicSlots = HashSet<Pair<Long, Int>>()

        // One merged timeline for tempo and hairpin directions so forward /
        // backup always reflects the true printed cursor.
        fun flushMarkers(upToTick: Long) {
            while (true) {
                val tempo = tempos.getOrNull(tempoCursor)
                val wedge = wedgeMarkers.getOrNull(wedgeCursor)
                val tempoTick = tempo?.tick_in_measure
                val wedgeTick = wedge?.tick
                if (tempoTick == null && wedgeTick == null) return
                val takeTempo = when {
                    tempoTick == null -> false
                    wedgeTick == null -> true
                    else -> tempoTick <= wedgeTick
                }
                val tick = if (takeTempo) tempoTick!! else wedgeTick!!
                if (tick > upToTick) return
                moveCursorTo(tick)
                if (takeTempo) {
                    writeTempo(tempo!!)
                    tempoCursor++
                } else {
                    writeWedge(wedge!!)
                    wedgeCursor++
                }
            }
        }

        for (event in events) {
            val isChordMember = event.chord_id != null && event.note_id != event.chord_id
            if (!isChordMember) {
                moveCursorTo(event.onset_tick)
                flushMarkers(event.onset_tick)
                // flushMarkers 可能为了摆记号把游标挪走，回到本音位置。
                moveCursorTo(event.onset_tick)
            }
            if (event.dynamics != null) {
                val slot = event.onset_tick to event.staff_index
                if (writtenDynamicSlots.add(slot)) {
                    line(3, "<direction placement=\"below\">")
                    line(4, "<direction-type><dynamics><${event.dynamics}/></dynamics></direction-type>")
                    line(3, "</direction>")
                }
            }
            val notePath = "$measurePath/note[${sourceSeq(event)}]"
            writeNote(event, part, notePath, beamRoles, isChordMember)
            if (!event.is_grace && !isChordMember) cursorTick += event.duration_tick
        }
        // 最后一个音之后才发生的速度/发夹记号：按各自的 tick 用 forward/backup 摆准
        flushMarkers(Long.MAX_VALUE)
    }

    private fun writeTechniqueText(marker: TechniqueMarker) {
        line(3, "<direction placement=\"below\">")
        if (marker.type == "start") {
            line(
                4,
                "<direction-type><words>${XmlEscape.text(marker.text ?: "")}</words>" +
                    "<dashes type=\"start\" number=\"${marker.number}\"/></direction-type>",
            )
        } else {
            line(
                4,
                "<direction-type><dashes type=\"stop\" number=\"${marker.number}\"/></direction-type>",
            )
        }
        line(3, "</direction>")
    }

    private fun writeWedge(marker: WedgeMarker) {
        line(3, "<direction placement=\"below\">")
        line(
            4,
            "<direction-type><wedge type=\"${marker.type}\" number=\"${marker.number}\"/></direction-type>",
        )
        line(3, "</direction>")
    }

    private fun moveCursorTo(target: Long) {
        if (target == cursorTick) return
        if (target > cursorTick) {
            line(3, "<forward><duration>${target - cursorTick}</duration></forward>")
        } else {
            line(3, "<backup><duration>${cursorTick - target}</duration></backup>")
        }
        cursorTick = target
    }

    private fun writeTempo(tempo: TempoMark) {
        val bpm = formatNumber(tempo.bpm)
        val text = tempo.text
        // RFC-2026-018: every TempoMark is written with a visible metronome
        // mark plus the playback <sound tempo>.  A qualifier (text) stays in
        // the same <direction-type> as <words>; without one the printed
        // metronome itself is the visible mark.  The old text==null split
        // (sound only) lost the printed metronome on the save round-trip.
        line(3, "<direction placement=\"above\">")
        line(4, "<direction-type>")
        line(5, "<metronome><beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute></metronome>")
        if (!text.isNullOrEmpty()) line(5, "<words>${XmlEscape.text(text)}</words>")
        line(4, "</direction-type>")
        line(3, "<sound tempo=\"$bpm\"/>")
        line(3, "</direction>")
    }

    private fun writeNote(
        event: Event,
        part: Part,
        notePath: String,
        beamRoles: Map<String, String>,
        isChordMember: Boolean,
    ) {
        line(3, "<note>")
        if (isChordMember) line(4, "<chord/>")
        val noteFragments = fragments[notePath].orEmpty()
        val fragmentNames = noteFragments.map { rootName(it.raw_fragment) }.toSet()
        // 无法解析的 <grace>（例如 slash 属性取值非法）已进 unparsed，由文末 appendFragments
        // 原样写回；此时不要再生造一个 <grace>，否则一个 note 里出现两个 grace 元素。
        val hasGraceFragment = fragmentNames.any { it == "grace" }
        if (event.is_grace && !hasGraceFragment) {
            // 契约 1.2.0（L-D6l）：slash=yes/no 原样写回；null（旧数据/未携带）不写属性。
            // 解析侧按 MusicXML 规范把缺省属性记为 false，所以往返不会丢掉显式 no。
            val attrs = StringBuilder()
            when (event.grace_slash) {
                true -> attrs.append(""" slash="yes"""")
                false -> attrs.append(""" slash="no"""")
                null -> Unit
            }
            event.grace_steal_time?.let { steal ->
                attrs.append(""" steal-time-previous="${formatNumber(steal)}"""")
            }
            if (attrs.isEmpty()) line(4, "<grace/>") else line(4, "<grace$attrs/>")
        }
        val restPath = "$notePath/rest"
        if (event.is_rest) {
            if (fragments.containsKey(restPath)) {
                line(4, "<rest>")
                appendFragments(restPath, 5)
                line(4, "</rest>")
            } else {
                line(4, "<rest/>")
            }
        } else {
            writePitch(event)
        }
        if (!event.is_grace && event.duration_tick > 0) {
            line(4, "<duration>${event.duration_tick}</duration>")
        }
        event.tie?.let { tie ->
            if (tie.is_tie_stop) line(4, """<tie type="stop"/>""")
            if (tie.is_tie_start) line(4, """<tie type="start"/>""")
        }
        line(4, "<voice>${event.voice_index + 1}</voice>")

        val hasTypeFragments = fragmentNames.any { it == "type" || it == "dot" || it == "time-modification" }
        if (!hasTypeFragments && !event.is_grace && event.duration_tick > 0) {
            // L-D6d：Event.dots 是印刷附点数（null=旧数据/未携带，按旧口径由时值推）。
            // 显式给出时优先按该附点数找 type/time-modification；例如附点八分三连音
            // 时值等于普通八分，只有靠 dots=1 才能导出回附点三连音。找不到精确组合
            // 时不猜，宁可省略 <type> 也不伪造与 data 不符的附点。
            notatedType(event.duration_tick, score.ticks_per_quarter, event.dots)?.let { notated ->
                line(4, "<type>${notated.type}</type>")
                repeat(notated.dots) { line(4, "<dot/>") }
                notated.tuplet?.let { (actual, normal) ->
                    line(4, "<time-modification>")
                    line(5, "<actual-notes>$actual</actual-notes>")
                    line(5, "<normal-notes>$normal</normal-notes>")
                    line(4, "</time-modification>")
                }
            }
        }
        if (!hasTypeFragments && event.is_grace) {
            // L-D6l：装饰音 0 tick，<type> 由 Event.grace_type 原样写回；<dot/> 用
            // Event.dots 的印刷个数（null=旧数据不写，0=明确无附点）。
            event.grace_type?.let { line(4, "<type>$it</type>") }
            val dots = event.dots
            if (dots != null && dots > 0) repeat(dots) { line(4, "<dot/>") }
        }
        event.accidental_display?.let { accidental ->
            PitchCodec.accidentalXml(accidental.wire)?.let { line(4, "<accidental>$it</accidental>") }
        }
        event.stem_direction?.let { line(4, "<stem>${it.wire}</stem>") }
        if (event.staff_index > 0 || part.staff_count > 1) {
            line(4, "<staff>${event.staff_index + 1}</staff>")
        }
        event.beam_group_id?.let { beamRoles[event.note_id] }?.let { role ->
            line(4, """<beam number="1">$role</beam>""")
        }

        val starts = slurStarts[event.note_id].orEmpty()
        val stops = slurStops[event.note_id].orEmpty()
        val glissandoStartsHere = glissandoStarts[event.note_id].orEmpty()
        val glissandoStopsHere = glissandoStops[event.note_id].orEmpty()
        val vibratoStart = event.note_id in vibratoStarts
        val vibratoStop = event.note_id in vibratoStops
        // 导入时 vibrato 的 wavy-line 已收进 techniques.vibrato；导出按跨度重新生成。
        // 非 vibrato 的 wavy-line（例如 trill 的波浪线）仍保留在 ornaments 里按原样写。
        val visibleOrnaments = event.ornaments.filterNot {
            it == "wavy-line" && event.techniques?.vibrato != null
        }
        val hasTechnical = event.techniques?.harmonic != null || event.string_id != null ||
            event.fret != null || event.left_finger != null || event.right_finger != null ||
            starts.any { it.kind != SlurKind.LEGATO } || stops.any { it.kind != SlurKind.LEGATO }
        val hasNotations = event.tie != null || starts.isNotEmpty() || stops.isNotEmpty() ||
            glissandoStartsHere.isNotEmpty() || glissandoStopsHere.isNotEmpty() ||
            event.articulations.isNotEmpty() || visibleOrnaments.isNotEmpty() ||
            vibratoStart || vibratoStop || hasTechnical
        if (hasNotations) {
            line(4, "<notations>")
            event.tie?.let { tie ->
                if (tie.is_tie_stop) line(5, """<tied type="stop"/>""")
                if (tie.is_tie_start) line(5, """<tied type="start"/>""")
            }
            for (slur in stops) {
                line(5, """<slur number="${slurNumbers[slur.slur_id] ?: 1}" type="stop"/>""")
            }
            for (slur in starts) {
                line(5, """<slur number="${slurNumbers[slur.slur_id] ?: 1}" type="start"/>""")
            }
            for (glissando in glissandoStopsHere) {
                line(5, """<glissando number="${glissandoNumbers[glissando.glissando_id] ?: 1}" type="stop"/>""")
            }
            for (glissando in glissandoStartsHere) {
                line(5, """<glissando number="${glissandoNumbers[glissando.glissando_id] ?: 1}" type="start"/>""")
            }
            val fermataCount = event.articulations.count { it == "fermata" }
            repeat(fermataCount) { line(5, "<fermata/>") }
            val otherArticulations = event.articulations.filter { it != "fermata" }
            if (otherArticulations.isNotEmpty()) {
                line(5, "<articulations>")
                for (articulation in otherArticulations) line(6, "<$articulation/>")
                line(5, "</articulations>")
            }
            if (visibleOrnaments.isNotEmpty() || vibratoStart || vibratoStop) {
                line(5, "<ornaments>")
                for (ornament in visibleOrnaments) line(6, "<$ornament/>")
                if (vibratoStart) line(6, """<wavy-line type="start"/>""")
                if (vibratoStop) line(6, """<wavy-line type="stop"/>""")
                line(5, "</ornaments>")
            }
            if (hasTechnical) writeTechnical(event, starts, stops)
            line(4, "</notations>")
        }

        val notationsPath = "$notePath/notations"
        val technicalPath = "$notationsPath/technical"
        if (fragments.containsKey(notationsPath) || fragments.containsKey(technicalPath)) {
            line(4, "<notations>")
            appendFragments(notationsPath, 5)
            if (fragments.containsKey(technicalPath)) {
                line(5, "<technical>")
                appendFragments(technicalPath, 6)
                line(5, "</technical>")
            }
            line(4, "</notations>")
        }
        appendFragments(notePath, 4)
        line(3, "</note>")
    }

    private fun writePitch(event: Event) {
        val step = event.step
        val octave = event.octave
        if (step != null && octave != null) {
            line(4, "<pitch>")
            line(5, "<step>${step.wire}</step>")
            if (event.alter != null && event.alter != 0) line(5, "<alter>${event.alter}</alter>")
            line(5, "<octave>$octave</octave>")
            line(4, "</pitch>")
            return
        }
        val midi = event.pitch_midi
        if (midi == null) {
            line(4, "<rest/>")
            return
        }
        // 手工构造的事件可能只有 pitch_midi：按书写音高写（不做谱号位移）。
        val pitch = Pitch(midi)
        line(4, "<pitch>")
        line(5, "<step>${pitch.letter}</step>")
        if (pitch.name.contains('#')) line(5, "<alter>1</alter>")
        line(5, "<octave>${pitch.octave}</octave>")
        line(4, "</pitch>")
    }

    private fun writeTechnical(event: Event, starts: List<Slur>, stops: List<Slur>) {
        line(5, "<technical>")
        event.string_id?.let { line(6, "<string>$it</string>") }
        // 泛音节点/人工泛音左手品在 MusicXML 里只能借 <fret> 表达：事件本身没写 fret 时，
        // 用 techniques.harmonic 的节点补上，否则往返会丢掉 H-16 所需的唯一位置信息。
        (event.fret ?: event.techniques?.harmonic?.let { harmonic ->
            when (harmonic.kind) {
                HarmonicKind.NATURAL -> harmonic.node
                HarmonicKind.ARTIFICIAL -> harmonic.left_fret
            }
        })?.let { line(6, "<fret>$it</fret>") }
        event.left_finger?.let { line(6, "<fingering>$it</fingering>") }
        event.right_finger?.let { line(6, "<pluck>$it</pluck>") }
        event.techniques?.harmonic?.let { harmonic ->
            if (harmonic.kind.wire == "natural") {
                line(6, "<harmonic><natural/></harmonic>")
            } else {
                line(6, "<harmonic><artificial/></harmonic>")
            }
        }
        for (slur in stops) {
            val name = technicalElement(slur.kind) ?: continue
            line(6, """<$name number="${slurNumbers[slur.slur_id] ?: 1}" type="stop"/>""")
        }
        for (slur in starts) {
            val name = technicalElement(slur.kind) ?: continue
            line(6, """<$name number="${slurNumbers[slur.slur_id] ?: 1}" type="start"/>""")
        }
        line(5, "</technical>")
    }

    private fun technicalElement(kind: SlurKind): String? = when (kind) {
        SlurKind.HAMMER_ON -> "hammer-on"
        SlurKind.PULL_OFF -> "pull-off"
        SlurKind.SLIDE -> "slide"
        SlurKind.LEGATO -> null
    }

    // ── 未解析片段 ──────────────────────────────────────────────────────────

    private fun appendFragments(parentPath: String, level: Int) {
        val nodes = fragments[parentPath] ?: return
        for (node in nodes) {
            if (!inserted.add(node.node_id)) continue
            line(level, node.raw_fragment.trim())
        }
    }

    /** 路径对不上的片段（例如被跳过的小节/音符）也写出来：宁可结构次一点，也不丢。 */
    private fun appendLeftovers() {
        val leftovers = fragments.values.flatten().filter { it.node_id !in inserted }
        if (leftovers.isEmpty()) return
        val index = sb.lastIndexOf("</score-partwise>")
        if (index < 0) return
        val text = buildString {
            for (node in leftovers) append("  ").append(node.raw_fragment.trim()).append('\n')
        }
        sb.insert(index, text)
    }

    // ── 工具 ────────────────────────────────────────────────────────────────

    private fun line(level: Int, text: String) {
        repeat(level) { sb.append("  ") }
        sb.append(text).append('\n')
    }

    private fun formatNumber(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

    private fun isStandardTuning(tuning: Tuning): Boolean {
        val standard = listOf(64, 59, 55, 50, 45, 40)
        if (tuning.strings.size != 6) return false
        return (1..6).all { stringId ->
            tuning.strings.firstOrNull { it.string_id == stringId }?.open_pitch_midi ==
                standard[stringId - 1]
        }
    }

    /**
     * 事件顺序：优先还原源文档顺序（`note_id` 里的 seq），这样 `note[k]` 路径稳定；
     * 没有该格式（手工构造）时退化为按时间/声部/和弦组/id 排序。
     */
    private fun orderEvents(events: List<Event>): List<Event> {
        val withSeq = events.map { it to sourceSeqOrNull(it) }
        if (withSeq.all { it.second != null }) {
            return withSeq.sortedWith(
                compareBy({ it.second ?: Int.MAX_VALUE }, { it.first.onset_tick }, { it.first.note_id }),
            ).map { it.first }
        }
        return events.sortedWith(
            compareBy(
                { it.onset_tick },
                { it.voice_index },
                { if (it.chord_id == null || it.chord_id == it.note_id) 0 else 1 },
                { it.chord_id ?: it.note_id },
                { it.note_id },
            ),
        )
    }

    /**
     * 每个 (part, voice) 的 vibrato 连续段只保留首尾两个 wavy-line。
     * 跨小节继续用 measureIndex 排序；声部内休止/非 vibrato 会切断连续段。
     */
    private fun computeVibratoBoundaries(): Pair<Set<String>, Set<String>> {
        val starts = HashSet<String>()
        val stops = HashSet<String>()
        val byVoice = LinkedHashMap<Pair<String, Int>, MutableList<Pair<Int, Event>>>()
        score.measures.forEachIndexed { measureIndex, measure ->
            for (voice in measure.voices) {
                val events = byVoice.getOrPut(voice.part_id to voice.voice_index) { ArrayList() }
                for (event in voice.events) events += measureIndex to event
            }
        }
        for (events in byVoice.values) {
            // 和弦的伴奏成员不算跨度断点：vibrato 线跟着主音符走。
            val ordered = events.filter { (_, event) ->
                event.techniques?.vibrato != null || !event.isChordMember()
            }.sortedWith(
                compareBy({ it.first }, { it.second.onset_tick }, { it.second.note_id }),
            )
            for (index in ordered.indices) {
                val event = ordered[index].second
                if (event.techniques?.vibrato == null) continue
                if (index == 0 || ordered[index - 1].second.techniques?.vibrato == null) {
                    starts += event.note_id
                }
                if (index == ordered.lastIndex || ordered[index + 1].second.techniques?.vibrato == null) {
                    stops += event.note_id
                }
            }
        }
        return starts to stops
    }

    private fun Event.isChordMember(): Boolean = chord_id != null && chord_id != note_id

    /** 未解析片段的父路径用的是源文档 note 下标；取 `note_id` 里的 seq。 */
    private fun sourceSeq(event: Event): Int {
        sourceSeqOrNull(event)?.let { return it }
        val hash = event.note_id.hashCode()
        return if (hash < 0) -hash else hash
    }

    private fun sourceSeqOrNull(event: Event): Int? =
        NOTE_ID.matchEntire(event.note_id)?.groupValues?.get(3)?.toIntOrNull()

    private fun beamRoles(events: List<Event>): Map<String, String> {
        val roles = HashMap<String, String>()
        val groups = events.filter { it.beam_group_id != null }.groupBy { it.beam_group_id!! }
        for (group in groups.values) {
            if (group.size < 2) continue
            val ordered = group.sortedWith(compareBy({ it.onset_tick }, { it.note_id }))
            roles[ordered.first().note_id] = "begin"
            roles[ordered.last().note_id] = "end"
            for (event in ordered.subList(1, ordered.size - 1)) roles[event.note_id] = "continue"
        }
        return roles
    }

    /**
     * 由时值推出 `<type>/<dot>/<time-modification>`；推不出精确值时返回 null（省略 type）。
     *
     * [preferredDots] 非 null 时只尝试该附点数（L-D6d）：时值本身可能有多种记号组合
     * （附点八分三连音 == 普通八分），印刷的附点数在契约 `Event.dots` 里。
     */
    private fun notatedType(durationTicks: Long, tpq: Int, preferredDots: Int? = null): NotatedType? {
        val bases = listOf(
            Triple("whole", 4L, 1L),
            Triple("half", 2L, 1L),
            Triple("quarter", 1L, 1L),
            Triple("eighth", 1L, 2L),
            Triple("16th", 1L, 4L),
            Triple("32nd", 1L, 8L),
            Triple("64th", 1L, 16L),
        )
        // 9:8 is needed by the real printed-nine 1/9-quarter stream: at
        // 1440 TPQ a 32nd in nine takes 160 ticks; without this candidate the
        // optional <type> and <time-modification> are both omitted on save.
        // Append after the historical candidates so their inference is
        // unchanged; exact tick equality still rejects every other rhythm.
        val tuplets = listOf<Pair<Long, Long>?>(
            null, 3L to 2L, 5L to 4L, 7L to 4L, 5L to 2L, 2L to 3L, 9L to 8L,
        )
        val dotsCandidates = preferredDots?.let { listOf(it) } ?: listOf(0, 1, 2)
        for ((name, baseNum, baseDen) in bases) {
            for (dots in dotsCandidates) {
                // 极多附点不是现实谱面的需求；防止移位溢出并保持循环有界。
                if (dots !in 0..16) continue
                val dotsNum = (1L shl (dots + 1)) - 1L
                val dotsDen = 1L shl dots
                for (tuplet in tuplets) {
                    val actual = tuplet?.first ?: 1L
                    val normal = tuplet?.second ?: 1L
                    val num = baseNum * dotsNum * normal
                    val den = baseDen * dotsDen * actual
                    if (durationTicks * den == tpq.toLong() * num) {
                        return NotatedType(name, dots, if (tuplet != null) actual to normal else null)
                    }
                }
            }
        }
        return null
    }

    private fun rootName(raw: String): String {
        val start = raw.indexOf('<')
        if (start < 0) return ""
        var i = start + 1
        if (i < raw.length && raw[i] == '/') i++
        val name = StringBuilder()
        while (i < raw.length) {
            val c = raw[i]
            if (c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == ':') {
                name.append(c)
                i++
            } else {
                break
            }
        }
        return name.toString().substringAfterLast(':')
    }

    private data class NotatedType(
        val type: String,
        val dots: Int,
        val tuplet: Pair<Long, Long>?,
    )

    private companion object {
        const val PATH_ROOT = "/score-partwise"
        // OmrBookMerger prefixes page-local event ids with "pgN-" so that they
        // remain unique across pages.  The trailing sequence still identifies
        // the source <note> path for preserved (unparsed) notation fragments.
        val NOTE_ID = Regex("""^(?:pg\d+-)?n(\d+)-(\d+)-(\d+)$""")
    }
}


/** RFC-2026-019 exporter marker: one wedge start (crescendo/diminuendo) or stop. */
private class WedgeMarker(val tick: Long, val type: String, val number: Int)

private class TechniqueMarker(
    val tick: Long,
    val type: String,
    val number: Int,
    val text: String?,
)
