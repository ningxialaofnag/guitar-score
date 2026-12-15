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

/**
 * Platform seam: let the user pick an image or PDF for recognition.
 * Returns null when the picker is cancelled or unavailable.
 */
expect fun pickRecognitionFile(onResult: (PickedRecognitionFile?) -> Unit)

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
