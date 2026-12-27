package com.guitarscore.app.metronome

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

actual fun createMetronomeAudio(): MetronomeAudio = AndroidMetronomeAudio()

/**
 * 安卓节拍器输出：AudioTrack **静态模式** + setLoopPoints 循环整小节 PCM。
 *
 * 为什么不用 [com.guitarscore.app.playback.PlaybackAudio] 的 MediaPlayer：
 * MediaPlayer 的循环在循环点有间隙（不是采样级无缝），节拍器每小节都会漏一拍；
 * AudioTrack MODE_STATIC 的循环点由硬件/混音器按采样处理，一次写入整段缓冲、循环播放，
 * 点击位置烘焙在音频里，不靠定时器（与开源节拍器把 click 放在精确采样样本上的做法一致）。
 *
 * positionSeconds 读 playbackHeadPosition 再按循环长度取模：循环模式下不同设备的
 * playbackHeadPosition 有的回绕、有的累计，取模后两者都对。
 */
private class AndroidMetronomeAudio : MetronomeAudio {
    private var track: AudioTrack? = null
    private var frames = 0
    private var sampleRate = 44_100
    private var loaded = false

    override val isLoaded: Boolean get() = loaded

    override val positionSeconds: Double
        get() {
            val t = track ?: return 0.0
            if (frames <= 0 || sampleRate <= 0) return 0.0
            val head = runCatching { t.playbackHeadPosition }.getOrDefault(0)
            val wrapped = head.toLong() % frames
            return wrapped.toDouble() / sampleRate
        }

    override fun loadWav(bytes: ByteArray): Boolean {
        release()
        return try {
            val wav = parseWavPcm16(bytes) ?: return false
            if (wav.pcm.isEmpty() || wav.sampleRateHz <= 0) return false
            val bufferBytes = wav.pcm.size * 2
            val created = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(wav.sampleRateHz)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            val written = created.write(wav.pcm, 0, wav.pcm.size)
            if (written <= 0) {
                created.release()
                return false
            }
            created.setLoopPoints(0, wav.pcm.size, -1)
            track = created
            frames = wav.pcm.size
            sampleRate = wav.sampleRateHz
            loaded = true
            true
        } catch (t: Throwable) {
            release()
            false
        }
    }

    override fun play(): Boolean {
        val t = track ?: return false
        return runCatching {
            // 从头播放：静态缓冲暂停后把播放头放回 0。
            t.setPlaybackHeadPosition(0)
            t.play()
            true
        }.getOrDefault(false)
    }

    override fun stop() {
        val t = track ?: return
        runCatching {
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause()
            t.setPlaybackHeadPosition(0)
        }
    }

    override fun release() {
        runCatching { track?.release() }
        track = null
        frames = 0
        loaded = false
    }
}
