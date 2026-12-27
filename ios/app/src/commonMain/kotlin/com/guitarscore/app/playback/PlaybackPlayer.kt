package com.guitarscore.app.playback

/**
 * 平台音频输出缝（T-0401）。
 *
 * 接口故意只暴露「时钟 + 传输控制」：
 * - [positionSeconds] 是**音频时钟**的当前播放位置，不是墙上时钟。光标只按它算，
 *   所以暂停/降速/循环都不会让光标与声音分家；
 * - 音频内容只以 WAV 字节传入，音源实现（合成/采样/MIDI）可以整体替换。
 *
 * 线程：调用方在 UI 线程调用；实现内部负责与平台播放器同步。
 */
interface PlaybackAudio {
    /** 已装入一段可播放音频。 */
    val isLoaded: Boolean

    /** 音频时钟当前位置（秒，原速时间轴）。 */
    val positionSeconds: Double

    /** 当前音频总时长（秒）。 */
    val durationSeconds: Double

    /** 底层是否真的在走。平台播放器到达 WAV 末尾会自然停下，循环时必须重新 play。 */
    val isPlaying: Boolean

    /** 播放速率（1.0 = 原速）；设置后立即生效。 */
    var rate: Double

    /** 装入 WAV 字节；失败返回 false，不抛异常（例如模拟器没有音频设备）。 */
    fun loadWav(bytes: ByteArray): Boolean

    /**
     * R34：装入本机已有音频文件（README 音频轨用）。平台解码器支持的范围由系统决定；
     * 失败返回 false，未实现该能力的平台沿用默认的 false。
     */
    fun loadFile(path: String): Boolean = false

    /** 开始/继续播放；返回平台是否接受播放。 */
    fun play(): Boolean

    fun pause()

    fun stop()

    fun seekTo(seconds: Double)

    fun release()
}

/** 平台缝：iOS 用 AVAudioPlayer；jvm 目标只跑单元测试，用静默实现。 */
expect fun createPlaybackAudio(): PlaybackAudio

/** 播放状态机。 */
enum class PlaybackState { EMPTY, READY, PLAYING, PAUSED, ENDED }

/** 循环区间（秒，原速时间轴）。 */
data class PlaybackLoop(val startSeconds: Double, val endSeconds: Double) {
    init {
        require(startSeconds.isFinite() && endSeconds.isFinite() && startSeconds >= 0.0) {
            "循环区间非法：[$startSeconds, $endSeconds]"
        }
        require(endSeconds > startSeconds) { "循环终点必须晚于起点：[$startSeconds, $endSeconds]" }
    }
}

/**
 * 播放器（T-0401）：音频时钟 → 光标线性序号。
 *
 * 同步策略只有一条：**光标时刻永远从 [PlaybackAudio.positionSeconds] 读**，
 * 再交给 [PlaybackPlan.cursorLinearIndexAt]。不按帧数累加、不按墙上时钟推算，
 * 所以音频缓冲/卡顿只会让光标慢一点，不会越走越偏。
 *
 * 循环与逐步提速：每绕回循环起点一次，速率加 [speedUpStep]（封顶 [speedUpMaxRate]），
 * 用来「循环练、每遍快一点」。速率改变交给平台播放器（AVAudioPlayer.rate）。
 */
class PlaybackPlayer(
    private val plan: PlaybackPlan,
    private val audio: PlaybackAudio,
) {
    var state: PlaybackState = PlaybackState.EMPTY
        private set

    /** 当前速率（1.0 = 原速）。 */
    var rate: Double = 1.0
        private set

    /** 循环区间；null = 不循环，播到曲末停止。 */
    var loop: PlaybackLoop? = null
        private set

    private var speedUpStep: Double = 0.0
    private var speedUpMaxRate: Double = 1.0
    private var sawAudioPlaying = false

    /** 已完成的循环次数（每绕回一次 +1）。 */
    var loopCount: Int = 0
        private set

    val isPlaying: Boolean get() = state == PlaybackState.PLAYING
    val durationSeconds: Double get() = plan.totalSeconds

    /** 当前音频时钟位置（夹在 0..总时长内，便于 UI 显示）。 */
    val positionSeconds: Double
        get() = audio.positionSeconds.coerceIn(0.0, maxOf(plan.totalSeconds, 0.0))

    /** 装入音频字节（调用 [PlaybackAudioSynth.synthesizeWav] 的产物）。 */
    fun loadWav(bytes: ByteArray): Boolean {
        val ok = audio.loadWav(bytes)
        state = if (ok) PlaybackState.READY else PlaybackState.EMPTY
        return ok
    }

    /** 手动设定速率（0.25–2.0）；循环提速从当前速率继续加。 */
    fun setRate(value: Double) {
        rate = value.coerceIn(MIN_RATE, MAX_RATE)
        audio.rate = rate
    }

    /**
     * 设置循环。`speedUpStep` > 0 时每绕回一次加一档，最高到 `speedUpMaxRate`。
     * 传 null 取消循环（当前速率保留，不再自动提）。
     */
    fun setLoop(region: PlaybackLoop?, speedUpStep: Double = 0.0, speedUpMaxRate: Double = 1.0) {
        loop = region
        this.speedUpStep = if (region == null) 0.0 else speedUpStep.coerceAtLeast(0.0)
        this.speedUpMaxRate = speedUpMaxRate.coerceIn(MIN_RATE, MAX_RATE)
    }

    /** 开始或继续播放。空计划或音频未装入返回 false。 */
    fun start(): Boolean {
        if (plan.events.isEmpty()) return false
        if (state == PlaybackState.EMPTY) return false
        if (state == PlaybackState.ENDED ||
            audio.positionSeconds >= plan.totalSeconds - TIME_EPSILON
        ) {
            audio.seekTo(0.0)
        }
        audio.rate = rate
        val accepted = audio.play()
        if (accepted) {
            state = PlaybackState.PLAYING
            sawAudioPlaying = audio.isPlaying
        }
        return accepted
    }

    fun pause() {
        if (state != PlaybackState.PLAYING) return
        audio.pause()
        state = PlaybackState.PAUSED
        sawAudioPlaying = false
    }

    fun stop() {
        audio.stop()
        audio.seekTo(0.0)
        loopCount = 0
        sawAudioPlaying = false
        state = if (audio.isLoaded) PlaybackState.READY else PlaybackState.EMPTY
    }

    /** 定位到原速时间轴上的秒数；结束态定位后变回暂停态（可再次 [start]）。 */
    fun seekTo(seconds: Double) {
        val target = seconds.coerceIn(0.0, maxOf(plan.totalSeconds, 0.0))
        audio.seekTo(target)
        if (state == PlaybackState.ENDED) state = PlaybackState.PAUSED
    }

    /** 定位到某一线性事件（对齐到它的起点）。 */
    fun seekToLinearIndex(linearIndex: Int) {
        plan.onsetSecondsOf(linearIndex)?.let { seekTo(it) }
    }

    /**
     * 当前光标所在线性序号（直接读音频时钟）。
     * 必须在 UI 绘制/帧回调里调用才拿得到最新音频时钟。
     */
    fun cursorLinearIndex(): Int = plan.cursorLinearIndexAt(audio.positionSeconds)

    /**
     * 帧循环调用：处理循环绕回 / 曲末停止 / 逐步提速，返回当前光标线性序号。
     *
     * 不依赖调用频率——即使某帧丢了，位置仍然从音频时钟读，不会累积误差。
     */
    fun update(): Int {
        if (state == PlaybackState.PLAYING) {
            if (audio.isPlaying) sawAudioPlaying = true
            val position = audio.positionSeconds
            val currentLoop = loop
            if (currentLoop != null) {
                val reachedEnd = position >= currentLoop.endSeconds - TIME_EPSILON
                // 真机/模拟器的 AVAudioPlayer 与 Android MediaPlayer 到达 WAV 末尾时会停掉底层播放，
                // 单靠「位置 >= 终点」这一帧可能抓不到（AV 还会把 currentTime 报回 0）。所以平台一旦
                // 从「确实在播」变成「不在播」也要绕回；先 seek 再 play 才真的重新出声。
                val stoppedAtEnd = sawAudioPlaying && !audio.isPlaying
                if (reachedEnd || stoppedAtEnd) {
                    audio.seekTo(currentLoop.startSeconds)
                    if (stoppedAtEnd) {
                        audio.play()
                        sawAudioPlaying = audio.isPlaying
                    }
                    loopCount += 1
                    if (speedUpStep > 0.0) {
                        val next = (rate + speedUpStep).coerceAtMost(speedUpMaxRate)
                        if (next != rate) {
                            rate = next
                            audio.rate = rate
                        }
                    }
                }
            } else if (
                position >= plan.totalSeconds - TIME_EPSILON ||
                // AVAudioPlayer 在 WAV 末尾自然停后会先报告 currentTime = 0、isPlaying = false，
                // 单看位置看不到已经播完。这里沿用循环分支的「由在播转为停」判定，
                // 否则无循环时状态会永远停在 PLAYING，曲目单续播也等不到自然结尾。
                (sawAudioPlaying && !audio.isPlaying)
            ) {
                audio.pause()
                state = PlaybackState.ENDED
                sawAudioPlaying = false
            }
        }
        return cursorLinearIndex()
    }

    fun release() {
        audio.release()
        state = PlaybackState.EMPTY
    }

    companion object {
        const val MIN_RATE: Double = 0.25
        const val MAX_RATE: Double = 2.0
        private const val TIME_EPSILON = 1e-6
    }
}
