package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationStroke

/**
 * R58：手写批注的笔。forScore 的批注不是只有一种笔触；古典吉他谱上用颜色区分
 * 指法、乐句和待练难点，用粗细把重点圈出来，比只留一种墨色更实用。
 *
 * 这里只定义可选的墨色与笔宽；真正落到每一笔上的值仍写进已有
 * [AnnotationStroke.colorArgb] / [AnnotationStroke.widthLogical]，旧批注保持原样。
 */
enum class AnnotationInk(
    val wire: String,
    val label: String,
    val argb: Long,
) {
    BROWN("brown", "深棕", AnnotationStroke.DEFAULT_INK),
    BLACK("black", "墨黑", 0xFF141414L),
    BLUE("blue", "靛蓝", 0xFF1D5FA8L),
    RED("red", "朱红", 0xFFB3261EL),
}

enum class AnnotationPenWidth(
    val wire: String,
    val label: String,
    val logical: Double,
) {
    FINE("fine", "细", 1.8),
    MEDIUM("medium", "中", AnnotationStroke.DEFAULT_WIDTH),
    BOLD("bold", "粗", 4.2),
}

/** R61：当前批注手势是书写还是单笔橡皮。它管这一次会话的输入，不写偏好、不进 `.msa`。 */
internal enum class AnnotationTool { PEN, ERASER }

internal val ANNOTATION_INKS: List<AnnotationInk> = AnnotationInk.entries
internal val ANNOTATION_PEN_WIDTHS: List<AnnotationPenWidth> = AnnotationPenWidth.entries

internal fun annotationInkFromWire(wire: String?): AnnotationInk =
    AnnotationInk.entries.firstOrNull { it.wire == wire } ?: AnnotationInk.BROWN

internal fun annotationPenWidthFromWire(wire: String?): AnnotationPenWidth =
    AnnotationPenWidth.entries.firstOrNull { it.wire == wire } ?: AnnotationPenWidth.MEDIUM
