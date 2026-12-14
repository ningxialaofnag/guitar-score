package com.guitarscore.ui.render

/**
 * SMuFL（Bravura）码位表与降级映射。
 *
 * 为什么渲染层要自己维护这张表：契约里的 `Glyph.text` 给的是**语义内容**（"5"、
 * "2"、"p"）而不是码位——排版层不该知道 Bravura 的私用区码位。把语义翻译成字形是
 * 渲染层的职责，于是码位收敛在这一个文件里。
 *
 * **不要用 U+2460 起的圈号**（①②③④）：spike 实测 Helvetica 里 `glyphId = 0`
 * （.notdef，画出来是豆腐块），而 Bravura 的 U+E881 是真正的圈号数字（glyphId=1716）。
 * 文字级圈号只在没有音乐字体时才降级，降级目标是**普通数字**，不是圈号字符。
 */
object Smufl {

    /** G 谱号（高音谱号）。 */
    const val G_CLEF: String = "\uE050"

    /** 黑符头（四分/八分等实心音符）。 */
    const val NOTEHEAD_BLACK: String = "\uE0A4"

    /** 四分休止符。骨架阶段所有休止符都用它（时值区分属排版层，还没产出）。 */
    const val REST_QUARTER: String = "\uE4E5"

    /** 左手指法圈号的起始码位：fingering0 = U+E880 … fingering9 = U+E889。 */
    const val FINGERING_BASE: Int = 0xE880

    /**
     * 左手圈号码位。手指 1..4 对应 U+E881..U+E884。
     *
     * 越界（非 0..9）返回 null，由调用方降级——不返回空串假装画了。
     */
    fun fingering(finger: Int): String? =
        if (finger in 0..9) (FINGERING_BASE + finger).toChar().toString() else null

    /** 右手手指 → 正文字母。`Glyph.text` 已经是 "p"/"i"/"m"/"a"，这里只做校验归一。 */
    fun rightHand(text: String): String =
        text.trim().lowercase().takeIf { it in VALID_RIGHT_HAND } ?: text.trim().take(1)

    private val VALID_RIGHT_HAND = setOf("p", "i", "m", "a", "e", "c")
}
