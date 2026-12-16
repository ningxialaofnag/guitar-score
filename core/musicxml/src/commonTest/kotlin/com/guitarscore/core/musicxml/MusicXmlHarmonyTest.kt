package com.guitarscore.core.musicxml

import com.guitarscore.contract.PitchStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 契约 1.3.0：MusicXML `<harmony>` → `Score.harmonies`，并能逐字段写回。
 *
 * 和弦名是谱面显示内容，不是某个音符的修饰；tick 必须按小节内位置保留（同一小节
 * 可以在第 1 拍与第 3 拍各有一个和弦）。1.4.0 起六弦 `<frame>` 映射为 `ChordFrame`；
 * 没有模型字段的 `<degree>` / 非六弦 frame 等仍整条保留原文，不能解析出半个和弦。
 */
class MusicXmlHarmonyTest {

    @Test
    fun chord_symbols_parse_with_ticks_and_round_trip() {
        val score = parseMusicXml(HARMONY_XML)
        assertEquals(2, score.harmonies.size)

        val c = score.harmonies[0]
        assertEquals(0, c.measure_index)
        assertEquals(0L, c.tick_in_measure)
        assertEquals("C", c.text)
        assertEquals(PitchStep.C, c.root_step)
        assertEquals(0, c.root_alter)
        assertEquals("major", c.kind)
        assertNull(c.kind_text)
        assertNull(c.bass_step)

        val am = score.harmonies[1]
        assertEquals(0, am.measure_index)
        assertEquals(480L, am.tick_in_measure, "第二个和弦在第二拍（offset 4 divisions = 480 tick）")
        assertEquals("Am", am.text)
        assertEquals(PitchStep.A, am.root_step)
        assertEquals("minor", am.kind)

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<harmony>"), "导出必须写回 <harmony>")
        assertTrue(written.contains("<root-step>C</root-step>"), "根音写回")
        assertTrue(written.contains("<kind>minor</kind>"), "kind 写回")
        assertTrue(written.contains("<offset>480</offset>"), "非零 tick 写回 offset")
        assertScoresEqual(score, roundTrip(score), "harmony-basic")
    }

    @Test
    fun altered_root_kind_text_bass_and_offset_survive() {
        val score = parseMusicXml(HARMONY_COMPLEX_XML)
        assertEquals(2, score.harmonies.size)
        val first = score.harmonies[0]
        assertEquals("F#m7b5/Ab", first.text)
        assertEquals(PitchStep.F, first.root_step)
        assertEquals(1, first.root_alter)
        assertEquals("half-diminished", first.kind)
        assertEquals(PitchStep.A, first.bass_step)
        assertEquals(-1, first.bass_alter)
        assertEquals(240L, first.tick_in_measure)

        val custom = score.harmonies[1]
        assertEquals("Cmaj9", custom.text)
        assertEquals("major-ninth", custom.kind)
        assertEquals("maj9", custom.kind_text, "<kind text> 原样保留")
        assertEquals(1440L, custom.tick_in_measure)

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<root-alter>1</root-alter>"))
        assertTrue(written.contains("<kind text=\"maj9\">major-ninth</kind>"))
        assertTrue(written.contains("<bass-step>A</bass-step>"))
        assertTrue(written.contains("<bass-alter>-1</bass-alter>"))
        assertTrue(written.contains("<offset>1440</offset>"))
        assertScoresEqual(score, roundTrip(score), "harmony-complex")
    }

    @Test
    fun unsupported_harmony_children_are_preserved_as_unparsed() {
        val score = parseMusicXml(HARMONY_DEGREE_XML)
        assertTrue(score.harmonies.isEmpty(), "带 degree 的 harmony 不能只解析一半")
        assertTrue(
            score.unparsed_nodes.any {
                it.parent_path.endsWith("/measure[1]") && it.raw_fragment.contains("<degree>")
            },
            "整条 <harmony> 原文必须保留",
        )
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<degree>"), "导出必须保留未解析节点")
        assertScoresEqual(score, roundTrip(score), "harmony-degree-unparsed")
    }

    @Test
    fun harmony_without_root_is_unparsed() {
        val score = parseMusicXml(HARMONY_FUNCTION_XML)
        assertTrue(score.harmonies.isEmpty(), "只有 function 没有 root，模型无法映射")
        assertTrue(score.unparsed_nodes.any { it.raw_fragment.contains("<function>") })
    }

    @Test
    fun six_string_frame_parses_and_round_trips() {
        val score = parseMusicXml(HARMONY_FRAME_BARRE_XML)
        assertEquals(1, score.harmonies.size)
        val frame = score.harmonies.single().frame
        assertTrue(frame != null, "六弦 <frame> 必须解析为 ChordFrame")
        assertEquals(3, frame.first_fret)
        assertEquals(4, frame.fret_count)
        assertEquals(listOf(1, 2, 3, 4, 5), frame.strings.map { it.string })
        assertEquals(listOf(3, 5, 5, 5, 3), frame.strings.map { it.fret })
        assertEquals(listOf(1, 2, 4, 3, 1), frame.strings.map { it.finger })
        assertEquals(1, frame.barres.size)
        assertEquals(3, frame.barres.single().fret)
        assertEquals(5, frame.barres.single().from_string)
        assertEquals(1, frame.barres.single().to_string)

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<frame>"))
        assertTrue(written.contains("<frame-strings>6</frame-strings>"))
        assertTrue(written.contains("<frame-frets>4</frame-frets>"))
        assertTrue(written.contains("<first-fret>3</first-fret>"))
        assertTrue(written.contains("<barre type=\"start\"/>"))
        assertTrue(written.contains("<barre type=\"stop\"/>"))
        assertScoresEqual(score, roundTrip(score), "harmony-frame-barre")
    }

    @Test
    fun frame_keeps_open_strings_and_omits_muted_strings() {
        val score = parseMusicXml(HARMONY_FRAME_OPEN_XML)
        val frame = score.harmonies.single().frame
        assertTrue(frame != null)
        assertEquals(1, frame.first_fret)
        assertEquals(listOf(1, 2, 3, 4, 5), frame.strings.map { it.string }, "第 6 弦没有 frame-note，按规范是闷音")
        assertEquals(listOf(0, 1, 0, 2, 3), frame.strings.map { it.fret }, "0 是空弦，不是缺省")
        assertTrue(frame.barres.isEmpty())

        val written = MusicXmlWriter.write(score)
        assertTrue(!written.contains("<first-fret>"), "first_fret=1 时按 MusicXML 默认省略")
        assertScoresEqual(score, roundTrip(score), "harmony-frame-open")
    }

    @Test
    fun unsupported_frame_geometry_keeps_the_whole_harmony_unparsed() {
        val score = parseMusicXml(HARMONY_FRAME_UKULELE_XML)
        assertTrue(score.harmonies.isEmpty(), "四弦 frame 不能只解析出和弦名而丢掉指板图")
        assertTrue(
            score.unparsed_nodes.any {
                it.raw_fragment.contains("<frame-strings>4</frame-strings>")
            },
            "整条 <harmony> 原文必须保留",
        )
        assertScoresEqual(score, roundTrip(score), "harmony-frame-ukulele")
    }

    @Test
    fun unmatched_barre_keeps_the_whole_harmony_unparsed() {
        val score = parseMusicXml(HARMONY_FRAME_BAD_BARRE_XML)
        assertTrue(score.harmonies.isEmpty(), "横按没有成对 start/stop，不能只解析出半个图")
        assertTrue(
            score.unparsed_nodes.any {
                it.raw_fragment.contains("<barre type=\"start\"/>")
            },
        )
    }
}

private val HARMONY_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
          <harmony>
            <root><root-step>C</root-step></root>
            <kind>major</kind>
          </harmony>
          <harmony>
            <root><root-step>A</root-step></root>
            <kind>minor</kind>
            <offset>4</offset>
          </harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>C</step><octave>5</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_COMPLEX_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
          <harmony>
            <root><root-step>F</root-step><root-alter>1</root-alter></root>
            <kind>half-diminished</kind>
            <bass><bass-step>A</bass-step><bass-alter>-1</bass-alter></bass>
            <offset>2</offset>
          </harmony>
          <harmony>
            <root><root-step>C</root-step></root>
            <kind text="maj9">major-ninth</kind>
            <offset>12</offset>
          </harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>16</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_DEGREE_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions></attributes>
          <harmony>
            <root><root-step>C</root-step></root>
            <kind>major</kind>
            <degree><degree-value>9</degree-value><degree-alter>0</degree-alter><degree-type>add</degree-type></degree>
          </harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_FUNCTION_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions></attributes>
          <harmony>
            <function>V</function>
            <kind>dominant</kind>
          </harmony>
          <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_FRAME_BARRE_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions></attributes>
          <harmony>
            <root><root-step>C</root-step></root>
            <kind>major</kind>
            <frame>
              <frame-strings>6</frame-strings>
              <frame-frets>4</frame-frets>
              <first-fret>3</first-fret>
              <frame-note><string>5</string><fret>3</fret><fingering>1</fingering><barre type="start"/></frame-note>
              <frame-note><string>4</string><fret>5</fret><fingering>3</fingering></frame-note>
              <frame-note><string>3</string><fret>5</fret><fingering>4</fingering></frame-note>
              <frame-note><string>2</string><fret>5</fret><fingering>2</fingering></frame-note>
              <frame-note><string>1</string><fret>3</fret><fingering>1</fingering><barre type="stop"/></frame-note>
            </frame>
          </harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>16</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_FRAME_OPEN_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions></attributes>
          <harmony>
            <root><root-step>C</root-step></root>
            <kind>major</kind>
            <frame>
              <frame-strings>6</frame-strings>
              <frame-frets>5</frame-frets>
              <frame-note><string>5</string><fret>3</fret><fingering>3</fingering></frame-note>
              <frame-note><string>4</string><fret>2</fret><fingering>2</fingering></frame-note>
              <frame-note><string>3</string><fret>0</fret></frame-note>
              <frame-note><string>2</string><fret>1</fret><fingering>1</fingering></frame-note>
              <frame-note><string>1</string><fret>0</fret></frame-note>
            </frame>
          </harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>16</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_FRAME_UKULELE_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions></attributes>
          <harmony>
            <root><root-step>C</root-step></root>
            <kind>major</kind>
            <frame>
              <frame-strings>4</frame-strings>
              <frame-frets>4</frame-frets>
              <frame-note><string>4</string><fret>0</fret></frame-note>
              <frame-note><string>3</string><fret>0</fret></frame-note>
              <frame-note><string>2</string><fret>0</fret></frame-note>
              <frame-note><string>1</string><fret>3</fret></frame-note>
            </frame>
          </harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private val HARMONY_FRAME_BAD_BARRE_XML = """
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>4</divisions></attributes>
          <harmony>
            <root><root-step>A</root-step></root>
            <kind>major</kind>
            <frame>
              <frame-strings>6</frame-strings>
              <frame-frets>5</frame-frets>
              <frame-note><string>5</string><fret>0</fret></frame-note>
              <frame-note><string>4</string><fret>2</fret><fingering>1</fingering><barre type="start"/></frame-note>
            </frame>
          </harmony>
          <note><pitch><step>A</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()
