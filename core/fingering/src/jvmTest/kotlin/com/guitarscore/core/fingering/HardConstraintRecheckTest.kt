package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 校验器自检：硬约束重算必须**能红**。
 *
 * 如果 `HardConstraintRecheck` 对任何输入都返回空列表，「黄金集硬约束 0 违反」这句话就是
 * 空话。这里先把求解结果的一张 assignment 改坏，断言重算器确实抓到了。
 */
class HardConstraintRecheckTest {

    @Test
    fun recheckCatchesACorruptedFingering() {
        val piece = GoldenFixtures.load("sor-op60-no1-c-major")
        val raw = BeamFingeringSolver().solve(
            piece.problem,
            BeamSearchSettings(beamWidth = 64, maxCandidates = 1),
        )
        // T-0204：右手由后置 pass 负责，先补齐再交给契约级校验器。
        val result = raw.copy(
            candidates = raw.candidates.map { GoldenRightHandFixture.withRightHand(piece, it) },
        )
        assertTrue(HardConstraintRecheck(piece).violations(result).isEmpty(), "正常结果不应有违反")

        val corrupted = result.copy(
            candidates = result.candidates.map { candidate ->
                val index = candidate.notes.indexOfFirst { it.fret > 0 }
                check(index >= 0)
                candidate.copy(
                    notes = candidate.notes.mapIndexed { noteIndex, note ->
                        if (noteIndex == index) note.copy(fret = note.fret + 1) else note
                    },
                )
            },
        )
        val violations = HardConstraintRecheck(piece).violations(corrupted)
        assertTrue(violations.isNotEmpty(), "改坏一个品后必须报违反")
        assertTrue(violations.any { "MIDI" in it || "品" in it })
    }
}
