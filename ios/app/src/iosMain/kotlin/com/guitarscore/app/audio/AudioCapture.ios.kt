@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app.audio

import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioPCMFormatFloat32
import platform.AVFAudio.AVAudioSinkNode
import platform.AVFAudio.AVAudioSinkNodeReceiverBlock
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.AVAudioSessionRecordPermissionDenied
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.AVAudioTime
import platform.AVFAudio.IOBufferDuration
import platform.AVFAudio.availableInputs
import platform.AVFAudio.inputAvailable
import platform.AVFAudio.setActive
import platform.AVFAudio.setPreferredIOBufferDuration
import platform.AVFAudio.setPreferredSampleRate
import platform.CoreAudioTypes.AudioBufferList
import platform.Foundation.NSLog
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.CLOCK_UPTIME_RAW
import platform.posix.clock_gettime_nsec_np
import platform.posix.getenv
import kotlin.concurrent.Volatile

actual fun createPlatformAudioCapture(): PlatformAudioCapture = IosAudioCapture()

/**
 * iOS 采集（T-0501 / T-0007）：AVAudioEngine inputNode → AVAudioSinkNode。
 *
 * 为什么不用 AVAudioRecorder：它写文件、拿不到低延迟回调；为什么不用 AudioQueue：
 * AVAudioEngine 已经替我们处理了路由/中断/格式。
 *
 * 为什么从 installTapOnBus 换成 AVAudioSinkNode（2026-12-15 真机实测）：
 * AVAudioNode tap 文档写明 bufferSize 只支持 [100, 400] ms，512 帧的请求在 iPad 上
 * 被抬成 4800 帧=100 ms（实测回调 104.6 ms，N-14 的 20 ms 预算超 5 倍）。tap 是
 * 「旁路」观察者，不是音频管线的一部分。AVAudioSinkNode 是管线终端，接收引擎按
 * 会话 IO 缓冲交付的实时数据（真机 48 kHz 下 512 帧 ≈ 10.7 ms，93 次/秒）。
 * 实际每块帧数由系统决定，自检页显示实测值，不写死。
 *
 * 关键配置：
 * - category = playAndRecord，mode = measurement：关掉系统为通话准备的 AGC/降噪，
 *   把原始信号交给 T-0502；自检页显示的电平才是「麦克风真正听到的」。
 * - preferredIOBufferDuration = 5 ms，preferredSampleRate = 44.1 kHz；实际值以
 *   session 激活后的 IOBufferDuration 与 inputFormat 为准，不假装一定生效。
 * - 权限走 AVAudioSession.requestRecordPermission；异步结果回到主线程再起引擎。
 *
 * 真机端到端延迟（声学 → 回调）没有仪器测，这里只给结构性估计：
 * IOBufferDuration + inputNode.presentationLatency + 2 ms 调度余量。
 * 这个数字在自检页明确标成「结构估计」，不冒充实测。
 */
private class IosAudioCapture : PlatformAudioCapture {
    override val platformName: String = "AVAudioEngine + AVAudioSinkNode (iOS)"

    private val session = AVAudioSession.sharedInstance()
    private var engine: AVAudioEngine? = null
    private var sinkNode: AVAudioSinkNode? = null

    @Volatile
    private var deliveredSamples = 0L

    @Volatile
    private var latencyMillis: Double? = null

    override val estimatedLatencyMillis: Double? get() = latencyMillis

    // T-0007：每次输入回调按 AVFAudio 的 hostTime 实时计算「块首样本时刻 → 回调执行」。
    // 只在回调线程更新，界面读引用；数值是观测值，不是结构估计。
    @Volatile
    private var measured: MeasuredCaptureLatency? = null

    override val measuredCaptureLatency: MeasuredCaptureLatency? get() = measured

    override fun start(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        stop()
        val permission = session.recordPermission
        when (permission) {
            AVAudioSessionRecordPermissionGranted -> {
                startEngine(config, onBlock, onError)
                return true
            }

            AVAudioSessionRecordPermissionDenied -> {
                onError("麦克风权限被拒绝；到「设置 → 吉他谱务 → 麦克风」打开")
                return false
            }
        }

        session.requestRecordPermission { granted ->
            dispatch_async(dispatch_get_main_queue()) {
                if (granted) {
                    startEngine(config, onBlock, onError)
                } else {
                    onError("麦克风权限被拒绝；到「设置 → 吉他谱务 → 麦克风」打开")
                }
            }
        }
        return true
    }

    override fun stop() {
        val current = engine
        if (current != null) {
            try {
                current.stop()
            } catch (_: Throwable) {
            }
        }
        engine = null
        sinkNode = null
        try {
            session.setActive(false, error = null)
        } catch (_: Throwable) {
        }
        latencyMillis = null
        measured = null
    }

    private fun startEngine(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (engine != null) return
        // 无头 CoreSimulator 会报告一个“可用”的输入设备，但 AVAudioEngine 初始化时
        // CoreAudio RPC 会死锁并 abort 整个进程（实测 iOS 26.5 模拟器）。这里显式
        // 拒绝模拟器实时采集：宁可显示错误，也不能让应用闪退。真机不受影响。
        val simulator = getenv("SIMULATOR_DEVICE_NAME") != null ||
            getenv("SIMULATOR_UDID") != null
        if (simulator) {
            onError("iOS 模拟器没有可用的实时麦克风输入；请用真机验收采集。核心降噪/分块已由 JVM 测试覆盖。")
            return
        }
        try {
            NSLog("T-0501: setCategory playAndRecord/measurement start")
            var categoryOk = session.setCategory(
                category = AVAudioSessionCategoryPlayAndRecord,
                mode = AVAudioSessionModeMeasurement,
                options = 0uL,
                error = null,
            )
            if (!categoryOk) {
                NSLog("T-0501: measurement mode failed, retry plain playAndRecord")
                categoryOk = session.setCategory(AVAudioSessionCategoryPlayAndRecord, error = null)
            }
            if (!categoryOk) {
                onError("无法配置录音会话（AVAudioSession.setCategory 失败）")
                return
            }
            session.setPreferredSampleRate(config.preferredSampleRateHz.toDouble(), error = null)
            session.setPreferredIOBufferDuration(0.005, error = null)
            val activeOk = session.setActive(true, error = null)
            if (!activeOk) {
                onError("无法激活录音会话（可能被其他 App 占用）")
                return
            }
            val inputs = session.availableInputs
            if (!session.inputAvailable || inputs.isNullOrEmpty()) {
                // 无头模拟器没有接宿主麦克风时，AVAudioEngine.inputNode 会卡在
                // CoreAudio RPC 上直到系统 abort；必须在创建引擎前拦住。
                onError("没有可用的麦克风输入（模拟器需在 I/O → Audio Input 选宿主麦克风；真机请检查权限）")
                return
            }
            NSLog("T-0501: session active, creating engine")
            val audioEngine = AVAudioEngine()
            val input = audioEngine.inputNode
            NSLog("T-0501: input node ready")
            val format = input.inputFormatForBus(0u)
            if (format.commonFormat != AVAudioPCMFormatFloat32) {
                onError("输入格式不是 Float32（commonFormat=${format.commonFormat}），本版不支持")
                return
            }
            val sampleRate = format.sampleRate
            val channels = format.channelCount.toInt().coerceAtLeast(1)
            // 输入格式由系统决定（真机 48 kHz）。采样率如实上报，T-0502 用
            // sample_rate_hz 换算时间，不写死 44.1 kHz。
            val interleavedFormat = format.interleaved
            val receiver: AVAudioSinkNodeReceiverBlock = { timestamp, frameCount, audioBufferList ->
                recordCallbackLatency(timestamp?.pointed?.mHostTime)
                val frames = frameCount.toInt()
                val list: AudioBufferList? = audioBufferList?.pointed
                if (frames > 0 && list != null) {
                    val bufferCount = list.mNumberBuffers.toInt()
                    val buffers = list.mBuffers
                    val pcm = FloatArray(frames * channels)
                    if (interleavedFormat) {
                        val samples = buffers[0].mData?.reinterpret<FloatVar>()
                        if (samples != null) {
                            val total = frames * channels
                            for (i in 0 until total) pcm[i] = samples[i]
                        }
                    } else {
                        for (channel in 0 until minOf(bufferCount, channels)) {
                            val samples = buffers[channel].mData?.reinterpret<FloatVar>() ?: continue
                            for (frame in 0 until frames) {
                                pcm[frame * channels + channel] = samples[frame]
                            }
                        }
                    }
                    val startTime = deliveredSamples.toDouble() / sampleRate
                    deliveredSamples += frames.toLong()
                    onBlock(
                        CapturedPcmBlock(
                            samples = pcm,
                            sampleRateHz = sampleRate.toInt(),
                            channelCount = channels,
                            startTimeSeconds = startTime,
                        ),
                    )
                }
                0
            }
            val sink = AVAudioSinkNode(receiver)
            audioEngine.attachNode(sink)
            audioEngine.connect(input, to = sink, format = format)

            audioEngine.prepare()
            val started = audioEngine.startAndReturnError(null)
            if (!started) {
                onError("AVAudioEngine 启动失败（可能被其他录音占用）")
                return
            }
            sinkNode = sink
            deliveredSamples = 0
            measured = null
            latencyMillis =
                (session.IOBufferDuration * 1000.0) +
                    (input.presentationLatency * 1000.0) +
                    2.0
            engine = audioEngine
        } catch (t: Throwable) {
            onError("iOS 采集启动失败：${t.message ?: t::class.simpleName ?: "未知错误"}")
        }
    }

    /**
     * T-0007：输入接收块的 timestamp 是这块首样本进入系统的时刻（AudioTimeStamp.mHostTime，
     * 与 mach_absolute_time / CLOCK_UPTIME_RAW 同一时基）；回调里读 CLOCK_UPTIME_RAW 得到
     * 它交到我们手上的时刻。差值就是「采集 → 回调」实测延迟。
     * 首块或时钟异常（差值 < 0）不计入，避免把系统时钟抖动写成负延迟。
     */
    private fun recordCallbackLatency(hostTime: ULong?) {
        if (hostTime == null || hostTime == 0UL) return
        val nowNanos = clock_gettime_nsec_np(CLOCK_UPTIME_RAW.toUInt())
        val nowMillis = nowNanos.toDouble() / 1_000_000.0
        val millis = nowMillis - AVAudioTime.secondsForHostTime(hostTime) * 1000.0
        if (millis.isNaN() || millis < 0.0 || millis > 5_000.0) return
        val previous = measured
        val count = (previous?.samples ?: 0L) + 1
        val total = (previous?.avgMillis ?: 0.0) * (count - 1) + millis
        measured = MeasuredCaptureLatency(
            lastMillis = millis,
            avgMillis = total / count,
            minMillis = minOf(previous?.minMillis ?: millis, millis),
            maxMillis = maxOf(previous?.maxMillis ?: millis, millis),
            samples = count,
        )
    }
}
