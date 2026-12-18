package com.guitarscore.app.practice

import com.guitarscore.app.audio.AudioCaptureSession
import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.NoteId
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.PracticeReport
import com.guitarscore.contract.Strictness
import com.guitarscore.core.audio.CalibratorClock
import com.guitarscore.core.audio.CalibratorConfig
import com.guitarscore.core.audio.HeardNote
import com.guitarscore.core.audio.PracticeDigest
import com.guitarscore.core.audio.PracticeLiveSnapshot
import com.guitarscore.core.audio.PracticeResult
import com.guitarscore.core.audio.PracticeSession
import com.guitarscore.core.audio.PracticeSessionConfig
import com.guitarscore.core.audio.ScoreTranscriber
import kotlin.concurrent.Volatile

/**
 * T-0508：实时练习界面的只读状态（采集状态 + 实时快照 + 收尾报告）。
 *
 * 界面只认这个对象：不直接碰 `CalibratorImpl` / `PracticeSession`，也不持有时间轴。
 */
data class PracticeUiState(
    val status: CaptureStatus = CaptureStatus.IDLE,
    val message: String? = null,
    val platformName: String = "",
    /** 平台结构性延迟估计；真机声学延迟未测，不冒充实测（T-0007）。 */
    val estimatedLatencyMillis: Double? = null,
    val strictness: Strictness = Strictness.STANDARD,
    /** R46：上一遍报告是按哪一档生成的；它在收尾时冻结，收尾后改档只影响下一遍。 */
    val reportStrictness: Strictness? = null,
    val live: PracticeLiveSnapshot = PracticeLiveSnapshot(),
    val report: PracticeReport? = null,
    val digest: PracticeDigest? = null,
    /** R68：这一遍从第几页起（1 起）；换行/翻页后仍显示进入校准时的起点。 */
    val startPageNumber: Int = 1,
    /** R68：这一遍包含的发声音符数，不含休止符。 */
    val noteCount: Int = 0,
) {
    val hasReport: Boolean get() = report != null
    val canStart: Boolean get() = status != CaptureStatus.RUNNING && status != CaptureStatus.STARTING
}

/**
 * T-0508：把采集会话（T-0501/0502/0503）与校准会话（T-0504/0505/0508）接起来。
 *
 * 数据流（全部在采集线程的串行回调里）：
 *
 * ```
 * 麦克风块 → AudioCaptureSession（降噪/分块/起音/取窗/音高）
 *            ├─ onOnset → PracticeSession.onOnset（先扣住，等音高）
 *            ├─ onPitch → PracticeSession.onPitch（配对后立刻 feed 校准器）
 *            └─ 每块结束 → PracticeSession.advanceTo（超时补投）
 * ```
 *
 * [snapshot] 可被界面线程随时读取；[start]/[finish] 由界面线程调用，`session` 用
 * `@Volatile` 发布，保证采集线程看到的是当前这一次练习。
 *
 * 为什么 `finish` 之前要把采集停掉：停止后平台不会再回调，收尾不会与音频线程竞争；
 * 报告生成在校准器里是 O(n) 一次汇总（N-15 预算 2 s），这里不另开线程。
 */
class PracticeController(
    platform: PlatformAudioCapture,
    private val timeline: LinearTimeline,
    /**
     * R68：本控制器用的是从当前页起截出的时间轴时，切片第 0 个事件在原谱线性
     * 时间轴里的序号。谱面光标/错音标记/自动翻页要用原序号，所以由调用方加回它。
     */
    val docLinearIndexOffset: Int = 0,
    /** R68：本遍的起始页（1 起），用于侧栏明确写出「从第 N 页起」。 */
    private val startPageNumber: Int = 1,
    secondsPerTickHint: Double? = null,
    initialStrictness: Strictness = Strictness.STANDARD,
    private val clock: CalibratorClock = CalibratorClock.system(),
) {
    private val capture = AudioCaptureSession(platform)
    private val hint: Double? = secondsPerTickHint?.takeIf { it > 0.0 }

    private var strictness: Strictness = initialStrictness

    /** R68：本遍包含的发声音符数（只算一次；snapshot() 每 60 ms 被轮询）。 */
    private val soundingCount: Int = timeline.events.count { !it.is_rest }

    @Volatile
    private var session: PracticeSession? = null

    @Volatile
    private var live: PracticeLiveSnapshot = PracticeLiveSnapshot()

    @Volatile
    private var report: PracticeReport? = null

    /** R46：这份报告生成时的严格度；与下一遍要用的 [strictness] 分开，避免事后显示错档。 */
    @Volatile
    private var reportStrictness: Strictness? = null

    @Volatile
    private var digest: PracticeDigest? = null

    /**
     * 本次练习听到的起音与音高（T-0506 转谱出口的数据源）。
     * 每开始一次新练习清空；采集线程串行回调里整体替换，界面在收尾后读取。
     */
    @Volatile
    private var recordedOnsets: List<OnsetEvent> = emptyList()

    @Volatile
    private var recordedPitches: List<PitchResult> = emptyList()

    /** 本次练习是否发生过采集错误（麦克风被拒/无输入）；界面要显示原因。 */
    @Volatile
    private var lastError: String? = null

    init {
        capture.setOnsetListener { onset ->
            recordedOnsets = recordedOnsets + onset
            val current = session
            if (current != null) live = current.onOnset(onset)
        }
        capture.setPitchListener { pitch ->
            recordedPitches = recordedPitches + pitch
            val current = session
            if (current != null) live = current.onPitch(pitch)
        }
        capture.setChunkListener { chunk ->
            val current = session
            if (current != null && chunk.sample_rate_hz > 0) {
                val end = chunk.start_time_seconds +
                    chunk.samples.size.toDouble() / chunk.sample_rate_hz.toDouble()
                live = current.advanceTo(end)
            }
        }
    }

    /** 是否有可练习的音符（空时间轴不能开新会话）。 */
    val canPractice: Boolean get() = timeline.events.isNotEmpty()

    /** 谱面绘制时按帧读取的实时快照（不聚合采集状态，避免每帧构造大对象）。 */
    fun live(): PracticeLiveSnapshot = live

    /** 界面线程读的当前状态。 */
    fun snapshot(): PracticeUiState {
        val captureSnap = capture.snapshot()
        return PracticeUiState(
            status = captureSnap.status,
            message = captureSnap.message ?: lastError,
            platformName = captureSnap.platformName,
            estimatedLatencyMillis = captureSnap.estimatedLatencyMillis,
            strictness = strictness,
            reportStrictness = reportStrictness,
            live = live,
            report = report,
            digest = digest,
            startPageNumber = startPageNumber,
            noteCount = soundingCount,
        )
    }

    /** 切换严格度：只影响下一次开始（进行中/收尾后不允许改，避免同一遍报告混用两套容差）。 */
    fun setStrictness(value: Strictness): Boolean {
        val status = capture.snapshot().status
        if (status == CaptureStatus.RUNNING || status == CaptureStatus.STARTING) return false
        strictness = value
        return true
    }

    /**
     * 开始新一次练习：丢弃上一次报告，新建校准会话并请求麦克风。
     * 返回 false 表示没有可练音符或已经在进行中。
     */
    fun start(): Boolean {
        val status = capture.snapshot().status
        if (status == CaptureStatus.RUNNING || status == CaptureStatus.STARTING) return false
        if (timeline.events.isEmpty()) return false
        report = null
        reportStrictness = null
        digest = null
        lastError = null
        recordedOnsets = emptyList()
        recordedPitches = emptyList()
        val newSession = PracticeSession(
            timeline = timeline,
            options = CalibOptions(strictness = strictness),
            config = PracticeSessionConfig(
                calibrator = CalibratorConfig(secondsPerTickHint = hint, clock = clock),
            ),
        )
        session = newSession
        live = newSession.snapshot()
        capture.start()
        if (capture.snapshot().status == CaptureStatus.ERROR) {
            lastError = capture.snapshot().message
        }
        return true
    }

    /**
     * 结束本次练习：先停采集，再让会话把剩余 pending 按超时投递并生成报告。
     * 幂等——没有进行中的会话时返回 null；重复点击不会覆盖已有报告。
     */
    fun finish(): PracticeResult? {
        val current = session ?: return null
        if (report != null) return null
        capture.stop()
        val result = current.finish()
        report = result.report
        reportStrictness = strictness
        digest = result.digest
        live = result.snapshot
        return result
    }

    /** 用户忽略若干误报（必须在 finish 前调用；收尾后调用无效果）。 */
    fun ignoreErrors(noteIds: Collection<NoteId>) {
        session?.ignoreErrors(noteIds)
    }

    /**
     * T-0602：把最近一条判定为错音/漏音的音记为误报（契约 `ignored_error_note_ids`）。
     * 只在实时练习中有效；没有错音时返回 false。它让「忽略误报率」有真实的用户动作来源。
     */
    fun ignoreLastProblem(): Boolean {
        val current = session ?: return false
        val live = current.snapshot()
        if (live.finished) return false
        val mark = live.problems.lastOrNull() ?: return false
        val noteId = timeline.events.getOrNull(mark.linearIndex)?.note_id ?: return false
        current.ignoreErrors(listOf(noteId))
        return true
    }

    /** 用户手工纠正某音判定（必须在 finish 前调用；收尾后调用无效果）。 */
    fun correct(noteId: NoteId, judgement: com.guitarscore.contract.Judgement) {
        session?.correct(noteId, judgement)
    }

    /** 离开练习模式/销毁时停采集；已经生成的报告保留。 */
    fun release() {
        capture.stop()
    }

    /**
     * 这次练习听到的音（起音 + 音高配对）。没有可用音高时返回空列表。
     * 供 T-0506 转谱出口使用；它在收尾后读，结果稳定。
     */
    fun heardNotes(): List<HeardNote> =
        ScoreTranscriber.pairDetections(recordedOnsets, recordedPitches)

    /** 本次练习的原始起音/音高快照（收尾后读取稳定），供转谱出口装配。 */
    fun recordedOnsetEvents(): List<OnsetEvent> = recordedOnsets
    fun recordedPitchResults(): List<PitchResult> = recordedPitches
}
