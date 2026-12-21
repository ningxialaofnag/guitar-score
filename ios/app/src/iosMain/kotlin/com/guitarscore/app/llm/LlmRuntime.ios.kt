@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.HttpWireResponse
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.HTTPBody
import platform.Foundation.HTTPMethod
import platform.Foundation.setValue
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import platform.posix.memcpy

private fun llmBytes(data: NSData?): ByteArray? {
    if (data == null) return null
    val n = data.length.toInt(); if (n <= 0) return null
    val out = ByteArray(n)
    out.usePinned { memcpy(it.addressOf(0), data.bytes, n.convert()) }
    return out
}

private fun llmNSData(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { NSData.dataWithBytes(it.addressOf(0), bytes.size.convert()) }
}

private fun llmDocuments(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

actual fun readLlmProviderConfigText(): String? {
    val env = NSProcessInfo.processInfo.environment["GUITAR_SCORE_LLM_CONFIG"] as? String
    val path = if (!env.isNullOrBlank()) env else llmDocuments() + "/llm-provider.json"
    if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
    return llmBytes(NSData.dataWithContentsOfFile(path))?.decodeToString()
}

actual fun writeLlmProviderConfigText(text: String): Boolean {
    val env = NSProcessInfo.processInfo.environment["GUITAR_SCORE_LLM_CONFIG"] as? String
    val path = if (!env.isNullOrBlank()) env else llmDocuments() + "/llm-provider.json"
    val data = llmNSData(text.encodeToByteArray()) ?: return false
    return data.writeToFile(path, atomically = true)
}

actual fun encodeBase64Llm(bytes: ByteArray): String =
    llmNSData(bytes)?.base64EncodedStringWithOptions(0u) ?: ""

actual suspend fun platformPostJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
    withContext(Dispatchers.Default) {
        val urlObj = NSURL.URLWithString(url) ?: error("非法模型端点 URL")
        val req = NSMutableURLRequest(uRL = urlObj)
        req.HTTPMethod = "POST"
        req.HTTPBody = llmNSData(body.encodeToByteArray())
        for ((k, v) in headers) req.setValue(v, forHTTPHeaderField = k)
        val cfg = NSURLSessionConfiguration.defaultSessionConfiguration
        val sec = timeoutMs / 1000.0
        cfg.timeoutIntervalForRequest = sec
        cfg.timeoutIntervalForResource = sec
        val session = NSURLSession.sessionWithConfiguration(cfg)
        val done = dispatch_semaphore_create(0)
        var data: NSData? = null
        var status = 0L
        val task = session.dataTaskWithRequest(req) { d, response, _ ->
            data = d; status = (response as? NSHTTPURLResponse)?.statusCode ?: 0L
            dispatch_semaphore_signal(done)
        }
        task.resume()
        val wait = dispatch_semaphore_wait(done, dispatch_time(DISPATCH_TIME_NOW, (timeoutMs + 5000L) * 1_000_000L))
        if (wait != 0L) {
            task.cancel()
            session.invalidateAndCancel()
            error("模型请求超时")
        }
        session.finishTasksAndInvalidate()
        HttpWireResponse(status.toInt(), llmBytes(data)?.decodeToString() ?: "")
    }

actual fun encodeGrayJpegLlm(gray: GrayImage, quality: Int): ByteArray {
    val rgba = ByteArray(gray.width * gray.height * 4)
    var s = 0; var d = 0
    while (s < gray.pixels.size) {
        val v = gray.pixels[s].toInt() and 255
        rgba[d] = v.toByte(); rgba[d + 1] = v.toByte(); rgba[d + 2] = v.toByte(); rgba[d + 3] = 255.toByte()
        s++; d += 4
    }
    val info = ImageInfo(gray.width, gray.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
    val image = Image.makeRaster(info, rgba, gray.width * 4)
    val encoded = image.encodeToData(EncodedImageFormat.JPEG, quality) ?: error("JPEG 编码失败")
    return encoded.bytes
}

actual fun saveLlmRunEvidenceJson(pageIndex: Int, json: String): String? = runCatching {
    val dir = llmDocuments() + "/RecognitionRuns"
    NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
    val name = "run-p${pageIndex + 1}-${(NSDate().timeIntervalSince1970 * 1000).toLong()}.json"
    val path = "$dir/$name"
    if (!llmNSData(json.encodeToByteArray())!!.writeToFile(path, atomically = true)) error("写入失败")
    path
}.getOrNull()
