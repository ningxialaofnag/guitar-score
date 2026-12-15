package com.guitarscore.core.layout

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Score
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 把位号（路线 §7.3 / L-D9）与物理把位口径（ADR-031、ADR-045）。
 *
 * 夹具直接用 [NoteSpec] 指定每个音的 `(position, fret, leftFinger)`；
 * `position` 只走 `FingeringResult`（指法是唯一权威来源），`Event` 上不再重复写把位。
 */
class PositionLabelTest {

    private data class NoteSpec(
        val position: Int,
        val fret: Int,
        val leftFinger: Int?,
        val midi: Int = 64,
        val stringId: Int = 2,
        /** 小节内 onset（tick）；null = 四分音符网格（每音 1 拍）。 */
        val onset: Long? = null,
    )

    private fun open(position: Int = 0): NoteSpec =
        NoteSpec(position = position, fret = 0, leftFinger = null, midi = 40, stringId = 6)

    private fun fretted(
        position: Int,
        finger: Int = 1,
        midi: Int = 64,
        onset: Long? = null,
    ): NoteSpec = NoteSpec(
        position = position,
        fret = position + finger - 1,
        leftFinger = finger,
        midi = midi,
        onset = onset,
    )

    private fun specScore(measuresSpec: List<List<NoteSpec>>): Pair<Score, FingeringResult> {
        val measures = ArrayList<Measure>(measuresSpec.size)
        val assignments = ArrayList<com.guitarscore.contract.FingeringAssignment>()
        var linear = 0
        measuresSpec.forEachIndexed { measureIndex, specs ->
            val events = specs.mapIndexed { eventIndex, spec ->
                val noteId = "m${measureIndex}e$eventIndex"
                assignments.add(
                    fingeringAssignment(
                        noteId = noteId,
                        linearIndex = linear++,
                        stringId = spec.stringId,
                        fret = spec.fret,
                        leftFinger = spec.leftFinger,
                        rightFinger = if (eventIndex % 4 == 0) "p" else "i",
                        position = spec.position,
                    ),
                )
                event(
                    noteId = noteId,
                    measureIndex = measureIndex,
                    onset = spec.onset ?: (eventIndex * QUARTER),
                    midi = spec.midi,
                    stringId = spec.stringId,
                    fret = spec.fret,
                    leftFinger = spec.leftFinger,
                )
            }
            measures.add(monophonicMeasure(measureIndex, *events.toTypedArray()))
        }
        val score = scoreOf(measures)
        return score to fingeringWithAssignments(score.score_revision, assignments)
    }

    private fun labels(layout: ScoreLayoutResult): List<Glyph> =
        layout.pages.flatMap { page -> page.systems }.flatMap { system -> system.glyphs }
            .filter { it.kind == "position" }

    // ── 罗马数字与物理把位 ────────────────────────────────────────────────

    @Test
    fun roman_numerals_are_uppercase_for_positions_one_to_nineteen() {
        assertEquals("I", PositionLabelPolicy.roman(1))
        assertEquals("IV", PositionLabelPolicy.roman(4))
        assertEquals("V", PositionLabelPolicy.roman(5))
        assertEquals("IX", PositionLabelPolicy.roman(9))
        assertEquals("XII", PositionLabelPolicy.roman(12))
        assertEquals("XVIII", PositionLabelPolicy.roman(18))
        assertEquals("XIX", PositionLabelPolicy.roman(19))
        // 0（开放把位不单独存在）、越界、缺失都没有罗马数字。
        assertEquals(null, PositionLabelPolicy.roman(0))
        assertEquals(null, PositionLabelPolicy.roman(20))
        assertEquals(null, PositionLabelPolicy.roman(null))
        for (position in 1..19) {
            val roman = PositionLabelPolicy.roman(position)!!
            assertTrue(roman.all { it in 'A'..'Z' }, "$position → $roman 必须是大写字母")
        }
        assertEquals(1, physicalPosition(0))
        assertEquals(1, physicalPosition(1))
        assertEquals(2, physicalPosition(2))
        assertEquals(19, physicalPosition(19))
    }

    // ── 只在换把处标 ──────────────────────────────────────────────────────

    @Test
    fun labels_appear_at_score_start_and_at_every_position_change() {
        val (score, fingering) = specScore(
            listOf(
                listOf(
                    fretted(1),
                    fretted(1, finger = 2),
                    fretted(3),
                    fretted(3, finger = 2),
                ),
            ),
        )
        val layout = buildLayout(score, fingering = fingering)
        val positionLabels = labels(layout)

        assertEquals(listOf("I", "III"), positionLabels.map { it.text })
        // 每列中心 = event_x（F-04），挂钩在第一个事件簇上。
        assertEquals(layout.eventX(0), positionLabels[0].x + positionLabels[0].width / 2.0, 1e-9)
        assertEquals(layout.eventX(2), positionLabels[1].x + positionLabels[1].width / 2.0, 1e-9)
        assertEquals(0, positionLabels[0].event_linear_index)
        assertEquals(2, positionLabels[1].event_linear_index)
    }

    @Test
    fun zero_and_one_are_the_same_physical_position_and_never_relabel() {
        // 物理把位 I 不变：position 0/1 的来回移动不产生新把位号（ADR-031）。
        val (score, fingering) = specScore(
            listOf(
                listOf(
                    NoteSpec(position = 0, fret = 1, leftFinger = 2),
                    NoteSpec(position = 1, fret = 1, leftFinger = 1),
                    NoteSpec(position = 0, fret = 2, leftFinger = 3),
                    NoteSpec(position = 1, fret = 2, leftFinger = 2),
                ),
            ),
        )
        val layout = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.PERFORMANCE)
        assertEquals(listOf("I"), labels(layout).map { it.text }, "0↔1 不算换把，只标一次 I")

        // 物理把位统一后，position=0 的手型（② 按 1 品、③ 按 2 品）在「I」下不是自然落点，
        // PERFORMANCE 必须补标品位；position=1 的自然落点照旧不标。
        val frets = layout.pages.flatMap { it.systems }.flatMap { it.glyphs }
            .filter { it.kind == "fret_number" }.map { it.text }
        assertEquals(listOf("1", "2"), frets)
    }

    @Test
    fun all_open_columns_are_not_positions_and_do_not_break_the_shift_state() {
        // 把位 5 → 全空弦（两列）→ 把位 3：空弦列不改变状态，3 仍是相对 5 的换把。
        val (score, fingering) = specScore(
            listOf(
                listOf(
                    fretted(5),
                    open(),
                    open(),
                    fretted(3, midi = 60),
                ),
            ),
        )
        val layout = buildLayout(score, fingering = fingering)
        val positionLabels = labels(layout)
        assertEquals(listOf("V", "III"), positionLabels.map { it.text })
        assertEquals(listOf(0, 3), positionLabels.map { it.event_linear_index })

        // 对照：若空弦列被误当成把位 0/1，会在第 2 列多出「I」并让后续变成两次换把。
        val anchoredAtOpen = positionLabels.filter { it.event_linear_index in 1..2 }
        assertTrue(anchoredAtOpen.isEmpty(), "空弦列上不得出现把位号")
    }

    @Test
    fun no_position_labels_without_fingering() {
        val score = simpleScore(2)
        val layout = buildLayout(score)
        assertTrue(labels(layout).isEmpty(), "没有指法结果就无从推导把位，不标错位置")
    }

    // ── 跨 system：同一把位不重复，换把才标 ──────────────────────────────

    @Test
    fun position_change_across_a_system_break_labels_the_first_column_of_the_next_line() {
        val (score, fingering) = specScore(
            listOf(
                listOf(fretted(1), fretted(1), fretted(1), fretted(1)),
                listOf(fretted(3), fretted(3), fretted(3), fretted(3)),
            ),
        )
        val layout = buildLayout(score, fingering = fingering, viewport = portraitViewport(width = 194.0))
        assertEquals(2, layout.system_count, "窄视口下按小节线断成两行")
        assertEquals(listOf("I"), labelsPerSystem(layout, 0).map { it.text })
        val second = labelsPerSystem(layout, 1)
        assertEquals(listOf("III"), second.map { it.text }, "第二行首列把位不同 → 标 III")

        val firstEventOfSecond = layout.system(1).linear_index_span.from
        assertEquals(
            layout.eventX(firstEventOfSecond),
            second[0].x + second[0].width / 2.0,
            1e-9,
            "换把号中心 = 该行首列的 event_x",
        )
    }

    @Test
    fun same_position_across_a_system_break_is_not_relabelled() {
        val (score, fingering) = specScore(
            listOf(
                listOf(fretted(2), fretted(2), fretted(2), fretted(2)),
                listOf(fretted(2), fretted(2), fretted(2), fretted(2)),
            ),
        )
        val layout = buildLayout(score, fingering = fingering, viewport = portraitViewport(width = 194.0))
        assertEquals(2, layout.system_count)
        assertEquals(listOf("II"), labelsPerSystem(layout, 0).map { it.text })
        assertTrue(labelsPerSystem(layout, 1).isEmpty(), "同一把位不在下一行行首重复标")
    }

    // ── 字形集合与几何 ────────────────────────────────────────────────────

    @Test
    fun full_performance_and_minimal_show_position_none_hides_it() {
        val (score, fingering) = specScore(
            listOf(listOf(fretted(1), fretted(3), fretted(3), fretted(5))),
        )
        for (level in listOf(
            AnnotationLevel.FULL,
            AnnotationLevel.PERFORMANCE,
            AnnotationLevel.MINIMAL,
        )) {
            val texts = labels(buildLayout(score, fingering = fingering, annotation = level)).map { it.text }
            assertEquals(listOf("I", "III", "V"), texts, "$level 都保留换把处把位号")
        }
        val none = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.NONE)
        assertTrue(labels(none).isEmpty(), "NONE 纯谱不标把位号")
        // 四档仍然不改变坐标/分页。
        val full = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.FULL)
        val noneSystems = none.pages.flatMap { it.systems }
        val fullSystems = full.pages.flatMap { it.systems }
        assertEquals(fullSystems.size, noneSystems.size)
        for ((a, b) in fullSystems.zip(noneSystems)) {
            assertEquals(a.event_x, b.event_x)
            assertEquals(a.y_top, b.y_top)
            assertEquals(a.y_bottom, b.y_bottom)
        }
    }

    @Test
    fun position_label_sits_above_a_high_note_in_its_own_column_and_above_the_staff() {
        // 第 2 列是记谱 E6（符头中心已在谱表上方 3 space）；换把号「XVIII」正好落在这一列，
        // 必须整体抬到该符头之上，而不是贴着五线谱首线画。
        val (score, fingering) = specScore(
            listOf(
                listOf(
                    fretted(1, midi = 64),
                    fretted(18, finger = 2, midi = 88),
                    fretted(18, finger = 2, midi = 88),
                    fretted(18, finger = 2, midi = 88),
                ),
            ),
        )
        val layout = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.PERFORMANCE)
        val system = layout.system(0)
        val staffTop = system.y_top
        val positionLabels = system.glyphs.filter { it.kind == "position" }
        assertEquals(listOf("I", "XVIII"), positionLabels.map { it.text })

        val highNotehead = system.glyphs.single {
            it.kind == "notehead" && it.event_linear_index == 1
        }
        val highLabel = positionLabels[1]
        assertTrue(
            highNotehead.y < staffTop,
            "前提：E6 符头本身就在谱表首线上方（${highNotehead.y} vs $staffTop）",
        )
        assertTrue(
            highLabel.y + highLabel.height <= highNotehead.y - 0.3 * LayoutRules().space_px,
            "把位号必须整体抬到高音符头之上：label bottom=${highLabel.y + highLabel.height} notehead top=${highNotehead.y}",
        )
        // 普通列的标签也在五线谱首线之上。
        val firstLabel = positionLabels[0]
        assertTrue(firstLabel.y + firstLabel.height < staffTop)
    }

    @Test
    fun two_wide_adjacent_labels_are_stacked_instead_of_overlapping() {
        // 相邻两列都是三十二分音符：间距 = 2.0 + 1.6×√0.125 ≈ 2.566 space。
        // VIII（4 字符，半宽 1.24 space）与 XVIII（5 字符，半宽 1.55 space）半宽和
        // 2.79 space > 2.566，横向真的重叠，必须纵向错开。
        val (score, fingering) = specScore(
            listOf(
                listOf(
                    fretted(8, onset = 0),
                    fretted(18, finger = 2, onset = 60),
                    fretted(18, finger = 2, onset = 120),
                    fretted(18, finger = 2, onset = 180),
                ),
            ),
        )
        val layout = buildLayout(score, fingering = fingering)
        val positionLabels = layout.system(0).glyphs.filter { it.kind == "position" }
        assertEquals(listOf("VIII", "XVIII"), positionLabels.map { it.text })
        val left = positionLabels[0]
        val right = positionLabels[1]
        assertTrue(
            left.x < right.x + right.width && right.x < left.x + left.width,
            "前提：两个标签横向确实重叠",
        )
        val verticalGap = left.y - (right.y + right.height)
        val rules = LayoutRules()
        assertTrue(
            verticalGap >= rules.position_label_gap_spaces * rules.space_px - 1e-9,
            "重叠的宽标签必须纵向错开，实际 gap=$verticalGap",
        )
    }

    @Test
    fun position_label_on_a_normal_column_sits_one_gap_and_one_text_height_above_the_staff() {
        val (score, fingering) = specScore(
            listOf(listOf(fretted(1), fretted(1), fretted(1), fretted(1))),
        )
        val rules = LayoutRules()
        val space = rules.space_px
        val layout = buildLayout(score, fingering = fingering)
        val system = layout.system(0)
        val label = system.glyphs.single { it.kind == "position" }
        assertEquals(rules.text_font_height_spaces * space, label.height, 1e-9)
        assertEquals(rules.text_char_width_spaces * space, label.width, 1e-9, "I 是 1 个字符")
        assertEquals(
            system.y_top - rules.position_label_gap_spaces * space,
            label.y + label.height,
            1e-9,
            "普通列的把位号底边 = 五线谱首线 − gap",
        )
        assertTrue(label.y + label.height < system.y_top)
    }

    @Test
    fun adding_position_labels_does_not_change_event_x_or_page_geometry() {
        val (score, fingering) = specScore(
            listOf(listOf(fretted(1), fretted(3), fretted(5), fretted(7))),
        )
        val full = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.FULL)
        val none = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.NONE)
        assertEquals(full.event_count, none.event_count)
        assertEquals(full.system_count, none.system_count)
        for (index in 0 until full.system_count) {
            assertEquals(full.system(index).event_x, none.system(index).event_x)
            assertEquals(full.system(index).y_top, none.system(index).y_top, 0.0)
            assertEquals(full.system(index).y_bottom, none.system(index).y_bottom, 0.0)
        }
        assertFalse(labels(full).isEmpty())
        assertTrue(labels(none).isEmpty())
    }

    @Test
    fun position_label_gap_is_rejected_when_negative() {
        val result = runCatching { LayoutRules(position_label_gap_spaces = -0.01) }
        assertTrue(result.isFailure, "负数空隙必须在构造规则时被拒绝")
    }

    @Test
    fun layout_id_changes_when_the_position_label_changes_the_glyphs() {
        val (score, fingering) = specScore(
            listOf(listOf(fretted(1), fretted(1), fretted(1), fretted(1))),
        )
        val withFingering = buildLayout(score, fingering = fingering)
        val withoutFingering = buildLayout(score)
        assertEquals("I", labels(withFingering).single().text)
        assertTrue(abs(withFingering.allGlyphCount() - withoutFingering.allGlyphCount()) > 0)
        assertFalse(withFingering.layout_id == withoutFingering.layout_id)
    }

    // ── 夹具工具 ──────────────────────────────────────────────────────────

    private fun labelsPerSystem(layout: ScoreLayoutResult, systemIndex: Int): List<Glyph> =
        layout.system(systemIndex).glyphs.filter { it.kind == "position" }

    private fun ScoreLayoutResult.allGlyphCount(): Int =
        pages.flatMap { page -> page.systems }.sumOf { it.glyphs.size }
}
