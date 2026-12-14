package com.guitarscore.ui.render

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LinearSpan
import com.guitarscore.contract.MeasureSpan
import com.guitarscore.contract.SystemLayout

/**
 * 记录式绘制后端：契约测试用它抓「每次落笔的坐标」。
 *
 * 存在的理由：契约 H5（只画不算 x）无法靠人眼评审。只有把渲染层发出的图元坐标
 * 逐项记下来、与 `SystemLayout.event_x` 比对，才算真的验过。
 */
class RecordingRenderTarget : RenderTarget {

    data class TextOp(val text: String, val x: Double, val baselineY: Double, val em: Double, val face: FontFace)

    data class LineOp(val x0: Double, val y0: Double, val x1: Double, val y1: Double, val width: Double)

    data class RectOp(val x: Double, val y: Double, val width: Double, val height: Double, val color: Int)

    data class OvalOp(val cx: Double, val cy: Double, val radiusX: Double, val radiusY: Double)

    data class CircleOp(val cx: Double, val cy: Double, val radius: Double, val strokeWidth: Double)

    val texts: MutableList<TextOp> = mutableListOf()
    val lines: MutableList<LineOp> = mutableListOf()
    val rects: MutableList<RectOp> = mutableListOf()
    val ovals: MutableList<OvalOp> = mutableListOf()
    val circles: MutableList<CircleOp> = mutableListOf()

    fun clear() {
        texts.clear()
        lines.clear()
        rects.clear()
        ovals.clear()
        circles.clear()
    }

    /** 音乐字形调用（SMuFL 私用区码位）。 */
    fun musicTexts(): List<TextOp> = texts.filter { it.face == FontFace.MUSIC }

    fun textOps(text: String): List<TextOp> = texts.filter { it.text == text }

    override fun line(x0: Double, y0: Double, x1: Double, y1: Double, width: Double, color: Int) {
        lines.add(LineOp(x0, y0, x1, y1, width))
    }

    override fun fillRect(x: Double, y: Double, width: Double, height: Double, color: Int) {
        rects.add(RectOp(x, y, width, height, color))
    }

    override fun oval(cx: Double, cy: Double, radiusX: Double, radiusY: Double, color: Int) {
        ovals.add(OvalOp(cx, cy, radiusX, radiusY))
    }

    override fun strokeCircle(cx: Double, cy: Double, radius: Double, strokeWidth: Double, color: Int) {
        circles.add(CircleOp(cx, cy, radius, strokeWidth))
    }

    override fun text(text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int) {
        texts.add(TextOp(text, x, baselineY, em, face))
    }
}

/**
 * 确定性字体度量：advance = 0.5 em/字符，墨迹盒 = [0, -0.7em, advance, 0]，capHeight = 0.7 em。
 *
 * 用它而不是真 Bravura：契约测试要跑在 jvm 与 iOS 两端（commonTest），且断言的是
 * 「渲染层有没有自己算 x」，不是字体长什么样。比例固定，坐标就能精确反推。
 */
class FakeMusicFont(override val hasMusicFace: Boolean = true) : MusicFont {

    override fun advance(text: String, em: Double, face: FontFace): Double = text.length * 0.5 * em

    override fun inkBounds(text: String, em: Double, face: FontFace): InkBounds =
        InkBounds(left = 0.0, top = -0.7 * em, right = advance(text, em, face), bottom = 0.0)

    override fun capHeight(em: Double, face: FontFace): Double = 0.7 * em
}

/** 测试用的 system 装配辅助：字形坐标显式给，绝不经过排版算法。 */
object SyntheticSystems {

    const val SPACE = 8.0
    const val STAFF_TOP = 40.0

    /**
     * 造一个 system：
     * - 五线谱 5 条线、六线谱 6 条弦线（弦距 2 space，与 LayoutRules 一致）；
     * - 每个 x 一列：符头 + 品位数字 + 左手圈号 + 右手字母，四个字形的**中心**都等于该列的 x；
     * - `event_x` 就是这些列坐标，逐项给出（测试的判据）。
     */
    fun simple(
        columnXs: List<Double>,
        eventLinearIndices: List<Int?> = columnXs.indices.map { it },
        includeClef: Boolean = true,
        extraGlyphs: List<Glyph> = emptyList(),
    ): SystemLayout {
        val glyphs = mutableListOf<Glyph>()
        var id = 0
        fun add(kind: String, x: Double, y: Double, w: Double, h: Double, text: String?, li: Int?) {
            glyphs += Glyph("g${id++}", kind, x, y, w, h, text, li)
        }

        // 五线谱线
        for (i in 0..4) {
            val y = STAFF_TOP + i * SPACE
            add("staff_line", 20.0, y - 0.34, 500.0, 0.68, null, null)
        }
        val staffBottom = STAFF_TOP + 4 * SPACE
        val tabTop = staffBottom + 2 * SPACE
        // 六线谱弦线（弦距 2 space）
        for (i in 0..5) {
            val y = tabTop + i * 2 * SPACE
            add("string_line", 20.0, y - 0.34, 500.0, 0.68, null, null)
        }
        if (includeClef) {
            add("clef", 22.0, STAFF_TOP, 2 * SPACE, 4 * SPACE, null, null)
        }

        val noteW = 1.18 * SPACE
        val noteH = 0.95 * SPACE
        val textH = 1.30 * SPACE
        columnXs.forEachIndexed { index, x ->
            val li = eventLinearIndices.getOrNull(index)
            add("notehead", x - noteW / 2, staffBottom - 3 * SPACE - noteH / 2, noteW, noteH, null, li)
            val stringLineY = tabTop + 1 * 2 * SPACE // 第 2 弦
            add("fret_number", x - textH * 0.31, stringLineY - textH / 2, textH * 0.62, textH, "${index + 1}", li)
            add("left_finger", x - textH / 2, stringLineY - 1.25 * SPACE - textH / 2, textH, textH, "2", li)
            add("right_finger", x - textH * 0.4, stringLineY + 1.25 * SPACE - textH / 2, textH * 0.8, textH, "i", li)
        }
        glyphs += extraGlyphs

        return SystemLayout(
            system_index = 0,
            page_index = 0,
            measure_span = MeasureSpan(0, 0),
            linear_index_span = LinearSpan(0, 0),
            y_top = STAFF_TOP - 3 * SPACE,
            y_bottom = tabTop + 5 * 2 * SPACE + 2 * SPACE,
            event_x = columnXs,
            glyphs = glyphs,
        )
    }
}
