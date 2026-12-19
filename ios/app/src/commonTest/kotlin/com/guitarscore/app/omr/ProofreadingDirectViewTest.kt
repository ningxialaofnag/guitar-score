package com.guitarscore.app.omr

import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.omr.homr.HomrAutoRepairKind
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * B-1/B-2：校对页缩放档位与红标人话解释的纯函数口径。
 */
class ProofreadingDirectViewTest {

    private fun parse(notes: String, more: String = ""): Score {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes>
                    <divisions>1</divisions>
                    <key><fifths>0</fifths></key>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
                  </attributes>
                  $notes
                </measure>
                $more
              </part>
            </score-partwise>
        """.trimIndent()
        return MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
    }

    private fun quarter(): String =
        "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>" +
            "<voice>1</voice><type>quarter</type></note>"

    @Test
    fun fitWidthAndWholePageScaleFollowViewportAndPageSize() {
        assertEquals(900f / 1032f, directFitWidthScale(900f, 1032.0), 0.0001f)
        assertEquals(1f, directFitWidthScale(0f, 1032.0), 0.0001f)
        assertEquals(
            650f / 1376f,
            directWholePageScale(900f, 650f, 1032.0, 1376.0),
            0.0001f,
        )
        assertEquals(1f, directWholePageScale(0f, 0f, 1032.0, 1376.0), 0.0001f)
    }

    @Test
    fun scaleIsClampedAndLabelIsPercent() {
        assertEquals(0.25f, directClampViewScale(0.01f), 0.0001f)
        assertEquals(4f, directClampViewScale(99f), 0.0001f)
        assertEquals("100%", directViewScaleLabel(1f))
        assertEquals("150%", directViewScaleLabel(1.5f))
        assertEquals("25%", directViewScaleLabel(0.1f))
    }

    @Test
    fun beatTextDropsTrailingZeroesAndRoundsToTwoDecimals() {
        assertEquals("5", directBeatText(5.0))
        assertEquals("4.5", directBeatText(4.5))
        assertEquals("1.33", directBeatText(1.333))
        assertEquals("0.25", directBeatText(0.25))
    }

    @Test
    fun overfullMeasureExplainsActualRequiredAndDelta() {
        val score = parse(quarter().repeat(5))
        val issues = ScoreSemantics.validate(score)
            .filter { it.code == IssueCodes.MEASURE_DURATION_MISMATCH }
        assertEquals(1, issues.size)

        val explanation = explainDirectIssues(issues, score)
        assertNotNull(explanation)
        assertEquals("第 1 小节 · 整小节", explanation.location)
        assertEquals("实际 5 拍，4/4 要求 4 拍，多了 1 拍。", explanation.detail)
        assertTrue(explanation.fix.contains("多拍"))
        assertTrue(explanation.fix.contains("红线"))
        assertEquals(0, explanation.extraCount)
    }

    @Test
    fun shortMeasureExplainsMissingBeatAndRestFix() {
        val second = """
            <measure number="2">
              <attributes><divisions>1</divisions></attributes>
              ${quarter().repeat(3)}
            </measure>
        """.trimIndent()
        val score = parse(quarter().repeat(4), second)
        val issues = ScoreSemantics.validate(score)
            .filter { it.code == IssueCodes.MEASURE_DURATION_MISMATCH }
        assertEquals(1, issues.size)

        val explanation = explainDirectIssues(issues, score)
        assertNotNull(explanation)
        assertEquals("第 2 小节 · 整小节", explanation.location)
        assertEquals("实际 3 拍，4/4 要求 4 拍，少了 1 拍。", explanation.detail)
        assertTrue(explanation.fix.contains("少拍"))
        assertTrue(explanation.fix.contains("补休止"))
    }

    @Test
    fun noteLevelIssueNamesMeasureBeatAndFix() {
        val score = parse(quarter())
        val noteId = score.measures[0].voices[0].events[0].note_id
        val issue = Issue(
            severity = IssueSeverity.ERROR,
            code = IssueCodes.TIE_PITCH_MISMATCH,
            message = "synthetic tie mismatch",
            measure_index = 0,
            note_id = noteId,
            linear_index = null,
        )

        val explanation = explainDirectIssues(listOf(issue), score)
        assertNotNull(explanation)
        assertEquals("第 1 小节 · 第 1 拍", explanation.location)
        assertTrue(explanation.detail.contains("延音线"))
        assertTrue(explanation.fix.contains("同音高"))
    }

    @Test
    fun groupedIssuesReportExtraCount() {
        val score = parse(quarter())
        val noteId = score.measures[0].voices[0].events[0].note_id
        fun issue(code: String) = Issue(
            severity = IssueSeverity.ERROR,
            code = code,
            message = "synthetic",
            measure_index = 0,
            note_id = noteId,
            linear_index = null,
        )

        val explanation = explainDirectIssues(
            listOf(issue(IssueCodes.TIE_PITCH_MISMATCH), issue("STRING_FRET_CONFLICT")),
            score,
        )
        assertNotNull(explanation)
        assertEquals(1, explanation.extraCount)
        assertTrue(explanation.fix.contains("延音线"))
    }

    @Test
    fun eventPlaceNamesMeasureBeatAndPitchWithoutWritingNoteId() {
        val score = parse(quarter().repeat(2))
        val events = score.measures[0].voices[0].events
        val first = directEventPlace(score, events[0])
        val second = directEventPlace(score, events[1])
        assertEquals("第 1 小节 · 第 1 拍 · ${events[0].pitch_name}", first)
        assertEquals("第 1 小节 · 第 2 拍 · ${events[1].pitch_name}", second)
        assertTrue(!first.contains(events[0].note_id))
    }

    @Test
    fun tieLinkTextUsesTwoHumanReadableLocations() {
        val score = parse(quarter().repeat(2))
        val events = score.measures[0].voices[0].events
        val text = directTieLinkText(score, TieLink(events[0].note_id, events[1].note_id))
        assertEquals(
            "第 1 小节 · 第 1 拍 · C4 → 第 1 小节 · 第 2 拍 · C4",
            text,
        )
        assertTrue(text != null && !text.contains(events[0].note_id))
    }

    @Test
    fun measureDurationPopupSpeaksBeatsNotTicks() {
        val score = parse(quarter().repeat(4))
        val tpq = score.ticks_per_quarter.toLong()
        val text = directMeasureDurationText(score, 0, 3 * tpq, 4 * tpq)
        assertEquals("这一小节有 3 拍，4/4 拍号要求 4 拍。", text)
        assertTrue(!text.contains("tick"))
    }

    @Test
    fun directRenderUsesReadingDensityForLongScore() {
        val rests = (2..16).joinToString("\n") { number ->
            "<measure number=\"$number\">${quarter().repeat(4)}</measure>"
        }
        val score = parse(quarter().repeat(4), rests)
        val render = buildDirectRender(score)
        assertEquals(4, render.page?.systems?.size, "16 小节应按阅读密度排 4 行，而不是旧 PAGE 的 2 行")
    }

    @Test
    fun autoRepairDetailsAndBlockReasonsArePlainLanguage() {
        val ghost = directAutoRepairDetail(HomrAutoRepairKind.GHOST_VOICE, 3)
        val triplet = directAutoRepairDetail(HomrAutoRepairKind.TRIPLET_REARRANGE, 6)
        assertTrue(ghost.contains("重复") && !ghost.contains("voice"))
        assertTrue(triplet.contains("三连音") && !triplet.contains("divisions"))
        val reason = directReadableReason("延音线只能连同一 part、同一声部、同一谱表的音")
        assertTrue(!reason.contains("part"))
        assertEquals("找不到这一小节", directReadableReason("小节下标越界"))
    }
    @Test
    fun tabPitchMismatchExplainsBothSoundingPitchesAndHowToFix() {
        val score = parse(quarter())
        val noteId = score.measures[0].voices[0].events[0].note_id
        val issue = Issue(
            severity = IssueSeverity.ERROR,
            code = IssueCodes.STRING_FRET_PITCH_MISMATCH,
            message = "六线谱的 3 弦 6 品发出 C♯3，五线谱这个音是 C3，两处对不上（相差 1 个半音）。",
            measure_index = 0,
            note_id = noteId,
            linear_index = null,
        )
        val explanation = explainDirectIssues(listOf(issue), score)
        assertNotNull(explanation)
        assertEquals("第 1 小节 · 第 1 拍", explanation.location)
        assertTrue(explanation.detail.contains("3 弦 6 品") && explanation.detail.contains("C♯3"))
        assertTrue(explanation.fix.contains("六线谱数字拖到与五线谱同音"))
        assertTrue(explanation.fix.contains("确认保留"))
    }

}
