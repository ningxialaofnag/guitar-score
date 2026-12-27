package com.guitarscore.app.omr

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * M4：产品 App 只能从现有识别入口进入新识别运行时。旧大模型识别、旧适配器与
 * 旧识别模型配置不能再随生产源集编译出可进入的入口。
 */
class RecognitionEntryReplacementGuardTest {
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "docs/recognition-v2.1/REPLACEMENT-CLOSURE-PLAN.md").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根，无法检查识别生产入口")
    }

    private fun productionSources(): List<File> {
        val src = File(repoRoot(), "ios/app/src")
        return listOf("commonMain", "iosMain", "androidMain", "jvmMain").flatMap { set ->
            File(src, set).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }
    }

    @Test
    fun productionHasNoLegacyRecognitionOrOldModelConfigEntry() {
        val oldAdapter = File(
            repoRoot(),
            "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt",
        )
        assertFalse(oldAdapter.exists(), "旧 LlmOmrAdapter 不应再留在产品源集")

        val forbidden = listOf(
            "recognizeWithLlm",
            "LlmOmrAdapter",
            "LlmRecognitionEngine",
            "ModelProviderScreen",
            "llm-provider.json",
            "GUITAR_SCORE_LLM_CONFIG",
            "--model-config",
            "识别模型与 API Key",
        )
        for (file in productionSources()) {
            val text = file.readText()
            for (symbol in forbidden) {
                assertFalse(
                    text.contains(symbol),
                    "${file.relativeTo(repoRoot())} 仍引用旧识别/旧模型配置：$symbol",
                )
            }
        }
    }

    @Test
    fun everyRecognitionPageCallFunnelsIntoNewRecognitionRuntime() {
        val sources = productionSources()
        val pageCalls = sources.sumOf { file ->
            Regex("""recognizePickedFile\(""").findAll(file.readText()).count()
        }
        assertEquals(3, pageCalls, "生产源集中应只有识别函数声明和 App 的两条调用")

        val app = File(
            repoRoot(),
            "ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt",
        ).readText()
        assertEquals(
            2,
            Regex("""recognizePickedFile\(""").findAll(app).count(),
            "App 只能保留单页识别和队列任务两条调用；全部来源入口都先汇入它们",
        )
        assertTrue(app.contains("startRecognition(result.file, 0, stopAtQualityGate = true)"))
        assertTrue(app.contains("pickRecognitionSource(RecognitionSource.FILE)"))
        assertTrue(app.contains("retryQueueJob(id: String)"))
        assertTrue(app.contains("ensureQueueWorker()"))

        val runtimeCalls = sources.sumOf { file ->
            Regex("""NewRecognitionRuntime\.recognize\(""").findAll(file.readText()).count()
        }
        assertEquals(1, runtimeCalls, "只有 recognizePickedFile 可以调用新识别运行时")
        val onlyRuntimeCaller = sources.single {
            it.readText().contains("NewRecognitionRuntime.recognize(")
        }
        assertTrue(onlyRuntimeCaller.name == "OmrProofreading.kt")
        assertTrue(onlyRuntimeCaller.readText().contains("suspend fun recognizePickedFile("))
    }
}
