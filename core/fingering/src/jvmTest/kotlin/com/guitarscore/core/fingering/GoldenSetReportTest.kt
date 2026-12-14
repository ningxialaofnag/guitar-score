package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 黄金集回归报告（T-0203）：五首真实曲目跑求解器，按 `core-test/golden/ANNOTATION.md`
 * §3.3 的口径统计，并打印**实测**数字。
 *
 * ## 这份测试是什么、不是什么
 *
 * - **是**：一条可重复的回归——硬约束违反必须 0（断言），以及一致率/前三覆盖的实测数字
 *   （打印，不做阈值断言，见下）。
 * - **不是**：不是权威验收。黄金集目前全部 `pending_expert_review`（单标注者、无演奏者
 *   双人复核），ANNOTATION.md 自己写明「不可以对外声称与专家首选一致率 ≥60%」。
 *   所以这里**不拿阈值卡构建**：一致率不达标不是代码红，是必须如实汇报的分析题。
 *
 * ## 判据（写死，和标注协议一致）
 *
 * - 硬约束：H1–H14 里左手/右手/结构能独立重算的部分，违反数必须 **0**；
 * - 首选一致率：逐音比较 rank 1 的 `(string_id, fret, left_finger)` 与黄金集 rank 1；
 * - 前三覆盖：top-3 里**存在**一条与黄金集任一可接受候选逐音完全相同的候选
 *   （按「曲」和「音」两个口径都报）。
 *
 * ## 为什么单音手指要和黄金集对得上很难（提前说明，免得把结论看偏）
 *
 * 黄金集是「分解和弦/琶音」织体：同一时刻只有一个音，但标注者的手指是**按和弦握把**
 * 选的（5 弦 3 品用 ⓷、4 弦 2 品用 ⓶…）。T-0202 的代价对单音符的四种手指分配是
 * **同一个值**，所以手指只能由 tie-break 决定；这不是搜索缺陷，是输入里没有「和弦
 * 握把」这层语义。本实现用 T-0104 的单音自然手指初判做 tie-break，并在报告里把
 * 「弦品一致」与「手指一致」拆开统计，便于判断差异来自哪一层。
 */
class GoldenSetReportTest {

    @Test
    fun goldenSetReport() {
        val solver = BeamFingeringSolver()
        val rows = ArrayList<PieceRow>()
        var totalNotes = 0
        var totalExact = 0
        var totalStringFret = 0
        var totalPosition = 0
        var totalViolations = 0
        var rightHandViolations = 0
        var piecesCoveredTop3 = 0

        for (slug in GoldenFixtures.SLUGS) {
            val piece = GoldenFixtures.load(slug)
            val annotation = GoldenFixtures.annotation(slug)
            val raw = solver.solve(
                problem = piece.problem,
                settings = BeamSearchSettings(beamWidth = 64, maxCandidates = 3),
            )
            // T-0204：右手不在引擎里，回归前先用生产算法补上右手，再交给独立校验器。
            // 不补的话硬约束重算会报「非连音目标 right_finger 不能为 null」——那是
            // 层没对齐，不是缺陷。
            val result = raw.copy(
                candidates = raw.candidates.map { GoldenRightHandFixture.withRightHand(piece, it) },
            )
            assertTrue(result.unsolvable.isEmpty(), "$slug: 出现 unsolvable ${result.unsolvable}")
            assertTrue(result.candidates.isNotEmpty(), "$slug: 没有候选")

            // T-0204：右手后置 pass 的一致性自检（H12 / 空弦与按弦冲突 / 漏音）。
            // 用真实时值（MusicXML 的 heldEndTicks）跑，所以这条同时验证了
            // 「右手不与左手冲突」在真实谱面上成立。
            val rightHandSolution = GoldenRightHandFixture.solutionOf(piece, raw.candidates.first())
            rightHandViolations += rightHandSolution.violations.size

            val violations = HardConstraintRecheck(piece).violations(result)
            totalViolations += violations.size
            assertTrue(
                violations.isEmpty(),
                "$slug: 求解结果硬约束违反 ${violations.size} 条：${violations.take(5)}",
            )

            val golden = annotation.recommended.associateBy { it.noteId }
            val rank1 = result.candidates.first().notes.associateBy { it.noteId }
            var notes = 0
            var exact = 0
            var stringFret = 0
            var position = 0
            var stringOnly = 0
            var fingerMismatchWhenSamePosition = 0
            var goldenOpen = 0
            var goldenOpenMatched = 0
            var goldenStopped = 0
            var goldenStoppedMatched = 0
            var solverOpen = 0
            // 把位一致率按黄金集 H7 的「推荐值算法」归一化后再比一次：契约/T-0105 的
            // position 是「食指所在品」，黄金集把「所有按弦 ≤4 品」记为 0（开放把位），
            // 两者对同一个指法会差 1–2 品，直接比会低估一致率。
            val normalizedPosition = HashMap<String, Int>()
            val ourByOnset = result.candidates.first().notes.groupBy { note ->
                piece.eventsById.getValue(note.noteId).absOnsetTicks
            }
            for ((_, group) in ourByOnset) {
                val goldenStyle = goldenStylePosition(group)
                for (note in group) normalizedPosition[note.noteId] = goldenStyle
            }
            var normalizedPositionMatches = 0
            val mismatches = ArrayList<String>()
            for (event in piece.soundingEvents) {
                val expected = golden[event.noteId] ?: continue
                val actual = rank1[event.noteId] ?: continue
                notes++
                val sameStringFret =
                    actual.stringNumber == expected.stringId && actual.fret == expected.fret
                val sameFinger = actual.leftFinger?.number == expected.leftFinger
                val samePosition = actual.position == expected.position
                if (sameStringFret) {
                    stringFret++
                    if (sameFinger) exact++
                }
                if (actual.stringNumber == expected.stringId) stringOnly++
                if (expected.fret == 0) {
                    goldenOpen++
                    if (sameStringFret) goldenOpenMatched++
                } else {
                    goldenStopped++
                    if (sameStringFret) goldenStoppedMatched++
                }
                if (actual.fret == 0) solverOpen++
                if (samePosition) {
                    position++
                    if (!sameFinger) fingerMismatchWhenSamePosition++
                }
                if (normalizedPosition[event.noteId] == expected.position) {
                    normalizedPositionMatches++
                }
                if (!(sameStringFret && sameFinger) && mismatches.size < 12) {
                    mismatches += "${event.noteId}(lin${event.linearIndex}) 谱面${event.pitch} " +
                        "黄金=s${expected.stringId}f${expected.fret}/${expected.leftFinger ?: "-"}" +
                        "/pos${expected.position} 本实现=s${actual.stringNumber}f${actual.fret}" +
                        "/${actual.leftFinger?.number ?: "-"}/pos${actual.position}"
                }
            }

            // 前三覆盖：逐曲（是否存在一条逐音完全相同的候选）+ 逐音。
            val acceptable = annotation.candidates
            val pieceCovered = acceptable.any { expectedCandidate ->
                val expectedById = expectedCandidate.associateBy { it.noteId }
                result.candidates.any { candidate ->
                    val actualById = candidate.notes.associateBy { it.noteId }
                    piece.soundingEvents.all { event ->
                        val e = expectedById[event.noteId] ?: return@all true
                        val a = actualById[event.noteId] ?: return@all false
                        a.stringNumber == e.stringId && a.fret == e.fret &&
                            a.leftFinger?.number == e.leftFinger
                    }
                }
            }
            if (pieceCovered) piecesCoveredTop3++

            var notesCoveredBySomeCandidate = 0
            for (event in piece.soundingEvents) {
                val expected = golden[event.noteId] ?: continue
                val covered = result.candidates.any { candidate ->
                    val actual = candidate.notes.firstOrNull { it.noteId == event.noteId }
                        ?: return@any false
                    actual.stringNumber == expected.stringId && actual.fret == expected.fret &&
                        actual.leftFinger?.number == expected.leftFinger
                }
                if (covered) notesCoveredBySomeCandidate++
            }

            val goldenCostComparison = compareWithGoldenCost(piece, annotation, result)

            totalNotes += notes
            totalExact += exact
            totalStringFret += stringFret
            totalPosition += position

            rows += PieceRow(
                slug = slug,
                notes = notes,
                exact = exact,
                stringFret = stringFret,
                position = position,
                candidates = result.candidates.size,
                pieceTop3 = pieceCovered,
                noteTop3 = notesCoveredBySomeCandidate,
                elapsedMs = result.elapsedMs,
                mismatches = mismatches,
                normalizedPosition = normalizedPositionMatches,
                goldenCost = goldenCostComparison.goldenCost,
                ourCost = result.candidates.first().totalCost,
                representable = goldenCostComparison.representable,
                enumerable = goldenCostComparison.enumerable,
                goldenMoveCount = annotation.candidates.first().let { candidate ->
                    // 用黄金集 assignment 的 position 重算 move_count（§1.1 口径）。
                    var lastStopped: Int? = null
                    var moves = 0
                    for (note in candidate.sortedBy { it.linearIndex }) {
                        if (note.fret == 0) continue
                        if (lastStopped != null && lastStopped != note.position) moves++
                        lastStopped = note.position
                    }
                    moves
                },
                goldenOpen = goldenOpen,
                goldenOpenMatched = goldenOpenMatched,
                goldenStopped = goldenStopped,
                goldenStoppedMatched = goldenStoppedMatched,
                solverOpen = solverOpen,
                candidatesDetail = result.candidates.joinToString("; ") {
                    "rank${it.rank} ${it.label} cost=${format(it.totalCost)} " +
                        "move=${it.moveCount} span=${it.maxSpan} barre=${it.barreCount}"
                },
            )
        }

        println()
        println("=== 黄金集回归报告（T-0203 · 束搜索 64 · 本机实测）===")
        println(
            "注意：黄金集 status = " + GoldenFixtures.annotation(GoldenFixtures.SLUGS.first()).status +
                "（五首同状态），无演奏者双人复核，数字不等于「与专家一致率」。",
        )
        println(
            "曲目 | 音数 | 弦品一致 | 首选完全一致 | 把位一致 | 前三覆盖(曲) | 前三覆盖(音) | 候选 | 耗时",
        )
        for (row in rows) {
            println(
                "${row.slug} | ${row.notes} | ${row.stringFret} | ${row.exact} | ${row.position} | " +
                    "${if (row.pieceTop3) "✓" else "✗"} | ${row.noteTop3}/${row.notes} | " +
                    "${row.candidates} | ${row.elapsedMs} ms",
            )
        }
        println(
            "合计 | $totalNotes | $totalStringFret | $totalExact | $totalPosition | " +
                "${piecesCoveredTop3}/${rows.size} 曲 | — | — | —",
        )
        val totalNormalizedPosition = rows.sumOf { it.normalizedPosition }
        println(
            "首选一致率（弦品+手指）= ${percent(totalExact, totalNotes)}；" +
                "弦品一致率 = ${percent(totalStringFret, totalNotes)}；" +
                "把位一致率（原始）= ${percent(totalPosition, totalNotes)}；" +
                "把位一致率（按黄金集 H7 归一化）= ${percent(totalNormalizedPosition, totalNotes)}",
        )
        if (totalStringFret > 0) {
            val fingerMismatch = totalStringFret - totalExact
            println(
                "弦品对上了但手指不同 = $fingerMismatch/$totalStringFret = " +
                    "${fingerMismatch * 100 / totalStringFret}%",
            )
        }
        println("硬约束违反总数 = $totalViolations（断言必须 0）")
        println("右手一致性违规总数 = $rightHandViolations（H12 / 空弦冲突 / 漏音；断言必须 0）")
        assertEquals(
            0,
            rightHandViolations,
            "右手后置 pass 在黄金集上不应产生一致性违规（T-0204）",
        )
        println()
        println("=== 差异归因：搜索对不对 vs 代价函数怎么排 ===")
        println("口径：把黄金集的推荐指法放进**同一个 T-0202 代价模型**算总代价，与本实现 rank1 比。")
        println("曲目 | 黄金推荐代价(本模型) | 本实现 rank1 代价 | 黄金手型全部合法 | 黄金手型全部可枚举")
        for (row in rows) {
            println(
                "${row.slug} | ${row.goldenCost?.let { "%.4f".format(it) } ?: "—"} | " +
                    "${"%.4f".format(row.ourCost)} | ${if (row.representable) "✓" else "✗"} | " +
                    "${if (row.enumerable) "✓" else "✗"}",
            )
        }
        println(
            "若本实现的代价更低，说明搜索确实在最小化给定代价（没有漏解），" +
                "一致率差异来自「代价函数排序」而不是「搜索没找到」。",
        )
        println()
        println("=== 差异归因用的分解数字 ===")
        println("曲目 | 黄金空弦命中 | 黄金按弦命中 | 黄金空弦音数 | 本实现空弦音数 | 黄金 move | 本实现 rank1 move")
        for (row in rows) {
            println(
                "${row.slug} | ${row.goldenOpenMatched}/${row.goldenOpen} | " +
                    "${row.goldenStoppedMatched}/${row.goldenStopped} | ${row.goldenOpen} | " +
                    "${row.solverOpen} | ${row.goldenMoveCount} | " +
                    rows.indexOf(row).let { index ->
                        // rank1 的 move 从候选明细里读
                        Regex("rank1 \\S+ cost=\\S+ move=(\\d+)")
                            .find(rows[index].candidatesDetail)?.groupValues?.get(1) ?: "?"
                    },
            )
        }
        var perNoteCovered = 0
        for (row in rows) perNoteCovered += row.noteTop3
        println(
            "前三候选逐音覆盖合计 = $perNoteCovered/$totalNotes = " +
                "${perNoteCovered * 100 / totalNotes}%",
        )
        for (row in rows) {
            println()
            println("-- ${row.slug}：候选 —— ${row.candidatesDetail}")
            if (row.mismatches.isNotEmpty()) {
                println("   rank1 与黄金集推荐不一致的前几个音：")
                row.mismatches.forEach { println("   · $it") }
            }
        }
        println()

        assertEquals(0, totalViolations, "硬约束违反必须为 0（契约与黄金集的底线）")
    }

    /**
     * F-09 的束宽 64 在黄金集五首上是否够用：与束宽 256 的 rank-1 代价逐曲比较。
     *
     * 如果 64 的代价更高，说明真实谱面确实需要更宽的束——那就必须报出来，而不是把 64
     * 当「够用」写进文档。
     */
    @Test
    fun beamWidth64MatchesWiderBeamOnGoldenSet() {
        val solver = BeamFingeringSolver()
        for (slug in GoldenFixtures.SLUGS) {
            val piece = GoldenFixtures.load(slug)
            val narrow = solver.solve(
                piece.problem,
                BeamSearchSettings(beamWidth = 64, maxCandidates = 1),
            ).candidates.single().totalCost
            val wide = solver.solve(
                piece.problem,
                BeamSearchSettings(beamWidth = 256, maxCandidates = 1),
            ).candidates.single().totalCost
            assertEquals(
                wide,
                narrow,
                1e-9,
                "$slug: 束宽 64（$narrow）与 256（$wide）的 rank-1 代价不同，说明 64 不够宽",
            )
        }
    }

    private data class PieceRow(
        val slug: String,
        val notes: Int,
        val exact: Int,
        val stringFret: Int,
        val position: Int,
        val candidates: Int,
        val pieceTop3: Boolean,
        val noteTop3: Int,
        val elapsedMs: Long,
        val mismatches: List<String>,
        val normalizedPosition: Int,
        val goldenCost: Double?,
        val ourCost: Double,
        val representable: Boolean,
        val enumerable: Boolean,
        val goldenMoveCount: Int,
        val goldenOpen: Int,
        val goldenOpenMatched: Int,
        val goldenStopped: Int,
        val goldenStoppedMatched: Int,
        val solverOpen: Int,
        val candidatesDetail: String,
    )

    private fun percent(part: Int, whole: Int): String {
        if (whole == 0) return "—"
        val value = part * 1000 / whole
        return "${value / 10}.${value % 10}%（$part/$whole）"
    }

    private fun format(value: Double): String {
        val scaled = kotlin.math.round(value * 1000.0).toLong()
        return "${scaled / 1000}.${(scaled % 1000).toString().padStart(3, '0')}"
    }
}

/**
 * 黄金集 H7 的「推荐值算法」：把一组 assignment 归一成它的 position。
 *
 * 契约/T-0105 的 `position` 是「食指所在品」；黄金集 ANNOTATION.md §3.1 H7 的推荐值是
 * 「有横按 → 横按品；否则所有按弦 ≤4 品 → 0（开放把位）；否则用到 1 指 → 该品；
 * 否则 max(1, min(fret) − (min(finger) − 1))」。两者对同一个指法会差 1–2 品，
 * 所以报告里同时给「原始把位一致率」和「按 H7 归一化后的把位一致率」。
 */
private fun goldenStylePosition(group: List<FingeredNote>): Int {
    val fretted = group.filter { it.fret > 0 }
    if (fretted.isEmpty()) return 0
    group.firstOrNull { it.barreGroupId != null }?.let { return it.fret }
    if (fretted.all { it.fret <= 4 }) return 0
    fretted.firstOrNull { it.leftFinger == LeftFinger.INDEX }?.let { return it.fret }
    val minFret = fretted.minOf { it.fret }
    val minFinger = fretted.filter { it.fret == minFret }
        .map { it.leftFinger?.number ?: 1 }
        .minOrNull() ?: 1
    return maxOf(1, minFret - (minFinger - 1))
}

/**
 * 把黄金集的推荐指法放进**同一个 T-0202 代价模型**算总代价，用来区分
 * 「搜索没找到更优解」和「代价函数把别的解法排在前面」。
 *
 * @return [GoldenCostComparison]
 */
private class GoldenCostComparison(
    val goldenCost: Double?,
    val representable: Boolean,
    val enumerable: Boolean,
)

private fun compareWithGoldenCost(
    piece: GoldenPiece,
    annotation: GoldenAnnotation,
    result: FingeringSearchResult,
): GoldenCostComparison {
    val problem = piece.problem
    val byNote = annotation.recommended.associateBy { it.noteId }
    val enumerator = FretCandidateEnumerator()
    val shapeEnumerator = HandShapeEnumerator()
    val shapes = ArrayList<HandShape>(problem.stepCount)
    var representable = true
    var enumerable = true
    for (chord in problem.chords) {
        val placements = ArrayList<FingerPlacement>(chord.notes.size)
        for ((index, note) in chord.notes.withIndex()) {
            val assignment = byNote[note.noteId] ?: return GoldenCostComparison(null, false, false)
            val candidate = enumerator.candidateAt(assignment.stringId, assignment.fret)
                ?: return GoldenCostComparison(null, false, false)
            placements += FingerPlacement(
                noteIndex = index,
                candidate = candidate,
                finger = assignment.leftFinger?.let { LeftFinger.ofNumber(it) },
            )
        }
        val shape = try {
            HandShape(placements)
        } catch (_: IllegalArgumentException) {
            representable = false
            return GoldenCostComparison(null, representable, enumerable)
        }
        val enumerated = shapeEnumerator.enumerate(chord.notes.map { enumerator.enumerate(it.midi) })
        if (enumerated.none { it.signature == shape.signature }) enumerable = false
        shapes += shape
    }
    val model = SoftCostModel()
    val hardConstraints = HardConstraintFilter()
    var cost = model.evaluateShape(shapes[0]).total
    for (index in 1 until shapes.size) {
        val from = HandShapeStep(
            shapes[index - 1],
            problem.chords[index - 1].onsetMs,
            problem.chords[index - 1].durationMs,
        )
        val to = HandShapeStep(
            shapes[index],
            problem.chords[index].onsetMs,
            problem.chords[index].durationMs,
        )
        val check = hardConstraints.checkTransition(from, to)
        cost += model.evaluateTransition(from, to, check.shift).total
    }
    val mine = result.candidates.firstOrNull()?.totalCost
    return GoldenCostComparison(
        goldenCost = cost,
        representable = representable,
        enumerable = enumerable,
    ).also {
        if (mine != null) {
            // 只为在测试输出里留下可核对的数字。
            println("  [cost] ${piece.slug}: golden=${"%.4f".format(cost)} ours=${"%.4f".format(mine)}")
        }
    }
}
