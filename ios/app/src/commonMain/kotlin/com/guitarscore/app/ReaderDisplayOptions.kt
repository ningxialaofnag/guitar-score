package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.core.layout.AnnotationLevel

/**
 * 整改 F-1：看谱页双击中间弹出的「显示选项」。对应 forScore 的 Display Options：
 * 缩放、标注等只影响看谱显示的选择，不进校对页、不改乐谱数据。
 * 看谱页固定竖屏单页（用户反馈），因此不再提供单页/双页切换。
 *
 * 这里不照搬 forScore 的全图标面板：先用文字选项把可做的东西说清楚，
 * 不把没实现的窗口/第二显示器/背景色等图标伪装成可用。
 */
@Composable
internal fun ReaderDisplayOptionsOverlay(
    zoomMode: ReaderZoomMode,
    zoomPercent: Int,
    annotation: AnnotationLevel,
    halfPageTurns: Boolean = false,
    onZoomMode: (ReaderZoomMode) -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onSelectAnnotation: (AnnotationLevel) -> Unit,
    onToggleHalfPage: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
) {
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
                .width(560.dp)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "显示选项",
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = "完成",
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ACCENT)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = TextStyle(fontSize = 14.sp, color = ON_ACCENT),
                )
            }
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "只影响看谱，不会改动乐谱。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            Spacer(Modifier.height(14.dp))

            ReaderOptionTitle("缩放")
            ReaderOptionRow {
                ReaderOptionChip(
                    "整页",
                    active = zoomMode == ReaderZoomMode.WHOLE_PAGE && !halfPageTurns,
                    enabled = !halfPageTurns,
                ) {
                    onZoomMode(ReaderZoomMode.WHOLE_PAGE)
                }
                ReaderOptionChip(
                    "按宽",
                    active = zoomMode == ReaderZoomMode.FIT_WIDTH && !halfPageTurns,
                    enabled = !halfPageTurns,
                ) {
                    onZoomMode(ReaderZoomMode.FIT_WIDTH)
                }
                ReaderOptionChip(
                    "100%",
                    active = zoomMode == ReaderZoomMode.ACTUAL && !halfPageTurns,
                    enabled = !halfPageTurns,
                ) {
                    onZoomMode(ReaderZoomMode.ACTUAL)
                }
            }
            Spacer(Modifier.height(8.dp))
            ReaderOptionRow {
                ReaderOptionChip("－", enabled = !halfPageTurns) { onZoomOut() }
                BasicText(
                    text = "当前缩放 $zoomPercent%",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                ReaderOptionChip("＋", enabled = !halfPageTurns) { onZoomIn() }
            }

            ReaderOptionTitle("翻页")
            ReaderOptionRow {
                ReaderOptionChip("半页翻页", active = halfPageTurns) {
                    onToggleHalfPage(!halfPageTurns)
                }
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = if (halfPageTurns) {
                    "已开：向后翻先看本页下半和下一页上半，再翻一次才到下一页。拖动分隔线可调整上下分界，位置按页记住；半页时按整页适配，缩放暂不可用。"
                } else {
                    "每次翻一整页。开启半页后，下一页的上半部会提前露在屏幕下方。"
                },
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )

            ReaderOptionTitle("谱面标注")
            ReaderOptionRow {
                for (level in AnnotationLevel.entries) {
                    ReaderOptionChip(level.displayName, active = level == annotation) {
                        onSelectAnnotation(level)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = annotation.displayHint,
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )

            Spacer(Modifier.height(16.dp))
            BasicText(
                text = "轻点中间显示/隐藏工具栏 · 轻点左右翻页 · 长按进入批注 · 点当前页页码可跳页和看书签",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun ReaderOptionTitle(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
    )
}

@Composable
private fun ReaderOptionRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun ReaderOptionChip(
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                when {
                    !enabled -> DISABLED_BG
                    active -> ACCENT
                    else -> CONTROL_BG
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !enabled -> DISABLED_FG
                active -> ON_ACCENT
                else -> INK
            },
        ),
        maxLines = 1,
    )
}
