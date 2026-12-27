package com.guitarscore.core.omr

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 一个符号分类器的判决结果（T-0507 后处理：符号类别分类）。
 *
 * [votes] 是 sklearn/libsvm 的 one-vs-one 投票数（每类得票，argmax 得标签，平票取类号小者）；
 * [decisions] 是按成对顺序 `(0,1), (0,2), …, (0,K-1), (1,2), …` 的原始决策值（未做 ovr 变换）。
 * 正值投给类号较小的那一类，与 libsvm 一致。
 */
data class OmrSvmPrediction(
    val label: String,
    val classIndex: Int,
    val votes: List<Int>,
    val decisions: List<Double>,
)

/**
 * oemer 的 sklearn RBF-SVC 符号分类器的纯 Kotlin 推理模型（T-0507 后处理：符号类别分类）。
 *
 * 权重不进仓库（见 `core/omr/models/FETCH.md`）；由 `core/omr/models/export_gsvm.py`
 * 从 oemer==0.1.8 的 `sklearn_models/<name>.model` 导出为 GSVM 二进制格式，平台侧把文件读成
 * `ByteArray` 后交给 [decode]。格式（小端）：
 *
 * ```
 * magic "GSVM" | u32 version=1 | u32 width | u32 height | u32 featureSize=width*height
 * f64 gamma | u32 classCount | classCount × (u32 len + UTF-8 name)
 * u32 supportCount | classCount × u32 nSupport
 * pairCount × f64 intercept             // pairCount = K*(K-1)/2
 * (classCount-1) × supportCount × f64 dualCoef
 * supportCount × featureSize × u8 supportVectors   // 原始 0..255 灰度
 * ```
 *
 * 支持向量在原模型里是 0..255 整数（float64 存储），按 u8 无损压缩；gamma/dualCoef/intercept
 * 保留 Double，因此决策值与 sklearn 一致到 1e-14 量级。
 *
 * 决策函数（与 sklearn/libsvm 的 `_dense_decision_function` 逐位对齐，已用真实模型验证）：
 * 对第 i 类支持向量用 `dualCoef[j-1]` 行、对第 j 类支持向量用 `dualCoef[i]` 行，
 * 加 `intercept[pair]`；核为 RBF `exp(-gamma * Σ(x - sv)²)`。
 *
 * 注意：`OmrSvmModel` 不知道「符号裁剪框从哪来」，裁剪与缩放由 [OmrGlyphClassifier] 完成。
 */
class OmrSvmModel private constructor(
    val width: Int,
    val height: Int,
    val gamma: Double,
    val classNames: List<String>,
    val supportCounts: List<Int>,
    private val dualCoef: DoubleArray,
    private val intercepts: DoubleArray,
    private val supportVectors: ByteArray,
) {
    val featureSize: Int get() = width * height
    val classCount: Int get() = classNames.size
    val totalSupport: Int get() = supportCounts.sum()
    val pairCount: Int get() = classCount * (classCount - 1) / 2

    /**
     * 对一个 [featureSize] 维特征向量（0..255 的缩放后灰度）做 one-vs-one 分类。
     * 输入维度不符抛 [IllegalArgumentException]。
     */
    fun predict(features: DoubleArray): OmrSvmPrediction {
        require(features.size == featureSize) {
            "特征维度 ${features.size} 与模型 ${width}×${height}=$featureSize 不符"
        }
        val kernel = DoubleArray(totalSupport)
        for (s in 0 until totalSupport) {
            val base = s * featureSize
            var distance = 0.0
            for (f in 0 until featureSize) {
                val diff = (supportVectors[base + f].toInt() and 0xFF) - features[f]
                distance += diff * diff
            }
            kernel[s] = exp(-gamma * distance)
        }

        val starts = IntArray(classCount)
        var offset = 0
        for (c in 0 until classCount) {
            starts[c] = offset
            offset += supportCounts[c]
        }
        val decisions = DoubleArray(pairCount)
        val votes = IntArray(classCount)
        var p = 0
        for (i in 0 until classCount) {
            val si = starts[i]
            val ci = supportCounts[i]
            for (j in i + 1 until classCount) {
                val sj = starts[j]
                val cj = supportCounts[j]
                var sum = intercepts[p]
                val rowForI = (j - 1) * totalSupport
                for (k in 0 until ci) {
                    sum += dualCoef[rowForI + si + k] * kernel[si + k]
                }
                val rowForJ = i * totalSupport
                for (k in 0 until cj) {
                    sum += dualCoef[rowForJ + sj + k] * kernel[sj + k]
                }
                decisions[p] = sum
                if (sum > 0.0) votes[i]++ else votes[j]++
                p++
            }
        }
        var best = 0
        for (c in 1 until classCount) {
            if (votes[c] > votes[best]) best = c
        }
        return OmrSvmPrediction(
            label = classNames[best],
            classIndex = best,
            votes = votes.toList(),
            decisions = decisions.toList(),
        )
    }

    companion object {
        const val MAGIC = "GSVM"
        const val VERSION = 1
        const val MAX_FEATURE_SIZE = 1_048_576
        const val MAX_CLASSES = 64
        const val MAX_TOTAL_SUPPORT = 200_000
        private const val MAX_SUPPORT_BYTES = 16 * 1024 * 1024
        private const val MAX_NAME_BYTES = 256

        /** 解码 GSVM 字节。格式错误/截断/多余字节都抛 [IllegalArgumentException]，不猜。 */
        fun decode(bytes: ByteArray): OmrSvmModel {
            val cursor = Cursor(bytes)
            val magic = cursor.bytes(4).decodeToString()
            require(magic == MAGIC) { "GSVM 魔数不对：'$magic'" }
            val version = cursor.u32Long("version")
            require(version == VERSION.toLong()) { "不支持的 GSVM 版本：$version" }
            val width = cursor.u32Int("width")
            val height = cursor.u32Int("height")
            val featureSize = cursor.u32Int("featureSize")
            require(width in 1..4096 && height in 1..4096) { "GSVM 尺寸非法：${width}×$height" }
            require(width.toLong() * height.toLong() == featureSize.toLong()) {
                "GSVM featureSize $featureSize != width*height ${width * height}"
            }
            require(featureSize <= MAX_FEATURE_SIZE) { "GSVM featureSize 过大：$featureSize" }
            val gamma = cursor.f64()
            require(gamma.isFinite() && gamma > 0.0) { "GSVM gamma 必须为正有限数：$gamma" }
            val classCount = cursor.u32Int("classCount")
            require(classCount in 2..MAX_CLASSES) { "GSVM 类别数须在 2..$MAX_CLASSES：$classCount" }
            val classNames = List(classCount) {
                val length = cursor.u32Int("classNameLength")
                require(length in 1..MAX_NAME_BYTES) { "GSVM 类别名长度非法：$length" }
                cursor.bytes(length).decodeToString()
            }
            require(classNames.all { it.isNotEmpty() }) { "GSVM 类别名不能为空" }
            require(classNames.distinct().size == classCount) { "GSVM 类别名重复：$classNames" }
            val supportCount = cursor.u32Int("supportCount")
            require(supportCount in 1..MAX_TOTAL_SUPPORT) { "GSVM 支持向量总数非法：$supportCount" }
            val counts = List(classCount) { cursor.u32Int("nSupport") }
            require(counts.sum() == supportCount) {
                "GSVM nSupport 之和 ${counts.sum()} != supportCount $supportCount"
            }
            val pairCount = classCount * (classCount - 1) / 2
            val intercepts = DoubleArray(pairCount) { cursor.f64() }
            val dualCoef = DoubleArray((classCount - 1) * supportCount) { cursor.f64() }
            val supportBytes = supportCount.toLong() * featureSize.toLong()
            require(supportBytes <= MAX_SUPPORT_BYTES && supportBytes <= Int.MAX_VALUE) {
                "GSVM 支持向量区过大：$supportBytes 字节"
            }
            val supportVectors = cursor.bytes(supportBytes.toInt())
            require(cursor.remaining == 0) { "GSVM 尾部有多余字节：${cursor.remaining}" }
            return OmrSvmModel(
                width = width,
                height = height,
                gamma = gamma,
                classNames = classNames,
                supportCounts = counts,
                dualCoef = dualCoef,
                intercepts = intercepts,
                supportVectors = supportVectors,
            )
        }
    }

    private class Cursor(private val data: ByteArray) {
        var pos = 0
            private set
        val remaining: Int get() = data.size - pos

        fun bytes(count: Int): ByteArray {
            if (count < 0 || count > remaining) {
                throw IllegalArgumentException("GSVM 数据截断：需要 $count 字节，剩余 $remaining")
            }
            val out = data.copyOfRange(pos, pos + count)
            pos += count
            return out
        }

        fun u32Long(what: String): Long {
            if (remaining < 4) throw IllegalArgumentException("GSVM 数据截断：读 $what 需要 4 字节")
            val b0 = data[pos].toLong() and 0xFF
            val b1 = data[pos + 1].toLong() and 0xFF
            val b2 = data[pos + 2].toLong() and 0xFF
            val b3 = data[pos + 3].toLong() and 0xFF
            pos += 4
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        fun u32Int(what: String): Int {
            val value = u32Long(what)
            require(value <= Int.MAX_VALUE) { "GSVM $what 超出 Int 范围：$value" }
            return value.toInt()
        }

        fun f64(): Double {
            if (remaining < 8) throw IllegalArgumentException("GSVM 数据截断：读 f64 需要 8 字节")
            var bits = 0L
            for (i in 0 until 8) {
                bits = bits or ((data[pos + i].toLong() and 0xFF) shl (8 * i))
            }
            pos += 8
            return Double.fromBits(bits)
        }
    }
}

/**
 * 符号裁剪区域的特征缩放：把灰度区域用**像素中心对齐**的双线性插值缩到模型尺寸，
 * 输出 0..255 的 Double 特征向量（结果四舍五入为整数值，与 oemer 的 uint8 输入一致）。
 *
 * 与 oemer 的差异：oemer 用 PIL `Image.resize` 默认重采样（L 模式是 BICUBIC），这里用
 * 双线性。缩放核的差异只在符号笔画边缘产生几个灰阶的差别，SVM 判决对这类扰动不敏感；
 * 但若将来要逐位复现 oemer 的分类结果，应把这里换成 PIL 兼容的双三次核。
 */
internal fun resizeGlyphFeatures(image: GrayImage, outWidth: Int, outHeight: Int): DoubleArray {
    require(image.width > 0 && image.height > 0) { "符号区域为空：${image.width}x${image.height}" }
    require(outWidth > 0 && outHeight > 0) { "输出尺寸必须为正：${outWidth}x$outHeight" }
    val w = image.width
    val h = image.height
    val out = DoubleArray(outWidth * outHeight)
    val scaleX = w.toDouble() / outWidth
    val scaleY = h.toDouble() / outHeight
    for (y in 0 until outHeight) {
        val sourceY = ((y + 0.5) * scaleY - 0.5).coerceIn(0.0, (h - 1).toDouble())
        val y0 = floor(sourceY).toInt()
        val y1 = min(y0 + 1, h - 1)
        val fy = sourceY - y0
        for (x in 0 until outWidth) {
            val sourceX = ((x + 0.5) * scaleX - 0.5).coerceIn(0.0, (w - 1).toDouble())
            val x0 = floor(sourceX).toInt()
            val x1 = min(x0 + 1, w - 1)
            val fx = sourceX - x0
            val top = image.luminance(x0, y0) * (1.0 - fx) + image.luminance(x1, y0) * fx
            val bottom = image.luminance(x0, y1) * (1.0 - fx) + image.luminance(x1, y1) * fx
            out[y * outWidth + x] = (top * (1.0 - fy) + bottom * fy)
                .roundToInt().coerceIn(0, 255).toDouble()
        }
    }
    return out
}

/**
 * 把「类别图里的一个连通域」变成符号分类器输入：按 blob 的包围盒裁出该 blob 所属通道的
 * 二值 mask（本通道像素 255、其余 0），缩放并分类。
 *
 * 与 oemer 的差异：oemer 在分类前还会对 clef/key 通道做一次竖向核的形态学开闭、bbox 合并
 * 和过滤；这里直接用连通域包围盒（由 [OmrShapeExtractor] 得到的 bbox），因此裁剪范围可能
 * 与 oemer 略有出入。调用方应先用几何规则挑好候选 blob（见 [OmrSymbolClassifier]）。
 */
class OmrGlyphClassifier(val model: OmrSvmModel) {
    fun predict(region: GrayImage): OmrSvmPrediction =
        model.predict(resizeGlyphFeatures(region, model.width, model.height))

    fun predict(classMap: OmrClassMap, blob: OmrBlob): OmrSvmPrediction =
        predict(classMap, blob.rect, blob.channel, excludeRects = emptyList())

    /**
     * 按任意矩形（例如合并后不再对应单个连通域的休止符候选框）裁出 [channel] 的二值 mask
     * 并分类。矩形夹进类别图边界，完全在图外即拒绝。
     *
     * [excludeRects] 内与矩形相交的像素会被涂黑（不参与 mask）：休止符裁剪时用它把同一通道里的
     * 小节线、已匹配符头的符干减掉，接近 oemer 先在原图上 `stems_rests - group_map - 小节线`
     * 再取区域的做法。排除按包围盒近似（无法从 [OmrBlob] 取到逐像素集合）。
     */
    fun predict(
        classMap: OmrClassMap,
        rect: PixelRect,
        channel: Int,
        excludeRects: List<PixelRect> = emptyList(),
    ): OmrSvmPrediction {
        require(channel in 0 until classMap.channels) {
            "blob 通道 $channel 超出类别图通道数 ${classMap.channels}"
        }
        val clamped = rect.clampTo(classMap.width, classMap.height)
        require(!clamped.isEmpty) { "候选框 $rect 完全落在类别图外（${classMap.width}×${classMap.height}）" }
        val pixels = ByteArray(clamped.width * clamped.height)
        for (row in 0 until clamped.height) {
            val y = clamped.top + row
            for (col in 0 until clamped.width) {
                val x = clamped.left + col
                if (classMap.classAt(x, y) != channel) continue
                var excluded = false
                for (exclude in excludeRects) {
                    if (x >= exclude.left && x < exclude.right && y >= exclude.top && y < exclude.bottom) {
                        excluded = true
                        break
                    }
                }
                if (!excluded) pixels[row * clamped.width + col] = 255.toByte()
            }
        }
        return predict(GrayImage(clamped.width, clamped.height, pixels))
    }
}
