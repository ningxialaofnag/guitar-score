package com.guitarscore.tools.omronnx

import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.OmrClassMap
import com.guitarscore.core.omr.OmrInference
import com.guitarscore.core.omr.OmrModelSpec
import com.guitarscore.core.omr.OmrNotatedNote
import com.guitarscore.core.omr.OmrPageReading
import com.guitarscore.core.omr.OmrPageRecognizer
import com.guitarscore.core.omr.OmrRestDetector
import com.guitarscore.core.omr.OmrSvmModel
import com.guitarscore.core.omr.OmrSymbolClassifier
import com.guitarscore.core.omr.StaffKind

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 真实模型端到端：onnxruntime JVM 适配器 + 整页五线谱管线（T-0507）。
 *
 * 识别范围只有五线谱（详细方案 v1.3 §6.3.1）：页面上的 TAB 系统只被涂白并写入 warnings，
 * 不识别、不采用。
 *
 * 需要三套外置数据（都不进仓库）：
 * - `OMR_ONNX_MODELS`：含 unet_big/model.onnx 与 seg_net/model.onnx 的目录；
 * - `OMR_LAYOUT_FIXTURES`：真实页面 PNG（lagrima-p1.png、sor-op60-real.png）；
 * - `OMR_GSVM_FIXTURES`：由 export_gsvm.py 导出的 4 个 .gsvm 分类器。
 *
 * 运行（单页约 2 分钟，CPUExecutionProvider）：
 * ```
 * OMR_ONNX_MODELS=core/omr/models OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png \
 *   OMR_GSVM_FIXTURES=/tmp/gsvm JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *   ./gradlew :core:omr:jvmTest --tests '*OmrOnnxRealPageJvmFixtureTest*' --info
 * ```
 *
 * 断言只检查**结构性不变量**（五线谱系统确实解出了音符、小节号合法、节奏与音符一一对应、
 * 原图 TAB 不进入识别）；质量基线（音符数、符号分类等）记录在 docs/handoff/omr-onnx.md，
 * 后续建 20 页真值集后再收紧为准确率断言（T-0008）。
 */
class OmrOnnxRealPageJvmFixtureTest {

    private data class Env(val models: Path, val pages: Path, val gsvm: Path)

    private fun env(): Env? {
        val models = System.getenv("OMR_ONNX_MODELS")?.let { Paths.get(it) } ?: return null
        val pages = System.getenv("OMR_LAYOUT_FIXTURES")?.let { Paths.get(it) } ?: return null
        val gsvm = System.getenv("OMR_GSVM_FIXTURES")?.let { Paths.get(it) } ?: return null
        if (!Files.isRegularFile(models.resolve("unet_big/model.onnx")) ||
            !Files.isRegularFile(models.resolve("seg_net/model.onnx")) ||
            !Files.isDirectory(pages) || !Files.isDirectory(gsvm)
        ) {
            return null
        }
        return Env(models, pages, gsvm)
    }

    private fun loadGray(file: Path): GrayImage {
        val image: BufferedImage = Files.newInputStream(file).use { ImageIO.read(it) }
            ?: error("无法解码图片：$file")
        val pixels = ByteArray(image.width * image.height)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val rgb = image.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                pixels[y * image.width + x] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
            }
        }
        return GrayImage(image.width, image.height, pixels)
    }

    private fun loadSvm(dir: Path, name: String): OmrSvmModel =
        OmrSvmModel.decode(Files.readAllBytes(dir.resolve("$name.gsvm")))

    @Test
    fun realPagesEndToEndWithRealOnnxModels() {
        val env = env() ?: return
        val symbolClassifier = OmrSymbolClassifier(
            clefModel = loadSvm(env.gsvm, "clef"),
            sfnModel = loadSvm(env.gsvm, "sfn"),
        )
        val restDetector = OmrRestDetector(
            restsModel = loadSvm(env.gsvm, "rests"),
            restsAbove8Model = loadSvm(env.gsvm, "rests_above8"),
        )
        val unet = OnnxRuntimeOmrSession.open(env.models.resolve("unet_big/model.onnx"), OmrModelSpec.UNET_BIG)
        val seg = OnnxRuntimeOmrSession.open(env.models.resolve("seg_net/model.onnx"), OmrModelSpec.SEG_NET)
        try {
            val recognizer = OmrPageRecognizer(
                unetInference = OmrInference(unet),
                segInference = OmrInference(seg),
                symbolClassifier = symbolClassifier,
                restDetector = restDetector,
            )
            var checked = 0
            for (name in listOf("lagrima-p1.png", "sor-op60-real.png")) {
                val file = env.pages.resolve(name)
                if (!Files.isRegularFile(file)) continue
                val image = loadGray(file)
                val startedNs = System.nanoTime()
                val reading = recognizer.recognize(image)
                val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
                val symbolCounts = reading.symbols.groupingBy { it.type }.eachCount()
                val restCounts = reading.rests.groupingBy { it.type }.eachCount()
                val valueCounts = reading.rhythms.groupingBy { it.value }.eachCount()
                val assigned = reading.notes.filter { it.systemIndex != null }
                println(
                    "onnx real-page $name: ${image.width}x${image.height}, ${elapsedMs} ms, " +
                        "notationSystems=${reading.layout.notationSystems().size}, " +
                        "skippedTabSystems=${reading.sourceLayout.tabSystems().size}, " +
                        "notes=${reading.notes.size} (assigned=${assigned.size}), " +
                        "measures=${reading.measures.barlines.size + reading.layout.systems.count { it.kind == StaffKind.NOTATION }}, " +
                        "symbols=$symbolCounts, rests=$restCounts, rhythms=$valueCounts",
                )
                println(
                    "onnx real-page $name notes per system: " +
                        reading.notes.groupingBy { it.systemIndex ?: -1 }.eachCount().toSortedMap(),
                )
                println(
                    "onnx real-page $name first notes: " +
                        reading.notes.take(16).mapIndexed { i, n ->
                            val p = n.pitch
                            "m${n.measureIndex}:${p?.step?.name ?: "?"}${p?.octave ?: ""}" +
                                "(midi=${n.soundingMidi}, ${reading.rhythms.getOrNull(i)?.value})"
                        }.joinToString(" "),
                )
                println(
                    "onnx real-page $name clef reading: " +
                        reading.symbolReading?.let { sr ->
                            sr.readings.toSortedMap().entries.joinToString(" ") { (idx, r) ->
                                "s$idx:${r.clef}/${r.keyFifths}"
                            }
                        },
                )
                // 结构性不变量：原图 TAB 不被识别；有定位到的音符；每个已定位音符有合法小节号；
                // 发声音高在 MIDI 合法范围；节奏与音符逐条对应；跳过的 TAB 在 warnings 里说明。
                assertTrue(reading.sourceLayout.tabSystems().isNotEmpty() || reading.sourceLayout.notationSystems().isNotEmpty())
                assertEquals(reading.rhythms.size, reading.notes.size, "$name 节奏数量应与音符数量一致")
                assertTrue(assigned.isNotEmpty(), "$name 真实页应解出音符")
                for (note in assigned) {
                    val measure = note.measureIndex
                    assertNotNull(measure, "$name 已定位音符缺少小节号")
                    assertTrue(measure >= 0, "$name 小节号非法：$measure")
                    val midi = note.soundingMidi
                    if (midi != null) assertTrue(midi in 0..127, "$name 发声音高超出 MIDI 范围：$midi")
                }
                if (reading.sourceLayout.tabSystems().isNotEmpty()) {
                    assertTrue(
                        reading.warnings.any { it.contains("TAB") && it.contains("未参与识别") },
                        "$name 应说明 TAB 系统不参与识别：${reading.warnings}",
                    )
                }
                checked++
            }
            assertTrue(checked > 0, "OMR_LAYOUT_FIXTURES=${env.pages} 下没有找到基准页")
        } finally {
            unet.close()
            seg.close()
        }
    }
}
