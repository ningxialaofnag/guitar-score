package com.guitarscore.tools.scorelint

import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.LinearEvent

/** 一条独立复检发现的硬约束违反。 */
internal class Violation(
    val rule: String,
    val noteId: String?,
    val message: String,
) {
    override fun toString(): String = "[$rule] ${noteId ?: "-"}: $message"
}

/**
 * 硬约束独立复检（H1–H5）。
 *
 * ## 为什么工具还要再查一遍
 *
 * `FingeringSolverImpl` 声称「所有硬约束违反数 = 0」，但那是**被测方自述**。
 * 验收工具必须自己算一遍，否则「0 违反」只是把求解器的话抄了一遍。这里用与求解器
 * 无关的数据源独立重算：
 * - 音高用 `Score.tuning` 的 6 根空弦 MIDI（契约数据）+ capo，不读 `core:theory` 的表；
 * - 冲突/重叠用 `LinearTimeline` 的 onset/duration/tie，不读求解器的中间结构。
 *
 * ## 覆盖范围（诚实声明）
 *
 * 只复检 H1–H5：音高、范围、一一对应、同时同弦、同弦时间重叠。
 * H6–H14（手指/把位/横按/延音标记/击勾滑/右手分工）需要黄金集校验器那套完整语义，
 * 本工具不复刻；表格里的「硬违反」列只代表 H1–H5。`bench`/`golden` 的输出里会注明。
 */
internal object HardConstraintVerifier {

    fun recheck(loaded: LoadedScore, solution: FingeringSolution): List<Violation> {
        val violations = ArrayList<Violation>()
        val score = loaded.score
        val events = loaded.timeline.events

        val openMidi: Map<Int, Int> = score.tuning.strings.associate { it.string_id to it.open_pitch_midi }
        val capo = score.capo
        val soundingIds = loaded.soundingEvents.map { it.note_id }.toSet()
        val assignmentById = LinkedHashMap<String, FingeringAssignment>()

        for (assignment in solution.assignments) {
            if (assignmentById.put(assignment.note_id, assignment) != null) {
                violations += Violation(
                    "H3",
                    assignment.note_id,
                    "同一 note_id 出现多条 assignment",
                )
            }
            if (assignment.note_id !in soundingIds) {
                violations += Violation(
                    "H3",
                    assignment.note_id,
                    "给休止/纯延音终点/不存在的音分配了指法（不该有 assignment）",
                )
            }
        }

        for (event in loaded.soundingEvents) {
            if (event.note_id !in assignmentById) {
                violations += Violation(
                    "H3",
                    event.note_id,
                    "发声事件没有 assignment（小节 ${event.score_measure_index}）",
                )
            }
        }

        for (assignment in solution.assignments) {
            // H2：范围
            if (assignment.string_id !in 1..6) {
                violations += Violation("H2", assignment.note_id, "弦号越界：${assignment.string_id}")
                continue
            }
            if (assignment.fret !in 0..19) {
                violations += Violation("H2", assignment.note_id, "品位越界：${assignment.fret}")
                continue
            }
            if (assignment.position !in 0..19) {
                violations += Violation("H2", assignment.note_id, "把位越界：${assignment.position}")
            }
            val finger = assignment.left_finger
            if (finger != null && finger !in 1..4) {
                violations += Violation("H2", assignment.note_id, "左手手指越界：$finger")
            }
            if (assignment.fret == 0 && finger != null) {
                violations += Violation("H2", assignment.note_id, "空弦不应有左手手指（${finger}）")
            }
            if (assignment.fret > 0 && finger == null) {
                violations += Violation("H2", assignment.note_id, "按弦音缺少左手手指（fret=${assignment.fret}）")
            }
            val right = assignment.right_finger
            if (right != null && right !in RIGHT_FINGERS) {
                violations += Violation("H2", assignment.note_id, "右手手指非法：$right")
            }

            // H1：音高一致（发声音高 = 空弦 MIDI + 品位 + capo）
            val event = events.firstOrNull { it.note_id == assignment.note_id }
            val expectedPitch = event?.pitch_midi
            if (event != null && expectedPitch != null) {
                val open = openMidi[assignment.string_id]
                if (open == null) {
                    violations += Violation(
                        "H1",
                        assignment.note_id,
                        "定弦里没有 ${assignment.string_id} 弦",
                    )
                } else {
                    val actual = open + assignment.fret + capo
                    if (actual != expectedPitch) {
                        violations += Violation(
                            "H1",
                            assignment.note_id,
                            "音高不符：${assignment.string_id} 弦 ${assignment.fret} 品 + capo $capo = " +
                                "$actual，谱面为 $expectedPitch",
                        )
                    }
                }
            }
        }

        // H4：同一 onset 同一根弦只能有一个音
        val byOnset = loaded.soundingEvents.groupBy { it.onset_tick }
        for ((onset, group) in byOnset) {
            val usedStrings = HashMap<Int, MutableList<String>>()
            for (event in group) {
                val assignment = assignmentById[event.note_id] ?: continue
                usedStrings.getOrPut(assignment.string_id) { mutableListOf() } += event.note_id
            }
            for ((string, noteIds) in usedStrings) {
                if (noteIds.size > 1) {
                    violations += Violation(
                        "H4",
                        noteIds.first(),
                        "同一 onset（tick $onset）里 $string 弦被 ${noteIds.size} 个音占用：$noteIds",
                    )
                }
            }
        }

        // H5：同一根弦上时间重叠（延音起点按整条延音链延长）
        violations += overlapViolations(loaded, assignmentById)
        return violations
    }

    private fun overlapViolations(
        loaded: LoadedScore,
        assignmentById: Map<String, FingeringAssignment>,
    ): List<Violation> {
        val events = loaded.timeline.events
        val tieEndByGroup = HashMap<String, Long>()
        for (event in events) {
            val tie = event.source_event.tie ?: continue
            val end = event.onset_tick + event.duration_tick
            tieEndByGroup[tie.tie_group_id] =
                maxOf(tieEndByGroup[tie.tie_group_id] ?: Long.MIN_VALUE, end)
        }

        data class Span(val event: LinearEvent, val start: Long, val end: Long, val string: Int)

        val spansByString = LinkedHashMap<Int, MutableList<Span>>()
        for (event in loaded.soundingEvents) {
            val assignment = assignmentById[event.note_id] ?: continue
            val tie = event.source_event.tie
            val end = if (tie != null) {
                tieEndByGroup[tie.tie_group_id] ?: (event.onset_tick + event.duration_tick)
            } else {
                event.onset_tick + event.duration_tick
            }
            spansByString.getOrPut(assignment.string_id) { mutableListOf() } +=
                Span(event, event.onset_tick, maxOf(end, event.onset_tick + event.duration_tick), assignment.string_id)
        }

        val violations = ArrayList<Violation>()
        for ((string, spans) in spansByString) {
            val sorted = spans.sortedWith(compareBy({ it.start }, { it.end }))
            var previous: Span? = null
            for (span in sorted) {
                val prev = previous
                if (prev != null && span.start < prev.end && span.start != prev.start) {
                    violations += Violation(
                        "H5",
                        span.event.note_id,
                        "$string 弦时间重叠：${prev.event.note_id}（tick ${prev.start}..${prev.end}）" +
                            " 与 ${span.event.note_id}（tick ${span.start}..${span.end}）",
                    )
                }
                if (prev == null || span.end > prev.end) previous = span
            }
        }
        return violations
    }

    private val RIGHT_FINGERS = setOf("p", "i", "m", "a")
}

/**
 * 连音语义复检（H10 / H11），**单独统计**，不混进 H1–H5 的「硬违反」列。
 *
 * 为什么单独：`FingeringSolverImpl` 从 `LinearTimeline` 拿不到连音种类
 * （`LinearEvent` 只带 `slur_ids`，不带 `Score.slurs` 的 `kind`），实现里把
 * hammer-on / pull-off / slide 一律当 `LEGATO` 处理（该类 KDoc 的缺口 2），
 * 因此 `is_slide` 恒为 false、击勾弦的「同把位」约束也不会生效。
 *
 * 本复检拿 `Score.slurs` 的**权威种类**与求解结果对账，把这条接线缺口变成可数的
 * 违反条数，而不是一句「理论上可能不一致」。修法在 core：把 `kind` 带进时间轴/
 * 求解入口，本复检即可归零。
 */
internal object SlurSemanticsVerifier {

    fun recheck(score: com.guitarscore.contract.Score, solution: FingeringSolution): List<Violation> {
        val byNote = solution.assignments.associateBy { it.note_id }
        val violations = ArrayList<Violation>()
        for (slur in score.slurs) {
            val from = byNote[slur.from_note_id] ?: continue
            val to = byNote[slur.to_note_id] ?: continue
            fun sameString(rule: String, label: String) {
                if (from.string_id != to.string_id) {
                    violations += Violation(
                        rule,
                        slur.to_note_id,
                        "$label 两端不同弦：${slur.from_note_id} s${from.string_id} → " +
                            "${slur.to_note_id} s${to.string_id}",
                    )
                }
            }
            when (slur.kind) {
                com.guitarscore.contract.SlurKind.LEGATO -> {
                    sameString("H10", "连音")
                }
                com.guitarscore.contract.SlurKind.HAMMER_ON,
                com.guitarscore.contract.SlurKind.PULL_OFF,
                -> {
                    val label = if (slur.kind == com.guitarscore.contract.SlurKind.HAMMER_ON) "击弦" else "勾弦"
                    sameString("H10", label)
                    if (from.position != to.position) {
                        violations += Violation(
                            "H10",
                            slur.to_note_id,
                            "$label 手移动了：把位 ${from.position} → ${to.position}（必须同把位）",
                        )
                    }
                    if (slur.kind == com.guitarscore.contract.SlurKind.HAMMER_ON && to.fret <= from.fret) {
                        violations += Violation(
                            "H10",
                            slur.to_note_id,
                            "击弦目标品 ${to.fret} 不高于源音品 ${from.fret}",
                        )
                    }
                    if (slur.kind == com.guitarscore.contract.SlurKind.PULL_OFF && to.fret >= from.fret) {
                        violations += Violation(
                            "H10",
                            slur.to_note_id,
                            "勾弦目标品 ${to.fret} 不低于源音品 ${from.fret}",
                        )
                    }
                }
                com.guitarscore.contract.SlurKind.SLIDE -> {
                    sameString("H11", "滑音")
                    if (!from.is_slide || !to.is_slide) {
                        violations += Violation(
                            "H11",
                            slur.to_note_id,
                            "滑音两端必须 is_slide=true，实际 " +
                                "${slur.from_note_id}=${from.is_slide} / ${slur.to_note_id}=${to.is_slide}",
                        )
                    }
                    if (from.fret == to.fret) {
                        violations += Violation("H11", slur.to_note_id, "滑音两端品位相同（${to.fret}）")
                    }
                }
            }
        }
        return violations
    }
}
