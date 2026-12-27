package com.guitarscore.app.omr

import com.guitarscore.app.UserLibrary
import com.guitarscore.app.UserScoreStore
import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.AlterSource
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Score
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.Volta
import com.guitarscore.contract.SlurKind
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemoryStore : UserScoreStore {
    val files = linkedMapOf<String, ByteArray>()
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean {
        files[id] = bytes.copyOf()
        return true
    }
    override fun delete(id: String): Boolean {
        files.remove(id)
        return true
    }
}

private fun slurSamePitchXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
    <score-partwise version="4.0">
      <work><work-title>slur test</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><slur type="start" number="1"/></notations>
          </note>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><slur type="stop" number="1"/></notations>
          </note>
          <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

private fun chromaticPairXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>chromatic pair</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note>
            <pitch><step>C</step><alter>1</alter><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <accidental>sharp</accidental>
          </note>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <accidental>natural</accidental>
          </note>
          <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/**
 * 四个带弦号/品位的音：C4(s3 f5)、E4(s3 f9)、D4(s3 f7)、F4(s2 f6)；E4/D4 带右手字母。
 * 用于连音线类型切换：C→E 可击弦、E→D 可勾弦、C→D 可滑音、C→F 跨弦不可击弦/滑音。
 */
private fun frettedSlurPairXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>fretted slur pair</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><technical><string>3</string><fret>5</fret></technical></notations>
          </note>
          <note>
            <pitch><step>E</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><technical><string>3</string><fret>9</fret><pluck>m</pluck></technical></notations>
          </note>
          <note>
            <pitch><step>D</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><technical><string>3</string><fret>7</fret><pluck>i</pluck></technical></notations>
          </note>
          <note>
            <pitch><step>F</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><technical><string>2</string><fret>6</fret><pluck>a</pluck></technical></notations>
          </note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/** 三连 C4 + 休止 + 下一小节整小节 C4：用于新建/延长/删除延音线测试。 */
private fun tieEditingXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>tie editing</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
""",
    )
    repeat(3) {
        append(
            """      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>quarter</type>
      </note>
""",
        )
    }
    append(restXml())
    append(
        """    </measure>
    <measure number="2">
      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
  </part>
</score-partwise>
""",
    )
}

/** 两个 9/8 小节（每小节 9 个八分音符），但拍号被写成 4/4：用于拍号修正测试。 */
private fun nineEightMeasuresXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>9/8 misread as 4/4</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..2) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) {
            append(
                """      <attributes>
        <divisions>2</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
""",
            )
        }
        repeat(9) {
            append(
                """      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>eighth</type>
      </note>
""",
            )
        }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

/** 第 1 小节 4/4 占满 16 个十六分音符，第 2 小节 7 个十六分音符（应读成 7/16）；用于自定义 7/16 拍号。 */
private fun sevenSixteenthXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>7/16 custom signature</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>4</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
""",
    )
    repeat(16) {
        append(
            """      <note>
        <pitch><step>C</step><octave>5</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>16th</type>
      </note>
""",
        )
    }
    append("    </measure>\n    <measure number=\"2\">\n")
    repeat(7) {
        append(
            """      <note>
        <pitch><step>C</step><octave>5</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>16th</type>
      </note>
""",
        )
    }
    append("    </measure>\n  </part>\n</score-partwise>\n")
}

private fun noteXml(
    step: String,
    octave: Int,
    alter: Int? = null,
    accidental: String? = null,
    tie: String? = null,
): String = buildString {
    append("      <note>\n")
    append("        <pitch><step>$step</step>")
    if (alter != null) append("<alter>$alter</alter>")
    append("<octave>$octave</octave></pitch>\n")
    append("        <duration>1</duration>\n")
    if (tie != null) append("        <tie type=\"$tie\"/>\n")
    append("        <voice>1</voice>\n")
    append("        <type>quarter</type>\n")
    if (accidental != null) append("        <accidental>$accidental</accidental>\n")
    if (tie != null) append("        <notations><tied type=\"$tie\"/></notations>\n")
    append("      </note>\n")
}

private fun restXml(): String =
    "      <note><rest/><duration>1</duration><voice>1</voice><type>quarter</type></note>\n"

private fun guitarAttributesXml(keyFifths: Int = 0, mode: String = "major", includeKey: Boolean = true): String =
    buildString {
        append("      <attributes>\n")
        append("        <divisions>1</divisions>\n")
        if (includeKey) {
            append("        <key><fifths>$keyFifths</fifths><mode>$mode</mode></key>\n")
        }
        append("        <time><beats>4</beats><beat-type>4</beat-type></time>\n")
        append("        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>\n")
        append("      </attributes>\n")
    }

/**
 * 两小节 C 大调：每小节都是 F 自然（无记号）、F♯（显式升号）、F 自然（显式还原号）、G。
 * 第 1 个 F 由调号决定，第 2/3 个带显式临时记号。
 */
private fun keyedFNotesXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>key signature test</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..2) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) append(guitarAttributesXml())
        append(noteXml("F", 4))
        append(noteXml("F", 4, alter = 1, accidental = "sharp"))
        append(noteXml("F", 4, accidental = "natural"))
        append(noteXml("G", 4))
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

/** 三小节 C 大调，第 3 小节再显式声明一次 C：用于验证改调号只影响区间。 */
private fun keyRangesXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>key range test</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..3) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) append(guitarAttributesXml())
        if (measure == 3) append(guitarAttributesXml(includeKey = true))
        append(noteXml("F", 4))
        repeat(3) { append(restXml()) }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

/** 两小节 C 大调，第 1 小节 F 延音到第 2 小节 F（整条链由调号决定）。 */
private fun keyTieXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>key tie test</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..2) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) append(guitarAttributesXml())
        append(noteXml("F", 4, tie = if (measure == 1) "start" else "stop"))
        repeat(3) { append(restXml()) }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

/** 两小节 d 小调（fifths=-1, mode=minor），全是休止符；只用来验证调号模式保留。 */
private fun minorRestsXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>minor key test</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..2) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) append(guitarAttributesXml(keyFifths = -1, mode = "minor"))
        repeat(4) { append(restXml()) }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

/** 两小节 C 大调：第 1 小节 C4/D4 四分 + E4 二分，第 2 小节 G4 全音符；用于删音后改小节长度。 */
private fun deleteShrinkXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>delete shrink</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>E</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
        <measure number="2">
          <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/** 第 1 小节 C4/E4/G4 和弦 + D4 + 二分休止；用于删和弦头与成员。 */
private fun deleteChordXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>delete chord</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
          <note><chord/><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
          <note><chord/><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
          <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/** 两小节：第 1 小节 C4 四分 + D4 附点四分 + E4 八分 + F4 四分（4/4），第 2 小节全音符；用于插入附点休止。 */
private fun dottedNoteXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>dotted insert rest</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>2</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>D</step><octave>4</octave></pitch><duration>3</duration><dot/><voice>1</voice><type>quarter</type></note>
          <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>eighth</type></note>
          <note><pitch><step>F</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice><type>quarter</type></note>
        </measure>
        <measure number="2">
          <note><pitch><step>G</step><octave>4</octave></pitch><duration>8</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/** 三小节：第 1 小节 C4 延音起点 + D4 连音起点，第 2 小节 C4 延音/连音终点，第 3 小节 G4。 */
private fun measureDeleteXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>measure delete</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><tie type="start"/><voice>1</voice><type>quarter</type><notations><tied type="start"/></notations></note>
          <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type><notations><slur type="start" number="1"/></notations></note>
          <note><pitch><step>E</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
        <measure number="2">
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><tie type="stop"/><voice>1</voice><type>whole</type><notations><tied type="stop"/><slur type="stop" number="1"/></notations></note>
        </measure>
        <measure number="3">
          <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/** 四小节：4/4 C → 3/4 G → 无声明（继承 3/4 G）→ 4/4 C。用于删小节后的调号/拍号继承。 */
private fun measureSignaturesXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>measure signatures</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    fun attributes(fifths: Int, beats: Int) {
        append("      <attributes>\n")
        append("        <divisions>1</divisions>\n")
        append("        <key><fifths>$fifths</fifths><mode>major</mode></key>\n")
        append("        <time><beats>$beats</beats><beat-type>4</beat-type></time>\n")
        append("        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>\n")
        append("      </attributes>\n")
    }
    append("    <measure number=\"1\">\n")
    attributes(0, 4)
    repeat(4) { append(restXml()) }
    append("    </measure>\n")
    append("    <measure number=\"2\">\n")
    attributes(1, 3)
    repeat(3) { append(restXml()) }
    append("    </measure>\n")
    append("    <measure number=\"3\">\n")
    repeat(3) { append(restXml()) }
    append("    </measure>\n")
    append("    <measure number=\"4\">\n")
    attributes(0, 4)
    repeat(4) { append(restXml()) }
    append("    </measure>\n")
    append("</part>\n</score-partwise>\n")
}

/** 四小节全休止，用于播放结构随删小节重映射。 */
private fun fourMeasuresXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>four measures</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..4) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) append(guitarAttributesXml())
        repeat(4) { append(restXml()) }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

/** 三小节：第 1 小节 8 个四分音符（相当于两个 4/4 被合成一个，G 大调），第 2/3 小节各 4 个。 */
private fun measureSplitXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>split measure</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    fun note(step: String, octave: Int, tieStart: Boolean = false, tieStop: Boolean = false) {
        append("      <note><pitch><step>$step</step><octave>$octave</octave></pitch><duration>1</duration>")
        if (tieStart) append("<tie type=\"start\"/>")
        if (tieStop) append("<tie type=\"stop\"/>")
        append("<voice>1</voice><type>quarter</type>")
        if (tieStart || tieStop) {
            append("<notations>")
            if (tieStart) append("<tied type=\"start\"/>")
            if (tieStop) append("<tied type=\"stop\"/>")
            append("</notations>")
        }
        append("</note>\n")
    }
    append("    <measure number=\"1\">\n")
    append(
        """      <attributes>
        <divisions>1</divisions>
        <key><fifths>1</fifths><mode>major</mode></key>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
""",
    )
    note("C", 4)
    note("D", 4)
    note("E", 4)
    note("G", 4, tieStart = true)
    note("G", 4, tieStop = true)
    note("A", 4)
    note("B", 4)
    note("C", 5)
    append("    </measure>\n")
    append("    <measure number=\"2\">\n")
    note("D", 4)
    note("E", 4)
    note("G", 4)
    note("A", 4)
    append("    </measure>\n")
    append("    <measure number=\"3\">\n")
    note("C", 4)
    note("D", 4)
    note("E", 4)
    note("G", 4)
    append("    </measure>\n")
    append("</part>\n</score-partwise>\n")
}

/** 三小节：前两小节各 2 个四分音符（OMR 把一个小节误拆成两条小节线），第 3 小节 4 个。 */
private fun spuriousBarlineXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>spurious barline</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <key><fifths>1</fifths><mode>major</mode></key>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
      <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
      <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
    </measure>
    <measure number="2">
      <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
      <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
    </measure>
    <measure number="3">
      <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
      <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
      <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
      <note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
    </measure>
  </part>
</score-partwise>
""",
    )
}

/** 三小节 4/4：每小节 4 个四分音符（measure1 C4 D4 E4 G4，measure2 A4 B4 C5 D5，measure3 E4 F4 G4 A4）。 */
private fun insertableMeasuresXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>insertable measures</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    fun note(step: String, octave: Int) {
        append(
            "      <note><pitch><step>$step</step><octave>$octave</octave></pitch>" +
                "<duration>1</duration><voice>1</voice><type>quarter</type></note>\n",
        )
    }
    append("    <measure number=\"1\">\n")
    append(guitarAttributesXml())
    note("C", 4)
    note("D", 4)
    note("E", 4)
    note("G", 4)
    append("    </measure>\n")
    append("    <measure number=\"2\">\n")
    note("A", 4)
    note("B", 4)
    note("C", 5)
    note("D", 5)
    append("    </measure>\n")
    append("    <measure number=\"3\">\n")
    note("E", 4)
    note("F", 4)
    note("G", 4)
    note("A", 4)
    append("    </measure>\n")
    append("</part>\n</score-partwise>\n")
}

/** 两小节 4/4：measure1 C4 D4 E4 G4；measure2 A4 四分 + 两个休止（四分、二分）。 */
private fun restAfterPitchedXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>rest after pitched</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    fun note(step: String, octave: Int) {
        append(
            "      <note><pitch><step>$step</step><octave>$octave</octave></pitch>" +
                "<duration>1</duration><voice>1</voice><type>quarter</type></note>\n",
        )
    }
    append("    <measure number=\"1\">\n")
    append(guitarAttributesXml())
    note("C", 4)
    note("D", 4)
    note("E", 4)
    note("G", 4)
    append("    </measure>\n")
    append("    <measure number=\"2\">\n")
    note("A", 4)
    append("      <note><rest/><duration>1</duration><voice>1</voice><type>quarter</type></note>\n")
    append("      <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>\n")
    append("    </measure>\n")
    append("</part>\n</score-partwise>\n")
}

class ProofreadingFlowTest {
    @Test
    fun rightHandCandidateIsAdoptedOntoItsNoteWithOriginalPrintSource() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        assertNull(note.right_finger)
        assertNull(note.fingering_source)

        val adopted = ProofreadingEdits.applyRightHandFingering(score, note.note_id, "m")
        assertNotNull(adopted)
        assertEquals(score.score_revision + 1, adopted.score_revision)
        val adoptedNote = adopted.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals("m", adoptedNote.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, adoptedNote.fingering_source)
        // Only the target event's right-hand fields change; other events stay untouched.
        assertEquals(
            events.filter { it.note_id != note.note_id },
            adopted.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id },
        )
        assertTrue(
            ScoreSemantics.validate(adopted).none { it.severity == IssueSeverity.ERROR },
            "adopting a right-hand fingering must not introduce analyzer errors",
        )
        // Export must carry the user-confirmed fingering as MusicXML <pluck>.
        val xml = MusicXmlWriter.write(adopted)
        assertTrue(xml.contains("<pluck>m</pluck>"), "export must write the adopted right-hand fingering")
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            "m",
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.right_finger,
        )

        // Invalid letters, unknown notes and rests are rejected without producing a score.
        assertNull(ProofreadingEdits.applyRightHandFingering(score, note.note_id, "q"))
        assertNull(ProofreadingEdits.applyRightHandFingering(score, note.note_id, "P"))
        assertNull(ProofreadingEdits.applyRightHandFingering(score, "nope", "m"))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyRightHandFingering(score, rest.note_id, "m"))
    }

    @Test
    fun uncircledLeftHandDigitAdoptsAsLeftFingerButOpenStringZeroIsNotWritten() {
        // 第 29 批：未圈 1–4 采用为 left_finger（来源 ORIGINAL_PRINT），0=空弦不写入
        // （契约用 left_finger=null 表示空弦，MusicXML 也只会写 1–4 的 <fingering>）。
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        assertNull(note.left_finger)

        val adopted = ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 1)
        assertNotNull(adopted)
        val adoptedNote = adopted.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(1, adoptedNote.left_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, adoptedNote.fingering_source)
        assertNull(adoptedNote.string_id)
        assertNull(adoptedNote.right_finger)
        assertEquals(
            events.filter { it.note_id != note.note_id },
            adopted.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id },
        )
        assertTrue(
            ScoreSemantics.validate(adopted).none { it.severity == IssueSeverity.ERROR },
            "adopting an uncircled finger must not introduce analyzer errors",
        )
        val xml = MusicXmlWriter.write(adopted)
        assertTrue(xml.contains("<fingering>1</fingering>"), "export must write the adopted uncircled finger")
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            1,
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.left_finger,
        )

        // 0（空弦）不是可写入的 left_finger；校对页只显示提示，不提供写入按钮。
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 0))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, rest.note_id, 1))
    }

    @Test
    fun circledCandidateCanBeAdoptedAsStringNumberOrLeftFinger() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        assertNull(note.string_id)
        assertNull(note.left_finger)
        val others = { s: com.guitarscore.contract.Score ->
            s.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id }
        }

        // Adopt as string number: only string_id + source change; export/reparse keeps it.
        val asString = ProofreadingEdits.applyStringNumber(score, note.note_id, 3)
        assertNotNull(asString)
        assertEquals(score.score_revision + 1, asString.score_revision)
        val stringNote = asString.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(3, stringNote.string_id)
        assertNull(stringNote.left_finger)
        assertNull(stringNote.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, stringNote.fingering_source)
        assertEquals(others(score), others(asString))
        assertTrue(
            ScoreSemantics.validate(asString).none { it.severity == IssueSeverity.ERROR },
            "adopting a string number must not introduce analyzer errors",
        )
        val stringXml = MusicXmlWriter.write(asString)
        assertTrue(stringXml.contains("<string>3</string>"), "export must write the adopted string number")
        val reparsedString = MusicXmlScoreParser().parse(stringXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            3,
            reparsedString.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.string_id,
        )

        // Adopt as left-hand finger on the original score.
        val asFinger = ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 2)
        assertNotNull(asFinger)
        assertEquals(score.score_revision + 1, asFinger.score_revision)
        val fingerNote = asFinger.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(2, fingerNote.left_finger)
        assertNull(fingerNote.string_id)
        assertNull(fingerNote.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, fingerNote.fingering_source)
        assertEquals(others(score), others(asFinger))
        assertTrue(
            ScoreSemantics.validate(asFinger).none { it.severity == IssueSeverity.ERROR },
            "adopting a left-hand finger must not introduce analyzer errors",
        )
        val fingerXml = MusicXmlWriter.write(asFinger)
        assertTrue(fingerXml.contains("<fingering>2</fingering>"), "export must write the adopted left finger")
        val reparsedFinger = MusicXmlScoreParser().parse(fingerXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            2,
            reparsedFinger.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.left_finger,
        )

        // Out-of-range digits, unknown notes and rests produce no score.
        assertNull(ProofreadingEdits.applyStringNumber(score, note.note_id, 0))
        assertNull(ProofreadingEdits.applyStringNumber(score, note.note_id, 7))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 0))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 5))
        assertNull(ProofreadingEdits.applyStringNumber(score, "nope", 3))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, "nope", 2))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyStringNumber(score, rest.note_id, 3))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, rest.note_id, 2))
    }

    @Test
    fun manualFingeringSetsAllThreeChannelsWithUserSourceAndClears() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        val others = { s: com.guitarscore.contract.Score ->
            s.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id }
        }

        // 人工写入：三个通道一起写，来源记 USER，自动置信度清空；其它事件不动。
        val manual = ProofreadingEdits.applyManualFingering(score, note.note_id, 2, 3, "a")
        assertNotNull(manual)
        assertEquals(score.score_revision + 1, manual.score_revision)
        val manualNote = manual.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(2, manualNote.left_finger)
        assertEquals(3, manualNote.string_id)
        assertEquals("a", manualNote.right_finger)
        assertEquals(FingeringSource.USER, manualNote.fingering_source)
        assertNull(manualNote.fingering_confidence)
        assertEquals(others(score), others(manual))
        assertTrue(
            ScoreSemantics.validate(manual).none { it.severity == IssueSeverity.ERROR },
            "manual fingering must not introduce analyzer errors",
        )
        val xml = MusicXmlWriter.write(manual)
        assertTrue(xml.contains("<fingering>2</fingering>"))
        assertTrue(xml.contains("<string>3</string>"))
        assertTrue(xml.contains("<pluck>a</pluck>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val reparsedNote = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(2, reparsedNote.left_finger)
        assertEquals(3, reparsedNote.string_id)
        assertEquals("a", reparsedNote.right_finger)

        // 界面只会替换一个通道，但传入的是完整三元组；未改的通道必须保留。
        val changedRight = ProofreadingEdits.applyManualFingering(manual, note.note_id, 2, 3, "i")
        assertNotNull(changedRight)
        assertEquals(manual.score_revision + 1, changedRight.score_revision)
        val changedNote = changedRight.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(2, changedNote.left_finger)
        assertEquals(3, changedNote.string_id)
        assertEquals("i", changedNote.right_finger)
        assertEquals(FingeringSource.USER, changedNote.fingering_source)
        assertEquals(changedRight, ProofreadingEdits.applyManualFingering(changedRight, note.note_id, 2, 3, "i"))

        // 清除本音指法：三通道、来源与置信度一起清空；对空指法再清不升 revision。
        val cleared = ProofreadingEdits.applyManualFingering(changedRight, note.note_id, null, null, null)
        assertNotNull(cleared)
        assertEquals(changedRight.score_revision + 1, cleared.score_revision)
        val clearedNote = cleared.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertNull(clearedNote.left_finger)
        assertNull(clearedNote.string_id)
        assertNull(clearedNote.right_finger)
        assertNull(clearedNote.fingering_source)
        assertNull(clearedNote.fingering_confidence)
        assertEquals(cleared, ProofreadingEdits.applyManualFingering(cleared, note.note_id, null, null, null))
        val clearedXml = MusicXmlWriter.write(cleared)
        assertFalse(clearedXml.contains("<fingering>"))
        assertFalse(clearedXml.contains("<string>"))
        assertFalse(clearedXml.contains("<pluck>"))
        assertTrue(
            ScoreSemantics.validate(cleared).none { it.severity == IssueSeverity.ERROR },
            "clearing fingerings must not introduce analyzer errors",
        )

        // 越界值、未知音、休止符一律拒绝。
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, 0, null, null))
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, 5, null, null))
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, null, 0, null))
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, null, 7, null))
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, null, null, "P"))
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, null, null, "q"))
        assertNull(ProofreadingEdits.applyManualFingering(score, "nope", 1, 1, "p"))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyManualFingering(score, rest.note_id, 1, 1, "p"))
    }

    @Test
    fun manualFretWritesFretClearsOpenStringFingerAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        val eventOf = { s: Score, id: String ->
            s.measures.flatMap { it.voices }.flatMap { it.events }.single { it.note_id == id }
        }

        // 人工写入品位（第 4 个通道）：来源 USER、置信度清空，导出写 <fret> 并能再解析回同值。
        val fretted = ProofreadingEdits.applyManualFingering(score, note.note_id, 2, 3, "m", 5)
        assertNotNull(fretted)
        assertEquals(score.score_revision + 1, fretted.score_revision)
        val frettedNote = eventOf(fretted, note.note_id)
        assertEquals(2, frettedNote.left_finger)
        assertEquals(3, frettedNote.string_id)
        assertEquals(5, frettedNote.fret)
        assertEquals("m", frettedNote.right_finger)
        assertEquals(FingeringSource.USER, frettedNote.fingering_source)
        assertNull(frettedNote.fingering_confidence)
        assertTrue(
            ScoreSemantics.validate(fretted).none { it.severity == IssueSeverity.ERROR },
            "manual fret must not introduce analyzer errors",
        )
        val xml = MusicXmlWriter.write(fretted)
        assertTrue(xml.contains("<fret>5</fret>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(5, eventOf(reparsed, note.note_id).fret)

        // 同值不升 revision；改其它通道时品位随参数保留。
        assertEquals(fretted, ProofreadingEdits.applyManualFingering(fretted, note.note_id, 2, 3, "m", 5))
        val changedRight = ProofreadingEdits.applyManualFingering(fretted, note.note_id, 2, 3, "i", 5)
        assertNotNull(changedRight)
        assertEquals(5, eventOf(changedRight, note.note_id).fret)
        assertEquals("i", eventOf(changedRight, note.note_id).right_finger)

        // 品位 0 = 空弦：契约要求空弦 left_finger=null，传入的手指被清掉，其它通道保留。
        val open = ProofreadingEdits.applyManualFingering(changedRight, note.note_id, 2, 3, "i", 0)
        assertNotNull(open)
        val openNote = eventOf(open, note.note_id)
        assertEquals(0, openNote.fret)
        assertNull(openNote.left_finger)
        assertEquals(3, openNote.string_id)
        assertEquals("i", openNote.right_finger)
        assertEquals(FingeringSource.USER, openNote.fingering_source)
        assertTrue(
            ScoreSemantics.validate(open).none { it.severity == IssueSeverity.ERROR },
            "open string must not carry a left-hand finger",
        )

        // 清除本音指法：品位与其它通道一起清空。
        val cleared = ProofreadingEdits.applyManualFingering(open, note.note_id, null, null, null)
        assertNotNull(cleared)
        val clearedNote = eventOf(cleared, note.note_id)
        assertNull(clearedNote.fret)
        assertNull(clearedNote.left_finger)
        assertNull(clearedNote.string_id)
        assertNull(clearedNote.right_finger)
        assertNull(clearedNote.fingering_source)
        assertFalse(MusicXmlWriter.write(cleared).contains("<fret>"))
        assertTrue(
            ScoreSemantics.validate(cleared).none { it.severity == IssueSeverity.ERROR },
            "clearing fingerings must not introduce analyzer errors",
        )

        // 越界品位、未知音、休止符拒绝。
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, null, null, null, -1))
        assertNull(ProofreadingEdits.applyManualFingering(score, note.note_id, null, null, null, 20))
        assertNull(ProofreadingEdits.applyManualFingering(score, "nope", null, null, null, 3))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyManualFingering(score, rest.note_id, null, null, null, 3))
    }

    @Test
    fun manualFretMakesSameStringConflictVisibleToTheAnalyzer() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val note = score.measures.flatMap { it.voices }.flatMap { it.events }.first { !it.is_rest }
        val doubled = ProofreadingEdits.insertSimultaneousNote(score, note.note_id)
        assertNotNull(doubled)

        val first = ProofreadingEdits.applyManualFingering(doubled.score, note.note_id, null, 3, null, 5)
        assertNotNull(first)
        val both = ProofreadingEdits.applyManualFingering(first, doubled.noteId, null, 3, null, 7)
        assertNotNull(both)
        val issues = ScoreSemantics.validate(both)
        val conflict = issues.firstOrNull { it.code == IssueCodes.STRING_FRET_CONFLICT }
        assertNotNull(conflict, "two same-string frets at one onset must be reported: $issues")
        assertEquals(IssueSeverity.ERROR, conflict.severity)

        // 两根同时的音用同一根弦的同一个品不冲突（如横按中的八度）。
        val sameFret = ProofreadingEdits.applyManualFingering(first, doubled.noteId, null, 3, null, 5)
        assertNotNull(sameFret)
        assertTrue(ScoreSemantics.validate(sameFret).none { it.code == IssueCodes.STRING_FRET_CONFLICT })
    }

    @Test
    fun samePitchSlurIsReportedAndCanBeConvertedToTieThenSavedAndReopened() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val issues = ScoreSemantics.validate(score)
        val slurIssue = issues.firstOrNull { it.code == IssueCodes.SLUR_PITCH_SAME }
        assertNotNull(slurIssue, "parser must keep the same-pitch slur for the analyzer: $issues")
        assertEquals(IssueSeverity.ERROR, slurIssue.severity)
        assertTrue(canFixSlurAsTie(slurIssue))

        val fixed = ProofreadingEdits.applySlurAsTie(score, slurIssue.note_id!!)
        assertNotNull(fixed)
        assertTrue(ScoreSemantics.validate(fixed).none { it.code == IssueCodes.SLUR_PITCH_SAME })
        assertTrue(fixed.slurs.isEmpty())

        val sounding = fixed.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
        assertEquals(2, sounding.size)
        val first = sounding.first { it.tie?.is_tie_start == true }
        val second = sounding.first { it.tie?.is_tie_stop == true }
        assertTrue(first.tie!!.is_tie_start && !first.tie!!.is_tie_stop)
        assertTrue(second.tie!!.is_tie_stop && !second.tie!!.is_tie_start)
        assertEquals(first.tie!!.tie_group_id, second.tie!!.tie_group_id)

        // Save path: writer -> parser -> score keeps the tie and notes, and the library stores it.
        val xml = MusicXmlWriter.write(fixed)
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val reparsedSounding = reparsed.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
        assertEquals(2, reparsedSounding.size)
        assertTrue(reparsedSounding.any { it.tie?.is_tie_start == true })
        assertTrue(reparsedSounding.any { it.tie?.is_tie_stop == true })
        assertTrue(ScoreSemantics.validate(reparsed).none { it.code == IssueCodes.SLUR_PITCH_SAME })

        val store = MemoryStore()
        val library = UserLibrary(store)
        val entry = library.importScore(xml.encodeToByteArray())
        assertEquals(listOf(entry.id), library.entries().map { it.id })
        assertTrue(store.files.getValue(entry.id).isNotEmpty())
        assertNotNull(library.readBytes(entry))
    }

    @Test
    fun nonSamePitchSlurIsNotConverted() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first()
        // Changing one pitch makes the slur a real legato slur; apply must refuse and change nothing.
        val changed = score.copy(
            measures = score.measures.map { m ->
                m.copy(voices = m.voices.map { v ->
                    v.copy(events = v.events.map { e ->
                        if (e.note_id == first.note_id) e.copy(pitch_midi = 62, pitch_name = "D3") else e
                    })
                })
            },
        )
        assertNull(ProofreadingEdits.applySlurAsTie(changed, first.note_id))
        assertEquals(score.slurs, changed.slurs)
    }

    @Test
    fun issueKeysAreStableAndDistinct() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val issues = ScoreSemantics.validate(score)
        assertEquals(issues.size, issues.map(::issueKey).toSet().size)
    }

    @Test
    fun perNotePitchEditKeepsOctaveShiftAndRoundTripsThroughMusicXml() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals(48, first.pitch_midi, "written C4 under an 8vb clef sounds C3")
        assertEquals("C4", first.pitch_name)

        val edited = ProofreadingEdits.transposeNote(score, first.note_id, 1)
        assertNotNull(edited)
        val transposed = edited.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals(49, transposed.pitch_midi)
        assertEquals("C#4", transposed.pitch_name)
        assertEquals(PitchStep.C, transposed.step)
        assertEquals(1, transposed.alter)
        assertEquals(4, transposed.octave)
        // 显式写临时记号，导出再导入不必依赖调号猜测。
        assertEquals(AccidentalDisplay.SHARP, transposed.accidental_display)
        assertEquals(score.score_revision + 1, edited.score_revision)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val again = reparsed.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals(49, again.pitch_midi)
        assertEquals("C#4", again.pitch_name)
        assertEquals(1, again.alter)

        assertNull(ProofreadingEdits.transposeNote(score, first.note_id, 100), "out-of-range MIDI is rejected")
        val rest = score.measures.first().voices.first().events.first { it.is_rest }
        assertNull(ProofreadingEdits.transposeNote(score, rest.note_id, 1), "rests have no pitch")
        assertNull(ProofreadingEdits.transposeNote(score, "missing-note", 1))
    }

    @Test
    fun perNotePitchEditUsesFlatsInFlatKeysAndDottedDurationChoicesStayExact() {
        val flatXml = slurSamePitchXml().replace(
            "<time><beats>4</beats>",
            "<key><fifths>-2</fifths></key><time><beats>4</beats>",
        )
        val score = MusicXmlScoreParser().parse(flatXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first { !it.is_rest }
        val edited = ProofreadingEdits.transposeNote(score, first.note_id, 1)
        assertNotNull(edited)
        val transposed = edited.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals("Db4", transposed.pitch_name)
        assertEquals(PitchStep.D, transposed.step)
        assertEquals(-1, transposed.alter)
        assertEquals(AccidentalDisplay.FLAT, transposed.accidental_display)

        val choices = ProofreadingEdits.durationChoices(480)
        assertTrue(choices.any { it.ticks == 480L && it.label == "1/4" })
        assertTrue(choices.any { it.ticks == 720L && it.label == "附点1/4" })
        assertTrue(choices.zipWithNext().all { (a, b) -> a.ticks < b.ticks })
        assertEquals(360L, ProofreadingEdits.adjacentDuration(480, 480, -1))
        assertEquals(720L, ProofreadingEdits.adjacentDuration(480, 480, 1))
        assertNull(ProofreadingEdits.adjacentDuration(1, 480, -1))
    }

    @Test
    fun directPitchSelectionKeepsOctaveAnd8vbAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals(48, first.pitch_midi, "written C4 under an 8vb clef sounds C3")

        // 当前书写 C4：点 G 保持八度不变 → G4（书写 67、实音 55），不是 G3。
        val g = assertNotNull(ProofreadingEdits.setNotePitch(score, first.note_id, PitchStep.G, 0))
        val gNote = g.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals("G4", gNote.pitch_name)
        assertEquals(PitchStep.G, gNote.step)
        assertEquals(0, gNote.alter)
        assertEquals(4, gNote.octave)
        assertEquals(55, gNote.pitch_midi, "8vb shift stays 12 semitones")
        assertEquals(score.score_revision + 1, g.score_revision)

        // G4 点 B：八度不变 → B4。
        val b = assertNotNull(ProofreadingEdits.setNotePitch(g, first.note_id, PitchStep.B, 0))
        val bNote = b.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals("B4", bNote.pitch_name)
        assertEquals(PitchStep.B, bNote.step)
        assertEquals(59, bNote.pitch_midi)

        // 降 B♭4：书写 70、实音 58，并显式写降号。
        val flat = assertNotNull(ProofreadingEdits.setNotePitch(b, first.note_id, PitchStep.B, -1))
        val flatNote = flat.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals("Bb4", flatNote.pitch_name)
        assertEquals(58, flatNote.pitch_midi)
        assertEquals(AccidentalDisplay.FLAT, flatNote.accidental_display)

        // 同一目标再次设置原样返回：不升修订号、不进撤销栈。
        val unchanged = assertNotNull(ProofreadingEdits.setNotePitch(flat, first.note_id, PitchStep.B, -1))
        assertEquals(flat, unchanged)
        assertEquals(flat.score_revision, unchanged.score_revision)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(flat).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val again = reparsed.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals("Bb4", again.pitch_name)
        assertEquals(58, again.pitch_midi)
        assertEquals(-1, again.alter)

        val rest = score.measures.first().voices.first().events.first { it.is_rest }
        assertNull(ProofreadingEdits.setNotePitch(score, rest.note_id, PitchStep.G, 0), "rests have no pitch")
        assertNull(ProofreadingEdits.setNotePitch(score, "missing-note", PitchStep.G, 0))
        assertNull(
            ProofreadingEdits.setNotePitch(score, first.note_id, PitchStep.G, 3),
            "double accidentals beyond alter -2..2 are rejected",
        )
        val highOctave = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(
                            events = voice.events.map { e ->
                                if (e.note_id == first.note_id) {
                                    e.copy(
                                        step = PitchStep.C,
                                        alter = 0,
                                        octave = 9,
                                        pitch_midi = 108,
                                        pitch_name = "C9",
                                    )
                                } else {
                                    e
                                }
                            },
                        )
                    },
                )
            },
        )
        assertNull(
            ProofreadingEdits.setNotePitch(highOctave, first.note_id, PitchStep.B, 0),
            "keeping octave 9 and choosing B would exceed written MIDI 127",
        )
    }

    @Test
    fun directPitchSelectionMovesWholeTieChainAndLeavesOtherNotesAlone() {
        val base = MusicXmlScoreParser().parse(tieEditingXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = base.measures[0].voices[0].events.filter { !it.is_rest }[0]
        val second = base.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val third = base.measures[0].voices[0].events.filter { !it.is_rest }[2]
        val nextMeasure = base.measures[1].voices[0].events.first()
        val s1 = assertNotNull(ProofreadingEdits.addTie(base, first.note_id, second.note_id))
        val s2 = assertNotNull(ProofreadingEdits.addTie(s1, second.note_id, third.note_id))
        val tied = assertNotNull(ProofreadingEdits.addTie(s2, third.note_id, nextMeasure.note_id))

        // 从链尾选中直选 D♯4：四音链（跨小节）都改成 D♯4（书写 63、实音 51）。
        val edited = assertNotNull(ProofreadingEdits.setNotePitch(tied, nextMeasure.note_id, PitchStep.D, 1))
        val notes = edited.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
        assertEquals(4, notes.size)
        assertTrue(notes.all { it.pitch_name == "D#4" && it.pitch_midi == 51 && it.alter == 1 && it.octave == 4 })
        assertTrue(notes.all { it.step == PitchStep.D })
        assertTrue(notes.all { it.tie?.tie_group_id != null }, "tie group survives a direct pitch change")
        assertEquals(1, notes.count { it.tie!!.is_tie_start && !it.tie!!.is_tie_stop })
        assertEquals(1, notes.count { it.tie!!.is_tie_stop && !it.tie!!.is_tie_start })
        assertEquals(tied.score_revision + 1, edited.score_revision)
        assertTrue(
            ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR },
            "直选音高同步延音链后不应出现校验错误：${ScoreSemantics.validate(edited)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedNotes = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(listOf("D#4", "D#4", "D#4", "D#4"), reparsedNotes.map { it.pitch_name })
        assertTrue(reparsedNotes.all { it.pitch_midi == 51 && it.alter == 1 })
        assertEquals(4, reparsedNotes.count { it.tie?.tie_group_id != null })

        // 未连延音线的同音高音不受影响。
        val solo = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val soloNotes = solo.measures.first().voices.first().events.filter { !it.is_rest }
        val soloFirst = soloNotes.first()
        val changed = assertNotNull(ProofreadingEdits.setNotePitch(solo, soloFirst.note_id, PitchStep.E, 0))
        val changedNotes = changed.measures.first().voices.first().events.filter { !it.is_rest }
        assertEquals("E4", changedNotes.first { it.note_id == soloFirst.note_id }.pitch_name)
        assertTrue(
            changedNotes.filter { it.note_id != soloFirst.note_id }.all { it.pitch_name == "C4" },
            "untied notes keep their own pitch",
        )
    }

    @Test
    fun enharmonicSpellingTogglesSharpAndFlatWithoutChangingSound() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.first().voices.first().events
        val first = events.first { !it.is_rest }
        val natural = events.last { !it.is_rest }
        assertEquals("C#4", first.pitch_name)
        assertEquals(49, first.pitch_midi, "written C#4 under an 8vb clef sounds C#3 = 49")

        val alternative = ProofreadingEdits.enharmonicSpelling(score, first.note_id)
        assertNotNull(alternative)
        assertEquals("Db4", alternative.name)
        assertEquals(PitchStep.D, alternative.step)
        assertEquals(-1, alternative.alter)
        assertEquals(4, alternative.octave)
        assertNull(
            ProofreadingEdits.enharmonicSpelling(score, natural.note_id),
            "natural notes do not offer a spelling toggle",
        )
        assertNull(ProofreadingEdits.enharmonicSpelling(score, "missing-note"))

        val flatScore = ProofreadingEdits.toggleNoteSpelling(score, first.note_id)
        assertNotNull(flatScore)
        val flat = flatScore.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals(49, flat.pitch_midi, "enharmonic rewrite never changes sounding pitch")
        assertEquals("Db4", flat.pitch_name)
        assertEquals(PitchStep.D, flat.step)
        assertEquals(-1, flat.alter)
        assertEquals(4, flat.octave)
        assertEquals(AccidentalDisplay.FLAT, flat.accidental_display)
        assertEquals(score.score_revision + 1, flatScore.score_revision)
        assertEquals(
            natural.pitch_midi,
            flatScore.measures.first().voices.first().events.first { it.note_id == natural.note_id }.pitch_midi,
            "other notes keep their sounding pitch",
        )

        val back = ProofreadingEdits.toggleNoteSpelling(flatScore, first.note_id)
        assertNotNull(back)
        val sharp = back.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals("C#4", sharp.pitch_name)
        assertEquals(PitchStep.C, sharp.step)
        assertEquals(1, sharp.alter)
        assertEquals(49, sharp.pitch_midi)
        assertEquals(AccidentalDisplay.SHARP, sharp.accidental_display)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(flatScore).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val again = reparsed.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals(49, again.pitch_midi)
        assertEquals("Db4", again.pitch_name)
        assertEquals(PitchStep.D, again.step)
        assertEquals(-1, again.alter)
        assertEquals(4, again.octave)

        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.toggleNoteSpelling(score, rest.note_id))
        assertNull(ProofreadingEdits.toggleNoteSpelling(score, "missing-note"))
    }

    @Test
    fun enharmonicSpellingCanCrossOctaveForAlteredNaturalNames() {
        val cFlatXml = chromaticPairXml()
            .replace(
                "<pitch><step>C</step><alter>1</alter><octave>4</octave></pitch>",
                "<pitch><step>C</step><alter>-1</alter><octave>4</octave></pitch>",
            )
            .replace("<accidental>sharp</accidental>", "<accidental>flat</accidental>")
        val score = MusicXmlScoreParser().parse(cFlatXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals("Cb4", first.pitch_name)
        assertEquals(47, first.pitch_midi)

        val alternative = ProofreadingEdits.enharmonicSpelling(score, first.note_id)
        assertNotNull(alternative)
        assertEquals("B3", alternative.name)
        assertEquals(PitchStep.B, alternative.step)
        assertEquals(0, alternative.alter)
        assertEquals(3, alternative.octave)

        val edited = ProofreadingEdits.toggleNoteSpelling(score, first.note_id)
        assertNotNull(edited)
        val rewritten = edited.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals("B3", rewritten.pitch_name)
        assertEquals(PitchStep.B, rewritten.step)
        assertEquals(0, rewritten.alter)
        assertEquals(3, rewritten.octave)
        assertEquals(47, rewritten.pitch_midi)
        assertNull(rewritten.accidental_display, "B natural needs no accidental in C major")
    }

    @Test
    fun enharmonicSpellingChangesWholeTieChainAcrossMeasures() {
        val base = MusicXmlScoreParser().parse(tieEditingXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = base.measures[0].voices.first().events.first { !it.is_rest }
        val last = base.measures[1].voices.first().events.first { !it.is_rest }
        val firstSharp = ProofreadingEdits.transposeNote(base, first.note_id, 1)
        assertNotNull(firstSharp)
        val bothSharp = ProofreadingEdits.transposeNote(firstSharp, last.note_id, 1)
        assertNotNull(bothSharp)
        val tied = ProofreadingEdits.addTie(bothSharp, first.note_id, last.note_id)
        assertNotNull(tied)
        val groupId = tied.measures[0].voices.first().events
            .first { it.note_id == first.note_id }.tie?.tie_group_id
        assertNotNull(groupId)
        val group = tied.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { it.tie?.tie_group_id == groupId }
        assertEquals(2, group.size)
        assertTrue(group.all { it.pitch_name == "C#4" })

        val edited = ProofreadingEdits.toggleNoteSpelling(tied, first.note_id)
        assertNotNull(edited)
        val groupAfter = edited.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { it.tie?.tie_group_id == groupId }
        assertEquals(2, groupAfter.size)
        assertTrue(
            groupAfter.all {
                it.pitch_name == "Db4" &&
                    it.step == PitchStep.D &&
                    it.alter == -1 &&
                    it.octave == 4 &&
                    it.pitch_midi == 49
            },
        )
        assertEquals(listOf(0, 1), groupAfter.map { it.measure_index }.distinct().sorted())

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedFirst = reparsed.measures[0].voices.first().events.first { !it.is_rest }
        val reparsedLast = reparsed.measures[1].voices.first().events.first { !it.is_rest }
        assertEquals("Db4", reparsedFirst.pitch_name)
        assertEquals("Db4", reparsedLast.pitch_name)
        assertEquals(-1, reparsedFirst.alter)
        assertEquals(-1, reparsedLast.alter)
        assertTrue(reparsedFirst.tie?.is_tie_start == true)
        assertTrue(reparsedLast.tie?.is_tie_stop == true)
    }

    @Test
    fun transposingTiedNoteMovesWholeChainAcrossMeasures() {
        val base = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val first = base.measures[0].voices[0].events.filter { !it.is_rest }[0]
        val second = base.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val third = base.measures[0].voices[0].events.filter { !it.is_rest }[2]
        val nextMeasure = base.measures[1].voices[0].events.first()
        val s1 = assertNotNull(ProofreadingEdits.addTie(base, first.note_id, second.note_id))
        val s2 = assertNotNull(ProofreadingEdits.addTie(s1, second.note_id, third.note_id))
        val tied = assertNotNull(ProofreadingEdits.addTie(s2, third.note_id, nextMeasure.note_id))
        val group = tied.measures[0].voices[0].events
            .first { it.note_id == first.note_id }.tie!!.tie_group_id

        // 选中第二小节的链尾，改一个半音后整条四音链（跨小节）都应一起移动。
        val edited = assertNotNull(ProofreadingEdits.transposeNote(tied, nextMeasure.note_id, 1))
        val editedNotes = edited.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(listOf("C#4", "C#4", "C#4", "C#4"), editedNotes.map { it.pitch_name })
        assertTrue(editedNotes.all { it.pitch_midi == 49 && it.alter == 1 && it.octave == 4 })
        assertTrue(editedNotes.all { it.tie?.tie_group_id == group })
        assertTrue(editedNotes.first().tie!!.is_tie_start)
        assertTrue(editedNotes.last().tie!!.is_tie_stop)
        assertEquals(tied.score_revision + 1, edited.score_revision)
        assertTrue(
            ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR },
            "延音链移调后不应出现校验错误：${ScoreSemantics.validate(edited)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedNotes = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(listOf("C#4", "C#4", "C#4", "C#4"), reparsedNotes.map { it.pitch_name })
        assertTrue(reparsedNotes.all { it.pitch_midi == 49 && it.alter == 1 })
        assertEquals(4, reparsedNotes.count { it.tie?.tie_group_id != null })
    }

    @Test
    fun transposingTiedNoteLeavesUntiedSamePitchNotesAlone() {
        val base = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val first = base.measures[0].voices[0].events.filter { !it.is_rest }[0]
        val second = base.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val tied = assertNotNull(ProofreadingEdits.addTie(base, first.note_id, second.note_id))

        val edited = assertNotNull(ProofreadingEdits.transposeNote(tied, first.note_id, 1))
        val notes = edited.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(listOf("C#4", "C#4", "C4", "C4"), notes.map { it.pitch_name })
        assertEquals(listOf(49, 49, 48, 48), notes.map { it.pitch_midi })
        assertEquals(2, notes.count { it.tie != null })
        assertTrue(
            ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR },
            "只改延音链不应影响同音高的非延音音：${ScoreSemantics.validate(edited)}",
        )
    }

    @Test
    fun transposingMalformedTieChainUnifiesEveryMember() {
        val base = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val first = base.measures[0].voices[0].events.filter { !it.is_rest }[0]
        val second = base.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val tied = assertNotNull(ProofreadingEdits.addTie(base, first.note_id, second.note_id))
        // 模拟识别/编辑留下的坏延音链：两端属于同一组但音高不同。
        val broken = tied.copy(
            score_revision = tied.score_revision + 1,
            measures = tied.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(
                            events = voice.events.map { e ->
                                if (e.note_id == second.note_id) {
                                    e.copy(
                                        pitch_midi = 50,
                                        pitch_name = "D4",
                                        step = PitchStep.D,
                                        alter = 0,
                                        octave = 4,
                                    )
                                } else {
                                    e
                                }
                            },
                        )
                    },
                )
            },
        )
        assertTrue(ScoreSemantics.validate(broken).any { it.code == IssueCodes.TIE_PITCH_MISMATCH })

        val repaired = assertNotNull(ProofreadingEdits.transposeNote(broken, first.note_id, 1))
        val notes = repaired.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(listOf("C#4", "C#4", "C4", "C4"), notes.map { it.pitch_name })
        assertTrue(
            ScoreSemantics.validate(repaired).none { it.code == IssueCodes.TIE_PITCH_MISMATCH },
            "整条延音链统一后应修复两端音高不一致：${ScoreSemantics.validate(repaired)}",
        )
    }

    @Test
    fun perNoteDurationEditRipplesFollowingEventsUpdatesMeasureAndStartTicks() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val measure = score.measures.first()
        val first = measure.voices.first().events.first { !it.is_rest }
        assertEquals(480L, first.duration_tick)

        // First note: quarter -> half. Everything later in the same voice moves one quarter.
        val edited = ProofreadingEdits.setNoteDuration(score, first.note_id, 960)
        assertNotNull(edited)
        val events = edited.measures.first().voices.first().events
        assertEquals(960L, events[0].duration_tick)
        assertEquals(960L, events[1].onset_tick)
        assertEquals(1440L, events[2].onset_tick)
        assertEquals(2400L, edited.measures.first().duration_ticks, "measure length follows content end")
        assertEquals(
            1,
            ScoreSemantics.validate(edited).count { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "5 quarters in 4/4 must be reported",
        )

        // A second measure shifts its start tick to the new end of measure 1.
        val second = measure.copy(
            measure_index = 1,
            number = "2",
            start_tick = measure.duration_ticks,
            voices = measure.voices.map { voice ->
                voice.copy(events = voice.events.map { it.copy(measure_index = 1) })
            },
        )
        val twoMeasures = edited.copy(measures = edited.measures + second)
        val withSecond = ProofreadingEdits.setNoteDuration(twoMeasures, first.note_id, 480)
        assertNotNull(withSecond)
        assertEquals(1920L, withSecond.measures[0].duration_ticks)
        assertEquals(1920L, withSecond.measures[1].start_tick)
        assertTrue(
            ScoreSemantics.validate(withSecond).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "shrinking the measure back to 4/4 clears the duration error",
        )

        // Saving writes forward/backup so re-import keeps the edited durations and onsets.
        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val again = reparsed.measures.first().voices.first().events
        assertEquals(listOf(0L, 960L, 1440L), again.map { it.onset_tick })
        assertEquals(listOf(960L, 480L, 960L), again.map { it.duration_tick })

        assertNull(ProofreadingEdits.setNoteDuration(score, first.note_id, 0))
        assertNull(ProofreadingEdits.setNoteDuration(score, first.note_id, -480))
        val graceScore = score.copy(
            measures = score.measures.map { m ->
                m.copy(voices = m.voices.map { v ->
                    v.copy(events = v.events.map { e ->
                        if (e.note_id == first.note_id) e.copy(is_grace = true, duration_tick = 0) else e
                    })
                })
            },
        )
        assertNull(ProofreadingEdits.setNoteDuration(graceScore, first.note_id, 240))
    }

    @Test
    fun chordMembersShareDurationWhenOneMemberIsEdited() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val chord = score.copy(
            measures = score.measures.map { m ->
                m.copy(voices = m.voices.map { v ->
                    val events = v.events.mapIndexed { index, e ->
                        if (index == 0 && !e.is_rest) e.copy(chord_id = e.note_id, pitch_midi = 48)
                        else if (index == 1 && !e.is_rest) e.copy(
                            onset_tick = 0,
                            chord_id = v.events.first { !it.is_rest }.note_id,
                            pitch_midi = 52,
                        )
                        else e
                    }
                    v.copy(events = events)
                })
            },
        )
        val first = chord.measures.first().voices.first().events.first { !it.is_rest }
        val second = chord.measures.first().voices.first().events.first { it.note_id != first.note_id && !it.is_rest }
        val edited = ProofreadingEdits.setNoteDuration(chord, first.note_id, 360)
        assertNotNull(edited)
        val members = edited.measures.first().voices.first().events
            .filter { it.note_id == first.note_id || it.note_id == second.note_id }
        assertEquals(2, members.size)
        assertTrue(members.all { it.duration_tick == 360L }, "both chord members must take the new duration")
    }

    @Test
    fun pitchEditRenormalizesAccidentalsInTheMeasure() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.first().voices.first().events
        val first = events.first { !it.is_rest }
        assertEquals(AccidentalDisplay.SHARP, first.accidental_display)
        assertEquals(AccidentalDisplay.NATURAL, events.first { it.note_id != first.note_id && !it.is_rest }.accidental_display)

        // C# down a semitone becomes C natural; the later courtesy natural is now redundant.
        val edited = ProofreadingEdits.transposeNote(score, first.note_id, -1)
        assertNotNull(edited)
        val after = edited.measures.first().voices.first().events
        val editedNote = after.first { it.note_id == first.note_id }
        assertEquals(48, editedNote.pitch_midi)
        assertEquals("C4", editedNote.pitch_name)
        assertNull(editedNote.accidental_display)
        val naturalAfter = after.first { it.note_id != first.note_id && !it.is_rest }
        assertNull(naturalAfter.accidental_display, "the now-redundant courtesy natural is removed")

        val resolution = ScoreSemantics.resolveAccidentals(edited)
        assertTrue(resolution.alterations.all { it.resolved_alter == 0 })
        assertTrue(
            resolution.issues.none {
                it.code == IssueCodes.ACCIDENTAL_REDUNDANT || it.code == IssueCodes.ACCIDENTAL_REQUIRED
            },
        )
        assertTrue(ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR })
    }

    @Test
    fun timeSignatureEditFixesNineEightMisreadWithoutTouchingNotes() {
        val score = MusicXmlScoreParser().parse(
            nineEightMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(2, score.measures.size)
        assertEquals(
            2,
            ScoreSemantics.validate(score).count { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "4/4 拍号与每小节 9 个八分音符不符，两个小节都应报错",
        )
        assertEquals(
            "4/4",
            ProofreadingEdits.effectiveTimeSignature(score, 0)?.let { "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            ProofreadingEdits.effectiveTimeSignature(score, 0),
            ProofreadingEdits.effectiveTimeSignature(score, 1),
            "后续小节继承第 1 小节的拍号",
        )

        val eventsBefore = score.measures.flatMap { it.voices }.flatMap { it.events }
        val edited = ProofreadingEdits.setTimeSignature(score, 0, 9, 8)
        assertNotNull(edited)
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertEquals(
            listOf(0 to "9/8"),
            edited.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            eventsBefore,
            edited.measures.flatMap { it.voices }.flatMap { it.events },
            "改拍号不改音符",
        )
        assertEquals(score.measures.map { it.start_tick }, edited.measures.map { it.start_tick })
        assertEquals(score.measures.map { it.duration_ticks }, edited.measures.map { it.duration_ticks })
        assertTrue(
            ScoreSemantics.validate(edited).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "改成 9/8 后小节长度匹配",
        )

        // 生效拍号已是目标值：不产生新修订号。
        assertEquals(edited, ProofreadingEdits.setTimeSignature(edited, 0, 9, 8))

        // 导出/再导入保留拍号，小节长度仍匹配。
        val xml = MusicXmlWriter.write(edited)
        assertTrue(xml.contains("<beats>9</beats>") && xml.contains("<beat-type>8</beat-type>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            listOf(0 to "9/8"),
            reparsed.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(2, reparsed.measures.size)
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
        )
    }

    @Test
    fun timeSignatureEditStartsAtChosenMeasureAndRejectsInvalidInput() {
        val score = MusicXmlScoreParser().parse(
            nineEightMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )

        // 只在第 2 小节改成 9/8：第 2 小节错误消失，第 1 小节仍报。
        val edited = ProofreadingEdits.setTimeSignature(score, 1, 9, 8)
        assertNotNull(edited)
        assertEquals(
            listOf(0 to "4/4", 1 to "9/8"),
            edited.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            listOf(0),
            ScoreSemantics.validate(edited)
                .filter { it.code == IssueCodes.MEASURE_DURATION_MISMATCH }
                .map { it.measure_index },
        )

        // 同一小节已有声明时替换而不是追加。
        val replaced = ProofreadingEdits.setTimeSignature(score, 0, 3, 4)
        assertNotNull(replaced)
        assertEquals(
            listOf(0 to "3/4"),
            replaced.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )

        val choices = ProofreadingEdits.timeSignatureChoices()
        assertTrue(choices.contains(ProofreadingEdits.TimeSignatureChoice(9, 8, "9/8")))
        assertEquals(choices.size, choices.distinctBy { it.beats to it.beatType }.size)

        assertNull(ProofreadingEdits.setTimeSignature(score, -1, 4, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 2, 4, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 0, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 33, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 4, 3))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 4, 64))
    }

    @Test
    fun customTimeSignatureAcceptsSevenSixteenAndKeepsNotes() {
        val score = MusicXmlScoreParser().parse(
            sevenSixteenthXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(
            1,
            ScoreSemantics.validate(score).count { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "第 2 小节的 7 个十六分音符被读成 4/4，应报一次小节时值错",
        )
        val beforeEvents = score.measures.flatMap { it.voices }.flatMap { it.events }
        val edited = ProofreadingEdits.setTimeSignature(score, 1, 7, 16)
        assertNotNull(edited)
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertEquals(
            listOf(0 to "4/4", 1 to "7/16"),
            edited.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            beforeEvents,
            edited.measures.flatMap { it.voices }.flatMap { it.events },
            "自定义拍号同样不改音符",
        )
        assertTrue(
            ScoreSemantics.validate(edited).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "第 2 小节改成 7/16 后 7 个十六分音符正好占满小节",
        )
        assertEquals(edited, ProofreadingEdits.setTimeSignature(edited, 1, 7, 16), "已是目标拍号不升修订号")

        val xml = MusicXmlWriter.write(edited)
        assertTrue(xml.contains("<beats>7</beats>") && xml.contains("<beat-type>16</beat-type>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            listOf(0 to "4/4", 1 to "7/16"),
            reparsed.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "自定义拍号导出再导入仍然匹配",
        )

        assertEquals(listOf(1, 2, 4, 8, 16, 32), ProofreadingEdits.timeSignatureDenominators())
        assertTrue(ProofreadingEdits.isValidTimeSignature(7, 16))
        assertTrue(ProofreadingEdits.isValidTimeSignature(3, 2))
        assertTrue(ProofreadingEdits.isValidTimeSignature(32, 1))
        assertFalse(ProofreadingEdits.isValidTimeSignature(0, 4))
        assertFalse(ProofreadingEdits.isValidTimeSignature(33, 4))
        assertFalse(ProofreadingEdits.isValidTimeSignature(4, 3))
        assertFalse(ProofreadingEdits.isValidTimeSignature(4, 64))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 7, 3))
    }

    @Test
    fun editHistoryUndoesRedoesAndNewEditClearsRedo() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val note = score.measures.flatMap { it.voices }.flatMap { it.events }.first { !it.is_rest }
        val edited = ProofreadingEdits.transposeNote(score, note.note_id, 1)
        assertNotNull(edited)
        var history = ProofreadingHistory()
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertNull(history.undo(edited))

        // 修改后入栈：撤销恢复旧谱，重做恢复新谱，两步都只动状态不动乐谱对象本身。
        history = history.record(score)
        assertTrue(history.canUndo)
        val undone = history.undo(edited)
        assertNotNull(undone)
        assertEquals(score, undone.second)
        val afterUndo = undone.first
        assertFalse(afterUndo.canUndo)
        assertTrue(afterUndo.canRedo)

        val redone = afterUndo.redo(score)
        assertNotNull(redone)
        assertEquals(edited, redone.second)
        assertTrue(redone.first.canUndo)
        assertFalse(redone.first.canRedo)

        // 从撤销后的状态再改一次（这里改拍号）应清空重做栈。
        val newer = ProofreadingEdits.setTimeSignature(score, 0, 3, 4)
        assertNotNull(newer)
        val afterNewEdit = afterUndo.record(score)
        assertFalse(afterNewEdit.canRedo)
        assertEquals(score, afterNewEdit.undo(newer)?.second)
        assertNull(afterNewEdit.redo(newer))
    }

    @Test
    fun editHistoryKeepsOnlyTheMostRecentUndoSteps() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        var history = ProofreadingHistory()
        for (revision in 1..(MAX_PROOFREADING_UNDO + 5)) {
            history = history.record(score.copy(score_revision = revision.toLong()))
        }
        assertEquals(MAX_PROOFREADING_UNDO, history.undoStack.size)
        assertEquals(6L, history.undoStack.first().score_revision)
        assertEquals((MAX_PROOFREADING_UNDO + 5).toLong(), history.undoStack.last().score_revision)
    }

    @Test
    fun unsavedChangesDependOnHavingASavedScoreId() {
        assertTrue(omrHasUnsavedChanges(savedScoreId = null))
        assertFalse(omrHasUnsavedChanges(savedScoreId = "mx-saved"))
    }

    @Test
    fun keySignatureEditRereadsKeyDerivedNotesAndKeepsExplicitAccidentals() {
        val score = MusicXmlScoreParser().parse(keyedFNotesXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val before = score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(8, before.size)
        val resolution = ScoreSemantics.resolveAccidentals(score).alterations.associateBy { it.note_id }
        val keyDerived = before.filter {
            it.step == PitchStep.F && resolution[it.note_id]?.source == AlterSource.KEY_SIGNATURE
        }
        val explicitSharps = before.filter { it.accidental_display == AccidentalDisplay.SHARP }
        val explicitNaturals = before.filter { it.accidental_display == AccidentalDisplay.NATURAL }
        assertEquals(2, keyDerived.size, "每小节一个由 C 大调决定的无记号 F")
        assertEquals(2, explicitSharps.size)
        assertEquals(2, explicitNaturals.size)
        assertTrue(explicitSharps.all { it.alter == 1 })
        assertTrue(explicitNaturals.all { it.alter == 0 })

        val edited = ProofreadingEdits.setKeySignature(score, 0, 1)
        assertNotNull(edited)
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertEquals(listOf(0 to 1), edited.key_signatures.map { it.measure_index to it.fifths })
        assertEquals(KeyMode.MAJOR, edited.key_signatures.single().mode)

        val after = edited.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
        for (old in keyDerived) {
            val new = after.getValue(old.note_id)
            assertEquals(1, new.alter, "C 大调的 F 在 G 大调里应读成 F♯")
            assertEquals(old.pitch_midi!! + 1, new.pitch_midi, "调号决定的音发声音高随新调号移动")
            assertEquals(PitchStep.F, new.step)
            assertEquals(old.octave, new.octave)
            assertEquals("F#${old.octave}", new.pitch_name)
            assertNull(new.accidental_display, "由新调号决定的音不需要再画升号")
        }
        for (old in explicitSharps) {
            val new = after.getValue(old.note_id)
            assertEquals(old.pitch_midi, new.pitch_midi, "显式升号的音保持原音高")
            assertEquals(1, new.alter)
            assertNull(new.accidental_display, "G 大调本来就有 F♯，显式升号变成多余记号应去掉")
        }
        for (old in explicitNaturals) {
            val new = after.getValue(old.note_id)
            assertEquals(old.pitch_midi, new.pitch_midi, "显式还原号的音保持原音高")
            assertEquals(0, new.alter)
            assertEquals(AccidentalDisplay.NATURAL, new.accidental_display)
        }
        assertTrue(
            ScoreSemantics.validate(edited).none {
                it.severity == IssueSeverity.ERROR ||
                    it.code == IssueCodes.ACCIDENTAL_REQUIRED ||
                    it.code == IssueCodes.ACCIDENTAL_REDUNDANT ||
                    it.code == IssueCodes.ACCIDENTAL_ALTER_MISMATCH
            },
            "改调号后临时记号应重新归一化：${ScoreSemantics.validate(edited)}",
        )

        val xml = MusicXmlWriter.write(edited)
        assertTrue(xml.contains("<fifths>1</fifths>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(edited.key_signatures, reparsed.key_signatures)
        val reparsedEvents = reparsed.measures
            .sortedBy { it.measure_index }
            .flatMap { it.voices.sortedBy { v -> v.voice_index } }
            .flatMap { it.events }
            .sortedWith(compareBy({ it.onset_tick }, { it.note_id }))
            .map { Triple(it.pitch_midi, it.alter, it.accidental_display) }
        val editedEvents = edited.measures
            .sortedBy { it.measure_index }
            .flatMap { it.voices.sortedBy { v -> v.voice_index } }
            .flatMap { it.events }
            .sortedWith(compareBy({ it.onset_tick }, { it.note_id }))
            .map { Triple(it.pitch_midi, it.alter, it.accidental_display) }
        assertEquals(editedEvents, reparsedEvents, "导出再导入保留改后的音高、拼写和临时记号")
    }

    @Test
    fun keySignatureEditStartsAtChosenMeasureAndStopsBeforeNextDeclaration() {
        val score = MusicXmlScoreParser().parse(keyRangesXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val fNotes = score.measures
            .sortedBy { it.measure_index }
            .flatMap { it.voices.flatMap { v -> v.events } }
            .filter { it.step == PitchStep.F }
            .sortedBy { it.measure_index }
        assertEquals(listOf(0, 1, 2), fNotes.map { it.measure_index })

        val edited = ProofreadingEdits.setKeySignature(score, 1, 1)
        assertNotNull(edited)
        assertEquals(
            listOf(0 to 0, 1 to 1, 2 to 0),
            edited.key_signatures.map { it.measure_index to it.fifths },
        )
        val editedF = edited.measures
            .sortedBy { it.measure_index }
            .flatMap { it.voices.flatMap { v -> v.events } }
            .filter { it.step == PitchStep.F }
            .sortedBy { it.measure_index }
        assertEquals(listOf(0, 1, 0), editedF.map { it.alter })
        assertEquals(fNotes[0].pitch_midi, editedF[0].pitch_midi, "目标小节之前不变")
        assertEquals(fNotes[1].pitch_midi!! + 1, editedF[1].pitch_midi, "目标小节内按 G 大调变 F♯")
        assertEquals(fNotes[2].pitch_midi, editedF[2].pitch_midi, "下一个调号声明之后回到 C 大调")
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(edited, 1)?.fifths)
        assertEquals(0, ProofreadingEdits.effectiveKeySignature(edited, 2)?.fifths)

        // 生效调号已经是目标值时不产生新修订号。
        assertEquals(score, ProofreadingEdits.setKeySignature(score, 0, 0))
        assertEquals(score, ProofreadingEdits.setKeySignature(score, 2, 0))
        assertNull(ProofreadingEdits.setKeySignature(score, -1, 1))
        assertNull(ProofreadingEdits.setKeySignature(score, 3, 1))
        assertNull(ProofreadingEdits.setKeySignature(score, 0, 8))
        assertNull(ProofreadingEdits.setKeySignature(score, 0, -8))
    }

    @Test
    fun keySignatureEditMovesTiedChainTogether() {
        val score = MusicXmlScoreParser().parse(keyTieXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val before = score.measures
            .sortedBy { it.measure_index }
            .flatMap { it.voices.flatMap { v -> v.events } }
            .filter { !it.is_rest }
            .sortedBy { it.measure_index }
        assertEquals(2, before.size)
        assertNotNull(before[0].tie)
        assertNotNull(before[1].tie)
        val sources = ScoreSemantics.resolveAccidentals(score).alterations.associateBy { it.note_id }
        assertEquals(AlterSource.KEY_SIGNATURE, sources[before[0].note_id]?.source)
        assertEquals(AlterSource.TIE_CARRIED, sources[before[1].note_id]?.source)

        val edited = ProofreadingEdits.setKeySignature(score, 0, 1)
        assertNotNull(edited)
        val after = edited.measures
            .sortedBy { it.measure_index }
            .flatMap { it.voices.flatMap { v -> v.events } }
            .filter { !it.is_rest }
            .sortedBy { it.measure_index }
        assertEquals(2, after.size)
        assertEquals(listOf(1, 1), after.map { it.alter }, "链首与跨小节延音终点都要按新调号移动")
        assertEquals(before[0].pitch_midi!! + 1, after[0].pitch_midi)
        assertEquals(before[1].pitch_midi!! + 1, after[1].pitch_midi)
        assertEquals(before[0].tie?.tie_group_id, after[0].tie?.tie_group_id)
        assertEquals(before[1].tie?.tie_group_id, after[1].tie?.tie_group_id)
        assertTrue(
            ScoreSemantics.validate(edited).none {
                it.severity == IssueSeverity.ERROR ||
                    it.code == IssueCodes.ACCIDENTAL_REQUIRED ||
                    it.code == IssueCodes.ACCIDENTAL_REDUNDANT
            },
            "延音链整体移动后应仍通过乐理校验：${ScoreSemantics.validate(edited)}",
        )
    }

    @Test
    fun keySignatureEditPreservesModeAndRejectsInvalidInput() {
        val score = MusicXmlScoreParser().parse(minorRestsXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(KeyMode.MINOR, ProofreadingEdits.effectiveKeySignature(score, 0)?.mode)
        assertEquals("d 小调", ProofreadingEdits.effectiveKeySignature(score, 0)?.let {
            ProofreadingEdits.keySignatureLabel(it.fifths, it.mode)
        })
        assertEquals("b 小调", ProofreadingEdits.keySignatureLabel(2, KeyMode.MINOR))
        assertEquals("G 大调", ProofreadingEdits.keySignatureLabel(1, KeyMode.MAJOR))

        val edited = ProofreadingEdits.setKeySignature(score, 0, 2)
        assertNotNull(edited)
        assertEquals(listOf(0 to 2), edited.key_signatures.map { it.measure_index to it.fifths })
        assertEquals(KeyMode.MINOR, edited.key_signatures.single().mode, "只改五度圈位置，保留原大/小调模式")
        assertEquals(score, ProofreadingEdits.setKeySignature(score, 0, -1))
        assertNull(ProofreadingEdits.setKeySignature(score, -1, 2))
        assertNull(ProofreadingEdits.setKeySignature(score, 2, 2))
        assertNull(ProofreadingEdits.setKeySignature(score, 0, 8))
        assertNull(ProofreadingEdits.setKeySignature(score, 0, -8))

        val choices = ProofreadingEdits.keySignatureChoices()
        assertEquals(15, choices.size)
        assertEquals((-7..7).toList(), choices.map { it.fifths }.sorted())
        assertEquals(choices.size, choices.distinctBy { it.fifths }.size)
        assertTrue(choices.any { it.fifths == 7 && it.label == "C♯/A♯m" })
        assertTrue(choices.any { it.fifths == -7 && it.label == "C♭/A♭m" })
    }

    @Test
    fun keySignatureModeEditChangesOnlyModeAndPreservesNotes() {
        val score = MusicXmlScoreParser().parse(minorRestsXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(-1, ProofreadingEdits.effectiveKeySignature(score, 0)?.fifths)
        assertEquals(KeyMode.MINOR, ProofreadingEdits.effectiveKeySignature(score, 0)?.mode)
        val beforeEvents = score.measures.flatMap { it.voices }.flatMap { it.events }
        val beforeIssues = ScoreSemantics.validate(score)

        // 已是目标模式：不产生新修订号。
        assertEquals(score, ProofreadingEdits.setKeySignatureMode(score, 0, KeyMode.MINOR))
        assertEquals(score, ProofreadingEdits.setKeySignatureMode(score, 1, KeyMode.MINOR))

        val edited = ProofreadingEdits.setKeySignatureMode(score, 0, KeyMode.MAJOR)
        assertNotNull(edited)
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertEquals(
            listOf(Triple(0, -1, KeyMode.MAJOR)),
            edited.key_signatures.map { Triple(it.measure_index, it.fifths, it.mode) },
            "只改调式，五度圈位置不变；该小节原有的调号声明被替换而不是追加",
        )
        assertEquals(
            beforeEvents,
            edited.measures.flatMap { it.voices }.flatMap { it.events },
            "改调式不改任何音符",
        )
        assertEquals(
            beforeIssues,
            ScoreSemantics.validate(edited),
            "调式不参与音高/临时记号校验，问题列表应完全一致",
        )
        val xml = MusicXmlWriter.write(edited)
        assertTrue(xml.contains("<mode>major</mode>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(edited.key_signatures, reparsed.key_signatures)

        // 目标小节没有声明时按当前生效调号的五度圈位置插入；后续声明不变。
        val ranges = MusicXmlScoreParser().parse(keyRangesXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val inserted = ProofreadingEdits.setKeySignatureMode(ranges, 1, KeyMode.MINOR)
        assertNotNull(inserted)
        assertEquals(
            listOf(
                Triple(0, 0, KeyMode.MAJOR),
                Triple(1, 0, KeyMode.MINOR),
                Triple(2, 0, KeyMode.MAJOR),
            ),
            inserted.key_signatures.map { Triple(it.measure_index, it.fifths, it.mode) },
        )
        assertEquals(KeyMode.MINOR, ProofreadingEdits.effectiveKeySignature(inserted, 1)?.mode)
        assertEquals(KeyMode.MAJOR, ProofreadingEdits.effectiveKeySignature(inserted, 2)?.mode)
        assertEquals(
            ranges.measures.flatMap { it.voices }.flatMap { it.events },
            inserted.measures.flatMap { it.voices }.flatMap { it.events },
        )

        // 完全没有调号声明：默认大调时 no-op，改成小调时插入 C 小调声明。
        val plain = MusicXmlScoreParser().parse(
            chromaticPairXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertTrue(plain.key_signatures.isEmpty())
        assertEquals(plain, ProofreadingEdits.setKeySignatureMode(plain, 0, KeyMode.MAJOR))
        val plainMinor = ProofreadingEdits.setKeySignatureMode(plain, 0, KeyMode.MINOR)
        assertNotNull(plainMinor)
        assertEquals(
            listOf(Triple(0, 0, KeyMode.MINOR)),
            plainMinor.key_signatures.map { Triple(it.measure_index, it.fifths, it.mode) },
        )
        assertEquals(
            plain.measures.flatMap { it.voices }.flatMap { it.events },
            plainMinor.measures.flatMap { it.voices }.flatMap { it.events },
        )

        assertNull(ProofreadingEdits.setKeySignatureMode(score, -1, KeyMode.MAJOR))
        assertNull(ProofreadingEdits.setKeySignatureMode(score, 2, KeyMode.MAJOR))
    }

    @Test
    fun deleteNoteShrinksMeasureAndShiftsLaterStarts() {
        val score = MusicXmlScoreParser().parse(deleteShrinkXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(1920L, score.measures[0].duration_ticks)
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }

        val edited = ProofreadingEdits.deleteNote(score, e4.note_id)
        assertNotNull(edited)
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertEquals(
            listOf("C4", "D4"),
            edited.measures[0].voices[0].events.map { it.pitch_name },
        )
        assertEquals(960L, edited.measures[0].duration_ticks, "删掉末尾二分音符后小节长度跟内容一起缩短")
        assertEquals(960L, edited.measures[1].start_tick, "后续小节 start_tick 顺延")

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(
            listOf("C4", "D4"),
            reparsed.measures[0].voices[0].events.map { it.pitch_name },
        )
        assertEquals(960L, reparsed.measures[0].duration_ticks)
        assertEquals(960L, reparsed.measures[1].start_tick)

        assertNull(ProofreadingEdits.deleteNote(score, "no-such-note"))
    }

    @Test
    fun deleteNoteReanchorsRemainingChordMembers() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val head = score.measures[0].voices[0].events.first { it.chord_id != null && it.note_id == it.chord_id }
        assertEquals("C4", head.pitch_name)

        val edited = ProofreadingEdits.deleteNote(score, head.note_id)
        assertNotNull(edited)
        val chord = edited.measures[0].voices[0].events.filter { it.onset_tick == 0L }
        assertEquals(listOf("E4", "G4"), chord.map { it.pitch_name })
        assertTrue(chord.all { it.chord_id != null }, "余下和弦成员仍共享和弦标识")
        assertEquals(1, chord.map { it.chord_id }.distinct().size)
        assertTrue(chord.any { it.note_id == it.chord_id }, "新和弦头必须是现存成员之一")

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedChord = reparsed.measures[0].voices[0].events.filter { it.onset_tick == 0L }
        assertEquals(2, reparsedChord.size)
        assertEquals(setOf("E4", "G4"), reparsedChord.map { it.pitch_name }.toSet())
        assertEquals(1, reparsedChord.map { it.chord_id }.distinct().size)
        assertTrue(reparsedChord.all { it.chord_id != null })

        val newHead = chord.first { it.note_id == it.chord_id }
        val afterSecond = ProofreadingEdits.deleteNote(edited, newHead.note_id)
        assertNotNull(afterSecond)
        val last = afterSecond.measures[0].voices[0].events.first { it.onset_tick == 0L }
        assertEquals("G4", last.pitch_name)
        assertNull(last.chord_id, "只剩一个音时不再带和弦标识")
    }

    @Test
    fun deleteNoteClearsTieChainAndSlurReferences() {
        val tieScore = MusicXmlScoreParser().parse(keyTieXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val tieStart = tieScore.measures[0].voices[0].events.first { it.tie?.is_tie_start == true }
        val afterTieDelete = ProofreadingEdits.deleteNote(tieScore, tieStart.note_id)
        assertNotNull(afterTieDelete)
        val remainingTied = afterTieDelete.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(1, remainingTied.size)
        assertNull(remainingTied.single().tie, "删掉延音链一端后另一端不能悬挂")
        assertTrue(
            ScoreSemantics.validate(afterTieDelete).none { it.code.startsWith("TIE_") },
            "不应留下延音线错误：${ScoreSemantics.validate(afterTieDelete)}",
        )

        val slurScore = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertTrue(slurScore.slurs.isNotEmpty())
        val slurStart = slurScore.measures[0].voices[0].events.first { it.slur_ids.isNotEmpty() }
        val afterSlurDelete = ProofreadingEdits.deleteNote(slurScore, slurStart.note_id)
        assertNotNull(afterSlurDelete)
        assertTrue(afterSlurDelete.slurs.isEmpty(), "引用被删音的连音线整条移除")
        assertTrue(
            afterSlurDelete.measures
                .flatMap { it.voices }
                .flatMap { it.events }
                .none { it.slur_ids.isNotEmpty() },
            "其他事件不得继续引用被删的连音线",
        )
        assertTrue(
            ScoreSemantics.validate(afterSlurDelete).none { it.code.startsWith("SLUR_") },
            "不应留下连音线错误：${ScoreSemantics.validate(afterSlurDelete)}",
        )
    }

    @Test
    fun replaceNoteWithRestPreservesTimingAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(deleteShrinkXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }
        assertNull(ProofreadingEdits.replaceNoteWithRestBlockReason(score, e4.note_id))

        val edited = assertNotNull(ProofreadingEdits.replaceNoteWithRest(score, e4.note_id))
        assertEquals(score.score_revision + 1, edited.score_revision)
        val rest = edited.measures[0].voices[0].events.single { it.note_id == e4.note_id }
        assertTrue(rest.is_rest, "同一 note_id 的事件应原位变成休止符")
        assertNull(rest.pitch_midi)
        assertNull(rest.pitch_name)
        assertNull(rest.step)
        assertNull(rest.alter)
        assertNull(rest.octave)
        assertNull(rest.accidental_display)
        assertEquals(e4.onset_tick, rest.onset_tick, "onset 不随换休止改变")
        assertEquals(e4.duration_tick, rest.duration_tick, "时值不随换休止改变")
        assertEquals(e4.voice_index, rest.voice_index)
        assertEquals(e4.staff_index, rest.staff_index)
        assertEquals(3, edited.measures[0].voices[0].events.size, "换成休止符后事件数不变")
        assertEquals(1920L, edited.measures[0].duration_ticks, "时值保留时小节长度不变")
        assertEquals(score.measures[1].start_tick, edited.measures[1].start_tick, "后续小节起点不变")
        assertTrue(
            ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR },
            "音换休止不应引入乐理错误：${ScoreSemantics.validate(edited)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedRest = reparsed.measures[0].voices[0].events.single { it.note_id == e4.note_id }
        assertTrue(reparsedRest.is_rest)
        assertNull(reparsedRest.pitch_midi)
        assertEquals(e4.onset_tick, reparsedRest.onset_tick)
        assertEquals(e4.duration_tick, reparsedRest.duration_tick)

        assertNotNull(
            ProofreadingEdits.replaceNoteWithRestBlockReason(edited, e4.note_id),
            "休止符不能再换成休止符",
        )
        assertNull(ProofreadingEdits.replaceNoteWithRest(edited, e4.note_id))
        assertNull(ProofreadingEdits.replaceNoteWithRest(score, "no-such-note"))
    }

    @Test
    fun replaceNoteWithRestCollapsesWholeChord() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val middle = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }
        assertNotNull(middle.chord_id)

        val edited = assertNotNull(ProofreadingEdits.replaceNoteWithRest(score, middle.note_id))
        val events = edited.measures[0].voices[0].events
        assertEquals(3, events.size, "C4/E4/G4 三个和弦成员换成一条休止符，加 D4 与末尾休止")
        assertEquals(listOf("n1-0-2", "n1-0-4", "n1-0-5"), events.map { it.note_id })
        val chordRest = events.first()
        assertTrue(chordRest.is_rest)
        assertEquals(middle.note_id, chordRest.note_id, "和弦整组换休止时保留所选音的 id")
        assertNull(chordRest.chord_id, "休止符不带和弦标识")
        assertEquals(0L, chordRest.onset_tick)
        assertEquals(480L, chordRest.duration_tick)
        assertEquals(listOf("D4"), events.filter { !it.is_rest }.map { it.pitch_name })
        assertEquals(1920L, edited.measures[0].duration_ticks)
        assertTrue(
            ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR },
            "整组和弦换休止不应引入乐理错误：${ScoreSemantics.validate(edited)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(3, reparsedEvents.size)
        assertTrue(reparsedEvents.first().is_rest)
        assertTrue(reparsedEvents.none { it.chord_id != null }, "整组和弦换休止后导出不应残留和弦")
        assertEquals(listOf("D4"), reparsedEvents.filter { !it.is_rest }.map { it.pitch_name })
    }

    @Test
    fun replaceNoteWithRestClearsTieChainAndSlurReferences() {
        val tieScore = MusicXmlScoreParser().parse(keyTieXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val tieStart = tieScore.measures[0].voices[0].events.first { it.tie?.is_tie_start == true }
        val afterTie = assertNotNull(ProofreadingEdits.replaceNoteWithRest(tieScore, tieStart.note_id))
        assertTrue(
            afterTie.measures[0].voices[0].events.first { it.note_id == tieStart.note_id }.is_rest,
        )
        val remainingTied = afterTie.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(1, remainingTied.size)
        assertNull(remainingTied.single().tie, "换成休止符后延音链另一端不能悬挂")
        assertTrue(
            ScoreSemantics.validate(afterTie).none { it.code.startsWith("TIE_") },
            "不应留下延音线错误：${ScoreSemantics.validate(afterTie)}",
        )

        val slurScore = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertTrue(slurScore.slurs.isNotEmpty())
        val slurStart = slurScore.measures[0].voices[0].events.first { it.slur_ids.isNotEmpty() }
        val afterSlur = assertNotNull(ProofreadingEdits.replaceNoteWithRest(slurScore, slurStart.note_id))
        assertTrue(
            afterSlur.measures[0].voices[0].events.first { it.note_id == slurStart.note_id }.is_rest,
        )
        assertTrue(afterSlur.slurs.isEmpty(), "引用被换音的连音线整条移除")
        assertTrue(
            afterSlur.measures
                .flatMap { it.voices }
                .flatMap { it.events }
                .none { it.slur_ids.isNotEmpty() },
            "其他事件不得继续引用被移除的连音线",
        )
        assertTrue(
            ScoreSemantics.validate(afterSlur).none { it.code.startsWith("SLUR_") },
            "不应留下连音线错误：${ScoreSemantics.validate(afterSlur)}",
        )
    }

    @Test
    fun insertNoteAfterShiftsLaterEventsAndRoundTripsNewId() {
        val score = MusicXmlScoreParser().parse(deleteShrinkXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }

        val inserted = assertNotNull(ProofreadingEdits.insertNote(score, d4.note_id, before = false))
        assertEquals(score.score_revision + 1, inserted.score.score_revision)
        assertEquals("n1-0-4", inserted.noteId)
        val events = inserted.score.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 960L, 1440L), events.map { it.onset_tick })
        assertEquals(listOf("C4", "D4", "D4", "E4"), events.map { it.pitch_name })
        val newNote = events.first { it.note_id == inserted.noteId }
        assertEquals("D4", newNote.pitch_name)
        assertNull(newNote.chord_id)
        assertNull(newNote.tie)
        assertTrue(newNote.slur_ids.isEmpty())
        assertEquals(2400L, inserted.score.measures[0].duration_ticks, "插入一个四分音符后小节变长")
        assertEquals(2400L, inserted.score.measures[1].start_tick, "后续小节 start_tick 顺延")

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 960L, 1440L), reparsedEvents.map { it.onset_tick })
        assertEquals(listOf("C4", "D4", "D4", "E4"), reparsedEvents.map { it.pitch_name })
        assertTrue(reparsedEvents.any { it.note_id == inserted.noteId }, "新音导出再导入应保持 note_id")
        assertEquals(2400L, reparsed.measures[1].start_tick)
    }

    @Test
    fun insertNoteBeforeAnchorAndAddsNeededSharp() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val anchor = score.measures[0].voices[0].events.first { it.alter == 1 }

        val inserted = assertNotNull(ProofreadingEdits.insertNote(score, anchor.note_id, before = true))
        val events = inserted.score.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 960L, 1440L), events.map { it.onset_tick })
        assertEquals(listOf("C#4", "C#4", "C4", null), events.map { it.pitch_name })
        val newNote = events.first { it.note_id == inserted.noteId }
        assertEquals(AccidentalDisplay.SHARP, newNote.accidental_display, "新音前面没有同音临时记号时需补升号")
        assertNull(newNote.tie)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 960L, 1440L), reparsedEvents.map { it.onset_tick })
        assertEquals(listOf("C#4", "C#4", "C4", null), reparsedEvents.map { it.pitch_name })
        assertEquals(2400L, reparsed.measures[0].duration_ticks)
    }

    @Test
    fun insertNoteAfterChordHeadKeepsChordIntactAndAddsStandaloneNote() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val head = score.measures[0].voices[0].events.first { it.chord_id != null && it.chord_id == it.note_id }

        val inserted = assertNotNull(ProofreadingEdits.insertNote(score, head.note_id, before = false))
        val events = inserted.score.measures[0].voices[0].events
        val chord = events.filter { it.chord_id != null }
        assertEquals(3, chord.size, "所选和弦头之后的插入不应拆散和弦")
        assertEquals(setOf("C4", "E4", "G4"), chord.map { it.pitch_name }.toSet())
        assertEquals(1, chord.map { it.chord_id }.distinct().size, "原和弦成员仍共享一个和弦标识")
        val newNote = events.first { it.note_id == inserted.noteId }
        assertEquals("C4", newNote.pitch_name)
        assertEquals(480L, newNote.onset_tick)
        assertNull(newNote.chord_id)
        val d4 = events.first { it.pitch_name == "D4" }
        assertEquals(960L, d4.onset_tick, "原和弦后的 D4 顺延")
        assertEquals(2400L, inserted.score.measures[0].duration_ticks)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedChord = reparsed.measures[0].voices[0].events.filter { it.chord_id != null }
        assertEquals(3, reparsedChord.size)
        assertEquals(setOf("C4", "E4", "G4"), reparsedChord.map { it.pitch_name }.toSet())
        assertTrue(reparsed.measures[0].voices[0].events.any { it.note_id == inserted.noteId })
        assertTrue(reparsed.measures[0].voices[0].events.any { it.pitch_name == "C4" && it.onset_tick == 480L && it.chord_id == null })
    }

    @Test
    fun insertNoteRejectsRestGraceUnknownAndZeroDuration() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val rest = score.measures[0].voices[0].events.first { it.is_rest }
        assertNull(ProofreadingEdits.insertNote(score, rest.note_id, before = true), "休止符不能作锚点")
        assertNull(ProofreadingEdits.insertNote(score, "no-such-note", before = false))

        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }
        fun editTarget(copy: com.guitarscore.contract.Event): com.guitarscore.contract.Score = score.copy(
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { if (it.note_id == d4.note_id) copy else it })
                    },
                )
            },
        )
        assertNull(
            ProofreadingEdits.insertNote(editTarget(d4.copy(is_grace = true, duration_tick = 0)), d4.note_id, before = true),
            "装饰音不能作锚点",
        )
        assertNull(
            ProofreadingEdits.insertNote(editTarget(d4.copy(duration_tick = 0)), d4.note_id, before = false),
            "零时值不能插入",
        )
    }

    @Test
    fun insertSimultaneousNoteKeepsTimingAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(deleteShrinkXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }

        val inserted = assertNotNull(ProofreadingEdits.insertSimultaneousNote(score, d4.note_id))
        assertEquals(score.score_revision + 1, inserted.score.score_revision)
        val events = inserted.score.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 480L, 960L), events.map { it.onset_tick })
        val newNote = events.first { it.note_id == inserted.noteId }
        assertEquals(d4.onset_tick, newNote.onset_tick, "同奏音与锚点同时刻")
        assertEquals(d4.duration_tick, newNote.duration_tick, "同奏音复制锚点时值")
        assertEquals(d4.pitch_name, newNote.pitch_name)
        assertNull(newNote.chord_id)
        assertNull(newNote.tie)
        assertTrue(newNote.slur_ids.isEmpty())
        assertEquals(1920L, inserted.score.measures[0].duration_ticks, "同奏音不改变小节长度")
        assertEquals(1920L, inserted.score.measures[1].start_tick, "后续小节 start_tick 不变")
        assertEquals(
            listOf(0L, 480L, 960L),
            score.measures[0].voices[0].events.map { it.onset_tick },
            "原事件不发生顺延",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(4, reparsedEvents.size)
        val reparsedNew = reparsedEvents.firstOrNull { it.note_id == inserted.noteId }
        assertNotNull(reparsedNew, "同奏音导出再导入应保持 note_id")
        assertEquals(480L, reparsedNew.onset_tick)
        assertEquals(480L, reparsedNew.duration_tick)
        assertEquals("D4", reparsedNew.pitch_name)
        assertNull(reparsedNew.chord_id)
        assertEquals(1920L, reparsed.measures[0].duration_ticks)
        assertEquals(1920L, reparsed.measures[1].start_tick)
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.severity == IssueSeverity.ERROR },
            "同奏音导出往返后不应产生错误：${ScoreSemantics.validate(reparsed)}",
        )
    }

    @Test
    fun insertSimultaneousNoteIntoExistingChordKeepsOriginalMembersAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val head = score.measures[0].voices[0].events.first { it.chord_id != null && it.chord_id == it.note_id }

        val inserted = assertNotNull(ProofreadingEdits.insertSimultaneousNote(score, head.note_id))
        val events = inserted.score.measures[0].voices[0].events
        val chord = events.filter { it.chord_id != null }
        assertEquals(3, chord.size, "新音不应拆散或扩写原和弦")
        assertEquals(setOf("C4", "E4", "G4"), chord.map { it.pitch_name }.toSet())
        assertEquals(1, chord.map { it.chord_id }.distinct().size)
        val newNote = events.first { it.note_id == inserted.noteId }
        assertEquals(0L, newNote.onset_tick)
        assertEquals(480L, newNote.duration_tick)
        assertEquals("C4", newNote.pitch_name)
        assertNull(newNote.chord_id, "新音是独立事件，不改动原和弦")

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(3, reparsedEvents.count { it.chord_id != null })
        val reparsedNew = reparsedEvents.firstOrNull { it.note_id == inserted.noteId }
        assertNotNull(reparsedNew, "同奏音导出再导入应保持 note_id")
        assertEquals(0L, reparsedNew.onset_tick)
        assertEquals(480L, reparsedNew.duration_tick)
        assertEquals("C4", reparsedNew.pitch_name)
        assertNull(reparsedNew.chord_id)
        assertEquals(
            setOf("C4", "E4", "G4"),
            reparsedEvents.filter { it.chord_id != null }.map { it.pitch_name }.toSet(),
        )
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.severity == IssueSeverity.ERROR },
            "同奏音写入已有和弦后导出往返不应产生错误：${ScoreSemantics.validate(reparsed)}",
        )
    }

    @Test
    fun insertSimultaneousNoteRejectsRestGraceUnknownAndZeroDuration() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val rest = score.measures[0].voices[0].events.first { it.is_rest }
        assertNull(ProofreadingEdits.insertSimultaneousNote(score, rest.note_id), "休止符不能作锚点")
        assertNull(ProofreadingEdits.insertSimultaneousNote(score, "no-such-note"))

        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }
        fun editTarget(copy: com.guitarscore.contract.Event): com.guitarscore.contract.Score = score.copy(
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { if (it.note_id == d4.note_id) copy else it })
                    },
                )
            },
        )
        assertNull(
            ProofreadingEdits.insertSimultaneousNote(
                editTarget(d4.copy(is_grace = true, duration_tick = 0)),
                d4.note_id,
            ),
            "装饰音不能作锚点",
        )
        assertNull(
            ProofreadingEdits.insertSimultaneousNote(editTarget(d4.copy(duration_tick = 0)), d4.note_id),
            "零时值不能作锚点",
        )
        assertNull(
            ProofreadingEdits.insertSimultaneousNote(editTarget(d4.copy(pitch_midi = null)), d4.note_id),
            "无音高不能作锚点",
        )
    }

    @Test
    fun insertRestAfterNoteExtendsMeasureAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(deleteShrinkXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }

        val inserted = assertNotNull(ProofreadingEdits.insertRest(score, e4.note_id, before = false))
        assertEquals(score.score_revision + 1, inserted.score.score_revision)
        val events = inserted.score.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 960L, 1920L), events.map { it.onset_tick })
        val rest = events.first { it.note_id == inserted.noteId }
        assertTrue(rest.is_rest, "插入的新事件应是休止符")
        assertEquals(960L, rest.duration_tick, "新休止符复制锚点时值")
        assertNull(rest.pitch_midi)
        assertNull(rest.chord_id)
        assertNull(rest.tie)
        assertTrue(rest.slur_ids.isEmpty())
        assertEquals(2880L, inserted.score.measures[0].duration_ticks, "插入休止符后小节变长")
        assertEquals(2880L, inserted.score.measures[1].start_tick, "后续小节 start_tick 顺延")

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(listOf(0L, 480L, 960L, 1920L), reparsedEvents.map { it.onset_tick })
        assertTrue(
            reparsedEvents.any { it.note_id == inserted.noteId && it.is_rest && it.duration_tick == 960L },
            "新休止符导出再导入应保持 note_id、休止符身份与时值",
        )
        assertEquals(2880L, reparsed.measures[1].start_tick)
    }

    @Test
    fun insertRestBeforeExistingRestShiftsItAndKeepsOtherVoicesAlone() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val oldRest = score.measures[0].voices[0].events.first { it.is_rest }

        val inserted = assertNotNull(ProofreadingEdits.insertRest(score, oldRest.note_id, before = true))
        val events = inserted.score.measures[0].voices[0].events
        val newRest = events.first { it.note_id == inserted.noteId }
        assertTrue(newRest.is_rest)
        assertEquals(oldRest.onset_tick, newRest.onset_tick, "前插休止落在原休止的位置")
        assertEquals(oldRest.duration_tick, newRest.duration_tick)
        val shiftedRest = events.first { it.note_id == oldRest.note_id }
        assertEquals(oldRest.onset_tick + oldRest.duration_tick, shiftedRest.onset_tick, "原休止顺延一个时值")
        assertEquals(2880L, inserted.score.measures[0].duration_ticks)
        assertEquals(listOf("n1-0-1", "n1-0-2", "n1-0-3", "n1-0-4", "n1-0-5", "n1-0-6"), events.map { it.note_id }.sorted())

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertTrue(reparsedEvents.any { it.note_id == inserted.noteId && it.is_rest })
        assertTrue(reparsedEvents.any { it.note_id == oldRest.note_id && it.is_rest && it.onset_tick == oldRest.onset_tick + oldRest.duration_tick })
    }

    @Test
    fun insertRestBeforeChordHeadShiftsWholeChordAndDoesNotSplitIt() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val head = score.measures[0].voices[0].events.first { it.chord_id != null && it.chord_id == it.note_id }

        val inserted = assertNotNull(ProofreadingEdits.insertRest(score, head.note_id, before = true))
        val events = inserted.score.measures[0].voices[0].events
        val chord = events.filter { it.chord_id != null }
        assertEquals(3, chord.size, "前插休止不应拆散和弦")
        assertEquals(1, chord.map { it.chord_id }.distinct().size, "原和弦成员仍共享一个和弦标识")
        assertEquals(listOf(480L, 480L, 480L), chord.map { it.onset_tick }, "整个和弦一起顺延")
        val newRest = events.first { it.note_id == inserted.noteId }
        assertEquals(0L, newRest.onset_tick)
        assertTrue(newRest.is_rest)
        assertNull(newRest.chord_id)
        assertEquals(2400L, inserted.score.measures[0].duration_ticks)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedChord = reparsed.measures[0].voices[0].events.filter { it.chord_id != null }
        assertEquals(3, reparsedChord.size)
        assertTrue(reparsed.measures[0].voices[0].events.any { it.note_id == inserted.noteId && it.is_rest && it.onset_tick == 0L })
    }

    @Test
    fun insertRestCopiesDottedDuration() {
        val score = MusicXmlScoreParser().parse(dottedNoteXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val dotted = score.measures[0].voices[0].events.first { it.dots == 1 }

        val inserted = assertNotNull(ProofreadingEdits.insertRest(score, dotted.note_id, before = false))
        val events = inserted.score.measures[0].voices[0].events
        val newRest = events.first { it.note_id == inserted.noteId }
        assertTrue(newRest.is_rest)
        assertEquals(dotted.duration_tick, newRest.duration_tick, "新休止符复制附点时值")
        assertEquals(1, newRest.dots, "新休止符复制附点个数")
        assertEquals(dotted.onset_tick + dotted.duration_tick, newRest.onset_tick)
        assertEquals(2640L, inserted.score.measures[0].duration_ticks)
        assertEquals(2640L, inserted.score.measures[1].start_tick)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertTrue(
            reparsed.measures[0].voices[0].events.any {
                it.note_id == inserted.noteId && it.is_rest && it.dots == 1 && it.duration_tick == dotted.duration_tick
            },
            "带附点的新休止符导出再导入应保持附点",
        )
    }

    @Test
    fun insertRestRejectsGraceZeroDurationAndUnknownId() {
        val score = MusicXmlScoreParser().parse(deleteChordXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertNull(ProofreadingEdits.insertRest(score, "no-such-note", before = true))
        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }
        fun editTarget(copy: com.guitarscore.contract.Event): com.guitarscore.contract.Score = score.copy(
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { if (it.note_id == d4.note_id) copy else it })
                    },
                )
            },
        )
        assertNull(
            ProofreadingEdits.insertRest(editTarget(d4.copy(is_grace = true, duration_tick = 0)), d4.note_id, before = true),
            "装饰音不能作插入锚点",
        )
        assertNull(
            ProofreadingEdits.insertRest(editTarget(d4.copy(duration_tick = 0)), d4.note_id, before = false),
            "零时值事件不能作插入锚点",
        )
    }

    @Test
    fun addSlurLinksTwoDifferentNotesAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val from = score.measures[0].voices[0].events.first { it.note_id == "n1-0-1" }
        val to = score.measures[0].voices[0].events.first { it.note_id == "n1-0-2" }
        assertTrue(score.slurs.isEmpty())

        val edited = assertNotNull(ProofreadingEdits.addSlur(score, from.note_id, to.note_id))
        assertEquals(score.score_revision + 1, edited.score_revision)
        val slur = edited.slurs.single()
        assertEquals(from.note_id, slur.from_note_id)
        assertEquals(to.note_id, slur.to_note_id)
        assertEquals(SlurKind.LEGATO, slur.kind)
        val editedEvents = edited.measures[0].voices[0].events
        assertEquals(listOf(slur.slur_id), editedEvents.first { it.note_id == from.note_id }.slur_ids)
        assertEquals(listOf(slur.slur_id), editedEvents.first { it.note_id == to.note_id }.slur_ids)
        assertTrue(
            editedEvents.first { it.note_id != from.note_id && it.note_id != to.note_id }
                .slur_ids.isEmpty(),
        )
        assertTrue(
            ScoreSemantics.validate(edited).none { it.code.startsWith("SLUR_") },
            "新建连音线不应产生连音线校验问题：${ScoreSemantics.validate(edited)}",
        )

        val xml = MusicXmlWriter.write(edited)
        assertTrue(xml.contains("type=\"start\""), "导出必须写出连音线起点")
        assertTrue(xml.contains("type=\"stop\""), "导出必须写出连音线终点")
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val parsedSlur = reparsed.slurs.single { it.from_note_id == from.note_id && it.to_note_id == to.note_id }
        assertEquals(SlurKind.LEGATO, parsedSlur.kind)
        val reparsedEvents = reparsed.measures[0].voices[0].events
        assertEquals(listOf(parsedSlur.slur_id), reparsedEvents.first { it.note_id == from.note_id }.slur_ids)
        assertEquals(listOf(parsedSlur.slur_id), reparsedEvents.first { it.note_id == to.note_id }.slur_ids)
    }

    @Test
    fun addSlurRejectsRestsReverseOrderSelfMissingAndDuplicates() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures[0].voices[0].events.first { it.note_id == "n1-0-1" }
        val second = score.measures[0].voices[0].events.first { it.note_id == "n1-0-2" }
        val rest = score.measures[0].voices[0].events.first { it.is_rest }

        assertNull(ProofreadingEdits.addSlur(score, first.note_id, rest.note_id), "休止符不能作终点")
        assertNull(ProofreadingEdits.addSlur(score, rest.note_id, first.note_id), "休止符不能作起点")
        assertNull(ProofreadingEdits.addSlur(score, second.note_id, first.note_id), "终点不能在起点之前")
        assertNull(ProofreadingEdits.addSlur(score, first.note_id, first.note_id), "不能连自己")
        assertNull(ProofreadingEdits.addSlur(score, "no-such-note", first.note_id))

        val added = assertNotNull(ProofreadingEdits.addSlur(score, first.note_id, second.note_id))
        assertNull(
            ProofreadingEdits.addSlur(added, first.note_id, second.note_id),
            "同一对端点不能重复新建连音线",
        )
        assertEquals(1, added.slurs.size)
    }

    @Test
    fun deleteSlurRemovesObjectAndEndpointReferencesAndRejectsSamePitchReAdd() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val slur = score.slurs.single()
        val from = score.measures.flatMap { it.voices }.flatMap { it.events }.first { it.note_id == slur.from_note_id }
        val to = score.measures.flatMap { it.voices }.flatMap { it.events }.first { it.note_id == slur.to_note_id }
        assertTrue(slur.slur_id in from.slur_ids && slur.slur_id in to.slur_ids)

        val edited = assertNotNull(ProofreadingEdits.deleteSlur(score, slur.slur_id))
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertTrue(edited.slurs.isEmpty())
        val editedEvents = edited.measures.flatMap { it.voices }.flatMap { it.events }
        assertTrue(editedEvents.none { slur.slur_id in it.slur_ids }, "两端与其他事件都不能再引用被删的连音线")
        assertTrue(
            ScoreSemantics.validate(edited).none { it.code.startsWith("SLUR_") },
            "删除连音线后不应留下悬挂引用：${ScoreSemantics.validate(edited)}",
        )
        assertNull(ProofreadingEdits.deleteSlur(edited, slur.slur_id), "已删除的连音线不能再删")
        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertTrue(reparsed.slurs.isEmpty())

        // 两端同为 C4：F-03 要求用延音线，不允许重新加连音线。
        assertNull(
            ProofreadingEdits.addSlur(edited, slur.from_note_id, slur.to_note_id),
            "同音高的两个音不能新建连音线",
        )
    }

    @Test
    fun twoSlursFromTheSameNoteGetDistinctIds() {
        val score = MusicXmlScoreParser().parse(deleteShrinkXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val c4 = score.measures[0].voices[0].events.first { it.pitch_name == "C4" }
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }
        val g4 = score.measures[1].voices[0].events.first { it.pitch_name == "G4" }

        val first = assertNotNull(ProofreadingEdits.addSlur(score, c4.note_id, e4.note_id))
        val second = assertNotNull(ProofreadingEdits.addSlur(first, c4.note_id, g4.note_id))
        assertEquals(2, second.slurs.size)
        assertEquals("s${c4.note_id}", first.slurs.single().slur_id)
        assertEquals("s${c4.note_id}#2", second.slurs.last().slur_id)
        assertEquals(2, second.slurs.map { it.slur_id }.toSet().size)
        assertEquals(2, second.slurs.map { it.to_note_id }.toSet().size)
        assertTrue(
            ScoreSemantics.validate(second).none { it.code.startsWith("SLUR_") },
            "同一从音的第二条连音线不应有悬空引用或校验错误：${ScoreSemantics.validate(second)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(second).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(2, reparsed.slurs.size)
        assertEquals(
            setOf(e4.note_id, g4.note_id),
            reparsed.slurs.map { it.to_note_id }.toSet(),
        )
    }

    @Test
    fun changeSlurKindToHammerClearsTargetRightHandAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(frettedSlurPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val c4 = score.measures[0].voices[0].events.first { it.pitch_name == "C4" }
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }
        assertEquals("m", e4.right_finger)
        val withSlur = assertNotNull(ProofreadingEdits.addSlur(score, c4.note_id, e4.note_id))
        val slur = withSlur.slurs.single()
        assertEquals(SlurKind.LEGATO, slur.kind)

        val hammered = assertNotNull(ProofreadingEdits.changeSlurKind(withSlur, slur.slur_id, SlurKind.HAMMER_ON))
        assertEquals(withSlur.score_revision + 1, hammered.score_revision)
        assertEquals(SlurKind.HAMMER_ON, hammered.slurs.single().kind)
        val target = hammered.measures[0].voices[0].events.first { it.note_id == e4.note_id }
        assertNull(target.right_finger, "F-03：击弦目标音右手必须为空")
        assertEquals(3, target.string_id, "清右手字母不得动弦号")
        assertEquals(9, target.fret, "清右手字母不得动品位")
        assertTrue(slur.slur_id in target.slur_ids, "改类型不得丢端点引用")
        val sourceRefsBefore = withSlur.measures[0].voices[0].events.first { it.note_id == c4.note_id }.slur_ids
        val sourceRefsAfter = hammered.measures[0].voices[0].events.first { it.note_id == c4.note_id }.slur_ids
        assertEquals(sourceRefsBefore, sourceRefsAfter)
        assertTrue(
            ScoreSemantics.validate(hammered).none { it.code.startsWith("SLUR_") },
            "改成击弦后不应有连音线校验错误：${ScoreSemantics.validate(hammered)}",
        )
        assertNull(
            ProofreadingEdits.changeSlurKind(hammered, slur.slur_id, SlurKind.HAMMER_ON),
            "同类型 no-op 不生成新的撤销步骤",
        )
        assertNull(ProofreadingEdits.changeSlurKind(hammered, "s-missing", SlurKind.HAMMER_ON))

        val xml = MusicXmlWriter.write(hammered)
        assertTrue(xml.contains("<hammer-on"), "导出必须写出 hammer-on 技术标记")
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(SlurKind.HAMMER_ON, reparsed.slurs.single().kind)
        assertNull(
            reparsed.measures[0].voices[0].events.first { it.note_id == e4.note_id }.right_finger,
            "改类型后的清右手必须经 MusicXML 往返保持",
        )

        val back = assertNotNull(ProofreadingEdits.changeSlurKind(hammered, slur.slur_id, SlurKind.LEGATO))
        assertEquals(SlurKind.LEGATO, back.slurs.single().kind)
        assertNull(
            back.measures[0].voices[0].events.first { it.note_id == e4.note_id }.right_finger,
            "改回连音不自动恢复已清掉的右手字母",
        )
    }

    @Test
    fun changeSlurKindToPullOffAndSlideRoundTrips() {
        val score = MusicXmlScoreParser().parse(frettedSlurPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val c4 = score.measures[0].voices[0].events.first { it.pitch_name == "C4" }
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }
        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }

        val pullScore = assertNotNull(ProofreadingEdits.addSlur(score, e4.note_id, d4.note_id))
        val pulled = assertNotNull(
            ProofreadingEdits.changeSlurKind(pullScore, pullScore.slurs.single().slur_id, SlurKind.PULL_OFF),
        )
        assertEquals(SlurKind.PULL_OFF, pulled.slurs.single().kind)
        assertNull(
            pulled.measures[0].voices[0].events.first { it.note_id == d4.note_id }.right_finger,
            "勾弦目标音右手字母必须清空",
        )
        val pullXml = MusicXmlWriter.write(pulled)
        assertTrue(pullXml.contains("<pull-off"), "导出必须写出 pull-off 技术标记")
        val pullReparsed = MusicXmlScoreParser().parse(pullXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(SlurKind.PULL_OFF, pullReparsed.slurs.single().kind)

        val slideScore = assertNotNull(ProofreadingEdits.addSlur(score, c4.note_id, d4.note_id))
        val slid = assertNotNull(
            ProofreadingEdits.changeSlurKind(slideScore, slideScore.slurs.single().slur_id, SlurKind.SLIDE),
        )
        assertEquals(SlurKind.SLIDE, slid.slurs.single().kind)
        assertEquals(
            "i",
            slid.measures[0].voices[0].events.first { it.note_id == d4.note_id }.right_finger,
            "滑音不清目标音右手字母",
        )
        assertTrue(
            ScoreSemantics.validate(slid).none { it.code.startsWith("SLUR_") },
            "滑音校验：${ScoreSemantics.validate(slid)}",
        )
        val slideXml = MusicXmlWriter.write(slid)
        assertTrue(slideXml.contains("<slide"), "导出必须写出 slide 技术标记")
        val slideReparsed = MusicXmlScoreParser().parse(slideXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(SlurKind.SLIDE, slideReparsed.slurs.single().kind)
    }

    @Test
    fun changeSlurKindBlocksWrongDirectionAndStringMismatch() {
        val score = MusicXmlScoreParser().parse(frettedSlurPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val c4 = score.measures[0].voices[0].events.first { it.pitch_name == "C4" }
        val e4 = score.measures[0].voices[0].events.first { it.pitch_name == "E4" }
        val d4 = score.measures[0].voices[0].events.first { it.pitch_name == "D4" }
        val f4 = score.measures[0].voices[0].events.first { it.pitch_name == "F4" }

        val rising = assertNotNull(ProofreadingEdits.addSlur(score, c4.note_id, e4.note_id))
        val pullReason = assertNotNull(
            ProofreadingEdits.changeSlurKindBlockReason(rising, rising.slurs.single().slur_id, SlurKind.PULL_OFF),
        )
        assertTrue(pullReason.contains("不低于"), "上升音不应改成勾弦：$pullReason")
        assertNull(
            ProofreadingEdits.changeSlurKind(rising, rising.slurs.single().slur_id, SlurKind.PULL_OFF),
        )

        val descending = assertNotNull(ProofreadingEdits.addSlur(score, e4.note_id, d4.note_id))
        val hammerReason = assertNotNull(
            ProofreadingEdits.changeSlurKindBlockReason(descending, descending.slurs.single().slur_id, SlurKind.HAMMER_ON),
        )
        assertTrue(hammerReason.contains("不高于"), "下降音不应改成击弦：$hammerReason")

        val crossString = assertNotNull(ProofreadingEdits.addSlur(score, c4.note_id, f4.note_id))
        val crossId = crossString.slurs.single().slur_id
        assertTrue(
            assertNotNull(
                ProofreadingEdits.changeSlurKindBlockReason(crossString, crossId, SlurKind.HAMMER_ON),
            ).contains("同弦"),
        )
        assertTrue(
            assertNotNull(
                ProofreadingEdits.changeSlurKindBlockReason(crossString, crossId, SlurKind.SLIDE),
            ).contains("同弦"),
        )
        assertNull(ProofreadingEdits.changeSlurKindBlockReason(crossString, crossId, SlurKind.LEGATO))
        assertNull(ProofreadingEdits.changeSlurKind(crossString, crossId, SlurKind.LEGATO), "同类型 no-op")
        assertTrue(
            assertNotNull(
                ProofreadingEdits.changeSlurKindBlockReason(crossString, "s-missing", SlurKind.SLIDE),
            ).contains("找不到"),
        )
    }

    @Test
    fun deleteMeasureDropsEventsCleansTiesSlursAndRemapsUnparsedNodes() {
        val parsed = MusicXmlScoreParser().parse(measureDeleteXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val prepared = parsed.copy(
            unparsed_nodes = parsed.unparsed_nodes + listOf(
                UnparsedNode("u-keep", "/score-partwise/part[1]/measure[1]/attributes/x", 0, "musicxml", "<x/>", ""),
                UnparsedNode("u-drop", "/score-partwise/part[1]/measure[2]/attributes/y", 0, "musicxml", "<y/>", ""),
                UnparsedNode("u-move", "/score-partwise/part[1]/measure[3]/attributes/z", 0, "musicxml", "<z/>", ""),
            ),
        )
        val deleted = assertNotNull(ProofreadingEdits.deleteMeasure(prepared, 1))
        assertEquals(prepared.score_revision + 1, deleted.score_revision)
        assertEquals(2, deleted.measures.size)
        assertTrue(
            deleted.measures.all { measure ->
                measure.voices.all { voice -> voice.events.all { it.measure_index == measure.measure_index } }
            },
            "删除后各事件的外层小节下标必须重新连续",
        )
        assertEquals(listOf("1", "3"), deleted.measures.map { it.number }, "显示用小节号原样保留")
        assertEquals(parsed.measures[0].duration_ticks, deleted.measures[1].start_tick)

        val remainingEvents = deleted.measures.flatMap { it.voices }.flatMap { it.events }
        val oldC4 = prepared.measures[0].voices[0].events.first { it.pitch_name == "C4" }
        val oldD4 = prepared.measures[0].voices[0].events.first { it.pitch_name == "D4" }
        val oldG4 = prepared.measures[2].voices[0].events.single()
        assertNull(remainingEvents.first { it.note_id == oldC4.note_id }.tie, "失去延音终点后必须清空剩余tie")
        assertTrue(remainingEvents.first { it.note_id == oldD4.note_id }.slur_ids.isEmpty())
        assertEquals(1, remainingEvents.first { it.note_id == oldG4.note_id }.measure_index)
        assertTrue(deleted.slurs.isEmpty(), "端点被删的连音线必须整条移除")
        assertTrue(
            ScoreSemantics.validate(deleted).none { it.code.startsWith("TIE_") || it.code.startsWith("SLUR_") },
            "删除小节后不应留下悬挂延音/连音引用：${ScoreSemantics.validate(deleted)}",
        )

        assertTrue(
            deleted.unparsed_nodes.any {
                it.node_id == "u-keep" && it.parent_path == "/score-partwise/part[1]/measure[1]/attributes/x"
            },
        )
        assertTrue(deleted.unparsed_nodes.none { it.node_id == "u-drop" })
        assertEquals(
            "/score-partwise/part[1]/measure[2]/attributes/z",
            deleted.unparsed_nodes.first { it.node_id == "u-move" }.parent_path,
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(deleted).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(2, reparsed.measures.size)
        assertTrue(reparsed.slurs.isEmpty())
        assertTrue(reparsed.measures.flatMap { it.voices }.flatMap { it.events }.none { it.tie != null })

        val one = assertNotNull(ProofreadingEdits.deleteMeasure(deleted, 0))
        assertEquals(1, one.measures.size)
        assertNull(ProofreadingEdits.deleteMeasure(one, 0), "至少保留一个小节")
        assertNull(ProofreadingEdits.deleteMeasure(parsed, -1))
        assertNull(ProofreadingEdits.deleteMeasure(parsed, 3))
        val single = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertNull(ProofreadingEdits.deleteMeasure(single, 0), "单小节乐谱不能删成空谱")
    }

    @Test
    fun measureEditsRemapHarmonyMarksWithoutDroppingOrDuplicating() {
        val parsed = MusicXmlScoreParser().parse(
            measureDeleteXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        fun mark(measure: Int, tick: Long, text: String) = HarmonyMark(
            measure_index = measure,
            tick_in_measure = tick,
            text = text,
            root_step = PitchStep.C,
            root_alter = 0,
            kind = "major",
        )
        val withChords = parsed.copy(
            harmonies = listOf(
                mark(0, 0, "C"),
                mark(0, 960, "Am"),
                mark(1, 0, "F"),
                mark(2, 0, "G"),
            ),
        )

        val deleted = assertNotNull(ProofreadingEdits.deleteMeasure(withChords, 1))
        assertEquals(
            listOf(0 to 0L, 0 to 960L, 1 to 0L),
            deleted.harmonies.map { it.measure_index to it.tick_in_measure },
            "删除第 2 小节必须丢掉它的和弦，后续和弦下标前移",
        )
        assertEquals(listOf("C", "Am", "G"), deleted.harmonies.map { it.text })

        val split = assertNotNull(ProofreadingEdits.splitMeasure(withChords, 0, 960))
        assertEquals(
            listOf(0 to 0L, 1 to 0L, 2 to 0L, 3 to 0L),
            split.harmonies.map { it.measure_index to it.tick_in_measure },
            "拆分点前的和弦留下、拆分点后的和弦移到新小节并从 0 起算",
        )
        assertEquals(listOf("C", "Am", "F", "G"), split.harmonies.map { it.text })

        val merged = assertNotNull(ProofreadingEdits.mergeWithNextMeasure(withChords, 0))
        assertEquals(
            listOf(0 to 0L, 0 to 960L, 0 to 1920L, 1 to 0L),
            merged.harmonies.map { it.measure_index to it.tick_in_measure },
            "合并时下一小节的和弦按第一小节长度后移",
        )
        assertEquals(listOf("C", "Am", "F", "G"), merged.harmonies.map { it.text })

        val inserted = assertNotNull(ProofreadingEdits.insertEmptyMeasure(withChords, 0))
        assertEquals(
            listOf(0 to 0L, 0 to 960L, 2 to 0L, 3 to 0L),
            inserted.harmonies.map { it.measure_index to it.tick_in_measure },
            "插入空小节后，原第 2/3 小节的和弦下标各后移 1",
        )
    }

    @Test
    fun deleteMeasurePreservesEffectiveKeyAndTimeSignatures() {
        val score = MusicXmlScoreParser().parse(measureSignaturesXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(3, ProofreadingEdits.effectiveTimeSignature(score, 1)?.beats)
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(score, 1)?.fifths)

        val deleted = assertNotNull(ProofreadingEdits.deleteMeasure(score, 1))
        assertEquals(3, deleted.measures.size)
        assertEquals(listOf("1", "3", "4"), deleted.measures.map { it.number })
        val effectiveTime = ProofreadingEdits.effectiveTimeSignature(deleted, 1)
        val effectiveKey = ProofreadingEdits.effectiveKeySignature(deleted, 1)
        assertEquals(3, effectiveTime?.beats, "删除带声明的第 2 小节后，第 3 小节仍应是 3/4")
        assertEquals(4, effectiveTime?.beat_type)
        assertEquals(1, effectiveKey?.fifths, "删除带声明的第 2 小节后，第 3 小节仍应是 G 大调")
        assertEquals(KeyMode.MAJOR, effectiveKey?.mode)
        assertTrue(
            deleted.time_signatures.any { it.measure_index == 1 && it.beats == 3 && it.beat_type == 4 },
            "应在新的第 2 小节补写被删除的拍号声明",
        )
        assertTrue(deleted.key_signatures.any { it.measure_index == 1 && it.fifths == 1 })
        assertTrue(
            deleted.time_signatures.all { it.measure_index in deleted.measures.indices } &&
                deleted.key_signatures.all { it.measure_index in deleted.measures.indices },
            "删除后不能留下越界的调号/拍号声明",
        )
        assertEquals(4, ProofreadingEdits.effectiveTimeSignature(deleted, 2)?.beats)
        assertEquals(0, ProofreadingEdits.effectiveKeySignature(deleted, 2)?.fifths)
        assertTrue(
            ScoreSemantics.validate(deleted).none { it.code == "MEASURE_DURATION_MISMATCH" },
            "补写生效拍号后不应出现小节时值错：${ScoreSemantics.validate(deleted)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(deleted).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(3, ProofreadingEdits.effectiveTimeSignature(reparsed, 1)?.beats)
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(reparsed, 1)?.fifths)

        val firstRemoved = assertNotNull(ProofreadingEdits.deleteMeasure(score, 0))
        assertEquals(3, firstRemoved.measures.size)
        assertEquals(3, ProofreadingEdits.effectiveTimeSignature(firstRemoved, 0)?.beats)
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(firstRemoved, 0)?.fifths)

        // 第 1 小节带声明、第 2 小节没有声明：删掉第 1 小节后，新的第 1 小节必须补写原生效拍号/调号。
        val keyRanges = MusicXmlScoreParser().parse(keyRangesXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val firstCarry = assertNotNull(ProofreadingEdits.deleteMeasure(keyRanges, 0))
        assertEquals(2, firstCarry.measures.size)
        assertEquals(4, ProofreadingEdits.effectiveTimeSignature(firstCarry, 0)?.beats)
        assertEquals(4, ProofreadingEdits.effectiveTimeSignature(firstCarry, 0)?.beat_type)
        assertEquals(0, ProofreadingEdits.effectiveKeySignature(firstCarry, 0)?.fifths)
        assertTrue(
            firstCarry.time_signatures.any { it.measure_index == 0 && it.beats == 4 && it.beat_type == 4 },
            "删除首小节的声明后，新的首小节应补写生效拍号",
        )
        assertTrue(
            firstCarry.key_signatures.any { it.measure_index == 0 && it.fifths == 0 },
            "删除首小节的声明后，新的首小节应补写生效调号",
        )
    }

    @Test
    fun deleteMeasureRemapsPlaybackAndDropsDanglingJumps() {
        val score = MusicXmlScoreParser().parse(fourMeasuresXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val withPlayback = score.copy(
            playback_map = PlaybackStructure(
                repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 3, times = 2), Repeat(from_measure_index = 1, to_measure_index = 2, times = 3)),
                voltas = listOf(Volta(volta_group_id = "v", pass_number = 1, from_measure_index = 0, to_measure_index = 2)),
                jumps = listOf(
                    Jump(JumpKind.DC, from_measure_index = 0, target_measure_index = 3, fine_measure_index = null, coda_measure_index = null),
                    Jump(JumpKind.DS, from_measure_index = 1, target_measure_index = 0, fine_measure_index = null, coda_measure_index = null),
                    Jump(JumpKind.TO_CODA, from_measure_index = 0, target_measure_index = 1, fine_measure_index = null, coda_measure_index = null),
                ),
            ),
        )
        val deleted = assertNotNull(ProofreadingEdits.deleteMeasure(withPlayback, 1))
        val playback = deleted.playback_map
        assertEquals(
            listOf(0 to 2, 1 to 1),
            playback.repeats.map { it.from_measure_index to it.to_measure_index },
            "反复起止随删小节平移",
        )
        assertEquals(listOf(0 to 1), playback.voltas.map { it.from_measure_index to it.to_measure_index })
        val jump = playback.jumps.single()
        assertEquals(JumpKind.DC, jump.kind)
        assertEquals(0, jump.from_measure_index)
        assertEquals(2, jump.target_measure_index)
        assertNull(jump.fine_measure_index)
        assertNull(jump.coda_measure_index)
        assertTrue(
            playback.repeats.all { it.from_measure_index in deleted.measures.indices && it.to_measure_index in deleted.measures.indices } &&
                playback.voltas.all { it.from_measure_index in deleted.measures.indices && it.to_measure_index in deleted.measures.indices },
            "重映射后的反复/二房不能指向被删的小节",
        )
        assertTrue(
            playback.repeats.none { it.from_measure_index == it.to_measure_index && it.from_measure_index < 0 },
            "不能留下反向的反复区间",
        )
    }

    @Test
    fun splitMeasureMovesSecondHalfAndRemapsStructure() {
        val parsed = MusicXmlScoreParser().parse(measureSplitXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val prepared = parsed.copy(
            unparsed_nodes = listOf(
                UnparsedNode("u-first", "/score-partwise/part[1]/measure[1]/attributes/x", 0, "musicxml", "<x/>", ""),
                UnparsedNode("u-second", "/score-partwise/part[1]/measure[2]/attributes/y", 0, "musicxml", "<y/>", ""),
                UnparsedNode("u-third", "/score-partwise/part[1]/measure[3]/attributes/z", 0, "musicxml", "<z/>", ""),
            ),
            tempo_map = parsed.tempo_map + listOf(
                TempoMark(0, 1440, 88.0, null),
                TempoMark(0, 1920, 96.0, "rit."),
                TempoMark(1, 960, 100.0, null),
            ),
            rehearsal_marks = parsed.rehearsal_marks + listOf(RehearsalMark(0, "A"), RehearsalMark(1, "B")),
        )
        val cut = 1920L
        assertNull(ProofreadingEdits.splitBlockReason(prepared, 0, cut))
        assertNotNull(ProofreadingEdits.splitBlockReason(prepared, 0, 0), "小节起点不能拆")
        assertNotNull(ProofreadingEdits.splitBlockReason(prepared, 0, prepared.measures[0].duration_ticks))
        assertNotNull(ProofreadingEdits.splitBlockReason(prepared, -1, cut))
        val crossing = prepared.copy(
            measures = prepared.measures.mapIndexed { index, measure ->
                if (index != 0) {
                    measure
                } else {
                    measure.copy(
                        voices = measure.voices.map { voice ->
                            voice.copy(
                                events = voice.events.map {
                                    if (it.onset_tick == 0L) it.copy(duration_tick = 2880) else it
                                },
                            )
                        },
                    )
                }
            },
        )
        assertTrue(ProofreadingEdits.splitBlockReason(crossing, 0, cut)!!.contains("跨过"))
        assertNull(ProofreadingEdits.splitMeasure(crossing, 0, cut), "跨过拆分点的音符不能被切开")
        assertNull(ProofreadingEdits.splitMeasure(prepared, 0, 0))
        assertNull(ProofreadingEdits.splitMeasure(prepared, -1, cut))

        val split = assertNotNull(ProofreadingEdits.splitMeasure(prepared, 0, cut))
        assertEquals(prepared.score_revision + 1, split.score_revision)
        assertEquals(4, split.measures.size)
        assertEquals(listOf("1", "1a", "2", "3"), split.measures.map { it.number })
        assertEquals(listOf(1920L, 1920L, 1920L, 1920L), split.measures.map { it.duration_ticks })
        assertEquals(listOf(0L, 1920L, 3840L, 5760L), split.measures.map { it.start_tick })
        assertTrue(
            split.measures.all { measure ->
                measure.voices.all { voice -> voice.events.all { it.measure_index == measure.measure_index } }
            },
            "拆分后每个事件的外层小节下标必须重编",
        )
        val firstEvents = split.measures[0].voices[0].events
        assertEquals(listOf("C4", "D4", "E4", "G4"), firstEvents.map { it.pitch_name })
        val moved = split.measures[1].voices[0].events
        assertEquals(listOf("G4", "A4", "B4", "C5"), moved.map { it.pitch_name })
        assertEquals(
            listOf(0L, 480L, 960L, 1440L),
            moved.map { it.onset_tick },
            "后半小节的 onset 从 0 重新起算",
        )
        val oldTieStop = prepared.measures[0].voices[0].events
            .first { it.pitch_name == "G4" && it.tie?.is_tie_stop == true }
        val movedTieStop = moved.first { it.note_id == oldTieStop.note_id }
        assertEquals(1, movedTieStop.measure_index)
        assertTrue(movedTieStop.tie?.is_tie_stop == true, "跨拆分的延音线必须随事件保留")
        assertTrue(firstEvents.any { it.tie?.is_tie_start == true })
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(split, 1)?.fifths, "新小节继承原小节 G 大调")
        assertEquals(4, ProofreadingEdits.effectiveTimeSignature(split, 1)?.beats)
        assertTrue(split.key_signatures.none { it.measure_index == 1 }, "拆分不应新增调号声明")
        assertTrue(split.time_signatures.none { it.measure_index == 1 }, "拆分不应新增拍号声明")
        assertEquals(
            listOf(0 to 1440L),
            split.tempo_map.filter { it.bpm == 88.0 }.map { it.measure_index to it.tick_in_measure },
        )
        assertEquals(
            listOf(1 to 0L),
            split.tempo_map.filter { it.bpm == 96.0 }.map { it.measure_index to it.tick_in_measure },
            "恰在拆分点的速度记号移到新小节 tick 0",
        )
        assertEquals(
            listOf(2 to 960L),
            split.tempo_map.filter { it.bpm == 100.0 }.map { it.measure_index to it.tick_in_measure },
        )
        assertEquals(listOf(0 to "A", 2 to "B"), split.rehearsal_marks.map { it.measure_index to it.text })
        assertTrue(split.unparsed_nodes.any { it.node_id == "u-first" && it.parent_path.contains("measure[1]") })
        assertTrue(split.unparsed_nodes.any { it.node_id == "u-second" && it.parent_path.contains("measure[3]") })
        assertTrue(split.unparsed_nodes.any { it.node_id == "u-third" && it.parent_path.contains("measure[4]") })
        assertTrue(
            ScoreSemantics.validate(split).none { it.severity == IssueSeverity.ERROR },
            "拆分后应无乐理错误：${ScoreSemantics.validate(split)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(split).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(4, reparsed.measures.size)
        assertEquals(listOf("1", "1a", "2", "3"), reparsed.measures.map { it.number })
        assertEquals(listOf(1920L, 1920L, 1920L, 1920L), reparsed.measures.map { it.duration_ticks })
        assertEquals(listOf(0L, 1920L, 3840L, 5760L), reparsed.measures.map { it.start_tick })
        assertEquals(listOf("C4", "D4", "E4", "G4"), reparsed.measures[0].voices[0].events.map { it.pitch_name })
        assertEquals(listOf("G4", "A4", "B4", "C5"), reparsed.measures[1].voices[0].events.map { it.pitch_name })
        assertTrue(
            reparsed.measures[1].voices[0].events.first().tie?.is_tie_stop == true,
            "导出再导入后跨拆分延音线仍在",
        )
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(reparsed, 1)?.fifths)
    }

    @Test
    fun splitMeasureRemapsPlaybackAnchorsByStartAndEnd() {
        val parsed = MusicXmlScoreParser().parse(measureSplitXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val structured = parsed.copy(
            playback_map = PlaybackStructure(
                repeats = listOf(Repeat(0, 0, 2), Repeat(0, 1, 2)),
                voltas = listOf(Volta("v", 1, 0, 1)),
                jumps = listOf(
                    Jump(
                        JumpKind.DC,
                        from_measure_index = 2,
                        target_measure_index = 1,
                        fine_measure_index = 0,
                        coda_measure_index = null,
                    ),
                    Jump(
                        JumpKind.TO_CODA,
                        from_measure_index = 0,
                        target_measure_index = 0,
                        fine_measure_index = null,
                        coda_measure_index = null,
                    ),
                    Jump(
                        JumpKind.CODA,
                        from_measure_index = 0,
                        target_measure_index = null,
                        fine_measure_index = null,
                        coda_measure_index = null,
                    ),
                    Jump(
                        JumpKind.FINE,
                        from_measure_index = 0,
                        target_measure_index = null,
                        fine_measure_index = null,
                        coda_measure_index = null,
                    ),
                ),
            ),
        )
        val split = assertNotNull(ProofreadingEdits.splitMeasure(structured, 0, 1920))
        val playback = split.playback_map
        assertEquals(
            listOf(0 to 1, 0 to 2),
            playback.repeats.map { it.from_measure_index to it.to_measure_index },
            "反复终点落在被拆小节时延到新小节，起点不动",
        )
        assertEquals(
            listOf(0 to 2),
            playback.voltas.map { it.from_measure_index to it.to_measure_index },
        )
        val dc = playback.jumps.first { it.kind == JumpKind.DC }
        assertEquals(3, dc.from_measure_index, "原第 3 小节整体后移一位")
        assertEquals(2, dc.target_measure_index, "D.C. 目标是原第 2 小节起点，随下标 +1")
        assertEquals(1, dc.fine_measure_index, "Fine 是奏完原第 1 小节后触发，移到新小节")
        val toCoda = playback.jumps.first { it.kind == JumpKind.TO_CODA }
        assertEquals(1, toCoda.from_measure_index, "To Coda 的发出处是原小节结束，移到新小节")
        assertEquals(0, toCoda.target_measure_index, "Coda 目标是原小节起点，留在原小节")
        assertEquals(
            0,
            playback.jumps.first { it.kind == JumpKind.CODA }.from_measure_index,
            "Coda 记号是小节起点定位，留在原小节",
        )
        assertEquals(
            1,
            playback.jumps.first { it.kind == JumpKind.FINE }.from_measure_index,
            "Fine 是奏完原小节后触发，移到新小节",
        )
        assertTrue(
            playback.repeats.all { it.from_measure_index in split.measures.indices && it.to_measure_index in split.measures.indices } &&
                playback.voltas.all { it.from_measure_index in split.measures.indices && it.to_measure_index in split.measures.indices } &&
                playback.jumps.all { it.from_measure_index in split.measures.indices },
            "重映射后的播放结构不能越界",
        )
    }

    @Test
    fun mergeMeasuresRejoinsSpuriousBarlineAndRestoresMeasureLength() {
        val parsed = MusicXmlScoreParser().parse(spuriousBarlineXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(listOf(960L, 960L, 1920L), parsed.measures.map { it.duration_ticks })
        assertEquals(
            1,
            ScoreSemantics.validate(parsed).count { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "短首小节按弱起放行，第 2 小节作为普通小节报时值错",
        )
        val prepared = parsed.copy(
            unparsed_nodes = listOf(
                UnparsedNode("m1", "/score-partwise/part[1]/measure[1]/attributes/x", 0, "musicxml", "<x/>", ""),
                UnparsedNode("m2", "/score-partwise/part[1]/measure[2]/attributes/x", 0, "musicxml", "<y/>", ""),
                UnparsedNode("m3", "/score-partwise/part[1]/measure[3]/attributes/z", 0, "musicxml", "<z/>", ""),
            ),
            tempo_map = parsed.tempo_map + listOf(TempoMark(1, 480, 90.0, null), TempoMark(2, 0, 100.0, null)),
        )
        assertNull(ProofreadingEdits.mergeBlockReason(prepared, 0))
        val merged = assertNotNull(ProofreadingEdits.mergeWithNextMeasure(prepared, 0))
        assertEquals(prepared.score_revision + 1, merged.score_revision)
        assertEquals(2, merged.measures.size)
        assertEquals(listOf("1", "3"), merged.measures.map { it.number }, "合并保留第一小节显示号")
        assertEquals(listOf(1920L, 1920L), merged.measures.map { it.duration_ticks })
        assertEquals(listOf(0L, 1920L), merged.measures.map { it.start_tick })
        assertTrue(
            merged.measures.all { measure ->
                measure.voices.all { voice -> voice.events.all { it.measure_index == measure.measure_index } }
            },
            "合并后所有事件的小节下标必须重编",
        )
        val firstEvents = merged.measures[0].voices[0].events
        assertEquals(listOf("C4", "D4", "E4", "G4"), firstEvents.map { it.pitch_name })
        assertEquals(
            listOf(0L, 480L, 960L, 1440L),
            firstEvents.map { it.onset_tick },
            "第二小节事件后移第一小节长度",
        )
        assertTrue(merged.measures[1].voices[0].events.all { it.measure_index == 1 })
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(merged, 0)?.fifths)
        assertEquals(4, ProofreadingEdits.effectiveTimeSignature(merged, 0)?.beats)
        assertEquals(1, ProofreadingEdits.effectiveKeySignature(merged, 1)?.fifths)
        assertEquals(
            listOf(0 to 1440L, 1 to 0L),
            merged.tempo_map.map { it.measure_index to it.tick_in_measure },
            "速度记号保留小节内位置",
        )
        val firstFragment = merged.unparsed_nodes.first { it.node_id == "m1" }
        val secondFragment = merged.unparsed_nodes.first { it.node_id == "m2" }
        assertEquals("/score-partwise/part[1]/measure[1]/attributes/x", firstFragment.parent_path)
        assertEquals("/score-partwise/part[1]/measure[1]/attributes/x", secondFragment.parent_path)
        assertEquals(0, firstFragment.order_index)
        assertEquals(1, secondFragment.order_index, "并入同一父路径后片段顺序不能重复")
        assertEquals(
            "/score-partwise/part[1]/measure[2]/attributes/z",
            merged.unparsed_nodes.first { it.node_id == "m3" }.parent_path,
        )
        assertTrue(
            ScoreSemantics.validate(merged).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "合并两半后小节长度恢复为 4/4：${ScoreSemantics.validate(merged)}",
        )
        assertTrue(
            ScoreSemantics.validate(merged).none { it.severity == IssueSeverity.ERROR },
            "合并后应无乐理错误：${ScoreSemantics.validate(merged)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(merged).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(2, reparsed.measures.size)
        assertEquals(listOf("1", "3"), reparsed.measures.map { it.number })
        assertEquals(listOf(1920L, 1920L), reparsed.measures.map { it.duration_ticks })
        assertEquals(listOf("C4", "D4", "E4", "G4"), reparsed.measures[0].voices[0].events.map { it.pitch_name })

        assertNotNull(ProofreadingEdits.mergeBlockReason(prepared, 2), "最后一小节没有下一小节")
        assertNull(ProofreadingEdits.mergeWithNextMeasure(prepared, 2))
        assertNotNull(ProofreadingEdits.mergeBlockReason(prepared, -1))
        assertNull(ProofreadingEdits.mergeWithNextMeasure(prepared, -1))
    }

    @Test
    fun mergeBlockReasonsCoverSignaturesAndPlaybackStarts() {
        val score = MusicXmlScoreParser().parse(fourMeasuresXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val moving = score.copy(
            playback_map = PlaybackStructure(
                repeats = listOf(Repeat(0, 2, 2), Repeat(0, 1, 2)),
                voltas = listOf(Volta("v", 1, 0, 2), Volta("v2", 1, 1, 2), Volta("v3", 1, 3, 3)),
                jumps = listOf(
                    Jump(
                        JumpKind.DC,
                        from_measure_index = 2,
                        target_measure_index = 0,
                        fine_measure_index = null,
                        coda_measure_index = 3,
                    ),
                    Jump(
                        JumpKind.DC,
                        from_measure_index = 2,
                        target_measure_index = 3,
                        fine_measure_index = 1,
                        coda_measure_index = null,
                    ),
                ),
            ),
        )
        assertNull(ProofreadingEdits.mergeBlockReason(moving, 1))
        val merged = assertNotNull(ProofreadingEdits.mergeWithNextMeasure(moving, 1))
        assertEquals(3, merged.measures.size)
        assertEquals(
            listOf(0 to 1, 0 to 1),
            merged.playback_map.repeats.map { it.from_measure_index to it.to_measure_index },
        )
        assertEquals(
            listOf(0 to 1, 1 to 1, 2 to 2),
            merged.playback_map.voltas.map { it.from_measure_index to it.to_measure_index },
        )
        val jumps = merged.playback_map.jumps
        assertEquals(1, jumps[0].from_measure_index, "第二小节的跳转发声处收拢到合并后小节")
        assertEquals(0, jumps[0].target_measure_index)
        assertEquals(2, jumps[0].coda_measure_index, "后面小节整体 -1")
        assertEquals(1, jumps[1].from_measure_index)
        assertEquals(2, jumps[1].target_measure_index)
        assertEquals(1, jumps[1].fine_measure_index, "Fine 是小节结束锚点，收拢到合并后小节")
        assertTrue(
            merged.playback_map.repeats.all { it.from_measure_index in merged.measures.indices && it.to_measure_index in merged.measures.indices } &&
                merged.playback_map.voltas.all { it.from_measure_index in merged.measures.indices && it.to_measure_index in merged.measures.indices },
            "播放结构的小节下标不能越界",
        )

        fun blocked(playback: PlaybackStructure): Score = score.copy(playback_map = playback)
        assertNotNull(
            ProofreadingEdits.mergeBlockReason(
                blocked(PlaybackStructure(listOf(Repeat(2, 3, 2)), emptyList(), emptyList())),
                1,
            ),
            "合并会吞掉下一小节的反复起点",
        )
        assertNull(
            ProofreadingEdits.mergeWithNextMeasure(
                blocked(PlaybackStructure(listOf(Repeat(2, 3, 2)), emptyList(), emptyList())),
                1,
            ),
        )
        assertNotNull(
            ProofreadingEdits.mergeBlockReason(
                blocked(PlaybackStructure(emptyList(), listOf(Volta("v", 1, 2, 2)), emptyList())),
                1,
            ),
            "合并会吞掉下一小节的二房起点",
        )
        assertNotNull(
            ProofreadingEdits.mergeBlockReason(
                blocked(
                    PlaybackStructure(
                        emptyList(),
                        emptyList(),
                        listOf(Jump(JumpKind.TO_CODA, from_measure_index = 3, target_measure_index = 2, fine_measure_index = null, coda_measure_index = null)),
                    ),
                ),
                1,
            ),
            "合并后无法定位落在下一小节起点的跳转目标",
        )
        assertNotNull(
            ProofreadingEdits.mergeBlockReason(
                blocked(
                    PlaybackStructure(
                        emptyList(),
                        emptyList(),
                        listOf(Jump(JumpKind.DC, from_measure_index = 3, target_measure_index = 0, fine_measure_index = null, coda_measure_index = 2)),
                    ),
                ),
                1,
            ),
            "合并后无法定位落在下一小节起点的 Coda",
        )

        val signatures = MusicXmlScoreParser().parse(measureSignaturesXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        assertTrue(
            ProofreadingEdits.mergeBlockReason(signatures, 0)!!.contains("调号"),
            "下一小节换调不能压进同一小节",
        )
        val timeOnly = signatures.copy(key_signatures = signatures.key_signatures.filterNot { it.measure_index == 1 })
        assertTrue(
            ProofreadingEdits.mergeBlockReason(timeOnly, 0)!!.contains("拍号"),
            "下一小节换拍不能压进同一小节",
        )
        assertNull(
            ProofreadingEdits.mergeWithNextMeasure(signatures, 0),
            "被拒绝的合并不能改出半截乐谱",
        )
    }

    @Test
    fun insertEmptyMeasureShiftsMeasuresAndPlaybackAnchors() {
        val parsed = MusicXmlScoreParser().parse(
            insertableMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val prepared = parsed.copy(
            playback_map = PlaybackStructure(
                repeats = listOf(Repeat(0, 1, 2), Repeat(1, 2, 2)),
                voltas = listOf(Volta("v", 1, 1, 2)),
                jumps = listOf(
                    Jump(
                        JumpKind.DC,
                        from_measure_index = 2,
                        target_measure_index = 0,
                        fine_measure_index = 1,
                        coda_measure_index = null,
                    ),
                    Jump(
                        JumpKind.TO_CODA,
                        from_measure_index = 1,
                        target_measure_index = 2,
                        fine_measure_index = null,
                        coda_measure_index = null,
                    ),
                    Jump(
                        JumpKind.CODA,
                        from_measure_index = 2,
                        target_measure_index = null,
                        fine_measure_index = null,
                        coda_measure_index = null,
                    ),
                ),
            ),
            tempo_map = parsed.tempo_map + listOf(
                TempoMark(1, 960, 100.0, null),
                TempoMark(2, 480, 110.0, "rit."),
            ),
            rehearsal_marks = parsed.rehearsal_marks + listOf(RehearsalMark(1, "A"), RehearsalMark(2, "B")),
            key_signatures = parsed.key_signatures + KeySignature(2, 0, KeyMode.MAJOR),
            time_signatures = parsed.time_signatures + TimeSignature(2, 4, 4),
            unparsed_nodes = parsed.unparsed_nodes + listOf(
                UnparsedNode("u-first", "/score-partwise/part[1]/measure[1]/attributes/x", 0, "musicxml", "<x/>", ""),
                UnparsedNode("u-second", "/score-partwise/part[1]/measure[2]/attributes/y", 0, "musicxml", "<y/>", ""),
                UnparsedNode("u-third", "/score-partwise/part[1]/measure[3]/attributes/z", 0, "musicxml", "<z/>", ""),
            ),
        )
        assertNull(ProofreadingEdits.insertEmptyMeasure(prepared, -1))
        assertNull(ProofreadingEdits.insertEmptyMeasure(prepared, prepared.measures.size))

        val inserted = assertNotNull(ProofreadingEdits.insertEmptyMeasure(prepared, 1))
        assertEquals(prepared.score_revision + 1, inserted.score_revision)
        assertEquals(4, inserted.measures.size)
        assertEquals(listOf("1", "2", "2a", "3"), inserted.measures.map { it.number })
        assertEquals(listOf(0, 1, 2, 3), inserted.measures.map { it.measure_index })
        assertEquals(listOf(1920L, 1920L, 1920L, 1920L), inserted.measures.map { it.duration_ticks })
        assertEquals(listOf(0L, 1920L, 3840L, 5760L), inserted.measures.map { it.start_tick })
        assertTrue(
            inserted.measures[2].voices.all { it.events.isEmpty() },
            "新小节必须没有音符也没有休止",
        )
        assertTrue(
            inserted.measures.all { measure ->
                measure.voices.all { voice -> voice.events.all { it.measure_index == measure.measure_index } }
            },
            "插入后每个事件的外层小节下标必须重编",
        )
        assertEquals(
            listOf(0 to 1, 1 to 3),
            inserted.playback_map.repeats.map { it.from_measure_index to it.to_measure_index },
            "插入点落在区间内部时反复把空小节包进去，恰在上一区间末尾时不变",
        )
        assertEquals(
            listOf(1 to 3),
            inserted.playback_map.voltas.map { it.from_measure_index to it.to_measure_index },
        )
        val jumps = inserted.playback_map.jumps
        assertEquals(3, jumps[0].from_measure_index)
        assertEquals(0, jumps[0].target_measure_index)
        assertEquals(1, jumps[0].fine_measure_index)
        assertEquals(1, jumps[1].from_measure_index)
        assertEquals(3, jumps[1].target_measure_index)
        assertEquals(3, jumps[2].from_measure_index, "Coda 定位记号在插入点之后随小节 +1")
        assertEquals(
            listOf(1 to 960L),
            inserted.tempo_map.filter { it.bpm == 100.0 }.map { it.measure_index to it.tick_in_measure },
        )
        assertEquals(
            listOf(3 to 480L),
            inserted.tempo_map.filter { it.bpm == 110.0 }.map { it.measure_index to it.tick_in_measure },
        )
        assertEquals(
            listOf(1 to "A", 3 to "B"),
            inserted.rehearsal_marks.map { it.measure_index to it.text },
        )
        assertTrue(inserted.key_signatures.none { it.measure_index == 2 }, "新空小节不新增调号声明")
        assertTrue(inserted.key_signatures.any { it.measure_index == 3 && it.fifths == 0 })
        assertTrue(inserted.time_signatures.none { it.measure_index == 2 }, "新空小节不新增拍号声明")
        assertTrue(inserted.time_signatures.any { it.measure_index == 3 && it.beats == 4 })
        assertTrue(
            inserted.unparsed_nodes.any { it.node_id == "u-second" && it.parent_path.endsWith("measure[2]/attributes/y") },
        )
        assertTrue(
            inserted.unparsed_nodes.any { it.node_id == "u-third" && it.parent_path.endsWith("measure[4]/attributes/z") },
            "插入点之后的小节路径整体 +1",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(inserted).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(4, reparsed.measures.size)
        assertEquals(listOf("1", "2", "2a", "3"), reparsed.measures.map { it.number })
        assertEquals(listOf(1920L, 1920L, 1920L, 1920L), reparsed.measures.map { it.duration_ticks })
        assertEquals(listOf(0L, 1920L, 3840L, 5760L), reparsed.measures.map { it.start_tick })
        assertTrue(
            reparsed.measures[2].voices.all { it.events.isEmpty() },
            "导出再导入后空小节仍为空，长度按拍号名义值补回",
        )
    }

    @Test
    fun addFirstNoteToEmptyMeasureUsesPreviousPitchAndKeepsMeter() {
        val parsed = MusicXmlScoreParser().parse(
            insertableMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val inserted = assertNotNull(ProofreadingEdits.insertEmptyMeasure(parsed, 1))
        val emptyIndex = 2
        val previous = inserted.measures[1].voices
            .flatMap { it.events }
            .filter { !it.is_rest }
            .maxByOrNull { it.onset_tick }!!
        val knownIds = inserted.measures.flatMap { it.voices }.flatMap { it.events }.map { it.note_id }.toSet()
        assertNull(ProofreadingEdits.addFirstNoteToEmptyMeasure(parsed, 0), "有事件的小节不能加首音")
        assertNull(ProofreadingEdits.addFirstNoteToEmptyMeasure(parsed, 99))

        val filled = assertNotNull(ProofreadingEdits.addFirstNoteToEmptyMeasure(inserted, emptyIndex))
        assertEquals(inserted.score_revision + 1, filled.score.score_revision)
        val measure = filled.score.measures[emptyIndex]
        val note = measure.voices.flatMap { it.events }.single()
        assertFalse(note.is_rest)
        assertEquals(emptyIndex, note.measure_index)
        assertEquals(0L, note.onset_tick)
        assertEquals(measure.duration_ticks, note.duration_tick, "首音先占满整个小节，随后再改时值/插音")
        assertEquals(previous.pitch_name, note.pitch_name)
        assertEquals(previous.pitch_midi, note.pitch_midi)
        assertEquals(previous.step, note.step)
        assertEquals(previous.alter, note.alter)
        assertEquals(previous.octave, note.octave)
        assertFalse(note.note_id in knownIds, "新音 id 不能与全曲已有 id 冲突")
        assertEquals(inserted.measures.map { it.duration_ticks }, filled.score.measures.map { it.duration_ticks })
        assertEquals(inserted.measures.map { it.start_tick }, filled.score.measures.map { it.start_tick })
        assertNull(
            ProofreadingEdits.addFirstNoteToEmptyMeasure(filled.score, emptyIndex),
            "加过首音后不再是空小节",
        )
        assertTrue(
            ScoreSemantics.validate(filled.score).none { it.severity == IssueSeverity.ERROR },
            "首音占满小节后应无乐理错误：${ScoreSemantics.validate(filled.score)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(filled.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(4, reparsed.measures.size)
        assertEquals(1920L, reparsed.measures[emptyIndex].duration_ticks)
        val reparsedNote = reparsed.measures[emptyIndex].voices.flatMap { it.events }.single()
        assertFalse(reparsedNote.is_rest)
        assertEquals(previous.pitch_name, reparsedNote.pitch_name)
        assertEquals(previous.pitch_midi, reparsedNote.pitch_midi)
        assertEquals(0L, reparsedNote.onset_tick)
        assertEquals(listOf(0L, 1920L, 3840L, 5760L), reparsed.measures.map { it.start_tick })
    }

    @Test
    fun addWholeMeasureRestToEmptyMeasureFillsMeterAndRoundTrips() {
        val parsed = MusicXmlScoreParser().parse(
            insertableMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val inserted = assertNotNull(ProofreadingEdits.insertEmptyMeasure(parsed, 1))
        val emptyIndex = 2
        val knownIds = inserted.measures.flatMap { it.voices }.flatMap { it.events }.map { it.note_id }.toSet()
        assertNull(ProofreadingEdits.addWholeMeasureRestToEmptyMeasure(parsed, 0), "有事件的小节不能放整小节休止")
        assertNull(ProofreadingEdits.addWholeMeasureRestToEmptyMeasure(parsed, 99))

        val filled = assertNotNull(ProofreadingEdits.addWholeMeasureRestToEmptyMeasure(inserted, emptyIndex))
        assertEquals(inserted.score_revision + 1, filled.score.score_revision)
        val measure = filled.score.measures[emptyIndex]
        val rest = measure.voices.flatMap { it.events }.single()
        assertTrue(rest.is_rest)
        assertEquals(emptyIndex, rest.measure_index)
        assertEquals(0L, rest.onset_tick)
        assertEquals(measure.duration_ticks, rest.duration_tick, "整小节休止先占满整个小节")
        assertEquals(1920L, rest.duration_tick)
        assertFalse(rest.note_id in knownIds, "新休止 id 不能与全曲已有 id 冲突")
        assertEquals(inserted.measures.map { it.duration_ticks }, filled.score.measures.map { it.duration_ticks })
        assertEquals(inserted.measures.map { it.start_tick }, filled.score.measures.map { it.start_tick })
        assertNull(
            ProofreadingEdits.addWholeMeasureRestToEmptyMeasure(filled.score, emptyIndex),
            "放过休止后不再是空小节",
        )
        assertTrue(
            ScoreSemantics.validate(filled.score).none { it.severity == IssueSeverity.ERROR },
            "整小节休止应无乐理错误：${ScoreSemantics.validate(filled.score)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(filled.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(4, reparsed.measures.size)
        val reparsedMeasure = reparsed.measures[emptyIndex]
        assertEquals(1920L, reparsedMeasure.duration_ticks)
        val reparsedRest = reparsedMeasure.voices.flatMap { it.events }.single()
        assertTrue(reparsedRest.is_rest)
        assertEquals(0L, reparsedRest.onset_tick)
        assertEquals(1920L, reparsedRest.duration_tick)
        assertEquals(listOf(0L, 1920L, 3840L, 5760L), reparsed.measures.map { it.start_tick })

        // 3/4 沿用生效拍号的名义长度：末小节改 3/4 并删掉一个四分音，再在末尾插空小节。
        val lastIndex = parsed.measures.lastIndex
        val inThreeFour = assertNotNull(ProofreadingEdits.setTimeSignature(parsed, lastIndex, 3, 4))
        val lastNote = inThreeFour.measures[lastIndex].voices
            .flatMap { it.events }
            .maxByOrNull { it.onset_tick }!!
        val trimmed = assertNotNull(ProofreadingEdits.deleteNote(inThreeFour, lastNote.note_id))
        val appended = assertNotNull(ProofreadingEdits.insertEmptyMeasure(trimmed, lastIndex))
        val appendedIndex = lastIndex + 1
        val threeFour = assertNotNull(ProofreadingEdits.addWholeMeasureRestToEmptyMeasure(appended, appendedIndex))
        val threeFourMeasure = threeFour.score.measures[appendedIndex]
        val threeFourEvent = threeFourMeasure.voices.flatMap { it.events }.single()
        assertTrue(threeFourEvent.is_rest)
        assertEquals(1440L, threeFourEvent.duration_tick)
        assertEquals(1440L, threeFourMeasure.duration_ticks)
        assertTrue(
            ScoreSemantics.validate(threeFour.score).none { it.severity == IssueSeverity.ERROR },
            "3/4 整小节休止应无乐理错误：${ScoreSemantics.validate(threeFour.score)}",
        )
        val threeFourReparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(threeFour.score).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(1440L, threeFourReparsed.measures[appendedIndex].duration_ticks)
        val reparsedThreeFourEvent = threeFourReparsed.measures[appendedIndex].voices
            .flatMap { it.events }.single()
        assertTrue(reparsedThreeFourEvent.is_rest)
        assertEquals(1440L, reparsedThreeFourEvent.duration_tick)
    }

    @Test
    fun replaceRestWithFirstNotePreservesTimingAndRoundTrips() {
        val parsed = MusicXmlScoreParser().parse(
            restAfterPitchedXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val measureOneEvents = parsed.measures[1].voices.flatMap { it.events }
        val rest = measureOneEvents.first { it.is_rest }
        val previous = measureOneEvents.first { !it.is_rest }
        assertNull(ProofreadingEdits.replaceRestWithFirstNote(parsed, "missing"))
        assertNull(ProofreadingEdits.replaceRestWithFirstNote(parsed, previous.note_id), "音符不能再换成音")

        val converted = assertNotNull(ProofreadingEdits.replaceRestWithFirstNote(parsed, rest.note_id))
        assertEquals(parsed.score_revision + 1, converted.score_revision)
        assertEquals(parsed.measures.map { it.duration_ticks }, converted.measures.map { it.duration_ticks })
        assertEquals(parsed.measures.map { it.start_tick }, converted.measures.map { it.start_tick })
        assertEquals(
            parsed.measures.map { measure -> measure.voices.map { it.events.size } },
            converted.measures.map { measure -> measure.voices.map { it.events.size } },
        )
        val newEvent = converted.measures[1].voices.flatMap { it.events }.single { it.note_id == rest.note_id }
        assertFalse(newEvent.is_rest)
        assertEquals(rest.note_id, newEvent.note_id, "原位替换保留事件 id，界面选中不跳")
        assertEquals(rest.onset_tick, newEvent.onset_tick)
        assertEquals(rest.duration_tick, newEvent.duration_tick)
        assertEquals(rest.voice_index, newEvent.voice_index)
        assertEquals(previous.pitch_name, newEvent.pitch_name)
        assertEquals(previous.pitch_midi, newEvent.pitch_midi)
        assertEquals(previous.step, newEvent.step)
        assertEquals(previous.alter, newEvent.alter)
        assertEquals(previous.octave, newEvent.octave)
        assertNull(
            ProofreadingEdits.replaceRestWithFirstNote(converted, rest.note_id),
            "换成音后不能再按休止符换",
        )
        assertTrue(
            ScoreSemantics.validate(converted).none { it.severity == IssueSeverity.ERROR },
            "休止换音不改变时值，应仍无乐理错误：${ScoreSemantics.validate(converted)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(converted).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val events = reparsed.measures[1].voices.flatMap { it.events }
        assertEquals(listOf(false, false, true), events.map { it.is_rest })
        assertEquals(listOf(0L, 480L, 960L), events.map { it.onset_tick })
        assertEquals(listOf("A4", "A4"), events.filter { !it.is_rest }.map { it.pitch_name })

        val allRests = MusicXmlScoreParser().parse(
            fourMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val firstRest = allRests.measures[0].voices.flatMap { it.events }.first()
        val withDefault = assertNotNull(ProofreadingEdits.replaceRestWithFirstNote(allRests, firstRest.note_id))
        val defaultNote = withDefault.measures[0].voices.flatMap { it.events }
            .single { it.note_id == firstRest.note_id }
        assertEquals("E4", defaultNote.pitch_name)
        assertEquals(
            52,
            defaultNote.pitch_midi,
            "全谱没有音高可参考时按保留的吉他高音谱号 8vb 写 E4、发声音高 E3",
        )
        assertTrue(
            ScoreSemantics.validate(withDefault).none { it.severity == IssueSeverity.ERROR },
            "全休止谱面首音也不应引入时值错误：${ScoreSemantics.validate(withDefault)}",
        )
    }

    @Test
    fun measureChoicesGiveDisplayNumberAndFirstEventForEmptyMeasures() {
        val parsed = MusicXmlScoreParser().parse(
            insertableMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val inserted = assertNotNull(ProofreadingEdits.insertEmptyMeasure(parsed, 1))
        val choices = ProofreadingEdits.measureChoices(inserted)
        assertEquals(listOf("1", "2", "2a", "3"), choices.map { it.number })
        assertEquals(listOf(4, 4, 0, 4), choices.map { it.eventCount })
        assertEquals(
            listOf("n1-0-1", "n1-1-1", null, "n1-2-1"),
            choices.map { it.firstEventId },
            "空小节没有可选事件；后面的小节跳转要选它自己的第一个事件",
        )
        assertEquals(listOf(false, false, true, false), choices.map { it.isEmpty })

        val filled = assertNotNull(ProofreadingEdits.addFirstNoteToEmptyMeasure(inserted, 2))
        val filledChoice = ProofreadingEdits.measureChoices(filled.score)[2]
        assertEquals(1, filledChoice.eventCount)
        assertEquals(filled.noteId, filledChoice.firstEventId)
        assertFalse(filledChoice.isEmpty)
    }

    @Test
    fun deletingAnEmptyMeasureRestoresTheRemainingMeasureChoices() {
        val parsed = MusicXmlScoreParser().parse(
            insertableMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val inserted = assertNotNull(ProofreadingEdits.insertEmptyMeasure(parsed, 1))
        val emptyIndex = inserted.measures.indexOfFirst { measure ->
            measure.voices.all { voice -> voice.events.isEmpty() }
        }
        assertEquals(2, emptyIndex, "插入的空小节应位于第 2 小节之后")
        assertNull(ProofreadingEdits.measureChoices(inserted)[emptyIndex].firstEventId)

        val deleted = assertNotNull(ProofreadingEdits.deleteMeasure(inserted, emptyIndex))
        assertEquals(3, deleted.measures.size)
        assertEquals(listOf("1", "2", "3"), deleted.measures.map { it.number })
        assertEquals(parsed.measures.map { it.start_tick }, deleted.measures.map { it.start_tick })
        assertEquals(parsed.measures.map { it.duration_ticks }, deleted.measures.map { it.duration_ticks })
        assertEquals(
            parsed.measures.flatMap { measure -> measure.voices.flatMap { voice -> voice.events } }
                .map { event -> event.note_id },
            deleted.measures.flatMap { measure -> measure.voices.flatMap { voice -> voice.events } }
                .map { event -> event.note_id },
            "删除空小节不应改动其余事件的 id",
        )
        val choices = ProofreadingEdits.measureChoices(deleted)
        assertEquals(listOf("1", "2", "3"), choices.map { it.number })
        assertEquals(listOf(4, 4, 4), choices.map { it.eventCount })
        assertEquals(listOf("n1-0-1", "n1-1-1", "n1-2-1"), choices.map { it.firstEventId })
        assertTrue(choices.none { it.isEmpty }, "删掉空小节后不应再留下空小节选项")
        assertTrue(
            ScoreSemantics.validate(deleted).none { it.severity == IssueSeverity.ERROR },
            "删除插入的空小节不应引入乐理错误：${ScoreSemantics.validate(deleted)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(deleted).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(3, reparsed.measures.size)
        assertEquals(listOf("1", "2", "3"), reparsed.measures.map { it.number })
    }

    @Test
    fun addTieConnectsAdjacentSamePitchClearsStopRightFingerAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val sounding = score.measures[0].voices[0].events.filter { !it.is_rest }
        assertEquals(3, sounding.size)
        val first = sounding[0]
        val second = sounding[1]
        val third = sounding[2]
        assertEquals(first.pitch_midi, second.pitch_midi)
        assertNull(ProofreadingEdits.addTieBlockReason(score, first.note_id, second.note_id))

        val withRight = assertNotNull(
            ProofreadingEdits.applyRightHandFingering(score, second.note_id, "i"),
        )
        val tied = assertNotNull(
            ProofreadingEdits.addTie(withRight, first.note_id, second.note_id),
        )
        val after = tied.measures[0].voices[0].events.associateBy { it.note_id }
        val firstAfter = after.getValue(first.note_id)
        val secondAfter = after.getValue(second.note_id)
        assertTrue(firstAfter.tie!!.is_tie_start && !firstAfter.tie!!.is_tie_stop)
        assertTrue(secondAfter.tie!!.is_tie_stop && !secondAfter.tie!!.is_tie_start)
        assertEquals(firstAfter.tie!!.tie_group_id, secondAfter.tie!!.tie_group_id)
        assertNull(secondAfter.right_finger, "延音终点右手必须为空（F-03）")
        assertNull(after.getValue(third.note_id).tie)
        assertEquals(withRight.score_revision + 1, tied.score_revision)
        assertTrue(
            ScoreSemantics.validate(tied).none { it.severity == IssueSeverity.ERROR },
            "新建延音线不应引入乐理错误：${ScoreSemantics.validate(tied)}",
        )

        // A tie must go to the next same-pitch event: skipping the second C4 is refused.
        val skipped = assertNotNull(ProofreadingEdits.addTieBlockReason(score, first.note_id, third.note_id))
        assertTrue(skipped.contains("同音高的音"), "应指出中间还有同音：$skipped")
        assertNull(ProofreadingEdits.addTie(score, first.note_id, third.note_id))
        assertNull(ProofreadingEdits.addTie(score, second.note_id, first.note_id))

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(tied).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedNotes = reparsed.measures[0].voices[0].events.filter { !it.is_rest }
        assertEquals(3, reparsedNotes.size)
        assertTrue(reparsedNotes[0].tie?.is_tie_start == true)
        assertTrue(reparsedNotes[1].tie?.is_tie_stop == true)
        assertEquals(reparsedNotes[0].tie?.tie_group_id, reparsedNotes[1].tie?.tie_group_id)
        assertNull(reparsedNotes[2].tie)
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.severity == IssueSeverity.ERROR },
            "导出再导入后延音线不应变成错误：${ScoreSemantics.validate(reparsed)}",
        )
    }

    @Test
    fun addTieExtendsChainAcrossMeasuresAndDeleteTieClearsWholeChain() {
        val score = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val first = score.measures[0].voices[0].events.first { !it.is_rest }
        val second = score.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val third = score.measures[0].voices[0].events.filter { !it.is_rest }[2]
        val nextMeasure = score.measures[1].voices[0].events.first()
        assertNull(ProofreadingEdits.addTieBlockReason(score, second.note_id, third.note_id))

        val s1 = assertNotNull(ProofreadingEdits.addTie(score, first.note_id, second.note_id))
        val s2 = assertNotNull(ProofreadingEdits.addTie(s1, second.note_id, third.note_id))
        val s3 = assertNotNull(ProofreadingEdits.addTie(s2, third.note_id, nextMeasure.note_id))
        val all = s3.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
        val group = all.getValue(first.note_id).tie!!.tie_group_id
        assertTrue(
            all.getValue(second.note_id).tie!!.let { it.is_tie_start && it.is_tie_stop },
            "链中间的延音线成员应同时是终点与起点",
        )
        assertTrue(
            all.getValue(third.note_id).tie!!.let { it.is_tie_start && it.is_tie_stop },
        )
        assertTrue(
            all.getValue(nextMeasure.note_id).tie!!.let { it.is_tie_stop && !it.is_tie_start },
        )
        listOf(first, second, third, nextMeasure).forEach { note ->
            assertEquals(group, all.getValue(note.note_id).tie?.tie_group_id)
        }
        assertTrue(
            ScoreSemantics.validate(s3).none { it.severity == IssueSeverity.ERROR },
            "跨小节四音延音链不应引入乐理错误：${ScoreSemantics.validate(s3)}",
        )

        // 已连出延音线的起点、已属于延音线的终点都不能再连一次。
        assertNotNull(ProofreadingEdits.addTieBlockReason(s3, first.note_id, nextMeasure.note_id))
        assertNotNull(ProofreadingEdits.addTieBlockReason(s3, first.note_id, second.note_id))

        val cleared = assertNotNull(ProofreadingEdits.deleteTie(s3, group))
        assertTrue(
            cleared.measures.flatMap { it.voices }.flatMap { it.events }.all { it.tie == null },
            "删除延音线要清除整条链，不能留下半截",
        )
        assertTrue(
            ScoreSemantics.validate(cleared).none { it.severity == IssueSeverity.ERROR },
            "删掉整条延音链后不应有悬挂引用：${ScoreSemantics.validate(cleared)}",
        )
        assertNull(ProofreadingEdits.deleteTie(cleared, group))
        assertNull(ProofreadingEdits.deleteTie(cleared, " "))
        assertNull(ProofreadingEdits.deleteTie(cleared, "tie-unknown"))
    }

    @Test
    fun deleteTieLinkSplitsMiddleIntoTwoValidChainsAndRoundTrips() {
        val score = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val first = score.measures[0].voices[0].events.filter { !it.is_rest }[0]
        val second = score.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val third = score.measures[0].voices[0].events.filter { !it.is_rest }[2]
        val nextMeasure = score.measures[1].voices[0].events.first()
        val s1 = assertNotNull(ProofreadingEdits.addTie(score, first.note_id, second.note_id))
        val s2 = assertNotNull(ProofreadingEdits.addTie(s1, second.note_id, third.note_id))
        val s3 = assertNotNull(ProofreadingEdits.addTie(s2, third.note_id, nextMeasure.note_id))
        val withRight = assertNotNull(
            ProofreadingEdits.applyRightHandFingering(s3, first.note_id, "p"),
        )
        val group = withRight.measures[0].voices[0].events
            .first { it.note_id == first.note_id }.tie!!.tie_group_id

        assertEquals(
            listOf(
                TieLink(first.note_id, second.note_id),
                TieLink(second.note_id, third.note_id),
                TieLink(third.note_id, nextMeasure.note_id),
            ),
            ProofreadingEdits.tieLinks(withRight, group),
        )
        assertTrue(ProofreadingEdits.tieLinks(withRight, "tie-unknown").isEmpty())
        assertTrue(ProofreadingEdits.tieLinks(withRight, " ").isEmpty())

        val split = assertNotNull(
            ProofreadingEdits.deleteTieLink(withRight, second.note_id, third.note_id),
        )
        assertEquals(withRight.score_revision + 1, split.score_revision)
        val all = split.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
        val firstAfter = all.getValue(first.note_id)
        val secondAfter = all.getValue(second.note_id)
        val thirdAfter = all.getValue(third.note_id)
        val nextAfter = all.getValue(nextMeasure.note_id)
        assertTrue(firstAfter.tie!!.let { it.is_tie_start && !it.is_tie_stop })
        assertTrue(secondAfter.tie!!.let { !it.is_tie_start && it.is_tie_stop })
        assertEquals(group, firstAfter.tie!!.tie_group_id)
        assertEquals(group, secondAfter.tie!!.tie_group_id)
        val suffixGroup = thirdAfter.tie!!.tie_group_id
        assertTrue(thirdAfter.tie!!.let { it.is_tie_start && !it.is_tie_stop })
        assertTrue(nextAfter.tie!!.let { !it.is_tie_start && it.is_tie_stop })
        assertTrue(nextAfter.tie!!.tie_group_id.isNotBlank())
        assertEquals(suffixGroup, nextAfter.tie!!.tie_group_id)
        assertNotEquals(group, suffixGroup)
        assertEquals(1, ProofreadingEdits.tieLinks(split, group).size)
        assertEquals(1, ProofreadingEdits.tieLinks(split, suffixGroup).size)
        assertEquals("p", firstAfter.right_finger, "断开连接不应改动起点右手")
        assertEquals(withRight.measures[0].voices[0].events[0].duration_tick, firstAfter.duration_tick)
        assertTrue(
            ScoreSemantics.validate(split).none { it.severity == IssueSeverity.ERROR },
            "断开中间一段后两条链都应合法：${ScoreSemantics.validate(split)}",
        )

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(split).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reparsedNotes = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }.associateBy { it.note_id }
        assertTrue(reparsedNotes.getValue(first.note_id).tie?.is_tie_start == true)
        assertTrue(reparsedNotes.getValue(second.note_id).tie?.is_tie_stop == true)
        assertTrue(reparsedNotes.getValue(third.note_id).tie?.is_tie_start == true)
        assertTrue(reparsedNotes.getValue(nextMeasure.note_id).tie?.is_tie_stop == true)
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.severity == IssueSeverity.ERROR },
            "断开后导出再导入不应出现延音错误：${ScoreSemantics.validate(reparsed)}",
        )
    }

    @Test
    fun deleteTieLinkHandlesFirstLastAndRefusesNonAdjacentLinks() {
        val score = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val first = score.measures[0].voices[0].events.filter { !it.is_rest }[0]
        val second = score.measures[0].voices[0].events.filter { !it.is_rest }[1]
        val third = score.measures[0].voices[0].events.filter { !it.is_rest }[2]
        val nextMeasure = score.measures[1].voices[0].events.first()
        val s1 = assertNotNull(ProofreadingEdits.addTie(score, first.note_id, second.note_id))
        val s2 = assertNotNull(ProofreadingEdits.addTie(s1, second.note_id, third.note_id))
        val s3 = assertNotNull(ProofreadingEdits.addTie(s2, third.note_id, nextMeasure.note_id))
        val group = s3.measures[0].voices[0].events
            .first { it.note_id == first.note_id }.tie!!.tie_group_id

        assertNull(ProofreadingEdits.deleteTieLink(s3, first.note_id, first.note_id))
        assertNull(ProofreadingEdits.deleteTieLink(s3, first.note_id, third.note_id))
        assertNull(ProofreadingEdits.deleteTieLink(s3, first.note_id, nextMeasure.note_id))
        assertNull(ProofreadingEdits.deleteTieLink(s3, second.note_id, first.note_id))
        assertNull(ProofreadingEdits.deleteTieLink(s3, "missing", second.note_id))
        assertNull(ProofreadingEdits.deleteTieLink(s3, second.note_id, " "))

        // 断开最前一段：原起点变成普通音，后面三音另起一条链。
        val splitFirst = assertNotNull(
            ProofreadingEdits.deleteTieLink(s3, first.note_id, second.note_id),
        )
        val firstAll = splitFirst.measures.flatMap { it.voices }.flatMap { it.events }
            .associateBy { it.note_id }
        assertNull(firstAll.getValue(first.note_id).tie)
        assertTrue(
            firstAll.getValue(second.note_id).tie!!.let { it.is_tie_start && !it.is_tie_stop },
        )
        val newGroup = firstAll.getValue(second.note_id).tie!!.tie_group_id
        assertNotEquals(group, newGroup)
        assertTrue(
            firstAll.getValue(third.note_id).tie!!.let { it.is_tie_start && it.is_tie_stop },
        )
        assertTrue(firstAll.getValue(nextMeasure.note_id).tie!!.is_tie_stop)
        assertEquals(newGroup, firstAll.getValue(third.note_id).tie!!.tie_group_id)
        assertEquals(newGroup, firstAll.getValue(nextMeasure.note_id).tie!!.tie_group_id)
        assertEquals(2, ProofreadingEdits.tieLinks(splitFirst, newGroup).size)
        assertTrue(
            ScoreSemantics.validate(splitFirst).none { it.severity == IssueSeverity.ERROR },
            "断开最前一段后不应有错误：${ScoreSemantics.validate(splitFirst)}",
        )

        // 断开最后一段：终点变回普通音，前面三音仍是一条链。
        val splitLast = assertNotNull(
            ProofreadingEdits.deleteTieLink(s3, third.note_id, nextMeasure.note_id),
        )
        val lastAll = splitLast.measures.flatMap { it.voices }.flatMap { it.events }
            .associateBy { it.note_id }
        assertTrue(lastAll.getValue(first.note_id).tie!!.is_tie_start)
        assertTrue(lastAll.getValue(second.note_id).tie!!.let { it.is_tie_start && it.is_tie_stop })
        assertTrue(
            lastAll.getValue(third.note_id).tie!!.let { !it.is_tie_start && it.is_tie_stop },
        )
        assertNull(lastAll.getValue(nextMeasure.note_id).tie)
        assertEquals(2, ProofreadingEdits.tieLinks(splitLast, group).size)
        assertTrue(
            ScoreSemantics.validate(splitLast).none { it.severity == IssueSeverity.ERROR },
            "断开最后一段后不应有错误：${ScoreSemantics.validate(splitLast)}",
        )
    }

    @Test
    fun addTieRefusesRestsWrongOrderDifferentPitchSpellingAndVoices() {
        val score = MusicXmlScoreParser().parse(
            tieEditingXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val measure0 = score.measures[0]
        val sounding = measure0.voices[0].events.filter { !it.is_rest }
        val first = sounding[0]
        val second = sounding[1]
        val third = sounding[2]
        val rest = measure0.voices[0].events.first { it.is_rest }
        val nextMeasure = score.measures[1].voices[0].events.first()

        assertNotNull(ProofreadingEdits.addTieBlockReason(score, first.note_id, first.note_id))
        val reverse = assertNotNull(ProofreadingEdits.addTieBlockReason(score, second.note_id, first.note_id))
        assertTrue(reverse.contains("之后"), "反序应提示终点在起点之后：$reverse")
        val restReason = assertNotNull(ProofreadingEdits.addTieBlockReason(score, first.note_id, rest.note_id))
        assertTrue(restReason.contains("休止符"), "休止符结点应被拒绝：$restReason")
        assertNotNull(ProofreadingEdits.addTieBlockReason(score, rest.note_id, first.note_id))
        assertNull(ProofreadingEdits.addTie(score, first.note_id, rest.note_id))
        assertNotNull(ProofreadingEdits.addTieBlockReason(score, first.note_id, third.note_id))
        assertNotNull(ProofreadingEdits.addTieBlockReason(score, first.note_id, nextMeasure.note_id))

        // 发声音高不同
        val differentPitch = score.copy(
            measures = score.measures.mapIndexed { index, measure ->
                if (index != 1) {
                    measure
                } else {
                    measure.copy(
                        voices = measure.voices.map { voice ->
                            voice.copy(
                                events = voice.events.map { event ->
                                    event.copy(pitch_midi = 49)
                                },
                            )
                        },
                    )
                }
            },
        )
        val pitchReason = assertNotNull(
            ProofreadingEdits.addTieBlockReason(differentPitch, first.note_id, nextMeasure.note_id),
        )
        assertTrue(pitchReason.contains("相同音高"), "不同音高应被拒绝：$pitchReason")

        // 发声音高相同（仍为 48）但书写音高 D♭ 与 C 不同
        val differentSpelling = score.copy(
            measures = score.measures.mapIndexed { index, measure ->
                if (index != 0) {
                    measure
                } else {
                    measure.copy(
                        voices = measure.voices.map { voice ->
                            voice.copy(
                                events = voice.events.map { event ->
                                    if (event.note_id == second.note_id) {
                                        event.copy(step = PitchStep.D, alter = -1)
                                    } else {
                                        event
                                    }
                                },
                            )
                        },
                    )
                }
            },
        )
        val spellingReason = assertNotNull(
            ProofreadingEdits.addTieBlockReason(differentSpelling, first.note_id, second.note_id),
        )
        assertTrue(spellingReason.contains("书写音高"), "异名同音不能用延音线：$spellingReason")

        // 装饰音不作端点
        val graceSecond = score.copy(
            measures = score.measures.mapIndexed { index, measure ->
                if (index != 0) {
                    measure
                } else {
                    measure.copy(
                        voices = measure.voices.map { voice ->
                            voice.copy(
                                events = voice.events.map { event ->
                                    if (event.note_id == second.note_id) event.copy(is_grace = true) else event
                                },
                            )
                        },
                    )
                }
            },
        )
        assertNotNull(ProofreadingEdits.addTieBlockReason(graceSecond, first.note_id, second.note_id))

        // 把第二个 C4 移到另一声部
        val movedVoice = measure0.voices[0].copy(
            voice_index = 1,
            events = listOf(second.copy(voice_index = 1)),
        )
        val remainingVoice = measure0.voices[0].copy(
            events = measure0.voices[0].events.filter { it.note_id != second.note_id },
        )
        val differentVoice = score.copy(
            measures = score.measures.mapIndexed { index, measure ->
                if (index != 0) measure else measure.copy(voices = listOf(remainingVoice, movedVoice))
            },
        )
        val voiceReason = assertNotNull(
            ProofreadingEdits.addTieBlockReason(differentVoice, first.note_id, second.note_id),
        )
        assertTrue(voiceReason.contains("声部"), "跨声部不能连延音线：$voiceReason")
        assertNull(ProofreadingEdits.addTie(differentVoice, first.note_id, second.note_id))
    }

    @Test
    fun issueTargetPrefersNoteThenFallsBackToMeasure() {
        val score = MusicXmlScoreParser().parse(
            fourMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val eventIds = score.measures
            .flatMap { measure -> measure.voices.flatMap { it.events } }
            .map { it.note_id }
            .toSet()
        val firstNoteId = score.measures[0].voices[0].events[0].note_id

        // 点名了音符：选中那个音，小节号顺手带上。
        assertEquals(
            IssueTarget(firstNoteId, 0),
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.MEASURE_DURATION_MISMATCH, "时长不符", 0, firstNoteId, null),
                eventIds,
                score.measures.size,
            ),
        )
        // 只有小节号（MEASURE_DURATION_MISMATCH 的常见形态）：回退到该小节。
        assertEquals(
            IssueTarget(null, 2),
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.MEASURE_DURATION_MISMATCH, "时长不符", 2, null, null),
                eventIds,
                score.measures.size,
            ),
        )
        // note_id 已不在当前乐谱里（例如音符被删）：回退到小节。
        assertEquals(
            IssueTarget(null, 1),
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.TIE_PITCH_MISMATCH, "延音音高不一致", 1, "n0-0-0", null),
                eventIds,
                score.measures.size,
            ),
        )
        // 只有音符、没有小节号；小节号越界但音符还在：仍能选中音符。
        assertEquals(
            IssueTarget(firstNoteId, 0),
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.TIE_PITCH_MISMATCH, "延音音高不一致", null, firstNoteId, null),
                eventIds,
                score.measures.size,
            ),
        )
        assertEquals(
            IssueTarget(firstNoteId, 0),
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.TIE_PITCH_MISMATCH, "延音音高不一致", 99, firstNoteId, null),
                eventIds,
                score.measures.size,
            ),
        )
        // 两者都没有或都不命中：没有定位目标。
        assertNull(
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.TIE_PITCH_MISMATCH, "延音音高不一致", null, null, null),
                eventIds,
                score.measures.size,
            ),
        )
        assertNull(
            issueTarget(
                Issue(IssueSeverity.ERROR, IssueCodes.TIE_PITCH_MISMATCH, "延音音高不一致", 99, null, null),
                eventIds,
                score.measures.size,
            ),
        )
    }

    @Test
    fun tripletDurationChoicesEditNineEighthsIntoTripletsAndRoundTrip() {
        // 模拟 OMR 把 3/4 小节里的 9 个三连音八分读成 9 个普通八分（小节超长 2160 tick）。
        val xml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("""<score-partwise version="4.0"><part-list>""")
            append("""<score-part id="P1"><part-name>Guitar</part-name></score-part>""")
            append("""</part-list><part id="P1"><measure number="1"><attributes>""")
            append("""<divisions>2</divisions><time><beats>3</beats><beat-type>4</beat-type></time>""")
            append("""<clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>""")
            append("""</attributes>""")
            val pitches = listOf(
                Triple("E", 4, 0), Triple("B", 3, 0), Triple("G", 3, 0),
                Triple("G", 4, 0), Triple("B", 3, 0), Triple("G", 3, 0),
                Triple("B", 4, 0), Triple("B", 3, 0), Triple("G", 3, 0),
            )
            for ((step, octave, _) in pitches) {
                append("""<note><pitch><step>$step</step><octave>$octave</octave></pitch>""")
                append("""<duration>1</duration><voice>1</voice><type>eighth</type></note>""")
            }
            append("""</measure></part></score-partwise>""")
        }
        val score = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(480, score.ticks_per_quarter)
        assertTrue(
            ScoreSemantics.validate(score).any { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "9 plain eighths in 3/4 must be overlong: ${ScoreSemantics.validate(score)}",
        )

        val triplets = ProofreadingEdits.tripletDurationChoices(score.ticks_per_quarter)
        assertEquals(listOf(40L, 80L, 160L, 320L, 640L), triplets.map { it.ticks })
        assertEquals(
            listOf("三连音1/32", "三连音1/16", "三连音1/8", "三连音1/4", "三连音1/2"),
            triplets.map { it.label },
        )
        assertTrue(ProofreadingEdits.tripletDurationChoices(500).isEmpty(), "每拍 tick 不能被 3 整除以无三连音候选")
        // 标准时值与前后步进不变；三连音时值有独立中文名，非标准时值退回拍数（不显示 tick）。
        assertEquals("1/8", ProofreadingEdits.durationLabel(240, 480))
        assertEquals("三连音1/8", ProofreadingEdits.durationLabel(160, 480))
        assertEquals("三连音1/4", ProofreadingEdits.durationLabel(320, 480))
        assertEquals("0.32 拍", ProofreadingEdits.durationLabel(160, 500))
        assertEquals(360L, ProofreadingEdits.adjacentDuration(480, 480, -1))
        assertEquals(720L, ProofreadingEdits.adjacentDuration(480, 480, 1))

        val ids = score.measures.first().voices.first().events.map { it.note_id }
        var edited = score
        for (id in ids) {
            edited = requireNotNull(ProofreadingEdits.setNoteDuration(edited, id, 160L)) { "应能改成 160 tick：$id" }
        }
        val events = edited.measures.first().voices.first().events
        assertEquals(ids.size, events.size)
        assertTrue(events.all { it.duration_tick == 160L })
        assertEquals((0 until ids.size).map { it * 160L }, events.map { it.onset_tick })
        assertEquals(1440L, edited.measures.first().duration_ticks)
        assertTrue(
            ScoreSemantics.validate(edited).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "三连音时值合计 1440 tick = 3/4：${ScoreSemantics.validate(edited)}",
        )

        val exported = MusicXmlWriter.write(edited)
        assertTrue(exported.contains("<time-modification>"), "160 tick 应导出为三连音记号")
        assertTrue(exported.contains("<actual-notes>3</actual-notes>"))
        assertTrue(exported.contains("<normal-notes>2</normal-notes>"))
        val reparsed = MusicXmlScoreParser().parse(exported.encodeToByteArray(), ScoreFormat.MUSICXML)
        val reparsedEvents = reparsed.measures.first().voices.first().events
        assertEquals(ids.size, reparsedEvents.size)
        assertTrue(reparsedEvents.all { it.duration_tick == 160L })
        assertEquals(1440L, reparsed.measures.first().duration_ticks)
        assertTrue(ScoreSemantics.validate(reparsed).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH })
    }

    @Test
    fun setHarmonyValidatesReplacesAndRoundTrips() {
        val parsed = MusicXmlScoreParser().parse(
            fourMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertNull(ProofreadingEdits.harmonyAt(parsed, 0, 0L))

        val written = assertNotNull(
            ProofreadingEdits.setHarmony(
                score = parsed,
                measureIndex = 0,
                tickInMeasure = 0L,
                rootStep = PitchStep.F,
                rootAlter = 1,
                kind = "half-diminished",
                bassStep = PitchStep.E,
                bassAlter = 0,
            ),
        )
        assertEquals(parsed.score_revision + 1, written.score_revision)
        val mark = assertNotNull(ProofreadingEdits.harmonyAt(written, 0, 0L))
        assertEquals("F#m7b5/E", mark.text, "显示名与 MusicXML 导入共用同一份拼写规则")
        assertEquals(PitchStep.F, mark.root_step)
        assertEquals(1, mark.root_alter)
        assertEquals("half-diminished", mark.kind)
        assertEquals(PitchStep.E, mark.bass_step)
        assertEquals(0, mark.bass_alter)
        assertEquals(parsed.measures, written.measures, "只改和弦标记，不改事件/小节")
        assertEquals(parsed.slurs, written.slurs)
        assertEquals(parsed.unparsed_nodes, written.unparsed_nodes)

        val same = assertNotNull(
            ProofreadingEdits.setHarmony(
                written, 0, 0L, PitchStep.F, 1, "half-diminished", bassStep = PitchStep.E, bassAlter = 0,
            ),
        )
        assertEquals(written, same, "完全相同的和弦不升 revision")
        assertTrue(same === written, "无操作原样返回同一个对象")

        val replaced = assertNotNull(
            ProofreadingEdits.setHarmony(written, 0, 0L, PitchStep.C, 0, "major"),
        )
        assertEquals(1, replaced.harmonies.size, "同一小节/onset 覆盖旧和弦")
        assertEquals("C", assertNotNull(ProofreadingEdits.harmonyAt(replaced, 0, 0L)).text)
        assertEquals(written.score_revision + 1, replaced.score_revision)

        val secondBeat = assertNotNull(
            ProofreadingEdits.setHarmony(replaced, 0, 480L, PitchStep.A, 0, "minor", kindText = "min"),
        )
        assertEquals(listOf(0L, 480L), secondBeat.harmonies.map { it.tick_in_measure })
        assertEquals("Amin", assertNotNull(ProofreadingEdits.harmonyAt(secondBeat, 0, 480L)).text)
        assertTrue(secondBeat.harmonies.any { it.text == "C" }, "其它位置的和弦保持")

        val exported = MusicXmlWriter.write(secondBeat)
        val reparsed = MusicXmlScoreParser().parse(exported.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(secondBeat.harmonies, reparsed.harmonies, "人工写入的和弦导出再导入一致")
        assertTrue(exported.contains("<offset>480</offset>"))

        val removed = assertNotNull(ProofreadingEdits.deleteHarmony(secondBeat, 0, 480L))
        assertEquals(secondBeat.score_revision + 1, removed.score_revision)
        assertNull(ProofreadingEdits.harmonyAt(removed, 0, 480L))
        assertNotNull(ProofreadingEdits.harmonyAt(removed, 0, 0L), "只删指定 onset 的和弦")
        val removeAgain = assertNotNull(ProofreadingEdits.deleteHarmony(removed, 0, 480L))
        assertTrue(removeAgain === removed, "该处没有和弦时删除是无操作")

        assertNull(ProofreadingEdits.setHarmony(parsed, -1, 0L, PitchStep.C, 0, "major"))
        assertNull(ProofreadingEdits.setHarmony(parsed, 0, -1L, PitchStep.C, 0, "major"))
        assertNull(ProofreadingEdits.setHarmony(parsed, 0, parsed.measures[0].duration_ticks, PitchStep.C, 0, "major"))
        assertNull(ProofreadingEdits.setHarmony(parsed, 0, 0L, PitchStep.C, 3, "major"), "根音升降超界")
        assertNull(ProofreadingEdits.setHarmony(parsed, 0, 0L, PitchStep.C, 0, " "), "kind 不能为空")
        assertNull(
            ProofreadingEdits.setHarmony(parsed, 0, 0L, PitchStep.C, 0, "major", bassStep = PitchStep.E, bassAlter = 3),
            "低音升降超界",
        )
        assertNull(ProofreadingEdits.deleteHarmony(parsed, 99, 0L))
        assertNull(ProofreadingEdits.deleteHarmony(parsed, 0, parsed.measures[0].duration_ticks))
    }

    @Test
    fun changingOnlyTabFretFailsTabPitchCrossCheckUntilRestored() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val note = score.measures.flatMap { it.voices }.flatMap { it.events }.first { !it.is_rest }
        assertEquals(49, note.pitch_midi, "夹具第一个音是实际发声 C♯3")
        val good = ProofreadingEdits.applyManualFingering(score, note.note_id, null, 5, null, 4)
        assertNotNull(good)
        assertTrue(proofreadingIssues(good).none { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH },
            "5 弦 4 品与五线谱 C♯3 相符: ${proofreadingIssues(good).filter { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH }.map { it.message }}")

        val wrong = ProofreadingEdits.applyManualFingering(good, note.note_id, null, 5, null, 5)
        assertNotNull(wrong)
        val mismatches = proofreadingIssues(wrong).filter { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH }
        assertEquals(1, mismatches.size, "只把六线谱数字拖到 5 品后必须在校对页报出音高对不上")
        val issue = mismatches.single()
        assertEquals(IssueSeverity.ERROR, issue.severity)
        assertEquals(note.note_id, issue.note_id)
        assertTrue(issue.message.contains("5 弦 5 品"), issue.message)
        assertTrue(issue.message.contains("D3"), issue.message)
        assertTrue(issue.message.contains("C♯3"), issue.message)
        assertTrue(ScoreSemantics.validate(wrong).none { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH },
            "新校验不改变原本 validate 对导入/检查的口径")

        // 左右拖回 4 品：音高重新与五线谱相符，问题自动消失。
        val restored = ProofreadingEdits.applyManualFingering(wrong, note.note_id, null, 5, null, 4)
        assertNotNull(restored)
        assertTrue(proofreadingIssues(restored).none { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH })
    }

}
