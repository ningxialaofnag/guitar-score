@file:Suppress("unused")

package com.guitarscore.contract

object OmrEngineConformanceTest {

    /** 每个音符必须有 bbox + 置信度 + 来源。 */
    fun every_recognized_note_has_bbox_confidence_and_provenance() {
        TODO(
            """
            对清晰印刷谱样本：
            1. recognized_notes 覆盖 Score 中每个发声事件（按 note_id 一一对应）；
            2. 每条有 bbox（归一化 0..1）、confidence（0..1）、provenance；
            3. bbox 能反查回原图区域（与人工标注区域 IoU >= 阈值）。
            """.trimIndent()
        )
    }

    /** 手写指法不得写入 Score 的指法字段。 */
    fun handwritten_fingering_is_never_written_into_score() {
        TODO(
            """
            含手写指法的样本：
            1. 对应 RecognizedNote.is_handwritten_fingering == true，provenance == HANDWRITTEN；
            2. Score 的 string_id/fret/left_finger/right_finger 仍为 null（或来源标 original_print 且未被自动采用）；
            3. 手写指法只能作为候选进入校对界面。
            """.trimIndent()
        )
    }

    /** 低质量页不得静默高置信。 */
    fun low_quality_page_is_flagged() {
        TODO(
            """
            模糊/倾斜样本：
            1. PageQuality.score < opts.quality_floor；
            2. reasons 非空（blur/skew/shadow...）；
            3. 调用方收到提示重拍，不允许把低质量结果标成高置信。
            """.trimIndent()
        )
    }

    /** 未识别符号不得丢弃。 */
    fun unparsed_symbols_are_preserved() {
        TODO("含未知记号/无法映射符号的样本：unparsed_symbols 或 score.unparsed_nodes 非空，带 bbox 与原因。")
    }

    /** 幂等与超时。 */
    fun recognize_is_deterministic_and_budgeted() {
        TODO(
            """
            1. 同图片/参数/模型版本连续 recognize 两次：逐字段相等；
            2. iPad 真机单页 <= 15 s；超时抛 BudgetExceededException，不返回半成品；
            3. elapsed_ms 为实测值。
            """.trimIndent()
        )
    }

    /** TAB 与五线谱交叉校验。 */
    fun tab_and_standard_notation_cross_check() {
        TODO("同一页含五线谱 + TAB：两者音高一致性校验；不一致进冲突列表，不由识别器擅自选一个。")
    }
}
