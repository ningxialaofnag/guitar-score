package com.guitarscore.tools.scorelint

import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.LinearEvent
import com.guitarscore.core.fingering.BeamSearchSettings
import com.guitarscore.core.fingering.CostTotals
import com.guitarscore.core.fingering.FingeringDiagnostics
import com.guitarscore.core.fingering.MelodyLinePlanner
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * `route-metrics [--dir core-test/golden/scores] [--strict] [--misses]`
 *
 * 按《五线谱转六线谱技术路线 v1.0》§8.3 的口径，对黄金集逐首计算验收指标。
 * 这是**度量与门槛报告**，不重写或替代 `golden` 的一致性对比：
 *
 * | 指标 | 本命令的机械口径 |
 * |---|---|
 * | 硬约束 | `HardConstraintVerifier` 的 H1–H5 + `SlurSemanticsVerifier` 的 H10/H11（不是 H-01..H-32 全量） |
 * | 织体 | 任一 onset 同时有 >1 个发声音 →「复音」；否则「单声部」。这是对路线「复调」的操作性代理，不等于多声部乐理分析 |
 * | top-1 一致率 | 求解器 rank 1 的 (弦, 品, 左手指) 与标注 rank 1 完全相同的发声音数 / 发声音数 |
 * | 前三覆盖 | 逐音：top-3 任一候选在该音上与标注 rank 1 相同；逐曲：top-3 任一候选整曲吻合标注任一候选 |
 * | 旋律换弦率 | 每个 onset 取最高音当旋律代理；相邻旋律音换弦次数 / 旋律音数 × 10 |
 * | 换把频次 | 按 onset 分组，只看含按弦音（fret>0）的组；相邻组**物理把位** `max(1, position)` 不同计一次（契约 `position=0` 开放把位与 `position=1` 食指在 1 品是同一个手位，不能互相算换把）；次数 / 小节数 |
 * | 求解耗时 | 解析→展开→求解三段中的求解段；路线要求「32 小节单声部 < 200 ms」 |
 *
 * `--misses` 列出 top-3 未覆盖的每个音：期望的弦/品/指纹，以及每条候选实际给的
 * 弦/品/指纹，并标出是「弦品对、只有指纹不同」还是「弦品也不同」。它只诊断
 * N-20 的前三覆盖率，不改变任何指标口径。
 *
 * `--diagnostics` 打印 F-06 的引擎侧诊断：乐句（切分理由/趋势/截断步数）、束宽耗尽、
 * 手型枚举量、声部角色覆盖、主候选代价七项占比与求解耗时；`-v` 再展开逐乐句明细。
 * 诊断不改契约、不影响上面的任何指标。F-02 起还打印旋律线来源/不确定标记/4b 放宽步数。
 *
 * `--no-melody-first` 关闭 F-02 旋律优先（`melodyDeviationWeight` 置 0），
 * `--melody-weight <x>` 临时覆盖初始权重（默认 0.005），`--no-voice-context` 关闭声部
 * 角色/连接进入软代价（本来默认关闭）。这三个开关只用于 A/B 标定，不改变度量口径；
 * 对照见 `docs/handoff/route-melody.md`。
 * `--adaptive-beam` 打开 F-04 的自动加宽（束宽耗尽后加倍重跑），`--adaptive-beam-max <n>`
 * 设上限（默认 256）；默认关闭，F-09 的初始 64 与 400 ms 预算不变。打开后仍受同一
 * `time_budget_ms` 约束，超预算的行会按求解失败报告。
 * `--beam-width <n>` 覆盖初始束宽（默认 64，只用于 A/B 与 F-04 实验；F-09 不变）。
 *
 * 黄金集五首仍是 `pending_expert_review`（协议 §0），所以默认退出码 0、只报告；
 * `--strict` 才按门槛给退出码 1。即便 `--strict` 通过，也只能说明当前这套机器标注
 * 上的度量达标，不能对外声称「与专家一致」。
 */
internal object RouteMetricsCommand {

    fun run(args: List<String>): Int {
        var dirArgument: String? = null
        var strict = false
        var verbose = false
        var showMisses = false
        var showDiagnostics = false
        var useMelodyFirst = true
        var melodyDeviationWeight = MelodyLinePlanner.DEFAULT_DEVIATION_WEIGHT
        var useVoiceContext = false
        var useOpenStringContext = true
        var beamWidth = Pipeline.DEFAULT_BEAM_WIDTH
        var useAdaptiveBeamWidth = false
        var maxAdaptiveBeamWidth = BeamSearchSettings.DEFAULT_MAX_ADAPTIVE_BEAM_WIDTH
        var index = 0
        while (index < args.size) {
            when (val arg = args[index]) {
                "--dir" -> dirArgument = args.getOrNull(++index) ?: throw UsageError("--dir 需要一个目录")
                "--strict" -> strict = true
                "-v", "--verbose" -> verbose = true
                "--misses" -> showMisses = true
                "--diagnostics" -> showDiagnostics = true
                "--no-melody-first" -> useMelodyFirst = false
                "--voice-context" -> useVoiceContext = true
                "--no-voice-context" -> useVoiceContext = false
                "--open-string-context" -> useOpenStringContext = true
                "--no-open-string-context" -> useOpenStringContext = false
                "--melody-weight" -> {
                    val raw = args.getOrNull(++index)
                        ?: throw UsageError("--melody-weight 需要一个非负数")
                    melodyDeviationWeight = raw.toDoubleOrNull()
                        ?: throw UsageError("--melody-weight 不是数字：$raw")
                }
                "--adaptive-beam" -> useAdaptiveBeamWidth = true
                "--beam-width" -> {
                    val raw = args.getOrNull(++index)
                        ?: throw UsageError("--beam-width 需要一个正整数")
                    beamWidth = raw.toIntOrNull()?.takeIf { it > 0 }
                        ?: throw UsageError("--beam-width 必须是正整数：$raw")
                }
                "--adaptive-beam-max" -> {
                    val raw = args.getOrNull(++index)
                        ?: throw UsageError("--adaptive-beam-max 需要一个正整数")
                    maxAdaptiveBeamWidth = raw.toIntOrNull()?.takeIf { it > 0 }
                        ?: throw UsageError("--adaptive-beam-max 必须是正整数：$raw")
                }
                else -> {
                    if (arg.startsWith("-")) throw UsageError("未知选项：$arg")
                    throw UsageError("route-metrics 不接受位置参数；用 --dir 指定目录（当前：$arg）")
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

        printHeadline("score-lint route-metrics")
        printField("目录", dir.path)
        printField("样本", "${annotations.size} 首")
        printField("口径", "路线 §8.3；* 旋律列=每个 onset 的最高音代理（非人工旋律声部）；复音=任一 onset 同时多音")
        printField(
            "求解模式",
                "旋律优先=${if (useMelodyFirst) "开" else "关"}（权重 $melodyDeviationWeight）；" +
                    "声部语境=${if (useVoiceContext) "开" else "关"}；" +
                    "空弦乐句语境=${if (useOpenStringContext) "开" else "关"}；" +
                    "初始束宽=$beamWidth；" +
                "自适应束宽=${if (useAdaptiveBeamWidth) "开（上限 $maxAdaptiveBeamWidth）" else "关"}",
        )
        printField(
            "边界",
            "硬约束只复检 H1–H5 与 H10/H11；H-06..H-09、H-12..H-32 尚未纳入本命令",
        )

        val rows = annotations.map {
            runOne(
                it,
                useMelodyFirst,
                melodyDeviationWeight,
                useVoiceContext,
                useOpenStringContext,
                beamWidth,
                useAdaptiveBeamWidth,
                maxAdaptiveBeamWidth,
            )
        }
        val scored = rows.filter { it.error == null }

        println()
        println(
            renderTable(
                columns = listOf(
                    Column("曲目"),
                    Column("小节", Align.RIGHT),
                    Column("音数", Align.RIGHT),
                    Column("织体"),
                    Column("首选一致", Align.RIGHT),
                    Column("弦品一致", Align.RIGHT),
                    Column("前三(曲)"),
                    Column("前三(音)", Align.RIGHT),
                    Column("H1–H5", Align.RIGHT),
                    Column("H10/11", Align.RIGHT),
                    Column("换弦/10音*", Align.RIGHT),
                    Column("换把/小节", Align.RIGHT),
                    Column("求解ms", Align.RIGHT),
                ),
                rows = rows.map { row ->
                    if (row.error != null) {
                        listOf("✗ ${truncateToWidth(row.name, 28)}") + List(12) { "-" }
                    } else {
                        listOf(
                            truncateToWidth(row.name, 28),
                            row.measures.toString(),
                            row.notes.toString(),
                            row.texture.label,
                            ratio(row.exact, row.notes).percent(),
                            ratio(row.stringFret, row.notes).percent(),
                            if (row.pieceTop3) "✓" else "—",
                            ratio(row.noteTop3, row.notes).percent(),
                            row.h1to5Violations.toString(),
                            row.slurViolations.toString(),
                            perTen(row.melodyStringChanges, row.melodyNotes),
                            if (row.measures > 0) {
                                String.format(Locale.US, "%.2f", row.positionChanges.toDouble() / row.measures)
                            } else {
                                "-"
                            },
                            row.solveMs.ms(),
                        )
                    }
                },
                totalRow = listOf(
                    "合计（${scored.size} 首）",
                    scored.sumOf { it.measures }.toString(),
                    scored.sumOf { it.notes }.toString(),
                    "-",
                    ratio(scored.sumOf { it.exact }, scored.sumOf { it.notes }).percent(),
                    ratio(scored.sumOf { it.stringFret }, scored.sumOf { it.notes }).percent(),
                    "${scored.count { it.pieceTop3 }}/${scored.size}",
                    ratio(scored.sumOf { it.noteTop3 }, scored.sumOf { it.notes }).percent(),
                    scored.sumOf { it.h1to5Violations }.toString(),
                    scored.sumOf { it.slurViolations }.toString(),
                    perTen(scored.sumOf { it.melodyStringChanges }, scored.sumOf { it.melodyNotes }),
                    if (scored.sumOf { it.measures } > 0) {
                        String.format(
                            Locale.US,
                            "%.2f",
                            scored.sumOf { it.positionChanges }.toDouble() / scored.sumOf { it.measures },
                        )
                    } else {
                        "-"
                    },
                    scored.sumOf { it.solveMs }.ms(),
                ),
            ),
        )

        println()
        println("门槛核对（路线 §8.3；标注仍未双人复核，以下只是当前工程基线）")
        val checks = thresholdChecks(scored)
        for (check in checks) {
            println("  [${check.status.mark}] ${check.label}：${check.detail}")
        }

        val statuses = scored.groupBy { it.status }
        if (statuses.isNotEmpty()) {
            println(
                "  标注状态：" + statuses.entries.joinToString("，") { (status, list) ->
                    "${list.size} 首 $status"
                } + "；未复核前不得对外声称「与专家一致」。",
            )
        }
        rows.filter { it.error != null }.forEach { println("  · ✗ ${it.name}：${it.error}") }

        if (verbose) {
            println()
            println("逐曲明细：")
            for (row in scored) {
                println(
                    "  ${row.name}: 小节=${row.measures} 音=${row.notes} 织体=${row.texture.label} " +
                        "旋律音=${row.melodyNotes} 换弦=${row.melodyStringChanges} " +
                        "换把=${row.positionChanges} 候选=${row.candidates} " +
                        "解析=${row.parseMs.ms()}ms 展开=${row.expandMs.ms()}ms 求解=${row.solveMs.ms()}ms",
                )
            }
        }

        if (showMisses) {
            println()
            val totalMisses = scored.sumOf { it.misses.size }
            val fingerOnly = scored.sumOf { row -> row.misses.count { it.kind == MissKind.FINGER_ONLY } }
            val placeWrong = scored.sumOf { row -> row.misses.count { it.kind == MissKind.STRING_FRET_WRONG } }
            val mixed = scored.sumOf { row -> row.misses.count { it.kind == MissKind.MIXED } }
            println(
                "前三未覆盖明细：共 $totalMisses 音" +
                    "（弦品对、仅手指不同 $fingerOnly；弦品不同 $placeWrong；各候选类型不一致 $mixed）",
            )
            for (row in scored) {
                if (row.misses.isEmpty()) continue
                println("  ${row.name}（${row.misses.size} 音）：")
                for (miss in row.misses) {
                    println("    ${miss.noteId}: 期望 ${miss.expectedText} | ${miss.candidatesText}")
                }
            }
        }

        if (showDiagnostics) printDiagnostics(scored, verbose)

        println()
        val hasError = rows.any { it.error != null }
        val hardFail = scored.any { it.h1to5Violations > 0 || it.slurViolations > 0 }
        val strictFail = checks.any { it.status != CheckStatus.PASS }
        val exit = when {
            hasError -> 1
            strict && (strictFail || hardFail) -> 1
            else -> 0
        }
        println(
            when {
                hasError -> "结果：有求解/输入错误（退出码 1）"
                exit == 1 -> "结果：--strict 未通过（有门槛未达标或证据缺失，退出码 1）"
                hardFail -> "结果：报告已生成；存在硬约束违规（默认退出码 0，--strict 时为 1）"
                else -> "结果：报告已生成（默认退出码 0；加 --strict 才按门槛判断）"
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
                        "请用 --dir 指定，或设置 GUITARSCORE_ROOT",
                )
            File(root, "core-test/golden/scores")
        }
        if (!dir.isDirectory) throw InputError("不是目录或不存在：${dir.path}")
        return dir
    }

    private fun runOne(
        annotationFile: File,
        useMelodyFirst: Boolean,
        melodyDeviationWeight: Double,
        useVoiceContext: Boolean,
        useOpenStringContext: Boolean,
        beamWidth: Int,
        useAdaptiveBeamWidth: Boolean,
        maxAdaptiveBeamWidth: Int,
    ): RouteRow {
        val name = annotationFile.name.removeSuffix(".annotation.json")
        return try {
            val annotation = GoldenAnnotationReader.read(annotationFile)
            val musicXml = File(annotationFile.parentFile, annotation.slug + ".musicxml")
            if (!musicXml.isFile) throw InputError("标注对应的 MusicXML 不存在：${musicXml.path}")
            val actualSha = sha256(musicXml.readBytes())
            val declaredSha = annotation.musicXmlSha256
            if (declaredSha != null && !declaredSha.equals(actualSha, ignoreCase = true)) {
                throw InputError("MusicXML 哈希与标注不符：${musicXml.name}")
            }

            val loaded = Pipeline.load(musicXml)
            val outcome = Pipeline.solve(
                loaded,
                maxCandidates = 3,
                useMelodyFirst = useMelodyFirst,
                melodyDeviationWeight = melodyDeviationWeight,
                useVoiceContext = useVoiceContext,
                useOpenStringContext = useOpenStringContext,
                beamWidth = beamWidth,
                useAdaptiveBeamWidth = useAdaptiveBeamWidth,
                maxAdaptiveBeamWidth = maxAdaptiveBeamWidth,
            )
            if (outcome is SolveOutcome.Failed) {
                return RouteRow.failed(name, outcome.message)
            }
            val result = (outcome as SolveOutcome.Ok).result
            val solution = result.candidates.firstOrNull()
                ?: return RouteRow.failed(name, "求解器没有返回候选（无解 ${result.unsolvable.size} 条）")

            val expected = annotation.recommended
            val rank1 = solution.assignments.associateBy { it.note_id }
            val sounding = loaded.soundingEvents
            var exact = 0
            var stringFret = 0
            var noteTop3 = 0
            val misses = ArrayList<NoteMiss>()
            for (event in sounding) {
                val expectedAssignment = expected.byNoteId[event.note_id] ?: continue
                val actual = rank1[event.note_id] ?: continue
                val sameStringFret =
                    actual.string_id == expectedAssignment.stringId && actual.fret == expectedAssignment.fret
                if (sameStringFret) {
                    stringFret++
                    if (actual.left_finger == expectedAssignment.leftFinger) exact++
                }
                if (coversNote(result.candidates, event.note_id, expectedAssignment)) {
                    noteTop3++
                } else {
                    misses += missOf(event.note_id, expectedAssignment, result.candidates)
                }
            }
            val pieceTop3 = result.candidates.any { candidate ->
                annotation.candidates.any { coversPiece(candidate, sounding, it.byNoteId) }
            }

            val melody = melodyProxy(loaded, rank1)
            val positionChanges = positionChanges(loaded, rank1)
            RouteRow(
                name = name,
                measures = loaded.score.measures.size,
                notes = sounding.size,
                texture = textureOf(loaded),
                exact = exact,
                stringFret = stringFret,
                pieceTop3 = pieceTop3,
                noteTop3 = noteTop3,
                h1to5Violations = HardConstraintVerifier.recheck(loaded, solution).size,
                slurViolations = SlurSemanticsVerifier.recheck(loaded.score, solution).size,
                melodyNotes = melody.notes,
                melodyStringChanges = melody.changes,
                positionChanges = positionChanges,
                candidates = result.candidates.size,
                status = annotation.status,
                parseMs = loaded.parseMs,
                expandMs = loaded.expandMs,
                solveMs = outcome.solveMs,
                misses = misses,
                error = null,
                diagnostics = outcome.diagnostics,
            )
        } catch (e: InputError) {
            RouteRow.failed(name, e.message ?: "输入错误")
        }
    }

    private fun coversNote(candidates: List<FingeringSolution>, noteId: String, expected: AnnotationAssignment): Boolean =
        candidates.any { candidate ->
            val actual = candidate.assignments.firstOrNull { it.note_id == noteId } ?: return@any false
            actual.string_id == expected.stringId &&
                actual.fret == expected.fret &&
                actual.left_finger == expected.leftFinger
        }

    /** top-3 没有覆盖到的音：期望与每条候选的实际给法。 */
    private fun missOf(
        noteId: String,
        expected: AnnotationAssignment,
        candidates: List<FingeringSolution>,
    ): NoteMiss {
        val views = candidates.map { candidate ->
            candidate.assignments.firstOrNull { it.note_id == noteId }?.let { actual ->
                MissCandidate(
                    candidate.candidate_rank,
                    candidate.label.wire,
                    actual.string_id,
                    actual.fret,
                    actual.left_finger,
                )
            }
        }
        val kind = classifyMiss(expected.stringId, expected.fret, expected.leftFinger, views)
        return NoteMiss(noteId, expected.stringId, expected.fret, expected.leftFinger, views, kind)
    }

    private fun coversPiece(
        candidate: FingeringSolution,
        sounding: List<LinearEvent>,
        expectedById: Map<String, AnnotationAssignment>,
    ): Boolean {
        val actualById = candidate.assignments.associateBy { it.note_id }
        for (event in sounding) {
            val expected = expectedById[event.note_id] ?: return false
            val actual = actualById[event.note_id] ?: return false
            if (actual.string_id != expected.stringId) return false
            if (actual.fret != expected.fret) return false
            if (actual.left_finger != expected.leftFinger) return false
        }
        return true
    }

    private fun textureOf(loaded: LoadedScore): Texture {
        val counts = loaded.soundingEvents.groupingBy { it.pass_number to it.onset_tick }.eachCount()
        return if (counts.values.any { it > 1 }) Texture.POLY else Texture.MONO
    }

    /** 每个 onset 选最高音当旋律代理，再统计相邻旋律音的换弦次数。 */
    private fun melodyProxy(loaded: LoadedScore, rank1: Map<String, FingeringAssignment>): MelodyStats {
        val groups = loaded.soundingEvents
            .groupBy { it.pass_number to it.onset_tick }
            .values
            .sortedBy { group -> group.minOf { it.linear_index } }
        val strings = ArrayList<Int>()
        for (group in groups) {
            val melodyEvent = group
                .filter { it.pitch_midi != null }
                .sortedWith(
                    compareByDescending<LinearEvent> { it.pitch_midi!! }
                        .thenBy { it.linear_index },
                )
                .firstOrNull() ?: continue
            val assignment = rank1[melodyEvent.note_id] ?: continue
            strings += assignment.string_id
        }
        return MelodyStats(notes = strings.size, changes = countStringChanges(strings))
    }

    /**
     * 只看含按弦音（fret>0）的 onset 组；相邻组**物理把位**不同计一次。
     *
     * 契约 `position=0` 是「开放把位」（手在 1 品附近）、`position=1` 是「食指在 1 品」，
     * 两者物理上是同一个手位；不归一化就会把同一手位里 0↔1 的指尖选择误计为换把
     * （2026-12-16 实测：五首 66 次里 25 次是这种假换把）。归一化口径与
     * `HardConstraints` 的 `effectiveFromFret = max(1, position)` 一致。
     */
    private fun positionChanges(loaded: LoadedScore, rank1: Map<String, FingeringAssignment>): Int {
        val groups = loaded.soundingEvents
            .groupBy { it.pass_number to it.onset_tick }
            .values
            .sortedBy { group -> group.minOf { it.linear_index } }
        val positions = ArrayList<Int>()
        for (group in groups) {
            val assignments = group.mapNotNull { rank1[it.note_id] }
            if (assignments.none { it.fret > 0 }) continue
            val pressed = assignments.filter { it.fret > 0 }
            positions += physicalPosition(pressed.maxOf { it.position })
        }
        return countPositionChanges(positions)
    }

    private fun thresholdChecks(rows: List<RouteRow>): List<ThresholdCheck> {
        val notes = rows.sumOf { it.notes }
        val single = rows.filter { it.texture == Texture.MONO }
        val poly = rows.filter { it.texture == Texture.POLY }
        val singleNotes = single.sumOf { it.notes }
        val polyNotes = poly.sumOf { it.notes }
        val hard = rows.sumOf { it.h1to5Violations } + rows.sumOf { it.slurViolations }
        val melodyNotes = rows.sumOf { it.melodyNotes }
        val melodyChanges = rows.sumOf { it.melodyStringChanges }
        val measures = rows.sumOf { it.measures }
        val positionChanges = rows.sumOf { it.positionChanges }
        val top3 = ratio(rows.sumOf { it.noteTop3 }, notes)
        val melodyPerTen = if (melodyNotes == 0) 0.0 else melodyChanges.toDouble() / melodyNotes * 10.0
        val positionPerMeasure = if (measures == 0) 0.0 else positionChanges.toDouble() / measures
        val longMono = rows.filter { it.measures >= 32 && it.texture == Texture.MONO }

        return listOf(
            ThresholdCheck(
                "硬约束违反数",
                "当前复检 $hard 条（H1–H5 ${rows.sumOf { it.h1to5Violations }} / H10-H11 ${rows.sumOf { it.slurViolations }}）；" +
                    "门槛 0；H-06..H-09、H-12..H-32 未纳入，不能视为全量通过",
                if (hard == 0) CheckStatus.PASS else CheckStatus.FAIL,
            ),
            ThresholdCheck(
                "top-1 单声部",
                if (singleNotes == 0) {
                    "无样本；门槛 ≥75%"
                } else {
                    "${ratio(single.sumOf { it.exact }, singleNotes).percent()}（${singleNotes} 音）；门槛 ≥75%"
                },
                when {
                    singleNotes == 0 -> CheckStatus.UNKNOWN
                    ratio(single.sumOf { it.exact }, singleNotes) >= 0.75 -> CheckStatus.PASS
                    else -> CheckStatus.FAIL
                },
            ),
            ThresholdCheck(
                "top-1 复音",
                if (polyNotes == 0) {
                    "无样本；门槛 ≥55%"
                } else {
                    "${ratio(poly.sumOf { it.exact }, polyNotes).percent()}（${polyNotes} 音）；门槛 ≥55%"
                },
                when {
                    polyNotes == 0 -> CheckStatus.UNKNOWN
                    ratio(poly.sumOf { it.exact }, polyNotes) >= 0.55 -> CheckStatus.PASS
                    else -> CheckStatus.FAIL
                },
            ),
            ThresholdCheck(
                "前三候选覆盖率",
                "逐音 ${top3.percent()}；逐曲 ${rows.count { it.pieceTop3 }}/${rows.size}；门槛 ≥85%（按逐音）",
                if (notes > 0 && top3 >= 0.85) CheckStatus.PASS else CheckStatus.FAIL,
            ),
            ThresholdCheck(
                "旋律换弦率",
                if (melodyNotes == 0) {
                    "无样本；门槛 ≤3 次/10 音"
                } else {
                    "${String.format(Locale.US, "%.2f", melodyPerTen)} 次/10 音" +
                        "（代理：换弦 $melodyChanges / 每个 onset 最高音 $melodyNotes）；" +
                        "无人工标定的旋律声部，不能作为门槛结论；目标 ≤3"
                },
                CheckStatus.UNKNOWN,
            ),
            ThresholdCheck(
                "换把频次",
                "${String.format(Locale.US, "%.2f", positionPerMeasure)} 次/小节（换把 $positionChanges / 小节 $measures；物理把位：开放 0 与食指 1 品同属第一把位）；门槛 ≤0.6",
                if (measures > 0 && positionPerMeasure <= 0.6) CheckStatus.PASS else CheckStatus.FAIL,
            ),
            ThresholdCheck(
                "32 小节单声部求解耗时",
                if (longMono.isEmpty()) {
                    "无 32 小节以上单声部样本（当前最长 ${rows.maxOfOrNull { it.measures } ?: 0} 小节）；门槛 <200 ms"
                } else {
                    "${longMono.maxOf { it.solveMs }.ms()} ms（最长一首）；门槛 <200 ms"
                },
                if (longMono.isEmpty()) {
                    CheckStatus.UNKNOWN
                } else if (longMono.maxOf { it.solveMs } < 200.0) {
                    CheckStatus.PASS
                } else {
                    CheckStatus.FAIL
                },
            ),
        )
    }

    private fun perTen(changes: Int, notes: Int): String =
        if (notes == 0) "-" else String.format(Locale.US, "%.2f", changes.toDouble() / notes * 10.0)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
}

internal fun renderDiagnosticLine(d: FingeringDiagnostics): String {
    val roles = d.voiceRoles
    val cost = d.costTotals
    val costText = if (cost == null) {
        "无解"
    } else {
        "move ${cost.share(cost.move).percent()} stretch ${cost.share(cost.stretch).percent()} " +
            "hold ${cost.share(cost.hold).percent()} melody ${cost.share(cost.melody).percent()} " +
            "righthand ${cost.share(cost.righthand).percent()} barre ${cost.share(cost.barre).percent()} " +
            "position ${cost.share(cost.position).percent()}"
    }
    val beamText = if (d.beamWidened) {
        "束宽 ${d.beamWidthInitial}→${d.beamWidth}（加宽 ${d.beamWideningAttempts} 次）耗尽"
    } else {
        "束宽 ${d.beamWidth} 耗尽"
    }
    return "乐句 ${d.phraseCount}、事件步 ${d.steps}、音 ${d.notes}、" +
        "手型枚举 ${d.shapesEnumerated}（被单事件上限截断 ${d.shapesCappedEvents} 次）、" +
        "${beamText}乐句 ${d.beamTruncatedPhrases}（步 ${d.beamTruncatedSteps.size}）、" +
        "声部角色 旋律${roles.melody}/低音${roles.bass}/内声部${roles.inner}/未知${roles.unknown}、" +
        "旋律线 来源${d.melodySource?.label ?: "-"}${if (d.melodyUncertain) "（不确定）" else ""}" +
        "、放宽步 ${d.melodyRelaxedSteps.size}、4b 破坏分合计 ${d.melodyDeviationTotal}、" +
        "代价占比 $costText、求解 ${d.elapsedMs} ms"
}

private fun printDiagnostics(rows: List<RouteRow>, verbose: Boolean) {
    val scored = rows.filter { it.error == null && it.diagnostics != null }
    if (scored.isEmpty()) {
        println()
        println("诊断（F-06）：没有可用的引擎诊断")
        return
    }
    println()
    println("诊断（F-06；引擎侧可选诊断，未扩契约字段；标注仍待复核）")
    val totalPhrases = scored.sumOf { it.diagnostics!!.phraseCount }
    val totalPhraseTruncated = scored.sumOf { it.diagnostics!!.beamTruncatedPhrases }
    val totalStepsTruncated = scored.sumOf { it.diagnostics!!.beamTruncatedSteps.size }
    val totalMelody = scored.sumOf { it.diagnostics!!.voiceRoles.melody }
    val totalBass = scored.sumOf { it.diagnostics!!.voiceRoles.bass }
    val totalInner = scored.sumOf { it.diagnostics!!.voiceRoles.inner }
    val totalUnknown = scored.sumOf { it.diagnostics!!.voiceRoles.unknown }
    val uncertainPieces = scored.count { it.diagnostics!!.melodyUncertain }
    val totalMelodyRelaxed = scored.sumOf { it.diagnostics!!.melodyRelaxedSteps.size }
    val totalMelodyDeviation = scored.sumOf { it.diagnostics!!.melodyDeviationTotal }
    val totalCost = scored.mapNotNull { it.diagnostics!!.costTotals }
        .fold(CostTotals.ZERO) { acc, c ->
            CostTotals(
                move = acc.move + c.move,
                stretch = acc.stretch + c.stretch,
                hold = acc.hold + c.hold,
                melody = acc.melody + c.melody,
                righthand = acc.righthand + c.righthand,
                barre = acc.barre + c.barre,
                position = acc.position + c.position,
            )
        }
    println(
        "  合计：乐句 $totalPhrases、束宽耗尽乐句 $totalPhraseTruncated（步 $totalStepsTruncated）、" +
            "声部角色 旋律$totalMelody/低音$totalBass/内声部$totalInner/未知$totalUnknown、" +
            "旋律线 不确定${uncertainPieces}首、放宽步 $totalMelodyRelaxed、4b 破坏分合计 " +
            String.format(Locale.US, "%.3f", totalMelodyDeviation) + "、" +
            "代价占比 move ${totalCost.share(totalCost.move).percent()} stretch ${totalCost.share(totalCost.stretch).percent()} " +
            "hold ${totalCost.share(totalCost.hold).percent()} melody ${totalCost.share(totalCost.melody).percent()} " +
            "righthand ${totalCost.share(totalCost.righthand).percent()} barre ${totalCost.share(totalCost.barre).percent()} " +
            "position ${totalCost.share(totalCost.position).percent()}",
    )
    for (row in scored) {
        val d = row.diagnostics!!
        println("  ${row.name}: ${renderDiagnosticLine(d)}")
        if (verbose) {
            for (phrase in d.phrases) {
                println(
                    "    #${phrase.index} 事件 ${phrase.firstStep}..${phrase.lastStep} " +
                        "（${phrase.stepCount} 步、${phrase.noteCount} 音）小节 ${phrase.startMeasure}..${phrase.endMeasure} " +
                        "切分=${phrase.boundaryAfter.label} 趋势=${phrase.trendKind.label}" +
                        "（原始 ${String.format(Locale.US, "%.2f", phrase.trendStrength)}/" +
                        "有效 ${String.format(Locale.US, "%.2f", phrase.trendEffectiveStrength)}）" +
                        " 截断步=${phrase.truncatedSteps}",
                )
            }
        }
    }
}

/** 织体的机械分类：任一 onset 多音即「复音」，否则「单声部」。 */
internal enum class Texture(val label: String) {
    MONO("单声部"),
    POLY("复音"),
}

/** 相邻旋律代理音的换弦次数。 */
internal fun countStringChanges(strings: List<Int>): Int =
    strings.zipWithNext().count { (a, b) -> a != b }

/** 相邻含按弦音 onset 组的把位变化次数。 */
internal fun countPositionChanges(positions: List<Int>): Int =
    positions.zipWithNext().count { (a, b) -> a != b }

/**
 * 物理把位：契约 `position=0`（开放把位，手在 1 品附近）与 `position=1`（食指在 1 品）
 * 都是第一把位。与 `HardConstraints` 的 `effectiveFromFret = max(1, position)` 同口径。
 */
internal fun physicalPosition(position: Int): Int = maxOf(1, position)

internal class MelodyStats(val notes: Int, val changes: Int)

internal enum class CheckStatus(val mark: String) {
    PASS("✓"),
    FAIL("✗"),
    UNKNOWN("?"),
}

internal class ThresholdCheck(val label: String, val detail: String, val status: CheckStatus)

/** 前三未覆盖的一个音。 */
internal class NoteMiss(
    val noteId: String,
    val expectedString: Int,
    val expectedFret: Int,
    val expectedFinger: Int?,
    val candidates: List<MissCandidate?>,
    val kind: MissKind,
) {
    val expectedText: String
        get() = "${expectedString}弦${expectedFret}品" + (expectedFinger?.let { " 指$it" } ?: " 空弦")

    val candidatesText: String
        get() = candidates.withIndex().joinToString(" | ") { (index, view) ->
            val rank = index + 1
            if (view == null) {
                "候选$rank=无"
            } else {
                "候选$rank=${view.stringId}弦${view.fret}品" +
                    (view.leftFinger?.let { " 指$it" } ?: " 空弦") +
                    "（${view.label}）"
            }
        }
}

/** 一条候选在一个音上的实际给法。 */
internal class MissCandidate(
    val rank: Int,
    val label: String,
    val stringId: Int,
    val fret: Int,
    val leftFinger: Int?,
)

/** 未覆盖的原因：全是手指不同 / 弦品都不同 / 各候选类型不一致（含某条候选缺这个音）。 */
internal enum class MissKind {
    FINGER_ONLY,
    STRING_FRET_WRONG,
    MIXED,
}

/**
 * 未覆盖原因：所有存在的候选都「弦品对、只有手指不同」→ [MissKind.FINGER_ONLY]；
 * 没有任何候选落在期望的弦品上 → [MissKind.STRING_FRET_WRONG]；其余（含缺候选）→
 * [MissKind.MIXED]。只看每条候选对同一个音的给法，不跨候选投票。
 */
internal fun classifyMiss(
    expectedString: Int,
    expectedFret: Int,
    expectedFinger: Int?,
    candidates: List<MissCandidate?>,
): MissKind {
    if (candidates.any { it == null }) return MissKind.MIXED
    val present = candidates.filterNotNull()
    if (present.isEmpty()) return MissKind.MIXED
    val samePlace = present.all { it.stringId == expectedString && it.fret == expectedFret }
    if (!samePlace) {
        return if (present.none { it.stringId == expectedString && it.fret == expectedFret }) {
            MissKind.STRING_FRET_WRONG
        } else {
            MissKind.MIXED
        }
    }
    return if (present.all { it.leftFinger != expectedFinger }) MissKind.FINGER_ONLY else MissKind.MIXED
}

private class RouteRow(
    val name: String,
    val measures: Int,
    val notes: Int,
    val texture: Texture,
    val exact: Int,
    val stringFret: Int,
    val pieceTop3: Boolean,
    val noteTop3: Int,
    val h1to5Violations: Int,
    val slurViolations: Int,
    val melodyNotes: Int,
    val melodyStringChanges: Int,
    val positionChanges: Int,
    val candidates: Int,
    val status: String,
    val parseMs: Double,
    val expandMs: Double,
    val solveMs: Double,
    val misses: List<NoteMiss>,
    val error: String?,
    val diagnostics: FingeringDiagnostics? = null,
) {
    companion object {
        fun failed(name: String, message: String): RouteRow = RouteRow(
            name = name,
            measures = 0,
            notes = 0,
            texture = Texture.MONO,
            exact = 0,
            stringFret = 0,
            pieceTop3 = false,
            noteTop3 = 0,
            h1to5Violations = 0,
            slurViolations = 0,
            melodyNotes = 0,
            melodyStringChanges = 0,
            positionChanges = 0,
            candidates = 0,
            status = "",
            parseMs = 0.0,
            expandMs = 0.0,
            solveMs = 0.0,
            misses = emptyList(),
            error = message,
        )
    }
}
