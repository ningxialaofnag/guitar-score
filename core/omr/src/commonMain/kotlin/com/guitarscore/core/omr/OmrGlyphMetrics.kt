package com.guitarscore.core.omr

import kotlin.math.max
import kotlin.math.sqrt

/**
 * 谱表外字形检测共用的像素算法（T-0507）：Otsu 全局二值化与平均笔画深度。
 *
 * - 右手字母（[OmrRightHandFingeringDetector]）与未圈左手数字（[OmrUncircledFingerDetector]）
 *   共用同一套二值化与笔画粗细判据，保证「粗体标题/数字」在两边的判定一致；
 * - 纯 `commonMain`，无平台依赖。
 */
internal object OmrGlyphMetrics {
    /** Otsu 全局阈值：返回「是墨迹」的布尔掩码（8 位灰度 0=黑）。全白/全黑返回全 false。 */
    fun otsuInk(image: GrayImage): BooleanArray {
        val pixels = image.pixels
        val hist = IntArray(256)
        for (p in pixels) hist[p.toInt() and 0xFF]++
        val total = pixels.size
        var sum = 0.0
        for (i in 0..255) sum += i.toDouble() * hist[i]
        var sumB = 0.0
        var weightB = 0L
        var bestVar = -1.0
        var threshold = 0
        for (t in 0..255) {
            weightB += hist[t]
            if (weightB == 0L) continue
            val weightF = total - weightB
            if (weightF == 0L) break
            sumB += t.toDouble() * hist[t]
            val meanB = sumB / weightB
            val meanF = (sum - sumB) / weightF
            val between = weightB.toDouble() * weightF.toDouble() * (meanB - meanF) * (meanB - meanF)
            if (between > bestVar) {
                bestVar = between
                threshold = t
            }
        }
        if (bestVar <= 0.0) return BooleanArray(pixels.size)
        val limit = threshold.coerceIn(16, 235)
        val mask = BooleanArray(pixels.size)
        for (i in pixels.indices) {
            if ((pixels[i].toInt() and 0xFF) <= limit) mask[i] = true
        }
        return mask
    }

    /**
     * 字形内墨迹像素到最近背景的欧氏距离均值（精确 1D 距离变换两遍：先行后列）。
     * 常规印刷字母的笔画细（均值约 1.5–1.7 px @ 线距 20），粗体/实心符头显著更大，
     * 是模板形状之外最有效的抗误报特征。
     */
    fun meanStrokeDepth(mask: BooleanArray, w: Int, h: Int): Double {
        val pw = w + 2
        val ph = h + 2
        val f = DoubleArray(pw * ph)
        val inf = 1e12
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                val isInk = x in 1..w && y in 1..h && mask[(y - 1) * w + (x - 1)]
                f[y * pw + x] = if (isInk) inf else 0.0
            }
        }
        val n = max(pw, ph)
        val v = IntArray(n)
        val z = DoubleArray(n + 1)
        val row = DoubleArray(n)
        val out = DoubleArray(n)
        for (y in 0 until ph) {
            edt1d(f, y * pw, pw, out, v, z)
            for (x in 0 until pw) f[y * pw + x] = out[x]
        }
        for (x in 0 until pw) {
            for (y in 0 until ph) row[y] = f[y * pw + x]
            edt1d(row, 0, ph, out, v, z)
            for (y in 0 until ph) f[y * pw + x] = out[y]
        }
        var sum = 0.0
        var count = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) continue
                sum += sqrt(f[(y + 1) * pw + (x + 1)])
                count++
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    private fun edt1d(f: DoubleArray, off: Int, n: Int, out: DoubleArray, v: IntArray, z: DoubleArray) {
        var k = 0
        v[0] = 0
        z[0] = Double.NEGATIVE_INFINITY
        z[1] = Double.POSITIVE_INFINITY
        for (q in 1 until n) {
            var s = 0.0
            while (true) {
                val p = v[k]
                s = ((f[off + q] + q.toDouble() * q) - (f[off + p] + p.toDouble() * p)) / (2.0 * q - 2.0 * p)
                if (s <= z[k]) {
                    k--
                } else break
            }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = Double.POSITIVE_INFINITY
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val p = v[k]
            out[q] = (q - p).toDouble() * (q - p) + f[off + p]
        }
    }
}
