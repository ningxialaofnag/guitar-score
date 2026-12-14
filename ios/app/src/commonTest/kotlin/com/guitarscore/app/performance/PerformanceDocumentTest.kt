package com.guitarscore.app.performance

import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.ScoreDocumentBuilder
import com.guitarscore.app.readBundledAsset
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.ui.performance.PerformanceRunState
import com.guitarscore.ui.performance.PerformanceViewport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PerformanceDocumentTest {

    @Test
    fun every_bundled_score_has_a_usable_performance_document() {
        for (entry in BundledLibrary.entries) {
            val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
            val document = ScoreDocumentBuilder.build(entry, bytes)
            val performance = document.performance

            assertTrue(performance.rowCount >= 1, "${entry.id} 演奏模式没有行")
            assertEquals(
                performance.rowCount,
                performance.rowTimings.size,
                "${entry.id} 行时间数量必须等于 system 数",
            )
            assertTrue(performance.rowTimings.all { it.end_seconds >= it.start_seconds })
            // 行时间必须与渲染行下标一致、且非空谱可建会话。
            performance.rowTimings.forEachIndexed { index, timing ->
                assertEquals(index, timing.system_index)
            }
            val session = performance.newSession()
            assertEquals(performance.rowCount, session.row_count)
            assertTrue(session.current_row == 0)
            assertTrue(
                session.run_state == PerformanceRunState.PLAYING ||
                    session.run_state == PerformanceRunState.FINISHED,
            )
            // 演奏模式排版真的用了 PERFORMANCE 线距（2.88 mm）。
            val mm = PerformanceViewport.staffSpaceMm(performance.layout, LayoutRules.PERFORMANCE.px_per_mm)
            assertNotNull(mm, "${entry.id} 无法从字形反推线距")
            assertEquals(2.88, mm, 0.02, "${entry.id} 演奏模式线距应为 2.88 mm，实际 $mm")
            // 演奏模式一行一页：页数 == 行数。
            assertEquals(performance.rowCount, performance.layout.pages.size, "${entry.id} 应一行一页")
        }
    }

    @Test
    fun performance_layout_is_independent_of_page_layout() {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        val document = ScoreDocumentBuilder.build(entry, bytes)
        // 整页排版按页分多行；演奏排版一行一页，二者是不同的排版结果。
        assertTrue(document.pageCount > 0)
        assertTrue(document.performance.layout.system_count >= document.systemCount)
    }
}
