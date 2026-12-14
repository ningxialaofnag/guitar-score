package com.guitarscore.core.layout

/**
 * 排版规则集：把「断行、两端对齐、分页、六线谱弦距」用到的全部阈值集中在这里。
 *
 * 为什么不是散落在算法函数里的魔数：`docs/process.md` 的「配置即契约」要求
 * 任何硬编码在算法函数里的阈值都算缺陷。于是所有可调参数都变成 [LayoutRules] 的
 * 字段，算法只读字段、不写字面量；换规则版本时只换这个对象。
 *
 * **改任何影响几何的字段（线距、弦距、留白、间距系数）都必须同时改
 * [rules_version]**：`built_from.rules_version` 是缓存失效键，版本没变而几何变了
 * 会让缓存的排版结果串到新规则上。
 *
 * # 单位与换算
 *
 * 排版输出的坐标是**逻辑像素**（契约 `Px`），页面左边缘为 0。音乐排版的一切
 * 纵向尺寸都以 **staff space（线距）** 为单位：
 *
 * - 五线谱 5 条线，线间距 = 1 space → 谱表高 4 space；
 * - 六线谱 6 条弦线，弦距 = [tab_string_spacing_spaces] space；
 * - 文字类字形（品位数字、pima、圈号）按 ~1.35 space 计算，谱表符号按 4 space
 *   （SMuFL 两套尺度，见 `docs/handoff/render-spike.md` §2.3）。
 *
 * 物理尺寸由 [staff_space_mm] × [px_per_mm] 得到 `space_px`。默认 1.50 mm 是
 * 竖屏整页的验收线距；演奏模式 2.88 mm 通过 `copy(staff_space_mm = 2.88)` 切换。
 *
 * # 六线谱弦距必须是 2 space（spike T-0005 的硬结论）
 *
 * 品位数字墨迹高 1.92 mm = 1.28 个 1.50 mm 线距。若弦距取 1 space，数字会压到
 * 相邻弦线上。取 2 space 后净空 1.08 mm。**直接后果是整页系统数由 10 降到 7**，
 * 分页算法必须按这个值算，不能沿用五线谱的 1 space。
 *
 * @property rules_version 规则版本；进 [com.guitarscore.contract.BuiltFrom] 与
 *   `layout_id`，用于缓存失效与复现。
 * @property staff_space_mm 五线谱线距的物理尺寸（毫米）。竖屏整页 1.50，演奏模式 2.88。
 * @property px_per_mm 逻辑像素/毫米。默认 5.20 来自 iPad Pro 13" 的竖屏逻辑分辨率
 *   （1032×1376 逻辑 px ≈ 198.6×264.7 mm）。**排版自身不查 DPI**，这是纯常量。
 * @property tab_string_spacing_spaces 六线谱相邻弦线间距（space）。**默认 2.0，别改 1.0**
 *   —— 1.0 会让品位数字压弦（spike 实测）。
 * @property staff_line_count 五线谱线数，恒为 5。
 * @property tab_string_count 六线谱线数，恒为 6（F-06：特殊调弦改弦音高，不改线数）。
 * @property staff_to_tab_gap_spaces 五线谱末线与六线谱首线之间的空隙（space）。
 * @property system_padding_top_spaces system 上方的额外留白（space），用于谱号/力度/临时记号。
 * @property system_padding_bottom_spaces system 下方的额外留白（space），用于右手标记/踏板。
 * @property page_margin_spaces 页面四边距（space）。竖屏整页 6 space。
 * @property spread_gutter_spaces 双页模式两页之间的订口中缝（space）。
 * @property minimum_note_spacing_spaces 相邻事件的最小水平间距（space）。2 space 是
 *   spike 实测「相邻音符间距 2.81 mm ≈ 1.87 space」的取整上界，给品位数字留净空。
 * @property quarter_note_extra_spacing_spaces 时值弹性项：间距 = 最小间距 +
 *   本系数 × sqrt(到下一个事件的四分音符数)。四分音符 = 1 倍系数。
 * @property maximum_note_spacing_spaces 单个间距上限（space），防止数据里超长空隙把谱面拉开。
 * @property notehead_width_spaces 符头宽（space），SMuFL 黑符头约 1.18 space。
 * @property notehead_height_spaces 符头高（space）。
 * @property text_font_height_spaces 文字类字形（品位数字/pima/圈号）的字号（space）。
 * @property text_char_width_spaces 单个文字字符的估算 advance（space）。**只用于排版
 *   留白，不用于判定字号**（spike：advance 不能用来判字号）。
 * @property staff_line_thickness_spaces 谱线粗（space），spike 实测 0.085 space。
 * @property barline_thickness_spaces 小节线粗（space）。
 * @property clef_width_spaces 谱号占位宽（space）。
 * @property trailing_barline_spaces 末 system 不拉满时，最后一个音符到收尾小节线的距离（space）。
 * @property marker_max_displacement_spaces 单个标记为了避让可以离开自己锚点的最大纵向距离（space）。
 *   默认 4.0 ≈ 两根六线谱弦距：足够把被压住的圈号/pima 让到相邻弦的空位，又不会让它
 *   「跑到离自己那根弦两丈远」。超上限的标记不是硬挤，而是按优先级丢弃并记账
 *   （见 `VerticalAvoidance` 文件头 §5）。
 */
data class LayoutRules(
    val rules_version: String = DEFAULT_RULES_VERSION,
    val staff_space_mm: Double = 1.50,
    val px_per_mm: Double = 5.20,
    val tab_string_spacing_spaces: Double = 2.0,
    val staff_line_count: Int = 5,
    val tab_string_count: Int = 6,
    val staff_to_tab_gap_spaces: Double = 2.0,
    val system_padding_top_spaces: Double = 3.0,
    val system_padding_bottom_spaces: Double = 2.0,
    val page_margin_spaces: Double = 6.0,
    val spread_gutter_spaces: Double = 8.0,
    val minimum_note_spacing_spaces: Double = 2.0,
    val quarter_note_extra_spacing_spaces: Double = 1.6,
    val maximum_note_spacing_spaces: Double = 8.0,
    val notehead_width_spaces: Double = 1.18,
    val notehead_height_spaces: Double = 0.95,
    val text_font_height_spaces: Double = 1.30,
    val text_char_width_spaces: Double = 0.62,
    val staff_line_thickness_spaces: Double = 0.085,
    val barline_thickness_spaces: Double = 0.12,
    val clef_width_spaces: Double = 2.0,
    val trailing_barline_spaces: Double = 2.0,
    val marker_max_displacement_spaces: Double = 4.0,
) {

    init {
        require(rules_version.isNotBlank()) { "rules_version 不能为空" }
        require(staff_space_mm > 0.0) { "staff_space_mm 必须 > 0，实际 $staff_space_mm" }
        require(px_per_mm > 0.0) { "px_per_mm 必须 > 0，实际 $px_per_mm" }
        require(tab_string_spacing_spaces > 0.0) {
            "tab_string_spacing_spaces 必须 > 0，实际 $tab_string_spacing_spaces（spike 要求 2.0）"
        }
        require(staff_line_count >= 2) { "五线谱至少 2 条线，实际 $staff_line_count" }
        require(tab_string_count >= 1) { "六线谱至少 1 条线，实际 $tab_string_count" }
        require(page_margin_spaces >= 0.0) { "page_margin_spaces 不能为负" }
        require(system_padding_top_spaces >= 0.0 && system_padding_bottom_spaces >= 0.0) {
            "system 留白不能为负"
        }
        require(minimum_note_spacing_spaces > 0.0) { "minimum_note_spacing_spaces 必须 > 0" }
        require(maximum_note_spacing_spaces >= minimum_note_spacing_spaces) {
            "maximum_note_spacing_spaces 不能小于 minimum_note_spacing_spaces"
        }
        require(notehead_width_spaces > 0.0 && notehead_height_spaces > 0.0) { "符头尺寸必须 > 0" }
        require(text_font_height_spaces > 0.0 && text_char_width_spaces > 0.0) { "文字尺寸必须 > 0" }
        require(marker_max_displacement_spaces > 0.0) {
            "marker_max_displacement_spaces 必须 > 0（0 会让任何避让都只能丢弃），实际 $marker_max_displacement_spaces"
        }
    }

    // ── 由 space 派生的几何（不参与 data class equals，纯函数） ──────────────

    /** 1 staff space 对应的逻辑像素。 */
    val space_px: Double get() = staff_space_mm * px_per_mm

    /** 五线谱谱表高度（首线到末线），单位 space。5 线 → 4 space。 */
    val staff_height_spaces: Double get() = (staff_line_count - 1).toDouble()

    /** 六线谱谱表高度，单位 space：5 个弦距 × [tab_string_spacing_spaces]。 */
    val tab_height_spaces: Double get() = (tab_string_count - 1) * tab_string_spacing_spaces

    /** 一个 system 的谱面内容高度（五线谱 + 空隙 + 六线谱），单位 space。 */
    val content_height_spaces: Double
        get() = staff_height_spaces + staff_to_tab_gap_spaces + tab_height_spaces

    /** 相邻 system 的重复间距（内容高 + 上下留白），单位 space。分页容量由它决定。 */
    val system_pitch_spaces: Double
        get() = content_height_spaces + system_padding_top_spaces + system_padding_bottom_spaces

    val content_height_px: Double get() = content_height_spaces * space_px
    val system_pitch_px: Double get() = system_pitch_spaces * space_px
    val page_margin_px: Double get() = page_margin_spaces * space_px

    /** 六线谱相邻弦线的像素间距。测试与渲染层都读这里，不许各自算。 */
    val tab_string_spacing_px: Double get() = tab_string_spacing_spaces * space_px

    companion object {
        /** 默认规则版本。改任何默认阈值都必须同时升这个版本。 */
        const val DEFAULT_RULES_VERSION: String = "layout-rules/1.1.0"

        /**
         * 竖屏 13 英寸整页的验收线距：1.50 mm（ADR-002 / spike §2.7）。
         * 六线谱弦距按 [tab_string_spacing_spaces] = 2 space。
         */
        val PAGE: LayoutRules = LayoutRules()

        /**
         * 演奏模式线距 2.88 mm（spike §2.4 的缩放重排场景）。只改线距，其余规则不变。
         *
         * 注意：这是**线距预设**，与 [com.guitarscore.contract.LayoutMode.PERFORMANCE]
         * （按行裁切的分页行为）是两件正交的事。spike 的「演奏模式」= 两者同时用：
         * `ScoreLayoutEngine(LayoutRules.PERFORMANCE)` + `LayoutMode.PERFORMANCE`。
         *
         * 线距变了，`rules_version` 也必须变（缓存键），所以这里显式带后缀。
         */
        val PERFORMANCE: LayoutRules = LayoutRules(
            staff_space_mm = 2.88,
            rules_version = "layout-rules/1.1.0-space2.88mm",
        )
    }
}
