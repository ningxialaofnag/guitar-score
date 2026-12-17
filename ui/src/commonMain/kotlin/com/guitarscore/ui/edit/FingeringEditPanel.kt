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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    onSelect: (String) -> Unit = {},
    onApply: (FingeringEditOptionView) -> Unit = {},
    onToggleLock: (String) -> Unit = {},
) {
    val selected = rows.firstOrNull { it.noteId == selectedNoteId }
    val selectedIndex = if (selected == null) -1 else rows.indexOf(selected)
    Column(
        modifier = modifier
            .width(width)
            .background(Color(0xFFF7F5EF))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        BasicText(
            text = "改指法",
            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2B2A26)),
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = "点选一个音，再挑一种按法。",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF7A7468)),
        )
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "谱中的音（${rows.size} 个）",
            style = TextStyle(fontSize = 11.sp, color = Color(0xFF7A7468)),
        )
        Spacer(Modifier.height(4.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = 260.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState()),
        ) {
            for (row in rows) {
                NoteRowHeader(
                    row = row,
                    selected = row.noteId == selectedNoteId,
                    onClick = { onSelect(row.noteId) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFD8D2C4)))
        Spacer(Modifier.height(8.dp))

        if (selected == null) {
            BasicText(
                text = "在上面点一个音，这里会列出它的按法。",
                style = TextStyle(fontSize = 12.sp, color = Color(0xFF7A7468)),
            )
            return@Column
        }

        BasicText(
            text = "第 ${selectedIndex + 1} 个音 · ${selected.pitchName}",
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2B2A26)),
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = noteDetail(selected),
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF4A463E)),
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LockChip(locked = selected.isLocked, onClick = { onToggleLock(selected.noteId) })
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = if (selected.isLocked) "再改别的音时，这一处不变" else "再做调整时，这个音可以跟着变",
                style = TextStyle(fontSize = 10.sp, color = Color(0xFF7A7468)),
            )
        }
        if (selected.isUserModified) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "这个音用的是你选的按法",
                style = TextStyle(fontSize = 11.sp, color = Color(0xFF2E7D32)),
            )
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "换一种按法",
            style = TextStyle(fontSize = 11.sp, color = Color(0xFF7A7468)),
        )
        Spacer(Modifier.height(4.dp))
        if (options.isEmpty()) {
            BasicText(
                text = "这个音没有别的按法。",
                style = TextStyle(fontSize = 12.sp, color = Color(0xFF7A7468)),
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
                    color = if (messageIsError) Color(0xFFB3261E) else Color(0xFF2E7D32),
                ),
            )
        }
    }
}

/** 选中音的读法：弦、品、左手与把位。空弦不说「左手 空」。 */
internal fun noteDetail(row: FingeringEditRow): String {
    val fingering = if (row.leftFinger == null) "空弦" else "左手 ${row.fingerLabel}"
    return "${row.stringNumber} 弦 ${row.fret} 品 · $fingering · 第 ${row.position} 把位"
}

@Composable
private fun NoteRowHeader(row: FingeringEditRow, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color(0xFFE8E1D0) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            row.pitchName.padEnd(4),
            style = TextStyle(
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = Color(0xFF3A3A3A),
            ),
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            "${row.stringNumber} 弦 ${row.fret} 品 · ${row.fingerLabel}",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF3A3A3A)),
        )
        Spacer(Modifier.weight(1f))
        if (row.isUserModified) {
            BasicText("已改", style = TextStyle(fontSize = 10.sp, color = Color(0xFF2E7D32)))
        } else if (row.isLocked) {
            BasicText("已固定", style = TextStyle(fontSize = 10.sp, color = Color(0xFF6B5D3E)))
        }
    }
}

@Composable
private fun OptionRow(option: FingeringEditOptionView, onClick: () -> Unit) {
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
                color = Color(0xFF2B2A26),
            ),
        )
        Spacer(Modifier.weight(1f))
        if (option.isCurrent) {
            BasicText(
                "当前",
                style = TextStyle(fontSize = 10.sp, color = Color(0xFF6B5D3E)),
            )
        }
    }
}

/** 一种按法的读法：`5 弦 3 品 · ⓷`，空弦显示「空弦」。 */
internal fun optionLabel(option: FingeringEditOptionView): String {
    val fingering = if (option.leftFinger == null) "空弦" else option.fingerLabel
    return "${option.stringNumber} 弦 ${option.fret} 品 · $fingering"
}

@Composable
private fun LockChip(locked: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (locked) Color(0xFF3F5F3F) else Color(0xFFE4DED0))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        BasicText(
            if (locked) "已固定" else "固定这个音",
            style = TextStyle(fontSize = 11.sp, color = if (locked) Color.White else Color(0xFF3A3A3A)),
        )
    }
}
