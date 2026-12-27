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

    /** 二分符头（空心；全音符也复用这个字形，见 [notehead]）。 */
    const val NOTEHEAD_HALF: String = "\uE0A3"

    /** 全休止符（挂在线 4 下方）。 */
    const val REST_WHOLE: String = "\uE4E3"

    /** 二分休止符（坐在中线 3 上方）。 */
    const val REST_HALF: String = "\uE4E4"

    /** 四分休止符（旧数据/未知 token 的兼容默认值）。 */
    const val REST_QUARTER: String = "\uE4E5"

    const val REST_EIGHTH: String = "\uE4E6"
    const val REST_SIXTEENTH: String = "\uE4E7"
    const val REST_THIRTY_SECOND: String = "\uE4E8"
    const val REST_SIXTY_FOURTH: String = "\uE4E9"
    const val REST_HUNDRED_TWENTY_EIGHTH: String = "\uE4EA"
    const val REST_TWO_HUNDRED_FIFTY_SIXTH: String = "\uE4EB"
    const val REST_FIVE_HUNDRED_TWELFTH: String = "\uE4EC"
    const val REST_THOUSAND_TWENTY_FOURTH: String = "\uE4ED"

    /** 临时记号（SMuFL accidentals 区 U+E260..U+E264）。 */
    const val ACCIDENTAL_FLAT: String = "\uE260"
    const val ACCIDENTAL_NATURAL: String = "\uE261"
    const val ACCIDENTAL_SHARP: String = "\uE262"
    const val ACCIDENTAL_DOUBLE_SHARP: String = "\uE263"
    const val ACCIDENTAL_DOUBLE_FLAT: String = "\uE264"

    /**
     * 拍号数字（SMuFL time signatures 区 U+E080–U+E089）：`'0'` → U+E080、`'4'` → U+E084。
     * 12/8 这类两位数字由渲染层逐字排，不在这里预组合。非数字返回 null。
     */
    fun timeSignatureDigit(digit: Char): String? =
        if (digit in '0'..'9') (TIME_SIGNATURE_BASE + (digit - '0')).toChar().toString() else null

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

    /**
     * 临时记号：排版层的 `Glyph.text` 是契约 `AccidentalDisplay.wire`
     * （natural/sharp/flat/double_sharp/double_flat），这里映射到 SMuFL 码位。
     * 未知值返回 null，由调用方决定降级或跳过（不塞 .notdef）。
     */
    fun accidental(wire: String): String? = when (wire.trim().lowercase()) {
        "flat" -> ACCIDENTAL_FLAT
        "natural" -> ACCIDENTAL_NATURAL
        "sharp" -> ACCIDENTAL_SHARP
        "double_sharp" -> ACCIDENTAL_DOUBLE_SHARP
        "double_flat" -> ACCIDENTAL_DOUBLE_FLAT
        else -> null
    }

    /**
     * 没有音乐字体时的降级符号（正文字体）。U+266D ♭、U+266E ♮、U+266F ♯，
     * 重升/重降用 U+1D12A / U+1D12B；正文字体缺字时会显示豆腐块，但至少不冒充音乐字形。
     */
    fun accidentalFallback(wire: String): String? = when (wire.trim().lowercase()) {
        "flat" -> "\u266D"
        "natural" -> "\u266E"
        "sharp" -> "\u266F"
        "double_sharp" -> "\uD834\uDD2A"
        "double_flat" -> "\uD834\uDD2B"
        else -> null
    }

    /**
     * 符头样式：排版层在 `notehead` 的 `text` 里记 "half"/"whole" 表示空心；空（或
     * 未知值）是实心黑符头。全音符用二分符头字形——Bravura 的 noteheadWhole 宽
     * 1.688 space，会超出排版盒的 1.18 space；二分/全音符的区分由「有没有符干」完成。
     */
    fun notehead(style: String?): String = when (style?.trim()?.lowercase()) {
        "half", "whole" -> NOTEHEAD_HALF
        else -> NOTEHEAD_BLACK
    }

    /**
     * 休止符语义 token → SMuFL 码位（L-D6e，L-D6m 扩到 1024 分）。排版层发 `whole`/
     * `half`/`quarter`/`eighth`/`sixteenth`/`thirty_second`/`sixty_fourth`/
     * `hundred_twenty_eighth`/`two_hundred_fifty_sixth`/`five_hundred_twelfth`/
     * `thousand_twenty_fourth`；null（旧数据）或未知值退回四分休止，不塞 .notdef。
     */
    fun rest(wire: String?): String = when (wire?.trim()?.lowercase()) {
        "whole" -> REST_WHOLE
        "half" -> REST_HALF
        "quarter" -> REST_QUARTER
        "eighth" -> REST_EIGHTH
        "sixteenth" -> REST_SIXTEENTH
        "thirty_second" -> REST_THIRTY_SECOND
        "sixty_fourth" -> REST_SIXTY_FOURTH
        "hundred_twenty_eighth" -> REST_HUNDRED_TWENTY_EIGHTH
        "two_hundred_fifty_sixth" -> REST_TWO_HUNDRED_FIFTY_SIXTH
        "five_hundred_twelfth" -> REST_FIVE_HUNDRED_TWELFTH
        "thousand_twenty_fourth" -> REST_THOUSAND_TWENTY_FOURTH
        else -> REST_QUARTER
    }

    /**
     * 力度语义 token → SMuFL 码位（L-D6i）。排版层发契约原值（"p"/"mf"/"ff"…），
     * 这里按 SMuFL Dynamics 区 U+E520–U+E53D 映射。未知值/自由文本返回 null，由调用方
     * 退回正文字体绘制，不塞 .notdef。
     */
    fun dynamic(wire: String?): String? = when (wire?.trim()?.lowercase()) {
        "p" -> "\uE520"
        "m" -> "\uE521"
        "f" -> "\uE522"
        "r" -> "\uE523"
        "s" -> "\uE524"
        "z" -> "\uE525"
        "n" -> "\uE526"
        "pppppp" -> "\uE527"
        "ppppp" -> "\uE528"
        "pppp" -> "\uE529"
        "ppp" -> "\uE52A"
        "pp" -> "\uE52B"
        "mp" -> "\uE52C"
        "mf" -> "\uE52D"
        "pf" -> "\uE52E"
        "ff" -> "\uE52F"
        "fff" -> "\uE530"
        "ffff" -> "\uE531"
        "fffff" -> "\uE532"
        "ffffff" -> "\uE533"
        "fp" -> "\uE534"
        "fz" -> "\uE535"
        "sf" -> "\uE536"
        "sfp" -> "\uE537"
        "sfpp" -> "\uE538"
        "sfz" -> "\uE539"
        "sfzp" -> "\uE53A"
        "sffz" -> "\uE53B"
        "rf" -> "\uE53C"
        "rfz" -> "\uE53D"
        else -> null
    }

    /**
     * 符尾语义 token → SMuFL 码位。排版层发的 token 形如 "eighth_up"、
     * "sixteenth_down"（排版层内部的时值枚举不在渲染层，token 是两边共同约定的
     * 开放文本）。装饰音符尾的缩放前缀由 `SystemPainter.drawFlag` 剥离后传入。
     * 未知值/方向返回 null，由调用方降级或跳过。
     */
    fun flag(token: String): String? {
        val normalized = token.trim().lowercase()
        val directionUp = when {
            normalized.endsWith("_up") -> true
            normalized.endsWith("_down") -> false
            else -> return null
        }
        val name = normalized.removeSuffix(if (directionUp) "_up" else "_down")
        val base = when (name) {
            "eighth" -> 0xE240
            "sixteenth" -> 0xE242
            "thirty_second" -> 0xE244
            "sixty_fourth" -> 0xE246
            "hundred_twenty_eighth" -> 0xE248
            // L-D6l：装饰音可由契约 <type> 明确为 256th–1024th（常规音符仍只按时值
            // 推到 64th），SMuFL 符尾码位为 E24A/E24C/E24E（奇偶是 up/down）。
            "two_hundred_fifty_sixth" -> 0xE24A
            "five_hundred_twelfth" -> 0xE24C
            "thousand_twenty_fourth" -> 0xE24E
            else -> return null
        }
        return (base + if (directionUp) 0 else 1).toChar().toString()
    }

    private const val TIME_SIGNATURE_BASE = 0xE080

    private val VALID_RIGHT_HAND = setOf("p", "i", "m", "a", "e", "c")
}
