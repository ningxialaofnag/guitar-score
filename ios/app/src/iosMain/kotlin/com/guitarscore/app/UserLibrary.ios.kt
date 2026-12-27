@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeXML
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

private fun documentsDirectory(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

private fun bytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun nsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

/** 读大文件放到后台队列，结果回主线程；P2-7：文档选择器回调不能同步读整文件。 */
private fun readFileBytesAsync(path: String, onMain: (ByteArray?) -> Unit) {
    dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
        val bytes = bytesFromNSData(NSData.dataWithContentsOfFile(path))
        dispatch_async(dispatch_get_main_queue()) { onMain(bytes) }
    }
}

/**
 * iOS 曲库存根：`Documents/Library/<score_id>.musicxml`（ADR-006）。
 *
 * 暂存区是 `Documents/Inbox/` 与 `Documents/` 根下扩展名为 `.mxl` / `.musicxml` / `.xml` 的文件：
 * 前者是「文件」App / 共享面板选「拷贝到 GuitarScore」时系统放入的，后者是 Finder /
 * 文件共享直接拖进 Documents 的。
 */
private class IosUserScoreStore : UserScoreStore {

    private val fm: NSFileManager get() = NSFileManager.defaultManager
    private val libraryDir: String get() = documentsDirectory() + "/Library"

    private fun ensureLibraryDir(): Boolean {
        if (fm.fileExistsAtPath(libraryDir)) return true
        return fm.createDirectoryAtPath(
            path = libraryDir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    private fun pathOf(id: String): String = "$libraryDir/$id.musicxml"

    private fun cacheDir(): String = "$libraryDir/Cache"
    private fun cachePathOf(id: String): String = "${cacheDir()}/$id.fingering"
    private fun pendingDir(): String = "$libraryDir/Pending"
    private fun pendingPathOf(id: String): String = "${pendingDir()}/$id.migration"

    private fun ensureCacheDir(): Boolean {
        if (fm.fileExistsAtPath(cacheDir())) return true
        return fm.createDirectoryAtPath(
            path = cacheDir(),
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    override fun list(): List<String> {
        ensureLibraryDir()
        val names = fm.contentsOfDirectoryAtPath(libraryDir, error = null) as? List<*> ?: return emptyList()
        return names
            .mapNotNull { it as? String }
            .filter { it.endsWith(".musicxml") }
            .map { it.removeSuffix(".musicxml") }
            .sorted()
    }

    override fun read(id: String): ByteArray? =
        bytesFromNSData(NSData.dataWithContentsOfFile(pathOf(id)))

    override fun write(id: String, bytes: ByteArray): Boolean {
        if (!ensureLibraryDir()) return false
        val data = nsDataFromBytes(bytes) ?: return false
        // atomically = true：系统先写临时文件再改名，等价于「先临时文件再 rename」。
        return data.writeToFile(pathOf(id), atomically = true)
    }

    override fun delete(id: String): Boolean {
        val path = pathOf(id)
        if (!fm.fileExistsAtPath(path)) return true
        return fm.removeItemAtPath(path, error = null)
    }

    override fun readFingeringDisplayCache(id: String): ByteArray? =
        bytesFromNSData(NSData.dataWithContentsOfFile(cachePathOf(id)))

    override fun writeFingeringDisplayCache(id: String, bytes: ByteArray): Boolean {
        if (!ensureCacheDir()) return false
        val data = nsDataFromBytes(bytes) ?: return false
        return data.writeToFile(cachePathOf(id), atomically = true)
    }

    override fun deleteFingeringDisplayCache(id: String) {
        val path = cachePathOf(id)
        if (fm.fileExistsAtPath(path)) fm.removeItemAtPath(path, error = null)
    }

    override fun readPendingBookMigration(bookScoreId: String): ByteArray? =
        bytesFromNSData(NSData.dataWithContentsOfFile(pendingPathOf(bookScoreId)))

    override fun writePendingBookMigration(bookScoreId: String, bytes: ByteArray): Boolean {
        if (!fm.fileExistsAtPath(pendingDir()) &&
            !fm.createDirectoryAtPath(
                path = pendingDir(),
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        ) {
            return false
        }
        val data = nsDataFromBytes(bytes) ?: return false
        return data.writeToFile(pendingPathOf(bookScoreId), atomically = true)
    }

    override fun deletePendingBookMigration(bookScoreId: String) {
        val path = pendingPathOf(bookScoreId)
        if (fm.fileExistsAtPath(path)) fm.removeItemAtPath(path, error = null)
    }

    override fun takePendingImports(): List<ByteArray> {
        val docs = documentsDirectory()
        val roots = listOf("$docs/Inbox", docs)
        val result = ArrayList<ByteArray>()
        for (root in roots) {
            if (!fm.fileExistsAtPath(root)) continue
            val names = fm.contentsOfDirectoryAtPath(root, error = null) as? List<*> ?: continue
            for (raw in names) {
                val name = raw as? String ?: continue
                val lower = name.lowercase()
                if (!lower.endsWith(".mxl") && !lower.endsWith(".musicxml") && !lower.endsWith(".xml")) {
                    continue
                }
                val path = "$root/$name"
                val bytes = bytesFromNSData(NSData.dataWithContentsOfFile(path)) ?: continue
                result.add(bytes)
                fm.removeItemAtPath(path, error = null)
            }
        }
        return result
    }
}

/** 必须在 Kotlin 侧持有强引用，否则 delegate 会被提前回收（present 之后回调不会来）。 */
private var activePickerDelegate: ScorePickerDelegate? = null

private class ScorePickerDelegate(
    private val onResult: (ByteArray?) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        val path = url?.path
        if (path == null) {
            activePickerDelegate = null
            onResult(null)
            return
        }
        // 读文件期间仍占着 delegate 槽，防止用户马上再点一次导入覆盖回调。
        readFileBytesAsync(path) { bytes ->
            activePickerDelegate = null
            onResult(bytes)
        }
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        activePickerDelegate = null
        onResult(null)
    }
}

actual fun platformUserScoreStore(): UserScoreStore = IosUserScoreStore()

/**
 * 系统文档选择器（iOS 14+ 的 `initForOpeningContentTypes:asCopy:`）。
 *
 * asCopy = true：系统把选中的文件拷贝到 App 可读的临时位置，不走安全作用域访问
 * （open-in-place 需要 bookmark，本项目不处理外部原地文件，见 ADR-006）。
 * 选择 `public.xml` 是必须的：绝大多数 MusicXML 的文件名是 `.xml`。
 */
actual fun pickScoreFile(onResult: (ByteArray?) -> Unit) {
    val root = appRootViewController
    if (root == null) {
        onResult(null)
        return
    }
    if (activePickerDelegate != null) {
        // P2-8：系统选择器单槽 delegate，重复点击时不要再覆盖已打开的选择器。
        onResult(null)
        return
    }
    val types: List<UTType> = listOfNotNull(
        UTTypeXML,
        UTType.typeWithIdentifier("com.guitarscore.musicxml"),
        UTType.typeWithIdentifier("com.guitarscore.mxl"),
    )
    val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
    val delegate = ScorePickerDelegate(onResult)
    activePickerDelegate = delegate
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}

/** G-1 备份文件选择器：不限制 XML，选系统「文件」里的任意数据文件（含 iCloud Drive）。 */
actual fun pickBackupFile(onResult: (ByteArray?) -> Unit) {
    val root = appRootViewController
    if (root == null) {
        onResult(null)
        return
    }
    if (activePickerDelegate != null) {
        onResult(null)
        return
    }
    val dataType = UTType.typeWithIdentifier("public.data") ?: run {
        onResult(null)
        return
    }
    val picker = UIDocumentPickerViewController(
        forOpeningContentTypes = listOf(dataType),
        asCopy = true,
    )
    val delegate = ScorePickerDelegate(onResult)
    activePickerDelegate = delegate
    picker.delegate = delegate
    root.presentViewController(picker, animated = true, completion = null)
}
