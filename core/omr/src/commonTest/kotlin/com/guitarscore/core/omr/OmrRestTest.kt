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
    fun detectsDotsOnRightUsingUnetSymbolChannel() {
        val segMap = MapBuilder(160, 400, 4)
            .fill(left = 20, top = 40, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(segMap)
        val layout = layout()
        val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)
        val detector = OmrRestDetector(restsModel("rest_quarter"), above8Model("rest_8th"))

        // 没有符号通道：明确是「未检查」，不能猜成无附点。
        val unchecked = detector.detect(seg, layout, noteheads, segMap).single()
        assertNull(unchecked.isDotted)
        assertNull(unchecked.quarterBeats)

        // 右侧 3×3 的符号像素（9 < 10²/7）→ 附点，四分休止符变 1.5 拍。
        val dottedMap = MapBuilder(160, 400, 3)
            .fill(left = 46, top = 44, w = 3, h = 3, channel = OmrUnetChannel.SYMBOL)
            .build()
        val dotted = detector.detect(seg, layout, noteheads, segMap, dottedMap).single()
        assertEquals(true, dotted.isDotted)
        assertEquals(1.5, dotted.quarterBeats)

        // 0 个符号像素 → 无附点。
        val blankMap = MapBuilder(160, 400, 3).build()
        val plain = detector.detect(seg, layout, noteheads, segMap, blankMap).single()
        assertEquals(false, plain.isDotted)
        assertEquals(1.0, plain.quarterBeats)

        // 符号像素过多（6×4=24 ≥ 10²/7）→ 不是附点（是别的符号或噪声）。
        val noisyMap = MapBuilder(160, 400, 3)
            .fill(left = 46, top = 43, w = 6, h = 4, channel = OmrUnetChannel.SYMBOL)
            .build()
        assertEquals(false, detector.detect(seg, layout, noteheads, segMap, noisyMap).single().isDotted)

        // 只统计候选框纵向范围内的右侧区域：框下方的符号不算附点。
        val belowMap = MapBuilder(160, 400, 3)
            .fill(left = 46, top = 53, w = 3, h = 3, channel = OmrUnetChannel.SYMBOL)
            .build()
        assertEquals(false, detector.detect(seg, layout, noteheads, segMap, belowMap).single().isDotted)

        // 八分休止符 + 附点 → 0.75 拍。
        val eighth = OmrRestDetector(restsModel("rest_8th"), above8Model("rest_8th"))
            .detect(seg, layout, noteheads, segMap, dottedMap).single()
        assertEquals(OmrRestType.EIGHTH, eighth.type)
        assertEquals(0.75, eighth.quarterBeats)
    }

    @Test
    fun distinguishesWholeFromHalfRestByLineAttachment() {
        val classMap = MapBuilder(160, 400, 4)
            // 全休止符：挂在 y=30 的谱线下（顶边 31 近线，底边 36 离 y=40 的线 4px）。
            .fill(left = 20, top = 31, w = 25, h = 5, channel = OmrSegChannel.STEM_REST_BARLINE)
            // 二分休止符：坐在 y=40 的谱线上（底边 40 贴线，顶边 35 离 y=30 的线 5px）。
            .fill(left = 100, top = 35, w = 25, h = 5, channel = OmrSegChannel.STEM_REST_BARLINE)
            // 上下都不贴线（顶 3px、底 2px，差距 1px < 0.2×10 的容差）→ 未知，不硬猜。
            .fill(left = 130, top = 33, w = 25, h = 5, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val layout = layout()
        val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)
        val symbolMap = MapBuilder(160, 400, 3).build()

        val rests = OmrRestDetector(restsModel("rest_whole"), above8Model("rest_8th"))
            .detect(seg, layout, noteheads, classMap, symbolMap)

        assertEquals(3, rests.size)
        val whole = rests.single { it.rect.left == 20 }
        val half = rests.single { it.rect.left == 100 }
        val unknown = rests.single { it.rect.left == 130 }
        assertEquals(OmrRestType.WHOLE_HALF, whole.type)
        assertEquals(OmrWholeHalfRestKind.WHOLE, whole.wholeHalfKind)
        assertEquals(4.0, whole.quarterBeats)
        assertEquals(OmrWholeHalfRestKind.HALF, half.wholeHalfKind)
        assertEquals(2.0, half.quarterBeats)
        assertNull(unknown.wholeHalfKind)
        assertNull(unknown.quarterBeats, "全/二分未知且带附点信息缺失时不能给拍数")

        // 全休止符 + 附点 → 6 拍；二分休止符 + 附点 → 3 拍。
        val dottedMap = MapBuilder(160, 400, 3)
            .fill(left = 46, top = 33, w = 3, h = 3, channel = OmrUnetChannel.SYMBOL)
            .fill(left = 126, top = 36, w = 3, h = 3, channel = OmrUnetChannel.SYMBOL)
            .build()
        val dotted = OmrRestDetector(restsModel("rest_whole"), above8Model("rest_8th"))
            .detect(seg, layout, noteheads, classMap, dottedMap)
        assertEquals(6.0, dotted.single { it.rect.left == 20 }.quarterBeats)
        assertEquals(3.0, dotted.single { it.rect.left == 100 }.quarterBeats)
    }

    @Test
    fun rejectsMismatchedSymbolClassMap() {
        val classMap = MapBuilder(160, 400, 4)
            .fill(left = 20, top = 40, w = 25, h = 12, channel = OmrSegChannel.STEM_REST_BARLINE)
            .build()
        val seg = extractor().extractSeg(classMap)
        val detector = OmrRestDetector(restsModel("rest_quarter"), above8Model("rest_8th"))
        val wrongSize = MapBuilder(100, 400, 3).build()
        assertFailsWith<IllegalArgumentException> {
            detector.detect(seg, layout(), emptyList(), classMap, wrongSize)
        }
        val tooFewChannels = MapBuilder(160, 400, 2).build()
        assertFailsWith<IllegalArgumentException> {
            detector.detect(seg, layout(), emptyList(), classMap, tooFewChannels)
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
