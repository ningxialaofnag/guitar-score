package com.guitarscore.core.audio

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * 报告时间戳的来源。
 *
 * 为什么不用 `Clock.System` 直读：`PracticeReport` 带 `started_at_utc`/`ended_at_utc`，
 * 而契约要求 `finish()` **幂等**（重复 finish 返回等值报告）。时间戳一旦直读系统钟，
 * 断言幂等的测试就得靠容差，而容差会把真正的「重复推进对齐」放过去。所以钟是注入的。
 */
fun interface CalibratorClock {
    fun nowEpochMillis(): Long

    companion object {
        /** 生产默认：系统墙钟。 */
        @OptIn(ExperimentalTime::class)
        fun system(): CalibratorClock = CalibratorClock { Clock.System.now().toEpochMilliseconds() }
    }
}

/**
 * epoch 毫秒 → ISO-8601 UTC 字符串（`2026-12-14T09:00:00Z`）。
 *
 * 契约 schema 的 `started_at_utc` 是 `format: date-time`，而模块不引 kotlinx-datetime；
 * 标准库的 `Instant.toString()` 已是 ISO-8601，直接复用，不手写日历算法。
 */
@OptIn(ExperimentalTime::class)
internal fun isoUtcOf(epochMillis: Long): String =
    Instant.fromEpochMilliseconds(epochMillis).toString()

/**
 * T-0504 校准器的实现参数。
 *
 * 与契约 [com.guitarscore.contract.CalibOptions] 的分工：
 * - `CalibOptions` 是**判定语义**（门限、容差、前瞻、取消），由调用方逐会话给；
 * - 本类是**实现配置**（tick↔秒的初始猜测、时间源、音频引用），一次构造长期复用。
 *
 * `secondsPerTickHint` 为什么不在契约里：`LinearTimeline` 只有 tick，不带 tempo/TPQ
 * （契约冻结时已知的缺口，指法求解器也踩过）。曲谱的 tempo_map 在 App 外壳手里，
 * 由它换算成「每秒多少 tick」注入；不给也能跑——冷启动从起音间隔自行估计，见
 * [CalibratorImpl] 的两阶段对齐说明。
 */
data class CalibratorConfig(
    /** 谱面速度换算的初始猜测（秒/tick）。null = 完全靠演奏自估。 */
    val secondsPerTickHint: Double? = null,
    /** 每四分音符的 tick 数；把「40–208 BPM」翻译成秒/tick 的合理区间。 */
    val ticksPerQuarter: Int = 480,
    /** 节拍跟踪的慢端；低于它视为「慢速练习」而不是正常节拍。 */
    val minBpm: Double = 40.0,
    /** 节拍跟踪的快端。 */
    val maxBpm: Double = 208.0,
    /** 起音与音高观测的最大配对间隔（秒）；取窗器在起音后 30 ms 开窗、窗长 70 ms，0.12 足够。 */
    val pitchPairingSeconds: Double = 0.12,
    val clock: CalibratorClock = CalibratorClock.system(),
    /** 录音/指纹引用；按隐私设置可为 null。 */
    val audioRef: String? = null,
    val sessionIdPrefix: String = "calib",
) {
    init {
        require(secondsPerTickHint == null || secondsPerTickHint > 0.0) {
            "secondsPerTickHint must be > 0 when present"
        }
        require(ticksPerQuarter > 0) { "ticksPerQuarter must be > 0" }
        require(minBpm > 0.0 && maxBpm > minBpm) { "need 0 < minBpm < maxBpm" }
        require(pitchPairingSeconds > 0.0) { "pitchPairingSeconds must be > 0" }
    }

    internal fun fastestSecondsPerTick(): Double = 60.0 / maxBpm / ticksPerQuarter

    internal fun slowestSecondsPerTick(): Double = 60.0 / minBpm / ticksPerQuarter
}
