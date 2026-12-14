package com.guitarscore.app.telemetry

import kotlin.math.roundToLong

/**
 * 事件采集器：开关 → 组装字段 → 追加 JSONL → 超限裁剪。
 *
 * 线程约定：所有调用都在主线程（或 Compose 协程回到主线程后）发生；崩溃恢复在应用启动时
 * 跑一次。因此没有加锁——平台侧 sink 不承诺并发安全。
 *
 * 所有 public 方法都不抛异常：sink 失败只让本次返回 false，不能把主流程带崩。
 */
class TelemetryRecorder(
    private val sink: TelemetrySink,
    private val settings: TelemetrySettings,
    private val device: DeviceInfo,
    private val clock: () -> Long,
    private val maxEvents: Int = DEFAULT_MAX_EVENTS,
) {
    init {
        require(maxEvents >= 1) { "maxEvents 必须 >= 1，实际 $maxEvents" }
    }

    fun isEnabled(): Boolean = settings.isEnabled()

    /**
     * 切换开关。关闭时清空尚未上报的本地队列（「关了就别再留着」），再落设置；
     * 开启后从下一条事件开始采集。
     */
    fun setEnabled(enabled: Boolean) {
        if (!enabled) runCatching { sink.clear() }
        runCatching { settings.setEnabled(enabled) }
    }

    /** 追加一条事件。开关关闭或写入失败返回 false。 */
    fun record(type: TelemetryEventType, fields: Map<String, String> = emptyMap()): Boolean {
        if (!settings.isEnabled()) return false
        val merged = LinkedHashMap<String, String>(fields.size + 3)
        merged.putAll(fields)
        merged[FIELD_DEVICE_MODEL] = device.model
        merged[FIELD_OS_VERSION] = device.osVersion
        merged[FIELD_APP_VERSION] = device.appVersion
        val event = TelemetryEvent(type.wire, clock(), merged)
        val appended = runCatching { sink.append(TelemetryCodec.encode(event)) }.getOrDefault(false)
        if (appended) trim()
        return appended
    }

    // ── 埋点表里的六个事件（字段名与 docs/handoff/telemetry.md 一一对应） ──────────

    /** 打开谱面：成功/失败都记；失败带 [errorKind]（异常类名或资源缺失码，不含文件名）。 */
    fun recordScoreOpen(
        ok: Boolean,
        durationMs: Double,
        noteCount: Int,
        scoreSession: String,
        errorKind: String? = null,
    ): Boolean {
        val fields = LinkedHashMap<String, String>()
        fields["ok"] = ok.toString()
        fields["duration_ms"] = ms(durationMs)
        fields["note_count"] = noteCount.toString()
        fields["score_session"] = scoreSession
        if (errorKind != null) fields["error_kind"] = errorKind.take(MAX_TEXT)
        return record(TelemetryEventType.SCORE_OPEN, fields)
    }

    /** 指法求解：耗时分布、候选数、事件数/指法条数、算法版本（复现问题用）。 */
    fun recordFingeringSolve(
        durationMs: Double,
        eventCount: Int,
        assignmentCount: Int,
        candidateCount: Int,
        algoVersion: String,
        scoreSession: String,
    ): Boolean {
        return record(
            TelemetryEventType.FINGERING_SOLVE,
            linkedMapOf(
                "duration_ms" to ms(durationMs),
                "event_count" to eventCount.toString(),
                "assignment_count" to assignmentCount.toString(),
                "candidate_count" to candidateCount.toString(),
                "algo_version" to algoVersion.take(MAX_TEXT),
                "score_session" to scoreSession,
            ),
        )
    }

    /**
     * 指法编辑动作：`action` ∈ apply / lock / unlock / rejected；
     * `edited_notes` 是此刻该谱面被用户改过的音数（手动修改率分子），
     * `assignment_count` 是该谱面指法条数（分母）。
     */
    fun recordFingeringEdit(
        action: String,
        editedNotes: Int,
        assignmentCount: Int,
        scoreSession: String,
        neighborsRecomputed: Boolean? = null,
    ): Boolean {
        val fields = LinkedHashMap<String, String>()
        fields["action"] = action
        fields["edited_notes"] = editedNotes.toString()
        fields["assignment_count"] = assignmentCount.toString()
        fields["score_session"] = scoreSession
        if (neighborsRecomputed != null) {
            fields["neighbors_recomputed"] = neighborsRecomputed.toString()
        }
        return record(TelemetryEventType.FINGERING_EDIT, fields)
    }

    fun recordPracticeStart(strictness: String, scoreSession: String): Boolean {
        return record(
            TelemetryEventType.PRACTICE_START,
            linkedMapOf(
                "strictness" to strictness,
                "score_session" to scoreSession,
            ),
        )
    }

    /**
     * 结束一次练习：完成率 = finish / start；忽略误报率 = ignored_errors /
     * (ignored_errors + wrong_notes + missed_notes)；详见埋点表口径。
     */
    fun recordPracticeFinish(
        scoreSession: String,
        reportMs: Double,
        totalNotes: Int,
        judgedNotes: Int,
        correctNotes: Int,
        wrongNotes: Int,
        missedNotes: Int,
        undeterminedNotes: Int,
        accuracy: Double?,
        ignoredErrors: Int,
        correctedNotes: Int,
        degraded: Boolean,
    ): Boolean {
        return record(
            TelemetryEventType.PRACTICE_FINISH,
            linkedMapOf(
                "score_session" to scoreSession,
                "report_ms" to ms(reportMs),
                "total_notes" to totalNotes.toString(),
                "judged_notes" to judgedNotes.toString(),
                "correct_notes" to correctNotes.toString(),
                "wrong_notes" to wrongNotes.toString(),
                "missed_notes" to missedNotes.toString(),
                "undetermined_notes" to undeterminedNotes.toString(),
                "accuracy" to (accuracy?.let { fmtRatio(it) } ?: "none"),
                "ignored_errors" to ignoredErrors.toString(),
                "corrected_notes" to correctedNotes.toString(),
                "degraded" to degraded.toString(),
            ),
        )
    }

    /**
     * 崩溃/未捕获异常。[symbol] 是核心逻辑的符号名（如 `ScoreDocumentBuilder.buildEditHost`），
     * [kind] ∈ exception（Kotlin 异常被边界接住）/ unclean_exit（启动时发现上次运行留下的
     * 操作标记，说明进程在核心逻辑执行中非正常结束）。[message] 只留类名与第一帧函数名，
     * 不留消息正文（可能含谱面片段）。
     */
    fun recordCrash(
        symbol: String,
        kind: String,
        errorClass: String? = null,
        topFrame: String? = null,
        scoreSession: String? = null,
    ): Boolean {
        val fields = LinkedHashMap<String, String>()
        fields["symbol"] = symbol.take(MAX_TEXT)
        fields["kind"] = kind
        if (errorClass != null) fields["error_class"] = errorClass.take(MAX_TEXT)
        if (topFrame != null) fields["top_frame"] = topFrame.take(MAX_TEXT)
        if (scoreSession != null) fields["score_session"] = scoreSession
        return record(TelemetryEventType.CRASH, fields)
    }

    // ── 内部 ───────────────────────────────────────────────────────────────

    /** 读取全部事件（损坏行跳过），给聚合与导出用。 */
    fun events(): List<TelemetryEvent> =
        runCatching {
            sink.readLines().mapNotNull { TelemetryCodec.decode(it) }
        }.getOrDefault(emptyList())

    private fun trim() {
        val lines = runCatching { sink.readLines() }.getOrDefault(emptyList())
        if (lines.size <= maxEvents) return
        val keep = lines.takeLast(maxEvents)
        runCatching {
            sink.clear()
            for (line in keep) if (!sink.append(line)) return
        }
    }

    private fun ms(value: Double): String {
        if (value.isNaN() || value <= 0.0) return "0"
        return value.roundToLong().toString()
    }

    private fun fmtRatio(value: Double): String {
        if (value.isNaN()) return "none"
        // 四位小数足够看分布，也避免浮点尾巴让同一结果有两种写法。
        val scaled = (value * 10000.0).roundToLong()
        val whole = scaled / 10000
        val frac = (scaled % 10000).toString().padStart(4, '0').trimEnd('0')
        return if (frac.isEmpty()) whole.toString() else "$whole.$frac"
    }

    companion object {
        const val DEFAULT_MAX_EVENTS: Int = 500
        const val FIELD_DEVICE_MODEL: String = "device_model"
        const val FIELD_OS_VERSION: String = "os_version"
        const val FIELD_APP_VERSION: String = "app_version"
        /** 自由文本字段的截断上限（字符）。 */
        const val MAX_TEXT: Int = 160
    }
}
