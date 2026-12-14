package com.guitarscore.core.omr

/** 测试用的 GSVM 模型描述；用 [encodeSvmModel] 按与真权重相同的二进制格式编码。 */
internal class SvmModelSpec(
    val width: Int,
    val height: Int,
    val gamma: Double,
    val classNames: List<String>,
    val supportCounts: IntArray,
    /** 成对顺序 (0,1),(0,2)… 的截距，长度 K*(K-1)/2。 */
    val intercepts: DoubleArray,
    /** (K-1) × totalSupport 行主序。 */
    val dualCoef: DoubleArray,
    /** totalSupport 个支持向量，每个长度 width*height。 */
    val supportVectors: Array<ByteArray>,
)

internal fun encodeSvmModel(spec: SvmModelSpec, version: Int = 1): ByteArray {
    val out = ArrayList<Byte>()
    fun putByte(value: Int) {
        out.add((value and 0xFF).toByte())
    }

    fun putU32(value: Int) {
        for (i in 0 until 4) putByte((value ushr (8 * i)) and 0xFF)
    }

    fun putF64(value: Double) {
        val bits = value.toBits()
        for (i in 0 until 8) putByte(((bits ushr (8 * i)) and 0xFF).toInt())
    }

    fun putBytes(bytes: ByteArray) {
        for (b in bytes) out.add(b)
    }

    val featureSize = spec.width * spec.height
    putBytes("GSVM".encodeToByteArray())
    putU32(version)
    putU32(spec.width)
    putU32(spec.height)
    putU32(featureSize)
    putF64(spec.gamma)
    putU32(spec.classNames.size)
    for (name in spec.classNames) {
        val raw = name.encodeToByteArray()
        putU32(raw.size)
        putBytes(raw)
    }
    putU32(spec.supportCounts.sum())
    for (count in spec.supportCounts) putU32(count)
    for (value in spec.intercepts) putF64(value)
    for (value in spec.dualCoef) putF64(value)
    require(spec.supportVectors.size == spec.supportCounts.sum()) { "测试模型支持向量个数不对" }
    for (sv in spec.supportVectors) {
        require(sv.size == featureSize) { "测试模型支持向量长度不对" }
        putBytes(sv)
    }
    return out.toByteArray()
}

/**
 * 一个「不管输入是什么都输出固定类别」的极小模型：所有 dualCoef 为 0、支持向量全 0，
 * 只靠截距控制每对 (i,j) 的投票方向。用来测试 `OmrSymbolClassifier` 的类别映射与几何筛选，
 * 不测 SVM 数学（数学由 `OmrSvmTest` 的精确用例覆盖）。
 */
internal fun constantSvmModel(classNames: List<String>, targetIndex: Int): OmrSvmModel {
    val k = classNames.size
    require(targetIndex in 0 until k)
    val pairCount = k * (k - 1) / 2
    val intercepts = DoubleArray(pairCount)
    var p = 0
    for (i in 0 until k) {
        for (j in i + 1 until k) {
            intercepts[p++] = if (targetIndex == i) 1.0 else -1.0
        }
    }
    val featureSize = 4
    val spec = SvmModelSpec(
        width = 2,
        height = 2,
        gamma = 0.01,
        classNames = classNames,
        supportCounts = IntArray(k) { 1 },
        intercepts = intercepts,
        dualCoef = DoubleArray((k - 1) * k),
        supportVectors = Array(k) { ByteArray(featureSize) },
    )
    return OmrSvmModel.decode(encodeSvmModel(spec))
}
