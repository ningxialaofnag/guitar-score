package com.guitarscore.ui.performance

import androidx.compose.runtime.mutableStateOf
import com.guitarscore.contract.LayoutResult
import kotlin.math.roundToLong
import kotlin.time.TimeSource

/**
 * 可注入的时间源（毫秒）。
 *
 * 为什么不是直接 `System.currentTimeMillis()`：
 * - 单元测试要能在**不等待**的情况下验证「行末前 N 秒推进」，所以时间必须可注入；
 * - 桌面/iOS 的墙上时钟会跳（校时、休眠），自动推进用**单调时钟**才不会一次跳好几行。
 *
 * 生产默认用 [MonotonicPerformanceClock]；测试用 [ManualPerformanceClock]。
 */
fun interface PerformanceClock {
    fun nowMillis(): Long
}

/**
 * 单调时钟：以进程内第一次触碰为 0 点。
 *
 * 只用于「经过了多久」，与日历时间无关——自动推进不应该因为用户改了系统时间而跳行。
 */
object MonotonicPerformanceClock : PerformanceClock {

    private val origin = TimeSource.Monotonic.markNow()

    override fun nowMillis(): Long = origin.elapsedNow().inWholeMilliseconds
}

/**
 * 可手动推进的时钟：单元测试的「真实时间」。
 *
 * 测试里不 `delay`、不 sleep：把时钟拨到 7 999 ms 断言不推进，拨到 8 000 ms 断言推进。
 * 这样「行末前 N 秒」是精确断言，而不是「大概 2 秒」。
 */
class ManualPerformanceClock(private var now: Long = 0L) : PerformanceClock {

    override fun nowMillis(): Long = now

    /** 把时钟拨到绝对毫秒。 */
    fun setTo(millis: Long) {
        now = millis
    }

    /** 时钟前进 [millis] 毫秒；负数允许（时钟回拨测试）。 */
    fun advanceBy(millis: Long) {
        now += millis
    }
}

/**
 * 自动推进策略。
 *
 * @property lead_seconds **提前量**：在当前行结束前多少秒滚到下一行。
 *   默认 2.0 s。它必须大于滚动动画时长（默认 0.4 s），否则动画还没结束、下一行已经到
 *   演奏位置了。
 * @property manual_advance_pauses_auto 手动推进（脚踩踏板/点击）是否自动关掉自动推进。
 *   默认 true：用户接管后，自动推进必须停下来，不能一边手动翻、一边被自动翻。
 *   想保留自动推进（例如踏板只做「加速一行」）时把它设成 false。
 * @property min_display_seconds 每行至少显示多久。默认 0.5 s：行比提前量还短时，
 *   `duration - lead` 会被夹到 0；若没有下限，这一行会在第一帧就被跳过——演奏时
 *   等于漏掉一行。0 表示允许跳过（只用于测试极端情况）。
 *
 * 滚动时长不在这里：本类只算**切行的时间点**，动画是 `PerformanceViewRules` 的事。
 */
data class AutoAdvanceRules(
    val lead_seconds: Double = 2.0,
    val manual_advance_pauses_auto: Boolean = true,
    val min_display_seconds: Double = 0.5,
) {

    init {
        require(lead_seconds.isFinite() && lead_seconds >= 0.0) {
            "lead_seconds 必须是非负有限值，实际 $lead_seconds"
        }
        require(min_display_seconds.isFinite() && min_display_seconds >= 0.0) {
            "min_display_seconds 必须是非负有限值，实际 $min_display_seconds"
        }
    }

    /**
     * 本行进入后多久该切到下一行（秒）。返回值恒在 `0..duration`：
     * - `duration - lead` 落在区间内时就是它（默认：行末前 2 s）；
     * - lead 比整行还长 → 夹到 [min_display_seconds]（默认 0.5 s），
     *   保证这一行至少露一下脸；
     * - lead = 0 → duration（正好在行末切）。
     */
    fun advanceOffsetSeconds(row: RowTiming): Double {
        val duration = row.duration_seconds
        if (duration <= 0.0) return 0.0
        val floor = min_display_seconds.coerceAtMost(duration)
        return (duration - lead_seconds).coerceIn(floor, duration)
    }

    /** 本行的自动切换时刻（绝对秒）。 */
    fun advanceAtSeconds(row: RowTiming): Double = row.start_seconds + advanceOffsetSeconds(row)
}

/** 演奏模式的运行状态。 */
enum class PerformanceRunState {
    /** 自动推进计时中。 */
    PLAYING,

    /** 用户暂停 / 手动接管 / 自动推进被关掉；时间冻结在当前行。 */
    PAUSED,

    /** 已经到最后一行（或没有行）；没有「下一行」可推进。 */
    FINISHED,
}

/**
 * 演奏模式的状态机 + 时钟：**纯逻辑，不画图、不依赖 Compose UI**。
 *
 * 它只回答三个问题：
 * 1. 现在是第几行（[current_row]）；
 * 2. 自动推进是开着还是被暂停（[run_state] / [auto_advance_enabled]）；
 * 3. 下一行什么时候该来（[nextAutoAdvanceInMillis]）。
 *
 * 视图层（`PerformanceScoreView`）每帧调用 [onFrame]；踏板/点击调用 [onPedalPress]；
 * 暂停按钮调用 [togglePause]。它不知道 Compose，也不知道 `LayoutResult`——只拿
 * 一串 [RowTiming]，所以能用 [ManualPerformanceClock] 做**决定性测试**。
 *
 * # 时间模型（为什么不存「deadline」而是存「演奏位置」）
 *
 * 每一行在乐谱里有一个绝对区间 `[start_seconds, end_seconds)`，切换时刻是
 * `start + (duration - lead)`。把墙上时钟映射到「演奏位置」：
 *
 * ```
 * 演奏位置 = (now - wall_origin) / 1000
 * ```
 *
 * `advanceAt(i)` 是第 i 行**离开**的时刻（该切到下一行），因此第 i 行显示在
 * `advanceAt(i-1) <= t < advanceAt(i)`（i = 0 时 `t < advanceAt(0)`）；
 * 当前行 = 小于等于演奏位置的切换时刻个数，夹到末行。
 *
 * 这样做的三个好处：
 * - **补行**：应用被系统挂起 30 s，恢复后下一帧直接落到正确的行，而不是一行一行追；
 * - **暂停**：把演奏位置冻结，恢复时把 `wall_origin` 往后平移暂停时长，剩余时间不变；
 * - **手动跳行**：把演奏位置重锚到目标行起点，自动推进从该行重新计时。
 *
 * # 状态机
 *
 * | 动作 | 前置 | 结果 |
 * |---|---|---|
 * | [onFrame] | 自动开 且 未暂停 | 按演奏位置重算 [current_row]；到末行 → [PerformanceRunState.FINISHED] |
 * | [nextManual] / [onPedalPress] | 不在末行 | 前进一步；默认关掉自动并冻结时间（[AutoAdvanceRules.manual_advance_pauses_auto]） |
 * | [previousManual] | 不在首行 | 后退一步；同样暂停自动 |
 * | [pause] | PLAYING | 冻结演奏位置，状态 → PAUSED |
 * | [resume] | PAUSED | 解冻（保留剩余时间），自动开，状态 → PLAYING |
 * | [setAutoAdvance] | 任意 | 关：冻结；开：解冻并继续 |
 * | [togglePause] | PLAYING/PAUSED | 二者互切 |
 *
 * 末行（`current_row == row_count - 1`）且自动开着时状态是 FINISHED：没有下一行可去，
 * 但**最后一行的内容仍然显示**，不会把屏幕清空。
 *
 * @param row_timings 每个 system 一行，顺序与 `LayoutResult.system(i)` 一致。
 *   空列表表示没有可显示的行（空谱），所有动作安全地 no-op。
 * @param auto_advance 提前量/最短显示/手动策略。
 * @param clock 时间源；测试注入 [ManualPerformanceClock]。
 * @param initial_row 从第几行开始；越界会被夹到首/末行。
 *
 * 线程：状态用 Compose snapshot state 保存，`onFrame` / 动作必须在主线程（UI 线程）调用；
 * 不要从后台线程一边 tick 一边读 `current_row`。
 */
class PerformanceSession(
    val row_timings: List<RowTiming>,
    val auto_advance: AutoAdvanceRules = AutoAdvanceRules(),
    private val clock: PerformanceClock = MonotonicPerformanceClock,
    initial_row: Int = 0,
) {

    val row_count: Int = row_timings.size

    /** 每一行的自动切换时刻（绝对秒），长度 = [row_count]。 */
    private val advanceAtSeconds: DoubleArray =
        row_timings.map { auto_advance.advanceAtSeconds(it) }.toDoubleArray()

    private val currentRowState = mutableStateOf(
        if (row_count == 0) 0 else initial_row.coerceIn(0, row_count - 1),
    )

    private val autoEnabledState = mutableStateOf(true)

    /**
     * 暂停时冻结的「演奏位置」（秒）；null 表示时间在走。
     * 用 Compose state 存是为了让 [run_state] 的变化能触发重组。
     */
    private val frozenScoreSecondsState = mutableStateOf<Double?>(null)

    /** 墙上时钟 → 演奏位置的平移量：`演奏位置 = (now - wall_origin) / 1000`。 */
    private var wallOriginMillis: Long

    init {
        if (row_count > 0) {
            for (index in 1 until row_count) {
                require(advanceAtSeconds[index] >= advanceAtSeconds[index - 1]) {
                    "行的自动切换时刻必须非降序：第 ${index - 1} 行=${advanceAtSeconds[index - 1]}，" +
                        "第 $index 行=${advanceAtSeconds[index]}；请检查 RowTiming 是否按演奏顺序排列"
                }
            }
            val start = row_timings[currentRowState.value].start_seconds
            wallOriginMillis = clock.nowMillis() - secondsToMillis(start)
        } else {
            wallOriginMillis = clock.nowMillis()
        }
    }

    /** 当前行下标；空谱恒为 0。只读（外部通过动作改变它）。 */
    val current_row: Int get() = currentRowState.value

    /** 自动推进是否处于开启状态（手动接管会把它关掉，见 [AutoAdvanceRules.manual_advance_pauses_auto]）。 */
    val auto_advance_enabled: Boolean get() = autoEnabledState.value

    /** 当前演奏位置（秒）；暂停时是冻结值。 */
    val score_time_seconds: Double
        get() {
            val frozen = frozenScoreSecondsState.value
            return frozen ?: ((clock.nowMillis() - wallOriginMillis) / 1000.0)
        }

    /**
     * 运行状态（派生值）：
     * - 没有行 / 已在末行且自动开着 → FINISHED；
     * - 自动被关掉或被手动暂停 → PAUSED；
     * - 其余 → PLAYING。
     */
    val run_state: PerformanceRunState
        get() = when {
            row_count == 0 -> PerformanceRunState.FINISHED
            !autoEnabledState.value || frozenScoreSecondsState.value != null -> PerformanceRunState.PAUSED
            currentRowState.value >= row_count - 1 -> PerformanceRunState.FINISHED
            else -> PerformanceRunState.PLAYING
        }

    /**
     * 每帧调用：自动推进的唯一入口。
     *
     * 暂停/自动关闭/空谱时 no-op。推进按**演奏位置**重算，所以一次迟到的帧会直接落到
     * 正确行（补行），不会在屏幕上连翻好几行动画。
     */
    fun onFrame() {
        if (row_count == 0) return
        if (!autoEnabledState.value) return
        if (frozenScoreSecondsState.value != null) return
        currentRowState.value = rowAt(score_time_seconds)
    }

    /** 手动前进一行；默认同时暂停自动。已在末行返回 false（不改变状态）。 */
    fun nextManual(): Boolean {
        if (row_count == 0) return false
        val target = current_row + 1
        if (target >= row_count) return false
        moveTo(target)
        return true
    }

    /** 手动后退一行；默认同时暂停自动。已在首行返回 false（不改变状态）。 */
    fun previousManual(): Boolean {
        if (row_count == 0) return false
        val target = current_row - 1
        if (target < 0) return false
        moveTo(target)
        return true
    }

    /**
     * 脚踩踏板：默认映射为「前进一行 + 暂停自动」。已在末行时如果还在自动播放，
     * 退化成「暂停」（踏板按一下至少要让自动停下来，不能毫无反应）。
     */
    fun onPedalPress(): Boolean {
        if (row_count == 0) return false
        val moved = nextManual()
        if (moved) return true
        return if (run_state == PerformanceRunState.PLAYING) pause() else false
    }

    /** 暂停自动推进：冻结演奏位置。已经暂停/已结束/空谱返回 false。 */
    fun pause(): Boolean {
        if (row_count == 0) return false
        if (frozenScoreSecondsState.value != null) return false
        if (run_state == PerformanceRunState.FINISHED && autoEnabledState.value) return false
        frozenScoreSecondsState.value = score_time_seconds
        return true
    }

    /**
     * 继续自动推进：解冻并保留暂停时的剩余时间。
     * 不是暂停状态且自动已开时返回 false。
     */
    fun resume(): Boolean {
        if (row_count == 0) return false
        val frozen = frozenScoreSecondsState.value
        if (frozen == null && autoEnabledState.value) return false
        val now = clock.nowMillis()
        if (frozen != null) {
            // 暂停期间墙上时钟走了多久，就把原点平移多久：演奏位置保持不变。
            wallOriginMillis = now - secondsToMillis(frozen)
            frozenScoreSecondsState.value = null
        } else {
            // 自动被关掉但没冻结（极少见）：从当前行起点重新计时。
            wallOriginMillis = now - secondsToMillis(row_timings[current_row].start_seconds)
        }
        autoEnabledState.value = true
        onFrame()
        return true
    }

    /** 开关自动推进。关：冻结当前演奏位置；开：解冻并继续（保留剩余时间）。 */
    fun setAutoAdvance(enabled: Boolean): Boolean {
        if (row_count == 0) return false
        if (enabled == autoEnabledState.value) return false
        val now = clock.nowMillis()
        if (enabled) {
            val frozen = frozenScoreSecondsState.value
            wallOriginMillis = if (frozen != null) {
                now - secondsToMillis(frozen)
            } else {
                now - secondsToMillis(row_timings[current_row].start_seconds)
            }
            frozenScoreSecondsState.value = null
            autoEnabledState.value = true
            onFrame()
        } else {
            frozenScoreSecondsState.value = score_time_seconds
            autoEnabledState.value = false
        }
        return true
    }

    /** 自动推进开关取反；返回是否真的改变了状态。 */
    fun toggleAutoAdvance(): Boolean = setAutoAdvance(!autoEnabledState.value)

    /** 暂停/继续互切；FINISHED 时返回 false。 */
    fun togglePause(): Boolean = when (run_state) {
        PerformanceRunState.PLAYING -> pause()
        PerformanceRunState.PAUSED -> resume()
        PerformanceRunState.FINISHED -> false
    }

    /**
     * 下一行还有多少毫秒到来。null 表示不会自动推进（未在播放 / 自动关 / 已到末行）。
     * 已经过了切换时刻（但还没 tick）时返回 0。
     */
    fun nextAutoAdvanceInMillis(): Long? {
        if (row_count == 0) return null
        if (!autoEnabledState.value || frozenScoreSecondsState.value != null) return null
        if (current_row >= row_count - 1) return null
        val remaining = (advanceAtSeconds[current_row] - score_time_seconds) * 1000.0
        return remaining.roundToLong().coerceAtLeast(0L)
    }

    /** 第 [row] 行的自动切换时刻（绝对秒），供报告与测试读取。 */
    fun autoAdvanceAtSeconds(row: Int = current_row): Double {
        require(row in 0 until row_count) { "row=$row 越界：row_count=$row_count" }
        return advanceAtSeconds[row]
    }

    private fun moveTo(target: Int) {
        val now = clock.nowMillis()
        val start = row_timings[target].start_seconds
        // 手动跳行 = 把演奏位置重锚到目标行起点：自动推进从这一行重新计时。
        wallOriginMillis = now - secondsToMillis(start)
        currentRowState.value = target
        if (auto_advance.manual_advance_pauses_auto) {
            autoEnabledState.value = false
            frozenScoreSecondsState.value = start
        } else {
            frozenScoreSecondsState.value = if (autoEnabledState.value) null else start
        }
    }

    /**
     * 当前行 = 已经「该切走」的行数，夹到末行。
     *
     * `advanceAtSeconds[i]` 是第 i 行**离开**的时刻（该切到下一行），所以：
     * - `t < advanceAt[0]` → 第 0 行；
     * - `advanceAt[0] <= t < advanceAt[1]` → 第 1 行；
     * - ……
     * 也就是「小于等于 t 的切换时刻个数」，再夹到 `row_count - 1`（末行停住）。
     * 注意边界含等号：在 8.000 s 整必须已经在下一行，不能差一帧。
     */
    private fun rowAt(seconds: Double): Int {
        if (row_count == 0) return 0
        var low = 0
        var high = row_count
        while (low < high) {
            val mid = (low + high) / 2
            if (advanceAtSeconds[mid] <= seconds) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low.coerceAtMost(row_count - 1)
    }

    private fun secondsToMillis(seconds: Double): Long = (seconds * 1000.0).roundToLong()

    companion object {
        /**
         * 从 `LayoutResult` + 时间源装配。要求时间源返回**每个 system 恰好一条**——
         * 少一条会让「当前行」与要画的 system 对不上，宁可在这里早失败。
         */
        fun from(
            layout: LayoutResult,
            timingSource: RowTimingSource,
            auto_advance: AutoAdvanceRules = AutoAdvanceRules(),
            clock: PerformanceClock = MonotonicPerformanceClock,
            initial_row: Int = 0,
        ): PerformanceSession {
            val rows = timingSource.rows(layout)
            require(rows.size == layout.system_count) {
                "时间源返回 ${rows.size} 行，但排版有 ${layout.system_count} 个 system；" +
                    "演奏模式要求每个 system 恰好一条行时间"
            }
            return PerformanceSession(rows, auto_advance, clock, initial_row)
        }
    }
}
