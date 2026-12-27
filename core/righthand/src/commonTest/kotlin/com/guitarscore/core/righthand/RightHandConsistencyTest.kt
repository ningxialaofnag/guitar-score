package com.guitarscore.core.righthand

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 一致性检查的测试（T-0204）：左右手冲突必须被**看见**，而不是被算法默默绕过去。
 *
 * 这里只测能机器判定的部分：
 * - 同一根弦上「空弦还在响、又要按弦」——左手不可能同时做到；
 * - H12（同一和弦内 i/m/a 不重复）在算法自己输出上复核一遍。
 */
class RightHandConsistencyTest {

    private val consistency = RightHandConsistency()

    @Test
    fun openStringRingingUnderAFrettedNoteIsReported() {
        // 1 弦空弦 E4 响 2 秒；1 秒时同一根弦要按 5 品——物理上做不到。
        val input = Fixtures.input(
            listOf(
                Fixtures.stroke(0.0, 1, 0, durationMs = 2000.0, noteId = "open-e"),
                Fixtures.stroke(1000.0, 1, 5, durationMs = 500.0, noteId = "fretted-a"),
            ),
        )
        val solution = Fixtures.assigner().assign(input)
        val codes = solution.violations.map { it.code }
        assertTrue(
            RightHandViolation.OPEN_STRING_CONFLICT in codes,
            "空弦与按弦时间重叠必须报冲突：$codes",
        )
        assertTrue(solution.hasViolations)
    }

    @Test
    fun sequentialOpenAndFrettedNotesOnTheSameStringAreFine() {
        // 首尾相接（不重叠）是正常演奏：空弦响完再按 5 品。
        val input = Fixtures.input(
            listOf(
                Fixtures.stroke(0.0, 1, 0, durationMs = 500.0, noteId = "open-e"),
                Fixtures.stroke(500.0, 1, 5, durationMs = 500.0, noteId = "fretted-a"),
            ),
        )
        val solution = Fixtures.assigner().assign(input)
        assertTrue(solution.violations.isEmpty(), "不重叠不应报冲突：${solution.violations}")
    }

    @Test
    fun algorithmOutputNeverViolatesH12() {
        val input = Fixtures.input(
            listOf(
                Fixtures.chord(0.0, 6 to 0, 5 to 0, 3 to 0, 2 to 0),
                Fixtures.chord(500.0, 4 to 2, 3 to 0, 1 to 0),
                Fixtures.chord(1000.0, 6 to 3, 4 to 0, 2 to 1, 1 to 0),
                Fixtures.chord(1500.0, 3 to 0, 2 to 0, 1 to 0),
            ),
        )
        val solution = Fixtures.assigner().assign(input)
        for (stroke in solution.strokes) {
            val free = stroke.fingers.values.filter { !it.isThumb }
            assertEquals(
                free.size,
                free.toSet().size,
                "第 ${stroke.strokeIndex} 个事件的自由指重复：$free",
            )
        }
        assertTrue(solution.violations.none { it.code == RightHandViolation.DUPLICATE_FREE_FINGER })
    }

    @Test
    fun degenerateStrokeWithTooManyNotesDoesNotCrash() {
        // 契约 H13 只允许 4 个音；万一上游给了 6 个（坏输入），右手不能崩、也不能
        // 静默丢音，要给出摊派结果并报违规。
        val input = Fixtures.input(
            listOf(Fixtures.chord(0.0, 6 to 0, 5 to 0, 4 to 0, 3 to 0, 2 to 0, 1 to 0)),
        )
        val solution = Fixtures.assigner().assign(input)
        assertEquals(6, solution.assignments.size, "不能丢音")
        assertTrue(
            solution.violations.any { it.code == RightHandViolation.TOO_MANY_NOTES },
            "必须报 TOO_MANY_NOTES：${solution.violations.map { it.code }}",
        )
        assertTrue(
            solution.violations.any { it.code == RightHandViolation.NO_VALID_ASSIGNMENT },
            "四根手指不够分时必须报 NO_VALID_ASSIGNMENT",
        )
    }

    @Test
    fun fiveNoteStrokeFallsBackToDoubledThumb() {
        // 5 个音（契约不允许，但算法不能不处理）：p 两下 + i/m/a 刚好够。
        val input = Fixtures.input(listOf(Fixtures.chord(0.0, 6 to 0, 5 to 0, 3 to 0, 2 to 0, 1 to 0)))
        val solution = Fixtures.assigner().assign(input)
        assertEquals(5, solution.assignments.size)
        assertTrue(solution.violations.any { it.code == RightHandViolation.TOO_MANY_NOTES })
        val fingers = solution.assignments.mapNotNull { it.wire }
        assertEquals(5, fingers.size)
    }

    @Test
    fun pinnedFingersAreRespected() {
        // 用户锁了 1 弦这个音必须用 a：分配器不能改它。
        val note = Fixtures.stroke(0.0, 1, 0, noteId = "pinned")
        val input = Fixtures.input(listOf(note, Fixtures.stroke(500.0, 1, 0, noteId = "free")))
        val solution = Fixtures.assigner(pinned = mapOf("pinned" to RightHandFinger.A)).assign(input)
        assertEquals(RightHandFinger.A, solution.fingerOf("pinned"))
    }

    @Test
    fun conflictingPinsFallBackAndReport() {
        // 同一个和弦里两个音都被锁到同一根手指：物理不可能，必须报违规并放弃锁定，
        // 不能静默返回空结果。
        val chord = Fixtures.chord(0.0, 2 to 0, 1 to 0)
        val input = Fixtures.input(listOf(chord))
        val solution = Fixtures.assigner(
            pinned = mapOf("n-2-0-0" to RightHandFinger.M, "n-1-0-0" to RightHandFinger.M),
        ).assign(input)
        assertTrue(
            solution.violations.any { it.code == RightHandViolation.PINNED_FINGER_CONFLICT },
            "锁定冲突必须被报告：${solution.violations.map { it.code }}",
        )
        assertEquals(2, solution.assignments.size, "即使锁定冲突也要给出完整分配")
        val free = solution.assignments.mapNotNull { it.finger }.filter { !it.isThumb }
        assertEquals(free.size, free.toSet().size, "兜底分配也必须满足 H12")
    }
}
