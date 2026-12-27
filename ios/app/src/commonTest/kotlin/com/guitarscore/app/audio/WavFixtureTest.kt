package com.guitarscore.app.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WavFixtureTest {
    private fun le16(v: Int): ByteArray = byteArrayOf((v and 0xff).toByte(), ((v ushr 8) and 0xff).toByte())
    private fun le32(v: Int): ByteArray = le16(v and 0xffff) + le16((v ushr 16) and 0xffff)
    private fun chunk(id: String, body: ByteArray): ByteArray =
        id.encodeToByteArray() + le32(body.size) + body + (if (body.size and 1 == 1) byteArrayOf(0) else byteArrayOf())

    private fun wav(samples: ShortArray, rate: Int = 8000, channels: Int = 1): ByteArray {
        val fmt = le16(1) + le16(channels) + le32(rate) + le32(rate * channels * 2) +
            le16(channels * 2) + le16(16)
        val data = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            data[i * 2] = (samples[i].toInt() and 0xff).toByte()
            data[i * 2 + 1] = ((samples[i].toInt() ushr 8) and 0xff).toByte()
        }
        return "RIFF".encodeToByteArray() + le32(4 + chunk("fmt ", fmt).size + chunk("data", data).size) +
            "WAVE".encodeToByteArray() + chunk("fmt ", fmt) + chunk("data", data)
    }

    @Test
    fun decodes_signed_16_bit_mono_without_mutating_level() {
        val decoded = decodePcm16Wav(wav(shortArrayOf(32767, -32768, 0), rate = 22050))
        assertNotNull(decoded)
        assertEquals(22050, decoded.sampleRateHz)
        assertEquals(3, decoded.samples.size)
        assertTrue(decoded.samples[0] > 0.99f)
        assertEquals(-1f, decoded.samples[1])
        assertEquals(0f, decoded.samples[2])
    }

    @Test
    fun rejects_non_wave_and_short_payloads() {
        assertNull(decodePcm16Wav(ByteArray(0)))
        assertNull(decodePcm16Wav("not a wav".encodeToByteArray()))
    }
}
