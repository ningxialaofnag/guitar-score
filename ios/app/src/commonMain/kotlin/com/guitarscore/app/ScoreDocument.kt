package com.guitarscore.app

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.Viewport
import com.guitarscore.core.fingering.FingeringKnowledgeBase
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.FingeringSolverSettings
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.time.TimeSource

/**
 * 一首曲子装载完成后的全部产物：排版结果（给 [ScorePageView] 画）+ 几项概览数字。
 *
 * 这里**只持有派生数据**（`LayoutResult` 本身就是派生物，契约 §LayoutEngine：不得写回
 * Score 或数据库），不持有 `Score`/`LinearTimeline`：界面层因此拿不到时间轴，也就
 * 不可能按时间反推横向坐标（F-04）。
 */
data class ScoreDocument(
    val entry: LibraryEntry,
    val layout: LayoutResult,
    /** 记谱小节数（排版按记谱顺序，不含反复重复）。 */
    val measureCount: Int,
    /** 时间轴事件数（含反复展开）。 */
    val timelineEventCount: Int,
    /** 谱面音符数（所有声部的事件数，含休止）。 */
    val noteCount: Int,
    /** 求解出的指法候选数（1..3）。 */
    val candidateCount: Int,
    /** 求解 + 排版的总耗时（毫秒，桌面测试与模拟器数字只作量级参考）。 */
    val elapsedMs: Double,
) {
    val pageCount: Int get() = layout.pages.size
    val systemCount: Int get() = layout.system_count
}

/**
 * 曲谱装载：`MusicXML → Score → LinearTimeline → 求解指法 → 排版`。
 *
 * 为什么装配放在外壳里而不是 `:ui` 或 `core/`：
 * - `:ui` 不许依赖 semantic/musicxml（F-04，见 ui/build.gradle.kts）；
 * - `core/` 是九个纯算法模块，不该知道「整个流程怎么串」；
 * - 装配点是可执行程序/外壳的职责（与 `tools/score-lint` 的 Pipeline、`:ui:preview` 同性质）。
 *
 * 求解与排版参数取自契约默认值（束宽 64 / 400 ms 预算 / 48 手型/事件），没有为
 * 客户端另调一套——同一份曲子在不同入口必须解得一样。
 *
 * `solve` 是 CPU 密集的（整页百毫秒级），**调用方必须在后台线程调用**（外壳用
 * `Dispatchers.Default`），不要在 UI 主线程直接跑。
 */
object ScoreDocumentBuilder {

    /** iPad Pro 13" 竖屏逻辑像素（1032×1376，排版规则 `px_per_mm` 也以此为准）。 */
    const val PAGE_WIDTH_PX: Double = 1032.0
    const val PAGE_HEIGHT_PX: Double = 1376.0

    /** 契约默认束宽（F-09）。 */
    const val BEAM_WIDTH: Int = 64
    const val TIME_BUDGET_MS: Int = 400
    const val MAX_SHAPES_PER_EVENT: Int = 48

    /** 契约：`LinearTimeline` 不带 tempo，速度只能由调用方给；没有速度标记时用 120。 */
    const val DEFAULT_TEMPO_BPM: Double = 120.0

    fun build(entry: LibraryEntry, bytes: ByteArray): ScoreDocument {
        val started = TimeSource.Monotonic.markNow()

        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)
        val fingering = solve(score, timeline)
        val layout = layout(score, timeline, fingering)

        val noteCount = score.measures.sumOf { measure ->
            measure.voices.sumOf { voice -> voice.events.size }
        }
        return ScoreDocument(
            entry = entry,
            layout = layout,
            measureCount = score.measures.size,
            timelineEventCount = timeline.events.size,
            noteCount = noteCount,
            candidateCount = fingering.candidates.size,
            elapsedMs = started.elapsedNow().inWholeMicroseconds / 1000.0,
        )
    }

    private fun solve(score: Score, timeline: com.guitarscore.contract.LinearTimeline): FingeringResult {
        val tempo = score.tempo_map
            .minWithOrNull(compareBy({ it.measure_index }, { it.tick_in_measure }))
            ?.bpm ?: DEFAULT_TEMPO_BPM
        val solver = FingeringSolverImpl(
            settings = FingeringSolverSettings(
                defaultTempoBpm = tempo,
                defaultTicksPerQuarter = score.ticks_per_quarter,
            ),
        )
        val kb = FingeringKnowledgeBase().load(score.tuning.tuning_id)
        // 参数全部取契约默认（束宽 64 / 3 候选 / 400 ms / 48 手型），与 score-lint 和黄金集
        // 打分同口径：同一首曲子从哪个入口解，结果必须一样。
        return solver.solve(
            timeline,
            kb,
            SolveOptions(
                beam_width = BEAM_WIDTH,
                max_candidates = 3,
                time_budget_ms = TIME_BUDGET_MS,
                max_shapes_per_event = MAX_SHAPES_PER_EVENT,
            ),
        )
    }

    private fun layout(
        score: Score,
        timeline: com.guitarscore.contract.LinearTimeline,
        fingering: FingeringResult,
    ): LayoutResult {
        val viewport = Viewport(
            width_px = PAGE_WIDTH_PX,
            height_px = PAGE_HEIGHT_PX,
            orientation = Orientation.PORTRAIT,
            scale = 1.0,
        )
        return ScoreLayoutEngine(LayoutRules.PAGE).build(
            score = score,
            timeline = timeline,
            fingering = fingering,
            vp = viewport,
            mode = LayoutMode.PAGE,
        )
    }
}
