package com.guitarscore.ui.render

/**
 * 绘制后端：渲染层只把「已算好的坐标 + 图元」发下去，绝不回头问后端任何几何。
 *
 * 为什么中间要有这一层：
 * 1. 合规性可测——契约 H5（只画不算 x）不能靠人眼评审，`RecordingTarget`（commonTest）
 *    把每次图元的坐标记下来，断言它逐位等于 `SystemLayout.event_x`；
 * 2. 平台可替换——桌面/iOS 走 Skia，将来安卓走 `android.graphics`，绘制规则一行不用改。
 *
 * 坐标：**页面逻辑像素**（`LayoutResult` 的坐标系，左边缘 0），已由调用方按
 * `Transform` 换算到设备坐标。后端不得再做任何缩放/取整之外的加工。
 *
 * 线程：只在渲染线程使用；实现可以在内部缓存（字体对象），但不得跨帧持有绘制状态。
 */
interface RenderTarget {

    /** 一条实线。[width] 是设备坐标下的笔宽。 */
    fun line(x0: Double, y0: Double, x1: Double, y1: Double, width: Double, color: Int)

    /** 填充矩形（小节线、谱线粗细、品位数字背后的弦线断口）。 */
    fun fillRect(x: Double, y: Double, width: Double, height: Double, color: Int)

    /** 填充椭圆。[cx]/[cy] 是中心。用于没有音乐字体时的符头降级形状。 */
    fun oval(cx: Double, cy: Double, radiusX: Double, radiusY: Double, color: Int)

    /**
     * 描边圆环。用于左手「圈号」——圈是**画出来的**，不依赖字体里有没有圈号字形
     * （U+2460 那套在正文字体里是 .notdef，见 [Smufl] 的说明）。
     */
    fun strokeCircle(cx: Double, cy: Double, radius: Double, strokeWidth: Double, color: Int)

    /**
     * 画一段文本/音乐字形。
     *
     * @param x 文本起点（左边缘，不是字形墨迹左缘）；
     * @param baselineY 基线 y；
     * @param em 字号（= 1 em 的像素高度）。SMuFL 符号与文字都按 em 计量。
     */
    fun text(text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int)
}

/** 字体族：音乐字形（SMuFL/Bravura）与正文字形（数字、pima 字母）严格分开。 */
enum class FontFace {
    /** Bravura 等 SMuFL 字体，码位在私用区。 */
    MUSIC,

    /** 正文无衬线字体：品位数字、pima、降级圈号。 */
    TEXT,

    /** R76：六线谱左侧竖排 TAB 标头的粗衬线展示字（参照 forScore/传统刻版）。 */
    SERIF_BOLD,
}

/**
 * 字形墨迹盒，坐标相对**基线与起点**（x 右正、y 下正，故 top 通常为负）。
 *
 * 用墨迹而不是 advance 来做居中对齐：SMuFL 符号的 advance 与墨迹盒差别很大
 * （谱号、圈号尤其明显），按 advance 居中会系统性偏移（spike §2.3）。
 */
data class InkBounds(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val centerX: Double get() = (left + right) / 2.0
    val centerY: Double get() = (top + bottom) / 2.0
}

/**
 * 字体度量接口：渲染层判断「怎么摆」需要拿字号换墨迹盒，但不该知道 Skia。
 *
 * 实现方要保证同一 (text, em, face) 返回同值（缓存允许），否则绘制不幂等。
 */
interface MusicFont {

    /** 音乐字体是否可用。为 false 时渲染层走几何降级形状（不画豆腐块）。 */
    val hasMusicFace: Boolean

    fun advance(text: String, em: Double, face: FontFace): Double

    fun inkBounds(text: String, em: Double, face: FontFace): InkBounds

    /** 大写字母高度（正文字体用于把数字视觉居中到弦线上）。 */
    fun capHeight(em: Double, face: FontFace): Double
}

/**
 * 无字体环境下的兜底度量：按经验比例估算，保证「字体没加载」时谱面仍然画得出来。
 *
 * 比例来自 spike §2.3 的实测（Bravura 与 Helvetica 的常用字符），只用于降级路径；
 * 有真字体时绝不用它（否则就是第二套度量，和排版层打架）。
 */
object FallbackMusicFont : MusicFont {

    override val hasMusicFace: Boolean = false

    override fun advance(text: String, em: Double, face: FontFace): Double =
        text.length * em * if (face == FontFace.MUSIC) 0.62 else 0.55

    override fun inkBounds(text: String, em: Double, face: FontFace): InkBounds {
        val advance = advance(text, em, face)
        val ascent = if (face == FontFace.MUSIC) 0.9 * em else 0.72 * em
        val descent = if (face == FontFace.MUSIC) 0.2 * em else 0.0
        return InkBounds(left = 0.0, top = -ascent, right = advance, bottom = descent)
    }

    override fun capHeight(em: Double, face: FontFace): Double = 0.70 * em
}
