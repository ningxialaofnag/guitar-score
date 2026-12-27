/*
 * Kotlin port of homr 1.0.0 preprocessing (resize.py and color_adjust.py), P2 M2.
 *
 * The numeric behavior intentionally follows the reference implementation:
 * - resize: Pillow 13.0.0 `Image.resize` default BICUBIC filter with the same
 *   22-bit fixed-point coefficients and horizontal/vertical pass order;
 * - CLAHE: OpenCV 4.x `createCLAHE(clipLimit=1.0, tileGridSize=(8,8))`.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission) and behaviorally
 * equivalent to Pillow/OpenCV; see core/omr/LICENSE-HOMR.md.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Interleaved 8-bit RGB page, used by the color stages of homr preprocessing
 * (autocrop and BGR2GRAY). Pixel (x, y) starts at `(y * width + x) * 3` with
 * R, G, B in that order (OpenCV's BGR is represented by reading the same array
 * with the channels swapped, see [HomrGrayscale]).
 */
class HomrRgbImage(
    val width: Int,
    val height: Int,
    val rgb: ByteArray,
) {
    init {
        require(width >= 0 && height >= 0) { "尺寸不能为负：${width}x$height" }
        require(rgb.size == width * height * 3) {
            "RGB 像素数 ${rgb.size} 与尺寸 ${width}x$height 不符"
        }
    }
}

/** Target page dimensions after homr's fixed-width resize. */
data class HomrImageSize(val width: Int, val height: Int)

/**
 * homr `resize.py`: target a fixed width of 1920 while preserving aspect ratio.
 * Python uses banker's rounding for the height, so this port does too.
 */
object HomrResize {
    const val TARGET_WIDTH = 1920

    fun targetSize(width: Int, height: Int): HomrImageSize {
        require(width > 0 && height > 0) { "Page size must be positive: ${width}x$height" }
        if (width == TARGET_WIDTH) return HomrImageSize(width, height)
        val ratio = TARGET_WIDTH.toDouble() / width.toDouble()
        return HomrImageSize(TARGET_WIDTH, roundHalfEven(height.toDouble() * ratio))
    }

    /** Equivalent to `resize_image` in homr: returns the input unchanged when already 1920 wide. */
    fun resizeToTargetWidth(image: GrayImage): GrayImage {
        val target = targetSize(image.width, image.height)
        if (target.width == image.width && target.height == image.height) return image
        return resizeBicubic(image, target.width, target.height)
    }

    /** RGB variant of [resizeToTargetWidth]; Pillow resizes each channel independently. */
    fun resizeToTargetWidth(image: HomrRgbImage): HomrRgbImage {
        val target = targetSize(image.width, image.height)
        if (target.width == image.width && target.height == image.height) return image
        return resizeBicubic(image, target.width, target.height)
    }

    /** RGB variant of [resizeBicubic] (Pillow mode RGB). */
    fun resizeBicubic(image: HomrRgbImage, outWidth: Int, outHeight: Int): HomrRgbImage {
        val r = resizeBicubic(channel(image, 0), outWidth, outHeight)
        val g = resizeBicubic(channel(image, 1), outWidth, outHeight)
        val b = resizeBicubic(channel(image, 2), outWidth, outHeight)
        val out = ByteArray(outWidth * outHeight * 3)
        for (i in 0 until outWidth * outHeight) {
            out[i * 3] = r.pixels[i]
            out[i * 3 + 1] = g.pixels[i]
            out[i * 3 + 2] = b.pixels[i]
        }
        return HomrRgbImage(outWidth, outHeight, out)
    }

    private fun channel(image: HomrRgbImage, channel: Int): GrayImage {
        val n = image.width * image.height
        val out = ByteArray(n)
        for (i in 0 until n) out[i] = image.rgb[i * 3 + channel]
        return GrayImage(image.width, image.height, out)
    }

    /**
     * Pillow-compatible bicubic resize (mode "L", default BICUBIC resampling).
     * Coefficients are normalized, quantized to 22-bit fixed point, and applied in two
     * 8-bit passes in the same order as Pillow's `ImagingResampleInner`.
     */
    fun resizeBicubic(image: GrayImage, outWidth: Int, outHeight: Int): GrayImage {
        require(outWidth > 0 && outHeight > 0) {
            "Output size must be positive: ${outWidth}x$outHeight"
        }
        val needHorizontal = outWidth != image.width
        val needVertical = outHeight != image.height
        if (!needHorizontal && !needVertical) return image

        val horizontalFirst =
            !((image.height - outHeight) > 0 &&
                (image.height - outHeight) > (image.width - outWidth) * 2)
        return if (horizontalFirst) {
            var current = image
            if (needHorizontal) current = horizontalPass(current, outWidth)
            if (needVertical) current = verticalPass(current, outHeight)
            current
        } else {
            var current = image
            if (needVertical) current = verticalPass(current, outHeight)
            if (needHorizontal) current = horizontalPass(current, outWidth)
            current
        }
    }

    private class AxisCoefficients(
        val bounds: IntArray,
        val counts: IntArray,
        val ksize: Int,
        val weights: IntArray,
    )

    private const val PRECISION_BITS = 22
    private val COEFF_SCALE = 1 shl PRECISION_BITS

    private fun bicubicFilter(xIn: Double): Double {
        var x = xIn
        if (x < 0.0) x = -x
        if (x < 1.0) return ((1.5 * x - 2.5) * x * x + 1.0)
        if (x < 2.0) return (((x - 5.0) * x + 8.0) * x - 4.0) * -0.5
        return 0.0
    }

    private fun precompute(inSize: Int, outSize: Int): AxisCoefficients {
        val scale = inSize.toDouble() / outSize.toDouble()
        val filterScale = if (scale < 1.0) 1.0 else scale
        val support = 2.0 * filterScale
        val ksize = ceil(support).toInt() * 2 + 1
        val invFilterScale = 1.0 / filterScale
        val bounds = IntArray(outSize)
        val counts = IntArray(outSize)
        val weights = IntArray(outSize * ksize)

        for (xx in 0 until outSize) {
            val center = (xx + 0.5) * scale
            var xmin = (center - support + 0.5).toInt()
            if (xmin < 0) xmin = 0
            var xmax = (center + support + 0.5).toInt()
            if (xmax > inSize) xmax = inSize
            var count = xmax - xmin
            if (count < 0) count = 0

            val tmp = DoubleArray(count)
            var sum = 0.0
            for (i in 0 until count) {
                val w = bicubicFilter((i + xmin - center + 0.5) * invFilterScale)
                tmp[i] = w
                sum += w
            }
            val base = xx * ksize
            if (sum != 0.0) {
                for (i in 0 until count) {
                    val normalized = tmp[i] / sum
                    weights[base + i] = if (normalized < 0.0) {
                        (-0.5 + normalized * COEFF_SCALE).toInt()
                    } else {
                        (0.5 + normalized * COEFF_SCALE).toInt()
                    }
                }
            }
            bounds[xx] = xmin
            counts[xx] = count
        }
        return AxisCoefficients(bounds, counts, ksize, weights)
    }

    private fun horizontalPass(src: GrayImage, outWidth: Int): GrayImage {
        val c = precompute(src.width, outWidth)
        val out = ByteArray(outWidth * src.height)
        for (y in 0 until src.height) {
            val srcRow = y * src.width
            val dstRow = y * outWidth
            for (xx in 0 until outWidth) {
                val start = c.bounds[xx]
                val count = c.counts[xx]
                val kBase = xx * c.ksize
                var acc = 1 shl (PRECISION_BITS - 1)
                for (i in 0 until count) {
                    acc += (src.pixels[srcRow + start + i].toInt() and 0xFF) * c.weights[kBase + i]
                }
                out[dstRow + xx] = clip8(acc).toByte()
            }
        }
        return GrayImage(outWidth, src.height, out)
    }

    private fun verticalPass(src: GrayImage, outHeight: Int): GrayImage {
        val c = precompute(src.height, outHeight)
        val out = ByteArray(src.width * outHeight)
        for (yy in 0 until outHeight) {
            val start = c.bounds[yy]
            val count = c.counts[yy]
            val kBase = yy * c.ksize
            val dstRow = yy * src.width
            for (xx in 0 until src.width) {
                var acc = 1 shl (PRECISION_BITS - 1)
                for (i in 0 until count) {
                    acc += (src.pixels[(start + i) * src.width + xx].toInt() and 0xFF) *
                        c.weights[kBase + i]
                }
                out[dstRow + xx] = clip8(acc).toByte()
            }
        }
        return GrayImage(src.width, outHeight, out)
    }

    private fun clip8(acc: Int): Int = (acc shr PRECISION_BITS).coerceIn(0, 255)
}

/**
 * OpenCV `cvtColor(BGR2GRAY, 8U)` integer conversion used by homr:
 * `(9798*R + 19235*G + 3735*B + 16384) >> 15`. The RGB input is converted
 * with the channel roles matching an OpenCV BGR image.
 */
object HomrGrayscale {
    fun fromRgb(image: HomrRgbImage): GrayImage {
        val n = image.width * image.height
        val out = ByteArray(n)
        for (i in 0 until n) {
            val r = image.rgb[i * 3].toInt() and 0xFF
            val g = image.rgb[i * 3 + 1].toInt() and 0xFF
            val b = image.rgb[i * 3 + 2].toInt() and 0xFF
            out[i] = ((9798 * r + 19235 * g + 3735 * b + 16384) shr 15).toByte()
        }
        return GrayImage(image.width, image.height, out)
    }
}

/**
 * homr `color_adjust.py`: grayscale conversion followed by OpenCV CLAHE
 * (`clipLimit = 1.0`, `tileGridSize = (8, 8)`).
 *
 * Since homr always calls this on the already-gray BGR image, the BGR2GRAY step is a
 * no-op beyond the channel value; this port operates directly on [GrayImage].
 */
object HomrClahe {
    const val CLIP_LIMIT = 1.0
    const val TILE_GRID = 8

    fun apply(image: GrayImage): GrayImage =
        apply(image, CLIP_LIMIT, TILE_GRID, TILE_GRID)

    /**
     * OpenCV CLAHE port. Tiles cover the image after extending right/bottom with
     * reflect-101 padding to make the dimensions divisible by the tile counts.
     * Histograms are clipped, the clipped mass is redistributed, and per-tile LUTs
     * are bilinearly interpolated between tile centers.
     */
    fun apply(image: GrayImage, clipLimit: Double, tilesX: Int, tilesY: Int): GrayImage {
        require(tilesX > 0 && tilesY > 0) { "Tile grid must be positive: ${tilesX}x$tilesY" }
        val width = image.width
        val height = image.height
        require(width >= 2 && height >= 2) { "CLAHE needs at least a 2x2 image: ${width}x$height" }
        val histSize = 256

        // OpenCV 5.1 (the pinned homr dependency) pads unconditionally with
        // `tilesX - width % tilesX` and `tilesY - height % tilesY`; when the size
        // is already divisible this adds a full extra tile count of pixels (8).
        // That makes the tile width 241 instead of 240 for a 1920-wide page.
        val right = tilesX - (width % tilesX)
        val bottom = tilesY - (height % tilesY)
        val extWidth = width + right
        val extHeight = height + bottom
        val tileWidth = extWidth / tilesX
        val tileHeight = extHeight / tilesY
        val tileArea = tileWidth * tileHeight
        val lutScale = (histSize - 1).toFloat() / tileArea.toFloat()

        val pixels = ByteArray(extWidth * extHeight)
        for (y in 0 until extHeight) {
            val sy = reflect101(y, height)
            for (x in 0 until extWidth) {
                pixels[y * extWidth + x] = image.pixels[sy * width + reflect101(x, width)]
            }
        }
        val extended = GrayImage(extWidth, extHeight, pixels)

        val clip = if (clipLimit > 0.0) {
            max(1, (clipLimit * tileArea / histSize.toDouble()).toInt())
        } else {
            0
        }
        val luts = IntArray(tilesX * tilesY * histSize)

        for (ty in 0 until tilesY) {
            for (tx in 0 until tilesX) {
                val hist = IntArray(histSize)
                val x0 = tx * tileWidth
                val y0 = ty * tileHeight
                for (yy in 0 until tileHeight) {
                    val row = (y0 + yy) * extWidth + x0
                    for (xx in 0 until tileWidth) {
                        hist[extended.pixels[row + xx].toInt() and 0xFF]++
                    }
                }

                if (clip > 0) {
                    var clipped = 0
                    for (i in 0 until histSize) {
                        if (hist[i] > clip) {
                            clipped += hist[i] - clip
                            hist[i] = clip
                        }
                    }
                    val redistBatch = clipped / histSize
                    var residual = clipped - redistBatch * histSize
                    for (i in 0 until histSize) hist[i] += redistBatch
                    if (residual != 0) {
                        val residualStep = max(histSize / residual, 1)
                        var i = 0
                        while (i < histSize && residual > 0) {
                            hist[i]++
                            i += residualStep
                            residual--
                        }
                    }
                }

                var sum = 0
                val lutBase = (ty * tilesX + tx) * histSize
                for (i in 0 until histSize) {
                    sum += hist[i]
                    luts[lutBase + i] = saturateU8(sum.toFloat() * lutScale)
                }
            }
        }

        // Precompute the x interpolation weights exactly as OpenCV does (float32).
        val invTileWidth = 1.0f / tileWidth.toFloat()
        val x1 = IntArray(width)
        val x2 = IntArray(width)
        val xa = FloatArray(width)
        val xa1 = FloatArray(width)
        for (x in 0 until width) {
            val txf = x.toFloat() * invTileWidth - 0.5f
            var tx1 = floor(txf.toDouble()).toInt()
            var tx2 = tx1 + 1
            xa[x] = txf - tx1.toFloat()
            xa1[x] = 1.0f - xa[x]
            tx1 = max(tx1, 0)
            tx2 = min(tx2, tilesX - 1)
            x1[x] = tx1
            x2[x] = tx2
        }

        val out = ByteArray(width * height)
        val invTileHeight = 1.0f / tileHeight.toFloat()
        for (y in 0 until height) {
            val tyf = y.toFloat() * invTileHeight - 0.5f
            var ty1 = floor(tyf.toDouble()).toInt()
            var ty2 = ty1 + 1
            val ya = tyf - ty1.toFloat()
            val ya1 = 1.0f - ya
            ty1 = max(ty1, 0)
            ty2 = min(ty2, tilesY - 1)
            val row1 = ty1 * tilesX
            val row2 = ty2 * tilesX
            val srcRow = y * width
            for (x in 0 until width) {
                val v = image.pixels[srcRow + x].toInt() and 0xFF
                val l1a = luts[(row1 + x1[x]) * histSize + v]
                val l1b = luts[(row1 + x2[x]) * histSize + v]
                val l2a = luts[(row2 + x1[x]) * histSize + v]
                val l2b = luts[(row2 + x2[x]) * histSize + v]
                val res = (l1a.toFloat() * xa1[x] + l1b.toFloat() * xa[x]) * ya1 +
                    (l2a.toFloat() * xa1[x] + l2b.toFloat() * xa[x]) * ya
                out[srcRow + x] = saturateU8(res).toByte()
            }
        }
        return GrayImage(width, height, out)
    }

    private fun reflect101(index: Int, size: Int): Int {
        if (size == 1) return 0
        var i = index
        val period = 2 * (size - 1)
        i %= period
        if (i < 0) i += period
        return if (i >= size) period - i else i
    }

    private fun saturateU8(value: Float): Int =
        roundHalfEven(value.toDouble()).coerceIn(0, 255)
}

private fun roundHalfEven(value: Double): Int {
    val f = floor(value)
    val diff = value - f
    return when {
        diff > 0.5 -> (f + 1.0).toInt()
        diff < 0.5 -> f.toInt()
        else -> if (f.toLong() % 2L == 0L) f.toInt() else (f + 1.0).toInt()
    }
}
