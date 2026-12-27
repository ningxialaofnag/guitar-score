package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OmrSvmTest {

    private fun assertClose(expected: Double, actual: Double, tolerance: Double = 1e-12, message: String = "") {
        assertTrue(abs(expected - actual) <= tolerance, "$message expected=$expected actual=$actual")
    }

    private fun binarySpec(): SvmModelSpec = SvmModelSpec(
        width = 2,
        height = 1, // featureSize = 2
        gamma = 0.5,
        classNames = listOf("a", "b"),
        supportCounts = intArrayOf(1, 1),
        intercepts = doubleArrayOf(0.0),
        dualCoef = doubleArrayOf(1.0, -1.0),
        supportVectors = arrayOf(byteArrayOf(0, 0), byteArrayOf(10, 10)),
    )

    private fun multiclassSpec(): SvmModelSpec = SvmModelSpec(
        width = 1,
        height = 1, // featureSize = 1
        gamma = 0.1,
        classNames = listOf("c0", "c1", "c2"),
        supportCounts = intArrayOf(1, 1, 1),
        intercepts = doubleArrayOf(0.0, 0.0, 0.0),
        // 行 0：[类0, 类1, 类2]；行 1：[类0, 类1, 类2]
        // 成对 (0,1): 类0 用行 j-1=0，类1 用行 i=0
        // 成对 (0,2): 类0 用行 1，类2 用行 0
        // 成对 (1,2): 类1 用行 1，类2 用行 1
        dualCoef = doubleArrayOf(
            1.0, -1.0, -2.0,
            2.0, 3.0, -3.0,
        ),
        supportVectors = arrayOf(byteArrayOf(0), byteArrayOf(10), byteArrayOf(20)),
    )

    @Test
    fun decodesBinaryRbfModelAndPredictsByDecisionSign() {
        val model = OmrSvmModel.decode(encodeSvmModel(binarySpec()))
        assertEquals(2, model.width)
        assertEquals(1, model.height)
        assertEquals(2, model.featureSize)
        assertEquals(2, model.classCount)
        assertEquals(2, model.totalSupport)
        assertEquals(1, model.pairCount)
        assertEquals(listOf("a", "b"), model.classNames)
        assertEquals(listOf(1, 1), model.supportCounts)
        assertClose(0.5, model.gamma)

        // x = (0,0)：k(sv_g)=1，k(sv_h)=exp(-0.5*200)≈0 → 决策 +1 → 投给类 a。
        val atA = model.predict(doubleArrayOf(0.0, 0.0))
        assertEquals("a", atA.label)
        assertEquals(0, atA.classIndex)
        assertEquals(listOf(1, 0), atA.votes)
        assertClose(1.0, atA.decisions.single(), 1e-9)

        // x = (10,10)：k(sv_g)≈0，k(sv_h)=1 → 决策 -1 → 投给类 b。
        val atB = model.predict(doubleArrayOf(10.0, 10.0))
        assertEquals("b", atB.label)
        assertEquals(1, atB.classIndex)
        assertEquals(listOf(0, 1), atB.votes)
        assertClose(-1.0, atB.decisions.single(), 1e-9)

        // 两类核值相等时决策恰为 0：按 libsvm 规则 `> 0` 才投 i，所以 0 投给 j（类 b）。
        val atMiddle = model.predict(doubleArrayOf(5.0, 5.0))
        assertEquals(0.0, atMiddle.decisions.single(), 1e-12)
        assertEquals("b", atMiddle.label)
        assertEquals(listOf(0, 1), atMiddle.votes)
    }

    @Test
    fun multiclassUsesLibsvmOneVsOneDualCoefficientLayoutAndVoting() {
        val model = OmrSvmModel.decode(encodeSvmModel(multiclassSpec()))
        assertEquals(3, model.pairCount)
        assertEquals(3, model.totalSupport)

        // x=0：k0=1, k1=exp(-10), k2=exp(-40)。
        val k0 = 1.0
        val k1 = exp(-0.1 * 100)
        val k2 = exp(-0.1 * 400)
        val at0 = model.predict(doubleArrayOf(0.0))
        assertEquals(3, at0.decisions.size)
        assertClose(k0 - k1, at0.decisions[0], 1e-12, "(0,1)")
        assertClose(2.0 * k0 - 2.0 * k2, at0.decisions[1], 1e-12, "(0,2)")
        assertClose(3.0 * k1 - 3.0 * k2, at0.decisions[2], 1e-12, "(1,2)")
        // (0,1)>0 投 0；(0,2)>0 投 0；(1,2)>0 投 1 → c0 两票。
        assertEquals(listOf(2, 1, 0), at0.votes)
        assertEquals("c0", at0.label)

        // x=10：k0=k2=exp(-10), k1=1；(0,1)<0 投 1；(0,2)=0 投 2；(1,2)>0 投 1 → c1 两票。
        val at1 = model.predict(doubleArrayOf(10.0))
        assertClose(-1.0 + k1, at1.decisions[0], 1e-15, "(0,1) 这里 k1 用 x=10 到 sv=10 的距离")
        assertClose(0.0, at1.decisions[1], 1e-15, "(0,2) 两项核值相等，决策恰为 0")
        assertClose(3.0 - 3.0 * k1, at1.decisions[2], 1e-15, "(1,2)")
        assertEquals(listOf(0, 2, 1), at1.votes)
        assertEquals("c1", at1.label)

        // x=20：k0=k1=exp(-10), k2=1；(0,1)=k0-k1=0 投 1；(0,2)=2*k0-2*k2<0 投 2；
        // (1,2)=3*k1-3*k2<0 投 2 → c2 两票。
        val at2 = model.predict(doubleArrayOf(20.0))
        assertEquals(listOf(0, 1, 2), at2.votes)
        assertEquals("c2", at2.label)
    }

    @Test
    fun voteTiePicksLowestClassIndex() {
        val spec = SvmModelSpec(
            width = 1,
            height = 1,
            gamma = 1.0,
            classNames = listOf("c0", "c1", "c2"),
            supportCounts = intArrayOf(1, 1, 1),
            // 所有成对决策为 0/常数：+1 投 i、-1 投 j → votes = [1,1,1] 平票。
            intercepts = doubleArrayOf(1.0, -1.0, 1.0),
            dualCoef = DoubleArray(2 * 3),
            supportVectors = arrayOf(byteArrayOf(0), byteArrayOf(0), byteArrayOf(0)),
        )
        val prediction = OmrSvmModel.decode(encodeSvmModel(spec)).predict(doubleArrayOf(0.0))
        assertEquals(listOf(1, 1, 1), prediction.votes)
        assertEquals("c0", prediction.label, "平票取类号小者")
        assertEquals(0, prediction.classIndex)
    }

    @Test
    fun predictRejectsWrongFeatureDimension() {
        val model = OmrSvmModel.decode(encodeSvmModel(binarySpec()))
        assertFailsWith<IllegalArgumentException> { model.predict(doubleArrayOf(1.0)) }
        assertFailsWith<IllegalArgumentException> { model.predict(doubleArrayOf(1.0, 2.0, 3.0)) }
    }

    @Test
    fun decodeRejectsMalformedModels() {
        val valid = encodeSvmModel(binarySpec())
        // 魔数
        val badMagic = valid.copyOf().also { it[0] = 'X'.code.toByte() }
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(badMagic) }
        // 版本
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(encodeSvmModel(binarySpec(), version = 2)) }
        // 截断
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(valid.copyOf(valid.size - 1)) }
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(ByteArray(0)) }
        // 尾部多余字节
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(valid + byteArrayOf(0)) }
        // featureSize 与 width*height 不符（featureSize 在偏移 16..19）
        val badSize = valid.copyOf().also { it[16] = (it[16] + 1).toByte() }
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(badSize) }
        // nSupport 之和与 supportCount 不符（supportCount 在类名之后；这里用二进制搜索会太脆，改成构造非法 spec）
        val zeroCounts = SvmModelSpec(
            width = 1, height = 1, gamma = 1.0,
            classNames = listOf("a", "b"),
            supportCounts = intArrayOf(0, 0),
            intercepts = doubleArrayOf(0.0),
            dualCoef = DoubleArray(0),
            supportVectors = emptyArray(),
        )
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(encodeSvmModel(zeroCounts)) }
        // 非正 gamma
        val badGamma = binarySpec().let {
            SvmModelSpec(it.width, it.height, 0.0, it.classNames, it.supportCounts, it.intercepts, it.dualCoef, it.supportVectors)
        }
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(encodeSvmModel(badGamma)) }
        // 重复类别名
        val dupNames = SvmModelSpec(
            width = 1, height = 1, gamma = 1.0,
            classNames = listOf("a", "a"),
            supportCounts = intArrayOf(1, 1), intercepts = doubleArrayOf(0.0),
            dualCoef = doubleArrayOf(0.0, 0.0),
            supportVectors = arrayOf(byteArrayOf(0), byteArrayOf(0)),
        )
        assertFailsWith<IllegalArgumentException> { OmrSvmModel.decode(encodeSvmModel(dupNames)) }
    }

    @Test
    fun resizeGlyphFeaturesUsesCenterAlignedBilinearAndRoundsToBytes() {
        // 4×1 输入 [0,255,255,0] → 2×1：目标像素中心 0.5 / 2.5，各取相邻两像素平均 127.5。
        val row = GrayImage(4, 1, byteArrayOf(0, 255.toByte(), 255.toByte(), 0))
        assertContentEquals(
            doubleArrayOf(128.0, 128.0),
            resizeGlyphFeatures(row, 2, 1),
            "平均 127.5 四舍五入为 128",
        )
        // 4×4 左两列 255、右两列 0 → 2×2 仍是左列 255、右列 0。
        val cols = ByteArray(16)
        for (y in 0 until 4) for (x in 0 until 2) cols[y * 4 + x] = 255.toByte()
        assertContentEquals(
            doubleArrayOf(255.0, 0.0, 255.0, 0.0),
            resizeGlyphFeatures(GrayImage(4, 4, cols), 2, 2),
        )
        // 放大：1×1 → 2×2 每个像素都取同一个值。
        assertContentEquals(
            doubleArrayOf(77.0, 77.0, 77.0, 77.0),
            resizeGlyphFeatures(GrayImage(1, 1, byteArrayOf(77)), 2, 2),
        )
        assertFailsWith<IllegalArgumentException> { resizeGlyphFeatures(GrayImage.empty(), 2, 2) }
        assertFailsWith<IllegalArgumentException> { resizeGlyphFeatures(row, 0, 2) }
    }

    @Test
    fun glyphClassifierPredictsRegionAndClassMapCropEquivalently() {
        // 2×2 特征：类 ink 的支持向量全 255，类 blank 全 0。
        val spec = SvmModelSpec(
            width = 2,
            height = 2,
            gamma = 0.001,
            classNames = listOf("ink", "blank"),
            supportCounts = intArrayOf(1, 1),
            intercepts = doubleArrayOf(0.0),
            dualCoef = doubleArrayOf(1.0, -1.0),
            supportVectors = arrayOf(
                byteArrayOf(255.toByte(), 255.toByte(), 255.toByte(), 255.toByte()),
                byteArrayOf(0, 0, 0, 0),
            ),
        )
        val model = OmrSvmModel.decode(encodeSvmModel(spec))
        val classifier = OmrGlyphClassifier(model)

        val ink = classifier.predict(GrayImage(2, 2, ByteArray(4) { 255.toByte() }))
        assertEquals("ink", ink.label)
        val blank = classifier.predict(GrayImage(2, 2, ByteArray(4)))
        assertEquals("blank", blank.label)

        // 类 map 裁剪：blob 通道 2 的包围盒内，通道 2 像素为 255、其余为 0。
        val width = 8
        val height = 4
        val ids = ByteArray(width * height)
        val probs = FloatArray(width * height * 4)
        for (y in 1 until 3) for (x in 2 until 6) {
            ids[y * width + x] = 2
            probs[(y * width + x) * 4 + 2] = 1f
        }
        val classMap = OmrClassMap(width, height, 4, ids, probs, 1)
        val blob = OmrBlob(
            id = 0, channel = 2,
            rect = PixelRect(2, 1, 6, 3),
            area = 8,
            centroidX = 4.0, centroidY = 2.0,
            meanProbability = 1.0, peakProbability = 1f,
        )
        assertEquals("ink", classifier.predict(classMap, blob).label)

        // 越界通道直接拒绝。
        assertFailsWith<IllegalArgumentException> {
            classifier.predict(
                OmrClassMap(2, 2, 3, ByteArray(4), FloatArray(12), 1),
                blob.copy(channel = 3),
            )
        }
        // blob 完全在图外也拒绝（用合法通道但 rect 在图外）。
        val outside = blob.copy(channel = 3, rect = PixelRect(20, 20, 24, 24))
        assertFailsWith<IllegalArgumentException> { classifier.predict(classMap, outside) }
    }
}
