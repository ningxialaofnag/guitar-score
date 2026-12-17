package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 节拍器运行中的绿色（原本各页面各写一份字面量）；随明暗主题调整文字对比度。 */
internal val TOOL_GREEN: Color @Composable @ReadOnlyComposable get() = AppColors.success
internal val TOOL_AMBER: Color @Composable @ReadOnlyComposable get() = AppColors.toolAmber

/**
 * 曲库/看谱工具栏上的调音器按钮：音叉图标，不用文字占位。
 * 点击只负责打开浮层；调音器会在浮层里自动开始收音。
 */
@Composable
internal fun TunerIconButton(onClick: () -> Unit, highlighted: Boolean = false) {
    AppIconButton(
        icon = AppIcon.TUNER,
        description = "调音器",
        onClick = onClick,
        tint = if (highlighted) ACCENT else INK,
    )
}

/**
 * 节拍器按钮：停止时是普通图标；开始走拍后按钮变绿，面板收起，
 * 图标仍留在工具栏上表示"正在响"并可以再点开改速/停止。
 */
@Composable
internal fun MetronomeIconButton(running: Boolean, onClick: () -> Unit) {
    AppIconButton(
        icon = AppIcon.METRONOME,
        description = if (running) "节拍器，正在响" else "节拍器",
        onClick = onClick,
        tint = if (running) TOOL_GREEN else INK,
    )
}

/**
 * 调音器/节拍器共用的浮层：半透明遮罩 + 居中卡片。卡片吃掉点击，只有点遮罩才关闭；
 * 这样工具浮层盖在看谱/演奏/曲库上面，不会另占一整页。
 */
@Composable
internal fun ToolPanelScrim(
    onDismiss: () -> Unit,
    cardWidth: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = cardWidth)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CARD)
                // 空点击：把点卡片的动作拦下来，不落到遮罩上关闭面板；子按钮照常响应。
                .clickable(enabled = true, onClick = {})
                .padding(horizontal = 24.dp, vertical = 22.dp),
            content = content,
        )
    }
}

/** 浮层右上角的关闭按钮：与其他工具栏共用同一套 X 图标与 44 pt 触达面积。 */
@Composable
internal fun PanelCloseButton(onClick: () -> Unit) {
    AppIconButton(
        icon = AppIcon.CLEAR,
        description = "关闭",
        onClick = onClick,
        tint = MUTED,
        background = DISABLED_BG,
        iconSize = 18.dp,
    )
}
