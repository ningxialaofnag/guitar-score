package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * RFC-2026-017: standalone MusicXML <words> (no metronome) maps to
 * Score.expression_texts and round-trips without leaking into tempo_map/unparsed.
 */
class MusicXmlExpressionTextTest {
    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes><divisions>1</divisions><key><fifths>0</fifths></key>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line></clef></attributes>
              <direction placement="above"><direction-type><words>慢板 倾诉地 较自由</words></direction-type></direction>
              <direction placement="above"><direction-type><words>柔美，幸福地</words></direction-type></direction>
              <direction placement="above"><direction-type>
                <metronome><beat-unit>quarter</beat-unit><per-minute>72</per-minute></metronome>
                <words>Andante</words>
              </direction-type></direction>
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                <voice>1</voice><type>whole</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    @Test
    fun standalone_words_become_expression_texts_and_round_trip() {
        val score = parseMusicXml(xml)
        assertEquals(
            listOf("慢板 倾诉地 较自由", "柔美，幸福地"),
            score.expression_texts.map { it.text },
        )
        assertTrue(score.expression_texts.all { it.measure_index == 0 && it.tick_in_measure == 0L })
        // Tempo words still belong to TempoMark, not expression_texts.
        assertEquals(listOf("Andante"), score.tempo_map.map { it.text })
        assertTrue(score.unparsed_nodes.none { it.raw_fragment.contains("words") })
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<words>慢板 倾诉地 较自由</words>"))
        assertTrue(written.contains("<words>柔美，幸福地</words>"))
        assertScoresEqual(score, roundTrip(score), "expression-text-roundtrip")
    }

    @Test
    fun old_payload_without_words_keeps_empty_expression_texts() {
        val plain = xml.replace(
            Regex("<direction placement=\"above\">.*?</direction>", RegexOption.DOT_MATCHES_ALL),
            "",
        )
        val score = parseMusicXml(plain)
        assertTrue(score.expression_texts.isEmpty())
        assertTrue(score.tempo_map.isEmpty())
        assertFalse(MusicXmlWriter.write(score).contains("<words>"))
    }
}
