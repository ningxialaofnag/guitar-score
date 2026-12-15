package com.guitarscore.app.tuner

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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.CARD
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.PanelCloseButton
import com.guitarscore.app.TOOL_AMBER
import com.guitarscore.app.TOOL_GREEN
import com.guitarscore.app.ToolPanelScrim
import com.guitarscore.app.audio.CaptureStatus
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 调音器浮层（T-0303 改版，2026-12-15 按用户反馈重做）。
 *
 * 设计目标（用户原话）：
 * - 不能单独占一页，看谱/演奏时也要能开；打开是一张浮层卡片，关掉回到原页面；
 * - 打开即收音，拨一根弦就自动亮出对应的"第几弦"，显示准不准；
 * - 六根弦从 1 弦到 6 弦全部常驻显示，不要求用户先记住/选择弦号；
 * - 去掉原来满屏的技术说明（采样率、分析耗时、原理段），只留读数与准/偏低/偏高。
 *
 * [demoCents] 只用于无头验收截图（--tuner-demo <cents>）：不启麦克风，构造一个固定读数；
 * 正常路径传 null，走 [TunerEngine] 的真实识别。
 */
@Composable
fun TunerPanel(onClose: () -> Unit, demoCents: Double? = null) {
    val engine = remember { TunerEngine() }
    var snapshot by remember { mutableStateOf(engine.snapshot()) }
    val demo = demoCents != null
    val demoReading: TunerReading? = remember(demoCents) {
        demoCents?.let { cents ->
            val target = StandardTuning.byNumber[3] ?: StandardTuning.strings.first()
            val frequency = target.frequencyHz * 2.0.pow(cents / 1200.0)
            TunerReading(
                frequencyHz = frequency,
                rawFrequencyHz = frequency,
                noteName = target.label,
                target = target,
                cents = cents,
                confidence = 0.95,
                automatic = true,
                inTune = abs(cents) <= 5.0,
                windowSize = 5,
            )
        }
    }

    LaunchedEffect(demo) {
        if (demo) return@LaunchedEffect
        engine.start()
        while (true) {
            snapshot = engine.snapshot()
            delay(80)
        }
    }
    DisposableEffect(Unit) {
        onDispose { engine.release() }
    }

    val reading = demoReading ?: snapshot.reading
    val status = snapshot.status
    val listening = demo || status == CaptureStatus.RUNNING || status == CaptureStatus.STARTING

    ToolPanelScrim(onDismiss = onClose, cardWidth = 560.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "调音器",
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
                                demo -> MUTED
                                status == CaptureStatus.RUNNING -> Color(0xFF2E7D32)
                                status == CaptureStatus.ERROR -> Color(0xFFB3261E)
                                else -> TOOL_AMBER
                            },
                        ),
                )
                Spacer(Modifier.size(6.dp))
                BasicText(
                    text = when {
                        demo -> "演示读数"
                        status == CaptureStatus.RUNNING -> "正在听"
                        status == CaptureStatus.STARTING -> "请求麦克风…"
                        status == CaptureStatus.ERROR -> "麦克风不可用"
                        else -> "准备中"
                    },
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            Spacer(Modifier.size(12.dp))
            PanelCloseButton(onClick = onClose)
        }

        Spacer(Modifier.height(18.dp))

        if (reading != null) {
            val cents = reading.cents.roundToInt()
            val advice = reading.advice()
            val (adviceText, adviceColor) = when (advice) {
                TuneAdvice.IN_TUNE -> "准了" to TOOL_GREEN
                TuneAdvice.FLAT -> "偏低 $cents 音分 · 调紧弦" to TOOL_AMBER
                TuneAdvice.SHARP -> "偏高 $cents 音分 · 调松弦" to TOOL_AMBER
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(
                    text = "第 ${reading.target.number} 弦 · ${reading.target.label}",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = adviceText,
                    style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = adviceColor),
                )
                Spacer(Modifier.height(14.dp))
                TunerMeter(cents = reading.cents, inTune = reading.inTune)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    text = "拨一下琴弦",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = when (status) {
                        CaptureStatus.STARTING -> "正在请求麦克风…"
                        CaptureStatus.RUNNING -> "正在自动识别第 1–6 弦"
                        CaptureStatus.ERROR -> snapshot.message ?: "无法打开麦克风"
                        else -> "正在准备麦克风…"
                    },
                    style = TextStyle(
                        fontSize = 14.sp,
                        color = if (status == CaptureStatus.ERROR) Color(0xFFB3261E) else MUTED,
                        textAlign = TextAlign.Center,
                    ),
                )
                if (status == CaptureStatus.ERROR) {
                    Spacer(Modifier.height(12.dp))
                    BasicText(
                        text = "重试",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ACCENT)
                            .clickable {
                                engine.start()
                                snapshot = engine.snapshot()
                            }
                            .padding(horizontal = 22.dp, vertical = 9.dp),
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White),
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // 六根弦常驻显示：1 弦 → 6 弦（一弦到六弦）。拨响哪根，那一格亮起。
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (number in 1..6) {
                val string = StandardTuning.byNumber[number] ?: continue
                val selected = reading != null && reading.target.number == number
                val inTune = selected && reading.inTune
                val background = when {
                    inTune -> TOOL_GREEN
                    selected -> TOOL_AMBER
                    else -> DISABLED_BG
                }
                val foreground = if (selected) Color.White else INK
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(background)
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        text = "$number 弦",
                        style = TextStyle(fontSize = 11.sp, color = if (selected) Color.White.copy(alpha = 0.9f) else MUTED),
                    )
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = string.label.take(1),
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = foreground),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = "自动识别弦号，不用手动选弦。",
            modifier = Modifier.fillMaxWidth(),
            style = TextStyle(fontSize = 11.sp, color = MUTED, textAlign = TextAlign.Center),
        )
    }
}

/**
 * 调音指针：中间绿色带是 ±5 音分"准"区，两侧是偏低/偏高；指针按 ±50 音分线性映射。
 */
@Composable
private fun TunerMeter(cents: Double, inTune: Boolean) {
    val clamped = (cents / 50.0).coerceIn(-1.0, 1.0).toFloat()
    val pointerColor = when {
        inTune -> TOOL_GREEN
        cents < 0.0 -> TOOL_AMBER
        else -> Color(0xFFB3261E)
    }
    Column(Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier.fillMaxWidth().height(62.dp),
        ) {
            val midY = size.height / 2f
            val left = 12f
            val right = size.width - 12f
            val center = (left + right) / 2f
            val half = (right - left) / 2f
            // 底轨
            drawRoundRect(
                color = DISABLED_BG,
                topLeft = Offset(left, midY - 3.dp.toPx()),
                size = Size(right - left, 6.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
            )
            // ±5 音分的绿色准区
            val inTuneHalf = half * (5f / 50f)
            drawRoundRect(
                color = TOOL_GREEN.copy(alpha = 0.22f),
                topLeft = Offset(center - inTuneHalf, midY - 22.dp.toPx()),
                size = Size(inTuneHalf * 2f, 44.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
            )
            // 刻度
            for (i in -2..2) {
                val x = center + half * (i / 2f)
                val tick = if (i == 0) 14.dp.toPx() else 8.dp.toPx()
                drawLine(
                    color = if (i == 0) ACCENT else Color(0xFFB8B0A0),
                    start = Offset(x, midY - tick),
                    end = Offset(x, midY + tick),
                    strokeWidth = if (i == 0) 2.5.dp.toPx() else 1.5.dp.toPx(),
                )
            }
            // 指针
            val x = center + half * clamped
            drawLine(
                color = pointerColor,
                start = Offset(x, midY - 26.dp.toPx()),
                end = Offset(x, midY + 26.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
            )
            drawCircle(pointerColor, radius = 6.dp.toPx(), center = Offset(x, midY))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(text = "偏低", style = TextStyle(fontSize = 11.sp, color = MUTED))
            BasicText(text = "准", style = TextStyle(fontSize = 11.sp, color = MUTED))
            BasicText(text = "偏高", style = TextStyle(fontSize = 11.sp, color = MUTED))
        }
    }
}
