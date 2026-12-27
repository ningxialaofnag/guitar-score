package com.guitarscore.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

/**
 * 深色外观下的谱面纸墨补充规则。
 *
 * 矢量谱面直接换 [com.guitarscore.ui.render.RenderRules]：纯黑纸 + 纯白墨。
 * 这里处理无法换笔色的两类像素：
 * 1. 原谱扫描图 / 相册照片 → 只用显示用 ColorFilter 做纯黑白亮度反相，
 *    不写回文件；白纸→纯黑、黑墨→纯白，同时把彩色纸纹压成无彩度的灰阶。
 * 2. 手写批注保存的是用户原墨色：浅色下保持原色；纯黑纸上默认深棕仍显示为纯白，
 *    用户另选的墨色则提亮成同色系浅墨，保留「蓝色/红色」的区分而不是全部涂成白色。
 */

/**
 * 先把 sRGB 按 Rec.709 亮度合成，再做 `255 - 亮度` 的逐通道映射：输入纯白纸→
 * 纯黑 #000000，输入黑墨→纯白 #FFFFFF，灰阶保持无彩度。不加任何暖色或蓝灰色调。
 *
 * Compose ColorMatrix 是 4×5 行主序：R/G/B/A 各一行，第 5 列是 0..255 的偏移。
 * 三行系数由 Rec.709 亮度权重手算并随测试固定，避免运行时依赖浮点 pow 的平台差异。
 */
internal val DARK_PAPER_RASTER_MATRIX: FloatArray = floatArrayOf(
    -0.2126f, -0.7152f, -0.0722f, 0f, 255f,
    -0.2126f, -0.7152f, -0.0722f, 0f, 255f,
    -0.2126f, -0.7152f, -0.0722f, 0f, 255f,
    0f, 0f, 0f, 1f, 0f,
)

/** 仅用于屏幕绘制：把原谱位图显示成「纯黑纸白谱」，原始文件不变。 */
internal val DARK_PAPER_RASTER_FILTER: ColorFilter by
    // JVM 单测只校验矩阵数值，没有 Skiko 图形上下文；首次真正绘制时再构造 ColorFilter。
    lazy { ColorFilter.colorMatrix(ColorMatrix(DARK_PAPER_RASTER_MATRIX)) }

/**
 * 批注颜色在纯黑纸面上的显示色：默认墨改成纯白 #FFFFFF；另选的颜色按 sRGB 通道向白
 * 提亮，保留色相区分，同时保留原墨的透明度。浅色返回原值，只换绘制色，不写回用户数据。
 */
internal fun annotationInkOnPaper(colorArgb: Long, darkPaper: Boolean): Color {
    val base = Color(colorArgb)
    if (!darkPaper) return base
    if (colorArgb == com.guitarscore.app.annotation.AnnotationStroke.DEFAULT_INK) {
        return Color(red = 1f, green = 1f, blue = 1f, alpha = base.alpha)
    }
    val lift = 0.6f
    return Color(
        red = base.red + (1f - base.red) * lift,
        green = base.green + (1f - base.green) * lift,
        blue = base.blue + (1f - base.blue) * lift,
        alpha = base.alpha,
    )
}
