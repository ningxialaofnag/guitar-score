package com.guitarscore.app.audio

/** R157：验收录音回放的最小 WAV 解码结果；只接受 16-bit PCM，输出单声道浮点样本。 */
internal class DecodedPcmWav(
    val samples: FloatArray,
    val sampleRateHz: Int,
)

/**
 * 解析 RIFF/WAVE 的 16-bit PCM 数据块。
 *
 * 这是验收夹具的输入格式，不是播放器：未知 chunk 跳过，坏长度整体拒绝，不猜采样率。
 */
internal fun decodePcm16Wav(bytes: ByteArray): DecodedPcmWav? {
    if (bytes.size < 12 || !fourcc(bytes, 0, "RIFF") || !fourcc(bytes, 8, "WAVE")) return null
    var pos = 12
    var format = 0
    var channels = 0
    var sampleRate = 0
    var bitsPerSample = 0
    var dataOffset = -1
    var dataSize = 0
    while (pos + 8 <= bytes.size) {
        val chunkSize = le32(bytes, pos + 4)
        if (chunkSize < 0) return null
        val body = pos + 8
        if (body > bytes.size || chunkSize > bytes.size - body) return null
        if (fourcc(bytes, pos, "fmt ")) {
            if (chunkSize < 16) return null
            format = le16(bytes, body)
            channels = le16(bytes, body + 2)
            sampleRate = le32(bytes, body + 4)
            bitsPerSample = le16(bytes, body + 14)
        } else if (fourcc(bytes, pos, "data")) {
            dataOffset = body
            dataSize = chunkSize
        }
        pos = body + chunkSize + (chunkSize and 1)
    }
    if (format != 1 || channels < 1 || bitsPerSample != 16 || sampleRate <= 0) return null
    if (dataOffset < 0 || dataSize < channels * 2) return null
    val frameBytes = channels * 2
    val frames = dataSize / frameBytes
    if (frames == 0) return null
    val samples = FloatArray(frames)
    var p = dataOffset
    for (frame in 0 until frames) {
        var sum = 0.0
        for (channel in 0 until channels) {
            val raw = le16(bytes, p)
            p += 2
            sum += (if (raw >= 0x8000) raw - 0x10000 else raw) / 32768.0
        }
        samples[frame] = (sum / channels).toFloat()
    }
    return DecodedPcmWav(samples, sampleRate)
}

private fun fourcc(bytes: ByteArray, offset: Int, text: String): Boolean {
    if (offset < 0 || offset + 4 > bytes.size) return false
    for (i in 0 until 4) if (bytes[offset + i].toInt() and 0xff != text[i].code) return false
    return true
}

private fun le16(bytes: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 2 > bytes.size) return 0
    return (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
}

private fun le32(bytes: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 4 > bytes.size) return 0
    return (bytes[offset].toInt() and 0xff) or
        ((bytes[offset + 1].toInt() and 0xff) shl 8) or
        ((bytes[offset + 2].toInt() and 0xff) shl 16) or
        ((bytes[offset + 3].toInt() and 0xff) shl 24)
}
