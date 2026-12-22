package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.HttpWireResponse

/** 本机新识别宿主回环请求所需的平台传输；不再用于旧识别或旧模型配置。 */
expect fun encodeBase64Llm(bytes: ByteArray): String
expect suspend fun platformPostJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse

internal fun rgbToGray(width: Int, height: Int, rgb: ByteArray): GrayImage {
    require(rgb.size >= width * height * 3)
    val out = ByteArray(width * height)
    var s = 0; var d = 0
    while (d < out.size) {
        val r = rgb[s].toInt() and 255; val g = rgb[s + 1].toInt() and 255; val b = rgb[s + 2].toInt() and 255
        out[d] = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255).toByte()
        s += 3; d++
    }
    return GrayImage(width, height, out)
}
