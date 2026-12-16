@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.posix.memcpy

actual fun fetchMetadataTranslationJson(text: String): String? {
    val url = NSURL.URLWithString(metadataTranslationRequestUrl(text)) ?: return null
    val data = NSData.dataWithContentsOfURL(url) ?: return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes.decodeToString()
}

actual fun platformMetadataTranslator(): MetadataTranslator = defaultMetadataTranslator()
