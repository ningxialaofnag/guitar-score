package com.guitarscore.core.layout

/**
 * 横向最小宽度模型（《双谱表排版技术路线》§4.2–4.3 / L-D2）。
 *
 * 路线要求**每个事件**的横向最小宽度为
 * `max(width5, widthT, MIN_EVENT_WIDTH)`，相邻事件中心距不得小于
 * `(minWidth[i] + minWidth[i+1]) / 2`。本类只计算每个列（列 = 同一时刻的全部事件，
 * 共用一个 event_x）的最小宽度，[SpacingModel] 再把它作为间距下限。
 *
 * ## 两侧需求
 *
 * - **五线谱侧 width5**：符头宽；有临时记号时加
 *   [LayoutRules.accidental_width_spaces]（临时记号字形本身由 L-D6 才发射，这里按契约
 *   `Event.accidental_display` 预留，避免以后加字形再改一遍 x）；有谱表外加线时与
 *   [LayoutRules.ledger_line_width_spaces] 取大。附点尚未进契约模型（`Event` 没有
 *   附点字段），未计入；符干/符尾属 L-D6。
 * - **六线谱侧 widthT**：品位数字（按位数 × [LayoutRules.text_char_width_spaces]，
 *   10–19 的两位数按两位算）、左手圈号（字高）、右手 pima
 *   （字高 × [LayoutRules.pima_width_font_heights]）的最大值。
 *
 * ## widthT 为什么取最大值而不是路线字面的求和
 *
 * 路线 §4.3 写 `widthT = 品位数字宽 + 圈号宽 + pima 宽`。L-D8 把圈号放在
 * `ABOVE_TAB`、pima 放在 `BELOW_TAB`，与本列品位数字共用同一个 `event_x`，三者横向
 * 完全重叠；这时需要的是包络宽度 max，不是求和（求和会把每一列都撑到 3.5 space 以上，
 * 与路线的三区设计自相矛盾）。width5 的临时记号/附点是与符头**横向相邻**的，所以仍是
 * 相加。裁决见 ADR-047。
 *
 * ## 与标注层级无关
 *
 * 路线说 widthT 的品位数字宽「按显示层级决定是否为 0」。本实现按**全标**口径计算：
 * 品位数字总是计入、圈号/pima 只要事件上有就计入。原因是 ADR-044/L-D5 已把
 * 「切换标注层级不改变 event_x/断行/分页」作为产品不变式；若宽度随层级变化，切换
 * FULL↔PERFORMANCE 会重排整页。这里用最坏情况（FULL）作几何上限，层级只过滤发射的
 * 字形。该决定同样记在 ADR-047。
 *
 * ## 已知限制
 *
 * - width5 只加符头宽与临时记号宽，未含附点/符干/符尾/装饰音（L-D6 字形尚未实现）；
 * - widthT 未含符干（L-D6）；
 * - 两侧都以 `event_x` 为中心、按总宽各半使用（路线 §4.3 的对称修正）；临时记号实际
 *   只占左侧，左右不对称的精确包络未做，默认 2.0 space 最小间距内不碰撞；
 * - 把位号不走本模型，由 L-D9 的纵向叠放处理。
 */
internal class MinWidthModel(private val rules: LayoutRules) {

    /** 仅用于把音高映射成半 space 步数以判断是否需要加线；y 坐标不参与。 */
    private val vertical = VerticalMapper(rules, staff_top = 0.0)

    /** 一列的最小宽度（space）。 */
    fun minWidthSpaces(column: LayoutColumn): Double {
        var width5 = 0.0
        var widthT = 0.0
        for (event in column.events) {
            if (event.is_rest) {
                width5 = maxOf(width5, rules.notehead_width_spaces)
                continue
            }

            var staffWidth = rules.notehead_width_spaces
            if (event.source.accidental_display != null) {
                staffWidth += rules.accidental_width_spaces
            }
            val steps = vertical.staffSteps(event)
            if (steps != null && vertical.ledgerLineSteps(steps).isNotEmpty()) {
                staffWidth = maxOf(staffWidth, rules.ledger_line_width_spaces)
            }
            width5 = maxOf(width5, staffWidth)

            // 与 GlyphFactory.emitEventGlyphs 的发射条件保持一致：没有合法弦号就不画
            // 六线谱侧任何字形，宽度需求为 0。
            val stringId = event.string_id
            if (stringId == null || stringId !in 1..rules.tab_string_count) continue

            val fret = event.fret
            if (fret != null) {
                val digits = fret.toString().length
                widthT = maxOf(widthT, digits * rules.text_char_width_spaces)
            }
            if (event.left_finger != null) {
                widthT = maxOf(widthT, rules.text_font_height_spaces)
            }
            if (event.right_finger != null) {
                widthT = maxOf(widthT, rules.text_font_height_spaces * rules.pima_width_font_heights)
            }
        }
        return maxOf(width5, widthT, rules.minimum_event_width_spaces)
    }
}
