package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0104 为 T-0105 预留的事件级硬约束测试：
 *
 * - 同弦不能按两个不同品位；
 * - 同一时刻最多 6 个音；
 * - 伸展跨度 = 最高按弦品 - 最低按弦品（空弦不参与）；
 * - 检查结果确定性、可复现。
 */
class ChordConstraintsTest {

    private val enumerator = FretCandidateEnumerator()

    private fun candidate(stringNumber: Int, fret: Int): FretCandidate =
        enumerator.requireCandidate(stringNumber, fret)

    // ── 伸展跨度 ────────────────────────────────────────────────────────────

    @Test
    fun spanIsDifferenceBetweenHighestAndLowestStoppedFret() {
        // 任务卡例子：1 弦 1 品 + 2 弦 5 品 → 5 - 1 = 4。
        val span = ChordConstraints.span(listOf(candidate(1, 1), candidate(2, 5)))
        assertEquals(1, span.lowestFrettedFret)
        assertEquals(5, span.highestFrettedFret)
        assertEquals(4, span.span)
        assertEquals(4, span.maxSpan)
        assertEquals(2, span.frettedNoteCount)
        assertEquals(0, span.openStringCount)
        assertFalse(span.hasOpenString)
    }

    @Test
    fun openStringsDoNotCountTowardStretch() {
        // 6 弦空弦 E2 + 1 弦 5 品 A4：左手只按一个音，跨度 0，不是 5。
        val span = ChordConstraints.span(listOf(candidate(6, 0), candidate(1, 5)))
        assertEquals(5, span.lowestFrettedFret)
        assertEquals(5, span.highestFrettedFret)
        assertEquals(0, span.span)
        assertEquals(1, span.frettedNoteCount)
        assertEquals(1, span.openStringCount)
        assertTrue(span.hasOpenString)
        assertFalse(span.isAllOpen)
    }

    @Test
    fun allOpenChordHasZeroSpanAndNullFrets() {
        val openStrings = (1..6).map { candidate(it, 0) }
        val span = ChordConstraints.span(openStrings)
        assertNull(span.lowestFrettedFret)
        assertNull(span.highestFrettedFret)
        assertEquals(0, span.span)
        assertEquals(0, span.frettedNoteCount)
        assertEquals(6, span.openStringCount)
        assertTrue(span.isAllOpen)
        assertTrue(ChordConstraints.isPlayable(openStrings))
    }

    @Test
    fun sameFretOnManyStringsHasZeroSpan() {
        val span = ChordConstraints.span(
            listOf(candidate(1, 5), candidate(2, 5), candidate(3, 5)),
        )
        assertEquals(0, span.span)
        assertEquals(5, span.lowestFrettedFret)
        assertEquals(5, span.highestFrettedFret)
        assertEquals(3, span.frettedNoteCount)
    }

    @Test
    fun emptyChordIsTriviallyPlayableWithZeroSpan() {
        val span = ChordConstraints.span(emptyList())
        assertNull(span.lowestFrettedFret)
        assertEquals(0, span.span)
        val check = ChordConstraints.check(emptyList())
        assertTrue(check.isPlayable)
        assertEquals(0, check.violationCount)
    }

    @Test
    fun handSpanRejectsInconsistentConstruction() {
        assertFailsWith<IllegalArgumentException> { HandSpan(null, null, 0, frettedNoteCount = 1, openStringCount = 0) }
        assertFailsWith<IllegalArgumentException> { HandSpan(1, 5, 3, frettedNoteCount = 2, openStringCount = 0) }
        assertFailsWith<IllegalArgumentException> { HandSpan(1, 1, 2, frettedNoteCount = 2, openStringCount = 0) }
        // 只有一个按弦音却给了两个不同品位：不可能。
        assertFailsWith<IllegalArgumentException> { HandSpan(5, 7, 0, frettedNoteCount = 1, openStringCount = 0) }
        // 单个按弦音跨度为 0 是合法的。
        assertEquals(0, HandSpan(7, 7, 0, frettedNoteCount = 1, openStringCount = 0).span)
        // 两个按弦音同品，跨度 0 也是合法的。
        assertEquals(0, HandSpan(7, 7, 0, frettedNoteCount = 2, openStringCount = 0).span)
    }

    // ── 同弦冲突 ────────────────────────────────────────────────────────────

    @Test
    fun sameStringWithDifferentFretsIsAHardViolation() {
        val candidates = listOf(candidate(2, 1), candidate(2, 5))
        val violations = ChordConstraints.violations(candidates)
        assertEquals(1, violations.size)
        val violation = violations.single()
        assertEquals(ChordViolationKind.SAME_STRING_DIFFERENT_FRETS, violation.kind)
        assertEquals(2, violation.stringNumber)
        assertEquals(listOf(1, 5), violation.frets)
        assertFalse(ChordConstraints.isPlayable(candidates))
        assertFalse(ChordConstraints.check(candidates).isPlayable)
    }

    @Test
    fun sameStringSameFretTwiceIsADuplicatePositionViolation() {
        val candidates = listOf(candidate(2, 5), candidate(2, 5))
        val violations = ChordConstraints.violations(candidates)
        assertEquals(1, violations.size)
        assertEquals(ChordViolationKind.DUPLICATE_POSITION, violations.single().kind)
        assertEquals(listOf(5, 5), violations.single().frets)
    }

    @Test
    fun conflictsOnMultipleStringsAreListedInStringOrder() {
        val candidates = listOf(
            candidate(4, 1), candidate(4, 2), // 4 弦冲突
            candidate(2, 3), candidate(2, 7), // 2 弦冲突
        )
        val violations = ChordConstraints.violations(candidates)
        assertEquals(listOf(2, 4), violations.map { it.stringNumber })
        assertTrue(violations.all { it.kind == ChordViolationKind.SAME_STRING_DIFFERENT_FRETS })
    }

    @Test
    fun oneNotePerStringIsPlayable() {
        val chord = listOf(
            candidate(6, 1), candidate(5, 2), candidate(4, 3),
            candidate(3, 4), candidate(2, 5), candidate(1, 8),
        )
        val check = ChordConstraints.check(chord)
        assertTrue(check.isPlayable)
        assertEquals(6, check.candidates.size)
        assertEquals(7, check.span.span) // 8 - 1
    }

    // ── 同时发声上限 ────────────────────────────────────────────────────────

    @Test
    fun sixSimultaneousNotesIsThePhysicalMaximum() {
        assertEquals(6, ChordConstraints.MAX_SIMULTANEOUS_NOTES)
        val six = (1..6).map { candidate(it, 0) }
        assertTrue(ChordConstraints.isPlayable(six))
    }

    @Test
    fun sevenSimultaneousNotesIsAHardViolation() {
        val seven = (1..6).map { candidate(it, 0) } + candidate(1, 0)
        val violations = ChordConstraints.violations(seven)
        assertEquals(ChordViolationKind.TOO_MANY_NOTES, violations.first().kind)
        assertNull(violations.first().stringNumber)
        assertEquals(7, violations.first().candidates.size)
        assertFalse(ChordConstraints.isPlayable(seven))
    }

    @Test
    fun violationOrderIsDeterministic() {
        val seven = (1..6).map { candidate(it, 0) } + candidate(1, 0)
        val first = ChordConstraints.violations(seven)
        val second = ChordConstraints.violations(seven)
        assertEquals(first, second)
        assertEquals(
            listOf(ChordViolationKind.TOO_MANY_NOTES, ChordViolationKind.DUPLICATE_POSITION),
            first.map { it.kind },
        )
    }

    @Test
    fun violationRejectsInconsistentConstruction() {
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(ChordViolationKind.SAME_STRING_DIFFERENT_FRETS, null, emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(ChordViolationKind.TOO_MANY_NOTES, 1, emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(ChordViolationKind.SAME_STRING_DIFFERENT_FRETS, 1, listOf(candidate(2, 1)))
        }
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(
                ChordViolationKind.SAME_STRING_DIFFERENT_FRETS,
                2,
                listOf(candidate(2, 1), candidate(3, 5)),
            )
        }
        // TOO_MANY_NOTES 必须真的超过 6 个音。
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(ChordViolationKind.TOO_MANY_NOTES, null, emptyList())
        }
        // 种类必须与品位关系一致，不能贴错标签。
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(
                ChordViolationKind.SAME_STRING_DIFFERENT_FRETS,
                2,
                listOf(candidate(2, 1), candidate(2, 1)),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            ChordViolation(
                ChordViolationKind.DUPLICATE_POSITION,
                2,
                listOf(candidate(2, 1), candidate(2, 5)),
            )
        }
    }
}
