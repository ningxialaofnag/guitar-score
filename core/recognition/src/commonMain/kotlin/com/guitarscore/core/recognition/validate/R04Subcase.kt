package com.guitarscore.core.recognition.validate

/**
 * R-04 中可由程序稳定辨识的子例身份，只用于路由、守卫与审计；不写入冻结 Violation。
 *
 * 身份只取结构字段，不解析 message/details 文案。同一身份仍在重验结果中出现，
 * 就表示该子例尚未解决；文案本地化或被前序修正重编号都不影响匹配。
 */
sealed interface R04Subcase {
    val measure: Int

    /** 同小节同音名同八度先为 firstAlter、后一个事件改为不同 alter 的作用域子例。 */
    data class AccidentalScope(
        override val measure: Int,
        val step: String,
        val octave: Int,
        val firstEventId: String,
        val changedEventId: String,
    ) : R04Subcase

    /**
     * 1.1 印刷临时记号 observation 单引用一个 note，但 glyph 要求的 alter 与该 note
     * 最终 alter 不一致。observationId 是该印刷证据的稳定身份，targetEventId 是它的
     * 唯一引用事件；两者共同定位，不与同小节其他 R-04 混为一谈。
     */
    data class AccidentalObservationConflict(
        override val measure: Int,
        val observationId: String,
        val targetEventId: String,
    ) : R04Subcase
}

/** 一次 S3 校验产出的结构化 R-04 子例及其对应 Violation id（id 仅审计定位用）。 */
data class R04ViolationSubcase(
    val violationId: String,
    val subcase: R04Subcase,
)
