package com.guitarscore.core.omr

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 版面切分器：灰度页 → [PageLayout]（谱表系统 + 五线谱/TAB 分类 + 内容带）。
 *
 * 纯 Kotlin、纯经典 CV、零平台依赖，jvm 与 iosArm64 共用同一份代码。
 * 处理步骤（参数见 [LayoutConfig]，实测标定见 `docs/handoff/omr-layout.md`）：
 *
 * 1. 自适应均值二值化（滑动窗口，O(宽×高) 时间、O(宽) 额外内存），抗拍照阴影；
 * 2. 逐行扫描，允许小断口桥接，统计暗像素跨度 ≥ 页宽×[LayoutConfig.minLineSpanFraction] 的行；
 * 3. 相邻候选行合并成谱线带，丢掉过厚（> [LayoutConfig.maxLineThicknessPx]）的黑带，
 *    并记录该带的横向范围（取带内跨度最大的一行）；
 * 4. 合并同一条谱线被行扫描拆出的相邻重复行（间距 ≤ 前后相邻间距较小者的 0.35 倍，
 *    保留较宽那条；T-0507 第 36 批）；
 * 5. 按线距、横向范围与宽度比分组成组：线距突变（> 组内线距×[LayoutConfig.groupingGapRatio]）、
 *    横向范围与组内中位范围差超过 [LayoutConfig.extentTolerancePitches]×线距、新线比组内
 *    中位宽度长超过 [LayoutConfig.extentMaxLengthRatio] 倍、或满
 *    [LayoutConfig.maxGroupingLines] 条即换组；分组后按组内中位线距拆离群间隔，再按组内
 *    中位宽度去掉短于 [LayoutConfig.minLineWidthRatio] 的符梁/碎片；
 * 6. 线数 5 → 五线谱，6 → TAB，其余 → UNKNOWN；每组线数 ≥ [LayoutConfig.minStaffLines] 才保留；
 * 7. 每组按线距外扩 [LayoutConfig.marginSpaces] 倍得到内容带，并在相邻系统间按中线裁开。
 *
 * 边界输入（空图、空白页、全黑页、噪点页、单线、粗黑带）都返回空结果 + warning，**不抛异常**。
 * 已知局限：不做倾斜校正（小角度倾斜靠断口桥接容忍）；不做跨页合并；系统左右边界取整页宽。
 */
class LayoutDetector(
    private val config: LayoutConfig = LayoutConfig.DEFAULT,
) {

    /**
     * 调试用：只跑二值化 + 行扫描，返回**未分组**的候选谱线，每行
     * `y thickness left right`（T-0507 第 36 批，`omr-corpus layout --dump-lines` 使用）。
     * 不改变检测行为。
     */
    fun dumpDetectedLines(image: GrayImage): List<String> {
        if (image.width < MIN_SIDE || image.height < MIN_SIDE) return emptyList()
        val mask = binarize(image)
        return detectStaffLines(mask, image.width, image.height).map {
            "${it.y} ${it.thickness} ${it.left} ${it.right}"
        }
    }

    fun detect(image: GrayImage): PageLayout {
        val width = image.width
        val height = image.height
        if (width < MIN_SIDE || height < MIN_SIDE) {
            return PageLayout(width, height, emptyList(), listOf(WARN_IMAGE_TOO_SMALL))
        }

        val mask = binarize(image)
        val lines = detectStaffLines(mask, width, height)
        if (lines.isEmpty()) {
            return PageLayout(width, height, emptyList(), listOf(WARN_NO_STAFF_LINES))
        }

        val groups = groupLines(lines)
        val warnings = ArrayList<String>(2)
        val kept = groups.filter { it.size >= config.minStaffLines }
        if (kept.size < groups.size) {
            warnings += "${WARN_FRAGMENTS_DROPPED}:${groups.size - kept.size}"
        }
        if (kept.isEmpty()) {
            warnings += WARN_NO_STAFF_SYSTEMS
            return PageLayout(width, height, emptyList(), warnings)
        }

        val systems = buildSystems(kept, width, height, warnings, mask)
        return PageLayout(width, height, systems, warnings)
    }

    // ── 二值化 ──────────────────────────────────────────────────────────────

    /** 自适应均值二值化；实现抽到 [OmrBinarizer] 供去倾斜共用。 */
    private fun binarize(image: GrayImage): BooleanArray = OmrBinarizer.adaptiveMean(image, config)

    // ── 谱线检测 ────────────────────────────────────────────────────────────

    /** 行扫描得到的候选谱线带：y 是行中心，left/right 是该带最强一行的横向范围。 */
    private data class DetectedStaffLine(
        val y: Double,
        val thickness: Int,
        val left: Int,
        val right: Int,
    )

    private data class RowSpan(val y: Int, val span: Int, val left: Int, val right: Int)

    private fun detectStaffLines(mask: BooleanArray, width: Int, height: Int): List<DetectedStaffLine> {
        val gapTolerance = max(MIN_GAP_TOLERANCE_PX, (width * config.gapToleranceFraction).toInt())
        val minSpanPx = width * config.minLineSpanFraction

        val candidateRows = ArrayList<RowSpan>()
        val minDensity = config.minLineDensity
        for (y in 0 until height) {
            val rowOffset = y * width
            var segmentStart = -1
            var lastDark = -1
            var segmentDark = 0
            var bestSpan = 0
            var bestDark = 0
            var bestLeft = 0
            var bestRight = 0

            fun finishSegment() {
                if (segmentStart >= 0) {
                    val span = lastDark - segmentStart + 1
                    if (span > bestSpan) {
                        bestSpan = span
                        bestDark = segmentDark
                        bestLeft = segmentStart
                        bestRight = lastDark
                    }
                }
                segmentStart = -1
                lastDark = -1
                segmentDark = 0
            }

            for (x in 0 until width) {
                if (mask[rowOffset + x]) {
                    if (segmentStart < 0) segmentStart = x
                    lastDark = x
                    segmentDark++
                } else if (segmentStart >= 0 && x - lastDark > gapTolerance) {
                    finishSegment()
                }
            }
            finishSegment()

            // 跨度够长且暗像素密度够高才算候选谱线：只看「桥接后暗像素数」会把随机噪点
            // （密度约 0.5）整行收进来，实测真实谱线密度 ≥0.86。
            if (bestSpan >= minSpanPx && bestDark >= bestSpan * minDensity) {
                candidateRows += RowSpan(y = y, span = bestSpan, left = bestLeft, right = bestRight)
            }
        }

        // 相邻候选行合并成谱线带；横向范围取带内跨度最大的一行（同一谱线不同行可能因为
        // 符头/谱号遮挡只留下较短的连续段，取最长的一行才代表这条谱线的真实范围）。
        val lines = ArrayList<DetectedStaffLine>()
        val band = ArrayList<RowSpan>()
        // 放大后的页面谱线行数会随缩放同比变粗（小图放大约 9 倍时 1 px 线变成 10 余行），
        // 上限至少按页高的固定比例放宽，否则整页谱线会被当噪声丢光。
        val maxThickness = max(
            config.maxLineThicknessPx,
            (height * config.maxLineThicknessHeightFraction).toInt(),
        )
        fun flushBand() {
            if (band.isNotEmpty()) {
                val thickness = band.size
                if (thickness <= maxThickness) {
                    val strongest = band.maxByOrNull { it.span }!!
                    lines += DetectedStaffLine(
                        y = (band.first().y + band.last().y) / 2.0,
                        thickness = thickness,
                        left = strongest.left,
                        right = strongest.right,
                    )
                }
                band.clear()
            }
        }
        for (row in candidateRows) {
            if (band.isNotEmpty() && row.y == band.last().y + 1) {
                band.add(row)
            } else {
                flushBand()
                band.add(row)
            }
        }
        flushBand()
        return lines
    }

    // ── 分组与分类 ──────────────────────────────────────────────────────────

    private fun groupLines(linesIn: List<DetectedStaffLine>): List<List<DetectedStaffLine>> {
        val lines = mergeDuplicateLines(linesIn)
        val groups = ArrayList<List<DetectedStaffLine>>()
        var current = ArrayList<DetectedStaffLine>()
        for (line in lines) {
            if (current.isEmpty()) {
                current.add(line)
                continue
            }
            val gap = line.y - current.last().y
            val pitch = if (current.size >= 2) medianGap(current) else gap
            val extentTolerance = pitch * config.extentTolerancePitches
            // 第 35 批：新线比组内中位宽度长太多（如符梁组只有 334 px、下一根是全宽 2122 px
            // 的谱线）说明是另一类对象，不能并进组里——否则谱线会被符梁「带走」。
            // 第 36 批：同一条谱线被行扫描拆出的重复行先合并，剩余的单线碎片不会再让
            // 后面的整排谱线被「长太多」拆走。
            val width = line.right - line.left
            val notGrosslyLonger = width <= medianWidth(current) * config.extentMaxLengthRatio + extentTolerance
            // 横向范围只挡「明显更短」的线：谱线被乐器名（如 "Steel Guitar"）、小节线或
            // 符干碰到的行会向左右延伸，比组内中位范围**更长**，这不是另一条短横线。
            // 早期用左右端绝对差会把第一行谱表里被乐器名接长的那条中线踢出组，整组
            // 5 线被拆成 2+1+2 三个碎片丢掉（GAPS 20 页的 g02/g10 实测首行系统丢失）。
            val fits = gap > 0.0 &&
                gap <= pitch * config.groupingGapRatio &&
                current.size < config.maxGroupingLines &&
                notGrosslyLonger &&
                line.left <= medianEdge(current) { it.left } + extentTolerance &&
                line.right >= medianEdge(current) { it.right } - extentTolerance
            if (fits) {
                current.add(line)
            } else {
                groups.add(current)
                current = ArrayList()
                current.add(line)
            }
        }
        if (current.isNotEmpty()) groups.add(current)
        // 组的前两条线只有一对间距时，pitch 就等于这条间距，任何第二条线都会被接受；
        // 若它其实是一条远离谱表的页边线/装饰线（合成退化页 p11/p15 顶部实测），会一直
        // 留在组里把 5 线谱变成 6 线、误判成 TAB。分组结束后按组内中位线距把这种异常
        // 大间隔拆开，碎片会由 minStaffLines 过滤掉。
        val normalized = ArrayList<List<DetectedStaffLine>>(groups.size)
        for (group in groups) {
            for (part in splitOutlierGaps(group)) normalized += dropGrosslyShortLines(part)
        }
        return normalized
    }

    /**
     * 第 36 批：同一条谱线偶尔被行扫描拆成上下两行（例如 y=469 的全宽行和 y=472 的
     * 右侧短行），两行都不连续，行带合并（只合并相邻行）把它们留成两条候选线。这类
     * 重复行会让后面的分组以短行为基准把整排谱线拆碎。相邻候选线的间距小于「前后
     * 相邻间距较小者」的 [DUPLICATE_LINE_RATIO] 倍时视为同一谱线的重复行：保留较宽
     * 那条的 y 与左右范围，厚度相加。
     */
    private fun mergeDuplicateLines(lines: List<DetectedStaffLine>): List<DetectedStaffLine> {
        if (lines.size < 2) return lines
        val out = ArrayList<DetectedStaffLine>(lines.size)
        var i = 0
        while (i < lines.size) {
            var cur = lines[i]
            var last = i
            while (last + 1 < lines.size) {
                val next = lines[last + 1]
                val gap = next.y - cur.y
                // 用候选对「前后两侧」的相邻间距估算局部线距：末尾那对谱线后面是系统间
                // 大空白，只看后一段会把正常的最后两条谱线误并成一条。
                var ref = Double.MAX_VALUE
                if (i > 0) ref = min(ref, lines[i].y - lines[i - 1].y)
                if (last + 2 < lines.size) ref = min(ref, lines[last + 2].y - next.y)
                if (gap <= 0.0 || ref == Double.MAX_VALUE || gap > ref * DUPLICATE_LINE_RATIO) break
                // 保留较宽那条的范围与 y：短行常只覆盖谱线的一段（或被谱线外的
                // 符号拉长），取并集会把范围撑到后面谱线之外，让后续谱线被误拒。
                val curWidth = cur.right - cur.left
                val nextWidth = next.right - next.left
                cur = if (curWidth >= nextWidth) {
                    DetectedStaffLine(cur.y, cur.thickness + next.thickness, cur.left, cur.right)
                } else {
                    DetectedStaffLine(next.y, cur.thickness + next.thickness, next.left, next.right)
                }
                last++
            }
            out += cur
            i = last + 1
        }
        return out
    }

    /**
     * 第 36 批：组内宽度远小于中位宽度的线是符梁/碎片（同一系统的谱线等长）。符梁与
     * 谱线贴得近时（间距不超过 1.5 倍线距）离群间隔拆不开它，组内会多留一条线，5 线谱
     * 被判成 6 线 TAB；这里按 [LayoutConfig.minLineWidthRatio] 去掉。
     */
    private fun dropGrosslyShortLines(group: List<DetectedStaffLine>): List<DetectedStaffLine> {
        if (group.size < 2) return group
        val median = medianWidth(group)
        if (median <= 0) return group
        val threshold = median * config.minLineWidthRatio
        val kept = group.filter { it.right - it.left >= threshold }
        return if (kept.isEmpty()) group else kept
    }

    private fun splitOutlierGaps(group: List<DetectedStaffLine>): List<List<DetectedStaffLine>> {
        if (group.size < 3) return listOf(group)
        val gaps = DoubleArray(group.size - 1) { group[it + 1].y - group[it].y }
        val sorted = gaps.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
        val threshold = median * config.groupingGapRatio
        var splitAt = -1
        var maxGap = threshold
        for (i in gaps.indices) {
            if (gaps[i] > maxGap) {
                maxGap = gaps[i]
                splitAt = i
            }
        }
        if (splitAt < 0) return listOf(group)
        val left = group.subList(0, splitAt + 1)
        val right = group.subList(splitAt + 1, group.size)
        return splitOutlierGaps(left) + splitOutlierGaps(right)
    }

    private fun medianEdge(group: List<DetectedStaffLine>, edge: (DetectedStaffLine) -> Int): Int {
        val values = group.map(edge).sorted()
        return values[values.size / 2]
    }

    private fun medianWidth(group: List<DetectedStaffLine>): Int {
        val widths = group.map { it.right - it.left }.sorted()
        return widths[widths.size / 2]
    }

    private fun medianGap(group: List<DetectedStaffLine>): Double {
        val count = group.size - 1
        if (count <= 0) return 0.0
        val diffs = DoubleArray(count) { group[it + 1].y - group[it].y }
        diffs.sort()
        val mid = count / 2
        return if (count % 2 == 1) diffs[mid] else (diffs[mid - 1] + diffs[mid]) / 2.0
    }

    private fun classify(lineCount: Int): StaffKind = when (lineCount) {
        5 -> StaffKind.NOTATION
        6 -> StaffKind.TAB
        else -> StaffKind.UNKNOWN
    }

    /**
     * 六线组里的「符干列」数：在谱线上下各一线距的纵向范围内，一条 x 列上最长的
     * 连续暗像素长度落在 [2.2, 3.8] 倍线距的列数。真 TAB 只有小节线（≥4 倍线距）
     * 和数字（≤1.5 倍），很少落在这个区间；五线谱的符干大量落在这里。
     */
    private fun verticalStemColumns(
        mask: BooleanArray,
        width: Int,
        height: Int,
        group: List<DetectedStaffLine>,
    ): Int {
        val pitch = medianGap(group)
        if (pitch <= 0.0) return 0
        val top = (group.first().y - pitch).toInt().coerceIn(0, height)
        val bottom = (group.last().y + pitch).toInt().coerceIn(0, height)
        if (bottom <= top) return 0
        val left = medianEdge(group) { it.left }.coerceIn(0, width)
        val right = medianEdge(group) { it.right }.coerceIn(left, width)
        val minRun = pitch * 2.2
        val maxRun = pitch * 3.8
        var count = 0
        for (x in left until right) {
            var best = 0
            var run = 0
            for (y in top until bottom) {
                if (mask[y * width + x]) {
                    run++
                    if (run > best) best = run
                } else {
                    run = 0
                }
            }
            if (best >= minRun && best <= maxRun) count++
        }
        return count
    }

    private fun classifyGroup(
        group: List<DetectedStaffLine>,
        mask: BooleanArray,
        width: Int,
        height: Int,
    ): StaffKind {
        val lineCount = group.size
        if (lineCount != 6) return classify(lineCount)
        return if (verticalStemColumns(mask, width, height, group) > config.tabMaxStemColumns) {
            StaffKind.NOTATION
        } else {
            StaffKind.TAB
        }
    }

    private fun buildSystems(
        groups: List<List<DetectedStaffLine>>,
        pageWidth: Int,
        pageHeight: Int,
        warnings: MutableList<String>,
        mask: BooleanArray,
    ): List<StaffSystem> {
        val count = groups.size
        val pitches = DoubleArray(count) { medianGap(groups[it]) }
        val rawTop = DoubleArray(count)
        val rawBottom = DoubleArray(count)
        for (i in 0 until count) {
            val group = groups[i]
            val pitch = pitches[i]
            val margin = pitch * config.marginSpaces
            rawTop[i] = group.first().y - margin
            rawBottom[i] = group.last().y + margin
        }
        // 相邻系统之间按中线裁开，保证内容带不重叠（先裁双精度，再转整数时保持同一条分界）。
        for (i in 0 until count - 1) {
            val boundary = (groups[i].last().y + groups[i + 1].first().y) / 2.0
            if (rawBottom[i] > boundary) rawBottom[i] = boundary
            if (rawTop[i + 1] < boundary) rawTop[i + 1] = boundary
        }

        val systems = ArrayList<StaffSystem>(count)
        var unknownCount = 0
        var prevBottom = 0
        for (i in 0 until count) {
            val group = groups[i]
            var top = floor(rawTop[i]).toInt().coerceIn(0, pageHeight)
            var bottom = ceil(rawBottom[i]).toInt().coerceIn(0, pageHeight)
            // 用同一整数分界切开上下系统：上一个 bottom 与这一个 top 同值，不重叠也不留缝。
            if (i > 0) top = max(top, prevBottom)
            if (bottom <= top) bottom = min(pageHeight, top + 1)
            if (bottom <= top) top = max(0, bottom - 1)
            prevBottom = bottom

            val kind = classifyGroup(group, mask, pageWidth, pageHeight)
            if (kind == StaffKind.UNKNOWN) unknownCount++
            systems += StaffSystem(
                index = i,
                kind = kind,
                lines = group.map { StaffLine(y = it.y, thickness = it.thickness) },
                linePitchPx = pitches[i],
                band = PixelRect(left = 0, top = top, right = pageWidth, bottom = bottom),
            )
        }
        if (unknownCount > 0) warnings += "${WARN_UNKNOWN_SYSTEMS}:$unknownCount"
        return systems
    }

    companion object {
        const val WARN_IMAGE_TOO_SMALL = "image_too_small"
        const val WARN_NO_STAFF_LINES = "no_staff_lines"
        const val WARN_NO_STAFF_SYSTEMS = "no_staff_systems"
        const val WARN_FRAGMENTS_DROPPED = "fragments_dropped"
        const val WARN_UNKNOWN_SYSTEMS = "unknown_systems"

        /** 小于这个边长的图不做切版，直接返回 image_too_small。 */
        const val MIN_SIDE = 16

        /** 断口桥接的最小宽度：小图也至少 8px，否则 1/60 页宽在 200px 小图上只有 3px。 */
        const val MIN_GAP_TOLERANCE_PX = 8

        /** 相邻候选线间距 ≤ 前后相邻间距较小者的这么多倍时，视为同一条谱线的重复行。 */
        private const val DUPLICATE_LINE_RATIO = 0.35
    }
}

/** 便捷入口：对一页做版面切分。 */
fun detectPageLayout(
    image: GrayImage,
    config: LayoutConfig = LayoutConfig.DEFAULT,
): PageLayout = LayoutDetector(config).detect(image)
