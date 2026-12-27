package com.guitarscore.app

actual fun renderOriginalPageForDisplay(
    bytes: ByteArray,
    name: String,
    pageIndex: Int,
    targetWidthPx: Int,
): DisplayPageImage {
    throw IllegalStateException("桌面测试目标不提供原乐谱图像解码")
}
