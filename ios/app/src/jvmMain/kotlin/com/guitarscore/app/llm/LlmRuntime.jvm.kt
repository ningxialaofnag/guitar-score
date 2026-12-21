package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.HttpWireResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

actual fun readLlmProviderConfigText(): String? {
    val env = System.getenv("GUITAR_SCORE_LLM_CONFIG")
    val p = if (!env.isNullOrBlank()) Path.of(env)
    else Path.of(System.getProperty("user.home"), "Documents", "guitar-score-llm-provider.json")
    return if (Files.isRegularFile(p)) Files.readString(p) else null
}

actual fun writeLlmProviderConfigText(text: String): Boolean = runCatching {
    val env = System.getenv("GUITAR_SCORE_LLM_CONFIG")
    val p = if (!env.isNullOrBlank()) Path.of(env)
    else Path.of(System.getProperty("user.home"), "Documents", "guitar-score-llm-provider.json")
    p.parent?.let { Files.createDirectories(it) }
    Files.writeString(p, text)
    true
}.getOrDefault(false)

actual fun encodeBase64Llm(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

private val jvmHttp: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build()

actual suspend fun platformPostJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
    withContext(Dispatchers.IO) {
        val b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMillis(timeoutMs))
            .POST(HttpRequest.BodyPublishers.ofString(body))
        for ((k, v) in headers) b.header(k, v)
        val r = jvmHttp.send(b.build(), HttpResponse.BodyHandlers.ofString())
        HttpWireResponse(r.statusCode(), r.body())
    }

actual fun encodeGrayJpegLlm(gray: GrayImage, quality: Int): ByteArray {
    val img = BufferedImage(gray.width, gray.height, BufferedImage.TYPE_INT_RGB)
    val row = IntArray(gray.width)
    for (y in 0 until gray.height) {
        for (x in 0 until gray.width) { val v = gray[x, y]; row[x] = (v shl 16) or (v shl 8) or v }
        img.setRGB(0, y, gray.width, 1, row, 0, gray.width)
    }
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    val out = ByteArrayOutputStream()
    ImageIO.createImageOutputStream(out).use { ios ->
        writer.output = ios
        val p = writer.defaultWriteParam
        p.compressionMode = ImageWriteParam.MODE_EXPLICIT
        p.compressionQuality = quality / 100f
        writer.write(null, IIOImage(img, null, null), p)
    }
    writer.dispose()
    return out.toByteArray()
}

actual fun saveLlmRunEvidenceJson(pageIndex: Int, json: String): String? = runCatching {
    val dir = Path.of(System.getProperty("user.home"), "Documents", "GuitarScore-RecognitionRuns")
    Files.createDirectories(dir)
    val out = dir.resolve("run-p${pageIndex + 1}-${System.currentTimeMillis()}.json")
    Files.writeString(out, json)
    out.toString()
}.getOrNull()
