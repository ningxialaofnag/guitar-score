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
 * 用真实页面 PNG 验证版面切分（只在本地有测试图时跑；CI 没有这些图，直接跳过）。
 *
 * 测试图不入库（出版谱有版权，见 docs/handoff/oemer-spike.md §9 的说明），运行方式：
 *
 *   OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*LayoutDetectorJvmFixtureTest*' --info
 *
 * 期望值来自 2026-12-14 在 `/tmp/omrprobe/png/` 上的实测：
 * - `lagrima-p1.png`（本仓合成「五线谱 + TAB」样例）：4 个五线谱系统 + 4 个 TAB 系统；
 * - `sor-op60-real.png`（真实出版吉他谱页，单谱表 + 6 线 TAB）：3 + 3；
 * - `tabi.png`（oemer 自带钢琴大谱表页）：10 个五线谱系统（没有 TAB）。
 */
class LayoutDetectorJvmFixtureTest {

    private data class Expected(val notation: Int, val tab: Int, val unknown: Int)

    @Test
    fun realPagesMatchExpectedLayout() {
        val dirPath = System.getenv("OMR_LAYOUT_FIXTURES") ?: return
        val dir = Paths.get(dirPath)
        if (!Files.isDirectory(dir)) return

        val cases = listOf(
            "lagrima-p1.png" to Expected(notation = 4, tab = 4, unknown = 0),
            "sor-op60-real.png" to Expected(notation = 3, tab = 3, unknown = 0),
            "tabi.png" to Expected(notation = 10, tab = 0, unknown = 0),
        )
        var checked = 0
        for ((name, expected) in cases) {
            val file = dir.resolve(name)
            if (!Files.isRegularFile(file)) continue
            val image = loadGray(file)
            val startedNs = System.nanoTime()
            val layout = detectPageLayout(image)
            val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
            println(
                "layout fixture $name: ${image.width}x${image.height} -> " +
                    "notation=${layout.notationSystems().size} tab=${layout.tabSystems().size} " +
                    "unknown=${layout.unknownSystems().size} in ${elapsedMs} ms",
            )
            assertEquals(expected.notation, layout.notationSystems().size, "$name 五线谱系统数")
            assertEquals(expected.tab, layout.tabSystems().size, "$name TAB 系统数")
            assertEquals(expected.unknown, layout.unknownSystems().size, "$name UNKNOWN 系统数")
            // 系统带必须不重叠且在页内
            for (i in 0 until layout.systems.size) {
                val band = layout.systems[i].band
                assertTrue(band.top >= 0 && band.bottom <= image.height, "$name 第 $i 个带纵向越界：$band")
                if (i > 0) {
                    assertTrue(
                        layout.systems[i - 1].band.bottom <= band.top,
                        "$name 第 ${i - 1} 与 $i 个带重叠",
                    )
                }
            }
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
                val luma = (r * 299 + g * 587 + b * 114 + 500) / 1000
                pixels[y * width + x] = luma.toByte()
            }
        }
        return GrayImage(width, height, pixels)
    }
}
