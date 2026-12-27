package com.guitarscore.core.musicxml

import com.guitarscore.contract.Hairpin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RFC-2026-019: MusicXML pairs `<wedge type="crescendo|diminuendo">` with a
 * matching `<wedge type="stop">` by `number`; the parser keeps exactly one
 * Hairpin span per pair and the exporter writes it back.
 */
class MusicXmlHairpinTest {
    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes><divisions>1</divisions><key><fifths>0</fifths></key>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line></clef></attributes>
              <direction placement="below"><direction-type>
                <wedge type="crescendo" number="1"/>
              </direction-type></direction>
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>
                <voice>1</voice><type>half</type></note>
              <direction placement="below"><direction-type>
                <wedge type="stop" number="1"/>
              </direction-type></direction>
              <note><pitch><step>D</step><octave>4</octave></pitch><duration>2</duration>
                <voice>1</voice><type>half</type></note>
            </measure>
            <measure number="2">
              <direction placement="below"><direction-type>
                <wedge type="diminuendo" number="2"/>
              </direction-type></direction>
              <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration>
                <voice>1</voice><type>whole</type></note>
              <direction placement="below"><direction-type>
                <wedge type="stop" number="2"/>
              </direction-type></direction>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    @Test
    fun wedge_start_and_stop_pair_into_one_hairpin_per_number() {
        val score = parseMusicXml(xml)
        assertEquals(2, score.hairpins.size)
        val first = score.hairpins.first { it.kind == "crescendo" }
        assertEquals(0, first.from_measure_index)
        assertEquals(0L, first.from_tick_in_measure)
        assertEquals(0, first.to_measure_index)
        assertEquals(960L, first.to_tick_in_measure)
        val second = score.hairpins.first { it.kind == "diminuendo" }
        assertEquals(1, second.from_measure_index)
        assertEquals(0L, second.from_tick_in_measure)
        assertEquals(1, second.to_measure_index)
        assertEquals(1920L, second.to_tick_in_measure)
        assertTrue(score.unparsed_nodes.none { it.raw_fragment.contains("wedge") })
    }

    @Test
    fun hairpins_round_trip_through_export() {
        val score = parseMusicXml(xml)
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<wedge type=\"crescendo\" number=\"1\"/>"), written)
        assertTrue(written.contains("<wedge type=\"stop\" number=\"1\"/>"), written)
        assertTrue(written.contains("<wedge type=\"diminuendo\" number=\"2\"/>"), written)
        assertTrue(written.contains("<wedge type=\"stop\" number=\"2\"/>"), written)
        val back = parseMusicXml(written)
        assertEquals(score.hairpins, back.hairpins)
    }

    @Test
    fun unmatched_stop_is_preserved_as_unparsed_not_invented_into_a_hairpin() {
        val onlyStop = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes><divisions>1</divisions><key><fifths>0</fifths></key>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line></clef></attributes>
                  <direction placement="below"><direction-type>
                    <wedge type="stop" number="1"/>
                  </direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                    <voice>1</voice><type>whole</type></note>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val score = parseMusicXml(onlyStop)
        assertTrue(score.hairpins.isEmpty())
        assertTrue(score.unparsed_nodes.any { it.raw_fragment.contains("wedge") })
    }

    @Test
    fun hairpin_defaults_empty_for_payloads_without_wedges() {
        val plain = xml.substringBefore("<direction").let { head ->
            head + """
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                <voice>1</voice><type>whole</type></note>
            </measure>
          </part>
        </score-partwise>
            """.trimIndent()
        }
        val score = parseMusicXml(plain)
        assertTrue(score.hairpins.isEmpty())
        assertEquals(emptyList(), parseMusicXml(MusicXmlWriter.write(score)).hairpins)
    }

    @Test
    fun handcrafted_hairpin_exports_and_reparses() {
        val score = parseMusicXml(xml).let { base ->
            base.copy(
                hairpins = listOf(
                    Hairpin("hairpin-1", "crescendo", 0, 1, 1, 2),
                ),
            )
        }
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<wedge type=\"crescendo\" number=\"1\"/>"), written)
        val back = parseMusicXml(written)
        assertEquals(score.hairpins, back.hairpins)
    }
}
