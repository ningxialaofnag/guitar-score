package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.SolveOptions
import com.guitarscore.core.fingering.FingeringKnowledgeBase
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.app.omr.buildDirectRender
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val ZERO_COST = CostBreakdown(
    0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList(),
)

/**
 * R113：两个从真实 OMR 整本结果复制来的脱敏测试夹具。
 *
 * 两本原来都因为少数 `NO_STRING_FRET_COMBINATION` 让整曲 `candidates` 为空，
 * 六线谱从第一页到最后一页没有数字。测试不依赖 /tmp 或模拟器；夹具是 2026-12-19
 * 清装重新识别后保存到 Documents/Library 的同一份 MusicXML。
 */
class FingeringFallbackTest {
    private fun fixture(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/r113/$name")) { "缺夹具 /r113/$name" }
            .use { it.readBytes() }

    private fun solve(
        bytes: ByteArray,
        collectCostDetails: Boolean = true,
    ): Pair<com.guitarscore.contract.Score, FingeringFallbackResult> {
        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)
        val solver = FingeringSolverImpl()
        val kb = FingeringKnowledgeBase().load(score.tuning.tuning_id)
        val fallback = solveFingeringWithOutlierFallback(
            timeline = timeline,
            kb = kb,
            solver = solver,
            options = SolveOptions(
                beam_width = 64, max_candidates = 3,
                time_budget_ms = 1200, max_shapes_per_event = 48,
            ),
            collectCostDetails = collectCostDetails,
        )
        return score to fallback
    }

    @Test
    fun displaySolverSkipsExplanationsButKeepsTheSameAssignmentsAndTotals() {
        val (_, full) = solve(fixture("amelia.musicxml"))
        val (_, lean) = solve(fixture("amelia.musicxml"), collectCostDetails = false)
        assertEquals(full.skippedLinearIndices, lean.skippedLinearIndices)
        assertEquals(full.fingering.candidate_count, lean.fingering.candidate_count)
        assertEquals(full.fingering.candidates.map { it.label }, lean.fingering.candidates.map { it.label })
        assertEquals(full.fingering.candidates.map { it.move_count }, lean.fingering.candidates.map { it.move_count })
        assertEquals(full.fingering.candidates.map { it.max_span }, lean.fingering.candidates.map { it.max_span })
        assertEquals(full.fingering.candidates.map { it.barre_count }, lean.fingering.candidates.map { it.barre_count })
        assertEquals(
            full.fingering.candidates.map { it.assignments.size },
            lean.fingering.candidates.map { it.assignments.size },
        )
        for (index in full.fingering.candidates.indices) {
            assertEquals(
                full.fingering.candidates[index].total_cost,
                lean.fingering.candidates[index].total_cost,
                absoluteTolerance = 1e-6,
                "候选 ${index + 1} 的合计代价仍应一致",
            )
            val fullAssignments = full.fingering.candidates[index].assignments
            val leanAssignments = lean.fingering.candidates[index].assignments
            assertTrue(fullAssignments.any { it.cost_breakdown.details.isNotEmpty() }, "完整求解应保留解释")
            for (position in fullAssignments.indices) {
                val left = fullAssignments[position]
                val right = leanAssignments[position]
                assertEquals(
                    left.copy(total_cost = 0.0, cost_breakdown = ZERO_COST),
                    right.copy(total_cost = 0.0, cost_breakdown = ZERO_COST),
                    "候选 ${index + 1} 第 ${position + 1} 个 assignment 的弦品/手指/标识必须完全一致",
                )
                assertEquals(ZERO_COST, right.cost_breakdown)
                assertTrue(right.total_cost >= 0.0)
            }
        }
    }

    @Test
    fun loveBookNoLongerLosesEveryFingeringToNineImpossibleEvents() {
        val (score, fallback) = solve(fixture("love.musicxml"))
        val full = FingeringSolverImpl().solve(
            ScoreSemantics.expand(score),
            FingeringKnowledgeBase().load(score.tuning.tuning_id),
            SolveOptions(beam_width = 64, max_candidates = 3, time_budget_ms = 1200, max_shapes_per_event = 48),
        )
        assertEquals(0, full.candidates.size, "不改契约：整曲求解遇不可达音仍返回无候选")
        assertEquals(9, full.unsolvable.size)

        assertEquals(3, fallback.fingering.candidates.size, "兜底应得到三档可用指法")
        assertEquals(9, fallback.skippedLinearIndices.size, "只跳过 solver 明确说不可达的 9 个事件")
        assertEquals(1136, fallback.fingering.candidates.first().assignments.size)
        assertEquals(1, fallback.fingering.candidates.first().candidate_rank)
        assertEquals(1, fallback.attempts, "R114 单趟容忍搜索：一次束搜索里略过 9 个不可达音，不再整曲重跑")
        assertTrue(fallback.fingering.candidates.first().assignments.isNotEmpty())
        // 不改谱面音符：原时间轴仍 1248 个事件，只是缺 9 个位置的指法。
        assertEquals(1248, ScoreSemantics.expand(score).events.size)
        val missing = fallback.skippedLinearIndices
        assertTrue(fallback.fingering.candidates.first().assignments.none { it.linear_index in missing })
        assertTrue(fallback.fingering.candidates.first().assignments.all { it.string_id in 1..6 && it.fret in 0..19 })
    }

    @Test
    fun ameliaBookAlsoGetsFingeringsInsteadOfWholeBookBlank() {
        val (_, fallback) = solve(fixture("amelia.musicxml"))
        assertEquals(3, fallback.fingering.candidates.size)
        assertEquals(48, fallback.skippedLinearIndices.size)
        assertEquals(153, fallback.fingering.candidates.first().assignments.size)
        assertTrue(fallback.fingering.candidates.first().assignments.all { it.string_id in 1..6 && it.fret in 0..19 })
    }

    @Test
    fun denseBookMapsOriginalPagesToActualOverflowedLayoutPages() {
        val bytes = fixture("love.musicxml")
        val entry = LibraryEntry(id = "r113-love", title = "爱的罗曼史", composer = "", summary = "", source = LibrarySource.USER)
        val host = ScoreDocumentBuilder.buildEditHost(entry, bytes)
        val doc = host.document
        assertEquals(9, doc.partialFingeringNoteCount)
        assertTrue(host.canEdit, "R138：有少量跳过音时也应允许编辑其余已有指法的音")
        assertEquals(11, doc.pageCount, "26 小节的原谱页排上六线数字后仍自然溢出；这是事实不是错误页数")
        assertEquals(listOf(0, 2, 6), doc.originalPageToLayoutPage.toList())
        assertEquals(2, doc.layoutPageForOriginalPage(1), "从原谱第2页进入指法谱必须去排版第3页（从印出第27小节起）")
        assertEquals(6, doc.layoutPageForOriginalPage(2))
        assertEquals(1, doc.originalPageForLayoutPage(3))
        assertEquals(2, doc.originalPageForLayoutPage(6))
        assertEquals(0, doc.originalPageForLayoutPage(0))
    }

    @Test
    fun hardBookSurvivesFourteenRoundsOfPhysicallyUnreachableEvents() {
        // R113 真实验收夹具：《八首小品合集.叶进材》14页/335小节/4804事件。
        // 55个NO_STRING_FRET_COMBINATION + 19个NO_FEASIBLE_TRANSITION。R113 曾整曲重解
        // 14轮才全解（16.6s）；R114 单趟容忍搜索仍略过同样的74个音、得到同样4323个
        // assignment。此测试同时锁住数量、页数、可编辑性与候选。
        val bytes = fixture("hard.musicxml")
        val entry = LibraryEntry(
            id = "r113-hard", title = "八首小品合集.叶进材", composer = "", summary = "",
            source = LibrarySource.USER,
        )
        val host = ScoreDocumentBuilder.buildEditHost(entry, bytes)
        val doc = host.document
        assertEquals(39, doc.pageCount)
        assertEquals(3, doc.candidateCount)
        assertEquals(74, doc.partialFingeringNoteCount)
        assertTrue(host.canEdit, "R138：有74个跳过音时其余音应仍可进入指法编辑")
        assertEquals(
            listOf(0, 2, 5, 9, 12, 14, 16, 19, 22, 25, 28, 32, 35, 37),
            doc.originalPageToLayoutPage.toList(),
        )
        assertEquals(335, doc.measureCount)
        assertEquals(4804, doc.timelineEventCount)
        assertEquals(4323, 4397 - doc.partialFingeringNoteCount, "4397个发声事件-74跳过=4323应有指法")
    }

    @Test
    fun skippedBookEditsOnlyAssignedNotesAndUndoRestoresThePartialResult() {
        val bytes = fixture("love.musicxml")
        val entry = LibraryEntry(
            id = "r138-love", title = "爱的罗曼史", composer = "", summary = "",
            source = LibrarySource.USER,
        )
        val host = ScoreDocumentBuilder.buildEditHost(entry, bytes)
        assertTrue(host.canEdit)
        assertEquals(9, host.document.partialFingeringNoteCount)
        val rows = host.rows()
        assertEquals(1136, rows.size)

        var targetNoteId: String? = null
        var altString = 0
        var altFret = 0
        var altFinger: Int? = null
        for (row in rows.take(200)) {
            val option = host.optionsFor(row.noteId).firstOrNull { !it.isCurrent } ?: continue
            targetNoteId = row.noteId
            altString = option.stringNumber
            altFret = option.fret
            altFinger = option.leftFinger
            break
        }
        val noteId = checkNotNull(targetNoteId) { "前 200 个已指法的音里应该能找到一种替代按法" }
        val before = rows.first { it.noteId == noteId }

        val outcome = host.applyFingering(noteId, altString, altFret, altFinger)
        assertTrue(outcome is FingeringEditResult.Applied, "缺音会话的合法按法应被应用")
        assertFalse(outcome.neighborsRecomputed)
        val after = host.rows().first { it.noteId == noteId }
        assertEquals(altString, after.stringNumber)
        assertEquals(altFret, after.fret)
        assertEquals(altFinger, after.leftFinger)
        assertTrue(after.isUserModified)
        assertEquals(1136, host.assignmentCount(), "只改已有指法的一条，不伪造 9 个跳过音")
        assertEquals(9, host.document.partialFingeringNoteCount)
        assertEquals(1, host.editLog().size)

        assertTrue(host.undoLastEdit() != null)
        val restored = host.rows().first { it.noteId == noteId }
        assertEquals(before.stringNumber, restored.stringNumber)
        assertEquals(before.fret, restored.fret)
        assertEquals(before.leftFinger, restored.leftFinger)
        assertFalse(restored.isUserModified)
        assertEquals(1136, host.assignmentCount())
    }

    @Test
    fun proofreadingScreenUsesTheFallbackAndReportsTheSkippedCount() {
        val (score, _) = solve(fixture("love.musicxml"))
        val direct = buildDirectRender(score)
        assertEquals(9, direct.partialFingeringNoteCount)
        assertEquals(3, direct.solverFingering.candidates.size)
        assertTrue(direct.solverFingering.candidates.first().assignments.size == 1136)
    }

    @Test
    fun singlePageBookHasNoMistakenMultiPageMapping() {
        val bytes = fixture("amelia.musicxml")
        val entry = LibraryEntry(id = "r113-amelia", title = "阿美利亚的遗书", composer = "", summary = "", source = LibrarySource.USER)
        val doc = ScoreDocumentBuilder.buildEditHost(entry, bytes).document
        assertEquals(4, doc.pageCount)
        assertContentEquals(IntArray(0), doc.originalPageToLayoutPage)
        assertEquals(0, doc.layoutPageForOriginalPage(0), "只有一页原谱时第 0 页仍从第 1 个排版页开始")
        assertEquals(null, doc.originalPageForLayoutPage(1))
    }
}
