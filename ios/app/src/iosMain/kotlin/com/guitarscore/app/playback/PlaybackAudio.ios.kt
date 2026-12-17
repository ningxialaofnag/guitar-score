@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app.playback

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes

actual fun createPlaybackAudio(): PlaybackAudio = IosPlaybackAudio()

/**
 * iOS 音频输出（T-0401）：AVAudioPlayer 播放内存里的 WAV 字节。
 *
 * 为什么用 AVAudioPlayer 而不是 AVAudioEngine：
 * - 本卡音源是「整首合成成一段 WAV」，AVAudioPlayer 正好；
 * - `currentTime` 就是音频时钟，光标直接读它，不另搭计时器；
 * - 实现与测试成本低，模拟器上也能出声。
 * 代价是整首音频在内存里（22.05 kHz 单声道 16-bit 约 44 KB/秒），后续换流式
 * 引擎时只需替换本类。
 */
private class IosPlaybackAudio : PlaybackAudio {
    private var player: AVAudioPlayer? = null
    private var loadedData: NSData? = null
    private var rateValue: Double = 1.0

    override val isLoaded: Boolean get() = player != null
    override val positionSeconds: Double get() = player?.currentTime ?: 0.0
    override val durationSeconds: Double get() = player?.duration ?: 0.0

    override val isPlaying: Boolean get() = player?.isPlaying() ?: false

    override var rate: Double
        get() = rateValue
        set(value) {
            rateValue = value.coerceIn(0.25, 2.0)
            player?.let { p ->
                p.enableRate = true
                p.rate = rateValue.toFloat()
            }
        }

    override fun loadWav(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        return try {
            val data = bytes.usePinned { pinned ->
                NSData.dataWithBytes(bytes = pinned.addressOf(0), length = bytes.size.toULong())
            }
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            session.setActive(true, error = null)
            val created = AVAudioPlayer(data = data, error = null)
            created.enableRate = true
            created.rate = rateValue.toFloat()
            created.prepareToPlay()
            loadedData = data
            player = created
            true
        } catch (t: Throwable) {
            loadedData = null
            player = null
            false
        }
    }

    override fun loadFile(path: String): Boolean {
        if (path.isBlank()) return false
        return try {
            val url = NSURL.fileURLWithPath(path)
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            session.setActive(true, error = null)
            val created = AVAudioPlayer(contentsOfURL = url, error = null)
            created.enableRate = true
            created.rate = rateValue.toFloat()
            created.prepareToPlay()
            player?.stop()
            loadedData = null
            player = created
            true
        } catch (t: Throwable) {
            loadedData = null
            player = null
            false
        }
    }

    override fun play(): Boolean {
        val p = player ?: return false
        p.rate = rateValue.toFloat()
        return p.play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun stop() {
        player?.stop()
        player?.currentTime = 0.0
    }

    override fun seekTo(seconds: Double) {
        val p = player ?: return
        val duration = p.duration
        p.currentTime = seconds.coerceIn(0.0, if (duration > 0.0) duration else 0.0)
    }

    override fun release() {
        player?.stop()
        player = null
        loadedData = null
    }
}
