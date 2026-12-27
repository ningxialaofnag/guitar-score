package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * R17：看谱页的「页码与书签」面板。
 *
 * 对齐 forScore 15.2 的两件事：
 * - 多页谱要能直接跳到任意一页（forScore 的 Seek Bar）；
 * - 当前页可以标记、之后从同一份清单回来（forScore 的 page bookmarks / flags）。
 *
 * 这里做的是数字页码格而不是页面缩略图：渲染每页缩略图会把整页的排版与字体
 * 重新挂一份到浮层里，属于性能和范围上的另一批；数字格加当前页高亮已经解决
 * 「长谱只能一页页翻」的问题。
 */
@Composable
internal fun ReaderNavigatorOverlay(
    pageIndex: Int,
    pageCount: Int,
    bookmarkedPages: Set<Int>,
    onSelectPage: (Int) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val rows = readerPageCells(pageCount)
    val currentBookmarked = pageIndex in bookmarkedPages
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(580.dp)
                .heightIn(max = 740.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 18.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "页码与书签",
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                PanelCloseButton(onClick = onDismiss)
            }
            BasicText(
                text = "点一页跳过去；书签记在这首谱上，下次打开还在。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "页",
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = "当前第 ${pageIndex + 1} / $pageCount 页",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            Spacer(Modifier.height(8.dp))
            for (row in rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (page in row) {
                        ReaderPageCell(
                            modifier = Modifier.weight(1f),
                            page = page,
                            isCurrent = page == pageIndex,
                            isBookmarked = page in bookmarkedPages,
                            onClick = { onSelectPage(page) },
                        )
                    }
                    repeat(readerColumns(row.size)) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "书签",
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                    modifier = Modifier.weight(1f),
                )
                ReaderNavigatorChip(
                    label = if (currentBookmarked) "取消本页书签" else "给本页加书签",
                    active = currentBookmarked,
                    description = if (currentBookmarked) {
                        "从书签清单取消本页书签"
                    } else {
                        "从书签清单给本页加书签"
                    },
                    onClick = { onToggleBookmark(pageIndex) },
                )
            }
            Spacer(Modifier.height(4.dp))
            if (bookmarkedPages.isEmpty()) {
                BasicText(
                    text = "还没有书签。在看谱页点右上角的书签，就能把这一页记下来。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            } else {
                for (page in bookmarkedPages.sorted()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { onSelectPage(page) }
                            .semantics { contentDescription = "第 ${page + 1} 页，跳转" }
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIconView(AppIcon.BOOKMARK, ACCENT, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = "第 ${page + 1} 页" + if (page == pageIndex) " · 当前" else "",
                            style = TextStyle(fontSize = 15.sp, color = INK),
                            modifier = Modifier.weight(1f),
                        )
                        ReaderNavigatorChip(
                            label = "移除",
                            onClick = { onToggleBookmark(page) },
                            description = "移除第 ${page + 1} 页书签",
                        )
                    }
                }
            }
        }
    }
}

/** 行内剩余空位：补齐 5 列，避免最后一行格子被拉宽。 */
private fun readerColumns(used: Int, columns: Int = 5): Int = (columns - used).coerceAtLeast(0)

@Composable
private fun ReaderPageCell(
    page: Int,
    isCurrent: Boolean,
    isBookmarked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = when {
        isCurrent -> ACCENT
        isBookmarked -> SELECTED_BG
        else -> CONTROL_BG
    }
    val foreground = if (isCurrent) ON_ACCENT else INK
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = buildString {
                    append("跳到第 ${page + 1} 页")
                    if (isCurrent) append("，当前页")
                    if (isBookmarked) append("，有书签")
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                text = "${page + 1}",
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = foreground),
            )
            if (isBookmarked) {
                AppIconView(
                    AppIcon.BOOKMARK,
                    if (isCurrent) ON_ACCENT else ACCENT,
                    Modifier.size(12.dp),
                )
            }
        }
    }
}

@Composable
private fun ReaderNavigatorChip(
    label: String,
    active: Boolean = false,
    description: String? = null,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ACCENT else CONTROL_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) ON_ACCENT else INK,
        ),
        maxLines = 1,
    )
}

/** 加/删书签后的短暂回执；内容由调用方给，不抢焦点。 */
@Composable
internal fun ReaderBookmarkNotice(text: String) {
    BasicText(
        text = text,
        modifier = Modifier
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(INK)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = TextStyle(fontSize = 13.sp, color = PAPER),
    )
}
