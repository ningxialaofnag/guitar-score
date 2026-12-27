/*
 * Kotlin port of homr 1.0.0 segmentation inference
 * (segmentation/inference_segnet.py: extract_patch, merge_patches, inference).
 *
 * The tile geometry (320 px window, 320 px step), NCHW float input, per-tile
 * argmax, overlap averaging and truncation to the class-map integer dtype mirror
 * the reference so that masks are directly comparable. ONNX execution is
 * supplied by the platform adapter behind HomrOnnxSession.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import kotlin.math.max
import kotlin.math.min

/** Output masks of homr segnet (each pixel is 0/1 in a [GrayImage]). */
data class HomrSegnetMasks(
    val staff: GrayImage,
    val symbols: GrayImage,
    val stemsRests: GrayImage,
    val notehead: GrayImage,
    val clefsKeys: GrayImage,
)

/**
 * Runs homr's segnet over one preprocessed page (already resized to 1920 wide and CLAHE'd).
 *
 * @param session ONNX session bound to the segnet model. The caller owns its lifecycle.
 * @param batchSize number of 320x320 tiles per model call (homr default 8).
 * @param stepSize tile step (homr's main.py passes 320).
 * @param winSize tile window (homr Config default 320).
 */
class HomrSegnet(
    private val session: HomrOnnxSession,
    private val batchSize: Int = 8,
    private val stepSize: Int = 320,
    private val winSize: Int = 320,
) {
    init {
        require(batchSize >= 1) { "batchSize must be >= 1: $batchSize" }
        require(stepSize >= 1) { "stepSize must be >= 1: $stepSize" }
        require(winSize >= 1) { "winSize must be >= 1: $winSize" }
        val input = session.inputInfos.firstOrNull { it.name == HomrOnnxModels.SEGNET_INPUT }
            ?: error("segnet session has no '${HomrOnnxModels.SEGNET_INPUT}' input")
        require(input.dtype == HomrDtype.FLOAT32) {
            "segnet input must be float32, model has ${input.dtype}"
        }
        // Shape is [batch, 3, 320, 320] with a dynamic batch dimension.
        val shape = input.shape
        require(shape.size == 4 && shape[1] == 3L && shape[2] == winSize.toLong() && shape[3] == winSize.toLong()) {
            "unexpected segnet input shape $shape for winSize=$winSize"
        }
        val output = session.outputInfos.firstOrNull { it.name == HomrOnnxModels.SEGNET_OUTPUT }
            ?: error("segnet session has no '${HomrOnnxModels.SEGNET_OUTPUT}' output")
        require(output.dtype == HomrDtype.FLOAT32) {
            "segnet output must be float32, model has ${output.dtype}"
        }
    }

    /** Inference on a grayscale page. Returns the five homr masks in page coordinates. */
    fun run(image: GrayImage): HomrSegnetMasks {
        require(image.width > 0 && image.height > 0) {
            "empty page cannot be segmented: ${image.width}x${image.height}"
        }
        val width = image.width
        val height = image.height
        val tiles = tilePositions(width, height)

        val sums = IntArray(width * height)
        val weights = IntArray(width * height)
        val patchSize = winSize * winSize
        val inputPlane = 3 * patchSize
        val outputPlane = 6 * patchSize

        var batchStart = 0
        while (batchStart < tiles.size) {
            val count = min(batchSize, tiles.size - batchStart)
            val inputData = FloatArray(count * inputPlane) { 255f }
            for (b in 0 until count) {
                val tile = tiles[batchStart + b]
                val y0 = max(tile.top, 0)
                val x0 = max(tile.left, 0)
                val y1 = min(tile.top + winSize, height)
                val x1 = min(tile.left + winSize, width)
                // homr's extract_patch always copies the clipped region to patch [0,0].
                for (dy in 0 until (y1 - y0)) {
                    val srcRow = (y0 + dy) * width
                    val patchRow = dy * winSize
                    for (dx in 0 until (x1 - x0)) {
                        val v = (image.pixels[srcRow + x0 + dx].toInt() and 0xFF).toFloat()
                        val p = patchRow + dx
                        inputData[b * inputPlane + p] = v
                        inputData[b * inputPlane + patchSize + p] = v
                        inputData[b * inputPlane + 2 * patchSize + p] = v
                    }
                }
            }

            val outputs = session.run(
                mapOf(
                    HomrOnnxModels.SEGNET_INPUT to HomrFloatTensor(
                        longArrayOf(count.toLong(), 3, winSize.toLong(), winSize.toLong()),
                        inputData,
                    ),
                ),
                setOf(HomrOnnxModels.SEGNET_OUTPUT),
            )
            val tensor = outputs[HomrOnnxModels.SEGNET_OUTPUT] as? HomrFloatTensor
                ?: error("segnet returned no float32 '${HomrOnnxModels.SEGNET_OUTPUT}' tensor")
            require(tensor.data.size == count * outputPlane) {
                "segnet output has ${tensor.data.size} values, expected ${count * outputPlane}"
            }

            for (b in 0 until count) {
                val tile = tiles[batchStart + b]
                val base = b * outputPlane
                val y0 = max(tile.top, 0)
                val x0 = max(tile.left, 0)
                val y1 = min(tile.top + winSize, height)
                val x1 = min(tile.left + winSize, width)
                for (dy in 0 until (y1 - y0)) {
                    val patchRow = dy * winSize
                    val pageRow = (y0 + dy) * width
                    for (dx in 0 until (x1 - x0)) {
                        val pixel = patchRow + dx
                        var bestClass = 0
                        var bestValue = tensor.data[base + pixel]
                        for (c in 1 until 6) {
                            val v = tensor.data[base + c * patchSize + pixel]
                            if (v > bestValue) {
                                bestValue = v
                                bestClass = c
                            }
                        }
                        val target = pageRow + x0 + dx
                        sums[target] += bestClass
                        weights[target]++
                    }
                }
            }
            batchStart += count
        }

        val staff = ByteArray(width * height)
        val symbols = ByteArray(width * height)
        val stemsRests = ByteArray(width * height)
        val notehead = ByteArray(width * height)
        val clefsKeys = ByteArray(width * height)
        for (i in sums.indices) {
            val w = weights[i]
            if (w == 0) continue
            // merge_patches averages float class maps, then casts to the argmax dtype
            // (int64) -> truncating division for nonnegative classes.
            when (sums[i] / w) {
                1 -> stemsRests[i] = 1
                2 -> notehead[i] = 1
                3 -> clefsKeys[i] = 1
                4 -> staff[i] = 1
                5 -> symbols[i] = 1
            }
        }
        return HomrSegnetMasks(
            staff = GrayImage(width, height, staff),
            symbols = GrayImage(width, height, symbols),
            stemsRests = GrayImage(width, height, stemsRests),
            notehead = GrayImage(width, height, notehead),
            clefsKeys = GrayImage(width, height, clefsKeys),
        )
    }

    /** Tile top-left positions in the same order as homr's inference loop. */
    internal fun tilePositions(width: Int, height: Int): List<HomrTilePosition> {
        val out = ArrayList<HomrTilePosition>()
        var yLoop = 0
        while (yLoop < max(height, winSize)) {
            val y = min(yLoop, height - winSize)
            var xLoop = 0
            while (xLoop < max(width, winSize)) {
                val x = min(xLoop, width - winSize)
                out += HomrTilePosition(x, y)
                xLoop += stepSize
            }
            yLoop += stepSize
        }
        return out
    }
}

data class HomrTilePosition(val left: Int, val top: Int)
