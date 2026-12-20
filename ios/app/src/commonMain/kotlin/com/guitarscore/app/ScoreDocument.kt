package com.guitarscore.app

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.Viewport
import com.guitarscore.core.fingering.FingeringKnowledgeBase
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.FingeringSolverSettings
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.app.performance.PerformanceDocument
import com.guitarscore.app.metronome.MetronomeScoreStart
import com.guitarscore.app.metronome.metronomeScoreStart
import com.guitarscore.app.tuner.TunerTuning
import com.guitarscore.app.tuner.tunerTuningForScore
import com.guitarscore.app.performance.PerformanceRowTiming
import com.guitarscore.app.playback.PlaybackPlan
import com.guitarscore.app.playback.PlaybackPlanBuilder
import com.guitarscore.app.omr.sha256Hex
import com.guitarscore.app.omr.withManualFingering
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.core.fingering.FingeringEditSession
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
    /** R113：因物理不可达而未排指法的音数（OMR 兜底）；正常谱为 0。 */
    val partialFingeringNoteCount: Int = 0,
    /** 求解 + 排版的总耗时（毫秒，桌面测试与模拟器数字只作量级参考）。 */
    val elapsedMs: Double,
    /** 只算指法求解（束搜索）的耗时（毫秒）；T-0602 耗时分布埋点用，不含解析/排版。 */
    val solveElapsedMs: Double,
    /** 指法结果的算法版本（`FingeringResult.algo_version`）；T-0602 随事件记录，复现问题用。 */
    val algoVersion: String,
    /** R76：本曲定弦摘要（如 `1=E 2=B 3=G 4=D 5=A 6=E`），按 Score.tuning 实值生成。 */
    val tuningSummary: String,
    /** R94：同一份 Score.tuning 给调音器的六根空弦；从这一首打开调音器时自动跟随。 */
    val tunerTuning: TunerTuning = TunerTuning.Standard,
    /**
     * R95：这首第一处速度标记和第一个四拍子拍号，给节拍器做首次打开起点；
     * 没有标注的字段为 null，不能拿默认 120 冒充曲谱标注。
     */
    val metronomeScoreStart: MetronomeScoreStart = MetronomeScoreStart(),
    /**
     * T-0508：校准器冷启动的「秒/tick」提示，由谱面第一个速度标记（缺省 120 BPM）与
     * `ticks_per_quarter` 换算。`LinearTimeline` 契约不带 tempo，只能从装配层注入；
     * 不给也会由演奏自估，给了则第一个音的对齐门限更准。
     */
    val secondsPerTickHint: Double,
    /** 播放时间表（T-0401）：由展开后的时间轴派生，不持有 LinearTimeline 本身。 */
    val playback: PlaybackPlan,
    /**
     * R126：演奏模式（T-0402）专用排版不在普通看谱首屏路径里同步构建。
     * 这里只留工厂；首次读取 `performance` 时才计算一次（进入演奏模式 / 首帧后后台预热），
     * 普通打开不必为一张不显示的演奏模式排版等约 100ms。
     */
    private val performanceFactory: () -> PerformanceDocument,
    /**
     * 线性序号 → 谱面位置（T-0401，按下标对齐 timeline 的 linear_index）。
     *
     * 光标只读这里得到的行号/页号，横向位置一律走 `layout.eventX(linearIndex)`；
     * 映射按「事件的原始小节号落在哪一行的 measure_span」建立，与排版按记谱顺序
     * 只印一遍一致（反复的多遍指向同一个印出来的位置）。
     */
    val cursorPages: IntArray,
    val cursorSystems: IntArray,
    /**
     * R113：整本 OMR 的「原谱第 N 页 → 排版后指法谱第几页」。
     * R112 的强分页只保证每张原谱从新的一页开始；一面 20 多小节的密集原谱排上六线谱
     * 数字后仍会自然溢成多张。所以原谱页码不能再直接当排版页号用（否则第 2 页会
     * 落到排版第 2 页、看到的其实是原谱第 1 页中部）。空数组表示没有原谱分页映射。
     */
    val originalPageToLayoutPage: IntArray = IntArray(0),
) {
    /** R126：按行放大的演奏模式排版 + 每行实际演奏时间；首次读取才计算并缓存。 */
    val performance: PerformanceDocument by lazy { performanceFactory() }

    val pageCount: Int get() = layout.pages.size
    val systemCount: Int get() = layout.system_count

    fun cursorPageOf(linearIndex: Int): Int? = cursorPages.getOrNull(linearIndex)
    fun cursorSystemOf(linearIndex: Int): Int? = cursorSystems.getOrNull(linearIndex)

    /** 原谱页（0 起）对应的指法谱排版页（0 起）；没有映射时保守退回原页号。 */
    fun layoutPageForOriginalPage(originalPage: Int): Int =
        originalPageToLayoutPage.getOrNull(originalPage)?.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            ?: originalPage.coerceAtLeast(0)

    /** 排版第几页（0 起）当前对应原谱哪一页；中间自然溢出的页沿用最近的原谱页。 */
    fun originalPageForLayoutPage(layoutPage: Int): Int? {
        if (originalPageToLayoutPage.isEmpty()) return null
        return originalPageToLayoutPage.indices.lastOrNull {
            originalPageToLayoutPage[it] <= layoutPage
        }
    }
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

    fun build(
        entry: LibraryEntry,
        bytes: ByteArray,
        annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    ): ScoreDocument =
        buildEditHost(entry, bytes, annotation).document

    /**
     * 产品化 R1：曲库封面用的轻量排版（解析 → 展开 → 排版，不求解指法）。
     *
     * 指法只影响字形内容与避让，不参与断系统/分页；封面不需要指法，也绝不能因为
     * 求解器的 400ms 硬预算在模拟器上过期而让一排封面显示「无法预览」。
     */
    internal fun coverLayout(entry: LibraryEntry, bytes: ByteArray): LayoutResult {
        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)
        return layout(score, timeline, emptyFingering(timeline), annotation = DEFAULT_ANNOTATION_LEVEL)
    }

    /**
     * R136 / R179：原谱整理页面后，把随整本保存的页号（书签、续读页、滚动、半页）
     * 与指法日志跟到重新合成的同一份谱。
     *
     * 必须走真实阅读的求解结果（R179）：带左手圈号的系统会因实际指法而变高，
     * 所以空指法预演的页数会比 [buildEditHost] 少（实测《爱的罗曼史》9 对 11 页）。
     * 这里使用同一个求解器、同一份 [withManualFingering] 叠加结果、同一份已保存的
     * GSF1 重放和标注层级，只读地得到与读者实际相同的页/行边界。
     * 只读，不改变传入的谱，也不创建新的文档状态。
     */
    internal fun pageMappingLayout(
        score: Score,
        annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
        editOps: List<FingeringEditOp> = emptyList(),
    ): LayoutResult {
        val timeline = ScoreSemantics.expand(score)
        val solver = solverFor(score)
        val solved = solve(score, timeline, solver, collectCostDetails = false)
        val initial = withManualFingering(score, solved.fingering)
        val fingering = if (
            editOps.isEmpty() || timeline.events.isEmpty() || initial.candidates.isEmpty()
        ) {
            initial
        } else {
            runCatching { FingeringEditSession(timeline, initial, solver) }.getOrNull()?.let { session ->
                for (op in editOps) replayFingeringEditOp(session, op)
                session.current
            } ?: initial
        }
        return layout(score, timeline, fingering, annotation = annotation)
    }

    /**
     * 构建「文档 + 指法编辑宿主」（T-0305 集成）。
     *
     * 编辑所需的 `Score` / `LinearTimeline` / `FingeringEditSession` 只活在外壳私有的
     * [ScoreEditHost] 里；[ScoreDocument] 仍只持有派生数据（排版、播放表等），界面拿不到
     * 时间轴，也就算不出第二套坐标。
     *
     * 调用方必须在后台线程调用（解析 + 求解 + 排版是 CPU 密集的）。
     */
    internal fun buildEditHost(
        entry: LibraryEntry,
        bytes: ByteArray,
        annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
        fingeringCache: FingeringCacheHandle? = null,
    ): ScoreEditHost {
        val started = TimeSource.Monotonic.markNow()

        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)
        val solver = solverFor(score)

        // R115：带跳过音的整本 OMR 在第二次打开时直接复现展示快照；仍需当前输入
        // SHA-256、时间轴 revision 与引擎版本全部对得上，否则丢弃重算。R138 起这类
        // 结果仍可用 FingeringEditSession(isPartial=true) 编辑其余已有指法的音。
        // 不带 handle 的测试/导出路径保持完全原来的求解行为，不被缓存悄悄改变。
        val inputSha = if (fingeringCache != null) sha256Hex(bytes) else null
        val cached = if (inputSha != null && fingeringCache != null) {
            runCatching {
                decodeFingeringDisplayCache(
                    bytes = fingeringCache.read(),
                    inputSha256 = inputSha,
                    timelineRevision = timeline.score_revision,
                    engineVersionPrefix = FingeringSolverImpl.ENGINE_VERSION,
                )?.takeIf { it.skippedLinearIndices.isNotEmpty() }
            }.getOrNull()
        } else {
            null
        }
        val solveStarted = TimeSource.Monotonic.markNow()
        val solved: FingeringFallbackResult
        val solveElapsedMs: Double
        if (cached != null) {
            solved = FingeringFallbackResult(
                fingering = cached.fingering,
                skippedLinearIndices = cached.skippedLinearIndices,
                attempts = 0,
            )
            solveElapsedMs = 0.0
        } else {
            // 应用只读展示不读逐音代价明细；首次冷算不再为每个候选重建解释字符串。
            // 没有展示缓存句柄的编辑/导出/测试路径仍走默认的完整明细。
            solved = solve(score, timeline, solver, collectCostDetails = fingeringCache == null)
            solveElapsedMs = solveStarted.elapsedNow().inWholeMicroseconds / 1000.0
            if (fingeringCache != null && inputSha != null &&
                solved.fingering.candidates.isNotEmpty() && solved.skippedLinearIndices.isNotEmpty()
            ) {
                // 写缓存失败不影响打开；这是纯加速，不是正确性依赖。
                runCatching {
                    fingeringCache.write(
                        encodeFingeringDisplayCache(inputSha, solved.fingering, solved.skippedLinearIndices),
                    )
                }
            }
        }
        // R132：已保存到 MusicXML 的校对指法是用户确认过的按法，自动求解不得覆盖。
        // 校对页与曲库读谱共用同一条叠加规则；缓存仍存纯求解结果，按输入 SHA 复核。
        val fingering = withManualFingering(score, solved.fingering)
        val layout = layout(score, timeline, fingering, annotation = annotation)
        // R126：演奏模式排版/行时间延迟到首次读取 performance；普通看谱首屏不再等待空转。
        val playback = PlaybackPlanBuilder.build(score, timeline)
        val (cursorPages, cursorSystems) = cursorLocations(layout, timeline)

        val noteCount = score.measures.sumOf { measure ->
            measure.voices.sumOf { voice -> voice.events.size }
        }
        val document = ScoreDocument(
            entry = entry,
            layout = layout,
            measureCount = score.measures.size,
            timelineEventCount = timeline.events.size,
            noteCount = noteCount,
            candidateCount = fingering.candidates.size,
            partialFingeringNoteCount = solved.skippedLinearIndices.size,
            elapsedMs = started.elapsedNow().inWholeMicroseconds / 1000.0,
            solveElapsedMs = solveElapsedMs,
            algoVersion = fingering.algo_version,
            tuningSummary = tuningSummary(score.tuning),
            tunerTuning = tunerTuningForScore(score.tuning),
            metronomeScoreStart = metronomeScoreStart(score),
            secondsPerTickHint = secondsPerTickHint(score),
            playback = playback,
            performanceFactory = { performanceDocument(score, timeline, fingering, annotation) },
            cursorPages = cursorPages,
            cursorSystems = cursorSystems,
            originalPageToLayoutPage = originalPageToLayoutPage(score, layout),
        )
        // 没有可编辑音（空时间轴或无解）时不给会话：界面显示「不可用」而不是崩。
        // R138 / A-B01：整本 OMR 有少量跳过的音时也开给剩余音用的编辑会话；它由
        // FingeringEditSession.isPartial 标记为「只钉住被改音、不局部重算邻音」，
        // 没有 assignment 的音仍不进可编辑行，不伪造它们的弦品。
        val editSession = if (timeline.events.isNotEmpty() && fingering.candidates.isNotEmpty()) {
            runCatching { FingeringEditSession(timeline, fingering, solver) }.getOrNull()
        } else {
            null
        }
        return ScoreEditHost(
            entry = entry,
            score = score,
            timeline = timeline,
            editSession = editSession,
            initialDocument = document,
            initialFingering = fingering,
            initialAnnotation = annotation,
            solver = solver,
        )
    }

    /**
     * R116：整本 OMR 识别完成、尚未展示成曲库卡之前，先把 R115 的只读展示快照算好。
     *
     * 复用 [buildEditHost] 的同一条求解/校验/写缓存路径，不另写一套「预热求解」；带跳过音
     * 的书会写出快照，第一次点卡也能直接命中。没有跳过音的谱不写缓存，这次计算只是白做，
     * 但它本来就可在预算内编辑，打开不依赖这条快路径。必须是后台线程调用；失败由调用方吞掉。
     */
    internal fun warmFingeringDisplayCache(
        entry: LibraryEntry,
        bytes: ByteArray,
        fingeringCache: FingeringCacheHandle,
    ): ScoreDocument = buildEditHost(entry, bytes, fingeringCache = fingeringCache).document

    /**
     * 用新的 [FingeringResult] 重建整页排版、演奏模式排版与「线性序号 → 页/行」映射。
     *
     * 只替换派生的排版数据：`playback`（由时间轴派生，与指法无关）原样复用，播放器与
     * 音频不会因为一次指法编辑被重建；返回新 [ScoreDocument]，不留旧排版引用（T-0305 集成）。
     */
    internal fun rebuildDocument(
        base: ScoreDocument,
        score: Score,
        timeline: LinearTimeline,
        fingering: FingeringResult,
        annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    ): ScoreDocument {
        val pageLayout = layout(score, timeline, fingering, annotation = annotation)
        val (cursorPages, cursorSystems) = cursorLocations(pageLayout, timeline)
        return base.copy(
            layout = pageLayout,
            candidateCount = fingering.candidates.size,
            performanceFactory = { performanceDocument(score, timeline, fingering, annotation) },
            metronomeScoreStart = metronomeScoreStart(score),
            cursorPages = cursorPages,
            cursorSystems = cursorSystems,
            originalPageToLayoutPage = originalPageToLayoutPage(score, pageLayout),
        )
    }

    private fun performanceDocument(
        score: Score,
        timeline: LinearTimeline,
        fingering: FingeringResult,
        annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    ): PerformanceDocument {
        val performanceLayout = layout(
            score = score,
            timeline = timeline,
            fingering = fingering,
            rules = LayoutRules.PERFORMANCE,
            mode = LayoutMode.PERFORMANCE,
            annotation = annotation,
        )
        return PerformanceDocument(
            layout = performanceLayout,
            rowTimings = PerformanceRowTiming.rows(score, timeline, performanceLayout),
        )
    }

    /**
     * 建「线性序号 → 页/行」表：线性事件带着它来自原谱的哪个小节，排版行带着它印了
     * 哪些小节；两者一配就得到位置。反复产生的多遍事件会指向同一个印出来的行。
     * 找不到时回落到第 0 页第 0 行（光标永不抛异常）。
     */
    private fun cursorLocations(
        layout: LayoutResult,
        timeline: LinearTimeline,
    ): Pair<IntArray, IntArray> {
        data class SystemRef(val systemIndex: Int, val pageIndex: Int, val from: Int, val to: Int)

        val systems = ArrayList<SystemRef>()
        var flat = 0
        for (page in layout.pages) {
            for (system in page.systems) {
                systems.add(
                    SystemRef(
                        systemIndex = flat,
                        pageIndex = page.page_index,
                        from = system.measure_span.from,
                        to = system.measure_span.to,
                    ),
                )
                flat += 1
            }
        }

        val pages = IntArray(timeline.events.size)
        val rows = IntArray(timeline.events.size)
        for (event in timeline.events) {
            if (event.linear_index !in pages.indices) continue
            val measure = event.score_measure_index
            val hit = systems.firstOrNull { measure >= it.from && measure <= it.to }
            pages[event.linear_index] = hit?.pageIndex ?: 0
            rows[event.linear_index] = hit?.systemIndex ?: 0
        }
        return pages to rows
    }

    /**
     * T-0508：把曲谱速度换算成校准器的「秒/tick」。取第一个速度标记（与 [solverFor]
     * 同口径），没有速度标记时退回 120 BPM；`ticks_per_quarter` 非法时返回 0（装配层会
     * 把非正值当作「不给提示」）。
     */
    private fun secondsPerTickHint(score: Score): Double {
        val bpm = score.tempo_map
            .minWithOrNull(compareBy({ it.measure_index }, { it.tick_in_measure }))
            ?.bpm ?: DEFAULT_TEMPO_BPM
        if (bpm <= 0.0 || score.ticks_per_quarter <= 0) return 0.0
        return 60.0 / bpm / score.ticks_per_quarter
    }

    /**
     * 求解器配置：速度/拍单位取自曲谱（与 score-lint 同口径）。
     * 初始求解与 [FingeringEditSession] 的局部重算共用同一个实例，避免两套参数。
     */
    private fun solverFor(score: Score): FingeringSolverImpl {
        val tempo = score.tempo_map
            .minWithOrNull(compareBy({ it.measure_index }, { it.tick_in_measure }))
            ?.bpm ?: DEFAULT_TEMPO_BPM
        return FingeringSolverImpl(
            settings = FingeringSolverSettings(
                defaultTempoBpm = tempo,
                defaultTicksPerQuarter = score.ticks_per_quarter,
            ),
        )
    }

    private fun solve(
        score: Score,
        timeline: LinearTimeline,
        solver: FingeringSolverImpl,
        collectCostDetails: Boolean = true,
    ): FingeringFallbackResult {
        val kb = FingeringKnowledgeBase().load(score.tuning.tuning_id)
        // 参数取契约默认（束宽 64 / 3 候选 / 48 手型），与 score-lint 和黄金集打分同口径：
        // 同一首曲子从哪个入口解，结果必须一样。
        // 预算例外：契约的 400 ms 是「单页硬预算」，曲库里的长曲一首排好几页，整曲一次
        // 求解仍只给 400 ms 时 32 小节以上的曲子会以 BudgetExceededException 整体打不开
        // （实测 2×16 小节就抛）。这里按不含指法的排版先数出页数，每页给 400 ms；
        // 仍是整曲一次求解，不切断跨页的把位连续性（分页独立求解会改变整曲结果）。
        // R113：OMR 的个别不可达和弦不能让整本六线谱空白；只降级这些明确无解的音。
        return solveFingeringWithOutlierFallback(
            timeline = timeline,
            kb = kb,
            solver = solver,
            options = SolveOptions(
                beam_width = BEAM_WIDTH,
                max_candidates = 3,
                time_budget_ms = solveBudgetMs(score, timeline),
                max_shapes_per_event = MAX_SHAPES_PER_EVENT,
            ),
            collectCostDetails = collectCostDetails,
        )
    }

    /**
     * 整曲求解预算：页数 × 单页 400 ms。
     *
     * 页数取自「不含指法」的排版；指法只影响字形内容与避让，不参与断系统，正常与最终
     * 排版的页数一致。排版本身失败时退回单页预算（与改动前行为相同）。
     */
    private fun solveBudgetMs(score: Score, timeline: LinearTimeline): Int {
        val pageCount = runCatching {
            layout(score, timeline, emptyFingering(timeline)).pages.size
        }.getOrDefault(1).coerceAtLeast(1)
        return TIME_BUDGET_MS * pageCount
    }

    /** 只给排版占位的空指法结果（页数预演用，不进最终文档）。 */
    private fun emptyFingering(timeline: LinearTimeline): FingeringResult = FingeringResult(
        version = MODEL_VERSION,
        timeline_revision = timeline.score_revision,
        algo_version = "",
        locked_note_ids = emptySet(),
        candidate_count = 0,
        selected_candidate_rank = 0,
        candidates = emptyList(),
        unsolvable = emptyList(),
    )

    private fun layout(
        score: Score,
        timeline: LinearTimeline,
        fingering: FingeringResult,
        // 产品化 R6：整页阅读使用「每行最多 4 小节 + 行间均衡」的规则集。
        rules: LayoutRules = LayoutRules.READING,
        mode: LayoutMode = LayoutMode.PAGE,
        annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    ): LayoutResult {
        val viewport = Viewport(
            width_px = PAGE_WIDTH_PX,
            height_px = PAGE_HEIGHT_PX,
            orientation = Orientation.PORTRAIT,
            scale = 1.0,
        )
        return ScoreLayoutEngine(
            rules = rules,
            annotation = annotation,
            pageBreakBeforeMeasures = pageBreakBeforeMeasures(score),
        ).build(
            score = score,
            timeline = timeline,
            fingering = fingering,
            vp = viewport,
            mode = mode,
            // R113：契约默认 200ms 是为缩放重排定的；《八首小品合集》335 小节实测
            // 一次整曲排版 >400ms，默认预算会让 solveBudgetMs 的预演误判成 1 页、
            // 只给 400ms 指法预算并直接失败。这里只把整曲构建的上限按小节数放宽，
            // 正常小曲仍不增加任何等待（预算不是 sleep）。
            opts = LayoutOptions(time_budget_ms = largeScoreLayoutBudgetMs(score.measures.size)),
        )
    }
}


// ── 整本识别：原谱页边界 ──────────────────────────────────────────────────

private val PAGE_BREAK_PATH = Regex("""/measure\[(\d+)]$""")
private val PAGE_BREAK_YES = Regex("""new-page\s*=\s*["']yes["']""")

/**
 * 从 MusicXML 的 `<print new-page="yes"/>` 取出「这些小节必须从新一页开始」。
 * 契约不把纯排版指令放进 Score（原文在 unparsed_nodes）；排版引擎需要把它们当作
 * 分页约束，所以在这里读回来。普通导入谱没有这种节点时返回空集，分页行为不变。
 */
internal fun pageBreakBeforeMeasures(score: Score): Set<Int> =
    score.unparsed_nodes.mapNotNull { node ->
        if (!PAGE_BREAK_YES.containsMatchIn(node.raw_fragment)) return@mapNotNull null
        PAGE_BREAK_PATH.find(node.parent_path)?.groupValues?.get(1)?.toIntOrNull()?.minus(1)
    }.toSet()

/**
 * 一本原谱被逐页识别后写下的分页标记，用来看「第 N 个原谱页」在新整本谱的第几页。
 * 返回每一页的起始小节下标（升序）；首项总是 0。空谱返回空表。
 */
internal fun bookPageStartMeasures(score: Score): List<Int> =
    if (score.measures.isEmpty()) emptyList()
    else (listOf(0) + pageBreakBeforeMeasures(score).filter { it in 1 until score.measures.size }.sorted())


/**
 * R113：用合并谱里每个原谱页首的小节下标，在真实排版结果中找回该原谱页的起始页。
 * 原谱页内容可能自然溢出；起点所在页永远可以找到，中间新增的排版页不会让跳转错位。
 */
internal fun originalPageToLayoutPage(score: Score, layout: LayoutResult): IntArray {
    val starts = bookPageStartMeasures(score)
    if (starts.size <= 1) return IntArray(0)
    return IntArray(starts.size) { originalIndex ->
        val startMeasure = starts[originalIndex]
        layout.pages.indexOfFirst { page ->
            page.systems.any { system ->
                system.measure_span.from <= startMeasure && startMeasure <= system.measure_span.to
            }
        }.takeIf { it >= 0 } ?: originalIndex
    }
}


/** R113：整曲首次排版的硬上限；与耗时无关，只防止长谱被 200ms 的交互预算误杀。 */
internal fun largeScoreLayoutBudgetMs(measureCount: Int): Int =
    maxOf(200, measureCount.coerceAtLeast(0) * 100)
