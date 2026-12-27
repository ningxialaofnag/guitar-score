@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject
import platform.posix.memcpy

actual val scoreAudioPickSupported: Boolean = true

private fun audioDocumentsDirectory(): String? =
    (NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String)?.let { "$it/AudioTracks" }

private fun ensureAudioDirectory(): String? {
    val dir = audioDocumentsDirectory() ?: return null
    val fm = NSFileManager.defaultManager
    if (!fm.fileExistsAtPath(dir)) {
        fm.createDirectoryAtPath(
            path = dir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }
    return dir
}

actual fun scoreAudioTrackPath(scoreId: String): String? {
    val dir = audioDocumentsDirectory() ?: return null
    val path = "$dir/${scoreAudioFileName(scoreId)}"
    return path.takeIf { NSFileManager.defaultManager.fileExistsAtPath(it) }
}

actual fun deleteScoreAudioTrackFile(scoreId: String) {
    val path = scoreAudioTrackPath(scoreId) ?: return
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

private fun audioBytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

actual fun readScoreAudioTrackBytes(scoreId: String): ByteArray? {
    val path = scoreAudioTrackPath(scoreId) ?: return null
    return audioBytesFromNSData(NSData.dataWithContentsOfFile(path))
}

actual fun writeScoreAudioTrackBytes(scoreId: String, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    val dir = ensureAudioDirectory() ?: return false
    val data = bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
    // writeToFile(atomically = true) 会整体替换，恢复失败不会留下半段音频。
    return data.writeToFile("$dir/${scoreAudioFileName(scoreId)}", atomically = true)
}

/** 必须在 Kotlin 侧持有强引用，否则 delegate 会被提前回收。 */
private var activeAudioPickerDelegate: AudioPickerDelegate? = null

private class AudioPickerDelegate(
    private val scoreId: String,
    private val onPicked: (String?) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        val sourcePath = url?.path
        val dir = ensureAudioDirectory()
        if (sourcePath == null || dir == null) {
            activeAudioPickerDelegate = null
            onPicked(null)
            return
        }
        val fm = NSFileManager.defaultManager
        val destination = "$dir/${scoreAudioFileName(scoreId)}"
        val copied = try {
            // 同一首重新选音频时整份替换，旧文件不能被残留。
            if (fm.fileExistsAtPath(destination)) fm.removeItemAtPath(destination, error = null)
            fm.copyItemAtPath(sourcePath, toPath = destination, error = null)
        } catch (t: Throwable) {
            false
        }
        activeAudioPickerDelegate = null
        onPicked(if (copied) (url.lastPathComponent ?: "伴奏音频") else null)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        activeAudioPickerDelegate = null
        onPicked(null)
    }
}

actual fun pickScoreAudioTrack(scoreId: String, onPicked: (String?) -> Unit) {
    val root = appRootViewController
    val audioType = UTType.typeWithIdentifier("public.audio")
    if (root == null || audioType == null || activeAudioPickerDelegate != null) {
        onPicked(null)
        return
    }
    val picker = UIDocumentPickerViewController(
        forOpeningContentTypes = listOf(audioType),
        asCopy = true,
    )
    val delegate = AudioPickerDelegate(scoreId, onPicked)
    activeAudioPickerDelegate = delegate
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}
