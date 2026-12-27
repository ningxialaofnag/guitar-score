package com.guitarscore.app.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ProofreadingViewportTest {
    @Test
    fun fitCentersImageInsideCanvas() {
        val rect = ProofreadingViewport.fit(
            imageWidth = 1000,
            imageHeight = 2000,
            canvasWidth = 400f,
            canvasHeight = 400f,
        )
        assertEquals(100f, rect.left, 0.001f)
        assertEquals(0f, rect.top, 0.001f)
        assertEquals(200f, rect.width, 0.001f)
        assertEquals(400f, rect.height, 0.001f)
    }

    @Test
    fun fitReturnsEmptyRectForInvalidSizes() {
        assertEquals(
            ProofreadingViewport.FitRect(0f, 0f, 0f, 0f),
            ProofreadingViewport.fit(0, 2000, 400f, 400f),
        )
        assertEquals(
            ProofreadingViewport.FitRect(0f, 0f, 0f, 0f),
            ProofreadingViewport.fit(1000, 2000, 0f, 400f),
        )
    }

    @Test
    fun zoomedCanvasMapsTapToTheSameImagePoint() {
        // 同一张 1000x2000 的图：1 倍画布 400x400，2 倍画布 800x800。
        val atOne = ProofreadingViewport.normalizeTap(1000, 2000, 400f, 400f, 200f, 100f)
        val atTwo = ProofreadingViewport.normalizeTap(1000, 2000, 800f, 800f, 400f, 200f)
        assertNotNull(atOne)
        assertNotNull(atTwo)
        assertEquals(atOne.first, atTwo.first, 0.0001f)
        assertEquals(atOne.second, atTwo.second, 0.0001f)
        assertEquals(0.5f, atTwo.first, 0.0001f)
        assertEquals(0.25f, atTwo.second, 0.0001f)
    }

    @Test
    fun normalizeTapClampsOutsideTheImageAndRejectsEmptyCanvas() {
        assertEquals(
            0f to 0f,
            ProofreadingViewport.normalizeTap(1000, 2000, 400f, 400f, -100f, -100f),
        )
        assertEquals(
            1f to 1f,
            ProofreadingViewport.normalizeTap(1000, 2000, 400f, 400f, 900f, 900f),
        )
        assertNull(ProofreadingViewport.normalizeTap(0, 0, 400f, 400f, 10f, 10f))
    }

    @Test
    fun zoomStepsAreAscendingAndStartAtFitPage() {
        assertEquals(1f, PROOFREADING_ZOOM_STEPS.first())
        assertEquals(PROOFREADING_ZOOM_STEPS.sorted(), PROOFREADING_ZOOM_STEPS)
        assertEquals(PROOFREADING_ZOOM_STEPS.size, PROOFREADING_ZOOM_STEPS.distinct().size)
        assert(PROOFREADING_ZOOM_STEPS.last() > 1f)
    }
}
