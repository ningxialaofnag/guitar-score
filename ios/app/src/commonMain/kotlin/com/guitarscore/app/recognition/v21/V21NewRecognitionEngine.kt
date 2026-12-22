package com.guitarscore.app.recognition.v21

import com.guitarscore.app.llm.currentLlmModelConfig
import com.guitarscore.app.omr.DecodedPageImage
import com.guitarscore.app.omr.NewRecognitionEngine
import com.guitarscore.app.omr.NewRecognitionFailedException
import com.guitarscore.app.omr.NewRecognitionPageDraft
import com.guitarscore.app.omr.PageInspection
import com.guitarscore.app.omr.PageQualityReport
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.core.recognition.identify.PitchLinePromptFactory
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.llmomr.ModelConfig
import kotlin.time.Clock

/**
 * 真实产品入口使用的新识别引擎（M1）：解码页 → v2.1 S1 → 新 S2 宿主执行器 → LineResult。
 *
 * 不读取旧 `LlmRecognitionEngine` 的任何输出，失败时不改调旧识别。当前 S2 提示词仍是
 * 已登记的 `milestone_pitch_only` 行结果；节奏/声部等语义由适配层显式占位，不能把本
 * 引擎的输出当成 K1–K6 或完整乐谱准确率。真实模型/端点/推理档来自现有应用私有配置。
 */
internal class V21NewRecognitionEngine(
    private val configProvider: () -> ModelConfig = { currentLlmModelConfig() },
    private val transportProvider: (ModelConfig) -> RecognitionModelTransport = { currentV21ModelTransport(it) },
    private val clock: S2HostUtcClock = S2HostUtcClock { Clock.System.now().toString() },
) : NewRecognitionEngine {
    override suspend fun recognize(
        file: PickedRecognitionFile,
        pageIndex: Int,
        pageCount: Int,
        decoded: DecodedPageImage,
        onProgress: (String) -> Unit,
    ): NewRecognitionPageDraft {
        val inspection = PageInspection(file, pageIndex, pageCount, decoded, PageQualityReport.EMPTY)
        onProgress("新识别：校正、裁切、分行")
        val s1 = S1RealPageProducer.produce(inspection)
        val manifest = s1.outcome.manifest
        if (manifest.quality.status == "skipped") {
            throw NewRecognitionFailedException("新识别：页面没有可识别的五线谱系统")
        }
        if (manifest.quality.status != "pass") {
            val details = manifest.quality.checks
                .filter { it.status != "pass" }
                .mapNotNull { it.message ?: it.name }
                .joinToString("；")
            throw NewRecognitionFailedException(
                "新识别：页面质量检查未通过" + if (details.isBlank()) "" else "（$details）",
            )
        }
        if (manifest.systems.isEmpty()) {
            throw NewRecognitionFailedException("新识别：页面没有切出任何谱表行")
        }
        onProgress("新识别：逐行读取（${manifest.systems.size} 行）")
        val config = configProvider()
        val model = S2HostModelIdentity(
            modelId = config.model,
            modelVersion = null,
            reasoningEffort = config.initialEffort.wire,
        )
        val executor = S2HostPageExecutor(
            transport = transportProvider(config),
            promptFactory = PitchLinePromptFactory(),
            model = model,
            clock = clock,
        )
        return when (val run = executor.recognizePage(s1)) {
            is S2HostPageRun.Completed -> {
                val noteCount = run.lines.sumOf { line ->
                    line.measures.sumOf { m -> m.events.count { it.kind == "note" && !it.rest } }
                }
                onProgress("新识别完成：${run.lines.size} 行 / $noteCount 个音")
                NewRecognitionPageDraft(
                    lines = run.lines,
                    manifest = manifest,
                    warnings = listOf(
                        "新识别 v2.1 S1→S2 音高里程碑；模型=${config.model}；${run.lines.size} 行 / $noteCount 个音",
                        "新识别未接 S3/S4/S5 页证据与整谱装配，本次不宣称完整乐谱准确率",
                    ),
                )
            }
            is S2HostPageRun.Failed -> throw NewRecognitionFailedException(
                "新识别在 ${run.failure.systemId} 行失败（${run.failure.kind}）：${run.failure.message}",
            )
            is S2HostPageRun.NotStarted -> throw NewRecognitionFailedException(
                "新识别未开始（${run.reason}）" + if (run.detail.isNullOrBlank()) "" else "：${run.detail}",
            )
        }
    }
}
