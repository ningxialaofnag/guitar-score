package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrRhythmTest {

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

    /** 单系统五线谱：顶线 50、行距 10、内容带 25..125；再加一个 TAB 系统在下方。 */
    private fun layout(): PageLayout = PageLayout(
        pageWidth = 400,
        pageHeight = 500,
        systems = listOf(
            staff(0, StaffKind.NOTATION, topLineY = 50.0, pitch = 10.0, bandTop = 25, bandBottom = 125),
            staff(1, StaffKind.TAB, topLineY = 300.0, pitch = 10.0, bandTop = 270, bandBottom = 350),
        ),
        warnings = emptyList(),
    )

    private fun blob(
        id: Int,
        channel: Int,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        enclosedHoleArea: Int = 0,
    ): OmrBlob = OmrBlob(
        id = id,
        channel = channel,
        rect = PixelRect(left, top, left + width, top + height),
        area = width * height,
        centroidX = left + width / 2.0,
        centroidY = top + height / 2.0,
        meanProbability = 0.9,
        peakProbability = 0.95f,
        enclosedHoleArea = enclosedHoleArea,
    )

    private fun seg(stems: List<OmrBlob>): SegShapes =
        SegShapes(stemsRestsBarlines = stems, noteheads = emptyList(), clefsKeysAccidentals = emptyList())

    private fun solidNotehead(id: Int, left: Int, top: Int = 65): OmrBlob =
        blob(id, OmrSegChannel.NOTEHEAD, left, top, width = 12, height = 10)

    /** 空心符头：12×10 的包围盒，中空 20 像素。 */
    private fun hollowNotehead(id: Int, left: Int, top: Int = 65): OmrBlob =
        blob(id, OmrSegChannel.NOTEHEAD, left, top, width = 12, height = 10, enclosedHoleArea = 20)

    private fun placed(blob: OmrBlob): OmrNotehead = OmrNotehead(blob, systemIndex = 0, staffStep = 4)

    // ---------------------------------------------------------------- 符头实心/空心

    @Test
    fun enclosedHoleDecidesHollowEvenWhenFillRatioLooksSolid() {
        // 粗笔画空心符头：7×7 外框内空 3×3 → 面积 40、包围盒 49、填充率 0.816（若只看填充率会判实心）。
        val ring = OmrBlob(
            id = 0, channel = OmrSegChannel.NOTEHEAD,
            rect = PixelRect(0, 0, 7, 7), area = 40,
            centroidX = 3.5, centroidY = 3.5,
            meanProbability = 0.9, peakProbability = 0.95f,
            enclosedHoleArea = 9,
        )
        assertEquals(0.816, ring.fillRatio, 0.02)
        val classifier = OmrNoteheadFillClassifier()

        assertEquals(OmrNoteheadFill.HOLLOW, classifier.classify(ring), "洞优先于填充率")
    }

    @Test
    fun classifierFallsBackToFillRatioWhenThereIsNoHole() {
        val classifier = OmrNoteheadFillClassifier(solidMinFillRatio = 0.62, hollowMaxFillRatio = 0.50)
        fun fillBlob(area: Int): OmrBlob = OmrBlob(
            id = 0, channel = OmrSegChannel.NOTEHEAD,
            rect = PixelRect(0, 0, 10, 10), area = area,
            centroidX = 5.0, centroidY = 5.0,
            meanProbability = 0.9, peakProbability = 0.95f,
        )

        assertEquals(OmrNoteheadFill.SOLID, classifier.classify(fillBlob(75)))
        assertEquals(OmrNoteheadFill.AMBIGUOUS, classifier.classify(fillBlob(55)), "两条阈值之间为灰区")
        assertEquals(OmrNoteheadFill.HOLLOW, classifier.classify(fillBlob(45)))
        assertEquals(OmrNoteheadFill.SOLID, classifier.classify(fillBlob(100)))
    }

    @Test
    fun tinyHoleDoesNotOverrideSolidFill() {
        // 2 像素的「洞」低于 holeMinPixels=3，视为噪点；填充率 0.9 仍判实心。
        val noise = blob(
            id = 0, channel = OmrSegChannel.NOTEHEAD,
            left = 0, top = 0, width = 10, height = 10, enclosedHoleArea = 2,
        ).copy(area = 90)
        assertEquals(OmrNoteheadFill.SOLID, OmrNoteheadFillClassifier().classify(noise))
    }

    @Test
    fun fillClassifierRejectsInvalidThresholds() {
        assertFailsWith<IllegalArgumentException> {
            OmrNoteheadFillClassifier(solidMinFillRatio = 1.5)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrNoteheadFillClassifier(solidMinFillRatio = 0.4, hollowMaxFillRatio = 0.5)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrNoteheadFillClassifier(holeMinFraction = -0.1)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrNoteheadFillClassifier(holeMinPixels = 0)
        }
    }

    // ---------------------------------------------------------------- 符干检出

    @Test
    fun stemDetectorRejectsBarlinesShortBlobsWideBeamBlocksAndTab() {
        val layout = layout()
        val stems = listOf(
            blob(0, OmrSegChannel.STEM_REST_BARLINE, left = 100, top = 50, width = 2, height = 40), // 小节线
            blob(1, OmrSegChannel.STEM_REST_BARLINE, left = 60, top = 62, width = 2, height = 16),  // 太矮（1.6 行距）
            blob(2, OmrSegChannel.STEM_REST_BARLINE, left = 200, top = 40, width = 2, height = 35), // 纯符干 3.5 行距
            blob(3, OmrSegChannel.STEM_REST_BARLINE, left = 220, top = 35, width = 10, height = 35), // 符干+符尾（宽 1 行距）
            blob(4, OmrSegChannel.STEM_REST_BARLINE, left = 240, top = 40, width = 40, height = 35), // 符杠组（太宽）
            blob(5, OmrSegChannel.STEM_REST_BARLINE, left = 150, top = 300, width = 2, height = 35), // TAB 区
        )

        val detected = OmrStemDetector().detect(seg(stems), layout)

        assertEquals(listOf(2, 3), detected.map { it.blob.id })
        assertTrue(detected.all { it.systemIndex == 0 })
        assertEquals(listOf(false, true), detected.map { it.compound })
        assertEquals(40.0, detected[0].topY)
        assertEquals(75.0, detected[0].bottomY)
        assertEquals(57.5, detected[0].midY)
    }

    @Test
    fun stemDetectorRejectsInvalidConfiguration() {
        assertFailsWith<IllegalArgumentException> { OmrStemDetector(minHeightInPitches = 0.0) }
        assertFailsWith<IllegalArgumentException> { OmrStemDetector(maxWidthInPitches = 0.0) }
        assertFailsWith<IllegalArgumentException> { OmrStemDetector(plainMaxWidthInPitches = 2.0) }
        assertFailsWith<IllegalArgumentException> {
            OmrStemDetector(plainMaxWidthInPitches = 1.6, maxWidthInPitches = 1.6)
        }
    }

    // ---------------------------------------------------------------- 配对与时值

    @Test
    fun pairsStemsOnBothSidesAndComputesQuarterHalfWholeValues() {
        val layout = layout()
        val noteheads = listOf(
            solidNotehead(0, left = 100),                                  // 右侧符干向上 → 四分
            solidNotehead(1, left = 200),                                  // 左侧符干向下 → 四分
            hollowNotehead(2, left = 300),                                 // 空心无符干 → 全音符
            solidNotehead(3, left = 350),                                  // 实心无符干 → UNKNOWN
            hollowNotehead(4, left = 40, top = 60),                        // 空心带符干 → 二分
        )
        val stems = listOf(
            blob(10, OmrSegChannel.STEM_REST_BARLINE, left = 112, top = 35, width = 2, height = 35), // 向上
            blob(11, OmrSegChannel.STEM_REST_BARLINE, left = 198, top = 70, width = 2, height = 35), // 向下
            blob(12, OmrSegChannel.STEM_REST_BARLINE, left = 52, top = 25, width = 2, height = 35),  // 向上
        )
        val placedNotes = noteheads.map { placed(it) }

        val result = OmrRhythmExtractor().extract(layout, placedNotes, seg(stems))

        assertEquals(placedNotes, result.map { it.notehead }, "顺序与数量必须与输入一致")

        assertEquals(OmrNoteValue.QUARTER, result[0].value)
        assertEquals(10, result[0].stem?.blob?.id)
        assertEquals(OmrStemDirection.UP, result[0].direction)

        assertEquals(OmrNoteValue.QUARTER, result[1].value)
        assertEquals(11, result[1].stem?.blob?.id)
        assertEquals(OmrStemDirection.DOWN, result[1].direction)

        assertEquals(OmrNoteheadFill.HOLLOW, result[2].fill)
        assertNull(result[2].stem)
        assertNull(result[2].direction)
        assertEquals(OmrNoteValue.WHOLE, result[2].value, "空心 + 无符干 = 全音符")

        assertEquals(OmrNoteheadFill.SOLID, result[3].fill)
        assertEquals(OmrNoteValue.UNKNOWN, result[3].value, "实心缺符干不猜四分")

        assertEquals(OmrNoteValue.HALF, result[4].value)
        assertEquals(12, result[4].stem?.blob?.id)
        assertEquals(OmrStemDirection.UP, result[4].direction)
    }

    @Test
    fun compoundStemIsEighthOrShorterWhileWideBeamGroupStaysUnknown() {
        val layout = layout()
        val noteheads = listOf(
            placed(solidNotehead(0, left = 100)),
            placed(solidNotehead(1, left = 250)),
        )
        val stems = listOf(
            // 符干 + 符尾：宽 10 = 1 行距，高度 35；复合符干 → 八分及更短。
            blob(10, OmrSegChannel.STEM_REST_BARLINE, left = 112, top = 35, width = 10, height = 35),
            // 连成一片的符杠组（宽 40）这轮不认作单根符干。
            blob(11, OmrSegChannel.STEM_REST_BARLINE, left = 262, top = 35, width = 40, height = 35),
        )

        val result = OmrRhythmExtractor().extract(layout, noteheads, seg(stems))

        assertEquals(OmrNoteValue.EIGHTH_OR_SHORTER, result[0].value)
        assertTrue(result[0].stem!!.compound)
        assertEquals(OmrStemDirection.UP, result[0].direction)

        assertNull(result[1].stem, "宽符杠组暂不拆成单根符干")
        assertEquals(OmrNoteValue.UNKNOWN, result[1].value)
    }

    @Test
    fun nearbyStemsArePairedByDistanceAndOneStemCanServeChordNoteheads() {
        val layout = layout()
        // 第一个符头在 (100..112, 65..75)，右侧近处 stem 20（x=112）与远处 stem 21（x=150，
        // 在 margin 内但更远）——取最近的 stem 20。
        // 后两个符头叠在同一 x（和弦），共用一根符干。
        val noteheads = listOf(
            placed(solidNotehead(0, left = 100)),
            placed(solidNotehead(1, left = 200, top = 55)),
            placed(solidNotehead(2, left = 200, top = 68)),
        )
        val stems = listOf(
            blob(20, OmrSegChannel.STEM_REST_BARLINE, left = 112, top = 35, width = 2, height = 35),
            blob(21, OmrSegChannel.STEM_REST_BARLINE, left = 150, top = 60, width = 2, height = 35),
            blob(22, OmrSegChannel.STEM_REST_BARLINE, left = 212, top = 30, width = 2, height = 40),
        )

        val result = OmrRhythmExtractor().extract(layout, noteheads, seg(stems))

        assertEquals(20, result[0].stem?.blob?.id)
        assertEquals(OmrNoteValue.QUARTER, result[0].value)
        assertEquals(22, result[1].stem?.blob?.id, "和弦第一个符头共用符干")
        assertEquals(22, result[2].stem?.blob?.id, "和弦第二个符头共用同一根符干")
        assertEquals(OmrNoteValue.QUARTER, result[1].value)
        assertEquals(OmrNoteValue.QUARTER, result[2].value)
        assertEquals(OmrStemDirection.UP, result[1].direction)
        assertEquals(OmrStemDirection.UP, result[2].direction)
    }

    @Test
    fun stemOutsideVerticalToleranceOrHorizontalMarginIsIgnored() {
        val layout = layout()
        val noteheads = listOf(placed(solidNotehead(0, left = 100)))
        // 符干在很远的上方（未覆盖符头质心高度）：h=20 → top=0,bottom=20，质心 70 ± 9 = 61..79。
        val farAbove = blob(30, OmrSegChannel.STEM_REST_BARLINE, left = 112, top = 0, width = 2, height = 20)
        // 符干在水平 margin 之外（x=140，距符头右缘 112 有 28 > 5）。
        val farRight = blob(31, OmrSegChannel.STEM_REST_BARLINE, left = 140, top = 35, width = 2, height = 45)

        val result = OmrRhythmExtractor().extract(layout, noteheads, seg(listOf(farAbove, farRight)))

        assertNull(result[0].stem)
        assertEquals(OmrNoteValue.UNKNOWN, result[0].value)
    }

    @Test
    fun noteheadOutsideNotationSystemsGetsUnknownValueButKeepsFill() {
        val layout = layout()
        val tabNote = OmrNotehead(hollowNotehead(0, left = 100, top = 300), null, null)

        val result = OmrRhythmExtractor().extract(layout, listOf(tabNote), seg(emptyList()))

        assertEquals(OmrNoteheadFill.HOLLOW, result[0].fill)
        assertNull(result[0].stem)
        assertNull(result[0].direction)
        assertEquals(OmrNoteValue.UNKNOWN, result[0].value, "TAB 区符头不按五线谱规则猜时值")
        assertFalse(result[0].notehead.assigned)
    }

    @Test
    fun extractBlobsMatchesExtractWithAssignedNoteheads() {
        val layout = layout()
        val noteheads = listOf(solidNotehead(0, left = 100), hollowNotehead(1, left = 300))
        val stems = listOf(blob(10, OmrSegChannel.STEM_REST_BARLINE, left = 112, top = 35, width = 2, height = 35))
        val extractor = OmrRhythmExtractor()

        val fromBlobs = extractor.extractBlobs(layout, noteheads, seg(stems))
        val fromAssigned = extractor.extract(layout, OmrNoteAssigner().assign(noteheads, layout), seg(stems))

        assertEquals(fromAssigned, fromBlobs)
        assertEquals(listOf(OmrNoteValue.QUARTER, OmrNoteValue.WHOLE), fromBlobs.map { it.value })
    }

    @Test
    fun extractorRejectsNegativeTolerances() {
        assertFailsWith<IllegalArgumentException> { OmrRhythmExtractor(stemHorizontalMarginInPitches = -0.1) }
        assertFailsWith<IllegalArgumentException> { OmrRhythmExtractor(stemVerticalToleranceInPitches = -0.1) }
    }
}
