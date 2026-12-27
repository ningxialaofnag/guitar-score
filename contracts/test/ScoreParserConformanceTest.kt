@file:Suppress("unused")

package com.guitarscore.contract

object ScoreParserConformanceTest {

    /** H2：无法映射的节点必须保留原片段、父路径、顺序索引。 */
    fun unparsed_nodes_are_preserved_with_raw_fragment_and_path() {
        TODO(
            """
            样本：含未知 <direction-type> / <print-object> 的 MusicXML。
            断言：
            1. score.unparsed_nodes.isNotEmpty()；
            2. 每条 node.parent_path 能定位源文档节点；
            3. 同父节点的 order_index 从 0 连续、与源顺序一致；
            4. raw_fragment 能还原原始片段（不是摘要）；
            5. 导入→导出→再导入，未解析节点数量/顺序不变。
            """.trimIndent()
        )
    }

    /** 三声部 + 延音线 + 连音线样本。 */
    fun parses_three_voices_ties_and_slurs() {
        TODO(
            """
            样本：三声部、跨小节延音、hammer_on 连音。
            断言：
            1. 每个 measure 的 voice_index 唯一，事件不串声部；
            2. 延音两端 note_id 出现在同一 tie_group_id，is_tie_start/is_tie_stop 成对；
            3. slurs[] 的 from/to/kind 可解析，事件 slur_ids 能反查到对象；
            4. 小节时值总和与拍号一致（弱起例外）。
            """.trimIndent()
        )
    }

    /** 只有“完全无法产出 Score”才抛 ParseException。 */
    fun unrecoverable_input_throws_parse_exception_with_code() {
        TODO(
            """
            1. 空字节：抛 ParseException，code 属于 INVALID_FORMAT/NO_SCORE；
            2. 截断的 MusicXML：抛 ParseException(code=TRUNCATED)；
            3. 未知 format：抛 ParseException(code=INVALID_FORMAT)；
            4. 含未知记号但结构完整的文件：不抛，进 unparsed_nodes。
            """.trimIndent()
        )
    }

    /** 幂等：同字节同 format 逐字段相等。 */
    fun parse_is_idempotent() {
        TODO("同一 bytes/format 连续 parse 两次，断言 Score 逐字段相等（含 unparsed_nodes 顺序）。")
    }

    /** 可空语义：不允许用 -1/""/"N/A" 当哨兵。 */
    fun nullable_fields_use_null_not_sentinels() {
        TODO(
            """
            休止符：pitch_midi/pitch_name/step/alter/octave 必须为 null；
            无临时记号：accidental_display 必须为 null；
            无来源文件（手录）：source.source_file_ref 必须为 null；
            反例扫描：任何字符串字段等于 ""/N/A，或数值字段等于 -1 且语义是可空，判失败。
            """.trimIndent()
        )
    }

    /** 数组顺序稳定。 */
    fun output_order_is_stable() {
        TODO("measures 按 measure_index 升序；voices 按 voice_index；events 按 onset_tick 再 note_id；两次解析顺序相同。")
    }
}
