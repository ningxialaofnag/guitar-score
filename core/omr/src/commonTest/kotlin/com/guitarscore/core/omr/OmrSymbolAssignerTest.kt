package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrSymbolAssignerTest {

    private fun blob(id: Int, y: Double, x: Double = 100.0): OmrBlob = OmrBlob(
        id = id,
        channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL,
        rect = PixelRect(x.toInt(), y.toInt() - 5, x.toInt() + 5, y.toInt() + 5),
        area = 25,
        centroidX = x,
        centroidY = y,
        meanProbability = 0.9,
        peakProbability = 0.95f,
    )

    private fun staff(
        index: Int,
        kind: StaffKind,
        topLineY: Double,
        pitch: Double,
        bandTop: Int,
        bandBottom: Int,
    ): StaffSystem {
        val count = if (kind == StaffKind.TAB) 6 else 5
        return StaffSystem(
            index = index,
            kind = kind,
            lines = (0 until count).map { StaffLine(topLineY + it * pitch, 1) },
            linePitchPx = pitch,
            band = PixelRect(0, bandTop, 300, bandBottom),
        )
    }

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 300,
        pageHeight = 500,
        systems = listOf(
            staff(0, StaffKind.NOTATION, 50.0, 10.0, bandTop = 25, bandBottom = 120),
            staff(1, StaffKind.NOTATION, 200.0, 12.0, bandTop = 170, bandBottom = 250),
            staff(2, StaffKind.TAB, 300.0, 13.0, bandTop = 270, bandBottom = 340),
        ),
        warnings = emptyList(),
    )

    @Test
    fun assignsBlobsToNotationSystemsWithStaffStep() {
        val layout = layout()
        val blobs = listOf(
            blob(0, y = 50.0),
            blob(1, y = 55.0),
            blob(2, y = 70.0),
            blob(3, y = 300.0),
            blob(4, y = 150.0),
            blob(5, y = 206.0),
        )

        val placed = OmrSymbolAssigner().assign(blobs, layout)

        assertEquals(blobs.size, placed.size)
        assertEquals(blobs.map { it.id }, placed.map { it.blob.id }, "顺序与 blob 原样保留")
        assertEquals(0, placed[0].systemIndex)
        assertEquals(0, placed[0].staffStep, "顶线 0")
        assertEquals(1, placed[1].staffStep, "第一间 +1")
        assertEquals(4, placed[2].staffStep, "第三线（中线）4")
        assertTrue(placed[0].assigned)

        assertFalse(placed[3].assigned, "TAB 系统不参与")
        assertNull(placed[3].systemIndex)
        assertNull(placed[3].staffStep)
        assertFalse(placed[4].assigned, "系统内容带之间不归属")
        assertEquals(1, placed[5].systemIndex)
        assertEquals(1, placed[5].staffStep, "系统 1 顶线 200、半格 6：y=206 -> 1")
    }

    @Test
    fun emptyLayoutLeavesEveryBlobUnplaced() {
        val blobs = listOf(blob(0, y = 50.0), blob(1, y = 500.0))
        val placed = OmrSymbolAssigner().assign(blobs, PageLayout.EMPTY)
        assertEquals(2, placed.size)
        assertTrue(placed.all { !it.assigned && it.systemIndex == null && it.staffStep == null })
    }
}
