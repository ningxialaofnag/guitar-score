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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 导入 MusicXML 失败的提示卡。不是顶栏下面一行会被忽视的红字：
 * 有稳定的标题、原因和下一步，并给了「重新选择」这条真正的修复路径。
 * 读屏会把整个面板当作对话框读出标题，标题本身按标题语义朗读。
 */
@Composable
internal fun LibraryImportErrorDialog(
    failure: LibraryImportFailure,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics {
                    paneTitle = failure.title
                    liveRegion = LiveRegionMode.Assertive
                }
                .padding(horizontal = 24.dp, vertical = 22.dp),
        ) {
            BasicText(
                text = failure.title,
                modifier = Modifier.semantics { heading() },
                style = TextStyle(
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = INK,
                ),
            )
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = failure.message,
                style = TextStyle(fontSize = 15.sp, color = INK, lineHeight = 22.sp),
            )
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = "这次没有把任何乐谱写进曲库。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(CHIP_BG)
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "关闭",
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = INK,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(ACCENT)
                        .clickable(role = Role.Button, onClick = onRetry)
                        .padding(horizontal = 12.dp, vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "重新选择",
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ON_ACCENT,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
        }
    }
}
