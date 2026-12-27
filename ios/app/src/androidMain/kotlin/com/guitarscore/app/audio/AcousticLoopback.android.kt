package com.guitarscore.app.audio

actual fun createAcousticLoopback(): AcousticLoopback = AndroidAcousticLoopback()

/**
 * 安卓声学回环尚未实现（T-0007 的目标机型是 iPad；安卓真机平板还未到手）。
 * 明确返回不可用，不假装测过。
 */
private class AndroidAcousticLoopback : AcousticLoopback {
    override val platformName: String = "Android（声学回环待测）"
    override val available: Boolean = false

    override fun run(trials: Int, onResult: (AcousticLoopbackResult) -> Unit) {
        onResult(
            unavailableAcousticLoopback(
                platformName,
                "安卓声学回环自检尚未实现；T-0007 的目标机型实测先在 iPad 上完成。",
            ),
        )
    }
}
