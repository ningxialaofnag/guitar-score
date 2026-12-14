package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OmrInferenceTest {

    private fun constantPatch(window: Int, channels: Int, values: FloatArray): FloatArray {
        require(values.size == channels)
        val out = FloatArray(window * window * channels)
        var i = 0
        repeat(window * window) {
            for (c in 0 until channels) out[i++] = values[c]
        }
        return out
    }

    private fun patternedImage(width: Int, height: Int): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { i ->
            val x = i % width
            val y = i / width
            ((x * 3 + y * 5) % 256).toByte()
        })

    // ── 合并语义 ────────────────────────────────────────────────────────────

    @Test
    fun mergerAveragesOverlappingWindowsBeforeArgmax() {
        val merger = OmrOutputMerger(width = 3, height = 2, window = 2, channels = 3)
        merger.addPatch(PatchPosition(0, 0), constantPatch(2, 3, floatArrayOf(0.6f, 0.3f, 0.1f)))
        merger.addPatch(PatchPosition(1, 0), constantPatch(2, 3, floatArrayOf(0.2f, 0.7f, 0.1f)))
        val map = merger.finish()

        assertEquals(2, map.patchCount)
        // x=0 只被 A 覆盖：类 0；x=1 被 A+B 覆盖：平均 (0.4, 0.5, 0.1) → 类 1；x=2 只被 B 覆盖：类 1。
        for (y in 0 until 2) {
            assertEquals(0, map.classAt(0, y))
            assertEquals(1, map.classAt(1, y))
            assertEquals(1, map.classAt(2, y))
        }
        assertTrue(kotlin.math.abs(map.probabilityAt(0, 0, 0) - 0.6f) < 1e-6f)
        assertTrue(kotlin.math.abs(map.probabilityAt(1, 0, 0) - 0.4f) < 1e-6f)
        assertTrue(kotlin.math.abs(map.probabilityAt(1, 0, 1) - 0.5f) < 1e-6f)
        assertTrue(kotlin.math.abs(map.probabilityAt(2, 1, 1) - 0.7f) < 1e-6f)
        assertEquals(listOf(2, 4, 0), map.classCounts().toList())
        // 第三个通道概率也被平均保留
        assertTrue(kotlin.math.abs(map.probabilityAt(1, 1, 2) - 0.1f) < 1e-6f)
    }

    @Test
    fun mergerAveragesAllWindowsAtEdgeOverlapInsteadOfOverwriting() {
        // 宽度 4、窗口 2、步长 1：x=1 被 A+B 覆盖、x=2 被 B+C 覆盖。
        val merger = OmrOutputMerger(width = 4, height = 2, window = 2, channels = 2)
        merger.addPatch(PatchPosition(0, 0), constantPatch(2, 2, floatArrayOf(0.9f, 0.1f)))
        merger.addPatch(PatchPosition(1, 0), constantPatch(2, 2, floatArrayOf(0.3f, 0.7f)))
        merger.addPatch(PatchPosition(2, 0), constantPatch(2, 2, floatArrayOf(0.4f, 0.6f)))
        val map = merger.finish()

        assertEquals(3, map.patchCount)
        // x=1：A+B 平均 (0.6, 0.4) → 0；若实现成「后写覆盖」会得到 B 的类 1。
        assertEquals(0, map.classAt(1, 0))
        assertTrue(kotlin.math.abs(map.probabilityAt(1, 0, 0) - 0.6f) < 1e-6f)
        assertEquals(0, map.classAt(0, 0))
        // x=2：B+C 平均 (0.35, 0.65) → 1。
        assertEquals(1, map.classAt(2, 1))
        assertTrue(kotlin.math.abs(map.probabilityAt(2, 1, 0) - 0.35f) < 1e-6f)
        assertEquals(1, map.classAt(3, 1))
    }

    @Test
    fun argmaxTieUsesLowestChannelLikeNumpy() {
        val tie = OmrOutputMerger(width = 2, height = 2, window = 2, channels = 3)
        tie.addPatch(PatchPosition(0, 0), constantPatch(2, 3, floatArrayOf(0.4f, 0.4f, 0.2f)))
        assertEquals(0, tie.finish().classAt(0, 0))

        val later = OmrOutputMerger(width = 2, height = 2, window = 2, channels = 3)
        later.addPatch(PatchPosition(0, 0), constantPatch(2, 3, floatArrayOf(0.2f, 0.4f, 0.4f)))
        assertEquals(1, later.finish().classAt(1, 1))
    }

    @Test
    fun mergerRejectsBadGeometryAndUncoveredPixels() {
        assertFailsWith<IllegalArgumentException> { OmrOutputMerger(0, 10, 4, 3) }
        assertFailsWith<IllegalArgumentException> { OmrOutputMerger(10, 10, 0, 3) }
        assertFailsWith<IllegalArgumentException> { OmrOutputMerger(10, 10, 4, 1) }
        assertFailsWith<IllegalArgumentException> { OmrOutputMerger(3, 10, 4, 3) }

        val merger = OmrOutputMerger(4, 4, 2, 2)
        assertFailsWith<IllegalArgumentException> {
            merger.addPatch(PatchPosition(0, 0), FloatArray(2 * 2 * 2 - 1))
        }
        assertFailsWith<IllegalArgumentException> { merger.addPatch(PatchPosition(-1, 0), FloatArray(8)) }
        assertFailsWith<IllegalArgumentException> { merger.addPatch(PatchPosition(3, 0), FloatArray(8)) }
        assertFailsWith<IllegalStateException> { merger.finish() }

        // 只覆盖左上角，剩下像素没被任何窗口覆盖：不得悄悄留成类别 0。
        merger.addPatch(PatchPosition(0, 0), constantPatch(2, 2, floatArrayOf(0.5f, 0.5f)))
        val error = assertFailsWith<IllegalStateException> { merger.finish() }
        assertTrue(error.message!!.contains("没有被任何窗口覆盖"), "错误应指出未覆盖像素：${error.message}")
        // finish 失败后可继续补窗口，说明校验没有破坏累加状态。
        merger.addPatch(PatchPosition(2, 0), constantPatch(2, 2, floatArrayOf(0.5f, 0.5f)))
        merger.addPatch(PatchPosition(0, 2), constantPatch(2, 2, floatArrayOf(0.5f, 0.5f)))
        merger.addPatch(PatchPosition(2, 2), constantPatch(2, 2, floatArrayOf(0.5f, 0.5f)))
        assertEquals(4, merger.finish().patchCount)
        // finish 一次性：平均是就地写回累加缓冲的，再调用/再加窗口必须拒绝，避免把平均概率又累加。
        assertFailsWith<IllegalStateException> { merger.finish() }
        assertFailsWith<IllegalStateException> { merger.addPatch(PatchPosition(0, 0), FloatArray(8)) }
    }

    // ── 会话注入与整条推理 ──────────────────────────────────────────────────

    /**
     * 假会话：按窗口内原始像素做阈值分类（gray < 128 → 类 0，否则类 1）。
     * 输出只取决于该像素本身，因此窗口重叠/顺序/坐标只要错一处，整页类别图就会对不上。
     */
    private class ThresholdSession(
        override val spec: OmrModelSpec,
        val calls: MutableList<OmrInputBatch> = ArrayList(),
    ) : OmrInferenceSession {
        override fun run(input: OmrInputBatch): OmrSessionOutput {
            calls += input
            val w = spec.patchSize
            val c = spec.outputChannels
            require(c == 2)
            val out = FloatArray(input.batch * w * w * c)
            for (b in 0 until input.batch) {
                for (y in 0 until w) {
                    for (x in 0 until w) {
                        val gray = input.valueAt(b, x, y, 0)
                        val cls = if (gray < 128) 0 else 1
                        val base = ((b * w + y) * w + x) * c
                        out[base] = if (cls == 0) 1f else 0f
                        out[base + 1] = if (cls == 1) 1f else 0f
                    }
                }
            }
            return OmrSessionOutput(input.batch, w, c, out)
        }
    }

    @Test
    fun inferenceCoversEveryPixelAcrossBatchesInRowMajorOrder() {
        val width = 80
        val height = 80
        val image = patternedImage(width, height)
        val spec = OmrModelSpec.UNET_BIG.copy(patchSize = 32, outputChannels = 2)
        val session = ThresholdSession(spec)
        val preprocessor = OmrPreprocessor(
            spec = spec,
            targetPixels = width.toDouble() * height,
            step = 16,
            batchSize = 3,
        )
        val inference = OmrInference(session, preprocessor)

        val map = inference.infer(image)

        assertEquals(width, map.width)
        assertEquals(height, map.height)
        assertEquals(2, map.channels)
        assertEquals(16, map.patchCount, "4×4 个窗口都要参与合并")
        assertEquals(6, session.calls.size, "16 个窗口按每批 3 个应为 6 次会话调用")
        assertEquals(listOf(3, 3, 3, 3, 3, 1), session.calls.map { it.batch })
        val expectedBatches = preprocessor.preprocess(image).batches
        for (i in session.calls.indices) {
            assertTrue(session.calls[i].rgbUint8.contentEquals(expectedBatches[i].rgbUint8), "第 $i 批输入应原样交给会话")
        }

        for (y in 0 until height) {
            for (x in 0 until width) {
                val expectedClass = if (image.luminance(x, y) < 128) 0 else 1
                assertEquals(expectedClass, map.classAt(x, y), "($x,$y) 类别不对")
                val p0 = map.probabilityAt(x, y, 0)
                assertEquals(if (expectedClass == 0) 1f else 0f, p0, 1e-6f, "阈值判类应得到 one-hot，重叠窗口平均后不变")
            }
        }
        assertEquals(width * height, map.classCounts().sum())

        // 同一份预处理结果直接送入与整页入口结果一致（逐像素类别 + 概率）。
        val direct = inference.inferPreprocessed(preprocessor.preprocess(image))
        for (y in 0 until height step 7) {
            for (x in 0 until width step 7) {
                assertEquals(map.classAt(x, y), direct.classAt(x, y))
                assertEquals(map.probabilityAt(x, y, 0), direct.probabilityAt(x, y, 0))
            }
        }
    }

    @Test
    fun inferenceHandlesPaddedPagesAndTreatsPaddingAsWhite() {
        val image = GrayImage(20, 10, ByteArray(200) { 0 })
        val spec = OmrModelSpec.UNET_BIG.copy(patchSize = 32, outputChannels = 2)
        val session = ThresholdSession(spec)
        val preprocessor = OmrPreprocessor(spec = spec, targetPixels = 20.0 * 10.0)
        val page = preprocessor.preprocess(image)
        assertTrue(page.padded)
        assertEquals(32, page.scaledWidth)

        val map = OmrInference(session, preprocessor).inferPreprocessed(page)

        assertEquals(32, map.width)
        assertEquals(32, map.height)
        assertEquals(1, map.patchCount)
        assertEquals(0, map.classAt(0, 0))
        assertEquals(0, map.classAt(19, 9))
        assertEquals(1, map.classAt(20, 0), "右边缘补白必须是白（255）→ 阈值类 1")
        assertEquals(1, map.classAt(31, 31), "右下补白")
    }

    @Test
    fun inferenceUsesSessionSpecForBothOemerModels() {
        val unet = ThresholdSession2(OmrModelSpec.UNET_BIG.copy(patchSize = 32, outputChannels = 2))
        val unetPre = OmrPreprocessor(unet.spec, targetPixels = 64.0 * 64.0, step = 16)
        val map = OmrInference(unet, unetPre)
            .infer(GrayImage(64, 64, ByteArray(64 * 64) { 255.toByte() }))
        assertEquals(2, map.channels)
        assertEquals(1, map.classAt(0, 0))

        // 4 类会话：只验证规格能透传、输出被完整接收并合并。
        val segSpec = OmrModelSpec.SEG_NET.copy(patchSize = 64, outputChannels = 4)
        val seg = ThresholdSession2(segSpec)
        val segPre = OmrPreprocessor(segSpec, targetPixels = 64.0 * 64.0, step = 32)
        val segMap = OmrInference(seg, segPre)
            .infer(GrayImage(64, 64, ByteArray(64 * 64) { 0 }))
        assertEquals(4, segMap.channels)
        assertEquals(3, segMap.classAt(10, 10))
        assertEquals(4, segMap.classCounts().size)
    }

    /** 与 [ThresholdSession] 同构，但按 spec 的通道数把「类 = 阈值号 % 通道数」写进 one-hot。 */
    private class ThresholdSession2(override val spec: OmrModelSpec) : OmrInferenceSession {
        override fun run(input: OmrInputBatch): OmrSessionOutput {
            val w = spec.patchSize
            val c = spec.outputChannels
            val out = FloatArray(input.batch * w * w * c)
            for (b in 0 until input.batch) {
                for (y in 0 until w) {
                    for (x in 0 until w) {
                        val gray = input.valueAt(b, x, y, 0)
                        val cls = when {
                            c == 2 -> if (gray < 128) 0 else 1
                            gray == 255 -> 0
                            else -> 3
                        }
                        out[((b * w + y) * w + x) * c + cls] = 1f
                    }
                }
            }
            return OmrSessionOutput(input.batch, w, c, out)
        }
    }

    @Test
    fun constructorRejectsSessionPreprocessorSpecMismatch() {
        val session = ThresholdSession(OmrModelSpec.UNET_BIG.copy(patchSize = 32, outputChannels = 2))
        assertFailsWith<IllegalArgumentException> {
            OmrInference(session, OmrPreprocessor(OmrModelSpec.SEG_NET.copy(outputChannels = 2)))
        }
        // 只用会话规格构造是默认路径：预处理自动按会话 spec（256 窗口）来。
        val inference = OmrInference(session)
        val error = assertFailsWith<IllegalArgumentException> {
            val other = OmrPreprocessor(OmrModelSpec.SEG_NET)
            inference.inferPreprocessed(other.preprocess(patternedImage(64, 64)))
        }
        assertTrue(error.message!!.contains("不一致"))
    }

    private class RawSession(
        override val spec: OmrModelSpec,
        val produce: (OmrInputBatch) -> OmrSessionOutput,
    ) : OmrInferenceSession {
        override fun run(input: OmrInputBatch): OmrSessionOutput = produce(input)
    }

    private fun twoChannelSpec(): OmrModelSpec =
        OmrModelSpec.UNET_BIG.copy(patchSize = 32, outputChannels = 2)

    private fun fixture(): Pair<OmrPreprocessedPage, OmrPreprocessor> {
        val spec = twoChannelSpec()
        val pre = OmrPreprocessor(
            spec = spec,
            targetPixels = 64.0 * 64.0,
            step = 32,
            batchSize = 2,
        )
        return pre.preprocess(patternedImage(64, 64)) to pre
    }

    @Test
    fun sessionOutputShapeMismatchesAreRejectedWithClearMessages() {
        val (page, pre) = fixture()
        val spec = page.spec
        val w = spec.patchSize
        val c = spec.outputChannels
        fun valid(input: OmrInputBatch) = OmrSessionOutput(
            input.batch, w, c, FloatArray(input.batch * w * w * c),
        )

        val badBatch = RawSession(spec) { input -> valid(input).copy(batch = input.batch + 1) }
        val e1 = assertFailsWith<IllegalArgumentException> {
            OmrInference(badBatch, pre).inferPreprocessed(page)
        }
        assertTrue(e1.message!!.contains("batch="), "应报 batch 不符：${e1.message}")

        val badWindow = RawSession(spec) { input -> valid(input).copy(window = w - 1) }
        assertTrue(assertFailsWith<IllegalArgumentException> {
            OmrInference(badWindow, pre).inferPreprocessed(page)
        }.message!!.contains("窗口"))

        val badChannels = RawSession(spec) { input -> valid(input).copy(channels = c + 1) }
        assertTrue(assertFailsWith<IllegalArgumentException> {
            OmrInference(badChannels, pre).inferPreprocessed(page)
        }.message!!.contains("通道"))

        val badLength = RawSession(spec) { input ->
            OmrSessionOutput(input.batch, w, c, FloatArray(input.batch * w * w * c - 1))
        }
        assertTrue(assertFailsWith<IllegalArgumentException> {
            OmrInference(badLength, pre).inferPreprocessed(page)
        }.message!!.contains("输出长度"))
    }

    @Test
    fun sessionExceptionPropagatesAndMissingCoverageIsDetected() {
        val (page, pre) = fixture()
        val spec = page.spec
        val boom = RawSession(spec) { throw IllegalStateException("ort boom") }
        val error = assertFailsWith<IllegalStateException> {
            OmrInference(boom, pre).inferPreprocessed(page)
        }
        assertSame("ort boom", error.message)

        // 窗口位置被改到两个对角（数据类可被伪造），会话输出形状自洽但页面中间留下覆盖洞：
        // 合并阶段必须发现，不能把未覆盖区域悄悄当背景。
        val w = spec.patchSize
        val c = spec.outputChannels
        val valid = RawSession(spec) { input ->
            OmrSessionOutput(input.batch, w, c, FloatArray(input.batch * w * w * c))
        }
        val holed = page.copy(
            positions = listOf(PatchPosition(0, 0), PatchPosition(32, 32)),
            batches = listOf(page.batches.first().copy(batch = 2)),
        )
        val coverage = assertFailsWith<IllegalStateException> {
            OmrInference(valid, pre).inferPreprocessed(holed)
        }
        assertTrue(coverage.message!!.contains("没有被任何窗口覆盖"), "应报覆盖洞：${coverage.message}")
    }

    @Test
    fun inputBatchMismatchInPreprocessedPageIsRejected() {
        val (page, _) = fixture()
        val spec = page.spec
        val session = RawSession(spec) { input ->
            OmrSessionOutput(input.batch, spec.patchSize, spec.outputChannels, FloatArray(input.batch * spec.patchSize * spec.patchSize * spec.outputChannels))
        }
        // 伪造一个规格不一致的页面（正常路径由 preprocessor 生成，但数据类可被构造）。
        val forged = page.copy(spec = spec.copy(id = "other"))
        val error = assertFailsWith<IllegalArgumentException> {
            OmrInference(session, OmrPreprocessor(spec)).inferPreprocessed(forged)
        }
        assertTrue(error.message!!.contains("不一致"))
    }
}
