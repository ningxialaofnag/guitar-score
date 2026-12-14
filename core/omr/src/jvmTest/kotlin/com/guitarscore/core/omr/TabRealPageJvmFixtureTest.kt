package com.guitarscore.core.omr

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 用真实页面 PNG 验证 TAB 独立识别（只在本地有测试图时跑；CI 没有这些图，直接跳过）。
 *
 * 测试图不入库（出版谱有版权，见 docs/handoff/oemer-spike.md §9），运行方式：
 *
 *   OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*TabRealPageJvmFixtureTest*' --info
 *
 * 基线（2026-12-14，`sor-op60-real.png` 的 63 个品位数字用 PDF 文本层的
 * `CenturySchL-Bold` 字符坐标人工核对过真值，见 docs/handoff/omr-tab.md §5）：
 * - `sor-op60-real.png`（真实出版吉他谱页）：3 个 TAB 系统，品位数字 63 个全对、0 误检、无 pima；
 * - `lagrima-p1.png`（本仓合成五线谱+TAB 样例页）：4 个 TAB 系统、69 个品位事件（人工对照版面核对）；
 * - `tabi.png`（钢琴大谱表页）：没有 TAB，返回 `no_tab_systems`。
 *
 * 这里只断言结构计数与「没有认不出的数字/误检 pima」，不把出版谱的逐音真值表进仓库。
 */
class TabRealPageJvmFixtureTest {

    private data class Case(val name: String, val perSystemEvents: List<Int>, val expectedPima: Int)

    @Test
    fun realPagesMatchCalibrationBaseline() {
        val dirPath = System.getenv("OMR_LAYOUT_FIXTURES") ?: return
        val dir = Paths.get(dirPath)
        if (!Files.isDirectory(dir)) return

        val cases = listOf(
            Case("sor-op60-real.png", perSystemEvents = listOf(17, 21, 25), expectedPima = 0),
            Case("lagrima-p1.png", perSystemEvents = listOf(19, 16, 16, 18), expectedPima = 0),
        )
        var checked = 0
        for (case in cases) {
            val file = dir.resolve(case.name)
            if (!Files.isRegularFile(file)) continue
            val image = loadGray(file)
            val layout = detectPageLayout(image)
            val startedNs = System.nanoTime()
            val tab = TabRecognizer().recognize(image, layout)
            val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
            println(
                "tab fixture ${case.name}: ${image.width}x${image.height} -> " +
                    "systems=${tab.systems.size} events=${tab.events.size} " +
                    "pima=${tab.systems.sumOf { it.pima.size }} in ${elapsedMs} ms",
            )
            assertEquals(case.perSystemEvents.size, tab.systems.size, "${case.name} TAB 系统数")
            assertEquals(
                case.perSystemEvents,
                tab.systems.map { it.events.size },
                "${case.name} 各系统品位事件数",
            )
            assertEquals(case.expectedPima, tab.systems.sumOf { it.pima.size }, "${case.name} pima 数")
            for (system in tab.systems) {
                for (event in system.events) {
                    assertTrue(event.fret != null, "${case.name} 系统#${system.systemIndex} 有认不出的品位：${event.digits}")
                    assertTrue(event.midi != null, "${case.name} 系统#${system.systemIndex} 品位缺发声音高")
                }
                for (warning in system.warnings) {
                    assertTrue(
                        warning.startsWith(TabRecognizer.WARN_PIMA_UNATTACHED),
                        "${case.name} 系统#${system.systemIndex} 出现非预期警告：$warning",
                    )
                }
            }
            checked++
        }
        val tabi = dir.resolve("tabi.png")
        if (Files.isRegularFile(tabi)) {
            val image = loadGray(tabi)
            val reading = TabRecognizer().recognize(image, detectPageLayout(image))
            assertTrue(reading.systems.isEmpty(), "tabi.png 没有 TAB 系统")
            assertTrue(reading.warnings.contains(TabRecognizer.WARN_NO_TAB_SYSTEMS))
            checked++
        }
        assertTrue(checked > 0, "OMR_LAYOUT_FIXTURES=$dirPath 下没有找到期望的基准页")
    }

    /** 读 PNG 并转成 8 位灰度（BT.601 luma）。仅 jvmTest 使用，不进 core 的 commonMain。 */
    private fun loadGray(file: Path): GrayImage {
        val image: BufferedImage = Files.newInputStream(file).use { ImageIO.read(it) }
            ?: error("无法解码图片：$file")
        val width = image.width
        val height = image.height
        val pixels = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val rgb = image.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                pixels[y * width + x] = ((299 * r + 587 * g + 114 * b) / 1000).toByte()
            }
        }
        return GrayImage(width, height, pixels)
    }
}
