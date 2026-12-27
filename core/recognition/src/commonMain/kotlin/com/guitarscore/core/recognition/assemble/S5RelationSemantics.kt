package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.TieState

/**
 * A reference to an event in its source system. Both coordinates and the local id must be present
 * to form a global S5 note id; a missing/null reference is rejected rather than guessed.
 */
data class S5LocalNoteRef(
    val pageIndex: Int = -1,
    val systemIndex: Int = -1,
    val localEventId: String? = null,
)

/**
 * One verified tie edge from an earlier event to a later event. `tieGroupId` is the host-verified
 * tie-chain identifier; an edge without both endpoints is never completed by this resolver.
 */
data class S5TieEvidence(
    val tieGroupId: String? = null,
    val from: S5LocalNoteRef? = null,
    val to: S5LocalNoteRef? = null,
)

/** One verified slur declaration between two local events. The kind is part of the verified fact. */
data class S5SlurEvidence(
    val slurId: String? = null,
    val from: S5LocalNoteRef? = null,
    val to: S5LocalNoteRef? = null,
    val kind: SlurKind? = null,
)

/**
 * RFC-2026-015: one printed straight glissando/slide span. Pure printed evidence: no guitar
 * technique, string, fret or [SlurKind] is claimed. Kept apart from [S5SlurEvidence].
 */
data class S5GlissandoEvidence(
    val glissandoId: String? = null,
    val from: S5LocalNoteRef? = null,
    val to: S5LocalNoteRef? = null,
    val direction: String? = null,
)

/**
 * Result of Phase B relation resolution. `tieStates` and `slurIdsByNoteId` are keyed by the stable
 * global S5 note id from [S5PageSemantics.resolveEvents]; they are not yet frozen Events.
 * [slurs] are frozen contract declaration objects because [Slur] is only a value type here; no
 * Score is constructed. A rejected result always carries empty relation collections.
 */
data class S5RelationResolutionResult(
    val admitted: Boolean,
    val slurs: List<Slur>,
    val tieStates: Map<String, TieState>,
    val slurIdsByNoteId: Map<String, List<String>>,
    val rejections: List<ScoreAssemblyRejection>,
)

/**
 * v64 Phase-B relation gate. It maps verified local tie/slur evidence to global note ids, enforces
 * tie-chain and slur invariants on both sides of the contract (F-03 keeps them separate), and
 * cross-checks the slur declarations against the explicit Phase-A `context.slurs` facts. Missing
 * endpoints, dangling references, conflicting chains and context mismatches block the whole result.
 */
object S5RelationSemantics {
    fun resolve(
        context: S5ScoreAssemblyContext?,
        measures: List<S5MeasureEvidence>?,
        events: List<S5EventEvidence>?,
        ties: List<S5TieEvidence>?,
        slurs: List<S5SlurEvidence>?,
    ): S5RelationResolutionResult {
        val eventResult = S5PageSemantics.resolveEvents(context, measures, events)
        if (!eventResult.admitted) {
            return S5RelationResolutionResult(false, emptyList(), emptyMap(), emptyMap(), eventResult.rejections)
        }
        val ctx = context!!
        val rejections = mutableListOf<ScoreAssemblyRejection>()
        fun reject(code: String, field: String, detail: String) {
            rejections += ScoreAssemblyRejection(code, field, detail)
        }

        if (ties == null) reject("missing_tie_evidence", "ties", "延音关系证据缺失；如果确实没有，必须显式给空表")
        if (slurs == null) reject("missing_slur_evidence", "slurs", "连音关系证据缺失；如果确实没有，必须显式给空表")

        val byId = eventResult.events.associateBy { it.noteId }
        val order = eventResult.events.withIndex().associate { (index, event) -> event.noteId to index }

        fun resolveRef(ref: S5LocalNoteRef?, field: String, code: String): S5ResolvedEvent? {
            if (ref == null) {
                reject(code, field, "端点引用缺失")
                return null
            }
            if (ref.pageIndex < 0 || ref.systemIndex < 0) {
                reject("invalid_note_reference", field, "页/系统下标必须为非负")
                return null
            }
            val local = ref.localEventId
            if (local.isNullOrBlank()) {
                reject("invalid_note_reference", field, "局部事件标识不得缺失或为空")
                return null
            }
            val id = S5StableIds.noteId(ref.pageIndex, ref.systemIndex, local)
            val event = byId[id]
            if (event == null) {
                reject(code, field, "找不到事件引用 $id（悬空引用）")
                return null
            }
            return event
        }

        // ── 延音线：显式成对边 → 分组链，绝不从弧线候选或同音相邻自动配对 ─────────────
        data class ValidTie(
            val index: Int,
            val groupId: String,
            val from: S5ResolvedEvent,
            val to: S5ResolvedEvent,
        )

        val validTies = mutableListOf<ValidTie>()
        if (ties != null) {
            ties.forEachIndexed { index, tie ->
                val field = "ties[$index]"
                val groupId = tie.tieGroupId
                if (groupId.isNullOrBlank()) {
                    reject("missing_tie_group_id", "$field.tie_group_id", "延音链组标识必须由已核验证据给出")
                }
                val from = resolveRef(tie.from, "$field.from", "tie_endpoint_not_found")
                val to = resolveRef(tie.to, "$field.to", "tie_endpoint_not_found")
                if (from != null && to != null) {
                    if (from.noteId == to.noteId) {
                        reject("tie_self_reference", field, "延音线起止不能是同一个音")
                    } else if (from.isRest || to.isRest) {
                        reject("tie_endpoint_is_rest", field, "休止符不能作为延音线端点")
                    } else if (from.step != to.step || from.alter != to.alter || from.octave != to.octave) {
                        reject("tie_written_pitch_mismatch", field, "延音线两端必须是同一个书写音高（step/alter/octave 全相同）")
                    } else if (order.getValue(from.noteId) > order.getValue(to.noteId)) {
                        reject("tie_order_invalid", field, "延音线起点必须位于终点之前（按最终谱面顺序）")
                    } else if (!groupId.isNullOrBlank()) {
                        validTies += ValidTie(index, groupId, from, to)
                    }
                }
            }
        }

        // Each note may have at most one outgoing and one incoming tie edge. A middle note may be
        // both a stop of the previous edge and a start of the next edge, but only in the same chain.
        val outgoing = HashMap<String, ValidTie>()
        val incoming = HashMap<String, ValidTie>()
        for (tie in validTies) {
            if (outgoing.containsKey(tie.from.noteId)) {
                reject("tie_conflict", "ties[${tie.index}]", "事件 ${tie.from.noteId} 有多条伸出的延音边")
            } else {
                outgoing[tie.from.noteId] = tie
            }
            if (incoming.containsKey(tie.to.noteId)) {
                reject("tie_conflict", "ties[${tie.index}]", "事件 ${tie.to.noteId} 有多条进入的延音边")
            } else {
                incoming[tie.to.noteId] = tie
            }
        }
        for (noteId in outgoing.keys) {
            val out = outgoing[noteId]
            val inc = incoming[noteId]
            if (out != null && inc != null && out.groupId != inc.groupId) {
                reject("tie_group_conflict", "ties[${out.index}]", "事件 $noteId 的前后延音边属于不同组 '${inc.groupId}' / '${out.groupId}'")
            }
        }
        validTies.groupBy { it.groupId }.forEach { (groupId, group) ->
            val sorted = group.sortedBy { order.getValue(it.from.noteId) }
            for (i in 1 until sorted.size) {
                val previous = sorted[i - 1]
                val current = sorted[i]
                if (previous.to.noteId != current.from.noteId) {
                    reject(
                        "tie_chain_broken", "ties[${current.index}]",
                        "延音组 '$groupId' 断链：${previous.to.noteId} 之后不是 ${current.from.noteId}；不自动补配或拆组",
                    )
                }
            }
        }

        // ── 连音线：显式声明 + kind，局部引用改写为全局 id，两端都挂 slur_ids（与 MusicXML 导入一致）
        data class ValidSlur(val index: Int, val slur: Slur)

        val validSlurs = mutableListOf<ValidSlur>()
        val seenSlurIds = HashSet<String>()
        if (slurs != null) {
            slurs.forEachIndexed { index, evidence ->
                val field = "slurs[$index]"
                val slurId = evidence.slurId
                val idOk = if (slurId.isNullOrBlank()) {
                    reject("missing_slur_id", "$field.slur_id", "连音线声明必须有非空 slur_id")
                    false
                } else if (!seenSlurIds.add(slurId)) {
                    reject("duplicate_slur_id", "$field.slur_id", "连音线 slur_id '$slurId' 重复；不静默去重")
                    false
                } else {
                    true
                }
                val from = resolveRef(evidence.from, "$field.from", "slur_endpoint_not_found")
                val to = resolveRef(evidence.to, "$field.to", "slur_endpoint_not_found")
                val kind = evidence.kind
                if (kind == null) {
                    reject("missing_slur_kind", "$field.kind", "连音线种类必须显式给出")
                }
                if (from != null && to != null) {
                    if (from.noteId == to.noteId) {
                        reject("slur_self_reference", field, "连音线起止不能是同一个音")
                    } else if (from.isRest || to.isRest) {
                        reject("slur_endpoint_is_rest", field, "休止符不能作为连音线端点")
                    } else if (order.getValue(from.noteId) >= order.getValue(to.noteId)) {
                        reject("slur_order_invalid", field, "连音线起点必须位于终点之前（按最终谱面顺序）")
                    } else if (from.soundingMidi == to.soundingMidi) {
                        // F-03: equal sounding pitch belongs to a tie, not a slur (also mirrors SLUR_PITCH_SAME).
                        reject("slur_same_pitch", field, "连音线两端发声音高相同；同音相连属于延音线，必须分开")
                    } else if (idOk && kind != null) {
                        validSlurs += ValidSlur(index, Slur(slurId!!, from.noteId, to.noteId, kind))
                    }
                }
            }
        }

        // Page-level slur facts must reproduce the explicit Phase-A list exactly (by canonical id).
        // The context is already verified for presence/empty proof; a mismatch is a hard conflict.
        if (slurs != null && rejections.isEmpty()) {
            val resolvedSorted = validSlurs.map { it.slur }.sortedBy { it.slur_id }
            val contextSorted = ctx.slurs!!.items.sortedBy { it.slur_id }
            if (resolvedSorted != contextSorted) {
                reject(
                    "slur_context_mismatch", "slurs",
                    "页上已核验连音线映射为全局 id 后与 context.slurs 的显式声明不一致；不替换已核验上下文、不静默丢弃差额",
                )
            }
        }

        if (rejections.isNotEmpty()) {
            return S5RelationResolutionResult(false, emptyList(), emptyMap(), emptyMap(), rejections)
        }

        val tieStates = LinkedHashMap<String, TieState>()
        // Deterministic map order: follow the resolved event order, not hash iteration.
        for (event in eventResult.events) {
            val out = outgoing[event.noteId]
            val inc = incoming[event.noteId]
            if (out != null || inc != null) {
                tieStates[event.noteId] = TieState(
                    is_tie_start = out != null,
                    is_tie_stop = inc != null,
                    tie_group_id = (out ?: inc)!!.groupId,
                )
            }
        }

        val slurBuckets = HashMap<String, MutableList<String>>()
        for (valid in validSlurs) {
            val slur = valid.slur
            slurBuckets.getOrPut(slur.from_note_id) { mutableListOf() }.add(slur.slur_id)
            slurBuckets.getOrPut(slur.to_note_id) { mutableListOf() }.add(slur.slur_id)
        }
        val slurIdsByNoteId = LinkedHashMap<String, List<String>>()
        for (event in eventResult.events) {
            val ids = slurBuckets[event.noteId] ?: continue
            slurIdsByNoteId[event.noteId] = ids.distinct().sorted()
        }

        val slursOut = validSlurs.map { it.slur }.sortedBy { it.slur_id }
        return S5RelationResolutionResult(true, slursOut, tieStates, slurIdsByNoteId, emptyList())
    }
}
