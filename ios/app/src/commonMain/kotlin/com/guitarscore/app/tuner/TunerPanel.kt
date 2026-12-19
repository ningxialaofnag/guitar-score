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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.AppColors
import com.guitarscore.app.CARD
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.ERROR
import com.guitarscore.app.SUCCESS
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.ON_ACCENT
import com.guitarscore.app.PanelCloseButton
import com.guitarscore.app.TOOL_AMBER
import com.guitarscore.app.TOOL_GREEN
import com.guitarscore.app.ToolPanelScrim
import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.ui.render.ComposeRenderTarget
import com.guitarscore.ui.render.FontFace
import com.guitarscore.ui.render.MusicFont
import com.guitarscore.ui.render.RenderTarget
import com.guitarscore.ui.render.Smufl
import com.guitarscore.ui.render.rememberMusicFont
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 弦列顺序（用户 2026-12-15 再纠正）：一弦在最上面，六弦在最下面；音名 E B G D A E。
 * 单独成常量，便于测试守住"1 上 → 6 下"的展示顺序，别再被写成横排/倒序。
 */
internal val TUNER_STRING_ORDER: List<Int> = listOf(1, 2, 3, 4, 5, 6)

/**
 * 调音器浮层（T-0303 改版，2026-12-15 按用户反馈重做）。
 *
 * 设计目标（用户原话）：
 * - 不能单独占一页，看谱/演奏时也要能开；打开是一张浮层卡片，关掉回到原页面；
 * - 打开即收音，拨一根弦就自动亮出对应的"第几弦"，显示准不准：音低=黄、音高=红，越近越绿；
 *   未准当前弦闪烁，纯绿（±5 音分）就停住；
 * - 六根弦竖排常驻（1 弦最上、6 弦最下），不要求用户先记住/选择弦号；
 * - 去掉原来满屏的技术说明（采样率、分析耗时、原理段），只留读数与准/偏低/偏高。
 *
 * [demoCents] 只用于无头验收截图（--tuner-demo <cents>）：不启麦克风，构造一个固定读数；
 * 正常路径传 null，走 [TunerEngine] 的真实识别。
 *
 * R38：六根弦名可以点选，手动锁定后不再自动跳弦；右上角「自动选弦」恢复自动。
 * 参考音高 A4 可在 415–466 Hz 内逐 1 Hz 调，也可点常用落点；两项都只存本机。
 *
 * R94：从看谱页打开时，自动按这一首 `Score.tuning` 的六根空弦校音（如 Drop D 的
 * 六弦是 D2 而不是 E2）；也可在这一层手动换标准 / Drop D / DADGAD / 降半音。
 * 手动选过的常用定弦会记住；再打开别的曲谱时仍以本曲声明的定弦为准。
 */
@Composable
fun TunerPanel(
    onClose: () -> Unit,
    demoCents: Double? = null,
    initialPreferences: TunerPreferences = TunerPreferences(),
    /** 当前正在看的那首谱的定弦；从曲库顶栏直接开调音器时为 null。 */
    scoreTuning: TunerTuning? = null,
    onPreferencesChange: (TunerPreferences) -> Unit = {},
) {
    var preferences by remember { mutableStateOf(initialPreferences.normalized()) }
    var tuning by remember {
        mutableStateOf(scoreTuning ?: TunerTuning.preset(preferences.tuningId) ?: TunerTuning.Standard)
    }
    val engine = remember {
        TunerEngine().also {
            it.setTuning(tuning)
            it.setTarget(preferences.lockedString)
            it.setReferenceA4Hz(preferences.referenceA4Hz)
        }
    }
    var snapshot by remember { mutableStateOf(engine.snapshot()) }
    val demo = demoCents != null
    fun applyPreferences(next: TunerPreferences) {
        val valid = next.normalized()
        if (valid == preferences) return
        preferences = valid
        engine.setTarget(valid.lockedString)
        engine.setReferenceA4Hz(valid.referenceA4Hz)
        onPreferencesChange(valid)
    }
    // 选一套定弦：本曲自定义但不在预设里的那套也作为一个可回选的「本曲」选项显示。
    fun selectTuning(next: TunerTuning) {
        if (next.midiKey == tuning.midiKey) return
        tuning = next
        engine.setTuning(next)
        val preset = TunerTuning.preset(next.id)
        if (preset != null && preferences.tuningId != preset.id) {
            applyPreferences(preferences.copy(tuningId = preset.id))
        }
    }
    // 以当前定弦第 3 弦（440 Hz 基准）为演示声源；手选其他目标、换定弦或改参考音高时，
    // 用同一套音分/音名换算重新算，让无麦克风验收也能看到真实的关系变化。
    val demoFrequencyHz: Double? = remember(demoCents, tuning) {
        demoCents?.let { cents ->
            (tuning.byNumber[3] ?: StandardTuning.byNumber.getValue(3)).frequencyHz *
                2.0.pow(cents / 1200.0)
        }
    }
    val demoReading: TunerReading? = demoFrequencyHz?.let { frequency ->
        val reference = preferences.referenceA4Hz.toDouble()
        val target = preferences.lockedString
            ?.let { tuning.byNumber[it] }
            ?: nearestGuitarString(frequency, tuning.strings, reference)
        val cents = centsBetween(frequency, target.frequencyAt(reference))
        TunerReading(
            frequencyHz = frequency,
            rawFrequencyHz = frequency,
            noteName = NoteNames.ofMidi(NoteNames.nearest(frequency, reference).first),
            target = target,
            cents = cents,
            confidence = 0.95,
            automatic = preferences.lockedString == null,
            inTune = abs(cents) <= 5.0,
            windowSize = 5,
            referenceA4Hz = reference,
        )
    }

    LaunchedEffect(preferences.lockedString, preferences.referenceA4Hz, tuning) {
        engine.setTuning(tuning)
        engine.setTarget(preferences.lockedString)
        engine.setReferenceA4Hz(preferences.referenceA4Hz)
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

    // 用户要的"闪呀闪"：还没调准时当前弦的颜色闪烁；到准（纯绿）就停住不动。
    var blinkOn by remember { mutableStateOf(true) }
    LaunchedEffect(reading?.target?.number, reading?.inTune) {
        blinkOn = true
        if (reading == null || reading.inTune) return@LaunchedEffect
        while (true) {
            delay(220)
            blinkOn = !blinkOn
        }
    }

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
                                status == CaptureStatus.RUNNING -> SUCCESS
                                status == CaptureStatus.ERROR -> ERROR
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

        Spacer(Modifier.height(12.dp))

        // R94：本曲是特殊定弦时先让用户看见「现在按什么定弦校音」，常用备选也能直接换。
        val tuningChoices = buildList {
            if (scoreTuning != null && TunerTuning.preset(scoreTuning.id) == null) add(scoreTuning)
            addAll(TunerTuning.presets)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "定弦",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            Spacer(Modifier.width(10.dp))
            for (choice in tuningChoices) {
                val label = if (scoreTuning != null &&
                    scoreTuning.id !in TunerTuning.presets.map { it.id } &&
                    choice.id == scoreTuning.id
                ) {
                    "本曲"
                } else {
                    choice.label
                }
                TunerChoiceChip(
                    label = label,
                    accessibilityLabel = "定弦 $label",
                    selected = choice.midiKey == tuning.midiKey,
                ) {
                    selectTuning(choice)
                }
                Spacer(Modifier.width(6.dp))
            }
        }
        if (scoreTuning != null) {
            val following = scoreTuning.midiKey == tuning.midiKey
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "本曲定弦 ${scoreTuning.label}：${scoreTuning.noteSummary}" +
                    if (following) " · 已跟随本曲" else " · 当前按 ${tuning.label} 校音",
                style = TextStyle(fontSize = 11.sp, color = if (following) SUCCESS else MUTED),
            )
        }
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TunerChoiceChip(
                label = "自动选弦",
                accessibilityLabel = "自动选弦",
                selected = preferences.lockedString == null,
            ) {
                applyPreferences(preferences.copy(lockedString = null))
            }
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = preferences.lockedString?.let { "已锁定 $it 弦 · 点其他弦可切换" }
                    ?: "点左侧弦名可手动锁定",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
        Spacer(Modifier.height(8.dp))

        // 弦列竖排：一弦在最上面，六弦在最下面（用户 2026-12-15 反馈：之前横排 1→6 是倒的）。
        // 左列六格常驻且可点选锁定；自动时拨响哪根亮哪根，手动时目标始终锁定不改。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.width(184.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (number in TUNER_STRING_ORDER) {
                    val string = tuning.byNumber[number] ?: continue
                    val lockedHere = preferences.lockedString == number
                    val active = reading?.target?.number == number
                    val activeReading = if (active) reading else null
                    val selected = lockedHere || active
                    val inTune = activeReading?.inTune == true
                    val background = when {
                        inTune -> TUNE_GREEN
                        activeReading != null -> tuningColor(activeReading.cents, false)
                        lockedHere -> ACCENT
                        else -> DISABLED_BG
                    }
                    // 音低=黄、音高=红、越接近目标越往绿走；没对准时用透明度闪烁。
                    val blinkAlpha = if (active && !inTune && !blinkOn) 0.3f else 1f
                    val shownBackground = blendColor(CARD, background, blinkAlpha)
                    val rowFg = when {
                        lockedHere && !active -> ON_ACCENT
                        // 闪烁的暗帧也要按与卡片混色后的实际背景选字色，不能白字落在淡粉上。
                        selected -> contrastingText(shownBackground)
                        else -> INK
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(shownBackground)
                            .clickable(role = Role.Button) {
                                applyPreferences(preferences.copy(lockedString = number))
                            }
                            .semantics {
                                this.selected = selected
                                contentDescription = "第 $number 弦 ${string.label}"
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "$number 弦${if (lockedHere) " · 锁定" else ""}",
                            style = TextStyle(
                                fontSize = if (lockedHere) 11.sp else 12.sp,
                                color = if (selected) rowFg.copy(alpha = 0.85f) else MUTED,
                            ),
                        )
                        Spacer(Modifier.weight(1f))
                        BasicText(
                            text = string.label,
                            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = rowFg),
                        )
                    }
                }
            }

            Spacer(Modifier.width(20.dp))

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                // 古典吉他音孔：圆形的琴身木面 + 罗塞塔花环 + 深色音孔 + 六根弦；
                // 拨响哪根弦，穿过音孔的那根弦和左边的弦格一起变色/闪烁。
                Box(
                    modifier = Modifier.size(288.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        drawGuitarSoundhole(
                            activeNumber = reading?.target?.number,
                            activeColor = reading?.let { tuningColor(it.cents, it.inTune) } ?: TUNE_GREEN,
                            activeAlpha = if (reading != null && !reading.inTune && !blinkOn) 0.3f else 1f,
                        )
                    }
                    if (reading != null) {
                        // 「偏低」已经表达方向，数值用绝对值；否则读成「偏低 -8 音分」是双负。
                        val cents = abs(reading.cents).roundToInt()
                        val advice = reading.advice()
                        val adviceText = when (advice) {
                            TuneAdvice.IN_TUNE -> "准了"
                            TuneAdvice.FLAT -> "偏低 $cents 音分 · 调紧弦"
                            TuneAdvice.SHARP -> "偏高 $cents 音分 · 调松弦"
                        }
                        // 音孔内是深色底，文字用比左列更亮的黄/红/绿保证可读。
                        val adviceColor = when (advice) {
                            TuneAdvice.IN_TUNE -> Color(0xFF7CE89A)
                            TuneAdvice.FLAT -> Color(0xFFF8D879)
                            TuneAdvice.SHARP -> Color(0xFFFF8A7A)
                        }
                        Column(
                            modifier = Modifier.widthIn(max = 200.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            BasicText(
                                text = "第 ${reading.target.number} 弦" +
                                    if (reading.automatic) "" else " · 已锁定",
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    color = Color(0xFFEADFCA).copy(alpha = 0.82f),
                                    textAlign = TextAlign.Center,
                                ),
                            )
                            BasicText(
                                text = reading.target.label,
                                style = deepTextStyle(
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF8EDD4),
                                ),
                            )
                            Spacer(Modifier.height(2.dp))
                            BasicText(
                                text = adviceText,
                                style = deepTextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = adviceColor,
                                ),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.widthIn(max = 200.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val locked = preferences.lockedString?.let { tuning.byNumber[it] }
                            BasicText(
                                text = locked?.let { "第 ${it.number} 弦 · ${it.label}" } ?: "拨一下琴弦",
                                style = deepTextStyle(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF8EDD4),
                                ),
                            )
                            Spacer(Modifier.height(4.dp))
                            BasicText(
                                text = when (status) {
                                    CaptureStatus.STARTING -> "正在请求麦克风…"
                                    CaptureStatus.RUNNING -> if (locked == null) "正在听…" else "已锁定 · 拨响这根弦"
                                    CaptureStatus.ERROR -> snapshot.message ?: "麦克风不可用"
                                    else -> "正在准备…"
                                },
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    color = if (status == CaptureStatus.ERROR) Color(0xFFFF8A7A) else Color(0xFFD9CBB4),
                                    textAlign = TextAlign.Center,
                                ),
                            )
                            if (status == CaptureStatus.ERROR) {
                                Spacer(Modifier.height(10.dp))
                                BasicText(
                                    text = "重试",
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFFD9B678))
                                        .clickable {
                                            engine.start()
                                            snapshot = engine.snapshot()
                                        }
                                        .padding(horizontal = 20.dp, vertical = 8.dp),
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF2B2A26),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 五线谱参照（2026-12-16 用户要求）：放在弦列/音孔下面，用 C 调高音谱号
        // 把当前检测到的音画成符头，调音时多一个音高位置的参照物。
        Spacer(Modifier.height(16.dp))
        TunerStaff(reading = reading)

        // R38：A4 参考音高。目标弦的频率、音分与五线谱音名都以它为基准。
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "参考音高 A4",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            Spacer(Modifier.weight(1f))
            TunerStepButton(
                label = "−",
                description = "参考音高降低 1 Hz",
                enabled = preferences.referenceA4Hz > MIN_TUNER_REFERENCE_A4_HZ,
            ) {
                applyPreferences(
                    preferences.copy(referenceA4Hz = preferences.referenceA4Hz - 1),
                )
            }
            BasicText(
                text = "${preferences.referenceA4Hz} Hz",
                modifier = Modifier.padding(horizontal = 10.dp),
                style = TextStyle(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = INK,
                ),
            )
            TunerStepButton(
                label = "+",
                description = "参考音高提高 1 Hz",
                enabled = preferences.referenceA4Hz < MAX_TUNER_REFERENCE_A4_HZ,
            ) {
                applyPreferences(
                    preferences.copy(referenceA4Hz = preferences.referenceA4Hz + 1),
                )
            }
            if (preferences.referenceA4Hz != DEFAULT_TUNER_REFERENCE_A4_HZ) {
                Spacer(Modifier.width(8.dp))
                TunerChoiceChip(
                    label = "恢复 440",
                    accessibilityLabel = "恢复参考音高 440 Hz",
                    selected = false,
                ) {
                    applyPreferences(
                        preferences.copy(referenceA4Hz = DEFAULT_TUNER_REFERENCE_A4_HZ),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "常用参考音",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            Spacer(Modifier.width(10.dp))
            for (preset in TUNER_REFERENCE_PRESETS) {
                TunerChoiceChip(
                    label = "$preset",
                    accessibilityLabel = "参考音高 $preset Hz",
                    selected = preferences.referenceA4Hz == preset,
                ) {
                    applyPreferences(preferences.copy(referenceA4Hz = preset))
                }
                Spacer(Modifier.width(6.dp))
            }
        }
    }
}

@Composable
private fun TunerChoiceChip(
    label: String,
    accessibilityLabel: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) ACCENT else DISABLED_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = accessibilityLabel
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        style = TextStyle(
            fontSize = 13.sp,
            color = if (selected) ON_ACCENT else INK,
        ),
    )
}

@Composable
private fun TunerStepButton(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (enabled) DISABLED_BG else DISABLED_BG.copy(alpha = 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) INK else MUTED,
            ),
        )
    }
}

/**
 * 调音器的五线谱参照：C 调（无调号）高音谱号 + 五条线，当前音高画成符头。
 * 吉他记谱比实际音高高八度（8vb），低音 E2 落在 E3（三条下加线），便于在一个谱表内
 * 放下六根空弦的音高；音名读数仍用实际音高（上方 `reading.noteName`）。
 */
@Composable
private fun TunerStaff(reading: TunerReading?) {
    val font = rememberMusicFont()
    val pitch = reading?.let { staffPitchForReading(it) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            text = "五线谱参照 · C 调 · 高音谱号",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
        Spacer(Modifier.weight(1f))
        BasicText(
            text = when {
                reading == null -> "等待拨弦"
                reading.inTune -> "当前 ${reading.noteName} · 准了"
                else -> "当前 ${reading.noteName}"
            },
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (reading?.inTune == true) TUNE_GREEN else INK,
            ),
        )
    }
    Spacer(Modifier.height(2.dp))
    val baseInk = INK.toArgb()
    val tunedInk = if (AppColors.dark) SUCCESS.toArgb() else TUNER_STAFF_GREEN
    Canvas(Modifier.fillMaxWidth().height(112.dp)) {
        drawTunerStaff(
            target = ComposeRenderTarget(this, font),
            font = font,
            pitch = pitch,
            inTune = reading?.inTune == true,
            baseInk = baseInk,
            tunedInk = tunedInk,
        )
    }
    BasicText(
        text = "C 调无升降号；吉他记谱比实际音高高八度（8vb），拨弦时看这个位置参照",
        style = TextStyle(fontSize = 10.sp, color = MUTED),
    )
}

private const val TUNER_STAFF_GREEN: Int = 0xFF2E9E44.toInt()

/**
 * 画五线谱、C 调高音谱号（带 8vb 小 8）、加线与当前符头。
 *
 * 坐标全部在本 Canvas 内按 dp→px 计算，不依赖排版层；这是调音器的一块参照图，
 * 不是 Score 的乐谱页，所以不产生 Glyph / layout 数据。
 */
private fun DrawScope.drawTunerStaff(
    target: RenderTarget,
    font: MusicFont,
    pitch: StaffPitch?,
    inTune: Boolean,
    baseInk: Int,
    tunedInk: Int,
) {
    val staffLeft = 4.dp.toPx().toDouble()
    val staffRight = size.width.toDouble() - 4.dp.toPx().toDouble()
    val gap = 8.5.dp.toPx().toDouble()
    val bottomLineY = size.height.toDouble() * 0.58
    val lineWidth = max(1.0, gap * 0.12)

    for (index in 0 until 5) {
        val y = bottomLineY - index * gap
        target.line(staffLeft, y, staffRight, y, lineWidth, baseInk)
    }

    if (font.hasMusicFace) {
        // 高音谱号基线在第二线（G 线）；按墨迹左缘对齐，避免字体左边距把谱号推歪。
        val clefEm = gap * 4f
        val clefInk = font.inkBounds(Smufl.G_CLEF, clefEm, FontFace.MUSIC)
        target.text(
            text = Smufl.G_CLEF,
            x = staffLeft + 2.dp.toPx().toDouble() - clefInk.left,
            baselineY = bottomLineY - gap,
            em = clefEm,
            face = FontFace.MUSIC,
            color = baseInk,
        )
        // 吉他记谱比实音高八度，谱号下加小 8（8vb）。
        target.text(
            text = "8",
            x = staffLeft + gap * 1.9,
            baselineY = bottomLineY + gap * 3.2,
            em = gap * 1.05,
            face = FontFace.TEXT,
            color = baseInk,
        )
    } else {
        target.text(
            text = "G",
            x = staffLeft + 5.dp.toPx().toDouble(),
            baselineY = bottomLineY - gap,
            em = gap * 2.6,
            face = FontFace.TEXT,
            color = baseInk,
        )
    }

    val shown = pitch ?: return
    val noteX = size.width.toDouble() * 0.46
    val noteY = bottomLineY - shown.stepsFromBottomLine * (gap / 2.0)
    val staffInk = if (inTune) tunedInk else baseInk
    val ledgerHalf = gap * 1.45
    if (shown.stepsFromBottomLine <= -2) {
        var step = -2
        while (step >= shown.stepsFromBottomLine) {
            val y = bottomLineY - step * (gap / 2.0)
            target.line(noteX - ledgerHalf, y, noteX + ledgerHalf, y, lineWidth, baseInk)
            step -= 2
        }
    } else if (shown.stepsFromBottomLine >= 10) {
        var step = 10
        while (step <= shown.stepsFromBottomLine) {
            val y = bottomLineY - step * (gap / 2.0)
            target.line(noteX - ledgerHalf, y, noteX + ledgerHalf, y, lineWidth, baseInk)
            step += 2
        }
    }

    val noteEm = gap * 4.0
    if (shown.sharp) {
        val accidentalX = noteX - gap * 1.9
        if (font.hasMusicFace) {
            val ink = font.inkBounds(Smufl.ACCIDENTAL_SHARP, noteEm, FontFace.MUSIC)
            target.text(
                text = Smufl.ACCIDENTAL_SHARP,
                x = accidentalX - ink.centerX,
                baselineY = noteY - ink.centerY,
                em = noteEm,
                face = FontFace.MUSIC,
                color = staffInk,
            )
        } else {
            target.text(
                text = "#",
                x = accidentalX - gap * 0.5,
                baselineY = noteY + gap * 0.6,
                em = gap * 1.8,
                face = FontFace.TEXT,
                color = staffInk,
            )
        }
    }
    if (font.hasMusicFace) {
        val ink = font.inkBounds(Smufl.NOTEHEAD_BLACK, noteEm, FontFace.MUSIC)
        target.text(
            text = Smufl.NOTEHEAD_BLACK,
            x = noteX - ink.centerX,
            baselineY = noteY - ink.centerY,
            em = noteEm,
            face = FontFace.MUSIC,
            color = staffInk,
        )
    } else {
        target.oval(
            cx = noteX,
            cy = noteY,
            radiusX = gap * 0.65,
            radiusY = gap * 0.46,
            color = staffInk,
        )
    }
}

/**
 * 用户（2026-12-15）要的颜色语义：
 * - 音偏低 = 黄色、音偏高 = 红色，离目标越近越往绿色过渡，到 ±5 音分内就是纯绿；
 * - 未调准时当前弦闪烁，准了就停住（不再闪）。
 */
internal val TUNE_GREEN = Color(0xFF2E9E44)
internal val TUNE_FLAT_YELLOW = Color(0xFFF2C200)
internal val TUNE_SHARP_RED = Color(0xFFD93A3A)

internal fun tuningColor(cents: Double, inTune: Boolean): Color {
    if (inTune) return TUNE_GREEN
    // 5–50 音分之间做线性过渡（±50 以外钳制在最鲜明的黄/红）。
    val amount = ((abs(cents) - 5.0) / 45.0).coerceIn(0.0, 1.0).toFloat()
    val extreme = if (cents < 0.0) TUNE_FLAT_YELLOW else TUNE_SHARP_RED
    return blendColor(TUNE_GREEN, extreme, amount)
}

private fun blendColor(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f,
)

/** 黄色背景上用深色字，绿/红背景上用白字。 */
internal fun contrastingText(background: Color): Color {
    val luminance = 0.299f * background.red + 0.587f * background.green + 0.114f * background.blue
    return if (luminance > 0.62f) Color(0xFF2B2A26) else Color.White
}


/** 音孔深色底上的字：带一点阴影，压在六根弦上也能看清。 */
private fun deepTextStyle(
    fontSize: TextUnit,
    fontWeight: FontWeight,
    color: Color,
): TextStyle = TextStyle(
    fontSize = fontSize,
    fontWeight = fontWeight,
    color = color,
    shadow = Shadow(color = Color(0xCC000000), offset = Offset(1.5f, 2f), blurRadius = 6f),
)

/**
 * 古典吉他音孔（2026-12-15 用户追加要求："弄一个古典吉他的音孔，把这个调音器做成圆的，
 * 就像吉他的一个音孔上面过了 6 根弦一样"）。
 *
 * 画法（纯 Canvas，无位图素材）：
 * - 径向渐变木面 + 外缘深色线 → 一圈米色/深棕/橄榄绿虚线/金色的同心罗塞塔花环；
 * - 深色音孔（占半径约 0.78）；
 * - 六根弦横穿整个音孔，从上到下 1→6（一弦上、六弦下）；高音 1–3 弦偏银白、低音 4–6 弦偏铜色；
 *   当前拨响的那根弦用调音颜色（低黄/高红/准绿）加粗发光，并按同一闪烁相位闪；
 * - 中间的读数文字由调用方叠在音孔上（Canvas 在下、文字在上）。
 */
private fun DrawScope.drawGuitarSoundhole(activeNumber: Int?, activeColor: Color, activeAlpha: Float) {
    val r = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    // 琴身边缘的一点投影，让圆片有厚度。
    drawCircle(Color(0x30000000), radius = r, center = Offset(center.x, center.y + r * 0.035f))

    // 面板木色（径向渐变）。
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFF3DDAF), Color(0xFFDDB87B)),
            center = center,
            radius = r,
        ),
        radius = r,
        center = center,
    )

    // 罗塞塔花环：深棕外缘 + 米色带 + 深线 + 橄榄绿虚线马赛克 + 金/深棕内圈。
    drawCircle(Color(0xFF6A4A2B), radius = r * 0.985f, center = center, style = Stroke(width = r * 0.026f))
    drawCircle(Color(0xFFF3E3BE), radius = r * 0.955f, center = center, style = Stroke(width = r * 0.036f))
    drawCircle(Color(0xFF6A4A2B), radius = r * 0.925f, center = center, style = Stroke(width = r * 0.014f))
    drawCircle(
        color = Color(0xFF4F6B4D),
        radius = r * 0.878f,
        center = center,
        style = Stroke(
            width = r * 0.064f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.052f, r * 0.028f), 0f),
        ),
    )
    drawCircle(Color(0xFFC99A52), radius = r * 0.835f, center = center, style = Stroke(width = r * 0.020f))
    drawCircle(Color(0xFF6A4A2B), radius = r * 0.812f, center = center, style = Stroke(width = r * 0.012f))

    // 音孔：深色椭圆/正圆 + 内缘一圈木厚。
    drawCircle(Color(0xFF1B140F), radius = r * 0.785f, center = center)
    drawCircle(Color(0xFF0D0907), radius = r * 0.760f, center = center)
    drawCircle(Color(0xFF3B2A1A), radius = r * 0.780f, center = center, style = Stroke(width = r * 0.026f))

    // 六根弦：1 在上、6 在下，等距横穿圆面。
    val halfSpan = r * 0.86f
    for (i in 0 until 6) {
        val number = i + 1
        val y = center.y + (-0.45f + i * 0.18f) * r
        val active = activeNumber == number
        val width = if (active) r * 0.028f else r * 0.015f
        val baseColor = if (number <= 3) Color(0xFFF1E4C6) else Color(0xFFD5B17A)
        val color = if (active) activeColor.copy(alpha = activeAlpha) else baseColor.copy(alpha = 0.86f)
        // 弦的投影。
        drawLine(
            color = Color(0x66000000),
            start = Offset(center.x - halfSpan, y + r * 0.018f),
            end = Offset(center.x + halfSpan, y + r * 0.018f),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
        if (active) {
            // 当前弦外圈的光晕。
            drawLine(
                color = activeColor.copy(alpha = 0.30f * activeAlpha),
                start = Offset(center.x - halfSpan, y),
                end = Offset(center.x + halfSpan, y),
                strokeWidth = r * 0.072f,
                cap = StrokeCap.Round,
            )
        }
        drawLine(
            color = color,
            start = Offset(center.x - halfSpan, y),
            end = Offset(center.x + halfSpan, y),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}
