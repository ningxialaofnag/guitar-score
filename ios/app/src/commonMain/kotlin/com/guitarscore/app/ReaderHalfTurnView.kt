package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.guitarscore.app.annotation.AnnotatedPageView
import com.guitarscore.app.annotation.AnnotationStroke

/**
 * R32：半页翻页的阅读视图（对照 forScore Half-Page Turns）。
 *
 * 只在纯读谱、停播的整页适配下出现。整页按「能完整放下」的比例缩放后切成两半：
 * 上半屏取第 n 页的下半部，下半屏取第 n+1 页的上半部，中间一根强调色分隔线。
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
    val latestOnSwipe by rememberUpdatedState(onSwipe)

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
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size >= 2) {
                        multiTouch = true
                        event.changes.forEach { change -> if (change.pressed) change.consume() }
                    } else if (pressed.isEmpty()) {
                        if (!multiTouch) {
                            val up = event.changes.firstOrNull()?.position ?: down.position
                            readerSwipeZone(
                                dx = up.x - down.position.x,
                                dy = up.y - down.position.y,
                                width = size.width.toFloat(),
                            )?.let { latestOnSwipe?.invoke(it) }
                        }
                        break
                    } else if (multiTouch) {
                        event.changes.forEach { change -> if (change.pressed) change.consume() }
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
        val pageHalf = pageHeight / 2
        val halfHeightPx = with(density) { pageHalf.toPx() }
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
                        top = (size.height - pageHeightDp.toPx()) / 2f,
                        bottom = (size.height - pageHeightDp.toPx()) / 2f + halfHeightPx,
                    ) { this@drawWithContent.drawContent() }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = pageTopDp - pageHalf)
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
                    val top = (size.height - pageHeightDp.toPx()) / 2f
                    clipRect(
                        top = top + halfHeightPx,
                        bottom = top + pageHeightDp.toPx(),
                    ) { this@drawWithContent.drawContent() }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = pageTopDp + pageHalf)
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
        // 固定对半分；不是可拖的把手。forScore 可拖分隔并逐页记忆，本轮明确不做。
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(pageWidth)
                .height(2.dp)
                .background(ACCENT),
        )
    }
}
