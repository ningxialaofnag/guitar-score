package com.guitarscore.app.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import com.guitarscore.app.AndroidHost
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlin.concurrent.Volatile
import kotlin.concurrent.thread

actual fun createPlatformAudioCapture(): PlatformAudioCapture = AndroidAudioCapture()

/**
 * 安卓麦克风采集（T-0501/T-0508）：AudioRecord → 16-bit 单声道 PCM → Float 块。
 *
 * 降噪/分块/起音/音高都在 core:audio 的公共管线里，本类只搬采样。首次启动若没有
 * RECORD_AUDIO 权限，会发起系统授权并把启动排到授权回调之后；拒绝则通过 onError
 * 返回明确原因（不假装已开始）。
 */
private class AndroidAudioCapture : PlatformAudioCapture {
    override val platformName: String = "Android AudioRecord"

    override val estimatedLatencyMillis: Double?
        get() = latencyMillis

    @Volatile
    private var latencyMillis: Double? = null

    @Volatile
    private var running = false

    @Volatile
    private var record: AudioRecord? = null

    private var worker: Thread? = null
    private var deliveredSamples = 0L

    private var pendingConfig: AudioCaptureConfig? = null
    private var pendingBlock: ((CapturedPcmBlock) -> Unit)? = null
    private var pendingError: ((String) -> Unit)? = null

    override fun start(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        stop()
        val context = AndroidHost.context()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingConfig = config
            pendingBlock = onBlock
            pendingError = onError
            AndroidHost.requestPermission(
                Manifest.permission.RECORD_AUDIO,
                AndroidHost.REQUEST_RECORD_AUDIO,
            ) { granted ->
                val cfg = pendingConfig
                val block = pendingBlock
                val err = pendingError
                pendingConfig = null
                pendingBlock = null
                pendingError = null
                if (granted && cfg != null && block != null && err != null) {
                    if (!startNow(cfg, block, err)) {
                        err("无法启动安卓麦克风采集")
                    }
                } else {
                    err?.invoke("未授予麦克风权限（RECORD_AUDIO）")
                }
            }
            // 授权回调是异步的；先返回 true 表示「已开始请求」，失败由 onError 告知。
            return true
        }
        return startNow(config, onBlock, onError)
    }

    @SuppressLint("MissingPermission")
    private fun startNow(
        config: AudioCaptureConfig,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        val sampleRate = config.preferredSampleRateHz
        val frame = config.frameSizeSamples.coerceAtLeast(64)
        return try {
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) {
                onError("设备不支持 ${sampleRate}Hz 单声道 16-bit 采集")
                return false
            }
            val bufferBytes = maxOf(minBuffer, frame * 2 * 4)
            // 采集音源：Android 10+ 优先 UNPROCESSED——绕过系统 AGC、降噪与回声消除。
            // 调音/校准要的是真实波形，系统为通话做的「美化」会把衰减的泛音和微弱音头
            // 抹掉，音高判断会飘（开源调音器的共同结论，见 docs/handoff/tuner-metronome.md）。
            // 设备不支持 UNPROCESSED 时退回 MIC；初始化失败才报错。
            val sources = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaRecorder.AudioSource.UNPROCESSED)
                }
                add(MediaRecorder.AudioSource.MIC)
            }
            var created: AudioRecord? = null
            for (source in sources) {
                val candidate = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes,
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    created = candidate
                    break
                }
                candidate.release()
            }
            if (created == null) {
                onError("AudioRecord 初始化失败")
                return false
            }
            created.startRecording()
            record = created
            latencyMillis = frame.toDouble() / sampleRate * 1000.0 + 20.0
            deliveredSamples = 0L
            running = true
            worker = thread(name = "guitar-score-audio-android", isDaemon = true) {
                readLoop(created, sampleRate, frame, onBlock, onError)
            }
            true
        } catch (t: Throwable) {
            record = null
            onError("无法打开麦克风：${t.message ?: t::class.simpleName ?: "未知错误"}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun readLoop(
        recorder: AudioRecord,
        sampleRate: Int,
        frame: Int,
        onBlock: (CapturedPcmBlock) -> Unit,
        onError: (String) -> Unit,
    ) {
        val buffer = ShortArray(frame)
        try {
            while (running) {
                val read = recorder.read(buffer, 0, frame)
                if (read <= 0) continue
                val samples = FloatArray(read) { buffer[it] / 32768f }
                val startTime = deliveredSamples.toDouble() / sampleRate
                deliveredSamples += read
                onBlock(
                    CapturedPcmBlock(
                        samples = samples,
                        sampleRateHz = sampleRate,
                        channelCount = 1,
                        startTimeSeconds = startTime,
                    ),
                )
            }
        } catch (t: Throwable) {
            if (running) onError("采集线程退出：${t.message ?: t::class.simpleName ?: "未知错误"}")
        }
    }

    override fun stop() {
        running = false
        record?.let { recorder ->
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
        record = null
        worker?.join(500)
        worker = null
        latencyMillis = null
    }
}
