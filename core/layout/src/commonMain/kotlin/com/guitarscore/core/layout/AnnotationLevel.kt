package com.guitarscore.core.layout

/**
 * 标注密度四档（《双谱表排版技术路线》§7.2）。
 *
 * | 层级 | 弦线 | 品位数字 | 左手圈号 | 右手 pima | 把位号 |
 * |---|---|---|---|---|---|
 * | [FULL] | 显示 | 全标 | 显示 | 显示 | 换把处 |
 * | [PERFORMANCE] | 显示 | 仅例外处 | 显示 | 显示 | 换把处 |
 * | [MINIMAL] | 显示 | 不标 | 不标 | 不标 | 换把处 |
 * | [NONE] | 隐藏 | 不标 | 不标 | 不标 | 不标 |
 *
 * 这是**排版输入**（决定发射哪些字形），不是契约字段：`Glyph.kind` 是开放字符串，
 * 排版层按它过滤后，渲染层照旧只消费排好的字形，不允许自己再判断层级（ADR-044）。
 *
 * 默认仍是 [FULL]（与平台接入前的产品行为逐字形相同）。路线把 [PERFORMANCE] 定为
 * 产品默认层级；等客户端接上切换入口后再改默认，避免没有退路的静默降级。
 *
 * 把位号（L-D9）从 2026-12-16 起由 `GlyphFactory` 在换把处发射 `position` 字形：
 * [FULL]/[PERFORMANCE]/[MINIMAL] 都标，[NONE] 不标（见 [showsPosition]）。[MINIMAL]
 * 因此是「弦线 + 换把处的把位号」，不再是空标注。
 */
enum class AnnotationLevel(val wire: String) {
    /** 校对模式：全标，含空弦的 `0`。 */
    FULL("full"),

    /** 演奏模式：默认提示性标注，品位数字只标推不出来的例外处。 */
    PERFORMANCE("performance"),

    /** 极简：只留换把处的把位号与弦线。 */
    MINIMAL("minimal"),

    /** 纯谱：隐藏六线谱弦线与全部指法标记，只留五线谱。 */
    NONE("none"),

    ;

    /** 是否发射六线谱弦线与 TAB 区字形（[NONE] 隐藏）。 */
    val showsTab: Boolean get() = this != NONE

    /** 是否发射左手圈号（[FULL]/[PERFORMANCE]）。 */
    val showsFingering: Boolean get() = this == FULL || this == PERFORMANCE

    /** 是否发射右手 pima（[FULL]/[PERFORMANCE]）。 */
    val showsPima: Boolean get() = this == FULL || this == PERFORMANCE

    /** 是否在换把处发射把位号（[NONE] 纯谱不标，其余三档标；路线 §7.2 表）。 */
    val showsPosition: Boolean get() = this != NONE

    /**
     * 是否发射这个音的品位数字。
     *
     * [FULL] 全标；[PERFORMANCE] 只标 [FretLabelPolicy] 判为例外的音；[MINIMAL]/[NONE]
     * 一律不标。空弦在 [PERFORMANCE] 下 [needsFretLabel] 恒为 false，故不显示 `0`。
     */
    fun showsFretLabel(needsFretLabel: Boolean): Boolean =
        this == FULL || (this == PERFORMANCE && needsFretLabel)
}
