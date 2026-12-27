package com.guitarscore.ui

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LinearSpan
import com.guitarscore.contract.MeasureSpan
import com.guitarscore.contract.PageLayout
import com.guitarscore.contract.SystemLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R101 指法编辑「点谱选音」的纯命中边界：不要靠可点击 Canvas 才能验证坐标。 */
class ScoreNoteHitTest {
    private fun glyph(
        index: Int?,
        kind: String,
        x: Double,
        y: Double,
        width: Double = 20.0,
        height: Double = 24.0,
    ) = Glyph(
        glyph_id = "g-${index ?: "none"}-$kind",
        kind = kind,
        x = x,
        y = y,
        width = width,
        height = height,
        text = null,
        event_linear_index = index,
    )

    private fun page(vararg glyphs: Glyph) = PageLayout(
        page_index = 0,
        systems = listOf(
            SystemLayout(
                system_index = 0,
                page_index = 0,
                measure_span = MeasureSpan(0, 0),
                linear_index_span = LinearSpan(0, glyphs.size),
                y_top = 40.0,
                y_bottom = 260.0,
                event_x = emptyList(),
                glyphs = glyphs.toList(),
            ),
        ),
        page_breaks = emptyList(),
    )

    @Test
    fun noteheadCenterHitsItsOwnLinearEvent() {
        val hit = scoreNoteHitOnPage(
            page = page(
                glyph(index = 3, kind = "notehead", x = 90.0, y = 100.0),
                glyph(index = 4, kind = "notehead", x = 150.0, y = 100.0),
            ),
            x = 101.0,
            y = 112.0,
            radius = 18.0,
        )
        assertEquals(ScoreNoteHit(3, "notehead"), hit)

        val symmetric = page(
            glyph(index = 1, kind = "notehead", x = 90.0, y = 100.0),
            glyph(index = 2, kind = "notehead", x = 130.0, y = 100.0),
        )
        assertEquals(
            1,
            scoreNoteHitOnPage(symmetric, 110.0, 112.0, 20.0)?.eventLinearIndex,
            "同距时保留排版里先出现的字形，结果稳定",
        )
    }

    @Test
    fun tabNumberAndFingerShareTheEventAndCompeteForNearestCenter() {
        val tabPage = page(
            glyph(index = 7, kind = "notehead", x = 100.0, y = 100.0),
            glyph(index = 7, kind = "fret_number", x = 130.0, y = 300.0, width = 18.0, height = 20.0),
            glyph(index = 7, kind = "left_finger", x = 118.0, y = 320.0, width = 12.0, height = 16.0),
        )
        assertEquals(
            ScoreNoteHit(7, "fret_number"),
            scoreNoteHitOnPage(tabPage, 139.0, 310.0, 20.0),
        )
        assertEquals(
            ScoreNoteHit(7, "left_finger"),
            scoreNoteHitOnPage(tabPage, 124.0, 328.0, 20.0),
        )
    }

    @Test
    fun nearestChordNoteWinsAndFarOrDecorGlyphMisses() {
        val chord = page(
            glyph(index = 11, kind = "notehead", x = 200.0, y = 100.0),
            glyph(index = 12, kind = "notehead", x = 200.0, y = 118.0),
            glyph(index = null, kind = "staff_line", x = 200.0, y = 126.0, width = 300.0, height = 1.0),
        )
        assertEquals(12, scoreNoteHitOnPage(chord, 208.0, 132.0, 16.0)?.eventLinearIndex)
        assertEquals(11, scoreNoteHitOnPage(chord, 208.0, 108.0, 16.0)?.eventLinearIndex)
        assertNull(scoreNoteHitOnPage(chord, 208.0, 180.0, 16.0), "半径外不能靠邻近音误选")
        assertNull(scoreNoteHitOnPage(chord, 208.0, 150.0, 16.0), "无事件的装饰字形不能抢占")
    }

    @Test
    fun restIsReportedSoTheHostCanExplainWhyItHasNoFingering() {
        val restPage = page(glyph(index = 5, kind = "rest", x = 110.0, y = 140.0, width = 16.0, height = 30.0))
        assertEquals(ScoreNoteHit(5, "rest"), scoreNoteHitOnPage(restPage, 118.0, 155.0, 20.0))
    }

    @Test
    fun invalidRadiusOrEmptyPageNeverHits() {
        val p = page(glyph(index = 1, kind = "notehead", x = 0.0, y = 0.0))
        assertNull(scoreNoteHitOnPage(p, 10.0, 12.0, 0.0))
        assertNull(scoreNoteHitOnPage(p, 10.0, 12.0, -4.0))
        assertNull(scoreNoteHitOnPage(PageLayout(0, emptyList(), emptyList()), 10.0, 12.0, 20.0))
    }
}
