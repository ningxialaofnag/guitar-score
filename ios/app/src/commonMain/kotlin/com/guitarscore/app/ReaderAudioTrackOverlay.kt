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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * R34：看谱「工具 → 播放 → 伴奏音频」。
 *
 * 这是用户带来自己伴奏的入口（forScore Audio Tracks / Replay 的裁小版）：
 * 选择音频后可以播放、变速、从头播；也可以从第 1 页开始边播边翻，记下每个
 * 翻到下一页的时刻，之后按同一时刻自动跟页。只读界面，不改谱面或排版。
 */
@Composable
internal fun ReaderAudioTrackOverlay(
    track: ScoreAudioTrack?,
    loaded: Boolean,
    durationMs: Int,
    positionMs: Int,
    playing: Boolean,
    rate: Double,
    recording: Boolean,
    pickSupported: Boolean,
    error: String?,
    message: String?,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    onPlayPause: () -> Unit,
    onRestart: () -> Unit,
    onRecord: () -> Unit,
    onCycleRate: () -> Unit,
    onClearPoints: () -> Unit,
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
                .width(600.dp)
                .heightIn(max = 800.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "伴奏音频",
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                AudioTrackButton("完成", primary = true, onClick = onDismiss)
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "为这首谱配一段自己的音频。音频只保存在这台设备，不改谱面、不进整库备份。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(14.dp))

            if (track == null) {
                AudioTrackEmptyState(pickSupported, onPick)
            } else {
                BasicText(
                    text = track.displayName,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val status = when {
                    error != null -> error
                    !loaded -> "正在读取音频…"
                    else -> "${audioTrackClock(positionMs)} / ${audioTrackClock(durationMs)}  ·  速度 ${rateLabel(rate)}"
                }
                BasicText(
                    text = status,
                    style = TextStyle(fontSize = 14.sp, color = if (error != null) ERROR else MUTED),
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioTrackButton(
                        text = if (playing) "暂停伴奏" else "播放伴奏",
                        primary = true,
                        enabled = loaded && error == null,
                        onClick = onPlayPause,
                    )
                    AudioTrackButton(
                        text = "从头播放",
                        enabled = loaded && error == null,
                        onClick = onRestart,
                    )
                    AudioTrackButton(
                        text = "速度 ${rateLabel(rate)}",
                        enabled = loaded && error == null,
                        onClick = onCycleRate,
                    )
                }
                Spacer(Modifier.height(18.dp))

                BasicText(
                    text = "跟随音频翻页",
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(5.dp))
                // 第 1 页的 0:00 是内部起点，不是用户翻过的页；面板只数真正的翻页点。
                val turnPoints = track.turnPoints
                    .filter { it.pageIndex > 0 }
                    .sortedBy { it.pageIndex }
                if (turnPoints.isEmpty()) {
                    BasicText(
                        text = "还没有翻页点。可以边听边手动翻页；想自动跟页，点下面的「记录翻页」。",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                } else {
                    BasicText(
                        text = "已记录 ${turnPoints.size} 个翻页点。播放时从第 1 页 0:00 开始，按这些时刻自动翻页。",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                    Spacer(Modifier.height(5.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CONTROL_BG)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        for (point in turnPoints.take(5)) {
                            BasicText(
                                text = audioTurnPointText(point),
                                style = TextStyle(fontSize = 13.sp, color = INK),
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                        if (turnPoints.size > 5) {
                            BasicText(
                                text = "还有 ${turnPoints.size - 5} 个翻页点",
                                style = TextStyle(fontSize = 12.sp, color = MUTED),
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioTrackButton(
                        text = if (turnPoints.isEmpty()) "记录翻页" else "重新记录翻页",
                        enabled = loaded && error == null && !recording,
                        primary = turnPoints.isEmpty(),
                        onClick = onRecord,
                    )
                    if (turnPoints.isNotEmpty()) {
                        AudioTrackButton(text = "清除翻页点", onClick = onClearPoints)
                    }
                }
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "点「记录翻页」会从第 1 页重新播放：每翻到下一页，就记下当时的播放时刻。完成后点屏幕顶部的「完成记录」；回翻不会被记录。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioTrackButton(
                        text = if (pickSupported) "更换音频…" else "当前设备暂不能更换音频",
                        enabled = pickSupported,
                        onClick = onPick,
                    )
                    AudioTrackButton(text = "移除音频", onClick = onRemove)
                }
            }

            if (!message.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                BasicText(
                    text = message,
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
        }
    }
}

@Composable
private fun AudioTrackEmptyState(pickSupported: Boolean, onPick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CONTROL_BG)
            .padding(horizontal = 18.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = "还没有伴奏音频",
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = if (pickSupported) {
                "从系统「文件」里选一首伴奏；也可以为它记录翻页时机。"
            } else {
                "当前设备暂不能选择音频；音频文件选择先在 iPad 上提供。"
            },
            style = TextStyle(fontSize = 13.sp, color = MUTED),
        )
        Spacer(Modifier.height(14.dp))
        AudioTrackButton(
            text = "选择音频文件…",
            primary = true,
            enabled = pickSupported,
            onClick = onPick,
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = "支持系统能播放的音频（如 MP3、M4A、WAV）。",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
    }
}

/** 读谱时音频正在播放的紧凑条：不占整块页面，只保留暂停/继续与打开面板。 */
@Composable
internal fun ReaderAudioTrackMiniBar(
    playing: Boolean,
    positionMs: Int,
    durationMs: Int,
    onPlayPause: () -> Unit,
    onOpenPanel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(CARD)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BasicText(
            text = "伴奏 ${audioTrackClock(positionMs)} / ${audioTrackClock(durationMs)}",
            style = TextStyle(fontSize = 13.sp, color = MUTED),
            modifier = Modifier.padding(end = 4.dp),
        )
        AudioTrackButton(
            text = if (playing) "暂停伴奏" else "播放伴奏",
            primary = true,
            onClick = onPlayPause,
        )
        AudioTrackButton(text = "伴奏选项", onClick = onOpenPanel)
    }
}

/** 记录翻页时的顶部提示条；「完成记录」是唯一出口，避免误把录制状态留在后台。 */
@Composable
internal fun ReaderAudioTrackRecordBanner(
    pageIndex: Int,
    pageCount: Int,
    positionMs: Int,
    onFinish: () -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(max = 620.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(
                text = "正在记录翻页 · 第 ${pageIndex + 1} / $pageCount 页 · ${audioTrackClock(positionMs)}",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            AudioTrackButton(text = "完成记录", primary = true, onClick = onFinish)
        }
        BasicText(
            text = "按平时的速度翻到下一页，每个时刻都会记下；回翻不记录。",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun AudioTrackButton(
    text: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                when {
                    !enabled -> DISABLED_BG
                    primary -> ACCENT
                    else -> CONTROL_BG
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = text }
            .padding(horizontal = 14.dp, vertical = 8.dp),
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

private fun rateLabel(rate: Double): String = when {
    kotlin.math.abs(rate - 1.0) < 0.001 -> "1.0×"
    kotlin.math.abs(rate - 0.75) < 0.001 -> "0.75×"
    kotlin.math.abs(rate - 0.5) < 0.001 -> "0.5×"
    else -> "$rate×"
}
