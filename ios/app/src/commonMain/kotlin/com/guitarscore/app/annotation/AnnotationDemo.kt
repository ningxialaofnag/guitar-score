package com.guitarscore.app.annotation

import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform

/**
 * 无头验收用的演示笔画（T-0403）。
 *
 * 模拟器没有可脚本化的触控/Apple Pencil 注入（`simctl` 不能发触摸事件），所以用
 * `--annotation-demo` 启动参数在第一页第一个音符头处生成一条对勾笔画。它和真实
 * 指针输入走**同一条管线**：逻辑点 → [AnnotationStrokeBuilder] 找最近字形 → 相对
 * 偏移落库 → 覆盖层按 `renderer.currentTransform()` 重锚绘制。用来验证：
 * 1. 墨迹能持久保存（重启后还在）；
 * 2. 缩放后墨迹仍贴在同一个音符上（截图对比）；
 * 3. 锚点存的是「字形标识 + 相对偏移」而不是屏幕坐标。
 */
fun buildDemoStroke(layout: LayoutResult, strokeId: Long = 1L): AnnotationStroke? {
    val page = layout.pages.firstOrNull() ?: return null
    val system = page.systems.firstOrNull() ?: return null
    val glyph = system.glyphs.firstOrNull { it.kind == "notehead" && it.event_linear_index != null }
        ?: system.glyphs.firstOrNull()
        ?: return null
    val cx = glyph.x + glyph.width / 2.0
    val cy = glyph.y + glyph.height / 2.0
    // 逻辑像素下的对勾：从符头中心起笔向上画，长度不超过一行。
    val logicalPoints = listOf(
        LogicalPoint(cx, cy),
        LogicalPoint(cx + 12.0, cy + 20.0),
        LogicalPoint(cx + 30.0, cy - 10.0),
        LogicalPoint(cx + 52.0, cy - 44.0),
    )
    val identity = Transform(scale_x = 1.0, scale_y = 1.0, translate_x = 0.0, translate_y = 0.0)
    val builder = AnnotationStrokeBuilder(
        layout = layout,
        pageIndex = page.page_index,
        strokeId = strokeId,
        colorArgb = AnnotationStroke.DEFAULT_INK,
        widthLogical = AnnotationStroke.DEFAULT_WIDTH,
    )
    if (!builder.begin(logicalPoints.first().x, logicalPoints.first().y, identity)) return null
    for (point in logicalPoints.drop(1)) {
        builder.append(point.x, point.y, identity)
    }
    return builder.build()
}
