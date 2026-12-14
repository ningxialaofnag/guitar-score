package com.guitarscore.core.omr

/**
 * 一条识别出的小节线（T-0507 后处理：谱线语义化）。
 *
 * [x] 是线中心（blob 质心 x）；[blob] 保留原始候选，便于回溯置信度与包围盒。
 * 小节线只属于 [StaffKind.NOTATION] 系统。
 */
data class OmrBarline(
    val blob: OmrBlob,
    val systemIndex: Int,
    val x: Double,
)

/**
 * 从 seg_net 的「符干 / 休止符 / 小节线」合并通道里挑出小节线。
 *
 * 判定依据（都在系统自己的 [StaffSystem.linePitchPx] 上归一化，不依赖页面 DPI）：
 * - 高度至少 [minHeightInPitches] 个行距（五条线满跨 = 4 个行距），排除符干
 *   （符干约 1.75 个行距）与四分休止符（约 1.5 个行距）；
 * - 宽度不超过 [maxWidthInPitches] 个行距（小节线是细竖线）；
 * - 包围盒竖向上必须覆盖整组谱线：`top <= 顶线 + 1 行距` 且 `bottom >= 底线 - 1 行距`；
 * - 质心落在系统内容带内（TAB/UNKNOWN 系统不参与）。
 *
 * 双小节线/反复记号是两条相邻竖线，间距通常小于一个行距：在 [mergeGapInPitches]
 * 范围内的小节线合并为一个边界（取 x 平均值），避免把两条线之间切成一个空小节。
 * 结果按 (systemIndex, x) 排序。
 */
class OmrBarlineDetector(
    val minHeightInPitches: Double = 3.0,
    val maxWidthInPitches: Double = 1.0,
    val mergeGapInPitches: Double = 0.75,
) {
    init {
        require(minHeightInPitches > 0.0) { "minHeightInPitches 必须为正：$minHeightInPitches" }
        require(maxWidthInPitches > 0.0) { "maxWidthInPitches 必须为正：$maxWidthInPitches" }
        require(mergeGapInPitches >= 0.0) { "mergeGapInPitches 不能为负：$mergeGapInPitches" }
    }

    fun detect(seg: SegShapes, layout: PageLayout): List<OmrBarline> {
        val result = ArrayList<OmrBarline>()
        for (system in layout.notationSystems()) {
            val pitch = system.linePitchPx
            require(pitch > 0.0) { "系统 #${system.index} 的行距必须为正：$pitch" }
            val band = system.band
            val candidates = seg.stemsRestsBarlines
                .filter { blob ->
                    blob.centroidY >= band.top && blob.centroidY < band.bottom &&
                        blob.height >= minHeightInPitches * pitch &&
                        blob.width <= maxWidthInPitches * pitch &&
                        blob.rect.top <= system.topLineY + pitch &&
                        blob.rect.bottom >= system.bottomLineY - pitch
                }
                .map { OmrBarline(it, system.index, it.centroidX) }
                .sortedBy { it.x }
            result += mergeAdjacent(candidates, mergeGapInPitches * pitch)
        }
        return result.sortedWith(compareBy({ it.systemIndex }, { it.x }))
    }

    private fun mergeAdjacent(sorted: List<OmrBarline>, gap: Double): List<OmrBarline> {
        if (sorted.isEmpty()) return emptyList()
        val merged = ArrayList<OmrBarline>()
        var first = sorted.first()
        var last = first
        var sumX = first.x
        var count = 1
        for (next in sorted.drop(1)) {
            if (next.x - last.x <= gap) {
                sumX += next.x
                count++
                last = next
            } else {
                merged += first.copy(x = sumX / count)
                first = next
                last = next
                sumX = next.x
                count = 1
            }
        }
        merged += first.copy(x = sumX / count)
        return merged
    }
}

/**
 * 小节映射：给定系统与 x，得出符头（或任何事件）落在该系统第几个小节。
 *
 * 约定：小节线位于**小节末尾**，因此 `measureIndexOf` 等于「x 严格右侧之前的线数」。
 * 第一条小节线左侧（含 x 等于第一条线之前的位置）是第 0 小节；最后一条小节线右侧
 * 是最后一个可见小节（可能是不完整小节）。没有小节线的系统恒为第 0 小节。
 */
class OmrMeasureMap(barlines: List<OmrBarline>) {
    val barlines: List<OmrBarline> = barlines.sortedWith(compareBy({ it.systemIndex }, { it.x }))

    private val bySystem: Map<Int, List<OmrBarline>> = this.barlines.groupBy { it.systemIndex }

    fun barlinesOf(systemIndex: Int): List<OmrBarline> = bySystem[systemIndex].orEmpty()

    /** 该系统的小节数 = 小节线数 + 1（含末尾可能不完整的小节）。 */
    fun measureCount(systemIndex: Int): Int = barlinesOf(systemIndex).size + 1

    /** x 是否落在某个已识别小节线的左侧（即不是位于线本身右侧的空小节）。 */
    fun measureIndexOf(systemIndex: Int, x: Double): Int =
        barlinesOf(systemIndex).count { it.x < x }
}
