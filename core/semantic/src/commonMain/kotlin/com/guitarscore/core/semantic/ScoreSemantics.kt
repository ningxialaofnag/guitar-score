package com.guitarscore.core.semantic

import com.guitarscore.contract.AccidentalResolution
import com.guitarscore.contract.CONTRACT_VERSION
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
 * ## 三条产出
 *
 * - [expand]：把反复/一二房/D.C./D.S./Coda/Fine 展开成唯一线性序列。详细规则、
 *   死循环防护口径、线性序号语义与“拿不准的记谱规则”都写在 [PlaybackExpander] 的
 *   KDoc 里（那份是权威说明，避免两处各写一套）。
 * - [validate]：返回结构化问题列表，不抛异常。检查项（含变音作用域 R1–R7）与
 *   口径写在 [ScoreValidator] 的 KDoc 里；作用域解析本身在 [AccidentalResolver]。
 * - [resolveAccidentals]：一次调用给出“每个音的最终 alter + 来源 + 变音类问题”。
 *   解析由 [AccidentalResolver] 做，`issues` 是 [validate] 里
 *   [IssueCodes.ACCIDENTAL_PIPELINE_CODES] 那组码的条目（同序、逐字段相同）。
 *   实现上刻意“先解析、再过滤 validate 的输出”，而不是自己另判一遍：这样两者的
 *   一致性是构造性的，不会随两边各自演进漂移。代价是同一份谱面多跑一遍解析，
 *   仍是线性时间（契约预算 ≤ 100 ms/千事件）。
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

    /** 契约方法：解析每个音的最终变音与来源，附带变音类问题。 */
    override fun resolveAccidentals(score: Score): AccidentalResolution {
        val resolved = AccidentalResolver(score).resolve()
        return AccidentalResolution(
            version = CONTRACT_VERSION,
            alterations = resolved.alterations,
            unresolved_note_ids = resolved.unresolved_note_ids,
            issues = validate(score).filter { issue -> issue.code in IssueCodes.ACCIDENTAL_PIPELINE_CODES },
        )
    }

    /** 契约方法：乐理校验，返回稳定顺序的问题列表。 */
    override fun validate(score: Score): List<Issue> = ScoreValidator(score).validate()

    /**
     * 校对专用的第二道校验：六线谱弦品与同一事件五线谱音高是否一致。
     *
     * 独立于 [validate] 的既有口径，避免影响导入/检查等只关心乐理结构的调用方；
     * 校对页把它和 [validate] 的结果合并后一起显示、一起决定保存是否被挡下。
     * 返回顺序与 [validate] 相同的稳定排序。
     */
    fun validateTabPitch(score: Score): List<Issue> = TabPitchValidator(score).validate()
}
