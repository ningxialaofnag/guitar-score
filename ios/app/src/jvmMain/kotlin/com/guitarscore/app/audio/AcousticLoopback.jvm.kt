package com.guitarscore.app.audio

actual fun createAcousticLoopback(): AcousticLoopback = JvmAcousticLoopback()

private class JvmAcousticLoopback : AcousticLoopback {
    override val platformName: String = "JVM（无声学回环）"
    override val available: Boolean = false

    override fun run(trials: Int, onResult: (AcousticLoopbackResult) -> Unit) {
        onResult(
            unavailableAcousticLoopback(
                platformName,
                "桌面测试目标没有真实扬声器→麦克风回环；声学回环请在 iPad/安卓真机上测。",
            ),
        )
    }
}
