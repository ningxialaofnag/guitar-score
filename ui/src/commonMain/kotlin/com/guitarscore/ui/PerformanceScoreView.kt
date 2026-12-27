package com.guitarscore.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import com.guitarscore.ui.performance.PerformanceRunState
import com.guitarscore.ui.performance.PerformanceSession
import com.guitarscore.ui.performance.PerformanceViewPainter
import com.guitarscore.ui.performance.PerformanceViewRules
import com.guitarscore.ui.render.ComposeRenderTarget
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.rememberMusicFont
import com.guitarscore.ui.render.MusicFont

/**
 * 演奏模式看谱视图：只画当前行与上下各 N 行，当前行垂直居中并高亮，上下行淡出，
 * 行切换做平滑滚动。
 *
 * 用法（宿主负责排版、时间源与生命周期）：
 *
 * ```kotlin
 * val layout = ScoreLayoutEngine(LayoutRules.PERFORMANCE).build(
 *     score, timeline, fingering, viewport, LayoutMode.PERFORMANCE,
 * )
 * val session = PerformanceSession.from(layout, ScoreTempoRowTiming(score))
 * PerformanceScoreView(layout = layout, session = session, modifier = Modifier.fillMaxSize())
 * ```
 *
 * 契约边界：
 * - **不改横向坐标**：每个 system 原样交给 `ScoreRenderer`，只通过 `Transform.translate_y`
 *   把行移到槽位；`Glyph.x` / `event_x` 一个都不动（F-04）。
 * - 不重新排版、不重新分页：可见行来自 `layout.system(i)`，越界由视图层夹住。
 * - 自动推进只在**本组件处于组合中**时运行（`LaunchedEffect`）；界面被销毁后不会
 *   继续占用帧时钟。宿主也可在后台 `session.onFrame()`（例如踏板驱动）。
 *
 * 交互：
 * - 点击 = 脚踩踏板的同一条路径：前进一行并暂停自动（[PerformanceSession.onPedalPress]）；
 * - 暂停/继续按钮调用 `session.togglePause()`（不在本组件内画按钮，避免替宿主决定 UI）；
 * - 自动推进被关掉时，`session.run_state == PAUSED`，本组件停止帧循环。
 *
 * 动画：行切换时长由 [PerformanceViewRules.scroll_duration_millis] 控制（默认 400 ms），
 * 用 Compose `Animatable` + `tween`；中间帧两行同时可见并交叉淡出（见
 * `PerformanceViewport.fadeAlpha`），不是瞬移。
 *
 * @param layout 必须用 `LayoutRules.PERFORMANCE` + `LayoutMode.PERFORMANCE` 构建；
 *   本组件不检查（排版结果是只读契约），线距是否 2.88 mm 由
 *   [com.guitarscore.ui.performance.PerformanceViewport.staffSpaceMm] 验证。
 * @param session 当前行/暂停/自动推进状态机；行数应与 `layout.system_count` 一致，
 *   不一致时视图按 `layout` 夹住，不崩。
 * @param modifier 外部布局修饰符（尺寸由宿主给）。
 * @param rules 展示层规则（可见行数、淡出、高亮、动画时长）。
 * @param renderRules 绘制规则（线粗、字体尺度、颜色）；浅色默认印刷白纸黑墨，深色传 [RenderRules.DARK]。
 * @param background 视图背景色；默认取 `renderRules.paper`，淡出层的纸色必须与它一致。
 * @param font 可注入字体（测试/离屏）；null 时加载随包 Bravura。
 * @param rowSystemIndices 可选：第 i 个演奏行次应显示的印刷 system 下标（带反复时
 *   会出现重复，例如 0、1、0、1）。省略时与旧行为一致，第 i 行就是 system i。
 */
@Composable
fun PerformanceScoreView(
    layout: LayoutResult,
    session: PerformanceSession,
    modifier: Modifier = Modifier,
    rules: PerformanceViewRules = PerformanceViewRules.DEFAULT,
    renderRules: RenderRules = RenderRules.PRINT,
    background: Color = Color(renderRules.paper),
    font: MusicFont? = null,
    rowSystemIndices: List<Int>? = null,
) {
    // 无条件调用，避免「font 由 null 变非 null」时组合槽位数量变化（Compose 的规则）。
    val bundledFont = rememberMusicFont()
    val musicFont = font ?: bundledFont
    val painter = remember(rules, renderRules, musicFont) {
        PerformanceViewPainter(rules, renderRules, musicFont)
    }
    // 初始值取会话当前行：从中间一行打开时不应该先画第 0 行再滚过去。
    val scroll = remember(session) { Animatable(session.current_row.toFloat()) }
    val currentRow = session.current_row
    val runState = session.run_state

    // 自动推进的帧循环：只在 PLAYING 时占用帧时钟；暂停/结束立即停。
    LaunchedEffect(session, runState) {
        if (runState == PerformanceRunState.PLAYING) {
            while (true) {
                withFrameMillis { session.onFrame() }
            }
        }
    }

    // 行切换动画：currentRow 变一次，就从当前动画值滚到新行（中途再变会从当前值继续）。
    LaunchedEffect(session, currentRow) {
        val target = currentRow.toFloat()
        if (scroll.value == target) return@LaunchedEffect
        if (rules.scroll_duration_millis > 0) {
            scroll.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = rules.scroll_duration_millis,
                    easing = FastOutSlowInEasing,
                ),
            )
        } else {
            scroll.snapTo(target)
        }
    }

    val tapModifier = if (rules.tap_to_advance) {
        Modifier.pointerInput(session) {
            detectTapGestures { session.onPedalPress() }
        }
    } else {
        Modifier
    }

    Canvas(modifier.background(background).clipToBounds().then(tapModifier)) {
        val vp = layout.viewport
        if (vp.width_px <= 0.0) return@Canvas
        val fit = size.width / vp.width_px
        val logicalHeight = if (fit > 0.0) size.height / fit else vp.height_px
        val xform = Transform(scale_x = fit, scale_y = fit, translate_x = 0.0, translate_y = 0.0)
        val target = ComposeRenderTarget(this, musicFont)
        painter.paint(
            layout,
            scroll.value,
            target,
            xform,
            logicalHeight,
            rowSystemIndices,
        )
    }
}
