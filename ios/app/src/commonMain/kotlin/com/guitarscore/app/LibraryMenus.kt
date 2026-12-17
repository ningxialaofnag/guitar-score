package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 整改 F-1：乐谱库长按菜单的命令。对 forScore 的取舍是只保留我们真有的动作：
 * 指法谱与原谱都能从曲库长按直接「加入曲目单…」，不用先绕到曲目单里
 * 再从整座曲库挑一遍。用户指法谱另有信息 / 导出 / 删除，原谱另有识别 / 导出 / 删除。
 * 单独的纯函数便于单测，界面只按命令顺序出按钮。
 */
internal enum class LibraryMenuCommand(val label: String) {
    OPEN("打开"),
    ADD_TO_SETLIST("加入曲目单…"),
    EDIT_INFO("乐谱信息…"),
    ORIGINAL_EDIT_INFO("原谱信息…"),
    RECOGNIZE("识别"),
    EXPORT("导出"),
    DELETE("删除"),
}

internal fun scoreMenuCommands(entry: LibraryEntry): List<LibraryMenuCommand> =
    if (entry.source == LibrarySource.USER) {
        listOf(
            LibraryMenuCommand.OPEN,
            LibraryMenuCommand.ADD_TO_SETLIST,
            LibraryMenuCommand.EDIT_INFO,
            LibraryMenuCommand.EXPORT,
            LibraryMenuCommand.DELETE,
        )
    } else {
        listOf(LibraryMenuCommand.OPEN, LibraryMenuCommand.ADD_TO_SETLIST)
    }

internal fun originalMenuCommands(): List<LibraryMenuCommand> = listOf(
    LibraryMenuCommand.OPEN,
    LibraryMenuCommand.ADD_TO_SETLIST,
    LibraryMenuCommand.ORIGINAL_EDIT_INFO,
    LibraryMenuCommand.RECOGNIZE,
    LibraryMenuCommand.EXPORT,
    LibraryMenuCommand.DELETE,
)

/** 长按/更多面板里的一行；destructive 只影响文字颜色，不代替删除确认。 */
internal data class LibraryMenuItem(
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 库页上的模态面板：长按菜单与「更多」共用。点面板外取消。
 * 没有用平台菜单，避免 iOS/Android 两套原生菜单的边距与字体不一致。
 */
@Composable
internal fun LibraryMenuOverlay(
    title: String,
    subtitle: String? = null,
    items: List<LibraryMenuItem>,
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
                .width(420.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            BasicText(
                text = title,
                style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 2,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = subtitle,
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                    maxLines = 3,
                )
            }
            Spacer(Modifier.height(12.dp))
            for (item in items) {
                BasicText(
                    text = item.label,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onDismiss()
                            item.onClick()
                        }
                        .padding(horizontal = 12.dp, vertical = 13.dp),
                    style = TextStyle(
                        fontSize = 16.sp,
                        color = if (item.destructive) ERROR else INK,
                    ),
                )
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "取消",
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                style = TextStyle(fontSize = 15.sp, color = MUTED),
            )
        }
    }
}

/** 删除前的二次确认；文案在调用点写清会删什么/保留什么。 */
@Composable
internal fun LibraryDeleteConfirmDialog(
    title: String,
    message: String,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    LibraryMenuOverlay(
        title = title,
        subtitle = message,
        items = listOf(
            LibraryMenuItem("删除", destructive = true, onClick = onDelete),
        ),
        onDismiss = onCancel,
    )
}
