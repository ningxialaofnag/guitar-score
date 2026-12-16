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
    onAddSlur: (String, String) -> Boolean,
    onDeleteSlur: (String) -> Unit,
    onSetSlurKind: (String, SlurKind) -> Unit,
    onAddTie: (String, String) -> Boolean,
    onDeleteTie: (String) -> Unit,
    onDeleteTieLink: (String, String) -> Unit,
    onSetKeySignature: (Int, Int) -> Unit,
    onSetKeyMode: (Int, KeyMode) -> Unit,
    onSetTimeSignature: (Int, Int, Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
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
                    PillButton("返回曲库", enabled = true, onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                    PillButton("开始识别", enabled = true, onClick = onStartRecognition)
                }
                else -> {
                    PillButton("返回曲库", enabled = true, onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                    if (state is OmrUiState.Ready) {
                        if (state.savedScoreId != null) {
                            PillButton("打开曲谱", enabled = true, onClick = { onOpenSaved(state.savedScoreId) })
                        } else {
                            val unresolved = state.model.issues.count {
                                it.severity == IssueSeverity.ERROR && issueKey(it) !in state.acknowledged
                            }
                            PillButton(
                                text = if (unresolved > 0) "保存到曲库（待处理 $unresolved）" else "保存到曲库",
                                enabled = unresolved == 0,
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
            is OmrUiState.Ready -> ReadyPanel(
                state = state,
                onReprocessPage = onReprocessPage,
                onFixSlur = onFixSlur,
                onToggleAck = onToggleAck,
                onTransposeNote = onTransposeNote,
                onSetNotePitch = onSetNotePitch,
                onToggleNoteSpelling = onToggleNoteSpelling,
                onDeleteNote = onDeleteNote,
                onDeleteMeasure = onDeleteMeasure,
                onSplitMeasure = onSplitMeasure,
                onMergeMeasure = onMergeMeasure,
                onInsertEmptyMeasure = onInsertEmptyMeasure,
                onAddFirstNoteToEmptyMeasure = onAddFirstNoteToEmptyMeasure,
                onAddWholeMeasureRestToEmptyMeasure = onAddWholeMeasureRestToEmptyMeasure,
                onReplaceRestWithFirstNote = onReplaceRestWithFirstNote,
                onReplaceNoteWithRest = onReplaceNoteWithRest,
                onInsertNote = onInsertNote,
                onAddSimultaneousNote = onAddSimultaneousNote,
                onInsertRest = onInsertRest,
                onSetNoteDuration = onSetNoteDuration,
                onAdoptRightHandFingering = onAdoptRightHandFingering,
                onAdoptStringNumber = onAdoptStringNumber,
                onAdoptLeftHandFinger = onAdoptLeftHandFinger,
                onSetManualFingering = onSetManualFingering,
                onAddSlur = onAddSlur,
                onDeleteSlur = onDeleteSlur,
                onSetSlurKind = onSetSlurKind,
                onAddTie = onAddTie,
                onDeleteTie = onDeleteTie,
                onDeleteTieLink = onDeleteTieLink,
                onSetKeySignature = onSetKeySignature,
                onSetKeyMode = onSetKeyMode,
                onSetTimeSignature = onSetTimeSignature,
                onUndo = onUndo,
                onRedo = onRedo,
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
                    text = "点右上角「返回曲库」后重新选择来源即可重拍/重选。",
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
            text = "正在识别…",
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        Spacer(Modifier.height(10.dp))
        BasicText(text = state.progress, style = TextStyle(fontSize = 15.sp, color = ACCENT))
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
            PillButton("返回曲库", enabled = true, onClick = onBack)
        }
    }
}

@Composable
private fun ReadyPanel(
    state: OmrUiState.Ready,
    onReprocessPage: (Int) -> Unit,
    onFixSlur: (Issue) -> Unit,
    onToggleAck: (Issue) -> Unit,
    onTransposeNote: (String, Int) -> Unit,
    onSetNotePitch: (String, PitchStep, Int) -> Unit,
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
    onAddSlur: (String, String) -> Boolean,
    onDeleteSlur: (String) -> Unit,
    onSetSlurKind: (String, SlurKind) -> Unit,
    onAddTie: (String, String) -> Boolean,
    onDeleteTie: (String) -> Unit,
    onDeleteTieLink: (String, String) -> Unit,
    onSetKeySignature: (Int, Int) -> Unit,
    onSetKeyMode: (Int, KeyMode) -> Unit,
    onSetTimeSignature: (Int, Int, Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    val model = state.model
    // 选中项按页图像身份记住：改音高/时值会换 model，但不应丢掉当前选中的音。
    var selectedNoteId by remember(model.decoded) { mutableStateOf<String?>(null) }
    val orderedEvents = remember(model) {
        model.score.measures
            .sortedBy { it.measure_index }
            .flatMap { measure ->
                measure.voices
                    .sortedBy { it.voice_index }
                    .flatMap { it.events }
            }
    }
    val events = remember(orderedEvents) {
        orderedEvents.associateBy { it.note_id }
    }
    val emptyMeasures = remember(model) {
        model.score.measures.filter { measure -> measure.voices.all { it.events.isEmpty() } }
    }
    // 空小节没有事件可选中，删除入口放在「空小节」区；确认状态随每次乐谱变化重置。
    var pendingEmptyDelete by remember(model) { mutableStateOf<Int?>(null) }
    val measureChoices = remember(model) { ProofreadingEdits.measureChoices(model.score) }
    // 新建连音线的两步选择：先设为起点，再选它后面的音作终点。
    var slurAnchorId by remember(model.decoded) { mutableStateOf<String?>(null) }
    // 新建延音线的两步选择：先设为同音起点，再选它后面的同音作终点。
    var tieAnchorId by remember(model.decoded) { mutableStateOf<String?>(null) }
    val recognizedById = remember(model) {
        model.proof.page.recognized_notes.associateBy { it.note_id }
    }
    // 删音后旧的选中 id 可能已不在 Score 里：用当前事件表过滤，避免继续显示已删除的音。
    val selectedId = selectedNoteId?.takeIf { it in events }
    val selectedEvent = selectedId?.let { events[it] }
    val selected = selectedId?.let { recognizedById[it] }
    // 人工指法默认收起：展开后左侧编辑区会变长，换选音符即收起，免得挡住延音线等后续行。
    var manualFingeringExpanded by remember(selectedId) { mutableStateOf(false) }
    // 空小节没有事件可选：“按小节选择”会记住它，供调号/拍号和加第一个音使用。
    var navigatedMeasureIndex by remember(model.decoded) { mutableStateOf<Int?>(null) }
    val selectedMeasureIndex = (selectedEvent?.measure_index ?: navigatedMeasureIndex ?: 0)
        .coerceIn(0, max(0, model.score.measures.size - 1))
    // 原图缩放：默认整页适应；换页重新识别会回到 1 倍，修改乐谱不丢档位。
    var pageZoomIndex by remember(model.decoded) { mutableStateOf(0) }
    val pageZoom = PROOFREADING_ZOOM_STEPS[pageZoomIndex.coerceIn(0, PROOFREADING_ZOOM_STEPS.lastIndex)]
    // 导出 MusicXML：只在本次结果已保存到曲库后出现，导出的是与曲库里相同的那一份谱；
    // 保存后又被修改（savedScoreId 清空）时按钮随之消失，避免导出与界面不一致的旧内容。
    val exportScope = rememberCoroutineScope()
    var exportMessage by remember(model.decoded) { mutableStateOf<String?>(null) }
    var exportFailed by remember(model.decoded) { mutableStateOf(false) }
    var exportInProgress by remember(model.decoded) { mutableStateOf(false) }
    val selectMeasure: (Int) -> Unit = { index ->
        val choice = measureChoices.getOrNull(index)
        if (choice != null) {
            navigatedMeasureIndex = index
            selectedNoteId = choice.firstEventId
        }
    }
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1.25f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(10.dp),
        ) {
            if (state.pageCount > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("上一页", state.pageIndex > 0, onClick = { onReprocessPage(state.pageIndex - 1) })
                    Spacer(Modifier.width(8.dp))
                    PillButton("下一页", state.pageIndex < state.pageCount - 1, onClick = { onReprocessPage(state.pageIndex + 1) })
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        text = "换页会重新识别；本页未保存时会先确认",
                        style = TextStyle(fontSize = 11.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "原图",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    modifier = Modifier.width(30.dp),
                )
                SmallButton("缩小", pageZoomIndex > 0) { pageZoomIndex -= 1 }
                BasicText(
                    text = "${(pageZoom * 100).roundToInt()}%",
                    style = TextStyle(fontSize = 12.sp, color = INK),
                    modifier = Modifier.width(40.dp),
                )
                SmallButton("放大", pageZoomIndex < PROOFREADING_ZOOM_STEPS.lastIndex) { pageZoomIndex += 1 }
                SmallButton("适应", pageZoomIndex != 0) { pageZoomIndex = 0 }
                BasicText(
                    text = if (pageZoom > 1f) {
                        "放大后可拖动平移；点音符框仍可选中"
                    } else {
                        "整页适应窗口；放大对照原图细节"
                    },
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
            PageOverlay(
                model = model,
                selectedNoteId = selectedId,
                onSelectNote = { selectedNoteId = it },
                zoom = pageZoom,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            Spacer(Modifier.height(6.dp))
            val hasSelectedEditor = selectedId != null && selectedEvent != null
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (hasSelectedEditor) {
                            Modifier.weight(1f).verticalScroll(rememberScrollState())
                        } else {
                            Modifier
                        },
                    ),
            ) {
            val pitchLabel = when {
                selectedEvent == null -> "无对应事件"
                selectedEvent.is_rest -> "休止"
                else -> "记谱 ${selectedEvent.pitch_name ?: "—"}" +
                    (selectedEvent.pitch_midi?.let { " · 实音 ${Pitch(it).fullName}" } ?: "")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = when {
                        selectedEvent == null ->
                            "点原图上的音符框或右侧音符列表定位；建议框越明确，定位越快。"
                        selected != null ->
                            "已选：$selectedId · $pitchLabel · " +
                                "原图框 ${(selected.bbox.x * 100).roundToInt()}%,${(selected.bbox.y * 100).roundToInt()}%"
                        else ->
                            "已选：$selectedId · $pitchLabel · 无原图框"
                    },
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                if (selectedId != null && selectedEvent != null &&
                    !selectedEvent.is_rest && !selectedEvent.is_grace
                ) {
                    SmallButton(
                        text = if (manualFingeringExpanded) "收起人工指法" else "改指法",
                        enabled = true,
                    ) { manualFingeringExpanded = !manualFingeringExpanded }
                }
            }
            if (selectedId != null && selectedEvent != null) {
                NoteEditControls(
                    noteId = selectedId,
                    pitchMidi = selectedEvent.pitch_midi,
                    isRest = selectedEvent.is_rest,
                    isGrace = selectedEvent.is_grace,
                    tieLinked = selectedEvent.tie != null,
                    durationTick = selectedEvent.duration_tick,
                    ticksPerQuarter = model.score.ticks_per_quarter,
                    onTranspose = onTransposeNote,
                    currentStep = selectedEvent.step,
                    currentAlter = selectedEvent.alter ?: 0,
                    currentOctave = selectedEvent.octave,
                    onSetPitch = { step, alter -> onSetNotePitch(selectedId, step, alter) },
                    spellingAlternative = ProofreadingEdits.enharmonicSpelling(model.score, selectedId),
                    onToggleSpelling = { onToggleNoteSpelling(selectedId) },
                    onDelete = { onDeleteNote(selectedId) },
                    onInsert = { before ->
                        val newId = onInsertNote(selectedId, before)
                        if (newId != null) selectedNoteId = newId
                    },
                    onAddSimultaneousNote = {
                        val newId = onAddSimultaneousNote(selectedId)
                        if (newId != null) selectedNoteId = newId
                    },
                    onInsertRest = { before ->
                        val newId = onInsertRest(selectedId, before)
                        if (newId != null) selectedNoteId = newId
                    },
                    onRestToFirstNote = { onReplaceRestWithFirstNote(selectedId) },
                    onReplaceWithRest = { onReplaceNoteWithRest(selectedId) },
                    noteToRestBlockReason = ProofreadingEdits.replaceNoteWithRestBlockReason(
                        model.score,
                        selectedId,
                    ),
                    onSetDuration = onSetNoteDuration,
                )
            }
            if (selectedId != null && selectedEvent != null) {
                val measureEventCount = model.score.measures.getOrNull(selectedMeasureIndex)
                    ?.voices?.sumOf { it.events.size } ?: 0
                val canDeleteMeasure = model.score.measures.size > 1
                var confirmDeleteMeasure by remember(selectedId, selectedMeasureIndex) { mutableStateOf(false) }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = "小节",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                        modifier = Modifier.width(30.dp),
                    )
                    if (confirmDeleteMeasure) {
                        BasicText(
                            text = "将删除第 ${selectedMeasureIndex + 1} 小节（$measureEventCount 个事件），可在右栏撤销",
                            style = TextStyle(fontSize = 11.sp, color = ERROR_COLOR),
                            modifier = Modifier.weight(1f),
                        )
                        SmallButton("确认删除", true) {
                            confirmDeleteMeasure = false
                            onDeleteMeasure(selectedMeasureIndex)
                        }
                        SmallButton("取消", true) { confirmDeleteMeasure = false }
                    } else {
                        SmallButton("删除第 ${selectedMeasureIndex + 1} 小节", canDeleteMeasure) {
                            confirmDeleteMeasure = true
                        }
                        BasicText(
                            text = if (canDeleteMeasure) {
                                "整小节 $measureEventCount 个事件一起移除；先点一次确认"
                            } else {
                                "至少保留一个小节"
                            },
                            style = TextStyle(fontSize = 10.sp, color = MUTED),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val splitBlocker = ProofreadingEdits.splitBlockReason(
                    model.score,
                    selectedMeasureIndex,
                    selectedEvent.onset_tick,
                )
                val mergeBlocker = ProofreadingEdits.mergeBlockReason(model.score, selectedMeasureIndex)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = "结构",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                        modifier = Modifier.width(30.dp),
                    )
                    SmallButton("从此音拆分", splitBlocker == null) {
                        onSplitMeasure(selectedMeasureIndex, selectedEvent.onset_tick)
                    }
                    SmallButton("与下一小节合并", mergeBlocker == null) {
                        onMergeMeasure(selectedMeasureIndex)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = "新小节",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                        modifier = Modifier.width(42.dp),
                    )
                    SmallButton("在后方插入空小节", true) {
                        onInsertEmptyMeasure(selectedMeasureIndex)
                    }
                }
                BasicText(
                    text = "拆分点=所选音起点，前半保持原小节号；合并保留当前小节内容与显示号；" +
                        "插入空小节后在上方小节选择里选它，再点「加第一个音」或「放整小节休止」（或右栏「空小节」区）。" +
                        (splitBlocker?.let { " 拆分受限：$it" } ?: "") +
                        (mergeBlocker?.let { " 合并受限：$it" } ?: ""),
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            val selectedForFinger = selectedId
            if (selectedForFinger != null && selectedEvent != null) {
                if (manualFingeringExpanded && !selectedEvent.is_rest && !selectedEvent.is_grace) {
                    ManualFingeringControls(
                        noteId = selectedForFinger,
                        event = selectedEvent,
                        onSet = onSetManualFingering,
                    )
                }
                val rightCandidates = model.proof.rightHandMatches
                    .filter { it.noteId == selectedForFinger }
                    .distinctBy { it.letter }
                if (rightCandidates.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "右手指法",
                            style = TextStyle(fontSize = 12.sp, color = MUTED),
                            modifier = Modifier.width(48.dp),
                        )
                        for (candidate in rightCandidates) {
                            val adopted = selectedEvent.right_finger == candidate.letter &&
                                selectedEvent.fingering_source == FingeringSource.ORIGINAL_PRINT
                            SmallButton(
                                text = "${candidate.letter} ${(candidate.confidence * 100).roundToInt()}%" +
                                    if (adopted) " ✓" else "",
                                enabled = true,
                            ) { onAdoptRightHandFingering(selectedForFinger, candidate.letter) }
                        }
                        BasicText(
                            text = "原谱候选，可能含力度记号；点字母写入该音",
                            style = TextStyle(fontSize = 10.sp, color = MUTED),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val circleCandidates = model.proof.fingeringMatches
                    .filter { it.noteId == selectedForFinger }
                    .distinctBy { it.finger }
                if (circleCandidates.isNotEmpty()) {
                    for (candidate in circleCandidates) {
                        val asString = selectedEvent.string_id == candidate.finger &&
                            selectedEvent.fingering_source == FingeringSource.ORIGINAL_PRINT
                        val asFinger = selectedEvent.left_finger == candidate.finger &&
                            selectedEvent.fingering_source == FingeringSource.ORIGINAL_PRINT
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BasicText(
                                text = "圈号 ${candidate.finger}" +
                                    (if (candidate.confidence > 0.0) {
                                        " ${(candidate.confidence * 100).roundToInt()}%"
                                    } else {
                                        ""
                                    }),
                                style = TextStyle(fontSize = 12.sp, color = MUTED),
                                modifier = Modifier.width(72.dp),
                            )
                            SmallButton(
                                text = "弦${candidate.finger}" + if (asString) " ✓" else "",
                                enabled = true,
                            ) { onAdoptStringNumber(selectedForFinger, candidate.finger) }
                            SmallButton(
                                text = "左${candidate.finger}" + if (asFinger) " ✓" else "",
                                enabled = true,
                            ) { onAdoptLeftHandFinger(selectedForFinger, candidate.finger) }
                            BasicText(
                                text = "出版谱多为弦号，项目约定为左手指；点选后写入该音",
                                style = TextStyle(fontSize = 10.sp, color = MUTED),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                val circledStringCandidates = model.proof.stringNumberMatches
                    .filter { it.noteId == selectedForFinger }
                    .distinctBy { it.stringNumber }
                for (candidate in circledStringCandidates) {
                    val asString = selectedEvent.string_id == candidate.stringNumber &&
                        selectedEvent.fingering_source == FingeringSource.ORIGINAL_PRINT
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "圈内弦号 ${candidate.stringNumber} " +
                                "${(candidate.confidence * 100).roundToInt()}%",
                            style = TextStyle(fontSize = 12.sp, color = MUTED),
                            modifier = Modifier.width(96.dp),
                        )
                        SmallButton(
                            text = "弦${candidate.stringNumber}" + if (asString) " ✓" else "",
                            enabled = true,
                        ) { onAdoptStringNumber(selectedForFinger, candidate.stringNumber) }
                        BasicText(
                            text = "⑤/⑥ 只可能是弦号，点选后写入该音",
                            style = TextStyle(fontSize = 10.sp, color = MUTED),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val uncircledCandidates = model.proof.uncircledFingerMatches
                    .filter { it.noteId == selectedForFinger }
                    .distinctBy { it.finger }
                for (candidate in uncircledCandidates) {
                    val asFinger = candidate.finger in 1..4 &&
                        selectedEvent.left_finger == candidate.finger &&
                        selectedEvent.fingering_source == FingeringSource.ORIGINAL_PRINT
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "未圈 ${candidate.finger} ${(candidate.confidence * 100).roundToInt()}%",
                            style = TextStyle(fontSize = 12.sp, color = MUTED),
                            modifier = Modifier.width(96.dp),
                        )
                        if (candidate.finger == 0) {
                            BasicText(
                                text = "0 = 空弦（契约用 left_finger=null，不需要写入）",
                                style = TextStyle(fontSize = 10.sp, color = MUTED),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            SmallButton(
                                text = "左${candidate.finger}" + if (asFinger) " ✓" else "",
                                enabled = true,
                            ) { onAdoptLeftHandFinger(selectedForFinger, candidate.finger) }
                            BasicText(
                                text = "出版谱未圈数字是左手指法，点选后写入该音",
                                style = TextStyle(fontSize = 10.sp, color = MUTED),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            val selectedForSlur = selectedId
            if (selectedForSlur != null && selectedEvent != null) {
                SlurControls(
                    score = model.score,
                    selectedNoteId = selectedForSlur,
                    selectedEvent = selectedEvent,
                    anchorNoteId = slurAnchorId?.takeIf { it in events },
                    slurs = model.score.slurs,
                    eventsById = events,
                    orderedIds = orderedEvents.map { it.note_id },
                    onSetAnchor = { slurAnchorId = it },
                    onAddSlur = { from, to ->
                        if (onAddSlur(from, to)) slurAnchorId = null
                    },
                    onDeleteSlur = onDeleteSlur,
                    onSetSlurKind = onSetSlurKind,
                )
                TieControls(
                    score = model.score,
                    selectedNoteId = selectedForSlur,
                    selectedEvent = selectedEvent,
                    anchorNoteId = tieAnchorId?.takeIf { it in events },
                    eventsById = events,
                    orderedIds = orderedEvents.map { it.note_id },
                    onSetAnchor = { tieAnchorId = it },
                    onAddTie = { from, to ->
                        if (onAddTie(from, to)) tieAnchorId = null
                    },
                    onDeleteTie = onDeleteTie,
                    onDeleteTieLink = onDeleteTieLink,
                )
            }
            }
        }
        Column(
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "校验 ${model.errorCount} 错 · ${model.warnCount} 警 · ${model.infoCount} 提",
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = "${model.elapsedMs} ms",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallButton("撤销", enabled = state.history.canUndo, onClick = onUndo)
                Spacer(Modifier.width(6.dp))
                SmallButton("重做", enabled = state.history.canRedo, onClick = onRedo)
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "保留最近 $MAX_PROOFREADING_UNDO 步；换页会重新识别",
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            ProofreadingPlaybackRow(
                score = model.score,
                selectedNoteId = selectedId?.takeIf {
                    selectedEvent != null && !selectedEvent.is_rest && selectedEvent.pitch_midi != null
                },
            )
            Spacer(Modifier.height(6.dp))
            MeasureNavigator(
                choices = measureChoices,
                selectedIndex = selectedMeasureIndex,
                onSelect = selectMeasure,
                onAddFirstNote = { index ->
                    val newId = onAddFirstNoteToEmptyMeasure(index)
                    if (newId != null) selectedNoteId = newId
                },
                onAddWholeRest = { index ->
                    val newId = onAddWholeMeasureRestToEmptyMeasure(index)
                    if (newId != null) selectedNoteId = newId
                },
            )
            Spacer(Modifier.height(6.dp))
            KeySignatureEditor(
                measureIndex = selectedMeasureIndex,
                current = ProofreadingEdits.effectiveKeySignature(model.score, selectedMeasureIndex),
                onSet = { fifths ->
                    onSetKeySignature(selectedMeasureIndex, fifths)
                },
                onSetMode = { mode ->
                    onSetKeyMode(selectedMeasureIndex, mode)
                },
            )
            Spacer(Modifier.height(6.dp))
            TimeSignatureEditor(
                measureIndex = selectedMeasureIndex,
                current = ProofreadingEdits.effectiveTimeSignature(model.score, selectedMeasureIndex),
                onSet = { beats, beatType ->
                    onSetTimeSignature(selectedMeasureIndex, beats, beatType)
                },
            )
            Spacer(Modifier.height(6.dp))
            val candidates = model.proof.fingeringMatches.size
            val stringNumberCandidates = model.proof.stringNumberMatches.size
            val pimaCandidates = model.proof.rightHandMatches.size
            val digitCandidates = model.proof.uncircledFingerMatches.size
            BasicText(
                text = "圈号候选 $candidates 个（可能是弦号或左手指法；选中音后可选用作弦号或左手，不自动写入） · " +
                    "圈内弦号候选 $stringNumberCandidates 个（⑤/⑥） · " +
                    "右手字母候选 $pimaCandidates 个（p/i/m/a，可能含力度记号；选中音后点字母可写入指法） · " +
                    "未圈左手数字候选 $digitCandidates 个（0–4，出版谱常用作指法；选中音后点「左N」写入） · 未映射符号 " +
                    "${model.proof.page.unparsed_symbols.size} 个",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            Spacer(Modifier.height(4.dp))
            QualitySummary(model.quality)
            val savedId = state.savedScoreId
            if (savedId != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        text = "已保存到曲库：$savedId",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(fontSize = 12.sp, color = OK_COLOR),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    SmallButton(
                        text = if (exportInProgress) "导出中…" else "导出 MusicXML",
                        enabled = !exportInProgress,
                    ) {
                        exportInProgress = true
                        exportFailed = false
                        exportMessage = null
                        exportScope.launch {
                            try {
                                val name = musicXmlExportFileName(
                                    title = model.score.meta.title,
                                    sourceName = state.fileName,
                                    fallbackId = savedId,
                                )
                                val bytes = withContext(Dispatchers.Default) {
                                    MusicXmlWriter.write(model.score).encodeToByteArray()
                                }
                                exportMusicXmlFile(name, bytes) { result ->
                                    exportInProgress = false
                                    when (result) {
                                        ScoreExportResult.SAVED -> {
                                            exportFailed = false
                                            exportMessage =
                                                "已导出 $name：在系统保存位置或「文件」App 里可以找到。"
                                        }
                                        ScoreExportResult.CANCELLED -> {
                                            exportMessage = null
                                        }
                                        ScoreExportResult.FAILED -> {
                                            exportFailed = true
                                            exportMessage = "导出失败，请重试。"
                                        }
                                    }
                                }
                            } catch (t: Throwable) {
                                exportInProgress = false
                                exportFailed = true
                                exportMessage = "导出失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
                            }
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = "导出会把已保存的乐谱写成 MusicXML 文件，可从系统保存位置或「文件」App 取走。",
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                )
                exportMessage?.let { message ->
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = message,
                        style = TextStyle(fontSize = 11.sp, color = if (exportFailed) ERROR_COLOR else OK_COLOR),
                    )
                }
            }
            state.saveError?.let { error ->
                Spacer(Modifier.height(6.dp))
                BasicText(text = "保存失败：$error", style = TextStyle(fontSize = 12.sp, color = ERROR_COLOR))
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val acked = state.acknowledged
                if (model.issues.isEmpty()) {
                    BasicText(
                        text = "乐理校验无问题。",
                        style = TextStyle(fontSize = 13.sp, color = OK_COLOR),
                    )
                }
                for (issue in model.issues) {
                    val target = issueTarget(issue, events.keys, measureChoices.size)
                    IssueCard(
                        issue = issue,
                        acknowledged = issueKey(issue) in acked,
                        locatorHint = if (target != null && target.noteId == null) "点此定位" else null,
                        onSelect = {
                            val locate = target
                            if (locate != null) {
                                val noteId = locate.noteId
                                if (noteId != null) {
                                    selectedNoteId = noteId
                                } else {
                                    selectMeasure(locate.measureIndex)
                                }
                            }
                        },
                        onFixSlur = { onFixSlur(issue) },
                        onToggleAck = { onToggleAck(issue) },
                    )
                }
                Spacer(Modifier.height(2.dp))
                if (emptyMeasures.isNotEmpty()) {
                    BasicText(
                        text = "空小节 ${emptyMeasures.size} 个（没有音符也没有休止）",
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    val deleteEmptyMeasure: (Int) -> Unit = { index ->
                        if (model.score.measures.size > 1) {
                            val oldCount = model.score.measures.size
                            val previousNavigated = navigatedMeasureIndex
                            onDeleteMeasure(index)
                            if (previousNavigated != null) {
                                // 删除发生在当前定位小节之前/本身时，把“选中小节”留在相邻小节。
                                navigatedMeasureIndex = when {
                                    previousNavigated > index -> previousNavigated - 1
                                    previousNavigated == index ->
                                        if (index < oldCount - 1) index else index - 1
                                    else -> previousNavigated
                                }.coerceAtLeast(0)
                            }
                        }
                    }
                    for (measure in emptyMeasures) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x14B3261E))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BasicText(
                                text = "第 ${measure.measure_index + 1} 小节 · 显示号 ${measure.number} · " +
                                    "长度 ${measure.duration_ticks} tick",
                                style = TextStyle(fontSize = 12.sp, color = INK),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (pendingEmptyDelete == measure.measure_index) {
                                    BasicText(
                                        text = "将删除该空小节，可在右栏撤销",
                                        style = TextStyle(fontSize = 10.sp, color = ERROR_COLOR),
                                        modifier = Modifier.weight(1f),
                                    )
                                    SmallButton("确认删除", true) {
                                        pendingEmptyDelete = null
                                        deleteEmptyMeasure(measure.measure_index)
                                    }
                                    SmallButton("取消", true) { pendingEmptyDelete = null }
                                } else {
                                    SmallButton("加第一个音", true) {
                                        val newId = onAddFirstNoteToEmptyMeasure(measure.measure_index)
                                        if (newId != null) selectedNoteId = newId
                                    }
                                    SmallButton("放整小节休止", true) {
                                        val newId = onAddWholeMeasureRestToEmptyMeasure(measure.measure_index)
                                        if (newId != null) selectedNoteId = newId
                                    }
                                    SmallButton(
                                        "删除空小节",
                                        model.score.measures.size > 1,
                                    ) { pendingEmptyDelete = measure.measure_index }
                                    if (model.score.measures.size <= 1) {
                                        BasicText(
                                            text = "至少保留一个小节",
                                            style = TextStyle(fontSize = 10.sp, color = MUTED),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
                BasicText(
                    text = "谱面音符 ${orderedEvents.count { !it.is_rest }} 个" +
                        if (orderedEvents.any { it.is_rest }) " · 休止 ${orderedEvents.count { it.is_rest }} 个" else "",
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                for (event in orderedEvents) {
                    val note = recognizedById[event.note_id]
                    val isSelected = event.note_id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) Color(0x1F7A5C3E) else Color.Transparent)
                            .clickable { selectedNoteId = event.note_id }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = event.note_id,
                            style = TextStyle(fontSize = 12.sp, color = MUTED),
                            modifier = Modifier.width(104.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            text = if (event.is_rest) "休止" else (event.pitch_name ?: "—"),
                            style = TextStyle(
                                fontSize = 13.sp,
                                color = INK,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        BasicText(
                            text = note?.let {
                                "第 ${(it.bbox.y * model.decoded.height).roundToInt()} px"
                            } ?: "无原图框",
                            style = TextStyle(fontSize = 11.sp, color = MUTED),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasureNavigator(
    choices: List<ProofreadingMeasureChoice>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onAddFirstNote: (Int) -> Unit,
    onAddWholeRest: (Int) -> Unit,
) {
    val current = choices.getOrNull(selectedIndex) ?: return
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "小节选择：第 ${selectedIndex + 1}/${choices.size} 小节" +
                    " · 显示号 ${current.number} · 事件 ${current.eventCount}" +
                    if (current.isEmpty) " · 空小节" else "",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
                modifier = Modifier.weight(1f),
            )
            SmallButton("上一小节", selectedIndex > 0) { onSelect(selectedIndex - 1) }
            SmallButton("下一小节", selectedIndex < choices.lastIndex) { onSelect(selectedIndex + 1) }
            if (current.isEmpty) {
                SmallButton("加第一个音", true) { onAddFirstNote(current.measureIndex) }
                SmallButton("放整小节休止", true) { onAddWholeRest(current.measureIndex) }
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (choice in choices) {
                val active = choice.measureIndex == selectedIndex
                SmallButton(
                    text = choice.number +
                        (if (choice.isEmpty) "·空" else "") +
                        (if (active) " ✓" else ""),
                    enabled = !active,
                ) { onSelect(choice.measureIndex) }
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "点小节号会选中该小节第一个事件；空小节没有事件，可点「加第一个音」「放整小节休止」或在右栏空小节区删除；" +
                "调号/拍号改的是这里选中的小节",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
        )
    }
}

@Composable
private fun KeySignatureEditor(
    measureIndex: Int,
    current: KeySignature?,
    onSet: (Int) -> Unit,
    onSetMode: (KeyMode) -> Unit,
) {
    val choices = remember { ProofreadingEdits.keySignatureChoices() }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        BasicText(
            text = "调号（第 ${measureIndex + 1} 小节生效）：" +
                (current?.let { ProofreadingEdits.keySignatureLabel(it.fifths, it.mode) } ?: "按 C 大调") +
                " · 选中音符或用上方小节选择，即改该小节起的调号",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (choice in choices) {
                val active = (current?.fifths ?: 0) == choice.fifths
                SmallButton(
                    text = choice.label + if (active) " ✓" else "",
                    enabled = !active,
                ) { onSet(choice.fifths) }
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "调式",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            val currentMode = current?.mode ?: KeyMode.MAJOR
            for (mode in KeyMode.values()) {
                val active = currentMode == mode
                SmallButton(
                    text = (if (mode == KeyMode.MINOR) "小调" else "大调") + if (active) " ✓" else "",
                    enabled = !active,
                ) { onSetMode(mode) }
            }
            BasicText(
                text = "只改调式（大调/小调），不改音高、临时记号与上面的五度圈位置",
                style = TextStyle(fontSize = 10.sp, color = MUTED),
            )
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "按谱面重读：受调号决定的音跟随新调号（音高改变）；有临时记号、" +
                "同小节继承或延音线的音保持原音高；改后重算校验",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
        )
    }
}

@Composable
private fun TimeSignatureEditor(
    measureIndex: Int,
    current: TimeSignature?,
    onSet: (Int, Int) -> Unit,
) {
    val choices = remember { ProofreadingEdits.timeSignatureChoices() }
    val denominators = remember { ProofreadingEdits.timeSignatureDenominators() }
    val currentBeats = current?.beats ?: 4
    val currentBeatType = current?.beat_type ?: 4
    var customBeats by remember(measureIndex, currentBeats, currentBeatType) {
        mutableStateOf(currentBeats)
    }
    var customBeatType by remember(measureIndex, currentBeats, currentBeatType) {
        mutableStateOf(currentBeatType)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        BasicText(
            text = "拍号（第 ${measureIndex + 1} 小节生效）：" +
                (current?.let { "${it.beats}/${it.beat_type}" } ?: "未声明") +
                " · 选中音符或用上方小节选择，即改该小节起的拍号",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (choice in choices) {
                val active = current?.beats == choice.beats && current.beat_type == choice.beatType
                SmallButton(
                    text = choice.label + if (active) " ✓" else "",
                    enabled = !active,
                ) { onSet(choice.beats, choice.beatType) }
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "自定义",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            BasicText(
                text = "拍数",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            SmallButton("−", customBeats > 1) { customBeats -= 1 }
            BasicText(
                text = customBeats.toString(),
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            SmallButton("+", customBeats < 32) { customBeats += 1 }
            BasicText(
                text = "1–32",
                style = TextStyle(fontSize = 10.sp, color = MUTED),
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "分母",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            for (denominator in denominators) {
                val active = customBeatType == denominator
                SmallButton(
                    text = denominator.toString() + if (active) " ✓" else "",
                    enabled = !active,
                ) { customBeatType = denominator }
            }
            val valid = ProofreadingEdits.isValidTimeSignature(customBeats, customBeatType)
            val same = current != null &&
                currentBeats == customBeats &&
                currentBeatType == customBeatType
            SmallButton(
                text = "应用 ${customBeats}/${customBeatType}",
                enabled = valid && !same,
            ) { onSet(customBeats, customBeatType) }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "只改拍号（小节线预算），不改音符时值；改后立即重算校验。" +
                "自定义可设拍数 1–32、分母 1/2/4/8/16/32，应用前先确认「应用 N/D」",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
        )
    }
}

@Composable
private fun SlurControls(
    score: Score,
    selectedNoteId: String,
    selectedEvent: Event,
    anchorNoteId: String?,
    slurs: List<Slur>,
    eventsById: Map<String, Event>,
    orderedIds: List<String>,
    onSetAnchor: (String?) -> Unit,
    onAddSlur: (String, String) -> Unit,
    onDeleteSlur: (String) -> Unit,
    onSetSlurKind: (String, SlurKind) -> Unit,
) {
    val related = slurs.filter {
        it.from_note_id == selectedNoteId || it.to_note_id == selectedNoteId
    }
    val anchorEvent = anchorNoteId?.let { eventsById[it] }
    val selectedIndex = orderedIds.indexOf(selectedNoteId)
    val anchorIndex = anchorNoteId?.let { orderedIds.indexOf(it) } ?: -1
    val samePitch = anchorEvent?.pitch_midi != null &&
        selectedEvent.pitch_midi != null &&
        anchorEvent.pitch_midi == selectedEvent.pitch_midi
    val sameMoment = anchorEvent != null &&
        anchorEvent.measure_index == selectedEvent.measure_index &&
        anchorEvent.onset_tick == selectedEvent.onset_tick &&
        !anchorEvent.is_grace && !selectedEvent.is_grace
    val canAdd = !selectedEvent.is_rest &&
        anchorNoteId != null &&
        anchorEvent != null &&
        !anchorEvent.is_rest &&
        anchorIndex >= 0 &&
        selectedIndex > anchorIndex &&
        !samePitch &&
        !sameMoment
    val anchorHint = when {
        selectedEvent.is_rest -> "休止符不能作连音端点"
        anchorNoteId == null -> "新线为连音（legato）；点「设为起点」后再点它后面的音作终点"
        anchorNoteId == selectedNoteId -> "起点已设为当前音；再选它后面的音"
        anchorEvent == null -> "起点已不在当前谱面，请取消后重新选择"
        anchorEvent.is_rest -> "起点是休止符，不能连音"
        anchorIndex < 0 || selectedIndex < 0 -> "找不到起点或终点的顺序"
        selectedIndex <= anchorIndex -> "终点必须在起点之后"
        samePitch -> "两端同音高：同音相连属于延音线，不能新建连音线"
        sameMoment -> "同一时刻的两个音不能新建连音线"
        else -> "从 $anchorNoteId 连到 $selectedNoteId（legato）"
    }
    Spacer(Modifier.height(4.dp))
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "连音线",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.width(44.dp),
            )
            if (anchorNoteId == null) {
                SmallButton("设为起点", !selectedEvent.is_rest) { onSetAnchor(selectedNoteId) }
            } else if (anchorNoteId == selectedNoteId) {
                SmallButton("取消起点", true) { onSetAnchor(null) }
            } else {
                SmallButton("连到起点", canAdd) { onAddSlur(anchorNoteId, selectedNoteId) }
                SmallButton("取消", true) { onSetAnchor(null) }
            }
            BasicText(
                text = anchorHint,
                style = TextStyle(fontSize = 10.sp, color = MUTED),
                modifier = Modifier.weight(1f),
            )
        }
        for (slur in related) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = "${ProofreadingEdits.slurKindLabel(slur.kind)} " +
                            "${slur.from_note_id} → ${slur.to_note_id}",
                        style = TextStyle(fontSize = 11.sp, color = INK),
                        modifier = Modifier.weight(1f),
                    )
                    SmallButton("删除", true) { onDeleteSlur(slur.slur_id) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (kind in ProofreadingEdits.slurKindChoices()) {
                        val active = slur.kind == kind
                        val blocked = !active &&
                            ProofreadingEdits.changeSlurKindBlockReason(score, slur.slur_id, kind) != null
                        SmallButton(
                            text = ProofreadingEdits.slurKindLabel(kind) + if (active) " ✓" else "",
                            enabled = !active && !blocked,
                        ) { onSetSlurKind(slur.slur_id, kind) }
                    }
                }
                val blockReason = ProofreadingEdits.slurKindChoices().firstNotNullOfOrNull { kind ->
                    if (kind == slur.kind) {
                        null
                    } else {
                        ProofreadingEdits.changeSlurKindBlockReason(score, slur.slur_id, kind)
                    }
                }
                if (blockReason != null) {
                    BasicText(
                        text = blockReason,
                        style = TextStyle(fontSize = 10.sp, color = WARN_COLOR),
                        modifier = Modifier.padding(start = 44.dp),
                    )
                }
            }
        }
        if (related.isNotEmpty()) {
            BasicText(
                text = "改成击弦/勾弦会清空目标音右手字母（F-03）；删除后可在右栏「撤销」恢复；" +
                    "已有连音线只有选中其端点时才会列出",
                style = TextStyle(fontSize = 10.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun TieControls(
    score: Score,
    selectedNoteId: String,
    selectedEvent: Event,
    anchorNoteId: String?,
    eventsById: Map<String, Event>,
    orderedIds: List<String>,
    onSetAnchor: (String?) -> Unit,
    onAddTie: (String, String) -> Unit,
    onDeleteTie: (String) -> Unit,
    onDeleteTieLink: (String, String) -> Unit,
) {
    val selectedGroupId = selectedEvent.tie?.tie_group_id
    val groupMembers = if (selectedGroupId == null) {
        emptyList()
    } else {
        orderedIds.mapNotNull { eventsById[it] }.filter { it.tie?.tie_group_id == selectedGroupId }
    }
    val anchorEvent = anchorNoteId?.let { eventsById[it] }
    val anchorCanStart = anchorEvent != null &&
        !anchorEvent.is_rest &&
        !anchorEvent.is_grace &&
        anchorEvent.pitch_midi != null
    val selectedCanStart = !selectedEvent.is_rest &&
        !selectedEvent.is_grace &&
        selectedEvent.pitch_midi != null
    val blockReason = if (anchorNoteId != null && anchorNoteId != selectedNoteId) {
        ProofreadingEdits.addTieBlockReason(score, anchorNoteId, selectedNoteId)
    } else {
        null
    }
    val anchorHint = when {
        selectedEvent.is_rest -> "休止符不能作延音线端点"
        anchorNoteId == null -> "同音相连用延音线：先点「设为同音起点」，再点它后面的同音"
        anchorNoteId == selectedNoteId -> "同音起点已设为当前音；再选它后面的同音"
        anchorEvent == null -> "起点已不在当前谱面，请取消后重新选择"
        blockReason != null -> blockReason
        else -> "从 $anchorNoteId 连到 $selectedNoteId（延音线）"
    }
    Spacer(Modifier.height(4.dp))
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "延音线",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.width(44.dp),
            )
            if (anchorNoteId == null) {
                SmallButton("设为同音起点", selectedCanStart) { onSetAnchor(selectedNoteId) }
            } else if (anchorNoteId == selectedNoteId) {
                SmallButton("取消起点", true) { onSetAnchor(null) }
            } else {
                SmallButton("连到起点", anchorCanStart && blockReason == null) {
                    onAddTie(anchorNoteId, selectedNoteId)
                }
                SmallButton("取消", true) { onSetAnchor(null) }
            }
            BasicText(
                text = anchorHint,
                style = TextStyle(fontSize = 10.sp, color = MUTED),
                modifier = Modifier.weight(1f),
            )
        }
        if (selectedGroupId != null) {
            val links = ProofreadingEdits.tieLinks(score, selectedGroupId)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "延音 " + groupMembers.joinToString(" → ") { it.note_id },
                    style = TextStyle(fontSize = 11.sp, color = INK),
                    modifier = Modifier.weight(1f),
                )
                SmallButton("删除整条链", true) { onDeleteTie(selectedGroupId) }
            }
            if (links.isNotEmpty()) {
                BasicText(
                    text = "逐段断开（只拆成两条链）",
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                )
                for (link in links) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "${link.fromNoteId} → ${link.toNoteId}",
                            style = TextStyle(fontSize = 11.sp, color = INK),
                            modifier = Modifier.weight(1f),
                        )
                        SmallButton("断开此段", true) {
                            onDeleteTieLink(link.fromNoteId, link.toNoteId)
                        }
                    }
                }
                BasicText(
                    text = "整条链删除只清延音状态；断开不会恢复连上终点时清掉的右手",
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                )
            } else {
                BasicText(
                    text = "延音终点右手为空（连上时已清除）",
                    style = TextStyle(fontSize = 10.sp, color = MUTED),
                )
            }
        }
    }
}

@Composable
private fun NoteEditControls(
    noteId: String,
    pitchMidi: Int?,
    isRest: Boolean,
    isGrace: Boolean,
    tieLinked: Boolean,
    durationTick: Long,
    ticksPerQuarter: Int,
    onTranspose: (String, Int) -> Unit,
    currentStep: PitchStep?,
    currentAlter: Int,
    currentOctave: Int?,
    onSetPitch: (PitchStep, Int) -> Unit,
    spellingAlternative: NoteSpelling?,
    onToggleSpelling: () -> Unit,
    onDelete: () -> Unit,
    onInsert: (Boolean) -> Unit,
    onAddSimultaneousNote: () -> Unit,
    onInsertRest: (Boolean) -> Unit,
    onRestToFirstNote: () -> Unit,
    onReplaceWithRest: () -> Unit,
    noteToRestBlockReason: String?,
    onSetDuration: (String, Long) -> Unit,
) {
    val midi = pitchMidi ?: 0
    val pitchEditable = !isRest && !isGrace && pitchMidi != null
    val directPitchEditable = pitchEditable && currentStep != null && currentOctave != null
    val restInsertable = !isGrace && durationTick > 0L
    val shorter = if (isGrace) null else ProofreadingEdits.adjacentDuration(durationTick, ticksPerQuarter, -1)
    val longer = if (isGrace) null else ProofreadingEdits.adjacentDuration(durationTick, ticksPerQuarter, 1)
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "音高", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        SmallButton("−8度", pitchEditable && midi - 12 in 0..127) { onTranspose(noteId, -12) }
        SmallButton("−半音", pitchEditable && midi - 1 in 0..127) { onTranspose(noteId, -1) }
        SmallButton("＋半音", pitchEditable && midi + 1 in 0..127) { onTranspose(noteId, 1) }
        SmallButton("＋8度", pitchEditable && midi + 12 in 0..127) { onTranspose(noteId, 12) }
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "音名", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        for (step in PitchStep.values()) {
            SmallButton(
                text = if (currentStep == step) "${step.wire}✓" else step.wire,
                enabled = directPitchEditable,
            ) { onSetPitch(step, 0) }
        }
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "升降", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        val natural = currentStep
        SmallButton(
            text = if (currentAlter == 0) "还原✓" else "还原",
            enabled = directPitchEditable && natural != null,
        ) { natural?.let { onSetPitch(it, 0) } }
        SmallButton(
            text = if (currentAlter == 1) "升♯✓" else "升♯",
            enabled = directPitchEditable && natural != null,
        ) { natural?.let { onSetPitch(it, 1) } }
        SmallButton(
            text = if (currentAlter == -1) "降♭✓" else "降♭",
            enabled = directPitchEditable && natural != null,
        ) { natural?.let { onSetPitch(it, -1) } }
        BasicText(
            text = when {
                isRest -> "休止符没有音名"
                isGrace -> "装饰音不改音高"
                directPitchEditable ->
                    "点音名改成同名音（八度不变），再点升降；八度用上方 ±8度"
                else -> "缺少音名拼写，无法直选"
            },
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
    }
    if (tieLinked) {
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "所选音在延音链中：改音高会同步整条链（一次撤销全部恢复）",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "拼写", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        SmallButton(
            text = spellingAlternative?.let { "改为 ${it.name}" } ?: "等音改写",
            enabled = spellingAlternative != null,
        ) { onToggleSpelling() }
        BasicText(
            text = if (spellingAlternative != null) {
                "只改记谱拼写，不改变发声音高；同一延音链一起改"
            } else {
                "自然音与休止符没有可切换的常用等音写法"
            },
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "时值", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        SmallButton("−", shorter != null) { shorter?.let { onSetDuration(noteId, it) } }
        BasicText(
            text = if (isGrace) "装饰音（0）" else ProofreadingEdits.durationLabel(durationTick, ticksPerQuarter),
            style = TextStyle(fontSize = 12.sp, color = INK),
            modifier = Modifier.weight(1f),
        )
        SmallButton("＋", longer != null) { longer?.let { onSetDuration(noteId, it) } }
    }
    if (!isGrace) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(text = "三连音", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (choice in ProofreadingEdits.tripletDurationChoices(ticksPerQuarter)) {
                    val active = durationTick == choice.ticks
                    SmallButton(
                        text = choice.label + if (active) "✓" else "",
                        enabled = !active,
                    ) { onSetDuration(noteId, choice.ticks) }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "把所选音改成 3:2 连音时值；后续音按新时值顺延，一组三连音请按顺序逐音点。" +
                "只改时值，不改连音线/延音；OMR 读出的三连音会显示为「三连音1/8」",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    Spacer(Modifier.height(2.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(
            text = (if (isRest) "休止符只能改时值" else "修改后立即重算乐理校验；保存前请确认所有错误") +
                "；删除后可在右栏「撤销」",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
        SmallButton(
            text = if (isRest) "删除休止" else "删除此音",
            enabled = true,
            onClick = onDelete,
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "缺音", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        SmallButton("前插一个音", pitchEditable) { onInsert(true) }
        SmallButton("后插一个音", pitchEditable) { onInsert(false) }
        SmallButton("休止换音", isRest && durationTick > 0L) { onRestToFirstNote() }
        BasicText(
            text = "音符：复制所选音的音高与时值；休止：原位、同时值换成默认音高的音；装饰音不可作锚点",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "同奏", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        SmallButton("加同奏音", pitchEditable) { onAddSimultaneousNote() }
        BasicText(
            text = "补漏识别的和弦音：在所选音同一时刻叠加一个同音高、同时值的独立音，" +
                "随后用＋半音改成目标音高；不改变小节长度",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "缺休止", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(40.dp))
        SmallButton("前插休止", restInsertable) { onInsertRest(true) }
        SmallButton("后插休止", restInsertable) { onInsertRest(false) }
        BasicText(
            text = if (restInsertable) {
                "补漏识别的休止：复制所选事件时值，插在它前/后；插入后可在右栏撤销"
            } else {
                "装饰音没有时值，不能作插入锚点"
            },
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(text = "休止", style = TextStyle(fontSize = 12.sp, color = MUTED), modifier = Modifier.width(30.dp))
        SmallButton("音换休止", noteToRestBlockReason == null) { onReplaceWithRest() }
        BasicText(
            text = noteToRestBlockReason
                ?: "把所选音原位换成同时值休止符；和弦整组换成一条，可在右栏撤销",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 校对页试听（T-0507）：按当前校正后的谱合成音频并播放，用来确认改的音高/时值/延音听起来对不对。
 *
 * 只复用看谱页同一套 PlaybackPlanBuilder + PlaybackAudioSynth + PlaybackPlayer，不改识别、校验或导出。
 * - 合成在后台线程；期间按钮置灰并显示「正在合成试听音频…」；
 * - 谱面一改（改音高/时值、增删音等）旧音频立刻停止并释放，避免听到与界面不一致的结果；
 * - 离开校对页释放播放器；播完自动回到「试听」；
 * - 试听状态不写乐谱、不进撤销历史、不影响「尚未保存」。
 */
@Composable
private fun ProofreadingPlaybackRow(score: Score, selectedNoteId: String? = null) {
    val scope = rememberCoroutineScope()
    val latestScore by rememberUpdatedState(score)
    var player by remember { mutableStateOf<PlaybackPlayer?>(null) }
    var preparedScore by remember { mutableStateOf<Score?>(null) }
    var preparedFrom by remember { mutableStateOf<String?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var positionSeconds by remember { mutableStateOf(0.0) }
    var durationSeconds by remember { mutableStateOf(0.0) }
    var message by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableStateOf(0) }

    fun dropPlayer() {
        player?.release()
        player = null
        preparedScore = null
        preparedFrom = null
        playing = false
        preparing = false
        positionSeconds = 0.0
        durationSeconds = 0.0
    }

    // 谱面改了，之前合成的音频就是旧谱：停掉并丢弃，下次点试听重新合成。
    LaunchedEffect(score) {
        generation += 1
        dropPlayer()
        message = null
    }

    DisposableEffect(Unit) {
        onDispose { player?.release() }
    }

    // 播放时钟轮询（与看谱页一样读音频时钟，不按墙上时间累加）；播完自动回到待播状态。
    LaunchedEffect(playing, player) {
        val current = player ?: return@LaunchedEffect
        if (!playing) return@LaunchedEffect
        while (playing) {
            current.update()
            positionSeconds = current.positionSeconds
            if (current.state != PlaybackState.PLAYING) {
                playing = false
                positionSeconds = 0.0
                break
            }
            delay(100)
        }
    }

    // from = null 从曲首播放；否则从选中音的第一次出现起播（休止/找不到时由纯函数退回整首）。
    // 合成期间谱面变化或改从别处起播，用 generation 丢掉旧音频，避免播到与界面不一致的结果。
    fun beginFrom(from: String?) {
        if (preparing) return
        val current = player
        if (current != null && preparedScore == score && preparedFrom == from) {
            current.stop()
            if (current.start()) {
                playing = true
                positionSeconds = 0.0
                message = null
            } else {
                message = "无法播放：音频设备不可用"
            }
            return
        }
        generation += 1
        val capturedGeneration = generation
        current?.stop()
        current?.release()
        player = null
        preparedScore = null
        preparedFrom = null
        playing = false
        positionSeconds = 0.0
        durationSeconds = 0.0
        preparing = true
        message = "正在合成试听音频…"
        scope.launch {
            val built = runCatching {
                withContext(Dispatchers.Default) {
                    val plan = proofreadingPlaybackPlan(score, from)
                    if (plan.events.isEmpty()) null else plan to PlaybackAudioSynth.synthesizeWav(plan)
                }
            }
            if (capturedGeneration != generation || latestScore != score) {
                // 合成期间谱面变了（或已重新开始合成）：这份音频是旧谱/旧起点的，丢弃。
                return@launch
            }
            preparing = false
            val result = built.getOrNull()
            if (built.isFailure) {
                message = "试听失败：${built.exceptionOrNull()?.message ?: "未知错误"}"
            } else if (result == null) {
                message = "没有可试听的音符（整页没有发声音符）"
            } else {
                val (plan, wav) = result
                val p = PlaybackPlayer(plan, createPlaybackAudio())
                if (p.loadWav(wav)) {
                    player = p
                    preparedScore = score
                    preparedFrom = from
                    durationSeconds = p.durationSeconds
                    if (p.start()) {
                        playing = true
                        positionSeconds = p.positionSeconds
                        message = null
                    } else {
                        message = "无法播放：音频设备不可用"
                    }
                } else {
                    p.release()
                    message = "无法播放：音频设备不可用"
                }
            }
        }
    }

    val onToggle: () -> Unit = {
        if (playing) {
            player?.stop()
            playing = false
            positionSeconds = 0.0
            message = null
        } else {
            beginFrom(null)
        }
    }

    val shownPosition = (positionSeconds * 10).roundToInt() / 10.0
    val shownDuration = (durationSeconds * 10).roundToInt() / 10.0
    val statusText = when {
        preparing -> "正在合成试听音频…"
        playing -> "试听中 $shownPosition / $shownDuration s · " +
            (preparedFrom?.let { "从 $it 起" } ?: "按当前校正后的谱")
        message != null -> message.orEmpty()
        else -> "按当前校正后的谱合成音频（含反复/跳转；与看谱页同一音源）"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SmallButton(
                text = if (playing) "停止试听" else "试听",
                enabled = !preparing,
            ) { onToggle() }
            SmallButton(
                text = "从选中音试听",
                enabled = selectedNoteId != null && !preparing,
            ) { beginFrom(selectedNoteId) }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = statusText,
            style = TextStyle(
                fontSize = 10.sp,
                color = if (message != null && !playing && !preparing) WARN_COLOR else MUTED,
            ),
        )
    }
}

@Composable
private fun SmallButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) ACCENT else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        style = TextStyle(fontSize = 12.sp, color = if (enabled) Color.White else DISABLED_FG),
    )
}

/**
 * 选中音的人工指法编辑：左手 1–4、弦号 1–6、品位 0–19、右手 p/i/m/a 都可以直接改，
 * 不需要等 OMR 认出候选（五线谱识别不产出品位）；「清除本音指法」把四个通道一起清空。
 * 品位 0 是空弦，点击后左手手指按契约清空；每次点击都要把其余通道的当前值传回去。
 */
@Composable
private fun ManualFingeringControls(
    noteId: String,
    event: Event,
    onSet: (String, Int?, Int?, String?, Int?) -> Unit,
) {
    val sourceLabel = when (event.fingering_source) {
        FingeringSource.AUTO -> "自动"
        FingeringSource.USER -> "人工"
        FingeringSource.IMPORTED -> "导入"
        FingeringSource.ORIGINAL_PRINT -> "原谱"
        null -> "无"
    }
    val hasFingering = event.left_finger != null || event.string_id != null ||
        event.fret != null || event.right_finger != null || event.fingering_source != null
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "人工指法（当前来源：$sourceLabel）",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.weight(1f),
            )
            SmallButton("清除本音指法", hasFingering) { onSet(noteId, null, null, null, null) }
        }
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "左手",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            for (finger in 1..4) {
                SmallButton(
                    text = finger.toString() + if (event.left_finger == finger) " ✓" else "",
                    enabled = true,
                ) { onSet(noteId, finger, event.string_id, event.right_finger, event.fret) }
            }
            Spacer(Modifier.width(6.dp))
            BasicText(text = "弦", style = TextStyle(fontSize = 12.sp, color = MUTED))
            for (stringNumber in 1..6) {
                SmallButton(
                    text = stringNumber.toString() + if (event.string_id == stringNumber) " ✓" else "",
                    enabled = true,
                ) { onSet(noteId, event.left_finger, stringNumber, event.right_finger, event.fret) }
            }
            Spacer(Modifier.width(6.dp))
            BasicText(text = "右手", style = TextStyle(fontSize = 12.sp, color = MUTED))
            for (letter in listOf("p", "i", "m", "a")) {
                SmallButton(
                    text = letter + if (event.right_finger == letter) " ✓" else "",
                    enabled = true,
                ) { onSet(noteId, event.left_finger, event.string_id, letter, event.fret) }
            }
        }
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(text = "品", style = TextStyle(fontSize = 12.sp, color = MUTED))
            for (fret in 0..19) {
                SmallButton(
                    text = fret.toString() + if (event.fret == fret) " ✓" else "",
                    enabled = true,
                ) { onSet(noteId, event.left_finger, event.string_id, event.right_finger, fret) }
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "点选只改对应通道；人工写入后整音来源记为 USER，下面识别候选的「采用」仍记原谱。" +
                "品位 0=空弦（左手手指按契约清空），五线谱识别不给品位，需要手填；" +
                "同弦同刻不同品会报 STRING_FRET_CONFLICT。当前：" +
                (event.string_id?.let { "${it}弦" } ?: "弦未定") + " · " +
                (event.fret?.let { "${it}品" } ?: "品位未定") + " · " +
                (event.left_finger?.let { "左$it" } ?: "左手未定") + " · " +
                (event.right_finger ?: "右手未定"),
            style = TextStyle(fontSize = 10.sp, color = MUTED),
        )
    }
}

@Composable
private fun IssueCard(
    issue: Issue,
    acknowledged: Boolean,
    locatorHint: String?,
    onSelect: () -> Unit,
    onFixSlur: () -> Unit,
    onToggleAck: () -> Unit,
) {
    val color = when (issue.severity) {
        IssueSeverity.ERROR -> ERROR_COLOR
        IssueSeverity.WARN -> WARN_COLOR
        IssueSeverity.INFO -> INFO_COLOR
    }
    val label = when (issue.severity) {
        IssueSeverity.ERROR -> "错误"
        IssueSeverity.WARN -> "警告"
        IssueSeverity.INFO -> "提示"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.07f))
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "$label · ${issue.code}",
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color),
                modifier = Modifier.weight(1f),
            )
            if (acknowledged) {
                BasicText(text = "已确认保留", style = TextStyle(fontSize = 11.sp, color = OK_COLOR))
            }
        }
        Spacer(Modifier.height(3.dp))
        BasicText(text = issue.message, style = TextStyle(fontSize = 13.sp, color = INK))
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "小节 ${(issue.measure_index ?: -1) + 1} · ${issue.note_id ?: locatorHint ?: "无定位"}",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
        Spacer(Modifier.height(6.dp))
        Row {
            if (canFixSlurAsTie(issue)) {
                PillButton("转为延音线", enabled = true, onClick = onFixSlur)
                Spacer(Modifier.width(8.dp))
            }
            PillButton(
                text = if (acknowledged) "取消确认" else "确认保留",
                enabled = true,
                onClick = onToggleAck,
            )
        }
    }
}

@Composable
private fun PageOverlay(
    model: ProofreadingModel,
    selectedNoteId: String?,
    onSelectNote: (String) -> Unit,
    zoom: Float,
    modifier: Modifier = Modifier,
) {
    val currentIds = model.score.measures
        .flatMap { it.voices }
        .flatMap { it.events }
        .map { it.note_id }
        .toSet()
    val notes = model.proof.page.recognized_notes.filter { it.note_id in currentIds }
    val unparsedSymbols = model.proof.page.unparsed_symbols.filter { symbol ->
        val restNoteId = symbol.symbol_id
            .takeIf { it.startsWith("rest-") }
            ?.removePrefix("rest-")
        restNoteId == null || restNoteId in currentIds
    }
    BoxWithConstraints(modifier = modifier) {
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()
        val density = LocalDensity.current
        val viewportWidth = with(density) { maxWidth.toPx() }
        val viewportHeight = with(density) { maxHeight.toPx() }
        val contentWidth = maxWidth * zoom
        val contentHeight = maxHeight * zoom
        fun noteCenterInCanvas(noteId: String): Pair<Float, Float>? {
            val box = notes.firstOrNull { it.note_id == noteId }?.bbox ?: return null
            val rect = ProofreadingViewport.fit(
                model.decoded.width, model.decoded.height,
                viewportWidth * zoom, viewportHeight * zoom,
            )
            if (rect.width <= 0f || rect.height <= 0f) return null
            val cx = rect.left + (box.x + box.width / 2).toFloat() * rect.width
            val cy = rect.top + (box.y + box.height / 2).toFloat() * rect.height
            return cx to cy
        }
        fun noteFullyVisible(noteId: String): Boolean {
            val box = notes.firstOrNull { it.note_id == noteId }?.bbox ?: return true
            val rect = ProofreadingViewport.fit(
                model.decoded.width, model.decoded.height,
                viewportWidth * zoom, viewportHeight * zoom,
            )
            if (rect.width <= 0f || rect.height <= 0f) return true
            val left = rect.left + box.x.toFloat() * rect.width
            val top = rect.top + box.y.toFloat() * rect.height
            val right = left + box.width.toFloat() * rect.width
            val bottom = top + box.height.toFloat() * rect.height
            return left >= hScroll.value && right <= hScroll.value + viewportWidth &&
                top >= vScroll.value && bottom <= vScroll.value + viewportHeight
        }
        suspend fun centerOn(noteId: String?): Boolean {
            val center = noteId?.let { noteCenterInCanvas(it) } ?: return false
            hScroll.scrollTo((center.first - viewportWidth / 2f).roundToInt())
            vScroll.scrollTo((center.second - viewportHeight / 2f).roundToInt())
            return true
        }
        // 档位变化后把滚动位置放到选中音（没有就放整页）的正中，避免只看到原图左上角；
        // 等一帧让滚动容器完成布局，maxValue 才是新的上限。
        LaunchedEffect(zoom) {
            withFrameNanos { }
            if (!centerOn(selectedNoteId) || zoom <= 1f) {
                hScroll.scrollTo(((viewportWidth * (zoom - 1f)) / 2f).roundToInt())
                vScroll.scrollTo(((viewportHeight * (zoom - 1f)) / 2f).roundToInt())
            }
        }
        // 放大状态下从右栏选中一个不在视野里的音时，把它滚到视野中间；
        // 已经完整可见的音不动，免得点原图选中时页面在手指下跳走。
        LaunchedEffect(selectedNoteId, zoom, viewportWidth, viewportHeight) {
            if (zoom <= 1f) return@LaunchedEffect
            val noteId = selectedNoteId ?: return@LaunchedEffect
            withFrameNanos { }
            if (noteFullyVisible(noteId)) return@LaunchedEffect
            centerOn(noteId)
        }
        var canvasSize by remember { mutableStateOf(IntSize.Zero) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll)
                .verticalScroll(vScroll),
        ) {
            Canvas(
                modifier = Modifier
                    .width(contentWidth)
                    .height(contentHeight)
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(model, canvasSize) {
                        detectTapGestures { position ->
                            val point = ProofreadingViewport.normalizeTap(
                                model.decoded.width, model.decoded.height,
                                canvasSize.width.toFloat(), canvasSize.height.toFloat(),
                                position.x, position.y,
                            ) ?: return@detectTapGestures
                            val (nx, ny) = point
                            // Nearest recognized-note bbox center in normalized coordinates.
                            var best: String? = null
                            var bestDistance = Float.MAX_VALUE
                            for (note in notes) {
                                val b = note.bbox
                                val cx = (b.x + b.width / 2).toFloat()
                                val cy = (b.y + b.height / 2).toFloat()
                                val dx = nx - cx
                                val dy = ny - cy
                                val dist = dx * dx + dy * dy
                                if (dist < bestDistance) {
                                    bestDistance = dist
                                    best = note.note_id
                                }
                            }
                            if (best != null && bestDistance <= 0.015f * 0.015f * 4f) {
                                onSelectNote(best)
                            }
                        }
                    },
            ) {
                val rect = ProofreadingViewport.fit(
                    model.decoded.width, model.decoded.height,
                    size.width, size.height,
                )
                if (rect.width <= 0f || rect.height <= 0f) return@Canvas
                drawImage(
                    image = model.decoded.bitmap,
                    dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                    dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
                )
                fun drawBox(b: BoundingBox, color: Color, stroke: Float, fill: Color? = null) {
                    val x = rect.left + (b.x * rect.width).toFloat()
                    val y = rect.top + (b.y * rect.height).toFloat()
                    val w = max(1f, (b.width * rect.width).toFloat())
                    val h = max(1f, (b.height * rect.height).toFloat())
                    if (fill != null) drawRect(color = fill, topLeft = Offset(x, y), size = Size(w, h))
                    drawRect(
                        color = color,
                        topLeft = Offset(x, y),
                        size = Size(w, h),
                        style = Stroke(width = stroke),
                    )
                }
                for (note in notes) {
                    val selected = note.note_id == selectedNoteId
                    drawBox(
                        b = note.bbox,
                        color = if (selected) ACCENT else Color(0xAA4A4540),
                        stroke = if (selected) 3f else 1.2f,
                        fill = if (selected) ACCENT.copy(alpha = 0.18f) else null,
                    )
                }
                for (symbol in unparsedSymbols) {
                    drawBox(b = symbol.bbox, color = Color(0x554A4540), stroke = 1f)
                }
            }
        }
    }
}
