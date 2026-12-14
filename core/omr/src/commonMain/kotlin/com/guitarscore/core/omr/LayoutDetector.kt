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
 * 3. 相邻候选行合并成谱线带，丢掉过厚（> [LayoutConfig.maxLineThicknessPx]）的黑带；
 * 4. 按线距分组：线距突变（> 组内线距×[LayoutConfig.groupingGapRatio]）或满 6 条即换组；
 * 5. 线数 5 → 五线谱，6 → TAB，其余 → UNKNOWN；每组线数 ≥ [LayoutConfig.minStaffLines] 才保留；
 * 6. 每组按线距外扩 [LayoutConfig.marginSpaces] 倍得到内容带，并在相邻系统间按中线裁开。
 *
 * 边界输入（空图、空白页、全黑页、噪点页、单线、粗黑带）都返回空结果 + warning，**不抛异常**。
 * 已知局限：不做倾斜校正（小角度倾斜靠断口桥接容忍）；不做跨页合并；系统左右边界取整页宽。
 */
class LayoutDetector(
    private val config: LayoutConfig = LayoutConfig.DEFAULT,
) {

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

        val systems = buildSystems(kept, width, height, warnings)
        return PageLayout(width, height, systems, warnings)
    }

    // ── 二值化 ──────────────────────────────────────────────────────────────

    /**
     * 自适应均值阈值：暗像素条件 `pixel < 窗口均值 - C`，窗口为 min(宽,高)/除数（取奇数）。
     * 用「列和 + 横向滑动和」实现，避免整张积分图在 300dpi 页面上吃几十 MB。
     */
    private fun binarize(image: GrayImage): BooleanArray {
        val width = image.width
        val height = image.height
        val half = adaptiveWindow(width, height) / 2
        val px = image.pixels
        val mask = BooleanArray(width * height)

        val colSum = LongArray(width)
        var windowTop = 0
        var windowBottom = -1

        fun addRow(y: Int) {
            val offset = y * width
            for (x in 0 until width) colSum[x] += (px[offset + x].toInt() and 0xFF).toLong()
        }

        fun removeRow(y: Int) {
            val offset = y * width
            for (x in 0 until width) colSum[x] -= (px[offset + x].toInt() and 0xFF).toLong()
        }

        val c = config.adaptiveC.toLong()
        for (y in 0 until height) {
            val wantTop = max(0, y - half)
            val wantBottom = min(height - 1, y + half)
            while (windowBottom < wantBottom) {
                windowBottom++
                addRow(windowBottom)
            }
            while (windowTop < wantTop) {
                removeRow(windowTop)
                windowTop++
            }

            val areaRowFactor = (windowBottom - windowTop + 1).toLong()
            var horizontalSum = 0L
            var left = 0
            var right = -1
            val rowOffset = y * width
            for (x in 0 until width) {
                val wantLeft = max(0, x - half)
                val wantRight = min(width - 1, x + half)
                while (right < wantRight) {
                    right++
                    horizontalSum += colSum[right]
                }
                while (left < wantLeft) {
                    horizontalSum -= colSum[left]
                    left++
                }
                val area = areaRowFactor * (right - left + 1).toLong()
                val value = (px[rowOffset + x].toInt() and 0xFF).toLong()
                // value < sum/area - C  ⇔  value*area < sum - C*area（整数比较，无浮点误差）
                mask[rowOffset + x] = value * area < horizontalSum - c * area
            }
        }
        return mask
    }

    private fun adaptiveWindow(width: Int, height: Int): Int {
        val base = min(width, height) / config.adaptiveWindowDivisor
        var window = max(config.adaptiveWindowMin, base)
        if (window % 2 == 0) window += 1
        return window
    }

    // ── 谱线检测 ────────────────────────────────────────────────────────────

    private fun detectStaffLines(mask: BooleanArray, width: Int, height: Int): List<StaffLine> {
        val gapTolerance = max(MIN_GAP_TOLERANCE_PX, (width * config.gapToleranceFraction).toInt())
        val minSpanPx = width * config.minLineSpanFraction

        val candidateRows = ArrayList<Int>()
        val minDensity = config.minLineDensity
        for (y in 0 until height) {
            val rowOffset = y * width
            var segmentStart = -1
            var lastDark = -1
            var segmentDark = 0
            var bestSpan = 0
            var bestDark = 0

            fun finishSegment() {
                if (segmentStart >= 0) {
                    val span = lastDark - segmentStart + 1
                    if (span > bestSpan) {
                        bestSpan = span
                        bestDark = segmentDark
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
            if (bestSpan >= minSpanPx && bestDark >= bestSpan * minDensity) candidateRows += y
        }

        val lines = ArrayList<StaffLine>(candidateRows.size)
        var bandStart = -1
        var bandLast = -1
        for (y in candidateRows) {
            if (bandStart >= 0 && y == bandLast + 1) {
                bandLast = y
            } else {
                if (bandStart >= 0) addLineBand(lines, bandStart, bandLast)
                bandStart = y
                bandLast = y
            }
        }
        if (bandStart >= 0) addLineBand(lines, bandStart, bandLast)
        return lines
    }

    private fun addLineBand(lines: MutableList<StaffLine>, topRow: Int, bottomRow: Int) {
        val thickness = bottomRow - topRow + 1
        if (thickness <= config.maxLineThicknessPx) {
            lines += StaffLine(y = (topRow + bottomRow) / 2.0, thickness = thickness)
        }
    }

    // ── 分组与分类 ──────────────────────────────────────────────────────────

    private fun groupLines(lines: List<StaffLine>): List<List<StaffLine>> {
        val groups = ArrayList<List<StaffLine>>()
        var current = ArrayList<StaffLine>()
        for (line in lines) {
            if (current.isEmpty()) {
                current.add(line)
                continue
            }
            val gap = line.y - current.last().y
            val pitch = if (current.size >= 2) medianGap(current) else gap
            val fits = gap > 0.0 &&
                gap <= pitch * config.groupingGapRatio &&
                current.size < config.maxStaffLines
            if (fits) {
                current.add(line)
            } else {
                groups.add(current)
                current = ArrayList()
                current.add(line)
            }
        }
        if (current.isNotEmpty()) groups.add(current)
        return groups
    }

    private fun medianGap(group: List<StaffLine>): Double {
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

    private fun buildSystems(
        groups: List<List<StaffLine>>,
        pageWidth: Int,
        pageHeight: Int,
        warnings: MutableList<String>,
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

            val kind = classify(group.size)
            if (kind == StaffKind.UNKNOWN) unknownCount++
            systems += StaffSystem(
                index = i,
                kind = kind,
                lines = group,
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
    }
}

/** 便捷入口：对一页做版面切分。 */
fun detectPageLayout(
    image: GrayImage,
    config: LayoutConfig = LayoutConfig.DEFAULT,
): PageLayout = LayoutDetector(config).detect(image)
