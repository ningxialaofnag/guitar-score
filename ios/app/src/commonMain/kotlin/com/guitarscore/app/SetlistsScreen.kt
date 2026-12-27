package com.guitarscore.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 曲目单里的可打开成员：指法谱与原谱共用一行、共用顺序。 */
private enum class SetlistItemKind { SCORE, ORIGINAL }

private data class SetlistItemView(
    val memberId: String,
    val title: String,
    val detail: String,
    val kind: SetlistItemKind,
)

private fun setlistItemViews(
    entries: List<LibraryEntry>,
    originalEntries: List<OriginalEntry>,
    translationMode: MetadataTranslationMode,
    translations: Map<String, MetadataTranslation>,
): List<SetlistItemView> = buildList {
    for (entry in entries) {
        add(
            SetlistItemView(
                memberId = entry.id,
                title = libraryCardTitle(entry, translationMode, translations[entry.id]),
                detail = libraryCardComposer(entry, translationMode, translations[entry.id]),
                kind = SetlistItemKind.SCORE,
            ),
        )
    }
    for (original in originalEntries) {
        add(
            SetlistItemView(
                memberId = setlistOriginalMemberId(original.id),
                title = originalCardTitle(original),
                detail = "原谱 · ${original.pageCount} 页",
                kind = SetlistItemKind.ORIGINAL,
            ),
        )
    }
}

/**
 * R22：曲目单。曲库之外第二层「我要用哪几首、按什么顺序」的组织方式，
 * 对齐 forScore 的 Setlists：列表、单内顺序、按单打开、改名删单；
 * 不改曲库、不复制乐谱；这里只负责界面，数据与持久化在 [Setlists.kt]。
 */
@Composable
internal fun SetlistsScreen(
    setlists: List<Setlist>,
    entries: List<LibraryEntry>,
    originalEntries: List<OriginalEntry>,
    translationMode: MetadataTranslationMode,
    translations: Map<String, MetadataTranslation>,
    activeSetlistId: String?,
    onBackToLibrary: () -> Unit,
    onCloseSetlist: () -> Unit,
    onOpenSetlist: (String) -> Unit,
    onOpenMember: (String) -> Unit,
    onSetlistsChange: (List<Setlist>) -> Unit,
    homeScrollState: ScrollState,
    detailScrollState: ScrollState,
) {
    val items = remember(entries, originalEntries, translationMode, translations) {
        setlistItemViews(entries, originalEntries, translationMode, translations)
    }
    val byMember = remember(items) { items.associateBy { it.memberId } }
    val known = remember(items) { items.map { it.memberId }.toSet() }
    val active = activeSetlistId?.let { id -> setlists.firstOrNull { it.id == id } }
    if (active == null) {
        SetlistHome(
            setlists = setlists,
            known = known,
            onBackToLibrary = onBackToLibrary,
            onOpenSetlist = onOpenSetlist,
            onSetlistsChange = onSetlistsChange,
            scrollState = homeScrollState,
        )
    } else {
        SetlistDetail(
            setlist = active,
            setlists = setlists,
            known = known,
            items = items,
            byMember = byMember,
            onClose = onCloseSetlist,
            onOpenMember = onOpenMember,
            onSetlistsChange = onSetlistsChange,
            scrollState = detailScrollState,
        )
    }
}

@Composable
private fun SetlistHome(
    setlists: List<Setlist>,
    known: Set<String>,
    onBackToLibrary: () -> Unit,
    onOpenSetlist: (String) -> Unit,
    onSetlistsChange: (List<Setlist>) -> Unit,
    scrollState: ScrollState,
) {
    var creating by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(icon = AppIcon.BACK, description = "返回曲库", onClick = onBackToLibrary)
                Spacer(Modifier.width(6.dp))
                BasicText(
                    text = "曲目单",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.weight(1f))
                if (setlists.isNotEmpty()) {
                    SetlistTextButton(
                        label = "＋ 新建",
                        description = "新建曲目单",
                        primary = true,
                        onClick = { creating = true },
                    )
                }
            }

            if (setlists.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 80.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        text = "还没有曲目单",
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = "把手头要练或要演出的曲子排成一单，练习时直接从这一单依次打开。",
                        style = TextStyle(fontSize = 14.sp, color = MUTED, textAlign = TextAlign.Center),
                    )
                    Spacer(Modifier.height(22.dp))
                    SetlistTextButton(
                        label = "新建曲目单",
                        primary = true,
                        onClick = { creating = true },
                    )
                }
            } else {
                Spacer(Modifier.height(18.dp))
                BasicText(
                    text = "把这次要练或要演的曲子排成一单，按自己的顺序依次打开。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (setlist in setlists) {
                        val count = setlist.scoreIds.count { it in known }
                        SetlistSummaryCard(
                            name = setlist.name,
                            count = count,
                            onClick = { onOpenSetlist(setlist.id) },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        if (creating) {
            SetlistNameDialog(
                title = "新建曲目单",
                note = "起个名字，再把要练或要演的曲子排进来。",
                initialName = "",
                confirmLabel = "创建",
                setlists = setlists,
                editingId = null,
                onDismiss = { creating = false },
                onConfirm = { name ->
                    val id = newSetlistId(setlists)
                    onSetlistsChange(setlists + Setlist(id, name))
                    creating = false
                    onOpenSetlist(id)
                },
            )
        }
    }
}

@Composable
private fun SetlistSummaryCard(name: String, count: Int, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .border(1.dp, DIVIDER, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = name,
                    style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = if (count == 0) "还没有曲谱" else "$count 首",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
            BasicText(
                text = "打开",
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ACCENT),
            )
        }
    }
}

@Composable
private fun SetlistDetail(
    setlist: Setlist,
    setlists: List<Setlist>,
    known: Set<String>,
    items: List<SetlistItemView>,
    byMember: Map<String, SetlistItemView>,
    onClose: () -> Unit,
    onOpenMember: (String) -> Unit,
    onSetlistsChange: (List<Setlist>) -> Unit,
    scrollState: ScrollState,
) {
    var editing by remember(setlist.id) { mutableStateOf(false) }
    var adding by remember(setlist.id) { mutableStateOf(false) }
    var menuOpen by remember(setlist.id) { mutableStateOf(false) }
    var renaming by remember(setlist.id) { mutableStateOf(false) }
    var deleting by remember(setlist.id) { mutableStateOf(false) }

    val visibleIds = setlist.scoreIds.filter { it in known }
    val visibleItems = visibleIds.mapNotNull { byMember[it] }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(icon = AppIcon.BACK, description = "返回曲目单", onClick = onClose)
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(
                        text = setlist.name,
                        style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = if (visibleItems.isEmpty()) "还没有曲谱" else "${visibleItems.size} 首",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }
                AppIconButton(
                    icon = AppIcon.MORE,
                    description = "更多曲目单操作",
                    onClick = { menuOpen = true },
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SetlistTextButton(
                    label = "添加曲谱",
                    primary = true,
                    onClick = { adding = true },
                )
                if (visibleItems.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    SetlistTextButton(
                        label = if (editing) "完成" else "调整顺序",
                        primary = false,
                        onClick = { editing = !editing },
                    )
                }
            }
            if (visibleItems.size > 1 && !editing) {
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = "从这一单打开曲谱后，翻过末页会直接进入下一首；翻回首页回到上一首。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            if (editing && visibleItems.size > 1) {
                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = "点 ↑ 或 ↓ 调整顺序；点「移除」只从这份曲目单拿掉，不会删除曲谱。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            Spacer(Modifier.height(16.dp))

            if (visibleItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        text = "这一单还没有曲谱",
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = "点上面的「添加曲谱」，从曲库选几首排进来。",
                        style = TextStyle(fontSize = 14.sp, color = MUTED, textAlign = TextAlign.Center),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for ((index, item) in visibleItems.withIndex()) {
                        if (editing) {
                            SetlistEditRow(
                                index = index,
                                total = visibleItems.size,
                                title = item.title,
                                detail = item.detail,
                                onUp = {
                                    onSetlistsChange(
                                        moveSetlistScore(setlists, setlist.id, index, -1),
                                    )
                                },
                                onDown = {
                                    onSetlistsChange(
                                        moveSetlistScore(setlists, setlist.id, index, 1),
                                    )
                                },
                                onRemove = {
                                    onSetlistsChange(
                                        removeScoreFromSetlist(setlists, setlist.id, item.memberId),
                                    )
                                },
                            )
                        } else {
                            SetlistScoreRow(
                                index = index,
                                title = item.title,
                                detail = item.detail,
                                onClick = { onOpenMember(item.memberId) },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        if (adding) {
            SetlistAddScoresDialog(
                setlist = setlist,
                setlists = setlists,
                items = items,
                onSetlistsChange = onSetlistsChange,
                onDismiss = { adding = false },
            )
        }
        if (menuOpen) {
            LibraryMenuOverlay(
                title = setlist.name,
                subtitle = "曲目单只决定顺序，不复制乐谱。",
                items = listOf(
                    LibraryMenuItem("重命名…", onClick = { renaming = true }),
                    LibraryMenuItem(
                        "删除曲目单…",
                        destructive = true,
                        onClick = { deleting = true },
                    ),
                ),
                onDismiss = { menuOpen = false },
            )
        }
        if (renaming) {
            SetlistNameDialog(
                title = "重命名曲目单",
                note = "只改曲目单的名字，不会动里面的曲谱。",
                initialName = setlist.name,
                confirmLabel = "保存",
                setlists = setlists,
                editingId = setlist.id,
                onDismiss = { renaming = false },
                onConfirm = { name ->
                    onSetlistsChange(renameSetlist(setlists, setlist.id, name))
                    renaming = false
                },
            )
        }
        if (deleting) {
            LibraryDeleteConfirmDialog(
                title = "删除这个曲目单？",
                message = "只删除曲目单「${setlist.name}」，不会删除曲库里的乐谱。",
                onCancel = { deleting = false },
                onDelete = {
                    deleting = false
                    onSetlistsChange(deleteSetlist(setlists, setlist.id))
                    onClose()
                },
            )
        }
    }
}

@Composable
private fun SetlistScoreRow(
    index: Int,
    title: String,
    detail: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CARD)
            .border(1.dp, DIVIDER, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "${index + 1}",
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
            modifier = Modifier.width(32.dp),
        )
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = detail,
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SetlistEditRow(
    index: Int,
    total: Int,
    title: String,
    detail: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CARD)
            .border(1.dp, DIVIDER, RoundedCornerShape(12.dp))
            .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "${index + 1}",
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
            modifier = Modifier.width(28.dp),
        )
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotBlank()) {
                BasicText(
                    text = detail,
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SetlistStepButton(
            label = "↑",
            description = "上移《$title》",
            enabled = index > 0,
            onClick = onUp,
        )
        SetlistStepButton(
            label = "↓",
            description = "下移《$title》",
            enabled = index < total - 1,
            onClick = onDown,
        )
        SetlistTextButton(
            label = "移除",
            description = "移除《$title》",
            primary = false,
            dangerous = true,
            onClick = onRemove,
        )
    }
}

@Composable
private fun SetlistStepButton(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) INK else DISABLED_FG,
            ),
        )
    }
}

@Composable
internal fun SetlistTextButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    description: String? = null,
    dangerous: Boolean = false,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) ACCENT else CONTROL_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    primary -> ON_ACCENT
                    dangerous -> ERROR
                    else -> INK
                },
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun SetlistAddScoresDialog(
    setlist: Setlist,
    setlists: List<Setlist>,
    items: List<SetlistItemView>,
    onSetlistsChange: (List<Setlist>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sorted = remember(items, setlist.id) {
        items.sortedWith(
            compareBy({ librarySearchText(it.title) }, { it.kind.ordinal }, { it.memberId }),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(640.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "添加曲谱",
                    style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                SetlistTextButton(label = "完成", primary = false, onClick = onDismiss)
            }
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "点一首添加到「${setlist.name}」；再点一次就从这一单拿掉。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (item in sorted) {
                    val added = item.memberId in setlist.scoreIds
                    val title = item.title
                    val actionDescription = (if (added) "移除《$title》" else "添加《$title》") +
                        if (item.kind == SetlistItemKind.ORIGINAL) "，原谱" else ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (added) CONTROL_BG else Color.Transparent)
                            .clickable(role = Role.Button) {
                                onSetlistsChange(
                                    if (added) {
                                        removeScoreFromSetlist(setlists, setlist.id, item.memberId)
                                    } else {
                                        addScoreToSetlist(setlists, setlist.id, item.memberId)
                                    },
                                )
                            }
                            .semantics {
                                contentDescription = actionDescription
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                text = title,
                                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.detail.isNotBlank()) {
                                BasicText(
                                    text = item.detail,
                                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        BasicText(
                            text = if (added) "已添加" else "添加",
                            style = TextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (added) ACCENT else MUTED,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SetlistNameDialog(
    title: String,
    note: String,
    initialName: String,
    confirmLabel: String,
    setlists: List<Setlist>,
    editingId: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var triedSave by remember(initialName) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val error = if (triedSave) validateSetlistName(name, setlists, editingId) else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 26.dp, vertical = 24.dp),
        ) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = note,
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(18.dp))
            BasicText(
                text = "名称",
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CONTROL_BG)
                    .border(1.dp, if (error != null) ERROR else DIVIDER, RoundedCornerShape(10.dp))
                    .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    if (name.isEmpty()) {
                        BasicText(
                            text = "例如：晚间练习、周末演出",
                            style = TextStyle(fontSize = 17.sp, color = MUTED),
                        )
                    }
                    BasicTextField(
                        value = name,
                        onValueChange = { if (it.length <= 120) name = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 17.sp, color = INK),
                        cursorBrush = SolidColor(ACCENT),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "曲目单名称输入" },
                    )
                }
                if (name.isNotEmpty()) {
                    AppIconButton(
                        icon = AppIcon.CLEAR,
                        description = "清除名称",
                        onClick = { name = "" },
                        modifier = Modifier.width(38.dp).height(38.dp),
                        tint = MUTED,
                        iconSize = 18.dp,
                    )
                }
            }
            if (error != null) {
                Spacer(Modifier.height(5.dp))
                BasicText(
                    text = error.message,
                    style = TextStyle(fontSize = 12.sp, color = ERROR),
                )
            }
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                SetlistTextButton(label = "取消", primary = false, onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                SetlistTextButton(
                    label = confirmLabel,
                    primary = true,
                    onClick = {
                        triedSave = true
                        if (validateSetlistName(name, setlists, editingId) == null) {
                            focus.clearFocus()
                            onConfirm(cleanSetlistName(name))
                        }
                    },
                )
            }
        }
    }
}
