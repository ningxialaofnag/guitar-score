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
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationSelectionOrdered
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.darwin.NSObject
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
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
private var activePhotoPickerDelegate: PhotoRecognitionPickerDelegate? = null
private var activePhotosPickerDelegate: MultiPhotoRecognitionPickerDelegate? = null
private var activeCameraPickerDelegate: CameraRecognitionPickerDelegate? = null

/** 主线程回调：PHPicker 的图片读取完成在后台队列，界面状态只能在主线程改。 */
private fun deliverOnMain(block: () -> Unit) {
    dispatch_async(dispatch_get_main_queue()) { block() }
}

private fun imageNameForBytes(bytes: ByteArray, prefix: String): String {
    val stamp = (NSDate().timeIntervalSince1970 * 1000).toLong()
    val extension = when {
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "png"
        else -> "jpg"
    }
    return "$prefix-$stamp.$extension"
}

private class RecognitionFilePickerDelegate(
    private val onResult: (RecognitionPickResult) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        val path = url?.path
        if (url == null || path == null) {
            activeRecognitionPickerDelegate = null
            onResult(RecognitionPickResult.Failed("所选文件读取失败"))
            return
        }
        val name = url.lastPathComponent ?: "page"
        // P2-7：大 PDF 不能在文档选择器的主线程回调里同步读成 ByteArray。
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val bytes = bytesFromNSData(NSData.dataWithContentsOfFile(path))
            deliverOnMain {
                activeRecognitionPickerDelegate = null
                if (bytes == null) {
                    onResult(RecognitionPickResult.Failed("所选文件读取失败"))
                } else {
                    onResult(RecognitionPickResult.Picked(PickedRecognitionFile(name, bytes)))
                }
            }
        }
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        activeRecognitionPickerDelegate = null
        onResult(RecognitionPickResult.Cancelled)
    }
}

private class PhotoRecognitionPickerDelegate(
    private val onResult: (RecognitionPickResult) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val result = didFinishPicking.firstOrNull() as? PHPickerResult
        if (result == null) {
            activePhotoPickerDelegate = null
            onResult(RecognitionPickResult.Cancelled)
            return
        }
        val provider = result.itemProvider
        // 相册里常见 HEIC：先要 public.jpeg（系统转码成 JPEG），拿不到再退回 public.image 原始字节。
        provider.loadDataRepresentationForTypeIdentifier("public.jpeg") { data, _ ->
            val jpeg = bytesFromNSData(data)
            if (jpeg != null) {
                deliverOnMain {
                    activePhotoPickerDelegate = null
                    onResult(
                        RecognitionPickResult.Picked(
                            PickedRecognitionFile(imageNameForBytes(jpeg, "photo"), jpeg),
                        ),
                    )
                }
            } else {
                provider.loadDataRepresentationForTypeIdentifier("public.image") { raw, _ ->
                    val bytes = bytesFromNSData(raw)
                    deliverOnMain {
                        activePhotoPickerDelegate = null
                        if (bytes != null) {
                            onResult(
                                RecognitionPickResult.Picked(
                                    PickedRecognitionFile(imageNameForBytes(bytes, "photo"), bytes),
                                ),
                            )
                        } else {
                            onResult(RecognitionPickResult.Failed("相册照片读取失败"))
                        }
                    }
                }
            }
        }
    }
}

/**
 * R82：扫描原谱的多选相册。PHPicker 默认不保证返回顺序，这里显式把 selection 设为
 * .ordered（结果按用户点选先后返回），再逐张向系统要 JPEG，全读到后才交回列表。
 */
private class MultiPhotoRecognitionPickerDelegate(
    private val onResult: (RecognitionPhotosPickResult) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val results = didFinishPicking.mapNotNull { it as? PHPickerResult }
        if (results.isEmpty()) {
            activePhotosPickerDelegate = null
            onResult(RecognitionPhotosPickResult.Cancelled)
            return
        }
        loadAt(0, results, mutableListOf())
    }

    private fun loadAt(
        index: Int,
        results: List<PHPickerResult>,
        out: MutableList<PickedRecognitionFile>,
    ) {
        if (index >= results.size) {
            val files = out.toList()
            deliverOnMain {
                activePhotosPickerDelegate = null
                onResult(RecognitionPhotosPickResult.Picked(files))
            }
            return
        }
        val provider = results[index].itemProvider
        provider.loadDataRepresentationForTypeIdentifier("public.jpeg") { data, _ ->
            val jpeg = bytesFromNSData(data)
            if (jpeg != null) {
                out.add(PickedRecognitionFile(imageNameForBytes(jpeg, "scan"), jpeg))
                loadAt(index + 1, results, out)
            } else {
                provider.loadDataRepresentationForTypeIdentifier("public.image") { raw, _ ->
                    val bytes = bytesFromNSData(raw)
                    if (bytes != null) {
                        out.add(PickedRecognitionFile(imageNameForBytes(bytes, "scan"), bytes))
                        loadAt(index + 1, results, out)
                    } else {
                        deliverOnMain {
                            activePhotosPickerDelegate = null
                            onResult(RecognitionPhotosPickResult.Failed("有照片读取失败，请重新选择"))
                        }
                    }
                }
            }
        }
    }
}

private class CameraRecognitionPickerDelegate(
    private val onResult: (RecognitionPickResult) -> Unit,
) : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(
        picker: UIImagePickerController,
        didFinishPickingMediaWithInfo: Map<Any?, *>,
    ) {
        activeCameraPickerDelegate = null
        picker.dismissViewControllerAnimated(true, completion = null)
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        val data = image?.let { UIImageJPEGRepresentation(it, 0.95) }
        val bytes = bytesFromNSData(data)
        if (bytes == null) {
            onResult(RecognitionPickResult.Failed("相机照片读取失败"))
        } else {
            onResult(RecognitionPickResult.Picked(PickedRecognitionFile(imageNameForBytes(bytes, "camera"), bytes)))
        }
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        activeCameraPickerDelegate = null
        picker.dismissViewControllerAnimated(true, completion = null)
        onResult(RecognitionPickResult.Cancelled)
    }
}

private fun presentCameraController(root: UIViewController, onResult: (RecognitionPickResult) -> Unit) {
    val picker = UIImagePickerController()
    picker.sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
    picker.allowsEditing = false
    val delegate = CameraRecognitionPickerDelegate(onResult)
    activeCameraPickerDelegate = delegate
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}

private fun presentPhotoPicker(root: UIViewController, onResult: (RecognitionPickResult) -> Unit) {
    val configuration = PHPickerConfiguration()
    configuration.filter = PHPickerFilter.imagesFilter
    configuration.selectionLimit = 1
    val picker = PHPickerViewController(configuration = configuration)
    val delegate = PhotoRecognitionPickerDelegate(onResult)
    activePhotoPickerDelegate = delegate
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}

actual fun pickRecognitionSource(
    source: RecognitionSource,
    onResult: (RecognitionPickResult) -> Unit,
) {
    val root = appRootViewController
    if (root == null) {
        onResult(RecognitionPickResult.Failed("界面尚未就绪，请稍后再试"))
        return
    }
    if (activeRecognitionPickerDelegate != null ||
        activePhotoPickerDelegate != null ||
        activePhotosPickerDelegate != null ||
        activeCameraPickerDelegate != null
    ) {
        // P2-8：系统选择器/相册/相机都只有一个 delegate 槽，已有面板时不覆盖。
        onResult(RecognitionPickResult.Failed("已有选择器在打开，请先完成或取消"))
        return
    }
    when (source) {
        RecognitionSource.FILE -> {
            val picker = UIDocumentPickerViewController(
                forOpeningContentTypes = listOf(UTTypeImage, UTTypePDF),
                asCopy = true,
            )
            val delegate = RecognitionFilePickerDelegate(onResult)
            activeRecognitionPickerDelegate = delegate
            picker.delegate = delegate
            root.presentViewController(picker, animated = true, completion = null)
        }
        RecognitionSource.PHOTO_LIBRARY -> presentPhotoPicker(root, onResult)
        RecognitionSource.CAMERA -> {
            if (!UIImagePickerController.isSourceTypeAvailable(
                    UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera,
                )
            ) {
                onResult(
                    RecognitionPickResult.Unavailable("这台设备没有可用的相机。请改用相册或文件导入。"),
                )
                return
            }
            val cameraHint = "相机权限被拒绝：到「设置 → 隐私与安全性 → 相机」允许「吉他谱务」后再拍，或改用相册/文件导入"
            when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
                AVAuthorizationStatusAuthorized -> presentCameraController(root, onResult)
                AVAuthorizationStatusNotDetermined -> {
                    // requestAccessForMediaType 的回调在任意队列；present 必须回主线程。
                    AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                        deliverOnMain {
                            if (granted) {
                                presentCameraController(root, onResult)
                            } else {
                                onResult(RecognitionPickResult.Unavailable(cameraHint))
                            }
                        }
                    }
                }
                AVAuthorizationStatusDenied, AVAuthorizationStatusRestricted ->
                    onResult(RecognitionPickResult.Unavailable(cameraHint))
                else -> onResult(RecognitionPickResult.Unavailable(cameraHint))
            }
        }
    }
}

actual fun pickRecognitionPhotos(
    maxSelection: Int,
    onResult: (RecognitionPhotosPickResult) -> Unit,
) {
    val root = appRootViewController
    if (root == null) {
        onResult(RecognitionPhotosPickResult.Failed("界面尚未就绪，请稍后再试"))
        return
    }
    if (activeRecognitionPickerDelegate != null ||
        activePhotoPickerDelegate != null ||
        activePhotosPickerDelegate != null ||
        activeCameraPickerDelegate != null
    ) {
        onResult(RecognitionPhotosPickResult.Failed("已有选择器在打开，请先完成或取消"))
        return
    }
    val configuration = PHPickerConfiguration()
    configuration.filter = PHPickerFilter.imagesFilter
    // 一本曲谱通常 2–10 页；20 页足够，又不会让一次选入的未压缩照片撑爆内存。
    // 从确认页继续添加时只按「还剩几个名额」打开，系统选择器自己就挡住超选。
    configuration.selectionLimit = maxSelection.coerceIn(1, MAX_SCAN_PHOTO_PAGES).toLong()
    configuration.selection = PHPickerConfigurationSelectionOrdered
    val picker = PHPickerViewController(configuration = configuration)
    val delegate = MultiPhotoRecognitionPickerDelegate(onResult)
    activePhotosPickerDelegate = delegate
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
