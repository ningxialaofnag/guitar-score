package com.guitarscore.core.layout

import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 断行边界断言：跨小节延音线不许被切开（F-03 的「两套结构」在排版侧的直接后果）。
 *
 * 造谱手法：8 个四分音符均匀铺在 2 个小节里（每小节 4 个），单音符间距 = 3.6 space。
 * 把视口宽度压到「一行只装得下 1 个小节」：
 * - 没有延音线时，贪心断行会在小节线上切开 → 2 个 system；
 * - 第 0 小节末音与第 1 小节首音之间有延音线时，那条小节线被封住 → 整段进 1 个 system
 *   （宁可超出可用宽，也不把延音两端拆开）。
 */
class LayoutLineBreakTest {

    /** 一行只装得下 1 个小节（约 4 个四分音符）的视口宽度。 */
    private val narrowWidth: Double = 194.0

    private fun twoMeasureScore(tieAcrossBarline: Boolean, slurAcrossBarline: Boolean = false): Score {
        val slurIds0 = if (slurAcrossBarline) listOf("s1") else emptyList()
        val slurIds1 = if (slurAcrossBarline) listOf("s1") else emptyList()
        val tieStart = if (tieAcrossBarline) tie(isStart = true, isStop = false, groupId = "t1") else null
        val tieStop = if (tieAcrossBarline) tie(isStart = false, isStop = true, groupId = "t1") else null

        val measure0 = monophonicMeasure(
            0,
            event("m0e0", 0, onset = 0, midi = 64, stringId = 2, fret = 1),
            event("m0e1", 0, onset = 480, midi = 64, stringId = 2, fret = 1),
            event("m0e2", 0, onset = 960, midi = 64, stringId = 2, fret = 1),
            event(
                "m0e3", 0, onset = 1440, midi = 64, stringId = 2, fret = 1,
                tie = tieStart, slurIds = slurIds0,
            ),
        )
        val measure1 = monophonicMeasure(
            1,
            event(
                "m1e0", 1, onset = 0, midi = 64, stringId = 2, fret = 1,
                tie = tieStop, slurIds = slurIds1,
            ),
            event("m1e1", 1, onset = 480, midi = 67, stringId = 2, fret = 3),
            event("m1e2", 1, onset = 960, midi = 67, stringId = 2, fret = 3),
            event("m1e3", 1, onset = 1440, midi = 67, stringId = 2, fret = 3),
        )
        return scoreOf(listOf(measure0, measure1))
    }

    @Test
    fun control_without_tie_breaks_at_the_barline() {
        val score = twoMeasureScore(tieAcrossBarline = false)
        val layout = buildLayout(score, viewport = portraitViewport(width = narrowWidth))

        assertEquals(2, layout.system_count, "没有延音线时按小节线断开")
        assertEquals(0, layout.system(0).measure_span.from)
        assertEquals(0, layout.system(0).measure_span.to)
        assertEquals(1, layout.system(1).measure_span.from)
        assertEquals(1, layout.system(1).measure_span.to)
    }

    @Test
    fun cross_bar_tie_is_never_split_across_systems() {
        val score = twoMeasureScore(tieAcrossBarline = true)
        val layout = buildLayout(score, viewport = portraitViewport(width = narrowWidth))

        val tieStart = linearIndexOf(score, "m0e3")
        val tieStop = linearIndexOf(score, "m1e0")
        val startSystem = systemIndexOf(layout, tieStart)
        val stopSystem = systemIndexOf(layout, tieStop)

        assertEquals(
            startSystem,
            stopSystem,
            "跨小节延音线的两端必须落在同一个 system（start=$startSystem stop=$stopSystem）",
        )
        // 被延音线封住时，整段 2 小节进同一行——这是「溢出优先于拆延音」的有意行为。
        assertEquals(1, layout.system_count)
        assertEquals(0, layout.system(0).measure_span.from)
        assertEquals(1, layout.system(0).measure_span.to)
    }

    @Test
    fun slur_does_not_block_breaking() {
        // F-03：连音线与延音线是两套结构。连音线允许跨行（行尾画半弧），
        // 所以它不能像延音线那样封住小节线。
        val score = twoMeasureScore(tieAcrossBarline = false, slurAcrossBarline = true)
        val layout = buildLayout(score, viewport = portraitViewport(width = narrowWidth))

        assertEquals(2, layout.system_count, "连音线跨小节不应阻止断行")
    }

    @Test
    fun tie_forces_earlier_break_and_keeps_line_width_in_bounds() {
        // 视口刚好装下 2 个小节多一点：没有延音线时第 0 行放 2 小节；
        // 第 2 小节首音被延音线连向第 1 小节末音时，边界被封 → 提前到第 1 小节线断开，
        // 延音两端一起落到第 2 个 system（对齐/宽度仍然守得住）。
        //
        // 宽度 T-0303 由 320 提到 330；L-D6j 曲首多了 4/4 拍号（+0.5 谱号间隙 + 1.8 数字宽
        // = 2.3 space），330 时首行可用宽只剩 184.9 px，装不下「2 小节 = 7 × 28.08 =
        // 196.6 px」，对照分支会退化成 1 小节/行。再提到 360：首行可用 214.9 px、
        // 后续行（不重复拍号）232.9 px，都放得下 2 小节且放不下 3 小节。
        val measures = (0 until 4).map { measureIndex ->
            val tieStart = if (measureIndex == 1) {
                tie(isStart = true, isStop = false, groupId = "t2")
            } else {
                null
            }
            val tieStop = if (measureIndex == 2) {
                tie(isStart = false, isStop = true, groupId = "t2")
            } else {
                null
            }
            monophonicMeasure(
                measureIndex,
                event("m${measureIndex}e0", measureIndex, onset = 0, midi = 64, stringId = 2, fret = 1, tie = tieStop),
                event("m${measureIndex}e1", measureIndex, onset = 480, midi = 64, stringId = 2, fret = 1),
                event("m${measureIndex}e2", measureIndex, onset = 960, midi = 64, stringId = 2, fret = 1),
                event("m${measureIndex}e3", measureIndex, onset = 1440, midi = 64, stringId = 2, fret = 1, tie = tieStart),
            )
        }
        val tied = buildLayout(scoreOf(measures), viewport = portraitViewport(width = 360.0))

        val tieStartLinear = 1 * 4 + 3
        val tieStopLinear = 2 * 4 + 0
        assertEquals(
            systemIndexOf(tied, tieStartLinear),
            systemIndexOf(tied, tieStopLinear),
            "第 1 小节末音与第 2 小节首音的延音线必须同行",
        )

        // 对照：去掉延音线后，第 0 行能放 2 个小节。
        val untiedMeasures = measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { it.copy(tie = null) })
                },
            )
        }
        val untied = buildLayout(scoreOf(untiedMeasures), viewport = portraitViewport(width = 360.0))
        assertEquals(1, untied.system(0).measure_span.to, "无延音线时第 0 行覆盖第 0、1 小节")
        assertEquals(0, tied.system(0).measure_span.to, "延音线封住第 1/2 小节之间的线后，提前在第 0 小节线断开")
    }

    private fun linearIndexOf(score: Score, noteId: String): Int {
        var index = 0
        for (measure in score.measures) {
            for (voice in measure.voices) {
                for (event in voice.events) {
                    if (event.note_id == noteId) return index
                    index++
                }
            }
        }
        throw AssertionError("找不到 $noteId")
    }

    private fun systemIndexOf(layout: com.guitarscore.contract.LayoutResult, linearIndex: Int): Int {
        for (index in 0 until layout.system_count) {
            val span = layout.system(index).linear_index_span
            if (linearIndex in span.from..span.to) return index
        }
        throw AssertionError("linear index $linearIndex 不在任何 system 里")
    }
}
