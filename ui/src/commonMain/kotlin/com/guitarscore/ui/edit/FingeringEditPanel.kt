package com.guitarscore.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 改指法面板的配色。:ui 不认识应用壳的主题类型，所以由外壳通过
 * [LocalFingeringEditColors] 注入明暗两套；预览与旧调用默认浅色，行为不变。
 * 深色值与应用壳的 AppPalette 对齐：same paper/ink/muted/accent 语义。
 */
@Immutable
data class FingeringEditColors(
    val background: Color,
    val ink: Color,
    val muted: Color,
    val secondary: Color,
    val rowInk: Color,
    val listBackground: Color,
    val divider: Color,
    val success: Color,
    val error: Color,
    val selectedRow: Color,
    val lockedBackground: Color,
    val lockIdleBackground: Color,
    val lockedText: Color,
    val lockIdleText: Color,
    val noteInk: Color,
    val neutralLabel: Color,
)

val LightFingeringEditColors = FingeringEditColors(
    background = Color(0xFFF7F5EF),
    ink = Color(0xFF2B2A26),
    muted = Color(0xFF6F685B),
    secondary = Color(0xFF4A463E),
    rowInk = Color(0xFF3A3A3A),
    listBackground = Color.White,
    divider = Color(0xFFD8D2C4),
    success = Color(0xFF2E7D32),
    error = Color(0xFFB3261E),
    selectedRow = Color(0xFFE8E1D0),
    lockedBackground = Color(0xFF3F5F3F),
    lockIdleBackground = Color(0xFFE4DED0),
    lockedText = Color.White,
    lockIdleText = Color(0xFF3A3A3A),
    noteInk = Color(0xFF6B5D3E),
    neutralLabel = Color(0xFF6B5D3E),
)

val DarkFingeringEditColors = FingeringEditColors(
    background = Color(0xFF1F1D19),
    ink = Color(0xFFEDE6D8),
    muted = Color(0xFFA49A88),
    secondary = Color(0xFFC9C0B1),
    rowInk = Color(0xFFDCD5C8),
    listBackground = Color(0xFF171614),
    divider = Color(0xFF3D3830),
    success = Color(0xFF8BD89E),
    error = Color(0xFFFF8A80),
    selectedRow = Color(0xFF3B3326),
    lockedBackground = Color(0xFF2E5B3B),
    lockIdleBackground = Color(0xFF3A3228),
    lockedText = Color(0xFFF3EFE3),
    lockIdleText = Color(0xFFEDE6D8),
    noteInk = Color(0xFFD3BFA4),
    neutralLabel = Color(0xFFD3BFA4),
)

val LocalFingeringEditColors = staticCompositionLocalOf { LightFingeringEditColors }

/**
 * 改指法面板（产品化后的指法编辑层）。
 *
 * 面板只把 [rows] 画出来，把用户动作通过 [onSelect] / [onApply] / [onToggleLock] 上报，
 * 不持有求解器也不改 `FingeringResult`。因此界面与数据之间只有一份语义。
 *
 * 文案只说用户要做的事：选一个音、挑一种按法、固定住不想被后续修改带动的音。
 * 求解器的候选数、代价排序、物理可行性过滤等工程口径不进入界面。
 *
 * @param rows 时间轴顺序的全部可编辑音。
 * @param selectedNoteId 当前选中的音；null 表示没选。
 * @param options 选中音的可选指法；没选中时为空。
 * @param message 最近一次操作的结果提示；null 表示不显示。
 * @param messageIsError 提示是不是「失败/警告」。
 * @param candidateCount 求解器候选数（保留入参以兼容宿主，不在界面展示）。
 */
@Composable
fun FingeringEditPanel(
    rows: List<FingeringEditRow>,
    selectedNoteId: String?,
    options: List<FingeringEditOptionView>,
    message: String?,
    modifier: Modifier = Modifier,
    messageIsError: Boolean = false,
    candidateCount: Int = 3,
    width: androidx.compose.ui.unit.Dp = 300.dp,
    /** R49：本次编辑有尚未保存的修改。 */
    dirty: Boolean = false,
    /** R49：用户手动改过的音数（保存后仍显示「已保存 N 处」）。 */
    savedCount: Int = 0,
    /** R49：点「保存指法」；null 时不显示保存条（旧调用方与预览不受影响）。 */
    onSave: (() -> Unit)? = null,
    /** R49：点「完成」退出指法编辑；null 时不显示这个按钮。 */
    onDone: (() -> Unit)? = null,
    /** R51：用户保存过指法（含纯固定/解固定记录），或本次有未保存改动。 */
    hasSavedEdits: Boolean = false,
    /** R51：点「恢复自动指法…」；null 时不显示这个入口（旧调用方与预览不受影响）。 */
    onReset: (() -> Unit)? = null,
    /** R102：还能不能撤销上一次成功的修改或固定。 */
    canUndo: Boolean = false,
    /** R102：刚撤销的修改还能不能重做。 */
    canRedo: Boolean = false,
    /** R102：撤销最近一次修改或固定；null 时不显示这组历史按钮（旧调用方与预览不受影响）。 */
    onUndo: (() -> Unit)? = null,
    /** R102：重做最近一次被撤销的修改或固定。 */
    onRedo: (() -> Unit)? = null,
    /** R103：选中音当前所在的页与总页数；一并对齐左侧谱面，这个提示让用户知道翻到了哪。 */
    currentPage: Int? = null,
    pageCount: Int? = null,
    onSelect: (String) -> Unit = {},
    onApply: (FingeringEditOptionView) -> Unit = {},
    onToggleLock: (String) -> Unit = {},
) {
    val colors = LocalFingeringEditColors.current
    val selected = rows.firstOrNull { it.noteId == selectedNoteId }
    val selectedIndex = if (selected == null) -1 else rows.indexOf(selected)
    val listState = rememberLazyListState()
    // R100：用「上一音 / 下一音」或列表点选后，目标行必须自己滚进可视范围，
    // 不能再让用户从已滚走的 69 行里猜它去了哪里。只跟随选中项，不改列表顺序。
    LaunchedEffect(selectedNoteId, rows.size) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    Column(
        modifier = modifier
            .width(width)
            .background(colors.background)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "改指法",
                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.ink),
                modifier = Modifier.weight(1f),
            )
            if (onDone != null) {
                BasicText(
                    text = "完成",
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onDone)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.ink),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "点左侧谱面或下面清单里的音，再挑一种按法。",
            style = TextStyle(fontSize = 12.sp, color = colors.muted),
        )
        if (onSave != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.listBackground)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = when {
                        dirty -> "有未保存的指法修改"
                        savedCount > 0 -> "已保存 $savedCount 处修改，重开仍保留"
                        else -> "改完点右侧「保存指法」"
                    },
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = if (dirty) colors.error else colors.muted,
                        lineHeight = 15.sp,
                    ),
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (dirty) colors.ink else colors.divider)
                        .clickable(enabled = dirty, role = Role.Button, onClick = onSave)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        text = "保存指法",
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (dirty) colors.background else colors.muted,
                        ),
                    )
                }
            }
        }
        val showReset = onReset != null && (dirty || hasSavedEdits || savedCount > 0)
        if (onUndo != null || showReset) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onUndo != null) {
                    NoteStepButton(label = "撤销", enabled = canUndo, onClick = onUndo)
                    Spacer(Modifier.width(6.dp))
                    NoteStepButton(label = "重做", enabled = canRedo, onClick = onRedo ?: {})
                    Spacer(Modifier.weight(1f))
                }
                if (showReset && onReset != null) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onReset)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "恢复自动指法…",
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.muted),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "谱中的音（${rows.size} 个）",
            style = TextStyle(fontSize = 11.sp, color = colors.muted),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NoteStepButton(
                label = "上一音",
                enabled = selectedIndex in 1..rows.lastIndex,
                onClick = { neighborNoteId(rows, selectedNoteId, -1)?.let(onSelect) },
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                BasicText(
                    text = if (selectedIndex >= 0) "第 ${selectedIndex + 1} / ${rows.size} 个音" else "共 ${rows.size} 个音",
                    style = TextStyle(fontSize = 11.sp, color = colors.muted),
                )
            }
            NoteStepButton(
                label = "下一音",
                enabled = selectedIndex in 0 until rows.lastIndex,
                onClick = { neighborNoteId(rows, selectedNoteId, 1)?.let(onSelect) },
            )
        }
        Spacer(Modifier.height(4.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = 260.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.listBackground),
        ) {
            itemsIndexed(rows) { index, row ->
                NoteRowHeader(
                    row = row,
                    ordinal = index + 1,
                    selected = row.noteId == selectedNoteId,
                    onClick = { onSelect(row.noteId) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
        Spacer(Modifier.height(8.dp))

        if (selected == null) {
            BasicText(
                text = "在上面点一个音，这里会列出它的按法。",
                style = TextStyle(fontSize = 12.sp, color = colors.muted),
            )
            return@Column
        }

        // R103：选中项在另一页时左侧已跟着翻页，这里同时写明页码，避免只报小节号时
        // 用户不知道第 22 小节在哪。单页谱也显示「第 1 / 1 页」，口径与看谱顶栏一致。
        if (currentPage != null && pageCount != null && pageCount > 0) {
            BasicText(
                text = "第 ${currentPage + 1} / $pageCount 页",
                style = TextStyle(fontSize = 11.sp, color = colors.muted),
            )
            Spacer(Modifier.height(2.dp))
        }
        BasicText(
            text = "第 ${selected.measureLabel} 小节 · 第 ${selectedIndex + 1} 个音 · ${selected.pitchName}",
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.ink),
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = noteDetail(selected),
            style = TextStyle(fontSize = 12.sp, color = colors.secondary),
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LockChip(locked = selected.isLocked, onClick = { onToggleLock(selected.noteId) })
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = if (selected.isLocked) "再改别的音时，这一处不变" else "再做调整时，这个音可以跟着变",
                style = TextStyle(fontSize = 10.sp, color = colors.muted),
            )
        }
        if (selected.isUserModified) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "这个音用的是你选的按法",
                style = TextStyle(fontSize = 11.sp, color = colors.success),
            )
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "换一种按法",
            style = TextStyle(fontSize = 11.sp, color = colors.muted),
        )
        Spacer(Modifier.height(4.dp))
        if (options.isEmpty()) {
            BasicText(
                text = "这个音没有别的按法。",
                style = TextStyle(fontSize = 12.sp, color = colors.muted),
            )
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                for (option in options) {
                    OptionRow(option = option, onClick = { onApply(option) })
                }
            }
        }
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                message,
                style = TextStyle(
                    fontSize = 11.sp,
                    color = if (messageIsError) colors.error else colors.success,
                ),
            )
        }
    }
}

/** 选中音的读法：弦、品、左右手与把位。空弦不说「左手 空」。 */
internal fun noteDetail(row: FingeringEditRow): String {
    val fingering = if (row.leftFinger == null) "空弦" else "左手 ${row.fingerLabel}"
    val right = row.rightFinger?.let { " · 右手 $it" }.orEmpty()
    return "${row.stringNumber} 弦 ${row.fret} 品 · $fingering · 第 ${row.position} 把位$right"
}

@Composable
private fun NoteStepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalFingeringEditColors.current
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) colors.listBackground else colors.divider)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) colors.ink else colors.muted,
            ),
        )
    }
}

@Composable
private fun NoteRowHeader(row: FingeringEditRow, ordinal: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalFingeringEditColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colors.selectedRow else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    row.pitchName.padEnd(4),
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = colors.rowInk,
                    ),
                )
                Spacer(Modifier.width(6.dp))
                BasicText(
                    "${row.stringNumber} 弦 ${row.fret} 品 · ${row.fingerLabel}",
                    style = TextStyle(fontSize = 12.sp, color = colors.rowInk),
                )
                Spacer(Modifier.weight(1f))
                if (row.isUserModified) {
                    BasicText("已改", style = TextStyle(fontSize = 10.sp, color = colors.success))
                } else if (row.isLocked) {
                    BasicText("已固定", style = TextStyle(fontSize = 10.sp, color = colors.noteInk))
                }
            }
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "第 ${row.measureLabel} 小节 · 第 $ordinal 个音",
                style = TextStyle(fontSize = 10.sp, color = colors.muted),
            )
        }
    }
}

@Composable
private fun OptionRow(option: FingeringEditOptionView, onClick: () -> Unit) {
    val colors = LocalFingeringEditColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            optionLabel(option),
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = if (option.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.ink,
            ),
        )
        Spacer(Modifier.weight(1f))
        if (option.isCurrent) {
            BasicText(
                "当前",
                style = TextStyle(fontSize = 10.sp, color = colors.noteInk),
            )
        }
    }
}

/** 一种按法的读法：`5 弦 3 品 · ⓷`，空弦显示「空弦」。 */
fun optionLabel(option: FingeringEditOptionView): String {
    val fingering = if (option.leftFinger == null) "空弦" else option.fingerLabel
    return "${option.stringNumber} 弦 ${option.fret} 品 · $fingering"
}

@Composable
private fun LockChip(locked: Boolean, onClick: () -> Unit) {
    val colors = LocalFingeringEditColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (locked) colors.lockedBackground else colors.lockIdleBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        BasicText(
            if (locked) "已固定" else "固定这个音",
            style = TextStyle(fontSize = 11.sp, color = if (locked) colors.lockedText else colors.lockIdleText),
        )
    }
}
