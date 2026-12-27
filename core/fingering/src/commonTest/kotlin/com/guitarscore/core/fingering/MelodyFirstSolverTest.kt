package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 路线 §4.2–4.3 阶段 C 的集成测试（F-02）。
 *
 * 锁住：旋律 4b 破坏分 × 权重确实进入契约 `melody` 代价；权重 0 / 关闭时决策与原
 * 束搜索一致；声部语境默认关闭但可显式开启（角色进入空弦代价）。
 */
class MelodyFirstSolverTest {

    private val settings = BeamSearchSettings(maxCandidates = 1, timeBudgetMs = 5_000)

    private fun singleEvent(
        midi: Int,
        durationMs: Double = 500.0,
        voice: Int? = null,
        staff: Int? = null,
    ): FingeringProblem = FingeringProblem(
        chords = listOf(
            FingeringChord(
                onsetMs = 0.0,
                durationMs = durationMs,
                measureIndex = 0,
                chordId = null,
                notes = listOf(
                    FingeringNote(
                        noteId = "n0-0",
                        linearIndex = 0,
                        midi = midi,
                        voiceIndex = voice,
                        staffIndex = staff,
                    ),
                ),
            ),
        ),
    )

    @Test
    fun melodyDeviationIsChargedUnderTheMelodyCostField() {
        // E4 长音（2 拍）：阶段 B 的首选是按弦（长音空弦 −0.06+0.12=+0.06），
        // 但现行软代价仍偏好空弦（空弦 0.0144 + 惩罚 0.005×2.25 < 按弦 0.036）。
        val problem = singleEvent(64, durationMs = 2_000.0)
        val plan = MelodyLinePlanner().plan(problem)
        assertEquals(2 to 5, plan.steps[0].preferred?.let { it.stringNumber to it.fret })
        val result = BeamFingeringSolver().solve(problem, settings)
        val primary = result.candidates.single()
        val note = primary.notes.single()
        assertEquals(1 to 0, note.stringNumber to note.fret, "默认权重下仍选空弦")
        val expectedPenalty =
            (MelodyLinePlanner.DEVIATION_PER_FRET * 5 + MelodyLinePlanner.DEV_STRING_CHANGE) *
                MelodyLinePlanner.DEFAULT_DEVIATION_WEIGHT
        assertEquals(expectedPenalty, primary.stepCosts.single().melody, 1e-9)
        val diagnostics = assertNotNull(result.diagnostics)
        assertEquals(listOf(0), diagnostics.melodyRelaxedSteps)
        assertEquals(2.25, diagnostics.melodyDeviationTotal, 1e-9)
        assertEquals(primary.totalCost, diagnostics.costTotals!!.total, 1e-9)
    }

    @Test
    fun largeWeightFollowsTheMelodyPreferredPlacement() {
        val problem = singleEvent(64, durationMs = 2_000.0)
        val result = BeamFingeringSolver(melodyDeviationWeight = 1.0).solve(problem, settings)
        val note = result.candidates.single().notes.single()
        assertEquals(2 to 5, note.stringNumber to note.fret, "权重足够大时应改用阶段 B 首选档")
        assertEquals(0.0, result.candidates.single().stepCosts.single().melody, 1e-9)
        assertEquals(emptyList(), assertNotNull(result.diagnostics).melodyRelaxedSteps)
    }

    @Test
    fun disablingMelodyFirstRestoresTheOriginalChoiceAndZeroMelodyLineCost() {
        val problem = singleEvent(64, durationMs = 2_000.0)
        val off = BeamFingeringSolver(useMelodyFirst = false).solve(problem, settings)
        val offNote = off.candidates.single().notes.single()
        assertEquals(1 to 0, offNote.stringNumber to offNote.fret)
        assertEquals(0.0, off.candidates.single().stepCosts.single().melody, 1e-9)
        val zeroWeight = BeamFingeringSolver(melodyDeviationWeight = 0.0).solve(problem, settings)
        assertEquals(
            off.candidates.single().assignmentSignature(),
            zeroWeight.candidates.single().assignmentSignature(),
            "权重 0 与关闭旋律优先应得到同一条指法",
        )
        assertEquals(0.0, zeroWeight.candidates.single().stepCosts.single().melody, 1e-9)
    }

    @Test
    fun voiceContextIsOptionalAndAddsMelodyRoleToOpenStringCost() {
        // 短音 E4 单音：单声部 → 旋律声部；默认声部语境关闭，开启后空弦音色多付 melodyExtra。
        val problem = singleEvent(64, voice = 0, staff = 0)
        val plain = BeamFingeringSolver().solve(problem, settings).candidates.single()
        val voiced = BeamFingeringSolver(useVoiceContext = true).solve(problem, settings).candidates.single()
        assertEquals(1 to 0, plain.notes.single().stringNumber to plain.notes.single().fret)
        assertEquals(1 to 0, voiced.notes.single().stringNumber to voiced.notes.single().fret)
        val openStraight = plain.stepCosts.single().position
        val openMelody = voiced.stepCosts.single().position
        assertTrue(openMelody > openStraight, "旋律角色的空弦音色应更贵：$openMelody vs $openStraight")
        assertEquals(
            0.12 * 0.10,
            openMelody - openStraight,
            1e-9,
            "差额 = 空弦权重 0.12 × melodyExtra 0.10",
        )
    }
}
