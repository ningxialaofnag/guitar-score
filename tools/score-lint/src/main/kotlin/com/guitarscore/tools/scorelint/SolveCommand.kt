package com.guitarscore.tools.scorelint

import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import java.io.File

/**
 * `solve <input.musicxml> [-o out.musicxml] [-n 3]`
 *
 * 真的走完：导入 → 展开 → 求解 → 写回指法 → 导出 → **再导入复检**。
 * 最后一步是任务卡要求的「真的产出可解析的 MusicXML」的可执行证据，不是口头保证。
 */
internal object SolveCommand {

    fun run(args: List<String>): Int {
        var input: String? = null
        var output: String? = null
        var candidateCount = 3
        var budgetMs = Pipeline.DEFAULT_TIME_BUDGET_MS

        var index = 0
        while (index < args.size) {
            when (val arg = args[index]) {
                "-o", "--output" -> {
                    output = args.getOrNull(++index) ?: throw UsageError("-o 需要一个输出路径")
                }
                "-n", "--candidates" -> {
                    val raw = args.getOrNull(++index) ?: throw UsageError("-n 需要候选数")
                    candidateCount = raw.toIntOrNull()
                        ?: throw UsageError("-n 需要整数，实际 $raw")
                    if (candidateCount !in 1..3) {
                        throw UsageError("-n 只能是 1..3（契约 F-09 的上限是 3），实际 $candidateCount")
                    }
                }
                "--budget-ms" -> {
                    val raw = args.getOrNull(++index) ?: throw UsageError("--budget-ms 需要毫秒数")
                    budgetMs = raw.toIntOrNull()?.takeIf { it > 0 }
                        ?: throw UsageError("--budget-ms 需要正整数，实际 $raw")
                }
                else -> {
                    if (arg.startsWith("-")) throw UsageError("未知选项：$arg")
                    if (input != null) throw UsageError("solve 一次只接一首谱；批量请用 bench")
                    input = arg
                }
            }
            index++
        }

        val inputPath = input ?: throw UsageError("solve 缺少输入文件（见 --help）")
        return solve(inputFile(inputPath), output, candidateCount, budgetMs)
    }

    private fun solve(input: File, outputArgument: String?, candidateCount: Int, budgetMs: Int): Int {
        val loaded = Pipeline.load(input)
        val stats = EventStats(loaded)
        val title = loaded.score.meta.title ?: input.name
        val output = outputArgument?.let { File(Cli.resolvePath(it).path) }
            ?: File(input.parentFile, input.nameWithoutExtension + ".fingered.musicxml")

        printHeadline("score-lint solve")
        printField("乐谱", input.path)
        printField("曲目", title)
        printField("小节", "${loaded.score.measures.size}")
        printField(
            "事件",
            "${stats.total}（发声 ${stats.sounding}，休止 ${stats.rests}，纯延音终点 ${stats.pureTieStops}）",
        )
        printField("速度", "${loaded.tempoBpm ?: Pipeline.DEFAULT_TEMPO_BPM} BPM（用于 tick→ms 换算）")

        val outcome = Pipeline.solve(loaded, maxCandidates = candidateCount, timeBudgetMs = budgetMs)
        when (outcome) {
            is SolveOutcome.Failed -> {
                printField("求解", "失败（${outcome.solveMs.ms()} ms）")
                System.err.println("  ${outcome.message}")
                println()
                println("结果：失败（求解器返回错误，未导出）")
                return 1
            }
            is SolveOutcome.Ok -> {
                val result = outcome.result
                val solution = result.candidates.firstOrNull()
                printField(
                    "耗时",
                    "解析 ${loaded.parseMs.ms()} ms | 展开 ${loaded.expandMs.ms()} ms | " +
                        "求解 ${outcome.solveMs.ms()} ms | 总 ${totalMs(loaded, outcome.solveMs).ms()} ms",
                )
                printField(
                    "候选",
                    "${result.candidates.size} 条" + (solution?.let { "（rank1 ${it.label}）" } ?: ""),
                )
                if (result.unsolvable.isNotEmpty()) {
                    println()
                    println("无解事件 ${result.unsolvable.size} 条（物理不可达，不是静默丢音）：")
                    result.unsolvable.take(20).forEach {
                        println("  - linear ${it.linear_index} / ${it.note_id}：${it.reason}")
                    }
                    if (result.unsolvable.size > 20) {
                        println("  … 其余 ${result.unsolvable.size - 20} 条省略")
                    }
                    println()
                    println("结果：失败（无解，未导出）")
                    return 1
                }
                if (solution == null) {
                    printField("代价", "n/a（没有任何候选）")
                    println()
                    println("结果：失败（求解器没有返回候选，未导出）")
                    return 1
                }

                printField("代价", describeCost(solution, loaded.timeline))
                val violations = HardConstraintVerifier.recheck(loaded, solution)
                printField(
                    "硬约束",
                    "${violations.size} 违反（H1–H5 独立复检）",
                )
                violations.take(20).forEach { println("    ✗ $it") }
                if (violations.size > 20) println("    … 其余 ${violations.size - 20} 条省略")

                val slurViolations = SlurSemanticsVerifier.recheck(loaded.score, solution)
                if (slurViolations.isNotEmpty()) {
                    printField(
                        "连音语义",
                        "${slurViolations.size} 条（H10/H11 独立复检；种类取自 LinearEvent.slur_kinds）",
                    )
                    slurViolations.take(10).forEach { println("    ✗ $it") }
                    if (slurViolations.size > 10) println("    … 其余 ${slurViolations.size - 10} 条省略")
                }

                val applied = FingeringExporter.apply(loaded.score, solution)
                printField("指法", "${applied.appliedAssignments}/${stats.sounding} 个发声事件写回 Score")
                if (applied.appliedAssignments != solution.assignments.size) {
                    println(
                        "  ✗ 写回不完整：候选里有 ${solution.assignments.size} 条 assignment，" +
                            "Score 里只匹配到 ${applied.appliedAssignments} 条（note_id 对不上）",
                    )
                    println()
                    println("结果：失败（指法无法完整写回乐谱，未导出）")
                    return 1
                }

                val xml = MusicXmlWriter.write(applied.score)
                val bytes = xml.encodeToByteArray()
                writeFileOrFail(output, bytes)
                printField("导出", "${output.path}（${bytes.size} 字节，revision ${applied.score.score_revision}）")

                val reimported = try {
                    MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
                } catch (e: Exception) {
                    println("  ✗ 导出复检失败：重新导入抛异常 ${e::class.simpleName}: ${e.message}")
                    println()
                    println("结果：失败（导出的 MusicXML 不能被真实导入器解析）")
                    return 1
                }
                val fingered = reimported.measures.sumOf { measure ->
                    measure.voices.sumOf { voice -> voice.events.count { it.string_id != null && it.fret != null } }
                }
                printField(
                    "复检",
                    "重新导入成功：${reimported.measures.size} 小节 / " +
                        "${reimported.measures.sumOf { it.voices.sumOf { voice -> voice.events.size } }} 事件 / " +
                        "$fingered 条指法标记",
                )

                val failed = violations.isNotEmpty() || slurViolations.isNotEmpty() ||
                    fingered != applied.appliedAssignments
                println()
                println(if (failed) "结果：有质量问题（见上面的 ✗）" else "结果：通过")
                return if (failed) 1 else 0
            }
        }
    }

    /**
     * 把逐音 `cost_breakdown` 按 onset 去重后汇总（同一和弦的音共享同一份事件代价，
     * 逐音相加会重复计数——core 的 `resolveLocal` KDoc 也特意提醒过这一点）。
     *
     * 顺带自检：汇总值应当等于 `total_cost`。对不上就把两个数都打出来：
     * 这比「显示一套、排序另一套」的隐性偏差更有价值。
     */
    private fun describeCost(solution: FingeringSolution, timeline: LinearTimeline): String {
        val onsetOf = timeline.events.associate { it.linear_index to it.onset_tick }
        val perOnset = LinkedHashMap<Long, CostBreakdown>()
        for (assignment in solution.assignments) {
            val onset = onsetOf[assignment.linear_index] ?: continue
            perOnset.getOrPut(onset) { assignment.cost_breakdown }
        }
        if (perOnset.isEmpty()) return "${solution.total_cost.cost()}（无代价明细）"

        val sum = perOnset.values
        val move = sum.sumOf { it.move }
        val stretch = sum.sumOf { it.stretch }
        val hold = sum.sumOf { it.hold }
        val melody = sum.sumOf { it.melody }
        val barre = sum.sumOf { it.barre }
        val position = sum.sumOf { it.position }
        val righthand = sum.sumOf { it.righthand }
        val breakdownTotal = move + stretch + hold + melody + barre + position + righthand
        val consistent = kotlin.math.abs(breakdownTotal - solution.total_cost) < 1e-6
        val detail = "move ${move.cost()} / stretch ${stretch.cost()} / hold ${hold.cost()} / " +
            "melody ${melody.cost()} / barre ${barre.cost()} / position ${position.cost()} / " +
            "righthand ${righthand.cost()}"
        val check = if (consistent) {
            "；分项合计与 total_cost 一致"
        } else {
            "；⚠ 分项合计 ${breakdownTotal.cost()} ≠ total_cost ${solution.total_cost.cost()}"
        }
        return "${solution.total_cost.cost()}（$detail$check；move=${solution.move_count} " +
            "span=${solution.max_span} barre=${solution.barre_count}）"
    }

    private fun totalMs(loaded: LoadedScore, solveMs: Double): Double =
        loaded.parseMs + loaded.expandMs + solveMs
}
