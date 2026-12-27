package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.contract.LayoutResult
import com.guitarscore.app.omr.QueuedProofreading
import com.guitarscore.app.omr.RecognitionSource
import com.guitarscore.ui.ScorePageView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 产品化 R1：曲库首页（参考 forScore / 看谱 的信息架构）。
 *
 * 与旧版 LibraryScreen 的区别：
 * - 首屏只有标题、操作、筛选/搜索/排序/视图与内容，不出现内置/用户/只读/缓存/匹配数；
 * - 默认封面网格：每张卡画真实谱面第一页，标题与作曲家各一行（双语文案不堆四行）；
 * - 删除/导出只在长按菜单里；行内没有常驻按钮；
 * - 「＋ 添加」统一承接识别导入、MusicXML、原谱导入与原谱扫描；
 * - 「听音自检」等开发诊断页不放入任何用户入口。
 */
internal enum class LibrarySort(val wire: String, val label: String) {
    RECENT("recent", "最近打开"),
    TITLE("title", "标题"),
    COMPOSER("composer", "作曲家"),
}

internal fun librarySortFromWire(value: String?): LibrarySort =
    LibrarySort.entries.firstOrNull { it.wire == value } ?: LibrarySort.TITLE

internal enum class LibraryView(val wire: String, val label: String) {
    LIST("list", "列表"),
    GRID("grid", "网格"),
}

internal fun libraryViewFromWire(value: String?): LibraryView =
    LibraryView.entries.firstOrNull { it.wire == value } ?: LibraryView.GRID

internal enum class LibraryFilter(val label: String) {
    ALL("全部"),
    FINGERED("指法谱"),
    ORIGINALS("原谱"),
}

/**
 * R73：曲库列表的滚动位置属于浏览上下文。筛选、搜索、排序或视图真的改变后，
 * 旧滚动量已经指向另一份结果，应回到结果开头。首次进入或从看谱页返回时
 * 上下文没有改变，仍保留用户离开前的位置（R28）。
 */
internal data class LibraryScrollContext(
    val filter: LibraryFilter,
    val query: String,
    val sort: LibrarySort,
    val view: LibraryView,
)

internal fun libraryScrollContextChanged(
    previous: LibraryScrollContext?,
    current: LibraryScrollContext,
): Boolean = previous != null && previous != current

@Composable
internal fun LibraryHome(
    entries: List<LibraryEntry>,
    originalEntries: List<OriginalEntry>,
    library: UserLibrary,
    originalLibrary: OriginalLibrary,
    translationMode: MetadataTranslationMode,
    translations: Map<String, MetadataTranslation>,
    showTabRhythm: Boolean = false,
    queue: RecognitionQueue<QueuedProofreading>,
    onOpenQueue: () -> Unit,
    filter: LibraryFilter,
    onFilterChange: (LibraryFilter) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    sort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    recentlyOpened: List<String>,
    metadataOverrides: Map<String, ScoreMetadataOverride>,
    setlists: List<Setlist>,
    onSetlistsChange: (List<Setlist>) -> Unit,
    onSaveScoreInfo: (id: String, title: String, composer: String) -> Unit,
    onResetScoreInfo: (id: String) -> Unit,
    onRenameOriginal: (OriginalEntry, String) -> Unit,
    view: LibraryView,
    onViewChange: (LibraryView) -> Unit,
    importing: Boolean,
    error: String?,
    importFailure: LibraryImportFailure?,
    onDismissImportFailure: () -> Unit,
    exportMessage: String?,
    exportFailed: Boolean,
    onOpen: (LibraryEntry) -> Unit,
    onOpenOriginal: (OriginalEntry) -> Unit,
    onImport: () -> Unit,
    onImportOriginal: () -> Unit,
    onScanOriginal: (RecognitionSource) -> Unit,
    onDelete: (LibraryEntry) -> Unit,
    onDeleteOriginal: (OriginalEntry) -> Unit,
    onExport: (LibraryEntry) -> Unit,
    onExportOriginal: (OriginalEntry) -> Unit,
    onRecognizeOriginal: (OriginalEntry) -> Unit,
    onTuner: () -> Unit,
    onMetronome: () -> Unit,
    metronomeRunning: Boolean,
    onRecognitionImport: () -> Unit,
    onSettings: () -> Unit,
    onSetlists: () -> Unit,
    scrollState: ScrollState,
) {
    val needle = librarySearchText(query.trim())
    val visibleEntries = sortLibraryEntries(
        entries = entries.filter {
            val translated = translations[it.id]
            needle.isEmpty() ||
                librarySearchText(it.title).contains(needle) ||
                librarySearchText(it.composer).contains(needle) ||
                librarySearchText(displayTranslatedTitle(it, translationMode, translated)).contains(needle) ||
                librarySearchText(displayTranslatedComposer(it, translationMode, translated)).contains(needle)
        },
        sort = sort,
        translationMode = translationMode,
        translations = translations,
        recentlyOpened = recentlyOpened,
    )
    val visibleOriginals = sortOriginalEntries(
        originals = originalEntries.filter {
            needle.isEmpty() ||
                librarySearchText(it.name).contains(needle) ||
                librarySearchText(it.kind).contains(needle)
        },
        sort = sort,
        recentlyOpened = recentlyOpened,
    )

    var menuScore by remember { mutableStateOf<LibraryEntry?>(null) }
    var menuOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var deletingScore by remember { mutableStateOf<LibraryEntry?>(null) }
    var deletingOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var editingInfo by remember { mutableStateOf<LibraryEntry?>(null) }
    var editingOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var addMenuVisible by remember { mutableStateOf(false) }
    var scanSourceVisible by remember { mutableStateOf(false) }
    var sortMenuVisible by remember { mutableStateOf(false) }
    var viewMenuVisible by remember { mutableStateOf(false) }
    var setlistTarget by remember { mutableStateOf<LibrarySetlistTarget?>(null) }
    var setlistNotice by remember { mutableStateOf<String?>(null) }
    var appliedScrollContext by remember { mutableStateOf<LibraryScrollContext?>(null) }
    LaunchedEffect(filter, query, sort, view) {
        val current = LibraryScrollContext(filter, query, sort, view)
        if (libraryScrollContextChanged(appliedScrollContext, current)) {
            scrollState.scrollTo(0)
        }
        appliedScrollContext = current
    }
    LaunchedEffect(setlistNotice) {
        val notice = setlistNotice ?: return@LaunchedEffect
        delay(3500)
        if (setlistNotice == notice) setlistNotice = null
    }

    PlatformBackHandler(
        enabled = menuScore != null || menuOriginal != null || addMenuVisible ||
            sortMenuVisible || viewMenuVisible || deletingScore != null || deletingOriginal != null ||
            editingInfo != null || editingOriginal != null || setlistTarget != null ||
            scanSourceVisible || importFailure != null,
    ) {
        when {
            importFailure != null -> onDismissImportFailure()
            editingInfo != null -> editingInfo = null
            editingOriginal != null -> editingOriginal = null
            setlistTarget != null -> setlistTarget = null
            deletingScore != null -> deletingScore = null
            deletingOriginal != null -> deletingOriginal = null
            menuScore != null -> menuScore = null
            menuOriginal != null -> menuOriginal = null
            sortMenuVisible -> sortMenuVisible = false
            viewMenuVisible -> viewMenuVisible = false
            addMenuVisible -> addMenuVisible = false
            scanSourceVisible -> scanSourceVisible = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PAPER)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "曲库",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.weight(1f))
                TunerIconButton(onClick = onTuner)
                Spacer(Modifier.width(2.dp))
                MetronomeIconButton(running = metronomeRunning, onClick = onMetronome)
                Spacer(Modifier.width(2.dp))
                AppIconButton(
                    icon = AppIcon.SETLISTS,
                    description = "曲目单",
                    onClick = onSetlists,
                )
                Spacer(Modifier.width(2.dp))
                AppIconButton(
                    icon = AppIcon.SETTINGS,
                    description = "设置",
                    onClick = onSettings,
                )
                Spacer(Modifier.width(10.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(ACCENT)
                        .clickable(role = Role.Button) { addMenuVisible = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconView(AppIcon.PLUS, ON_ACCENT, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    BasicText(
                        text = "添加",
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ON_ACCENT,
                        ),
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in LibraryFilter.entries) {
                    LibraryFilterChip(
                        label = option.label,
                        active = filter == option,
                    ) { onFilterChange(option) }
                }
                Spacer(Modifier.weight(1f))
                SearchField(query = query, onQueryChange = onQueryChange)
                AppIconButton(
                    icon = AppIcon.SORT,
                    description = "排序（当前：${sort.label}）",
                    onClick = { sortMenuVisible = true },
                )
                AppIconButton(
                    icon = if (view == LibraryView.GRID) AppIcon.GRID else AppIcon.LIST,
                    description = "显示方式（当前：${view.label}）",
                    onClick = { viewMenuVisible = true },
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
                    style = TextStyle(fontSize = 13.sp, color = ERROR),
                )
            }
            exportMessage?.let { message ->
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = message,
                    style = TextStyle(
                        fontSize = 13.sp,
                        color = if (exportFailed) ERROR else ACCENT,
                    ),
                )
            }
            setlistNotice?.let { message ->
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = message,
                    style = TextStyle(fontSize = 13.sp, color = ACCENT),
                )
            }

            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState),
            ) {
                // 与旧版一致：视图/筛选/排序/搜索变化时整体换一棵子树。
                // Compose iOS 在只换分支、复用无 key 子节点时会在 LayoutNode.onChildRemoved
                // 崩溃（列表→网格 必现，2026-12-17 模拟器），key 让整块重建即可。
                key(view, filter, sort, query, visibleEntries, visibleOriginals) {
                val showBoth = filter == LibraryFilter.ALL &&
                    visibleEntries.isNotEmpty() && visibleOriginals.isNotEmpty()
                if (filter != LibraryFilter.ORIGINALS) {
                    if (showBoth) {
                        SectionLabel("指法谱")
                    }
                    if (visibleEntries.isEmpty()) {
                        // 「全部」下只有原谱时省略指法谱分段，不额外说一句「还没有指法谱」。
                        if (filter != LibraryFilter.ALL || visibleOriginals.isEmpty()) {
                            EmptyHint(
                                if (query.isNotBlank()) {
                                    "没有找到「${query.trim()}」"
                                } else {
                                    "还没有指法谱。点右上角「＋ 添加」扫描或导入一份乐谱。"
                                },
                            )
                        }
                    } else if (view == LibraryView.GRID) {
                        for (rowEntries in visibleEntries.chunked(3)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                for (entry in rowEntries) {
                                    val trans = translations[entry.id]
                                    ScoreCard(
                                        modifier = Modifier.weight(1f),
                                        entry = entry,
                                        library = library,
                                        showTabRhythm = showTabRhythm,
                                        title = libraryCardTitle(entry, translationMode, trans),
                                        originalTitle = libraryCardOriginalTitle(
                                            entry,
                                            translationMode,
                                            trans,
                                        ),
                                        composer = libraryCardComposer(entry, translationMode, trans),
                                        onClick = { onOpen(entry) },
                                        onLongClick = { menuScore = entry },
                                    )
                                }
                                if (rowEntries.size < 3) {
                                    repeat(3 - rowEntries.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                        }
                    } else {
                        for (entry in visibleEntries) {
                            val trans = translations[entry.id]
                            ScoreRowCard(
                                title = libraryCardTitle(entry, translationMode, trans),
                                originalTitle = libraryCardOriginalTitle(entry, translationMode, trans),
                                composer = libraryCardComposer(entry, translationMode, trans),
                                onClick = { onOpen(entry) },
                                onLongClick = { menuScore = entry },
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                if (filter != LibraryFilter.FINGERED) {
                    if (showBoth) {
                        Spacer(Modifier.height(6.dp))
                        SectionLabel("原谱")
                    }
                    if (visibleOriginals.isEmpty()) {
                        // 只有用户明确在「原谱」筛选里才说没有原谱；
                        // 「全部」下搜索时，指法谱那一节已经给过一次「没有找到」，别再重复。
                        if (filter == LibraryFilter.ORIGINALS) {
                            EmptyHint(
                                if (query.isNotBlank()) {
                                    "没有找到「${query.trim()}」"
                                } else {
                                    "还没有原谱。点右上角「＋ 添加」保存 PDF 或图片。"
                                },
                            )
                        }
                    } else if (view == LibraryView.GRID) {
                        for (rowOriginals in visibleOriginals.chunked(3)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                for (original in rowOriginals) {
                                    OriginalCard(
                                        modifier = Modifier.weight(1f),
                                        entry = original,
                                        library = originalLibrary,
                                        onClick = { onOpenOriginal(original) },
                                        onLongClick = { menuOriginal = original },
                                    )
                                }
                                if (rowOriginals.size < 3) {
                                    repeat(3 - rowOriginals.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                        }
                    } else {
                        for (original in visibleOriginals) {
                            OriginalRowCard(
                                entry = original,
                                onClick = { onOpenOriginal(original) },
                                onLongClick = { menuOriginal = original },
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                }
            }
        }

        menuScore?.let { entry ->
            val trans = translations[entry.id]
            LibraryMenuOverlay(
                title = libraryCardTitle(entry, translationMode, trans),
                subtitle = libraryCardComposer(entry, translationMode, trans).ifBlank { null },
                items = scoreMenuCommands(entry).map { command ->
                    LibraryMenuItem(
                        label = command.label,
                        destructive = command == LibraryMenuCommand.DELETE,
                        onClick = {
                            when (command) {
                                LibraryMenuCommand.OPEN -> onOpen(entry)
                                LibraryMenuCommand.ADD_TO_SETLIST -> setlistTarget = LibrarySetlistTarget(
                                    memberId = entry.id,
                                    title = libraryCardTitle(entry, translationMode, trans),
                                )
                                LibraryMenuCommand.EDIT_INFO -> editingInfo = entry
                                LibraryMenuCommand.RECOGNIZE -> Unit
                                LibraryMenuCommand.EXPORT -> onExport(entry)
                                LibraryMenuCommand.DELETE -> deletingScore = entry
                                LibraryMenuCommand.ORIGINAL_EDIT_INFO -> Unit
                            }
                        },
                    )
                },
                onDismiss = { menuScore = null },
            )
        }
        menuOriginal?.let { original ->
            LibraryMenuOverlay(
                title = originalCardTitle(original),
                subtitle = originalSubtitle(original),
                items = originalMenuCommands().map { command ->
                    LibraryMenuItem(
                        label = command.label,
                        destructive = command == LibraryMenuCommand.DELETE,
                        onClick = {
                            when (command) {
                                LibraryMenuCommand.OPEN -> onOpenOriginal(original)
                                LibraryMenuCommand.ADD_TO_SETLIST -> setlistTarget = LibrarySetlistTarget(
                                    memberId = setlistOriginalMemberId(original.id),
                                    title = originalCardTitle(original),
                                )
                                LibraryMenuCommand.RECOGNIZE -> onRecognizeOriginal(original)
                                LibraryMenuCommand.EXPORT -> onExportOriginal(original)
                                LibraryMenuCommand.DELETE -> deletingOriginal = original
                                LibraryMenuCommand.EDIT_INFO -> Unit
                                LibraryMenuCommand.ORIGINAL_EDIT_INFO -> editingOriginal = original
                            }
                        },
                    )
                },
                onDismiss = { menuOriginal = null },
            )
        }
        if (addMenuVisible) {
            LibraryMenuOverlay(
                title = "添加",
                subtitle = "选一种方式，把乐谱加入曲库。",
                items = buildList {
                    for (choice in LIBRARY_ADD_CHOICES) {
                        // 已有导入在走系统文件面板时，不再给第二个选文件的入口。
                        if (importing && choice.action == LibraryAddAction.IMPORT_MUSICXML) continue
                        add(
                            LibraryMenuItem(
                                label = choice.label,
                                detail = choice.detail,
                                section = choice.group,
                            ) {
                                when (choice.action) {
                                    LibraryAddAction.RECOGNIZE_IMPORT -> onRecognitionImport()
                                    LibraryAddAction.IMPORT_MUSICXML -> onImport()
                                    LibraryAddAction.IMPORT_ORIGINAL -> onImportOriginal()
                                    LibraryAddAction.SCAN_ORIGINAL -> scanSourceVisible = true
                                }
                            },
                        )
                    }
                },
                onDismiss = { addMenuVisible = false },
            )
        }
        if (sortMenuVisible) {
            LibraryMenuOverlay(
                title = "排序",
                subtitle = "选择立即生效，并会记住这次选择。",
                items = LibrarySort.entries.map { option ->
                    LibraryMenuItem(
                        label = option.label,
                        detail = librarySortDetail(option),
                        selected = option == sort,
                    ) {
                        onSortChange(option)
                    }
                },
                onDismiss = { sortMenuVisible = false },
            )
        }
        if (scanSourceVisible) {
            LibraryMenuOverlay(
                title = "扫描原谱",
                subtitle = "选一种照片来源。会裁掉纸外背景并存为原谱，不会生成指法谱。",
                items = SCAN_ORIGINAL_SOURCES.map { choice ->
                    LibraryMenuItem(label = choice.label, detail = choice.detail) {
                        onScanOriginal(choice.source)
                    }
                },
                onDismiss = { scanSourceVisible = false },
            )
        }
        if (viewMenuVisible) {
            LibraryMenuOverlay(
                title = "显示方式",
                subtitle = "选择立即生效，并会记住这次选择。",
                items = LIBRARY_VIEW_OPTIONS.map { option ->
                    LibraryMenuItem(
                        label = option.label,
                        detail = libraryViewDetail(option),
                        selected = option == view,
                    ) {
                        onViewChange(option)
                    }
                },
                onDismiss = { viewMenuVisible = false },
            )
        }
        deletingScore?.let { entry ->
            val trans = translations[entry.id]
            LibraryDeleteConfirmDialog(
                title = "删除这首指法谱？",
                message = "将删除《${libraryCardTitle(entry, translationMode, trans)}》及其批注；原谱不受影响。",
                onCancel = { deletingScore = null },
                onDelete = {
                    deletingScore = null
                    onDelete(entry)
                },
            )
        }
        deletingOriginal?.let { original ->
            LibraryDeleteConfirmDialog(
                title = "删除这份原谱？",
                message = "将删除原谱「${originalCardTitle(original)}」及它与指法谱的链接；这份原谱的识别进度与暂存结果也会清除，已生成的指法谱保留。",
                onCancel = { deletingOriginal = null },
                onDelete = {
                    deletingOriginal = null
                    onDeleteOriginal(original)
                },
            )
        }
        editingInfo?.let { entry ->
            LibraryScoreInfoDialog(
                entry = entry,
                hasOverride = metadataOverrides.containsKey(entry.id),
                onCancel = { editingInfo = null },
                onSave = { title, composer ->
                    editingInfo = null
                    onSaveScoreInfo(entry.id, title, composer)
                },
                onReset = {
                    editingInfo = null
                    onResetScoreInfo(entry.id)
                },
            )
        }
        editingOriginal?.let { original ->
            LibraryOriginalNameDialog(
                entry = original,
                onCancel = { editingOriginal = null },
                onSave = { newName ->
                    editingOriginal = null
                    onRenameOriginal(original, newName)
                },
            )
        }
        setlistTarget?.let { target ->
            LibraryAddToSetlistDialog(
                target = target,
                setlists = setlists,
                onSetlistsChange = onSetlistsChange,
                onNotice = { setlistNotice = it },
                onDismiss = { setlistTarget = null },
            )
        }
        importFailure?.let { failure ->
            LibraryImportErrorDialog(
                failure = failure,
                onRetry = {
                    val retryOriginal = failure.retryOriginal
                    onDismissImportFailure()
                    if (retryOriginal) onImportOriginal() else onImport()
                },
                onDismiss = onDismissImportFailure,
            )
        }
    }
}

// ── 文案与标签 ─────────────────────────────────────────────────────────────

/** 生卒年只进元数据/详情，不进曲库卡面。 */
private val COMPOSER_YEARS = Regex("""\s*[（(]\s*\d{4}\s*[–—-]\s*\d{4}\s*[）)]""")

internal fun composerName(text: String): String = text.replace(COMPOSER_YEARS, "").trim()

/** 卡面主标题：中文模式优先译文，原文模式保持原文。 */
internal fun libraryCardTitle(
    entry: LibraryEntry,
    mode: MetadataTranslationMode,
    translated: MetadataTranslation?,
): String = when (mode) {
    MetadataTranslationMode.ORIGINAL -> entry.title
    else -> translated?.title?.takeIf { it.isNotBlank() } ?: entry.title
}

/** 中英对照时的副标题（原文）；其余模式为 null。 */
internal fun libraryCardOriginalTitle(
    entry: LibraryEntry,
    mode: MetadataTranslationMode,
    translated: MetadataTranslation?,
): String? {
    if (mode != MetadataTranslationMode.BILINGUAL) return null
    val title = translated?.title?.takeIf { it.isNotBlank() } ?: return null
    return entry.title.takeIf { it != title }
}

/** 卡面作曲家：一行，去掉生卒年。 */
internal fun libraryCardComposer(
    entry: LibraryEntry,
    mode: MetadataTranslationMode,
    translated: MetadataTranslation?,
): String = composerName(
    when (mode) {
        MetadataTranslationMode.ORIGINAL -> entry.composer
        else -> translated?.composer?.takeIf { it.isNotBlank() } ?: entry.composer
    },
)

internal fun originalCardTitle(entry: OriginalEntry): String = originalDisplayTitle(entry.name)

internal fun originalSubtitle(entry: OriginalEntry): String = "${entry.pageCount} 页"

// ── 卡片与行 ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScoreCard(
    modifier: Modifier,
    entry: LibraryEntry,
    library: UserLibrary,
    showTabRhythm: Boolean,
    title: String,
    originalTitle: String?,
    composer: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // 深色外观里封面也是一张谱：纯黑纸白谱，而不是留在黑卡片里的白纸。
    val sheet = scorePaperFor(AppColors.dark)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1032f / 1376f)
                .background(sheet),
        ) {
            ScoreCover(
                entry = entry,
                library = library,
                showTabRhythm = showTabRhythm,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!originalTitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                BasicText(
                    text = originalTitle,
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (composer.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                BasicText(
                    text = composer,
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ScoreCover(
    entry: LibraryEntry,
    library: UserLibrary,
    showTabRhythm: Boolean,
    modifier: Modifier,
) {
    val dark = AppColors.dark
    val rules = scoreRulesFor(dark, showTabRhythm)
    val paper = Color(rules.paper)
    var layout by remember(entry.id) { mutableStateOf<LayoutResult?>(null) }
    var failed by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(entry.id) {
        val loaded = withContext(Dispatchers.Default) {
            runCatching {
                val bytes = library.readBytes(entry) ?: return@runCatching null
                // 封面只要排版，不求解指法：快，也不会和打开曲谱抢 400ms 求解预算。
                ScoreDocumentBuilder.coverLayout(entry, bytes)
            }.getOrNull()
        }
        layout = loaded
        failed = loaded == null
    }
    val current = layout
    if (current != null) {
        ScorePageView(
            layout = current,
            modifier = modifier.background(paper),
            pageIndex = 0,
            rules = rules,
            background = paper,
        )
    } else {
        Box(modifier.background(paper), contentAlignment = Alignment.Center) {
            BasicText(
                text = if (failed) "无法预览" else "",
                style = TextStyle(
                    fontSize = 12.sp,
                    color = if (dark) MUTED else Color(0xFFCFC7B7),
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScoreRowCard(
    title: String,
    originalTitle: String?,
    composer: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
                text = title,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!originalTitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = originalTitle,
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (composer.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = composer,
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OriginalCard(
    modifier: Modifier,
    entry: OriginalEntry,
    library: OriginalLibrary,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val sheet = scorePaperFor(AppColors.dark)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1032f / 1376f)
                .background(sheet),
        ) {
            OriginalCover(
                entry = entry,
                library = library,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            BasicText(
                text = originalCardTitle(entry),
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            BasicText(
                text = originalSubtitle(entry),
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 1,
            )
        }
    }
}

/**
 * 产品化 R8：原谱卡显示真正的第 1 页，而不是一律用文档占位图。
 *
 * 与查看器共用只读的浏览渲染（PDF 从矢量源、图片按原像素），这里只取卡片需要的尺寸：
 * 768 px 宽 — iPad 上一张卡约 320 pt，2× 屏约 640 px，768 够清楚又不会给曲库带回一堆
 * 3072 px 的大位图。加载/解码失败时退回文档占位图，卡片仍可打开。
 */
@Composable
private fun OriginalCover(
    entry: OriginalEntry,
    library: OriginalLibrary,
    modifier: Modifier,
) {
    val dark = AppColors.dark
    var image by remember(entry.id) { mutableStateOf<DisplayPageImage?>(null) }
    var failed by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(entry.id) {
        val loaded = withContext(Dispatchers.Default) {
            runCatching {
                val bytes = library.read(entry) ?: return@runCatching null
                renderOriginalPageForDisplay(
                    bytes = bytes,
                    name = entry.name,
                    pageIndex = 0,
                    targetWidthPx = ORIGINAL_DISPLAY_MIN_RENDER_WIDTH,
                )
            }.getOrNull()
        }
        image = loaded
        failed = loaded == null
    }
    val current = image
    if (current == null) {
        Box(modifier.background(PLACEHOLDER_BG), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val placeholderIcon = PLACEHOLDER_ICON
                Canvas(Modifier.size(46.dp)) { drawDocumentIcon(placeholderIcon) }
                if (failed) {
                    Spacer(Modifier.height(10.dp))
                    BasicText(
                        text = "无法预览",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
            }
        }
    } else {
        Canvas(modifier.background(RAISED_BG).padding(8.dp)) {
            val fitted = originalCoverFit(
                containerWidth = size.width,
                containerHeight = size.height,
                imageWidth = current.width,
                imageHeight = current.height,
            ) ?: return@Canvas
            drawImage(
                image = current.bitmap,
                dstOffset = IntOffset(fitted.left, fitted.top),
                dstSize = IntSize(fitted.width, fitted.height),
                colorFilter = if (dark) DARK_PAPER_RASTER_FILTER else null,
            )
        }
    }
}

/** 原谱首页在 3:4 卡面里的等比居中矩形；不裁切，横竖版原稿都保留整页。 */
internal data class OriginalCoverFit(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

internal fun originalCoverFit(
    containerWidth: Float,
    containerHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
): OriginalCoverFit? {
    if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) return null
    val scale = min(containerWidth / imageWidth, containerHeight / imageHeight)
    val width = (imageWidth * scale).roundToInt().coerceAtLeast(1)
    val height = (imageHeight * scale).roundToInt().coerceAtLeast(1)
    return OriginalCoverFit(
        left = ((containerWidth - width) / 2f).roundToInt().coerceAtLeast(0),
        top = ((containerHeight - height) / 2f).roundToInt().coerceAtLeast(0),
        width = width,
        height = height,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OriginalRowCard(
    entry: OriginalEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
                text = originalCardTitle(entry),
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            BasicText(
                text = originalSubtitle(entry),
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 1,
            )
        }
    }
}

// ── 控件 ───────────────────────────────────────────────────────────────────

@Composable
private fun LibraryFilterChip(label: String, active: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ACTIVE_BG else CHIP_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 15.dp, vertical = 7.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) ON_ACTIVE else INK,
        ),
        maxLines = 1,
    )
}

@Composable
private fun SectionLabel(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 10.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
    )
}

@Composable
private fun EmptyHint(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(start = 2.dp, top = 8.dp, bottom = 16.dp),
        style = TextStyle(fontSize = 14.sp, color = MUTED),
    )
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val searchInk = MUTED
    Row(
        modifier = Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CARD)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconView(AppIcon.SEARCH, searchInk, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                BasicText(
                    text = "搜索标题或作曲家",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = INK),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            AppIconButton(
                icon = AppIcon.CLEAR,
                description = "清除搜索",
                onClick = {
                    onQueryChange("")
                    focus.clearFocus()
                },
                modifier = Modifier.size(32.dp),
                tint = searchInk,
                iconSize = 18.dp,
            )
        }
    }
}

private fun DrawScope.drawDocumentIcon(color: Color) {
    val stroke = 2.dp.toPx()
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(w * 0.22f, h * 0.06f)
        lineTo(w * 0.62f, h * 0.06f)
        lineTo(w * 0.86f, h * 0.30f)
        lineTo(w * 0.86f, h * 0.94f)
        lineTo(w * 0.22f, h * 0.94f)
        close()
    }
    drawPath(path, color, style = Stroke(width = stroke))
    // 折角 + 两条正文线。
    drawLine(color, Offset(w * 0.62f, h * 0.06f), Offset(w * 0.62f, h * 0.30f), stroke)
    drawLine(color, Offset(w * 0.62f, h * 0.30f), Offset(w * 0.86f, h * 0.30f), stroke)
    drawLine(color, Offset(w * 0.36f, h * 0.54f), Offset(w * 0.72f, h * 0.54f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.36f, h * 0.72f), Offset(w * 0.64f, h * 0.72f), stroke, cap = StrokeCap.Round)
}
