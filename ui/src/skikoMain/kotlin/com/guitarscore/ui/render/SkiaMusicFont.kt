package com.guitarscore.ui.render

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Typeface
import kotlin.math.roundToLong

/**
 * Skia 直连的字体引擎：桌面与 iOS 共用（两端 CMP 的绘制底座都是 skiko）。
 *
 * 为什么不用 Compose 的 `Text` / `drawText`：音乐字形要**逐字形**定位（符头中心、圈号
 * 墨迹中心、品位数字压在弦线上），并且需要墨迹盒而不是 advance。skiko 的 `Font` 能直接
 * 给出 `measureText`（墨迹盒）与 `measureTextWidth`（advance），CMP 的高层文本栈不给这些。
 * spike 已经验证过 Bravura 在同一套 API 下 20/20 个 SMuFL 码位都能取到字形。
 *
 * 线程：只在渲染线程使用；字体对象按 (face, em) 缓存，热循环里不 new Font。
 */
class SkiaMusicFont private constructor(
    private val music: Typeface?,
    private val text: Typeface?,
    private val serifBold: Typeface?,
) : MusicFont {

    private val paint = Paint().apply {
        isAntiAlias = true
    }

    /** 字体对象缓存：key = 字体族序号 << 40 | 量化后的字号（1/4 px）。 */
    private val fontCache = HashMap<Long, Font>()

    /** 墨迹盒缓存：轮廓求包围盒比 measureText 贵，但只在第一次碰到该 (text, em) 时算。 */
    private val inkCache = HashMap<InkKey, InkBounds>()

    override val hasMusicFace: Boolean get() = music != null

    /** 诊断用：实际加载到的字体族名（报告里要写清楚用的是哪套字体）。 */
    val musicFamily: String get() = music?.familyName ?: "(未加载，走几何降级)"

    val textFamily: String get() = text?.familyName ?: "(未加载)"

    override fun advance(text: String, em: Double, face: FontFace): Double =
        font(face, em).measureTextWidth(text).toDouble()

    /**
     * 墨迹盒：**按字形轮廓算**，不用 `Font.measureText`。
     *
     * 为什么：`measureText` 返回的是布局盒（含字体 ascent/descent 与字形留白），实测
     * Bravura 的高音谱号在该口径下是 1.86 em 高，而真实墨迹只有约 1.1 em —— 按布局盒
     * 居中会把符头、圈号、谱号系统性挪位（本卡实测：符头偏 1.5 逻辑 px）。
     * `Font.getPath(glyphId).bounds` 给的是轮廓的紧包围盒，才是「眼睛看到的那个盒子」。
     *
     * 多字符文本（"10" 这种两位品位）按逐字符 advance 累加取并集；结果按
     * (text, em, face) 缓存，热路径不重复算轮廓。
     */
    override fun inkBounds(text: String, em: Double, face: FontFace): InkBounds {
        if (text.isEmpty()) return InkBounds(0.0, 0.0, 0.0, 0.0)
        val key = InkKey(text, quantize(em), face.ordinal)
        inkCache[key]?.let { return it }
        val computed = computeInk(text, em, face)
        inkCache[key] = computed
        return computed
    }

    private fun computeInk(text: String, em: Double, face: FontFace): InkBounds {
        val font = font(face, em)
        val typeface = font.typeface
        if (typeface == null) {
            val advance = font.measureTextWidth(text).toDouble()
            return InkBounds(0.0, -0.7 * em, advance, 0.0)
        }
        var pen = 0.0
        var left = Double.MAX_VALUE
        var top = Double.MAX_VALUE
        var right = -Double.MAX_VALUE
        var bottom = -Double.MAX_VALUE
        // 逐字符取轮廓。本模块的字符集全是 BMP（SMuFL 私用区 U+E000..U+E5FF、ASCII 数字
        // 与 pima 字母），不做代理对拆解；Kotlin/Native 上也没有 `String.codePointAt`。
        var index = 0
        while (index < text.length) {
            val codePoint = text[index].code
            val glyphId = typeface.getUTF32Glyph(codePoint)
            val path = if (glyphId.toInt() != 0) runCatching { font.getPath(glyphId) }.getOrNull() else null
            if (path != null) {
                val bounds = path.bounds
                left = minOf(left, pen + bounds.left)
                top = minOf(top, bounds.top.toDouble())
                right = maxOf(right, pen + bounds.right)
                bottom = maxOf(bottom, bounds.bottom.toDouble())
            }
            pen += font.measureTextWidth(text.substring(index, index + 1)).toDouble()
            index++
        }
        if (left > right) return InkBounds(0.0, -0.7 * em, pen, 0.0)
        return InkBounds(left, top, right, bottom)
    }

    override fun capHeight(em: Double, face: FontFace): Double =
        font(face, em).metrics.capHeight.toDouble().let { if (it > 0.0) it else 0.7 * em }

    /** 把一段字形画到 skia 画布上（基线定位）。 */
    fun drawText(canvas: Canvas, text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int) {
        paint.color = color
        canvas.drawString(text, x.toFloat(), baselineY.toFloat(), font(face, em), paint)
    }

    private data class InkKey(val text: String, val emQuarterPx: Long, val face: Int)

    private fun quantize(em: Double): Long = (em * 4.0).roundToLong()

    private fun font(face: FontFace, em: Double): Font {
        val size = em.toFloat().coerceAtLeast(0.01f)
        val key = (face.ordinal.toLong() shl 40) or (size * 4f).roundToLong()
        fontCache[key]?.let { return it }
        val typeface = when (face) {
            FontFace.MUSIC -> music
            FontFace.TEXT -> text
            FontFace.SERIF_BOLD -> serifBold ?: text
        }
        val created = Font(typeface, size).apply { isSubpixel = true }
        fontCache[key] = created
        return created
    }

    companion object {
        /** 正文字体候选：品位数字/pima 用一个常规无衬线体即可。 */
        private val TEXT_FAMILIES = listOf(
            "Helvetica",
            "Arial",
            "Helvetica Neue",
            "Roboto",
            "DejaVu Sans",
            ".SF NS",
        )

        /**
         * 按平台缝读取随包的 Bravura 并构造字体。
         *
         * 字体缺失不抛异常：返回 `hasMusicFace == false` 的实例，渲染层自动降级成几何形状。
         * （把「字体没打包」变成一张可读的谱，而不是一个崩溃或一屏豆腐块。）
         */
        fun loadBundled(): SkiaMusicFont {
            val musicTypeface = loadMusicFontBytes()?.let { bytes ->
                runCatching { FontMgr.default.makeFromData(Data.makeFromBytes(bytes)) }.getOrNull()
            }
            return SkiaMusicFont(musicTypeface, resolveTextTypeface(), resolveSerifBoldTypeface())
        }

        /** 测试/预览用：不经平台缝，直接注入字体字节。 */
        fun fromBytes(musicFontBytes: ByteArray?): SkiaMusicFont {
            val musicTypeface = musicFontBytes?.let { bytes ->
                runCatching { FontMgr.default.makeFromData(Data.makeFromBytes(bytes)) }.getOrNull()
            }
            return SkiaMusicFont(musicTypeface, resolveTextTypeface(), resolveSerifBoldTypeface())
        }

        /** R76：TAB 竖排标头用粗衬线字（Times/Georgia 等），找不到则回退粗体默认族。 */
        private fun resolveSerifBoldTypeface(): Typeface? {
            val manager = FontMgr.default
            val families = listOf("Times New Roman", "Georgia", "Baskerville", "Palatino", "Noto Serif", "DejaVu Serif")
            for (family in families) {
                val typeface = runCatching { manager.matchFamilyStyle(family, FontStyle.BOLD) }.getOrNull()
                if (typeface != null) return typeface
            }
            return runCatching { manager.matchFamilyStyle(null, FontStyle.BOLD) }.getOrNull()
        }

        private fun resolveTextTypeface(): Typeface? {
            val manager = FontMgr.default
            for (family in TEXT_FAMILIES) {
                val typeface = runCatching { manager.matchFamilyStyle(family, FontStyle.NORMAL) }.getOrNull()
                if (typeface != null) return typeface
            }
            return runCatching { manager.matchFamilyStyle(null, FontStyle.NORMAL) }.getOrNull()
        }
    }
}
