package com.guitarscore.tools.scorelint

import com.guitarscore.contract.FingeringSolution
import java.io.File

/**
 * `bench <files...>` —— 批量跑全链路并打一张人能读的性能表。
 *
 * 口径：
 * - 每首的「总耗时」= 解析 + 展开 + 求解（不含 JVM 启动/类加载，也不含写文件）；
 * - 「代价」是 rank1 候选的 `total_cost`；
 * - 「硬违反」是独立复检 H1–H5 的条数（不是求解器自述）；
 * - 「置信度」当前为 `n/a`：契约/求解器没有产出逐音置信度（见脚注）。
 *
 * 慢速标记：总耗时 > 单页预算 400 ms，或 > 2× 全体中位数，行首加 `⚠` 并在表下解释。
 */
internal object BenchCommand {

    fun run(args: List<String>): Int {
        val files = ArrayList<File>()
        var budgetMs = Pipeline.DEFAULT_TIME_BUDGET_MS
        var index = 0
        while (index < args.size) {
            when (val arg = args[index]) {
                "--budget-ms" -> {
                    val raw = args.getOrNull(++index) ?: throw UsageError("--budget-ms 需要毫秒数")
                    budgetMs = raw.toIntOrNull()?.takeIf { it > 0 }
                        ?: throw UsageError("--budget-ms 需要正整数，实际 $raw")
                }
                else -> {
                    if (arg.startsWith("-")) throw UsageError("未知选项：$arg")
                    files += inputFile(arg)
                }
            }
            index++
        }
        if (files.isEmpty()) throw UsageError("bench 至少需要一个 MusicXML 文件（可一次给多首）")

        printHeadline("score-lint bench")
        printField("样本", "${files.size} 首")
        printField("预算", "单首求解 ${budgetMs} ms（契约 SolveOptions.time_budget_ms 默认 400）")

        // 预热一轮：首首会带上 JIT/类加载（实测解析 40 ms vs 预热后 4 ms）。
        // 预热不改输入、不改结果，只是把「启动噪声」从性能数字里拿掉；明确打印出来。
        files.firstOrNull()?.let { warmup ->
            try {
                val loaded = Pipeline.load(warmup)
                Pipeline.solve(loaded, maxCandidates = 3, timeBudgetMs = budgetMs)
                printField("预热", "1 轮（${warmup.name} 的完整链路，不计入下表）")
            } catch (_: InputError) {
                // 预热失败不改变正式统计：正式循环会把错误如实报出来。
            }
        }

        val rows = ArrayList<BenchRow>()
        var inputErrors = false
        for (file in files) {
            val row = try {
                runOne(file, budgetMs)
            } catch (e: InputError) {
                inputErrors = true
                System.err.println("  ✗ ${file.name}：${e.message}")
                BenchRow.failed(file, e.message ?: "输入错误")
            }
            rows += row
        }

        val totals = rows.filter { it.error == null }.map { it.totalMs }
        val median = median(totals)
        fun isSlow(totalMs: Double): Boolean =
            totalMs > Pipeline.DEFAULT_TIME_BUDGET_MS || (median > 0.0 && totalMs > median * 2.0)
        val anySlow = rows.any { it.error == null && isSlow(it.totalMs) }
        val anyQuality = rows.any {
            it.error != null || it.violations > 0 || it.slurs > 0 || it.unsolvable > 0
        }

        println()
        println(
            renderTable(
                columns = listOf(
                    Column("曲目"),
                    Column("小节", Align.RIGHT),
                    Column("事件", Align.RIGHT),
                    Column("解析ms", Align.RIGHT),
                    Column("展开ms", Align.RIGHT),
                    Column("求解ms", Align.RIGHT),
                    Column("总ms", Align.RIGHT),
                    Column("代价", Align.RIGHT),
                    Column("硬违反", Align.RIGHT),
                    Column("连音", Align.RIGHT),
                    Column("候选", Align.RIGHT),
                    Column("置信度", Align.RIGHT),
                ),
                rows = rows.map { row ->
                    if (row.error != null) {
                        listOf(
                            "✗ ${row.name}",
                            "-", "-", "-", "-", "-", "-", "-", "-", "-", "-", "n/a",
                        )
                    } else {
                        val mark = if (isSlow(row.totalMs)) "⚠ " else ""
                        listOf(
                            mark + row.name,
                            row.measures.toString(),
                            row.events.toString(),
                            row.parseMs.ms(),
                            row.expandMs.ms(),
                            row.solveMs.ms(),
                            row.totalMs.ms(),
                            row.cost?.cost() ?: "-",
                            row.violations.toString(),
                            row.slurs.toString(),
                            row.candidates.toString(),
                            "n/a",
                        )
                    }
                },
                totalRow = listOf(
                    "合计（${rows.count { it.error == null }}/${rows.size} 首）",
                    rows.sumOf { it.measures }.toString(),
                    rows.sumOf { it.events }.toString(),
                    rows.sumOf { it.parseMs }.ms(),
                    rows.sumOf { it.expandMs }.ms(),
                    rows.sumOf { it.solveMs }.ms(),
                    rows.sumOf { it.totalMs }.ms(),
                    rows.mapNotNull { it.cost }.sum().cost(),
                    rows.sumOf { it.violations }.toString(),
                    rows.sumOf { it.slurs }.toString(),
                    "-",
                    "n/a",
                ),
            ),
        )

        println()
        println("注：")
        println("  · 总耗时 = 解析 + 展开 + 求解；不含 JVM 启动、类加载与写文件。")
        println("  · 硬违反 = H1–H5 独立复检（音高 / 范围 / 一一对应 / 同时同弦 / 同弦时间重叠）。")
        println("  · 连音 = H10/H11（击勾弦同把位、滑音标记），种类取自 LinearEvent.slur_kinds。")
        println(
            "  · 置信度 n/a：求解器当前不产出逐音置信度；该字段属识别通道（T-0507）的产物，" +
                "指法求解侧暂不提供（FingeringAssignment 无此字段）。",
        )
        if (anySlow) {
            println(
                "  · ⚠ = 总耗时 > ${Pipeline.DEFAULT_TIME_BUDGET_MS} ms（单页求解预算）" +
                    " 或 > 2× 全体中位数（${median.ms()} ms）；样本少时中位数不稳定，以绝对预算为主。",
            )
        }
        rows.filter { it.error != null }.forEach { println("  · ✗ ${it.name}：${it.error}") }
        rows.filter { it.slurs > 0 }.forEach {
            println("  · 连音语义：${it.name} ${it.slurs} 条 H10/H11（起点事件可能缺少 slur_kinds）")
        }

        println()
        val exit = when {
            inputErrors -> 2
            anyQuality -> 1
            else -> 0
        }
        println(
            when (exit) {
                2 -> "结果：有输入错误（退出码 2）"
                1 -> "结果：有质量问题（退出码 1）"
                else -> "结果：通过"
            },
        )
        return exit
    }

    private fun runOne(file: File, budgetMs: Int): BenchRow {
        val loaded = Pipeline.load(file)
        val stats = EventStats(loaded)
        return when (val outcome = Pipeline.solve(loaded, maxCandidates = 3, timeBudgetMs = budgetMs)) {
            is SolveOutcome.Failed -> BenchRow(
                name = file.name,
                measures = loaded.score.measures.size,
                events = stats.total,
                parseMs = loaded.parseMs,
                expandMs = loaded.expandMs,
                solveMs = outcome.solveMs,
                cost = null,
                violations = 0,
                slurs = 0,
                candidates = 0,
                unsolvable = 0,
                error = outcome.message,
            )
            is SolveOutcome.Ok -> {
                val solution: FingeringSolution? = outcome.result.candidates.firstOrNull()
                val violations = solution?.let { HardConstraintVerifier.recheck(loaded, it).size } ?: 0
                val slurs = solution?.let { SlurSemanticsVerifier.recheck(loaded.score, it).size } ?: 0
                BenchRow(
                    name = file.name,
                    measures = loaded.score.measures.size,
                    events = stats.total,
                    parseMs = loaded.parseMs,
                    expandMs = loaded.expandMs,
                    solveMs = outcome.solveMs,
                    cost = solution?.total_cost,
                    violations = violations,
                    slurs = slurs,
                    candidates = outcome.result.candidates.size,
                    unsolvable = outcome.result.unsolvable.size,
                    error = null,
                )
            }
        }
    }

    private class BenchRow(
        val name: String,
        val measures: Int,
        val events: Int,
        val parseMs: Double,
        val expandMs: Double,
        val solveMs: Double,
        val cost: Double?,
        val violations: Int,
        val slurs: Int,
        val candidates: Int,
        val unsolvable: Int,
        val error: String?,
    ) {
        val totalMs: Double get() = parseMs + expandMs + solveMs

        companion object {
            fun failed(file: File, message: String): BenchRow = BenchRow(
                name = file.name,
                measures = 0,
                events = 0,
                parseMs = 0.0,
                expandMs = 0.0,
                solveMs = 0.0,
                cost = null,
                violations = 0,
                slurs = 0,
                candidates = 0,
                unsolvable = 0,
                error = message,
            )
        }
    }
}
