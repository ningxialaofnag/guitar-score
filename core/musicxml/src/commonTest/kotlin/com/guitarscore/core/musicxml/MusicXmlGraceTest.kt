package com.guitarscore.core.musicxml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6l：契约 1.2.0 的 `Event.grace_type` / `Event.grace_slash` 必须从 MusicXML 的
 * `<type>` 与 `<grace slash>` 原样进模型，并能在导出时写回。装饰音时值恒为 0，
 * 类型不能由时值反推；斜杠缺省值按 MusicXML 规范为 no，但旧数据（null）仍保留
 * 「画斜杠」的兼容语义。
 */
class MusicXmlGraceTest {

    @Test
    fun grace_type_slash_steal_time_and_dots_round_trip() {
        val score = parseMusicXml(SLASHED_GRACE_XML)
        val events = score.measures[0].voices[0].events
        assertEquals(2, events.size)

        val grace = events[0]
        assertTrue(grace.is_grace)
        assertEquals(0L, grace.duration_tick)
        assertEquals("eighth", grace.grace_type)
        assertEquals(true, grace.grace_slash)
        assertEquals(0.25, grace.grace_steal_time)
        assertEquals(1, grace.dots, "装饰音上的 <dot> 也必须保留")

        val main = events[1]
        assertFalse(main.is_grace)
        assertNull(main.grace_type, "非装饰音不能带 grace_type")
        assertNull(main.grace_slash, "非装饰音不能带 grace_slash")

        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("""<grace slash="yes" steal-time-previous="0.25"/>"""))
        assertTrue(written.contains("<type>eighth</type>"), "装饰音类型必须写回")
        assertTrue(written.contains("<dot/>"), "装饰音附点必须写回")
        assertScoresEqual(score, roundTrip(score), "slashed-grace")
    }

    @Test
    fun grace_without_slash_attribute_records_false_and_round_trips() {
        // MusicXML 规范：<grace> 的 slash 属性缺省即 no；解析要显式写 false，
        // 与旧数据（null＝未携带，排版层沿用旧行为画斜杠）区分开。
        val score = parseMusicXml(MISSING_TYPE_GRACE_XML)
        val grace = score.measures[0].voices[0].events.first()
        assertEquals(false, grace.grace_slash)
        assertNull(grace.grace_type, "没有 <type> 的装饰音类型为 null，不猜时值")

        val written = MusicXmlWriter.write(score)
        assertTrue(
            written.contains("""<grace slash="no"/>"""),
            "false 要写成显式 slash=\"no\"，往返后仍是 false",
        )
        val reparsed = parseMusicXml(written).measures[0].voices[0].events.first()
        assertEquals(false, reparsed.grace_slash)
        assertScoresEqual(score, roundTrip(score), "untyped-grace")
    }

    @Test
    fun all_musicxml_grace_types_are_recorded() {
        val types = listOf(
            "1024th", "512th", "256th", "128th", "64th", "32nd", "16th",
            "eighth", "quarter", "half", "whole", "breve", "long", "maxima",
        )
        val xml = buildString {
            append("<score-partwise version=\"4.0\"><part-list><score-part id=\"P1\">")
            append("<part-name>Guitar</part-name></score-part></part-list><part id=\"P1\">")
            for ((index, type) in types.withIndex()) {
                append("<measure number=\"${index + 1}\"><attributes><divisions>4</divisions></attributes>")
                append("<note><grace/><pitch><step>C</step><octave>5</octave></pitch>")
                append("<voice>1</voice><type>$type</type></note></measure>")
            }
            append("</part></score-partwise>")
        }
        val score = parseMusicXml(xml)
        val recorded = score.measures.map { it.voices[0].events.first().grace_type }
        assertEquals(types, recorded, "14 种 MusicXML note type 都原样保存")

        val written = MusicXmlWriter.write(score)
        for (type in types) {
            assertTrue(written.contains("<type>$type</type>"), "导出必须保留 <type>$type</type>")
        }
        assertScoresEqual(score, roundTrip(score), "all-grace-types")
    }

    @Test
    fun invalid_grace_type_and_slash_are_preserved_as_unparsed() {
        val score = parseMusicXml(INVALID_GRACE_XML)
        val grace = score.measures[0].voices[0].events.first()
        assertNull(grace.grace_type, "未知 type 不映射到模型")
        assertNull(grace.grace_slash, "未知 slash 取值不猜测")

        val raws = score.unparsed_nodes.map { it.raw_fragment }
        assertTrue(raws.any { it.contains("<type>quadruple</type>") }, "未知 type 原文保留：$raws")
        assertTrue(raws.any { it.contains("""slash="maybe"""") }, "未知 slash 原文保留：$raws")

        // 导出时不生造第二个 <grace>：只写回未解析的原始片段。
        val written = MusicXmlWriter.write(score)
        assertEquals(1, Regex("<grace").findAll(written).count(), "一个 note 只能有一个 grace 元素")
        assertScoresEqual(score, roundTrip(score), "invalid-grace")
    }

    @Test
    fun legacy_manual_grace_event_exports_without_slash_attribute() {
        // 旧数据/手工构造：grace_type 与 grace_slash 都是 null，导出不写属性；
        // 重新解析按规范得到 false（这一点在兼容口径里是已知差异）。
        val base = parseMusicXml(MISSING_TYPE_GRACE_XML)
        val legacy = base.copy(
            measures = base.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { it.copy(grace_type = null, grace_slash = null) })
                })
            },
        )
        val written = MusicXmlWriter.write(legacy)
        assertTrue(written.contains("<grace/>"), "未携带不为 null 写属性")
        assertFalse(written.contains("slash="), "旧数据不伪造 slash 属性")

        val reparsed = parseMusicXml(written).measures[0].voices[0].events.first()
        assertEquals(false, reparsed.grace_slash)
        assertNull(reparsed.grace_type)
    }
}

private val SLASHED_GRACE_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions></attributes>
      <note>
        <grace slash="yes" steal-time-previous="0.25"/>
        <pitch><step>C</step><octave>5</octave></pitch>
        <voice>1</voice><type>eighth</type><dot/>
      </note>
      <note>
        <pitch><step>B</step><octave>4</octave></pitch>
        <duration>4</duration><voice>1</voice><type>quarter</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val MISSING_TYPE_GRACE_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions></attributes>
      <note>
        <grace/>
        <pitch><step>C</step><octave>5</octave></pitch>
        <voice>1</voice>
      </note>
      <note>
        <pitch><step>B</step><octave>4</octave></pitch>
        <duration>4</duration><voice>1</voice><type>quarter</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private val INVALID_GRACE_XML = """
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions></attributes>
      <note>
        <grace slash="maybe"/>
        <pitch><step>C</step><octave>5</octave></pitch>
        <voice>1</voice><type>quadruple</type>
      </note>
      <note>
        <pitch><step>B</step><octave>4</octave></pitch>
        <duration>4</duration><voice>1</voice><type>quarter</type>
      </note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()
