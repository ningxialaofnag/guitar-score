package com.guitarscore.app.omr

import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 两小节各 4 个四分音符（C4 D4 E4 F4 / G4 A4 B4 C5），可带一个速度标记。 */
private fun quarterRunXml(tempo: Int? = null): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>playback preview</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    val names = listOf("C", "D", "E", "F", "G", "A", "B", "C")
    for (measure in 1..2) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) {
            append(
                """      <attributes>
        <divisions>1</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line></clef>
      </attributes>
""",
            )
            if (tempo != null) append("      <sound tempo=\"$tempo\"/>\n")
        }
        for (i in 0 until 4) {
            val octave = if (measure == 2 && i == 3) 5 else 4
            append(
                """      <note>
        <pitch><step>${names[(measure - 1) * 4 + i]}</step><octave>$octave</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>quarter</type>
      </note>
""",
            )
        }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

private fun parseScore(xml: String) =
    MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)

class ProofreadingPlaybackTest {

    @Test
    fun planFollowsEditedPitchAndScoreTempo() {
        val score = parseScore(quarterRunXml())
        val plan = proofreadingPlaybackPlan(score)
        assertEquals(8, plan.events.size)
        assertEquals(listOf(60, 62, 64, 65, 67, 69, 71, 72), plan.events.map { it.pitchMidi })
        assertEquals(listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5), plan.events.map { it.onsetSeconds })
        assertEquals(4.0, plan.totalSeconds, 1e-6)

        // 校对页改音高后再试听：同一套展开与播放计划，音高跟着改。
        val firstNoteId = score.measures.first().voices.first().events.first().note_id
        val edited = assertNotNull(ProofreadingEdits.transposeNote(score, firstNoteId, 2))
        val editedPlan = proofreadingPlaybackPlan(edited)
        assertEquals(8, editedPlan.events.size)
        assertEquals(62, editedPlan.events.first().pitchMidi)
        assertEquals(4.0, editedPlan.totalSeconds, 1e-6)

        // 速度标记沿用谱面：60 BPM 下每个四分音符 1 秒。
        val slowPlan = proofreadingPlaybackPlan(parseScore(quarterRunXml(tempo = 60)))
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0), slowPlan.events.map { it.onsetSeconds })
        assertEquals(8.0, slowPlan.totalSeconds, 1e-6)
    }

    @Test
    fun restsStayInPlanWithoutPitch() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes>
                    <divisions>1</divisions>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line></clef>
                  </attributes>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
                  <note><rest/><duration>1</duration><voice>1</voice><type>quarter</type></note>
                  <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val plan = proofreadingPlaybackPlan(parseScore(xml))
        assertEquals(3, plan.events.size)
        assertEquals(listOf(false, true, true), plan.events.map { it.isRest })
        assertEquals(listOf(60, null, null), plan.events.map { it.pitchMidi })
        assertEquals(listOf(0.0, 0.5, 1.0), plan.events.map { it.onsetSeconds })
        assertEquals(2.0, plan.totalSeconds, 1e-6)
    }

    @Test
    fun planCanStartFromSelectedNote() {
        val score = parseScore(quarterRunXml())
        val ids = score.measures.flatMap { m -> m.voices.flatMap { v -> v.events.map { it.note_id } } }
        assertEquals(8, ids.size)

        // 选第 3 个音（E4）：只保留从它开始的 6 个音，时间从 0 重新起算、总时长 3.0 s。
        val fromThird = proofreadingPlaybackPlan(score, ids[2])
        assertEquals(listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5), fromThird.events.map { it.onsetSeconds })
        assertEquals(listOf(64, 65, 67, 69, 71, 72), fromThird.events.map { it.pitchMidi })
        assertEquals(3.0, fromThird.totalSeconds, 1e-6)

        // 选最后一个音：只剩一个事件，总时长 0.5 s。
        val fromLast = proofreadingPlaybackPlan(score, ids[7])
        assertEquals(1, fromLast.events.size)
        assertEquals(0.0, fromLast.events.single().onsetSeconds, 1e-9)
        assertEquals(0.5, fromLast.totalSeconds, 1e-6)

        // 速度仍按谱面：60 BPM 下从第 3 个音起，每音 1 秒。
        val slowFromThird = proofreadingPlaybackPlan(parseScore(quarterRunXml(tempo = 60)), ids[2])
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0), slowFromThird.events.map { it.onsetSeconds })
        assertEquals(6.0, slowFromThird.totalSeconds, 1e-6)

        // 找不到该音（例如刚删掉）：退回整首，不抛错。
        val missing = proofreadingPlaybackPlan(score, "n1-9-9")
        assertEquals(8, missing.events.size)
        assertEquals(4.0, missing.totalSeconds, 1e-6)
    }

    @Test
    fun selectedRestFallsBackToWholePlan() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes>
                    <divisions>1</divisions>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line></clef>
                  </attributes>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type></note>
                  <note><rest/><duration>1</duration><voice>1</voice><type>quarter</type></note>
                  <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val score = parseScore(xml)
        val ids = score.measures.flatMap { m -> m.voices.flatMap { v -> v.events.map { it.note_id } } }
        val fromRest = proofreadingPlaybackPlan(score, ids[1])
        assertEquals(3, fromRest.events.size)
        assertEquals(listOf(0.0, 0.5, 1.0), fromRest.events.map { it.onsetSeconds })
        assertEquals(2.0, fromRest.totalSeconds, 1e-6)
    }

    @Test
    fun unplayableJumpLoopFailsInsteadOfHanging() {
        val score = parseScore(quarterRunXml())
        val looped = score.copy(
            playback_map = PlaybackStructure(
                repeats = emptyList(),
                voltas = emptyList(),
                jumps = listOf(
                    Jump(
                        kind = JumpKind.DC,
                        from_measure_index = 0,
                        target_measure_index = 0,
                        fine_measure_index = null,
                        coda_measure_index = null,
                    ),
                ),
            ),
        )
        val result = runCatching { proofreadingPlaybackPlan(looped) }
        assertTrue(result.isFailure, "自跳转的死循环应抛错，由试听行显示失败提示而不是卡住")
    }
}
