package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * R21：改曲库里显示的名称。
 *
 * 导入的 MusicXML 标题常是空、文件名或「识别乐谱」，识别保存后也没有命名入口。
 * 这个对话框只改显示元数据，不动 MusicXML 与谱面；两个输入框先放当前曲库值，
 * 用户可以直接改。已经改过的谱有「恢复原信息」一键清除覆盖。
 */
@Composable
internal fun LibraryScoreInfoDialog(
    entry: LibraryEntry,
    hasOverride: Boolean,
    onCancel: () -> Unit,
    onSave: (title: String, composer: String) -> Unit,
    onReset: () -> Unit,
) {
    var title by remember(entry.id) { mutableStateOf(entry.title) }
    var composer by remember(entry.id) { mutableStateOf(entry.composer) }
    var triedSave by remember(entry.id) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val titleMissing = title.isBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(540.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 26.dp, vertical = 24.dp),
        ) {
            BasicText(
                text = "乐谱信息",
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "曲名和作曲家只改变曲库里的显示，不会改动谱面。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(20.dp))

            MetadataTextField(
                label = "曲名",
                value = title,
                placeholder = "请输入曲名",
                enabled = true,
                isError = triedSave && titleMissing,
                imeAction = ImeAction.Next,
                onValueChange = {
                    if (it.length <= MAX_SCORE_METADATA_FIELD_LENGTH) title = it
                },
            )
            if (triedSave && titleMissing) {
                Spacer(Modifier.height(5.dp))
                BasicText(
                    text = "请填写曲名",
                    style = TextStyle(fontSize = 12.sp, color = ERROR),
                )
            }
            Spacer(Modifier.height(14.dp))
            MetadataTextField(
                label = "作曲家",
                value = composer,
                placeholder = "可以留空",
                enabled = true,
                isError = false,
                imeAction = ImeAction.Done,
                onDone = { focus.clearFocus() },
                onValueChange = {
                    if (it.length <= MAX_SCORE_METADATA_FIELD_LENGTH) composer = it
                },
            )
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasOverride) {
                    MetadataDialogButton(
                        label = "恢复原信息",
                        primary = false,
                        isTextButton = true,
                        onClick = onReset,
                    )
                }
                Spacer(Modifier.weight(1f))
                MetadataDialogButton(
                    label = "取消",
                    primary = false,
                    onClick = onCancel,
                )
                Spacer(Modifier.width(8.dp))
                MetadataDialogButton(
                    label = "保存",
                    primary = true,
                    onClick = {
                        triedSave = true
                        if (!titleMissing) {
                            focus.clearFocus()
                            onSave(cleanScoreMetadataText(title), cleanScoreMetadataText(composer))
                        }
                    },
                )
            }
        }
    }
}

/**
 * R29：原谱改名。和用户指法谱的「乐谱信息」不同，原谱只有名称（PDF/图片没有
 * 可改的作曲家字段）；保存时保留扩展名，改的是原文件名显示，不改内容。
 */
@Composable
internal fun LibraryOriginalNameDialog(
    entry: OriginalEntry,
    onCancel: () -> Unit,
    onSave: (title: String) -> Unit,
) {
    var title by remember(entry.id, entry.name) { mutableStateOf(originalCardTitle(entry)) }
    var triedSave by remember(entry.id, entry.name) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val titleMissing = title.isBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(540.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(CARD)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 26.dp, vertical = 24.dp),
        ) {
            BasicText(
                text = "原谱信息",
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = INK),
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "名称只用于曲库、曲目单和导出文件名，不会改动原谱内容。",
                style = TextStyle(fontSize = 13.sp, color = MUTED),
            )
            Spacer(Modifier.height(20.dp))
            MetadataTextField(
                label = "曲名",
                value = title,
                placeholder = "请输入原谱名称",
                enabled = true,
                isError = triedSave && titleMissing,
                imeAction = ImeAction.Done,
                onDone = { focus.clearFocus() },
                onValueChange = {
                    if (it.length <= MAX_SCORE_METADATA_FIELD_LENGTH) title = it
                },
            )
            if (triedSave && titleMissing) {
                Spacer(Modifier.height(5.dp))
                BasicText(
                    text = "请填写曲名",
                    style = TextStyle(fontSize = 12.sp, color = ERROR),
                )
            }
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                MetadataDialogButton(
                    label = "取消",
                    primary = false,
                    onClick = onCancel,
                )
                Spacer(Modifier.width(8.dp))
                MetadataDialogButton(
                    label = "保存",
                    primary = true,
                    onClick = {
                        triedSave = true
                        if (!titleMissing) {
                            focus.clearFocus()
                            onSave(cleanScoreMetadataText(title))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun MetadataTextField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    isError: Boolean,
    imeAction: ImeAction,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit = {},
) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier = Modifier.fillMaxWidth()) {
        BasicText(
            text = label,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(CONTROL_BG)
                .border(1.dp, if (isError) ERROR else DIVIDER, shape)
                .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                if (value.isEmpty()) {
                    BasicText(
                        text = placeholder,
                        style = TextStyle(fontSize = 17.sp, color = MUTED),
                    )
                }
                BasicTextField(
                    value = value,
                    enabled = enabled,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 17.sp, color = INK),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(ACCENT),
                    keyboardOptions = KeyboardOptions(imeAction = imeAction),
                    keyboardActions = KeyboardActions(onDone = { onDone() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "${label}输入" },
                )
            }
            if (value.isNotEmpty()) {
                AppIconButton(
                    icon = AppIcon.CLEAR,
                    description = "清除$label",
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(38.dp),
                    tint = MUTED,
                    iconSize = 18.dp,
                )
            }
        }
    }
}

@Composable
private fun MetadataDialogButton(
    label: String,
    primary: Boolean,
    isTextButton: Boolean = false,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    primary -> ACCENT
                    isTextButton -> Color.Transparent
                    else -> CONTROL_BG
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        style = TextStyle(
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                primary -> ON_ACCENT
                isTextButton -> MUTED
                else -> INK
            },
        ),
        maxLines = 1,
    )
}
