@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app

import com.guitarscore.app.audio.DecodedPcmWav
import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.app.audio.decodePcm16Wav
import com.guitarscore.app.audio.practiceAudioCaptureForAcceptance
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSLock
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSThread
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.posix.memcpy
import kotlin.concurrent.Volatile

/**
 * R157：验收启动环境 `GS_PRACTICE_AUDIO_FIXTURE` 指定的 WAV 作为练习输入。
 *
 * 只在设置该环境变量时安装，并且只替换「实时校准」的采集来源；公共采集管线、
 * 起音/音高、PracticeSession、报告、转谱出口都不变。模拟器没有宿主机麦克风，
 * 因此用预录 WAV 以真实时间节奏喂入同一采集层，补 W-01/W-02 的输入段。
 */
internal fun installPracticeAudioFixtureFromEnvironment() {
    val raw = (NSProcessInfo.processInfo.environment["GS_PRACTICE_AUDIO_FIXTURE"] as? String)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: return
    val path = if (raw.startsWith("/")) raw else appDocumentsDirectory() + "/" + raw
    val bytes = fixtureBytes(NSData.dataWithContentsOfFile(path))
    val decoded = bytes?.let(::decodePcm16Wav)
    practiceAudioCaptureForAcceptance = if (decoded != null) {
        WavFixtureAudioCapture(decoded)
    } else {
        FixtureLoadErrorCapture("验收音频夹具不可读或不是 16-bit PCM WAV：$raw")
    }
}

private fun appDocumentsDirectory(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

private fun fixtureBytes(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val out = ByteArray(length)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return out
}

private class FixtureLoadErrorCapture(private val message: String) : PlatformAudioCapture {
    override val platformName: String = "WAV 回放验收输入（不可用）"
    override val estimatedLatencyMillis: Double? = null

    override fun start(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        onError(message)
        return true
    }

    override fun stop() {}
}

/**
 * 按墙钟时间一块块交付 PCM：块时间戳仍从 0 起，样本连续，不丢块。
 * 停止用同一把锁与回调串行，保证 stop 返回后不会再有一块把快照改回 RUNNING。
 */
private class WavFixtureAudioCapture(private val wav: DecodedPcmWav) : PlatformAudioCapture {
    override val platformName: String = "WAV 回放验收输入"
    override val estimatedLatencyMillis: Double? = null
    private val gate = NSLock()

    @Volatile
    private var active = false
    private var generation = 0

    override fun start(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        stop()
        if (wav.samples.isEmpty() || wav.sampleRateHz <= 0) {
            onError("验收音频夹具没有可用的样本")
            return true
        }
        gate.lock()
        active = true
        generation += 1
        val token = generation
        gate.unlock()
        val blockFrames = config.frameSizeSamples.coerceAtLeast(1)
        val samples = wav.samples
        val sampleRate = wav.sampleRateHz
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val startedAt = NSProcessInfo.processInfo.systemUptime
            var offset = 0
            while (offset < samples.size) {
                val due = startedAt + offset.toDouble() / sampleRate.toDouble()
                val now = NSProcessInfo.processInfo.systemUptime
                if (due > now) NSThread.sleepForTimeInterval(due - now)
                gate.lock()
                if (!active || token != generation) {
                    gate.unlock()
                    return@dispatch_async
                }
                val end = minOf(offset + blockFrames, samples.size)
                try {
                    onBlock(
                        CapturedPcmBlock(
                            samples = samples.copyOfRange(offset, end),
                            sampleRateHz = sampleRate,
                            channelCount = 1,
                            startTimeSeconds = offset.toDouble() / sampleRate.toDouble(),
                        ),
                    )
                } finally {
                    gate.unlock()
                }
                offset = end
            }
            gate.lock()
            if (token == generation) active = false
            gate.unlock()
        }
        return true
    }

    override fun stop() {
        gate.lock()
        active = false
        generation += 1
        gate.unlock()
    }
}
