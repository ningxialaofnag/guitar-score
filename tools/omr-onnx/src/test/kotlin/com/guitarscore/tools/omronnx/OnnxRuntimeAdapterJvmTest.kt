package com.guitarscore.tools.omronnx

import com.guitarscore.core.omr.OmrInputBatch
import com.guitarscore.core.omr.OmrModelSpec

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 真实 onnxruntime JVM 适配器验证（T-0507）：用仓库外置的 oemer 两个 ONNX 模型跑真实推理。
 *
 *   OMR_ONNX_MODELS=core/omr/models JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*OnnxRuntimeAdapterJvmTest*' --info
 *
 * 输入为测试内固定 LCG 生成的 uint8 NHWC 批次（batch=2）；期望值来自 Python onnxruntime
 * 1.32.0 CPUExecutionProvider 对同一输入的输出（docs/handoff/omr-onnx.md §4），
 * 用于核对**张量布局、dtype、输入/输出名与数值搬运**，而不是模型准确率。
 * 没有模型目录时直接跳过（权重不进仓库，见 core/omr/models/FETCH.md）。
 */
class OnnxRuntimeAdapterJvmTest {

    private fun modelDir(): Path? {
        val raw = System.getenv("OMR_ONNX_MODELS") ?: return null
        val dir = Paths.get(raw)
        return if (Files.isRegularFile(dir.resolve("unet_big/model.onnx")) &&
            Files.isRegularFile(dir.resolve("seg_net/model.onnx"))
        ) {
            dir
        } else {
            null
        }
    }

    /** 与 Python 参考脚本同一 LCG：state = (state*1103515245 + 12345) & 0x7fffffff。 */
    private fun lcgBytes(seed: Int, count: Int): ByteArray {
        var state = seed and 0x7fffffff
        val out = ByteArray(count)
        for (i in 0 until count) {
            state = ((state.toLong() * 1103515245L + 12345L) and 0x7fffffffL).toInt()
            out[i] = ((state shr 16) and 0xFF).toByte()
        }
        return out
    }

    private fun runAndCheck(
        session: OnnxRuntimeOmrSession,
        spec: OmrModelSpec,
        reference: Reference,
    ) {
        val batch = 2
        val window = spec.patchSize
        val input = OmrInputBatch(spec, batch, window, lcgBytes(12345, batch * window * window * 3))
        val startedNs = System.nanoTime()
        val output = session.run(input)
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
        assertEquals(batch, output.batch)
        assertEquals(window, output.window)
        assertEquals(spec.outputChannels, output.channels)
        assertEquals(batch * window * window * spec.outputChannels, output.probabilities.size)

        // 每个像素的概率和为 1（softmax 输出）；容忍 float 误差。
        var minSum = Float.MAX_VALUE
        var maxSum = Float.MIN_VALUE
        for (i in 0 until batch * window * window) {
            var sum = 0f
            for (c in 0 until spec.outputChannels) sum += output.probabilities[i * spec.outputChannels + c]
            if (sum < minSum) minSum = sum
            if (sum > maxSum) maxSum = sum
            assertTrue(sum.isFinite(), "概率和不是有限数：$sum")
        }
        assertTrue(abs(minSum - 1f) < 0.01f && abs(maxSum - 1f) < 0.01f, "概率和偏离 1：$minSum..$maxSum")

        // 逐通道 argmax 计数与 Python 参考一致。
        val counts = IntArray(spec.outputChannels)
        for (i in 0 until batch * window * window) {
            var best = 0
            for (c in 1 until spec.outputChannels) {
                if (output.probabilities[i * spec.outputChannels + c] >
                    output.probabilities[i * spec.outputChannels + best]
                ) {
                    best = c
                }
            }
            counts[best]++
        }
        assertEquals(reference.argmaxCounts.toList(), counts.toList(), "${spec.id} argmax 计数")

        // 抽查具体像素的各通道概率（NHWC 下标换算）。
        for (sample in reference.samples) {
            for (c in sample.probabilities.indices) {
                val actual = output.valueAt(sample.batch, sample.x, sample.y, c)
                assertTrue(
                    abs(actual - sample.probabilities[c]) < 1e-4f,
                    "${spec.id} (${sample.batch},${sample.x},${sample.y}) ch$c: $actual vs ${sample.probabilities[c]}",
                )
            }
        }
        println(
            "onnx adapter ${spec.id}: batch=$batch window=$window in ${elapsedMs} ms, " +
                "argmax=${counts.contentToString()}, probSum=$minSum..$maxSum",
        )
    }

    @Test
    fun realModelsMatchPythonReference() {
        val dir = modelDir() ?: return
        OnnxRuntimeOmrSession.open(dir.resolve("unet_big/model.onnx"), OmrModelSpec.UNET_BIG).use { session ->
            runAndCheck(session, OmrModelSpec.UNET_BIG, UNET_REFERENCE)
        }
        OnnxRuntimeOmrSession.open(dir.resolve("seg_net/model.onnx"), OmrModelSpec.SEG_NET).use { session ->
            runAndCheck(session, OmrModelSpec.SEG_NET, SEG_REFERENCE)
        }
    }

    @Test
    fun openFailsForMissingModelOrWrongSpec() {
        val dir = modelDir() ?: return
        val missing = dir.resolve("unet_big/does-not-exist.onnx")
        assertTrue(
            runCatching { OnnxRuntimeOmrSession.open(missing, OmrModelSpec.UNET_BIG) }.isFailure,
            "不存在的模型应显式失败",
        )
        // 用 unet 模型配 seg 规格：窗口 288 与模型固定 256 不符，onnxruntime 会拒绝。
        OnnxRuntimeOmrSession.open(dir.resolve("unet_big/model.onnx"), OmrModelSpec.UNET_BIG).use { session ->
            val wrong = OmrInputBatch(OmrModelSpec.UNET_BIG, 1, 256, ByteArray(256 * 256 * 3) { 255.toByte() })
            val out = session.run(wrong)
            assertEquals(OmrModelSpec.UNET_BIG.outputChannels, out.channels)
            val mismatched = OmrInputBatch(OmrModelSpec.SEG_NET, 1, 288, ByteArray(288 * 288 * 3))
            assertTrue(
                runCatching { session.run(mismatched) }.isFailure,
                "规格不匹配的批次应被适配器拒绝",
            )
        }
    }

    private data class Sample(val batch: Int, val x: Int, val y: Int, val probabilities: List<Float>)

    private data class Reference(val argmaxCounts: IntArray, val samples: List<Sample>)

    private companion object {
        // Python onnxruntime 1.32.0 CPUExecutionProvider 对 seed=12345、batch=2 的参考输出
        // （2026-12-14 生成；见 docs/handoff/omr-onnx.md）。
        val UNET_REFERENCE = Reference(
            argmaxCounts = intArrayOf(123978, 1726, 5368),
            samples = listOf(
                Sample(0, 0, 0, listOf(0.769114f, 0.065185f, 0.165701f)),
                Sample(0, 123, 45, listOf(0.999596f, 0.000075f, 0.000329f)),
                Sample(0, 255, 255, listOf(0.880393f, 0.076831f, 0.042776f)),
                Sample(1, 7, 200, listOf(0.999923f, 0.000033f, 0.000044f)),
            ),
        )
        val SEG_REFERENCE = Reference(
            argmaxCounts = intArrayOf(165423, 246, 219, 0),
            samples = listOf(
                Sample(0, 0, 0, listOf(0.857634f, 0.088840f, 0.044388f, 0.009138f)),
                Sample(0, 123, 45, listOf(0.928845f, 0.053914f, 0.008351f, 0.008890f)),
                Sample(0, 255, 255, listOf(0.998561f, 0.000794f, 0.000361f, 0.000284f)),
                Sample(1, 7, 200, listOf(0.805886f, 0.056395f, 0.122715f, 0.015005f)),
                Sample(1, 287, 100, listOf(0.678128f, 0.210113f, 0.085897f, 0.025861f)),
            ),
        )
    }
}
