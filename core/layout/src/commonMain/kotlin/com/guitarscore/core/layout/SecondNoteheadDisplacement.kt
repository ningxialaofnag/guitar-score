package com.guitarscore.core.layout

/**
 * 同一列里二度音（自然音级相邻）的符头横向错位（L-D10b）。
 *
 * 传统制谱：同列两个音相距二度时，符头不能叠在同一 x 上。本实现保持低音与**偶数位**
 * 音符在 `event_x`，把**奇数位**（按自然音级从低到高）的符头右移一个
 * [LayoutRules.notehead_width_spaces]，即放到符干另一侧：
 *
 * - 两音二度（C–D）：C 在原位，D 右移一个符头宽，符头盒刚好相接、不再相叠；
 * - 三音连续二度（C–D–E）：C、E 在原位（三度，纵向不撞），D 右移；四音以上按
 *   奇偶交替。这样符干仍在原位（UP 在右缘、DOWN 在左缘），始终与奇数位之外的
 *   符头相接，不需要移动符干/符尾/符杠；
 * - 二度音带来的**附点**统一排到本段最右符头的右侧（否则低音的附点会落进被右移
 *   的高音符头里）；**两音**二度且低音在线上、高音在间里时，两个附点默认会挤进同一个
 *   间，低音的附点改放到线下方的间（Gould 的「lower part on a line: drop the dot into
 *   the space below」）；三音以上连续二度的附点纵向避让本批未做；
 * - 加线跟随各自符头中心；临时记号仍留在 `event_x` 左侧的记号列（L-D10 的错开规则
 *   不变），这也符合「记号在整列和弦左侧对齐」的制谱惯例。
 *
 * 只影响实际发射的字形 x（`event_x` 不变、F-04 不受影响）、宽度模型的右包络与弧端点；
 * 不含二度同列的谱面（所有既有视觉基线除 19 外）完全不触发。装饰音列（L-D6g）
 * 不参与本批，仍按原样共 x。
 *
 * L-D12：已被同向声部整体右移的符头不参与二度奇偶错位（由
 * [MultiVoiceDisplacement] 负责把同向声部分开），否则「同向两声部正好是二度」会
 * 被连移两次；方向相反、没有声部错位的二度仍按本类处理。
 */
internal class SecondNoteheadShifts(
    /** note_id → 符头额外右移量（space）。 */
    private val shiftSpaces: Map<String, Double>,
    /** note_id → 附点右包络的基准额外右移量（space）；只对二度段里的音有值。 */
    private val dotShiftSpaces: Map<String, Double>,
    /** note_id → 附点的纵向下移量（space）；只有「两音二度、低音在线上」的低音有值。 */
    private val dotDropSpaces: Map<String, Double> = emptyMap(),
) {
    fun shiftSpaces(event: LayoutEvent): Double = shiftSpaces[event.source.note_id] ?: 0.0

    fun dotShiftSpaces(event: LayoutEvent): Double = dotShiftSpaces[event.source.note_id] ?: 0.0

    fun dotDropSpaces(event: LayoutEvent): Double = dotDropSpaces[event.source.note_id] ?: 0.0

    companion object {
        val NONE = SecondNoteheadShifts(emptyMap(), emptyMap())
    }
}

internal object SecondNoteheadDisplacement {

    /**
     * 本列的错位表。`stepsOf` 与 [AccidentalStagger] 用同一个 `staffSteps` 口径；
     * 同音（同一步数，例如两声部同度）共享同一个位置，不参与奇偶计数。
     */
    fun of(
        column: LayoutColumn,
        rules: LayoutRules,
        stepsOf: (LayoutEvent) -> Int?,
        /**
         * L-D12：同向声部已经整体右移的距离。已被声部错位移开的符头不再参与二度
         * 奇偶错位，否则「同向两声部正好是二度」会被连移两次（两倍符头宽）。
         * 方向相反、没有声部错位的二度仍按 L-D10b 处理。
         */
        voiceShiftOf: (LayoutEvent) -> Double = { 0.0 },
    ): SecondNoteheadShifts {
        if (column.is_grace) return SecondNoteheadShifts.NONE

        val byStep = LinkedHashMap<Int, MutableList<String>>()
        for (event in column.events) {
            if (event.is_rest) continue
            if (voiceShiftOf(event) > 0.0) continue
            val steps = stepsOf(event) ?: continue
            byStep.getOrPut(steps) { ArrayList(1) }.add(event.source.note_id)
        }
        if (byStep.size < 2) return SecondNoteheadShifts.NONE

        val steps = byStep.keys.sorted()
        val width = rules.notehead_width_spaces
        val shifts = HashMap<String, Double>()
        val dots = HashMap<String, Double>()
        val drops = HashMap<String, Double>()

        var start = 0
        while (start < steps.size) {
            var end = start
            while (end + 1 < steps.size && steps[end + 1] == steps[end] + 1) end++
            // 只有长度 ≥2 的连续自然音级段才是二度段；孤立音不动。
            if (end > start) {
                for (index in start..end) {
                    val displaced = (index - start) % 2 == 1
                    for (noteId in byStep.getValue(steps[index])) {
                        if (displaced) shifts[noteId] = width
                        // 段内任何音的附点都放到最右符头（右移一个宽）之后。
                        dots[noteId] = width
                    }
                }
                // 两音二度且低音在线上：低音附点从线上去的间改放到线下方的间，
                // 否则它与上方间里的高音附点落在同一间而重叠。
                if (end - start == 1 && steps[start] % 2 == 0) {
                    for (noteId in byStep.getValue(steps[start])) drops[noteId] = 1.0
                }
            }
            start = end + 1
        }
        if (shifts.isEmpty()) return SecondNoteheadShifts.NONE
        return SecondNoteheadShifts(shifts, dots, drops)
    }
}
