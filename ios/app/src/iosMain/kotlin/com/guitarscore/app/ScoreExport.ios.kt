@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes
import platform.Foundation.writeToFile
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.darwin.NSObject

/** 导出面板的 delegate：必须在 Kotlin 侧持有强引用，否则 present 之后回调不会来。 */
private var activeExportDelegate: ScoreExportDelegate? = null
private var activeExportTempPath: String? = null

private class ScoreExportDelegate(
    private val onResult: (ScoreExportResult) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        finish(ScoreExportResult.SAVED)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        finish(ScoreExportResult.CANCELLED)
    }

    private fun finish(result: ScoreExportResult) {
        activeExportDelegate = null
        // 临时文件只给系统拷贝用；选好位置后立刻删，用户拿到的是自己选的副本。
        activeExportTempPath?.let { path ->
            runCatching { NSFileManager.defaultManager.removeItemAtPath(path, error = null) }
        }
        activeExportTempPath = null
        onResult(result)
    }
}

private fun nsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

/**
 * iOS 导出：先写到 `tmp/musicxml-export/<name>`，再弹系统文档选择器（导出、拷贝模式），
 * 用户可以存进「文件」App 的任意位置。delegate 回调里删临时文件并报告结果。
 */
actual fun exportMusicXmlFile(
    fileName: String,
    bytes: ByteArray,
    onResult: (ScoreExportResult) -> Unit,
) {
    val root = appRootViewController
    if (root == null) {
        onResult(ScoreExportResult.FAILED)
        return
    }
    val data = nsDataFromBytes(bytes)
    if (data == null) {
        onResult(ScoreExportResult.FAILED)
        return
    }
    // 平台层再兜一次：名字里的目录分隔符绝不能变成路径跳转。
    val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
        .ifBlank { "guitar-score.musicxml" }
    val fm = NSFileManager.defaultManager
    val dir = NSTemporaryDirectory() + "musicxml-export"
    if (!fm.fileExistsAtPath(dir)) {
        fm.createDirectoryAtPath(
            path = dir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }
    val path = "$dir/$safeName"
    if (!data.writeToFile(path, atomically = true)) {
        onResult(ScoreExportResult.FAILED)
        return
    }
    activeExportTempPath = path
    val delegate = ScoreExportDelegate(onResult)
    activeExportDelegate = delegate
    val picker = UIDocumentPickerViewController(
        forExportingURLs = listOf(NSURL.fileURLWithPath(path)),
        asCopy = true,
    )
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}
