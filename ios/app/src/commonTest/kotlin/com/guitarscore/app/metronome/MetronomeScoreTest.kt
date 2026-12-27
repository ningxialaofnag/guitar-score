package com.guitarscore.app.metronome

import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.readBundledAsset
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.TimeSignature
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R95：曲谱开头的速度 / 拍号如何成为节拍器起点，以及按曲记忆的文本。 */
class MetronomeScoreTest {

    private fun scoreOf(id: String): Score {
        val entry = assertNotNull(BundledLibrary.find(id))
        val bytes = assertNotNull(readBundledAsset(BundledLibrary.assetPath(entry)))
        return MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
    }

    @Test
    fun score_start_reads_first_tempo_and_common_meter() {
        // 内置三首的标记不同：60 BPM 3/4、75 BPM 3/4、76 BPM 4/4；不能再所有曲都用 100/4。
        assertEquals(
            MetronomeScoreStart(bpm = 60, beatsPerBar = 3, timeSignature = "3/4"),
            metronomeScoreStart(scoreOf("tarrega-lagrima-e")),
        )
        assertEquals(
            MetronomeScoreStart(bpm = 75, beatsPerBar = 3, timeSignature = "3/4"),
            metronomeScoreStart(scoreOf("tarrega-adelita-e-minor")),
        )
        assertEquals(
            MetronomeScoreStart(bpm = 76, beatsPerBar = 4, timeSignature = "4/4"),
            metronomeScoreStart(scoreOf("sor-op60-no1-c-major")),
        )
        assertEquals("60 BPM · 3/4", metronomeScoreStart(scoreOf("tarrega-lagrima-e")).summaryText())
    }

    @Test
    fun score_start_ignores_unavailable_fields_instead_of_inventing_them() {
        val base = scoreOf("tarrega-lagrima-e")
        val noTempo = metronomeScoreStart(base.copy(tempo_map = emptyList()))
        assertEquals(null, noTempo.bpm)
        assertEquals(3, noTempo.beatsPerBar)
        assertEquals("3/4", noTempo.timeSignature)

        val noMarks = metronomeScoreStart(
            base.copy(tempo_map = emptyList(), time_signatures = emptyList<TimeSignature>()),
        )
        assertEquals(MetronomeScoreStart(), noMarks)
        assertFalse(noMarks.hasAny)
        assertFalse(noMarks.matches(MetronomeSpec(bpm = 123, beatsPerBar = 7)))
        assertEquals("", noMarks.summaryText())

        // 6/8 等分母不是 4 的拍号不直接拿分子冒充「每小节几拍」；速度仍可用。
        val sixEight = base.copy(
            time_signatures = listOf(TimeSignature(measure_index = 0, beats = 6, beat_type = 8)),
        )
        val nonFour = metronomeScoreStart(sixEight)
        assertEquals(60, nonFour.bpm)
        assertNull(nonFour.beatsPerBar)
        assertNull(nonFour.timeSignature)

        // 没有速度标记时保留原来的速度；有 3/4 时才换每小节拍数。
        val baseSpec = MetronomeSpec(bpm = 96, beatsPerBar = 4, subdivision = 3, accentFirstBeat = false)
        assertEquals(96, noTempo.applyTo(baseSpec).bpm)
        assertEquals(3, noTempo.applyTo(baseSpec).beatsPerBar)
        assertEquals(3, noTempo.applyTo(baseSpec).subdivision)
        assertFalse(noTempo.applyTo(baseSpec).accentFirstBeat)
        assertEquals(baseSpec, noMarks.applyTo(baseSpec))
    }

    @Test
    fun score_start_apply_preserves_other_fields_and_matches_only_when_applied() {
        val opening = MetronomeScoreStart(bpm = 75, beatsPerBar = 3, timeSignature = "3/4")
        val base = MetronomeSpec(bpm = 100, beatsPerBar = 4, subdivision = 2, accentFirstBeat = false)
        val applied = opening.applyTo(base)
        assertEquals(75, applied.bpm)
        assertEquals(3, applied.beatsPerBar)
        assertEquals(2, applied.subdivision, "细分是用户的练习偏好，曲谱标注不覆盖")
        assertFalse(applied.accentFirstBeat)
        assertTrue(opening.matches(applied))
        assertFalse(opening.matches(base))
        assertFalse(opening.matches(applied.copy(bpm = 74)))
        assertFalse(opening.matches(applied.copy(beatsPerBar = 4)))
    }

    @Test
    fun per_score_settings_round_trip_with_spaces_and_chinese_ids() {
        val first = MetronomeSpec(bpm = 60, beatsPerBar = 3, subdivision = 1, accentFirstBeat = true)
        val second = MetronomeSpec(bpm = 72, beatsPerBar = 6, subdivision = 3, accentFirstBeat = false)
        val byScore = linkedMapOf("mx-1" to first, "含 空格 / 二" to second)
        val encoded = encodeMetronomeScoreSettings(byScore)
        assertTrue(encoded.startsWith("GSMS1\n"))
        assertEquals(byScore, parseMetronomeScoreSettings(encoded))
        assertEquals(byScore, decodeMetronomeScoreSettings(encoded))
    }

    @Test
    fun corrupt_per_score_settings_are_rejected_as_a_whole() {
        val good = encodeMetronomeScoreSettings(
            mapOf("mx-1" to MetronomeSpec(bpm = 72, beatsPerBar = 3)),
        )
        assertTrue(parseMetronomeScoreSettings(null).orEmpty().isEmpty())
        assertTrue(parseMetronomeScoreSettings("").orEmpty().isEmpty())
        assertTrue(parseMetronomeScoreSettings(good) != null)
        assertNull(parseMetronomeScoreSettings(good.replace("GSMS1", "GSMS0")))
        assertNull(parseMetronomeScoreSettings("$good\n%%%not-base64 GS-METRO-v1;bpm=72;beats=3;subdivision=1;accent=1"))
        assertNull(parseMetronomeScoreSettings("$good\nbXgtMQ== GS-METRO-v1;bpm=999;beats=3;subdivision=1;accent=1"))
        assertNull(parseMetronomeScoreSettings("$good\nbXgtMQ== broken"))
        assertNull(
            parseMetronomeScoreSettings(
                good + "bXgtMQ== GS-METRO-v1;bpm=72;beats=3;subdivision=1;accent=1\n",
            ),
        )
        // 字段顺序不规范（解码能读但不是规范写法）同样整份拒绝。
        val wire = encodeMetronomeSpec(MetronomeSpec())
        val reordered = wire.removePrefix("GS-METRO-v1;").split(';').reversed().joinToString(";")
        assertNull(parseMetronomeScoreSettings("GSMS1\nbXgtMQ== GS-METRO-v1;$reordered\n"))
        assertTrue(decodeMetronomeScoreSettings("GSMS0\nanything").isEmpty())
    }

    @Test
    fun score_ownership_is_released_only_when_leaving_that_score() {
        // 同一首谱里打开工具、换面板、翻页都仍算同一首。
        assertFalse(metronomeOwnerLeftScore("lagrima", "lagrima"))
        // 直接换另一首、或回曲库（当前谱为 null）都释放归属；调用方会顺带停表。
        assertTrue(metronomeOwnerLeftScore("lagrima", "sor"))
        assertTrue(metronomeOwnerLeftScore("lagrima", null))
        // 曲库入口开始的节拍器没有归属，不当成「离开某首谱」。
        assertFalse(metronomeOwnerLeftScore(null, null))
        assertFalse(metronomeOwnerLeftScore(null, "lagrima"))
    }
}
