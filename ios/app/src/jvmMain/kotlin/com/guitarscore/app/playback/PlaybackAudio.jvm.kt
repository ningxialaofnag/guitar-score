package com.guitarscore.app.playback

/**
 * jvm 目标只用来跑外壳单元测试（不产出可运行安装包），这里给出**静默**实现：
 * 不发声、位置恒为 0。
 *
 * 播放器状态机、音频时钟驱动光标的逻辑全部在 commonMain，用 commonTest 里的
 * `FakePlaybackAudio` 逐条断言；真实发声由 iOS 的 `PlaybackAudio.ios.kt` 负责。
 */
actual fun createPlaybackAudio(): PlaybackAudio = SilentPlaybackAudio()

private class SilentPlaybackAudio : PlaybackAudio {
    private var loaded = false
    private var rateValue = 1.0
    private var playing = false

    override val isLoaded: Boolean get() = loaded
    override val positionSeconds: Double get() = 0.0
    override val durationSeconds: Double get() = 0.0
    override val isPlaying: Boolean get() = playing
    override var rate: Double
        get() = rateValue
        set(value) {
            rateValue = value
        }

    override fun loadWav(bytes: ByteArray): Boolean {
        loaded = bytes.isNotEmpty()
        return loaded
    }

    override fun play(): Boolean {
        playing = loaded
        return loaded
    }

    override fun pause() {
        playing = false
    }

    override fun stop() {
        playing = false
    }

    override fun seekTo(seconds: Double) = Unit

    override fun release() {
        loaded = false
        playing = false
    }
}
