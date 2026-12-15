package com.guitarscore.app.omr

import androidx.compose.ui.graphics.ImageBitmap
import com.guitarscore.core.omr.homr.HomrRecognitionResult

/** A decoded page ready for both on-device recognition and on-screen proofreading. */
class DecodedPageImage(
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
    /** Interleaved 8-bit RGB pixels, `width * height * 3` bytes. */
    val rgb: ByteArray,
)

/** A file selected by the user for OMR import (image or PDF, kept in memory). */
class PickedRecognitionFile(
    val name: String,
    val bytes: ByteArray,
) {
    val isPdf: Boolean get() = name.lowercase().endsWith(".pdf") || bytes.startsWithPdfMagic()
}

private fun ByteArray.startsWithPdfMagic(): Boolean =
    size >= 4 && this[0] == '%'.code.toByte() && this[1] == 'P'.code.toByte() &&
        this[2] == 'D'.code.toByte() && this[3] == 'F'.code.toByte()

/** 识别导入的来源：文件（图片/PDF）、相册（仅图片）、相机（仅图片）。 */
enum class RecognitionSource(val label: String, val hint: String) {
    FILE("文件", "从「文件」里选图片或 PDF（PDF 可翻页）"),
    PHOTO_LIBRARY("相册", "从相册选一张拍摄好的谱面照片"),
    CAMERA("相机", "当场拍一张谱面照片"),
}

/**
 * 来源选择的结果。取消与不可用要分开：相机在模拟器/权限被拒时[Unavailable]，
 * 界面才能给出「改用相册或文件」这类可操作的回退提示，而不是静默无反应。
 */
sealed interface RecognitionPickResult {
    data class Picked(val file: PickedRecognitionFile) : RecognitionPickResult
    data object Cancelled : RecognitionPickResult
    data class Unavailable(val message: String) : RecognitionPickResult
    data class Failed(val message: String) : RecognitionPickResult
}

/**
 * Platform seam: let the user pick an image/PDF ([RecognitionSource.FILE]) or one image
 * from the photo library / camera. [onResult] is invoked on the main thread.
 */
expect fun pickRecognitionSource(
    source: RecognitionSource,
    onResult: (RecognitionPickResult) -> Unit,
)

/** Number of selectable pages in the picked artifact (images: 1; PDFs: page count). */
expect fun recognitionPageCount(bytes: ByteArray, name: String): Int

/**
 * Decode one page to RGB and an ImageBitmap. For PDFs the page is rasterized on device;
 * throws [IllegalArgumentException] for unreadable files and [IllegalStateException] when
 * the platform decoder is unavailable.
 */
expect fun decodeRecognitionPage(bytes: ByteArray, name: String, pageIndex: Int): DecodedPageImage

/**
 * Run the homr port on this device. Blocks the caller (call from a background dispatcher);
 * [onProgress] receives human-readable stage labels and [isCancelled] is checked between
 * stages and decoder steps.
 */
expect fun recognizePageOnDevice(
    rgb: ByteArray,
    width: Int,
    height: Int,
    title: String,
    onProgress: (String) -> Unit,
    isCancelled: () -> Boolean,
): HomrRecognitionResult

/** Human-readable reason when model files are missing from the app bundle. */
expect fun recognitionModelStatus(): String

/** 旧接口（过渡保留）：等价于 [RecognitionSource.FILE] 来源。 */
expect fun pickRecognitionFile(onResult: (PickedRecognitionFile?) -> Unit)
