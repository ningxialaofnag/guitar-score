@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L5 校准：把起音流增量对齐到线性时间轴，输出光标与逐音报告。
 *
 * 线程：`begin/feed/finish` 同一会话必须在同一逻辑线程（或由实现做串行化）；
 *       不得在 UI 主线程做对齐。采集线程只投递 [OnsetEvent]。
 * 平台：零平台依赖；不直接访问麦克风，PCM 采集在平台侧。
 * 幂等：同一 begin + 同一 feed 序列 → 同 CursorUpdate 序列与同 PracticeReport。
 * 预算：`feed` ≤8 ms/音，且与曲长无关（禁止每音重扫全曲）；
 *       `finish` ≤2 s；超时抛 [BudgetExceededException]。
 *
 * 隐性条款：**增量对齐，不是录完再分析**；**禁止跨小节跳跃**；
 * **置信度 <0.6 不计入正确率**（F-10）。错误分三档：确定/疑似/无法判定。
 */
interface Calibrator {

    /**
     * 开始一次校准会话。
     *
     * 前置：`timeline.events` 已按 linear_index 连续；`opts.thresholds` 满足
     *       `confirmed > suspect`；上一会话已 finish 或丢弃。
     * 后置：
     * - 内部游标初始化到 0（或首个发声事件）；
     * - 不修改 timeline；
     * - 不启动平台音频设备（平台侧负责）。
     * 失败：前置不满足抛 [ContractPreconditionException]；不得静默复用旧会话。
     */
    fun begin(timeline: LinearTimeline, opts: CalibOptions)

    /**
     * 投递一批起音并推进对齐。
     *
     * 前置：已调用 [begin]；`e` 按 time_seconds 升序，允许为空（空批次返回不推进的
     *       CursorUpdate，用于时钟 tick）。
     * 后置：
     * - `linear_index` 单调不减；不因错音回退，不跨小节跳跃；
     * - `judged` 只包含自上次 feed 以来新判定的音，顺序稳定；
     * - 每个判定带 judgement/confidence/tier/error_type；
     * - `confidence < opts.thresholds.suspect` 的判定必须是 UNDETERMINED，且
     *   **不计入** [PracticeSummary.accuracy] 的分母；
     * - 单次耗时 ≤8 ms/音且与 timeline 长度无关；
     * - 不修改入参。
     * 降级：轮指/泛音/快速分解段可切到 ONSET_ONLY，`degraded=true`，界面必须明示。
     * 失败：未 begin 抛 [ContractPreconditionException]；取消见 [CalibOptions.cancellation]。
     */
    fun feed(e: List<OnsetEvent>): CursorUpdate

    /**
     * 结束会话并产出报告。
     *
     * 后置：
     * - 报告包含逐音判定、置信度、三档分级、错误类型、正确率口径；
     * - `accuracy = correct / (judged - undetermined)`，分母为 0 时为 null；
     * - 被用户忽略的误报从正确率中排除，但保留在 `ignored_error_note_ids`；
     * - 音频引用可为 null（隐私设置），但报告本身不得为 null；
     * - 同一会话重复 finish 返回等值报告（幂等），不再推进对齐。
     * 预算：≤2 s；超时抛 [BudgetExceededException]，不返回半成品。
     */
    fun finish(): PracticeReport
}
