package com.guitarscore.app

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android：阻塞式 HTTPS GET，调用方保证在后台线程（应用内用 Dispatchers.Default）。
 * 连接/读取超时合计约 20 秒；任何失败都返回 null，界面保留原文。
 */
actual fun fetchMetadataTranslationJson(text: String, isActive: () -> Boolean): String? {
    if (!isActive()) return null
    return runCatching {
    val connection = URL(metadataTranslationRequestUrl(text)).openConnection() as HttpURLConnection
    connection.connectTimeout = 8000
    connection.readTimeout = 12000
    connection.requestMethod = "GET"
    connection.setRequestProperty("Accept", "application/json")
    connection.setRequestProperty("User-Agent", "GuitarScore/1.0 (metadata translation)")
    // R-1：在途请求也要能取消。HttpURLConnection 的阻塞读只能由另一线程
    // disconnect 唤醒；轮询 isActive 的看门线程在协程取消后立即断开连接。
    val finished = AtomicBoolean(false)
    val watcher = Thread {
        try {
            while (!finished.get() && isActive()) Thread.sleep(50)
            if (!finished.get() && !isActive()) connection.disconnect()
        } catch (_: InterruptedException) {
        }
    }
    watcher.isDaemon = true
    watcher.start()
    try {
        if (connection.responseCode !in 200..299) return@runCatching null
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        finished.set(true)
        watcher.interrupt()
        connection.disconnect()
    }
    }.getOrNull()
}

actual fun platformMetadataTranslator(): CancellableMetadataTranslator = defaultMetadataTranslator()
