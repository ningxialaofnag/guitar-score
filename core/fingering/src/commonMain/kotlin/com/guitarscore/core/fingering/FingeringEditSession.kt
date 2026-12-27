package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.core.model.Pitch

/**
 * 用户手动改一个音的指法（T-0305 的数据面）。
 *
 * 用**弦号 + 品位 + 左手手指**表达，而不是「换到第几条候选」：用户是在谱面上指着某个音
 * 说「这个音我要用 3 弦 5 品、无名指」，不是在挑选求解器的整体方案。
 *
 * @property noteId 要改的音（契约 `note_id`）。
 * @property stringNumber 目标弦号 1..6（1 = 最细弦）。
 * @property fret 目标品位 0..19；0 表示空弦。
 * @property leftFinger 目标左手手指；空弦必须为 null。
 */
data class FingeringEdit(
    val noteId: String,
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: LeftFinger?,
)

/**
 * 编辑被拒的稳定原因码。UI 按 [code] 本地化文案，测试按枚举断言，**不解析消息字符串**。
 *
 * @property code 写进日志与界面提示的稳定标识。
 */
enum class EditRejection(val code: String) {
    /** `note_id` 不在时间轴里。 */
    UNKNOWN_NOTE("UNKNOWN_NOTE"),

    /** 目标是休止符，没有指法可改。 */
    NOTE_IS_REST("NOTE_IS_REST"),

    /** 空弦却给了左手手指，或按弦却没给手指（契约 `left_finger` 语义）。 */
    OPEN_STRING_FINGER("OPEN_STRING_FINGER"),

    /** 该弦该品超出可发声音域（指板表给不出候选）。 */
    UNPLAYABLE_POSITION("UNPLAYABLE_POSITION"),

    /** 该弦该品发的不是这个音高——改了就是弹错音。 */
    WRONG_PITCH("WRONG_PITCH"),

    /** 与同一和弦里其它音物理冲突（同弦两个落位、一根手指两个品、手指与品位不同序、把位冲突）。 */
    SHAPE_CONFLICT("SHAPE_CONFLICT"),

    /** 弦号/品位越界（不是「不可达」，是调用方给错了值）。 */
    OUT_OF_RANGE("OUT_OF_RANGE"),
}

/**
 * 一次编辑的结果。
 *
 * 刻意用 sealed 而不是「返回新结果 + 另开一个错误字段」：被拒时**不产出**新结果，
 * 调用方不可能顺手把非法指法用上去。
 */
sealed interface EditOutcome {

    /**
     * 接受：指法已生效，[result] 是重算后的完整结果。
     *
     * @property result 新的 [FingeringResult]；被编辑的音逐字段等于用户要求的值。
     * @property neighborsRecomputed 窗口内是否真的有其它的音被重算。false 表示这次只钉住了
     *   被编辑的音、其余保持原样——通常意味着用户改出的把位与邻音的换把时间冲突。
     */
    data class Applied(val result: FingeringResult, val neighborsRecomputed: Boolean) : EditOutcome

    /**
     * 拒绝：指法未生效，会话状态保持不变。
     *
     * @property rejection 稳定原因码。
     * @property message 给人看的原因，含具体弦品/音名/冲突描述。
     */
    data class Rejected(val rejection: EditRejection, val message: String) : EditOutcome
}

/**
 * 可选项：某个音在当前和弦上下文里**物理可行**的一种指法。
 *
 * 「可行」= 音高对、与同和弦其它音不冲突（[FingeringEditSession.optionsFor] 逐项用
 * [HandShape] 的不变式验过）。UI 直接把它渲染成候选列表，不需要自己再判一遍。
 *
 * @property stringNumber 弦号 1..6。
 * @property fret 品位 0..19。
 * @property leftFinger 左手手指；空弦为 null。
 * @property pitchName 该位置的发声音名，供界面显示（便于确认没弹错八度）。
 * @property isCurrent 是否就是当前采用的指法。
 */
data class FingeringOption(
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: LeftFinger?,
    val pitchName: String,
    val isCurrent: Boolean,
)

/**
 * 指法编辑会话（T-0305）：把「用户改一个音」变成一次**受约束的局部重算**。
 *
 * ## 为什么需要这一层
 *
 * 引擎（[FingeringSolverImpl.resolveLocal]）已经能「固定若干音、重算一个窗口」，但它
 * 只接受 `prev` 结果 + `dirty` 下标：它不知道「用户刚刚把第 7 个音改成了 3 弦 5 品」。
 * 直接调它会得到两种都不能接受的行为：
 *
 * - 不把改动写回 `prev`：重算把它冲掉（违反卡上的「重算不覆盖」）；
 * - 把改动写回 `prev` 但不标记 `user_modified`：改动没被当成锁，下一次重算照样冲掉。
 *
 * 本类负责：**校验 → 写回并标记 user_modified → 以该音为 dirty 调局部重算 → 复核**。
 *
 * ## 锁定语义（契约 H4）
 *
 * | 状态 | 来源 | 重算时 | 能否单独解除 |
 * |---|---|---|---|
 * | 显式锁定 | [lock] | 逐字段不变 | [unlock] |
 * | 用户改过 | [apply] 成功 | 逐字段不变 | [unlock]（同时清掉 `user_modified`） |
 *
 * 两者都会进 `result.locked_note_ids`。**含锁定音的事件整和弦冻结**——这是引擎比契约更
 * 保守的策略（同一和弦共享一只手，单独改同和弦其它音的手指很可能连带改掉锁定音的
 * `position`），选它是因为只有这样才能无条件保证「逐字段不变」。
 *
 * ## 代价字段会过期（必须知道）
 *
 * 被编辑的音冻结后，它的 `cost_breakdown` / `total_cost` 仍是**改动前**那套事件代价：
 * 一次编辑只重算了邻音的转移代价，不会重算「锁定和弦自身的形状代价与进入它的换把代价」。
 * 冻结和弦的代价同样如此。所以编辑后的结果**只可用于显示指法，不可用于黄金集打分**
 * （打分必须从 `solve` 重新开始）。宁可留着旧数字也不编一个假的：界面若显示代价，
 * 请同时显示「已手动编辑」。
 *
 * ## 失败与回退
 *
 * 契约的 `resolveLocal` 没有 `unsolvable` 出口，所以：
 * - 编辑**本身非法**（音高不对、同和弦冲突）→ [EditOutcome.Rejected]，不落地；
 * - 编辑合法但与邻音换把冲突 → 邻音保持原值，编辑照常生效，
 *   [EditOutcome.Applied.neighborsRecomputed] = false。
 *
 * @property timeline 时间轴；必须与 `current` 的 `timeline_revision` 一致。
 * @property solver 求解器（注入便于测试与复用规则快照）。
 * @property candidateEnumerator 候选枚举器；用于校验「这个弦品是不是这个音高」。
 */
class FingeringEditSession(
    val timeline: LinearTimeline,
    initial: FingeringResult,
    private val solver: FingeringSolverImpl = FingeringSolverImpl(),
    private val candidateEnumerator: FretCandidateEnumerator = FretCandidateEnumerator(),
) {

    init {
        require(initial.timeline_revision == timeline.score_revision) {
            "初始结果属于修订 ${initial.timeline_revision}，时间轴是 ${timeline.score_revision}"
        }
        require(timeline.events.isNotEmpty()) { "空时间轴没有可编辑的音" }
    }

    /**
     * R138 / A-B01：这份起始结果是否缺了少数音（通常来自整本 OMR 兜底跳过）。
     *
     * 缺音时仍允许编辑已有 assignment 的音；但 [apply] 不调用核心 `resolveLocal`：
     * 后者按契约要求 prev 对每个发声事件都有 assignment，不能拿不完整的结果冒充完整解。
     * 这时只把被选中的音合法地换成同 onset 手型里的新弦品并加入锁定集合；邻音保持原样，
     * `neighborsRecomputed=false` 会如实说明没做过局部重算。被跳过的音没有 assignment，
     * 不在可编辑行中，仍由阅读页顶部「N 个音暂时排不出指法」提示交代。
     */
    val isPartial: Boolean = initial.candidates.firstOrNull()?.let { solution ->
        val assigned = solution.assignments.map { it.linear_index }.toHashSet()
        timeline.events.any { event ->
            event.linear_index !in assigned &&
                event.pitch_midi != null &&
                !event.is_rest &&
                !event.isPureTieStop()
        }
    } ?: false

    /** 当前结果（最近一次接受后的状态）。 */
    var current: FingeringResult = initial
        private set

    /** 显式锁定的音（不含用户改过的隐式锁）。 */
    var explicitLocks: Set<String> = initial.locked_note_ids
        private set

    /** 生效中的全部锁：显式锁 ∪ 用户改过的音（读自 [current]）。 */
    val effectiveLocks: Set<String> get() = current.locked_note_ids

    private val eventsByNoteId: Map<String, LinearEvent> =
        timeline.events.associateBy { it.note_id }

    /**
     * 主候选的逐音 assignment（UI 渲染用）；无候选时为空。
     *
     * 反复谱里同一 `note_id` 在每个线性出现位置上各有一条 assignment（H-32 要求它们
     * 指法一致）。这里按 `note_id` 取代表值，供界面「这个音现在怎么按」使用；需要
     * 区分两遍时必须按 `linear_index` 查 `current.candidates[].assignments`。
     */
    fun assignments(): Map<String, FingeringAssignment> =
        current.candidates.firstOrNull()?.assignments?.associateBy { it.note_id } ?: emptyMap()

    /** 取一个音当前的 assignment；没有则 null。 */
    fun assignmentFor(noteId: String): FingeringAssignment? = assignments()[noteId]

    /** 该音是否被锁（显式或用户改过）。 */
    fun isLocked(noteId: String): Boolean = noteId in effectiveLocks

    /**
     * R108：人工点选一个音的右手手指（p / i / m / a）。
     *
     * 右手是左手求解后的独立后置步骤，不改变弦、品、左手与把位；仍把这个音标成
     * [FingeringAssignment.user_modified] 并加入生效锁，后续改别的音或整段重算
     * 都不会把用户点过的右手字母又换成自动分配。解开锁定后恢复为可重算。
     *
     * 只能改本来就有右手字母的 assignment。延音终点、连音目标等没有 assignment
     * 或 `right_finger == null` 的音不在此处改；非法字母、未知音、同一个手指或
     * 无变化的请求返回 false，当前结果一个字都不动。
     */
    fun applyRightFinger(noteId: String, finger: String): Boolean {
        if (finger !in RIGHT_HAND_FINGERS) return false
        val assignment = assignmentFor(noteId) ?: return false
        val currentFinger = assignment.right_finger ?: return false
        if (currentFinger == finger) return false
        current = current.copy(
            locked_note_ids = current.locked_note_ids + noteId,
            candidates = current.candidates.map { candidate ->
                candidate.copy(
                    assignments = candidate.assignments.map { item ->
                        if (item.note_id == noteId) {
                            item.copy(
                                right_finger = finger,
                                user_modified = true,
                            )
                        } else {
                            item
                        }
                    },
                )
            },
        )
        return true
    }

    /**
     * 显式锁定一个音。
     *
     * 锁定只影响**后续**重算；不改变它当前的指法，也不触发重算（省一次求解）。
     *
     * @return 加了锁的结果（与 [current] 相比只多一个 `locked_note_ids` 元素）。
     * @throws IllegalArgumentException `noteId` 不在时间轴里。
     */
    fun lock(noteId: String): FingeringResult {
        require(noteId in eventsByNoteId) { "未知的音：$noteId" }
        if (noteId in explicitLocks) return current
        explicitLocks = explicitLocks + noteId
        current = current.copy(locked_note_ids = current.locked_note_ids + noteId)
        return current
    }

    /**
     * 解除锁定：同时清掉显式锁与 `user_modified`。
     *
     * 解除后这个音就交给求解器了——下一次 [reSolveAll] 或邻音编辑的局部重算可能改掉它。
     * 这正是「锁定」有意义的证据：不解除时它一个字都不会变。
     *
     * @throws IllegalArgumentException `noteId` 不在时间轴里。
     */
    fun unlock(noteId: String): FingeringResult {
        require(noteId in eventsByNoteId) { "未知的音：$noteId" }
        if (noteId !in explicitLocks && !isLocked(noteId)) return current
        explicitLocks = explicitLocks - noteId
        current = current.copy(
            locked_note_ids = current.locked_note_ids - noteId,
            candidates = current.candidates.map { candidate ->
                candidate.copy(
                    assignments = candidate.assignments.map { assignment ->
                        if (assignment.note_id == noteId) {
                            assignment.copy(user_modified = false)
                        } else {
                            assignment
                        }
                    },
                )
            },
        )
        return current
    }

    /**
     * 应用一次用户编辑。
     *
     * 成功时 [current] 被替换；失败时 [current] 一个字段都不动。
     */
    fun apply(edit: FingeringEdit): EditOutcome {
        val event = eventsByNoteId[edit.noteId]
            ?: return EditOutcome.Rejected(EditRejection.UNKNOWN_NOTE, "时间轴里没有音 ${edit.noteId}")
        val pitch = event.pitch_midi
        if (event.is_rest || pitch == null) {
            return EditOutcome.Rejected(EditRejection.NOTE_IS_REST, "${edit.noteId} 是休止符")
        }
        if (edit.stringNumber !in 1..6) {
            return EditOutcome.Rejected(
                EditRejection.OUT_OF_RANGE,
                "弦号必须在 1..6，实际 ${edit.stringNumber}",
            )
        }
        if (edit.fret !in 0..19) {
            return EditOutcome.Rejected(EditRejection.OUT_OF_RANGE, "品位必须在 0..19，实际 ${edit.fret}")
        }
        if ((edit.fret == 0) != (edit.leftFinger == null)) {
            return EditOutcome.Rejected(
                EditRejection.OPEN_STRING_FINGER,
                if (edit.fret == 0) {
                    "空弦不能有左手手指（给的是 ${edit.leftFinger?.symbol}）"
                } else {
                    "${edit.fret} 品必须指定左手手指"
                },
            )
        }
        val candidate = candidateForEvent(event, edit.stringNumber, edit.fret)
            ?: return EditOutcome.Rejected(
                if (event.source_event.techniques?.harmonic != null) {
                    EditRejection.WRONG_PITCH
                } else {
                    EditRejection.UNPLAYABLE_POSITION
                },
                if (event.source_event.techniques?.harmonic != null) {
                    "${edit.stringNumber} 弦 ${edit.fret} 品不是这个泛音可用的触弦节点/按弦品"
                } else {
                    "${edit.stringNumber} 弦 ${edit.fret} 品超出可发声音域"
                },
            )
        // 路线 H-16：泛音候选的实际发声由触弦节点换算，不能直接拿 position 的按弦音高比较。
        if (candidate.soundingMidi != pitch) {
            return EditOutcome.Rejected(
                EditRejection.WRONG_PITCH,
                "${edit.stringNumber} 弦 ${edit.fret} 品发的是 ${Pitch(candidate.soundingMidi).fullName}，" +
                    "${edit.noteId} 要求 ${Pitch(pitch).fullName}",
            )
        }

        // 完整结果仍沿用原来的「同声部和弦」快速校验，随后交给 resolveLocal 做全曲权威校验。
        // 缺音会话没有 resolveLocal 兜底，必须在这里把同一 onset 的其它声部也纳入手型，
        // 否则可能把一个与另一声部冲突的按法写进当前结果。
        val check = validateChordShape(event, candidate, edit.leftFinger, allVoices = isPartial)
        val shape = check.shape
            ?: return EditOutcome.Rejected(
                EditRejection.SHAPE_CONFLICT,
                check.failure ?: "${edit.stringNumber} 弦 ${edit.fret} 品与同一和弦里的其它音冲突",
            )

        val beforeByLinear = current.candidates.firstOrNull()
            ?.assignments
            ?.associateBy { it.linear_index }
            ?: emptyMap()
        if (beforeByLinear[event.linear_index] == null) {
            return EditOutcome.Rejected(
                EditRejection.UNKNOWN_NOTE,
                "${edit.noteId} 在当前结果里没有 assignment",
            )
        }
        // 反复谱（H-32）：同一个 note_id 的每一遍都必须指向同一个新指法，但
        // linear_index / chord_id / 累计代价等身份字段要各自保留，不能拿编辑这一遍的
        // 那一条去覆盖别的遍——否则合并时每遍的 linear_index 会被压成一个。
        val stagedAssignment = withEditedNote(
            result = current,
            noteId = edit.noteId,
            stringNumber = edit.stringNumber,
            fret = edit.fret,
            leftFinger = edit.leftFinger?.number,
            position = shape.position,
        )
        // 手型是整只手共享的：同一和弦里其它音虽然弦品不变，但它们引用的 hand_shape_id /
        // position / barre_group_id 必须跟着换，否则一次编辑后同一和弦会显示两种手型。
        val staged = withChordMetadata(stagedAssignment, event, shape, allVoices = isPartial)

        if (isPartial) {
            // A-B01 / R138：74 音缺 assignment 的整本不能走 resolveLocal（它要求完整的
            // prev）。这里只做合法的「钉住被改音」：候选已通过完整同 onset 手型校验，
            // 其余音逐字段不动；neighborsRecomputed=false 会如实写回回执。
            val updated = staged.copy(
                locked_note_ids = staged.locked_note_ids + edit.noteId,
            )
            current = updated
            return EditOutcome.Applied(updated, neighborsRecomputed = false)
        }

        val result = solver.resolveLocal(timeline, staged, listOf(event.linear_index))
        val after = result.candidates.firstOrNull()
            ?.assignments
            ?.associateBy { it.linear_index }
            ?: return EditOutcome.Rejected(
                EditRejection.SHAPE_CONFLICT,
                "局部重算没有返回候选，编辑未生效",
            )
        val kept = after[event.linear_index]
            ?: return EditOutcome.Rejected(
                EditRejection.UNKNOWN_NOTE,
                "局部重算丢了音 ${edit.noteId}（linear ${event.linear_index}），编辑未生效",
            )
        // 自查：冻结段必须原样保留用户值。走到这里说明引擎与「整和弦冻结」口径不一致，
        // 属于实现缺陷而不是用户输入问题，所以用 check 而不是 Rejected。
        check(
            kept.string_id == edit.stringNumber &&
                kept.fret == edit.fret &&
                kept.left_finger == edit.leftFinger?.number,
        ) {
            "局部重算覆盖了用户编辑：要求 ${edit.stringNumber} 弦 ${edit.fret} 品 " +
                "${edit.leftFinger?.number}，得到 ${kept.string_id} 弦 ${kept.fret} 品 " +
                "${kept.left_finger}"
        }

        val neighborsChanged = after.any { (linearIndex, value) ->
            linearIndex != event.linear_index && beforeByLinear[linearIndex] != value
        }
        current = result
        return EditOutcome.Applied(result, neighborsRecomputed = neighborsChanged)
    }

    /**
     * 整段重算：不改变锁，把**所有没被锁住的音**重新解一遍。
     *
     * 实现上用 `resolveLocal` 覆盖全部事件下标，而不是再调 `solve`：`solve` 的锁定值
     * 取自时间轴的**导入原值**，用户手动改出来的指法在时间轴里根本不存在，走 `solve`
     * 会把用户改动判成「锁不住」（契约 H4 的整体失败）。这里沿用的是「以当前结果为
     * prev 的局部重算」，锁定值与用户改动都在 prev 里，不会丢。
     *
     * 冻结事件（含锁定音的和弦）逐字段不变；其余事件按窗口重解。窗口受
     * `resolveLocal` 的口径约束（dirty 的谱面小节 ±2），本方法传入全部事件下标，
     * 于是窗口覆盖全曲。
     */
    fun reSolveAll(): FingeringResult {
        // 缺音结果没有完整的 prev，不能拿它当整曲局部重算的基线（resolveLocal 会拒绝）。
        // 产品里的「恢复自动指法」重新建会话，不靠本函数；这里保持当前已确认的结果。
        if (isPartial) return current
        val indices = timeline.events
            .filter { !it.is_rest && it.pitch_midi != null }
            .map { it.linear_index }
        if (indices.isEmpty() || current.candidates.isEmpty()) return current
        current = solver.resolveLocal(timeline, current, indices)
        return current
    }

    /**
     * 枚举某个音在当前和弦上下文里可行的指法，供界面选择。
     *
     * 判定口径与 [apply] 完全一致（同一个 [validateChordShape]）：列表里出现的一定能改上去，
     * 能改上去的一定在列表里——不会出现「界面给得出、点了被拒」。
     *
     * 顺序确定：弦号 1→6、同弦品位升序（枚举器口径），同位置内手指 1→4；
     * 空弦只有一项（手指为 null）。
     */
    fun optionsFor(noteId: String): List<FingeringOption> {
        val event = eventsByNoteId[noteId] ?: return emptyList()
        val pitch = event.pitch_midi ?: return emptyList()
        if (event.is_rest) return emptyList()
        val currentAssignment = assignmentFor(noteId)
        val options = ArrayList<FingeringOption>()
        for (candidate in HarmonicCandidates.candidatesFor(
            candidateEnumerator,
            fingeringNoteOf(event, pitch),
        )) {
            if (candidate.isOpen) {
                if (validateChordShape(event, candidate, null).shape != null) {
                    options += FingeringOption(
                        stringNumber = candidate.stringNumber,
                        fret = candidate.fret,
                        leftFinger = null,
                        pitchName = Pitch(candidate.soundingMidi).fullName,
                        isCurrent = currentAssignment.matches(candidate, null),
                    )
                }
                continue
            }
            for (finger in LeftFinger.entries) {
                if (validateChordShape(event, candidate, finger).shape == null) continue
                options += FingeringOption(
                    stringNumber = candidate.stringNumber,
                    fret = candidate.fret,
                    leftFinger = finger,
                    pitchName = Pitch(candidate.soundingMidi).fullName,
                    isCurrent = currentAssignment.matches(candidate, finger),
                )
            }
        }
        return options
    }

    // ── 内部 ──────────────────────────────────────────────────────────────

    /** 手型校验结果：通过时 [shape] 非空，冲突时 [shape] 为 null 且 [failure] 是原因。 */
    private class ChordShapeCheck(val shape: HandShape?, val failure: String?)

    /**
     * 路线 H-16：取得一个事件在指定弦/品上的候选。
     *
     * 普通音走 [FretCandidateEnumerator.candidateAt]；泛音必须属于该事件自己的
     * 泛音候选集合（自然泛音在节点、人工泛音在左手按弦品），不能任选普通按法。
     */
    private fun candidateForEvent(
        event: LinearEvent,
        stringNumber: Int,
        fret: Int,
    ): FretCandidate? {
        val pitch = event.pitch_midi ?: return null
        if (event.source_event.techniques?.harmonic == null) {
            return try {
                candidateEnumerator.candidateAt(stringNumber, fret)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return HarmonicCandidates.candidatesFor(
            candidateEnumerator,
            fingeringNoteOf(event, pitch),
        ).firstOrNull { it.stringNumber == stringNumber && it.fret == fret }
    }

    /** 把一个线性事件转成引擎候选需要的 [FingeringNote]（含 H-15/H-16 信息）。 */
    private fun fingeringNoteOf(event: LinearEvent, pitch: Int): FingeringNote {
        val source = event.source_event
        return FingeringNote(
            noteId = event.note_id,
            linearIndex = event.linear_index,
            midi = pitch,
            vibrato = source.techniques?.vibrato != null,
            harmonic = HarmonicCandidates.normalize(
                harmonic = source.techniques?.harmonic,
                sourceFret = source.fret,
                sourceString = source.string_id,
                soundingMidi = pitch,
                openMidiOf = { stringNumber ->
                    candidateEnumerator.table.position(stringNumber, 0).midi
                },
            ),
        )
    }

    /**
     * 把「被编辑的落位 + 同和弦其它音的当前落位」拼成一个手型，用 [HandShape] 的不变式
     * 做物理校验。
     *
     * 复用 [HandShape] 而不是在这里重写一遍规则，是为了避免「校验说可以、求解器说不可行」
     * 两套口径——求解器内部正是用同一个构造器判的。
     */
    private fun validateChordShape(
        event: LinearEvent,
        candidate: FretCandidate,
        finger: LeftFinger?,
        allVoices: Boolean = false,
    ): ChordShapeCheck {
        val mates = chordMatesOf(event, allVoices)
        val placements = ArrayList<FingerPlacement>(mates.size)
        var assignedIndex = 0
        for (mate in mates) {
            val isEdited = mate.note_id == event.note_id
            val placement = if (isEdited) {
                FingerPlacement(assignedIndex, candidate, finger)
            } else {
                val assignment = assignmentFor(mate.note_id)
                    ?: return ChordShapeCheck(null, "${mate.note_id} 在当前结果里没有 assignment")
                val matePitch = mate.pitch_midi
                    ?: return ChordShapeCheck(null, "${mate.note_id} 没有音高")
                val mateCandidate = candidateForEvent(mate, assignment.string_id, assignment.fret)
                    ?: return ChordShapeCheck(null, "${mate.note_id} 的指法不可达")
                if (mateCandidate.soundingMidi != matePitch) {
                    return ChordShapeCheck(null, "${mate.note_id} 的指法音高与谱面不一致")
                }
                val mateFinger = assignment.left_finger?.let { LeftFinger.ofNumber(it) }
                FingerPlacement(assignedIndex, mateCandidate, mateFinger)
            }
            placements += placement
            assignedIndex++
        }
        return try {
            ChordShapeCheck(HandShape(placements), null)
        } catch (error: IllegalArgumentException) {
            ChordShapeCheck(null, error.message ?: "手型不成立")
        }
    }

    /** 同一次发声里除休止符外的所有事件（按 linear_index 升序）。 */
    private fun chordMatesOf(event: LinearEvent, allVoices: Boolean = false): List<LinearEvent> =
        timeline.events
        .filter {
            !it.is_rest &&
                it.pitch_midi != null &&
                !it.isPureTieStop() &&
                it.onset_tick == event.onset_tick &&
                it.score_measure_index == event.score_measure_index &&
                (allVoices || it.voice_index == event.voice_index)
        }
        .sortedBy { it.linear_index }

    private fun barreIdFor(shape: HandShape, stringNumber: Int, fret: Int): String? {
        val barre = shape.barre ?: return null
        return if (barre.fret == fret && barre.covers(stringNumber)) barre.signature else null
    }

    /** 把同一个 `note_id` 的所有出现（反复的每一遍）都改成新指法，各自保留线性身份字段。 */
    private fun withEditedNote(
        result: FingeringResult,
        noteId: String,
        stringNumber: Int,
        fret: Int,
        leftFinger: Int?,
        position: Int,
    ): FingeringResult = result.copy(
        candidates = result.candidates.map { candidate ->
            candidate.copy(
                assignments = candidate.assignments.map { assignment ->
                    if (assignment.note_id != noteId) {
                        assignment
                    } else {
                        assignment.copy(
                            string_id = stringNumber,
                            fret = fret,
                            left_finger = leftFinger,
                            // 手型相关的派生字段必须跟着改，否则冻结后界面上会显示
                            // 「3 弦 5 品、把位 2」这种自相矛盾的组合。代价字段不在这里编
                            // （见类注释「代价字段会过期」）。
                            position = position,
                            user_modified = true,
                        )
                    }
                },
            )
        },
    )

    /** 把同一和弦里所有音的 hand_shape_id / position / barre_group_id 统一成新形状。 */
    private fun withChordMetadata(
        result: FingeringResult,
        event: LinearEvent,
        shape: HandShape,
        allVoices: Boolean = false,
    ): FingeringResult {
        val chordNoteIds = chordMatesOf(event, allVoices).map { it.note_id }.toSet()
        return result.copy(
            candidates = result.candidates.map { candidate ->
                candidate.copy(
                    assignments = candidate.assignments.map { assignment ->
                        if (assignment.note_id !in chordNoteIds) {
                            assignment
                        } else {
                            assignment.copy(
                                position = shape.position,
                                hand_shape_id = shape.signature,
                                barre_group_id = barreIdFor(
                                    shape,
                                    assignment.string_id,
                                    assignment.fret,
                                ),
                            )
                        }
                    },
                )
            },
        )
    }

    private fun FingeringAssignment?.matches(candidate: FretCandidate, finger: LeftFinger?): Boolean =
        this != null &&
            string_id == candidate.stringNumber &&
            fret == candidate.fret &&
            left_finger == finger?.number

    private companion object {
        val RIGHT_HAND_FINGERS = setOf("p", "i", "m", "a")
    }
}

private fun LinearEvent.isPureTieStop(): Boolean {
    val tie = source_event.tie ?: return false
    return tie.is_tie_stop && !tie.is_tie_start
}
