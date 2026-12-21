package com.guitarscore.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.core.layout.AnnotationLevel

/**
 * 设置 v2（R3）。
 *
 * 四组：显示 / 演奏 / 备份 / 隐私与关于，口径同 forScore 的设置式列表：
 * 左边说是什么，右边是开关或可选值；一句白话说明，不放实现机制。
 * 原来的「识别 · 后台识别队列」整组从设置里删掉（它属于导入流程，不是设置）。
 */
@Composable
internal fun SettingsScreen(
    appearance: AppAppearance,
    onSelectAppearance: (AppAppearance) -> Unit,
    annotationLevel: AnnotationLevel,
    onSelectAnnotationLevel: (AnnotationLevel) -> Unit,
    tabRhythmEnabled: Boolean,
    onToggleTabRhythm: () -> Unit,
    keepAwakeEnabled: Boolean,
    onToggleKeepAwake: () -> Unit,
    defaultSpeed: Double,
    onSelectDefaultSpeed: (Double) -> Unit,
    defaultLoopMode: ReaderLoopMode,
    onSelectDefaultLoopMode: (ReaderLoopMode) -> Unit,
    translationMode: MetadataTranslationMode,
    translationBusy: Boolean,
    translationNotice: String?,
    onSelectTranslationMode: (MetadataTranslationMode) -> Unit,
    backupBusy: Boolean,
    backupMessage: String?,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onAbout: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenModelConfig: () -> Unit,
    onBack: () -> Unit,
    scrollState: ScrollState,
) {
    var openChoiceSheet by remember { mutableStateOf<SettingsChoiceSheet?>(null) }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PAPER)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            val ink = INK
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 24.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChromeIconButton(onClick = onBack, description = "返回", icon = AppIcon.BACK)
                BasicText(
                    text = "设置",
                    style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                ) {
                    // ── 外观 ──────────────────────────────────────────────────────
                    SettingsGroupTitle("外观")

                    SettingsChoiceSummaryCard(
                        title = "主题",
                        hint = "跟随系统，或固定一套适合自己的明暗外观",
                        value = appearance.label,
                    ) { openChoiceSheet = SettingsChoiceSheet.APPEARANCE }

                    // ── 显示 ──────────────────────────────────────────────────────
                    SettingsGroupTitle("显示")

                    SettingsChoiceSummaryCard(
                        title = "指法标注",
                        hint = "看谱时显示哪些指法标记",
                        value = annotationLevel.displayName,
                    ) { openChoiceSheet = SettingsChoiceSheet.ANNOTATION }

                    Spacer(Modifier.height(10.dp))
                    SettingsCard(
                        modifier = Modifier.clickable(role = Role.Button) {
                            openChoiceSheet = SettingsChoiceSheet.LANGUAGE
                        },
                    ) {
                        SettingsValueRow(
                            title = "曲名语言",
                            hint = "只改曲库与看谱页的标题、作曲家",
                            value = translationMode.label,
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingsCaption(translationMode.hint)
                        if (translationBusy) {
                            Spacer(Modifier.height(4.dp))
                            SettingsCaption("翻译中…")
                        } else if (translationNotice != null) {
                            Spacer(Modifier.height(4.dp))
                            SettingsCaption(
                                text = translationNotice,
                                error = translationNotice.contains("失败") || translationNotice.contains("不可用"),
                            )
                        }
                        if (translationMode != MetadataTranslationMode.ORIGINAL) {
                            Spacer(Modifier.height(4.dp))
                            SettingsCaption("联网翻译只发送曲名与作曲家，不发送乐谱内容。")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    SettingsToggleCard(
                        title = "六线谱节奏",
                        subtitle = "在六线谱上显示节奏符干与符杠",
                        checked = tabRhythmEnabled,
                        onToggle = onToggleTabRhythm,
                    )

                    Spacer(Modifier.height(10.dp))
                    SettingsToggleCard(
                        title = "屏幕常亮",
                        subtitle = "看谱时不自动锁屏",
                        checked = keepAwakeEnabled,
                        onToggle = onToggleKeepAwake,
                    )

                    Spacer(Modifier.height(10.dp))
                    SettingsCard {
                        SettingsLabel("指法记号图例", null)
                        Spacer(Modifier.height(8.dp))
                        SettingsCaption("左手：1 食指 · 2 中指 · 3 无名指 · 4 小指", strong = true)
                        Spacer(Modifier.height(2.dp))
                        SettingsCaption("右手：p 拇指 · i 食指 · m 中指 · a 无名指", strong = true)
                    }

                    // ── 演奏 ──────────────────────────────────────────────────────
                    SettingsGroupTitle("演奏")

                    SettingsChoiceSummaryCard(
                        title = "默认速度",
                        hint = "新打开一首谱面时的播放速度",
                        value = defaultSpeedChoiceValue(defaultSpeed),
                    ) { openChoiceSheet = SettingsChoiceSheet.DEFAULT_SPEED }

                    Spacer(Modifier.height(10.dp))
                    SettingsChoiceSummaryCard(
                        title = "默认循环",
                        hint = "新打开一首谱面时的循环方式",
                        value = defaultLoopChoiceValue(defaultLoopMode),
                    ) { openChoiceSheet = SettingsChoiceSheet.DEFAULT_LOOP }

                    Spacer(Modifier.height(10.dp))
                    SettingsCard {
                        SettingsLabel("翻页踏板", "蓝牙翻页器或外接键盘，看谱和演奏时都能用")
                        Spacer(Modifier.height(8.dp))
                        SettingsCaption("下一页：PageDown、↓、→、空格或回车", strong = true)
                        Spacer(Modifier.height(2.dp))
                        SettingsCaption("上一页：PageUp、↑ 或 ←", strong = true)
                        Spacer(Modifier.height(6.dp))
                        SettingsCaption("演奏模式里，Esc 或 P 暂停或继续自动推进。")
                    }

                    // ── 识别模型 ──────────────────────────────────────────────────
                    SettingsGroupTitle("识别模型")

                    SettingsCard(
                        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenModelConfig),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                SettingsLabel(
                                    "识别模型与 API Key",
                                    "配置 DeepSeek / 智谱 GLM / 火山引擎豆包等视觉模型；密钥只存本机",
                                )
                            }
                            BasicText(
                                text = "配置 ›",
                                style = TextStyle(fontSize = 13.sp, color = ACCENT),
                            )
                        }
                    }

                    // ── 备份 ──────────────────────────────────────────────────────
                    SettingsGroupTitle("备份")

                    SettingsCard {
                        SettingsLabel(
                            "备份与恢复",
                            "备份你导入的乐谱、原谱、书签、阅读位置、缩放倍率、指法谱与原谱的页内段落、伴奏、批注、校对保存的识别页、指法修改与设置（含各曲节拍器速度与拍号、调音器、笔色笔粗、半页分隔）；随附曲谱本身不用备份。恢复不会删除已有内容。",
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsButton(
                                label = if (backupBusy) "备份中…" else "导出备份",
                                primary = true,
                                enabled = !backupBusy,
                                onClick = onExportBackup,
                            )
                            SettingsButton(
                                label = "恢复备份",
                                primary = false,
                                enabled = !backupBusy,
                                onClick = onRestoreBackup,
                            )
                        }
                        if (backupMessage != null) {
                            Spacer(Modifier.height(8.dp))
                            SettingsCaption(backupMessage)
                        }
                    }

                    // ── 帮助 ──────────────────────────────────────────────────────
                    SettingsGroupTitle("帮助")

                    SettingsCard(
                        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenGuide),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                SettingsLabel("操作说明", "看谱手势、翻页踏板与常用入口速览")
                            }
                            BasicText(
                                text = "查看 ›",
                                style = TextStyle(fontSize = 13.sp, color = ACCENT),
                            )
                        }
                    }

                    // ── 隐私与关于 ────────────────────────────────────────────────
                    SettingsGroupTitle("隐私与关于")

                    SettingsCard {
                        SettingsLabel("使用数据", null)
                        Spacer(Modifier.height(6.dp))
                        SettingsCaption(
                            "不收集使用统计，也不上传使用记录、谱面、录音或原谱文件。",
                            strong = true,
                        )
                        Spacer(Modifier.height(2.dp))
                        SettingsCaption("只有启用「曲名语言」的翻译时，才会联网发送曲名与作曲家。")
                    }

                    Spacer(Modifier.height(10.dp))
                    SettingsCard(
                        modifier = Modifier.clickable(role = Role.Button, onClick = onAbout),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                SettingsLabel("关于与许可", "版本 ${appVersionLabel()} · 开源许可与致谢")
                            }
                            BasicText(
                                text = "查看 ›",
                                style = TextStyle(fontSize = 13.sp, color = ACCENT),
                            )
                        }
                    }
                }
            }
        }
        openChoiceSheet?.let { sheet ->
            when (sheet) {
                SettingsChoiceSheet.ANNOTATION -> LibraryMenuOverlay(
                    title = "指法标注",
                    subtitle = "选一项作为看谱时默认显示的指法内容。",
                    items = ANNOTATION_LEVEL_OPTIONS.map { option ->
                        LibraryMenuItem(
                            label = option.label,
                            detail = option.detail,
                            selected = option.value == annotationLevel,
                        ) { onSelectAnnotationLevel(option.value) }
                    },
                    onDismiss = { openChoiceSheet = null },
                )
                SettingsChoiceSheet.LANGUAGE -> LibraryMenuOverlay(
                    title = "曲名语言",
                    subtitle = "只改曲库与看谱页的标题、作曲家。",
                    items = METADATA_LANGUAGE_OPTIONS.map { option ->
                        LibraryMenuItem(
                            label = option.label,
                            detail = option.detail,
                            selected = option.value == translationMode,
                        ) { onSelectTranslationMode(option.value) }
                    },
                    onDismiss = { openChoiceSheet = null },
                )
                SettingsChoiceSheet.APPEARANCE -> LibraryMenuOverlay(
                    title = "主题",
                    subtitle = "选一套界面与谱纸的明暗外观。",
                    items = APPEARANCE_OPTIONS.map { option ->
                        LibraryMenuItem(
                            label = option.label,
                            detail = option.detail,
                            selected = option.value == appearance,
                        ) { onSelectAppearance(option.value) }
                    },
                    onDismiss = { openChoiceSheet = null },
                )
                SettingsChoiceSheet.DEFAULT_SPEED -> LibraryMenuOverlay(
                    title = "默认速度",
                    subtitle = "新打开一首谱面时的播放速度。看谱时仍可在「工具 → 播放速度」临时调整。",
                    items = DEFAULT_SPEED_OPTIONS.map { option ->
                        LibraryMenuItem(
                            label = option.label,
                            detail = option.detail,
                            selected = kotlin.math.abs(option.value - defaultSpeed) < 0.001,
                        ) { onSelectDefaultSpeed(option.value) }
                    },
                    onDismiss = { openChoiceSheet = null },
                )
                SettingsChoiceSheet.DEFAULT_LOOP -> LibraryMenuOverlay(
                    title = "默认循环",
                    subtitle = "新打开一首谱面时的循环方式。看谱时仍可在「工具 → 循环」临时更改。",
                    items = DEFAULT_LOOP_OPTIONS.map { option ->
                        LibraryMenuItem(
                            label = option.label,
                            detail = option.detail,
                            selected = option.value == defaultLoopMode,
                        ) { onSelectDefaultLoopMode(option.value) }
                    },
                    onDismiss = { openChoiceSheet = null },
                )
            }
        }
    }
}

@Composable
private fun SettingsGroupTitle(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
    )
}

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        content = content,
    )
}

/**
 * R42：多选一设置的摘要卡。整张卡是按钮：左边说这是什么，右边只写当前值，
 * 点开后才列出全部选项与说明。当前值属于按钮文字的一部分，读屏能直接读到。
 */
@Composable
private fun SettingsChoiceSummaryCard(
    title: String,
    hint: String,
    value: String,
    onClick: () -> Unit,
) {
    SettingsCard(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        SettingsValueRow(title = title, hint = hint, value = value)
    }
}

@Composable
private fun SettingsValueRow(
    title: String,
    hint: String,
    value: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SettingsLabel(title, hint)
        }
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = value,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ACCENT),
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            text = "›",
            style = TextStyle(fontSize = 20.sp, color = ACCENT),
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsLabel(title: String, hint: String?) {
    Column {
        BasicText(
            text = title,
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        if (hint != null) {
            Spacer(Modifier.height(3.dp))
            BasicText(text = hint, style = TextStyle(fontSize = 13.sp, color = MUTED))
        }
    }
}

@Composable
private fun SettingsCaption(text: String, error: Boolean = false, strong: Boolean = false) {
    BasicText(
        text = text,
        style = TextStyle(
            fontSize = 12.sp,
            color = when {
                error -> ERROR
                strong -> INK
                else -> MUTED
            },
        ),
    )
}

@Composable
private fun SettingsButton(
    label: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> DISABLED_BG
                    primary -> ACCENT
                    else -> CONTROL_BG
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !enabled -> DISABLED_FG
                primary -> ON_ACCENT
                else -> INK
            },
        ),
        maxLines = 1,
    )
}

@Composable
private fun SettingsToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    footnote: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .toggleable(value = checked, role = Role.Switch, onValueChange = { onToggle() })
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = title,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(3.dp))
                BasicText(text = subtitle, style = TextStyle(fontSize = 13.sp, color = MUTED))
            }
            Spacer(Modifier.width(12.dp))
            SettingsSwitch(checked)
        }
        if (footnote != null) {
            Spacer(Modifier.height(6.dp))
            SettingsCaption(footnote)
        }
    }
}

/** 纯展示的开/关拨钮；整张卡片都可点，动作走 [SettingsToggleCard]。 */
@Composable
private fun SettingsSwitch(checked: Boolean) {
    Box(
        modifier = Modifier
            .width(50.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) ACCENT else TRACK)
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
