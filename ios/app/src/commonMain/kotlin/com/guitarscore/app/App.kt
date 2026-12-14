package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.ui.ScorePageView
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
 *   2. 把装载出来的 LayoutResult 交给 :ui 的 ScorePageView。
 * 任何坐标/指法/音高都不在这里算——那些全在 core/ 与 LayoutResult 里。
 */

private val PAPER = Color(0xFFFAF7F0)
private val INK = Color(0xFF2B2A26)
private val MUTED = Color(0xFF8A8375)
private val ACCENT = Color(0xFF7A5C3E)
private val CARD = Color(0xFFFFFFFF)
private val DISABLED_BG = Color(0xFFE7E0D2)
private val DISABLED_FG = Color(0xFFB0A897)

/**
 * 启动参数的解析：`--open <曲库 id>` 直接打开某首曲子（默认停在曲库）。
 *
 * 存在的理由：模拟器上没有无障碍点击脚本时，验收要用 `simctl launch ... --open <id>`
 * 直接进到看谱页截图（与 `:ui:preview` 的 `--edit` / `--performance-view` 同性质）。
 * 不是用户功能，界面上也没有入口。
 */
object LaunchArguments {
    const val OPEN_FLAG = "--open"

    fun parseOpenScoreId(args: List<String>): String? {
        val index = args.indexOf(OPEN_FLAG)
        if (index < 0) return null
        return args.getOrNull(index + 1)?.takeIf { it.isNotBlank() }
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
fun GuitarScoreApp(initialScoreId: String? = null) {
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
        ReaderScreen(entry = selected, library = library, onBack = { selectedId = null })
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
private fun ReaderScreen(entry: LibraryEntry, library: UserLibrary, onBack: () -> Unit) {
    var document by remember { mutableStateOf<ScoreDocument?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var pageIndex by remember { mutableStateOf(0) }

    // 换曲子时重新装载。读盘、求解都是 CPU/IO 活，必须离开主线程（A4：不在主线程调 solve）。
    LaunchedEffect(entry.id) {
        loading = true
        document = null
        error = null
        pageIndex = 0
        val bytes = withContext(Dispatchers.Default) { library.readBytes(entry) }
        if (bytes == null) {
            error = "找不到曲谱资源：${entry.id}"
            loading = false
            return@LaunchedEffect
        }
        try {
            document = withContext(Dispatchers.Default) { ScoreDocumentBuilder.build(entry, bytes) }
        } catch (t: Throwable) {
            error = t.message ?: t::class.simpleName ?: "未知错误"
        } finally {
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        TopBar(entry = entry, onBack = onBack)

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
                doc != null -> PagePane(document = doc, pageIndex = pageIndex)
            }
        }

        val doc = document
        if (doc != null) {
            PagerBar(
                document = doc,
                pageIndex = pageIndex,
                onPrevious = { if (pageIndex > 0) pageIndex -= 1 },
                onNext = { if (pageIndex < doc.pageCount - 1) pageIndex += 1 },
            )
        }
    }
}

@Composable
private fun TopBar(entry: LibraryEntry, onBack: () -> Unit) {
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
    }
}

@Composable
private fun PagePane(document: ScoreDocument, pageIndex: Int) {
    val pageAspect = (document.layout.viewport.width_px / document.layout.viewport.height_px).toFloat()
    val safeIndex = pageIndex.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0))
    // 一页按整宽画、纵向可滚：整页 1032×1376 放不进 iPad 竖屏的可用高度，
    // 与其缩到看不清，不如保持整页可见的宽度让用户滑（与导出的整页图同构）。
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ScorePageView(
            layout = document.layout,
            pageIndex = safeIndex,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(pageAspect),
        )
    }
}

@Composable
private fun PagerBar(
    document: ScoreDocument,
    pageIndex: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PagerButton(label = "上一页", enabled = pageIndex > 0, onClick = onPrevious)
        Spacer(Modifier.width(14.dp))
        BasicText(
            text = "第 ${pageIndex + 1} / ${document.pageCount} 页 · ${document.systemCount} 行 · " +
                "${document.measureCount} 小节",
            style = TextStyle(fontSize = 13.sp, color = MUTED),
        )
        Spacer(Modifier.width(14.dp))
        PagerButton(
            label = "下一页",
            enabled = pageIndex < document.pageCount - 1,
            onClick = onNext,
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = TextStyle(fontSize = 14.sp, color = foreground),
    )
}
