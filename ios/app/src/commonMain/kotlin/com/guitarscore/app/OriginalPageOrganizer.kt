package com.guitarscore.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * R86：保存过的 PDF 原谱也能整理页面——排序、单页转正、移除误扫页，再生成
 * 更新后的原谱。缩略图仍来自同一份原文件；只有点「保存修改」才改写。
 */
@Composable
internal fun OriginalPageOrganizerScreen(
    entry: OriginalEntry,
    bytes: ByteArray,
    sourcePageCount: Int = entry.pageCount,
    busy: Boolean,
    addingPages: Boolean = false,
    onAddPages: (() -> Unit)? = null,
    error: String?,
    onCancel: () -> Unit,
    onSave: (List<OriginalPagePlacement>) -> Unit,
) {
    var pages by remember(entry.id) {
        mutableStateOf(initialOriginalPagePlacements(entry.pageCount))
    }
    var knownSourceCount by remember(entry.id) { mutableStateOf(entry.pageCount) }
    var removed by remember(entry.id) { mutableStateOf<RemovedOriginalPage?>(null) }
    // R87：App 把新照片合并进工作 PDF 后会提高 sourcePageCount；在这里把新的来源页
    // 接到草稿末尾。已经排好的顺序、转向和「撤销移除」之外的旧状态一概不动。
    LaunchedEffect(sourcePageCount) {
        if (sourcePageCount > knownSourceCount) {
            val appended = appendOriginalPhotoPages(pages, knownSourceCount, sourcePageCount - knownSourceCount)
            if (appended.addedCount > 0 && appended.error == null) {
                pages = appended.pages
                removed = null
            }
        }
        if (sourcePageCount >= knownSourceCount) knownSourceCount = sourcePageCount
    }
    val blocked = busy || addingPages
    val dirty = originalPageEditsChanged(entry.pageCount, pages, sourcePageCount)
    val remaining = remainingOriginalPhotoSlots(sourcePageCount)
    PlatformBackHandler(enabled = !blocked) { onCancel() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "整理原谱页面",
                style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (onAddPages != null) {
                ReviewActionButton(
                    label = if (addingPages) "正在加入新页…" else "从相册补页…",
                    enabled = remaining > 0 && !blocked,
                    description = if (addingPages) "正在加入新页" else "从相册补页",
                    onClick = onAddPages,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "用「前移」「后移」调整整份原谱的页序，倒着的用「左转」「右转」转正，误扫的页可以移除（移除后可撤销）。漏拍的原谱页可以点「从相册补页…」接到末尾，再用「前移」「后移」放到想要的位置；新照片同样会裁掉纸外背景。保存后，书签、阅读位置和已生成的指法谱链接会跟着各自的页面走。",
            style = TextStyle(fontSize = 14.sp, color = MUTED, lineHeight = 20.sp),
        )
        if (onAddPages != null && remaining == 0) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "这份原谱已经有 $sourcePageCount 页，达到补页上限；可以先移除误扫页再整理，或另存一份原谱。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
        }
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = error,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ERROR),
            )
        }
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(
                items = pages,
                key = { _, page -> page.sourceIndex },
            ) { index, page ->
                OriginalPageOrganizerCard(
                    index = index,
                    page = page,
                    count = pages.size,
                    entry = entry,
                    bytes = bytes,
                    busy = blocked,
                    onMove = { from, to ->
                        pages = moveScanPage(pages, from, to)
                    },
                    onRotate = { at, steps ->
                        pages = rotateOriginalPage(pages, at, steps)
                    },
                    onRemove = { at ->
                        if (at in pages.indices && pages.size > 1) {
                            removed = RemovedOriginalPage(at, pages[at])
                            pages = removeScanPage(pages, at)
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = when {
                    addingPages -> "正在加入新页…"
                    busy -> "正在保存页面修改…"
                    else -> "将按以上 ${pages.size} 页顺序更新原谱"
                },
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.weight(1f))
            ReviewActionButton(
                label = "撤销移除",
                enabled = removed != null && !blocked,
                description = "撤销刚才的移除",
                onClick = {
                    removed?.let {
                        pages = restoreOriginalPage(pages, it)
                        removed = null
                    }
                },
            )
            Spacer(Modifier.size(8.dp))
            ReviewActionButton(
                label = "取消",
                enabled = !blocked,
                description = "取消整理页面",
                onClick = onCancel,
            )
            Spacer(Modifier.size(10.dp))
            ReviewActionButton(
                label = "保存修改",
                primary = true,
                enabled = dirty && !blocked,
                description = "保存整理后的原谱",
                onClick = { onSave(pages) },
            )
        }
    }
}

@Composable
private fun OriginalPageOrganizerCard(
    index: Int,
    page: OriginalPagePlacement,
    count: Int,
    entry: OriginalEntry,
    bytes: ByteArray,
    busy: Boolean,
    onMove: (from: Int, to: Int) -> Unit,
    onRotate: (index: Int, clockwiseSteps: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val quarterTurns = normalizedScanQuarterTurns(page.quarterTurns)
    val rotationLabel = scanPageRotationLabel(quarterTurns)
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = entry.id,
        key2 = page.sourceIndex,
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                renderOriginalPageForDisplay(bytes, entry.name, page.sourceIndex, 768).bitmap
            }.getOrNull()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CARD)
            .border(1.dp, DIVIDER, shape)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "第 ${index + 1} 页",
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = INK),
            )
            if (rotationLabel != null) {
                Spacer(Modifier.size(8.dp))
                BasicText(
                    text = rotationLabel,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ACCENT),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SOFT_BG),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image != null) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    val imageAspect = image.width.toFloat() / image.height.coerceAtLeast(1).toFloat()
                    val boxWidth = maxWidth.value.coerceAtLeast(1f)
                    val boxHeight = maxHeight.value.coerceAtLeast(1f)
                    val fitWidth = minOf(boxWidth, boxHeight * imageAspect)
                    val fitHeight = fitWidth / imageAspect
                    val turned = quarterTurns % 2 != 0
                    val turnedWidth = if (turned) fitHeight else fitWidth
                    val turnedHeight = if (turned) fitWidth else fitHeight
                    val fitScale = minOf(1f, boxWidth / turnedWidth, boxHeight / turnedHeight)
                    Image(
                        bitmap = image,
                        contentDescription = "第 ${index + 1} 页预览" +
                            (rotationLabel?.let { "，$it" } ?: ""),
                        modifier = Modifier
                            .size(fitWidth.dp, fitHeight.dp)
                            .graphicsLayer {
                                rotationZ = quarterTurns * 90f
                                scaleX = fitScale
                                scaleY = fitScale
                            },
                        contentScale = ContentScale.Fit,
                    )
                }
            } else {
                BasicText(
                    text = "正在显示预览…",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReviewActionButton(
                label = "左转",
                enabled = !busy,
                description = "第 ${index + 1} 页，向左转",
                modifier = Modifier.weight(1f),
                onClick = { onRotate(index, -1) },
            )
            ReviewActionButton(
                label = "右转",
                enabled = !busy,
                description = "第 ${index + 1} 页，向右转",
                modifier = Modifier.weight(1f),
                onClick = { onRotate(index, 1) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReviewActionButton(
                label = "前移",
                enabled = index > 0 && !busy,
                description = "第 ${index + 1} 页，前移",
                modifier = Modifier.weight(1f),
                onClick = { onMove(index, index - 1) },
            )
            ReviewActionButton(
                label = "后移",
                enabled = index < count - 1 && !busy,
                description = "第 ${index + 1} 页，后移",
                modifier = Modifier.weight(1f),
                onClick = { onMove(index, index + 1) },
            )
            ReviewActionButton(
                label = "移除",
                enabled = count > 1 && !busy,
                description = "第 ${index + 1} 页，移除",
                dangerous = true,
                modifier = Modifier.weight(1f),
                onClick = { onRemove(index) },
            )
        }
    }
}
