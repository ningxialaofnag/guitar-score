package com.guitarscore.core.audio

import kotlin.time.TimeSource

/**
 * 采集接入层的公共管线：交错 PCM → 单声道 → 降噪 → 固定帧长分块。
 *
 * 这是**唯一**允许把平台原始缓冲变成契约 [com.guitarscore.contract.PcmChunk] 的地方；
 * 平台侧（iOS/安卓/鸿蒙）只做三件事：拿麦克风缓冲、把格式转成 Float、调用
 * [accept]。这样三端的降噪与分块行为可以逐样本一致，T-0502 的起音阈值只需要
 * 调一套。
 *
 * 线程：非线程安全，只能由同一个采集线程调用；[com.guitarscore.app.audio.AudioCaptureSession]
 * 负责保证这一点并把快照发布给界面。
 */
class AudioPipeline(
    private val config: AudioCaptureConfig,
    sampleRateHz: Int,
) {
    private val suppressor = NoiseSuppressor(
        sampleRateHz = sampleRateHz,
        highPassHz = config.highPassHz,
        enabled = config.noiseSuppression,
        notchHz = config.mainsNotchHz,
    )
    private val chunker = PcmChunker(sampleRateHz, config.frameSizeSamples)

    val sampleRateHz: Int = sampleRateHz

    fun accept(block: CapturedPcmBlock): PipelineOutput {
        val started = TimeSource.Monotonic.markNow()
        val mono = PcmNormalizer.downmixToMono(block.samples, block.channelCount)
        val inputLevel = LevelMeter.measure(mono)
        suppressor.processInPlace(mono)
        val chunks = chunker.push(mono, block.startTimeSeconds)
        return PipelineOutput(
            chunks = chunks,
            inputLevel = inputLevel,
            noiseFloorDbfs = if (config.noiseSuppression) suppressor.noiseFloorDbfs else -120.0,
            dspNanos = started.elapsedNow().inWholeNanoseconds,
        )
    }

    fun reset() {
        suppressor.reset()
        chunker.reset()
    }
}
