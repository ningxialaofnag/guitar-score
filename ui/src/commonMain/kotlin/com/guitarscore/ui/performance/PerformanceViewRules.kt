package com.guitarscore.ui.performance

/**
 * 演奏模式（按行放大）**展示层**规则。
 *
 * 与另外两个规则集的分工，边界必须清楚：
 *
 * | 问题 | 谁定 |
 * |---|---|
 * | 线距多大、一行几个小节、怎么分页 | `core/layout/LayoutRules` + `LayoutMode.PERFORMANCE`（**本卡不改**） |
 * | 字形在哪、多大 | `SystemLayout.glyphs`（排版层产出） |
 * | 哪几行可见、当前行怎么居中、上下行淡出多少、滚动多快 | 本对象 |
 *
 * 演奏模式的线距（2.88 mm）来自 `LayoutRules.PERFORMANCE`，不是这里：展示层只消费
 * 已经排好的 `SystemLayout`，不重算任何几何。本对象里的 `*_spaces` 只用于「行间距」
 * 与「高亮带厚度」这类**行与行之间**的装饰，不参与字形定位。
 *
 * 颜色字段是 **RGB**（`0xRRGGBB`），透明度单独给（`*_alpha`）。这样测试能直接断言
 * 「淡出多少」，不必从 ARGB 里反解 alpha；渲染时再合成。
 *
 * @property rules_version 规则版本，只进诊断报告（不参与排版缓存键）。
 * @property neighbor_rows 当前行上下各留几行。**默认 1**（当前 + 上下各一），
 *   与产品定义一致；可调到 2 让屏幕更满，但屏幕越小越容易挤。上限 8，
 *   防止误传一个巨大值把整份谱都画出来。
 * @property row_gap_spaces 相邻行内容盒之间的空隙（space）。默认 2 space，给上下行
 *   的淡出留一点呼吸；行距 = 内容高（18 space）+ 这个空隙。
 * @property focus_band_rgb 当前行高亮带颜色（RGB）。
 * @property focus_band_alpha 高亮带透明度。**画在所有内容之上**（像荧光笔），
 *   所以不需要把符头/品位数字的「弦线断口」染成带色，也就不会出现白色小方块。
 * @property focus_band_padding_spaces 高亮带在内容盒上下各多出的留白（space）。
 * @property guide_line_rgb 高亮带上下边线颜色（RGB）。边线是「阅读窗口」的边界，
 *   比整块底色更不干扰识谱。
 * @property guide_line_alpha 边线透明度。
 * @property guide_line_thickness_spaces 边线粗细（space）。
 * @property dim_tint_rgb 上下行的淡出底色（RGB）。浅色默认白纸、深色用 [DARK] 的暗纸；
 *   淡出 = 在行上盖一层
 *   半透明纸色，而不是改字形颜色 —— 这样断口、抗锯齿、字体缓存全部保持一致。
 * @property dim_alpha_first_neighbor 紧邻当前行的上下行淡出比例（0..1）。
 * @property dim_alpha_extra_neighbor 再往外一行的额外淡出比例（0..1）。
 * @property max_dim_alpha 最淡不会超过这个比例（0..1）。
 * @property scroll_duration_millis 行切换滚动时长（毫秒）。验收要求 300–500 ms，
 *   默认 400。0 表示不做动画（测试/低性能设备）。
 * @property tap_to_advance 是否把视图上的单击当作「手动推进」（等价于踏板按一下）。
 */
data class PerformanceViewRules(
    val rules_version: String = DEFAULT_RULES_VERSION,
    val neighbor_rows: Int = 1,
    val row_gap_spaces: Double = 2.0,
    val focus_band_rgb: Int = 0xF2C14E,
    val focus_band_alpha: Double = 0.18,
    val focus_band_padding_spaces: Double = 1.0,
    val guide_line_rgb: Int = 0x8C8C8C,
    val guide_line_alpha: Double = 0.55,
    val guide_line_thickness_spaces: Double = 0.07,
    val dim_tint_rgb: Int = 0xFFFFFF,
    val dim_alpha_first_neighbor: Double = 0.45,
    val dim_alpha_extra_neighbor: Double = 0.18,
    val max_dim_alpha: Double = 0.85,
    val scroll_duration_millis: Int = 400,
    val tap_to_advance: Boolean = true,
) {

    init {
        require(rules_version.isNotBlank()) { "rules_version 不能为空" }
        require(neighbor_rows in 0..MAX_NEIGHBOR_ROWS) {
            "neighbor_rows 必须在 0..$MAX_NEIGHBOR_ROWS，实际 $neighbor_rows"
        }
        require(row_gap_spaces >= 0.0) { "row_gap_spaces 不能为负，实际 $row_gap_spaces" }
        require(focus_band_rgb in 0..0xFFFFFF) { "focus_band_rgb 必须是 0xRRGGBB" }
        require(focus_band_alpha in 0.0..1.0) { "focus_band_alpha 必须在 0..1" }
        require(focus_band_padding_spaces >= 0.0) { "focus_band_padding_spaces 不能为负" }
        require(guide_line_rgb in 0..0xFFFFFF) { "guide_line_rgb 必须是 0xRRGGBB" }
        require(guide_line_alpha in 0.0..1.0) { "guide_line_alpha 必须在 0..1" }
        require(guide_line_thickness_spaces >= 0.0) { "guide_line_thickness_spaces 不能为负" }
        require(dim_tint_rgb in 0..0xFFFFFF) { "dim_tint_rgb 必须是 0xRRGGBB" }
        require(dim_alpha_first_neighbor in 0.0..1.0) { "dim_alpha_first_neighbor 必须在 0..1" }
        require(dim_alpha_extra_neighbor in 0.0..1.0) { "dim_alpha_extra_neighbor 必须在 0..1" }
        require(max_dim_alpha in 0.0..1.0) { "max_dim_alpha 必须在 0..1" }
        require(scroll_duration_millis in 0..MAX_SCROLL_DURATION_MILLIS) {
            "scroll_duration_millis 必须在 0..$MAX_SCROLL_DURATION_MILLIS，实际 $scroll_duration_millis"
        }
    }

    /** 淡出颜色（ARGB），透明度的唯一来源是 [dim_alpha_first_neighbor] 等字段。 */
    fun dimArgb(alpha: Double): Int = argb(alpha.coerceIn(0.0, max_dim_alpha), dim_tint_rgb)

    /** 高亮带颜色（ARGB）。 */
    fun focusBandArgb(): Int = argb(focus_band_alpha, focus_band_rgb)

    /** 阅读窗口边线颜色（ARGB）。 */
    fun guideLineArgb(): Int = argb(guide_line_alpha, guide_line_rgb)

    companion object {
        /** 规则版本；只影响观感，不进 `layout_id`。 */
        const val DEFAULT_RULES_VERSION: String = "performance-view/1.0.0"

        /** `neighbor_rows` 上限：再多就不是「按行放大」而是整页了。 */
        const val MAX_NEIGHBOR_ROWS: Int = 8

        /** 滚动时长上限（毫秒）。超过一秒的翻行会让人觉得卡住。 */
        const val MAX_SCROLL_DURATION_MILLIS: Int = 2000

        /** 默认规则（当前行 ±1、400 ms 滚动、暖色高亮）。 */
        val DEFAULT: PerformanceViewRules = PerformanceViewRules()

        /**
         * 深色外观的演奏窗口：纯黑纸 + 纯白谱，不加暖色高亮带。
         * 淡出层改成盖黑纸，当前行不加底色、只用白色阅读窗口边线；
         * 背景仍由宿主传 `RenderRules.DARK.paper`（#000000）。
         */
        val DARK: PerformanceViewRules = PerformanceViewRules(
            focus_band_rgb = 0xFFFFFF,
            focus_band_alpha = 0.0,
            guide_line_rgb = 0xFFFFFF,
            guide_line_alpha = 0.55,
            dim_tint_rgb = 0x000000,
        )
    }
}

/**
 * 把 0..1 的透明度乘进 RGB，得到 ARGB。
 *
 * 只用整数位移，跨平台位级一致（`:ui` 在 jvm 与 iOS 上共用这份代码）。
 * 透明度 0 会得到全透明色；测试据此判断「这一行没有被淡出」。
 */
internal fun argb(alpha: Double, rgb: Int): Int {
    val a = (alpha.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
    return (a shl 24) or (rgb and 0xFFFFFF)
}
