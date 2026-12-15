package com.guitarscore.app.tuner

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.CARD
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.PAPER
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 调音器界面（T-0303 工具）：6 根弦逐个调。
 *
 * 操作：点「开始调音」，拨要调的弦；默认自动选最近的一根弦，也可以先点弦号锁定
 * （自动选弦在弦很松/很紧时会跳到邻近弦，锁定后不猜）。指针落在 ±5 音分内且连续
 * 2 帧稳定时显示「准了」。
 */
@Composable
fun TunerScreen(onBack: () -> Unit) {
    val engine = remember { TunerEngine() }
    var snapshot by remember { mutableStateOf(engine.snapshot()) }
    var targetNumber by remember { mutableStateOf<Int?>(null) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            snapshot = engine.snapshot()
            val status = snapshot.status
            running = status == CaptureStatus.RUNNING ||
                status == CaptureStatus.STARTING
            delay(80)
        }
    }
    DisposableEffect(Unit) {
        onDispose { engine.release() }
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
                text = "调音器",
                style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK),
            )
            Spacer(Modifier.weight(1f))
            ActionButton(
                label = when {
                    !running -> "开始调音"
                    else -> "停止"
                },
                active = !running,
                onClick = {
                    if (running) engine.stop() else engine.start()
                    snapshot = engine.snapshot()
                    val s = snapshot.status
                    running = s == CaptureStatus.RUNNING ||
                        s == CaptureStatus.STARTING
                },
            )
        }
        Spacer(Modifier.height(16.dp))

        // 选弦：自动 / 6 E2 / 5 A2 / 4 D3 / 3 G3 / 2 B3 / 1 E4
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectChip("自动", selected = targetNumber == null) {
                targetNumber = null
                engine.setTarget(null)
            }
            for (string in StandardTuning.strings) {
                Spacer(Modifier.width(8.dp))
                SelectChip(
                    "${string.number} ${string.label}",
                    selected = targetNumber == string.number,
                ) {
                    targetNumber = string.number
                    engine.setTarget(string.number)
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        // 主读数卡片
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .padding(horizontal = 26.dp, vertical = 22.dp),
        ) {
            val reading = snapshot.reading
            val targetLabel = when {
                targetNumber != null -> {
                    val s = StandardTuning.byNumber[targetNumber]
                    "锁定第 ${s?.number} 弦（${s?.label}，${s?.frequencyHz?.let { hz(it) }}）"
                }
                else -> "自动选弦"
            }
            BasicText(text = targetLabel, style = TextStyle(fontSize = 13.sp, color = MUTED))
            Spacer(Modifier.height(6.dp))
            if (reading == null) {
                BasicText(
                    text = when (snapshot.status) {
                        CaptureStatus.RUNNING -> "正在听… 拨一下要调的弦"
                        CaptureStatus.STARTING -> "正在请求麦克风…"
                        CaptureStatus.ERROR -> "无法调音"
                        else -> "点右上角「开始调音」，然后拨要调的弦"
                    },
                    style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                if (snapshot.status == CaptureStatus.ERROR && snapshot.message != null) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = snapshot.message.orEmpty(),
                        style = TextStyle(fontSize = 14.sp, color = Color(0xFFB3261E)),
                    )
                }
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = "当前环境没有检测到稳定音高。调音器会和校准共用同一套降噪：直流阻断 + " +
                        "55 Hz 高通 + 自适应噪声门，再交给概率 YIN 做音高检测。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(
                        text = reading.noteName,
                        style = TextStyle(fontSize = 54.sp, fontWeight = FontWeight.Bold, color = INK),
                    )
                    Spacer(Modifier.width(18.dp))
                    Column {
                        BasicText(
                            text = "${hz(reading.frequencyHz)} · 置信度 ${(reading.confidence * 100).roundToInt()}%",
                            style = TextStyle(fontSize = 15.sp, color = MUTED),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = when (reading.advice()) {
                                TuneAdvice.IN_TUNE -> "准了（±5 音分内，稳定 ${reading.windowSize} 帧）"
                                TuneAdvice.FLAT -> "偏低 ${abs(reading.cents).roundToInt()} 音分 —— 调紧（往高处调）"
                                TuneAdvice.SHARP -> "偏高 ${abs(reading.cents).roundToInt()} 音分 —— 调松（往低处调）"
                            },
                            style = TextStyle(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when (reading.advice()) {
                                    TuneAdvice.IN_TUNE -> Color(0xFF2E7D32)
                                    else -> Color(0xFFB06A00)
                                },
                            ),
                        )
                    }
                }
                if (!reading.automatic) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = "目标 ${reading.target.number} 弦 ${reading.target.label}（${hz(reading.target.frequencyHz)}）· " +
                            "${signedCents(reading.cents)} 音分",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = "最近弦 ${reading.target.number} 弦 ${reading.target.label}（${hz(reading.target.frequencyHz)}）· " +
                            "${signedCents(reading.cents)} 音分",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.height(14.dp))
                TunerDial(cents = reading.cents, inTune = reading.inTune)
            }
        }
        Spacer(Modifier.height(16.dp))

        // 采集状态
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CARD)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "输入电平 ${db(snapshot.level.rmsDbfs)} · 噪声底 ${db(snapshot.noiseFloorDbfs)} · " +
                    "分析 ${snapshot.analyses} 次 / 检出 ${snapshot.detections} 次 · " +
                    "每窗 ${twoDecimals(snapshot.lastAnalysisMillis)} ms",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "原理：持续取 90 ms 窗、每 60 ms 重算一次，概率 YIN（累积均值归一化差函数 + " +
                "抛物线插值 + 频域谐波校验）给出频率；最近 5 帧取中位数再算音分，±5 音分且连续 2 帧才判「准了」。",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
    }
}

@Composable
private fun TunerDial(cents: Double, inTune: Boolean) {
    val clamped = (cents / 50.0).coerceIn(-1.0, 1.0)
    val color = when {
        inTune -> Color(0xFF2E7D32)
        cents < 0.0 -> Color(0xFFB06A00)
        else -> Color(0xFFB3261E)
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp),
    ) {
        val midY = size.height / 2f
        val left = 16f
        val right = size.width - 16f
        val center = (left + right) / 2f
        // 基线与刻度：±50、±25、0 音分
        drawLine(Color(0xFFD8D0C2), Offset(left, midY), Offset(right, midY), strokeWidth = 3f)
        for (i in -2..2) {
            val x = center + (right - left) / 2f * (i / 2f)
            val tick = if (i == 0) 18f else 12f
            drawLine(
                color = if (i == 0) ACCENT else Color(0xFFB8B0A0),
                start = Offset(x, midY - tick),
                end = Offset(x, midY + tick),
                strokeWidth = if (i == 0) 4f else 2f,
            )
        }
        // 准区间（±5 音分）的浅绿色带
        val inTuneHalf = (right - left) / 2f * (5f / 50f)
        drawRect(
            color = Color(0x552E7D32),
            topLeft = Offset(center - inTuneHalf, midY - 26f),
            size = androidx.compose.ui.geometry.Size(inTuneHalf * 2f, 52f),
        )
        // 指针
        val needleX = center + (right - left) / 2f * clamped.toFloat()
        drawLine(color, Offset(needleX, midY - 30f), Offset(needleX, midY + 30f), strokeWidth = 6f)
        drawCircle(color, radius = 8f, center = Offset(needleX, midY))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(text = "低 −50", style = TextStyle(fontSize = 11.sp, color = MUTED))
        BasicText(text = "0", style = TextStyle(fontSize = 11.sp, color = MUTED))
        BasicText(text = "高 +50", style = TextStyle(fontSize = 11.sp, color = MUTED))
    }
}

@Composable
private fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit) {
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

@Composable
private fun ActionButton(label: String, active: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) ACCENT else DISABLED_BG)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        style = TextStyle(fontSize = 14.sp, color = if (active) Color.White else ACCENT),
    )
}

private fun hz(value: Double): String = "${((value * 10).roundToInt() / 10.0)} Hz"

private fun db(value: Double): String = if (value <= -119.0) "−∞ dBFS" else "${value.roundToInt()} dBFS"

private fun signedCents(value: Double): String {
    val rounded = value.roundToInt()
    return if (rounded > 0) "+$rounded" else "$rounded"
}

/** 两位小数（Kotlin common 没有 String.format，手工拼）。 */
private fun twoDecimals(value: Double): String {
    val hundredths = (value * 100.0).roundToInt()
    val sign = if (hundredths < 0) "-" else ""
    val absValue = abs(hundredths)
    val whole = absValue / 100
    val frac = absValue % 100
    return "$sign$whole.${if (frac < 10) "0$frac" else frac.toString()}"
}
