package com.guitarscore.app

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** jvm：与 Android 同实现，只用于单元测试/开发预览；测试使用注入的假翻译器，不访问网络。 */
actual fun fetchMetadataTranslationJson(text: String, isActive: () -> Boolean): String? {
    if (!isActive()) return null
    return runCatching {
        val connection = URL(metadataTranslationRequestUrl(text)).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "GuitarScore/1.0 (metadata translation)")
        // R-1：看门线程在 isActive 变 false 时 disconnect，唤醒阻塞的 inputStream 读。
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
