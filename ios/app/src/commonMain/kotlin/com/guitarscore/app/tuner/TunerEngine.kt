package com.guitarscore.app.tuner

import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.app.audio.createPlatformAudioCapture
import com.guitarscore.contract.PcmWindow
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.AudioPipeline
import com.guitarscore.core.audio.CapturedPcmBlock
import com.guitarscore.core.audio.LevelReading
import com.guitarscore.core.audio.PitchDetector
import com.guitarscore.core.audio.PitchDetectorConfig
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource

/** 调音器快照，界面每 100 ms 轮询一次；音频线程整体替换，界面不直接碰音频状态。 */
data class TunerSnapshot(
    val status: CaptureStatus = CaptureStatus.IDLE,
    val message: String? = null,
    val platformName: String = "",
    val sampleRateHz: Int = 0,
    val level: LevelReading = LevelReading(-120.0, -120.0),
    val noiseFloorDbfs: Double = -120.0,
    val reading: TunerReading? = null,
    val analyses: Long = 0,
    val detections: Long = 0,
    val lastAnalysisMillis: Double = 0.0,
    val totalAnalysisMillis: Double = 0.0,
)

/** 调音器的分析参数：9 厘米级低音 E2 要 0.09 s 窗才有足够周期；60–1200 Hz 覆盖松弦与 12 品泛音。 */
data class TunerEngineConfig(
    val analysisSeconds: Double = 0.09,
    val hopSeconds: Double = 0.06,
    val minFrequencyHz: Double = 60.0,
    val maxFrequencyHz: Double = 1200.0,
    val minConfidence: Double = 0.6,
    val window: Int = 5,
    val inTuneCents: Double = 5.0,
)

/**
 * 调音器引擎：平台采集 → [AudioPipeline]（直流阻断 + 55 Hz 高通 + 自适应扩展器）→
 * 定 hop 连续取窗 → [PitchDetector]（概率 YIN + 频域谐波校验）→ [TunerCore] 平滑。
 *
 * 与练习/校准链路的关系：
 * - 用**同一套**采集与降噪管线（[AudioPipeline]），调音器看到的信号与判断对错的信号一致；
 * - 不用起音取窗（[com.guitarscore.core.audio.PitchTracker]），因为调音时是持续拨弦听音，
 *   需要连续刷新读数而不是每个起音一个结果；
 * - 分析窗 90 ms、每 60 ms 重算一次：低音 E2（82.4 Hz）一窗有 7.4 个周期，比默认 70 ms
 *   更稳，同时读数刷新约 16 次/秒。
 *
 * 线程：平台回调线程写，界面线程只读 [snapshot]；[setTarget] 用代数号让回调线程自己重置平滑器。
 */
class TunerEngine(
    private val platform: PlatformAudioCapture = createPlatformAudioCapture(),
    private val captureConfig: AudioCaptureConfig = AudioCaptureConfig(
        noiseSuppression = true,
        highPassHz = 55.0,
    ),
    private val config: TunerEngineConfig = TunerEngineConfig(),
) {
    private val core = TunerCore(window = config.window, inTuneCents = config.inTuneCents, minConfidence = config.minConfidence)

    private var pipeline: AudioPipeline? = null
    private var detector: PitchDetector? = null
    private var windowBuffer: FloatArray = FloatArray(0)
    private var writeIndex = 0
    private var totalSamples = 0L
    private var pendingSinceAnalysis = 0
    private var hopSamples = 0
    private var appliedGeneration = 0L
    private var analysisCount = 0L
    private var detections = 0L
    private var totalAnalysisNanos = 0L
    private var latestReading: TunerReading? = null

    /**
     * 手选目标弦与 A4 参考音高是一组控制状态：改变其中任一都会换 generation，
     * 让音频回调下一次处理时清空平滑历史，避免旧目标/旧音高的读数拖慢新设置。
     */
    private data class TuningControl(
        val target: GuitarString? = null,
        val referenceA4Hz: Double = DEFAULT_TUNER_REFERENCE_A4_HZ.toDouble(),
        /** R94：自动选弦和手动锁弦都按当前这套六根空弦；默认仍是标准定弦。 */
        val tuning: TunerTuning = TunerTuning.Standard,
        val generation: Long = 0L,
    )

    @Volatile
    private var control: TuningControl = TuningControl()

    @Volatile
    private var snapshot: TunerSnapshot = TunerSnapshot(platformName = platform.platformName)

    fun snapshot(): TunerSnapshot = snapshot

    /** 当前锁定的弦（null = 自动选弦）。 */
    fun target(): GuitarString? = control.target

    /** 当前 A4 参考音高（Hz）。 */
    fun referenceA4Hz(): Double = control.referenceA4Hz

    /** 当前按哪套空弦定弦校音。 */
    fun tuning(): TunerTuning = control.tuning

    /** R94：换定弦时保留原来的锁定弦号，但目标改成新定弦同号那根弦的空弦音。 */
    fun setTuning(tuning: TunerTuning) {
        val current = control
        if (tuning == current.tuning) return
        val nextTarget = current.target?.let { tuning.byNumber[it.number] }
        control = current.copy(
            tuning = tuning,
            target = nextTarget,
            generation = current.generation + 1,
        )
    }

    /** 锁定当前定弦的某根弦（按 1..6 弦号）或切回自动选弦（null）。 */
    fun setTarget(number: Int?) {
        val current = control
        val next = number?.let { current.tuning.byNumber[it] }
        if (next == current.target) return
        control = current.copy(target = next, generation = current.generation + 1)
    }

    /** 设置 A4 参考音高；超出 415–466 Hz 的值夹紧到边界，默认 440。 */
    fun setReferenceA4Hz(hertz: Int) {
        val current = control
        val next = hertz.coerceIn(
            MIN_TUNER_REFERENCE_A4_HZ,
            MAX_TUNER_REFERENCE_A4_HZ,
        ).toDouble()
        if (next == current.referenceA4Hz) return
        control = current.copy(referenceA4Hz = next, generation = current.generation + 1)
    }

    fun start() {
        val current = snapshot
        if (current.status == CaptureStatus.RUNNING || current.status == CaptureStatus.STARTING) return
        pipeline = null
        detector = null
        windowBuffer = FloatArray(0)
        writeIndex = 0
        totalSamples = 0
        pendingSinceAnalysis = 0
        hopSamples = 0
        analysisCount = 0
        detections = 0
        totalAnalysisNanos = 0
        latestReading = null
        core.reset()
        appliedGeneration = control.generation
        snapshot = TunerSnapshot(
            status = CaptureStatus.STARTING,
            message = "正在请求麦克风…",
            platformName = platform.platformName,
        )
        val started = platform.start(captureConfig, ::onBlock, ::onError)
        if (!started) {
            snapshot = snapshot.copy(
                status = CaptureStatus.ERROR,
                message = "无法打开麦克风；检查系统输入设备与权限",
            )
        }
    }

    fun stop() {
        platform.stop()
        core.reset()
        latestReading = null
        pipeline = null
        detector = null
        val current = snapshot
        if (current.status != CaptureStatus.ERROR) {
            snapshot = current.copy(
                status = CaptureStatus.IDLE,
                message = "已停止",
                reading = null,
                level = LevelReading(-120.0, -120.0),
                noiseFloorDbfs = -120.0,
            )
        }
    }

    /** 界面销毁时调用：停止采集并清空快照。 */
    fun release() {
        stop()
    }

    private fun onBlock(block: CapturedPcmBlock) {
        if (block.sampleRateHz <= 0 || block.channelCount <= 0 || block.samples.isEmpty()) return
        val activeControl = control
        val pipelineRate = pipeline?.sampleRateHz
        if (pipelineRate != null && pipelineRate != block.sampleRateHz) {
            // 输入路由/设备切换可能让采样率在会话中途变化。降噪器、YIN 与滑窗长度都是按采样率
            // 构造的，沿用旧链会把音高整体按旧采样率换算；整条分析链一起重建。
            pipeline = null
            detector = null
            windowBuffer = FloatArray(0)
            writeIndex = 0
            totalSamples = 0
            pendingSinceAnalysis = 0
            hopSamples = 0
            latestReading = null
            core.reset()
        }
        val currentPipeline = pipeline ?: AudioPipeline(captureConfig, block.sampleRateHz).also { pipeline = it }
        val output = currentPipeline.accept(block)

        val d = detector ?: PitchDetector(
            PitchDetectorConfig(
                analysisSeconds = config.analysisSeconds,
                minFrequencyHz = config.minFrequencyHz,
                maxFrequencyHz = config.maxFrequencyHz,
                minConfidence = config.minConfidence,
            ),
            block.sampleRateHz,
        ).also {
            detector = it
            windowBuffer = FloatArray(it.analysisSamples)
            writeIndex = 0
            totalSamples = 0
            pendingSinceAnalysis = 0
            hopSamples = (config.hopSeconds * block.sampleRateHz).toInt().coerceAtLeast(1)
            analysisCount = 0
            detections = 0
            totalAnalysisNanos = 0
            latestReading = null
            core.reset()
            appliedGeneration = activeControl.generation
        }

        // 换目标弦或改参考音高：回调线程自己清空平滑历史，避免与 UI 线程争用 core。
        val generation = activeControl.generation
        if (generation != appliedGeneration) {
            appliedGeneration = generation
            core.reset()
            latestReading = null
        }

        val size = d.analysisSamples
        for (chunk in output.chunks) {
            for (sample in chunk.samples) {
                windowBuffer[writeIndex] = sample
                writeIndex = (writeIndex + 1) % size
                totalSamples += 1
                pendingSinceAnalysis += 1
                if (totalSamples >= size && pendingSinceAnalysis >= hopSamples) {
                    val window = FloatArray(size)
                    val oldest = writeIndex
                    for (i in 0 until size) window[i] = windowBuffer[(oldest + i) % size]
                    val mark = TimeSource.Monotonic.markNow()
                    val result = d.pitch(
                        PcmWindow(
                            window_id = "tuner-$analysisCount",
                            sample_rate_hz = block.sampleRateHz,
                            samples = window,
                            start_time_seconds = 0.0,
                        ),
                    )
                    val elapsed = mark.elapsedNow().inWholeNanoseconds
                    totalAnalysisNanos += elapsed
                    analysisCount += 1
                    pendingSinceAnalysis = 0
                    val reading = core.onPitch(
                        frequencyHz = if (result.detected) result.frequency_hz else null,
                        confidence = result.confidence,
                        target = activeControl.target,
                        referenceA4Hz = activeControl.referenceA4Hz,
                        strings = activeControl.tuning.strings,
                    )
                    if (reading != null) detections += 1
                    latestReading = reading
                }
            }
        }

        snapshot = TunerSnapshot(
            status = CaptureStatus.RUNNING,
            message = null,
            platformName = platform.platformName,
            sampleRateHz = block.sampleRateHz,
            level = output.inputLevel,
            noiseFloorDbfs = output.noiseFloorDbfs,
            reading = latestReading,
            analyses = analysisCount,
            detections = detections,
            lastAnalysisMillis = if (analysisCount == 0L) 0.0 else totalAnalysisNanos / 1_000_000.0 / analysisCount,
            totalAnalysisMillis = totalAnalysisNanos / 1_000_000.0,
        )
    }

    private fun onError(message: String) {
        snapshot = snapshot.copy(status = CaptureStatus.ERROR, message = message)
    }
}
