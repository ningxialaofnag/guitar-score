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
}
