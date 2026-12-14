package com.guitarscore.core.audio

import com.guitarscore.contract.AudioAnalyzer
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.PcmWindow
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.StreamCtx

/**
 * T-0503：契约 [AudioAnalyzer] 的端上实现（起音 + 音高）。
 *
 * 契约在 T-0001 就冻结了，但到 T-0502 才只有 `onset` 的实现；本类把两个方法一起闭合，
 * 让上层（采集会话、T-0504 的校准器）只依赖接口，不知道下面是谁。
 *
 * 为什么起音与音高**共用采样率**而不是各自一套：两个算法在同一份 PCM 上跑，
 * 采样率不一致只会把时间轴算错，没有任何好处。所以构造时定一次。
 *
 * 线程：非线程安全（两个检测器都有可复用缓冲）；一个会话一个实例。
 */
class GuitarAudioAnalyzer(
    val sampleRate: Int,
    onsetConfig: OnsetDetectorConfig = OnsetDetectorConfig(),
    pitchConfig: PitchDetectorConfig = PitchDetectorConfig(),
) : AudioAnalyzer {

    val onsetDetector: OnsetDetector = OnsetDetector(onsetConfig, sampleRate)

    val pitchDetector: PitchDetector = PitchDetector(pitchConfig, sampleRate)

    override fun onset(chunk: PcmChunk, ctx: StreamCtx): List<OnsetEvent> =
        onsetDetector.onset(chunk, ctx)

    override fun pitch(window: PcmWindow): PitchResult = pitchDetector.pitch(window)

    /** 起音驱动的取窗器：把 onset 流变成音高流，见 [PitchTracker]。 */
    fun createTracker(config: PitchTrackingConfig = PitchTrackingConfig()): PitchTracker =
        PitchTracker(pitchDetector, sampleRate, config)

    fun reset() {
        onsetDetector.reset()
    }
}
