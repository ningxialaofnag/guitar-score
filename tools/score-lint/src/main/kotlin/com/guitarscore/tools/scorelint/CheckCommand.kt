package com.guitarscore.tools.scorelint

import com.guitarscore.contract.IssueSeverity
import com.guitarscore.core.semantic.ScoreSemantics

/**
 * `check <input.musicxml>` —— 只跑导入 + 展开 + `ScoreSemantics.validate`。
 *
 * 不打求解器：这一步回答的是「谱面本身有没有问题」，与「指法解不解得出来」是两件事。
 * 退出码 1 表示有质量问题；问题按 `measure_index` 排序（没有小节的排最后）。
 */
internal object CheckCommand {

    fun run(args: List<String>): Int {
        if (args.isEmpty()) throw UsageError("check 缺少输入文件")
        if (args.size > 1) throw UsageError("check 只接一首谱；批量请用 bench")
        val file = inputFile(args[0])

        val loaded = Pipeline.load(file)
        val stats = EventStats(loaded)
        val validateStart = System.nanoTime()
        val issues = ScoreSemantics.validate(loaded.score)
        val validateMs = (System.nanoTime() - validateStart) / 1_000_000.0
        val sorted = issues.sortedWith(
            compareBy(
                { it.measure_index ?: Int.MAX_VALUE },
                { it.linear_index ?: Int.MAX_VALUE },
                { it.code },
            ),
        )

        printHeadline("score-lint check")
        printField("乐谱", file.path)
        printField("曲目", loaded.score.meta.title ?: file.name)
        printField("小节", "${loaded.score.measures.size}")
        printField(
            "事件",
            "${stats.total}（发声 ${stats.sounding}，休止 ${stats.rests}，纯延音终点 ${stats.pureTieStops}）",
        )
        printField(
            "耗时",
            "解析 ${loaded.parseMs.ms()} ms | 展开 ${loaded.expandMs.ms()} ms | 校验 ${validateMs.ms()} ms | " +
                "总 ${(loaded.parseMs + loaded.expandMs + validateMs).ms()} ms",
        )

        val errors = sorted.count { it.severity == IssueSeverity.ERROR }
        val warnings = sorted.count { it.severity == IssueSeverity.WARN }
        val infos = sorted.count { it.severity == IssueSeverity.INFO }
        println()
        printField("问题", "${sorted.size} 条（错误 $errors / 警告 $warnings / 提示 $infos）")

        if (sorted.isEmpty()) {
            println()
            println("结果：通过（validate 没有报任何问题）")
            return 0
        }

        println()
        println(
            renderTable(
                columns = listOf(
                    Column("#", Align.RIGHT),
                    Column("严重"),
                    Column("代码"),
                    Column("小节", Align.RIGHT),
                    Column("音符"),
                    Column("说明"),
                ),
                rows = sorted.mapIndexed { index, issue ->
                    listOf(
                        "${index + 1}",
                        severityLabel(issue.severity),
                        issue.code,
                        issue.measure_index?.plus(1)?.toString() ?: "-",
                        issue.note_id ?: "-",
                        truncateToWidth(issue.message, 88),
                    )
                },
            ),
        )

        println()
        println("结果：有质量问题（退出码 1）")
        return 1
    }

    private fun severityLabel(severity: IssueSeverity): String = when (severity) {
        IssueSeverity.ERROR -> "错误"
        IssueSeverity.WARN -> "警告"
        IssueSeverity.INFO -> "提示"
    }
}
