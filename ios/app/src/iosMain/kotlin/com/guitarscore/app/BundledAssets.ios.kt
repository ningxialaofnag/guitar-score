@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

/**
 * iOS：从应用包读 `Scores/<id>.musicxml`（由 `ios/build_app.sh` 拷进 `.app` 根目录）。
 *
 * 为什么是 NSBundle 而不是 KMP 资源：`commonMain/resources` 不会自动进 .app，
 * 与 Bravura 字体同一个原因（见 ui/src/iosMain/.../MusicFontBytes.ios.kt）。
 */
actual fun readBundledAsset(relativePath: String): ByteArray? {
    val directory = relativePath.substringBeforeLast('/', missingDelimiterValue = "")
    val fileName = relativePath.substringAfterLast('/')
    if (fileName.isEmpty()) return null
    val name = fileName.substringBeforeLast('.', missingDelimiterValue = fileName)
    val ext = if ('.' in fileName) fileName.substringAfterLast('.') else null
    val path = NSBundle.mainBundle.pathForResource(
        name = name,
        ofType = ext,
        inDirectory = directory.ifEmpty { null },
    ) ?: return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}
