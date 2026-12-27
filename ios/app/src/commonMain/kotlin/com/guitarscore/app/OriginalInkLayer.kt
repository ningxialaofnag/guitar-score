package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.guitarscore.app.annotation.OriginalInkDocument
import com.guitarscore.app.annotation.OriginalInkStroke
import com.guitarscore.app.annotation.OriginalInkStrokeBuilder
import com.guitarscore.app.annotation.nearestOriginalInkStroke
import kotlin.math.max
import kotlin.math.min

/** 把用户选的笔宽档换成相对页面短边的比例；屏幕缩放时笔迹不会变粗变细。 */
internal fun originalInkWidthFraction(width: AnnotationPenWidth): Double = width.logical / 900.0

/**
 * R88：原谱页面上的手写墨迹层。它叠在原谱位图上方，和页面共用同一个
 * 长宽框，所以平移、缩放、换页都自动跟着走。
 *
 * [tool] 为 null 时只绘制已保存的墨迹（平时阅读也看得见）；进入批注模式后，
 * 笔工具负责落笔，橡皮只按点命中一条笔迹。笔的输入消费指针事件，不会让
 * 下面的页面滚动条吃掉这一笔。
 */
@Composable
internal fun OriginalInkLayer(
    document: OriginalInkDocument,
    pageIndex: Int,
    tool: AnnotationTool?,
    penColorArgb: Long,
    penWidthFraction: Double,
    darkPaper: Boolean,
    eraseTolerancePx: Float,
    onStrokeCommitted: (OriginalInkStroke) -> Unit,
    onStrokeErased: (Long) -> Unit,
    onPointerActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val latestDocument by rememberUpdatedState(document)
    val latestOnStroke by rememberUpdatedState(onStrokeCommitted)
    val latestOnErase by rememberUpdatedState(onStrokeErased)
    val latestColor by rememberUpdatedState(penColorArgb)
    val latestWidth by rememberUpdatedState(penWidthFraction)
    val latestActive by rememberUpdatedState(onPointerActiveChange)
    var liveStroke by remember(pageIndex, tool) { mutableStateOf<OriginalInkStroke?>(null) }

    val inputModifier = when (tool) {
        null -> Modifier
        AnnotationTool.ERASER -> Modifier.pointerInput(pageIndex, tool) {
            detectTapGestures { position ->
                if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                val hit = nearestOriginalInkStroke(
                    doc = latestDocument,
                    pageIndex = pageIndex,
                    xNorm = position.x.toDouble() / size.width,
                    yNorm = position.y.toDouble() / size.height,
                    pageWidthPx = size.width.toFloat(),
                    pageHeightPx = size.height.toFloat(),
                    tolerancePx = eraseTolerancePx,
                )
                hit?.let { latestOnErase(it.id) }
            }
        }
        AnnotationTool.PEN -> Modifier.pointerInput(pageIndex, tool) {
            awaitEachGesture {
                if (size.width <= 0 || size.height <= 0) return@awaitEachGesture
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val builder = OriginalInkStrokeBuilder(
                    pageIndex = pageIndex,
                    strokeId = latestDocument.nextStrokeId(),
                    colorArgb = latestColor,
                    widthFraction = latestWidth,
                )
                val started = builder.begin(
                    down.position.x.toDouble() / size.width,
                    down.position.y.toDouble() / size.height,
                )
                if (!started) return@awaitEachGesture
                latestActive(true)
                liveStroke = builder.build()
                var discarded = false
                try {
                    pointerLoop@ while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            // 第二根手指落下：这是缩放/平移，不是书写，作废半截笔画。
                            discarded = true
                            break@pointerLoop
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break@pointerLoop
                        if (!change.pressed) {
                            change.consume()
                            break@pointerLoop
                        }
                        change.consume()
                        val moved = builder.append(
                            change.position.x.toDouble() / size.width,
                            change.position.y.toDouble() / size.height,
                        )
                        if (moved) liveStroke = builder.build()
                    }
                } finally {
                    liveStroke = null
                    latestActive(false)
                }
                if (!discarded) builder.build()?.let(latestOnStroke)
            }
        }
    }

    Canvas(modifier.then(inputModifier)) {
        val strokes = latestDocument.strokesOnPage(pageIndex)
        for (stroke in strokes) {
            drawOriginalInkStroke(stroke, size.width, size.height, darkPaper)
        }
        liveStroke?.let { drawOriginalInkStroke(it, size.width, size.height, darkPaper) }
    }
}

/** 一条归一化笔迹→当前页面框内的显示路径；颜色只在绘制时按深色纸面提亮，不写回。 */
private fun DrawScope.drawOriginalInkStroke(
    stroke: OriginalInkStroke,
    pageWidthPx: Float,
    pageHeightPx: Float,
    darkPaper: Boolean,
) {
    if (stroke.points.isEmpty() || pageWidthPx <= 0f || pageHeightPx <= 0f) return
    val color = annotationInkOnPaper(stroke.colorArgb, darkPaper)
    val width = max(1f, (stroke.widthFraction * min(pageWidthPx, pageHeightPx)).toFloat())
    if (stroke.points.size == 1) {
        val p = stroke.points[0]
        drawCircle(
            color = color,
            radius = width * 0.5f,
            center = Offset((p.x * pageWidthPx).toFloat(), (p.y * pageHeightPx).toFloat()),
        )
        return
    }
    val path = Path()
    for ((index, p) in stroke.points.withIndex()) {
        val x = (p.x * pageWidthPx).toFloat()
        val y = (p.y * pageHeightPx).toFloat()
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = width,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}
