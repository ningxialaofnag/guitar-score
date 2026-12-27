package com.guitarscore.app.annotation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import com.guitarscore.app.annotationInkOnPaper
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import com.guitarscore.ui.render.ComposeRenderTarget
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.ScoreRenderer
import com.guitarscore.ui.render.rememberMusicFont

/**
 * 带手写笔批注覆盖层的谱页（T-0403）。
 *
 * 结构（契约 Renderer.md §4 / 方案 9.3「批注必须走原生覆盖层，不进渲染容器」）：
 *
 * ```
 * Box（同一块画布区域）
 * ├─ Canvas ① 谱面：ScoreRenderer.draw(page.systems, xform)   ← 渲染容器
 * └─ Canvas ② 批注覆盖层：读 renderer.currentTransform() 画墨迹 ← 原生覆盖层，独立于 ①
 * ```
 *
 * 关键约束在这里落地：
 * - **不自己推算变换**：② 每次绘制、每个指针事件都调用 `renderer.currentTransform()`
 *   （即 ① 最近一次 draw 用的是哪个 `Transform`）；② 只用它。`ScorePageView` 没有
 *   把 renderer 暴露出来，而 A4 的写权不含 `:ui`，所以在 A4 外壳里直接组合
 *   `ScoreRenderer`（公开 API）+ 覆盖层；没有第二套坐标计算。
 * - **不存屏幕坐标**：指针设备坐标经 `Transform` 逆变换回逻辑坐标，再锚定到当前
 *   排版里的最近字形；[AnnotationStroke] 只保存「锚点标识 + 相对偏移」。
 * - **每帧重锚**：覆盖层绘制时用当前排版重新解析锚点，缩放/滚动/翻页后自动跟着
 *   字形走；解析不到就跳过（不按旧坐标糊上去）。
 * - **输入不滚动页面**：批注模式下覆盖层消费指针事件（down/move/up），父级
 *   `verticalScroll` 收不到拖动，笔迹不会变成翻页。
 * - **R61 单笔橡皮**：`eraserEnabled` 时只响应点按；把设备坐标逆变换回当前逻辑点，
 *   在当前排版里找最近一笔并回调其 id。点空白不删，不在覆盖层里保存另一套坐标。
 */
@Composable
fun AnnotatedPageView(
    layout: LayoutResult,
    pageIndex: Int,
    strokes: List<AnnotationStroke>,
    penEnabled: Boolean,
    modifier: Modifier = Modifier,
    background: Color = Color(rules.paper),
    rules: RenderRules = RenderRules.PRINT,
    syncBridge: AnnotationSyncBridge? = null,
    penColorArgb: Long = AnnotationStroke.DEFAULT_INK,
    penWidthLogical: Double = AnnotationStroke.DEFAULT_WIDTH,
    onStrokeCommitted: (AnnotationStroke) -> Unit = {},
    eraserEnabled: Boolean = false,
    onStrokeErased: (Long) -> Unit = {},
) {
    val font = rememberMusicFont()
    val renderer = remember(rules, font) { ScoreRenderer(rules, font) }
    val page = layout.pages.getOrNull(pageIndex)
    val darkPaper = background.luminance() < 0.5f
    // pointerInput 协程的生命周期跨越多次重组，回调与笔画列表必须读最新值，
    // 否则连续两笔会拿到同一个 nextStrokeId（旧闭包里的 strokes 少一笔）。
    val latestStrokes by rememberUpdatedState(strokes)
    val latestOnCommit by rememberUpdatedState(onStrokeCommitted)
    val latestOnErase by rememberUpdatedState(onStrokeErased)
    val latestPenColor by rememberUpdatedState(penColorArgb)
    val latestPenWidth by rememberUpdatedState(penWidthLogical)

    // 半截笔画（正在写的那一笔）。每次移动更新，触发覆盖层重绘。
    var liveStroke by remember(pageIndex) { mutableStateOf<AnnotationStroke?>(null) }
    // 视口↔覆盖层同步事件驱动的重绘计数；同时用于作废进行中的笔画。
    var syncTick by remember { mutableLongStateOf(0L) }
    var cancelGeneration by remember { mutableLongStateOf(0L) }

    DisposableEffect(syncBridge, pageIndex, penEnabled) {
        syncBridge?.setOverlayListener { event ->
            when (event) {
                AnnotationSyncEvent.PAGE_TURN,
                AnnotationSyncEvent.MODE_SWITCH,
                -> {
                    // 翻页/切模式：丢掉半截笔画，不把它算到新页上。
                    liveStroke = null
                    cancelGeneration += 1
                }
                AnnotationSyncEvent.ZOOM,
                AnnotationSyncEvent.SCROLL,
                -> syncTick += 1
            }
        }
        onDispose { syncBridge?.setOverlayListener(null) }
    }

    Box(modifier) {
    // ── Canvas ①：谱面（渲染容器）。xform 由本组件作为视口层给出。 ──
    Canvas(Modifier.matchParentSize().background(background)) {
        if (page == null) return@Canvas
        val vp = layout.viewport
        if (vp.width_px <= 0.0) return@Canvas
        val fit = size.width / vp.width_px
        val xform = Transform(scale_x = fit, scale_y = fit, translate_x = 0.0, translate_y = 0.0)
        val target = ComposeRenderTarget(this, font)
        renderer.withTarget(target) {
            for (system in page.systems) renderer.draw(system, xform)
        }
    }

    // ── Canvas ②：批注覆盖层（独立于渲染容器）。 ──
    val overlayModifier = when {
        eraserEnabled -> Modifier
            .matchParentSize()
            .pointerInput(pageIndex, layout) {
                detectTapGestures { position ->
                    val logical = AnnotationCoordinates.toLogical(
                        xform = renderer.currentTransform(),
                        deviceX = position.x.toDouble(),
                        deviceY = position.y.toDouble(),
                    )
                    AnnotationEditing.strokeNear(layout, latestStrokes, pageIndex, logical)
                        ?.let { latestOnErase(it.id) }
                }
            }
        penEnabled -> Modifier
            .matchParentSize()
            .pointerInput(pageIndex, layout) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val builder = AnnotationStrokeBuilder(
                        layout = layout,
                        pageIndex = pageIndex,
                        strokeId = nextStrokeId(latestStrokes),
                        colorArgb = latestPenColor,
                        widthLogical = latestPenWidth,
                    )
                    var generationAtStart = 0L
                    // 拿到当前代次：若事件发生时恰好翻页/切模式，直接丢弃。
                    generationAtStart = cancelGeneration
                    val started = builder.begin(
                        down.position.x.toDouble(),
                        down.position.y.toDouble(),
                        renderer.currentTransform(),
                    )
                    if (!started) return@awaitEachGesture
                    // 覆盖层 → 视口层：落笔/抬笔时通知「交互模式变化」，
                    // 视口层据此暂停翻页按钮（避免另一只手的掌缘误触）。
                    syncBridge?.notifyFromOverlay(AnnotationSyncEvent.MODE_SWITCH)
                    liveStroke = builder.build()
                    var discarded = false
                    pointerLoop@ while (true) {
                        val event = awaitPointerEvent()
                        // 第二根手指落下：这是缩放/平移手势，不是批注；作废半截笔画。
                        if (event.changes.count { it.pressed } >= 2) {
                            discarded = true
                            break@pointerLoop
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break@pointerLoop
                        if (cancelGeneration != generationAtStart) {
                            discarded = true
                            break@pointerLoop
                        }
                        if (!change.pressed) {
                            change.consume()
                            break@pointerLoop
                        }
                        change.consume()
                        val moved = builder.append(
                            change.position.x.toDouble(),
                            change.position.y.toDouble(),
                            renderer.currentTransform(),
                        )
                        if (moved) liveStroke = builder.build()
                    }
                    syncBridge?.notifyFromOverlay(AnnotationSyncEvent.MODE_SWITCH)
                    liveStroke = null
                    if (!discarded) {
                        builder.build()?.let(latestOnCommit)
                    }
                    builder.cancel()
                }
            }
        else -> Modifier.matchParentSize()
    }

    Canvas(overlayModifier) {
        // 读一次状态，确保同步事件会触发这次绘制。
        syncTick
        if (page == null) return@Canvas
        // 变换只从渲染层回传处取：不按屏幕宽高、DPR 或逻辑尺寸自行推算。
        val xform = renderer.currentTransform()
        drawStrokes(strokes, pageIndex, layout, xform, darkPaper)
        liveStroke?.let { active ->
            drawStroke(active, layout, pageIndex, xform, darkPaper)
        }
    }
    }
}

/**
 * 正在写的这一笔用「同一条」锚点，但覆盖层里笔画已经带着锚点与偏移，直接解析即可。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStrokes(
    strokes: List<AnnotationStroke>,
    pageIndex: Int,
    layout: LayoutResult,
    xform: Transform,
    darkPaper: Boolean,
) {
    for (stroke in strokes) {
        if (stroke.anchor.pageIndex != pageIndex) continue
        drawStroke(stroke, layout, pageIndex, xform, darkPaper)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStroke(
    stroke: AnnotationStroke,
    layout: LayoutResult,
    pageIndex: Int,
    xform: Transform,
    darkPaper: Boolean,
) {
    if (stroke.anchor.pageIndex != pageIndex) return
    val glyph = AnnotationAnchors.resolve(layout, stroke.anchor) ?: return
    if (stroke.points.isEmpty()) return
    val path = Path()
    for ((index, offset) in stroke.points.withIndex()) {
        // 逻辑坐标 = 当前帧锚点字形原点 + 相对偏移；再经渲染层回传的 Transform 到设备。
        val logicalX = glyph.x + offset.dx
        val logicalY = glyph.y + offset.dy
        val deviceX = (logicalX * xform.scale_x + xform.translate_x).toFloat()
        val deviceY = (logicalY * xform.scale_y + xform.translate_y).toFloat()
        if (index == 0) path.moveTo(deviceX, deviceY) else path.lineTo(deviceX, deviceY)
    }
    val width = (stroke.widthLogical * xform.scale_x).toFloat().coerceAtLeast(1f)
    // 批注是用户数据：只换显示墨色，不把提亮后的值写回 .msa。
    val color = annotationInkOnPaper(stroke.colorArgb, darkPaper)
    if (stroke.points.size == 1) {
        val offset = stroke.points[0]
        drawCircle(
            color = color,
            radius = width * 0.5f,
            center = Offset(
                ((glyph.x + offset.dx) * xform.scale_x + xform.translate_x).toFloat(),
                ((glyph.y + offset.dy) * xform.scale_y + xform.translate_y).toFloat(),
            ),
        )
        return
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

/** 下一笔的 id：最大 id + 1（文档为空从 1 起）。 */
private fun nextStrokeId(strokes: List<AnnotationStroke>): Long =
    (strokes.maxOfOrNull { it.id } ?: 0L) + 1L
