package com.guitarscore.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PcmNormalizerTest {

    @Test
    fun `stereo downmix averages channels`() {
        val interleaved = floatArrayOf(1f, 0f, 0.5f, 0.5f, -1f, 1f)
        val mono = PcmNormalizer.downmixToMono(interleaved, 2)
        assertContentEquals(floatArrayOf(0.5f, 0.5f, 0f), mono)
    }

    @Test
    fun `mono downmix returns a sanitized copy`() {
        val input = floatArrayOf(Float.NaN, 2f, -2f, 0.25f)
        val mono = PcmNormalizer.downmixToMono(input, 1)
        assertContentEquals(floatArrayOf(0f, 1f, -1f, 0.25f), mono)
        assertTrue(mono !== input)
    }

    @Test
    fun `pcm16 little endian decodes full scale and silence`() {
        // 0, 32767, -32768 little-endian
        val bytes = byteArrayOf(
            0x00, 0x00,
            0xFF.toByte(), 0x7F,
            0x00, 0x80.toByte(),
        )
        val decoded = PcmNormalizer.decodePcm16Le(bytes)
        assertEquals(3, decoded.size)
        assertEquals(0f, decoded[0])
        assertTrue(abs(decoded[1] - 32767f / 32768f) < 1e-6)
        assertEquals(-1f, decoded[2])
    }

    @Test
    fun `pcm16 drops a dangling odd byte instead of crashing`() {
        val decoded = PcmNormalizer.decodePcm16Le(byteArrayOf(0x00, 0x40, 0x7F))
        assertEquals(1, decoded.size)
        assertEquals(0.5f, decoded[0])
    }
}

class PcmChunkerTest {

    @Test
    fun `chunks carry exact timestamps and sequence numbers`() {
        val chunker = PcmChunker(sampleRateHz = 1000, frameSizeSamples = 4)
        val first = chunker.push(floatArrayOf(1f, 2f, 3f), startTimeSeconds = 10.0)
        assertTrue(first.isEmpty())
        val second = chunker.push(floatArrayOf(4f, 5f, 6f), startTimeSeconds = 10.0)
        assertEquals(1, second.size)
        assertEquals("cap-0", second[0].chunk_id)
        assertContentEquals(floatArrayOf(1f, 2f, 3f, 4f), second[0].samples)
        assertEquals(10.0, second[0].start_time_seconds, 1e-12)
        assertEquals(0L, second[0].sequence_number)

        val third = chunker.push(floatArrayOf(7f, 8f), startTimeSeconds = 10.0)
        assertEquals(1, third.size)
        assertEquals(4.0 / 1000.0 + 10.0, third[0].start_time_seconds, 1e-12)
        assertEquals(1L, third[0].sequence_number)
        assertEquals(0, chunker.pendingSamples)
    }

    @Test
    fun `one push can emit several chunks`() {
        val chunker = PcmChunker(sampleRateHz = 100, frameSizeSamples = 2)
        val chunks = chunker.push(floatArrayOf(1f, 2f, 3f, 4f, 5f), startTimeSeconds = 0.0)
        assertEquals(2, chunks.size)
        assertContentEquals(floatArrayOf(1f, 2f), chunks[0].samples)
        assertContentEquals(floatArrayOf(3f, 4f), chunks[1].samples)
        assertEquals(0.02, chunks[1].start_time_seconds, 1e-12)
        assertEquals(1, chunker.pendingSamples)
    }

    @Test
    fun `reset clears pending samples and restarts sequence`() {
        val chunker = PcmChunker(sampleRateHz = 100, frameSizeSamples = 4)
        chunker.push(floatArrayOf(1f, 2f, 3f), startTimeSeconds = 0.0)
        chunker.reset(startTimeSeconds = 5.0)
        assertEquals(0, chunker.pendingSamples)
        val chunks = chunker.push(floatArrayOf(1f, 2f, 3f, 4f), startTimeSeconds = 5.0)
        assertEquals(1, chunks.size)
        assertEquals(0L, chunks[0].sequence_number)
        assertEquals(5.0, chunks[0].start_time_seconds, 1e-12)
    }
}

class NoiseSuppressorTest {

    private val rate = 44_100
    private val block = 512

    @Test
    fun `high pass rejects dc and very low frequencies but keeps guitar range`() {
        val suppressor = NoiseSuppressor(rate)
        val low = process(suppressor, sine(20.0, 0.8, rate, rate), block)
        val lowRms = rms(low.copyOfRange(low.size - 20 * block, low.size))
        assertTrue(lowRms < 0.3, "20 Hz 应被高通压掉，实际 RMS=$lowRms")

        val fresh = NoiseSuppressor(rate)
        val mid = process(fresh, sine(440.0, 0.8, rate, rate), block)
        val midRms = rms(mid.copyOfRange(mid.size - 20 * block, mid.size))
        assertTrue(midRms > 0.55, "440 Hz 应基本通过，实际 RMS=$midRms")
    }

    @Test
    fun `dc offset is removed`() {
        val suppressor = NoiseSuppressor(rate)
        val input = FloatArray(rate) { 0.3f }
        val output = process(suppressor, input, block)
        val tail = output.copyOfRange(output.size - 20 * block, output.size)
        assertTrue(abs(tail.average()) < 0.01, "直流应被阻断，实际均值=${tail.average()}")
    }

    @Test
    fun `stationary broadband noise is attenuated after the floor adapts`() {
        val random = Random(7)
        val noise = FloatArray(rate * 2) { (random.nextDouble(-0.01, 0.01)).toFloat() }
        val suppressor = NoiseSuppressor(rate)
        val output = process(suppressor, noise, block)
        val from = output.size - 40 * block
        val inputRms = rms(noise.copyOfRange(from, noise.size))
        val outputRms = rms(output.copyOfRange(from, output.size))
        val attenuationDb = 20.0 * kotlin.math.log10(inputRms / outputRms)
        println("noise gate: inputRms=$inputRms outputRms=$outputRms attenuation=${attenuationDb}dB floor=${suppressor.noiseFloorDbfs} gain=${suppressor.currentGain}")
        assertTrue(
            outputRms < inputRms * 0.3,
            "噪声应至少压 10 dB，输入=$inputRms 输出=$outputRms 底噪=${suppressor.noiseFloorDbfs}",
        )
    }

    @Test
    fun `a pluck after silence opens the gate within one block`() {
        val random = Random(11)
        val suppressor = NoiseSuppressor(rate)
        val silenceNoise = FloatArray(rate) { (random.nextDouble(-0.01, 0.01)).toFloat() }
        process(suppressor, silenceNoise, block)
        // 先让门在底噪上关到最小。
        for (i in 0 until 40) suppressor.processInPlace(FloatArray(block) { (random.nextDouble(-0.01, 0.01)).toFloat() })

        val tone = sine(440.0, 0.3, rate, block * 4)
        val out = FloatArray(tone.size)
        for (offset in tone.indices step block) {
            val part = tone.copyOfRange(offset, offset + block)
            suppressor.processInPlace(part)
            part.copyInto(out, offset)
        }
        val firstBlockRms = rms(out.copyOfRange(0, block))
        assertTrue(firstBlockRms > 0.1, "拨弦起音应在一块的 1 ms 内开门，实际首块 RMS=$firstBlockRms")
    }

    @Test
    fun `same input is deterministic`() {
        val random = Random(3)
        val input = FloatArray(rate) { (random.nextDouble(-0.2, 0.2)).toFloat() }
        val a = process(NoiseSuppressor(rate), input.copyOf(), block)
        val b = process(NoiseSuppressor(rate), input.copyOf(), block)
        assertContentEquals(a, b)
    }

    @Test
    fun `mains notch removes 50 hz hum while leaving the low e string alone`() {
        val hum = sine(50.0, 0.5, rate, rate)
        val humOut = process(NoiseSuppressor(rate), hum.copyOf(), block)
        val humFrom = humOut.size - 20 * block
        val humInputRms = rms(hum.copyOfRange(humFrom, hum.size))
        val humOutputRms = rms(humOut.copyOfRange(humFrom, humOut.size))
        val humAttenuationDb = 20.0 * kotlin.math.log10(humInputRms / humOutputRms)
        println("mains notch: 50Hz input=$humInputRms output=$humOutputRms attenuation=${humAttenuationDb}dB")
        assertTrue(humAttenuationDb > 25.0, "50 Hz 应被陷波压掉（至少 25 dB），实际 ${humAttenuationDb}dB")

        val withoutNotch = process(NoiseSuppressor(rate, notchHz = 0.0), hum.copyOf(), block)
        val withoutRms = rms(withoutNotch.copyOfRange(humFrom, withoutNotch.size))
        assertTrue(
            humOutputRms < withoutRms * 0.1,
            "开启陷波后 50 Hz 应比关闭时低 20 dB 以上：开=${humOutputRms} 关=${withoutRms}",
        )

        val e2 = sine(82.41, 0.2, rate, rate)
        val e2Out = process(NoiseSuppressor(rate), e2.copyOf(), block)
        val e2InputRms = rms(e2.copyOfRange(humFrom, e2.size))
        val e2OutputRms = rms(e2Out.copyOfRange(humFrom, e2Out.size))
        assertTrue(
            e2OutputRms > e2InputRms * 0.9,
            "E2 82.41 Hz 不应被 50 Hz 陷波削掉：输入=$e2InputRms 输出=$e2OutputRms",
        )
    }

    @Test
    fun `bypass leaves samples untouched`() {
        val suppressor = NoiseSuppressor(rate, enabled = false)
        val input = floatArrayOf(0f, 0.5f, -0.5f)
        val copy = input.copyOf()
        suppressor.processInPlace(input)
        assertContentEquals(copy, input)
    }

    private fun process(suppressor: NoiseSuppressor, input: FloatArray, block: Int): FloatArray {
        val output = input.copyOf()
        for (offset in output.indices step block) {
            val end = minOf(offset + block, output.size)
            val part = output.copyOfRange(offset, end)
            suppressor.processInPlace(part)
            part.copyInto(output, offset)
        }
        return output
    }

    private fun sine(frequency: Double, amplitude: Double, sampleRate: Int, frames: Int): FloatArray {
        return FloatArray(frames) {
            (amplitude * sin(2.0 * PI * frequency * it / sampleRate)).toFloat()
        }
    }

    private fun rms(samples: FloatArray): Double {
        var sum = 0.0
        for (s in samples) sum += s.toDouble() * s
        return kotlin.math.sqrt(sum / samples.size.coerceAtLeast(1))
    }
}

class LevelMeterTest {

    @Test
    fun `silence is minus 120 dbfs and full scale is zero`() {
        assertEquals(-120.0, LevelMeter.measure(FloatArray(8)).rmsDbfs)
        val full = LevelMeter.measure(floatArrayOf(1f, -1f, 1f, -1f))
        assertEquals(0.0, full.peakDbfs, 1e-9)
        assertEquals(0.0, full.rmsDbfs, 1e-9)
    }
}
