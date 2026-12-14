package com.guitarscore.core.omr.homr

import kotlin.test.Test
import kotlin.test.assertTrue

class HomrDewarpTest {
    @Test
    fun delauanyTriangulatesSyntheticStaff() {
        val grid = (0..120).map { i ->
            val x = 20.0 + i * 10.0
            val base = 80.0 + 10.0 * kotlin.math.sin(i / 12.0)
            HomrStaffPoint(x, (0 until 5).map { base + it * 12.0 }, 0.0)
        }
        val staff = HomrStaff(grid)
        val (span, optimal) = calculateSpanAndOptimalPoints(staff, 1400, 300)
        println("span lines=${span.size} points=${span.sumOf { it.size }} optimal=${optimal.size}")
        val t = calculateDewarpTransformation(1400, 300, span, optimal)
        println("src=${t.srcPoints.size} triangles=${t.triangles.size}")
        assertTrue(span.isNotEmpty(), "span points must not be empty")
        assertTrue(t.triangles.isNotEmpty(), "triangles must not be empty")
    }
}
