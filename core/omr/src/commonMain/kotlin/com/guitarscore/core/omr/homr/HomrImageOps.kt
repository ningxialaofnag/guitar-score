/*
 * Image resampling helpers used by the homr port: OpenCV resize(INTER_AREA),
 * cv2.remap(INTER_LINEAR, BORDER_CONSTANT) and the page_channels stack of
 * staff_relations.py. Pure Kotlin, deterministic.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

object HomrImageOps {
    /**
     * OpenCV resize with INTER_AREA for downscaling (and bilinear for upscaling,
     * which only happens if scale > 1; staff relations clamps scale to <= 1).
     * Implemented as a separable area-weighted average.
     */
    fun resizeArea(src: FloatArray, width: Int, height: Int, dstW: Int, dstH: Int): FloatArray {
        if (dstW == width && dstH == height) return src.copyOf()
        val scaleX = width.toDouble() / dstW
        val scaleY = height.toDouble() / dstH
        // Horizontal pass: width -> dstW, keep height.
        val tmp = FloatArray(height * dstW)
        if (scaleX >= 1.0) {
            for (y in 0 until height) {
                val srcRow = y * width
                val dstRow = y * dstW
                for (dx in 0 until dstW) {
                    val start = dx * scaleX
                    val end = (dx + 1) * scaleX
                    var acc = 0.0
                    val x0 = floor(start).toInt()
                    val x1 = min(width - 1, (kotlin.math.ceil(end) - 1).toInt())
                    for (x in x0..x1) {
                        val left = max(start.toDouble(), x.toDouble())
                        val right = min(end, (x + 1).toDouble())
                        acc += src[srcRow + x] * (right - left)
                    }
                    tmp[dstRow + dx] = (acc / (end - start)).toFloat()
                }
            }
        } else {
            // OpenCV uses bilinear for upscaling.
            for (y in 0 until height) {
                val srcRow = y * width
                val dstRow = y * dstW
                for (dx in 0 until dstW) {
                    val sx = (dx + 0.5) * scaleX - 0.5
                    val x0 = floor(sx).toInt()
                    val fx = (sx - x0).toFloat()
                    val v0 = src[srcRow + x0.coerceIn(0, width - 1)]
                    val v1 = src[srcRow + (x0 + 1).coerceIn(0, width - 1)]
                    tmp[dstRow + dx] = (v0 + (v1 - v0) * fx).toFloat()
                }
            }
        }
        // Vertical pass.
        val out = FloatArray(dstW * dstH)
        if (scaleY >= 1.0) {
            for (dy in 0 until dstH) {
                val start = dy * scaleY
                val end = (dy + 1) * scaleY
                val y0 = floor(start).toInt()
                val y1 = min(height - 1, (kotlin.math.ceil(end) - 1).toInt())
                val dxRow = dy * dstW
                for (x in 0 until dstW) {
                    var acc = 0.0
                    for (sy in y0..y1) {
                        val top = max(start.toDouble(), sy.toDouble())
                        val bottom = min(end, (sy + 1).toDouble())
                        acc += tmp[sy * dstW + x] * (bottom - top)
                    }
                    out[dxRow + x] = (acc / (end - start)).toFloat()
                }
            }
        } else {
            for (dy in 0 until dstH) {
                val sy = (dy + 0.5) * scaleY - 0.5
                val y0 = floor(sy).toInt()
                val fy = (sy - y0).toFloat()
                val r0 = y0.coerceIn(0, height - 1) * dstW
                val r1 = (y0 + 1).coerceIn(0, height - 1) * dstW
                val dRow = dy * dstW
                for (x in 0 until dstW) {
                    val v0 = tmp[r0 + x]
                    val v1 = tmp[r1 + x]
                    out[dRow + x] = (v0 + (v1 - v0) * fy).toFloat()
                }
            }
        }
        return out
    }

    /**
     * cv2.remap with INTER_LINEAR and BORDER_CONSTANT(0) on a float channel.
     * mapX/mapY are source coordinates, one per output pixel (output width/height).
     */
    fun remapBilinear(
        src: FloatArray,
        width: Int,
        height: Int,
        mapX: FloatArray,
        mapY: FloatArray,
        outW: Int,
        outH: Int,
    ): FloatArray {
        val out = FloatArray(outW * outH)
        for (i in 0 until outW * outH) {
            val sx = mapX[i]
            val sy = mapY[i]
            if (!sx.isFinite() || !sy.isFinite()) continue
            val x0 = floor(sx.toDouble()).toInt()
            val y0 = floor(sy.toDouble()).toInt()
            val fx = sx - x0
            val fy = sy - y0
            val x1 = x0 + 1
            val y1 = y0 + 1
            fun at(x: Int, y: Int): Float =
                if (x < 0 || x >= width || y < 0 || y >= height) 0f else src[y * width + x]
            val v00 = at(x0, y0)
            val v10 = at(x1, y0)
            val v01 = at(x0, y1)
            val v11 = at(x1, y1)
            val top = v00 + (v10 - v00) * fx
            val bottom = v01 + (v11 - v01) * fx
            out[i] = top + (bottom - top) * fy
        }
        return out
    }

    /** Channels-first page: 5 layers [gray inverted, staff, symbols, stems_rest, clefs_keys] in [0,1]. */
    class ScaledPage(val channels: Array<FloatArray>, val width: Int, val height: Int, val scale: Double)

    fun pageChannels(predictions: HomrInputPredictions, unitSize: Double): ScaledPage {
        val scale = min(1.0, 4.0 / unitSize)
        val w = predictions.width
        val h = predictions.height
        val dstW = max(1, roundPython(w * scale).toInt())
        val dstH = max(1, roundPython(h * scale).toInt())
        val layers = ArrayList<FloatArray>(5)
        val gray = predictions.preprocessed.pixels
        layers.add(FloatArray(w * h) { (255 - (gray[it].toInt() and 0xFF)).toFloat() / 255f })
        layers.add(FloatArray(w * h) { if (predictions.staff.pixels[it].toInt() != 0) 1f else 0f })
        layers.add(FloatArray(w * h) { if (predictions.symbols.pixels[it].toInt() != 0) 1f else 0f })
        layers.add(FloatArray(w * h) { if (predictions.stemsRests.pixels[it].toInt() != 0) 1f else 0f })
        layers.add(FloatArray(w * h) { if (predictions.clefsKeys.pixels[it].toInt() != 0) 1f else 0f })
        val scaled = Array(5) { i -> resizeArea(layers[i], w, h, dstW, dstH) }
        return ScaledPage(scaled, dstW, dstH, scale)
    }

    /** Remaps all 5 channels of a page with the same coordinate maps (channels-first output). */
    fun remapPage(
        page: ScaledPage,
        mapX: FloatArray,
        mapY: FloatArray,
        outW: Int,
        outH: Int,
    ): Array<FloatArray> = Array(5) { c ->
        remapBilinear(page.channels[c], page.width, page.height, mapX, mapY, outW, outH)
    }

    /** np.interp for a scalar x (clamps to endpoints). */
    fun interp(x: Double, xs: DoubleArray, ys: DoubleArray): Double {
        val n = xs.size
        if (n == 0) return 0.0
        if (n == 1) return ys[0]
        if (x <= xs[0]) return ys[0]
        if (x >= xs[n - 1]) return ys[n - 1]
        var lo = 0
        var hi = n - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (xs[mid] <= x) lo = mid else hi = mid
        }
        val x0 = xs[lo]
        val x1 = xs[hi]
        if (x1 == x0) return ys[lo]
        val t = (x - x0) / (x1 - x0)
        return ys[lo] + t * (ys[hi] - ys[lo])
    }

    fun interpArray(x: DoubleArray, xs: DoubleArray, ys: DoubleArray): DoubleArray =
        DoubleArray(x.size) { interp(x[it], xs, ys) }
}
