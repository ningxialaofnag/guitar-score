package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R184 / D-008：时值为 0 的装饰音与六弦主和弦同 onset 时，不能再让整本书打不开。
 * 走真实的 MusicXML → Score → 时间轴 → 兜底求解 → 排版装配路径。
 */
class OverfullOnsetBookTest {
    private val notesAtOnset = """
        <note><grace slash="no"/><pitch><step>G</step><octave>4</octave></pitch><voice>1</voice><type>eighth</type></note>
        <note><grace slash="no"/><pitch><step>B</step><octave>4</octave></pitch><voice>1</voice><type>eighth</type></note>
        <note><pitch><step>E</step><octave>3</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        <note><chord/><pitch><step>A</step><octave>3</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        <note><chord/><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        <note><chord/><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        <note><chord/><pitch><step>B</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        <note><chord/><pitch><step>E</step><octave>5</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    """.trimIndent()

    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes>
                <divisions>1</divisions>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
              </attributes>
              $notesAtOnset
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    @Test
    fun ornamentedSixStringChordStillOpensAndOnlyTheOrnamentsLackFingering() {
        val entry = LibraryEntry(
            id = "r184-grace-six-strings", title = "六弦主和弦与装饰音", composer = "",
            summary = "", source = LibrarySource.USER,
        )
        val host = ScoreDocumentBuilder.buildEditHost(entry, xml.encodeToByteArray())
        assertEquals(1, host.document.pageCount)
        assertTrue(host.document.candidateCount in 1..3, "装饰音后的六弦主和弦应生成正常候选")
        assertEquals(2, host.document.partialFingeringNoteCount, "只有两个装饰音没有指法")
        assertTrue(host.canEdit, "剩余音应仍可进入指法编辑")
        assertEquals(8, host.document.timelineEventCount, "不改谱面：原时间轴的八个音都还在")
        assertEquals(6, host.rows().size, "六弦主和弦六个音都有可编辑指法")
    }
}
