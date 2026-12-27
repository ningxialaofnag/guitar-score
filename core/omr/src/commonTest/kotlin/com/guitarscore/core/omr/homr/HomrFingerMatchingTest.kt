package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.OmrUncircledFinger
import com.guitarscore.core.omr.PixelRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-0507 第 32 批：和弦竖排指法的挂接顺序（ADR-019）。
 *
 * 真实 OSMD 排版把同一时刻多个音的指法竖着叠在最高音上方，纵向顺序与音符音高一致；
 * 旧规则逐个候选取横向/纵向最近的音符，会把整列数字都挂到最高的那个音上。
 */
class HomrFingerMatchingTest {

    private fun candidate(finger: Int, x: Double, y: Double): OmrUncircledFinger =
        OmrUncircledFinger(
            finger = finger,
            centerX = x,
            centerY = y,
            confidence = 0.9,
            bbox = PixelRect((x - 5).toInt(), (y - 10).toInt(), (x + 5).toInt(), (y + 10).toInt()),
            systemIndex = 0,
        )

    private fun note(
        index: Int,
        x: Double,
        y: Double,
        measure: Int = 1,
        start: Int = 0,
        voice: Int = 0,
    ): HomrFingerNote = HomrFingerNote(
        voiceIndex = voice,
        tokenIndex = index,
        noteId = "n1-$measure-${index + 1}",
        partIndex = 0,
        measureIndex = measure,
        start = start,
        x = x,
        y = y,
    )

    private val pitch = 20.0

    private fun match(
        candidates: List<OmrUncircledFinger>,
        notes: List<HomrFingerNote>,
        columnTolerancePx: Double = 0.0,
    ): List<HomrFingerAssignment> = HomrFingerMatcher.match(candidates, notes, { pitch }, columnTolerancePx)

    @Test
    fun stackedChordDigitsFollowVerticalNoteOrder() {
        // 三音和弦（上→下 y 从小到大）上方竖排 3、2、4；候选与音符都按从上到下配对，
        // 而不是三条都挂到最上面的音。
        val notes = listOf(note(0, 200.0, 300.0), note(1, 205.0, 320.0), note(2, 190.0, 345.0))
        val candidates = listOf(candidate(3, 200.0, 240.0), candidate(2, 199.0, 265.0), candidate(4, 201.0, 290.0))

        val assignments = match(candidates, notes)

        assertEquals(3, assignments.size)
        assertEquals(listOf(0, 1, 2), assignments.map { it.candidateIndex })
        assertEquals(listOf(0, 1, 2), assignments.map { it.noteIndex })
    }

    @Test
    fun digitsStackedAcrossVoicesAtSameStartUseOneOrder() {
        // 同一时刻的两个声部（tokenIndex/voice 不同）在版面上共用一个竖排：都按 y 排。
        val notes = listOf(
            note(0, 200.0, 300.0, voice = 0),
            note(5, 196.0, 330.0, voice = 1),
            note(9, 203.0, 350.0, voice = 2),
        )
        val candidates = listOf(candidate(1, 198.0, 250.0), candidate(3, 199.0, 275.0), candidate(2, 200.0, 300.0))

        val assignments = match(candidates, notes)

        assertEquals(listOf(0, 1, 2), assignments.map { it.noteIndex })
        assertEquals(setOf(0, 5, 9), assignments.map { notes[it.noteIndex].tokenIndex }.toSet())
    }

    @Test
    fun differentStartsAreMatchedSeparately() {
        // 两个不同 start 的音在同一高度、不同 x；候选只归到横向最近的那一组。
        val notes = listOf(
            note(0, 100.0, 300.0, start = 0),
            note(1, 105.0, 330.0, start = 0),
            note(2, 400.0, 300.0, start = 480),
            note(3, 405.0, 330.0, start = 480),
        )
        val candidates = listOf(candidate(2, 102.0, 250.0), candidate(3, 101.0, 275.0), candidate(1, 402.0, 250.0))

        val assignments = match(candidates, notes)

        // 左边一组按序拿到两个候选；右边单独一个候选挂到该组最上面的音。
        assertEquals(0, candidateIndexToNote(assignments, 0))
        assertEquals(1, candidateIndexToNote(assignments, 1))
        assertEquals(2, candidateIndexToNote(assignments, 2))
    }

    private fun candidateIndexToNote(assignments: List<HomrFingerAssignment>, candidateIndex: Int): Int =
        assignments.single { it.candidateIndex == candidateIndex }.noteIndex

    @Test
    fun extraCandidatesStayUnmatchedInsteadOfHangingOnTopNote() {
        val notes = listOf(note(0, 200.0, 300.0))
        val candidates = listOf(candidate(4, 200.0, 240.0), candidate(2, 201.0, 266.0))

        val assignments = match(candidates, notes)

        assertEquals(1, assignments.size)
        assertEquals(0, assignments.single().candidateIndex, "最上面的数字与音符配对")
        assertEquals(0, assignments.single().noteIndex)
    }

    @Test
    fun candidateBelowStaffStillFallsBackToNearestNote() {
        val notes = listOf(note(0, 200.0, 300.0), note(1, 400.0, 310.0))
        val candidates = listOf(candidate(1, 397.0, 360.0))

        val assignments = match(candidates, notes)

        assertEquals(1, assignments.size)
        assertEquals(1, assignments.single().noteIndex, "谱表下方的数字按旧的横向最近规则挂到右边那个音")
    }

    @Test
    fun candidateTooFarAboveTheChordIsNotAttached() {
        val notes = listOf(note(0, 200.0, 300.0))
        // 15 倍线距在上方：既不在和弦上方带内，也超过旧规则的纵向门限。
        val candidates = listOf(candidate(1, 200.0, 300.0 - 15.0 * pitch))

        assertTrue(match(candidates, notes).isEmpty())
    }

    @Test
    fun genericPointsMatchRightHandLettersFarAboveTheChord() {
        // 第 33 批：GAPS g07 的右手字母排在指法/符梁上方 8–12 倍线距；旧的 R 规则纵向只给
        // 8 倍线距，整列漏挂。通用入口用 MAX_STACK_ABOVE_PITCHES=13，仍按和弦顺序配对。
        val notes = listOf(note(0, 200.0, 300.0), note(1, 204.0, 322.0))
        val points = listOf(
            HomrFingerPoint(200.0, 90.0, pitch), // 距最高音 10.5 倍线距
            HomrFingerPoint(199.0, 108.0, pitch),
        )
        val assignments = HomrFingerMatcher.match(points, notes)
        assertEquals(2, assignments.size)
        assertEquals(0, candidateIndexToNote(assignments, 0))
        assertEquals(1, candidateIndexToNote(assignments, 1))
    }

    @Test
    fun singleNoteWithDigitAboveIsStillAttached() {
        val notes = listOf(note(0, 200.0, 300.0))
        val candidates = listOf(candidate(2, 198.0, 250.0))

        val assignments = match(candidates, notes)

        assertEquals(listOf(HomrFingerAssignment(0, 0)), assignments)
    }

    @Test
    fun emptyInputsReturnNoAssignments() {
        assertTrue(match(emptyList(), listOf(note(0, 0.0, 0.0))).isEmpty())
        assertTrue(match(listOf(candidate(1, 0.0, 0.0)), emptyList()).isEmpty())
    }

    @Test
    fun strayNoteAtFarXDoesNotTakeAStackedDigit() {
        // 第 39 批：同一 onset 组里混进一个横向很远的孤立音符（GAPS g04/g15：解码器把音符
        // 的 onset 标错，甚至塞进邻小节的 onset）。按符头 x 拆列后，两个数字只与同列的两个
        // 音一一配对，孤立音拿不到数字。
        val notes = listOf(
            note(0, 200.0, 300.0, start = 0),
            note(1, 205.0, 330.0, start = 0),
            note(2, 600.0, 320.0, start = 0),
        )
        val candidates = listOf(candidate(2, 200.0, 250.0), candidate(3, 201.0, 280.0))

        val assignments = match(candidates, notes, columnTolerancePx = 15.0)

        assertEquals(2, assignments.size)
        assertEquals(listOf(0, 1), assignments.map { it.noteIndex }, "数字应配对同列的两个音，而不是孤立音")
        assertEquals(1, candidateIndexToNote(assignments, 1), "第二个数字落到第二个音")
    }

    @Test
    fun withoutColumnToleranceTheStrayNoteStillTakesTheSecondDigit() {
        // 对照：容差为 0 时保持旧的 onset 分组（同 onset 全在一个组），第二个数字会配到
        // y 更小的孤立音（y=320 在 y=330 之前）。保留此测试说明新参数的默认行为不变。
        val notes = listOf(
            note(0, 200.0, 300.0, start = 0),
            note(1, 205.0, 330.0, start = 0),
            note(2, 600.0, 320.0, start = 0),
        )
        val candidates = listOf(candidate(2, 200.0, 250.0), candidate(3, 201.0, 280.0))

        val assignments = match(candidates, notes)

        assertEquals(2, assignments.size)
        assertEquals(listOf(0, 2), assignments.map { it.noteIndex })
    }

    @Test
    fun columnToleranceSplitsButDoesNotMergeDifferentStarts() {
        // 第 39 批只做「拆列」。两个不同 onset 的音即使 x 几乎相同也不合并：候选若都归到
        // 先出现的那一组，多出来的候选保持未挂接，不会跨 onset 挂到另一个音上。
        // 把不同 onset 按 x 合并的试验在 GAPS 20 页上误挂增加（267→275），故不采用。
        val notes = listOf(
            note(0, 200.0, 300.0, start = 0),
            note(1, 202.0, 330.0, start = 480),
        )
        val candidates = listOf(candidate(2, 200.0, 250.0), candidate(3, 201.0, 280.0))

        val assignments = match(candidates, notes, columnTolerancePx = 15.0)

        assertEquals(1, assignments.size)
        assertEquals(0, assignments.single().noteIndex)
        assertEquals(0, assignments.single().candidateIndex)
    }

    @Test
    fun identicalUnisonNotesBreakTieByWrittenNoteOrder() {
        // 第 35 批：两声部同度共用一个符头中心，y/x 完全相同；候选应落到先写出的音
        // （note_id 序号较小者），与 GAPS g01 真值一致，而不是落到低音声部。
        val earlier = HomrFingerNote(0, 0, "n1-4-1", 0, 4, 0, 177.6, 1320.1)
        val later = HomrFingerNote(0, 1, "n1-4-17", 0, 4, 0, 177.6, 1320.1)
        val candidates = listOf(candidate(2, 177.0, 1153.0))

        val assignments = match(candidates, listOf(later, earlier))

        assertEquals(1, assignments.size)
        assertEquals(1, assignments.single().noteIndex, "应挂到 note_id 序号较小的 n1-4-1")
    }
}
