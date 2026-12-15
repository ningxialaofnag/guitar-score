package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.SystemLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T-0303 (c)：**谱表外加线**（`ledger_line`）。
 *
 * 八度修好之后本页有 7 个音在谱表外（C4×3 需 1 条、A3×1 与 G3×3 需 2 条，
 * `docs/handoff/renderer.md` §6.5/§6.7），没有加线时它们是「浮在谱表下方的一排黑点」，
 * 音高不可读。本测试钉住五件事：
 *
 * 1. **条数**由音高在线位网格上的位置决定：C4 = 1、A3 = 2、G3 = 2（谱表下方）；
 *    谱表上方同理（A5 = 1）。谱表内的音一条都不要。
 * 2. **位置**在线位网格上（半 space 的偶数倍），不是「跟着符头挪」。
 * 3. **横向**中心 = `event_x`、宽 1.7 space（符头 1.18 + 每侧 0.26 出边；取 1.2 时
 *    符头会把整条线盖住，见 `LayoutRules.ledger_line_width_spaces`）。
 * 4. **同级共享**：同一列里 C4 + A3 共用的那条线只画一次。
 * 5. **第 1 级**：加线不可移动（避让不许改它的 y），落在标记带里时其它标记必须让路。
 */
class LayoutLedgerLineTest {

    private val rules = LayoutRules()
    private val space = rules.space_px

    // ── 1. 条数 ────────────────────────────────────────────────────────────

    @Test
    fun ledger_line_counts_follow_the_pitch_grid() {
        // 一列一个音，按 C4 / A3 / G3 的顺序排在 4/4 小节里。
        val layout = buildLayout(scoreOfPitches(midi = listOf(60, 57, 55)))
        val system = layout.system(0)

        assertEquals(1, ledgerLinesOf(system, eventIndex = 0).size, "C4 = 第 1 条加线（1 条）")
        assertEquals(2, ledgerLinesOf(system, eventIndex = 1).size, "A3 = 第 2 条加线（2 条）")
        assertEquals(2, ledgerLinesOf(system, eventIndex = 2).size, "G3 在第 2 条加线下方的空格（2 条）")

        // 谱表内的音一条都不要：E4 在最下面一条线上、G4 在谱内、C5 在谱内。
        val inside = buildLayout(scoreOfPitches(midi = listOf(64, 67, 72)))
        val insideSystem = inside.system(0)
        assertEquals(0, ledgerLinesOf(insideSystem, eventIndex = 0).size, "E4 在谱表内")
        assertEquals(0, ledgerLinesOf(insideSystem, eventIndex = 1).size, "G4 在谱表内")
        assertEquals(0, ledgerLinesOf(insideSystem, eventIndex = 2).size, "C5 在谱表内")
    }

    @Test
    fun ledger_lines_above_the_staff_start_at_the_tenth_half_step() {
        // 五线谱首线 = F5（+8 半步）。A5 = +10 是谱表上方的第 1 条加线。
        val layout = buildLayout(scoreOfPitches(midi = listOf(81, 83)))
        val system = layout.system(0)
        val staffTop = staffLineYs(system).first()

        val a5 = ledgerLinesOf(system, eventIndex = 0)
        assertEquals(1, a5.size, "A5 正好坐在第 1 条上方加线上")
        assertEquals(staffTop - 1.0 * space, centerY(a5.single()), 1e-9)

        // B5（+11）在第 1 条加线与第 2 条加线之间的空格里：只画第 1 条。
        val b5 = ledgerLinesOf(system, eventIndex = 1)
        assertEquals(1, b5.size, "B5 在空格里，只画下面那条")
    }

    // ── 2. 位置：线位网格 ──────────────────────────────────────────────────

    @Test
    fun ledger_lines_sit_on_the_staff_line_grid() {
        val layout = buildLayout(scoreOfPitches(midi = listOf(60, 57, 55)))
        val system = layout.system(0)
        val staffBottom = staffLineYs(system).last()

        // C4：末线下方 1 space（第 1 条加线）。
        assertEquals(
            listOf(staffBottom + 1.0 * space),
            ledgerLinesOf(system, eventIndex = 0).map { centerY(it) },
        )
        // A3：末线下方 1、2 space。
        assertEquals(
            listOf(staffBottom + 1.0 * space, staffBottom + 2.0 * space),
            ledgerLinesOf(system, eventIndex = 1).map { centerY(it) },
        )
        // G3：同样两条；符头在 2.5 space（第 2 条加线下方的空格）。
        assertEquals(
            listOf(staffBottom + 1.0 * space, staffBottom + 2.0 * space),
            ledgerLinesOf(system, eventIndex = 2).map { centerY(it) },
        )
        val g3Head = system.glyphs.single { it.kind == "notehead" && it.event_linear_index == 2 }
        assertEquals(staffBottom + 2.5 * space, centerY(g3Head), 1e-9, "G3 符头在 2.5 space 处")

        // 加线粗与谱线同值（渲染层按 height 当线粗，不需要第二套度量）。
        assertEquals(rules.staff_line_thickness_spaces * space, ledgerLinesOf(system, 0).single().height, 1e-9)
    }

    // ── 3. 横向：中心 = event_x，宽 1.2 space ──────────────────────────────

    @Test
    fun ledger_line_centers_are_the_event_x_and_wider_than_the_notehead() {
        val layout = buildLayout(scoreOfPitches(midi = listOf(60, 57, 55)))
        val system = layout.system(0)

        for (eventIndex in 0 until 3) {
            val eventX = layout.eventX(eventIndex)
            for (ledger in ledgerLinesOf(system, eventIndex)) {
                assertEquals(eventX, ledger.x + ledger.width / 2.0, 1e-9, "加线中心必须 = event_x")
                assertEquals(rules.ledger_line_width_spaces * space, ledger.width, 1e-9)
            }
        }
        // 每侧出边必须够宽，否则「坐在加线上的音」会把线整条盖住（渲染层先线后符头）。
        val overhang = (rules.ledger_line_width_spaces - rules.notehead_width_spaces) / 2.0
        assertTrue(
            overhang >= LayoutRules.MIN_LEDGER_OVERHANG_SPACES - 1e-9,
            "加线每侧出边只有 $overhang space：符头会盖住整条线（实锤见 LayoutRules 的 KDoc）",
        )
    }

    // ── 4. 同一列共享的加线只画一次 ────────────────────────────────────────

    @Test
    fun ledger_lines_shared_by_a_chord_are_emitted_once() {
        // 同一 onset 的 A3（要 −2、−4 两条）与 C4（要 −2 一条）：−2 那条只能画一次。
        val measures = listOf(
            monophonicMeasure(
                0,
                event("chordA3", 0, onset = 0, midi = 57, chordId = "c1", stringId = 5, fret = 0),
                event("chordC4", 0, onset = 0, midi = 60, chordId = "c1", stringId = 3, fret = 5),
            ),
        )
        val layout = buildLayout(scoreOf(measures))
        val ledger = layout.system(0).glyphs.filter { it.kind == "ledger_line" }

        assertEquals(2, ledger.size, "两条线位 → 两条字形，不是三条")
        val staffBottom = staffLineYs(layout.system(0)).last()
        assertEquals(
            listOf(staffBottom + 1.0 * space, staffBottom + 2.0 * space),
            ledger.map { centerY(it) },
        )
    }

    // ── 5. 第 1 级：不可移动，其它标记让路 ────────────────────────────────

    @Test
    fun ledger_lines_are_level_one_and_markers_give_way() {
        // 同一列：6 弦的 G3（谱表外，要 2 条加线）+ 1 弦的 C5（左手 1 指）。
        // 1 弦的圈号默认落在「弦线上方 1.25 space」——正是低音区加线所在的位置，
        // 所以这是「加线/符头 vs 标记」必然冲突的一列。
        val measures = listOf(
            monophonicMeasure(
                0,
                event("low", 0, onset = 0, midi = 55, chordId = "c1", stringId = 6, fret = 3, leftFinger = 4),
                event("high", 0, onset = 0, midi = 72, chordId = "c1", stringId = 1, fret = 8, leftFinger = 1),
            ),
        )
        val layout = buildLayout(scoreOf(measures))
        val system = layout.system(0)
        val staffBottom = staffLineYs(system).last()

        // 5.1 加线是第 1 级：y 逐位等于网格位置，避让一次都没动它。
        val ledger = system.glyphs.filter { it.kind == "ledger_line" }
        assertEquals(2, ledger.size)
        assertEquals(
            listOf(staffBottom + 1.0 * space, staffBottom + 2.0 * space),
            ledger.map { centerY(it) },
        )
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("ledger_line"))
        assertFalse(VerticalPriority.NOTEHEAD_AND_STAFF.movable)
        assertTrue(VerticalPriority.blocksMarkers("ledger_line"), "加线必须是标记的障碍")

        // 5.2 标记给路：没有任何标记与加线/符头相交。
        val obstacles = system.glyphs.filter {
            it.kind == "ledger_line" || it.kind == "notehead" || it.kind == "rest"
        }
        val markers = system.glyphs.filter {
            it.kind == "fret_number" || it.kind == "left_finger" || it.kind == "right_finger"
        }
        assertTrue(markers.isNotEmpty())
        for (marker in markers) {
            for (obstacle in obstacles) {
                assertFalse(
                    intersects2D(marker, obstacle),
                    "标记压住了第 1 级字形：${describe(marker)} vs ${describe(obstacle)}",
                )
            }
        }

        // 5.3 L-D8：ABOVE_TAB 被 G3 的两条加线 + 符头占去下半截，引擎按路线 §7.4
        //     「拉开两谱表之间的距离」自动把本行的 staff↔tab gap 加高，两个圈号都放得下
        //     并上下叠放；没有标记压到加线上，也没有丢圈号。
        val leftFingers = markers.filter { it.kind == "left_finger" }
        assertEquals(2, leftFingers.size, "两个音的圈号都在（gap 自动加高后放得下）")
        assertEquals(0, layout.avoidance.dropped_count, "自适应加高后不该丢标记")
        assertEquals(2, markers.count { it.kind == "fret_number" }, "品位数字不受影响")
        val expandedGap = stringLineY(system, 1) - staffBottom
        assertTrue(
            expandedGap > LayoutRules().staff_to_tab_gap_spaces * space + 1e-9,
            "低音 G3 + 左手圈号必须把 staff↔tab gap 从默认 4 space 加高，实际 $expandedGap",
        )
    }

    @Test
    fun low_bass_note_keeps_its_own_markers_on_the_string_line() {
        // 低音区的**本列标记**（6 弦的品位数字）不受加线影响：它在下方的六线谱里，
        // 两者纵向差 10 space。这条是「加线不许把正常 TAB 读法挤坏」的回归闸门。
        // L-D8 后左手圈号被统一推到 ABOVE_TAB；G3 的两条加线 + 符头占住下半截，
        // 引擎按路线 §7.4 自动加高本行 gap 把圈号放进去（不丢标记）。
        val measures = listOf(
            monophonicMeasure(
                0,
                event("g3", 0, onset = 0, midi = 55, stringId = 6, fret = 3, leftFinger = 4),
            ),
        )
        val layout = buildLayout(scoreOf(measures))
        val system = layout.system(0)
        val fret = system.glyphs.single { it.kind == "fret_number" }
        val sixthString = stringLineY(system, 6)
        assertEquals(sixthString, centerY(fret), 1e-9, "品位数字仍居中在自己的弦线上")
        assertEquals(0, layout.avoidance.dropped_count, "自适应加高后圈号放得下，不该丢")
        assertTrue(system.glyphs.any { it.kind == "left_finger" }, "G3 的左手圈号仍在 ABOVE_TAB")
    }

    // ── 6. 休止符没有加线 ──────────────────────────────────────────────────

    @Test
    fun rests_never_produce_ledger_lines() {
        val measures = listOf(
            monophonicMeasure(0, event("r0", 0, onset = 0, midi = 60, rest = true)),
        )
        val layout = buildLayout(scoreOf(measures))
        assertTrue(layout.system(0).glyphs.none { it.kind == "ledger_line" })
    }

    // ── 夹具与小工具 ───────────────────────────────────────────────────────

    /** 一个 4/4 小节，按顺序排 [midi] 这些音（每个音占一个四分音符）。 */
    private fun scoreOfPitches(midi: List<Int>): Score {
        val events = midi.mapIndexed { index, pitch ->
            event(
                "e$index",
                0,
                onset = index * QUARTER,
                midi = pitch,
                stringId = 2,
                fret = index,
            )
        }
        return scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray())))
    }

    private fun ledgerLinesOf(system: SystemLayout, eventIndex: Int): List<Glyph> =
        system.glyphs.filter { it.kind == "ledger_line" && it.event_linear_index == eventIndex }

    private fun centerY(glyph: Glyph): Double = glyph.y + glyph.height / 2.0

    private fun staffLineYs(system: SystemLayout): List<Double> =
        system.glyphs.filter { it.kind == "staff_line" }.map { centerY(it) }.sorted()

    private fun stringLineY(system: SystemLayout, stringId: Int): Double =
        centerY(system.glyphs.filter { it.kind == "string_line" }[stringId - 1])

    private fun intersects2D(a: Glyph, b: Glyph): Boolean =
        a.x < b.x + b.width && b.x < a.x + a.width &&
            a.y < b.y + b.height && b.y < a.y + a.height

    private fun describe(glyph: Glyph): String =
        "${glyph.kind}(${glyph.text}) x=${glyph.x} y=${glyph.y} w=${glyph.width} h=${glyph.height}"

}
