package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrNoteAssignerTest {

    private fun noteBlob(id: Int, y: Double): OmrBlob = OmrBlob(
        id = id,
        channel = OmrSegChannel.NOTEHEAD,
        rect = PixelRect(100, y.toInt(), 102, y.toInt() + 2),
        area = 4,
        centroidX = 100.5,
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

    private fun twoNotationOneTabLayout(): PageLayout = PageLayout(
        pageWidth = 300,
        pageHeight = 500,
        systems = listOf(
            staff(0, StaffKind.NOTATION, topLineY = 50.0, pitch = 10.0, bandTop = 25, bandBottom = 120),
            staff(1, StaffKind.NOTATION, topLineY = 200.0, pitch = 12.0, bandTop = 170, bandBottom = 250),
            staff(2, StaffKind.TAB, topLineY = 300.0, pitch = 13.0, bandTop = 270, bandBottom = 340),
        ),
        warnings = emptyList(),
    )

    @Test
    fun assignsStaffStepsRelativeToTopLineAndSkipsTabAndGaps() {
        val layout = twoNotationOneTabLayout()
        val ys = listOf(50.0, 55.0, 70.0, 90.0, 45.0, 125.0, 200.0, 206.0, 212.0, 300.0, 160.0)
        val notes = ys.mapIndexed { index, y -> noteBlob(index, y) }

        val assigned = OmrNoteAssigner().assign(notes, layout)

        assertEquals(notes.size, assigned.size, "未定位的符头也必须保留")
        assertEquals(notes.map { it.id }, assigned.map { it.blob.id }, "顺序与 blob 原样保留")

        // 系统 0：顶线 50、行距 10（半格 5）。
        val first = assigned[0]
        assertTrue(first.assigned)
        assertEquals(0, first.systemIndex)
        assertEquals(0, first.staffStep, "顶线 0")
        assertEquals(1, assigned[1].staffStep, "第一间 +1")
        assertEquals(4, assigned[2].staffStep, "第三线（中线）4")
        assertEquals(8, assigned[3].staffStep, "底线 8")
        assertEquals(-1, assigned[4].staffStep, "顶线上方第一间 -1")

        // 系统 0 与 1 内容带之间、以及 TAB 带内的符头不归属任何五线谱。
        assertFalse(assigned[5].assigned)
        assertNull(assigned[5].systemIndex)
        assertNull(assigned[5].staffStep)
        assertFalse(assigned[9].assigned, "TAB 系统不参与五线谱符头匹配")
        assertNull(assigned[9].systemIndex)
        assertFalse(assigned[10].assigned, "系统 1 内容带起点 170 之下才归属")

        // 系统 1：顶线 200、行距 12（半格 6）。
        val second = assigned[6]
        assertEquals(1, second.systemIndex)
        assertEquals(0, second.staffStep)
        assertEquals(1, assigned[7].staffStep, "(206-200)/6=1")
        assertEquals(2, assigned[8].staffStep, "(212-200)/6=2")
    }

    @Test
    fun bandBoundaryIsInclusiveOnTopAndExclusiveOnBottom() {
        val layout = twoNotationOneTabLayout()
        val notes = listOf(noteBlob(0, 25.0), noteBlob(1, 119.9), noteBlob(2, 120.0))
        val assigned = OmrNoteAssigner().assign(notes, layout)

        assertEquals(0, assigned[0].systemIndex, "band.top 属于该系统")
        assertEquals(0, assigned[1].systemIndex, "band.bottom 之前仍属于该系统")
        assertFalse(assigned[2].assigned, "band.bottom 恰好是开区间右端，不能重复归属")
    }

    @Test
    fun emptyInputsAndEmptyLayoutAreSafe() {
        assertTrue(OmrNoteAssigner().assign(emptyList(), twoNotationOneTabLayout()).isEmpty())
        val noNotation = PageLayout(
            pageWidth = 300,
            pageHeight = 500,
            systems = listOf(staff(0, StaffKind.TAB, 50.0, 13.0, 20, 150)),
            warnings = listOf("test"),
        )
        val result = OmrNoteAssigner().assign(listOf(noteBlob(0, 60.0)), noNotation)
        assertFalse(result.single().assigned, "只有 TAB 的页面没有任何五线谱符头可归属")
    }

    @Test
    fun noteheadRecordsRequireSystemAndStepTogether() {
        val blob = noteBlob(0, 50.0)
        assertFailsWith<IllegalArgumentException> { OmrNotehead(blob, 0, null) }
        assertFailsWith<IllegalArgumentException> { OmrNotehead(blob, null, 4) }
        assertTrue(OmrNotehead(blob, 0, 4).assigned)
        assertFalse(OmrNotehead(blob, null, null).assigned)
    }

    // ── 与版面切分、预处理、连通域提取的集成 ────────────────────────────────

    private fun whitePage(width: Int, height: Int): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { 255.toByte() })

    private fun drawStaff(image: GrayImage, topY: Int, pitch: Int) {
        for (i in 0 until 5) {
            val y = topY + i * pitch
            for (x in 24 until image.width - 24) {
                image.pixels[y * image.width + x] = 0
            }
        }
    }

    private class SegMapBuilder(private val width: Int, private val height: Int) {
        private val ids = ByteArray(width * height)
        private val probabilities = FloatArray(width * height * 4)

        fun square(left: Int, top: Int, channel: Int, probability: Float) {
            for (y in top until top + 2) {
                for (x in left until left + 2) {
                    val index = y * width + x
                    ids[index] = channel.toByte()
                    probabilities[index * 4 + channel] = probability
                }
            }
        }

        fun build(): OmrClassMap = OmrClassMap(width, height, 4, ids, probabilities, 1)
    }

    @Test
    fun integratesPreparedPageLayoutWithSegNoteheadBlobs() {
        val page = whitePage(320, 400)
        drawStaff(page, topY = 60, pitch = 10)
        drawStaff(page, topY = 160, pitch = 10)
        val spec = OmrModelSpec.SEG_NET.copy(patchSize = 32)
        val preprocessor = OmrPreprocessor(spec = spec, targetPixels = 320.0 * 400.0, step = 16)

        val prepared = preprocessor.preparePage(page)
        assertEquals(320, prepared.width)
        assertEquals(400, prepared.height)
        val layout = detectPageLayout(prepared)
        assertEquals(2, layout.notationSystems().size, "准备后的页面上应切出两个五线谱：${layout.warnings}")
        val firstSystem = layout.notationSystems()[0]
        val secondSystem = layout.notationSystems()[1]
        assertEquals(60.0, firstSystem.topLineY, "1px 线的中心就在第 60 行")
        assertEquals(160.0, secondSystem.topLineY)

        // 符头 1 放在第一谱表第二线附近（2×2 像素块），符头 2 在第二谱表顶线，符头 3 在页眉。
        val map = SegMapBuilder(320, 400)
            .apply {
                square(50, 10, OmrSegChannel.NOTEHEAD, 0.9f)
                square(100, 69, OmrSegChannel.NOTEHEAD, 0.9f)
                square(200, 160, OmrSegChannel.NOTEHEAD, 0.9f)
                square(120, 120, OmrSegChannel.STEM_REST_BARLINE, 0.8f) // 非符头通道不参与
            }
            .build()
        val shapes = OmrShapeExtractor().extractSeg(map)
        assertEquals(3, shapes.noteheads.size)

        val assigned = OmrNoteAssigner().assign(shapes.noteheads, layout)

        assertFalse(assigned[0].assigned, "页眉的符头不在任何内容带内")
        assertEquals(firstSystem.index, assigned[1].systemIndex)
        assertEquals(2, assigned[1].staffStep, "2×2 块质心 69.5，位于第二线 70 附近")
        assertEquals(secondSystem.index, assigned[2].systemIndex)
        assertEquals(0, assigned[2].staffStep, "2×2 块质心 160.5，贴第二谱表顶线")
    }

    @Test
    fun zeroLinePitchIsRejectedInsteadOfReturningGarbage() {
        val layout = PageLayout(
            pageWidth = 100,
            pageHeight = 100,
            systems = listOf(
                StaffSystem(
                    index = 0,
                    kind = StaffKind.NOTATION,
                    lines = (0 until 5).map { StaffLine(10.0 + it, 1) },
                    linePitchPx = 0.0,
                    band = PixelRect(0, 0, 100, 100),
                ),
            ),
            warnings = emptyList(),
        )
        assertFailsWith<IllegalArgumentException> {
            OmrNoteAssigner().assign(listOf(noteBlob(0, 50.0)), layout)
        }
    }
}
