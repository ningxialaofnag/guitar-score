package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * F-06（路线 §9.3 诊断）的引擎侧测试。
 *
 * 诊断是只读观察：这些用例锁住「诊断不改变求解结果」「口径与引擎实际状态一致」
 * （乐句/趋势只做镜像、束宽截断必须真的发生过、无解簇按事件聚合、代价合计等于主候选
 * 总代价、声部角色如实全 unknown）。
 */
class FingeringDiagnosticsTest {

    private val solver = BeamFingeringSolver()
    private val settings = BeamSearchSettings(beamWidth = 64, maxCandidates = 3, timeBudgetMs = 5_000)

    @Test
    fun phrasesAndTrendsMirrorTheSegmenter() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48), // 休止 1.5 拍后切
                event(2_000.0, 0, 500.0, 55),
                event(2_500.0, 1, 500.0, 60),
                event(3_000.0, 2, 500.0, 64), // 55 → 64 上行 0.75
            ),
        )
        val diagnostics = assertNotNull(solver.solve(problem, settings).diagnostics)

        assertEquals(2, diagnostics.phraseCount, "休止后与曲终各切一句")
        val first = diagnostics.phrases[0]
        assertEquals(PhraseBoundaryReason.REST, first.boundaryAfter)
        assertEquals(0, first.firstStep)
        assertEquals(0, first.lastStep)
        assertEquals(PhraseTrendKind.FLAT, first.trendKind)
        assertEquals(0.0, first.trendStrength)

        val second = diagnostics.phrases[1]
        assertEquals(PhraseBoundaryReason.END, second.boundaryAfter)
        assertEquals(1, second.firstStep)
        assertEquals(3, second.lastStep)
        assertEquals(3, second.stepCount)
        assertEquals(3, second.noteCount)
        assertEquals(PhraseTrendKind.UP, second.trendKind)
        assertEquals(0.75, second.trendStrength, 1e-12)
        // 默认趋势缩放 0.25；上行按幅度缩放，有效强度 = 0.75 × 0.25。
        assertEquals(0.1875, second.trendEffectiveStrength, 1e-12)
        assertEquals(0, second.truncatedSteps)
    }

    @Test
    fun diagnosticsDoNotChangeCandidatesOrCost() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(900.0, 0, 500.0, 55),
                event(1_800.0, 1, 500.0, 60),
            ),
        )
        val withDiagnostics = solver.solve(problem, settings)
        // 用 solveRange 的整段窗口再求一次：两条路径的诊断构造相同，结果必须逐字段一致。
        val viaRange = solver.solveRange(problem, 0..2, settings = settings)
        assertEquals(withDiagnostics.candidates.size, viaRange.candidates.size)
        for (index in withDiagnostics.candidates.indices) {
            assertEquals(
                withDiagnostics.candidates[index].assignmentSignature(),
                viaRange.candidates[index].assignmentSignature(),
                "第 ${index + 1} 条候选的指法不应受诊断影响",
            )
            assertEquals(
                withDiagnostics.candidates[index].totalCost,
                viaRange.candidates[index].totalCost,
                1e-12,
            )
        }
    }

    @Test
    fun beamTruncationIsCountedPerStepAndPerPhrase() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(900.0, 0, 500.0, 55),
                event(1_800.0, 1, 500.0, 60),
            ),
        )
        val narrow = assertNotNull(
            solver.solve(problem, settings.copy(beamWidth = 1)).diagnostics,
        )
        assertTrue(narrow.beamExhausted, "束宽 1 时初始手型/扩展必然被截断")
        assertTrue(0 in narrow.beamTruncatedSteps, "初始事件的第 0 步会被截断")
        assertTrue(narrow.beamTruncatedPhrases >= 1)
        assertEquals(
            narrow.phrases.count { it.truncatedSteps > 0 },
            narrow.beamTruncatedPhrases,
            "乐句级截断数必须等于有截断步的乐句数",
        )

        val wide = assertNotNull(solver.solve(problem, settings).diagnostics)
        assertTrue(
            wide.beamTruncatedSteps.isEmpty(),
            "束宽 64 时单音事件的手型数远小于束宽，不该有截断：${wide.beamTruncatedSteps}",
        )
        assertEquals(0, wide.beamTruncatedPhrases)
    }

    @Test
    fun costTotalsMatchPrimaryCandidateAndSharesSumToOne() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(900.0, 0, 500.0, 52, 55),
                event(1_800.0, 1, 500.0, 55, 64),
            ),
        )
        val result = solver.solve(problem, settings)
        val primary = result.candidates.first()
        val diagnostics = assertNotNull(result.diagnostics)
        val totals = assertNotNull(diagnostics.costTotals, "有候选时必须给出代价合计")
        assertEquals(
            primary.totalCost,
            totals.total,
            1e-9,
            "诊断的七项合计必须等于主候选 totalCost",
        )
        val shares = listOf(
            totals.share(totals.move),
            totals.share(totals.stretch),
            totals.share(totals.hold),
            totals.share(totals.melody),
            totals.share(totals.righthand),
            totals.share(totals.barre),
            totals.share(totals.position),
        )
        assertTrue(shares.all { it in 0.0..1.0 })
        assertEquals(1.0, shares.sum(), 1e-9)
    }

    @Test
    fun noCombinationIsAggregatedIntoOneClusterPerEvent() {
        val problem = FingeringProblem(chords = listOf(event(0.0, 2, 500.0, 20)))
        val result = solver.solve(problem, settings)
        assertTrue(result.candidates.isEmpty())
        val cluster = assertNotNull(result.diagnostics).unsolvableClusters.single()
        assertEquals(0, cluster.step)
        assertEquals(2, cluster.measureIndex)
        assertEquals(BeamFingeringSolver.NO_COMBINATION, cluster.reason)
        assertEquals(1, cluster.noteCount)
        assertEquals(listOf("n0-0"), cluster.noteIds)
        assertNull(result.diagnostics!!.costTotals, "无解时没有主候选代价")
    }

    @Test
    fun noFeasibleTransitionIsAggregatedWithItsReason() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(10.0, 0, 500.0, 76),
            ),
        )
        val result = solver.solve(problem, settings)
        assertTrue(result.candidates.isEmpty())
        val cluster = assertNotNull(result.diagnostics).unsolvableClusters.single()
        assertEquals(1, cluster.step)
        assertEquals(BeamFingeringSolver.NO_FEASIBLE_TRANSITION, cluster.reason)
        assertEquals(1, cluster.noteCount)
    }

    @Test
    fun voiceRolesComeFromTheMelodyLineRebuild() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(900.0, 0, 500.0, 52, 55),
            ),
        )
        val diagnostics = assertNotNull(solver.solve(problem, settings).diagnostics)
        assertEquals(3, diagnostics.voiceRoles.total)
        // 事件 0 单音 = 旋律；事件 1 最高音 55 = 旋律、最低音 52 = 低音。
        assertEquals(2, diagnostics.voiceRoles.melody)
        assertEquals(1, diagnostics.voiceRoles.bass)
        assertEquals(0, diagnostics.voiceRoles.inner)
        assertEquals(0, diagnostics.voiceRoles.unknown)
        assertEquals(diagnostics.notes, diagnostics.voiceRoles.total)
        // 手工构造的问题没有声部信息，和弦事件只能取最高音 → 来源 EVENT_HIGHEST、标不确定。
        assertEquals(MelodySource.EVENT_HIGHEST, diagnostics.melodySource)
        assertTrue(diagnostics.melodyUncertain)
        assertEquals(2, diagnostics.melodyEvents)
    }

    @Test
    fun shapesEnumeratedAndCappedEventsAreReported() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(900.0, 0, 500.0, 55),
            ),
        )
        val normal = assertNotNull(solver.solve(problem, settings).diagnostics)
        assertTrue(normal.shapesEnumerated > 0)
        assertEquals(0, normal.shapesCappedEvents)

        val capped = assertNotNull(
            solver.solve(problem, settings.copy(maxShapesPerEvent = 1)).diagnostics,
        )
        assertTrue(capped.shapesCappedEvents >= 1, "单音有多个弦/品手型，上限 1 必然截断")
        assertEquals(
            normal.shapesEnumerated,
            capped.shapesEnumerated,
            "枚举总数统计的是截断前的数量，不随上限变化",
        )
    }

    @Test
    fun rangeDiagnosticsAreClippedToTheRequestedWindow() {
        val problem = FingeringProblem(
            chords = listOf(
                event(0.0, 0, 500.0, 48),
                event(2_000.0, 0, 500.0, 55), // 休止后 → 第 2 句
                event(2_500.0, 1, 500.0, 60),
                event(3_000.0, 2, 500.0, 64),
            ),
        )
        val result = solver.solveRange(problem, 1..2, settings = settings)
        val diagnostics = assertNotNull(result.diagnostics)
        assertEquals(1, diagnostics.rangeFirstStep)
        assertEquals(2, diagnostics.rangeLastStep)
        assertEquals(2, diagnostics.steps)
        assertEquals(2, diagnostics.notes)
        assertTrue(diagnostics.phrases.all { it.firstStep >= 1 && it.lastStep <= 2 })
        assertEquals(1, diagnostics.phraseCount, "窗口只覆盖第二句的 1..2")
        assertEquals(2, diagnostics.phrases.single().stepCount)
        assertEquals(2, diagnostics.phrases.single().noteCount)
        assertEquals(2, diagnostics.voiceRoles.melody)
        assertEquals(0, diagnostics.voiceRoles.unknown)
    }

    @Test
    fun solverReportCarriesDiagnosticsAndKeepsSolveFieldsIdentical() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(
            measures = 8,
            revision = 7,
            existingFingering = mapOf("n1-3-2" to Triple(5, 3, 3)),
        )
        val solverImpl = FingeringSolverImpl(
            settings = FingeringSolverSettings(
                defaultTempoBpm = 120.0,
                defaultTicksPerQuarter = 480,
            ),
        )
        val kb = FakeKbHandle()
        val options = com.guitarscore.contract.SolveOptions(
            beam_width = 64,
            max_candidates = 3,
            locked_note_ids = setOf("n1-3-2"),
            time_budget_ms = 5_000,
        )
        val report = solverImpl.solveWithDiagnostics(timeline, kb, options)
        val plain = solverImpl.solve(timeline, kb, options)
        assertEquals(plain, report.result, "solveWithDiagnostics 的契约结果必须与 solve 逐字段相同")
        val diagnostics = assertNotNull(report.diagnostics, "契约入口应带出引擎诊断")
        assertEquals(report.engineElapsedMs, diagnostics.elapsedMs)
        assertEquals(timeline.events.size, diagnostics.steps, "整段求解的事件步数")
        assertEquals(
            timeline.events.size,
            diagnostics.notes,
            "本夹具每个事件一个发声音，音数应与事件数一致",
        )
        assertTrue(diagnostics.phraseCount >= 1)
        // 夹具每个事件一个发声音 → 每个事件都是旋律；VoiceRole 表不再全 unknown。
        assertEquals(diagnostics.notes, diagnostics.voiceRoles.melody)
        assertEquals(0, diagnostics.voiceRoles.unknown)
        assertEquals(MelodySource.EVENT_HIGHEST, diagnostics.melodySource)
        assertFalse(diagnostics.melodyUncertain, "单声部、每事件一个音，没有猜的成分")
        assertNotNull(diagnostics.costTotals)
    }

    private fun event(
        onsetMs: Double,
        measureIndex: Int,
        durationMs: Double,
        vararg midi: Int,
    ): FingeringChord = FingeringChord(
        onsetMs = onsetMs,
        durationMs = durationMs,
        measureIndex = measureIndex,
        chordId = if (midi.size > 1) "n${onsetMs.toInt()}-0" else null,
        notes = midi.mapIndexed { index, pitch ->
            FingeringNote(
                noteId = "n${onsetMs.toInt()}-$index",
                linearIndex = index,
                midi = pitch,
            )
        },
    )
}
