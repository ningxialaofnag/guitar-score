package com.guitarscore.core.musicxml

import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SlurKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 真实 MusicXML 样本的往返测试（jvmTest：样本放在 `commonTest/resources/samples/`）。
 *
 * 三个样本都是本项目**原创手写**、无第三方版权内容的 fixture，随仓库以 Apache-2.0
 * 发布（每个文件头部都有来源/许可说明）。选它们而不是下载公有领域曲谱，是为了
 * 精确控制覆盖点：单声部、三声部、反复+一二房+D.S. al Coda。
 */
class MusicXmlSampleRoundTripTest {

    private fun load(name: String): ByteArray {
        val stream = javaClass.getResourceAsStream("/samples/$name")
            ?: error("缺少测试资源 /samples/$name")
        return stream.use { it.readBytes() }
    }

    private fun parseSample(name: String): Score =
        MusicXmlScoreParser().parse(load(name), ScoreFormat.MUSICXML)

    private fun assertRoundTrip(name: String) {
        val original = parseSample(name)
        val exported = MusicXmlWriter.write(original)
        val reparsed = MusicXmlScoreParser().parse(exported.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertScoresEqual(original, reparsed, name)
        assertEquals(
            original.unparsed_nodes.size,
            reparsed.unparsed_nodes.size,
            "$name 的 unparsed_nodes 数量在往返后必须不变",
        )
        assertEquals(
            original.unparsed_nodes.map { it.parent_path to it.order_index },
            reparsed.unparsed_nodes.map { it.parent_path to it.order_index },
            "$name 的未解析节点顺序在往返后必须不变",
        )
        // 导出结果本身必须是可解析的 MusicXML，并且再导出一次仍然字段一致（幂等）。
        val reparsedAgain = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(reparsed).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertScoresEqual(reparsed, reparsedAgain, "$name#2")
    }

    @Test
    fun sample_simple_monophonic_round_trips() {
        val score = parseSample(SAMPLE_SIMPLE)
        assertEquals(8, score.measures.size)
        assertEquals(480, score.ticks_per_quarter)
        assertEquals(3, score.time_signatures[0].beats)
        // G2 8vb：书写 E5 → 发 E4；pitch_name 属书写侧，仍为 "E5"。
        assertEquals(64, score.measures[0].voices[0].events[0].pitch_midi)
        assertEquals("E5", score.measures[0].voices[0].events[0].pitch_name)

        // 跨小节延音线
        val tieEvents = score.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.tie != null }
        assertEquals(2, tieEvents.size)
        assertEquals(tieEvents[0].tie?.tie_group_id, tieEvents[1].tie?.tie_group_id)

        // hammer-on 连音（同时有 <slur> 与 <technical>，只产出一条）
        assertEquals(1, score.slurs.size)
        assertEquals(SlurKind.HAMMER_ON, score.slurs[0].kind)

        // 模型装不下的东西必须都在 unparsed 里
        val paths = score.unparsed_nodes.map { it.parent_path }.toSet()
        assertTrue(paths.any { it == "/score-partwise" }, "credit 应保留：$paths")
        assertTrue(paths.any { it == "/score-partwise/identification" }, "lyricist creator 应保留")
        // RFC-2026-017: standalone <words> is now an explicit Score carrier
        // (expression_texts); it no longer needs to fall into unparsed_nodes.
        assertTrue(
            score.expression_texts.any { it.text == "rit." && it.measure_index == 7 },
            "words(rit.) 应保留在 expression_texts：${score.expression_texts}",
        )
        assertTrue(paths.any { it.endsWith("/measure[5]") }, "print 应保留")
        assertTrue(paths.any { it.endsWith("/note[1]") }, "lyric 应保留")
        assertTrue(paths.any { it.endsWith("/attributes") }, "clef 应保留")
        assertTrue(score.unparsed_nodes.all { it.reason.isNotBlank() })

        assertEquals(1, score.tempo_map.size)
        assertEquals(72.0, score.tempo_map[0].bpm)
        assertEquals("Andante", score.tempo_map[0].text)

        assertAllTicksConsistent(score)
        assertRoundTrip(SAMPLE_SIMPLE)
    }

    @Test
    fun sample_simple_monophonic_pitch_name_is_written_spelling() {
        val score = parseSample(SAMPLE_SIMPLE)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
        assertEquals(16, events.size)

        // 全曲是 G2 + clef-octave-change=-1：pitch_name 必须是**书写**音名，
        // 且能由 step/alter/octave 逐字拼回。反推发声音高会让每个音低一个八度，
        // 排版层按它定位会把整页画低（T-0103 回归）。
        events.forEach { event ->
            val step = assertNotNull(event.step, "${event.note_id} 缺 step")
            val alter = assertNotNull(event.alter, "${event.note_id} 缺 alter")
            val octave = assertNotNull(event.octave, "${event.note_id} 缺 octave")
            val accidental = when {
                alter > 0 -> "#".repeat(alter)
                alter < 0 -> "b".repeat(-alter)
                else -> ""
            }
            assertEquals(
                "$step$accidental$octave",
                event.pitch_name,
                "${event.note_id} 的 pitch_name 必须是书写拼写，不是发声音名",
            )
        }

        // 第一个音：书写 E5（发 E4＝64）。
        val first = events.first()
        assertEquals("E5", first.pitch_name)
        assertEquals(64, first.pitch_midi)

        // 抽查带临时记号的音：书写 D♯5（发 D♯4＝63），不能退化成 "D#4"。
        val dSharp = events.first { it.step?.name == "D" && it.alter == 1 }
        assertEquals("D#5", dSharp.pitch_name)
        assertEquals(63, dSharp.pitch_midi)
    }

    @Test
    fun sample_three_voices_round_trips() {
        val score = parseSample(SAMPLE_THREE_VOICES)
        assertEquals(4, score.measures.size)
        // 三个声部都独立存在且 voice_index 不串
        val measure = score.measures[0]
        assertEquals(3, measure.voices.size)
        assertEquals(listOf(0, 1, 2), measure.voices.map { it.voice_index })

        // 和弦
        val chordEvents = score.measures[0].voices[0].events.filter { it.chord_id != null }
        assertEquals(2, chordEvents.size)
        assertEquals(chordEvents[0].chord_id, chordEvents[1].chord_id)
        assertEquals(chordEvents[0].onset_tick, chordEvents[1].onset_tick)

        // 跨小节延音线
        val ties = score.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.tie != null }
        assertEquals(2, ties.size)
        assertEquals(ties[0].tie?.tie_group_id, ties[1].tie?.tie_group_id)

        // 三连音：divisions=12 → 160 tick
        val triplets = score.measures[2].voices[0].events.filter { it.duration_tick == 160L }
        assertEquals(6, triplets.size)

        // 符尾组
        val beamed = score.measures[3].voices[1].events.filter { it.beam_group_id != null }
        assertEquals(8, beamed.size)
        assertEquals(2, beamed.map { it.beam_group_id }.distinct().size)

        // <forward> 造成的空拍
        val forwarded = score.measures[1].voices[2].events.first()
        assertEquals(480L, forwarded.onset_tick)

        assertAllTicksConsistent(score)
        assertRoundTrip(SAMPLE_THREE_VOICES)
    }

    @Test
    fun sample_repeats_voltas_ds_al_coda_round_trips() {
        val score = parseSample(SAMPLE_REPEATS)
        assertEquals(16, score.measures.size)
        val playback = score.playback_map

        assertEquals(2, playback.repeats.size)
        val first = playback.repeats.first { it.from_measure_index == 0 }
        assertEquals(3, first.to_measure_index)
        assertEquals(2, first.times)
        val triple = playback.repeats.first { it.from_measure_index == 5 }
        assertEquals(6, triple.to_measure_index)
        assertEquals(3, triple.times)

        assertEquals(2, playback.voltas.size)
        assertTrue(playback.voltas.any { it.pass_number == 1 && it.from_measure_index == 3 })
        assertTrue(playback.voltas.any { it.pass_number == 2 && it.from_measure_index == 4 })

        val ds = assertNotNull(playback.jumps.firstOrNull { it.kind == JumpKind.DS })
        assertEquals(11, ds.from_measure_index)
        assertEquals(8, ds.target_measure_index)
        assertEquals(13, ds.coda_measure_index)

        val toCoda = assertNotNull(playback.jumps.firstOrNull { it.kind == JumpKind.TO_CODA })
        assertEquals(9, toCoda.from_measure_index)
        assertEquals(13, toCoda.target_measure_index)

        assertTrue(playback.jumps.any { it.kind == JumpKind.CODA && it.from_measure_index == 13 })

        assertAllTicksConsistent(score)
        assertRoundTrip(SAMPLE_REPEATS)
    }

    @Test
    fun exported_xml_is_nonempty_wellformed_and_idempotent() {
        for (name in listOf(SAMPLE_SIMPLE, SAMPLE_THREE_VOICES, SAMPLE_REPEATS)) {
            val score = parseSample(name)
            val xml = MusicXmlWriter.write(score)
            assertTrue(xml.startsWith("<?xml"), "$name 导出应带 XML 声明")
            assertTrue(xml.contains("<score-partwise"), "$name 导出应是 score-partwise")
            assertTrue(xml.trimEnd().endsWith("</score-partwise>"), "$name 导出必须闭合")
            val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
            assertEquals(score.measures.size, reparsed.measures.size, "$name 小节数")
        }
    }
}
