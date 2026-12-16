package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6b：符干/符尾/符杠与空心符头。
 *
 * 覆盖四层：
 * 1. 时值枚举（含附点向下取整）与默认/显式符干方向；
 * 2. 单音符干几何、空心符头、逐音符尾的 token/位置；
 * 3. 符杠组：全组符杠、两层符杠、混合时值的次层部分符杠、无效组退回逐音符尾；
 * 4. 横向模型：逐音符尾扩大右包络与 width5，成杠音符不逐音符尾；符杠组跨行禁断。
 */
class RhythmGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val stemThickness = rules.stem_thickness_spaces * space
    private val noteheadHalf = rules.notehead_width_spaces * space / 2.0

    private fun scoreOfEvents(vararg events: Event) = scoreOf(listOf(monophonicMeasure(0, *events)))
    private fun glyphsOf(result: ScoreLayoutResult): List<Glyph> = result.system(0).glyphs
    private fun beamSlope(beam: Glyph): Double? =
        beam.text?.removePrefix("s:")?.toDoubleOrNull()?.div(1000.0)

    private fun columnOf(vararg events: Event, onset: Long = 0L): LayoutColumn {
        val layoutEvents = events.mapIndexed { index, event ->
            LayoutEvent(source = event, linear_indices = listOf(index), fingering = null)
        }
        return LayoutColumn(
            events = layoutEvents,
            is_measure_start = true,
            absolute_onset_tick = onset,
        )
    }

    // ── 时值/方向原语 ──────────────────────────────────────────────────────

    @Test
    fun duration_to_basic_note_value_and_dotted_round_down() {
        assertEquals(NoteValue.WHOLE, Rhythm.valueOf(1920L, TPQ))
        assertEquals(NoteValue.HALF, Rhythm.valueOf(960L, TPQ))
        assertEquals(NoteValue.QUARTER, Rhythm.valueOf(480L, TPQ))
        assertEquals(NoteValue.EIGHTH, Rhythm.valueOf(240L, TPQ))
        assertEquals(NoteValue.SIXTEENTH, Rhythm.valueOf(120L, TPQ))
        assertEquals(NoteValue.THIRTY_SECOND, Rhythm.valueOf(60L, TPQ))
        assertEquals(NoteValue.SIXTY_FOURTH, Rhythm.valueOf(30L, TPQ))
        // 附点四分 720 → 四分；附点八分 360 → 八分（附点本身不在本批）。
        assertEquals(NoteValue.QUARTER, Rhythm.valueOf(720L, TPQ))
        assertEquals(NoteValue.EIGHTH, Rhythm.valueOf(360L, TPQ))
        // 0 tick（装饰音/缺时值）不猜时值。
        assertNull(Rhythm.valueOf(0L, TPQ))
    }

    @Test
    fun durations_below_sixty_fourth_map_to_128_through_1024() {
        // 1024 分需要 TPQ 是 256 的整数倍：3840 时 128 分=120、256 分=60、
        // 512 分=30、1024 分=15 tick；比 1024 分更短的时值也封顶到 1024 分。
        assertEquals(NoteValue.HUNDRED_TWENTY_EIGHTH, Rhythm.valueOf(120L, 3840))
        assertEquals(NoteValue.TWO_HUNDRED_FIFTY_SIXTH, Rhythm.valueOf(60L, 3840))
        assertEquals(NoteValue.FIVE_HUNDRED_TWELFTH, Rhythm.valueOf(30L, 3840))
        assertEquals(NoteValue.THOUSAND_TWENTY_FOURTH, Rhythm.valueOf(15L, 3840))
        assertEquals(NoteValue.THOUSAND_TWENTY_FOURTH, Rhythm.valueOf(1L, 3840))
    }

    @Test
    fun notes_below_sixty_fourth_emit_their_own_flag_tokens() {
        val expected = mapOf(
            120L to "hundred_twenty_eighth_up",
            60L to "two_hundred_fifty_sixth_up",
            30L to "five_hundred_twelfth_up",
            15L to "thousand_twenty_fourth_up",
        )
        for ((duration, token) in expected) {
            val score = scoreOf(
                listOf(monophonicMeasure(0, event("n", 0, duration = duration, midi = 60), duration = 480L)),
                ticksPerQuarter = 3840,
            )
            val glyphs = glyphsOf(buildLayout(score))
            assertEquals(token, glyphs.single { it.kind == "flag" }.text, "duration=$duration 的符尾 token")
            assertEquals(1, glyphs.count { it.kind == "stem" })
        }
    }

    @Test
    fun default_direction_uses_middle_line_and_farthest_chord_side() {
        // 5 线谱中线是半 space 步 4。
        assertEquals(StemDirection.UP, Rhythm.defaultDirection(listOf(0), 4))
        assertEquals(StemDirection.DOWN, Rhythm.defaultDirection(listOf(8), 4))
        assertEquals(StemDirection.DOWN, Rhythm.defaultDirection(listOf(4), 4))
        // C4(-2)+E5(7)：下方离中线 6，上方离中线 3 → 向上。
        assertEquals(StemDirection.UP, Rhythm.defaultDirection(listOf(-2, 7), 4))
        // C4(-2)+G5(10)：下方 6、上方 6，相等 → 向下。
        assertEquals(StemDirection.DOWN, Rhythm.defaultDirection(listOf(-2, 10), 4))
    }

    // ── 单音符干与空心符头 ─────────────────────────────────────────────────

    @Test
    fun quarter_notes_get_stems_with_default_directions_and_no_flags() {
        val low = event("low", 0, onset = 0, midi = 60)
        val high = event("high", 0, onset = QUARTER, midi = 76)
        val result = buildLayout(scoreOfEvents(low, high))
        val glyphs = glyphsOf(result)
        val stems = glyphs.filter { it.kind == "stem" }
        assertEquals(2, stems.size, "两个四分音符各一根符干")
        assertTrue(glyphs.none { it.kind == "flag" }, "四分音符没有符尾")

        val lowX = result.eventX(0)
        val highX = result.eventX(1)
        val lowHead = glyphs.single { it.kind == "notehead" && it.event_linear_index == 0 }
        val highHead = glyphs.single { it.kind == "notehead" && it.event_linear_index == 1 }
        val lowCenter = lowHead.y + lowHead.height / 2.0
        val highCenter = highHead.y + highHead.height / 2.0
        val lowStem = stems.single { it.event_linear_index == 0 }
        val highStem = stems.single { it.event_linear_index == 1 }

        // 低音（中线以下）向上：符干贴在符头右缘，从符头中心再伸 3.5 space。
        assertEquals(lowX + noteheadHalf - stemThickness, lowStem.x, 1e-9)
        assertEquals(lowCenter - rules.stem_length_spaces * space, lowStem.y, 1e-9)
        assertEquals(rules.stem_length_spaces * space, lowStem.height, 1e-9)
        // 高音（中线以上）向下：贴在符头左缘，从符头中心向下伸 3.5 space。
        assertEquals(highX - noteheadHalf, highStem.x, 1e-9)
        assertEquals(highCenter, highStem.y, 1e-9)
        assertEquals(rules.stem_length_spaces * space, highStem.height, 1e-9)
    }

    @Test
    fun explicit_stem_direction_overrides_the_default() {
        // C4 默认向上；显式向下后符干在左缘向下，八分符尾也必须是 down 变体。
        val low = event("low", 0, onset = 0, duration = 240L, midi = 60)
            .copy(stem_direction = StemDirection.DOWN)
        val result = buildLayout(scoreOfEvents(low))
        val glyphs = glyphsOf(result)
        val head = glyphs.single { it.kind == "notehead" }
        val headCenter = head.y + head.height / 2.0
        val stem = glyphs.single { it.kind == "stem" }
        assertEquals(result.eventX(0) - noteheadHalf, stem.x, 1e-9)
        assertEquals(headCenter, stem.y, 1e-9)
        assertEquals("eighth_down", glyphs.single { it.kind == "flag" }.text)
    }

    @Test
    fun half_and_whole_heads_are_open_and_whole_has_no_stem() {
        val whole = glyphsOf(buildLayout(scoreOfEvents(event("w", 0, duration = 1920L))))
        assertEquals("whole", whole.single { it.kind == "notehead" }.text)
        assertTrue(whole.none { it.kind == "stem" }, "全音符没有符干")

        val half = glyphsOf(buildLayout(scoreOfEvents(event("h", 0, duration = 960L))))
        assertEquals("half", half.single { it.kind == "notehead" }.text)
        assertEquals(1, half.count { it.kind == "stem" }, "二分音符有符干")
    }

    @Test
    fun eighth_sixteenth_thirty_second_and_sixty_fourth_emit_their_flag_tokens() {
        val expected = mapOf(
            240L to "eighth_up",
            120L to "sixteenth_up",
            60L to "thirty_second_up",
            30L to "sixty_fourth_up",
        )
        for ((duration, token) in expected) {
            val glyphs = glyphsOf(
                buildLayout(scoreOfEvents(event("n", 0, duration = duration, midi = 60))),
            )
            assertEquals(1, glyphs.count { it.kind == "stem" }, "duration=$duration 应有符干")
            assertEquals(token, glyphs.single { it.kind == "flag" }.text, "duration=$duration 的符尾 token")
        }
    }

    @Test
    fun dotted_durations_reuse_the_underlying_note_value() {
        // 附点四分：仍有符干、无符尾；附点八分：一层符尾。
        val dottedQuarter = glyphsOf(buildLayout(scoreOfEvents(event("dq", 0, duration = 720L))))
        assertEquals(1, dottedQuarter.count { it.kind == "stem" })
        assertTrue(dottedQuarter.none { it.kind == "flag" })

        val dottedEighth = glyphsOf(buildLayout(scoreOfEvents(event("de", 0, duration = 360L))))
        assertEquals("eighth_up", dottedEighth.single { it.kind == "flag" }.text)
    }

    @Test
    fun chord_column_shares_one_stem_and_one_flag() {
        val low = event("l", 0, onset = 0, duration = 240L, midi = 60, chordId = "c1")
        val high = event("h", 0, onset = 0, duration = 240L, midi = 72, chordId = "c1")
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(low, high)))
        assertEquals(1, glyphs.count { it.kind == "stem" }, "同列和弦共用一根符干")
        assertEquals(1, glyphs.count { it.kind == "flag" }, "同列和弦共用一个符尾")
    }

    @Test
    fun rests_do_not_get_stems_or_flags() {
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(event("r", 0, duration = 240L, rest = true))))
        assertTrue(glyphs.none { it.kind == "stem" })
        assertTrue(glyphs.none { it.kind == "flag" })
    }

    @Test
    fun annotation_level_none_still_emits_rhythm_glyphs() {
        // 音符/符干/符尾决定节奏，不是指法提示；NONE 只隐藏六线谱标记。
        val score = scoreOfEvents(event("n", 0, duration = 240L, midi = 60))
        val none = glyphsOf(buildLayout(score, annotation = AnnotationLevel.NONE))
        assertEquals(1, none.count { it.kind == "stem" })
        assertEquals(1, none.count { it.kind == "flag" })
    }

    // ── 符杠组 ─────────────────────────────────────────────────────────────

    @Test
    fun two_beamed_eighths_have_one_primary_beam_and_no_flags() {
        val first = event("a", 0, onset = 0, duration = 240L, midi = 60)
            .copy(beam_group_id = "b1")
        // 同音高：L-D6f 之后等高符杠应保持零斜率，几何与 L-D6b 完全一致。
        val second = event("b", 0, onset = 240L, duration = 240L, midi = 60)
            .copy(beam_group_id = "b1")
        val result = buildLayout(scoreOfEvents(first, second))
        val glyphs = glyphsOf(result)
        val stems = glyphs.filter { it.kind == "stem" }.sortedBy { it.x }
        assertEquals(2, stems.size)
        assertTrue(glyphs.none { it.kind == "flag" }, "成杠的八分不逐音符尾")
        val beam = glyphs.single { it.kind == "beam" }
        val thickness = rules.beam_thickness_spaces * space

        // 符杠横跨首末符干的外缘（上符干在符头右缘，最右到右缘）。
        val firstX = result.eventX(0) + noteheadHalf - stemThickness
        val lastX = result.eventX(1) + noteheadHalf
        assertEquals(firstX, beam.x, 1e-9)
        assertEquals(lastX - firstX, beam.width, 1e-9)
        assertEquals(thickness, beam.height, 1e-9)

        val heads = glyphs.filter { it.kind == "notehead" }
        val highestCenter = heads.minOf { it.y + it.height / 2.0 }
        assertEquals(highestCenter - rules.stem_length_spaces * space, beam.y, 1e-9)
        // 两根符干都收在符杠内缘（上符干顶 = 符杠下缘）；组的最高音决定共同高度。
        for (stem in stems) {
            assertEquals(beam.y + thickness, stem.y, 1e-9)
        }
    }

    // ── 斜符杠（L-D6f） ─────────────────────────────────────────────────────

    @Test
    fun sloped_beam_follows_first_and_last_note_while_stems_keep_standard_length() {
        // C4→E4，符干向上；符杠应沿两音的符干端点向右上倾斜（canvas y 减小）。
        val first = event("a", 0, onset = 0, duration = 240L, midi = 60)
            .copy(beam_group_id = "slope", stem_direction = StemDirection.UP)
        val second = event("b", 0, onset = 240L, duration = 240L, midi = 64)
            .copy(beam_group_id = "slope", stem_direction = StemDirection.UP)
        val result = buildLayout(scoreOfEvents(first, second))
        val glyphs = glyphsOf(result)
        val beam = glyphs.single { it.kind == "beam" }
        val firstStem = glyphs.single { it.kind == "stem" && it.event_linear_index == 0 }
        val secondStem = glyphs.single { it.kind == "stem" && it.event_linear_index == 1 }
        val firstHead = glyphs.single { it.kind == "notehead" && it.event_linear_index == 0 }
        val secondHead = glyphs.single { it.kind == "notehead" && it.event_linear_index == 1 }
        val stemLength = rules.stem_length_spaces * space
        val firstDesired = firstHead.y + firstHead.height / 2.0 - stemLength
        val secondDesired = secondHead.y + secondHead.height / 2.0 - stemLength
        val expectedSlope = (secondDesired - firstDesired) / (secondStem.x - firstStem.x)
        val slope = beamSlope(beam)

        assertTrue(slope != null && slope < 0.0, "上符干从低到高应向右上倾斜，实际 token=${beam.text}")
        assertEquals(expectedSlope, slope, 0.001)
        // 首音是组首且无中间音，平移量为 0：左端外缘就是首音的 desired 高度。
        assertEquals(firstDesired, beam.y, 1e-9)
        // 符干端点贴在斜符杠的下缘（外缘 + 符杠粗），不是固定在水平线上。
        assertEquals(beam.y + rules.beam_thickness_spaces * space, firstStem.y, 1e-9)
        val secondOuter = beam.y + slope * (secondStem.x - beam.x)
        assertEquals(
            secondOuter + rules.beam_thickness_spaces * space,
            secondStem.y,
            0.02,
            "第二根符干顶必须跟随斜符杠的下缘",
        )
        assertEquals(rules.beam_thickness_spaces * space, beam.height, 1e-9)
    }

    @Test
    fun beam_slope_is_clamped_by_the_rule() {
        // C4→C6 的落差远超每 space 0.5 space 的默认上限；符杠斜度必须被夹住。
        val first = event("a", 0, onset = 0, duration = 240L, midi = 60)
            .copy(beam_group_id = "steep", stem_direction = StemDirection.UP)
        val second = event("b", 0, onset = 240L, duration = 240L, midi = 84)
            .copy(beam_group_id = "steep", stem_direction = StemDirection.UP)
        val beam = glyphsOf(buildLayout(scoreOfEvents(first, second))).single { it.kind == "beam" }
        assertEquals(
            -rules.beam_slope_limit_spaces_per_space,
            beamSlope(beam)!!,
            0.001,
            "超限斜率应夹到规则上限（符号保留）",
        )
    }

    @Test
    fun zero_slope_rule_keeps_legacy_horizontal_beam() {
        val rules = rules.copy(
            rules_version = "test-horizontal-beam",
            beam_slope_limit_spaces_per_space = 0.0,
        )
        val first = event("a", 0, onset = 0, duration = 240L, midi = 60)
            .copy(beam_group_id = "flat", stem_direction = StemDirection.UP)
        val second = event("b", 0, onset = 240L, duration = 240L, midi = 64)
            .copy(beam_group_id = "flat", stem_direction = StemDirection.UP)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(first, second), rules = rules))
        val beam = glyphs.single { it.kind == "beam" }
        assertNull(beam.text, "斜率上限为 0 时退回 L-D6b 的水平符杠 token=null")
        val stems = glyphs.filter { it.kind == "stem" }
        assertTrue(stems.all { it.y == beam.y + rules.beam_thickness_spaces * rules.space_px })
    }

    @Test
    fun interior_high_note_raises_sloped_beam_so_no_stem_becomes_short() {
        // 两端 C4/D4 决定一个浅斜度，但中间 C6 的符干要求把整条斜线整体上移。
        val first = event("a", 0, onset = 0, duration = 240L, midi = 60)
            .copy(beam_group_id = "interior", stem_direction = StemDirection.UP)
        val middle = event("b", 0, onset = 240L, duration = 240L, midi = 84)
            .copy(beam_group_id = "interior", stem_direction = StemDirection.UP)
        val last = event("c", 0, onset = 480L, duration = 240L, midi = 62)
            .copy(beam_group_id = "interior", stem_direction = StemDirection.UP)
        val result = buildLayout(scoreOfEvents(first, middle, last))
        val glyphs = glyphsOf(result)
        val beam = glyphs.single { it.kind == "beam" }
        val middleStem = glyphs.single { it.kind == "stem" && it.event_linear_index == 1 }
        val middleHead = glyphs.single { it.kind == "notehead" && it.event_linear_index == 1 }
        val stemLength = rules.stem_length_spaces * space
        val thickness = rules.beam_thickness_spaces * space
        val middleDesired = middleHead.y + middleHead.height / 2.0 - stemLength
        assertEquals(
            middleDesired + thickness,
            middleStem.y,
            1e-9,
            "最高的中间音必须正好以标准长度接到斜符杠（否则其符干会被斜线切短）",
        )
        for (stem in glyphs.filter { it.kind == "stem" }) {
            val head = glyphs.single {
                it.kind == "notehead" && it.event_linear_index == stem.event_linear_index
            }
            val bottom = head.y + head.height / 2.0
            assertTrue(bottom - stem.y >= stemLength - thickness - 1e-9, "所有符干都不短于标准长度")
        }
    }

    @Test
    fun downward_beams_slope_to_the_lower_last_note() {
        // G5→C5，符干向下；符杠在音符下方，应向右下倾斜（canvas y 增大）。
        val first = event("a", 0, onset = 0, duration = 240L, midi = 79)
            .copy(beam_group_id = "down", stem_direction = StemDirection.DOWN)
        val second = event("b", 0, onset = 240L, duration = 240L, midi = 70)
            .copy(beam_group_id = "down", stem_direction = StemDirection.DOWN)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(first, second)))
        val beam = glyphs.single { it.kind == "beam" }
        val slope = beamSlope(beam)
        assertTrue(slope != null && slope > 0.0, "下符干从高到低应向右下倾斜，实际 token=${beam.text}")
        val stems = glyphs.filter { it.kind == "stem" }.sortedBy { it.x }
        val thickness = rules.beam_thickness_spaces * space
        // DOWN 的 beam.y 是上缘；符干底贴在符杠上缘，随斜度变化。
        assertEquals(beam.y, stems.first().let { it.y + it.height }, 1e-9)
        val secondStem = stems.last()
        val secondTop = beam.y + slope * (secondStem.x - beam.x)
        // token 的斜率是千分比整数；与排版层内部精确值差 ≤ 0.05 px（100 px 宽时）。
        assertEquals(secondTop, secondStem.y + secondStem.height, 0.05)
    }

    @Test
    fun sixteenth_beam_group_has_two_full_width_beams() {
        val events = (0 until 4).map { index ->
            event("n$index", 0, onset = index * 120L, duration = 120L, midi = 60 + index)
                .copy(beam_group_id = "sixteenths")
        }
        val result = buildLayout(scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray()))))
        val glyphs = glyphsOf(result)
        val beams = glyphs.filter { it.kind == "beam" }.sortedBy { it.y }
        assertEquals(2, beams.size, "十六分音符两层符杠")
        assertTrue(glyphs.none { it.kind == "flag" })
        assertEquals(beams[0].x, beams[1].x, 1e-9)
        assertEquals(beams[0].width, beams[1].width, 1e-9)
        assertEquals(
            rules.beam_thickness_spaces * space + rules.beam_gap_spaces * space,
            beams[1].y - beams[0].y,
            1e-9,
            "第二层符杠在首层下方一个符杠高 + 净空",
        )
    }

    @Test
    fun mixed_group_secondary_beam_covers_only_the_sixteenths() {
        val first = event("a", 0, onset = 0, duration = 120L, midi = 60)
            .copy(beam_group_id = "mixed")
        val second = event("b", 0, onset = 120L, duration = 120L, midi = 62)
            .copy(beam_group_id = "mixed")
        val third = event("c", 0, onset = 240L, duration = 240L, midi = 64)
            .copy(beam_group_id = "mixed")
        val result = buildLayout(scoreOfEvents(first, second, third))
        val glyphs = glyphsOf(result)
        val beams = glyphs.filter { it.kind == "beam" }.sortedBy { it.y }
        val stems = glyphs.filter { it.kind == "stem" }.sortedBy { it.x }
        assertEquals(2, beams.size, "十六分两层、八分一层 → 两条符杠")
        assertEquals(3, stems.size)
        // 主符杠跨全组三根符干；次层只跨前两根十六分。
        val fullWidth = stems.last().x + stemThickness - stems.first().x
        val secondaryWidth = stems[1].x + stemThickness - stems[0].x
        assertEquals(fullWidth, beams[0].width, 1e-9)
        assertEquals(stems.first().x, beams[0].x, 1e-9)
        assertEquals(secondaryWidth, beams[1].width, 1e-9)
        assertEquals(stems.first().x, beams[1].x, 1e-9)
        assertTrue(secondaryWidth < fullWidth)
        assertTrue(glyphs.none { it.kind == "flag" })
    }

    // ── L-D6k：符杠短桩缺口 ────────────────────────────────────────────────

    /** 窄间距下相邻列间距正好落回 1.5 space 的最小宽度下限，短桩长度会被缺口压缩。 */
    private val tightBeamRules = LayoutRules(
        minimum_note_spacing_spaces = 0.5,
        quarter_note_extra_spacing_spaces = 0.0,
    )

    /** 十六分–八分–十六分：次层只有两根指向中间八分符干的短桩。 */
    private fun stubScore() = scoreOfEvents(
        event("a", 0, onset = 0, duration = 120L, midi = 64).copy(beam_group_id = "stubs"),
        event("b", 0, onset = 120L, duration = 240L, midi = 66).copy(beam_group_id = "stubs"),
        event("c", 0, onset = 360L, duration = 120L, midi = 67).copy(beam_group_id = "stubs"),
    )

    @Test
    fun partial_beam_stubs_leave_a_gap_to_the_adjacent_stem() {
        val glyphs = glyphsOf(buildLayout(stubScore(), rules = tightBeamRules))
        val beams = glyphs.filter { it.kind == "beam" }
        val stems = glyphs.filter { it.kind == "stem" }.sortedBy { it.x }
        assertEquals(3, stems.size)
        val primary = beams.maxByOrNull { it.width }!!
        val stubs = beams.filter { it !== primary }.sortedBy { it.x }
        assertEquals(2, stubs.size, "主符杠 + 组首/组尾两根次层短桩")
        val gap = tightBeamRules.beam_stub_gap_spaces * space
        assertEquals(stems.first().x, primary.x, 1e-9, "主符杠仍从首符干连到末符干")
        assertEquals(stems.last().x + stemThickness, primary.x + primary.width, 1e-9)
        val rightStub = stubs.first()
        val leftStub = stubs.last()
        assertEquals(stems.first().x, rightStub.x, 1e-9)
        assertEquals(stems[1].x - gap, rightStub.x + rightStub.width, 1e-9, "组首短桩停在八分符干前一个缺口")
        assertEquals(stems[1].x + stemThickness + gap, leftStub.x, 1e-9, "组尾短桩从八分符干后一个缺口开始")
        assertEquals(stems.last().x + stemThickness, leftStub.x + leftStub.width, 1e-9)
        assertEquals(1.0 * space, rightStub.width, 1e-9, "1.25 − 0.25 = 1.0 space")
        assertEquals(1.0 * space, leftStub.width, 1e-9)
        assertTrue(
            rightStub.width < rules.beam_stub_width_spaces * space,
            "窄间距下短桩必须比规则原长短",
        )
    }

    @Test
    fun default_spacing_keeps_the_full_stub_length() {
        val glyphs = glyphsOf(buildLayout(stubScore()))
        val beams = glyphs.filter { it.kind == "beam" }
        val primary = beams.maxByOrNull { it.width }!!
        val stubs = beams.filter { it !== primary }.sortedBy { it.x }
        assertEquals(2, stubs.size)
        val stubLength = rules.beam_stub_width_spaces * space
        val gap = rules.beam_stub_gap_spaces * space
        val stems = glyphs.filter { it.kind == "stem" }.sortedBy { it.x }
        stubs.forEach { assertEquals(stubLength, it.width, 1e-9, "默认间距下短桩保持 1.25 space") }
        assertEquals(stems.first().x, stubs.first().x, 1e-9)
        assertTrue(
            stems[1].x - (stubs.first().x + stubs.first().width) >= gap - 1e-9,
            "默认间距下短桩自由端离八分符干的缺口已大于规则下限",
        )
        assertTrue(
            stubs.last().x - (stems[1].x + stemThickness) >= gap - 1e-9,
        )
    }

    @Test
    fun isolated_middle_stub_points_left_and_keeps_its_gap() {
        // 八分–十六分–八分：中间十六分的次层短桩孤立，沿用旧方向向左。
        val score = scoreOfEvents(
            event("a", 0, onset = 0, duration = 240L, midi = 64).copy(beam_group_id = "g"),
            event("b", 0, onset = 240L, duration = 120L, midi = 66).copy(beam_group_id = "g"),
            event("c", 0, onset = 360L, duration = 240L, midi = 67).copy(beam_group_id = "g"),
        )
        val glyphs = glyphsOf(buildLayout(score, rules = tightBeamRules))
        val beams = glyphs.filter { it.kind == "beam" }
        val primary = beams.maxByOrNull { it.width }!!
        val stub = beams.single { it !== primary }
        val stems = glyphs.filter { it.kind == "stem" }.sortedBy { it.x }
        val gap = tightBeamRules.beam_stub_gap_spaces * space
        assertEquals(3, stems.size)
        assertEquals(stems[1].x + stemThickness, stub.x + stub.width, 1e-9, "孤立短桩从中间符干向左伸")
        assertEquals(stems[0].x + stemThickness + gap, stub.x, 1e-9, "短桩自由端在前一根符干右侧留缺口")
        assertEquals(1.0 * space, stub.width, 1e-9)
    }

    @Test
    fun stub_is_omitted_when_the_gap_leaves_no_room() {
        val rule = tightBeamRules.copy(
            beam_stub_gap_spaces = 1.6,
            rules_version = "test-stub-gap-omitted",
        )
        val glyphs = glyphsOf(buildLayout(stubScore(), rules = rule))
        assertEquals(1, glyphs.count { it.kind == "beam" }, "缺口放不下时两根短桩都省略，只剩主符杠")
        assertEquals(3, glyphs.count { it.kind == "stem" })
        assertTrue(glyphs.filter { it.kind == "beam" }.all { it.width > 0.0 })
    }

    @Test
    fun negative_stub_gap_is_rejected() {
        assertFailsWith<IllegalArgumentException> {
            LayoutRules(beam_stub_gap_spaces = -0.1)
        }
    }

    @Test
    fun stub_gap_rule_participates_in_the_layout_cache_key() {
        val a = buildLayout(
            stubScore(),
            rules = tightBeamRules.copy(beam_stub_gap_spaces = 0.0, rules_version = "test-gap-a"),
        )
        val b = buildLayout(
            stubScore(),
            rules = tightBeamRules.copy(beam_stub_gap_spaces = 0.5, rules_version = "test-gap-a"),
        )
        assertNotEquals(a.layout_id, b.layout_id, "同一 rules_version 下短桩缺口变化也必须换 layout_id")
    }

    @Test
    fun invalid_beam_group_falls_back_to_individual_flags() {
        // 组里混入四分音符：整组不成杠，八分退回逐音符尾（四分本来就没有符尾）。
        val a = event("a", 0, onset = 0, duration = 240L, midi = 60).copy(beam_group_id = "bad")
        val b = event("b", 0, onset = 240L, duration = 240L, midi = 62).copy(beam_group_id = "bad")
        val c = event("c", 0, onset = 480L, duration = 480L, midi = 64).copy(beam_group_id = "bad")
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(a, b, c)))
        assertTrue(glyphs.none { it.kind == "beam" }, "无效组不能画符杠")
        assertEquals(2, glyphs.count { it.kind == "flag" }, "两个八分退回逐音符尾")
        assertEquals(3, glyphs.count { it.kind == "stem" })
    }

    @Test
    fun single_note_beam_group_falls_back_to_a_flag() {
        val only = event("only", 0, duration = 240L, midi = 60).copy(beam_group_id = "alone")
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(only)))
        assertTrue(glyphs.none { it.kind == "beam" }, "单列组不算有效符杠组")
        assertEquals(1, glyphs.count { it.kind == "flag" }, "单列组必须有逐音符尾")
    }

    // ── 断行禁断 ────────────────────────────────────────────────────────────

    @Test
    fun valid_beam_group_blocks_a_system_break_between_its_columns() {
        val first = columnOf(
            event("a", 0, onset = 0, duration = 240L, midi = 60).copy(beam_group_id = "b"),
            onset = 0L,
        )
        val second = columnOf(
            event("b", 0, onset = 240L, duration = 240L, midi = 62).copy(beam_group_id = "b"),
            onset = 240L,
        )
        val third = columnOf(
            event("c", 0, onset = 480L, duration = 480L, midi = 64),
            onset = 480L,
        )
        val blocked = blockedBoundaries(listOf(first, second, third), TPQ)
        assertTrue(blocked[1], "符杠组内两列之间禁止断行")
        assertTrue(!blocked[2], "符杠组之后的小节线仍可断行")
    }

    @Test
    fun invalid_beam_group_does_not_block_a_system_break() {
        // 四分音符组成的组不成杠，不应封死断行点。
        val first = columnOf(
            event("a", 0, onset = 0, duration = 480L, midi = 60).copy(beam_group_id = "bad"),
            onset = 0L,
        )
        val second = columnOf(
            event("b", 0, onset = 480L, duration = 480L, midi = 62).copy(beam_group_id = "bad"),
            onset = 480L,
        )
        val blocked = blockedBoundaries(listOf(first, second), TPQ)
        assertTrue(!blocked[1], "无效组不能封死断行")
    }

    // ── 横向模型 ────────────────────────────────────────────────────────────

    private val narrowRules = LayoutRules(
        minimum_note_spacing_spaces = 0.5,
        quarter_note_extra_spacing_spaces = 0.0,
        minimum_event_width_spaces = 0.1,
    )

    @Test
    fun unflagged_eighth_widens_width5_and_right_extent() {
        // E4 在五线谱内，没有加线；避免加线宽 1.7 干扰符尾宽度断言。
        val eighth = event("e", 0, duration = 240L, midi = 64)
        val model = MinWidthModel(narrowRules)
        val metrics = model.metrics(columnOf(eighth))
        assertEquals(1.20 + 1.25, metrics.minWidthSpaces, 1e-9, "符头 + 符尾名义宽度")
        assertEquals(0.60, metrics.extents.leftSpaces, 1e-9)
        assertEquals(0.60 + 1.25, metrics.extents.rightSpaces, 1e-9, "上符干符尾只扩右包络")
    }

    @Test
    fun down_stem_flag_extends_right_by_flag_width_from_the_left_stem() {
        val high = event("h", 0, duration = 240L, midi = 76)
        val metrics = MinWidthModel(narrowRules).metrics(columnOf(high))
        assertEquals(0.60, metrics.extents.leftSpaces, 1e-9)
        // 下符干在符头左缘，旗从杆右侧伸出：−0.60 + 0.125 + 1.25 = 0.775。
        assertEquals(0.775, metrics.extents.rightSpaces, 1e-9)
    }

    @Test
    fun beamed_eighths_do_not_reserve_flag_width_in_spacing() {
        val a = columnOf(
            event("a", 0, onset = 0, duration = 240L, midi = 64).copy(beam_group_id = "b"),
            onset = 0L,
        )
        val b = columnOf(
            event("b", 0, onset = 240L, duration = 240L, midi = 66).copy(beam_group_id = "b"),
            onset = 240L,
        )
        val gaps = SpacingModel(narrowRules, TPQ).gaps(listOf(a, b))
        assertEquals(1.20, gaps[0] / narrowRules.space_px, 1e-9, "成杠八分只按符头半宽和留白")
    }

    @Test
    fun unbeamed_eighths_use_flag_packed_extent_for_spacing() {
        val a = columnOf(event("a", 0, onset = 0, duration = 240L, midi = 64), onset = 0L)
        val b = columnOf(event("b", 0, onset = 240L, duration = 240L, midi = 66), onset = 240L)
        val gaps = SpacingModel(narrowRules, TPQ).gaps(listOf(a, b))
        assertEquals(2.45, gaps[0] / narrowRules.space_px, 1e-9, "右包络 1.85 + 左 0.60 = 2.45")
    }
}
