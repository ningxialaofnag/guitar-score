package com.guitarscore.core.layout

/**
 * 同列和弦里临时记号的横向错开（L-D10）。
 *
 * 传统制谱：两个相距二度的音同时带临时记号时，上面那个音的记号要向左再让一列，
 * 否则两个记号会叠在同一个 x 上不可读。当前符头仍共用 `event_x`（未做二度符头左右
 * 错位），所以这里只错开记号本身：同列里**连续自然音级**（差 1 个半 space 步数）且都
 * 带临时记号的音，从低到高第 index 个左移 `index × accidental_width_spaces`。
 *
 * 只影响实际发射的 `x` 与列宽模型的左包络，不改变 `event_x` 的「一列一 x」契约：
 * 记号本来就不以 `event_x` 为中心，而是挂在符头左侧。没有相邻二度记号的谱面
 * （含全部既有视觉基线）完全不触发。
 */
internal object AccidentalStagger {

    /**
     * 返回 `note_id → 额外左移量（space）`；没有错开的音不在表里。
     * [stepsOf] 由调用方给出（排版用 [VerticalMapper.staffSteps]，宽度模型用同一个
     * 映射器），保证字形与宽度用同一套步数口径。
     */
    fun shiftsSpaces(
        column: LayoutColumn,
        rules: LayoutRules,
        stepsOf: (LayoutEvent) -> Int?,
    ): Map<String, Double> {
        val accidentalEvents = column.events
            .asSequence()
            .filter { !it.is_rest && it.source.accidental_display != null }
            .mapNotNull { event ->
                val steps = stepsOf(event) ?: return@mapNotNull null
                ColumnAccidental(event.source.note_id, steps)
            }
            .sortedWith(compareBy({ it.steps }, { it.noteId }))
            .toList()
        if (accidentalEvents.size < 2) return emptyMap()

        val shifts = HashMap<String, Double>(2)
        var runStart = 0
        for (index in accidentalEvents.indices) {
            val current = accidentalEvents[index]
            if (index > 0 && current.steps != accidentalEvents[index - 1].steps + 1) {
                runStart = index
            }
            val shift = (index - runStart) * rules.accidental_width_spaces
            if (shift > 0.0) shifts[current.noteId] = shift
        }
        return shifts
    }

    private data class ColumnAccidental(val noteId: String, val steps: Int)
}
