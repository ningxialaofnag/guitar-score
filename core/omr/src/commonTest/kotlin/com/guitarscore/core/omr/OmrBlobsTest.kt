package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OmrBlobsTest {

    private class MapBuilder(val width: Int, val height: Int, val channels: Int) {
        private val ids = ByteArray(width * height)
        private val probabilities = FloatArray(width * height * channels)

        fun pixel(x: Int, y: Int, channel: Int, probability: Float = 1f): MapBuilder {
            require(x in 0 until width && y in 0 until height)
            require(channel in 0 until channels)
            val index = y * width + x
            ids[index] = channel.toByte()
            probabilities[index * channels + channel] = probability
            return this
        }

        fun build(patchCount: Int = 1): OmrClassMap =
            OmrClassMap(width, height, channels, ids.copyOf(), probabilities.copyOf(), patchCount)
    }

    private fun assertClose(expected: Double, actual: Double, message: String = "") {
        assertTrue(abs(expected - actual) < 1e-6, "$message expected=$expected actual=$actual")
    }

    private fun componentMap(): OmrClassMap {
        // 类 2（unet 的 symbols）：B 两个像素（顶行最左）；A 方形 + 斜接一像素（8 邻接）；
        // C 单个孤立像素（会被 minArea=2 过滤）。
        val builder = MapBuilder(7, 6, 3)
            .pixel(4, 0, 2, 0.4f)
            .pixel(5, 0, 2, 0.4f)
            .pixel(1, 1, 2, 0.5f)
            .pixel(2, 1, 2, 0.7f)
            .pixel(1, 2, 2, 0.9f)
            .pixel(2, 2, 2, 0.6f)
            .pixel(3, 3, 2, 0.8f)
            .pixel(0, 5, 2, 0.9f)
        return builder.build()
    }

    @Test
    fun extractsEightConnectedComponentsWithGeometryAndConfidence() {
        val map = componentMap()
        val blobs = OmrShapeExtractor(minArea = 2).extractBlobs(map, OmrUnetChannel.SYMBOL)

        assertEquals(listOf(0, 1), blobs.map { it.id }, "过滤后应按扫描顺序重新编号")
        assertEquals(2, blobs.size, "单像素 C 应被 minArea=2 过滤")

        val b = blobs[0]
        assertEquals(2, b.channel)
        assertEquals(PixelRect(4, 0, 6, 1), b.rect)
        assertEquals(2, b.area)
        assertEquals(2, b.width)
        assertEquals(1, b.height)
        assertClose(4.5, b.centroidX, "B 质心 x")
        assertClose(0.0, b.centroidY, "B 质心 y")
        assertClose(0.4, b.meanProbability, "B 平均置信度")
        assertEquals(0.4f, b.peakProbability)
        assertClose(1.0, b.fillRatio, "B 满填")

        val a = blobs[1]
        assertEquals(1, a.id)
        assertEquals(PixelRect(1, 1, 4, 4), a.rect, "斜接像素必须在同一个包围盒里")
        assertEquals(5, a.area, "A 是 4 个方形像素 + 1 个对角像素")
        assertClose(1.8, a.centroidX, "A 质心 x")
        assertClose(1.8, a.centroidY, "A 质心 y")
        assertClose(0.7, a.meanProbability, "A 平均置信度 (0.5+0.7+0.9+0.6+0.8)/5")
        assertEquals(0.9f, a.peakProbability)
        assertClose(5.0 / 9.0, a.fillRatio, "A 包围盒 3×3 中填 5 格")

        val unfiltered = OmrShapeExtractor().extractBlobs(map, OmrUnetChannel.SYMBOL)
        assertEquals(3, unfiltered.size)
        assertEquals(PixelRect(0, 5, 1, 6), unfiltered[2].rect)
        assertEquals(1, unfiltered[2].area)
        assertEquals(0.9f, unfiltered[2].peakProbability)
    }

    @Test
    fun diagonalOnlyPixelsAreOneComponentUnderEightConnectivity() {
        val map = MapBuilder(4, 4, 2)
            .pixel(0, 0, 1)
            .pixel(1, 1, 1)
            .pixel(3, 3, 1) // 与 (1,1) 距离 2，不相连
            .build()

        val blobs = OmrShapeExtractor().extractBlobs(map, 1)

        assertEquals(2, blobs.size)
        assertEquals(2, blobs[0].area, "(0,0) 与 (1,1) 斜邻接应合并")
        assertEquals(PixelRect(0, 0, 2, 2), blobs[0].rect)
        assertEquals(1, blobs[1].area)
        assertEquals(PixelRect(3, 3, 4, 4), blobs[1].rect)
    }

    @Test
    fun filtersByAreaAndMeanProbabilityWithoutBreakingLargeComponents() {
        val map = componentMap()

        val onlyA = OmrShapeExtractor(minArea = 2, minMeanProbability = 0.5)
            .extractBlobs(map, OmrUnetChannel.SYMBOL)
        assertEquals(1, onlyA.size)
        assertEquals(0, onlyA.single().id)
        assertEquals(PixelRect(1, 1, 4, 4), onlyA.single().rect, "B 平均置信度 0.4 应被过滤，A 保留")

        val none = OmrShapeExtractor(minArea = 2, minMeanProbability = 0.75)
            .extractBlobs(map, OmrUnetChannel.SYMBOL)
        assertTrue(none.isEmpty(), "A 平均 0.7 < 0.75 应被过滤")

        val (w, h) = 6 to 6
        val bridge = MapBuilder(w, h, 2)
        // 一条 4 邻接细桥连接两个大块：过滤掉小块也不能把连通域切碎。
        for (x in 1..4) bridge.pixel(x, 3, 1, 0.9f)
        for (y in 1..2) bridge.pixel(1, y, 1, 0.9f)
        for (y in 4..5) bridge.pixel(4, y, 1, 0.9f)
        val blob = OmrShapeExtractor(minArea = 5, minMeanProbability = 0.5).extractBlobs(bridge.build(), 1)
        assertEquals(1, blob.size)
        assertEquals(PixelRect(1, 1, 5, 6), blob.single().rect)
        assertEquals(8, blob.single().area)
    }

    @Test
    fun handlesEmptyMasksAndImageBorders() {
        val empty = MapBuilder(5, 4, 2).build()
        assertTrue(OmrShapeExtractor().extractBlobs(empty, 1).isEmpty())

        val full = MapBuilder(3, 2, 2)
        for (y in 0 until 2) for (x in 0 until 3) full.pixel(x, y, 1, 0.6f)
        val blob = OmrShapeExtractor().extractBlobs(full.build(), 1).single()
        assertEquals(PixelRect(0, 0, 3, 2), blob.rect, "贴着四边的连通域必须完整，不越界也不被裁")
        assertEquals(6, blob.area)
        assertClose(1.0, blob.centroidX)
        assertClose(0.5, blob.centroidY)
        assertClose(0.6, blob.meanProbability)
    }

    @Test
    fun unetAndSegWrappersUseOemerChannelSemantics() {
        // unet_big：0 背景 / 1 谱线 / 2 符号。
        val unet = MapBuilder(10, 6, 3)
        for (x in 0 until 10) unet.pixel(x, 1, OmrUnetChannel.STAFFLINE, 0.95f)
        for (y in 2..3) for (x in 2..3) unet.pixel(x, y, OmrUnetChannel.SYMBOL, 0.8f)
        val unetShapes = OmrShapeExtractor().extractUnet(unet.build())
        assertEquals(1, unetShapes.staffLines.size)
        assertEquals(PixelRect(0, 1, 10, 2), unetShapes.staffLines.single().rect)
        assertEquals(10, unetShapes.staffLines.single().area)
        assertEquals(1, unetShapes.symbols.size)
        assertEquals(PixelRect(2, 2, 4, 4), unetShapes.symbols.single().rect)
        assertEquals(4, unetShapes.symbols.single().area)
        assertClose(0.8, unetShapes.symbols.single().meanProbability)

        // seg_net：0 背景 / 1 符干休止小节线 / 2 符头 / 3 谱号调号变音记号。
        val seg = MapBuilder(10, 6, 4)
        for (y in 1..3) seg.pixel(5, y, OmrSegChannel.STEM_REST_BARLINE, 0.7f)
        for (y in 2..3) for (x in 2..3) seg.pixel(x, y, OmrSegChannel.NOTEHEAD, 0.9f)
        for (y in 1..2) seg.pixel(7, y, OmrSegChannel.CLEF_KEY_ACCIDENTAL, 0.85f)
        val segShapes = OmrShapeExtractor().extractSeg(seg.build())
        assertEquals(1, segShapes.stemsRestsBarlines.size)
        assertEquals(3, segShapes.stemsRestsBarlines.single().area)
        assertEquals(1, segShapes.noteheads.size)
        assertEquals(4, segShapes.noteheads.single().area)
        assertEquals(1, segShapes.clefsKeysAccidentals.size)
        assertEquals(2, segShapes.clefsKeysAccidentals.single().area)
        assertEquals(0.85f, segShapes.clefsKeysAccidentals.single().peakProbability)
    }

    @Test
    fun wrapperChannelCountsAndPreconditionsAreEnforced() {
        val three = MapBuilder(4, 4, 3).build()
        val four = MapBuilder(4, 4, 4).build()
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor().extractUnet(four) }
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor().extractSeg(three) }
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor().extractBlobs(three, -1) }
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor().extractBlobs(three, 3) }
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor(minArea = 0) }
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor(minMeanProbability = -0.1) }
        assertFailsWith<IllegalArgumentException> { OmrShapeExtractor(minMeanProbability = 1.1) }
    }

    @Test
    fun extractionIsDeterministic() {
        val map = componentMap()
        val extractor = OmrShapeExtractor(minArea = 2)
        val first = extractor.extractBlobs(map, OmrUnetChannel.SYMBOL)
        val second = extractor.extractBlobs(map, OmrUnetChannel.SYMBOL)
        assertEquals(first, second, "同一类别图两次提取必须逐字段一致")
    }

    @Test
    fun computesEnclosedHoleAreaForRingsAndZeroForSolidOrOpenShapes() {
        // 通道 2（符头）：粗笔画圆环（外 7×7、内空 3×3，中空里还有一个其它类别的像素）、
        // 4×4 实心块、右侧开口的 C 形（内部与外部连通，不是洞）。
        val builder = MapBuilder(24, 10, 4)
        for (y in 1..7) for (x in 1..7) {
            val onBorder = x <= 2 || x >= 6 || y <= 2 || y >= 6
            if (onBorder) builder.pixel(x, y, OmrSegChannel.NOTEHEAD, 0.9f)
        }
        builder.pixel(4, 4, OmrSegChannel.STEM_REST_BARLINE, 0.8f)
        for (y in 1..4) for (x in 10..13) builder.pixel(x, y, OmrSegChannel.NOTEHEAD, 0.9f)
        for (y in 1..5) builder.pixel(16, y, OmrSegChannel.NOTEHEAD, 0.9f)
        for (x in 16..20) {
            builder.pixel(x, 1, OmrSegChannel.NOTEHEAD, 0.9f)
            builder.pixel(x, 5, OmrSegChannel.NOTEHEAD, 0.9f)
        }

        val shapes = OmrShapeExtractor().extractSeg(builder.build())
        val (ring, solid, open) = shapes.noteheads
        assertEquals(listOf(0, 1, 2), shapes.noteheads.map { it.id })

        assertEquals(PixelRect(1, 1, 8, 8), ring.rect)
        assertEquals(40, ring.area, "7×7 外框减 3×3 中空")
        assertEquals(9, ring.enclosedHoleArea, "中空 3×3 全部被围住，含其它类别的像素")
        assertClose(40.0 / 49.0, ring.fillRatio)

        assertEquals(PixelRect(10, 1, 14, 5), solid.rect)
        assertEquals(16, solid.area)
        assertEquals(0, solid.enclosedHoleArea, "实心块没有洞")

        assertEquals(PixelRect(16, 1, 21, 6), open.rect)
        assertEquals(13, open.area)
        assertEquals(0, open.enclosedHoleArea, "右侧开口，内部与外部连通，不算洞")
    }
}
