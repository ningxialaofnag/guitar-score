package com.guitarscore.app.omr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asImageBitmap
import com.guitarscore.app.AndroidHost
import com.guitarscore.core.omr.homr.HomrOnnxSession
import com.guitarscore.core.omr.homr.HomrPipeline
import com.guitarscore.core.omr.homr.HomrPipelineSessions
import com.guitarscore.core.omr.homr.HomrRecognitionResult
import com.guitarscore.core.omr.homr.HomrRgbImage
import java.io.File
import kotlin.math.roundToInt

actual fun pickRecognitionSource(
    source: RecognitionSource,
    onResult: (RecognitionPickResult) -> Unit,
) {
    when (source) {
        RecognitionSource.FILE -> AndroidHost.openDocument(
            AndroidHost.REQUEST_RECOGNITION_FILE,
            arrayOf("image/*", "application/pdf"),
        ) { name, bytes ->
            if (bytes == null) {
                onResult(RecognitionPickResult.Cancelled)
            } else {
                onResult(RecognitionPickResult.Picked(PickedRecognitionFile(name.ifBlank { "page" }, bytes)))
            }
        }
        RecognitionSource.PHOTO_LIBRARY -> AndroidHost.openImagePicker(
            AndroidHost.REQUEST_RECOGNITION_ALBUM,
        ) { name, bytes ->
            if (bytes == null) {
                onResult(RecognitionPickResult.Cancelled)
            } else {
                onResult(RecognitionPickResult.Picked(PickedRecognitionFile(name.ifBlank { "photo.jpg" }, bytes)))
            }
        }
        RecognitionSource.CAMERA -> AndroidHost.captureImage { name, bytes, error ->
            when {
                bytes != null -> onResult(
                    RecognitionPickResult.Picked(PickedRecognitionFile(name.ifBlank { "camera.jpg" }, bytes)),
                )
                error != null -> onResult(RecognitionPickResult.Unavailable(error))
                else -> onResult(RecognitionPickResult.Cancelled)
            }
        }
    }
}

/**
 * R82：扫描原谱的相册多选。系统文件选择器给出多个 Uri 时按原顺序逐个读字节；
 * 任一张读不出来都整批失败，避免把缺页的谱保存成完整原谱。
 */
actual fun pickRecognitionPhotos(
    maxSelection: Int,
    onResult: (RecognitionPhotosPickResult) -> Unit,
) {
    AndroidHost.openImagePickerMultiple(AndroidHost.REQUEST_RECOGNITION_SCAN_PHOTOS) { picked ->
        when {
            picked.isEmpty() -> onResult(RecognitionPhotosPickResult.Cancelled)
            picked.size > maxSelection -> onResult(
                RecognitionPhotosPickResult.Failed(
                    "一次最多还能再加 $maxSelection 张，请减少选择后重试",
                ),
            )
            picked.any { it.second == null } ->
                onResult(RecognitionPhotosPickResult.Failed("有照片读取失败，请重新选择"))
            else -> onResult(
                RecognitionPhotosPickResult.Picked(
                    picked.mapIndexed { index, pair ->
                        PickedRecognitionFile(
                            pair.first.ifBlank { "scan-${index + 1}.jpg" },
                            pair.second!!,
                        )
                    },
                ),
            )
        }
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
        // BitmapFactory 不应用 EXIF 方向：手机竖拍照片拿到的是横躺的原始像素。
        return orientPage(bitmapToPage(bitmap), JpegExifOrientationReader.read(bytes))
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

private fun orientPage(page: DecodedPageImage, orientation: ExifOrientation): DecodedPageImage {
    if (orientation == ExifOrientation.NORMAL) return page
    val oriented = applyExifOrientation(page.rgb, page.width, page.height, orientation)
    val pixels = IntArray(oriented.width * oriented.height)
    var si = 0
    var i = 0
    while (i < pixels.size) {
        val r = oriented.rgb[si].toInt() and 0xFF
        val g = oriented.rgb[si + 1].toInt() and 0xFF
        val b = oriented.rgb[si + 2].toInt() and 0xFF
        pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        si += 3
        i++
    }
    val bitmap = Bitmap.createBitmap(pixels, oriented.width, oriented.height, Bitmap.Config.ARGB_8888)
    return DecodedPageImage(bitmap.asImageBitmap(), oriented.width, oriented.height, oriented.rgb)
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
    val version = runCatching { ai.onnxruntime.OrtEnvironment.getEnvironment().version }.getOrNull() ?: "unknown"
    return "ONNX Runtime Android $version · 6 个模型齐备"
}

actual fun recognizePageOnDevice(
    rgb: ByteArray,
    width: Int,
    height: Int,
    title: String,
    onProgress: (String) -> Unit,
    isCancelled: () -> Boolean,
): HomrRecognitionResult {
    val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    val sessions = ArrayList<HomrOnnxSession>(6)
    try {
        onProgress("加载模型")
        // 逐个「读资产 → 建会话 → 释放字节」，不要一次性把 6 个模型（约 167 MB）都读进
        // 堆里：模拟器堆上限下会在第三个模型 decoder 处 OOM，并表现为「缺少模型」。
        fun openModel(name: String): AndroidHomrOnnxSession {
            val bytes = AndroidHost.readAsset("Models/$name")
                ?: error("缺少模型 $name（assets/Models）")
            return AndroidHomrOnnxSession.open(bytes, threads).also { sessions.add(it) }
        }
        val segnet = openModel("segnet.onnx")
        val encoder = openModel("encoder.onnx")
        val decoder = openModel("decoder.onnx")
        val relations = openModel("staff_relations.onnx")
        val pieces = openModel("staff_pieces.onnx")
        val numbers = openModel("numbers.onnx")
        val pipeline = HomrPipeline(
            HomrPipelineSessions(segnet, encoder, decoder, relations, pieces, numbers),
            skipTabSystems = true,
            assumeGuitarOctaveClef = true,
        )
        return pipeline.recognizePage(
            rgb = HomrRgbImage(width, height, rgb),
            title = title,
            isCancelled = isCancelled,
            onProgress = onProgress,
        )
    } finally {
        sessions.forEach { runCatching { it.close() } }
    }
}
