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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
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

/**
 * 顶栏：左返回，中间曲名 + 页码（不是胶囊），右书签 / 批注 / 工具。
 *
 * 节拍器严格按 R2 的「不把工具常驻铺开」留在「工具」里；只有它真的在响时，
 * 才在工具钮左边出现一个绿色的运行态入口——面板会自动收起，不能让人听得到却找不到它，
 * 也避免把未启动的调音器/节拍器重新变成一排常驻按钮。
 */
@Composable
internal fun ReaderTopBar(
    title: String,
    pageLabel: String?,
    /** 从曲目单打开时，曲目单名与第几首；普通看谱不显示。 */
    contextLabel: String? = null,
    /** R76：本曲真实的定弦摘要（`1=E 2=B …`），来自 Score.tuning，不假定标准定弦。 */
    tuningSummary: String? = null,
    annotationMode: Boolean,
    bookmarked: Boolean,
    metronomeRunning: Boolean = false,
    onBack: () -> Unit,
    onAnnotation: () -> Unit,
    onBookmark: () -> Unit,
    onMetronome: () -> Unit = {},
    onPages: () -> Unit,
    onTools: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChromeIconButton(onClick = onBack, description = "返回", icon = AppIcon.BACK)
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!contextLabel.isNullOrBlank()) {
                BasicText(
                    text = contextLabel,
                    style = TextStyle(fontSize = 11.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Spacer(Modifier.height(1.dp))
            }
            BasicText(
                text = title,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pageLabel != null) {
                Spacer(Modifier.height(1.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button, onClick = onPages)
                        .semantics {
                            contentDescription = "页码与书签，$pageLabel"
                        }
                        .padding(horizontal = 12.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = pageLabel,
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                        maxLines = 1,
                    )
                }
            }
            if (!tuningSummary.isNullOrBlank()) {
                BasicText(
                    text = "定弦 $tuningSummary",
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        ChromeIconButton(
            onClick = onBookmark,
            active = bookmarked,
            description = if (bookmarked) "取消本页书签" else "给本页加书签",
            icon = AppIcon.BOOKMARK,
        )
        ChromeIconButton(
            onClick = onAnnotation,
            active = annotationMode,
            description = if (annotationMode) "退出批注" else "批注",
            icon = AppIcon.PEN,
        )
        if (metronomeRunning) {
            MetronomeIconButton(running = true, onClick = onMetronome)
        }
        ChromeIconButton(onClick = onTools, description = "工具", icon = AppIcon.MORE)
    }
}

/**
 * R23：翻到曲目单里这一首的末页时，先预告下一首（forScore 的 Up Next）。
 * 只是一个短暂的提示，不占位、不抢手势；真正翻过末页才切到下一首。
 */
@Composable
internal fun ReaderUpNextNotice(title: String) {
    BasicText(
        text = "下一首 · $title",
        modifier = Modifier
            .padding(top = 10.dp, start = 16.dp, end = 16.dp)
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(INK)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PAPER),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun ChromeIconButton(
    onClick: () -> Unit,
    active: Boolean = false,
    description: String? = null,
    icon: AppIcon,
) {
    AppIconButton(
        icon = icon,
        description = description,
        onClick = onClick,
        tint = if (active) ON_ACCENT else INK,
        background = if (active) ACCENT else Color.Transparent,
    )
}

/**
 * R39：速度为 1.0 / 0.75 / 0.5 三档，循环为关 / 整曲 / 本页三档。旧工具里这两行
 * 都是「点一下换下一档」，看不到还有哪些选择，也可能只是想看一眼就改了当前速度。
 * 现在两行分别打开一页明示选项，选中立刻生效并回工具列表；返回只回上一层。
 * R47：自动翻页也从另一个只有小胶囊的模态收进这里，和速度、循环共用同一套子页。
 */
private enum class ReaderToolsPage { ROOT, SPEED, LOOP, AUTO_TURN }

/** 「工具」浮层：模式、播放、辅助、显示选项与原谱入口收在这一层。 */
@Composable
internal fun ReaderToolsOverlay(
    editMode: Boolean,
    practiceMode: Boolean,
    currentSpeed: Double,
    loopMode: ReaderLoopMode,
    autoContinueNext: Boolean = false,
    autoTurnSeconds: Int? = null,
    autoTurnRemainingSeconds: Int? = null,
    audioTrackName: String? = null,
    hasLinkedOriginal: Boolean,
    linkedOriginalPage: Int?,
    onPerformance: () -> Unit,
    onToggleEdit: () -> Unit,
    onTogglePractice: () -> Unit,
    onSelectAutoTurn: (Int?) -> Unit,
    onSelectSpeed: (Double) -> Unit,
    onSelectLoop: (ReaderLoopMode) -> Unit,
    onAudioTrack: () -> Unit,
    onTuner: () -> Unit,
    onMetronome: () -> Unit,
    metronomeRunning: Boolean = false,
    onDisplayOptions: () -> Unit,
    onOriginal: () -> Unit,
    onPages: () -> Unit,
    onHelp: () -> Unit,
    onDismiss: () -> Unit,
) {
    var page by remember { mutableStateOf(ReaderToolsPage.ROOT) }
    val speedLabel = readerSpeedLabel(currentSpeed)

    // Android 返回键先回工具列表，再退出工具；不在子页时仍由宿主处理关闭。
    PlatformBackHandler(enabled = page != ReaderToolsPage.ROOT) {
        page = ReaderToolsPage.ROOT
    }

    ToolPanelScrim(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            when (page) {
                ReaderToolsPage.ROOT -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = "工具",
                            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
                            modifier = Modifier.weight(1f),
                        )
                        BasicText(
                            text = "操作说明",
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClick = onHelp)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            style = TextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = ACCENT,
                            ),
                        )
                        PanelCloseButton(onClick = onDismiss)
                    }
                    Spacer(Modifier.height(8.dp))

                    ToolsSectionLabel("看谱")
                    ToolsItem("页码与书签", onClick = onPages)
                    ToolsItem(
                        label = "自动翻页",
                        detail = readerAutoTurnLabel(autoTurnSeconds),
                        active = autoTurnSeconds != null,
                        onClick = { page = ReaderToolsPage.AUTO_TURN },
                    )
                    if (autoTurnSeconds != null) {
                        ToolsHint(
                            if (autoTurnRemainingSeconds != null) {
                                "已暂停：本页还剩 $autoTurnRemainingSeconds 秒。关闭工具回读谱后重新计，本曲末页停止。"
                            } else {
                                "每 $autoTurnSeconds 秒翻到下一页；本曲末页停止。打开工具、调音器、节拍器或播放时暂停计时。"
                            },
                        )
                    }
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
                    ToolsItem(
                        label = "播放速度",
                        detail = speedLabel,
                        onClick = { page = ReaderToolsPage.SPEED },
                    )
                    ToolsItem(
                        label = "循环",
                        detail = loopMode.label,
                        onClick = { page = ReaderToolsPage.LOOP },
                    )
                    ToolsItem(
                        label = "伴奏音频",
                        detail = audioTrackName?.take(18) ?: "未关联",
                        active = audioTrackName != null,
                        onClick = onAudioTrack,
                    )
                    if (loopMode != ReaderLoopMode.OFF) {
                        ToolsHint("循环时每绕一遍提速 0.05×，最高到原速。")
                    } else if (autoContinueNext) {
                        ToolsHint("播完自动进入下一首并继续播放。")
                    }

                    ToolsSectionLabel("工具")
                    ToolsItem("调音器", onClick = onTuner)
                    ToolsItem(
                        label = "节拍器",
                        detail = if (metronomeRunning) "正在响" else null,
                        active = metronomeRunning,
                        onClick = onMetronome,
                    )
                    ToolsItem("显示选项", onClick = onDisplayOptions)
                    if (hasLinkedOriginal) {
                        ToolsItem(
                            label = "原谱",
                            detail = linkedOriginalPage?.let { "第 ${it + 1} 页" },
                            onClick = onOriginal,
                        )
                    }
                }

                ReaderToolsPage.SPEED -> {
                    ToolsChoiceHeader(
                        title = "播放速度",
                        backDescription = "返回工具",
                        onBack = { page = ReaderToolsPage.ROOT },
                        onDismiss = onDismiss,
                    )
                    ToolsHint("只在这次看谱时使用，不改设置里的默认速度。")
                    for (option in READER_SPEED_OPTIONS) {
                        ToolsChoiceItem(
                            label = "${option.label}　${option.name}",
                            detail = option.detail,
                            selected = kotlin.math.abs(option.rate - currentSpeed) < 0.001,
                            onClick = {
                                onSelectSpeed(option.rate)
                                page = ReaderToolsPage.ROOT
                            },
                        )
                    }
                    if (READER_SPEED_OPTIONS.none { kotlin.math.abs(it.rate - currentSpeed) < 0.001 }) {
                        ToolsHint("循环已把当前速度提到 $speedLabel；选择一档会重新设定速度。")
                    }
                }

                ReaderToolsPage.LOOP -> {
                    ToolsChoiceHeader(
                        title = "循环",
                        backDescription = "返回工具",
                        onBack = { page = ReaderToolsPage.ROOT },
                        onDismiss = onDismiss,
                    )
                    ToolsHint("每绕一遍提速 0.05×，最高到原速。")
                    for (option in ReaderLoopMode.entries) {
                        ToolsChoiceItem(
                            label = option.label,
                            detail = readerLoopModeDetail(option, autoContinueNext),
                            selected = option == loopMode,
                            onClick = {
                                onSelectLoop(option)
                                page = ReaderToolsPage.ROOT
                            },
                        )
                    }
                }

                ReaderToolsPage.AUTO_TURN -> {
                    ToolsChoiceHeader(
                        title = "自动翻页",
                        backDescription = "返回工具",
                        onBack = { page = ReaderToolsPage.ROOT },
                        onDismiss = onDismiss,
                    )
                    ToolsHint("读谱时按所选间隔翻到下一页。播放、批注、编辑、校准或打开工具时暂停计时，回到读谱后从头计。")
                    ToolsHint("到这首最后一页自动停止；不会自动打开曲目单里的下一首。")
                    for (option in READER_AUTO_TURN_CHOICES) {
                        ToolsChoiceItem(
                            label = option.label,
                            detail = option.detail,
                            selected = option.seconds == autoTurnSeconds,
                            onClick = {
                                onSelectAutoTurn(option.seconds)
                                page = ReaderToolsPage.ROOT
                            },
                        )
                    }
                    ToolsHint("切到后台、锁屏或打开控制中心时同样暂停；回到这一页后从头计。")
                    if (autoTurnSeconds == null) {
                        ToolsHint("当前关，不会自动翻页。选一档后回到读谱才开始计时。")
                    } else {
                        ToolsHint("当前是每 $autoTurnSeconds 秒。关闭工具回读谱后从头计；手动翻页或踩踏板也会重新计。")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolsChoiceHeader(
    title: String,
    backDescription: String,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChromeIconButton(onClick = onBack, description = backDescription, icon = AppIcon.BACK)
        BasicText(
            text = title,
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
            modifier = Modifier.weight(1f),
        )
        PanelCloseButton(onClick = onDismiss)
    }
}

/**
 * 明示选项行：左侧是名称与白话说明，右侧在选中时写「已选」。点到已选项仍回列表，
 * 不会把状态换到下一档；触达高度至少 56dp。
 */
@Composable
private fun ToolsChoiceItem(
    label: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) SELECTED_BG else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = label,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = INK,
                ),
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = detail,
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                maxLines = 2,
            )
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            BasicText(
                text = "已选",
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(ACCENT)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ON_ACCENT),
                maxLines = 1,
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
private fun ToolsHint(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp),
        style = TextStyle(fontSize = 11.sp, color = MUTED),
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
    bookmarkedPages: Set<Int> = emptySet(),
    autoTurnRemainingSeconds: Int? = null,
    onOpenNavigator: () -> Unit = {},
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
                        val isCurrent = i == pageIndex
                        val isBookmarked = i in bookmarkedPages
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clickable {
                                    if (isCurrent) onOpenNavigator() else onSelectPage(i)
                                }
                                .semantics {
                                    contentDescription = buildString {
                                        append("第 ${i + 1} 页")
                                        if (isCurrent) append("，当前页")
                                        if (isBookmarked) append("，有书签")
                                        if (isCurrent) append("，打开页码与书签")
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(if (isCurrent) 22.dp else 8.dp)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        when {
                                            isBookmarked -> ACCENT
                                            isCurrent -> INK
                                            else -> TRACK
                                        },
                                    ),
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(CONTROL_BG)
                        .clickable(role = Role.Button, onClick = onOpenNavigator)
                        .semantics {
                            contentDescription = "第 ${pageIndex + 1} / $pageCount 页，打开页码与书签"
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "${pageIndex + 1} / $pageCount",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            ReaderPlayButton(playing = playing, enabled = audioReady, onClick = onPlayPause)
        }
        if (autoTurnRemainingSeconds != null) {
            Spacer(Modifier.height(3.dp))
            BasicText(
                text = "自动翻页 · $autoTurnRemainingSeconds 秒后翻下一页",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                maxLines = 1,
            )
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
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (playing) "暂停" else "播放" },
        contentAlignment = Alignment.Center,
    ) {
        AppIconView(
            icon = if (playing) AppIcon.PAUSE else AppIcon.PLAY,
            tint = if (enabled) ON_ACCENT else DISABLED_FG,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 批注工具条：只在批注模式出现。R58 起可选四档墨色与三档笔宽（只影响之后新画的笔迹），
 * R61 起可选「笔 / 橡皮」：橡皮点中哪一笔就只擦掉哪一笔。R62 起「撤销 / 重做」成对，
 * 只走本次会话里真实做过的编辑；重开或翻页后的空历史不显示成可点的撤销。
 * 两行排布给 13 寸竖屏留足面积，不再把墨色、笔粗、擦除和完成全挤在一条接近满宽的横排里。
 * 「清除本页」只在有笔迹时可点，并在真的清掉前确认一次。旧的已落笔迹不被换色/换笔宽改动。
 */
@Composable
internal fun ReaderAnnotationBar(
    canUndo: Boolean,
    canRedo: Boolean,
    canClear: Boolean,
    saveFailed: Boolean,
    pointerActive: Boolean,
    selectedTool: AnnotationTool,
    selectedInk: AnnotationInk,
    selectedPenWidth: AnnotationPenWidth,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectTool: (AnnotationTool) -> Unit,
    onSelectInk: (AnnotationInk) -> Unit,
    onSelectPenWidth: (AnnotationPenWidth) -> Unit,
    onClearPage: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "批注",
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            AnnotationToolChip(
                label = "笔",
                selected = selectedTool == AnnotationTool.PEN,
                onClick = { onSelectTool(AnnotationTool.PEN) },
            )
            AnnotationToolChip(
                label = "橡皮",
                selected = selectedTool == AnnotationTool.ERASER,
                onClick = { onSelectTool(AnnotationTool.ERASER) },
            )
            if (saveFailed) {
                BasicText(text = "批注未保存", style = TextStyle(fontSize = 12.sp, color = ERROR))
            }
            if (pointerActive) {
                BasicText(text = "书写中…", style = TextStyle(fontSize = 12.sp, color = ACCENT))
            }
            Spacer(Modifier.weight(1f))
            ChromeBarChip("撤销", enabled = canUndo, onClick = onUndo)
            ChromeBarChip("重做", enabled = canRedo, onClick = onRedo)
            ChromeBarChip("清除本页", enabled = canClear, onClick = onClearPage)
            ChromeBarChip("完成", primary = true, onClick = onDone)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selectedTool == AnnotationTool.PEN) {
                BasicText(
                    text = "墨色",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                for (ink in ANNOTATION_INKS) {
                    AnnotationInkChip(
                        ink = ink,
                        selected = ink == selectedInk,
                        onClick = { onSelectInk(ink) },
                    )
                }
                Spacer(Modifier.width(4.dp))
                BasicText(
                    text = "笔粗",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                for (width in ANNOTATION_PEN_WIDTHS) {
                    AnnotationPenWidthChip(
                        width = width,
                        selected = width == selectedPenWidth,
                        onClick = { onSelectPenWidth(width) },
                    )
                }
            } else {
                BasicText(
                    text = "橡皮：点一笔擦掉；擦错了可以点「撤销」恢复。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
        }
    }
}

/** 笔 / 橡皮切换：实底 + `selected` 语义；与墨色片同一套可点外观。 */
@Composable
private fun AnnotationToolChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) ACTIVE_BG else CHIP_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) ON_ACTIVE else INK,
        ),
        maxLines = 1,
    )
}

/** 一个可点的墨色片：色点在左、颜色名在右；读屏带「墨色 …」与 selected 语义。 */
@Composable
private fun AnnotationInkChip(
    ink: AnnotationInk,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) ACTIVE_BG else CHIP_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "墨色 ${ink.label}"
                this.selected = selected
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(Color(ink.argb)),
        )
        Spacer(Modifier.width(4.dp))
        BasicText(
            text = ink.label,
            modifier = Modifier.clearAndSetSemantics {},
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) ON_ACTIVE else INK,
            ),
            maxLines = 1,
        )
    }
}

/** 笔宽片：和墨色片同样用实底表示当前档，读屏带「笔粗 …」与 selected 语义。 */
@Composable
private fun AnnotationPenWidthChip(
    width: AnnotationPenWidth,
    selected: Boolean,
    onClick: () -> Unit,
) {
    BasicText(
        text = width.label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) ACTIVE_BG else CHIP_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "笔粗 ${width.label}"
                this.selected = selected
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        style = TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) ON_ACTIVE else INK,
        ),
        maxLines = 1,
    )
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
