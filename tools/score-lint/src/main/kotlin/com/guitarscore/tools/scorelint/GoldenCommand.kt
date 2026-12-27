package com.guitarscore.tools.scorelint

import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.LinearEvent
import java.io.File
import java.security.MessageDigest

/**
 * `golden [--dir core-test/golden/scores]` —— 跑黄金集，与人工标注逐音对比。
 *
 * ## 判定口径（写死，对齐 `core-test/golden/ANNOTATION.md` §3.3）
 *
 * 黄金集是**多解 + 一条推荐答案**，不是唯一答案：
 *
 * | 指标 | 口径 |
 * |---|---|
 * | 首选一致率 | 求解器 rank 1 的 `(string_id, fret, left_finger)` 与标注 **rank 1** 完全相同的音数 / 发声总音数 |
 * | 弦品一致率 | 同上，但只比 `(string_id, fret)`（把「手指编号不同」这一层差异摘出来） |
 * | 右手一致率 | rank 1 的 `right_finger` 与标注 rank 1 相同的音数 / 发声总音数（单独统计，按协议不混进左手） |
 * | 前三覆盖（曲） | solver top-3 中存在一条与标注**任一**可接受候选逐音完全相同的候选 |
 * | 前三覆盖（音） | 逐音：solver top-3 中存在某条候选在该音上与标注 rank 1 完全相同 |
 *
 * 硬约束由 [HardConstraintVerifier] 独立复检 H1–H5；任何硬违反或求解失败都退出码 1。
 * 一致率本身**不设阈值**：黄金集五首全部 `pending_expert_review`（协议 §0），
 * 拿阈值卡构建会把「标注尚未复核」误判成「算法不合格」。
 *
 * ## 完整性
 *
 * 每条标注带 `musicxml.sha256`；本命令会重算文件哈希，对不上直接报输入错误（退出码 2），
 * 避免「拿改过的谱去和旧标注比」。
 */
internal object GoldenCommand {

    fun run(args: List<String>): Int {
        var dirArgument: String? = null
        var verbose = false
        var index = 0
        while (index < args.size) {
            when (val arg = args[index]) {
                "--dir" -> dirArgument = args.getOrNull(++index) ?: throw UsageError("--dir 需要一个目录")
                "-v", "--verbose" -> verbose = true
                else -> {
                    if (arg.startsWith("-")) throw UsageError("未知选项：$arg")
                    throw UsageError("golden 不接受位置参数；用 --dir 指定目录（当前：$arg）")
                }
            }
            index++
        }

        val dir = resolveDir(dirArgument)
        val annotations = dir.listFiles { file -> file.isFile && file.name.endsWith(".annotation.json") }
            ?.sortedBy { it.name }
            ?: throw InputError("读不了目录：${dir.path}")
        if (annotations.isEmpty()) {
            throw InputError("目录里没有 *.annotation.json：${dir.path}")
        }

        printHeadline("score-lint golden")
        printField("目录", dir.path)
        printField("样本", "${annotations.size} 首")
        printField("口径", "首选一致率 / 弦品一致率 / 右手一致率 / 前三覆盖（曲、音），对照标注 rank 1 与全部可接受候选")

        val rows = ArrayList<GoldenRow>()
        var inputError = false
        for (annotationFile in annotations) {
            val row = try {
                runOne(annotationFile, verbose)
            } catch (e: InputError) {
                inputError = true
                System.err.println("  ✗ ${annotationFile.name}：${e.message}")
                GoldenRow.failed(annotationFile.name, e.message ?: "输入错误")
            }
            rows += row
        }

        val scored = rows.filter { it.error == null }
        val totalNotes = scored.sumOf { it.notes }
        val anyQuality = rows.any {
            it.error != null || it.violations > 0 || it.slurs > 0 ||
                it.unsolvable > 0 || it.dataProblem != null
        }

        println()
        println(
            renderTable(
                columns = listOf(
                    Column("曲目"),
                    Column("音数", Align.RIGHT),
                    Column("首选一致", Align.RIGHT),
                    Column("弦品一致", Align.RIGHT),
                    Column("右手一致", Align.RIGHT),
                    Column("前三(曲)"),
                    Column("前三(音)", Align.RIGHT),
                    Column("硬违反", Align.RIGHT),
                    Column("连音", Align.RIGHT),
                    Column("耗时ms", Align.RIGHT),
                    Column("候选", Align.RIGHT),
                ),
                rows = rows.map { row ->
                    if (row.error != null) {
                        listOf("✗ ${row.shortName()}", "-", "-", "-", "-", "-", "-", "-", "-", "-", "-")
                    } else {
                        listOf(
                            row.shortName(),
                            row.notes.toString(),
                            ratio(row.exact, row.notes).percent(),
                            ratio(row.stringFret, row.notes).percent(),
                            ratio(row.rightHand, row.notes).percent(),
                            if (row.pieceTop3) "✓" else "—",
                            ratio(row.noteTop3, row.notes).percent(),
                            row.violations.toString(),
                            row.slurs.toString(),
                            row.totalMs.ms(),
                            row.candidates.toString(),
                        )
                    }
                },
                totalRow = listOf(
                    "合计（$totalNotes 音）",
                    totalNotes.toString(),
                    ratio(scored.sumOf { it.exact }, totalNotes).percent(),
                    ratio(scored.sumOf { it.stringFret }, totalNotes).percent(),
                    ratio(scored.sumOf { it.rightHand }, totalNotes).percent(),
                    "${scored.count { it.pieceTop3 }}/${scored.size}",
                    ratio(scored.sumOf { it.noteTop3 }, totalNotes).percent(),
                    scored.sumOf { it.violations }.toString(),
                    scored.sumOf { it.slurs }.toString(),
                    scored.sumOf { it.totalMs }.ms(),
                    "-",
                ),
            ),
        )

        println()
        println("注：")
        println("  · 前三(曲) = top-3 中存在一条与标注任一可接受候选逐音完全相同的候选；前三(音) 按音统计。")
        println("  · 硬违反 = H1–H5 独立复检；H6–H9 的完整语义由 core-test/golden/check_golden.py 覆盖。")
        println("  · 连音 = H10/H11（击勾弦同把位、滑音两端 is_slide），种类取自 LinearEvent.slur_kinds。")
        println("  · 耗时 = 解析 + 展开 + 求解（不含写文件与 JVM 启动）。")
        val statuses = scored.groupBy { it.status }
        if (statuses.isNotEmpty()) {
            println(
                "  · 标注状态：" + statuses.entries.joinToString("，") { (status, list) ->
                    "${list.size} 首 $status"
                } + "。按协议 §0，未双人复核前一致率不可对外声称「与专家一致」。",
            )
        }
        rows.filter { it.error != null }.forEach { println("  · ✗ ${it.name}：${it.error}") }
        rows.filter { it.dataProblem != null }.forEach { println("  · ⚠ ${it.name}：${it.dataProblem}") }
        rows.filter { it.slurs > 0 }.forEach { row ->
            println(
                "  · 连音语义：${row.name} ${row.slurs} 条 H10/H11（时间轴缺少起点种类时会退回 LEGATO，" +
                    "详见 docs/handoff/score-lint.md）",
            )
        }

        if (verbose) {
            val withSlurIssues = rows.filter { it.slurDetails.isNotEmpty() }
            if (withSlurIssues.isNotEmpty()) {
                println()
                println("连音语义问题：")
                for (row in withSlurIssues) {
                    println("  ${row.name}")
                    row.slurDetails.forEach { println("    - $it") }
                }
            }
            val withMismatches = rows.filter { it.mismatches.isNotEmpty() }
            if (withMismatches.isNotEmpty()) {
                println()
                println("逐音差异（每首最多 10 条）：")
                for (row in withMismatches) {
                    println("  ${row.shortName()}")
                    row.mismatches.forEach { println("    - $it") }
                }
            }
        }

        println()
        val exit = when {
            inputError -> 2
            anyQuality -> 1
            else -> 0
        }
        val slurTotal = scored.sumOf { it.slurs }
        val h15Total = scored.sumOf { it.violations }
        println(
            when (exit) {
                2 -> "结果：有输入错误（退出码 2）"
                1 -> if (slurTotal > 0 && h15Total == 0) {
                    "结果：有质量问题（连音语义 H10/H11 共 $slurTotal 条；H1–H5 为 0；" +
                        "先看起点事件的 slur_kinds 是否缺失，见 handoff）"
                } else {
                    "结果：有质量问题（求解失败/硬违反/连音语义/标注与谱面音数不符，退出码 1）"
                }
                else -> "结果：通过（硬违反 0、连音语义 0；一致率仅供分析，不作阈值）"
            },
        )
        return exit
    }

    private fun resolveDir(argument: String?): File {
        val dir = if (argument != null) {
            Cli.resolvePath(argument)
        } else {
            val root = Cli.repoRoot()
                ?: throw InputError(
                    "找不到仓库根（含 settings.gradle.kts 与 core-test/golden 的目录）；" +
                        "请用 --dir 指定，或设置 GUITARSCORE_ROOT / -Dguitarscore.root",
                )
            File(root, "core-test/golden/scores")
        }
        if (!dir.isDirectory) throw InputError("不是目录或不存在：${dir.path}")
        return dir
    }

    private fun runOne(annotationFile: File, verbose: Boolean): GoldenRow {
        val annotation = GoldenAnnotationReader.read(annotationFile)
        val musicXml = File(annotationFile.parentFile, annotation.slug + ".musicxml")
        if (!musicXml.isFile) {
            throw InputError("标注对应的 MusicXML 不存在：${musicXml.path}")
        }
        val actualSha = sha256(musicXml.readBytes())
        val declaredSha = annotation.musicXmlSha256
        if (declaredSha != null && !declaredSha.equals(actualSha, ignoreCase = true)) {
            throw InputError(
                "MusicXML 哈希与标注不符：${musicXml.name}\n" +
                    "  标注 ${declaredSha}\n  实际 $actualSha",
            )
        }

        val loaded = Pipeline.load(musicXml)
        val outcome = Pipeline.solve(loaded, maxCandidates = 3)
        if (outcome is SolveOutcome.Failed) {
            return GoldenRow.failed(annotation.slug, outcome.message)
        }
        val result = (outcome as SolveOutcome.Ok).result
        val solution = result.candidates.firstOrNull()
        if (solution == null) {
            return GoldenRow.failed(annotation.slug, "求解器没有返回候选（无解 ${result.unsolvable.size} 条）")
        }

        val expected = annotation.recommended
        val rank1 = solution.assignments.associateBy { it.note_id }
        val sounding = loaded.soundingEvents

        var exact = 0
        var stringFret = 0
        var rightHand = 0
        var noteTop3 = 0
        val mismatches = ArrayList<String>()

        for (event in sounding) {
            val expectedAssignment = expected.byNoteId[event.note_id]
            if (expectedAssignment == null) {
                if (mismatches.size < 10) {
                    mismatches += "${event.note_id}：标注里没有这条 assignment（谱面有音）"
                }
                continue
            }
            val actual = rank1[event.note_id]
            if (actual == null) {
                if (mismatches.size < 10) {
                    mismatches += "${event.note_id}：求解器没有给这条音 assignment"
                }
            } else {
                val sameStringFret =
                    actual.string_id == expectedAssignment.stringId && actual.fret == expectedAssignment.fret
                val sameFinger = actual.left_finger == expectedAssignment.leftFinger
                if (sameStringFret) {
                    stringFret++
                    if (sameFinger) exact++
                }
                if (actual.right_finger == expectedAssignment.rightFinger) rightHand++
                if (mismatches.size < 10 && !(sameStringFret && sameFinger)) {
                    mismatches += "${event.note_id}(m${event.score_measure_index} tick${event.onset_tick}) " +
                        "标注=s${expectedAssignment.stringId}f${expectedAssignment.fret}/" +
                        "${expectedAssignment.leftFinger ?: "-"} 求解=s${actual.string_id}f${actual.fret}/" +
                        "${actual.left_finger ?: "-"}"
                }
            }
            if (coversNote(result.candidates, event.note_id, expectedAssignment)) noteTop3++
        }

        // 前三覆盖（曲）：solver 任一候选 × 标注任一可接受候选，逐音完全相同。
        val pieceTop3 = result.candidates.any { candidate ->
            annotation.candidates.any { acceptable ->
                coversPiece(candidate, sounding, acceptable.byNoteId)
            }
        }

        val violations = HardConstraintVerifier.recheck(loaded, solution)
        val slurViolations = SlurSemanticsVerifier.recheck(loaded.score, solution)
        val annotationMismatch = if (sounding.size != expected.assignments.size) {
            "谱面发声 ${sounding.size} 音 ≠ 标注 ${expected.assignments.size} 条 assignment"
        } else {
            null
        }

        return GoldenRow(
            name = annotation.slug,
            title = annotation.title,
            notes = sounding.size,
            exact = exact,
            stringFret = stringFret,
            rightHand = rightHand,
            pieceTop3 = pieceTop3,
            noteTop3 = noteTop3,
            violations = violations.size,
            slurs = slurViolations.size,
            candidates = result.candidates.size,
            unsolvable = result.unsolvable.size,
            status = annotation.status,
            parseMs = loaded.parseMs,
            expandMs = loaded.expandMs,
            solveMs = outcome.solveMs,
            mismatches = mismatches,
            slurDetails = slurViolations.take(6).map { it.toString() },
            dataProblem = annotationMismatch,
            error = null,
        )
    }

    private fun coversNote(
        candidates: List<FingeringSolution>,
        noteId: String,
        expected: AnnotationAssignment,
    ): Boolean = candidates.any { candidate ->
        val actual = candidate.assignments.firstOrNull { it.note_id == noteId } ?: return@any false
        actual.string_id == expected.stringId &&
            actual.fret == expected.fret &&
            actual.left_finger == expected.leftFinger
    }

    private fun coversPiece(
        candidate: FingeringSolution,
        sounding: List<LinearEvent>,
        expectedById: Map<String, AnnotationAssignment>,
    ): Boolean {
        val actualById: Map<String, FingeringAssignment> =
            candidate.assignments.associateBy { it.note_id }
        for (event in sounding) {
            val expected = expectedById[event.note_id] ?: return false
            val actual = actualById[event.note_id] ?: return false
            if (actual.string_id != expected.stringId) return false
            if (actual.fret != expected.fret) return false
            if (actual.left_finger != expected.leftFinger) return false
        }
        return true
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }

    private class GoldenRow(
        val name: String,
        val title: String?,
        val notes: Int,
        val exact: Int,
        val stringFret: Int,
        val rightHand: Int,
        val pieceTop3: Boolean,
        val noteTop3: Int,
        val violations: Int,
        val slurs: Int,
        val candidates: Int,
        val unsolvable: Int,
        val status: String,
        val parseMs: Double,
        val expandMs: Double,
        val solveMs: Double,
        val mismatches: List<String>,
        val slurDetails: List<String>,
        /** 标注与谱面的对应关系不一致（数据问题，退出码 1，但指标仍照常计算）。 */
        val dataProblem: String?,
        val error: String?,
    ) {
        val totalMs: Double get() = parseMs + expandMs + solveMs

        fun shortName(): String = truncateToWidth(name, 30)

        companion object {
            fun failed(name: String, message: String): GoldenRow = GoldenRow(
                name = name.removeSuffix(".annotation.json"),
                title = null,
                notes = 0,
                exact = 0,
                stringFret = 0,
                rightHand = 0,
                pieceTop3 = false,
                noteTop3 = 0,
                violations = 0,
                slurs = 0,
                candidates = 0,
                unsolvable = 0,
                status = "",
                parseMs = 0.0,
                expandMs = 0.0,
                solveMs = 0.0,
                mismatches = emptyList(),
                slurDetails = emptyList(),
                dataProblem = null,
                error = message,
            )
        }
    }
}
