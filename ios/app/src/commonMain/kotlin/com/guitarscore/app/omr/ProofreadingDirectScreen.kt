package com.guitarscore.app.omr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.ACCENT
import com.guitarscore.app.AMBER_DOT
import com.guitarscore.app.AMBER_TEXT
import com.guitarscore.app.AppColors
import com.guitarscore.app.CARD
import com.guitarscore.app.DANGER_SOFT_BG
import com.guitarscore.app.DARK_PAPER_RASTER_FILTER
import com.guitarscore.app.DISABLED_BG
import com.guitarscore.app.DISABLED_FG
import com.guitarscore.app.ERROR
import com.guitarscore.app.HINT_COLOR
import com.guitarscore.app.INK
import com.guitarscore.app.MUTED
import com.guitarscore.app.ON_ACCENT
import com.guitarscore.app.PlatformBackHandler
import com.guitarscore.app.SOFT_BG
import com.guitarscore.app.SOFT_FG
import com.guitarscore.app.SUCCESS
import com.guitarscore.app.scorePaperFor
import com.guitarscore.app.scoreRulesFor
import com.guitarscore.app.FingeringFallbackResult
import com.guitarscore.app.largeScoreLayoutBudgetMs
import com.guitarscore.app.solveFingeringWithOutlierFallback
import com.guitarscore.app.playback.PlaybackAudio
import com.guitarscore.app.playback.PlaybackAudioSynth
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.PlaybackState
import com.guitarscore.app.playback.createPlaybackAudio
import com.guitarscore.contract.BoundingBox
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.PageLayout
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Score
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.Transform
import com.guitarscore.contract.Viewport
import com.guitarscore.core.fingering.FingeringKnowledgeBase
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.FingeringSolverSettings
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.core.musicxml.HarmonyText
import com.guitarscore.core.omr.homr.HomrAutoRepairKind
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.ui.render.ComposeRenderTarget
import com.guitarscore.ui.render.ScoreRenderer
import com.guitarscore.ui.render.rememberMusicFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.round

// ─────────────────────────────────────────────────────────────────────────────
// 校对页直接操作重做（T-0507 第 48 批）
//
// 主视图是识别出的五线谱 + 六线谱；错处只标红（不再有音符清单 / 候选表 / 置信度）。
// 所有修改都在谱面上完成：上下拖改音高、左右拖改拍位、点音符上方的时值弹时值、
// 点音符弹时值/和弦/指法入口、六线谱上仍可直点例外标记、点谱首调号/拍号弹候选。改完自动重算校验，
// 红标随 issue 消失；侧栏只剩一行「错 N 处 · 上一处 / 下一处」；左侧原谱可收起，
// 点谱面音符时原图自动定位到对应区域。
//
// 渲染与排版走产品同一条链路：ScoreSemantics.expand → 指法求解 → ScoreLayoutEngine
// (AnnotationLevel.PERFORMANCE) → ScoreRenderer：正常校对不铺满圈号与 pima，
// 需要改指法时点音符 →「指法」。每个编辑改乐谱 revision，LaunchedEffect 在
// Dispatchers.Default 重建排版；旧排版在重建期间继续显示（红标即时跟随校验）。
// ─────────────────────────────────────────────────────────────────────────────

private const val DIRECT_PAGE_WIDTH = 1032.0
private const val DIRECT_PAGE_HEIGHT = 1376.0

// ── B-1 校对页缩放 / B-2 红标人话解释（纯函数，供手势和测试共用）──────────────

internal enum class DirectZoomMode { FIT_WIDTH, WHOLE_PAGE, ACTUAL, CUSTOM }

internal const val DIRECT_MIN_VIEW_SCALE = 0.25f
internal const val DIRECT_MAX_VIEW_SCALE = 4f

internal fun directFitWidthScale(viewportWidthPx: Float, pageWidth: Double): Float =
    if (viewportWidthPx > 0f && pageWidth > 0.0) viewportWidthPx / pageWidth.toFloat() else 1f

internal fun directWholePageScale(
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    pageWidth: Double,
    pageHeight: Double,
): Float = if (
    viewportWidthPx > 0f && viewportHeightPx > 0f && pageWidth > 0.0 && pageHeight > 0.0
) {
    min(viewportWidthPx / pageWidth.toFloat(), viewportHeightPx / pageHeight.toFloat())
} else {
    1f
}

internal fun directClampViewScale(scale: Float): Float =
    scale.coerceIn(DIRECT_MIN_VIEW_SCALE, DIRECT_MAX_VIEW_SCALE)

internal fun directViewScaleLabel(scale: Float): String =
    "${(directClampViewScale(scale) * 100f).roundToInt()}%"

internal fun directBeatText(value: Double): String {
    val rounded = round(value * 100.0) / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString().trimEnd('0').trimEnd('.')
}

/** 一个音在谱面上的位置，写给人看：`第 5 小节 · 第 2 拍 · E4`（不出现 note_id）。 */
internal fun directEventPlace(score: Score, event: Event): String {
    val measureNo = score.measures.getOrNull(event.measure_index)
        ?.number?.takeIf { it.isNotBlank() } ?: (event.measure_index + 1).toString()
    val beatTicks = beatTicksFor(score, event.measure_index)
    val beat = if (beatTicks > 0) event.onset_tick / beatTicks + 1 else 1
    val noteLabel = if (event.is_rest) "休止" else event.pitch_name ?: "未知音高"
    return "第 $measureNo 小节 · 第 $beat 拍 · $noteLabel"
}

/** 一条延音连接的两端都用位置描述，替代过去直接显示的 `fromNoteId → toNoteId`。 */
internal fun directTieLinkText(score: Score, link: TieLink): String? {
    val events = scoreEventsById(score)
    val from = events[link.fromNoteId] ?: return null
    val to = events[link.toNoteId] ?: return null
    return "${directEventPlace(score, from)} → ${directEventPlace(score, to)}"
}

/** 小节时值对话框的一句话：用拍数说，不把 tick、TPQ 这类排版单位摆给用户。 */
internal fun directMeasureDurationText(
    score: Score,
    measureIndex: Int,
    actualTicks: Long,
    nominalTicks: Long,
): String {
    val beatTicks = beatTicksFor(score, measureIndex).coerceAtLeast(1L)
    val signature = ProofreadingEdits.effectiveTimeSignature(score, measureIndex)
    val signatureText = signature?.let { "${it.beats}/${it.beat_type} 拍号" } ?: "拍号"
    val actual = directBeatText(actualTicks.toDouble() / beatTicks)
    val nominal = directBeatText(nominalTicks.toDouble() / beatTicks)
    return "这一小节有 $actual 拍，${signatureText}要求 $nominal 拍。"
}

/** 识别后自动修正的条目：不把内部声部号、division 写进展开列表。 */
internal fun directAutoRepairDetail(kind: HomrAutoRepairKind, noteCount: Int): String = when (kind) {
    HomrAutoRepairKind.GHOST_VOICE -> "移除了 $noteCount 个重复识别的音（它们和三连音声部重叠）"
    HomrAutoRepairKind.TRIPLET_REARRANGE -> "把 $noteCount 个音按三连音重新排好了"
}

/** 核心层校验原因里的人话替换；不改校验逻辑，只去掉界面不该出现的内部词。 */
internal fun directReadableReason(reason: String): String = reason
    .replace("小节下标越界", "找不到这一小节")
    .replace("同一 part、同一声部、同一谱表", "同一声部、同一谱表")
    .replace("找不到起点或终点所在声部", "找不到这个音所在的声部")
    .replace("找不到起点或终点的顺序", "找不到这个音在谱面里的顺序")
    .replace("延音线状态不完整", "延音线连接不完整")
    .replace("找不到这条连音线", "这条连音线已经不在谱面上了")
    .replace("缺少音高", "这个音没有音高")

internal data class DirectIssueExplanation(
    val location: String,
    val detail: String,
    val fix: String,
    val extraCount: Int,
)

/**
 * B-2：把一条校验错误翻成“哪小节哪拍、实际/要求、怎么改”。红标位置和说明由同一组
 * `Issue` 生成，避免界面文案与实际校验口径分叉。
 */
internal fun explainDirectIssues(issues: List<Issue>, score: Score): DirectIssueExplanation? {
    val issue = issues.firstOrNull() ?: return null
    val events = scoreEventsById(score)
    val event = issue.note_id?.let { events[it] }
    val measureIndex = event?.measure_index
        ?: issue.measure_index?.takeIf { it in score.measures.indices }
    val measureNumber = measureIndex?.let { index ->
        score.measures.getOrNull(index)?.number?.takeIf { it.isNotBlank() } ?: (index + 1).toString()
    }
    val base = measureNumber?.let { "第 $it 小节" } ?: "当前乐谱"
    val location = if (event != null && measureIndex != null) {
        val beatTicks = beatTicksFor(score, measureIndex)
        val beat = if (beatTicks > 0) event.onset_tick / beatTicks + 1 else 1
        "$base · 第 $beat 拍"
    } else {
        "$base · 整小节"
    }
    val extraCount = (issues.size - 1).coerceAtLeast(0)
    return when (issue.code) {
        IssueCodes.MEASURE_DURATION_MISMATCH -> {
            val index = measureIndex ?: return DirectIssueExplanation(
                location, issue.message, "点小节首红线改拍号或补休止。", extraCount,
            )
            val measure = score.measures.getOrNull(index) ?: return DirectIssueExplanation(
                location, issue.message, "点小节首红线改拍号或补休止。", extraCount,
            )
            val signature = ProofreadingEdits.effectiveTimeSignature(score, index)
            val tpq = score.ticks_per_quarter.coerceAtLeast(1)
            val beatTicks = beatTicksFor(score, index)
            val expectedTicks = signature?.let {
                tpq.toLong() * 4L / it.beat_type.toLong() * it.beats.toLong()
            } ?: measure.duration_ticks
            val actualBeats = measure.duration_ticks.toDouble() / beatTicks
            val expectedBeats = expectedTicks.toDouble() / beatTicks
            val difference = actualBeats - expectedBeats
            val signatureText = signature?.let { "${it.beats}/${it.beat_type}" } ?: "拍号"
            val detail = if (difference > 0.0) {
                "实际 ${directBeatText(actualBeats)} 拍，$signatureText 要求 " +
                    "${directBeatText(expectedBeats)} 拍，多了 ${directBeatText(difference)} 拍。"
            } else {
                "实际 ${directBeatText(actualBeats)} 拍，$signatureText 要求 " +
                    "${directBeatText(expectedBeats)} 拍，少了 ${directBeatText(-difference)} 拍。"
            }
            val fix = if (difference > 0.0) {
                "多拍：点小节首红线改拍号，或删音 / 缩小时值。"
            } else {
                "少拍：点小节首红线补休止，或改拍号。"
            }
            DirectIssueExplanation(location, detail, fix, extraCount)
        }
        IssueCodes.MEASURE_CONTENT_OVERFLOW -> DirectIssueExplanation(
            location,
            "内容超出了本小节长度（${issue.message}）。",
            "删音、缩小时值，或点小节首红线改拍号。",
            extraCount,
        )
        IssueCodes.TIE_PITCH_MISMATCH -> DirectIssueExplanation(
            location,
            "延音线两端音高不同；延音线只用于同一个音的延长。",
            "把链内音上下拖成同音高，或删掉这条延音线。",
            extraCount,
        )
        "STRING_FRET_CONFLICT" -> DirectIssueExplanation(
            location,
            "同一时刻两个音落在同一根弦的同一品格，吉他无法同时弹出。",
            "点六线谱数字改弦 / 品，或清除其中一个音的指法。",
            extraCount,
        )
        IssueCodes.STRING_FRET_PITCH_MISMATCH -> DirectIssueExplanation(
            location,
            issue.message,
            "把六线谱数字拖到与五线谱同音的位置（左右拖改品、上下拖换弦），" +
                "或上下拖五线谱音符改音高；也可以确认保留后照现在的谱面保存。",
            extraCount,
        )
        else -> DirectIssueExplanation(
            location,
            issue.message,
            "点对应音符修改；改完红标会自动消失。",
            extraCount,
        )
    }
}

// ── 排版/字形模型 ─────────────────────────────────────────────────────────────

internal data class DirectGlyph(
    val noteId: String?,
    val kind: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val text: String?,
    val measureIndex: Int?,
    val isRest: Boolean,
    val isGrace: Boolean,
)

internal data class DirectMeasureRange(
    val measureIndex: Int,
    val left: Double,
    val right: Double,
    val contentLeft: Double,
    val systemTop: Double,
    val systemBottom: Double,
)

internal data class DirectSignature(
    val kind: String,
    val measureIndex: Int,
    val glyph: DirectGlyph,
)

internal class DirectRender(
    val scoreRevision: Long,
    val layout: LayoutResult,
    val timeline: LinearTimeline,
    val page: PageLayout?,
    val glyphs: List<DirectGlyph>,
    val notes: Map<String, List<DirectGlyph>>,
    val signatures: List<DirectSignature>,
    val measures: Map<Int, DirectMeasureRange>,
    /** 实际用于排版/显示的指法结果（人工弦/品/手指已合入）。 */
    val fingering: FingeringResult,
    /** 求解器原始结果（不含人工指法显示合并），供下一次局部重解复用。 */
    val solverFingering: FingeringResult,
    /** 这份排版对应的乐谱，用于比较下一次改动是音高、指法还是结构。 */
    val score: Score,
    /** R113：solver 明确不可达、暂未排六线谱数字的音数；0 表示完整指法。 */
    val partialFingeringNoteCount: Int = 0,
)

internal fun buildDirectRender(score: Score, previous: DirectRender? = null): DirectRender {
    val timeline = ScoreSemantics.expand(score)
    val viewport = Viewport(DIRECT_PAGE_WIDTH, DIRECT_PAGE_HEIGHT, Orientation.PORTRAIT, 1.0)
    // 校对与整页阅读用同一套密度：一行最多 4 小节、行间均衡、收尾留白。
    // 否则 16 小节的校对谱只有两行、页下方大半是空白（见 docs/redesign/R7.md）。
    val engine = ScoreLayoutEngine(LayoutRules.READING, AnnotationLevel.PERFORMANCE)
    val empty = FingeringResult(
        version = MODEL_VERSION,
        timeline_revision = timeline.score_revision,
        algo_version = "",
        locked_note_ids = emptySet(),
        candidate_count = 0,
        selected_candidate_rank = 0,
        candidates = emptyList(),
        unsolvable = emptyList(),
    )
    // 先排版拿页数（与曲库同一个求解预算口径：每页 400 ms），再求解指法并重排。
    val preview = engine.build(
        score, timeline, empty, viewport, LayoutMode.PAGE,
        opts = LayoutOptions(time_budget_ms = largeScoreLayoutBudgetMs(score.measures.size)),
    )
    var solverResult: FingeringResult? = null
    var displayResult: FingeringResult = empty
    var skippedFingeringCount = previous?.partialFingeringNoteCount ?: 0
    if (previous != null) {
        when (val kind = classifyDirectEdit(previous.score, score)) {
            DirectEditKind.FingerOnly -> {
                // 只改指法：不重解，复用原求解结果，只重新合入人工字段。
                val reused = previous.solverFingering
                if (reused.candidates.isNotEmpty()) {
                    val rebased = reused.copy(timeline_revision = timeline.score_revision)
                    solverResult = rebased
                    displayResult = withManualFingering(score, rebased)
                }
            }

            is DirectEditKind.PitchOnly -> {
                // 拖音高：只重解本簇+相邻簇；锁定的其他音连同窗口外事件保持原指法。
                val local = runCatching {
                    reSolvePitchClusters(score, timeline, previous.fingering, kind.noteIds)
                }.getOrNull()
                if (local != null) {
                    solverResult = local
                    displayResult = withManualFingering(score, local)
                }
            }

            DirectEditKind.Structural -> Unit
        }
    }
    if (solverResult == null) {
        val solved = runCatching {
            solveDirectFingering(score, timeline, preview.pages.size.coerceAtLeast(1))
        }.getOrNull()
        if (solved != null) {
            solverResult = solved.fingering
            displayResult = withManualFingering(score, solved.fingering)
            skippedFingeringCount = solved.skippedLinearIndices.size
        }
    }
    val fingering = displayResult
    val layout = if (solverResult == null) {
        preview
    } else {
        engine.build(
            score, timeline, fingering, viewport, LayoutMode.PAGE,
            opts = LayoutOptions(time_budget_ms = largeScoreLayoutBudgetMs(score.measures.size)),
        )
    }
    val page = layout.pages.firstOrNull()
    val glyphs = ArrayList<DirectGlyph>()
    val signatures = ArrayList<DirectSignature>()
    val measures = LinkedHashMap<Int, DirectMeasureRange>()
    val noteGlyphs = LinkedHashMap<String, MutableList<DirectGlyph>>()
    val markable = setOf("notehead", "rest", "fret_number", "left_finger", "right_finger")
    if (page != null) {
        for (system in page.systems) {
            val bars = system.glyphs.filter { it.kind == "barline" }.map { it.x }.sorted()
            val from = system.measure_span.from
            val to = system.measure_span.to
            val count = (to - from + 1).coerceAtLeast(1)
            val eventGlyphs = system.glyphs.filter { g ->
                g.kind in markable && g.event_linear_index != null
            }
            if (bars.size == count) {
                for (j in 0 until count) {
                    val measure = from + j
                    val left = if (j == 0) 0.0 else bars[j - 1]
                    val right = bars[j]
                    val inMeasure = eventGlyphs.filter { g ->
                        val e = g.event_linear_index?.let { timeline.events.getOrNull(it) }
                        e != null && e.score_measure_index == measure
                    }
                    val contentLeft = inMeasure.minOfOrNull { it.x } ?: left
                    measures[measure] = DirectMeasureRange(
                        measureIndex = measure,
                        left = left,
                        right = right,
                        contentLeft = contentLeft,
                        systemTop = system.y_top,
                        systemBottom = system.y_bottom,
                    )
                }
            } else {
                // 结构异常时退化为等分，仍可点、可拖；仅影响吸附的手感。
                val leftX = system.glyphs.minOfOrNull { it.x } ?: 0.0
                val rightX = system.glyphs.maxOfOrNull { it.x + it.width } ?: 0.0
                val step = (rightX - leftX) / count
                for (j in 0 until count) {
                    val measure = from + j
                    val inMeasure = eventGlyphs.filter { g ->
                        val e = g.event_linear_index?.let { timeline.events.getOrNull(it) }
                        e != null && e.score_measure_index == measure
                    }
                    val contentLeft = inMeasure.minOfOrNull { it.x } ?: (leftX + step * j)
                    measures[measure] = DirectMeasureRange(
                        measureIndex = measure,
                        left = leftX + step * j,
                        right = leftX + step * (j + 1),
                        contentLeft = contentLeft,
                        systemTop = system.y_top,
                        systemBottom = system.y_bottom,
                    )
                }
            }
            for (g in system.glyphs) {
                val event = g.event_linear_index?.let { timeline.events.getOrNull(it) }
                val noteId = event?.note_id
                val dg = DirectGlyph(
                    noteId = noteId,
                    kind = g.kind,
                    x = g.x,
                    y = g.y,
                    width = g.width,
                    height = g.height,
                    text = g.text,
                    measureIndex = event?.score_measure_index,
                    isRest = event?.is_rest ?: false,
                    isGrace = event?.source_event?.is_grace ?: false,
                )
                if (g.kind == "key_signature" || g.kind == "time_signature") {
                    val boundary = bars.count { it < g.x - 0.01 }
                    val measure = (from + boundary).coerceIn(from, to)
                    signatures.add(DirectSignature(kind = g.kind, measureIndex = measure, glyph = dg))
                }
                if (noteId != null && g.kind in markable) {
                    glyphs.add(dg)
                    noteGlyphs.getOrPut(noteId) { mutableListOf() }.add(dg)
                }
            }
        }
    }
    return DirectRender(
        scoreRevision = score.score_revision,
        layout = layout,
        timeline = timeline,
        page = page,
        glyphs = glyphs,
        notes = noteGlyphs,
        signatures = signatures,
        measures = measures,
        fingering = fingering,
        solverFingering = solverResult ?: empty,
        score = score,
        partialFingeringNoteCount = skippedFingeringCount,
    )
}

private fun directSolver(score: Score): FingeringSolverImpl {
    val tempo = score.tempo_map
        .minWithOrNull(compareBy({ it.measure_index }, { it.tick_in_measure }))
        ?.bpm ?: 120.0
    return FingeringSolverImpl(
        settings = FingeringSolverSettings(
            defaultTempoBpm = tempo,
            defaultTicksPerQuarter = score.ticks_per_quarter,
        ),
    )
}

private fun solveDirectFingering(score: Score, timeline: LinearTimeline, pages: Int): FingeringFallbackResult {
    val solver = directSolver(score)
    val kb = FingeringKnowledgeBase().load(score.tuning.tuning_id)
    // R113：与曲库阅读共用同一兜底，OMR 少数不可达和弦不再让整页六线谱空白。
    return solveFingeringWithOutlierFallback(
        timeline = timeline,
        kb = kb,
        solver = solver,
        options = SolveOptions(
            beam_width = 64,
            max_candidates = 3,
            time_budget_ms = 2000 * pages.coerceAtLeast(1),
            max_shapes_per_event = 48,
        ),
    )
}

// ── 局部重解：只动本簇+相邻簇 ─────────────────────────────────────────────

/** 两次相邻乐谱改动属于音高、指法还是结构（决定是否局部重解）。 */
internal sealed interface DirectEditKind {
    data class PitchOnly(val noteIds: Set<String>) : DirectEditKind
    data object FingerOnly : DirectEditKind
    data object Structural : DirectEditKind
}

/**
 * 判断从 [previous] 到 [current] 改了哪类字段。
 *
 * 结构投影去掉音高/拼写/显隐式升降号与全部指法字段；只改音高（`pitch_midi`）→
 * [DirectEditKind.PitchOnly]；只改指法（弦/品/左右手）或只改拼写 → FingerOnly；
 * 其余（时值、起点、拍号、调号、小节结构……）→ Structural。
 */
internal fun classifyDirectEdit(previous: Score, current: Score): DirectEditKind {
    fun projected(score: Score): Score = score.copy(
        score_revision = 0,
        measures = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { e ->
                            e.copy(
                                pitch_midi = null,
                                pitch_name = null,
                                step = null,
                                alter = null,
                                octave = null,
                                accidental_display = null,
                                string_id = null,
                                fret = null,
                                left_finger = null,
                                right_finger = null,
                                fingering_confidence = null,
                                fingering_source = null,
                            )
                        },
                    )
                },
            )
        },
    )
    if (projected(previous) != projected(current)) return DirectEditKind.Structural
    val before = previous.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
    val after = current.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
    val changed = before.keys.filter { before.getValue(it).pitch_midi != after[it]?.pitch_midi }.toSet()
    return if (changed.isEmpty()) DirectEditKind.FingerOnly else DirectEditKind.PitchOnly(changed)
}

/**
 * 拖音高后的局部指法重解（2026-12-16 用户定稿）。
 *
 * - 目标 = 被拖音所在的事件簇（同一 onset 的整组音）以及前后各一个事件簇；
 * - 其余簇全部临时锁住 → 引擎窗口内也不会重排远处指法；
 * - 用户改过（`fingering_source == USER`）的指法只在目标簇内允许为拖音让位（显示层仍以
 *   人工字段为准）；目标簇之外的锁定指法逐字段保留；被拖音本身已在 `shiftDiatonic`
 *   里解除人工锁、清空弦/品/左手（保留右手字母）；
 * - 返回的是**未合入人工显示**的求解结果；调用方再用 [withManualFingering] 合入。
 *
 * 返回 null（无候选、目标找不到等）时调用方回退整曲求解。
 */
internal fun reSolvePitchClusters(
    score: Score,
    timeline: LinearTimeline,
    previous: FingeringResult,
    changedNoteIds: Set<String>,
): FingeringResult? {
    if (changedNoteIds.isEmpty()) return null
    val selected = previous.candidates
        .firstOrNull { it.candidate_rank == previous.selected_candidate_rank }
        ?: previous.candidates.firstOrNull()
        ?: return null
    // 和解法同口径：同一 onset 的发声事件是一簇（休止与纯延音终点不产生手型）。
    val groups = LinkedHashMap<Long, MutableList<LinearEvent>>()
    for (event in timeline.events) {
        if (event.is_rest) continue
        val tie = event.source_event.tie
        if (tie != null && tie.is_tie_stop && !tie.is_tie_start) continue
        groups.getOrPut(event.onset_tick) { mutableListOf() }.add(event)
    }
    val clusters = groups.values.toList()
    val targets = mutableSetOf<Int>()
    for (i in clusters.indices) {
        if (clusters[i].any { it.note_id in changedNoteIds }) {
            targets += i
            if (i > 0) targets += i - 1
            if (i + 1 < clusters.size) targets += i + 1
        }
    }
    if (targets.isEmpty()) return null
    val targetEvents = targets.sorted().flatMap { clusters[it] }
    val targetNoteIds = targetEvents.mapTo(HashSet()) { it.note_id }
    val targetLinear = targetEvents.map { it.linear_index }
    val allNoteIds = clusters.flatMap { it }.mapTo(HashSet()) { it.note_id }
    val outsideNoteIds = allNoteIds - targetNoteIds
    // 与当前 Score 对齐人工字段；目标簇内不写 user_modified，让它能为新音高重新求解。
    val eventsByNote = score.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
    val patchedAssignments = selected.assignments.map { a ->
        val e = eventsByNote[a.note_id]
        val userFull = e?.fingering_source == FingeringSource.USER && e.string_id != null && e.fret != null
        if (userFull && e != null) {
            a.copy(
                string_id = e.string_id ?: a.string_id,
                fret = e.fret ?: a.fret,
                left_finger = if (e.fret == 0) null else e.left_finger,
                right_finger = e.right_finger,
                user_modified = false,
            )
        } else {
            a.copy(user_modified = false)
        }
    }
    val seed = FingeringResult(
        version = previous.version,
        timeline_revision = timeline.score_revision,
        algo_version = previous.algo_version,
        locked_note_ids = outsideNoteIds,
        candidate_count = 1,
        selected_candidate_rank = 1,
        candidates = listOf(
            selected.copy(
                candidate_rank = 1,
                assignments = patchedAssignments,
            ),
        ),
        unsolvable = previous.unsolvable,
    )
    val resolved = directSolver(score).resolveLocal(timeline, seed, targetLinear)
    // 临时锁只为局部窗口服务，不能留在结果里冒充用户锁。
    return resolved.copy(locked_note_ids = previous.locked_note_ids - outsideNoteIds)
}

/**
 * 把 `Score` 里用户改过的指法合进求解结果，供六线谱显示。
 *
 * 校对页可以改弦/品/左手/右手，曲库重开时也必须沿用这份确认结果：
 * - 用户整组写入（`fingering_source == USER` 且弦/品都有值）时四个通道都照事件
 *   **原样**（包括用户清空的左手/右手），求解器不得补回；
 * - 采用原谱圈号（ORIGINAL_PRINT）或旧版保存稿丢了来源标记（null）时，非空的
 *   弦/品/左右手以事件为准；原谱本来没写的左右手仍允许求解器补全。
 *
 * R132 之前 [ScoreDocumentBuilder] 直接使用求解结果，没有经过这一步，导致校对
 * 保存后重开时弦品被自动解覆盖；现在读谱与校对共用同一份叠加规则。
 */
internal fun withManualFingering(score: Score, solved: FingeringResult): FingeringResult {
    val events = HashMap<String, Event>()
    for (measure in score.measures) for (voice in measure.voices) for (e in voice.events) {
        events[e.note_id] = e
    }
    val selected = solved.candidates
        .firstOrNull { it.candidate_rank == solved.selected_candidate_rank }
        ?: solved.candidates.firstOrNull()
        ?: return solved
    // R133：校对页整组确认的按法不只是「这次显示的覆盖」。把对应音加入
    // locked_note_ids（求解器据此冻结它所在和弦），保证在主编辑页改别处而触发
    // 局部重算时，这份确认过的按法仍不会被自动解改掉。没有置 user_modified：
    // 这是读谱的持久化前提，不是主编辑页新添的「已改 N 处」计数；否则「恢复自动
    // 指法」会被新计数误触发，却清不掉校对稿，入口会说反话。
    val manualUserNoteIds = LinkedHashSet<String>()
    val patched: List<FingeringAssignment> = selected.assignments.map { assignment ->
        val e = events[assignment.note_id] ?: return@map assignment
        val eventString = e.string_id
        val eventFret = e.fret
        if (e.fingering_source == FingeringSource.USER && eventString != null && eventFret != null) {
            manualUserNoteIds += assignment.note_id
            assignment.copy(
                string_id = eventString,
                fret = eventFret,
                left_finger = if (eventFret == 0) null else e.left_finger,
                right_finger = e.right_finger,
            )
        } else {
            val hasPlacement = eventString != null && eventFret != null
            assignment.copy(
                // 只采用成对的弦+品，避免半个新按法配上旧弦的品而发错音。
                string_id = if (hasPlacement) eventString ?: assignment.string_id else assignment.string_id,
                fret = if (hasPlacement) eventFret ?: assignment.fret else assignment.fret,
                left_finger = e.left_finger ?: assignment.left_finger,
                right_finger = e.right_finger ?: assignment.right_finger,
            )
        }
    }
    val newSelected: FingeringSolution = selected.copy(assignments = patched)
    return solved.copy(
        candidates = solved.candidates.map {
            if (it.candidate_rank == selected.candidate_rank) newSelected else it
        },
        locked_note_ids = solved.locked_note_ids + manualUserNoteIds,
    )
}

/** 取当前默认候选的逐音 assignment（反复音按 H-32 各遍一致，取任一即可）。 */
internal fun directAssignmentsByNote(result: FingeringResult): Map<String, FingeringAssignment> =
    (result.candidates.firstOrNull { it.candidate_rank == result.selected_candidate_rank }
        ?: result.candidates.firstOrNull())
        ?.assignments
        ?.associateBy { it.note_id }
        .orEmpty()

// ── 错处与交互模型 ───────────────────────────────────────────────────────────

private class ErrorSpot(
    val key: String,
    val noteIds: Set<String>,
    val measures: Set<Int>,
    val anchorNoteId: String?,
    val orderMeasure: Int,
    val orderOnset: Long,
    val issues: List<Issue>,
)

private fun buildErrorSpots(issues: List<Issue>, score: Score): List<ErrorSpot> {
    val events = HashMap<String, Event>()
    val byMeasure = HashMap<Int, MutableList<Event>>()
    for (measure in score.measures) {
        for (voice in measure.voices) {
            for (e in voice.events) {
                events[e.note_id] = e
                byMeasure.getOrPut(e.measure_index) { mutableListOf() }.add(e)
            }
        }
    }
    class Group(val key: String, val orderMeasure: Int, val orderOnset: Long) {
        val noteIds = LinkedHashSet<String>()
        val measures = LinkedHashSet<Int>()
        val issues = mutableListOf<Issue>()
    }
    val groups = LinkedHashMap<String, Group>()
    for (issue in issues) {
        val noteId = issue.note_id?.takeIf { it in events }
        val measure = issue.measure_index?.takeIf { it in 0 until score.measures.size }
        val key: String
        val orderMeasure: Int
        val orderOnset: Long
        if (noteId != null) {
            val event = events[noteId]!!
            key = "n:$noteId"
            orderMeasure = event.measure_index
            orderOnset = event.onset_tick
        } else if (measure != null) {
            key = "m:$measure"
            orderMeasure = measure
            orderOnset = -1L
        } else {
            key = "u:${issue.code}:${issue.measure_index ?: -1}:${issue.note_id.orEmpty()}:${issue.message}"
            orderMeasure = Int.MAX_VALUE
            orderOnset = 0L
        }
        val group = groups.getOrPut(key) { Group(key, orderMeasure, orderOnset) }
        group.issues.add(issue)
        if (noteId != null) group.noteIds.add(noteId)
        if (noteId == null && measure != null) group.measures.add(measure)
    }
    return groups.values
        .map { group ->
            val anchor: String? = when {
                group.noteIds.isNotEmpty() -> group.noteIds.first()
                group.measures.isNotEmpty() -> {
                    val m = group.measures.first()
                    val es = byMeasure[m].orEmpty()
                        .filter { !it.is_grace }
                        .sortedWith(compareBy({ it.onset_tick }, { it.note_id }))
                    (es.firstOrNull { !it.is_rest } ?: es.firstOrNull())?.note_id
                }
                else -> null
            }
            ErrorSpot(
                key = group.key,
                noteIds = group.noteIds,
                measures = group.measures,
                anchorNoteId = anchor,
                orderMeasure = group.orderMeasure,
                orderOnset = group.orderOnset,
                issues = group.issues.toList(),
            )
        }
        .sortedWith(compareBy({ it.orderMeasure }, { it.orderOnset }, { it.key }))
}

private fun scoreEventsById(score: Score): Map<String, Event> {
    val map = HashMap<String, Event>()
    for (measure in score.measures) for (voice in measure.voices) for (e in voice.events) {
        map[e.note_id] = e
    }
    return map
}

private fun unionBoundingBox(boxes: List<BoundingBox>): BoundingBox? {
    if (boxes.isEmpty()) return null
    val left = boxes.minOf { it.x }
    val top = boxes.minOf { it.y }
    val right = boxes.maxOf { it.x + it.width }
    val bottom = boxes.maxOf { it.y + it.height }
    return BoundingBox(left, top, right - left, bottom - top)
}

private fun beatTicksFor(score: Score, measureIndex: Int): Long {
    val tpq = score.ticks_per_quarter.toLong()
    val signature = ProofreadingEdits.effectiveTimeSignature(score, measureIndex)
        ?: return tpq.coerceAtLeast(1L)
    val compound = signature.beat_type == 8 && signature.beats % 3 == 0 && signature.beats > 3
    return if (compound) {
        (tpq * 3 / 2).coerceAtLeast(1L)
    } else {
        (tpq * 4 / signature.beat_type).coerceAtLeast(1L)
    }
}

private sealed interface DirectHit {
    val glyph: DirectGlyph
    data class Note(override val glyph: DirectGlyph) : DirectHit
    data class Tab(override val glyph: DirectGlyph) : DirectHit
    data class MeasureError(val measureIndex: Int) : DirectHit {
        override val glyph: DirectGlyph get() = DirectGlyph(
            noteId = null, kind = "measure_error", x = 0.0, y = 0.0, width = 0.0, height = 0.0,
            text = null, measureIndex = measureIndex, isRest = false, isGrace = false,
        )
    }

    data class SignatureHit(val signature: DirectSignature) : DirectHit {
        override val glyph: DirectGlyph get() = signature.glyph
    }
}

/** 点小节线/小节首（红线处）命中小节级错误。 */
private fun measureErrorHit(
    render: DirectRender,
    errorMeasures: Set<Int>,
    x: Float,
    y: Float,
    scale: Float,
    radiusPx: Float,
): Int? {
    for (measure in errorMeasures) {
        val range = render.measures[measure] ?: continue
        val left = (range.left * scale).toFloat()
        val top = (range.systemTop * scale).toFloat()
        val bottom = (range.systemBottom * scale).toFloat()
        if (abs(x - left) <= radiusPx * 0.75f && y >= top - radiusPx && y <= bottom + radiusPx) {
            return measure
        }
    }
    return null
}

private fun hitTarget(
    render: DirectRender,
    x: Float,
    y: Float,
    fit: Float,
    radius: Float,
): DirectHit? {
    var best: DirectHit? = null
    var bestDistance = Float.MAX_VALUE
    fun consider(candidate: DirectHit) {
        val g = candidate.glyph
        val cx = ((g.x + g.width / 2.0) * fit).toFloat()
        val cy = ((g.y + g.height / 2.0) * fit).toFloat()
        val dx = x - cx
        val dy = y - cy
        val distance = dx * dx + dy * dy
        if (distance < bestDistance) {
            bestDistance = distance
            best = candidate
        }
    }
    for (g in render.glyphs) {
        if (g.isGrace || g.noteId == null) continue
        val hit = when (g.kind) {
            "notehead", "rest" -> DirectHit.Note(g)
            "fret_number", "left_finger", "right_finger" -> DirectHit.Tab(g)
            else -> continue
        }
        consider(hit)
    }
    for (signature in render.signatures) {
        consider(DirectHit.SignatureHit(signature))
    }
    val hit = best
    if (hit == null) return null
    val g = hit.glyph
    val cx = ((g.x + g.width / 2.0) * fit).toFloat()
    val cy = ((g.y + g.height / 2.0) * fit).toFloat()
    return if (hypot((x - cx).toDouble(), (y - cy).toDouble()) <= radius) hit else null
}

/**
 * C-5：C 大调没有调号字形可点。点系统左端空白时给出该行首小节的调号入口；
 * 已有 4/4 拍号字形/音符仍走原来的 hitTarget（因为本函数只在前者返回 null 后调用）。
 */
private fun blankKeySignatureHit(
    render: DirectRender,
    x: Float,
    y: Float,
    scale: Float,
    radius: Float,
): DirectHit.SignatureHit? {
    val systemStarts = render.measures.values
        .groupBy { it.systemTop }
        .values
        .map { ranges -> ranges.minBy { it.measureIndex } }
    for (range in systemStarts) {
        val left = (range.left * scale).toFloat()
        val top = (range.systemTop * scale).toFloat()
        val bottom = (range.systemBottom * scale).toFloat()
        if (
            x >= left - radius &&
            x <= left + radius * 1.8f &&
            y >= top - radius &&
            y <= bottom + radius
        ) {
            val glyph = DirectGlyph(
                noteId = null,
                kind = "key_signature",
                x = range.left,
                y = range.systemTop,
                width = 0.0,
                height = 0.0,
                text = null,
                measureIndex = range.measureIndex,
                isRest = false,
                isGrace = false,
            )
            return DirectHit.SignatureHit(
                DirectSignature("key_signature", range.measureIndex, glyph),
            )
        }
    }
    return null
}

/**
 * R105：校对页六线谱数字的拖动轴与目标弦品。
 *
 * - 左右拖：改品（同一根弦）；dx 每 24dp 一格，0–19 夹取。
 * - 上下拖：换弦（不动品）；dy 每 1 个六线谱弦距一格，弦 1（最高音/最上面）到 6 夹取。
 *
 * 纯函数只负责「拖到哪」，真正的写入仍走 [onSetManualFingering] 的现有
 * `applyManualFingering`，所以校验、revision、撤销历史和导出都只有一套。
 */
internal enum class DirectTabDragAxis { FRET, STRING }

internal data class DirectTabFingering(val stringNumber: Int, val fret: Int)

internal fun directTabDragAxis(dx: Float, dy: Float): DirectTabDragAxis =
    if (abs(dx) >= abs(dy)) DirectTabDragAxis.FRET else DirectTabDragAxis.STRING

internal fun directTabDragTarget(
    currentString: Int,
    currentFret: Int,
    axis: DirectTabDragAxis,
    steps: Int,
): DirectTabFingering = when (axis) {
    DirectTabDragAxis.FRET -> DirectTabFingering(
        stringNumber = currentString.coerceIn(1, 6),
        fret = (currentFret + steps).coerceIn(0, 19),
    )
    DirectTabDragAxis.STRING -> DirectTabFingering(
        stringNumber = (currentString + steps).coerceIn(1, 6),
        fret = currentFret.coerceIn(0, 19),
    )
}

private class DirectDrag(
    val noteId: String,
    val anchor: DirectGlyph,
    val kind: String,
    val label: String,
    val guideX: Double? = null,
)

private class DirectSignaturePopup(
    val kind: String,
    val measureIndex: Int,
    val fallbackGlyph: DirectGlyph,
)

// ── 页面 ───────────────────────────────────────────────────────────────────

@Composable
internal fun DirectProofreadingPanel(
    state: OmrUiState.Ready,
    onSetNoteDuration: (String, Long) -> Unit,
    onShiftNoteDiatonic: (String, Int) -> Unit,
    onMoveNoteOnset: (String, Long) -> Unit,
    onSetManualFingering: (String, Int?, Int?, String?, Int?) -> Unit,
    onSetHarmony: (Int, Long, HarmonyMark) -> Unit,
    onDeleteHarmony: (Int, Long) -> Unit,
    onSetKeySignature: (Int, Int) -> Unit,
    onSetTimeSignature: (Int, Int, Int) -> Unit,
    onFillMeasureGap: (Int) -> Unit,
    onToggleAutoRepair: () -> Unit,
    onToggleAck: (Issue) -> Unit,
    onDeleteNote: (String) -> Unit,
    onSplitMeasure: (Int, Long) -> Unit,
    onMergeMeasure: (Int) -> Unit,
    onInsertNote: (String, Boolean) -> String?,
    onInsertRest: (String, Boolean) -> String?,
    onReplaceNoteWithRest: (String) -> Unit,
    onReplaceRestWithFirstNote: (String) -> Unit,
    onAddSlur: (String, String) -> Boolean,
    onDeleteSlur: (String) -> Unit,
    onSetSlurKind: (String, SlurKind) -> Unit,
    onAddTie: (String, String) -> Boolean,
    onDeleteTie: (String) -> Unit,
    onDeleteTieLink: (String, String) -> Unit,
    showTabRhythm: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val model = state.model
    val score = model.score
    val errorIssues = remember(model) { model.issues.filter { it.severity == IssueSeverity.ERROR } }
    val events = remember(score) { scoreEventsById(score) }
    val spots = remember(errorIssues, score) { buildErrorSpots(errorIssues, score) }
    // R73 走查阻断：确认保留是「已看过、仍按识别结果保存」的开关。旧版校对页有
    // 每条的确认按钮；直接校对页重做时把入口丢了，导致有 1 处错就永远点不了保存。
    val unresolvedSpots = spots.count { spot ->
        spot.issues.any { issueKey(it) !in state.acknowledged }
    }
    // 排版/指法求解在后台重建；重建期间沿用旧布局（红标立即跟校验变化）。
    var render by remember(model.decoded) { mutableStateOf<DirectRender?>(null) }
    var renderError by remember(model.decoded) { mutableStateOf<String?>(null) }
    LaunchedEffect(score) {
        renderError = null
        val previousRender = render
        val result = runCatching {
            withContext(Dispatchers.Default) { buildDirectRender(score, previousRender) }
        }
        result.onSuccess { render = it }
            .onFailure { renderError = it.message ?: it::class.simpleName ?: "排版失败" }
    }
    var focusedNoteId by remember(model.decoded) { mutableStateOf<String?>(null) }
    var errorIndex by remember(model.decoded) { mutableStateOf(0) }
    var durationPopupFor by remember(model.decoded) { mutableStateOf<String?>(null) }
    var fingerPopupFor by remember(model.decoded) { mutableStateOf<String?>(null) }
    var chordPopupFor by remember(model.decoded) { mutableStateOf<String?>(null) }
    var signaturePopup by remember(model.decoded) { mutableStateOf<DirectSignaturePopup?>(null) }
    var measureErrorFor by remember(model.decoded) { mutableStateOf<Int?>(null) }
    // R4：默认看校对谱（forScore 的谱面优先）；「原谱」按需全页查看。
    var originalVisible by remember { mutableStateOf(false) }
    var autoRepairBannerVisible by remember(state.fileName, state.pageIndex) { mutableStateOf(true) }
    var scrollRequest by remember { mutableStateOf(0) }
    var actionNoteId by remember(model.decoded) { mutableStateOf<String?>(null) }
    var slurStartId by remember(model.decoded) { mutableStateOf<String?>(null) }
    var tieStartId by remember(model.decoded) { mutableStateOf<String?>(null) }
    val playbackScope = rememberCoroutineScope()
    var playbackPlayer by remember(model.decoded) { mutableStateOf<PlaybackPlayer?>(null) }
    var playbackJob by remember(model.decoded) { mutableStateOf<Job?>(null) }
    var playbackStartJob by remember(model.decoded) { mutableStateOf<Job?>(null) }
    var playbackGeneration by remember(model.decoded) { mutableStateOf(0) }
    var playbackPlaying by remember(model.decoded) { mutableStateOf(false) }
    var playbackBusy by remember(model.decoded) { mutableStateOf(false) }
    var playbackStatus by remember(model.decoded) { mutableStateOf("") }

    LaunchedEffect(score) {
        if (focusedNoteId != null && focusedNoteId !in events) {
            focusedNoteId = null
        }
        if (durationPopupFor != null && durationPopupFor !in events) durationPopupFor = null
        if (fingerPopupFor != null && fingerPopupFor !in events) fingerPopupFor = null
        if (chordPopupFor != null && chordPopupFor !in events) chordPopupFor = null
        if (actionNoteId != null && actionNoteId !in events) actionNoteId = null
        if (slurStartId != null && slurStartId !in events) slurStartId = null
        if (tieStartId != null && tieStartId !in events) tieStartId = null
        if (measureErrorFor != null && measureErrorFor !in score.measures.indices) measureErrorFor = null
        if (spots.isNotEmpty() && errorIndex > spots.lastIndex) errorIndex = spots.lastIndex
        if (spots.isEmpty() && errorIndex != 0) errorIndex = 0
    }

    val currentSpot = spots.getOrNull(errorIndex.coerceIn(0, max(0, spots.lastIndex)))
    val focusedEvent = focusedNoteId?.let { events[it] }
    val focusedMeasure = focusedEvent?.measure_index
    val focusBox = remember(focusedNoteId, score, model.decoded) {
        val recognized = model.proof.page.recognized_notes
        val noteId = focusedNoteId
        if (noteId != null) {
            recognized.firstOrNull { it.note_id == noteId }?.bbox ?: run {
                val measure = events[noteId]?.measure_index ?: return@run null
                val ids = events.values.filter { it.measure_index == measure }.map { it.note_id }.toSet()
                unionBoundingBox(recognized.filter { it.note_id in ids }.map { it.bbox })
            }
        } else {
            null
        }
    }
    val focusLabel = if (focusedMeasure != null && focusedMeasure in score.measures.indices) {
        val number = score.measures[focusedMeasure].number.ifBlank { (focusedMeasure + 1).toString() }
        "已定位 · 第 $number 小节"
    } else {
        "整页"
    }

    val updatePopupsOnNote: (String, Int?) -> Unit = { noteId, measure ->
        focusedNoteId = noteId
        durationPopupFor = null
        fingerPopupFor = null
        chordPopupFor = null
        signaturePopup = null
        measureErrorFor = null
        val index = spots.indexOfFirst { spot ->
            noteId in spot.noteIds ||
                (spot.noteIds.isEmpty() && measure != null && measure in spot.measures)
        }
        if (index >= 0) errorIndex = index
    }
    val tapNote: (String, Int?) -> Unit = { noteId, measure ->
        updatePopupsOnNote(noteId, measure)
        // 轻点音符（没有拖动）直接弹出时值选项：当前时值在上方高亮。
        // 长按/上下拖是改音高，左右拖是改拍位；三种手势对应三类校正。
        durationPopupFor = noteId
    }
    val tapTab: (String, Int?) -> Unit = { noteId, measure ->
        updatePopupsOnNote(noteId, measure)
        fingerPopupFor = noteId
    }
    val tapSignature: (DirectSignature) -> Unit = { signature ->
        durationPopupFor = null
        fingerPopupFor = null
        chordPopupFor = null
        measureErrorFor = null
        signaturePopup = DirectSignaturePopup(signature.kind, signature.measureIndex, signature.glyph)
    }
    val tapMeasureError: (Int) -> Unit = { measure ->
        focusedNoteId = null
        durationPopupFor = null
        fingerPopupFor = null
        chordPopupFor = null
        signaturePopup = null
        measureErrorFor = measure
        val index = spots.indexOfFirst { it.noteIds.isEmpty() && measure in it.measures }
        if (index >= 0) errorIndex = index
    }
    val dismissPopups: () -> Unit = {
        durationPopupFor = null
        fingerPopupFor = null
        chordPopupFor = null
        signaturePopup = null
        measureErrorFor = null
    }
    // P2-2：Android 返回键先关校对页的时值/指法/和弦/调号/小节错等弹层。
    val anyPopupOpen = durationPopupFor != null || fingerPopupFor != null ||
        chordPopupFor != null || signaturePopup != null ||
        measureErrorFor != null || actionNoteId != null
    PlatformBackHandler(enabled = anyPopupOpen) {
        actionNoteId = null
        slurStartId = null
        tieStartId = null
        dismissPopups()
    }
    val openActions: (String) -> Unit = { noteId ->
        updatePopupsOnNote(noteId, events[noteId]?.measure_index)
        actionNoteId = noteId
    }
    val selectInserted: (String?) -> Unit = { insertedId ->
        if (insertedId != null) {
            focusedNoteId = insertedId
            actionNoteId = insertedId
            slurStartId = null
            tieStartId = null
            scrollRequest += 1
        }
    }

    fun stopPreviewPlayback() {
        playbackGeneration += 1
        playbackStartJob?.cancel()
        playbackStartJob = null
        playbackJob?.cancel()
        playbackJob = null
        playbackPlayer?.stop()
        playbackPlayer?.release()
        playbackPlayer = null
        playbackPlaying = false
        playbackBusy = false
        playbackStatus = ""
    }

    fun startPreviewPlayback(fromNoteId: String?) {
        stopPreviewPlayback()
        val generation = playbackGeneration
        val scoreNow = score
        val fromMeasureLabel = fromNoteId?.let { id ->
            events[id]?.let { event ->
                "第 ${scoreNow.measures.getOrNull(event.measure_index)?.number?.takeIf { it.isNotBlank() } ?: (event.measure_index + 1)} 小节"
            }
        }
        playbackBusy = true
        playbackStatus = "正在准备试听…"
        playbackStartJob = playbackScope.launch {
            var created: PlaybackPlayer? = null
            val prepared: Result<PlaybackPlayer> = try {
                Result.success(
                    withContext(Dispatchers.Default) {
                        runCatching {
                            val plan = proofreadingPlaybackPlan(scoreNow, fromNoteId)
                            val wav = PlaybackAudioSynth.synthesizeWav(plan)
                            var audio: PlaybackAudio? = null
                            var player: PlaybackPlayer? = null
                            try {
                                audio = createPlaybackAudio()
                                player = PlaybackPlayer(plan, audio)
                                if (!player.loadWav(wav)) error("音频不可用或无法装入试听")
                                created = player
                                player
                            } catch (t: Throwable) {
                                // R-4：createPlaybackAudio 成功而 Player 构造/装载抛异常时，
                                // 也要先释放音频，不能只依赖 created（此时还没赋值）。
                                runCatching {
                                    if (player != null) player.release() else audio?.release()
                                }
                                throw t
                            }
                        }.getOrThrow()
                    },
                )
            } catch (e: CancellationException) {
                created?.release()
                throw e
            } catch (t: Throwable) {
                created?.release()
                Result.failure(t)
            }
            // 合成期间用户可能停止/改谱/离开；代次变了就丢弃并释放，绝不再自动起播。
            if (generation != playbackGeneration) {
                created?.release()
                return@launch
            }
            playbackBusy = false
            prepared.onSuccess { player ->
                if (playbackPlayer != null) {
                    player.release()
                    return@onSuccess
                }
                playbackPlayer = player
                if (!player.start()) {
                    playbackStatus = "试听暂时不可用，请再试一次"
                    playbackPlayer = null
                    player.release()
                    return@onSuccess
                }
                playbackPlaying = true
                playbackStatus = "试听中 0.0 / ${((player.durationSeconds * 10.0).roundToInt() / 10.0)} 秒"
                playbackJob = playbackScope.launch {
                    while (true) {
                        player.update()
                        if (player.state == PlaybackState.ENDED || player.state == PlaybackState.EMPTY) {
                            playbackPlaying = false
                            playbackStatus = "试听结束"
                            break
                        }
                        val position = (player.positionSeconds * 10.0).roundToInt() / 10.0
                        val duration = (player.durationSeconds * 10.0).roundToInt() / 10.0
                        playbackStatus = if (fromMeasureLabel != null) {
                            "试听中 $position / $duration 秒 · 从${fromMeasureLabel}开始"
                        } else {
                            "试听中 $position / $duration 秒"
                        }
                        delay(100)
                    }
                }
            }.onFailure {
                if (generation == playbackGeneration) {
                    playbackStatus = "试听失败，请再试一次"
                }
            }
            if (generation == playbackGeneration) playbackStartJob = null
        }
    }

    LaunchedEffect(score) { stopPreviewPlayback() }
    DisposableEffect(model.decoded) {
        onDispose { stopPreviewPlayback() }
    }

    val stepError: (Int) -> Unit = { direction ->
        if (spots.isNotEmpty()) {
            val base = errorIndex.coerceIn(0, spots.lastIndex)
            val next = (base + direction + spots.size) % spots.size
            errorIndex = next
            focusedNoteId = spots[next].anchorNoteId
            durationPopupFor = null
            fingerPopupFor = null
            chordPopupFor = null
            signaturePopup = null
            measureErrorFor = null
            scrollRequest += 1
        }
    }

    Column(modifier) {
        val canPlayFromSelected = focusedEvent != null && !focusedEvent.is_rest && !focusedEvent.is_grace
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DirectChip(
                text = if (playbackPlaying || playbackBusy) "停止试听" else "试听",
                selected = playbackPlaying || playbackBusy,
            ) {
                if (playbackPlaying || playbackBusy) {
                    stopPreviewPlayback()
                } else {
                    startPreviewPlayback(null)
                }
            }
            DirectChip(
                text = "从选中音试听",
                selected = false,
                enabled = canPlayFromSelected,
            ) {
                focusedNoteId?.let { startPreviewPlayback(it) }
            }
            BasicText(
                text = playbackStatus,
                modifier = Modifier.weight(1f),
                style = TextStyle(fontSize = 12.sp, color = MUTED),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val repairInfo = state.model.autoRepair
        if (repairInfo != null && autoRepairBannerVisible) {
            DirectAutoRepairBanner(
                info = repairInfo,
                canToggle = !state.history.canUndo && !state.history.canRedo,
                onToggle = onToggleAutoRepair,
                onDismiss = { autoRepairBannerVisible = false },
            )
            Spacer(Modifier.height(8.dp))
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // R4：iPad 竖屏（约 990dp）走单列全宽校对；横屏才左右分栏。
            val wide = maxWidth >= 1100.dp
            val boxWidth = maxWidth
        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (originalVisible) {
                    val originalWidth = (boxWidth.value * 0.25f).coerceIn(220f, 320f).dp
                    DirectOriginalPanel(
                        model = model,
                        focusBox = focusBox,
                        focusLabel = focusLabel,
                        fitByHeight = true,
                        modifier = Modifier.width(originalWidth).fillMaxHeight(),
                        onCollapse = { originalVisible = false },
                    )
                }
                DirectScorePanel(
                    state = state,
                    render = render,
                    renderError = renderError,
                    focusNoteId = focusedNoteId,
                    durationPopupFor = durationPopupFor,
                    fingerPopupFor = fingerPopupFor,
                    chordPopupFor = chordPopupFor,
                    signaturePopup = signaturePopup,
                    measureErrorFor = measureErrorFor,
                    spots = spots,
                    currentSpot = currentSpot,
                    onToggleAck = onToggleAck,
                    scrollRequest = scrollRequest,
                    touchRadiusPx = 22.dp,
                    onTapNote = tapNote,
                    onTapTab = tapTab,
                    onTapSignature = tapSignature,
                    onTapMeasureError = tapMeasureError,
                    onOpenDurationPopup = { noteId ->
                        durationPopupFor = noteId
                        fingerPopupFor = null
                        chordPopupFor = null
                        signaturePopup = null
                        measureErrorFor = null
                    },
                    onDismissPopups = dismissPopups,
                    onShiftDiatonic = onShiftNoteDiatonic,
                    onMoveOnset = onMoveNoteOnset,
                    onSetNoteDuration = onSetNoteDuration,
                    onSetManualFingering = onSetManualFingering,
                    onOpenChordPopup = { noteId ->
                        chordPopupFor = noteId
                        durationPopupFor = null
                        fingerPopupFor = null
                        signaturePopup = null
                        measureErrorFor = null
                    },
                    onSetHarmony = onSetHarmony,
                    onDeleteHarmony = onDeleteHarmony,
                    onSetKeySignature = onSetKeySignature,
                    onSetTimeSignature = onSetTimeSignature,
                    onFillMeasureGap = onFillMeasureGap,
                    onOpenActions = openActions,
                    onShowOriginal = if (originalVisible) null else ({ originalVisible = true }),
                    showTabRhythm = showTabRhythm,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                DirectErrorRail(
                    count = spots.size,
                    remaining = unresolvedSpots,
                    onPrev = { stepError(-1) },
                    onNext = { stepError(1) },
                    modifier = Modifier.width(210.dp),
                    skippedFingeringCount = render?.partialFingeringNoteCount ?: 0,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DirectErrorRailContent(
                        count = spots.size,
                        remaining = unresolvedSpots,
                        onPrev = { stepError(-1) },
                        onNext = { stepError(1) },
                        modifier = Modifier.weight(1f),
                        skippedFingeringCount = render?.partialFingeringNoteCount ?: 0,
                    )
                    DirectChip(
                        text = if (originalVisible) "收起原谱" else "原谱",
                        selected = false,
                    ) { originalVisible = !originalVisible }
                }
                if (originalVisible) {
                    DirectOriginalPanel(
                        model = model,
                        focusBox = focusBox,
                        focusLabel = focusLabel,
                        fitByHeight = false,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onCollapse = { originalVisible = false },
                    )
                } else {
                DirectScorePanel(
                    state = state,
                    render = render,
                    renderError = renderError,
                    focusNoteId = focusedNoteId,
                    durationPopupFor = durationPopupFor,
                    fingerPopupFor = fingerPopupFor,
                    chordPopupFor = chordPopupFor,
                    signaturePopup = signaturePopup,
                    measureErrorFor = measureErrorFor,
                    spots = spots,
                    currentSpot = currentSpot,
                    onToggleAck = onToggleAck,
                    scrollRequest = scrollRequest,
                    touchRadiusPx = 24.dp,
                    onTapNote = tapNote,
                    onTapTab = tapTab,
                    onTapSignature = tapSignature,
                    onTapMeasureError = tapMeasureError,
                    onOpenDurationPopup = { noteId ->
                        durationPopupFor = noteId
                        fingerPopupFor = null
                        chordPopupFor = null
                        signaturePopup = null
                        measureErrorFor = null
                    },
                    onDismissPopups = dismissPopups,
                    onShiftDiatonic = onShiftNoteDiatonic,
                    onMoveOnset = onMoveNoteOnset,
                    onSetNoteDuration = onSetNoteDuration,
                    onSetManualFingering = onSetManualFingering,
                    onOpenChordPopup = { noteId ->
                        chordPopupFor = noteId
                        durationPopupFor = null
                        fingerPopupFor = null
                        signaturePopup = null
                        measureErrorFor = null
                    },
                    onSetHarmony = onSetHarmony,
                    onDeleteHarmony = onDeleteHarmony,
                    onSetKeySignature = onSetKeySignature,
                    onSetTimeSignature = onSetTimeSignature,
                    onFillMeasureGap = onFillMeasureGap,
                    onOpenActions = openActions,
                    onShowOriginal = null,
                    showTabRhythm = showTabRhythm,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                }
            }
        }
        val actionId = actionNoteId
        val actionEvent = actionId?.let { events[it] }
        if (actionId != null && actionEvent != null) {
            val actionScore = score
            val measureIndex = actionEvent.measure_index
            val actionPlace = directEventPlace(actionScore, actionEvent)
            val splitReason = if (actionEvent.is_grace) {
                "装饰音不能作为拆分点"
            } else {
                ProofreadingEdits.splitBlockReason(actionScore, measureIndex, actionEvent.onset_tick)
            }
            val mergeReason = ProofreadingEdits.mergeBlockReason(actionScore, measureIndex)
            val tieGroup = actionEvent.tie?.tie_group_id
            val tieLinks = tieGroup?.let { ProofreadingEdits.tieLinks(actionScore, it) }.orEmpty()
            val tieStart = tieStartId
            val tieProblem = when {
                tieStart == null -> "先点「设为延音起点」，再选后面的同音"
                tieStart == actionId -> "再选后面的另一个同音"
                tieStart !in events -> "延音起点已经不在谱面上了"
                else -> ProofreadingEdits.addTieBlockReason(actionScore, tieStart, actionId)
            }
            val slurStart = slurStartId
            val slurProblem = when {
                slurStart == null -> "先点「设为连音起点」，再选后面的音"
                slurStart == actionId -> "再选后面的另一个音"
                slurStart !in events -> "连音起点已经不在谱面上了"
                ProofreadingEdits.addSlur(actionScore, slurStart, actionId) == null ->
                    "这两个音连不起来：要在同一声部、起点在前、音高不同，并且都不是休止"
                else -> null
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color(0x66000000))
                    .clickable { actionNoteId = null },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .heightIn(max = 600.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CARD)
                        .clickable(enabled = true, onClick = {})
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "校对操作 · $actionPlace",
                            modifier = Modifier.weight(1f),
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = INK),
                        )
                        DirectChip(text = "关闭", selected = false) { actionNoteId = null }
                    }
                    BasicText(
                        text = "只改这个音；每一步都可以撤销、重做。",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )

                    BasicText("音符 / 休止", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = INK))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DirectChip(
                            text = if (actionEvent.is_rest) "删除此休止" else "删除此音",
                            selected = false,
                        ) {
                            onDeleteNote(actionId)
                            focusedNoteId = null
                            actionNoteId = null
                        }
                        if (actionEvent.is_rest) {
                            DirectChip(text = "休止换音", selected = false) {
                                onReplaceRestWithFirstNote(actionId)
                            }
                        } else {
                            DirectChip(
                                text = "音换休止",
                                selected = false,
                                enabled = !actionEvent.is_grace,
                            ) {
                                onReplaceNoteWithRest(actionId)
                                actionNoteId = null
                            }
                        }
                        val canInsert = !actionEvent.is_rest && !actionEvent.is_grace
                        DirectChip(text = "前插一个音", selected = false, enabled = canInsert) {
                            selectInserted(onInsertNote(actionId, true))
                        }
                        DirectChip(text = "后插一个音", selected = false, enabled = canInsert) {
                            selectInserted(onInsertNote(actionId, false))
                        }
                        val canInsertRest = !actionEvent.is_grace && actionEvent.duration_tick > 0
                        DirectChip(text = "前插休止", selected = false, enabled = canInsertRest) {
                            selectInserted(onInsertRest(actionId, true))
                        }
                        DirectChip(text = "后插休止", selected = false, enabled = canInsertRest) {
                            selectInserted(onInsertRest(actionId, false))
                        }
                    }
                    if (actionEvent.is_rest || actionEvent.is_grace) {
                        BasicText(
                            text = "休止和装饰音不能用来定位插入位置，请先选一个发声音符。",
                            style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                        )
                    }

                    BasicText("小节结构", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = INK))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DirectChip(
                            text = "从此音拆分",
                            selected = false,
                            enabled = splitReason == null,
                        ) {
                            onSplitMeasure(measureIndex, actionEvent.onset_tick)
                            actionNoteId = null
                        }
                        DirectChip(
                            text = "与下一小节合并",
                            selected = false,
                            enabled = mergeReason == null,
                        ) {
                            onMergeMeasure(measureIndex)
                            actionNoteId = null
                        }
                    }
                    if (splitReason != null) {
                        BasicText("拆分：${directReadableReason(splitReason)}", style = TextStyle(fontSize = 11.sp, color = HINT_COLOR))
                    }
                    if (mergeReason != null) {
                        BasicText("合并：${directReadableReason(mergeReason)}", style = TextStyle(fontSize = 11.sp, color = HINT_COLOR))
                    }

                    BasicText("延音线", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = INK))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DirectChip(
                            text = "设为延音起点",
                            selected = tieStartId == actionId,
                        ) {
                            tieStartId = actionId
                        }
                        DirectChip(
                            text = "连到延音起点",
                            selected = false,
                            enabled = tieProblem == null,
                        ) {
                            val from = tieStartId
                            if (from != null && onAddTie(from, actionId)) tieStartId = null
                        }
                        if (tieGroup != null) {
                            DirectChip(text = "删除整条延音线", selected = false) {
                                onDeleteTie(tieGroup)
                                actionNoteId = null
                            }
                        }
                    }
                    if (tieStart != null) {
                        val tieStartPlace = events[tieStart]?.let { directEventPlace(actionScore, it) }
                        BasicText(
                            text = "延音起点：${tieStartPlace ?: "已不在谱面"}" +
                                (tieProblem?.let { " · ${directReadableReason(it)}" } ?: ""),
                            style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                        )
                    } else {
                        BasicText(
                            text = "先点「设为延音起点」，再选后面的同音高音符，点「连到延音起点」。",
                            style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                        )
                    }
                    for (link in tieLinks) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BasicText(
                                text = directTieLinkText(actionScore, link) ?: "两端已不在谱面",
                                modifier = Modifier.weight(1f),
                                style = TextStyle(fontSize = 12.sp, color = INK),
                            )
                            DirectChip(text = "断开此段", selected = false) {
                                onDeleteTieLink(link.fromNoteId, link.toNoteId)
                            }
                        }
                    }

                    BasicText("连音线", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = INK))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DirectChip(
                            text = "设为连音起点",
                            selected = slurStartId == actionId,
                        ) {
                            slurStartId = actionId
                        }
                        DirectChip(
                            text = "连到连音起点",
                            selected = false,
                            enabled = slurProblem == null,
                        ) {
                            val from = slurStartId
                            if (from != null && onAddSlur(from, actionId)) slurStartId = null
                        }
                    }
                    if (slurStart != null) {
                        val slurStartPlace = events[slurStart]?.let { directEventPlace(actionScore, it) }
                        BasicText(
                            text = "连音起点：${slurStartPlace ?: "已不在谱面"}" +
                                (slurProblem?.let { " · ${directReadableReason(it)}" } ?: ""),
                            style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                        )
                    }
                    for ((slurIndex, slurId) in actionEvent.slur_ids.withIndex()) {
                        val slur = actionScore.slurs.firstOrNull { it.slur_id == slurId }
                        val kind = slur?.kind ?: SlurKind.LEGATO
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            BasicText(
                                text = (if (actionEvent.slur_ids.size > 1) "连音线 ${slurIndex + 1} · " else "连音线 · ") +
                                    ProofreadingEdits.slurKindLabel(kind),
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = INK),
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (choice in ProofreadingEdits.slurKindChoices()) {
                                    DirectChip(
                                        text = ProofreadingEdits.slurKindLabel(choice),
                                        selected = kind == choice,
                                        enabled = ProofreadingEdits.changeSlurKindBlockReason(
                                            actionScore,
                                            slurId,
                                            choice,
                                        ) == null,
                                    ) {
                                        onSetSlurKind(slurId, choice)
                                    }
                                }
                                DirectChip(text = "删除此连音线", selected = false) {
                                    onDeleteSlur(slurId)
                                }
                            }
                        }
                    }
                    if (actionEvent.slur_ids.isEmpty()) {
                        BasicText(
                            text = "当前音没有连音线。新建时先点「设为连音起点」，再选后面的音。",
                            style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                        )
                    }
                }
            }
        }
        }
    }
}

// ── 自动修复横幅（T-0507 第 49 批）──────────────────────────────────────────

@Composable
private fun DirectAutoRepairBanner(
    info: OmrAutoRepairInfo,
    canToggle: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
) {
    var expanded by remember(info.items, info.applied) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SOFT_BG)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(
                text = if (info.applied) "识别后修正了 ${info.items.size} 处" else "已恢复原始识别",
                modifier = Modifier.weight(1f),
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SOFT_FG),
            )
            DirectChip(text = if (expanded) "收起" else "查看", selected = false) { expanded = !expanded }
            DirectChip(
                text = if (info.applied) "撤销" else "恢复修正",
                selected = false,
                enabled = canToggle,
            ) { onToggle() }
            DirectChip(text = "关闭", selected = false) { onDismiss() }
        }
        if (!canToggle) {
            BasicText(
                text = "已经手动改过谱面；先撤销这些修改，才能切换。",
                style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
            )
        }
        if (expanded) {
            for (item in info.items) {
                BasicText(
                    text = "第 ${item.measureIndex + 1} 小节 · ${directAutoRepairDetail(item.kind, item.noteCount)}",
                    style = TextStyle(fontSize = 12.sp, color = SOFT_FG, lineHeight = 18.sp),
                )
            }
            BasicText(
                text = "这些是识别后自动做的修正，关闭提示不会改谱。只会整理节奏和多余的声部，不会改动音高。",
                style = TextStyle(fontSize = 11.sp, color = HINT_COLOR, lineHeight = 16.sp),
            )
        }
    }
}

// ── 侧栏一行 ─────────────────────────────────────────────────────────────────

@Composable
private fun DirectIssueExplanationCard(
    explanation: DirectIssueExplanation,
    acknowledged: Boolean,
    onToggleAcknowledged: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DANGER_SOFT_BG)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(ERROR))
            BasicText(
                text = "问题 · ${explanation.location}",
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ERROR),
                maxLines = 1,
            )
            if (explanation.extraCount > 0) {
                BasicText(
                    text = "另有 ${explanation.extraCount} 条",
                    style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                    maxLines = 1,
                )
            }
        }
        BasicText(
            text = explanation.detail,
            style = TextStyle(fontSize = 13.sp, color = INK),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            text = "怎么改：${explanation.fix}",
            style = TextStyle(fontSize = 12.sp, color = SOFT_FG),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DirectChip(
                text = if (acknowledged) "取消确认" else "确认保留",
                selected = acknowledged,
            ) { onToggleAcknowledged() }
            if (acknowledged) {
                BasicText(
                    text = "已确认：这处不改，保存时按现在的谱面保留",
                    style = TextStyle(fontSize = 11.sp, color = SOFT_FG),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DirectErrorRail(
    count: Int,
    remaining: Int = count,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    skippedFingeringCount: Int = 0,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(CARD)
            .padding(horizontal = 8.dp, vertical = 14.dp),
    ) {
        DirectErrorRailContent(
            count = count, remaining = remaining, onPrev = onPrev, onNext = onNext,
            skippedFingeringCount = skippedFingeringCount,
        )
    }
}

@Composable
private fun DirectErrorRailContent(
    count: Int,
    remaining: Int = count,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    skippedFingeringCount: Int = 0,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (count == 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (skippedFingeringCount > 0) AMBER_DOT else SUCCESS))
                BasicText(
                    text = if (skippedFingeringCount > 0) "未发现谱面问题 · $skippedFingeringCount 个音无指法" else "未发现问题",
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (skippedFingeringCount > 0) AMBER_TEXT else SUCCESS,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (remaining == 0) SUCCESS else ERROR),
                )
                BasicText(
                    text = if (remaining == 0) "$count 处已确认" else "$remaining 处需要确认",
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (remaining == 0) SUCCESS else ERROR,
                    ),
                    maxLines = 1,
                )
            }
            BasicText("·", style = TextStyle(fontSize = 13.sp, color = HINT_COLOR))
            DirectRailButton("上一处", enabled = true, onClick = onPrev)
            BasicText("/", style = TextStyle(fontSize = 13.sp, color = HINT_COLOR))
            DirectRailButton("下一处", enabled = true, onClick = onNext)
        }
    }
}

@Composable
private fun DirectRailButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) SOFT_BG else DISABLED_BG)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        style = TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) SOFT_FG else DISABLED_FG,
        ),
        maxLines = 1,
    )
}

@Composable
private fun DirectChip(
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    BasicText(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> DISABLED_BG
                    selected -> ACCENT
                    else -> SOFT_BG
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        style = TextStyle(
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !enabled -> DISABLED_FG
                selected -> ON_ACCENT
                else -> SOFT_FG
            },
        ),
        maxLines = 1,
    )
}

// ── 原谱（可收起、自动定位）────────────────────────────────────────────────

@Composable
private fun DirectOriginalPanel(
    model: ProofreadingModel,
    focusBox: BoundingBox?,
    focusLabel: String,
    fitByHeight: Boolean,
    modifier: Modifier = Modifier,
    onCollapse: (() -> Unit)? = null,
) {
    val dark = AppColors.dark
    val amberDot = if (dark) Color.White else AMBER_DOT
    val amberText = if (dark) Color.White else AMBER_TEXT
    val sheet = scorePaperFor(dark)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(CARD)
            .padding(12.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = "原谱",
                    style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(SOFT_BG)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(amberDot))
                    BasicText(
                        text = focusLabel,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = amberText),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (onCollapse != null) {
                    BasicText(
                        text = "收起 ›",
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SOFT_BG)
                            .clickable(onClick = onCollapse)
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SOFT_FG),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val density = LocalDensity.current
                val viewportW = with(density) { maxWidth.toPx() }
                val viewportH = with(density) { maxHeight.toPx() }
                val imageW = model.decoded.width
                val imageH = model.decoded.height
                if (imageW <= 0 || imageH <= 0 || viewportW <= 0f || viewportH <= 0f) return@BoxWithConstraints
                val scale = if (fitByHeight) min(viewportW / imageW, viewportH / imageH) else viewportW / imageW
                val contentWidthPx = (imageW * scale).roundToInt().coerceAtLeast(1)
                val contentHeightPx = (imageH * scale).roundToInt().coerceAtLeast(1)
                val hScroll = rememberScrollState()
                val vScroll = rememberScrollState()
                val contentWidthDp = with(density) { contentWidthPx.toDp() }
                val contentHeightDp = with(density) { contentHeightPx.toDp() }
                LaunchedEffect(focusBox, contentWidthPx, contentHeightPx, viewportW, viewportH) {
                    val box = focusBox ?: return@LaunchedEffect
                    withFrameNanos { }
                    val centerX = (box.x + box.width / 2.0) * contentWidthPx
                    val centerY = (box.y + box.height / 2.0) * contentHeightPx
                    val targetX = (centerX - viewportW / 2.0).coerceAtLeast(0.0).toInt()
                    val targetY = (centerY - viewportH / 2.0).coerceAtLeast(0.0).toInt()
                    hScroll.scrollTo(targetX)
                    vScroll.scrollTo(targetY)
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(sheet)
                        .horizontalScroll(hScroll)
                        .verticalScroll(vScroll),
                ) {
                    Canvas(
                        Modifier
                            .width(contentWidthDp)
                            .height(contentHeightDp),
                    ) {
                        val w = size.width
                        val h = size.height
                        drawImage(
                            image = model.decoded.bitmap,
                            dstOffset = IntOffset(0, 0),
                            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                            colorFilter = if (dark) DARK_PAPER_RASTER_FILTER else null,
                        )
                        val box = focusBox
                        if (box != null) {
                            var left = (box.x * w).toFloat()
                            var top = (box.y * h).toFloat()
                            var bw = (box.width * w).toFloat()
                            var bh = (box.height * h).toFloat()
                            val pad = 8.dp.toPx()
                            if (bw + pad * 2 < 52.dp.toPx()) {
                                val extra = (52.dp.toPx() - bw) / 2f
                                left -= extra
                                bw += extra * 2
                            }
                            if (bh + pad * 2 < 52.dp.toPx()) {
                                val extra = (52.dp.toPx() - bh) / 2f
                                top -= extra
                                bh += extra * 2
                            }
                            left -= pad
                            top -= pad
                            bw += pad * 2
                            bh += pad * 2
                            drawRoundRect(
                                color = amberDot.copy(alpha = 0.2f),
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                            )
                            drawRoundRect(
                                color = amberDot,
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                style = Stroke(width = 3f),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "点识别谱上的音符，原图自动定位到对应区域",
                style = TextStyle(fontSize = 11.sp, color = MUTED),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ── 识别谱主视图 ─────────────────────────────────────────────────────────────

@Composable
private fun DirectScorePanel(
    state: OmrUiState.Ready,
    render: DirectRender?,
    renderError: String?,
    focusNoteId: String?,
    durationPopupFor: String?,
    fingerPopupFor: String?,
    chordPopupFor: String?,
    signaturePopup: DirectSignaturePopup?,
    measureErrorFor: Int?,
    spots: List<ErrorSpot>,
    currentSpot: ErrorSpot?,
    onToggleAck: (Issue) -> Unit,
    scrollRequest: Int,
    touchRadiusPx: androidx.compose.ui.unit.Dp,
    onTapNote: (String, Int?) -> Unit,
    onTapTab: (String, Int?) -> Unit,
    onTapSignature: (DirectSignature) -> Unit,
    onTapMeasureError: (Int) -> Unit,
    onOpenDurationPopup: (String) -> Unit,
    onDismissPopups: () -> Unit,
    onShiftDiatonic: (String, Int) -> Unit,
    onMoveOnset: (String, Long) -> Unit,
    onSetNoteDuration: (String, Long) -> Unit,
    onSetManualFingering: (String, Int?, Int?, String?, Int?) -> Unit,
    onOpenChordPopup: (String) -> Unit,
    onSetHarmony: (Int, Long, HarmonyMark) -> Unit,
    onDeleteHarmony: (Int, Long) -> Unit,
    onSetKeySignature: (Int, Int) -> Unit,
    onSetTimeSignature: (Int, Int, Int) -> Unit,
    onFillMeasureGap: (Int) -> Unit,
    onOpenActions: (String) -> Unit,
    onShowOriginal: (() -> Unit)?,
    showTabRhythm: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val dark = AppColors.dark
    // 黑纸白谱下，谱面上的错误环、定位线、拖动预览也只用白色；红/绿留给界面状态字样。
    val accentOnPaper = if (dark) Color.White else ACCENT
    val markRed = if (dark) Color.White else ERROR
    val scoreRules = scoreRulesFor(dark, showTabRhythm)
    val scorePaper = scorePaperFor(dark)
    val score = state.model.score
    val events = remember(score) { scoreEventsById(score) }
    val font = rememberMusicFont()
    val renderer = remember(font, scoreRules) {
        ScoreRenderer(scoreRules, font)
    }
    val currentRender = render
    val updating = currentRender != null && currentRender.scoreRevision != score.score_revision
    var dragPreview by remember { mutableStateOf<DirectDrag?>(null) }
    // R105：六线谱数字拖完后的一句回执（读屏也能读到），不让用户只能靠肉眼找新数字。
    // 绑定到这次写入产生的 score_revision：一撤销/改别处，旧回执立刻不再显示。
    var tabEditNotice by remember { mutableStateOf<String?>(null) }
    var tabEditNoticeRevision by remember { mutableStateOf<Long?>(null) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var handledScrollRequest by remember(state.fileName, state.pageIndex) { mutableStateOf(0) }
    val scroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val gestureScope = rememberCoroutineScope()
    // 四行阅读密度下先给整页，避免按宽时第四行掉到屏幕外；要改细节再点「按宽」。
    var zoomMode by remember { mutableStateOf(DirectZoomMode.WHOLE_PAGE) }
    var customScale by remember { mutableStateOf(1f) }
    val latestScore by rememberUpdatedState(score)
    val latestSpots by rememberUpdatedState(spots)
    val latestTapNote by rememberUpdatedState(onTapNote)
    val latestTapTab by rememberUpdatedState(onTapTab)
    val latestTapSignature by rememberUpdatedState(onTapSignature)
    val latestTapMeasureError by rememberUpdatedState(onTapMeasureError)
    val latestShift by rememberUpdatedState(onShiftDiatonic)
    val latestMove by rememberUpdatedState(onMoveOnset)
    val latestSetManualFingering by rememberUpdatedState(onSetManualFingering)
    val localDensity = LocalDensity.current
    val radiusPx = with(localDensity) { touchRadiusPx.toPx() }
    val passedWidth = render?.layout?.viewport?.width_px ?: DIRECT_PAGE_WIDTH
    val passedHeight = render?.layout?.viewport?.height_px ?: DIRECT_PAGE_HEIGHT
    val fitWidthScale = if (viewportSize.width > 0) {
        directFitWidthScale(viewportSize.width.toFloat(), passedWidth)
    } else {
        1f
    }
    val wholePageScale = if (viewportSize.width > 0 && viewportSize.height > 0) {
        directWholePageScale(
            viewportSize.width.toFloat(),
            viewportSize.height.toFloat(),
            passedWidth,
            passedHeight,
        )
    } else {
        1f
    }
    val displayScale = when (zoomMode) {
        DirectZoomMode.FIT_WIDTH -> fitWidthScale
        DirectZoomMode.WHOLE_PAGE -> wholePageScale
        DirectZoomMode.ACTUAL -> 1f
        DirectZoomMode.CUSTOM -> directClampViewScale(customScale)
    }
    val latestScale by rememberUpdatedState(displayScale)
    val currentSpotExplanation = remember(currentSpot, score) {
        currentSpot?.let { explainDirectIssues(it.issues, score) }
    }
    val currentSpotAllAcknowledged = currentSpot?.issues?.isNotEmpty() == true &&
        currentSpot.issues.all { issueKey(it) in state.acknowledged }
    val toggleCurrentSpotAck: () -> Unit = {
        val spot = currentSpot
        if (spot != null) {
            val targets = if (currentSpotAllAcknowledged) {
                spot.issues
            } else {
                spot.issues.filter { issueKey(it) !in state.acknowledged }
            }
            targets.forEach(onToggleAck)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(CARD)
            .padding(10.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                DirectChip(
                    text = "整页",
                    selected = zoomMode == DirectZoomMode.WHOLE_PAGE,
                ) { zoomMode = DirectZoomMode.WHOLE_PAGE }
                DirectChip(
                    text = "按宽",
                    selected = zoomMode == DirectZoomMode.FIT_WIDTH,
                ) { zoomMode = DirectZoomMode.FIT_WIDTH }
                DirectChip(
                    text = "100%",
                    selected = zoomMode == DirectZoomMode.ACTUAL,
                ) { zoomMode = DirectZoomMode.ACTUAL }
                DirectChip(text = "−", selected = false) {
                    customScale = directClampViewScale(latestScale / 1.25f)
                    zoomMode = DirectZoomMode.CUSTOM
                }
                DirectChip(text = "＋", selected = false) {
                    customScale = directClampViewScale(latestScale * 1.25f)
                    zoomMode = DirectZoomMode.CUSTOM
                }
                Spacer(Modifier.width(6.dp))
                BasicText(
                    text = directViewScaleLabel(displayScale),
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
            }
            if (currentSpotExplanation != null) {
                Spacer(Modifier.height(5.dp))
                DirectIssueExplanationCard(
                    explanation = currentSpotExplanation,
                    acknowledged = currentSpotAllAcknowledged,
                    onToggleAcknowledged = toggleCurrentSpotAck,
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(scorePaper)
                    .onSizeChanged { viewportSize = it },
            ) {
                val shownRender = render
                if (shownRender == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        BasicText(
                            text = if (renderError != null) "这张谱暂时显示不出来，请返回再试一次" else "正在排版…",
                            style = TextStyle(fontSize = 15.sp, color = MUTED),
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                        val widthPx = (passedWidth * displayScale).toFloat()
                        val heightPx = (passedHeight * displayScale).roundToInt().coerceAtLeast(1)
                        val insetX = ((viewportSize.width - widthPx) / 2f).coerceAtLeast(0f)
                        val insetY = ((viewportSize.height - heightPx) / 2f).coerceAtLeast(0f)
                        val fit = displayScale
                        LaunchedEffect(scrollRequest, shownRender, displayScale) {
                                if (scrollRequest <= 0 || handledScrollRequest == scrollRequest) {
                                    return@LaunchedEffect
                                }
                                val anchor = shownRender.notes[focusNoteId]
                                    ?.firstOrNull { it.kind == "notehead" || it.kind == "rest" }
                                    ?: return@LaunchedEffect
                                handledScrollRequest = scrollRequest
                                withFrameNanos { }
                                val targetY = (anchor.y * fit - viewportSize.height / 2f).toInt()
                                val targetX = (anchor.x * fit - viewportSize.width / 2f).toInt()
                                scroll.animateScrollTo(targetY.coerceIn(0, scroll.maxValue))
                                hScroll.animateScrollTo(targetX.coerceIn(0, hScroll.maxValue))
                        }
                        Box(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scroll)
                                    .horizontalScroll(hScroll),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(
                                            start = with(localDensity) { insetX.toDp() },
                                            top = with(localDensity) { insetY.toDp() },
                                        )
                                        .width(with(localDensity) { widthPx.roundToInt().toDp() })
                                        .height(with(localDensity) { heightPx.toDp() }),
                                ) {
                                    val redNoteIds = remember(spots) {
                                        val set = HashSet<String>()
                                        for (spot in spots) set.addAll(spot.noteIds)
                                        set
                                    }
                                    val redMeasures = remember(spots) {
                                        val set = HashSet<Int>()
                                        for (spot in spots) for (m in spot.measures) set.add(m)
                                        set
                                    }
                                    val focusNotes = currentSpot?.noteIds ?: emptySet()
                                    val focusMeasures = currentSpot?.measures ?: emptySet()
                                    Canvas(
                                        Modifier
                                            .fillMaxSize()
                                            .pointerInput(shownRender, radiusPx, redMeasures) {
                                                val tabFretStepPx = 24.dp.toPx()
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    val scale = size.width.toFloat() /
                                                        shownRender.layout.viewport.width_px.toFloat()
                                                    val tabStringStepPx =
                                                        (LayoutRules.READING.tab_string_spacing_px * scale).toFloat()
                                                    val hit = measureErrorHit(
                                                        shownRender,
                                                        redMeasures,
                                                        down.position.x,
                                                        down.position.y,
                                                        scale,
                                                        radiusPx,
                                                    )?.let { DirectHit.MeasureError(it) } ?: hitTarget(
                                                        shownRender,
                                                        down.position.x,
                                                        down.position.y,
                                                        scale,
                                                        radiusPx,
                                                    ) ?: blankKeySignatureHit(
                                                        shownRender,
                                                        down.position.x,
                                                        down.position.y,
                                                        scale,
                                                        radiusPx,
                                                    )
                                                    // R105：音符头（音高/拍位）和六线谱数字（品/弦）都要能拖；
                                                    // 它们从按下就占住手势。调号、拍号与红线仍不拦单指滚动。
                                                    if (hit is DirectHit.Note || hit is DirectHit.Tab) down.consume()
                                                    if (hit is DirectHit.Tab) tabEditNotice = null
                                                    val downX = down.position.x
                                                    val downY = down.position.y
                                                    val touchSlop = viewConfiguration.touchSlop
                                                    var dragging = false
                                                    var mode = 0 // 0 none, 1 pitch, 2 position, 3 tab string/fret
                                                    var lastSteps = 0
                                                    var lastOnset = -1L
                                                    var lastTab: DirectTabFingering? = null
                                                    var lastLabel: String? = null
                                                    var lastGuide: Double? = null
                                                    var released = false
                                                    var pinchActive = false
                                                    var pinchReady = false
                                                    var pinchHappened = false
                                                    var pinchStartDistance = 0f
                                                    var pinchStartScale = 1f
                                                    var pinchCentroid = Offset.Zero
                                                    while (true) {
                                                        val event = awaitPointerEvent()
                                                        val pressedChanges = event.changes.filter { it.pressed }
                                                        if (pressedChanges.size >= 2) {
                                                            val distance = hypot(
                                                                (pressedChanges[0].position.x -
                                                                    pressedChanges[1].position.x).toDouble(),
                                                                (pressedChanges[0].position.y -
                                                                    pressedChanges[1].position.y).toDouble(),
                                                            ).toFloat()
                                                            val centroid = Offset(
                                                                (pressedChanges[0].position.x +
                                                                    pressedChanges[1].position.x) / 2f,
                                                                (pressedChanges[0].position.y +
                                                                    pressedChanges[1].position.y) / 2f,
                                                            )
                                                            if (!pinchActive) {
                                                                pinchActive = true
                                                                pinchHappened = true
                                                                dragging = false
                                                                mode = 0
                                                                dragPreview = null
                                                                pinchStartDistance = distance
                                                                pinchStartScale = latestScale
                                                                pinchCentroid = centroid
                                                                pinchReady = true
                                                            } else if (!pinchReady) {
                                                                // 手指从 2→1→2：重新取基线，不沿用旧距离/质心。
                                                                pinchReady = true
                                                                pinchStartDistance = distance
                                                                pinchStartScale = latestScale
                                                                pinchCentroid = centroid
                                                            } else {
                                                                if (pinchStartDistance > 0f && distance > 0f) {
                                                                    val ratio = distance / pinchStartDistance
                                                                    if (abs(ratio - 1f) > 0.001f) {
                                                                        customScale = directClampViewScale(
                                                                            pinchStartScale * ratio,
                                                                        )
                                                                        zoomMode = DirectZoomMode.CUSTOM
                                                                    }
                                                                }
                                                                // 双指平移：滚动内容跟手。
                                                                val panX = centroid.x - pinchCentroid.x
                                                                val panY = centroid.y - pinchCentroid.y
                                                                if (abs(panX) > 0.01f) {
                                                                    val target = (hScroll.value - panX)
                                                                        .roundToInt()
                                                                        .coerceIn(0, hScroll.maxValue)
                                                                    gestureScope.launch { hScroll.scrollTo(target) }
                                                                }
                                                                if (abs(panY) > 0.01f) {
                                                                    val target = (scroll.value - panY)
                                                                        .roundToInt()
                                                                        .coerceIn(0, scroll.maxValue)
                                                                    gestureScope.launch { scroll.scrollTo(target) }
                                                                }
                                                                pinchCentroid = centroid
                                                            }
                                                            event.changes.forEach { change ->
                                                                if (change.pressed) change.consume()
                                                            }
                                                            continue
                                                        }
                                                        if (pinchActive) {
                                                            event.changes.forEach { it.consume() }
                                                            pinchReady = false
                                                            if (pressedChanges.isEmpty()) {
                                                                dragPreview = null
                                                                break
                                                            }
                                                            continue
                                                        }
                                                        val change = event.changes
                                                            .firstOrNull { it.id == down.id } ?: break
                                                        if (!change.pressed) {
                                                            if (hit is DirectHit.Note || hit is DirectHit.Tab) change.consume()
                                                            released = true
                                                            break
                                                        }
                                                        val activeHit = hit
                                                        if (activeHit == null) continue
                                                        if (activeHit is DirectHit.Note || activeHit is DirectHit.Tab) change.consume()
                                                        val dx = change.position.x - downX
                                                        val dy = change.position.y - downY
                                                        if (!dragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                                                            dragging = true
                                                            mode = when (val h = activeHit) {
                                                                is DirectHit.Note ->
                                                                    if (h.glyph.isRest) 2
                                                                    else if (abs(dx) >= abs(dy)) 2 else 1
                                                                is DirectHit.Tab -> 3
                                                                else -> 0
                                                            }
                                                        }
                                                        if (dragging && mode != 0) {
                                                            val noteId = activeHit.glyph.noteId ?: continue
                                                            val scoreNow = latestScore
                                                            val eventNow = scoreEventsById(scoreNow)[noteId] ?: continue
                                                            val measureIndex = eventNow.measure_index
                                                            if (mode == 1) {
                                                                val stepPx = (LayoutRules.PAGE.space_px / 2.0 * scale).toFloat()
                                                                if (stepPx <= 0f) continue
                                                                var steps = -((dy / stepPx).roundToInt())
                                                                while (steps != 0 &&
                                                                    ProofreadingEdits.diatonicTarget(scoreNow, noteId, steps) == null
                                                                ) {
                                                                    steps -= if (steps > 0) 1 else -1
                                                                }
                                                                val target = ProofreadingEdits.diatonicTarget(scoreNow, noteId, steps)
                                                                val label = target?.name ?: eventNow.pitch_name ?: "—"
                                                                lastSteps = steps
                                                                lastLabel = label
                                                                lastGuide = null
                                                                dragPreview = DirectDrag(
                                                                    noteId = noteId,
                                                                    anchor = activeHit.glyph,
                                                                    kind = "pitch",
                                                                    label = label,
                                                                )
                                                            } else if (mode == 2) {
                                                                val range = shownRender.measures[measureIndex] ?: continue
                                                                val measure = scoreNow.measures.getOrNull(measureIndex)
                                                                    ?: continue
                                                                val width = (range.right - range.contentLeft)
                                                                if (width <= 0.0) continue
                                                                val pxPerTick = width / max(1L, measure.duration_ticks)
                                                                val raw = eventNow.onset_tick + (dx / scale) / pxPerTick
                                                                val beat = beatTicksFor(scoreNow, measureIndex)
                                                                val maxOnset = max(0L, measure.duration_ticks - eventNow.duration_tick)
                                                                // 用户定稿：吸附基础网格（十六分；三连音小节省用三连音格），
                                                                // 不吸整拍；跨小节移动第一版不做。
                                                                val targetOnset = ProofreadingEdits.snapOnsetToGrid(
                                                                    scoreNow,
                                                                    measureIndex,
                                                                    raw,
                                                                    maxOnset,
                                                                )
                                                                lastOnset = targetOnset
                                                                lastLabel = "第 ${(targetOnset / beat).toInt() + 1} 拍"
                                                                val ratio = if (measure.duration_ticks > 0) {
                                                                    targetOnset.toDouble() / measure.duration_ticks
                                                                } else {
                                                                    0.0
                                                                }
                                                                lastGuide = range.contentLeft + ratio * width
                                                                dragPreview = DirectDrag(
                                                                    noteId = noteId,
                                                                    anchor = activeHit.glyph,
                                                                    kind = "position",
                                                                    label = lastLabel ?: "—",
                                                                    guideX = lastGuide,
                                                                )
                                                            } else {
                                                                // R105：六线谱数字——左右拖改品、上下拖换弦（另一轴不动）。
                                                                val assignment = directAssignmentsByNote(shownRender.fingering)[noteId]
                                                                val baseString = assignment?.string_id ?: eventNow.string_id
                                                                val baseFret = assignment?.fret ?: eventNow.fret
                                                                if (baseString == null || baseFret == null) continue
                                                                val axis = directTabDragAxis(dx, dy)
                                                                val steps = if (axis == DirectTabDragAxis.FRET) {
                                                                    (dx / tabFretStepPx).roundToInt()
                                                                } else {
                                                                    (dy / tabStringStepPx).roundToInt()
                                                                }
                                                                val target = directTabDragTarget(
                                                                    baseString,
                                                                    baseFret,
                                                                    axis,
                                                                    steps,
                                                                )
                                                                if (target != lastTab) {
                                                                    lastTab = target
                                                                    val label =
                                                                        "${target.stringNumber} 弦 ${target.fret} 品"
                                                                    lastLabel = label
                                                                    dragPreview = DirectDrag(
                                                                        noteId = noteId,
                                                                        anchor = activeHit.glyph,
                                                                        kind = "tab",
                                                                        label = label,
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                    dragPreview = null
                                                    if (!released || pinchHappened) return@awaitEachGesture
                                                    val activeHit = hit ?: return@awaitEachGesture
                                                    val glyph = activeHit.glyph
                                                    if (!dragging) {
                                                        when (activeHit) {
                                                            is DirectHit.Note -> {
                                                                val noteId = glyph.noteId
                                                                if (noteId != null) latestTapNote(noteId, glyph.measureIndex)
                                                            }
                                                            is DirectHit.Tab -> {
                                                                val noteId = glyph.noteId
                                                                if (noteId != null) latestTapTab(noteId, glyph.measureIndex)
                                                            }
                                                            is DirectHit.SignatureHit -> {
                                                                latestTapSignature(activeHit.signature)
                                                            }
                                                            is DirectHit.MeasureError -> {
                                                                latestTapMeasureError(activeHit.measureIndex)
                                                            }
                                                        }
                                                    } else if (mode == 1) {
                                                        val noteId = glyph.noteId
                                                        if (noteId != null && lastSteps != 0) {
                                                            latestShift(noteId, lastSteps)
                                                        }
                                                    } else if (mode == 2) {
                                                        val noteId = glyph.noteId
                                                        val eventNow = latestScore.let { s ->
                                                            scoreEventsById(s)[noteId ?: ""]
                                                        }
                                                        if (noteId != null && eventNow != null &&
                                                            lastOnset >= 0 && lastOnset != eventNow.onset_tick
                                                        ) {
                                                            latestMove(noteId, lastOnset)
                                                        }
                                                    } else if (mode == 3) {
                                                        // 松手才写入：弦/品与原值不同才发一次 manual fingering，
                                                        // 现有撤销历史、校验与保存逻辑全部照旧。
                                                        val noteId = glyph.noteId
                                                        val target = lastTab
                                                        if (noteId != null && target != null) {
                                                            val scoreNow = latestScore
                                                            val eventNow = scoreEventsById(scoreNow)[noteId]
                                                            val assignment = directAssignmentsByNote(shownRender.fingering)[noteId]
                                                            val baseString = assignment?.string_id ?: eventNow?.string_id
                                                            val baseFret = assignment?.fret ?: eventNow?.fret
                                                            if (baseString != null && baseFret != null &&
                                                                (target.stringNumber != baseString || target.fret != baseFret)
                                                            ) {
                                                                latestSetManualFingering(
                                                                    noteId,
                                                                    assignment?.left_finger ?: eventNow?.left_finger,
                                                                    target.stringNumber,
                                                                    assignment?.right_finger ?: eventNow?.right_finger,
                                                                    target.fret,
                                                                )
                                                                tabEditNotice =
                                                                    "已改为 ${target.stringNumber} 弦 ${target.fret} 品"
                                                                tabEditNoticeRevision = scoreNow.score_revision + 1
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                    ) {
                                        val xform = Transform(
                                            scale_x = fit.toDouble(),
                                            scale_y = fit.toDouble(),
                                            translate_x = 0.0,
                                            translate_y = 0.0,
                                        )
                                        val target = ComposeRenderTarget(this, font)
                                        renderer.withTarget(target) {
                                            shownRender.page?.systems?.forEach { system ->
                                                renderer.draw(system, xform)
                                            }
                                        }
                                        // 只标红错处：红色描边是唯一错误提示；当前「上一处/下一处」
                                        // 指向的那一处再加粗，方便在谱面上找到它。
                                        val space = LayoutRules.PAGE.space_px.toFloat()
                                        val ringPad = 4.0f * fit
                                        for (g in shownRender.glyphs) {
                                            val noteId = g.noteId ?: continue
                                            // 音符级错误把该音的符头 / 六线谱数字标红；小节级错误
                                            // 用下面整个小节的红色方框表示，避免整小节每个音都涂红。
                                            val red = noteId in redNoteIds
                                            if (!red) continue
                                            val focused = noteId in focusNotes ||
                                                (g.measureIndex != null && g.measureIndex in focusMeasures)
                                            val left = (g.x * fit).toFloat() - ringPad
                                            val top = (g.y * fit).toFloat() - ringPad
                                            val w = (g.width * fit).toFloat() + ringPad * 2
                                            val h = (g.height * fit).toFloat() + ringPad * 2
                                            val stroke = (if (focused) 3.2f else 2.0f) * density
                                            if (g.kind == "notehead") {
                                                drawOval(
                                                    color = markRed.copy(alpha = if (focused) 0.22f else 0.12f),
                                                    topLeft = Offset(left, top),
                                                    size = Size(w, h),
                                                )
                                                drawOval(
                                                    color = markRed,
                                                    topLeft = Offset(left, top),
                                                    size = Size(w, h),
                                                    style = Stroke(width = stroke),
                                                )
                                            } else {
                                                val radius = androidx.compose.ui.geometry.CornerRadius(
                                                    (space * 0.6f * fit),
                                                    (space * 0.6f * fit),
                                                )
                                                drawRoundRect(
                                                    color = markRed.copy(alpha = if (focused) 0.22f else 0.12f),
                                                    topLeft = Offset(left, top),
                                                    size = Size(w, h),
                                                    cornerRadius = radius,
                                                )
                                                drawRoundRect(
                                                    color = markRed,
                                                    topLeft = Offset(left, top),
                                                    size = Size(w, h),
                                                    cornerRadius = radius,
                                                    style = Stroke(width = stroke),
                                                )
                                            }
                                        }
                                        // 小节级错误：只标在小节首/小节线（红色竖线 + 顶端红点），
                                        // 不再框住整小节，也不标每个音；点这条红线弹出「时值不足/超出」选项。
                                        for (measure in redMeasures) {
                                            val range = shownRender.measures[measure] ?: continue
                                            val focused = measure in focusMeasures
                                            val x = (range.left * fit).toFloat()
                                            val top = (range.systemTop * fit).toFloat()
                                            val bottom = (range.systemBottom * fit).toFloat()
                                            drawLine(
                                                color = markRed,
                                                start = Offset(x, top),
                                                end = Offset(x, bottom),
                                                strokeWidth = (if (focused) 4.6f else 3.0f) * density,
                                            )
                                            drawCircle(
                                                color = markRed,
                                                radius = (if (focused) 5.5f else 4.2f) * density,
                                                center = Offset(x, top + 2f * density),
                                            )
                                            drawLine(
                                                color = markRed,
                                                start = Offset(x, top + 2f * density),
                                                end = Offset(x + 11f * density, top + 2f * density),
                                                strokeWidth = (if (focused) 4.6f else 3.0f) * density,
                                            )
                                        }
                                        val drag = dragPreview
                                        if (drag != null) {
                                            if (drag.kind == "position") {
                                                val guide = drag.guideX
                                                val measure = drag.anchor.measureIndex
                                                    ?: events[drag.noteId]?.measure_index
                                                val range = measure?.let { shownRender.measures[it] }
                                                if (guide != null && range != null) {
                                                    drawLine(
                                                        color = accentOnPaper.copy(alpha = 0.85f),
                                                        start = Offset(
                                                            (guide * fit).toFloat(),
                                                            (range.systemTop * fit).toFloat(),
                                                        ),
                                                        end = Offset(
                                                            (guide * fit).toFloat(),
                                                            (range.systemBottom * fit).toFloat(),
                                                        ),
                                                        strokeWidth = 2f * density,
                                                        pathEffect = PathEffect.dashPathEffect(
                                                            floatArrayOf(10f * density, 8f * density),
                                                        ),
                                                    )
                                                }
                                            }
                                            val pad = 10f
                                            val left = (drag.anchor.x * fit).toFloat() - pad
                                            val top = (drag.anchor.y * fit).toFloat() - pad
                                            val w = (drag.anchor.width * fit).toFloat() + pad * 2
                                            val h = (drag.anchor.height * fit).toFloat() + pad * 2
                                            drawRoundRect(
                                                color = accentOnPaper.copy(alpha = 0.15f),
                                                topLeft = Offset(left, top),
                                                size = Size(w, h),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                            )
                                            drawRoundRect(
                                                color = accentOnPaper,
                                                topLeft = Offset(left, top),
                                                size = Size(w, h),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                                style = Stroke(width = 2.5f * density),
                                            )
                                        }
                                    }

                                    // ── 覆盖层（都在滚动内容坐标系里，随谱面滚动）──
                                    val contentWidthPx = widthPx
                                    val contentHeightPx = heightPx.toFloat()
                                    val anyPopup = durationPopupFor != null || fingerPopupFor != null ||
                                        chordPopupFor != null || signaturePopup != null || measureErrorFor != null
                                    if (anyPopup) {
                                        // 点空白处关闭弹出面板；同时挡住底层谱面的触摸。
                                        Box(
                                            Modifier
                                                .matchParentSize()
                                                .clickable { onDismissPopups() },
                                        )
                                    }
                                    val focusAnchor = focusNoteId?.let { id ->
                                        shownRender.notes[id]?.firstOrNull { it.kind == "notehead" || it.kind == "rest" }
                                            ?: shownRender.notes[id]?.firstOrNull()
                                    }
                                    val focusLabel = focusNoteId?.let { id ->
                                        val e = events[id] ?: return@let null
                                        if (e.is_grace) null else ProofreadingEdits.durationPrettyLabel(
                                            e.duration_tick,
                                            score.ticks_per_quarter,
                                        ) ?: ProofreadingEdits.durationLabel(e.duration_tick, score.ticks_per_quarter)
                                    }
                                    // 时值徽标画在音符上方，会和同一 onset 的和弦名重叠；有这个位置的
                                    // 和弦时让位给和弦名（点音符仍会打开时值/和弦弹层）。
                                    val focusHasChord = focusNoteId?.let { id ->
                                        val e = events[id] ?: return@let false
                                        score.harmonies.any {
                                            it.measure_index == e.measure_index &&
                                                it.tick_in_measure == e.onset_tick
                                        }
                                    } ?: false
                                    if (focusAnchor != null && focusLabel != null && !focusHasChord &&
                                        durationPopupFor != focusNoteId && dragPreview == null
                                    ) {
                                        AnchoredFloating(
                                            anchorX = ((focusAnchor.x + focusAnchor.width / 2.0) * fit).toFloat(),
                                            anchorTop = (focusAnchor.y * fit).toFloat(),
                                            anchorBottom = ((focusAnchor.y + focusAnchor.height) * fit).toFloat(),
                                            preferAbove = true,
                                            contentWidthPx = contentWidthPx,
                                            contentHeightPx = contentHeightPx,
                                            key = "dur-badge:$focusNoteId:$focusLabel",
                                        ) {
                                            BasicText(
                                                text = focusLabel,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(ACCENT)
                                                    .clickable { onOpenDurationPopup(focusNoteId) }
                                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                                style = TextStyle(
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ON_ACCENT,
                                                ),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    val drag = dragPreview
                                    if (drag != null) {
                                        AnchoredFloating(
                                            anchorX = ((drag.anchor.x + drag.anchor.width / 2.0) * fit).toFloat(),
                                            anchorTop = (drag.anchor.y * fit).toFloat(),
                                            anchorBottom = ((drag.anchor.y + drag.anchor.height) * fit).toFloat(),
                                            preferAbove = true,
                                            contentWidthPx = contentWidthPx,
                                            contentHeightPx = contentHeightPx,
                                            key = "drag:${drag.kind}:${drag.label}",
                                        ) {
                                            BasicText(
                                                text = drag.label,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(ACCENT)
                                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                                style = TextStyle(
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ON_ACCENT,
                                                ),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    // 时值弹出面板
                                    val durNoteId = durationPopupFor
                                    val durEvent = durNoteId?.let { events[it] }
                                    val durAnchor = durNoteId?.let { id ->
                                        shownRender.notes[id]?.firstOrNull { it.kind == "notehead" || it.kind == "rest" }
                                            ?: shownRender.notes[id]?.firstOrNull()
                                    }
                                    if (durNoteId != null && durEvent != null && durAnchor != null && !durEvent.is_grace) {
                                        AnchoredFloating(
                                            anchorX = ((durAnchor.x + durAnchor.width / 2.0) * fit).toFloat(),
                                            anchorTop = (durAnchor.y * fit).toFloat(),
                                            anchorBottom = ((durAnchor.y + durAnchor.height) * fit).toFloat(),
                                            preferAbove = true,
                                            contentWidthPx = contentWidthPx,
                                            contentHeightPx = contentHeightPx,
                                            key = "dur-popup:$durNoteId",
                                        ) {
                                            val tpq = score.ticks_per_quarter
                                            val state = ProofreadingEdits.durationEditState(durEvent.duration_tick, tpq)
                                            PopupCard(title = "时值 · 点选即改") {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    for (choice in ProofreadingEdits.durationBaseChoices(tpq)) {
                                                        DirectChip(
                                                            text = choice.label,
                                                            selected = state?.baseTicks == choice.ticks &&
                                                                state.dotted == false && state.triplet == false,
                                                        ) {
                                                            onSetNoteDuration(durNoteId, choice.ticks)
                                                            onDismissPopups()
                                                        }
                                                    }
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    DirectChip(
                                                        text = "附点",
                                                        selected = state?.dotted == true,
                                                        enabled = ProofreadingEdits.dottedDuration(
                                                            durEvent.duration_tick,
                                                            tpq,
                                                        ) != null,
                                                    ) {
                                                        ProofreadingEdits.dottedDuration(durEvent.duration_tick, tpq)
                                                            ?.let { onSetNoteDuration(durNoteId, it) }
                                                        onDismissPopups()
                                                    }
                                                    DirectChip(
                                                        text = "三连音",
                                                        selected = state?.triplet == true,
                                                        enabled = ProofreadingEdits.tripletDurationOf(
                                                            durEvent.duration_tick,
                                                            tpq,
                                                        ) != null,
                                                    ) {
                                                        ProofreadingEdits.tripletDurationOf(durEvent.duration_tick, tpq)
                                                            ?.let { onSetNoteDuration(durNoteId, it) }
                                                        onDismissPopups()
                                                    }
                                                }
                                                val chordHere = ProofreadingEdits.harmonyAt(
                                                    score,
                                                    durEvent.measure_index,
                                                    durEvent.onset_tick,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    BasicText(
                                                        text = "和弦",
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                        modifier = Modifier.width(34.dp),
                                                    )
                                                    DirectChip(
                                                        text = chordHere?.let { "改和弦（${it.text}）" } ?: "添加和弦",
                                                        selected = false,
                                                    ) { onOpenChordPopup(durNoteId) }
                                                }
                                                if (!durEvent.is_rest && !durEvent.is_grace) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        BasicText(
                                                            text = "指法",
                                                            style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                            modifier = Modifier.width(34.dp),
                                                        )
                                                        DirectChip(
                                                            text = "改指法…",
                                                            selected = false,
                                                        ) {
                                                            onTapTab(durNoteId, durEvent.measure_index)
                                                        }
                                                    }
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    BasicText(
                                                        text = "其他",
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                        modifier = Modifier.width(34.dp),
                                                    )
                                                    DirectChip(
                                                        text = "更多修改…",
                                                        selected = false,
                                                    ) { onOpenActions(durNoteId) }
                                                }
                                            }
                                        }
                                    }
                                    // 指法弹出面板（六线谱上点一下）
                                    val fingerNoteId = fingerPopupFor
                                    val fingerEvent = fingerNoteId?.let { events[it] }
                                    val fingerAnchor = fingerNoteId?.let { id ->
                                        shownRender.notes[id]?.firstOrNull {
                                            it.kind == "fret_number" || it.kind == "left_finger" || it.kind == "right_finger"
                                        } ?: shownRender.notes[id]?.firstOrNull()
                                    }
                                    if (fingerNoteId != null && fingerEvent != null && fingerAnchor != null &&
                                        !fingerEvent.is_rest && !fingerEvent.is_grace
                                    ) {
                                        AnchoredFloating(
                                            anchorX = ((fingerAnchor.x + fingerAnchor.width / 2.0) * fit).toFloat(),
                                            anchorTop = (fingerAnchor.y * fit).toFloat(),
                                            anchorBottom = ((fingerAnchor.y + fingerAnchor.height) * fit).toFloat(),
                                            preferAbove = true,
                                            contentWidthPx = contentWidthPx,
                                            contentHeightPx = contentHeightPx,
                                            key = "finger-popup:$fingerNoteId",
                                        ) {
                                            val assignment = directAssignmentsByNote(shownRender.fingering)[fingerNoteId]
                                            val effectiveString = assignment?.string_id ?: fingerEvent.string_id
                                            val effectiveFret = assignment?.fret ?: fingerEvent.fret
                                            val effectiveLeft = assignment?.left_finger ?: fingerEvent.left_finger
                                            val effectiveRight = assignment?.right_finger ?: fingerEvent.right_finger
                                            PopupCard(title = "指法") {
                                                BasicText(
                                                    text = "在六线谱数字上：左右拖改品，上下拖换弦。这里只点选左右手。",
                                                    style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                                                )
                                                BasicText(
                                                    text = "当前 ${effectiveString ?: "—"} 弦 ${effectiveFret ?: "—"} 品",
                                                    style = TextStyle(
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = SOFT_FG,
                                                    ),
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    BasicText(
                                                        text = "左手",
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                        modifier = Modifier.width(34.dp),
                                                    )
                                                    val openString = effectiveFret == 0
                                                    val leftLabels = listOf("①", "②", "③", "④")
                                                    for ((index, label) in leftLabels.withIndex()) {
                                                        DirectChip(
                                                            text = label,
                                                            selected = effectiveLeft == index + 1,
                                                            enabled = !openString,
                                                        ) {
                                                            onSetManualFingering(
                                                                fingerNoteId,
                                                                index + 1,
                                                                effectiveString,
                                                                effectiveRight,
                                                                effectiveFret,
                                                            )
                                                        }
                                                    }
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    BasicText(
                                                        text = "右手",
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                        modifier = Modifier.width(34.dp),
                                                    )
                                                    for (letter in listOf("p", "i", "m", "a")) {
                                                        DirectChip(
                                                            text = letter,
                                                            selected = effectiveRight == letter,
                                                        ) {
                                                            onSetManualFingering(
                                                                fingerNoteId,
                                                                effectiveLeft,
                                                                effectiveString,
                                                                letter,
                                                                effectiveFret,
                                                            )
                                                        }
                                                    }
                                                }
                                                if (effectiveFret == 0) {
                                                    BasicText(
                                                        text = "空弦没有左手手指；左右拖改品后可点 ①②③④。",
                                                        style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                                                    )
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    BasicText(
                                                        text = "其他",
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                        modifier = Modifier.width(34.dp),
                                                    )
                                                    DirectChip(
                                                        text = "更多修改…",
                                                        selected = false,
                                                    ) { onOpenActions(fingerNoteId) }
                                                }
                                            }
                                        }
                                    }
                                    // 和弦名弹出面板（从时值弹层的「添加和弦/改和弦」进入）
                                    val chordNoteId = chordPopupFor
                                    val chordEvent = chordNoteId?.let { events[it] }
                                    val chordAnchor = chordNoteId?.let { id ->
                                        shownRender.notes[id]?.firstOrNull { it.kind == "notehead" || it.kind == "rest" }
                                            ?: shownRender.notes[id]?.firstOrNull()
                                    }
                                    if (chordNoteId != null && chordEvent != null && chordAnchor != null &&
                                        !chordEvent.is_grace
                                    ) {
                                        AnchoredFloating(
                                            anchorX = ((chordAnchor.x + chordAnchor.width / 2.0) * fit).toFloat(),
                                            anchorTop = (chordAnchor.y * fit).toFloat(),
                                            anchorBottom = ((chordAnchor.y + chordAnchor.height) * fit).toFloat(),
                                            preferAbove = true,
                                            contentWidthPx = contentWidthPx,
                                            contentHeightPx = contentHeightPx,
                                            key = "chord-popup:$chordNoteId",
                                        ) {
                                            DirectChordPopup(
                                                score = score,
                                                event = chordEvent,
                                                onSetHarmony = onSetHarmony,
                                                onDeleteHarmony = onDeleteHarmony,
                                                onDismiss = onDismissPopups,
                                            )
                                        }
                                    }
                                    // 小节级时值错误：点小节线/小节首，给出「时值不足/超出」与处理选项。
                                    val meMeasure = measureErrorFor
                                    if (meMeasure != null) {
                                        val range = shownRender.measures[meMeasure]
                                        val m = score.measures.getOrNull(meMeasure)
                                        if (range != null && m != null) {
                                            val tpq = score.ticks_per_quarter.toLong()
                                            val sig = ProofreadingEdits.effectiveTimeSignature(score, meMeasure)
                                            val nominal = sig?.let { tpq * 4L * it.beats / it.beat_type } ?: m.duration_ticks
                                            val actual = m.duration_ticks
                                            val short = actual < nominal
                                            val long = actual > nominal
                                            val canFill = short && ProofreadingEdits.fillMeasureGapWithRest(score, meMeasure) != null
                                            val number = m.number.ifBlank { (meMeasure + 1).toString() }
                                            AnchoredFloating(
                                                anchorX = (range.left * fit).toFloat() + with(localDensity) { 18.dp.toPx() },
                                                anchorTop = (range.systemTop * fit).toFloat(),
                                                anchorBottom = (range.systemTop * fit).toFloat(),
                                                preferAbove = false,
                                                contentWidthPx = contentWidthPx,
                                                contentHeightPx = contentHeightPx,
                                                key = "measure-error:$meMeasure:$actual:$nominal",
                                            ) {
                                                PopupCard(
                                                    title = "小节 $number · " + when {
                                                        short -> "时值不足"
                                                        long -> "时值超出"
                                                        else -> "小节错误"
                                                    },
                                                ) {
                                                    BasicText(
                                                        text = directMeasureDurationText(score, meMeasure, actual, nominal),
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                    )
                                                    if (short) {
                                                        DirectChip(
                                                            text = if (canFill) "补上休止符" else "补上休止符（无法一次填满余下的拍子）",
                                                            selected = false,
                                                            enabled = canFill,
                                                        ) {
                                                            onFillMeasureGap(meMeasure)
                                                            onDismissPopups()
                                                        }
                                                    }
                                                    BasicText(
                                                        text = "改拍号",
                                                        style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                                                    )
                                                    val current = ProofreadingEdits.effectiveTimeSignature(score, meMeasure)
                                                    for (row in ProofreadingEdits.timeSignatureChoices().chunked(5)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            for (choice in row) {
                                                                DirectChip(
                                                                    text = choice.label,
                                                                    selected = current?.beats == choice.beats &&
                                                                        current.beat_type == choice.beatType,
                                                                ) {
                                                                    onSetTimeSignature(meMeasure, choice.beats, choice.beatType)
                                                                    onDismissPopups()
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // 调号/拍号弹出面板（点谱首符号）
                                    val sigPopup = signaturePopup
                                    if (sigPopup != null) {
                                        val glyph = shownRender.signatures.firstOrNull {
                                            it.kind == sigPopup.kind && it.measureIndex == sigPopup.measureIndex
                                        }?.glyph ?: sigPopup.fallbackGlyph
                                        AnchoredFloating(
                                            anchorX = ((glyph.x + glyph.width / 2.0) * fit).toFloat(),
                                            anchorTop = (glyph.y * fit).toFloat(),
                                            anchorBottom = ((glyph.y + glyph.height) * fit).toFloat(),
                                            preferAbove = false,
                                            contentWidthPx = contentWidthPx,
                                            contentHeightPx = contentHeightPx,
                                            key = "sig-popup:${sigPopup.kind}:${sigPopup.measureIndex}",
                                        ) {
                                            if (sigPopup.kind == "key_signature") {
                                                val currentFifths = ProofreadingEdits
                                                    .effectiveKeySignature(score, sigPopup.measureIndex)?.fifths ?: 0
                                                PopupCard(title = "调号 / 拍号") {
                                                    for (row in ProofreadingEdits.keySignatureChoices().chunked(4)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            for (choice in row) {
                                                                DirectChip(
                                                                    text = choice.label,
                                                                    selected = currentFifths == choice.fifths,
                                                                ) {
                                                                    onSetKeySignature(sigPopup.measureIndex, choice.fifths)
                                                                    onDismissPopups()
                                                                }
                                                            }
                                                        }
                                                    }
                                                    BasicText(
                                                        text = "拍号",
                                                        style = TextStyle(
                                                            fontSize = 12.sp,
                                                            color = HINT_COLOR,
                                                            fontWeight = FontWeight.SemiBold,
                                                        ),
                                                    )
                                                    val currentTime = ProofreadingEdits
                                                        .effectiveTimeSignature(score, sigPopup.measureIndex)
                                                    for (row in ProofreadingEdits.timeSignatureChoices().chunked(5)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            for (choice in row) {
                                                                DirectChip(
                                                                    text = choice.label,
                                                                    selected = currentTime?.beats == choice.beats &&
                                                                        currentTime.beat_type == choice.beatType,
                                                                ) {
                                                                    onSetTimeSignature(
                                                                        sigPopup.measureIndex,
                                                                        choice.beats,
                                                                        choice.beatType,
                                                                    )
                                                                    onDismissPopups()
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                val current = ProofreadingEdits
                                                    .effectiveTimeSignature(score, sigPopup.measureIndex)
                                                PopupCard(title = "拍号") {
                                                    for (row in ProofreadingEdits.timeSignatureChoices().chunked(5)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            for (choice in row) {
                                                                DirectChip(
                                                                    text = choice.label,
                                                                    selected = current?.beats == choice.beats &&
                                                                        current.beat_type == choice.beatType,
                                                                ) {
                                                                    onSetTimeSignature(
                                                                        sigPopup.measureIndex,
                                                                        choice.beats,
                                                                        choice.beatType,
                                                                    )
                                                                    onDismissPopups()
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (onShowOriginal != null) {
                            BasicText(
                                text = "原谱 ›",
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SOFT_BG)
                                    .clickable(onClick = onShowOriginal)
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SOFT_FG),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (updating) {
                    BasicText(
                        text = "正在更新谱面…",
                        style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                        maxLines = 1,
                    )
                }
                if (tabEditNotice != null && tabEditNoticeRevision == score.score_revision) {
                    BasicText(
                        text = tabEditNotice ?: "",
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SOFT_FG),
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Spacer(Modifier.weight(1f))
                BasicText(
                    text = "点音符改时值 · 音符上下拖音高 / 左右拖拍位 · 六线谱数字左右拖改品 / 上下拖换弦 · 点数字改左右手",
                    style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 校对页人工输入和弦名（契约 1.3.0）的弹出面板。
 *
 * 根音 / 升降 / 性质 / 低音都点选，不弹系统键盘；写入位置是小节 + 选中音的 onset。
 * 和弦名文本走 [HarmonyText] 的同一份规则（与 MusicXML `<harmony>` 导入一致）。
 * 同一位置已有和弦时「写入」覆盖它，「删除」移除该位置的全部和弦标记。
 */
@Composable
private fun DirectChordPopup(
    score: Score,
    event: Event,
    onSetHarmony: (Int, Long, HarmonyMark) -> Unit,
    onDeleteHarmony: (Int, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val existing = ProofreadingEdits.harmonyAt(score, event.measure_index, event.onset_tick)
    val existingKey = existing?.let {
        listOf(
            it.root_step.wire, it.root_alter.toString(), it.kind, it.kind_text.orEmpty(),
            it.bass_step?.wire.orEmpty(), it.bass_alter?.toString().orEmpty(),
        ).joinToString("|")
    } ?: "none"
    var root by remember(existingKey) { mutableStateOf(existing?.root_step ?: PitchStep.C) }
    var rootAlter by remember(existingKey) { mutableStateOf(existing?.root_alter ?: 0) }
    var kind by remember(existingKey) { mutableStateOf(existing?.kind ?: "major") }
    var kindText by remember(existingKey) { mutableStateOf(existing?.kind_text) }
    var bass by remember(existingKey) { mutableStateOf(existing?.bass_step) }
    var bassAlter by remember(existingKey) { mutableStateOf(existing?.bass_alter ?: 0) }

    val baseKinds = listOf(
        "major" to "大三",
        "minor" to "m",
        "dominant" to "7",
        "major-seventh" to "maj7",
        "minor-seventh" to "m7",
        "half-diminished" to "m7b5",
        "diminished" to "dim",
        "augmented" to "aug",
        "suspended-fourth" to "sus4",
        "major-sixth" to "6",
        "dominant-ninth" to "9",
        "minor-ninth" to "m9",
    )
    val kindChoices = if (baseKinds.any { it.first == kind }) {
        baseKinds
    } else {
        baseKinds + (
            kind to (
                existing?.kind_text?.takeIf { it.isNotBlank() }
                    ?: HarmonyText.kindSuffix(kind).ifEmpty { kind }
                )
            )
    }
    val preview = HarmonyText.format(
        rootStep = root,
        rootAlter = rootAlter,
        kind = kind,
        kindText = kindText?.trim()?.takeIf { it.isNotEmpty() },
        bassStep = bass,
        bassAlter = bass?.let { bassAlter },
    )
    val accidentals = listOf(-2 to "♭♭", -1 to "♭", 0 to "♮", 1 to "♯", 2 to "♯♯")

    PopupCard(title = "和弦 · 根音 / 性质 / 低音") {
        BasicText(
            text = "当前：" + (existing?.text ?: "无") + " · 写入后：" + preview,
            style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
            maxLines = 1,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "根音",
                style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                modifier = Modifier.width(42.dp),
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (step in PitchStep.values()) {
                    DirectChip(text = step.wire, selected = root == step) { root = step }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "升降",
                style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                modifier = Modifier.width(42.dp),
            )
            for ((alter, label) in accidentals) {
                DirectChip(text = label, selected = rootAlter == alter) { rootAlter = alter }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "性质",
                style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                modifier = Modifier.width(42.dp),
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for ((value, label) in kindChoices) {
                    DirectChip(text = label, selected = kind == value) {
                        kind = value
                        kindText = null
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "低音",
                style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                modifier = Modifier.width(42.dp),
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DirectChip(text = "无", selected = bass == null) {
                    bass = null
                    bassAlter = 0
                }
                for (step in PitchStep.values()) {
                    DirectChip(text = step.wire, selected = bass == step) {
                        bass = step
                        bassAlter = 0
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "低音升降",
                style = TextStyle(fontSize = 12.sp, color = HINT_COLOR),
                modifier = Modifier.width(42.dp),
            )
            for ((alter, label) in accidentals) {
                DirectChip(
                    text = label,
                    selected = bass != null && bassAlter == alter,
                    enabled = bass != null,
                ) { bassAlter = alter }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DirectChip(text = "写入", selected = false) {
                onSetHarmony(
                    event.measure_index,
                    event.onset_tick,
                    HarmonyMark(
                        measure_index = event.measure_index,
                        tick_in_measure = event.onset_tick,
                        text = preview,
                        root_step = root,
                        root_alter = rootAlter,
                        kind = kind,
                        kind_text = kindText?.trim()?.takeIf { it.isNotEmpty() },
                        bass_step = bass,
                        bass_alter = bass?.let { bassAlter },
                    ),
                )
                onDismiss()
            }
            DirectChip(text = "删除", selected = false, enabled = existing != null) {
                onDeleteHarmony(event.measure_index, event.onset_tick)
                onDismiss()
            }
            DirectChip(text = "取消", selected = false) { onDismiss() }
        }
        BasicText(
            text = "和弦会记在选中的这一拍；同一拍只保留一个和弦。",
            style = TextStyle(fontSize = 11.sp, color = HINT_COLOR),
        )
    }
}

@Composable
private fun PopupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .clickable(enabled = true, onClick = {})
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = title,
            style = TextStyle(fontSize = 12.sp, color = HINT_COLOR, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
        content()
    }
}

@Composable
private fun AnchoredFloating(
    anchorX: Float,
    anchorTop: Float,
    anchorBottom: Float,
    preferAbove: Boolean,
    contentWidthPx: Float,
    contentHeightPx: Float,
    key: Any?,
    content: @Composable () -> Unit,
) {
    var size by remember(key) { mutableStateOf(IntSize.Zero) }
    val maxX = (contentWidthPx - size.width - 4f).coerceAtLeast(4f)
    val x = (anchorX - size.width / 2f).coerceIn(4f, maxX)
    var y = if (preferAbove) anchorTop - size.height - 8f else anchorBottom + 8f
    if (preferAbove && y < 4f) y = anchorBottom + 8f
    if (!preferAbove && y + size.height > contentHeightPx - 4f) y = anchorTop - size.height - 8f
    val maxY = (contentHeightPx - size.height - 4f).coerceAtLeast(4f)
    val clampedY = y.coerceIn(4f, maxY)
    Box(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), clampedY.roundToInt()) }
            .onSizeChanged { size = it }
            .alpha(if (size == IntSize.Zero) 0f else 1f),
    ) {
        content()
    }
}
