package com.guitarscore.core.omr

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 用本地真实页面 PNG 对去倾斜估计做冒烟（图不入库；没有图时直接跳过）。
 *
 *   OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*OmrDeskewerJvmFixtureTest*' --info
 *
 * 这里只断言「有足够暗像素、估计在搜索范围内、校正保持尺寸」并打印角度与耗时；
 * 真实拍摄件的倾斜角没有真值标注，期望角度留给后续拍照语料。
 */
class OmrDeskewerJvmFixtureTest {

    @Test
    fun realPagesProduceBoundedSkewEstimates() {
        val dirPath = System.getenv("OMR_LAYOUT_FIXTURES") ?: return
        val dir = Paths.get(dirPath)
        if (!Files.isDirectory(dir)) return
        val names = listOf(
            "lagrima-p1.png",
            "sor-op60-real.png",
            "tabi.png",
            "romance-p1.png",
            "alhambra-p1.png",
        )
        val deskewer = OmrDeskewer()
        var checked = 0
        for (name in names) {
            val file = dir.resolve(name)
            if (!Files.isRegularFile(file)) continue
            val image = loadGray(file)
            val started = System.nanoTime()
            val estimate = deskewer.estimate(image)
            val estimateMs = (System.nanoTime() - started) / 1_000_000
            val result = deskewer.deskew(image)
            println(
                "deskew fixture $name: ${image.width}x${image.height} angle=${estimate.angleDegrees} " +
                    "dark=${estimate.darkPixels} reliable=${estimate.reliable} applied=${result.applied} " +
                    "estimate=${estimateMs} ms",
            )
            assertTrue(estimate.reliable, "$name 应有足够暗像素")
            assertTrue(abs(estimate.angleDegrees) <= deskewer.maxAngleDegrees, "$name 角度应在搜索范围内")
            assertTrue(result.image.width == image.width && result.image.height == image.height, "$name 尺寸应保持")
            checked++
        }
        assertTrue(checked > 0, "OMR_LAYOUT_FIXTURES=$dirPath 下没有找到基准页")
    }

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
