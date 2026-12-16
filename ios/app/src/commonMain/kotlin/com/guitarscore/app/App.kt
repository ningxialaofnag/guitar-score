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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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
import com.guitarscore.app.annotation.AnnotationStroke
import com.guitarscore.app.annotation.AnnotationSyncBridge
import com.guitarscore.app.annotation.AnnotationSyncEvent
import com.guitarscore.app.annotation.AnnotatedPageView
import com.guitarscore.app.annotation.buildDemoStroke
import com.guitarscore.app.annotation.platformAnnotationStore
import com.guitarscore.app.omr.OmrCancelledException
import com.guitarscore.app.omr.OmrTimeoutException
import com.guitarscore.app.omr.OmrUiState
import com.guitarscore.app.omr.OmrLeaveConfirmDialog
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.app.omr.ProofreadingEdits
import com.guitarscore.app.omr.ProofreadingModel
import com.guitarscore.app.omr.ProofreadingScreen
import com.guitarscore.app.omr.QueuedProofreading
import com.guitarscore.app.omr.decodeRecognitionPage
import com.guitarscore.app.omr.issueKey
import com.guitarscore.app.omr.PageInspection
import com.guitarscore.app.omr.RecognitionPickResult
import com.guitarscore.app.omr.RecognitionSource
import com.guitarscore.app.omr.inspectPickedPage
import com.guitarscore.app.omr.pickRecognitionSource
import com.guitarscore.app.omr.recognitionPageCount
import com.guitarscore.app.omr.recognizePickedFile
import com.guitarscore.app.omr.withoutDecoded
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.layout.AnnotationLevel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import com.guitarscore.ui.edit.FingeringEditOptionView
import com.guitarscore.ui.edit.FingeringEditPanel
import com.guitarscore.ui.edit.FingeringEditRow
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.app.audio.AcousticLoopbackResult
import com.guitarscore.app.audio.AudioCaptureSession
import com.guitarscore.app.audio.CaptureSnapshot
import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.audio.createAcousticLoopback
import com.guitarscore.app.audio.createPlatformAudioCapture
import com.guitarscore.app.metronome.ClickTrack
import com.guitarscore.app.metronome.MetronomeBeat
import com.guitarscore.app.metronome.MetronomePanel
import com.guitarscore.app.metronome.MetronomeSpec
import com.guitarscore.app.metronome.createMetronomeAudio
import com.guitarscore.app.metronome.metronomeBeatAt
import com.guitarscore.app.practice.PracticeController
import com.guitarscore.app.practice.PracticeTranscription
import com.guitarscore.app.tuner.TunerPanel
import com.guitarscore.app.practice.PracticeUiState
import com.guitarscore.core.audio.MeasureDigest
import com.guitarscore.core.audio.PracticeMark
import com.guitarscore.core.audio.PracticeDigest
import com.guitarscore.core.audio.PracticeLiveSnapshot
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Strictness
import com.guitarscore.app.playback.PlaybackAudioSynth
import com.guitarscore.app.playback.PlaybackLoop
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.createPlaybackAudio
import com.guitarscore.app.telemetry.AppTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

internal val PAPER = Color(0xFFFAF7F0)
internal val INK = Color(0xFF2B2A26)
internal val MUTED = Color(0xFF8A8375)
internal val ACCENT = Color(0xFF7A5C3E)
internal val CARD = Color(0xFFFFFFFF)
internal val DISABLED_BG = Color(0xFFE7E0D2)
internal val DISABLED_FG = Color(0xFFB0A897)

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

    /** 调试/自检：打开「听音自检」页（T-0501 采集接入层的可视验收）。 */
    const val AUDIO_CHECK_FLAG = "--audio-check"

    /** 调试/自检：打开自检页后立即请求麦克风（无头模拟器需要先授予麦克风权限）。 */
    const val AUDIO_CHECK_START_FLAG = "--audio-check-start"

    /** 调试/验收（T-0007）：打开听音自检页并在真机上自动做 5 次声学回环（扬声器→麦克风）。 */
    const val LOOPBACK_CHECK_FLAG = "--loopback-check"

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

    /** 调试用：`--audio-check` 进听音自检页；带 `--audio-check-start` 也进同一页。 */
    fun parseAudioCheck(args: List<String>): Boolean =
        AUDIO_CHECK_FLAG in args || AUDIO_CHECK_START_FLAG in args || LOOPBACK_CHECK_FLAG in args

    /** 调试/验收：`--loopback-check` 进自检页并自动做声学回环（真机；模拟器显示不可用）。 */
    fun parseLoopbackCheck(args: List<String>): Boolean = LOOPBACK_CHECK_FLAG in args

    /** 调试用：`--audio-check-start` 进自检页并自动开始采集。 */
    fun parseAudioCheckStart(args: List<String>): Boolean = AUDIO_CHECK_START_FLAG in args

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

/**
 * 应用根：曲库列表与看谱两态。
 *
 * 曲库 = 随包内置（只读）+ 用户导入（ADR-006：`Documents/Library/<score_id>.musicxml`）。
 * 启动时先把平台暂存区（iOS 的 Documents/Inbox）里的文件转正，再扫描用户曲库；解析和
 * 装载全部放在 [Dispatchers.Default]，主线程只负责状态。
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
    initialAudioCheck: Boolean = false,
    initialAudioCheckStart: Boolean = false,
    initialLoopbackCheck: Boolean = false,
    initialPractice: Boolean = false,
    initialPage: Int = 0,
    initialOmrDemo: Boolean = false,
    initialOmrPage: Int = 0,
    initialOmrPreview: Boolean = false,
    initialOmrPreviewAuto: Boolean = false,
    initialImportChooser: Boolean = false,
    initialImportSource: RecognitionSource? = null,
    initialScanDemo: Boolean = false,
    initialOriginalDemo: String? = null,
    initialSettings: Boolean = false,
    initialAnnotationLevel: AnnotationLevel? = null,
    initialAbout: Boolean = false,
    initialTuner: Boolean = false,
    initialTunerDemoCents: Double? = null,
    initialMetronome: Boolean = false,
    initialMetronomeStart: Boolean = false,
) {
    val library = remember { UserLibrary(platformUserScoreStore()) }
    val originalLibrary = remember { OriginalLibrary(platformOriginalScoreStore()) }
    val scope = rememberCoroutineScope()
    var userEntries by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var originalEntries by remember { mutableStateOf<List<OriginalEntry>>(emptyList()) }
    var selectedOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var originalBytes by remember { mutableStateOf<ByteArray?>(null) }
    var originalLoadError by remember { mutableStateOf<String?>(null) }
    var originalPages by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var libraryFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var libraryQuery by remember { mutableStateOf("") }
    var librarySort by remember { mutableStateOf(LibrarySort.TITLE) }
    var libraryView by remember { mutableStateOf(LibraryView.LIST) }
    var importing by remember { mutableStateOf(false) }
    var libraryError by remember { mutableStateOf<String?>(null) }
    var libraryExportMessage by remember { mutableStateOf<String?>(null) }
    var libraryExportFailed by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf(initialScoreId) }
    var audioCheck by remember { mutableStateOf(initialAudioCheck) }
    var showAbout by remember { mutableStateOf(initialAbout) }
    var showSettings by remember { mutableStateOf(initialSettings) }
    var tunerOpen by remember { mutableStateOf(initialTuner) }
    var metronomeOpen by remember { mutableStateOf(initialMetronome && !initialMetronomeStart) }
    var omrState by remember { mutableStateOf<OmrUiState?>(null) }
    var omrJob by remember { mutableStateOf<Job?>(null) }
    var lastOmrFile by remember { mutableStateOf<PickedRecognitionFile?>(null) }
    var pendingOmrLeave by remember { mutableStateOf<OmrPendingLeave?>(null) }
    // G-2：应用内后台识别队列。队列活在根组合作用域里，离开校对页也继续跑；
    // 退出 App 不保证继续（iOS 的系统后台限制），原乐谱在入队时已归档。
    var recognitionQueue by remember { mutableStateOf(RecognitionQueue<QueuedProofreading>()) }
    var queueWorker by remember { mutableStateOf<Job?>(null) }
    var queueCurrentJob by remember { mutableStateOf<Job?>(null) }
    var showQueue by remember { mutableStateOf(false) }
    // T-0507：识别导入来源选择（文件/相册/相机）与来源错误提示。
    var importChooser by remember { mutableStateOf(initialImportChooser || initialImportSource != null) }
    var importError by remember { mutableStateOf<String?>(null) }
    // T-0602：可关闭的匿名统计开关（默认开，在「设置」里关闭并清除本地队列）。
    var telemetryEnabled by remember { mutableStateOf(AppTelemetry.isEnabled()) }
    // 路线 §7.2 / ADR-044：谱面标注层级偏好（默认 PERFORMANCE，可在设置或看谱工具栏切换）。
    val annotationSettings = remember { platformScoreAnnotationSettings() }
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
    // 整改 A-2：六线谱自身的节奏（符干/符尾/符杠）开关，默认开；只影响渲染。
    var showTabRhythm by remember { mutableStateOf(annotationSettings.loadTabRhythm()) }
    val changeTabRhythm: (Boolean) -> Unit = { enabled ->
        if (enabled != showTabRhythm) {
            showTabRhythm = enabled
            annotationSettings.saveTabRhythm(enabled)
        }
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
                        )
                        Triple(
                            LibraryBackup.encode(bundle),
                            bundle.scores.size,
                            bundle.originals.size,
                        )
                    }
                }
                prepared.onSuccess { (bytes, scoreCount, originalCount) ->
                    exportMusicXmlFile("guitar-score-backup.gsbk", bytes) { result ->
                        backupBusy = false
                        backupMessage = when (result) {
                            ScoreExportResult.SAVED ->
                                "备份已保存：$scoreCount 首指法谱 / $originalCount 份原乐谱 / ${bytes.size} 字节"
                            ScoreExportResult.CANCELLED -> "备份已取消"
                            ScoreExportResult.FAILED -> "备份保存失败，请重试"
                        }
                    }
                }.onFailure { error ->
                    backupBusy = false
                    backupMessage = "备份生成失败：${error.message ?: error::class.simpleName ?: "未知错误"}"
                }
            }
        }
    }
    val restoreBackup: () -> Unit = {
        if (!backupBusy) {
            backupBusy = true
            backupMessage = "请选择 .gsbk 备份文件…"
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
                        backupMessage = "不是有效的 .gsbk 备份文件"
                        return@launch
                    }
                    val report = withContext(Dispatchers.Default) {
                        LibraryBackup.restore(
                            bundle = bundle,
                            library = library,
                            originalLibrary = originalLibrary,
                            annotationStore = backupAnnotationStore,
                            settings = annotationSettings,
                        )
                    }
                    userEntries = withContext(Dispatchers.Default) { library.entries() }
                    originalEntries = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                    annotationLevel = annotationSettings.load()
                    showTabRhythm = annotationSettings.loadTabRhythm()
                    keepAwakeEnabled = annotationSettings.loadKeepAwake()
                    backupBusy = false
                    backupMessage = buildString {
                        append("已恢复：${report.scores} 首指法谱 / ${report.originals} 份原乐谱 / ")
                        append("${report.annotations} 份批注 / ${report.links} 条链接 / ${report.settings} 项设置")
                        if (report.migratedScores > 0) {
                            append("；${report.migratedScores} 首旧曲目的 ID 已迁移为安全 ID")
                        }
                        if (report.errors.isNotEmpty()) {
                            append("；失败 ${report.errors.size} 项：${report.errors.first()}")
                        }
                    }
                }
            }
        }
    }

    // T-0303 改版：节拍器不再独占一页，而是作为 App 级后台状态跨曲库/看谱/演奏存活。
    // 音频引擎放在根部，浮层只负责显示与改参数；离开浮层（看谱/演奏）节拍器继续走。
    var metronomeSpec by remember { mutableStateOf(MetronomeSpec()) }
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
                metronomeError = "音频输出不可用（模拟器无音频设备时也会这样）"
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

    // 打开调音器要听清琴弦，先把正在走的节拍器停掉；之后要练琴再点节拍器重新开始。
    val openTuner = {
        if (metronomeRunning) metronomeRunning = false
        tunerOpen = true
    }
    val openMetronome = {
        metronomeError = null
        metronomeOpen = true
    }

    // 安卓系统返回键（T-0303）：按当前最上层界面回退；无界面可退时交给系统退出。
    // 顺序与下面的界面分支一致：听音自检 → 关于 → 识别校对 → 看谱 → 曲库。
    PlatformBackHandler(
        enabled = audioCheck || tunerOpen || metronomeOpen || showAbout || showSettings ||
            showQueue || omrState != null || importChooser || selectedOriginal != null || selectedId != null,
    ) {
        when {
            pendingOmrLeave != null -> pendingOmrLeave = null
            audioCheck -> audioCheck = false
            tunerOpen -> tunerOpen = false
            metronomeOpen -> metronomeOpen = false
            showAbout -> showAbout = false // 回到设置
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
            selectedId != null -> selectedId = null
        }
    }

    /** 识别（T-0507）：先解码 + 页面质量评分；手动导入停在检查页，其他路径（重试/翻页/演示）直接识别。 */
    fun startRecognition(
        file: PickedRecognitionFile,
        pageIndex: Int,
        stopAtQualityGate: Boolean = false,
        precomputed: PageInspection? = null,
        autoContinueAfterGate: Boolean = false,
    ) {
        omrJob?.cancel()
        val pageCount = precomputed?.pageCount
            ?: runCatching { recognitionPageCount(file.bytes, file.name) }.getOrDefault(1).coerceAtLeast(1)
        val clampedPage = pageIndex.coerceIn(0, pageCount - 1)
        var jobRef: Job? = null
        val job = scope.launch {
            val initialProgress = if (precomputed == null) "解码页面" else "准备"
            omrState = OmrUiState.Running(file.name, clampedPage, pageCount, initialProgress)
            try {
                val inspection = precomputed ?: inspectPickedPage(file, clampedPage)
                val current = omrState
                val samePage = current is OmrUiState.Running &&
                    current.fileName == file.name && current.pageIndex == clampedPage
                if (stopAtQualityGate) {
                    if (samePage) {
                        omrState = OmrUiState.QualityGate(file.name, clampedPage, pageCount, inspection)
                    }
                    if (!autoContinueAfterGate) return@launch
                    // 无头验收：让检查页停留一会儿（截图用）再自动继续识别。
                    delay(1500)
                    if (jobRef?.isActive != false) {
                        omrState = OmrUiState.Running(file.name, clampedPage, pageCount, "准备")
                    }
                } else if (samePage) {
                    omrState = current.copy(progress = "准备")
                }
                val model = recognizePickedFile(
                    file = file,
                    pageIndex = clampedPage,
                    timeoutMs = 60_000,
                    isCancelled = { jobRef?.isActive == false },
                    onProgress = { progress ->
                        scope.launch(Dispatchers.Main) {
                            val latest = omrState
                            if (latest is OmrUiState.Running &&
                                latest.fileName == file.name && latest.pageIndex == clampedPage
                            ) {
                                omrState = latest.copy(progress = progress)
                            }
                        }
                    },
                    inspection = inspection,
                )
                val latest = omrState
                if (latest is OmrUiState.Running && latest.fileName == file.name &&
                    latest.pageIndex == clampedPage
                ) {
                    omrState = OmrUiState.Ready(file.name, clampedPage, pageCount, model)
                }
            } catch (e: OmrCancelledException) {
                // 用户取消：界面已返回曲库，不再改状态。
            } catch (e: OmrTimeoutException) {
                if (jobRef?.isActive != false) {
                    omrState = OmrUiState.Failed(file.name, clampedPage, pageCount, e.message ?: "识别超时")
                }
            } catch (t: Throwable) {
                if (jobRef?.isActive != false) {
                    omrState = OmrUiState.Failed(
                        file.name, clampedPage, pageCount,
                        t.message ?: t::class.simpleName ?: "未知错误",
                    )
                }
            }
        }
        jobRef = job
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
     * G-2：单页识别任务。跑完自动入库并建立 SourceLink；即使自动入库失败，
     * 识别结果仍留在队列里，用户可以从队列打开校对页手动保存，原乐谱始终保留。
     */
    suspend fun runQueueJob(job: RecognitionJob<QueuedProofreading>) {
        val activeJob = currentCoroutineContext()[Job]
        try {
            val model = recognizePickedFile(
                file = job.file,
                pageIndex = job.pageIndex,
                timeoutMs = 180_000,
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
                val imported = withContext(Dispatchers.Default) {
                    val xml = MusicXmlWriter.write(model.score)
                    library.importScore(xml.encodeToByteArray())
                }
                scoreId = imported.id
                withContext(Dispatchers.Default) {
                    // P2-9：每一页都按页记录 SourceLink，第一页失败/取消也不会让后续页丢失链接。
                    job.originalId?.let {
                        originalLibrary.link(it, imported.id, job.pageIndex)
                    }
                }
                userEntries = withContext(Dispatchers.Default) { library.entries() }
                originalEntries = withContext(Dispatchers.Default) {
                    runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                }
            } catch (t: Throwable) {
                if (activeJob?.isActive != true) throw CancellationException("识别已取消")
                saveNote = "已识别，但自动入库失败：${t.message ?: t::class.simpleName ?: "未知错误"}；可在校对页手动保存"
            }
            recognitionQueue = recognitionQueue.complete(
                job.id, model.withoutDecoded(), scoreId, saveNote, job.attempt,
            )
            if (scoreId != null) {
                libraryExportFailed = false
                libraryExportMessage = "后台识别完成：${job.file.name} ${job.pageLabel} 已生成指法谱。"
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
        // T-0602：上次进程若在核心逻辑执行中非正常结束，启动时补一条 unclean_exit 崩溃事件。
        AppTelemetry.recoverInterruptedOperation()
        userEntries = withContext(Dispatchers.Default) {
            library.adoptPendingImports()
            library.entries()
        }
        originalEntries = withContext(Dispatchers.Default) {
            runCatching { originalLibrary.entries() }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(initialOmrDemo) {
        if (initialOmrDemo) {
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
        if (active != null) {
            val result = withContext(Dispatchers.Default) {
                runCatching { originalLibrary.readBytes(active.id) }
            }
            result.onSuccess { if (it == null) originalLoadError = "找不到原乐谱文件" else originalBytes = it }
                .onFailure { originalLoadError = it.message ?: "读取原乐谱失败" }
        }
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

    val allEntries = BundledLibrary.entries + userEntries

    // G-3：只在非原文模式下补齐缺失译文；逐首失败不影响其它曲目，原文始终可见。
    LaunchedEffect(translationMode, allEntries) {
        val effectMode = translationMode
        if (effectMode == MetadataTranslationMode.ORIGINAL) {
            translationBusy = false
            translationNotice = null
            return@LaunchedEffect
        }
        val missing = entriesNeedingMetadataTranslation(allEntries, translationCache).size
        if (missing == 0) {
            translationBusy = false
            translationNotice = if (translationCache.isEmpty()) null else "译文已缓存"
            return@LaunchedEffect
        }
        translationBusy = true
        translationNotice = "正在翻译 $missing 首曲目的标题与作曲家…"
        val translationJob = currentCoroutineContext()[Job]
        try {
            val batch = withContext(Dispatchers.Default) {
                translateMissingMetadataCancellable(
                    entries = allEntries,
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
                batch.attempted == 0 -> "没有需要翻译的外文标题"
                batch.failed == 0 -> "翻译完成：已补齐 ${batch.translatedEntries} 首（${batch.attempted} 项）"
                batch.failed == batch.attempted ->
                    "翻译服务不可用：${batch.failed} 项失败，已保留原文"
                else -> "翻译完成：${batch.attempted - batch.failed} 项成功，" +
                    "${batch.failed} 项失败（保留原文）"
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

    if (audioCheck) {
        AudioCheckScreen(
            autoStart = initialAudioCheckStart,
            autoLoopback = initialLoopbackCheck,
            onBack = { audioCheck = false },
        )
        return
    }

    if (showAbout) {
        AboutScreen(onBack = { showAbout = false })
        return
    }

    if (showSettings) {
        SettingsScreen(
            telemetryEnabled = telemetryEnabled,
            onToggleTelemetry = {
                telemetryEnabled = !telemetryEnabled
                AppTelemetry.setEnabled(telemetryEnabled)
            },
            annotationLevel = annotationLevel,
            onSelectAnnotationLevel = changeAnnotationLevel,
            tabRhythmEnabled = showTabRhythm,
            onToggleTabRhythm = { changeTabRhythm(!showTabRhythm) },
            keepAwakeEnabled = keepAwakeEnabled,
            onToggleKeepAwake = { changeKeepAwake(!keepAwakeEnabled) },
            translationMode = translationMode,
            translationBusy = translationBusy,
            translationNotice = translationNotice,
            onSelectTranslationMode = changeTranslationMode,
            backupBusy = backupBusy,
            backupMessage = backupMessage,
            onExportBackup = exportBackup,
            onRestoreBackup = restoreBackup,
            onAbout = { showAbout = true },
            onBack = { showSettings = false },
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

    val activeOmr = omrState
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
                )
            },
            onRetry = {
                lastOmrFile?.let { startRecognition(it, activeOmr.pageIndex) }
            },
            onReprocessPage = { pageIndex ->
                if (activeOmr is OmrUiState.Ready && activeOmr.hasUnsavedChanges) {
                    pendingOmrLeave = OmrPendingLeave.SwitchPage(pageIndex)
                } else {
                    val file = (activeOmr as? OmrUiState.Ready)?.model?.file
                        ?: (activeOmr as? OmrUiState.QualityGate)?.inspection?.file
                        ?: lastOmrFile
                    if (file != null) {
                        startRecognition(
                            file,
                            pageIndex,
                            stopAtQualityGate = activeOmr is OmrUiState.QualityGate,
                        )
                    }
                }
            },
            onSave = {
                val ready = omrState as? OmrUiState.Ready ?: return@ProofreadingScreen
                if (ready.saving) return@ProofreadingScreen
                val savedModel = ready.model
                omrState = ready.copy(saving = true, saveError = null)
                scope.launch {
                    try {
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
                        userEntries = withContext(Dispatchers.Default) { library.entries() }
                        originalEntries = withContext(Dispatchers.Default) {
                            runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                        }
                        val current = omrState
                        if (current is OmrUiState.Ready &&
                            current.fileName == ready.fileName && current.pageIndex == ready.pageIndex
                        ) {
                            omrState = current.finishSave(savedModel, imported.id)
                        }
                    } catch (t: Throwable) {
                        val current = omrState
                        if (current is OmrUiState.Ready &&
                            current.fileName == ready.fileName && current.pageIndex == ready.pageIndex
                        ) {
                            omrState = current.copy(
                                saving = false,
                                saveError = t.message ?: t::class.simpleName ?: "未知错误",
                            )
                        }
                    }
                }
            },
            onOpenSaved = { id ->
                omrState = null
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
                    message = "换到第 ${pending.pageIndex + 1} 页会重新识别并丢掉当前页的识别结果和修改。\n若要保留，请先点「继续校对」并保存。"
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
                            startRecognition(activeOmr.model.file, pending.pageIndex)
                        }
                    }
                },
            )
        }
        }
        return
    }

    val selected = allEntries.firstOrNull { it.id == selectedId }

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

    Box(Modifier.fillMaxSize()) {
    if (selected == null) {
        LibraryScreen(
            entries = allEntries,
            originalEntries = originalEntries,
            translationMode = translationMode,
            translations = translationCache,
            translationNotice = translationNotice,
            queue = recognitionQueue,
            onOpenQueue = { showQueue = true },
            filter = libraryFilter,
            onFilterChange = { libraryFilter = it },
            query = libraryQuery,
            onQueryChange = { libraryQuery = it },
            sort = librarySort,
            onSortChange = { librarySort = it },
            view = libraryView,
            onViewChange = { libraryView = it },
            importing = importing,
            error = libraryError,
            exportMessage = libraryExportMessage,
            exportFailed = libraryExportFailed,
            onOpen = { entry -> selectedId = entry.id },
            onOpenOriginal = { original -> selectedOriginal = original },
            onImport = {
                libraryError = null
                pickScoreFile { bytes ->
                    // 取消选择（bytes == null）什么都不做。
                    if (bytes == null) return@pickScoreFile
                    scope.launch {
                        importing = true
                        try {
                            val imported = withContext(Dispatchers.Default) { library.importScore(bytes) }
                            userEntries = withContext(Dispatchers.Default) { library.entries() }
                            selectedId = imported.id
                        } catch (t: Throwable) {
                            libraryError = "导入失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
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
            onScanOriginal = {
                libraryError = null
                libraryExportFailed = false
                libraryExportMessage = null
                pickRecognitionSource(RecognitionSource.CAMERA) { result ->
                    when (result) {
                        is RecognitionPickResult.Picked -> {
                            libraryExportMessage = "正在裁剪照片并生成 PDF…"
                            scope.launch {
                                try {
                                    val scanned = withContext(Dispatchers.Default) {
                                        scannedOriginalFromPhoto(result.file.bytes)
                                    }
                                    if (scanned == null) {
                                        libraryExportFailed = true
                                        libraryExportMessage = "扫描失败：无法把照片转成 PDF，请改用「导入原乐谱」"
                                        return@launch
                                    }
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
                                    libraryExportFailed = true
                                    libraryExportMessage = "扫描失败：${t.message ?: t::class.simpleName ?: "未知错误"}"
                                }
                            }
                        }
                        RecognitionPickResult.Cancelled -> Unit
                        is RecognitionPickResult.Unavailable -> {
                            libraryExportFailed = true
                            libraryExportMessage = "扫描不可用：${result.message}"
                        }
                        is RecognitionPickResult.Failed -> {
                            libraryExportFailed = true
                            libraryExportMessage = "扫描失败：${result.message}"
                        }
                    }
                }
            },
            onDelete = { entry ->
                libraryError = null
                scope.launch {
                    // P2-3：删除指法谱时一并清掉它的批注与指向它的 SourceLink，
                    // 否则同 score_id 重新导入/恢复备份会让旧批注复活、原谱仍显示“已识别”。
                    withContext(Dispatchers.Default) {
                        deleteScoreAndDependents(
                            scoreId = entry.id,
                            library = library,
                            originalLibrary = originalLibrary,
                            annotationStore = backupAnnotationStore,
                        )
                    }
                    userEntries = withContext(Dispatchers.Default) { library.entries() }
                    originalEntries = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                }
            },
            onDeleteOriginal = { original ->
                libraryError = null
                scope.launch {
                    withContext(Dispatchers.Default) { originalLibrary.delete(original.id) }
                    originalEntries = withContext(Dispatchers.Default) {
                        runCatching { originalLibrary.entries() }.getOrDefault(originalEntries)
                    }
                    originalPages = originalPages - original.id
                    // 原谱删除后下次同名内容再导入从第 1 页开始，不继承旧页号。
                    annotationSettings.saveOriginalPage(original.id, 0)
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
                    val name = musicXmlExportFileName(
                        title = entry.title,
                        sourceName = null,
                        fallbackId = entry.id,
                    )
                    exportMusicXmlFile(name, bytes) { result ->
                        libraryExportFailed = false
                        when (result) {
                            ScoreExportResult.SAVED -> {
                                libraryExportMessage = "已导出 $name：在系统保存位置或「文件」App 里可以找到。"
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
                    exportMusicXmlFile(original.name, bytes) { result ->
                        libraryExportFailed = false
                        when (result) {
                            ScoreExportResult.SAVED ->
                                libraryExportMessage = "已导出 ${original.name}：在系统保存位置或「文件」App 里可以找到。"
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
                        startRecognition(file, 0, stopAtQualityGate = true)
                    }
                }
            },
            onAudioCheck = { audioCheck = true },
            onTuner = openTuner,
            onMetronome = openMetronome,
            metronomeRunning = metronomeActive,
            onRecognitionImport = {
                libraryError = null
                importError = null
                importChooser = true
            },
            onSettings = { showSettings = true },
        )
    } else {
        ReaderScreen(
            entry = selected,
            library = library,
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
            annotationLevel = annotationLevel,
            onChangeAnnotationLevel = changeAnnotationLevel,
            showTabRhythm = showTabRhythm,
            keepAwakeEnabled = keepAwakeEnabled,
            onOpenTuner = openTuner,
            onOpenMetronome = openMetronome,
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
            modalOverlayOpen = showQueue || activeOriginal != null,
            onScoreSaved = {
                scope.launch {
                    userEntries = withContext(Dispatchers.Default) { library.entries() }
                }
            },
            onBack = { selectedId = null },
        )
    }

    // 调音器/节拍器浮层盖在当前页面上：看谱/演奏时不占页，也不打断节拍器。
    if (tunerOpen) {
        TunerPanel(
            demoCents = initialTunerDemoCents,
            onClose = { tunerOpen = false },
        )
    }
    if (metronomeOpen) {
        MetronomePanel(
            spec = metronomeSpec,
            running = metronomeRunning,
            active = metronomeActive,
            beat = metronomeBeat,
            error = metronomeError,
            onSpecChange = { metronomeSpec = it },
            onStart = { metronomeRunning = true },
            onStop = { metronomeRunning = false },
            onClose = { metronomeOpen = false },
        )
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
                        omrState = OmrUiState.Running(fileName, pageIndex, pageCount, "正在载入校对页…")
                        showQueue = false
                        // P0：队列只存轻量结果；打开校对时重新解码这一页，避免多页 PDF 常驻整页图。
                        val openJob = scope.launch {
                            try {
                                val decoded = withContext(Dispatchers.Default) {
                                    decodeRecognitionPage(job.file.bytes, job.file.name, pageIndex)
                                }
                                if (!isActive) return@launch
                                val current = omrState
                                if (current is OmrUiState.Running &&
                                    current.fileName == fileName && current.pageIndex == pageIndex
                                ) {
                                    omrState = OmrUiState.Ready(
                                        fileName = fileName,
                                        pageIndex = pageIndex,
                                        pageCount = pageCount,
                                        model = queued.withDecoded(decoded),
                                        savedScoreId = savedScoreId,
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                if (!isActive) return@launch
                                val current = omrState
                                if (current is OmrUiState.Running &&
                                    current.fileName == fileName && current.pageIndex == pageIndex
                                ) {
                                    omrState = OmrUiState.Failed(
                                        fileName, pageIndex, pageCount,
                                        "载入校对页失败：${t.message ?: t::class.simpleName ?: "未知错误"}",
                                    )
                                }
                            }
                        }
                        omrJob = openJob
                    }
                },
                onOpenSaved = { id ->
                    selectedOriginal = null
                    selectedId = id
                    showQueue = false
                },
                onCancel = { id ->
                    val wasRunning = recognitionQueue.jobs.firstOrNull { it.id == id }?.status ==
                        RecognitionJobStatus.RUNNING
                    recognitionQueue = recognitionQueue.cancel(id)
                    if (wasRunning) queueCurrentJob?.cancel()
                },
                onRetry = { id ->
                    recognitionQueue = recognitionQueue.retry(id)
                    ensureQueueWorker()
                },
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
                                color = if (originalLoadError != null) Color(0xFFB3261E) else MUTED,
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
            } else {
                OriginalViewerScreen(
                    entry = original,
                    bytes = bytes,
                    // 跨重启记页：本次会话先看内存，冷启动从偏好里取；越界由查看器按页数夹紧。
                    initialPage = originalInitialViewerPage(
                        originalPages,
                        annotationSettings,
                        original.id,
                        original.pageCount,
                    ),
                    linkedScoreTitles = allEntries.associate { it.id to it.title },
                    onPageChange = { page ->
                        originalPages = rememberOriginalViewerPage(
                            originalPages,
                            annotationSettings,
                            original.id,
                            page,
                            original.pageCount,
                        )
                    },
                    onOpenScore = { scoreId ->
                        selectedOriginal = null
                        selectedId = scoreId
                    },
                    onRecognizeThisPage = { page ->
                        val file = PickedRecognitionFile(original.name, bytes)
                        lastOmrFile = file
                        selectedOriginal = null
                        startRecognition(file, page, stopAtQualityGate = true)
                    },
                    onBack = { selectedOriginal = null },
                )
            }
        }
    }
    }
}

/** T-0507 识别导入来源选择：文件（图片/PDF）、相册、相机。 */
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
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = "识别导入",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "选择图片来源；解码后先看页面质量提示，确认后才开始识别",
                    style = TextStyle(fontSize = 14.sp, color = MUTED),
                )
            }
            BasicText(
                text = "返回乐谱",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DISABLED_BG)
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = ACCENT),
            )
        }
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "⚠ $error",
                style = TextStyle(fontSize = 13.sp, color = Color(0xFFB3261E)),
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (source in RecognitionSource.entries) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CARD)
                        .clickable { onChoose(source) }
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                ) {
                    BasicText(
                        text = source.label,
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(text = source.hint, style = TextStyle(fontSize = 13.sp, color = MUTED))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        BasicText(
            text = "后台识别队列",
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(
                text = "选文件：只识别第 1 页",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ACCENT)
                    .clickable { onQueueFile(false) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = Color.White),
            )
            BasicText(
                text = "选 PDF：全部页",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ACCENT)
                    .clickable { onQueueFile(true) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = Color.White),
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "提交后立即回到乐谱；原乐谱先归档，识别在应用内排队。退出 App 不保证继续。",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
        Spacer(Modifier.height(16.dp))
        BasicText(
            text = "提示：TAB 系统不识别，只由算法生成；PDF 多页请在「文件」里选；" +
                "相机/相册不可用时会在这里说明原因并提示改用其他来源。",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
    }
}

private enum class LibrarySort(val label: String) {
    TITLE("标题"),
    COMPOSER("作曲家"),
}

private enum class LibraryView(val label: String) {
    LIST("列表"),
    GRID("网格"),
}

private enum class LibraryFilter(val label: String) {
    ALL("全部"),
    FINGERED("指法谱"),
    ORIGINALS("原乐谱"),
}

@Composable
private fun LibraryScreen(
    entries: List<LibraryEntry>,
    originalEntries: List<OriginalEntry>,
    translationMode: MetadataTranslationMode,
    translations: Map<String, MetadataTranslation>,
    translationNotice: String?,
    queue: RecognitionQueue<QueuedProofreading>,
    onOpenQueue: () -> Unit,
    filter: LibraryFilter,
    onFilterChange: (LibraryFilter) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    sort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    view: LibraryView,
    onViewChange: (LibraryView) -> Unit,
    importing: Boolean,
    error: String?,
    exportMessage: String?,
    exportFailed: Boolean,
    onOpen: (LibraryEntry) -> Unit,
    onOpenOriginal: (OriginalEntry) -> Unit,
    onImport: () -> Unit,
    onImportOriginal: () -> Unit,
    onScanOriginal: () -> Unit,
    onDelete: (LibraryEntry) -> Unit,
    onDeleteOriginal: (OriginalEntry) -> Unit,
    onExport: (LibraryEntry) -> Unit,
    onExportOriginal: (OriginalEntry) -> Unit,
    onRecognizeOriginal: (OriginalEntry) -> Unit,
    onAudioCheck: () -> Unit,
    onTuner: () -> Unit,
    onMetronome: () -> Unit,
    metronomeRunning: Boolean,
    onRecognitionImport: () -> Unit,
    onSettings: () -> Unit,
) {
    val bundledCount = entries.count { it.source == LibrarySource.BUNDLED }
    val userCount = entries.count { it.source == LibrarySource.USER }
    val originalCount = originalEntries.size
    val needle = librarySearchText(query.trim())
    val visibleEntries = entries
        .filter {
            val translated = translations[it.id]
            needle.isEmpty() ||
                librarySearchText(it.title).contains(needle) ||
                librarySearchText(it.composer).contains(needle) ||
                librarySearchText(displayTranslatedTitle(it, translationMode, translated)).contains(needle) ||
                librarySearchText(displayTranslatedComposer(it, translationMode, translated)).contains(needle)
        }
        .let { list ->
            when (sort) {
                LibrarySort.TITLE -> list.sortedWith(
                    compareBy({ librarySearchText(it.title) }, { it.id }),
                )
                LibrarySort.COMPOSER -> list.sortedWith(
                    compareBy(
                        { librarySearchText(it.composer) },
                        { librarySearchText(it.title) },
                        { it.id },
                    ),
                )
            }
        }
    val visibleOriginals = originalEntries.filter {
        needle.isEmpty() ||
            librarySearchText(it.name).contains(needle) ||
            librarySearchText(it.kind).contains(needle)
    }
    // F-1：长按菜单、更多面板与删除确认都只活在本页；实际删除/导出仍回调根作用域。
    var menuScore by remember { mutableStateOf<LibraryEntry?>(null) }
    var menuOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var deletingScore by remember { mutableStateOf<LibraryEntry?>(null) }
    var deletingOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var toolsMenuVisible by remember { mutableStateOf(false) }
    PlatformBackHandler(
        enabled = menuScore != null || menuOriginal != null || toolsMenuVisible ||
            deletingScore != null || deletingOriginal != null,
    ) {
        when {
            deletingScore != null -> deletingScore = null
            deletingOriginal != null -> deletingOriginal = null
            menuScore != null -> menuScore = null
            menuOriginal != null -> menuOriginal = null
            toolsMenuVisible -> toolsMenuVisible = false
        }
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            // 安全区：CMP 的 ComposeUIViewController 内容默认铺满整个屏幕，
            // 不退让就会盖住状态栏（实测顶部标题与「17:03」叠在一起）。
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = "乐谱",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "$bundledCount 首内置示范曲（公有领域）" +
                        if (userCount > 0) " · $userCount 首用户导入" else "",
                    style = TextStyle(fontSize = 14.sp, color = MUTED),
                )
                BasicText(
                    text = "原乐谱 $originalCount 份（只读归档，可在查看器里识别）",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            BasicText(
                text = "识别导入",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ACCENT)
                    .clickable(onClick = onRecognitionImport)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = Color.White),
            )
            Spacer(Modifier.width(12.dp))
            TunerIconButton(onClick = onTuner)
            Spacer(Modifier.width(8.dp))
            MetronomeIconButton(running = metronomeRunning, onClick = onMetronome)
            Spacer(Modifier.width(12.dp))
            BasicText(
                text = "···",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DISABLED_BG)
                    .clickable { toolsMenuVisible = true }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = ACCENT, fontWeight = FontWeight.Bold),
            )
        }
        if (queue.jobs.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            RecognitionQueueBar(queue = queue, onOpen = onOpenQueue)
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = error,
                style = TextStyle(fontSize = 13.sp, color = Color(0xFFB3261E)),
            )
        }
        exportMessage?.let { message ->
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = message,
                style = TextStyle(
                    fontSize = 13.sp,
                    color = if (exportFailed) Color(0xFFB3261E) else ACCENT,
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in LibraryFilter.entries) {
                LibraryFilterChip(
                    label = option.label,
                    active = filter == option,
                ) { onFilterChange(option) }
            }
            BasicText(
                text = "原乐谱只读保存；指法谱仍是 MusicXML。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CARD)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                if (query.isEmpty()) {
                    BasicText(
                        text = "搜索标题 / 作曲家 / 原文件名…",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = INK),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                LibraryFilterChip("清空搜索") { onQueryChange("") }
            }
            BasicText(
                text = "匹配 ${visibleEntries.size} 首指法谱 / ${visibleOriginals.size} 份原乐谱",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(text = "排序", style = TextStyle(fontSize = 12.sp, color = MUTED))
            for (option in LibrarySort.entries) {
                LibraryFilterChip(option.label, active = sort == option) { onSortChange(option) }
            }
            Spacer(Modifier.width(8.dp))
            BasicText(text = "显示", style = TextStyle(fontSize = 12.sp, color = MUTED))
            for (option in LibraryView.entries) {
                LibraryFilterChip(option.label, active = view == option) { onViewChange(option) }
            }
        }
        if (translationNotice != null) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = translationNotice,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = if (translationNotice.contains("失败")) Color(0xFFB3261E) else MUTED,
                ),
            )
        }
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            key(view, filter, sort, query, visibleEntries, visibleOriginals) {
            if (filter != LibraryFilter.ORIGINALS) {
                BasicText(
                    text = "指法谱 · ${visibleEntries.size} 首",
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                if (visibleEntries.isEmpty()) {
                    BasicText(
                        text = "没有匹配的指法谱。",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                if (view == LibraryView.GRID) {
                    for (rowEntries in visibleEntries.chunked(2)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (entry in rowEntries) {
                                val trans = translations[entry.id]
                                LibraryGridCard(
                                    modifier = Modifier.weight(1f),
                                    title = displayTranslatedTitle(entry, translationMode, trans),
                                    subtitle = "${displayTranslatedComposer(entry, translationMode, trans)} · ${entry.summary}",
                                    badge = if (entry.source == LibrarySource.BUNDLED) "内置" else "用户",
                                    onClick = { onOpen(entry) },
                                    onLongClick = { menuScore = entry },
                                )
                            }
                            if (rowEntries.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                } else {
                    for (entry in visibleEntries) {
                        val trans = translations[entry.id]
                        LibraryRow(
                            entry = entry,
                            displayTitle = displayTranslatedTitle(entry, translationMode, trans),
                            displayComposer = displayTranslatedComposer(entry, translationMode, trans),
                            onClick = { onOpen(entry) },
                            onDelete = if (entry.source == LibrarySource.USER) {
                                { deletingScore = entry }
                            } else {
                                null
                            },
                            onExport = if (entry.source == LibrarySource.USER) {
                                { onExport(entry) }
                            } else {
                                null
                            },
                            onLongClick = { menuScore = entry },
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            if (filter != LibraryFilter.FINGERED) {
                BasicText(
                    text = "原乐谱 · ${visibleOriginals.size} 份（PDF / 图片，只读）",
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                    modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                )
                if (visibleOriginals.isEmpty()) {
                    BasicText(
                        text = if (originalEntries.isEmpty()) {
                            "还没有原乐谱。点顶部「导入原乐谱」归档 PDF / 图片，或用「扫描原乐谱」拍照自动裁边转 PDF；再在查看器里识别。"
                        } else {
                            "没有匹配的原乐谱。"
                        },
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                if (view == LibraryView.GRID) {
                    for (rowOriginals in visibleOriginals.chunked(2)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (original in rowOriginals) {
                                LibraryGridCard(
                                    modifier = Modifier.weight(1f),
                                    title = original.name,
                                    subtitle = "${original.kind} · ${original.pageCount} 页 · " +
                                        if (original.linkedScoreId == null) "未识别" else "已识别 → 指法谱",
                                    badge = "原谱",
                                    onClick = { onOpenOriginal(original) },
                                    onLongClick = { menuOriginal = original },
                                )
                            }
                            if (rowOriginals.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                } else {
                    for (original in visibleOriginals) {
                        OriginalRow(
                            entry = original,
                            onClick = { onOpenOriginal(original) },
                            onDelete = { deletingOriginal = original },
                            onLongClick = { menuOriginal = original },
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            }
        }
    }
    // F-1：长按菜单、更多面板与删除确认都在库页之上；删除仍走既有二次确认。
    menuScore?.let { entry ->
        val trans = translations[entry.id]
        LibraryMenuOverlay(
            title = displayTranslatedTitle(entry, translationMode, trans),
            subtitle = displayTranslatedComposer(entry, translationMode, trans),
            items = scoreMenuCommands(entry).map { command ->
                LibraryMenuItem(
                    label = command.label,
                    destructive = command == LibraryMenuCommand.DELETE,
                    onClick = {
                        when (command) {
                            LibraryMenuCommand.OPEN -> onOpen(entry)
                            LibraryMenuCommand.RECOGNIZE -> Unit
                            LibraryMenuCommand.EXPORT -> onExport(entry)
                            LibraryMenuCommand.DELETE -> deletingScore = entry
                        }
                    },
                )
            },
            onDismiss = { menuScore = null },
        )
    }
    menuOriginal?.let { original ->
        LibraryMenuOverlay(
            title = original.name,
            subtitle = "${original.kind} · ${original.pageCount} 页 · 只读归档",
            items = originalMenuCommands().map { command ->
                LibraryMenuItem(
                    label = command.label,
                    destructive = command == LibraryMenuCommand.DELETE,
                    onClick = {
                        when (command) {
                            LibraryMenuCommand.OPEN -> onOpenOriginal(original)
                            LibraryMenuCommand.RECOGNIZE -> onRecognizeOriginal(original)
                            LibraryMenuCommand.EXPORT -> onExportOriginal(original)
                            LibraryMenuCommand.DELETE -> deletingOriginal = original
                        }
                    },
                )
            },
            onDismiss = { menuOriginal = null },
        )
    }
    if (toolsMenuVisible) {
        LibraryMenuOverlay(
            title = "更多",
            subtitle = "导入 MusicXML、导入/扫描原乐谱、听音自检与设置",
            items = buildList {
                if (!importing) {
                    add(LibraryMenuItem("导入 MusicXML") { onImport() })
                }
                add(LibraryMenuItem("导入原乐谱") { onImportOriginal() })
                add(LibraryMenuItem("扫描原乐谱") { onScanOriginal() })
                add(LibraryMenuItem("听音自检") { onAudioCheck() })
                add(LibraryMenuItem("设置") { onSettings() })
            },
            onDismiss = { toolsMenuVisible = false },
        )
    }
    deletingScore?.let { entry ->
        val trans = translations[entry.id]
        LibraryDeleteConfirmDialog(
            title = "删除这首指法谱？",
            message = "将删除《${displayTranslatedTitle(entry, translationMode, trans)}》及其批注；原乐谱归档不受影响。",
            onCancel = { deletingScore = null },
            onDelete = {
                deletingScore = null
                onDelete(entry)
            },
        )
    }
    deletingOriginal?.let { original ->
        LibraryDeleteConfirmDialog(
            title = "删除这份原乐谱？",
            message = "将删除原乐谱「${original.name}」及它与指法谱的链接；已生成的指法谱保留。",
            onCancel = { deletingOriginal = null },
            onDelete = {
                deletingOriginal = null
                onDeleteOriginal(original)
            },
        )
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridCard(
    modifier: Modifier,
    title: String,
    subtitle: String,
    badge: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit = onClick,
) {
    Column(
        modifier = modifier
            .height(120.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        BasicText(
            text = badge,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(DISABLED_BG)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            style = TextStyle(fontSize = 10.sp, color = ACCENT),
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = title,
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = subtitle,
            style = TextStyle(fontSize = 12.sp, color = MUTED),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibraryFilterChip(label: String, active: Boolean = false, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ACCENT else DISABLED_BG)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 7.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) Color.White else INK,
        ),
        maxLines = 1,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OriginalRow(
    entry: OriginalEntry,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onLongClick: () -> Unit = onClick,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = entry.name,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            val link = entry.linkedScoreId?.let { " · 已识别 → 指法谱" } ?: " · 未识别"
            BasicText(
                text = "${entry.kind} · ${entry.pageCount} 页 · 只读$link",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = "删除",
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(DISABLED_BG)
                .clickable(onClick = onDelete)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            style = TextStyle(fontSize = 13.sp, color = DISABLED_FG),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryRow(
    entry: LibraryEntry,
    displayTitle: String,
    displayComposer: String,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    onExport: (() -> Unit)?,
    onLongClick: () -> Unit = onClick,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = displayTitle,
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "$displayComposer · ${entry.summary}",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onDelete != null) {
            Spacer(Modifier.width(10.dp))
            BasicText(
                text = "删除",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DISABLED_BG)
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                style = TextStyle(fontSize = 13.sp, color = DISABLED_FG),
            )
        }
        if (onExport != null) {
            Spacer(Modifier.width(6.dp))
            BasicText(
                text = "导出",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DISABLED_BG)
                    .clickable(onClick = onExport)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                style = TextStyle(fontSize = 13.sp, color = ACCENT),
            )
        }
    }
}

@Composable
private fun AudioCheckScreen(
    autoStart: Boolean,
    autoLoopback: Boolean = false,
    onBack: () -> Unit,
) {
    val session = remember { AudioCaptureSession(createPlatformAudioCapture()) }
    val loopback = remember { createAcousticLoopback() }
    var snap by remember { mutableStateOf(session.snapshot()) }
    var loopbackRunning by remember { mutableStateOf(false) }
    var loopbackResult by remember { mutableStateOf<AcousticLoopbackResult?>(null) }
    val scrollState = rememberScrollState()
    LaunchedEffect(loopbackResult) {
        // 结果卡片在自检页最下方；测完自动滚过去，无头真机截图也能看到结果。
        if (loopbackResult != null) scrollState.scrollTo(scrollState.maxValue)
    }
    val runLoopback: () -> Unit = {
        if (!loopbackRunning) {
            // 同一个音频会话不能被采集引擎与回环引擎同时占用：先停采集。
            session.stop()
            loopbackRunning = true
            loopbackResult = null
            loopback.run(5) { result ->
                loopbackResult = result
                loopbackRunning = false
                snap = session.snapshot()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (autoStart) session.start()
        if (autoLoopback) {
            // 等首帧与权限状态稳定；真机的麦克风权限此前已由自检授予。
            delay(500)
            runLoopback()
        }
        while (true) {
            snap = session.snapshot()
            delay(100)
        }
    }
    DisposableEffect(Unit) {
        onDispose { session.stop() }
    }

    val statusText = when (snap.status) {
        CaptureStatus.IDLE -> "未开始"
        CaptureStatus.STARTING -> "等待麦克风…"
        CaptureStatus.RUNNING -> "采集中"
        CaptureStatus.ERROR -> "出错"
    }
    val statusColor = when (snap.status) {
        CaptureStatus.RUNNING -> Color(0xFF2E7D32)
        CaptureStatus.ERROR -> Color(0xFFB3261E)
        else -> MUTED
    }
    val level = ((snap.inputLevel.rmsDbfs + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "← 乐谱",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DISABLED_BG)
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = ACCENT),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = "听音自检",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                BasicText(
                    text = "T-0501 采集 + T-0502 起音检测 · ${snap.platformName}",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
            BasicText(
                text = statusText,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = statusColor),
            )
        }

        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "输入电平",
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.weight(1f))
                BasicText(
                    text = "${fmt1(snap.inputLevel.rmsDbfs)} dBFS · 峰值 ${fmt1(snap.inputLevel.peakDbfs)} dB",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DISABLED_BG),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(level)
                        .fillMaxHeight()
                        .background(if (snap.inputLevel.peakDbfs > -3.0) Color(0xFFB3261E) else ACCENT),
                )
            }
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = "门限（噪声底）${fmt1(snap.noiseFloorDbfs)} dBFS。降噪只压间歇噪声；" +
                    "与琴声同时存在的宽带噪声不会被压掉。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            if (snap.message != null) {
                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = snap.message.orEmpty(),
                    style = TextStyle(
                        fontSize = 13.sp,
                        color = if (snap.status == CaptureStatus.ERROR) Color(0xFFB3261E) else ACCENT,
                    ),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState),
        ) {
            AudioStat("采样率", if (snap.sampleRateHz == 0) "—" else "${snap.sampleRateHz} Hz")
            AudioStat("内部重分块", if (snap.frameSizeSamples == 0) "—" else "${snap.frameSizeSamples} 帧 / 块")
            AudioStat(
                "平台回调块（实测）",
                if (snap.blocks == 0L) "—" else
                    "${snap.lastBlockFrames} 帧（最小 ${snap.minBlockFrames} / 最大 ${snap.maxBlockFrames}，" +
                        "${snap.blocks} 块）",
            )
            AudioStat("已收块 / 已出帧", "${snap.blocks} / ${snap.chunks}")
            AudioStat("样本数 / 丢样本", "${snap.samplesReceived} / ${snap.droppedSamples}")
            AudioStat("DSP 平均 / 峰值", "${fmt2(snap.dspAvgMillis)} / ${fmt2(snap.dspMaxMillis)} ms")
            AudioStat(
                "结构延迟估计",
                snap.estimatedLatencyMillis?.let { "${fmt1(it)} ms（IO 缓冲 + 引擎报告，不是声学实测）" }
                    ?: "—",
            )
            AudioStat(
                "实测采集→回调",
                snap.measuredLatency?.let {
                    "平均 ${fmt1(it.avgMillis)} ms（最小 ${fmt1(it.minMillis)} / 最大 ${fmt1(it.maxMillis)}，" +
                        "${it.samples} 块，按输入时间戳测量）"
                } ?: "—（真机采集中自动测量）",
            )
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = "起音检测（T-0502）",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            AudioStat("起音数", "${snap.onsets}")
            AudioStat(
                "最近起音",
                snap.lastOnsetSeconds?.let { "${fmt2(it)} s · 置信 ${fmt2(snap.lastOnsetConfidence ?: 0.0)}" }
                    ?: "—",
            )
            AudioStat(
                "最近强度",
                snap.lastOnsetStrength?.let { fmt2(it) } ?: "—",
            )
            AudioStat("起音检测耗时（平均）", "${fmt2(snap.onsetDspAvgMillis)} ms / 块")
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = "音高检测（T-0503 · 概率 YIN）",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            AudioStat("已完成分析", "${snap.pitches} 次" + if (snap.droppedPitchWindows > 0) "（丢弃 ${snap.droppedPitchWindows} 窗）" else "")
            AudioStat("最近音高", pitchText(snap))
            AudioStat(
                "频率 / 音分",
                snap.lastPitchFrequencyHz?.let { hz ->
                    "${fmt2(hz)} Hz · ${signedCents(snap.lastPitchCents ?: 0.0)} 音分"
                } ?: "—",
            )
            AudioStat(
                "置信度 / 起点",
                snap.lastPitchConfidence?.let { conf ->
                    "${fmt2(conf)}" + (snap.lastPitchTimeSeconds?.let { t -> " · ${fmt2(t)} s" } ?: "")
                } ?: "—",
            )
            AudioStat("音高检测耗时（平均 / 峰值）", "${fmt2(snap.pitchDspAvgMillis)} / ${fmt2(snap.pitchDspMaxMillis)} ms / 窗")
            if (loopback.available) {
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CARD)
                        .padding(16.dp),
                ) {
                    BasicText(
                        text = "声学回环自检（T-0007 · 扬声器 → 麦克风）",
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = "平台：${loopback.platformName}",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )
                    Spacer(Modifier.height(6.dp))
                    val result = loopbackResult
                    if (result != null) {
                        BasicText(
                            text = result.medianRoundTripMillis?.let {
                                "中位 ${fmt1(it)} ms · ${result.roundTripMillis.size}/${result.attempts} 次检出" +
                                    (if (result.failures > 0) "（未检出 ${result.failures} 次）" else "")
                            } ?: "未检出回环（尝试 ${result.attempts} 次）",
                            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
                        )
                        if (result.roundTripMillis.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            BasicText(
                                text = "逐次：" + result.roundTripMillis.joinToString("、") { "${fmt1(it)} ms" },
                                style = TextStyle(fontSize = 12.sp, color = MUTED),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = result.message,
                            style = TextStyle(fontSize = 12.sp, color = MUTED),
                        )
                    } else {
                        BasicText(
                            text = if (loopbackRunning) {
                                "正在测量：先收音 250 ms 定阈值，再播放 5 次点击并检测回声…"
                            } else {
                                "点下方按钮连测 5 次。口径：播放节点渲染点击起音 → 麦克风捕获起音；" +
                                    "测量期间保持环境安静、别戴耳机。"
                            },
                            style = TextStyle(fontSize = 12.sp, color = MUTED),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    BasicText(
                        text = if (loopbackRunning) "测量中…" else "声学回环自检（5 次）",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (loopbackRunning) DISABLED_BG else ACCENT)
                            .clickable(enabled = !loopbackRunning) { runLoopback() }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (loopbackRunning) DISABLED_FG else Color.White,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "这一页验证「麦克风 → Float PCM → 降噪 → 固定帧长 → 起音 → 音高」。" +
                    "起音后等 30 ms 再取 70 ms 窗做概率 YIN，所以音高比起音晚约 0.1 s 出现。" +
                    "节拍对齐、错误分级在 T-0504/T-0505；「实测采集→回调」按输入时间戳测量，" +
                    "不含扬声器回放与空气传播；声学回环在下方单独实测。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }

        Spacer(Modifier.height(14.dp))
        Row {
            val canAct = snap.status != CaptureStatus.STARTING
            BasicText(
                text = when {
                    snap.status == CaptureStatus.RUNNING -> "停止采集"
                    snap.status == CaptureStatus.ERROR -> "重试"
                    else -> "开始采集"
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (canAct) ACCENT else DISABLED_BG)
                    .clickable(enabled = canAct) {
                        if (snap.status == CaptureStatus.RUNNING) {
                            session.stop()
                        } else {
                            session.start()
                        }
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canAct) Color.White else DISABLED_FG,
                ),
            )
            Spacer(Modifier.width(12.dp))
            BasicText(
                text = "停止不会释放权限；下次开始不再弹窗。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                modifier = Modifier.align(Alignment.CenterVertically),
            )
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
        CaptureStatus.STARTING -> "等待麦克风…"
        CaptureStatus.RUNNING -> "听音中"
        CaptureStatus.ERROR -> "采集出错"
    }
    val statusColor = when (status) {
        CaptureStatus.RUNNING -> Color(0xFF2E7D32)
        CaptureStatus.ERROR -> Color(0xFFB3261E)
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
                text = "听音校准",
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
            text = "边弹边听：光标跟随演奏推进；错音只标记不打断；置信度 <0.6 不计入正确率。",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = statusText,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = statusColor),
            )
            state?.estimatedLatencyMillis?.let { ms ->
                Spacer(Modifier.weight(1f))
                BasicText(
                    text = "结构延迟约 ${fmt1(ms)} ms",
                    style = TextStyle(fontSize = 11.sp, color = MUTED),
                )
            }
        }
        val message = state?.message
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = message,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = if (status == CaptureStatus.ERROR) Color(0xFFB3261E) else ACCENT,
                ),
            )
        }

        Spacer(Modifier.height(10.dp))
        BasicText(text = "判定严格度（下次开始生效）", style = TextStyle(fontSize = 12.sp, color = MUTED))
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val current = state?.strictness ?: Strictness.STANDARD
            ToolButton(
                label = "严格",
                enabled = !running,
                active = current == Strictness.STRICT,
                onClick = { onStrictness(Strictness.STRICT) },
            )
            Spacer(Modifier.width(6.dp))
            ToolButton(
                label = "标准",
                enabled = !running,
                active = current == Strictness.STANDARD,
                onClick = { onStrictness(Strictness.STANDARD) },
            )
            Spacer(Modifier.width(6.dp))
            ToolButton(
                label = "宽松",
                enabled = !running,
                active = current == Strictness.LENIENT,
                onClick = { onStrictness(Strictness.LENIENT) },
            )
        }

        Spacer(Modifier.height(12.dp))
        if (report != null && digest != null) {
            PracticeReportView(report, digest)
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "转谱出口（单声部）",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "把这次演奏听到的音整理成可编辑谱面草稿并存入乐谱。不检测休止，" +
                    "复调或节奏没落在网格上会要求人工校对。",
                style = TextStyle(fontSize = 11.sp, color = MUTED, lineHeight = 16.sp),
            )
            Spacer(Modifier.height(6.dp))
            PanelButton(
                label = if (transcriptionBusy) "正在导出…" else "导出转谱到乐谱",
                enabled = !transcriptionBusy,
                onClick = onExportTranscription,
            )
            transcriptionMessage?.let { message ->
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = message,
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = if (transcriptionIsError) Color(0xFFB3261E) else ACCENT,
                        lineHeight = 16.sp,
                    ),
                )
            }
        } else if (live != null && live.active) {
            PracticeLiveView(live)
            // T-0602：忽略误报率的真实用户动作入口（契约 ignored_error_note_ids）。
            if (live.problems.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                PanelButton(label = "把最近一条错音记为误报", enabled = true, onClick = onIgnoreLastError)
            }
        } else {
            BasicText(
                text = "点「开始听音」后对着麦克风弹奏。演奏按谱面顺序推进；等不到音高的起音会按" +
                    "「无法判定」处理并排除在正确率之外。",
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
                    label = if (report != null) "再练一次" else if (status == CaptureStatus.ERROR) "重试" else "开始听音",
                    enabled = canStart,
                    onClick = onStart,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = "采集：${state?.platformName?.ifEmpty { "—" } ?: "—"} · 端到端延迟为起音到判定，" +
                "不含屏幕刷新与真机声学延迟（T-0007 未测）。",
            style = TextStyle(fontSize = 10.sp, color = MUTED),
        )
    }
}

@Composable
private fun PracticeLiveView(live: PracticeLiveSnapshot) {
    BasicText(
        text = "当前第 ${(live.cursorMeasureIndex ?: 0) + 1} 小节",
        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
    )
    Spacer(Modifier.height(6.dp))
    Row {
        BasicText(text = "已判定 ${live.judged} 音", style = TextStyle(fontSize = 12.sp, color = MUTED))
        Spacer(Modifier.weight(1f))
        BasicText(
            text = "正确 ${live.correct} · 错 ${live.wrong} · 漏 ${live.missed}",
            style = TextStyle(fontSize = 12.sp, color = INK),
        )
    }
    Spacer(Modifier.height(2.dp))
    Row {
        BasicText(
            text = "无法判定 ${live.undetermined} · 等待音高 ${live.pending}",
            style = TextStyle(fontSize = 12.sp, color = MUTED),
        )
        Spacer(Modifier.weight(1f))
        BasicText(
            text = "起音 ${live.onsets} / 音高 ${live.pitches}",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
    }
    live.lastNote?.let { mark ->
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "最近：第 ${mark.linearIndex + 1} 音 → ${judgementLabel(mark.judgement)}",
            style = TextStyle(fontSize = 13.sp, color = judgementColor(mark.judgement)),
        )
    }
    if (live.degraded) {
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "这一段检测到轮指/快速分解：已降级为只判起音，音高不参与评分。",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFFE08A1E)),
        )
    }
}

@Composable
private fun PracticeReportView(
    report: com.guitarscore.contract.PracticeReport,
    digest: PracticeDigest,
) {
    val summary = report.summary
    val accuracy = summary.accuracy
    BasicText(text = "本次报告", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK))
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            text = accuracy?.let { "${(it * 100).roundToInt()}%" } ?: "—",
            style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = INK),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            BasicText(
                text = "正确率 = 正确 / (已判定 − 无法判定)",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
            )
            BasicText(
                text = "计分 ${summary.accuracy_denominator} 音 · 正确 ${summary.correct_notes} · " +
                    "错 ${summary.wrong_notes} · 漏 ${summary.missed_notes}",
                style = TextStyle(fontSize = 12.sp, color = INK),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    BasicText(
        text = "多音 ${summary.extra_notes} · 无法判定 ${summary.undetermined_notes} · 谱面共 ${summary.total_notes} 音",
        style = TextStyle(fontSize = 12.sp, color = MUTED),
    )
    if (report.degradation.reason != null) {
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = "部分段落只判起音（${report.degradation.reason}），音高未参与评分。",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFFE08A1E)),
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
            text = "已忽略 ${digest.ignored_errors} 个误报 · 手工纠正 ${digest.corrected_notes} 个判定",
            style = TextStyle(fontSize = 11.sp, color = MUTED),
        )
    }
}

@Composable
private fun PracticeMeasureRow(measure: MeasureDigest) {
    val color = when {
        measure.problemNotes > 0 -> Color(0xFFB3261E)
        measure.undetermined > 0 -> ACCENT
        else -> Color(0xFF2E7D32)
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
            text = "${measure.total} 音 · 正确率 " +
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
            color = if (enabled) Color.White else DISABLED_FG,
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

private fun judgementColor(judgement: Judgement): Color = when (judgement) {
    Judgement.CORRECT -> Color(0xFF2E7D32)
    Judgement.WRONG -> Color(0xFFB3261E)
    Judgement.MISSED -> Color(0xFFE08A1E)
    Judgement.EXTRA -> Color(0xFFE08A1E)
    Judgement.UNDETERMINED -> MUTED
}

@Composable
private fun AudioStat(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
    ) {
        BasicText(text = label, style = TextStyle(fontSize = 14.sp, color = MUTED))
        Spacer(Modifier.weight(1f))
        BasicText(text = value, style = TextStyle(fontSize = 14.sp, color = INK))
    }
}

private fun fmt1(value: Double): String = "${((value * 10.0).roundToInt() / 10.0)}"

private fun fmt2(value: Double): String = "${((value * 100.0).roundToInt() / 100.0)}"

/** 音分带符号显示：偏低是负的，把「-」显式写出来。 */
private fun signedCents(cents: Double): String {
    val rounded = (cents * 10.0).roundToInt() / 10.0
    return if (rounded > 0.0) "+$rounded" else "$rounded"
}

/**
 * 音高文本：`detected` 为假时显示「未检出」，而不是把 null 塞进界面。
 * 名字直接由 MIDI 号推，避免为了一行文案把 core/model 的 Pitch 带进界面层。
 */
private fun pitchText(snap: CaptureSnapshot): String {
    val midi = snap.lastPitchMidi ?: return "未检出"
    val names = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val name = names[midi % 12] + (midi / 12 - 1)
    return "$name（MIDI $midi）"
}

@Composable
private fun ReaderScreen(
    entry: LibraryEntry,
    library: UserLibrary,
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
    annotationLevel: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    onChangeAnnotationLevel: (AnnotationLevel) -> Unit = {},
    showTabRhythm: Boolean = true,
    keepAwakeEnabled: Boolean = false,
    onScoreSaved: () -> Unit = {},
    onOpenTuner: () -> Unit = {},
    onOpenMetronome: () -> Unit = {},
    metronomeRunning: Boolean = false,
    linkedOriginal: OriginalEntry? = null,
    onOpenOriginal: (OriginalEntry) -> Unit = {},
    queue: RecognitionQueue<QueuedProofreading> = RecognitionQueue(),
    onOpenQueue: () -> Unit = {},
    /** 原乐谱/识别队列以浮层盖在看谱页上时禁用隐形的点按/轻扫，避免穿透操作乐谱。 */
    modalOverlayOpen: Boolean = false,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // T-0602：一次「打开这首歌」的会话 id，把 score_open / solve / edit / practice 串起来。
    val scoreSession = remember(entry.id) { AppTelemetry.newSessionId() }
    var document by remember { mutableStateOf<ScoreDocument?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var pageIndex by remember { mutableStateOf(initialPage.coerceAtLeast(0)) }
    // F-1 / forScore：默认不显示工具栏，把面积全部让给谱面；轻点中间显示/收起，双击中间显示选项。
    var chromeVisible by remember(entry.id) { mutableStateOf(false) }
    var displayOptionsVisible by remember(entry.id) { mutableStateOf(false) }
    // P2-2：Android 返回键先关显示选项浮层，不要直接退出整首曲子的看谱页。
    PlatformBackHandler(enabled = displayOptionsVisible && !modalOverlayOpen) {
        displayOptionsVisible = false
    }
    var player by remember { mutableStateOf<PlaybackPlayer?>(null) }
    var audioReady by remember { mutableStateOf(false) }
    var audioError by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loopEnabled by remember { mutableStateOf(false) }
    var speedIndex by remember { mutableStateOf(0) }
    var currentRate by remember { mutableStateOf(SPEED_STEPS[0]) }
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
    // 覆盖层正在落笔（由覆盖层经同步通道通知）：期间禁用翻页按钮，避免掌缘误翻。
    var pointerActive by remember(entry.id) { mutableStateOf(false) }
    var readerZoomMode by remember(entry.id) {
        mutableStateOf(
            if (kotlin.math.abs(initialZoom - 1f) < 0.001f) {
                ReaderZoomMode.FIT_WIDTH
            } else {
                ReaderZoomMode.CUSTOM
            },
        )
    }
    var readerCustomZoom by remember(entry.id) { mutableStateOf(readerClampZoom(initialZoom)) }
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

    // 实时校准（T-0508）：采集 → 起音/音高 → PracticeSession → 校准器；界面只拿只读快照。
    var practiceMode by remember(entry.id) { mutableStateOf(initialPractice) }
    var practiceController by remember(entry.id) { mutableStateOf<PracticeController?>(null) }
    var practiceState by remember(entry.id) { mutableStateOf<PracticeUiState?>(null) }
    var practiceStrictness by remember(entry.id) { mutableStateOf(Strictness.STANDARD) }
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
    // forScore 的隐形手势只在纯看谱时生效；批注、编辑、校准各自处理触摸。
    val readerGesturesEnabled = !annotationMode && !editMode && !practiceMode && !modalOverlayOpen
    val turnReaderPage: (ReaderTapZone) -> Unit = { zone ->
        val doc = document
        if (doc != null) {
            when (zone) {
                ReaderTapZone.PREVIOUS_PAGE ->
                    ReaderSpread.previousStart(pageIndex, doc.pageCount, spread = false)?.let { pageIndex = it }
                ReaderTapZone.NEXT_PAGE ->
                    ReaderSpread.nextStart(pageIndex, doc.pageCount, spread = false)?.let { pageIndex = it }
                ReaderTapZone.CENTER -> Unit
            }
        }
    }

    // 换曲子时重新装载。读盘、求解都是 CPU/IO 活，必须离开主线程（A4：不在主线程调 solve）。
    LaunchedEffect(entry.id) {
        val loadStarted = TimeSource.Monotonic.markNow()
        loading = true
        document = null
        error = null
        player = null
        audioReady = false
        audioError = null
        playing = false
        loopEnabled = false
        pageIndex = initialPage.coerceAtLeast(0)
        speedIndex = 0
        currentRate = SPEED_STEPS[0]
        performanceMode = initialPerformance
        annotationMode = initialAnnotation
        annotationDoc = AnnotationDocument(entry.id)
        annotationLoaded = false
        annotationSaveFailed = false
        pointerActive = false
        readerZoomMode = if (kotlin.math.abs(initialZoom - 1f) < 0.001f) {
            ReaderZoomMode.FIT_WIDTH
        } else {
            ReaderZoomMode.CUSTOM
        }
        readerCustomZoom = readerClampZoom(initialZoom)
        editHost = null
        editMode = initialEdit || initialEditDemo
        editRows = emptyList()
        editSelectedId = null
        editOptions = emptyList()
        editMessage = null
        editMessageIsError = false
        editBusy = false
        practiceController?.release()
        practiceController = null
        practiceState = null
        practiceMode = initialPractice
        practiceStrictness = Strictness.STANDARD
        val bytes = withContext(Dispatchers.Default) { library.readBytes(entry) }
        if (bytes == null) {
            error = "找不到曲谱资源：${entry.id}"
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
        // T-0602：装载成功后的批注等步骤不属于核心管线；失败时不重复记 score_open。
        var loadCoreOk = false
        try {
            // T-0602：核心装载管线执行期间写运行标记——原生信号崩溃时下次启动也能报出符号。
            AppTelemetry.beginOperation("ScoreDocumentBuilder.buildEditHost")
            val loaded = try {
                withContext(Dispatchers.Default) {
                    val host = ScoreDocumentBuilder.buildEditHost(entry, bytes, effectiveAnnotation)
                    // --edit-demo：在后台完成一次确定性改指法 + 页面重排（不占主线程）。
                    val demo = if (initialEditDemo) host.applyEditDemo() else null
                    val rows = host.rows()
                    val wantsEdit = initialEdit || initialEditDemo
                    val selected = if (wantsEdit) demo?.noteId ?: rows.firstOrNull()?.noteId else null
                    val options = selected?.let { host.optionsFor(it) } ?: emptyList()
                    LoadedEditState(host, rows, selected, options, demo, wantsEdit)
                }
            } finally {
                AppTelemetry.endOperation()
            }
            editHost = loaded.host
            document = loaded.host.document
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
                editSelectedId = loaded.selected
                editOptions = loaded.options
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
            error = t.message ?: t::class.simpleName ?: "未知错误"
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
    LaunchedEffect(pageIndex) { syncBridge.notifyFromViewport(AnnotationSyncEvent.PAGE_TURN) }
    LaunchedEffect(annotationMode, performanceMode) {
        syncBridge.notifyFromViewport(AnnotationSyncEvent.MODE_SWITCH)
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

    // 实时校准（T-0508）：进入模式且曲子装载完成后创建控制器；离开/换曲时释放采集。
    // 控制器持有时间轴，界面只通过 practiceState 读快照（F-04 的边界不变）。
    LaunchedEffect(practiceMode, document, editHost) {
        if (practiceMode && practiceController == null) {
            val host = editHost
            val doc = document
            if (host != null && doc != null) {
                val created = PracticeController(
                    platform = createPlatformAudioCapture(),
                    timeline = host.practiceTimeline(),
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
                val page = doc.cursorPageOf(index)
                if (page != null && page != pageIndex) pageIndex = page
            }
        }
    }

    // --autoplay：音频就绪后自动起播一次（无头模拟器验收播放/光标用，不是用户入口）。
    var autoStarted by remember { mutableStateOf(false) }
    LaunchedEffect(player, autoplay) {
        val p = player ?: return@LaunchedEffect
        if (autoplay && !autoStarted) {
            autoStarted = true
            if (p.start()) playing = true
        }
    }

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
            if (doc != null && page != null) {
                if (page != pageIndex) pageIndex = page
            }
            if (!p.isPlaying) {
                playing = false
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
            onOpenTuner = onOpenTuner,
            onOpenMetronome = onOpenMetronome,
            onExit = { performanceMode = false },
        )
        return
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
        exitPractice()
        editMode = false
        annotationMode = false
        pointerActive = false
        player?.let { p ->
            if (p.isPlaying) {
                p.pause()
                playing = false
            }
        }
        practiceStrictness = Strictness.STANDARD
        practiceMode = true
    }

    fun toggleEditMode() {
        val next = !editMode
        editMode = next
        if (!next) return
        // 编辑和手写批注互斥：笔在谱面上画会挡住/误触编辑行，进编辑就收起批注。
        exitPractice()
        annotationMode = false
        pointerActive = false
        editMessage = null
        editMessageIsError = false
        val host = editHost
        if (host == null || !host.canEdit) {
            editRows = host?.rows() ?: emptyList()
            editSelectedId = null
            editOptions = emptyList()
            return
        }
        scope.launch {
            val snapshot = withContext(Dispatchers.Default) {
                val rows = host.rows()
                val selected = editSelectedId?.takeIf { id -> rows.any { it.noteId == id } }
                    ?: rows.firstOrNull()?.noteId
                EditPanelSnapshot(
                    rows = rows,
                    selectedNoteId = selected,
                    options = selected?.let { host.optionsFor(it) } ?: emptyList(),
                )
            }
            editRows = snapshot.rows
            editSelectedId = snapshot.selectedNoteId
            editOptions = snapshot.options
        }
    }

    fun selectEditNote(noteId: String) {
        if (editBusy) return
        editSelectedId = noteId
        editMessage = null
        editMessageIsError = false
        val host = editHost
        if (host == null) {
            editOptions = emptyList()
            return
        }
        scope.launch {
            val options = withContext(Dispatchers.Default) { host.optionsFor(noteId) }
            // 快速连点时只采用最后一次选中音的结果。
            if (editSelectedId == noteId) editOptions = options
        }
    }

    fun applyEditOption(option: FingeringEditOptionView) {
        val host = editHost ?: return
        val noteId = editSelectedId ?: return
        if (editBusy) return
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
            } finally {
                editBusy = false
            }
        }
    }

    fun toggleEditLock(noteId: String) {
        val host = editHost ?: return
        if (editBusy) return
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
                if (state.locked == null) {
                    editMessage = "这个音当前无法锁定"
                    editMessageIsError = true
                } else {
                    editMessage = if (state.locked) {
                        "已锁定：重算不会改这个音"
                    } else {
                        "已解锁：下一次重算可能改回这个音"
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        if (chromeVisible) {
            TopBar(
                entry = entry,
                pageLabel = document?.let { ReaderSpread.pageLabel(pageIndex, it.pageCount, spread = false) },
                onBack = onBack,
                onTuner = onOpenTuner,
                onMetronome = onOpenMetronome,
                metronomeRunning = metronomeRunning,
                linkedOriginal = linkedOriginal,
                onOpenOriginal = onOpenOriginal,
                onPerformance = {
                    // 进演奏模式前先停掉整页播放：演奏模式有自己的自动推进，不让两套时钟一起跑。
                    exitPractice()
                    player?.let { p ->
                        if (p.isPlaying) {
                            p.pause()
                            playing = false
                        }
                    }
                    performanceMode = true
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
        val readerZoomPercent = readerDisplayPercent(readerZoom, readerSlotWidthPx, readerPageWidthLogical)
        val applyReaderZoom: (Float) -> Unit = { requested ->
            val next = readerClampZoom(requested)
            if (next != readerCustomZoom || readerZoomMode != ReaderZoomMode.CUSTOM) {
                readerCustomZoom = next
                readerZoomMode = ReaderZoomMode.CUSTOM
            }
        }
        val setReaderZoomMode: (ReaderZoomMode) -> Unit = { mode ->
            if (mode != readerZoomMode) readerZoomMode = mode
        }
        LaunchedEffect(readerZoom) { syncBridge.notifyFromViewport(AnnotationSyncEvent.ZOOM) }

        if (chromeVisible) {
        ReaderToolsBar(
            zoomPercent = readerZoomPercent,
            zoomMode = readerZoomMode,
            annotationMode = annotationMode,
            canUndo = visiblePages.any { annotationDoc.strokesOnPage(it).isNotEmpty() },
            saveFailed = annotationSaveFailed,
            pointerActive = pointerActive,
            annotation = effectiveAnnotation,
            annotationEnabled = !editMode,
            onCycleAnnotation = {
                val levels = AnnotationLevel.entries
                val next = levels[(annotationLevel.ordinal + 1) % levels.size]
                onChangeAnnotationLevel(next)
            },
            onZoomOut = { applyReaderZoom(readerZoom / READER_ZOOM_STEP) },
            onZoomIn = { applyReaderZoom(readerZoom * READER_ZOOM_STEP) },
            onWholePage = { setReaderZoomMode(ReaderZoomMode.WHOLE_PAGE) },
            onFitWidth = { setReaderZoomMode(ReaderZoomMode.FIT_WIDTH) },
            onActualSize = { setReaderZoomMode(ReaderZoomMode.ACTUAL) },
            editMode = editMode,
            practiceMode = practiceMode,
            onToggleEdit = { toggleEditMode() },
            onTogglePractice = { togglePractice() },
            onToggleAnnotation = {
                val next = !annotationMode
                annotationMode = next
                pointerActive = false
                // 批注与编辑/校准互斥：打开批注就退出它们，几个模式不抢同一块谱面。
                if (next && editMode) editMode = false
                if (next) exitPractice()
            },
            onUndo = { annotationDoc = AnnotationEditing.undoOnPages(annotationDoc, visiblePages) },
            onClearPage = {
                annotationDoc = AnnotationEditing.clearPages(annotationDoc, visiblePages)
                pointerActive = false
            },
        )
        }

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
                error != null -> BasicText(
                    text = "加载失败：$error",
                    style = TextStyle(fontSize = 15.sp, color = Color(0xFFB3261E)),
                )
                doc != null -> {
                    val page: @Composable (Int) -> Unit = { pageToDraw ->
                        PagePane(
                            document = doc,
                            pageIndex = pageToDraw,
                            player = if (practiceMode) null else player,
                            frameTick = frameTick,
                            zoom = readerZoom,
                            onZoomChange = applyReaderZoom,
                            annotationMode = annotationMode,
                            annotationStrokes = annotationDoc.strokes,
                            syncBridge = syncBridge,
                            practiceLive = if (practiceMode) ({ practiceController?.live() }) else null,
                            practiceMarks = if (practiceMode) practiceState?.live?.problems.orEmpty() else emptyList(),
                            onStrokeCommitted = { stroke ->
                                annotationDoc = AnnotationEditing.addStroke(annotationDoc, stroke)
                            },
                            showTabRhythm = showTabRhythm,
                            onTapZone = if (readerGesturesEnabled) {
                                { zone ->
                                    when (zone) {
                                        ReaderTapZone.CENTER -> chromeVisible = !chromeVisible
                                        else -> turnReaderPage(zone)
                                    }
                                }
                            } else {
                                null
                            },
                            onDoubleTapZone = if (readerGesturesEnabled) {
                                { zone ->
                                    when (zone) {
                                        ReaderTapZone.CENTER -> displayOptionsVisible = true
                                        else -> turnReaderPage(zone)
                                    }
                                }
                            } else {
                                null
                            },
                            onLongPress = if (readerGesturesEnabled) {
                                {
                                    annotationMode = true
                                    pointerActive = false
                                    chromeVisible = true
                                }
                            } else {
                                null
                            },
                            onSwipe = if (readerGesturesEnabled) {
                                { zone -> turnReaderPage(zone) }
                            } else {
                                null
                            },
                            gestureEnabled = !modalOverlayOpen,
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
                                    practiceStrictness = value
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
                            EditSidePanel(
                                canEdit = editHost?.canEdit == true,
                                rows = editRows,
                                selectedNoteId = editSelectedId,
                                options = editOptions,
                                message = editMessage,
                                messageIsError = editMessageIsError,
                                candidateCount = document?.candidateCount ?: 0,
                                onSelect = { selectEditNote(it) },
                                onApply = { applyEditOption(it) },
                                onToggleLock = { toggleEditLock(it) },
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { readerPageSlotSize = it },
                            contentAlignment = Alignment.Center,
                        ) {
                            page(pageIndex)
                        }
                    }
                    if (displayOptionsVisible) {
                        ReaderDisplayOptionsOverlay(
                            zoomMode = readerZoomMode,
                            zoomPercent = readerZoomPercent,
                            annotation = annotationLevel,
                            onZoomMode = { mode -> setReaderZoomMode(mode) },
                            onZoomOut = { applyReaderZoom(readerZoom / READER_ZOOM_STEP) },
                            onZoomIn = { applyReaderZoom(readerZoom * READER_ZOOM_STEP) },
                            onSelectAnnotation = onChangeAnnotationLevel,
                            onDismiss = { displayOptionsVisible = false },
                        )
                    }
                }
            }
        }

        val doc = document
        if (doc != null && chromeVisible) {
            PagerBar(
                document = doc,
                pageIndex = pageIndex,
                onPrevious = {
                    ReaderSpread.previousStart(pageIndex, doc.pageCount, spread = false)?.let { pageIndex = it }
                },
                onNext = {
                    ReaderSpread.nextStart(pageIndex, doc.pageCount, spread = false)?.let { pageIndex = it }
                },
                audioReady = audioReady,
                audioError = audioError,
                playing = playing,
                onPlayPause = {
                    val p = player
                    if (p != null) {
                        if (p.isPlaying) {
                            p.pause()
                            playing = false
                        } else if (p.start()) {
                            playing = true
                        }
                    }
                },
                speedRate = currentRate,
                onSpeed = {
                    val next = (speedIndex + 1) % SPEED_STEPS.size
                    speedIndex = next
                    val speed = SPEED_STEPS[next]
                    currentRate = speed
                    player?.let { applyPlaybackSettings(it, loopEnabled, speed) }
                },
                loopEnabled = loopEnabled,
                onToggleLoop = {
                    val next = !loopEnabled
                    loopEnabled = next
                    player?.let { applyPlaybackSettings(it, next, SPEED_STEPS[speedIndex]) }
                },
                pageTurnEnabled = !pointerActive,
            )
        }
    }
}

// ── 播放控制（T-0401） ─────────────────────────────────────────────────────

/** 练习速度档位：原速 → 0.75 → 0.5，点一下换下一档。 */
private val SPEED_STEPS = listOf(1.0, 0.75, 0.5)

private val CURSOR_COLOR = Color(0xCCC0392B)
private val PRACTICE_CURSOR_COLOR = Color(0xCC2F6FDE)

/** 把速度与循环设置一起交给播放器；循环开启时每绕一遍 +0.05×，最高原速。 */
private fun applyPlaybackSettings(player: PlaybackPlayer, loopEnabled: Boolean, speed: Double) {
    player.setRate(speed)
    if (loopEnabled && player.durationSeconds > 0.0) {
        player.setLoop(PlaybackLoop(0.0, player.durationSeconds), speedUpStep = 0.05, speedUpMaxRate = 1.0)
    } else {
        player.setLoop(null)
    }
}

private fun rateText(rate: Double): String {
    val hundredths = (rate * 100.0).roundToInt().coerceAtLeast(0)
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" }}×"
}

@Composable
private fun TopBar(
    entry: LibraryEntry,
    pageLabel: String?,
    onBack: () -> Unit,
    onTuner: () -> Unit,
    onMetronome: () -> Unit,
    metronomeRunning: Boolean,
    linkedOriginal: OriginalEntry? = null,
    onOpenOriginal: (OriginalEntry) -> Unit = {},
    onPerformance: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "‹ 乐谱",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                style = TextStyle(fontSize = 15.sp, color = ACCENT),
            )
            if (linkedOriginal != null) {
                Spacer(Modifier.width(4.dp))
                BasicText(
                    text = "原乐谱",
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(DISABLED_BG)
                        .clickable { onOpenOriginal(linkedOriginal) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    style = TextStyle(fontSize = 13.sp, color = ACCENT),
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier.weight(2f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                text = entry.title,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pageLabel != null) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = pageLabel,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(DISABLED_BG)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    style = TextStyle(fontSize = 12.sp, color = ACCENT),
                    maxLines = 1,
                )
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TunerIconButton(onClick = onTuner)
            Spacer(Modifier.width(8.dp))
            MetronomeIconButton(running = metronomeRunning, onClick = onMetronome)
            Spacer(Modifier.width(10.dp))
            BasicText(
                text = "演奏",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ACCENT)
                    .clickable(onClick = onPerformance)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                style = TextStyle(fontSize = 14.sp, color = Color.White),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PagePane(
    document: ScoreDocument,
    pageIndex: Int,
    player: PlaybackPlayer?,
    frameTick: State<Long>,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    annotationMode: Boolean,
    annotationStrokes: List<AnnotationStroke>,
    syncBridge: AnnotationSyncBridge,
    practiceLive: (() -> PracticeLiveSnapshot?)? = null,
    practiceMarks: List<PracticeMark> = emptyList(),
    onStrokeCommitted: (AnnotationStroke) -> Unit,
    showTabRhythm: Boolean = true,
    onTapZone: ((ReaderTapZone) -> Unit)? = null,
    onDoubleTapZone: ((ReaderTapZone) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onSwipe: ((ReaderTapZone) -> Unit)? = null,
    /** 原乐谱/队列浮层盖住时，连双指缩放也不传给被盖住的谱面。 */
    gestureEnabled: Boolean = true,
) {
    val pageAspect = (document.layout.viewport.width_px / document.layout.viewport.height_px).toFloat()
    val safeIndex = pageIndex.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0))
    // 一页按整宽画、纵向可滚（整页 1032×1376 放不进 iPad 竖屏可用高度）；
    // 放大后横向也可滚，缩放只改视口层的页面宽度，renders 的 Transform 仍由渲染层回传。
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    val latestZoom by rememberUpdatedState(zoom)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnTapZone by rememberUpdatedState(onTapZone)
    val latestOnDoubleTapZone by rememberUpdatedState(onDoubleTapZone)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val latestOnSwipe by rememberUpdatedState(onSwipe)
    val pinchScope = rememberCoroutineScope()
    val tapDetector = if (onTapZone != null || onDoubleTapZone != null || onLongPress != null) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onDoubleTap = { position ->
                    latestOnDoubleTapZone?.invoke(
                        readerTapZone(position.x, size.width.toFloat()),
                    )
                },
                onLongPress = { latestOnLongPress?.invoke() },
                onTap = { position ->
                    latestOnTapZone?.invoke(
                        readerTapZone(position.x, size.width.toFloat()),
                    )
                },
            )
        }
    } else {
        Modifier
    }
    LaunchedEffect(pageIndex) {
        horizontalScroll.scrollTo(0)
        verticalScroll.scrollTo(0)
    }
    LaunchedEffect(verticalScroll.value, horizontalScroll.value) {
        syncBridge.notifyFromViewport(AnnotationSyncEvent.SCROLL)
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val pageWidth = maxWidth * zoom
        val pageHeight = pageWidth / pageAspect
        val insetX = if (zoom < 1f) maxWidth * (1f - zoom) / 2f else 0.dp
        val insetY = if (pageHeight < maxHeight) (maxHeight - pageHeight) / 2f else 0.dp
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
                        var lastCentroid = Offset.Zero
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
                                    lastCentroid = centroid
                                    // 批注覆盖层据此作废进行中的笔画，避免双指缩放留下一笔。
                                    syncBridge.notifyFromViewport(AnnotationSyncEvent.MODE_SWITCH)
                                } else if (!pinchReady) {
                                    // 2→1→2：重新取基线，避免把旧距离/质心当成增量。
                                    pinchReady = true
                                    startDistance = distance
                                    startZoom = latestZoom
                                    lastCentroid = centroid
                                } else {
                                    if (startDistance > 0f && distance > 0f) {
                                        val ratio = distance / startDistance
                                        if (kotlin.math.abs(ratio - 1f) > 0.001f) {
                                            latestOnZoomChange(startZoom * ratio)
                                        }
                                        val panX = centroid.x - lastCentroid.x
                                        val panY = centroid.y - lastCentroid.y
                                        if (kotlin.math.abs(panX) > 0.01f) {
                                            val target = (horizontalScroll.value - panX)
                                                .roundToInt()
                                                .coerceIn(0, horizontalScroll.maxValue)
                                            pinchScope.launch { horizontalScroll.scrollTo(target) }
                                        }
                                        if (kotlin.math.abs(panY) > 0.01f) {
                                            val target = (verticalScroll.value - panY)
                                                .roundToInt()
                                                .coerceIn(0, verticalScroll.maxValue)
                                            pinchScope.launch { verticalScroll.scrollTo(target) }
                                        }
                                    }
                                    lastCentroid = centroid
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
                                        width = size.width.toFloat(),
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
                    .aspectRatio(pageAspect),
            ) {
                AnnotatedPageView(
                    layout = document.layout,
                    pageIndex = safeIndex,
                    strokes = annotationStrokes,
                    penEnabled = annotationMode,
                    rules = RenderRules.PRINT.copy(show_tab_rhythm = showTabRhythm),
                    modifier = Modifier.matchParentSize(),
                    syncBridge = syncBridge,
                    onStrokeCommitted = onStrokeCommitted,
                )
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
                        if (player != null) {
                            val linearIndex = player.cursorLinearIndex()
                            if (linearIndex >= 0) drawCursorAt(linearIndex, CURSOR_COLOR)
                        }
                        if (practiceLive != null) {
                            val live = practiceLive.invoke()
                            if (live != null) {
                                // 练错/漏掉的音累积标记：画在该行起始处上方的小圆点。
                                for (mark in practiceMarks) {
                                    if (document.cursorPageOf(mark.linearIndex) != safeIndex) continue
                                    val systemIndex = document.cursorSystemOf(mark.linearIndex) ?: continue
                                    val system = document.layout.system(systemIndex)
                                    val x = document.layout.eventX(mark.linearIndex).toFloat() * scale
                                    val y = (system.y_top.toFloat() - 8f) * scale
                                    drawCircle(
                                        color = if (mark.judgement == Judgement.MISSED) {
                                            Color(0xFFE08A1E)
                                        } else {
                                            Color(0xFFB3261E)
                                        },
                                        radius = 3.5f * scale,
                                        center = Offset(x, y),
                                    )
                                }
                                live.cursorLinearIndex?.let { drawCursorAt(it, PRACTICE_CURSOR_COLOR) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 看谱工具条（T-0403）：缩放 + 批注开关/撤销/清除；缩放走视口层，墨迹由覆盖层重锚。 */
@Composable
private fun ReaderToolsBar(
    zoomPercent: Int,
    zoomMode: ReaderZoomMode,
    annotationMode: Boolean,
    canUndo: Boolean,
    saveFailed: Boolean,
    pointerActive: Boolean,
    annotation: AnnotationLevel,
    annotationEnabled: Boolean,
    onCycleAnnotation: () -> Unit,
    editMode: Boolean,
    practiceMode: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onWholePage: () -> Unit,
    onFitWidth: () -> Unit,
    onActualSize: () -> Unit,
    onToggleEdit: () -> Unit,
    onTogglePractice: () -> Unit,
    onToggleAnnotation: () -> Unit,
    onUndo: () -> Unit,
    onClearPage: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolButton(
            label = "整页",
            enabled = true,
            active = zoomMode == ReaderZoomMode.WHOLE_PAGE,
            onClick = onWholePage,
        )
        Spacer(Modifier.width(8.dp))
        ToolButton(
            label = "按宽",
            enabled = true,
            active = zoomMode == ReaderZoomMode.FIT_WIDTH,
            onClick = onFitWidth,
        )
        Spacer(Modifier.width(8.dp))
        ToolButton(
            label = "100%",
            enabled = true,
            active = zoomMode == ReaderZoomMode.ACTUAL,
            onClick = onActualSize,
        )
        Spacer(Modifier.width(14.dp))
        ToolButton(label = "－", enabled = true, onClick = onZoomOut)
        Spacer(Modifier.width(6.dp))
        BasicText(text = "${zoomPercent}%", style = TextStyle(fontSize = 13.sp, color = MUTED))
        Spacer(Modifier.width(6.dp))
        ToolButton(label = "＋", enabled = true, onClick = onZoomIn)
        Spacer(Modifier.width(18.dp))
        ToolButton(
            label = "标注\u00B7${annotation.shortName}",
            enabled = annotationEnabled,
            onClick = onCycleAnnotation,
        )
        Spacer(Modifier.width(18.dp))
        ToolButton(
            label = if (editMode) "编辑中" else "编辑",
            enabled = true,
            active = editMode,
            onClick = onToggleEdit,
        )
        Spacer(Modifier.width(8.dp))
        ToolButton(
            label = if (practiceMode) "校准中" else "校准",
            enabled = true,
            active = practiceMode,
            onClick = onTogglePractice,
        )
        Spacer(Modifier.width(8.dp))
        ToolButton(
            label = if (annotationMode) "批注中" else "批注",
            enabled = true,
            active = annotationMode,
            onClick = onToggleAnnotation,
        )
        if (annotationMode) {
            Spacer(Modifier.width(8.dp))
            ToolButton(label = "撤销", enabled = canUndo, onClick = onUndo)
            Spacer(Modifier.width(8.dp))
            ToolButton(label = "清除本页", enabled = true, onClick = onClearPage)
        }
        if (saveFailed) {
            Spacer(Modifier.width(12.dp))
            BasicText(text = "批注未保存", style = TextStyle(fontSize = 13.sp, color = Color(0xFFB3261E)))
        }
        if (pointerActive) {
            Spacer(Modifier.width(12.dp))
            BasicText(text = "书写中…", style = TextStyle(fontSize = 13.sp, color = ACCENT))
        }
    }
}

@Composable
private fun ToolButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    active: Boolean = false,
) {
    val background = when {
        !enabled -> DISABLED_BG
        active -> ACCENT
        else -> Color(0xFFF0E9DB)
    }
    val foreground = when {
        !enabled -> DISABLED_FG
        active -> Color.White
        else -> INK
    }
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = TextStyle(fontSize = 14.sp, color = foreground),
    )
}

@Composable
private fun PagerBar(
    document: ScoreDocument,
    pageIndex: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    audioReady: Boolean,
    audioError: String?,
    playing: Boolean,
    onPlayPause: () -> Unit,
    speedRate: Double,
    onSpeed: () -> Unit,
    loopEnabled: Boolean,
    onToggleLoop: () -> Unit,
    pageTurnEnabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val hasPrevious = ReaderSpread.previousStart(pageIndex, document.pageCount, spread = false) != null
        val hasNext = ReaderSpread.nextStart(pageIndex, document.pageCount, spread = false) != null
        PagerButton(
            label = "上一页",
            enabled = pageTurnEnabled && hasPrevious,
            onClick = onPrevious,
        )
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = "${ReaderSpread.pageLabel(pageIndex, document.pageCount, spread = false)} · " +
                "${document.systemCount} 行 · " +
                "${document.measureCount} 小节",
            style = TextStyle(fontSize = 13.sp, color = MUTED),
        )
        Spacer(Modifier.width(10.dp))
        PagerButton(
            label = "下一页",
            enabled = pageTurnEnabled && hasNext,
            onClick = onNext,
        )
        Spacer(Modifier.width(18.dp))
        PagerButton(
            label = when {
                audioError != null -> "音频不可用"
                !audioReady -> "音频准备中"
                playing -> "暂停"
                else -> "播放"
            },
            enabled = audioReady,
            onClick = onPlayPause,
        )
        Spacer(Modifier.width(8.dp))
        PagerButton(
            label = "速度 ${rateText(speedRate)}",
            enabled = audioReady,
            onClick = onSpeed,
        )
        Spacer(Modifier.width(8.dp))
        PagerButton(
            label = if (loopEnabled) "循环开" else "循环关",
            enabled = audioReady,
            onClick = onToggleLoop,
        )
    }
}

/**
 * 看谱页右侧的指法编辑栏（T-0305 集成）。
 *
 * 面板本身是 `:ui` 的 [FingeringEditPanel]（只读投影 + 回调）；这里只做「不可用时」的
 * 兜底：没有编辑会话时显示说明，而不是让面板拿到空数据后自己报错/崩溃。
 */
@Composable
private fun EditSidePanel(
    canEdit: Boolean,
    rows: List<FingeringEditRow>,
    selectedNoteId: String?,
    options: List<FingeringEditOptionView>,
    message: String?,
    messageIsError: Boolean,
    candidateCount: Int,
    onSelect: (String) -> Unit,
    onApply: (FingeringEditOptionView) -> Unit,
    onToggleLock: (String) -> Unit,
) {
    if (!canEdit) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .fillMaxHeight()
                .background(Color(0xFFF7F5EF))
                .padding(12.dp),
        ) {
            BasicText(
                text = "指法编辑",
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = "当前曲目没有可编辑的指法（空时间轴或没有解出指法）。看谱、播放、演奏与批注不受影响。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
        return
    }
    FingeringEditPanel(
        rows = rows,
        selectedNoteId = selectedNoteId,
        options = options,
        message = message,
        messageIsError = messageIsError,
        candidateCount = candidateCount,
        modifier = Modifier.fillMaxHeight(),
        onSelect = onSelect,
        onApply = onApply,
        onToggleLock = onToggleLock,
    )
}

/** 子线程装载完成后一次性带回主线程的编辑状态（T-0305 集成）。 */
private data class LoadedEditState(
    val host: ScoreEditHost,
    val rows: List<FingeringEditRow>,
    val selected: String?,
    val options: List<FingeringEditOptionView>,
    val demo: EditDemoResult?,
    val wantsEdit: Boolean,
)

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

/** 成功/拒绝原因文案：成功绿字、失败红字（面板按 [messageIsError] 选色）。 */
private fun editMessageFor(outcome: FingeringEditResult): Pair<String, Boolean> = when (outcome) {
    is FingeringEditResult.Applied ->
        "已改指法（邻音重算=${outcome.neighborsRecomputed}）" to false

    is FingeringEditResult.Rejected ->
        "被拒（${outcome.code}）：${outcome.message}" to true

    FingeringEditResult.Unavailable ->
        "当前曲目没有可编辑的指法" to true
}

@Composable
private fun PagerButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val background = if (enabled) ACCENT else DISABLED_BG
    val foreground = if (enabled) Color.White else DISABLED_FG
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
