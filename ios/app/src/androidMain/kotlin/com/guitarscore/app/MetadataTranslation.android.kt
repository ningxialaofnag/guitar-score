package com.guitarscore.app

import java.net.HttpURLConnection
import java.net.URL

/**
 * Android：阻塞式 HTTPS GET，调用方保证在后台线程（应用内用 Dispatchers.Default）。
 * 连接/读取超时合计约 20 秒；任何失败都返回 null，界面保留原文。
 */
actual fun fetchMetadataTranslationJson(text: String): String? = runCatching {
    val connection = URL(metadataTranslationRequestUrl(text)).openConnection() as HttpURLConnection
    connection.connectTimeout = 8000
    connection.readTimeout = 12000
    connection.requestMethod = "GET"
    connection.setRequestProperty("Accept", "application/json")
    connection.setRequestProperty("User-Agent", "GuitarScore/1.0 (metadata translation)")
    try {
        if (connection.responseCode !in 200..299) return@runCatching null
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}.getOrNull()

actual fun platformMetadataTranslator(): MetadataTranslator = defaultMetadataTranslator()
