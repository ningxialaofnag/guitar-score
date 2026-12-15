package com.guitarscore.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
    const val REQUEST_RECORD_AUDIO = 2001

    @Volatile
    private var applicationContext: Context? = null

    @Volatile
    private var currentActivity: Activity? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private class PendingDocument(val onResult: (String, ByteArray?) -> Unit)

    private val pendingDocuments = HashMap<Int, PendingDocument>()
    private val pendingPermissions = HashMap<Int, (Boolean) -> Unit>()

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
