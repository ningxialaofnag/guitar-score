package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 从曲库长按发起「加入曲目单…」时，要加入的那一份谱。 */
internal data class LibrarySetlistTarget(
    /** 曲目单成员键：指法谱是 score_id，原谱是 `original:<id>`。 */
    val memberId: String,
    val title: String,
)

/**
 * R27：从曲库长按任意指法谱或原谱，直接选一张曲目单加入，或在半路上新建一张。
 *
 * 这是曲目单详情页「添加曲谱」的反方向入口。列表里的每一行都直接「加入」并关闭，
 * 回到曲库给出短回执；已经在本单里的谱不会重复添加。曲目单名称仍走同一套校验。
 */
@Composable
internal fun LibraryAddToSetlistDialog(
    target: LibrarySetlistTarget,
    setlists: List<Setlist>,
    onSetlistsChange: (List<Setlist>) -> Unit,
    onNotice: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var namingNew by remember(target.memberId) { mutableStateOf(false) }

    if (namingNew) {
        SetlistNameDialog(
            title = "新建曲目单",
            note = "新建一张曲目单，并把《${target.title}》排在第一位。",
            initialName = "",
            confirmLabel = "创建并加入",
            setlists = setlists,
            editingId = null,
            onDismiss = { namingNew = false },
            onConfirm = { name ->
                val next = addMemberToNewSetlist(setlists, name, target.memberId)
                if (next.size > setlists.size) {
                    val created = next.last()
                    onSetlistsChange(next)
                    onNotice("已新建「${created.name}」并加入《${target.title}》")
                }
                onDismiss()
            },
        )
        return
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
                .padding(horizontal = 24.dp)
                .width(560.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "加入曲目单",
                    style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                SetlistTextButton(label = "关闭", primary = false, onClick = onDismiss)
            }
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "把《${target.title}》排进一张曲目单。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))

            if (setlists.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        text = "还没有曲目单",
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    )
                    Spacer(Modifier.height(5.dp))
                    BasicText(
                        text = "新建一张，把这首谱排进去。",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                    Spacer(Modifier.height(14.dp))
                    SetlistTextButton(
                        label = "新建曲目单",
                        primary = true,
                        onClick = { namingNew = true },
                    )
                }
            } else {
                BasicText(
                    text = "我的曲目单",
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (setlist in setlists) {
                        val already = target.memberId in setlist.scoreIds
                        val full = setlist.scoreIds.size >= MAX_SETLIST_SCORE_COUNT
                        SetlistChoiceRow(
                            name = setlist.name,
                            count = setlist.scoreIds.size,
                            already = already,
                            full = full,
                            onClick = {
                                onSetlistsChange(
                                    addScoreToSetlist(setlists, setlist.id, target.memberId),
                                )
                                onNotice("已加入「${setlist.name}」")
                                onDismiss()
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        text = "没有合适的？",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                        modifier = Modifier.weight(1f),
                    )
                    SetlistTextButton(
                        label = "新建曲目单",
                        primary = false,
                        onClick = { namingNew = true },
                    )
                }
            }
        }
    }
}

@Composable
private fun SetlistChoiceRow(
    name: String,
    count: Int,
    already: Boolean,
    full: Boolean,
    onClick: () -> Unit,
) {
    val enabled = !already && !full
    val actionDescription = when {
        already -> "$name，已加入"
        full -> "$name，已满"
        else -> "加入「$name」"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (already) CONTROL_BG else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = actionDescription }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = name,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "$count 首",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = if (already) "已加入" else if (full) "已满" else "加入",
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (already) ACCENT else if (full) MUTED else INK,
            ),
        )
    }
}
