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
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** 导出面板的 delegate：必须在 Kotlin 侧持有强引用，否则 present 之后回调不会来。 */
private var activeExportDelegate: ScoreExportDelegate? = null
private var activeExportTempPath: String? = null
private var exportBusy = false

private class ScoreExportDelegate(
    private val onResult: (ScoreExportOutcome) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        // 保存面板允许用户改名；回执必须说实际落盘的名字，不能复述我们建议的名字。
        val savedName = (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.lastPathComponent
        finish(ScoreExportOutcome(ScoreExportResult.SAVED, savedName))
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        finish(ScoreExportOutcome(ScoreExportResult.CANCELLED))
    }

    private fun finish(outcome: ScoreExportOutcome) {
        activeExportDelegate = null
        // 临时文件只给系统拷贝用；选好位置后立刻删，用户拿到的是自己选的副本。
        activeExportTempPath?.let { path ->
            runCatching { NSFileManager.defaultManager.removeItemAtPath(path, error = null) }
        }
        activeExportTempPath = null
        onResult(outcome)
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
    onResult: (ScoreExportOutcome) -> Unit,
) {
    val root = appRootViewController
    if (root == null) {
        onResult(ScoreExportOutcome(ScoreExportResult.FAILED))
        return
    }
    if (activeExportDelegate != null || exportBusy) {
        // P2-8：导出 delegate/临时路径是单槽，已有面板时不要覆盖。
        onResult(ScoreExportOutcome(ScoreExportResult.FAILED))
        return
    }
    exportBusy = true
    // 平台层再兜一次：名字里的目录分隔符绝不能变成路径跳转。
    val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
        .ifBlank { "guitar-score.musicxml" }
    val dir = NSTemporaryDirectory() + "musicxml-export"
    val path = "$dir/$safeName"
    // P2-7：写临时文件可能涉及几十 MB，放后台；UI 只能在主线程弹。
    dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
        val data = nsDataFromBytes(bytes)
        val fm = NSFileManager.defaultManager
        val wrote = data != null && runCatching {
            if (!fm.fileExistsAtPath(dir)) {
                fm.createDirectoryAtPath(
                    path = dir,
                    withIntermediateDirectories = true,
                    attributes = null,
                    error = null,
                )
            }
            data.writeToFile(path, atomically = true)
        }.getOrDefault(false)
        dispatch_async(dispatch_get_main_queue()) {
            if (!wrote) {
                exportBusy = false
                onResult(ScoreExportOutcome(ScoreExportResult.FAILED))
                return@dispatch_async
            }
            exportBusy = false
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
    }
}
