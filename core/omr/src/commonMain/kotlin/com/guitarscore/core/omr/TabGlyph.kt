package com.guitarscore.core.omr

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 吉他标准调弦的空弦发声音高（MIDI）。索引 0 = 第 1 弦（高音 e'，TAB 最上面一条线），
 * 索引 5 = 第 6 弦（低音 E，TAB 最下面一条线）。EADGBE 从低到高 40/45/50/55/59/64。
 */
object TabTuning {
    val STANDARD_OPEN_MIDI: List<Int> = listOf(64, 59, 55, 50, 45, 40)

    /** 取某根弦的空弦发声音高（MIDI）；[string] 为 1..6（1 = 最上面那条线）。 */
    fun openMidi(string: Int, openMidi: List<Int> = STANDARD_OPEN_MIDI): Int {
        require(string in 1..6) { "弦号须在 1..6：$string" }
        require(openMidi.size == 6) { "调弦表须正好 6 根弦：${openMidi.size}" }
        return openMidi[string - 1]
    }

    /** 某个「弦 + 品位」的发声音高（MIDI）= 空弦 + 品位。 */
    fun soundingMidi(string: Int, fret: Int, openMidi: List<Int> = STANDARD_OPEN_MIDI): Int {
        require(fret in 0..36) { "品位须在 0..36：$fret" }
        return openMidi(string, openMidi) + fret
    }
}

/** 字形分类时允许的候选字符集：品位数字（0–9）与右手指法字母（p/i/m/a）互不混淆。 */
enum class TabGlyphAlphabet {
    /** 品位数字 0–9。 */
    DIGITS,

    /** 右手指法：p（拇指）/ i（食指）/ m（中指）/ a（无名指）。 */
    PIMA,
}

/**
 * 一个二值化后的 TAB 字形候选（原图坐标）。
 *
 * [mask] 是按 [rect] 紧裁的按行优先二值掩码（`true` = 墨迹/暗像素），宽高即 [width]×[height]；
 * [holeArea] 是被本字形完全围住的空格数（圈号外环检测用）；[fillRatio] 是墨迹占包围盒比例。
 */
class TabGlyph(
    val rect: PixelRect,
    val width: Int,
    val height: Int,
    val mask: BooleanArray,
    val area: Int,
    val holeArea: Int,
    val centroidX: Double,
    val centroidY: Double,
) {
    val fillRatio: Double get() = if (area <= 0 || width <= 0 || height <= 0) 0.0 else area.toDouble() / (width * height)
}

/** 字形分类结果：`label` 为 null 表示低于阈值/判不出；[confidence] 是最高相关系数（0..1）。 */
data class TabGlyphPrediction(
    val label: String?,
    val confidence: Double,
)

/** 字形分类器边界（平台可注入 ONNX/其它模型；默认实现见 [TabGlyphTemplateClassifier]）。 */
interface TabGlyphClassifier {
    fun classify(glyph: TabGlyph, alphabet: TabGlyphAlphabet): TabGlyphPrediction
}

/**
 * 内置模板分类器（T-0507B 首批）：按紧包围盒把字形掩码中心对齐双线性缩放到 16×24、
 * 4bit 量化，再与「数字 0–9 / pima」的 3 套字体模板（见 [TabGlyphTemplates]）做 Pearson
 * 相关，取最高分标签；低于阈值返回 null。
 *
 * 模板只覆盖印刷体常见字体（Arial/Times/Courier 粗体）；手写或装饰字体不在覆盖范围。
 * 这是可替换的默认实现，平台侧可注入自己的 [TabGlyphClassifier]。
 */
class TabGlyphTemplateClassifier(
    private val minDigitCorrelation: Double = 0.35,
    private val minPimaCorrelation: Double = 0.30,
    templates: Map<String, List<String>> = TabGlyphTemplates.BY_LABEL,
) : TabGlyphClassifier {
    private val decoded: Map<String, List<DoubleArray>>

    init {
        require(minDigitCorrelation in 0.0..1.0) { "minDigitCorrelation 须在 [0,1]：$minDigitCorrelation" }
        require(minPimaCorrelation in 0.0..1.0) { "minPimaCorrelation 须在 [0,1]：$minPimaCorrelation" }
        for (label in DIGIT_LABELS + PIMA_LABELS) {
            require(templates[label]?.isNotEmpty() == true) { "模板缺少标签 $label" }
            for (hex in templates.getValue(label)) {
                require(hex.length == TabGlyphTemplates.WIDTH * TabGlyphTemplates.HEIGHT) {
                    "模板 $label 长度应为 ${TabGlyphTemplates.WIDTH * TabGlyphTemplates.HEIGHT}：${hex.length}"
                }
            }
        }
        decoded = templates.mapValues { (_, hexes) -> hexes.map { decodeHex(it) } }
    }

    override fun classify(glyph: TabGlyph, alphabet: TabGlyphAlphabet): TabGlyphPrediction {
        require(glyph.width > 0 && glyph.height > 0) { "字形为空：${glyph.rect}" }
        val feature = normalize(glyph)
        val candidates = when (alphabet) {
            TabGlyphAlphabet.DIGITS -> DIGIT_LABELS
            TabGlyphAlphabet.PIMA -> PIMA_LABELS
        }
        val threshold = if (alphabet == TabGlyphAlphabet.DIGITS) minDigitCorrelation else minPimaCorrelation
        var bestLabel: String? = null
        var best = -2.0
        for (label in candidates) {
            for (template in decoded.getValue(label)) {
                val score = correlation(feature, template)
                if (score > best) {
                    best = score
                    bestLabel = label
                }
            }
        }
        return TabGlyphPrediction(
            label = if (best >= threshold) bestLabel else null,
            confidence = best.coerceIn(0.0, 1.0),
        )
    }

    /** 与 `export_tab_templates.py` 相同的归一化：中心对齐双线性 → 0..255 → 4bit 量化。 */
    private fun normalize(glyph: TabGlyph): DoubleArray {
        val w = glyph.width
        val h = glyph.height
        val outW = TabGlyphTemplates.WIDTH
        val outH = TabGlyphTemplates.HEIGHT
        val out = DoubleArray(outW * outH)
        val scaleX = w.toDouble() / outW
        val scaleY = h.toDouble() / outH
        for (y in 0 until outH) {
            val sy = ((y + 0.5) * scaleY - 0.5).coerceIn(0.0, (h - 1).toDouble())
            val y0 = floor(sy).toInt()
            val y1 = min(y0 + 1, h - 1)
            val fy = sy - y0
            for (x in 0 until outW) {
                val sx = ((x + 0.5) * scaleX - 0.5).coerceIn(0.0, (w - 1).toDouble())
                val x0 = floor(sx).toInt()
                val x1 = min(x0 + 1, w - 1)
                val fx = sx - x0
                val top = ink(glyph, x0, y0, w) * (1.0 - fx) + ink(glyph, x1, y0, w) * fx
                val bottom = ink(glyph, x0, y1, w) * (1.0 - fx) + ink(glyph, x1, y1, w) * fx
                val value = (top * (1.0 - fy) + bottom * fy) * 255.0
                out[y * outW + x] = (value / 255.0 * 15.0).roundToInt().toDouble()
            }
        }
        return out
    }

    private fun ink(glyph: TabGlyph, x: Int, y: Int, w: Int): Double =
        if (glyph.mask[y * w + x]) 1.0 else 0.0

    private fun correlation(a: DoubleArray, b: DoubleArray): Double {
        var sumA = 0.0
        var sumB = 0.0
        for (i in a.indices) {
            sumA += a[i]
            sumB += b[i]
        }
        val meanA = sumA / a.size
        val meanB = sumB / b.size
        var num = 0.0
        var da = 0.0
        var db = 0.0
        for (i in a.indices) {
            val x = a[i] - meanA
            val y = b[i] - meanB
            num += x * y
            da += x * x
            db += y * y
        }
        if (da == 0.0 || db == 0.0) return 0.0
        return num / kotlin.math.sqrt(da * db)
    }

    private fun decodeHex(hex: String): DoubleArray = DoubleArray(hex.length) { i ->
        val c = hex[i]
        val value = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            else -> error("模板含非法字符 $c")
        }
        value.toDouble()
    }

    private companion object {
        val DIGIT_LABELS = (0..9).map { it.toString() }
        val PIMA_LABELS = listOf("p", "i", "m", "a")
    }
}
