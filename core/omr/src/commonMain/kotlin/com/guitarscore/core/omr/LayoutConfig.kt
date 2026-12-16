package com.guitarscore.core.omr

/**
 * 版面切分的参数。默认值来自对四类页面的实测标定（见 `docs/handoff/omr-layout.md`）：
 * 本仓合成「五线谱 + TAB」页、真实出版吉他谱页、钢琴大谱表页，以及空白/全黑/噪点边界页。
 */
data class LayoutConfig(
    /**
     * 一行要被当成候选谱线，桥接小断口后必须攒够的暗像素跨度占页宽的比例。
     * 0.15 能覆盖「最后一行的短系统」（只有 2–3 个小节、约占页宽 24% 的行尾系统，
     * 例如本仓渲染页 p02/p03）；0.30 会把这种行尾系统整行丢掉。误检靠
     * [minLineDensity]、[groupingGapRatio] 与 [extentTolerancePitches] 一起挡住。
     */
    val minLineSpanFraction: Double = 0.15,

    /**
     * 桥接断口宽度占页宽的比例（默认 1/40 ≈ 31 px @1240）。谱线会被符头/TAB 品位数字
     * 盖断，允许小断口才不会把同一行拆成两截；断口太大又会把文字行误当谱线。
     * 1/60 在经 OMR 预处理放大的小图上会偏小：231 px 的小页放大 8 倍后，原本 8 px 的
     * 最小断口按页宽比例只有 31 px，而谱线被密集和弦盖断的实际断口约 47 px，整行会被
     * 拆成短段、进而把谱线组拆散（T-0008 语料 p08 实测）。1/40 仍远小于行间距。
     */
    val gapToleranceFraction: Double = 1.0 / 40.0,

    /**
     * 候选行跨度内至少要有的暗像素密度。真实谱线 ≥0.97（合成页）/ ≥0.86（真实出版页，
     * 局部被符头数字盖住最密的 TAB 线 0.896）；随机噪点页最高仅 0.55。0.70 把两者分开。
     */
    val minLineDensity: Double = 0.70,

    /** 合并后的谱线厚度上限（像素，下限）。整条黑带/粗边框比这厚，被当成噪声丢掉。 */
    val maxLineThicknessPx: Int = 8,

    /**
     * 谱线厚度上限的页高比例下限：实际上限取 `max(maxLineThicknessPx, 页高×本比例)`。
     * 小图经 OMR 预处理放大到约 3.675M 像素后（例如 231×237 的行尾系统放大近 9 倍），
     * 原本 1 px 的谱线会被插值成 10 余行；固定 8 px 上限会把所有谱线当噪声丢光
     *（T-0008 语料 p06–p10 实测 `no_staff_lines`）。31 px 的粗黑带在 240 px 高的页上
     * 仍远高于上限而下限 8 px 不变，因此边界用例仍被挡住。
     */
    val maxLineThicknessHeightFraction: Double = 0.02,

    /** 一个系统至少要有的谱线数；少于它的组当成碎片丢弃。 */
    val minStaffLines: Int = 4,

    /** 保留组的线数上限（当前分类固定 5→NOTATION、6→TAB；分组阶段上限见 [maxGroupingLines]）。 */
    val maxStaffLines: Int = 6,

    /**
     * 分组阶段最多收多少条线（T-0507 第 35 批）。分组结束后 [LayoutDetector] 会按组内
     * 中位线距把离群的线拆开（符梁、页边线），去掉短符梁后再按线数分类；若分组阶段就在
     * 6 条截断，谱表上方先混进来的符梁行会把真正的第 5 条谱线挤到下一组丢掉
     * （GAPS g19 实测：符梁 3623.5/3812.5 混入后组内凑满 6 条，底下的 3951.5 被踢出，
     * 5 线谱剩 4 线判成 UNKNOWN）。
     */
    val maxGroupingLines: Int = 12,

    /**
     * 相邻线距超过「当前组线距 × 这个比值」就另起一组。
     * 实测组内线距 11–15 px，组间（五线谱↔TAB 或两行系统之间）≥38 px，1.5 足够分开。
     */
    val groupingGapRatio: Double = 1.5,

    /**
     * 同一条谱线比组内中位范围「明显更短」多少倍线距就踢出组（乘以当前线距）。
     * 线距 8 px 时约 32 px：够容符头/谱号遮断导致的左右端差异，又能把离得远的
     * 短横线（TAB 上方的符梁、文字下划线等）挡在谱线组之外——实测这些短横线
     * 虽然与谱线横向跨度接近，但长度只有全宽的 15–30%，左右端差几百像素。
     * 只判「更短」、不判「更长」：谱线行被乐器名/小节线/符干接长是正常的，
     * GAPS 20 页首行系统里被 "Steel Guitar" 接长的那条中线曾因此把整组拆散。
     */
    val extentTolerancePitches: Double = 4.0,

    /**
     * 一条新线比组内中位宽度「长太多」就另起一组（T-0507 第 35 批）。
     *
     * GAPS g07/g11/g19 实测：谱表上方的符梁在逐行扫描里也是候选「线」（跨度占页宽
     * 15%–23%），紧挨着的中位线距只有 4 px，最下面一根谱线（全宽 2122 px）到来时
     * gap 12.5 px 仍不超过 1.5 倍线距，于是它被并进只有 334 px 宽的符梁组，5 线谱剩
     * 4 线被判成 UNKNOWN。这里限制新线不能比组内中位宽度长太多；乐器名把谱线接长
     * 几百像素（约 1.2 倍）仍远低于这个上限。
     */
    val extentMaxLengthRatio: Double = 2.0,

    /**
     * 组内宽度小于中位宽度这个比例的线，视为符梁/碎片并去掉（T-0507 第 36 批）。
     *
     * 谱表上方的符梁在逐行扫描里也是候选「线」（跨度占页宽 15%–23%），当它与谱线
     * 贴得近（间距 ≤ [groupingGapRatio]×线距）时，离群间隔分不开它；组内会多出第 6 条
     * 线，5 线谱被判成 TAB，整行指法/字母被跳过（GAPS 20 页实测）。同一系统的谱线等长，
     * 按中位宽度去掉明显更短的线即可；半宽比例 0.5 也能容下被乐器名/小节线接长的行。
     * 被短行拆开的同一条谱线（重复行）由 LayoutDetector 在分组前合并。
     */
    val minLineWidthRatio: Double = 0.5,

    /**
     * 六线组最多允许多少条「符干列」仍判为 TAB（T-0507 第 46 批）。
     *
     * 密集吉他记谱里符梁经常也是一条几乎通栏的横线，与 5 条谱线等距，5 线谱会被
     * 分成 6 线而误判 TAB（真实出版谱 10 个含 TAB 的抽样页里有 4 页其实是纯五线谱：
     * doc13-p0008 全页六线组、doc13-p0015、doc00-p0061、doc12-p0010）。六线组内
     * 竖向长笔画（符干，长度 2.2–3.8 倍线距，排除数字与通高小节线）的列数是可靠的
     * 区分：真实出版谱抽样里真 TAB 0–27 列，被误判的五线谱 49 列以上。超过本阈值按
     * NOTATION 处理，不再涂白。限制：带印刷符干的 TAB 也可能超过阈值，目前没有这种样本。
     */
    val tabMaxStemColumns: Int = 40,

    /** 系统带在线条上下各外扩多少倍线距。上下系统之间按中点裁开，不会重叠。 */
    val marginSpaces: Double = 2.5,

    /** 自适应阈值窗口 = max(最小窗口, min(宽,高) / 这个除数)，然后取奇数。 */
    val adaptiveWindowDivisor: Int = 32,
    val adaptiveWindowMin: Int = 21,

    /** 自适应阈值偏移 C：暗像素条件是 `pixel < 窗口均值 - C`。 */
    val adaptiveC: Int = 10,
) {
    init {
        require(minLineSpanFraction > 0.0 && minLineSpanFraction <= 1.0) {
            "minLineSpanFraction 须在 (0, 1]：$minLineSpanFraction"
        }
        require(gapToleranceFraction >= 0.0) { "gapToleranceFraction 不能为负：$gapToleranceFraction" }
        require(minLineDensity > 0.0 && minLineDensity <= 1.0) { "minLineDensity 须在 (0, 1]：$minLineDensity" }
        require(maxLineThicknessPx >= 1) { "maxLineThicknessPx 至少 1：$maxLineThicknessPx" }
        require(maxLineThicknessHeightFraction > 0.0 && maxLineThicknessHeightFraction < 1.0) {
            "maxLineThicknessHeightFraction 须在 (0, 1)：$maxLineThicknessHeightFraction"
        }
        require(minStaffLines >= 2) { "minStaffLines 至少 2：$minStaffLines" }
        require(maxStaffLines >= minStaffLines && maxStaffLines <= 6) {
            "maxStaffLines 须在 [$minStaffLines, 6]：$maxStaffLines"
        }
        require(maxGroupingLines >= maxStaffLines) {
            "maxGroupingLines 不能小于 maxStaffLines：$maxGroupingLines"
        }
        require(groupingGapRatio > 1.0) { "groupingGapRatio 须 > 1：$groupingGapRatio" }
        require(extentTolerancePitches > 0.0) { "extentTolerancePitches 须 > 0：$extentTolerancePitches" }
        require(extentMaxLengthRatio > 1.0) { "extentMaxLengthRatio 须 > 1：$extentMaxLengthRatio" }
        require(minLineWidthRatio > 0.0 && minLineWidthRatio < 1.0) {
            "minLineWidthRatio 须在 (0, 1)：$minLineWidthRatio"
        }
        require(marginSpaces >= 0.0) { "marginSpaces 不能为负：$marginSpaces" }
        require(adaptiveWindowDivisor >= 1) { "adaptiveWindowDivisor 至少 1" }
        require(adaptiveWindowMin >= 3) { "adaptiveWindowMin 至少 3" }
        require(adaptiveC >= 0) { "adaptiveC 不能为负：$adaptiveC" }
    }

    companion object {
        val DEFAULT = LayoutConfig()
    }
}
