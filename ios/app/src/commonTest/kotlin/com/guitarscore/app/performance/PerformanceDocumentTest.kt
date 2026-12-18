package com.guitarscore.app.performance

import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.LibraryEntry
import com.guitarscore.app.LibrarySource
import com.guitarscore.app.ScoreDocumentBuilder
import com.guitarscore.app.readBundledAsset
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.ui.performance.ManualPerformanceClock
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

    @Test
    fun repeated_sections_are_timed_in_actual_playback_order() {
        val document = ScoreDocumentBuilder.build(
            LibraryEntry(
                id = "r65-repeat",
                title = "R65 反复行验收",
                composer = "test",
                summary = "16 小节",
                source = LibrarySource.USER,
            ),
            repeatXml().encodeToByteArray(),
        )
        val performance = document.performance
        // 印刷 16 小节各 1 秒；前 8 小节反复一遍 → 演奏 24 秒。
        assertEquals(24.0, document.playback.totalSeconds, 0.001)
        // 演奏排版两行：0 = 第 1–10 小节，1 = 第 11–16 小节。第 5–12 小节反复，
        // 实际行序是第 1 行(10s)、第 2 行(2s)、第 1 行(6s)、第 2 行(6s)，不是只算两行。
        assertEquals(2, performance.layout.system_count)
        assertEquals(listOf(0, 1, 0, 1), performance.rowSystemIndices)
        assertEquals(4, performance.rowCount, "整行每再经过一次都要多一条行时间")
        val segments = performance.rowTimings.map { it.start_seconds to it.end_seconds }
        assertEquals(4, segments.size)
        listOf(0.0 to 10.0, 10.0 to 12.0, 12.0 to 18.0, 18.0 to 24.0).forEachIndexed { index, (from, to) ->
            assertEquals(from, segments[index].first, 0.001, "第 $index 段起点")
            assertEquals(to, segments[index].second, 0.001, "第 $index 段终点")
        }

        // 旧实现只在两行上计时，8 秒进入第 2 行（末行）后就停住；实际 14.9 秒仍在反复
        // 回到的第 1 行（演奏行次第 3 条）自动推进。
        val clock = ManualPerformanceClock(0)
        val session = performance.newSession(clock = clock)
        clock.setTo(14_900)
        session.onFrame()
        assertEquals(2, session.current_row)
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        clock.setTo(22_100)
        session.onFrame()
        assertEquals(3, session.current_row)
        assertEquals(PerformanceRunState.FINISHED, session.run_state)
    }
}

/** 16 小节 4/4、240 BPM 的全音符练习；第 5–12 小节跨行反复一遍（实际 24 小节）。 */
private fun repeatXml(): String = buildString {
    appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
    appendLine("""<score-partwise version="4.0">""")
    appendLine("""  <work><work-title>R65 演奏反复验收</work-title></work>""")
    appendLine("""  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>""")
    appendLine("""  <part id="P1">""")
    for (bar in 1..16) {
        appendLine("""    <measure number="$bar">""")
        if (bar == 1) {
            appendLine(
                """      <attributes><divisions>1</divisions><key><fifths>0</fifths><mode>major</mode></key>""" +
                    """<time><beats>4</beats><beat-type>4</beat-type></time>""" +
                    """<clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef></attributes>""",
            )
            appendLine(
                """      <direction placement="above"><direction-type><metronome>""" +
                    """<beat-unit>quarter</beat-unit><per-minute>240</per-minute>""" +
                    """</metronome></direction-type></direction>""",
            )
        }
        if (bar == 5) {
            appendLine("""      <barline location="left"><repeat direction="forward"/></barline>""")
        }
        val pitch = listOf("E", "G", "B", "E", "G", "C", "E", "G")[(bar - 1) % 8]
        val octave = 4
        appendLine(
            """      <note><pitch><step>$pitch</step><octave>$octave</octave></pitch><duration>4</duration>""" +
                """<voice>1</voice><type>whole</type></note>""",
        )
        if (bar == 12) {
            appendLine("""      <barline location="right"><repeat direction="backward"/></barline>""")
        }
        if (bar == 16) {
            appendLine("""      <barline location="right"><bar-style>light-heavy</bar-style></barline>""")
        }
        appendLine("""    </measure>""")
    }
    appendLine("""  </part>""")
    appendLine("""</score-partwise>""")
}
