package com.guitarscore.app.omr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.AppColors
import com.guitarscore.app.CARD
import com.guitarscore.app.DARK_PAPER_RASTER_FILTER
import com.guitarscore.app.DANGER_SOFT_BG
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.DISABLED_FG
import com.guitarscore.app.ERROR
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.ON_ACCENT
import com.guitarscore.app.PAPER
import com.guitarscore.app.scorePaperFor
import com.guitarscore.app.SOFT_BG
import com.guitarscore.app.SOFT_FG
import com.guitarscore.app.SUCCESS
import com.guitarscore.app.TRACK
import com.guitarscore.app.WARNING
import com.guitarscore.app.musicXmlExportFileName
import com.guitarscore.app.playback.PlaybackAudioSynth
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.PlaybackState
import com.guitarscore.app.playback.createPlaybackAudio
import com.guitarscore.app.recognitionProgressPercent
import com.guitarscore.contract.BoundingBox
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.TimeSignature
import com.guitarscore.core.model.Pitch
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.omr.OmrPageQuality
import com.guitarscore.core.omr.PageQualityCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 校对页顶部大标题。顶部写当前步骤或结果，正文才写进度或错误原因；
 * 不能在等待识别 / 识别失败时仍把整页叫作「校对乐谱」。
 */
internal fun proofreadingScreenTitle(state: OmrUiState): String = when (state) {
    is OmrUiState.QualityGate -> "识别前检查"
    is OmrUiState.Running ->
        if (state.progress.startsWith("正在载入")) "正在载入校对页" else "正在识别"
    is OmrUiState.Failed -> "识别失败"
    is OmrUiState.Ready -> "校对乐谱"
}

/**
 * 保存失败时留在校对页上的回执。只在 Ready 且不在保存中时显示；
 * 去掉旧的「保存失败：」前缀，避免和回执标题重复。
 */
internal fun proofreadingSaveError(state: OmrUiState): String? {
    val ready = state as? OmrUiState.Ready ?: return null
    if (ready.saving) return null
    return ready.saveError?.trim()?.takeIf { it.isNotEmpty() }?.removePrefix("保存失败：")
}

@Composable
internal fun ProofreadingScreen(
    state: OmrUiState,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    onStartRecognition: () -> Unit,
    onRetry: () -> Unit,
    onReprocessPage: (Int) -> Unit,
    onSave: () -> Unit,
    onOpenSaved: (String) -> Unit,
    onFixSlur: (Issue) -> Unit,
    onToggleAck: (Issue) -> Unit,
    onTransposeNote: (String, Int) -> Unit,
    onSetNotePitch: (String, PitchStep, Int) -> Unit,
    onShiftNoteDiatonic: (String, Int) -> Unit,
    onMoveNoteOnset: (String, Long) -> Unit,
    onToggleNoteSpelling: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onDeleteMeasure: (Int) -> Unit,
    onSplitMeasure: (Int, Long) -> Unit,
    onMergeMeasure: (Int) -> Unit,
    onInsertEmptyMeasure: (Int) -> Unit,
    onAddFirstNoteToEmptyMeasure: (Int) -> String?,
    onAddWholeMeasureRestToEmptyMeasure: (Int) -> String?,
    onReplaceRestWithFirstNote: (String) -> Unit,
    onReplaceNoteWithRest: (String) -> Unit,
    onInsertNote: (String, Boolean) -> String?,
    onAddSimultaneousNote: (String) -> String?,
    onInsertRest: (String, Boolean) -> String?,
    onSetNoteDuration: (String, Long) -> Unit,
    onAdoptRightHandFingering: (String, String) -> Unit,
    onAdoptStringNumber: (String, Int) -> Unit,
    onAdoptLeftHandFinger: (String, Int) -> Unit,
    onSetManualFingering: (String, Int?, Int?, String?, Int?) -> Unit,
    onSetHarmony: (Int, Long, HarmonyMark) -> Unit,
    onDeleteHarmony: (Int, Long) -> Unit,
    onAddSlur: (String, String) -> Boolean,
    onDeleteSlur: (String) -> Unit,
    onSetSlurKind: (String, SlurKind) -> Unit,
    onAddTie: (String, String) -> Boolean,
    onDeleteTie: (String) -> Unit,
    onDeleteTieLink: (String, String) -> Unit,
    onSetKeySignature: (Int, Int) -> Unit,
    onSetKeyMode: (Int, KeyMode) -> Unit,
    onSetTimeSignature: (Int, Int, Int) -> Unit,
    onFillMeasureGap: (Int) -> Unit,
    onToggleAutoRepair: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    showTabRhythm: Boolean = true,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = proofreadingScreenTitle(state),
                    style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                val sourceLabel = if (state.fileName.startsWith("photo-")) "相册照片" else state.fileName
                val pageLabel = if (state.pageCount > 1) {
                    "第 ${state.pageIndex + 1}/${state.pageCount} 页"
                } else {
                    null
                }
                val savedLabel = if (state is OmrUiState.Ready && state.hasUnsavedChanges) "尚未保存" else null
                val subtitle = listOfNotNull(sourceLabel, pageLabel, savedLabel).joinToString(" · ")
                BasicText(
                    text = subtitle,
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.pageCount > 1 && state is OmrUiState.Failed) {
                PillButton("上一页", state.pageIndex > 0, onClick = { onReprocessPage(state.pageIndex - 1) })
                Spacer(Modifier.width(6.dp))
                PillButton(
                    "下一页",
                    state.pageIndex < state.pageCount - 1,
                    onClick = { onReprocessPage(state.pageIndex + 1) },
                )
                Spacer(Modifier.width(8.dp))
            }
            when (state) {
                is OmrUiState.Running -> PillButton("取消", enabled = true, onClick = onCancel)
                is OmrUiState.QualityGate -> {
                    PillButton("返回乐谱", enabled = true, onClick = onBack, background = SOFT_BG, contentColor = SOFT_FG)
                    Spacer(Modifier.width(8.dp))
                    PillButton("开始识别", enabled = true, onClick = onStartRecognition)
                }
                else -> {
                    if (state is OmrUiState.Ready) {
                        if (state.pageCount > 1) {
                            PillButton("上一页", state.pageIndex > 0, onClick = { onReprocessPage(state.pageIndex - 1) })
                            Spacer(Modifier.width(6.dp))
                            PillButton(
                                "下一页",
                                state.pageIndex < state.pageCount - 1,
                                onClick = { onReprocessPage(state.pageIndex + 1) },
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        PillButton("↶", enabled = state.history.canUndo, onClick = onUndo)
                        Spacer(Modifier.width(6.dp))
                        PillButton("↷", enabled = state.history.canRedo, onClick = onRedo)
                        Spacer(Modifier.width(8.dp))
                    }
                    PillButton("返回乐谱", enabled = true, onClick = onBack, background = SOFT_BG, contentColor = SOFT_FG)
                    Spacer(Modifier.width(8.dp))
                    if (state is OmrUiState.Ready) {
                        if (state.savedScoreId != null) {
                            PillButton("打开曲谱", enabled = true, onClick = { onOpenSaved(state.savedScoreId) })
                        } else if (state.savedToPageCache && !state.canRebuildBook) {
                            // R118：本页已写进隐藏页缓存，这本书还有页没识别完；
                            // 先不让「打开曲谱」指向尚不存在的整本，也不要再显示保存按钮。
                            PillButton("本页已保存", enabled = false, onClick = {})
                        } else {
                            val unresolved = state.model.issues.count {
                                it.severity == IssueSeverity.ERROR && issueKey(it) !in state.acknowledged
                            }
                            PillButton(
                                text = when {
                                    state.saving -> "保存中…"
                                    state.canRebuildBook && unresolved > 0 ->
                                        "生成整本指法谱（还有 $unresolved 处）"
                                    state.canRebuildBook -> "生成整本指法谱"
                                    unresolved > 0 -> "保存到乐谱（还有 $unresolved 处）"
                                    else -> "保存到乐谱"
                                },
                                enabled = !state.saving && unresolved == 0,
                                onClick = onSave,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val saveFailure = proofreadingSaveError(state)
        if (saveFailure != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DANGER_SOFT_BG)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        text = "保存失败",
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ERROR),
                    )
                    BasicText(
                        text = saveFailure,
                        style = TextStyle(fontSize = 13.sp, color = INK),
                    )
                    BasicText(
                        text = "你的修改还在，请重试保存。",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.width(12.dp))
                PillButton("重试保存", enabled = true, onClick = onSave)
            }
            Spacer(Modifier.height(10.dp))
        }
        when (state) {
            is OmrUiState.Running -> RunningPanel(state)
            is OmrUiState.QualityGate -> QualityGatePanel(state, onReprocessPage = onReprocessPage)
            is OmrUiState.Failed -> FailedPanel(state, onRetry = onRetry, onBack = onBack)
            // 深色外观下整张校对谱换成纯黑纸白谱（五线谱 / 六线谱 / 编辑浮层）。
            is OmrUiState.Ready -> {
                DirectProofreadingPanel(
                    state = state,
                    onSetNoteDuration = onSetNoteDuration,
                    onShiftNoteDiatonic = onShiftNoteDiatonic,
                    onMoveNoteOnset = onMoveNoteOnset,
                    onSetManualFingering = onSetManualFingering,
                    onSetHarmony = onSetHarmony,
                    onDeleteHarmony = onDeleteHarmony,
                    onSetKeySignature = onSetKeySignature,
                    onSetTimeSignature = onSetTimeSignature,
                    onFillMeasureGap = onFillMeasureGap,
                    onToggleAutoRepair = onToggleAutoRepair,
                    onToggleAck = onToggleAck,
                    onDeleteNote = onDeleteNote,
                    onSplitMeasure = onSplitMeasure,
                    onMergeMeasure = onMergeMeasure,
                    onInsertNote = onInsertNote,
                    onInsertRest = onInsertRest,
                    onReplaceNoteWithRest = onReplaceNoteWithRest,
                    onReplaceRestWithFirstNote = onReplaceRestWithFirstNote,
                    onAddSlur = onAddSlur,
                    onDeleteSlur = onDeleteSlur,
                    onSetSlurKind = onSetSlurKind,
                    onAddTie = onAddTie,
                    onDeleteTie = onDeleteTie,
                    onDeleteTieLink = onDeleteTieLink,
                    showTabRhythm = showTabRhythm,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * 离开校对页前的确认浮层：用于返回曲库/换页会丢掉未保存的识别结果或修改时。
 * 由 App 在 ProofreadingScreen 之上覆盖显示，返回键先关闭本浮层。
 */
@Composable
internal fun OmrLeaveConfirmDialog(
    title: String,
    message: String,
    leaveLabel: String,
    onStay: () -> Unit,
    onLeave: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(24.dp),
        ) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = message,
                style = TextStyle(fontSize = 14.sp, color = INK),
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton("继续校对", enabled = true, onClick = onStay)
                Spacer(Modifier.width(8.dp))
                PillButton(
                    leaveLabel,
                    enabled = true,
                    onClick = onLeave,
                    background = Color(0xFFB3261E),
                    contentColor = Color.White,
                )
            }
        }
    }
}

@Composable
private fun PillButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    background: Color = ACCENT,
    contentColor: Color = ON_ACCENT,
) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) background else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        style = TextStyle(fontSize = 14.sp, color = if (enabled) contentColor else DISABLED_FG),
    )
}

/** 把内部质量代码换成用户能读懂的一句话；不把线距 / 锐度 / 双峰缺失这类指标摆给用户。 */
private fun pageQualityHint(code: PageQualityCode): String = when (code) {
    PageQualityCode.TILT -> "页面有点歪；识别时会自动扶正，摆正后重拍会更准。"
    PageQualityCode.RESOLUTION -> "谱线有点小；靠近一点重拍会更清楚。"
    PageQualityCode.SHARPNESS -> "画面有点糊；对焦后重拍会更清楚。"
    PageQualityCode.EXPOSURE -> "光线太亮或太暗；避开反光和阴影再拍。"
    PageQualityCode.LINE_CONTINUITY -> "谱线有断裂，可能有反光或褶皱；压平后重拍更好。"
    PageQualityCode.NO_STAFF -> "没有找到五线谱：可能是封面、文字页或全是六线谱。"
}

/** 识别前检查（R4 产品化）：左边整页预览，右边只用一句大白话说明这张照片能不能识别。 */
@Composable
private fun QualityGatePanel(state: OmrUiState.QualityGate, onReprocessPage: (Int) -> Unit) {
    val inspection = state.inspection
    val quality = inspection.quality
    val dark = AppColors.dark
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1.15f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(if (dark) scorePaperFor(true) else CARD)
                .padding(10.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rect = ProofreadingViewport.fit(
                    inspection.decoded.width, inspection.decoded.height, size.width, size.height,
                )
                if (rect.width <= 0f || rect.height <= 0f) return@Canvas
                drawImage(
                    image = inspection.decoded.bitmap,
                    dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                    dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
                    colorFilter = if (dark) DARK_PAPER_RASTER_FILTER else null,
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (state.pageCount > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("上一页", state.pageIndex > 0, onClick = { onReprocessPage(state.pageIndex - 1) })
                    Spacer(Modifier.width(8.dp))
                    PillButton(
                        "下一页",
                        state.pageIndex < state.pageCount - 1,
                        onClick = { onReprocessPage(state.pageIndex + 1) },
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            if (quality.warnings.isEmpty()) {
                BasicText(
                    text = "这张谱面看起来很清楚",
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = SUCCESS),
                )
                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = "可以开始识别。识别完成后可以逐音检查和修改。",
                    style = TextStyle(fontSize = 14.sp, color = INK),
                )
            } else {
                BasicText(
                    text = "这张照片可能不够清楚",
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = WARNING),
                )
                Spacer(Modifier.height(10.dp))
                for (warning in quality.warnings) {
                    BasicText(
                        text = "· ${pageQualityHint(warning.code)}",
                        style = TextStyle(fontSize = 14.sp, color = INK, lineHeight = 22.sp),
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "仍然可以开始识别；如果结果错得多，返回重拍更省事。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
            Spacer(Modifier.height(18.dp))
            BasicText(
                text = "识别只读五线谱；六线谱（指法）由算法生成。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun RunningPanel(state: OmrUiState.Running) {
    val loadingQueuedResult = state.progress.startsWith("正在载入")
    val progressPercent = recognitionProgressPercent(state.progress)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(CARD)
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = if (loadingQueuedResult) "正在载入校对页…" else "正在识别…",
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        if (!loadingQueuedResult) {
            Spacer(Modifier.height(10.dp))
            BasicText(text = state.progress, style = TextStyle(fontSize = 15.sp, color = ACCENT))
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .width(360.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(TRACK),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressPercent / 100f)
                        .background(ACCENT),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        BasicText(
            text = "识别只读五线谱；六线谱（指法）由算法生成。可以随时取消。",
            style = TextStyle(fontSize = 13.sp, color = MUTED),
        )
    }
}

@Composable
private fun FailedPanel(state: OmrUiState.Failed, onRetry: () -> Unit, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(CARD)
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = "识别失败",
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ERROR),
        )
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = state.message,
            style = TextStyle(fontSize = 14.sp, color = INK),
        )
        Spacer(Modifier.height(18.dp))
        Row {
            PillButton("重试", enabled = true, onClick = onRetry)
            Spacer(Modifier.width(10.dp))
            PillButton("返回乐谱", enabled = true, onClick = onBack, background = SOFT_BG, contentColor = SOFT_FG)
        }
    }
}
