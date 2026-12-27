@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L4/L7 排版：五线谱与六线谱共用一套横向坐标。
 *
 * 线程：后台线程；UI 线程只收结果。
 * 可取消：50 ms 内响应；由 [LayoutOptions.cancellation] 传入。
 * 幂等：同 Score + 同 FingeringResult + 同 Viewport + 同 mode + 同规则版本
 *       → 逐字段相等（浮点按精确位比较；排版不得引入随机）。
 * 平台：零平台依赖；字体度量由平台侧以纯数据注入（字形宽度表），
 *       排版本身不调用平台文本 API。
 * 硬预算：缩放重排 ≤200 ms（N-06）；超时抛 [BudgetExceededException]。
 *
 * **隐性条款 H5（eventX 唯一来源）**：横向坐标只能由本接口产出。
 * 渲染、光标、错误高亮、批注锚点全部读 [LayoutResult.eventX] 或
 * [SystemLayout.event_x]；任何模块按时间比例自行计算横向位置都算缺陷（F-04）。
 * 五线谱与六线谱对同一线性事件必须取同一个 `event_x`，差 <0.5 px。
 */
interface LayoutEngine {

    /**
     * 构建排版结果。
     *
     * 前置：`score.score_revision == fingering.timeline_revision`（过期输入应拒绝，
     *       抛 [ContractPreconditionException]）；`vp.width_px/vp.height_px > 0`。
     * **排版按记谱顺序，不按演奏顺序（这是硬约束）。**
     * 一份带反复记号的乐谱只印一遍：反复的段落靠反复记号表示，绝不把同一段
     * 音乐印两遍。`score` 是记谱结构的权威来源，排版层只遍历它一次。
     * [timeline] 的唯一用途是建立「线性序号 → 谱面位置」的映射，供光标跟随与
     * 错误高亮使用；它**不得**改变印出来的内容或列数。
     * 后置：
     * - 每个小节在谱面上恰好出现一次；`measure_span` 按记谱顺序推进，
     *   在单个 system 内是合法连续区间 `from <= to`，相邻 system 不前移；
     * - `event_x` 的列由记谱结构决定；**同一 `note_id` 的多遍共享同一个 x**
     *   （`eventX(linearIndex)` 对多遍返回相同值），这是「只印一遍」的直接推论；
     * - `linear_index_span` 记录该 system 覆盖的线性序号区间，**允许因反复而
     *   出现非连续**（一个 system 可能同时容纳第 1 遍的 m3 与第 2 遍的 m4）；
     * - **线性序号一律取 [timeline] 的 `events[i].linear_index`，排版层不得自行按
     *   (measure_index, onset) 编号**——有反复时两者不同，自行编号会让光标与
     *   高亮错位（T-0207 实测踩到过）。`timeline.score_revision` 与
     *   `score.score_revision` 不一致时必须拒绝，不得静默排版；
     * - `event_x` 在同一 system 内严格升序（同一时刻的和弦音共享同一个 x，
     *   因此允许相等）；不同 system 之间不比较大小；
     * - 五线谱/六线谱共用同一 `event_x`，渲染层不得有第二套；
     * - `built_from` 记录引擎/字体/规则版本，便于复现；
     * - 返回值是派生物，不是权威数据；不得写回 Score 或数据库。
     * mode：
     * - PAGE：整页；
     * - SPREAD：双页，按 [Viewport.orientation] 排；
     * - PERFORMANCE：按行裁切，仍必须能按 system 取子集，子集内相对坐标不变。
     * 失败：超时/取消见上；`fingering` 缺音时用空指法继续排版（谱面先出来），
     *       不得因指法未就绪而拒绝出谱。
     */
    fun build(
        score: Score,
        timeline: LinearTimeline,
        fingering: FingeringResult,
        vp: Viewport,
        mode: LayoutMode,
        opts: LayoutOptions = LayoutOptions(),
    ): LayoutResult
}

/**
 * 排版结果。接口而非纯数据，因为需要按 system 取子集、按线性序号取 x、标记失效。
 *
 * 生命周期：`invalidate` 只置失效标记，不重建；调用方必须在下一次绘制前重建。
 * 失效后旧坐标仍可读（用于当前帧收尾），但不得用于新帧。
 */
interface LayoutResult {

    /** 数据模型版本。 */
    val version: String

    val layout_id: String

    /** 对应 [Score.score_revision]；不一致即过期。 */
    val score_revision: Long

    val viewport: Viewport

    val mode: LayoutMode

    val pages: List<PageLayout>

    val built_from: BuiltFrom

    /** 已发生的失效原因集合；空集表示有效。重复 invalidate 同一原因幂等。 */
    val invalidation_reasons: Set<InvalidateReason>

    /** 线性事件总数；`eventX` 的合法下标是 `0 until event_count`。 */
    val event_count: Int

    val system_count: Int

    val is_valid: Boolean
        get() = invalidation_reasons.isEmpty()

    /**
     * 按 system 下标取子集。
     *
     * 前置：`index in 0 until system_count`。
     * 越界：抛 [IndexOutOfBoundsException]。
     * 后置：返回的 [SystemLayout] 内相对坐标与整页结果一致；演奏模式直接放大绘制。
     */
    fun system(index: Int): SystemLayout

    /**
     * 取某个线性事件的横向坐标（逻辑像素，页面左边缘为 0）。
     *
     * 这是全系统唯一的横向坐标入口（F-04）。同一事件在五线谱与六线谱上返回值相同。
     * 前置：`linearIndex in 0 until event_count`；越界抛 [IndexOutOfBoundsException]。
     * 后置：返回该线性事件**对应的谱面位置**的 x；同一 `note_id` 的多遍返回同一个值。
     * 无反复谱面上等于 `SystemLayout.event_x[linearIndex - span.from]`。
     * 失效：`is_valid == false` 时仍返回旧值，但调用方必须先重建再用于新帧。
     */
    fun eventX(linearIndex: LinearIndex): Px

    /**
     * 标记失效。
     *
     * 原因：edit（乐谱修改）、viewport（尺寸/朝向）、zoom（缩放跨断点）、rules（规则版本）。
     * 幂等：同一原因重复调用不改变状态；不同原因累加。
     * 本方法只置标记，不触发重建、不抛异常、不访问平台。
     */
    fun invalidate(reason: InvalidateReason)
}
