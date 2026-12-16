/*
 * Kotlin port of homr's MusicXML completion passes.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml/passes.py`, `homr/music_xml/accidentals.py` and
 * `homr/music_xml/tuplets.py`.
 * Copyright (c) the homr contributors.
 *
 * This file is part of a derivative work of the homr Library and is licensed
 * under the GNU Affero General Public License v3.0 or later WITH the homr app
 * permission. See core/omr/LICENSE-HOMR.md and core/omr/LICENSE-AGPL-3.0.txt.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

private val HOMR_XML_ZERO_3: HomrRational = HomrRational.of(0)

// ---------------------------------------------------------------------------
// rebalance_voices

internal fun rebalanceVoices(part: HomrXmlPart) {
    for (measure in part.measures) {
        if (!measure.isRestFiller) rebalanceMeasure(measure)
    }
}

private fun sameEvent(a: HomrXmlNote, b: HomrXmlNote): Boolean =
    a.staff == b.staff && a.start == b.start && a.end == b.end

private fun rebalanceMeasure(measure: HomrXmlMeasure) {
    val events = ArrayList<MutableList<HomrXmlNote>>()
    for (note in measure.notes()) {
        val last = events.lastOrNull()?.firstOrNull()
        if (note.isChord && last != null && sameEvent(last, note)) {
            events.last().add(note)
        } else {
            events.add(mutableListOf(note))
        }
    }
    val byStaff = LinkedHashMap<Int, MutableList<MutableList<HomrXmlNote>>>()
    for (event in events) {
        byStaff.getOrPut(event[0].staff) { mutableListOf() }.add(event)
    }
    for ((staff, staffEvents) in byStaff) {
        var active = ArrayList<Pair<Int, Int>>() // end and voice
        val sortedEvents = staffEvents.sortedWith(
            compareBy<MutableList<HomrXmlNote>> { it[0].start }.thenBy { it[0].end },
        )
        for (event in sortedEvents) {
            val first = event[0]
            active = active.filterTo(ArrayList()) { it.first > first.start }
            val used = active.map { it.second }.toSet()
            // The second voice of the model (e.g. upper2) prefers the second voice.
            var voice = if (first.isSecondVoice) 2 else 1
            if (voice in used) {
                voice = (1..(used.size + 1)).first { it !in used }
            }
            active.add(first.end to voice)
            for (note in event) {
                note.voice = getXmlVoice(staff, voice - 1)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// convert_ties

internal fun convertTies(part: HomrXmlPart) {
    val previous = LinkedHashMap<Pair<Int, Int>, List<HomrXmlNote>>()
    for (measure in part.measures) {
        for (event in measure.chords()) {
            val key = event[0].staff to event[0].voice
            val before = previous[key]
            previous[key] = event
            if (before != null) tieEvent(before, event)
        }
    }
}

private fun slur(note: HomrXmlNote, slurType: String): HomrXmlSlur? =
    note.slurs.firstOrNull { it.type == slurType }

private fun tieEvent(before: List<HomrXmlNote>, after: List<HomrXmlNote>) {
    var isTied = false
    for (startNote in before) {
        val begin = slur(startNote, "start") ?: continue
        val startPitch = startNote.pitch ?: continue
        for (stopNote in after) {
            val stopPitch = stopNote.pitch
            if (stopPitch == null || stopPitch.key() != startPitch.key()) continue
            val end = slur(stopNote, "stop") ?: continue
            val beginIndex = startNote.slurs.indexOf(begin)
            if (beginIndex >= 0) startNote.slurs.removeAt(beginIndex)
            val endIndex = stopNote.slurs.indexOf(end)
            if (endIndex >= 0) stopNote.slurs.removeAt(endIndex)
            startNote.ties.add(0, "start")
            stopNote.ties.add(0, "stop")
            isTied = true
            break
        }
    }
    if (isTied && before.size > 1 && after.size > 1) {
        // A tied chord is engraved with a tie on every held notehead.
        val afterByPitch = LinkedHashMap<String, HomrXmlNote>()
        for (n in after) {
            val p = n.pitch
            if (p != null) afterByPitch[p.key()] = n
        }
        for (startNote in before) {
            val pitch = startNote.pitch ?: continue
            val held = afterByPitch[pitch.key()] ?: continue
            if ("start" in startNote.ties || "stop" in held.ties) continue
            startNote.ties.add(0, "start")
            held.ties.add(0, "stop")
        }
    }
}

// ---------------------------------------------------------------------------
// add_stems

internal fun addStems(part: HomrXmlPart) {
    for (measure in part.measures) {
        val notes = measure.notes().filter { !it.isRest }
        for (staff in notes.map { it.staff }.toSet()) {
            val onStaff = notes.filter { it.staff == staff }
            if (onStaff.filter { (it.position ?: "").isNotEmpty() }.map { it.isSecondVoice }.toSet().size < 2) continue
            for (note in onStaff) {
                note.stem = if (note.isSecondVoice) "down" else "up"
            }
        }
    }
}

// ---------------------------------------------------------------------------
// convert_beams

private class BeamEvent(
    val notes: List<HomrXmlNote>,
    val isGrace: Boolean,
    val state: String?,
    val start: Pair<Int, Int>,
    val end: Pair<Int, Int>,
) {
    val position: String get() = notes[0].position ?: ""
    val staff: Int get() = notes[0].staff
}

private fun beamCount(note: HomrXmlNote): Int = HOMR_BEAMS_PER_TYPE[note.type ?: ""] ?: 0

private fun pairLe(a: Pair<Int, Int>, b: Pair<Int, Int>): Boolean =
    a.first < b.first || (a.first == b.first && a.second <= b.second)

internal fun convertBeams(part: HomrXmlPart) {
    val openGroups = LinkedHashMap<Pair<String, Boolean>, MutableList<BeamEvent>>()
    val groups = ArrayList<MutableList<BeamEvent>>()

    fun close(key: Pair<String, Boolean>) {
        val group = openGroups.remove(key) ?: return
        if (group.size >= 2) groups.add(group)
    }

    for (event in beamEvents(part)) {
        val key = event.position to event.isGrace
        if (event.state == null || beamCount(event.notes[0]) == 0) {
            close(key)
            continue
        }
        if (event.state == "begin") {
            close(key)
        } else if (key !in openGroups) {
            val other = crossStaffGroup(openGroups, event)
            if (other != null) {
                openGroups.getValue(other).add(event)
                if (event.state == "end") close(other)
                continue
            }
        }
        openGroups.getOrPut(key) { mutableListOf() }.add(event)
        if (event.state == "end") close(key)
    }
    for (key in openGroups.keys.toList()) close(key)
    for (group in groups) {
        joinVoice(group)
        writeBeams(group.map { it.notes[0] })
    }
}

private fun joinVoice(group: List<BeamEvent>) {
    // A beam is drawn within one voice. A beam across staves belongs to the voice of the
    // staff with most of its notes; on a tie it's the lower staff.
    val staves = group.groupingBy { it.staff }.eachCount()
    val main = staves.entries.maxWithOrNull(
        compareBy<Map.Entry<Int, Int>> { it.value }.thenBy { it.key },
    )!!.key
    val voice = group.first { it.staff == main }.notes[0].voice
    for (event in group) {
        for (note in event.notes) {
            note.voice = voice
        }
    }
}

private fun beamEvents(part: HomrXmlPart): List<BeamEvent> {
    val events = ArrayList<BeamEvent>()
    for ((measureNo, measure) in part.measures.withIndex()) {
        for (chord in measure.chords()) {
            val first = chord[0]
            val state = chord.firstOrNull { !it.beamState.isNullOrEmpty() }?.beamState
            if (first.position == null || first.isRest) continue
            events.add(BeamEvent(chord, first.isGrace, state, measureNo to first.start, measureNo to first.end))
        }
    }
    // Stable sort by start (measure, time).
    return events.sortedWith(compareBy<BeamEvent> { it.start.first }.thenBy { it.start.second })
}

private fun crossStaffGroup(
    openGroups: Map<Pair<String, Boolean>, List<BeamEvent>>,
    event: BeamEvent,
): Pair<String, Boolean>? {
    // The other staff is the staff of the group's first note: its last one can be on
    // this staff already, joined from here.
    val candidates = openGroups.keys.filter { key ->
        val group = openGroups.getValue(key)
        key.second == event.isGrace && group[0].staff != event.staff && pairLe(group.last().end, event.start)
    }
    return if (candidates.size == 1) candidates[0] else null
}

private fun writeBeams(notes: List<HomrXmlNote>) {
    val counts = notes.map { beamCount(it) }
    for (index in notes.indices) {
        for (level in 1..counts[index]) {
            val hasPrevious = index > 0 && counts[index - 1] >= level
            val hasNext = index < notes.size - 1 && counts[index + 1] >= level
            val beam = when {
                hasPrevious && hasNext -> "continue"
                hasPrevious -> "end"
                hasNext -> "begin"
                index == 0 -> "forward hook"
                else -> "backward hook"
            }
            notes[index].beams.add(level to beam)
        }
    }
}

// ---------------------------------------------------------------------------
// add_accidentals

private fun keySignatureAlters(fifths: Int): Map<String, Int> {
    if (fifths > 0) return "FCGDAEB".take(fifths).map { it.toString() to 1 }.toMap()
    if (fifths < 0) return "BEADGCF".take(-fifths).map { it.toString() to -1 }.toMap()
    return emptyMap()
}

internal fun addAccidentals(part: HomrXmlPart) {
    var keyAlters: Map<String, Int> = emptyMap()
    for (measure in part.measures) {
        for (key in measure.items.filterIsInstance<HomrXmlKey>()) {
            keyAlters = keySignatureAlters(key.fifths)
        }
        addMeasureAccidentals(measure, keyAlters)
    }
}

private fun addMeasureAccidentals(measure: HomrXmlMeasure, keyAlters: Map<String, Int>) {
    // A sign holds until the end of the measure for its staff, step and octave.
    // A note tied into the first measure of a new line restates its sign.
    val newLine = measure.items.any { it is HomrXmlNewSystem }
    val active = HashMap<Triple<Int, String, String>, Int>()
    val printed = HashSet<Triple<Int, Triple<Int, String, String>, Int>>()
    // Grace notes share the onset of the note they precede, but sound first.
    val sortedNotes = measure.notes().sortedWith(
        compareBy<HomrXmlNote> { it.start }.thenBy { if (it.isGrace) 0 else 1 },
    )
    for (note in sortedNotes) {
        val pitch = note.pitch ?: continue
        if ("stop" in note.ties && !(newLine && note.start == 0)) continue
        val pitchKey = Triple(note.staff, pitch.step, pitch.octave)
        val alter = pitch.alter ?: 0
        val activeAlter = active[pitchKey] ?: keyAlters[pitch.step] ?: 0
        if (alter != activeAlter) {
            // Two voices on the same note at the same time share one sign.
            val unison = Triple(note.start, pitchKey, alter)
            if (note.isGrace || unison !in printed) {
                note.accidental = HOMR_ALTER_TO_ACCIDENTAL[alter]
                    ?: throw IllegalArgumentException("Unsupported alter $alter")
                if (!note.isGrace) printed.add(unison)
            }
        }
        active[pitchKey] = alter
    }
}

// ---------------------------------------------------------------------------
// mark_tuplets

private class TupletRunEntry(
    val notes: List<HomrXmlNote>,
    val start: HomrRational,
    val duration: HomrRational,
)

internal fun markTuplets(part: HomrXmlPart) {
    val whole = 4 * part.divisions
    if (whole <= 0) return
    for (measure in part.measures) {
        val byVoice = LinkedHashMap<Int, MutableList<List<HomrXmlNote>>>()
        for (chord in measure.chords()) {
            if (!chord[0].isGrace) byVoice.getOrPut(chord[0].voice) { mutableListOf() }.add(chord)
        }
        for (chords in byVoice.values) {
            var run = ArrayList<TupletRunEntry>()
            var runFormat: Pair<Int, Int>? = null
            val sorted = chords.sortedWith(compareBy<List<HomrXmlNote>> { it[0].start })
            for (chord in sorted) {
                val tuplet = chord.filter { it.timeModification != null }
                val chordFormat = tuplet.firstOrNull()?.timeModification
                if (chordFormat != runFormat && run.isNotEmpty()) {
                    markRun(run)
                    run = ArrayList()
                }
                runFormat = chordFormat
                if (tuplet.isNotEmpty()) {
                    val start = HomrRational.of(chord[0].start.toLong(), whole.toLong())
                    val duration = HomrRational.of((tuplet[0].duration ?: 0).toLong(), whole.toLong())
                    run.add(TupletRunEntry(tuplet, start, duration))
                }
            }
            if (run.isNotEmpty()) markRun(run)
        }
    }
}

private fun markRun(run: List<TupletRunEntry>) {
    val byLength = splitRun(run) { _, total, _ -> total }
    val byGrid = splitRun(run) { _, _, end -> end }
    val chosen = if (byLength.second.size <= byGrid.second.size) byLength else byGrid
    val tuplets = chosen.first.toMutableList()
    val leftOver = chosen.second
    if (leftOver.isNotEmpty()) tuplets.add(leftOver.first() to leftOver.last())
    for ((first, last) in tuplets) {
        for (note in run[first].notes) note.tuplets.add("start")
        for (note in run[last].notes) note.tuplets.add("stop")
    }
}

private fun splitRun(
    run: List<TupletRunEntry>,
    measure: (HomrRational, HomrRational, HomrRational) -> HomrRational,
): Pair<List<Pair<Int, Int>>, List<Int>> {
    val tuplets = ArrayList<Pair<Int, Int>>()
    val pending = ArrayList<Int>()
    var total = HOMR_XML_ZERO_3
    for ((index, entry) in run.withIndex()) {
        pending.add(index)
        total += entry.duration
        val denominator = measure(entry.start, total, entry.start + entry.duration).denominator
        if ((denominator and (denominator - 1)) == 0L) { // a power of two: on the beat grid
            tuplets.add(pending.first() to index)
            pending.clear()
            total = HOMR_XML_ZERO_3
        }
    }
    return tuplets to pending
}

// ---------------------------------------------------------------------------
// shorten_measure_rests_in_pickup

internal fun shortenMeasureRestsInPickup(parts: List<HomrXmlPart>) {
    if (parts.any { it.measures.isEmpty() || it.divisions <= 0 }) return
    val played = ArrayList<HomrRational>()
    for (part in parts) {
        val measure = part.measures[0]
        if (measure.notes().any { !it.isRest }) {
            played.add(HomrRational.of(measure.end().toLong(), part.divisions.toLong()))
        }
    }
    if (played.isEmpty()) return
    var pickup = played[0]
    for (value in played) if (value > pickup) pickup = value
    for (part in parts) {
        val measure = part.measures[0]
        val duration = maxOf(1, (pickup * HomrRational.of(part.divisions.toLong())).toIntTrunc())
        val notes = measure.notes()
        if (notes.isEmpty()) {
            val staffs = if (part.hasTwoStaves) listOf(1, 2) else listOf(1)
            for (staff in staffs) {
                val voice = if (staff == 1) 1 else 5
                measure.items.add(
                    HomrXmlNote(staff = staff, voice = voice, isMeasureRest = true, duration = duration),
                )
            }
            continue
        }
        val onlyMeasureRests = notes.all { it.isMeasureRest }
        if (onlyMeasureRests &&
            HomrRational.of(measure.end().toLong(), part.divisions.toLong()) > pickup
        ) {
            for (note in notes) note.duration = duration
        }
    }
}

/** 自动修复类型：删除模型多读的幽灵声部 / 把超长声部按三连音重排。 */
enum class HomrAutoRepairKind { GHOST_VOICE, TRIPLET_REARRANGE }

/**
 * 一次自动修复的记录（供校对页「已自动修复」查看）。
 *
 * @property measureIndex 0 起的谱面小节下标（与 Score.measures 顺序一致）。
 * @property voice MusicXML 声部号。
 * @property noteCount 删除或重排的音数。
 */
data class HomrAutoRepairItem(
    val kind: HomrAutoRepairKind,
    val partIndex: Int,
    val measureIndex: Int,
    val voice: Int,
    val noteCount: Int,
    val detail: String,
)

/** 自动修复开关；默认全开，与第 47 批模型修复口径一致。 */
data class HomrAutoRepairOptions(
    val deleteGhostVoices: Boolean = true,
    val rearrangeTriplets: Boolean = true,
)

// ---------------------------------------------------------------------------
// repair_triplet_misreads（guitar-score 第 47 批增补，homr 1.0.0 没有）

/**
 * 修真实扫描页上反复出现的两类 homr 模型误读（T-0507 第 47 批）：
 *
 * 1. 幽灵声部：三连音组的顶音被模型同时预测成另一声部（upper2）的四分音符。在
 *    [rebalanceVoices] 之后，这类声部的每个音都在同谱表的另一个声部里有同
 *    `(start, pitch)` 的音，且是该声部的严格子集。**只有「另一个声部」明确是三连音**
 *    （它自己已含连音，或它本身就是第 2 条里将被三连音修复的声部）时才删——否则合法的
 *    两声部同度会被误删（GAPS g02 第 2 小节实测）。
 * 2. 超长声部：模型把三连音读成普通八分/四分（例如 3/4 小节里「6 个八分 + 1 个四分 +
 *    2 个八分」）。若该声部没有休止/装饰音/和弦/既有连音，事件数 N 与最小时值 m 满足
 *    `m % 3 == 0`、`N × (m × 2/3) == 小节名义长度`，则把整声部按三连音重新均分（每音
 *    `m × 2/3`，timeModification 3:2），起点按新时值重排。
 *
 * 只改 XML 模型里的时值、起点、type、timeModification 与幽灵声部；音高不变。条件苛刻：
 * 仅当小节时值与拍号不符时才触发，正常小节原样通过。
 */
internal fun repairTripletMisreads(
    part: HomrXmlPart,
    partIndex: Int = 0,
    options: HomrAutoRepairOptions = HomrAutoRepairOptions(),
    report: MutableList<HomrAutoRepairItem>? = null,
) {
    if (part.divisions <= 0) return
    if (!options.deleteGhostVoices && !options.rearrangeTriplets) return
    var beats: Int? = null
    var beatType: Int? = null
    for ((measureIndex, measure) in part.measures.withIndex()) {
        for (item in measure.items) {
            if (item is HomrXmlTime) {
                item.beats.toIntOrNull()?.let { beats = it }
                item.beatType.toIntOrNull()?.let { beatType = it }
            }
        }
        val b = beats ?: continue
        val bt = beatType?.takeIf { it > 0 } ?: continue
        val nominal = part.divisions.toLong() * 4L * b / bt
        if (nominal <= 0 || nominal > Int.MAX_VALUE) continue
        // 先决定哪些超长声部可以按三连音重排，供幽灵声部判断「另一个声部是否三连音」。
        val plans = if (options.rearrangeTriplets) {
            planTripletRepairs(measure, nominal.toInt(), part.divisions)
        } else {
            emptyMap()
        }
        if (options.deleteGhostVoices) {
            for ((voice, count) in removeGhostVoices(measure, plans.keys)) {
                report?.add(
                    HomrAutoRepairItem(
                        kind = HomrAutoRepairKind.GHOST_VOICE,
                        partIndex = partIndex,
                        measureIndex = measureIndex,
                        voice = voice,
                        noteCount = count,
                        detail = "删除幽灵声部 voice $voice：$count 个音（与三连音声部同起音同音高）",
                    ),
                )
            }
        }
        if (options.rearrangeTriplets) {
            for ((voice, plan) in plans) {
                report?.add(
                    HomrAutoRepairItem(
                        kind = HomrAutoRepairKind.TRIPLET_REARRANGE,
                        partIndex = partIndex,
                        measureIndex = measureIndex,
                        voice = voice,
                        noteCount = plan.notes.size,
                        detail = "voice $voice：${plan.notes.size} 个音按 3:2 三连音重排（每音 ${plan.unit} divisions）",
                    ),
                )
            }
            applyTripletPlans(plans)
        }
    }
}

private class TripletPlan(val notes: List<HomrXmlNote>, val unit: Int, val baseType: String)

private fun planTripletRepairs(
    measure: HomrXmlMeasure,
    nominal: Int,
    divisions: Int,
): Map<Int, TripletPlan> {
    val byVoice = LinkedHashMap<Int, MutableList<HomrXmlNote>>()
    for (note in measure.notes()) byVoice.getOrPut(note.voice) { mutableListOf() }.add(note)
    val plans = LinkedHashMap<Int, TripletPlan>()
    for ((voice, events) in byVoice) {
        val end = events.maxOfOrNull { it.end } ?: 0
        if (end <= nominal) continue
        if (events.any { it.isGrace || it.isRest || it.isChord || it.timeModification != null }) continue
        // 一个起点只能有一个音（和弦成员共享起点，暂不处理）；每个音必须有时值。
        val starts = events.map { it.start }.toSet()
        if (starts.size != events.size) continue
        val durations = events.map { it.duration ?: 0 }
        if (durations.any { it <= 0 }) continue
        val minDuration = durations.min()
        if (minDuration % 3 != 0) continue
        if (durations.any { it % minDuration != 0 }) continue
        val unit = minDuration * 2 / 3
        if (unit <= 0) continue
        if (events.size.toLong() * unit != nominal.toLong()) continue
        val baseType = noteTypeOfDuration(minDuration, divisions) ?: continue
        plans[voice] = TripletPlan(events.sortedBy { it.start }, unit, baseType)
    }
    return plans
}

private fun applyTripletPlans(plans: Map<Int, TripletPlan>) {
    for (plan in plans.values) {
        for ((index, note) in plan.notes.withIndex()) {
            note.start = index * plan.unit
            note.duration = plan.unit
            note.dots = 0
            note.type = plan.baseType
            note.timeModification = 3 to 2
        }
    }
}

private fun removeGhostVoices(measure: HomrXmlMeasure, eligibleVoices: Set<Int>): List<Pair<Int, Int>> {
    val notes = measure.notes()
    if (notes.isEmpty()) return emptyList()
    val byVoice = LinkedHashMap<Int, MutableList<HomrXmlNote>>()
    for (note in notes) byVoice.getOrPut(note.voice) { mutableListOf() }.add(note)
    val identities = LinkedHashMap<Int, Set<String>>()
    val staffOf = LinkedHashMap<Int, Int>()
    for ((voice, events) in byVoice) {
        val pitched = events.filter { !it.isGrace && !it.isRest }
        if (pitched.isEmpty()) continue
        identities[voice] = pitched.mapTo(HashSet()) {
            "${it.staff}|${it.start}|${it.pitch!!.key()}"
        }
        staffOf[voice] = pitched.first().staff
    }
    val ghosts = HashSet<Int>()
    for ((voice, identity) in identities) {
        for ((other, otherIdentity) in identities) {
            if (other == voice || staffOf[voice] != staffOf[other]) continue
            if (identity.size >= otherIdentity.size) continue
            if (!otherIdentity.containsAll(identity)) continue
            val superset = byVoice[other] ?: continue
            val supersetTuplet = superset.any { it.timeModification != null }
            if (!supersetTuplet && other !in eligibleVoices) continue
            ghosts.add(voice)
            break
        }
    }
    if (ghosts.isEmpty()) return emptyList()
    // 至少留一个有音高的声部，避免整小节被清空。
    val remaining = notes.any { it.voice !in ghosts && !it.isRest }
    if (!remaining) return emptyList()
    val removed = ghosts.sorted().map { it to (byVoice[it]?.size ?: 0) }
    measure.items.removeAll { it is HomrXmlNote && it.voice in ghosts }
    return removed
}

private fun noteTypeOfDuration(duration: Int, divisions: Int): String? = when (duration) {
    divisions / 16 -> if (divisions > 0) "64th" else null
    divisions / 8 -> if (divisions > 0) "32nd" else null
    divisions / 4 -> if (divisions > 0) "16th" else null
    divisions / 2 -> if (divisions > 0) "eighth" else null
    divisions -> "quarter"
    divisions * 2 -> "half"
    divisions * 4 -> "whole"
    else -> null
}

/** 生成 MusicXML 时的 pass 上下文：part 下标 + 自动修复开关 + 修复记录。 */
internal class HomrPassContext(
    val partIndex: Int,
    val autoRepair: HomrAutoRepairOptions,
    val repairs: MutableList<HomrAutoRepairItem>,
)

internal val HOMR_XML_PASSES: List<(HomrXmlPart, HomrPassContext) -> Unit> = listOf(
    { part, _ -> rebalanceVoices(part) },
    { part, ctx -> repairTripletMisreads(part, ctx.partIndex, ctx.autoRepair, ctx.repairs) },
    { part, _ -> convertTies(part) },
    { part, _ -> addAccidentals(part) },
    { part, _ -> addStems(part) },
    { part, _ -> convertBeams(part) },
    { part, _ -> markTuplets(part) },
)
