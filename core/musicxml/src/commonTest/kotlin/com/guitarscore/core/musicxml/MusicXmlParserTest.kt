package com.guitarscore.core.musicxml

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.TieState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MusicXML 解析器的核心用例（commonTest：jvm 与 iOS 都跑）。
 *
 * 真实乐谱样本在 `src/commonTest/resources/samples/`，由 `jvmTest` 的
 * `MusicXmlSampleRoundTripTest` 读取；这里的内联样本只负责把每个行为点钉死，
 * 不依赖文件系统，因此在 Kotlin/Native 上也能跑。
 */
class MusicXmlParserTest {

    // ── 基本结构 ────────────────────────────────────────────────────────────

    @Test
    fun parses_minimal_score() {
        val score = parseMusicXml(MINIMAL_XML)

        assertEquals(1, score.measures.size)
        assertEquals(1, score.parts.size)
        assertEquals("P1", score.parts[0].part_id)
        assertEquals("Guitar", score.parts[0].name)
        assertEquals(480, score.ticks_per_quarter)
        assertEquals(SourceProvenance.IMPORT, score.source.provenance)
        assertEquals(SourceType.MUSICXML, score.source.type)
        assertEquals("4.0", score.source.musicxml_version)
        assertTrue(score.source.raw_assets.isEmpty())

        val measure = score.measures[0]
        assertEquals(1920L, measure.duration_ticks)
        assertEquals(0L, measure.start_tick)
        assertEquals(1, measure.voices.size)
        assertEquals(2, measure.voices[0].events.size)

        val first = measure.voices[0].events[0]
        assertEquals(64, first.pitch_midi)
        assertEquals("E4", first.pitch_name)
        assertEquals(0L, first.onset_tick)
        assertEquals(960L, first.duration_tick)
        assertTrue(!first.is_rest)

        val rest = measure.voices[0].events[1]
        assertTrue(rest.is_rest)
        assertNull(rest.pitch_midi)
        assertNull(rest.pitch_name)
        assertNull(rest.step)
        assertNull(rest.alter)
        assertNull(rest.octave)
        assertEquals(960L, rest.onset_tick)

        assertEquals(listOf(0), score.key_signatures.map { it.measure_index })
        assertEquals(KeyMode.MAJOR, score.key_signatures[0].mode)
        assertEquals(4, score.time_signatures[0].beats)
        assertEquals(4, score.time_signatures[0].beat_type)
        assertAllTicksConsistent(score)
    }

    @Test
    fun clef_octave_change_maps_written_pitch_to_sounding_pitch() {
        val score = parseMusicXml(CLEF_OCTAVE_XML)
        val event = score.measures[0].voices[0].events[0]

        // 书写 E5（treble 8vb）实际发 E4；pitch_name 属于书写侧，仍是 "E5"。
        assertEquals(64, event.pitch_midi)
        assertEquals("E5", event.pitch_name)
        assertEquals(5, event.octave) // 书写拼写原样保留
        assertEquals(0, event.alter)
        // 谱号本身没有模型字段 → 以未解析片段保留（H2）。
        assertTrue(score.unparsed_nodes.any { it.raw_fragment.contains("<clef>") })
    }

    @Test
    fun pitch_name_is_written_spelling_not_sounding_name() {
        val score = parseMusicXml(WRITTEN_SPELLING_XML)
        val events = score.measures[0].voices[0].events

        // G2 + clef-octave-change=-1：书写 C5 发 C4（60），pitch_name 必须是 "C5"。
        // 排版层按 pitch_name 做纵向定位；写成发声音名会让整页低一个八度。
        assertEquals(60, events[0].pitch_midi)
        assertEquals("C5", events[0].pitch_name)

        // 拼写要带 alter：书写 B♭4 发 B♭3（58），名称不能被规范成 "A#4"。
        assertEquals(58, events[1].pitch_midi)
        assertEquals("Bb4", events[1].pitch_name)

        // 升号同理：书写 F♯4 发 F♯3（54），名称不能写成 "G4"。
        assertEquals(54, events[2].pitch_midi)
        assertEquals("F#4", events[2].pitch_name)
    }

    @Test
    fun triplet_without_duration_uses_time_modification() {
        val score = parseMusicXml(TRIPLET_XML)
        val events = score.measures[0].voices[0].events
        // divisions=3 → ticks_per_quarter=480；八分三连音 = 1 unit = 160 tick。
        assertEquals(480, score.ticks_per_quarter)
        assertEquals(160L, events[0].duration_tick)
        assertEquals(160L, events[1].onset_tick)
        assertEquals(320L, events[1].duration_tick)
    }

    @Test
    fun chord_members_share_chord_id_and_onset() {
        val score = parseMusicXml(CHORD_XML)
        val events = score.measures[0].voices[0].events
        assertEquals(2, events.size)
        assertNotNull(events[0].chord_id)
        assertEquals(events[0].chord_id, events[1].chord_id)
        assertEquals(events[0].onset_tick, events[1].onset_tick)
        // 单音没有 chord_id
        val single = parseMusicXml(MINIMAL_XML).measures[0].voices[0].events[0]
        assertNull(single.chord_id)
    }

    @Test
    fun grace_note_has_zero_duration_and_same_onset_as_main_note() {
        val score = parseMusicXml(GRACE_XML)
        val events = score.measures[0].voices[0].events
        assertEquals(2, events.size)
        assertTrue(events[0].is_grace)
        assertEquals(0L, events[0].duration_tick)
        assertEquals(events[0].onset_tick, events[1].onset_tick)
    }

    // ── 延音线 / 连音线（F-03） ─────────────────────────────────────────────

    @Test
    fun tie_and_slur_are_two_independent_structures() {
        val score = parseMusicXml(TIE_SLUR_XML)
        val events = score.measures[0].voices[0].events
        assertEquals(3, events.size)

        // 延音线：一条链上三个点（start → 中间点 stop+start → stop），共享 tie_group_id。
        val start = events[0].tie
        val middle = events[1].tie
        assertNotNull(start)
        assertNotNull(middle)
        assertNull(events[2].tie)
        assertTrue(start.is_tie_start && !start.is_tie_stop)
        assertTrue(middle.is_tie_stop && middle.is_tie_start)
        assertEquals(start.tie_group_id, middle.tie_group_id)

        // 连音线：独立的 Slur 对象 + 两端事件上的 slur_ids。
        assertEquals(1, score.slurs.size)
        val slur = score.slurs[0]
        assertEquals(events[1].note_id, slur.from_note_id)
        assertEquals(events[2].note_id, slur.to_note_id)
        assertEquals(SlurKind.HAMMER_ON, slur.kind)
        assertTrue(events[1].slur_ids.contains(slur.slur_id))
        assertTrue(events[2].slur_ids.contains(slur.slur_id))
        // 延音线信息不能跑到 slur_ids 里，反之亦然（F-03）。
        assertTrue(events[0].slur_ids.isEmpty())
        assertEquals(1, events[1].slur_ids.size)
    }

    // ── H2：未解析节点 ──────────────────────────────────────────────────────

    @Test
    fun unparsed_nodes_keep_path_order_raw_fragment_and_reason() {
        val score = parseMusicXml(UNPARSED_XML)
        val nodes = score.unparsed_nodes

        val byPath = nodes.groupBy { it.parent_path }
        assertTrue(byPath.containsKey("/score-partwise"), "defaults 应落在根路径：$byPath")
        assertTrue(byPath.containsKey("/score-partwise/identification"))
        assertTrue(byPath.containsKey("/score-partwise/part[1]/measure[1]"))
        assertTrue(byPath.containsKey("/score-partwise/part[1]/measure[1]/attributes"))
        assertTrue(byPath.containsKey("/score-partwise/part[1]/measure[1]/note[1]"))

        // 同一父下 order_index 从 0 连续
        for ((path, group) in byPath) {
            assertEquals(
                (0 until group.size).toList(),
                group.map { it.order_index },
                "父路径 $path 的 order_index 必须从 0 连续",
            )
        }
        // raw_fragment 是原始片段，不是摘要
        val defaults = nodes.first { it.parent_path == "/score-partwise" }
        assertTrue(defaults.raw_fragment.trimStart().startsWith("<defaults>"))
        assertTrue(defaults.raw_fragment.contains("<page-layout/>"))
        // reason 非空
        assertTrue(nodes.all { it.reason.isNotBlank() })
        // source_format 与 format.wire 一致
        assertTrue(nodes.all { it.source_format == ScoreFormat.MUSICXML.wire })
        // node_id 稳定且唯一
        assertEquals(nodes.size, nodes.map { it.node_id }.distinct().size)
        assertScoresEqual(score, parseMusicXml(UNPARSED_XML))
    }

    @Test
    fun unknown_only_document_throws_no_score() {
        val xml = """<?xml version="1.0"?><score-partwise version="4.0"><defaults/></score-partwise>"""
        val error = assertFailsWith<ParseException> { parseMusicXml(xml) }
        assertEquals(ParseErrorCode.NO_SCORE, error.code)
    }

    // ── 错误码 ──────────────────────────────────────────────────────────────

    @Test
    fun empty_input_is_invalid_format() {
        val error = assertFailsWith<ParseException> {
            MusicXmlScoreParser().parse(ByteArray(0), ScoreFormat.MUSICXML)
        }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
    }

    @Test
    fun truncated_xml_is_reported_as_truncated() {
        val truncated = MINIMAL_XML.substring(0, MINIMAL_XML.length / 2)
        val error = assertFailsWith<ParseException> { parseMusicXml(truncated) }
        assertEquals(ParseErrorCode.TRUNCATED, error.code)
        // offset 允许未知（契约：offset 可空）；这里只要求错误码与消息可读。
        assertTrue(error.message.orEmpty().isNotBlank())
    }

    @Test
    fun midi_is_explicitly_unsupported_and_truncated_zip_is_invalid() {
        val midi = byteArrayOf(0x4D, 0x54, 0x68, 0x64, 0x00, 0x00, 0x00, 0x06)
        val midiError = assertFailsWith<ParseException> {
            MusicXmlScoreParser().parse(midi, ScoreFormat.MUSICXML)
        }
        assertEquals(ParseErrorCode.INVALID_FORMAT, midiError.code)
        assertTrue(midiError.message.orEmpty().contains("MIDI"))

        val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val zipError = assertFailsWith<ParseException> {
            MusicXmlScoreParser().parse(zip, ScoreFormat.MUSICXML)
        }
        assertEquals(ParseErrorCode.INVALID_FORMAT, zipError.code)
        assertTrue(zipError.message.orEmpty().contains("ZIP"))
    }

    @Test
    fun non_musicxml_format_is_rejected_with_invalid_format() {
        val error = assertFailsWith<ParseException> {
            MusicXmlScoreParser().parse(MINIMAL_XML.encodeToByteArray(), ScoreFormat.MIDI)
        }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
    }

    @Test
    fun score_timewise_is_reported_as_unsupported_version() {
        val xml = """<score-timewise version="4.0"><measure number="1"/></score-timewise>"""
        val error = assertFailsWith<ParseException> { parseMusicXml(xml) }
        assertEquals(ParseErrorCode.UNSUPPORTED_VERSION, error.code)
    }

    @Test
    fun non_musicxml_root_is_invalid_format() {
        val error = assertFailsWith<ParseException> { parseMusicXml("<html><body/></html>") }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
    }

    @Test
    fun declared_non_utf8_encoding_is_rejected() {
        val xml = """<?xml version="1.0" encoding="ISO-8859-1"?><score-partwise version="4.0"/>"""
        val error = assertFailsWith<ParseException> { parseMusicXml(xml) }
        assertEquals(ParseErrorCode.ENCODING, error.code)
    }

    @Test
    fun mismatched_tags_are_invalid_and_unclosed_tags_are_truncated() {
        val mismatched = """<score-partwise><part></score-partwise>"""
        assertEquals(
            ParseErrorCode.INVALID_FORMAT,
            assertFailsWith<ParseException> { parseMusicXml(mismatched) }.code,
        )
        val unclosed = """<score-partwise><part>"""
        assertEquals(
            ParseErrorCode.TRUNCATED,
            assertFailsWith<ParseException> { parseMusicXml(unclosed) }.code,
        )
    }

    // ── 幂等与往返 ──────────────────────────────────────────────────────────

    @Test
    fun parse_is_idempotent() {
        val first = parseMusicXml(FULL_FEATURES_XML)
        val second = parseMusicXml(FULL_FEATURES_XML)
        assertScoresEqual(first, second)
    }

    @Test
    fun round_trip_of_minimal_score_is_field_equal() {
        val original = parseMusicXml(MINIMAL_XML)
        val reparsed = roundTrip(original)
        assertScoresEqual(original, reparsed, "minimal")
    }

    @Test
    fun round_trip_preserves_unparsed_nodes_and_unknown_elements() {
        val original = parseMusicXml(UNPARSED_XML)
        val reparsed = roundTrip(original)
        assertScoresEqual(original, reparsed, "unparsed")
        assertEquals(original.unparsed_nodes.size, reparsed.unparsed_nodes.size)
        assertEquals(
            original.unparsed_nodes.map { it.order_index },
            reparsed.unparsed_nodes.map { it.order_index },
        )
    }

    @Test
    fun round_trip_preserves_ties_slurs_grace_chords_and_beams() {
        val original = parseMusicXml(FULL_FEATURES_XML)
        val reparsed = roundTrip(original)
        assertScoresEqual(original, reparsed, "full-features")
    }

    @Test
    fun round_trip_preserves_playback_structure() {
        val original = parseMusicXml(PLAYBACK_XML)
        val reparsed = roundTrip(original)
        assertScoresEqual(original, reparsed, "playback")
    }

    // ── 反复 / 一二房 / 跳转 ────────────────────────────────────────────────

    @Test
    fun repeats_voltas_and_jumps_are_parsed() {
        val score = parseMusicXml(PLAYBACK_XML)
        val playback = score.playback_map

        assertEquals(1, playback.repeats.size)
        val repeat = playback.repeats[0]
        assertEquals(0, repeat.from_measure_index)
        assertEquals(2, repeat.to_measure_index)
        assertEquals(2, repeat.times)

        assertEquals(2, playback.voltas.size)
        val firstEnding = playback.voltas.first { it.pass_number == 1 }
        assertEquals(2, firstEnding.from_measure_index)
        assertEquals(2, firstEnding.to_measure_index)
        val secondEnding = playback.voltas.first { it.pass_number == 2 }
        assertEquals(3, secondEnding.from_measure_index)
        assertEquals(3, secondEnding.to_measure_index)
        assertEquals(firstEnding.volta_group_id, secondEnding.volta_group_id)

        val toCoda = playback.jumps.first { it.kind == JumpKind.TO_CODA }
        assertEquals(5, toCoda.from_measure_index)
        assertEquals(7, toCoda.target_measure_index)

        val ds = playback.jumps.first { it.kind == JumpKind.DS }
        assertEquals(6, ds.from_measure_index)
        assertEquals(4, ds.target_measure_index)
        assertEquals(7, ds.coda_measure_index)
        assertNull(ds.fine_measure_index)

        val coda = playback.jumps.first { it.kind == JumpKind.CODA }
        assertEquals(7, coda.from_measure_index)

        // 跳转按 (小节, kind.ordinal) 稳定排序
        assertEquals(
            playback.jumps.sortedWith(compareBy({ it.from_measure_index }, { it.kind.ordinal })),
            playback.jumps,
        )
    }

    // ── 其他细节 ────────────────────────────────────────────────────────────

    @Test
    fun dynamics_articulations_ornaments_and_technical_are_mapped() {
        val score = parseMusicXml(FULL_FEATURES_XML)
        val events = score.measures[0].voices[0].events
        val withTechnique = events.first { it.string_id != null }
        assertEquals(5, withTechnique.string_id)
        assertEquals(3, withTechnique.fret)
        assertEquals(3, withTechnique.left_finger)
        assertEquals("p", withTechnique.right_finger)
        assertTrue(withTechnique.articulations.contains("staccato"))
        assertTrue(withTechnique.ornaments.contains("mordent"))
        assertEquals("mf", withTechnique.dynamics)
        assertEquals(StemDirection.DOWN, withTechnique.stem_direction)
        assertEquals(AccidentalDisplay.SHARP, events.first { it.accidental_display != null }.accidental_display)
    }

    @Test
    fun tempo_and_rehearsal_marks_are_parsed() {
        val score = parseMusicXml(FULL_FEATURES_XML)
        assertEquals(1, score.tempo_map.size)
        assertEquals(96.0, score.tempo_map[0].bpm)
        assertEquals("Allegretto", score.tempo_map[0].text)
        assertEquals(1, score.rehearsal_marks.size)
        assertEquals("A", score.rehearsal_marks[0].text)
    }

    @Test
    fun event_voice_and_staff_indices_follow_source() {
        val score = parseMusicXml(TWO_VOICES_XML)
        val measure = score.measures[0]
        assertEquals(2, measure.voices.size)
        assertEquals(listOf(0, 1), measure.voices.map { it.voice_index })
        assertEquals(0, measure.voices[0].staff_index)
        assertEquals(1, measure.voices[1].staff_index)
        assertEquals(1, score.parts[0].staff_count)
        // 两个声部都从 0 开始（backup 还原）
        assertEquals(0L, measure.voices[0].events[0].onset_tick)
        assertEquals(0L, measure.voices[1].events[0].onset_tick)
    }

    @Test
    fun type_duration_mismatch_goes_to_unparsed_instead_of_silent_fix() {
        val xml = MINIMAL_XML.replace("<type>half</type>", "<type>quarter</type>")
        val score = parseMusicXml(xml)
        val note = score.measures[0].voices[0].events[0]
        // duration 仍然是 <duration> 换算出的 960 tick，不按错误的 type 改。
        assertEquals(960L, note.duration_tick)
        assertTrue(
            score.unparsed_nodes.any {
                it.parent_path.endsWith("/note[1]") && it.raw_fragment.contains("<type>quarter</type>")
            },
            "type 与 duration 矛盾时应保留 <type> 原文：${score.unparsed_nodes.map { it.raw_fragment }}",
        )
        assertScoresEqual(score, roundTrip(score), "type-mismatch")
    }

    @Test
    fun unpitched_note_becomes_rest_and_keeps_original_element() {
        val xml = MINIMAL_XML.replace(
            "<pitch><step>E</step><octave>4</octave></pitch>",
            "<unpitched><display-step>E</display-step><display-octave>4</display-octave></unpitched>",
        )
        val score = parseMusicXml(xml)
        val note = score.measures[0].voices[0].events[0]
        assertTrue(note.is_rest)
        assertNull(note.pitch_midi)
        assertTrue(
            score.unparsed_nodes.any { it.raw_fragment.contains("<unpitched>") },
            "unpitched 原文必须保留",
        )
        assertScoresEqual(score, roundTrip(score), "unpitched")
    }

    @Test
    fun multi_part_scores_merge_measures_and_dedupe_shared_signatures() {
        val score = parseMusicXml(TWO_PARTS_XML)
        assertEquals(2, score.parts.size)
        assertEquals(1, score.measures.size)
        // 每个 part 一个声部，voice_index 在小节内唯一
        assertEquals(2, score.measures[0].voices.size)
        assertEquals(listOf(0, 1), score.measures[0].voices.map { it.voice_index })
        assertEquals(listOf("P1", "P2"), score.measures[0].voices.map { it.part_id })
        // 两个 part 声明同一调号/拍号 → 只保留一份
        assertEquals(1, score.key_signatures.size)
        assertEquals(1, score.time_signatures.size)
        assertScoresEqual(score, roundTrip(score), "two-parts")
    }

    @Test
    fun conflicting_per_part_key_is_preserved_as_unparsed() {
        // 只改 P2 的调号，制造「同一小节不同调号」的冲突
        val p2Start = TWO_PARTS_XML.indexOf("""<part id="P2">""")
        val xml = TWO_PARTS_XML.substring(0, p2Start) +
            TWO_PARTS_XML.substring(p2Start).replace("<fifths>0</fifths>", "<fifths>2</fifths>")
        val score = parseMusicXml(xml)
        assertEquals(1, score.key_signatures.size)
        assertEquals(0, score.key_signatures[0].fifths)
        val conflict = score.unparsed_nodes.filter { it.parent_path.endsWith("/part[2]/measure[1]/attributes") }
        assertEquals(1, conflict.size, "不同 part 的调号冲突应保留原文：${score.unparsed_nodes.map { it.parent_path }}")
        assertTrue(conflict[0].raw_fragment.contains("<fifths>2</fifths>"))
        assertScoresEqual(score, roundTrip(score), "key-conflict")
    }

    @Test
    fun sha256_matches_known_vectors() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hexDigest("abc".encodeToByteArray()),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hexDigest(ByteArray(0)),
        )
    }

    @Test
    fun score_id_is_stable_and_content_bound() {
        val a = parseMusicXml(MINIMAL_XML)
        val b = parseMusicXml(MINIMAL_XML)
        assertEquals(a.score_id, b.score_id)
        val c = parseMusicXml(MINIMAL_XML.replace("E", "F"))
        assertTrue(a.score_id != c.score_id)
    }

    @Test
    fun round_trip_fills_missing_musicxml_version_only_where_whitelisted() {
        val xml = MINIMAL_XML.replace("""<score-partwise version="4.0">""", "<score-partwise>")
        val original = parseMusicXml(xml)
        assertNull(original.source.musicxml_version, "源文件没写 version，模型里应为 null")
        val reparsed = roundTrip(original)
        // 导出必须写出合法 MusicXML（根元素 version 必需），所以补 "4.0"；
        // assertScoresEqual 只在白名单登记的这一个是允许的。
        assertEquals("4.0", reparsed.source.musicxml_version)
        assertScoresEqual(original, reparsed, "missing-version")
    }

    @Test
    fun round_trip_preserves_rest_display_position_children() {
        val xml = MINIMAL_XML.replace(
            "<note>\n        <rest/>",
            "<note>\n        <rest><display-step>G</display-step><display-octave>4</display-octave></rest>",
        )
        val original = parseMusicXml(xml)
        assertTrue(
            original.unparsed_nodes.any { it.parent_path.endsWith("/note[2]/rest") },
            "rest 的 display-step/display-octave 应作为 rest 容器片段保留：${
                original.unparsed_nodes.map { it.parent_path }
            }",
        )
        assertScoresEqual(original, roundTrip(original), "rest-display")
    }

    @Test
    fun custom_tuning_from_staff_details_round_trips() {
        val score = parseMusicXml(DROP_D_XML)
        assertEquals("custom", score.tuning.tuning_id)
        // 6 弦降到 D2 (38)，其余与标准定弦相同。
        assertEquals(38, score.tuning.strings.first { it.string_id == 6 }.open_pitch_midi)
        assertEquals(64, score.tuning.strings.first { it.string_id == 1 }.open_pitch_midi)
        // staff-lines 没有模型字段 → 未解析片段（staff-details 容器）
        assertTrue(
            score.unparsed_nodes.any { it.parent_path.endsWith("/attributes/staff-details") },
            "staff-lines 应保留：${score.unparsed_nodes.map { it.parent_path }}",
        )
        assertScoresEqual(score, roundTrip(score), "drop-d")
    }

    @Test
    fun ticks_per_quarter_is_a_multiple_of_source_divisions() {
        // divisions=7 的谱面：tpq 必须是 7 的倍数，否则 duration 换算会丢精度。
        val xml = MINIMAL_XML.replace("<divisions>2</divisions>", "<divisions>7</divisions>")
        val score = parseMusicXml(xml)
        assertEquals(0, score.ticks_per_quarter % 7)
        assertEquals(483, score.ticks_per_quarter)
        // duration=4（四个 1/7 拍）→ 4 * 483 / 7 = 276 tick；两个音共 552。
        assertEquals(552L, score.measures[0].duration_ticks)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 内联样本
// ─────────────────────────────────────────────────────────────────────────────

private val MINIMAL_XML = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list>
    <score-part id="P1">
      <part-name>Guitar</part-name>
      <score-instrument id="P1-I1"><instrument-name>classical_guitar</instrument-name></score-instrument>
    </score-part>
  </part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>2</divisions>
        <key><fifths>0</fifths><mode>major</mode></key>
        <time><beats>4</beats><beat-type>4</beat-type></time>
      </attributes>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>half</type>
      </note>
      <note>
        <rest/>
        <duration>4</duration>
        <voice>1</voice>
        <type>half</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val CLEF_OCTAVE_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
      <note>
        <pitch><step>E</step><octave>5</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val WRITTEN_SPELLING_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
      <note>
        <pitch><step>C</step><octave>5</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <pitch><step>B</step><alter>-1</alter><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <pitch><step>F</step><alter>1</alter><octave>4</octave></pitch>
        <duration>2</duration><voice>1</voice><type>half</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val TRIPLET_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>3</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>eighth</type>
        <time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>
      </note>
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>2</duration>
        <voice>1</voice>
        <type>quarter</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val CHORD_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>2</divisions></attributes>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>half</type>
      </note>
      <note>
        <chord/>
        <pitch><step>G</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>half</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val GRACE_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>2</divisions></attributes>
      <note>
        <grace steal-time-previous="0.25"/>
        <pitch><step>D</step><octave>4</octave></pitch>
        <voice>1</voice>
        <type>eighth</type>
      </note>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>8</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val TIE_SLUR_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>2</divisions></attributes>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>2</duration>
        <voice>1</voice>
        <type>quarter</type>
        <tie type="start"/>
      </note>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>2</duration>
        <voice>1</voice>
        <type>quarter</type>
        <tie type="stop"/>
        <tie type="start"/>
        <notations>
          <slur number="1" type="start"/>
          <technical><hammer-on number="1" type="start">H</hammer-on></technical>
        </notations>
      </note>
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>2</duration>
        <voice>1</voice>
        <type>quarter</type>
        <notations>
          <slur number="1" type="stop"/>
          <technical><hammer-on number="1" type="stop"/></technical>
        </notations>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val UNPARSED_XML = """
<score-partwise version="4.0">
  <defaults><page-layout/></defaults>
  <identification>
    <creator type="lyricist">Some Poet</creator>
    <encoding><encoding-date>2026-12-14</encoding-date></encoding>
    <miscellaneous><miscellaneous-field name="vendor.unknown">x</miscellaneous-field></miscellaneous>
  </identification>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <transpose><chromatic>2</chromatic></transpose>
      </attributes>
      <print new-system="yes"/>
      <direction><direction-type><words>dolce</words></direction-type></direction>
      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>whole</type>
        <lyric><text>ah</text></lyric>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

/** 把多种特性揉在一起：力度、演奏法、装饰音、technical、符尾、速度、排号、临时记号。 */
private val FULL_FEATURES_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>12</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <direction placement="above">
        <direction-type>
          <metronome><beat-unit>quarter</beat-unit><per-minute>96</per-minute></metronome>
          <words>Allegretto</words>
        </direction-type>
      </direction>
      <direction placement="above">
        <direction-type><rehearsal>A</rehearsal></direction-type>
      </direction>
      <direction placement="below">
        <direction-type><dynamics><mf/></dynamics></direction-type>
      </direction>
      <note>
        <pitch><step>F</step><alter>1</alter><octave>4</octave></pitch>
        <duration>6</duration>
        <voice>1</voice>
        <type>eighth</type>
        <accidental>sharp</accidental>
        <stem>down</stem>
        <beam number="1">begin</beam>
        <notations>
          <articulations><staccato/><accent/></articulations>
          <ornaments><mordent/></ornaments>
          <technical><string>5</string><fret>3</fret><fingering>3</fingering><pluck>p</pluck></technical>
        </notations>
      </note>
      <note>
        <pitch><step>G</step><octave>4</octave></pitch>
        <duration>6</duration>
        <voice>1</voice>
        <type>eighth</type>
        <stem>down</stem>
        <beam number="1">end</beam>
      </note>
      <note>
        <rest/>
        <duration>36</duration>
        <voice>1</voice>
        <type>half</type>
        <dot/>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val TWO_VOICES_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>2</divisions></attributes>
      <note>
        <pitch><step>E</step><octave>5</octave></pitch>
        <duration>8</duration>
        <voice>1</voice>
        <type>whole</type>
        <staff>1</staff>
      </note>
      <backup><duration>8</duration></backup>
      <note>
        <pitch><step>G</step><octave>3</octave></pitch>
        <duration>8</duration>
        <voice>2</voice>
        <type>whole</type>
        <staff>2</staff>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val PLAYBACK_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <barline location="left"><repeat direction="forward"/></barline>
      <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
    <measure number="2">
      <note><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
    <measure number="3">
      <barline location="left"><ending number="1" type="start"/></barline>
      <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
      <barline location="right">
        <ending number="1" type="stop"/>
        <repeat direction="backward"/>
      </barline>
    </measure>
    <measure number="4">
      <barline location="left"><ending number="2" type="start"/></barline>
      <note><pitch><step>F</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
      <barline location="right"><ending number="2" type="stop"/></barline>
    </measure>
    <measure number="5">
      <direction placement="above">
        <direction-type><segno/></direction-type>
        <sound segno="segno1"/>
      </direction>
      <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
    <measure number="6">
      <sound tocoda="coda1"/>
      <note><pitch><step>A</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
    <measure number="7">
      <sound dalsegno="segno1" tocoda="coda1"/>
      <note><pitch><step>B</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
    <measure number="8">
      <direction placement="above">
        <direction-type><coda/></direction-type>
        <sound coda="coda1"/>
      </direction>
      <note><pitch><step>C</step><octave>5</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()


private val DROP_D_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <staff-details>
          <staff-lines>6</staff-lines>
          <staff-tuning line="1"><tuning-step>E</tuning-step><tuning-octave>4</tuning-octave></staff-tuning>
          <staff-tuning line="2"><tuning-step>B</tuning-step><tuning-octave>3</tuning-octave></staff-tuning>
          <staff-tuning line="3"><tuning-step>G</tuning-step><tuning-octave>3</tuning-octave></staff-tuning>
          <staff-tuning line="4"><tuning-step>D</tuning-step><tuning-octave>3</tuning-octave></staff-tuning>
          <staff-tuning line="5"><tuning-step>A</tuning-step><tuning-octave>2</tuning-octave></staff-tuning>
          <staff-tuning line="6"><tuning-step>D</tuning-step><tuning-octave>2</tuning-octave></staff-tuning>
        </staff-details>
      </attributes>
      <note>
        <pitch><step>D</step><octave>2</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()


private val TWO_PARTS_XML = """
<score-partwise version="4.0">
  <part-list>
    <score-part id="P1"><part-name>Guitar 1</part-name></score-part>
    <score-part id="P2"><part-name>Guitar 2</part-name></score-part>
  </part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>2</divisions>
        <key><fifths>0</fifths><mode>major</mode></key>
        <time><beats>4</beats><beat-type>4</beat-type></time>
      </attributes>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>8</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
  </part>
  <part id="P2">
    <measure number="1">
      <attributes>
        <divisions>2</divisions>
        <key><fifths>0</fifths><mode>major</mode></key>
        <time><beats>4</beats><beat-type>4</beat-type></time>
      </attributes>
      <note>
        <pitch><step>G</step><octave>3</octave></pitch>
        <duration>8</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()
