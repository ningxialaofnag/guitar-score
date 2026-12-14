package com.guitarscore.app.telemetry

import kotlin.math.ceil

/**
 * 从事件队列聚合出的六项指标（T-0602，口径以 docs/handoff/telemetry.md 为准）：
 *
 * | 指标 | 事件 | 口径 |
 * |---|---|---|
 * | 打开谱面成功率 | score_open | ok=true / 全部 |
 * | 指法求解耗时分布 | fingering_solve | duration_ms 的桶 + p50/p90 |
 * | 手动修改率 | fingering_edit | 每个 score_session 最后一次 edited_notes / 该 session 的 assignment_count |
 * | 录音校对完成率 | practice_start / practice_finish | finish 数 / start 数 |
 * | 忽略误报率 | practice_finish | ignored_errors / (ignored_errors + wrong_notes + missed_notes) |
 * | 崩溃机型分布 | crash | 按 device_model 计数（另有崩溃符号分布） |
 *
 * 输入是事件流（按发生顺序），不依赖存储实现；坏事件（缺字段/非数字）按 0 处理而不是崩。
 */
data class ScoreOpenMetrics(
    val attempts: Int,
    val successes: Int,
    val successRate: Double,
    val failuresByError: Map<String, Int>,
    val medianDurationMs: Double?,
)

data class SolveMetrics(
    val solves: Int,
    val medianMs: Double?,
    val p90Ms: Double?,
    val maxMs: Double?,
    /** 桶键：`0-99`、`100-299`、`300-999`、`1000+`（毫秒，左闭右开）。 */
    val buckets: Map<String, Int>,
)

data class ManualEditMetrics(
    val sessions: Int,
    val assignmentTotal: Int,
    val editedNotesTotal: Int,
    val editRate: Double,
)

data class PracticeCompletionMetrics(
    val started: Int,
    val finished: Int,
    val completionRate: Double,
)

data class IgnoreMetrics(
    val ignoredErrors: Int,
    val wrongNotes: Int,
    val missedNotes: Int,
    /** 忽略误报率 = ignored / (ignored + wrong + missed)；分母为 0 时为 0。 */
    val rate: Double,
)

data class CrashModelCount(val model: String, val crashes: Int)

data class TelemetryMetricsSnapshot(
    val eventCount: Int,
    val scoreOpen: ScoreOpenMetrics,
    val solve: SolveMetrics,
    val manualEdit: ManualEditMetrics,
    val practiceCompletion: PracticeCompletionMetrics,
    val ignore: IgnoreMetrics,
    val crashModels: List<CrashModelCount>,
    val crashSymbols: List<CrashSymbolCount>,
)

data class CrashSymbolCount(val symbol: String, val crashes: Int)

object TelemetryMetrics {

    const val BUCKET_0_99: String = "0-99"
    const val BUCKET_100_299: String = "100-299"
    const val BUCKET_300_999: String = "300-999"
    const val BUCKET_1000_PLUS: String = "1000+"

    fun fromEvents(events: List<TelemetryEvent>): TelemetryMetricsSnapshot {
        val scoreOpens = events.filter { it.name == TelemetryEventType.SCORE_OPEN.wire }
        val solves = events.filter { it.name == TelemetryEventType.FINGERING_SOLVE.wire }
        val edits = events.filter { it.name == TelemetryEventType.FINGERING_EDIT.wire }
        val starts = events.count { it.name == TelemetryEventType.PRACTICE_START.wire }
        val finishes = events.filter { it.name == TelemetryEventType.PRACTICE_FINISH.wire }
        val crashes = events.filter { it.name == TelemetryEventType.CRASH.wire }

        return TelemetryMetricsSnapshot(
            eventCount = events.size,
            scoreOpen = scoreOpenMetrics(scoreOpens),
            solve = solveMetrics(solves),
            manualEdit = manualEditMetrics(solves, edits),
            practiceCompletion = PracticeCompletionMetrics(
                started = starts,
                finished = finishes.size,
                completionRate = ratio(finishes.size, starts),
            ),
            ignore = ignoreMetrics(finishes),
            crashModels = crashes
                .groupingBy { it.fields[FIELD_MODEL].orEmpty().ifEmpty { "unknown" } }
                .eachCount()
                .map { (model, count) -> CrashModelCount(model, count) }
                .sortedWith(compareByDescending<CrashModelCount> { it.crashes }.thenBy { it.model }),
            crashSymbols = crashes
                .groupingBy { it.fields["symbol"].orEmpty().ifEmpty { "unknown" } }
                .eachCount()
                .map { (symbol, count) -> CrashSymbolCount(symbol, count) }
                .sortedWith(compareByDescending<CrashSymbolCount> { it.crashes }.thenBy { it.symbol }),
        )
    }

    /** 把聚合结果渲染成人能读的文本（导出/自检用）。 */
    fun render(snapshot: TelemetryMetricsSnapshot): String = buildString {
        val s = snapshot
        appendLine("事件总数：${s.eventCount}")
        appendLine("打开谱面成功率：${pct(s.scoreOpen.successRate)}（${s.scoreOpen.successes}/${s.scoreOpen.attempts}）")
        if (s.scoreOpen.failuresByError.isNotEmpty()) {
            appendLine("  失败原因：${s.scoreOpen.failuresByError.entries.joinToString { "${it.key}×${it.value}" }}")
        }
        appendLine(
            "指法求解耗时：n=${s.solve.solves} p50=${fmtMs(s.solve.medianMs)} p90=${fmtMs(s.solve.p90Ms)} " +
                "max=${fmtMs(s.solve.maxMs)} 分布=${s.solve.buckets.entries.joinToString { "${it.key}:${it.value}" }}",
        )
        appendLine(
            "手动修改率：${pct(s.manualEdit.editRate)}（${s.manualEdit.editedNotesTotal} 音 / " +
                "${s.manualEdit.assignmentTotal} 音，${s.manualEdit.sessions} 个曲目会话）",
        )
        appendLine(
            "录音校对完成率：${pct(s.practiceCompletion.completionRate)}（" +
                "${s.practiceCompletion.finished}/${s.practiceCompletion.started}）",
        )
        append(
            "忽略误报率：${pct(s.ignore.rate)}（忽略 ${s.ignore.ignoredErrors} / 错 ${s.ignore.wrongNotes} / " +
                "漏 ${s.ignore.missedNotes}）",
        )
        if (s.crashModels.isNotEmpty()) {
            appendLine()
            append("崩溃机型分布：${s.crashModels.joinToString { "${it.model}×${it.crashes}" }}")
            appendLine()
            append("崩溃符号分布：${s.crashSymbols.joinToString { "${it.symbol}×${it.crashes}" }}")
        }
    }

    private fun scoreOpenMetrics(events: List<TelemetryEvent>): ScoreOpenMetrics {
        val successes = events.count { it.fields["ok"] == "true" }
        val failures = events.filter { it.fields["ok"] != "true" }
        val failuresByError = failures
            .groupingBy { it.fields["error_kind"] ?: "unknown" }
            .eachCount()
            .entries
            .sortedBy { it.key }
            .associate { it.key to it.value }
        val durations = events.mapNotNull { it.fields["duration_ms"]?.toDoubleOrNull() }.sorted()
        return ScoreOpenMetrics(
            attempts = events.size,
            successes = successes,
            successRate = ratio(successes, events.size),
            failuresByError = failuresByError,
            medianDurationMs = percentile(durations, 0.5),
        )
    }

    private fun solveMetrics(events: List<TelemetryEvent>): SolveMetrics {
        val durations = events.mapNotNull { it.fields["duration_ms"]?.toDoubleOrNull() }.sorted()
        val buckets = linkedMapOf(
            BUCKET_0_99 to 0,
            BUCKET_100_299 to 0,
            BUCKET_300_999 to 0,
            BUCKET_1000_PLUS to 0,
        )
        for (ms in durations) {
            val key = when {
                ms < 100.0 -> BUCKET_0_99
                ms < 300.0 -> BUCKET_100_299
                ms < 1000.0 -> BUCKET_300_999
                else -> BUCKET_1000_PLUS
            }
            buckets[key] = buckets.getValue(key) + 1
        }
        return SolveMetrics(
            solves = events.size,
            medianMs = percentile(durations, 0.5),
            p90Ms = percentile(durations, 0.9),
            maxMs = durations.lastOrNull(),
            buckets = buckets,
        )
    }

    private fun manualEditMetrics(
        solves: List<TelemetryEvent>,
        edits: List<TelemetryEvent>,
    ): ManualEditMetrics {
        // 分母：每个曲目会话的指法条数（来自 fingering_solve.assignment_count）。
        val assignmentBySession = LinkedHashMap<String, Int>()
        for (event in solves) {
            val session = event.fields["score_session"] ?: continue
            assignmentBySession[session] = intField(event, "assignment_count")
        }
        // 分子：每个会话「最后一次」编辑动作记录的 edited_notes（解锁会让它下降，取最后状态）。
        val editedBySession = LinkedHashMap<String, Int>()
        for (event in edits) {
            val session = event.fields["score_session"] ?: continue
            editedBySession[session] = intField(event, "edited_notes")
        }
        val sessions = assignmentBySession.size
        val assignmentTotal = assignmentBySession.values.sum()
        val editedTotal = assignmentBySession.keys.sumOf { editedBySession[it] ?: 0 }
        return ManualEditMetrics(
            sessions = sessions,
            assignmentTotal = assignmentTotal,
            editedNotesTotal = editedTotal,
            editRate = ratio(editedTotal, assignmentTotal),
        )
    }

    private fun ignoreMetrics(finishes: List<TelemetryEvent>): IgnoreMetrics {
        var ignored = 0
        var wrong = 0
        var missed = 0
        for (event in finishes) {
            ignored += intField(event, "ignored_errors")
            wrong += intField(event, "wrong_notes")
            missed += intField(event, "missed_notes")
        }
        return IgnoreMetrics(
            ignoredErrors = ignored,
            wrongNotes = wrong,
            missedNotes = missed,
            rate = ratio(ignored, ignored + wrong + missed),
        )
    }

    private fun intField(event: TelemetryEvent, key: String): Int =
        event.fields[key]?.toIntOrNull() ?: 0

    private fun ratio(numerator: Int, denominator: Int): Double =
        if (denominator <= 0) 0.0 else numerator.toDouble() / denominator.toDouble()

    /** 最近秩百分位：升序数组取 ceil(p*n)-1 位置的元素；空数组返回 null。 */
    private fun percentile(sorted: List<Double>, p: Double): Double? {
        if (sorted.isEmpty()) return null
        val rank = ceil(p * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    private fun pct(value: Double): String {
        val scaled = (value * 1000.0).toLong()
        return "${scaled / 10}.${scaled % 10}%"
    }

    private fun fmtMs(value: Double?): String = value?.let { "${it.toLong()}ms" } ?: "—"

    private const val FIELD_MODEL: String = TelemetryRecorder.FIELD_DEVICE_MODEL
}
