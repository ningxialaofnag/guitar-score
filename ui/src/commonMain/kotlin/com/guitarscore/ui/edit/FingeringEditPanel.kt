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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 指法编辑面板（T-0305 的界面层）。
 *
 * ## 为什么是「只读投影 + 回调」而不是自己去改数据
 *
 * 面板不持有求解器、不改 `FingeringResult`：它只把 [rows] 画出来，把用户动作通过
 * [onSelect] / [onApply] / [onToggleLock] 上报。这样做有两个直接好处：
 *
 * 1. `:ui` 不必依赖 `:core:fingering`（依赖表见 `ui/build.gradle.kts` 头注释）；
 * 2. 「改了会不会被重算覆盖」这条逻辑只有一处实现（`FingeringEditSession`），
 *    界面不可能自己另发明一套锁定语义。
 *
 * ## 三栏结构
 *
 * ```
 * ┌──────────────────┐
 * │ 音列表（可滚动）    │  ← 每行：音名 · 弦品 · 手指 · 🔒
 * ├──────────────────┤
 * │ 当前音 + 锁定开关   │
 * ├──────────────────┤
 * │ 可选指法（物理可行） │  ← 每行：弦品 · 手指 · 音名，当前项打星
 * └──────────────────┘
 * ```
 *
 * 「可选指法」由宿主用 `FingeringEditSession.optionsFor` 算好传进来：面板**不做物理
 * 校验**，因此不会出现「界面说能改、点了被拒」这种两套口径。
 *
 * @param rows 时间轴顺序的全部可编辑音。
 * @param selectedNoteId 当前选中的音；null 表示没选。
 * @param options 选中音的可选指法；没选中时为空。
 * @param message 最近一次操作的结果提示（例如被拒的原因）；null 表示不显示。
 * @param messageIsError 提示是不是「失败/警告」。成功提示用绿色，失败用红色——
 *   两者共用一种颜色会让用户以为改指法一直失败。
 * @param candidateCount 求解器实际给出的候选数（1..3）。少于 3 时明确提示「只找到
 *   N 条不同候选」，并说明第 1 条只是推荐、不是正确性判断；界面不补造候选。
 * @param width 面板宽度。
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
    Column(
        modifier = modifier
            .width(width)
            .background(Color(0xFFF7F5EF))
            .padding(10.dp),
    ) {
        BasicText(
            text = "指法编辑 · ${rows.size} 个音",
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF3A3A3A)),
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = fingeringCandidateHint(candidateCount),
            style = TextStyle(fontSize = 11.sp, color = Color(0xFF8A8A8A)),
        )
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = 280.dp)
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
                "选一个音（或用 ←/→）开始改指法",
                style = TextStyle(fontSize = 12.sp, color = Color(0xFF8A8A8A)),
            )
            return@Column
        }

        BasicText(
            "${selected.pitchName} · ${selected.stringNumber} 弦 ${fretLabel(selected.fret)} 品 · " +
                "${selected.fingerLabel} · 把位 ${selected.position}",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF3A3A3A)),
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LockChip(locked = selected.isLocked, onClick = { onToggleLock(selected.noteId) })
        }
        if (selected.isUserModified) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                "已手动编辑（隐式锁定，重算不会覆盖）",
                style = TextStyle(fontSize = 11.sp, color = Color(0xFF2E7D32)),
            )
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            "可选指法（已按物理可行性过滤）",
            style = TextStyle(fontSize = 11.sp, color = Color(0xFF8A8A8A)),
        )
        Spacer(Modifier.height(4.dp))
        if (options.isEmpty()) {
            BasicText(
                "这个音在当前和弦里没有别的可行按法",
                style = TextStyle(fontSize = 12.sp, color = Color(0xFF8A8A8A)),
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

@Composable
private fun NoteRowHeader(row: FingeringEditRow, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color(0xFFE8E1D0) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            row.pitchName.padEnd(4),
            style = TextStyle(
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFF3A3A3A),
            ),
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            "${row.stringNumber}弦${fretLabel(row.fret)}品 ${row.fingerLabel}",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF3A3A3A)),
        )
        Spacer(Modifier.weight(1f))
        if (row.isLocked) {
            BasicText("🔒", style = TextStyle(fontSize = 11.sp))
        }
    }
}

@Composable
private fun OptionRow(option: FingeringEditOptionView, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            if (option.isCurrent) "★" else "　",
            style = TextStyle(fontSize = 11.sp, color = Color(0xFF6B8E23)),
        )
        Spacer(Modifier.width(4.dp))
        BasicText(
            "${option.stringNumber} 弦 ${fretLabel(option.fret)} 品 · ${option.fingerLabel}",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF3A3A3A)),
        )
        Spacer(Modifier.weight(1f))
        BasicText(
            option.pitchName,
            style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF8A8A8A)),
        )
    }
}

@Composable
private fun LockChip(locked: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (locked) Color(0xFF3F5F3F) else Color(0xFFD8D2C4))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        BasicText(
            if (locked) "已锁定 · 点解锁" else "未锁 · 点锁定",
            style = TextStyle(fontSize = 11.sp, color = if (locked) Color.White else Color(0xFF3A3A3A)),
        )
    }
}

/** 品位显示：0 品写成「0（空弦）」，避免看起来像漏写。 */
private fun fretLabel(fret: Int): String = if (fret == 0) "0" else fret.toString()
