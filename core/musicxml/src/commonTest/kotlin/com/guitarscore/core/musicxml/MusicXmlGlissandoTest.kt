package com.guitarscore.core.musicxml

import com.guitarscore.contract.Glissando
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * RFC-2026-015：印刷滑音/滑奏线按 MusicXML `<notations><glissando>` 保存与回读。
 * 它只进 `Score.glissandos`，不得冒充 `<slur>`、技术 `<slide>` 或指法求解约束。
 */
class MusicXmlGlissandoTest {

    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes><divisions>1</divisions><key><fifths>0</fifths></key>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line></clef></attributes>
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>
                <voice>1</voice><type>quarter</type>
                <notations><glissando number="1" type="start"/></notations></note>
              <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration>
                <voice>1</voice><type>quarter</type>
                <notations><glissando number="1" type="stop"/></notations></note>
              <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    @Test
    fun glissando_spans_round_trip_and_never_become_slurs() {
        val score = parseMusicXml(xml)
        val notes = score.measures[0].voices[0].events.filter { !it.is_rest }
        val span = score.glissandos.single()
        assertEquals(notes[0].note_id, span.from_note_id)
        assertEquals(notes[1].note_id, span.to_note_id)
        assertTrue(score.slurs.isEmpty(), "印刷滑音线不得写成连音线")
        assertTrue(score.unparsed_nodes.none { it.raw_fragment.contains("glissando") })

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<glissando number=\"1\" type=\"start\"/>"))
        assertTrue(written.contains("<glissando number=\"1\" type=\"stop\"/>"))
        assertFalse(written.contains("<slur "), "滑音线不能额外生成连音弧")
        assertFalse(written.contains("<slide "), "纯印刷线不宣称 technical slide 技法")
        assertScoresEqual(score, roundTrip(score), "glissando-roundtrip")
    }

    @Test
    fun xml_without_glissando_stays_empty_and_emits_no_glissando() {
        val plain = xml.replace(Regex("<notations>.*?</notations>"), "")
        val score = parseMusicXml(plain)
        assertTrue(score.glissandos.isEmpty())
        assertFalse(MusicXmlWriter.write(score).contains("<glissando"))
    }

    @Test
    fun manual_glissando_score_exports_span_endpoints() {
        val base = parseMusicXml(xml.replace(Regex("<notations>.*?</notations>"), ""))
        val notes = base.measures[0].voices[0].events.filter { !it.is_rest }
        val withGlissando = base.copy(
            glissandos = listOf(
                Glissando(
                    glissando_id = "g1",
                    from_note_id = notes[0].note_id,
                    to_note_id = notes[1].note_id,
                    direction = "ascending",
                ),
            ),
        )
        val reparsed = roundTrip(withGlissando)
        assertEquals(1, reparsed.glissandos.size)
        assertEquals(notes[0].note_id, reparsed.glissandos.single().from_note_id)
        assertEquals(notes[1].note_id, reparsed.glissandos.single().to_note_id)
    }
}
