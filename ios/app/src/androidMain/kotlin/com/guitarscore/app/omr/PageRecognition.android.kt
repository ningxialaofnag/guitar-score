package com.guitarscore.app.omr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asImageBitmap
import com.guitarscore.app.AndroidHost
import com.guitarscore.core.omr.homr.HomrRecognitionResult
import java.io.File
import kotlin.math.roundToInt

actual fun pickRecognitionFile(onResult: (PickedRecognitionFile?) -> Unit) {
    AndroidHost.openDocument(
        AndroidHost.REQUEST_RECOGNITION_FILE,
        arrayOf("image/*", "application/pdf"),
    ) { name, bytes ->
        if (bytes == null) onResult(null) else onResult(PickedRecognitionFile(name.ifBlank { "page" }, bytes))
    }
}

private fun hasPdfMagic(bytes: ByteArray): Boolean =
    bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
        bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()

private fun isPdf(name: String, bytes: ByteArray): Boolean =
    name.lowercase().endsWith(".pdf") || hasPdfMagic(bytes)

/** 把内存里的 PDF 写进临时文件，PdfRenderer 只能从文件描述符打开。 */
private fun <T> withPdfRenderer(bytes: ByteArray, block: (PdfRenderer) -> T): T {
    val file = File.createTempFile("guitar-score-pdf-", ".pdf", AndroidHost.context().cacheDir)
    return try {
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> block(renderer) }
        }
    } finally {
        file.delete()
    }
}

actual fun recognitionPageCount(bytes: ByteArray, name: String): Int {
    if (!isPdf(name, bytes)) return 1
    return runCatching { withPdfRenderer(bytes) { it.pageCount.coerceAtLeast(1) } }.getOrDefault(1)
}

private fun bitmapToPage(bitmap: Bitmap): DecodedPageImage {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val rgb = ByteArray(width * height * 3)
    var di = 0
    for (pixel in pixels) {
        val a = (pixel ushr 24) and 0xFF
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        val inv = 255 - a
        rgb[di] = ((r * a + 255 * inv) / 255).toByte()
        rgb[di + 1] = ((g * a + 255 * inv) / 255).toByte()
        rgb[di + 2] = ((b * a + 255 * inv) / 255).toByte()
        di += 3
    }
    return DecodedPageImage(bitmap.asImageBitmap(), width, height, rgb)
}

actual fun decodeRecognitionPage(bytes: ByteArray, name: String, pageIndex: Int): DecodedPageImage {
    if (bytes.isEmpty()) throw IllegalArgumentException("文件为空")
    if (!isPdf(name, bytes)) {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalArgumentException("无法解码图片：$name")
        return bitmapToPage(bitmap)
    }
    // 与 iOS 一致：识别链会把页面缩到 1920 宽，PDF 先在设备上栅格到 2400 宽留余量。
    val targetWidth = 2400
    return withPdfRenderer(bytes) { renderer ->
        require(pageIndex in 0 until renderer.pageCount) {
            "PDF 页码 $pageIndex 超出范围（共 ${renderer.pageCount} 页）"
        }
        renderer.openPage(pageIndex).use { page ->
            val scale = targetWidth.toDouble() / page.width
            val height = (page.height * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val matrix = Matrix().apply { setScale(scale.toFloat(), scale.toFloat()) }
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmapToPage(bitmap)
        }
    }
}

private val REQUIRED_MODELS = listOf(
    "segnet.onnx", "encoder.onnx", "decoder.onnx",
    "staff_relations.onnx", "staff_pieces.onnx", "numbers.onnx",
)

actual fun recognitionModelStatus(): String {
    val assets = runCatching { AndroidHost.context().assets.list("Models")?.toSet() }.getOrNull()
    if (assets.isNullOrEmpty()) {
        return "应用内未找到 Models/ 目录（homr 模型未随包构建）"
    }
    val missing = REQUIRED_MODELS.filterNot { assets.contains(it) }
    if (missing.isNotEmpty()) return "缺少模型：${missing.joinToString("、")}（assets/Models）"
    return "6 个模型齐备；Android ONNX Runtime 会话待接入"
}

actual fun recognizePageOnDevice(
    rgb: ByteArray,
    width: Int,
    height: Int,
    title: String,
    onProgress: (String) -> Unit,
    isCancelled: () -> Boolean,
): HomrRecognitionResult {
    throw IllegalStateException("Android 端 OMR 尚未接入 ONNX Runtime（模型与识别链见后续批次）")
}
