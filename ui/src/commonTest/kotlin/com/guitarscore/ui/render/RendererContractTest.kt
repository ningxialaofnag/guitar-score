package com.guitarscore.ui.render

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Transform
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.test.assertSame

/**
 * 契约符合性测试（commonTest：jvm 与 iOS 同一份断言）。
 *
 * 对应 `contracts/test/RendererConformanceTest.kt` 的五条，加两条本实现特有的守护：
 * - **H5 / F-04**：渲染层画出的 x 必须逐项等于 `SystemLayout.event_x`，且当事件序号
 *   被故意打乱时不变（证明没有按序号/按时间反推第二套坐标）；
 * - 五线谱路径与六线谱路径同一个 x；
 * - `currentTransform()` 回传，批注锚点偏差 ≤1 逻辑像素；
 * - `draw` 不修改 `SystemLayout`；
 * - 静态约束由构建结构保证：`:ui` 依赖里没有 `:core:semantic`（连时间轴的类型都拿不到），
 *   这条在 `ui/build.gradle.kts` 的依赖块上，跑 `checkCoreDependencies` 时一并核对。
 */
class RendererContractTest {

    private val rules = RenderRules.PRINT
    private val font = FakeMusicFont()
    private val renderer = ScoreRenderer(rules, font)

    /** 容差：`x - w/2 + w/2` 的 IEEE 往返不保证位相等（差在 1e-16 量级），
     *  但契约要求的是 0.5 px 以内，所以这里用 1e-12 已经是「完全相等」的语义。 */
    private val exact = 1e-12

    private fun draw(target: RecordingRenderTarget, sys: com.guitarscore.contract.SystemLayout) {
        renderer.withTarget(target) { renderer.draw(sys, ScoreRenderer.UNIT) }
    }

    // ── H5：只画不算 x ──────────────────────────────────────────────────────

    @Test
    fun notehead_centers_are_exactly_system_event_x() {
        val xs = listOf(10.0, 30.0, 55.0)
        val sys = SyntheticSystems.simple(xs)
        val target = RecordingRenderTarget()
        draw(target, sys)

        val noteheads = target.textOps(Smufl.NOTEHEAD_BLACK)
        assertEquals(xs.size, noteheads.size, "每个事件一个符头")
        xs.forEachIndexed { index, expectedX ->
            val op = noteheads[index]
            val center = op.x + font.advance(Smufl.NOTEHEAD_BLACK, op.em, FontFace.MUSIC) / 2.0
            assertEquals(expectedX, center, exact, "符头中心必须等于 event_x（第 $index 列）")
        }
    }

    @Test
    fun text_glyph_centers_are_exactly_system_event_x() {
        val xs = listOf(10.0, 30.0, 55.0)
        val sys = SyntheticSystems.simple(xs)
        val target = RecordingRenderTarget()
        draw(target, sys)

        // 品位数字：中心 = event_x（这是六线谱路径）
        val frets = target.texts.filter { it.face == FontFace.TEXT && it.text.all { c -> c.isDigit() } }
        assertEquals(xs.size, frets.size)
        xs.forEachIndexed { index, expectedX ->
            val op = frets[index]
            assertEquals(expectedX, op.x + font.advance(op.text, op.em, FontFace.TEXT) / 2.0, exact)
        }

        // 左手圈号（音乐字形）
        val fingers = target.musicTexts().filter { it.text == Smufl.fingering(2) }
        assertEquals(xs.size, fingers.size)
        xs.forEachIndexed { index, expectedX ->
            val op = fingers[index]
            val ink = font.inkBounds(op.text, op.em, FontFace.MUSIC)
            assertEquals(expectedX, op.x + ink.centerX, exact)
        }
    }

    @Test
    fun x_is_independent_of_event_indices_and_durations() {
        val xs = listOf(10.0, 30.0, 55.0)
        val normal = SyntheticSystems.simple(xs, eventLinearIndices = listOf(0, 1, 2))
        // 序号乱序/跳跃，还带着完全不均的「看起来像时间」的序号：x 不许变。
        val weird = SyntheticSystems.simple(xs, eventLinearIndices = listOf(999, 3, 41))

        val a = RecordingRenderTarget()
        val b = RecordingRenderTarget()
        draw(a, normal)
        draw(b, weird)

        assertEquals(a.lines, b.lines, "谱线不受事件序号影响")
        assertEquals(
            a.texts.map { it.copy() },
            b.texts.map { it.copy() },
            "所有字形的落笔位置必须与事件序号无关（渲染层没有第二套坐标）",
        )
    }

    @Test
    fun five_line_and_tab_paths_share_the_same_x() {
        val xs = listOf(12.5, 40.0, 77.25)
        val sys = SyntheticSystems.simple(xs)
        val target = RecordingRenderTarget()
        draw(target, sys)

        val noteheads = target.textOps(Smufl.NOTEHEAD_BLACK)
        val frets = target.texts.filter { it.face == FontFace.TEXT && it.text.all { c -> c.isDigit() } }
        assertEquals(noteheads.size, frets.size)
        for (i in noteheads.indices) {
            val staffCenter = noteheads[i].x + font.advance(Smufl.NOTEHEAD_BLACK, noteheads[i].em, FontFace.MUSIC) / 2.0
            val tabCenter = frets[i].x + font.advance(frets[i].text, frets[i].em, FontFace.TEXT) / 2.0
            assertTrue(abs(staffCenter - tabCenter) < 0.5, "五线谱与六线谱对同一事件必须取同一个 x（差 ${abs(staffCenter - tabCenter)}）")
            assertEquals(xs[i], staffCenter, exact)
        }
    }

    // ── Transform 回传（批注层用同一个变换）──────────────────────────────────

    @Test
    fun current_transform_is_unit_before_first_draw_and_echoes_after() {
        val fresh = ScoreRenderer(rules, font)
        assertEquals(ScoreRenderer.UNIT, fresh.currentTransform(), "没画过时必须返回单位变换")

        val target = RecordingRenderTarget()
        val xform = Transform(scale_x = 2.0, scale_y = 2.0, translate_x = 12.0, translate_y = -40.0)
        fresh.withTarget(target) { fresh.draw(SyntheticSystems.simple(listOf(10.0)), xform) }
        assertEquals(xform, fresh.currentTransform(), "必须回传最近一次 draw 的变换")
    }

    @Test
    fun annotation_anchor_using_current_transform_matches_drawing() {
        val x = 33.5
        val xform = Transform(scale_x = 2.0, scale_y = 2.0, translate_x = 5.0, translate_y = 7.0)
        val sys = SyntheticSystems.simple(listOf(x))
        val target = RecordingRenderTarget()
        renderer.withTarget(target) { renderer.draw(sys, xform) }

        val t = renderer.currentTransform()
        // 批注锚点：逻辑坐标 (event_x, y_baseline) 经渲染层回传的变换 → 设备坐标。
        val anchorDeviceX = x * t.scale_x + t.translate_x
        val op = target.textOps(Smufl.NOTEHEAD_BLACK).single()
        val drawnCenter = op.x + font.advance(Smufl.NOTEHEAD_BLACK, op.em, FontFace.MUSIC) / 2.0
        assertTrue(abs(anchorDeviceX - drawnCenter) <= 1.0, "批注锚点与绘制位置偏差必须 ≤1 逻辑像素")
        assertEquals(anchorDeviceX, drawnCenter, 1e-9)
    }

    @Test
    fun scale_is_applied_to_positions_sizes_and_strokes() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val one = RecordingRenderTarget()
        val two = RecordingRenderTarget()
        renderer.withTarget(one) { renderer.draw(sys, Transform(1.0, 1.0, 0.0, 0.0)) }
        renderer.withTarget(two) { renderer.draw(sys, Transform(2.0, 2.0, 0.0, 0.0)) }

        val lineOne = one.lines.first()
        val lineTwo = two.lines.first()
        assertEquals(lineOne.x0 * 2.0, lineTwo.x0, exact)
        // 笔宽 = max(逻辑线粗 × 缩放, 最小笔宽)：1.50 mm 线距下谱线只有 0.68 逻辑 px，
        // 不设下限会在非整数倍缩放下断线，所以 1× 时被最小笔宽顶住了。
        val logicalWidth = sys.glyphs.first { it.kind == "staff_line" }.height
        assertEquals(maxOf(logicalWidth, rules.min_stroke_device_px), lineOne.width, exact)
        assertEquals(maxOf(logicalWidth * 2.0, rules.min_stroke_device_px), lineTwo.width, exact)

        val headOne = one.textOps(Smufl.NOTEHEAD_BLACK).single()
        val headTwo = two.textOps(Smufl.NOTEHEAD_BLACK).single()
        assertEquals(headOne.em * 2.0, headTwo.em, exact, "字号必须随缩放走")
    }

    // ── 只读、不修改 sys ────────────────────────────────────────────────────

    @Test
    fun draw_does_not_mutate_system_layout() {
        val sys = SyntheticSystems.simple(listOf(10.0, 30.0, 55.0))
        val eventXBefore = sys.event_x.toList()
        val glyphsBefore = sys.glyphs.toList()
        val snapshot = sys.copy(event_x = eventXBefore, glyphs = glyphsBefore)

        draw(RecordingRenderTarget(), sys)

        assertEquals(eventXBefore, sys.event_x)
        assertEquals(glyphsBefore, sys.glyphs)
        assertEquals(snapshot, sys)
        sys.glyphs.forEachIndexed { index, glyph -> assertSame(glyphsBefore[index], glyph) }
    }

    // ── 排布规则（不是几何重算，只是落笔位置）──────────────────────────────

    @Test
    fun clef_baseline_sits_on_second_line_from_bottom() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        draw(target, sys)

        val clef = target.textOps(Smufl.G_CLEF).single()
        // 五线谱第 4 条线（从下往上第 2 条）= STAFF_TOP + 3 space
        assertEquals(SyntheticSystems.STAFF_TOP + 3 * SyntheticSystems.SPACE, clef.baselineY, exact)
        // 字号 = 4 space（SMuFL 谱表级尺度）
        assertEquals(4 * SyntheticSystems.SPACE, clef.em, exact)
    }

    @Test
    fun fret_number_uses_glyph_height_as_font_size_and_cuts_the_string_line() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        draw(target, sys)

        val fretGlyph = sys.glyphs.single { it.kind == "fret_number" }
        val op = target.texts.single { it.face == FontFace.TEXT && it.text.all { c -> c.isDigit() } }
        assertEquals(fretGlyph.height, op.em, exact, "契约：文本字形 height 就是字号")

        // 断口：数字背后有一个 paper 色矩形（制谱惯例），且它必须盖住数字本身
        val hole = target.rects.single { it.color == rules.paper }
        assertTrue(hole.width > 0.0 && hole.height > 0.0)
        assertTrue(hole.x <= op.x + 1e-9 && hole.x + hole.width >= op.x + 1e-9)
    }

    @Test
    fun fret_number_cuts_string_line_without_outline() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, target.rects.count { it.color == rules.paper }, "每列先切一个白底断口")
        assertEquals(0, target.rects.count { it.color == rules.ink }, "默认不再给品位数字加方框")

        val outlined = RenderRules.PRINT.copy(fret_digit_outline = true)
        val outlinedRenderer = ScoreRenderer(outlined, font)
        val outlinedTarget = RecordingRenderTarget()
        outlinedRenderer.withTarget(outlinedTarget) {
            outlinedRenderer.draw(sys, ScoreRenderer.UNIT)
        }
        assertEquals(4, outlinedTarget.rects.count { it.color == outlined.ink }, "显式开启时仍是四边")
    }

    @Test
    fun a2_string_names_and_measure_numbers_right_align_to_their_glyph_boxes() {
        val stringName = Glyph(
            glyph_id = "g-string",
            kind = "string_name",
            x = 40.0,
            y = 100.0,
            width = 5.0,
            height = 10.0,
            text = "e",
            event_linear_index = null,
        )
        val measureNumber = Glyph(
            glyph_id = "g-measure",
            kind = "measure_number",
            x = 30.0,
            y = 20.0,
            width = 20.0,
            height = 10.0,
            text = "12",
            event_linear_index = null,
        )
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(stringName, measureNumber))
        val target = RecordingRenderTarget()
        draw(target, sys)

        val tabOp = target.texts.single { it.face == FontFace.SERIF_BOLD && it.text == stringName.text }
        assertEquals(
            stringName.x + stringName.width / 2.0,
            tabOp.x + font.advance(tabOp.text, tabOp.em, FontFace.SERIF_BOLD) / 2.0,
            exact,
            "R76：竖排 TAB 粗衬线字必须横向居中在自己的字盒里",
        )
        val numberOp = target.texts.single { it.face == FontFace.TEXT && it.text == measureNumber.text }
        assertEquals(
            measureNumber.x + measureNumber.width,
            numberOp.x + font.advance(numberOp.text, numberOp.em, FontFace.TEXT),
            exact,
            "A-2 行首小节号必须右对齐到排版盒右缘",
        )
    }

    @Test
    fun a2_tab_rhythm_switch_off_skips_tab_rhythm_glyphs() {
        val tabGlyphs = listOf(
            Glyph("g-ts", "tab_stem", 10.0, 80.0, 2.0, 20.0, null, 0),
            Glyph("g-tf", "tab_flag", 12.0, 84.0, 8.0, 16.0, "eighth_down", 0),
            Glyph("g-tb", "tab_beam", 10.0, 100.0, 30.0, 3.0, null, 0),
        )
        val sys = SyntheticSystems.simple(listOf(10.0), extraGlyphs = tabGlyphs)
        val offRules = RenderRules.PRINT.copy(show_tab_rhythm = false)
        val offRenderer = ScoreRenderer(offRules, font)
        val target = RecordingRenderTarget()
        offRenderer.withTarget(target) { offRenderer.draw(sys, ScoreRenderer.UNIT) }
        assertEquals(3, offRenderer.last_stats.skipped_by_kind.values.sum())
        assertEquals(0, offRenderer.last_stats.drawn_by_kind["tab_stem"] ?: 0)
        // 默认开：同一组字形仍会落笔。
        val defaultTarget = RecordingRenderTarget()
        draw(defaultTarget, sys)
        assertEquals(1, renderer.last_stats.drawn_by_kind["tab_stem"])
    }

    @Test
    fun a2_tuplet_3_is_centered_in_its_glyph_box() {
        val glyph = Glyph(
            glyph_id = "g-tuplet",
            kind = "tuplet",
            x = 60.0,
            y = 20.0,
            width = 8.0,
            height = 10.0,
            text = "3",
            event_linear_index = null,
        )
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)
        val op = target.texts.single { it.face == FontFace.TEXT && it.text == "3" }
        assertEquals(
            glyph.x + glyph.width / 2.0,
            op.x + font.advance("3", op.em, FontFace.TEXT) / 2.0,
            exact,
            "三连音 3 按盒中心居中",
        )
    }

    @Test
    fun left_finger_uses_smufl_fingering_not_circled_digits() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertTrue(
            target.texts.none { op -> op.text.any { it.code in 0x2460..0x24FF } },
            "U+2460 圈号在正文字体里没有字形（spike 实测 glyphId=0），渲染层不得使用",
        )
        assertEquals(1, target.textOps(Smufl.fingering(2)!!).size)

        // 圈是矢量画出来的：圆环半径 = 字形盒的一半（减去线宽），不是字体里的圈号字形
        val ring = target.circles.single()
        val fingerGlyph = sys.glyphs.single { it.kind == "left_finger" }
        assertTrue(ring.radius > 0.0)
        assertEquals(fingerGlyph.width / 2.0, ring.radius + ring.strokeWidth / 2.0, 1e-9)
    }

    @Test
    fun left_finger_music_digit_uses_the_larger_smufl_em_ratio() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        draw(target, sys)
        val fingerGlyph = sys.glyphs.single { it.kind == "left_finger" }
        val op = target.texts.single { it.text == Smufl.fingering(2) && it.face == FontFace.MUSIC }
        assertEquals(
            fingerGlyph.height * rules.finger_ring_digit_em_ratio,
            op.em,
            exact,
            "Bravura fingering 数字墨迹只有约 0.383 em，必须按更大的字号比例画进圈里",
        )
    }

    @Test
    fun left_finger_text_fallback_keeps_its_own_smaller_ratio() {
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        val noMusic = ScoreRenderer(rules, FakeMusicFont(hasMusicFace = false))
        noMusic.withTarget(target) { noMusic.draw(sys, ScoreRenderer.UNIT) }
        val fingerGlyph = sys.glyphs.single { it.kind == "left_finger" }
        val op = target.texts.single { it.text == "2" && it.face == FontFace.TEXT }
        assertEquals(
            fingerGlyph.height * rules.finger_ring_fallback_digit_em_ratio,
            op.em,
            exact,
            "正文字体数字大写高度约 0.7 em，不能套用音乐字体的 1.75 倍",
        )
    }

    @Test
    fun ledger_lines_are_drawn_as_short_horizontal_lines_through_the_glyph_center() {
        // T-0303：排版层新产出 `ledger_line`（谱表外加线）。渲染层对它的画法与谱线一致：
        // 横线、线心 = y + height/2、线粗 = height，横向范围只用 x / width。
        val x = 33.0
        val width = 1.2 * SyntheticSystems.SPACE
        val ledger = Glyph("led1", "ledger_line", x - width / 2, 80.0, width, 0.66, null, 0)
        val sys = SyntheticSystems.simple(listOf(x), extraGlyphs = listOf(ledger))
        val target = RecordingRenderTarget()
        draw(target, sys)

        // 5 条谱线 + 6 条弦线 + 1 条加线
        assertEquals(12, target.lines.size, "加线必须画出来，而不是被当成未知 kind 跳过")
        assertEquals(1, renderer.last_stats.drawn_by_kind["ledger_line"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())

        val line = target.lines.last()
        assertEquals(x - width / 2.0, line.x0, exact)
        assertEquals(x + width / 2.0, line.x1, exact)
        assertEquals(80.0 + 0.33, line.y0, exact, "线心 = glyph.y + height/2")
        assertEquals(line.y0, line.y1, exact, "加线必须是水平的")
        assertEquals(maxOf(0.66, rules.min_stroke_device_px), line.width, exact)
    }

    @Test
    fun position_glyph_is_drawn_as_centred_text_with_height_as_font_size() {
        // L-D9：排版层新增 `position`（大写罗马数字，五线谱之上）。渲染层必须画它，
        // 不能当成未知 kind 跳过；定位仍只用 glyph 盒（中心 = x + width/2）。
        val height = 1.3 * SyntheticSystems.SPACE
        val width = 3 * 0.62 * SyntheticSystems.SPACE
        val x = 35.0
        val y = SyntheticSystems.STAFF_TOP - 2.5 * SyntheticSystems.SPACE
        val glyph = Glyph("pos1", "position", x - width / 2.0, y, width, height, "VII", 0)
        val sys = SyntheticSystems.simple(listOf(x), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["position"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val op = target.texts.single { it.text == "VII" }
        assertEquals(FontFace.TEXT, op.face, "罗马数字用正文字体，不是音乐字体码位")
        assertEquals(height, op.em, exact, "契约：文本字形 height 就是字号")
        val advance = font.advance("VII", op.em, FontFace.TEXT)
        assertEquals(x, op.x + advance / 2.0, exact, "文本中心 = glyph 盒中心 = event_x")
        assertEquals(
            y + height / 2.0 + font.capHeight(op.em, FontFace.TEXT) / 2.0,
            op.baselineY,
            exact,
            "大写罗马数字按 capHeight 在盒内纵向居中",
        )
    }

    @Test
    fun accidental_glyph_is_drawn_from_smufl_and_centered_in_box() {
        // L-D6a：排版层新增 `accidental`（事件 text = 契约 wire 值）。渲染层必须把 wire
        // 映射到 SMuFL，按字形盒中心与墨迹中心落笔，不能当成未知 kind 跳过。
        val x = 44.0
        val width = 1.0 * SyntheticSystems.SPACE
        val height = 2.4 * SyntheticSystems.SPACE
        val y = 70.0
        val glyph = Glyph("acc1", "accidental", x - width / 2.0, y, width, height, "sharp", 0)
        val sys = SyntheticSystems.simple(listOf(x), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["accidental"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val symbol = Smufl.accidental("sharp")!!
        assertEquals(Smufl.ACCIDENTAL_SHARP, symbol)
        val op = target.textOps(symbol).single()
        assertEquals(FontFace.MUSIC, op.face)
        assertEquals(rules.music_em_spaces * SyntheticSystems.SPACE, op.em, exact)
        val ink = font.inkBounds(symbol, op.em, FontFace.MUSIC)
        assertEquals(x, op.x + ink.centerX, exact, "横向中心 = 字形盒中心 = event_x 左侧的记号盒")
        assertEquals(y + height / 2.0, op.baselineY + ink.centerY, exact, "纵向中心 = 字形盒中心")
    }

    @Test
    fun accidental_falls_back_to_text_symbol_without_music_font() {
        val noMusic = ScoreRenderer(rules, FakeMusicFont(hasMusicFace = false))
        val x = 44.0
        val glyph = Glyph(
            "acc1",
            "accidental",
            x - 0.5 * SyntheticSystems.SPACE,
            70.0,
            1.0 * SyntheticSystems.SPACE,
            2.4 * SyntheticSystems.SPACE,
            "flat",
            0,
        )
        val sys = SyntheticSystems.simple(listOf(x), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        noMusic.withTarget(target) { noMusic.draw(sys, ScoreRenderer.UNIT) }

        assertTrue(target.musicTexts().isEmpty(), "没有音乐字体时不得往 MUSIC 面塞码位")
        assertTrue(target.texts.any { it.face == FontFace.TEXT && it.text == "\u266D" })
        assertEquals(1, noMusic.last_stats.drawn_by_kind["accidental"])
        assertTrue(noMusic.last_stats.unknown_kinds.isEmpty())
    }

    @Test
    fun smufl_maps_flag_and_open_notehead_tokens() {
        assertEquals(Smufl.NOTEHEAD_HALF, Smufl.notehead("half"))
        assertEquals(Smufl.NOTEHEAD_HALF, Smufl.notehead("whole"))
        assertEquals(Smufl.NOTEHEAD_BLACK, Smufl.notehead(null))
        assertEquals(Smufl.NOTEHEAD_BLACK, Smufl.notehead("quarter"))
        assertEquals("\uE240", Smufl.flag("eighth_up"))
        assertEquals("\uE241", Smufl.flag("eighth_down"))
        assertEquals("\uE242", Smufl.flag("sixteenth_up"))
        assertEquals("\uE243", Smufl.flag("sixteenth_down"))
        assertEquals("\uE244", Smufl.flag("thirty_second_up"))
        assertEquals("\uE246", Smufl.flag("sixty_fourth_up"))
        assertEquals("\uE248", Smufl.flag("hundred_twenty_eighth_up"))
        assertEquals("\uE249", Smufl.flag("hundred_twenty_eighth_down"))
        assertEquals("\uE24A", Smufl.flag("two_hundred_fifty_sixth_up"))
        assertEquals("\uE24C", Smufl.flag("five_hundred_twelfth_up"))
        assertEquals("\uE24E", Smufl.flag("thousand_twenty_fourth_up"))
        assertEquals("\uE24F", Smufl.flag("thousand_twenty_fourth_down"))
        assertEquals(null, Smufl.flag("eighth_sideways"))
        assertEquals(null, Smufl.flag("unknown_up"))
    }

    @Test
    fun rhythm_glyphs_are_drawn_and_flag_aligns_to_the_stem_tip() {
        // L-D6b：空心符头、符干、符杠、符尾都必须是已识别的 kind；符尾的墨迹边要对到
        // 排版给出的杆端（上符干对墨迹顶、下符干对墨迹底），不能按盒中心放。
        val space = SyntheticSystems.SPACE
        val noteW = 1.18 * space
        val noteH = 0.95 * space
        val flagWidth = 1.25 * space
        val flagHeight = 3.9 * space
        val halfHead = Glyph("half", "notehead", 100.0, 100.0, noteW, noteH, "half", 0)
        val stem = Glyph("stem", "stem", 120.0, 80.0, 0.8, 28.0, null, 0)
        val beam = Glyph("beam", "beam", 120.0, 80.0, 30.0, 4.0, null, 0)
        val flagUp = Glyph("flagUp", "flag", 120.8, 110.0, flagWidth, flagHeight, "eighth_up", 0)
        val flagDown = Glyph(
            "flagDown",
            "flag",
            140.0,
            100.0,
            flagWidth,
            flagHeight,
            "eighth_down",
            0,
        )
        val sys = SyntheticSystems.simple(
            listOf(10.0),
            extraGlyphs = listOf(halfHead, stem, beam, flagUp, flagDown),
        )
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["stem"])
        assertEquals(1, renderer.last_stats.drawn_by_kind["beam"])
        assertEquals(2, renderer.last_stats.drawn_by_kind["flag"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        assertEquals(1, target.textOps(Smufl.NOTEHEAD_HALF).size, "half 符头必须用空心字形")
        assertTrue(
            target.rects.any { kotlin.math.abs(it.width - 0.8) < 1e-12 && kotlin.math.abs(it.height - 28.0) < 1e-12 },
            "符干必须画成实心矩形",
        )
        assertTrue(
            target.rects.any { kotlin.math.abs(it.width - 30.0) < 1e-12 && kotlin.math.abs(it.height - 4.0) < 1e-12 },
            "符杠必须画成实心矩形",
        )

        val upOp = target.textOps(Smufl.flag("eighth_up")!!).single()
        val upInk = font.inkBounds(upOp.text, upOp.em, FontFace.MUSIC)
        assertEquals(flagUp.y, upOp.baselineY + upInk.top, exact, "上符尾墨迹顶 = 杆端")
        assertEquals(flagUp.x, upOp.x + upInk.left, exact, "符尾左缘贴符干右缘")

        val downOp = target.textOps(Smufl.flag("eighth_down")!!).single()
        val downInk = font.inkBounds(downOp.text, downOp.em, FontFace.MUSIC)
        assertEquals(
            flagDown.y + flagDown.height,
            downOp.baselineY + downInk.bottom,
            exact,
            "下符尾墨迹底 = 杆端",
        )
        assertEquals(flagDown.x, downOp.x + downInk.left, exact)
    }

    @Test
    fun grace_flag_token_scales_em_and_aligns_to_the_stem_tip() {
        // L-D6l：装饰音符尾 token 带 `grace:<千分比>:` 前缀；渲染层剥掉前缀后按同一
        // SMuFL 符尾映射画，em 按比例缩小，杆端对齐规则与普通符尾相同。
        val space = SyntheticSystems.SPACE
        val flag = Glyph(
            "gflag",
            "flag",
            120.8,
            100.0,
            1.25 * space * 0.75,
            3.9 * space * 0.75,
            "grace:750:sixteenth_down",
            0,
        )
        val sys = SyntheticSystems.simple(emptyList(), extraGlyphs = listOf(flag))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["flag"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val op = target.textOps(Smufl.flag("sixteenth_down")!!).single()
        assertEquals(4.0 * space * 0.75, op.em, exact, "装饰音符尾按 75% em 画")
        val ink = font.inkBounds(op.text, op.em, FontFace.MUSIC)
        assertEquals(flag.y + flag.height, op.baselineY + ink.bottom, exact, "下符尾墨迹底 = 杆端")
        assertEquals(flag.x, op.x + ink.left, exact, "符尾左缘贴符干右缘")
    }

    @Test
    fun sloped_beam_is_drawn_as_a_thick_line_following_its_slope_token() {
        // L-D6f：斜符杠用粗线（butt 端帽）画成四边形；左右端中心 y 由
        // `s:<千分比>` 与字形宽度决定，渲染层不能按水平矩形或音符重算。
        val beam = Glyph("slope", "beam", 100.0, 80.0, 40.0, 4.0, "s:-250", 0)
        val sys = SyntheticSystems.simple(listOf(10.0), extraGlyphs = listOf(beam))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["beam"])
        val op = target.lines.single { it.x0 == 100.0 && abs(it.width - 4.0) < 1e-12 }
        assertEquals(100.0, op.x0, exact)
        assertEquals(140.0, op.x1, exact)
        assertEquals(82.0, op.y0, exact, "左端中心 = y + 符杠粗/2")
        assertEquals(72.0, op.y1, exact, "右端中心随 -0.25 × 40 px 斜度上移 10 px")
        assertEquals(4.0, op.width, exact, "线宽就是符杠粗")
        assertTrue(
            target.rects.none { abs(it.width - 40.0) < 1e-12 && abs(it.height - 4.0) < 1e-12 },
            "斜符杠不能再按水平矩形画",
        )
    }

    @Test
    fun grace_notehead_scales_from_its_token_and_grace_slash_draws_the_box_diagonal() {
        // L-D6g：小符头字号由排版层 token `grace:<千分比>` 决定；斜杠从字形盒左下
        // 画到右上，渲染层不按音符重算长度/方向。
        val space = SyntheticSystems.SPACE
        val head = Glyph(
            "ghead",
            "notehead",
            100.0,
            80.0,
            0.885 * space,
            0.7125 * space,
            "grace:750",
            0,
        )
        val slash = Glyph(
            "gslash",
            "grace_slash",
            98.0,
            78.0,
            1.298 * space,
            0.7125 * space,
            null,
            0,
        )
        val sys = SyntheticSystems.simple(emptyList(), extraGlyphs = listOf(head, slash))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["notehead"])
        assertEquals(1, renderer.last_stats.drawn_by_kind["grace_slash"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val op = target.textOps(Smufl.NOTEHEAD_BLACK).single()
        assertEquals(4.0 * space * 0.75, op.em, exact, "小符头按 75% em 画")
        assertEquals(
            100.0 + head.width / 2.0,
            op.x + font.advance(op.text, op.em, FontFace.MUSIC) / 2.0,
            exact,
            "缩放后墨迹中心仍对到字形盒中心",
        )

        val line = target.lines.single {
            kotlin.math.abs(it.x0 - slash.x) < exact && kotlin.math.abs(it.x1 - (slash.x + slash.width)) < exact
        }
        assertEquals(slash.y + slash.height, line.y0, exact, "斜杠从左下起")
        assertEquals(slash.y, line.y1, exact, "斜杠到右上止")
        assertEquals(0.09 * space, line.width, exact)
    }

    @Test
    fun augmentation_dot_is_a_filled_circle_at_the_glyph_box_center() {
        val dot = Glyph("dot", "dot", 100.0, 80.0, 3.0, 3.0, null, 0)
        val sys = SyntheticSystems.simple(emptyList(), extraGlyphs = listOf(dot))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["dot"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val oval = target.ovals.single()
        assertEquals(101.5, oval.cx, exact)
        assertEquals(81.5, oval.cy, exact)
        assertEquals(1.5, oval.radiusX, exact)
        assertEquals(1.5, oval.radiusY, exact)
    }

    @Test
    fun tie_and_slur_arcs_rebuild_the_encoded_quadratic_curve() {
        // L-D6c：弧的 text 编码 `u/d:<左端点千分比>:<右端点千分比>`；控制点在盒中点
        // 的水平位置，u 时在盒顶、d 时在盒底。渲染层只按字形盒重建，只画不算第二套坐标。
        // d:0:0：两端点在盒顶，控制点在盒底 → 向下拱；u:1000:1000 反之。
        val tie = Glyph("tie", "tie", 100.0, 50.0, 100.0, 20.0, "d:0:0", 0)
        val slur = Glyph("slur", "slur", 120.0, 100.0, 100.0, 10.0, "u:1000:1000", 0)
        val sys = SyntheticSystems.simple(emptyList(), extraGlyphs = listOf(tie, slur))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["tie"])
        assertEquals(1, renderer.last_stats.drawn_by_kind["slur"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        // 5 条谱线 + 6 条弦线 + 两条弧各 24 段。
        assertEquals(11 + 2 * 24, target.lines.size)
        val stroke = rules.arc_stroke_spaces * SyntheticSystems.SPACE

        val tieLines = target.lines.subList(11, 11 + 24)
        assertEquals(100.0, tieLines.first().x0, exact)
        assertEquals(50.0, tieLines.first().y0, exact, "向下弧的起点在盒顶")
        assertEquals(200.0, tieLines.last().x1, exact)
        assertEquals(50.0, tieLines.last().y1, exact, "向下弧的终点在盒顶")
        assertTrue(tieLines.any { it.y0 > 55.0 }, "向下弧中点应下探到端点连线之外")
        assertEquals(stroke, tieLines.first().width, exact, "弧笔宽来自 RenderRules")

        val slurLines = target.lines.subList(11 + 24, 11 + 2 * 24)
        assertEquals(120.0, slurLines.first().x0, exact)
        assertEquals(110.0, slurLines.first().y0, exact, "向上弧的起点在盒底")
        assertEquals(220.0, slurLines.last().x1, exact)
        assertEquals(110.0, slurLines.last().y1, exact, "向上弧的终点在盒底")
        assertTrue(slurLines.any { it.y0 < 108.0 }, "向上弧中点应上探")
    }

    @Test
    fun tab_arcs_and_technique_letters_are_known_render_kinds() {
        // L-D15：六线谱自己的延音/连音弧与 H/P/sl. 字母复用同一套弧/文字通路；
        // 渲染层不认识新 kind 就会被记进 unknown_kinds，谱面上直接消失。
        val glyphs = listOf(
            Glyph("tab-tie", "tab_tie", 100.0, 50.0, 100.0, 20.0, "u:1000:1000", 0),
            Glyph("tab-slur", "tab_slur", 120.0, 100.0, 100.0, 10.0, "u:1000:1000", 0),
            Glyph("tab-h", "tab_technique", 150.0, 70.0, 20.0, 12.0, "H", 0),
        )
        val sys = SyntheticSystems.simple(emptyList(), extraGlyphs = glyphs)
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["tab_tie"])
        assertEquals(1, renderer.last_stats.drawn_by_kind["tab_slur"])
        assertEquals(1, renderer.last_stats.drawn_by_kind["tab_technique"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        assertEquals(1, target.textOps("H").size, "技法字母走正文文字通路")
        // 五线谱/六线谱的 11 根线 + 两条弧各 24 段。
        assertEquals(11 + 2 * 24, target.lines.size)
    }

    @Test
    fun chord_symbol_is_a_known_text_kind() {
        // L-D16：和弦名左边缘贴 event_x、盒顶在五线谱之上；渲染层只按字形盒画正文文字，
        // 不能因为出现新 kind 就把和弦名当成未知字形丢掉。
        val glyph = Glyph("chord", "chord_symbol", 120.0, 40.0, 70.0, 16.0, "F#m7b5/E", 0)
        val sys = SyntheticSystems.simple(listOf(120.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["chord_symbol"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val op = target.texts.single { it.text == "F#m7b5/E" }
        assertEquals(FontFace.TEXT, op.face)
        assertEquals(16.0, op.em, exact, "文本字形 height 就是字号")
        assertEquals(120.0, op.x, exact, "和弦名左对齐在字形盒左边缘（= event_x）")
    }

    @Test
    fun tempo_is_a_known_left_aligned_text_kind() {
        // RFC-2026-018: printed metronome tempo uses the same left-aligned text box.
        val glyph = Glyph("tempo", "tempo", 100.0, 20.0, 120.0, 16.0, "♩ = 60", 0)
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["tempo"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val op = target.texts.single { it.text == "♩ = 60" }
        assertEquals(FontFace.TEXT, op.face)
        assertEquals(16.0, op.em, exact, "文本字形 height 就是字号")
        assertEquals(100.0, op.x, exact, "tempo 左对齐在字形盒左边缘")
    }

    @Test
    fun hairpin_is_a_known_wedge_kind_with_two_ink_lines() {
        // RFC-2026-019: the layout emits a `hairpin` glyph below the staff; the
        // painter draws two lines inside its box and never invents a new x.
        val glyph = Glyph("hairpin", "hairpin", 100.0, 60.0, 120.0, 20.0, "crescendo", null)
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["hairpin"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val ordered = target.lines.filter { it.y0 == 70.0 || it.y1 == 70.0 }
        assertTrue(ordered.size >= 2, "crescendo draws two lines meeting at the left midpoint")
        assertTrue(target.texts.none { it.text == "hairpin" }, "hairpin is drawn as lines, not as text")
    }

    @Test
    fun technique_text_is_a_known_text_with_dashes_and_an_end_tick() {
        // RFC-2026-023: the layout emits a `technique_text` glyph between the
        // staff and TAB; the painter draws the text, a dashed line and the right
        // end tick inside the box and never invents a new x.
        val glyph = Glyph("pm", "technique_text", 100.0, 60.0, 120.0, 16.0, "P.M.", null)
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["technique_text"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val text = target.texts.single { it.text == "P.M." }
        assertEquals(FontFace.TEXT, text.face)
        assertEquals(16.0, text.em, exact, "文本字形 height 就是字号")
        assertEquals(100.0, text.x, exact, "技法文字左对齐在字形盒左边缘")
        assertTrue(target.lines.count { it.y0 == 68.0 && it.y1 == 68.0 } >= 2, "dashed continuation")
        assertTrue(
            target.lines.any { it.x0 == it.x1 && it.x0 >= 100.0 && it.x0 <= 220.0 && it.y1 - it.y0 >= 15.0 },
            "right end tick spans the glyph box height",
        )
    }

    @Test
    fun expression_text_is_a_known_left_aligned_text_kind() {
        // RFC-2026-017: the layout emits an `expression_text` glyph above the staff;
        // the painter reuses the left-aligned text box path (left edge = glyph.x).
        val glyph = Glyph("expr", "expression_text", 100.0, 30.0, 120.0, 16.0, "慢板 倾诉地 较自由", 0)
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["expression_text"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val op = target.texts.single { it.text == "慢板 倾诉地 较自由" }
        assertEquals(FontFace.TEXT, op.face)
        assertEquals(16.0, op.em, exact, "文本字形 height 就是字号")
        assertEquals(100.0, op.x, exact, "表情文字左对齐在字形盒左边缘")
    }

    @Test
    fun accent_articulation_is_drawn_as_two_wedge_lines() {
        // RFC-2026-020: the layout emits an articulation glyph with text=accent
        // and the painter draws a small ">" inside the box (tenuto still a line).
        val glyph = Glyph("accent", "articulation", 100.0, 60.0, 14.0, 13.0, "accent", 0)
        val sys = SyntheticSystems.simple(listOf(100.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["articulation"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val wedge = target.lines.filter { it.x0 == 100.0 && it.x1 == 114.0 }
        assertTrue(wedge.size >= 2, "accent draws two lines meeting at the right midpoint")
        assertTrue(wedge.all { it.y1 == 66.5 }, "both accent lines end at the vertical midpoint")
    }

    @Test
    fun unknown_glyph_kinds_are_skipped_and_counted_not_thrown() {
        // "other" 是契约 kind 示例里尚未在渲染层实现的一个；tie/slur 已由 L-D6c 支持，
        // 不能再拿来当未知 kind 的样例。
        val extra = Glyph("x1", "other", 10.0, 10.0, 1.0, 30.0, null, 0)
        val sys = SyntheticSystems.simple(listOf(10.0), extraGlyphs = listOf(extra))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(setOf("other"), renderer.last_stats.unknown_kinds)
        assertEquals(1, renderer.last_stats.skipped_by_kind["other"])
        assertTrue(renderer.last_stats.drawn_by_kind.keys.containsAll(
            listOf("staff_line", "string_line", "clef", "notehead", "fret_number", "left_finger", "right_finger"),
        ))
    }

    // ── 字体缺失时的降级（不画豆腐块、不崩）─────────────────────────────────

    @Test
    fun missing_music_font_degrades_to_geometry_without_tofu() {
        val noMusic = ScoreRenderer(rules, FakeMusicFont(hasMusicFace = false))
        val sys = SyntheticSystems.simple(listOf(10.0))
        val target = RecordingRenderTarget()
        noMusic.withTarget(target) { noMusic.draw(sys, ScoreRenderer.UNIT) }

        assertTrue(target.musicTexts().isEmpty(), "没有音乐字体时不得往 MUSIC 面塞码位（会画成豆腐块）")
        assertEquals(1, target.ovals.size, "符头降级成椭圆")
        assertEquals(1, noMusic.last_stats.skipped_by_kind["clef"], "谱号无字体可画，跳过并记账")
        // 品位数字/右手字母用正文字体，照常画
        assertTrue(target.texts.any { it.face == FontFace.TEXT && it.text == "1" })
        assertTrue(target.texts.any { it.face == FontFace.TEXT && it.text == "i" })
        // 左手圈号降级为普通数字（不是 U+2460）
        assertTrue(target.texts.any { it.face == FontFace.TEXT && it.text == "2" })
        assertTrue(target.texts.none { op -> op.text.any { it.code in 0x2460..0x24FF } })
    }

    @Test
    fun empty_system_draws_nothing_and_does_not_crash() {
        val sys = com.guitarscore.contract.SystemLayout(
            system_index = 0,
            page_index = 0,
            measure_span = com.guitarscore.contract.MeasureSpan(0, 0),
            linear_index_span = com.guitarscore.contract.LinearSpan(0, 0),
            y_top = 0.0,
            y_bottom = 0.0,
            event_x = emptyList(),
            glyphs = emptyList(),
        )
        val target = RecordingRenderTarget()
        draw(target, sys)
        assertTrue(target.texts.isEmpty() && target.lines.isEmpty() && target.rects.isEmpty())
        assertEquals(0, renderer.last_stats.glyph_total)
        assertNotSame(RenderStats.EMPTY, renderer.last_stats)
    }

    @Test
    fun draw_outside_with_target_fails_loudly() {
        var threw = false
        try {
            renderer.draw(SyntheticSystems.simple(listOf(1.0)), ScoreRenderer.UNIT)
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue(threw, "没有绑定后端就 draw 必须立刻失败，不许静默画空白")
    }


    @Test
    fun r77_system_bracket_has_two_slanted_bevels_to_the_start_barline() {
        // 单独的 system 括线 + 起线（同一 system 的排版坐标）。括线比右线粗得多；
        // 渲染层额外落两条细斜线：顶向右上到起线顶，底向右下到起线底。
        val bracket = Glyph(
            glyph_id = "bracket",
            kind = "system_bracket",
            x = 40.0,
            y = 30.0,
            width = 3.5,
            height = 90.0,
            text = null,
            event_linear_index = null,
        )
        val start = Glyph(
            glyph_id = "start",
            kind = "start_barline",
            x = 49.0,
            y = 30.0,
            width = 1.0,
            height = 90.0,
            text = null,
            event_linear_index = null,
        )
        val sys = SyntheticSystems.simple(listOf(120.0), extraGlyphs = listOf(bracket, start))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertTrue(target.rects.any { abs(it.x - bracket.x) < exact && abs(it.width - bracket.width) < exact })
        val bevels = target.lines.filter { abs(it.x0 - (bracket.x + bracket.width)) < 1e-9 }
        assertEquals(2, bevels.size, "R77 括线两端必须各有一条斜导角")
        val top = bevels.minByOrNull { it.y0 }!!
        val bottom = bevels.maxByOrNull { it.y0 }!!
        assertEquals(bracket.y, top.y0, 1e-9)
        assertEquals(bracket.y - 0.22 * SyntheticSystems.SPACE, top.y1, 1e-9)
        assertEquals(start.x, top.x1, 1e-9)
        assertTrue(top.y1 < top.y0, "顶端导角向右上（负 y 方向）")
        assertEquals(bracket.y + bracket.height, bottom.y0, 1e-9)
        assertEquals(bracket.y + bracket.height + 0.22 * SyntheticSystems.SPACE, bottom.y1, 1e-9)
        assertEquals(start.x, bottom.x1, 1e-9)
        assertTrue(bottom.y1 > bottom.y0, "底端导角向右下")
    }

    @Test
    fun tenuto_articulation_is_a_horizontal_line_at_the_glyph_box_center() {
        // RFC-2026-016: the layout emits an `articulation` glyph with text=tenuto;
        // the painter consumes the box only (no second coordinate system).
        val width = 1.7 * SyntheticSystems.SPACE
        val thickness = 0.16 * SyntheticSystems.SPACE
        val glyph = Glyph("ten1", "articulation", 30.0, 70.0, width, thickness, "tenuto", 0)
        val sys = SyntheticSystems.simple(listOf(45.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)

        assertEquals(1, renderer.last_stats.drawn_by_kind["articulation"])
        assertTrue(renderer.last_stats.unknown_kinds.isEmpty())
        val line = target.lines.last()
        assertEquals(glyph.x, line.x0, exact)
        assertEquals(glyph.x + glyph.width, line.x1, exact)
        assertEquals(glyph.y + glyph.height / 2.0, line.y0, exact)
        assertEquals(line.y0, line.y1, exact, "tenuto 必须是水平线")
        assertEquals(maxOf(glyph.height, rules.min_stroke_device_px), line.width, exact)
    }

    @Test
    fun unknown_articulation_token_is_skipped_without_inventing_a_glyph() {
        // accent became a known token in RFC-2026-020; staccato is still a schema
        // token with no painter (only tenuto and accent are drawn for now).
        val glyph = Glyph("ten2", "articulation", 30.0, 70.0, 20.0, 3.0, "staccato", 0)
        val sys = SyntheticSystems.simple(listOf(45.0), extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        draw(target, sys)
        assertEquals(0, renderer.last_stats.drawn_by_kind["articulation"] ?: 0)
        assertEquals(1, renderer.last_stats.skipped_by_kind["articulation"])
    }
}
