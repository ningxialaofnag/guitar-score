@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.HttpWireResponse
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataWithBytes
import platform.Foundation.HTTPBody
import platform.Foundation.HTTPMethod
import platform.Foundation.setValue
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

/**
 * One reusable URL session.  The recognition host is polled once per system,
 * so creating and invalidating a new session for every row discarded the
 * loopback connection each time.  The caller's semaphore continues to bound
 * the complete call to its requested timeout.
 */
private val sharedHttpSession: NSURLSession = run {
    val cfg = NSURLSessionConfiguration.defaultSessionConfiguration
    NSURLSession.sessionWithConfiguration(cfg)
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
        val done = dispatch_semaphore_create(0)
        var data: NSData? = null
        var status = 0L
        val task = sharedHttpSession.dataTaskWithRequest(req) { d, response, _ ->
            data = d; status = (response as? NSHTTPURLResponse)?.statusCode ?: 0L
            dispatch_semaphore_signal(done)
        }
        task.resume()
        val wait = dispatch_semaphore_wait(done, dispatch_time(DISPATCH_TIME_NOW, (timeoutMs + 5000L) * 1_000_000L))
        if (wait != 0L) {
            task.cancel()
            error("模型请求超时")
        }
        HttpWireResponse(status.toInt(), llmBytes(data)?.decodeToString() ?: "")
    }
