package com.guitarscore.app.omr

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.AlterSource
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.OmrPageResult
import com.guitarscore.contract.PageQuality
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.RasterPage
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.TieState
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.Voice
import com.guitarscore.core.musicxml.HarmonyText
import com.guitarscore.core.omr.OmrPageQuality
import com.guitarscore.core.omr.OmrPageQualityAnalyzer
import com.guitarscore.core.omr.homr.HomrAutoRepairItem
import com.guitarscore.core.omr.homr.HomrNoStaffDetectedException
import com.guitarscore.core.omr.homr.HomrRecognitionCancelledException
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToLong
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** 自动修复记录 + 另一版本（修复前/后）的校对页，用于校对页切换。 */
data class OmrAutoRepairInfo(
    val items: List<HomrAutoRepairItem>,
    /** 当前 model.proof 是否处于「已自动修复」版本。 */
    val applied: Boolean,
    /** 与当前 proof 相对的另一版本（自动修复前或后）；切换时互换。 */
    val alternativeProof: HomrProofreadingPage? = null,
)

/**
 * 校对页看到的全部问题：原有乐理校验 + 六线谱/五线谱音高交叉校验。
 * 两项各自返回稳定顺序，合并后按 measure_index → note_id → code 再排一次。
 * 只在校对页使用；[ScoreSemantics.validate] 原本的导入/检查口径不变。
 */
internal fun proofreadingIssues(score: Score): List<Issue> =
    (ScoreSemantics.validate(score) + ScoreSemantics.validateTabPitch(score)).sortedWith(
        compareBy(
            { it.measure_index ?: -1 },
            { it.note_id ?: "" },
            { it.code },
            { it.message },
        ),
    )

/** One decoded page + contract result + analyzer issues, ready for proofreading. */
class ProofreadingModel(
    val file: PickedRecognitionFile,
    val pageIndex: Int,
    val pageCount: Int,
    val decoded: DecodedPageImage,
    val proof: HomrProofreadingPage,
    val issues: List<Issue>,
    val elapsedMs: Long,
    /** 识别前的页面质量评分（方案 §6.2；不阻止继续识别，只提示用户）。 */
    val quality: OmrPageQuality,
    /** 自动修复（幽灵声部/三连音重排）的记录与可切换的另一版本；没有修复时 null。 */
    val autoRepair: OmrAutoRepairInfo? = null,
) {
    val score: Score get() = proof.page.score
    val errorCount: Int get() = issues.count { it.severity == IssueSeverity.ERROR }
    val warnCount: Int get() = issues.count { it.severity == IssueSeverity.WARN }
    val infoCount: Int get() = issues.count { it.severity == IssueSeverity.INFO }

    /** The proofreading page with an edited score and re-run analyzer. */
    fun withScore(newScore: Score): ProofreadingModel {
        val page = proof.page.copy(score = newScore, warnings = proof.page.warnings)
        return ProofreadingModel(
            file = file,
            pageIndex = pageIndex,
            pageCount = pageCount,
            decoded = decoded,
            proof = proof.copy(page = page),
            issues = proofreadingIssues(newScore),
            elapsedMs = elapsedMs,
            quality = quality,
            autoRepair = autoRepair,
        )
    }

    /** 切到自动修复前/后的另一版本（保留当前版本作为下次切回的备选）。 */
    fun toggleAutoRepair(): ProofreadingModel? {
        val info = autoRepair ?: return null
        val other = info.alternativeProof ?: return null
        return ProofreadingModel(
            file = file,
            pageIndex = pageIndex,
            pageCount = pageCount,
            decoded = decoded,
            proof = other,
            issues = proofreadingIssues(other.page.score),
            elapsedMs = elapsedMs,
            quality = quality,
            autoRepair = info.copy(applied = !info.applied, alternativeProof = proof),
        )
    }
}

/**
 * R119：校对页翻到相邻页时，用那一页已经保存的 `rqp-` 谱面恢复校对模型。
 *
 * 有同书同页的排队结果时沿用它的页面元数据（识别警告、质量、自动修复备选），
 * 只把乐谱换成缓存里的最新版本；没有队列任务（例如重启后从原谱进入）时不再
 * 凭空重跑识别，只需一页重新解码的图像和缓存谱。此时没有可复用的识别元数据，
 * 用中性占位值——它们不参与谱面、问题与保存判断，焦点框则等下一次有 bbox 的
 * 识别结果再显示。绝不把队列里的旧识别稿放回缓存谱之上。
 */
internal fun cachedProofreadingModel(
    file: PickedRecognitionFile,
    pageIndex: Int,
    pageCount: Int,
    decoded: DecodedPageImage,
    cachedScore: Score,
    queued: QueuedProofreading? = null,
): ProofreadingModel {
    if (queued != null && queued.pageIndex == pageIndex && queued.pageCount == pageCount) {
        return queued.withDecoded(decoded).withScore(cachedScore)
    }
    val page = OmrPageResult(
        version = CONTRACT_VERSION,
        page_index = pageIndex,
        score = cachedScore,
        recognized_notes = emptyList(),
        unparsed_symbols = emptyList(),
        quality = PageQuality(0.0, emptyList()),
        warnings = emptyList(),
        elapsed_ms = 0,
        engine_version = "saved-page-cache",
    )
    return ProofreadingModel(
        file = file,
        pageIndex = pageIndex,
        pageCount = pageCount,
        decoded = decoded,
        proof = HomrProofreadingPage(page = page, fingeringMatches = emptyList()),
        issues = proofreadingIssues(cachedScore),
        elapsedMs = 0,
        quality = OmrPageQuality.EMPTY,
    )
}

/**
 * G-2 队列里保存的轻量结果：与 [ProofreadingModel] 同一份识别结果，但**不持有**
 * 解码图像（`DecodedPageImage.bitmap` / 整页 RGB，约 50MB/页）。多页 PDF 排队时
 * 若把完整模型塞进每个任务，10 页左右就会 OOM；校对页打开时再按原文件/页码
 * 重新解码一页即可。
 */
class QueuedProofreading(
    val file: PickedRecognitionFile,
    val pageIndex: Int,
    val pageCount: Int,
    val proof: HomrProofreadingPage,
    val issues: List<Issue>,
    val elapsedMs: Long,
    val quality: OmrPageQuality,
    val autoRepair: OmrAutoRepairInfo? = null,
) {
    fun withDecoded(decoded: DecodedPageImage): ProofreadingModel = ProofreadingModel(
        file = file,
        pageIndex = pageIndex,
        pageCount = pageCount,
        decoded = decoded,
        proof = proof,
        issues = issues,
        elapsedMs = elapsedMs,
        quality = quality,
        autoRepair = autoRepair,
    )
}

/** 丢掉解码图像，只保留可排队/可复查的识别结果（G-2 多页内存修复）。 */
fun ProofreadingModel.withoutDecoded(): QueuedProofreading = QueuedProofreading(
    file = file,
    pageIndex = pageIndex,
    pageCount = pageCount,
    proof = proof,
    issues = issues,
    elapsedMs = elapsedMs,
    quality = quality,
    autoRepair = autoRepair,
)

/**
 * 识别前检查（T-0507 相册/相机导入）：页面已解码、质量已评分（方案 §6.2），
 * 还没有跑 6 个 homr 模型。界面先展示预览与警告，用户确认「开始识别」才继续。
 */
class PageInspection(
    val file: PickedRecognitionFile,
    val pageIndex: Int,
    val pageCount: Int,
    val decoded: DecodedPageImage,
    val quality: OmrPageQuality,
)

/** 只解码页面并做质量评分（不跑识别模型）；供识别前检查页前置展示。 */
suspend fun inspectPickedPage(
    file: PickedRecognitionFile,
    pageIndex: Int,
): PageInspection = withContext(Dispatchers.Default) {
    val pageCount = recognitionPageCount(file.bytes, file.name).coerceAtLeast(1)
    require(pageIndex in 0 until pageCount) { "页码超出范围：$pageIndex / $pageCount" }
    val decoded = decodeRecognitionPage(file.bytes, file.name, pageIndex)
    PageInspection(
        file = file,
        pageIndex = pageIndex,
        pageCount = pageCount,
        decoded = decoded,
        quality = OmrPageQualityAnalyzer.analyzeRgb(
            rgb = decoded.rgb,
            width = decoded.width,
            height = decoded.height,
        ),
    )
}

class OmrTimeoutException(val timeoutMs: Long) : Exception("识别超时（>${timeoutMs / 1000} 秒）")
class OmrCancelledException : Exception("已取消识别")

/** Recognition UI state machine. */
sealed interface OmrUiState {
    val fileName: String
    val pageIndex: Int
    val pageCount: Int

    /**
     * R118：这一页是从哪份归档原谱来的。有值时保存要回到整本的页缓存与合并谱，
     * 不再另存一首单页指法谱；普通文件识别 / --omr-demo 没有这个上下文，保持原行为。
     */
    val sourceOriginalId: String? get() = null

    /** 识别前检查：等用户确认后才跑模型（手动从文件/相册/相机导入时走这里）。 */
    data class QualityGate(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val inspection: PageInspection,
        override val sourceOriginalId: String? = null,
    ) : OmrUiState

    data class Running(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val progress: String,
        override val sourceOriginalId: String? = null,
    ) : OmrUiState

    data class Failed(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val message: String,
        override val sourceOriginalId: String? = null,
    ) : OmrUiState

    data class Ready(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val model: ProofreadingModel,
        /** Issue key -> user explicitly accepted leaving it as is. */
        val acknowledged: Set<String> = emptySet(),
        val savedScoreId: String? = null,
        val saveError: String? = null,
        /** 保存任务进行中：避免重复点击，也避免把保存期间的新修改误标为已保存。 */
        val saving: Boolean = false,
        /** 校对页的撤销/重做历史；换页重新识别会清零。 */
        val history: ProofreadingHistory = ProofreadingHistory(),
        override val sourceOriginalId: String? = null,
        /**
         * R118：整本页缓存已经写入，但其它页还没识别完，暂时没有可打开的整本谱。
         * 它和 [savedScoreId] 一样表示当前版本已经落盘，不再触发未保存离开确认。
         */
        val savedToPageCache: Boolean = false,
        /**
         * R130：第 0..pageCount-1 页的保存稿都在，但整本指法谱已不在曲库（例如用户
         * 单独删掉了指法谱而保留了原谱）。页稿本身已保存，不算未保存修改；校对页
         * 额外给「生成整本指法谱」，把现有各页缓存重新组装成整本。
         */
        val canRebuildBook: Boolean = false,
    ) : OmrUiState {

        /**
         * 当前页是否有尚未写入曲库的内容：识别完成或修改后 `savedScoreId` 为空。
         * 返回曲库/换页前会据此提示，避免识别结果或手工修改被静默丢弃。
         */
        val hasUnsavedChanges: Boolean get() = omrHasUnsavedChanges(savedScoreId, savedToPageCache)

        /**
         * 校对页把一次成功的乐谱修改放进状态：只有乐谱真的变化才入栈，
         * 新修改清空重做栈，同时清掉「已保存」标记让保存按钮回来。
         * 无操作（例如把拍号设成当前已有值）不产生历史。
         */
        fun withEditedScore(newScore: Score): Ready {
            if (newScore == model.score) return this
            val nextModel = model.withScore(newScore)
            return copy(
                model = nextModel,
                acknowledged = retainedAcknowledgements(acknowledged, nextModel.issues),
                savedScoreId = null,
                savedToPageCache = false,
                canRebuildBook = false,
                saveError = null,
                history = history.record(model.score),
            )
        }

        /**
         * 保存完成：按乐谱内容判断当前版本是否仍是写盘时的版本。保存期间改谱后又撤销回
         * 原内容（新的对象、相同 Score）也算已保存；内容不同则保留未保存并提示再次保存。
         */
        fun finishSave(savedModel: ProofreadingModel, savedScoreId: String): Ready {
            if (model.score != savedModel.score) {
                return copy(
                    saving = false,
                    saveError = "保存期间乐谱已修改：刚才写入的是旧版本，当前修改尚未保存，请再次保存",
                )
            }
            return copy(
                savedScoreId = savedScoreId,
                savedToPageCache = false,
                canRebuildBook = false,
                saving = false,
                saveError = null,
            )
        }

        /**
         * R118：没有整本可开时，本页校对结果已写进 rqp- 页缓存。仍按内容判断保存
         * 期间有没有又改谱；内容一致才算保存成功。
         */
        fun finishSavedToPageCache(savedModel: ProofreadingModel): Ready {
            if (model.score != savedModel.score) {
                return copy(
                    saving = false,
                    saveError = "保存期间乐谱已修改：刚才写入的是旧版本，当前修改尚未保存，请再次保存",
                )
            }
            return copy(
                savedScoreId = null,
                savedToPageCache = true,
                saving = false,
                saveError = null,
            )
        }

        /** 切换自动修复版本；有手动修改（撤销/重做栈非空）时拒绝，避免丢编辑。 */
        fun toggleAutoRepair(): Ready {
            if (history.canUndo || history.canRedo) return this
            val nextModel = model.toggleAutoRepair() ?: return this
            return copy(
                model = nextModel,
                acknowledged = retainedAcknowledgements(acknowledged, nextModel.issues),
                savedScoreId = null,
                savedToPageCache = false,
                canRebuildBook = false,
                saveError = null,
            )
        }

        fun undoEdit(): Ready {
            val (nextHistory, previous) = history.undo(model.score) ?: return this
            val nextModel = model.withScore(previous)
            return copy(
                model = nextModel,
                acknowledged = retainedAcknowledgements(acknowledged, nextModel.issues),
                savedScoreId = null,
                savedToPageCache = false,
                canRebuildBook = false,
                saveError = null,
                history = nextHistory,
            )
        }

        fun redoEdit(): Ready {
            val (nextHistory, nextScore) = history.redo(model.score) ?: return this
            val nextModel = model.withScore(nextScore)
            return copy(
                model = nextModel,
                acknowledged = retainedAcknowledgements(acknowledged, nextModel.issues),
                savedScoreId = null,
                savedToPageCache = false,
                canRebuildBook = false,
                saveError = null,
                history = nextHistory,
            )
        }
    }
}

/**
 * 校对页当前是否有未保存内容：识别完成或后续修改都会清空 `savedScoreId`。
 * 单独抽成纯函数，方便在没有完整识别模型时测试离开确认条件。
 */
fun omrHasUnsavedChanges(savedScoreId: String?, savedToPageCache: Boolean = false): Boolean =
    savedScoreId == null && !savedToPageCache

/** 校对页最多保留的撤销步数（超出丢最旧的一步）。 */
const val MAX_PROOFREADING_UNDO = 32

/**
 * 纯数据的历史栈：`undoStack` 存修改前的乐谱快照，`redoStack` 存被撤销的乐谱。
 * 不依赖界面，便于在单测里直接验证「改 → 撤 → 重做 → 新修改清空重做」。
 */
data class ProofreadingHistory(
    val undoStack: List<Score> = emptyList(),
    val redoStack: List<Score> = emptyList(),
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** 记录一次新修改之前的状态：重做栈被清空，撤销栈只留最近 32 步。 */
    fun record(previous: Score): ProofreadingHistory = copy(
        undoStack = (undoStack + previous).takeLast(MAX_PROOFREADING_UNDO),
        redoStack = emptyList(),
    )

    /** 没有可撤销项时返回 null；否则返回新历史与应恢复的乐谱。 */
    fun undo(current: Score): Pair<ProofreadingHistory, Score>? {
        val previous = undoStack.lastOrNull() ?: return null
        return copy(
            undoStack = undoStack.dropLast(1),
            redoStack = (redoStack + current).takeLast(MAX_PROOFREADING_UNDO),
        ) to previous
    }

    /** 没有可重做项时返回 null；否则返回新历史与应重新应用的乐谱。 */
    fun redo(current: Score): Pair<ProofreadingHistory, Score>? {
        val next = redoStack.lastOrNull() ?: return null
        return copy(
            undoStack = (undoStack + current).takeLast(MAX_PROOFREADING_UNDO),
            redoStack = redoStack.dropLast(1),
        ) to next
    }
}

/** Stable identity of an analyzer issue across re-validation. */
fun issueKey(issue: Issue): String =
    "${issue.severity}:${issue.code}:${issue.measure_index}:${issue.note_id}:${issue.message}"

/**
 * 只留下当前乐谱里仍然存在的已确认问题。
 *
 * 「确认保留」确认的是当时那一版谱面：把某个问题真正改好以后，这个问题就从
 * [issues] 里消失，它的确认也必须失效；之后再拖回同样的弦品、重做同样的动作，
 * 重现的是修改后的新谱面，必须重新向用户确认，不能拿旧确认自动放行保存。
 * 同一时刻仍原样存在的问题（即便顺手改了其它音）继续保留确认，免得每改一处
 * 就要把其它已经看过的问题重新点一遍。
 */
internal fun retainedAcknowledgements(acknowledged: Set<String>, issues: List<Issue>): Set<String> {
    if (acknowledged.isEmpty()) return emptySet()
    val stillPresent = issues.mapTo(HashSet()) { issueKey(it) }
    return acknowledged intersect stillPresent
}

fun canFixSlurAsTie(issue: Issue): Boolean =
    issue.severity == IssueSeverity.ERROR && issue.code == IssueCodes.SLUR_PITCH_SAME && issue.note_id != null

/**
 * 点一条校验问题时的定位目标。
 *
 * 优先选中 [noteId]（问题点名了音符）；没有点名音符或那个音符已不在当前乐谱里
 * （例如被删掉）而问题带了小节号时，回退到 [measureIndex]，由界面按小节选择定位。
 */
data class IssueTarget(val noteId: String?, val measureIndex: Int)

/**
 * 计算 [issue] 的定位目标：`note_id` 在当前事件里就选音符；否则有合法小节号就选小节。
 * [eventIds] 传当前乐谱全部事件的 id，[measureCount] 传小节数；两者都不命中返回 null。
 */
fun issueTarget(issue: Issue, eventIds: Set<String>, measureCount: Int): IssueTarget? {
    val measure = issue.measure_index?.takeIf { it in 0 until measureCount }
    val note = issue.note_id?.takeIf { it in eventIds }
    return when {
        note != null -> IssueTarget(note, measure ?: 0)
        measure != null -> IssueTarget(null, measure)
        else -> null
    }
}

/** 在所选音前/后插入一个同音高、同时值的新音：返回新乐谱与新音的 `note_id`。 */
data class InsertedNote(val score: Score, val noteId: String)

/** 一条延音链里相邻两音之间的连接，供校对页逐段断开与测试使用。 */
data class TieLink(val fromNoteId: String, val toNoteId: String)

/** 所选音的一种记谱拼写；只改拼写，不改发声音高。 */
data class NoteSpelling(
    val step: PitchStep,
    val alter: Int,
    val octave: Int,
    val name: String,
)

/**
 * 校对页“按小节选择”的一项：显示号、事件数，以及跳到该小节时应选中的第一个事件。
 *
 * 空小节没有事件，[firstEventId] 为 null；界面据此允许直接给空小节加第一个音，
 * 也让调号/拍号编辑能作用于没有音符的小节。
 */
data class ProofreadingMeasureChoice(
    val measureIndex: Int,
    val number: String,
    val eventCount: Int,
    val firstEventId: String?,
) {
    val isEmpty: Boolean get() = eventCount == 0
}

/**
 * P3 manual proofreading action: reinterpret a same-pitch slur as a tie (F-03).
 *
 * Removes the offending slur object and its ids from both endpoints, then marks the
 * start/stop tie flags (and a shared tie group id). The caller re-runs validation.
 * Returns null when the note has no same-pitch slur to convert.
 */
object ProofreadingEdits {
    /** 右手字母允许采用的值（与契约 `right_finger` 一致）。 */
    private val RIGHT_HAND_LETTERS = setOf("p", "i", "m", "a")

    /**
     * 列出每个小节的显示号、事件数和跳转时应选中的第一个事件。
     *
     * 事件按 onset 取最早；同一 onset 时按 voice_index 取第一个声部，保证界面上
     * “选小节”落到与图片/事件列表一致的第一个音。显示号为空时退回内部序号。
     */
    fun measureChoices(score: Score): List<ProofreadingMeasureChoice> =
        score.measures.mapIndexed { index, measure ->
            val events = measure.voices
                .sortedBy { it.voice_index }
                .flatMap { it.events }
            ProofreadingMeasureChoice(
                measureIndex = index,
                number = measure.number.ifBlank { (index + 1).toString() },
                eventCount = events.size,
                firstEventId = events.minByOrNull { it.onset_tick }?.note_id,
            )
        }

    /** 时值按钮的候选：常用音符时值与附点，按 tick 升序。 */
    data class DurationChoice(val ticks: Long, val label: String)

    /**
     * 逐音修正音高：把指定事件移动 [semitones] 个半音。
     *
     * 同时改发声音高 `pitch_midi` 和书写拼写 `step/alter/octave/pitch_name`，
     * 并保留该音原有的谱号八度位移（书写值随发声音高同比移动）。书写拼写按
     * 当前调号（延音链按链首所在小节）选升/降号体系并显式写临时记号，保证
     * 导出再导入能还原同一 alter。
     * 若所选音属于一条延音链，链上所有音一起改成同一新音高与拼写；只改一端会
     * 让 MusicXML 的延音两端对不上，所以编辑一个音即代表编辑这整个持续音。
     * 休止符、装饰音、越界音高返回 null。
     */
    fun transposeNote(score: Score, noteId: String, semitones: Int): Score? {
        if (semitones == 0) return score
        val measureIndex = score.measures.indexOfFirst { measure ->
            measure.voices.any { voice -> voice.events.any { it.note_id == noteId } }
        }
        if (measureIndex < 0) return null
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        val oldSounding = event.pitch_midi ?: return null
        val newSounding = oldSounding + semitones
        if (newSounding !in 0..127) return null
        val oldWritten = writtenMidiOf(event) ?: oldSounding
        val newWritten = oldWritten + semitones
        if (newWritten !in 0..127) return null
        val groupId = event.tie?.tie_group_id?.takeIf { it.isNotBlank() }
        val tieMembers = if (groupId == null) {
            emptyList()
        } else {
            score.measures.flatMap { it.voices }.flatMap { it.events }
                .filter { it.tie?.tie_group_id == groupId }
        }
        // 链内有休止符/装饰音或缺音高时说明数据本身不完整，只改当前音，避免把
        // 不可发声的事件也写成音高；其余情况以当前音的目标拼写统一整条链。
        val syncIds = if (
            tieMembers.size > 1 &&
            tieMembers.all { !it.is_rest && !it.is_grace && it.pitch_midi != null }
        ) {
            tieMembers.mapTo(HashSet()) { it.note_id }
        } else {
            setOf(noteId)
        }
        // 整条链共用一个目标拼写；跨调号时沿用链首所在小节的调号，避免按链尾调号
        // 把同一持续音写成另一种等音。
        val spellingAt = if (syncIds.size > 1) {
            tieMembers.minOfOrNull { it.measure_index } ?: measureIndex
        } else {
            measureIndex
        }
        val spelling = spellingOf(newWritten, fifthsAt(score, spellingAt))
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(
                            events = voice.events.map { e ->
                                if (e.note_id !in syncIds) {
                                    e
                                } else {
                                    e.copy(
                                        pitch_midi = newSounding,
                                        pitch_name = spelling.name,
                                        step = spelling.step,
                                        alter = spelling.alter,
                                        octave = spelling.octave,
                                        // 先清掉旧记号，再按各小节作用域补最少必要记号。
                                        accidental_display = null,
                                    )
                                }
                            },
                        )
                    },
                )
            },
        )
        val affectedMeasures = score.measures.mapIndexedNotNull { index, measure ->
            val touched = measure.voices.any { voice -> voice.events.any { it.note_id in syncIds } }
            index.takeIf { touched }
        }
        var result = candidate
        for (index in affectedMeasures) {
            result = normalizeAccidentals(result, index)
        }
        return result
    }

    /**
     * 校对页“音名直选”：把所选音的书写音高改成 [step] + [alter]。
     *
     * 八度保持当前书写八度不变，之后可用现成的 ±8度 调八度。保留谱号八度位移
     * （如吉他 8vb：书写 C4 实音 C3），
     * 只改 `pitch_midi` 与 `step/alter/octave/pitch_name`，不动时值、onset、指法、
     * 连音线与延音状态。与 [transposeNote] 相同：所选音属于完整的延音链时整条链一起
     * 改到同一音高与拼写；受影响小节重算临时记号显示。
     * 休止符、装饰音、缺音高/拼写、未知音、alter 超出 -2..2、或目标超出 0..127 返回 null；
     * 目标与现状完全相同返回原乐谱（不升修订号）。
     */
    fun setNotePitch(score: Score, noteId: String, step: PitchStep, alter: Int): Score? {
        if (alter !in -2..2) return null
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        val oldSounding = event.pitch_midi ?: return null
        val oldWritten = writtenMidiOf(event) ?: return null
        val oldOctave = event.octave ?: return null
        val pitchClass = naturalPitchClass(step) + alter
        val targetOctave = oldOctave
        val targetWritten = 12 * (targetOctave + 1) + pitchClass
        if (targetWritten !in 0..127) return null
        val targetSounding = targetWritten - (oldWritten - oldSounding)
        if (targetSounding !in 0..127) return null

        val groupId = event.tie?.tie_group_id?.takeIf { it.isNotBlank() }
        val tieMembers = if (groupId == null) {
            emptyList()
        } else {
            score.measures.flatMap { it.voices }.flatMap { it.events }
                .filter { it.tie?.tie_group_id == groupId }
        }
        // 与 transposeNote 同一口径：链内有休止符/装饰音或缺音高/拼写时只改当前音，
        // 避免把不完整的事件也写成目标音高。
        val syncIds = if (
            tieMembers.size > 1 &&
            tieMembers.all {
                !it.is_rest && !it.is_grace && it.pitch_midi != null && it.step != null && it.octave != null
            }
        ) {
            tieMembers.mapTo(HashSet()) { it.note_id }
        } else {
            setOf(noteId)
        }
        val currentEvents = score.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { it.note_id in syncIds }
        val unchanged = currentEvents.isNotEmpty() && currentEvents.all {
            it.pitch_midi == targetSounding &&
                it.step == step &&
                it.alter == alter &&
                it.octave == targetOctave
        }
        if (unchanged) return score

        val suffix = when {
            alter > 0 -> "#".repeat(alter)
            alter < 0 -> "b".repeat(-alter)
            else -> ""
        }
        val name = "${step.wire}$suffix$targetOctave"
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(
                            events = voice.events.map { e ->
                                if (e.note_id !in syncIds) {
                                    e
                                } else {
                                    e.copy(
                                        pitch_midi = targetSounding,
                                        pitch_name = name,
                                        step = step,
                                        alter = alter,
                                        octave = targetOctave,
                                        accidental_display = null,
                                    )
                                }
                            },
                        )
                    },
                )
            },
        )
        val affectedMeasures = score.measures.mapIndexedNotNull { index, measure ->
            val touched = measure.voices.any { voice -> voice.events.any { it.note_id in syncIds } }
            index.takeIf { touched }
        }
        var result = candidate
        for (index in affectedMeasures) {
            result = normalizeAccidentals(result, index)
        }
        return result
    }

    /** 校对页竖向拖动的目标音（谱面音级 + 调号默认升降 + 发声音高）。 */
    data class DiatonicTarget(
        val step: PitchStep,
        val alter: Int,
        val octave: Int,
        val name: String,
        val soundingMidi: Int,
    )

    /**
     * 按住音符上下拖 [steps] 个「线/间」后的目标音（T-0507 第 48 批）。
     *
     * 一个线/间 = 一个自然音级（C D E F G A B 循环），八度随音级跨过 B/C 自动变化；
     * 目标音名的升降号取目标小节**生效调号**在该音名上的默认变化，不继承原音临时升降号
     * （例如 C 大调的 C♯4 向上拖一格得到 D4；G 大调的 E4 向上拖一格得到 F♯4）。
     * 发声音高沿用原音的谱号八度位移。休止符、装饰音、缺拼写或越界返回 null。
     */
    fun diatonicTarget(score: Score, noteId: String, steps: Int): DiatonicTarget? {
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        val step = event.step ?: return null
        val octave = event.octave ?: return null
        val oldSounding = event.pitch_midi ?: return null
        val oldWritten = writtenMidiOf(event) ?: return null
        val diatonic = octave * 7 + step.ordinal + steps
        if (diatonic < 0) return null
        val targetOctave = diatonic / 7
        val targetStep = PitchStep.values()[diatonic % 7]
        val fifths = effectiveKeySignature(score, event.measure_index)?.fifths ?: 0
        val targetAlter = keyAlterOf(targetStep.wire, fifths)
        val targetWritten = 12 * (targetOctave + 1) + naturalPitchClass(targetStep) + targetAlter
        if (targetWritten !in 0..127) return null
        val targetSounding = targetWritten - (oldWritten - oldSounding)
        if (targetSounding !in 0..127) return null
        return DiatonicTarget(
            step = targetStep,
            alter = targetAlter,
            octave = targetOctave,
            name = pitchNameOf(targetStep, targetAlter, targetOctave),
            soundingMidi = targetSounding,
        )
    }

    /**
     * 校对页「按住音符上下拖」：把 [noteId] 沿谱面线/间移动 [steps] 格并写回乐谱。
     *
     * 规则与 [diatonicTarget] 一致；延音链（同 tie_group_id）整条一起改，和 [setNotePitch]
     * 同一口径。音高变化后原弦号/品位/左手不再对应新音：清空弦、品、左手并解除该音的
     * 人工指法锁（其他音的人工指法不受影响），由校对页只重解本簇+相邻簇；
     * 右手 p/i/m/a 与音高无关，保留。受影响小节重算临时记号显示。
     */
    fun shiftDiatonic(score: Score, noteId: String, steps: Int): Score? {
        if (steps == 0) return score
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        val target = diatonicTarget(score, noteId, steps) ?: return null
        val groupId = event.tie?.tie_group_id?.takeIf { it.isNotBlank() }
        val tieMembers = if (groupId == null) {
            emptyList()
        } else {
            score.measures.flatMap { it.voices }.flatMap { it.events }
                .filter { it.tie?.tie_group_id == groupId }
        }
        val syncIds = if (
            tieMembers.size > 1 &&
            tieMembers.all {
                !it.is_rest && !it.is_grace && it.pitch_midi != null && it.step != null && it.octave != null
            }
        ) {
            tieMembers.mapTo(HashSet()) { it.note_id }
        } else {
            setOf(noteId)
        }
        val currentEvents = score.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { it.note_id in syncIds }
        val unchanged = currentEvents.isNotEmpty() && currentEvents.all {
            it.pitch_midi == target.soundingMidi &&
                it.step == target.step &&
                it.alter == target.alter &&
                it.octave == target.octave
        }
        if (unchanged) return score
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(
                            events = voice.events.map { e ->
                                if (e.note_id !in syncIds) {
                                    e
                                } else {
                                    e.copy(
                                        pitch_midi = target.soundingMidi,
                                        pitch_name = target.name,
                                        step = target.step,
                                        alter = target.alter,
                                        octave = target.octave,
                                        accidental_display = null,
                                        string_id = null,
                                        fret = null,
                                        left_finger = null,
                                        fingering_confidence = null,
                                        fingering_source = null,
                                    )
                                }
                            },
                        )
                    },
                )
            },
        )
        val affectedMeasures = score.measures.mapIndexedNotNull { index, measure ->
            val touched = measure.voices.any { voice -> voice.events.any { it.note_id in syncIds } }
            index.takeIf { touched }
        }
        var result = candidate
        for (index in affectedMeasures) {
            result = normalizeAccidentals(result, index)
        }
        return result
    }

    /**
     * 校对页「音符往前往后拖」：把 [noteId] 移到小节内 [newOnsetTick]（吸附后的拍点）。
     *
     * 只改起点，不移动其他音、不改小节长度；和弦成员（同 chord_id、同起点）一起移动；
     * 装饰音没有时值、不移动。起点为负或大于当前小节长度返回 null；原样返回 score。
     * 若移动后与同声部其他音重叠或超出小节，交给乐理校验标红提示。
     */
    fun moveNoteOnset(score: Score, noteId: String, newOnsetTick: Long): Score? {
        if (newOnsetTick < 0) return null
        var measureIndex = -1
        var voiceIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val measure = score.measures[mi]
            for (vi in measure.voices.indices) {
                val found = measure.voices[vi].events.firstOrNull { it.note_id == noteId }
                if (found != null) {
                    measureIndex = mi
                    voiceIndex = vi
                    target = found
                    break
                }
            }
            if (target != null) break
        }
        val event = target ?: return null
        if (event.is_grace) return null
        val measure = score.measures[measureIndex]
        if (newOnsetTick > measure.duration_ticks) return null
        if (event.onset_tick == newOnsetTick) return score
        val chordId = event.chord_id
        val targetIds = if (chordId != null) {
            measure.voices[voiceIndex].events
                .filter { it.chord_id == chordId && it.onset_tick == event.onset_tick }
                .map { it.note_id }
                .toSet()
        } else {
            setOf(noteId)
        }
        val newVoice = measure.voices[voiceIndex].copy(
            events = measure.voices[voiceIndex].events.map { e ->
                if (e.note_id in targetIds) e.copy(onset_tick = newOnsetTick) else e
            }.sortedWith(compareBy({ it.onset_tick }, { it.note_id })),
        )
        val newMeasures = score.measures.mapIndexed { index, m ->
            if (index == measureIndex) {
                m.copy(
                    voices = m.voices.mapIndexed { vi, voice ->
                        if (vi == voiceIndex) newVoice else voice
                    },
                )
            } else {
                m
            }
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = newMeasures,
        )
    }

    /**
     * 校对页左右拖动吸附的**基础网格**（2026-12-16 用户定稿，T-0507）。
     *
     * - 普通小节：十六分音符网格 = `ticks_per_quarter / 4`。
     * - 三连音小节：若小节内有 3:2 三连音事件（任意声部/休止），取这些小节的
     *   三连音时值的最小值作为网格（例如 3/4 里的九个三连音八分 = 160 tick）。
     *   不吸整拍，也不再按拍号取拍长——这样三连音与十六分都能落到各自的基础格。
     */
    fun onsetSnapGrid(score: Score, measureIndex: Int): Long {
        val tpq = score.ticks_per_quarter
        if (tpq <= 0) return 1L
        val sixteenth = (tpq.toLong() / 4).coerceAtLeast(1L)
        val measure = score.measures.getOrNull(measureIndex) ?: return sixteenth
        val tripletDurations = measure.voices
            .flatMap { it.events }
            .filter { it.duration_tick > 0 }
            .map { it.duration_tick }
            .filter { durationEditState(it, tpq)?.triplet == true }
        return tripletDurations.minOrNull()?.coerceAtLeast(1L) ?: sixteenth
    }

    /**
     * 把拖动得到的原始 tick 吸附到 [onsetSnapGrid] 网格，并夹在 `[0, maxOnsetTick]`。
     * `maxOnset` 通常是小节长度减去本音时值；结果保证不越过它。
     */
    fun snapOnsetToGrid(score: Score, measureIndex: Int, rawOnsetTick: Double, maxOnsetTick: Long): Long {
        val grid = onsetSnapGrid(score, measureIndex)
        val maxGridIndex = (maxOnsetTick.coerceAtLeast(0L) / grid)
        val wanted = (rawOnsetTick / grid).roundToLong().coerceIn(0L, maxGridIndex)
        return wanted * grid
    }

    /**
     * 小节级「时值不足」快修：把小节末尾补一条休止符到拍号要求的长度。
     *
     * 只处理**比拍号短**的情况；缺口必须能记成单个标准/附点/三连音休止符，否则返回 null
     * （界面会提示改用「改拍号」或逐音调整）。新休止符放在当前内容结束处，写进该小节
     * 第一个声部；小节长度改为拍号名义长度，后续小节起点重算。不自动改拍号。
     */
    fun fillMeasureGapWithRest(score: Score, measureIndex: Int): Score? {
        val measure = score.measures.getOrNull(measureIndex) ?: return null
        if (measure.voices.isEmpty()) return null
        val nominal = nominalMeasureTicks(score, measureIndex)
        val contentEnd = measure.voices
            .flatMap { it.events }
            .maxOfOrNull { it.onset_tick + it.duration_tick } ?: 0L
        if (measure.duration_ticks >= nominal && contentEnd >= nominal) return null
        val insertAt = contentEnd
        val gap = nominal - insertAt
        if (gap <= 0) return null
        if (durationPrettyLabel(gap, score.ticks_per_quarter) == null) return null
        val voice = measure.voices.minByOrNull { it.voice_index } ?: return null
        val allNoteIds = score.measures.flatMap { it.voices }.flatMap { it.events }
            .mapTo(HashSet()) { it.note_id }
        val partNumber = voice.events.firstOrNull()?.let { NOTE_SEQUENCE.matchEntire(it.note_id) }
            ?.groupValues?.get(1)?.toIntOrNull()
            ?: score.parts.indexOfFirst { it.part_id == voice.part_id }
                .let { if (it >= 0) it + 1 else 1 }
        val samePart = Regex("""^n${partNumber}-${measureIndex}-(\d+)$""")
        var seq = (measure.voices.flatMap { it.events }
            .mapNotNull { samePart.matchEntire(it.note_id)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull() ?: 0) + 1
        var newId = "n$partNumber-$measureIndex-$seq"
        while (newId in allNoteIds) {
            seq += 1
            newId = "n$partNumber-$measureIndex-$seq"
        }
        val rest = Event(
            note_id = newId,
            measure_index = measureIndex,
            voice_index = voice.voice_index,
            staff_index = voice.events.firstOrNull()?.staff_index ?: 0,
            onset_tick = insertAt,
            duration_tick = gap,
            pitch_midi = null,
            pitch_name = null,
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
            is_rest = true,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
            dots = if (durationEditState(gap, score.ticks_per_quarter)?.dotted == true) 1 else 0,
        )
        val newVoice = voice.copy(
            events = (voice.events + rest).sortedWith(compareBy({ it.onset_tick }, { it.note_id })),
        )
        val newVoices = measure.voices.map { if (it.voice_index == voice.voice_index) newVoice else it }
        val newMeasure = measure.copy(duration_ticks = nominal, voices = newVoices)
        val newMeasures = score.measures.mapIndexed { index, m -> if (index == measureIndex) newMeasure else m }
        var start = 0L
        val retimed = newMeasures.map { m ->
            val withStart = m.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }
        return score.copy(score_revision = score.score_revision + 1, measures = retimed)
    }

    /**
     * 所选音可切换的等音写法。
     *
     * 只有带升降号的音才提供另一个常用写法（如 C♯4 ↔ D♭4、E♯4 → F4、C♭4 → B3）；
     * 自然音返回 null，避免把 C4 改成 B♯3 这类记谱噪声。休止符、装饰音也没有等音写法。
     */
    fun enharmonicSpelling(score: Score, noteId: String): NoteSpelling? {
        val event = findEvent(score, noteId) ?: return null
        return enharmonicSpellingOf(event)
    }

    /**
     * 等音改写：只在同一个已发声音高下换记谱拼写。
     *
     * - 只改 `step/alter/octave/pitch_name`，不改 `pitch_midi`、时值、指法与连音线引用。
     * - 同一延音链的所有音一起改：MusicXML 的 tie 两端必须用同一拼写，不能让
     *   一端 C♯、另一端 D♭。
     * - 受影响小节重算临时记号显示（沿用 transposeNote 的 `normalizeAccidentals` 口径）。
     * - 自然音、休止符、装饰音、未知音，以及链内发声音高/书写八度不一致的状态返回 null。
     */
    fun toggleNoteSpelling(score: Score, noteId: String): Score? {
        val event = findEvent(score, noteId) ?: return null
        val target = enharmonicSpellingOf(event) ?: return null
        val eventWritten = writtenMidiOf(event) ?: return null
        val eventSounding = event.pitch_midi ?: return null
        val groupId = event.tie?.tie_group_id?.takeIf { it.isNotBlank() }
        val affected = if (groupId == null) {
            listOf(event)
        } else {
            score.measures
                .flatMap { it.voices }
                .flatMap { it.events }
                .filter { it.tie?.tie_group_id == groupId }
        }
        for (item in affected) {
            if (item.is_rest || item.is_grace) return null
            if (writtenMidiOf(item) != eventWritten) return null
            if (item.pitch_midi != eventSounding) return null
        }
        val ids = affected.map { it.note_id }.toSet()
        val affectedMeasures = affected.map { it.measure_index }.distinct().sorted()
        var candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(
                            events = voice.events.map { e ->
                                if (e.note_id !in ids) {
                                    e
                                } else {
                                    e.copy(
                                        pitch_name = target.name,
                                        step = target.step,
                                        alter = target.alter,
                                        octave = target.octave,
                                        accidental_display = null,
                                    )
                                }
                            },
                        )
                    },
                )
            },
        )
        for (measureIndex in affectedMeasures) {
            candidate = normalizeAccidentals(candidate, measureIndex)
        }
        return candidate
    }

    private fun enharmonicSpellingOf(event: Event): NoteSpelling? {
        if (event.is_rest || event.is_grace) return null
        val step = event.step ?: return null
        val alter = event.alter ?: 0
        val octave = event.octave ?: return null
        // 自然音不提供等音写法；升降号音（含重升/重降）才需要改写。
        if (alter == 0) return null
        val written = writtenMidiOf(event) ?: return null
        return commonSpellings(written).firstOrNull {
            it.step != step || it.alter != alter || it.octave != octave
        }
    }

    /** 与 writtenMidi 等音的常用拼写：自然音和单个升/降号，按音名字母序排列。 */
    private fun commonSpellings(writtenMidi: Int): List<NoteSpelling> {
        val result = mutableListOf<NoteSpelling>()
        for (step in PitchStep.values()) {
            val natural = when (step) {
                PitchStep.C -> 0
                PitchStep.D -> 2
                PitchStep.E -> 4
                PitchStep.F -> 5
                PitchStep.G -> 7
                PitchStep.A -> 9
                PitchStep.B -> 11
            }
            for (alter in -1..1) {
                val remainder = writtenMidi - natural - alter
                if (remainder % 12 != 0) continue
                val octave = remainder / 12 - 1
                if (octave !in -1..9) continue
                val suffix = when {
                    alter > 0 -> "#".repeat(alter)
                    alter < 0 -> "b".repeat(-alter)
                    else -> ""
                }
                result.add(NoteSpelling(step, alter, octave, "${step.wire}$suffix$octave"))
            }
        }
        return result
    }

    /**
     * 逐音修正时值：把目标音的时值改成 [durationTick]，同一时值的后续事件同步前后移动，
     * 并重算小节长度与后续小节起始 tick。
     *
     * - 目标和弦成员共享新时值（一个和弦各音必须同时值）。
     * - 后续事件按 delta 平移，保持原相对节奏；若平移后会落到目标音之前则拒绝。
     * - 小节长度取各声部内容结束的最大值（与解析器口径一致），后续小节 start_tick 顺延。
     * - 装饰音时值固定为 0，拒绝修改；休止符允许改时值。
     */
    fun setNoteDuration(score: Score, noteId: String, durationTick: Long): Score? {
        if (durationTick <= 0) return null
        var measureIndex = -1
        var voiceIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val measure = score.measures[mi]
            for (vi in measure.voices.indices) {
                val found = measure.voices[vi].events.firstOrNull { it.note_id == noteId }
                if (found != null) {
                    measureIndex = mi
                    voiceIndex = vi
                    target = found
                    break
                }
            }
            if (target != null) break
        }
        val event = target ?: return null
        if (event.is_grace) return null
        if (event.duration_tick == durationTick) return score

        val chordId = event.chord_id
        val delta = durationTick - event.duration_tick
        val editedMeasure = score.measures[measureIndex]
        val editedVoice = editedMeasure.voices[voiceIndex]
        val targetIds = if (chordId != null) {
            editedVoice.events
                .filter { it.chord_id == chordId && it.onset_tick == event.onset_tick }
                .map { it.note_id }
                .toSet()
        } else {
            setOf(noteId)
        }
        val shiftedEvents = ArrayList<Event>(editedVoice.events.size)
        for (e in editedVoice.events) {
            val edited = when {
                e.note_id in targetIds -> e.copy(duration_tick = durationTick)
                e.onset_tick > event.onset_tick -> {
                    val shifted = e.onset_tick + delta
                    if (shifted < event.onset_tick) return null
                    e.copy(onset_tick = shifted)
                }
                else -> e
            }
            shiftedEvents += edited
        }
        val newVoice = editedVoice.copy(
            events = shiftedEvents.sortedWith(compareBy({ it.onset_tick }, { it.note_id })),
        )
        val newVoices = editedMeasure.voices.mapIndexed { index, voice ->
            if (index == voiceIndex) newVoice else voice
        }
        val contentEnd = newVoices
            .flatMap { it.events }
            .maxOfOrNull { it.onset_tick + it.duration_tick }
        val newMeasure = editedMeasure.copy(
            duration_ticks = contentEnd ?: editedMeasure.duration_ticks,
            voices = newVoices,
        )
        val newMeasures = score.measures.mapIndexed { index, measure ->
            if (index == measureIndex) newMeasure else measure
        }
        var start = 0L
        val retimed = newMeasures.map { measure ->
            val withStart = measure.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = retimed,
        )
    }

    /**
     * 删除一个音（或休止符）事件，用于修掉识别多出来的音。
     *
     * 只删事件本身，不挪动其他音的 onset；删除后按与解析器相同的口径重算所在小节
     * 长度（取各声部 `onset + duration` 的最大值；空了就退回拍号名义长度），并顺延
     * 后续小节的 `start_tick`，使导出再导入得到同一拍内位置。
     *
     * 引用清理：
     * - 删掉的音若是某条延音链的一员，同链其余音的 `tie` 全部清空（避免留下没有对端的
     *   延音标记）；
     * - 引用该音的连音线整条移除，其他事件 `slur_ids` 里的引用同步去掉（避免悬挂引用）；
     * - 删掉的是和弦头时，把 `chord_id` 重新锚到仍保留的第一个音（只有一个音就清成
     *   null），保持余下和弦音同时发声，导出也不会出现没有头的 `<chord/>`。
     *
     * 找不到该音返回 null；装饰音、休止符与其他事件一样可删。
     */
    fun deleteNote(score: Score, noteId: String): Score? {
        var measureIndex = -1
        var voiceIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val measure = score.measures[mi]
            for (vi in measure.voices.indices) {
                val found = measure.voices[vi].events.firstOrNull { it.note_id == noteId }
                if (found != null) {
                    measureIndex = mi
                    voiceIndex = vi
                    target = found
                    break
                }
            }
            if (target != null) break
        }
        val event = target ?: return null

        val removedSlurIds = score.slurs
            .filter { it.from_note_id == noteId || it.to_note_id == noteId }
            .map { it.slur_id }
            .toSet()
        val removedTieGroup = event.tie?.tie_group_id
        val deletedChordId = event.chord_id

        fun cleanup(e: Event): Event {
            var next = e
            if (removedTieGroup != null && next.tie?.tie_group_id == removedTieGroup) {
                next = next.copy(tie = null)
            }
            if (removedSlurIds.isNotEmpty() && next.slur_ids.any { it in removedSlurIds }) {
                next = next.copy(slur_ids = next.slur_ids.filterNot { it in removedSlurIds })
            }
            return next
        }

        val cleaned = score.measures.mapIndexed { mi, measure ->
            measure.copy(
                voices = measure.voices.mapIndexed { vi, voice ->
                    val remaining = voice.events
                        .filter { it.note_id != noteId }
                        .map(::cleanup)
                    val events = if (mi == measureIndex && vi == voiceIndex && deletedChordId != null) {
                        reanchorChord(remaining, deletedChordId)
                    } else {
                        remaining
                    }
                    voice.copy(events = events)
                },
            )
        }
        val editedMeasure = cleaned[measureIndex]
        val contentEnd = editedMeasure.voices
            .flatMap { it.events }
            .maxOfOrNull { it.onset_tick + it.duration_tick }
        val newMeasure = editedMeasure.copy(
            duration_ticks = contentEnd ?: nominalMeasureTicks(score, measureIndex),
        )
        val newMeasures = cleaned.mapIndexed { index, measure ->
            if (index == measureIndex) newMeasure else measure
        }
        var start = 0L
        val retimed = newMeasures.map { measure ->
            val withStart = measure.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = retimed,
            slurs = score.slurs.filter { it.slur_id !in removedSlurIds },
        )
    }

    /**
     * 删除整小节，用于修掉识别多出来的小节。
     *
     * 规则：
     * - 只移除目标小节里的全部音符/休止，保留其余事件的原 `note_id`（同一次编辑内仍稳定）；
     *   其余事件的外层 `measure_index` 与小节的 `measure_index` 重新从 0 连续编号。
     * - 小节 `number`（显示用小节号）原样保留，不因结构编辑改写印刷小节号；后续小节内容
     *   长度不变，`start_tick` 从 0 重新累加。
     * - 删除小节内任何延音线成员时，清空同延音链剩余成员的 `tie`；被删事件引用的连音线
     *   整条移除并从其余事件的 `slur_ids` 中去掉，避免悬挂引用。
     * - 保持每个保留小节原来生效的调号与拍号：删除带声明的小节后，如果下一小节没有自己的
     *   声明，就在其新位置补一条，避免后续音乐被错误继承。声明只做删除/下标平移/必要补写。
     * - 反复与二房的起止小节下标随删除平移；端点就是被删小节时，起点顺延到下一小节、
     *   终点收回到上一小节，收拢成空区间则整条移除。跳转（D.C./D.S./Fine/To Coda）的发出
     *   小节、目标、Fine 或 Coda 指向被删小节时整条移除，其余跳转下标平移。
     * - 速度、排练记号在小节内时随该小节一起移除，其余下标平移；`unparsed_nodes` 的
     *   `measure[n]` 路径同样删除或前移，避免导出时把片段写进错误的小节。
     *
     * 只要还至少保留一个小节，任何合法下标可删；越界或只剩一个小节时返回 null。
     */
    fun deleteMeasure(score: Score, measureIndex: Int): Score? {
        if (score.measures.size <= 1) return null
        if (measureIndex !in score.measures.indices) return null

        val deletedMeasure = score.measures[measureIndex]
        val deletedEvents = deletedMeasure.voices.flatMap { it.events }
        val deletedNoteIds = deletedEvents.mapTo(HashSet()) { it.note_id }
        val deletedTieGroups = deletedEvents.mapNotNull { it.tie?.tie_group_id }.toSet()
        val removedSlurIds = score.slurs
            .filter { it.from_note_id in deletedNoteIds || it.to_note_id in deletedNoteIds }
            .map { it.slur_id }
            .toSet()

        val remaining = score.measures.filterIndexed { index, _ -> index != measureIndex }
        val newMeasureCount = remaining.size
        val withIndexes = remaining.mapIndexed { newIndex, measure ->
            measure.copy(
                measure_index = newIndex,
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { original ->
                            var event = original.copy(measure_index = newIndex)
                            val group = event.tie?.tie_group_id
                            if (group != null && group in deletedTieGroups) {
                                event = event.copy(tie = null)
                            }
                            if (removedSlurIds.isNotEmpty() && event.slur_ids.any { it in removedSlurIds }) {
                                event = event.copy(
                                    slur_ids = event.slur_ids.filterNot { it in removedSlurIds },
                                )
                            }
                            event
                        },
                    )
                },
            )
        }
        var start = 0L
        val retimed = withIndexes.map { measure ->
            val withStart = measure.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }

        // 保住每个保留小节原先生效的调号/拍号，而不是简单继承被删小节之前的声明。
        val remappedKeys = score.key_signatures
            .filter { it.measure_index != measureIndex }
            .map { key ->
                key.copy(measure_index = if (key.measure_index > measureIndex) key.measure_index - 1 else key.measure_index)
            }
            .sortedBy { it.measure_index }
            .toMutableList()
        val remappedTimes = score.time_signatures
            .filter { it.measure_index != measureIndex }
            .map { time ->
                time.copy(measure_index = if (time.measure_index > measureIndex) time.measure_index - 1 else time.measure_index)
            }
            .sortedBy { it.measure_index }
            .toMutableList()
        for (newIndex in 0 until newMeasureCount) {
            val oldIndex = if (newIndex >= measureIndex) newIndex + 1 else newIndex
            val wantedKey = effectiveKeySignature(score, oldIndex)
            val currentKey = remappedKeys.lastOrNull { it.measure_index <= newIndex }
            if (wantedKey != null &&
                (currentKey == null || currentKey.fifths != wantedKey.fifths || currentKey.mode != wantedKey.mode)
            ) {
                remappedKeys.removeAll { it.measure_index == newIndex }
                remappedKeys += KeySignature(newIndex, wantedKey.fifths, wantedKey.mode)
                remappedKeys.sortBy { it.measure_index }
            }
            val wantedTime = effectiveTimeSignature(score, oldIndex)
            val currentTime = remappedTimes.lastOrNull { it.measure_index <= newIndex }
            if (wantedTime != null &&
                (currentTime == null || currentTime.beats != wantedTime.beats || currentTime.beat_type != wantedTime.beat_type)
            ) {
                remappedTimes.removeAll { it.measure_index == newIndex }
                remappedTimes += TimeSignature(newIndex, wantedTime.beats, wantedTime.beat_type)
                remappedTimes.sortBy { it.measure_index }
            }
        }

        fun mappedStart(oldIndex: Int): Int = if (oldIndex <= measureIndex) oldIndex else oldIndex - 1

        fun mappedEnd(oldIndex: Int): Int = if (oldIndex < measureIndex) oldIndex else oldIndex - 1

        fun validRange(from: Int, to: Int): Boolean = from in 0 until newMeasureCount && to in 0 until newMeasureCount

        val repeats = score.playback_map.repeats.mapNotNull { repeat ->
            val from = mappedStart(repeat.from_measure_index)
            val to = mappedEnd(repeat.to_measure_index)
            if (!validRange(from, to) || from > to) null else repeat.copy(from_measure_index = from, to_measure_index = to)
        }
        val voltas = score.playback_map.voltas.mapNotNull { volta ->
            val from = mappedStart(volta.from_measure_index)
            val to = mappedEnd(volta.to_measure_index)
            if (!validRange(from, to) || from > to) null else volta.copy(from_measure_index = from, to_measure_index = to)
        }
        val jumps = score.playback_map.jumps
            .filter { jump ->
                jump.from_measure_index != measureIndex &&
                    jump.target_measure_index != measureIndex &&
                    jump.fine_measure_index != measureIndex &&
                    jump.coda_measure_index != measureIndex
            }
            .map { jump ->
                fun mappedPoint(index: Int?): Int? =
                    index?.let { if (it > measureIndex) it - 1 else it }
                jump.copy(
                    from_measure_index = if (jump.from_measure_index > measureIndex) jump.from_measure_index - 1 else jump.from_measure_index,
                    target_measure_index = mappedPoint(jump.target_measure_index),
                    fine_measure_index = mappedPoint(jump.fine_measure_index),
                    coda_measure_index = mappedPoint(jump.coda_measure_index),
                )
            }
        val tempoMap = score.tempo_map
            .filter { it.measure_index != measureIndex }
            .map { mark ->
                mark.copy(measure_index = if (mark.measure_index > measureIndex) mark.measure_index - 1 else mark.measure_index)
            }
        val rehearsals = score.rehearsal_marks
            .filter { it.measure_index != measureIndex }
            .map { mark ->
                mark.copy(measure_index = if (mark.measure_index > measureIndex) mark.measure_index - 1 else mark.measure_index)
            }

        return score.copy(
            score_revision = score.score_revision + 1,
            measures = retimed,
            playback_map = score.playback_map.copy(repeats = repeats, voltas = voltas, jumps = jumps),
            slurs = score.slurs.filter { it.slur_id !in removedSlurIds },
            tempo_map = tempoMap,
            key_signatures = remappedKeys,
            time_signatures = remappedTimes,
            rehearsal_marks = rehearsals,
            harmonies = score.harmonies
                .filter { it.measure_index != measureIndex }
                .map { mark ->
                    if (mark.measure_index > measureIndex) {
                        mark.copy(measure_index = mark.measure_index - 1)
                    } else {
                        mark
                    }
                },
            unparsed_nodes = remapUnparsedAfterMeasureDeletion(score.unparsed_nodes, measureIndex),
        )
    }

    /** 把 unparsed 路径里的 `/measure[n]`（1 起）按整小节删除重映射；被删小节的片段丢弃。 */
    private fun remapUnparsedAfterMeasureDeletion(nodes: List<UnparsedNode>, deletedIndex: Int): List<UnparsedNode> {
        val measureSegment = Regex("""measure\[(\d+)\]""")
        return nodes.mapNotNull { node ->
            var insideDeleted = false
            val newParent = measureSegment.replace(node.parent_path) { match ->
                val oldNumber = match.groupValues[1].toIntOrNull()
                when {
                    oldNumber == null -> match.value
                    oldNumber == deletedIndex + 1 -> {
                        insideDeleted = true
                        match.value
                    }
                    oldNumber > deletedIndex + 1 -> "measure[${oldNumber - 1}]"
                    else -> match.value
                }
            }
            if (insideDeleted) null else node.copy(parent_path = newParent)
        }
    }

    // ── 小节结构编辑：拆分与合并 ───────────────────────────────────────────

    /**
     * 选中的音能否作为拆分点（拆分点就是它的起点）。返回 null 表示可以拆。
     *
     * 拆分点之前必须至少有一个普通事件恰好收在拆分点（否则导出时该小节的
     * `duration_ticks` 会因为内容不足而被解析器缩短），并且不能有普通音符或休止
     * 跨过拆分点（模型里一个事件不能跨小节）。
     */
    fun splitBlockReason(score: Score, measureIndex: Int, tickInMeasure: Long): String? {
        val measure = score.measures.getOrNull(measureIndex) ?: return "小节下标越界"
        if (tickInMeasure <= 0L) return "拆分点在小节起点，前面没有可拆的内容"
        if (tickInMeasure >= measure.duration_ticks) return "拆分点必须在小节结束之前"
        var crosses = false
        var firstEnd = 0L
        for (voice in measure.voices) {
            for (event in voice.events) {
                if (event.is_grace) continue
                val end = event.onset_tick + event.duration_tick
                if (event.onset_tick < tickInMeasure) {
                    if (end > tickInMeasure) crosses = true
                    if (end > firstEnd) firstEnd = end
                }
            }
        }
        if (crosses) return "有音符跨过拆分点，先改时值或改选其它音"
        if (firstEnd != tickInMeasure) return "拆分点前的内容没有刚好收在小节线上，请改选下一拍的音"
        return null
    }

    /**
     * 在 [tickInMeasure] 处把 [measureIndex] 小节拆成两个小节：起点在拆分点之前的事件
     * 留在原小节，起点不早于拆分点的事件移到新小节并把 `onset_tick` 减去拆分点。
     *
     * - 原小节 `duration_ticks = tickInMeasure`，新小节长度是余下部分；两个小节的
     *   `start_tick` 与后续小节从 0 重新累加。首小节沿用原显示小节号，新小节号
     *   由原小节号加 a/b/… 后缀得到（与现有小节号冲突时继续递增，不改动其它小节号）。
     * - 延音线、连音线、和弦、指法、力度等随事件原样移动；拆分可以落在一个音的起点，
     *   这样跨小节的延音/连音仍然合法。
     * - 调号/拍号声明只在原小节之后的下标 +1；两半都沿用原小节原有生效值，不新增或删除声明。
     * - 速度记号按小节内 tick 归入两半（`tick >= 拆分点` 的减去拆分点移入新小节）；
     *   排练记号没有小节内 tick，留在原小节（后面小节的下标 +1）。
     * - 反复/二房：起点在原小节之下标不动，终点等于原小节时延到新小节，其余下标整体 +1。
     *   跳转的发出处与 Fine 是“奏完本小节后”触发，落在原小节时移到新小节；D.C./D.S. 目标、
     *   To Coda 目标和 Coda 起点是“小节起点”定位，落在原小节时留在原小节，其余下标整体 +1。
     * - `unparsed_nodes` 中大于原小节号的 `measure[n]` 路径 +1；原小节的片段留作前半。
     *
     * 非法下标或阻断条件（见 [splitBlockReason]）返回 null。
     */
    fun splitMeasure(score: Score, measureIndex: Int, tickInMeasure: Long): Score? {
        if (splitBlockReason(score, measureIndex, tickInMeasure) != null) return null
        val measure = score.measures[measureIndex]
        val cut = tickInMeasure
        val firstVoices = measure.voices.map { voice ->
            voice.copy(
                events = voice.events
                    .filter { it.onset_tick < cut }
                    .map { it.copy(measure_index = measureIndex) },
            )
        }
        val secondVoices = measure.voices.map { voice ->
            voice.copy(
                events = voice.events
                    .filter { it.onset_tick >= cut }
                    .map { it.copy(measure_index = measureIndex + 1, onset_tick = it.onset_tick - cut) },
            )
        }
        val first = measure.copy(
            measure_index = measureIndex,
            duration_ticks = cut,
            voices = firstVoices,
        )
        val second = measure.copy(
            measure_index = measureIndex + 1,
            number = uniqueMeasureNumber(score, measure.number),
            duration_ticks = measure.duration_ticks - cut,
            voices = secondVoices,
        )
        val rebuilt = ArrayList<Measure>(score.measures.size + 1)
        score.measures.forEachIndexed { index, current ->
            when {
                index < measureIndex -> rebuilt += current
                index == measureIndex -> {
                    rebuilt += first
                    rebuilt += second
                }
                else -> rebuilt += current.copy(
                    measure_index = index + 1,
                    voices = current.voices.map { voice ->
                        voice.copy(events = voice.events.map { it.copy(measure_index = index + 1) })
                    },
                )
            }
        }
        val startShift: (Int) -> Int = { index -> if (index > measureIndex) index + 1 else index }
        val endShift: (Int) -> Int = { index -> if (index >= measureIndex) index + 1 else index }
        val playback = score.playback_map
        val repeats = playback.repeats.map { repeat ->
            repeat.copy(
                from_measure_index = startShift(repeat.from_measure_index),
                to_measure_index = endShift(repeat.to_measure_index),
            )
        }
        val voltas = playback.voltas.map { volta ->
            volta.copy(
                from_measure_index = startShift(volta.from_measure_index),
                to_measure_index = endShift(volta.to_measure_index),
            )
        }
        val jumps = playback.jumps.map { jump ->
            jump.copy(
                // Coda 记号本身只是“Coda 段从这里开始”的定位标记（见 PlaybackExpander），
                // 算小节起点；其余跳转的发出处与 Fine 都是奏完本小节后触发，算小节结束。
                from_measure_index = if (jump.kind == JumpKind.CODA) {
                    startShift(jump.from_measure_index)
                } else {
                    endShift(jump.from_measure_index)
                },
                target_measure_index = jump.target_measure_index?.let(startShift),
                fine_measure_index = jump.fine_measure_index?.let(endShift),
                coda_measure_index = jump.coda_measure_index?.let(startShift),
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = withRecomputedStartTicks(rebuilt),
            playback_map = playback.copy(repeats = repeats, voltas = voltas, jumps = jumps),
            tempo_map = score.tempo_map.map { mark ->
                when {
                    mark.measure_index < measureIndex -> mark
                    mark.measure_index == measureIndex && mark.tick_in_measure < cut -> mark
                    mark.measure_index == measureIndex -> mark.copy(
                        measure_index = measureIndex + 1,
                        tick_in_measure = mark.tick_in_measure - cut,
                    )
                    else -> mark.copy(measure_index = mark.measure_index + 1)
                }
            },
            key_signatures = score.key_signatures.map {
                if (it.measure_index > measureIndex) it.copy(measure_index = it.measure_index + 1) else it
            },
            time_signatures = score.time_signatures.map {
                if (it.measure_index > measureIndex) it.copy(measure_index = it.measure_index + 1) else it
            },
            rehearsal_marks = score.rehearsal_marks.map {
                if (it.measure_index > measureIndex) it.copy(measure_index = it.measure_index + 1) else it
            },
            harmonies = score.harmonies.map { mark ->
                when {
                    mark.measure_index < measureIndex -> mark
                    mark.measure_index == measureIndex && mark.tick_in_measure < cut -> mark
                    mark.measure_index == measureIndex -> mark.copy(
                        measure_index = measureIndex + 1,
                        tick_in_measure = mark.tick_in_measure - cut,
                    )
                    else -> mark.copy(measure_index = mark.measure_index + 1)
                }
            },
            unparsed_nodes = remapUnparsedAfterMeasureSplit(score.unparsed_nodes, measureIndex),
        )
    }

    /**
     * [measureIndex] 与下一小节能否合并；返回 null 表示可以合并。
     *
     * 下一小节如果改调号/拍号（在合并后就会变成小节中途换调/换拍，模型无法表达），
     * 或者它是反复/二房起点、跳转目标/Coda 起点（这些定位需要小节起点，合并后落在
     * 小节内部），就不允许合并。
     */
    fun mergeBlockReason(score: Score, measureIndex: Int): String? {
        if (measureIndex !in score.measures.indices) return "小节下标越界"
        if (measureIndex + 1 !in score.measures.indices) return "已是最后一小节，没有下一小节可合并"
        val firstKey = effectiveKeySignature(score, measureIndex)
        val firstKeyFifths = firstKey?.fifths
        val firstKeyMode = firstKey?.mode
        if (score.key_signatures.any {
                it.measure_index == measureIndex + 1 &&
                    (it.fifths != firstKeyFifths || it.mode != firstKeyMode)
            }
        ) {
            return "下一小节改调号，合并后无法表示小节中途换调"
        }
        val firstTime = effectiveTimeSignature(score, measureIndex)
        val firstTimeBeats = firstTime?.beats
        val firstTimeBeatType = firstTime?.beat_type
        if (score.time_signatures.any {
                it.measure_index == measureIndex + 1 &&
                    (it.beats != firstTimeBeats || it.beat_type != firstTimeBeatType)
            }
        ) {
            return "下一小节改拍号，合并后无法表示小节中途换拍"
        }
        val playback = score.playback_map
        if (playback.repeats.any { it.from_measure_index == measureIndex + 1 }) {
            return "下一小节是反复起点，合并后无法表示"
        }
        if (playback.voltas.any { it.from_measure_index == measureIndex + 1 }) {
            return "下一小节是二房起点，合并后无法表示"
        }
        if (playback.jumps.any {
                it.target_measure_index == measureIndex + 1 || it.coda_measure_index == measureIndex + 1
            }
        ) {
            return "下一小节是跳转目标，合并后无法表示"
        }
        return null
    }

    /**
     * 把 [measureIndex] 与下一小节合并成一个：第一小节保留显示小节号、调号/拍号声明
     * 与原有事件；第二小节的事件整体后移第一小节的 `duration_ticks`，并入相同
     * `(part_id, voice_index, staff_index)` 的声部（没有对应声部就新建）。
     *
     * - 合并后小节长度是两小节长度之和，后续小节下标 -1、`start_tick` 重算。
     * - 下一小节与第一小节相同的调号/拍号声明被吸收掉（不再重复写）；之后声明下标 -1。
     *   改调号/改拍号的下一小节会被 [mergeBlockReason] 拒绝。
     * - 速度记号保留小节内位置（加上第一小节长度）；排练记号没有小节内 tick，
     *   下一小节的排练记号移到合并后小节起点（限制见交接文档）。
     * - 反复/二房/跳转的“小节结束”锚点（`to`、跳转发声处、Fine）落在下一小节时收拢到
     *   合并后的下标；开始/目标类锚点会被拒绝（见 [mergeBlockReason]）。
     * - `unparsed_nodes`：下一小节的路径并入合并后小节，更大小节号 -1；同一父路径下
     *   先第一小节、再第二小节的片段重新编号 `order_index`，避免重复。
     *
     * 阻断条件或非法下标返回 null。
     */
    fun mergeWithNextMeasure(score: Score, measureIndex: Int): Score? {
        if (mergeBlockReason(score, measureIndex) != null) return null
        val first = score.measures[measureIndex]
        val second = score.measures[measureIndex + 1]
        val offset = first.duration_ticks
        val mergedVoices = ArrayList<Voice>()
        val voiceSlots = LinkedHashMap<String, Int>()
        fun voiceKey(voice: Voice): String = "${voice.part_id}\u0000${voice.voice_index}\u0000${voice.staff_index}"
        for (voice in first.voices) {
            voiceSlots[voiceKey(voice)] = mergedVoices.size
            mergedVoices += voice.copy(events = voice.events.map { it.copy(measure_index = measureIndex) })
        }
        for (voice in second.voices) {
            val moved = voice.events.map {
                it.copy(measure_index = measureIndex, onset_tick = it.onset_tick + offset)
            }
            val slot = voiceSlots[voiceKey(voice)]
            if (slot == null) {
                voiceSlots[voiceKey(voice)] = mergedVoices.size
                mergedVoices += voice.copy(
                    events = moved.sortedWith(compareBy<Event>({ it.onset_tick }, { it.note_id })),
                )
            } else {
                val existing = mergedVoices[slot]
                mergedVoices[slot] = existing.copy(
                    events = (existing.events + moved)
                        .sortedWith(compareBy<Event>({ it.onset_tick }, { it.note_id })),
                )
            }
        }
        val merged = first.copy(
            measure_index = measureIndex,
            duration_ticks = offset + second.duration_ticks,
            voices = mergedVoices,
        )
        val rebuilt = ArrayList<Measure>(score.measures.size - 1)
        score.measures.forEachIndexed { index, current ->
            when {
                index == measureIndex -> rebuilt += merged
                index == measureIndex + 1 -> {}
                index > measureIndex + 1 -> rebuilt += current.copy(
                    measure_index = index - 1,
                    voices = current.voices.map { voice ->
                        voice.copy(events = voice.events.map { it.copy(measure_index = index - 1) })
                    },
                )
                else -> rebuilt += current
            }
        }
        val anchor: (Int) -> Int = { old ->
            when {
                old > measureIndex + 1 -> old - 1
                old == measureIndex + 1 -> measureIndex
                else -> old
            }
        }
        val playback = score.playback_map
        val repeats = playback.repeats.map {
            it.copy(
                from_measure_index = anchor(it.from_measure_index),
                to_measure_index = anchor(it.to_measure_index),
            )
        }
        val voltas = playback.voltas.map {
            it.copy(
                from_measure_index = anchor(it.from_measure_index),
                to_measure_index = anchor(it.to_measure_index),
            )
        }
        val jumps = playback.jumps.map { jump ->
            jump.copy(
                from_measure_index = anchor(jump.from_measure_index),
                target_measure_index = jump.target_measure_index?.let(anchor),
                fine_measure_index = jump.fine_measure_index?.let(anchor),
                coda_measure_index = jump.coda_measure_index?.let(anchor),
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = withRecomputedStartTicks(rebuilt),
            playback_map = playback.copy(repeats = repeats, voltas = voltas, jumps = jumps),
            tempo_map = score.tempo_map.map { mark ->
                when {
                    mark.measure_index == measureIndex + 1 -> mark.copy(
                        measure_index = measureIndex,
                        tick_in_measure = mark.tick_in_measure + offset,
                    )
                    mark.measure_index > measureIndex + 1 -> mark.copy(measure_index = mark.measure_index - 1)
                    else -> mark
                }
            },
            key_signatures = score.key_signatures
                .filterNot { it.measure_index == measureIndex + 1 }
                .map { if (it.measure_index > measureIndex + 1) it.copy(measure_index = it.measure_index - 1) else it },
            time_signatures = score.time_signatures
                .filterNot { it.measure_index == measureIndex + 1 }
                .map { if (it.measure_index > measureIndex + 1) it.copy(measure_index = it.measure_index - 1) else it },
            rehearsal_marks = score.rehearsal_marks.map { mark ->
                when {
                    mark.measure_index == measureIndex + 1 -> mark.copy(measure_index = measureIndex)
                    mark.measure_index > measureIndex + 1 -> mark.copy(measure_index = mark.measure_index - 1)
                    else -> mark
                }
            },
            harmonies = score.harmonies.map { mark ->
                when {
                    mark.measure_index == measureIndex + 1 -> mark.copy(
                        measure_index = measureIndex,
                        tick_in_measure = mark.tick_in_measure + offset,
                    )
                    mark.measure_index > measureIndex + 1 -> mark.copy(measure_index = mark.measure_index - 1)
                    else -> mark
                }
            },
            unparsed_nodes = remapUnparsedAfterMeasureMerge(score.unparsed_nodes, measureIndex),
        )
    }

    /** 小节显示号：沿用基准号；冲突时依次试 a、b、…、z、aa…，不改其它小节号。 */
    private fun uniqueMeasureNumber(score: Score, base: String): String {
        val taken = score.measures.mapTo(HashSet()) { it.number }
        if (base !in taken) return base
        var suffix = 0
        while (true) {
            val candidate = base + letterSuffix(suffix)
            if (candidate !in taken) return candidate
            suffix++
        }
    }

    private fun letterSuffix(index: Int): String {
        var n = index
        val letters = StringBuilder()
        while (true) {
            letters.append('a' + (n % 26))
            n = n / 26 - 1
            if (n < 0) break
        }
        return letters.reverse().toString()
    }

    private fun withRecomputedStartTicks(measures: List<Measure>): List<Measure> {
        var start = 0L
        return measures.map { measure ->
            val timed = measure.copy(start_tick = start)
            start += timed.duration_ticks
            timed
        }
    }

    /** 拆小节：原小节之后的 `measure[n]`（1 起）路径 +1；原小节的片段留在前半。 */
    private fun remapUnparsedAfterMeasureSplit(nodes: List<UnparsedNode>, splitIndex: Int): List<UnparsedNode> {
        val measureSegment = Regex("""measure\[(\d+)\]""")
        return nodes.map { node ->
            node.copy(
                parent_path = measureSegment.replace(node.parent_path) { match ->
                    val oldNumber = match.groupValues[1].toIntOrNull()
                    if (oldNumber != null && oldNumber > splitIndex + 1) {
                        "measure[${oldNumber + 1}]"
                    } else {
                        match.value
                    }
                },
            )
        }
    }

    private data class UnparsedMergeEntry(
        val node: UnparsedNode,
        val originMeasure: Int?,
        val position: Int,
    )

    /**
     * 合并小节：原第二小节的 `measure[n]` 路径并入第一小节（n = mergedIndex + 2 → mergedIndex + 1），
     * 之后的小节号 -1；两个小节的片段落在同一父路径时按“先第一小节、后第二小节”重排 order_index。
     */
    private fun remapUnparsedAfterMeasureMerge(nodes: List<UnparsedNode>, mergedIndex: Int): List<UnparsedNode> {
        val measureSegment = Regex("""measure\[(\d+)\]""")
        val entries = nodes.mapIndexed { position, node ->
            var origin: Int? = null
            val newParent = measureSegment.replace(node.parent_path) { match ->
                val oldNumber = match.groupValues[1].toIntOrNull()
                if (oldNumber == null) {
                    match.value
                } else {
                    if (origin == null) origin = oldNumber
                    when {
                        oldNumber > mergedIndex + 2 -> "measure[${oldNumber - 1}]"
                        oldNumber == mergedIndex + 2 -> "measure[${mergedIndex + 1}]"
                        else -> match.value
                    }
                }
            }
            UnparsedMergeEntry(node.copy(parent_path = newParent), origin, position)
        }
        val result = entries.toMutableList()
        val byPath = entries.indices.groupBy { entries[it].node.parent_path }
        for ((_, indices) in byPath) {
            if (indices.none { entries[it].originMeasure == mergedIndex + 2 }) continue
            val ordered = indices.sortedWith(
                compareBy<Int>(
                    { entries[it].originMeasure ?: 0 },
                    { entries[it].node.order_index },
                    { entries[it].position },
                ),
            )
            ordered.forEachIndexed { order, entryIndex ->
                result[entryIndex] = result[entryIndex].copy(
                    node = result[entryIndex].node.copy(order_index = order),
                )
            }
        }
        return result.map { it.node }
    }

    // ── 小节结构编辑：插入空小节与首音 ─────────────────────────────────────

    /**
     * 在 [afterMeasureIndex] 之后插入一个没有事件的小节，用于补 OMR 漏掉的小节线。
     *
     * - 新小节沿用前一小节的声部/谱表结构（事件清空）；前一小节本身没有声部时按
     *   `score.parts` 建每个 part 一个空声部。
     * - 长度取前一小节当时的生效拍号名义长度；调号/拍号声明不改，后面小节的声明
     *   下标整体 +1，所以新小节与前一小节沿用同一套生效调号/拍号。
     * - 显示号用「前一小节号 + a/b/…」；不改其它小节号，和拆分小节的口径一致。
     * - 后续小节的 `measure_index`、事件 `measure_index`、反复/二房、跳转、速度、
     *   排练记号、声明与 `unparsed_nodes` 的 `measure[n]` 路径全部按插入点 +1；
     *   `start_tick` 从 0 重新累加。插入点之后的调号/拍号声明不会被搬到新小节前面。
     * - 反复/二房的区间如果把插入点包在内部，新小节算在区间内；插入点恰在区间
     *   起点时，新小节在区间之前（照旧从小节起点开始的定位）。
     */
    fun insertEmptyMeasure(score: Score, afterMeasureIndex: Int): Score? {
        if (afterMeasureIndex !in score.measures.indices) return null
        val insertAt = afterMeasureIndex + 1
        val after = score.measures[afterMeasureIndex]
        val emptyVoices = when {
            after.voices.isNotEmpty() -> after.voices.map { it.copy(events = emptyList()) }
            score.parts.isNotEmpty() -> score.parts.mapIndexed { index, part ->
                Voice(
                    voice_index = index,
                    part_id = part.part_id,
                    staff_index = 0,
                    events = emptyList(),
                )
            }
            else -> listOf(Voice(voice_index = 0, part_id = "P1", staff_index = 0, events = emptyList()))
        }
        val inserted = Measure(
            measure_index = insertAt,
            number = uniqueMeasureNumber(score, after.number),
            start_tick = 0L,
            duration_ticks = nominalMeasureTicks(score, afterMeasureIndex),
            voices = emptyVoices,
        )
        val rebuilt = ArrayList<Measure>(score.measures.size + 1)
        score.measures.forEachIndexed { index, measure ->
            if (index < insertAt) {
                rebuilt += measure
            } else {
                val newIndex = index + 1
                rebuilt += measure.copy(
                    measure_index = newIndex,
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { it.copy(measure_index = newIndex) })
                    },
                )
            }
        }
        rebuilt.add(insertAt, inserted)
        val shift: (Int) -> Int = { index -> if (index >= insertAt) index + 1 else index }
        val playback = score.playback_map
        val repeats = playback.repeats.map {
            it.copy(
                from_measure_index = shift(it.from_measure_index),
                to_measure_index = shift(it.to_measure_index),
            )
        }
        val voltas = playback.voltas.map {
            it.copy(
                from_measure_index = shift(it.from_measure_index),
                to_measure_index = shift(it.to_measure_index),
            )
        }
        val jumps = playback.jumps.map { jump ->
            jump.copy(
                from_measure_index = shift(jump.from_measure_index),
                target_measure_index = jump.target_measure_index?.let(shift),
                fine_measure_index = jump.fine_measure_index?.let(shift),
                coda_measure_index = jump.coda_measure_index?.let(shift),
            )
        }
        val measureSegment = Regex("""measure\[(\d+)\]""")
        val unparsed = score.unparsed_nodes.map { node ->
            val path = measureSegment.replace(node.parent_path) { match ->
                val oldNumber = match.groupValues[1].toIntOrNull()
                if (oldNumber != null && oldNumber >= insertAt + 1) {
                    "measure[${oldNumber + 1}]"
                } else {
                    match.value
                }
            }
            if (path == node.parent_path) node else node.copy(parent_path = path)
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = withRecomputedStartTicks(rebuilt),
            playback_map = playback.copy(repeats = repeats, voltas = voltas, jumps = jumps),
            tempo_map = score.tempo_map.map {
                if (it.measure_index >= insertAt) it.copy(measure_index = it.measure_index + 1) else it
            },
            key_signatures = score.key_signatures.map {
                if (it.measure_index >= insertAt) it.copy(measure_index = it.measure_index + 1) else it
            },
            time_signatures = score.time_signatures.map {
                if (it.measure_index >= insertAt) it.copy(measure_index = it.measure_index + 1) else it
            },
            rehearsal_marks = score.rehearsal_marks.map {
                if (it.measure_index >= insertAt) it.copy(measure_index = it.measure_index + 1) else it
            },
            harmonies = score.harmonies.map {
                if (it.measure_index >= insertAt) it.copy(measure_index = it.measure_index + 1) else it
            },
            unparsed_nodes = unparsed,
        )
    }

    /**
     * 给完全没有事件的小节加“第一个音”：在第一个声部的 tick 0 放一个占满整个小节
     * 时值的音，音高沿用同 part 在小节起点之前最近的一个有音高的音（没有则用 E4
     * 书写音，并按同 part 其它音保留谱号八度位移）。小节长度与后续小节 `start_tick`
     * 不变，临时记号按当前调号重新归一化。
     *
     * 小节有事件、下标越界或时值非法时返回 null。新音 id 使用
     * `n{part}-{measure}-{seq}` 且避开全曲已有 id。
     */
    fun addFirstNoteToEmptyMeasure(score: Score, measureIndex: Int): InsertedNote? {
        val measure = score.measures.getOrNull(measureIndex) ?: return null
        if (measure.voices.any { it.events.isNotEmpty() }) return null
        val voice = measure.voices.firstOrNull() ?: Voice(
            voice_index = 0,
            part_id = score.parts.firstOrNull()?.part_id ?: "P1",
            staff_index = 0,
            events = emptyList(),
        )
        val duration = measure.duration_ticks.takeIf { it > 0L } ?: nominalMeasureTicks(score, measureIndex)
        if (duration <= 0L) return null
        val noteId = newNoteId(score, measureIndex, voice.part_id)
        val seed = firstNotePitchSeed(score, measureIndex, 0L, voice.part_id)
        val note = seed.event(
            noteId = noteId,
            measureIndex = measureIndex,
            voiceIndex = voice.voice_index,
            staffIndex = voice.staff_index,
            onsetTick = 0L,
            durationTick = duration,
        )
        val newVoices = if (measure.voices.isEmpty()) {
            listOf(voice.copy(events = listOf(note)))
        } else {
            measure.voices.mapIndexed { index, item ->
                if (index == 0) item.copy(events = listOf(note)) else item
            }
        }
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.mapIndexed { index, item ->
                if (index == measureIndex) item.copy(voices = newVoices) else item
            },
        )
        return InsertedNote(normalizeAccidentals(candidate, measureIndex), noteId)
    }

    /**
     * 给完全没有事件的小节放一条“整小节休止符”：在第一个声部的 tick 0 放一条
     * 占满整个小节时值的休止符。
     *
     * 小节有事件、下标越界或时值非法时返回 null。休止符用 `n{part}-{measure}-{seq}`
     * 编号且避开全曲已有 id；时值取小节当前 `duration_ticks`（没有则用当时生效
     * 拍号的名义长度），所以小节长度与后续小节 `start_tick` 不变，也不改拍号。
     */
    fun addWholeMeasureRestToEmptyMeasure(score: Score, measureIndex: Int): InsertedNote? {
        val measure = score.measures.getOrNull(measureIndex) ?: return null
        if (measure.voices.any { it.events.isNotEmpty() }) return null
        val voice = measure.voices.firstOrNull() ?: Voice(
            voice_index = 0,
            part_id = score.parts.firstOrNull()?.part_id ?: "P1",
            staff_index = 0,
            events = emptyList(),
        )
        val duration = measure.duration_ticks.takeIf { it > 0L } ?: nominalMeasureTicks(score, measureIndex)
        if (duration <= 0L) return null
        val restId = newNoteId(score, measureIndex, voice.part_id)
        val rest = Event(
            note_id = restId,
            measure_index = measureIndex,
            voice_index = voice.voice_index,
            staff_index = voice.staff_index,
            onset_tick = 0L,
            duration_tick = duration,
            pitch_midi = null,
            pitch_name = null,
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
            is_rest = true,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
            dots = null,
        )
        val newVoices = if (measure.voices.isEmpty()) {
            listOf(voice.copy(events = listOf(rest)))
        } else {
            measure.voices.mapIndexed { index, item ->
                if (index == 0) item.copy(events = listOf(rest)) else item
            }
        }
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.mapIndexed { index, item ->
                if (index == measureIndex) item.copy(voices = newVoices) else item
            },
        )
        return InsertedNote(candidate, restId)
    }

    /**
     * 把一个休止符原位换成“第一个音”：保持 `note_id`、onset、时值和声部不变，
     * 音高沿用同 part 在它之前最近的有音高的音（没有则用 E4 书写音）。用于 OMR
     * 把该音误认成休止的情况；若这个休止连着连音线，会连同那条线和其它事件上的
     * 引用一起清理，避免悬挂引用。
     *
     * 找不到事件、事件不是休止符、装饰音休止或时值为 0 时返回 null。
     */
    fun replaceRestWithFirstNote(score: Score, restNoteId: String): Score? {
        var measureIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val found = score.measures[mi].voices
                .flatMap { it.events }
                .firstOrNull { it.note_id == restNoteId }
            if (found != null) {
                measureIndex = mi
                target = found
                break
            }
        }
        val rest = target ?: return null
        if (!rest.is_rest || rest.duration_tick <= 0L) return null
        val partId = score.measures[measureIndex].voices
            .firstOrNull { voice -> voice.events.any { it.note_id == restNoteId } }
            ?.part_id
            ?: score.parts.firstOrNull()?.part_id
            ?: "P1"
        val seed = firstNotePitchSeed(score, measureIndex, rest.onset_tick, partId)
        val removedSlurIds = score.slurs
            .filter { it.from_note_id == restNoteId || it.to_note_id == restNoteId }
            .mapTo(HashSet()) { it.slur_id }
        val replacement = seed.event(
            noteId = restNoteId,
            measureIndex = measureIndex,
            voiceIndex = rest.voice_index,
            staffIndex = rest.staff_index,
            onsetTick = rest.onset_tick,
            durationTick = rest.duration_tick,
            dots = rest.dots,
            dynamics = rest.dynamics,
        )
        val edited = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            when {
                                event.note_id == restNoteId -> replacement
                                removedSlurIds.isNotEmpty() && event.slur_ids.any { it in removedSlurIds } ->
                                    event.copy(slur_ids = event.slur_ids.filterNot { it in removedSlurIds })
                                else -> event
                            }
                        },
                    )
                },
            )
        }
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = edited,
            slurs = score.slurs.filterNot { it.slur_id in removedSlurIds },
        )
        return normalizeAccidentals(candidate, measureIndex)
    }

    /** 音换休止的阻断原因；返回 null 表示可以换。 */
    fun replaceNoteWithRestBlockReason(score: Score, noteId: String): String? {
        val event = findEvent(score, noteId) ?: return "找不到这个音符"
        return when {
            event.is_rest -> "所选是休止符"
            event.is_grace -> "装饰音没有时值，不能换成休止符"
            event.duration_tick <= 0L -> "时值为 0，不能换成休止符"
            else -> null
        }
    }

    /**
     * 把识别错认的音原位换成同时值休止符（休止换音的逆操作）。
     *
     * 规则：
     * - 保留所选音的 `note_id`、onset、时值、声部/谱表与附点、力度；清空音高、临时记号、
     *   指法、技法、装饰音、符干/符尾分组与延音/连音引用，得到解析器口径下的休止符。
     * - 所选音属于和弦时，整组和弦成员一起移除，只在所选音的位置留一条休止符；
     *   不会留下夹在其它和弦音里的休止符或悬空 `chord_id`。
     * - 被换掉的音（含同组和弦成员）所在延音链的其余成员清空 `tie`；引用它们的连音线
     *   整条移除并清掉其它事件的 `slur_ids`，与 `deleteNote` 一致。
     * - 所在小节 `duration_ticks` 按剩余内容重算（口径同 `deleteNote`），后续 `start_tick`
     *   顺次重算；正常和弦各成员同 onset/时值时小节长度不变。
     * - 不接受休止符、装饰音、时值 ≤ 0 与未知 id。
     */
    fun replaceNoteWithRest(score: Score, noteId: String): Score? {
        if (replaceNoteWithRestBlockReason(score, noteId) != null) return null
        var measureIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val found = score.measures[mi].voices
                .flatMap { it.events }
                .firstOrNull { it.note_id == noteId }
            if (found != null) {
                measureIndex = mi
                target = found
                break
            }
        }
        val event = target ?: return null

        val chordMembers = if (event.chord_id == null) {
            emptyList()
        } else {
            score.measures[measureIndex].voices
                .flatMap { it.events }
                .filter { it.chord_id == event.chord_id }
        }
        val replacedIds = (chordMembers + event).mapTo(mutableSetOf()) { it.note_id }
        val removedIds = replacedIds - noteId
        val removedTieGroups = (chordMembers + event)
            .mapNotNull { it.tie?.tie_group_id }
            .toSet()
        val removedSlurIds = score.slurs
            .filter { it.from_note_id in replacedIds || it.to_note_id in replacedIds }
            .mapTo(mutableSetOf()) { it.slur_id }

        val rest = event.copy(
            pitch_midi = null,
            pitch_name = null,
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
            is_rest = true,
            is_grace = false,
            grace_steal_time = null,
            grace_type = null,
            grace_slash = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
        )

        fun cleanup(e: Event): Event {
            var next = e
            if (removedTieGroups.isNotEmpty() && next.tie?.tie_group_id in removedTieGroups) {
                next = next.copy(tie = null)
            }
            if (removedSlurIds.isNotEmpty() && next.slur_ids.any { it in removedSlurIds }) {
                next = next.copy(slur_ids = next.slur_ids.filterNot { it in removedSlurIds })
            }
            return next
        }

        val cleaned = score.measures.mapIndexed { mi, measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events
                            .filter { it.note_id !in removedIds }
                            .map { if (it.note_id == noteId) rest else cleanup(it) },
                    )
                },
            )
        }
        val editedMeasure = cleaned[measureIndex]
        val contentEnd = editedMeasure.voices
            .flatMap { it.events }
            .maxOfOrNull { it.onset_tick + it.duration_tick }
        val newMeasure = editedMeasure.copy(
            duration_ticks = contentEnd ?: nominalMeasureTicks(score, measureIndex),
        )
        val newMeasures = cleaned.mapIndexed { index, measure ->
            if (index == measureIndex) newMeasure else measure
        }
        var start = 0L
        val retimed = newMeasures.map { measure ->
            val withStart = measure.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = retimed,
            slurs = score.slurs.filter { it.slur_id !in removedSlurIds },
        )
    }

    /** 新音默认音高：同 part 之前最近的有音高音；没有则用同 part 的谱号八度位移配 E4。 */
    private data class FirstNotePitch(
        val pitchMidi: Int,
        val pitchName: String,
        val step: PitchStep,
        val alter: Int,
        val octave: Int,
    ) {
        fun event(
            noteId: String,
            measureIndex: Int,
            voiceIndex: Int,
            staffIndex: Int,
            onsetTick: Long,
            durationTick: Long,
            dots: Int? = null,
            dynamics: String? = null,
        ): Event = Event(
            note_id = noteId,
            measure_index = measureIndex,
            voice_index = voiceIndex,
            staff_index = staffIndex,
            onset_tick = onsetTick,
            duration_tick = durationTick,
            pitch_midi = pitchMidi,
            pitch_name = pitchName,
            step = step,
            alter = alter,
            octave = octave,
            accidental_display = null,
            is_rest = false,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = dynamics,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
            dots = dots,
        )
    }

    private fun firstNotePitchSeed(
        score: Score,
        measureIndex: Int,
        onsetTick: Long,
        partId: String,
    ): FirstNotePitch {
        val pitched = ArrayList<Pair<Int, Event>>()
        for ((mi, measure) in score.measures.withIndex()) {
            for (voice in measure.voices) {
                if (voice.part_id != partId) continue
                for (event in voice.events) {
                    if (event.is_rest || event.is_grace || event.pitch_midi == null) continue
                    if (event.step == null || event.octave == null || event.pitch_name == null) continue
                    pitched += mi to event
                }
            }
        }
        val previous = pitched
            .asSequence()
            .filter { (mi, event) ->
                mi < measureIndex || (mi == measureIndex && event.onset_tick < onsetTick)
            }
            .maxWithOrNull(compareBy<Pair<Int, Event>>({ it.first }, { it.second.onset_tick }))
            ?.second
        if (previous != null) {
            return FirstNotePitch(
                pitchMidi = previous.pitch_midi!!,
                pitchName = previous.pitch_name!!,
                step = previous.step!!,
                alter = previous.alter ?: 0,
                octave = previous.octave!!,
            )
        }
        // 全曲第一个音或前面全是休止时，尽量沿用同 part 已有音的谱号八度位移。
        val reference = pitched
            .minWithOrNull(compareBy<Pair<Int, Event>>({ it.first }, { it.second.onset_tick }))
            ?.second
        val referenceWritten = reference?.let(::writtenMidiOf)
        if (reference != null && referenceWritten != null) {
            val shift = reference.pitch_midi!! - referenceWritten
            return FirstNotePitch(64 + shift, "E4", PitchStep.E, 0, 4)
        }
        // 全谱全是休止时没有任何音可推断谱号八度位移，从保留的未解析谱号原文里取。
        val clefShift = clefShiftFromUnparsed(score, partId, measureIndex)
        return FirstNotePitch(64 + 12 * clefShift, "E4", PitchStep.E, 0, 4)
    }

    /**
     * 从 `unparsed_nodes` 里保留的 `<clef>` 原文读该 part 在目标小节生效的
     * `clef-octave-change`。Score 模型没有谱号字段；这里只为“全谱没有音高可参考”
     * 时给默认 E4 提供发声音高换算。找不到谱号或只找到第 2 谱表以外的谱号时按 0。
     */
    private fun clefShiftFromUnparsed(score: Score, partId: String, measureIndex: Int): Int {
        val partIndex = score.parts.indexOfFirst { it.part_id == partId }
            .let { if (it >= 0) it + 1 else 1 }
        val path = Regex("""/part\[$partIndex\]/measure\[(\d+)\]/attributes$""")
        var bestMeasure = -1
        var bestOrder = -1
        var shift = 0
        for (node in score.unparsed_nodes) {
            val match = path.find(node.parent_path) ?: continue
            val raw = node.raw_fragment
            if (!raw.contains("<clef") && !raw.contains(":clef")) continue
            val staffNumber = Regex("""clef\b[^>]*\bnumber\s*=\s*["'](\d+)["']""")
                .find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 1
            if (staffNumber != 1) continue
            val measureNumber = match.groupValues[1].toIntOrNull() ?: continue
            if (measureNumber > measureIndex + 1) continue
            if (measureNumber > bestMeasure ||
                (measureNumber == bestMeasure && node.order_index > bestOrder)
            ) {
                bestMeasure = measureNumber
                bestOrder = node.order_index
                shift = Regex("""clef-octave-change[^>]*>\s*(-?\d+)""")
                    .find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            }
        }
        return shift
    }

    /** 给新音分配全曲唯一的 `n{part}-{measure}-{seq}` 标识。 */
    private fun newNoteId(score: Score, measureIndex: Int, partId: String): String {
        val partNumber = score.parts.indexOfFirst { it.part_id == partId }
            .let { if (it >= 0) it + 1 else 1 }
        val allIds = score.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .mapTo(HashSet()) { it.note_id }
        val sameSlot = Regex("""^n${partNumber}-${measureIndex}-(\d+)$""")
        var seq = (allIds
            .mapNotNull { sameSlot.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull() ?: 0) + 1
        var id = "n$partNumber-$measureIndex-$seq"
        while (id in allIds) {
            seq += 1
            id = "n$partNumber-$measureIndex-$seq"
        }
        return id
    }

    /**
     * 在所选音之前或之后插入一个“缺音”：复制所选音的音高拼写与时值，清理和弦/延音线/
     * 连音线/指法等音外信息，再按目标位置顺延同一小节内该声部后续事件。
     *
     * 位置规则：
     * - `before = true`：新音落在所选音的 onset，该声部从所选音起的所有事件后移一个时值；
     *   同 onset 的和弦成员一起后移，和弦关系不变。
     * - `before = false`：新音落在所选音结束处，该声部从该处起的所有事件后移一个时值；
     *   所选音所在和弦的其他成员不后移，新音是独立音，不进入和弦。
     * - 新音时长等于所选音时长，不复制和弦、延音线、连音线、指法、力度、技法等。
     * - 其他声部不移动；所在小节长度按内容重算，后续小节 `start_tick` 顺延。
     * - 插入后对所在小节重新归一化临时记号，新音按当前作用域补必要记号。
     *
     * 新 `note_id` 使用 `n{part}-{measure}-{seq}`，seq 取同小节同声部最大值 + 1，
     * 导出时排在原文档音符之后，再导入应保持这个标识。休止符、装饰音、未知 id
     * 或非法时值返回 null。
     */
    fun insertNote(score: Score, anchorNoteId: String, before: Boolean): InsertedNote? {
        var measureIndex = -1
        var voiceIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val measure = score.measures[mi]
            for (vi in measure.voices.indices) {
                val found = measure.voices[vi].events.firstOrNull { it.note_id == anchorNoteId }
                if (found != null) {
                    measureIndex = mi
                    voiceIndex = vi
                    target = found
                    break
                }
            }
            if (target != null) break
        }
        val anchor = target ?: return null
        if (anchor.is_rest || anchor.is_grace || anchor.pitch_midi == null || anchor.duration_tick <= 0) {
            return null
        }

        val measure = score.measures[measureIndex]
        val voice = measure.voices[voiceIndex]
        val insertAt = if (before) anchor.onset_tick else anchor.onset_tick + anchor.duration_tick
        val allNoteIds = score.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .mapTo(HashSet()) { it.note_id }
        val partNumber = NOTE_SEQUENCE.matchEntire(anchor.note_id)?.groupValues?.get(1)?.toIntOrNull()
            ?: score.parts.indexOfFirst { it.part_id == voice.part_id }
                .let { if (it >= 0) it + 1 else 1 }
        val samePart = Regex("""^n${partNumber}-${measureIndex}-(\d+)$""")
        var seq = (measure.voices
            .flatMap { it.events }
            .mapNotNull { samePart.matchEntire(it.note_id)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull() ?: 0) + 1
        var newId = "n$partNumber-$measureIndex-$seq"
        while (newId in allNoteIds) {
            seq += 1
            newId = "n$partNumber-$measureIndex-$seq"
        }
        val newEvent = Event(
            note_id = newId,
            measure_index = measureIndex,
            voice_index = voice.voice_index,
            staff_index = anchor.staff_index,
            onset_tick = insertAt,
            duration_tick = anchor.duration_tick,
            pitch_midi = anchor.pitch_midi,
            pitch_name = anchor.pitch_name,
            step = anchor.step,
            alter = anchor.alter,
            octave = anchor.octave,
            accidental_display = null,
            is_rest = false,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
        )
        val shifted = voice.events.map { event ->
            if (event.onset_tick >= insertAt) {
                event.copy(onset_tick = event.onset_tick + anchor.duration_tick)
            } else {
                event
            }
        } + newEvent
        val newVoice = voice.copy(
            events = shifted.sortedWith(compareBy({ it.onset_tick }, { it.note_id })),
        )
        val newVoices = measure.voices.mapIndexed { index, item ->
            if (index == voiceIndex) newVoice else item
        }
        val contentEnd = newVoices
            .flatMap { it.events }
            .maxOfOrNull { it.onset_tick + it.duration_tick }
        val newMeasure = measure.copy(
            duration_ticks = contentEnd ?: measure.duration_ticks,
            voices = newVoices,
        )
        val newMeasures = score.measures.mapIndexed { index, item ->
            if (index == measureIndex) newMeasure else item
        }
        var start = 0L
        val retimed = newMeasures.map { item ->
            val withStart = item.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = retimed,
        )
        return InsertedNote(normalizeAccidentals(candidate, measureIndex), newId)
    }

    /**
     * 在所选音同一 onset、同一时值处叠加一个“同奏音”（补 OMR 漏识别的和弦音）。
     *
     * 规则：
     * - 锚点必须是普通发声音符（非休止、非装饰音、有时值）；未知 id 返回 null。
     * - 新音复制锚点的音高拼写、时值、附点、声部与谱表，位置与锚点完全相同；
     *   不移动任何已有事件，也不改变小节长度与后续小节 `start_tick`。
     * - 清空和弦、延音、连音、指法、力度、技法、符干符尾等信息；新音是独立事件，
     *   不改动锚点所在和弦的成员。导出时位于文档末尾，用 `forward/backup` 摆回
     *   同一 onset，再导入保持 `note_id`。
     * - 新音的 `note_id` 沿用 `n{part}-{小节}-{序号}`，取同小节最大序号 + 1 并避开
     *   全曲已有 id；新音按当前调号/临时记号作用域归一化。
     * - 因为新音带新的末尾序号，若把它并进原和弦的 `chord_id`，源文档顺序导出会把
     *   和弦成员挪到后面并导致再导入时后续 `note_id` 重排；所以这里保持独立事件，
     *   由调用方随后用「＋半音」等按钮改成目标音高。
     */
    fun insertSimultaneousNote(score: Score, anchorNoteId: String): InsertedNote? {
        var measureIndex = -1
        var voiceIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val measure = score.measures[mi]
            for (vi in measure.voices.indices) {
                val found = measure.voices[vi].events.firstOrNull { it.note_id == anchorNoteId }
                if (found != null) {
                    measureIndex = mi
                    voiceIndex = vi
                    target = found
                    break
                }
            }
            if (target != null) break
        }
        val anchor = target ?: return null
        if (anchor.is_rest || anchor.is_grace || anchor.pitch_midi == null || anchor.duration_tick <= 0) {
            return null
        }

        val measure = score.measures[measureIndex]
        val voice = measure.voices[voiceIndex]
        val newId = newNoteId(score, measureIndex, voice.part_id)
        val newEvent = anchor.copy(
            note_id = newId,
            accidental_display = null,
            is_rest = false,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
        )
        val newVoice = voice.copy(
            events = (voice.events + newEvent).sortedWith(compareBy({ it.onset_tick }, { it.note_id })),
        )
        val newVoices = measure.voices.mapIndexed { index, item ->
            if (index == voiceIndex) newVoice else item
        }
        val newMeasure = measure.copy(voices = newVoices)
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.mapIndexed { index, item ->
                if (index == measureIndex) newMeasure else item
            },
        )
        return InsertedNote(normalizeAccidentals(candidate, measureIndex), newId)
    }

    /**
     * 在所选事件前/后插入一个同时值的休止符（补 OMR 漏识别的休止）。
     *
     * 规则：
     * - 锚点可以是音或休止符，只要不是装饰音且时值 > 0；未知 id 返回 null。
     * - 新休止符复制锚点的时值与附点个数，`note_id` 沿用 `n{part}-{小节}-{序号}` 约定
     *   （取同 part 同小节最大序号 + 1，并避开全曲已有 id）；清空音高、指法、技法、
     *   延音/连音引用、和弦/符干符尾分组等，与解析器生成的休止符一致。
     * - 只顺延同小节同声部 `onset >= 插入位置` 的事件（插入位置 = 锚点 onset 或
     *   锚点 onset + 锚点时值），其他声部不动；和弦各成员同时顺延，不会拆散和弦。
     * - 小节 `duration_ticks` 按内容重新计算（没有内容时退回生效拍号名义长度），
     *   后续小节 `start_tick` 顺次重算。
     * - 插入会让小节变长；若超出当前拍号，校验会报 `MEASURE_DURATION_MISMATCH`，
     *   需再改拍号、改时值或删别的内容。本函数不自动改拍号。
     */
    fun insertRest(score: Score, anchorNoteId: String, before: Boolean): InsertedNote? {
        var measureIndex = -1
        var voiceIndex = -1
        var target: Event? = null
        for (mi in score.measures.indices) {
            val measure = score.measures[mi]
            for (vi in measure.voices.indices) {
                val found = measure.voices[vi].events.firstOrNull { it.note_id == anchorNoteId }
                if (found != null) {
                    measureIndex = mi
                    voiceIndex = vi
                    target = found
                    break
                }
            }
            if (target != null) break
        }
        val anchor = target ?: return null
        if (anchor.is_grace || anchor.duration_tick <= 0L) return null

        val measure = score.measures[measureIndex]
        val voice = measure.voices[voiceIndex]
        val insertAt = if (before) anchor.onset_tick else anchor.onset_tick + anchor.duration_tick
        val allNoteIds = score.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .mapTo(HashSet()) { it.note_id }
        val partNumber = NOTE_SEQUENCE.matchEntire(anchor.note_id)?.groupValues?.get(1)?.toIntOrNull()
            ?: score.parts.indexOfFirst { it.part_id == voice.part_id }
                .let { if (it >= 0) it + 1 else 1 }
        val samePart = Regex("""^n${partNumber}-${measureIndex}-(\d+)$""")
        var seq = (measure.voices
            .flatMap { it.events }
            .mapNotNull { samePart.matchEntire(it.note_id)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull() ?: 0) + 1
        var newId = "n$partNumber-$measureIndex-$seq"
        while (newId in allNoteIds) {
            seq += 1
            newId = "n$partNumber-$measureIndex-$seq"
        }
        val newEvent = Event(
            note_id = newId,
            measure_index = measureIndex,
            voice_index = voice.voice_index,
            staff_index = anchor.staff_index,
            onset_tick = insertAt,
            duration_tick = anchor.duration_tick,
            pitch_midi = null,
            pitch_name = null,
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
            is_rest = true,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
            dots = anchor.dots,
        )
        val shifted = voice.events.map { event ->
            if (event.onset_tick >= insertAt) {
                event.copy(onset_tick = event.onset_tick + anchor.duration_tick)
            } else {
                event
            }
        } + newEvent
        val newVoice = voice.copy(
            events = shifted.sortedWith(compareBy({ it.onset_tick }, { it.note_id })),
        )
        val newVoices = measure.voices.mapIndexed { index, item ->
            if (index == voiceIndex) newVoice else item
        }
        val contentEnd = newVoices
            .flatMap { it.events }
            .maxOfOrNull { it.onset_tick + it.duration_tick }
        val newMeasure = measure.copy(
            duration_ticks = contentEnd ?: nominalMeasureTicks(score, measureIndex),
            voices = newVoices,
        )
        val newMeasures = score.measures.mapIndexed { index, item ->
            if (index == measureIndex) newMeasure else item
        }
        var start = 0L
        val retimed = newMeasures.map { item ->
            val withStart = item.copy(start_tick = start)
            start += withStart.duration_ticks
            withStart
        }
        return InsertedNote(
            score.copy(
                score_revision = score.score_revision + 1,
                measures = retimed,
            ),
            newId,
        )
    }

    /** 和弦头被删后，把同一个 chord_id 的剩余成员重新锚到一个仍存在的音上。 */
    private fun reanchorChord(events: List<Event>, oldChordId: String): List<Event> {
        val group = events.filter { it.chord_id == oldChordId }
        if (group.isEmpty()) return events
        if (group.size == 1) {
            return events.map { e ->
                if (e.chord_id == oldChordId) e.copy(chord_id = null) else e
            }
        }
        if (events.any { it.note_id == oldChordId }) return events
        val head = chooseChordHead(group)
        val newChordId = head.note_id
        return events.map { e ->
            if (e.chord_id == oldChordId) e.copy(chord_id = newChordId) else e
        }
    }

    /**
     * 选保留和弦成员里导出时排在最前面的一个作新头：同 `n{part}-{measure}-{seq}`
     * 形式时按 MusicXML 导出器的源顺序（seq 最小），否则按 note_id 字典序。
     */
    private fun chooseChordHead(members: List<Event>): Event {
        val seqs = members.map { NOTE_SEQUENCE.matchEntire(it.note_id)?.groupValues?.get(3)?.toIntOrNull() }
        return if (seqs.all { it != null }) {
            members.minByOrNull { NOTE_SEQUENCE.matchEntire(it.note_id)!!.groupValues[3].toInt() }!!
        } else {
            members.minByOrNull { it.note_id }!!
        }
    }

    /** 小节没有任何内容时，按解析器口径取生效拍号的名义长度（无拍号按 4/4）。 */
    private fun nominalMeasureTicks(score: Score, measureIndex: Int): Long {
        val signature = score.time_signatures
            .filter { it.measure_index <= measureIndex }
            .maxByOrNull { it.measure_index }
        val beats = signature?.beats ?: 4
        val beatType = signature?.beat_type ?: 4
        if (beatType <= 0) return 4L * score.ticks_per_quarter
        return beats.toLong() * 4L * score.ticks_per_quarter / beatType
    }

    private val NOTE_SEQUENCE = Regex("""^n(\d+)-(\d+)-(\d+)$""")

    /** 拍号按钮的候选（常见拍号）。 */
    data class TimeSignatureChoice(val beats: Int, val beatType: Int, val label: String)

    fun timeSignatureChoices(): List<TimeSignatureChoice> = listOf(
        TimeSignatureChoice(2, 4, "2/4"),
        TimeSignatureChoice(3, 4, "3/4"),
        TimeSignatureChoice(4, 4, "4/4"),
        TimeSignatureChoice(6, 8, "6/8"),
        TimeSignatureChoice(9, 8, "9/8"),
        TimeSignatureChoice(12, 8, "12/8"),
        TimeSignatureChoice(2, 2, "2/2"),
        TimeSignatureChoice(3, 8, "3/8"),
        TimeSignatureChoice(5, 4, "5/4"),
        TimeSignatureChoice(7, 8, "7/8"),
    )

    /** 某小节生效的拍号（取 measure_index 不大于该小节的最后一个声明）。 */
    fun effectiveTimeSignature(score: Score, measureIndex: Int): TimeSignature? =
        score.time_signatures
            .filter { it.measure_index <= measureIndex }
            .maxByOrNull { it.measure_index }

    /**
     * 改写从 [measureIndex] 起生效的拍号：只改 `Score.time_signatures`，不改音符时值、
     * 小节长度与后续 `start_tick`。改完由 `ScoreSemantics.validate` 重新判断
     * `MEASURE_DURATION_MISMATCH` 是否消失（例如 9/8 被识别成 4/4 时可直接改拍号）。
     *
     * - 该小节没有拍号声明时插入一条；已有则替换（同一小节只留一条）。
     * - 生效拍号已经是目标值时不产生改动（返回原对象，不升修订号）。
     * - 小节下标越界、拍数不在 1..32、分母不在 {1,2,4,8,16,32} 或拍号长度不是正数时返回 null。
     */
    fun setTimeSignature(score: Score, measureIndex: Int, beats: Int, beatType: Int): Score? {
        if (measureIndex !in score.measures.indices) return null
        if (!isValidTimeSignature(beats, beatType)) return null
        val expected = score.ticks_per_quarter.toLong() * 4L / beatType.toLong() * beats.toLong()
        if (expected <= 0L) return null
        val current = effectiveTimeSignature(score, measureIndex)
        if (current != null && current.beats == beats && current.beat_type == beatType) return score
        val updated = score.time_signatures
            .filter { it.measure_index != measureIndex }
            .plus(TimeSignature(measure_index = measureIndex, beats = beats, beat_type = beatType))
            .sortedBy { it.measure_index }
        return score.copy(score_revision = score.score_revision + 1, time_signatures = updated)
    }

    private val TIME_SIGNATURE_DENOMINATORS = setOf(1, 2, 4, 8, 16, 32)

    /** 拍号分母的合法取值（升序），供界面和校验共用。 */
    fun timeSignatureDenominators(): List<Int> = TIME_SIGNATURE_DENOMINATORS.sorted()

    /**
     * 拍号形状是否合法：拍数 1..32、分母在 {1,2,4,8,16,32}。
     * 不检查小节内容长度，也不依赖 ticks_per_quarter（那是 [setTimeSignature] 自己的拒绝条件）。
     */
    fun isValidTimeSignature(beats: Int, beatType: Int): Boolean =
        beats in 1..32 && beatType in TIME_SIGNATURE_DENOMINATORS

    /**
     * 改写从 [measureIndex] 起生效调号的大调/小调模式，不改五度圈位置，也不改任何音符。
     *
     * 规则：
     * - 目标小节已有一条调号声明时替换它；没有声明时按当前生效调号的 fifths
     *   （没有生效调号则按 C 大调 0）在该小节插入一条带新模式的声明。
     * - 只影响调号声明：后续小节自己的调号声明不变（调式随之回到后续声明的模式）。
     * - 生效调号已经是目标模式时不产生改动（返回原对象，不升修订号）；
     *   没有调号声明且目标是默认大调时同样返回原对象。
     * - 小节下标越界返回 null。
     * - 模式不影响音高、临时记号与小节长度，因此不重读音符。
     */
    fun setKeySignatureMode(score: Score, measureIndex: Int, mode: KeyMode): Score? {
        if (measureIndex !in score.measures.indices) return null
        val current = effectiveKeySignature(score, measureIndex)
        if ((current?.mode ?: KeyMode.MAJOR) == mode) return score
        val updated = score.key_signatures
            .filter { it.measure_index != measureIndex }
            .plus(
                KeySignature(
                    measure_index = measureIndex,
                    fifths = current?.fifths ?: 0,
                    mode = mode,
                ),
            )
            .sortedBy { it.measure_index }
        return score.copy(score_revision = score.score_revision + 1, key_signatures = updated)
    }

    /** 调号按钮的候选（常见调号，标签同时给出关系大/小调名）。 */
    data class KeySignatureChoice(val fifths: Int, val label: String)

    /**
     * 15 个调号（-7..7）。按钮只选五度圈位置；大调/小调模式沿用目标小节当前生效调号，
     * 不改写 `KeyMode`。标签同时列出关系大调与小调，方便按谱面文字对照。
     */
    fun keySignatureChoices(): List<KeySignatureChoice> = listOf(
        KeySignatureChoice(0, "C/Am"),
        KeySignatureChoice(1, "G/Em"),
        KeySignatureChoice(2, "D/Bm"),
        KeySignatureChoice(3, "A/F♯m"),
        KeySignatureChoice(4, "E/C♯m"),
        KeySignatureChoice(5, "B/G♯m"),
        KeySignatureChoice(6, "F♯/D♯m"),
        KeySignatureChoice(7, "C♯/A♯m"),
        KeySignatureChoice(-1, "F/Dm"),
        KeySignatureChoice(-2, "B♭/Gm"),
        KeySignatureChoice(-3, "E♭/Cm"),
        KeySignatureChoice(-4, "A♭/Fm"),
        KeySignatureChoice(-5, "D♭/B♭m"),
        KeySignatureChoice(-6, "G♭/E♭m"),
        KeySignatureChoice(-7, "C♭/A♭m"),
    )

    /** 某小节生效的调号（取 measure_index 不大于该小节的最后一个声明）。 */
    fun effectiveKeySignature(score: Score, measureIndex: Int): KeySignature? =
        score.key_signatures
            .filter { it.measure_index <= measureIndex }
            .maxByOrNull { it.measure_index }

    /** 当前调号的中文名，例如「G 大调」「e 小调」；fifths 越界时只回显数字。 */
    fun keySignatureLabel(fifths: Int, mode: KeyMode): String {
        val names = if (mode == KeyMode.MINOR) MINOR_KEY_NAMES else MAJOR_KEY_NAMES
        val name = names[fifths] ?: return "fifths=$fifths"
        return if (mode == KeyMode.MINOR) "$name 小调" else "$name 大调"
    }

    private val MAJOR_KEY_NAMES = mapOf(
        -7 to "C♭", -6 to "G♭", -5 to "D♭", -4 to "A♭", -3 to "E♭", -2 to "B♭", -1 to "F",
        0 to "C", 1 to "G", 2 to "D", 3 to "A", 4 to "E", 5 to "B", 6 to "F♯", 7 to "C♯",
    )

    private val MINOR_KEY_NAMES = mapOf(
        -7 to "a♭", -6 to "e♭", -5 to "b♭", -4 to "f", -3 to "c", -2 to "g", -1 to "d",
        0 to "a", 1 to "e", 2 to "b", 3 to "f♯", 4 to "c♯", 5 to "g♯", 6 to "d♯", 7 to "a♯",
    )

    private val SHARP_KEY_ORDER = listOf("F", "C", "G", "D", "A", "E", "B")
    private val FLAT_KEY_ORDER = listOf("B", "E", "A", "D", "G", "C", "F")

    private fun keyAlterOf(step: String, fifths: Int): Int = when {
        fifths > 0 && step in SHARP_KEY_ORDER.take(fifths) -> 1
        fifths < 0 && step in FLAT_KEY_ORDER.take(-fifths) -> -1
        else -> 0
    }

    private fun pitchNameOf(step: PitchStep, alter: Int, octave: Int): String {
        val suffix = when {
            alter > 0 -> "#".repeat(alter)
            alter < 0 -> "b".repeat(-alter)
            else -> ""
        }
        return "${step.wire}$suffix$octave"
    }

    /**
     * 改写从 [measureIndex] 起生效的调号，并按谱面重新读取受调号决定的音高。
     *
     * 规则：
     * - 调号信号：在目标小节插入或替换（同一小节只留一条）；生效调号已等于目标 fifths
     *   时返回原对象，不升修订号；大调/小调模式沿用原调号（没有原调号时按大调）。
     * - 受影响区间是从目标小节到下一个调号声明之前；没有下一个声明就一直到曲末。
     * - 区间内此前由**调号**决定 alter 的音（`AlterSource.KEY_SIGNATURE`）按新调号重读：
     *   书写音名/八度不变，`alter` 改为新调号在该音名的升降，`pitch_midi` 同步移动半音数；
     *   有临时记号、同小节继承或跨小节延音线携带的音保持原音高（临时记号是绝对音高）。
     * - 一条延音链的链首在受影响区间且由调号决定时，整条链一起移动，避免两端音高不一致。
     * - 改动后对该区间（以及被移动的延音链落到的其他小节）重新归一化临时记号，
     *   补出/去掉因调号变化而需要/多余的记号，口径与 [transposeNote] 相同。
     * - 目标小节越界、fifths 不在 -7..7、重读后音高超出 0..127 时返回 null。
     */
    fun setKeySignature(score: Score, measureIndex: Int, fifths: Int): Score? {
        if (measureIndex !in score.measures.indices) return null
        if (fifths !in -7..7) return null
        val current = effectiveKeySignature(score, measureIndex)
        if ((current?.fifths ?: 0) == fifths) return score
        val mode = current?.mode ?: KeyMode.MAJOR
        val updatedKeys = score.key_signatures
            .filter { it.measure_index != measureIndex }
            .plus(KeySignature(measure_index = measureIndex, fifths = fifths, mode = mode))
            .sortedBy { it.measure_index }
        val nextChange = updatedKeys
            .filter { it.measure_index > measureIndex }
            .minOfOrNull { it.measure_index }
        val affected = score.measures
            .filter { it.measure_index >= measureIndex && (nextChange == null || it.measure_index < nextChange) }
            .map { it.measure_index }
            .toSet()
        if (affected.isEmpty()) return null

        val resolved = ScoreSemantics.resolveAccidentals(score).alterations.associateBy { it.note_id }
        val ordered = score.measures
            .sortedBy { it.measure_index }
            .flatMap { measure ->
                measure.voices
                    .flatMap { it.events }
                    .sortedWith(
                        compareBy(
                            { it.onset_tick },
                            { if (it.is_grace) 0 else 1 },
                            { it.voice_index },
                            { it.note_id },
                        ),
                    )
            }

        // note_id -> 半音位移。调号决定的音按新调号移动；延音链整链同移。
        val shifts = HashMap<String, Int>()
        val touchedMeasures = affected.toMutableSet()
        val chainHead = LinkedHashMap<String, Event>()
        ordered.forEach { event ->
            val group = event.tie?.tie_group_id ?: return@forEach
            if (group !in chainHead) chainHead[group] = event
        }
        val selectedChains = HashSet<String>()
        for ((group, head) in chainHead) {
            if (head.measure_index !in affected) continue
            val old = resolved[head.note_id] ?: continue
            if (old.source != AlterSource.KEY_SIGNATURE) continue
            val delta = keyAlterOf(old.step, fifths) - old.key_alter
            if (delta == 0) continue
            selectedChains += group
            ordered.filter { it.tie?.tie_group_id == group }.forEach { event ->
                shifts[event.note_id] = delta
                touchedMeasures += event.measure_index
            }
        }
        for (event in ordered) {
            if (event.tie?.tie_group_id in selectedChains) continue
            if (event.measure_index !in affected) continue
            val old = resolved[event.note_id] ?: continue
            if (old.source != AlterSource.KEY_SIGNATURE) continue
            val delta = keyAlterOf(old.step, fifths) - old.key_alter
            if (delta != 0) shifts[event.note_id] = delta
        }

        val movedMeasures = score.measures.map { measure ->
            if (shifts.isEmpty()) return@map measure
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            val delta = shifts[event.note_id] ?: return@map event
                            val newMidi = event.pitch_midi?.let { old ->
                                (old + delta).takeIf { it in 0..127 } ?: return null
                            }
                            val newAlter = (event.alter ?: 0) + delta
                            val step = event.step
                            val octave = event.octave
                            event.copy(
                                pitch_midi = newMidi,
                                pitch_name = if (step != null && octave != null) {
                                    pitchNameOf(step, newAlter, octave)
                                } else {
                                    event.pitch_name
                                },
                                alter = newAlter,
                                // 让后续归一化按新调号重新决定记号，避免旧记号与新 alter 矛盾。
                                accidental_display = null,
                            )
                        },
                    )
                },
            )
        }
        val candidate = score.copy(
            score_revision = score.score_revision + 1,
            measures = movedMeasures,
            key_signatures = updatedKeys,
        )
        var normalized = candidate
        for (measureIndexToNormalize in touchedMeasures.sorted()) {
            normalized = normalizeAccidentals(normalized, measureIndexToNormalize)
        }
        return normalized
    }

    /** 当前时值的显示名；非标准时值改用拍数，不把 tick 这种内部单位显示给用户。 */
    fun durationLabel(ticks: Long, ticksPerQuarter: Int): String =
        durationChoices(ticksPerQuarter).firstOrNull { it.ticks == ticks }?.label
            ?: tripletDurationChoices(ticksPerQuarter).firstOrNull { it.ticks == ticks }?.label
            ?: if (ticksPerQuarter > 0) "${directBeatText(ticks.toDouble() / ticksPerQuarter)} 拍" else "时值不明"

    /** 当前时值的上一个（direction<0）或下一个（direction>0）标准时值；没有则 null。 */
    fun adjacentDuration(ticks: Long, ticksPerQuarter: Int, direction: Int): Long? {
        val choices = durationChoices(ticksPerQuarter)
        return if (direction < 0) {
            choices.lastOrNull { it.ticks < ticks }?.ticks
        } else {
            choices.firstOrNull { it.ticks > ticks }?.ticks
        }
    }

    /** 由小到大覆盖 1/32 到全音符及附点；tick 不能整除的附点跳过。 */
    fun durationChoices(ticksPerQuarter: Int): List<DurationChoice> {
        if (ticksPerQuarter <= 0) return emptyList()
        val tp = ticksPerQuarter.toLong()
        val bases = listOf(
            tp / 8 to "1/32",
            tp / 4 to "1/16",
            tp / 2 to "1/8",
            tp to "1/4",
            tp * 2 to "1/2",
            tp * 4 to "全",
        )
        val seen = LinkedHashMap<Long, String>()
        for ((base, label) in bases) {
            if (base <= 0) continue
            if (base !in seen) seen[base] = label
            val dotted = base * 3 / 2
            if (base % 2 == 0L && dotted !in seen) seen[dotted] = "附点$label"
        }
        return seen.entries.map { DurationChoice(it.key, it.value) }.sortedBy { it.ticks }
    }

    /**
     * 三连音（3:2）时值候选：把 1/32 到 1/2 的基本时值按 2/3 缩短，按 tick 升序。
     *
     * 用于两件事：
     * - 修正 OMR 把三连音读成普通八分/十六分的情况（小节因此超长）：选中每个音改成
     *   三连音时值，现有 [setNoteDuration] 会把后续事件一起顺延，按顺序改完一组即可；
     * - 让 OMR 已经正确读出的三连音在界面显示成「三连音1/8」而不是「160 tick」。
     *
     * 只列 3:2 连音。附点三连音的时值与普通音符相等，仅凭 tick 无法区分，不在这里单列。
     * 每拍 tick 不能被 3 整除时没有整数三连音时值，返回空表。
     */
    fun tripletDurationChoices(ticksPerQuarter: Int): List<DurationChoice> {
        if (ticksPerQuarter <= 0) return emptyList()
        val tp = ticksPerQuarter.toLong()
        val bases = listOf(
            tp / 8 to "1/32",
            tp / 4 to "1/16",
            tp / 2 to "1/8",
            tp to "1/4",
            tp * 2 to "1/2",
        )
        val seen = LinkedHashMap<Long, String>()
        for ((base, label) in bases) {
            if (base <= 0 || base % 3 != 0L) continue
            seen.getOrPut(base * 2 / 3) { "三连音$label" }
        }
        return seen.entries.map { DurationChoice(it.key, it.value) }.sortedBy { it.ticks }
    }

    /** 校对页时值弹出面板的底值（全音符到十六分），从大到小。 */
    data class DurationBaseChoice(val ticks: Long, val label: String)

    fun durationBaseChoices(ticksPerQuarter: Int): List<DurationBaseChoice> {
        if (ticksPerQuarter <= 0) return emptyList()
        val tp = ticksPerQuarter.toLong()
        return listOf(
            tp * 4 to "全音符",
            tp * 2 to "二分",
            tp to "四分",
            tp / 2 to "八分",
            tp / 4 to "十六分",
        ).filter { it.first > 0 }.map { DurationBaseChoice(it.first, it.second) }
    }

    /** 当前时值拆成「底值 + 附点/三连音」，供弹出面板高亮当前选项。 */
    data class DurationEditState(val baseTicks: Long, val dotted: Boolean, val triplet: Boolean)

    fun durationEditState(ticks: Long, ticksPerQuarter: Int): DurationEditState? {
        if (ticks <= 0 || ticksPerQuarter <= 0) return null
        val tp = ticksPerQuarter.toLong()
        val bases = listOf(tp * 4, tp * 2, tp, tp / 2, tp / 4, tp / 8).filter { it > 0 }.sorted()
        for (base in bases) {
            if (ticks == base) return DurationEditState(base, dotted = false, triplet = false)
        }
        for (base in bases) {
            if (base % 2 == 0L && ticks == base * 3 / 2) {
                return DurationEditState(base, dotted = true, triplet = false)
            }
        }
        for (base in bases) {
            if (base % 3 == 0L && ticks == base * 2 / 3) {
                return DurationEditState(base, dotted = false, triplet = true)
            }
        }
        return null
    }

    /**
     * 点「附点」后的目标时值：当前已有附点则还原为底值，否则取底值 ×3/2。
     * 底值不能整除时返回 null。
     */
    fun dottedDuration(ticks: Long, ticksPerQuarter: Int): Long? {
        val state = durationEditState(ticks, ticksPerQuarter) ?: return null
        if (state.dotted) return state.baseTicks
        if (state.baseTicks % 2 != 0L) return null
        return state.baseTicks * 3 / 2
    }

    /**
     * 点「三连音」后的目标时值：当前已是三连音则还原为底值，否则取底值 ×2/3。
     * 底值不能整除时返回 null。
     */
    fun tripletDurationOf(ticks: Long, ticksPerQuarter: Int): Long? {
        val state = durationEditState(ticks, ticksPerQuarter) ?: return null
        if (state.triplet) return state.baseTicks
        if (state.baseTicks % 3 != 0L) return null
        return state.baseTicks * 2 / 3
    }

    /**
     * 校对页时值标签：如「四分」「附点四分」「三连音八分」；不认识的时值返回 null
     * （调用方回退成 `durationLabel`）。
     */
    fun durationPrettyLabel(ticks: Long, ticksPerQuarter: Int): String? {
        val state = durationEditState(ticks, ticksPerQuarter) ?: return null
        val baseLabel = durationBaseChoices(ticksPerQuarter).firstOrNull { it.ticks == state.baseTicks }?.label
            ?: when (state.baseTicks) {
                ticksPerQuarter.toLong() / 8 -> "三十二分"
                else -> null
            } ?: return null
        val prefix = when {
            state.triplet -> "三连音"
            state.dotted -> "附点"
            else -> ""
        }
        return prefix + baseLabel
    }

    private data class Spelling(
        val step: PitchStep,
        val alter: Int,
        val octave: Int,
        val name: String,
    )

    private fun spellingOf(writtenMidi: Int, fifths: Int): Spelling {
        val pc = ((writtenMidi % 12) + 12) % 12
        val useFlats = fifths < 0
        val step = if (useFlats) FLAT_STEPS[pc] else SHARP_STEPS[pc]
        val alter = if (useFlats) FLAT_ALTERS[pc] else SHARP_ALTERS[pc]
        val octave = writtenMidi / 12 - 1
        val suffix = when {
            alter > 0 -> "#".repeat(alter)
            alter < 0 -> "b".repeat(-alter)
            else -> ""
        }
        return Spelling(step, alter, octave, "${step.wire}$suffix$octave")
    }

    private fun writtenMidiOf(event: Event): Int? {
        val step = event.step ?: return null
        val octave = event.octave ?: return null
        val semitone = naturalPitchClass(step)
        val value = 12 * (octave + 1) + semitone + (event.alter ?: 0)
        return value.takeIf { it in 0..127 }
    }

    private fun naturalPitchClass(step: PitchStep): Int = when (step) {
        PitchStep.C -> 0
        PitchStep.D -> 2
        PitchStep.E -> 4
        PitchStep.F -> 5
        PitchStep.G -> 7
        PitchStep.A -> 9
        PitchStep.B -> 11
    }

    private fun fifthsAt(score: Score, measureIndex: Int): Int =
        score.key_signatures
            .sortedBy { it.measure_index }
            .lastOrNull { it.measure_index <= measureIndex }
            ?.fifths ?: 0

    /**
     * 改写一个音后，小节里其他音的临时记号与新作用域可能不再匹配：
     * - 没有记号但会被调号/前文带成别的 alter → 补一个显式记号；
     * - 记号已经等于作用域原值 → 去掉（避免凭空制造「多余记号」警告）。
     *
     * 用既有 `ScoreSemantics.resolveAccidentals` 作为唯一口径反复修正，直到本小节
     * 所有音的 resolved alter 都等于各自 written alter。只动目标小节，不碰其他小节。
     */
    private fun normalizeAccidentals(score: Score, measureIndex: Int): Score {
        var current = score
        repeat(16) {
            val resolution = ScoreSemantics.resolveAccidentals(current)
            val fixes = HashMap<String, AccidentalDisplay>()
            for (alteration in resolution.alterations) {
                if (alteration.measure_index != measureIndex) continue
                val written = alteration.written_alter ?: continue
                if (alteration.resolved_alter != written) {
                    explicitAccidental(written)?.let { fixes[alteration.note_id] = it }
                }
            }
            val redundant = resolution.issues
                .filter { it.measure_index == measureIndex && it.code == IssueCodes.ACCIDENTAL_REDUNDANT }
                .mapNotNull { it.note_id }
                .toSet()
            var changed = false
            val edited = current.copy(
                measures = current.measures.map { measure ->
                    if (measure.measure_index != measureIndex) return@map measure
                    measure.copy(
                        voices = measure.voices.map { voice ->
                            voice.copy(
                                events = voice.events.map { e ->
                                    val fix = fixes[e.note_id]
                                    when {
                                        fix != null && e.accidental_display != fix -> {
                                            changed = true
                                            e.copy(accidental_display = fix)
                                        }
                                        e.note_id in redundant && e.accidental_display != null -> {
                                            changed = true
                                            e.copy(accidental_display = null)
                                        }
                                        else -> e
                                    }
                                },
                            )
                        },
                    )
                },
            )
            current = edited
            if (!changed) return current
        }
        return current
    }

    private fun explicitAccidental(alter: Int): AccidentalDisplay? = when (alter) {
        0 -> AccidentalDisplay.NATURAL
        1 -> AccidentalDisplay.SHARP
        -1 -> AccidentalDisplay.FLAT
        2 -> AccidentalDisplay.DOUBLE_SHARP
        -2 -> AccidentalDisplay.DOUBLE_FLAT
        else -> null
    }

    private val SHARP_STEPS = listOf(
        PitchStep.C, PitchStep.C, PitchStep.D, PitchStep.D, PitchStep.E, PitchStep.F,
        PitchStep.F, PitchStep.G, PitchStep.G, PitchStep.A, PitchStep.A, PitchStep.B,
    )
    private val SHARP_ALTERS = intArrayOf(0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 1, 0)
    private val FLAT_STEPS = listOf(
        PitchStep.C, PitchStep.D, PitchStep.D, PitchStep.E, PitchStep.E, PitchStep.F,
        PitchStep.G, PitchStep.G, PitchStep.A, PitchStep.A, PitchStep.B, PitchStep.B,
    )
    private val FLAT_ALTERS = intArrayOf(0, -1, 0, -1, 0, 0, -1, 0, -1, 0, -1, 0)

    fun applySlurAsTie(score: Score, fromNoteId: String): Score? {
        val slur = score.slurs.firstOrNull { it.from_note_id == fromNoteId } ?: return null
        val from = findEvent(score, slur.from_note_id) ?: return null
        val to = findEvent(score, slur.to_note_id) ?: return null
        if (from.pitch_midi == null || from.pitch_midi != to.pitch_midi) return null
        val groupId = from.tie?.tie_group_id?.takeIf { it.isNotBlank() }
            ?: to.tie?.tie_group_id?.takeIf { it.isNotBlank() }
            ?: "tie-${slur.from_note_id}-${slur.to_note_id}"

        fun edit(event: Event): Event {
            if (event.note_id != from.note_id && event.note_id != to.note_id) return event
            val remainingSlurs = event.slur_ids.filter { it != slur.slur_id }
            val existing = event.tie
            val tie = when (event.note_id) {
                from.note_id -> TieState(
                    is_tie_start = true,
                    is_tie_stop = existing?.is_tie_stop ?: false,
                    tie_group_id = groupId,
                )
                else -> TieState(
                    is_tie_start = existing?.is_tie_start ?: false,
                    is_tie_stop = true,
                    tie_group_id = groupId,
                )
            }
            return event.copy(slur_ids = remainingSlurs, tie = tie)
        }

        return score.copy(
            score_revision = score.score_revision + 1,
            slurs = score.slurs.filter { it.slur_id != slur.slur_id },
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map(::edit))
                    },
                )
            },
        )
    }

    /** 连音线类型的中文标签（面向校对页，不改变契约 wire 值）。 */
    fun slurKindLabel(kind: SlurKind): String = when (kind) {
        SlurKind.LEGATO -> "连音"
        SlurKind.HAMMER_ON -> "击弦"
        SlurKind.PULL_OFF -> "勾弦"
        SlurKind.SLIDE -> "滑音"
    }

    /**
     * 在 [fromNoteId] 与 [toNoteId] 之间新建一条连音线（legato）。
     *
     * 只接受两个已经存在、非休止符、音高不同的音，且 `from` 必须在乐谱顺序上早于
     * `to`；同音高按 F-03 属于延音线，不能用连音线表示。两端必须在同一 part，
     * 同一时刻的两个非装饰音不能新建连音线（和弦内音不连）；装饰音到主音可以连。
     * 同一对端点已经有连音线时拒绝重复创建。
     *
     * 新线按解析器的命名约定取 `s{from-note-id}`（冲突时加 `#2`、`#3`…），
     * 并把 id 同时写进两端事件的 `slur_ids`。找不到端点、反序、同音、休止、
     * 同 part 不成立、同一时刻或重复时返回 null。
     */
    fun addSlur(score: Score, fromNoteId: String, toNoteId: String): Score? {
        if (fromNoteId == toNoteId) return null
        val ordered = score.measures
            .sortedBy { it.measure_index }
            .flatMap { measure ->
                measure.voices.flatMap { voice ->
                    voice.events.sortedWith(compareBy({ it.onset_tick }, { it.note_id }))
                }
            }
        val fromIndex = ordered.indexOfFirst { it.note_id == fromNoteId }
        val toIndex = ordered.indexOfFirst { it.note_id == toNoteId }
        if (fromIndex < 0 || toIndex < 0 || fromIndex >= toIndex) return null
        val from = ordered[fromIndex]
        val to = ordered[toIndex]
        if (from.is_rest || to.is_rest) return null
        if (from.pitch_midi == null || to.pitch_midi == null) return null
        if (from.pitch_midi == to.pitch_midi) return null
        if (from.measure_index == to.measure_index &&
            from.onset_tick == to.onset_tick &&
            !from.is_grace && !to.is_grace
        ) {
            return null
        }
        val parts = HashMap<String, String>()
        for (measure in score.measures) {
            for (voice in measure.voices) {
                for (event in voice.events) parts[event.note_id] = voice.part_id
            }
        }
        val fromPart = parts[fromNoteId]
        val toPart = parts[toNoteId]
        if (fromPart == null || toPart == null || fromPart != toPart) return null
        if (score.slurs.any { it.from_note_id == fromNoteId && it.to_note_id == toNoteId }) return null

        val base = "s$fromNoteId"
        val used = score.slurs.map { it.slur_id }.toSet()
        var suffix = 1
        var slurId = base
        while (slurId in used) {
            suffix += 1
            slurId = "$base#$suffix"
        }
        val slur = Slur(
            slur_id = slurId,
            from_note_id = fromNoteId,
            to_note_id = toNoteId,
            kind = SlurKind.LEGATO,
        )
        val endpoints = setOf(fromNoteId, toNoteId)
        val updated = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            if (event.note_id in endpoints) {
                                event.copy(
                                    slur_ids = (event.slur_ids + slurId).distinct().sorted(),
                                )
                            } else {
                                event
                            }
                        },
                    )
                },
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = updated,
            slurs = score.slurs + slur,
        )
    }

    /**
     * 删除一条连音线：移除 `Score.slurs` 里的声明，并从所有事件（两端及其他引用了
     * 同一 id 的事件）的 `slur_ids` 中去掉它，避免留下悬挂引用。
     * 未知 [slurId] 返回 null。
     */
    fun deleteSlur(score: Score, slurId: String): Score? {
        if (score.slurs.none { it.slur_id == slurId }) return null
        val updated = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            if (slurId in event.slur_ids) {
                                event.copy(slur_ids = event.slur_ids.filterNot { it == slurId })
                            } else {
                                event
                            }
                        },
                    )
                },
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = updated,
            slurs = score.slurs.filterNot { it.slur_id == slurId },
        )
    }

    /** 校对页可选的连音线类型（只影响 `Score.slurs`，不新建/删除线）。 */
    fun slurKindChoices(): List<SlurKind> = listOf(
        SlurKind.LEGATO,
        SlurKind.HAMMER_ON,
        SlurKind.PULL_OFF,
        SlurKind.SLIDE,
    )

    /**
     * 把一条已有连音线改成 [kind] 的阻断原因；返回 null 表示可以改。
     *
     * 只检查当前谱面已经写明、能证明冲突的字段：两端音高不同、击弦/勾弦两端
     * 已知弦号相同且品位方向正确、滑音两端已知弦号相同且品位不同。弦号/品位
     * 仍为 null 时放行，由后续指法求解按 H10/H11 决定最终是否可行。
     * 同类型返回 null（调用方按 no-op 处理）。
     */
    fun changeSlurKindBlockReason(score: Score, slurId: String, kind: SlurKind): String? {
        val slur = score.slurs.firstOrNull { it.slur_id == slurId } ?: return "找不到这条连音线"
        if (slur.kind == kind) return null
        val from = findEvent(score, slur.from_note_id) ?: return "连音线起点不在谱面里"
        val to = findEvent(score, slur.to_note_id) ?: return "连音线终点不在谱面里"
        if (from.is_rest || to.is_rest || from.pitch_midi == null || to.pitch_midi == null) {
            return "连音线端点必须是发声音符"
        }
        if (from.pitch_midi == to.pitch_midi) return "两端同音高：同音相连属于延音线"
        when (kind) {
            SlurKind.LEGATO -> return null
            SlurKind.HAMMER_ON, SlurKind.PULL_OFF -> {
                val fromString = from.string_id
                val toString = to.string_id
                if (fromString != null && toString != null && fromString != toString) {
                    return "击弦/勾弦两端必须同弦（现在 $fromString 弦 → $toString 弦）"
                }
                val fromFret = from.fret
                val toFret = to.fret
                if (fromFret != null && toFret != null) {
                    if (kind == SlurKind.HAMMER_ON && toFret <= fromFret) {
                        return "击弦目标品 $toFret 不高于源音品 $fromFret"
                    }
                    if (kind == SlurKind.PULL_OFF && toFret >= fromFret) {
                        return "勾弦目标品 $toFret 不低于源音品 $fromFret"
                    }
                }
                return null
            }
            SlurKind.SLIDE -> {
                val fromString = from.string_id
                val toString = to.string_id
                if (fromString != null && toString != null && fromString != toString) {
                    return "滑音两端必须同弦（现在 $fromString 弦 → $toString 弦）"
                }
                val fromFret = from.fret
                val toFret = to.fret
                if (fromFret != null && toFret != null && fromFret == toFret) {
                    return "滑音两端品位相同（$fromFret）"
                }
                return null
            }
        }
    }

    /**
     * 把已有连音线 [slurId] 的类型改为 [kind]，统一走校对页撤销/重做。
     *
     * - 未知连音线、同类型、[changeSlurKindBlockReason] 有阻断原因时返回 null；
     * - 改成击弦/勾弦时按 F-03 清空**目标音**的 `right_finger`（左手指/弦号保留）；
     *   若目标音除右手字母外没有其它指法，连 `fingering_source`/`fingering_confidence`
     *   一并清空；改回连音不会自动恢复被清掉的右手字母；
     * - 端点 `slur_ids`、音高、时值、onset、延音线与小节结构都不变，`score_revision` +1。
     */
    fun changeSlurKind(score: Score, slurId: String, kind: SlurKind): Score? {
        val slur = score.slurs.firstOrNull { it.slur_id == slurId } ?: return null
        if (slur.kind == kind) return null
        if (changeSlurKindBlockReason(score, slurId, kind) != null) return null
        val clearTargetRightHand = kind == SlurKind.HAMMER_ON || kind == SlurKind.PULL_OFF
        val updated = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            if (clearTargetRightHand && event.note_id == slur.to_note_id &&
                                event.right_finger != null
                            ) {
                                val cleared = event.copy(right_finger = null)
                                if (cleared.left_finger == null && cleared.string_id == null) {
                                    cleared.copy(fingering_source = null, fingering_confidence = null)
                                } else {
                                    cleared
                                }
                            } else {
                                event
                            }
                        },
                    )
                },
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = updated,
            slurs = score.slurs.map { if (it.slur_id == slurId) it.copy(kind = kind) else it },
        )
    }

    /**
     * 新建或延长一条延音线（同音相连，F-03）的阻断原因；返回 null 表示可以连。
     *
     * 规则：
     * - 两端必须存在、非休止符、非装饰音，发声音高与**书写音高**（step/alter/octave）都相同；
     * - 两端必须在同一 part、同一声部、同一谱表，且终点在乐谱顺序上晚于起点（不同时刻）；
     * - 起点到终点之间不能再有同音高的音：延音线必须连到该声部的下一个同音；
     * - 起点若已有 tie，只能是「仅终点」（链尾），此时延长同一条链；已经连出延音线的
     *   起点、已经属于另一条延音线的终点都拒绝。
     *
     * 这也是 `addTie` 唯一的前置校验入口，避免 UI 与数据层规则不一致。
     */
    fun addTieBlockReason(score: Score, fromNoteId: String, toNoteId: String): String? {
        if (fromNoteId == toNoteId) return "起点和终点不能是同一个音"
        val from = findEvent(score, fromNoteId) ?: return "找不到起点"
        val to = findEvent(score, toNoteId) ?: return "找不到终点"
        if (from.is_rest || to.is_rest) return "休止符不能作延音线端点"
        if (from.is_grace || to.is_grace) return "装饰音不能作延音线端点"
        if (from.pitch_midi == null || to.pitch_midi == null) return "缺少音高"
        if (from.pitch_midi != to.pitch_midi) return "延音线只能连相同音高"
        if (from.step != to.step || from.alter != to.alter || from.octave != to.octave) {
            return "两端书写音高不同；异名同音请用连音线"
        }
        var fromVoice: Triple<String, Int, Int>? = null
        var toVoice: Triple<String, Int, Int>? = null
        for (measure in score.measures) {
            for (voice in measure.voices) {
                if (voice.events.any { it.note_id == fromNoteId }) {
                    fromVoice = Triple(voice.part_id, voice.voice_index, voice.staff_index)
                }
                if (voice.events.any { it.note_id == toNoteId }) {
                    toVoice = Triple(voice.part_id, voice.voice_index, voice.staff_index)
                }
            }
        }
        if (fromVoice == null || toVoice == null) return "找不到起点或终点所在声部"
        if (fromVoice != toVoice) return "延音线只能连同一 part、同一声部、同一谱表的音"
        if (from.measure_index == to.measure_index && from.onset_tick == to.onset_tick) {
            return "同一时刻的两个音不能连延音线"
        }
        val (fromPart, fromVoiceIndex, fromStaff) = fromVoice
        val sameVoice = score.measures
            .sortedBy { it.measure_index }
            .flatMap { measure ->
                measure.voices
                    .filter {
                        it.part_id == fromPart &&
                            it.voice_index == fromVoiceIndex &&
                            it.staff_index == fromStaff
                    }
                    .flatMap { it.events.sortedBy { event -> event.onset_tick } }
            }
        val fromIndex = sameVoice.indexOfFirst { it.note_id == fromNoteId }
        val toIndex = sameVoice.indexOfFirst { it.note_id == toNoteId }
        if (fromIndex < 0 || toIndex < 0) return "找不到起点或终点的顺序"
        if (toIndex <= fromIndex) return "终点必须在起点之后"
        val nextSamePitch = (fromIndex + 1 until toIndex)
            .firstOrNull { sameVoice[it].pitch_midi == from.pitch_midi }
        if (nextSamePitch != null) return "起点和终点之间还有同音高的音，延音线必须连到下一个同音"
        val fromTie = from.tie
        if (fromTie != null) {
            if (fromTie.is_tie_start) return "起点已经连出延音线"
            if (!fromTie.is_tie_stop) return "起点延音线状态不完整"
            if (fromTie.tie_group_id.isBlank()) return "起点延音链缺少编号"
        }
        if (to.tie != null) return "终点已经属于另一条延音线"
        return null
    }

    /**
     * 在 [fromNoteId] 与 [toNoteId] 之间新建延音线，或把链尾 [fromNoteId] 延长到 [toNoteId]。
     *
     * - 两端都没有 tie 时新建 `tie-{from}-{to}`（冲突时追加 `#2`、`#3`…），
     *   from 写 `is_tie_start`、to 写 `is_tie_stop`，共享同一个 `tie_group_id`；
     * - from 是已有链的终点（stop 且非 start）时沿用原 group，把 from 变成「stop+start」、
     *   to 变成新终点，形成三音以上的链；
     * - 终点作为延音终点按 F-03 右手必须为空，因此会清空 to 的 `right_finger`
     *   （不改其它指法字段与 `fingering_source`）；
     * - 不改音高、时值、小节、连音线与 `unparsed_nodes`。
     *
     * 不满足 `addTieBlockReason` 时返回 null。
     */
    fun addTie(score: Score, fromNoteId: String, toNoteId: String): Score? {
        if (addTieBlockReason(score, fromNoteId, toNoteId) != null) return null
        val from = findEvent(score, fromNoteId) ?: return null
        val to = findEvent(score, toNoteId) ?: return null
        val existingGroup = from.tie?.tie_group_id
        val groupId = existingGroup ?: run {
            val used = score.measures
                .flatMap { it.voices }
                .flatMap { it.events }
                .mapNotNull { it.tie?.tie_group_id }
                .toSet()
            val base = "tie-$fromNoteId-$toNoteId"
            var candidate = base
            var suffix = 1
            while (candidate in used) {
                suffix += 1
                candidate = "$base#$suffix"
            }
            candidate
        }
        val fromTie = if (existingGroup != null) {
            TieState(is_tie_start = true, is_tie_stop = true, tie_group_id = groupId)
        } else {
            TieState(is_tie_start = true, is_tie_stop = false, tie_group_id = groupId)
        }
        val toTie = TieState(is_tie_start = false, is_tie_stop = true, tie_group_id = groupId)
        val updated = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            when (event.note_id) {
                                fromNoteId -> event.copy(tie = fromTie)
                                toNoteId -> event.copy(tie = toTie, right_finger = null)
                                else -> event
                            }
                        },
                    )
                },
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = updated,
        )
    }

    /**
     * 删除一整条延音链：把共享 [tieGroupId] 的所有事件的 `tie` 清空。
     *
     * 契约里一条延音链共享同一个 group id，删除其中一段会让三音以上的链断成两截，因此
     * 这里按整条链删除（与 UI「删除此延音线」一致）。不改音高、时值与其他字段；
     * 未知或空白 group 返回 null。
     */
    fun deleteTie(score: Score, tieGroupId: String): Score? {
        if (tieGroupId.isBlank()) return null
        var found = false
        val updated = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            if (event.tie?.tie_group_id == tieGroupId) {
                                found = true
                                event.copy(tie = null)
                            } else {
                                event
                            }
                        },
                    )
                },
            )
        }
        if (!found) return null
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = updated,
        )
    }

    /**
     * 列出一条延音链里可断开的相邻连接（顺序与 [ScoreValidator] 的链内顺序一致）。
     * 只返回真正存在的连接：前一个是 start、后一个是 stop；未知/空白 group 返回空列表。
     */
    fun tieLinks(score: Score, tieGroupId: String): List<TieLink> {
        if (tieGroupId.isBlank()) return emptyList()
        val members = tieChainMembers(score, tieGroupId)
        return members.zipWithNext().mapNotNull { (from, to) ->
            if (from.tie?.is_tie_start == true && to.tie?.is_tie_stop == true) {
                TieLink(fromNoteId = from.note_id, toNoteId = to.note_id)
            } else {
                null
            }
        }
    }

    /**
     * 只断开延音链中的一段连接（[fromNoteId] → [toNoteId]，必须链内相邻），把一条链分成
     * 两条链，而不是像 [deleteTie] 那样整条清空。
     *
     * - 前缀保留原 group：from 原为「起点」则清空 tie，原为「终点+起点」则退成「终点」；
     * - 后缀另起一个不冲突的 group：to 原为「终点+起点」则退成「起点」，原为链尾「终点」
     *   则清空 tie；其余后缀成员跟着换 group；
     * - 不改音高、时值、右手与连音线，也不恢复连到终点时清掉的 `right_finger`。
     *
     * 两端不存在、不同 group、不是相邻连接、状态不完整或任一为空时返回 null。
     */
    fun deleteTieLink(score: Score, fromNoteId: String, toNoteId: String): Score? {
        if (fromNoteId == toNoteId) return null
        val from = findEvent(score, fromNoteId) ?: return null
        val to = findEvent(score, toNoteId) ?: return null
        val fromTie = from.tie ?: return null
        val toTie = to.tie ?: return null
        val groupId = fromTie.tie_group_id
        if (groupId.isBlank() || groupId != toTie.tie_group_id) return null
        if (!fromTie.is_tie_start || !toTie.is_tie_stop) return null
        val links = tieLinks(score, groupId)
        if (links.none { it.fromNoteId == fromNoteId && it.toNoteId == toNoteId }) return null

        val members = tieChainMembers(score, groupId)
        val fromIndex = members.indexOfFirst { it.note_id == fromNoteId }
        val toIndex = members.indexOfFirst { it.note_id == toNoteId }
        if (fromIndex < 0 || toIndex != fromIndex + 1) return null

        val suffix = if (toTie.is_tie_start) members.drop(toIndex) else emptyList()
        val newGroupId = if (suffix.isEmpty()) {
            null
        } else {
            val used = score.measures
                .flatMap { it.voices }
                .flatMap { it.events }
                .mapNotNull { it.tie?.tie_group_id }
                .toSet()
            val base = "tie-$toNoteId-${members.last().note_id}"
            var candidate = base
            var suffixNumber = 1
            while (candidate in used) {
                suffixNumber += 1
                candidate = "$base#$suffixNumber"
            }
            candidate
        }
        val suffixIds = suffix.map { it.note_id }.toSet()
        val updated = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            when {
                                event.note_id == fromNoteId -> event.copy(
                                    tie = if (fromTie.is_tie_stop) {
                                        TieState(
                                            is_tie_start = false,
                                            is_tie_stop = true,
                                            tie_group_id = groupId,
                                        )
                                    } else {
                                        null
                                    },
                                )
                                event.note_id == toNoteId && toTie.is_tie_start -> event.copy(
                                    tie = TieState(
                                        is_tie_start = true,
                                        is_tie_stop = false,
                                        tie_group_id = newGroupId ?: groupId,
                                    ),
                                )
                                event.note_id == toNoteId -> event.copy(tie = null)
                                event.note_id in suffixIds -> event.copy(
                                    tie = event.tie?.copy(tie_group_id = newGroupId ?: groupId),
                                )
                                else -> event
                            }
                        },
                    )
                },
            )
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = updated,
        )
    }

    private fun tieChainMembers(score: Score, tieGroupId: String): List<Event> =
        score.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .filter { it.tie?.tie_group_id == tieGroupId }
            .sortedWith(
                compareBy({ it.measure_index }, { it.onset_tick }, { it.voice_index }, { it.note_id }),
            )

    /**
     * 采用一个右手字母候选（校对页人工确认，对应规格 §6.3.2 的「归属最近音符 → 映射
     * RightFinger」）。只把 [letter] 写到该音的 `right_finger`，并把 `fingering_source`
     * 记为 [FingeringSource.ORIGINAL_PRINT]（原谱指法；契约里对应路线文档的
     * `ORIGINAL_FINGERING`）。不改音高/时值/其他指法字段，也不改 `review_status`（本音的
     * 音高/时值仍是自动识别结果）。
     *
     * 找不到该音、目标是休止符/装饰音、字母不在 p/i/m/a 时返回 null；重复采用同一字母仍是
     * 幂等的新 Score。
     */
    fun applyRightHandFingering(score: Score, noteId: String, letter: String): Score? {
        if (letter !in RIGHT_HAND_LETTERS) return null
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        val replacement = event.copy(
            right_finger = letter,
            fingering_source = FingeringSource.ORIGINAL_PRINT,
        )
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { e -> if (e.note_id == noteId) replacement else e })
                    },
                )
            },
        )
    }

    /**
     * 把一个圈号候选采用为该音的**弦号**（校对页人工确认）。
     *
     * 出版谱的圈号多数是弦号（ADR-013），项目排版约定 F-07 的圈号是左手指法；两种含义
     * 无法从像素判定，因此只在用户点选时写入。写 `string_id` 并把 `fingering_source` 记为
     * [FingeringSource.ORIGINAL_PRINT]，不改音高/时值/其他指法字段与 `review_status`。
     *
     * [stringNumber] 必须在 1..6（F-06 恒为六弦）；找不到该音、目标是休止符/装饰音时返回 null。
     * 不校验音高与该弦是否相容——这是原谱的转写，矛盾留给乐理校验提示。
     */
    fun applyStringNumber(score: Score, noteId: String, stringNumber: Int): Score? {
        if (stringNumber !in 1..6) return null
        return writeFingering(score, noteId) { it.copy(
            string_id = stringNumber,
            fingering_source = FingeringSource.ORIGINAL_PRINT,
        ) }
    }

    /**
     * 把一个圈号候选采用为该音的**左手手指**（校对页人工确认，项目排版约定 F-07）。
     *
     * 写 `left_finger` 并把 `fingering_source` 记为 [FingeringSource.ORIGINAL_PRINT]，不改
     * 弦号/品位/右手字段与 `review_status`。[finger] 必须在 1..4（F-07 只用 ⓵⓶⓷⓸）。
     */
    fun applyLeftHandFinger(score: Score, noteId: String, finger: Int): Score? {
        if (finger !in 1..4) return null
        return writeFingering(score, noteId) { it.copy(
            left_finger = finger,
            fingering_source = FingeringSource.ORIGINAL_PRINT,
        ) }
    }

    /**
     * 人工填写或清除一个音的指法（校对页「人工指法」）。
     *
     * 把 [leftFinger]（1..4 或 null）、[stringNumber]（1..6 或 null）、[fret]（0..19 或 null）
     * 与 [rightLetter]（p/i/m/a 或 null）**原样写入**对应字段；四者为空即清除本音指法。
     * [fret] 缺省为 null（不写品位），界面每次点击都要把当前品位一起传回来，否则会清掉品位。
     * 品位为 0 表示空弦：契约规定空弦 `left_finger = null`，此时左手通道一律写 null，不写传入的手指。
     * 人工写入把
     * `fingering_source` 记为 [FingeringSource.USER]，并清空自动识别的
     * `fingering_confidence`；从原图候选采用仍走 `applyXxx` 的 ORIGINAL_PRINT，不经过这里。
     *
     * 不存在的音、休止符、装饰音、越界取值返回 null。目标字段、来源与置信度都已等于
     * 目标状态时原样返回 [score]（不升 revision），供界面避免生成空的撤销步骤。
     * 回写已通过 [MusicXmlWriter] 的 `string`/`fret`/`fingering`/`pluck` 导出，并再解析回同值。
     * 品位写入后，同弦不同品的校验（`STRING_FRET_CONFLICT`）由 `ScoreSemantics.validate` 报出。
     */
    fun applyManualFingering(
        score: Score,
        noteId: String,
        leftFinger: Int?,
        stringNumber: Int?,
        rightLetter: String?,
        fret: Int? = null,
    ): Score? {
        if (leftFinger != null && leftFinger !in 1..4) return null
        if (stringNumber != null && stringNumber !in 1..6) return null
        if (fret != null && fret !in 0..19) return null
        if (rightLetter != null && rightLetter !in RIGHT_HAND_LETTERS) return null
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        // 空弦没有左手手指（契约「空弦为 null」）：品位为 0 时左手通道写 null。
        val writtenFinger = if (fret == 0) null else leftFinger
        val hasFinger = writtenFinger != null || stringNumber != null || rightLetter != null || fret != null
        val targetSource = if (hasFinger) FingeringSource.USER else null
        if (event.left_finger == writtenFinger &&
            event.string_id == stringNumber &&
            event.fret == fret &&
            event.right_finger == rightLetter &&
            event.fingering_confidence == null &&
            event.fingering_source == targetSource
        ) {
            return score
        }
        return writeFingering(score, noteId) { it.copy(
            left_finger = writtenFinger,
            string_id = stringNumber,
            fret = fret,
            right_finger = rightLetter,
            fingering_confidence = null,
            fingering_source = targetSource,
        ) }
    }

    /** 指定小节/onset 的第一个和弦标记；没有时返回 null。 */
    fun harmonyAt(score: Score, measureIndex: Int, tickInMeasure: Long): HarmonyMark? =
        score.harmonies.firstOrNull {
            it.measure_index == measureIndex && it.tick_in_measure == tickInMeasure
        }

    /**
     * 在指定小节/onset 写入一个（替换该处已有）和弦标记（校对页人工输入，契约 1.3.0）。
     *
     * `text` 由 [HarmonyText.format] 按根音/kind/低音统一拼出，与 MusicXML 导入共用同一份
     * 显示规则。kind 为空、根音/低音升降超出 -2..2、小节或 tick 越界返回 null；同位置已有
     * 完全相同的和弦时不升 revision 原样返回。`kindText` 用于保留 MusicXML `<kind text>`
     * 的人工/导入显示文字；新输入通常传 null。`bassStep == null` 时忽略 `bassAlter`。
     *
     * 只改 `Score.harmonies` 与 `score_revision`，不触碰事件、时值、指法、连音/延音与导出
     * 之外的字段；同一小节/onset 的旧和弦被替换，其它位置的和弦保持不变。
     */
    fun setHarmony(
        score: Score,
        measureIndex: Int,
        tickInMeasure: Long,
        rootStep: PitchStep,
        rootAlter: Int,
        kind: String,
        kindText: String? = null,
        bassStep: PitchStep? = null,
        bassAlter: Int? = null,
    ): Score? {
        val measure = score.measures.getOrNull(measureIndex) ?: return null
        if (tickInMeasure !in 0 until measure.duration_ticks) return null
        if (rootAlter !in -2..2) return null
        if (kind.isBlank()) return null
        if (bassStep != null && bassAlter != null && bassAlter !in -2..2) return null
        val normalizedKindText = kindText?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedBassAlter = if (bassStep == null) null else bassAlter ?: 0
        val text = HarmonyText.format(
            rootStep = rootStep,
            rootAlter = rootAlter,
            kind = kind.trim(),
            kindText = normalizedKindText,
            bassStep = bassStep,
            bassAlter = normalizedBassAlter,
        )
        if (text.isEmpty()) return null
        val mark = HarmonyMark(
            measure_index = measureIndex,
            tick_in_measure = tickInMeasure,
            text = text,
            root_step = rootStep,
            root_alter = rootAlter,
            kind = kind.trim(),
            kind_text = normalizedKindText,
            bass_step = bassStep,
            bass_alter = normalizedBassAlter,
        )
        val existing = score.harmonies.filter {
            it.measure_index == measureIndex && it.tick_in_measure == tickInMeasure
        }
        if (existing.size == 1 && existing.first() == mark) return score
        val others = score.harmonies.filterNot {
            it.measure_index == measureIndex && it.tick_in_measure == tickInMeasure
        }
        return score.copy(
            score_revision = score.score_revision + 1,
            harmonies = (others + mark).sortedWith(
                compareBy(
                    { it.measure_index },
                    { it.tick_in_measure },
                    { it.text },
                    { it.kind },
                ),
            ),
        )
    }

    /**
     * 删除指定小节/onset 的所有和弦标记；小节或 tick 越界返回 null，该位置没有和弦时
     * 原样返回（不升 revision）。其它位置和弦与乐谱其它字段不变。
     */
    fun deleteHarmony(score: Score, measureIndex: Int, tickInMeasure: Long): Score? {
        val measure = score.measures.getOrNull(measureIndex) ?: return null
        if (tickInMeasure !in 0 until measure.duration_ticks) return null
        val remaining = score.harmonies.filterNot {
            it.measure_index == measureIndex && it.tick_in_measure == tickInMeasure
        }
        if (remaining.size == score.harmonies.size) return score
        return score.copy(
            score_revision = score.score_revision + 1,
            harmonies = remaining,
        )
    }

    /** 对命中 [noteId] 的非休止/非装饰音事件应用 [edit]，返回 revision+1 的新 Score。 */
    private fun writeFingering(score: Score, noteId: String, edit: (Event) -> Event): Score? {
        val event = findEvent(score, noteId) ?: return null
        if (event.is_rest || event.is_grace) return null
        val replacement = edit(event)
        return score.copy(
            score_revision = score.score_revision + 1,
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { e -> if (e.note_id == noteId) replacement else e })
                    },
                )
            },
        )
    }

    private fun findEvent(score: Score, noteId: String): Event? {
        for (measure in score.measures) for (voice in measure.voices) for (event in voice.events) {
            if (event.note_id == noteId) return event
        }
        return null
    }
}

/**
 * Decode [file]'s [pageIndex] and run homr on device, then adapt to the contract + analyzer.
 *
 * Runs on [Dispatchers.Default]. [isCancelled] is polled by the pipeline and should also
 * respect the caller's timeout; this function adds its own [timeoutMs] budget.
 */
suspend fun recognizePickedFile(
    file: PickedRecognitionFile,
    pageIndex: Int,
    timeoutMs: Long = 60_000,
    isCancelled: () -> Boolean = { false },
    onProgress: (String) -> Unit = {},
    /** 识别前检查页已经解码并评过质量时传进来，避免重复解码；null 则在本函数内解码。 */
    inspection: PageInspection? = null,
): ProofreadingModel = withContext(Dispatchers.Default) {
    val started = TimeSource.Monotonic.markNow()
    var timeoutTriggered = false
    val cancelled: () -> Boolean = {
        if (isCancelled()) {
            true
        } else if (started.elapsedNow() >= timeoutMs.milliseconds) {
            timeoutTriggered = true
            true
        } else {
            false
        }
    }
    try {
        val checked = if (inspection != null) {
            inspection
        } else {
            onProgress("解码页面")
            val decoded = inspectPickedPage(file, pageIndex)
            onProgress("页面质量检查")
            decoded
        }
        val pageCount = checked.pageCount
        require(pageIndex in 0 until pageCount) { "页码超出范围：$pageIndex / $pageCount" }
        val decoded = checked.decoded
        val quality = checked.quality
        if (cancelled()) throw HomrRecognitionCancelledException()
        val recognized = recognizePageOnDevice(
            rgb = decoded.rgb,
            width = decoded.width,
            height = decoded.height,
            title = file.name.substringBeforeLast('.'),
            onProgress = onProgress,
            isCancelled = cancelled,
        )
        val elapsed = started.elapsedNow().inWholeMilliseconds
        val format = when {
            file.name.lowercase().endsWith(".jpg") || file.name.lowercase().endsWith(".jpeg") -> ImageFormat.JPEG
            else -> ImageFormat.PNG
        }
        val raster = RasterPage(
            page_id = "${file.name}#p${pageIndex + 1}",
            width_px = decoded.width,
            height_px = decoded.height,
            dpi = 300,
            format = format,
            bytes = file.bytes,
        )
        val adapter = HomrOmrAdapter()
        val assetSha = sha256Hex(file.bytes)
        val proof = adapter.toProofreadingPage(
            result = recognized,
            page = raster,
            pageIndex = pageIndex,
            elapsedMs = elapsed,
            rawAssetSha256 = assetSha,
        )
        // 核心在识别时同时给了「自动修复前」的 XML 与 token 映射；构造可切换的校对页。
        val rawProof = recognized.musicXmlBeforeAutoRepair?.let { rawXml ->
            adapter.toProofreadingPage(
                result = recognized,
                page = raster,
                pageIndex = pageIndex,
                elapsedMs = elapsed,
                rawAssetSha256 = assetSha,
                musicXml = rawXml,
                generatedNotes = recognized.generatedNotesBeforeAutoRepair,
            )
        }
        val autoRepair = if (recognized.autoRepairs.isNotEmpty() && rawProof != null) {
            OmrAutoRepairInfo(items = recognized.autoRepairs, applied = true, alternativeProof = rawProof)
        } else {
            null
        }
        onProgress("乐理校验")
        ProofreadingModel(
            file = file,
            pageIndex = pageIndex,
            pageCount = pageCount,
            decoded = decoded,
            proof = proof,
            issues = proofreadingIssues(proof.page.score),
            elapsedMs = elapsed,
            quality = quality,
            autoRepair = autoRepair,
        )
    } catch (e: HomrNoStaffDetectedException) {
        throw IllegalStateException("未检测到五线谱：可能是封面/文字页、页面过小或全是 TAB（TAB 不识别）", e)
    } catch (e: HomrRecognitionCancelledException) {
        if (timeoutTriggered) throw OmrTimeoutException(timeoutMs) else throw OmrCancelledException()
    }
}
