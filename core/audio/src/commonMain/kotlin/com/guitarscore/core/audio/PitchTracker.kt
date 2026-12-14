package com.guitarscore.core.audio

import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.PcmWindow
import com.guitarscore.contract.PitchResult
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * 起音驱动的取窗参数。
 *
 * [settleSeconds] 是「拨弦瞬态」的等待：出音头（attack）那几毫秒是宽带的，
 * 直接在上面做 YIN 会得到一个又低又抖的频点。30 ms 是尼龙弦在实测录音里
 * 衰减到稳态的大致时间；钢弦或加拾音器时可以调到 15–20 ms。
 */
data class PitchTrackingConfig(
    val settleSeconds: Double = 0.03,
    /**
     * 环形缓冲时长。必须 ≥ settle + 分析窗 + 一块采集块（默认 0.03+0.07+0.012 ≈ 0.11 s），
     * 这里给 0.5 s：轮指一秒钟十来个音也不会因为排队而丢窗。
     */
    val bufferSeconds: Double = 0.5,
    /** 最多同时等待分析的起音数；超了丢最旧的并计数，不让排队越拖越长。 */
    val maxPending: Int = 8,
) {
    init {
        require(settleSeconds >= 0.0) { "settleSeconds 不能为负" }
        require(bufferSeconds > 0.0) { "bufferSeconds 必须 > 0" }
        require(maxPending >= 1) { "maxPending 至少 1" }
    }
}

/**
 * T-0503：把「起音事件」变成「音高结果」的取窗器。
 *
 * 为什么不在 [PitchDetector] 里做：检测器是纯函数（窗口进、结果出），
 * 取窗需要时间轴、环形缓冲和排队——那是会话级状态，混进去会让检测器难以单测。
 * 平台侧（录音线程）只需要两步：每块 `feed(chunk)`，每条起音 `onOnset(event)`。
 *
 * 时基：以本次会话第一块 PCM 的 `start_time_seconds` 为原点，之后按**样本计数**
 * 推进（与 [OnsetDetector] 的时基一致）。平台的块时间戳在播完的音频链路上偶尔
 * 会跳，样本计数不会。
 *
 * 线程：非线程安全，只由采集线程调用。确定性：同输入序列 → 同结果。
 */
class PitchTracker(
    private val detector: PitchDetector,
    private val sampleRateHz: Int,
    private val config: PitchTrackingConfig = PitchTrackingConfig(),
) {
    init {
        require(sampleRateHz > 0) { "sampleRateHz 必须 > 0" }
        require(detector.sampleRate == sampleRateHz) {
            "检测器采样率 ${detector.sampleRate} 与取窗器 $sampleRateHz 不一致"
        }
    }

    private val analysisSamples = detector.analysisSamples
    private val windowSeconds = analysisSamples.toDouble() / sampleRateHz
    private val bufferSamples = max(
        (config.bufferSeconds * sampleRateHz).roundToInt(),
        analysisSamples * 2,
    )

    /** 环形缓冲：绝对样本序号 i 存在 `i % bufferSamples`。 */
    private val ring = FloatArray(bufferSamples)
    private var totalSamples = 0L
    private var originTimeSeconds = Double.NaN

    private val pending = ArrayDeque<OnsetEvent>()

    /** 因为缓冲已覆盖不到而丢弃的窗口数；> 0 说明采集有长空档或排队过长。 */
    var droppedWindows: Long = 0L
        private set

    /** 已完成的音高分析次数与累计耗时，供会话统计（每窗耗时 = total/analysisCount）。 */
    var analysisCount: Long = 0L
        private set
    var totalAnalysisNanos: Long = 0L
        private set

    /** 单窗最长耗时；与 [totalAnalysisNanos] 一起给出「平均 / 峰值」。 */
    var maxAnalysisNanos: Long = 0L
        private set

    /** 缓冲当前覆盖的起点（秒）；没有数据时为 NaN。 */
    val bufferedStartSeconds: Double
        get() = if (totalSamples == 0L) {
            Double.NaN
        } else {
            originTimeSeconds + (totalSamples - bufferSamples).coerceAtLeast(0L).toDouble() / sampleRateHz
        }

    /** 登记一条起音，等它的窗凑够样本后分析。 */
    fun onOnset(event: OnsetEvent) {
        pending.addLast(event)
        while (pending.size > config.maxPending) {
            pending.removeFirst()
            droppedWindows++
        }
    }

    /**
     * 送入一块 PCM：先入缓冲，再把「窗已凑满」的起音逐个分析。
     * 返回在本块内完成的音高结果，按起音登记顺序升序。
     */
    fun feed(chunk: PcmChunk): List<PitchResult> {
        require(chunk.sample_rate_hz == sampleRateHz) {
            "chunk 采样率 ${chunk.sample_rate_hz} 与取窗器 $sampleRateHz 不一致"
        }
        val samples = chunk.samples
        if (samples.isEmpty()) return emptyList()
        if (originTimeSeconds.isNaN()) originTimeSeconds = chunk.start_time_seconds

        for (sample in samples) {
            ring[(totalSamples % bufferSamples).toInt()] = sample
            totalSamples++
        }
        val newestSeconds = originTimeSeconds + totalSamples.toDouble() / sampleRateHz

        if (pending.isEmpty()) return emptyList()
        val results = ArrayList<PitchResult>(2)
        while (pending.isNotEmpty()) {
            val onset = pending.first()
            val rawStart = onset.time_seconds + config.settleSeconds
            // 窗口起点对齐到样本网格：起音时刻是样本级精确的，加 30 ms 后可能不是整数样本。
            val startSample = ((rawStart - originTimeSeconds) * sampleRateHz).roundToInt().toLong()
            val endSample = startSample + analysisSamples
            if (newestSeconds + EPSILON < originTimeSeconds + endSample.toDouble() / sampleRateHz) {
                break // 窗还没凑满
            }
            pending.removeFirst()
            val oldestSample = totalSamples - bufferSamples
            if (startSample < oldestSample || endSample > totalSamples) {
                // 已在缓冲之外：不拿错位的数据充数，计数后跳过。
                droppedWindows++
                continue
            }
            val windowSamples = readRing(startSample, analysisSamples)
            val windowStartSeconds = originTimeSeconds + startSample.toDouble() / sampleRateHz
            val window = PcmWindow(
                window_id = "${onset.onset_id}-pitch",
                sample_rate_hz = sampleRateHz,
                samples = windowSamples,
                start_time_seconds = windowStartSeconds,
            )
            val mark = TimeSource.Monotonic.markNow()
            results += detector.pitch(window)
            val nanos = mark.elapsedNow().inWholeNanoseconds
            totalAnalysisNanos += nanos
            if (nanos > maxAnalysisNanos) maxAnalysisNanos = nanos
            analysisCount++
        }
        return results
    }

    fun reset() {
        ring.fill(0f)
        totalSamples = 0
        originTimeSeconds = Double.NaN
        pending.clear()
        droppedWindows = 0
        analysisCount = 0
        totalAnalysisNanos = 0
        maxAnalysisNanos = 0
    }

    /** 当前排队等待分析的起音数；界面/排障用。 */
    val pendingCount: Int get() = pending.size

    /** 窗口时长（秒），分析窗长度的只读视图。 */
    val analysisWindowSeconds: Double get() = windowSeconds

    private fun readRing(startSample: Long, count: Int): FloatArray {
        val out = FloatArray(count)
        var index = startSample
        for (i in 0 until count) {
            out[i] = ring[(index % bufferSamples).toInt()]
            index++
        }
        return out
    }

    private companion object {
        const val EPSILON = 1e-9
    }
}
