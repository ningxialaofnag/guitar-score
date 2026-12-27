package com.guitarscore.app.metronome

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.CARD
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.DISABLED_FG
import com.guitarscore.app.ERROR
import com.guitarscore.app.ERROR_FILL
import com.guitarscore.app.METRONOME_ACTIVE_MINOR
import com.guitarscore.app.METRONOME_IDLE
import com.guitarscore.app.METRONOME_IDLE_DOWN
import com.guitarscore.app.ON_ACCENT
import com.guitarscore.app.SUCCESS_FILL
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.PanelCloseButton
import com.guitarscore.app.TOOL_AMBER
import com.guitarscore.app.TOOL_GREEN
import com.guitarscore.app.ToolPanelScrim
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * 节拍器浮层（T-0303 改版，2026-12-15 按用户反馈重做）。
 *
 * 不再独占一整页：浮层盖在当前页面（曲库/看谱/演奏）上，改好速度点「开始」后浮层收起，
 * 工具栏上的节拍器图标变绿并继续走拍；"后台运行"由 App 根部的状态保持，
 * 不随当前屏幕销毁。再点绿色图标会打开同一浮层改速或停止。
 *
 * 音频时钟与旧版一致：一小节循环 PCM 交给平台采样级循环播放，节拍高亮读音频时钟
 * （[MetronomeBeat]），不是用 UI 定时器"每隔 N 毫秒响一下"。
 */
@Composable
fun MetronomePanel(
    spec: MetronomeSpec,
    running: Boolean,
    active: Boolean,
    beat: MetronomeBeat?,
    error: String?,
    onSpecChange: (MetronomeSpec) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    /** R95：从曲谱打开时，显示这首自己的节拍器记忆与可重新采用的曲谱标注。 */
    scoreContext: MetronomeScoreContext? = null,
) {
    var startedHere by remember { mutableStateOf(false) }
    // R37：常用拍号常驻，其余拍号收进「更多」；展开后点选任一拍号即收起。
    var showAllBeats by remember { mutableStateOf(false) }
    val tap = remember { TapTempo() }
    val clockStart = remember { TimeSource.Monotonic.markNow() }

    // 在浮层里点「开始」：音频真正起来（active）后自动收起浮层，用户看到的是绿色图标。
    // 若音频失败（error），浮层留着显示原因，不假装已经在响。
    LaunchedEffect(active, error) {
        if (startedHere && active) {
            startedHere = false
            onClose()
        } else if (error != null) {
            startedHere = false
        }
    }

    fun update(transform: (MetronomeSpec) -> MetronomeSpec) {
        val next = transform(spec)
        if (next != spec) onSpecChange(next)
    }

    ToolPanelScrim(onDismiss = onClose, cardWidth = 580.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "节拍器",
                style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK),
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                active -> TOOL_GREEN
                                running -> TOOL_AMBER
                                else -> MUTED.copy(alpha = 0.5f)
                            },
                        ),
                )
                Spacer(Modifier.size(6.dp))
                BasicText(
                    text = when {
                        active -> "运行中"
                        running -> "启动中…"
                        else -> "未开始"
                    },
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            Spacer(Modifier.size(12.dp))
            PanelCloseButton(onClick = onClose)
        }

        Spacer(Modifier.height(14.dp))

        if (scoreContext != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicText(
                    text = "《${scoreContext.title}》· 节拍器设置单独保存",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                val opening = scoreContext.opening
                if (opening.hasAny) {
                    val summary = opening.summaryText()
                    val applied = opening.matches(spec)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = "曲谱标注：$summary",
                            style = TextStyle(fontSize = 13.sp, color = INK),
                        )
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            text = if (applied) "已采用" else "用这组",
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (applied) ACCENT else DISABLED_BG)
                                .clickable(role = Role.Button) {
                                    update { opening.applyTo(it) }
                                }
                                .semantics {
                                    selected = applied
                                    contentDescription = "用曲谱标注：$summary"
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            style = TextStyle(
                                fontSize = 13.sp,
                                color = if (applied) ON_ACCENT else ACCENT,
                            ),
                        )
                    }
                } else {
                    BasicText(
                        text = "这首谱没有标注速度或拍号，先沿用上次设置；改过的数值仍会记给这首。",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundStepButton("−", enabled = spec.bpm > MetronomeSpec.MIN_BPM) {
                    update { it.copy(bpm = (it.bpm - 1).coerceAtLeast(MetronomeSpec.MIN_BPM)) }
                }
                Spacer(Modifier.width(28.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        text = "${spec.bpm}",
                        style = TextStyle(fontSize = 70.sp, fontWeight = FontWeight.Bold, color = INK),
                    )
                    BasicText(
                        text = "BPM",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.width(28.dp))
                RoundStepButton("+", enabled = spec.bpm < MetronomeSpec.MAX_BPM) {
                    update { it.copy(bpm = (it.bpm + 1).coerceAtMost(MetronomeSpec.MAX_BPM)) }
                }
            }

            Spacer(Modifier.height(10.dp))
            TempoSlider(
                bpm = spec.bpm,
                onChange = { value -> update { it.copy(bpm = value.coerceIn(MetronomeSpec.MIN_BPM, MetronomeSpec.MAX_BPM)) } },
            )
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText(text = "${MetronomeSpec.MIN_BPM}", style = TextStyle(fontSize = 11.sp, color = MUTED))
                BasicText(text = "${MetronomeSpec.MAX_BPM}", style = TextStyle(fontSize = 11.sp, color = MUTED))
            }

            // R37：常用练习速度一步到位，不必从 100 连续点减号或精拖滑块。
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(text = "常用速度", style = TextStyle(fontSize = 13.sp, color = MUTED))
                Spacer(Modifier.width(10.dp))
                for (preset in METRONOME_COMMON_TEMPOS) {
                    ChoiceChip(label = "$preset", selected = spec.bpm == preset) {
                        update { it.copy(bpm = preset) }
                    }
                    Spacer(Modifier.width(6.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            // 拍点：运行中按音频时钟高亮当前拍；停止时全部为暗点。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val currentBeat = if (active) beat?.beatIndex else null
                for (index in 0 until spec.beatsPerBar) {
                    val isDownbeat = index == 0 && spec.accentFirstBeat
                    val isActive = currentBeat == index
                    val diameter = if (isDownbeat) 20.dp else 15.dp
                    val color = when {
                        isActive -> if (isDownbeat) ACCENT else METRONOME_ACTIVE_MINOR
                        else -> if (isDownbeat) METRONOME_IDLE_DOWN else METRONOME_IDLE
                    }
                    Box(
                        modifier = Modifier
                            .size(diameter)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = "Tap 测速",
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(DISABLED_BG)
                    .clickable {
                        // 旧版每次新建 markNow() 再 elapsedNow()，读数恒接近 0、Tap 永远不出速度；
                        // 这里改为从浮层/页面打开时起的同一个单调时钟取秒数。
                        val now = clockStart.elapsedNow().inWholeMicroseconds / 1_000_000.0
                        tap.tap(now)?.let { tappedBpm ->
                            update { it.copy(bpm = tappedBpm.coerceIn(MetronomeSpec.MIN_BPM, MetronomeSpec.MAX_BPM)) }
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                style = TextStyle(fontSize = 13.sp, color = ACCENT),
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(text = "每小节", style = TextStyle(fontSize = 14.sp, color = INK))
            Spacer(Modifier.width(10.dp))
            for (n in METRONOME_COMMON_BEATS) {
                ChoiceChip(label = "$n", selected = spec.beatsPerBar == n) {
                    update { it.copy(beatsPerBar = n) }
                    showAllBeats = false
                }
                Spacer(Modifier.width(6.dp))
            }
            ChoiceChip(
                label = when {
                    showAllBeats -> "收起"
                    spec.beatsPerBar in METRONOME_COMMON_BEATS -> "更多"
                    else -> "${spec.beatsPerBar} 拍"
                },
                selected = showAllBeats || spec.beatsPerBar !in METRONOME_COMMON_BEATS,
            ) {
                showAllBeats = !showAllBeats
            }
        }
        if (showAllBeats) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (n in METRONOME_MORE_BEATS) {
                    ChoiceChip(label = "$n", selected = spec.beatsPerBar == n) {
                        update { it.copy(beatsPerBar = n) }
                        showAllBeats = false
                    }
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(text = "细分", style = TextStyle(fontSize = 14.sp, color = INK))
            Spacer(Modifier.width(10.dp))
            for ((value, label) in listOf(1 to "四分", 2 to "八分", 3 to "三连", 4 to "十六分")) {
                ChoiceChip(label = label, selected = spec.subdivision == value) {
                    update { it.copy(subdivision = value) }
                }
                Spacer(Modifier.width(6.dp))
            }
            Spacer(Modifier.width(4.dp))
            ChoiceChip(label = "首拍重音${if (spec.accentFirstBeat) "开" else "关"}", selected = spec.accentFirstBeat) {
                update { it.copy(accentFirstBeat = !it.accentFirstBeat) }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = error,
                style = TextStyle(fontSize = 13.sp, color = ERROR),
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            val busy = startedHere && !active
            BasicText(
                text = when {
                    running -> "停止"
                    busy -> "启动中…"
                    else -> "开始"
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            running -> ERROR_FILL
                            busy -> DISABLED_BG
                            else -> SUCCESS_FILL
                        },
                    )
                    .clickable(enabled = !busy) {
                        if (running) {
                            startedHere = false
                            onStop()
                        } else {
                            startedHere = true
                            onStart()
                        }
                    }
                    .padding(horizontal = 28.dp, vertical = 11.dp),
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    // 开始/停止按钮底是固定饱和的绿/红，深浅主题都用白字；ON_ACCENT 的深色字只给金色强调底。
                    color = if (busy) DISABLED_FG else Color.White,
                ),
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "点「开始」后浮层收起并继续走拍；再点绿色图标可改速或停止。",
            modifier = Modifier.fillMaxWidth(),
            style = TextStyle(fontSize = 11.sp, color = MUTED, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        )
    }
}

/** 20–300 BPM 的拖动/点选速度条。 */
@Composable
private fun TempoSlider(bpm: Int, onChange: (Int) -> Unit) {
    val currentOnChange by rememberUpdatedState(onChange)
    var width by remember { mutableStateOf(1) }
    fun bpmAt(x: Float): Int {
        val fraction = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
        return (MetronomeSpec.MIN_BPM + fraction * (MetronomeSpec.MAX_BPM - MetronomeSpec.MIN_BPM)).roundToInt()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .onSizeChanged { width = it.width }
            .pointerInput(Unit) {
                detectTapGestures { offset -> currentOnChange(bpmAt(offset.x)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    currentOnChange(bpmAt(change.position.x))
                }
            },
    ) {
        val trackColor = DISABLED_BG
        val accentColor = ACCENT
        val cardColor = CARD
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            val midY = size.height / 2f
            val trackHeight = 7.dp.toPx()
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, midY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f),
            )
            val fraction = ((bpm - MetronomeSpec.MIN_BPM).toFloat() /
                (MetronomeSpec.MAX_BPM - MetronomeSpec.MIN_BPM)).coerceIn(0f, 1f)
            val x = size.width * fraction
            if (x > 0f) {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(0f, midY - trackHeight / 2f),
                    size = Size(x, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f),
                )
            }
            drawCircle(cardColor, radius = 13.dp.toPx(), center = Offset(x, midY))
            drawCircle(accentColor, radius = 9.dp.toPx(), center = Offset(x, midY))
        }
    }
}

@Composable
private fun RoundStepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (enabled) DISABLED_BG else DISABLED_BG.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) INK else DISABLED_FG),
        )
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) ACCENT else DISABLED_BG)
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        style = TextStyle(fontSize = 13.sp, color = if (selected) ON_ACCENT else INK),
    )
}
