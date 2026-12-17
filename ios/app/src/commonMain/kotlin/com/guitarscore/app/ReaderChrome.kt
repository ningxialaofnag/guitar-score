package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 产品化 R2：看谱页的控件层。
 *
 * 对齐 forScore / 看谱 的做法：默认没有任何控件；轻点中间只出现**一条**顶栏
 * （返回 · 标题 + 页码 · 批注 · 工具）和一条底部页码点 + 播放按钮。
 * 缩放 / 标注层级留在「显示选项」浮层（双击中间，或从「工具」进）；
 * 模式切换 / 辅助工具收进「工具」浮层，不再在谱面顶端平铺三排文字按钮。
 *
 * 这一文件只放纯展示 + 回调，不改任何看谱状态；状态归 ReaderScreen。
 */

/** 顶栏：左返回，中间曲名 + 页码（不是胶囊），右批注 / 工具。 */
@Composable
internal fun ReaderTopBar(
    title: String,
    pageLabel: String?,
    annotationMode: Boolean,
    onBack: () -> Unit,
    onAnnotation: () -> Unit,
    onTools: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = INK
        val activeInk = ON_ACCENT
        ChromeIconButton(onClick = onBack, description = "返回") { drawChromeChevronLeft(ink) }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pageLabel != null) {
                Spacer(Modifier.height(1.dp))
                BasicText(
                    text = pageLabel,
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    maxLines = 1,
                )
            }
        }
        ChromeIconButton(
            onClick = onAnnotation,
            active = annotationMode,
            description = if (annotationMode) "退出批注" else "批注",
        ) {
            drawChromePen(if (annotationMode) activeInk else ink)
        }
        ChromeIconButton(onClick = onTools, description = "工具") { drawChromeMore(ink) }
    }
}

@Composable
internal fun ChromeIconButton(
    onClick: () -> Unit,
    active: Boolean = false,
    description: String? = null,
    icon: DrawScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) ACCENT else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { if (description != null) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) { icon() }
    }
}

internal fun DrawScope.drawChromeChevronLeft(color: Color) {
    val stroke = 2.2.dp.toPx()
    val w = size.width
    val h = size.height
    drawLine(color, Offset(w * 0.62f, h * 0.16f), Offset(w * 0.28f, h * 0.50f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.62f, h * 0.84f), stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawChromePen(color: Color) {
    val stroke = 2.0.dp.toPx()
    val w = size.width
    val h = size.height
    // 笔杆（两条平行线）+ 笔尖。
    drawLine(color, Offset(w * 0.32f, h * 0.66f), Offset(w * 0.70f, h * 0.24f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.44f, h * 0.78f), Offset(w * 0.82f, h * 0.36f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.20f, h * 0.86f), Offset(w * 0.32f, h * 0.66f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.20f, h * 0.86f), Offset(w * 0.44f, h * 0.78f), stroke, cap = StrokeCap.Round)
    // 底线。
    drawLine(color, Offset(w * 0.22f, h * 0.92f), Offset(w * 0.88f, h * 0.92f), stroke * 0.8f, cap = StrokeCap.Round)
}

internal fun DrawScope.drawChromeMore(color: Color) {
    val r = size.width * 0.075f
    for (fx in listOf(0.22f, 0.50f, 0.78f)) {
        drawCircle(color, radius = r, center = Offset(size.width * fx, size.height * 0.5f))
    }
}

/** 「工具」浮层：模式、播放、辅助、显示选项与原谱入口收在这一层。 */
@Composable
internal fun ReaderToolsOverlay(
    editMode: Boolean,
    practiceMode: Boolean,
    speedLabel: String,
    loopEnabled: Boolean,
    hasLinkedOriginal: Boolean,
    linkedOriginalPage: Int?,
    onPerformance: () -> Unit,
    onToggleEdit: () -> Unit,
    onTogglePractice: () -> Unit,
    onSpeed: () -> Unit,
    onLoop: () -> Unit,
    onTuner: () -> Unit,
    onMetronome: () -> Unit,
    onDisplayOptions: () -> Unit,
    onOriginal: () -> Unit,
    onDismiss: () -> Unit,
) {
    ToolPanelScrim(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "工具",
                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
                modifier = Modifier.weight(1f),
            )
            PanelCloseButton(onClick = onDismiss)
        }
        Spacer(Modifier.height(8.dp))

        ToolsSectionLabel("看谱")
        ToolsItem("演奏模式", onClick = onPerformance)
        ToolsItem(
            label = if (editMode) "指法编辑 · 进行中" else "指法编辑",
            active = editMode,
            onClick = onToggleEdit,
        )
        ToolsItem(
            label = if (practiceMode) "实时校准 · 进行中" else "实时校准",
            active = practiceMode,
            onClick = onTogglePractice,
        )

        ToolsSectionLabel("播放")
        ToolsItem(label = "速度　$speedLabel", onClick = onSpeed)
        ToolsItem(label = if (loopEnabled) "循环　开" else "循环　关", onClick = onLoop)

        ToolsSectionLabel("工具")
        ToolsItem("调音器", onClick = onTuner)
        ToolsItem("节拍器", onClick = onMetronome)
        ToolsItem("显示选项", onClick = onDisplayOptions)
        if (hasLinkedOriginal) {
            ToolsItem(
                label = "原谱",
                detail = linkedOriginalPage?.let { "第 ${it + 1} 页" },
                onClick = onOriginal,
            )
        }
    }
}

@Composable
private fun ToolsSectionLabel(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
    )
}

@Composable
private fun ToolsItem(
    label: String,
    detail: String? = null,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) SELECTED_BG else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            modifier = Modifier.weight(1f),
            style = TextStyle(
                fontSize = 16.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = INK,
            ),
            maxLines = 1,
        )
        if (detail != null) {
            BasicText(
                text = detail,
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 1,
            )
        }
    }
}

/** 底部：页码点（>10 页显示「x / y」）+ 播放 / 暂停圆钮；上下页交给左右点按与轻扫。 */
@Composable
internal fun ReaderBottomBar(
    pageIndex: Int,
    pageCount: Int,
    playing: Boolean,
    audioReady: Boolean,
    audioError: String?,
    onSelectPage: (Int) -> Unit,
    onPlayPause: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pageCount in 1..10) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (i in 0 until pageCount) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { onSelectPage(i) }
                                .semantics {
                                    contentDescription = if (i == pageIndex) {
                                        "第 ${i + 1} 页，当前页"
                                    } else {
                                        "第 ${i + 1} 页"
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(if (i == pageIndex) 22.dp else 8.dp)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (i == pageIndex) INK else TRACK),
                            )
                        }
                    }
                }
            } else {
                BasicText(
                    text = "${pageIndex + 1} / $pageCount",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
            Spacer(Modifier.width(14.dp))
            ReaderPlayButton(playing = playing, enabled = audioReady, onClick = onPlayPause)
        }
        if (!audioReady) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = audioError ?: "音频准备中…",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun ReaderPlayButton(playing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (enabled) ACCENT else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = if (playing) "暂停" else "播放" },
        contentAlignment = Alignment.Center,
    ) {
        val enabledInk = ON_ACCENT
        val disabledInk = DISABLED_FG
        Canvas(Modifier.size(18.dp)) {
            val ink = if (enabled) enabledInk else disabledInk
            val w = size.width
            val h = size.height
            if (playing) {
                drawRect(ink, topLeft = Offset(w * 0.20f, h * 0.16f), size = Size(w * 0.22f, h * 0.68f))
                drawRect(ink, topLeft = Offset(w * 0.58f, h * 0.16f), size = Size(w * 0.22f, h * 0.68f))
            } else {
                val path = Path().apply {
                    moveTo(w * 0.26f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.50f)
                    lineTo(w * 0.26f, h * 0.86f)
                    close()
                }
                drawPath(path, ink)
            }
        }
    }
}

/**
 * 批注工具条：只在批注模式出现（撤销 / 清除本页 / 完成）。
 * 目前批注笔只有一种墨色（annotation 模型里的默认墨），所以没有做「颜色」按钮——
 * 宁可少一个入口，也不放一个点了没用的假按钮。
 */
@Composable
internal fun ReaderAnnotationBar(
    canUndo: Boolean,
    saveFailed: Boolean,
    pointerActive: Boolean,
    onUndo: () -> Unit,
    onClearPage: () -> Unit,
    onDone: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = "批注",
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        ChromeBarChip("撤销", enabled = canUndo, onClick = onUndo)
        ChromeBarChip("清除本页", onClick = onClearPage)
        if (saveFailed) {
            BasicText(text = "批注未保存", style = TextStyle(fontSize = 12.sp, color = ERROR))
        }
        if (pointerActive) {
            BasicText(text = "书写中…", style = TextStyle(fontSize = 12.sp, color = ACCENT))
        }
        Spacer(Modifier.weight(1f))
        ChromeBarChip("完成", primary = true, onClick = onDone)
    }
}

@Composable
private fun ChromeBarChip(
    label: String,
    enabled: Boolean = true,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    primary -> ACCENT
                    enabled -> CONTROL_BG
                    else -> DISABLED_BG
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                primary -> ON_ACCENT
                enabled -> INK
                else -> DISABLED_FG
            },
        ),
        maxLines = 1,
    )
}
