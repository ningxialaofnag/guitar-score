package com.guitarscore.app.telemetry

/**
 * 平台缝（T-0602）：把存储、开关、设备信息、时钟、运行标记交给各平台实现。
 *
 * 为什么是 expect/actual 而不是放进 core/：埋点属于应用外壳（A4）的职责，不是业务算法；
 * core/ 的依赖表保持不动（见 build.gradle.kts 的 checkCoreDependencies）。Android/鸿蒙
 * 外壳落地时只需复用这里的 commonMain 采集器，再补各自的 actual。
 */
expect fun platformTelemetrySink(): TelemetrySink

expect fun platformTelemetrySettings(): TelemetrySettings

expect fun platformDeviceInfo(): DeviceInfo

/** 墙上时钟毫秒（仅用于事件时间戳与 score_session 编号，不做耗时测量）。 */
expect fun platformTelemetryClock(): Long

/**
 * 运行标记：进入核心逻辑前写符号、正常返回后清除；应用下次启动若发现标记还在，
 * 说明上次进程在核心逻辑执行中非正常结束（信号崩溃、OOM、被系统杀），据此上报
 * `crash{kind=unclean_exit, symbol=...}`。把「崩溃符号」的覆盖从 Kotlin 异常扩到
 * 原生信号崩溃。
 */
interface OperationMarker {
    fun read(): String?

    fun write(symbol: String)

    fun clear()
}

expect fun platformTelemetryMarker(): OperationMarker

/** 内存实现：jvm 测试与回退用。 */
class InMemoryOperationMarker : OperationMarker {
    private var symbol: String? = null

    override fun read(): String? = symbol

    override fun write(symbol: String) {
        this.symbol = symbol
    }

    override fun clear() {
        symbol = null
    }
}

/**
 * 应用级埋点门面：所有调用点只认这里，不直接碰平台实现。
 *
 * 每个方法都吞掉自身异常（`runCatching`）：埋点失败永远不能影响打开谱面、编辑或练习。
 * 设备环境字段（device_model / os_version / app_version）已由 [TelemetryRecorder] 统一附加。
 */
object AppTelemetry {

    /**
     * R53：产品版没有可用的上报端点，设置里那个「匿名使用统计」开关也已移除。
     * 采集器保留给内部测试，但 AppTelemetry 会话一律不写使用记录、也不写运行标记。
     * 不依赖旧安装里可能仍为 true 的偏好，避免升级后继续悄悄收集。
     */
    private object RetiredUsageSettings : TelemetrySettings {
        override fun isEnabled(): Boolean = false

        override fun setEnabled(enabled: Boolean) = Unit
    }

    private val recorder: TelemetryRecorder by lazy {
        TelemetryRecorder(
            sink = platformTelemetrySink(),
            settings = RetiredUsageSettings,
            device = platformDeviceInfo(),
            clock = { platformTelemetryClock() },
        )
    }

    fun isEnabled(): Boolean = false

    fun setEnabled(enabled: Boolean) = Unit

    /**
     * 升级安装可能还留着旧版的 Documents/Telemetry 队列或运行标记。启动时清掉它们，
     * 让「不再收集」在旧数据上也成立；全新安装无事发生，也不写新的偏好文件。
     */
    fun purgeRetiredUsageData() {
        runCatching { platformTelemetrySink().clear() }
        runCatching { platformTelemetryMarker().clear() }
        // 只改写旧安装里显式开着的键；全新安装默认 false，不为了清它创建 Preferences 文件。
        val legacySettings = runCatching { platformTelemetrySettings() }.getOrNull()
        if (legacySettings?.isEnabled() == true) runCatching { legacySettings.setEnabled(false) }
    }

    fun recordScoreOpen(
        ok: Boolean,
        durationMs: Double,
        noteCount: Int,
        scoreSession: String,
        errorKind: String? = null,
    ) = runCatching {
        recorder.recordScoreOpen(ok, durationMs, noteCount, scoreSession, errorKind)
    }

    fun recordFingeringSolve(
        durationMs: Double,
        eventCount: Int,
        assignmentCount: Int,
        candidateCount: Int,
        algoVersion: String,
        scoreSession: String,
    ) = runCatching {
        recorder.recordFingeringSolve(
            durationMs = durationMs,
            eventCount = eventCount,
            assignmentCount = assignmentCount,
            candidateCount = candidateCount,
            algoVersion = algoVersion,
            scoreSession = scoreSession,
        )
    }

    fun recordFingeringEdit(
        action: String,
        editedNotes: Int,
        assignmentCount: Int,
        scoreSession: String,
        neighborsRecomputed: Boolean? = null,
    ) = runCatching {
        recorder.recordFingeringEdit(
            action = action,
            editedNotes = editedNotes,
            assignmentCount = assignmentCount,
            scoreSession = scoreSession,
            neighborsRecomputed = neighborsRecomputed,
        )
    }

    fun recordPracticeStart(strictness: String, scoreSession: String) = runCatching {
        recorder.recordPracticeStart(strictness, scoreSession)
    }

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
    ) = runCatching {
        recorder.recordPracticeFinish(
            scoreSession = scoreSession,
            reportMs = reportMs,
            totalNotes = totalNotes,
            judgedNotes = judgedNotes,
            correctNotes = correctNotes,
            wrongNotes = wrongNotes,
            missedNotes = missedNotes,
            undeterminedNotes = undeterminedNotes,
            accuracy = accuracy,
            ignoredErrors = ignoredErrors,
            correctedNotes = correctedNotes,
            degraded = degraded,
        )
    }

    /**
     * 核心逻辑异常被边界接住时记录：symbol 写调用方给的核心函数名（如
     * `ScoreDocumentBuilder.buildEditHost`），只带异常类名与第一帧函数名，不带消息正文。
     */
    fun recordCrash(
        symbol: String,
        error: Throwable? = null,
        kind: String = CRASH_KIND_EXCEPTION,
        scoreSession: String? = null,
    ) = runCatching {
        recorder.recordCrash(
            symbol = symbol,
            kind = kind,
            errorClass = error?.let { it::class.simpleName ?: "Throwable" },
            topFrame = error?.let { topFrameOf(it) },
            scoreSession = scoreSession,
        )
    }

    /** 进入可能崩溃的核心逻辑前调用（写运行标记）。 */
    fun beginOperation(symbol: String) {
        if (!isEnabled()) return
        runCatching { platformTelemetryMarker().write(symbol) }
    }

    /** 核心逻辑正常返回（或已由边界接住异常）后调用：清除运行标记。 */
    fun endOperation() {
        runCatching { platformTelemetryMarker().clear() }
    }

    /**
     * 应用启动时调用：若上次运行留下了未清除的操作标记，上报一次 `unclean_exit` 崩溃。
     * 标记只在「核心逻辑执行中」存在，所以空闲时被系统回收不会误报。
     */
    fun recoverInterruptedOperation() {
        val marker = runCatching { platformTelemetryMarker() }.getOrNull() ?: return
        val pending = runCatching { marker.read() }.getOrNull()
        if (pending.isNullOrBlank()) return
        recordCrash(symbol = pending, kind = CRASH_KIND_UNCLEAN_EXIT)
        runCatching { marker.clear() }
    }

    /** 供导出/自检：读回已存事件并聚合（受 500 条上限约束）。 */
    fun metrics(): TelemetryMetricsSnapshot? =
        runCatching { TelemetryMetrics.fromEvents(recorder.events()) }.getOrNull()

    /** 给平台诊断导出用：原始 JSONL 行。 */
    fun rawLines(): List<String> = runCatching { recorder.events().map { TelemetryCodec.encode(it) } }
        .getOrDefault(emptyList())

    /** 一次「打开一首曲子」的会话 id（不透明短串；聚合手动修改率时按它分组）。 */
    fun newSessionId(): String =
        "s" + runCatching { platformTelemetryClock() }.getOrDefault(0L)

    const val CRASH_KIND_EXCEPTION: String = "exception"
    const val CRASH_KIND_UNCLEAN_EXIT: String = "unclean_exit"

    /** 第一帧的「函数名」部分（去掉文件与行号，避免带出路径）。 */
    internal fun topFrameOf(error: Throwable): String? {
        val text = runCatching { error.stackTraceToString() }.getOrNull() ?: return null
        val frame = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("at ") }
            ?: return error::class.simpleName
        return frame.removePrefix("at ")
            .substringBefore("(")
            .take(TelemetryRecorder.MAX_TEXT)
    }
}
