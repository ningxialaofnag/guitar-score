package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.Techniques
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 路线 H-16：泛音必须落在泛音点，自然泛音与人工泛音分开。
 *
 * 自然泛音：候选品位是触弦节点（12/7/5/4），实际发声 = 空弦音 + 节点音程。
 * 人工泛音：候选品位是左手按弦品，右手触弦节点单独记在 `harmonicNode`，
 * 实际发声 = 空弦音 + 左手品 + 节点音程。
 */
class HarmonicConstraintTest {

    private val settings = BeamSearchSettings(maxCandidates = 3, timeBudgetMs = 5_000)
    private val enumerator = FretCandidateEnumerator()

    private fun harmonics(
        kind: HarmonicKind,
        node: Int? = null,
        leftFret: Int? = null,
        rightNode: Int? = null,
    ): Techniques = Techniques(
        harmonic = HarmonicTechnique(
            kind = kind,
            node = node,
            left_fret = leftFret,
            right_node = rightNode,
        ),
        tremolo = null,
        vibrato = null,
        barre = null,
        rasgueado = null,
        percussive = null,
        pizzicato = null,
    )

    private fun single(midi: Int, harmonic: HarmonicTechnique?): FingeringProblem =
        FingeringProblem(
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
                            harmonic = harmonic,
                        ),
                    ),
                ),
            ),
        )

    @Test
    fun naturalHarmonicEnumeratesOnlyRealNodes() {
        // E4=64：5 弦（A2 + 7 品节点 +19）= 64；6 弦（E2 + 5 品节点 +24）= 64。
        // 1 弦空弦虽然是同一个音，却不是泛音，不能出现在候选里。
        val candidates = HarmonicCandidates.candidatesFor(
            enumerator,
            FingeringNote(
                noteId = "h1",
                linearIndex = 0,
                midi = 64,
                harmonic = HarmonicTechnique(HarmonicKind.NATURAL, null, null, null),
            ),
        )
        assertEquals(listOf(5 to 7, 6 to 5), candidates.map { it.stringNumber to it.fret })
        assertTrue(candidates.all { it.harmonicKind == HarmonicKind.NATURAL })
        assertEquals(64, candidates[0].soundingMidi)
        assertEquals(64, candidates[1].soundingMidi)
        assertEquals(listOf(7, 5), candidates.map { it.harmonicNode })
        assertTrue(candidates.none { it.isOpen }, "同音高的普通空弦不是泛音候选")
    }

    @Test
    fun naturalHarmonicNodeRestrictsTheCandidate() {
        val e4 = FingeringNote(
            noteId = "h1",
            linearIndex = 0,
            midi = 64,
            harmonic = HarmonicTechnique(HarmonicKind.NATURAL, 5, null, null),
        )
        assertEquals(
            listOf(6 to 5),
            HarmonicCandidates.candidatesFor(enumerator, e4).map { it.stringNumber to it.fret },
        )

        // 5 弦 7 品节点发 E4，但指定节点 12 时该位置不合法；E4 在 12 品节点上
        // 没有任何弦能发出（最高弦 E4+12=E5，最低弦 E2+12=E3），必须无解。
        val wrongNode = FingeringNote(
            noteId = "h2",
            linearIndex = 0,
            midi = 64,
            harmonic = HarmonicTechnique(HarmonicKind.NATURAL, 12, null, null),
        )
        assertTrue(HarmonicCandidates.candidatesFor(enumerator, wrongNode).isEmpty())
    }

    @Test
    fun invalidNaturalHarmonicNodeHasNoCandidates() {
        // 8 品不是自然泛音节点（音程 15 半音不在 12/19/24/28 里）。
        val note = FingeringNote(
            noteId = "h1",
            linearIndex = 0,
            midi = 64,
            harmonic = HarmonicTechnique(HarmonicKind.NATURAL, 8, null, null),
        )
        assertTrue(HarmonicCandidates.candidatesFor(enumerator, note).isEmpty())
    }

    @Test
    fun naturalHarmonicSolvesToTheNodeInsteadOfTheOpenString() {
        val result = BeamFingeringSolver().solve(
            single(64, HarmonicTechnique(HarmonicKind.NATURAL, null, null, null)),
            settings,
        )
        assertTrue(result.unsolvable.isEmpty())
        val positions = result.candidates.map { candidate ->
            val note = candidate.notes.single()
            note.stringNumber to note.fret
        }.toSet()
        assertTrue(positions.all { it in setOf(5 to 7, 6 to 5) }, "只能落在节点上：$positions")
        assertTrue(positions.isNotEmpty())
    }

    @Test
    fun naturalHarmonicThatCannotReachItsNodeIsUnsolvable() {
        val result = BeamFingeringSolver().solve(
            single(64, HarmonicTechnique(HarmonicKind.NATURAL, 12, null, null)),
            settings,
        )
        assertTrue(result.candidates.isEmpty(), "泛音节点不成立时不能退回普通按法")
        assertEquals(1, result.unsolvable.size)
    }

    @Test
    fun artificialHarmonicUsesLeftFretAndRightHandNode() {
        // 2 弦空弦 B3=59 + 左手 5 品 64 + 12 品节点 12 = 76（E5）。
        val candidates = HarmonicCandidates.candidatesFor(
            enumerator,
            FingeringNote(
                noteId = "a1",
                linearIndex = 0,
                midi = 76,
                harmonic = HarmonicTechnique(HarmonicKind.ARTIFICIAL, null, 5, 12),
            ),
        )
        assertEquals(listOf(2 to 5), candidates.map { it.stringNumber to it.fret })
        val candidate = candidates.single()
        assertEquals(12, candidate.harmonicNode, "人工泛音的品位是左手品，节点必须单独保留")
        assertEquals(76, candidate.soundingMidi)
        assertEquals(LeftFinger.INDEX, candidate.leftFinger, "5 品由食指按")
        assertEquals(HarmonicKind.ARTIFICIAL, candidate.harmonicKind)
    }

    @Test
    fun artificialHarmonicNode7UsesTheThirdPartial() {
        // 3 弦空弦 G3=55 + 左手 5 品 60 + 7 品节点 19 = 79（G5）。
        val candidates = HarmonicCandidates.candidatesFor(
            enumerator,
            FingeringNote(
                noteId = "a2",
                linearIndex = 0,
                midi = 79,
                harmonic = HarmonicTechnique(HarmonicKind.ARTIFICIAL, null, 5, 7),
            ),
        )
        assertEquals(listOf(3 to 5), candidates.map { it.stringNumber to it.fret })
        assertEquals(7, candidates.single().harmonicNode)
    }

    @Test
    fun artificialHarmonicWithoutNodeHasNoCandidates() {
        val candidates = HarmonicCandidates.candidatesFor(
            enumerator,
            FingeringNote(
                noteId = "a3",
                linearIndex = 0,
                midi = 76,
                harmonic = HarmonicTechnique(HarmonicKind.ARTIFICIAL, null, 5, null),
            ),
        )
        assertTrue(candidates.isEmpty(), "缺触弦节点时不能猜一个普通按法")
    }

    @Test
    fun artificialHarmonicSolvesToItsLeftFret() {
        val result = BeamFingeringSolver().solve(
            single(76, HarmonicTechnique(HarmonicKind.ARTIFICIAL, null, 5, 12)),
            settings,
        )
        assertTrue(result.unsolvable.isEmpty())
        val note = result.candidates.first().notes.single()
        assertEquals(2, note.stringNumber)
        assertEquals(5, note.fret)
    }

    @Test
    fun normalNoteStillEnumeratesTheOpenString() {
        val plain = BeamFingeringSolver().solve(single(64, null), settings)
        val note = plain.candidates.first().notes.single()
        assertEquals(1, note.stringNumber)
        assertEquals(0, note.fret)
    }

    @Test
    fun contractTimelineInfersNaturalNodeFromSourceFret() {
        val event = ContractTimelineFixture.note(
            noteId = "h1",
            measureIndex = 0,
            onsetTick = 0,
            durationTick = 480,
            midi = 76,
            existingFingering = Triple(1, 12, 1),
            techniques = harmonics(HarmonicKind.NATURAL),
        )
        val result = FingeringSolverImpl().solve(
            ContractTimelineFixture.timeline(listOf(event)),
            FakeKbHandle(),
            SolveOptions(beam_width = 64, max_candidates = 1, time_budget_ms = 5_000),
        )
        val assignment = assertNotNull(result.candidates.single().assignments.singleOrNull())
        assertEquals(1, assignment.string_id, "E5 的自然泛音在 1 弦 12 品节点")
        assertEquals(12, assignment.fret)
    }

    @Test
    fun contractTimelineInfersArtificialRightNodeFromPitch() {
        // 2 弦左手 5 品 = 64；目标音 76（E5）；差 12 个半音 → 右手 12 品节点。
        val event = ContractTimelineFixture.note(
            noteId = "a1",
            measureIndex = 0,
            onsetTick = 0,
            durationTick = 480,
            midi = 76,
            existingFingering = Triple(2, 5, 1),
            techniques = harmonics(HarmonicKind.ARTIFICIAL),
        )
        val result = FingeringSolverImpl().solve(
            ContractTimelineFixture.timeline(listOf(event)),
            FakeKbHandle(),
            SolveOptions(beam_width = 64, max_candidates = 1, time_budget_ms = 5_000),
        )
        val assignment = assertNotNull(result.candidates.single().assignments.singleOrNull())
        assertEquals(2, assignment.string_id)
        assertEquals(5, assignment.fret)
    }

    @Test
    fun harmonicMarkedOnAPureTieStopIsFilledBackToTheSource() {
        fun solve(stopHarmonic: Boolean): FingeringResult {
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
                techniques = if (stopHarmonic) harmonics(HarmonicKind.NATURAL) else null,
            )
            return FingeringSolverImpl().solve(
                ContractTimelineFixture.timeline(listOf(start, stop)),
                FakeKbHandle(),
                SolveOptions(beam_width = 64, max_candidates = 1, time_budget_ms = 5_000),
            )
        }

        val plain = solve(stopHarmonic = false)
        val plainAssignment = plain.candidates.single().assignments.singleOrNull()
        assertEquals(1, plainAssignment?.string_id)
        assertEquals(0, plainAssignment?.fret)

        val harmonic = solve(stopHarmonic = true)
        val assignment = harmonic.candidates.single().assignments.singleOrNull()
        assertNotNull(assignment)
        assertTrue(
            (assignment.string_id to assignment.fret) in setOf(5 to 7, 6 to 5),
            "延音终点上的泛音必须回填源音并限制在节点上：${assignment.string_id} 弦 ${assignment.fret} 品",
        )
        assertEquals(1, harmonic.candidates.single().assignments.size)
    }
}
