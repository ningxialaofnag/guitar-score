package com.guitarscore.app.omr

import kotlin.test.Test
import kotlin.test.assertEquals

/** R105：校对页六线谱数字「左右拖改品、上下拖换弦」的纯边界。 */
class ProofreadingTabDragTest {
    @Test
    fun dominantDirectionPicksFretOrStringAxis() {
        assertEquals(DirectTabDragAxis.FRET, directTabDragAxis(24f, 5f))
        assertEquals(DirectTabDragAxis.FRET, directTabDragAxis(-18f, 9f))
        assertEquals(DirectTabDragAxis.STRING, directTabDragAxis(5f, 24f))
        assertEquals(DirectTabDragAxis.STRING, directTabDragAxis(10f, -16f))
        assertEquals(DirectTabDragAxis.FRET, directTabDragAxis(12f, 12f), "平手时先按左右拖改品，结果确定")
    }

    @Test
    fun horizontalDragChangesOnlyFretAndClampsZeroToNineteen() {
        assertEquals(DirectTabFingering(3, 5), directTabDragTarget(3, 4, DirectTabDragAxis.FRET, 1))
        assertEquals(DirectTabFingering(3, 3), directTabDragTarget(3, 4, DirectTabDragAxis.FRET, -1))
        assertEquals(DirectTabFingering(3, 0), directTabDragTarget(3, 4, DirectTabDragAxis.FRET, -99))
        assertEquals(DirectTabFingering(3, 19), directTabDragTarget(3, 4, DirectTabDragAxis.FRET, 99))
        assertEquals(DirectTabFingering(3, 4), directTabDragTarget(3, 4, DirectTabDragAxis.FRET, 0))
    }

    @Test
    fun verticalDragChangesOnlyStringWithTopAndBottomClamp() {
        assertEquals(DirectTabFingering(4, 4), directTabDragTarget(3, 4, DirectTabDragAxis.STRING, 1),
            "向下拖一格应换到更粗的 4 弦，品不动")
        assertEquals(DirectTabFingering(2, 4), directTabDragTarget(3, 4, DirectTabDragAxis.STRING, -1))
        assertEquals(DirectTabFingering(6, 4), directTabDragTarget(3, 4, DirectTabDragAxis.STRING, 99),
            "拖过第 6 弦夹住不绕回")
        assertEquals(DirectTabFingering(1, 4), directTabDragTarget(3, 4, DirectTabDragAxis.STRING, -99),
            "拖过第 1 弦夹住不绕回")
        assertEquals(DirectTabFingering(3, 4), directTabDragTarget(3, 4, DirectTabDragAxis.STRING, 0))
    }

    @Test
    fun boundsAreAlsoProtectedWhenTheStartingPointWasOutOfRange() {
        assertEquals(DirectTabFingering(1, 0), directTabDragTarget(0, -3, DirectTabDragAxis.FRET, 0))
        assertEquals(DirectTabFingering(6, 19), directTabDragTarget(8, 25, DirectTabDragAxis.STRING, 0))
    }
}
