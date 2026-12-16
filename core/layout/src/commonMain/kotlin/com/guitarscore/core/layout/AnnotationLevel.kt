package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Techniques

/**
 * 标注密度四档（《双谱表排版技术路线》§7.2）加一档「仅六线谱」视图。
 *
 * | 层级 | 弦线 | 品位数字 | 左手圈号 | 右手 pima | 把位号 |
 * |---|---|---|---|---|---|
 * | [FULL] | 显示 | 全标 | 显示 | 显示 | 换把处 |
 * | [PERFORMANCE] | 显示 | 全标 | 不显示 | 仅难处 | 换把处 |
 * | [MINIMAL] | 显示 | 不标 | 不标 | 不标 | 换把处 |
 * | [NONE] | 隐藏 | 不标 | 不标 | 不标 | 不标 |
 * | [TAB_ONLY] | 显示（纯六线谱） | 全标 | 不标 | 不标 | 换把处 |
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
 *
 * 2026-12-16 用户反馈：正常看谱时右手 pima 每个音都标、左手圈号满屏，会把谱面搞得
 * 很乱。因此 [PERFORMANCE]（产品默认）不再显示左手圈号，pima 只在「难处」显示
 * （见 [PimaLabelPolicy]）；[FULL] 作为校对/编辑模式仍保留全部指法提示。
 *
 * 六线谱的品位数字是「按哪根弦、哪一品」的唯一承载，不参与这次精简：左手圈号藏掉
 * 之后若再把自然位置的品位数字省掉，TAB 就无法照着弹。因此 [PERFORMANCE] 仍显示
 * 全部品位数字（含空弦 0）；精简的只是圈号和 pima 这类解释性标记。
 *
 * 2026-12-17 整改 A-2：新增 [TAB_ONLY]（「仅六线谱」）。它不是标注密度档，而是看谱
 * 视图：隐藏五线谱与五线谱侧的音符/符干/谱号/调号拍号，只保留六线谱弦线、品位数字、
 * TAB 自身节奏与弦名/小节号/和弦/把位，按六线谱高度重排。这样用户可以把六线谱单独
 * 当成一份可读的谱来用，而不是「在双谱表里把五线谱画成空白」。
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

    /** 仅六线谱：隐藏五线谱与全部五线谱侧字形，只留六线谱并按其高度重排。 */
    TAB_ONLY("tab_only"),

    ;

    /** 是否发射六线谱弦线与 TAB 区字形（[NONE] 隐藏）。 */
    val showsTab: Boolean get() = this != NONE

    /**
     * 是否发射五线谱侧字形（谱线、谱号、符头、符干、符尾、符杠、加线、临时记号、
     * 调号/拍号、五线谱弧）。仅有 [TAB_ONLY] 隐藏；[NONE] 只是隐藏六线谱，五线谱仍在。
     */
    val showsStaff: Boolean get() = this != TAB_ONLY

    /**
     * 是否发射左手圈号（仅 [FULL] 校对/编辑模式；[PERFORMANCE] 正常看谱不显示）。
     *
     * 圈号是「左手手指 1–4」的缩写；用户反馈看不懂且信息过密，默认看谱去掉，
     * 需要逐音核对指法时切到 [FULL]。
     */
    val showsFingering: Boolean get() = this == FULL

    /**
     * 这个音是否发射右手 pima。
     *
     * [FULL] 全显示；[PERFORMANCE] 只显示 [PimaLabelPolicy] 判为关键/难处的音；
     * [MINIMAL]/[NONE] 不显示。
     */
    fun showsPima(event: Event): Boolean =
        showsPima(event.right_finger, event.string_id, event.techniques)

    /** 给排版内部模型（指法结果已覆盖字段）用的原始字段入口。 */
    fun showsPima(
        rightFinger: String?,
        stringId: Int?,
        techniques: Techniques?,
    ): Boolean = when (this) {
        FULL -> true
        PERFORMANCE -> PimaLabelPolicy.needsLabel(rightFinger, stringId, techniques)
        MINIMAL, NONE, TAB_ONLY -> false
    }

    /** 是否在换把处发射把位号（[NONE] 纯谱不标，其余三档标；路线 §7.2 表）。 */
    val showsPosition: Boolean get() = this != NONE

    /**
     * 是否发射六线谱品位数字（含空弦 0）。
     *
     * [FULL]/[PERFORMANCE] 全标；[MINIMAL]/[NONE] 不标。PERFORMANCE 不再按
     * [FretLabelPolicy] 省数字：用户要精简的是圈号/pima，不是「按哪一品」。
     */
    val showsFretNumbers: Boolean get() =
        this == FULL || this == PERFORMANCE || this == TAB_ONLY
}
