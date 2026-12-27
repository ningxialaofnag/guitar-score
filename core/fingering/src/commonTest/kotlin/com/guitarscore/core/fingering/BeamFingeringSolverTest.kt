package com.guitarscore.core.fingering

import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.SlurKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 束搜索（T-0203）的算法级测试——不经过契约 DTO，直接看引擎行为。
 *
 * 重点证明四件事：
 * 1. **全局最优**：同签名去重 + 每状态保留最低代价前缀 = Viterbi，束宽 64 在这类输入上
 *    等价于穷举。测试用**暴力枚举**（所有手型组合 × 硬约束过滤）算真正的最小代价，
 *    与引擎 rank 1 的代价对比。
 * 2. **硬约束剪枝**：物理来不及的换把 / 同弦冲突必须被剪掉，剪到没解时报告 unsolvable。
 * 3. **手型去重**：同一签名只留最低代价（由最优性测试间接证明）。
 * 4. **延音与连音**：延音必须保持；连音两端必须同弦，击勾弦还必须同把位。
 */
class BeamFingeringSolverTest {

    private val engine = BeamFingeringSolver()
    private val settings = BeamSearchSettings(beamWidth = 64, maxCandidates = 3, timeBudgetMs = 5_000)

    @Test
    fun rankOneIsGloballyOptimalComparedWithBruteForce() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48), // C3
                chord(900.0, 55), // G3
                chord(1800.0, 60), // C4
                chord(2700.0, 64), // E4
            ),
        )
        val result = engine.solve(problem, settings.copy(maxCandidates = 1))
        assertTrue(result.candidates.isNotEmpty())
        val engineCost = result.candidates.first().totalCost
        val bruteForce = bruteForceOptimalCost(problem)
        assertEquals(
            bruteForce,
            engineCost,
            1e-9,
            "束宽 64 + 同签名去重应当得到全局最优；引擎 $engineCost vs 穷举 $bruteForce",
        )
    }

    @Test
    fun rankOneIsOptimalForTwoNoteChords() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48, 55),
                chord(900.0, 52, 59),
                chord(1800.0, 55, 64),
            ),
        )
        val result = engine.solve(problem, settings.copy(maxCandidates = 1))
        assertTrue(result.candidates.isNotEmpty())
        val bruteForce = bruteForceOptimalCost(problem)
        assertEquals(bruteForce, result.candidates.first().totalCost, 1e-9)
    }

    @Test
    fun openStringPhraseContextIsWiredIntoTheSolverAndCanBeDisabled() {
        // 把连续空弦罚得足够重，验证路线 §6.4 的乐句语境确实进了搜索，而不是只存在于
        // SoftCostModel 的单元测试里；关闭开关后回到旧行为（两个 E4 都走空弦）。
        val defaults = SoftCostRules.builtInDefault()
        val strongRules = defaults.copy(
            openString = defaults.openString.copy(
                consecutiveOpenPenalty = 5.0,
                sameStringHighNeighborBonus = 0.0,
                adjacentStringPenalty = 0.0,
            ),
        )
        val problem = FingeringProblem(
            chords = listOf(chord(0.0, 64), chord(700.0, 64)),
        )
        val enabled = BeamFingeringSolver(costModel = SoftCostModel(rules = strongRules))
            .solve(problem, settings)
        val disabled = BeamFingeringSolver(
            costModel = SoftCostModel(rules = strongRules),
            useOpenStringContext = false,
        ).solve(problem, settings)

        assertEquals(
            listOf(2 to 5, 2 to 5),
            enabled.candidates.first().notes.map { it.stringNumber to it.fret },
            "连续空弦被加价后，整条最优路径改走按弦（两个事件都不再吃满连续空弦代价）",
        )
        assertEquals(
            listOf(1 to 0, 1 to 0),
            disabled.candidates.first().notes.map { it.stringNumber to it.fret },
            "关闭空弦乐句语境后应回到未加价的空弦",
        )
    }

    @Test
    fun impossibleShiftIsPrunedAndReportedUnsolvable() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48), // 只能在 5 弦 3 / 6 弦 8 / 4 弦 10 等低把位
                chord(10.0, 76), // 76 = 1 弦 12 品（高把位）；10 ms 内换 9 品来不及
            ),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isEmpty(), "物理来不及的换把必须被剪掉，不能出候选")
        assertEquals(1, result.unsolvable.size)
        assertEquals(BeamFingeringSolver.NO_FEASIBLE_TRANSITION, result.unsolvable.first().reason)
    }

    @Test
    fun tieIsHeldAcrossEventsAndBlocksTheString() {
        // A = C3（可以落在 5 弦 3 品），延音到 900 ms；B = G3（可以落在 5 弦 10 品）。
        // 正确的解必须让 B 避开 5 弦（否则把延音按掉），或者同品保持。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(500.0, 55),
            ),
            ties = listOf(FingeringTie(fromChordIndex = 0, fromNoteIndex = 0, endMs = 900.0)),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.notes[0]
            val b = candidate.notes[1]
            if (a.stringNumber == 5) {
                assertTrue(
                    b.stringNumber != 5,
                    "5 弦延音期间不能再在 5 弦上按别的品（延音会断）",
                )
            }
        }
    }

    @Test
    fun tieIsHeldAcrossIntermediateEvents() {
        // 5 弦 3 品的 C3 延音到 1800 ms；中间两个事件都不能在 5 弦上换品。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(600.0, 60),
                chord(1200.0, 52),
            ),
            ties = listOf(FingeringTie(fromChordIndex = 0, fromNoteIndex = 0, endMs = 1800.0)),
            forcedPlacements = mapOf("n-0-0" to ForcedPlacement(5, 3, LeftFinger.RING)),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.notes[0]
            assertEquals(5 to 3, a.stringNumber to a.fret)
            assertTrue(a.isHold, "延音起点必须 is_hold")
            assertTrue(
                candidate.notes.drop(1).none { it.stringNumber == 5 },
                "延音期间不能再在 5 弦上按任何品：${candidate.notes.map { it.stringNumber }}",
            )
        }
    }

    @Test
    fun openStringTieCannotBeDampedByAHeldBarre() {
        // 5 弦空弦 A2 延音；下一事件被锁成「6 弦 3 品 + 4 弦 3 品，都用 ⓵」。
        // 两指同品必然形成 4..6 的横按，会按掉 5 弦空弦 → 延音断 → 必须判无解。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 45),
                chord(600.0, 43, 53),
            ),
            ties = listOf(FingeringTie(fromChordIndex = 0, fromNoteIndex = 0, endMs = 1800.0)),
            forcedPlacements = mapOf(
                "n-0-0" to ForcedPlacement(5, 0, null),
                "n-600-0" to ForcedPlacement(6, 3, LeftFinger.INDEX),
                "n-600-1" to ForcedPlacement(4, 3, LeftFinger.INDEX),
            ),
        )
        val result = engine.solve(problem, settings)
        assertTrue(
            result.candidates.isEmpty(),
            "横按会按掉被延音的空弦，不能出候选；实际：" +
                result.candidates.firstOrNull()?.notes?.joinToString(),
        )
        assertTrue(result.unsolvable.isNotEmpty())
    }

    @Test
    fun slurSpansIntermediateEvents() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(600.0, 60),
                chord(1200.0, 55),
            ),
            slurs = listOf(FingeringSlur(0, 0, 2, 0, SlurKind.LEGATO)),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            assertEquals(
                candidate.notes[0].stringNumber,
                candidate.notes[2].stringNumber,
                "跨事件的圆滑线两端必须同弦",
            )
            // 右手手指不归引擎管（T-0204：右手是左手的后置 pass），引擎恒为 null。
            // 「连音目标为 null、中间音非 null」这条 F-03 断言移到
            // core/righthand 的 RightHandPassTest / GoldenRightHandTest 里验。
        }
    }

    @Test
    fun slurRequiresSameString() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(900.0, 55),
            ),
            slurs = listOf(
                FingeringSlur(0, 0, 1, 0, SlurKind.LEGATO),
            ),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.notes[0]
            val b = candidate.notes[1]
            assertEquals(a.stringNumber, b.stringNumber, "圆滑线两端必须同弦")
            assertTrue(b.rightFinger == null, "连音目标右手必须为 null")
        }
    }

    @Test
    fun hammerOnRequiresSamePosition() {
        // 48（5 弦 3 品，把位 0..3）→ 52（5 弦 7 品，把位 4..7）：没有任何同把位组合同弦，
        // 物理上做不出击弦，应判无解而不是悄悄换把。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(900.0, 52),
            ),
            slurs = listOf(
                FingeringSlur(0, 0, 1, 0, SlurKind.HAMMER_ON),
            ),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isEmpty(), "同弦不同把位做不出击弦")
        assertTrue(result.unsolvable.isNotEmpty())
    }

    @Test
    fun slideMarksBothEndpoints() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 60), // C4
                chord(900.0, 62), // D4
            ),
            slurs = listOf(
                FingeringSlur(0, 0, 1, 0, SlurKind.SLIDE),
            ),
        )
        val result = engine.solve(problem, settings)
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.notes[0]
            val b = candidate.notes[1]
            assertTrue(a.isSlide && b.isSlide, "滑音两端都必须 is_slide=true")
            assertEquals(a.stringNumber, b.stringNumber)
            assertTrue(b.rightFinger == null)
        }
    }

    @Test
    fun candidatesAreDistinctAndBounded() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(900.0, 55),
                chord(1800.0, 60),
                chord(2700.0, 64),
                chord(3600.0, 60, 64),
            ),
        )
        val result = engine.solve(problem, settings)
        // T-0202 返工后三个目标可能收敛到同一条逐音指法（同签名去重后只剩 1 条）。
        // 契约只要求 candidate_count 在 1..3、候选互不相同；旧断言写死 3 条，是旧代价
        // 下「三个目标必然分叉」的巧合，不是契约。
        assertTrue(result.candidates.size in 1..3, "候选数必须在 1..3：${result.candidates.size}")
        assertEquals(
            result.candidates.indices.map { it + 1 },
            result.candidates.map { it.rank },
            "rank 必须从 1 连续递增",
        )
        assertEquals(
            result.candidates.size,
            result.candidates.map { it.assignmentSignature() }.distinct().size,
            "候选之间必须逐音不同",
        )
        // rank 1 = 最省力：总代价不高于其它候选。
        for (other in result.candidates.drop(1)) {
            assertTrue(
                result.candidates[0].totalCost <= other.totalCost + 1e-9,
                "rank 1 必须是最低代价：${result.candidates[0].totalCost} vs ${other.totalCost}",
            )
        }
    }

    @Test
    fun classicPositionsPrefersIndexAnchoredShape() {
        // 先按 1 弦 3 品（把位 3），再弹 B4：least_effort 为少换把用 4 指留在把位 4 够到
        // 7 品；classic_positions 应让食指落在 7 品（把位 7、anchor 偏差 0）。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 67), // G4：1 弦 3 品
                chord(900.0, 71), // B4：1 弦 7 品 / 2 弦 12 品 / 3 弦 16 品
            ),
        )
        val result = engine.solve(problem, settings)
        val least = result.candidates.first { it.label == CandidateLabel.LEAST_EFFORT }
        val classic = result.candidates.firstOrNull { it.label == CandidateLabel.CLASSIC_POSITIONS }
        assertTrue(classic != null, "应输出 classic_positions 候选：${result.candidates.map { it.label }}")
        val leastHigh = least.notes.last()
        val classicHigh = classic.notes.last()
        assertEquals(7, classicHigh.fret, "classic 候选应把 B4 放在 1 弦 7 品")
        assertEquals(LeftFinger.INDEX, classicHigh.leftFinger, "classic 候选的 7 品应由食指按")
        assertEquals(7, classicHigh.position, "食指在 7 品即把位 7")
        assertTrue(
            leastHigh.leftFinger != classicHigh.leftFinger || leastHigh.position != classicHigh.position,
            "least_effort 不应与 classic 完全相同（否则这个用例没区分度）：$leastHigh vs $classicHigh",
        )
    }

    @Test
    fun classicPositionsPrefersBarreOverExtraFinger() {
        // Bm 发声集合（B2/F#3/D4/F#4）：横按 ⓵ 在 2 品盖 5/1 弦，⓶ 按 2 弦 3 品、⓷ 按 4 弦 4 品；
        // 与「每弦一指（⓵⓶⓷⓸）」相比 anchor 同为 0、把位同为 2，但手指数 3 < 4。
        val problem = FingeringProblem(
            chords = listOf(chord(0.0, 47, 54, 62, 66)),
        )
        val result = engine.solve(problem, settings)
        val classic = result.candidates.firstOrNull { it.label == CandidateLabel.CLASSIC_POSITIONS }
        assertTrue(classic != null, "应输出 classic_positions 候选：${result.candidates.map { it.label }}")
        val byMidi = classic.notes.associateBy { it.noteId }
        val notes = classic.notes
        val fSharp3 = notes.first { it.stringNumber == 4 && it.fret == 4 }
        val d4 = notes.first { it.stringNumber == 2 && it.fret == 3 }
        val b2 = notes.first { it.stringNumber == 5 && it.fret == 2 }
        val fSharp4 = notes.first { it.stringNumber == 1 && it.fret == 2 }
        assertEquals(LeftFinger.RING, fSharp3.leftFinger, "4 弦 4 品应由 ⓷ 按")
        assertEquals(LeftFinger.MIDDLE, d4.leftFinger, "2 弦 3 品应由 ⓶ 按")
        assertEquals(LeftFinger.INDEX, b2.leftFinger, "5 弦 2 品应由 ⓵ 按")
        assertEquals(LeftFinger.INDEX, fSharp4.leftFinger, "1 弦 2 品应由 ⓵ 按")
        assertEquals(3, classic.notes.mapNotNull { it.leftFinger }.distinct().size, "横按解只用 3 根手指")
        assertTrue(byMidi.isNotEmpty())
    }

    @Test
    fun alternativeDistinctCandidatesFillUpToMaxCandidates() {
        // 三个目标收敛到同一逐音指法时，过去只返回 1–2 条；现在沿各自束找次优的不同路径，
        // 只要束里还有不同的完整解就把候选补到 max_candidates。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(900.0, 55),
                chord(1800.0, 60),
                chord(2700.0, 64),
                chord(3600.0, 60, 64),
            ),
        )
        val result = engine.solve(problem, settings)
        assertEquals(3, result.candidates.size, "应能补满 3 条不同候选：${result.candidates.map { it.label }}")
        assertEquals(
            result.candidates.size,
            result.candidates.map { it.assignmentSignature() }.distinct().size,
            "候选之间必须逐音不同",
        )
        assertEquals(
            listOf(CandidateLabel.LEAST_EFFORT, CandidateLabel.FEWEST_MOVES, CandidateLabel.CLASSIC_POSITIONS),
            result.candidates.map { it.label },
            "每条候选仍对应一个目标标签",
        )
        assertTrue(
            result.candidates[0].totalCost <= result.candidates.drop(1).minOf { it.totalCost } + 1e-9,
            "rank 1 仍必须是最低代价",
        )
        assertTrue(
            result.candidates.zipWithNext().all { (a, b) -> a.totalCost <= b.totalCost + 1e-9 },
            "候选必须按总代价升序：${result.candidates.map { it.totalCost }}",
        )
    }

    @Test
    fun fewerThanThreeDistinctCandidatesAreReportedWithoutPadding() {
        // E2 只能落在 6 弦空弦：束里只有一个完整解，F-05 允许少给，但必须如实报 1 条。
        val result = engine.solve(FingeringProblem(chords = listOf(chord(0.0, 40))), settings)
        assertEquals(1, result.candidates.size, "只有一个可行解时不得用重复候选补到 3")
        assertEquals(1, result.candidateCount)
        assertEquals(1, result.candidates.single().rank)
        assertEquals(CandidateLabel.LEAST_EFFORT, result.candidates.single().label)
        assertEquals(
            result.candidates.size,
            result.candidates.map { it.assignmentSignature() }.distinct().size,
        )
    }

    @Test
    fun gripHoldsAChordShapeAcrossArpeggioEvents() {
        // A 小调分解和弦（A2 / E3 / A3 / C4）：真实演奏按 Am 手型整体按住，
        // 4 弦 2 品 ⓶、3 弦 2 品 ⓷、2 弦 1 品 ⓵；不是逐音换手指。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 45), // A2 5 弦空弦
                chord(900.0, 52), // E3 4 弦 2 品
                chord(1800.0, 57), // A3 3 弦 2 品
                chord(2700.0, 60), // C4 2 弦 1 品
            ),
        )
        val result = engine.solve(problem, settings)
        val classic = result.candidates.first { it.label == CandidateLabel.CLASSIC_POSITIONS }
        val byId = classic.notes.associateBy { it.noteId }
        assertEquals(LeftFinger.MIDDLE, byId.getValue("n-900-0").leftFinger, "4 弦 2 品 ⓶")
        assertEquals(LeftFinger.RING, byId.getValue("n-1800-0").leftFinger, "3 弦 2 品 ⓷")
        assertEquals(LeftFinger.INDEX, byId.getValue("n-2700-0").leftFinger, "2 弦 1 品 ⓵")
        // rank 1 的逐音指法不受握把影响（仍然逐音 ⓶/⓶/⓶）。
        val least = result.candidates.first { it.label == CandidateLabel.LEAST_EFFORT }
        assertEquals(LeftFinger.MIDDLE, least.notes.first { it.noteId == "n-900-0" }.leftFinger)
        assertEquals(LeftFinger.MIDDLE, least.notes.first { it.noteId == "n-1800-0" }.leftFinger)
    }

    @Test
    fun gripReusesABarreAcrossEventsWithoutFakeBarreGroup() {
        // Bm 横按：6 弦 2 品 ⓵、3 弦 4 品 ⓷、2 弦 3 品 ⓶、1 弦 2 品 ⓵ 是同一个握把。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 42), // F#2（6 弦 2 品）
                chord(900.0, 59, 62), // B3 + D4
                chord(1800.0, 66), // F#4
            ),
        )
        val result = engine.solve(problem, settings)
        val classic = result.candidates.first { it.label == CandidateLabel.CLASSIC_POSITIONS }
        val byId = classic.notes.associateBy { it.noteId }
        assertEquals(6 to 2, byId.getValue("n-0-0").stringNumber to byId.getValue("n-0-0").fret)
        assertEquals(LeftFinger.INDEX, byId.getValue("n-0-0").leftFinger, "6 弦 2 品 ⓵（横按）")
        assertEquals(LeftFinger.RING, byId.getValue("n-900-0").leftFinger, "3 弦 4 品 ⓷")
        assertEquals(LeftFinger.MIDDLE, byId.getValue("n-900-1").leftFinger, "2 弦 3 品 ⓶")
        assertEquals(LeftFinger.INDEX, byId.getValue("n-1800-0").leftFinger, "1 弦 2 品 ⓵（横按）")
        // 契约的 barre_group_id 按事件内 assignment 分组：每个事件都只有 1 根弦在 2 品上
        // 发声，不构成横按组（否则独立复检报「横按组只覆盖 1 根弦」）。
        assertTrue(
            classic.notes.all { it.barreGroupId == null },
            "握把的静默横按不得在单音事件上伪造 barre_group_id：$classic",
        )
        // rank 1 仍是逐音最省力（3 弦 4 品 ⓸），握把只影响 classic 候选。
        val least = result.candidates.first { it.label == CandidateLabel.LEAST_EFFORT }
        assertEquals(LeftFinger.PINKY, least.notes.first { it.noteId == "n-900-0" }.leftFinger)
    }

    @Test
    fun gripWindowStopsBeforeAHighMelodyNote() {
        // 开放 E 小调和弦之后接一个 1 弦 7 品的高音旋律：把高音并进握把会把整个手型
        // 拖到 7 把位（窗口应按低把位截至和弦事件），高音仍按经典口径由食指锚定在 7 品。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 40), // E2
                chord(900.0, 55, 59, 64), // G3 + B3 + E4
                chord(1800.0, 71), // B4 = 1 弦 7 品
            ),
        )
        val result = engine.solve(problem, settings)
        val classic = result.candidates.first { it.label == CandidateLabel.CLASSIC_POSITIONS }
        val high = classic.notes.first { it.noteId == "n-1800-0" }
        assertEquals(1 to 7, high.stringNumber to high.fret)
        assertEquals(LeftFinger.INDEX, high.leftFinger, "高音旋律由食指锚定在 7 品")
        assertEquals(7, high.position)
        // 和弦事件仍用空弦手型（没被握把拖到高把位）。
        assertTrue(classic.notes.filter { it.stepIndex == 1 }.all { it.fret == 0 }, "和弦事件应全部是空弦")
    }

    @Test
    fun twoArbitrarySingleNotesAreNotAGrip() {
        // 两个任意相邻单音（G4、B4）几乎总能拼成一个形状，但那不是握把：
        // classic 仍按食指锚定（1 弦 3 品、1 弦 7 品），不会把 G4 挪到 2 弦 8 品。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 67), // G4
                chord(900.0, 71), // B4
            ),
        )
        val result = engine.solve(problem, settings)
        val classic = result.candidates.first { it.label == CandidateLabel.CLASSIC_POSITIONS }
        val low = classic.notes.first { it.noteId == "n-0-0" }
        val high = classic.notes.first { it.noteId == "n-900-0" }
        assertEquals(1 to 3, low.stringNumber to low.fret, "G4 仍应在 1 弦 3 品")
        assertEquals(1 to 7, high.stringNumber to high.fret, "B4 仍应在 1 弦 7 品")
        assertEquals(LeftFinger.INDEX, high.leftFinger)
    }

    @Test
    fun maxCandidatesOneRunsOnlyThePrimaryObjective() {
        val problem = FingeringProblem(
            chords = listOf(chord(0.0, 48), chord(900.0, 55)),
        )
        val result = engine.solve(problem, settings.copy(maxCandidates = 1))
        assertEquals(1, result.candidates.size)
        assertEquals(com.guitarscore.contract.CandidateLabel.LEAST_EFFORT, result.candidates[0].label)
    }

    @Test
    fun fastTotalCostMatchesDetailedCostExactly() {
        // 束搜索内层用「无明细」快路径；最终候选要展示明细。两者必须是同一组公式，
        // 否则会出现「排序用一套、展示用另一套」。这里逐位比较。
        val model = SoftCostModel()
        val hardConstraints = HardConstraintFilter()
        val shapes = listOf(
            cMajorShape(),
            fBarreShape(),
            singleNoteShape(1, 9),
            openStringShape(3),
            fullBarreAt(5),
        )
        for (shape in shapes) {
            assertEquals(
                model.evaluateShape(shape).total,
                model.evaluateShapeTotal(shape),
                "单事件快路径与明细路径必须逐位相同",
            )
        }
        for (from in shapes) {
            for (to in shapes) {
                val fromStep = HandShapeStep(from, 0.0, 500.0)
                val toStep = HandShapeStep(to, 250.0, 500.0)
                val check = hardConstraints.checkTransition(fromStep, toStep)
                assertEquals(
                    model.evaluateTransition(fromStep, toStep, check.shift).total,
                    model.evaluateTransitionTotal(fromStep, toStep, check.shift),
                    "转移快路径与明细路径必须逐位相同",
                )
            }
        }
    }

    // ── 暴力枚举 ──────────────────────────────────────────────────────────

    @Test
    fun phraseTrendOnlyAddsNonNegativeCostAndCanBeDisabled() {
        // 上升乐句：C3 G3 C4 E5，每步 500 ms、同一小节 → 单乐句，首末差 +28 半音；
        // 末音 E5 只能在 1 弦 12 品附近，必然要从低把位换上去。
        val problem = FingeringProblem(
            chords = listOf(
                chord(0.0, 48),
                chord(500.0, 55),
                chord(1000.0, 60),
                chord(1500.0, 76),
            ),
        )
        val offBySwitch = BeamFingeringSolver(usePhraseTrend = false)
            .solve(problem, settings.copy(maxCandidates = 1))
            .candidates.single()
        val offByScale = BeamFingeringSolver(trendCostScale = 0.0)
            .solve(problem, settings.copy(maxCandidates = 1))
            .candidates.single()
        assertEquals(offBySwitch.totalCost, offByScale.totalCost, 0.0, "两种关闭方式必须等价")
        assertEquals(offBySwitch.notes.map { it.stringNumber to it.fret }, offByScale.notes.map { it.stringNumber to it.fret })

        val on = BeamFingeringSolver()
            .solve(problem, settings.copy(maxCandidates = 1))
            .candidates.single()
        assertTrue(on.totalCost >= offBySwitch.totalCost, "趋势代价只能加非负值")
        // 明细里必须能看到趋势项；总明细与 totalCost 逐项相加一致。
        val trendDetails = on.notes.flatMap { it.cost.details }.filter { it.kind == "move" && it.description.contains("乐句趋势") }
        assertTrue(trendDetails.isNotEmpty(), "上升乐句应出现乐句趋势明细")
        assertTrue(trendDetails.all { it.value >= 0.0 })
    }

    /**
     * 穷举所有「每步一个手型」的组合（硬约束过滤），返回最小总代价。
     *
     * 只支持没有延音/连音的小问题；用与引擎相同的 [SoftCostModel] 评估，所以比较的是
     * 「搜索有没有漏掉更优路径」，不是「代价公式对不对」。
     */
    private fun bruteForceOptimalCost(problem: FingeringProblem): Double {
        val enumerator = FretCandidateEnumerator()
        val shapeEnumerator = HandShapeEnumerator()
        val model = SoftCostModel()
        val hardConstraints = HardConstraintFilter()
        val shapesPerStep = problem.chords.map { chord ->
            shapeEnumerator.enumerate(chord.notes.map { enumerator.enumerate(it.midi) })
        }
        // 与引擎同口径：乐句趋势代价（路线 §4.4）也要进穷举，否则比较的就不是同一套公式。
        val phrases = PhraseSegmenter(engine.phraseConfig).segment(problem)
        val trendByStep = PhraseTrendPlanner.contexts(
            problem,
            phrases,
            engine.trendCostScale,
        )
        // 与引擎同口径（T-0203）：路线 §6.4 的空弦乐句语境与 F-02 的旋律破坏分也要进穷举。
        val melodyLine = MelodyLinePlanner(enumerator).plan(problem, phrases)
        val samePhraseInto = BooleanArray(problem.stepCount)
        for (phrase in phrases) {
            for (step in phrase.firstStep + 1..phrase.lastStep) samePhraseInto[step] = true
        }
        fun openStringRouteInto(step: Int): OpenStringRouteContext {
            val fromStep = step - 1
            return OpenStringRouteContext(
                fromMelodyNoteIndex = melodyLine.melodyNoteIndex(fromStep),
                toMelodyNoteIndex = melodyLine.melodyNoteIndex(step),
                samePhrase = samePhraseInto.getOrElse(step) { false },
            )
        }
        fun melodyPenaltyOf(step: Int, shape: HandShape): Double {
            if (!engine.useMelodyFirst || engine.melodyDeviationWeight <= 0.0) return 0.0
            val melodyIndex = melodyLine.melodyNoteIndex(step)
            val placement = shape.placementFor(melodyIndex) ?: return 0.0
            val deviation = melodyLine.deviationAt(
                step,
                placement.stringNumber,
                placement.fret,
            ) ?: return 0.0
            return deviation * engine.melodyDeviationWeight
        }
        var best = Double.POSITIVE_INFINITY

        fun walk(step: Int, previous: HandShape?, cost: Double) {
            if (cost >= best) return
            if (step == problem.chords.size) {
                best = cost
                return
            }
            val chord = problem.chords[step]
            for (shape in shapesPerStep[step]) {
                val stepCost: Double
                if (previous == null) {
                    stepCost = model.evaluateShape(shape).total + melodyPenaltyOf(step, shape)
                } else {
                    val from = HandShapeStep(
                        previous,
                        problem.chords[step - 1].onsetMs,
                        problem.chords[step - 1].durationMs,
                    )
                    val to = HandShapeStep(shape, chord.onsetMs, chord.durationMs)
                    val check = hardConstraints.checkTransition(from, to)
                    if (!check.isFeasible) continue
                    stepCost = model.evaluateTransition(
                        from,
                        to,
                        check.shift,
                        trend = trendByStep[step],
                        openStringContext = openStringRouteInto(step),
                    ).total + melodyPenaltyOf(step, shape)
                }
                walk(step + 1, shape, cost + stepCost)
            }
        }
        walk(0, null, 0.0)
        return best
    }

    private fun chord(onsetMs: Double, vararg midi: Int): FingeringChord = FingeringChord(
        onsetMs = onsetMs,
        durationMs = 500.0,
        measureIndex = 0,
        chordId = if (midi.size > 1) "n-${onsetMs.toInt()}-0" else null,
        notes = midi.mapIndexed { index, pitch ->
            FingeringNote(
                noteId = "n-${onsetMs.toInt()}-$index",
                linearIndex = index,
                midi = pitch,
            )
        },
    )
}
