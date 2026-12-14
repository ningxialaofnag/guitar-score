package com.guitarscore.ui.preview

import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.NoteId

/**
 * **预览用的演示指法**（不是求解器，不要拿它判断指法质量）。
 *
 * 为什么预览程序需要它：`FingeringSolver` 的实现在 A1 那边还没落地（`core/fingering`
 * 目前只有候选枚举、手型、代价等构件），而 `GlyphFactory` 的 `fret_number` /
 * `left_finger` / `right_finger` 三类字形**只从指法取数据**（`LayoutEvent.string_id`
 * 优先取 `FingeringAssignment`，回退 `Event` 字段；黄金集 MusicXML 里没有
 * `<technical><string>/<fret>`，所以两者都为空）。
 *
 * 结果就是：不造一份指法，六线谱就永远是空的，渲染层「品位数字/pima 画得对不对」
 * 这条通路在截图里根本看不见。
 *
 * 所以这里做一个**确定性的、极简的**把位分配，只为把字形通路跑满：
 * 从 1 弦（最高音）往 6 弦找第一个能在第 0..12 品内按到的弦，开放把位（0..4 品）优先。
 * 它不保证可弹性、不管换把、不做横按——那些是 A1 的活。
 */
internal object DemoFingering {

    /** 标准定弦的空弦 MIDI：1 弦 E4 = 64 … 6 弦 E2 = 40。 */
    private val OPEN_STRING_MIDI = intArrayOf(64, 59, 55, 50, 45, 40)

    /** 开放把位优先，其次全指板；都按不到就跳过（交给排版层的「无指法」路径）。 */
    private val FRET_SEARCH = listOf(0..4, 0..12)

    private val RIGHT_HAND_CYCLE = listOf("p", "i", "m", "a")

    fun build(timeline: LinearTimeline): FingeringResult {
        val assignments = ArrayList<FingeringAssignment>()
        val seenNotes = HashSet<NoteId>()
        var rightHandCursor = 0

        for (event in timeline.events) {
            if (event.is_rest) continue
            // 同一音的多遍只取最早一遍（与排版层「一个谱面位置只有一处指法」一致）。
            if (!seenNotes.add(event.note_id)) continue
            val midi = event.pitch_midi ?: continue
            val placed = place(midi) ?: continue
            val fret = placed.second
            assignments += FingeringAssignment(
                note_id = event.note_id,
                linear_index = event.linear_index,
                chord_id = null,
                string_id = placed.first,
                fret = fret,
                left_finger = if (fret == 0) null else ((fret - 1) % 4) + 1,
                right_finger = RIGHT_HAND_CYCLE[rightHandCursor++ % RIGHT_HAND_CYCLE.size],
                barre_group_id = null,
                hand_shape_id = null,
                position = 0,
                is_hold = false,
                is_slide = false,
                candidate_rank = 1,
                total_cost = 0.0,
                cost_breakdown = CostBreakdown(
                    move = 0.0,
                    stretch = 0.0,
                    hold = 0.0,
                    melody = 0.0,
                    righthand = 0.0,
                    barre = 0.0,
                    position = 0.0,
                    details = emptyList(),
                ),
                rule_violations = emptyList(),
                user_modified = false,
                algo_version = ALGO_VERSION,
            )
        }

        return FingeringResult(
            version = "demo-1",
            timeline_revision = timeline.score_revision,
            algo_version = ALGO_VERSION,
            locked_note_ids = emptySet(),
            candidate_count = 1,
            selected_candidate_rank = 1,
            candidates = listOf(
                FingeringSolution(
                    candidate_rank = 1,
                    label = CandidateLabel.LEAST_EFFORT,
                    total_cost = 0.0,
                    move_count = 0,
                    max_span = 0,
                    barre_count = 0,
                    hold_break_count = 0,
                    assignments = assignments,
                ),
            ),
            unsolvable = emptyList(),
        )
    }

    private fun place(midi: Int): Pair<Int, Int>? {
        for (range in FRET_SEARCH) {
            for (stringIndex in OPEN_STRING_MIDI.indices) {
                val fret = midi - OPEN_STRING_MIDI[stringIndex]
                if (fret in range) return (stringIndex + 1) to fret
            }
        }
        return null
    }

    const val ALGO_VERSION = "preview-demo-fingering/1 (NOT the solver)"
}
