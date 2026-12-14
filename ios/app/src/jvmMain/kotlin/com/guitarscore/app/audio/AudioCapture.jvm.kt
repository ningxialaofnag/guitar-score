package com.guitarscore.app.audio

import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import com.guitarscore.core.audio.PcmNormalizer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlin.concurrent.thread

actual fun createPlatformAudioCapture(): PlatformAudioCapture = JvmAudioCapture()

/**
 * 桌面上用 `javax.sound.sampled.TargetDataLine` 抓麦克风，只为在开发机/CI 上
 * 跑通接入层与自检页。它不是产品目标（产品是 iPad/安卓/鸿蒙），也不承诺低延迟；
 * 真机延迟由 iOS/安卓的实现负责。
 *
 * 16-bit 小端单声道 44.1 kHz；读 512 帧（1024 字节）一块。若设备不支持这个格式，
 * `start` 返回 false，由界面显示「无法打开麦克风」而不是崩溃。
 */
private class JvmAudioCapture : PlatformAudioCapture {
    override val platformName: String = "JVM TargetDataLine"

    @Volatile
    private var line: TargetDataLine? = null

    @Volatile
    private var running = false

    private var worker: Thread? = null
    private var deliveredSamples = 0L

    override val estimatedLatencyMillis: Double?
        get() = line?.let { 512.0 / 44_100.0 * 1000.0 + 5.0 }

    override fun start(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        stop()
        return try {
            val format = AudioFormat(44_100f, 16, 1, true, false)
            val info = DataLine.Info(TargetDataLine::class.java, format, 512 * 2 * 4)
            val target = AudioSystem.getLine(info) as TargetDataLine
            target.open(format, 512 * 2 * 4)
            target.start()
            line = target
            running = true
            deliveredSamples = 0
            worker = thread(name = "guitar-score-audio-jvm", isDaemon = true) {
                readLoop(target, onBlock, onError)
            }
            true
        } catch (t: Throwable) {
            onError("无法打开麦克风：${t.message ?: t::class.simpleName ?: "未知错误"}")
            false
        }
    }

    override fun stop() {
        running = false
        line?.let { target ->
            try {
                target.stop()
                target.close()
            } catch (_: Throwable) {
            }
        }
        line = null
        worker?.join(500)
        worker = null
    }

    private fun readLoop(
        target: TargetDataLine,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ) {
        val bytes = ByteArray(1024)
        try {
            while (running) {
                val read = target.read(bytes, 0, bytes.size)
                if (read <= 0) continue
                val samples = PcmNormalizer.decodePcm16Le(bytes.copyOf(read), 1)
                if (samples.isEmpty()) continue
                val startTime = deliveredSamples.toDouble() / 44_100.0
                deliveredSamples += samples.size
                onBlock(
                    CapturedPcmBlock(
                        samples = samples,
                        sampleRateHz = 44_100,
                        channelCount = 1,
                        startTimeSeconds = startTime,
                    ),
                )
            }
        } catch (t: Throwable) {
            if (running) onError("采集线程退出：${t.message ?: t::class.simpleName ?: "未知错误"}")
        }
    }
}
