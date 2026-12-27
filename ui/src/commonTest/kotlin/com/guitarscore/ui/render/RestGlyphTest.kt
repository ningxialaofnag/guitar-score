package com.guitarscore.ui.render

import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * L-D6e 渲染层：休止符 token → SMuFL，且按字形原点（而不是墨迹中心）落笔。
 *
 * 布局层把字形盒中心放在 SMuFL 原点（全休止符第四线、其余中线）；渲染层只负责把
 * 字形码位画到这个原点。全休止符从原点向下悬挂、二分休止符向上坐，这样二分/全
 * 休止符在同一间里的上下位置才符合制谱惯例。
 */
class RestGlyphTest {

    private val rules = RenderRules.PRINT
    private val font = FakeMusicFont()
    private val renderer = ScoreRenderer(rules, font)

    private fun drawRest(text: String?): RecordingRenderTarget {
        val space = SyntheticSystems.SPACE
        val glyph = Glyph(
            glyph_id = "rest-1",
            kind = "rest",
            x = 20.0,
            y = 10.0,
            width = 1.18 * space,
            height = 0.95 * space,
            text = text,
            event_linear_index = null,
        )
        val system = SyntheticSystems.simple(emptyList(), includeClef = false, extraGlyphs = listOf(glyph))
        val target = RecordingRenderTarget()
        renderer.withTarget(target) { renderer.draw(system, ScoreRenderer.UNIT) }
        return target
    }

    @Test
    fun rest_tokens_map_to_bravura_codepoints() {
        assertEquals(Smufl.REST_WHOLE, Smufl.rest("whole"))
        assertEquals(Smufl.REST_HALF, Smufl.rest("half"))
        assertEquals(Smufl.REST_QUARTER, Smufl.rest("quarter"))
        assertEquals(Smufl.REST_EIGHTH, Smufl.rest("eighth"))
        assertEquals(Smufl.REST_SIXTEENTH, Smufl.rest("sixteenth"))
        assertEquals(Smufl.REST_THIRTY_SECOND, Smufl.rest("thirty_second"))
        assertEquals(Smufl.REST_SIXTY_FOURTH, Smufl.rest("sixty_fourth"))
        assertEquals(Smufl.REST_HUNDRED_TWENTY_EIGHTH, Smufl.rest("hundred_twenty_eighth"))
        assertEquals(Smufl.REST_TWO_HUNDRED_FIFTY_SIXTH, Smufl.rest("two_hundred_fifty_sixth"))
        assertEquals(Smufl.REST_FIVE_HUNDRED_TWELFTH, Smufl.rest("five_hundred_twelfth"))
        assertEquals(Smufl.REST_THOUSAND_TWENTY_FOURTH, Smufl.rest("thousand_twenty_fourth"))
        assertEquals(Smufl.REST_QUARTER, Smufl.rest(null), "旧数据没有 token 时保持四分休止")
        assertEquals(Smufl.REST_QUARTER, Smufl.rest("breve"), "未知值退回四分，不塞 .notdef")
    }

    @Test
    fun each_rest_is_drawn_at_its_smuf_origin_with_ink_centered_horizontally() {
        val cases = listOf(
            "whole" to Smufl.REST_WHOLE,
            "half" to Smufl.REST_HALF,
            "quarter" to Smufl.REST_QUARTER,
            "eighth" to Smufl.REST_EIGHTH,
            "sixteenth" to Smufl.REST_SIXTEENTH,
            "thirty_second" to Smufl.REST_THIRTY_SECOND,
            "sixty_fourth" to Smufl.REST_SIXTY_FOURTH,
            "hundred_twenty_eighth" to Smufl.REST_HUNDRED_TWENTY_EIGHTH,
            "two_hundred_fifty_sixth" to Smufl.REST_TWO_HUNDRED_FIFTY_SIXTH,
            "five_hundred_twelfth" to Smufl.REST_FIVE_HUNDRED_TWELFTH,
            "thousand_twenty_fourth" to Smufl.REST_THOUSAND_TWENTY_FOURTH,
        )
        val space = SyntheticSystems.SPACE
        val expectedCenterX = 20.0 + 1.18 * space / 2.0
        val expectedOriginY = 10.0 + 0.95 * space / 2.0
        cases.forEach { (wire, symbol) ->
            val target = drawRest(wire)
            val op = target.musicTexts().single { it.text == symbol }
            val ink = font.inkBounds(symbol, op.em, FontFace.MUSIC)
            assertEquals(expectedCenterX - ink.centerX, op.x, 1e-12, "$wire 墨迹水平中心 = 盒中心")
            assertEquals(expectedOriginY, op.baselineY, 1e-12, "$wire 基线 = 字形原点 = 盒中心")
            assertEquals(rules.music_em_spaces * space, op.em, 1e-12)
        }
    }

    @Test
    fun legacy_rest_without_text_still_draws_quarter_rest() {
        val target = drawRest(null)
        val op = target.musicTexts().single { it.text == Smufl.REST_QUARTER }
        val ink = font.inkBounds(Smufl.REST_QUARTER, op.em, FontFace.MUSIC)
        val space = SyntheticSystems.SPACE
        assertEquals(20.0 + 1.18 * space / 2.0 - ink.centerX, op.x, 1e-12)
        assertEquals(10.0 + 0.95 * space / 2.0, op.baselineY, 1e-12)
    }
}
