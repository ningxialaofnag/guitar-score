package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OmrRunOptionsTest {

    private val spec = OmrModelSpec.UNET_BIG.copy(patchSize = 32, outputChannels = 2)

    private fun image(): GrayImage =
        GrayImage(80, 80, ByteArray(80 * 80) { i -> ((i % 80) * 3 + (i / 80) * 5).toByte() })

    private fun preprocessor(): OmrPreprocessor = OmrPreprocessor(
        spec = spec,
        targetPixels = 80.0 * 80.0,
        step = 16,
        batchSize = 3,
    )

    private class CountingSession(
        override val spec: OmrModelSpec,
        private val onRun: (Int) -> Unit = {},
    ) : OmrInferenceSession {
        var calls = 0

        override fun run(input: OmrInputBatch): OmrSessionOutput {
            calls++
            onRun(calls)
            val w = spec.patchSize
            val c = spec.outputChannels
            return OmrSessionOutput(input.batch, w, c, FloatArray(input.batch * w * w * c) { 0.5f })
        }
    }

    @Test
    fun cancelledBeforeStartSkipsPreprocessingAndSession() {
        val session = CountingSession(spec)
        val inference = OmrInference(session, preprocessor())
        val error = assertFailsWith<OmrInferenceCancelledException> {
            inference.infer(image(), OmrRunOptions(isCancelled = { true }))
        }
        assertEquals(0, session.calls)
        assertEquals(true, error.message?.contains("预处理前"), "应报告取消阶段：${error.message}")
    }

    @Test
    fun cancellationStopsBetweenBatches() {
        var cancelled = false
        // 第 1 批跑完后置为已取消：批次后的检查应抛出，绝不再调用会话。
        val session = CountingSession(spec) { call -> if (call == 1) cancelled = true }
        val inference = OmrInference(session, preprocessor())
        val error = assertFailsWith<OmrInferenceCancelledException> {
            inference.infer(image(), OmrRunOptions(isCancelled = { cancelled }))
        }
        assertEquals(1, session.calls, "第一批之后不再调用会话")
        assertEquals(true, error.message?.contains("第 1 批之后"), "应报告取消阶段：${error.message}")
    }

    @Test
    fun timeoutIsCheckedWithInjectedClockAroundBatches() {
        var now = 0L
        val session = CountingSession(spec) { now += 600 }
        val inference = OmrInference(session, preprocessor())
        val error = assertFailsWith<OmrInferenceTimeoutException> {
            inference.infer(
                image(),
                OmrRunOptions(timeoutMillis = 1000, clockMillis = { now }),
            )
        }
        assertEquals(2, session.calls, "第二批跑完后发现超时，第三批不能再跑")
        assertEquals(1000, error.timeoutMillis)
        assertEquals(1200, error.elapsedMillis)
        assertEquals(true, error.message?.contains("超时"))
    }

    @Test
    fun generousTimeoutCompletesAllBatches() {
        val session = CountingSession(spec)
        val inference = OmrInference(session, preprocessor())
        val map = inference.infer(image(), OmrRunOptions(timeoutMillis = 60_000))
        assertEquals(80, map.width)
        assertEquals(80, map.height)
        assertEquals(6, session.calls)
    }

    @Test
    fun inferPreprocessedAlsoHonorsCancellation() {
        val session = CountingSession(spec)
        val inference = OmrInference(session, preprocessor())
        val page = preprocessor().preprocess(image())
        assertFailsWith<OmrInferenceCancelledException> {
            inference.inferPreprocessed(page, OmrRunOptions(isCancelled = { true }))
        }
        assertEquals(0, session.calls)
    }

    @Test
    fun rejectsInvalidOptions() {
        assertFailsWith<IllegalArgumentException> { OmrRunOptions(timeoutMillis = 0) }
        assertFailsWith<IllegalArgumentException> { OmrRunOptions(timeoutMillis = -5) }
        assertFailsWith<IllegalArgumentException> { OmrInferenceTimeoutException(0, 0) }
    }
}
