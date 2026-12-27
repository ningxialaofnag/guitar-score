package com.guitarscore.core.omr

/**
 * 版面切分（T-0507 首批，ADR-011）：一页谱面先切成一个个「谱表系统」，并分清它是
 * 记谱五线谱还是六线 TAB。
 *
 * 为什么必须先切版：oemer 是钢琴大谱表 OMR，直接吃「五线谱 + TAB」页会把 TAB 当成
 * 第二个低音谱表、品位数字当成符头（`docs/handoff/oemer-spike.md` §9）。所以送进
 * 五线谱引擎的只能是 [StaffKind.NOTATION] 系统；TAB 系统只被涂白跳过，不参与识别。
 */
enum class StaffKind {
    /** 记谱谱表：五条线。 */
    NOTATION,

    /**
     * 六线 TAB：六条线、且组内几乎没有符干（见 LayoutConfig.tabMaxStemColumns）。
     * 六条线但带大量符干的组按五线谱+符梁误检处理，归 NOTATION。
     */
    TAB,

    /** 线数不是 5 也不是 6（缺线、误检或特殊记谱）。保留在结果里，但不得送进五线谱引擎。 */
    UNKNOWN,
}

/** 一条谱线：[y] 是行中心（像素，可为半整数），[thickness] 是合并后的行数。 */
data class StaffLine(
    val y: Double,
    val thickness: Int,
)

/** 一个谱表系统（属于同一组谱线的若干条线 + 它的内容带）。 */
data class StaffSystem(
    val index: Int,
    val kind: StaffKind,
    val lines: List<StaffLine>,
    /** 相邻谱线的中位间距（像素），衡量谱表大小。 */
    val linePitchPx: Double,
    /**
     * 系统内容带（原图像素，右下开区间）。上下各按 [LayoutConfig.marginSpaces] 倍
     * 线距外扩，并在相邻系统之间按中线裁开，因此**相邻系统的带不会重叠**；
     * 左/右固定为整页宽。裁剪结果可以直接交给识别引擎。
     */
    val band: PixelRect,
) {
    val lineCount: Int get() = lines.size
    val topLineY: Double get() = lines.first().y
    val bottomLineY: Double get() = lines.last().y
}

/**
 * 一页的版面切分结果。所有坐标都是原图像素，不是归一化坐标。
 *
 * [warnings] 是给人看的降级说明：空图/空白页/找不到谱线等边界输入返回空 [systems] 并
 * 写明原因，**不抛异常**（oemer 原型在空 bbox 上崩过，这里用类型与测试兜住）。
 */
data class PageLayout(
    val pageWidth: Int,
    val pageHeight: Int,
    val systems: List<StaffSystem>,
    val warnings: List<String>,
) {
    /** 只有这些系统才允许送进五线谱识别引擎。 */
    fun notationSystems(): List<StaffSystem> = systems.filter { it.kind == StaffKind.NOTATION }

    /** TAB 系统：不参与识别（六线谱只由算法生成）。 */
    fun tabSystems(): List<StaffSystem> = systems.filter { it.kind == StaffKind.TAB }

    fun unknownSystems(): List<StaffSystem> = systems.filter { it.kind == StaffKind.UNKNOWN }

    fun systemAt(index: Int): StaffSystem? = systems.firstOrNull { it.index == index }

    companion object {
        val EMPTY = PageLayout(0, 0, emptyList(), emptyList())
    }
}
