package com.guitarscore.core.layout

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D10b：同列二度音的符头左右错位。
 *
 * 断言四层：
 * 1. 两音二度：低音仍在 `event_x`，高音右移一个符头宽，两个符头盒相接不相叠；
 * 2. 三音连续二度按奇偶交替（低、高音在原位，中间音右移），符干不移动；
 * 3. 加线、附点、弧端点跟随被移的符头；临时记号仍留在整列左侧的记号列；
 * 4. 宽度模型的右包络把位移算进去，后一列不会压到被右移的符头。
 */
class SecondNoteheadTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val width = rules.notehead_width_spaces * space
    private val half = rules.notehead_width_spaces * space / 2.0
    private val thickness = rules.stem_thickness_spaces * space
    private val eps = 1e-6

    private fun glyphsOf(score: Score): List<Glyph> {
        val timeline = timelineOf(score)
        return buildLayout(score, timeline).system(0).glyphs
    }

    private fun head(glyphs: List<Glyph>, linearIndex: Int): Glyph =
        glyphs.single { it.kind == "notehead" && it.event_linear_index == linearIndex }

    private fun headCenterX(glyph: Glyph): Double = glyph.x + glyph.width / 2.0

    // ── 1. 两音二度：上音符头右移一个宽，符头盒相接 ─────────────────────────

    @Test
    fun upper_notehead_of_a_second_moves_one_width_right() {
        val low = event("low", 0, midi = 60, chordId = "c").copy(stem_direction = StemDirection.UP)
        val high = event("high", 0, midi = 62, chordId = "c").copy(stem_direction = StemDirection.UP)
        val timeline = timelineOf(scoreOf(listOf(monophonicMeasure(0, low, high))))
        val result = buildLayout(scoreOf(listOf(monophonicMeasure(0, low, high))), timeline)
        val glyphs = result.system(0).glyphs
        val lowIndex = timeline.events.first { it.note_id == "low" }.linear_index
        val highIndex = timeline.events.first { it.note_id == "high" }.linear_index
        val lowHead = head(glyphs, lowIndex)
        val highHead = head(glyphs, highIndex)

        assertEquals(result.eventX(lowIndex), result.eventX(highIndex), eps, "二度同列仍共一个 event_x")
        assertEquals(result.eventX(lowIndex), headCenterX(lowHead), eps, "低音不动")
        assertEquals(
            width,
            highHead.x - lowHead.x,
            eps,
            "高音符头必须右移一个符头宽（不是半宽：半宽时两符头仍重叠）",
        )
        assertEquals(lowHead.x + lowHead.width, highHead.x, eps, "两个符头盒相接、不重叠")

        // 符干不移动：上符干仍贴在低音右缘 / 高音左缘的那个接触点。
        val stem = glyphs.single { it.kind == "stem" }
        assertEquals(result.eventX(lowIndex) + half - thickness, stem.x, eps)
        assertEquals(stem.x + stem.width, lowHead.x + lowHead.width, eps)
        assertEquals(stem.x + stem.width, highHead.x, eps)
    }

    @Test
    fun down_stem_keeps_its_left_anchor_and_upper_head_still_moves_right() {
        val low = event("low", 0, midi = 60, chordId = "c").copy(stem_direction = StemDirection.DOWN)
        val high = event("high", 0, midi = 62, chordId = "c").copy(stem_direction = StemDirection.DOWN)
        val score = scoreOf(listOf(monophonicMeasure(0, low, high)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val lowIndex = timeline.events.first { it.note_id == "low" }.linear_index
        val highIndex = timeline.events.first { it.note_id == "high" }.linear_index
        val lowHead = head(glyphs, lowIndex)
        val highHead = head(glyphs, highIndex)
        val stem = glyphs.single { it.kind == "stem" }

        assertEquals(result.eventX(lowIndex), headCenterX(lowHead), eps)
        assertEquals(width, highHead.x - lowHead.x, eps, "下符干时低音仍在左、高音仍在右")
        assertEquals(result.eventX(lowIndex) - half, stem.x, eps, "下符干仍在低音左缘")
        assertEquals(lowHead.x, stem.x, eps)
    }

    // ── 2. 三音连续二度：奇偶交替，符干仍在原位 ────────────────────────────

    @Test
    fun three_consecutive_seconds_alternate_around_event_x() {
        val low = event("low", 0, midi = 60, chordId = "c").copy(stem_direction = StemDirection.UP)
        val middle = event("middle", 0, midi = 62, chordId = "c").copy(stem_direction = StemDirection.UP)
        val high = event("high", 0, midi = 64, chordId = "c").copy(stem_direction = StemDirection.UP)
        val score = scoreOf(listOf(monophonicMeasure(0, low, middle, high)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        fun idx(id: String) = timeline.events.first { it.note_id == id }.linear_index
        val lowHead = head(glyphs, idx("low"))
        val middleHead = head(glyphs, idx("middle"))
        val highHead = head(glyphs, idx("high"))
        val x = result.eventX(idx("low"))

        assertEquals(x, headCenterX(lowHead), eps, "低音在原位")
        assertEquals(x + width, headCenterX(middleHead), eps, "中间音（奇数位）右移一个宽")
        assertEquals(x, headCenterX(highHead), eps, "高音回到原位：与低音是三度，纵向不撞")
        // 低音与高音纵向相距 1 space，符头高 1.00 space（整改 A-1）→ 边界相接，不算重叠。
        val lowCenterY = lowHead.y + lowHead.height / 2.0
        val highCenterY = highHead.y + highHead.height / 2.0
        assertEquals(space, lowCenterY - highCenterY, eps)
        assertTrue(lowHead.height <= space + eps, "三度同 x 的符头靠 1 space 纵向间距分开")
        // 符干仍在上符干的原位，不被中间音带走。
        val stem = glyphs.single { it.kind == "stem" }
        assertEquals(x + half - thickness, stem.x, eps)
    }

    @Test
    fun second_across_voices_also_offsets_the_upper_head() {
        val v0 = event("v0", 0, voiceIndex = 0, midi = 60, chordId = "c0").copy(stem_direction = StemDirection.UP)
        val v1 = event("v1", 0, voiceIndex = 1, midi = 62, chordId = "c1").copy(stem_direction = StemDirection.UP)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(v0), listOf(v1)))))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val lowIndex = timeline.events.first { it.note_id == "v0" }.linear_index
        val highIndex = timeline.events.first { it.note_id == "v1" }.linear_index
        assertEquals(result.eventX(lowIndex), result.eventX(highIndex), eps)
        assertEquals(
            width,
            head(glyphs, highIndex).x - head(glyphs, lowIndex).x,
            eps,
            "不同声部同拍的二度也会相撞，按同一规则处理",
        )
    }

    // ── 3. 加线 / 附点 / 弧端点跟随符头 ────────────────────────────────────

    @Test
    fun ledger_line_spans_both_heads_of_a_second_chord() {
        // A3（−4，两条加线）与 B3（−3，一条加线）是二度；B3 右移一个符头宽。
        val low = event("a3", 0, midi = 57, chordId = "c").copy(stem_direction = StemDirection.UP)
        val high = event("b3", 0, midi = 59, chordId = "c").copy(stem_direction = StemDirection.UP)
        val score = scoreOf(listOf(monophonicMeasure(0, low, high)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val lowIndex = timeline.events.first { it.note_id == "a3" }.linear_index
        val highIndex = timeline.events.first { it.note_id == "b3" }.linear_index
        val lowHead = head(glyphs, lowIndex)
        val highHead = head(glyphs, highIndex)
        val x = result.eventX(lowIndex)
        val staffBottom = glyphs.filter { it.kind == "staff_line" }.maxOf { it.y + it.height / 2.0 }
        val ledgerHalf = rules.ledger_line_width_spaces * space / 2.0
        val ledgers = glyphs.filter { it.kind == "ledger_line" }

        assertEquals(width, highHead.x - lowHead.x, eps)
        assertEquals(2, ledgers.size, "−2 线位由两音共享并合并，−4 线位只有 A3")
        val shared = ledgers.single {
            kotlin.math.abs((it.y + it.height / 2.0) - (staffBottom + space)) < eps
        }
        assertEquals(x - ledgerHalf, shared.x, eps, "共享加线从低音符头左侧出边开始")
        assertEquals(
            x + width + ledgerHalf,
            shared.x + shared.width,
            eps,
            "共享加线延伸到被右移的高音符头右侧出边",
        )
        assertTrue(shared.x + shared.width >= highHead.x + highHead.width, "加线必须盖过高音符头")
        val lower = ledgers.single {
            kotlin.math.abs((it.y + it.height / 2.0) - (staffBottom + 2.0 * space)) < eps
        }
        assertEquals(x, lower.x + lower.width / 2.0, eps, "只属于低音的加线仍居中在低音符头")
    }

    @Test
    fun augmentation_dots_of_a_second_chord_sit_right_of_the_widest_head() {
        val low = event("low", 0, midi = 60, chordId = "c", duration = 720L)
            .copy(stem_direction = StemDirection.UP, dots = 1)
        val high = event("high", 0, midi = 62, chordId = "c", duration = 720L)
            .copy(stem_direction = StemDirection.UP, dots = 1)
        val score = scoreOf(listOf(monophonicMeasure(0, low, high)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val lowIndex = timeline.events.first { it.note_id == "low" }.linear_index
        val highIndex = timeline.events.first { it.note_id == "high" }.linear_index
        val highHead = head(glyphs, highIndex)
        val dots = glyphs.filter { it.kind == "dot" }
        val gap = rules.augmentation_dot_gap_spaces * space

        assertEquals(2, dots.size)
        // 两个附点都排在本段最右符头（被右移的高音）之后，同 x 成列。
        assertEquals(1, dots.map { it.x }.toSet().size, "二度段内的附点右对齐成一列")
        assertEquals(highHead.x + highHead.width + gap, dots.first().x, eps, "附点在高音符头右侧留 gap")
        // 低音 C4 在线上、高音 D4 在间里：两个附点若都在上方间会重叠，所以低音附点
        // 改放到线下方的间（Gould 的 drop the dot）；两个附点纵向相隔 1 space。
        val lowDot = dots.single { it.event_linear_index == lowIndex }
        val highDot = dots.single { it.event_linear_index == highIndex }
        val lowDotCenter = lowDot.y + lowDot.height / 2.0
        val highDotCenter = highDot.y + highDot.height / 2.0
        assertEquals(space, lowDotCenter - highDotCenter, eps)
        assertTrue(lowDot.y >= highDot.y + highDot.height - eps, "两个附点不重叠")
    }

    @Test
    fun tie_endpoint_follows_the_displaced_head() {
        val low = event("low", 0, midi = 60, chordId = "c")
            .copy(stem_direction = StemDirection.UP)
        val high = event("high", 0, midi = 62, chordId = "c", tie = tie(true, false, "t1"))
            .copy(stem_direction = StemDirection.UP)
        val stop = event("stop", 0, onset = 480, midi = 62, tie = tie(false, true, "t1"))
            .copy(stem_direction = StemDirection.UP)
        val score = scoreOf(listOf(monophonicMeasure(0, low, high, stop)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val highIndex = timeline.events.first { it.note_id == "high" }.linear_index
        val highHead = head(glyphs, highIndex)
        val arc = glyphs.single { it.kind == "tie" }

        assertEquals(highHead.x + highHead.width, arc.x, eps, "延音线起点贴被右移符头的右缘")
        assertEquals(highIndex, arc.event_linear_index)
    }

    // ── 4. 临时记号不动、后一列不被压 ──────────────────────────────────────

    @Test
    fun accidentals_stay_in_the_left_column_when_heads_shift() {
        val low = event("low", 0, midi = 63, chordId = "c")
            .copy(stem_direction = StemDirection.UP, accidental_display = AccidentalDisplay.SHARP)
        val high = event("high", 0, midi = 64, chordId = "c")
            .copy(stem_direction = StemDirection.UP, accidental_display = AccidentalDisplay.NATURAL)
        val score = scoreOf(listOf(monophonicMeasure(0, low, high)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val lowIndex = timeline.events.first { it.note_id == "low" }.linear_index
        val highIndex = timeline.events.first { it.note_id == "high" }.linear_index
        val x = result.eventX(lowIndex)
        val gap = rules.accidental_gap_spaces * space
        val accWidth = rules.accidental_width_spaces * space
        val accidentals = glyphs.filter { it.kind == "accidental" }
        val lowAcc = accidentals.single { it.event_linear_index == lowIndex }
        val highAcc = accidentals.single { it.event_linear_index == highIndex }

        assertEquals(width, head(glyphs, highIndex).x - head(glyphs, lowIndex).x, eps)
        // 记号列仍锚在 event_x 左侧：低音记号不动，高音记号按 L-D10 再左移一个记号宽。
        assertEquals(x - half - gap, lowAcc.x + lowAcc.width, eps)
        assertEquals(x - half - gap - accWidth, highAcc.x + highAcc.width, eps)
        assertEquals(lowAcc.x, highAcc.x + highAcc.width, eps, "两个记号首尾相接、不重叠")
        assertTrue(highAcc.x + highAcc.width <= x - half, "记号不压符头")
    }

    @Test
    fun next_column_clears_a_displaced_head() {
        val low = event("low", 0, onset = 0, midi = 60, chordId = "c")
            .copy(stem_direction = StemDirection.UP)
        val high = event("high", 0, onset = 0, midi = 62, chordId = "c")
            .copy(stem_direction = StemDirection.UP)
        val next = event("next", 0, onset = 480, midi = 64)
        val score = scoreOf(listOf(monophonicMeasure(0, low, high, next)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val glyphs = result.system(0).glyphs
        val highIndex = timeline.events.first { it.note_id == "high" }.linear_index
        val nextIndex = timeline.events.first { it.note_id == "next" }.linear_index
        val highHead = head(glyphs, highIndex)
        val nextHead = head(glyphs, nextIndex)

        assertTrue(
            nextHead.x >= highHead.x + highHead.width - eps,
            "后一列压到被右移的符头：next=${nextHead.x} vs high right=${highHead.x + highHead.width}",
        )
    }
}
