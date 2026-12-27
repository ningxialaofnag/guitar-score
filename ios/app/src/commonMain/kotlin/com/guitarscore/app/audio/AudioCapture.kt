package com.guitarscore.app.audio

import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.StreamCtx
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.AudioPipeline
import com.guitarscore.core.audio.CapturedPcmBlock
import com.guitarscore.core.audio.GuitarAudioAnalyzer
import com.guitarscore.core.audio.LevelReading
import com.guitarscore.core.audio.PitchTracker
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource

/** 采集层状态；STARTING 包含「等用户点麦克风权限」。 */
enum class CaptureStatus { IDLE, STARTING, RUNNING, ERROR }

/**
 * T-0007：平台实测的采集回调延迟，单位毫秒。
 *
 * 口径是「输入块首样本的时刻（AVAudioEngine 的 AVFAudio 时间戳 hostTime）→ 回调实际执行」。
 * 它包含输入设备/驱动与系统缓冲，**不含**扬声器回放与空气传播；声学回环另测。
 */
data class MeasuredCaptureLatency(
    val lastMillis: Double,
    val avgMillis: Double,
    val minMillis: Double,
    val maxMillis: Double,
    val samples: Long,
)

/**
 * 采集快照。音频线程只整体替换这个不可变对象，界面每 100 ms 读一次；
 * 不在音频回调里碰 Compose 状态，避免每 11.6 ms 触发一次组合。
 */
data class CaptureSnapshot(
    val status: CaptureStatus = CaptureStatus.IDLE,
    val message: String? = null,
    val platformName: String = "",
    val sampleRateHz: Int = 0,
    val frameSizeSamples: Int = 0,
    /**
     * T-0007：平台每次回调**实际**交付的帧数（最近一块 / 最小 / 最大）。
     * 与 [frameSizeSamples]（内部重分块配置值）分开：iOS 的 AVAudioEngine tap 曾请求 512 帧
     * 却按 4800 帧=100 ms 交付，真实节拍只能从这里看。
     */
    val lastBlockFrames: Int = 0,
    val minBlockFrames: Int = 0,
    val maxBlockFrames: Int = 0,
    val blocks: Long = 0,
    val chunks: Long = 0,
    val samplesReceived: Long = 0,
    val droppedSamples: Long = 0,
    val dspAvgMillis: Double = 0.0,
    val dspMaxMillis: Double = 0.0,
    val inputLevel: LevelReading = LevelReading(-120.0, -120.0),
    val noiseFloorDbfs: Double = -120.0,
    val estimatedLatencyMillis: Double? = null,
    /** T-0007：真机按输入时间戳实测的采集回调延迟；不支持或未测时为 null。 */
    val measuredLatency: MeasuredCaptureLatency? = null,
    /** T-0502：本次采集累计起音数。 */
    val onsets: Long = 0,
    /** 起音检测每块平均耗时；与 DSP 耗时分开，方便定位是 FFT 还是降噪。 */
    val onsetDspAvgMillis: Double = 0.0,
    val lastOnsetSeconds: Double? = null,
    val lastOnsetConfidence: Double? = null,
    val lastOnsetStrength: Double? = null,
    /** T-0503：本次采集完成音高分析的次数。 */
    val pitches: Long = 0,
    val pitchDspAvgMillis: Double = 0.0,
    val pitchDspMaxMillis: Double = 0.0,
    /** 因为缓冲过期或排队过长而丢掉的取窗数；非 0 说明采集有长空档。 */
    val droppedPitchWindows: Long = 0,
    val lastPitchMidi: Int? = null,
    val lastPitchFrequencyHz: Double? = null,
    val lastPitchCents: Double? = null,
    val lastPitchConfidence: Double? = null,
    val lastPitchTimeSeconds: Double? = null,
    val lastPitchAlgorithm: String? = null,
)

/**
 * 平台采集器：只负责「打开麦克风 → 交出一块交错 Float PCM → 关闭」。
 *
 * 降噪、声道下混、固定帧长分块全在 [AudioPipeline] 的公共代码里，三端一致。
 * [start] 返回 true 表示已经开始请求/启动；权限被拒、设备不存在等异步失败通过
 * `onError` 回来（iOS 的权限弹窗必然异步）。
 */
interface PlatformAudioCapture {
    val platformName: String
    /** 结构性延迟估计（IO 缓冲 + 引擎报告值），**不是**声学往返实测。 */
    val estimatedLatencyMillis: Double?
    /**
     * T-0007：按输入块时间戳实测的采集回调延迟。默认 null（平台未实现/无法测）。
     * 与 [estimatedLatencyMillis] 的区别：前者是测出来的，后者是 IO 缓冲加报告值。
     */
    val measuredCaptureLatency: MeasuredCaptureLatency?
        get() = null

    fun start(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean

    fun stop()
}

expect fun createPlatformAudioCapture(): PlatformAudioCapture

/**
 * R157：仅验收启动环境注入的练习音频采集器；正常启动为 null。
 *
 * 不改变实时校准的公共管线：注入的 PCM 仍走 AudioCaptureSession、起音/音高、
 * PracticeSession、校准报告和转谱出口。只给练习模式使用，调音器不用这条缝。
 */
internal var practiceAudioCaptureForAcceptance: PlatformAudioCapture? = null

/**
 * 把平台采集器接到公共管线上，并发布给界面轮询的快照。
 *
 * 只允许一个采集线程；`onBlock` 由平台实现保证串行。停止时先让平台停掉回调，
 * 再丢弃管线，避免停止后还有一块数据把状态改回 RUNNING。
 */
class AudioCaptureSession(
    private val platform: PlatformAudioCapture,
    private val config: AudioCaptureConfig = AudioCaptureConfig(),
) {
    private var pipeline: AudioPipeline? = null
    private var chunkListener: ((PcmChunk) -> Unit)? = null
    private var onsetListener: ((OnsetEvent) -> Unit)? = null
    private var pitchListener: ((PitchResult) -> Unit)? = null
    private var analyzer: GuitarAudioAnalyzer? = null
    private var pitchTracker: PitchTracker? = null

    private var totalDspNanos = 0L
    private var maxDspNanos = 0L
    private var blockCount = 0L
    private var chunkCount = 0L
    private var samplesReceived = 0L
    private var droppedSamples = 0L
    private var lastBlockFrames = 0
    private var minBlockFrames = 0
    private var maxBlockFrames = 0
    private var onsetCount = 0L
    private var onsetDspNanos = 0L
    private var lastOnset: OnsetEvent? = null
    private var pitchCount = 0L
    private var lastPitch: PitchResult? = null

    @Volatile
    private var snapshot: CaptureSnapshot = CaptureSnapshot(platformName = platform.platformName)

    fun snapshot(): CaptureSnapshot = snapshot

    /**
     * T-0502 起音检测从这条回调取固定帧长的 PCM。
     *
     * T-0508 起在**该块内的起音/音高分析完成之后**调用：实时练习用它在每块结束时推进
     * 会话时钟（补投等不到音高的起音），所以要看到本块产生的全部起音/音高。
     */
    fun setChunkListener(listener: ((PcmChunk) -> Unit)?) {
        chunkListener = listener
    }

    /** T-0508：每检出一条起音回调一次（采集线程，先于 tracker.onOnset 之后的音高结果）。 */
    fun setOnsetListener(listener: ((OnsetEvent) -> Unit)?) {
        onsetListener = listener
    }

    /** T-0508：每完成一次音高分析回调一次（采集线程）。 */
    fun setPitchListener(listener: ((PitchResult) -> Unit)?) {
        pitchListener = listener
    }

    fun start() {
        val current = snapshot
        if (current.status == CaptureStatus.RUNNING || current.status == CaptureStatus.STARTING) return

        pipeline = null
        analyzer = null
        pitchTracker = null
        totalDspNanos = 0
        maxDspNanos = 0
        blockCount = 0
        chunkCount = 0
        samplesReceived = 0
        droppedSamples = 0
        lastBlockFrames = 0
        minBlockFrames = 0
        maxBlockFrames = 0
        onsetCount = 0
        onsetDspNanos = 0
        lastOnset = null
        pitchCount = 0
        lastPitch = null
        snapshot = current.copy(
            status = CaptureStatus.STARTING,
            message = "正在请求麦克风…",
            sampleRateHz = 0,
            frameSizeSamples = 0,
            lastBlockFrames = 0,
            minBlockFrames = 0,
            maxBlockFrames = 0,
            blocks = 0,
            chunks = 0,
            samplesReceived = 0,
            droppedSamples = 0,
            dspAvgMillis = 0.0,
            dspMaxMillis = 0.0,
            inputLevel = LevelReading(-120.0, -120.0),
            noiseFloorDbfs = -120.0,
            measuredLatency = null,
            onsets = 0,
            onsetDspAvgMillis = 0.0,
            lastOnsetSeconds = null,
            lastOnsetConfidence = null,
            lastOnsetStrength = null,
            pitches = 0,
            pitchDspAvgMillis = 0.0,
            pitchDspMaxMillis = 0.0,
            droppedPitchWindows = 0,
            lastPitchMidi = null,
            lastPitchFrequencyHz = null,
            lastPitchCents = null,
            lastPitchConfidence = null,
            lastPitchTimeSeconds = null,
            lastPitchAlgorithm = null,
        )

        val started = platform.start(config, ::onBlock, ::onError)
        if (!started) {
            snapshot = snapshot.copy(
                status = CaptureStatus.ERROR,
                message = "无法打开麦克风；检查系统输入设备与权限",
            )
        }
    }

    fun stop() {
        platform.stop()
        pipeline?.reset()
        pipeline = null
        analyzer?.reset()
        analyzer = null
        pitchTracker?.reset()
        pitchTracker = null
        val current = snapshot
        if (current.status != CaptureStatus.ERROR) {
            snapshot = current.copy(status = CaptureStatus.IDLE, message = "已停止")
        }
    }

    private fun onBlock(block: CapturedPcmBlock) {
        if (block.sampleRateHz <= 0 || block.channelCount <= 0 || block.samples.isEmpty()) return
        val pipelineRate = pipeline?.sampleRateHz
        if (pipelineRate != null && pipelineRate != block.sampleRateHz) {
            // 输入路由/设备切换可能让采样率在会话中途变化。降噪滤波、分块、起音与音高取窗
            // 都按采样率构造；继续沿旧采样率会整体算错，必须一起重建并丢掉旧的历史状态。
            pipeline?.reset()
            analyzer?.reset()
            pitchTracker?.reset()
            pipeline = null
            analyzer = null
            pitchTracker = null
            lastOnset = null
            lastPitch = null
        }
        val currentPipeline = pipeline ?: AudioPipeline(config, block.sampleRateHz).also { pipeline = it }
        val output = currentPipeline.accept(block)

        totalDspNanos += output.dspNanos
        if (output.dspNanos > maxDspNanos) maxDspNanos = output.dspNanos
        blockCount++
        chunkCount += output.chunks.size
        val frames = block.samples.size / block.channelCount
        samplesReceived += frames
        droppedSamples += block.droppedSamples
        lastBlockFrames = frames
        minBlockFrames = if (blockCount == 1L) frames else minOf(minBlockFrames, frames)
        maxBlockFrames = maxOf(maxBlockFrames, frames)
        val current = analyzer ?: GuitarAudioAnalyzer(block.sampleRateHz).also {
            analyzer = it
            pitchTracker = it.createTracker()
        }
        val tracker = pitchTracker
        val ctx = StreamCtx("capture", 0.0, block.sampleRateHz, config.frameSizeSamples)
        for (chunk in output.chunks) {
            // 先入音高取窗的缓冲，再处理起音：本块分析的是**之前**已凑满的窗。
            if (tracker != null) {
                for (result in tracker.feed(chunk)) {
                    pitchCount++
                    lastPitch = result
                    pitchListener?.invoke(result)
                }
            }
            val onsetMark = TimeSource.Monotonic.markNow()
            val events = current.onset(chunk, ctx)
            onsetDspNanos += onsetMark.elapsedNow().inWholeNanoseconds
            for (event in events) {
                onsetCount++
                lastOnset = event
                tracker?.onOnset(event)
                onsetListener?.invoke(event)
            }
            // T-0508：块回调放在起音/音高之后，实时练习先收到本块的观测，再推进音频时钟。
            chunkListener?.invoke(chunk)
        }

        snapshot = CaptureSnapshot(
            status = CaptureStatus.RUNNING,
            message = null,
            platformName = platform.platformName,
            sampleRateHz = block.sampleRateHz,
            frameSizeSamples = config.frameSizeSamples,
            lastBlockFrames = lastBlockFrames,
            minBlockFrames = minBlockFrames,
            maxBlockFrames = maxBlockFrames,
            blocks = blockCount,
            chunks = chunkCount,
            samplesReceived = samplesReceived,
            droppedSamples = droppedSamples,
            dspAvgMillis = if (blockCount == 0L) 0.0 else totalDspNanos / 1_000_000.0 / blockCount,
            dspMaxMillis = maxDspNanos / 1_000_000.0,
            inputLevel = output.inputLevel,
            noiseFloorDbfs = output.noiseFloorDbfs,
            estimatedLatencyMillis = platform.estimatedLatencyMillis,
            measuredLatency = platform.measuredCaptureLatency,
            onsets = onsetCount,
            onsetDspAvgMillis = if (chunkCount == 0L) 0.0 else onsetDspNanos / 1_000_000.0 / chunkCount,
            lastOnsetSeconds = lastOnset?.time_seconds,
            lastOnsetConfidence = lastOnset?.confidence,
            lastOnsetStrength = lastOnset?.strength,
            pitches = pitchCount,
            pitchDspAvgMillis = if (tracker == null || tracker.analysisCount == 0L) {
                0.0
            } else {
                tracker.totalAnalysisNanos / 1_000_000.0 / tracker.analysisCount
            },
            pitchDspMaxMillis = (tracker?.maxAnalysisNanos ?: 0L) / 1_000_000.0,
            droppedPitchWindows = tracker?.droppedWindows ?: 0,
            lastPitchMidi = lastPitch?.midi_pitch,
            lastPitchFrequencyHz = lastPitch?.frequency_hz,
            lastPitchCents = lastPitch?.cents_offset,
            lastPitchConfidence = lastPitch?.confidence,
            lastPitchTimeSeconds = lastPitch?.time_seconds,
            lastPitchAlgorithm = lastPitch?.algorithm,
        )
    }

    private fun onError(message: String) {
        snapshot = snapshot.copy(
            status = CaptureStatus.ERROR,
            message = message,
        )
    }
}
