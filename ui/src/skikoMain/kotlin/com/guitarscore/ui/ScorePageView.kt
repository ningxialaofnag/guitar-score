package com.guitarscore.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import com.guitarscore.ui.render.DrawScopeRenderTarget
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.ScoreRenderer
import com.guitarscore.ui.render.SkiaMusicFont

/**
 * 看谱视图：把一页 `PageLayout` 画出来。
 *
 * 用法（宿主只负责「放在哪、多宽」）：
 * ```kotlin
 * ScorePageView(layout = layout, modifier = Modifier.weight(1f))
 * ```
 *
 * 契约边界：
 * - 缩放/平移到画布的 `Transform` **由本组件给出**（视口层的职责），渲染层不得自行缩放；
 * - 不接收 `Score`、不接收时间轴——组件拿到的只有 `LayoutResult`（纯数据），
 *   所以界面层没有能力重算坐标（F-04 在类型上就被挡住了）；
 * - `pageIndex` 越界时画空白而不是崩溃（翻页与排版结果来自不同异步路径）。
 *
 * @param scale 逻辑像素 → 画布像素的缩放；null = 按宽度铺满（整页 1032 逻辑宽时 = 1.0）。
 */
@Composable
fun ScorePageView(
    layout: LayoutResult,
    modifier: Modifier = Modifier,
    pageIndex: Int = 0,
    rules: RenderRules = RenderRules.PRINT,
    scale: Double? = null,
    background: Color = Color.White,
) {
    val font = rememberSkiaMusicFont()
    val renderer = remember(rules, font) { ScoreRenderer(rules, font) }
    val page = layout.pages.getOrNull(pageIndex)

    Canvas(modifier.background(background)) {
        if (page == null) return@Canvas
        val vp = layout.viewport
        val fit = if (vp.width_px > 0.0) size.width / vp.width_px else 1.0
        val s = scale ?: fit
        val xform = Transform(scale_x = s, scale_y = s, translate_x = 0.0, translate_y = 0.0)
        val target = DrawScopeRenderTarget(this, font)
        renderer.withTarget(target) {
            for (system in page.systems) renderer.draw(system, xform)
        }
    }
}

/**
 * 进程内复用的音乐字体句柄。
 *
 * 字体（Bravura.otf，872 KB）只解析一次，`SkiaMusicFont` 内部再按 (face, em) 缓存
 * Skia `Font` 对象；重复组合不会重复加载。字体缺失时返回降级实例（不抛异常）。
 */
@Composable
fun rememberSkiaMusicFont(): SkiaMusicFont = remember { SkiaMusicFont.loadBundled() }
