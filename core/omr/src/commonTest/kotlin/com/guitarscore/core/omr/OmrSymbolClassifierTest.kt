package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrSymbolClassifierTest {

    private class MapBuilder(val width: Int, val height: Int, val channels: Int) {
        private val ids = ByteArray(width * height)
        private val probabilities = FloatArray(width * height * channels)

        fun pixel(x: Int, y: Int, channel: Int): MapBuilder {
            require(x in 0 until width && y in 0 until height)
            val index = y * width + x
            ids[index] = channel.toByte()
            probabilities[index * channels + channel] = 1f
            return this
        }

        fun rectOutline(left: Int, top: Int, w: Int, h: Int, channel: Int): MapBuilder {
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
            band = PixelRect(0, bandTop, 120, bandBottom),
        )
    }

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 120,
        pageHeight = 400,
        systems = listOf(
            staff(0, StaffKind.NOTATION, topLineY = 50.0, pitch = 10.0, bandTop = 25, bandBottom = 125),
            staff(1, StaffKind.TAB, topLineY = 300.0, pitch = 10.0, bandTop = 270, bandBottom = 350),
        ),
        warnings = emptyList(),
    )

    private fun clefModel(gclef: Boolean): OmrSvmModel =
        constantSvmModel(listOf("gclef", "fclef"), if (gclef) 0 else 1)

    private fun sfnModel(label: String): OmrSvmModel {
        val names = listOf("sharp", "flat", "natural")
        return constantSvmModel(names, names.indexOf(label))
    }

    private fun segFrom(map: OmrClassMap): SegShapes = OmrShapeExtractor().extractSeg(map)

    @Test
    fun classifiesClefKeyAndKeepsUnknownButSkipsTabCandidates() {
        val classMap = MapBuilder(120, 400, 4)
            .rectOutline(left = 10, top = 20, w = 30, h = 80, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .rectOutline(left = 60, top = 40, w = 8, h = 20, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .rectOutline(left = 80, top = 45, w = 4, h = 4, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .rectOutline(left = 100, top = 300, w = 10, h = 40, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .build()
        val layout = layout()
        val seg = segFrom(classMap)
        assertEquals(4, seg.clefsKeysAccidentals.size)

        val classifier = OmrSymbolClassifier(clefModel(gclef = true), sfnModel("natural"))
        val result = classifier.classify(seg, layout, classMap)

        assertEquals(3, result.size, "TAB 区的候选不归属五线谱系统，被跳过")
        assertEquals(listOf(0, 1, 2), result.map { it.blob.id })

        // 谱号：30×80 轮廓，面积比 24 行距²、填充率 0.09 < 0.45。
        assertEquals(OmrSymbolType.G_CLEF, result[0].type)
        assertEquals("gclef", result[0].prediction?.label)
        assertEquals(0, result[0].systemIndex)
        assertEquals(2, result[0].staffStep, "谱号质心 y=60 → (60-50)/5 = 2")

        // 调号/变音记号：8×20 轮廓，面积比 1.6 ≤ 3.5，走 sfn 模型。
        assertEquals(OmrSymbolType.NATURAL, result[1].type)
        assertEquals("natural", result[1].prediction?.label)
        assertEquals(0, result[1].staffStep, "质心 y=50 → 0")

        // 4×4 小符号：既不够谱号面积/尺寸，也不够调号最小尺寸 → UNKNOWN、不跑模型。
        assertEquals(OmrSymbolType.UNKNOWN, result[2].type)
        assertNull(result[2].prediction)
        assertEquals(-1, result[2].staffStep, "质心 y=47 → -0.6 取整 -1")
        assertTrue(result.all { it.systemIndex == 0 })
    }

    @Test
    fun mapsFclefAndEverySfnLabel() {
        val classMap = MapBuilder(120, 400, 4)
            .rectOutline(left = 10, top = 20, w = 30, h = 80, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .rectOutline(left = 60, top = 40, w = 8, h = 20, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .build()
        val layout = layout()
        val seg = segFrom(classMap)

        val clefResult = OmrSymbolClassifier(clefModel(gclef = false), sfnModel("natural"))
            .classify(seg, layout, classMap)
        assertEquals(OmrSymbolType.F_CLEF, clefResult[0].type)
        assertEquals("fclef", clefResult[0].prediction?.label)

        val expected = mapOf(
            "sharp" to OmrSymbolType.SHARP,
            "flat" to OmrSymbolType.FLAT,
            "natural" to OmrSymbolType.NATURAL,
        )
        for ((label, type) in expected) {
            val result = OmrSymbolClassifier(clefModel(gclef = true), sfnModel(label))
                .classify(seg, layout, classMap)
            assertEquals(type, result[1].type, "sfn 标签 $label")
            assertEquals(label, result[1].prediction?.label)
        }
    }

    @Test
    fun rejectsModelsMissingRequiredClassesAndInvalidGeometryParameters() {
        val validClef = clefModel(gclef = true)
        val validSfn = sfnModel("sharp")

        assertFailsWith<IllegalArgumentException> {
            OmrSymbolClassifier(constantSvmModel(listOf("gclef", "other"), 0), validSfn)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrSymbolClassifier(validClef, constantSvmModel(listOf("sharp", "flat"), 0))
        }
        assertFailsWith<IllegalArgumentException> {
            OmrSymbolClassifier(validClef, validSfn, clefSizeRatio = 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrSymbolClassifier(validClef, validSfn, maxClefFillRatio = 1.2)
        }
        assertFailsWith<IllegalArgumentException> {
            OmrSymbolClassifier(validClef, validSfn, minKeySizeInPitches = -0.1)
        }
    }

    @Test
    fun rejectsClassMapWithInsufficientChannels() {
        val fourChannel = MapBuilder(120, 400, 4)
            .rectOutline(left = 10, top = 20, w = 30, h = 80, channel = OmrSegChannel.CLEF_KEY_ACCIDENTAL)
            .build()
        val seg = segFrom(fourChannel)
        val layout = layout()
        val classifier = OmrSymbolClassifier(clefModel(gclef = true), sfnModel("sharp"))

        // 类别图只有 3 通道，但 blob 通道号是 3（seg_net 的谱号通道）→ 裁剪时拒绝。
        val threeChannel = MapBuilder(120, 400, 3).build()
        assertFailsWith<IllegalArgumentException> { classifier.classify(seg, layout, threeChannel) }
    }
}
