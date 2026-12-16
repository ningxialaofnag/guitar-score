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
import com.guitarscore.app.CARD
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.DISABLED_FG
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.PAPER
import com.guitarscore.app.ScoreExportResult
import com.guitarscore.app.exportMusicXmlFile
import com.guitarscore.app.musicXmlExportFileName
import com.guitarscore.app.playback.PlaybackAudioSynth
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.PlaybackState
import com.guitarscore.app.playback.createPlaybackAudio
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val ERROR_COLOR = Color(0xFFB3261E)
private val WARN_COLOR = Color(0xFF8A5A00)
private val INFO_COLOR = Color(0xFF2F5D8A)
private val OK_COLOR = Color(0xFF2E6B3F)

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
                    text = if (state is OmrUiState.QualityGate) "识别前检查" else "识别校对",
                    style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                val pageLabel = if (state.pageCount > 1) {
                    "第 ${state.pageIndex + 1}/${state.pageCount} 页"
                } else {
                    "单页"
                }
                val savedLabel = if (state is OmrUiState.Ready && state.hasUnsavedChanges) " · 尚未保存" else ""
                BasicText(
                    text = "${state.fileName} · $pageLabel$savedLabel",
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
                    PillButton("返回乐谱", enabled = true, onClick = onBack)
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
                    PillButton("返回乐谱", enabled = true, onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                    if (state is OmrUiState.Ready) {
                        if (state.savedScoreId != null) {
                            PillButton("打开曲谱", enabled = true, onClick = { onOpenSaved(state.savedScoreId) })
                        } else {
                            val unresolved = state.model.issues.count {
                                it.severity == IssueSeverity.ERROR && issueKey(it) !in state.acknowledged
                            }
                            PillButton(
                                text = when {
                                    state.saving -> "保存中…"
                                    unresolved > 0 -> "保存到乐谱（待处理 $unresolved）"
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
        when (state) {
            is OmrUiState.Running -> RunningPanel(state)
            is OmrUiState.QualityGate -> QualityGatePanel(state, onReprocessPage = onReprocessPage)
            is OmrUiState.Failed -> FailedPanel(state, onRetry = onRetry, onBack = onBack)
            is OmrUiState.Ready -> DirectProofreadingPanel(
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
                PillButton(leaveLabel, enabled = true, onClick = onLeave, background = Color(0xFFB3261E))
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
) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) background else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        style = TextStyle(fontSize = 14.sp, color = if (enabled) Color.White else DISABLED_FG),
    )
}

/** 页面质量指标 + 警告：识别前检查页与识别后校对页共用同一段展示（T-0507）。 */
@Composable
private fun QualitySummary(quality: OmrPageQuality) {
    val qm = quality.metrics
    val spacing = qm.staffLineSpacingPx?.let { "${(it * 10).roundToInt() / 10.0} px" } ?: "—"
    val skew = (qm.skewAngleDegrees * 10).roundToInt() / 10.0
    BasicText(
        text = "页面质量：线距 $spacing · 倾斜 ${skew}° · 锐度 ${qm.sharpness.roundToInt()} · " +
            "双峰缺失 ${(qm.bimodalMissingFraction * 100).roundToInt()}% · " +
            "谱线断裂 ${(qm.lineBreakFraction * 100).roundToInt()}% · " +
            "五线谱 ${qm.notationSystemCount} 组",
        style = TextStyle(fontSize = 11.sp, color = MUTED),
    )
    for (warning in quality.warnings) {
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = "⚠ ${warning.message}",
            style = TextStyle(fontSize = 12.sp, color = WARN_COLOR),
        )
    }
}

/** 识别前检查（T-0507）：左边整页预览，右边质量评分与警告，确认后才跑模型。 */
@Composable
private fun QualityGatePanel(state: OmrUiState.QualityGate, onReprocessPage: (Int) -> Unit) {
    val inspection = state.inspection
    val quality = inspection.quality
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1.15f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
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
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(18.dp)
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
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        text = "换页只重新检查页面质量，不会立即识别",
                        style = TextStyle(fontSize = 11.sp, color = MUTED),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            BasicText(
                text = "识别前检查",
                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = "页面已解码。先看质量提示；识别约 4–10 秒，点右上角「开始识别」才会跑模型。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(14.dp))
            QualitySummary(quality)
            Spacer(Modifier.height(12.dp))
            if (quality.warnings.isEmpty()) {
                BasicText(
                    text = "页面质量没有警告，可以直接开始识别。",
                    style = TextStyle(fontSize = 13.sp, color = OK_COLOR),
                )
            } else {
                BasicText(
                    text = "有 ${quality.warnings.size} 条页面质量警告：识别仍可继续，但可能需要在识别后校对；" +
                        "建议返回后重拍或重选一张更清晰、正对、光线均匀的页面。",
                    style = TextStyle(fontSize = 13.sp, color = WARN_COLOR),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "点右上角「返回乐谱」后重新选择来源即可重拍/重选。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "提示：TAB 系统不识别，只由算法生成；PDF 多页请在「文件」里选。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun RunningPanel(state: OmrUiState.Running) {
    val loadingQueuedResult = state.progress.startsWith("正在载入")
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
        }
        Spacer(Modifier.height(14.dp))
        BasicText(
            text = "识别在后台运行；可随时取消。TAB 系统不识别，只由算法生成。",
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
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ERROR_COLOR),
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
            PillButton("返回乐谱", enabled = true, onClick = onBack)
        }
    }
}
