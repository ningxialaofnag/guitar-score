package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.roundToInt
import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationEditing
import com.guitarscore.app.annotation.AnnotationHistory
import com.guitarscore.app.annotation.AnnotationStroke
import com.guitarscore.app.annotation.AnnotationSyncBridge
import com.guitarscore.app.annotation.AnnotationSyncEvent
import com.guitarscore.app.annotation.AnnotatedPageView
import com.guitarscore.app.annotation.buildDemoStroke
import com.guitarscore.app.annotation.platformAnnotationStore
import com.guitarscore.app.annotation.platformOriginalInkStore
import com.guitarscore.app.omr.OmrCancelledException
import com.guitarscore.app.omr.OmrTimeoutException
import com.guitarscore.app.omr.OmrUiState
import com.guitarscore.app.omr.OmrLeaveConfirmDialog
import com.guitarscore.app.omr.MAX_SCAN_PHOTO_PAGES
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.app.omr.ProofreadingEdits
import com.guitarscore.app.omr.ProofreadingModel
import com.guitarscore.app.omr.ProofreadingScreen
import com.guitarscore.app.omr.QueuedProofreading
import com.guitarscore.app.omr.cachedProofreadingModel
import com.guitarscore.app.omr.decodeRecognitionPage
import com.guitarscore.app.omr.issueKey
import com.guitarscore.app.omr.PageInspection
import com.guitarscore.app.omr.RecognitionPickResult
import com.guitarscore.app.omr.RecognitionPhotosPickResult
import com.guitarscore.app.omr.RecognitionSource
import com.guitarscore.app.omr.inspectPickedPage
import com.guitarscore.app.omr.pickRecognitionPhotos
import com.guitarscore.app.omr.pickRecognitionSource
import com.guitarscore.app.omr.recognitionPageCount
import com.guitarscore.app.omr.recognizePickedFile
import com.guitarscore.app.omr.withoutDecoded
import com.guitarscore.app.performance.PerformanceKeyHub
import com.guitarscore.app.performance.PedalAction
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.core.layout.AnnotationLevel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import com.guitarscore.ui.edit.FingeringDragModel
import com.guitarscore.ui.edit.FingeringEditBar
import com.guitarscore.ui.edit.FingeringEditOptionView
import com.guitarscore.ui.edit.FingeringEditRow
import com.guitarscore.ui.edit.fingeringDragModel
import com.guitarscore.ui.edit.fingeringDragSlots
import com.guitarscore.ui.edit.fingeringDragTarget
import com.guitarscore.ui.edit.optionLabel
import com.guitarscore.ui.ScoreNoteHit
import com.guitarscore.ui.scoreNoteHitOnPage
import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.audio.createPlatformAudioCapture
import com.guitarscore.app.audio.practiceAudioCaptureForAcceptance
import com.guitarscore.app.metronome.ClickTrack
import com.guitarscore.app.metronome.MetronomeBeat
import com.guitarscore.app.metronome.MetronomePanel
import com.guitarscore.app.metronome.MetronomeScoreContext
import com.guitarscore.app.metronome.MetronomeScoreStart
import com.guitarscore.app.metronome.MetronomeSpec
import com.guitarscore.app.metronome.createMetronomeAudio
import com.guitarscore.app.metronome.decodeMetronomeSpec
import com.guitarscore.app.metronome.decodeMetronomeScoreSettings
import com.guitarscore.app.metronome.encodeMetronomeSpec
import com.guitarscore.app.metronome.encodeMetronomeScoreSettings
import com.guitarscore.app.metronome.metronomeBeatAt
import com.guitarscore.app.metronome.metronomeOwnerLeftScore
import com.guitarscore.app.practice.PracticeController
import com.guitarscore.app.practice.PracticeTranscription
import com.guitarscore.app.practice.practiceTimelineFromPage
import com.guitarscore.app.tuner.TunerPreferences
import com.guitarscore.app.tuner.TunerPanel
import com.guitarscore.app.tuner.TunerTuning
import com.guitarscore.app.tuner.decodeTunerPreferences
import com.guitarscore.app.tuner.encodeTunerPreferences
import com.guitarscore.app.practice.PracticeUiState
import com.guitarscore.core.audio.MeasureDigest
import com.guitarscore.core.audio.PracticeMark
import com.guitarscore.core.audio.PracticeDigest
import com.guitarscore.core.audio.PracticeLiveSnapshot
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Strictness
import com.guitarscore.app.playback.PlaybackAudioSynth
import com.guitarscore.app.playback.PlaybackAudio
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.PlaybackState
import com.guitarscore.app.playback.createPlaybackAudio
import com.guitarscore.app.telemetry.AppTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

/*
 * iPad 客户端外壳的界面（T-0303）：**曲库 → 整页看谱**两屏。
 *
 * 为什么界面写在外壳模块里，而不是 :ui：
 * :ui 是「渲染层」（只认 LayoutResult，没有 Score/时间轴）；曲库与装载是应用层的事，
 * 它的依赖表不该被业务装配污染。界面只做两件事：
 *   1. 列曲库条目、点进去；
 *   2. 把装载出来的 LayoutResult 交给 :ui 的渲染层 + 批注覆盖层（AnnotatedPageView）。
 * 任何坐标/指法/音高都不在这里算——那些全在 core/ 与 LayoutResult 里。
 */

enum class OmrDemoState { RUNNING, FAILED }

/**
 * 启动参数的解析：`--open <曲库 id>` 直接打开某首曲子（默认停在曲库）。
 *
 * 存在的理由：模拟器上没有无障碍点击脚本时，验收要用 `simctl launch ... --open <id>`
 * 直接进到看谱页截图（与 `:ui:preview` 的 `--edit` / `--performance-view` 同性质）。
 * 不是用户功能，界面上也没有入口。
 */
object LaunchArguments {
    const val OPEN_FLAG = "--open"
    const val AUTOPLAY_FLAG = "--autoplay"

    /** 调试：打开曲子后直接进演奏模式（无头模拟器验收 T-0402 用）。 */
    const val PERFORMANCE_FLAG = "--performance"

    /** 调试：演奏模式启动时就处于防误触锁定状态（验证锁定界面用）。 */
    const val PERFORMANCE_LOCKED_FLAG = "--performance-locked"

    /** 调试：打开曲子后直接进入手写批注模式（无头模拟器验收 T-0403 用）。 */
    const val ANNOTATION_FLAG = "--annotation"

    /** 调试：批注为空时插入一条锚在第一个音符头附近的演示笔画（T-0403 验收用）。 */
    const val ANNOTATION_DEMO_FLAG = "--annotation-demo"

    /** 调试：初始缩放倍率，如 `--zoom 1.5`（验证批注随缩放不漂移用）。 */
    const val ZOOM_FLAG = "--zoom"

    /** 调试/验收：打开曲子后直接停在某一页（0 起页号，双页时停在包含该页的那一屏）。 */
    const val PAGE_FLAG = "--page"

    /** 调试：打开曲子后直接进入指法编辑模式（无头模拟器验收 T-0305 集成用）。 */
    const val EDIT_FLAG = "--edit"

    /** 调试：进入编辑模式并确定性应用一次换弦换品的指法修改（验证页面重排用）。 */
    const val EDIT_DEMO_FLAG = "--edit-demo"

    /** 调试/验收：打开曲子后直接进入实时校准模式（T-0508）。 */
    const val PRACTICE_FLAG = "--practice"

    /** 调试/验收：启动即识别随包的 TestPages/omr-page.png 并进入校对页（P3 模拟器验收）。 */
    const val OMR_DEMO_FLAG = "--omr-demo"

    /** 调试/验收：`--omr-page <页码>` 配合 `--omr-demo` 指定 PDF 页（0 起）。 */
    const val OMR_PAGE_FLAG = "--omr-page"

    /** 调试/验收：`--omr-preview` 配合 `--omr-demo` 只解码并停在「识别前检查」页，不跑模型。 */
    const val OMR_PREVIEW_FLAG = "--omr-preview"

    /** 调试/验收：`--omr-preview-auto` 配合 `--omr-preview` 在检查页停一会儿后自动开始识别（无头验证检查页→校对页用）。 */
    const val OMR_PREVIEW_AUTO_FLAG = "--omr-preview-auto"

    /** 调试/验收：`--omr-save-auto` 在证据页变成可保存状态后自动点一次同一保存路径（无头模拟器验收用）。 */
    const val OMR_SAVE_AUTO_FLAG = "--omr-save-auto"

    /** 调试/验收：再做一次校对并自动改一个音；只与 `--omr-save-auto` 一起用，正常用户不触发。 */
    const val OMR_EDIT_AUTO_FLAG = "--omr-edit-auto"

    /** 调试/验收：`--proofread-page <页码>` 打开这本已保存页缓存的校对页（0 起页号）。 */
    const val PROOFREAD_PAGE_FLAG = "--proofread-page"

    /** 调试/验收：`--omr-demo-state running|failed` 配合 `--omr-demo` 停在识别中/失败页（深色外观截图用）。 */
    const val OMR_DEMO_STATE_FLAG = "--omr-demo-state"

    /** 调试/验收：启动直接打开空的「识别队列」页。 */
    const val QUEUE_FLAG = "--queue"

    /** 调试/验收：把曲库里已经导入的原谱全部按页放入识别队列（每页一项）。 */
    const val RECOGNIZE_ORIGINALS_FLAG = "--recognize-originals"

    /** 调试/验收：`--queue-cancel-page <页号>` 入队后走同一取消路径取消指定页，停止在可证据化状态。 */
    const val QUEUE_CANCEL_PAGE_FLAG = "--queue-cancel-page"

    /** 调试/验收：重启后走同一「重试」路径重排仍为失败/已取消的页。 */
    const val QUEUE_RETRY_INACTIVE_FLAG = "--queue-retry-inactive"

    /** 调试/验收：打开「识别队列」并展示运行中/等待/已完成/失败的固定样本。 */
    const val QUEUE_DEMO_FLAG = "--queue-demo"

    /** 调试/验收：启动直接打开「识别导入」来源选择页（文件/相册/相机）。 */
    const val IMPORT_SOURCE_FLAG = "--import-source"

    /** 调试/验收：启动直接拉起相册选择器（T-0507 相册导入）。 */
    const val IMPORT_ALBUM_FLAG = "--import-album"

    /** 调试/验收：启动直接拉起相机（模拟器上应显示不可用提示）。 */
    const val IMPORT_CAMERA_FLAG = "--import-camera"

    /** 调试/验收：启动直接拉起文件选择器（图片/PDF）。 */
    const val IMPORT_FILE_FLAG = "--import-file"

    /** 调试/验收：`--scan-demo` 用随包的 TestPages/scan-photo.jpg 跑一遍「扫描原乐谱」的裁剪与转 PDF（模拟器无相机）。 */
    const val SCAN_DEMO_FLAG = "--scan-demo"

    /** 调试/验收：`--original-demo <原谱文件名>` 启动直接打开该原乐谱查看器（无头验收记页/重栅格用）。 */
    const val ORIGINAL_DEMO_FLAG = "--original-demo"

    /** 调试/验收：启动即打开「设置」页（无头模拟器截图验收用）。 */
    const val SETTINGS_FLAG = "--settings"
    /** 调试/验收：启动即打开「设置 → 识别模型与 API Key」页（无头模拟器截图验收用）。 */
    const val MODEL_CONFIG_FLAG = "--model-config"

    /** 调试/验收：`--annotation-level <full|performance|minimal|none>` 指定谱面标注层级。 */
    const val ANNOTATION_LEVEL_FLAG = "--annotation-level"

    /** 调试/验收：启动即打开「关于与许可」页。 */
    const val ABOUT_FLAG = "--about"

    /** 调试/验收：启动即打开「调音器」浮层（T-0303 工具）。 */
    const val TUNER_FLAG = "--tuner"

    /** 调试/验收：`--tuner-demo <cents>` 不启麦克风，显示一个固定读数的调音浮层（截图用）。 */
    const val TUNER_DEMO_FLAG = "--tuner-demo"

    /** 调试/验收：启动即打开「节拍器」浮层（T-0303 工具）。 */
    const val METRONOME_FLAG = "--metronome"

    /** 调试/验收：与 `--metronome` 一起用，进入即自动开始打拍（无头模拟器没有点击注入）。 */
    const val METRONOME_START_FLAG = "--metronome-start"

    /** 调试/验收：跳过首启「上手速览」（不写偏好；正常启动仍会给第一次使用的人看）。 */
    const val SKIP_GUIDE_FLAG = "--skip-guide"

    fun parseSkipGuide(args: List<String>): Boolean = SKIP_GUIDE_FLAG in args

    fun parseOpenScoreId(args: List<String>): String? {
        val index = args.indexOf(OPEN_FLAG)
        if (index < 0) return null
        return args.getOrNull(index + 1)?.takeIf { it.isNotBlank() }
    }

    /** 调试用：`--autoplay` 让打开的曲子自动开始播放（无头模拟器里验收播放/光标用）。 */
    fun parseAutoplay(args: List<String>): Boolean = AUTOPLAY_FLAG in args

    /** 调试用：`--performance` 直接进入演奏模式。 */
    fun parsePerformance(args: List<String>): Boolean = PERFORMANCE_FLAG in args

    /** 调试用：`--performance-locked` 启动时即锁定防误触（仅截图/验收用）。 */
    fun parsePerformanceLocked(args: List<String>): Boolean = PERFORMANCE_LOCKED_FLAG in args

    /** 调试用：`--annotation` 进入批注模式。 */
    fun parseAnnotation(args: List<String>): Boolean = ANNOTATION_FLAG in args

    /** 调试用：`--annotation-demo` 插入演示笔画。 */
    fun parseAnnotationDemo(args: List<String>): Boolean = ANNOTATION_DEMO_FLAG in args

    /** 调试用：`--edit` 进指法编辑模式。 */
    fun parseEdit(args: List<String>): Boolean = EDIT_FLAG in args

    /** 调试用：`--edit-demo` 进编辑模式并确定性应用一次改指法。 */
    fun parseEditDemo(args: List<String>): Boolean = EDIT_DEMO_FLAG in args

    /** 调试/验收用：`--practice` 打开曲子后直接进入实时校准模式。 */
    fun parsePractice(args: List<String>): Boolean = PRACTICE_FLAG in args

    /** 调试/验收用：`--omr-demo` 启动即识别随包演示扫描页。 */
    fun parseOmrDemo(args: List<String>): Boolean = OMR_DEMO_FLAG in args

    /** 调试/验收用：`--omr-page <页号>` 指定演示 PDF 的 0 起页号。 */
    fun parseOmrPage(args: List<String>): Int {
        val index = args.indexOf(OMR_PAGE_FLAG)
        if (index < 0) return 0
        return args.getOrNull(index + 1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    /** 调试/验收用：`--omr-preview` 只做解码 + 质量评分，停在识别前检查页。 */
    fun parseOmrPreview(args: List<String>): Boolean = OMR_PREVIEW_FLAG in args

    /** 调试/验收用：`--omr-preview-auto` 检查页停留后自动继续识别。 */
    fun parseOmrPreviewAuto(args: List<String>): Boolean = OMR_PREVIEW_AUTO_FLAG in args
    fun parseOmrSaveAuto(args: List<String>): Boolean = OMR_SAVE_AUTO_FLAG in args
    fun parseOmrEditAuto(args: List<String>): Boolean = OMR_EDIT_AUTO_FLAG in args

    /** 调试/验收用：`--proofread-page <页号>`；缺参数或非数字返回 null。 */
    fun parseProofreadPage(args: List<String>): Int? {
        val index = args.indexOf(PROOFREAD_PAGE_FLAG)
        if (index < 0) return null
        return args.getOrNull(index + 1)?.toIntOrNull()?.takeIf { it >= 0 }
    }

    /** 调试/验收用：`--omr-demo-state <running|failed>`；其它值不进入任何演示态。 */
    fun parseOmrDemoState(args: List<String>): OmrDemoState? {
        val index = args.indexOf(OMR_DEMO_STATE_FLAG)
        if (index < 0) return null
        return when (args.getOrNull(index + 1)) {
            "running" -> OmrDemoState.RUNNING
            "failed" -> OmrDemoState.FAILED
            else -> null
        }
    }

    /** 调试/验收用：`--queue` 打开空队列，`--queue-demo` 打开带四态样本的队列。 */
    fun parseRecognizeOriginals(args: List<String>): Boolean = RECOGNIZE_ORIGINALS_FLAG in args

    /** 调试/验收用：`--queue-cancel-page <页号>`；缺参数或非数字返回 null。 */
    fun parseQueueCancelPage(args: List<String>): Int? {
        val index = args.indexOf(QUEUE_CANCEL_PAGE_FLAG)
        if (index < 0) return null
        return args.getOrNull(index + 1)?.toIntOrNull()?.takeIf { it >= 0 }
    }

    fun parseQueueRetryInactive(args: List<String>): Boolean = QUEUE_RETRY_INACTIVE_FLAG in args

    fun parseQueueOpen(args: List<String>): Boolean =
        QUEUE_FLAG in args || QUEUE_DEMO_FLAG in args

    fun parseQueueDemo(args: List<String>): Boolean = QUEUE_DEMO_FLAG in args

    /** 调试/验收用：`--import-source` 打开来源选择页（文件/相册/相机）。 */
    fun parseImportChooser(args: List<String>): Boolean = IMPORT_SOURCE_FLAG in args

    /** 调试/验收用：`--import-file` / `--import-album` / `--import-camera` 启动即拉起对应选择器（文件 > 相册 > 相机）。 */
    fun parseImportSource(args: List<String>): RecognitionSource? = when {
        IMPORT_FILE_FLAG in args -> RecognitionSource.FILE
        IMPORT_ALBUM_FLAG in args -> RecognitionSource.PHOTO_LIBRARY
        IMPORT_CAMERA_FLAG in args -> RecognitionSource.CAMERA
        else -> null
    }

    /** 调试/验收用：`--scan-demo` 跑扫描原乐谱的照片→PDF 流程（不打开相机）。 */
    fun parseScanDemo(args: List<String>): Boolean = SCAN_DEMO_FLAG in args

    /** 调试/验收用：`--original-demo <文件名>` 指定启动要打开的原乐谱。 */
    fun parseOriginalDemoName(args: List<String>): String? {
        val index = args.indexOf(ORIGINAL_DEMO_FLAG)
        if (index < 0) return null
        return args.getOrNull(index + 1)?.takeIf { it.isNotBlank() }
    }

    /** 调试/验收用：`--settings` 启动直接进设置页。 */
    fun parseSettings(args: List<String>): Boolean = SETTINGS_FLAG in args
    /** 调试/验收用：`--model-config` 启动直接进识别模型配置页（同时保留设置为其返回页）。 */
    fun parseModelConfig(args: List<String>): Boolean = MODEL_CONFIG_FLAG in args

    /**
     * 调试/验收用：`--annotation-level <full|performance|minimal|none>`。
     *
     * 只接受引擎的 wire 值；缺参数或未知值返回 null（不覆盖用户已保存的偏好）。
     */
    fun parseAnnotationLevel(args: List<String>): AnnotationLevel? {
        val index = args.indexOf(ANNOTATION_LEVEL_FLAG)
        if (index < 0) return null
        val wire = args.getOrNull(index + 1)?.lowercase() ?: return null
        return AnnotationLevel.entries.firstOrNull { it.wire == wire }
    }

    /** 调试/验收用：`--about` 启动直接进关于与许可页。 */
    fun parseAbout(args: List<String>): Boolean = ABOUT_FLAG in args

    /** 调试/验收用：`--tuner` 启动直接进调音器页。 */
    fun parseTuner(args: List<String>): Boolean = TUNER_FLAG in args || TUNER_DEMO_FLAG in args

    /** 调试/验收：`--tuner-demo [cents]`；不给数字时默认偏低 12 音分。 */
    fun parseTunerDemoCents(args: List<String>): Double? {
        val index = args.indexOf(TUNER_DEMO_FLAG)
        if (index < 0) return null
        return args.getOrNull(index + 1)?.toDoubleOrNull() ?: -12.0
    }

    /** 调试/验收用：`--metronome` 启动直接进节拍器页。 */
    fun parseMetronome(args: List<String>): Boolean =
        METRONOME_FLAG in args || METRONOME_START_FLAG in args

    /** 调试/验收用：`--metronome` 进入后自动开始（配合 --metronome 使用）。 */
    fun parseMetronomeStart(args: List<String>): Boolean = METRONOME_START_FLAG in args

    /** 调试用：`--zoom <倍率>`；非法或越界（0.5..4）返回 null。 */
    fun parseZoom(args: List<String>): Float? {
        val index = args.indexOf(ZOOM_FLAG)
        if (index < 0) return null
        val value = args.getOrNull(index + 1)?.toFloatOrNull() ?: return null
        return value.takeIf { it in 0.5f..4.0f }
    }

    /** 调试/验收用：`--page <0起页号>`；缺省或非法返回 0。 */
    fun parsePage(args: List<String>): Int {
        val index = args.indexOf(PAGE_FLAG)
        if (index < 0) return 0
        return args.getOrNull(index + 1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

}

/** 校对页有未保存内容时，用户想返回曲库或换页，先确认再执行。 */
private sealed interface OmrPendingLeave {
    data object BackToLibrary : OmrPendingLeave
    data class SwitchPage(val pageIndex: Int) : OmrPendingLeave
}

/** R23：从曲目单连续翻过边界时，下一首从第一页/最后一页开始；普通打开不带它。 */
private data class PendingReaderRunLanding(
    val memberId: String,
    val landing: ReaderRunLanding,
    val continuePlayback: Boolean = false,
    val playbackRate: Double? = null,
)

/**
 * R72：原谱「打开指法谱 · 第 N 页」的一次性落点。必须带上 score_id 并保留 0 起页号：
 * 第 1 页就是 0，不能和「没有指定页码」混在一起。
 */
private data class PendingReaderPageLink(val scoreId: String, val page: Int)

/**
 * 应用根：曲库列表与看谱两态。
 *
 * 曲库 = 随包内置（只读）+ 用户导入（ADR-006：`Documents/Library/<score_id>.musicxml`）。
 * 启动时先把平台暂存区（iOS 的 Documents/Inbox）里的文件转正，再扫描用户曲库；解析和
 * 装载全部放在 [Dispatchers.Default]，主线程只负责状态。
 */
/**
 * 产品化 R9：根组合持有外观选择，先用 [AppTheme] 提供整套语义色，再进入原来的曲库/看谱流程。
 * 选择的持久化与设置页共用 [ScoreAnnotationSettings.loadAppearance]/saveAppearance。
 */
@Composable
fun GuitarScoreApp(
    initialScoreId: String? = null,
    autoplay: Boolean = false,
    initialPerformance: Boolean = false,
    initialPerformanceLocked: Boolean = false,
    initialAnnotation: Boolean = false,
    initialAnnotationDemo: Boolean = false,
    initialZoom: Float = 1.0f,
    initialEdit: Boolean = false,
    initialEditDemo: Boolean = false,
    initialPractice: Boolean = false,
    initialPage: Int = 0,
    initialOmrDemo: Boolean = false,
    initialOmrPage: Int = 0,
    initialOmrPreview: Boolean = false,
    initialOmrPreviewAuto: Boolean = false,
    initialOmrSaveAuto: Boolean = false,
    initialOmrEditAuto: Boolean = false,
    initialProofreadPage: Int? = null,
    initialOmrDemoState: OmrDemoState? = null,
    initialImportChooser: Boolean = false,
    initialQueue: Boolean = false,
    initialQueueDemo: Boolean = false,
    initialRecognizeOriginals: Boolean = false,
    initialQueueCancelPage: Int? = null,
    initialQueueRetryInactive: Boolean = false,
    initialImportSource: RecognitionSource? = null,
    initialScanDemo: Boolean = false,
    initialOriginalDemo: String? = null,
    initialSettings: Boolean = false,
    initialModelConfig: Boolean = false,
    initialAnnotationLevel: AnnotationLevel? = null,
    initialAbout: Boolean = false,
    initialTuner: Boolean = false,
    initialTunerDemoCents: Double? = null,
    initialMetronome: Boolean = false,
    initialMetronomeStart: Boolean = false,
    initialSkipGuide: Boolean = false,

) {
    val appearanceSettings = remember { platformScoreAnnotationSettings() }
    var appearance by remember {
        mutableStateOf(appAppearanceFromWire(appearanceSettings.loadAppearance()))
    }
    AppTheme(appearance) {
        GuitarScoreAppContent(
            initialScoreId = initialScoreId,
            autoplay = autoplay,
            initialPerformance = initialPerformance,
            initialPerformanceLocked = initialPerformanceLocked,
            initialAnnotation = initialAnnotation,
            initialAnnotationDemo = initialAnnotationDemo,
            initialZoom = initialZoom,
            initialEdit = initialEdit,
            initialEditDemo = initialEditDemo,
            initialPractice = initialPractice,
            initialPage = initialPage,
            initialOmrDemo = initialOmrDemo,
            initialOmrPage = initialOmrPage,
            initialOmrPreview = initialOmrPreview,
            initialOmrPreviewAuto = initialOmrPreviewAuto,
            initialOmrSaveAuto = initialOmrSaveAuto,
            initialOmrEditAuto = initialOmrEditAuto,
            initialProofreadPage = initialProofreadPage,
            initialOmrDemoState = initialOmrDemoState,
            initialImportChooser = initialImportChooser,
            initialQueue = initialQueue,
            initialQueueDemo = initialQueueDemo,
            initialRecognizeOriginals = initialRecognizeOriginals,
            initialQueueCancelPage = initialQueueCancelPage,
            initialQueueRetryInactive = initialQueueRetryInactive,
            initialImportSource = initialImportSource,
            initialScanDemo = initialScanDemo,
            initialOriginalDemo = initialOriginalDemo,
            initialSettings = initialSettings,
            initialModelConfig = initialModelConfig,
            initialAnnotationLevel = initialAnnotationLevel,
            initialAbout = initialAbout,
            initialTuner = initialTuner,
            initialTunerDemoCents = initialTunerDemoCents,
            initialMetronome = initialMetronome,
            initialMetronomeStart = initialMetronomeStart,
            initialSkipGuide = initialSkipGuide,
            appearance = appearance,
            onSelectAppearance = { next ->
                if (next != appearance) {
                    appearance = next
                    appearanceSettings.saveAppearance(next.wire)
                }
            },
        )
    }
}

@Composable
private fun GuitarScoreAppContent(
    initialScoreId: String? = null,
    autoplay: Boolean = false,
    initialPerformance: Boolean = false,
    initialPerformanceLocked: Boolean = false,
    initialAnnotation: Boolean = false,
    initialAnnotationDemo: Boolean = false,
    initialZoom: Float = 1.0f,
    initialEdit: Boolean = false,
    initialEditDemo: Boolean = false,
    initialPractice: Boolean = false,
    initialPage: Int = 0,
    initialOmrDemo: Boolean = false,
    initialOmrPage: Int = 0,
    initialOmrPreview: Boolean = false,
    initialOmrPreviewAuto: Boolean = false,
    initialOmrSaveAuto: Boolean = false,
    initialOmrEditAuto: Boolean = false,
    initialProofreadPage: Int? = null,
    initialOmrDemoState: OmrDemoState? = null,
    initialImportChooser: Boolean = false,
    initialQueue: Boolean = false,
    initialQueueDemo: Boolean = false,
    initialRecognizeOriginals: Boolean = false,
    initialQueueCancelPage: Int? = null,
    initialQueueRetryInactive: Boolean = false,
    initialImportSource: RecognitionSource? = null,
    initialScanDemo: Boolean = false,
    initialOriginalDemo: String? = null,
    initialSettings: Boolean = false,
    initialModelConfig: Boolean = false,
    initialAnnotationLevel: AnnotationLevel? = null,
    initialAbout: Boolean = false,
    initialTuner: Boolean = false,
    initialTunerDemoCents: Double? = null,
    initialMetronome: Boolean = false,
    initialMetronomeStart: Boolean = false,
    initialSkipGuide: Boolean = false,

    appearance: AppAppearance,
    onSelectAppearance: (AppAppearance) -> Unit,
) {
    val library = remember { UserLibrary(platformUserScoreStore()) }
    val originalLibrary = remember { OriginalLibrary(platformOriginalScoreStore()) }
    // R88：原谱手写批注独立存放，按原谱 id 取用。
    val originalInkStore = remember { platformOriginalInkStore() }
    val scope = rememberCoroutineScope()
    // R120：校对保存后的整本展示快照预热。看谱页打开同一首谱时等同一条任务，
    // 不重算第二遍；没有排队任务时立即返回。
    val fingeringWarmQueue = remember { FingeringDisplayWarmQueue() }
    var userEntries by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var originalEntries by remember { mutableStateOf<List<OriginalEntry>>(emptyList()) }
    var selectedOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var originalBytes by remember { mutableStateOf<ByteArray?>(null) }
    var originalLoadError by remember { mutableStateOf<String?>(null) }
    // R86：已保存原谱的页面整理（排序 / 转正 / 移除）与保存回执。
    var organizingOriginal by remember { mutableStateOf(false) }
    var originalEditBusy by remember { mutableStateOf(false) }
    var originalEditError by remember { mutableStateOf<String?>(null) }
    var originalEditNotice by remember { mutableStateOf<String?>(null) }
    // R87：整理中的工作 PDF。从相册补页后它比原谱多出几页；取消或保存后清掉。
    var originalOrganizerBytes by remember { mutableStateOf<ByteArray?>(null) }
    var originalOrganizerSourceCount by remember { mutableStateOf(0) }
    var originalAddingPages by remember { mutableStateOf(false) }
    var originalAddPickerOpen by remember { mutableStateOf(false) }
    var originalPages by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var libraryFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var libraryQuery by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var libraryError by remember { mutableStateOf<String?>(null) }
    var libraryImportFailure by remember { mutableStateOf<LibraryImportFailure?>(null) }
    var libraryExportMessage by remember { mutableStateOf<String?>(null) }
    var libraryExportFailed by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf(initialScoreId) }
    var showSetlists by remember { mutableStateOf(false) }
    var activeSetlistId by remember { mutableStateOf<String?>(null) }
    // R28：列表在进入下一层时会被移出组合；滚动位置由根持有，返回时仍在原处。
    // 与 libraryFilter/query/sort/view 一样属于「返回上下文」，不随子页销毁。
    val libraryScrollState = rememberScrollState()
    val setlistHomeScrollState = rememberScrollState()
    val setlistDetailScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()
    LaunchedEffect(activeSetlistId) {
        // 换一张曲目单先回到开头；从看谱页返回同一张单时 id 不变，仍保留读到的位置。
        if (activeSetlistId != null) setlistDetailScrollState.scrollTo(0)
    }
    var pendingReaderRunLanding by remember { mutableStateOf<PendingReaderRunLanding?>(null) }
    var pendingReaderPageLink by remember { mutableStateOf<PendingReaderPageLink?>(null) }
    LaunchedEffect(selectedId, pendingReaderPageLink) {
        val request = pendingReaderPageLink ?: return@LaunchedEffect
        // 对应看谱页自己会在应用后清掉；若用户已离开或换到别的谱，则不能让旧页号跟过去。
        if (selectedId == null || request.scoreId != selectedId) pendingReaderPageLink = null
    }
    var showAbout by remember { mutableStateOf(initialAbout) }
    var showSettings by remember { mutableStateOf(initialSettings) }
    var showModelConfig by remember { mutableStateOf(initialModelConfig) }
    LaunchedEffect(showSettings) {
        // 从曲库重新进入设置从开头看；设置 → 关于 → 返回时 showSettings 不变，不回顶。
        if (showSettings) settingsScrollState.scrollTo(0)
    }
    var tunerOpen by remember { mutableStateOf(initialTuner) }
    // R94：从看谱/演奏打开调音器时带上当前曲谱的定弦；从曲库打开时为 null（用本机偏好）。
    var tunerScoreTuning by remember { mutableStateOf<TunerTuning?>(null) }
    var metronomeOpen by remember { mutableStateOf(initialMetronome && !initialMetronomeStart) }
    var omrState by remember { mutableStateOf<OmrUiState?>(null) }
    var omrJob by remember { mutableStateOf<Job?>(null) }
    var lastOmrFile by remember { mutableStateOf<PickedRecognitionFile?>(null) }
    var pendingOmrLeave by remember { mutableStateOf<OmrPendingLeave?>(null) }
    // G-2：应用内后台识别队列。队列活在根组合作用域里，离开校对页也继续跑；
    // 退出 App 不保证继续（iOS 的系统后台限制），原乐谱在入队时已归档。
    var recognitionQueue by remember {
        mutableStateOf(
            if (initialQueueDemo) recognitionQueuePreviewDemo()
            else RecognitionQueue<QueuedProofreading>(),
        )
    }
    // R117：持久化读到之前不许回写「空队列」，否则冷启动第一帧会把待续任务清掉。
    var recognitionQueueRestored by remember { mutableStateOf(false) }
    var queueWorker by remember { mutableStateOf<Job?>(null) }
    var recognizeOriginalsStarted by remember { mutableStateOf(false) }
    var queueCurrentJob by remember { mutableStateOf<Job?>(null) }
    var proofreadAutoStarted by remember { mutableStateOf(false) }
    var queueCancelAutoDone by remember { mutableStateOf(false) }
    var queueRetryAutoDone by remember { mutableStateOf(false) }
    var omrEditAutoApplied by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(initialQueue || initialQueueDemo) }
    // T-0507：识别导入来源选择（文件/相册/相机）与来源错误提示。
    var importChooser by remember { mutableStateOf(initialImportChooser || initialImportSource != null) }
    var importError by remember { mutableStateOf<String?>(null) }
    // R83/R84：扫描照片先停在这一步确认页序、转向、移除拍坏的页，确认后才裁边归档。
    // 这里只存还没来得及保存的照片；取消或保存后立即清掉，不污染原谱库。
    var pendingScanPhotos by remember { mutableStateOf<List<ScanPageDraft>?>(null) }
    // 只保留最近一次移除：撤销后清空，再移除一张则替换。
    var lastRemovedScanPage by remember { mutableStateOf<RemovedScanPage?>(null) }
    // R85：确认页里继续从相册加页时的错误提示与系统选择器是否还开着。
    var scanReviewNotice by remember { mutableStateOf<String?>(null) }
    var scanAddPickerOpen by remember { mutableStateOf(false) }
    // 路线 §7.2 / ADR-044：谱面标注层级偏好（默认 PERFORMANCE，可在设置或看谱工具栏切换）。
    val annotationSettings = remember { platformScoreAnnotationSettings() }
    // R38：A4 参考音高与手选弦是本机偏好；默认 440 Hz + 自动选弦，坏值由解码器回退。
    var tunerPreferences by remember {
        mutableStateOf(
            decodeTunerPreferences(annotationSettings.loadTunerPreferences()) ?: TunerPreferences(),
        )
    }
    // T-0303 改版：节拍器不再独占一页，而是作为 App 级后台状态跨曲库/看谱/演奏存活。
    // 音频引擎放在根部，浮层只负责显示与改参数；离开浮层（看谱/演奏）节拍器继续走。
    // R64：声明放在整库恢复回调之前，恢复后当前会话的设置也能立刻刷新。
    var metronomeSpec by remember {
        mutableStateOf(decodeMetronomeSpec(annotationSettings.loadMetronomeSpec()) ?: MetronomeSpec())
    }
    // R95：当前这套节拍器设置记给哪一首（从曲库打开则为 null）。只在一次打开会话内有效。
    var metronomeOwner by remember { mutableStateOf<MetronomeScoreContext?>(null) }
    // R30：排序/视图是用户选择，跨重启保留；最近打开只在本机记顺序，不进备份。
    var librarySort by remember {
        mutableStateOf(librarySortFromWire(annotationSettings.loadLibrarySort()))
    }
    var libraryView by remember {
        mutableStateOf(libraryViewFromWire(annotationSettings.loadLibraryView()))
    }
    var recentlyOpened by remember {
        mutableStateOf(decodeRecentlyOpened(annotationSettings.loadRecentlyOpened()))
    }
    LaunchedEffect(selectedId) {
        val id = selectedId ?: return@LaunchedEffect
        val next = recordRecentlyOpened(recentlyOpened, recentScoreKey(id))
        if (next != recentlyOpened) {
            recentlyOpened = next
            annotationSettings.saveRecentlyOpened(encodeRecentlyOpened(next))
        }
    }
    LaunchedEffect(selectedOriginal?.id) {
        val id = selectedOriginal?.id ?: return@LaunchedEffect
        val next = recordRecentlyOpened(recentlyOpened, recentOriginalKey(id))
        if (next != recentlyOpened) {
            recentlyOpened = next
            annotationSettings.saveRecentlyOpened(encodeRecentlyOpened(next))
        }
    }
    var annotationLevel by remember {
        mutableStateOf(initialAnnotationLevel ?: annotationSettings.load())
    }
    val changeAnnotationLevel: (AnnotationLevel) -> Unit = { level ->
        if (level != annotationLevel) {
            annotationLevel = level
            annotationSettings.save(level)
        }
    }
    // 整改 F-1：设置里「屏幕常亮」。默认按系统自动锁定；打开后 App 可见期间不灭屏。
    // 演奏模式内部仍单独保持常亮，退出时按这个设置恢复。
    var keepAwakeEnabled by remember { mutableStateOf(annotationSettings.loadKeepAwake()) }
    val changeKeepAwake: (Boolean) -> Unit = { enabled ->
        if (enabled != keepAwakeEnabled) {
            keepAwakeEnabled = enabled
            annotationSettings.saveKeepAwake(enabled)
        }
    }
    DisposableEffect(keepAwakeEnabled) {
        setKeepScreenOn(keepAwakeEnabled)
        onDispose { if (keepAwakeEnabled) setKeepScreenOn(false) }
    }
    // R48：首次启动先给一页「上手速览」（G-43）。看过后落盘，之后可从设置 → 操作说明回看。
    var welcomeSeen by remember {
        mutableStateOf(annotationSettings.loadWelcomeSeen() || initialSkipGuide)
    }
    var guideVisible by remember { mutableStateOf(!welcomeSeen) }
    val closeGuide: () -> Unit = {
        if (!welcomeSeen) {
            welcomeSeen = true
            annotationSettings.saveWelcomeSeen(true)
        }
        guideVisible = false
    }
    // 整改 A-2：六线谱自身的节奏（符干/符尾/符杠）开关，默认开；只影响渲染。
    var showTabRhythm by remember { mutableStateOf(annotationSettings.loadTabRhythm()) }
    val changeTabRhythm: (Boolean) -> Unit = { enabled ->
        if (enabled != showTabRhythm) {
            showTabRhythm = enabled
            annotationSettings.saveTabRhythm(enabled)
        }
    }
    // R3：演奏默认值（设置里改；新打开一首谱面时按它初始化速度与循环）。
    var defaultSpeed by remember { mutableStateOf(annotationSettings.loadDefaultSpeed()) }
    val changeDefaultSpeed: (Double) -> Unit = { rate ->
        defaultSpeed = rate
        annotationSettings.saveDefaultSpeed(rate)
    }
    var defaultLoopMode by remember { mutableStateOf(annotationSettings.loadDefaultLoopMode()) }
    val changeDefaultLoopMode: (ReaderLoopMode) -> Unit = { mode ->
        defaultLoopMode = mode
        annotationSettings.saveDefaultLoopMode(mode)
    }
    // R46：实时校准的判定严格度是练琴偏好。选一次即落盘，换曲子/杀进程重开仍沿用；
    // 上一遍报告的口径由 PracticeController 单独冻结，不跟这里的变化走。
    var practiceStrictness by remember {
        mutableStateOf(practiceStrictnessFromWire(annotationSettings.loadPracticeStrictness()))
    }
    val changePracticeStrictness: (Strictness) -> Unit = { strictness ->
        practiceStrictness = strictness
        annotationSettings.savePracticeStrictness(strictness.wire)
    }
    // G-3：外文谱面信息翻译。默认只看原文；选「中英对照/只中文」才联网，失败保留原文。
    var translationMode by remember {
        mutableStateOf(metadataTranslationModeFromWire(annotationSettings.loadTranslationMode()))
    }
    var translationCache by remember {
        // 内置曲目使用人工核对译文（覆盖旧缓存）；用户导入曲目沿用已缓存译文。
        mutableStateOf(
            decodeMetadataTranslationCache(annotationSettings.loadTranslationCache()) +
                bundledMetadataTranslations,
        )
    }
    // R21：用户给导入乐谱改过的曲名 / 作曲家；只影响曲库与看谱标题，不改原始谱文件。
    var metadataOverrides by remember {
        mutableStateOf(decodeScoreMetadataOverrides(annotationSettings.loadScoreMetadataOverrides()))
    }
    // R22：用户建的曲目单（曲谱 id 的有序集合）；只存顺序，不复制乐谱。
    var setlists by remember {
        mutableStateOf(decodeSetlists(annotationSettings.loadSetlists()))
    }
    var translationBusy by remember { mutableStateOf(false) }
    var translationNotice by remember { mutableStateOf<String?>(null) }
    val changeTranslationMode: (MetadataTranslationMode) -> Unit = { mode ->
        if (mode != translationMode) {
            translationMode = mode
            annotationSettings.saveTranslationMode(mode.wire)
            if (mode == MetadataTranslationMode.ORIGINAL) {
                translationBusy = false
                translationNotice = null
            }
        }
    }
    // G-1：整库备份/恢复（批注与外壳偏好也在备份里；恢复不删除现有文件）。
    val backupAnnotationStore = remember { platformAnnotationStore() }
    var backupBusy by remember { mutableStateOf(false) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    val exportBackup: () -> Unit = {
        if (!backupBusy) {
            backupBusy = true
            backupMessage = "正在生成备份…"
            scope.launch {
                val prepared = withContext(Dispatchers.Default) {
                    runCatching {
                        val bundle = LibraryBackup.collect(
                            library = library,
                            originalLibrary = originalLibrary,
                            annotationStore = backupAnnotationStore,
                            settings = annotationSettings,
                            audioTracks = decodeScoreAudioTracks(
                                annotationSettings.loadScoreAudioTracks(),
                            ),
                            readAudioBytes = { scoreId -> readScoreAudioTrackBytes(scoreId) },
                            originalInkStore = originalInkStore,
                        )
                        LibraryBackup.encode(bundle) to bundle
                    }
                }
                prepared.onSuccess { (bytes, bundle) ->
                    val scoreCount = bundle.scores.size
                    val originalCount = bundle.originals.size
                    val audioCount = bundle.audioTracks.size
                    val fingeringCount = bundle.fingeringEdits.size
                    val proofreadingPageCount = bundle.proofreadingPages.size
                    exportMusicXmlFile("guitar-score-backup.gsbk", bytes) { outcome ->
                        backupBusy = false
                        backupMessage = when (outcome.result) {
                            ScoreExportResult.SAVED ->
                                if (scoreCount == 0 && originalCount == 0 && audioCount == 0 &&
                                    fingeringCount == 0 && proofreadingPageCount == 0
                                ) {
                                    "备份已保存；当前没有你导入的乐谱、原谱或指法修改"
                                } else {
                                    buildString {
                                        append("备份已保存：$scoreCount 首乐谱、$originalCount 份原谱")
                                        if (audioCount > 0) append("、$audioCount 段伴奏")
                                        if (fingeringCount > 0) append("、$fingeringCount 份指法修改")
                                        if (proofreadingPageCount > 0) {
                                            append("、$proofreadingPageCount 页校对保存稿")
                                        }
                                    }
                                }
                            ScoreExportResult.CANCELLED -> "备份已取消"
                            ScoreExportResult.FAILED -> "备份保存失败，请重试"
                        }
                    }
                }.onFailure { error ->
                    backupBusy = false
                    backupMessage = "备份生成失败，请重试"
                }
            }
        }
    }
    val restoreBackup: () -> Unit = {
        if (!backupBusy) {
            backupBusy = true
            backupMessage = "请选择备份文件…"
            pickBackupFile { bytes ->
                if (bytes == null) {
                    backupBusy = false
                    backupMessage = "未选择备份文件"
                    return@pickBackupFile
                }
                backupMessage = "正在恢复…"
                scope.launch {
                    val bundle = withContext(Dispatchers.Default) { LibraryBackup.decode(bytes) }
                    if (bundle == null) {
                        backupBusy = false
                        backupMessage = "这个文件不是有效的备份。"
                        return@launch
                    }
                    val report = withContext(Dispatchers.Default) {
                        LibraryBackup.restore(
                            bundle = bundle,
                            library = library,
                            originalLibrary = originalLibrary,
                            annotationStore = backupAnnotationStore,
                            settings = annotationSettings,
                            writeAudioBytes = { scoreId, bytes ->
                                writeScoreAudioTrackBytes(scoreId, bytes)
                            },
                            originalInkStore = originalInkStore,
                        )
                    }
                    userEntries = withContext(Dispatchers.Default) { library.entries() }
                    originalEntries = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                    annotationLevel = annotationSettings.load()
                    showTabRhythm = annotationSettings.loadTabRhythm()
                    keepAwakeEnabled = annotationSettings.loadKeepAwake()
                    onSelectAppearance(appAppearanceFromWire(annotationSettings.loadAppearance()))
                    defaultSpeed = annotationSettings.loadDefaultSpeed()
                    defaultLoopMode = annotationSettings.loadDefaultLoopMode()
                    // R64：后续加入的设置也在当前会话立即刷新，不能等杀进程重开才生效。
                    tunerPreferences = decodeTunerPreferences(
                        annotationSettings.loadTunerPreferences(),
                    ) ?: TunerPreferences()
                    metronomeSpec = decodeMetronomeSpec(
                        annotationSettings.loadMetronomeSpec(),
                    ) ?: MetronomeSpec()
                    metronomeOwner = null
                    librarySort = librarySortFromWire(annotationSettings.loadLibrarySort())
                    libraryView = libraryViewFromWire(annotationSettings.loadLibraryView())
                    practiceStrictness = practiceStrictnessFromWire(
                        annotationSettings.loadPracticeStrictness(),
                    )
                    metadataOverrides = decodeScoreMetadataOverrides(
                        annotationSettings.loadScoreMetadataOverrides(),
                    )
                    setlists = decodeSetlists(annotationSettings.loadSetlists())
                    val restoredTranslationMode =
                        metadataTranslationModeFromWire(annotationSettings.loadTranslationMode())
                    if (restoredTranslationMode != translationMode) {
                        translationMode = restoredTranslationMode
                        if (restoredTranslationMode == MetadataTranslationMode.ORIGINAL) {
                            translationBusy = false
                            translationNotice = null
                        }
                    }
                    backupBusy = false
                    backupMessage = buildString {
                        append("已恢复备份：${report.scores} 首乐谱、${report.originals} 份原谱、")
                        append("${report.annotations} 份批注、${report.bookmarks} 个书签、")
                        append("${report.positions} 个阅读位置、${report.settings} 项设置")
                        if (report.fingeringEdits > 0) {
                            append("、${report.fingeringEdits} 份指法修改")
                        }
                        if (report.metadata > 0) append("、${report.metadata} 条乐谱信息")
                        if (report.setlists > 0) append("、${report.setlists} 个曲目单")
                        if (report.audioTracks > 0) append("、${report.audioTracks} 段伴奏")
                        if (report.halfPageSplits > 0) {
                            append("、${report.halfPageSplits} 处半页分隔")
                        }
                        if (report.readerZooms > 0) {
                            append("、${report.readerZooms} 首的缩放")
                        }
                        if (report.originalZooms > 0) {
                            append("、${report.originalZooms} 份原谱缩放")
                        }
                        if (report.originalScrolls > 0) {
                            append("、${report.originalScrolls} 个原谱页内位置")
                        }
                        if (report.readerScrolls > 0) {
                            append("、${report.readerScrolls} 个指法谱页内位置")
                        }
                        if (report.metronomeScores > 0) {
                            append("、${report.metronomeScores} 首的节拍器设置")
                        }
                        if (report.proofreadingPages > 0) {
                            append("、${report.proofreadingPages} 页校对保存稿")
                        }
                        if (report.errors.isNotEmpty()) {
                            // A-B04：只报「N 项」没法知道哪一页要重做，留下不可行动的黑箱。
                            // 逐条写出已恢复流程自己记下的原因，用户才能回去补那一页。
                            append("；有 ${report.errors.size} 项内容未能恢复：\n")
                            report.errors.forEachIndexed { index, error ->
                                if (index > 0) append("\n")
                                append("• $error")
                            }
                        }
                    }
                }
            }
        }
    }

    var metronomeRunning by remember { mutableStateOf(initialMetronomeStart) }
    var metronomeActive by remember { mutableStateOf(false) }
    var metronomeBeat by remember { mutableStateOf<MetronomeBeat?>(null) }
    var metronomeError by remember { mutableStateOf<String?>(null) }
    val metronomeAudio = remember { createMetronomeAudio() }
    DisposableEffect(Unit) {
        onDispose { metronomeAudio.release() }
    }
    LaunchedEffect(metronomeRunning, metronomeSpec) {
        if (!metronomeRunning) {
            metronomeBeat = null
            metronomeActive = false
            return@LaunchedEffect
        }
        metronomeError = null
        try {
            val loaded = metronomeAudio.loadWav(ClickTrack.wav(metronomeSpec))
            val started = loaded && metronomeAudio.play()
            if (!started) {
                metronomeError = "无法播放声音，请检查设备的音频输出。"
                metronomeActive = false
                metronomeRunning = false
                return@LaunchedEffect
            }
            metronomeActive = true
            while (true) {
                metronomeBeat = metronomeBeatAt(metronomeSpec, metronomeAudio.positionSeconds)
                delay(16)
            }
        } finally {
            metronomeAudio.stop()
            metronomeActive = false
        }
    }

    // R96：从某首谱里开始的节拍器只服务这一首。离开去看另一首或回曲库时自动停止并
    // 清掉归属，不能把上一首的 72/2 继续带到下一首，也不能让面板还挂着旧曲名。
    // 曲库入口开始的无归属节拍器不在这里被停，仍然可以跨屏走拍。
    LaunchedEffect(selectedId, metronomeOwner?.scoreId) {
        val ownerId = metronomeOwner?.scoreId
        if (metronomeOwnerLeftScore(ownerId, selectedId)) {
            metronomeRunning = false
            metronomeOwner = null
        }
    }

    // 打开调音器要听清琴弦，先把正在走的节拍器停掉；之后要练琴再点节拍器重新开始。
    val openTunerWith: (TunerTuning?) -> Unit = { tuning ->
        if (metronomeRunning) metronomeRunning = false
        tunerScoreTuning = tuning
        tunerOpen = true
    }
    val openTuner = { openTunerWith(null) }
    val openMetronome: (MetronomeScoreContext?) -> Unit = { context ->
        metronomeError = null
        if (!metronomeRunning) {
            val table = decodeMetronomeScoreSettings(
                annotationSettings.loadMetronomeScoreSettings(),
            )
            if (context != null) {
                val saved = table[context.scoreId]
                val next = saved ?: context.opening.applyTo(metronomeSpec)
                metronomeOwner = context
                metronomeSpec = next
                annotationSettings.saveMetronomeSpec(encodeMetronomeSpec(next))
                if (saved == null && context.opening.hasAny) {
                    // 第一次在这首谱打开节拍器：把曲谱开头的速度和拍号就位，并记成这首的起点。
                    annotationSettings.saveMetronomeScoreSettings(
                        encodeMetronomeScoreSettings(table + (context.scoreId to next)),
                    )
                }
            } else {
                metronomeOwner = null
                metronomeSpec = decodeMetronomeSpec(
                    annotationSettings.loadMetronomeSpec(),
                ) ?: MetronomeSpec()
            }
        }
        metronomeOpen = true
    }

    // R79/R80：系统「用吉他谱务打开」送来的 MusicXML / PDF / 图片（冷启动或 App 已在前台）。
    // 首次上手速览和未保存的识别校对不抢：等用户离开那一屏后，文件已经在收件箱里，
    // 再导入并打开。其它浮层都是可安全退出的浏览面，所以让位给用户刚点开的乐谱。
    // 一份收件箱同时保存两类文件，按到达顺序逐份处理；先处理完就消费一项，避免两个 effect
    // 同时跑时互相覆盖 selectedId / selectedOriginal。
    val externalDocumentOffer = ExternalDocumentInbox.pending.firstOrNull()
    val externalDocumentReady = externalDocumentOffer != null && !guideVisible &&
        omrState == null && pendingOmrLeave == null
    LaunchedEffect(externalDocumentOffer?.serial, externalDocumentReady) {
        val offer = externalDocumentOffer ?: return@LaunchedEffect
        if (!externalDocumentReady) return@LaunchedEffect

        val openingOriginal = offer.kind == ExternalDocumentKind.ORIGINAL
        if (openingOriginal) selectedId = null
        showSettings = false
        showAbout = false
        showSetlists = false
        activeSetlistId = null
        importChooser = false
        importError = null
        showQueue = false
        tunerOpen = false
        metronomeOpen = false
        selectedOriginal = null
        originalBytes = null
        originalLoadError = null
        pendingReaderRunLanding = null
        pendingReaderPageLink = null
        libraryError = null
        libraryImportFailure = null
        libraryExportMessage = null
        libraryExportFailed = false

        val bytes = offer.bytes
        if (bytes == null) {
            selectedId = null
            libraryImportFailure = externalDocumentUnreadableFailure(offer.name, offer.kind)
            ExternalDocumentInbox.consume(offer.serial)
            return@LaunchedEffect
        }

        importing = true
        try {
            if (openingOriginal) {
                val imported = withContext(Dispatchers.Default) {
                    originalLibrary.import(offer.name, bytes)
                }
                originalEntries = withContext(Dispatchers.Default) {
                    runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                }
                selectedOriginal = imported
            } else {
                val imported = withContext(Dispatchers.Default) { library.importScore(bytes) }
                userEntries = withContext(Dispatchers.Default) { library.entries() }
                selectedId = imported.id
            }
        } catch (t: Throwable) {
            selectedId = null
            selectedOriginal = null
            libraryImportFailure = if (openingOriginal) {
                externalOriginalImportFailure(offer.name)
            } else {
                libraryImportFailureFor(t)
            }
        } finally {
            importing = false
            // 必须等处理完再移出收件箱：改 pending 会改变本 effect 的 key 并取消当前协程，
            // 提前移除会把正在解析的导入误判成失败。
            ExternalDocumentInbox.consume(offer.serial)
        }
    }

    // 安卓系统返回键（T-0303）：按当前最上层界面回退；无界面可退时交给系统退出。
    // 顺序与下面的界面分支一致：速览 → 关于 → 设置 → 识别校对 → 看谱 → 曲库。
    PlatformBackHandler(
        enabled = pendingScanPhotos != null || guideVisible || tunerOpen || metronomeOpen || showAbout || showModelConfig || showSettings ||
            showQueue || omrState != null || importChooser || selectedOriginal != null ||
            selectedId != null || showSetlists,
    ) {
        when {
            pendingScanPhotos != null -> {
                pendingScanPhotos = null
                lastRemovedScanPage = null
                scanReviewNotice = null
                scanAddPickerOpen = false
            }
            guideVisible -> closeGuide()
            pendingOmrLeave != null -> pendingOmrLeave = null
            tunerOpen -> tunerOpen = false
            metronomeOpen -> metronomeOpen = false
            showAbout -> showAbout = false // 回到设置
            showModelConfig -> showModelConfig = false // 回到设置
            showQueue -> showQueue = false
            showSettings -> showSettings = false
            omrState != null -> {
                val ready = omrState as? OmrUiState.Ready
                if (ready?.hasUnsavedChanges == true) {
                    pendingOmrLeave = OmrPendingLeave.BackToLibrary
                } else {
                    omrJob?.cancel()
                    omrState = null
                }
            }
            importChooser -> {
                importError = null
                importChooser = false
            }
            selectedOriginal != null -> selectedOriginal = null
            // 看谱从曲目单打开时，返回先回到那张曲目单，而不是曲库。
            selectedId != null -> {
                pendingReaderRunLanding = null
                selectedId = null
            }
            activeSetlistId != null -> activeSetlistId = null
            showSetlists -> {
                activeSetlistId = null
                showSetlists = false
            }
        }
    }

    /** 识别（T-0507）：先解码 + 页面质量评分；手动导入停在检查页，其他路径（重试/翻页/演示）直接识别。 */
    fun startRecognition(
        file: PickedRecognitionFile,
        pageIndex: Int,
        stopAtQualityGate: Boolean = false,
        precomputed: PageInspection? = null,
        autoContinueAfterGate: Boolean = false,
        sourceOriginalId: String? = null,
    ) {
        omrJob?.cancel()
        val pageCount = precomputed?.pageCount
            ?: runCatching { recognitionPageCount(file.bytes, file.name) }.getOrDefault(1).coerceAtLeast(1)
        val clampedPage = pageIndex.coerceIn(0, pageCount - 1)
        var jobRef: Job? = null
        val job = scope.launch {
            val initialProgress = if (precomputed == null) "解码页面" else "准备"
            omrState = OmrUiState.Running(
                file.name, clampedPage, pageCount, initialProgress,
                sourceOriginalId = sourceOriginalId,
            )
            try {
                val inspection = precomputed ?: inspectPickedPage(file, clampedPage)
                val current = omrState
                val samePage = current is OmrUiState.Running &&
                    current.fileName == file.name && current.pageIndex == clampedPage &&
                    current.sourceOriginalId == sourceOriginalId
                if (stopAtQualityGate) {
                    if (samePage) {
                        omrState = OmrUiState.QualityGate(
                            file.name, clampedPage, pageCount, inspection,
                            sourceOriginalId = sourceOriginalId,
                        )
                    }
                    if (!autoContinueAfterGate) return@launch
                    // 无头验收：让检查页停留一会儿（截图用）再自动继续识别。
                    delay(1500)
                    if (jobRef?.isActive != false) {
                        omrState = OmrUiState.Running(
                            file.name, clampedPage, pageCount, "准备",
                            sourceOriginalId = sourceOriginalId,
                        )
                    }
                } else if (samePage) {
                    omrState = current.copy(progress = "准备")
                }
                val model = recognizePickedFile(
                    file = file,
                    pageIndex = clampedPage,
                    timeoutMs = 1_800_000,
                    isCancelled = { jobRef?.isActive == false },
                    onProgress = { progress ->
                        scope.launch(Dispatchers.Main) {
                            val latest = omrState
                            if (latest is OmrUiState.Running &&
                                latest.fileName == file.name && latest.pageIndex == clampedPage &&
                                latest.sourceOriginalId == sourceOriginalId
                            ) {
                                omrState = latest.copy(progress = progress)
                            }
                        }
                    },
                    inspection = inspection,
                )
                val latest = omrState
                if (latest is OmrUiState.Running && latest.fileName == file.name &&
                    latest.pageIndex == clampedPage && latest.sourceOriginalId == sourceOriginalId
                ) {
                    omrState = OmrUiState.Ready(
                        file.name, clampedPage, pageCount, model,
                        sourceOriginalId = sourceOriginalId,
                    )
                }
            } catch (e: OmrCancelledException) {
                // 用户取消：界面已返回曲库，不再改状态。
            } catch (e: OmrTimeoutException) {
                if (jobRef?.isActive != false) {
                    omrState = OmrUiState.Failed(
                        file.name, clampedPage, pageCount, e.message ?: "识别超时",
                        sourceOriginalId = sourceOriginalId,
                    )
                }
            } catch (t: Throwable) {
                if (jobRef?.isActive != false) {
                    omrState = OmrUiState.Failed(
                        file.name, clampedPage, pageCount,
                        t.message ?: t::class.simpleName ?: "未知错误",
                        sourceOriginalId = sourceOriginalId,
                    )
                }
            }
        }
        jobRef = job
        omrJob = job
    }

    /**
     * R119/R130：从同一原谱打开任意一页校对时的共用入口——包括校对页的
     * 「上一页 / 下一页」、原谱查看器顶栏的「识别」，以及曲库原谱长按菜单的
     * 「识别」。已有 `rqp-` 页缓存时只解码那一页的图像并读回已保存谱面，不再
     * 重跑整页 OMR，也不拿队列里的识别旧稿或新一次识别盖掉已校对的修改。
     * 还没识别过的页才回到原来的识别路径；[stopAtQualityGate] 只在真正要
     * 重新识别时生效（邻页翻页不重走门禁；从原谱主动点「识别」仍保留检查页）。
     * 没有原谱上下文的单页导入 / 演示路径也不变。
     */
    fun openProofreadingPage(
        file: PickedRecognitionFile,
        pageIndex: Int,
        pageCount: Int,
        sourceOriginalId: String?,
        stopAtQualityGate: Boolean = false,
    ) {
        val target = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        if (sourceOriginalId == null) {
            startRecognition(
                file, target,
                stopAtQualityGate = stopAtQualityGate,
                sourceOriginalId = null,
            )
            return
        }
        omrJob?.cancel()
        val job = scope.launch {
            omrState = OmrUiState.Running(
                file.name, target, pageCount, "正在载入校对页…",
                sourceOriginalId = sourceOriginalId,
            )
            try {
                // 队列里同一页的轻量结果能保留页面元数据（警告、质量、自动修复备选）。
                // 已完成的队列只在本次进程中存在；重启后或从原谱进入时可能没有，仍然
                // 可以只用保存的谱面进入校对。
                val queued = recognitionQueue.jobs.lastOrNull {
                    it.originalId == sourceOriginalId && it.pageIndex == target &&
                        it.status == RecognitionJobStatus.DONE && it.result != null
                }?.result
                val loaded = withContext(Dispatchers.Default) {
                    val cached = library.readRecognitionPage(sourceOriginalId, target)
                        ?: return@withContext null
                    val decoded = decodeRecognitionPage(file.bytes, file.name, target)
                    val model = cachedProofreadingModel(
                        file = file,
                        pageIndex = target,
                        pageCount = pageCount,
                        decoded = decoded,
                        cachedScore = cached,
                        queued = queued,
                    )
                    val openable = originalLibrary.entry(sourceOriginalId)
                        ?.linkedScoreForPage(target)?.takeIf { library.contains(it) }
                    val rebuildable = openable == null &&
                        library.hasAllRecognitionPagesFor(sourceOriginalId, pageCount)
                    Triple(model, openable, rebuildable)
                }
                if (!isActive) return@launch
                if (loaded == null) {
                    // 这一页还没写过缓存：沿用原来的「识别这一页」路径，界面显示真实识别进度。
                    startRecognition(
                        file, target,
                        stopAtQualityGate = stopAtQualityGate,
                        sourceOriginalId = sourceOriginalId,
                    )
                    return@launch
                }
                val current = omrState
                if (current is OmrUiState.Running && current.pageIndex == target &&
                    current.sourceOriginalId == sourceOriginalId
                ) {
                    omrState = OmrUiState.Ready(
                        fileName = file.name,
                        pageIndex = target,
                        pageCount = pageCount,
                        model = loaded.first,
                        savedScoreId = loaded.second,
                        sourceOriginalId = sourceOriginalId,
                        savedToPageCache = true,
                        canRebuildBook = loaded.third,
                    )
                    lastOmrFile = file
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val current = omrState
                if (current is OmrUiState.Running && current.pageIndex == target &&
                    current.sourceOriginalId == sourceOriginalId
                ) {
                    omrState = OmrUiState.Failed(
                        file.name, target, pageCount,
                        "载入这一页失败：${t.message ?: t::class.simpleName ?: "未知错误"}",
                        sourceOriginalId = sourceOriginalId,
                    )
                }
            }
        }
        omrJob = job
    }

    /** T-0507：打开来源选择器并把结果映射成界面行为（取消不改界面，不可用/失败给原因）。 */
    fun chooseRecognitionSource(source: RecognitionSource) {
        importError = null
        pickRecognitionSource(source) { result ->
            when (result) {
                is RecognitionPickResult.Picked -> {
                    importChooser = false
                    lastOmrFile = result.file
                    startRecognition(result.file, 0, stopAtQualityGate = true)
                }
                RecognitionPickResult.Cancelled -> Unit
                is RecognitionPickResult.Unavailable -> importError = "${source.label}不可用：${result.message}"
                is RecognitionPickResult.Failed -> importError = "${source.label}失败：${result.message}"
            }
        }
    }

    /**
     * R112：把一本书已暂存的所有页合成**一份**指法谱。只有 0..pageCount-1 全部
     * 都已有页结果才落库；返回已存在的整本 scoreId（含旧结果的幂等调用）或 null。
     *
     * 合成成功后：一份 `mx-book-<原谱id>` 进曲库，每一页 SourceLink 都指向它，
     * 原先前几版的逐页 OMR 指法谱从曲库清掉（只是本次生成的中间页，原谱不动）。
     */
    fun finalizeBookIfComplete(
        originalId: String,
        rebuild: Boolean = false,
        warmDisplaySnapshot: Boolean = true,
    ): String? {
        val original = originalLibrary.entry(originalId) ?: return null
        val pageCount = original.pageCount.coerceAtLeast(1)
        val oldLinks = (0 until pageCount).map { original.linkedScoreForPage(it) }
        val existing = (0 until pageCount).map { oldLinks[it] }.firstOrNull()
        if (!rebuild && existing != null && oldLinks.all { it == existing } && library.contains(existing)) {
            // R137：即使整本早已完整（例如上次在迁移完成前进程被杀），只要还留着
            // 补页时的待办，就在交回可打开的整本前补上这份随页状态迁移。
            runCatching { applyPendingBookReaderMigration(library, annotationSettings, existing) }
            return existing
        }
        // R118：校对保存也走这里。rebuild=true 时即使整本已链接也要按当前页缓存重合成；
        // 合并谱沿用 mx-book-<原谱id>，写回同一份曲目卡，书签与阅读位置不跟着换 id。
        // R135：原谱整理页面换过内容 id 后，旧整本 id 不再等于 mx-book-<新原谱id>；
        // 仍沿用当前链接指向的旧整本 id，否则会多出一份新卡并丢掉旧的阅读数据。
        val existingBook = reusableLinkedBookScoreId(oldLinks, library::contains)
        val imported = rebuildRecognitionBookInLibrary(
            library = library,
            originalId = originalId,
            pageCount = pageCount,
            title = originalDisplayTitle(original.name),
            bookScoreId = existingBook,
        ) ?: return null
        var linksOk = true
        for (page in 0 until pageCount) {
            linksOk = originalLibrary.link(originalId, imported.id, page) && linksOk
        }
        if (!linksOk) return null
        // 清掉旧版/中间版本留下的单页 OMR 指法谱，只保留这一份整本谱。
        for (legacy in oldLinks.filterNotNull().toSet()) {
            if (legacy != imported.id) {
                library.delete(legacy)
                originalLibrary.unlinkScore(legacy)
            }
        }
        // R137：原谱补页时新页未识别，R136 的迁移无法立刻计算；现在整本真正写到同一
        // score_id 后才拿改前整本与此刻的整本对照，把书签/进度/滚动/半页/GSF1 搬过来。
        // 全部写好才清待办；失败时保留待办，下一次 finalize/打开前仍会再试。
        runCatching { applyPendingBookReaderMigration(library, annotationSettings, imported.id) }
        // R116：就在最后一页收尾、曲库卡尚未刷新出来时先算好只读展示快照。对带跳过音的
        // 整本 OMR，这才第一次点开也从「每次重新求解十几秒」变成直接读 R115 快照；
        // 失败不影响识别结果，第一次打开仍会走原来的求解并自行写缓存。
        if (warmDisplaySnapshot) {
            runCatching {
                val entry = library.entries().firstOrNull { it.id == imported.id } ?: return@runCatching
                ScoreDocumentBuilder.warmFingeringDisplayCache(
                    entry = entry,
                    bytes = library.readBytes(entry) ?: return@runCatching,
                    fingeringCache = library.fingeringCacheHandle(imported.id),
                )
            }
        }
        return imported.id
    }

    /**
     * G-2 → R112：一页识别任务。结果先以不可见的 rqp- 页缓存写入曲库目录，
     * 等这本书每一页都到齐后合成一份整本谱再入库；不会再把一页变成一张曲目卡。
     */
    suspend fun runQueueJob(job: RecognitionJob<QueuedProofreading>) {
        val activeJob = currentCoroutineContext()[Job]
        try {
            val model = recognizePickedFile(
                file = job.file,
                pageIndex = job.pageIndex,
                timeoutMs = 1_800_000,
                isCancelled = { activeJob?.isActive != true },
                onProgress = { progress ->
                    // 回调来自 Default 调度器；回主线程改 Compose 状态。
                    scope.launch {
                        recognitionQueue = recognitionQueue.progress(job.id, progress, job.attempt)
                    }
                },
            )
            var scoreId: String? = null
            var saveNote: String? = null
            try {
                val originalId = job.originalId
                if (originalId == null) {
                    val imported = withContext(Dispatchers.Default) {
                        val xml = MusicXmlWriter.write(model.score)
                        library.importScore(xml.encodeToByteArray())
                    }
                    scoreId = imported.id
                } else {
                    // R129：原谱在识别途中被删时，旧任务不允许把结果再写回页缓存。
                    // 这是删除入口之外的兜底；正常删除会先取消并等待当前 worker。
                    check(withContext(Dispatchers.Default) { originalLibrary.entry(originalId) != null }) {
                        "原谱已删除，取消保存识别结果"
                    }
                    val savedPage = withContext(Dispatchers.Default) {
                        library.writeRecognitionPage(originalId, job.pageIndex, model.score)
                    }
                    check(savedPage) { "这一页的识别结果暂存失败" }
                    val mergedId = withContext(Dispatchers.Default) {
                        finalizeBookIfComplete(originalId)
                    }
                    scoreId = mergedId
                    saveNote = if (mergedId != null) {
                        "这本 ${job.pageCount} 页已合成一份整本指法谱，可在曲库中打开。"
                    } else {
                        "已识别第 ${job.pageIndex + 1}/${job.pageCount} 页；这本书全部页完成后合并为一份指法谱。"
                    }
                }
                userEntries = withContext(Dispatchers.Default) { library.entries() }
                originalEntries = withContext(Dispatchers.Default) {
                    runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                }
                if (scoreId != null) {
                    libraryExportFailed = false
                    libraryExportMessage = if (originalId != null) {
                        "整本识别完成：${job.file.name} 已生成一份 ${job.pageCount} 页指法谱。"
                    } else {
                        "后台识别完成：${job.file.name} ${job.pageLabel} 已生成指法谱。"
                    }
                }
            } catch (t: Throwable) {
                if (activeJob?.isActive != true) throw CancellationException("识别已取消")
                saveNote = "已识别，但保存失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
            }
            recognitionQueue = recognitionQueue.complete(
                job.id, model.withoutDecoded(), scoreId, saveNote, job.attempt,
            )
            if (scoreId != null && job.originalId != null) {
                recognitionQueue = recognitionQueue.attachBookScore(job.originalId, scoreId)
            }
        } catch (e: OmrCancelledException) {
            recognitionQueue = recognitionQueue.cancel(job.id, job.attempt)
        } catch (e: CancellationException) {
            recognitionQueue = recognitionQueue.cancel(job.id, job.attempt)
            throw e
        } catch (e: OmrTimeoutException) {
            recognitionQueue = recognitionQueue.fail(job.id, e.message ?: "识别超时", job.attempt)
        } catch (t: Throwable) {
            if (activeJob?.isActive != true) {
                recognitionQueue = recognitionQueue.cancel(job.id, job.attempt)
            } else {
                recognitionQueue = recognitionQueue.fail(
                    job.id,
                    t.message ?: t::class.simpleName ?: "未知错误",
                    job.attempt,
                )
            }
        }
    }

    /** 启动/续跑队列 worker：一次只跑一页，执行中任务被取消后继续下一页。 */
    fun ensureQueueWorker() {
        if (queueWorker?.isActive == true) return
        queueWorker = scope.launch {
            while (true) {
                val (nextQueue, job) = recognitionQueue.startNext()
                if (job == null) break
                recognitionQueue = nextQueue
                val child = scope.launch { runQueueJob(job) }
                queueCurrentJob = child
                try {
                    child.join()
                } finally {
                    queueCurrentJob = null
                }
            }
            queueWorker = null
        }
    }

    /** 队列「取消」按钮与隐藏验收钩子共用的入口。 */
    fun cancelQueueJob(id: String) {
        val wasRunning = recognitionQueue.jobs.firstOrNull { it.id == id }?.status ==
            RecognitionJobStatus.RUNNING
        recognitionQueue = recognitionQueue.cancel(id)
        if (wasRunning) queueCurrentJob?.cancel()
    }

    /** 队列「重试」按钮与隐藏验收钩子共用的入口。 */
    fun retryQueueJob(id: String) {
        recognitionQueue = recognitionQueue.retry(id)
        ensureQueueWorker()
    }

    /**
     * R129：删除原谱的共用步骤。先把属于它的任务从队列摘掉，再取消并等待在途 worker，
     * 最后才删原谱与隐藏页缓存——这样 worker 来不及在清理之后又写回一页 rqp-。
     * 只删这本书的识别任务；其它书的队列与已经生成的整本指法谱保持不动。
     */
    suspend fun deleteOriginalAndRecognitionProgress(originalId: String) {
        val runningThisOriginal = recognitionQueue.running?.originalId == originalId
        recognitionQueue = recognitionQueue.withoutOriginal(originalId)
        if (runningThisOriginal) {
            queueCurrentJob?.cancel()
            queueCurrentJob?.join()
        }
        withContext(Dispatchers.Default) {
            originalLibrary.delete(originalId)
            library.clearRecognitionPagesFor(originalId)
        }
    }

    /**
     * G-2：选中的文件先归档为原乐谱，再按页入队；[allPages] 为 true 时 PDF 每页一项。
     * 入队后立刻回到乐谱页，识别在根作用域里继续。
     */
    fun enqueueRecognitionFile(file: PickedRecognitionFile, allPages: Boolean) {
        libraryError = null
        scope.launch {
            try {
                val pageCount = withContext(Dispatchers.Default) {
                    runCatching { recognitionPageCount(file.bytes, file.name) }.getOrDefault(1)
                }.coerceAtLeast(1)
                val original = withContext(Dispatchers.Default) {
                    originalLibrary.import(file.name, file.bytes)
                }
                originalEntries = withContext(Dispatchers.Default) {
                    runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                }
                val pages = if (allPages) (0 until pageCount).toList() else listOf(0)
                var updated = recognitionQueue
                for (page in pages) {
                    val (next, _) = updated.enqueue(
                        file = file,
                        pageIndex = page,
                        pageCount = pageCount,
                        originalId = original.id,
                    )
                    updated = next
                }
                recognitionQueue = updated
                importChooser = false
                importError = null
                libraryExportFailed = false
                libraryExportMessage =
                    "已加入后台识别队列：${file.name} ${pages.size} 页，原乐谱已归档。"
                ensureQueueWorker()
            } catch (t: Throwable) {
                importError = "加入识别队列失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
                libraryError = importError
            }
        }
    }

    /** 从系统文件选择器挑一个文件加入队列（队列页的「添加文件」与识别导入页共用）。 */
    fun chooseQueueFile(allPages: Boolean) {
        importError = null
        libraryError = null
        pickRecognitionSource(RecognitionSource.FILE) { result ->
            when (result) {
                is RecognitionPickResult.Picked -> enqueueRecognitionFile(result.file, allPages)
                RecognitionPickResult.Cancelled -> Unit
                is RecognitionPickResult.Unavailable -> importError = "文件不可用：${result.message}"
                is RecognitionPickResult.Failed -> importError = "文件选择失败：${result.message}"
            }
        }
    }

    LaunchedEffect(Unit) {
        // R53：产品版不上报也没有「匿名使用统计」开关；升级安装的旧本地队列一并清掉。
        AppTelemetry.purgeRetiredUsageData()
        userEntries = withContext(Dispatchers.Default) {
            library.adoptPendingImports()
            library.entries()
        }
        val loadedOriginals = withContext(Dispatchers.Default) {
            runCatching { originalLibrary.entries() }.getOrDefault(emptyList())
        }
        originalEntries = loadedOriginals
        if (initialQueueDemo) {
            recognitionQueueRestored = true
            return@LaunchedEffect
        }
        // R117：上次进程被杀时未真正结束的页（排队 / 识别中 / 失败待重试）从本机
        // 偏好里取回。原谱字节与已识别的页缓存都在磁盘上：这里只按 originalId
        // 重新打开归档原谱，并剔除重启前已经写好的页，绝不把完成的页再识别一遍。
        val saved = decodePendingRecognitionJobs(annotationSettings.loadPendingRecognitionJobs())
        val restored = withContext(Dispatchers.Default) {
            restorePendingRecognitionQueue(
                saved = saved,
                originals = loadedOriginals,
                base = recognitionQueue,
                pageAlreadyRecognized = { originalId, page ->
                    library.readRecognitionPage(originalId, page) != null
                },
                readOriginalBytes = { originalId -> originalLibrary.readBytes(originalId) },
                finalizeBook = { originalId -> finalizeBookIfComplete(originalId) },
            )
        }
        val restoredQueue = restored.queue
        recognitionQueue = restoredQueue
        if (restored.finalizedOriginalIds.isNotEmpty()) {
            userEntries = withContext(Dispatchers.Default) { library.entries() }
            originalEntries = withContext(Dispatchers.Default) {
                runCatching { originalLibrary.entries() }.getOrDefault(loadedOriginals)
            }
        }
        recognitionQueueRestored = true
        if (restoredQueue.hasUnfinished) ensureQueueWorker()
    }

    // R117：只把「排队 / 识别中 / 失败待重试」这一小段状态写本机偏好；进度文字、
    // 识别结果与文件字节都不写。进度刷新时 wire 不变，不会每一帧都打存储。
    val pendingRecognitionWire = remember(recognitionQueue) {
        encodePendingRecognitionJobs(recognitionQueue)
    }
    LaunchedEffect(pendingRecognitionWire, recognitionQueueRestored, initialQueueDemo) {
        if (!recognitionQueueRestored || initialQueueDemo) return@LaunchedEffect
        if (annotationSettings.loadPendingRecognitionJobs() != pendingRecognitionWire) {
            annotationSettings.savePendingRecognitionJobs(pendingRecognitionWire)
        }
    }

    // 模拟器批量验收：把库中已导入的整本原谱按页排进同一个识别队列。
    // R112 起页结果只进隐藏缓存；全部页到齐才合成**一份**整本指法谱。
    LaunchedEffect(initialRecognizeOriginals, originalEntries, recognitionQueueRestored) {
        if (!recognitionQueueRestored || !initialRecognizeOriginals ||
            recognizeOriginalsStarted || originalEntries.isEmpty()
        ) {
            return@LaunchedEffect
        }
        recognizeOriginalsStarted = true
        var updated = recognitionQueue
        var refreshedUserEntries = userEntries
        for (entry in originalEntries) {
            val pageCount = entry.pageCount.coerceAtLeast(1)
            val oldLinks = (0 until pageCount).map { entry.linkedScoreForPage(it) }
            var finalized = oldLinks.firstOrNull()?.let { first ->
                oldLinks.all { it == first } && library.contains(first)
            } == true

            // 旧版本逐页入库的 OMR 指法谱：把它们当作页缓存收回，等整本到齐后换成一份；
            // 用户手工导入的非 OMR 曲目不动（只有 provenance=OMR 才迁移）。
            if (!finalized) {
                for (page in 0 until pageCount) {
                    if (library.readRecognitionPage(entry.id, page) != null) continue
                    val legacyId = oldLinks[page] ?: continue
                    val scoreBytes = withContext(Dispatchers.Default) {
                        library.entries().firstOrNull { it.id == legacyId }?.let { library.readBytes(it) }
                    } ?: continue
                    val legacyScore = runCatching {
                        MusicXmlScoreParser().parse(scoreBytes, ScoreFormat.MUSICXML)
                    }.getOrNull() ?: continue
                    if (legacyScore.source.provenance == SourceProvenance.OMR) {
                        withContext(Dispatchers.Default) {
                            library.writeRecognitionPage(entry.id, page, legacyScore)
                        }
                    }
                }
                val mergedId = withContext(Dispatchers.Default) { finalizeBookIfComplete(entry.id) }
                if (mergedId != null) finalized = true
            }

            if (finalized) continue
            val missingPages = (0 until pageCount).filter { page ->
                library.readRecognitionPage(entry.id, page) == null &&
                    updated.jobs.none { it.originalId == entry.id && it.pageIndex == page }
            }
            if (missingPages.isEmpty()) continue
            val bytes = withContext(Dispatchers.Default) { originalLibrary.readBytes(entry.id) } ?: continue
            val file = PickedRecognitionFile(entry.name, bytes)
            for (page in missingPages) {
                val (next, _) = updated.enqueue(
                    file = file,
                    pageIndex = page,
                    pageCount = pageCount,
                    originalId = entry.id,
                )
                updated = next
            }
        }
        recognitionQueue = updated
        refreshedUserEntries = withContext(Dispatchers.Default) { library.entries() }
        userEntries = refreshedUserEntries
        originalEntries = withContext(Dispatchers.Default) {
            runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
        }
        showQueue = true
        ensureQueueWorker()
    }

    // 模拟器无点击注入：从已保存的整本页缓存打开指定页，与校对页「上一页/下一页」
    // 使用同一个 openProofreadingPage；仅 --proofread-page 显式给出页码时触发。
    LaunchedEffect(initialProofreadPage, originalEntries, recognitionQueueRestored) {
        val page = initialProofreadPage ?: return@LaunchedEffect
        if (!recognitionQueueRestored || proofreadAutoStarted) return@LaunchedEffect
        val loaded = withContext(Dispatchers.Default) {
            originalEntries.asSequence()
                .filter { page in 0 until it.pageCount.coerceAtLeast(1) }
                .firstOrNull { entry ->
                    runCatching { library.readRecognitionPage(entry.id, page) }.getOrNull() != null
                }
                ?.let { entry -> originalLibrary.readBytes(entry.id)?.let { entry to it } }
        } ?: return@LaunchedEffect
        val (entry, bytes) = loaded
        proofreadAutoStarted = true
        val file = PickedRecognitionFile(entry.name, bytes)
        lastOmrFile = file
        openProofreadingPage(
            file = file,
            pageIndex = page,
            pageCount = entry.pageCount,
            sourceOriginalId = entry.id,
        )
    }

    // 验收取消路径：隐藏参数给出的页一到队列，就调用与「取消」按钮相同的入口一次。
    LaunchedEffect(initialQueueCancelPage, recognitionQueueRestored, recognitionQueue) {
        val page = initialQueueCancelPage ?: return@LaunchedEffect
        if (!recognitionQueueRestored || queueCancelAutoDone) return@LaunchedEffect
        val target = recognitionQueue.jobs.firstOrNull { job ->
            job.originalId != null && job.pageIndex == page &&
                job.status in setOf(RecognitionJobStatus.QUEUED, RecognitionJobStatus.RUNNING)
        } ?: return@LaunchedEffect
        queueCancelAutoDone = true
        cancelQueueJob(target.id)
    }

    // 验收重试路径：重启恢复成功后，对每个仍为失败/已取消的页走同一个 retryQueueJob。
    LaunchedEffect(initialQueueRetryInactive, recognitionQueueRestored, recognitionQueue) {
        if (!initialQueueRetryInactive || !recognitionQueueRestored || queueRetryAutoDone) {
            return@LaunchedEffect
        }
        val inactive = recognitionQueue.jobs.filter {
            it.status == RecognitionJobStatus.FAILED || it.status == RecognitionJobStatus.CANCELLED
        }
        if (inactive.isEmpty()) return@LaunchedEffect
        queueRetryAutoDone = true
        var next = recognitionQueue
        for (job in inactive) next = next.retry(job.id)
        recognitionQueue = next
        ensureQueueWorker()
    }

    LaunchedEffect(initialOmrDemo) {
        if (initialOmrDemo) {
            when (initialOmrDemoState) {
                OmrDemoState.RUNNING -> {
                    omrState = OmrUiState.Running(
                        "拉格玛（扫描）.pdf", initialOmrPage.coerceIn(0, 2), 3,
                        "识别音符 12/30 · 57%",
                    )
                    return@LaunchedEffect
                }
                OmrDemoState.FAILED -> {
                    omrState = OmrUiState.Failed(
                        "拉格玛（扫描）.pdf", initialOmrPage.coerceIn(0, 2), 3,
                        "无法读取这张图片，文件可能已损坏。",
                    )
                    return@LaunchedEffect
                }
                null -> Unit
            }
            val bytes = readBundledAsset("TestPages/omr-page.png")
            if (bytes == null) {
                libraryError = "演示页缺失：TestPages/omr-page.png"
            } else {
                val file = PickedRecognitionFile("omr-page.png", bytes)
                lastOmrFile = file
                startRecognition(
                    file = file,
                    pageIndex = initialOmrPage,
                    stopAtQualityGate = initialOmrPreview,
                    autoContinueAfterGate = initialOmrPreview && initialOmrPreviewAuto,
                )
            }
        }
    }

    LaunchedEffect(selectedOriginal?.id) {
        val active = selectedOriginal
        originalBytes = null
        originalLoadError = null
        organizingOriginal = false
        originalEditBusy = false
        originalEditError = null
        originalOrganizerBytes = null
        originalOrganizerSourceCount = 0
        originalAddingPages = false
        originalAddPickerOpen = false
        if (active != null) {
            val result = withContext(Dispatchers.Default) {
                runCatching { originalLibrary.readBytes(active.id) }
            }
            result.onSuccess { if (it == null) originalLoadError = "找不到原乐谱文件" else originalBytes = it }
                .onFailure { originalLoadError = it.message ?: "读取原乐谱失败" }
        }
    }

    LaunchedEffect(originalEditNotice) {
        val notice = originalEditNotice ?: return@LaunchedEffect
        delay(3_000)
        if (originalEditNotice == notice) originalEditNotice = null
    }

    LaunchedEffect(initialImportSource) {
        val source = initialImportSource ?: return@LaunchedEffect
        importChooser = true
        chooseRecognitionSource(source)
    }

    LaunchedEffect(initialScanDemo) {
        if (!initialScanDemo) return@LaunchedEffect
        // 模拟器没有相机：用随包测试照片跑完整的「照片 → 自动裁边 → PDF → 原乐谱」链路。
        val photo = readBundledAsset("TestPages/scan-photo.jpg")
        if (photo == null) {
            libraryError = "扫描演示照片缺失：TestPages/scan-photo.jpg"
        } else {
            val scanned = withContext(Dispatchers.Default) { scannedOriginalFromPhoto(photo) }
            if (scanned == null) {
                libraryError = "扫描演示失败：无法把照片转成 PDF"
            } else {
                try {
                    val entry = withContext(Dispatchers.Default) {
                        originalLibrary.import(scanned.name, scanned.bytes)
                    }
                    originalEntries = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                    libraryExportFailed = false
                    libraryExportMessage = "扫描已归档为原乐谱：${entry.name}"
                    selectedOriginal = entry
                } catch (t: Throwable) {
                    libraryError = "扫描演示失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
                }
            }
        }
    }

    // 调试/验收：等原乐谱列表读完后按文件名直接打开查看器（与 --open <曲库 id> 同性质）。
    LaunchedEffect(initialOriginalDemo, originalEntries) {
        val wanted = initialOriginalDemo ?: return@LaunchedEffect
        val entry = originalEntries.firstOrNull { it.name == wanted } ?: return@LaunchedEffect
        if (selectedOriginal == null) selectedOriginal = entry
    }

    // R110：随包五首示范曲已从安装包移除。只列出确实带在包内的随包曲目；
    // 没有 Scores 资源的安装包返回空表，曲库只剩用户自己的乐谱。
    val bundledEntries = remember { BundledLibrary.installedEntries() }
    val allEntries = bundledEntries + userEntries
    val displayEntries = applyScoreMetadataOverrides(allEntries, metadataOverrides)
    // 用户亲手填写的名称优先于自动翻译：覆盖生效期间不再用旧译文，也不发去翻译。
    val displayTranslations = translationCache.filterKeys { it !in metadataOverrides }
    val translationEntries = displayEntries.filter { it.id !in metadataOverrides }

    // G-3：只在非原文模式下补齐缺失译文；逐首失败不影响其它曲目，原文始终可见。
    LaunchedEffect(translationMode, translationEntries) {
        val effectMode = translationMode
        if (effectMode == MetadataTranslationMode.ORIGINAL) {
            translationBusy = false
            translationNotice = null
            return@LaunchedEffect
        }
        val missing = entriesNeedingMetadataTranslation(translationEntries, translationCache).size
        if (missing == 0) {
            translationBusy = false
            translationNotice = if (translationCache.isEmpty()) null else "曲名与作曲家已翻译"
            return@LaunchedEffect
        }
        translationBusy = true
        translationNotice = "正在翻译 $missing 首曲目…"
        val translationJob = currentCoroutineContext()[Job]
        try {
            val batch = withContext(Dispatchers.Default) {
                translateMissingMetadataCancellable(
                    entries = translationEntries,
                    cache = translationCache,
                    translator = platformMetadataTranslator(),
                    isActive = { translationJob?.isActive != false },
                    // R-1：每完成一首就先落盘。即使随后取消/切回原文，已完成译文也不会丢。
                    onBatch = { snapshot ->
                        annotationSettings.saveTranslationCache(
                            encodeMetadataTranslationCache(snapshot.cache),
                        )
                    },
                )
            }
            translationCache = batch.cache
            annotationSettings.saveTranslationCache(encodeMetadataTranslationCache(batch.cache))
            translationBusy = false
            translationNotice = when {
                batch.attempted == 0 -> "没有需要翻译的曲目"
                batch.failed == 0 -> "翻译完成（${batch.translatedEntries} 首）"
                batch.failed == batch.attempted ->
                    "翻译服务不可用，已保留原文"
                else -> "翻译完成：${batch.attempted - batch.failed} 首成功，" +
                    "${batch.failed} 首失败（保留原文）"
            }
        } finally {
            // 被取消时 withContext 会抛出，正常路径不会走到上面的赋值；这里统一从
            // 偏好存储恢复已落盘的已完成条目，并收掉忙碌状态。
            val persisted = decodeMetadataTranslationCache(annotationSettings.loadTranslationCache()) +
                bundledMetadataTranslations
            if (persisted != translationCache) translationCache = persisted
            if (translationMode == effectMode) translationBusy = false
        }
    }

    if (guideVisible) {
        WelcomeGuideScreen(firstRun = !welcomeSeen, onClose = closeGuide)
        return
    }

    if (showAbout) {
        AboutScreen(onBack = { showAbout = false })
        return
    }

    if (showModelConfig) {
        ModelProviderScreen(onBack = { showModelConfig = false })
        return
    }

    if (showSettings) {
        SettingsScreen(
            annotationLevel = annotationLevel,
            onSelectAnnotationLevel = changeAnnotationLevel,
            tabRhythmEnabled = showTabRhythm,
            onToggleTabRhythm = { changeTabRhythm(!showTabRhythm) },
            keepAwakeEnabled = keepAwakeEnabled,
            onToggleKeepAwake = { changeKeepAwake(!keepAwakeEnabled) },
            defaultSpeed = defaultSpeed,
            onSelectDefaultSpeed = changeDefaultSpeed,
            defaultLoopMode = defaultLoopMode,
            onSelectDefaultLoopMode = changeDefaultLoopMode,
            translationMode = translationMode,
            translationBusy = translationBusy,
            translationNotice = translationNotice,
            onSelectTranslationMode = changeTranslationMode,
            backupBusy = backupBusy,
            backupMessage = backupMessage,
            onExportBackup = exportBackup,
            onRestoreBackup = restoreBackup,
            appearance = appearance,
            onSelectAppearance = onSelectAppearance,
            onAbout = { showAbout = true },
            onOpenGuide = { guideVisible = true },
            onOpenModelConfig = { showModelConfig = true },
            onBack = { showSettings = false },
            scrollState = settingsScrollState,
        )
        return
    }

    if (importChooser) {
        RecognitionImportScreen(
            error = importError,
            onChoose = { source -> chooseRecognitionSource(source) },
            onQueueFile = { allPages -> chooseQueueFile(allPages) },
            onBack = {
                importError = null
                importChooser = false
            },
        )
        return
    }

    fun saveCurrentOmr() {
        val ready = omrState as? OmrUiState.Ready ?: return
        if (ready.saving) return
        val savedModel = ready.model
        val sourceOriginalId = ready.sourceOriginalId
        omrState = ready.copy(saving = true, saveError = null)
        scope.launch {
            try {
                var bookScoreId: String? = null
                if (sourceOriginalId != null) {
                    // R118：从原谱进来的校对先写回这一页的 rqp- 缓存，整本到齐就
                    // 无条件重合成同一份 mx-book-*；不再另存一首单页指法谱。
                    bookScoreId = withContext(Dispatchers.Default) {
                        val original = originalLibrary.entry(sourceOriginalId)
                        check(original != null) { "原乐谱已不在曲库，无法更新整本指法谱" }
                        check(savedModel.pageIndex in 0 until original.pageCount) {
                            "这一页已不在原乐谱中，请返回曲库重新打开"
                        }
                        // R133：先读改前整本，和改后整本按解析后的 note id 比较（如
                        // n1-317-3），不能拿页缓存局部 id 加前缀来猜。局部 id 在
                        // 合并写读后会重新编号；只有同一整本 id 才能命中 GSF1 日志。
                        val bookIdBefore = originalLibrary.linkedScore(sourceOriginalId)
                            ?: OmrBookMerger.scoreIdForOriginal(sourceOriginalId)
                        val bookBefore = library.readScore(bookIdBefore)
                        // R137：如果这次保存正好补完整本、还要消费补页留下的
                        // 待办，bookBefore 是改页序前的整本，note_id 不能逐号比较；
                        // 先待迁移日志按内容搬到新编号，再用页内 USER 映射做 R133
                        // 的清理，不能把刚搬好的旧音指法当成「改了指法」删掉。
                        val hadPendingReaderMigration =
                            readPendingBookReaderMigration(library, bookIdBefore) != null
                        check(
                            library.writeRecognitionPage(
                                sourceOriginalId,
                                savedModel.pageIndex,
                                savedModel.score,
                            ),
                        ) { "无法保存这一页的校对结果" }
                        // R120：先落库并回到可打开态；展示快照在下面排后台任务，
                        // 不再让保存按钮等整本束搜索。
                        val mergedId = finalizeBookIfComplete(
                            sourceOriginalId,
                            rebuild = true,
                            warmDisplaySnapshot = false,
                        )
                        if (mergedId != null) {
                            val bookAfter = library.readScore(mergedId)
                            if (bookAfter != null) {
                                val changedFingeringNotes = if (hadPendingReaderMigration) {
                                    emptySet()
                                } else {
                                    changedFingeringNoteIds(bookBefore, bookAfter)
                                }
                                var pageStartMeasure = 0
                                for (prior in 0 until savedModel.pageIndex) {
                                    pageStartMeasure += library.readRecognitionPage(
                                        sourceOriginalId,
                                        prior,
                                    )?.measures?.size ?: 0
                                }
                                // R133 旧稿升级：即使这次只是再点一次保存、指法字段没变，
                                // 页内已保存的 USER 指法也重新确认了；旧 GSF1 里同一音的
                                // 操作同样必须失效，否则旧日志仍会在重开时盖回来。
                                val pageUsers = bookNoteIdsForPageUserFingerings(
                                    page = savedModel.score,
                                    book = bookAfter,
                                    pageStartMeasureIndex = pageStartMeasure,
                                )
                                val staleNoteIds = changedFingeringNotes + pageUsers
                                if (staleNoteIds.isNotEmpty()) {
                                    check(
                                        pruneProofreadingEditorLog(
                                            annotationSettings,
                                            mergedId,
                                            staleNoteIds,
                                        ),
                                    ) { "无法更新这一页的指法修改记录" }
                                }
                            }
                        }
                        mergedId
                    }
                } else {
                    val imported = withContext(Dispatchers.Default) {
                        val xml = MusicXmlWriter.write(savedModel.score)
                        library.importScore(xml.encodeToByteArray())
                    }
                    withContext(Dispatchers.Default) {
                        val original = runCatching {
                            originalLibrary.import(savedModel.file.name, savedModel.file.bytes)
                        }.getOrNull()
                        if (original != null) {
                            // P2-9：手工保存也记录保存的是哪一页，后保存的页不覆盖前页。
                            originalLibrary.link(original.id, imported.id, savedModel.pageIndex)
                        }
                    }
                    bookScoreId = imported.id
                }
                userEntries = withContext(Dispatchers.Default) { library.entries() }
                originalEntries = withContext(Dispatchers.Default) {
                    runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                }
                val warmEntry = bookScoreId?.let { id -> userEntries.firstOrNull { it.id == id } }
                if (sourceOriginalId != null && bookScoreId != null && warmEntry != null) {
                    val warmId = bookScoreId
                    fingeringWarmQueue.enqueue(scope, warmId) {
                        val warmBytes = library.readBytes(warmEntry) ?: return@enqueue
                        ScoreDocumentBuilder.warmFingeringDisplayCache(
                            entry = warmEntry,
                            bytes = warmBytes,
                            fingeringCache = library.fingeringCacheHandle(warmId),
                        )
                    }
                }
                val current = omrState
                if (current is OmrUiState.Ready &&
                    current.fileName == ready.fileName && current.pageIndex == ready.pageIndex &&
                    current.sourceOriginalId == sourceOriginalId
                ) {
                    omrState = when {
                        sourceOriginalId != null && bookScoreId == null ->
                            // 这本书还有页没识别完：修改已进页缓存，暂时还没有可开的整本。
                            current.finishSavedToPageCache(savedModel)
                        bookScoreId != null -> current.finishSave(savedModel, bookScoreId)
                        else -> current.copy(
                            saving = false,
                            saveError = "保存失败：没有生成可打开的指法谱，请重试",
                        )
                    }
                }
            } catch (t: Throwable) {
                val current = omrState
                if (current is OmrUiState.Ready &&
                    current.fileName == ready.fileName && current.pageIndex == ready.pageIndex &&
                    current.sourceOriginalId == sourceOriginalId
                ) {
                    omrState = current.copy(
                        saving = false,
                        saveError = t.message ?: t::class.simpleName ?: "未知错误",
                    )
                }
            }
        }
    }

    val activeOmr = omrState
    LaunchedEffect(
        initialOmrSaveAuto,
        (activeOmr as? OmrUiState.Ready)?.savedScoreId,
        (activeOmr as? OmrUiState.Ready)?.saving,
        (activeOmr as? OmrUiState.Ready)?.saveError,
        (activeOmr as? OmrUiState.Ready)?.savedToPageCache,
    ) {
        if (!initialOmrSaveAuto) return@LaunchedEffect
        val ready = omrState as? OmrUiState.Ready ?: return@LaunchedEffect
        if (ready.saving || ready.savedScoreId != null || ready.savedToPageCache || ready.saveError != null) {
            return@LaunchedEffect
        }
        delay(500)
        saveCurrentOmr()
    }
    // 验收再校对：只对已打开的校对页做一次确定性改音，走界面同一个 ProofreadingEdits，
    // 随后由 --omr-save-auto 调用同一保存路径；正常启动不传该参数。
    LaunchedEffect(
        initialOmrEditAuto,
        (activeOmr as? OmrUiState.Ready)?.savedScoreId,
        (activeOmr as? OmrUiState.Ready)?.savedToPageCache,
        (activeOmr as? OmrUiState.Ready)?.saving,
    ) {
        if (!initialOmrEditAuto || omrEditAutoApplied) return@LaunchedEffect
        val ready = omrState as? OmrUiState.Ready ?: return@LaunchedEffect
        if (ready.saving) return@LaunchedEffect
        val noteId = ready.model.score.measures.asSequence()
            .flatMap { it.voices.asSequence() }
            .flatMap { it.events.asSequence() }
            .firstOrNull { it.pitch_midi != null && !it.is_rest && !it.is_grace && it.tie?.is_tie_stop != true }
            ?.note_id ?: return@LaunchedEffect
        omrEditAutoApplied = true
        val fixed = ProofreadingEdits.transposeNote(ready.model.score, noteId, 1)
            ?: return@LaunchedEffect
        val latest = omrState as? OmrUiState.Ready ?: return@LaunchedEffect
        if (latest.pageIndex == ready.pageIndex && latest.fileName == ready.fileName) {
            omrState = latest.withEditedScore(fixed)
        }
    }
    if (activeOmr != null) {
        Box(Modifier.fillMaxSize()) {
        ProofreadingScreen(
            state = activeOmr,
            onCancel = {
                pendingOmrLeave = null
                omrJob?.cancel()
                omrState = null
            },
            onBack = {
                if (activeOmr is OmrUiState.Ready && activeOmr.hasUnsavedChanges) {
                    pendingOmrLeave = OmrPendingLeave.BackToLibrary
                } else {
                    pendingOmrLeave = null
                    omrJob?.cancel()
                    omrState = null
                }
            },
            onStartRecognition = {
                val gate = omrState as? OmrUiState.QualityGate ?: return@ProofreadingScreen
                startRecognition(
                    file = gate.inspection.file,
                    pageIndex = gate.pageIndex,
                    stopAtQualityGate = false,
                    precomputed = gate.inspection,
                    sourceOriginalId = gate.sourceOriginalId,
                )
            },
            onRetry = {
                lastOmrFile?.let {
                    startRecognition(
                        it, activeOmr.pageIndex,
                        sourceOriginalId = activeOmr.sourceOriginalId,
                    )
                }
            },
            onReprocessPage = { pageIndex ->
                if (activeOmr is OmrUiState.Ready && activeOmr.hasUnsavedChanges) {
                    pendingOmrLeave = OmrPendingLeave.SwitchPage(pageIndex)
                } else {
                    val file = (activeOmr as? OmrUiState.Ready)?.model?.file
                        ?: (activeOmr as? OmrUiState.QualityGate)?.inspection?.file
                        ?: lastOmrFile
                    if (file != null) {
                        if (activeOmr is OmrUiState.Ready) {
                            // R119：邻页已保存就直接读回那一页，不重新识别覆盖修改。
                            openProofreadingPage(
                                file = file,
                                pageIndex = pageIndex,
                                pageCount = activeOmr.pageCount,
                                sourceOriginalId = activeOmr.sourceOriginalId,
                            )
                        } else {
                            startRecognition(
                                file,
                                pageIndex,
                                stopAtQualityGate = activeOmr is OmrUiState.QualityGate,
                                sourceOriginalId = activeOmr.sourceOriginalId,
                            )
                        }
                    }
                }
            },
            onSave = { saveCurrentOmr() },
            onOpenSaved = { id ->
                omrState = null
                pendingReaderRunLanding = null
                selectedId = id
            },
            onFixSlur = { issue ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val noteId = issue.note_id ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.applySlurAsTie(current.model.score, noteId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onTransposeNote = { noteId, semitones ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.transposeNote(current.model.score, noteId, semitones)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetNotePitch = { noteId, step, alter ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.setNotePitch(current.model.score, noteId, step, alter)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onShiftNoteDiatonic = { noteId, steps ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.shiftDiatonic(current.model.score, noteId, steps)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onMoveNoteOnset = { noteId, onset ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.moveNoteOnset(current.model.score, noteId, onset)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onToggleNoteSpelling = { noteId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.toggleNoteSpelling(current.model.score, noteId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onDeleteNote = { noteId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.deleteNote(current.model.score, noteId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onDeleteMeasure = { measureIndex ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.deleteMeasure(current.model.score, measureIndex)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSplitMeasure = { measureIndex, tickInMeasure ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.splitMeasure(current.model.score, measureIndex, tickInMeasure)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onMergeMeasure = { measureIndex ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.mergeWithNextMeasure(current.model.score, measureIndex)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onInsertEmptyMeasure = { measureIndex ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.insertEmptyMeasure(current.model.score, measureIndex)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onAddFirstNoteToEmptyMeasure = { measureIndex ->
                val current = omrState as? OmrUiState.Ready
                val inserted = current?.let {
                    ProofreadingEdits.addFirstNoteToEmptyMeasure(it.model.score, measureIndex)
                }
                if (current != null && inserted != null) {
                    omrState = current.withEditedScore(inserted.score)
                    inserted.noteId
                } else {
                    null
                }
            },
            onAddWholeMeasureRestToEmptyMeasure = { measureIndex ->
                val current = omrState as? OmrUiState.Ready
                val inserted = current?.let {
                    ProofreadingEdits.addWholeMeasureRestToEmptyMeasure(it.model.score, measureIndex)
                }
                if (current != null && inserted != null) {
                    omrState = current.withEditedScore(inserted.score)
                    inserted.noteId
                } else {
                    null
                }
            },
            onReplaceRestWithFirstNote = { restId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.replaceRestWithFirstNote(current.model.score, restId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onReplaceNoteWithRest = { noteId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.replaceNoteWithRest(current.model.score, noteId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onInsertNote = { anchorId, before ->
                val current = omrState as? OmrUiState.Ready
                val inserted = current?.let {
                    ProofreadingEdits.insertNote(it.model.score, anchorId, before)
                }
                if (current != null && inserted != null) {
                    omrState = current.withEditedScore(inserted.score)
                    inserted.noteId
                } else {
                    null
                }
            },
            onAddSimultaneousNote = { anchorId ->
                val current = omrState as? OmrUiState.Ready
                val inserted = current?.let {
                    ProofreadingEdits.insertSimultaneousNote(it.model.score, anchorId)
                }
                if (current != null && inserted != null) {
                    omrState = current.withEditedScore(inserted.score)
                    inserted.noteId
                } else {
                    null
                }
            },
            onInsertRest = { anchorId, before ->
                val current = omrState as? OmrUiState.Ready
                val inserted = current?.let {
                    ProofreadingEdits.insertRest(it.model.score, anchorId, before)
                }
                if (current != null && inserted != null) {
                    omrState = current.withEditedScore(inserted.score)
                    inserted.noteId
                } else {
                    null
                }
            },
            onSetNoteDuration = { noteId, durationTick ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.setNoteDuration(current.model.score, noteId, durationTick)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onAdoptRightHandFingering = { noteId, letter ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.applyRightHandFingering(current.model.score, noteId, letter)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onAdoptStringNumber = { noteId, stringNumber ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.applyStringNumber(current.model.score, noteId, stringNumber)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onAdoptLeftHandFinger = { noteId, finger ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.applyLeftHandFinger(current.model.score, noteId, finger)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetManualFingering = { noteId, leftFinger, stringNumber, rightLetter, fret ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.applyManualFingering(
                    current.model.score,
                    noteId,
                    leftFinger,
                    stringNumber,
                    rightLetter,
                    fret,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetHarmony = { measureIndex, tickInMeasure, mark ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.setHarmony(
                    current.model.score,
                    measureIndex,
                    tickInMeasure,
                    mark.root_step,
                    mark.root_alter,
                    mark.kind,
                    mark.kind_text,
                    mark.bass_step,
                    mark.bass_alter,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onDeleteHarmony = { measureIndex, tickInMeasure ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.deleteHarmony(
                    current.model.score,
                    measureIndex,
                    tickInMeasure,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onAddSlur = { fromNoteId, toNoteId ->
                val current = omrState as? OmrUiState.Ready
                val fixed = current?.let {
                    ProofreadingEdits.addSlur(it.model.score, fromNoteId, toNoteId)
                }
                if (current != null && fixed != null) {
                    omrState = current.withEditedScore(fixed)
                    true
                } else {
                    false
                }
            },
            onDeleteSlur = { slurId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.deleteSlur(current.model.score, slurId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetSlurKind = { slurId, kind ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.changeSlurKind(current.model.score, slurId, kind)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onAddTie = { fromNoteId, toNoteId ->
                val current = omrState as? OmrUiState.Ready
                val fixed = current?.let {
                    ProofreadingEdits.addTie(it.model.score, fromNoteId, toNoteId)
                }
                if (current != null && fixed != null) {
                    omrState = current.withEditedScore(fixed)
                    true
                } else {
                    false
                }
            },
            onDeleteTie = { tieGroupId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.deleteTie(current.model.score, tieGroupId)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onDeleteTieLink = { fromNoteId, toNoteId ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.deleteTieLink(
                    current.model.score,
                    fromNoteId,
                    toNoteId,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetKeySignature = { measureIndex, fifths ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.setKeySignature(
                    current.model.score,
                    measureIndex,
                    fifths,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetKeyMode = { measureIndex, mode ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.setKeySignatureMode(
                    current.model.score,
                    measureIndex,
                    mode,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onSetTimeSignature = { measureIndex, beats, beatType ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.setTimeSignature(
                    current.model.score,
                    measureIndex,
                    beats,
                    beatType,
                )
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onFillMeasureGap = { measureIndex ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val fixed = ProofreadingEdits.fillMeasureGapWithRest(current.model.score, measureIndex)
                if (fixed != null) {
                    omrState = current.withEditedScore(fixed)
                }
            },
            onToggleAutoRepair = {
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                omrState = current.toggleAutoRepair()
            },
            onToggleAck = { issue ->
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                val key = issueKey(issue)
                val nextAck = if (key in current.acknowledged) current.acknowledged - key else current.acknowledged + key
                omrState = current.copy(acknowledged = nextAck)
            },
            onUndo = {
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                omrState = current.undoEdit()
            },
            onRedo = {
                val current = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                omrState = current.redoEdit()
            },
            showTabRhythm = showTabRhythm,
        )
        val pending = pendingOmrLeave
        if (pending != null && activeOmr is OmrUiState.Ready) {
            val title: String
            val message: String
            val leaveLabel: String
            when (pending) {
                OmrPendingLeave.BackToLibrary -> {
                    title = "本页还没保存"
                    message = "返回乐谱会丢掉这一页的识别结果和未保存的修改。\n若要保留，请先点「继续校对」，再保存到乐谱。"
                    leaveLabel = "放弃并离开"
                }
                is OmrPendingLeave.SwitchPage -> {
                    title = "第 ${activeOmr.pageIndex + 1} 页还没保存"
                    message = "换到第 ${pending.pageIndex + 1} 页会丢掉当前页的识别结果和修改。\n若要保留，请先点「继续校对」并保存。"
                    leaveLabel = "放弃并换页"
                }
            }
            OmrLeaveConfirmDialog(
                title = title,
                message = message,
                leaveLabel = leaveLabel,
                onStay = { pendingOmrLeave = null },
                onLeave = {
                    pendingOmrLeave = null
                    when (pending) {
                        OmrPendingLeave.BackToLibrary -> {
                            omrJob?.cancel()
                            omrState = null
                        }
                        is OmrPendingLeave.SwitchPage -> {
                            openProofreadingPage(
                                file = activeOmr.model.file,
                                pageIndex = pending.pageIndex,
                                pageCount = activeOmr.pageCount,
                                sourceOriginalId = activeOmr.sourceOriginalId,
                            )
                        }
                    }
                },
            )
        }
        }
        return
    }

    val selected = displayEntries.firstOrNull { it.id == selectedId }
    // R23：从曲目单打开时带上整单上下文；翻译/用户改名后的标题也一起带进「下一首」预告。
    val setlistTitleByMember = displayEntries.associate { shown ->
        shown.id to libraryCardTitle(shown, translationMode, displayTranslations[shown.id])
    } + originalEntries.associate { original ->
        setlistOriginalMemberId(original.id) to originalCardTitle(original)
    }
    val selectedSetlistRun = selected?.let { entry ->
        readerSetlistRun(
            setlists = setlists,
            setlistId = activeSetlistId,
            currentMemberId = entry.id,
            titleByMemberId = setlistTitleByMember,
        )
    }

    // 看谱页强制竖屏（用户反馈）：进入 ReaderScreen 时锁定竖屏并请求窗口切到竖屏；
    // 回到曲库/设置/操作页时解除，横屏只留给设置和操作。原乐谱/队列浮层盖在看谱页上时
    // selected 仍非空，保持竖屏，浮层里的操作不会被横屏打断。
    DisposableEffect(selected != null) {
        val reading = selected != null
        setReadingPortraitLock(reading)
        onDispose {
            if (reading) setReadingPortraitLock(false)
        }
    }

    val activeOriginal = selectedOriginal
    // R25：只有从曲目单第 1 层打开的原谱才带续翻上下文；看谱页里顺手打开的
    // 关联原谱仍只是「查看原谱」，不能沿曲目单把读者带到别的谱。
    val activeOriginalSetlistRun = if (selected == null) {
        activeOriginal?.let { original ->
            readerSetlistRun(
                setlists = setlists,
                setlistId = activeSetlistId,
                currentMemberId = setlistOriginalMemberId(original.id),
                titleByMemberId = setlistTitleByMember,
            )
        }
    } else {
        null
    }

    // R22：曲目单变化统一落盘；顺便去掉已不存在的曲谱，避免备份带着空引用。
    val storeSetlists: (List<Setlist>) -> Unit = { next ->
        val cleaned = pruneSetlistScores(next, setlistTitleByMember.keys)
        setlists = cleaned
        annotationSettings.saveSetlists(encodeSetlists(cleaned))
    }

    /** R25：曲目单成员既可以是指法谱 id，也可以是 `original:<id>` 的原谱键。 */
    fun openSetlistMember(
        memberId: String,
        landing: ReaderRunLanding? = null,
        continuePlayback: Boolean = false,
        playbackRate: Double? = null,
    ) {
        val originalId = originalIdFromSetlistMember(memberId)
        if (originalId != null) {
            val original = originalEntries.firstOrNull { it.id == originalId } ?: return
            pendingReaderRunLanding = null
            originalBytes = null
            originalLoadError = null
            selectedId = null
            if (landing != null) {
                originalPages = rememberOriginalViewerPage(
                    originalPages,
                    annotationSettings,
                    original.id,
                    readerRunLandingPage(landing, original.pageCount),
                    original.pageCount,
                )
            }
            selectedOriginal = original
            return
        }
        val next = displayEntries.firstOrNull { it.id == memberId } ?: return
        selectedOriginal = null
        originalBytes = null
        pendingReaderRunLanding = landing?.let {
            PendingReaderRunLanding(
                memberId = next.id,
                landing = it,
                continuePlayback = continuePlayback,
                playbackRate = playbackRate,
            )
        }
        selectedId = next.id
    }

    // R84：照片顺序就是 PDF 页序；每张的转向随照片一起进裁剪与写 PDF。
    // 确认页（相册、相机与单张）走这里；整批成功后才进入原谱库。
    val archiveScannedPhotos: (List<ScanPageDraft>) -> Unit = archive@{ photos ->
        if (photos.isEmpty()) return@archive
        libraryError = null
        libraryExportFailed = false
        libraryExportMessage = if (photos.size == 1) {
            "正在裁剪照片并保存为原谱…"
        } else {
            "正在按顺序裁剪 ${photos.size} 张照片并保存为原谱…"
        }
        scope.launch {
            try {
                val fileName = nextScannedOriginalName(originalEntries.map { it.name })
                val scanned = withContext(Dispatchers.Default) {
                    scannedOriginalFromPhotos(
                        photos.map { it.bytes },
                        photos.map { it.quarterTurns },
                    )
                }
                if (scanned == null) {
                    libraryExportFailed = true
                    libraryExportMessage = if (photos.size == 1) {
                        "扫描失败：无法读取这张照片，请改用「导入原谱（PDF / 图片）…」"
                    } else {
                        "扫描失败：有照片无法读取，请重新选择，或改用「导入原谱（PDF / 图片）…」"
                    }
                    return@launch
                }
                val entry = withContext(Dispatchers.Default) {
                    originalLibrary.import(fileName, scanned.bytes)
                }
                originalEntries = withContext(Dispatchers.Default) {
                    runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                }
                libraryExportFailed = false
                libraryExportMessage = if (photos.size == 1) {
                    "扫描已归档为原乐谱：${entry.name}"
                } else {
                    "已将 ${photos.size} 张照片按顺序保存为一份原谱：${entry.name}"
                }
                selectedOriginal = entry
            } catch (t: Throwable) {
                libraryExportFailed = true
                libraryExportMessage = "扫描失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
            }
        }
    }

    // R85：确认页可以再回相册补页。新选的页接在已有页后面，之前排好的顺序与转向
    // 不动；一次只给系统选择器「剩余名额」，超选或读图失败时已有列表保持原样。
    val addScanPhotosFromLibrary: () -> Unit = add@{
        val current = pendingScanPhotos ?: return@add
        if (scanAddPickerOpen) return@add
        val remaining = remainingScanPageSlots(current)
        if (remaining == 0) {
            scanReviewNotice = "一份原谱最多 $MAX_SCAN_PHOTO_PAGES 张，已经到上限。可以移除一页后再添加。"
            return@add
        }
        scanReviewNotice = null
        scanAddPickerOpen = true
        pickRecognitionPhotos(maxSelection = remaining) { result ->
            scanAddPickerOpen = false
            val currentAtReturn = pendingScanPhotos ?: return@pickRecognitionPhotos
            when (result) {
                is RecognitionPhotosPickResult.Picked -> {
                    val outcome = appendScanPages(
                        pages = currentAtReturn,
                        added = result.files.map { ScanPageDraft(it.bytes) },
                    )
                    if (outcome.error != null) {
                        scanReviewNotice = outcome.error
                    } else if (outcome.addedCount > 0) {
                        pendingScanPhotos = outcome.pages
                        // 继续补页是一次新的编辑动作：之前那页的「撤销移除」不能
                        // 再把列表顶到 20 张以上，也避免恢复后跨在新页之间造成误解。
                        lastRemovedScanPage = null
                        scanReviewNotice = null
                    }
                }
                RecognitionPhotosPickResult.Cancelled -> Unit
                is RecognitionPhotosPickResult.Unavailable ->
                    scanReviewNotice = "没能打开相册：${result.message}"
                is RecognitionPhotosPickResult.Failed ->
                    scanReviewNotice = "添加照片失败：${result.message}"
            }
        }
    }

    // R87：已保存原谱的整理页里继续从相册补页。新照片先裁边转正、接到临时工作
    // PDF 末尾；原谱文件此刻不动，草稿里仍可用前移/后移放到任意位置，取消全丢。
    val addOriginalPhotosFromLibrary: () -> Unit = add@{
        val currentOriginal = selectedOriginal ?: return@add
        val workingBytes = originalOrganizerBytes ?: originalBytes ?: return@add
        if (!organizingOriginal || originalEditBusy || originalAddingPages || originalAddPickerOpen) {
            return@add
        }
        val sourceCount = originalOrganizerSourceCount.coerceAtLeast(currentOriginal.pageCount)
        val remaining = remainingOriginalPhotoSlots(sourceCount)
        if (remaining == 0) {
            originalEditError = "这份原谱已有 $sourceCount 页，达到补页上限；可以先移除误扫页再整理。"
            return@add
        }
        originalEditError = null
        originalAddPickerOpen = true
        pickRecognitionPhotos(maxSelection = remaining) { result ->
            originalAddPickerOpen = false
            if (!organizingOriginal || selectedOriginal?.id != currentOriginal.id) return@pickRecognitionPhotos
            when (result) {
                is RecognitionPhotosPickResult.Picked -> {
                    val jpegPages = result.files.map { it.bytes }
                    if (jpegPages.isEmpty()) return@pickRecognitionPhotos
                    // 系统选择器已按剩余名额限制；这里再守一道，超选时整批拒绝。
                    if (jpegPages.size > remainingOriginalPhotoSlots(sourceCount)) {
                        originalEditError =
                            "这次选了 ${jpegPages.size} 张，当前还能再加 ${remainingOriginalPhotoSlots(sourceCount)} 张。请减少选择后重试。"
                        return@pickRecognitionPhotos
                    }
                    originalEditError = null
                    originalAddingPages = true
                    scope.launch {
                        val merged = withContext(Dispatchers.Default) {
                            runCatching {
                                appendScannedPhotosToOriginalPdf(
                                    workingBytes,
                                    jpegPages,
                                    List(jpegPages.size) { 0 },
                                )
                            }.getOrNull()
                        }
                        if (!organizingOriginal || selectedOriginal?.id != currentOriginal.id) {
                            originalAddingPages = false
                            return@launch
                        }
                        if (merged == null) {
                            originalAddingPages = false
                            originalEditError = "没能把新照片加入原谱。原文件没有改动，请重试。"
                            return@launch
                        }
                        originalOrganizerBytes = merged
                        originalOrganizerSourceCount = sourceCount + jpegPages.size
                        originalAddingPages = false
                    }
                }
                RecognitionPhotosPickResult.Cancelled -> Unit
                is RecognitionPhotosPickResult.Unavailable ->
                    originalEditError = "没能打开相册：${result.message}"
                is RecognitionPhotosPickResult.Failed ->
                    originalEditError = "添加照片失败：${result.message}"
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    if (selected == null && showSetlists) {
        SetlistsScreen(
            setlists = setlists,
            entries = displayEntries,
            originalEntries = originalEntries,
            translationMode = translationMode,
            translations = displayTranslations,
            activeSetlistId = activeSetlistId,
            onBackToLibrary = {
                activeSetlistId = null
                showSetlists = false
            },
            onCloseSetlist = { activeSetlistId = null },
            onOpenSetlist = { activeSetlistId = it },
            onOpenMember = { memberId ->
                // 从曲目单点一首是普通打开：保留上次读到的页，不沿用上一步的跨曲落点。
                openSetlistMember(memberId)
            },
            onSetlistsChange = storeSetlists,
            homeScrollState = setlistHomeScrollState,
            detailScrollState = setlistDetailScrollState,
        )
    } else if (selected == null) {
        Box(
            modifier = if (pendingScanPhotos != null) Modifier.clearAndSetSemantics {} else Modifier,
        ) {
        LibraryHome(
            entries = displayEntries,
            originalEntries = originalEntries,
            library = library,
            originalLibrary = originalLibrary,
            translationMode = translationMode,
            translations = displayTranslations,
            showTabRhythm = showTabRhythm,
            queue = recognitionQueue,
            onOpenQueue = { showQueue = true },
            filter = libraryFilter,
            onFilterChange = { libraryFilter = it },
            query = libraryQuery,
            onQueryChange = { libraryQuery = it },
            sort = librarySort,
            onSortChange = { chosen ->
                librarySort = chosen
                annotationSettings.saveLibrarySort(chosen.wire)
            },
            recentlyOpened = recentlyOpened,
            metadataOverrides = metadataOverrides,
            setlists = setlists,
            onSetlistsChange = storeSetlists,
            onSaveScoreInfo = { id, title, composer ->
                val base = allEntries.firstOrNull { it.id == id }
                if (base != null && base.source == LibrarySource.USER) {
                    val override = scoreMetadataOverrideFor(base, title, composer)
                    val next = metadataOverrides.toMutableMap()
                    if (override == null) next.remove(id) else next[id] = override
                    metadataOverrides = next
                    annotationSettings.saveScoreMetadataOverrides(
                        encodeScoreMetadataOverrides(next),
                    )
                    libraryExportFailed = false
                    libraryExportMessage = if (override == null) {
                        "已恢复原曲名和作曲家"
                    } else {
                        "已更新《${applyScoreMetadataOverride(base, override).title}》的乐谱信息"
                    }
                }
            },
            onResetScoreInfo = { id ->
                if (metadataOverrides.containsKey(id)) {
                    val next = metadataOverrides - id
                    metadataOverrides = next
                    annotationSettings.saveScoreMetadataOverrides(
                        encodeScoreMetadataOverrides(next),
                    )
                    libraryExportFailed = false
                    libraryExportMessage = "已恢复原曲名和作曲家"
                }
            },
            onRenameOriginal = { original, newName ->
                libraryError = null
                libraryExportFailed = false
                libraryExportMessage = null
                scope.launch {
                    val renamed = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.rename(original.id, newName) }.getOrNull()
                    }
                    if (renamed == null) {
                        libraryExportFailed = true
                        libraryExportMessage = "原谱改名失败，请重试。"
                    } else {
                        originalEntries = withContext(Dispatchers.Default) {
                            runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                        }
                        libraryExportMessage = "已重命名为「${originalCardTitle(renamed)}」"
                    }
                }
            },
            view = libraryView,
            onViewChange = { chosen ->
                libraryView = chosen
                annotationSettings.saveLibraryView(chosen.wire)
            },
            importing = importing,
            error = libraryError,
            importFailure = libraryImportFailure,
            onDismissImportFailure = { libraryImportFailure = null },
            exportMessage = libraryExportMessage,
            exportFailed = libraryExportFailed,
            onOpen = { entry ->
                pendingReaderRunLanding = null
                selectedId = entry.id
            },
            onOpenOriginal = { original -> selectedOriginal = original },
            onImport = {
                libraryError = null
                libraryImportFailure = null
                pickScoreFile { bytes ->
                    // 取消选择（bytes == null）什么都不做。
                    if (bytes == null) return@pickScoreFile
                    scope.launch {
                        importing = true
                        try {
                            val imported = withContext(Dispatchers.Default) { library.importScore(bytes) }
                            userEntries = withContext(Dispatchers.Default) { library.entries() }
                            pendingReaderRunLanding = null
                            selectedId = imported.id
                        } catch (t: Throwable) {
                            libraryImportFailure = libraryImportFailureFor(t)
                        } finally {
                            importing = false
                        }
                    }
                }
            },
            onImportOriginal = {
                libraryError = null
                pickRecognitionSource(RecognitionSource.FILE) { result ->
                    when (result) {
                        is RecognitionPickResult.Picked -> {
                            val file = result.file
                            scope.launch {
                                try {
                                    withContext(Dispatchers.Default) {
                                        originalLibrary.import(file.name, file.bytes)
                                    }
                                    originalEntries = withContext(Dispatchers.Default) {
                                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                                    }
                                } catch (t: Throwable) {
                                    libraryError = "导入原乐谱失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
                                }
                            }
                        }
                        RecognitionPickResult.Cancelled -> Unit
                        is RecognitionPickResult.Unavailable ->
                            libraryError = "导入原乐谱不可用：${result.message}"
                        is RecognitionPickResult.Failed ->
                            libraryError = "导入原乐谱失败：${result.message}"
                    }
                }
            },
            onScanOriginal = { source ->
                libraryError = null
                libraryExportFailed = false
                libraryExportMessage = null
                scanReviewNotice = null
                if (source == RecognitionSource.PHOTO_LIBRARY) {
                    pickRecognitionPhotos { result ->
                        when (result) {
                            is RecognitionPhotosPickResult.Picked -> {
                                // R84：相册的每一批（含只选一张）都先到确认页；单张也要能转向。
                                pendingScanPhotos = result.files.map { ScanPageDraft(it.bytes) }
                                lastRemovedScanPage = null
                            }
                            RecognitionPhotosPickResult.Cancelled -> Unit
                            is RecognitionPhotosPickResult.Unavailable -> {
                                libraryExportFailed = true
                                libraryExportMessage = "扫描不可用：${result.message}"
                            }
                            is RecognitionPhotosPickResult.Failed -> {
                                libraryExportFailed = true
                                libraryExportMessage = "扫描失败：${result.message}"
                            }
                        }
                    }
                } else {
                    pickRecognitionSource(source) { result ->
                        when (result) {
                            is RecognitionPickResult.Picked -> {
                                // 相机一次一张，也先给确认页，让拍好的这一张能转向后再保存。
                                pendingScanPhotos = listOf(ScanPageDraft(result.file.bytes))
                                lastRemovedScanPage = null
                            }
                            RecognitionPickResult.Cancelled -> Unit
                            is RecognitionPickResult.Unavailable -> {
                                libraryExportFailed = true
                                libraryExportMessage = if (source == RecognitionSource.CAMERA) {
                                    "扫描不可用：没有可用的相机。请改用「从相册选照片」。"
                                } else {
                                    "扫描不可用：${result.message}"
                                }
                            }
                            is RecognitionPickResult.Failed -> {
                                libraryExportFailed = true
                                libraryExportMessage = "扫描失败：${result.message}"
                            }
                        }
                    }
                }
            },
            onDelete = { entry ->
                libraryError = null
                scope.launch {
                    // P2-3 / R59：删除指法谱时一并清掉它的批注、SourceLink，以及按谱保存的
                    // 改名、书签、阅读进度、半页分隔与最近打开；否则同 score_id 重新导入
                    // 会让旧批注和旧阅读痕迹复活、原谱仍显示“已识别”。
                    withContext(Dispatchers.Default) {
                        deleteScoreAndDependents(
                            scoreId = entry.id,
                            library = library,
                            originalLibrary = originalLibrary,
                            annotationStore = backupAnnotationStore,
                            settings = annotationSettings,
                        )
                    }
                    // 曲库当前的内存快照也要同步丢掉已删曲目的显示信息与最近顺序。
                    metadataOverrides = decodeScoreMetadataOverrides(
                        annotationSettings.loadScoreMetadataOverrides(),
                    )
                    recentlyOpened = decodeRecentlyOpened(annotationSettings.loadRecentlyOpened())
                    // R35：曲谱删掉后，只属于它的伴奏与翻页点也要清掉；否则同内容
                    // 的谱再次导入或恢复备份时，会复活一段已看不到出处的旧音频。
                    val audioTable =
                        decodeScoreAudioTracks(annotationSettings.loadScoreAudioTracks()).toMutableMap()
                    if (audioTable.remove(entry.id) != null) {
                        annotationSettings.saveScoreAudioTracks(encodeScoreAudioTracks(audioTable))
                    }
                    deleteScoreAudioTrackFile(entry.id)
                    // R49：删谱也清掉它保存过的指法修改，避免同 id 的内容再导入时复活旧指法。
                    annotationSettings.saveFingeringEditLog(entry.id, null)
                    val nextUserEntries = withContext(Dispatchers.Default) { library.entries() }
                    userEntries = nextUserEntries
                    val nextOriginals = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                    originalEntries = nextOriginals
                    val remainingIds = (bundledEntries + nextUserEntries).map { it.id }.toSet() +
                        nextOriginals.map { setlistOriginalMemberId(it.id) }
                    val nextSetlists = pruneSetlistScores(setlists, remainingIds)
                    if (nextSetlists != setlists) {
                        setlists = nextSetlists
                        annotationSettings.saveSetlists(encodeSetlists(nextSetlists))
                    }
                }
            },
            onDeleteOriginal = { original ->
                libraryError = null
                scope.launch {
                    deleteOriginalAndRecognitionProgress(original.id)
                    val nextOriginals = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                    originalEntries = nextOriginals
                    originalPages = originalPages - original.id
                    // R60：原谱删除后，旧页号与「最近打开」都要清掉；同一内容再导入
                    // 时从第 1 页开始，也不能被旧的最近顺序当成打开过的条目。
                    purgeDeletedOriginalTraces(original.id, annotationSettings, originalInkStore)
                    recentlyOpened = decodeRecentlyOpened(annotationSettings.loadRecentlyOpened())
                    val remainingIds = displayEntries.map { it.id }.toSet() +
                        nextOriginals.map { setlistOriginalMemberId(it.id) }
                    val nextSetlists = pruneSetlistScores(setlists, remainingIds)
                    if (nextSetlists != setlists) {
                        setlists = nextSetlists
                        annotationSettings.saveSetlists(encodeSetlists(nextSetlists))
                    }
                }
            },
            onExport = { entry ->
                libraryError = null
                libraryExportFailed = false
                libraryExportMessage = null
                scope.launch {
                    val bytes = withContext(Dispatchers.Default) { library.readBytes(entry) }
                    if (bytes == null) {
                        libraryExportFailed = true
                        libraryExportMessage = "导出失败：找不到曲谱资源"
                        return@launch
                    }
                    // R55：单曲导出不只交回导入时的原字节 —— 带上用户保存的曲名/作曲家
                    // 与指法修改，导出的文件才和 App 里正在用的这份谱一致。
                    val metadataOverride = metadataOverrides[entry.id]
                    val fingeringLog = decodeFingeringEditLog(annotationSettings.loadFingeringEditLog(entry.id))
                    val exportBytes = runCatching {
                        withContext(Dispatchers.Default) {
                            musicXmlBytesForExport(entry, bytes, metadataOverride, fingeringLog)
                        }
                    }.getOrNull()
                    if (exportBytes == null) {
                        libraryExportFailed = true
                        libraryExportMessage = "导出失败：无法生成包含当前修改的乐谱文件，请重试。"
                        return@launch
                    }
                    val name = musicXmlExportFileName(
                        title = entry.title,
                        sourceName = null,
                        fallbackId = entry.id,
                    )
                    exportMusicXmlFile(name, exportBytes) { outcome ->
                        libraryExportFailed = false
                        when (outcome.result) {
                            ScoreExportResult.SAVED -> {
                                libraryExportMessage = exportedFileSavedMessage(outcome, name)
                            }
                            ScoreExportResult.CANCELLED -> {
                                libraryExportMessage = null
                            }
                            ScoreExportResult.FAILED -> {
                                libraryExportFailed = true
                                libraryExportMessage = "导出失败，请重试。"
                            }
                        }
                    }
                }
            },
            onExportOriginal = { original ->
                libraryError = null
                libraryExportFailed = false
                libraryExportMessage = null
                scope.launch {
                    val bytes = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.readBytes(original.id) }.getOrNull()
                    }
                    if (bytes == null) {
                        libraryExportFailed = true
                        libraryExportMessage = "导出失败：找不到原乐谱文件"
                        return@launch
                    }
                    exportMusicXmlFile(original.name, bytes) { outcome ->
                        libraryExportFailed = false
                        when (outcome.result) {
                            ScoreExportResult.SAVED ->
                                libraryExportMessage = exportedFileSavedMessage(outcome, original.name)
                            ScoreExportResult.CANCELLED -> libraryExportMessage = null
                            ScoreExportResult.FAILED -> {
                                libraryExportFailed = true
                                libraryExportMessage = "导出失败，请重试。"
                            }
                        }
                    }
                }
            },
            onRecognizeOriginal = { original ->
                libraryError = null
                scope.launch {
                    val bytes = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.readBytes(original.id) }.getOrNull()
                    }
                    if (bytes == null) {
                        libraryError = "识别失败：找不到原乐谱文件"
                    } else {
                        val file = PickedRecognitionFile(original.name, bytes)
                        lastOmrFile = file
                        selectedOriginal = null
                        // R130：已保存过校对稿的原谱，从长按「识别」回来也一样先读回
                        // 那一页（以及整本的链接），不再无条件重跑 OMR 盖掉修改。
                        openProofreadingPage(
                            file = file,
                            pageIndex = 0,
                            pageCount = original.pageCount,
                            sourceOriginalId = original.id,
                            stopAtQualityGate = true,
                        )
                    }
                }
            },
            onTuner = openTuner,
            onMetronome = { openMetronome(null) },
            metronomeRunning = metronomeActive,
            onRecognitionImport = {
                libraryError = null
                importError = null
                importChooser = true
            },
            onSettings = { showSettings = true },
            onSetlists = {
                activeSetlistId = null
                showSetlists = true
            },
            scrollState = libraryScrollState,
        )
        }
    } else {
        ReaderScreen(
            entry = selected,
            displayTitle = libraryCardTitle(
                selected,
                translationMode,
                displayTranslations[selected.id],
            ),
            library = library,
            fingeringWarmQueue = fingeringWarmQueue,
            settings = annotationSettings,
            autoplay = autoplay,
            initialPerformance = initialPerformance,
            initialPerformanceLocked = initialPerformanceLocked,
            initialAnnotation = initialAnnotation,
            initialAnnotationDemo = initialAnnotationDemo,
            initialZoom = initialZoom,
            initialEdit = initialEdit,
            initialEditDemo = initialEditDemo,
            initialPractice = initialPractice,
            initialPage = initialPage,
            requestedStartPage = pendingReaderPageLink
                ?.takeIf { it.scoreId == selected.id }
                ?.page,
            onStartPageRequestApplied = { pendingReaderPageLink = null },
            runLanding = pendingReaderRunLanding?.takeIf { it.memberId == selected.id }?.landing,
            autoContinuePlayback = pendingReaderRunLanding
                ?.takeIf { it.memberId == selected.id }
                ?.continuePlayback == true,
            initialPlaybackRate = pendingReaderRunLanding
                ?.takeIf { it.memberId == selected.id }
                ?.playbackRate,
            setlistRun = selectedSetlistRun,
            annotationLevel = annotationLevel,
            onChangeAnnotationLevel = changeAnnotationLevel,
            showTabRhythm = showTabRhythm,
            keepAwakeEnabled = keepAwakeEnabled,
            defaultSpeed = defaultSpeed,
            defaultLoopMode = defaultLoopMode,
            practiceStrictness = practiceStrictness,
            onSelectPracticeStrictness = changePracticeStrictness,
            onOpenTuner = { tuning -> openTunerWith(tuning) },
            onOpenMetronome = { start ->
                openMetronome(
                    MetronomeScoreContext(
                        scoreId = selected.id,
                        title = libraryCardTitle(
                            selected,
                            translationMode,
                            displayTranslations[selected.id],
                        ),
                        opening = start ?: MetronomeScoreStart(),
                    ),
                )
            },
            metronomeRunning = metronomeActive,
            linkedOriginal = originalEntries.firstOrNull { selected.id in it.linkedScoreIds },
            onOpenOriginal = { original ->
                original.pageOfScore(selected.id)?.let { page ->
                    originalPages = originalPages + (original.id to page)
                }
                selectedOriginal = original
            },
            queue = recognitionQueue,
            onOpenQueue = { showQueue = true },
            modalOverlayOpen = readerBlockingOverlayVisible(
                recognitionQueueVisible = showQueue,
                originalVisible = activeOriginal != null,
                tunerVisible = tunerOpen,
                metronomeVisible = metronomeOpen,
            ),
            onScoreSaved = {
                scope.launch {
                    userEntries = withContext(Dispatchers.Default) { library.entries() }
                }
            },
            onBack = {
                pendingReaderRunLanding = null
                selectedId = null
            },
            onTurnToSetlistMember = { memberId, landing ->
                openSetlistMember(memberId, landing)
            },
            onContinuePlaybackToMember = { memberId, rate ->
                openSetlistMember(
                    memberId = memberId,
                    landing = ReaderRunLanding.FIRST,
                    continuePlayback = true,
                    playbackRate = rate,
                )
            },
        )
    }

    // 调音器/节拍器浮层盖在当前页面上：看谱/演奏时不占页，也不打断节拍器。
    if (tunerOpen) {
        TunerPanel(
            demoCents = initialTunerDemoCents,
            initialPreferences = tunerPreferences,
            scoreTuning = tunerScoreTuning,
            onPreferencesChange = { next ->
                tunerPreferences = next
                annotationSettings.saveTunerPreferences(encodeTunerPreferences(next))
            },
            onClose = {
                tunerOpen = false
                tunerScoreTuning = null
            },
        )
    }
    if (metronomeOpen) {
        MetronomePanel(
            spec = metronomeSpec,
            running = metronomeRunning,
            active = metronomeActive,
            beat = metronomeBeat,
            error = metronomeError,
            onSpecChange = {
                metronomeSpec = it
                annotationSettings.saveMetronomeSpec(encodeMetronomeSpec(it))
                // R95：打开过这首谱就更新它自己的记录；别的曲的条目原样保留。
                metronomeOwner?.let { owner ->
                    val table = decodeMetronomeScoreSettings(
                        annotationSettings.loadMetronomeScoreSettings(),
                    ).toMutableMap()
                    if (table[owner.scoreId] != it) {
                        table[owner.scoreId] = it
                        annotationSettings.saveMetronomeScoreSettings(
                            encodeMetronomeScoreSettings(table),
                        )
                    }
                }
            },
            onStart = { metronomeRunning = true },
            onStop = { metronomeRunning = false },
            onClose = { metronomeOpen = false },
            scoreContext = metronomeOwner,
        )
    }

    // R83/R84：相册多张、单张与相机照片进入保存前的页序确认。全屏盖在曲库上，
    // 底下的按钮不可误触；确认后走同一个 archiveScannedPhotos（按顺序转向、裁边、写 PDF）。
    if (pendingScanPhotos != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PAPER)
                // 不能用一个覆盖全屏 clickable 吞点击：它会把整页标题、说明和缩略图
                // 合并成一个读屏按钮。空手势只挡穿透，不合并子项语义。
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            ScanPagesReviewScreen(
                pages = pendingScanPhotos.orEmpty(),
                onMove = { from, to ->
                    pendingScanPhotos = pendingScanPhotos?.let { moveScanPage(it, from, to) }
                    scanReviewNotice = null
                },
                onRotate = { index, clockwiseSteps ->
                    pendingScanPhotos = pendingScanPhotos?.let { rotateScanPage(it, index, clockwiseSteps) }
                    scanReviewNotice = null
                },
                onRemove = { index ->
                    val current = pendingScanPhotos
                    if (current != null && index in current.indices) {
                        lastRemovedScanPage = RemovedScanPage(index, current[index])
                        pendingScanPhotos = removeScanPage(current, index)
                        scanReviewNotice = null
                    }
                },
                canUndoRemove = lastRemovedScanPage != null,
                onUndoRemove = {
                    val current = pendingScanPhotos
                    val removed = lastRemovedScanPage
                    if (current != null && removed != null) {
                        pendingScanPhotos = restoreScanPage(current, removed)
                        lastRemovedScanPage = null
                        scanReviewNotice = null
                    }
                },
                onAddPages = addScanPhotosFromLibrary,
                addingPages = scanAddPickerOpen,
                notice = scanReviewNotice,
                onConfirm = {
                    val photos = pendingScanPhotos
                    if (photos != null && photos.isNotEmpty()) {
                        pendingScanPhotos = null
                        lastRemovedScanPage = null
                        scanReviewNotice = null
                        scanAddPickerOpen = false
                        archiveScannedPhotos(photos)
                    }
                },
                onCancel = {
                    pendingScanPhotos = null
                    lastRemovedScanPage = null
                    scanReviewNotice = null
                    scanAddPickerOpen = false
                },
            )
        }
    }

    // P1-4：原乐谱与识别队列作为浮层盖在当前的曲库/看谱页上，不卸载 ReaderScreen。
    // 这样从看谱页去看原乐谱/队列再返回，页码、缩放、对开、演奏/批注/编辑等状态都还在。
    if (showQueue) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PAPER)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            RecognitionQueueScreen(
                queue = recognitionQueue,
                onOpenJob = { job ->
                    val queued = job.result
                    if (queued != null) {
                        lastOmrFile = job.file
                        val fileName = job.file.name
                        val pageIndex = job.pageIndex
                        val pageCount = job.pageCount
                        val savedScoreId = job.scoreId
                        omrState = OmrUiState.Running(
                            fileName, pageIndex, pageCount, "正在载入校对页…",
                            sourceOriginalId = job.originalId,
                        )
                        showQueue = false
                        // P0：队列只存轻量结果；打开校对时重新解码这一页，避免多页 PDF 常驻整页图。
                        val openJob = scope.launch {
                            try {
                                val (decoded, cachedPage, openableId) = withContext(Dispatchers.Default) {
                                    val decodedPage =
                                        decodeRecognitionPage(job.file.bytes, job.file.name, pageIndex)
                                    // R118：再次校对必须从上次保存的 rqp- 页缓存继续改，
                                    // 不能拿队列里识别当时那份旧结果把已保存的修改覆盖掉。
                                    val cached = job.originalId?.let {
                                        library.readRecognitionPage(it, pageIndex)
                                    }
                                    val bookId = job.originalId?.let { originalId ->
                                        originalLibrary.entry(originalId)?.linkedScoreForPage(pageIndex)
                                    }
                                    val openable = bookId?.takeIf { library.contains(it) }
                                        ?: savedScoreId?.takeIf { library.contains(it) }
                                    Triple(decodedPage, cached, openable)
                                }
                                if (!isActive) return@launch
                                val current = omrState
                                if (current is OmrUiState.Running &&
                                    current.fileName == fileName && current.pageIndex == pageIndex &&
                                    current.sourceOriginalId == job.originalId
                                ) {
                                    val baseModel = queued.withDecoded(decoded)
                                    val loadedModel = cachedPage?.let { baseModel.withScore(it) } ?: baseModel
                                    omrState = OmrUiState.Ready(
                                        fileName = fileName,
                                        pageIndex = pageIndex,
                                        pageCount = pageCount,
                                        model = loadedModel,
                                        savedScoreId = openableId,
                                        sourceOriginalId = job.originalId,
                                        savedToPageCache = cachedPage != null,
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                if (!isActive) return@launch
                                val current = omrState
                                if (current is OmrUiState.Running &&
                                    current.fileName == fileName && current.pageIndex == pageIndex &&
                                    current.sourceOriginalId == job.originalId
                                ) {
                                    omrState = OmrUiState.Failed(
                                        fileName, pageIndex, pageCount,
                                        "载入校对页失败：${t.message ?: t::class.simpleName ?: "未知错误"}",
                                        sourceOriginalId = job.originalId,
                                    )
                                }
                            }
                        }
                        omrJob = openJob
                    }
                },
                onOpenSaved = { id ->
                    selectedOriginal = null
                    pendingReaderRunLanding = null
                    selectedId = id
                    showQueue = false
                },
                onCancel = { id -> cancelQueueJob(id) },
                onRetry = { id -> retryQueueJob(id) },
                onRemove = { id -> recognitionQueue = recognitionQueue.remove(id) },
                onClearFinished = { recognitionQueue = recognitionQueue.clearFinished() },
                onAddFile = { chooseQueueFile(allPages = false) },
                onBack = { showQueue = false },
            )
        }
    }

    if (activeOriginal != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PAPER)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            val original = activeOriginal
            val bytes = originalBytes
            // R67：原谱书签与指法谱书签共用同一张存储表，用 original:<id> 分开。
            // 查看器每次打开从偏好取一次；本机切换书签立即写回并更新这份快照。
            var originalBookmarkText by remember(original.id) {
                mutableStateOf(annotationSettings.loadReaderBookmarks())
            }
            val originalBookmarkKey = remember(original.id) {
                originalReaderBookmarkKey(original.id)
            }
            val originalBookmarkedPages = readerBookmarksFor(
                decodeReaderBookmarks(originalBookmarkText),
                originalBookmarkKey,
                original.pageCount,
            )
            if (bytes == null) {
                Box(
                    modifier = Modifier.fillMaxSize().background(PAPER),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BasicText(
                            text = originalLoadError?.let { "原乐谱读取失败：$it" } ?: "正在读取原乐谱…",
                            style = TextStyle(
                                fontSize = 16.sp,
                                color = if (originalLoadError != null) ERROR else MUTED,
                            ),
                        )
                        BasicText(
                            text = "‹ 返回乐谱",
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(DISABLED_BG)
                                .clickable { selectedOriginal = null }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            style = TextStyle(fontSize = 14.sp, color = ACCENT),
                        )
                    }
                }
            } else if (organizingOriginal) {
                val organizerSourceCount = if (originalOrganizerBytes != null) {
                    originalOrganizerSourceCount.coerceAtLeast(original.pageCount)
                } else {
                    original.pageCount
                }
                OriginalPageOrganizerScreen(
                    entry = original,
                    bytes = originalOrganizerBytes ?: bytes,
                    sourcePageCount = organizerSourceCount,
                    busy = originalEditBusy,
                    addingPages = originalAddingPages || originalAddPickerOpen,
                    onAddPages = addOriginalPhotosFromLibrary,
                    error = originalEditError,
                    onCancel = {
                        if (!originalEditBusy && !originalAddingPages && !originalAddPickerOpen) {
                            originalEditError = null
                            organizingOriginal = false
                            originalOrganizerBytes = null
                            originalOrganizerSourceCount = 0
                        }
                    },
                    onSave = { arrangedPages ->
                        if (!originalEditBusy && !originalAddingPages && !originalAddPickerOpen) {
                            originalEditBusy = true
                            originalEditError = null
                            scope.launch {
                                val rewritten = withContext(Dispatchers.Default) {
                                    runCatching {
                                        rewriteOriginalPdfPages(
                                            originalOrganizerBytes ?: bytes,
                                            arrangedPages,
                                        )
                                    }.getOrNull()
                                }
                                if (rewritten == null) {
                                    originalEditError = "没能改写这份 PDF。它可能已加密或已损坏，原文件没有改动。"
                                    originalEditBusy = false
                                    return@launch
                                }
                                val outcome = withContext(Dispatchers.Default) {
                                    runCatching {
                                        originalLibrary.rewritePages(
                                            original.id,
                                            rewritten,
                                            arrangedPages,
                                            organizerSourceCount,
                                        )
                                    }.getOrElse {
                                        OriginalPageRewriteResult.Failed("保存失败，原文件没有改动。")
                                    }
                                }
                                when (outcome) {
                                    is OriginalPageRewriteResult.Saved -> {
                                        val oldId = original.id
                                        val next = outcome.entry
                                        val oldBookId = reusableLinkedBookScoreId(
                                            original.linkedScoreIds.toList(),
                                            library::contains,
                                        )
                                        // R135：旧识别队列任务还拿着旧原谱 id 和旧页号。
                                        // 原谱已换 id，继续保留这些行只会在校对/重试时找到
                                        // 不存在的原谱；已保存的页稿由下面的迁移接管。
                                        val hadOldQueueRows = recognitionQueue.jobs.any {
                                            it.originalId == oldId
                                        }
                                        recognitionQueue = recognitionQueue.withoutOriginal(oldId)
                                        // R88：原谱批注跟着「同一张页面」换页号/转向；旧 id 的
                                        // 批注文件写成功新 id 后才清掉，不让半截迁移覆盖。
                                        val inkMigrated = withContext(Dispatchers.Default) {
                                            runCatching {
                                                migrateOriginalInkAfterPageEdit(
                                                    originalInkStore,
                                                    oldId,
                                                    next.id,
                                                    arrangedPages,
                                                )
                                            }.getOrDefault(false)
                                        }
                                        val recognitionMigration = withContext(Dispatchers.Default) {
                                            runCatching {
                                                migrateRecognitionAfterOriginalPageEdit(
                                                    library = library,
                                                    oldOriginalId = oldId,
                                                    newOriginalId = next.id,
                                                    oldPageCount = original.pageCount,
                                                    newPageCount = next.pageCount,
                                                    pages = arrangedPages,
                                                    existingBookScoreId = oldBookId,
                                                    title = oldBookId?.let { bookId ->
                                                        library.readScore(bookId)?.meta?.title
                                                    },
                                                    readerAnnotation = annotationLevel,
                                                    readerEditOps = oldBookId?.let { bookId ->
                                                        decodeFingeringEditLog(
                                                            annotationSettings.loadFingeringEditLog(bookId),
                                                        )
                                                    }.orEmpty(),
                                                )
                                            }.getOrNull()
                                        }
                                        val oldCurrent = (
                                            originalPages[oldId]
                                                ?: annotationSettings.loadOriginalPage(oldId)
                                            ).coerceIn(0, (original.pageCount - 1).coerceAtLeast(0))
                                        val newCurrent = originalPageAfterEdit(
                                            original.pageCount,
                                            arrangedPages,
                                            oldCurrent,
                                        )
                                        // R136：整本仍用同一个 score_id，但重合成后的页与音符
                                        // 编号变了。书签、续读页、滚动、半页分隔和 GSF1 都按
                                        // 旧整本的值记着，必须趁旧谱读出来时对照新谱一起搬走。
                                        val linkedReaderMigration = recognitionMigration
                                            ?.readerPageMap
                                            ?.let { pageMap ->
                                                recognitionMigration.bookScoreId?.let { bookId ->
                                                    runCatching {
                                                        val report = migrateLinkedBookReaderStateAfterPageEdit(
                                                            annotationSettings,
                                                            bookId,
                                                            pageMap,
                                                        )
                                                        // R137：如果这次是补页待办与新整本对照后的
                                                        // 迁移，写完才删待办，避免重复搬或漏搬。
                                                        library.deletePendingBookMigration(bookId)
                                                        report
                                                    }.getOrNull()
                                                }
                                            }
                                        // 书签、缩放、页内位置、最近打开和曲目单都以原谱 id 为键；
                                        // 内容改变后 id 也变了，这些状态跟着同一张页面迁移。
                                        val beforeBookmarks = decodeReaderBookmarks(annotationSettings.loadReaderBookmarks())
                                        val afterBookmarks = originalBookmarksAfterPageEdit(
                                            beforeBookmarks,
                                            oldId,
                                            next.id,
                                            arrangedPages,
                                        )
                                        if (afterBookmarks != beforeBookmarks) {
                                            annotationSettings.saveReaderBookmarks(encodeReaderBookmarks(afterBookmarks))
                                        }
                                        val beforeZoom = decodeOriginalZoomPreferences(
                                            annotationSettings.loadOriginalZoomPreferences(),
                                        )
                                        val afterZoom = originalZoomAfterPageEdit(beforeZoom, oldId, next.id)
                                        if (afterZoom != beforeZoom) {
                                            annotationSettings.saveOriginalZoomPreferences(
                                                encodeOriginalZoomPreferences(afterZoom),
                                            )
                                        }
                                        val beforeScroll = decodeOriginalScrollPreferences(
                                            annotationSettings.loadOriginalScrollPreferences(),
                                        )
                                        val afterScroll = originalScrollsAfterPageEdit(
                                            beforeScroll,
                                            oldId,
                                            next.id,
                                            arrangedPages,
                                        )
                                        if (afterScroll != beforeScroll) {
                                            annotationSettings.saveOriginalScrollPreferences(
                                                encodeOriginalScrollPreferences(afterScroll),
                                            )
                                        }
                                        val afterRecent = recentlyOpenedAfterOriginalPageEdit(
                                            recentlyOpened,
                                            oldId,
                                            next.id,
                                        )
                                        if (afterRecent != recentlyOpened) {
                                            recentlyOpened = afterRecent
                                            annotationSettings.saveRecentlyOpened(encodeRecentlyOpened(afterRecent))
                                        }
                                        val afterSetlists = setlistsAfterOriginalPageEdit(
                                            setlists,
                                            oldId,
                                            next.id,
                                        )
                                        if (afterSetlists != setlists) {
                                            setlists = afterSetlists
                                            annotationSettings.saveSetlists(encodeSetlists(afterSetlists))
                                        }
                                        annotationSettings.clearOriginalPage(oldId)
                                        annotationSettings.saveOriginalPage(next.id, newCurrent)
                                        originalPages = (originalPages - oldId) + (next.id to newCurrent)
                                        originalEntries = withContext(Dispatchers.Default) {
                                            runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                                        }
                                        if (recognitionMigration != null) {
                                            userEntries = withContext(Dispatchers.Default) {
                                                runCatching { library.entries() }.getOrDefault(userEntries)
                                            }
                                        }
                                        originalLoadError = null
                                        originalBytes = null
                                        originalEditBusy = false
                                        originalEditError = null
                                        organizingOriginal = false
                                        originalOrganizerBytes = null
                                        originalOrganizerSourceCount = 0
                                        val pageNotice = "页面已更新：现在共 ${next.pageCount} 页"
                                        val inkNotice = if (inkMigrated) "" else "；原谱批注未能迁移"
                                        val recognitionNotice = when {
                                            recognitionMigration == null -> "；已保存的校对稿未能迁移"
                                            recognitionMigration.bookRebuilt ->
                                                "；已保存的校对稿和整本指法谱已随页面更新"
                                            recognitionMigration.migratedPages > 0 ->
                                                "；已保留 ${recognitionMigration.migratedPages} 页校对稿"
                                            else -> ""
                                        }
                                        val queueNotice = if (hadOldQueueRows) "；旧识别队列任务已移除" else ""
                                        val readerNotice = linkedReaderMigration
                                            ?.takeIf { it.any || it.fingeringOpsNotMigrated }
                                            ?.let { report ->
                                                val labels = buildList {
                                                    if (report.bookmarks) add("书签")
                                                    if (report.position) add("阅读位置")
                                                    if (report.scrolls) add("滚动位置")
                                                    if (report.halfPageSplits) add("半页分隔")
                                                    if (report.fingeringOps) add("指法修改")
                                                }
                                                val migrated = if (labels.isEmpty()) "" else
                                                    "；${labels.joinToString("、")}已随页序更新"
                                                val notMigrated = if (report.fingeringOpsNotMigrated) {
                                                    "；指法修改未能随页序更新，旧记录仍保留"
                                                } else {
                                                    ""
                                                }
                                                migrated + notMigrated
                                            }
                                            .orEmpty()
                                        val deferredReaderNotice = when {
                                            recognitionMigration?.readerMigrationDeferred != true -> ""
                                            recognitionMigration.readerMigrationDeferralSaved ->
                                                "；书签、阅读位置、滚动位置、半页分隔和指法修改将在整本指法谱生成后随页序同步"
                                            else ->
                                                "；书签、阅读位置、滚动位置、半页分隔和指法修改未能等待整本更新"
                                        }
                                        originalEditNotice =
                                            pageNotice + inkNotice + recognitionNotice + readerNotice +
                                                deferredReaderNotice + queueNotice
                                        selectedOriginal = next
                                    }
                                    is OriginalPageRewriteResult.Unchanged -> {
                                        originalEditBusy = false
                                        originalEditError = null
                                        organizingOriginal = false
                                        originalOrganizerBytes = null
                                        originalOrganizerSourceCount = 0
                                        originalEditNotice = "页面没有变化"
                                    }
                                    is OriginalPageRewriteResult.Failed -> {
                                        originalEditError = outcome.message
                                        originalEditBusy = false
                                    }
                                }
                            }
                        }
                    },
                )
            } else {
                OriginalViewerScreen(
                    entry = original,
                    bytes = bytes,
                    inkStore = originalInkStore,
                    // 跨重启记页：本次会话先看内存，冷启动从偏好里取；越界由查看器按页数夹紧。
                    initialPage = originalInitialViewerPage(
                        originalPages,
                        annotationSettings,
                        original.id,
                        original.pageCount,
                    ),
                    initialZoom = originalZoomFor(
                        annotationSettings.loadOriginalZoomPreferences(),
                        original.id,
                    ),
                    initialScrolls = originalScrollsFor(
                        annotationSettings.loadOriginalScrollPreferences(),
                        original.id,
                    ),
                    onZoomChange = { zoom ->
                        annotationSettings.saveOriginalZoomPreferences(
                            putOriginalZoomPreference(
                                annotationSettings.loadOriginalZoomPreferences(),
                                original.id,
                                zoom,
                            ),
                        )
                    },
                    onScrollPositionChange = { page, x, y ->
                        // 删原谱后组合退出也会走 onDispose 的保存回调；此时条目已不在
                        // originalEntries 里，不能再把刚 purge 的滚动记录写回去。
                        if (originalEntries.any { it.id == original.id }) {
                            val before = annotationSettings.loadOriginalScrollPreferences()
                            val after = putOriginalScrollPreference(
                                before,
                                original.id,
                                page,
                                x,
                                y,
                            )
                            if (after != before) annotationSettings.saveOriginalScrollPreferences(after)
                        }
                    },
                    bookmarkedPages = originalBookmarkedPages,
                    onToggleBookmark = { page ->
                        val next = toggleReaderBookmark(
                            decodeReaderBookmarks(annotationSettings.loadReaderBookmarks()),
                            originalBookmarkKey,
                            page,
                            original.pageCount,
                        )
                        annotationSettings.saveReaderBookmarks(encodeReaderBookmarks(next))
                        originalBookmarkText = encodeReaderBookmarks(next)
                    },
                    linkedScoreTitles = displayEntries.associate { it.id to it.title },
                    onPageChange = { page ->
                        originalPages = rememberOriginalViewerPage(
                            originalPages,
                            annotationSettings,
                            original.id,
                            page,
                            original.pageCount,
                        )
                    },
                    onOpenScore = { scoreId, page ->
                        selectedOriginal = null
                        pendingReaderRunLanding = null
                        pendingReaderPageLink = PendingReaderPageLink(scoreId, page)
                        selectedId = scoreId
                    },
                    onRecognizeThisPage = { page ->
                        val file = PickedRecognitionFile(original.name, bytes)
                        lastOmrFile = file
                        selectedOriginal = null
                        // R130：顶栏「识别」是对原谱这一页的入口。有保存过校对稿就
                        // 回那一页读回保存稿；没保存过才进入识别前检查并做 OMR。
                        openProofreadingPage(
                            file = file,
                            pageIndex = page,
                            pageCount = original.pageCount,
                            sourceOriginalId = original.id,
                            stopAtQualityGate = true,
                        )
                    },
                    onOrganizePages = if (original.kind == "PDF") {
                        {
                            originalEditError = null
                            originalEditBusy = false
                            originalAddingPages = false
                            originalAddPickerOpen = false
                            originalOrganizerBytes = bytes
                            originalOrganizerSourceCount = original.pageCount
                            organizingOriginal = true
                        }
                    } else {
                        null
                    },
                    editNotice = originalEditNotice,
                    onBack = { selectedOriginal = null },
                    setlistRun = activeOriginalSetlistRun,
                    onTurnToSetlistMember = { memberId, landing ->
                        openSetlistMember(memberId, landing)
                    },
                    initialInk = annotationInkFromWire(annotationSettings.loadAnnotationInk()),
                    initialPenWidth = annotationPenWidthFromWire(
                        annotationSettings.loadAnnotationPenWidth(),
                    ),
                    onInkSelected = { annotationSettings.saveAnnotationInk(it.wire) },
                    onPenWidthSelected = { annotationSettings.saveAnnotationPenWidth(it.wire) },
                    onDelete = {
                        libraryError = null
                        scope.launch {
                            deleteOriginalAndRecognitionProgress(original.id)
                            val nextOriginals = withContext(Dispatchers.Default) {
                                runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                            }
                            originalEntries = nextOriginals
                            originalPages = originalPages - original.id
                            purgeDeletedOriginalTraces(original.id, annotationSettings, originalInkStore)
                            recentlyOpened = decodeRecentlyOpened(annotationSettings.loadRecentlyOpened())
                            selectedOriginal = null
                            val remainingIds = displayEntries.map { it.id }.toSet() +
                                nextOriginals.map { setlistOriginalMemberId(it.id) }
                            val nextSetlists = pruneSetlistScores(setlists, remainingIds)
                            if (nextSetlists != setlists) {
                                setlists = nextSetlists
                                annotationSettings.saveSetlists(encodeSetlists(nextSetlists))
                            }
                        }
                    },
                )
            }
        }
    }
    }
}

/** 识别导入（R4 产品化）：选来源 → 先看照片是否清楚 → 识别 → 逐音校对。 */
@Composable
private fun RecognitionImportScreen(
    error: String?,
    onChoose: (RecognitionSource) -> Unit,
    onQueueFile: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val ink = INK
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 24.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChromeIconButton(onClick = onBack, description = "返回", icon = AppIcon.BACK)
            BasicText(
                text = "识别导入",
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(bottom = 30.dp)) {
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = "选一张谱面照片或 PDF",
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = "下一步会先给你看这张照片是否清楚，确认后才开始识别。",
                    style = TextStyle(fontSize = 14.sp, color = MUTED),
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (source in RecognitionSource.entries) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(156.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(CARD)
                                .clickable { onChoose(source) }
                                .padding(18.dp),
                        ) {
                            BasicText(
                                text = source.label,
                                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = INK),
                            )
                            Spacer(Modifier.height(6.dp))
                            BasicText(text = source.hint, style = TextStyle(fontSize = 13.sp, color = MUTED))
                            Spacer(Modifier.weight(1f))
                            BasicText(
                                text = "选择 ›",
                                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ACCENT),
                            )
                        }
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    BasicText(
                        text = error,
                        style = TextStyle(fontSize = 13.sp, color = ERROR),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CARD)
                        .padding(18.dp),
                ) {
                    BasicText(
                        text = "多页 PDF",
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = "整本谱子可以按页识别，结果自动保存进曲库。",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                    Spacer(Modifier.height(10.dp))
                    BasicText(
                        text = "按页识别整本 PDF…",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ACCENT)
                            .clickable { onQueueFile(true) }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ON_ACCENT),
                    )
                }
                Spacer(Modifier.height(14.dp))
                BasicText(
                    text = "识别只读五线谱；六线谱（指法）由算法自动生成。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
        }
    }
}

/**
 * T-0508：实时校准侧栏。进行中显示当前小节与逐音计数；结束后显示练习报告
 * （正确率、逐小节色块、规则式建议）。只读 [PracticeUiState]，不碰采集/校准内部。
 */
@Composable
private fun PracticeSidePanel(
    state: PracticeUiState?,
    onStrictness: (Strictness) -> Unit,
    onStart: () -> Unit,
    onFinish: () -> Unit,
    onIgnoreLastError: () -> Unit,
    transcriptionBusy: Boolean,
    transcriptionMessage: String?,
    transcriptionIsError: Boolean,
    onExportTranscription: () -> Unit,
    onClose: () -> Unit,
) {
    val status = state?.status ?: CaptureStatus.IDLE
    val running = status == CaptureStatus.RUNNING || status == CaptureStatus.STARTING
    val live = state?.live
    val report = state?.report
    val digest = state?.digest
    val statusText = when (status) {
        CaptureStatus.IDLE -> if (report != null) "已完成" else "未开始"
        CaptureStatus.STARTING -> "正在打开麦克风…"
        CaptureStatus.RUNNING -> "正在听你弹"
        CaptureStatus.ERROR -> "没有听到声音"
    }
    val statusColor = when (status) {
        CaptureStatus.RUNNING -> SUCCESS
        CaptureStatus.ERROR -> ERROR
        else -> MUTED
    }

    Column(
        modifier = Modifier
            .width(340.dp)
            .fillMaxHeight()
            .background(CARD)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "实时校准",
                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = INK),
            )
            Spacer(Modifier.weight(1f))
            BasicText(
                text = "收起",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = TextStyle(fontSize = 13.sp, color = ACCENT),
            )
        }
        BasicText(
            text = "边弹边听，谱面会跟着你的演奏走。错音只做标记，不会打断。",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = statusText,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = statusColor),
            )
        }
        val message = state?.message
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = message,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = if (status == CaptureStatus.ERROR) ERROR else ACCENT,
                ),
            )
        }
        val rangeNotes = state?.noteCount ?: 0
        if (rangeNotes > 0) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "这一遍：从第 ${state?.startPageNumber ?: 1} 页起到曲末，${rangeNotes} 个音",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }

        Spacer(Modifier.height(10.dp))
        PracticeStrictnessChooser(
            selected = state?.strictness ?: Strictness.STANDARD,
            enabled = !running,
            onSelect = onStrictness,
        )

        Spacer(Modifier.height(12.dp))
        if (report != null && digest != null) {
            PracticeReportView(report, digest, state.reportStrictness)
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "把这次演奏记成新乐谱",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "根据刚才的演奏生成一份草稿并放进曲库。只适合单声部旋律，" +
                    "保存前请核对音高和节奏。",
                style = TextStyle(fontSize = 11.sp, color = MUTED, lineHeight = 16.sp),
            )
            Spacer(Modifier.height(6.dp))
            PanelButton(
                label = if (transcriptionBusy) "正在保存…" else "保存为新乐谱",
                enabled = !transcriptionBusy,
                onClick = onExportTranscription,
            )
            transcriptionMessage?.let { message ->
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = message,
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = if (transcriptionIsError) ERROR else ACCENT,
                        lineHeight = 16.sp,
                    ),
                )
            }
        } else if (live != null && live.active) {
            PracticeLiveView(live)
            // T-0602：忽略误报率的真实用户动作入口（契约 ignored_error_note_ids）。
            if (live.problems.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                PanelButton(label = "这一处不算错", enabled = true, onClick = onIgnoreLastError)
            }
        } else {
            BasicText(
                text = "准备好后点「开始校准」，从这一页起对着麦克风按谱面顺序弹奏。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (running) {
                PanelButton(label = "结束并查看报告", enabled = true, onClick = onFinish)
            } else {
                val canStart = state?.canStart ?: false
                PanelButton(
                    label = if (report != null) "再练一次" else if (status == CaptureStatus.ERROR) "重试" else "开始校准",
                    enabled = canStart,
                    onClick = onStart,
                )
            }
        }
    }
}

/**
 * R46：实时校准的「判定严格度」。旧侧栏把三档做成一排小胶囊，只靠底色区分，
 * 也没有说明严格/标准/宽松到底差多少。现在先给一张写明当前档和下一遍语义的
 * 摘要卡；点开才一次列全三档、每档的偏差范围与适用场景，当前项带「已选」和
 * `selected`，点一项才改并收起。只在开始前可改，避免同一遍报告混用两套容差。
 */
@Composable
private fun PracticeStrictnessChooser(
    selected: Strictness,
    enabled: Boolean,
    onSelect: (Strictness) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) expanded = false
    }
    Column {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CONTROL_BG)
                .clickable(enabled = enabled, role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "判定严格度",
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = "${practiceStrictnessLabel(selected)} ›",
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ACCENT),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(3.dp))
            BasicText(
                text = if (enabled) {
                    "只影响下一遍，不会重算已有成绩。点开比较三档。"
                } else {
                    "正在按这一档判定；结束后可以改下一遍。"
                },
                style = TextStyle(fontSize = 11.sp, color = MUTED, lineHeight = 15.sp),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(4.dp))
            for (option in PRACTICE_STRICTNESS_OPTIONS) {
                val isSelected = option.value == selected
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) SELECTED_BG else CONTROL_BG)
                        .semantics { this.selected = isSelected }
                        .clickable(role = Role.Button) {
                            onSelect(option.value)
                            expanded = false
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            text = option.label,
                            style = TextStyle(
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = INK,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            BasicText(
                                text = "已选",
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(ACCENT)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ON_ACCENT,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = option.detail,
                        style = TextStyle(fontSize = 11.sp, color = MUTED, lineHeight = 15.sp),
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            BasicText(
                text = "「标准」是默认档；秒数与音分是允许的偏差，时值也随档位一起收紧或放宽。",
                style = TextStyle(fontSize = 11.sp, color = MUTED, lineHeight = 15.sp),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun PracticeLiveView(live: PracticeLiveSnapshot) {
    BasicText(
        text = "第 ${(live.cursorMeasureIndex ?: 0) + 1} 小节",
        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
    )
    Spacer(Modifier.height(6.dp))
    Row {
        BasicText(
            text = "已判 ${live.judged} 音",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
        Spacer(Modifier.weight(1f))
        BasicText(
            text = "对 ${live.correct} · 错 ${live.wrong} · 漏 ${live.missed}",
            style = TextStyle(fontSize = 12.sp, color = INK),
        )
    }
    if (live.undetermined > 0) {
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "还有 ${live.undetermined} 个音没听准，不计入正确率",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
    }
    live.lastNote?.let { mark ->
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "最新判定：第 ${mark.linearIndex + 1} 音 · ${judgementLabel(mark.judgement)}",
            style = TextStyle(fontSize = 13.sp, color = judgementColor(mark.judgement)),
        )
    }
    if (live.degraded) {
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "这一段弹得比较快，只判断是否跟上拍子，不判音高。",
            style = TextStyle(fontSize = 12.sp, color = WARNING),
        )
    }
}

@Composable
private fun PracticeReportView(
    report: com.guitarscore.contract.PracticeReport,
    digest: PracticeDigest,
    reportStrictness: Strictness?,
) {
    val summary = report.summary
    val accuracy = summary.accuracy
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            text = "本次结果",
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            modifier = Modifier.weight(1f),
        )
        if (reportStrictness != null) {
            BasicText(
                text = "按「${practiceStrictnessLabel(reportStrictness)}」判定",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
                maxLines = 1,
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            text = accuracy?.let { "${(it * 100).roundToInt()}%" } ?: "—",
            style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = INK),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            BasicText(
                text = "正确率",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            BasicText(
                text = "对 ${summary.correct_notes} · 错 ${summary.wrong_notes} · " +
                    "漏 ${summary.missed_notes}",
                style = TextStyle(fontSize = 12.sp, color = INK),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    BasicText(
        text = "本次 ${summary.total_notes} 音 · 多弹 ${summary.extra_notes} 音 · 未判定 ${summary.undetermined_notes} 音",
        style = TextStyle(fontSize = 12.sp, color = MUTED),
    )
    if (report.degradation.reason != null) {
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "有些段落弹得较快，只判断是否跟上拍子，不判音高。",
            style = TextStyle(fontSize = 12.sp, color = WARNING),
        )
    }
    Spacer(Modifier.height(10.dp))
    BasicText(text = "逐小节", style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK))
    Spacer(Modifier.height(4.dp))
    for (measure in digest.measures) {
        PracticeMeasureRow(measure)
    }
    if (digest.tips.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        BasicText(text = "建议", style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK))
        Spacer(Modifier.height(4.dp))
        for (tip in digest.tips) {
            BasicText(
                text = "· $tip",
                style = TextStyle(fontSize = 12.sp, color = INK),
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
    if (digest.ignored_errors > 0 || digest.corrected_notes > 0) {
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "已忽略 ${digest.ignored_errors} 个误报 · 手动改判 ${digest.corrected_notes} 个",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
    }
}

@Composable
private fun PracticeMeasureRow(measure: MeasureDigest) {
    val color = when {
        measure.problemNotes > 0 -> ERROR
        measure.undetermined > 0 -> ACCENT
        else -> SUCCESS
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = "第 ${measure.measure_index + 1} 小节",
            style = TextStyle(fontSize = 12.sp, color = INK),
        )
        Spacer(Modifier.weight(1f))
        BasicText(
            text = "${measure.total} 音 · 对 " +
                (measure.accuracy?.let { "${(it * 100).roundToInt()}%" } ?: "—"),
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
    }
}

@Composable
private fun PanelButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) ACCENT else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        style = TextStyle(
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) ON_ACCENT else DISABLED_FG,
        ),
    )
}

private fun judgementLabel(judgement: Judgement): String = when (judgement) {
    Judgement.CORRECT -> "正确"
    Judgement.WRONG -> "错音"
    Judgement.MISSED -> "漏音"
    Judgement.EXTRA -> "多音"
    Judgement.UNDETERMINED -> "无法判定"
}

@Composable
private fun judgementColor(judgement: Judgement): Color = when (judgement) {
    Judgement.CORRECT -> SUCCESS
    Judgement.WRONG -> ERROR
    Judgement.MISSED -> WARNING
    Judgement.EXTRA -> WARNING
    Judgement.UNDETERMINED -> MUTED
}

@Composable
private fun ReaderScreen(
    entry: LibraryEntry,
    /** 顶栏曲名：走与曲库卡面同一套元数据语言（原文 / 中英对照 / 只中文）。 */
    displayTitle: String,
    library: UserLibrary,
    /** R120：校对保存后后台预热同一整本的展示快照；打开时等当前任务，不再重算一遍。 */
    fingeringWarmQueue: FingeringDisplayWarmQueue? = null,
    settings: ScoreAnnotationSettings,
    autoplay: Boolean,
    initialPerformance: Boolean,
    initialPerformanceLocked: Boolean,
    initialAnnotation: Boolean,
    initialAnnotationDemo: Boolean,
    initialZoom: Float,
    initialEdit: Boolean,
    initialEditDemo: Boolean,
    initialPractice: Boolean = false,
    initialPage: Int = 0,
    /** R72：原谱第 N 页打开的明确落点（0 也有效）；null 才走续读。 */
    requestedStartPage: Int? = null,
    onStartPageRequestApplied: () -> Unit = {},
    /** R23：从曲目单跨曲翻进来时，落在第一页或最后一页；普通打开为 null（恢复上次进度）。 */
    runLanding: ReaderRunLanding? = null,
    /** R26：上一首播完后自动续播到这一首；装载完成后直接起播。 */
    autoContinuePlayback: Boolean = false,
    /** R26：续播沿用上一首的速度；普通打开仍用设置里的默认速度。 */
    initialPlaybackRate: Double? = null,
    /** R23：当前谱所在的曲目单上下文。只在从曲目单打开时提供。 */
    setlistRun: ReaderSetlistRun? = null,
    annotationLevel: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    onChangeAnnotationLevel: (AnnotationLevel) -> Unit = {},
    showTabRhythm: Boolean = true,
    keepAwakeEnabled: Boolean = false,
    defaultSpeed: Double = 1.0,
    defaultLoopMode: ReaderLoopMode = ReaderLoopMode.OFF,
    /** R46：实时校准用的判定严格度，来自 App 根偏好；改档即保存，下一遍生效。 */
    practiceStrictness: Strictness = Strictness.STANDARD,
    onSelectPracticeStrictness: (Strictness) -> Unit = {},
    onScoreSaved: () -> Unit = {},
    onOpenTuner: (TunerTuning) -> Unit = {},
    /** R95：带上这首谱开头的速度 / 拍号，供节拍器第一次打开时自动就位。 */
    onOpenMetronome: (MetronomeScoreStart?) -> Unit = {},
    metronomeRunning: Boolean = false,
    linkedOriginal: OriginalEntry? = null,
    onOpenOriginal: (OriginalEntry) -> Unit = {},
    queue: RecognitionQueue<QueuedProofreading> = RecognitionQueue(),
    onOpenQueue: () -> Unit = {},
    /** 原乐谱/识别队列以浮层盖在看谱页上时禁用隐形的点按/轻扫，避免穿透操作乐谱。 */
    modalOverlayOpen: Boolean = false,
    onBack: () -> Unit,
    /** 翻过曲目单边界时，请宿主持换到相邻曲谱。 */
    onTurnToSetlistMember: (memberId: String, landing: ReaderRunLanding) -> Unit = { _, _ -> },
    /** R26：曲目单里无循环的一首自然播完，请宿主进入下一首指法谱并自动起播。 */
    onContinuePlaybackToMember: (memberId: String, rate: Double) -> Unit = { _, _ -> },
) {
    val scope = rememberCoroutineScope()
    // R63：切到后台、锁屏或控制中心会先把 App 变为非活跃；自动翻页不能把这段时间算进去。
    val appForeground = rememberAppForeground()
    // T-0602：一次「打开这首歌」的会话 id，把 score_open / solve / edit / practice 串起来。
    val scoreSession = remember(entry.id) { AppTelemetry.newSessionId() }
    var document by remember { mutableStateOf<ScoreDocument?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    // R110：加载失败不能把用户困在错误页；「重试」递增这个键，重新走同一装载管线。
    var loadAttempt by remember(entry.id) { mutableStateOf(0) }
    // R18：上次读到的页（对标 MobileSheets 的 Always Load Last Viewed Page）。显式 --page
    // 正数仍优先；普通打开按当前谱的进度恢复。页数变化时下面装载后按新页数夹紧。
    val readerStoredPage = remember(entry.id) {
        decodeReaderPositions(settings.loadReaderPositions())[entry.id] ?: 0
    }
    // R75：页内滚动按「曲 × 页」记在本机偏好里；这里的可变表是本轮内存工作副本，
    // PagePane 的切换/防抖/销毁回调都会更新它并落盘。
    val readerScrollByPage = remember(entry.id) {
        decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())[entry.id]
            .orEmpty()
            .toMutableMap()
    }
    fun saveReaderPageScroll(page: Int, x: Int, y: Int) {
        if (page < 0) return
        // 删谱后组合退出仍可能触发 PagePane.onDispose；条目已经不在曲库时不能再写回。
        if (entry.source == LibrarySource.USER && !library.contains(entry.id)) return
        val safeX = x.coerceAtLeast(0)
        val safeY = y.coerceAtLeast(0)
        if (safeX == 0 && safeY == 0) {
            readerScrollByPage.remove(page)
        } else {
            readerScrollByPage[page] = ReaderPageScroll(safeX, safeY)
        }
        val before = settings.loadReaderScrollPreferences()
        val after = putReaderScrollPreference(before, entry.id, page, safeX, safeY)
        if (after != before) settings.saveReaderScrollPreferences(after)
    }
    // R72：原谱链接带来的明确页（包括下标 0）优先于 R18 续读；初始命令行 --page 只在
    // 正数时才算明确指定，null 才恢复上次读到页。
    val explicitReaderPage = requestedStartPage != null || initialPage > 0 || runLanding != null
    val readerOpeningPage = readerStartPage(
        explicitPage = requestedStartPage ?: initialPage.takeIf { it > 0 },
        runLanding = runLanding,
        storedPage = readerStoredPage,
    )
    var pageIndex by remember(entry.id) { mutableStateOf(readerOpeningPage) }
    // R17：页书签（score id → 0 起页号）从轻量存储读入；加删都即时写回。
    var bookmarksByScore by remember(entry.id) {
        mutableStateOf(decodeReaderBookmarks(settings.loadReaderBookmarks()))
    }
    var bookmarksVisible by remember(entry.id) { mutableStateOf(false) }
    var readerNotice by remember(entry.id) { mutableStateOf<String?>(null) }
    fun persistBookmarks(next: Map<String, Set<Int>>) {
        bookmarksByScore = next
        settings.saveReaderBookmarks(encodeReaderBookmarks(next))
    }
    fun toggleBookmarkAt(page: Int) {
        val count = document?.pageCount ?: return
        val wasBookmarked = page in readerBookmarksFor(bookmarksByScore, entry.id, count)
        persistBookmarks(toggleReaderBookmark(bookmarksByScore, entry.id, page, count))
        readerNotice = if (wasBookmarked) "已移除第 ${page + 1} 页书签" else "已加入书签：第 ${page + 1} 页"
    }
    LaunchedEffect(readerNotice) {
        val notice = readerNotice ?: return@LaunchedEffect
        delay(3000)
        if (readerNotice == notice) readerNotice = null
    }
    // F-1 / forScore：默认不显示工具栏，把面积全部让给谱面；轻点中间显示/收起，双击中间显示选项。
    var chromeVisible by remember(entry.id) { mutableStateOf(false) }
    var displayOptionsVisible by remember(entry.id) { mutableStateOf(false) }
    // R31：自动翻页按本首的这次阅读独立；默认关，不跨开曲记忆。
    var autoTurnSeconds by remember(entry.id) { mutableStateOf<Int?>(null) }
    var autoTurnRemainingSeconds by remember(entry.id) { mutableStateOf(0) }
    // R47：自动翻页的选择收进工具子页；用户真的改过一档，关闭工具后才给一条开始/关闭回执。
    var autoTurnChangedInTools by remember(entry.id) { mutableStateOf(false) }
    // R32：半页翻页是显示选项，跨曲目保留（直到关闭）；当前读到哪一半只属于这一首。
    var halfPageTurns by remember { mutableStateOf(settings.loadHalfPageTurns()) }
    var halfTurnAfter by remember(entry.id) { mutableStateOf(false) }
    // R72：从已打开着的同一首谱去原谱看再点「打开指法谱 · 第 N 页」时，ReaderScreen
    // 不会被重建；这次请求仍必须把页号切过去，而不是只靠初始 remember。应用后立刻消费。
    LaunchedEffect(requestedStartPage, document) {
        val requested = requestedStartPage ?: return@LaunchedEffect
        val current = document
        val count = current?.pageCount ?: 0
        if (current == null || count <= 0) {
            // 原谱链接的页号是「原谱页」；需等 ScoreDocument 的排版映射算好再落点。
            // 此时消费请求会丢掉映射机会，所以仅先暂设、不 onStartPageRequestApplied。
            pageIndex = requested.coerceAtLeast(0)
            return@LaunchedEffect
        }
        pageIndex = current.layoutPageForOriginalPage(requested).coerceIn(0, count - 1)
        halfTurnAfter = false
        onStartPageRequestApplied()
    }
    // R33：分隔线位置按「当前页 → 下一页」的锚点页记，跨重启保留；未拖过的页仍是 50%。
    var halfPageSplits by remember {
        mutableStateOf(decodeReaderHalfPageSplits(settings.loadHalfPageSplits()))
    }
    // R34：本机伴奏音频。文件在 Documents/AudioTracks，设置里只存显示名与翻页点。
    var scoreAudioTracks by remember {
        mutableStateOf(decodeScoreAudioTracks(settings.loadScoreAudioTracks()))
    }
    var audioTrack by remember(entry.id) { mutableStateOf(scoreAudioTracks[entry.id]) }
    var audioTrackPanelVisible by remember(entry.id) { mutableStateOf(false) }
    var audioTrackRecording by remember(entry.id) { mutableStateOf(false) }
    var audioTrackMiniVisible by remember(entry.id) { mutableStateOf(false) }
    var audioTrackGeneration by remember(entry.id) { mutableStateOf(0) }
    var trackAudio by remember(entry.id) { mutableStateOf<PlaybackAudio?>(null) }
    var audioTrackLoaded by remember(entry.id) { mutableStateOf(false) }
    var audioTrackPlaying by remember(entry.id) { mutableStateOf(false) }
    var audioTrackPositionMs by remember(entry.id) { mutableStateOf(0) }
    var audioTrackDurationMs by remember(entry.id) { mutableStateOf(0) }
    var audioTrackRateIndex by remember(entry.id) { mutableStateOf(0) }
    var audioTrackError by remember(entry.id) { mutableStateOf<String?>(null) }
    var audioTrackMessage by remember(entry.id) { mutableStateOf<String?>(null) }
    // R36：只有自然播完后的「播放伴奏」才回到 0:00；拖进度条到末尾不算播完。
    var audioTrackEnded by remember(entry.id) { mutableStateOf(false) }
    fun persistScoreAudioTracks(next: Map<String, ScoreAudioTrack>) {
        scoreAudioTracks = next
        settings.saveScoreAudioTracks(encodeScoreAudioTracks(next))
    }
    fun replaceScoreAudioTrack(next: ScoreAudioTrack?) {
        val table = scoreAudioTracks.toMutableMap()
        if (next == null) table.remove(entry.id) else table[entry.id] = next
        persistScoreAudioTracks(table)
        audioTrack = next
    }
    fun pauseTrackAudio() {
        trackAudio?.pause()
        audioTrackPlaying = false
        audioTrackPositionMs = ((trackAudio?.positionSeconds ?: 0.0) * 1000.0).roundToInt()
    }
    // R2：双击中间打开「显示选项」。iPad 模拟器实测 Compose 的 detectTapGestures(onDoubleTap)
    // 收不到双击（XCUITest doubleTap / 间隔 155ms 的两次轻点都被当成两次单击），
    // 所以在单击回调里自己按时间判定：400ms 内的第二次轻点 = 双击。
    val tapClock = remember(entry.id) { TimeSource.Monotonic.markNow() }
    var lastCenterTapMs by remember(entry.id) { mutableStateOf(-1L) }
    /** 产品化 R2：「工具」浮层（模式/播放设置/调音器/节拍器/显示选项/原谱）。 */
    var toolsVisible by remember(entry.id) { mutableStateOf(false) }
    // R52：看谱中途也能从「工具 → 操作说明」回看手势，不离开这首谱。
    var readerHelpVisible by remember(entry.id) { mutableStateOf(false) }
    // R58：「清除本页」先问一次；打开确认前不动任何笔迹。
    var annotationClearAsk by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(toolsVisible) {
        if (!toolsVisible && autoTurnChangedInTools) {
            autoTurnChangedInTools = false
            readerNotice = autoTurnSeconds?.let {
                "自动翻页：每 $it 秒翻到下一页"
            } ?: "自动翻页已关闭"
        }
    }
    // P2-2：Android 返回键先关显示选项浮层，不要直接退出整首曲子的看谱页。
    PlatformBackHandler(
        enabled = (displayOptionsVisible || toolsVisible || bookmarksVisible ||
            audioTrackPanelVisible || readerHelpVisible || annotationClearAsk) &&
            !modalOverlayOpen,
    ) {
        when {
            annotationClearAsk -> annotationClearAsk = false
            readerHelpVisible -> readerHelpVisible = false
            bookmarksVisible -> bookmarksVisible = false
            toolsVisible -> toolsVisible = false
            audioTrackPanelVisible -> audioTrackPanelVisible = false
            else -> displayOptionsVisible = false
        }
    }
    var player by remember { mutableStateOf<PlaybackPlayer?>(null) }
    var audioReady by remember { mutableStateOf(false) }
    var audioError by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    /** R97：进入会接管谱面或要用麦克风的模式前，真正停下合成试听并回到「播放」态。 */
    fun pauseSynthesizedPlayback() {
        player?.let { p ->
            if (p.isPlaying) p.pause()
        }
        playing = false
    }
    val openingRate = initialPlaybackRate ?: defaultSpeed
    var loopMode by remember(entry.id) {
        mutableStateOf(
            if (autoContinuePlayback) ReaderLoopMode.OFF else defaultLoopMode,
        )
    }
    var speedIndex by remember(entry.id) { mutableStateOf(playbackSpeedIndex(openingRate)) }
    var currentRate by remember(entry.id) { mutableStateOf(READER_SPEED_STEPS[playbackSpeedIndex(openingRate)]) }
    // 演奏模式（T-0402）：与整页看谱互切；--performance 启动参数直接进入。
    var performanceMode by remember(entry.id) { mutableStateOf(initialPerformance) }
    // 每帧自增；只在 Canvas 的 draw 阶段读 .value，不触发整屏重组。
    val frameTick = remember { mutableStateOf(0L) }

    // 手写笔批注（T-0403）：墨迹是用户数据，独立存 Documents/Annotations/<score_id>.msa。
    val syncBridge = remember(entry.id) { AnnotationSyncBridge() }
    val annotationStore = remember { platformAnnotationStore() }
    var annotationMode by remember(entry.id) { mutableStateOf(initialAnnotation) }
    var annotationDoc by remember(entry.id) { mutableStateOf(AnnotationDocument(entry.id)) }
    var annotationLoaded by remember(entry.id) { mutableStateOf(false) }
    var annotationSaveFailed by remember(entry.id) { mutableStateOf(false) }
    // R61：橡皮是这一次批注会话的输入模式（不落盘）。
    // R62：撤销 / 重做都只认本次会话里真实做过的落笔与擦除；打开已有批注时历史为空，
    // 不能让「撤销」退回去删一条上次保存的旧笔。
    var annotationTool by remember(entry.id) { mutableStateOf(AnnotationTool.PEN) }
    var annotationHistory by remember(entry.id) {
        mutableStateOf(AnnotationHistory())
    }
    // R58：当前选的笔只决定之后画的新笔迹；已落下的每一笔带着自己的墨色与笔宽。
    var annotationInk by remember(entry.id) {
        mutableStateOf(annotationInkFromWire(settings.loadAnnotationInk()))
    }
    var annotationPenWidth by remember(entry.id) {
        mutableStateOf(annotationPenWidthFromWire(settings.loadAnnotationPenWidth()))
    }
    // 覆盖层正在落笔（由覆盖层经同步通道通知）：期间禁用翻页按钮，避免掌缘误翻。
    var pointerActive by remember(entry.id) { mutableStateOf(false) }
    // R69：缩放档按曲记住。显式 --zoom（initialZoom 非 1）仍优先；普通打开从本机偏好
    // 恢复，若没有记录或明选回「按宽」，看谱就是默认按宽。
    val storedReaderZoom = remember(entry.id) {
        decodeReaderZoomPreferences(settings.loadReaderZoomPreferences())[entry.id]
    }
    val hasExplicitInitialZoom = kotlin.math.abs(initialZoom - 1f) >= 0.001f
    var readerZoomMode by remember(entry.id) {
        mutableStateOf(
            when {
                hasExplicitInitialZoom -> ReaderZoomMode.CUSTOM
                storedReaderZoom != null -> storedReaderZoom.mode
                else -> ReaderZoomMode.FIT_WIDTH
            },
        )
    }
    var readerCustomZoom by remember(entry.id) {
        mutableStateOf(
            readerClampZoom(
                if (hasExplicitInitialZoom) initialZoom else storedReaderZoom?.customZoom ?: 1f,
            ),
        )
    }
    // R81：显示选项里的＋/－先发出请求，由当前 PagePane 按自己的视口与滚动量算
    // 「屏幕中心那块谱」的新位置，再把真正的新倍率交回 applyReaderZoom。
    var readerCenterZoomRequest by remember(entry.id) {
        mutableStateOf<ReaderViewportCenterZoomRequest?>(null)
    }
    var readerPageSlotSize by remember(entry.id) { mutableStateOf(IntSize.Zero) }

    // 指法编辑（T-0305 集成）：宿主私有持有 timeline/session，界面只拿只读投影。
    // 所有会调用会话/求解/排版的活都在 Dispatchers.Default 里做，主线程只写状态。
    var editHost by remember(entry.id) { mutableStateOf<ScoreEditHost?>(null) }
    var editMode by remember(entry.id) { mutableStateOf(initialEdit || initialEditDemo) }
    var editRows by remember(entry.id) { mutableStateOf<List<FingeringEditRow>>(emptyList()) }
    var editSelectedId by remember(entry.id) { mutableStateOf<String?>(null) }
    var editOptions by remember(entry.id) { mutableStateOf<List<FingeringEditOptionView>>(emptyList()) }
    var editMessage by remember(entry.id) { mutableStateOf<String?>(null) }
    var editMessageIsError by remember(entry.id) { mutableStateOf(false) }
    var editBusy by remember(entry.id) { mutableStateOf(false) }
    // R49：最近一次落盘（或载入）的指法操作序列；host.editLog() 与它不同 = 有未保存的修改。
    var editSavedLog by remember(entry.id) { mutableStateOf<List<FingeringEditOp>>(emptyList()) }
    // R102：会话内的撤销/重做是否可用。变更后同一次后台结果带回，界面不自已再猜一遍。
    var editCanUndo by remember(entry.id) { mutableStateOf(false) }
    var editCanRedo by remember(entry.id) { mutableStateOf(false) }
    // R103：选中/进入编辑后把左侧谱面换到该音所在页并滚到所在行；R104 已撤下清单与
    // 上一音/下一音入口，这个请求现在只服务进入编辑时的初始定位（不把点谱选音拉去别页）。
    var editRevealRequest by remember(entry.id) { mutableStateOf<EditRevealRequest?>(null) }
    // R104：按住谱面音符/六线谱数字上下拖时，松手前要用的目标按法（只做预览，未写入乐谱）。
    var editDragPreview by remember(entry.id) { mutableStateOf<FingeringEditOptionView?>(null) }
    // R49：正在问「未保存的指法修改怎么办」；null = 没在问。
    var editLeaveAsk by remember(entry.id) { mutableStateOf<EditLeaveTarget?>(null) }
    // R51：正在问「恢复成自动指法？」；确认后清掉保存记录并回到初始解。
    var editResetAsk by remember(entry.id) { mutableStateOf(false) }
    val editDirty = (editHost?.editLog() ?: emptyList()) != editSavedLog

    /** R103：选中音后把页号与滚动请求一起发出；没有可编辑位置时什么也不做。 */
    fun revealEditNote(noteId: String) {
        val host = editHost ?: return
        val linear = host.preferredLinearIndexForNote(noteId) ?: return
        val targetPage = host.document.cursorPageOf(linear) ?: return
        if (targetPage != pageIndex) {
            pageIndex = targetPage
            halfTurnAfter = false
        }
        editRevealRequest = EditRevealRequest(
            serial = (editRevealRequest?.serial ?: 0L) + 1L,
            pageIndex = targetPage,
            linearIndex = linear,
        )
    }

    // 实时校准（T-0508）：采集 → 起音/音高 → PracticeSession → 校准器；界面只拿只读快照。
    var practiceMode by remember(entry.id) { mutableStateOf(initialPractice) }
    var practiceController by remember(entry.id) { mutableStateOf<PracticeController?>(null) }
    var practiceState by remember(entry.id) { mutableStateOf<PracticeUiState?>(null) }
    // T-0506 转谱出口：练习结束后把这次听到的音导出成可编辑谱面并存入曲库。
    var transcriptionBusy by remember(entry.id) { mutableStateOf(false) }
    var transcriptionMessage by remember(entry.id) { mutableStateOf<String?>(null) }
    var transcriptionIsError by remember(entry.id) { mutableStateOf(false) }

    // 路线 §7.2：编辑指法是校对场景，强制 FULL（全标含空弦 0）；其余场景用用户偏好。
    // 换层级必须重排文档，不能只在渲染层过滤字形（ADR-044）。
    val effectiveAnnotation = if (editMode) AnnotationLevel.FULL else annotationLevel

    // 用户反馈（2026-12-16）：看谱只竖屏、一次一整页；横屏不再进入双页对开。
    // 单页仍是唯一可见页，批注撤销/清除与页码都按它算。
    val visiblePages = ReaderSpread.visiblePages(pageIndex, document?.pageCount ?: 0, spread = false)
    val bookmarkedPages = readerBookmarksFor(bookmarksByScore, entry.id, document?.pageCount ?: 0)
    // forScore 的隐形手势只在纯看谱时生效；批注、编辑、校准各自处理触摸。
    val readerGesturesEnabled = !annotationMode && !editMode && !practiceMode && !modalOverlayOpen &&
        !toolsVisible && !displayOptionsVisible && !bookmarksVisible &&
        !audioTrackPanelVisible && !readerHelpVisible
    val halfTurnShowing = halfPageTurns && !annotationMode && !editMode && !practiceMode && !playing &&
        !audioTrackPlaying && !audioTrackRecording &&
        readerHalfTurnShowing(pageIndex, document?.pageCount ?: 0, halfTurnAfter)
    val autoTurnEligible = readerAutoTurnEligible(
        seconds = autoTurnSeconds,
        appForeground = appForeground,
        documentReady = document != null,
        loading = loading,
        playing = playing,
        audioTrackPlaying = audioTrackPlaying,
        audioTrackRecording = audioTrackRecording,
        performanceMode = performanceMode,
        pureReading = readerGesturesEnabled,
    )
    // R31：只在纯读谱时计时；打开面板/进入播放或各种编辑模式就让这个 effect 退出，
    // 回到读谱时从头计。手动翻页也换 key，所以每一页都有完整间隔。
    LaunchedEffect(
        entry.id,
        autoTurnSeconds,
        autoTurnEligible,
        pageIndex,
        document?.pageCount,
        halfTurnAfter,
    ) {
        val seconds = autoTurnSeconds ?: return@LaunchedEffect
        val doc = document ?: return@LaunchedEffect
        if (!autoTurnEligible) return@LaunchedEffect
        autoTurnRemainingSeconds = seconds
        var remaining = seconds
        while (remaining > 0) {
            delay(1_000)
            remaining -= 1
            autoTurnRemainingSeconds = remaining
        }
        val target = readerAutoTurnTarget(pageIndex, doc.pageCount)
        if (target == null) {
            autoTurnSeconds = null
            autoTurnRemainingSeconds = 0
            readerNotice = "已是最后一页，自动翻页已停止"
        } else {
            pageIndex = target
            halfTurnAfter = false
            readerNotice = "自动翻页：第 ${target + 1} 页"
        }
    }
    /**
     * R98：所有**手动**选页都经过这里。暂停时只是切页；合成试听正在播时，和在本页
     * 按播放一样定位到该页开头并继续，这样帧循环的光标不会再把人弹回旧页。
     * 自动翻页、播放光标跟页与练习光标不经过这里，它们本来就由各自时钟驱动。
     *
     * R99：伴奏音频已关联并载入时也走这里。这份音频记过翻页点，就把音频位置
     * 对齐到目标页的翻页点（第 1 页回 0:00）：正在播就继续放，暂停就只对齐、
     * 不起播，这样之后按播放不会从旧页的声音接上。目标页没有翻页点则暂停并说明，
     * 不能留在旧页上让下一个翻页点把画面再拉走。录制翻页时仍只是翻页，由录制
     * effect 记时刻；完全没有翻页点时只翻谱、不猜音频位置，保持 R36 的约定。
     */
    fun showReaderPage(target: Int) {
        val doc = document ?: return
        if (target !in 0 until doc.pageCount) return
        if (playing && target != pageIndex) {
            val p = player
            val moved = p != null && seekReaderPlaybackToPage(
                p, doc.playback, doc.cursorPages, target, loopMode, currentRate,
            )
            if (moved) {
                readerNotice = "从第 ${target + 1} 页开始播放"
            } else {
                // 新页没有可播放的事件（例如空白页）：宁可停在播放按钮，也不能
                // 一边放旧页的声音，一边把画面留在没有光标的页上。
                pauseSynthesizedPlayback()
                readerNotice = "第 ${target + 1} 页没有可播放的内容，已暂停"
            }
        } else if (!audioTrackRecording && target != pageIndex) {
            val currentTrack = audioTrack
            val audio = trackAudio
            if (currentTrack != null && audio != null && audioTrackLoaded &&
                audioTrackError == null &&
                audioTrackHasPageCues(currentTrack.turnPoints, doc.pageCount)
            ) {
                val cueMs = audioSeekMsForPage(
                    currentTrack.turnPoints,
                    target,
                    doc.pageCount,
                    audioTrackDurationMs,
                )
                if (cueMs != null) {
                    audio.seekTo(cueMs / 1000.0)
                    audioTrackPositionMs = cueMs
                    audioTrackEnded = false
                    audioTrackMessage = "已跳到 ${audioTrackClock(cueMs)} · 第 ${target + 1} 页"
                    readerNotice = "伴奏跟页：第 ${target + 1} 页"
                } else {
                    // 音频是有限的，不能从「没记过点的页」猜一个时刻。宁可停在
                    // 播放按钮上，也不能让旧位置的下一个翻页点马上把谱面弹走。
                    pauseTrackAudio()
                    audioTrackMessage = "第 ${target + 1} 页没有伴奏翻页点，已暂停"
                    readerNotice = audioTrackMessage
                }
            }
        }
        pageIndex = target
        halfTurnAfter = false
    }
    val turnReaderPage: (ReaderTapZone) -> Unit = { zone ->
        val doc = document
        if (doc != null && zone != ReaderTapZone.CENTER) {
            val direction = if (zone == ReaderTapZone.NEXT_PAGE) {
                ReaderRunDirection.NEXT
            } else {
                ReaderRunDirection.PREVIOUS
            }
            // R32：半页只看本首内部；首末边界仍交回 R23 的曲目单续翻。
            val half = if (halfPageTurns && !playing && !audioTrackPlaying && !audioTrackRecording) {
                readerHalfTurnStep(direction, pageIndex, doc.pageCount, halfTurnShowing)
            } else {
                null
            }
            if (half != null) {
                pageIndex = half.pageIndex
                halfTurnAfter = half.showingTurn
            } else {
                when (
                    readerRunStep(
                        direction = direction,
                        pageIndex = pageIndex,
                        pageCount = doc.pageCount,
                        hasPreviousScore = setlistRun?.previousId != null,
                        hasNextScore = setlistRun?.nextId != null,
                    )
                ) {
                    ReaderRunStep.PAGE -> {
                        val target = if (direction == ReaderRunDirection.NEXT) {
                            ReaderSpread.nextStart(pageIndex, doc.pageCount, spread = false)
                        } else {
                            ReaderSpread.previousStart(pageIndex, doc.pageCount, spread = false)
                        }
                        if (target != null) {
                            showReaderPage(target)
                        }
                    }
                    ReaderRunStep.NEXT_SCORE -> {
                        halfTurnAfter = false
                        setlistRun?.nextId?.let { onTurnToSetlistMember(it, ReaderRunLanding.FIRST) }
                    }
                    ReaderRunStep.PREVIOUS_SCORE -> {
                        halfTurnAfter = false
                        setlistRun?.previousId?.let { onTurnToSetlistMember(it, ReaderRunLanding.LAST) }
                    }
                    ReaderRunStep.NONE -> Unit
                }
            }
        }
    }
    // 普通整页与半页视图共用同一组隐形手势回调。处于半页时，同一个翻页方向先走
    // 半步（见 readerHalfTurnStep）；中间点按、双击与长按的含义保持不变。
    val readerOnTapZone: ((ReaderTapZone) -> Unit)? = if (readerGesturesEnabled) {
        { zone ->
            if (zone == ReaderTapZone.CENTER) {
                // 录制翻页期间只允许左右翻页：中点不能打开显示选项或工具，避免中断录制。
                if (!audioTrackRecording) {
                    val nowMs = tapClock.elapsedNow().inWholeMilliseconds
                    if (nowMs - lastCenterTapMs in 0..400) {
                        lastCenterTapMs = -1L
                        // 撤销双击第一下的开关，再打开显示选项。
                        chromeVisible = !chromeVisible
                        displayOptionsVisible = true
                    } else {
                        lastCenterTapMs = nowMs
                        chromeVisible = !chromeVisible
                    }
                }
            } else {
                turnReaderPage(zone)
            }
        }
    } else {
        null
    }
    val readerOnLongPress: (() -> Unit)? = if (readerGesturesEnabled && !audioTrackRecording) {
        {
            // 批注只认一整页，不能在「上一页下半 + 下一页上半」上落笔。
            pauseTrackAudio()
            pauseSynthesizedPlayback()
            halfTurnAfter = false
            annotationMode = true
            annotationTool = AnnotationTool.PEN
            annotationHistory = AnnotationHistory()
            pointerActive = false
            chromeVisible = true
        }
    } else {
        null
    }
    val readerOnSwipe: ((ReaderTapZone) -> Unit)? = if (readerGesturesEnabled) {
        { zone -> turnReaderPage(zone) }
    } else {
        null
    }
    // R23：到这一首最后一页时短暂预告下一首（forScore Up Next）；真正翻过边界才换曲。
    val lastReaderPage = document?.let { it.pageCount - 1 }
    val upNextTitle = setlistRun?.nextTitle?.takeIf {
        lastReaderPage != null && pageIndex == lastReaderPage
    }
    var upNextVisible by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(entry.id, pageIndex, upNextTitle) {
        if (upNextTitle == null) {
            upNextVisible = false
        } else {
            upNextVisible = true
            delay(4_000)
            upNextVisible = false
        }
    }

    // 换曲子时重新装载。读盘、求解都是 CPU/IO 活，必须离开主线程（A4：不在主线程调 solve）。
    LaunchedEffect(entry.id, loadAttempt) {
        val loadStarted = TimeSource.Monotonic.markNow()
        loading = true
        document = null
        error = null
        player = null
        audioReady = false
        audioError = null
        playing = false
        loopMode = if (autoContinuePlayback) ReaderLoopMode.OFF else defaultLoopMode
        readerNotice = null
        autoTurnSeconds = null
        autoTurnRemainingSeconds = 0
        autoTurnChangedInTools = false
        halfTurnAfter = false
        pageIndex = readerOpeningPage
        speedIndex = playbackSpeedIndex(openingRate)
        currentRate = READER_SPEED_STEPS[speedIndex]
        performanceMode = initialPerformance
        annotationMode = initialAnnotation
        annotationDoc = AnnotationDocument(entry.id)
        annotationLoaded = false
        annotationSaveFailed = false
        annotationTool = AnnotationTool.PEN
        annotationHistory = AnnotationHistory()
        pointerActive = false
        // R69：加载完成时按曲恢复缩放档；不能在这里无条件重置成按宽，
        // 否则刚在上面读出的偏好会立即被覆盖。显式 --zoom 仍优先。
        readerZoomMode = when {
            hasExplicitInitialZoom -> ReaderZoomMode.CUSTOM
            storedReaderZoom != null -> storedReaderZoom.mode
            else -> ReaderZoomMode.FIT_WIDTH
        }
        readerCustomZoom = readerClampZoom(
            if (hasExplicitInitialZoom) initialZoom else storedReaderZoom?.customZoom ?: 1f,
        )
        editHost = null
        editMode = initialEdit || initialEditDemo
        editRows = emptyList()
        editSelectedId = null
        editOptions = emptyList()
        editMessage = null
        editMessageIsError = false
        editBusy = false
        editSavedLog = emptyList()
        editCanUndo = false
        editCanRedo = false
        editRevealRequest = null
        editDragPreview = null
        editLeaveAsk = null
        editResetAsk = false
        practiceController?.release()
        practiceController = null
        practiceState = null
        practiceMode = initialPractice
        val bytes = withContext(Dispatchers.Default) { library.readBytes(entry) }
        if (bytes == null) {
            error = BOOK_LOAD_MISSING_FILE_REASON
            AppTelemetry.recordScoreOpen(
                ok = false,
                durationMs = loadStarted.elapsedNow().inWholeMicroseconds / 1000.0,
                noteCount = 0,
                scoreSession = scoreSession,
                errorKind = "missing_asset",
            )
            loading = false
            return@LaunchedEffect
        }
        // R120：保存已经落库，快照可以还在后台更新。等当前这条预热，成功时下一次
        // buildEditHost 直接命中；失败/没有任务则照常现场计算。
        fingeringWarmQueue?.awaitCurrent(entry.id)
        // T-0602：装载成功后的批注等步骤不属于核心管线；失败时不重复记 score_open。
        var loadCoreOk = false
        try {
            // T-0602：核心装载管线执行期间写运行标记——原生信号崩溃时下次启动也能报出符号。
            AppTelemetry.beginOperation("ScoreDocumentBuilder.buildEditHost")
            val loaded = try {
                withContext(Dispatchers.Default) {
                    // R115：只给用户曲库的整本 OMR 接只读展示快照；随包样例不写缓存。
                    val displayCache = if (entry.source == LibrarySource.USER) {
                        library.fingeringCacheHandle(entry.id)
                    } else {
                        null
                    }
                    val host = ScoreDocumentBuilder.buildEditHost(
                        entry, bytes, effectiveAnnotation, displayCache,
                    )
                    // R49：先重放这首谱保存过的指法操作，再按用户当前要做的下一步继续。
                    val savedLog = decodeFingeringEditLog(settings.loadFingeringEditLog(entry.id))
                    if (savedLog.isNotEmpty()) host.restoreFingeringEditLog(savedLog)
                    // --edit-demo：在后台完成一次确定性改指法 + 页面重排（不占主线程）。
                    val demo = if (initialEditDemo) host.applyEditDemo() else null
                    val rows = host.rows()
                    val wantsEdit = initialEdit || initialEditDemo
                    val selected = if (wantsEdit) demo?.noteId ?: rows.firstOrNull()?.noteId else null
                    val options = selected?.let { host.optionsFor(it) } ?: emptyList()
                    LoadedEditState(host, rows, selected, options, demo, wantsEdit, host.editLog())
                }
            } finally {
                AppTelemetry.endOperation()
            }
            editHost = loaded.host
            editSavedLog = loaded.savedLog
            editCanUndo = loaded.host.canUndo()
            editCanRedo = loaded.host.canRedo()
            document = loaded.host.document
            val loadedPageCount = loaded.host.document.pageCount
            val clampedStartPage = if (runLanding != null) {
                readerRunLandingPage(runLanding, loadedPageCount)
            } else if (requestedStartPage != null) {
                loaded.host.document.layoutPageForOriginalPage(requestedStartPage)
                    .coerceIn(0, (loadedPageCount - 1).coerceAtLeast(0))
            } else {
                pageIndex.coerceIn(0, (loadedPageCount - 1).coerceAtLeast(0))
            }
            if (clampedStartPage != pageIndex) pageIndex = clampedStartPage
            halfTurnAfter = false
            if (!explicitReaderPage && clampedStartPage > 0) {
                readerNotice = "已回到上次读到的第 ${clampedStartPage + 1} 页"
            }
            loadCoreOk = true
            // T-0602：打开谱面成功率 + 指法求解耗时分布。
            val loadedDoc = loaded.host.document
            AppTelemetry.recordScoreOpen(
                ok = true,
                durationMs = loadStarted.elapsedNow().inWholeMicroseconds / 1000.0,
                noteCount = loadedDoc.noteCount,
                scoreSession = scoreSession,
            )
            AppTelemetry.recordFingeringSolve(
                durationMs = loadedDoc.solveElapsedMs,
                eventCount = loadedDoc.timelineEventCount,
                assignmentCount = loaded.host.assignmentCount(),
                candidateCount = loadedDoc.candidateCount,
                algoVersion = loadedDoc.algoVersion,
                scoreSession = scoreSession,
            )
            editRows = loaded.rows
            if (loaded.wantsEdit && editMode) {
                // R103：恢复阅读进度到第 2 页后再进指法编辑时，先选眼前这个谱页上的音，
                // 不再先把全曲第一个音（另一页）选出来； --edit-demo 的确定性目标不动。
                val chosen = loaded.demo?.noteId ?: editSelectionForPage(
                    rows = loaded.rows,
                    rememberedNoteId = loaded.selected,
                    currentPage = pageIndex,
                    pageOf = loaded.host::pageForNote,
                )
                editSelectedId = chosen
                editOptions = chosen?.let { loaded.host.optionsFor(it) } ?: emptyList()
                val chosenLinear = chosen?.let { loaded.host.preferredLinearIndexForNote(it) }
                val chosenPage = chosenLinear?.let { loaded.host.document.cursorPageOf(it) }
                if (chosenLinear != null && chosenPage != null) {
                    if (chosenPage != pageIndex) pageIndex = chosenPage
                    editRevealRequest = EditRevealRequest(
                        serial = 1L,
                        pageIndex = chosenPage,
                        linearIndex = chosenLinear,
                    )
                }
                val demo = loaded.demo
                if (demo != null) {
                    val (text, isError) = editMessageFor(demo.outcome)
                    editMessage = text
                    editMessageIsError = isError
                } else if (initialEditDemo) {
                    editMessage = "没有找到可切换的第二种按法"
                    editMessageIsError = true
                }
            }
            var annotations = withContext(Dispatchers.Default) { annotationStore.load(entry.id) }
                ?.takeIf { it.scoreId == entry.id }
                ?: AnnotationDocument(entry.id)
            if (initialAnnotationDemo && annotations.strokes.isEmpty()) {
                val demo = withContext(Dispatchers.Default) { buildDemoStroke(loaded.host.document.layout) }
                if (demo != null) annotations = AnnotationEditing.addStroke(annotations, demo)
            }
            annotationDoc = annotations
            annotationLoaded = true
        } catch (t: Throwable) {
            error = bookLoadFailureReasonFor(t)
            // 失败也要有可见的返回入口，不能等用户猜「轻点中间会出顶栏」。
            chromeVisible = true
            if (!loadCoreOk) {
                AppTelemetry.recordCrash("ScoreDocumentBuilder.buildEditHost", t, scoreSession = scoreSession)
                AppTelemetry.recordScoreOpen(
                    ok = false,
                    durationMs = loadStarted.elapsedNow().inWholeMicroseconds / 1000.0,
                    noteCount = 0,
                    scoreSession = scoreSession,
                    errorKind = t::class.simpleName ?: "Throwable",
                )
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(loading, document) {
        val doc = document
        if (!loading && doc != null) {
            withFrameNanos { }
            // R126：演奏模式排版不占普通看谱的首帧；可见后再在后台预热同一份懒结果。
            withContext(Dispatchers.Default) { doc.performance }
        }
    }

    // 标注层级变化（设置页、看谱工具栏或进出编辑模式）：宿主按同一份指法重排文档。
    // 指法、播放表与行时间都不重算；同层级时是 no-op。
    LaunchedEffect(annotationLevel, editMode, editHost) {
        val host = editHost ?: return@LaunchedEffect
        if (host.annotation == effectiveAnnotation) return@LaunchedEffect
        document = withContext(Dispatchers.Default) { host.setAnnotationLevel(effectiveAnnotation) }
    }

    // 批注保存：载入完成后才写盘（否则会用空文档覆盖已有批注）；全清时删除文件。
    LaunchedEffect(annotationDoc, annotationLoaded, entry.id) {
        if (!annotationLoaded) return@LaunchedEffect
        val doc = annotationDoc
        annotationSaveFailed = !withContext(Dispatchers.Default) {
            if (doc.strokes.isEmpty()) annotationStore.clear(entry.id) else annotationStore.save(doc)
        }
    }

    // 视口层 ↔ 覆盖层的同步：这里接收从覆盖层来的事件（落笔/抬笔的交互状态变化）。
    DisposableEffect(syncBridge, entry.id) {
        syncBridge.setViewportListener { event ->
            if (event == AnnotationSyncEvent.MODE_SWITCH) pointerActive = !pointerActive
        }
        onDispose { syncBridge.setViewportListener(null) }
    }

    // 翻页/切模式也通知覆盖层（它会作废尚未抬笔的半截笔画）。
    LaunchedEffect(pageIndex) {
        syncBridge.notifyFromViewport(AnnotationSyncEvent.PAGE_TURN)
        // 翻页后另起一次批注上下文：不让上一页的撤销快照把当前页改回去，也把输入切回笔。
        if (annotationMode) {
            annotationHistory = AnnotationHistory()
            annotationTool = AnnotationTool.PEN
        }
    }
    // R18：翻页即记下这一首的阅读位置；document 换了（改标注重排）但页号没变不重复写。
    LaunchedEffect(pageIndex, document, entry.id) {
        val currentDocument = document ?: return@LaunchedEffect
        val valid = pageIndex.coerceIn(0, (currentDocument.pageCount - 1).coerceAtLeast(0))
        if (valid != pageIndex) {
            pageIndex = valid
            halfTurnAfter = false
            return@LaunchedEffect
        }
        val saved = decodeReaderPositions(settings.loadReaderPositions())
        if (saved[entry.id] == valid) return@LaunchedEffect
        settings.saveReaderPositions(
            encodeReaderPositions(putReaderPosition(saved, entry.id, valid, currentDocument.pageCount)),
        )
    }
    LaunchedEffect(annotationMode, performanceMode) {
        syncBridge.notifyFromViewport(AnnotationSyncEvent.MODE_SWITCH)
    }

    // R34 伴奏音频装载：只认本机导入的那份文件；源文件被清掉就同时去掉死关联。
    LaunchedEffect(entry.id, audioTrack?.displayName, audioTrackGeneration) {
        audioTrackPlaying = false
        audioTrackLoaded = false
        audioTrackError = null
        audioTrackPositionMs = 0
        audioTrackEnded = false
        audioTrackDurationMs = 0
        trackAudio = null
        val pending = audioTrack ?: return@LaunchedEffect
        val path = scoreAudioTrackPath(entry.id)
        if (path == null) {
            replaceScoreAudioTrack(null)
            audioTrackMessage = "音频文件已不在本机，已移出关联"
            return@LaunchedEffect
        }
        val created = createPlaybackAudio()
        if (created.loadFile(path)) {
            created.rate = AUDIO_TRACK_RATES[audioTrackRateIndex]
            trackAudio = created
            audioTrackLoaded = true
            audioTrackDurationMs = (created.durationSeconds * 1000.0).roundToInt().coerceAtLeast(0)
        } else {
            created.release()
            audioTrackError = "这段音频读不出来，可能格式不受支持或文件已损坏。"
        }
    }
    // R146：重启或回到看谱时，页码可能已经恢复到录过翻页点的第 N 页，但伴奏装载
    // 后总是从 0:00 起——用户点「播放伴奏」会从第 1 页的音频开始，画面却留在第 N 页，
    // 直到越过下一条翻页点才突然跳页（页内的前奏被跳掉）。只要伴奏此刻不在当前页，
    // 就把它对齐到这一页的起点；暂停在页中的位置不动，播放/录制/自然播完也不抢时钟。
    LaunchedEffect(
        audioTrackLoaded,
        trackAudio,
        document?.pageCount,
        audioTrack?.turnPoints,
        pageIndex,
    ) {
        if (!audioTrackLoaded || audioTrackPlaying || audioTrackRecording || audioTrackEnded) {
            return@LaunchedEffect
        }
        val audio = trackAudio ?: return@LaunchedEffect
        val doc = document ?: return@LaunchedEffect
        val current = audioTrack ?: return@LaunchedEffect
        val cue = audioSeekMsForPage(
            current.turnPoints,
            pageIndex,
            doc.pageCount,
            audioTrackDurationMs,
        ) ?: return@LaunchedEffect
        val nowMs = (audio.positionSeconds * 1000.0).roundToInt().coerceAtLeast(0)
        if (audioPageAtSeekTime(current.turnPoints, nowMs, doc.pageCount) != pageIndex) {
            audio.seekTo(cue / 1000.0)
            audioTrackPositionMs = cue
        }
    }
    DisposableEffect(trackAudio) {
        val current = trackAudio
        onDispose { current?.release() }
    }

    // 记录翻页：翻到更靠后的页时，把此刻的音频时钟记到那一页；回翻/重复不覆盖。
    LaunchedEffect(pageIndex, audioTrackRecording, trackAudio) {
        if (!audioTrackRecording) return@LaunchedEffect
        val audio = trackAudio ?: return@LaunchedEffect
        val current = audioTrack ?: return@LaunchedEffect
        val doc = document ?: return@LaunchedEffect
        val nowMs = (audio.positionSeconds * 1000.0).roundToInt().coerceAtLeast(0)
        audioTrackPositionMs = nowMs
        val next = recordAudioTurnPoint(current.turnPoints, pageIndex, nowMs, doc.pageCount)
        if (next != current.turnPoints) {
            replaceScoreAudioTrack(current.copy(turnPoints = next))
        }
    }

    // 伴奏时钟：播放时逐帧读平台时钟，不按帧数累加。到翻页点向前翻；到末尾收表。
    LaunchedEffect(trackAudio, audioTrackPlaying) {
        val audio = trackAudio ?: return@LaunchedEffect
        if (!audioTrackPlaying) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            if (!audio.isPlaying) {
                audioTrackPlaying = false
                audioTrackEnded = true
                audioTrackPositionMs = audioTrackDurationMs
                val wasRecording = audioTrackRecording
                if (wasRecording) {
                    audioTrackRecording = false
                    audioTrackPanelVisible = true
                    audioTrackMessage = "伴奏播放结束，已保存翻到的页"
                } else {
                    audioTrackMessage = "伴奏播放结束"
                }
                break
            }
            val nowMs = (audio.positionSeconds * 1000.0).roundToInt().coerceAtLeast(0)
            if (kotlin.math.abs(nowMs - audioTrackPositionMs) >= 100) {
                audioTrackPositionMs = nowMs
            }
            if (!audioTrackRecording) {
                val doc = document
                val current = audioTrack
                if (doc != null && current != null) {
                    val target = audioReplayTarget(current.turnPoints, nowMs, doc.pageCount, pageIndex)
                    if (target != null) {
                        pageIndex = target
                        halfTurnAfter = false
                        readerNotice = "伴奏跟页：第 ${target + 1} 页"
                    }
                }
            }
        }
    }

    // 音频准备（T-0401）：整首合成成 WAV 后在后台装入平台播放器；不卡主线程。
    // 指法编辑会替换 document（重建排版），但播放表是同一实例，所以用 playback 作 key：
    // 改指法不会重合成音频、不会打断正在播放的练习。
    LaunchedEffect(document?.playback) {
        val doc = document ?: return@LaunchedEffect
        try {
            val wav = withContext(Dispatchers.Default) { PlaybackAudioSynth.synthesizeWav(doc.playback) }
            val p = PlaybackPlayer(doc.playback, createPlaybackAudio())
            if (p.loadWav(wav)) {
                player = p
                audioReady = true
            } else {
                audioError = "音频设备不可用"
                p.release()
            }
        } catch (t: Throwable) {
            audioError = "音频初始化失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
        }
    }

    DisposableEffect(player) {
        // 必须捕获当前值：player 是状态属性，onDispose 执行时它可能已经指向新实例，
        // 直接读 player?.release() 会把刚创建好的播放器释放掉（实测音频队列立刻被销毁）。
        val current = player
        onDispose { current?.release() }
    }

    // R19：新装入（或换曲）的播放器套用设置里的默认速度/循环；本页循环在翻页后换成新页区间。
    // 也顺带修了一个旧缺口：默认速度和默认循环以前只写进状态与设置页，没有交给新播放器。
    LaunchedEffect(player, document, loopMode, pageIndex) {
        val p = player ?: return@LaunchedEffect
        val d = document ?: return@LaunchedEffect
        applyReaderPlaybackSettings(p, d.playback, d.cursorPages, pageIndex, loopMode, currentRate)
    }

    // 实时校准（T-0508）：进入模式且曲子装载完成后创建控制器；离开/换曲时释放采集。
    // 控制器持有时间轴，界面只通过 practiceState 读快照（F-04 的边界不变）。
    LaunchedEffect(practiceMode, document, editHost) {
        if (practiceMode && practiceController == null) {
            val host = editHost
            val doc = document
            if (host != null && doc != null) {
                // R68：从当前页最早的发声音符起截出剩余演奏顺序。开始后光标用切片内的
                // 0 起序号，画谱/翻页时再加回 docLinearIndexOffset 才是原谱的线性序号。
                val scope = practiceTimelineFromPage(
                    timeline = host.practiceTimeline(),
                    cursorPages = doc.cursorPages,
                    pageIndex = pageIndex,
                )
                val created = PracticeController(
                    platform = practiceAudioCaptureForAcceptance ?: createPlatformAudioCapture(),
                    timeline = scope.timeline,
                    docLinearIndexOffset = scope.sourceStartIndex,
                    startPageNumber = scope.startPageIndex + 1,
                    secondsPerTickHint = doc.secondsPerTickHint,
                    initialStrictness = practiceStrictness,
                )
                practiceController = created
                practiceState = created.snapshot()
            }
        }
    }

    DisposableEffect(practiceController) {
        val current = practiceController
        onDispose { current?.release() }
    }

    // 面板状态轮询（60 ms）：实时计数可以慢一点；谱面光标在绘制时按帧直接读控制器。
    LaunchedEffect(practiceMode, practiceController) {
        val current = practiceController ?: return@LaunchedEffect
        while (practiceMode) {
            practiceState = current.snapshot()
            delay(60)
        }
    }

    // 练习帧循环：每帧刷新一次重绘计数，并在光标换页时自动翻页。
    LaunchedEffect(practiceMode, practiceController, document) {
        val current = practiceController ?: return@LaunchedEffect
        val doc = document ?: return@LaunchedEffect
        while (practiceMode) {
            withFrameNanos { }
            val live = current.live()
            if (live.active && !live.finished) frameTick.value += 1
            val index = live.cursorLinearIndex
            if (index != null) {
                // R68：live 的 linearIndex 属于「从当前页起」的切片；回到原谱要加回偏移。
                val page = doc.cursorPageOf(index + current.docLinearIndexOffset)
                if (page != null && page != pageIndex) {
                    pageIndex = page
                    halfTurnAfter = false
                }
            }
        }
    }

    // --autoplay 只给无头验收用；autoContinuePlayback 是曲目单自然播完后的一首。
    // 两者都在新播放器装入后只起播一次，且走同一套「从当前页开始 + 当前速度/循环」入口。
    var autoStarted by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(player, autoplay, autoContinuePlayback, document) {
        val p = player ?: return@LaunchedEffect
        val d = document ?: return@LaunchedEffect
        // 跨项换曲的同一帧里，旧的 player/document 可能还在；等新条目真正装载完再起播。
        if (d.entry.id != entry.id) return@LaunchedEffect
        if ((autoplay || autoContinuePlayback) && !autoStarted) {
            autoStarted = true
            if (startReaderPlayback(p, d.playback, d.cursorPages, pageIndex, loopMode, currentRate)) {
                playing = true
                if (autoContinuePlayback) readerNotice = "已续播：《$displayTitle》"
            }
        }
    }

    val latestLoopMode by rememberUpdatedState(loopMode)
    val latestPlaybackRun by rememberUpdatedState(setlistRun)
    val latestContinuePlaybackByEnd by rememberUpdatedState(onContinuePlaybackToMember)

    // 帧循环只做两件事：刷新帧计数（驱动重绘）与自动翻页。
    // 光标位置在 Canvas 绘制时直接从音频时钟读，不在这里写状态，所以不会越走越偏。
    LaunchedEffect(player, playing) {
        val p = player ?: return@LaunchedEffect
        if (!playing) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val index = p.update()
            frameTick.value += 1
            currentRate = p.rate
            val doc = document
            val page = doc?.cursorPageOf(index)
            if (doc != null && page != null && page != pageIndex) {
                // R19：实测 AVAudioPlayer 刚起播时会先回报比 seek 目标低约 30 ms 的时钟；
                // 从第 2 页 15.000 s 起播的第一帧读到的 14.971 s 仍对应第 1 页末条事件，
                // 若立刻按它翻页就会把本页循环改写成上一页并跳回曲首。进入本页开头这一小段
                // 暂不自动翻页，等时钟正常越过边界后光标映射自然就是本页。R145：整曲循环
                // 从末页绕回 0 秒时位置同样早于当前页起点，但离起点很远，不能当抖动吞掉。
                val span = pagePlaybackSpan(doc.playback, doc.cursorPages, pageIndex)
                if (readerPlaybackShouldFollowPage(page, pageIndex, span, p.positionSeconds)) {
                    pageIndex = page
                    halfTurnAfter = false
                }
            }
            if (!p.isPlaying) {
                playing = false
                if (p.state == PlaybackState.ENDED) {
                    val run = latestPlaybackRun
                    when (readerPlaybackEndAction(latestLoopMode, run?.nextId)) {
                        ReaderPlaybackEndAction.CONTINUE_NEXT_SCORE -> {
                            val nextId = run?.nextId
                            if (nextId != null) {
                                latestContinuePlaybackByEnd(nextId, p.rate)
                            }
                        }
                        ReaderPlaybackEndAction.NEXT_ORIGINAL_NEEDS_MANUAL_TURN -> {
                            readerNotice = "下一首是原谱，请手动翻页"
                        }
                        ReaderPlaybackEndAction.STOP -> Unit
                    }
                }
                break
            }
        }
    }

    val loaded = document
    if (performanceMode && loaded != null) {
        PerformanceScreen(
            entry = entry,
            performance = loaded.performance,
            initialLocked = initialPerformanceLocked,
            metronomeRunning = metronomeRunning,
            showTabRhythm = showTabRhythm,
            keepAwakeEnabled = keepAwakeEnabled,
            onOpenTuner = { onOpenTuner(loaded.tunerTuning) },
            onOpenMetronome = { onOpenMetronome(loaded.metronomeScoreStart) },
            onExit = { performanceMode = false },
        )
        return
    }

    // R20：普通看谱也能用蓝牙翻页踏板/外接键盘。共用宿主的按键入口，但读谱时
    // NEXT/PREVIOUS 翻页（不是翻演奏模式的行）；浮层/批注/编辑/校准/演奏打开时
    // 不接管按键，避免在用户操作别处时暗地翻页。已在首/末页仍吞掉翻页键，不让它
    // 漏给系统。旧 effect 的 onDispose 只清自己的 owner，不会清掉演奏模式的注册。
    val readerPedalActive = readerGesturesEnabled && loaded != null && !loading
    val readerPedalOwner = remember(entry.id) { Any() }
    val latestTurnReaderPage by rememberUpdatedState(turnReaderPage)
    DisposableEffect(readerPedalActive, entry.id) {
        if (readerPedalActive) {
            PerformanceKeyHub.install(readerPedalOwner) { action ->
                val tapZone = when (action) {
                    PedalAction.NEXT -> ReaderTapZone.NEXT_PAGE
                    PedalAction.PREVIOUS -> ReaderTapZone.PREVIOUS_PAGE
                    PedalAction.TOGGLE_PAUSE -> null
                }
                if (document == null || tapZone == null) {
                    false
                } else {
                    // R32：与点按/轻扫共用同一个翻页入口，半页、单页、跨曲三种边界
                    // 不再各算一套；这个 effect 不会因为页号变化重启，所以读最新闭包。
                    latestTurnReaderPage(tapZone)
                    // 曲目单的首/末边界也吞掉翻页键，不让它漏给系统。
                    true
                }
            }
        }
        onDispose { PerformanceKeyHub.clear(readerPedalOwner) }
    }

    // ── 指法编辑模式的装配（T-0305 集成） ─────────────────────────────────────
    // 下面所有会碰 FingeringEditSession / 重排布局的调用都放进 Dispatchers.Default；
    // Compose 里只写状态。editBusy 用来串行化一次编辑（避免两次点击同时改会话）。
    fun exitPractice() {
        if (!practiceMode && practiceController == null) return
        practiceMode = false
        practiceController?.release()
        practiceController = null
        practiceState = null
    }

    fun togglePractice() {
        if (practiceMode) {
            exitPractice()
            return
        }
        // 进实时校准前收起编辑/批注并暂停整页播放：三套谱面交互与时钟不能同时跑。
        pauseTrackAudio()
        exitPractice()
        editMode = false
        annotationMode = false
        pointerActive = false
        pauseSynthesizedPlayback()
        practiceMode = true
    }

    fun toggleEditMode() {
        val next = !editMode
        editMode = next
        editDragPreview = null
        if (!next) return
        // 编辑和手写批注互斥：笔在谱面上画会挡住/误触编辑行，进编辑就收起批注。
        pauseTrackAudio()
        pauseSynthesizedPlayback()
        exitPractice()
        annotationMode = false
        pointerActive = false
        editMessage = null
        editMessageIsError = false
        val host = editHost
        if (host == null || !host.canEdit) {
            // 完全没有可编辑音时不进入空编辑态（旧路径会停在无底栏、无返回的页面）。
            editMode = false
            editRows = host?.rows() ?: emptyList()
            editSelectedId = null
            editOptions = emptyList()
            readerNotice = "这本书现在没有可改的指法；请先在「校对」里处理识别结果。"
            return
        }
        // R138 / A-B01：缺指法的音不在可改列表里；其余音照常可改。说清楚哪些改不了，
        // 用户才不会以为整个入口坏了。
        val missing = host.document.partialFingeringNoteCount
        if (missing > 0) {
            editMessage = "还有 $missing 个音暂时没有指法；这些音要先到「校对」里处理，其余音现在仍可改。"
        }
        val currentPage = pageIndex
        val remembered = editSelectedId
        scope.launch {
            val snapshot = withContext(Dispatchers.Default) {
                val rows = host.rows()
                val selected = editSelectionForPage(
                    rows = rows,
                    rememberedNoteId = remembered,
                    currentPage = currentPage,
                    pageOf = host::pageForNote,
                )
                EditPanelSnapshot(
                    rows = rows,
                    selectedNoteId = selected,
                    options = selected?.let { host.optionsFor(it) } ?: emptyList(),
                )
            }
            editRows = snapshot.rows
            editSelectedId = snapshot.selectedNoteId
            editOptions = snapshot.options
            snapshot.selectedNoteId?.let { revealEditNote(it) }
        }
    }

    fun selectEditNote(noteId: String, revealInPage: Boolean = true) {
        if (editBusy) return
        val sameNote = editSelectedId == noteId
        editSelectedId = noteId
        editDragPreview = null
        editMessage = null
        editMessageIsError = false
        val host = editHost
        if (host == null) {
            editOptions = emptyList()
            return
        }
        // 换音时先清掉上一音的选项，避免底栏一帧里拿旧选项判断新音的拖动范围。
        if (!sameNote) editOptions = emptyList()
        if (revealInPage) revealEditNote(noteId)
        scope.launch {
            val options = withContext(Dispatchers.Default) { host.optionsFor(noteId) }
            // 快速连点时只采用最后一次选中音的结果。
            if (editSelectedId == noteId) editOptions = options
        }
    }

    fun applyEditOption(noteId: String, option: FingeringEditOptionView) {
        val host = editHost ?: return
        if (editBusy) return
        editSelectedId = noteId
        editDragPreview = null
        editMessage = null
        editMessageIsError = false
        editBusy = true
        scope.launch {
            try {
                val applied = withContext(Dispatchers.Default) {
                    val outcome = host.applyFingering(
                        noteId = noteId,
                        stringNumber = option.stringNumber,
                        fret = option.fret,
                        leftFinger = option.leftFinger,
                    )
                    EditAppliedState(
                        outcome = outcome,
                        document = host.document,
                        rows = host.rows(),
                        options = host.optionsFor(noteId),
                    )
                }
                val (text, isError) = editMessageFor(applied.outcome)
                // T-0602：手动修改率——分子是此刻用户改过的音数，分母是指法条数。
                val appliedOutcome = applied.outcome
                AppTelemetry.recordFingeringEdit(
                    action = if (appliedOutcome is FingeringEditResult.Applied) "apply" else "rejected",
                    editedNotes = host.userModifiedCount(),
                    assignmentCount = host.assignmentCount(),
                    scoreSession = scoreSession,
                    neighborsRecomputed = (appliedOutcome as? FingeringEditResult.Applied)?.neighborsRecomputed,
                )
                // 新排版替换旧排版（页面、演奏模式与 cursor 映射一起更新）。
                document = applied.document
                editRows = applied.rows
                editOptions = applied.options
                editMessage = text
                editMessageIsError = isError
                editCanUndo = host.canUndo()
                editCanRedo = host.canRedo()
            } finally {
                editBusy = false
            }
        }
    }

    /**
     * R108：在底栏的「右手」小弹框里点选 p/i/m/a。
     *
     * 只改这个音的右手手指，不换弦品；成功后重排谱面并记入同一条指法操作日志，
     * 因此撤销/重做、保存重开与导出仍走原来的唯一路径。
     */
    fun applyEditRightFinger(noteId: String, finger: String) {
        val host = editHost ?: return
        if (editBusy) return
        editSelectedId = noteId
        editDragPreview = null
        editMessage = null
        editMessageIsError = false
        editBusy = true
        scope.launch {
            try {
                val applied = withContext(Dispatchers.Default) {
                    val outcome = host.applyRightFinger(noteId, finger)
                    EditAppliedState(
                        outcome = outcome,
                        document = host.document,
                        rows = host.rows(),
                        options = host.optionsFor(noteId),
                    )
                }
                document = applied.document
                editRows = applied.rows
                editOptions = applied.options
                val outcome = applied.outcome
                if (outcome is FingeringEditResult.Applied) {
                    editMessage = "右手改为 $finger"
                    editMessageIsError = false
                } else {
                    val (text, isError) = editMessageFor(outcome)
                    editMessage = text
                    editMessageIsError = isError
                }
                editCanUndo = host.canUndo()
                editCanRedo = host.canRedo()
            } finally {
                editBusy = false
            }
        }
    }

    /**
     * R104：按在某个音符头/六线谱数字上时，读取这个音可换的弦品位置。
     * 这是只读的候选查询，不写会话、不改乐谱；真正落地只在松手时走 [applyEditOption]。
     */
    fun editDragModelAtLinear(linearIndex: Int): FingeringDragModel? {
        val host = editHost ?: return null
        val noteId = host.editableNoteIdAtLinearIndex(linearIndex) ?: return null
        return fingeringDragModel(noteId, host.optionsFor(noteId))
    }

    /**
     * R104：拖动中只更新预览与底栏上下文，不改乐谱也不写撤销历史。
     * 拖的是刚手指按下但还没选中的音时也顺手把它选中，松手/取消后由正常状态接管。
     */
    fun previewEditDrag(model: FingeringDragModel, option: FingeringEditOptionView?) {
        if (editBusy) {
            editDragPreview = null
            return
        }
        if (option == null) {
            editDragPreview = null
            return
        }
        if (editSelectedId != model.noteId) {
            editSelectedId = model.noteId
            editOptions = model.positions.flatMap { it.options }
            editMessage = null
            editMessageIsError = false
        }
        editDragPreview = option
    }

    fun toggleEditLock(noteId: String) {
        val host = editHost ?: return
        if (editBusy) return
        editDragPreview = null
        editBusy = true
        scope.launch {
            try {
                val state = withContext(Dispatchers.Default) {
                    val locked = host.toggleLock(noteId)
                    EditLockedState(
                        locked = locked,
                        rows = host.rows(),
                        options = host.optionsFor(noteId),
                    )
                }
                editRows = state.rows
                editOptions = state.options
                editCanUndo = host.canUndo()
                editCanRedo = host.canRedo()
                if (state.locked == null) {
                    editMessage = "这个音暂时不能固定，请再试一次"
                    editMessageIsError = true
                } else {
                    editMessage = if (state.locked) {
                        "已固定：之后再改别的音，这一处不变"
                    } else {
                        "已取消固定：之后再改别的音，这一处可能跟着变"
                    }
                    editMessageIsError = false
                    AppTelemetry.recordFingeringEdit(
                        action = if (state.locked) "lock" else "unlock",
                        editedNotes = host.userModifiedCount(),
                        assignmentCount = host.assignmentCount(),
                        scoreSession = scoreSession,
                    )
                }
            } finally {
                editBusy = false
            }
        }
    }

    /**
     * R102：撤销 / 重做指法编辑会话里的最近一次成功操作。
     *
     * 宿主用同一份自动解与同一顺序重建相邻音的重算结果，所以撤销一次改弦换品会连同
     * 被它带动的邻音一起回到改前；撤销一次固定只恢复「是否固定」，不动指法本身。
     * 结果回主线程一次性替换 document/行/候选，不把半截状态画出来。
     */
    fun stepEditHistory(undo: Boolean) {
        val host = editHost ?: return
        if (editBusy) return
        editDragPreview = null
        editBusy = true
        scope.launch {
            try {
                val state = withContext(Dispatchers.Default) {
                    val op = if (undo) host.undoLastEdit() else host.redoLastEdit()
                    if (op == null) {
                        null
                    } else {
                        val rows = host.rows()
                        val selected = editSelectedId?.takeIf { id -> rows.any { it.noteId == id } }
                            ?: rows.firstOrNull()?.noteId
                        EditHistoryState(
                            document = host.document,
                            rows = rows,
                            selectedNoteId = selected,
                            options = selected?.let { host.optionsFor(it) } ?: emptyList(),
                            canUndo = host.canUndo(),
                            canRedo = host.canRedo(),
                        )
                    }
                }
                if (state == null) {
                    editMessage = if (undo) "没有可以撤销的修改" else "没有可以重做的修改"
                    editMessageIsError = true
                    editCanUndo = host.canUndo()
                    editCanRedo = host.canRedo()
                    return@launch
                }
                document = state.document
                editRows = state.rows
                editSelectedId = state.selectedNoteId
                editOptions = state.options
                editCanUndo = state.canUndo
                editCanRedo = state.canRedo
                editMessage = if (undo) "已撤销上一次改动" else "已重做上一次改动"
                editMessageIsError = false
                pageIndex = pageIndex.coerceIn(0, (state.document.pageCount - 1).coerceAtLeast(0))
                halfTurnAfter = false
            } finally {
                editBusy = false
            }
        }
    }

    // ── R49：指法修改的保存与「未保存」保护 ──────────────────────────────────
    //
    // 指法编辑会话是纯内存的。主按钮「保存指法」把本会话成功的操作序列写进本机
    // （按谱 id 存），重开这首谱时按原顺序重放；离开看谱页或点「完成」前若还有
    // 未保存的修改，先问清楚，而不是默默丢掉。
    fun saveFingeringEdits(): Boolean {
        val host = editHost ?: return false
        val ops = host.editLog()
        val stored = if (ops.isEmpty()) null else encodeFingeringEditLog(ops)
        val ok = settings.saveFingeringEditLog(entry.id, stored)
        if (ok) {
            // 保存提交的是此刻这一条历史；旧的「重做」分支不能再覆盖它。
            host.discardRedoHistory()
            editSavedLog = ops
            editCanUndo = host.canUndo()
            editCanRedo = host.canRedo()
            editMessage = "已保存：重开这首谱仍会用你的指法"
            editMessageIsError = false
        } else {
            editMessage = "指法没保存成功，请再试一次"
            editMessageIsError = true
        }
        return ok
    }

    // ── R51 / R134：恢复自动指法 ────────────────────────────────────────────
    // 保存后想从头再试时，只逐音改回非常费事。这里先问清楚，再把本机记录清掉、
    // 并清掉校对页写进 MusicXML 的 USER 按法，从更新后的谱面重开自动解并重建排版；
    // 清完不是「未保存」。
    fun resetFingeringEditsToAuto() {
        val host = editHost ?: return
        editResetAsk = false
        if (editBusy) return
        editDragPreview = null
        editBusy = true
        val selectedBefore = editSelectedId
        val proofreadingCount = host.proofreadingUserFingeringCount
        scope.launch {
            try {
                val reset = withContext(Dispatchers.Default) {
                    val cleared = settings.saveFingeringEditLog(entry.id, null)
                    if (!cleared) return@withContext null
                    // R134：校对页保存的 USER 按法写进了 MusicXML；只重开当前编辑会话
                    // 会让它继续当基线，重开/再进校对又回来。先把它从页缓存/整本/曲库
                    // 的落盘处一并清掉，再从更新后的谱面装载真正由求解器选出的按法。
                    val linkedBookOriginal = linkedOriginal?.takeIf {
                        entry.id in it.linkedScoreIds
                    }
                    val originalId = linkedBookOriginal?.id
                    val originalPageCount = linkedBookOriginal?.pageCount ?: 0
                    val bookTitle = library.readScore(entry.id)?.meta?.title
                    val proofreadingCleared = clearProofreadingUserFingeringsInLibrary(
                        library = library,
                        scoreId = entry.id,
                        originalId = originalId,
                        originalPageCount = originalPageCount,
                        title = bookTitle,
                    ) ?: return@withContext null
                    val freshHost = if (proofreadingCleared) {
                        val freshBytes = library.readBytes(entry) ?: return@withContext null
                        runCatching {
                            ScoreDocumentBuilder.buildEditHost(
                                entry = entry,
                                bytes = freshBytes,
                                annotation = effectiveAnnotation,
                                fingeringCache = library.fingeringCacheHandle(entry.id),
                            )
                        }.getOrNull() ?: return@withContext null
                    } else {
                        if (!host.resetFingeringEdits()) return@withContext null
                        host
                    }
                    val rows = freshHost.rows()
                    val selected = selectedBefore?.takeIf { id -> rows.any { it.noteId == id } }
                    EditResetState(
                        host = freshHost,
                        document = freshHost.document,
                        rows = rows,
                        selectedNoteId = selected,
                        options = selected?.let { freshHost.optionsFor(it) }.orEmpty(),
                        clearedProofreadingFingerings = if (proofreadingCleared) proofreadingCount else 0,
                    )
                }
                if (reset == null) {
                    editMessage = "没能恢复自动指法，请再试一次"
                    editMessageIsError = true
                    return@launch
                }
                editHost = reset.host
                document = reset.document
                editRows = reset.rows
                editSelectedId = reset.selectedNoteId
                editOptions = reset.options
                editSavedLog = emptyList()
                editCanUndo = false
                editCanRedo = false
                editMessage = if (reset.clearedProofreadingFingerings > 0) {
                    "已恢复自动指法，校对时保存的 ${reset.clearedProofreadingFingerings} 个按法也一起清掉了"
                } else {
                    "已恢复自动指法，重开这首谱仍会用软件选的按法"
                }
                editMessageIsError = false
                pageIndex = pageIndex.coerceIn(0, (reset.document.pageCount - 1).coerceAtLeast(0))
                halfTurnAfter = false
            } finally {
                editBusy = false
            }
        }
    }

    fun exitEditMode() {
        editMode = false
        editDragPreview = null
        editLeaveAsk = null
        editResetAsk = false
        chromeVisible = true
    }

    fun requestFinishEdit() {
        if (editDirty) {
            editLeaveAsk = EditLeaveTarget.FINISH
        } else {
            exitEditMode()
        }
    }

    fun requestReaderBack() {
        // 即使已经从编辑切到别的模式，只要指法还有未保存的修改，离开看谱页前仍要问。
        if (editDirty) {
            editLeaveAsk = EditLeaveTarget.BACK
        } else {
            onBack()
        }
    }

    // R36：松手才 seek。进度条和播放器共用同一个毫秒位置，所以先把音频时钟、
    // 面板上的时间与谱面页码一次对齐，再停在这个时刻；下一次点播放会从这里接。
    fun seekAudioTrack(toMs: Int) {
        val audio = trackAudio ?: return
        if (!audioTrackLoaded || audioTrackError != null) return
        audioTrackRecording = false
        pauseTrackAudio()
        audioTrackEnded = false
        val target = toMs.coerceIn(0, audioTrackDurationMs)
        audio.seekTo(target / 1000.0)
        audioTrackPositionMs = target
        val doc = document
        val current = audioTrack
        val seekPage = if (doc != null && current != null) {
            audioPageAtSeekTime(current.turnPoints, target, doc.pageCount)
        } else {
            null
        }
        if (seekPage != null) {
            pageIndex = seekPage
            halfTurnAfter = false
            audioTrackMessage = "已跳到 ${audioTrackClock(target)} · 第 ${seekPage + 1} 页"
        } else {
            audioTrackMessage = "已跳到 ${audioTrackClock(target)}"
        }
    }

    fun startAudioTrack(fromStart: Boolean) {
        val audio = trackAudio ?: return
        if (!audioTrackLoaded || audioTrackError != null) return
        // R99：停在没记过翻页点的页时不能从旧时刻恢复播放，否则下一帧自动跟页
        // 会马上把画面拉回旧页（手动跳页的同一问题）。先请用户回到有点的页或补记。
        if (!fromStart && !audioTrackEnded) {
            val currentDoc = document
            val currentTrack = audioTrack
            if (currentDoc != null && currentTrack != null &&
                audioTrackHasPageCues(currentTrack.turnPoints, currentDoc.pageCount) &&
                audioSeekMsForPage(
                    currentTrack.turnPoints,
                    pageIndex,
                    currentDoc.pageCount,
                    audioTrackDurationMs,
                ) == null
            ) {
                audioTrackMessage = "第 ${pageIndex + 1} 页没有伴奏翻页点，无法从这里播放"
                readerNotice = audioTrackMessage
                return
            }
        }
        halfTurnAfter = false
        if (fromStart || audioTrackEnded) {
            audio.seekTo(0.0)
            audioTrackPositionMs = 0
            audioTrackEnded = false
            pageIndex = 0
            halfTurnAfter = false
        }
        if (player?.isPlaying == true) {
            player?.pause()
            playing = false
        }
        audio.rate = AUDIO_TRACK_RATES[audioTrackRateIndex]
        if (audio.play()) {
            audioTrackPlaying = true
            audioTrackMiniVisible = true
            audioTrackPanelVisible = false
            audioTrackMessage = null
        } else {
            audioTrackError = "无法播放这段音频。"
        }
    }

    fun startAudioTrackRecording() {
        val audio = trackAudio ?: return
        if (!audioTrackLoaded) return
        if (player?.isPlaying == true) {
            player?.pause()
            playing = false
        }
        exitPractice()
        editMode = false
        annotationMode = false
        pointerActive = false
        audioTrackMessage = null
        audioTrackMiniVisible = false
        audioTrackPanelVisible = false
        toolsVisible = false
        displayOptionsVisible = false
        bookmarksVisible = false
        chromeVisible = false
        halfTurnAfter = false
        pageIndex = 0
        val current = audioTrack ?: return
        replaceScoreAudioTrack(current.copy(turnPoints = listOf(AudioTurnPoint(0, 0))))
        audio.seekTo(0.0)
        audio.rate = AUDIO_TRACK_RATES[audioTrackRateIndex]
        audioTrackPositionMs = 0
        audioTrackEnded = false
        if (audio.play()) {
            audioTrackPlaying = true
            audioTrackRecording = true
        } else {
            audioTrackRecording = false
            audioTrackPanelVisible = true
            audioTrackError = "无法播放这段音频。"
        }
    }

    fun finishAudioTrackRecording() {
        trackAudio?.pause()
        audioTrackPlaying = false
        audioTrackRecording = false
        audioTrackPositionMs = ((trackAudio?.positionSeconds ?: 0.0) * 1000.0).roundToInt()
            .coerceAtLeast(0)
        audioTrackPanelVisible = true
        val saved = audioTrack?.turnPoints?.count { it.pageIndex > 0 } ?: 0
        audioTrackMessage = if (saved > 0) {
            "已保存 $saved 个翻页点。"
        } else {
            "还没有翻到下一页，没有记录翻页点。"
        }
    }

    fun openAudioTrackPanel() {
        if (audioTrackPlaying) pauseTrackAudio()
        audioTrackMessage = null
        audioTrackMiniVisible = false
        audioTrackPanelVisible = true
    }

    fun chooseAudioTrack() {
        if (!scoreAudioPickSupported) return
        pickScoreAudioTrack(entry.id) { pickedName ->
            if (pickedName != null) {
                audioTrackError = null
                audioTrackMessage = null
                audioTrackMiniVisible = false
                audioTrackPanelVisible = true
                replaceScoreAudioTrack(ScoreAudioTrack(displayName = pickedName))
                audioTrackGeneration += 1
            }
        }
    }

    // R49：未保存的指法确认要盖在整个看谱页之上，所以外层用 Box 叠一层。
    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        if (chromeVisible) {
            ReaderTopBar(
                title = displayTitle,
                pageLabel = document?.let {
                    readerHalfTurnPageLabel(pageIndex, it.pageCount, halfTurnShowing)
                },
                contextLabel = setlistRun?.contextLabel,
                tuningSummary = document?.tuningSummary,
                annotationMode = annotationMode,
                bookmarked = pageIndex in bookmarkedPages,
                metronomeRunning = metronomeRunning,
                onBack = { requestReaderBack() },
                onAnnotation = {
                    bookmarksVisible = false
                    // 批注与编辑/校准互斥：打开批注就退出它们，几个模式不抢同一块谱面。
                    val next = !annotationMode
                    if (next) {
                        pauseTrackAudio()
                        pauseSynthesizedPlayback()
                    }
                    annotationMode = next
                    annotationTool = AnnotationTool.PEN
                    annotationHistory = AnnotationHistory()
                    pointerActive = false
                    if (next) halfTurnAfter = false
                    if (next && editMode) editMode = false
                    if (next) exitPractice()
                },
                onBookmark = { toggleBookmarkAt(pageIndex) },
                onMetronome = {
                    bookmarksVisible = false
                    toolsVisible = false
                    displayOptionsVisible = false
                    pauseTrackAudio()
                    onOpenMetronome(document?.metronomeScoreStart)
                },
                onPages = { bookmarksVisible = true },
                onTools = {
                    bookmarksVisible = false
                    toolsVisible = true
                },
            )
            if (queue.jobs.isNotEmpty()) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) {
                    RecognitionQueueBar(queue = queue, onOpen = onOpenQueue)
                }
            }
        }

        val readerPageWidthLogical = document?.layout?.viewport?.width_px ?: 1032.0
        val readerPageHeightLogical = document?.layout?.viewport?.height_px ?: 1376.0
        val readerSlotWidthPx = readerPageSlotSize.width.toFloat()
        val readerSlotHeightPx = readerPageSlotSize.height.toFloat()
        val readerWholeZoom = readerWholePageZoom(
            readerSlotWidthPx,
            readerSlotHeightPx,
            readerPageWidthLogical,
            readerPageHeightLogical,
        )
        val readerActualZoom = readerActualSizeZoom(readerSlotWidthPx, readerPageWidthLogical)
        val readerZoom = readerResolveZoom(
            readerZoomMode,
            readerCustomZoom,
            readerWholeZoom,
            readerActualZoom,
        )
        // R6：页密度提到「一页四行贴满」后，顶栏/底栏出现时页槽变矮，按宽会把最后一行切掉。
        // 默认「按宽」在控件栏显示期间自动收进整页（控件收起即回到按宽）；用户自己选的
        // 整页/100%/自定义缩放不动，仍可按原样滚动。R61 的两行批注栏也占页槽，
        // 直接以 --annotation 进入即使没显顶栏也必须收进整页，否则笔画覆盖层会挡住底部。
        val readerChromeFittedZoom = readerChromeFitZoom(
            zoom = readerZoom,
            wholePageZoom = readerWholeZoom,
            mode = readerZoomMode,
            chromeVisible = (chromeVisible || annotationMode) && !editMode && !practiceMode,
        )
        val readerZoomPercent = readerDisplayPercent(readerChromeFittedZoom, readerSlotWidthPx, readerPageWidthLogical)
        fun persistReaderZoom(mode: ReaderZoomMode, customZoom: Float = readerCustomZoom) {
            val current = decodeReaderZoomPreferences(settings.loadReaderZoomPreferences())
            val next = putReaderZoomPreference(current, entry.id, mode, customZoom)
            if (next != current) {
                settings.saveReaderZoomPreferences(encodeReaderZoomPreferences(next))
            }
        }
        val applyReaderZoom: (Float) -> Unit = { requested ->
            val next = readerClampZoom(requested)
            if (next != readerCustomZoom || readerZoomMode != ReaderZoomMode.CUSTOM) {
                readerCustomZoom = next
                readerZoomMode = ReaderZoomMode.CUSTOM
                persistReaderZoom(ReaderZoomMode.CUSTOM, next)
            }
        }
        val setReaderZoomMode: (ReaderZoomMode) -> Unit = { mode ->
            if (mode != readerZoomMode) {
                readerZoomMode = mode
                persistReaderZoom(mode, readerCustomZoom)
            }
        }
        LaunchedEffect(readerChromeFittedZoom) { syncBridge.notifyFromViewport(AnnotationSyncEvent.ZOOM) }


        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val doc = document
            when {
                loading -> BasicText(
                    text = "正在排版…",
                    style = TextStyle(fontSize = 15.sp, color = MUTED),
                )
                error != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 28.dp),
                ) {
                    BasicText(
                        text = "这首谱暂时打不开",
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    BasicText(
                        text = "加载失败：$error",
                        style = TextStyle(fontSize = 15.sp, color = ERROR),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(CARD)
                                .clickable(role = Role.Button) { loadAttempt += 1 }
                                .padding(horizontal = 22.dp, vertical = 12.dp),
                        ) {
                            BasicText(
                                text = "重试",
                                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(ACCENT)
                                .clickable(role = Role.Button) { requestReaderBack() }
                                .padding(horizontal = 22.dp, vertical = 12.dp),
                        ) {
                            BasicText(
                                text = "返回曲库",
                                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ON_ACCENT),
                            )
                        }
                    }
                }
                doc != null -> {
                    // R101：当前选中音在展开时间轴里的所有序号。排版字形带的是线性
                    // 事件序号，靠它高亮本页上属于同一个音的符头与六线谱数字。
                    val selectedEditLinearIndices: Set<Int> = remember(
                        doc.layout,
                        editMode,
                        editSelectedId,
                        editHost,
                    ) {
                        if (editMode) {
                            editHost?.linearIndicesForNote(editSelectedId.orEmpty()).orEmpty()
                        } else {
                            emptySet()
                        }
                    }
                    val page: @Composable (Int) -> Unit = { pageToDraw ->
                        PagePane(
                            document = doc,
                            pageIndex = pageToDraw,
                            player = if (practiceMode) null else player,
                            frameTick = frameTick,
                            zoom = readerChromeFittedZoom,
                            onZoomChange = applyReaderZoom,
                            centerZoomRequest = readerCenterZoomRequest,
                            initialScrolls = readerScrollByPage,
                            onScrollPositionChange = { page, x, y ->
                                saveReaderPageScroll(page, x, y)
                            },
                            annotationMode = annotationMode,
                            annotationStrokes = annotationDoc.strokes,
                            penColorArgb = annotationInk.argb,
                            penWidthLogical = annotationPenWidth.logical,
                            syncBridge = syncBridge,
                            practiceLive = if (practiceMode) ({ practiceController?.live() }) else null,
                            practiceMarks = if (practiceMode) practiceState?.live?.problems.orEmpty() else emptyList(),
                            practiceTimelineOffset = if (practiceMode) {
                                practiceController?.docLinearIndexOffset ?: 0
                            } else {
                                0
                            },
                            onStrokeCommitted = { stroke ->
                                val current = annotationDoc
                                annotationHistory = annotationHistory.record(current)
                                annotationDoc = AnnotationEditing.addStroke(current, stroke)
                            },
                            annotationEraser = annotationTool == AnnotationTool.ERASER,
                            onStrokeErased = { strokeId ->
                                val current = annotationDoc
                                val next = AnnotationEditing.removeStroke(current, strokeId)
                                if (next != current) {
                                    annotationHistory = annotationHistory.record(current)
                                    annotationDoc = next
                                    readerNotice = "已擦掉 1 笔，可点「撤销」恢复"
                                }
                            },
                            showTabRhythm = showTabRhythm,
                            onTapZone = readerOnTapZone,
                            onLongPress = readerOnLongPress,
                            onSwipe = readerOnSwipe,
                            gestureEnabled = !modalOverlayOpen && !readerHelpVisible,
                            onNoteTap = if (editMode) {
                                { linearIndex ->
                                    val noteId = editHost?.editableNoteIdAtLinearIndex(linearIndex)
                                    if (noteId == null) {
                                        editMessage = "这里没有可改的指法；请点音符或六线谱上的数字。"
                                        editMessageIsError = true
                                    } else {
                                        // R103：手指点的就是眼前这一页的音；反复段落可能还有
                                        // 另一遍印在别的页，不能凭 note_id 把用户拉去别页。
                                        selectEditNote(noteId, revealInPage = false)
                                    }
                                }
                            } else {
                                null
                            },
                            selectedNoteLinearIndices = selectedEditLinearIndices,
                            // R104：按住音符或六线谱数字上下拖，一格换一处弦品位置；松手才改。
                            editDragLookup = if (editMode) {
                                { linearIndex -> editDragModelAtLinear(linearIndex) }
                            } else {
                                null
                            },
                            onEditDragPreview = if (editMode) {
                                { model, option -> previewEditDrag(model, option) }
                            } else {
                                null
                            },
                            onEditDragCommit = if (editMode) {
                                { noteId, option -> applyEditOption(noteId, option) }
                            } else {
                                null
                            },
                            editDragLabel = if (editMode) {
                                editDragPreview?.let { "松手换成 ${optionLabel(it)}" }
                            } else {
                                null
                            },
                            revealEditRequest = if (editMode) editRevealRequest else null,
                        )
                    }
                    if (practiceMode) {
                        Row(Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .onSizeChanged { readerPageSlotSize = it },
                                contentAlignment = Alignment.Center,
                            ) {
                                page(pageIndex)
                            }
                            PracticeSidePanel(
                                state = practiceState,
                                onStrictness = { value ->
                                    onSelectPracticeStrictness(value)
                                    practiceController?.setStrictness(value)
                                    practiceState = practiceController?.snapshot()
                                },
                                onStart = {
                                    val current = practiceController
                                    if (current != null) {
                                        transcriptionMessage = null
                                        transcriptionIsError = false
                                        current.setStrictness(practiceStrictness)
                                        if (current.start()) {
                                            AppTelemetry.recordPracticeStart(
                                                strictness = practiceStrictness.name,
                                                scoreSession = scoreSession,
                                            )
                                        }
                                        practiceState = current.snapshot()
                                        frameTick.value += 1
                                    }
                                },
                                onFinish = {
                                    val current = practiceController
                                    if (current != null) {
                                        val finishStarted = TimeSource.Monotonic.markNow()
                                        // T-0602：收尾同样写运行标记；异常被边界接住并记崩溃符号。
                                        val result = try {
                                            AppTelemetry.beginOperation("PracticeSession.finish")
                                            current.finish().also { AppTelemetry.endOperation() }
                                        } catch (t: Throwable) {
                                            AppTelemetry.endOperation()
                                            AppTelemetry.recordCrash(
                                                "PracticeController.finish",
                                                t,
                                                scoreSession = scoreSession,
                                            )
                                            null
                                        }
                                        practiceState = current.snapshot()
                                        if (result != null) {
                                            val summary = result.report.summary
                                            AppTelemetry.recordPracticeFinish(
                                                scoreSession = scoreSession,
                                                reportMs = finishStarted.elapsedNow().inWholeMicroseconds / 1000.0,
                                                totalNotes = summary.total_notes,
                                                judgedNotes = summary.judged_notes,
                                                correctNotes = summary.correct_notes,
                                                wrongNotes = summary.wrong_notes,
                                                missedNotes = summary.missed_notes,
                                                undeterminedNotes = summary.undetermined_notes,
                                                accuracy = summary.accuracy,
                                                ignoredErrors = result.digest.ignored_errors,
                                                correctedNotes = result.digest.corrected_notes,
                                                degraded = result.report.degradation.reason != null,
                                            )
                                        }
                                    }
                                },
                                onIgnoreLastError = {
                                    practiceController?.ignoreLastProblem()
                                    practiceState = practiceController?.snapshot()
                                },
                                transcriptionBusy = transcriptionBusy,
                                transcriptionMessage = transcriptionMessage,
                                transcriptionIsError = transcriptionIsError,
                                onExportTranscription = {
                                    val current = practiceController
                                    if (current != null && !transcriptionBusy) {
                                        transcriptionBusy = true
                                        transcriptionMessage = null
                                        transcriptionIsError = false
                                        scope.launch {
                                            try {
                                                val outcome = withContext(Dispatchers.Default) {
                                                    PracticeTranscription.exportToLibrary(
                                                        onsets = current.recordedOnsetEvents(),
                                                        pitches = current.recordedPitchResults(),
                                                        title = "转谱：" + entry.title,
                                                        library = library,
                                                    )
                                                }
                                                onScoreSaved()
                                                val report = outcome.transcription.report
                                                transcriptionMessage = buildString {
                                                    append(
                                                        "已保存到乐谱：${outcome.saved.title}" +
                                                            "（${report.measures} 小节 / ${report.acceptedNotes} 个音）",
                                                    )
                                                    if (report.needsReview) {
                                                        append("\n需要人工校对：")
                                                        append(report.reviewReasons.joinToString("；"))
                                                    } else {
                                                        append("\n这版草稿没有触发校对提示。")
                                                    }
                                                }
                                            } catch (t: Throwable) {
                                                transcriptionIsError = true
                                                transcriptionMessage =
                                                    "转谱失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
                                            } finally {
                                                transcriptionBusy = false
                                            }
                                        }
                                    }
                                },
                                onClose = { exitPractice() },
                            )
                        }
                    } else if (editMode) {
                        // R104：谱面占满整宽；底下只留「选中谁 / 怎么拖 / 保存完成」一条底栏。
                        // 右侧不再有全曲音名清单、上一音/下一音或候选按法列表。
                        Column(Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .onSizeChanged { readerPageSlotSize = it },
                                contentAlignment = Alignment.Center,
                            ) {
                                page(pageIndex)
                            }
                            if (editHost?.canEdit == true) {
                                FingeringEditBar(
                                    rows = editRows,
                                    selectedNoteId = editSelectedId,
                                    options = editOptions,
                                    message = editMessage,
                                    messageIsError = editMessageIsError,
                                    dragPreview = editDragPreview,
                                    dirty = editDirty,
                                    savedCount = editRows.count { it.isUserModified },
                                    hasSavedEdits = editSavedLog.isNotEmpty(),
                                    canUndo = editCanUndo,
                                    canRedo = editCanRedo,
                                    currentPage = pageIndex,
                                    pageCount = document?.pageCount ?: 1,
                                    onApply = { option ->
                                        editSelectedId?.let { applyEditOption(it, option) }
                                    },
                                    onToggleLock = { toggleEditLock(it) },
                                    onUndo = { if (!editBusy) stepEditHistory(undo = true) },
                                    onRedo = { if (!editBusy) stepEditHistory(undo = false) },
                                    onSave = { saveFingeringEdits() },
                                    onDone = { requestFinishEdit() },
                                    onReset = { if (!editBusy) editResetAsk = true },
                                    onApplyRightFinger = { letter ->
                                        editSelectedId?.let { applyEditRightFinger(it, letter) }
                                    },
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(PANEL_BG)
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                ) {
                                    BasicText(
                                        text = "指法编辑",
                                        style = TextStyle(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = INK,
                                        ),
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    BasicText(
                                        text = "当前曲目没有可编辑的指法。看谱、播放、演奏与批注不受影响。",
                                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { readerPageSlotSize = it },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (halfTurnShowing) {
                                ReaderHalfTurnSpread(
                                    document = doc,
                                    pageIndex = pageIndex,
                                    zoom = readerWholeZoom,
                                    annotationStrokes = annotationDoc.strokes,
                                    showTabRhythm = showTabRhythm,
                                    onTapZone = readerOnTapZone,
                                    onLongPress = readerOnLongPress,
                                    onSwipe = readerOnSwipe,
                                    split = readerHalfPageSplitFor(halfPageSplits, entry.id, pageIndex),
                                    onSplitChange = { split ->
                                        val next = putReaderHalfPageSplit(
                                            halfPageSplits,
                                            entry.id,
                                            pageIndex,
                                            split,
                                        )
                                        if (next != halfPageSplits) {
                                            halfPageSplits = next
                                            settings.saveHalfPageSplits(encodeReaderHalfPageSplits(next))
                                        }
                                    },
                                )
                            } else {
                                page(pageIndex)
                            }
                        }
                    }
                    if (displayOptionsVisible) {
                        ReaderDisplayOptionsOverlay(
                            zoomMode = readerZoomMode,
                            zoomPercent = if (halfPageTurns) {
                                readerDisplayPercent(
                                    readerWholeZoom,
                                    readerSlotWidthPx,
                                    readerPageWidthLogical,
                                )
                            } else {
                                readerZoomPercent
                            },
                            annotation = annotationLevel,
                            halfPageTurns = halfPageTurns,
                            onZoomMode = { mode -> setReaderZoomMode(mode) },
                            onZoomOut = {
                                readerCenterZoomRequest = ReaderViewportCenterZoomRequest(
                                    serial = (readerCenterZoomRequest?.serial ?: 0L) + 1L,
                                    targetZoom = readerClampZoom(readerChromeFittedZoom / READER_ZOOM_STEP),
                                )
                            },
                            onZoomIn = {
                                readerCenterZoomRequest = ReaderViewportCenterZoomRequest(
                                    serial = (readerCenterZoomRequest?.serial ?: 0L) + 1L,
                                    targetZoom = readerClampZoom(readerChromeFittedZoom * READER_ZOOM_STEP),
                                )
                            },
                            onSelectAnnotation = onChangeAnnotationLevel,
                            onToggleHalfPage = { enabled ->
                                halfPageTurns = enabled
                                settings.saveHalfPageTurns(enabled)
                                if (!enabled) halfTurnAfter = false
                            },
                            onDismiss = { displayOptionsVisible = false },
                        )
                    }
                    if (toolsVisible) {
                        ReaderToolsOverlay(
                            editMode = editMode,
                            practiceMode = practiceMode,
                            currentSpeed = currentRate,
                            loopMode = loopMode,
                            autoContinueNext = readerPlaybackEndAction(
                                loopMode,
                                setlistRun?.nextId,
                            ) == ReaderPlaybackEndAction.CONTINUE_NEXT_SCORE,
                            autoTurnSeconds = autoTurnSeconds,
                            autoTurnRemainingSeconds = autoTurnRemainingSeconds
                                .takeIf { autoTurnSeconds != null },
                            audioTrackName = audioTrack?.displayName,
                            hasLinkedOriginal = linkedOriginal != null,
                            linkedOriginalPage = linkedOriginal?.let { original ->
                                // 原谱页和排版页在密集原谱上不是一一对应；反查本页来自哪张原谱。
                                val sourcePage = document?.originalPageForLayoutPage(pageIndex)
                                if (sourcePage != null && original.linkedScoreForPage(sourcePage) != null) {
                                    sourcePage
                                } else {
                                    original.linkedScorePage
                                }
                            },
                            metronomeRunning = metronomeRunning,
                            onPerformance = {
                                toolsVisible = false
                                exitPractice()
                                pauseTrackAudio()
                                player?.let { p ->
                                    if (p.isPlaying) {
                                        p.pause()
                                        playing = false
                                    }
                                }
                                chromeVisible = false
                                performanceMode = true
                            },
                            onToggleEdit = {
                                toolsVisible = false
                                chromeVisible = true
                                toggleEditMode()
                            },
                            onTogglePractice = {
                                toolsVisible = false
                                chromeVisible = true
                                togglePractice()
                            },
                            onSelectAutoTurn = { next ->
                                autoTurnChangedInTools = true
                                autoTurnSeconds = next
                                // 选完的这一刻工具还开着；先把底栏数字放成完整周期，
                                // 避免关闭工具的同一帧露出「0 秒后翻页」，真正计时由
                                // 下面的 effect 在工具关闭后启动。
                                autoTurnRemainingSeconds = next ?: 0
                            },
                            onSelectSpeed = { speed ->
                                speedIndex = READER_SPEED_STEPS.indexOfFirst {
                                    kotlin.math.abs(it - speed) < 0.001
                                }.takeIf { it >= 0 } ?: 0
                                currentRate = speed
                                document?.let { d ->
                                    player?.let {
                                        applyReaderPlaybackSettings(it, d.playback, d.cursorPages, pageIndex, loopMode, speed)
                                    }
                                }
                            },
                            onSelectLoop = { next ->
                                loopMode = next
                                document?.let { d ->
                                    player?.let {
                                        applyReaderPlaybackSettings(it, d.playback, d.cursorPages, pageIndex, next, currentRate)
                                    }
                                }
                            },
                            onAudioTrack = {
                                toolsVisible = false
                                openAudioTrackPanel()
                            },
                            onTuner = {
                                toolsVisible = false
                                pauseTrackAudio()
                                pauseSynthesizedPlayback()
                                onOpenTuner(document?.tunerTuning ?: TunerTuning.Standard)
                            },
                            onMetronome = {
                                toolsVisible = false
                                pauseTrackAudio()
                                onOpenMetronome(document?.metronomeScoreStart)
                            },
                            onDisplayOptions = {
                                toolsVisible = false
                                displayOptionsVisible = true
                            },
                            onOriginal = {
                                toolsVisible = false
                                linkedOriginal?.let(onOpenOriginal)
                            },
                            onPages = {
                                toolsVisible = false
                                bookmarksVisible = true
                            },
                            onHelp = {
                                toolsVisible = false
                                readerHelpVisible = true
                            },
                            onDismiss = { toolsVisible = false },
                        )
                    }
                    if (bookmarksVisible) {
                        ReaderNavigatorOverlay(
                            pageIndex = pageIndex,
                            pageCount = doc.pageCount,
                            bookmarkedPages = bookmarkedPages,
                            onSelectPage = { target ->
                                showReaderPage(target)
                                bookmarksVisible = false
                            },
                            onToggleBookmark = { page -> toggleBookmarkAt(page) },
                            onDismiss = { bookmarksVisible = false },
                        )
                    }
                    if (audioTrackPanelVisible) {
                        ReaderAudioTrackOverlay(
                            track = audioTrack,
                            loaded = audioTrackLoaded,
                            durationMs = audioTrackDurationMs,
                            positionMs = audioTrackPositionMs,
                            playing = audioTrackPlaying,
                            rate = AUDIO_TRACK_RATES[audioTrackRateIndex],
                            recording = audioTrackRecording,
                            pickSupported = scoreAudioPickSupported,
                            error = audioTrackError,
                            message = audioTrackMessage,
                            onPick = { chooseAudioTrack() },
                            onRemove = {
                                trackAudio?.pause()
                                audioTrackPlaying = false
                                audioTrackRecording = false
                                deleteScoreAudioTrackFile(entry.id)
                                replaceScoreAudioTrack(null)
                                audioTrackMiniVisible = false
                                audioTrackLoaded = false
                                audioTrackError = null
                                audioTrackPositionMs = 0
                                audioTrackEnded = false
                                audioTrackDurationMs = 0
                                audioTrackMessage = "已移除伴奏音频。"
                            },
                            onPlayPause = {
                                if (audioTrackPlaying) pauseTrackAudio() else startAudioTrack(false)
                            },
                            onRestart = { startAudioTrack(true) },
                            onRecord = { startAudioTrackRecording() },
                            onCycleRate = {
                                val next = (audioTrackRateIndex + 1) % AUDIO_TRACK_RATES.size
                                audioTrackRateIndex = next
                                trackAudio?.rate = AUDIO_TRACK_RATES[next]
                            },
                            onSeek = { seekAudioTrack(it) },
                            onClearPoints = {
                                val current = audioTrack
                                if (current != null) {
                                    replaceScoreAudioTrack(current.copy(turnPoints = emptyList()))
                                    audioTrackMessage = "已清除翻页点。"
                                }
                            },
                            onDismiss = { audioTrackPanelVisible = false },
                        )
                    }
                    if (audioTrackMiniVisible && audioTrackLoaded &&
                        !audioTrackRecording && !audioTrackPanelVisible
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp),
                        ) {
                            ReaderAudioTrackMiniBar(
                                playing = audioTrackPlaying,
                                positionMs = audioTrackPositionMs,
                                durationMs = audioTrackDurationMs,
                                onPlayPause = {
                                    if (audioTrackPlaying) pauseTrackAudio() else startAudioTrack(false)
                                },
                                onOpenPanel = { openAudioTrackPanel() },
                            )
                        }
                    }
                    val partialFingeringCount = document?.partialFingeringNoteCount ?: 0
                    if (audioTrackRecording || (upNextVisible && upNextTitle != null) ||
                        readerNotice != null || partialFingeringCount > 0
                    ) {
                        Column(
                            modifier = Modifier.align(Alignment.TopCenter),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (audioTrackRecording) {
                                ReaderAudioTrackRecordBanner(
                                    pageIndex = pageIndex,
                                    pageCount = doc.pageCount,
                                    positionMs = audioTrackPositionMs,
                                    onFinish = { finishAudioTrackRecording() },
                                )
                            }
                            if (upNextVisible && upNextTitle != null) {
                                ReaderUpNextNotice(upNextTitle)
                            }
                            readerNotice?.let { note -> ReaderBookmarkNotice(note) }
                            if (partialFingeringCount > 0) {
                                ReaderBookmarkNotice(
                                    "$partialFingeringCount 个音暂时排不出指法，其余音已生成六线谱",
                                )
                            }
                        }
                    }
                }
            }
        }

        val doc = document
        if (doc != null) {
            if (annotationMode) {
                val clearableCount = visiblePages.sumOf { annotationDoc.strokesOnPage(it).size }
                ReaderAnnotationBar(
                    canUndo = annotationHistory.canUndo,
                    canRedo = annotationHistory.canRedo,
                    canClear = clearableCount > 0,
                    saveFailed = annotationSaveFailed,
                    pointerActive = pointerActive,
                    selectedTool = annotationTool,
                    selectedInk = annotationInk,
                    selectedPenWidth = annotationPenWidth,
                    onUndo = {
                        annotationHistory.undo(annotationDoc)?.let { step ->
                            annotationHistory = step.history
                            annotationDoc = step.document
                            readerNotice = "已撤销"
                        }
                    },
                    onRedo = {
                        annotationHistory.redo(annotationDoc)?.let { step ->
                            annotationHistory = step.history
                            annotationDoc = step.document
                            readerNotice = "已重做"
                        }
                    },
                    onSelectTool = { annotationTool = it },
                    onSelectInk = { ink ->
                        annotationInk = ink
                        settings.saveAnnotationInk(ink.wire)
                    },
                    onSelectPenWidth = { width ->
                        annotationPenWidth = width
                        settings.saveAnnotationPenWidth(width.wire)
                    },
                    onClearPage = { annotationClearAsk = true },
                    onDone = {
                        annotationClearAsk = false
                        annotationMode = false
                        annotationTool = AnnotationTool.PEN
                        annotationHistory = AnnotationHistory()
                        pointerActive = false
                    },
                )
            } else if (chromeVisible && !editMode && !practiceMode) {
                ReaderBottomBar(
                    pageIndex = pageIndex,
                    pageCount = doc.pageCount,
                    playing = playing,
                    audioReady = audioReady,
                    audioError = audioError,
                    bookmarkedPages = bookmarkedPages,
                    // R47：倒计时只在自动翻页真正走表时出现。工具或别的浮层打开时计时已暂停，
                    // 遮罩后不再露一个冻住的「还剩 15 秒」，避免把暂停读成仍在走表。
                    autoTurnRemainingSeconds = autoTurnRemainingSeconds.takeIf { autoTurnEligible },
                    onOpenNavigator = { bookmarksVisible = true },
                    onSelectPage = { target -> showReaderPage(target) },
                    onPlayPause = {
                        // 录制翻页的时钟是伴奏音频，不允许用合成播放把这段时间轴打断。
                        if (!audioTrackRecording) {
                            val p = player
                            if (p != null) {
                                if (p.isPlaying) {
                                    p.pause()
                                    playing = false
                                } else {
                                    if (audioTrackPlaying) pauseTrackAudio()
                                    if (startReaderPlayback(p, doc.playback, doc.cursorPages, pageIndex, loopMode, currentRate)) {
                                        playing = true
                                        halfTurnAfter = false
                                        if (pageIndex > 0) readerNotice = "从第 ${pageIndex + 1} 页开始播放"
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }
    }
        if (readerHelpVisible) {
            WelcomeGuideScreen(firstRun = false, onClose = { readerHelpVisible = false })
        }
        if (annotationClearAsk) {
            val clearCount = visiblePages.sumOf { annotationDoc.strokesOnPage(it).size }
            LibraryDeleteConfirmDialog(
                title = "清除本页批注？",
                message = "将清除本页 $clearCount 条笔迹，清除后无法撤销。",
                confirmLabel = "清除",
                onCancel = { annotationClearAsk = false },
                onDelete = {
                    annotationDoc = AnnotationEditing.clearPages(annotationDoc, visiblePages)
                    annotationHistory = AnnotationHistory()
                    annotationClearAsk = false
                    pointerActive = false
                },
            )
        }
        editLeaveAsk?.let { target ->
            FingeringLeaveDialog(
                target = target,
                modifiedCount = editRows.count { it.isUserModified },
                continueLabel = if (editMode) "继续编辑" else "取消",
                onContinue = { editLeaveAsk = null },
                onDiscard = if (target == EditLeaveTarget.BACK) {
                    {
                        editLeaveAsk = null
                        editMode = false
                        onBack()
                    }
                } else {
                    null
                },
                onSaveAndLeave = {
                    val ok = saveFingeringEdits()
                    editLeaveAsk = null
                    if (ok) {
                        if (target == EditLeaveTarget.FINISH) {
                            exitEditMode()
                        } else {
                            editMode = false
                            onBack()
                        }
                    }
                },
            )
        }
        if (editResetAsk) {
            FingeringResetDialog(
                modifiedCount = editRows.count { it.isUserModified },
                hasSaved = editSavedLog.isNotEmpty(),
                proofreadingCount = editHost?.proofreadingUserFingeringCount ?: 0,
                onCancel = { editResetAsk = false },
                onConfirm = { resetFingeringEditsToAuto() },
            )
        }
    }
}

// ── 播放控制（T-0401） ─────────────────────────────────────────────────────

/**
 * R49：指法编辑还有没保存的修改时，离开前先问清楚。
 *
 * 「完成」→ 只有保存并完成 / 继续编辑（不提供丢弃：只想离开编辑继续看谱）。
 * 顶栏「返回」→ 保存并返回 / 不保存并返回 / 继续编辑（离开看谱页后改动无法恢复）。
 */
@Composable
private fun FingeringLeaveDialog(
    target: EditLeaveTarget,
    modifiedCount: Int,
    continueLabel: String,
    onContinue: () -> Unit,
    onDiscard: (() -> Unit)?,
    onSaveAndLeave: () -> Unit,
) {
    val finishing = target == EditLeaveTarget.FINISH
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(24.dp),
        ) {
            BasicText(
                text = "指法修改还没保存",
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = if (finishing) {
                    "你改了 $modifiedCount 个音的指法。保存后，重开这首谱仍会用你的指法。"
                } else {
                    "你改了 $modifiedCount 个音的指法。现在返回，未保存的修改会丢掉。"
                },
                style = TextStyle(fontSize = 14.sp, color = INK, lineHeight = 22.sp),
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FingeringDialogButton(label = continueLabel, onClick = onContinue)
                if (onDiscard != null) {
                    Spacer(Modifier.width(8.dp))
                    FingeringDialogButton(
                        label = "不保存并返回",
                        onClick = onDiscard,
                        background = Color(0xFFB3261E),
                        contentColor = Color.White,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FingeringDialogButton(
                    label = if (finishing) "保存并完成" else "保存并返回",
                    onClick = onSaveAndLeave,
                    background = ACCENT,
                    contentColor = ON_ACCENT,
                )
            }
        }
    }
}

/**
 * R51：把这首谱已经保存的指法修改清掉、回到自动指法之前的确认。
 *
 * 与「未保存离开」不同，这里给的是重置决定，不是离开决定：取消留在原处，
 * 确认后仍在指法编辑里，但当前行与保存状态都回到自动解。
 */
@Composable
private fun FingeringResetDialog(
    modifiedCount: Int,
    hasSaved: Boolean,
    proofreadingCount: Int,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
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
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(24.dp),
        ) {
            BasicText(
                text = "恢复自动指法？",
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = buildString {
                    if (hasSaved) {
                        if (modifiedCount > 0) {
                            append("会清掉这首谱保存的 $modifiedCount 处指法修改")
                        } else {
                            append("会清掉这首谱保存的指法与固定设置")
                        }
                    } else {
                        append("会丢掉这次改过的指法")
                    }
                    if (proofreadingCount > 0) {
                        append("，以及校对时保存的 $proofreadingCount 个按法")
                    }
                    append("，恢复成软件自动选出的按法。之后仍可以重新改。")
                },
                style = TextStyle(fontSize = 14.sp, color = INK, lineHeight = 22.sp),
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FingeringDialogButton(label = "取消", onClick = onCancel)
                Spacer(Modifier.width(8.dp))
                FingeringDialogButton(
                    label = "恢复自动指法",
                    onClick = onConfirm,
                    background = Color(0xFFB3261E),
                    contentColor = Color.White,
                )
            }
        }
    }
}

@Composable
private fun FingeringDialogButton(
    label: String,
    onClick: () -> Unit,
    background: Color = Color.Transparent,
    contentColor: Color = INK,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = contentColor),
    )
}

/** 设置里保存的默认速度 → 档位下标；不认识的旧值退回原速。 */
private fun playbackSpeedIndex(rate: Double): Int =
    READER_SPEED_STEPS.indexOfFirst { kotlin.math.abs(it - rate) < 0.001 }.takeIf { it >= 0 } ?: 0

private val CURSOR_COLOR = Color(0xCCC0392B)
private val PRACTICE_CURSOR_COLOR = Color(0xCC2F6FDE)

@Composable
private fun PagePane(
    document: ScoreDocument,
    pageIndex: Int,
    player: PlaybackPlayer?,
    frameTick: State<Long>,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    /** R81：显示选项 ＋/－ 的一次请求；当前页按屏幕中心换滚动位置。 */
    centerZoomRequest: ReaderViewportCenterZoomRequest? = null,
    /** R75：这首曲各页上次的页内滚动像素；默认空表示都从页首开始。 */
    initialScrolls: Map<Int, ReaderPageScroll> = emptyMap(),
    onScrollPositionChange: (page: Int, x: Int, y: Int) -> Unit = { _, _, _ -> },
    annotationMode: Boolean,
    annotationStrokes: List<AnnotationStroke>,
    penColorArgb: Long = AnnotationStroke.DEFAULT_INK,
    penWidthLogical: Double = AnnotationStroke.DEFAULT_WIDTH,
    syncBridge: AnnotationSyncBridge,
    practiceLive: (() -> PracticeLiveSnapshot?)? = null,
    practiceMarks: List<PracticeMark> = emptyList(),
    /** R68：实时校准的切片 linearIndex 加回这个偏移才是原谱 cursorPages/eventX 的序号。 */
    practiceTimelineOffset: Int = 0,
    onStrokeCommitted: (AnnotationStroke) -> Unit,
    annotationEraser: Boolean = false,
    onStrokeErased: (Long) -> Unit = {},
    showTabRhythm: Boolean = true,
    onTapZone: ((ReaderTapZone) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onSwipe: ((ReaderTapZone) -> Unit)? = null,
    /** 原乐谱/队列浮层盖住时，连双指缩放也不传给被盖住的谱面。 */
    gestureEnabled: Boolean = true,
    /**
     * R101：指法编辑中轻点谱面时回传被点中的线性事件序号。null = 不接点谱选音
     * （普通读谱与其他模式仍走原来的翻页/显示控件手势）。
     */
    onNoteTap: ((Int) -> Unit)? = null,
    /**
     * R101：当前选中的可编辑音在线性时间轴里的全部序号；当前页上属于这些事件的
     * 音符头与六线谱数字会加一圈强调框，让「点谱选中」在左侧也有可见反馈。
     */
    selectedNoteLinearIndices: Set<Int> = emptySet(),
    /** R104：按住某个音符头/六线谱数字时，取这个音可换的弦品位置（只读）。 */
    editDragLookup: ((Int) -> FingeringDragModel?)? = null,
    /** R104：拖动中把目标按法交回宿主做预览；null 表示松手/取消，清掉预览。 */
    onEditDragPreview: ((FingeringDragModel, FingeringEditOptionView?) -> Unit)? = null,
    /** R104：松手后提交这次拖动已经预览过的目标按法。 */
    onEditDragCommit: ((String, FingeringEditOptionView) -> Unit)? = null,
    /** R104：拖动时盖在页顶的简短提示；字由宿主按同一个 optionLabel 给出。 */
    editDragLabel: String? = null,
    /**
     * R103：进入编辑时把目标音所在的谱行实际滚进视口（现在不再有清单/上一音/下一音）。
     * 外层已把页号换到请求页；本组件等该页恢复好滚动量后只消费一次。
     */
    revealEditRequest: EditRevealRequest? = null,
) {
    // 深色外观下谱纸纯黑、谱面纯白：阅读、批注、实时校准共用这一张纸和一套笔色。
    val colors = AppColors
    val darkPaper = colors.dark
    val scoreRules = scoreRulesFor(darkPaper, showTabRhythm)
    val scorePaper = Color(scoreRules.paper)
    val playheadColor = if (darkPaper) Color(0xE6FFFFFF) else CURSOR_COLOR
    val practicePlayheadColor = if (darkPaper) Color(0xE6FFFFFF) else PRACTICE_CURSOR_COLOR
    val missedMarkColor = if (darkPaper) Color.White else colors.warning
    val errorMarkColor = if (darkPaper) Color.White else colors.error
    val pageAspect = (document.layout.viewport.width_px / document.layout.viewport.height_px).toFloat()
    val safeIndex = pageIndex.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0))
    // 一页按整宽画、纵向可滚（整页 1032×1376 放不进 iPad 竖屏可用高度）；
    // 放大后横向也可滚，缩放只改视口层的页面宽度，renders 的 Transform 仍由渲染层回传。
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    // R75：页内滚动跟「曲 × 页」走。内存表随换页即时更新，退出/重进或重建 PagePane
    // 时从外层工作副本取回；真正写偏好由外层做删谱保护后完成。
    val scrollByPage = remember(document.entry.id) { initialScrolls.toMutableMap() }
    var scrollShownPage by remember(document.entry.id) { mutableStateOf(safeIndex) }
    var pageScrollReady by remember(document.entry.id) { mutableStateOf(false) }
    // 这一次手势/惯性滚动里的最新位置。只有它才更新记忆，布局约束或控件自动收起
    // 造成的临时 maxValue 夹取不写成用户的新位置（否则会把刚记住的段落清回页首）。
    var activeUserScroll by remember(document.entry.id) { mutableStateOf<ReaderPageScroll?>(null) }
    val latestOnScrollPositionChange by rememberUpdatedState(onScrollPositionChange)
    fun recordScrollPosition(page: Int, x: Int, y: Int) {
        if (page < 0) return
        val next = ReaderPageScroll(x.coerceAtLeast(0), y.coerceAtLeast(0))
        val previous = scrollByPage[page] ?: ReaderPageScroll.ZERO
        if (previous == next) return
        if (next == ReaderPageScroll.ZERO) scrollByPage.remove(page) else scrollByPage[page] = next
        latestOnScrollPositionChange(page, next.x, next.y)
    }
    val latestZoom by rememberUpdatedState(zoom)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnTapZone by rememberUpdatedState(onTapZone)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val latestOnSwipe by rememberUpdatedState(onSwipe)
    val latestOnNoteTap by rememberUpdatedState(onNoteTap)
    val latestEditDragLookup by rememberUpdatedState(editDragLookup)
    val latestOnEditDragPreview by rememberUpdatedState(onEditDragPreview)
    val latestOnEditDragCommit by rememberUpdatedState(onEditDragCommit)
    LaunchedEffect(verticalScroll.value, horizontalScroll.value) {
        syncBridge.notifyFromViewport(AnnotationSyncEvent.SCROLL)
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val pageWidth = maxWidth * zoom
        val pageHeight = pageWidth / pageAspect
        val insetX = if (zoom < 1f) maxWidth * (1f - zoom) / 2f else 0.dp
        val insetY = if (pageHeight < maxHeight) (maxHeight - pageHeight) / 2f else 0.dp
        val density = LocalDensity.current
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        // pointerInput(Unit) 的协程不随重组重启，读最新视口尺寸/版式比例要走 State。
        val latestViewportWidthPx = rememberUpdatedState(viewportWidthPx)
        val latestViewportHeightPx = rememberUpdatedState(viewportHeightPx)
        val latestPageAspect = rememberUpdatedState(pageAspect)
        var pendingZoomScroll by remember(document.entry.id, safeIndex) {
            mutableStateOf<ReaderPendingZoomScroll?>(null)
        }
        var handledCenterZoomSerial by remember(document.entry.id) { mutableStateOf(0L) }
        // R81：＋/－ 的锚点必须在当前页自己的视口与 ScrollState 里算；外层只有倍率。
        LaunchedEffect(centerZoomRequest?.serial, zoom, safeIndex) {
            val request = centerZoomRequest ?: return@LaunchedEffect
            if (request.serial == handledCenterZoomSerial) return@LaunchedEffect
            handledCenterZoomSerial = request.serial
            val target = readerClampZoom(request.targetZoom)
            if (!readerZoomChangedEnough(target, zoom)) return@LaunchedEffect
            pendingZoomScroll = ReaderPendingZoomScroll(
                zoom = target,
                scroll = readerPageCenterZoomAnchor(
                    viewportWidth = viewportWidthPx,
                    viewportHeight = viewportHeightPx,
                    pageAspect = pageAspect,
                    startZoom = zoom,
                    startScrollX = horizontalScroll.value,
                    startScrollY = verticalScroll.value,
                    newZoom = target,
                ),
            )
            latestOnZoomChange(target)
        }
        // 新倍率下的布局与 maxValue 要一两帧才更新；等它们就绪再滚，避免被旧上限
        // 夹回左上角。pending 随双指每帧更新，最后留下的是当前倍率对应的锚点。
        LaunchedEffect(pendingZoomScroll, zoom, viewportWidthPx, viewportHeightPx) {
            val pending = pendingZoomScroll ?: return@LaunchedEffect
            if (readerZoomChangedEnough(zoom, pending.zoom)) return@LaunchedEffect
            val geometry = readerPageZoomGeometry(viewportWidthPx, viewportHeightPx, pageAspect, pending.zoom)
            val expectedX = (geometry.widthPx - viewportWidthPx).roundToInt().coerceAtLeast(0)
            val expectedY = (geometry.heightPx - viewportHeightPx).roundToInt().coerceAtLeast(0)
            snapshotFlow { horizontalScroll.maxValue to verticalScroll.maxValue }
                .first { (maxX, maxY) -> maxX + 1 >= expectedX && maxY + 1 >= expectedY }
            withFrameNanos { }
            horizontalScroll.scrollTo(pending.scroll.x.coerceIn(0, horizontalScroll.maxValue))
            verticalScroll.scrollTo(pending.scroll.y.coerceIn(0, verticalScroll.maxValue))
            // 缩放后留住的这段就是用户刚刚选中的位置：立刻写进 R75 的按页滚动
            // 记录，否则翻到别页再回来／重开又按 zoom 放大但回到页首。
            recordScrollPosition(safeIndex, horizontalScroll.value, verticalScroll.value)
            if (pendingZoomScroll == pending) pendingZoomScroll = null
        }
        // 不传 onDoubleTap：双击判定由 ReaderScreen 的 onTapZone 回调按时间做（见那里注释）。
        // 不传还有一个好处：单击不用等双击超时，点中间立刻显示/隐藏。
        // 放大后 pointerInput 的 x 与宽度都在内容坐标系里；先减水平滚动量，再按屏幕
        // 视口宽度分 1/3，手指在屏幕中间点按就仍是「开关控件」，不会误翻到上一页。
        val tapDetector = if (onTapZone != null || onLongPress != null) {
            Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { latestOnLongPress?.invoke() },
                    onTap = { position ->
                        latestOnTapZone?.invoke(
                            readerScreenTapZone(
                                contentX = position.x,
                                scrollX = horizontalScroll.value,
                                viewportWidth = latestViewportWidthPx.value,
                            ),
                        )
                    },
                )
            }
        } else {
            Modifier
        }
        // R104：指法编辑期间，轻点谱上的音选它；按住同一音（或它的六线谱数字）上下拖，
        // 一格换一处可行弦品位置，松手才提交。拖动目标只在内存里预览，不写求解会话。
        // 命中坐标仍全部走排版字形与当前页宽；不是固定屏幕位置表。
        val noteTapDetector = if (onNoteTap != null) {
            Modifier.pointerInput(document.layout, safeIndex) {
                val dragStepPx = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val layoutPage = document.layout.pages.getOrNull(safeIndex)
                    var hit: ScoreNoteHit? = null
                    if (layoutPage != null) {
                        val viewportWidth = document.layout.viewport.width_px
                        val widthPx = size.width.toFloat()
                        if (viewportWidth > 0.0 && widthPx > 0f) {
                            val scale = widthPx / viewportWidth.toFloat()
                            if (scale > 0f) {
                                hit = scoreNoteHitOnPage(
                                    page = layoutPage,
                                    x = down.position.x.toDouble() / scale,
                                    y = down.position.y.toDouble() / scale,
                                    radius = (22.dp.toPx() / scale).toDouble(),
                                )
                            }
                        }
                    }
                    val model = hit?.eventLinearIndex?.let { linear ->
                        latestEditDragLookup?.invoke(linear)
                    }
                    val canDrag = model?.canDrag == true
                    // 有多个位置才从按下就占住手势；只有一处位置时不拦滚动，轻点仍照旧选中。
                    if (canDrag) down.consume()
                    var moved = false
                    var dragging = false
                    var cancelled = false
                    var lastSlots = 0
                    var lastTarget: FingeringEditOptionView? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            cancelled = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!moved && hypot(dx.toDouble(), dy.toDouble()) > viewConfiguration.touchSlop) {
                            moved = true
                        }
                        if (canDrag && moved) {
                            dragging = true
                            change.consume()
                            val slots = fingeringDragSlots(dy, dragStepPx)
                            if (slots != lastSlots || (lastTarget == null && slots != 0)) {
                                lastSlots = slots
                                val target = fingeringDragTarget(model, slots)
                                if (target != lastTarget) {
                                    lastTarget = target
                                    latestOnEditDragPreview?.invoke(model, target)
                                }
                            }
                        }
                    }
                    val dragModel = model
                    if (!cancelled) {
                        if (dragging && dragModel != null) {
                            val target = lastTarget
                            if (target != null) latestOnEditDragCommit?.invoke(dragModel.noteId, target)
                        } else if (!moved && hit != null) {
                            latestOnNoteTap?.invoke(hit.eventLinearIndex)
                        }
                    }
                    if (dragging || lastTarget != null) {
                        dragModel?.let { latestOnEditDragPreview?.invoke(it, null) }
                    }
                }
            }
        } else {
            Modifier
        }
        // 新页的布局约束与 ScrollState.maxValue 之间有一两帧的空档。等这一代约束下
        // 的最大滚动量就绪再滚，否则恢复会被旧的 0 夹回页首（与 R73 原谱同一做法）。
        val expectedMaxX = with(density) { (pageWidth - maxWidth).roundToPx() }.coerceAtLeast(0)
        val expectedMaxY = with(density) { (pageHeight - maxHeight).roundToPx() }.coerceAtLeast(0)
        LaunchedEffect(document.entry.id, safeIndex) {
            val leavingPage = scrollShownPage
            if (leavingPage != safeIndex && pageScrollReady) {
                if (activeUserScroll != null) {
                    recordScrollPosition(
                        leavingPage,
                        horizontalScroll.value,
                        verticalScroll.value,
                    )
                    activeUserScroll = null
                }
            }
            scrollShownPage = safeIndex
            pageScrollReady = false
            val target = scrollByPage[safeIndex] ?: ReaderPageScroll.ZERO
            snapshotFlow { horizontalScroll.maxValue to verticalScroll.maxValue }
                .first { (maxX, maxY) ->
                    maxX + 1 >= expectedMaxX && maxY + 1 >= expectedMaxY
                }
            horizontalScroll.scrollTo(target.x.coerceIn(0, horizontalScroll.maxValue))
            verticalScroll.scrollTo(target.y.coerceIn(0, verticalScroll.maxValue))
            // 程序化 scrollTo 也可能短暂把 isScrollInProgress 置真。必须等它结束再把
            // 采集器放出来，否则恢复时被布局夹小的值会被误记成“用户滚到了这里”。
            snapshotFlow {
                horizontalScroll.isScrollInProgress || verticalScroll.isScrollInProgress
            }.first { !it }
            withFrameNanos { }
            pageScrollReady = true
        }
        // R103：清单 / 上一音 / 下一音选中后，外层先换到目标页；等这一页自己的滚动
        // 恢复完，再把选中音所在的谱行（及横向的列）滚到视口中央。只消费一次请求，
        // 不把这看成用户滚到了新段落，所以不改 R75 的按页滚动记忆。
        var handledEditRevealSerial by remember(document.entry.id) { mutableStateOf(-1L) }
        LaunchedEffect(
            revealEditRequest?.serial,
            safeIndex,
            pageScrollReady,
            scrollShownPage,
            viewportWidthPx,
            viewportHeightPx,
            zoom,
        ) {
            val request = revealEditRequest ?: return@LaunchedEffect
            if (request.pageIndex != safeIndex || !pageScrollReady || scrollShownPage != safeIndex) {
                return@LaunchedEffect
            }
            if (handledEditRevealSerial == request.serial) return@LaunchedEffect
            val layoutPage = document.layout.pages.getOrNull(safeIndex) ?: return@LaunchedEffect
            val systemIndex = document.cursorSystemOf(request.linearIndex) ?: return@LaunchedEffect
            val pageStartSystem = document.layout.pages.take(safeIndex).sumOf { it.systems.size }
            val system = layoutPage.systems.firstOrNull { it.system_index == systemIndex }
                ?: layoutPage.systems.getOrNull(systemIndex - pageStartSystem)
                ?: return@LaunchedEffect
            val layoutWidth = document.layout.viewport.width_px.toFloat()
            if (layoutWidth <= 0f) return@LaunchedEffect
            val pageWidthPx = with(density) { pageWidth.toPx() }
            if (pageWidthPx <= 0f) return@LaunchedEffect
            val scale = pageWidthPx / layoutWidth
            val centerY = ((system.y_top + system.y_bottom) / 2.0 * scale).roundToInt()
            val targetY = (centerY - viewportHeightPx / 2f).roundToInt()
                .coerceIn(0, verticalScroll.maxValue)
            val centerX = (document.layout.eventX(request.linearIndex) * scale).roundToInt()
            val targetX = (centerX - viewportWidthPx / 2f).roundToInt()
                .coerceIn(0, horizontalScroll.maxValue)
            verticalScroll.scrollTo(targetY)
            horizontalScroll.scrollTo(targetX)
            handledEditRevealSerial = request.serial
            syncBridge.notifyFromViewport(AnnotationSyncEvent.SCROLL)
        }
        // 手指拖动/惯性/双指平移实际在滚时只留最新值；isScrollInProgress 先翻 false 时
        // 惯性/回弹尾帧还可能再走几像素，所以离开手势后再等 500ms 安静期，落盘时读 ScrollState
        // 的最终值。缩放或控件让 maxValue 变小而强夹 value 时不写（那不代表用户换了段落）。
        LaunchedEffect(document.entry.id, safeIndex, pageScrollReady) {
            if (!pageScrollReady) return@LaunchedEffect
            snapshotFlow {
                Pair(
                    ReaderPageScroll(horizontalScroll.value, verticalScroll.value),
                    horizontalScroll.isScrollInProgress || verticalScroll.isScrollInProgress,
                )
            }.distinctUntilChanged().collectLatest { (position, inProgress) ->
                if (inProgress) {
                    activeUserScroll = position
                } else if (activeUserScroll != null) {
                    activeUserScroll = position
                    delay(500)
                    if (activeUserScroll != null && scrollShownPage == safeIndex) {
                        recordScrollPosition(
                            safeIndex,
                            horizontalScroll.value,
                            verticalScroll.value,
                        )
                        activeUserScroll = null
                    }
                }
            }
        }
        // 离开看谱、切编辑/校准/演奏模式或重建 PagePane 时，把最后一次防抖中的位置补存；
        // 已删曲目由外层回调的保护挡住，不能把刚清掉的记录写回来。
        DisposableEffect(document.entry.id) {
            onDispose {
                if (pageScrollReady) {
                    if (activeUserScroll != null) {
                        val page = scrollShownPage
                        val position = ReaderPageScroll(
                            horizontalScroll.value,
                            verticalScroll.value,
                        )
                        if ((scrollByPage[page] ?: ReaderPageScroll.ZERO) != position) {
                            latestOnScrollPositionChange(page, position.x, position.y)
                        }
                        activeUserScroll = null
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(verticalScroll)
                .horizontalScroll(horizontalScroll)
                .pointerInput(gestureEnabled) {
                    if (!gestureEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var multiTouch = false
                        var pinching = false
                        var pinchReady = false
                        var startDistance = 0f
                        var startZoom = 1f
                        var pinchStartScrollX = 0
                        var pinchStartScrollY = 0
                        var pinchStartAnchorX = 0f
                        var pinchStartAnchorY = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                multiTouch = true
                                val distance = hypot(
                                    (pressed[0].position.x - pressed[1].position.x).toDouble(),
                                    (pressed[0].position.y - pressed[1].position.y).toDouble(),
                                ).toFloat()
                                val centroid = Offset(
                                    (pressed[0].position.x + pressed[1].position.x) / 2f,
                                    (pressed[0].position.y + pressed[1].position.y) / 2f,
                                )
                                if (!pinching) {
                                    pinching = true
                                    pinchReady = true
                                    startDistance = distance
                                    startZoom = latestZoom
                                    pinchStartScrollX = horizontalScroll.value
                                    pinchStartScrollY = verticalScroll.value
                                    // 指针 x/y 是内容坐标（滚了多少就随之偏移）；锚点几何
                                    // 要的是屏幕坐标，先减掉起手时的滚动量。
                                    pinchStartAnchorX = centroid.x - horizontalScroll.value
                                    pinchStartAnchorY = centroid.y - verticalScroll.value
                                    // 批注覆盖层据此作废进行中的笔画，避免双指缩放留下一笔。
                                    syncBridge.notifyFromViewport(AnnotationSyncEvent.MODE_SWITCH)
                                } else if (!pinchReady) {
                                    // 2→1→2：重新取基线，避免把旧距离/质心当成增量。
                                    pinchReady = true
                                    startDistance = distance
                                    startZoom = latestZoom
                                    pinchStartScrollX = horizontalScroll.value
                                    pinchStartScrollY = verticalScroll.value
                                    pinchStartAnchorX = centroid.x - horizontalScroll.value
                                    pinchStartAnchorY = centroid.y - verticalScroll.value
                                } else {
                                    if (startDistance > 0f && distance > 0f) {
                                        val ratio = distance / startDistance
                                        if (kotlin.math.abs(ratio - 1f) > 0.001f) {
                                            val targetZoom = readerClampZoom(startZoom * ratio)
                                            // R81：以两指起手的中心为锚，放大后手指下面仍是
                                            // 同一段谱；两指移动时也一起平移（同 R71 原谱）。
                                            pendingZoomScroll = ReaderPendingZoomScroll(
                                                zoom = targetZoom,
                                                scroll = readerPageZoomAnchor(
                                                    viewportWidth = latestViewportWidthPx.value,
                                                    viewportHeight = latestViewportHeightPx.value,
                                                    pageAspect = latestPageAspect.value,
                                                    startZoom = startZoom,
                                                    startScrollX = pinchStartScrollX,
                                                    startScrollY = pinchStartScrollY,
                                                    startAnchorX = pinchStartAnchorX,
                                                    startAnchorY = pinchStartAnchorY,
                                                    currentAnchorX = centroid.x - horizontalScroll.value,
                                                    currentAnchorY = centroid.y - verticalScroll.value,
                                                    newZoom = targetZoom,
                                                ),
                                            )
                                            latestOnZoomChange(startZoom * ratio)
                                        }
                                    }
                                }
                                event.changes.forEach { change ->
                                    if (change.pressed) change.consume()
                                }
                            } else if (pinching) {
                                event.changes.forEach { it.consume() }
                                pinchReady = false
                                if (pressed.isEmpty()) break
                            } else if (pressed.isEmpty()) {
                                if (!multiTouch && horizontalScroll.maxValue == 0) {
                                    val up = event.changes.firstOrNull()?.position ?: down.position
                                    readerSwipeZone(
                                        dx = up.x - down.position.x,
                                        dy = up.y - down.position.y,
                                        width = latestViewportWidthPx.value,
                                    )?.let { latestOnSwipe?.invoke(it) }
                                }
                                break
                            }
                        }
                    }
                }.then(tapDetector),
        ) {
            Box(
                modifier = Modifier
                    .padding(start = insetX, top = insetY)
                    .width(pageWidth)
                    .aspectRatio(pageAspect)
                    .then(noteTapDetector),
            ) {
                AnnotatedPageView(
                    layout = document.layout,
                    pageIndex = safeIndex,
                    strokes = annotationStrokes,
                    penEnabled = annotationMode && !annotationEraser,
                    eraserEnabled = annotationMode && annotationEraser,
                    background = scorePaper,
                    rules = scoreRules,
                    modifier = Modifier.matchParentSize(),
                    syncBridge = syncBridge,
                    penColorArgb = penColorArgb,
                    penWidthLogical = penWidthLogical,
                    onStrokeCommitted = onStrokeCommitted,
                    onStrokeErased = onStrokeErased,
                )
                // R101：点谱选中后，在所点音符头与对应六线谱数字上画强调框。
                // 只加在谱面之上、光标之下；不改排版字形，也不影响普通读谱。
                if (selectedNoteLinearIndices.isNotEmpty()) {
                    Canvas(Modifier.matchParentSize()) {
                        val viewportWidth = document.layout.viewport.width_px
                        if (viewportWidth <= 0.0) return@Canvas
                        val page = document.layout.pages.getOrNull(safeIndex) ?: return@Canvas
                        val scale = (size.width / viewportWidth).toFloat()
                        val accent = colors.accent
                        val fill = accent.copy(alpha = if (darkPaper) 0.24f else 0.15f)
                        val border = accent.copy(alpha = if (darkPaper) 0.95f else 0.85f)
                        val padding = 2.dp.toPx()
                        val borderWidth = 1.5.dp.toPx()
                        val corner = 4.dp.toPx()
                        for (system in page.systems) {
                            for (glyph in system.glyphs) {
                                if (glyph.kind != "notehead" &&
                                    glyph.kind != "fret_number" &&
                                    glyph.kind != "left_finger" &&
                                    glyph.kind != "right_finger"
                                ) continue
                                val linearIndex = glyph.event_linear_index ?: continue
                                if (linearIndex !in selectedNoteLinearIndices) continue
                                val left = glyph.x.toFloat() * scale - padding
                                val top = glyph.y.toFloat() * scale - padding
                                val size = Size(
                                    glyph.width.toFloat() * scale + padding * 2f,
                                    glyph.height.toFloat() * scale + padding * 2f,
                                )
                                val topLeft = Offset(left, top)
                                drawRoundRect(
                                    color = fill,
                                    topLeft = topLeft,
                                    size = size,
                                    cornerRadius = CornerRadius(corner, corner),
                                )
                                drawRoundRect(
                                    color = border,
                                    topLeft = topLeft,
                                    size = size,
                                    cornerRadius = CornerRadius(corner, corner),
                                    style = Stroke(width = borderWidth),
                                )
                            }
                        }
                    }
                }
                if (player != null || practiceLive != null) {
                    // 光标层画在谱面之上：x 只取 layout.eventX（F-04），y 取该行 y_top..y_bottom；
                    // 音频时钟/实时快照在**绘制时**直接读，所以光标与声音的差就是这一次读取到
                    // 上屏的延迟，不随帧率或卡顿累积。frameTick 只用来让 Compose 每帧重跑
                    // 这个 draw lambda。
                    Canvas(Modifier.matchParentSize()) {
                        frameTick.value
                        val viewportWidth = document.layout.viewport.width_px
                        if (viewportWidth <= 0.0) return@Canvas
                        val scale = (size.width / viewportWidth).toFloat()
                        fun drawCursorAt(linearIndex: Int, color: Color) {
                            if (document.cursorPageOf(linearIndex) != safeIndex) return
                            val systemIndex = document.cursorSystemOf(linearIndex) ?: return
                            val system = document.layout.system(systemIndex)
                            val x = document.layout.eventX(linearIndex).toFloat() * scale
                            drawLine(
                                color = color,
                                start = Offset(x, system.y_top.toFloat() * scale),
                                end = Offset(x, system.y_bottom.toFloat() * scale),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                        // 产品化 R1：停止/未播放时不画光标。停在首音的一道红线会被读成错误标记。
                        if (player != null && player.isPlaying) {
                            val linearIndex = player.cursorLinearIndex()
                            if (linearIndex >= 0) drawCursorAt(linearIndex, playheadColor)
                        }
                        if (practiceLive != null) {
                            val live = practiceLive.invoke()
                            if (live != null) {
                                // 练错/漏掉的音累积标记：画在该行起始处上方的小圆点。
                                for (mark in practiceMarks) {
                                    val docLinearIndex = mark.linearIndex + practiceTimelineOffset
                                    if (document.cursorPageOf(docLinearIndex) != safeIndex) continue
                                    val systemIndex = document.cursorSystemOf(docLinearIndex) ?: continue
                                    val system = document.layout.system(systemIndex)
                                    val x = document.layout.eventX(docLinearIndex).toFloat() * scale
                                    val y = (system.y_top.toFloat() - 8f) * scale
                                    drawCircle(
                                        // 圆点颜色跟随同一套纸墨主题：浅色纸用深色，暗纸用亮警告/亮红。
                                        color = if (mark.judgement == Judgement.MISSED) {
                                            missedMarkColor
                                        } else {
                                            errorMarkColor
                                        },
                                        radius = 3.5f * scale,
                                        center = Offset(x, y),
                                    )
                                }
                                live.cursorLinearIndex?.let {
                                    drawCursorAt(it + practiceTimelineOffset, practicePlayheadColor)
                                }
                            }
                        }
                    }
                }
            }
        }
        // R104：拖动中的目标按法只盖在页顶做提示，松手前不改谱、不写历史。
        if (editDragLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.accent)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                BasicText(
                    text = editDragLabel,
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onAccent,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}


/** 子线程装载完成后一次性带回主线程的编辑状态（T-0305 集成）。 */
private data class LoadedEditState(
    val host: ScoreEditHost,
    val rows: List<FingeringEditRow>,
    val selected: String?,
    val options: List<FingeringEditOptionView>,
    val demo: EditDemoResult?,
    val wantsEdit: Boolean,
    /** R49：载入时重放过的（也就是已保存的）指法操作。 */
    val savedLog: List<FingeringEditOp>,
)

/** R49：未保存的指法修改要离开时，用户想去哪。 */
private enum class EditLeaveTarget { FINISH, BACK }

/** 进入编辑/切换选中音时，后台算好的面板投影。 */
private data class EditPanelSnapshot(
    val rows: List<FingeringEditRow>,
    val selectedNoteId: String?,
    val options: List<FingeringEditOptionView>,
)

/** 一次 Apply 的结局 + 新排版 + 新的面板投影。 */
private data class EditAppliedState(
    val outcome: FingeringEditResult,
    val document: ScoreDocument,
    val rows: List<FingeringEditRow>,
    val options: List<FingeringEditOptionView>,
)

/** 一次锁定/解锁后的面板投影。 */
private data class EditLockedState(
    val locked: Boolean?,
    val rows: List<FingeringEditRow>,
    val options: List<FingeringEditOptionView>,
)

/** R51：恢复自动指法后，一次性带回主线程的初始排版与面板投影。 */
private data class EditResetState(
    val host: ScoreEditHost,
    val document: ScoreDocument,
    val rows: List<FingeringEditRow>,
    val selectedNoteId: String?,
    val options: List<FingeringEditOptionView>,
    /** R134：本次真的清掉的校对页 USER 按法数量，用来写准确回执。 */
    val clearedProofreadingFingerings: Int,
)

/** R102：一次撤销/重做后由宿主带回的完整面板投影与历史可用性。 */
private data class EditHistoryState(
    val document: ScoreDocument,
    val rows: List<FingeringEditRow>,
    val selectedNoteId: String?,
    val options: List<FingeringEditOptionView>,
    val canUndo: Boolean,
    val canRedo: Boolean,
)

/** R103：一次「选中音 → 所在页 → 所在谱行」的定位请求；serial 防止重组重复滚动。 */
private data class EditRevealRequest(
    val serial: Long,
    val pageIndex: Int,
    val linearIndex: Int,
)

/** 成功/拒绝原因文案：成功绿字、失败红字（面板按 [messageIsError] 选色）。 */
private fun editMessageFor(outcome: FingeringEditResult): Pair<String, Boolean> = when (outcome) {
    is FingeringEditResult.Applied ->
        (if (outcome.neighborsRecomputed) "已换成这个按法，附近的音也一起调整了。" else "已换成这个按法。") to false

    is FingeringEditResult.Rejected ->
        when (outcome.code) {
            "SHAPE_CONFLICT" -> "这个按法和同一拍的其他音冲突，换一个试试。" to true
            "WRONG_PITCH" -> "这个位置弹不出这个音，换一个试试。" to true
            "UNPLAYABLE_POSITION" -> "这个按法弹不出来，换一个试试。" to true
            "OUT_OF_RANGE", "OPEN_STRING_FINGER" -> "这个按法不成立，换一个试试。" to true
            "NO_CHANGE" -> "这个音已经是这根右手手指。" to false
            "RIGHT_HAND_UNAVAILABLE", "UNKNOWN_NOTE" -> "这个音不能改右手手指。" to true
            else -> "没有改成，请再试一次。" to true
        }

    FingeringEditResult.Unavailable ->
        "当前曲目没有可编辑的指法" to true
}
