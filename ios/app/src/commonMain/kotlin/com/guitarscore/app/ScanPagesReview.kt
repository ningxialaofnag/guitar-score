package com.guitarscore.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
internal fun moveScanPage(
    pages: List<ByteArray>,
    fromIndex: Int,
    toIndex: Int,
): List<ByteArray> {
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
internal fun removeScanPage(pages: List<ByteArray>, index: Int): List<ByteArray> {
    if (index !in pages.indices || pages.size <= 1) return pages
    return pages.filterIndexed { position, _ -> position != index }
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
    pages: List<ByteArray>,
    onMove: (from: Int, to: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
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
            text = "共 ${pages.size} 张。这里从 1 开始就是原谱的页序；用「前移」「后移」调整，拍坏的可以移除。保存时每张会自动裁掉纸外背景。",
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
                key = { _, bytes -> bytes },
            ) { index, bytes ->
                ScanReviewPageCard(
                    index = index,
                    bytes = bytes,
                    count = pages.size,
                    onMove = onMove,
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
    bytes: ByteArray,
    count: Int,
    onMove: (from: Int, to: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = bytes) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                renderOriginalPageForDisplay(bytes, "scan-photo.jpg", 0, 768).bitmap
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
                Image(
                    bitmap = image,
                    contentDescription = "第 ${index + 1} 页照片预览",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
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
