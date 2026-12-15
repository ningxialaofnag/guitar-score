package com.guitarscore.core.omr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 一页的去倾斜估计结果（T-0507 预处理缺失件：倾斜校正）。
 *
 * [angleDegrees] 是**内容的倾斜角**：正数表示谱线向右下斜（页面内容顺时针转了这么多度），
 * 校正时把页面逆时针转回同样的角度。没有足够暗像素（空白页、纯白噪声）时
 * [reliable] 为 false 且角度固定为 0.0。
 */
data class SkewEstimate(
    val angleDegrees: Double,
    val darkPixels: Int,
    val reliable: Boolean,
)

/** [OmrDeskewer.deskew] 的结果：[applied] 为 false 时 [image] 就是传入的原对象。 */
data class OmrDeskewResult(
    val image: GrayImage,
    val estimate: SkewEstimate,
    val applied: Boolean,
)

/**
 * 基于水平投影方差的倾斜角估计与校正（T-0507 预处理）。
 *
 * 算法（经典投影轮廓法）：
 * 1. 用与版面切分同一套自适应均值二值化（[OmrBinarizer]）得到暗像素集合；
 * 2. 对候选角度 α 把每个暗像素绕页面中心旋转 −α 后按行累加，得分 = Σ 行计数²。
 *    当 α 等于真实倾斜角时，谱线落进同一行，投影最尖、得分最大；
 * 3. 先以 [coarseStepDegrees] 在 ±[maxAngleDegrees] 粗搜，再在最优角 ±粗步长内用
 *    [fineStepDegrees] 细搜。
 *
 * 复杂度 O(候选角数 × 暗像素数)，只遍历暗像素（通常占页面 5%–15%），
 * 不旋转整图，可在 1240×1754 页面上跑在几十毫秒量级。
 *
 * 局限：不做局部弯曲/透视校正（只估计全局小角度倾斜）；只有暗像素少于
 * [minDarkPixels] 时判为不可靠；对纯文字页也适用，因为文字基线同样是水平结构。
 */
class OmrDeskewer(
    val maxAngleDegrees: Double = 12.0,
    val coarseStepDegrees: Double = 0.5,
    val fineStepDegrees: Double = 0.05,
    val minDarkPixels: Int = 500,
    val minCorrectionDegrees: Double = 0.10,
    private val config: LayoutConfig = LayoutConfig.DEFAULT,
) {
    init {
        require(maxAngleDegrees > 0.0) { "maxAngleDegrees 必须为正：$maxAngleDegrees" }
        require(coarseStepDegrees > 0.0) { "coarseStepDegrees 必须为正：$coarseStepDegrees" }
        require(fineStepDegrees > 0.0) { "fineStepDegrees 必须为正：$fineStepDegrees" }
        require(fineStepDegrees <= coarseStepDegrees) { "fineStepDegrees 不能大于 coarseStepDegrees" }
        require(minDarkPixels >= 1) { "minDarkPixels 至少 1：$minDarkPixels" }
        require(minCorrectionDegrees >= 0.0) { "minCorrectionDegrees 不能为负：$minCorrectionDegrees" }
    }

    /** 估计内容倾斜角；不旋转图像。 */
    fun estimate(image: GrayImage): SkewEstimate {
        val width = image.width
        val height = image.height
        if (width < 2 || height < 2) return SkewEstimate(0.0, 0, false)
        val mask = OmrBinarizer.adaptiveMean(image, config)
        var count = 0
        for (dark in mask) if (dark) count++
        if (count < minDarkPixels) return SkewEstimate(0.0, count, false)

        val xs = IntArray(count)
        val ys = IntArray(count)
        var k = 0
        for (index in mask.indices) {
            if (!mask[index]) continue
            xs[k] = index % width
            ys[k] = index / width
            k++
        }
        val cx = (width - 1) / 2.0
        val cy = (height - 1) / 2.0
        val maxShift = (
            (width / 2.0) * sin(maxAngleDegrees * PI / 180.0) +
                (height / 2.0) * (1.0 - cos(maxAngleDegrees * PI / 180.0))
            ).let { it + 2.0 }.toInt().coerceAtLeast(2)
        val bins = IntArray(height + 2 * maxShift + 1)

        fun score(angleDeg: Double): Long {
            val rad = angleDeg * PI / 180.0
            val s = sin(rad)
            val c = cos(rad)
            bins.fill(0)
            for (i in 0 until count) {
                val dx = xs[i] - cx
                val dy = ys[i] - cy
                // 把点旋转 -angle 使倾斜谱线回正：y' = -dx*sin(a) + dy*cos(a)
                val aligned = (-dx * s + dy * c + cy).roundToInt() + maxShift
                val bin = aligned.coerceIn(0, bins.size - 1)
                bins[bin]++
            }
            var sum = 0L
            for (b in bins) sum += b.toLong() * b
            return sum
        }

        var bestAngle = 0.0
        var bestScore = -1L
        val coarseSteps = (maxAngleDegrees / coarseStepDegrees).roundToInt()
        for (i in -coarseSteps..coarseSteps) {
            val angle = (i * coarseStepDegrees).coerceIn(-maxAngleDegrees, maxAngleDegrees)
            val s = score(angle)
            if (s > bestScore || (s == bestScore && abs(angle) < abs(bestAngle))) {
                bestScore = s
                bestAngle = angle
            }
        }

        val fineSteps = (coarseStepDegrees / fineStepDegrees).roundToInt()
        val center = bestAngle
        for (i in -fineSteps..fineSteps) {
            val angle = center + i * fineStepDegrees
            if (abs(angle) > maxAngleDegrees) continue
            val s = score(angle)
            if (s > bestScore || (s == bestScore && abs(angle) < abs(bestAngle))) {
                bestScore = s
                bestAngle = angle
            }
        }
        return SkewEstimate(angleDegrees = bestAngle, darkPixels = count, reliable = true)
    }

    /**
     * 估计并校正倾斜：角度绝对值小于 [minCorrectionDegrees] 或估计不可靠时**不重采样**
     * （直接返回原图，避免平直扫描件被插值糊一次）。校正保持页面宽高不变，越界处填白。
     */
    fun deskew(image: GrayImage): OmrDeskewResult {
        val estimate = estimate(image)
        if (!estimate.reliable || abs(estimate.angleDegrees) < minCorrectionDegrees) {
            return OmrDeskewResult(image, estimate, applied = false)
        }
        val corrected = GrayImageRotator.rotate(image, -estimate.angleDegrees)
        return OmrDeskewResult(corrected, estimate, applied = true)
    }
}

/**
 * 灰度图旋转（双线性插值，越界填白）。正角度把内容**顺时针**旋转（图像坐标 y 向下）。
 * 页面宽高保持不变（小角度倾斜的裁角损失可忽略）；空白页直接返回原对象。
 */
object GrayImageRotator {
    fun rotate(image: GrayImage, angleDegrees: Double, background: Int = 255): GrayImage {
        if (image.width == 0 || image.height == 0) return image
        require(background in 0..255) { "background 须在 0..255：$background" }
        if (angleDegrees == 0.0) return GrayImage(image.width, image.height, image.pixels.copyOf())
        val rad = angleDegrees * PI / 180.0
        val s = sin(rad)
        val c = cos(rad)
        val w = image.width
        val h = image.height
        val cx = (w - 1) / 2.0
        val cy = (h - 1) / 2.0
        val out = ByteArray(w * h)
        val bg = background.toByte()
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                // 正向为顺时针：x' = dx*c - dy*s, y' = dx*s + dy*c；逆映射求源坐标。
                val sx = cx + dx * c + dy * s
                val sy = cy - dx * s + dy * c
                out[y * w + x] = if (sx < 0.0 || sy < 0.0 || sx > w - 1.0 || sy > h - 1.0) {
                    bg
                } else {
                    sampleBilinear(image, sx, sy, background)
                }
            }
        }
        return GrayImage(w, h, out)
    }

    private fun sampleBilinear(image: GrayImage, x: Double, y: Double, background: Int): Byte {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        val x1 = x0 + 1
        val y1 = y0 + 1

        fun at(px: Int, py: Int): Int =
            if (px in 0 until image.width && py in 0 until image.height) image.luminance(px, py) else background

        val top = at(x0, y0) * (1.0 - fx) + at(x1, y0) * fx
        val bottom = at(x0, y1) * (1.0 - fx) + at(x1, y1) * fx
        val value = top * (1.0 - fy) + bottom * fy
        return value.roundToInt().coerceIn(0, 255).toByte()
    }
}
