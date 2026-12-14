package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.State
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationEditing
import com.guitarscore.app.annotation.AnnotationStroke
import com.guitarscore.app.annotation.AnnotationSyncBridge
import com.guitarscore.app.annotation.AnnotationSyncEvent
import com.guitarscore.app.annotation.AnnotatedPageView
import com.guitarscore.app.annotation.buildDemoStroke
import com.guitarscore.app.annotation.platformAnnotationStore
import com.guitarscore.app.playback.PlaybackAudioSynth
import com.guitarscore.app.playback.PlaybackLoop
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.createPlaybackAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    /** 调试用：`--zoom <倍率>`；非法或越界（0.5..4）返回 null。 */
    fun parseZoom(args: List<String>): Float? {
        val index = args.indexOf(ZOOM_FLAG)
        if (index < 0) return null
        val value = args.getOrNull(index + 1)?.toFloatOrNull() ?: return null
        return value.takeIf { it in 0.5f..4.0f }
    }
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
) {
    val library = remember { UserLibrary(platformUserScoreStore()) }
    val scope = rememberCoroutineScope()
    var userEntries by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }
    var libraryError by remember { mutableStateOf<String?>(null) }
    var selectedId by remember { mutableStateOf(initialScoreId) }

    LaunchedEffect(Unit) {
        userEntries = withContext(Dispatchers.Default) {
            library.adoptPendingImports()
            library.entries()
        }
    }

    val allEntries = BundledLibrary.entries + userEntries
    val selected = allEntries.firstOrNull { it.id == selectedId }

    if (selected == null) {
        LibraryScreen(
            entries = allEntries,
            importing = importing,
            error = libraryError,
            onOpen = { entry -> selectedId = entry.id },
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
            onDelete = { entry ->
                libraryError = null
                scope.launch {
                    withContext(Dispatchers.Default) { library.delete(entry.id) }
                    userEntries = withContext(Dispatchers.Default) { library.entries() }
                }
            },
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
            onBack = { selectedId = null },
        )
    }
}

@Composable
private fun LibraryScreen(
    entries: List<LibraryEntry>,
    importing: Boolean,
    error: String?,
    onOpen: (LibraryEntry) -> Unit,
    onImport: () -> Unit,
    onDelete: (LibraryEntry) -> Unit,
) {
    val bundledCount = entries.count { it.source == LibrarySource.BUNDLED }
    val userCount = entries.count { it.source == LibrarySource.USER }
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
                    text = "曲库",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "$bundledCount 首内置示范曲（公有领域）" +
                        if (userCount > 0) " · $userCount 首用户导入" else "",
                    style = TextStyle(fontSize = 14.sp, color = MUTED),
                )
            }
            BasicText(
                text = if (importing) "导入中…" else "导入 MusicXML",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (importing) DISABLED_BG else ACCENT)
                    .clickable(enabled = !importing, onClick = onImport)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = if (importing) DISABLED_FG else Color.White),
            )
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = error,
                style = TextStyle(fontSize = 13.sp, color = Color(0xFFB3261E)),
            )
        }
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            for (entry in entries) {
                LibraryRow(
                    entry = entry,
                    onClick = { onOpen(entry) },
                    onDelete = if (entry.source == LibrarySource.USER) {
                        { onDelete(entry) }
                    } else {
                        null
                    },
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun LibraryRow(entry: LibraryEntry, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = entry.title,
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "${entry.composer} · ${entry.summary}",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 2,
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
    }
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
    onBack: () -> Unit,
) {
    var document by remember { mutableStateOf<ScoreDocument?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var pageIndex by remember { mutableStateOf(0) }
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
    var zoomIndex by remember(entry.id) { mutableStateOf(nearestZoomIndex(initialZoom)) }

    // 换曲子时重新装载。读盘、求解都是 CPU/IO 活，必须离开主线程（A4：不在主线程调 solve）。
    LaunchedEffect(entry.id) {
        loading = true
        document = null
        error = null
        player = null
        audioReady = false
        audioError = null
        playing = false
        loopEnabled = false
        pageIndex = 0
        speedIndex = 0
        currentRate = SPEED_STEPS[0]
        performanceMode = initialPerformance
        annotationMode = initialAnnotation
        annotationDoc = AnnotationDocument(entry.id)
        annotationLoaded = false
        annotationSaveFailed = false
        pointerActive = false
        zoomIndex = nearestZoomIndex(initialZoom)
        val bytes = withContext(Dispatchers.Default) { library.readBytes(entry) }
        if (bytes == null) {
            error = "找不到曲谱资源：${entry.id}"
            loading = false
            return@LaunchedEffect
        }
        try {
            val built = withContext(Dispatchers.Default) { ScoreDocumentBuilder.build(entry, bytes) }
            document = built
            var annotations = withContext(Dispatchers.Default) { annotationStore.load(entry.id) }
                ?.takeIf { it.scoreId == entry.id }
                ?: AnnotationDocument(entry.id)
            if (initialAnnotationDemo && annotations.strokes.isEmpty()) {
                val demo = withContext(Dispatchers.Default) { buildDemoStroke(built.layout) }
                if (demo != null) annotations = AnnotationEditing.addStroke(annotations, demo)
            }
            annotationDoc = annotations
            annotationLoaded = true
        } catch (t: Throwable) {
            error = t.message ?: t::class.simpleName ?: "未知错误"
        } finally {
            loading = false
        }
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
    LaunchedEffect(document) {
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
            val page = document?.cursorPageOf(index)
            if (page != null && page != pageIndex) pageIndex = page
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
            onExit = { performanceMode = false },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        TopBar(
            entry = entry,
            onBack = onBack,
            onPerformance = {
                // 进演奏模式前先停掉整页播放：演奏模式有自己的自动推进，不让两套时钟一起跑。
                player?.let { p ->
                    if (p.isPlaying) {
                        p.pause()
                        playing = false
                    }
                }
                performanceMode = true
            },
        )

        ReaderToolsBar(
            zoom = ZOOM_STEPS[zoomIndex.coerceIn(0, ZOOM_STEPS.lastIndex)],
            annotationMode = annotationMode,
            canUndo = annotationDoc.strokesOnPage(pageIndex).isNotEmpty(),
            saveFailed = annotationSaveFailed,
            pointerActive = pointerActive,
            onZoomOut = {
                if (zoomIndex > 0) {
                    zoomIndex -= 1
                    syncBridge.notifyFromViewport(AnnotationSyncEvent.ZOOM)
                }
            },
            onZoomIn = {
                if (zoomIndex < ZOOM_STEPS.lastIndex) {
                    zoomIndex += 1
                    syncBridge.notifyFromViewport(AnnotationSyncEvent.ZOOM)
                }
            },
            onToggleAnnotation = {
                annotationMode = !annotationMode
                pointerActive = false
            },
            onUndo = { annotationDoc = AnnotationEditing.undoOnPage(annotationDoc, pageIndex) },
            onClearPage = {
                annotationDoc = AnnotationEditing.clearPage(annotationDoc, pageIndex)
                pointerActive = false
            },
        )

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
                doc != null -> PagePane(
                    document = doc,
                    pageIndex = pageIndex,
                    player = player,
                    frameTick = frameTick,
                    zoom = ZOOM_STEPS[zoomIndex.coerceIn(0, ZOOM_STEPS.lastIndex)],
                    annotationMode = annotationMode,
                    annotationStrokes = annotationDoc.strokes,
                    syncBridge = syncBridge,
                    onStrokeCommitted = { stroke ->
                        annotationDoc = AnnotationEditing.addStroke(annotationDoc, stroke)
                    },
                )
            }
        }

        val doc = document
        if (doc != null) {
            PagerBar(
                document = doc,
                pageIndex = pageIndex,
                onPrevious = { if (pageIndex > 0) pageIndex -= 1 },
                onNext = { if (pageIndex < doc.pageCount - 1) pageIndex += 1 },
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

/** 看谱缩放档位（T-0403）：批注锚定验证就靠它——缩放后墨迹仍贴在字形上。 */
private val ZOOM_STEPS = listOf(1.0f, 1.25f, 1.5f, 2.0f)

private fun nearestZoomIndex(zoom: Float): Int =
    ZOOM_STEPS.indices.minByOrNull { kotlin.math.abs(ZOOM_STEPS[it] - zoom) } ?: 0

private fun zoomText(zoom: Float): String = "${(zoom * 100f).roundToInt()}%"

private val CURSOR_COLOR = Color(0xCCC0392B)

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
private fun TopBar(entry: LibraryEntry, onBack: () -> Unit, onPerformance: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "‹ 曲库",
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            style = TextStyle(fontSize = 15.sp, color = ACCENT),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = entry.title,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = entry.composer,
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(
            text = "演奏",
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(ACCENT)
                .clickable(onClick = onPerformance)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            style = TextStyle(fontSize = 14.sp, color = Color.White),
        )
    }
}

@Composable
private fun PagePane(
    document: ScoreDocument,
    pageIndex: Int,
    player: PlaybackPlayer?,
    frameTick: State<Long>,
    zoom: Float,
    annotationMode: Boolean,
    annotationStrokes: List<AnnotationStroke>,
    syncBridge: AnnotationSyncBridge,
    onStrokeCommitted: (AnnotationStroke) -> Unit,
) {
    val pageAspect = (document.layout.viewport.width_px / document.layout.viewport.height_px).toFloat()
    val safeIndex = pageIndex.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0))
    // 一页按整宽画、纵向可滚（整页 1032×1376 放不进 iPad 竖屏可用高度）；
    // 放大后横向也可滚，缩放只改视口层的页面宽度，renders 的 Transform 仍由渲染层回传。
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    LaunchedEffect(pageIndex) { horizontalScroll.scrollTo(0) }
    LaunchedEffect(verticalScroll.value, horizontalScroll.value) {
        syncBridge.notifyFromViewport(AnnotationSyncEvent.SCROLL)
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val pageWidth = maxWidth * zoom
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(verticalScroll)
                .horizontalScroll(horizontalScroll),
        ) {
            Box(
                modifier = Modifier
                    .width(pageWidth)
                    .aspectRatio(pageAspect),
            ) {
                AnnotatedPageView(
                    layout = document.layout,
                    pageIndex = safeIndex,
                    strokes = annotationStrokes,
                    penEnabled = annotationMode,
                    modifier = Modifier.matchParentSize(),
                    syncBridge = syncBridge,
                    onStrokeCommitted = onStrokeCommitted,
                )
                if (player != null) {
                    // 光标层画在谱面之上：x 只取 layout.eventX（F-04），y 取该行 y_top..y_bottom；
                    // 音频时钟在**绘制时**直接读，所以光标与声音的差就是这一次读取到上屏的延迟，
                    // 不随帧率或卡顿累积。frameTick 只用来让 Compose 每帧重跑这个 draw lambda。
                    Canvas(Modifier.matchParentSize()) {
                        frameTick.value
                        val linearIndex = player.cursorLinearIndex()
                        if (linearIndex < 0) return@Canvas
                        if (document.cursorPageOf(linearIndex) != safeIndex) return@Canvas
                        val systemIndex = document.cursorSystemOf(linearIndex) ?: return@Canvas
                        val viewportWidth = document.layout.viewport.width_px
                        if (viewportWidth <= 0.0) return@Canvas
                        val scale = (size.width / viewportWidth).toFloat()
                        val system = document.layout.system(systemIndex)
                        val x = document.layout.eventX(linearIndex).toFloat() * scale
                        drawLine(
                            color = CURSOR_COLOR,
                            start = Offset(x, system.y_top.toFloat() * scale),
                            end = Offset(x, system.y_bottom.toFloat() * scale),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }
                }
            }
        }
    }
}

/** 看谱工具条（T-0403）：缩放 + 批注开关/撤销/清除；缩放走视口层，墨迹由覆盖层重锚。 */
@Composable
private fun ReaderToolsBar(
    zoom: Float,
    annotationMode: Boolean,
    canUndo: Boolean,
    saveFailed: Boolean,
    pointerActive: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onToggleAnnotation: () -> Unit,
    onUndo: () -> Unit,
    onClearPage: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolButton(label = "－", enabled = true, onClick = onZoomOut)
        Spacer(Modifier.width(8.dp))
        BasicText(text = "缩放 ${zoomText(zoom)}", style = TextStyle(fontSize = 13.sp, color = MUTED))
        Spacer(Modifier.width(8.dp))
        ToolButton(label = "＋", enabled = true, onClick = onZoomIn)
        Spacer(Modifier.width(18.dp))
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
        PagerButton(label = "上一页", enabled = pageTurnEnabled && pageIndex > 0, onClick = onPrevious)
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = "第 ${pageIndex + 1} / ${document.pageCount} 页 · ${document.systemCount} 行 · " +
                "${document.measureCount} 小节",
            style = TextStyle(fontSize = 13.sp, color = MUTED),
        )
        Spacer(Modifier.width(10.dp))
        PagerButton(
            label = "下一页",
            enabled = pageTurnEnabled && pageIndex < document.pageCount - 1,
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
