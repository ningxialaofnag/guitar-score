package com.guitarscore.tools.scorelint

import java.io.File
import kotlin.system.exitProcess

/**
 * `score-lint` 入口：只做「解析参数 → 分发 → 用退出码收尾」，业务都在各 Command 里。
 *
 * 退出码（CI 靠它判断，不要改）：
 * - 0：全部通过（求解成功、无硬约束违反、校验无问题）；
 * - 1：有质量问题（`validate` 报问题 / 硬约束违反 / 无解 / 导出复检失败）；
 * - 2：输入错误（文件不存在、格式不支持、参数用法错、打不开目录）。
 */
fun main(args: Array<String>) {
    val code = try {
        Cli.run(args)
    } catch (e: UsageError) {
        System.err.println("用法错误：${e.message}")
        System.err.println()
        System.err.println(Cli.USAGE.trimEnd())
        2
    } catch (e: InputError) {
        System.err.println("输入错误：${e.message}")
        2
    } catch (e: Throwable) {
        // 不吞栈：工具崩了要能定位，但退出码仍按「输入/质量」以外的内部错误给 2，
        // 避免 CI 把崩溃误当成「有质量问题」而放过一次损坏的构建产物。
        System.err.println("内部错误：${e::class.simpleName}: ${e.message}")
        e.printStackTrace()
        2
    }
    System.out.flush()
    System.err.flush()
    exitProcess(code)
}

/** 参数用法错误（退出码 2）。 */
class UsageError(message: String) : Exception(message)

/** 输入文件/目录错误（退出码 2）。 */
class InputError(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 命令实现。 */
internal interface Command {
    fun run(args: List<String>): Int
}

internal object Cli {

    val USAGE = """
        score-lint —— 古典吉他智能谱务系统 · 命令行谱务工具（T-0206）

        用法：
          score-lint solve <input.musicxml> [-o out.musicxml] [-n 3]
              导入 → 展开 → 求解指法 → 导出带指法标记的 MusicXML。
          score-lint check <input.musicxml>
              只跑导入 + 展开 + 校验，打印全部 validate 问题（按 measure_index 排序）。
          score-lint bench <file.musicxml>... [--budget-ms 400]
              批量求解并打表：解析/展开/求解/总耗时、代价、硬约束违反、置信度。
          score-lint transcribe <notes.json> [-o out.musicxml] [--bpm N] [--title T] [--grid N] [--finger]
              转谱出口（T-0506）：把「听到的音」量化成单声部谱面并导出 MusicXML；
              输入是检测结果 JSON（notes[].t/midi/conf），不是音频；--finger 再接 A1 求解指法。
          score-lint golden [--dir core-test/golden/scores]
              跑黄金集，与标注逐音对比：首选一致率、弦品一致率、前三覆盖、耗时。
          score-lint route-metrics [--dir core-test/golden/scores] [--strict]
              按技术路线 §8.3 输出验收度量：top-1（单声部/复音）、前三覆盖、
              硬约束、旋律换弦率、换把频次、耗时；默认只报告，--strict 才按门槛判退出码。
          score-lint --help
              显示本说明。

        退出码：
          0 = 全部通过；1 = 有质量问题（校验失败 / 硬约束违反 / 无解）；
          2 = 输入错误（文件不存在 / 格式不支持 / 参数用法错）。

        默认路径与工作目录：
          `golden` 的 --dir、`solve/check/bench` 的相对路径都先按当前目录解析；
          `--dir` 默认值会向上查找含 settings.gradle.kts 的仓库根，
          也接受环境变量 GUITARSCORE_ROOT 或 -Dguitarscore.root=...。
    """.trimIndent()

    fun run(args: Array<String>): Int {
        if (args.isEmpty()) throw UsageError("缺少子命令")
        val rest = args.drop(1)
        if (rest.any { it == "-h" || it == "--help" }) {
            println(USAGE)
            return 0
        }
        return when (val command = args[0]) {
            "-h", "--help", "help" -> {
                println(USAGE)
                0
            }
            "solve" -> SolveCommand.run(rest)
            "check" -> CheckCommand.run(rest)
            "bench" -> BenchCommand.run(rest)
            "golden" -> GoldenCommand.run(rest)
            "route-metrics" -> RouteMetricsCommand.run(rest)
            "transcribe" -> TranscribeCommand.run(rest)
            else -> throw UsageError("未知子命令：$command")
        }
    }

    /** 仓库根：`-Dguitarscore.root` → `GUITARSCORE_ROOT` → 向上找 settings.gradle.kts。 */
    fun repoRoot(start: File = File(System.getProperty("user.dir"))): File? {
        System.getProperty("guitarscore.root")?.let { return File(it).absoluteFile }
        System.getenv("GUITARSCORE_ROOT")?.takeIf { it.isNotBlank() }?.let { return File(it).absoluteFile }
        var dir: File? = start.absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile && File(dir, "core-test/golden").isDirectory) {
                return dir
            }
            dir = dir.parentFile
        }
        return null
    }

    /** 把用户给的路径解析成绝对文件；相对路径按当前目录，找不到再按仓库根兜底。 */
    fun resolvePath(argument: String): File {
        val direct = File(argument)
        if (direct.isAbsolute) return direct.absoluteFile
        val fromCwd = direct.absoluteFile
        if (fromCwd.exists()) return fromCwd
        val fromRoot = repoRoot()?.let { File(it, argument).absoluteFile }
        return fromRoot ?: fromCwd
    }
}
