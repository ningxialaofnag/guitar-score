package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.performance.PerformanceDocument
import com.guitarscore.app.performance.PerformanceKeyHub
import com.guitarscore.app.performance.applyPedalAction
import com.guitarscore.ui.PerformanceScoreView
import com.guitarscore.ui.performance.PerformanceRunState
import com.guitarscore.ui.performance.PerformanceViewRules

/**
 * 演奏模式屏幕（T-0402）：按行放大 + 自动推进 + 踏板/键盘 + 常亮 + 防误触锁定。
 *
 * 视图本身（[PerformanceScoreView]）只认识 `LayoutResult` 与 `PerformanceSession`；
 * 这里补上外壳该做的事：
 * - 进入时打开屏幕常亮，退出恢复；
 * - 把硬件键盘/蓝牙踏板按键（经 Swift 宿主 → [PerformanceKeyHub]）交给会话；
 * - 提供「锁定防误触」：锁住后触摸不翻行、控制条隐藏，只有长按解锁点能恢复；
 *   踏板不受影响（锁的是手，不是脚）。
 */
@Composable
internal fun PerformanceScreen(
    entry: LibraryEntry,
    performance: PerformanceDocument,
    initialLocked: Boolean = false,
    metronomeRunning: Boolean = false,
    showTabRhythm: Boolean = true,
    keepAwakeEnabled: Boolean = false,
    onOpenTuner: () -> Unit = {},
    onOpenMetronome: () -> Unit = {},
    onExit: () -> Unit,
) {
    val session = remember(performance) { performance.newSession() }
    var locked by remember(performance) { mutableStateOf(initialLocked) }
    val dark = AppColors.dark
    val scoreRules = scoreRulesFor(dark, showTabRhythm)
    val scorePaper = Color(scoreRules.paper)
    // 读 snapshot state：行号/运行状态变化时只重组控制条，不重排谱面。
    val currentRow = session.current_row
    val runState = session.run_state
    val rowCount = performance.rowCount

    // 常亮：演奏时双手在琴上，不能被系统自动锁屏打断。
    DisposableEffect(Unit) {
        setKeepScreenOn(true)
        // 退出演奏时如果设置里的「屏幕常亮」还开着，不能把它一起关掉。
        onDispose { setKeepScreenOn(keepAwakeEnabled) }
    }

    // 硬件踏板/键盘 → 当前演奏会话。锁定防误触期间踏板仍然有效。
    // 用独立的 owner 清自己的注册，避免 Compose 切去看谱页时旧的 onDispose 把新处理器清掉。
    val keyOwner = remember(session) { Any() }
    DisposableEffect(session) {
        PerformanceKeyHub.install(keyOwner) { action -> applyPedalAction(session, action) }
        onDispose { PerformanceKeyHub.clear(keyOwner) }
    }

    // 锁住时关闭「点谱面 = 下一行」，防止手掌/手腕误碰翻页。
    val viewRules = remember(locked, dark) {
        // 深色的淡出层必须盖暗纸；沿用白纸色会把上下行“洗”出一块白雾。
        (if (dark) PerformanceViewRules.DARK else PerformanceViewRules.DEFAULT)
            .copy(tap_to_advance = !locked)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        PerformanceScoreView(
            layout = performance.layout,
            session = session,
            modifier = Modifier.matchParentSize(),
            rules = viewRules,
            renderRules = scoreRules,
            background = scorePaper,
            rowSystemIndices = performance.rowSystemIndices,
        )

        if (locked) {
            // 只留一个长按解锁点：单击无效，必须按住约半秒，避免误触解锁。
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                BasicText(
                    text = "已锁定 · 长按解锁",
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (dark) Color(0xE623211D) else Color(0xCC2B2A26))
                        .pointerInput(Unit) {
                            detectTapGestures(onLongPress = { locked = false })
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = TextStyle(fontSize = 12.sp, color = if (dark) INK else Color.White),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PerformanceChip(label = "‹ 退出", dark = false, onClick = onExit)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val repeatNote = if (rowCount > performance.layout.system_count) " · 含反复" else ""
                    BasicText(
                        text = entry.title,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = "第 ${currentRow + 1} / $rowCount 行$repeatNote" + when (runState) {
                            PerformanceRunState.PLAYING -> " · 自动推进中"
                            PerformanceRunState.PAUSED -> " · 自动已暂停"
                            PerformanceRunState.FINISHED -> " · 已到末行"
                        },
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.width(10.dp))
                TunerIconButton(onClick = onOpenTuner)
                Spacer(Modifier.width(8.dp))
                MetronomeIconButton(running = metronomeRunning, onClick = onOpenMetronome)
                Spacer(Modifier.width(10.dp))
                PerformanceChip(label = "锁定防误触", dark = true, onClick = { locked = true })
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PerformanceChip(label = "上一行", dark = false, enabled = currentRow > 0) {
                        session.previousManual()
                    }
                    Spacer(Modifier.width(10.dp))
                    PerformanceChip(label = "下一行", dark = false, enabled = currentRow < rowCount - 1) {
                        session.onPedalPress()
                    }
                    Spacer(Modifier.width(10.dp))
                    PerformanceChip(
                        label = if (runState == PerformanceRunState.PAUSED) "继续自动" else "暂停自动",
                        dark = true,
                        enabled = runState != PerformanceRunState.FINISHED,
                    ) {
                        when (runState) {
                            PerformanceRunState.PLAYING -> session.pause()
                            PerformanceRunState.PAUSED -> session.resume()
                            PerformanceRunState.FINISHED -> Unit
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "也可以用翻页踏板，或轻点谱面翻到下一行",
                    style = TextStyle(fontSize = 11.sp, color = MUTED),
                )
            }
        }
    }
}

@Composable
private fun PerformanceChip(label: String, dark: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val background = when {
        !enabled -> DISABLED_BG
        dark -> ACCENT
        else -> CARD
    }
    val foreground = when {
        !enabled -> DISABLED_FG
        dark -> ON_ACCENT
        else -> ACCENT
    }
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(fontSize = 14.sp, color = foreground),
    )
}
