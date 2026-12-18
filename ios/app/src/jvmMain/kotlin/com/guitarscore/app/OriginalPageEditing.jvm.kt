package com.guitarscore.app

/** JVM 只跑纯逻辑单测，不提供真实 PDF 页面改写。 */
actual fun rewriteOriginalPdfPages(
    bytes: ByteArray,
    pages: List<OriginalPagePlacement>,
): ByteArray? = null

actual fun appendScannedPhotosToOriginalPdf(
    originalPdfBytes: ByteArray,
    jpegPages: List<ByteArray>,
    quarterTurns: List<Int>,
): ByteArray? = null
