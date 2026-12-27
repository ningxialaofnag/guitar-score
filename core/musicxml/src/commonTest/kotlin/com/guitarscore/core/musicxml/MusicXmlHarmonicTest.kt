package com.guitarscore.core.musicxml

import com.guitarscore.contract.HarmonicKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MusicXML 的 `<technical><harmonic>` 与路线 H-16 的节点口径。
 *
 * 自然泛音：`<fret>` 是触弦节点；人工泛音：`<fret>` 是左手按弦品，
 * 触弦节点由「实际发声音高 −（源弦空弦 + 左手品）」反推。真正的硬约束在
 * `HarmonicConstraintTest`，这里只验证导入/导出能把节点信息交给引擎。
 */
class MusicXmlHarmonicTest {

    @Test
    fun naturalHarmonicNodeComesFromFret() {
        val event = parseMusicXml(NATURAL_12_XML).measures[0].voices[0].events.single()
        val harmonic = assertNotNull(event.techniques?.harmonic)
        assertEquals(HarmonicKind.NATURAL, harmonic.kind)
        assertEquals(12, harmonic.node)
        assertNull(harmonic.left_fret)
        assertNull(harmonic.right_node)
        assertEquals(1, event.string_id)
        assertEquals(12, event.fret)
    }

    @Test
    fun naturalHarmonicNode7IsKept() {
        val event = parseMusicXml(NATURAL_7_XML).measures[0].voices[0].events.single()
        val harmonic = assertNotNull(event.techniques?.harmonic)
        assertEquals(HarmonicKind.NATURAL, harmonic.kind)
        assertEquals(7, harmonic.node)
    }

    @Test
    fun artificialHarmonicInfersRightNodeFromPitch() {
        // 2 弦 B3=59 + 左手 5 品 = 64（E4）；目标 E5=76；差 12 → 节点 12。
        val event = parseMusicXml(ARTIFICIAL_12_XML).measures[0].voices[0].events.single()
        val harmonic = assertNotNull(event.techniques?.harmonic)
        assertEquals(HarmonicKind.ARTIFICIAL, harmonic.kind)
        assertNull(harmonic.node)
        assertEquals(5, harmonic.left_fret)
        assertEquals(12, harmonic.right_node)
    }

    @Test
    fun artificialHarmonicInfersNode7FromPitch() {
        // 3 弦 G3=55 + 左手 5 品 = 60；目标 G5=79；差 19 → 7 品节点。
        val event = parseMusicXml(ARTIFICIAL_7_XML).measures[0].voices[0].events.single()
        val harmonic = assertNotNull(event.techniques?.harmonic)
        assertEquals(HarmonicKind.ARTIFICIAL, harmonic.kind)
        assertEquals(5, harmonic.left_fret)
        assertEquals(7, harmonic.right_node)
    }

    @Test
    fun naturalHarmonicWithoutFretLeavesNodeNullForEnumeration() {
        val event = parseMusicXml(NATURAL_NO_FRET_XML).measures[0].voices[0].events.single()
        val harmonic = assertNotNull(event.techniques?.harmonic)
        assertEquals(HarmonicKind.NATURAL, harmonic.kind)
        assertNull(harmonic.node, "缺节点时留给引擎枚举 12/7/5/4，不在导入阶段编造节点")
        assertNull(event.fret)

        val reparsed = roundTrip(parseMusicXml(NATURAL_NO_FRET_XML))
        assertScoresEqual(parseMusicXml(NATURAL_NO_FRET_XML), reparsed, "无节点的自然泛音")
    }

    @Test
    fun artificialHarmonicWithoutFretOrStringStaysUnknown() {
        val event = parseMusicXml(ARTIFICIAL_BARE_XML).measures[0].voices[0].events.single()
        val harmonic = assertNotNull(event.techniques?.harmonic)
        assertEquals(HarmonicKind.ARTIFICIAL, harmonic.kind)
        assertNull(harmonic.left_fret)
        assertNull(harmonic.right_node)
    }

    @Test
    fun naturalHarmonicRoundTripsWithNode() {
        val score = parseMusicXml(NATURAL_12_XML)
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<fret>12</fret>"))
        assertTrue(written.contains("<harmonic><natural/></harmonic>"))
        assertScoresEqual(score, roundTrip(score), "自然泛音 12 品")
    }

    @Test
    fun artificialHarmonicRoundTripsWithInferredNode() {
        val score = parseMusicXml(ARTIFICIAL_12_XML)
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<fret>5</fret>"))
        assertTrue(written.contains("<harmonic><artificial/></harmonic>"))
        assertScoresEqual(score, roundTrip(score), "人工泛音 5 品按弦 + 12 品节点")
    }
}

private fun harmonicScore(body: String): String = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
      </attributes>
$body
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val NATURAL_12_XML = harmonicScore(
    """
      <note>
        <pitch><step>E</step><octave>5</octave></pitch>
        <duration>4</duration><voice>1</voice><type>whole</type>
        <notations><technical>
          <string>1</string><fret>12</fret><harmonic><natural/></harmonic>
        </technical></notations>
      </note>
    """,
)

private val NATURAL_7_XML = harmonicScore(
    """
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>4</duration><voice>1</voice><type>whole</type>
        <notations><technical>
          <string>5</string><fret>7</fret><harmonic><natural/></harmonic>
        </technical></notations>
      </note>
    """,
)

private val ARTIFICIAL_12_XML = harmonicScore(
    """
      <note>
        <pitch><step>E</step><octave>5</octave></pitch>
        <duration>4</duration><voice>1</voice><type>whole</type>
        <notations><technical>
          <string>2</string><fret>5</fret><harmonic><artificial/></harmonic>
        </technical></notations>
      </note>
    """,
)

private val ARTIFICIAL_7_XML = harmonicScore(
    """
      <note>
        <pitch><step>G</step><octave>5</octave></pitch>
        <duration>4</duration><voice>1</voice><type>whole</type>
        <notations><technical>
          <string>3</string><fret>5</fret><harmonic><artificial/></harmonic>
        </technical></notations>
      </note>
    """,
)

private val NATURAL_NO_FRET_XML = harmonicScore(
    """
      <note>
        <pitch><step>E</step><octave>5</octave></pitch>
        <duration>4</duration><voice>1</voice><type>whole</type>
        <notations><technical>
          <string>1</string><harmonic><natural/></harmonic>
        </technical></notations>
      </note>
    """,
)

private val ARTIFICIAL_BARE_XML = harmonicScore(
    """
      <note>
        <pitch><step>E</step><octave>5</octave></pitch>
        <duration>4</duration><voice>1</voice><type>whole</type>
        <notations><technical>
          <harmonic><artificial/></harmonic>
        </technical></notations>
      </note>
    """,
)
