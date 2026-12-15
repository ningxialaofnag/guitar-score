package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 契约 1.1.0 `Event.dots`（L-D6d 前置）：MusicXML 印刷附点必须原样进模型，
 * 并能在导出时区分「同一时值的不同记号组合」（例如附点八分三连音 == 普通八分）。
 */
class MusicXmlDotsTest {

    @Test
    fun notes_and_rests_record_printed_dots_and_round_trip() {
        val score = parseMusicXml(DOTTED_XML)
        val events = score.measures[0].voices[0].events
        assertEquals(3, events.size)

        assertEquals(720L, events[0].duration_tick)
        assertEquals(1, events[0].dots, "附点四分音符")
        assertTrue(events[1].is_rest)
        assertEquals(360L, events[1].duration_tick)
        assertEquals(1, events[1].dots, "附点八分休止符")
        assertEquals(840L, events[2].duration_tick)
        assertEquals(2, events[2].dots, "复附点四分音符")

        val written = MusicXmlWriter.write(score)
        assertEquals(4, Regex("<dot/>").findAll(written).count(), "导出应保留 1+1+2 个 <dot/>")
        assertScoresEqual(score, roundTrip(score), "dotted-notes")
    }

    @Test
    fun dotted_triplet_keeps_dot_count_when_duration_alone_is_ambiguous() {
        val score = parseMusicXml(DOTTED_TRIPLET_XML)
        val event = score.measures[0].voices[0].events.single()
        // 附点八分三连音：0.5 * 1.5 * 2/3 = 0.5 个四分音符 = 240 tick，
        // 与普通八分同值；没有 Event.dots 的话导出会写成普通八分。
        assertEquals(240L, event.duration_tick)
        assertEquals(1, event.dots)

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<dot/>"), "附点必须保留")
        assertTrue(written.contains("<time-modification>"), "三连音记号必须保留")
        assertScoresEqual(score, roundTrip(score), "dotted-triplet")
    }

    @Test
    fun note_without_dot_records_explicit_zero() {
        val score = parseMusicXml(PLAIN_XML)
        val event = score.measures[0].voices[0].events.single()
        assertEquals(0, event.dots, "无附点必须记录为 0，而不是 null（null 表示旧数据/无法判定）")
    }

    @Test
    fun handwritten_event_dots_default_to_null() {
        // 旧数据/手工构造不带该字段：默认 null，导出与排版退回按 duration 推断。
        val score = parseMusicXml(PLAIN_XML)
        val event = score.measures[0].voices[0].events.single().copy(dots = null)
        assertNull(event.dots)
        val reimported = parseMusicXml(MusicXmlWriter.write(score.copy(
            measures = score.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { it.copy(dots = null) })
                })
            },
        )))
        assertEquals(0, reimported.measures[0].voices[0].events.single().dots)
    }
}

private val DOTTED_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>6</duration><voice>1</voice><type>quarter</type><dot/>
      </note>
      <note>
        <rest/><duration>3</duration><voice>1</voice><type>eighth</type><dot/>
      </note>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>7</duration><voice>1</voice><type>quarter</type><dot/><dot/>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val DOTTED_TRIPLET_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>6</divisions></attributes>
      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>3</duration><voice>1</voice><type>eighth</type><dot/>
        <time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val PLAIN_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1"><measure number="1">
    <attributes><divisions>1</divisions></attributes>
    <note>
      <pitch><step>C</step><octave>4</octave></pitch>
      <duration>4</duration><voice>1</voice><type>whole</type>
    </note>
  </measure></part>
</score-partwise>
""".trimIndent()
