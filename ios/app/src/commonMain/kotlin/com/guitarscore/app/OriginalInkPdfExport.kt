package com.guitarscore.app

import com.guitarscore.app.annotation.OriginalInkStroke

/**
 * R89：导出「带手写批注的 PDF 副本」。
 *
 * 用户练谱时在原谱上圈了难点，自然希望导出的副本也带着这些墨迹。原谱文件本身
 * 仍然只读，只有显式点「导出带批注的 PDF…」才生成一份新 PDF：逐页保留原页面
 * 内容与方向，并在上面画入 [OriginalInkDocument] 里属于该页的手写笔迹。
 *
 * 平台实现都只读取 [bytes] 和传入的墨迹；返回 null 表示无法生成，由界面提示重试，
 * 不能交出半份 PDF。JVM 端只有单测、不装 PDF 库，因此返回 null。
 */
expect fun bakeOriginalInkIntoPdf(
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray?

/** [name] 是否明显是 PDF（扩展名或文件头）；用于决定是否显示带批注 PDF 导出。 */
internal fun isOriginalPdfBytes(name: String, bytes: ByteArray): Boolean =
    name.trim().endsWith(".pdf", ignoreCase = true) ||
        (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())

/**
 * 只导出确实能画进 PDF 的墨迹：必须有笔迹，且每一笔都属于现有页、点都在 0..1。
 * 数据不合法时整次返回 null，避免悄悄漏掉某页或把墨迹画到错误的位置。
 */
internal fun originalInkStrokesForPdfExport(
    strokes: List<OriginalInkStroke>,
    pageCount: Int,
): List<OriginalInkStroke>? {
    if (pageCount <= 0 || strokes.isEmpty()) return null
    val usable = strokes.filter { it.points.isNotEmpty() }
    if (usable.isEmpty()) return null
    val valid = usable.all { stroke ->
        stroke.pageIndex in 0 until pageCount &&
            stroke.widthFraction.isFinite() && stroke.widthFraction > 0.0 &&
            stroke.points.all { p ->
                p.x.isFinite() && p.y.isFinite() &&
                    p.x in 0.0..1.0 && p.y in 0.0..1.0
            }
    }
    return if (valid) usable else null
}

/**
 * 把 ARGB 长整型拆成 0..1 的 RGBA，供平台 PDF 绘制使用。墨迹数据里存的是用户选笔时的
 * 原始颜色，深色纸面只在屏幕显示时提亮，导出到 PDF 仍按原墨色。
 */
internal data class OriginalInkRgba(
    val red: Double,
    val green: Double,
    val blue: Double,
    val alpha: Double,
)

internal fun originalInkRgba(argb: Long): OriginalInkRgba = OriginalInkRgba(
    red = ((argb ushr 16) and 0xFF).toDouble() / 255.0,
    green = ((argb ushr 8) and 0xFF).toDouble() / 255.0,
    blue = (argb and 0xFF).toDouble() / 255.0,
    alpha = ((argb ushr 24) and 0xFF).toDouble() / 255.0,
)

/**
 * 归一化视觉坐标（左上原点，u 向右 / v 向下）→ 原始 PDF 用户空间（左下原点）。
 * 坐标原点是 MediaBox 的左下角；输出宽高取页面转向后的视觉宽高。
 * 平台实现共用这份几何，保证 /Rotate 90、180、270 的页上墨迹不跑位。
 */
internal fun originalInkPdfPoint(
    u: Double,
    v: Double,
    mediaWidth: Double,
    mediaHeight: Double,
    lowerLeftX: Double,
    lowerLeftY: Double,
    rotation: Int,
): Pair<Float, Float> {
    val x: Double
    val y: Double
    when (((rotation % 360) + 360) % 360) {
        90 -> {
            // 顺时针 90°：显示向右对应原始向上，显示向下对应原始向右。
            x = lowerLeftX + v * mediaWidth
            y = lowerLeftY + u * mediaHeight
        }
        180 -> {
            x = lowerLeftX + (1.0 - u) * mediaWidth
            y = lowerLeftY + (1.0 - v) * mediaHeight
        }
        270 -> {
            x = lowerLeftX + (1.0 - v) * mediaWidth
            y = lowerLeftY + (1.0 - u) * mediaHeight
        }
        else -> {
            x = lowerLeftX + u * mediaWidth
            y = lowerLeftY + (1.0 - v) * mediaHeight
        }
    }
    return x.toFloat() to y.toFloat()
}
