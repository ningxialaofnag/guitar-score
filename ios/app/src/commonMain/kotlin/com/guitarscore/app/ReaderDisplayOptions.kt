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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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

private enum class ReaderDisplayPage { ROOT, ANNOTATION }

/**
 * R44：「谱面标注」不能再用一排五枚小胶囊——只有当前项有底色，想比较五档
 * 各自的含义得先点一下把设置改掉。改为一眼看到当前指法标注，点开在同一层
 * 列出全部五档与每项说明；`selected` 与「已选」跟设置页同一套口径。
 */
internal fun displayAnnotationMenuItems(
    current: AnnotationLevel,
    onSelect: (AnnotationLevel) -> Unit,
): List<LibraryMenuItem> =
    ANNOTATION_LEVEL_OPTIONS.map { option ->
        LibraryMenuItem(
            label = option.label,
            detail = option.detail,
            selected = option.value == current,
            onClick = { onSelect(option.value) },
        )
    }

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
    var page by remember { mutableStateOf(ReaderDisplayPage.ROOT) }

    // Android 返回键先回「显示选项」首页；不要一下把整层关掉。
    PlatformBackHandler(enabled = page != ReaderDisplayPage.ROOT) {
        page = ReaderDisplayPage.ROOT
    }
    if (page == ReaderDisplayPage.ANNOTATION) {
        LibraryMenuOverlay(
            title = "谱面标注",
            subtitle = "选一项作为看谱时默认显示的指法内容。",
            items = displayAnnotationMenuItems(annotation) { level ->
                onSelectAnnotation(level)
                page = ReaderDisplayPage.ROOT
            },
            onDismiss = { page = ReaderDisplayPage.ROOT },
        )
        return
    }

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
                for (choice in READER_ZOOM_CHOICES) {
                    val active = !halfPageTurns && zoomMode == choice.mode
                    ReaderOptionChip(
                        label = readerZoomChoiceLabel(choice, active),
                        active = active,
                        enabled = !halfPageTurns,
                        selectedState = active,
                    ) {
                        onZoomMode(choice.mode)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = readerZoomModeHint(zoomMode, halfPageTurns),
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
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
            ReaderOptionSwitchRow(
                title = "半页翻页",
                hint = if (halfPageTurns) {
                    "已开：向后翻先看本页下半和下一页上半，再翻一次才到下一页。拖动分隔线可调整上下分界，位置按页记住；半页时按整页适配，缩放暂不可用。"
                } else {
                    "每次翻一整页。开启半页后，下一页的上半部会提前露在屏幕下方。"
                },
                checked = halfPageTurns,
                onToggle = { onToggleHalfPage(!halfPageTurns) },
            )

            ReaderOptionTitle("谱面标注")
            ReaderAnnotationSummary(
                level = annotation,
                onClick = { page = ReaderDisplayPage.ANNOTATION },
            )

            Spacer(Modifier.height(16.dp))
            BasicText(
                text = "轻点中间显示/隐藏工具栏 · 轻点左右翻页 · 长按进入批注 · 点当前页页码可跳页和看书签",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

/** 当前指法标注的一张可点摘要卡：现在选了什么、这样看谱是什么样。 */
@Composable
private fun ReaderAnnotationSummary(
    level: AnnotationLevel,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CONTROL_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = level.displayName,
                modifier = Modifier.weight(1f),
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            BasicText(
                text = "全部选项",
                style = TextStyle(fontSize = 13.sp, color = ACCENT),
            )
            Spacer(Modifier.width(5.dp))
            BasicText(
                text = "›",
                style = TextStyle(fontSize = 19.sp, color = ACCENT),
            )
        }
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = level.displayHint,
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
    }
}

/** 半页翻页的开/关：整行可点，读屏是 Switch，有真实的开/关状态。 */
@Composable
private fun ReaderOptionSwitchRow(
    title: String,
    hint: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CONTROL_BG)
            .toggleable(value = checked, role = Role.Switch, onValueChange = { onToggle() })
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(3.dp))
            BasicText(text = hint, style = TextStyle(fontSize = 12.sp, color = MUTED))
        }
        Spacer(Modifier.width(12.dp))
        ReaderOptionSwitch(checked)
    }
}

/** 纯展示的开/关拨钮；整行由 [ReaderOptionSwitchRow] 处理点击与状态。 */
@Composable
private fun ReaderOptionSwitch(checked: Boolean) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) ACCENT else TRACK)
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .width(20.dp)
                .height(20.dp)
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White),
        )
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
    selectedState: Boolean? = null,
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
            .then(
                if (selectedState != null) {
                    Modifier.semantics { selected = selectedState }
                } else {
                    Modifier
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
