package com.guitarscore.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * R104：指法编辑的底栏，只给「现在选中了谁、怎么在谱面上改、改完怎么收尾」。
 *
 * **不是找音面板。** 这里不再有全曲音名清单、上一音/下一音或逐条候选按法：
 * 目标音就在眼前谱面，按住音符或六线谱数字上下拖，一格换一处弦品位置，松手才生效。
 * 选中音的左手手指（①–④）与右手手指（p/i/m/a）才用点按的小选择；不编辑就保持
 * 求解器给的默认。R108：右手也进了这个弹框，不让左手改得了、右手只能看。
 *
 * @param rows 全曲可编辑音（只用于取选中音的小节号/全谱音序与已改计数，不渲染成清单）
 * @param options 选中音的可行指法；切换选中音后异步更新
 * @param dragPreview 当前手指拖动中的目标按法；松手前不写入乐谱
 */
@Composable
fun FingeringEditBar(
    rows: List<FingeringEditRow>,
    selectedNoteId: String?,
    options: List<FingeringEditOptionView>,
    message: String?,
    messageIsError: Boolean,
    dragPreview: FingeringEditOptionView?,
    dirty: Boolean,
    savedCount: Int,
    hasSavedEdits: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    currentPage: Int?,
    pageCount: Int?,
    onApply: (FingeringEditOptionView) -> Unit,
    onToggleLock: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onDone: () -> Unit,
    onReset: (() -> Unit)? = null,
    onApplyRightFinger: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalFingeringEditColors.current
    val selectedIndex = rows.indexOfFirst { it.noteId == selectedNoteId }
    val selected = rows.getOrNull(selectedIndex)
    // 只在选中音的选项载入后才有拖动模型；切换瞬间 options 还是上一音的，不能拿来猜。
    val dragModel = remember(selectedNoteId, options) {
        selectedNoteId?.let { id ->
            fingeringDragModel(id, options)?.takeIf { it.noteId == id }
        }
    }
    val currentChoice = dragModel?.currentChoice
    var fingerMenuOpen by remember(selectedNoteId, selected?.stringNumber, selected?.fret) {
        mutableStateOf(false)
    }
    var rightMenuOpen by remember(selectedNoteId, selected?.rightFinger) {
        mutableStateOf(false)
    }
    val showReset = onReset != null && (dirty || hasSavedEdits || savedCount > 0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "改指法",
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.ink),
            )
            Spacer(Modifier.width(10.dp))
            if (selected != null) {
                if (currentPage != null && pageCount != null && pageCount > 0) {
                    BasicText(
                        text = "第 ${currentPage + 1} / $pageCount 页",
                        style = TextStyle(fontSize = 11.sp, color = colors.muted),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                BasicText(
                    text = "第 ${selected.measureLabel} 小节 · 第 ${selectedIndex + 1} 个音 · ${selected.pitchName}",
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.ink),
                    maxLines = 1,
                )
                Spacer(Modifier.width(10.dp))
                BasicText(
                    text = noteDetail(selected),
                    style = TextStyle(fontSize = 12.sp, color = colors.secondary),
                    maxLines = 1,
                )
                Spacer(Modifier.width(14.dp))
                if (dirty) {
                    BasicText(
                        text = "有未保存的指法修改",
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.error),
                        maxLines = 1,
                    )
                } else if (savedCount > 0) {
                    BasicText(
                        text = "已保存 $savedCount 处修改",
                        style = TextStyle(fontSize = 11.sp, color = colors.muted),
                        maxLines = 1,
                    )
                }
            } else {
                BasicText(
                    text = "点谱面上的音符或品数，选中要改的那个音",
                    style = TextStyle(fontSize = 14.sp, color = colors.muted),
                )
            }
            Spacer(Modifier.weight(1f))
            BarAction(text = "完成", enabled = true, primary = false, onClick = onDone)
        }
        Spacer(Modifier.padding(top = 1.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarAction(text = "撤销", enabled = canUndo, primary = false, onClick = onUndo)
            Spacer(Modifier.width(5.dp))
            BarAction(text = "重做", enabled = canRedo, primary = false, onClick = onRedo)
            if (selected != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected.isLocked) colors.lockedBackground else colors.lockIdleBackground,
                        )
                        .clickable(role = Role.Button) { onToggleLock(selected.noteId) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = if (selected.isLocked) "已固定" else "固定这个音",
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected.isLocked) colors.lockedText else colors.lockIdleText,
                        ),
                    )
                }
                val fingerOptions = currentChoice?.options.orEmpty()
                if (fingerOptions.size > 1) {
                    Spacer(Modifier.width(5.dp))
                    BarAction(
                        text = "左手 ${selected.fingerLabel}",
                        enabled = true,
                        primary = fingerMenuOpen,
                        onClick = {
                            fingerMenuOpen = !fingerMenuOpen
                            rightMenuOpen = false
                        },
                    )
                }
                if (selected.rightFinger != null) {
                    Spacer(Modifier.width(5.dp))
                    BarAction(
                        text = "右手 ${selected.rightFinger}",
                        enabled = true,
                        primary = rightMenuOpen,
                        onClick = {
                            rightMenuOpen = !rightMenuOpen
                            fingerMenuOpen = false
                        },
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            BasicText(
                text = editBarStatus(
                    hasSelection = selected != null,
                    dragPreview = dragPreview,
                    message = message,
                    messageIsError = messageIsError,
                    canDrag = dragModel?.canDrag == true,
                    positionCount = dragModel?.positions?.size ?: 0,
                ),
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = if (dragPreview != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        dragPreview != null -> colors.ink
                        message != null && messageIsError -> colors.error
                        message != null -> colors.success
                        else -> colors.muted
                    },
                ),
                maxLines = 2,
            )
            if (showReset) {
                Spacer(Modifier.width(6.dp))
                BarAction(text = "恢复自动指法…", enabled = true, primary = false, onClick = onReset)
            }
            Spacer(Modifier.width(6.dp))
            BarAction(text = "保存指法", enabled = dirty, primary = dirty, onClick = onSave)
        }
        if (fingerMenuOpen && selected != null && currentChoice != null && currentChoice.options.size > 1) {
            Spacer(Modifier.padding(top = 2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "这个位置的左手手指",
                    style = TextStyle(fontSize = 11.sp, color = colors.muted),
                )
                for (option in currentChoice.options) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (option.isCurrent) colors.ink else colors.listBackground)
                            .clickable(role = Role.Button) {
                                fingerMenuOpen = false
                                if (!option.isCurrent) onApply(option)
                            }
                            .padding(horizontal = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = option.fingerLabel,
                            style = TextStyle(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (option.isCurrent) colors.background else colors.ink,
                            ),
                        )
                    }
                }
                BasicText(
                    text = "点一下就改用这根手指；不换就保持默认。",
                    style = TextStyle(fontSize = 11.sp, color = colors.muted),
                )
            }
        }
        if (rightMenuOpen && selected != null && selected.rightFinger != null) {
            Spacer(Modifier.padding(top = 2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "这个音的右手手指",
                    style = TextStyle(fontSize = 11.sp, color = colors.muted),
                )
                for (letter in listOf("p", "i", "m", "a")) {
                    val chosen = letter == selected.rightFinger
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (chosen) colors.ink else colors.listBackground)
                            .clickable(role = Role.Button) {
                                rightMenuOpen = false
                                if (!chosen) onApplyRightFinger(letter)
                            }
                            .padding(horizontal = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = letter,
                            style = TextStyle(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (chosen) colors.background else colors.ink,
                            ),
                        )
                    }
                }
                BasicText(
                    text = "p 拇指 · i 食指 · m 中指 · a 无名指",
                    style = TextStyle(fontSize = 11.sp, color = colors.muted),
                )
            }
        }
    }
}

/** 底栏的当前提示：拖动预览 > 操作回执 > 怎么拖 > 先选一个音。 */
internal fun editBarStatus(
    hasSelection: Boolean,
    dragPreview: FingeringEditOptionView?,
    message: String?,
    messageIsError: Boolean,
    canDrag: Boolean,
    positionCount: Int,
): String = when {
    dragPreview != null -> "松手用 ${optionLabel(dragPreview)}"
    !hasSelection -> "点一下谱上的音符或六线谱数字"
    message != null -> message
    canDrag -> "按住谱上的音符或六线谱数字，上下拖换按法（可换 $positionCount 种位置）"
    else -> "这个音没有别的按法位置；选别的音再拖"
}

@Composable
private fun BarAction(
    text: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFingeringEditColors.current
    val background = when {
        !enabled -> colors.divider.copy(alpha = 0.55f)
        primary -> colors.ink
        else -> colors.listBackground
    }
    val foreground = when {
        !enabled -> colors.muted.copy(alpha = 0.65f)
        primary -> colors.background
        else -> colors.ink
    }
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = foreground),
            maxLines = 1,
        )
    }
}
