package com.guitarscore.core.musicxml

import com.guitarscore.contract.Repeat
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * R110 真机：OMR 生成的 MusicXML 会在同一小节线上重复写 forward repeat；按栈配对后
 * 得到同起点、不同终点的多个 Repeat（0–36、0–37）。展开时内层反复会被重复重新进入，
 * 超过 H3 4× 事件上限，点击生成指法谱就会卡在加载失败页。解析时同起点只保留最远终点。
 */
class RepeatMarkNoiseTest {
    @Test
    fun duplicateForwardRepeatsAtSameStartCollapseToWidestRange() {
        val score = parseMusicXml(
            """
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
                  <barline location="left"><repeat direction="forward"/></barline>
                  <barline location="left"><repeat direction="forward"/></barline>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
                </measure>
                <measure number="2">
                  <note><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
                </measure>
                <measure number="3">
                  <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
                  <barline location="right"><repeat direction="backward"/></barline>
                </measure>
                <measure number="4">
                  <note><pitch><step>F</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
                  <barline location="right"><repeat direction="backward"/></barline>
                </measure>
              </part>
            </score-partwise>
            """.trimIndent(),
        )
        assertEquals(listOf(Repeat(from_measure_index = 0, to_measure_index = 3, times = 2)), score.playback_map.repeats)
    }
}
