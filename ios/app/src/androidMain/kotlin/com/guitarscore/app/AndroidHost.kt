package com.guitarscore.app

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import kotlin.concurrent.thread

/**
 * 安卓外壳宿主（T-0303）：commonMain 的 expect/actual 没有 Context 参数，
 * 而 Android 的资产、目录、选择器、窗口与权限都挂在 Activity/Context 上。
 *
 * 唯一入口：[MainActivity][com.guitarscore.app.android] 在 `onCreate` 里调用
 * [install]，之后所有 actual 都从这里取 Context。Activity 只保留弱引用语义的
 * 单例（进程内一个 MainActivity），[detach] 在销毁时清空，避免泄漏。
 */
object AndroidHost {
    const val REQUEST_SCORE_FILE = 1001
    const val REQUEST_RECOGNITION_FILE = 1002
    /** T-0507 相册导入（系统照片选择器 / 旧系统 GET_CONTENT）。 */
    const val REQUEST_RECOGNITION_ALBUM = 1003
    /** T-0507 相机导入（系统相机写入 MediaStore）。 */
    const val REQUEST_RECOGNITION_CAMERA = 1004
    /** G-1 备份恢复：选择 .gsbk 文件（SAF，* / *）。 */
    const val REQUEST_BACKUP_FILE = 1005
    /** R82 扫描原谱：从相册一次选多张照片，按选择顺序合成多页原谱。 */
    const val REQUEST_RECOGNITION_SCAN_PHOTOS = 1006
    const val REQUEST_RECORD_AUDIO = 2001
    /** 导出 MusicXML：ACTION_CREATE_DOCUMENT（SAF）。 */
    const val REQUEST_EXPORT_MUSICXML = 3001

    @Volatile
    private var applicationContext: Context? = null

    @Volatile
    private var currentActivity: Activity? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private class PendingDocument(val onResult: (String, ByteArray?) -> Unit)

    private val pendingDocuments = HashMap<Int, PendingDocument>()
    private val pendingPhotoGroups = HashMap<Int, (List<Pair<String, ByteArray?>>) -> Unit>()
    private val pendingPermissions = HashMap<Int, (Boolean) -> Unit>()

    /** 待写入的导出文件：用户选好位置后把 bytes 写进返回的 Uri。 */
    private class PendingWrite(val bytes: ByteArray, val onResult: (ScoreExportOutcome) -> Unit)

    private val pendingWrites = HashMap<Int, PendingWrite>()

    /** 相机导入：系统相机把照片写到 [uri]，结果里 UI 侧再按这个请求码取回。 */
    private class PendingCapture(
        val uri: Uri,
        val onResult: (name: String, bytes: ByteArray?, error: String?) -> Unit,
    )

    private var pendingCapture: PendingCapture? = null

    fun install(activity: Activity) {
        applicationContext = activity.applicationContext
        currentActivity = activity
    }

    fun detach(activity: Activity) {
        if (currentActivity === activity) currentActivity = null
    }

    fun context(): Context = applicationContext
        ?: error("AndroidHost 尚未初始化：请在 Activity.onCreate 调用 AndroidHost.install(this)")

    fun activityOrNull(): Activity? = currentActivity

    fun readAsset(relativePath: String): ByteArray? = runCatching {
        context().assets.open(relativePath).use { it.readBytes() }
    }.getOrNull()

    fun filesDir(): File = context().filesDir

    /**
     * 用系统文档选择器打开一个文件；读字节放到后台线程，回调回到主线程。
     * [onResult] 的 name 在取消时为空串，bytes 为 null。
     */
    fun openDocument(
        requestCode: Int,
        mimeTypes: Array<String>,
        onResult: (name: String, bytes: ByteArray?) -> Unit,
    ) {
        val activity = currentActivity
        if (activity == null) {
            onResult("", null)
            return
        }
        if (pendingDocuments.containsKey(requestCode)) {
            // P2-8：同一入口重复点击时不覆盖上一次的回调。
            onResult("", null)
            return
        }
        pendingDocuments[requestCode] = PendingDocument(onResult)
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            // 只收 "*/*" 时不要设置 EXTRA_MIME_TYPES：DocumentsUI 会把 .musicxml
            // 这类没有注册 MIME 的文件判成不可选（enabled=false），导入按钮就点不动。
            if (!(mimeTypes.size == 1 && mimeTypes[0] == "*/*")) {
                putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
            }
        }
        runCatching { activity.startActivityForResult(intent, requestCode) }
            .onFailure {
                pendingDocuments.remove(requestCode)
                onResult("", null)
            }
    }

    /**
     * T-0507 相册导入：API 33+ 走系统照片选择器（MediaStore.ACTION_PICK_IMAGES），
     * 旧系统退回 ACTION_GET_CONTENT；两者都不需要存储权限。取消时 name 为空串、bytes 为 null。
     */
    fun openImagePicker(requestCode: Int, onResult: (name: String, bytes: ByteArray?) -> Unit) {
        val activity = currentActivity
        if (activity == null) {
            onResult("", null)
            return
        }
        if (pendingDocuments.containsKey(requestCode)) {
            onResult("", null)
            return
        }
        pendingDocuments[requestCode] = PendingDocument(onResult)
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
        }
        runCatching { activity.startActivityForResult(intent, requestCode) }
            .onFailure {
                pendingDocuments.remove(requestCode)
                onResult("", null)
            }
    }

    /**
     * R82：从相册一次挑多张照片（扫描原谱的多页来源）。用系统文件选择器的多选模式，
     * 返回的列表按选择器给出的顺序（不按相册日期重排）；不请求存储权限。
     * 取消时回调空列表；读取失败的那张 bytes 为 null，由调用方决定整批失败。
     */
    fun openImagePickerMultiple(
        requestCode: Int,
        onResult: (List<Pair<String, ByteArray?>>) -> Unit,
    ) {
        val activity = currentActivity
        if (activity == null) {
            onResult(emptyList())
            return
        }
        if (pendingDocuments.containsKey(requestCode) || pendingPhotoGroups.containsKey(requestCode)) {
            onResult(emptyList())
            return
        }
        pendingPhotoGroups[requestCode] = onResult
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        runCatching { activity.startActivityForResult(intent, requestCode) }
            .onFailure {
                pendingPhotoGroups.remove(requestCode)
                onResult(emptyList())
            }
    }

    /**
     * 用系统「保存到」面板让用户挑位置写文件（`ACTION_CREATE_DOCUMENT`）。
     * 不需要存储权限；取消回调 [ScoreExportResult.CANCELLED]，写入失败回调
     * [ScoreExportResult.FAILED]。回调在主线程。
     *
     * type 用全放开通配 MIME：DocumentsUI 对 `.musicxml` 这类没有注册 MIME 的文件名会判成
     * 不可选或擅自追加扩展名（与 [openDocument] 同一个坑）。
     */
    fun saveDocument(
        requestCode: Int,
        suggestedName: String,
        bytes: ByteArray,
        onResult: (ScoreExportOutcome) -> Unit,
    ) {
        val activity = currentActivity
        if (activity == null) {
            onResult(ScoreExportOutcome(ScoreExportResult.FAILED))
            return
        }
        if (pendingWrites.containsKey(requestCode)) {
            onResult(ScoreExportOutcome(ScoreExportResult.FAILED))
            return
        }
        pendingWrites[requestCode] = PendingWrite(bytes, onResult)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_TITLE, suggestedName)
        }
        runCatching { activity.startActivityForResult(intent, requestCode) }
            .onFailure {
                pendingWrites.remove(requestCode)
                onResult(ScoreExportOutcome(ScoreExportResult.FAILED))
            }
    }

    /**
     * T-0507 相机导入：系统相机把照片写进 MediaStore 的 Pictures/GuitarScore（API 29+ 不需要
     * 存储权限；更老的系统明确报不可用而不是悄悄失败）。回调 [error] 非空表示不可用/失败。
     */
    fun captureImage(onResult: (name: String, bytes: ByteArray?, error: String?) -> Unit) {
        val activity = currentActivity
        if (activity == null) {
            onResult("", null, "界面尚未就绪，请稍后再试")
            return
        }
        if (Build.VERSION.SDK_INT < 29) {
            onResult("", null, "Android 9 及以下暂不支持相机导入，请改用相册或文件导入")
            return
        }
        if (pendingCapture != null) {
            onResult("", null, "已有相机面板在打开，请先完成或取消")
            return
        }
        val resolver = context().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "guitarscore-${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GuitarScore")
        }
        val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
        if (uri == null) {
            onResult("", null, "无法创建相机照片文件，请检查存储空间")
            return
        }
        pendingCapture = PendingCapture(uri, onResult)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        runCatching { activity.startActivityForResult(intent, REQUEST_RECOGNITION_CAMERA) }
            .onFailure {
                pendingCapture = null
                runCatching { resolver.delete(uri, null, null) }
                onResult("", null, "这台设备没有可用相机应用，请改用相册或文件导入")
            }
    }

    fun requestPermission(permission: String, requestCode: Int, onResult: (Boolean) -> Unit) {
        val activity = currentActivity
        if (activity == null) {
            onResult(false)
            return
        }
        if (activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
            return
        }
        pendingPermissions[requestCode] = onResult
        activity.requestPermissions(arrayOf(permission), requestCode)
    }

    /** 由 MainActivity.onActivityResult 转发。 */
    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        pendingPhotoGroups.remove(requestCode)?.let { pending ->
            if (resultCode != Activity.RESULT_OK || data == null) {
                pending(emptyList())
                return
            }
            val uris = mutableListOf<Uri>()
            val clip = data.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
            }
            data.data?.let { if (uris.isEmpty()) uris.add(it) }
            if (uris.isEmpty()) {
                pending(emptyList())
                return
            }
            thread(name = "guitar-score-photo-group-$requestCode") {
                val picked = uris.map { uri -> displayName(uri) to readUriBytes(uri) }
                mainHandler.post { pending(picked) }
            }
            return
        }
        if (requestCode == REQUEST_RECOGNITION_CAMERA) {
            val capture = pendingCapture ?: return
            pendingCapture = null
            if (resultCode != Activity.RESULT_OK) {
                // 用户取消：删掉刚插入的空占位，相册里不留垃圾。
                runCatching { context().contentResolver.delete(capture.uri, null, null) }
                capture.onResult("", null, null)
                return
            }
            thread(name = "guitar-score-camera") {
                val name = displayName(capture.uri)
                val bytes = readUriBytes(capture.uri)
                if (bytes == null) runCatching { context().contentResolver.delete(capture.uri, null, null) }
                mainHandler.post {
                    capture.onResult(name, bytes, if (bytes == null) "相机照片读取失败，请重拍" else null)
                }
            }
            return
        }
        pendingWrites.remove(requestCode)?.let { pending ->
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                pending.onResult(ScoreExportOutcome(ScoreExportResult.CANCELLED))
                return
            }
            thread(name = "guitar-score-export-$requestCode") {
                val ok = runCatching {
                    context().contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(pending.bytes)
                        out.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
                val savedName = if (ok) displayName(uri) else null
                mainHandler.post {
                    pending.onResult(
                        if (ok) {
                            ScoreExportOutcome(ScoreExportResult.SAVED, savedName)
                        } else {
                            ScoreExportOutcome(ScoreExportResult.FAILED)
                        },
                    )
                }
            }
            return
        }
        val pending = pendingDocuments.remove(requestCode) ?: return
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) {
            pending.onResult("", null)
            return
        }
        thread(name = "guitar-score-pick-$requestCode") {
            val name = displayName(uri)
            val bytes = readUriBytes(uri)
            mainHandler.post { pending.onResult(name, bytes) }
        }
    }

    /** 由 MainActivity.onRequestPermissionsResult 转发。 */
    fun onRequestPermissionsResult(requestCode: Int, granted: Boolean) {
        pendingPermissions.remove(requestCode)?.invoke(granted)
    }

    private fun displayName(uri: Uri): String {
        runCatching {
            context().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) return cursor.getString(index)
                    }
                }
        }
        return uri.lastPathSegment ?: "picked"
    }

    private fun readUriBytes(uri: Uri): ByteArray? = runCatching {
        context().contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()
}
