package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 序列级硬约束滤镜（T-0201 A）的验收测试。
 *
 * 覆盖任务卡的四条：
 * 1. 换把可行性（把位差 + 时间间隔；16 分音符内换 5 把不现实）；
 * 2. 保留音/延音（目标不继续按 ⇒ 断）；
 * 3. 同一音的重复按法（同音不同弦 ⇒ 物理上必须换弦）；
 * 4. 大跳把位：H-23 超过 7 品且中间没有可落脚事件簇 → 硬违反；7 品本身合法，
 *    仍由软代价加价。
 *
 * 另外验证输入契约、确定性、批量过滤的「通过 ⇔ 违反数 = 0」性质。
 */
class HardConstraintFilterTest {

    private val filter = HardConstraintFilter()

    private fun step(shape: HandShape, onsetMs: Double, durationMs: Double = 125.0): HandShapeStep =
        t0201Step(shape, onsetMs, durationMs)

    private fun sequence(steps: List<HandShapeStep>, ties: List<TieLink> = emptyList()): FingerSequence =
        FingerSequence(steps, ties)

    // ── 1. 换把可行性 ─────────────────────────────────────────────────────

    @Test
    fun fiveFretShiftInASixteenthAt120BpmIsPhysicallyTooLate() {
        // 16 分音符 @120 BPM = 125 ms；5 品需要 90 + 22×5 = 200 ms；ratio 1.6 > 1.4。
        val check = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 6), 125.0),
        )
        assertEquals(5, check.shift.fretDistance)
        assertEquals(200.0, check.shift.requiredMs, 1e-12)
        assertEquals(1.6, check.shift.ratio, 1e-12)
        assertFalse(check.isFeasible)
        assertEquals(1, check.violationCount)
        val violation = check.violations.single()
        assertEquals(HardConstraintKind.SHIFT_NOT_ENOUGH_TIME, violation.kind)
        assertEquals("HARD_SHIFT_NOT_ENOUGH_TIME", violation.ruleId)
        assertEquals(1, violation.stepIndex)
        assertTrue(violation.message.contains("时间不够"), violation.message)
        assertTrue(violation.message.contains("200 ms"), violation.message)
        assertTrue(violation.message.contains("125 ms"), violation.message)
    }

    @Test
    fun sameFiveFretShiftIsFineWhenThereIsEnoughTime() {
        val quarter = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 6), 500.0),
        )
        assertTrue(quarter.isFeasible)
        assertTrue(quarter.shift.hasComfortableTime, "500 ms 里换 5 品应时间充裕")

        // 150 ms 是 100 BPM 的 16 分音符：ratio 1.333，紧张但物理可行。
        val tight = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 6), 150.0),
        )
        assertTrue(tight.isFeasible)
        assertEquals(1.3333333333333333, tight.shift.ratio, 1e-9)

        // 140 ms：ratio 1.4286，过线。
        val tooLate = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 6), 140.0),
        )
        assertFalse(tooLate.isFeasible)
    }

    @Test
    fun openPositionIsAnchoredAtFretOneForShiftDistance() {
        // 开放把位（0）→ 第 5 把位，物理上 1 → 5 = 4 品，不是 5 品。
        // 4 品需要 90 + 22×4 = 178 ms；130 ms 时 ratio 1.369，过 1.4 的硬线。
        val fromOpen = filter.checkTransition(
            from = step(allOpenShape(), 0.0),
            to = step(singleNoteShape(2, 5), 130.0),
        )
        assertEquals(0, fromOpen.shift.fromPosition)
        assertEquals(5, fromOpen.shift.toPosition)
        assertEquals(1, fromOpen.shift.effectiveFromFret)
        assertEquals(5, fromOpen.shift.effectiveToFret)
        assertEquals(4, fromOpen.shift.fretDistance)
        assertTrue(fromOpen.isFeasible, "4 品 × 178 ms 在 130 ms 里是紧张但可行的")

        // 对照：第 1 把位 → 第 6 把位是 5 品，同样的 130 ms 就不可行（200/130 = 1.538）。
        val fromFirst = filter.checkTransition(
            from = step(singleNoteShape(2, 1), 0.0),
            to = step(singleNoteShape(2, 6), 130.0),
        )
        assertEquals(5, fromFirst.shift.fretDistance)
        assertFalse(fromFirst.isFeasible)
    }

    @Test
    fun barreShiftMultiplierCanBeTheDecidingFactor() {
        // 5 品、无横按 200 ms；有横按 280 ms。195 ms 时前者可行、后者不可行。
        val normal = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 6), 195.0),
        )
        assertTrue(normal.isFeasible)
        assertFalse(normal.shift.barreInvolved)

        val withBarre = filter.checkTransition(
            from = step(fBarreShape(), 0.0),
            to = step(singleNoteShape(1, 6), 195.0),
        )
        assertTrue(withBarre.shift.barreInvolved)
        assertEquals(280.0, withBarre.shift.requiredMs, 1e-12)
        assertFalse(withBarre.isFeasible)

        // 边界：280/200 = 1.4，恰好可行（<= 阈值）。
        val boundary = filter.checkTransition(
            from = step(fBarreShape(), 0.0),
            to = step(singleNoteShape(1, 6), 200.0),
        )
        assertEquals(1.4, boundary.shift.ratio, 1e-12)
        assertTrue(boundary.isFeasible, "ratio == 1.4 是边界，按 <= 判可行")
    }

    @Test
    fun samePositionChangeNeedsNoShiftTime() {
        val check = filter.checkTransition(
            from = step(cMajorShape(), 0.0),
            to = step(cMajorShape(), 10.0),
        )
        assertEquals(0, check.shift.fretDistance)
        assertEquals(0.0, check.shift.requiredMs, 1e-12)
        assertTrue(check.isFeasible)
        assertFalse(check.shift.isLargeJump)
    }

    // ── 4. H-23：单次换把不得超过 7 品，中间要有可落脚的事件簇 ───────────────

    @Test
    fun sevenFretJumpIsWithinTheLimitAndNotAHardViolationWhenTimeAllows() {
        val check = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 8), 1000.0),
        )
        assertEquals(7, check.shift.fretDistance)
        assertFalse(check.shift.exceedsMaxJump)
        assertEquals(244.0, check.shift.requiredMs, 1e-12)
        assertTrue(check.shift.isLargeJump)
        assertTrue(check.isFeasible, "7 品是上限内的单次换把，不硬禁止")
        assertEquals(0, check.violationCount)

        val sixFrets = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 7), 1000.0),
        )
        assertFalse(sixFrets.shift.exceedsMaxJump)
        assertFalse(sixFrets.shift.isLargeJump)
    }

    @Test
    fun eightFretJumpWithNoIntermediateClusterIsAHardViolation() {
        // H-23：超过 7 品必须拆成两次，且中间要有可落脚的事件簇；相邻两事件之间没有
        // 中间簇，所以 8 品换把直接不可行——即使时间非常充裕。
        val check = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 9), 1000.0),
        )
        assertEquals(8, check.shift.fretDistance)
        assertTrue(check.shift.exceedsMaxJump)
        assertTrue(check.shift.isLargeJump)
        assertFalse(check.shift.isFeasible)
        assertEquals(266.0, check.shift.requiredMs, 1e-12)
        assertFalse(check.isFeasible)
        assertEquals(1, check.violationCount)
        val violation = check.violations.single()
        assertEquals(HardConstraintKind.LARGE_JUMP_NOT_SPLIT, violation.kind)
        assertEquals("HARD_LARGE_JUMP_NOT_SPLIT", violation.ruleId)
        assertEquals(1, violation.stepIndex)
        assertTrue(violation.message.contains("H-23"), violation.message)
        assertTrue(violation.message.contains("7 品"), violation.message)
        assertTrue(violation.message.contains("中间没有可落脚的事件簇"), violation.message)

        // 时间再长也不改变结论：这是结构约束，不是时间约束。
        val plentyOfTime = filter.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 9), 60000.0),
        )
        assertEquals(1, plentyOfTime.violationCount)
        assertEquals(HardConstraintKind.LARGE_JUMP_NOT_SPLIT, plentyOfTime.violations.single().kind)

        // 向下同样受上限约束：11 → 1 也是 8 品（开放把位按 1 品算）。
        val down = filter.checkTransition(
            from = step(singleNoteShape(1, 11), 0.0),
            to = step(singleNoteShape(1, 1), 1000.0),
        )
        assertEquals(10, down.shift.fretDistance)
        assertTrue(down.shift.exceedsMaxJump)
        assertFalse(down.isFeasible)
    }

    @Test
    fun maxJumpFretsIsConfigurable() {
        // 阈值可调：把上限放宽到 9 品后，8 品（1 → 9）的时间不足仍由时间模型判，
        // 8 品在 200 ms 时 ratio = 266/200 = 1.33 可行，在 180 ms 时 1.478 不可行。
        val loose = HardConstraintFilter(HardConstraintConfig(largeJumpFrets = 9))
        val fast = loose.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 9), 200.0),
        )
        assertFalse(fast.shift.exceedsMaxJump)
        assertTrue(fast.isFeasible)
        val tight = loose.checkTransition(
            from = step(singleNoteShape(1, 1), 0.0),
            to = step(singleNoteShape(1, 9), 180.0),
        )
        assertFalse(tight.isFeasible)
        assertEquals(HardConstraintKind.SHIFT_NOT_ENOUGH_TIME, tight.violations.single().kind)
    }

    @Test
    fun allOpenShapeHasNoHandAnchorForTheJumpLimit() {
        // Lágrima 第 1 小节反例：空弦和弦（B/E 空弦）→ 第一弦 12 品旋律 E。
        // 源手型没有按弦音，左手不固定在琴颈上，没有「一次换把」可谈：11 品也不违反 H-23。
        val upToTwelfth = filter.checkTransition(
            from = step(allOpenShape(), 0.0),
            to = step(singleNoteShape(1, 12), 1000.0),
        )
        assertEquals(11, upToTwelfth.shift.fretDistance)
        assertTrue(upToTwelfth.shift.isLargeJump)
        assertFalse(upToTwelfth.shift.exceedsMaxJump)
        assertFalse(upToTwelfth.violations.any { it.kind == HardConstraintKind.LARGE_JUMP_NOT_SPLIT })

        // 反向同理：从 12 品回到空弦，目标没有按弦锚点。
        val backToOpen = filter.checkTransition(
            from = step(singleNoteShape(1, 12), 0.0),
            to = step(allOpenShape(), 1000.0),
        )
        assertFalse(backToOpen.shift.exceedsMaxJump)

        // 但两端都有按弦音时，8 品就是硬违反——全空弦豁免不能放宽有锚点的换把。
        val anchored = filter.checkTransition(
            from = step(singleNoteShape(1, 4), 0.0),
            to = step(singleNoteShape(1, 12), 1000.0),
        )
        assertEquals(8, anchored.shift.fretDistance)
        assertTrue(anchored.shift.exceedsMaxJump)
        assertEquals(HardConstraintKind.LARGE_JUMP_NOT_SPLIT, anchored.violations.single().kind)
    }

    // ── 2. 保留音 / 延音 ──────────────────────────────────────────────────

    @Test
    fun tieHeldAtTheSameStringAndFretIsAccepted() {
        val seq = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(singleNoteShape(2, 1), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, 0)),
        )
        val check = filter.check(seq)
        assertTrue(check.isFeasible)
        val tie = check.ties.single()
        assertTrue(tie.held)
        assertFalse(tie.fingerChanged)
        assertTrue(tie.detail.contains("保持"), tie.detail)
    }

    @Test
    fun tieMissingInTheTargetIsAHardViolation() {
        val seq = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(openStringShape(1), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        val check = filter.check(seq)
        assertFalse(check.isFeasible)
        val violation = check.violations.single()
        assertEquals(HardConstraintKind.TIE_NOT_HELD, violation.kind)
        assertEquals(1, violation.stepIndex)
        assertEquals(0, violation.fromStepIndex)
        assertEquals(0, violation.noteIndex)
        assertTrue(violation.message.contains("没有继续按住"), violation.message)
    }

    @Test
    fun openStringTieSurvivesAsLongAsTheStringIsNotStopped() {
        // 1 弦空弦 E；目标只弹 2 弦 1 品 C，没有碰 1 弦 ⇒ 空弦继续响。
        val ok = sequence(
            listOf(
                step(openStringShape(1), 0.0),
                step(singleNoteShape(2, 1), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        val okCheck = filter.check(ok)
        assertTrue(okCheck.isFeasible)
        assertTrue(okCheck.ties.single().held)

        // 目标在 1 弦按 3 品 ⇒ 空弦被按掉。
        val stopped = sequence(
            listOf(
                step(openStringShape(1), 0.0),
                step(singleNoteShape(1, 3), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        val stoppedCheck = filter.check(stopped)
        assertFalse(stoppedCheck.isFeasible)
        assertEquals(HardConstraintKind.TIE_NOT_HELD, stoppedCheck.violations.single().kind)
        assertTrue(
            stoppedCheck.violations.single().message.contains("空弦被按掉"),
            stoppedCheck.violations.single().message,
        )
    }

    @Test
    fun tieHeldByABarreIsAccepted() {
        // 源：2 弦 1 品 C；目标：1 品横按覆盖 1..6 弦，2 弦没有单独落位，但被横按按住。
        val seq = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(barreHoldingShape(), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        val check = filter.check(seq)
        assertTrue(check.isFeasible, check.violations.joinToString { it.message })
        assertTrue(check.ties.single().held)
    }

    @Test
    fun fingerSubstitutionOnTheSameStringAndFretIsNotAHardViolationButIsFlagged() {
        // 同一弦品 2:1，源 ⓵、目标 ⓶：弦一直按着，音可以保持；这是手指替换。
        val seq = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(samePositionWithFinger(LeftFinger.MIDDLE), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, 0)),
        )
        val check = filter.check(seq)
        assertTrue(check.isFeasible)
        val tie = check.ties.single()
        assertTrue(tie.held)
        assertTrue(tie.fingerChanged)
        assertTrue(tie.detail.contains("手指替换"), tie.detail)
    }

    @Test
    fun tieMustBeHeldThroughoutEveryIntermediateEvent() {
        val broken = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(openStringShape(1), 500.0),
                step(singleNoteShape(2, 1), 1000.0),
            ),
            ties = listOf(TieLink(0, 0, 2, 0)),
        )
        val brokenCheck = filter.check(broken)
        assertFalse(brokenCheck.isFeasible)
        val violation = brokenCheck.violations.single()
        assertEquals(HardConstraintKind.TIE_NOT_HELD, violation.kind)
        assertEquals(1, violation.stepIndex, "应在第一个断裂的中间事件上报，而不是拖到终点")
        assertTrue(violation.message.contains("第 2 个事件"), violation.message)

        val held = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(singleNoteShape(2, 1), 500.0),
                step(singleNoteShape(2, 1), 1000.0),
            ),
            ties = listOf(TieLink(0, 0, 2, 0)),
        )
        assertTrue(filter.check(held).isFeasible)
    }

    // ── 3. 同一音的重复按法 ───────────────────────────────────────────────

    @Test
    fun theCardsSamePitchOnAnotherStringExampleIsHard() {
        // 任务卡原例：3 弦 5 品 vs 4 弦 10 品，都是 C4。
        val source = singleNoteShape(3, 5)
        val target = singleNoteShape(4, 10)
        assertEquals(
            source.placements.single().candidate.midi,
            target.placements.single().candidate.midi,
            "测试前提：这两个位置必须同音高",
        )
        val seq = sequence(
            listOf(step(source, 0.0), step(target, 500.0)),
            ties = listOf(TieLink(0, 0, 1, 0)),
        )
        val check = filter.check(seq)
        assertFalse(check.isFeasible)
        val violation = check.violations.single()
        assertEquals(HardConstraintKind.TIE_STRING_CHANGED, violation.kind)
        assertEquals("HARD_TIE_STRING_CHANGED", violation.ruleId)
        assertTrue(violation.message.contains("同音不同弦"), violation.message)
        assertTrue(violation.message.contains("3 弦 5 品"), violation.message)
        assertTrue(violation.message.contains("4 弦 10 品"), violation.message)
    }

    @Test
    fun tieOnTheSameStringButDifferentFretIsHard() {
        // 2 弦 1 品 C4 的延音，目标事件把同一根弦按到 3 品（D4）：原音消失。
        // 目标手型没有为这个延音单独落位（toNoteIndex = null），所以两端音高不做校验；
        // 滤镜只看「源弦是否还在源品」，这是真实演奏里更常见的情形。
        val seq = sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(singleNoteShape(2, 3), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        val check = filter.check(seq)
        assertFalse(check.isFeasible)
        assertEquals(HardConstraintKind.TIE_FRET_CHANGED, check.violations.single().kind)
        assertTrue(
            check.violations.single().message.contains("从 1 品移到 3 品"),
            check.violations.single().message,
        )
    }

    // ── 批量过滤：通过 ⇔ 违反数 = 0 ───────────────────────────────────────

    @Test
    fun filterKeepsExactlyTheSequencesWithZeroViolations() {
        val pool = listOf(
            allOpenShape(),
            cMajorShape(),
            fBarreShape(),
            fPartialShape(),
            singleNoteShape(1, 1),
            singleNoteShape(1, 3),
            singleNoteShape(1, 6),
            singleNoteShape(1, 9),
            stretchShape(position = 5, lowFret = 5, highFret = 9),
            stretchShape(position = 9, lowFret = 9, highFret = 13),
            fBarreAt(5),
        )
        val gaps = listOf(80.0, 125.0, 150.0, 200.0, 500.0)
        val sequences = ArrayList<FingerSequence>()
        for (from in pool) {
            for (to in pool) {
                for (gap in gaps) {
                    sequences += sequence(
                        listOf(step(from, 0.0), step(to, gap)),
                    )
                }
            }
        }
        // 三维链：额外覆盖「连续两次换把」。
        for (a in pool) {
            for (b in pool.take(4)) {
                for (c in pool.take(4)) {
                    sequences += sequence(
                        listOf(step(a, 0.0), step(b, 125.0), step(c, 250.0)),
                    )
                }
            }
        }
        // 延音样本：正例、反例、横按保持、空弦保持、跨中间事件。
        sequences += sequence(
            listOf(
                step(singleNoteShape(3, 5), 0.0),
                step(singleNoteShape(4, 10), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, 0)),
        )
        sequences += sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(singleNoteShape(2, 1), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, 0)),
        )
        sequences += sequence(
            listOf(
                step(openStringShape(1), 0.0),
                step(singleNoteShape(2, 1), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        sequences += sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(barreHoldingShape(), 500.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        sequences += sequence(
            listOf(
                step(singleNoteShape(2, 1), 0.0),
                step(openStringShape(1), 500.0),
                step(singleNoteShape(2, 1), 1000.0),
            ),
            ties = listOf(TieLink(0, 0, 2, 0)),
        )

        val result = filter.filter(sequences)

        // 1. 分区完整、各自保序（accepted 和 rejected 是两个子序列，不能直接拼回输入顺序）。
        assertEquals(sequences.size, result.totalCount)
        assertEquals(result.totalCount, result.acceptedCount + result.rejectedCount)
        val acceptedSet = result.accepted.toSet()
        val rejectedSet = result.rejected.map { it.sequence }.toSet()
        assertEquals(sequences.toSet(), acceptedSet + rejectedSet)
        for (seq in sequences) {
            assertTrue(
                (seq in acceptedSet) != (seq in rejectedSet),
                "每条输入必须恰好属于通过/拒绝之一：$seq",
            )
        }
        assertEquals(sequences.filter { it in acceptedSet }, result.accepted)
        assertEquals(sequences.filter { it in rejectedSet }, result.rejected.map { it.sequence })
        // 2. 通过 ⇔ 违反数 = 0（完备性，不只是 soundness）。
        val expectedAccepted = sequences.filter { filter.check(it).isFeasible }
        assertEquals(expectedAccepted, result.accepted)
        // 3. 硬性指标：过滤后没有一条违反硬约束。
        assertEquals(0, result.accepted.sumOf { filter.check(it).violationCount })
        assertTrue(result.accepted.all { filter.check(it).violations.isEmpty() })
        // 4. 拒绝的每一条都确有违反，且至少拒绝了一些（测试不空转）。
        assertTrue(result.rejected.all { it.check.violations.isNotEmpty() })
        assertTrue(result.rejectedCount > 0, "合成批次里必须有物理不可行的序列")
        assertTrue(result.acceptedCount > 0, "合成批次里必须有可行序列")
        assertTrue(result.totalViolationCount > 0)

        // 5. 已知样本：C → F 在 500 ms 里应通过；1 品 → 9 品在 80 ms 里应被拒。
        val knownGood = sequence(listOf(step(cMajorShape(), 0.0), step(fBarreShape(), 500.0)))
        assertTrue(filter.check(knownGood).isFeasible)
        val knownBad = sequence(listOf(step(singleNoteShape(1, 1), 0.0), step(singleNoteShape(1, 9), 80.0)))
        assertFalse(filter.check(knownBad).isFeasible)
    }

    // ── 确定性 / 一致性 ───────────────────────────────────────────────────

    @Test
    fun sequenceCheckIsDeterministicAndReportsAllViolations() {
        // 一条同时有换把超时 + 延音断裂的序列。
        val seq = sequence(
            listOf(
                step(fBarreShape(), 0.0),
                step(singleNoteShape(1, 6), 125.0),
            ),
            ties = listOf(TieLink(0, 0, 1, null)),
        )
        val first = filter.check(seq)
        val second = filter.check(seq)
        assertEquals(first, second)
        assertEquals(2, first.violationCount)
        assertEquals(
            listOf(
                HardConstraintKind.SHIFT_NOT_ENOUGH_TIME,
                HardConstraintKind.TIE_NOT_HELD,
            ),
            first.violations.map { it.kind },
        )
    }

    @Test
    fun transitionCheckAgreesWithSequenceCheck() {
        val from = step(singleNoteShape(2, 1), 0.0)
        val to = step(singleNoteShape(3, 5), 500.0)
        val ties = listOf(TieHold(0, 0))
        val transition = filter.checkTransition(from, to, ties)
        val sequ = sequence(listOf(from, to), ties = listOf(TieLink(0, 0, 1, 0)))
        val full = filter.check(sequ)
        assertEquals(transition.isFeasible, full.isFeasible)
        assertEquals(
            transition.violations.map { it.kind },
            full.violations.map { it.kind },
        )
        assertTrue(transition.violations.single().message.contains("同音不同弦"))
    }

    // ── 输入契约 ──────────────────────────────────────────────────────────

    @Test
    fun malformedSequencesAreRejectedAtConstruction() {
        assertFailsWith<IllegalArgumentException> { HandShapeStep(cMajorShape(), -1.0, 100.0) }
        assertFailsWith<IllegalArgumentException> { HandShapeStep(cMajorShape(), 0.0, -1.0) }
        assertFailsWith<IllegalArgumentException> { FingerSequence(emptyList()) }
        assertFailsWith<IllegalArgumentException> {
            FingerSequence(
                listOf(
                    step(cMajorShape(), 100.0),
                    step(fBarreShape(), 100.0),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> { TieLink(0, 0, 0) }
        assertFailsWith<IllegalArgumentException> {
            FingerSequence(
                listOf(step(cMajorShape(), 0.0), step(fBarreShape(), 500.0)),
                ties = listOf(TieLink(0, 0, 2, 0)),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            FingerSequence(
                listOf(step(cMajorShape(), 0.0), step(fBarreShape(), 500.0)),
                ties = listOf(TieLink(0, 99, 1, 0)),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            FingerSequence(
                listOf(step(cMajorShape(), 0.0), step(fBarreShape(), 500.0)),
                ties = listOf(TieLink(0, 0, 1, 99)),
            )
        }
        // 两端音高不同：这是乐谱语义/输入错误，不是「指法不可行」。
        assertFailsWith<IllegalArgumentException> {
            FingerSequence(
                listOf(step(singleNoteShape(2, 1), 0.0), step(openStringShape(1), 500.0)),
                ties = listOf(TieLink(0, 0, 1, 0)),
            )
        }
        // 同一条延音重复。
        assertFailsWith<IllegalArgumentException> {
            FingerSequence(
                listOf(
                    step(singleNoteShape(2, 1), 0.0),
                    step(singleNoteShape(2, 1), 500.0),
                ),
                ties = listOf(TieLink(0, 0, 1, 0), TieLink(0, 0, 1, 0)),
            )
        }
    }

    @Test
    fun transitionInputIsValidated() {
        assertFailsWith<IllegalArgumentException> {
            filter.checkTransition(
                from = step(cMajorShape(), 100.0),
                to = step(fBarreShape(), 100.0),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            filter.checkTransition(
                from = step(cMajorShape(), 0.0),
                to = step(fBarreShape(), 500.0),
                ties = listOf(TieHold(99, 0)),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            filter.checkTransition(
                from = step(singleNoteShape(2, 1), 0.0),
                to = step(openStringShape(1), 500.0),
                ties = listOf(TieHold(0, 0)),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            filter.checkTransition(
                from = step(singleNoteShape(2, 1), 0.0),
                to = step(singleNoteShape(2, 1), 500.0),
                ties = listOf(TieHold(0, 0), TieHold(0, 0)),
            )
        }
    }

    @Test
    fun configIsValidated() {
        assertFailsWith<IllegalArgumentException> { HardConstraintConfig(shiftBaseMs = -1.0) }
        assertFailsWith<IllegalArgumentException> { HardConstraintConfig(shiftPerFretMs = -1.0) }
        assertFailsWith<IllegalArgumentException> { HardConstraintConfig(barreShiftMultiplier = 0.5) }
        assertFailsWith<IllegalArgumentException> { HardConstraintConfig(maxShiftRatio = 0.0) }
        assertFailsWith<IllegalArgumentException> { HardConstraintConfig(largeJumpFrets = 0) }
        assertFailsWith<IllegalArgumentException> { HardConstraintConfig(largeJumpFrets = 20) }
    }

    @Test
    fun versionIsStable() {
        assertEquals(HardConstraintFilter.ALGO_VERSION, "fingering-hard-constraints/1.0.0")
    }
}
