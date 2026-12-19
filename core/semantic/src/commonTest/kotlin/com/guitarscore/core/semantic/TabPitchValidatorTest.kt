package com.guitarscore.core.semantic

import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Techniques
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R106：六线谱弦品与五线谱发声音高的交叉校验。
 * 音高用实际发声音高（标准定弦 5 弦 3 品 = C3，不是高八度记谱的 C4）。
 */
class TabPitchValidatorTest {
    private fun one(block: () -> com.guitarscore.contract.Event) =
        scoreOf(listOf(monophonicMeasure(0, block())))

    @Test
    fun matchingTabPositionProducesNoIssue() {
        val score = one { event("a", 0, midi = 48, stringId = 5, fret = 3) }
        assertTrue(ScoreSemantics.validateTabPitch(score).isEmpty())
    }

    @Test
    fun changedFretThatContradictsWrittenPitchIsAnError() {
        val score = one { event("a", 0, midi = 48, stringId = 5, fret = 4) }
        val issue = ScoreSemantics.validateTabPitch(score).single()
        assertEquals(IssueCodes.STRING_FRET_PITCH_MISMATCH, issue.code)
        assertEquals(IssueSeverity.ERROR, issue.severity)
        assertEquals(0, issue.measure_index)
        assertEquals("a", issue.note_id)
        assertTrue(issue.message.contains("5 弦 4 品"), issue.message)
        assertTrue(issue.message.contains("C♯3"), issue.message)
        assertTrue(issue.message.contains("C3"), issue.message)
        assertTrue(issue.message.contains("1 个半音"), issue.message)
        assertTrue(ScoreSemantics.validate(score).none { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH },
            "新校验不改变原有 validate 对导入/检查的既有口径")
    }

    @Test
    fun changingStringAtThePitchGivesTheNewStringSoundingPitch() {
        val score = one { event("a", 0, midi = 48, stringId = 2, fret = 3) }
        val issue = ScoreSemantics.validateTabPitch(score).single()
        assertTrue(issue.message.contains("2 弦 3 品"), issue.message)
        assertTrue(issue.message.contains("D4"), issue.message)
    }

    @Test
    fun capoRaisesTheSoundingPitchOfAnOpenString() {
        val base = one { event("a", 0, midi = 66, stringId = 1, fret = 0) }
        assertTrue(ScoreSemantics.validateTabPitch(base.copy(capo = 2)).isEmpty())
        assertTrue(ScoreSemantics.validateTabPitch(base.copy(capo = 0)).single().code ==
            IssueCodes.STRING_FRET_PITCH_MISMATCH)
    }

    @Test
    fun harmonicIsNotJudgedAsAPlainFrettedNote() {
        val harmonic = one {
            event("a", 0, midi = 76, stringId = 5, fret = 3).copy(
                techniques = Techniques(
                    harmonic = HarmonicTechnique(HarmonicKind.NATURAL, node = 12, left_fret = null, right_node = null),
                    tremolo = null, vibrato = null, barre = null, rasgueado = null, percussive = null, pizzicato = null,
                ),
            )
        }
        assertTrue(ScoreSemantics.validateTabPitch(harmonic).isEmpty())
    }

    @Test
    fun eventsWithoutBothTabFieldsAreSkipped() {
        val noFret = one { event("a", 0, midi = 48, stringId = 5) }
        val noString = one { event("a", 0, midi = 48, fret = 3) }
        assertTrue(ScoreSemantics.validateTabPitch(noFret).isEmpty())
        assertTrue(ScoreSemantics.validateTabPitch(noString).isEmpty())
    }

    @Test
    fun issuesAreSortedByMeasureThenNoteId() {
        val score = scoreOf(
            listOf(
                monophonicMeasure(0, event("b", 0, midi = 48, stringId = 5, fret = 4)),
                monophonicMeasure(1, event("a", 1, midi = 48, stringId = 5, fret = 5)),
            ),
        )
        val issues = ScoreSemantics.validateTabPitch(score)
        assertEquals(listOf("b", "a"), issues.map { it.note_id })
        assertEquals(listOf(0, 1), issues.map { it.measure_index })
    }
}
