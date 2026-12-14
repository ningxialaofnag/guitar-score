package com.guitarscore.core.omr

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 圈号指法识别在真实页面上的观察项（T-0507）。
 *
 * 出版谱样本有版权、不入库；只在本地有图时扫描并打印候选，不做准确率断言
 * （真实页还没有人工标注的指法真值，T-0008 建集时再补）：
 *
 *   OMR_FINGERING_PAGES=/tmp/omrprobe/png JAVA_HOME=$(bash _ci/jdk-home.sh) \
 *     ./gradlew :core:omr:jvmTest --tests '*OmrFingeringJvmFixtureTest*' --info
 */
class OmrFingeringJvmFixtureTest {

    private fun loadGray(path: java.nio.file.Path): GrayImage {
        val image: BufferedImage = Files.newInputStream(path).use { ImageIO.read(it) }
            ?: error("无法解码图片：$path")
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

    @Test
    fun scanRealPagesWhenAvailable() {
        val dirPath = System.getenv("OMR_FINGERING_PAGES") ?: return
        val dir = Paths.get(dirPath)
        if (!Files.isDirectory(dir)) return
        val files = listOf("lagrima-p1.png", "sor-op60-real.png", "alhambra-p1.png", "romance-p1.png")
        val detector = OmrFingeringDetector()
        for (name in files) {
            val file = dir.resolve(name)
            if (!Files.isRegularFile(file)) continue
            val image = loadGray(file)
            val layout = detectPageLayout(image)
            val t0 = System.nanoTime()
            val found = detector.detect(image, layout)
            val ms = (System.nanoTime() - t0) / 1_000_000
            println("fingering fixture $name: ${image.width}x${image.height} -> ${found.size} candidates in $ms ms")
            for (c in found) {
                println(
                    "  finger=${c.finger} at (${"%.1f".format(c.centerX)}, ${"%.1f".format(c.centerY)}) " +
                        "r=${"%.1f".format(c.radius)} conf=${"%.2f".format(c.confidence)} system=${c.systemIndex}",
                )
            }
            assertTrue(found.all { it.finger in 1..4 }, "$name 不应出现 1–4 以外的 finger")
            assertTrue(found.all { it.confidence >= detector.config.minDigitConfidence }, "$name 置信度低于门限")
            assertTrue(
                found.all { it.centerX >= 0 && it.centerX < image.width && it.centerY >= 0 && it.centerY < image.height },
                "$name 候选中心应在页内",
            )
        }
    }
}
