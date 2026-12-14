package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OmrBarlineDetectorTest {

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
            band = PixelRect(0, bandTop, 400, bandBottom),
        )
    }

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 400,
        pageHeight = 500,
        systems = listOf(
            staff(0, StaffKind.NOTATION, topLineY = 50.0, pitch = 10.0, bandTop = 25, bandBottom = 120),
            staff(1, StaffKind.NOTATION, topLineY = 200.0, pitch = 10.0, bandTop = 170, bandBottom = 260),
            staff(2, StaffKind.TAB, topLineY = 300.0, pitch = 12.0, bandTop = 270, bandBottom = 340),
        ),
        warnings = emptyList(),
    )

    private fun blob(
        id: Int,
        x: Int,
        top: Int,
        width: Int,
        height: Int,
    ): OmrBlob = OmrBlob(
        id = id,
        channel = OmrSegChannel.STEM_REST_BARLINE,
        rect = PixelRect(x, top, x + width, top + height),
        area = width * height,
        centroidX = x + width / 2.0,
        centroidY = top + height / 2.0,
        meanProbability = 0.9,
        peakProbability = 0.95f,
    )

    private fun seg(blobs: List<OmrBlob>): SegShapes = SegShapes(blobs, emptyList(), emptyList())

    @Test
    fun detectsOnlyStaffSpanningThinBlobsInNotationSystems() {
        val layout = layout()
        val barlines = listOf(
            blob(0, x = 100, top = 50, width = 2, height = 40),   // 系统 0 小节线
            blob(1, x = 60, top = 62, width = 2, height = 16),    // 符干：太矮
            blob(2, x = 120, top = 50, width = 15, height = 40),  // 太宽
            blob(3, x = 130, top = 65, width = 2, height = 30),   // 未覆盖顶线
            blob(4, x = 200, top = 200, width = 2, height = 40),  // 系统 1 小节线
            blob(5, x = 100, top = 300, width = 2, height = 48),  // TAB 区内不参与
        )

        val detected = OmrBarlineDetector().detect(seg(barlines), layout)

        assertEquals(listOf(0, 4), detected.map { it.blob.id })
        assertEquals(listOf(0, 1), detected.map { it.systemIndex })
        assertEquals(101.0, detected[0].x)
        assertEquals(201.0, detected[1].x)
    }

    @Test
    fun mergesDoubleBarlineButKeepsSeparateBarlines() {
        val layout = layout()
        val seg = seg(
            listOf(
                blob(0, x = 100, top = 50, width = 2, height = 40),
                blob(1, x = 103, top = 50, width = 2, height = 40),  // 双小节线间距 3 < 0.75*10
                blob(2, x = 200, top = 50, width = 2, height = 40),
                blob(3, x = 260, top = 50, width = 2, height = 40),  // 间距 60，独立
            ),
        )

        val detected = OmrBarlineDetector().detect(seg, layout)

        assertEquals(3, detected.size, "双线合并为一条边界")
        assertEquals(102.5, detected[0].x)
        assertEquals(0, detected[0].blob.id, "合并后保留第一条线的 blob")
        assertEquals(201.0, detected[1].x)
        assertEquals(261.0, detected[2].x)
    }

    @Test
    fun measureMapCountsBarlinesLeftOfX() {
        val layout = layout()
        val seg = seg(
            listOf(
                blob(0, x = 100, top = 50, width = 2, height = 40),
                blob(1, x = 200, top = 50, width = 2, height = 40),
                blob(2, x = 150, top = 200, width = 2, height = 40),
            ),
        )
        val map = OmrMeasureMap(OmrBarlineDetector().detect(seg, layout))

        assertEquals(3, map.measureCount(0))
        assertEquals(2, map.measureCount(1))
        assertEquals(1, map.measureCount(2), "没有小节线的系统恒为 1 个小节")
        assertEquals(1, map.measureCount(99), "未知系统不抛异常，恒为 1 个小节")

        assertEquals(0, map.measureIndexOf(0, 50.0))
        assertEquals(0, map.measureIndexOf(0, 101.0), "线本身仍属左侧小节")
        assertEquals(1, map.measureIndexOf(0, 101.5))
        assertEquals(2, map.measureIndexOf(0, 300.0))
        assertEquals(0, map.measureIndexOf(1, 120.0))
        assertEquals(1, map.measureIndexOf(1, 160.0))
        assertEquals(0, map.measureIndexOf(2, 999.0))

        assertEquals(listOf(101.0, 201.0), map.barlinesOf(0).map { it.x })
        assertEquals(emptyList(), map.barlinesOf(2))
    }

    @Test
    fun rejectsInvalidConfiguration() {
        assertFailsWith<IllegalArgumentException> { OmrBarlineDetector(minHeightInPitches = 0.0) }
        assertFailsWith<IllegalArgumentException> { OmrBarlineDetector(maxWidthInPitches = -1.0) }
        assertFailsWith<IllegalArgumentException> { OmrBarlineDetector(mergeGapInPitches = -0.1) }
    }

    @Test
    fun emptySegProducesNoBarlinesAndSingleMeasure() {
        val layout = layout()
        val map = OmrMeasureMap(OmrBarlineDetector().detect(seg(emptyList()), layout))
        assertTrue(map.barlines.isEmpty())
        assertEquals(1, map.measureCount(0))
        assertEquals(0, map.measureIndexOf(0, 300.0))
    }

    @Test
    fun realisticStemsAreNotBarlinesUnderTightCoverageTolerance() {
        val layout = layout()
        val seg = seg(
            listOf(
                // 底线符头的向上符干：长 3.5 行距=35px，从 y=90 到 y=55，顶线 50 之上还差 5px（0.5 行距）。
                blob(0, x = 150, top = 55, width = 2, height = 35),
                // 顶线符头的向下符干：从 y=50 到 y=85，离底线 90 还差 5px。
                blob(1, x = 170, top = 50, width = 2, height = 35),
                // 真正的小节线：从顶线 50 到底线 90。
                blob(2, x = 100, top = 50, width = 2, height = 40),
            ),
        )

        val detected = OmrBarlineDetector().detect(seg, layout)

        assertEquals(listOf(2), detected.map { it.blob.id }, "3.5 行距的符干不能被当成小节线")
        assertEquals(101.0, detected.single().x)
        // 旧的 ±1 行距容忍度会把上面这两根符干误判成小节线（见本批之前的行为）。
    }

    @Test
    fun coverageToleranceMustStayBelowHalfPitch() {
        assertFailsWith<IllegalArgumentException> { OmrBarlineDetector(coverageToleranceInPitches = -0.1) }
        assertFailsWith<IllegalArgumentException> { OmrBarlineDetector(coverageToleranceInPitches = 0.5) }
        assertFailsWith<IllegalArgumentException> { OmrBarlineDetector(coverageToleranceInPitches = 0.6) }
        OmrBarlineDetector(coverageToleranceInPitches = 0.49)
    }
}
