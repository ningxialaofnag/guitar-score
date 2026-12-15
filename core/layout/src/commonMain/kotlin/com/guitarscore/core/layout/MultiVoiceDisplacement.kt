package com.guitarscore.core.layout

import com.guitarscore.contract.StemDirection

/**
 * 同一列里同向符干的声部横向错位（L-D12）。
 *
 * L-D11 按 `voice_index` 拆出独立符干组后，一列最多只有左右两个符干位置：向上贴
 * `event_x` 右缘、向下贴左缘。若两个声部都向上（或都向下），它们会共用同一根符干
 * 的位置，符头也叠在同一个 x 上。本对象在同一方向的声部之间按**平均线位**排序，
 * 最低的声部留在 `event_x`，其余依次右移一个
 * [LayoutRules.notehead_width_spaces]；L-D13 的装饰音列用 `headWidthSpaces =
 * grace_notehead_width_spaces`。这样：
 *
 * - 两路同向声部：较低的一路原位，较高的一路右移一个符头宽（与 L-D10b 二度高音
 *   右移的读法一致，符头右缘与另一路的符头左缘刚好相接）；
 * - 三路同向声部：按线位从低到高分别偏移 0、1、2 个符头宽；
 * - 方向相反的声部不参与：它们本来就分在 `event_x` 左右两侧，既有两路多声部谱面
 *   （视觉 18）逐位不变；
 * - 只看**同一列**的声部组：某列只有一路同向声部时偏移为 0，单声部谱面零变化。
 *
 * 偏移量只作用于五线谱侧的声部字形（符头/加线/附点/临时记号/符干/符尾/符杠）与
 * 弧端点；`event_x` 仍是每列唯一的横向坐标来源（F-04），TAB 侧的品位数字/圈号/
 * pima 也仍共用 `event_x`。宽度模型用同一份偏移量更新左右包络。
 */
internal object MultiVoiceDisplacement {

    /**
     * 返回 `voice_index → 额外右移量（space）`；没有同向冲突的声部不在表里。
     *
     * [stepsOf] 由调用方给出（排版与宽度模型都用 `VerticalMapper::staffSteps`），
     * 组内音高取平均线位；平均线位相同时按 `voice_index` 稳定排序。
     */
    fun offsets(
        groups: List<StemGroupInfo>,
        rules: LayoutRules,
        stepsOf: (LayoutEvent) -> Int?,
        /** 同向声部的步长；普通列用普通符头宽，装饰音列用缩小的装饰音符头宽。 */
        headWidthSpaces: Double = rules.notehead_width_spaces,
    ): Map<Int, Double> {
        if (groups.size < 2) return emptyMap()
        val shifts = HashMap<Int, Double>()
        for (direction in StemDirection.entries) {
            val sameDirection = groups.filter {
                it.direction == direction && it.events.isNotEmpty()
            }
            if (sameDirection.size < 2) continue
            val ordered = sameDirection
                .map { group ->
                    val steps = group.events.mapNotNull(stepsOf)
                    val average = if (steps.isEmpty()) {
                        Double.MAX_VALUE
                    } else {
                        steps.sum().toDouble() / steps.size
                    }
                    group to average
                }
                .sortedWith(compareBy({ it.second }, { it.first.voiceIndex }))
            for (index in 1 until ordered.size) {
                shifts[ordered[index].first.voiceIndex] = index * headWidthSpaces
            }
        }
        return shifts
    }
}
