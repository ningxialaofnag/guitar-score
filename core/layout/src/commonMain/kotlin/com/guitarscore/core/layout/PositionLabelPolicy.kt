package com.guitarscore.core.layout

/**
 * 把位号（《双谱表排版技术路线》§7.3 / L-D9）。
 *
 * 规则（路线原文）：
 * - **只在换把处标**，不是每小节标；
 * - 时机：每个 system 起始处（该行第一个音所在把位与上一行末不同时）、把位发生变化的位置；
 * - 写法：**大写罗马数字**（V、VII、IX、XII）；禁止阿拉伯数字（与品位数字混淆）、
 *   禁止小写罗马数字（i 与 1 易混）；
 * - 位置：把位变化处的第一个事件簇正上方、五线谱之上（几何在 [GlyphFactory] 里算）。
 *
 * # 把位口径：契约 `position` 0 与 1 同属第一把位（ADR-031）
 *
 * 契约 `position` 是「食指所在品，0 = 开放把位」。求解器在食指不参与某个手型时按
 * `最低按弦品 − (手指号 − 1)` 反推，同属第一把位的两个音可能写成 0 或 1；ADR-031 已把
 * 度量的「物理把位」统一为 `max(1, position)`。把位号沿用同一口径：
 *
 * - **换把检测比较物理把位**：0↔1 不算换把，不会在每一列空弦/一指变化处都印一个「I」；
 * - 全空弦的列（没有按弦音）**不是把位**，直接跳过且不改变状态：Lágrima 的高把位
 *   与空弦低音交替时，不会在空弦列上印把位号；
 * - 曲首第一个有按弦音的事件簇**总是**标出物理把位（含 `I`）；之后只在物理把位
 *   变化处标，包括换回第一把位的 `I`；
 * - 与 [FretLabelPolicy] 同一个物理把位口径：`I` + 圈号推出的品位对所有非第一把位
 *   自然的音都成立，推不出的音（伸展/特殊指位/原始 position=0 的按弦音）由品位数字补足。
 *
 * # 不标的情况与限制
 *
 * - 没有指法结果（`fingering == null`）的列没有 `position`，无法推导，不标；
 *   这与品位数字「缺指法保守全标」不同：位置未知时宁可不出错误把位号；
 * - 一列里多个事件若 `position` 不同（理论上同一手型共享一个 position，不应出现），
 *   取该列**第一个有按弦音且带指法**的事件的物理把位，保证确定、可复现；
 * - 超过 19 品（契约 `position` 上限）没有罗马数字映射，不标；
 * - 水平/竖直避让见 [GlyphFactory] 的 `positionLabelDrafts`：位置在五线谱之上，不参与
 *   TAB 区的 [VerticalAvoidance]。
 */
internal fun physicalPosition(position: Int): Int = if (position <= 1) 1 else position

internal object PositionLabelPolicy {

    /** 契约 `position` 的取值上限（品 0..19）。 */
    const val MAX_POSITION: Int = 19

    private val ROMAN: List<String> = listOf(
        "",
        "I",
        "II",
        "III",
        "IV",
        "V",
        "VI",
        "VII",
        "VIII",
        "IX",
        "X",
        "XI",
        "XII",
        "XIII",
        "XIV",
        "XV",
        "XVI",
        "XVII",
        "XVIII",
        "XIX",
    )

    /**
     * 物理把位 → 大写罗马数字。`1..19` 之外（含 null / 0 / 越界）返回 null。
     *
     * 输入应当是物理把位（已经过 [physicalPosition]）；0 与 1 都映射成 `I`。
     */
    fun roman(position: Int?): String? {
        val value = position ?: return null
        return if (value in 1..MAX_POSITION) ROMAN[value] else null
    }

    /**
     * 一个列（事件簇）的物理把位：取**第一个有按弦音（fret > 0）且带指法结果**的 event。
     *
     * 全空弦列、休止列、没有指法的列都返回 null（不是把位，不改变换把状态）。
     * 品位优先取指法结果（`LayoutEvent.fret`），与排版其余部分同源。
     */
    fun columnPosition(column: LayoutColumn): Int? {
        for (event in column.events) {
            if (event.is_rest) continue
            val fret = event.fret ?: continue
            if (fret <= 0) continue
            val position = event.fingering?.position ?: continue
            return physicalPosition(position)
        }
        return null
    }
}

/** 一个把位号：本 system 内的列偏移 + 罗马数字文本。 */
internal data class PositionLabel(
    val column_offset: Int,
    val text: String,
)

/**
 * 跨 system 的换把检测器：按记谱顺序吃列，只在物理把位变化时产出 [PositionLabel]。
 *
 * 状态跨 system 保留，所以「每个 system 起始处（该行第一个音的把位与上一行末不同）」
 * 与「把位发生变化的位置」是同一条规则的两个实例；同一把位在后面的 system 起始处
 * 不重复标（路线 §7.3 第 3 条「长时间同一把位不重复标」）。
 *
 * 一次 `build` 建一个实例；引擎按 system 顺序调用 [plan]。
 */
internal class PositionLabelPlanner {

    private var lastPosition: Int? = null
    private var sawFrettedColumn: Boolean = false

    fun plan(
        columns: List<LayoutColumn>,
        firstColumn: Int,
        columnCount: Int,
    ): List<PositionLabel> {
        var labels: MutableList<PositionLabel>? = null
        for (offset in 0 until columnCount) {
            val position = PositionLabelPolicy.columnPosition(columns[firstColumn + offset]) ?: continue
            if (sawFrettedColumn && position == lastPosition) continue
            sawFrettedColumn = true
            lastPosition = position
            val text = PositionLabelPolicy.roman(position) ?: continue
            if (labels == null) labels = ArrayList(4)
            labels.add(PositionLabel(column_offset = offset, text = text))
        }
        return labels ?: emptyList()
    }
}
