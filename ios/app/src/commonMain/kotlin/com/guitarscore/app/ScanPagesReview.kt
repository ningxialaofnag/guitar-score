package com.guitarscore.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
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
 * R83：相册多选后的页序确认只改「将要保存的照片列表」，不会碰原谱库。
 * 越界或原地移动返回原列表，避免一次无意的按钮点击改变相机/相册选中的照片。
 */
internal fun <T> moveScanPage(
    pages: List<T>,
    fromIndex: Int,
    toIndex: Int,
): List<T> {
    if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) {
        return pages
    }
    val reordered = pages.toMutableList()
    val moved = reordered.removeAt(fromIndex)
    reordered.add(toIndex, moved)
    return reordered
}

/**
 * 移除预览里拍坏的一页。最后一页不允许在预览里删掉：至少保留一张才能保存；
 * 想全部重选应直接取消回曲库，再走「扫描原谱」。
 */
internal fun <T> removeScanPage(pages: List<T>, index: Int): List<T> {
    if (index !in pages.indices || pages.size <= 1) return pages
    return pages.filterIndexed { position, _ -> position != index }
}

/**
 * R84：还没保存的一张扫描照片，以及它在确认页里的转向。
 *
 * [quarterTurns] 是顺时针的 90° 次数，只取 0..3：1 = 右转 90°，2 = 180°，3 = 左转 90°。
 * 转向只影响这一张的最终 PDF，不改相册原照片，也不改已归档的原谱。
 */
internal data class ScanPageDraft(
    val bytes: ByteArray,
    val quarterTurns: Int = 0,
)

/** 刚移除的一页和它原来的位置，用于在确认页里撤销移除。 */
internal data class RemovedScanPage(val index: Int, val page: ScanPageDraft)

internal fun normalizedScanQuarterTurns(turns: Int): Int = ((turns % 4) + 4) % 4

/**
 * 把确认页中第 [index] 张顺时针转 [clockwiseSteps] 个 90°。
 * 越界或净变化为 0 时返回原列表，顺序、其它照片和已存档内容都不动。
 */
internal fun rotateScanPage(
    pages: List<ScanPageDraft>,
    index: Int,
    clockwiseSteps: Int,
): List<ScanPageDraft> {
    if (index !in pages.indices) return pages
    val delta = normalizedScanQuarterTurns(clockwiseSteps)
    if (delta == 0) return pages
    val page = pages[index]
    val next = normalizedScanQuarterTurns(page.quarterTurns + delta)
    if (next == page.quarterTurns) return pages
    return pages.mapIndexed { position, item ->
        if (position == index) item.copy(quarterTurns = next) else item
    }
}

/** 把刚才移除的一页放回原位置；列表若已变化，位置夹到当前范围内。 */
internal fun restoreScanPage(
    pages: List<ScanPageDraft>,
    removed: RemovedScanPage,
): List<ScanPageDraft> {
    val at = removed.index.coerceIn(0, pages.size)
    return buildList(pages.size + 1) {
        addAll(pages.take(at))
        add(removed.page)
        addAll(pages.drop(at))
    }
}

/** 预览卡片上的短标记，让转向不只用倾斜的缩略图来猜。 */
internal fun scanPageRotationLabel(quarterTurns: Int): String? = when (normalizedScanQuarterTurns(quarterTurns)) {
    1 -> "已右转 90°"
    2 -> "已转 180°"
    3 -> "已左转 90°"
    else -> null
}

/**
 * 扫描前的页序确认：看清每张照片、调页序、移除拍坏的页，再一次性合成一份多页原谱。
 *
 * 系统相册选择器的编号只在选择器里可见；回到这里后这张缩略图就是最终会显示的页。
 * 缩略图是按可见项目才解码的（LazyVerticalGrid），所以一次选到 20 张也不会同时
 * 把 20 张全尺寸位图留在内存里；真正的裁边和 PDF 仍发生在点「保存为原谱」之后。
 */
@Composable
internal fun ScanPagesReviewScreen(
    pages: List<ScanPageDraft>,
    onMove: (from: Int, to: Int) -> Unit,
    onRotate: (index: Int, clockwiseSteps: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
    canUndoRemove: Boolean,
    onUndoRemove: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        BasicText(
            text = "确认扫描页序",
            style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "共 ${pages.size} 张。这里从 1 开始就是原谱的页序；用「前移」「后移」调整，倒着的照片用「左转」「右转」转正，拍坏的可以移除（移除后可撤销）。保存时每张会自动裁掉纸外背景。",
            style = TextStyle(fontSize = 14.sp, color = MUTED, lineHeight = 20.sp),
        )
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
                key = { _, page -> page.bytes },
            ) { index, page ->
                ScanReviewPageCard(
                    index = index,
                    page = page,
                    count = pages.size,
                    onMove = onMove,
                    onRotate = onRotate,
                    onRemove = onRemove,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "将按以上 ${pages.size} 页顺序保存为一份原谱",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.weight(1f))
            ScanReviewButton(
                label = "撤销移除",
                enabled = canUndoRemove,
                description = "撤销刚才的移除",
                onClick = onUndoRemove,
            )
            Spacer(Modifier.size(8.dp))
            ScanReviewButton(label = "取消", onClick = onCancel)
            Spacer(Modifier.size(10.dp))
            ScanReviewButton(
                label = "保存为原谱",
                primary = true,
                enabled = pages.isNotEmpty(),
                onClick = onConfirm,
            )
        }
    }
}

@Composable
private fun ScanReviewPageCard(
    index: Int,
    page: ScanPageDraft,
    count: Int,
    onMove: (from: Int, to: Int) -> Unit,
    onRotate: (index: Int, clockwiseSteps: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val quarterTurns = normalizedScanQuarterTurns(page.quarterTurns)
    val rotationLabel = scanPageRotationLabel(quarterTurns)
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = page.bytes) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                renderOriginalPageForDisplay(page.bytes, "scan-photo.jpg", 0, 768).bitmap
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
            if (index == 0) {
                Spacer(Modifier.size(8.dp))
                BasicText(
                    text = "最先显示",
                    style = TextStyle(fontSize = 11.sp, color = MUTED),
                )
            }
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
                    // 先按原图比例算 Fit 后的尺寸；转动后仍要留在预览框内，
                    // 否则横过来的照片会被卡片左右裁掉一截。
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
                        contentDescription = "第 ${index + 1} 页照片预览" +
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
            ScanReviewButton(
                label = "左转",
                description = "第 ${index + 1} 页，向左转",
                modifier = Modifier.weight(1f),
                onClick = { onRotate(index, -1) },
            )
            ScanReviewButton(
                label = "右转",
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
            ScanReviewButton(
                label = "前移",
                enabled = index > 0,
                description = "第 ${index + 1} 页，前移",
                modifier = Modifier.weight(1f),
                onClick = { onMove(index, index - 1) },
            )
            ScanReviewButton(
                label = "后移",
                enabled = index < count - 1,
                description = "第 ${index + 1} 页，后移",
                modifier = Modifier.weight(1f),
                onClick = { onMove(index, index + 1) },
            )
            ScanReviewButton(
                label = "移除",
                enabled = count > 1,
                description = "第 ${index + 1} 页，移除",
                dangerous = true,
                modifier = Modifier.weight(1f),
                onClick = { onRemove(index) },
            )
        }
    }
}

@Composable
private fun ScanReviewButton(
    label: String,
    primary: Boolean = false,
    dangerous: Boolean = false,
    enabled: Boolean = true,
    description: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val background = when {
        !enabled -> DISABLED_BG
        primary -> ACCENT
        dangerous -> DANGER_SOFT_BG
        else -> CONTROL_BG
    }
    val foreground = when {
        !enabled -> DISABLED_FG
        primary -> ON_ACCENT
        dangerous -> ERROR
        else -> INK
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = foreground,
            ),
            maxLines = 1,
        )
    }
}
