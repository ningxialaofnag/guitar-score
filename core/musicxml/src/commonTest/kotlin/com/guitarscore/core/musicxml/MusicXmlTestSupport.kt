package com.guitarscore.core.musicxml

import com.guitarscore.contract.Event
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.Slur
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.Voice
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * 测试夹具：解析入口 + 逐字段比较。
 *
 * 为什么不用 `assertEquals(score1, score2)` 就完事：data class 的失败信息会把整份
 * Score 打印出来，几百个事件时根本看不出差在哪个字段。这里按「Score 字段 → 小节 →
 * 声部 → 事件字段 → 未解析节点」逐层比较，失败信息带定位。
 *
 * `RoundTripWhitelist` 是显式白名单：只放**已知且已解释**的差异，绝不放“任意差异”。
 */

internal const val SAMPLE_SIMPLE: String = "simple_monophonic.musicxml"
internal const val SAMPLE_THREE_VOICES: String = "three_voices.musicxml"
internal const val SAMPLE_REPEATS: String = "repeats_voltas_ds_al_coda.musicxml"
internal const val SAMPLE_OMITTED_ACCIDENTALS: String = "omitted_accidentals.musicxml"

/** 解析一份 UTF-8 文本（测试常用入口）。 */
internal fun parseMusicXml(xml: String): Score =
    MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)

/** 写出文本再解析：往返测试的基本动作。 */
internal fun roundTrip(score: Score): Score =
    parseMusicXml(MusicXmlWriter.write(score))

/**
 * 往返比较的白名单（逐字段登记，绝不“允许任意差异”）。
 *
 * 当前唯一一项：
 * - `source.musicxml_version`：源文件根元素**没写** `version` 时，模型里是 null；
 *   导出器必须写出合法的 MusicXML（根元素 version 是格式要求），只能补 `"4.0"`，
 *   再导入就变成 `"4.0"`。这是「补全可省略的默认值」，属于契约 §4 允许的差异，
 *   且只允许 `null → "4.0"` 这一个方向；其他任何变化仍然判失败。
 *
 * 其余字段零容忍：`score_id` 走 `<miscellaneous-field>` 保留，`<type>/<dot>/<time-
 * modification>` 由时值重建，未解析节点按路径放回，所以不需要更多白名单。
 */
internal object RoundTripWhitelist {
    /** 允许不同的 `Score` 字段路径（目前只有记录型用途，比较逻辑在下面对应位置）。 */
    val allowedScoreFields: Set<String> = setOf("source.musicxml_version")
}

internal fun assertRoundTripEquals(original: Score, reparsed: Score, label: String) {
    assertScoresEqual(original, reparsed, label)
}

internal fun assertScoresEqual(expected: Score, actual: Score, label: String = "") {
    val where = if (label.isEmpty()) "" else "[$label] "

    fun same(name: String, e: Any?, a: Any?) {
        if (name in RoundTripWhitelist.allowedScoreFields) return
        assertEquals(e, a, "${where}Score.$name")
    }

    same("version", expected.version, actual.version)
    same("score_id", expected.score_id, actual.score_id)
    same("score_revision", expected.score_revision, actual.score_revision)
    same("meta", expected.meta, actual.meta)
    // source 逐字段比较：只有 musicxml_version 的 null → "4.0" 在白名单里。
    assertEquals(expected.source.provenance, actual.source.provenance, "${where}source.provenance")
    assertEquals(expected.source.type, actual.source.type, "${where}source.type")
    assertEquals(expected.source.source_file_ref, actual.source.source_file_ref, "${where}source.source_file_ref")
    assertEquals(expected.source.raw_assets, actual.source.raw_assets, "${where}source.raw_assets")
    if ("source.musicxml_version" in RoundTripWhitelist.allowedScoreFields) {
        val sameVersion = expected.source.musicxml_version == actual.source.musicxml_version
        val allowedDefault = expected.source.musicxml_version == null &&
            actual.source.musicxml_version == "4.0"
        assertTrue(
            sameVersion || allowedDefault,
            "${where}source.musicxml_version 差异不在白名单内：${expected.source.musicxml_version} → " +
                "${actual.source.musicxml_version}（只允许 null → \"4.0\"）",
        )
    } else {
        assertEquals(
            expected.source.musicxml_version,
            actual.source.musicxml_version,
            "${where}source.musicxml_version",
        )
    }
    same("tuning", expected.tuning, actual.tuning)
    same("capo", expected.capo, actual.capo)
    same("ticks_per_quarter", expected.ticks_per_quarter, actual.ticks_per_quarter)
    same("parts", expected.parts, actual.parts)
    same("playback_map", expected.playback_map, actual.playback_map)
    same("slurs", expected.slurs, actual.slurs)
    same("glissandos", expected.glissandos, actual.glissandos)
    same("tempo_map", expected.tempo_map, actual.tempo_map)
    same("key_signatures", expected.key_signatures, actual.key_signatures)
    same("time_signatures", expected.time_signatures, actual.time_signatures)
    same("rehearsal_marks", expected.rehearsal_marks, actual.rehearsal_marks)
    same("harmonies", expected.harmonies, actual.harmonies)
    same("revision_history", expected.revision_history, actual.revision_history)

    assertEquals(
        expected.measures.size,
        actual.measures.size,
        "${where}小节数量",
    )
    for (index in expected.measures.indices) {
        assertMeasureEquals(expected.measures[index], actual.measures[index], "${where}第 $index 小节")
    }
    assertUnparsedEquals(expected.unparsed_nodes, actual.unparsed_nodes, where)
}

private fun assertMeasureEquals(expected: Measure, actual: Measure, where: String) {
    assertEquals(expected.measure_index, actual.measure_index, "$where measure_index")
    assertEquals(expected.number, actual.number, "$where number")
    assertEquals(expected.start_tick, actual.start_tick, "$where start_tick")
    assertEquals(expected.duration_ticks, actual.duration_ticks, "$where duration_ticks")
    assertEquals(expected.voices.size, actual.voices.size, "$where 声部数量")
    for (index in expected.voices.indices) {
        assertVoiceEquals(expected.voices[index], actual.voices[index], "${where}/声部$index")
    }
}

private fun assertVoiceEquals(expected: Voice, actual: Voice, where: String) {
    assertEquals(expected.voice_index, actual.voice_index, "$where voice_index")
    assertEquals(expected.part_id, actual.part_id, "$where part_id")
    assertEquals(expected.staff_index, actual.staff_index, "$where staff_index")
    assertEquals(expected.events.size, actual.events.size, "$where 事件数量")
    for (index in expected.events.indices) {
        assertEventEquals(expected.events[index], actual.events[index], "$where/${expected.events[index].note_id}")
    }
}

private fun assertEventEquals(expected: Event, actual: Event, where: String) {
    with(expected) {
        val a = actual
        fun same(field: String, e: Any?, v: Any?) = assertEquals(e, v, "$where.$field")
        same("note_id", note_id, a.note_id)
        same("measure_index", measure_index, a.measure_index)
        same("voice_index", voice_index, a.voice_index)
        same("staff_index", staff_index, a.staff_index)
        same("onset_tick", onset_tick, a.onset_tick)
        same("duration_tick", duration_tick, a.duration_tick)
        same("dots", dots, a.dots)
        same("pitch_midi", pitch_midi, a.pitch_midi)
        same("pitch_name", pitch_name, a.pitch_name)
        same("step", step, a.step)
        same("alter", alter, a.alter)
        same("octave", octave, a.octave)
        same("accidental_display", accidental_display, a.accidental_display)
        same("is_rest", is_rest, a.is_rest)
        same("is_grace", is_grace, a.is_grace)
        same("grace_steal_time", grace_steal_time, a.grace_steal_time)
        same("grace_type", grace_type, a.grace_type)
        same("grace_slash", grace_slash, a.grace_slash)
        same("chord_id", chord_id, a.chord_id)
        same("tie", tie, a.tie)
        same("slur_ids", slur_ids, a.slur_ids)
        same("articulations", articulations, a.articulations)
        same("ornaments", ornaments, a.ornaments)
        same("techniques", techniques, a.techniques)
        same("dynamics", dynamics, a.dynamics)
        same("velocity", velocity, a.velocity)
        same("stem_direction", stem_direction, a.stem_direction)
        same("beam_group_id", beam_group_id, a.beam_group_id)
        same("string_id", string_id, a.string_id)
        same("fret", fret, a.fret)
        same("left_finger", left_finger, a.left_finger)
        same("right_finger", right_finger, a.right_finger)
        same("fingering_confidence", fingering_confidence, a.fingering_confidence)
        same("fingering_source", fingering_source, a.fingering_source)
        same("review_status", review_status, a.review_status)
    }
}

private fun assertUnparsedEquals(
    expected: List<UnparsedNode>,
    actual: List<UnparsedNode>,
    where: String,
) {
    assertEquals(expected.size, actual.size, "${where}unparsed_nodes 数量：${
        expected.map { it.parent_path } to actual.map { it.parent_path }
    }")
    for (index in expected.indices) {
        val e = expected[index]
        val a = actual[index]
        assertEquals(e.node_id, a.node_id, "${where}unparsed[$index].node_id")
        assertEquals(e.parent_path, a.parent_path, "${where}unparsed[$index].parent_path")
        assertEquals(e.order_index, a.order_index, "${where}unparsed[$index].order_index")
        assertEquals(e.source_format, a.source_format, "${where}unparsed[$index].source_format")
        assertEquals(e.raw_fragment, a.raw_fragment, "${where}unparsed[$index].raw_fragment")
        assertEquals(e.reason, a.reason, "${where}unparsed[$index].reason")
    }
}

internal fun assertAllTicksConsistent(score: Score) {
    score.measures.forEachIndexed { index, measure ->
        assertEquals(index, measure.measure_index, "measures[$index].measure_index 必须连续")
        measure.voices.forEach { voice ->
            voice.events.forEach { event ->
                assertEquals(measure.measure_index, event.measure_index, "事件 ${event.note_id} 的 measure_index")
                assertTrue(event.onset_tick >= 0, "事件 ${event.note_id} 的 onset_tick 必须非负")
                assertTrue(event.duration_tick >= 0, "事件 ${event.note_id} 的 duration_tick 必须非负")
                if (event.is_rest) {
                    assertEquals(null, event.pitch_midi, "休止符 ${event.note_id} 不能有 pitch_midi")
                    assertEquals(null, event.step, "休止符 ${event.note_id} 不能有 step")
                }
                if (event.is_grace) {
                    assertEquals(0L, event.duration_tick, "装饰音 ${event.note_id} 的时值必须为 0")
                }
            }
        }
    }
}

internal fun Score.slurById(id: String): Slur? = slurs.firstOrNull { it.slur_id == id }
