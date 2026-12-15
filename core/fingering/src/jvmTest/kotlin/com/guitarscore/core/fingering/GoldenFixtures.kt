package com.guitarscore.core.fingering

import com.guitarscore.contract.SlurKind
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 黄金集测试夹具：把 `core-test/golden/scores/` 下的五首 MusicXML 解析成
 * [FingeringProblem]（求解器输入）与逐音期望（评分用）。
 *
 * ## 为什么要自己解析 MusicXML
 *
 * `core/fingering` 不能依赖 `core/musicxml`（依赖方向表里 A1 模块只能依赖
 * contracts/model/theory；根任务 `checkCoreDependencies` 会红）。黄金集的五首结构很
 * 简单（单 part、单声部、无反复、无装饰音），这里按 `check_golden.py` 的口径实现一个
 * **只读**的最小解析器，用来构造测试输入；评分仍以黄金集自己的标注 JSON 为准。
 *
 * 解析口径与 `core-test/golden/check_golden.py` 保持一致：
 * - `note_id = n1-{measure_index}-{seq}`，`seq` 从小节内第 1 个 `<note>` 起（1 基）；
 * - 线性顺序：逐小节按 `(onset, voice, note_id)` 排；
 * - 发声音高 = 书写音高 + 12 × `clef-octave-change`（古典吉他 −1）；
 * - 纯延音终点 = `tie stop && !tie start`，不产生 assignment；
 * - 延音结束时间 = 终点事件 `onset + duration`；
 * - 连音（slur/technical）按 `number` 配对。
 *
 * 只用于测试；不参与生产代码。
 */
internal class GoldenPiece(
    val slug: String,
    val tempoBpm: Double,
    val ticksPerQuarter: Int,
    val divisions: Int,
    val beats: Int,
    val beatType: Int,
    val measureCount: Int,
    val events: List<GoldenEvent>,
    val chordIdOf: Map<String, String?>,
    val problem: FingeringProblem,
) {

    /** 需要 assignment 的事件（发声且不是纯延音终点）。 */
    val soundingEvents: List<GoldenEvent> = events.filter { it.needsAssignment }

    /** 事件按 note_id 索引。 */
    val eventsById: Map<String, GoldenEvent> = events.associateBy { it.noteId }
}

/** 与 `check_golden.py` 的 Event 同口径。 */
internal class GoldenEvent(
    val measure: Int,
    val seq: Int,
    val noteId: String,
    val absOnsetTicks: Long,
    val durationTicks: Long,
    val isRest: Boolean,
    val pitch: Int?,
    val tieStart: Boolean,
    val tieStop: Boolean,
    val chordGroup: Int,
    val chordSize: Int,
    val linearIndex: Int,
    val heldEndTicks: Long,
    val slurIdsWithKind: Map<String, SlurKind>,
) {

    val isPureTieStop: Boolean get() = tieStop && !tieStart

    val needsAssignment: Boolean get() = !isRest && !isPureTieStop
}

/** 黄金集标注里的一条 assignment（只取评分需要的字段）。 */
internal class GoldenAssignment(
    val noteId: String,
    val linearIndex: Int,
    val stringId: Int,
    val fret: Int,
    val leftFinger: Int?,
    val rightFinger: String?,
    val position: Int,
)

/** 一首曲子的黄金集标注（wrapper 的评分子集 + 内嵌候选）。 */
internal class GoldenAnnotation(
    val tempoBpm: Double,
    val status: String,
    val candidates: List<List<GoldenAssignment>>,
) {

    /** 推荐答案（rank 1）；锚点：每首至少一条候选。 */
    val recommended: List<GoldenAssignment> get() = candidates.first()
}

internal object GoldenFixtures {

    /** 五首的 slug，顺序与 `core-test/golden/README.md` 一致。 */
    val SLUGS: List<String> = listOf(
        "sor-op60-no1-c-major",
        "giuliani-op1-no1-c-major",
        "tarrega-lagrima-e",
        "tarrega-adelita-e-minor",
        "sor-b-minor-study",
    )

    fun load(slug: String): GoldenPiece {
        val xml = readResource("/scores/$slug.musicxml")
        val parsed = parseMusicXml(slug, xml)
        val annotation = loadAnnotation(slug)
        val problem = buildProblem(parsed, annotation)
        return GoldenPiece(
            slug = slug,
            tempoBpm = annotation.tempoBpm,
            ticksPerQuarter = parsed.ticksPerQuarter,
            divisions = parsed.divisions,
            beats = parsed.beats,
            beatType = parsed.beatType,
            measureCount = parsed.measureCount,
            events = parsed.events,
            chordIdOf = parsed.chordIdOf,
            problem = problem,
        )
    }

    fun annotation(slug: String): GoldenAnnotation = loadAnnotation(slug)

    // ── 资源 ──────────────────────────────────────────────────────────────

    private fun readResource(path: String): String {
        val stream = GoldenFixtures::class.java.getResourceAsStream(path)
            ?: error(
                "找不到黄金集资源 $path；检查 core/fingering/build.gradle.kts 里的 " +
                    "jvmTest.resources.srcDir(rootProject.file(\"core-test/golden\")) 是否生效",
            )
        return stream.use { it.readBytes().decodeToString() }
    }

    private fun loadAnnotation(slug: String): GoldenAnnotation {
        val doc = MiniJson.parse(readResource("/scores/$slug.annotation.json"))
            .asObject("$slug.annotation")
        val piece = doc.obj("piece", slug)
        val tempo = piece.double("tempo_bpm", "$slug.piece")
        val annotation = doc.obj("annotation", slug)
        val status = annotation.string("status", "$slug.annotation")
        val result = doc.obj("fingering_result", slug)
        val candidates = result.list("candidates", "$slug.fingering_result").mapIndexed { index, raw ->
            val candidate = raw.asObject("$slug.candidate[$index]")
            candidate.list("assignments", "$slug.candidate[$index]").map { item ->
                val assignment = item.asObject("$slug.candidate[$index].assignment")
                GoldenAssignment(
                    noteId = assignment.string("note_id", "assignment"),
                    linearIndex = assignment.int("linear_index", "assignment"),
                    stringId = assignment.int("string_id", "assignment"),
                    fret = assignment.int("fret", "assignment"),
                    leftFinger = (assignment["left_finger"] as? Double)?.toInt(),
                    rightFinger = assignment["right_finger"] as? String,
                    position = assignment.int("position", "assignment"),
                )
            }
        }
        return GoldenAnnotation(tempoBpm = tempo, status = status, candidates = candidates)
    }

    // ── MusicXML ──────────────────────────────────────────────────────────

    private class ParsedMeasure(val events: MutableList<MutableGoldenEvent> = mutableListOf())

    private class MutableGoldenEvent(
        val measure: Int,
        val seq: Int,
        val noteId: String,
        val onsetUnits: Long,
        val durationUnits: Long,
        val isRest: Boolean,
        val pitch: Int?,
        val tieStart: Boolean,
        val tieStop: Boolean,
        val chordGroup: Int,
        val slurStarts: MutableList<Pair<String, SlurKind>>,
        val slurStops: MutableList<Pair<String, SlurKind>>,
    )

    private class ParsedScore(
        val ticksPerQuarter: Int,
        val divisions: Int,
        val beats: Int,
        val beatType: Int,
        val measureCount: Int,
        val events: List<GoldenEvent>,
        val chordIdOf: Map<String, String?>,
    )

    private fun parseMusicXml(slug: String, xml: String): ParsedScore {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        // 黄金集 MusicXML 带 DOCTYPE（指向 musicxml.org 的 DTD）。测试机不联网，
        // 也不该为了解析谱面去访问网络：关掉外部 DTD/实体加载。
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        factory.isExpandEntityReferences = false
        val document = factory.newDocumentBuilder()
            .parse(xml.byteInputStream())
        val root = document.documentElement
        require(root.tagName == "score-partwise") { "$slug: 根元素不是 score-partwise" }
        val parts = root.children("part")
        require(parts.size == 1) { "$slug: 黄金集只支持单 part，实际 ${parts.size}" }
        val measures = parts[0].children("measure")

        var divisions = 0
        var beats = 0
        var beatType = 0
        var clefShift = 0
        val allMeasures = ArrayList<List<MutableGoldenEvent>>()
        var chordGroupSeq = 0

        for ((measureIndex, measure) in measures.withIndex()) {
            var onset = 0L
            var lastOnset = 0L
            var lastGroup = -1
            var seq = 0
            val measureEvents = mutableListOf<MutableGoldenEvent>()
            for (child in measure.childElements()) {
                when (child.tagName) {
                    "attributes" -> {
                        child.child("divisions")?.text?.toIntOrNull()?.let { divisions = it }
                        child.child("time")?.let { time ->
                            time.child("beats")?.text?.toIntOrNull()?.let { beats = it }
                            time.child("beat-type")?.text?.toIntOrNull()?.let { beatType = it }
                        }
                        for (clef in child.children("clef")) {
                            clefShift = clef.child("clef-octave-change")?.text?.toIntOrNull() ?: 0
                        }
                    }

                    "backup" -> {
                        onset -= child.child("duration")?.text?.toLongOrNull() ?: 0L
                        if (onset < 0) onset = 0
                    }

                    "forward" -> onset += child.child("duration")?.text?.toLongOrNull() ?: 0L
                    "note" -> {
                        seq++
                        val isChord = child.child("chord") != null
                        val isRest = child.child("rest") != null
                        val duration = child.child("duration")?.text?.toLongOrNull() ?: 0L
                        val noteOnset: Long
                        val group: Int
                        if (isChord) {
                            noteOnset = lastOnset
                            group = lastGroup
                        } else {
                            noteOnset = onset
                            lastOnset = onset
                            chordGroupSeq++
                            group = chordGroupSeq
                            lastGroup = group
                            onset += duration
                        }
                        val voice = child.child("voice")?.text?.toIntOrNull() ?: 1
                        val pitch = if (isRest) {
                            null
                        } else {
                            val pitchElement = child.child("pitch")
                                ?: error("$slug: 第 ${measureIndex + 1} 小节 note 既非 rest 也非 pitch")
                            val step = pitchElement.child("step")?.text
                                ?: error("$slug: 缺 step")
                            val octave = pitchElement.child("octave")?.text?.toIntOrNull()
                                ?: error("$slug: 缺 octave")
                            val alter = pitchElement.child("alter")?.text?.toIntOrNull() ?: 0
                            val written = (octave + 1) * 12 + STEP_PC.getValue(step) + alter
                            written + 12 * clefShift
                        }
                        var tieStart = false
                        var tieStop = false
                        for (tie in child.children("tie")) {
                            when (tie.getAttribute("type")) {
                                "start" -> tieStart = true
                                "stop" -> tieStop = true
                                "continue" -> {
                                    tieStart = true
                                    tieStop = true
                                }
                            }
                        }
                        val starts = mutableListOf<Pair<String, SlurKind>>()
                        val stops = mutableListOf<Pair<String, SlurKind>>()
                        for (notations in child.children("notations")) {
                            for (tied in notations.children("tied")) {
                                when (tied.getAttribute("type")) {
                                    "start" -> tieStart = true
                                    "stop" -> tieStop = true
                                    "continue" -> {
                                        tieStart = true
                                        tieStop = true
                                    }
                                }
                            }
                            for (slur in notations.children("slur")) {
                                val number = slur.getAttribute("number").ifEmpty { "1" }
                                val key = "slur:$number"
                                when (slur.getAttribute("type")) {
                                    "start" -> starts += key to SlurKind.LEGATO
                                    "stop" -> stops += key to SlurKind.LEGATO
                                }
                            }
                            for (technical in notations.children("technical")) {
                                for (tech in technical.childElements()) {
                                    val kind = when (tech.tagName) {
                                        "hammer-on" -> SlurKind.HAMMER_ON
                                        "pull-off" -> SlurKind.PULL_OFF
                                        "slide" -> SlurKind.SLIDE
                                        else -> continue
                                    }
                                    val number = tech.getAttribute("number").ifEmpty { "1" }
                                    val key = "tech:${tech.tagName}:$number"
                                    when (tech.getAttribute("type")) {
                                        "start" -> starts += key to kind
                                        "stop" -> stops += key to kind
                                    }
                                }
                            }
                        }
                        measureEvents += MutableGoldenEvent(
                            measure = measureIndex,
                            seq = seq,
                            noteId = "n1-$measureIndex-$seq",
                            onsetUnits = noteOnset,
                            durationUnits = duration,
                            isRest = isRest,
                            pitch = pitch,
                            tieStart = tieStart,
                            tieStop = tieStop,
                            chordGroup = group,
                            slurStarts = starts,
                            slurStops = stops,
                        )
                        @Suppress("UNUSED_VARIABLE")
                        val ignoredVoice = voice
                    }
                }
            }
            allMeasures += measureEvents
        }

        require(divisions > 0) { "$slug: 缺 <divisions>" }
        require(beats > 0 && beatType > 0) { "$slug: 缺 <time>" }
        val ticksPerQuarter = divisions * 120

        // 小节起点（divisions 单位）与和弦组大小。
        val measureUnits = beats.toLong() * 4L / beatType.toLong() * divisions.toLong()
        val measureDurations = allMeasures.map { measureUnits }
        val measureStarts = ArrayList<Long>(allMeasures.size)
        var cursor = 0L
        for (units in measureDurations) {
            measureStarts += cursor
            cursor += units
        }

        val chordSizes = HashMap<String, Int>()
        for (measureEvents in allMeasures) {
            for (event in measureEvents) {
                chordSizes[event.noteId] = measureEvents.count { it.chordGroup == event.chordGroup }
            }
        }
        val chordIdOf = HashMap<String, String?>()
        for (measureEvents in allMeasures) {
            val byGroup = measureEvents.groupBy { it.chordGroup }
            for (event in measureEvents) {
                val group = byGroup.getValue(event.chordGroup)
                chordIdOf[event.noteId] = if (group.size > 1) {
                    group.minByOrNull { it.seq }!!.noteId
                } else {
                    null
                }
            }
        }

        // 线性顺序：逐小节 (onset, voice, noteId)。黄金集是单声部，voice 不参与排序。
        val ordered = ArrayList<MutableGoldenEvent>()
        for (measureEvents in allMeasures) {
            ordered += measureEvents.sortedWith(
                compareBy({ it.onsetUnits }, { it.seq }),
            )
        }
        val linearIndex = HashMap<String, Int>()
        ordered.forEachIndexed { index, event -> linearIndex[event.noteId] = index }

        // 连音配对（按文档顺序压栈）。
        val slurStacks = HashMap<String, ArrayList<Pair<String, SlurKind>>>()
        val slurPairs = ArrayList<Triple<String, String, SlurKind>>()
        for (measureEvents in allMeasures) {
            for (event in measureEvents) {
                for ((key, kind) in event.slurStarts) {
                    slurStacks.getOrPut(key) { ArrayList() } += event.noteId to kind
                }
                for ((key, _) in event.slurStops) {
                    val stack = slurStacks[key]
                    if (stack.isNullOrEmpty()) {
                        error("$slug: ${event.noteId} 的连音 $key 没有起点")
                    }
                    val (fromId, kind) = stack.removeAt(stack.lastIndex)
                    slurPairs += Triple(fromId, event.noteId, kind)
                }
            }
        }

        // 延音配对：同音高压栈。
        val openTies = HashMap<Int, ArrayList<MutableGoldenEvent>>()
        val heldEndUnits = HashMap<String, Long>()
        for (measureEvents in allMeasures) {
            for (event in measureEvents) {
                if (event.isRest) continue
                if (event.tieStart && !event.tieStop) {
                    openTies.getOrPut(event.pitch ?: 0) { ArrayList() } += event
                } else if (event.tieStop && !event.tieStart) {
                    val stack = openTies[event.pitch ?: 0]
                    if (stack.isNullOrEmpty()) {
                        error("$slug: ${event.noteId} 的延音终点没有起点")
                    }
                    val start = stack.removeAt(stack.lastIndex)
                    heldEndUnits[start.noteId] = event.onsetUnits + event.durationUnits
                }
            }
        }
        for ((pitch, stack) in openTies) {
            if (stack.isNotEmpty()) error("$slug: 音高 $pitch 的延音起点没有终点")
        }

        val tickFactor = ticksPerQuarter.toLong() / divisions.toLong()
        val events = ordered.map { event ->
            val absOnset = (measureStarts[event.measure] + event.onsetUnits) * tickFactor
            val endUnits = heldEndUnits[event.noteId] ?: (event.onsetUnits + event.durationUnits)
            val absoluteEnd = (measureStarts[event.measure] + endUnits) * tickFactor
            val slurKinds = HashMap<String, SlurKind>()
            for ((fromId, toId, kind) in slurPairs) {
                if (toId == event.noteId) slurKinds[fromId] = kind
            }
            GoldenEvent(
                measure = event.measure,
                seq = event.seq,
                noteId = event.noteId,
                absOnsetTicks = absOnset,
                durationTicks = event.durationUnits * tickFactor,
                isRest = event.isRest,
                pitch = event.pitch,
                tieStart = event.tieStart,
                tieStop = event.tieStop,
                chordGroup = event.chordGroup,
                chordSize = chordSizes.getValue(event.noteId),
                linearIndex = linearIndex.getValue(event.noteId),
                heldEndTicks = absoluteEnd,
                slurIdsWithKind = slurKinds,
            )
        }
        return ParsedScore(
            ticksPerQuarter = ticksPerQuarter,
            divisions = divisions,
            beats = beats,
            beatType = beatType,
            measureCount = allMeasures.size,
            events = events,
            chordIdOf = chordIdOf,
        )
    }

    // ── 问题构造 ──────────────────────────────────────────────────────────

    private fun buildProblem(parsed: ParsedScore, annotation: GoldenAnnotation): FingeringProblem {
        val tickToMs = 60_000.0 / (annotation.tempoBpm * parsed.ticksPerQuarter)
        val groups = LinkedHashMap<Long, MutableList<GoldenEvent>>()
        for (event in parsed.events) {
            if (event.isRest) continue
            if (event.isPureTieStop) continue
            groups.getOrPut(event.absOnsetTicks) { mutableListOf() } += event
        }
        val chords = ArrayList<FingeringChord>(groups.size)
        val positionByNoteId = HashMap<String, Pair<Int, Int>>()
        for ((onsetTicks, groupEvents) in groups) {
            val sorted = groupEvents.sortedBy { it.linearIndex }
            val notes = sorted.mapIndexed { index, event ->
                positionByNoteId[event.noteId] = chords.size to index
                FingeringNote(
                    noteId = event.noteId,
                    linearIndex = event.linearIndex,
                    midi = event.pitch ?: error("发声事件缺音高：${event.noteId}"),
                )
            }
            val chordId = parsed.chordIdOf[sorted.first().noteId]
            val duration = sorted.first().durationTicks * tickToMs
            chords += FingeringChord(
                onsetMs = onsetTicks * tickToMs,
                durationMs = duration,
                measureIndex = sorted.first().measure,
                chordId = chordId,
                notes = notes,
            )
        }

        val ties = ArrayList<FingeringTie>()
        for (event in parsed.events) {
            if (!(event.tieStart && !event.tieStop)) continue
            val (chordIndex, noteIndex) = positionByNoteId[event.noteId]
                ?: error("延音起点不在问题里：${event.noteId}")
            ties += FingeringTie(
                fromChordIndex = chordIndex,
                fromNoteIndex = noteIndex,
                endMs = event.heldEndTicks * tickToMs,
            )
        }

        val slurs = ArrayList<FingeringSlur>()
        for (event in parsed.events) {
            for ((fromNoteId, kind) in event.slurIdsWithKind) {
                val from = positionByNoteId[fromNoteId]
                    ?: error("连音起点不在问题里：$fromNoteId")
                val to = positionByNoteId[event.noteId]
                    ?: error("连音目标不在问题里：${event.noteId}")
                slurs += FingeringSlur(
                    fromChordIndex = from.first,
                    fromNoteIndex = from.second,
                    toChordIndex = to.first,
                    toNoteIndex = to.second,
                    kind = kind,
                )
            }
        }
        return FingeringProblem(
            chords = chords,
            ties = ties,
            slurs = slurs,
            // 路线 §4.1/§4.4 乐句切分与趋势按拍算：四分音符毫秒 = 60000 / tempo。
            quarterMs = 60_000.0 / annotation.tempoBpm,
        )
    }

    private val STEP_PC = mapOf(
        "C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11,
    )
}

// ── DOM 小工具 ────────────────────────────────────────────────────────────

private fun Element.childElements(): List<Element> {
    val result = ArrayList<Element>()
    val nodes = this.childNodes
    for (index in 0 until nodes.length) {
        (nodes.item(index) as? Element)?.let { result += it }
    }
    return result
}

private fun Element.children(tag: String): List<Element> =
    childElements().filter { it.tagName == tag }

private fun Element.child(tag: String): Element? =
    childElements().firstOrNull { it.tagName == tag }

private val Element.text: String get() = textContent?.trim().orEmpty()
