package com.guitarscore.core.fingering

import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.SlurKind
import com.guitarscore.core.theory.FretboardTable

/**
 * 束搜索（T-0203）的**输入问题**：把线性时间轴清理成「一个 onset 一组必须同时按下的音」。
 *
 * 为什么不直接吃 `LinearTimeline`：契约时间轴是「一个 `<note>` 一个事件」，和弦音是
 * 同 onset 的多个事件，休止与纯延音终点也占 `linear_index`；而搜索的原子是「同一时刻
 * 一起按下的一组音」（T-0105 的 [HandShape]）。这一层转换只做**分组与清理**，不做任何
 * 指法判断：
 *
 * - 休止 → 不产生 [FingeringChord]（不发声，也不产生 assignment）；
 * - 纯延音终点（`tie stop && !tie start`）→ 不产生新 assignment，但要求源音继续被按住，
 *   由 [FingeringTie] 表达；
 * - 同一 `onset` 的多个发声事件 → 一个 [FingeringChord]，[FingeringChord.notes] 按
 *   `linear_index` 升序（= 契约 `noteIndex` 的顺序）。
 *
 * 时间单位是**毫秒**：T-0201 的换把可行性只看相邻 onset 的间隔，不需要 tick 分辨率。
 * 把 tick 换算成毫秒需要速度表，而 `LinearTimeline` 不带 tempo（见
 * `ContractFingeringSolver` 的说明），所以由调用方换算后传进来，本模块不猜。
 *
 * @property chords 发声事件，按 [FingeringChord.onsetMs] **严格递增**；空表示整曲休止。
 * @property ties 延音/保持：源音在 [FingeringTie.fromChordIndex] 起，必须一直按住到
 *   [FingeringTie.endMs]（纯延音终点事件的结束时间）。
 * @property slurs 连音线（击/勾/滑/圆滑）：左手侧硬约束是「两端同弦」，击勾弦还要求
 *   两端同一把位；右手侧（目标右手为空）由 T-0204 的右手后置 pass 负责，不在本问题里。
 * @property forcedPlacements 锁定音 → 必须保持的弦/品/手指（H4）。没有条目的音自由求解。
 * @property quarterMs 一个四分音符的毫秒数（= 60000 / tempo）。路线 §4.1/§4.4 的乐句
 *   切分与趋势需要「长音/休止/拍」的时间口径；默认 500 ms（120 BPM）与
 *   [FingeringSolverSettings.defaultTempoBpm] 的默认值一致。调用方知道真实速度时**必须**
 *   传入，否则同一份谱在不同速度下的乐句切分不同。
 */
data class FingeringProblem(
    val chords: List<FingeringChord>,
    val ties: List<FingeringTie> = emptyList(),
    val slurs: List<FingeringSlur> = emptyList(),
    val forcedPlacements: Map<String, ForcedPlacement> = emptyMap(),
    val quarterMs: Double = 500.0,
) {

    init {
        require(chords.isNotEmpty()) { "问题至少要有一个发声事件；整曲休止不应调用求解器" }
        require(quarterMs.isFinite() && quarterMs > 0.0) {
            "quarterMs 必须是正有限数，实际 $quarterMs"
        }
        for (index in 1 until chords.size) {
            require(chords[index].onsetMs > chords[index - 1].onsetMs) {
                "事件必须按 onsetMs 严格递增；第 ${index} 与第 ${index + 1} 个事件分别是 " +
                    "${chords[index - 1].onsetMs} / ${chords[index].onsetMs}。" +
                    "同时发声的音必须合并成一个 FingeringChord。"
            }
        }
        for (tie in ties) {
            require(tie.fromChordIndex in chords.indices) {
                "延音源事件下标越界：${tie.fromChordIndex}，事件数 ${chords.size}"
            }
            val chord = chords[tie.fromChordIndex]
            require(tie.fromNoteIndex in chord.notes.indices) {
                "延音源音下标越界：事件 ${tie.fromChordIndex} 的音下标 ${tie.fromNoteIndex}，" +
                    "该事件有 ${chord.notes.size} 个音"
            }
            require(tie.endMs > chord.onsetMs) {
                "延音结束时间 ${tie.endMs} 必须晚于源事件 onset ${chord.onsetMs}"
            }
        }
        for (slur in slurs) {
            require(slur.fromChordIndex in chords.indices) {
                "连音源事件下标越界：${slur.fromChordIndex}"
            }
            require(slur.toChordIndex in chords.indices) {
                "连音目标事件下标越界：${slur.toChordIndex}"
            }
            require(slur.fromChordIndex < slur.toChordIndex) {
                "连音目标必须晚于源事件：${slur.fromChordIndex} → ${slur.toChordIndex}"
            }
            require(slur.fromNoteIndex in chords[slur.fromChordIndex].notes.indices) {
                "连音源音下标越界：${slur.fromNoteIndex}"
            }
            require(slur.toNoteIndex in chords[slur.toChordIndex].notes.indices) {
                "连音目标音下标越界：${slur.toNoteIndex}"
            }
        }
        val slurKeys = slurs.map {
            listOf(it.fromChordIndex, it.fromNoteIndex, it.toChordIndex, it.toNoteIndex)
        }
        require(slurKeys.distinct().size == slurKeys.size) { "同一条连音不能重复出现：$slurKeys" }
        for ((noteId, placement) in forcedPlacements) {
            require(noteId.isNotBlank()) { "锁定音的 note_id 不能为空" }
            require(
                chords.any { chord -> chord.notes.any { it.noteId == noteId } },
            ) { "锁定音 $noteId 不在问题里" }
        }
    }

    /** 事件数（束搜索的步数）。 */
    val stepCount: Int get() = chords.size

    /** 按源事件分组的延音；同一事件可能有多条。 */
    fun tiesFrom(chordIndex: Int): List<FingeringTie> =
        ties.filter { it.fromChordIndex == chordIndex }

    /** 按源事件分组的连音。 */
    fun slursFrom(chordIndex: Int): List<FingeringSlur> =
        slurs.filter { it.fromChordIndex == chordIndex }

    /** 目标事件是 [chordIndex] 的连音（进入该事件前要满足的约束）。 */
    fun slursInto(chordIndex: Int): List<FingeringSlur> =
        slurs.filter { it.toChordIndex == chordIndex }
}

/**
 * 一个 onset 上**必须同时按下**的一组音。
 *
 * @property onsetMs 从乐曲开头算的毫秒数，>= 0。
 * @property durationMs 时值毫秒，>= 0（装饰音可为 0）。
 * @property measureIndex 谱面小节下标（0 起）；`resolveLocal` 用它算 ±2 小节窗口。
 * @property chordId 契约 `chord_id`：同一 onset 有多个线性事件时，取其中**第一个**
 *   `note_id`（含纯延音终点）；单音为 null。与黄金集校验器的口径一致。
 * @property notes 需要新 assignment 的音，按 `linear_index` 升序；纯延音终点不在里面。
 */
data class FingeringChord(
    val onsetMs: Double,
    val durationMs: Double,
    val measureIndex: Int,
    val chordId: String?,
    val notes: List<FingeringNote>,
) {

    init {
        require(onsetMs.isFinite() && onsetMs >= 0.0) { "onsetMs 必须是非负有限数：$onsetMs" }
        require(durationMs.isFinite() && durationMs >= 0.0) {
            "durationMs 必须是非负有限数：$durationMs"
        }
        require(measureIndex >= 0) { "measureIndex 不能为负：$measureIndex" }
        require(notes.isNotEmpty()) { "发声事件至少要有一个音" }
        require(notes.size <= 6) { "一个 onset 最多 6 个音（六根弦），实际 ${notes.size}" }
        val indices = notes.map { it.linearIndex }
        require(indices == indices.sorted()) { "音必须按 linear_index 升序：$indices" }
        require(indices.distinct().size == indices.size) {
            "同一事件里 linear_index 不能重复：$indices"
        }
        val ids = notes.map { it.noteId }
        require(ids.distinct().size == ids.size) { "同一事件里 note_id 不能重复：$ids" }
        val strings = notes.map { it.midi }
        require(strings.all { it in 0..127 }) { "MIDI 音高必须在 0..127：$strings" }
        chordId?.let { require(it.isNotBlank()) { "chordId 不能是空字符串" } }
    }

    /** 音数。 */
    val noteCount: Int get() = notes.size
}

/**
 * 一个需要 assignment 的音。
 *
 * @property noteId 契约 `note_id`。
 * @property linearIndex 契约 `linear_index`；同一事件内升序。
 * @property midi 实际发声音高（已含谱号八度位移与 capo）。
 * @property voiceIndex 契约 `voice_index`（0 起，从 `LinearEvent` 带入）；直接构造
 *   [FingeringProblem] 的调用方拿不到声部信息时为 null。路线 §4.2 的旋律声部判定
 *   用 `(staffIndex, voiceIndex)` 的惯例顺序；两者都缺时退回「每事件最高音」。
 * @property staffIndex 契约 `staff_index`（0 起，从 `event.source_event` 带入）；
 *   没有谱表信息时为 null。双谱表时低谱表优先。
 * @property vibrato 契约 `Event.techniques.vibrato != null`：这个音需要揉弦。
 *   路线 H-15 要求此类音**不得为空弦**，候选生成阶段就过滤掉品位 0 的落位；
 *   过滤后没有任何落位时按物理无解处理，不退化为空弦。默认 false，旧问题逐位不变。
 * @property harmonic 契约 `Event.techniques.harmonic`：这个音是泛音。
 *   路线 H-16 要求泛音必须落在泛音点（12/7/5/4），自然与人工泛音分开：
 *   自然泛音的 `node` 是触弦节点；人工泛音的 `left_fret` 是左手按弦品、
 *   `right_node` 是触弦节点。候选生成只产出真正落在节点且发声音高匹配的落位；
 *   缺字段或节点非法时没有候选、按物理无解报告。默认 null，旧问题逐位不变。
 */
data class FingeringNote(
    val noteId: String,
    val linearIndex: Int,
    val midi: Int,
    val voiceIndex: Int? = null,
    val staffIndex: Int? = null,
    val vibrato: Boolean = false,
    val harmonic: HarmonicTechnique? = null,
) {

    init {
        require(noteId.isNotBlank()) { "note_id 不能为空" }
        require(linearIndex >= 0) { "linear_index 不能为负：$linearIndex" }
        require(midi in 0..127) { "MIDI 音高必须在 0..127：$midi" }
        require(voiceIndex == null || voiceIndex >= 0) {
            "voice_index 不能为负：$voiceIndex"
        }
        require(staffIndex == null || staffIndex >= 0) {
            "staff_index 不能为负：$staffIndex"
        }
    }
}

/**
 * 一条延音/保持：从 [fromChordIndex] 的第 [fromNoteIndex] 个音起，一直按住到 [endMs]。
 *
 * `endMs` 是纯延音终点事件的**结束时间**（onset + duration）。在它之前的每个搜索步，
 * 该弦/品都必须继续被左手按住（显式落位或同一品的横按覆盖）；空弦则要求之后没有把该弦
 * 按到任何品。这与 T-0201 [HardConstraintFilter] 的保持判定口径一致。
 *
 * @property fromChordIndex 源事件下标。
 * @property fromNoteIndex 源事件内的音下标。
 * @property endMs 延音结束的毫秒数。
 */
data class FingeringTie(
    val fromChordIndex: Int,
    val fromNoteIndex: Int,
    val endMs: Double,
) {

    init {
        require(fromChordIndex >= 0) { "fromChordIndex 不能为负：$fromChordIndex" }
        require(fromNoteIndex >= 0) { "fromNoteIndex 不能为负：$fromNoteIndex" }
        require(endMs.isFinite() && endMs >= 0.0) { "endMs 必须是非负有限数：$endMs" }
    }
}

/**
 * 一条连音线（击弦/勾弦/滑音/圆滑）。
 *
 * 左手侧的硬约束（黄金集 H10/H11）：
 * - 两端必须**同一根弦**；
 * - 击弦/勾弦两端必须**同一把位**（手不移动）；
 * - 目标音右手为空、滑音两端 `is_slide=true`（由 [kind] 推出）。
 *
 * 击弦/勾弦的方向（目标品更高/更低）由两端音高与同弦关系自动决定，不需要额外字段：
 * 同弦 + 同把位 + 音高不同 ⇒ 品不同，方向由音高唯一确定。
 *
 * @property fromChordIndex 源事件下标。
 * @property fromNoteIndex 源音下标。
 * @property toChordIndex 目标事件下标（必须更大）。
 * @property toNoteIndex 目标音下标。
 * @property kind 连音种类。`LEGATO` 只要求同弦 + 目标右手为空。
 */
data class FingeringSlur(
    val fromChordIndex: Int,
    val fromNoteIndex: Int,
    val toChordIndex: Int,
    val toNoteIndex: Int,
    val kind: SlurKind,
) {

    init {
        require(fromChordIndex >= 0) { "fromChordIndex 不能为负：$fromChordIndex" }
        require(toChordIndex > fromChordIndex) {
            "连音目标必须晚于源事件：$fromChordIndex → $toChordIndex"
        }
        require(fromNoteIndex >= 0) { "fromNoteIndex 不能为负：$fromNoteIndex" }
        require(toNoteIndex >= 0) { "toNoteIndex 不能为负：$toNoteIndex" }
    }
}

/**
 * 锁定音必须保持的指法（契约 H4 的显式锁）。
 *
 * 与 `FingeringAssignment` 的字段一一对应：弦号、品位、左手手指。`position` 不由锁
 * 直接指定——它由整个手型按契约定义派生；本类只锁「这个音怎么按」。
 *
 * @property stringNumber 弦号 1..6。
 * @property fret 品位 0..19。
 * @property leftFinger 左手手指；空弦必须为 null。
 */
data class ForcedPlacement(
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: LeftFinger?,
) {

    init {
        require(stringNumber in 1..FretboardTable.STRING_COUNT) {
            "弦号必须在 1..${FretboardTable.STRING_COUNT}：$stringNumber"
        }
        require(fret in 0..FretboardTable.MAX_FRET) {
            "品位必须在 0..${FretboardTable.MAX_FRET}：$fret"
        }
        require((fret == 0) == (leftFinger == null)) {
            "空弦必须没有左手手指、按弦必须有：$fret 品，finger=$leftFinger"
        }
    }

    /** 与契约 `left_finger` 同语义的编号；空弦为 null。 */
    val leftFingerNumber: Int? get() = leftFinger?.number
}

/**
 * 一个不可解的音（契约 `unsolvable` 的引擎侧对应）。
 *
 * @property linearIndex 该音的 `linear_index`。
 * @property noteId 该音的 `note_id`。
 * @property reason 稳定原因码，例如 `NO_STRING_FRET_COMBINATION`。
 */
data class UnsolvableNote(
    val linearIndex: Int,
    val noteId: String,
    val reason: String,
) {

    init {
        require(linearIndex >= 0) { "linearIndex 不能为负：$linearIndex" }
        require(noteId.isNotBlank()) { "note_id 不能为空" }
        require(reason.isNotBlank()) { "reason 不能为空" }
    }
}
