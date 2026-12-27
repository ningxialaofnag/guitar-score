package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MusicXmlTieNotationTest {

    @Test
    fun tie_only_events_emit_notations_tied_and_round_trip() {
        val score = parseMusicXml(TIE_ONLY_XML)
        val written = MusicXmlWriter.write(score)
        assertEquals(2, Regex("""<tie\b""").findAll(written).count())
        assertEquals(2, Regex("""<tied\b""").findAll(written).count(),
            "没有 slur/articulation 的纯延音线也必须写 notations/tied 记号")
        assertTrue(written.contains("<notations>"))
        assertScoresEqual(score, roundTrip(score), "tie-only-notations")
    }

    companion object {
        private const val TIE_ONLY_XML = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
      </attributes>
      <note>
        <pitch><step>A</step><octave>3</octave></pitch>
        <duration>2</duration>
        <tie type="start"/>
        <voice>1</voice>
        <type>half</type>
      </note>
      <note>
        <pitch><step>A</step><octave>3</octave></pitch>
        <duration>2</duration>
        <tie type="stop"/>
        <voice>1</voice>
        <type>half</type>
      </note>
    </measure>
  </part>
</score-partwise>
"""
    }
}
