package com.guitarscore.tools.scorelint

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 路线 §8.3 的机械统计量只做相邻比较。
 * 这些用例锁住「只在相邻项变化时计数」和「首项不计」的口径，避免后续改动把
 * 换弦率/换把频次算成「每音一次」。
 */
class RouteMetricsTest {

    @Test
    fun `旋律换弦只统计相邻音且首音不计`() {
        assertEquals(0, countStringChanges(emptyList()))
        assertEquals(0, countStringChanges(listOf(1)))
        assertEquals(0, countStringChanges(listOf(1, 1, 1)))
        assertEquals(1, countStringChanges(listOf(1, 1, 2)))
        assertEquals(2, countStringChanges(listOf(1, 2, 1)))
        assertEquals(3, countStringChanges(listOf(1, 2, 1, 2, 2)))
    }

    @Test
    fun `换把只统计相邻含按弦音的手型且首组不计`() {
        assertEquals(0, countPositionChanges(emptyList()))
        assertEquals(0, countPositionChanges(listOf(5)))
        assertEquals(0, countPositionChanges(listOf(5, 5)))
        assertEquals(1, countPositionChanges(listOf(0, 5, 5)))
        assertEquals(2, countPositionChanges(listOf(0, 5, 2, 2)))
    }

    @Test
    fun `换把按物理把位计——开放0与食指1品同为第一把位`() {
        assertEquals(1, physicalPosition(0))
        assertEquals(1, physicalPosition(1))
        assertEquals(5, physicalPosition(5))
        // 同一手位里 0↔1 来回摆不算换把；跨到第 2 把位才算一次。
        assertEquals(
            0,
            countPositionChanges(listOf(0, 1, 0, 1).map { physicalPosition(it) }),
            "开放把位 0 与食指 1 品之间不能计换把",
        )
        assertEquals(
            1,
            countPositionChanges(listOf(0, 1, 2, 2).map { physicalPosition(it) }),
            "0/1 → 2 才是一次换把",
        )
        assertEquals(
            2,
            countPositionChanges(listOf(0, 2, 2, 0).map { physicalPosition(it) }),
            "跨把位往返各计一次",
        )
    }

    @Test
    fun `缺漏分类只看弦品是否全对`() {
        val fingerOnly = listOf(
            missCandidate(1, 5, 3, 3),
            missCandidate(2, 5, 3, 4),
        )
        assertEquals(
            MissKind.FINGER_ONLY,
            classifyMiss(5, 3, 2, fingerOnly),
            "弦品都对、每条候选只错手指 → 仅手指不同",
        )

        val placeWrong = listOf(
            missCandidate(1, 5, 9, 4),
            missCandidate(2, 6, 7, 2),
        )
        assertEquals(
            MissKind.STRING_FRET_WRONG,
            classifyMiss(5, 3, 2, placeWrong),
            "没有任何候选在期望弦品 → 弦品也不同",
        )

        val mixed = listOf(
            missCandidate(1, 5, 3, 3),
            missCandidate(2, 6, 7, 2),
        )
        assertEquals(
            MissKind.MIXED,
            classifyMiss(5, 3, 2, mixed),
            "一条弦品对、另一条弦品错 → 混合",
        )
        assertEquals(
            MissKind.MIXED,
            classifyMiss(5, 3, 2, listOf(null, missCandidate(2, 5, 3, 3))),
            "某条候选缺这个音（弦品对但手指相同）→ 混合",
        )
        assertEquals(MissKind.MIXED, classifyMiss(5, 3, 2, emptyList()), "没有候选 → 混合")
    }

    @Test
    fun `空弦的期望手指为 null 也能分类`() {
        assertEquals(
            MissKind.FINGER_ONLY,
            classifyMiss(1, 0, null, listOf(missCandidate(1, 1, 0, 2))),
            "期望空弦、候选给成按弦 → 弦品对但手指不同",
        )
        assertEquals(
            MissKind.FINGER_ONLY,
            classifyMiss(1, 2, 1, listOf(missCandidate(1, 1, 2, null))),
            "期望按弦、候选给成空弦 → 弦品对但手指不同",
        )
    }

    private fun missCandidate(
        rank: Int,
        string: Int,
        fret: Int,
        finger: Int?,
    ): MissCandidate = MissCandidate(rank, "least_effort", string, fret, finger)
}
