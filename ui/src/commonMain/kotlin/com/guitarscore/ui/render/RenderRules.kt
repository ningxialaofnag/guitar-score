package com.guitarscore.ui.render

/**
 * 渲染规则集：绘制层**所有**可调阈值集中在这里，绘制函数里不写字面量。
 *
 * 与 `core/layout/LayoutRules` 的分工（两者的边界必须清楚，否则又会出第二套几何）：
 *
 * | 问题 | 谁定 |
 * |---|---|
 * | 一个事件画在哪个 x | `LayoutResult` / `SystemLayout.event_x`（F-04，渲染层只读） |
 * | 字形包围盒在哪、多大 | `Glyph.x/y/width/height`（排版层产出，左上角 + 字号） |
 * | 线画多粗、墨迹怎么对齐到包围盒、字形用哪个码位、颜色 | 本对象 |
 *
 * 也就是说这里只有「**怎么落笔**」，没有「**画在哪里**」。任何在这里出现
 * 「按序号/按时间/按总宽算 x」的字段都意味着 F-04 被破坏。
 *
 * 单位：除标注 `_device_px` 的以外，全部以 staff space 为单位（与 [LayoutRules] 一致），
 * 具体像素值 = space × 系数。这样换线距（1.50 → 2.88 mm）时渲染规则不用改。
 *
 * @property music_em_spaces SMuFL 谱表级符号的 em 高度（space）。**1 em = 4 space** 是
 *   SMuFL 的约定，也是 spike 实测的落地值；谱号/符头/休止符用它。
 * @property text_em_spaces 文字级符号（圈号、pima）的 em 高度（space）。SMuFL 里
 *   fingering 圈号属于「文字级」，按 1 em ≈ 1.35 space 画才和五线谱比例合眼；
 *   这与谱表级的 4 space 是**两套尺度**，混用会把圈号画大 3 倍（spike §2.3 的坑）。
 *   注意：正常路径优先用 `Glyph.height`（契约规定它等于字号），本字段只作兜底。
 * @property min_stroke_device_px 最小笔宽（设备像素）。线距很小时（1.50 mm 的谱线只有
 *   0.66 逻辑 px），不设下限会在非整数倍缩放下断线。
 * @property cut_string_line_under_fret 品位数字背后是否断开弦线（制谱惯例）。断口宽度
 *   由 [fret_hole_padding_spaces] 控制。
 * @property fret_digit_outline 品位数字的白底断口外是否再描一圈深色细边。
 *   **默认关闭**：用户明确反馈方框很别扭；数字只靠弦线断口（白底）浮出来，
 *   不再加方框。字段保留给需要描边的场景，但产品默认不启用。
 * @property fret_digit_outline_stroke_spaces 品位数字描边的笔宽（space）。
 * @property show_tab_rhythm 是否绘制六线谱自身的节奏字形（符干/符尾/符杠）。默认开
 *   （整改 A-2「留开关可关」）；关闭只影响渲染，排版仍保留这些字形与预留的纵向空间。
 * @property arc_stroke_spaces 延音线/连音线弧的笔宽（space），默认 0.10。排版层只给
 *   弧的端点与拱高（glyph 盒 + text），笔宽属于「怎么落笔」，因此放在这里。
 * @property grace_slash_stroke_spaces 装饰音斜杠的笔宽（space），默认 0.09。斜杠的
 *   盒位置/长度来自排版层，这里只管线粗。
 */
data class RenderRules(
    val rules_version: String = DEFAULT_RULES_VERSION,
    val ink: Int = 0xFF141414.toInt(),
    val paper: Int = 0xFFFFFFFF.toInt(),
    val music_em_spaces: Double = 4.0,
    val text_em_spaces: Double = 1.35,
    val min_stroke_device_px: Double = 0.75,
    val cut_string_line_under_fret: Boolean = true,
    val fret_hole_padding_spaces: Double = 0.16,
    val fret_digit_outline: Boolean = false,
    val fret_digit_outline_stroke_spaces: Double = 0.045,
    val show_tab_rhythm: Boolean = true,
    /**
     * 左手标记是否画成圈号：圈由渲染层用矢量圆环画出来，数字用 SMuFL fingering 码位。
     *
     * 为什么要自己画圈：Bravura 的 U+E880..U+E889 是**斜体数字**，不是圈号（实测，
     * 见 docs/handoff/renderer.md 的字体度量表）；Unicode 的 U+2460 那套圈号在正文
     * 字体里没有字形（spike：glyphId = 0 → 豆腐块）。所以「圈号」只能自己合成：
     * 圆环 + 数字，任何字体下都不会退化成豆腐块。
     */
    val finger_ring: Boolean = true,
    /** 圈号圆环的线宽（space）。 */
    val finger_ring_stroke_spaces: Double = 0.055,
    /**
     * 圈内数字（SMuFL fingering 字形）的字号占包围盒的比例。
     *
     * Bravura 的 fingering 数字墨迹只有约 0.383 em（实测 U+E881..E884 高 372–383/1000 em），
     * 旧的 0.78 乘 1.75 space 的盒高后墨迹只有约 0.5 space，放在直径 1.75 space 的圈里
     * 太小；整改 A-2b 反馈后改为 1.75，墨迹约 1.17 space，接近品位数字高度。
     */
    val finger_ring_digit_em_ratio: Double = 1.75,
    /**
     * 没有音乐字体时改用正文数字的字号比例。正文字体数字大写高度约 0.7 em，若也乘 1.75
     * 会撑出圆环，所以单独保留旧值 0.78。
     */
    val finger_ring_fallback_digit_em_ratio: Double = 0.78,
    /** 谱号基线所在线，从**下往上**数第几条（G 谱号 = 2，即第二线 = 五线谱的 G 线）。 */
    val clef_baseline_line_from_bottom: Int = 2,
    /** 无法判断字形高度时的兜底字号（space）。只用于防御性分支。 */
    val fallback_glyph_em_spaces: Double = 1.30,
    val arc_stroke_spaces: Double = 0.10,
    val grace_slash_stroke_spaces: Double = 0.09,
    /**
     * system 里连两条谱线都没有时（空 system / 坏数据）用的兜底 space（逻辑 px）。
     * 1.50 mm × 5.20 px/mm = 7.8，与 `LayoutRules.PAGE` 一致；只为让降级路径有个确定值，
     * 正常路径永远读字形反推的 space。
     */
    val fallback_space_px: Double = 7.8,
) {

    init {
        require(rules_version.isNotBlank()) { "rules_version 不能为空" }
        require(music_em_spaces > 0.0) { "music_em_spaces 必须 > 0" }
        require(text_em_spaces > 0.0) { "text_em_spaces 必须 > 0" }
        require(min_stroke_device_px >= 0.0) { "min_stroke_device_px 不能为负" }
        require(fret_hole_padding_spaces >= 0.0) { "fret_hole_padding_spaces 不能为负" }
        require(fret_digit_outline_stroke_spaces > 0.0) {
            "fret_digit_outline_stroke_spaces 必须 > 0"
        }
        require(clef_baseline_line_from_bottom >= 1) { "谱号基线至少是第 1 条线" }
        require(finger_ring_stroke_spaces >= 0.0) { "圈号线宽不能为负" }
        require(finger_ring_digit_em_ratio in 0.1..2.0) { "圈内音乐字体数字比例必须在 0.1..2.0" }
        require(finger_ring_fallback_digit_em_ratio in 0.1..1.5) {
            "圈内正文字体数字比例必须在 0.1..1.5"
        }
        require(arc_stroke_spaces > 0.0) { "arc_stroke_spaces 必须 > 0" }
        require(grace_slash_stroke_spaces > 0.0) {
            "grace_slash_stroke_spaces 必须 > 0"
        }
    }

    companion object {
        /** 默认规则版本；改任何影响观感的字段都要升版本（视觉回归按它分组）。 */
        const val DEFAULT_RULES_VERSION: String = "render-rules/1.6.0"

        /** 印刷默认：白纸黑墨。浅色界面与所有打印/回归基线继续使用这一套。 */
        val PRINT: RenderRules = RenderRules()

        /**
         * 深色外观的谱面：**黑纸白谱**（用户 2026-12-17 明确口径）。
         *
         * 不只换外壳：纸张是纯黑 #000000，五线谱/六线谱、符头、符干、品位数字、指法
         * 标记和谱面文字全部用纯白 #FFFFFF，不加暖白、米黄或灰蓝色调。`paper` 同时
         * 是品位数字背后断口的填色，所以必须和宿主铺的页面背景是同一个颜色；
         * 对比度 21:1。
         */
        val DARK: RenderRules = RenderRules(
            ink = 0xFFFFFFFF.toInt(),
            paper = 0xFF000000.toInt(),
        )
    }
}
