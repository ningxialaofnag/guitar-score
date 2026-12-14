package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OmrPreprocessorTest {

    private fun patternedImage(width: Int, height: Int): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { i ->
            val x = i % width
            val y = i / width
            ((x * 3 + y * 5) % 256).toByte()
        })

    private fun OmrInputBatch.assertPixelEquals(image: GrayImage, batchIndex: Int, localX: Int, localY: Int, imageX: Int, imageY: Int) {
        val expected = image.luminance(imageX, imageY)
        for (channel in 0..2) {
            assertEquals(expected, valueAt(batchIndex, localX, localY, channel), "通道 $channel 应等于灰度值")
        }
    }

    @Test
    fun defaultSpecsMatchOemerModels() {
        assertEquals(256, OmrModelSpec.UNET_BIG.patchSize)
        assertEquals(288, OmrModelSpec.SEG_NET.patchSize)
        assertEquals(3, OmrModelSpec.UNET_BIG.outputChannels)
        assertEquals(4, OmrModelSpec.SEG_NET.outputChannels)
        assertEquals("prediction", OmrModelSpec.UNET_BIG.outputName)
        assertEquals("conv2d_25", OmrModelSpec.SEG_NET.outputName)
        assertEquals("input", OmrModelSpec.UNET_BIG.inputName)
        assertFailsWith<IllegalArgumentException> { OmrModelSpec("bad", 8) }
        assertFailsWith<IllegalArgumentException> { OmrModelSpec("", 256) }
        assertFailsWith<IllegalArgumentException> { OmrModelSpec("bad-channels", 256, outputChannels = 1) }
        assertFailsWith<IllegalArgumentException> { OmrModelSpec("bad-channels", 256, outputChannels = 129) }
        assertFailsWith<IllegalArgumentException> { OmrModelSpec("bad-name", 256, outputName = " ") }
        assertFailsWith<IllegalArgumentException> { OmrModelSpec("bad-input", 256, inputName = "") }
    }

    @Test
    fun scaledSizeReproducesOemerTargetPixels() {
        val preprocessor = OmrPreprocessor(OmrModelSpec.UNET_BIG)

        val size = preprocessor.scaledSize(1240, 1754)

        // sqrt(3_675_000 / (1240*1754)) ≈ 1.299879 → 1612 x 2280
        assertEquals(ScaledSize(1612, 2280), size)
        val pixels = size.width.toDouble() * size.height
        assertTrue(abs(pixels - 3_675_000.0) / 3_675_000.0 < 0.01, "缩放后像素数应接近 3.675M：$pixels")
    }

    @Test
    fun axisPositionsCoverAxisWithEdgeShift() {
        assertEquals(listOf(0), OmrPreprocessor.axisPositions(64, 64, 32))
        assertEquals(listOf(0, 32, 36), OmrPreprocessor.axisPositions(100, 64, 32))
        assertEquals(listOf(0, 32, 64), OmrPreprocessor.axisPositions(128, 64, 32))

        val positions = OmrPreprocessor.axisPositions(1612, 256, 128)
        assertEquals(0, positions.first())
        assertEquals(1612 - 256, positions.last())
        assertEquals(12, positions.size)
        for (i in 1 until positions.size - 1) {
            assertEquals(128, positions[i] - positions[i - 1], "非末尾起点步长应为 128")
        }
        assertTrue(positions.all { it in 0..(1612 - 256) })
    }

    @Test
    fun preprocessProducesExpectedBatchLayoutAndValues() {
        val image = patternedImage(80, 60)
        val preprocessor = OmrPreprocessor(
            spec = OmrModelSpec.UNET_BIG.copy(patchSize = 64),
            targetPixels = 80.0 * 60.0,
            step = 32,
            batchSize = 2,
        )

        val page = preprocessor.preprocess(image)

        assertEquals(80, page.originalWidth)
        assertEquals(60, page.originalHeight)
        assertEquals(80, page.scaledWidth)
        assertEquals(64, page.scaledHeight, "高度不足窗口 64，应补白到 64")
        assertTrue(page.padded)
        // x：长度 80、窗口 64、步长 32 → [0, 16]；y 被补到 64 → [0]
        assertEquals(listOf(PatchPosition(0, 0), PatchPosition(16, 0)), page.positions)
        assertEquals(1, page.batches.size)
        val batch = page.batches.single()
        assertEquals(2, batch.batch)
        assertEquals(64, batch.window)
        assertEquals(2 * 64 * 64 * 3, batch.rgbUint8.size)

        // 窗口 0（左上 0,0）与窗口 1（左上 16,0）的像素来自原图
        batch.assertPixelEquals(image, 0, localX = 0, localY = 0, imageX = 0, imageY = 0)
        batch.assertPixelEquals(image, 0, localX = 10, localY = 5, imageX = 10, imageY = 5)
        batch.assertPixelEquals(image, 1, localX = 0, localY = 0, imageX = 16, imageY = 0)
        batch.assertPixelEquals(image, 1, localX = 63, localY = 59, imageX = 79, imageY = 59)
        // 补白区的像素必须是白（255），不能带进上一行的数据
        assertEquals(255, batch.valueAt(0, x = 20, y = 63, channel = 0))
        assertEquals(255, batch.valueAt(1, x = 63, y = 63, channel = 2))
    }

    @Test
    fun preprocessSplitsIntoBatchesInRowMajorPositionOrder() {
        val image = patternedImage(80, 80)
        val preprocessor = OmrPreprocessor(
            spec = OmrModelSpec.UNET_BIG.copy(patchSize = 32),
            targetPixels = 80.0 * 80.0,
            step = 16,
            batchSize = 3,
        )

        val page = preprocessor.preprocess(image)

        assertFalse(page.padded)
        val expectedAxis = listOf(0, 16, 32, 48)
        assertEquals(16, page.positions.size)
        assertEquals(PatchPosition(0, 0), page.positions[0])
        assertEquals(PatchPosition(48, 0), page.positions[3])
        assertEquals(PatchPosition(0, 16), page.positions[4])
        assertEquals(PatchPosition(48, 48), page.positions[15])
        assertEquals(listOf(0, 16, 32, 48), page.positions.take(4).map { it.left })
        assertEquals(listOf(0, 16, 32, 48), expectedAxis)

        assertEquals(6, page.batches.size, "16 个窗口按每批 3 个应分成 6 批")
        assertEquals(listOf(3, 3, 3, 3, 3, 1), page.batches.map { it.batch })
        for (batch in page.batches) {
            assertEquals(batch.batch * 32 * 32 * 3, batch.rgbUint8.size)
        }
        // 第 4 个窗口（位置索引 4 → 批次 1 的第 1 个）左上坐标是 (0,16)
        val secondBatch = page.batches[1]
        secondBatch.assertPixelEquals(image, batchIndex = 0, localX = 0, localY = 0, imageX = 48, imageY = 0)
        secondBatch.assertPixelEquals(image, batchIndex = 0, localX = 31, localY = 31, imageX = 79, imageY = 31)
        secondBatch.assertPixelEquals(image, batchIndex = 1, localX = 0, localY = 0, imageX = 0, imageY = 16)
        secondBatch.assertPixelEquals(image, batchIndex = 2, localX = 31, localY = 31, imageX = 47, imageY = 47)
    }

    @Test
    fun tinyImageIsPaddedWithWhiteInsteadOfCrashing() {
        val image = patternedImage(20, 10)
        val preprocessor = OmrPreprocessor(
            spec = OmrModelSpec.UNET_BIG.copy(patchSize = 32),
            targetPixels = 20.0 * 10.0,
        )

        val page = preprocessor.preprocess(image)

        assertTrue(page.padded)
        assertEquals(32, page.scaledWidth)
        assertEquals(32, page.scaledHeight)
        assertEquals(listOf(PatchPosition(0, 0)), page.positions)
        val batch = page.batches.single()
        assertEquals(1, batch.batch)
        batch.assertPixelEquals(image, 0, localX = 0, localY = 0, imageX = 0, imageY = 0)
        batch.assertPixelEquals(image, 0, localX = 19, localY = 9, imageX = 19, imageY = 9)
        assertEquals(255, batch.valueAt(0, x = 25, y = 20, channel = 2))
    }

    @Test
    fun resizeBilinearPreservesConstantAndCorners() {
        val constant = GrayImage(10, 10, ByteArray(100) { 128.toByte() })
        val resized = OmrPreprocessor.resizeBilinear(constant, 25, 20)
        assertEquals(25, resized.width)
        assertEquals(20, resized.height)
        for (i in resized.pixels.indices) {
            assertEquals(128, resized.pixels[i].toInt() and 0xFF, "常量图缩放后应仍为 128")
        }

        val corners = GrayImage(2, 2, byteArrayOf(0, 255.toByte(), 255.toByte(), 0))
        val scaled = OmrPreprocessor.resizeBilinear(corners, 3, 3)
        assertEquals(0, scaled.luminance(0, 0))
        assertEquals(255, scaled.luminance(2, 0))
        assertEquals(255, scaled.luminance(0, 2))
        assertEquals(0, scaled.luminance(2, 2))
        val center = scaled.luminance(1, 1)
        assertTrue(center in 127..128, "中心应为四角平均 127.5 附近：$center")
    }

    @Test
    fun preparePageMatchesPreprocessedDimensionsAndPadsTinyImages() {
        val image = patternedImage(1240, 1754)
        val preprocessor = OmrPreprocessor(OmrModelSpec.UNET_BIG)
        val prepared = preprocessor.preparePage(image)
        val page = preprocessor.preprocess(image)

        assertEquals(1612, prepared.width)
        assertEquals(2280, prepared.height)
        assertEquals(page.scaledWidth, prepared.width)
        assertEquals(page.scaledHeight, prepared.height)
        assertEquals(preprocessor.scaledSize(1240, 1754), ScaledSize(prepared.width, prepared.height))

        val tinyPreprocessor = OmrPreprocessor(
            spec = OmrModelSpec.UNET_BIG.copy(patchSize = 32),
            targetPixels = 200.0,
        )
        val tiny = GrayImage(20, 10, ByteArray(200) { 0 })
        val padded = tinyPreprocessor.preparePage(tiny)
        assertEquals(32, padded.width, "小图应补白到窗口边长")
        assertEquals(32, padded.height)
        assertEquals(0, padded.luminance(0, 0), "原图像素保留")
        assertEquals(255, padded.luminance(25, 20), "补白区为白底")

        assertFailsWith<IllegalArgumentException> { preprocessor.preparePage(GrayImage.empty()) }
    }

    @Test
    fun emptyImageIsRejectedWithClearPrecondition() {
        val preprocessor = OmrPreprocessor(OmrModelSpec.UNET_BIG)
        assertFailsWith<IllegalArgumentException> { preprocessor.preprocess(GrayImage.empty()) }
        assertFailsWith<IllegalArgumentException> { preprocessor.scaledSize(0, 10) }
        assertFailsWith<IllegalArgumentException> { OmrPreprocessor(OmrModelSpec.UNET_BIG, targetPixels = 0.0) }
        assertFailsWith<IllegalArgumentException> { OmrPreprocessor(OmrModelSpec.UNET_BIG, step = 0) }
        assertFailsWith<IllegalArgumentException> { OmrPreprocessor(OmrModelSpec.UNET_BIG, batchSize = 0) }
    }
}
