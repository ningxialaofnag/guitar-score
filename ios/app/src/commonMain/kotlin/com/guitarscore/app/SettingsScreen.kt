package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.core.layout.AnnotationLevel

/**
 * 设置（F-1）：按「乐谱显示 / 识别 / 备份与文件 / 隐私与关于」分组，
 * 不搬 forScore 的账号、商店与订阅入口；每一组只放我们真实能改或必须说明的东西。
 * 「关于与许可」再进一层，承载版权/引用/借鉴与模型状态信息。
 */
@Composable
internal fun SettingsScreen(
    telemetryEnabled: Boolean,
    onToggleTelemetry: () -> Unit,
    annotationLevel: AnnotationLevel,
    onSelectAnnotationLevel: (AnnotationLevel) -> Unit,
    tabRhythmEnabled: Boolean,
    onToggleTabRhythm: () -> Unit,
    keepAwakeEnabled: Boolean,
    onToggleKeepAwake: () -> Unit,
    translationMode: MetadataTranslationMode,
    translationBusy: Boolean,
    translationNotice: String?,
    onSelectTranslationMode: (MetadataTranslationMode) -> Unit,
    backupBusy: Boolean,
    backupMessage: String?,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onAbout: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "设置",
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK),
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = "返回乐谱",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ACCENT)
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = Color.White),
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsSectionTitle("乐谱显示")

            // 整改 F-1 / forScore Auto-lock：用户要的是「打开开关就不灭屏」，这里用正向开关。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .clickable(onClick = onToggleKeepAwake)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            text = "屏幕常亮",
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = "打开后，App 打开期间不自动锁屏；关闭则按系统设置自动锁定。",
                            style = TextStyle(fontSize = 13.sp, color = MUTED),
                        )
                    }
                    BasicText(
                        text = if (keepAwakeEnabled) "已开启" else "已关闭",
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (keepAwakeEnabled) ACCENT else DISABLED_BG)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        style = TextStyle(
                            fontSize = 13.sp,
                            color = if (keepAwakeEnabled) Color.White else MUTED,
                        ),
                    )
                }
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = if (keepAwakeEnabled) {
                        "当前：看谱、选曲与演奏时不自动灭屏；离开 App 后恢复系统设置。"
                    } else {
                        "当前：按系统自动锁定；进入演奏模式后仍会临时保持常亮。"
                    },
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }

            // 整改 G-3：标题/作曲家翻译。原文始终在；译文独立缓存，失败退回原文。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                BasicText(
                    text = "谱面信息翻译",
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "只翻译乐谱库里的标题与作曲家；原文不改、谱面与导出不受影响。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetadataTranslationMode.entries.forEach { mode ->
                        val selected = mode == translationMode
                        BasicText(
                            text = mode.label,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) ACCENT else DISABLED_BG)
                                .clickable { onSelectTranslationMode(mode) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = TextStyle(
                                fontSize = 13.sp,
                                color = if (selected) Color.White else INK,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = translationMode.hint,
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                if (translationBusy || translationNotice != null) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = if (translationBusy) "翻译中…" else translationNotice.orEmpty(),
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = if (translationNotice.orEmpty().contains("失败")) Color(0xFFB3261E) else MUTED,
                        ),
                    )
                }
                if (translationMode != MetadataTranslationMode.ORIGINAL) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = "翻译使用在线服务 MyMemory；只发送标题与作曲家，不发送乐谱内容。" +
                            "没有网络时会保留原文。",
                        style = TextStyle(fontSize = 11.sp, color = MUTED),
                    )
                }
            }

            // 路线 §7.2 / ADR-044：谱面标注四档。换层级要重排谱面，偏好由平台配置记住。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                BasicText(
                    text = "谱面标注",
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "演奏时默认只标例外；进入指法编辑时自动全标。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnnotationLevel.entries.forEach { level ->
                        val selected = level == annotationLevel
                        BasicText(
                            text = level.displayName,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) ACCENT else DISABLED_BG)
                                .clickable { onSelectAnnotationLevel(level) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = TextStyle(
                                fontSize = 13.sp,
                                color = if (selected) Color.White else INK,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = annotationLevel.displayHint,
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }

            // 整改 A-2：六线谱自身节奏的开关（默认开）。只切渲染，不改排版/页数。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .clickable(onClick = onToggleTabRhythm)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            text = "六线谱节奏",
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = "在六线谱下方画符干、符尾与符杠；五线谱仍在时两侧共用同一节奏",
                            style = TextStyle(fontSize = 13.sp, color = MUTED),
                        )
                    }
                    BasicText(
                        text = if (tabRhythmEnabled) "已开启" else "已关闭",
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (tabRhythmEnabled) ACCENT else DISABLED_BG)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        style = TextStyle(
                            fontSize = 13.sp,
                            color = if (tabRhythmEnabled) Color.White else MUTED,
                        ),
                    )
                }
            }

            // 整改 A-5：指法记号图例。正常看谱默认不显示圈号与 pima，切到「全部标注」
            // 或在难处才会出现；这里只解释符号，不额外打开它们。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                BasicText(
                    text = "指法记号图例",
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "左手圈号：1 食指 · 2 中指 · 3 无名指 · 4 小指",
                    style = TextStyle(fontSize = 13.sp, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "右手字母：p 拇指 · i 食指 · m 中指 · a 无名指",
                    style = TextStyle(fontSize = 13.sp, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "正常看谱默认不显示左手圈号；右手 pima 只在难处出现。切到「全部标注」才全显示。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }

            SettingsSectionTitle("识别")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                BasicText(
                    text = "后台识别队列",
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "在乐谱页点「识别导入」选文件/相册/相机；PDF 可把全部页排进队列。" +
                        "队列在应用内前台运行，退出 App 不续跑，原乐谱在入队前已归档。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "识别在页面上显示细进度条；队列里可取消、重试、移除已结束项。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }

            SettingsSectionTitle("备份与文件")
            // G-1：整库备份/恢复走系统「文件」面板（可存 iCloud Drive / 本地 / 其他网盘）。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                BasicText(
                    text = "备份与恢复",
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "把指法谱、原乐谱、批注，以及标注层级与 TAB 节奏开关，存成一个 .gsbk 文件；" +
                        "可存进 iCloud Drive 或本机「文件」。恢复不会删除当前已有内容。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = if (backupBusy) "备份中…" else "立即备份",
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ACCENT)
                            .clickable(enabled = !backupBusy, onClick = onExportBackup)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        style = TextStyle(fontSize = 13.sp, color = Color.White),
                    )
                    BasicText(
                        text = "从备份恢复",
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DISABLED_BG)
                            .clickable(enabled = !backupBusy, onClick = onRestoreBackup)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        style = TextStyle(fontSize = 13.sp, color = ACCENT),
                    )
                }
                if (backupMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = backupMessage,
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = "iOS 使用系统「文件」/ iCloud Drive；未自建账号或云服务。" +
                        "百度网盘导入入口预留，授权/AppKey 接入前不可用。",
                    style = TextStyle(fontSize = 11.sp, color = MUTED),
                )
            }

            SettingsSectionTitle("隐私与关于")
            // T-0602：匿名统计开关。不埋谱面内容/文件名/批注文字/录音，关闭即清空未上报队列。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .clickable(onClick = onToggleTelemetry)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            text = "匿名统计",
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = "只记录耗时与结果，不含谱面内容",
                            style = TextStyle(fontSize = 13.sp, color = MUTED),
                        )
                    }
                    BasicText(
                        text = if (telemetryEnabled) "已开启" else "已关闭",
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (telemetryEnabled) ACCENT else DISABLED_BG)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        style = TextStyle(
                            fontSize = 13.sp,
                            color = if (telemetryEnabled) Color.White else MUTED,
                        ),
                    )
                }
                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = if (telemetryEnabled) {
                        "点击可关闭并清除尚未上报的本地队列。"
                    } else {
                        "已关闭，点击可重新开启。"
                    },
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CARD)
                    .clickable(onClick = onAbout)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        text = "关于与许可",
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = "应用信息、开源许可与致谢",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
                BasicText(
                    text = "查看",
                    style = TextStyle(fontSize = 13.sp, color = ACCENT),
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
    )
}
