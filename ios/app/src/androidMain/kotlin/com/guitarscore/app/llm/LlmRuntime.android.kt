package com.guitarscore.app.llm

import android.graphics.Bitmap
import android.util.Base64
import com.guitarscore.app.AndroidHost
import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.HttpWireResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

actual fun readLlmProviderConfigText(): String? {
    val f = File(AndroidHost.filesDir(), "llm-provider.json")
    return if (f.isFile) runCatching { f.readText() }.getOrNull() else null
}

actual fun writeLlmProviderConfigText(text: String): Boolean = runCatching {
    val f = File(AndroidHost.filesDir(), "llm-provider.json")
    f.writeText(text)
    true
}.getOrDefault(false)

actual fun encodeBase64Llm(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

actual suspend fun platformPostJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
    withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = 30_000; c.readTimeout = timeoutMs.toInt()
            c.doOutput = true
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.outputStream.use { it.write(body.encodeToByteArray()) }
            val status = c.responseCode
            val stream = if (status in 200..299) c.inputStream else c.errorStream
            HttpWireResponse(status, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
        } finally { c.disconnect() }
    }

actual fun encodeGrayJpegLlm(gray: GrayImage, quality: Int): ByteArray {
    val pixels = IntArray(gray.width * gray.height)
    for (y in 0 until gray.height) for (x in 0 until gray.width) {
        val v = gray[x, y]
        pixels[y * gray.width + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val bmp = Bitmap.createBitmap(pixels, gray.width, gray.height, Bitmap.Config.ARGB_8888)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
    bmp.recycle()
    return out.toByteArray()
}

actual fun saveLlmRunEvidenceJson(pageIndex: Int, json: String): String? = runCatching {
    val dir = File(AndroidHost.filesDir(), "RecognitionRuns")
    dir.mkdirs()
    val out = File(dir, "run-p${pageIndex + 1}-${System.currentTimeMillis()}.json")
    out.writeText(json)
    out.absolutePath
}.getOrNull()
