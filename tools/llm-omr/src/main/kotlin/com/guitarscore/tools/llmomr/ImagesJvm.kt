package com.guitarscore.tools.llmomr

import com.guitarscore.core.llmomr.EvidenceCropper
import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.ModelImage
import com.guitarscore.core.llmomr.NormalizedRect
import com.guitarscore.core.llmomr.PreparedGrayPage
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.awt.image.ColorConvertOp
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

object ImagesJvm {
    fun pageCount(input: Path): Int {
        if (!input.fileName.toString().lowercase().endsWith(".pdf")) return 1
        Loader.loadPDF(input.toFile()).use { return it.numberOfPages }
    }

    fun renderGray(input: Path, pageIndex: Int, dpi: Float): GrayImage {
        val src: BufferedImage = if (input.fileName.toString().lowercase().endsWith(".pdf")) {
            Loader.loadPDF(input.toFile()).use { doc ->
                require(pageIndex in 0 until doc.numberOfPages) { "PDF 页码 ${pageIndex + 1} 超出 1..${doc.numberOfPages}" }
                PDFRenderer(doc).renderImageWithDPI(pageIndex, dpi, ImageType.RGB)
            }
        } else {
            require(pageIndex == 0) { "图片输入只有一页" }
            ImageIO.read(input.toFile()) ?: error("无法读取图片：$input")
        }
        val w = src.width; val h = src.height
        val rgb = if (src.type == BufferedImage.TYPE_INT_RGB) src else BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also {
            it.createGraphics().drawImage(src, 0, 0, null)
        }
        val grayBuf = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        ColorConvertOp(null).filter(rgb, grayBuf)
        val pixels = ByteArray(w * h)
        grayBuf.raster.getDataElements(0, 0, w, h, pixels)
        return GrayImage(w, h, pixels)
    }

    fun writePng(gray: GrayImage, path: Path) {
        Files.createDirectories(path.parent)
        val img = BufferedImage(gray.width, gray.height, BufferedImage.TYPE_BYTE_GRAY)
        img.raster.setDataElements(0, 0, gray.width, gray.height, gray.pixels)
        ImageIO.write(img, "png", path.toFile())
    }

    fun encodeJpeg(gray: GrayImage, quality: Float = 0.95f): ByteArray {
        val rgb = BufferedImage(gray.width, gray.height, BufferedImage.TYPE_INT_RGB)
        // 直接按灰度写 RGB，避免 ColorConvertOp 的额外内存峰值。
        val out = IntArray(gray.width)
        for (y in 0 until gray.height) {
            for (x in 0 until gray.width) {
                val v = gray[x, y]; out[x] = (v shl 16) or (v shl 8) or v
            }
            rgb.setRGB(0, y, gray.width, 1, out, 0, gray.width)
        }
        val writers = ImageIO.getImageWritersByFormatName("jpeg")
        require(writers.hasNext()) { "JVM 没有 JPEG writer" }
        val writer = writers.next()
        val baos = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(baos).use { ios ->
            writer.output = ios
            val p = writer.defaultWriteParam
            if (p.canWriteCompressed()) { p.compressionMode = ImageWriteParam.MODE_EXPLICIT; p.compressionQuality = quality }
            writer.write(null, IIOImage(rgb, null, null), p)
        }
        writer.dispose()
        return baos.toByteArray()
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

class JvmEvidenceCropper(
    private val outDir: Path,
    private val systems: Map<Int, GrayImage>,
) : EvidenceCropper {
    private val cache = HashMap<String, ModelImage>()
    override fun crop(systemIndex: Int, rect: NormalizedRect?, label: String): ModelImage? {
        cache[label]?.let { return it }
        val s = systems[systemIndex] ?: return null
        val safe = label.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        val r = rect?.clamped()
        val pad = 12
        val x0 = (r?.let { (it.x0 * s.width).toInt() - pad } ?: 0).coerceIn(0, s.width - 1)
        val y0 = (r?.let { (it.y0 * s.height).toInt() - pad } ?: 0).coerceIn(0, s.height - 1)
        val x1 = (r?.let { (it.x1 * s.width).toInt() + pad + 1 } ?: s.width).coerceIn(x0 + 1, s.width)
        val y1 = (r?.let { (it.y1 * s.height).toInt() + pad + 1 } ?: s.height).coerceIn(y0 + 1, s.height)
        val crop = s.crop(x0, y0, x1, y1)
        val bytes = ImagesJvm.encodeJpeg(crop)
        Files.createDirectories(outDir)
        Files.write(outDir.resolve("$safe.jpg"), bytes)
        val img = ModelImage(safe, "image/jpeg", bytes, crop.width, crop.height)
        cache[label] = img
        return img
    }
}
