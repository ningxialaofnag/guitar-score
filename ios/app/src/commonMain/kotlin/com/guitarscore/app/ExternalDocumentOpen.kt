package com.guitarscore.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.io.encoding.Base64

/**
 * R79/R80：从系统「用其他 App 打开 / 共享到吉他谱务」送来的一份文件。
 *
 * [bytes] 为 null 表示系统选择器给了 URL，但宿主没能读到它（文件被移走、提供方不可读等）。
 */
internal data class ExternalDocumentOffer(
    val serial: Long,
    val name: String,
    val bytes: ByteArray?,
    val kind: ExternalDocumentKind,
)

/** 文件交给哪条既有入库链路：MusicXML 指法谱，还是只读的 PDF / 图片原谱。 */
internal enum class ExternalDocumentKind { MUSIC_XML, ORIGINAL }

private val EXTERNAL_ORIGINAL_EXTENSIONS = setOf(
    "pdf", "png", "jpg", "jpeg", "heic", "heif", "tif", "tiff", "webp", "bmp",
)

/** 按扩展名选用途；真正的格式校验仍由各自的导入器做，这里不凭扩展名伪造支持。 */
internal fun externalDocumentKind(name: String): ExternalDocumentKind {
    val extension = name.trim().substringAfterLast('.', "").lowercase()
    return if (extension in EXTERNAL_ORIGINAL_EXTENSIONS) {
        ExternalDocumentKind.ORIGINAL
    } else {
        ExternalDocumentKind.MUSIC_XML
    }
}

/**
 * 外来到文件的进程内收件箱。iOS 的 `SceneDelegate` 通过 [ExternalDocumentBridge]
 * 投递；根界面只按收到它的那一刻处理一次。
 */
internal object ExternalDocumentInbox {
    var pending: List<ExternalDocumentOffer> by mutableStateOf(emptyList())
        private set

    private var nextSerial = 0L

    fun enqueue(name: String, encoded: String) {
        val normalized = normalizedExternalName(name)
        val bytes = runCatching { Base64.Default.decode(encoded) }.getOrNull()
        pending = pending + ExternalDocumentOffer(
            serial = ++nextSerial,
            name = normalized,
            bytes = bytes,
            kind = externalDocumentKind(normalized),
        )
    }

    fun enqueueUnreadable(name: String) {
        val normalized = normalizedExternalName(name)
        pending = pending + ExternalDocumentOffer(
            serial = ++nextSerial,
            name = normalized,
            bytes = null,
            kind = externalDocumentKind(normalized),
        )
    }

    private fun normalizedExternalName(name: String): String =
        name.trim().ifBlank { "未命名乐谱.musicxml" }

    internal fun consume(serial: Long) {
        pending = pending.filterNot { it.serial == serial }
    }

    internal fun resetForTest() {
        pending = emptyList()
        nextSerial = 0L
    }
}

/**
 * Swift 宿主（ios/host/main.swift）唯一需要知道的入口。
 *
 * Swift 端先 `startAccessingSecurityScopedResource` 读走文件，再把内容编成 Base64 交来：
 * 这样外部授权在 Swift 的文件读取结束时就能归还，异步解析与入库不再碰外部路径。
 */
object ExternalDocumentBridge {
    fun openDocument(name: String, base64: String) {
        ExternalDocumentInbox.enqueue(name, base64)
    }

    fun openDocumentFailed(name: String) {
        ExternalDocumentInbox.enqueueUnreadable(name)
    }
}

/** 宿主没能读文件时的白话说明，不把 NSFileRead 等系统错误原文直接甩给用户。 */
internal fun externalDocumentUnreadableFailure(
    name: String,
    kind: ExternalDocumentKind = ExternalDocumentKind.MUSIC_XML,
): LibraryImportFailure {
    val displayName = name.trim().ifBlank { "这份乐谱" }.take(80)
    return if (kind == ExternalDocumentKind.ORIGINAL) {
        LibraryImportFailure(
            title = "无法打开这份原谱",
            message = "系统没能读取「$displayName」。文件可能已被移动或不再可读，请先把它保存到「文件」App 后再试。",
            footnote = "这次没有把任何原谱写进曲库。",
            retryOriginal = true,
        )
    } else {
        LibraryImportFailure(
            title = "无法打开这份 MusicXML",
            message = "系统没能读取「$displayName」。文件可能已被移动或不再可读，请先把它保存到「文件」App 后再试。",
        )
    }
}

/** 原谱入库失败（目录不可写、空文件等）时仍给可行动的说明，不把异常原文露给用户。 */
internal fun externalOriginalImportFailure(name: String): LibraryImportFailure {
    val displayName = name.trim().ifBlank { "这份原谱" }.take(80)
    return LibraryImportFailure(
        title = "无法打开这份原谱",
        message = "「$displayName」没能存进原谱库。请确认文件没有损坏，或换一份 PDF / 图片后再试。",
        footnote = "这次没有把任何原谱写进曲库。",
        retryOriginal = true,
    )
}
