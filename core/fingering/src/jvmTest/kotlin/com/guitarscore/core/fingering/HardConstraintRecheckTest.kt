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

    @Test
    fun recheckCatchesAnOverLongSingleShift() {
        // H-23 独立复检：把中间一个含按弦音的事件簇把位抬 9 品，若它与相邻按弦簇的
        // 有效把位差超过 7 品，重算器必须报 H23（同时其它检查也可能报，不冲突）。
        val piece = GoldenFixtures.load("sor-op60-no1-c-major")
        val raw = BeamFingeringSolver().solve(
            piece.problem,
            BeamSearchSettings(beamWidth = 64, maxCandidates = 1),
        )
        val result = raw.copy(
            candidates = raw.candidates.map { GoldenRightHandFixture.withRightHand(piece, it) },
        )
        assertTrue(HardConstraintRecheck(piece).violations(result).isEmpty(), "正常结果不应有违反")

        val candidate = result.candidates.single()
        val orderedGroups = candidate.notes
            .groupBy { piece.eventsById.getValue(it.noteId).absOnsetTicks }
            .entries.sortedBy { it.key }
        val targetIndex = (1 until orderedGroups.lastIndex).firstOrNull { index ->
            val group = orderedGroups[index].value
            val previous = orderedGroups[index - 1].value
            val next = orderedGroups[index + 1].value
            group.any { it.fret > 0 } &&
                (previous.any { it.fret > 0 } || next.any { it.fret > 0 })
        }
        require(targetIndex != null) { "测试前提：需要至少三个相邻事件簇且中间有按弦音" }
        val targetOnset = orderedGroups[targetIndex].key
        val corruptedCandidate = candidate.copy(
            notes = candidate.notes.map { note ->
                val onset = piece.eventsById.getValue(note.noteId).absOnsetTicks
                if (onset == targetOnset) note.copy(position = note.position + 9) else note
            },
        )
        val corrupted = result.copy(candidates = listOf(corruptedCandidate))
        val violations = HardConstraintRecheck(piece).violations(corrupted)
        assertTrue(violations.any { "H23" in it }, "把位跨度超过 7 品时重算器必须报 H23：$violations")
    }
}
