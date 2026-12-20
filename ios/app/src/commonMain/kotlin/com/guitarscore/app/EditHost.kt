package com.guitarscore.app

import com.guitarscore.app.telemetry.AppTelemetry
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Score
import com.guitarscore.core.fingering.EditOutcome
import com.guitarscore.core.fingering.FingeringEdit
import com.guitarscore.core.fingering.FingeringEditSession
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.LeftFinger
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.ui.edit.FingeringEditOptionView
import com.guitarscore.ui.edit.FingeringEditRow
import com.guitarscore.ui.edit.fingerSymbol
import com.guitarscore.ui.edit.fingeringEditRows

/**
 * 一次指法编辑在应用层的结局（UI 只认这个，不直接碰 `:core:fingering` 的 sealed 类型）。
 *
 * [Rejected.code] 是稳定原因码（`EditRejection.code`），界面可直接显示；[Rejected.message]
 * 是给人看的具体原因（哪个弦品、冲突在哪），满足「显示成功/拒绝原因」。
 */
internal sealed interface FingeringEditResult {
    data class Applied(val neighborsRecomputed: Boolean) : FingeringEditResult

    data class Rejected(val code: String, val message: String) : FingeringEditResult

    /** 当前曲目没有可编辑会话（空时间轴/无解），面板不可用但不崩。 */
    data object Unavailable : FingeringEditResult
}

/** 与契约的右手手指记号一致。 */
private val RIGHT_HAND_FINGERS = setOf("p", "i", "m", "a")

/** `--edit-demo` 的确定性结果：改了哪个音、结局是什么。 */
internal data class EditDemoResult(
    val noteId: String,
    val outcome: FingeringEditResult,
)

/**
 * 指法编辑宿主（T-0305 集成，外壳私有）。
 *
 * ## 为什么需要这一层
 *
 * `FingeringEditSession` 需要 `LinearTimeline` 与 `FingeringResult`，而 iPad 外壳的
 * [ScoreDocument] **刻意不持有** Score/时间轴（界面层拿不到时间轴，F-04 在类型上就被挡住）。
 * 所以把「时间轴 + 求解会话」收在本类里：
 *
 * - 界面只调用 [rows] / [optionsFor] / [applyFingering] / [toggleLock]，拿到的是只读投影
 *   （`FingeringEditRow` / `FingeringEditOptionView`）与重建后的 [ScoreDocument]；
 * - `Score` / `LinearTimeline` / `FingeringEditSession` 都是 **private**，不会漏给 UI；
 * - 改指法后由 [ScoreDocumentBuilder.rebuildDocument] 重建整页排版、演奏模式排版与
 *   cursor 映射，界面永远拿不到旧排版。
 *
 * ## 线程
 *
 * 本类不做线程切换：`applyFingering` / `reSolveAll` / `optionsFor` 都是 CPU 工作，
 * 调用方（外壳的 Compose 层）必须放到 `Dispatchers.Default` 执行，完成后回主线程更新状态。
 * 宿主自身不做并发保护，UI 用 `editBusy` 串行化。
 */
internal class ScoreEditHost(
    val entry: LibraryEntry,
    private val score: Score,
    private val timeline: LinearTimeline,
    private var editSession: FingeringEditSession?,
    initialDocument: ScoreDocument,
    initialFingering: FingeringResult,
    initialAnnotation: AnnotationLevel,
    private val solver: FingeringSolverImpl,
) {

    /**
     * 求解器一开始给出的自动指法。R51：用户点「恢复自动指法」时，用它和同一个
     * [solver] 新开一份 [FingeringEditSession]，回到这首谱最初的样子。
     */
    private val initialFingering: FingeringResult = initialFingering

    /** R134：这份底稿里由校对页保存的人工按法数量。重置时要一起清，不能再重开又回来。 */
    val proofreadingUserFingeringCount: Int
        get() = countProofreadingUserFingerings(score)

    /** 最近一次派生数据；改指法/整段重算后整体替换。 */
    var document: ScoreDocument = initialDocument
        private set

    /**
     * 最近一次参与排版的指法结果。
     *
     * 没有可编辑会话（空时间轴/无解）时 `editSession` 为 null，但换标注层级仍需用同一份
     * 指法重排；所以宿主自己留一份，改指法/整段重算时同步更新。
     */
    private var currentFingering: FingeringResult = initialFingering

    /**
     * R49：本次会话里成功的指法操作，按发生顺序记下（保存用）。
     * `apply` 会影响邻音，`lock/unlock` 会改变后续重算的范围；保存整段操作序列并在
     * 重开时按同一顺序重放，才能得到同一份指法。
     */
    private val opLog = mutableListOf<FingeringEditOp>()

    /**
     * R102：会话内「撤销」拿走的操作按逆序放这里，随后一次「重做」原样放回。
     *
     * 只要产生了新的成功修改或保存，就用 [discardRedoHistory] 清掉这条分支，
     * 避免把两条不同历史的操作混在一起。它不落盘，离开编辑即消失。
     */
    private val redoLog = mutableListOf<FingeringEditOp>()

    /**
     * 当前标注层级（路线 §7.2）。换层级必须重排文档（字形集合变了），由
     * [setAnnotationLevel] 负责；之后的改指法/整段重算都沿用这个层级。
     */
    var annotation: AnnotationLevel = initialAnnotation
        private set

    /** 是否有可编辑会话。false 时界面显示「不可用」说明，不崩溃。 */
    val canEdit: Boolean get() = editSession != null

    /** 时间轴顺序的只读行投影；无会话时为空列表。 */
    fun rows(): List<FingeringEditRow> =
        editSession?.let {
            // R100：每行带乐谱上看到的小节号（可含 12a 这类显示号），不是 0 起数组下标。
            fingeringEditRows(
                it.current,
                timeline,
                score.measures.associate { measure -> measure.measure_index to measure.number },
            )
        } ?: emptyList()

    /**
     * R101：排版里第 [linearIndex] 个展开事件是否是当前能改指法的音；是则返回它的
     * `note_id`，休止符、纯延音终点、没有 assignment 的音一律返回 null。
     *
     * 读谱界面拿到的是 `Glyph.event_linear_index`，不能接触时间轴；这一处查表让
     * 「点谱选音」与右侧清单共用同一份可编辑集合，避免选中一个没有指法行的音。
     */
    fun editableNoteIdAtLinearIndex(linearIndex: Int): String? {
        val noteId = timeline.events.getOrNull(linearIndex)?.note_id ?: return null
        val assignments = editSession?.current?.candidates?.firstOrNull()?.assignments ?: return null
        return noteId.takeIf { id -> assignments.any { it.note_id == id } }
    }

    /**
     * R101：某个 `note_id` 在展开时间轴里的全部线性序号。反复段落在同一张谱面上
     * 只印一次，排版字形可能锚到其中任一遍；给看谱页的是这份集合，选中后能高亮
     * 该音在当前页印出的所有字形，而不是只猜第一遍。
     */
    fun linearIndicesForNote(noteId: String): Set<Int> =
        if (editSession == null) {
            emptySet()
        } else {
            timeline.events.asSequence()
                .filter { it.note_id == noteId }
                .map { it.linear_index }
                .toSet()
        }

    /**
     * R103：这个音在时间轴里最早出现的位置，用来在清单点选 / 上一音 / 下一音时
     * 把左侧谱面带到它所在的页并滚到它所在的行。反复段落在时间轴上有多遍，
     * 这里只用最早一遍做导航；点谱选音仍只改选中，不把用户从当前反复页拉走。
     */
    fun preferredLinearIndexForNote(noteId: String): Int? =
        linearIndicesForNote(noteId).minOrNull()

    /** R103：这个音当前排在哪一页；找不到这个音或没有会话时返回 null。 */
    fun pageForNote(noteId: String): Int? =
        preferredLinearIndexForNote(noteId)?.let { document.cursorPageOf(it) }

    /** 某个音在当前和弦上下文里物理可行的指法（已按 `FingeringEditSession` 口径过滤）。 */
    fun optionsFor(noteId: String): List<FingeringEditOptionView> =
        editSession?.optionsFor(noteId)?.map { option ->
            FingeringEditOptionView(
                stringNumber = option.stringNumber,
                fret = option.fret,
                leftFinger = option.leftFinger?.number,
                fingerLabel = fingerSymbol(option.leftFinger?.number),
                pitchName = option.pitchName,
                isCurrent = option.isCurrent,
            )
        }.orEmpty()

    fun isLocked(noteId: String): Boolean = editSession?.isLocked(noteId) == true

    /** 当前 assignment（测试与调试用；界面用 [rows]）。 */
    fun assignmentFor(noteId: String): FingeringAssignment? = editSession?.assignmentFor(noteId)

    /** 当前指法条数（T-0602「手动修改率」分母）。无会话时为 0。 */
    fun assignmentCount(): Int =
        editSession?.current?.candidates?.firstOrNull()?.assignments?.size ?: 0

    /** 当前被用户手动改过的音数（T-0602「手动修改率」分子；解锁会清掉标记，计数随之下降）。 */
    fun userModifiedCount(): Int =
        editSession?.current?.candidates?.firstOrNull()?.assignments?.count { it.user_modified } ?: 0

    /** R49：到此刻为止成功的指法操作（外壳按顺序编码后存进本机偏好）。 */
    fun editLog(): List<FingeringEditOp> = opLog.toList()

    /** R102：还有能撤销的修改（包括打开时重放的已保存操作）。 */
    fun canUndo(): Boolean = opLog.isNotEmpty()

    /** R102：刚撤销的修改还没有被新的修改盖掉，可以重做。 */
    fun canRedo(): Boolean = redoLog.isNotEmpty()

    /**
     * R102：保存后清掉重做分支。保存前撤销再重做仍能回到已保存状态；保存后不能再
     * 用旧分支覆盖刚提交的内容。可撤销的已保存操作仍保留，撤销后会重新变成未保存。
     */
    fun discardRedoHistory() {
        redoLog.clear()
    }

    /**
     * R102：撤销最近一次成功的修改或固定。
     *
     * 会话不能原地回滚相邻音的重算，所以按同一套 [FingeringEditSession] 从最初自动解
     * 重放剩余操作（同一个求解器、同一个顺序）。重放失败时不改旧会话/操作日志，
     * 返回 null；成功才替换会话、重排整页并返回被撤销的操作。
     */
    fun undoLastEdit(): FingeringEditOp? {
        val last = opLog.lastOrNull() ?: return null
        val remaining = opLog.dropLast(1)
        if (!replaceSessionFromLog(remaining)) return null
        opLog.clear()
        opLog.addAll(remaining)
        redoLog += last
        return last
    }

    /** R102：重做最近一次被撤销的修改或固定；没有可重做项时返回 null。 */
    fun redoLastEdit(): FingeringEditOp? {
        val op = redoLog.lastOrNull() ?: return null
        val restored = opLog + op
        if (!replaceSessionFromLog(restored)) return null
        opLog.clear()
        opLog.addAll(restored)
        redoLog.removeAt(redoLog.lastIndex)
        return op
    }

    /**
     * 用一组操作重建一份干净会话；只在全部操作重放成功时才替换现有状态。
     * 失败时旧会话、旧排版和旧日志原封不动，撤销/重做不会留下半截结果。
     */
    private fun replaceSessionFromLog(ops: List<FingeringEditOp>): Boolean {
        val fresh = runCatching { FingeringEditSession(timeline, initialFingering, solver) }.getOrNull()
            ?: return false
        for (op in ops) {
            if (!applyOpToSession(fresh, op)) return false
        }
        editSession = fresh
        currentFingering = fresh.current
        document = ScoreDocumentBuilder.rebuildDocument(
            base = document,
            score = score,
            timeline = timeline,
            fingering = fresh.current,
            annotation = annotation,
        )
        return true
    }

    /** 把一条已记录的操作按原语义应用到给定会话；失败时不把它算作成功。 */
    private fun applyOpToSession(session: FingeringEditSession, op: FingeringEditOp): Boolean =
        when (op) {
            is FingeringEditOp.Apply -> {
                val finger = op.leftFinger?.let { number ->
                    runCatching { LeftFinger.ofNumber(number) }.getOrNull()
                }
                if (op.leftFinger != null && finger == null) return false
                val outcome = runCatching {
                    session.apply(FingeringEdit(op.noteId, op.stringNumber, op.fret, finger))
                }.getOrNull()
                outcome is EditOutcome.Applied
            }

            is FingeringEditOp.Lock -> runCatching { session.lock(op.noteId) }.isSuccess
            is FingeringEditOp.Unlock -> runCatching { session.unlock(op.noteId) }.isSuccess
            is FingeringEditOp.RightFinger ->
                runCatching { session.applyRightFinger(op.noteId, op.finger) }.getOrDefault(false)
        }

    /**
     * R51：清掉这次会话的手动指法和固定，回到自动求解的指法。
     *
     * 不能只清 [opLog]：当前会话里已经写回的手动指法、显式锁定与局部重算状态都在
     * [editSession] 里。所以用同一个求解器从最初的 [initialFingering] 重新开会话，
     * 再按当前标注层级重建排版。没有可编辑会话（原本就不能改指法）时返回 false，
     * 不改任何状态。
     */
    fun resetFingeringEdits(): Boolean {
        if (editSession == null) return false
        val fresh = runCatching {
            FingeringEditSession(timeline, initialFingering, solver)
        }.getOrNull() ?: return false
        editSession = fresh
        opLog.clear()
        redoLog.clear()
        currentFingering = initialFingering
        document = ScoreDocumentBuilder.rebuildDocument(
            base = document,
            score = score,
            timeline = timeline,
            fingering = initialFingering,
            annotation = annotation,
        )
        return true
    }

    /**
     * R55：导出用的谱面快照：当前指法（含手动改过的音与局部重算出的邻音）
     * 写回每个 `Event` 的弦、品与左右手指，再按用户覆盖的曲名/作曲家更新元数据。
     *
     * 只供 [musicXmlBytesForExport] 在后台调用；不改变看谱会话或原文件。
     * 用与界面同一份主候选 assignment（`editSession.assignments()`），不另读一份。
     */
    fun scoreForExport(metadataOverride: ScoreMetadataOverride?): Score {
        val updated = score.applyExportFingerings(editSession?.assignments().orEmpty())
        return updated.copy(meta = updated.meta.withExportMetadata(metadataOverride))
    }

    /**
     * T-0508：实时练习需要的展开时间轴。界面不直接使用它（只交给 [PracticeController]），
     * 所以这里仍是外壳私有的装配入口，F-04 的「界面拿不到时间轴」不变。
     */
    internal fun practiceTimeline(): LinearTimeline = timeline

    /**
     * 应用一次用户编辑：校验 → 局部重算 → 重建排版。
     *
     * 拒绝时会话与 [document] 都不变（`FingeringEditSession.apply` 的保证）。
     */
    fun applyFingering(
        noteId: String,
        stringNumber: Int,
        fret: Int,
        leftFinger: Int?,
    ): FingeringEditResult {
        val session = editSession ?: return FingeringEditResult.Unavailable
        val finger = leftFinger?.let { number ->
            try {
                LeftFinger.ofNumber(number)
            } catch (_: IllegalArgumentException) {
                return FingeringEditResult.Rejected(
                    "OUT_OF_RANGE",
                    "左手手指编号必须在 1..4，实际 $number",
                )
            }
        }
        val outcome = try {
            session.apply(FingeringEdit(noteId, stringNumber, fret, finger))
        } catch (t: Exception) {
            // 会话内部不变式异常不应把界面打崩：如实上报为拒绝（不吞 Error）。
            AppTelemetry.recordCrash("FingeringEditSession.apply", t)
            return FingeringEditResult.Rejected(
                "INTERNAL_ERROR",
                t.message ?: t::class.simpleName ?: "编辑失败",
            )
        }
        return when (outcome) {
            is EditOutcome.Applied -> {
                currentFingering = session.current
                document = ScoreDocumentBuilder.rebuildDocument(
                    base = document,
                    score = score,
                    timeline = timeline,
                    fingering = session.current,
                    annotation = annotation,
                )
                opLog += FingeringEditOp.Apply(noteId, stringNumber, fret, finger?.number)
                redoLog.clear()
                FingeringEditResult.Applied(outcome.neighborsRecomputed)
            }

            is EditOutcome.Rejected -> FingeringEditResult.Rejected(
                code = outcome.rejection.code,
                message = outcome.message,
            )
        }
    }

    /**
     * R108：人工点选一个音的右手手指。
     *
     * 只改 assignment 的 `right_finger`，不改弦、品、左手与把位；成功后和改指法
     * 一样记入操作日志并重建排版，所以撤销/重做、保存重开和导出都会带上这一笔。
     * 右手指是求解结果的一部分；把它标成用户改动并锁住，之后翻转别的按法也不会
     * 悄悄换掉它。
     */
    fun applyRightFinger(noteId: String, finger: String): FingeringEditResult {
        val session = editSession ?: return FingeringEditResult.Unavailable
        val assignment = session.assignmentFor(noteId)
            ?: return FingeringEditResult.Rejected("UNKNOWN_NOTE", "这个音现在没有可编辑的指法")
        if (assignment.right_finger == null) {
            return FingeringEditResult.Rejected(
                "RIGHT_HAND_UNAVAILABLE",
                "这个音不需要右手手指（例如延音的后一个音）",
            )
        }
        if (finger !in RIGHT_HAND_FINGERS) {
            return FingeringEditResult.Rejected("OUT_OF_RANGE", "右手手指只能是 p、i、m、a")
        }
        if (assignment.right_finger == finger) {
            return FingeringEditResult.Rejected("NO_CHANGE", "这个音已经是右手 $finger")
        }
        if (runCatching { session.applyRightFinger(noteId, finger) }.getOrDefault(false).not()) {
            return FingeringEditResult.Rejected("UNKNOWN_NOTE", "这个音现在不能改右手手指")
        }
        currentFingering = session.current
        document = ScoreDocumentBuilder.rebuildDocument(
            base = document,
            score = score,
            timeline = timeline,
            fingering = session.current,
            annotation = annotation,
        )
        opLog += FingeringEditOp.RightFinger(noteId, finger)
        redoLog.clear()
        return FingeringEditResult.Applied(neighborsRecomputed = false)
    }

    /**
     * 锁定/解锁一个音。返回操作后的锁定状态；无会话或未知音返回 null。
     *
     * 锁定只影响后续重算、不改变当前指法，所以这里**不重建排版**；解锁会清掉
     * `user_modified`，但指法字段本身没变，版面同样不需要重排。
     */
    fun toggleLock(noteId: String): Boolean? {
        val session = editSession ?: return null
        return try {
            if (session.isLocked(noteId)) {
                session.unlock(noteId)
                opLog += FingeringEditOp.Unlock(noteId)
                redoLog.clear()
                false
            } else {
                session.lock(noteId)
                opLog += FingeringEditOp.Lock(noteId)
                redoLog.clear()
                true
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * R49：把保存下来的操作序列重放进这次新载入的会话。
     *
     * 返回成功重放的操作数；无效/过期操作（音不在了、谱变了）跳过，不让坏记录把
     * 看谱弄崩。至少有一条重放成功就重建一次排版，看谱页也使用保存的指法。
     */
    fun restoreFingeringEditLog(ops: List<FingeringEditOp>): Int {
        val session = editSession ?: return 0
        var applied = 0
        for (op in ops) {
            when (op) {
                is FingeringEditOp.Apply -> {
                    val finger = op.leftFinger?.let { number ->
                        runCatching { LeftFinger.ofNumber(number) }.getOrNull()
                    }
                    if (op.leftFinger != null && finger == null) continue
                    val outcome = runCatching {
                        session.apply(FingeringEdit(op.noteId, op.stringNumber, op.fret, finger))
                    }.getOrNull() ?: continue
                    if (outcome is EditOutcome.Applied) {
                        opLog += op
                        applied++
                    }
                }

                is FingeringEditOp.Lock -> {
                    if (runCatching { session.lock(op.noteId) }.isSuccess) {
                        opLog += op
                        applied++
                    }
                }

                is FingeringEditOp.Unlock -> {
                    if (runCatching { session.unlock(op.noteId) }.isSuccess) {
                        opLog += op
                        applied++
                    }
                }

                is FingeringEditOp.RightFinger -> {
                    if (runCatching { session.applyRightFinger(op.noteId, op.finger) }.getOrDefault(false)) {
                        opLog += op
                        applied++
                    }
                }
            }
        }
        if (applied > 0) {
            currentFingering = session.current
            document = ScoreDocumentBuilder.rebuildDocument(
                base = document,
                score = score,
                timeline = timeline,
                fingering = session.current,
                annotation = annotation,
            )
        }
        return applied
    }

    /**
     * 整段重算（测试/后续「重算全部」入口用）：锁定与用户改过的音逐字段不变。
     */
    fun reSolveAll() {
        val session = editSession ?: return
        val resolved = session.reSolveAll()
        currentFingering = resolved
        document = ScoreDocumentBuilder.rebuildDocument(
            base = document,
            score = score,
            timeline = timeline,
            fingering = resolved,
            annotation = annotation,
        )
    }

    /**
     * 切换标注层级并重排当前文档（补丁 T-0301：App 接入）。
     *
     * 只重建派生排版：指法结果、播放表、演奏模式行时间与 audio 都不重算；整页与演奏模式
     * 两套排版同时换层级，`event_x`/断行/分页不变（`AnnotationLevelTest` 已锁）。
     * 同层级是幂等 no-op，直接返回当前文档。
     *
     * 调用方必须在后台线程调用（排版是 CPU 工作）。
     */
    fun setAnnotationLevel(level: AnnotationLevel): ScoreDocument {
        if (level == annotation) return document
        annotation = level
        document = ScoreDocumentBuilder.rebuildDocument(
            base = document,
            score = score,
            timeline = timeline,
            fingering = currentFingering,
            annotation = level,
        )
        return document
    }

    /**
     * `--edit-demo` 的确定性剧本：按时间轴顺序找到第一个「有换弦换品替代按法」的音，
     * 应用它的第一种替代按法（optionsFor 顺序确定，所以每次运行结果相同）。
     *
     * 比只改手指更强：弦/品一起换，能证明重建出来的页面排版确实跟着变了。
     * 没有可演示例子的曲目返回 null（不是错误：只是没有第二种可行按法）。
     */
    fun applyEditDemo(): EditDemoResult? {
        if (editSession == null) return null
        for (row in rows()) {
            val options = optionsFor(row.noteId)
            val alternative = options.firstOrNull { option ->
                option.isCurrent.not() &&
                    (option.stringNumber != row.stringNumber || option.fret != row.fret)
            } ?: options.firstOrNull { option -> option.isCurrent.not() }
            ?: continue
            val outcome = applyFingering(
                noteId = row.noteId,
                stringNumber = alternative.stringNumber,
                fret = alternative.fret,
                leftFinger = alternative.leftFinger,
            )
            if (outcome is FingeringEditResult.Applied) {
                return EditDemoResult(row.noteId, outcome)
            }
        }
        // 会话存在但没有任何音有第二种按法：本次演示无内容。
        return null
    }
}

/**
 * R103：进入指法编辑时，优先选中「眼前这一页」上的音，而不是全曲第一个音。
 * 之前选过的音若仍在当前页就保留它；否则选本页第一个可编辑音；本页没有音
 * （如封面页）才回落到全曲第一个。这样右侧上下文与左侧谱面从第一帧就对得上。
 */
internal fun editSelectionForPage(
    rows: List<FingeringEditRow>,
    rememberedNoteId: String?,
    currentPage: Int,
    pageOf: (String) -> Int?,
): String? {
    if (rows.isEmpty()) return null
    if (rememberedNoteId != null &&
        rows.any { it.noteId == rememberedNoteId && pageOf(it.noteId) == currentPage }
    ) {
        return rememberedNoteId
    }
    return rows.firstOrNull { pageOf(it.noteId) == currentPage }?.noteId
        ?: rows.firstOrNull()?.noteId
}
