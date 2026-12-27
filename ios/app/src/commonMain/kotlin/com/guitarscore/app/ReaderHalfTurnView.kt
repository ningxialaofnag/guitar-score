package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.guitarscore.app.annotation.AnnotatedPageView
import com.guitarscore.app.annotation.AnnotationStroke
import kotlin.math.roundToInt

/**
 * R32：半页翻页的阅读视图（对照 forScore Half-Page Turns）。
 *
 * 只在纯读谱、停播的整页适配下出现。整页按「能完整放下」的比例缩放后切成两半：
 * 上半屏取第 n 页的下半部，下半屏取第 n+1 页的上半部，中间一根强调色分隔线。
 * R33：分隔线可上下拖，松手后按当前页记住位置；靠近任一页的谱行间空白会吸附。
 * 这里的 [zoom] 由宿主传入「整页适配」的倍率，不复用用户当前的按宽/自定义缩放，
 * 否则下半页会被裁掉。它只画谱面与已有批注；不改指法、光标或落盘数据。
 */
@Composable
internal fun ReaderHalfTurnSpread(
    document: ScoreDocument,
    pageIndex: Int,
    zoom: Float,
    annotationStrokes: List<AnnotationStroke>,
    showTabRhythm: Boolean,
    onTapZone: ((ReaderTapZone) -> Unit)?,
    onLongPress: (() -> Unit)?,
    onSwipe: ((ReaderTapZone) -> Unit)?,
    split: Float = HALF_TURN_DEFAULT_SPLIT,
    onSplitChange: (Float) -> Unit = {},
) {
    val pageCount = document.pageCount
    if (pageCount < 2) return
    val safeIndex = pageIndex.coerceIn(0, pageCount - 1)
    val nextIndex = (safeIndex + 1).coerceAtMost(pageCount - 1)
    val pageAspect = (document.layout.viewport.width_px / document.layout.viewport.height_px).toFloat()
    if (pageAspect <= 0f || !pageAspect.isFinite()) return
    val rules = scoreRulesFor(AppColors.dark, showTabRhythm)
    val paper = Color(rules.paper)
    val density = LocalDensity.current

    val latestOnTapZone by rememberUpdatedState(onTapZone)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val latestOnSplitChange by rememberUpdatedState(onSplitChange)
    val latestSplit by rememberUpdatedState(readerHalfTurnSplit(split))

    // 吸附目标同时看当前页与下一页：当前页的空白按其下半段的镜像位置（1−g）换算。
    val snapTargets = remember(document, safeIndex) {
        val pageHeight = document.layout.viewport.height_px
        fun gaps(index: Int): List<Float> {
            val systems = document.layout.pages.getOrNull(index)?.systems ?: return emptyList()
            return readerHalfTurnGapTargets(systems.map { it.y_top to it.y_bottom }, pageHeight)
        }
        readerHalfTurnSnapTargets(gaps(safeIndex), gaps(nextIndex))
    }
    val latestSnapTargets by rememberUpdatedState(snapTargets)
    var draggingSplit by remember(safeIndex) { mutableStateOf(false) }
    var previewSplit by remember(safeIndex) { mutableStateOf(readerHalfTurnSplit(split)) }

    // 拖分隔线时手机会移动；一旦子控件消费了拖动，外层横向轻扫就不能再把它误判成翻页。
    val latestOnSwipeState by rememberUpdatedState(onSwipe)

    val tapDetector = if (onTapZone != null || onLongPress != null) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onLongPress = { latestOnLongPress?.invoke() },
                onTap = { position ->
                    latestOnTapZone?.invoke(readerTapZone(position.x, size.width.toFloat()))
                },
            )
        }
    } else {
        Modifier
    }

    // 没有缩放与滚动的谱面仍保留横向轻扫翻一步；多指触摸吞掉，不能在半页模式里
    // 误把双指缩放手势当成两次翻页。
    val swipeDetector = if (onSwipe != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var multiTouch = false
                var childConsumed = false
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) childConsumed = true
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size >= 2) {
                        multiTouch = true
                        event.changes.forEach { change -> if (change.pressed) change.consume() }
                    } else if (pressed.isEmpty()) {
                        if (!multiTouch && !childConsumed) {
                            val up = event.changes.firstOrNull()?.position ?: down.position
                            readerSwipeZone(
                                dx = up.x - down.position.x,
                                dy = up.y - down.position.y,
                                width = size.width.toFloat(),
                            )?.let { latestOnSwipeState?.invoke(it) }
                        }
                        break
                    } else if (multiTouch) {
                        event.changes.forEach { change -> if (change.pressed) change.consume() }
                    } else if (!childConsumed) {
                        // 手指一旦移动超过触摸阈值就由本手势消费，让同一层上的
                        // detectTapGestures 立即取消等待：慢一点的横滑不能被误当成
                        // 长按（会进批注）或松手后补一次轻点（会多翻一页）。
                        val change = pressed.first()
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (kotlin.math.hypot(dx.toDouble(), dy.toDouble()) >
                            viewConfiguration.touchSlop
                        ) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(swipeDetector)
            .then(tapDetector),
    ) {
        val pageWidth = maxWidth * zoom
        val pageHeight = pageWidth / pageAspect
        val topOffset = (maxHeight - pageHeight) / 2
        val splitNow = if (draggingSplit) previewSplit else readerHalfTurnSplit(split)
        val boundaryDp = topOffset + pageHeight * splitNow
        val pageTopPx = with(density) { topOffset.toPx() }
        val pageHeightPx = with(density) { pageHeight.toPx() }
        val boundaryPx = pageTopPx + pageHeightPx * splitNow
        val latestPageHeightPx by rememberUpdatedState(pageHeightPx)
        // 整页保持「能完整放下」的大小并居中。不能用 requiredSize 把高于半屏的整页
        // 塞进半屏 Box：Compose 在约束不足时会让子布局居中，等于又偷偷上移 1/4 页
        // （曾实测成「下半页的下半截」）。这里在整屏坐标里放置整页，只在 draw 层
        // 用 clipRect 裁出目标半页，位置完全由整数坐标决定，不依赖子布局的居中策略。
        val pageWidthDp = pageWidth
        val pageHeightDp = pageHeight
        val pageTopDp = topOffset
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(
                        top = pageTopPx,
                        bottom = boundaryPx,
                    ) { this@drawWithContent.drawContent() }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = pageTopDp - pageHeightDp * (1f - splitNow))
                    .width(pageWidthDp)
                    .height(pageHeightDp),
            ) {
                AnnotatedPageView(
                    layout = document.layout,
                    pageIndex = safeIndex,
                    strokes = annotationStrokes,
                    penEnabled = false,
                    background = paper,
                    rules = rules,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(
                        top = boundaryPx,
                        bottom = pageTopPx + pageHeightPx,
                    ) { this@drawWithContent.drawContent() }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = pageTopDp + pageHeightDp * splitNow)
                    .width(pageWidthDp)
                    .height(pageHeightDp),
            ) {
                AnnotatedPageView(
                    layout = document.layout,
                    pageIndex = nextIndex,
                    strokes = annotationStrokes,
                    penEnabled = false,
                    background = paper,
                    rules = rules,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
        // R33：整条 44dp 高的透明带都可拖，视觉仍是细线加居中「三横线」把手。
        // 拖动时只改本地的 previewSplit；松手才回调宿主落盘，避免每个 move 都写偏好。
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = boundaryDp - 22.dp)
                .width(pageWidth)
                .height(44.dp)
                .semantics {
                    contentDescription = "半页翻页分隔线，第 ${safeIndex + 1} 页，" +
                        "${(splitNow * 100).roundToInt()}%，可上下拖动"
                }
                .pointerInput(safeIndex) {
                    var startSplit = HALF_TURN_DEFAULT_SPLIT
                    var dragTotal = 0f
                    detectDragGestures(
                        onDragStart = {
                            startSplit = latestSplit
                            dragTotal = 0f
                            previewSplit = startSplit
                            draggingSplit = true
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragTotal += dragAmount.y
                            val raw = startSplit + dragTotal / latestPageHeightPx
                            val threshold = 18.dp.toPx() / latestPageHeightPx
                            previewSplit = readerHalfTurnSnapSplit(raw, latestSnapTargets, threshold)
                        },
                        onDragEnd = {
                            draggingSplit = false
                            latestOnSplitChange(previewSplit)
                        },
                        onDragCancel = {
                            draggingSplit = false
                            previewSplit = latestSplit
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(pageWidth)
                    .height(2.dp)
                    .background(ACCENT),
            )
            Column(
                modifier = Modifier
                    .size(width = 70.dp, height = 36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CARD)
                    .border(1.dp, ACCENT.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                repeat(3) { index ->
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .height(2.dp)
                            .background(ACCENT),
                    )
                    if (index < 2) Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
