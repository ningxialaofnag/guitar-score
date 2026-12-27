package com.guitarscore.app

/**
 * JVM 目标只跑单元测试与工具，不产出安装包。裁剪几何在 commonMain 里由纯函数单测覆盖；
 * 真正的照片解码/PDF 生成只在 iOS、Android 平台实现。
 */
actual fun scanPhotosToPdf(jpegPages: List<ByteArray>): ByteArray? = null

actual fun scanPhotosToPdfRotated(jpegPages: List<ByteArray>, quarterTurns: List<Int>): ByteArray? = null
