package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.JumpKind

/** Result of v64 Phase-B scope checks. Accepted marks stay in the explicit context; no Score is built. */
data class S5ScopeValidationResult(
    val admitted: Boolean,
    val measureCount: Int,
    val rejections: List<ScoreAssemblyRejection>,
)

/**
 * v64 Phase-B structure/marker scope gate. It validates the explicit Phase-A lists against the
 * scheduled measure count and measure-local tick ranges. It never invents a default key, meter,
 * tempo, rehearsal mark, harmony, repeat or jump, and it never reorders evidence silently.
 *
 * Playback map entries are the author's structural input, not the expanded playback output. Deeper
 * expansion invariants (volta ownership, overlap, loop protection) stay with the existing unchanged
 * validator in Phase C; this gate rejects missing/out-of-range/directionally invalid declarations.
 */
object S5ScopeSemantics {
    private val BEAT_TYPES = setOf(1, 2, 4, 8, 16, 32, 64)
    private val SOURCE_FORMATS = setOf("musicxml", "midi", "image", "manual")

    fun validate(
        context: S5ScoreAssemblyContext?,
        measures: List<S5MeasureEvidence>?,
    ): S5ScopeValidationResult {
        val schedule = S5PageSemantics.scheduleMeasures(context, measures)
        if (!schedule.admitted) {
            return S5ScopeValidationResult(false, 0, schedule.rejections)
        }
        val ctx = context!!
        val count = schedule.measures.size
        val byIndex = schedule.measures.associateBy { it.measureIndex }
        val rejections = mutableListOf<ScoreAssemblyRejection>()
        fun reject(code: String, field: String, detail: String) {
            rejections += ScoreAssemblyRejection(code, field, detail)
        }
        fun measureAt(index: Int, field: String, code: String = "mark_measure_out_of_range"): S5MeasureTiming? {
            val measure = byIndex[index]
            if (measure == null) reject(code, field, "measure_index=$index 不在已排程小节 0..${count - 1}")
            return measure
        }
        fun tickAt(tick: Long, measure: S5MeasureTiming?, field: String, kind: String? = null) {
            if (measure != null && tick !in 0 until measure.durationTicks) {
                reject("mark_tick_out_of_range", field, "$kind 的 tick_in_measure=$tick 不在小节 $measure.measureIndex 的 0..${measure.durationTicks - 1}")
            }
        }

        // ── playback structure: range, direction, pass count, required endpoints ─────────────
        val playback = ctx.playbackMap!!.structure
        playback.repeats.forEachIndexed { i, repeat ->
            val field = "playback_map.repeats[$i]"
            if (repeat.from_measure_index !in 0 until count || repeat.to_measure_index !in 0 until count) {
                reject("repeat_out_of_range", field, "反复 ${repeat.from_measure_index}..${repeat.to_measure_index} 超出已排程小节 0..${count - 1}")
            } else if (repeat.from_measure_index > repeat.to_measure_index) {
                reject("repeat_invalid_range", field, "反复起点不能晚于终点")
            }
            if (repeat.times < 2) reject("repeat_invalid_times", field, "反复遍数必须 ≥2，实际 ${repeat.times}")
        }
        playback.voltas.forEachIndexed { i, volta ->
            val field = "playback_map.voltas[$i]"
            if (volta.volta_group_id.isBlank()) reject("invalid_volta_group_id", "$field.volta_group_id", "二房组标识不得为空")
            if (volta.pass_number < 1) reject("volta_invalid_pass", "$field.pass_number", "二房遍数必须 ≥1")
            if (volta.from_measure_index !in 0 until count || volta.to_measure_index !in 0 until count) {
                reject("volta_out_of_range", field, "二房 ${volta.from_measure_index}..${volta.to_measure_index} 超出已排程小节")
            } else if (volta.from_measure_index > volta.to_measure_index) {
                reject("volta_invalid_range", field, "二房起点不能晚于终点")
            }
        }
        playback.jumps.forEachIndexed { i, jump ->
            val field = "playback_map.jumps[$i]"
            if (jump.from_measure_index !in 0 until count) {
                reject("jump_out_of_range", "$field.from_measure_index", "跳转记号所在小节超出已排程范围")
            }
            for ((name, value) in listOf(
                "target_measure_index" to jump.target_measure_index,
                "fine_measure_index" to jump.fine_measure_index,
                "coda_measure_index" to jump.coda_measure_index,
            )) {
                if (value != null && value !in 0 until count) {
                    reject("jump_out_of_range", "$field.$name", "$name=$value 超出已排程小节 0..${count - 1}")
                }
            }
            when (jump.kind) {
                JumpKind.DC, JumpKind.DS -> {
                    val target = jump.target_measure_index
                    if (target == null) {
                        reject("jump_target_missing", "$field.target_measure_index", "D.C./D.S. 必须有目标小节")
                    } else if (target == jump.from_measure_index) {
                        reject("jump_target_is_source", "$field.target_measure_index", "D.C./D.S. 目标等于自身会形成重复回跳")
                    }
                    if (jump.fine_measure_index == null && jump.coda_measure_index == null) {
                        reject("jump_no_termination", field, "D.C./D.S. 必须声明 Fine 或 Coda 终止信息，不默认全曲末尾")
                    }
                }
                JumpKind.TO_CODA -> if (jump.target_measure_index == null && jump.coda_measure_index == null) {
                    reject("to_coda_target_missing", field, "To Coda 必须有目标小节（target 或 coda）")
                }
                JumpKind.FINE, JumpKind.CODA -> Unit
            }
        }

        // ── tempo_map: explicit bpm/text, in-range measure/tick, nondecreasing order ─────────
        var previousTempo: Pair<Int, Long>? = null
        ctx.tempoMap!!.items.forEachIndexed { i, tempo ->
            val field = "tempo_map[$i]"
            val measure = measureAt(tempo.measure_index, "$field.measure_index")
            tickAt(tempo.tick_in_measure, measure, "$field.tick_in_measure", "速度记号")
            if (!tempo.bpm.isFinite() || tempo.bpm <= 0.0) reject("invalid_tempo_bpm", "$field.bpm", "bpm 必须是有限正数")
            val key = tempo.measure_index to tempo.tick_in_measure
            previousTempo?.let { prev ->
                if (key.first < prev.first || (key.first == prev.first && key.second < prev.second)) {
                    reject("marks_out_of_order", field, "tempo_map 必须按 (measure_index,tick_in_measure) 非降序；不自动重排已核验列表")
                }
            }
            previousTempo = key
        }

        // ── key_signatures: range, fifths, unique/ordered measure ─────────────────────────────
        var previousKeyMeasure: Int? = null
        val seenKeyMeasures = HashSet<Int>()
        ctx.keySignatures!!.items.forEachIndexed { i, key ->
            val field = "key_signatures[$i]"
            measureAt(key.measure_index, "$field.measure_index")
            if (key.fifths !in -7..7) reject("invalid_key_signature", "$field.fifths", "fifths 必须在 -7..7")
            if (!seenKeyMeasures.add(key.measure_index)) reject("duplicate_key_signature_measure", "$field.measure_index", "同小节只能有一个生效调号")
            previousKeyMeasure?.let { if (key.measure_index < it) reject("marks_out_of_order", field, "调号必须按 measure_index 非降序") }
            previousKeyMeasure = key.measure_index
        }

        // ── time_signatures: valid meter, unique/ordered measure ──────────────────────────────
        var previousTimeMeasure: Int? = null
        val seenTimeMeasures = HashSet<Int>()
        ctx.timeSignatures!!.items.forEachIndexed { i, signature ->
            val field = "time_signatures[$i]"
            measureAt(signature.measure_index, "$field.measure_index")
            if (signature.beats !in 1..64 || signature.beat_type !in BEAT_TYPES) {
                reject("invalid_time_signature", field, "拍号必须满足 beats 1..64 且 beat_type ∈ {1,2,4,8,16,32,64}")
            }
            if (!seenTimeMeasures.add(signature.measure_index)) reject("duplicate_time_signature_measure", "$field.measure_index", "同小节只能有一个生效拍号")
            previousTimeMeasure?.let { if (signature.measure_index < it) reject("marks_out_of_order", field, "拍号必须按 measure_index 非降序") }
            previousTimeMeasure = signature.measure_index
        }

        // ── rehearsal_marks: nonblank text, in range, nondecreasing measure ──────────────────
        var previousRehearsalMeasure: Int? = null
        ctx.rehearsalMarks!!.items.forEachIndexed { i, mark ->
            val field = "rehearsal_marks[$i]"
            measureAt(mark.measure_index, "$field.measure_index")
            if (mark.text.isBlank()) reject("invalid_rehearsal_text", "$field.text", "排练记号文字不得为空")
            previousRehearsalMeasure?.let { if (mark.measure_index < it) reject("marks_out_of_order", field, "排练记号必须按 measure_index 非降序") }
            previousRehearsalMeasure = mark.measure_index
        }

        // ── harmonies: optional in frozen Score, but explicit here; scope/tick/order checked ──
        var previousHarmony: Pair<Int, Long>? = null
        ctx.harmonies!!.items.forEachIndexed { i, harmony ->
            val field = "harmonies[$i]"
            val measure = measureAt(harmony.measure_index, "$field.measure_index")
            tickAt(harmony.tick_in_measure, measure, "$field.tick_in_measure", "和弦记号")
            if (harmony.text.isBlank() || harmony.kind.isBlank()) reject("invalid_harmony", field, "和弦显示名与 kind 不得为空")
            if (harmony.root_alter !in -2..2) reject("invalid_harmony", "$field.root_alter", "root_alter 必须在 -2..2")
            harmony.bass_alter?.let { if (it !in -2..2) reject("invalid_harmony", "$field.bass_alter", "bass_alter 必须在 -2..2") }
            val key = harmony.measure_index to harmony.tick_in_measure
            previousHarmony?.let { prev ->
                if (key.first < prev.first || (key.first == prev.first && key.second < prev.second)) {
                    reject("marks_out_of_order", field, "harmonies 必须按 (measure_index,tick_in_measure) 非降序")
                }
            }
            previousHarmony = key
        }

        // ── lossless ledger: node identity and non-empty original fragment ───────────────────
        val seenNodeIds = HashSet<String>()
        ctx.unparsedNodes!!.items.forEachIndexed { i, node ->
            val field = "unparsed_nodes[$i]"
            if (node.node_id.isBlank()) reject("invalid_unparsed_node", "$field.node_id", "node_id 不得为空")
            else if (!seenNodeIds.add(node.node_id)) reject("duplicate_unparsed_node_id", "$field.node_id", "node_id '${node.node_id}' 重复")
            if (node.reason.isBlank()) reject("invalid_unparsed_node", "$field.reason", "无法映射原因不得为空")
            if (node.order_index < 0) reject("invalid_unparsed_node", "$field.order_index", "order_index 不得为负")
            if (node.source_format !in SOURCE_FORMATS) reject("invalid_unparsed_node", "$field.source_format", "source_format 不在冻结 ScoreFormat 取值内")
            if (node.raw_fragment.isBlank()) {
                reject("empty_unparsed_fragment", "$field.raw_fragment", "无损账本不得用空/摘要化片段冒充原文；原片段缺失应阻塞")
            }
        }

        val admitted = rejections.isEmpty()
        return S5ScopeValidationResult(admitted, if (admitted) count else 0, rejections)
    }
}
