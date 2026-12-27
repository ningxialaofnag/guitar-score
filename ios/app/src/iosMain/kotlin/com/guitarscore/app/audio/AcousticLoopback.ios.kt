@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app.audio

import com.guitarscore.core.audio.AudioCaptureConfig
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.get
import kotlinx.cinterop.set
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import kotlin.concurrent.Volatile
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPlayerNode
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.AVAudioSessionRecordPermissionDenied
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.AVAudioSinkNode
import platform.AVFAudio.AVAudioSinkNodeReceiverBlock
import platform.AVFAudio.AVAudioTime
import platform.AVFAudio.setActive
import platform.AVFAudio.setPreferredIOBufferDuration
import platform.CoreAudioTypes.AudioBufferList
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSLog
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.writeToFile
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.posix.CLOCK_UPTIME_RAW
import platform.posix.clock_gettime_nsec_np
import platform.posix.getenv
import platform.posix.usleep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

actual fun createAcousticLoopback(): AcousticLoopback = IosAcousticLoopback()

/**
 * T-0007 声学回环自检（iPad 真机）：同一个 AVAudioEngine 上挂播放节点与输入 sink，
 * 由播放节点渲染一段 1.8 kHz 点击，再从麦克风回调里找同一起音。
 *
 * 为什么用同一个引擎：采集与回放各起一个 AVAudioEngine 会抢同一个 AVAudioSession；
 * 播放节点还能给出「该点击被渲染的 hostTime」（lastRenderTime + playerTimeForNodeTime），
 * 不用把 `play()` 的调度等待算进时延。
 *
 * 为什么只在真机：无头 CoreSimulator 的 AVAudioEngine 输入路径会 abort（见 AudioCapture.ios.kt）。
 * 模拟器与 JVM/Android 明确返回不可用。
 *
 * 口径与限制：
 * - roundTrip = 输入回调里检测到起音的 hostTime − 播放节点渲染起音的 hostTime；
 *   含输出设备/驱动、空气传播、输入设备/驱动，不含 App 调度。
 * - 设备在扬声器路由、未戴耳机时才有意义；有耳机时声音可能只走耳机或根本到不了麦克风。
 * - 自动阈值按播放前的环境峰值自适应（≥0.025、≤0.2），环境特别吵时可能检不到。
 */
private class IosAcousticLoopback : AcousticLoopback {
    override val platformName: String = "AVAudioEngine 扬声器→麦克风（iOS 真机）"

    override val available: Boolean
        get() = getenv("SIMULATOR_DEVICE_NAME") == null && getenv("SIMULATOR_UDID") == null

    override fun run(trials: Int, onResult: (AcousticLoopbackResult) -> Unit) {
        if (!available) {
            onResult(
                unavailableAcousticLoopback(
                    platformName,
                    "iOS 模拟器没有可用的实时音频输入，声学回环请在 iPad 真机测。",
                ),
            )
            return
        }
        val count = trials.coerceIn(1, 10)
        val session = AVAudioSession.sharedInstance()
        when (session.recordPermission) {
            AVAudioSessionRecordPermissionGranted -> startOnWorker(count, onResult)
            AVAudioSessionRecordPermissionDenied -> onResult(
                AcousticLoopbackResult(
                    platformName = platformName,
                    attempts = 0,
                    roundTripMillis = emptyList(),
                    triggerMillis = emptyList(),
                    failures = 0,
                    outputVolume = null,
                    message = "麦克风权限被拒绝；到「设置 → 隐私与安全性 → 麦克风」打开后再测。",
                ),
            )
            else -> session.requestRecordPermission { granted ->
                dispatch_async(dispatch_get_main_queue()) {
                    if (granted) {
                        startOnWorker(count, onResult)
                    } else {
                        onResult(
                            AcousticLoopbackResult(
                                platformName = platformName,
                                attempts = 0,
                                roundTripMillis = emptyList(),
                                triggerMillis = emptyList(),
                                failures = 0,
                                outputVolume = null,
                                message = "麦克风权限被拒绝；到「设置 → 隐私与安全性 → 麦克风」打开后再测。",
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun startOnWorker(trials: Int, onResult: (AcousticLoopbackResult) -> Unit) {
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val result = try {
                measure(trials)
            } catch (t: Throwable) {
                AcousticLoopbackResult(
                    platformName = platformName,
                    attempts = 0,
                    roundTripMillis = emptyList(),
                    triggerMillis = emptyList(),
                    failures = 0,
                    outputVolume = null,
                    message = "声学回环自检异常：${t.message ?: t::class.simpleName ?: "未知错误"}",
                )
            }
            NSLog("T-0007 loopback: ${result.message}")
            saveDiagnostic(result)
            dispatch_async(dispatch_get_main_queue()) { onResult(result) }
        }
    }

    /**
     * 真机验收时把结果落到 `Documents/loopback-check.txt`，用 devicectl copy 取回，
     * 不依赖截图上那小字号的 OCR；文件只存诊断文本，不碰曲库。
     */
    private fun saveDiagnostic(result: AcousticLoopbackResult) {
        try {
            val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
            val docs = (dirs.firstOrNull() as? String) ?: return
            val text = buildString {
                appendLine("T-0007 acoustic loopback (speaker -> microphone)")
                appendLine("platform=${result.platformName}")
                appendLine("attempts=${result.attempts} failures=${result.failures}")
                appendLine("roundTripMedianMs=${result.medianRoundTripMillis}")
                appendLine("roundTripMillis=${result.roundTripMillis.joinToString(",")}")
                appendLine("triggerMedianMs=${result.medianTriggerMillis}")
                appendLine("triggerMillis=${result.triggerMillis.joinToString(",")}")
                appendLine("outputPresentationLatencyMs=${result.outputPresentationLatencyMillis}")
                appendLine("inputPresentationLatencyMs=${result.inputPresentationLatencyMillis}")
                appendLine("message=${result.message}")
            }
            val bytes = text.encodeToByteArray()
            val data = bytes.usePinned { pinned ->
                NSData.dataWithBytes(bytes = pinned.addressOf(0), length = bytes.size.toULong())
            }
            data.writeToFile(docs + "/loopback-check.txt", atomically = true)
            NSLog("T-0007 loopback: wrote Documents/loopback-check.txt")
        } catch (_: Throwable) {
            // 诊断文件写失败不影响界面上的结果。
        }
    }

    private fun measure(trials: Int): AcousticLoopbackResult {
        val session = AVAudioSession.sharedInstance()
        var engine: AVAudioEngine? = null
        var player: AVAudioPlayerNode? = null
        try {
            val categoryOk = session.setCategory(
                category = AVAudioSessionCategoryPlayAndRecord,
                mode = AVAudioSessionModeMeasurement,
                options = AVAudioSessionCategoryOptionDefaultToSpeaker,
                error = null,
            )
            if (!categoryOk && !session.setCategory(AVAudioSessionCategoryPlayAndRecord, error = null)) {
                return failure("无法配置音频会话（AVAudioSession.setCategory 失败）")
            }
            session.setPreferredIOBufferDuration(0.005, error = null)
            if (!session.setActive(true, error = null)) {
                return failure("无法激活音频会话（可能被其他 App 占用）")
            }
            val volume: Double? = null

            val audioEngine = AVAudioEngine()
            val input = audioEngine.inputNode
            val inputFormat = input.inputFormatForBus(0u)
            val sampleRate = inputFormat.sampleRate
            if (sampleRate <= 0.0) return failure("输入采样率无效（$sampleRate）")

            val state = InputState(inputFormat.interleaved, inputFormat.channelCount.toInt().coerceAtLeast(1), sampleRate)
            val receiver: AVAudioSinkNodeReceiverBlock = { timestamp, frameCount, audioBufferList ->
                state.consume(timestamp?.pointed?.mHostTime, frameCount.toInt(), audioBufferList)
                0
            }
            val sink = AVAudioSinkNode(receiver)
            val node = AVAudioPlayerNode()
            audioEngine.attachNode(sink)
            audioEngine.attachNode(node)
            audioEngine.connect(input, to = sink, format = inputFormat)
            val clickFormat = AVAudioFormat(standardFormatWithSampleRate = sampleRate, channels = 1u)
            audioEngine.connect(node, to = audioEngine.mainMixerNode, format = clickFormat)
            audioEngine.prepare()
            if (!audioEngine.startAndReturnError(null)) {
                return failure("AVAudioEngine 启动失败（可能被其他 App 占用麦克风）")
            }
            engine = audioEngine
            player = node
            val outputPresentationMillis = audioEngine.outputNode.presentationLatency * 1000.0
            val inputPresentationMillis = input.presentationLatency * 1000.0

            // 播放前 200 ms 只看环境，确定自适应阈值；这期间不发声音。
            state.calibrating = true
            usleep(250_000u)
            state.calibrating = false
            state.threshold = (state.ambientPeak * 3.0 + 0.01).coerceIn(0.025, 0.2)
            val threshold = state.threshold

            val click = buildClickBuffer(clickFormat, sampleRate)
            val roundTrips = ArrayList<Double>()
            val triggers = ArrayList<Double>()
            var failures = 0

            for (trial in 0 until trials) {
                state.onsetHostSeconds = null
                state.armed = true
                node.stop()
                node.scheduleBuffer(click, atTime = null, options = 0u, completionHandler = null)
                val triggerHost = nowHostSeconds()
                node.play()

                // 播放节点开始渲染后尽早把「player 样本 0 的 hostTime」记下来：
                // 40 ms 的点击播完后 playerTime 可能失效，等到检测完再算会丢映射。
                var renderHost: Double? = null
                var waitedMs = 0
                while (state.onsetHostSeconds == null && waitedMs < 800) {
                    if (renderHost == null) renderHost = playerSampleZeroHost(node)
                    usleep(2_000u)
                    waitedMs += 2
                }
                if (renderHost == null) renderHost = playerSampleZeroHost(node)
                val detected = state.onsetHostSeconds
                state.armed = false
                node.stop()

                if (detected == null) {
                    failures++
                } else {
                    val trigger = (detected - triggerHost) * 1000.0
                    if (trigger in 0.0..1000.0) triggers += trigger
                    if (renderHost != null) {
                        val roundTrip = (detected - renderHost) * 1000.0
                        if (roundTrip in 0.0..500.0) roundTrips += roundTrip
                    }
                }
                usleep(300_000u)
            }

            val triggerMedian = medianOf(triggers)
            val scheduleDelay = if (triggerMedian != null && roundTrips.isNotEmpty()) {
                triggerMedian - medianOf(roundTrips)!!
            } else null
            val body = buildString {
                if (roundTrips.isNotEmpty()) {
                    append("声学回环实测（渲染起音→麦克风捕获）：${trials} 次中 ${roundTrips.size} 次检出；")
                    append("中位 ${fmt1(roundTrips.sorted()[roundTrips.size / 2])} ms；")
                    append("全部 ${roundTrips.joinToString(", ") { fmt1(it) }} ms。")
                    append("阈值 ${fmt1(threshold * 100.0)}% 满幅。")
                    if (scheduleDelay != null) {
                        append("调用 play()→渲染起点中位 ${fmt1(scheduleDelay)} ms（调度，不计入回环）；")
                    }
                    append("引擎报告输出呈现延迟 ${fmt1(outputPresentationMillis)} ms、输入 ${fmt1(inputPresentationMillis)} ms。")
                } else if (triggers.isNotEmpty()) {
                    append("播放节点时间映射不可用，只有第二口径（调用 play()→捕获）：")
                    append("${triggers.joinToString(", ") { fmt1(it) }} ms（偏大，含调度）。")
                } else {
                    append("未检测到回声：确认音量没有静音、没有插入耳机/蓝牙，且保护壳没有堵住麦克风。")
                    append("（尝试 $trials 次，环境峰值 ${fmt1(state.ambientPeak * 100.0)}% 满幅）")
                }
                if (roundTrips.isNotEmpty() && failures > 0) append(" 另有 $failures 次未检出。")
            }
            finalizeAudio(engine, session)
            return AcousticLoopbackResult(
                platformName = platformName,
                attempts = trials,
                roundTripMillis = roundTrips,
                triggerMillis = triggers,
                failures = failures,
                outputVolume = null,
                message = body,
                outputPresentationLatencyMillis = outputPresentationMillis,
                inputPresentationLatencyMillis = inputPresentationMillis,
            )
        } finally {
            player?.let { try { it.stop() } catch (_: Throwable) {} }
            finalizeAudio(engine, session)
        }
    }

    private fun failure(message: String): AcousticLoopbackResult = AcousticLoopbackResult(
        platformName = platformName,
        attempts = 0,
        roundTripMillis = emptyList(),
        triggerMillis = emptyList(),
        failures = 0,
        outputVolume = null,
        message = message,
    )

    private fun finalizeAudio(engine: AVAudioEngine?, session: AVAudioSession) {
        if (engine != null) {
            try {
                engine.stop()
            } catch (_: Throwable) {
            }
        }
        try {
            session.setActive(false, error = null)
        } catch (_: Throwable) {
        }
    }

    /**
     * 播放节点已渲染的当前位置换算回「player 样本 0」的 hostTime。
     * 还没开始渲染（playerTime 为 null）时返回 null，让调用方下一轮再试。
     */
    private fun playerSampleZeroHost(node: AVAudioPlayerNode): Double? {
        val lastRender = node.lastRenderTime ?: return null
        val playerTime = node.playerTimeForNodeTime(lastRender) ?: return null
        if (playerTime.sampleRate <= 0.0) return null
        val renderAt = AVAudioTime.secondsForHostTime(lastRender.hostTime)
        return renderAt - playerTime.sampleTime.toDouble() / playerTime.sampleRate
    }

    private fun buildClickBuffer(format: AVAudioFormat, sampleRate: Double): AVAudioPCMBuffer {
        val durationSeconds = 0.04
        val frames = (sampleRate * durationSeconds).toInt().coerceAtLeast(16)
        val buffer = AVAudioPCMBuffer(pCMFormat = format, frameCapacity = frames.toUInt())
        buffer.frameLength = frames.toUInt()
        val channel = buffer.floatChannelData?.pointed?.value ?: return buffer
        val rampFrames = (sampleRate * 0.001).toInt().coerceAtLeast(1)
        for (i in 0 until frames) {
            val ramp = min(1.0, (i + 1).toDouble() / rampFrames)
            channel[i] = (0.6 * ramp * sin(2.0 * PI * 1800.0 * i / sampleRate)).toFloat()
        }
        return buffer
    }

    private fun nowHostSeconds(): Double =
        clock_gettime_nsec_np(CLOCK_UPTIME_RAW.toUInt()).toDouble() / 1_000_000_000.0

    private fun medianOf(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    private fun fmt1(value: Double): String {
        val scaled = kotlin.math.round(value * 10.0) / 10.0
        return if (scaled == scaled.toLong().toDouble()) "${scaled.toLong()}.0" else scaled.toString()
    }
}

/**
 * 输入回调与试验线程共享的状态。回调只写 [onsetHostSeconds]（只写第一次）与
 * [ambientPeak]；试验线程在两次试验之间重置。所有写者/读者都通过 @Volatile 可见。
 */
private class InputState(
    private val interleaved: Boolean,
    private val channelCount: Int,
    private val sampleRate: Double,
) {
    @Volatile var calibrating: Boolean = false
    @Volatile var armed: Boolean = false
    @Volatile var onsetHostSeconds: Double? = null
    @Volatile var ambientPeak: Double = 0.0
    @Volatile var threshold: Double = 0.05

    fun consume(hostTime: ULong?, frameCount: Int, audioBufferList: CPointer<AudioBufferList>?) {
        if (hostTime == null || hostTime == 0UL || frameCount <= 0) return
        if (!calibrating && !armed) return
        val list = audioBufferList?.pointed ?: return
        val buffers = list.mBuffers
        val data = buffers[0].mData?.reinterpret<FloatVar>() ?: return
        val stride = if (interleaved) channelCount else 1
        val hostSeconds = AVAudioTime.secondsForHostTime(hostTime)
        var i = 0
        while (i < frameCount) {
            val value = abs(data[i * stride].toDouble())
            if (calibrating) {
                if (value > ambientPeak) ambientPeak = value
            } else if (armed && onsetHostSeconds == null && value > threshold) {
                onsetHostSeconds = hostSeconds + i.toDouble() / sampleRate
                return
            }
            i++
        }
    }
}
