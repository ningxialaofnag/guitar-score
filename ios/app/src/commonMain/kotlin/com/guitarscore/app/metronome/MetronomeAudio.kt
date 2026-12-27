package com.guitarscore.app.metronome

/**
 * 节拍器的平台音频输出缝。
 *
 * 契约只有一条：**循环播放一小节 WAV，并把音频时钟在循环内的位置报回来**。
 * 点击的节奏不是由应用定时器逐次触发的，而是烘焙在循环音频里的精确采样位置——
 * 这样系统调度抖动不会让 tempo 漂移；界面高亮也按音频时钟走，而不是按 UI 计时器，
 * 所以看到的拍与听到的拍来自同一个时钟。
 *
 * 实现：iOS = AVAudioPlayer（numberOfLoops = -1）；Android = AudioTrack STATIC +
 * setLoopPoints；jvm（只跑单元测试）= 静默。
 */
interface MetronomeAudio {
    val isLoaded: Boolean

    /** 循环内的位置（秒，0 到循环时长）；未加载/未播放为 0。 */
    val positionSeconds: Double

    /** 装入一小节循环 WAV；失败返回 false，不抛异常。 */
    fun loadWav(bytes: ByteArray): Boolean

    /** 从循环开头开始播放；返回平台是否接受。 */
    fun play(): Boolean

    /** 暂停并回到循环开头。 */
    fun stop()

    fun release()
}

expect fun createMetronomeAudio(): MetronomeAudio
