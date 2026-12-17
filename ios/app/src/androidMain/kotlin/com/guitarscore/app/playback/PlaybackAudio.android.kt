package com.guitarscore.app.playback

import android.media.MediaPlayer
import com.guitarscore.app.AndroidHost
import java.io.File

actual fun createPlaybackAudio(): PlaybackAudio = AndroidPlaybackAudio()

/**
 * 安卓音频输出（T-0401）：把合成 WAV 写成缓存文件交给 MediaPlayer，光标只读
 * `currentPosition`（音频时钟），不按帧数推算。变速用 PlaybackParams。
 */
private class AndroidPlaybackAudio : PlaybackAudio {
    private var player: MediaPlayer? = null
    private var dataFile: File? = null
    private var loaded = false
    private var duration = 0.0
    private var rateValue = 1.0

    override val isLoaded: Boolean get() = loaded

    override val positionSeconds: Double
        get() = player?.let { runCatching { it.currentPosition / 1000.0 }.getOrNull() } ?: 0.0

    override val durationSeconds: Double get() = duration

    override val isPlaying: Boolean
        get() = runCatching { player?.isPlaying == true }.getOrDefault(false)

    override var rate: Double
        get() = rateValue
        set(value) {
            rateValue = value.coerceIn(0.25, 2.0)
            applyRate()
        }

    private fun applyRate() {
        val p = player ?: return
        runCatching {
            val params = p.playbackParams ?: android.media.PlaybackParams()
            params.setSpeed(rateValue.toFloat())
            p.playbackParams = params
        }
    }

    override fun loadWav(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        release()
        return try {
            val file = File.createTempFile("guitar-score-playback-", ".wav", AndroidHost.context().cacheDir)
            file.writeBytes(bytes)
            val created = MediaPlayer()
            created.setDataSource(file.absolutePath)
            created.prepare()
            dataFile = file
            player = created
            duration = created.duration / 1000.0
            loaded = true
            true
        } catch (t: Throwable) {
            release()
            false
        }
    }

    override fun loadFile(path: String): Boolean {
        if (path.isBlank()) return false
        release()
        return try {
            val created = MediaPlayer()
            created.setDataSource(path)
            created.prepare()
            player = created
            duration = created.duration / 1000.0
            loaded = true
            true
        } catch (t: Throwable) {
            release()
            false
        }
    }

    override fun play(): Boolean {
        val p = player ?: return false
        return runCatching {
            if (rateValue != 1.0) applyRate()
            p.start()
            true
        }.getOrDefault(false)
    }

    override fun pause() {
        runCatching { player?.takeIf { it.isPlaying }?.pause() }
    }

    override fun stop() {
        val p = player ?: return
        runCatching {
            if (p.isPlaying) p.pause()
            p.seekTo(0)
        }
    }

    override fun seekTo(seconds: Double) {
        val p = player ?: return
        val clamped = seconds.coerceIn(0.0, if (duration > 0.0) duration else 0.0)
        runCatching { p.seekTo((clamped * 1000.0).toInt()) }
    }

    override fun release() {
        runCatching { player?.release() }
        player = null
        loaded = false
        duration = 0.0
        dataFile?.delete()
        dataFile = null
    }
}
