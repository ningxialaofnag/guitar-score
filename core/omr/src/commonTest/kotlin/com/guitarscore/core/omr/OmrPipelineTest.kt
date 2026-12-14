package com.guitarscore.core.omr

import com.guitarscore.contract.PitchStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.math.abs

class OmrPipelineTest {

    private fun noopInference(spec: OmrModelSpec): OmrInference {
        val session = object : OmrInferenceSession {
            override val spec: OmrModelSpec = spec
            override fun run(input: OmrInputBatch): OmrSessionOutput =
                error("postprocess 测试不应调用模型会话")
        }
        return OmrInference(session, OmrPreprocessor(spec, targetPixels = 64.0 * 64.0, step = 16, batchSize = 2))
    }

    private fun backgroundSession(spec: OmrModelSpec): Pair<OmrInferenceSession, IntArray> {
        val calls = IntArray(1)
        val session = object : OmrInferenceSession {
            override val spec: OmrModelSpec = spec
            override fun run(input: OmrInputBatch): OmrSessionOutput {
                calls[0]++
                val w = spec.patchSize
                val c = spec.outputChannels
                val out = FloatArray(input.batch * w * w * c)
                val pixels = input.batch.toLong() * w * w
                var i = 0L
                while (i < pixels) {
                    out[(i * c).toInt()] = 1f
                    i++
                }
                return OmrSessionOutput(input.batch, w, c, out)
            }
        }
        return session to calls
    }

    private fun classMap(
        width: Int,
        height: Int,
        channels: Int,
        background: Int = 0,
        paint: (Mx) -> Unit,
    ): OmrClassMap {
        val ids = ByteArray(width * height) { background.toByte() }
        val m = Mx(ids, width, height)
        paint(m)
        val probs = FloatArray(width * height * channels)
        for (i in 0 until width * height) {
            probs[i * channels + (ids[i].toInt() and 0xFF)] = 1f
        }
        return OmrClassMap(width, height, channels, ids, probs, 1)
    }

    private class Mx(val ids: ByteArray, val width: Int, val height: Int) {
        fun rect(channel: Int, left: Int, top: Int, right: Int, bottom: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
                    require(x in 0 until width && y in 0 until height) { "测试矩形越界：($x,$y)" }
                    ids[y * width + x] = channel.toByte()
                }
            }
        }
    }

    private fun syntheticLayout(): PageLayout {
        val system = StaffSystem(
            index = 0,
            kind = StaffKind.NOTATION,
            lines = (0 until 5).map { StaffLine(50.0 + it * 10.0, 1) },
            linePitchPx = 10.0,
            band = PixelRect(0, 25, 200, 115),
        )
        return PageLayout(
            pageWidth = 200,
            pageHeight = 140,
            systems = listOf(system),
            warnings = emptyList(),
        )
    }

    private fun syntheticLineImage(): GrayImage {
        val width = 200
        val height = 240
        val pixels = ByteArray(width * height) { 255.toByte() }
        fun hline(y: Int) {
            for (x in 0 until width) pixels[y * width + x] = 0
        }
        for (y in listOf(20, 28, 36, 44, 52)) hline(y) // 五线谱系统
        for (y in listOf(120, 124, 128, 132, 136, 140)) hline(y) // 六线 TAB 系统
        return GrayImage(width, height, pixels)
    }

    @Test
    fun postprocessBuildsNotesRhythmMeasuresFromClassMaps() {
        val layout = syntheticLayout()
        val unetMap = classMap(200, 140, 3) { }
        val segMap = classMap(200, 140, 4) { m ->
            // 第一个符头（实心）贴顶线 + 简单符干 → 四分音符
            m.rect(OmrSegChannel.NOTEHEAD, 38, 48, 43, 53)
            m.rect(OmrSegChannel.STEM_REST_BARLINE, 43, 45, 45, 85)
            // 小节线：覆盖整组谱线，细竖线
            m.rect(OmrSegChannel.STEM_REST_BARLINE, 100, 50, 102, 90)
            // 小节线后的第二个符头 + 符干
            m.rect(OmrSegChannel.NOTEHEAD, 128, 48, 133, 53)
            m.rect(OmrSegChannel.STEM_REST_BARLINE, 133, 45, 135, 85)
        }
        val recognizer = OmrPageRecognizer(
            unetInference = noopInference(OmrModelSpec.UNET_BIG.copy(outputChannels = 3)),
            segInference = noopInference(OmrModelSpec.SEG_NET.copy(outputChannels = 4)),
        )

        val reading = recognizer.postprocess(layout, layout, unetMap, segMap)

        assertEquals(1, reading.barlines.size)
        assertEquals(2, reading.measures.measureCount(0))
        assertEquals(2, reading.notes.size)
        assertEquals(2, reading.rhythms.size)
        assertEquals(listOf(0, 1), reading.notes.map { it.measureIndex }, "小节线前后应分属小节 0/1")

        val first = reading.notes[0]
        assertEquals(PitchStep.F, first.pitch?.step)
        assertEquals(5, first.pitch?.octave)
        assertEquals(0, first.pitch?.alter)
        assertEquals(65, first.soundingMidi, "吉他高音谱号顶线 F5 发 F4")
        assertNull(first.accidental)
        assertTrue(!first.accidentalInherited)
        assertEquals(65, reading.notes[1].soundingMidi)

        assertEquals(OmrNoteheadFill.SOLID, reading.rhythms[0].fill)
        assertEquals(OmrNoteValue.QUARTER, reading.rhythms[0].value)
        assertEquals(OmrNoteValue.QUARTER, reading.rhythms[1].value)
        assertTrue(reading.rests.isEmpty(), "未注入休止符检测器时为空")
        assertTrue(reading.symbols.isEmpty())
        assertNull(reading.symbolReading, "未注入符号分类器时为 null")
        assertTrue(reading.warnings.isEmpty())
    }

    @Test
    fun recognizeBlanksTabSystemsBeforeNotationInference() {
        val image = syntheticLineImage()
        val source = detectPageLayout(image)
        assertEquals(2, source.systems.size, "原图应同时切出五线谱与 TAB：${source.systems}")
        assertEquals(1, source.notationSystems().size)
        assertEquals(1, source.tabSystems().size)

        val unetSpec = OmrModelSpec.UNET_BIG.copy(patchSize = 64, outputChannels = 3)
        val segSpec = OmrModelSpec.SEG_NET.copy(patchSize = 64, outputChannels = 4)
        val (unetSession, unetCalls) = backgroundSession(unetSpec)
        val (segSession, segCalls) = backgroundSession(segSpec)
        val target = 200.0 * 240.0
        val recognizer = OmrPageRecognizer(
            unetInference = OmrInference(unetSession, OmrPreprocessor(unetSpec, targetPixels = target, step = 32, batchSize = 4)),
            segInference = OmrInference(segSession, OmrPreprocessor(segSpec, targetPixels = target, step = 32, batchSize = 4)),
        )

        val reading = recognizer.recognize(image)

        assertTrue(unetCalls[0] > 0, "unet 会话应被调用")
        assertTrue(segCalls[0] > 0, "seg 会话应被调用")
        assertEquals(1, reading.layout.systems.size, "涂白 TAB 后模型页面只剩五线谱系统")
        assertEquals(1, reading.layout.notationSystems().size)
        assertTrue(reading.layout.tabSystems().isEmpty())
        assertEquals(0, reading.notes.size)
        assertEquals(0, reading.barlines.size)
        assertTrue(reading.warnings.any { it.contains("TAB") }, "跳过的 TAB 必须在 warnings 中说明：${reading.warnings}")
        assertNull(reading.symbolReading)
        assertTrue(reading.rests.isEmpty())
    }

    @Test
    fun rejectsMismatchedClassMapsAndInsufficientChannels() {
        val layout = syntheticLayout()
        val unet = noopInference(OmrModelSpec.UNET_BIG.copy(outputChannels = 3))
        val seg = noopInference(OmrModelSpec.SEG_NET.copy(outputChannels = 4))
        val recognizer = OmrPageRecognizer(unet, seg)

        assertFailsWith<IllegalArgumentException> {
            recognizer.postprocess(
                layout,
                layout,
                classMap(200, 140, 3) { },
                classMap(100, 100, 4) { },
            )
        }
        assertFailsWith<IllegalArgumentException> {
            recognizer.postprocess(
                layout,
                layout,
                classMap(100, 100, 3) { },
                classMap(200, 140, 4) { },
            )
        }

        val badUnet = noopInference(OmrModelSpec.UNET_BIG.copy(outputChannels = 2))
        assertFailsWith<IllegalArgumentException> { OmrPageRecognizer(badUnet, seg) }
        val badSeg = noopInference(OmrModelSpec.SEG_NET.copy(outputChannels = 3))
        assertFailsWith<IllegalArgumentException> { OmrPageRecognizer(unet, badSeg) }
        assertFailsWith<IllegalArgumentException> {
            recognizer.postprocess(
                layout,
                layout,
                classMap(200, 140, 2) { },
                classMap(200, 140, 4) { },
            )
        }
    }

    private fun lineRecognizer(deskewer: OmrDeskewer? = OmrDeskewer()): Pair<OmrPageRecognizer, IntArray> {
        val unetSpec = OmrModelSpec.UNET_BIG.copy(patchSize = 64, outputChannels = 3)
        val segSpec = OmrModelSpec.SEG_NET.copy(patchSize = 64, outputChannels = 4)
        val (unetSession, unetCalls) = backgroundSession(unetSpec)
        val (segSession, _) = backgroundSession(segSpec)
        val target = 200.0 * 240.0
        val recognizer = OmrPageRecognizer(
            unetInference = OmrInference(unetSession, OmrPreprocessor(unetSpec, targetPixels = target, step = 32, batchSize = 4)),
            segInference = OmrInference(segSession, OmrPreprocessor(segSpec, targetPixels = target, step = 32, batchSize = 4)),
            deskewer = deskewer,
        )
        return recognizer to unetCalls
    }

    @Test
    fun recognizeLeavesStraightPageUntouchedByDefaultDeskew() {
        val image = syntheticLineImage()
        val (recognizer, _) = lineRecognizer()
        val reading = recognizer.recognize(image)
        assertEquals(0.0, reading.skewAngleDegrees, "平直页面估计角度应为 0")
        assertTrue(!reading.deskewApplied, "平直页面不应重采样")
        assertTrue(reading.warnings.none { it.contains("倾斜") }, "不应有倾斜警告：${reading.warnings}")
        assertEquals(2, reading.sourceLayout.systems.size, "原图五线谱 + TAB 都应切出")
    }

    @Test
    fun recognizeCorrectsTiltedPageBeforeLayout() {
        val tilted = GrayImageRotator.rotate(syntheticLineImage(), 2.0)
        val (recognizer, _) = lineRecognizer()
        val reading = recognizer.recognize(tilted)
        assertTrue(reading.deskewApplied, "倾斜 +2° 的页面应触发校正")
        assertTrue(abs(reading.skewAngleDegrees - 2.0) <= 0.3, "估计角度应接近 2°：${reading.skewAngleDegrees}")
        assertTrue(reading.warnings.any { it.contains("倾斜") && it.contains("已校正") }, "warnings 应说明已校正：${reading.warnings}")
        assertEquals(2, reading.sourceLayout.systems.size, "校正后仍应切出五线谱 + TAB 两个系统")
        assertEquals(1, reading.sourceLayout.notationSystems().size)
        assertEquals(0, reading.notes.size, "背景类别图不应产生音符")
    }

    @Test
    fun deskewerCanBeDisabledToMatchLegacyBehavior() {
        val tilted = GrayImageRotator.rotate(syntheticLineImage(), 2.0)
        val (recognizer, _) = lineRecognizer(deskewer = null)
        val reading = recognizer.recognize(tilted)
        assertTrue(!reading.deskewApplied)
        assertEquals(0.0, reading.skewAngleDegrees)
        assertTrue(reading.warnings.none { it.contains("倾斜") })
    }

}
