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

    private fun syntheticUnetMap(width: Int, height: Int): OmrClassMap {
        val ids = ByteArray(width * height)
        val probabilities = FloatArray(width * height * 3)
        fun mark(x: Int, y: Int, channel: Int, probability: Float) {
            val index = y * width + x
            ids[index] = channel.toByte()
            probabilities[index * 3 + channel] = probability
        }
        // 4 个五线谱系统，行距 12、线厚 2，横贯页面；加 100 个 4×4 的符号小方块。
        for (system in 0 until 4) {
            val baseY = 300 + system * 300
            for (line in 0 until 5) {
                val y0 = baseY + line * 12
                for (y in y0 until y0 + 2) {
                    for (x in 100 until width - 100) mark(x, y, OmrUnetChannel.STAFFLINE, 0.9f)
                }
            }
            for (k in 0 until 25) {
                val x0 = 200 + k * 50
                val y0 = baseY + 40
                for (y in y0 until y0 + 4) {
                    for (x in x0 until x0 + 4) mark(x, y, OmrUnetChannel.SYMBOL, 0.8f)
                }
            }
        }
        return OmrClassMap(width, height, 3, ids, probabilities, 1)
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

        // 连通域提取：同样在 1612×2280 的 unet 类别图上测。
        val width = 1612 - 40 // 取个稍小的页面以保持整数布局简单（w=1572）
        val map = syntheticUnetMap(width, 2280)
        val extractor = OmrShapeExtractor()
        val warm = extractor.extractUnet(map)
        val blobTimes = mutableListOf<Long>()
        var last = warm
        repeat(5) {
            val t0 = System.nanoTime()
            last = extractor.extractUnet(map)
            blobTimes += System.nanoTime() - t0
        }
        blobTimes.sort()
        println(
            "BENCH blob-extract: ${map.width}x${map.height} staffBlobs=${last.staffLines.size} " +
                "symbolBlobs=${last.symbols.size} ms=" + blobTimes.joinToString(",") { "%.1f".format(it / 1_000_000.0) },
        )
    }
}
