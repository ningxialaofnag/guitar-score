@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L3 乐谱语义：演奏顺序展开与乐理校验。
 *
 * 线程：纯 CPU、无状态；可并行调用。
 * 幂等：同 Score（含 `score_revision`）→ 同 [LinearTimeline]；同输入同输出。
 * 平台：零平台依赖。
 * 性能：展开 ≤ 50 ms/千事件；校验 ≤ 100 ms/千事件。
 *
 * **隐性条款 H3（死循环防护）**：`expand` 必须设置上限
 * `4 * score 中 Event 总数`。超过即抛 [ExpandLoopException]，不得挂死、不得截断。
 * “谱面长度”按事件数计，不按小节数计；一份 10 小节 × 4 声部 × 4 音的谱面，
 * 上限是 160，不是 40。上限是契约，不是可调参数。
 */
interface Semantics {

    /**
     * 把谱面顺序展开成唯一线性时间轴。
     *
     * 前置：`score.measures` 的 `measure_index` 连续、事件内的 `measure_index` 与外层一致。
     * 后置：
     * - `events[i].linear_index == i`，0 起连续；
     * - `events` 按绝对 onset 非降序；同一 tick 内顺序稳定；
     * - 反复/一二房/D.C./D.S./Coda/Fine 全部展开，`pass_number` 从 1 开始；
     * - `playback_map` 与 `events` 一一对应、同序；
     * - `total_ticks >= 最后一个事件的 onset + duration`；
     * - 不修改入参 Score。
     * 失败：超过 4× 上限抛 [ExpandLoopException]；前置不满足抛
     *       [ContractPreconditionException]。不得返回部分展开结果。
     * 必测样本：含三声部、延音线、连音线、简单反复、一二房、D.C. al Fine 的谱面，
     *           展开事件数与人工计算逐项一致。
     */
    /**
     * 解析每个音的最终变音，并标明来源。
     *
     * 前置：`score` 与 `expand` 同一份；`score_revision` 不参与本方法。
     * 后置：
     * - `alterations` 与**有谱面拼写**的可发声音符一一对应，顺序稳定（按 `measure_index`、
     *   `onset_tick`、`note_id`）；缺拼写的音进 `unresolved_note_ids`，两者合起来恰好覆盖
     *   全部可发声音符，不重不漏；
     * - `resolved_alter` ∈ −2..+2；`source` 区分调号、书写记号、同小节继承、
     *   延音线携带四种来源；
     * - **不得用 `pitch_midi` 反推拼写**：移八度谱号与 capo 会让书写音高与
     *   发声音高相差 12 或更多，反查必然误报（T-0102 实测）；
     * - 拼写缺失的音（MIDI 导入）进入 `unresolved_note_ids`，不猜、不补、不报错。
     * 用途：校对界面显示「这里本来是什么、被谁改的」；`validate` 内部也用它。
     */
    fun resolveAccidentals(score: Score): AccidentalResolution

    fun expand(score: Score): LinearTimeline

    /**
     * 乐理校验。返回问题列表，不抛异常（内容错误是数据，不是程序错误）。
     *
     * 后置：返回顺序稳定（按 measure_index → note_id → code 排序），便于快照测试。
     * 检查项至少包括：
     * - 小节时值总和与拍号一致（弱起小节例外）；
     * - 延音线两端音高相同、连音线两端音高不同（F-03）；
     * - 延音终点右手为空、连音 hammer/pull 目标右手为空且同弦（F-03）；
     * - 同一时刻同弦不出现两个不同品位；
     * - 变音记号作用域（R1–R7）可计算；
     * - 指法字段的范围（弦 1..6、品 0..19、左手 1..4、右手 p/i/m/a）。
     * 严重度：error 表示必须修，warn 表示可疑，info 表示提示。
     */
    fun validate(score: Score): List<Issue>
}
