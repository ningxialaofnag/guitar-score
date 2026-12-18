package com.guitarscore.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.io.encoding.Base64

/**
 * R79：从系统「用其他 App 打开 / 共享到吉他谱务」送来的一份 MusicXML。
 *
 * 暂存的是已经读进内存的字节，不再依赖外部 App 的临时文件授权；读完就交还系统。
 * [bytes] 为 null 表示系统选择器给了 URL，但宿主没能读到它（文件被移走、提供方不可读等）。
 */
internal data class ExternalDocumentOffer(
    val serial: Long,
    val name: String,
    val bytes: ByteArray?,
)

/**
 * 外来到文件的进程内收件箱。iOS 的 `SceneDelegate` 通过 [ExternalDocumentBridge]
 * 投递；根界面只按收到它的那一刻处理一次。
 */
internal object ExternalDocumentInbox {
    var pending: List<ExternalDocumentOffer> by mutableStateOf(emptyList())
        private set

    private var nextSerial = 0L

    fun enqueue(name: String, encoded: String) {
        val bytes = runCatching { Base64.Default.decode(encoded) }.getOrNull()
        pending = pending + ExternalDocumentOffer(
            serial = ++nextSerial,
            name = name.trim().ifBlank { "未命名乐谱.musicxml" },
            bytes = bytes,
        )
    }

    fun enqueueUnreadable(name: String) {
        pending = pending + ExternalDocumentOffer(
            serial = ++nextSerial,
            name = name.trim().ifBlank { "未命名乐谱.musicxml" },
            bytes = null,
        )
    }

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
internal fun externalDocumentUnreadableFailure(name: String): LibraryImportFailure {
    val displayName = name.trim().ifBlank { "这份乐谱" }.take(80)
    return LibraryImportFailure(
        title = "无法打开这份 MusicXML",
        message = "系统没能读取「$displayName」。文件可能已被移动或不再可读，请先把它保存到「文件」App 后再试。",
    )
}
