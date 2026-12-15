package com.guitarscore.app.audio

/**
 * T-0007 声学回环自检结果（扬声器 → 麦克风）。
 *
 * 两种口径分开保存，不混成一个数：
 * - [roundTripMillis]：以播放节点「渲染该点击起音」的 hostTime 为起点，到输入回调里检测到
 *   同一击为止。包含输出设备/驱动、空气传播与输入设备/驱动，不含应用层调度；
 * - [triggerMillis]：退一步的「调用 play() → 检测到」。仅在播放节点时间映射不可用时记录，
 *   会把调度延迟算进去，给的是上界；不写成主结论。
 *
 * 数值由平台在「同一台设备、同一路由（扬声器，不戴耳机）」下实测；模拟器/无输入设备时
 * [available] 为 false。
 */
data class AcousticLoopbackResult(
    val platformName: String,
    val attempts: Int,
    val roundTripMillis: List<Double>,
    val triggerMillis: List<Double>,
    val failures: Int,
    val outputVolume: Double?,
    val message: String,
    /** 引擎报告的硬件输出呈现延迟（毫秒）；仅作对照，不是回环测量值。 */
    val outputPresentationLatencyMillis: Double? = null,
    /** 引擎报告的输入呈现延迟（毫秒）；仅作对照。 */
    val inputPresentationLatencyMillis: Double? = null,
) {
    val medianRoundTripMillis: Double? get() = median(roundTripMillis)
    val medianTriggerMillis: Double? get() = median(triggerMillis)

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}

/**
 * 声学回环诊断入口（T-0007）。只做测量，不进入练习/校准链路。
 */
interface AcousticLoopback {
    val platformName: String

    /** 当前平台/环境能否测量；iOS 模拟器与 JVM/Android 为 false。 */
    val available: Boolean

    /**
     * 连测 [trials] 次，异步返回汇总。回调保证在主线程；实现可以拒绝并发调用。
     * 调用方负责在开始前停掉已有的采集引擎（同一音频会话不能同时被两个引擎占用）。
     */
    fun run(trials: Int, onResult: (AcousticLoopbackResult) -> Unit)
}

expect fun createAcousticLoopback(): AcousticLoopback

/** 没有平台实现时的统一结果，避免 UI 分支各说各话。 */
internal fun unavailableAcousticLoopback(platformName: String, message: String): AcousticLoopbackResult =
    AcousticLoopbackResult(
        platformName = platformName,
        attempts = 0,
        roundTripMillis = emptyList(),
        triggerMillis = emptyList(),
        failures = 0,
        outputVolume = null,
        message = message,
    )
