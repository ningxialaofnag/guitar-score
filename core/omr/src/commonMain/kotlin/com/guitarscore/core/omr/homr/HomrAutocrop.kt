/*
 * Kotlin port of homr 1.0.0 autocrop.py.
 *
 * Pipeline: BGR2GRAY (OpenCV 8U fixed point) -> dominant B-channel threshold ->
 * 7x7 close + 9x9 erode -> largest external contour -> paper chromaticity tests
 * -> crop -> remove desk pixels beside the paper's convex hull (7x7 blur,
 * 5x5 dilate, median paper colour fill).
 *
 * The contour is represented by the foreground component (8-connectivity) of
 * the morphology result; its convex hull is built from per-row extremes, which
 * gives the same hull as the OpenCV contour for a connected component.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Result of [HomrAutocrop.autocropWithOffset]: cropped page + top-left offset in the input. */
data class HomrAutocropResult(
    val image: HomrRgbImage,
    val left: Int,
    val top: Int,
)

/**
 * homr `autocrop.py`. For a full-page view (or when no large contour is found)
 * the input image is returned unchanged with offset (0, 0).
 */
object HomrAutocrop {
    private const val MAX_CHROMATICITY_DIFFERENCE = 0.07f

    fun autocrop(image: HomrRgbImage): HomrRgbImage = autocropWithOffset(image).image

    fun autocropWithOffset(image: HomrRgbImage): HomrAutocropResult {
        val width = image.width
        val height = image.height
        val total = width * height
        if (width == 0 || height == 0) return HomrAutocropResult(image, 0, 0)

        val gray = HomrGrayscale.fromRgb(image)

        // cv2.calcHist([img], [0]) on BGR -> the blue channel (index 2 in RGB).
        val hist = IntArray(256)
        for (i in 0 until total) {
            hist[image.rgb[i * 3 + 2].toInt() and 0xFF]++
        }
        var dominant = 0
        for (i in 1 until 256) if (hist[i] > hist[dominant]) dominant = i
        val threshold = dominant - 30
        val thresh = ByteArray(total)
        for (i in 0 until total) {
            if ((gray.pixels[i].toInt() and 0xFF) > threshold) thresh[i] = 255.toByte()
        }

        // 7x7 close = dilate (border 0) then erode (border 255); then 9x9 erode.
        var morph = binaryMorph(thresh, width, height, 3, dilate = true)
        morph = binaryMorph(morph, width, height, 3, dilate = false)
        morph = binaryMorph(morph, width, height, 4, dilate = false)

        // Connected components (8-neighbourhood), pick the largest by pixel count.
        // On sampled real pages this matches the largest-contour choice of homr.
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var best: Component? = null

        fun enqueue(start: Int): Component {
            var head = 0
            var tail = 1
            queue[0] = start
            visited[start] = true
            var count = 0
            var minX = width
            var maxX = -1
            var minY = height
            var maxY = -1
            while (head < tail) {
                val p = queue[head++]
                val y = p / width
                val x = p - y * width
                count++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                val y0 = if (y > 0) y - 1 else 0
                val y1 = if (y + 1 < height) y + 1 else height - 1
                val x0 = if (x > 0) x - 1 else 0
                val x1 = if (x + 1 < width) x + 1 else width - 1
                for (ny in y0..y1) {
                    val row = ny * width
                    for (nx in x0..x1) {
                        val q = row + nx
                        if (!visited[q] && morph[q].toInt() != 0) {
                            visited[q] = true
                            queue[tail++] = q
                        }
                    }
                }
            }
            return Component(start, count, minX, minY, maxX, maxY)
        }

        // Scan horizontally to avoid allocating a component list for every noise pixel.
        var start = 0
        while (start < total) {
            if (!visited[start] && morph[start].toInt() != 0) {
                val comp = enqueue(start)
                if (best == null || comp.count > best.count) best = comp
            }
            start++
        }
        if (best == null) return HomrAutocropResult(image, 0, 0)

        val x = best.minX
        val y = best.minY
        val bw = best.maxX - x + 1
        val bh = best.maxY - y + 1
        if (bw < width * 0.25 || bh < height * 0.25) return HomrAutocropResult(image, 0, 0)

        // A sample of paper pixels: every 10th bright threshold pixel inside the bbox.
        var paperSeen = 0
        var paperCount = 0
        for (yy in y until y + bh) {
            val row = yy * width
            for (xx in x until x + bw) {
                if ((thresh[row + xx].toInt() and 0xFF) > 0) {
                    if (paperSeen % 10 == 0) paperCount++
                    paperSeen++
                }
            }
        }
        if (paperCount == 0) return HomrAutocropResult(image, 0, 0)

        val chromR = FloatArray(paperCount)
        val chromG = FloatArray(paperCount)
        val chromB = FloatArray(paperCount)
        val colorHist = Array(3) { IntArray(256) }
        paperSeen = 0
        var k = 0
        for (yy in y until y + bh) {
            val row = yy * width
            for (xx in x until x + bw) {
                val idx = row + xx
                if ((thresh[idx].toInt() and 0xFF) > 0) {
                    if (paperSeen % 10 == 0) {
                        colorHist[0][image.rgb[idx * 3].toInt() and 0xFF]++
                        colorHist[1][image.rgb[idx * 3 + 1].toInt() and 0xFF]++
                        colorHist[2][image.rgb[idx * 3 + 2].toInt() and 0xFF]++
                        chromaticity(image, idx, chromR, chromG, chromB, k)
                        k++
                    }
                    paperSeen++
                }
            }
        }
        val paperColor = DoubleArray(3) { medianFromHist(colorHist[it], paperCount) }
        val paperChrom = floatArrayOf(
            medianInPlace(chromR, paperCount),
            medianInPlace(chromG, paperCount),
            medianInPlace(chromB, paperCount),
        )

        // Keep a side if the strip beside the candidate box has paper colour.
        val margin = max(5, max(width, height) / 100)
        val x0 = max(0, x - margin)
        val y0 = max(0, y - margin)
        val x1 = min(width, x + bw + margin)
        val y1 = min(height, y + bh + margin)
        val keepLeft = isPaper(image, 0, y0, x0, y1, paperChrom)
        val keepRight = isPaper(image, x1, y0, width, y1, paperChrom)
        val keepTop = isPaper(image, x0, 0, x1, y0, paperChrom)
        val keepBottom = isPaper(image, x0, y1, x1, height, paperChrom)
        val left = if (keepLeft) 0 else x0
        val top = if (keepTop) 0 else y0
        val right = if (keepRight) width else x1
        val bottom = if (keepBottom) height else y1
        if (left == 0 && top == 0 && right == width && bottom == height) {
            return HomrAutocropResult(image, 0, 0)
        }
        val cropWidth = right - left
        val cropHeight = bottom - top
        val cropRgb = ByteArray(cropWidth * cropHeight * 3)
        for (row in 0 until cropHeight) {
            val src = ((top + row) * width + left) * 3
            val dst = row * cropWidth * 3
            image.rgb.copyInto(cropRgb, dst, src, src + cropWidth * 3)
        }
        val crop = HomrRgbImage(cropWidth, cropHeight, cropRgb)

        // Convex hull of the chosen component, from per-row extremes.
        visited.fill(false)
        val rowMin = IntArray(height) { width }
        val rowMax = IntArray(height) { -1 }
        var head = 0
        var tail = 1
        queue[0] = best.start
        visited[best.start] = true
        while (head < tail) {
            val p = queue[head++]
            val py = p / width
            val px = p - py * width
            if (px < rowMin[py]) rowMin[py] = px
            if (px > rowMax[py]) rowMax[py] = px
            val yy0 = if (py > 0) py - 1 else 0
            val yy1 = if (py + 1 < height) py + 1 else height - 1
            val xx0 = if (px > 0) px - 1 else 0
            val xx1 = if (px + 1 < width) px + 1 else width - 1
            for (ny in yy0..yy1) {
                val row = ny * width
                for (nx in xx0..xx1) {
                    val q = row + nx
                    if (!visited[q] && morph[q].toInt() != 0) {
                        visited[q] = true
                        queue[tail++] = q
                    }
                }
            }
        }
        val points = ArrayList<Long>()
        for (yy in y until y + bh) {
            if (rowMax[yy] < 0) continue
            points += pack(rowMin[yy] - left, yy - top)
            if (rowMax[yy] != rowMin[yy]) points += pack(rowMax[yy] - left, yy - top)
        }
        val hull = convexHull(points)

        return HomrAutocropResult(
            removeSurroundings(crop, hull, paperColor, paperChrom),
            left,
            top,
        )
    }

    private class Component(
        val start: Int,
        val count: Int,
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int,
    )

    private fun pack(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xFFFFFFFFL)

    private fun unpackX(v: Long): Int = (v shr 32).toInt()
    private fun unpackY(v: Long): Int = (v and 0xFFFFFFFFL).toInt()

    private fun binaryMorph(input: ByteArray, width: Int, height: Int, radius: Int, dilate: Boolean): ByteArray {
        val tmp = ByteArray(width * height)
        // Horizontal pass.
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val x0 = max(0, x - radius)
                val x1 = min(width - 1, x + radius)
                if (dilate) {
                    var best = 0
                    for (xx in x0..x1) {
                        val v = input[row + xx].toInt() and 0xFF
                        if (v > best) best = v
                    }
                    tmp[row + x] = best.toByte()
                } else {
                    var best = 255
                    for (xx in x0..x1) {
                        val v = input[row + xx].toInt() and 0xFF
                        if (v < best) best = v
                    }
                    tmp[row + x] = best.toByte()
                }
            }
        }
        // Vertical pass.
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            val y0 = max(0, y - radius)
            val y1 = min(height - 1, y + radius)
            for (x in 0 until width) {
                if (dilate) {
                    var best = 0
                    for (yy in y0..y1) {
                        val v = tmp[yy * width + x].toInt() and 0xFF
                        if (v > best) best = v
                    }
                    out[y * width + x] = best.toByte()
                } else {
                    var best = 255
                    for (yy in y0..y1) {
                        val v = tmp[yy * width + x].toInt() and 0xFF
                        if (v < best) best = v
                    }
                    out[y * width + x] = best.toByte()
                }
            }
        }
        return out
    }

    private fun chromaticity(
        image: HomrRgbImage,
        pixel: Int,
        outR: FloatArray,
        outG: FloatArray,
        outB: FloatArray,
        at: Int,
    ) {
        val r = (image.rgb[pixel * 3].toInt() and 0xFF).toFloat() + 1f
        val g = (image.rgb[pixel * 3 + 1].toInt() and 0xFF).toFloat() + 1f
        val b = (image.rgb[pixel * 3 + 2].toInt() and 0xFF).toFloat() + 1f
        val sum = r + g + b
        outR[at] = r / sum
        outG[at] = g / sum
        outB[at] = b / sum
    }

    private fun medianInPlace(values: FloatArray, count: Int): Float {
        if (count <= 0) return 0f
        val a = if (count == values.size) values else values.copyOf(count)
        a.sort()
        return if (count % 2 == 1) {
            a[count / 2]
        } else {
            (a[count / 2 - 1] + a[count / 2]) * 0.5f
        }
    }

    private fun medianFromHist(hist: IntArray, total: Int): Double {
        if (total <= 0) return 0.0
        val p1 = (total - 1) / 2
        val p2 = total / 2
        var seen = 0
        var v1 = 0
        var v2 = 0
        var got1 = false
        for (v in 0..255) {
            val next = seen + hist[v]
            if (!got1 && p1 < next) {
                v1 = v
                got1 = true
            }
            if (p2 < next) {
                v2 = v
                break
            }
            seen = next
        }
        return (v1 + v2) / 2.0
    }

    private fun isPaper(
        image: HomrRgbImage,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        paperChrom: FloatArray,
    ): Boolean {
        val sw = right - left
        val sh = bottom - top
        if (sw <= 0 || sh <= 0) return true
        val count = sw * sh
        val cr = FloatArray(count)
        val cg = FloatArray(count)
        val cb = FloatArray(count)
        var at = 0
        for (y in top until bottom) {
            val row = y * image.width
            for (x in left until right) {
                chromaticity(image, row + x, cr, cg, cb, at)
                at++
            }
        }
        val mr = medianInPlace(cr, count)
        val mg = medianInPlace(cg, count)
        val mb = medianInPlace(cb, count)
        return abs(mr - paperChrom[0]) + abs(mg - paperChrom[1]) + abs(mb - paperChrom[2]) <=
            MAX_CHROMATICITY_DIFFERENCE
    }

    private fun convexHull(pointsIn: List<Long>): List<Long> {
        if (pointsIn.size <= 2) return pointsIn.distinct()
        val points = pointsIn.distinct().sorted()
        if (points.size <= 2) return points
        fun cross(o: Long, a: Long, b: Long): Long {
            val ox = unpackX(o).toLong(); val oy = unpackY(o).toLong()
            val ax = unpackX(a).toLong(); val ay = unpackY(a).toLong()
            val bx = unpackX(b).toLong(); val by = unpackY(b).toLong()
            return (ax - ox) * (by - oy) - (ay - oy) * (bx - ox)
        }
        val lower = ArrayList<Long>(points.size)
        for (p in points) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) {
                lower.removeAt(lower.size - 1)
            }
            lower += p
        }
        val upper = ArrayList<Long>(points.size)
        for (i in points.indices.reversed()) {
            val p = points[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) {
                upper.removeAt(upper.size - 1)
            }
            upper += p
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    /** Fills [mask] with false for pixel centres inside or on a convex polygon (pixel coords). */
    private fun fillConvexPolygon(mask: BooleanArray, width: Int, height: Int, hull: List<Long>) {
        if (hull.size < 3) return
        val hs = hull.size
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (p in hull) {
            val y = unpackY(p)
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        val xs = ArrayList<Double>()
        for (y in max(0, minY)..min(height - 1, maxY)) {
            xs.clear()
            for (i in 0 until hs) {
                val a = hull[i]
                val b = hull[(i + 1) % hs]
                val ax = unpackX(a); val ay = unpackY(a)
                val bx = unpackX(b); val by = unpackY(b)
                if (ay == by) {
                    if (y == ay) {
                        xs.add(ax.toDouble())
                        xs.add(bx.toDouble())
                    }
                } else if (y >= min(ay, by) && y <= max(ay, by)) {
                    val t = (y - ay).toDouble() / (by - ay).toDouble()
                    xs.add(ax + t * (bx - ax))
                }
            }
            if (xs.isEmpty()) continue
            var lo = xs[0]
            var hi = xs[0]
            for (v in xs) {
                if (v < lo) lo = v
                if (v > hi) hi = v
            }
            val from = ceil(lo - 1e-9).toInt().coerceIn(0, width - 1)
            val to = floor(hi + 1e-9).toInt().coerceIn(0, width - 1)
            for (x in from..to) mask[y * width + x] = false
        }
    }

    private fun reflect101(index: Int, size: Int): Int {
        if (size == 1) return 0
        val period = 2 * (size - 1)
        var i = index % period
        if (i < 0) i += period
        return if (i >= size) period - i else i
    }

    /** cv2.blur(crop, (7,7)) on 8U with BORDER_REFLECT_101. */
    private fun boxBlur7(image: HomrRgbImage): ByteArray {
        val w = image.width
        val h = image.height
        val n = w * h
        val out = ByteArray(n * 3)
        val horizontal = IntArray(n)
        for (c in 0..2) {
            for (y in 0 until h) {
                val row = y * w
                var sum = 0
                for (d in -3..3) {
                    sum += image.rgb[(row + reflect101(d, w)) * 3 + c].toInt() and 0xFF
                }
                for (x in 0 until w) {
                    horizontal[row + x] = sum
                    if (x + 1 < w) {
                        sum -= image.rgb[(row + reflect101(x - 3, w)) * 3 + c].toInt() and 0xFF
                        sum += image.rgb[(row + reflect101(x + 4, w)) * 3 + c].toInt() and 0xFF
                    }
                }
            }
            for (x in 0 until w) {
                var sum = 0
                for (d in -3..3) sum += horizontal[reflect101(d, h) * w + x]
                for (y in 0 until h) {
                    out[(y * w + x) * 3 + c] = ((sum + 24) / 49).toByte()
                    if (y + 1 < h) {
                        sum -= horizontal[reflect101(y - 3, h) * w + x]
                        sum += horizontal[reflect101(y + 4, h) * w + x]
                    }
                }
            }
        }
        return out
    }

    private fun binaryDilate(input: ByteArray, width: Int, height: Int, radius: Int): ByteArray {
        val tmp = ByteArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var best = 0
                var xx = x - radius
                if (xx < 0) xx = 0
                val xe = min(width - 1, x + radius)
                while (xx <= xe) {
                    val v = input[row + xx].toInt() and 0xFF
                    if (v > best) best = v
                    xx++
                }
                tmp[row + x] = best.toByte()
            }
        }
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            val ys = max(0, y - radius)
            val ye = min(height - 1, y + radius)
            for (x in 0 until width) {
                var best = 0
                for (yy in ys..ye) {
                    val v = tmp[yy * width + x].toInt() and 0xFF
                    if (v > best) best = v
                }
                out[y * width + x] = best.toByte()
            }
        }
        return out
    }

    private fun removeSurroundings(
        crop: HomrRgbImage,
        hull: List<Long>,
        paperColor: DoubleArray,
        paperChrom: FloatArray,
    ): HomrRgbImage {
        val w = crop.width
        val h = crop.height
        val n = w * h
        val besideSheet = BooleanArray(n) { true }
        fillConvexPolygon(besideSheet, w, h, hull)

        val smooth = boxBlur7(crop)
        val paperMean = (paperColor[0] + paperColor[1] + paperColor[2]) / 3.0
        val background = ByteArray(n)
        for (i in 0 until n) {
            if (!besideSheet[i]) continue
            val sr = smooth[i * 3].toInt() and 0xFF
            val sg = smooth[i * 3 + 1].toInt() and 0xFF
            val sb = smooth[i * 3 + 2].toInt() and 0xFF
            if ((sr + sg + sb) / 3.0 <= 0.25 * paperMean) continue
            val r = sr.toFloat() + 1f
            val g = sg.toFloat() + 1f
            val b = sb.toFloat() + 1f
            val sum = r + g + b
            val diff = abs(r / sum - paperChrom[0]) + abs(g / sum - paperChrom[1]) + abs(b / sum - paperChrom[2])
            if (diff > MAX_CHROMATICITY_DIFFERENCE) background[i] = 1
        }
        val dilated = binaryDilate(background, w, h, 2)
        val result = crop.rgb.copyOf()
        val fillR = paperColor[0].toInt().toByte()
        val fillG = paperColor[1].toInt().toByte()
        val fillB = paperColor[2].toInt().toByte()
        for (i in 0 until n) {
            if (dilated[i].toInt() != 0 && besideSheet[i]) {
                result[i * 3] = fillR
                result[i * 3 + 1] = fillG
                result[i * 3 + 2] = fillB
            }
        }
        return HomrRgbImage(w, h, result)
    }
}
