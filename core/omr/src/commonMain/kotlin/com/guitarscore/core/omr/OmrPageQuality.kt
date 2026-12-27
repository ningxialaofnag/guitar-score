package com.guitarscore.core.omr

import com.guitarscore.core.omr.homr.HomrGrayscale
import com.guitarscore.core.omr.homr.HomrRgbImage
import kotlin.math.abs

/** 页面质量警告的稳定代码。 */
enum class PageQualityCode {
    /** 倾斜角估计值超过 8°（方案 §6.2 质量评分表）。 */
    TILT,
    /** 谱线间距小于 8 px（有效分辨率不足）。 */
    RESOLUTION,
    /** 拉普拉斯方差小于 100（画面偏糊）。 */
    SHARPNESS,
    /** 直方图双峰缺失面积占比超过 30%（过曝/欠曝/低对比）。 */
    EXPOSURE,
    /** 谱线断裂长度占比超过 15%（反光、褶皱、断线）。 */
    LINE_CONTINUITY,
    /** 没有检出任何谱表（封面/文字页/全 TAB/页太小）。 */
    NO_STAFF,
}

data class PageQualityWarning(val code: PageQualityCode, val message: String)

/**
 * 一页的量化质量指标（详细方案 v1.3 §6.2 质量评分表）。
 *
 * 阈值：倾斜 >8° 警告（>2° 识别时会自动去倾斜）；线距 <8 px；
 * 拉普拉斯方差 <100；直方图双峰缺失面积 >30%；谱线断裂长度占比 >15%。
 */
data class PageQualityMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val skewAngleDegrees: Double,
    val skewReliable: Boolean,
    /** 五线谱系统的中位线距（像素）；页面没有五线谱时为 null。 */
    val staffLineSpacingPx: Double?,
    val sharpness: Double,
    /** 1 −（近黑峰或近白峰 ±24 灰度内的像素占比）；双峰不存在/相距 <64 时记 1.0。 */
    val bimodalMissingFraction: Double,
    /** 谱线断裂长度 / 谱线首末暗像素跨度；没有谱线时为 0。 */
    val lineBreakFraction: Double,
    /** 亮度直方图暗峰（0–127 内峰值，占比不足 1% 时为 null）。 */
    val darkPeak: Int?,
    val brightPeak: Int?,
    val notationSystemCount: Int,
    val tabSystemCount: Int,
    val unknownSystemCount: Int,
)

data class OmrPageQuality(
    val metrics: PageQualityMetrics,
    val warnings: List<PageQualityWarning>,
) {
    /** 任意一项超过阈值；调用方应把警告展示给用户（不阻止继续识别）。 */
    val requiresReview: Boolean get() = warnings.isNotEmpty()

    companion object {
        val EMPTY = OmrPageQuality(
            PageQualityMetrics(0, 0, 0.0, false, null, 0.0, 0.0, 0.0, null, null, 0, 0, 0),
            emptyList(),
        )
    }
}

/**
 * 识别前的页面质量评分（详细方案 §6.2）。
 *
 * 纯图像统计，不跑模型；一页通常几十到几百毫秒。指标与阈值都按方案表格，
 * 输出给人看的中文警告；**不修改原始图**，也不阻止调用方继续识别——
 * 何时重拍由用户决定。
 */
object OmrPageQualityAnalyzer {
    const val AUTO_CORRECT_SKEW_DEGREES = 2.0
    const val WARN_SKEW_DEGREES = 8.0
    const val WARN_LINE_SPACING_PX = 8.0
    const val WARN_SHARPNESS = 100.0
    const val WARN_BIMODAL_MISSING = 0.30
    const val WARN_LINE_BREAK = 0.15

    /** 暗/亮峰邻域半宽（灰度级）。 */
    private const val PEAK_BAND = 24
    /** 双峰间距小于此值就不算「双峰」。 */
    private const val MIN_PEAK_SEPARATION = 64
    /**
     * 一个峰至少占全页像素的比例，低于它视为该峰不存在。
     * 干净印刷谱的墨迹常常不到全页 1%（实测 2064×2752 的清晰 OMR 演示页约 0.9%），
     * 用 1% 会把干净页误报成「双峰缺失 100%」；0.1% 只挡纯白/纯灰页。
     */
    private const val MIN_PEAK_SHARE = 0.001

    fun analyzeRgb(rgb: ByteArray, width: Int, height: Int): OmrPageQuality {
        require(width >= 0 && height >= 0) { "尺寸不能为负：${width}x$height" }
        require(rgb.size == width * height * 3) {
            "RGB 像素数 ${rgb.size} 与尺寸 ${width}x$height 不符"
        }
        return analyze(HomrGrayscale.fromRgb(HomrRgbImage(width, height, rgb)))
    }

    fun analyze(gray: GrayImage): OmrPageQuality {
        val width = gray.width
        val height = gray.height
        val pixelCount = width.toLong() * height.toLong()
        if (width < 8 || height < 8 || pixelCount == 0L) {
            val metrics = PageQualityMetrics(
                widthPx = width, heightPx = height, skewAngleDegrees = 0.0,
                skewReliable = false, staffLineSpacingPx = null, sharpness = 0.0,
                bimodalMissingFraction = 0.0, lineBreakFraction = 0.0,
                darkPeak = null, brightPeak = null,
                notationSystemCount = 0, tabSystemCount = 0, unknownSystemCount = 0,
            )
            return OmrPageQuality(
                metrics,
                listOf(PageQualityWarning(PageQualityCode.NO_STAFF, "页面过小（${width}x$height），无法评估质量")),
            )
        }

        val warnings = mutableListOf<PageQualityWarning>()

        val deskewer = OmrDeskewer()
        val estimate = deskewer.estimate(gray)
        val angle = estimate.angleDegrees
        val maxAngle = deskewer.maxAngleDegrees
        if (estimate.reliable && abs(angle) > WARN_SKEW_DEGREES) {
            val message = if (abs(angle) >= maxAngle - 0.25) {
                "页面倾斜超过 ${maxAngle.toInt()}°（估计值已到搜索上限），请摆正或重拍；识别时最多校正 ${maxAngle.toInt()}°"
            } else {
                "页面倾斜约 ${format1(abs(angle))}°（>8°），识别时会自动去倾斜；摆正后重拍更稳"
            }
            warnings += PageQualityWarning(PageQualityCode.TILT, message)
        }

        val corrected = if (estimate.reliable && abs(angle) >= 0.1) {
            GrayImageRotator.rotate(gray, -angle)
        } else {
            gray
        }
        val layout = runCatching { detectPageLayout(corrected) }.getOrNull()
        val notation = layout?.notationSystems().orEmpty()
        val spacing = median(notation.map { it.linePitchPx }.filter { it > 0.0 })
        if (spacing != null && spacing < WARN_LINE_SPACING_PX) {
            warnings += PageQualityWarning(
                PageQualityCode.RESOLUTION,
                "谱线间距 ${format1(spacing)} px（<8 px）：分辨率偏低，请靠近拍摄或提高清晰度",
            )
        }

        val sharpness = laplacianVariance(gray)
        if (sharpness < WARN_SHARPNESS) {
            warnings += PageQualityWarning(
                PageQualityCode.SHARPNESS,
                "锐度 ${sharpness.toInt()}（拉普拉斯方差 <100）：画面偏糊，请对焦后重拍",
            )
        }

        val peaks = histogramPeaks(gray, pixelCount)
        if (peaks.missingFraction > WARN_BIMODAL_MISSING) {
            warnings += PageQualityWarning(
                PageQualityCode.EXPOSURE,
                "过曝/欠曝：直方图双峰缺失 ${(peaks.missingFraction * 100).toInt()}%（>30%），请调整光线、避免阴影和反光",
            )
        }

        val lineBreak = measureLineBreaks(corrected, layout)
        if (lineBreak > WARN_LINE_BREAK) {
            warnings += PageQualityWarning(
                PageQualityCode.LINE_CONTINUITY,
                "谱线断裂长度占比 ${(lineBreak * 100).toInt()}%（>15%）：可能有反光、褶皱或断线，请压平后重拍",
            )
        }

        if (notation.isEmpty()) {
            warnings += PageQualityWarning(
                PageQualityCode.NO_STAFF,
                "未检测到五线谱：可能是封面、文字页、全是 TAB 或页面太小",
            )
        }

        val metrics = PageQualityMetrics(
            widthPx = width,
            heightPx = height,
            skewAngleDegrees = angle,
            skewReliable = estimate.reliable,
            staffLineSpacingPx = spacing,
            sharpness = sharpness,
            bimodalMissingFraction = peaks.missingFraction,
            lineBreakFraction = lineBreak,
            darkPeak = peaks.darkPeak,
            brightPeak = peaks.brightPeak,
            notationSystemCount = notation.size,
            tabSystemCount = layout?.tabSystems()?.size ?: 0,
            unknownSystemCount = layout?.unknownSystems()?.size ?: 0,
        )
        return OmrPageQuality(metrics, warnings)
    }

    /** 拉普拉斯方差（OpenCV `Laplacian(gray).var()` 的口径，跳过最外圈）。 */
    internal fun laplacianVariance(image: GrayImage): Double {
        val w = image.width
        val h = image.height
        if (w < 3 || h < 3) return 0.0
        var count = 0L
        var sum = 0.0
        var sumSquares = 0.0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val center = image.pixels[row + x].toInt() and 0xFF
                val lap = (
                    (image.pixels[row - w + x].toInt() and 0xFF) +
                        (image.pixels[row + w + x].toInt() and 0xFF) +
                        (image.pixels[row + x - 1].toInt() and 0xFF) +
                        (image.pixels[row + x + 1].toInt() and 0xFF) -
                        4 * center
                    ).toDouble()
                sum += lap
                sumSquares += lap * lap
                count++
            }
        }
        if (count == 0L) return 0.0
        val mean = sum / count
        return (sumSquares / count) - mean * mean
    }

    private class Peaks(val darkPeak: Int?, val brightPeak: Int?, val missingFraction: Double)

    /**
     * 直方图双峰：暗峰取 [0,127] 最大 bin、亮峰取 [128,255] 最大 bin；
     * 峰占比不足 1% 或两峰相距 <64 视为双峰缺失（missing=1）。
     * 否则「缺失面积」= 不在任一峰 ±24 灰度内的像素占比。
     */
    private fun histogramPeaks(image: GrayImage, pixelCount: Long): Peaks {
        val histogram = IntArray(256)
        for (value in image.pixels) histogram[value.toInt() and 0xFF]++
        var darkPeak = -1
        var darkCount = 0
        for (v in 0..127) {
            if (histogram[v] > darkCount) {
                darkCount = histogram[v]
                darkPeak = v
            }
        }
        var brightPeak = -1
        var brightCount = 0
        for (v in 128..255) {
            if (histogram[v] > brightCount) {
                brightCount = histogram[v]
                brightPeak = v
            }
        }
        val minShare = pixelCount * MIN_PEAK_SHARE
        val dark = if (darkCount >= minShare) darkPeak else -1
        val bright = if (brightCount >= minShare) brightPeak else -1
        if (dark < 0 || bright < 0 || bright - dark < MIN_PEAK_SEPARATION) {
            return Peaks(dark.takeIf { it >= 0 }, bright.takeIf { it >= 0 }, 1.0)
        }
        var nearPeak = 0L
        for (v in 0..255) {
            if (abs(v - dark) <= PEAK_BAND || abs(v - bright) <= PEAK_BAND) nearPeak += histogram[v]
        }
        val missing = 1.0 - nearPeak.toDouble() / pixelCount.toDouble()
        return Peaks(dark, bright, missing)
    }

    /** 每条已检出的谱线取首末暗像素之间的跨度，统计其中没有暗像素的列占比。 */
    private fun measureLineBreaks(corrected: GrayImage, layout: PageLayout?): Double {
        if (layout == null || layout.systems.isEmpty()) return 0.0
        val width = corrected.width
        val height = corrected.height
        val mask = OmrBinarizer.adaptiveMean(corrected, LayoutConfig.DEFAULT)
        var totalSpan = 0L
        var totalGaps = 0L
        for (system in layout.systems) {
            for (line in system.lines) {
                val center = line.y.toInt().coerceIn(0, height - 1)
                val half = (line.thickness / 2).coerceAtLeast(1) + 1
                val top = (center - half).coerceAtLeast(0)
                val bottom = (center + half).coerceAtMost(height - 1)
                var first = -1
                var last = -1
                for (x in 0 until width) {
                    if (columnHasDark(mask, width, x, top, bottom)) {
                        if (first < 0) first = x
                        last = x
                    }
                }
                if (first < 0 || last <= first) continue
                for (x in first..last) {
                    if (!columnHasDark(mask, width, x, top, bottom)) totalGaps++
                }
                totalSpan += (last - first + 1).toLong()
            }
        }
        return if (totalSpan == 0L) 0.0 else totalGaps.toDouble() / totalSpan.toDouble()
    }

    private fun columnHasDark(mask: BooleanArray, width: Int, x: Int, top: Int, bottom: Int): Boolean {
        for (y in top..bottom) if (mask[y * width + x]) return true
        return false
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }

    private fun format1(value: Double): String {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        return if (rounded == rounded.toLong().toDouble()) "${rounded.toLong()}.0" else rounded.toString()
    }
}
