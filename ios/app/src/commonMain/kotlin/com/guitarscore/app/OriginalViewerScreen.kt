package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 原乐谱只读查看器（整改 E）：PDF 按当前显示宽度从矢量源重栅格（与识别链的
 * 2400 px 固定栅格分开），图片按原像素解码；只做显示与翻页/跳页/缩放，不写回原文件。
 */
@Composable
internal fun OriginalViewerScreen(
    entry: OriginalEntry,
    bytes: ByteArray,
    initialPage: Int,
    linkedScoreTitles: Map<String, String>,
    onPageChange: (Int) -> Unit,
    onOpenScore: (String) -> Unit,
    onRecognizeThisPage: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val lastPage = (entry.pageCount - 1).coerceAtLeast(0)
    var page by remember(entry.id) { mutableStateOf(initialPage.coerceIn(0, lastPage)) }
    var zoom by remember(entry.id) { mutableStateOf(1f) }
    var exportMessage by remember(entry.id) { mutableStateOf<String?>(null) }
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    LaunchedEffect(entry.id, page) {
        zoom = 1f
        hScroll.scrollTo(0)
        vScroll.scrollTo(0)
    }

    fun goPage(target: Int) {
        val safe = target.coerceIn(0, lastPage)
        if (safe != page) {
            page = safe
            onPageChange(safe)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ViewerPill("‹ 乐谱") { onBack() }
            Column(Modifier.width(320.dp)) {
                BasicText(
                    text = entry.name,
                    style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = INK),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = "${entry.kind} · ${entry.pageCount} 页 · 只读",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    maxLines = 1,
                )
            }
            // P2-9：当前页有自己的指法谱时优先打开它；否则回退到本原谱首个链接，
            // 并在按钮上写清是哪一页，避免多页 PDF 的链接看起来指错页。
            val pageScoreId = entry.linkedScoreForPage(page)
            val openScoreId = pageScoreId ?: entry.linkedScoreId
            val openPage = pageScoreId?.let { page } ?: entry.linkedScorePage
            val openScoreTitle = openScoreId?.let { linkedScoreTitles[it] }
            if (openScoreId != null && openScoreTitle != null && openPage != null) {
                ViewerPill("打开指法谱 · 第 ${openPage + 1} 页 · $openScoreTitle") {
                    onOpenScore(openScoreId)
                }
            }
            ViewerPill(if (entry.linkedScoreForPage(page) == null) "识别此页" else "重新识别此页") {
                onRecognizeThisPage(page)
            }
            ViewerPill("导出原谱") {
                exportMusicXmlFile(entry.name, bytes) { result ->
                    exportMessage = when (result) {
                        ScoreExportResult.SAVED -> "已导出：${entry.name}"
                        ScoreExportResult.CANCELLED -> null
                        ScoreExportResult.FAILED -> "导出失败，请重试"
                    }
                }
            }
        }
        if (exportMessage != null) {
            BasicText(
                text = exportMessage!!,
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (entry.pageCount > 1) {
            Spacer(Modifier.height(8.dp))
            // P2-10：大 PDF 的页码条按需组合，避免一次为 300+ 页生成全部 chip。
            LazyRow(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    ViewerPill("上一页", enabled = page > 0) { goPage(page - 1) }
                }
                items(entry.pageCount) { p ->
                    ViewerPill(
                        text = (p + 1).toString(),
                        active = p == page,
                    ) { goPage(p) }
                }
                item {
                    ViewerPill("下一页", enabled = page < lastPage) { goPage(page + 1) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(CARD),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
                val density = LocalDensity.current
                val viewportW = with(density) { maxWidth.toPx() }
                val viewportH = with(density) { maxHeight.toPx() }
                val targetWidth = originalPageRenderWidth(viewportW, zoom)
                // 换页/换谱重建这两项，旧页不会短暂显示在新页上。
                var displayed by remember(entry.id, page) { mutableStateOf<DisplayPageImage?>(null) }
                var error by remember(entry.id, page) { mutableStateOf<String?>(null) }
                LaunchedEffect(entry.id, page, targetWidth) {
                    if (!originalPageNeedsRerender(displayed?.width, targetWidth)) return@LaunchedEffect
                    // 连续点 + / − 时只渲染最后一次落档的宽度。
                    delay(120)
                    error = null
                    val result = withContext(Dispatchers.Default) {
                        runCatching {
                            renderOriginalPageForDisplay(bytes, entry.name, page, targetWidth)
                        }
                    }
                    result.onSuccess { displayed = it }
                        .onFailure { error = it.message ?: it::class.simpleName ?: "渲染失败" }
                }
                when {
                    displayed == null && error != null -> BasicText(
                        text = "原乐谱页面渲染失败：$error",
                        style = TextStyle(fontSize = 15.sp, color = Color(0xFFB3261E)),
                        modifier = Modifier.align(Alignment.Center),
                    )
                    displayed == null -> BasicText(
                        text = "正在渲染第 ${page + 1} 页…",
                        style = TextStyle(fontSize = 15.sp, color = MUTED),
                        modifier = Modifier.align(Alignment.Center),
                    )
                    else -> {
                        val image = displayed!!
                        val fit = if (image.width > 0 && image.height > 0) {
                            min(viewportW / image.width, viewportH / image.height)
                        } else {
                            1f
                        }
                        val scale = fit * zoom
                        val widthPx = (image.width * scale).roundToInt().coerceAtLeast(1)
                        val heightPx = (image.height * scale).roundToInt().coerceAtLeast(1)
                        val insetX = ((viewportW - widthPx) / 2f).coerceAtLeast(0f)
                        val insetY = ((viewportH - heightPx) / 2f).coerceAtLeast(0f)
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll)
                                .horizontalScroll(hScroll),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(
                                        start = with(density) { insetX.toDp() },
                                        top = with(density) { insetY.toDp() },
                                    )
                                    .width(with(density) { widthPx.toDp() })
                                    .height(with(density) { heightPx.toDp() }),
                            ) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawImage(
                                        image = image.bitmap,
                                        dstOffset = IntOffset(0, 0),
                                        dstSize = IntSize(
                                            size.width.roundToInt().coerceAtLeast(1),
                                            size.height.roundToInt().coerceAtLeast(1),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(
                text = "第 ${page + 1} / ${entry.pageCount} 页",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            if (entry.pageCount > 1) {
                ViewerPill("上一页", enabled = page > 0) { goPage(page - 1) }
                ViewerPill("下一页", enabled = page < lastPage) { goPage(page + 1) }
            }
            Spacer(Modifier.weight(1f))
            ViewerPill("适应") { zoom = 1f }
            ViewerPill("−", enabled = zoom > 0.5f) { zoom = (zoom / 1.25f).coerceAtLeast(0.5f) }
            BasicText(
                text = "${(zoom * 100f).roundToInt()}%",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            ViewerPill("＋", enabled = zoom < 4f) { zoom = (zoom * 1.25f).coerceAtMost(4f) }
        }
        BasicText(
            text = "原乐谱只读；翻页/缩放不改原文件。PDF 按显示宽度从矢量重栅格" +
                "（最高 ${ORIGINAL_DISPLAY_MAX_RENDER_WIDTH} px 宽）；图片按原像素显示。",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ViewerPill(
    text: String,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> DISABLED_BG
                    active -> ACCENT
                    else -> DISABLED_BG
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !enabled -> DISABLED_FG
                active -> Color.White
                else -> ACCENT
            },
        ),
        maxLines = 1,
    )
}
