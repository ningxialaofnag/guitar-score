package com.guitarscore.core.omr

import kotlin.test.Test

/**
 * 合并层在真实页面尺寸上的耗时与内存口径（不是正确性测试，默认跳过）：
 *
 *   OMR_BENCH=1 JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*OmrInferenceJvmBenchTest*' --info
 *
 * 假会话按真实形状返回全零/均匀概率（不跑 ONNX），测的是「校验 → 累加 → 平均 → argmax」
 * 与分配 1612×2280 概率图的开销；真实模型耗时由平台侧 ORT 接入后另行测。
 */
class OmrInferenceJvmBenchTest {

    private class ConstSession(override val spec: OmrModelSpec) : OmrInferenceSession {
        var calls = 0
        override fun run(input: OmrInputBatch): OmrSessionOutput {
            calls++
            val w = spec.patchSize
            val c = spec.outputChannels
            val out = FloatArray(input.batch * w * w * c)
            // 非退化类别图：每个像素背景 0，其余类别均分（argmax 会稳定取类别 1）。
            var i = 0
            while (i < out.size) {
                out[i] = 0f
                val other = 1f / (c - 1)
                for (k in 1 until c) out[i + k] = other
                i += c
            }
            return OmrSessionOutput(input.batch, w, c, out)
        }
    }

    @Test
    fun measureRealPageMerge() {
        if (System.getenv("OMR_BENCH") != "1") return
        for (spec in listOf(OmrModelSpec.UNET_BIG, OmrModelSpec.SEG_NET)) {
            val image = GrayImage(1240, 1754, ByteArray(1240 * 1754) { 255.toByte() })
            val pre = OmrPreprocessor(spec)
            val page = pre.preprocess(image)
            val session = ConstSession(spec)
            val inference = OmrInference(session, pre)
            inference.inferPreprocessed(page) // 预热
            val times = mutableListOf<Long>()
            repeat(5) {
                session.calls = 0
                val t0 = System.nanoTime()
                val map = inference.inferPreprocessed(page)
                times += System.nanoTime() - t0
                check(map.width == page.scaledWidth)
            }
            times.sort()
            val mib = page.scaledWidth.toLong() * page.scaledHeight * spec.outputChannels * 4 / (1024 * 1024)
            println(
                "BENCH ${spec.id}: scaled=${page.scaledWidth}x${page.scaledHeight} " +
                    "positions=${page.positions.size} batches=${page.batches.size} calls=${session.calls} " +
                    "meanProbMap=${mib}MiB ms=" + times.joinToString(",") { "%.1f".format(it / 1_000_000.0) },
            )
        }
    }
}
