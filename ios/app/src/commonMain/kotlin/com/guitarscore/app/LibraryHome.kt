package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.contentDescription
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
import com.guitarscore.ui.ScorePageView
import com.guitarscore.ui.render.RenderRules
import kotlinx.coroutines.Dispatchers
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
internal enum class LibrarySort(val label: String) {
    TITLE("标题"),
    COMPOSER("作曲家"),
}

internal enum class LibraryView(val label: String) {
    LIST("列表"),
    GRID("网格"),
}

internal enum class LibraryFilter(val label: String) {
    ALL("全部"),
    FINGERED("指法谱"),
    ORIGINALS("原谱"),
}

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
    onTuner: () -> Unit,
    onMetronome: () -> Unit,
    metronomeRunning: Boolean,
    onRecognitionImport: () -> Unit,
    onSettings: () -> Unit,
) {
    val iconInk = INK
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

    var menuScore by remember { mutableStateOf<LibraryEntry?>(null) }
    var menuOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var deletingScore by remember { mutableStateOf<LibraryEntry?>(null) }
    var deletingOriginal by remember { mutableStateOf<OriginalEntry?>(null) }
    var addMenuVisible by remember { mutableStateOf(false) }
    var sortMenuVisible by remember { mutableStateOf(false) }

    PlatformBackHandler(
        enabled = menuScore != null || menuOriginal != null || addMenuVisible ||
            sortMenuVisible || deletingScore != null || deletingOriginal != null,
    ) {
        when {
            deletingScore != null -> deletingScore = null
            deletingOriginal != null -> deletingOriginal = null
            menuScore != null -> menuScore = null
            menuOriginal != null -> menuOriginal = null
            sortMenuVisible -> sortMenuVisible = false
            addMenuVisible -> addMenuVisible = false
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
                LibraryIconButton(onClick = onSettings, description = "设置") { drawGear(iconInk) }
                Spacer(Modifier.width(10.dp))
                BasicText(
                    text = "＋ 添加",
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(ACCENT)
                        .clickable { addMenuVisible = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ON_ACCENT,
                    ),
                    maxLines = 1,
                )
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
                LibraryIconButton(onClick = { sortMenuVisible = true }, description = "排序") { drawSort(iconInk) }
                LibraryIconButton(
                    onClick = { onViewChange(if (view == LibraryView.GRID) LibraryView.LIST else LibraryView.GRID) },
                    description = if (view == LibraryView.GRID) "切换到列表视图" else "切换到网格视图",
                ) { drawViewToggle(view == LibraryView.GRID, iconInk) }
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

            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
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
                title = originalCardTitle(original),
                subtitle = originalSubtitle(original),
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
        if (addMenuVisible) {
            LibraryMenuOverlay(
                title = "添加",
                items = buildList {
                    add(LibraryMenuItem("识别导入（文件 / 相册 / 相机）") { onRecognitionImport() })
                    if (!importing) {
                        add(LibraryMenuItem("导入 MusicXML…") { onImport() })
                    }
                    add(LibraryMenuItem("导入原谱（PDF / 图片）…") { onImportOriginal() })
                    add(LibraryMenuItem("扫描原谱…") { onScanOriginal() })
                },
                onDismiss = { addMenuVisible = false },
            )
        }
        if (sortMenuVisible) {
            LibraryMenuOverlay(
                title = "排序",
                items = LibrarySort.entries.map { option ->
                    LibraryMenuItem(
                        label = if (option == sort) "${option.label}（当前）" else option.label,
                    ) {
                        onSortChange(option)
                    }
                },
                onDismiss = { sortMenuVisible = false },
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
                message = "将删除原谱「${originalCardTitle(original)}」及它与指法谱的链接；已生成的指法谱保留。",
                onCancel = { deletingOriginal = null },
                onDelete = {
                    deletingOriginal = null
                    onDeleteOriginal(original)
                },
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

internal fun originalCardTitle(entry: OriginalEntry): String {
    val raw = entry.name.substringBeforeLast('.').ifBlank { entry.name }
    // 相册选择器 / 相机给的是系统临时文件名，原谱卡不显示 photo-<时间戳>。
    return if (raw.startsWith("photo-")) "相册照片" else raw
}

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
                .background(Color.White),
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
            modifier = modifier.background(Color.White),
            pageIndex = 0,
            rules = RenderRules.PRINT.copy(show_tab_rhythm = showTabRhythm),
            background = Color.White,
        )
    } else {
        Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
            BasicText(
                text = if (failed) "无法预览" else "",
                style = TextStyle(fontSize = 12.sp, color = Color(0xFFCFC7B7)),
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
                .background(Color.White),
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
            .clickable(onClick = onClick)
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
        Canvas(Modifier.size(16.dp)) { drawMagnifier(searchInk) }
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
            Spacer(Modifier.width(6.dp))
            BasicText(
                text = "✕",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        onQueryChange("")
                        focus.clearFocus()
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun LibraryIconButton(
    onClick: () -> Unit,
    description: String,
    icon: DrawScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(21.dp)) { icon() }
    }
}

private fun DrawScope.drawMagnifier(color: Color) {
    val stroke = 1.6.dp.toPx()
    val radius = size.minDimension * 0.30f
    drawCircle(
        color = color,
        radius = radius,
        center = Offset(size.width * 0.42f, size.height * 0.42f),
        style = Stroke(width = stroke),
    )
    drawLine(
        color = color,
        start = Offset(size.width * 0.62f, size.height * 0.62f),
        end = Offset(size.width * 0.92f, size.height * 0.92f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawSort(color: Color) {
    val stroke = 1.8.dp.toPx()
    val left = size.width * 0.08f
    // 三条由长到短的横线（排序）。
    drawLine(color, Offset(left, size.height * 0.22f), Offset(size.width * 0.58f, size.height * 0.22f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(left, size.height * 0.50f), Offset(size.width * 0.46f, size.height * 0.50f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(left, size.height * 0.78f), Offset(size.width * 0.34f, size.height * 0.78f), stroke, cap = StrokeCap.Round)
    // 右侧上/下小箭头。
    val ax = size.width * 0.78f
    drawLine(color, Offset(ax, size.height * 0.16f), Offset(ax, size.height * 0.84f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(ax, size.height * 0.16f), Offset(ax - size.width * 0.10f, size.height * 0.32f), stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(ax, size.height * 0.84f), Offset(ax + size.width * 0.10f, size.height * 0.68f), stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawViewToggle(grid: Boolean, color: Color) {
    if (grid) {
        // 四宫格：表示当前是网格视图（点它可切到列表）。
        val gap = size.width * 0.12f
        val cell = (size.width - gap) / 2f
        for (i in 0..1) {
            for (j in 0..1) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(i * (cell + gap), j * (cell + gap)),
                    size = Size(cell, cell),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cell * 0.18f),
                    style = Stroke(width = 1.7.dp.toPx()),
                )
            }
        }
    } else {
        val stroke = 1.8.dp.toPx()
        for (i in 0..2) {
            val y = size.height * (0.22f + i * 0.28f)
            drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(size.width * 0.12f, y))
            drawLine(color, Offset(size.width * 0.30f, y), Offset(size.width * 0.94f, y), stroke, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawGear(color: Color) {
    val stroke = 1.7.dp.toPx()
    val center = Offset(size.width / 2f, size.height / 2f)
    val ring = size.minDimension * 0.30f
    val tip = size.minDimension * 0.46f
    drawCircle(color, radius = ring, center = center, style = Stroke(width = stroke))
    drawCircle(color, radius = ring * 0.36f, center = center, style = Stroke(width = stroke))
    // 8 个齿：沿 45° 一圈，用固定的方向向量避免引入三角函数依赖。
    val dirs = listOf(
        1f to 0f, 0.7071f to 0.7071f, 0f to 1f, -0.7071f to 0.7071f,
        -1f to 0f, -0.7071f to -0.7071f, 0f to -1f, 0.7071f to -0.7071f,
    )
    for ((dx, dy) in dirs) {
        drawLine(
            color = color,
            start = Offset(center.x + dx * ring, center.y + dy * ring),
            end = Offset(center.x + dx * tip, center.y + dy * tip),
            strokeWidth = stroke * 1.6f,
            cap = StrokeCap.Round,
        )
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
