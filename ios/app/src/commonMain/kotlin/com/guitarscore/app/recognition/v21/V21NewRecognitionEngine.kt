package com.guitarscore.app.recognition.v21

import com.guitarscore.app.omr.DecodedPageImage
import com.guitarscore.app.omr.NewRecognitionEngine
import com.guitarscore.app.omr.NewRecognitionFailedException
import com.guitarscore.app.omr.NewRecognitionPageDraft
import com.guitarscore.app.omr.PageInspection
import com.guitarscore.app.omr.PageQualityReport
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.core.recognition.contracts.LineResult

/**
 * 真实产品入口使用的新识别引擎（M1 更正）：解码页 → v2.1 S1 → 已验证本地检测器
 * `copisteria/copista-28m+v12-geometry`（经本机宿主承载）→ 冻结严格 LineResult。
 *
 * 不再调用未验证的 S2 大模型提示词链路，也不读取旧大模型识别引擎的输出，
 * 失败时不改调旧识别。LineResult 仍是已登记的 `milestone_pitch_only` 音高里程碑：
 * 节奏/声部等语义由适配层显式占位，不能把本引擎的输出当成 K1–K6 或完整乐谱准确率。
 */
internal class V21NewRecognitionEngine(
    private val client: LocalRecognitionSystemClient = LocalRecognitionHostClient(),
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
        val identity = VERIFIED_LOCAL_DETECTOR_IDENTITY
        onProgress("新识别：本地检测器逐行读取（${manifest.systems.size} 行）")
        val lines = ArrayList<LineResult>(manifest.systems.size)
        for ((index, system) in manifest.systems.withIndex()) {
            val crop = s1.outcome.cropPngs[system.systemId]
                ?: throw NewRecognitionFailedException("新识别：系统 ${system.systemId} 缺少 S1 原始裁图")
            onProgress("新识别：本地检测器读取第 ${index + 1}/${manifest.systems.size} 行")
            val context = s1.outcome.dynamicsContextPngs[system.systemId]
            val fingerContext = s1.outcome.fingerContextPngs[system.systemId]
            val expressionContext = s1.outcome.expressionContextPngs[system.systemId]
            lines += try {
                client.recognizeSystem(
                    s1.manifestJson, system, crop, context, fingerContext, expressionContext,
                )
            } catch (e: NewRecognitionFailedException) {
                throw NewRecognitionFailedException(
                    "新识别在 ${system.systemId} 行失败: ${e.message}",
                )
            }
        }
        val noteCount = lines.sumOf { line ->
            line.measures.sumOf { m -> m.events.count { it.kind == "note" && !it.rest } }
        }
        onProgress("新识别完成：${lines.size} 行 / $noteCount 个音")
        return NewRecognitionPageDraft(
            lines = lines,
            manifest = manifest,
            warnings = listOf(
                "新识别：已验证本地检测器 ${identity.modelId}（${identity.modelVersion} / ${identity.protocolVersion}）；${lines.size} 行 / $noteCount 个音",
                "LineResult 仍是音高里程碑；节奏、声部、拍号等占位与不确定性按原契约保留，本次不宣称完整乐谱准确率",
            ),
        )
    }
}
