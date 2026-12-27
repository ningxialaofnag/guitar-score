package com.guitarscore.app.omr

actual fun pickRecognitionSource(
    source: RecognitionSource,
    onResult: (RecognitionPickResult) -> Unit,
) {
    onResult(RecognitionPickResult.Unavailable("桌面测试目标不提供${source.label}选择"))
}

actual fun pickRecognitionPhotos(
    maxSelection: Int,
    onResult: (RecognitionPhotosPickResult) -> Unit,
) {
    onResult(RecognitionPhotosPickResult.Unavailable("桌面测试目标不提供相册多选"))
}

actual fun recognitionPageCount(bytes: ByteArray, name: String): Int = 1

actual fun decodeRecognitionPage(bytes: ByteArray, name: String, pageIndex: Int): DecodedPageImage {
    throw IllegalStateException("桌面测试目标不提供识别图像解码")
}
