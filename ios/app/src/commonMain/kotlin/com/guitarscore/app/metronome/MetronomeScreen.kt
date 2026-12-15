package com.guitarscore.app.metronome

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.CARD
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.DISABLED_FG
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.PAPER
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

/**
 * 节拍器界面（T-0303 工具）。
 *
 * 时间轴不靠 UI 定时器「每隔 N 毫秒响一下」：每一小节的点击（正拍 1 kHz / 首拍重音
 * 1.5 kHz / 细分更轻）都烘焙在一段可无缝循环的 PCM 里，交给平台采样级循环播放；
 * 界面每帧按音频时钟的位置高亮当前拍。所以听和看来自同一个时钟，锁屏/调度延迟
 * 也不会让拍漂移。
 */
@Composable
fun MetronomeScreen(initialRunning: Boolean = false, onBack: () -> Unit) {
    var bpm by remember { mutableStateOf(100) }
    var beatsPerBar by remember { mutableStateOf(4) }
    var subdivision by remember { mutableStateOf(1) }
    var accentFirst by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(initialRunning) }
    var audioError by remember { mutableStateOf<String?>(null) }
    var beat by remember { mutableStateOf<MetronomeBeat?>(null) }
    val audio = remember { createMetronomeAudio() }
    val tap = remember { TapTempo() }

    val spec = MetronomeSpec(
        bpm = bpm,
        beatsPerBar = beatsPerBar,
        subdivision = subdivision,
        accentFirstBeat = accentFirst,
    )

    DisposableEffect(Unit) {
        onDispose { audio.release() }
    }

    LaunchedEffect(running, spec) {
        if (!running) {
            beat = null
            return@LaunchedEffect
        }
        try {
            val loaded = audio.loadWav(ClickTrack.wav(spec))
            val started = loaded && audio.play()
            audioError = if (started) null else "音频输出不可用（模拟器无音频设备时也会这样）"
            if (!started) {
                running = false
                return@LaunchedEffect
            }
            while (true) {
                beat = metronomeBeatAt(spec, audio.positionSeconds)
                delay(16)
            }
        } finally {
            audio.stop()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "‹ 曲库",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DISABLED_BG)
                    .clickable(onClick = onBack)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                style = TextStyle(fontSize = 15.sp, color = ACCENT),
            )
            Spacer(Modifier.width(16.dp))
            BasicText(
                text = "节拍器",
                style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK),
            )
            Spacer(Modifier.weight(1f))
            BasicText(
                text = if (running) "停止" else "开始",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (running) Color(0xFFB3261E) else ACCENT)
                    .clickable { running = !running }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White),
            )
        }

        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(
                        text = "$bpm",
                        style = TextStyle(fontSize = 88.sp, fontWeight = FontWeight.Bold, color = INK),
                    )
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        text = "BPM",
                        modifier = Modifier.padding(bottom = 18.dp),
                        style = TextStyle(fontSize = 20.sp, color = MUTED),
                    )
                }
                BasicText(
                    text = "每小节 $beatsPerBar 拍 · " + when (subdivision) {
                        1 -> "四分音符"
                        2 -> "八分音符"
                        3 -> "三连音"
                        else -> "十六分音符"
                    } + " · 首拍重音${if (accentFirst) "开" else "关"}",
                    style = TextStyle(fontSize = 14.sp, color = MUTED),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Row {
                    StepButton("−10", enabled = bpm > MetronomeSpec.MIN_BPM) { bpm = (bpm - 10).coerceAtLeast(MetronomeSpec.MIN_BPM) }
                    Spacer(Modifier.width(8.dp))
                    StepButton("−1", enabled = bpm > MetronomeSpec.MIN_BPM) { bpm = (bpm - 1).coerceAtLeast(MetronomeSpec.MIN_BPM) }
                    Spacer(Modifier.width(8.dp))
                    StepButton("+1", enabled = bpm < MetronomeSpec.MAX_BPM) { bpm = (bpm + 1).coerceAtMost(MetronomeSpec.MAX_BPM) }
                    Spacer(Modifier.width(8.dp))
                    StepButton("+10", enabled = bpm < MetronomeSpec.MAX_BPM) { bpm = (bpm + 10).coerceAtMost(MetronomeSpec.MAX_BPM) }
                }
                Spacer(Modifier.height(10.dp))
                StepButton("Tap 测速", enabled = true) {
                    val now = TimeSource.Monotonic.markNow().elapsedNow().inWholeMicroseconds / 1_000_000.0
                    tap.tap(now)?.let { bpm = it }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // 拍点指示：每拍一个圆点，重音拍更大更深；当前拍高亮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .padding(horizontal = 24.dp, vertical = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val current = beat?.beatIndex
            for (index in 0 until beatsPerBar) {
                val isActive = running && current == index
                val isDownbeat = index == 0 && accentFirst
                val diameter = if (isDownbeat) 44.dp else 32.dp
                val color = when {
                    isActive -> if (isDownbeat) ACCENT else Color(0xFF5B4A37)
                    else -> if (isDownbeat) Color(0xFFD8CBB6) else Color(0xFFE7E0D2)
                }
                Spacer(
                    Modifier
                        .size(diameter)
                        .clip(CircleShape)
                        .background(color),
                )
                if (index != beatsPerBar - 1) Spacer(Modifier.width(14.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = when {
                audioError != null -> audioError.orEmpty()
                running && beat != null -> "第 ${(beat?.beatIndex ?: 0) + 1} / $beatsPerBar 拍" +
                    if (beat?.subdivisionIndex != 0) " · 细分 ${beat?.subdivisionIndex}" else ""
                running -> "准备中…"
                else -> "点「开始」出声；点击烘焙在一小节的循环音频里，按音频时钟高亮当前拍"
            },
            style = TextStyle(
                fontSize = 13.sp,
                color = if (audioError != null) Color(0xFFB3261E) else MUTED,
            ),
        )

        Spacer(Modifier.height(22.dp))

        // 每小节拍数
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(text = "每小节拍数", style = TextStyle(fontSize = 15.sp, color = INK))
            Spacer(Modifier.width(14.dp))
            for (n in listOf(2, 3, 4, 5, 6, 8, 12)) {
                SelectChip2("$n", selected = beatsPerBar == n) { beatsPerBar = n }
                Spacer(Modifier.width(8.dp))
            }
        }
        Spacer(Modifier.height(14.dp))

        // 细分
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(text = "细分", style = TextStyle(fontSize = 15.sp, color = INK))
            Spacer(Modifier.width(14.dp))
            SelectChip2("四分", selected = subdivision == 1) { subdivision = 1 }
            Spacer(Modifier.width(8.dp))
            SelectChip2("八分", selected = subdivision == 2) { subdivision = 2 }
            Spacer(Modifier.width(8.dp))
            SelectChip2("三连", selected = subdivision == 3) { subdivision = 3 }
            Spacer(Modifier.width(8.dp))
            SelectChip2("十六分", selected = subdivision == 4) { subdivision = 4 }
            Spacer(Modifier.width(18.dp))
            SelectChip2("首拍重音", selected = accentFirst) { accentFirst = !accentFirst }
        }

        Spacer(Modifier.height(22.dp))
        BasicText(
            text = "原理：每小节生成一段循环 WAV（正拍 1 kHz、重音 1.5 kHz 幅度 ×1.5、细分更轻更短），" +
                "iOS 用 AVAudioPlayer 无缝循环、安卓用 AudioTrack 静态模式 setLoopPoints 循环；" +
                "拍与拍之间是精确的采样间隔，不由应用定时器触发，所以不会漂拍。Tap 测速取最近 8 个间隔的中位数。",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) DISABLED_BG else DISABLED_BG.copy(alpha = 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        style = TextStyle(fontSize = 15.sp, color = if (enabled) INK else DISABLED_FG),
    )
}

@Composable
private fun SelectChip2(label: String, selected: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) ACCENT else DISABLED_BG)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        style = TextStyle(fontSize = 14.sp, color = if (selected) Color.White else INK),
    )
}
