package com.guitarscore.tools.scorelint

import com.guitarscore.contract.ContractException
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringWeights
import com.guitarscore.contract.KbHandle
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.MidiPitch
import com.guitarscore.contract.ParseException
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.WeightTable
import com.guitarscore.contract.StringTuning as ContractStringTuning
import com.guitarscore.contract.Tuning as ContractTuning
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.FingeringSolverSettings
import com.guitarscore.core.fingering.SoftCostRules
import com.guitarscore.core.model.Tuning as ModelTuning
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.core.theory.GuitarTunings
import com.guitarscore.core.theory.StandardGuitarKnowledgeBase
import java.io.File
import java.io.IOException

/**
 * 全链路的三段真实步骤：`MusicXmlScoreParser` → `ScoreSemantics.expand` → `FingeringSolverImpl`。
 *
 * 这里**不**重写任何一段算法：只负责读文件、计时、把各模块的公开 API 接起来，
 * 并把契约异常翻译成退出码。
 */
internal object Pipeline {

    /** 契约里 `SolveOptions` 的默认束宽（F-09）。 */
    const val DEFAULT_BEAM_WIDTH: Int = 64

    /** 契约 `SolveOptions.time_budget_ms` 的单页预算；`solve` / `bench` 默认用它。 */
    const val DEFAULT_TIME_BUDGET_MS: Int = 400

    /** 契约 `SolveOptions.max_shapes_per_event`。 */
    const val DEFAULT_MAX_SHAPES_PER_EVENT: Int = 48

    /** 求解器实现里的默认速度；`LinearTimeline` 不带 tempo，只能由调用方给。 */
    const val DEFAULT_TEMPO_BPM: Double = 120.0

    /** 导入 + 展开；任何失败都是「输入错误」（退出码 2）。 */
    fun load(file: File): LoadedScore {
        if (!file.isFile) throw InputError("文件不存在：${file.path}")
        val bytes = try {
            file.readBytes()
        } catch (e: IOException) {
            throw InputError("读不了文件 ${file.path}：${e.message}", e)
        }
        if (bytes.isEmpty()) throw InputError("文件是空的：${file.path}（不是合法 MusicXML）")
        val lowerName = file.name.lowercase()
        if (!lowerName.endsWith(".musicxml") && !lowerName.endsWith(".xml")) {
            throw InputError(
                "不支持的谱面格式：${file.name}\n" +
                    "  本工具只接 MusicXML（.musicxml / .xml）；MIDI、图片、PDF 属于其他通道。",
            )
        }

        val parseStart = System.nanoTime()
        val score = try {
            MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        } catch (e: ParseException) {
            throw InputError("MusicXML 解析失败：${file.path}\n  ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            // 解析器对结构性错误可能抛 IllegalArgumentException；同样属于输入问题。
            throw InputError("MusicXML 解析失败：${file.path}\n  ${e.message}", e)
        }
        val parseMs = elapsedMs(parseStart)

        val expandStart = System.nanoTime()
        val timeline = try {
            ScoreSemantics.expand(score)
        } catch (e: ContractException) {
            throw InputError("演奏顺序展开失败：${file.path}\n  ${e.message}", e)
        }
        val expandMs = elapsedMs(expandStart)

        return LoadedScore(file, score, timeline, parseMs, expandMs)
    }

    /**
     * 求解指法（契约 `solve`）。
     *
     * 失败不抛：返回 [SolveOutcome.Failed]，由命令决定退出码 1 并打印原因。
     *
     * @param maxCandidates 1..3（契约 `max_candidates` 的上限）。
     * @param timeBudgetMs 契约硬预算；超预算 = 质量失败，不是输入错误。
     */
    fun solve(
        loaded: LoadedScore,
        maxCandidates: Int = 3,
        timeBudgetMs: Int = DEFAULT_TIME_BUDGET_MS,
    ): SolveOutcome {
        if (loaded.soundingEvents.isEmpty()) {
            // 整曲没有发声事件：契约求解器明确拒绝这种输入（不是崩溃），这里给空结果。
            return SolveOutcome.Ok(emptyResult(loaded), 0.0)
        }
        val tempo = loaded.tempoBpm ?: DEFAULT_TEMPO_BPM
        val solver = FingeringSolverImpl(
            settings = FingeringSolverSettings(
                defaultTempoBpm = tempo,
                defaultTicksPerQuarter = loaded.score.ticks_per_quarter,
            ),
        )
        // 知识库句柄：正式实现应落在 core/theory（StandardGuitarKnowledgeBase.load），
        // 目前仓库里没有生产实现，见 TheoryKbHandle 的 KDoc。
        val knowledgeBase = TheoryKbHandle(tuningId = loaded.score.tuning.tuning_id)
        val options = SolveOptions(
            beam_width = DEFAULT_BEAM_WIDTH,
            max_candidates = maxCandidates.coerceIn(1, 3),
            time_budget_ms = timeBudgetMs,
            max_shapes_per_event = DEFAULT_MAX_SHAPES_PER_EVENT,
        )
        val start = System.nanoTime()
        return try {
            val result = solver.solve(loaded.timeline, knowledgeBase, options)
            SolveOutcome.Ok(result, elapsedMs(start))
        } catch (e: ContractException) {
            SolveOutcome.Failed(e.message ?: e::class.simpleName ?: "未知契约错误", elapsedMs(start))
        } catch (e: IllegalArgumentException) {
            // 问题构造阶段的输入不合法（例如一个 onset 超过 6 个音）：是质量问题，不是崩溃。
            SolveOutcome.Failed(
                "求解输入不合法：${e.message ?: e::class.simpleName}",
                elapsedMs(start),
            )
        }
    }

    private fun emptyResult(loaded: LoadedScore): FingeringResult = FingeringResult(
        version = MODEL_VERSION,
        timeline_revision = loaded.score.score_revision,
        algo_version = "",
        locked_note_ids = emptySet(),
        candidate_count = 0,
        selected_candidate_rank = 0,
        candidates = emptyList(),
        unsolvable = emptyList(),
    )

    private fun elapsedMs(startNanos: Long): Double = (System.nanoTime() - startNanos) / 1_000_000.0
}

/** 一次成功导入 + 展开的结果，带实测耗时。 */
internal class LoadedScore(
    val file: File,
    val score: Score,
    val timeline: LinearTimeline,
    val parseMs: Double,
    val expandMs: Double,
) {
    /** 需要指法的发声事件（休止、纯延音终点不算）。 */
    val soundingEvents: List<LinearEvent> = timeline.events.filter { it.isSounding() }

    /** 谱面事件总数（含休止与纯延音终点）。 */
    val totalEvents: Int get() = timeline.events.size

    /**
     * 全曲第一个速度标记。
     *
     * **契约缺口**：`LinearTimeline` 不带 tempo，而指法求解的换把可行性要毫秒。
     * 这里只能取第一处速度；曲中变速不会体现在求解里。求解器实现自己也承认这一点
     * （`FingeringSolverSettings.defaultTempoBpm` 的 KDoc）。
     */
    val tempoBpm: Double? =
        score.tempo_map.minWithOrNull(compareBy({ it.measure_index }, { it.tick_in_measure }))?.bpm
}

/** 求解结果：成功带契约 `FingeringResult`，失败带人话原因（用于退出码 1）。 */
internal sealed interface SolveOutcome {
    class Ok(val result: FingeringResult, val solveMs: Double) : SolveOutcome
    class Failed(val message: String, val solveMs: Double) : SolveOutcome
}

/** 发声事件：非休止、有音高、且不是「纯延音终点」。判定口径与黄金集 §1 一致。 */
internal fun LinearEvent.isPureTieStop(): Boolean {
    val tie = source_event.tie ?: return false
    return tie.is_tie_stop && !tie.is_tie_start
}

internal fun LinearEvent.isSounding(): Boolean = !is_rest && pitch_midi != null && !isPureTieStop()

/**
 * 契约 `KbHandle` 的**工具内临时实现**。
 *
 * ## 为什么工具里要自己写一个
 *
 * `contracts.contract.KbHandle` 在仓库里没有生产实现：`StandardGuitarKnowledgeBase`
 * 的 KDoc 自己写着 `load(version): KbHandle` 尚未实现，唯一的实现是
 * `core/fingering/src/commonTest/.../ContractTimelineFixture.kt` 里的 `FakeKbHandle`
 * （测试夹具，不能给生产/工具用）。而 `FingeringSolverImpl.solve(timeline, kb, opts)`
 * 必须吃一个 `KbHandle`。
 *
 * 所以这里用**真实数据**装配一个最小句柄：
 * - 定弦/指板：`StandardGuitarKnowledgeBase` + `GuitarTunings`（与 `core/theory` 同一张表）；
 * - 权重：`SoftCostRules.builtInDefault()`（与 `rules/v1.0.0/fingering-weights.yaml`
 *   逐字段一致，由 `core/fingering` 的 `SoftCostRulesFileTest` 保证）。
 *
 * **没有伪造任何数值**。但它确实是临时接线：
 * TODO(T-0002 补丁)：正式实现应落在 `core/theory` 的
 * `StandardGuitarKnowledgeBase.load(version): KbHandle`，届时本类删除，工具直接复用。
 *
 * @param tuningId 曲谱定弦 id（`Score.tuning.tuning_id`）；未知 id 回退标准定弦。
 */
internal class TheoryKbHandle(
    tuningId: String,
    private val rules: SoftCostRules = SoftCostRules.builtInDefault(),
) : KbHandle {

    private val knowledgeBase = StandardGuitarKnowledgeBase()

    private val resolvedTuningId: String = GuitarTunings.normalizeId(tuningId)
        .takeIf { GuitarTunings.byId(it) != null }
        ?: GuitarTunings.STANDARD_ID

    private val fretboard = knowledgeBase.fretboardFor(resolvedTuningId)

    /** 工具没做版本化配置加载，请求版本恒为空。 */
    override val requested_version: String = ""

    override val effective_version: String = rules.version

    override val is_fallback: Boolean = rules.isFallback

    override val fallback_reason: String? = rules.fallbackReason

    override fun tuning(id: String): ContractTuning {
        val known = GuitarTunings.byId(id)
        val resolvedId = if (known != null) GuitarTunings.normalizeId(id) else GuitarTunings.STANDARD_ID
        val tuning: ModelTuning = known ?: GuitarTunings.standard
        return ContractTuning(
            version = MODEL_VERSION,
            tuning_id = resolvedId,
            name = tuningName(resolvedId),
            strings = (1..ModelTuning.STANDARD_STRING_COUNT).map { stringId ->
                val pitch = tuning.pitchOfString(stringId)
                ContractStringTuning(
                    string_id = stringId,
                    open_pitch_midi = pitch.midi,
                    open_pitch_name = pitch.fullName,
                    open_string_label = "$stringId 弦 ${pitch.fullName}",
                )
            },
        )
    }

    override fun fretPitch(stringId: Int, fret: Int): MidiPitch = fretboard.midiAt(stringId, fret)

    /**
     * 知识库权重 → 契约七项。
     *
     * 字段映射与 `FingeringSolverImpl.rulesFor` 的反向映射一致（那里是
     * move←shift、position←openString、melody←voiceLeading、barre←commonPattern、
     * hold←retention），所以这里回填后求解器拿到的仍然是同一组权重，不会二次改标定。
     */
    override fun weights(version: String): WeightTable {
        val weights = rules.weights
        return WeightTable(
            version = rules.version,
            min_engine_version = rules.minEngineVersion,
            weights = FingeringWeights(
                move = weights.shift,
                stretch = weights.stretch,
                hold = weights.retention,
                melody = weights.voiceLeading,
                righthand = weights.righthand,
                barre = weights.commonPattern,
                position = weights.openString,
            ),
            is_fallback = rules.isFallback,
            fallback_reason = rules.fallbackReason,
        )
    }

    private fun tuningName(id: String): String = when (id) {
        GuitarTunings.STANDARD_ID -> "Standard E (E2 A2 D3 G3 B3 E4)"
        GuitarTunings.DROP_D_ID -> "Drop D (D2 A2 D3 G3 B3 E4)"
        GuitarTunings.DADGAD_ID -> "DADGAD (D2 A2 D3 G3 A3 D4)"
        else -> id
    }
}
