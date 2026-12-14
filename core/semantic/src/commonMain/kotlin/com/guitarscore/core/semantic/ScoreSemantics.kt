package com.guitarscore.core.semantic

import com.guitarscore.contract.Issue
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Score
import com.guitarscore.contract.Semantics

/**
 * [Semantics] 的唯一实现：演奏顺序展开 + 乐理校验。
 *
 * ## 与契约的关系
 *
 * 本对象实现 `com.guitarscore.contract.Semantics`，直接消费 contracts 的
 * `Score / Event / Jump / LinearTimeline` 等 DTO，不复制第二份数据模型
 * （F-01 的字段集只有 contracts/schema 一份权威）。
 *
 * 纯 CPU、无状态、可并行调用；同 `Score`（含 `score_revision`）→ 逐字段相同的
 * [LinearTimeline]。不修改入参。
 *
 * ## 两条产出
 *
 * - [expand]：把反复/一二房/D.C./D.S./Coda/Fine 展开成唯一线性序列。详细规则、
 *   死循环防护口径、线性序号语义与“拿不准的记谱规则”都写在 [PlaybackExpander] 的
 *   KDoc 里（那份是权威说明，避免两处各写一套）。
 * - [validate]：返回结构化问题列表，不抛异常。检查项（含变音作用域 R1–R7）与
 *   口径写在 [ScoreValidator] 的 KDoc 里；作用域解析本身在 [AccidentalResolver]。
 *
 * ## 扩展重载
 *
 * [expand] 的第二个重载接受 [ExpansionOptions]（目前只有“D.C./D.S. 之后是否
 * 还按反复记号反复”一项）。它**不是**契约方法，只为测试与将来可能的选项目开放；
 * 默认行为与单参数契约方法完全一致。
 */
object ScoreSemantics : Semantics {

    /** 契约方法：使用默认展开策略。 */
    override fun expand(score: Score): LinearTimeline = expand(score, ExpansionOptions())

    /** 契约方法的可配置版本；默认参数与契约行为一致。 */
    fun expand(score: Score, options: ExpansionOptions): LinearTimeline =
        PlaybackExpander(score, options).expand()

    /** 契约方法：乐理校验，返回稳定顺序的问题列表。 */
    override fun validate(score: Score): List<Issue> = ScoreValidator(score).validate()
}
