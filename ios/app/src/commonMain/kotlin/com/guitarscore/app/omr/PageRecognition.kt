package com.guitarscore.app.omr

import androidx.compose.ui.graphics.ImageBitmap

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
    FILE("文件", "从「文件」里选一张图片或 PDF"),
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
 * 识别导入来源选择的结果文案：用户取消时静默返回原页，不可用/失败要带来源名和原因。
 * 文件、相册、相机三个入口共用这一处，避免某个来源失败后没有提示。
 */
internal fun recognitionPickFailureMessage(
    source: RecognitionSource,
    result: RecognitionPickResult,
): String? = when (result) {
    is RecognitionPickResult.Picked, RecognitionPickResult.Cancelled -> null
    is RecognitionPickResult.Unavailable -> "${source.label}不可用：${result.message}"
    is RecognitionPickResult.Failed -> "${source.label}失败：${result.message}"
}

/**
 * R82：扫描原谱时从相册一次挑多张照片。与单张的 [RecognitionPickResult] 分开，
 * 避免识别导入（一次只处理一份）误以为多张还能照旧走单文件流程。
 *
 * [RecognitionPhotosPickResult.Picked.files] 必须保持用户在系统选择器里点选的顺序：
 * 多页原谱的页序不能靠照片在相册里的日期重新排。
 */
sealed interface RecognitionPhotosPickResult {
    data class Picked(val files: List<PickedRecognitionFile>) : RecognitionPhotosPickResult
    data object Cancelled : RecognitionPhotosPickResult
    data class Unavailable(val message: String) : RecognitionPhotosPickResult
    data class Failed(val message: String) : RecognitionPhotosPickResult
}

/** 一次扫描（含确认页里继续添加）最多保留的照片页数。 */
internal const val MAX_SCAN_PHOTO_PAGES = 20

/**
 * PDF 页栅格化的规范宽度。新识别 S1 的线距准入和本地检测器都以约 2380px 宽的真实
 * 排印页为输入口径；沿用 R213 大模型链的 4960px 会把同一页的谱线线距放大到 S1
 * 上限之外，导致 PDF 在分行前被误判为「没有可识别的五线谱系统」。图片仍保留原尺寸。
 */
internal const val NEW_RECOGNITION_PDF_PAGE_WIDTH_PX = 2380

/**
 * Platform seam: let the user pick an image/PDF ([RecognitionSource.FILE]) or one image
 * from the photo library / camera. [onResult] is invoked on the main thread.
 */
expect fun pickRecognitionSource(
    source: RecognitionSource,
    onResult: (RecognitionPickResult) -> Unit,
)

/**
 * R82：为「扫描原谱 → 从相册选照片」选择一张或多张已有照片，并按点选顺序返回。
 * 相册不可用/读取失败时给可操作的原因；取消与失败分开。
 */
expect fun pickRecognitionPhotos(
    maxSelection: Int = MAX_SCAN_PHOTO_PAGES,
    onResult: (RecognitionPhotosPickResult) -> Unit,
)

/** Number of selectable pages in the picked artifact (images: 1; PDFs: page count). */
expect fun recognitionPageCount(bytes: ByteArray, name: String): Int

/**
 * Decode one page to RGB and an ImageBitmap. For PDFs the page is rasterized on device;
 * throws [IllegalArgumentException] for unreadable files and [IllegalStateException] when
 * the platform decoder is unavailable.
 */
expect fun decodeRecognitionPage(bytes: ByteArray, name: String, pageIndex: Int): DecodedPageImage
