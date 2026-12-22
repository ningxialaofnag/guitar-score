package com.guitarscore.core.recognition

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.Point
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.PageGeometry
import com.guitarscore.core.recognition.preprocess.PreprocessConfig
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RecognitionSkeletonTest {
    private fun assertClose(expected: Double, actual: Double, eps: Double = 1e-8) {
        assertTrue(abs(expected - actual) <= eps, "expected $expected got $actual")
    }

    @Test fun schemaVersionsMatchFrozenContracts() {
        assertEquals("recognition.page_manifest/1.0", RecognitionSchemaVersions.PAGE_MANIFEST)
        assertEquals("recognition.line_result/1.0", RecognitionSchemaVersions.LINE_RESULT)
        assertEquals("recognition.violation/1.0", RecognitionSchemaVersions.VIOLATION)
        assertEquals("recognition.evidence/1.0", RecognitionSchemaVersions.EVIDENCE)
    }

    @Test fun bboxRejectsReversedCoordinates() {
        assertFailsWith<IllegalArgumentException> { BBox(10.0, 0.0, 5.0, 4.0) }
        assertFailsWith<IllegalArgumentException> { BBox(0.0, 10.0, 5.0, 4.0) }
        assertEquals(8.0, BBox(2.0, 3.0, 10.0, 7.0).width)
    }

    @Test fun pageQualityUsesOnlyContractStatuses() {
        assertFailsWith<IllegalArgumentException> { PageQuality("ok", emptyList()) }
        assertEquals("pass", PageQuality("pass", emptyList()).status)
    }

    @Test fun preprocessDefaultsMatchInitialValuesInManual() {
        val c = PreprocessConfig()
        assertEquals(600.0, c.targetRenderDpi)
        assertEquals(12, c.maxSystemsPerPage)
        assertEquals(40, c.minSystemHeightPx)
        assertEquals(0.6, c.maxDeskewDeg)
        assertEquals(0.1, c.deskewSkipBelowDeg)
        assertEquals(28, c.systemPaddingPx)
        assertEquals("v21-s1-0.2", c.preprocessVersion)
        assertEquals(0.70, c.staffRowInkCoverage)
        assertEquals(0.25, c.staffGapToleranceRatio)
        assertEquals(0.10, c.staffLineMinRunRatio)
        assertEquals(false, c.backgroundNormalize)
    }

    @Test fun grayPageCropKeepsRequestedPixels() {
        val p = GrayPage(4, 3, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12))
        val c = p.crop(1, 1, 3, 3)
        assertEquals(2, c.width)
        assertEquals(2, c.height)
        assertEquals(listOf(6, 7, 10, 11), (0 until 4).map { c[it % 2, it / 2] })
        assertFailsWith<IllegalArgumentException> { p.crop(0, 0, 5, 1) }
    }

    @Test fun affineTransformRoundTrips() {
        val t = Transform(offsetX = 120.0, offsetY = -30.0, scaleX = 1.5, scaleY = 2.0, rotationDeg = 17.5)
        val crop = Point(300.0, 450.0)
        val page = PageGeometry.cropToPage(t, crop)
        val back = PageGeometry.pageToCrop(t, page)
        assertClose(crop.x, back.x, 1e-8)
        assertClose(crop.y, back.y, 1e-8)
    }

    @Test fun ninetyDegreeBoxMapsToExpectedPageBounds() {
        val t = Transform(offsetX = 0.0, offsetY = 0.0, scaleX = 1.0, scaleY = 1.0, rotationDeg = 90.0)
        val page = PageGeometry.cropBoxToPage(t, BBox(0.0, 0.0, 10.0, 20.0))
        assertClose(-20.0, page.x0, 1e-8)
        assertClose(0.0, page.x1, 1e-8)
        assertClose(0.0, page.y0, 1e-8)
        assertClose(10.0, page.y1, 1e-8)
    }

    @Test fun lineNormalizedBoxMapsBackToPage() {
        val t = Transform(offsetX = 200.0, offsetY = 100.0, scaleX = 2.0, scaleY = 2.0, rotationDeg = 0.0)
        val page = PageGeometry.lineBoxToPage(t, cropW = 500, cropH = 200, normalized = BBox(0.1, 0.2, 0.3, 0.6))
        assertClose(300.0, page.x0, 1e-8)
        assertClose(180.0, page.y0, 1e-8)
        assertClose(500.0, page.x1, 1e-8)
        assertClose(340.0, page.y1, 1e-8)
    }

    @Test fun homographyRoundTrips() {
        val h = listOf(1.01, 0.01, 15.0, -0.02, 0.99, 25.0, 0.00002, -0.00001, 1.0)
        val t = Transform(offsetX = 0.0, offsetY = 0.0, scaleX = 1.0, scaleY = 1.0, rotationDeg = 0.0, perspective = h)
        val crop = Point(387.0, 215.0)
        val page = PageGeometry.cropToPage(t, crop)
        val back = PageGeometry.pageToCrop(t, page)
        assertClose(crop.x, back.x, 1e-7)
        assertClose(crop.y, back.y, 1e-7)
    }

    @Test fun singularHomographyIsRejected() {
        val t = Transform(0.0, 0.0, 1.0, 1.0, 0.0, perspective = listOf(1.0, 2.0, 3.0, 2.0, 4.0, 6.0, 0.0, 0.0, 1.0))
        assertFailsWith<IllegalArgumentException> { PageGeometry.pageToCrop(t, Point(1.0, 1.0)) }
    }
}
