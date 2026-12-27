package com.guitarscore.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 产品化 R10：全应用共用的一套线图标。
 *
 * 旧实现每个工具各自按自己的画布尺寸画（16 / 18 / 21 / 22 / 23 dp），线宽从
 * 1.6 到 2.2 dp，齿轮、排序、音叉的视觉重量差得很明显。这里统一为：
 * - **24 单位画布**，实际显示 24 dp（搜索框内 18 dp，仍用同一绝对线宽）；
 * - 线宽 **1.9 dp**、圆头圆角；填充只用于播放三角、暂停条、更多圆点与列表圆点；
 * - 图标按钮 **44 pt**（搜索框清除 32 pt 的外扩触达），不再出现 40/44 混用。
 *
 * 所有图标都是自绘，不引第三方图标库；上色仍走 AppTheme 的语义色。
 */
internal enum class AppIcon {
    TUNER,
    METRONOME,
    SETTINGS,
    SORT,
    GRID,
    LIST,
    SETLISTS,
    SEARCH,
    CLEAR,
    BACK,
    PEN,
    BOOKMARK,
    MORE,
    PLUS,
    PLAY,
    PAUSE,
}

@Composable
internal fun AppIconView(
    icon: AppIcon,
    tint: Color,
    modifier: Modifier = Modifier.size(24.dp),
) {
    Canvas(modifier) { drawAppIcon(icon, tint) }
}

/** 一个 44 pt 的图标按钮：统一触达面积、圆角底、点击语义与可读名称。 */
@Composable
internal fun AppIconButton(
    icon: AppIcon,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(44.dp),
    tint: Color = INK,
    background: Color = Color.Transparent,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AppIconView(icon, if (enabled) tint else DISABLED_FG, Modifier.size(iconSize))
    }
}

/** 24×24 网格上的统一线图标。draw lambda 只拿捕获好的纯色，不读组合 getter。 */
internal fun DrawScope.drawAppIcon(icon: AppIcon, color: Color) {
    val unit = size.minDimension / 24f
    fun p(x: Float, y: Float) = Offset(x * unit, y * unit)
    val stroke = 1.9.dp.toPx()
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, p(x1, y1), p(x2, y2), strokeWidth = stroke, cap = StrokeCap.Round)
    fun outline(path: Path) = drawPath(
        path = path,
        color = color,
        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    fun path(block: Path.() -> Unit) = Path().apply(block).let(::outline)

    when (icon) {
        AppIcon.TUNER -> {
            line(7.5f, 3.8f, 7.5f, 10.5f)
            line(16.5f, 3.8f, 16.5f, 10.5f)
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = p(7.5f, 6.0f),
                size = Size(9f * unit, 9f * unit),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            line(12f, 15f, 12f, 20.2f)
        }

        AppIcon.METRONOME -> {
            path {
                moveTo(9.4f * unit, 3.8f * unit)
                lineTo(14.6f * unit, 3.8f * unit)
                lineTo(19.2f * unit, 20.2f * unit)
                lineTo(4.8f * unit, 20.2f * unit)
                close()
            }
            line(9.7f, 18.7f, 15.4f, 5.8f)
            drawCircle(color, radius = 1.8f * unit, center = p(12.5f, 12.1f))
        }

        AppIcon.SETTINGS -> {
            // 三根滑杆：同样是 1.9 dp 圆头线，比细齿轮在 24 dp 下更清楚，也不会读成「亮度」。
            val rows = listOf(6.5f to 8.5f, 12f to 15.5f, 17.5f to 10.8f)
            for ((y, knobX) in rows) {
                line(4f, y, knobX - 2.6f, y)
                line(knobX + 2.6f, y, 20f, y)
                drawCircle(
                    color = color,
                    radius = 2.0f * unit,
                    center = p(knobX, y),
                    style = Stroke(width = stroke),
                )
            }
        }

        AppIcon.SORT -> {
            line(7.5f, 5f, 7.5f, 19.5f)
            path {
                moveTo(4.0f * unit, 8.5f * unit)
                lineTo(7.5f * unit, 5.0f * unit)
                lineTo(11.0f * unit, 8.5f * unit)
            }
            line(16.5f, 4.5f, 16.5f, 19f)
            path {
                moveTo(13.0f * unit, 15.5f * unit)
                lineTo(16.5f * unit, 19.0f * unit)
                lineTo(20.0f * unit, 15.5f * unit)
            }
        }

        AppIcon.GRID -> {
            val radius = CornerRadius(1.4f * unit)
            for (row in 0..1) for (col in 0..1) {
                drawRoundRect(
                    color = color,
                    topLeft = p(4f + col * 9.4f, 4f + row * 9.4f),
                    size = Size(6.6f * unit, 6.6f * unit),
                    cornerRadius = radius,
                    style = Stroke(width = stroke),
                )
            }
        }

        AppIcon.LIST -> {
            for (y in listOf(6f, 12f, 18f)) {
                drawCircle(color, radius = 1.35f * unit, center = p(5f, y))
                line(9f, y, 20f, y)
            }
        }

        AppIcon.SETLISTS -> {
            // 曲目单：左侧三行是顺序，右侧一个音符，和「列表视图」的小圆点区分。
            line(3.8f, 6.4f, 13.6f, 6.4f)
            line(3.8f, 11.4f, 12.2f, 11.4f)
            line(3.8f, 16.4f, 10.8f, 16.4f)
            drawCircle(color, radius = 2.25f * unit, center = p(16.2f, 17.3f))
            line(18.4f, 17.1f, 18.4f, 5.4f)
            line(18.4f, 5.4f, 21.2f, 6.2f)
        }

        AppIcon.SEARCH -> {
            drawCircle(
                color = color,
                radius = 5.6f * unit,
                center = p(10.5f, 10.5f),
                style = Stroke(width = stroke),
            )
            line(14.6f, 14.6f, 20f, 20f)
        }

        AppIcon.CLEAR -> {
            line(6.7f, 6.7f, 17.3f, 17.3f)
            line(17.3f, 6.7f, 6.7f, 17.3f)
        }

        AppIcon.BACK -> path {
            moveTo(14.8f * unit, 4.8f * unit)
            lineTo(7.6f * unit, 12f * unit)
            lineTo(14.8f * unit, 19.2f * unit)
        }

        AppIcon.PEN -> {
            path {
                moveTo(4.6f * unit, 19.4f * unit)
                lineTo(6.4f * unit, 14.6f * unit)
                lineTo(16.1f * unit, 4.9f * unit)
                lineTo(19.1f * unit, 7.9f * unit)
                lineTo(9.4f * unit, 17.6f * unit)
                close()
            }
            line(6.4f, 14.6f, 9.4f, 17.6f)
        }

        AppIcon.BOOKMARK -> {
            // 一条下缘缺口朝下的书签带：看谱顶栏的「本页书签」与页码面板都认这一形。
            path {
                moveTo(7.0f * unit, 4.4f * unit)
                lineTo(17.0f * unit, 4.4f * unit)
                lineTo(17.0f * unit, 20.2f * unit)
                lineTo(12.0f * unit, 16.1f * unit)
                lineTo(7.0f * unit, 20.2f * unit)
                close()
            }
        }

        AppIcon.MORE -> {
            for (x in listOf(5.5f, 12f, 18.5f)) {
                drawCircle(color, radius = 1.7f * unit, center = p(x, 12f))
            }
        }

        AppIcon.PLUS -> {
            line(12f, 4.8f, 12f, 19.2f)
            line(4.8f, 12f, 19.2f, 12f)
        }

        AppIcon.PLAY -> {
            val triangle = Path().apply {
                moveTo(8.2f * unit, 4.8f * unit)
                lineTo(19.2f * unit, 12f * unit)
                lineTo(8.2f * unit, 19.2f * unit)
                close()
            }
            drawPath(triangle, color)
        }

        AppIcon.PAUSE -> {
            val radius = CornerRadius(0.9f * unit)
            drawRoundRect(color, p(6.9f, 5f), Size(3.5f * unit, 14f * unit), radius)
            drawRoundRect(color, p(13.6f, 5f), Size(3.5f * unit, 14f * unit), radius)
        }
    }
}
