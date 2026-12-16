package com.guitarscore.app

import java.net.HttpURLConnection
import java.net.URL

/** jvm：与 Android 同实现，只用于单元测试/开发预览；测试使用注入的假翻译器，不访问网络。 */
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
