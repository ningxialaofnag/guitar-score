package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 节拍器运行中的绿色（原本各页面各写一份字面量）；随明暗主题调整文字对比度。 */
internal val TOOL_GREEN: Color @Composable @ReadOnlyComposable get() = AppColors.success
internal val TOOL_AMBER: Color @Composable @ReadOnlyComposable get() = AppColors.toolAmber

/**
 * 曲库/看谱工具栏上的调音器按钮（T-0303 改版）：图标是音叉，不用文字占位。
 * 点击只负责打开浮层；调音器会在浮层里自动开始收音。
 */
@Composable
internal fun TunerIconButton(onClick: () -> Unit, highlighted: Boolean = false) {
    val tint = if (highlighted) ACCENT else INK
    ToolIconButton(
        background = Color.Transparent,
        tint = tint,
        onClick = onClick,
        description = "调音器",
    ) { drawTuningFork(tint) }
}

/**
 * 节拍器按钮：停止时是普通图标；开始走拍后按钮变绿（用户要求），面板收起，
 * 图标仍留在工具栏上表示"正在响"并可以再点开改速/停止。
 */
@Composable
internal fun MetronomeIconButton(running: Boolean, onClick: () -> Unit) {
    val tint = if (running) TOOL_GREEN else INK
    ToolIconButton(
        background = Color.Transparent,
        tint = tint,
        onClick = onClick,
        description = if (running) "节拍器，正在响" else "节拍器",
    ) { drawMetronome(tint) }
}

@Composable
private fun ToolIconButton(
    background: Color,
    tint: Color,
    onClick: () -> Unit,
    description: String,
    icon: DrawScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(23.dp)) { icon() }
    }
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

/** 右上角的关闭按钮（图标，不写长文字）。 */
@Composable
internal fun PanelCloseButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DISABLED_BG)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "关闭" },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.text.BasicText(
            text = "✕",
            style = androidx.compose.ui.text.TextStyle(
                fontSize = 15.sp,
                color = MUTED,
            ),
        )
    }
}

private fun DrawScope.drawTuningFork(color: Color) {
    val w = size.width
    val h = size.height
    val stroke = 2.1.dp.toPx()
    // 两根叉股 + 底部半圆 + 柄。
    drawLine(color, Offset(w * 0.31f, h * 0.10f), Offset(w * 0.31f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.69f, h * 0.10f), Offset(w * 0.69f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
    val radius = w * 0.19f
    drawArc(
        color = color,
        startAngle = 0f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.5f - radius, h * 0.50f - radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    drawLine(color, Offset(w * 0.5f, h * 0.50f + radius), Offset(w * 0.5f, h * 0.94f), strokeWidth = stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawMetronome(color: Color) {
    val w = size.width
    val h = size.height
    val stroke = 2.1.dp.toPx()
    // 梯形机身。
    val body = Path().apply {
        moveTo(w * 0.35f, h * 0.10f)
        lineTo(w * 0.65f, h * 0.10f)
        lineTo(w * 0.86f, h * 0.90f)
        lineTo(w * 0.14f, h * 0.90f)
        close()
    }
    drawPath(body, color, style = Stroke(width = stroke, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    // 摆杆与摆锤。
    drawLine(color, Offset(w * 0.43f, h * 0.84f), Offset(w * 0.72f, h * 0.20f), strokeWidth = stroke, cap = StrokeCap.Round)
    drawCircle(color, radius = w * 0.075f, center = Offset(w * 0.615f, h * 0.49f))
}
