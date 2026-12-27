@file:Suppress("unused")

package com.guitarscore.contract

object LayoutEngineConformanceTest {

    /** H5：五线谱与六线谱对同一事件使用同一个 event_x。 */
    fun five_line_and_tab_share_event_x_within_half_pixel() {
        TODO(
            """
            1. 分别取五线谱绘制路径与六线谱绘制路径；
            2. 对每个线性事件断言 |x5 - x6| < 0.5 px；
            3. 断言两边都等于 layout.eventX(linearIndex)，不是各自按时间比例算的。
            """.trimIndent()
        )
    }

    /** 按 system 取子集后相对坐标不变。 */
    fun system_subset_keeps_relative_x() {
        TODO(
            """
            1. 取 layout.system(k)；
            2. 对 span 内任意 a < b 断言：
               event_x[b] - event_x[a] == layout.eventX(b) - layout.eventX(a)（精确位或 <1e-9）；
            3. PERFORMANCE 模式放大后，相对坐标差仍不变（只允许统一缩放验证）。
            """.trimIndent()
        )
    }

    /** system 覆盖完整、无重叠。 */
    fun systems_cover_all_measures_and_events_exactly_once() {
        TODO(
            """
            1. 所有 system 的 measure_span 并集 == 0..score.measures.lastIndex，且两两不重叠；
            2. linear_index_span 并集 == 0 until event_count；
            3. 每个 system.event_x.size == span 长度；
            4. system_index 0 起连续。
            """.trimIndent()
        )
    }

    /** 失效标记：幂等、累加、不重建。 */
    fun invalidate_marks_reason_idempotently() {
        TODO(
            """
            1. 新建 layout.is_valid == true；
            2. invalidate(ZOOM)：is_valid == false，reasons == {zoom}；
            3. 再 invalidate(ZOOM)：reasons 仍 == {zoom}；
            4. invalidate(EDIT)：reasons == {zoom, edit}；
            5. invalidate 不触发 build（用计数桩断言 0 次），不抛异常。
            """.trimIndent()
        )
    }

    /** 幂等与过期输入拒绝。 */
    fun build_is_idempotent_and_rejects_stale_score_revision() {
        TODO(
            """
            1. 同 score/fingering/viewport/mode/rules 连续 build 两次，逐字段相等；
            2. fingering.timeline_revision != score.score_revision：抛 ContractPreconditionException；
            3. 指法未就绪（空 FingeringResult）：仍返回骨架 layout，不拒绝出谱。
            """.trimIndent()
        )
    }

    /** 边界与唯一来源。 */
    fun event_x_is_bounds_checked_and_unique_source() {
        TODO(
            """
            1. eventX(-1)/eventX(event_count) 抛 IndexOutOfBoundsException；
            2. system(-1)/system(system_count) 抛 IndexOutOfBoundsException；
            3. 返回的 SystemLayout.event_x 与 eventX 完全一致（逐项）；
            4. 渲染层假如按“时间比例”另算 x，本测试的假画布捕获值会与 event_x 不等 → 失败。
            """.trimIndent()
        )
    }
}
