@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app.omr

import androidx.compose.ui.graphics.toComposeImageBitmap
import com.guitarscore.app.appRootViewController
import com.guitarscore.core.omr.homr.HomrOnnxSession
import com.guitarscore.core.omr.homr.HomrPipeline
import com.guitarscore.core.omr.homr.HomrPipelineSessions
import com.guitarscore.core.omr.homr.HomrRecognitionResult
import com.guitarscore.core.omr.homr.HomrRgbImage
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImagePNGRepresentation
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.darwin.NSObject
import platform.posix.memcpy

private fun bytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun nsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

private var activeRecognitionPickerDelegate: RecognitionFilePickerDelegate? = null

private class RecognitionFilePickerDelegate(
    private val onResult: (PickedRecognitionFile?) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        activeRecognitionPickerDelegate = null
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        val path = url?.path
        val bytes = if (path != null) bytesFromNSData(NSData.dataWithContentsOfFile(path)) else null
        if (url == null || bytes == null) {
            onResult(null)
            return
        }
        onResult(PickedRecognitionFile(url.lastPathComponent ?: "page", bytes))
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        activeRecognitionPickerDelegate = null
        onResult(null)
    }
}

actual fun pickRecognitionFile(onResult: (PickedRecognitionFile?) -> Unit) {
    val root = appRootViewController
    if (root == null) {
        onResult(null)
        return
    }
    val picker = UIDocumentPickerViewController(
        forOpeningContentTypes = listOf(UTTypeImage, UTTypePDF),
        asCopy = true,
    )
    val delegate = RecognitionFilePickerDelegate(onResult)
    activeRecognitionPickerDelegate = delegate
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}

actual fun recognitionPageCount(bytes: ByteArray, name: String): Int {
    if (!name.lowercase().endsWith(".pdf") && !(bytes.size >= 4 && bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() && bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())
    ) return 1
    val data = nsDataFromBytes(bytes) ?: return 1
    val doc = PDFDocument(data = data)
    return doc.pageCount.toInt().coerceAtLeast(1)
}

private fun decodeWithoutPdf(bytes: ByteArray): Image =
    Image.makeFromEncoded(bytes)

private fun decodePdfPage(bytes: ByteArray, pageIndex: Int): Image {
    val data = nsDataFromBytes(bytes) ?: error("PDF 文件为空")
    val doc = PDFDocument(data = data)
    val count = doc.pageCount.toInt()
    require(pageIndex in 0 until count) { "PDF 页码 $pageIndex 超出范围（共 $count 页）" }
    val page = doc.pageAtIndex(pageIndex.toULong()) ?: error("PDF 第 ${pageIndex + 1} 页无法读取")
    val bounds = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents {
        size.width to size.height
    }
    require(bounds.first > 0.0 && bounds.second > 0.0) { "PDF 页面尺寸无效" }
    // 识别链会把页面缩到 1920 宽；PDF 先在设备上栅格到 2400 宽留出余量。
    val targetWidth = 2400.0
    val targetHeight = (targetWidth * bounds.second / bounds.first).coerceAtLeast(1.0)
    val uiImage = page.thumbnailOfSize(
        CGSizeMake(targetWidth, targetHeight),
        kPDFDisplayBoxMediaBox,
    )
    val png = UIImagePNGRepresentation(uiImage) ?: error("PDF 页面栅格化失败")
    val pngBytes = bytesFromNSData(png) ?: error("PDF 页面栅格化结果为空")
    return Image.makeFromEncoded(pngBytes)
}

actual fun decodeRecognitionPage(bytes: ByteArray, name: String, pageIndex: Int): DecodedPageImage {
    val isPdf = name.lowercase().endsWith(".pdf") || (bytes.size >= 4 && bytes[0] == '%'.code.toByte() &&
        bytes[1] == 'P'.code.toByte() && bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())
    val image = if (isPdf) decodePdfPage(bytes, pageIndex) else decodeWithoutPdf(bytes)
    val width = image.width
    val height = image.height
    val bitmap = Bitmap.makeFromImage(image)
    val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    val rgba = bitmap.readPixels(info, width * 4, 0, 0) ?: error("无法读取页面像素")
    val rgb = ByteArray(width * height * 3)
    var di = 0
    var si = 0
    while (si < rgba.size) {
        val r = rgba[si].toInt() and 0xFF
        val g = rgba[si + 1].toInt() and 0xFF
        val b = rgba[si + 2].toInt() and 0xFF
        val a = rgba[si + 3].toInt() and 0xFF
        val inv = 255 - a
        rgb[di] = ((r * a + 255 * inv) / 255).toByte()
        rgb[di + 1] = ((g * a + 255 * inv) / 255).toByte()
        rgb[di + 2] = ((b * a + 255 * inv) / 255).toByte()
        di += 3
        si += 4
    }
    return DecodedPageImage(image.toComposeImageBitmap(), width, height, rgb)
}

private fun modelsDirectory(): String? {
    val env = NSProcessInfo.processInfo.environment["HOMR_MODELS_DIR"] as? String
    if (!env.isNullOrBlank() && NSFileManager.defaultManager.fileExistsAtPath(env)) return env
    val resources = NSBundle.mainBundle.resourcePath ?: return null
    val bundled = "$resources/Models"
    if (NSFileManager.defaultManager.fileExistsAtPath(bundled)) return bundled
    return null
}

private fun modelPath(dir: String, fileName: String): String? {
    val candidate = "$dir/$fileName"
    return if (NSFileManager.defaultManager.fileExistsAtPath(candidate)) candidate else null
}

actual fun recognitionModelStatus(): String {
    val dir = modelsDirectory()
        ?: return "应用包内未找到 Models/ 目录（homr 模型未随包构建）"
    val required = listOf(
        "segnet.onnx", "encoder.onnx", "decoder.onnx",
        "staff_relations.onnx", "staff_pieces.onnx", "numbers.onnx",
    )
    val missing = required.filter { modelPath(dir, it) == null }
    if (missing.isNotEmpty()) return "缺少模型：${missing.joinToString("、")}（$dir）"
    val version = runCatching { IosOrtRuntime.version() }.getOrNull() ?: "unknown"
    return "ONNX Runtime $version · 6 个模型齐备"
}

actual fun recognizePageOnDevice(
    rgb: ByteArray,
    width: Int,
    height: Int,
    title: String,
    onProgress: (String) -> Unit,
    isCancelled: () -> Boolean,
): HomrRecognitionResult {
    val dir = modelsDirectory() ?: error(recognitionModelStatus())
    val required = listOf(
        "segnet.onnx", "encoder.onnx", "decoder.onnx",
        "staff_relations.onnx", "staff_pieces.onnx", "numbers.onnx",
    )
    val paths = required.associateWith { name ->
        modelPath(dir, name) ?: error("缺少模型 $name（$dir）")
    }
    val threads = (NSProcessInfo.processInfo.activeProcessorCount.toInt() / 2).coerceIn(1, 4)
    if ((NSProcessInfo.processInfo.environment["HOMR_DEBUG"] as? String) == "1") {
        println("[homr] cpu=${NSProcessInfo.processInfo.activeProcessorCount} threads=$threads")
    }
    val sessions = ArrayList<HomrOnnxSession>(6)
    try {
        onProgress("加载模型")
        val segnet = IosHomrOnnxSession.open(paths.getValue("segnet.onnx"), threads).also { sessions.add(it) }
        val encoder = IosHomrOnnxSession.open(paths.getValue("encoder.onnx"), threads).also { sessions.add(it) }
        val decoder = IosHomrOnnxSession.open(paths.getValue("decoder.onnx"), threads).also { sessions.add(it) }
        val relations = IosHomrOnnxSession.open(paths.getValue("staff_relations.onnx"), threads).also { sessions.add(it) }
        val pieces = IosHomrOnnxSession.open(paths.getValue("staff_pieces.onnx"), threads).also { sessions.add(it) }
        val numbers = IosHomrOnnxSession.open(paths.getValue("numbers.onnx"), threads).also { sessions.add(it) }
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
