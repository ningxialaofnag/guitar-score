package com.guitarscore.core.llmomr

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** 8-bit unsigned grayscale in a ByteArray; pixel getter always returns 0..255. */
class GrayImage(val width: Int, val height: Int, val pixels: ByteArray) {
    init { require(width > 0 && height > 0 && pixels.size == width * height) }
    operator fun get(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 255
    fun crop(x0: Int, y0: Int, x1: Int, y1: Int): GrayImage {
        val w = x1 - x0; val h = y1 - y0
        require(w > 0 && h > 0)
        val out = ByteArray(w * h)
        for (y in 0 until h) pixels.copyInto(out, y * w, (y0 + y) * width + x0, (y0 + y) * width + x1)
        return GrayImage(w, h, out)
    }
}

data class NormalizedRect(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
    fun clamped(): NormalizedRect = NormalizedRect(x0.coerceIn(0.0, 1.0), y0.coerceIn(0.0, 1.0), x1.coerceIn(0.0, 1.0), y1.coerceIn(0.0, 1.0))
    companion object {
        fun fromBbox(b: List<Double>?): NormalizedRect? {
            if (b == null || b.size != 4) return null
            val r = NormalizedRect(min(b[0], b[2]), min(b[1], b[3]), max(b[0], b[2]), max(b[1], b[3])).clamped()
            return if (r.x1 - r.x0 < 0.01 || r.y1 - r.y0 < 0.01) null else r
        }
    }
}

data class PreparedSystem(
    val index: Int,
    val y0InScore: Int,
    val y1InScore: Int,
    val gray: GrayImage,
)

data class PreparedGrayPage(
    /** 600dpi 原始图尺寸。 */
    val sourceWidth: Int,
    val sourceHeight: Int,
    val skewDegrees: Double,
    val scoreBbox: List<Int>,
    val scoreGray: GrayImage,
    val systems: List<PreparedSystem>,
    val derivedSha256: Map<String, String> = emptyMap(),
) {
    fun cropEvidence(systemIndex: Int, rect: NormalizedRect?): GrayImage {
        val s = systems.firstOrNull { it.index == systemIndex } ?: error("system $systemIndex 不存在")
        if (rect == null) return s.gray
        val pad = 12
        val x0 = max(0, floor(rect.x0 * s.gray.width).toInt() - pad)
        val y0 = max(0, floor(rect.y0 * s.gray.height).toInt() - pad)
        val x1 = min(s.gray.width, (rect.x1 * s.gray.width).toInt() + 1 + pad)
        val y1 = min(s.gray.height, (rect.y1 * s.gray.height).toInt() + 1 + pad)
        return s.gray.crop(x0, y0, x1, y1)
    }
}

/**
 * R212 有效预处理的纯 Kotlin 版：水平投影估斜→旋转→只保留谱面系统→局域背景归一化→系统分行。
 * 不含水印/桌面依赖；所有阈值集中在此，便于测试和后续屏幕对照。
 */
object PagePreprocessor {
    private const val INK = 180
    private const val BG_FACTOR = 8
    private const val BG_RADIUS = 9

    fun prepare(raw: GrayImage): PreparedGrayPage {
        val (angle, deskewed) = estimateAndRotate(raw)
        val (bbox, crop) = findScoreCrop(deskewed)
        val clean = normalizeBackground(crop)
        val systems = splitSystems(clean)
        if (systems.isEmpty()) error("没有检测到五线谱系统")
        return PreparedGrayPage(raw.width, raw.height, angle, bbox, clean, systems)
    }

    private fun estimateAndRotate(im: GrayImage): Pair<Double, GrayImage> {
        val step = 4
        val sw = (im.width + step - 1) / step
        val sh = (im.height + step - 1) / step
        val small = ByteArray(sw * sh)
        for (sy in 0 until sh) for (sx in 0 until sw) {
            val x0 = sx * step; val x1 = min(im.width, x0 + step)
            val y0 = sy * step; val y1 = min(im.height, y0 + step)
            var sum = 0; var n = 0
            for (y in y0 until y1) for (x in x0 until x1) { sum += im[x, y]; n++ }
            small[sy * sw + sx] = (sum / max(1, n)).toByte()
        }
        // 只看谱面区域，避开页标题/大号版权字（在 600dpi 原图 y≈1200–6600）。
        val yLo = 1200 / step; val yHi = min(sh - 1, 6600 / step)
        val darksX = ArrayList<Int>(); val darksY = ArrayList<Int>()
        for (y in yLo..yHi) for (x in 0 until sw) if ((small[y * sw + x].toInt() and 255) < INK) {
            darksX += x; darksY += y
        }
        if (darksX.isEmpty()) error("页面没有可识别墨迹")
        val cx = (sw - 1) / 2.0; val cy = (sh - 1) / 2.0
        fun score(deg: Double): Double {
            val r = deg * PI / 180.0; val c = cos(r); val s = sin(r)
            val hist = IntArray(sh + 2)
            for (i in darksX.indices) {
                val dx = darksX[i] - cx; val dy = darksY[i] - cy
                val yy = (cy + (-s * dx + c * dy)).roundToInt()
                if (yy in 0 until sh) hist[yy]++
            }
            var total = 0.0
            for (v in hist) total += v.toDouble() * v
            return total
        }
        var bestA = 0.0; var bestScore = -1.0
        var a = -0.6
        while (a <= 0.60001) { val sc = score(a); if (sc > bestScore) { bestScore = sc; bestA = a }; a += 0.025 }
        var fine = bestA - 0.03
        while (fine <= bestA + 0.030001) { val sc = score(fine); if (sc > bestScore) { bestScore = sc; bestA = fine }; fine += 0.005 }
        // 用户照片的旋转上限不足时明确报错，不能悄悄用歪图识别。
        if (kotlin.math.abs(bestA) > 0.61) error("页面倾斜超过 ±0.6°，当前仅支持小幅校正")
        return bestA to rotateBilinear(im, bestA)
    }

    private fun rotateBilinear(im: GrayImage, degrees: Double): GrayImage {
        if (kotlin.math.abs(degrees) < 1e-4) return im
        val w = im.width; val h = im.height; val out = ByteArray(w * h)
        val cx = (w - 1) / 2.0; val cy = (h - 1) / 2.0
        val r = degrees * PI / 180.0; val c = cos(r); val s = sin(r)
        for (y in 0 until h) {
            val dy = y - cy
            val baseY = s * 0.0 + c * dy
            val dxCoeff = s
            for (x in 0 until w) {
                val dx = x - cx
                val srcX = c * dx - s * dy + cx
                val srcY = s * dx + c * dy + cy
                if (srcX < 0 || srcY < 0 || srcX > w - 1 || srcY > h - 1) { out[y * w + x] = 255.toByte(); continue }
                val x0 = floor(srcX).toInt(); val y0 = floor(srcY).toInt()
                val x1 = min(w - 1, x0 + 1); val y1 = min(h - 1, y0 + 1)
                val fx = srcX - x0; val fy = srcY - y0
                val v = im[x0, y0] * (1 - fx) * (1 - fy) + im[x1, y0] * fx * (1 - fy) +
                    im[x0, y1] * (1 - fx) * fy + im[x1, y1] * fx * fy
                out[y * w + x] = v.roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return GrayImage(w, h, out)
    }

    private fun inkRuns(im: GrayImage, fromY: Int = 0, toY: Int = im.height, threshold: Int = INK, gap: Int = 12): List<IntArray> {
        val runs = ArrayList<IntArray>(); var start = -1; var last = -1
        for (y in fromY until toY) {
            var dark = 0
            for (x in 0 until im.width) if (im[x, y] < threshold) { dark++; if (dark >= 2) break }
            if (dark >= 2) { if (start < 0) start = y; last = y }
            else if (start >= 0 && y - last > gap) { runs += intArrayOf(start, last); start = -1 }
        }
        if (start >= 0) runs += intArrayOf(start, last)
        return runs
    }

    private fun findScoreCrop(im: GrayImage): Pair<List<Int>, GrayImage> {
        val all = inkRuns(im, fromY = 160, toY = min(im.height, 6420))
        val major = all.filter { it[1] - it[0] + 1 >= 160 && hasStaffLines(im, it) }
        if (major.isEmpty()) error("没有找到足够高的五线谱系统（页面可能无谱或模糊）")
        val top = max(0, major.first()[0] - 28)
        val bottom = min(im.height - 1, major.last()[1] + 28)
        var minX = im.width; var maxX = 0
        for (y in top..bottom) for (x in 0 until im.width) if (im[x, y] < INK) {
            if (x < minX) minX = x; if (x > maxX) maxX = x
        }
        val x0 = max(0, minX - 40); val x1 = min(im.width, maxX + 41)
        return listOf(x0, top, x1, bottom + 1) to im.crop(x0, top, x1, bottom + 1)
    }

    private fun normalizeBackground(src: GrayImage): GrayImage {
        val w = src.width; val h = src.height
        val sw = (w + BG_FACTOR - 1) / BG_FACTOR; val sh = (h + BG_FACTOR - 1) / BG_FACTOR
        val small = FloatArray(sw * sh)
        for (sy in 0 until sh) {
            val y0 = sy * BG_FACTOR; val y1 = min(h, y0 + BG_FACTOR)
            for (sx in 0 until sw) {
                val x0 = sx * BG_FACTOR; val x1 = min(w, x0 + BG_FACTOR)
                var sum = 0L; var count = 0
                for (y in y0 until y1) for (x in x0 until x1) { sum += src[x, y]; count++ }
                small[sy * sw + sx] = if (count == 0) 255f else sum.toFloat() / count
            }
        }
        val blurred = boxBlur(small, sw, sh, BG_RADIUS)
        val flat = ByteArray(w * h)
        val hist = IntArray(256)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) / BG_FACTOR - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val y0 = fy.toInt().coerceAtMost(sh - 1); val y1 = min(sh - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / BG_FACTOR - 0.5f).coerceIn(0f, (sw - 1).toFloat())
                val x0 = fx.toInt().coerceAtMost(sw - 1); val x1 = min(sw - 1, x0 + 1); val tx = fx - x0
                val bg = (blurred[y0 * sw + x0] * (1 - tx) + blurred[y0 * sw + x1] * tx) * (1 - ty) +
                    (blurred[y1 * sw + x0] * (1 - tx) + blurred[y1 * sw + x1] * tx) * ty
                val v = (src[x, y] * 255.0 / max(1f, bg)).toInt().coerceIn(0, 255)
                flat[y * w + x] = v.toByte(); hist[v]++
            }
        }
        val lo = percentile(hist, w.toLong() * h, 0.002)
        val hi = percentile(hist, w.toLong() * h, 0.998)
        if (lo == 0 && hi == 255) return GrayImage(w, h, flat)
        val out = ByteArray(w * h)
        for (i in out.indices) {
            val v = flat[i].toInt() and 255
            out[i] = ((v - lo) * 255.0 / max(1, hi - lo)).roundToInt().coerceIn(0, 255).toByte()
        }
        return GrayImage(w, h, out)
    }

    private fun boxBlur(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val tmp = FloatArray(w * h); val out = FloatArray(w * h)
        for (y in 0 until h) {
            var sum = 0f
            for (x in -radius..radius) if (x in 0 until w) sum += src[y * w + x]
            for (x in 0 until w) {
                tmp[y * w + x] = sum / (2 * radius + 1)
                val add = x + radius + 1; val rem = x - radius
                if (add < w) sum += src[y * w + add]; if (rem >= 0) sum -= src[y * w + rem]
            }
        }
        for (x in 0 until w) {
            var sum = 0f
            for (y in -radius..radius) if (y in 0 until h) sum += tmp[y * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / (2 * radius + 1)
                val add = y + radius + 1; val rem = y - radius
                if (add < h) sum += tmp[add * w + x]; if (rem >= 0) sum -= tmp[rem * w + x]
            }
        }
        return out
    }

    private fun percentile(hist: IntArray, total: Long, p: Double): Int {
        val target = (total * p).toLong().coerceAtLeast(0)
        var acc = 0L
        for (i in hist.indices) { acc += hist[i]; if (acc >= target) return i }
        return 255
    }

    private fun splitSystems(gray: GrayImage): List<PreparedSystem> {
        val all = inkRuns(gray)
        val major = all.filter { it[1] - it[0] + 1 >= 160 && hasStaffLines(gray, it) }
        if (major.isEmpty()) return emptyList()
        val result = ArrayList<PreparedSystem>()
        for ((i, band) in major.withIndex()) {
            val top = if (i == 0) 0 else (major[i - 1][1] + band[0]) / 2
            val bot = if (i == major.lastIndex) gray.height - 1 else (band[1] + major[i + 1][0]) / 2
            val sub = all.filter { it[0] >= top && it[1] <= bot }
            val y0 = max(0, (sub.minOfOrNull { it[0] } ?: band[0]) - 28)
            val y1 = min(gray.height - 1, (sub.maxOfOrNull { it[1] } ?: band[1]) + 28)
            result += PreparedSystem(i + 1, y0, y1, gray.crop(0, y0, gray.width, y1 + 1))
        }
        return result
    }

    /** 标题/版权大字也能形成高墨迹带；真正五线谱带必须有至少3条很长连续横线。 */
    private fun hasStaffLines(im: GrayImage, band: IntArray): Boolean {
        var lines = 0
        val need = (im.width * 0.28).toInt()
        for (y in band[0]..band[1]) {
            var run = 0; var best = 0
            for (x in 0 until im.width) {
                if (im[x, y] < INK) { run++; if (run > best) best = run } else run = 0
                if (best >= need) break
            }
            if (best >= need) lines++
        }
        return lines >= 3
    }
}
