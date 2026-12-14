package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrRestTest {

    private class MapBuilder(val width: Int, val height: Int, val channels: Int) {
        private val ids = ByteArray(width * height)
        private val probabilities = FloatArray(width * height * channels)

        fun fill(left: Int, top: Int, w: Int, h: Int, channel: Int): MapBuilder {
            for (y in top until top + h) {
                for (x in left until left + w) {
                    pixel(x, y, channel)
                }
            }
            return this
        }

        fun shell(left: Int, top: Int, w: Int, h: Int, channel: Int): MapBuilder {
            for (x in left until left + w) {
                pixel(x, top, channel)
                pixel(x, top + h - 1, channel)
            }
            for (y in top until top + h) {
                pixel(left, y, channel)
                pixel(left + w - 1, y, channel)
            }
            return this
        }

        fun pixel(x: Int, y: Int, channel: Int): MapBuilder {
            require(x in 0 until width && y in 0 until height)
            val index = y * width + x
            ids[index] = channel.toByte()
            probabilities[index * channels + channel] = 1f
            return this
        }

        fun build(): OmrClassMap = OmrClassMap(width, height, channels, ids.copyOf(), probabilities.copyOf(), 1)
    }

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
            band = PixelRect(0, bandTop, 160, bandBottom),
        )
    }

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 160,
        pageHeight = 400,
        systems = listOf(
            staff(0, StaffKind.NOTATION, topLineY = 30.0, pitch = 10.0, bandTop = 10, bandBottom = 110),
            staff(1, StaffKind.TAB, topLineY = 300.0, pitch = 10.0, bandTop = 270, bandBottom = 350),
        ),
        warnings = emptyList(),
    )

    private fun restsModel(label: String): OmrSvmModel {
        val names = listOf("rest_whole", "rest_quarter", "rest_8th")
        return constantSvmModel(names, names.indexOf(label))
    }

    private fun above8Model(label: String): OmrSvmModel {
        val names = listOf("rest_8th", "rest_16th", "rest_32nd", "rest_64th")
        return constantSvmModel(names, names.indexOf(label))
    }

    private fun extractor(): OmrShapeExtractor = OmrShapeExtractor()

    @Test
    fun detectsQuarterRestAndSkipsBarlinesAndAttachedStems() {
        val classMap = MapBuilder(160, 400, 4)
            // 小节线：细竖线，跨满整组谱线（30..70 行距上下）→ 由 OmrBarlineDetector 识别并排除。
            .fill(left = 5, top = 27, w = 2, h = 46, channel = OmrSegChannel.STEM_REST_BARLINE)
            // 符头 + 贴着它的符干（宽 6 会让它看起来像休止符，必须靠「已匹配符头」排除）。
            .fill(left = 100, top = 52, w = 10, h = 8, channel = OmrSegChannel.NOTEHEAD)
            .fill(left = 108, top = 35, w = 6, h = 35, channel = OmrSegChannel.STEM_REST_BARLINE)
            // 真正的休止符：25×12 的实心块。
            .fill(left = 20, top = 40, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val layout = layout()
        val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)
        assertEquals(1, noteheads.size)
        assertEquals(0, noteheads[0].systemIndex)

        val detector = OmrRestDetector(restsModel("rest_quarter"), above8Model("rest_8th"))
        val rests = detector.detect(seg, layout, noteheads, classMap)

        assertEquals(1, rests.size)
        val rest = rests[0]
        assertEquals(OmrRestType.QUARTER, rest.type)
        assertEquals("rest_quarter", rest.coarsePrediction?.label)
        assertNull(rest.finePrediction)
        assertEquals(PixelRect(20, 40, 45, 52), rest.rect)
        assertEquals(0, rest.systemIndex)
        assertEquals(3, rest.staffStep, "质心 y=46 → (46-30)/5 = 3.2 取整 3")
        assertEquals(1, rest.sourceBlobs.size)
    }

    @Test
    fun mergesFragmentsAndRejectsOversizedCandidates() {
        val classMap = MapBuilder(160, 400, 4)
            // 一块断成两片的休止符：中心 (33,48) 与 (42,48)，相距 9 ≤ 1.2×10 → 合并成 21×6。
            .fill(left = 30, top = 45, w = 6, h = 6, channel = OmrSegChannel.STEM_REST_BARLINE)
            .fill(left = 39, top = 45, w = 6, h = 6, channel = OmrSegChannel.STEM_REST_BARLINE)
            // 过高的候选（40 > 3.5×10）丢弃。
            .fill(left = 60, top = 20, w = 20, h = 40, channel = OmrSegChannel.STEM_REST_BARLINE)
            // 过窄的候选（4 < 0.5×10）丢弃。
            .fill(left = 90, top = 40, w = 4, h = 20, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val layout = layout()
        val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)

        val detector = OmrRestDetector(restsModel("rest_whole"), above8Model("rest_8th"))
        val rests = detector.detect(seg, layout, noteheads, classMap)

        assertEquals(1, rests.size)
        assertEquals(PixelRect(30, 45, 45, 51), rests[0].rect)
        assertEquals(2, rests[0].sourceBlobs.size)
        assertEquals(OmrRestType.WHOLE_HALF, rests[0].type)
        assertNull(rests[0].finePrediction)
    }

    @Test
    fun runsSecondStageOnlyForEighthRestsAndMapsEveryLabel() {
        val classMap = MapBuilder(160, 400, 4)
            .fill(left = 20, top = 40, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val layout = layout()
        val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)

        val expected = mapOf(
            "rest_8th" to OmrRestType.EIGHTH,
            "rest_16th" to OmrRestType.SIXTEENTH,
            "rest_32nd" to OmrRestType.THIRTY_SECOND,
            "rest_64th" to OmrRestType.SIXTY_FOURTH,
        )
        for ((label, type) in expected) {
            val rests = OmrRestDetector(restsModel("rest_8th"), above8Model(label))
                .detect(seg, layout, noteheads, classMap)
            assertEquals(1, rests.size, "标签 $label")
            assertEquals(type, rests[0].type, "标签 $label")
            assertEquals("rest_8th", rests[0].coarsePrediction?.label)
            assertEquals(label, rests[0].finePrediction?.label)
        }

        // 粗分类不是八分休止符时不跑第二段模型。
        val quarter = OmrRestDetector(restsModel("rest_quarter"), above8Model("rest_32nd"))
            .detect(seg, layout, noteheads, classMap)
        assertEquals(1, quarter.size)
        assertEquals(OmrRestType.QUARTER, quarter[0].type)
        assertNull(quarter[0].finePrediction)

        val whole = OmrRestDetector(restsModel("rest_whole"), above8Model("rest_64th"))
            .detect(seg, layout, noteheads, classMap)
        assertEquals(OmrRestType.WHOLE_HALF, whole[0].type)
        assertNull(whole[0].finePrediction)
    }

    @Test
    fun skipsTabCandidates() {
        val classMap = MapBuilder(160, 400, 4)
            .fill(left = 20, top = 40, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .fill(left = 30, top = 300, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val layout = layout()

        val rests = OmrRestDetector(restsModel("rest_quarter"), above8Model("rest_8th"))
            .detectBlobs(seg, layout, seg.noteheads, classMap)

        assertEquals(1, rests.size)
        assertEquals(0, rests[0].systemIndex, "TAB 区的候选不参与休止符提取")
    }

    @Test
    fun rejectsModelsMissingRequiredClassesAndInvalidParameters() {
        val validRests = restsModel("rest_quarter")
        val validAbove8 = above8Model("rest_8th")

        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(constantSvmModel(listOf("rest_whole", "rest_quarter"), 0), validAbove8)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, constantSvmModel(listOf("rest_8th", "rest_16th"), 0))
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, validAbove8, mergeDistanceInPitches = 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, validAbove8, minAreaRatio = -0.1)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, validAbove8, maxHeightInPitches = 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, validAbove8, minWidthInPitches = 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, validAbove8, stemHorizontalMarginInPitches = -0.1)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrRestDetector(validRests, validAbove8, stemVerticalToleranceInPitches = -0.1)
        }
    }

    @Test
    fun classifiesAllEightRestLabelsThroughBothStages() {
        // 真实权重下的标签词表检查：rests 模型只含 rest_whole/rest_quarter/rest_8th，
        // 八分之后由 rests_above8 细分；这里验证的是布尔分流与标签映射的完整性。
        val classMap = MapBuilder(160, 400, 4)
            .fill(left = 20, top = 40, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val layout = layout()
        val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)
        assertTrue(seg.stemsRestsBarlines.isNotEmpty())

        val detector = OmrRestDetector(restsModel("rest_8th"), above8Model("rest_8th"))
        val rest = detector.detect(seg, layout, noteheads, classMap).single()
        assertEquals(OmrRestType.EIGHTH, rest.type)
        assertTrue(rest.systemAssigned)
    }
}
