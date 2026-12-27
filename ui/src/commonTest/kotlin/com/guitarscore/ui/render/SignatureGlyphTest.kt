package com.guitarscore.ui.render

import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6j 渲染层：调号（复用临时记号的 SMuFL 映射与墨迹居中）与拍号数字
 * （SMuFL time signature 区、两位数按整组包围盒居中、无音乐字体退回正文）。
 */
class SignatureGlyphTest {

    private val rules = RenderRules.PRINT
    private val font = FakeMusicFont()
    private val space = SyntheticSystems.SPACE

    private fun render(
        kind: String,
        text: String?,
        height: Double,
        musicFont: FakeMusicFont = font,
    ): RecordingRenderTarget {
        val glyph = Glyph(
            glyph_id = "sig-1",
            kind = kind,
            x = 30.0,
            y = 100.0,
            width = 1.8 * space,
            height = height,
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
    fun time_signature_digits_map_to_smuf_time_signature_range() {
        assertEquals("\uE080", Smufl.timeSignatureDigit('0'))
        assertEquals("\uE084", Smufl.timeSignatureDigit('4'))
        assertEquals("\uE089", Smufl.timeSignatureDigit('9'))
        assertNull(Smufl.timeSignatureDigit('x'))
        assertNull(Smufl.timeSignatureDigit('C'))
    }

    @Test
    fun single_time_signature_digit_is_ink_centered_on_the_box() {
        val height = 2.0 * space
        val target = render("time_signature", "4", height)
        val op = target.musicTexts().single { it.text == "\uE084" }
        val centerX = 30.0 + 1.8 * space / 2.0
        val centerY = 100.0 + height / 2.0
        val ink = font.inkBounds(op.text, op.em, FontFace.MUSIC)
        assertEquals(centerX, op.x + ink.centerX, 1e-9)
        assertEquals(centerY, op.baselineY + ink.centerY, 1e-9)
        assertEquals(rules.music_em_spaces * space, op.em, 1e-9)
    }

    @Test
    fun multi_digit_time_signature_is_centered_as_one_group() {
        val height = 2.0 * space
        val target = render("time_signature", "12", height)
        val ops = target.musicTexts().filter {
            it.text == Smufl.timeSignatureDigit('1') || it.text == Smufl.timeSignatureDigit('2')
        }
        assertEquals(2, ops.size, "12 应逐个数字画（SMuFL 没有预组合 12）")
        assertEquals(listOf("\uE081", "\uE082"), ops.map { it.text })
        val centerX = 30.0 + 1.8 * space / 2.0
        val centerY = 100.0 + height / 2.0
        val totalAdvance = ops.sumOf { font.advance(it.text, it.em, FontFace.MUSIC) }
        val first = ops.first()
        val groupLeft = first.x
        val groupRight = first.x + totalAdvance
        assertEquals(centerX, (groupLeft + groupRight) / 2.0, 1e-9, "两位数字按整组墨迹居中")
        val em = rules.music_em_spaces * space
        val ink = font.inkBounds(first.text, em, FontFace.MUSIC)
        assertEquals(centerY, first.baselineY + ink.centerY, 1e-9, "两位数字共用同一基线且垂直居中")
    }

    @Test
    fun time_signature_falls_back_to_text_without_music_face() {
        val textOnly = FakeMusicFont(hasMusicFace = false)
        val height = 2.0 * space
        val target = render("time_signature", "12", height, textOnly)
        val op = target.texts.single { it.face == FontFace.TEXT }
        assertEquals("12", op.text)
        val centerX = 30.0 + 1.8 * space / 2.0
        val centerY = 100.0 + height / 2.0
        assertEquals(centerX, op.x + font.advance("12", op.em, FontFace.TEXT) / 2.0, 1e-9)
        assertEquals(
            centerY + font.capHeight(op.em, FontFace.TEXT) / 2.0,
            op.baselineY,
            1e-9,
        )
        assertEquals(rules.text_em_spaces * space, op.em, 1e-9)
    }

    @Test
    fun key_signature_sharp_uses_music_face_and_is_ink_centered() {
        val height = 2.4 * space
        val target = render("key_signature", "sharp", height)
        val op = target.musicTexts().single { it.text == Smufl.ACCIDENTAL_SHARP }
        val centerX = 30.0 + 1.8 * space / 2.0
        val centerY = 100.0 + height / 2.0
        val ink = font.inkBounds(op.text, op.em, FontFace.MUSIC)
        assertEquals(centerX, op.x + ink.centerX, 1e-9)
        assertEquals(centerY, op.baselineY + ink.centerY, 1e-9)
        assertEquals(rules.music_em_spaces * space, op.em, 1e-9)
    }

    @Test
    fun key_signature_falls_back_to_text_accidental_without_music_face() {
        val textOnly = FakeMusicFont(hasMusicFace = false)
        val target = render("key_signature", "flat", 2.4 * space, textOnly)
        val op = target.texts.single { it.face == FontFace.TEXT }
        assertEquals("\u266D", op.text)
        assertTrue(target.musicTexts().isEmpty())
    }

    @Test
    fun unknown_key_signature_token_is_skipped_not_drawn_as_tofu() {
        val target = render("key_signature", "quarter_tone", 2.4 * space)
        assertTrue(target.texts.isEmpty(), "未知调号 token 不画任何字形")
    }
}
