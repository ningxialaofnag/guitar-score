package com.guitarscore.core.fingering

import com.guitarscore.core.righthand.RightHandAssigner
import com.guitarscore.core.righthand.RightHandFinger
import com.guitarscore.core.righthand.RightHandInput
import com.guitarscore.core.righthand.RightHandNote
import com.guitarscore.core.righthand.RightHandSolution
import com.guitarscore.core.righthand.RightHandStroke

/**
 * 黄金集回归用：把引擎输出的候选补上右手（T-0204）。
 *
 * ## 为什么不在测试里直接调 `RightHandPass`
 *
 * `RightHandPass` 的输入是契约 `LinearTimeline` + `FingeringResult`，而黄金集回归
 * 走的是**引擎层**（`FingeringProblem` + `BeamSearchSettings`）——两条路径的
 * 速度换算口径不同：引擎层用每首曲子自己的 tempo（88/72/…），`FingeringSolverImpl`
 * 默认 120 BPM。如果用 `FingeringSolverImpl` 重跑，换把硬约束的判定会变，
 * 黄金集一致率的基线就整条飘了，那不是 T-0204 该动的东西。
 *
 * 所以这里从**引擎输出 + 黄金集事件**直接构造右手输入，调真正的算法
 * [RightHandAssigner]；只有「哪些音要拨」的翻译是测试夹具（40 行），代价、交替、
 * 轮指、DP 全是生产代码。
 */
internal object GoldenRightHandFixture {

    /**
     * 给一条候选补右手手指，返回新的候选（左手字段逐字段不变）。
     *
     * @param piece 黄金集曲目（提供音高、时值、连音）。
     * @param candidate 引擎输出的一条候选。
     */
    fun withRightHand(
        piece: GoldenPiece,
        candidate: FingeringCandidate,
        assigner: RightHandAssigner = RightHandAssigner(),
    ): FingeringCandidate {
        val solution = assigner.assign(inputOf(piece, candidate))
        return candidate.copy(
            notes = candidate.notes.map { note ->
                val finger = solution.fingerOf(note.noteId)
                if (finger == null) note else note.copy(rightFinger = finger.wire)
            },
        )
    }

    /** 同样跑一遍，只要右手明细（报告用）。 */
    fun solutionOf(piece: GoldenPiece, candidate: FingeringCandidate): RightHandSolution =
        RightHandAssigner().assign(inputOf(piece, candidate))

    /**
     * 从引擎候选构造右手输入。
     *
     * 「哪些音要拨」的判定与 `RightHandPass` 完全同口径：连音目标（同一 `slur_id`
     * 除首个以外的出现）不拨，其它都拨。
     */
    fun inputOf(piece: GoldenPiece, candidate: FingeringCandidate): RightHandInput {
        val tickToMs = 60_000.0 / (piece.tempoBpm * piece.ticksPerQuarter)
        val slurTargets = slurTargetsOf(piece)

        val byOnset = LinkedHashMap<Long, MutableList<RightHandNote>>()
        for (note in candidate.notes) {
            val event = piece.eventsById[note.noteId] ?: continue
            if (event.noteId in slurTargets) continue
            byOnset.getOrPut(event.absOnsetTicks) { mutableListOf() } += RightHandNote(
                noteId = note.noteId,
                linearIndex = note.linearIndex,
                stringNumber = note.stringNumber,
                fret = note.fret,
                pitchMidi = event.pitch ?: continue,
                onsetMs = event.absOnsetTicks * tickToMs,
                endMs = maxOf(event.heldEndTicks, event.absOnsetTicks + event.durationTicks) * tickToMs,
            )
        }
        val strokes = byOnset.entries.sortedBy { it.key }.map { (onsetTick, notes) ->
            RightHandStroke(
                onsetMs = onsetTick * tickToMs,
                measureIndex = piece.eventsById.getValue(notes.first().noteId).measure,
                notes = notes.sortedByDescending { it.stringNumber },
            )
        }
        return RightHandInput(strokes = strokes, tempoBpm = piece.tempoBpm)
    }

    /**
     * 连音目标集合。
     *
     * 黄金集夹具里 `slurIdsWithKind` 是「**指向本事件**的连音：源音 id → 种类」，
     * 所以 map 非空的事件本身就是目标。这与 `check_golden.py` §7 的口径一致。
     */
    private fun slurTargetsOf(piece: GoldenPiece): Set<String> =
        piece.events.filter { it.slurIdsWithKind.isNotEmpty() }.map { it.noteId }.toSet()

    /** 右手手指的契约字符串（调试/报告用）。 */
    fun wireOf(finger: RightHandFinger?): String? = finger?.wire
}
