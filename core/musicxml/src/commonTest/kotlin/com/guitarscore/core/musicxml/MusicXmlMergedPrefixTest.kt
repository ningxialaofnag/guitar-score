package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MusicXmlMergedPrefixTest {
    @Test
    fun prefixedMergedNoteKeepsUnparsedTupletFragmentOnItsNotationPath() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes><divisions>1</divisions></attributes>
                  <note>
                    <pitch><step>C</step><octave>4</octave></pitch>
                    <duration>1</duration><voice>1</voice><type>quarter</type>
                    <notations><tuplet type="start" number="1" bracket="no"/></notations>
                  </note>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val page = parseMusicXml(xml)
        val prefixed = page.copy(
            measures = page.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { it.copy(note_id = "pg2-${it.note_id}") })
                    },
                )
            },
        )
        val written = MusicXmlWriter.write(prefixed)
        assertTrue(
            written.contains("<tuplet"),
            written,
        )
        assertTrue(written.indexOf("<tuplet") < written.indexOf("</part>"))
        val reparsed = parseMusicXml(written)
        assertEquals(
            1,
            reparsed.unparsed_nodes.count {
                it.parent_path == "/score-partwise/part[1]/measure[1]/note[1]/notations" &&
                    it.raw_fragment.contains("<tuplet")
            },
            "合并后的 pgN- 前缀音符必须仍把未解析的连音记号写回原 note 的 notations 路径",
        )
    }
}
