package com.guitarscore.app.metronome

/**
 * jvm 目标只跑外壳单元测试，不产出可运行安装包：节拍器输出用静默实现，
 * 位置恒为 0（节奏与合成逻辑的测试见 MetronomeTest，用纯函数断言）。
 */
actual fun createMetronomeAudio(): MetronomeAudio = SilentMetronomeAudio()

private class SilentMetronomeAudio : MetronomeAudio {
    private var loaded = false

    override val isLoaded: Boolean get() = loaded
    override val positionSeconds: Double get() = 0.0

    override fun loadWav(bytes: ByteArray): Boolean {
        loaded = bytes.isNotEmpty()
        return loaded
    }

    override fun play(): Boolean = loaded

    override fun stop() = Unit

    override fun release() {
        loaded = false
    }
}
