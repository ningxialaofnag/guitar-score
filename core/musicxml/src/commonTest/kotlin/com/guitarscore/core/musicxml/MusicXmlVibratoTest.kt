package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MusicXML 的 `<ornaments><wavy-line>` → `Event.techniques.vibrato`。
 *
 * 路线 H-15：需要揉弦的音不得为空弦。这一组只验证**导入/导出口径**；
 * 指法求解侧的空弦硬约束见 `VibratoConstraintTest`。
 */
class MusicXmlVibratoTest {

    @Test
    fun wavyLineWithoutTrillMarkMarksTheWholeSpanAsVibrato() {
        val events = parseMusicXml(WAVY_LINE_SPAN_XML).measures[0].voices[0].events

        assertEquals(3, events.size)
        for (event in events) {
            val vibrato = event.techniques?.vibrato
            assertNotNull(vibrato, "wavy-line 跨度内每个音都要带 vibrato")
            assertEquals(0.0, vibrato.depth, "MusicXML 没有深度，0 表示未指定")
            assertEquals(0.0, vibrato.rate, "MusicXML 没有速度，0 表示未指定")
        }
        assertEquals(listOf("mordent"), events[0].ornaments, "其他装饰音保留，wavy-line 交给 vibrato")
        assertTrue(events[1].ornaments.isEmpty())
        assertTrue(events[2].ornaments.isEmpty())
    }

    @Test
    fun trillMarkWithWavyLineIsNotVibrato() {
        val events = parseMusicXml(TRILL_XML).measures[0].voices[0].events

        assertEquals(2, events.size)
        assertNull(events[0].techniques?.vibrato, "trill-mark 的波浪线是颤音，不是揉弦")
        assertNull(events[1].techniques?.vibrato)
        assertTrue(events[0].ornaments.contains("trill-mark"))
        assertTrue(events[0].ornaments.contains("wavy-line"))
        assertTrue(events[1].ornaments.contains("wavy-line"))
    }

    @Test
    fun vibratoOnAChordMarksOnlyTheCarryingNote() {
        val events = parseMusicXml(CHORD_WAVY_LINE_XML).measures[0].voices[0].events

        assertEquals(3, events.size)
        assertNotNull(events[0].techniques?.vibrato)
        assertNull(events[1].techniques?.vibrato, "和弦伴奏声部不重复加 vibrato")
        assertNull(events[2].techniques?.vibrato)
    }

    @Test
    fun vibratoLineOverChordsDoesNotBreakAtChordMembers() {
        val score = parseMusicXml(CHORD_SPAN_WAVY_LINE_XML)
        val events = score.measures[0].voices[0].events
        assertNotNull(events[0].techniques?.vibrato)
        assertNull(events[1].techniques?.vibrato)
        assertNull(events[2].techniques?.vibrato)
        assertNotNull(events[3].techniques?.vibrato)
        assertNull(events[4].techniques?.vibrato)
        assertNull(events[5].techniques?.vibrato)

        val written = MusicXmlWriter.write(score)
        assertEquals(1, Regex("""<wavy-line type="start"/>""").findAll(written).count())
        assertEquals(1, Regex("""<wavy-line type="stop"/>""").findAll(written).count())
        assertScoresEqual(score, roundTrip(score), "和弦上的 vibrato 跨度")
    }

    @Test
    fun singleNoteVibratoRoundTrips() {
        val score = parseMusicXml(SINGLE_VIBRATO_XML)
        assertNotNull(score.measures[0].voices[0].events.single().techniques?.vibrato)

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("""<wavy-line type="start"/>"""))
        assertTrue(written.contains("""<wavy-line type="stop"/>"""))

        val reparsed = roundTrip(score)
        assertScoresEqual(score, reparsed, "单音 vibrato")
        assertNotNull(reparsed.measures[0].voices[0].events.single().techniques?.vibrato)
    }

    @Test
    fun vibratoSpanAcrossMeasuresRoundTrips() {
        val score = parseMusicXml(CROSS_MEASURE_VIBRATO_XML)
        assertNotNull(score.measures[0].voices[0].events.single().techniques?.vibrato)
        assertNotNull(score.measures[1].voices[0].events.single().techniques?.vibrato)

        val rewritten = MusicXmlWriter.write(score)
        val reparsed = roundTrip(score)
        assertScoresEqual(score, reparsed, "跨小节 vibrato")
        assertEquals(1, Regex("""<wavy-line type="start"/>""").findAll(rewritten).count())
        assertEquals(1, Regex("""<wavy-line type="stop"/>""").findAll(rewritten).count())
    }

    @Test
    fun wavyLineContinueIsAbsorbedIntoTheSpan() {
        val events = parseMusicXml(WAVY_LINE_CONTINUE_XML).measures[0].voices[0].events
        assertEquals(3, events.size)
        for (event in events) {
            assertNotNull(event.techniques?.vibrato)
            assertTrue(event.ornaments.isEmpty())
        }

        val score = parseMusicXml(WAVY_LINE_CONTINUE_XML)
        assertScoresEqual(score, roundTrip(score), "continue 归一化为 start..stop")
    }
}

private val WAVY_LINE_SPAN_XML = scoreXml(
    measureCount = 1,
    body = """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><mordent/><wavy-line type="start"/></ornaments></notations>
      </note>
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <pitch><step>G</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="stop"/></ornaments></notations>
      </note>
    """,
    beats = 3,
)

private val TRILL_XML = scoreXml(
    measureCount = 1,
    body = """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><trill-mark/><wavy-line type="start"/></ornaments></notations>
      </note>
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="stop"/></ornaments></notations>
      </note>
    """,
    beats = 2,
)

private val CHORD_WAVY_LINE_XML = scoreXml(
    measureCount = 1,
    body = """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="start"/><wavy-line type="stop"/></ornaments></notations>
      </note>
      <note>
        <chord/>
        <pitch><step>B</step><octave>3</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <chord/>
        <pitch><step>E</step><octave>3</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
    """,
    beats = 1,
)

private val CHORD_SPAN_WAVY_LINE_XML = scoreXml(
    measureCount = 1,
    body = """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="start"/></ornaments></notations>
      </note>
      <note>
        <chord/>
        <pitch><step>B</step><octave>3</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <chord/>
        <pitch><step>E</step><octave>3</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="stop"/></ornaments></notations>
      </note>
      <note>
        <chord/>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
      <note>
        <chord/>
        <pitch><step>F</step><octave>3</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
      </note>
    """,
    beats = 2,
)

private val SINGLE_VIBRATO_XML = scoreXml(
    measureCount = 1,
    body = """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="start"/><wavy-line type="stop"/></ornaments></notations>
      </note>
    """,
    beats = 1,
)

private val CROSS_MEASURE_VIBRATO_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <time><beats>1</beats><beat-type>4</beat-type></time>
      </attributes>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="start"/></ornaments></notations>
      </note>
    </measure>
    <measure number="2">
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="stop"/></ornaments></notations>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val WAVY_LINE_CONTINUE_XML = scoreXml(
    measureCount = 1,
    body = """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="start"/></ornaments></notations>
      </note>
      <note>
        <pitch><step>F</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="continue"/></ornaments></notations>
      </note>
      <note>
        <pitch><step>G</step><octave>4</octave></pitch>
        <duration>1</duration><voice>1</voice><type>quarter</type>
        <notations><ornaments><wavy-line type="stop"/></ornaments></notations>
      </note>
    """,
    beats = 3,
)

private fun scoreXml(measureCount: Int, body: String, beats: Int): String {
    check(measureCount == 1) { "helper 只生成单小节样本；多小节请显式写 XML" }
    return """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <time><beats>$beats</beats><beat-type>4</beat-type></time>
      </attributes>
$body
    </measure>
  </part>
</score-partwise>
""".trimIndent()
}
