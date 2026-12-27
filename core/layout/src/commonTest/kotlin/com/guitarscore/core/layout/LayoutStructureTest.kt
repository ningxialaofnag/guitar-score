package com.guitarscore.core.layout

import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.InvalidateReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 结构断言：覆盖完整、坐标升序、越界、失效标记、过期输入、空指法、空谱、确定性、
 * 两端对齐、glyph 结构。这些是 T-0207 的「结构正确」验收面。
 */
class LayoutStructureTest {

    // ── 覆盖完整：system 只切一次、不重叠、不遗漏 ──────────────────────────

    @Test
    fun systems_cover_all_measures_and_events_exactly_once() {
        val score = simpleScore(60)
        val layout = buildLayout(score)

        assertEquals(240, layout.event_count, "60 小节 × 4 个四分音符")
        assertTrue(layout.system_count > 1)

        var nextMeasure = 0
        var nextLinear = 0
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            assertEquals(index, system.system_index)
            assertEquals(nextMeasure, system.measure_span.from, "system $index 的起始小节必须接上一行")
            assertTrue(
                system.measure_span.to >= system.measure_span.from,
                "system $index 的小节区间必须非空",
            )
            nextMeasure = system.measure_span.to + 1

            assertEquals(nextLinear, system.linear_index_span.from, "system $index 的线性区间必须接上一行")
            assertEquals(
                system.linear_index_span.to - system.linear_index_span.from + 1,
                system.event_x.size,
                "event_x.size 必须等于线性区间长度",
            )
            nextLinear = system.linear_index_span.to + 1

            // 契约：event_x 非降序（同一时刻的和弦音允许相等）。
            for (offset in 1 until system.event_x.size) {
                assertTrue(
                    system.event_x[offset] >= system.event_x[offset - 1],
                    "system $index 的 event_x 必须非降序",
                )
            }
            // 本谱面是单声部、无和弦，因此必须严格升序。
            for (offset in 1 until system.event_x.size) {
                assertTrue(
                    system.event_x[offset] > system.event_x[offset - 1],
                    "单声部谱面的 event_x 必须严格升序",
                )
            }
        }

        assertEquals(score.measures.size, nextMeasure, "measure_span 必须覆盖全部小节")
        assertEquals(layout.event_count, nextLinear, "linear_index_span 必须覆盖全部事件")

        // 每个 system 恰好出现在一个 page 里。
        assertEquals(layout.system_count, layout.pages.sumOf { it.systems.size })
        assertEquals(0, layout.pages.first().page_index)
    }

    @Test
    fun empty_measures_between_sounding_ones_are_still_covered() {
        // 小节 1 没有任何事件：它必须被某个 system 的 measure_span 包含，否则契约不成立。
        val measures = listOf(
            monophonicMeasure(0, event("m0e0", 0, onset = 0, stringId = 2, fret = 1)),
            measureOf(1, listOf(emptyList())),
            monophonicMeasure(2, event("m2e0", 2, onset = 0, stringId = 2, fret = 2)),
            monophonicMeasure(3, event("m3e0", 3, onset = 0, stringId = 2, fret = 3)),
        )
        val layout = buildLayout(scoreOf(measures))

        val covered = layout.pages.flatMap { it.systems }.map { it.measure_span }
        assertEquals(0, covered.first().from)
        assertEquals(3, covered.last().to)
        var cursor = 0
        for (span in covered) {
            assertEquals(cursor, span.from)
            cursor = span.to + 1
        }
        assertEquals(4, cursor)
    }

    @Test
    fun pages_do_not_overlap_vertically_and_stay_inside_the_page() {
        val score = simpleScore(60)
        val layout = buildLayout(score)
        val rules = LayoutRules()

        for (page in layout.pages) {
            var previousBottom = Double.NEGATIVE_INFINITY
            for (system in page.systems) {
                assertEquals(page.page_index, system.page_index)
                assertTrue(
                    system.y_top > previousBottom,
                    "同一页内 system 不能纵向重叠：y_top=${system.y_top} previousBottom=$previousBottom",
                )
                assertTrue(system.y_bottom > system.y_top)
                assertTrue(
                    system.y_bottom <= IPAD13_PORTRAIT_HEIGHT,
                    "system 不能画到页面外：y_bottom=${system.y_bottom}",
                )
                val staffBottom = system.glyphs
                    .filter { it.kind == "staff_line" }
                    .maxOf { it.y + it.height / 2.0 }
                val tabTop = system.glyphs
                    .filter { it.kind == "string_line" }
                    .minOf { it.y + it.height / 2.0 }
                val actualGapSpaces = (tabTop - staffBottom) / rules.space_px
                val expectedHeight = (
                    rules.staff_height_spaces + actualGapSpaces + rules.tab_height_spaces
                    ) * rules.space_px
                assertEquals(
                    expectedHeight,
                    system.y_bottom - system.y_top,
                    1e-9,
                    "y_bottom - y_top 必须等于内容高（五线谱 + 本行实际间隙 + 六线谱）",
                )
                previousBottom = system.y_bottom
            }
        }
    }

    // ── 边界与唯一入口 ─────────────────────────────────────────────────────

    @Test
    fun event_x_and_system_are_bounds_checked() {
        val layout = buildLayout(simpleScore(4))

        assertFailsWith<IndexOutOfBoundsException> { layout.eventX(-1) }
        assertFailsWith<IndexOutOfBoundsException> { layout.eventX(layout.event_count) }
        assertFailsWith<IndexOutOfBoundsException> { layout.system(-1) }
        assertFailsWith<IndexOutOfBoundsException> { layout.system(layout.system_count) }
    }

    @Test
    fun empty_score_yields_one_empty_page_and_no_systems() {
        val layout = buildLayout(scoreOf(emptyList()))

        assertEquals(0, layout.event_count)
        assertEquals(0, layout.system_count)
        assertEquals(1, layout.pages.size, "schema 要求 pages.minItems = 1")
        assertTrue(layout.pages.single().systems.isEmpty())
        assertFailsWith<IndexOutOfBoundsException> { layout.eventX(0) }
        assertFailsWith<IndexOutOfBoundsException> { layout.system(0) }
    }

    // ── 失效标记 ───────────────────────────────────────────────────────────

    @Test
    fun invalidate_marks_reason_idempotently_without_rebuild() {
        val layout = buildLayout(simpleScore(4))
        assertTrue(layout.is_valid)
        assertTrue(layout.invalidation_reasons.isEmpty())

        val before = layout.eventX(0)
        layout.invalidate(InvalidateReason.ZOOM)
        assertFalse(layout.is_valid)
        assertEquals(setOf(InvalidateReason.ZOOM), layout.invalidation_reasons)

        // 幂等：同一原因再来一次不改变集合。
        layout.invalidate(InvalidateReason.ZOOM)
        assertEquals(setOf(InvalidateReason.ZOOM), layout.invalidation_reasons)

        // 不同原因累加。
        layout.invalidate(InvalidateReason.EDIT)
        assertEquals(
            setOf(InvalidateReason.ZOOM, InvalidateReason.EDIT),
            layout.invalidation_reasons,
        )

        // 只置标记，不重建：旧坐标仍可读、逐位不变。
        layout.invalidate(InvalidateReason.RULES)
        assertEquals(before, layout.eventX(0), "invalidate 不得改变旧坐标（浮点精确位）")
        assertEquals(3, layout.invalidation_reasons.size)
    }

    // ── 前置条件与缺指法 ───────────────────────────────────────────────────

    @Test
    fun stale_fingering_and_bad_viewport_are_rejected() {
        val score = simpleScore(4)

        assertFailsWith<ContractPreconditionException>("指法版本与乐谱版本不一致必须拒绝") {
            buildLayout(score, fingering = emptyFingering(TEST_SCORE_REVISION + 1))
        }
        assertFailsWith<ContractPreconditionException>("宽度为 0 必须拒绝") {
            buildLayout(score, viewport = portraitViewport(width = 0.0))
        }
        assertFailsWith<ContractPreconditionException>("高度为负必须拒绝") {
            buildLayout(score, viewport = portraitViewport(height = -1.0))
        }
    }

    @Test
    fun empty_fingering_still_produces_a_skeleton() {
        // 契约：「指法未就绪时用空指法也要出谱骨架，不得拒绝」。
        val score = simpleScore(8)
        val layout = buildLayout(score, fingering = emptyFingering(score.score_revision))

        assertEquals(32, layout.event_count)
        assertTrue(layout.system_count >= 1)
        // 空指法时退回 Event 上已选定的字段，因此六线谱仍有品位数字。
        val fretGlyphs = layout.pages.flatMap { it.systems }.flatMap { it.glyphs }
            .filter { it.kind == "fret_number" }
        assertEquals(32, fretGlyphs.size)
    }

    @Test
    fun fingering_result_is_authoritative_over_event_fields() {
        // Event 上写的是 2 弦 0 品，指法结果写 6 弦 12 品：排版必须听指法结果。
        val score = simpleScore(1)
        val assignment = fingeringAssignment(
            noteId = "m0e0",
            linearIndex = 0,
            stringId = 6,
            fret = 12,
            leftFinger = null,
            rightFinger = null,
        )
        val layout = buildLayout(
            score,
            fingering = fingeringWithSingleAssignment(score.score_revision, assignment),
        )
        val system = layout.system(0)
        val fretGlyph = system.glyphs.first {
            it.kind == "fret_number" && it.event_linear_index == 0
        }
        assertEquals("12", fretGlyph.text)

        // 6 弦在最下面一条弦线上：glyph 的纵向中心必须落在那条线上。
        val rules = LayoutRules()
        val sixthStringLineY = system.glyphs
            .filter { it.kind == "string_line" }
            .map { it.y + it.height / 2.0 }
            .max()
        assertEquals(sixthStringLineY, fretGlyph.y + fretGlyph.height / 2.0, 1e-9)
        assertNotNull(system.glyphs.firstOrNull { it.kind == "notehead" })
        assertEquals(1.0, rules.tab_string_spacing_spaces, 1e-9)
    }

    // ── 幂等：同输入逐字段相等（不是「差不多」） ───────────────────────────

    @Test
    fun build_is_bitwise_idempotent() {
        val score = simpleScore(60)
        val first = buildLayout(score)
        val second = buildLayout(score)

        assertEquals(first.layout_id, second.layout_id, "layout_id 必须可复现")
        assertEquals(first.event_count, second.event_count)
        assertEquals(first.system_count, second.system_count)
        for (index in 0 until first.system_count) {
            val a = first.system(index)
            val b = second.system(index)
            assertEquals(a.measure_span, b.measure_span)
            assertEquals(a.linear_index_span, b.linear_index_span)
            assertEquals(a.y_top.toBits(), b.y_top.toBits(), "y_top 必须逐位相等")
            assertEquals(a.y_bottom.toBits(), b.y_bottom.toBits(), "y_bottom 必须逐位相等")
            // List<Double> 的 equals 就是逐位比较：这就是 0.5 px 之外的强断言。
            assertEquals(a.event_x, b.event_x, "event_x 必须逐位相等")
            assertEquals(a.glyphs, b.glyphs, "glyphs 必须逐字段相等")
        }
        assertEquals(first.pages, second.pages)
    }

    // ── 两端对齐 ───────────────────────────────────────────────────────────

    @Test
    fun every_system_except_the_last_is_justified_to_both_margins() {
        val rules = LayoutRules()
        val layout = buildLayout(simpleScore(60))
        // 左边界是「谱线起点 + 谱号占位」——T-0303 起首列必须让过谱号，不再贴页面左边距。
        // L-D6j：曲首第一行还要让过 4/4 拍号（谱号间隙 0.5 + 数字宽 1.8）；后续行不
        // 重复拍号（简单谱面也没有调号），仍回到谱号缩进 4.3。
        val right = IPAD13_PORTRAIT_WIDTH - rules.page_margin_px
        val firstSystemExtra = rules.signature_gap_after_clef_spaces +
            rules.time_signature_digit_width_spaces
        for (index in 0 until layout.system_count - 1) {
            val system = layout.system(index)
            val left = rules.page_margin_px + (
                rules.system_indent_spaces + if (index == 0) firstSystemExtra else 0.0
                ) * rules.space_px
            assertEquals(left, system.event_x.first(), 1e-9, "system $index 的谱线起点必须贴页面左边距")
            assertEquals(right, system.event_x.last(), 1e-9, "system $index 必须贴右边界")
        }

        // 谱线仍然从页面左边距画起（谱号画在谱线之上、首列之前）——首列只在音符那一侧内缩。
        for (index in 0 until layout.system_count) {
            val staffLine = layout.system(index).glyphs.first { it.kind == "staff_line" }
            assertEquals(rules.page_margin_px, staffLine.x, 1e-9, "谱线起点不该跟着首列一起右移")
        }

        // 最后一个 system 允许不拉满（契约明确允许）。
        val last = layout.system(layout.system_count - 1)
        assertTrue(
            last.event_x.last() < right - 1.0,
            "最后一个 system 不拉满：last=${last.event_x.last()} right=$right",
        )
    }

    // ── glyph 结构 ─────────────────────────────────────────────────────────

    @Test
    fun first_column_starts_after_the_clef_placeholder() {
        // T-0303 (a)：旧实现里首列中心 = 谱线起点，符头左半挂在谱线外、右半压着谱号
        // （`docs/handoff/renderer.md` §6.7a 实测重叠 0.44 space）。现在首列中心 = 谱线起点
        // + system_indent（谱号左边距 + 谱号占位宽 + 到首列的间距）。
        val rules = LayoutRules()
        val space = rules.space_px
        assertEquals(4.3, rules.system_indent_spaces, 1e-9, "0.3 + 2.8 + 1.2")
        // 占位盒必须装得下 Bravura 的 G 谱号墨迹（2.68 space，renderer.md §6.8）。
        assertTrue(
            rules.clef_width_spaces >= 2.68,
            "谱号占位宽 ${rules.clef_width_spaces} 装不下 2.68 space 的墨迹",
        )

        val layout = buildLayout(simpleScore(60))
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            val clef = system.glyphs.single { it.kind == "clef" }
            val firstHead = system.glyphs.first { it.kind == "notehead" }

            // L-D6j：第一行行首还有 4/4 拍号（谱号间隙 0.5 + 数字宽 1.8）。
            val expectedLeft = rules.page_margin_px + (
                rules.system_indent_spaces +
                    if (index == 0) rules.signature_gap_after_clef_spaces + rules.time_signature_digit_width_spaces else 0.0
                ) * space
            assertEquals(
                expectedLeft,
                system.event_x.first(),
                1e-9,
                "system $index 的首列必须让过谱号与行首签名",
            )
            assertTrue(
                firstHead.x >= clef.x + clef.width - 1e-9,
                "system $index 的首列符头压在谱号上：符头左缘 ${firstHead.x} < 谱号右缘 ${clef.x + clef.width}",
            )
            // 谱号也仍在谱线起点之后（谱号画在谱线之上，不是画到页边距里）。
            assertEquals(rules.page_margin_px + rules.clef_inset_spaces * space, clef.x, 1e-9)
        }
    }

    @Test
    fun glyphs_encode_configured_tab_strings_and_five_line_staff() {
        val rules = LayoutRules()
        val layout = buildLayout(simpleScore(4))
        val system = layout.system(0)

        val staffLines = system.glyphs.filter { it.kind == "staff_line" }
        val stringLines = system.glyphs.filter { it.kind == "string_line" }
        assertEquals(5, staffLines.size, "五线谱恒为 5 条线")
        assertEquals(6, stringLines.size, "六线谱恒为 6 条线（F-06）")

        assertEquals(rules.space_px, staffLines[1].y - staffLines[0].y, 1e-9)
        val tabSpacing = stringLines[1].y - stringLines[0].y
        assertEquals(
            rules.tab_string_spacing_spaces * rules.space_px,
            tabSpacing,
            1e-9,
            "六线谱弦距必须等于配置值（用户 12-18 明确要求：和五线谱线距相等）",
        )
        assertEquals(
            staffLines[1].y - staffLines[0].y,
            tabSpacing,
            1e-9,
            "六线谱相邻两线的距离必须与五线谱相邻两线的距离相等（R76 用户原话）",
        )

        // glyph_id 在同一 system 内唯一；事件字形只能指向本行事件。
        val ids = system.glyphs.map { it.glyph_id }
        assertEquals(ids.size, ids.toSet().size, "glyph_id 必须唯一")
        val span = system.linear_index_span
        for (glyph in system.glyphs) {
            val linearIndex = glyph.event_linear_index ?: continue
            assertTrue(
                linearIndex in span.from..span.to,
                "glyph ${glyph.glyph_id} 的事件不在本 system 的线性区间内",
            )
        }

        // 4 小节 = 3 条列间小节线 + 1 条收尾小节线（首小节之前不画）。
        val barlines = system.glyphs.filter { it.kind == "barline" }
        assertEquals(4, barlines.size, "4 小节 = 3 条列间 + 1 条收尾")
    }

    @Test
    fun rests_get_their_own_glyph() {
        val measures = listOf(
            monophonicMeasure(
                0,
                event("m0e0", 0, onset = 0, midi = 64, stringId = 2, fret = 1),
                event("m0e1", 0, onset = 480, midi = 64, rest = true),
                event("m0e2", 0, onset = 960, midi = 67, stringId = 2, fret = 3),
            ),
        )
        val layout = buildLayout(scoreOf(measures))
        val kinds = layout.system(0).glyphs.map { it.kind }.toSet()
        assertTrue("rest" in kinds, "休止符必须有独立字形")
        assertTrue("notehead" in kinds)
    }

    @Test
    fun chord_notes_share_one_column_and_one_x() {
        val measures = listOf(
            monophonicMeasure(
                0,
                event("m0c0", 0, onset = 0, midi = 64, chordId = "c1", stringId = 3, fret = 5),
                event("m0c1", 0, onset = 0, midi = 67, chordId = "c1", stringId = 2, fret = 5),
                event("m0c2", 0, onset = 480, midi = 69, stringId = 1, fret = 0),
                event("m0c3", 0, onset = 960, midi = 71, stringId = 1, fret = 1),
            ),
        )
        val layout = buildLayout(scoreOf(measures))

        assertEquals(layout.eventX(0), layout.eventX(1), "同一时刻的和弦音必须共享同一个 x")
        assertTrue(layout.eventX(1) < layout.eventX(2))
        // 同一列两个事件的符头中心必须重合（glyph 左右各半宽）。
        val heads = layout.system(0).glyphs.filter { it.kind == "notehead" }
        assertEquals(4, heads.size)
        assertEquals(
            heads[0].x + heads[0].width / 2.0,
            heads[1].x + heads[1].width / 2.0,
            1e-9,
        )
    }

}
