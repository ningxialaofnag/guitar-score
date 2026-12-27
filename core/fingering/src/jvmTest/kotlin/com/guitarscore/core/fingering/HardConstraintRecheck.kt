package com.guitarscore.core.fingering

import com.guitarscore.contract.SlurKind

/**
 * 独立重算黄金集 H1–H14 硬约束（T-0203 的验收尺子）。
 *
 * **不复用求解器的判断**：这里直接读 MusicXML 解析结果（[GoldenPiece]）与求解器输出的
 * `(弦, 品, 手指, 把位, 右手, is_hold, is_slide, barre_group_id, hand_shape_id)`，
 * 按 `core-test/golden/check_golden.py` 的口径重算。求解器说自己「硬约束 0 违反」不算数，
 * 这里是第二套事实。
 *
 * 口径与校验器的差异（都会在报告里说明）：
 * - **不查** `barres[]` 声明表（求解器输出没有 wrapper 的横按表），只查同一 onset 内
 *   `barre_group_id` 的一致性；
 * - **不查** `move_count`/`max_span`/`barre_count`（求解器自己算，报告里另有数字对账）；
 * - 不做覆盖度标签核对（黄金集的 `coverage_claim` 是标注侧概念）。
 */
internal class HardConstraintRecheck(private val piece: GoldenPiece) {

    private val openMidi: Map<Int, Int> = mapOf(1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40)

    fun violations(result: FingeringSearchResult): List<String> {
        val violations = ArrayList<String>()
        for (candidate in result.candidates) {
            checkCandidate(candidate, violations)
        }
        return violations
    }

    private fun checkCandidate(candidate: FingeringCandidate, out: MutableList<String>) {
        val where = "candidate[${candidate.rank}]"
        val byNoteId = candidate.notes.associateBy { it.noteId }
        val byLinear = HashMap<Int, FingeredNote>()
        for (note in candidate.notes) {
            if (byLinear.put(note.linearIndex, note) != null) {
                out += "$where: 重复 linear_index ${note.linearIndex}"
            }
        }

        // H3：每个发声事件恰好一条；休止/纯延音终点没有。
        for (event in piece.events) {
            val assignment = byLinear[event.linearIndex]
            if (event.needsAssignment && assignment == null) {
                out += "$where: 缺 assignment：${event.noteId}（linear ${event.linearIndex}）"
            }
            if (!event.needsAssignment && assignment != null) {
                out += "$where: 休止/纯延音终点 ${event.noteId} 不应有 assignment"
            }
            if (assignment != null && assignment.noteId != event.noteId) {
                out += "$where: linear ${event.linearIndex} 的 note_id " +
                    "${assignment.noteId} 与 MusicXML ${event.noteId} 不一致"
            }
        }

        // H1/H2/H7 的逐音部分 + chord_id。
        for (note in candidate.notes) {
            val event = piece.eventsById[note.noteId]
            if (event == null) {
                out += "$where: ${note.noteId} 不在 MusicXML 里"
                continue
            }
            if (note.linearIndex != event.linearIndex) {
                out += "$where: ${note.noteId} 的 linear_index 与 MusicXML 不一致"
            }
            if (note.stringNumber !in 1..6) out += "$where: ${note.noteId} string_id 越界"
            if (note.fret !in 0..19) out += "$where: ${note.noteId} fret 越界"
            val expectedMidi = openMidi.getValue(note.stringNumber) + note.fret
            if (event.pitch != expectedMidi) {
                out += "$where: ${note.noteId} 标为 ${note.stringNumber} 弦 ${note.fret} 品" +
                    "（MIDI $expectedMidi），谱面发声是 ${event.pitch}"
            }
            if (note.fret == 0) {
                if (note.leftFinger != null) out += "$where: ${note.noteId} 空弦必须 left_finger=null"
            } else {
                if (note.leftFinger == null) out += "$where: ${note.noteId} 按弦音必须 left_finger"
            }
            val expectedChordId = piece.chordIdOf[note.noteId]
            if (note.chordId != expectedChordId) {
                out += "$where: ${note.noteId} chord_id=${note.chordId}，期望 $expectedChordId"
            }
            note.rightFinger?.let {
                if (it !in FingeredNote.RIGHT_FINGERS) {
                    out += "$where: ${note.noteId} right_finger 非法：$it"
                }
            }
        }

        // 逐 onset 组。
        val groups = candidate.notes.groupBy { note ->
            piece.eventsById[note.noteId]?.absOnsetTicks ?: -1L
        }
        for ((onset, group) in groups) {
            if (group.size > 4) out += "$where: onset $onset 有 ${group.size} 个音，超过 4（H13）"
            val strings = group.map { it.stringNumber }
            if (strings.distinct().size != strings.size) {
                out += "$where: onset $onset 同一弦冲突：$strings"
            }
            val rightHands = group.mapNotNull { it.rightFinger }.filter { it in setOf("i", "m", "a") }
            if (rightHands.distinct().size != rightHands.size) {
                out += "$where: onset $onset 右手 i/m/a 重复：$rightHands"
            }
            val byFinger = group.filter { it.fret > 0 }.groupBy { it.leftFinger }
            if (byFinger.size > 4) out += "$where: onset $onset 左手手指超过 4"
            for ((finger, notes) in byFinger) {
                if (notes.map { it.fret }.distinct().size > 1) {
                    out += "$where: onset $onset 左手 $finger 指同时按多个品"
                }
                if (notes.map { it.stringNumber }.distinct().size > 1) {
                    val barreIds = notes.map { it.barreGroupId }.distinct()
                    if (barreIds.size != 1 || barreIds.single() == null) {
                        out += "$where: onset $onset 左手 $finger 指跨多弦但不在同一横按组"
                    }
                }
            }
            val handShapeIds = group.map { it.handShapeId }.distinct()
            if (handShapeIds.size > 1) {
                out += "$where: onset $onset 的 hand_shape_id 不一致 $handShapeIds"
            }
            val positions = group.map { it.position }.distinct()
            if (positions.size > 1) {
                out += "$where: onset $onset 出现多个 position $positions"
            }
            val fretted = group.filter { it.fret > 0 }
            if (fretted.isNotEmpty()) {
                val position = group.first().position
                if (position == 0) {
                    if (fretted.maxOf { it.fret } > 4) {
                        out += "$where: onset $onset 开放把位出现 5 品以上"
                    }
                } else {
                    for (note in fretted) {
                        if (note.fret !in position..(position + 4)) {
                            out += "$where: onset $onset 把位 $position 装不下 " +
                                "${note.noteId}（${note.fret} 品）"
                        }
                    }
                    val indexNotes = fretted.filter { it.leftFinger == LeftFinger.INDEX }
                    if (indexNotes.any { it.fret != position }) {
                        out += "$where: onset $onset 1 指不在把位 $position"
                    }
                }
                val span = fretted.maxOf { it.fret } - fretted.minOf { it.fret }
                if (span > 4) out += "$where: onset $onset 手型跨度 $span > 4 品"
            }

            // H8：横按组一致性。
            val barreGroups = group.mapNotNull { it.barreGroupId }.distinct()
            for (barreId in barreGroups) {
                val members = group.filter { it.barreGroupId == barreId }
                if (members.map { it.fret }.distinct().size != 1) {
                    out += "$where: 横按组 $barreId 的成员品不一致"
                }
                if (members.map { it.leftFinger }.distinct().size != 1) {
                    out += "$where: 横按组 $barreId 的成员手指不一致"
                }
                if (members.map { it.stringNumber }.distinct().size < 2) {
                    out += "$where: 横按组 $barreId 只覆盖 1 根弦，不是横按"
                }
            }
            for (note in group) {
                for (barreId in barreGroups) {
                    val members = group.filter { it.barreGroupId == barreId }
                    val fret = members.first().fret
                    val low = members.minOf { it.stringNumber }
                    val high = members.maxOf { it.stringNumber }
                    if (note.fret == fret && note.stringNumber in low..high &&
                        note.barreGroupId != barreId
                    ) {
                        out += "$where: ${note.noteId} 在横按 $barreId 的弦范围内同品，" +
                            "却没有挂该横按组"
                    }
                }
            }
        }

        // H5：同一根弦上两个发声区间不得重叠（延音起点按整条延音链延长）。
        for (stringNumber in 1..6) {
            val intervals = candidate.notes.filter { it.stringNumber == stringNumber }
                .map { note ->
                    val event = piece.eventsById.getValue(note.noteId)
                    Triple(event.absOnsetTicks, event.heldEndTicks, note.noteId)
                }
                .sortedBy { it.first }
            var previousEnd = -1L
            var previousId: String? = null
            for ((start, end, noteId) in intervals) {
                if (start < previousEnd) {
                    out += "$where: $stringNumber 弦上 $previousId 与 $noteId 时间重叠" +
                        "（$start < $previousEnd tick）"
                }
                if (end > previousEnd) {
                    previousEnd = end
                    previousId = noteId
                }
            }
        }

        // H23：相邻事件簇的单次换把不得超过 7 品；中间没有可落脚事件簇就不能「拆两次」。
        // 两端都有按弦音时左手才有把手锚点；全空弦事件簇不参与（与引擎口径一致）。
        val anchoredPositions = groups.entries
            .sortedBy { it.key }
            .map { (onset, group) ->
                val fretted = group.filter { it.fret > 0 }
                onset to if (fretted.isEmpty()) null else maxOf(1, group.first().position)
            }
        for (i in 1 until anchoredPositions.size) {
            val (previousOnset, previousPosition) = anchoredPositions[i - 1]
            val (onset, position) = anchoredPositions[i]
            if (previousPosition != null && position != null) {
                val distance = kotlin.math.abs(position - previousPosition)
                if (distance > MAX_SINGLE_SHIFT_FRETS) {
                    out += "$where: H23 换把 $previousOnset → $onset 跨越 $distance 品" +
                        "（$previousPosition → $position），超过单次上限 " +
                        "$MAX_SINGLE_SHIFT_FRETS 品"
                }
            }
        }

        // H9：延音。
        for (event in piece.events) {
            val note = byNoteId[event.noteId]
            if (event.tieStart && !event.tieStop) {
                if (note == null) {
                    out += "$where: 延音起点 ${event.noteId} 没有 assignment"
                } else if (!note.isHold) {
                    out += "$where: 延音起点 ${event.noteId} 必须 is_hold=true"
                }
            } else if (note != null && note.isHold) {
                out += "$where: ${event.noteId} 不是延音起点却 is_hold=true"
            }
        }

        // H10/H11/H12：连音。
        val slurPairs = ArrayList<Triple<String, String, SlurKind>>()
        for (event in piece.events) {
            for ((fromId, kind) in event.slurIdsWithKind) {
                slurPairs += Triple(fromId, event.noteId, kind)
            }
        }
        val slurTargets = slurPairs.map { it.second }.toSet()
        val slideEndpoints = slurPairs.filter { it.third == SlurKind.SLIDE }
            .flatMap { listOf(it.first, it.second) }.toSet()
        for ((fromId, toId, kind) in slurPairs) {
            val from = byNoteId[fromId]
            val to = byNoteId[toId]
            if (from == null || to == null) {
                out += "$where: 连音 $fromId→$toId 的端点找不到 assignment"
                continue
            }
            if (from.stringNumber != to.stringNumber) {
                out += "$where: 连音 $fromId→$toId 两端不同弦"
            }
            if (to.rightFinger != null) {
                out += "$where: 连音目标 $toId 的 right_finger 必须为 null"
            }
            if (from.rightFinger == null) {
                out += "$where: 连音源音 $fromId 必须由右手拨响"
            }
            when (kind) {
                SlurKind.HAMMER_ON, SlurKind.PULL_OFF -> {
                    if (from.position != to.position) {
                        out += "$where: 击勾弦 $fromId→$toId 两端把位必须相同"
                    }
                    if (kind == SlurKind.HAMMER_ON && !(to.fret > from.fret)) {
                        out += "$where: 击弦 $fromId→$toId 目标品必须更高"
                    }
                    if (kind == SlurKind.PULL_OFF && !(to.fret < from.fret)) {
                        out += "$where: 勾弦 $fromId→$toId 目标品必须更低"
                    }
                }

                SlurKind.SLIDE -> {
                    if (from.fret == to.fret) {
                        out += "$where: 滑音 $fromId→$toId 两端同品"
                    }
                    if (!(from.isSlide && to.isSlide)) {
                        out += "$where: 滑音 $fromId→$toId 两端 is_slide 必须为 true"
                    }
                }

                SlurKind.LEGATO -> Unit
            }
        }
        for (note in candidate.notes) {
            val isTarget = note.noteId in slurTargets
            if (isTarget && note.rightFinger != null) {
                out += "$where: 连音目标 ${note.noteId} 的 right_finger 必须为 null"
            }
            if (!isTarget && note.rightFinger == null) {
                out += "$where: ${note.noteId} 不是连音目标，right_finger 不能为 null"
            }
            val expectedSlide = note.noteId in slideEndpoints
            if (note.isSlide != expectedSlide) {
                out += "$where: ${note.noteId} 的 is_slide=${note.isSlide} 与 MusicXML 不一致"
            }
        }
    }
}

/** H-23 的单次换把品距上限（路线 v1.0；与 `HardConstraintConfig.largeJumpFrets` 默认值一致）。 */
private const val MAX_SINGLE_SHIFT_FRETS = 7
