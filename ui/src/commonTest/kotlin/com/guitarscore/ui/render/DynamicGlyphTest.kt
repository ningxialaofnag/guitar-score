package com.guitarscore.ui.render

import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * L-D6i 渲染层：`dynamic` 字形的 token → SMuFL 映射、按盒中心墨迹居中，以及未知自由
 * 文本/无音乐字体时退回正文字体。
 */
class DynamicGlyphTest {

    private val rules = RenderRules.PRINT
    private val font = FakeMusicFont()
    private val space = SyntheticSystems.SPACE
    private val boxX = 30.0
    private val boxY = 120.0
    private val boxWidth = 2.0 * space
    private val boxHeight = 2.4 * space
    private val centerX = boxX + boxWidth / 2.0
    private val centerY = boxY + boxHeight / 2.0

    private fun draw(text: String?, musicFont: FakeMusicFont = font): RecordingRenderTarget {
        val glyph = Glyph(
            glyph_id = "dynamic-1",
            kind = "dynamic",
            x = boxX,
            y = boxY,
            width = boxWidth,
            height = boxHeight,
            text = text,
            event_linear_index = null,
        )
        val system = SyntheticSystems.simple(
            emptyList(),
            includeClef = false,
            extraGlyphs = listOf(glyph),
        )
        val target = RecordingRenderTarget()
        val renderer = ScoreRenderer(rules, musicFont)
        renderer.withTarget(target) { renderer.draw(system, ScoreRenderer.UNIT) }
        return target
    }

    @Test
    fun standard_dynamic_tokens_map_to_smuf_codepoints() {
        assertEquals("\uE520", Smufl.dynamic("p"))
        assertEquals("\uE52B", Smufl.dynamic("pp"))
        assertEquals("\uE52C", Smufl.dynamic("mp"))
        assertEquals("\uE52D", Smufl.dynamic("mf"))
        assertEquals("\uE52F", Smufl.dynamic("ff"))
        assertEquals("\uE530", Smufl.dynamic("fff"))
        assertEquals("\uE539", Smufl.dynamic("sfz"))
        assertEquals(Smufl.dynamic("pp"), Smufl.dynamic(" PP "), "大小写/空白归一")
        assertNull(Smufl.dynamic("cresc."), "未知自由文本不冒充 SMuFL 字形")
        assertNull(Smufl.dynamic(null))
    }

    @Test
    fun known_dynamic_is_drawn_with_music_face_and_ink_centered_on_the_box() {
        val target = draw("mf")
        val op = target.musicTexts().single { it.text == Smufl.dynamic("mf") }
        val ink = font.inkBounds(op.text, op.em, FontFace.MUSIC)
        assertEquals(centerX, op.x + ink.centerX, 1e-12)
        assertEquals(centerY, op.baselineY + ink.centerY, 1e-12)
        assertEquals(rules.music_em_spaces * space, op.em, 1e-12)
    }

    @Test
    fun unknown_dynamic_falls_back_to_text_face() {
        val target = draw("cresc.")
        val op = target.texts.single { it.text == "cresc." }
        assertEquals(FontFace.TEXT, op.face)
        assertEquals(rules.text_em_spaces * space, op.em, 1e-12)
        assertEquals(
            centerX,
            op.x + font.advance("cresc.", op.em, FontFace.TEXT) / 2.0,
            1e-12,
        )
        assertEquals(centerY + font.capHeight(op.em, FontFace.TEXT) / 2.0, op.baselineY, 1e-12)
    }

    @Test
    fun no_music_face_still_draws_the_token_as_text() {
        val textOnly = FakeMusicFont(hasMusicFace = false)
        val target = draw("pp", textOnly)
        val op = target.texts.single { it.text == "pp" }
        assertEquals(FontFace.TEXT, op.face)
    }
}
