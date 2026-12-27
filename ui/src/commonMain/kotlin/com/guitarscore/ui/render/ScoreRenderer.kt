package com.guitarscore.ui.render

import com.guitarscore.contract.PageLayout
import com.guitarscore.contract.Renderer
import com.guitarscore.contract.SystemLayout
import com.guitarscore.contract.Transform

/**
 * 契约 [Renderer] 的实现：把 `SystemLayout` 画到当前绑定的 [RenderTarget] 上。
 *
 * ## 与契约的对应关系
 *
 * | 契约条款 | 这里的落地 |
 * |---|---|
 * | `draw(sys, xform)` 只读 `sys` | `SystemPainter` 只做「读字形 → 发图元」，不写回、不缓存可变引用 |
 * | 不得重算横向坐标（H5/F-04） | 横向位置只来自 `glyph.x/width`（由 `event_x` 派生）；本模块连 `:core:semantic` 都依赖不到 |
 * | `currentTransform()` 回传变换 | 每次 `draw` 记住 `xform`；没画过返回单位变换 |
 * | 同输入同帧 → 同像素 | 绘制无随机、无时间依赖；字体缓存只影响速度 |
 * | 单行 ≤4 ms、不分配大对象 | 每帧零分配（`RenderStats` 的 map 只在诊断需要时由调用方读，绘制路径复用局部变量） |
 *
 * ## 为什么 `draw` 需要一个「已绑定的后端」
 *
 * 契约签名里没有画布参数（平台无关），所以由宿主在每一帧用 [withTarget] 绑定后端：
 *
 * ```kotlin
 * renderer.withTarget(myTarget) {
 *     page.systems.forEach { renderer.draw(it, xform) }
 * }
 * ```
 *
 * 这是唯一允许的状态：**后端只在一个帧的作用域内存在**，不跨帧持有绘制状态，
 * 也就不会出现「上一帧的画布被下一帧写」这类悬垂问题。
 */
class ScoreRenderer(
    val rules: RenderRules = RenderRules.PRINT,
    val font: MusicFont = FallbackMusicFont,
) : Renderer {

    private val painter = SystemPainter(rules, font)

    private var target: RenderTarget? = null
    private var transform: Transform = UNIT

    /** 最近一次 [draw] 的落笔统计；只用于诊断/报告，不参与绘制。 */
    var last_stats: RenderStats = RenderStats.EMPTY
        private set

    /**
     * 绑定绘制后端并执行 [block]。
     *
     * @throws IllegalStateException 在 [draw] 之外调用 [draw] 会立刻失败——悄悄什么也不画
     *   会让「谱面空白」变成一个查不出来的 bug。
     */
    fun <R> withTarget(target: RenderTarget, block: () -> R): R {
        val previous = this.target
        this.target = target
        return try {
            block()
        } finally {
            this.target = previous
        }
    }

    /** 画一整页：按页内顺序逐 system 调用 [draw]，每行都走同一套契约路径。 */
    fun drawPage(page: PageLayout, xform: Transform) {
        for (system in page.systems) draw(system, xform)
    }

    override fun draw(sys: SystemLayout, xform: Transform) {
        val bound = target
            ?: throw IllegalStateException(
                "ScoreRenderer.draw 必须在 withTarget(target) { } 作用域内调用：" +
                    "draw 的契约签名里没有画布参数，后端由宿主每帧绑定。",
            )
        transform = xform
        last_stats = painter.paint(sys, xform, bound)
    }

    override fun currentTransform(): Transform = transform

    companion object {
        /** 契约要求：没画过时 `currentTransform()` 返回单位变换。 */
        val UNIT: Transform = Transform(scale_x = 1.0, scale_y = 1.0, translate_x = 0.0, translate_y = 0.0)
    }
}
