package com.guitarscore.core.layout

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6a：临时记号字形（`accidental`）与不对称横向包络。
 *
 * 断言分三层：
 * 1. 字形只由 `Event.accidental_display` 驱动，text 用契约 wire 值（L-D6 的渲染层入口）；
 * 2. 几何：符头左侧、中心 y 与符头同高、与符头留 gap，x 仍派生自 event_x；
 * 3. 谱面级：首列临时记号不压谱号盒，四档标注层级都有临时记号。
 */
class AccidentalGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val gapPx = rules.accidental_gap_spaces * space

    private fun scoreOfEvents(vararg events: Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun glyphsOf(result: ScoreLayoutResult): List<Glyph> = result.system(0).glyphs

    private fun Event.sharp() = copy(accidental_display = AccidentalDisplay.SHARP)

    @Test
    fun accidental_sits_left_of_notehead_with_shared_center_y() {
        val event = event("n1", 0, midi = 66, stringId = 1, fret = 2).sharp()
        val result = buildLayout(scoreOfEvents(event))
        val glyphs = glyphsOf(result)
        val head = glyphs.single { it.kind == "notehead" }
        val accidental = glyphs.single { it.kind == "accidental" }

        assertEquals("sharp", accidental.text)
        assertEquals(0, accidental.event_linear_index, "唯一事件在线性时间轴上的序号是 0")
        assertEquals(rules.accidental_width_spaces * space, accidental.width, 1e-9)
        assertEquals(rules.accidental_height_spaces * space, accidental.height, 1e-9)
        // 右边缘 = 符头左边缘 − gap；不碰符头，也不越过 event_x 中心。
        assertEquals(head.x - gapPx, accidental.x + accidental.width, 1e-9)
        assertEquals(head.y + head.height / 2.0, accidental.y + accidental.height / 2.0, 1e-9)
        assertTrue(accidental.x + accidental.width < result.eventX(0), "临时记号在符头左侧")
    }

    @Test
    fun no_accidental_display_emits_no_accidental_glyph() {
        val result = buildLayout(scoreOfEvents(event("n1", 0, midi = 64)))
        assertTrue(glyphsOf(result).none { it.kind == "accidental" })
        assertNull(glyphsOf(result).singleOrNull { it.kind == "accidental" })
    }

    @Test
    fun all_five_accidental_display_values_use_contract_wire_text() {
        val displays = AccidentalDisplay.entries
        // 每个记号各占一个小节（首列），保证全部被排版并与枚举一一对应。
        val measures = displays.mapIndexed { index, display ->
            monophonicMeasure(
                index,
                event("n$index", index, midi = 66).copy(accidental_display = display),
            )
        }
        val result = buildLayout(scoreOf(measures))
        val texts = result.system(0).glyphs
            .filter { it.kind == "accidental" }
            .map { it.text }
        assertEquals(displays.map { it.wire }.toSet(), texts.toSet())
        assertEquals(displays.size, texts.size)
    }

    @Test
    fun chord_accidentals_keep_the_same_x_and_follow_their_own_noteheads() {
        val low = event("n1", 0, midi = 66, stringId = 1, fret = 2, chordId = "c1").sharp()
        val high = event("n2", 0, midi = 70, stringId = 2, fret = 6, chordId = "c1")
            .copy(accidental_display = AccidentalDisplay.FLAT)
        val result = buildLayout(scoreOfEvents(low, high))
        val glyphs = glyphsOf(result)
        val accidentals = glyphs.filter { it.kind == "accidental" }
        assertEquals(2, accidentals.size)
        assertEquals(2, glyphs.count { it.kind == "notehead" })
        // 同一列的两个临时记号 x 相同（都相对 event_x 左侧），y 随各自符头。
        assertEquals(accidentals[0].x, accidentals[1].x, 1e-9)
        assertTrue(accidentals[0].y != accidentals[1].y, "不同音高的临时记号不能叠在同一 y")
        for (accidental in accidentals) {
            val head = glyphs.single {
                it.kind == "notehead" && it.event_linear_index == accidental.event_linear_index
            }
            assertEquals(head.y + head.height / 2.0, accidental.y + accidental.height / 2.0, 1e-9)
        }
        assertEquals(setOf("sharp", "flat"), accidentals.mapNotNull { it.text }.toSet())
    }

    @Test
    fun chord_seconds_stagger_the_upper_accidental_one_column_left() {
        // L-D10：F#4 与 G4 是相邻二度（F/G 步数相差 1），又都带临时记号。低音记号
        // 保持原位，高音记号向左让出一个记号宽，两个盒不重叠。
        // L-D10b：符头另外错位（高音符头右移一个符头宽），但 `event_x` 仍是同一个。
        val low = event("n1", 0, midi = 66, stringId = 2, fret = 2, chordId = "c1").sharp()
        val high = event("n2", 0, midi = 67, stringId = 1, fret = 3, chordId = "c1")
            .copy(accidental_display = AccidentalDisplay.NATURAL)
        val result = buildLayout(scoreOfEvents(low, high))
        val glyphs = glyphsOf(result)
        val accidentals = glyphs.filter { it.kind == "accidental" }
            .sortedBy { it.event_linear_index }
        assertEquals(2, accidentals.size)
        val width = rules.accidental_width_spaces * space
        assertEquals(0.0, accidentals[0].x - (result.eventX(0) - rules.notehead_width_spaces * space / 2.0 -
            rules.accidental_gap_spaces * space - width), 1e-9)
        assertEquals(accidentals[0].x - width, accidentals[1].x, 1e-9, "高音记号左移一个记号宽")
        assertTrue(
            accidentals[1].x + width <= accidentals[0].x + 1e-9,
            "错开后高音记号右缘不得压住低音记号左缘",
        )
        // 两者仍是同一个 event_x 的列；记号错开在左、符头错位在右，互不替代。
        val heads = glyphs.filter { it.kind == "notehead" }
        assertEquals(2, heads.size)
        assertEquals(rules.notehead_width_spaces * space, heads[1].x - heads[0].x, 1e-9, "L-D10b 高音符头右移一个符头宽")
        assertEquals(result.eventX(0), result.eventX(1), 1e-9)
    }

    @Test
    fun leading_accidental_clears_the_clef_box_and_shifts_the_first_column() {
        val plain = buildLayout(scoreOfEvents(event("n", 0, midi = 66, stringId = 1, fret = 2)))
        val accidental = buildLayout(
            scoreOfEvents(event("n", 0, midi = 66, stringId = 1, fret = 2).sharp()),
        )
        val glyphs = glyphsOf(accidental)
        val clef = glyphs.single { it.kind == "clef" }
        val accidentalGlyph = glyphs.single { it.kind == "accidental" }
        assertNotNull(accidentalGlyph)
        assertTrue(
            accidentalGlyph.x >= clef.x + clef.width - 1e-9,
            "首列临时记号不得压进谱号占位盒：记号左 ${accidentalGlyph.x}，谱号右 ${clef.x + clef.width}",
        )

        // 统一多让出（符头半宽 + gap + 记号宽 − 谱号首列间隙），默认 0.49 space。
        val expectedReserve = (
            rules.notehead_width_spaces / 2.0 + rules.accidental_gap_spaces +
                rules.accidental_width_spaces - rules.clef_first_column_gap_spaces
            ) * space
        assertTrue(expectedReserve > 0.0)
        assertEquals(
            expectedReserve,
            accidental.eventX(0) - plain.eventX(0),
            1e-9,
            "含临时记号的谱面统一让出谱号左侧余量，首列中心右移",
        )
    }

    @Test
    fun accidental_is_kept_at_every_annotation_level() {
        val event = event("n", 0, midi = 66, stringId = 1, fret = 2, leftFinger = 2, rightFinger = "i")
            .sharp()
        val result = buildLayout(scoreOfEvents(event), annotation = AnnotationLevel.NONE)
        val glyphs = glyphsOf(result)
        assertEquals(1, glyphs.count { it.kind == "accidental" }, "NONE 只隐藏指法提示，不隐藏临时记号")
        assertEquals(0, glyphs.count { it.kind == "string_line" })
        assertTrue(glyphs.none { it.kind == "fret_number" })
    }

    @Test
    fun asymmetric_spacing_keeps_accidental_clear_of_previous_columns_notehead() {
        // L-02 的实际字形断言：窄间距下只靠宽度下限排布，后一列（带升号）的记号
        // 左缘必须不越过前一列符头右缘。时间弹性置 0，让实际包络 2.28 space 成为
        // 间距下限（旧对称公式只有 1.68，会撞上）。
        val rules = LayoutRules(
            minimum_note_spacing_spaces = 0.5,
            quarter_note_extra_spacing_spaces = 0.0,
            minimum_event_width_spaces = 0.1,
        )
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("n0", 0, onset = 0, midi = 64, stringId = 2, fret = 0),
                    event("n1", 0, onset = 480, midi = 66, stringId = 1, fret = 2).sharp(),
                ),
            ),
        )
        val result = buildLayout(score, rules = rules)
        val glyphs = glyphsOf(result)
        val previousHead = glyphs.first {
            it.kind == "notehead" && it.event_linear_index == 0
        }
        val secondHead = glyphs.first {
            it.kind == "notehead" && it.event_linear_index == 1
        }
        val accidental = glyphs.single { it.kind == "accidental" }
        assertTrue(accidental.x >= previousHead.x + previousHead.width - 1e-9)
        assertTrue(accidental.x + accidental.width < secondHead.x)
    }
}
