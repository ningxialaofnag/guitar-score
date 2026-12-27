package com.guitarscore.core.semantic

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.Event
import com.guitarscore.contract.ExpandLoopException
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.PlaybackMapEntry
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.Tick
import com.guitarscore.contract.Volta

/**
 * 展开策略。只影响“反复/跳转怎么解释”，不影响 H3 的 4× 上限（那是契约，不是选项）。
 *
 * 唯一的可选项是 [repeatsAfterJump]：D.C./D.S. 之后是否还按反复记号再反复。
 * 默认 `false`，即古典记谱惯例“da capo 之后不再反复”。这条惯例在教材里很常见，
 * 但并非每份谱都遵守，所以留成显式选项；如果将来证明某类谱面必须反过来，
 * 改默认值即可，调用方无需改动。
 */
data class ExpansionOptions(
    val repeatsAfterJump: Boolean = false,
)

/**
 * 演奏顺序展开器。
 *
 * ## 跳转是全局的，不是每个声部各自一套
 *
 * `Repeat` / `Volta` / `Jump` 都挂在**小节坐标**（`measure_index`）上，而不是
 * “某声部的小节”。因此一次反复或一次 D.S. 同时作用于该小节的所有声部：三个声部
 * 一起回跳、一起进 Coda，任何时刻各声部的绝对时间轴完全相同。
 *
 * 反过来做（每个声部独立展开、各自维护跳转指针）会直接违反 F-02：同一线性序号
 * 在不同声部会指向不同的音乐时刻，全系统就没有唯一时间坐标了。因此本实现把
 * “小节播放序列”作为唯一的控制流，声部只是往这个序列里填事件。
 *
 * ## 线性序号（F-02）
 *
 * 输出给每个事件一个 0 起、无洞、无重复的 `linear_index`，它是全系统唯一时间
 * 坐标。**线性序号不是小节号**：
 * - 同一小节被反复时，它的每一次出现都有自己的线性序号（一遍 A 段 0–15，第二遍 16–31）；
 * - 同一 `note_id` 会在时间轴里出现多次（每遍一次），靠 `linear_index` 区分；
 * - 界面要显示“第几小节”只能用 `score_measure_index` / `Measure.number`。
 *
 * `pass_number` 定义为**这一遍的遍数**（1 起），口径写死在 [passNumberFor]：
 * 反复内取“奏响次数”与“反复迭代”的较大者；二房里取“奏响次数”与“最近一次反复
 * 遍数”的较大者（第二房只奏一次，但它属于反复的第二遍，报 1 会与
 * `Volta.pass_number` 自相矛盾）；其余取奏响次数。于是“第几遍”既不丢，也不会让
 * 反复结束后的小节凭空继承反复的遍数。
 *
 * ## 同一 tick 的稳定顺序
 *
 * 契约把“同一 tick 内顺序稳定”的写法交给构建方定义。本实现写死为：
 * `(onset_tick, voice_index, note_id)` 升序。即同一时刻先按声部号、再按 note_id。
 * 每个小节内部先按这个顺序排，跨小节则按播放顺序追加，所以输出天然按绝对 onset
 * 非降序。
 *
 * ## 一跳只在小节末尾发生
 *
 * D.C./D.S./To Coda/反复回跳都在**该小节的事件全部展开之后**执行，相当于“记号
 * 画在小节线上”。反复回跳优先于该小节上的 D.C./D.S.：先把反复走完，最后一次
 * 经过时才执行 D.C./D.S.。
 *
 * ## 死循环防护（H3）
 *
 * 上限 = `4 × 谱面 Event 总数`，硬编码，不是可调参数。展开过程中每追加一个事件
 * 前检查；超限立刻抛 [ExpandLoopException]，绝不返回半截时间轴。
 *
 * 另有一道**步数**保险：`4 × (事件总数 + 小节数) + 8`。它只用于“整段谱面没有
 * 事件、但跳转在两个空小节之间打转”这种事件计数永远不增长的情况；正常谱面远
 * 达不到这个步数。两道闸都抛同一个 [ExpandLoopException]（`limit` 仍是契约的
 * 4× 事件数），因此消费方只需要处理一种异常。
 *
 * ## 实现的记谱规则（拿不准的写在这里）
 *
 * 1. **To Coda 与 Fine 只在“已经 D.C./D.S. 跳过”的这一遍生效**。第一遍经过
 *    To Coda 不停（否则正常的 D.S. al Coda 会在第一次就跳进 Coda）；Fine 同理，
 *    第一遍经过 Fine 不终止。这是通行做法。
 * 2. **D.C./D.S. 每次到达都执行**，不做“只执行一次”的去重。谱面缺 Fine/Coda 的
 *    D.C. 会绕回自身，由 H3 抛异常（契约要求的 D.S. 自指样本正是这条路）。
 * 3. **D.C./D.S. 之后默认不再反复**（见 [ExpansionOptions.repeatsAfterJump]）。
 *    这一条是惯例而非硬规则，故可配置。
 * 4. **反复与一二房**：反复区间用 `Repeat.from/to`（闭区间）。二房既可能写在反复
 *    区间内部，也可能写在反复终点之后一位（MusicXML 常见的“一房结束处带 `:|`，
 *    二房接在后面”）。二房区域与所属反复的终点相接/越界时，跳过它等价于“到达
 *    反复终点”，本实现会据此走反复的回跳/退出判定。
 * 5. **`from > to`、目标越界、跳转目标为 null 的记号一律忽略**（不让坏数据挂死），
 *    由 `Semantics.validate` 报结构化问题。这样 expand 与 validate 的职责不重叠。
 * 6. **展开时间是重新累加的**：以“实际奏响的每个小节的 `duration_ticks`”累加
 *    绝对 onset，不沿用原始 `Measure.start_tick`（原谱时间在反复后已经不对了）。
 * 7. **延音线/连音线引用不重写**：`tie.tie_group_id`、`slur_ids`、`note_id` 原样
 *    保留；同一延音链在每一遍里各出现一次，靠 `linear_index` + `pass_number`
 *    区分是哪一遍。消费方判断“这一遍里是否连续”必须看线性序号，不能只看 group id。
 * 8. **`slur_kinds` 只给连音起点填**：种类在 `Score.slurs` 里，不在 `Event` 上，
 *    所以展开时按 `slur_id` 查表带出来（见 [slurKindsOf]）。终点事件的 `slur_kinds`
 *    保持空 map——契约写的是“空 map 表示该事件不是任何连音的起点”，填在终点会让
 *    消费方把终点误判成起点。节点的“我是某个连音的终点”这个事实仍由
 *    `source_event.slur_ids` 表达，两者不互相替代。
 */
internal class PlaybackExpander(
    private val score: Score,
    private val options: ExpansionOptions,
) {
    private val measures = score.measures
    private val measureCount = measures.size

    /** 谱面长度 = 所有声部的事件数之和（含休止、装饰音）；不是小节数。 */
    private val scoreEventCount: Int =
        measures.sumOf { measure -> measure.voices.sumOf { voice -> voice.events.size } }

    /** H3 契约上限：4 × 谱面事件总数。 */
    private val limit: Int = (scoreEventCount.toLong() * 4L)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()

    /** 空事件谱面的步数保险，防止在两个空小节之间打转。 */
    private val stepLimit: Long = 4L * (scoreEventCount.toLong() + measureCount.toLong()) + 8L

    private val repeatsByFrom: Map<Int, List<Repeat>> =
        score.playback_map.repeats.groupBy { it.from_measure_index }
    private val jumpsByFrom: Map<Int, List<Jump>> =
        score.playback_map.jumps.groupBy { it.from_measure_index }
    private val voltas: List<Volta> = score.playback_map.voltas

    /**
     * `slur_id → Slur` 索引，来自 `Score.slurs`。
     *
     * 为什么展开时就查表、而不是让消费方回查 `Score`：求解器（A1）的入口是
     * [LinearTimeline]，手里不一定有 `Score`，而同一个 `note_id` 在反复后会出现多遍，
     * 回查还得自己建 `note_id → Slur` 映射，容易漏。种类随线性事件一起带出去，
     * 消费方零成本。
     *
     * 重复的 `slur_id` 按出现顺序后者覆盖前者（与 `validate` 按 id 查事件的取法一致）；
     * 属于数据错误，由后续校验处理。
     */
    private val slurById: Map<String, Slur> =
        score.slurs.associateBy { slur -> slur.slur_id }

    /**
     * 会被当作 Fine 终止点的小节：`kind=fine` 记号所在小节，以及 D.C./D.S. 上
     * 声明的 `fine_measure_index`。二者取并集，导入器少写一种也能停下来。
     */
    private val fineMeasureIndices: Set<Int> =
        buildSet {
            score.playback_map.jumps.forEach { jump ->
                when (jump.kind) {
                    JumpKind.FINE -> add(jump.from_measure_index)
                    JumpKind.DC, JumpKind.DS -> jump.fine_measure_index?.let(::add)
                    else -> Unit
                }
            }
        }

    private val output = ArrayList<LinearEvent>()
    private val playbackMap = ArrayList<PlaybackMapEntry>()

    /** 实际演奏时间游标（tick）。 */
    private var cursor: Tick = 0L

    /** 所有已展开事件的最大结束时间；用于 total_ticks 兜底。 */
    private var maxEnd: Tick = 0L

    /** 每个小节已被奏响的次数（0 表示还没出现）。 */
    private val playCount = IntArray(measureCount)

    /** 当前处于其中的反复帧，按进入顺序；最后一个是内层。 */
    private val activeFrames = ArrayDeque<RepeatFrame>()

    /** 最近一个活跃反复帧的遍数；反复帧都退出后二房还要用它判定遍数。 */
    private var currentPass: Int = 1

    /** 最近的 D.C./D.S. 之后的整段“重现部”的原因，顺着顺序前进一直保留。 */
    private var sectionReason: JumpReason = JumpReason.NORMAL

    /** 是否已经执行过 D.C./D.S.；决定 Fine/To Coda 是否生效、反复是否还走。 */
    private var tookReplayJump: Boolean = false

    private var steps: Long = 0L

    fun expand(): LinearTimeline {
        checkPreconditions()
        if (measureCount == 0) {
            return LinearTimeline(
                version = CONTRACT_VERSION,
                score_revision = score.score_revision,
                events = emptyList(),
                playback_map = emptyList(),
                total_ticks = 0L,
            )
        }

        var position = 0
        var arrivalReason: JumpReason? = null

        while (position < measureCount) {
            steps++
            if (steps > stepLimit) {
                throw ExpandLoopException(limit = limit, observed = output.size, last_measure_index = position)
            }

            popFramesLeftBehind(position)
            enterRepeatsAt(position)

            val skip = skippedVolta(position)
            if (skip != null) {
                position = skip.position
                arrivalReason = skip.reason
                continue
            }

            val reason = reasonFor(position, arrivalReason)
            arrivalReason = null
            emitMeasure(position, reason)

            when (val outcome = afterMeasure(position)) {
                is Outcome.GoTo -> {
                    position = outcome.position
                    arrivalReason = outcome.reason
                }
                Outcome.Terminate -> break
            }
        }

        return LinearTimeline(
            version = CONTRACT_VERSION,
            score_revision = score.score_revision,
            events = output,
            playback_map = playbackMap,
            total_ticks = maxOf(cursor, maxEnd),
        )
    }

    // ── 前置条件 ────────────────────────────────────────────────────────────

    private fun checkPreconditions() {
        measures.forEachIndexed { index, measure ->
            if (measure.measure_index != index) {
                throw ContractPreconditionException(
                    contract = "expand",
                    message = "score.measures[$index].measure_index=${measure.measure_index}；" +
                        "前置要求 measure_index 从 0 起连续递增",
                )
            }
        }
        for (measure in measures) {
            for (voice in measure.voices) {
                for (event in voice.events) {
                    if (event.measure_index != measure.measure_index) {
                        throw ContractPreconditionException(
                            contract = "expand",
                            message = "事件 ${event.note_id} 的 measure_index=${event.measure_index}，" +
                                "与外层小节 ${measure.measure_index} 不一致",
                        )
                    }
                }
            }
        }
    }

    // ── 控制流 ──────────────────────────────────────────────────────────────

    /** 已经越过的反复帧直接丢弃；正常走到 `to` 时由 [afterMeasure] 处理。 */
    private fun popFramesLeftBehind(position: Int) {
        while (activeFrames.isNotEmpty() && activeFrames.last().repeat.to_measure_index < position) {
            activeFrames.removeLast()
        }
    }

    private fun enterRepeatsAt(position: Int) {
        val starts = repeatsByFrom[position] ?: return
        // 同一位置可能有嵌套反复；外层（to 更大）先入栈，内层最后入栈。
        for (repeat in starts.sortedByDescending { it.to_measure_index }) {
            if (activeFrames.any { it.repeat == repeat }) continue
            val effectiveTimes = if (repeatsEnabled()) repeat.times.coerceAtLeast(1) else 1
            activeFrames.addLast(RepeatFrame(repeat, iteration = 1, times = effectiveTimes))
            currentPass = 1
        }
    }

    /**
     * 当前小节落在某个二房内、而本遍不该走这一房时，返回跳过后的位置。
     *
     * 二房与所属反复终点相接（或越过终点）是“第二房接在反复终点之后”的常见记法；
     * 此时跳过二房等价于走到了反复终点，必须先做反复的回跳/退出判定，而不是直接
     * 落到二房后面——否则反复永远不会回跳。
     */
    private fun skippedVolta(position: Int): Skip? {
        val volta = voltaAt(position) ?: return null
        if (volta.pass_number == passFor(position)) return null

        val owner = ownerRepeatOf(volta)
        if (owner != null && volta.to_measure_index >= owner.repeat.to_measure_index) {
            if (repeatsEnabled() && owner.iteration < owner.times) {
                owner.iteration++
                currentPass = owner.iteration
                return Skip(owner.repeat.from_measure_index, JumpReason.REPEAT_START)
            }
            activeFrames.remove(owner)
        }
        return Skip(volta.to_measure_index + 1, null)
    }

    /** 覆盖该小节的第一条二房记法；重叠二房属非法数据，由 validate 报错。 */
    private fun voltaAt(position: Int): Volta? =
        voltas.firstOrNull { position >= it.from_measure_index && position <= it.to_measure_index }

    /** 二房归属的反复：包住二房起点、且最内层的那个反复帧。 */
    private fun ownerRepeatOf(volta: Volta): RepeatFrame? =
        activeFrames.lastOrNull { it.repeat.from_measure_index <= volta.from_measure_index }

    /** 本遍的遍数：优先取包住该小节的反复帧，否则用最近一次的遍数。 */
    private fun passFor(position: Int): Int =
        activeFrames
            .lastOrNull { position >= it.repeat.from_measure_index && position <= it.repeat.to_measure_index }
            ?.iteration
            ?: currentPass

    private fun repeatsEnabled(): Boolean = options.repeatsAfterJump || !tookReplayJump

    private fun inReplaySection(): Boolean =
        sectionReason == JumpReason.DC || sectionReason == JumpReason.DS

    private fun reasonFor(position: Int, arrival: JumpReason?): JumpReason {
        // 优先级写死：fine > volta > 到达原因（repeat_start/dc/ds/coda）> repeat_end > 整段原因。
        if (inReplaySection() && position in fineMeasureIndices) return JumpReason.FINE
        if (voltaAt(position) != null) return JumpReason.VOLTA

        if (arrival != null && arrival != JumpReason.NORMAL) return arrival

        val ending = activeFrames.lastOrNull { it.repeat.to_measure_index == position }
        if (ending != null && ending.times > 1 && ending.iteration >= ending.times) {
            return JumpReason.REPEAT_END
        }
        return sectionReason
    }

    private fun afterMeasure(position: Int): Outcome {
        // 1) 反复终点：先把反复走完（内层优先），再考虑该小节上的跳转记号。
        while (true) {
            val frame = activeFrames.lastOrNull { it.repeat.to_measure_index == position } ?: break
            if (repeatsEnabled() && frame.iteration < frame.times) {
                frame.iteration++
                currentPass = frame.iteration
                return Outcome.GoTo(frame.repeat.from_measure_index, JumpReason.REPEAT_START)
            }
            activeFrames.remove(frame)
        }

        // 2) Fine 终止：只要本小节是终止点（kind=fine 记号或 D.C./D.S. 上声明的
        //    fine_measure_index），且已经在重现部里，就在奏完本小节后停下。
        if (inReplaySection() && position in fineMeasureIndices) return Outcome.Terminate

        // 3) 该小节线上的跳转记号；按 playback_map.jumps 的给定顺序取第一个可执行的。
        for (jump in jumpsByFrom[position].orEmpty()) {
            when (jump.kind) {
                JumpKind.DC, JumpKind.DS -> {
                    val target = jump.target_measure_index ?: continue
                    if (target !in 0 until measureCount) continue
                    activeFrames.clear()
                    tookReplayJump = true
                    sectionReason = if (jump.kind == JumpKind.DC) JumpReason.DC else JumpReason.DS
                    return Outcome.GoTo(target, sectionReason)
                }

                JumpKind.TO_CODA -> {
                    // To Coda 只在 D.C./D.S. 之后的这一遍生效。
                    if (!inReplaySection()) continue
                    val target = jump.target_measure_index ?: jump.coda_measure_index ?: continue
                    if (target !in 0 until measureCount) continue
                    sectionReason = JumpReason.CODA
                    return Outcome.GoTo(target, JumpReason.CODA)
                }

                JumpKind.FINE -> {
                    // 只有在重现部里到达 Fine 才终止。
                    if (inReplaySection()) return Outcome.Terminate
                    continue
                }

                // Coda 记号只是“Coda 从这里开始”的定位标记，本身不产生跳转。
                JumpKind.CODA -> continue
            }
        }

        return Outcome.GoTo(position + 1, null)
    }

    // ── 事件输出 ────────────────────────────────────────────────────────────

    private fun emitMeasure(position: Int, reason: JumpReason) {
        val measure = measures[position]
        val pass = passNumberFor(position)

        val scheduled = ArrayList<Event>(
            measure.voices.sumOf { it.events.size },
        )
        for (voice in measure.voices) scheduled.addAll(voice.events)
        scheduled.sortWith(EVENT_ORDER)

        var contentEnd: Tick = 0L
        for (event in scheduled) {
            if (output.size >= limit) {
                throw ExpandLoopException(
                    limit = limit,
                    observed = output.size + 1,
                    last_measure_index = position,
                )
            }
            val onset = cursor + event.onset_tick
            val linearIndex = output.size
            output.add(
                LinearEvent(
                    linear_index = linearIndex,
                    note_id = event.note_id,
                    score_measure_index = position,
                    voice_index = event.voice_index,
                    pass_number = pass,
                    jump_reason = reason,
                    onset_tick = onset,
                    duration_tick = event.duration_tick,
                    pitch_midi = event.pitch_midi,
                    is_rest = event.is_rest,
                    slur_kinds = slurKindsOf(event),
                    source_event = event,
                ),
            )
            playbackMap.add(
                PlaybackMapEntry(
                    linear_index = linearIndex,
                    score_measure_index = position,
                    pass_number = pass,
                    jump_reason = reason,
                ),
            )
            maxEnd = maxOf(maxEnd, onset + event.duration_tick)
            contentEnd = maxOf(contentEnd, event.onset_tick + event.duration_tick)
        }

        playCount[position] = playCount[position] + 1
        // 小节时值优先；若事件越界（坏数据），按实际内容推进，避免下一小节被盖住。
        cursor += maxOf(measure.duration_ticks, contentEnd)
    }

    /**
     * 本小节这次奏响属于第几遍（1 起）。
     *
     * 三种口径的取舍：
     * - 在反复帧内：取“奏响次数”与“反复迭代”的较大者。正常反复两者相等；被 D.C.
     *   重奏时奏响次数更大；同一遍里只出现一次的小节取奏响次数。
     * - 在二房里：取“奏响次数”与“最近一次反复遍数”的较大者。第二房往往只奏一次，
     *   但它属于反复的第二遍，报 1 会与 `Volta.pass_number` 自相矛盾。
     * - 其他：奏响次数。反复结束之后的小节第一次出现就是 1，不会继承反复的 2。
     *
     * 嵌套反复时奏响次数占优：内层某小节被外层带着走 4 次，就是 1/2/3/4，而不是
     * 1/2/1/2——后者会让两次不同出现都自称“第 1 遍”。
     */
    private fun passNumberFor(position: Int): Int {
        val count = playCount[position] + 1
        val frame = activeFrames.lastOrNull {
            position >= it.repeat.from_measure_index && position <= it.repeat.to_measure_index
        }
        if (frame != null) return maxOf(count, frame.iteration)
        if (voltaAt(position) != null) return maxOf(count, currentPass)
        return count
    }

    /**
     * 本事件作为**连音起点**时要带出的 `slur_id → 种类`。
     *
     * 规则（契约 `LinearEvent.slur_kinds`）：
     * - 键必须取自本事件自己的 `slur_ids`；
     * - 只有 `Slur.from_note_id` 就是本事件的才填——空 map 的语义是“不是任何连音的
     *   起点”，把终点也填上会让消费方把终点误判成起点；
     * - 查不到种类的 id（悬挂引用：`slur_ids` 里有、`Score.slurs` 里没有）不填，
     *   因为实在没有种类可给；这类数据由 `validate` 的 `SLUR_NOT_DECLARED` 报错，
     *   本方法**不静默改写** `source_event.slur_ids`，原始的引用原样留在事件上。
     *
     * 每遍奏响都会走一遍 `emitMeasure`，所以反复时同一 `note_id` 的每一遍都各自填一份
     * （不是只在第一遍填）——这是“同一 `note_id` 多遍出现”口径下的正确行为。
     */
    private fun slurKindsOf(event: Event): Map<String, SlurKind> {
        if (event.slur_ids.isEmpty() || slurById.isEmpty()) return emptyMap()
        var kinds: MutableMap<String, SlurKind>? = null
        for (slurId in event.slur_ids) {
            val slur = slurById[slurId] ?: continue
            if (slur.from_note_id != event.note_id) continue
            val map = kinds ?: LinkedHashMap<String, SlurKind>(event.slur_ids.size).also { kinds = it }
            map[slurId] = slur.kind
        }
        return kinds ?: emptyMap()
    }

    private data class RepeatFrame(
        val repeat: Repeat,
        var iteration: Int,
        val times: Int,
    )

    private class Skip(val position: Int, val reason: JumpReason?)

    private sealed interface Outcome {
        data class GoTo(val position: Int, val reason: JumpReason?) : Outcome
        data object Terminate : Outcome
    }

    private companion object {
        /** 契约允许的同 tick 顺序：先 onset，再声部号，再 note_id。 */
        val EVENT_ORDER: Comparator<Event> =
            compareBy<Event>({ it.onset_tick }, { it.voice_index }, { it.note_id })
    }
}
