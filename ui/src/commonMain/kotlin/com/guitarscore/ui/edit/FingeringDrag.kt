package com.guitarscore.ui.edit

/**
 * R104：指法编辑的「在谱面上拖，换一种按法」。
 *
 * 求解器给同一个音的音高不变，但吉他上同一个音常有多个弦/品位置
 * （例如 B3：2 弦空弦、3 弦 4 品、4 弦 9 品…）。界面不再在右侧逐音列清单、
 * 再逐项让用户点选，而是把「同一弦品的不同左手指」归为一处按法位置：
 * 按住这个音往上/下拖，一格拉换一处位置，松手才应用。
 *
 * 纯数据 + 纯函数，放在 `:ui` 里方便 commonTest 钉住边界；不依赖求解器：
 * 输入已经是宿主给的可行 [FingeringEditOptionView] 列表。
 */

/** 一个弦品位置上的全部可行左手手指；顺序沿用求解器给的选项顺序。 */
data class FingeringPositionChoice(
    val stringNumber: Int,
    val fret: Int,
    val options: List<FingeringEditOptionView>,
) {
    /** 求解器当前采用的那一项；只有当前所在位置会有。 */
    val currentOption: FingeringEditOptionView?
        get() = options.firstOrNull { it.isCurrent }

    /** 该位置是否就是这个音的当前按法位置。 */
    val isCurrentPosition: Boolean get() = currentOption != null
}

/** 选中音的拖动模型：当前按法位置 + 可从当前位置换到的其它弦品位置。 */
data class FingeringDragModel(
    val noteId: String,
    /** 优先按弦号 1→6、同弦品位升序排，拖动向下（数值增大）就是换到更粗的弦。 */
    val positions: List<FingeringPositionChoice>,
    /** 当前所在位置在 [positions] 里的下标；选项里找不到当前项时为 -1。 */
    val currentPositionIndex: Int,
) {
    /** 至少有两种弦品位置才值得拖。 */
    val canDrag: Boolean
        get() = currentPositionIndex >= 0 && positions.size > 1

    val currentChoice: FingeringPositionChoice?
        get() = positions.getOrNull(currentPositionIndex)
}

/**
 * 把求解器给的逐音可行选项归并成拖动模型。
 *
 * @return 选项为空、或者里面没有一项标为当前时返回 null（这时的数据还不能
 *   安全地算「从当前拖到哪」，不能猜一个当前值）。
 */
fun fingeringDragModel(
    noteId: String,
    options: List<FingeringEditOptionView>,
): FingeringDragModel? {
    if (options.isEmpty()) return null
    val groups = LinkedHashMap<Pair<Int, Int>, MutableList<FingeringEditOptionView>>()
    for (option in options) {
        if (option.stringNumber !in 1..6 || option.fret !in 0..19) continue
        groups.getOrPut(option.stringNumber to option.fret) { mutableListOf() }.add(option)
    }
    if (groups.isEmpty()) return null
    val positions = groups.entries
        .sortedWith(compareBy({ it.key.first }, { it.key.second }))
        .map { (key, values) -> FingeringPositionChoice(key.first, key.second, values.toList()) }
    val current = positions.indexOfFirst { it.isCurrentPosition }
    if (current < 0) return null
    return FingeringDragModel(noteId, positions, current)
}

/**
 * 本次拖动要达到的**绝对位置下标**：从当前位置按一格格偏移并夹在首尾。
 * 结果不含手指选择——同一位置内换左手手指是点按的小选择，不混进拖动。
 */
fun fingeringDragTargetIndex(model: FingeringDragModel, slots: Int): Int? {
    if (model.currentPositionIndex !in model.positions.indices) return null
    return (model.currentPositionIndex + slots).coerceIn(0, model.positions.lastIndex)
}

/**
 * 拖动到某处时选哪一项：
 * 1. 该位置有和当前相同的左手手指，就沿用（例如原来用 ③，新位置也可用 ③）；
 * 2. 否则用该位置的第一项（空弦没有手指；按弦由求解器枚举的 ① 最先）。
 *
 * 回到当前所在位置时返回 null：拖动不是「换位置」而不是一次修改。
 */
fun fingeringDragTarget(
    model: FingeringDragModel,
    slots: Int,
): FingeringEditOptionView? {
    val targetIndex = fingeringDragTargetIndex(model, slots) ?: return null
    if (targetIndex == model.currentPositionIndex) return null
    val current = model.currentChoice?.currentOption ?: return null
    val target = model.positions[targetIndex]
    return target.options.firstOrNull { it.leftFinger == current.leftFinger }
        ?: target.options.first()
}

/** 拖动吸附到第几格：用累计位移除以每格像素，四舍五入，向下为正。 */
fun fingeringDragSlots(totalDyPx: Float, stepPx: Float): Int {
    if (!(stepPx > 0f)) return 0
    val raw = (totalDyPx / stepPx).toDouble()
    // 不用 kotlin.math.round：它按银行家舍入，0.5 可能回到 0，拖一格没反应。
    return if (raw >= 0.0) kotlin.math.floor(raw + 0.5).toInt() else kotlin.math.ceil(raw - 0.5).toInt()
}
