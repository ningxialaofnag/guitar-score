package com.guitarscore.core.semantic

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Event
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.NoteId
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Score

/**
 * 变音记号作用域的解析器：把谱面拼写（`step / octave / alter / accidental_display`）
 * 与调号，按契约 R1–R7 解成每一个音的**最终 alter** 及其**来源**。
 *
 * 纯函数式的一次性计算，不做缓存、不修改入参。
 *
 * ## R1–R7 的落法
 *
 * - **R1 调号生效到下一调号**：`Score.key_signatures` 按 `measure_index` 排序后取
 *   “该小节之前最后一个”，缺省为 0（C 大调/A 小调）。调号只给七级音各 ±1，
 *   `mode` 不参与——大调与小调共用同一个 `fifths` 的五度圈位置。
 * - **R2 临时记号只在本小节、同音名、同八度**：状态按 `(小节, 八度, 音名)` 索引
 *   （契约 §5 原文），过小节线即清空。
 * - **R3 不影响其他八度**：八度是状态键的一部分，F♯4 不影响 F4/F5。
 * - **R4 临时记号优先于调号且可被覆盖**：临时记号给的是**绝对** alter（不是相对
 *   调号的增量）；同一小节后面再写一个记号就覆盖前一个（♯ → ♮ → ♯ 是合法序列）。
 * - **R5 tie 跨小节延续状态**（R2 的唯一例外）：跨小节延音线的终点所在小节，
 *   在**小节开始**就把链首的 alter 种进状态；因此它既作用于被连的音，也作用于
 *   本小节后续同音名同八度的音（这正是古典记谱的口径，见下文“拿不准”）。
 *   延音链按书写顺序解析，链首一定在前面的小节里，所以不存在环形依赖。
 * - **R6 谱号变化不清临时记号**：本层不建谱号状态——`step/octave` 已经是书写音名，
 *   谱号只在导入期决定“线→音名”的映射。因此“谱号变了临时记号还在”是**构造性成立**：
 *   状态键里没有谱号，也就没有可被清空的东西。同理 `Score.capo` 只改发声音高，
 *   不进状态。
 * - **R7 8va/8vb 只影响显示与换算**：本层不建 8va 状态，且作用域**只按书写音名**
 *   判定，`pitch_midi` 不参与（有用例断言：同一个书写音高、`pitch_midi` 差 12，
 *   解出来的 alter 必须一样）。移八度后的发声音高由导入/渲染层负责。
 *
 * ## 反复边界
 *
 * 变音作用域是**记谱级**的事实，不是演奏级的事实：同一个 `note_id` 在每一遍里的
 * 发声音高都相同。因此解析按**书写顺序**（小节升序）跑一次，反复/跳转不参与。
 * 状态在没有 tie 的情况下过小节线就清空，而反复边界一定落在小节线上，所以
 * “临时记号跨反复边界继承”在结构上不可能发生——有用例断言全曲反复时，展开后
 * 每个线性事件的 alter 都等于它对应的书写音的解析值。
 *
 * ## 拿不准、留了口子的地方
 *
 * - **跨小节延音线带过来的记号是否作用于整小节**：本实现按“从该小节开头起生效”
 *   （古典/吉他谱通行做法，也是契约 R5 说“延续状态”而不是“延续到那一个音”）。
 *   Ruby/部分现代出版物只作用于被连的音；若要改成后者，只需把 R5 的种子从
 *   “小节开始”改成“仅终点音”。
 * - **多声部/多谱表是否共享状态**：契约 §5 明确状态按 `(小节, 八度, 音名)` 索引，
 *   三个键里没有声部和谱表，所以默认 [AccidentalScope.SHARED]（同小节同音名同八度
 *   的临时记号对所有声部生效）。这与通行版式规则一致（同一谱表上的临时记号对所有
 *   声部有效），也与“按声部独立”的实现不同；[AccidentalScope.PER_VOICE] 保留给
 *   需要另一种口径的场合，两种都有用例。
 * - **装饰音的临时记号是否延续**：本实现让装饰音参与状态机（装饰音通常先于主音、
 *   同一谱位），所以装饰音上的 ♯ 会延续到同小节后续同音名同八度的音。
 *   这是常见软件行为，但乐理教材口径不一。
 * - **拼写缺失的事件**（`step/octave/alter` 任一为 null，例如 MIDI 导入没有谱面拼写）
 *   不参与判定，单列在 [AccidentalResolution.unresolved_note_ids]；不猜、不补。
 *
 * ## 与契约的关系（重要）
 *
 * 契约 `Semantics` 目前**没有**返回“解析后的变音”的方法，`contract` 里也没有
 * `AlterSource` 这类类型。为了让本模块不越界暴露非契约 API，本类与
 * [ResolvedAlteration] / [AlterSource] 都是 `internal`；[ScoreValidator] 用它们做
 * 校验。校对界面需要这些数据时，应由契约升格（建议形状见 T-0102 的汇报），
 * 届时把这里的类型换成契约类型、其余逻辑不动。
 */
internal class AccidentalResolver(
    private val score: Score,
    private val scope: AccidentalScope = AccidentalScope.SHARED,
) {

    /** 有效调号：越界的 `fifths` 丢掉（`validate` 会报），同小节重复时取声明顺序第一个。 */
    private val keySignatures: List<KeySignature> = score.key_signatures
        .withIndex()
        .filter { (_, key) -> key.fifths in MIN_FIFTHS..MAX_FIFTHS }
        .sortedWith(compareBy({ it.value.measure_index }, { it.index }))
        .map { it.value }

    /** 每条延音链的链首（按书写顺序第一个），用于 R5 的跨小节种子。 */
    private val tieChainFirst: Map<String, Event> = score.measures
        .sortedBy { it.measure_index }
        .flatMap { orderedEventsOf(it) }
        .filter { it.tie != null }
        .groupBy { it.tie?.tie_group_id ?: "" }
        .mapValues { (_, members) -> members.first() }

    fun resolve(): AccidentalResolution {
        val alterations = ArrayList<ResolvedAlteration>()
        val unresolved = ArrayList<NoteId>()
        val alterByNoteId = HashMap<NoteId, Int>()

        for (measure in score.measures.sortedBy { it.measure_index }) {
            val fifths = fifthsAt(measure.measure_index)
            // 状态键 → (值, 来源, 来源 note_id)
            val state = LinkedHashMap<ScopeKey, AccidentalState>()
            seedTieCarryover(measure, state, alterByNoteId)

            for (event in orderedEventsOf(measure)) {
                // 休止符本来就没有音高，不算“拼写缺失”。
                if (event.is_rest) continue
                val step = event.step
                val octave = event.octave
                val written = event.alter
                if (step == null || octave == null || written == null) {
                    unresolved += event.note_id
                    continue
                }
                val keyAlter = keyAlterOf(step, fifths)
                val key = scopeKey(event, step, octave)
                val previous = state[key]
                val priorAlter = previous?.value ?: keyAlter
                val display = event.accidental_display
                val symbolAlter = display?.let(::absoluteAlterOf)

                val source: AlterSource
                val inheritedFrom: NoteId?
                val resolvedAlter: Int
                if (symbolAlter != null) {
                    // R4：临时记号是绝对 alter，直接覆盖状态。
                    resolvedAlter = symbolAlter
                    source = AlterSource.WRITTEN_ACCIDENTAL
                    inheritedFrom = null
                    state[key] = AccidentalState(
                        value = symbolAlter,
                        origin = AlterSource.WRITTEN_ACCIDENTAL,
                        originNoteId = event.note_id,
                    )
                } else if (previous != null) {
                    // R2/R3/R5：继承本小节状态（可能来自前面的临时记号，也可能是 tie 种下的）。
                    resolvedAlter = previous.value
                    source = when (previous.origin) {
                        AlterSource.TIE_CARRIED -> AlterSource.TIE_CARRIED
                        else -> AlterSource.INHERITED_IN_MEASURE
                    }
                    inheritedFrom = previous.originNoteId
                } else {
                    // R1：没有任何记号，取调号。
                    resolvedAlter = keyAlter
                    source = AlterSource.KEY_SIGNATURE
                    inheritedFrom = null
                }

                alterations += ResolvedAlteration(
                    note_id = event.note_id,
                    measure_index = measure.measure_index,
                    step = step,
                    octave = octave,
                    written_alter = written,
                    key_fifths = fifths,
                    key_alter = keyAlter,
                    prior_alter = priorAlter,
                    resolved_alter = resolvedAlter,
                    source = source,
                    accidental = display,
                    inherited_from = inheritedFrom,
                )
                alterByNoteId[event.note_id] = resolvedAlter
            }
        }

        return AccidentalResolution(
            alterations = alterations,
            unresolved_note_ids = unresolved,
        )
    }

    // ── R5：跨小节延音线 ────────────────────────────────────────────────────

    private fun seedTieCarryover(
        measure: Measure,
        state: MutableMap<ScopeKey, AccidentalState>,
        alterByNoteId: Map<NoteId, Int>,
    ) {
        for (event in orderedEventsOf(measure)) {
            val tie = event.tie ?: continue
            if (!tie.is_tie_stop) continue
            val step = event.step ?: continue
            val octave = event.octave ?: continue
            val first = tieChainFirst[tie.tie_group_id] ?: continue
            // 链首必须在小节更早的位置，否则不是“跨小节延续”。
            if (first.measure_index >= measure.measure_index) continue
            val carried = alterByNoteId[first.note_id] ?: continue
            val key = scopeKey(event, step, octave)
            if (state.containsKey(key)) continue
            state[key] = AccidentalState(
                value = carried,
                origin = AlterSource.TIE_CARRIED,
                originNoteId = first.note_id,
            )
        }
    }

    // ── 调号 ────────────────────────────────────────────────────────────────

    /** R1：该小节生效的调号五度圈位置。 */
    private fun fifthsAt(measureIndex: Int): Int =
        keySignatures.lastOrNull { it.measure_index <= measureIndex }?.fifths ?: 0

    /** 调号给某个音名的 alter。大调/小调共用同一组升降号，所以只看 `fifths`。 */
    private fun keyAlterOf(step: PitchStep, fifths: Int): Int = when {
        fifths > 0 && step in SHARP_ORDER.take(fifths) -> 1
        fifths < 0 && step in FLAT_ORDER.take(-fifths) -> -1
        else -> 0
    }

    // ── 事件顺序与状态键 ────────────────────────────────────────────────────

    /**
     * 小节内的解析顺序：`onset_tick → 装饰音优先 → 声部 → note_id`。
     *
     * 装饰音优先是因为装饰音在音乐上先于同 onset 的主音。同 onset、同音名、同八度
     * 的两个音按理不可能有不同 alter（真出现就是数据矛盾）；顺序取 `note_id` 只为确定性。
     */
    private fun orderedEventsOf(measure: Measure): List<Event> =
        measure.voices
            .flatMap { voice -> voice.events }
            .sortedWith(
                compareBy(
                    { it.onset_tick },
                    { if (it.is_grace) 0 else 1 },
                    { it.voice_index },
                    { it.note_id },
                ),
            )

    private fun scopeKey(event: Event, step: PitchStep, octave: Int): ScopeKey = ScopeKey(
        group = if (scope == AccidentalScope.SHARED) SHARED_GROUP else event.voice_index,
        octave = octave,
        step = step,
    )

    private data class ScopeKey(val group: Int, val octave: Int, val step: PitchStep)

    private data class AccidentalState(
        val value: Int,
        val origin: AlterSource,
        val originNoteId: NoteId?,
    )

    private companion object {
        const val MIN_FIFTHS: Int = -7
        const val MAX_FIFTHS: Int = 7
        const val SHARED_GROUP: Int = 0

        /** 升号出现顺序：F C G D A E B。 */
        val SHARP_ORDER: List<PitchStep> = listOf(
            PitchStep.F, PitchStep.C, PitchStep.G, PitchStep.D,
            PitchStep.A, PitchStep.E, PitchStep.B,
        )

        /** 降号出现顺序：B E A D G C F。 */
        val FLAT_ORDER: List<PitchStep> = listOf(
            PitchStep.B, PitchStep.E, PitchStep.A, PitchStep.D,
            PitchStep.G, PitchStep.C, PitchStep.F,
        )
    }
}

/** 状态共享口径；默认按契约 §5 的 `(小节, 八度, 音名)` 索引，即同小节所有声部共享。 */
internal enum class AccidentalScope {
    /** 契约口径：同小节、同音名、同八度共享，与声部/谱表无关。 */
    SHARED,

    /** 备选口径：再加上声部维度，各声部互不影响。 */
    PER_VOICE,
}

/** 一个音的最终 alter 是“谁”给的，校对界面据此显示来源。 */
internal enum class AlterSource(val wire: String) {
    /** R1：调号带来（含调号为 0 的自然音）。 */
    KEY_SIGNATURE("key_signature"),

    /** R4：本音自带的临时记号。 */
    WRITTEN_ACCIDENTAL("written_accidental"),

    /** R2/R3：同小节前面的临时记号延续过来。 */
    INHERITED_IN_MEASURE("inherited_in_measure"),

    /** R5：跨小节延音线带过来。 */
    TIE_CARRIED("tie_carried"),
}

/** 一个音的变音解析结果。 */
internal data class ResolvedAlteration(
    val note_id: NoteId,
    val measure_index: Int,
    val step: PitchStep,
    val octave: Int,
    /** 谱面书写（数据里）的 alter，即 `Event.alter`。 */
    val written_alter: Int,
    /** 该小节生效调号的 `fifths`。 */
    val key_fifths: Int,
    /** 调号给这个音名的 alter（R1）。 */
    val key_alter: Int,
    /** 套用本音自己的临时记号之前，作用域里的值。 */
    val prior_alter: Int,
    /** 按 R1–R5 解出的最终 alter。 */
    val resolved_alter: Int,
    val source: AlterSource,
    /** 本音书写的临时记号；无则为 null。 */
    val accidental: AccidentalDisplay?,
    /** [source] 为继承/延音线时的来源音。 */
    val inherited_from: NoteId?,
)

/** [AccidentalResolver.resolve] 的完整结果。 */
internal data class AccidentalResolution(
    /** 按书写顺序（小节升序、小节内 onset 升序）排列。 */
    val alterations: List<ResolvedAlteration>,
    /** 缺谱面拼写、无法判定的音（MIDI 导入常见）。 */
    val unresolved_note_ids: List<NoteId>,
)

/** 临时记号代表的**绝对** alter（R4：不是相对调号的增量）。 */
internal fun absoluteAlterOf(display: AccidentalDisplay): Int = when (display) {
    AccidentalDisplay.NATURAL -> 0
    AccidentalDisplay.SHARP -> 1
    AccidentalDisplay.FLAT -> -1
    AccidentalDisplay.DOUBLE_SHARP -> 2
    AccidentalDisplay.DOUBLE_FLAT -> -2
}
