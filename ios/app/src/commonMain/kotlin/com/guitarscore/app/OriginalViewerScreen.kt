package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.annotation.OriginalInkDocument
import com.guitarscore.app.annotation.OriginalInkEditing
import com.guitarscore.app.annotation.OriginalInkHistory
import com.guitarscore.app.annotation.OriginalInkStore
import com.guitarscore.app.performance.PedalAction
import com.guitarscore.app.performance.PerformanceKeyHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 原谱阅读的隐形手势与指法谱读谱页保持同一分区：左右 1/3 翻页，中间 1/3 开关控件。
 * 放大时允许横向滚动，所以只禁用横滑翻页；点按仍按同一分区生效。
 */
internal enum class OriginalViewerTap { PREVIOUS_PAGE, TOGGLE_CHROME, NEXT_PAGE }

internal fun originalViewerTapAction(offsetX: Float, width: Float): OriginalViewerTap =
    when (readerTapZone(offsetX, width)) {
        ReaderTapZone.PREVIOUS_PAGE -> OriginalViewerTap.PREVIOUS_PAGE
        ReaderTapZone.CENTER -> OriginalViewerTap.TOGGLE_CHROME
        ReaderTapZone.NEXT_PAGE -> OriginalViewerTap.NEXT_PAGE
    }

internal fun originalViewerSwipeAction(
    zoom: Float,
    dx: Float,
    dy: Float,
    width: Float,
): ReaderTapZone? = if (zoom > 1f) null else readerSwipeZone(dx, dy, width)

/** 原谱在视口内的显示尺寸和居中留白（单位都是像素，缩放后按同样比例放大）。 */
internal data class OriginalViewerPageGeometry(
    val widthPx: Float,
    val heightPx: Float,
    val insetX: Float,
    val insetY: Float,
)

internal fun originalViewerPageGeometry(
    viewportWidth: Float,
    viewportHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    zoom: Float,
): OriginalViewerPageGeometry {
    if (!viewportWidth.isFinite() || !viewportHeight.isFinite() ||
        viewportWidth <= 0f || viewportHeight <= 0f || imageWidth <= 0 || imageHeight <= 0
    ) {
        return OriginalViewerPageGeometry(1f, 1f, 0f, 0f)
    }
    val fit = minOf(viewportWidth / imageWidth, viewportHeight / imageHeight)
    val scale = fit * originalZoomClamp(zoom)
    val width = (imageWidth * scale).coerceAtLeast(1f)
    val height = (imageHeight * scale).coerceAtLeast(1f)
    return OriginalViewerPageGeometry(
        widthPx = width,
        heightPx = height,
        insetX = ((viewportWidth - width) / 2f).coerceAtLeast(0f),
        insetY = ((viewportHeight - height) / 2f).coerceAtLeast(0f),
    )
}

/** 原谱双指缩放后要滚到的位置，让两指之间的谱面仍停在两指之间。 */
internal data class OriginalViewerZoomAnchor(val x: Int, val y: Int)

/**
 * 双指缩放锚点：起手时落在 [startAnchor] 下面的那一点，在缩放后要回到
 * [currentAnchor] 下面。双指的质心也随手指移动，所以它同时完成「放大不跳走」和
 * 「两指带着谱面平移」。返回的滚动量会夹在可滚动范围内。
 */
internal fun originalViewerZoomAnchor(
    viewportWidth: Float,
    viewportHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    startZoom: Float,
    startScrollX: Int,
    startScrollY: Int,
    startAnchorX: Float,
    startAnchorY: Float,
    currentAnchorX: Float,
    currentAnchorY: Float,
    newZoom: Float,
): OriginalViewerZoomAnchor {
    val safeStartZoom = originalZoomClamp(startZoom)
    val safeNewZoom = originalZoomClamp(newZoom)
    val starts = originalViewerPageGeometry(
        viewportWidth, viewportHeight, imageWidth, imageHeight, safeStartZoom,
    )
    val now = originalViewerPageGeometry(
        viewportWidth, viewportHeight, imageWidth, imageHeight, safeNewZoom,
    )
    if (!viewportWidth.isFinite() || !viewportHeight.isFinite() ||
        viewportWidth <= 0f || viewportHeight <= 0f || imageWidth <= 0 || imageHeight <= 0
    ) {
        return OriginalViewerZoomAnchor(startScrollX, startScrollY)
    }
    val ratio = safeNewZoom / safeStartZoom
    val targetX = now.insetX + (startScrollX + startAnchorX - starts.insetX) * ratio - currentAnchorX
    val targetY = now.insetY + (startScrollY + startAnchorY - starts.insetY) * ratio - currentAnchorY
    return OriginalViewerZoomAnchor(
        x = targetX.roundToInt().coerceIn(0, (now.widthPx - viewportWidth).roundToInt().coerceAtLeast(0)),
        y = targetY.roundToInt().coerceIn(0, (now.heightPx - viewportHeight).roundToInt().coerceAtLeast(0)),
    )
}

/**
 * R73：点底栏「＋」/「−」时没有手指位置，固定把视口正中心的那段谱留在中心。
 * R71 的双指公式本身不变，只把起手和当前锚点都设为视口中心。
 */
internal fun originalViewerCenterZoomAnchor(
    viewportWidth: Float,
    viewportHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    startZoom: Float,
    startScrollX: Int,
    startScrollY: Int,
    newZoom: Float,
): OriginalViewerZoomAnchor = originalViewerZoomAnchor(
    viewportWidth = viewportWidth,
    viewportHeight = viewportHeight,
    imageWidth = imageWidth,
    imageHeight = imageHeight,
    startZoom = startZoom,
    startScrollX = startScrollX,
    startScrollY = startScrollY,
    startAnchorX = viewportWidth / 2f,
    startAnchorY = viewportHeight / 2f,
    currentAnchorX = viewportWidth / 2f,
    currentAnchorY = viewportHeight / 2f,
    newZoom = newZoom,
)

/**
 * 原乐谱只读查看器（产品化 R2）。
 *
 * 对齐 forScore 的原谱阅读习惯：默认只有页面本身，整页适配、双指/滚动看大图；
 * 左右 1/3 点按翻页，中间 1/3 点按显示/隐藏顶栏与底部页码，横向轻扫翻页；
 * 接上与指法谱同一套翻页踏板 / 外接键盘。R25 起，从曲目单打开的原谱还会
 * 显示「曲目单 · 第几首 / 共几首」，和指法谱互相接续翻页。顶栏是返回 · 文件名 · 识别 · 更多。
 * 「更多」里是导出、删除，以及已有的指法谱链接。
 *
 * 不再显示「PDF 按显示宽度从矢量重栅格（最高 3072 px 宽）…」之类的实现说明，
 * 也不在页面上挂「只读 / 原谱」标签：这些是源码里的机制，不是用户要读的字。
 */
@Composable
internal fun OriginalViewerScreen(
    entry: OriginalEntry,
    bytes: ByteArray,
    inkStore: OriginalInkStore,
    initialPage: Int,
    initialZoom: Float = ORIGINAL_DEFAULT_ZOOM,
    onZoomChange: (Float) -> Unit = {},
    initialScrolls: Map<Int, OriginalViewerScroll> = emptyMap(),
    onScrollPositionChange: (page: Int, x: Int, y: Int) -> Unit = { _, _, _ -> },
    bookmarkedPages: Set<Int>,
    onToggleBookmark: (Int) -> Unit,
    linkedScoreTitles: Map<String, String>,
    onPageChange: (Int) -> Unit,
    onOpenScore: (String, Int) -> Unit,
    onRecognizeThisPage: (Int) -> Unit,
    onOrganizePages: (() -> Unit)? = null,
    editNotice: String? = null,
    onBack: () -> Unit,
    onDelete: () -> Unit = {},
    setlistRun: ReaderSetlistRun? = null,
    onTurnToSetlistMember: (memberId: String, landing: ReaderRunLanding) -> Unit = { _, _ -> },
    initialInk: AnnotationInk = AnnotationInk.BROWN,
    initialPenWidth: AnnotationPenWidth = AnnotationPenWidth.MEDIUM,
    onInkSelected: (AnnotationInk) -> Unit = {},
    onPenWidthSelected: (AnnotationPenWidth) -> Unit = {},
) {
    val lastPage = (entry.pageCount - 1).coerceAtLeast(0)
    // 相册选择器给的是 photo-<时间戳>.png；顶栏与菜单里不显示这个内部文件名。
    val displayName = if (entry.name.startsWith("photo-")) "相册照片" else entry.name
    val dark = AppColors.dark
    val pagePaper = scorePaperFor(dark)
    var page by remember(entry.id) { mutableStateOf(initialPage.coerceIn(0, lastPage)) }
    var zoom by remember(entry.id) { mutableStateOf(originalZoomClamp(initialZoom)) }
    var exportMessage by remember(entry.id) { mutableStateOf<String?>(null) }
    var annotatedExportBusy by remember(entry.id) { mutableStateOf(false) }
    val annotationScope = rememberCoroutineScope()
    var chromeVisible by remember(entry.id) { mutableStateOf(false) }
    var moreVisible by remember(entry.id) { mutableStateOf(false) }
    var pageChooserVisible by remember(entry.id) { mutableStateOf(false) }
    var deleteConfirm by remember(entry.id) { mutableStateOf(false) }
    var bookmarkNotice by remember(entry.id) { mutableStateOf<String?>(null) }
    // R88：原谱手写批注。墨迹按页面相对坐标保存，普通阅读时也一直显示。
    var annotationMode by remember(entry.id) { mutableStateOf(false) }
    var inkDocument by remember(entry.id) { mutableStateOf(OriginalInkDocument(entry.id)) }
    var inkLoaded by remember(entry.id) { mutableStateOf(false) }
    var inkSaveFailed by remember(entry.id) { mutableStateOf(false) }
    var inkTool by remember(entry.id) { mutableStateOf(AnnotationTool.PEN) }
    var inkHistory by remember(entry.id) { mutableStateOf(OriginalInkHistory()) }
    var inkClearAsk by remember(entry.id) { mutableStateOf(false) }
    var inkPointerActive by remember(entry.id) { mutableStateOf(false) }
    var selectedInk by remember(entry.id) { mutableStateOf(initialInk) }
    var selectedPenWidth by remember(entry.id) { mutableStateOf(initialPenWidth) }
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    var viewerViewport by remember(entry.id) { mutableStateOf(IntSize.Zero) }
    // R73：页内阅读位置按页记，只在真正离开了原位置时写偏好；内存表避免每帧重组。
    val scrollByPage = remember(entry.id) { initialScrolls.toMutableMap() }
    var pageScrollReady by remember(entry.id) { mutableStateOf(false) }
    // 换页/换谱重建这两项，旧页不会短暂显示在新页上。
    var displayed by remember(entry.id, page) { mutableStateOf<DisplayPageImage?>(null) }
    var renderFailed by remember(entry.id, page) { mutableStateOf(false) }
    var renderAttempt by remember(entry.id, page) { mutableStateOf(0) }
    // 双指/围绕中心的按钮缩放、换页恢复滚动位置，都等新尺寸布局完成再滚，
    // 否则 scrollTo 会被旧页的最大滚动范围夹住。
    var pendingScrollTarget by remember(entry.id, page) { mutableStateOf<OriginalViewerZoomAnchor?>(null) }
    // R92：批注时单指仍归笔（不点按翻页、不横滑），但双指缩放/平移要留在页面手势里。
    // 浮层和清除确认框打开时，笔与双指手势都不再响应。
    val viewerPointerGestureActive =
        !moreVisible && !pageChooserVisible && !deleteConfirm && !inkClearAsk
    // R91：批注时页面点按/滑动让给落笔，但页码条和翻页键仍可换页；浮层打开时不抢键。
    val viewerKeyNavigationActive = !moreVisible && !pageChooserVisible && !deleteConfirm && !inkClearAsk
    val latestSetlistRun by rememberUpdatedState(setlistRun)
    val latestOnTurnToSetlistMember by rememberUpdatedState(onTurnToSetlistMember)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnScrollPositionChange by rememberUpdatedState(onScrollPositionChange)
    val keyOwner = remember(entry.id) { Any() }
    val latestRun = setlistRun
    val upNextTitle = latestRun?.nextTitle?.takeIf { page == lastPage }
    var upNextVisible by remember(entry.id) { mutableStateOf(false) }

    // 原谱批注文件在打开时读一次；读不到/坏文件按「还没有批注」处理，不崩。
    LaunchedEffect(entry.id) {
        inkLoaded = false
        val loaded = withContext(Dispatchers.Default) {
            runCatching { inkStore.load(entry.id) }.getOrNull()
        }?.takeIf { it.originalId == entry.id }
        inkDocument = loaded ?: OriginalInkDocument(entry.id)
        inkLoaded = true
    }
    // 每次落笔/擦除/撤销都原子写整份文档；清空时删文件，不留空文档。
    LaunchedEffect(inkDocument, inkLoaded, entry.id) {
        if (!inkLoaded) return@LaunchedEffect
        val doc = inkDocument
        inkSaveFailed = !withContext(Dispatchers.Default) {
            if (doc.strokes.isEmpty()) inkStore.clear(entry.id) else inkStore.save(doc)
        }
    }

    LaunchedEffect(entry.id, page, upNextTitle) {
        if (upNextTitle == null) {
            upNextVisible = false
        } else {
            upNextVisible = true
            delay(4_000)
            upNextVisible = false
        }
    }

    LaunchedEffect(entry.id, page) {
        // R91：换页时清空本次会话的撤销/重做。否则在页 2 点「撤销」会把看不见的
        // 页 1 刚写的一笔撤掉；打开已有旧笔迹时历史也始终是空的。
        inkHistory = OriginalInkHistory()
        inkPointerActive = false
        pendingScrollTarget = null
        pageScrollReady = false
        val restored = scrollByPage[page] ?: OriginalViewerScroll.ZERO
        pendingScrollTarget = OriginalViewerZoomAnchor(restored.x, restored.y)
    }

    LaunchedEffect(pendingScrollTarget, displayed?.width, viewerViewport, zoom) {
        val target = pendingScrollTarget ?: return@LaunchedEffect
        val pageImage = displayed ?: return@LaunchedEffect
        if (viewerViewport.width <= 0 || viewerViewport.height <= 0) return@LaunchedEffect
        val geometry = originalViewerPageGeometry(
            viewportWidth = viewerViewport.width.toFloat(),
            viewportHeight = viewerViewport.height.toFloat(),
            imageWidth = pageImage.width,
            imageHeight = pageImage.height,
            zoom = zoom,
        )
        val maxX = (geometry.widthPx - viewerViewport.width).roundToInt().coerceAtLeast(0)
        val maxY = (geometry.heightPx - viewerViewport.height).roundToInt().coerceAtLeast(0)
        val safeX = target.x.coerceIn(0, maxX)
        val safeY = target.y.coerceIn(0, maxY)
        // 等这一轮布局把新倍率下的最大滚动量写进 ScrollState；第一帧时它仍是旧值，
        // 立即 scrollTo 会被夹回 0，页面看起来仍是左上角。
        snapshotFlow { hScroll.maxValue to vScroll.maxValue }
            .first { (actualX, actualY) -> actualX + 1 >= safeX && actualY + 1 >= safeY }
        withFrameNanos { }
        hScroll.scrollTo(safeX.coerceIn(0, hScroll.maxValue))
        vScroll.scrollTo(safeY.coerceIn(0, vScroll.maxValue))
        if (pendingScrollTarget == target) pendingScrollTarget = null
        pageScrollReady = true
    }

    LaunchedEffect(entry.id, page, pageScrollReady, displayed != null) {
        if (!pageScrollReady || displayed == null) return@LaunchedEffect
        snapshotFlow { OriginalViewerScroll(hScroll.value, vScroll.value) }
            .distinctUntilChanged()
            .collectLatest { position ->
                delay(200)
                val previous = scrollByPage[page] ?: OriginalViewerScroll.ZERO
                if (previous != position) {
                    scrollByPage[page] = position
                    latestOnScrollPositionChange(page, position.x, position.y)
                }
            }
    }

    DisposableEffect(entry.id) {
        onDispose {
            if (pageScrollReady && displayed != null) {
                val position = OriginalViewerScroll(hScroll.value, vScroll.value)
                val previous = scrollByPage[page] ?: OriginalViewerScroll.ZERO
                if (previous != position) latestOnScrollPositionChange(page, position.x, position.y)
            }
        }
    }

    fun setViewerZoom(next: Float, anchorToViewportCenter: Boolean = false) {
        val safe = originalZoomClamp(next)
        if (anchorToViewportCenter && displayed != null && viewerViewport.width > 0 && viewerViewport.height > 0) {
            val pageImage = displayed!!
            pendingScrollTarget = originalViewerCenterZoomAnchor(
                viewportWidth = viewerViewport.width.toFloat(),
                viewportHeight = viewerViewport.height.toFloat(),
                imageWidth = pageImage.width,
                imageHeight = pageImage.height,
                startZoom = zoom,
                startScrollX = hScroll.value,
                startScrollY = vScroll.value,
                newZoom = safe,
            )
        }
        zoom = safe
        latestOnZoomChange(safe)
    }

    LaunchedEffect(bookmarkNotice) {
        val notice = bookmarkNotice ?: return@LaunchedEffect
        delay(3_000)
        if (bookmarkNotice == notice) bookmarkNotice = null
    }

    fun toggleBookmark(at: Int) {
        val wasBookmarked = at in bookmarkedPages
        onToggleBookmark(at)
        bookmarkNotice = if (wasBookmarked) {
            "已移除第 ${at + 1} 页书签"
        } else {
            "已加入书签：第 ${at + 1} 页"
        }
    }

    fun finishOriginalAnnotation() {
        annotationMode = false
        inkTool = AnnotationTool.PEN
        inkHistory = OriginalInkHistory()
        inkPointerActive = false
        chromeVisible = true
    }

    fun startOriginalAnnotation() {
        moreVisible = false
        pageChooserVisible = false
        deleteConfirm = false
        inkClearAsk = false
        inkTool = AnnotationTool.PEN
        inkHistory = OriginalInkHistory()
        annotationMode = true
        chromeVisible = true
    }

    fun changeInk(next: OriginalInkDocument) {
        inkHistory = inkHistory.record(inkDocument)
        inkDocument = next
    }

    /**
     * R89：把当前所有页的墨迹交给平台生成一份 PDF 副本，再走原来的系统保存面板。
     * 生成放到后台，期间回到顶栏显示进度；原谱文件和已保存的墨迹文档都不改。
     */
    fun exportWithOriginalInk() {
        if (annotatedExportBusy) return
        val sourceBytes = bytes
        val inkSnapshot = inkDocument.strokes.toList()
        moreVisible = false
        annotatedExportBusy = true
        exportMessage = "正在生成带批注的 PDF…"
        annotationScope.launch {
            val baked = withContext(Dispatchers.Default) {
                runCatching {
                    bakeOriginalInkIntoPdf(entry.name, sourceBytes, inkSnapshot)
                }.getOrNull()
            }
            if (baked == null) {
                annotatedExportBusy = false
                exportMessage = "无法生成带批注的 PDF，请重试。"
                return@launch
            }
            // 保存面板已经出现，不再是「生成中」；回执等系统真正保存或取消后再写。
            exportMessage = null
            val suggestedName = annotatedOriginalPdfExportFileName(entry.name)
            exportMusicXmlFile(suggestedName, baked) { outcome ->
                annotatedExportBusy = false
                exportMessage = when (outcome.result) {
                    ScoreExportResult.SAVED ->
                        "已导出 ${exportedFileName(outcome, suggestedName)}（含批注）；原谱文件未改动。"
                    ScoreExportResult.CANCELLED -> null
                    ScoreExportResult.FAILED -> "导出失败，请重试"
                }
            }
        }
    }

    PlatformBackHandler(
        enabled = moreVisible || pageChooserVisible || deleteConfirm ||
            inkClearAsk || annotationMode,
    ) {
        when {
            // 浮层先在系统返回时关掉；都关了才退出批注模式，不能按一次把菜单和模式一起关。
            inkClearAsk -> inkClearAsk = false
            deleteConfirm -> deleteConfirm = false
            pageChooserVisible -> pageChooserVisible = false
            moreVisible -> moreVisible = false
            annotationMode -> finishOriginalAnnotation()
        }
    }

    fun goPage(target: Int) {
        val safe = target.coerceIn(0, lastPage)
        if (safe != page) {
            if (pageScrollReady && displayed != null) {
                val position = OriginalViewerScroll(hScroll.value, vScroll.value)
                val previous = scrollByPage[page] ?: OriginalViewerScroll.ZERO
                if (previous != position) {
                    scrollByPage[page] = position
                    latestOnScrollPositionChange(page, position.x, position.y)
                }
            }
            page = safe
            onPageChange(safe)
        }
    }

    /**
     * 翻页入口（1/3 点按、横滑、翻页键）的统一去向：页内优先；到曲目单
     * 边界才换成员。原谱成员可以直接接到下一份原谱或指法谱。
     */
    fun turnPage(direction: ReaderRunDirection) {
        // R91：批注只在本份原谱内换页，不在落笔途中悄悄跨到曲目单的下一首。
        // 要续读下一首，先「完成」退出批注，再走普通看谱的跨曲边界。
        if (annotationMode) {
            goPage(page + if (direction == ReaderRunDirection.NEXT) 1 else -1)
            return
        }
        val run = latestSetlistRun
        when (
            readerRunStep(
                direction = direction,
                pageIndex = page,
                pageCount = lastPage + 1,
                hasPreviousScore = run?.previousId != null,
                hasNextScore = run?.nextId != null,
            )
        ) {
            ReaderRunStep.PAGE -> goPage(page + if (direction == ReaderRunDirection.NEXT) 1 else -1)
            ReaderRunStep.NEXT_SCORE ->
                run?.nextId?.let { latestOnTurnToSetlistMember(it, ReaderRunLanding.FIRST) }
            ReaderRunStep.PREVIOUS_SCORE ->
                run?.previousId?.let { latestOnTurnToSetlistMember(it, ReaderRunLanding.LAST) }
            ReaderRunStep.NONE -> Unit
        }
    }

    // 与指法谱的读谱页共用 1/3 点按分区、20% 横向轻扫和同一套踏板按键：
    // 原谱默认整页适配，左右点按/滑动即可翻页；放大后横滑交给滚动条，避免误翻。
    // 浮层打开或离开查看器时清掉自己的按键 owner，不会抢演奏模式或读谱页的注册。
    DisposableEffect(keyOwner, viewerKeyNavigationActive) {
        if (viewerKeyNavigationActive) {
            PerformanceKeyHub.install(keyOwner) { action ->
                val direction = when (action) {
                    PedalAction.NEXT -> ReaderRunDirection.NEXT
                    PedalAction.PREVIOUS -> ReaderRunDirection.PREVIOUS
                    PedalAction.TOGGLE_PAUSE -> null
                }
                if (direction == null) {
                    false
                } else {
                    turnPage(direction)
                    // 曲目单首/末边界也吞掉翻页键，不让它漏到系统控件。
                    true
                }
            }
        }
        onDispose { PerformanceKeyHub.clear(keyOwner) }
    }

    Box(Modifier.fillMaxSize().background(PAPER)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (chromeVisible) {
                val ink = INK
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChromeIconButton(onClick = onBack, description = "返回", icon = AppIcon.BACK)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        BasicText(
                            text = displayName,
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        setlistRun?.let { run ->
                            BasicText(
                                text = run.contextLabel,
                                style = TextStyle(fontSize = 12.sp, color = MUTED),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    ChromeIconButton(
                        onClick = { toggleBookmark(page) },
                        active = page in bookmarkedPages,
                        description = if (page in bookmarkedPages) "取消本页书签" else "给本页加书签",
                        icon = AppIcon.BOOKMARK,
                    )
                    ChromeIconButton(
                        onClick = {
                            if (annotationMode) finishOriginalAnnotation() else startOriginalAnnotation()
                        },
                        active = annotationMode,
                        description = if (annotationMode) "退出批注" else "批注",
                        icon = AppIcon.PEN,
                    )
                    BasicText(
                        text = "识别",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ACCENT)
                            .clickable { onRecognizeThisPage(page) }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ON_ACCENT),
                        maxLines = 1,
                    )
                    ChromeIconButton(onClick = { moreVisible = true }, description = "更多", icon = AppIcon.MORE)
                }
                exportMessage?.let { message ->
                    BasicText(
                        text = message,
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(pagePaper),
                contentAlignment = Alignment.Center,
            ) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .onSizeChanged { viewerViewport = it }
                        // 页面视口作为一个可缩放的整体：读屏能读「原谱页面」，
                        // 双指张合也只落在这块内容区域里（不会碰到上下工具条）。
                        .semantics { contentDescription = "原谱页面" }
                        .pointerInput(
                            entry.id,
                            page,
                            viewerPointerGestureActive,
                            annotationMode,
                            renderFailed,
                        ) {
                            // 失败卡自带「重试 / 返回曲库」；不让整页点按手势抢掉这两个按钮的动作。
                            if (!viewerPointerGestureActive || renderFailed) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val zoomAtGestureStart = zoom
                                var multiTouch = false
                                var moved = false
                                var last = down.position
                                var pinchActive = false
                                var pinchStartDistance = 0f
                                var pinchStartZoom = zoom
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
                                        val centroidX = (pressed[0].position.x + pressed[1].position.x) / 2f
                                        val centroidY = (pressed[0].position.y + pressed[1].position.y) / 2f
                                        if (!pinchActive) {
                                            pinchActive = true
                                            pinchStartDistance = distance
                                            pinchStartZoom = zoom
                                            pinchStartScrollX = hScroll.value
                                            pinchStartScrollY = vScroll.value
                                            pinchStartAnchorX = centroidX
                                            pinchStartAnchorY = centroidY
                                        } else if (pinchStartDistance > 0f && distance > 0f) {
                                            val nextZoom = originalZoomClamp(
                                                pinchStartZoom * distance / pinchStartDistance,
                                            )
                                            zoom = nextZoom
                                            // 以起手的手指中心为锚：放大后同一段谱仍停在手指下面；
                                            // 两指的质心跟着动，也一并把谱面带着平移。
                                            displayed?.let { pageImage ->
                                                pendingScrollTarget = originalViewerZoomAnchor(
                                                    viewportWidth = size.width.toFloat(),
                                                    viewportHeight = size.height.toFloat(),
                                                    imageWidth = pageImage.width,
                                                    imageHeight = pageImage.height,
                                                    startZoom = pinchStartZoom,
                                                    startScrollX = pinchStartScrollX,
                                                    startScrollY = pinchStartScrollY,
                                                    startAnchorX = pinchStartAnchorX,
                                                    startAnchorY = pinchStartAnchorY,
                                                    currentAnchorX = centroidX,
                                                    currentAnchorY = centroidY,
                                                    newZoom = nextZoom,
                                                )
                                            }
                                        }
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                        continue
                                    }
                                    if (pinchActive) pinchActive = false
                                    event.changes.firstOrNull()?.let { last = it.position }
                                    if (pressed.any {
                                            hypot(
                                                (it.position.x - down.position.x).toDouble(),
                                                (it.position.y - down.position.y).toDouble(),
                                            ).toFloat() > viewConfiguration.touchSlop
                                        }
                                    ) {
                                        moved = true
                                    }
                                    if (pressed.isEmpty()) break
                                }
                                if (multiTouch) {
                                    // 一次双指手势只落盘一次，避免动画帧反复写偏好。
                                    if (zoom != zoomAtGestureStart) latestOnZoomChange(zoom)
                                    return@awaitEachGesture
                                }
                                // R92：批注中单指点按/拖动是落笔，不再走翻页或开关控件；
                                // 两指已在上面按原谱缩放锚点处理，手指抬起后到此直接结束。
                                if (annotationMode) return@awaitEachGesture
                                val width = size.width.toFloat()
                                if (moved) {
                                    // 放大后可横向滚动；这时右滑看上一段谱，不是翻页。
                                    originalViewerSwipeAction(
                                        zoom = zoom,
                                        dx = last.x - down.position.x,
                                        dy = last.y - down.position.y,
                                        width = width,
                                    )?.let { zone ->
                                        if (zone == ReaderTapZone.PREVIOUS_PAGE) {
                                            turnPage(ReaderRunDirection.PREVIOUS)
                                        }
                                        if (zone == ReaderTapZone.NEXT_PAGE) {
                                            turnPage(ReaderRunDirection.NEXT)
                                        }
                                    }
                                } else {
                                    when (originalViewerTapAction(down.position.x, width)) {
                                        OriginalViewerTap.PREVIOUS_PAGE ->
                                            turnPage(ReaderRunDirection.PREVIOUS)
                                        OriginalViewerTap.TOGGLE_CHROME -> chromeVisible = !chromeVisible
                                        OriginalViewerTap.NEXT_PAGE ->
                                            turnPage(ReaderRunDirection.NEXT)
                                    }
                                }
                            }
                        },
                ) {
                    val density = LocalDensity.current
                    val viewportW = with(density) { maxWidth.toPx() }
                    val viewportH = with(density) { maxHeight.toPx() }
                    val targetWidth = originalPageRenderWidth(viewportW, zoom)
                    LaunchedEffect(entry.id, page, targetWidth, renderAttempt) {
                        if (!originalPageNeedsRerender(displayed?.width, targetWidth)) return@LaunchedEffect
                        // 连续点 + / − 时只渲染最后一次落档的宽度。
                        delay(120)
                        renderFailed = false
                        val result = withContext(Dispatchers.Default) {
                            runCatching {
                                renderOriginalPageForDisplay(bytes, entry.name, page, targetWidth)
                            }
                        }
                        result.onSuccess { displayed = it }
                            .onFailure { renderFailed = true }
                    }
                    when {
                        displayed == null && renderFailed -> OriginalPageRenderFailureCard(
                            modifier = Modifier.align(Alignment.Center),
                            onRetry = {
                                renderFailed = false
                                renderAttempt += 1
                            },
                            onBack = onBack,
                        )
                        displayed == null -> BasicText(
                            text = "正在渲染第 ${page + 1} 页…",
                            style = TextStyle(fontSize = 15.sp, color = MUTED),
                            modifier = Modifier.align(Alignment.Center),
                        )
                        else -> {
                            val image = displayed!!
                            val geometry = originalViewerPageGeometry(
                                viewportWidth = viewportW,
                                viewportHeight = viewportH,
                                imageWidth = image.width,
                                imageHeight = image.height,
                                zoom = zoom,
                            )
                            val widthPx = geometry.widthPx.roundToInt().coerceAtLeast(1)
                            val heightPx = geometry.heightPx.roundToInt().coerceAtLeast(1)
                            val insetX = geometry.insetX
                            val insetY = geometry.insetY
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(vScroll)
                                    .horizontalScroll(hScroll),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(
                                            start = with(density) { insetX.toDp() },
                                            top = with(density) { insetY.toDp() },
                                        )
                                        .width(with(density) { widthPx.toDp() })
                                        .height(with(density) { heightPx.toDp() }),
                                ) {
                                    Canvas(Modifier.fillMaxSize()) {
                                        drawImage(
                                            image = image.bitmap,
                                            dstOffset = IntOffset(0, 0),
                                            dstSize = IntSize(
                                                size.width.roundToInt().coerceAtLeast(1),
                                                size.height.roundToInt().coerceAtLeast(1),
                                            ),
                                            colorFilter = if (dark) DARK_PAPER_RASTER_FILTER else null,
                                        )
                                    }
                                    // R88：墨迹层和位图共用同一个页面长宽框；缩放、滚动时
                                    // 归一化点随页面比例一起走，不会脱离原来的谱线。
                                    OriginalInkLayer(
                                        document = inkDocument,
                                        pageIndex = page,
                                        tool = if (annotationMode && inkLoaded) inkTool else null,
                                        penColorArgb = selectedInk.argb,
                                        penWidthFraction = originalInkWidthFraction(selectedPenWidth),
                                        darkPaper = dark,
                                        eraseTolerancePx = with(density) { 16.dp.toPx() },
                                        onStrokeCommitted = { stroke ->
                                            changeInk(OriginalInkEditing.addStroke(inkDocument, stroke))
                                        },
                                        onStrokeErased = { strokeId ->
                                            changeInk(OriginalInkEditing.eraseStroke(inkDocument, strokeId))
                                        },
                                        onPointerActiveChange = { inkPointerActive = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    (bookmarkNotice ?: editNotice)?.let { notice ->
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = if (upNextVisible && upNextTitle != null) 52.dp else 0.dp),
                        ) {
                            ReaderBookmarkNotice(notice)
                        }
                    }
                    if (upNextVisible && upNextTitle != null) {
                        Box(Modifier.align(Alignment.TopCenter)) {
                            ReaderUpNextNotice(upNextTitle)
                        }
                    }
                }
            }
            if (chromeVisible && (!annotationMode || lastPage > 0)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ViewerBarButton(
                        "‹ 上一页",
                        enabled = page > 0 || setlistRun?.previousId != null,
                    ) { turnPage(ReaderRunDirection.PREVIOUS) }
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "第 ${page + 1} / ${entry.pageCount} 页",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { pageChooserVisible = true }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.width(8.dp))
                    ViewerBarButton(
                        "下一页 ›",
                        enabled = page < lastPage || setlistRun?.nextId != null,
                    ) { turnPage(ReaderRunDirection.NEXT) }
                }
                // 批注时只保留上方页码条（上一页 / 页码书签 / 下一页），按钮行仍隐藏；
                // 想放大/缩小可以双指张合：它不落笔、不翻页，仍以手指之间为锚点。
                if (!annotationMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        ViewerBarButton("适应") { setViewerZoom(1f) }
                        Spacer(Modifier.width(6.dp))
                        ViewerBarButton("−", enabled = zoom > ORIGINAL_MIN_ZOOM) {
                            setViewerZoom(zoom / 1.25f, anchorToViewportCenter = true)
                        }
                        BasicText(
                            text = "${(zoom * 100f).roundToInt()}%",
                            modifier = Modifier.padding(horizontal = 8.dp),
                            style = TextStyle(fontSize = 13.sp, color = MUTED),
                        )
                        ViewerBarButton("＋", enabled = zoom < ORIGINAL_MAX_ZOOM) {
                            setViewerZoom(zoom * 1.25f, anchorToViewportCenter = true)
                        }
                    }
                }
            }
            if (annotationMode) {
                ReaderAnnotationBar(
                    canUndo = inkHistory.canUndo,
                    canRedo = inkHistory.canRedo,
                    canClear = inkDocument.strokesOnPage(page).isNotEmpty(),
                    saveFailed = inkSaveFailed,
                    pointerActive = inkPointerActive,
                    selectedTool = inkTool,
                    selectedInk = selectedInk,
                    selectedPenWidth = selectedPenWidth,
                    onUndo = {
                        inkHistory.undo(inkDocument)?.let { step ->
                            inkHistory = step.history
                            inkDocument = step.document
                        }
                    },
                    onRedo = {
                        inkHistory.redo(inkDocument)?.let { step ->
                            inkHistory = step.history
                            inkDocument = step.document
                        }
                    },
                    onSelectTool = { inkTool = it },
                    onSelectInk = { ink ->
                        selectedInk = ink
                        onInkSelected(ink)
                    },
                    onSelectPenWidth = { width ->
                        selectedPenWidth = width
                        onPenWidthSelected(width)
                    },
                    onClearPage = { inkClearAsk = true },
                    onDone = { finishOriginalAnnotation() },
                )
            }
        }

        if (moreVisible) {
            val pageScoreId = entry.linkedScoreForPage(page)
            val openScoreId = pageScoreId ?: entry.linkedScoreId
            val openPage = pageScoreId?.let { page } ?: entry.linkedScorePage
            val openScoreTitle = openScoreId?.let { linkedScoreTitles[it] }
            LibraryMenuOverlay(
                title = displayName,
                subtitle = "第 ${page + 1} / ${entry.pageCount} 页",
                items = buildList {
                    // P2-9：当前页有自己的指法谱时优先打开它；否则回退到本原谱首个链接。
                    if (openScoreId != null && openScoreTitle != null && openPage != null) {
                        add(
                            LibraryMenuItem("从原谱第 ${openPage + 1} 页打开指法谱 · $openScoreTitle") {
                                // 原谱第 N 页对应的指法谱要从第 N 页打开，不能沿用那首谱
                                // 上次停下的页。0 起页号必须原样交出：第 1 页就是 0。
                                onOpenScore(openScoreId, openPage)
                            },
                        )
                    }
                    if (onOrganizePages != null) {
                        add(
                            LibraryMenuItem(
                                label = "整理页面…",
                                detail = "调整页序、转正或移除误扫的页面",
                                onClick = onOrganizePages,
                            ),
                        )
                    }
                    // R89/R90：PDF 与图片原谱上确实有可用的墨迹时才出现「带批注」，
                    // 不拿空白谱的无效入口占位置；原样导出始终保留。
                    if (inkLoaded &&
                        originalInkStrokesForPdfExport(inkDocument.strokes, entry.pageCount) != null
                    ) {
                        add(
                            LibraryMenuItem(
                                label = if (annotatedExportBusy) {
                                    "正在生成带批注的 PDF…"
                                } else {
                                    "导出带批注的 PDF…"
                                },
                                detail = "把手写批注写进 PDF 副本，原谱不受影响",
                                onClick = { exportWithOriginalInk() },
                            ),
                        )
                    }
                    add(
                        LibraryMenuItem("导出原谱…") {
                            exportMusicXmlFile(entry.name, bytes) { outcome ->
                                exportMessage = when (outcome.result) {
                                    ScoreExportResult.SAVED -> exportedFileSavedMessage(outcome, entry.name)
                                    ScoreExportResult.CANCELLED -> null
                                    ScoreExportResult.FAILED -> "导出失败，请重试"
                                }
                            }
                        },
                    )
                    add(
                        LibraryMenuItem("删除原谱…", destructive = true) {
                            deleteConfirm = true
                        },
                    )
                },
                onDismiss = { moreVisible = false },
            )
        }
        if (pageChooserVisible) {
            // R67：与指法谱共用「页码与书签」面板；原谱顶部书签钮和这里的清单读写同一份本机记录。
            ReaderNavigatorOverlay(
                pageIndex = page,
                pageCount = entry.pageCount,
                bookmarkedPages = bookmarkedPages,
                onSelectPage = { target ->
                    goPage(target)
                    pageChooserVisible = false
                },
                onToggleBookmark = { target -> toggleBookmark(target) },
                onDismiss = { pageChooserVisible = false },
            )
        }
        if (deleteConfirm) {
            LibraryDeleteConfirmDialog(
                title = "删除这份原谱？",
                message = "将删除原谱「$displayName」及它与指法谱的链接；这份原谱的识别进度与暂存结果也会清除，已生成的指法谱保留。",
                onCancel = { deleteConfirm = false },
                onDelete = {
                    deleteConfirm = false
                    onDelete()
                },
            )
        }
        if (inkClearAsk) {
            val clearCount = inkDocument.strokesOnPage(page).size
            LibraryDeleteConfirmDialog(
                title = "清除本页批注？",
                message = "将清除本页 $clearCount 条笔迹，清除后无法撤销。",
                confirmLabel = "清除",
                onCancel = { inkClearAsk = false },
                onDelete = {
                    inkDocument = OriginalInkEditing.clearPages(inkDocument, setOf(page))
                    inkHistory = OriginalInkHistory()
                    inkPointerActive = false
                    inkClearAsk = false
                },
            )
        }
    }
}

/**
 * D-001：原谱页渲染失败是可恢复的错误态。保留纸张背景，直接在页面中心给出
 * 白话原因与下一步，避免把 `NullPointerException` 之类的内部异常带到用户面前。
 */
@Composable
private fun OriginalPageRenderFailureCard(
    modifier: Modifier = Modifier,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth(0.66f)
            .clip(RoundedCornerShape(20.dp))
            .background(RAISED_BG)
            .padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText(
            text = ORIGINAL_PAGE_RENDER_FAILURE_TITLE,
            style = TextStyle(
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = INK,
                textAlign = TextAlign.Center,
            ),
        )
        BasicText(
            text = ORIGINAL_PAGE_RENDER_FAILURE_BODY,
            style = TextStyle(
                fontSize = 15.sp,
                color = MUTED,
                textAlign = TextAlign.Center,
                lineHeight = 22.sp,
            ),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(CARD)
                    .clickable(role = Role.Button, onClick = onRetry)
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
                    .clickable(role = Role.Button, onClick = onBack)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                BasicText(
                    text = "返回曲库",
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ON_ACCENT),
                )
            }
        }
    }
}

/** 底栏的小按钮：可用的浅底深字，不可用灰掉。 */
@Composable
private fun ViewerBarButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) CONTROL_BG else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) INK else DISABLED_FG,
        ),
        maxLines = 1,
    )
}
