package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.VibratoTechnique
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 路线 H-15：需要揉弦（vibrato）的音不得为空弦。
 *
 * 锁住三层：引擎入参旗标、候选生成过滤（含唯一空弦时按无解处理）、
 * 以及契约 `LinearEvent.source_event.techniques` 到 `FingeringProblem` 的接线。
 */
class VibratoConstraintTest {

    private val settings = BeamSearchSettings(maxCandidates = 1, timeBudgetMs = 5_000)

    private fun single(
        midi: Int,
        vibrato: Boolean,
    ): FingeringProblem = FingeringProblem(
        chords = listOf(
            FingeringChord(
                onsetMs = 0.0,
                durationMs = 500.0,
                measureIndex = 0,
                chordId = null,
                notes = listOf(
                    FingeringNote(
                        noteId = "n0-0",
                        linearIndex = 0,
                        midi = midi,
                        vibrato = vibrato,
                    ),
                ),
            ),
        ),
    )

    private fun techniquesWithVibrato(): Techniques = Techniques(
        harmonic = null,
        tremolo = null,
        vibrato = VibratoTechnique(depth = 0.5, rate = 5.5),
        barre = null,
        rasgueado = null,
        percussive = null,
        pizzicato = null,
    )

    @Test
    fun vibratoNoteSkipsTheOpenStringAndUsesTheStoppedPosition() {
        // E4 有 1 弦空弦与 2 弦 5 品等落位；无揉弦时默认偏好空弦，有揉弦时必须离开空弦。
        val plain = BeamFingeringSolver().solve(single(64, vibrato = false), settings)
        assertEquals(1, plain.candidates.single().notes.single().stringNumber)
        assertEquals(0, plain.candidates.single().notes.single().fret)

        val vibrato = BeamFingeringSolver().solve(single(64, vibrato = true), settings)
        val note = vibrato.candidates.single().notes.single()
        assertEquals(2, note.stringNumber)
        assertEquals(5, note.fret)
        assertTrue(vibrato.unsolvable.isEmpty())
        assertEquals(
            0.0,
            vibrato.candidates.single().stepCosts.single().melody,
            1e-9,
            "旋律首选档也应遵守 H-15，不能再把空弦当首选",
        )
    }

    @Test
    fun vibratoNoteWithOnlyAnOpenStringIsReportedUnsolvable() {
        // E2 在标准定弦上只有 6 弦空弦一个落位；不得为了有解而退回空弦。
        val plain = BeamFingeringSolver().solve(single(40, vibrato = false), settings)
        assertEquals(6, plain.candidates.single().notes.single().stringNumber)
        assertEquals(0, plain.candidates.single().notes.single().fret)

        val vibrato = BeamFingeringSolver().solve(single(40, vibrato = true), settings)
        assertTrue(vibrato.candidates.isEmpty(), "揉弦音不能以空弦作为退路")
        assertEquals(1, vibrato.unsolvable.size)
    }

    @Test
    fun contractTimelineCarriesVibratoIntoTheProblem() {
        val event = ContractTimelineFixture.note(
            noteId = "v1",
            measureIndex = 0,
            onsetTick = 0,
            durationTick = 480,
            midi = 64,
            techniques = techniquesWithVibrato(),
        )
        val result = FingeringSolverImpl().solve(
            ContractTimelineFixture.timeline(listOf(event)),
            FakeKbHandle(),
            SolveOptions(beam_width = 64, max_candidates = 1, time_budget_ms = 5_000),
        )
        val assignment = assertNotNull(result.candidates.single().assignments.singleOrNull())
        assertEquals(2, assignment.string_id, "源事件的 vibrato 必须传到引擎")
        assertEquals(5, assignment.fret)
    }

    @Test
    fun vibratoOnAPureTieStopAlsoForbidsTheHeldOpenString() {
        // 揉弦记在延音终点上时，被延音保持的源音同样不能是空弦。
        fun solve(stopVibrato: Boolean): FingeringResult {
            val start = ContractTimelineFixture.note(
                noteId = "t1",
                measureIndex = 0,
                onsetTick = 0,
                durationTick = 480,
                midi = 64,
                tieStart = true,
            )
            val stop = ContractTimelineFixture.note(
                noteId = "t2",
                measureIndex = 0,
                onsetTick = 480,
                durationTick = 480,
                midi = 64,
                tieStop = true,
                techniques = if (stopVibrato) techniquesWithVibrato() else null,
            )
            return FingeringSolverImpl().solve(
                ContractTimelineFixture.timeline(listOf(start, stop)),
                FakeKbHandle(),
                SolveOptions(beam_width = 64, max_candidates = 1, time_budget_ms = 5_000),
            )
        }

        val plain = solve(stopVibrato = false)
        val plainAssignment = plain.candidates.single().assignments.singleOrNull()
        assertEquals(1, plainAssignment?.string_id)
        assertEquals(0, plainAssignment?.fret)

        val vibrato = solve(stopVibrato = true)
        val assignment = vibrato.candidates.single().assignments.singleOrNull()
        assertEquals(2, assignment?.string_id, "延音终点上的揉弦必须回到源音")
        assertEquals(5, assignment?.fret)
        assertEquals(1, vibrato.candidates.single().assignments.size, "纯延音终点不产生第二条 assignment")
    }
}
