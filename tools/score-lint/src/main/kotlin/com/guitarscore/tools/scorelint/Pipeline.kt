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
import com.guitarscore.core.fingering.BeamSearchSettings
import com.guitarscore.core.fingering.FingeringDiagnostics
import com.guitarscore.core.fingering.FingeringKnowledgeBase
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.FingeringSolverSettings
import com.guitarscore.core.fingering.MelodyLinePlanner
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
     * @param beamWidth 初始束宽；默认 F-09 的 64，只用于 A/B 与 F-04 实验。
     * @param useAdaptiveBeamWidth F-04 的可选自动加宽（默认关闭；打开后仍受 timeBudgetMs 约束）。
     * @param maxAdaptiveBeamWidth 自动加宽上限。
     * @param useOpenStringContext 路线 §6.4 空弦乐句语境（T-0203，默认开启）；false 用于 A/B。
     */
    fun solve(
        loaded: LoadedScore,
        maxCandidates: Int = 3,
        timeBudgetMs: Int = DEFAULT_TIME_BUDGET_MS,
        beamWidth: Int = DEFAULT_BEAM_WIDTH,
        useMelodyFirst: Boolean = true,
        melodyDeviationWeight: Double = MelodyLinePlanner.DEFAULT_DEVIATION_WEIGHT,
        useVoiceContext: Boolean = false,
        useOpenStringContext: Boolean = true,
        useAdaptiveBeamWidth: Boolean = false,
        maxAdaptiveBeamWidth: Int = BeamSearchSettings.DEFAULT_MAX_ADAPTIVE_BEAM_WIDTH,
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
                useMelodyFirst = useMelodyFirst,
                melodyDeviationWeight = melodyDeviationWeight,
                useVoiceContext = useVoiceContext,
                useOpenStringContext = useOpenStringContext,
                useAdaptiveBeamWidth = useAdaptiveBeamWidth,
                maxAdaptiveBeamWidth = maxAdaptiveBeamWidth,
            ),
        )
        // 知识库句柄：生产实现已在 :core:fingering 的 FingeringKnowledgeBase（T-0305 顺手
        // 补上的欠账）。工具不再自己写一份，避免两套权重映射。
        val knowledgeBase = FingeringKnowledgeBase().load(loaded.score.tuning.tuning_id)
        val options = SolveOptions(
            beam_width = beamWidth,
            max_candidates = maxCandidates.coerceIn(1, 3),
            time_budget_ms = timeBudgetMs,
            max_shapes_per_event = DEFAULT_MAX_SHAPES_PER_EVENT,
        )
        val start = System.nanoTime()
        return try {
            val report = solver.solveWithDiagnostics(loaded.timeline, knowledgeBase, options)
            SolveOutcome.Ok(report.result, elapsedMs(start), report.diagnostics)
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
    class Ok(
        val result: FingeringResult,
        val solveMs: Double,
        val diagnostics: FingeringDiagnostics? = null,
    ) : SolveOutcome
    class Failed(val message: String, val solveMs: Double) : SolveOutcome
}

/** 发声事件：非休止、有音高、且不是「纯延音终点」。判定口径与黄金集 §1 一致。 */
internal fun LinearEvent.isPureTieStop(): Boolean {
    val tie = source_event.tie ?: return false
    return tie.is_tie_stop && !tie.is_tie_start
}

internal fun LinearEvent.isSounding(): Boolean = !is_rest && pitch_midi != null && !isPureTieStop()
