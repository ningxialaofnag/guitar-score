package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * L-D6i：力度记号字形。
 *
 * 覆盖：同列同值去重、同列不同值各发一次；盒中心 = event_x；盒顶在 TAB 节奏之下；
 * 力度不改 `event_x` 与其它字形；下留白按实测撑高，下一行不压到力度；NONE 仍发射；
 * 宽度估算随 token 长度；三个新规则字段的构造校验。
 */
class DynamicsGlyphTest {

    private val rules = LayoutRules.PAGE
    private val space = rules.space_px
    private val viewport = portraitViewport()

    private fun scoreOfEvents(vararg events: Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun note(
        id: String,
        onset: Long,
        dynamics: String? = null,
        midi: Int = 67,
        voice: Int = 0,
        right: String? = "i",
        measure: Int = 0,
    ): Event = event(
        id, measure,
        voiceIndex = voice,
        onset = onset,
        duration = QUARTER,
        midi = midi,
        stringId = 2,
        fret = 3,
        leftFinger = 2,
        rightFinger = right,
    ).copy(dynamics = dynamics)

    private fun dynamicsOf(glyphs: List<Glyph>): List<Glyph> =
        glyphs.filter { it.kind == "dynamic" }

    @Test
    fun same_value_in_a_column_is_emitted_once() {
        // MusicXML 解析把同 onset 的和弦音/多声部都写上同一力度；排版只画一次。
        val score = scoreOf(
            listOf(
                measureOf(
                    0,
                    listOf(
                        listOf(
                            note("a", 0, dynamics = "p", midi = 67).copy(chord_id = "chord"),
                            note("b", 0, dynamics = "p", midi = 64).copy(chord_id = "chord"),
                        ),
                    ),
                ),
            ),
        )
        val dynamics = dynamicsOf(buildLayout(score).system(0).glyphs)
        assertEquals(1, dynamics.size, "同一列相同力度只应画一个字形")
        assertEquals("p", dynamics.single().text)
    }

    @Test
    fun different_values_in_one_column_are_each_emitted() {
        // 两个声部同 onset、力度不同：各画一个，仍共用 event_x。
        val score = scoreOf(
            listOf(
                measureOf(
                    0,
                    listOf(
                        listOf(note("a", 0, dynamics = "p", midi = 67, voice = 0)),
                        listOf(note("b", 0, dynamics = "mf", midi = 60, voice = 1)),
                    ),
                ),
            ),
        )
        val result = buildLayout(score)
        val dynamics = dynamicsOf(result.system(0).glyphs)
        assertEquals(setOf("p", "mf"), dynamics.map { it.text }.toSet())
        assertEquals(2, dynamics.size)
        dynamics.forEach {
            assertEquals(
                result.eventX(0),
                it.x + it.width / 2.0,
                1e-9,
                "力度盒中心仍等于列 x（${it.text}）",
            )
        }
    }

    @Test
    fun dynamic_sits_below_the_tab_rhythm_and_keeps_event_x_center() {
        val result = buildLayout(scoreOfEvents(note("a", 0, dynamics = "mf", right = "i")))
        val glyphs = result.system(0).glyphs
        val tabRhythmBottom = glyphs
            .filter { it.kind == "tab_stem" || it.kind == "tab_flag" || it.kind == "tab_beam" }
            .maxOf { it.y + it.height }
        val dynamic = dynamicsOf(glyphs).single()

        assertEquals(result.eventX(0), dynamic.x + dynamic.width / 2.0, 1e-9)
        assertEquals(rules.dynamic_height_spaces * space, dynamic.height, 1e-9)
        assertEquals(rules.dynamic_width_per_char_spaces * 2 * space, dynamic.width, 1e-9)
        assertEquals(
            tabRhythmBottom + rules.dynamic_gap_below_markers_spaces * space,
            dynamic.y,
            1e-9,
            "力度盒顶应紧跟在六线谱节奏之下，中间留规则间隙",
        )
    }

    @Test
    fun dynamics_do_not_change_event_x_or_any_other_glyph() {
        val plain = buildLayout(scoreOfEvents(note("a", 0), note("b", QUARTER)))
        val withDynamics = buildLayout(
            scoreOfEvents(note("a", 0, dynamics = "p"), note("b", QUARTER, dynamics = "ff")),
        )
        val plainSystem = plain.system(0)
        val dynamicSystem = withDynamics.system(0)

        assertEquals(plainSystem.event_x.toList(), dynamicSystem.event_x.toList(), "event_x 不得改变")
        assertEquals(
            plainSystem.glyphs,
            dynamicSystem.glyphs.filter { it.kind != "dynamic" },
            "力度之外的字形应逐字段保持一致（id 也不变）",
        )
    }

    @Test
    fun system_pitch_grows_so_the_next_system_does_not_overlap_dynamics() {
        // 窄视口强制至少两行；第 1 小节有力度，第二行的 y_top 必须让开它的底边。
        fun fourMeasures(withDynamics: Boolean) = scoreOf(
            (0 until 4).map { measureIndex ->
                measureOf(
                    measureIndex,
                    listOf(
                        (0 until 4).map { beat ->
                            // 每小节第 2 拍给一个不带力度的对照事件，避免整行都被撑高。
                            val dynamics = if (withDynamics && measureIndex == 0 && beat == 0) {
                                "ffff"
                            } else {
                                null
                            }
                            note(
                                "m${measureIndex}e$beat",
                                beat * QUARTER,
                                dynamics = dynamics,
                                midi = 67 - (measureIndex % 3),
                                measure = measureIndex,
                            )
                        },
                    ),
                )
            },
        )
        val narrow = portraitViewport(width = 420.0)
        val plain = buildLayout(fourMeasures(false), viewport = narrow)
        val withDynamics = buildLayout(fourMeasures(true), viewport = narrow)

        assertEquals(plain.system_count, withDynamics.system_count, "加力度不改横向断行")
        assertTrue(withDynamics.system_count >= 2, "窄视口下应有至少两行")

        val systems = (0 until withDynamics.system_count).map { withDynamics.system(it) }
        val first = systems.first { system -> system.glyphs.any { it.kind == "dynamic" } }
        val index = systems.indexOf(first)
        assertTrue(index + 1 < systems.size, "有力度的一行后面应还有下一行")
        val bottom = dynamicsOf(first.glyphs).maxOf { it.y + it.height }
        assertTrue(
            systems[index + 1].y_top >= bottom,
            "下一行 y_top=${systems[index + 1].y_top} 不得压到力度底边 $bottom",
        )

        val plainGap = plain.system(1).y_top - plain.system(0).y_bottom
        val dynamicGap = systems[1].y_top - systems[0].y_bottom
        assertTrue(
            dynamicGap > plainGap + 2.0 * space,
            "力度使下留白按实测撑高：有力度行距 $dynamicGap 应明显大于无力度 $plainGap",
        )
    }

    @Test
    fun dynamics_are_emitted_at_every_annotation_level() {
        val glyphs = buildLayout(
            scoreOfEvents(note("a", 0, dynamics = "f")),
            annotation = AnnotationLevel.NONE,
        ).system(0).glyphs
        val dynamic = dynamicsOf(glyphs).single()
        assertEquals("f", dynamic.text, "力度不是指法提示，NONE 层级仍发射")
    }

    @Test
    fun width_estimate_scales_with_token_length_and_box_height_is_a_rule() {
        val one = dynamicsOf(
            buildLayout(scoreOfEvents(note("a", 0, dynamics = "p"))).system(0).glyphs,
        ).single()
        val three = dynamicsOf(
            buildLayout(scoreOfEvents(note("a", 0, dynamics = "fff"))).system(0).glyphs,
        ).single()
        assertEquals(3.0, three.width / one.width, 1e-12)
        assertEquals(rules.dynamic_height_spaces * space, one.height, 1e-12)
    }

    @Test
    fun new_rule_fields_are_validated() {
        assertFailsWith<IllegalArgumentException> { LayoutRules(dynamic_height_spaces = 0.0) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(dynamic_width_per_char_spaces = 0.0) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(dynamic_gap_below_markers_spaces = -0.1) }
    }
}
