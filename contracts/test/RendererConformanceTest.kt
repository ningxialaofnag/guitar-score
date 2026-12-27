@file:Suppress("unused")

package com.guitarscore.contract

object RendererConformanceTest {

    /** H5：渲染层不许自算横向坐标。 */
    fun draw_uses_system_event_x_verbatim() {
        TODO(
            """
            1. 用假 Renderer/假画布记录每次绘制符头的 x；
            2. 给一个 SystemLayout，其 event_x = [10, 30, 55]；
            3. 断言画布记录 == event_x，逐项完全相等（不是近似）；
            4. 把事件时值/序号故意改成与 event_x 不一致，重画：x 仍 == event_x。
            """.trimIndent()
        )
    }

    /** 五线谱/六线谱共用 x。 */
    fun five_line_and_tab_paths_draw_same_x() {
        TODO("同一 SystemLayout 走五线谱与六线谱两条绘制路径，记录同一事件 x，断言差 <0.5 px。")
    }

    /** Transform 回传与批注锚点。 */
    fun current_transform_is_returned_for_annotation_overlay() {
        TODO(
            """
            1. 未 draw 前 currentTransform() == Transform(1,1,0,0)；
            2. draw(sys, xform) 后 currentTransform() == xform；
            3. 用 event_x + y_baseline 经同一 xform 换算到设备坐标，
               与覆盖层按 currentTransform() 换算的结果偏差 <= 1 逻辑像素。
            """.trimIndent()
        )
    }

    /** 只读、不修改 SystemLayout。 */
    fun draw_does_not_mutate_system_layout() {
        TODO("draw 前后对 sys 做结构快照（含 event_x/glyphs/pages），断言逐字段不变。")
    }

    /** 不越界访问平台/布局/求解。 */
    fun renderer_has_no_layout_or_platform_dependency() {
        TODO(
            """
            静态检查（CI）：
            1. 渲染实现只 import 契约数据与平台绘图 API；
            2. 不 import core/layout、core/fingering、core/semantic；
            3. 源码中不出现“时间比例/总宽”式 x 计算（评审 + grep 规则）。
            """.trimIndent()
        )
    }
}
