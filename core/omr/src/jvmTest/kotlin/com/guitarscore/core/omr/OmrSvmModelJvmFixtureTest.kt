package com.guitarscore.core.omr

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 用真实的 oemer SVM 权重（导出为 GSVM 后）验证 Kotlin 推理与 sklearn 预测逐例一致。
 *
 * 权重不进仓库（许可见 docs/handoff/oemer-spike.md §6）。本地运行方式：
 *
 *   /tmp/omrvenv/bin/python core/omr/models/export_gsvm.py \
 *     --models-dir core/omr/models/sklearn_models --out-dir /tmp/gsvm \
 *     --cases 64 --seed 12345 --verify
 *   OMR_GSVM_FIXTURES=/tmp/gsvm JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*OmrSvmModelJvmFixtureTest*' --info
 *
 * 目录里需要 `<name>.gsvm` 与 exporter 生成的 `<name>.cases.tsv`（expected label 来自
 * sklearn `model.predict`；特征由固定 LCG 生成，Kotlin 侧逐字节复现）。没有目录时直接跳过。
 */
class OmrSvmModelJvmFixtureTest {

    private val modelNames = listOf("clef", "rests", "rests_above8", "sfn")

    @Test
    fun kotlinSvmPredictionsMatchSklearnOnRealModels() {
        val dirPath = System.getenv("OMR_GSVM_FIXTURES") ?: return
        val dir: Path = Paths.get(dirPath)
        if (!Files.isDirectory(dir)) return

        var checked = 0
        var totalCases = 0
        for (name in modelNames) {
            val modelFile = dir.resolve("$name.gsvm")
            val casesFile = dir.resolve("$name.cases.tsv")
            if (!Files.isRegularFile(modelFile) || !Files.isRegularFile(casesFile)) continue
            val modelBytes = Files.readAllBytes(modelFile)
            val decodeStartNs = System.nanoTime()
            val model = OmrSvmModel.decode(modelBytes)
            val decodeMs = (System.nanoTime() - decodeStartNs) / 1_000_000.0
            val lines = Files.readAllLines(casesFile).filter { it.isNotBlank() }
            val header = Regex("seed=(\\d+) cases=(\\d+) dims=(\\d+)").find(lines.first())
                ?: error("$casesFile 头部格式不对：${lines.first()}")
            val seed = header.groupValues[1].toInt()
            val cases = header.groupValues[2].toInt()
            val dims = header.groupValues[3].toInt()
            assertEquals(model.featureSize, dims, "$name featureSize")
            val expected = lines.drop(1)
            assertEquals(cases, expected.size, "$name 用例数")

            var state = seed and 0x7fffffff
            var predictNs = 0L
            for (case in 0 until cases) {
                val features = DoubleArray(dims) {
                    state = ((state.toLong() * 1103515245L + 12345L) and 0x7fffffffL).toInt()
                    ((state shr 16) and 0xFF).toDouble()
                }
                val startNs = System.nanoTime()
                val prediction = model.predict(features)
                predictNs += System.nanoTime() - startNs
                assertEquals(expected[case], prediction.label, "$name case #$case")
            }
            checked++
            totalCases += cases
            val avgPredictMs = predictNs / 1_000_000.0 / cases
            println(
                "gsvm fixture $name: ${modelBytes.size} B / decode ${"%.1f".format(decodeMs)} ms / " +
                    "predict 平均 ${"%.2f".format(avgPredictMs)} ms / $cases/$cases 与 sklearn 一致（${model.classNames}）",
            )
        }
        assertTrue(checked > 0, "OMR_GSVM_FIXTURES=$dirPath 下没有找到 .gsvm/.cases.tsv")
        println("gsvm fixture total: $checked 个模型 / $totalCases 个用例全部一致")
    }
}
