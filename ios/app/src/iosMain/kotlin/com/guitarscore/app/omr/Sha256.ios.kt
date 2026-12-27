@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app.omr

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH

actual fun sha256Hex(bytes: ByteArray): String {
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH.toInt())
    if (bytes.isNotEmpty()) {
        bytes.usePinned { input ->
            digest.usePinned { output ->
                CC_SHA256(input.addressOf(0), bytes.size.convert(), output.addressOf(0).reinterpret())
            }
        }
    }
    return digest.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
