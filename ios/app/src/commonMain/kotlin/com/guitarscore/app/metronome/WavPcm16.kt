package com.guitarscore.app.metronome

import kotlin.math.min

/** 解析出的 PCM16 单声道 WAV 内容。 */
data class WavPcm16(
    val pcm: ShortArray,
    val sampleRateHz: Int,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = pcm.contentHashCode() * 31 + sampleRateHz
}

/**
 * 从 RIFF/WAVE 里取 PCM16 单声道数据与采样率。
 *
 * 只面向本 App 自己生成（`encodeWavPcm16` / 播放链路）的规范 WAV：无压缩、PCM16、单声道；
 * 别的格式返回 null 而不是尽力解释——节拍器用不到也不该悄悄播放半个文件。
 */
fun parseWavPcm16(bytes: ByteArray): WavPcm16? {
    if (bytes.size < 44) return null
    if (!bytes.startsWithAscii(0, "RIFF") || !bytes.startsWithAscii(8, "WAVE")) return null
    var pos = 12
    var sampleRate = 0
    var channels = 0
    var bits = 0
    while (pos + 8 <= bytes.size) {
        val id = bytes.decodeToString(startIndex = pos, endIndex = pos + 4)
        val size = le32(bytes, pos + 4)
        if (size < 0) return null
        val payload = pos + 8
        when (id) {
            "fmt " -> {
                if (payload + 16 > bytes.size) return null
                channels = le16(bytes, payload + 2)
                sampleRate = le32(bytes, payload + 4)
                bits = le16(bytes, payload + 14)
            }
            "data" -> {
                val available = min(size, bytes.size - payload)
                if (channels != 1 || bits != 16 || sampleRate <= 0) return null
                val count = available / 2
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val lo = bytes[payload + i * 2].toInt() and 0xFF
                    val hi = bytes[payload + i * 2 + 1].toInt()
                    pcm[i] = ((hi shl 8) or lo).toShort()
                }
                return WavPcm16(pcm = pcm, sampleRateHz = sampleRate)
            }
        }
        pos = payload + size + (size and 1)
    }
    return null
}

private fun ByteArray.startsWithAscii(offset: Int, text: String): Boolean {
    if (offset + text.length > size) return false
    for (i in text.indices) if (this[offset + i] != text[i].code.toByte()) return false
    return true
}

private fun le16(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

private fun le32(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)
