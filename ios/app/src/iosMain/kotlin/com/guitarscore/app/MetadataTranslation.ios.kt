@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.dataTaskWithURL
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import platform.posix.memcpy

/** R-1：iOS 翻译请求必须有上限，不能像 NSData.dataWithContentsOfURL 那样无限等。 */
private const val TRANSLATION_TIMEOUT_SECONDS = 15.0

actual fun fetchMetadataTranslationJson(text: String, isActive: () -> Boolean): String? {
    if (!isActive()) return null
    val url = NSURL.URLWithString(metadataTranslationRequestUrl(text)) ?: return null
    val configuration = NSURLSessionConfiguration.defaultSessionConfiguration
    configuration.timeoutIntervalForRequest = TRANSLATION_TIMEOUT_SECONDS
    configuration.timeoutIntervalForResource = TRANSLATION_TIMEOUT_SECONDS
    val session = NSURLSession.sessionWithConfiguration(configuration)
    val done = dispatch_semaphore_create(0)
    var data: NSData? = null
    val task = session.dataTaskWithURL(url) { responseData, _, _ ->
        data = responseData
        dispatch_semaphore_signal(done)
    }
    task.resume()
    // R-1：按 50ms 粒度轮询取消信号与 17 秒硬上限；取消时直接 cancel task。
    var waitedMs = 0L
    while (true) {
        val signalled = dispatch_semaphore_wait(
            done,
            dispatch_time(DISPATCH_TIME_NOW, 50L * 1_000_000L),
        ) == 0L
        if (signalled) break
        waitedMs += 50
        if (!isActive() || waitedMs >= 17_000L) {
            task.cancel()
            session.invalidateAndCancel()
            return null
        }
    }
    session.finishTasksAndInvalidate()
    val body = data ?: return null
    val length = body.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), body.bytes, length.convert())
    }
    return bytes.decodeToString()
}

actual fun platformMetadataTranslator(): CancellableMetadataTranslator = defaultMetadataTranslator()
