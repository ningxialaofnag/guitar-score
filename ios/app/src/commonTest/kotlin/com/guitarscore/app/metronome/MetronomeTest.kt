package com.guitarscore.app.metronome

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 节拍器纯逻辑测试（T-0303 工具）：规格校验、点击位置、PCM 合成、WAV 往返、
 * 拍位置换算、Tap 测速的中位数与重置规则。
 */
class MetronomeTest {

    @Test
    fun spec_derives_beat_subdivision_and_bar_lengths() {
        val spec = MetronomeSpec(bpm = 100, beatsPerBar = 4, subdivision = 1)
        assertEquals(0.6, spec.beatSeconds, 1e-9)
        assertEquals(2.4, spec.barSeconds, 1e-9)
        assertEquals(4, spec.clicksPerBar)
        assertEquals(0.6, spec.subdivisionSeconds, 1e-9)

        val eighths = MetronomeSpec(bpm = 100, beatsPerBar = 3, subdivision = 2)
        assertEquals(0.3, eighths.subdivisionSeconds, 1e-9)
        assertEquals(6, eighths.clicksPerBar)
        assertEquals(1.8, eighths.barSeconds, 1e-9)

        val triplets = MetronomeSpec(bpm = 60, beatsPerBar = 2, subdivision = 3)
        assertEquals(1.0 / 3.0, triplets.subdivisionSeconds, 1e-9)
        assertEquals(6, triplets.clicksPerBar)
    }

    @Test
    fun spec_rejects_out_of_range_values() {
        assertFailsWith<IllegalArgumentException> { MetronomeSpec(bpm = 19) }
        assertFailsWith<IllegalArgumentException> { MetronomeSpec(bpm = 301) }
        assertFailsWith<IllegalArgumentException> { MetronomeSpec(beatsPerBar = 0) }
        assertFailsWith<IllegalArgumentException> { MetronomeSpec(beatsPerBar = 17) }
        assertFailsWith<IllegalArgumentException> { MetronomeSpec(subdivision = 0) }
        assertFailsWith<IllegalArgumentException> { MetronomeSpec(subdivision = 5) }
    }

    @Test
    fun click_offsets_are_sample_exact_even_offsets() {
        val spec = MetronomeSpec(bpm = 120, beatsPerBar = 2, subdivision = 2)
        val rate = 44_100
        val samples = ClickTrack.clickSamples(spec, rate)
        // 每拍 0.5 s，半拍 0.25 s = 11025 样本。
        assertEquals(listOf(0, 11025, 22050, 33075), samples.map { it.offsetSamples })
        assertEquals(listOf(true, false, false, false), samples.map { it.accent })
        assertEquals(listOf(false, true, false, true), samples.map { it.isSubdivision })
        assertEquals(listOf(0, 0, 1, 1), samples.map { it.beatIndex })
    }

    @Test
    fun pcm_has_exact_bar_length_and_clicks_are_louder_at_accent() {
        val spec = MetronomeSpec(bpm = 120, beatsPerBar = 2, subdivision = 1)
        val rate = 44_100
        val pcm = ClickTrack.synthesizePcm16(spec, rate)
        // 一小节 = 1.0 s。
        assertEquals(44_100, pcm.size)
        // 第 1 拍（重音）与第 2 拍附近都有声音；两次点击之间与结尾是静音。
        fun rms(from: Int, to: Int): Double {
            var sum = 0.0
            for (i in from until to) {
                val v = pcm[i].toDouble() / 32768.0
                sum += v * v
            }
            return kotlin.math.sqrt(sum / (to - from))
        }
        val accentRms = rms(0, 1200)
        val normalRms = rms(22_050, 22_050 + 1200)
        val gapRms = rms(15_000, 20_000)
        assertTrue(accentRms > 0.01, "重音 RMS=$accentRms")
        assertTrue(normalRms > 0.005, "正拍 RMS=$normalRms")
        assertTrue(accentRms > normalRms, "重音应比正拍响")
        assertTrue(gapRms < normalRms * 0.01, "两次点击之间应是静音")
        val peak = pcm.maxOf { abs(it.toInt()) }
        assertTrue(peak in 1..32767)
    }

    @Test
    fun subdivision_clicks_are_softer_than_on_beat_clicks() {
        val spec = MetronomeSpec(bpm = 120, beatsPerBar = 2, subdivision = 2)
        val rate = 44_100
        val pcm = ClickTrack.synthesizePcm16(spec, rate)
        fun rms(from: Int, to: Int): Double {
            var sum = 0.0
            for (i in from until to) {
                val v = pcm[i].toDouble() / 32768.0
                sum += v * v
            }
            return kotlin.math.sqrt(sum / (to - from))
        }
        // 第 2 拍（0.5 s = 22050）是正拍；第 1 拍后半拍（0.25 s = 11025）是细分。
        val onBeat = rms(22_050, 22_050 + 900)
        val subdivision = rms(11_025, 11_025 + 900)
        assertTrue(subdivision > 0.001, "细分应有声 RMS=$subdivision")
        assertTrue(onBeat > subdivision * 1.4, "正拍应明显响于细分 on=$onBeat sub=$subdivision")
    }

    @Test
    fun wav_roundtrips_pcm_and_sample_rate() {
        val spec = MetronomeSpec(bpm = 90, beatsPerBar = 3, subdivision = 1)
        val pcm = ClickTrack.synthesizePcm16(spec, 44_100)
        val wav = ClickTrack.wav(spec, 44_100)
        // 头部 44 字节 + PCM 字节数。
        assertEquals(44 + pcm.size * 2, wav.size)
        assertEquals("RIFF", wav.decodeToString(0, 4))
        assertEquals("WAVE", wav.decodeToString(8, 12))
        val parsed = assertNotNull(parseWavPcm16(wav))
        assertEquals(44_100, parsed.sampleRateHz)
        assertEquals(pcm.size, parsed.pcm.size)
        var mismatches = 0
        for (i in pcm.indices) if (pcm[i] != parsed.pcm[i]) mismatches++
        assertEquals(0, mismatches)
        // 非 RIFF 数据拒绝。
        assertNull(parseWavPcm16(ByteArray(100)))
        assertNull(parseWavPcm16(wav.copyOf(10)))
    }

    @Test
    fun beat_position_maps_to_beat_and_subdivision_across_loop_wrap() {
        val spec = MetronomeSpec(bpm = 120, beatsPerBar = 4, subdivision = 1, accentFirstBeat = true)
        // 每拍 0.5 s，一小节 2.0 s。
        val start = metronomeBeatAt(spec, 0.0)
        assertEquals(0, start.beatIndex)
        assertTrue(start.accent)
        assertEquals(0, start.subdivisionIndex)

        assertEquals(2, metronomeBeatAt(spec, 1.01).beatIndex)
        assertEquals(3, metronomeBeatAt(spec, 1.99).beatIndex)
        // 循环回绕：2.0 s → 第 0 拍重音，4.2 s → 第 0 拍。
        val wrapped = metronomeBeatAt(spec, 2.0)
        assertEquals(0, wrapped.beatIndex)
        assertTrue(wrapped.accent)
        assertEquals(0, metronomeBeatAt(spec, 4.2).beatIndex)
        // 负位置也能归到循环里。
        assertEquals(3, metronomeBeatAt(spec, -0.1).beatIndex)
        // 拍内进度 0..1。
        val quarter = metronomeBeatAt(spec, 0.25)
        assertEquals(0, quarter.beatIndex)
        assertEquals(0.5, quarter.progress, 1e-6)
    }

    @Test
    fun subdivision_positions_and_accent_toggle() {
        val spec = MetronomeSpec(bpm = 120, beatsPerBar = 2, subdivision = 2, accentFirstBeat = true)
        // 细分间隔 0.25 s：0.25 → 第 0 拍第 1 细分；0.5 → 第 1 拍正拍。
        val sub = metronomeBeatAt(spec, 0.26)
        assertEquals(0, sub.beatIndex)
        assertEquals(1, sub.subdivisionIndex)
        assertFalse(sub.accent)
        val nextBeat = metronomeBeatAt(spec, 0.5)
        assertEquals(1, nextBeat.beatIndex)
        assertEquals(0, nextBeat.subdivisionIndex)
        assertFalse(nextBeat.accent)
        assertEquals(3, metronomeBeatAt(spec, 0.75).cycleIndex)

        val noAccent = MetronomeSpec(bpm = 120, beatsPerBar = 2, subdivision = 1, accentFirstBeat = false)
        assertFalse(metronomeBeatAt(noAccent, 0.0).accent)
    }

    @Test
    fun tap_tempo_uses_median_of_last_intervals() {
        val tap = TapTempo()
        assertNull(tap.tap(0.0)) // 第 1 下不足以算速度
        assertEquals(120, tap.tap(0.5))
        assertEquals(120, tap.tap(1.0))
        // 一次不均匀的 tap（间隔 0.4 / 0.6）不把速度带偏。
        assertEquals(120, tap.tap(1.4))
        assertEquals(120, tap.tap(2.0))
    }

    @Test
    fun tap_tempo_resets_after_long_pause_and_clamps() {
        val tap = TapTempo(maxGapSeconds = 2.0)
        assertNull(tap.tap(0.0))
        assertEquals(120, tap.tap(0.5))
        // 停顿超过 2 s → 新一轮，只有 1 个点 → null。
        assertNull(tap.tap(3.0))
        assertEquals(120, tap.tap(3.5))

        val slow = TapTempo(maxGapSeconds = 10.0)
        assertNull(slow.tap(0.0))
        // 间隔 4 s = 15 BPM → 夹到下限 20。
        assertEquals(20, slow.tap(4.0))

        val fast = TapTempo(maxGapSeconds = 10.0)
        assertNull(fast.tap(0.0))
        // 间隔 0.1 s = 600 BPM → 夹到上限 300。
        assertEquals(300, fast.tap(0.1))
    }

    @Test
    fun common_tempo_shortcuts_and_beats_cover_the_whole_metronome_range() {
        // 常用速度是有序且不重复的快捷落点；仍夹在 20..300 的滑条范围内。
        assertEquals(METRONOME_COMMON_TEMPOS.distinct(), METRONOME_COMMON_TEMPOS)
        assertEquals(METRONOME_COMMON_TEMPOS.sorted(), METRONOME_COMMON_TEMPOS)
        assertTrue(METRONOME_COMMON_TEMPOS.all { it in MetronomeSpec.MIN_BPM..MetronomeSpec.MAX_BPM })

        // 「常用 + 更多」必须不重不漏地覆盖规格允许的 1..16 拍。
        val all = METRONOME_COMMON_BEATS + METRONOME_MORE_BEATS
        assertEquals((1..MetronomeSpec.MAX_BEATS_PER_BAR).toList(), all.sorted())
        assertEquals(all.size, all.toSet().size, "拍号不能重复出现")
        assertTrue(METRONOME_COMMON_BEATS.isNotEmpty())
        assertTrue(METRONOME_MORE_BEATS.isNotEmpty())
    }

    @Test
    fun metronome_spec_roundtrips_all_fields_through_saved_text() {
        val spec = MetronomeSpec(bpm = 96, beatsPerBar = 3, subdivision = 3, accentFirstBeat = false)
        val encoded = encodeMetronomeSpec(spec)
        assertEquals(spec, decodeMetronomeSpec(encoded))
        assertEquals(MetronomeSpec(), decodeMetronomeSpec(encodeMetronomeSpec(MetronomeSpec())))
        assertEquals(
            MetronomeSpec(bpm = 38, beatsPerBar = 9, subdivision = 4, accentFirstBeat = true),
            decodeMetronomeSpec(
                encodeMetronomeSpec(
                    MetronomeSpec(bpm = 38, beatsPerBar = 9, subdivision = 4, accentFirstBeat = true),
                ),
            ),
        )
    }

    @Test
    fun corrupt_or_out_of_range_metronome_spec_text_is_rejected() {
        val good = encodeMetronomeSpec(MetronomeSpec(bpm = 96, beatsPerBar = 9, subdivision = 2))
        assertNull(decodeMetronomeSpec(null))
        assertNull(decodeMetronomeSpec(""))
        assertNull(decodeMetronomeSpec("bpm=96"))
        assertNull(decodeMetronomeSpec(good.replace("GS-METRO-v1", "GS-METRO-v0")))
        assertNull(decodeMetronomeSpec(good.replace("accent=1", "accent=yes")))
        assertNull(decodeMetronomeSpec(good.replace(";subdivision=2", "")))
        assertNull(decodeMetronomeSpec(good.replace("bpm=96", "bpm=19")))
        assertNull(decodeMetronomeSpec(good.replace("beats=9", "beats=17")))
        assertNull(decodeMetronomeSpec(good.replace("subdivision=2", "subdivision=5")))
        assertNull(decodeMetronomeSpec(good.replace("bpm=96", "bpm=96;bpm=97")))
        assertNull(decodeMetronomeSpec("$good;extra=1"))
        assertNull(decodeMetronomeSpec(good.replace("accent=1", "accent=2")))
    }
}
