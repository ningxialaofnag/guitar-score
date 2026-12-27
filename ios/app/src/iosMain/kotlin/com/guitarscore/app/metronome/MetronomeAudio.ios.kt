@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app.metronome

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes

actual fun createMetronomeAudio(): MetronomeAudio = IosMetronomeAudio()

/**
 * iOS 节拍器输出：AVAudioPlayer 整小节循环（numberOfLoops = -1）。
 *
 * AVAudioPlayer 自己按音频渲染时钟无缝循环同一段缓冲，点击在缓冲里的采样位置
 * 是烘焙好的，不会因为主线程定时器迟到而漂拍。positionSeconds 读 currentTime，
 * 循环回绕时取模归一。
 */
private class IosMetronomeAudio : MetronomeAudio {
    private var player: AVAudioPlayer? = null
    private var loopDuration = 0.0
    private var loaded = false

    override val isLoaded: Boolean get() = loaded

    override val positionSeconds: Double
        get() {
            val p = player ?: return 0.0
            val d = if (loopDuration > 0.0) loopDuration else p.duration
            if (d <= 0.0) return 0.0
            var t = p.currentTime
            if (t < 0.0) t = 0.0
            return t % d
        }

    override fun loadWav(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        stopInternal()
        return try {
            val data = bytes.usePinned { pinned ->
                NSData.dataWithBytes(bytes = pinned.addressOf(0), length = bytes.size.toULong())
            }
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            session.setActive(true, error = null)
            val created = AVAudioPlayer(data = data, error = null)
            created.numberOfLoops = -1
            created.prepareToPlay()
            loopDuration = created.duration
            player = created
            loaded = loopDuration > 0.0
            loaded
        } catch (t: Throwable) {
            player = null
            loopDuration = 0.0
            loaded = false
            false
        }
    }

    override fun play(): Boolean {
        val p = player ?: return false
        return try {
            p.currentTime = 0.0
            p.play()
        } catch (t: Throwable) {
            false
        }
    }

    override fun stop() {
        val p = player ?: return
        try {
            p.pause()
            p.currentTime = 0.0
        } catch (_: Throwable) {
            // 停止失败不影响界面状态。
        }
    }

    override fun release() {
        stopInternal()
    }

    private fun stopInternal() {
        try {
            player?.stop()
        } catch (_: Throwable) {
        }
        player = null
        loopDuration = 0.0
        loaded = false
    }
}
