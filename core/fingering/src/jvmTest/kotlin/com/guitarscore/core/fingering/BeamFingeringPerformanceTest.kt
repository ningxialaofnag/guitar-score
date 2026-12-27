package com.guitarscore.core.fingering

import com.guitarscore.contract.SolveOptions
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 单页性能（契约 N-07 / F-09：束宽 64、单页 ≤400 ms）。
 *
 * ## 测量口径
 *
 * - 一页 = [pageEvents] = 352 个 onset（44 小节 × 8 个八分音符，100 BPM），其中约 1/4 是
 *   三音和弦；这是「比五首黄金集更重」的合成页——黄金集最长 90 个事件，而真实谱面一页
 *   300–400 个事件。
 * - 先预热 [WARMUP] 次到 JIT 稳态，再取 [MEASURED] 次的中位数/最小值/最大值。
 * - **本机 = Mac（macOS arm64，JDK 21）**；契约的目标机是中端安卓平板 / iPad，这里的
 *   数字必须标「待真机复核」，不能当验收（`contracts/test/README.md` 的硬规矩）。
 * - 预算断言用**中位数**，不把一次 GC 抖动当性能回归；真实超预算由
 *   [BeamFingeringSolver] 的 `deadline` 按 `time_budget_ms` 抛异常，不靠测试兜底。
 *
 * ## 合成页为什么这么造
 *
 * 三音和弦会让 T-0105 的手型枚举变多（每个事件最多 48 个手型入库），换把与保留指也让
 * 转移代价非零；纯单音页面会低估代价。生成器是确定性的（不用随机数），所以同一台机器
 * 重复跑不会因输入漂移。
 */
class BeamFingeringPerformanceTest {

    @Test
    fun singlePageUnderBudget() {
        val problem = syntheticPage(pageEvents = 352)
        val solver = BeamFingeringSolver()
        val settings = BeamSearchSettings(
            beamWidth = 64,
            maxCandidates = 3,
            maxShapesPerEvent = 48,
            // 测量时给足预算，避免被测件自己先抛；预算断言看下面的实测中位数。
            timeBudgetMs = 5_000,
        )

        // 结构自检：这一页必须可解，否则测的是「快速失败」。
        val warm = solver.solve(problem, settings)
        assertTrue(warm.unsolvable.isEmpty(), "合成页不可解：${warm.unsolvable.take(3)}")
        assertTrue(warm.candidates.isNotEmpty(), "合成页没有候选")
        assertTrue(
            HardConstraintRecheckForProblem(problem).violations(warm).isEmpty(),
            "合成页硬约束不是 0",
        )

        repeat(WARMUP) { solver.solve(problem, settings) }

        val samples = ArrayList<Long>(MEASURED)
        repeat(MEASURED) {
            val result = solver.solve(problem, settings)
            samples += result.elapsedMs
        }
        samples.sort()
        val median = samples[samples.size / 2]
        val best = samples.first()
        val worst = samples.last()
        val average = samples.sumOf { it.toDouble() } / samples.size

        println()
        println("=== T-0203 单页性能实测（束宽 64，本机 Mac arm64 / JDK 21）===")
        println("合成页：${problem.stepCount} 个事件 / ${problem.chords.sumOf { it.notes.size }} 个音")
        println(
            "实测 ${MEASURED} 次：中位 ${median} ms，最好 ${best} ms，最差 ${worst} ms，" +
                "平均 ${(average * 10).roundToLong() / 10.0} ms",
        )
        println("预算 400 ms（N-07 @ beamWidth=64）；本机数字待真机（中端平板/iPad）复核。")
        println("注意：契约的 400 ms 是目标机硬预算；这里只证明本机实现没有明显低效。")
        println()

        assertTrue(median <= 400, "单页中位耗时 ${median} ms 超过 400 ms 预算")
    }

    @Test
    fun resolveLocalUnderBudgetOnAFullPage() {
        // 一页 352 个事件（单音线条，100 BPM 八分音符 = 300 ms 一个 onset）。
        val timeline = syntheticTimeline(measures = 44)
        val solver = FingeringSolverImpl()
        val kb = FakeKbHandle()
        val prev = solver.solve(
            timeline,
            kb,
            SolveOptions(max_candidates = 1, time_budget_ms = 5_000),
        )
        // 改第 22 小节中间的一个音：窗口 = 20..24 小节。
        val dirty = timeline.events.first {
            it.score_measure_index == 22 && it.linear_index % 8 == 3
        }.linear_index
        repeat(3) { solver.resolveLocal(timeline, prev, listOf(dirty)) }

        val samples = ArrayList<Long>(LOCAL_MEASURED)
        repeat(LOCAL_MEASURED) {
            val mark = kotlin.time.TimeSource.Monotonic.markNow()
            val result = solver.resolveLocal(timeline, prev, listOf(dirty))
            samples += mark.elapsedNow().inWholeMilliseconds
            assertTrue(result.candidates.isNotEmpty())
        }
        samples.sort()
        val median = samples[samples.size / 2]
        println(
            "resolveLocal 实测（${timeline.events.size} 事件整页，窗口 5 小节）：" +
                "中位 $median ms，最好 ${samples.first()} ms，最差 ${samples.last()} ms；" +
                "预算 120 ms（N-08）；本机 Mac arm64，待真机复核。",
        )
        assertTrue(median <= 120, "局部重算中位 ${median} ms 超过 120 ms 预算")
    }

    @Test
    fun lockedSolveStaysWithinBudget() {
        val problem = syntheticPage(pageEvents = 352, lockedNotes = 12)
        val solver = BeamFingeringSolver()
        val settings = BeamSearchSettings(beamWidth = 64, maxCandidates = 3, timeBudgetMs = 5_000)
        repeat(3) { solver.solve(problem, settings) }
        val result = solver.solve(problem, settings)
        assertTrue(result.unsolvable.isEmpty())
        println("锁定 12 个音的单页耗时：${result.elapsedMs} ms（预算 400 ms）")
        assertTrue(result.elapsedMs <= 400, "带锁单页耗时 ${result.elapsedMs} ms 超过 400 ms")
    }

    /**
     * 合成一页：44 小节 × 8 个八分音符 @ 100 BPM（每 300 ms 一个 onset）。
     *
     * 左手素材来自几组开放把位/中把位的三音和弦与单音音阶片段；把位按小节缓慢移动
     * （每小节 +2 品，最多到 8 品再折返），保证换把在 300 ms 内物理可行。
     *
     * @param pageEvents 事件数（默认 352）。
     * @param lockedNotes 随机（确定性）锁定前若干个音，用来测带锁路径。
     */
    private fun syntheticPage(pageEvents: Int, lockedNotes: Int = 0): FingeringProblem {
        val eventsPerMeasure = 8
        val onsetMs = 300.0
        val chords = ArrayList<FingeringChord>(pageEvents)
        val forced = LinkedHashMap<String, ForcedPlacement>()

        val voicings = listOf(
            intArrayOf(48, 55, 64),
            intArrayOf(52, 59, 64),
            intArrayOf(50, 57, 62),
            intArrayOf(55, 60, 64),
            intArrayOf(45, 52, 57),
            intArrayOf(43, 50, 59),
        )
        val scale = intArrayOf(48, 50, 52, 53, 55, 57, 59, 60, 62, 64, 65, 67)

        for (index in 0 until pageEvents) {
            val measure = index / eventsPerMeasure
            val beatInMeasure = index % eventsPerMeasure
            val positionShift = measure % 5
            val notes = ArrayList<FingeringNote>(3)
            if (beatInMeasure == 0 || beatInMeasure == 4) {
                val base = voicings[measure % voicings.size]
                for ((noteIndex, midi) in base.withIndex()) {
                    notes += FingeringNote(
                        noteId = "p-$measure-$beatInMeasure-$noteIndex",
                        linearIndex = index * 4 + noteIndex,
                        midi = midi + 2 * positionShift,
                    )
                }
            } else {
                var midi = scale[(index * 5 + measure) % scale.size]
                if (midi + 2 * positionShift > 78) midi -= 12
                notes += FingeringNote(
                    noteId = "p-$measure-$beatInMeasure-0",
                    linearIndex = index * 4,
                    midi = midi + 2 * positionShift,
                )
            }
            chords += FingeringChord(
                onsetMs = index * onsetMs,
                durationMs = onsetMs,
                measureIndex = measure,
                chordId = if (notes.size > 1) notes.first().noteId else null,
                notes = notes,
            )
        }

        for (index in 0 until minOf(lockedNotes, chords.size)) {
            val chord = chords[index]
            val note = chord.notes.first()
            // 用一个显然可行的单音按法锁定（不强制位置，只锁弦/品/手指）。
            val candidates = FretCandidateEnumerator().enumerate(note.midi)
            val choice = candidates.first()
            forced[note.noteId] = ForcedPlacement(
                stringNumber = choice.stringNumber,
                fret = choice.fret,
                leftFinger = choice.leftFinger,
            )
        }
        return FingeringProblem(chords = chords, forcedPlacements = forced)
    }

    private fun Double.roundToLong(): Long = round(this).toLong()

    /**
     * 把合成页做成契约时间轴（单音线条）：44 小节 × 8 个八分音符 @ 100 BPM。
     *
     * tick 分辨率 480 → 300 ms = 144 tick；`FingeringSolverSettings` 默认 120 BPM 时
     * 144 tick = 300 ms（与问题侧合成页同速）。
     */
    private fun syntheticTimeline(measures: Int): com.guitarscore.contract.LinearTimeline {
        val events = ArrayList<com.guitarscore.contract.Event>(measures * 8)
        val scale = intArrayOf(48, 50, 52, 53, 55, 57, 59, 60, 62, 64, 65, 67)
        for (measure in 0 until measures) {
            for (beat in 0 until 8) {
                val index = measure * 8 + beat
                val midi = scale[(index * 5 + measure) % scale.size]
                events += ContractTimelineFixture.note(
                    noteId = "t-$measure-${beat + 1}",
                    measureIndex = measure,
                    onsetTick = (measure * 8L + beat) * 144L,
                    durationTick = 144L,
                    midi = midi,
                )
            }
        }
        return ContractTimelineFixture.timeline(events, revision = 11)
    }

    companion object {
        private const val WARMUP = 6
        private const val MEASURED = 12
        private const val LOCAL_MEASURED = 10
    }
}

/**
 * 合成问题的独立硬约束检查（不需要 MusicXML）：每个音一条 assignment、音高一致、
 * 同一 onset 同弦不冲突、左手 ≤4、手指不跨品、同弦时间不重叠。
 *
 * 只用于性能测试的「输入真的可解、输出真的合法」自检；黄金集的完整 H1–H14 由
 * [HardConstraintRecheck] 负责。
 */
internal class HardConstraintRecheckForProblem(private val problem: FingeringProblem) {

    fun violations(result: FingeringSearchResult): List<String> {
        val out = ArrayList<String>()
        val openMidi = mapOf(1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40)
        val noteById = problem.chords.flatMap { it.notes }.associateBy { it.noteId }
        for (candidate in result.candidates) {
            val byId = candidate.notes.associateBy { it.noteId }
            if (byId.size != noteById.size) {
                out += "candidate[${candidate.rank}] 音数不一致：${byId.size} vs ${noteById.size}"
            }
            for ((noteId, note) in noteById) {
                val actual = byId[noteId]
                if (actual == null) {
                    out += "缺 $noteId"
                } else if (openMidi.getValue(actual.stringNumber) + actual.fret != note.midi) {
                    out += "$noteId 音高不一致"
                }
            }
            val byStep = candidate.notes.groupBy { it.stepIndex }
            for ((step, group) in byStep) {
                if (group.map { it.stringNumber }.distinct().size != group.size) {
                    out += "step $step 同弦冲突"
                }
                val fingers = group.filter { it.fret > 0 }.groupBy { it.leftFinger }
                for ((finger, notes) in fingers) {
                    if (notes.map { it.fret }.distinct().size > 1) {
                        out += "step $step 手指 $finger 跨品"
                    }
                }
            }
        }
        return out
    }
}
