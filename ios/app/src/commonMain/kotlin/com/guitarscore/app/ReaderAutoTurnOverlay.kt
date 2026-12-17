package com.guitarscore.app

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * R31：读谱页「工具 → 自动翻页」的选择浮层。
 *
 * 从「工具」进来后先关工具、再显示这一层，避免两个模态互相压住；
 * 选择会保留在本首的这次阅读里，但浮层本身显示期间计时暂停，点「完成」才开始。
 */
@Composable
internal fun ReaderAutoTurnOverlay(
    selectedSeconds: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "自动翻页",
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = "完成",
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ACCENT)
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = TextStyle(fontSize = 14.sp, color = ON_ACCENT),
                )
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "读谱时按所选间隔翻到下一页。播放、批注、编辑、校准或打开面板时暂停计时，回到读谱后从头计。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "到这首最后一页自动停止；不会自动打开曲目单里的下一首。",
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
            Spacer(Modifier.height(18.dp))

            BasicText(
                text = "每隔多久翻到下一页",
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoTurnOptionChip(
                    label = "关",
                    selected = selectedSeconds == null,
                    onClick = { onSelect(null) },
                )
                for (seconds in READER_AUTO_TURN_OPTIONS) {
                    AutoTurnOptionChip(
                        label = readerAutoTurnLabel(seconds),
                        selected = selectedSeconds == seconds,
                        onClick = { onSelect(seconds) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            BasicText(
                text = if (selectedSeconds == null) {
                    "当前不会自动翻页。"
                } else {
                    "已选：每 $selectedSeconds 秒翻到下一页。关闭本面板后开始计时。"
                },
                style = TextStyle(fontSize = 12.sp, color = MUTED),
            )
        }
    }
}

@Composable
private fun AutoTurnOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) ACCENT else CONTROL_BG)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) ON_ACCENT else INK,
        ),
        maxLines = 1,
    )
}
