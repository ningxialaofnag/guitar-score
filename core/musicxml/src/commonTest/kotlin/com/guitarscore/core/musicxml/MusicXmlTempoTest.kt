package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RFC-2026-018: an adapter-written direction carries a printed <metronome>
 * (optional <words> qualifier) plus <sound tempo>; the parser keeps exactly one
 * TempoMark per (measure, tick) and round-trips the qualifier through text.
 */
class MusicXmlTempoTest {
    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes><divisions>1</divisions><key><fifths>0</fifths></key>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line></clef></attributes>
              <direction placement="above"><direction-type>
                <metronome><beat-unit>quarter</beat-unit><per-minute>60</per-minute></metronome>
                <words>Moderate</words>
              </direction-type><sound tempo="60"/></direction>
              <direction placement="above"><direction-type>
                <metronome><beat-unit>quarter</beat-unit><per-minute>80</per-minute></metronome>
              </direction-type></direction>
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                <voice>1</voice><type>whole</type></note>
            </measure>
            <measure number="2">
              <direction placement="above"><direction-type>
                <metronome><beat-unit>quarter</beat-unit><per-minute>100</per-minute></metronome>
              </direction-type><sound tempo="100"/></direction>
              <note><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration>
                <voice>1</voice><type>whole</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    @Test
    fun metronome_words_and_sound_tempo_merge_into_one_mark() {
        val score = parseMusicXml(xml)
        // The first measure has two printed metronome marks at the same tick; the
        // existing addTempo dedupes by (measure, tick) and merges the words.
        val marks = score.tempo_map
        assertEquals(listOf(60.0, 100.0), marks.map { it.bpm })
        assertEquals(listOf("Moderate", null), marks.map { it.text })
        assertEquals(listOf(0, 1), marks.map { it.measure_index })
        assertTrue(marks.all { it.tick_in_measure == 0L })
        assertTrue(score.expression_texts.isEmpty(), "metronome words are not expression text")
        assertTrue(score.unparsed_nodes.none { it.raw_fragment.contains("metronome") })
    }

    @Test
    fun qualifier_and_metronome_round_trip_through_export() {
        val score = parseMusicXml(xml)
        val written = MusicXmlWriter.write(score)
        // RFC-2026-018 P1-02 fix: every TempoMark is exported with a visible
        // metronome (the qualifier stays an optional <words>) plus <sound>.
        assertTrue(written.contains("<words>Moderate</words>"))
        assertTrue(written.contains("<per-minute>60</per-minute>"))
        assertTrue(written.contains("<per-minute>100</per-minute>"))
        assertEquals(2, Regex("<metronome>").findAll(written).count())
        assertTrue(written.contains("<sound tempo=\"60\"/>"))
        assertTrue(written.contains("<sound tempo=\"100\"/>"))
        val back = parseMusicXml(written)
        assertEquals(score.tempo_map, back.tempo_map)
    }

    @Test
    fun sound_only_tempo_is_exported_with_a_visible_metronome_after_parse() {
        val soundOnly = xml.substringBefore("<direction placement=\"above\">") +
            "<sound tempo=\"72\"/>" +
            xml.substringAfterLast("</direction>")
        val score = parseMusicXml(soundOnly)
        assertEquals(listOf(72.0), score.tempo_map.map { it.bpm })
        assertTrue(score.tempo_map.single().text == null)
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<metronome>"), written)
        assertTrue(written.contains("<per-minute>72</per-minute>"))
        assertTrue(written.contains("<sound tempo=\"72\"/>"))
        val back = parseMusicXml(written)
        assertEquals(score.tempo_map, back.tempo_map)
    }
}
