package com.guitarscore.core.musicxml

import com.guitarscore.contract.TechniqueText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RFC-2026-023: a `<words>` plus `<dashes type="start" number="N"/>` in one
 * direction starts a printed technique-text span; a later `<dashes
 * type="stop" number="N"/>` ends it. The parser maps this to
 * Score.technique_texts and never duplicates the words as expression text.
 */
class MusicXmlTechniqueTextTest {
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
                <words>P.M.</words><dashes type="start" number="1"/>
              </direction-type></direction>
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>
                <voice>1</voice><type>half</type></note>
              <direction placement="below"><direction-type>
                <dashes type="stop" number="1"/>
              </direction-type></direction>
              <note><pitch><step>D</step><octave>4</octave></pitch><duration>2</duration>
                <voice>1</voice><type>half</type></note>
            </measure>
            <measure number="2">
              <direction placement="below"><direction-type>
                <words>P.M.</words><dashes type="start" number="2"/>
              </direction-type></direction>
              <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration>
                <voice>1</voice><type>whole</type></note>
              <direction placement="below"><direction-type>
                <dashes type="stop" number="2"/>
              </direction-type></direction>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    @Test
    fun words_dashes_start_stop_pair_into_one_technique_text_per_number() {
        val score = parseMusicXml(xml)
        assertEquals(2, score.technique_texts.size)
        val first = score.technique_texts[0]
        assertEquals("P.M.", first.text)
        assertEquals(0, first.from_measure_index)
        assertEquals(0L, first.from_tick_in_measure)
        assertEquals(0, first.to_measure_index)
        assertEquals(960L, first.to_tick_in_measure)
        val second = score.technique_texts[1]
        assertEquals(1, second.from_measure_index)
        assertEquals(0L, second.from_tick_in_measure)
        assertEquals(1, second.to_measure_index)
        assertEquals(1920L, second.to_tick_in_measure)
        assertTrue(score.expression_texts.isEmpty(), "the words part of a dashes span is not expression text")
        assertTrue(score.unparsed_nodes.none { it.raw_fragment.contains("dashes") })
    }

    @Test
    fun technique_texts_round_trip_through_export() {
        val score = parseMusicXml(xml)
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<words>P.M.</words><dashes type=\"start\" number=\"1\"/>"), written)
        assertTrue(written.contains("<dashes type=\"stop\" number=\"1\"/>"), written)
        assertTrue(written.contains("<dashes type=\"start\" number=\"2\"/>"), written)
        assertTrue(written.contains("<dashes type=\"stop\" number=\"2\"/>"), written)
        val back = parseMusicXml(written)
        assertEquals(score.technique_texts, back.technique_texts)
    }

    @Test
    fun unmatched_stop_is_preserved_as_unparsed_not_invented_into_a_span() {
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
                    <dashes type="stop" number="1"/>
                  </direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                    <voice>1</voice><type>whole</type></note>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val score = parseMusicXml(onlyStop)
        assertTrue(score.technique_texts.isEmpty())
        assertTrue(score.unparsed_nodes.any { it.raw_fragment.contains("dashes") })
    }

    @Test
    fun start_without_words_is_unparsed_and_does_not_create_a_span() {
        val noWords = xml.replace("<words>P.M.</words><dashes type=\"start\" number=\"1\"/>",
            "<dashes type=\"start\" number=\"1\"/>")
        val score = parseMusicXml(noWords)
        // number 1 never starts; number 2 still pairs.
        assertEquals(listOf("P.M."), score.technique_texts.map { it.text })
        assertEquals(1, score.technique_texts.single().from_measure_index)
        assertTrue(score.unparsed_nodes.any { it.raw_fragment.contains("dashes") })
    }

    @Test
    fun standalone_words_without_dashes_still_becomes_expression_text() {
        val plain = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes><divisions>1</divisions><key><fifths>0</fifths></key>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line></clef></attributes>
                  <direction placement="above"><direction-type><words>P.M.</words></direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                    <voice>1</voice><type>whole</type></note>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val score = parseMusicXml(plain)
        assertEquals(listOf("P.M."), score.expression_texts.map { it.text })
        assertTrue(score.technique_texts.isEmpty())
    }

    @Test
    fun technique_texts_default_empty_for_payloads_without_dashes() {
        val noDashes = xml.substringBefore("<direction").let { head ->
            head + """
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                    <voice>1</voice><type>whole</type></note>
                </measure>
              </part>
            </score-partwise>
            """.trimIndent()
        }
        val score = parseMusicXml(noDashes)
        assertTrue(score.technique_texts.isEmpty())
        assertEquals(emptyList(), parseMusicXml(MusicXmlWriter.write(score)).technique_texts)
    }

    @Test
    fun handcrafted_technique_text_exports_and_reparses() {
        val score = parseMusicXml(xml).let { base ->
            base.copy(
                technique_texts = listOf(
                    TechniqueText("technique-text-1", "P.M.", 0, 480, 1, 960),
                ),
            )
        }
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<words>P.M.</words><dashes type=\"start\" number=\"1\"/>"), written)
        val back = parseMusicXml(written)
        assertEquals(score.technique_texts, back.technique_texts)
    }
}
