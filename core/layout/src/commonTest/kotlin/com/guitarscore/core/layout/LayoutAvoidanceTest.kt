package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.SystemLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0301 纵向避让的验收面。
 *
 * 断言分七组，每组钉住一条规则（**不用「差不多」的容差**：坐标一律 1e-9，`event_x` 用
 * `List.equals` 逐位比较）：
 *
 * 1. 碰撞：必然冲突的列（品位数字 + 左手圈号 + 右手 pima 挤在同一列）避让后包围盒两两不相交；
 * 2. 优先级：高优先级（品位数字）锚点逐位不变，低优先级被推动；
 * 3. 方向约定：单弦正常列里「圈号在上、品位数字居中、pima 在下」；
 * 4. 同级：两个完全重合的品位数字里，后到者按「就近 + 偏上」错开恰好一个字高；
 * 5. 上限：极端拥挤时按优先级丢弃并记账，不抛异常、不越带；
 * 6. 幂等与 x 不变：同输入逐字段相等；`event_x` 与字形中心完全不受标记数量影响（F-04）；
 * 7. 七级优先级表：kind → rank / movable 写死，新增 kind 时这张表必须一起改。
 *
 * L-D8（AD-046）之后，圈号统一在六线谱上方（ABOVE_TAB）、pima 统一在六线谱下方
 * （BELOW_TAB）、品位数字在 TAB 区。三区容量**各自独立**：ABOVE_TAB 丢圈号不再连带
 * 丢 BELOW_TAB 的 pima；同一区的优先级不变式仍然成立（见 `sixStringWallScore`）。
 */
class LayoutAvoidanceTest {

    // ── 1. 碰撞：必然冲突的一列 ────────────────────────────────────────────

    @Test
    fun markers_in_one_crowded_column_do_not_overlap() {
        val layout = buildLayout(crowdedPairScore())
        val markers = markerGlyphs(layout)

        // 3 弦 + 4 弦，每音「品位数字 + 左手圈号 + 右手 pima」= 6 个标记。
        // L-D8：BELOW_TAB 区高只有下留白 2 space，放不下两行 pima（0.39 + 1.3 × 2 = 2.99）；
        // 两个圈号都落在 ABOVE_TAB 里并上下叠放。所以 5 个留下、第 2 个 pima 记账丢弃。
        assertEquals(5, markers.size, "两个圈号 + 两个品位数字 + 一个 pima")
        assertEquals(1, layout.avoidance.dropped_count)
        assertEquals(5, layout.avoidance.placed_count)
        val droppedPima = layout.avoidance.dropped_markers.single()
        assertEquals("right_finger", droppedPima.kind)
        assertEquals(AvoidanceDropReason.BAND_EXHAUSTED, droppedPima.reason)

        // 两两包围盒不相交：x 与 y 同时相交才算撞。
        for (a in markers.indices) {
            for (b in a + 1 until markers.size) {
                assertFalse(
                    intersects2D(markers[a], markers[b]),
                    "标记重叠：${describe(markers[a])} 与 ${describe(markers[b])}",
                )
            }
        }
    }

    @Test
    fun markers_stay_inside_the_system_band() {
        // 冲突再厉害，标记也不许跑出本行的纵向带：不进五线谱、不出下留白。
        val rules = LayoutRules()
        val layout = buildLayout(crowdedPairScore())
        val system = layout.system(0)
        val bandTop = system.y_top + rules.staff_height_spaces * rules.space_px +
            rules.staff_line_thickness_spaces * rules.space_px / 2.0
        val bandBottom = system.y_bottom + rules.system_padding_bottom_spaces * rules.space_px

        for (glyph in markerGlyphs(layout)) {
            assertTrue(glyph.y >= bandTop - 1e-9, "${describe(glyph)} 越过带上界：${glyph.y} < $bandTop")
            assertTrue(
                glyph.y + glyph.height <= bandBottom + 1e-9,
                "${describe(glyph)} 越过带下界：${glyph.y + glyph.height} > $bandBottom",
            )
        }
    }

    // ── 2. 优先级：高优先级不动，低优先级让路 ──────────────────────────────

    @Test
    fun fret_numbers_keep_their_anchor_while_fingers_are_pushed_away() {
        val rules = LayoutRules()
        val space = rules.space_px
        val textHeight = rules.text_font_height_spaces * space
        val layout = buildLayout(crowdedPairScore())
        val system = layout.system(0)
        val markers = markerGlyphs(system)

        // 品位数字是第 4 级、也是 TAB 区的最高级：位置必须逐位等于锚点（居中在弦线上）。
        for (stringId in listOf(3, 4)) {
            val lineY = stringLineY(system, stringId)
            val fret = markers.single { it.kind == "fret_number" && it.text == fretOf(stringId) }
            assertEquals(
                lineY - textHeight / 2.0,
                fret.y,
                1e-9,
                "$stringId 弦的品位数字必须留在弦线上（优先级 4 不许被推动）",
            )
            assertEquals(lineY, fret.y + fret.height / 2.0, 1e-9, "品位数字中心必须 = 弦线 y")
        }

        // L-D8：圈号统一在 ABOVE_TAB（第 1 条弦线之上，盒底 = 首线 − gap）；一列多个圈号
        // 依次向上叠，每个恰好一个字高。
        val gap = rules.tab_marker_gap_font_heights * textHeight
        val firstString = stringLineY(system, 1)
        val lefts = markers.filter { it.kind == "left_finger" }
        assertEquals(2, lefts.size, "两个左手圈号都在 ABOVE_TAB 内")
        assertEquals(firstString - gap - textHeight, lefts[0].y, 1e-9, "第一个圈号贴 ABOVE_TAB 的锚点")
        assertEquals(lefts[0].y - textHeight, lefts[1].y, 1e-9, "第二个圈号向上叠一个字高")
        assertTrue(lefts.all { it.y + it.height <= firstString - gap + 1e-9 }, "圈号不得低于 ABOVE_TAB 下沿")

        // 右手 pima 统一在 BELOW_TAB（第 6 条弦线之下，盒顶 = 末线 + gap）；下留白只够一行。
        val sixthString = stringLineY(system, 6)
        val rights = markers.filter { it.kind == "right_finger" }
        assertEquals(1, rights.size, "BELOW_TAB 只放得下一行 pima")
        assertEquals(sixthString + gap, rights.single().y, 1e-9, "pima 贴 BELOW_TAB 的锚点")
        assertTrue(rights.single().y >= sixthString + gap - 1e-9)

        // 被推动的是低优先级：本列最大位移来自第二个圈号（1 个字高），不会是品位数字。
        assertTrue(
            layout.avoidance.max_displacement_px > 0.0,
            "这列必然有碰撞，最大位移必须 > 0",
        )
        assertEquals(textHeight, layout.avoidance.max_displacement_px, 1e-9, "最大位移 = 第二个圈号错开一个字高")
    }

    // ── 3. 方向约定：圈号在上、品位数字居中、pima 在下 ─────────────────────

    @Test
    fun default_vertical_order_is_left_above_fret_above_right() {
        // 单弦、无和弦：三者仍然互相压着 0.05 space，避让后顺序必须保持「上—中—下」。
        val measures = listOf(
            monophonicMeasure(
                0,
                event("m0e0", 0, midi = 64, stringId = 2, fret = 3, leftFinger = 1, rightFinger = "i"),
            ),
        )
        val layout = buildLayout(scoreOf(measures))
        val markers = markerGlyphs(layout)
        assertEquals(3, markers.size)

        val left = markers.single { it.kind == "left_finger" }
        val fret = markers.single { it.kind == "fret_number" }
        val right = markers.single { it.kind == "right_finger" }
        assertTrue(left.y + left.height <= fret.y + 1e-9, "左手圈号必须在品位数字之上")
        assertTrue(fret.y + fret.height <= right.y + 1e-9, "右手 pima 必须在品位数字之下")
    }

    // ── 4. 同级之间：就近错开，顺序稳定 ───────────────────────────────────

    @Test
    fun identical_glyphs_in_one_column_offset_by_exactly_one_glyph_height() {
        // 两个声部同一时刻、同一根弦、同一个品位：两个品位数字盒完全重合（同级冲突）。
        val measures = listOf(
            measureOf(
                0,
                listOf(
                    listOf(event("v0", 0, voiceIndex = 0, onset = 0, midi = 64, stringId = 2, fret = 3)),
                    listOf(event("v1", 0, voiceIndex = 1, onset = 0, midi = 64, stringId = 2, fret = 3)),
                ),
            ),
        )
        val layout = buildLayout(scoreOf(measures))
        val frets = markerGlyphs(layout).filter { it.kind == "fret_number" }
        assertEquals(2, frets.size, "两个声部各一个品位数字，一个都不许丢")
        assertEquals(0, layout.avoidance.dropped_count)

        // 发射顺序（voice 0 在前）决定谁不动：先到者贴锚点，后到者按「就近 + 偏上」错开整一个字高。
        val first = frets[0]
        val second = frets[1]
        val stringY = stringLineY(layout.system(0), 2)
        assertEquals(stringY, first.y + first.height / 2.0, 1e-9, "先到者留在弦线上")
        assertEquals(first.y - first.height, second.y, 1e-9, "后到者向上错开整整一个盒高")
        assertFalse(intersects2D(first, second))

        // 同级同位移（上下都空）时方向写死为「偏上」，换一次 build 结果逐位相同。
        val again = buildLayout(scoreOf(measures))
        assertEquals(layout.system(0).glyphs, again.system(0).glyphs, "同级避让必须完全确定")
    }

    // ── 5. 上限：丢弃最低优先级并记账，不抛异常 ───────────────────────────

    @Test
    fun extreme_crowding_drops_lowest_priority_and_records_it() {
        // 六弦全响、每音都带圈号+pima：按指号去重后（1、2、3、4、1、2 → 4 个）
        // 共 6 个品位数字 + 4 个圈号 + 6 个 pima = 16 个标记。
        // L-D8：ABOVE_TAB 按需自动加高（6 个 original 指号去重后 = 4 行 + 低音符头），
        // 4 个圈号全部放得下；TAB 区 6 个品位数字居中；BELOW_TAB 下留白只放得下一行 pima，
        // 余下 5 个 pima 按优先级丢弃。
        val layout = buildLayout(sixStringWallScore())
        val report = layout.avoidance
        val kept = markerGlyphs(layout)
        val dropped = report.dropped_markers

        assertEquals(16, kept.size + dropped.size, "记账必须覆盖去重后的 16 个标记（没抛异常、没静默丢）")
        assertEquals(11, report.placed_count, "6 品位数字 + 4 个去重后的圈号 + 1 pima")
        assertEquals(5, report.dropped_count)
        assertEquals(6, kept.count { it.kind == "fret_number" }, "品位数字是核心信息，一个都不许丢")
        assertEquals(4, kept.count { it.kind == "left_finger" }, "4 个不同指号各画一个圈号（同一指号只画一次）")
        assertEquals(1, kept.count { it.kind == "right_finger" }, "BELOW_TAB 只放得下一行 pima")
        assertEquals(
            mapOf(VerticalPriority.RIGHT_FINGER to 5),
            report.dropped_by_priority,
            "ABOVE_TAB 被自适应加高后圈号全部放下；只丢放不下的 pima",
        )
        assertEquals(
            5,
            dropped.count { it.priority == VerticalPriority.RIGHT_FINGER && it.reason == AvoidanceDropReason.BAND_EXHAUSTED },
            "BELOW_TAB 下留白只放得下一行 pima，其余每个都找不到空位",
        )

        // 不变式（按区）：同一区里留下的最高 rank ≤ 丢走的最低 rank —— 分区互不侵占后，
        // 允许「ABOVE_TAB 放得下、但 BELOW_TAB 的 pima 放不下」。
        for (zone in TabZone.entries) {
            val keptMaxRank = kept.filter { TabZone.of(it.kind) == zone }
                .maxOfOrNull { VerticalPriority.of(it.kind)!!.rank } ?: continue
            val droppedMinRank = dropped.filter { TabZone.of(it.kind) == zone }
                .minOfOrNull { it.priority.rank } ?: continue
            assertTrue(keptMaxRank <= droppedMinRank, "$zone 优先级倒挂：kept=$keptMaxRank dropped=$droppedMinRank")
        }

        // 留下的一样不许重叠，且都在位移上限内。
        for (a in kept.indices) {
            for (b in a + 1 until kept.size) {
                assertFalse(intersects2D(kept[a], kept[b]), "丢弃后仍有重叠：${describe(kept[a])} / ${describe(kept[b])}")
            }
        }
        assertTrue(
            report.max_displacement_px <= LayoutRules().marker_max_displacement_spaces * LayoutRules().space_px + 1e-9,
            "位移超上限：${report.max_displacement_px}",
        )

        // 丢弃记录能定位到行与列。
        assertTrue(dropped.all { it.system_index == 0 && it.column_offset == 0 })
    }

    @Test
    fun displacement_cap_turns_overflow_into_drops_under_the_report() {
        // 把上限压到 0.5 space：同一区里第二个标记要错开 1 个字高（1.3 space）就超限。
        // 两个区各自独立：TAB 区 2 个品位数字都留下；ABOVE_TAB 1 个圈号、BELOW_TAB 1 个 pima；
        // 两个区各丢 1 个（都是 DISPLACEMENT_LIMIT）。
        val layout = buildLayout(
            crowdedPairScore(),
            rules = LayoutRules(marker_max_displacement_spaces = 0.5),
        )
        val report = layout.avoidance
        assertEquals(4, report.placed_count, "2 个品位数字 + 1 个圈号 + 1 个 pima")
        assertEquals(2, report.dropped_count)
        assertEquals(
            listOf(AvoidanceDropReason.DISPLACEMENT_LIMIT, AvoidanceDropReason.BAND_EXHAUSTED),
            report.dropped_markers.map { it.reason },
            "圈号有空位但错开 1 个字高超上限；pima 在 BELOW_TAB 里根本没有第二行的位置",
        )
        assertEquals(
            listOf(VerticalPriority.LEFT_FINGER, VerticalPriority.RIGHT_FINGER),
            report.dropped_markers.map { it.priority },
            "第一个被丢的是 4 弦的圈号，第二个是 4 弦的 pima",
        )
        assertTrue(report.max_displacement_px <= 0.5 * LayoutRules().space_px + 1e-9)

        // 上限本身是规则字段：非正数直接拒绝（0 会让任何避让都只能丢弃）。
        assertFailsWith<IllegalArgumentException> {
            LayoutRules(marker_max_displacement_spaces = 0.0)
        }
    }

    @Test
    fun normal_music_never_triggers_a_drop() {
        // 普通单声部谱面（每列一个音、弦距 2 space）不该有任何标记被丢：
        // 这是「避让不能把正常谱面吃掉」的回归闸门。
        val layout = buildLayout(simpleScore(60))
        assertEquals(0, layout.avoidance.dropped_count, "60 小节普通谱面不许丢标记")
        assertEquals(240 * 3, layout.avoidance.placed_count, "240 个音 × 3 个标记")
    }

    // ── 6. 幂等与 F-04：x 完全不受影响 ────────────────────────────────────

    @Test
    fun avoidance_is_bitwise_idempotent() {
        val score = crowdedPairScore()
        val first = buildLayout(score)
        val second = buildLayout(score)

        assertEquals(first.layout_id, second.layout_id)
        assertEquals(first.system(0).glyphs, second.system(0).glyphs, "字形必须逐字段相等（浮点精确位）")
        assertEquals(first.system(0).event_x, second.system(0).event_x)
        assertEquals(first.avoidance.dropped_markers, second.avoidance.dropped_markers)
        assertEquals(first.avoidance.max_displacement_px.toBits(), second.avoidance.max_displacement_px.toBits())
    }

    @Test
    fun event_x_is_identical_with_and_without_markers() {
        // 同一份谱面：一版带品位数字/圈号/pima，一版什么标记都没有。
        // 避让只许改 y —— 两版的 event_x 必须逐位相同（F-04 的硬边界）。
        val withMarkers = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 64, stringId = 3, fret = 5, leftFinger = 2, rightFinger = "p"),
                    event("b", 0, onset = 480, midi = 67, stringId = 4, fret = 7, leftFinger = 3, rightFinger = "i"),
                    event("c", 0, onset = 960, midi = 60, stringId = 5, fret = 12, leftFinger = 4, rightFinger = "a"),
                ),
            ),
        )
        val without = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 64),
                    event("b", 0, onset = 480, midi = 67),
                    event("c", 0, onset = 960, midi = 60),
                ),
            ),
        )

        val marked = buildLayout(withMarkers)
        val bare = buildLayout(without)
        assertEquals(bare.system(0).event_x, marked.system(0).event_x)
        assertEquals(bare.eventX(0), marked.eventX(0), 0.0)
        assertEquals(bare.eventX(1), marked.eventX(1), 0.0)
        assertEquals(bare.eventX(2), marked.eventX(2), 0.0)

        // 顺带把「字形中心 = event_x」在避让之后再钉一次（T-0207 的那条断言在这里也成立）。
        for (glyph in markerGlyphs(marked)) {
            val linearIndex = glyph.event_linear_index!!
            assertEquals(marked.eventX(linearIndex), glyph.x + glyph.width / 2.0, 1e-9, describe(glyph))
        }
    }

    @Test
    fun markers_keep_the_same_x_when_the_column_gets_crowded() {
        // 同一列从 1 个音变成 2 个音：x 由列决定，标记变多不会让 x 漂。
        val single = buildLayout(crowdedPairScore(secondString = null))
        val paired = buildLayout(crowdedPairScore())
        assertEquals(single.system(0).event_x.first(), paired.system(0).event_x.first(), 0.0)
        for (glyph in markerGlyphs(paired)) {
            assertEquals(
                paired.eventX(glyph.event_linear_index!!),
                glyph.x + glyph.width / 2.0,
                1e-9,
            )
        }
    }

    // ── 7. 七级优先级表 ───────────────────────────────────────────────────

    @Test
    fun seven_level_priority_table_is_pinned() {
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("notehead"))
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("staff_line"))
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("string_line"))
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("barline"))
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("rest"))
        // T-0303：谱表外加线属于第 1 级（符头与谱线），不可移动、其它标记让路。
        assertEquals(VerticalPriority.NOTEHEAD_AND_STAFF, VerticalPriority.of("ledger_line"))
        assertTrue(VerticalPriority.blocksMarkers("ledger_line"))
        assertTrue(VerticalPriority.blocksMarkers("notehead"))
        assertTrue(VerticalPriority.blocksMarkers("rest"))
        // L-D6a：临时记号是第 2 级固定盒，低音区进标记带时必须让 ABOVE_TAB 标记绕开。
        assertTrue(VerticalPriority.blocksMarkers("accidental"))
        // 结构线不是障碍：品位数字必须居中在弦线上、小节线不该推开数字。
        for (kind in listOf("staff_line", "string_line", "barline", "clef")) {
            assertFalse(VerticalPriority.blocksMarkers(kind), "$kind 不该被当成标记的障碍")
        }

        assertEquals(VerticalPriority.ACCIDENTAL_AND_SIGNATURE, VerticalPriority.of("clef"))
        assertEquals(VerticalPriority.ACCIDENTAL_AND_SIGNATURE, VerticalPriority.of("accidental"))
        assertEquals(VerticalPriority.TIE_AND_SLUR, VerticalPriority.of("tie"))
        assertEquals(VerticalPriority.TIE_AND_SLUR, VerticalPriority.of("slur"))
        assertEquals(VerticalPriority.FRET_NUMBER, VerticalPriority.of("fret_number"))
        assertEquals(VerticalPriority.LEFT_FINGER, VerticalPriority.of("left_finger"))
        assertEquals(VerticalPriority.RIGHT_FINGER, VerticalPriority.of("right_finger"))
        assertEquals(VerticalPriority.DECORATION, VerticalPriority.of("other"))
        assertNull(VerticalPriority.of("unknown_kind"))

        // 1–3 级是「已定位的锚」，不许被分配器移动；4–7 级才参与避让。
        assertEquals(false, VerticalPriority.ACCIDENTAL_AND_SIGNATURE.movable)
        assertEquals(false, VerticalPriority.TIE_AND_SLUR.movable)
        for (priority in listOf(
            VerticalPriority.FRET_NUMBER,
            VerticalPriority.LEFT_FINGER,
            VerticalPriority.RIGHT_FINGER,
            VerticalPriority.DECORATION,
        )) {
            assertTrue(priority.movable)
        }
        // rank 就是七级顺序，数字越小越优先。
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7),
            VerticalPriority.entries.map { it.rank },
        )
    }

    // ── 夹具 ───────────────────────────────────────────────────────────────

    /**
     * 一列两个音（3 弦 5 品、4 弦 7 品），每音都带圈号与 pima：**必然互相压住**。
     * 3 弦的圈号压自己的品位数字（0.05 space）、4 弦的圈号压 3 弦的品位数字、
     * 3 弦的 pima 压 4 弦的品位数字 —— 三个方向都撞上，才算「必然冲突」。
     */
    private fun crowdedPairScore(secondString: Int? = 4): Score {
        val first = event(
            "a", 0, onset = 0, midi = 64, chordId = "c",
            stringId = 3, fret = 5, leftFinger = 2, rightFinger = "p",
        )
        val events = if (secondString == null) {
            listOf(first)
        } else {
            listOf(
                first,
                event(
                    "b", 0, onset = 0, midi = 67, chordId = "c",
                    stringId = secondString, fret = 7, leftFinger = 3, rightFinger = "i",
                ),
            )
        }
        return scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray())))
    }

    /** 六弦全响的一列，18 个标记；带只有 12 space，必然要丢。 */
    private fun sixStringWallScore(): Score {
        val rightHands = listOf("p", "i", "m", "a")
        val events = (1..6).map { stringId ->
            event(
                "s$stringId", 0, onset = 0, midi = 60 + stringId, chordId = "c",
                stringId = stringId,
                fret = stringId,
                leftFinger = ((stringId - 1) % 4) + 1,
                rightFinger = rightHands[(stringId - 1) % rightHands.size],
            )
        }
        return scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray())))
    }

    // ── 小工具 ─────────────────────────────────────────────────────────────

    private fun markerGlyphs(layout: ScoreLayoutResult): List<Glyph> =
        markerGlyphs(layout.system(0))

    private fun markerGlyphs(system: SystemLayout): List<Glyph> =
        system.glyphs.filter {
            it.kind == "fret_number" || it.kind == "left_finger" || it.kind == "right_finger"
        }

    private fun stringLineY(system: SystemLayout, stringId: Int): Double {
        val lines = system.glyphs.filter { it.kind == "string_line" }
        val line = lines[stringId - 1]
        return line.y + line.height / 2.0
    }

    private fun fretOf(stringId: Int): String = if (stringId == 3) "5" else "7"

    private fun fingerOf(kind: String, stringId: Int): String = when (kind) {
        "left_finger" -> if (stringId == 3) "2" else "3"
        else -> if (stringId == 3) "p" else "i"
    }

    private fun intersects2D(a: Glyph, b: Glyph): Boolean =
        a.x < b.x + b.width && b.x < a.x + a.width &&
            a.y < b.y + b.height && b.y < a.y + a.height

    private fun describe(glyph: Glyph): String =
        "${glyph.kind}(${glyph.text}) x=${glyph.x} y=${glyph.y} w=${glyph.width} h=${glyph.height}"
}
