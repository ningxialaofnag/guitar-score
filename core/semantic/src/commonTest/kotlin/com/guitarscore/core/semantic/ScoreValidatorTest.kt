package com.guitarscore.core.semantic

import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Volta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 校验器用例：内容错误只进 `List<Issue>`，不抛异常；顺序必须稳定。
 */
class ScoreValidatorTest {

    // ── 合法谱面 ──────────────────────────────────────────────────────────

    @Test
    fun legalScoreReturnsNoIssues() {
        val measures = listOf(
            measureOf(
                0,
                listOf(
                    listOf(
                        event("m0v0a", 0, voiceIndex = 0, onset = 0, duration = QUARTER, midi = 64),
                        event("m0v0b", 0, voiceIndex = 0, onset = QUARTER, duration = QUARTER, midi = 65),
                    ),
                    listOf(
                        event("m0v1a", 0, voiceIndex = 1, onset = 0, duration = QUARTER, midi = 60),
                        event("m0v1b", 0, voiceIndex = 1, onset = QUARTER, duration = QUARTER, midi = 62),
                    ),
                ),
            ),
            monophonicMeasure(1, event("m1", 1, midi = 67)),
        )
        assertTrue(ScoreSemantics.validate(scoreOf(measures)).isEmpty())
    }

    @Test
    fun emptyScoreReturnsEmptyIssueList() {
        assertTrue(ScoreSemantics.validate(scoreOf(measures = emptyList())).isEmpty())
    }

    @Test
    fun pickupMeasureMayBeShorterThanTheTimeSignature() {
        val measures = listOf(
            monophonicMeasure(0, event("m0", 0, duration = 960), duration = 960),
            monophonicMeasure(1, event("m1", 1)),
        )
        assertTrue(
            ScoreSemantics.validate(scoreOf(measures)).isEmpty(),
            "弱起小节短于名义长度是合法的",
        )
    }

    // ── 小节结构与时值 ────────────────────────────────────────────────────

    @Test
    fun measureDurationMustMatchTheTimeSignature() {
        val measures = listOf(monophonicMeasure(0, event("m0", 0), duration = 2400))
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.MEASURE_DURATION_MISMATCH), issues.map { it.code })
        assertAllErrors(issues)
        assertEquals(0, issues.single().measure_index)
        assertEquals(
            "小节 1 长度 2400 tick，与拍号 4/4 要求的 1920 tick 不符",
            issues.single().message,
        )
    }

    @Test
    fun measureMessagesUseOneBasedNumbersButTheIssueKeepsTheZeroBasedIndex() {
        val measures = listOf(
            monophonicMeasure(0, event("m0", 0)),
            monophonicMeasure(1, event("m1", 1), duration = 2400),
        )
        val issue = ScoreSemantics.validate(scoreOf(measures)).single()
        assertEquals(IssueCodes.MEASURE_DURATION_MISMATCH, issue.code)
        assertEquals(1, issue.measure_index)
        assertEquals(
            "小节 2 长度 2400 tick，与拍号 4/4 要求的 1920 tick 不符",
            issue.message,
        )
    }

    @Test
    fun eventContentCannotOverflowTheMeasure() {
        val measures = listOf(
            monophonicMeasure(0, event("m0", 0, onset = 1440, duration = 960)),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.MEASURE_CONTENT_OVERFLOW), issues.map { it.code })
    }

    @Test
    fun measureIndicesMustBeContiguousFromZero() {
        val measures = listOf(
            monophonicMeasure(0, event("m0", 0)),
            monophonicMeasure(2, event("m2", 2)),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.MEASURE_INDEX_NOT_CONTIGUOUS), issues.map { it.code })
        assertEquals(2, issues.single().measure_index)
    }

    @Test
    fun eventMeasureIndexMustMatchItsOuterMeasure() {
        val measures = listOf(monophonicMeasure(0, event("m0", measureIndex = 3)))
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.EVENT_MEASURE_MISMATCH), issues.map { it.code })
        assertEquals("m0", issues.single().note_id)
    }

    @Test
    fun timeSignatureOutsideTheMeasureRangeIsReported() {
        val score = scoreOf(
            measures = singleVoiceFourBars().take(3),
            timeSignatures = listOf(
                TimeSignature(measure_index = 0, beats = 4, beat_type = 4),
                TimeSignature(measure_index = 9, beats = 3, beat_type = 4),
            ),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.TIME_SIGNATURE_OUT_OF_RANGE), issues.map { it.code })
    }

    // ── 跳转 ──────────────────────────────────────────────────────────────

    @Test
    fun jumpTargetMustExist() {
        val score = scoreOf(
            measures = singleVoiceFourBars().take(3),
            jumps = listOf(jump(JumpKind.DS, from = 2, target = 99, fine = 1)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.JUMP_TARGET_MISSING), issues.map { it.code })
        assertEquals(2, issues.single().measure_index)
        assertEquals("D.C./D.S. 的目标小节 100 不存在", issues.single().message)
    }

    @Test
    fun jumpWithoutFineOrCodaIsAnError() {
        val score = scoreOf(
            measures = singleVoiceFourBars().take(3),
            jumps = listOf(jump(JumpKind.DS, from = 2, target = 0)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.JUMP_NO_TERMINATION), issues.map { it.code })
    }

    @Test
    fun jumpTargetingItselfIsAnError() {
        val score = scoreOf(
            measures = singleVoiceFourBars().take(3),
            jumps = listOf(jump(JumpKind.DS, from = 2, target = 2, fine = 1)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.JUMP_TARGET_IS_SOURCE), issues.map { it.code })
    }

    @Test
    fun alCodaNeedsAToCodaSign() {
        val score = scoreOf(
            measures = eightBarSkeleton().take(4),
            jumps = listOf(jump(JumpKind.DS, from = 3, target = 0, coda = 2)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.JUMP_TO_CODA_MISSING), issues.map { it.code })
    }

    @Test
    fun toCodaWithoutDcOrDsIsOnlyAWarning() {
        val score = scoreOf(
            measures = eightBarSkeleton().take(4),
            jumps = listOf(jump(JumpKind.TO_CODA, from = 2, target = 3)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.TO_CODA_UNREACHABLE), issues.map { it.code })
        assertEquals(IssueSeverity.WARN, issues.single().severity)
    }

    // ── 反复与一二房 ──────────────────────────────────────────────────────

    @Test
    fun repeatWithReversedEndpointsIsReported() {
        val score = scoreOf(
            measures = singleVoiceFourBars(),
            repeats = listOf(Repeat(from_measure_index = 3, to_measure_index = 1, times = 2)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.REPEAT_INVALID_RANGE), issues.map { it.code })
        assertEquals("反复的起点 4 在终点 2 之后", issues.single().message)
    }

    @Test
    fun repeatOutsideTheMeasureRangeIsReported() {
        val score = scoreOf(
            measures = singleVoiceFourBars(),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 9, times = 2)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.REPEAT_OUT_OF_BOUNDS), issues.map { it.code })
        assertEquals("反复 1–10 超出小节范围 1..4", issues.single().message)
    }

    @Test
    fun voltaMustLiveInsideARepeat() {
        val score = scoreOf(
            measures = singleVoiceFourBars(),
            voltas = listOf(Volta("g1", 1, 1, 2)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.VOLTA_OUTSIDE_REPEAT), issues.map { it.code })
        assertEquals(1, issues.single().measure_index)
    }

    @Test
    fun missingVoltaForOneRepeatPassIsAWarning() {
        val score = scoreOf(
            measures = singleVoiceFourBars(),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 3, times = 2)),
            voltas = listOf(Volta("g1", 1, 2, 3)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.VOLTA_PASS_MISSING), issues.map { it.code })
        assertEquals(IssueSeverity.WARN, issues.single().severity)
    }

    // ── 延音线 / 连音线（F-03） ───────────────────────────────────────────

    @Test
    fun tieEndsMustHaveTheSamePitch() {
        val measures = listOf(
            monophonicMeasure(
                0,
                event("tieA", 0, midi = 64, tie = tie(isStart = true, isStop = false, groupId = "tg1")),
            ),
            monophonicMeasure(
                1,
                event("tieB", 1, midi = 65, tie = tie(isStart = false, isStop = true, groupId = "tg1")),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.TIE_PITCH_MISMATCH), issues.map { it.code })
        assertEquals("tieB", issues.single().note_id)
    }

    @Test
    fun tieStopMustNotHaveARightFinger() {
        val measures = listOf(
            monophonicMeasure(
                0,
                event("tieA", 0, midi = 64, tie = tie(true, false, "tg1")),
            ),
            monophonicMeasure(
                1,
                event("tieB", 1, midi = 64, tie = tie(false, true, "tg1"), rightFinger = "p"),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.TIE_STOP_RIGHT_FINGER_NOT_NULL), issues.map { it.code })
    }

    @Test
    fun tieStartWithoutAStopIsReported() {
        val measures = listOf(
            monophonicMeasure(
                0,
                event("tieA", 0, midi = 64, tie = tie(true, false, "tg1")),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.TIE_UNTERMINATED), issues.map { it.code })
    }

    @Test
    fun hammerTargetMustNotHaveARightFinger() {
        val score = slapSlurScore(targetRightFinger = "m", targetString = 1)
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.SLUR_TARGET_RIGHT_FINGER_NOT_NULL), issues.map { it.code })
    }

    @Test
    fun slurEndsMustNotHaveTheSamePitch() {
        val score = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = QUARTER, midi = 64, stringId = 1, fret = 0, slurIds = listOf("sl1")),
                    event("b", 0, onset = QUARTER, duration = QUARTER, midi = 64, stringId = 1, fret = 2, slurIds = listOf("sl1")),
                ),
            ),
            slurs = listOf(Slur("sl1", "a", "b", SlurKind.HAMMER_ON)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.SLUR_PITCH_SAME), issues.map { it.code })
    }

    @Test
    fun hammerAndSlideEndsMustBeOnTheSameString() {
        val score = slapSlurScore(targetRightFinger = null, targetString = 3, kind = SlurKind.HAMMER_ON)
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.SLUR_STRING_MISMATCH), issues.map { it.code })
    }

    @Test
    fun slideEndsMustNotShareTheSameFret() {
        val score = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = QUARTER, midi = 64, stringId = 1, fret = 3, slurIds = listOf("sl1")),
                    event("b", 0, onset = QUARTER, duration = QUARTER, midi = 67, stringId = 1, fret = 3, slurIds = listOf("sl1")),
                ),
            ),
            slurs = listOf(Slur("sl1", "a", "b", SlurKind.SLIDE)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.SLUR_SLIDE_FRET_SAME), issues.map { it.code })
    }

    @Test
    fun slurEndpointMustExist() {
        val score = scoreOf(
            measures = listOf(monophonicMeasure(0, event("a", 0))),
            slurs = listOf(Slur("sl1", "missing-from", "missing-to", SlurKind.LEGATO)),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.SLUR_NOTE_NOT_FOUND), issues.map { it.code })
    }

    /** 反向检查：声明了连音线，起点事件必须引用它；正常数据不报。 */
    @Test
    fun declaredSlurMustBeReferencedByItsStartEvent() {
        val unreferenced = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = QUARTER, midi = 64, stringId = 1, fret = 0, rightFinger = "i"),
                    event("b", 0, onset = QUARTER, duration = QUARTER, midi = 67, stringId = 1, fret = 3),
                ),
            ),
            slurs = listOf(Slur("sl1", "a", "b", SlurKind.HAMMER_ON)),
        )

        val issues = ScoreSemantics.validate(unreferenced)
        assertEquals(listOf(IssueCodes.SLUR_ID_NOT_REFERENCED), issues.map { it.code })
        val issue = issues.single()
        assertEquals(IssueSeverity.ERROR, issue.severity, "这条必须是 error：种类带不出来，演奏法要求会静默失效")
        assertEquals("a", issue.note_id, "定位到声明的起点事件")
        assertTrue("sl1" in issue.message, "消息要带 slur_id；实际 ${issue.message}")
        assertTrue("a" in issue.message, "消息要带 from_note_id；实际 ${issue.message}")

        // 正常数据：两端都列上引用，一条问题都没有。
        val referenced = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = QUARTER, midi = 64, stringId = 1, fret = 0, rightFinger = "i", slurIds = listOf("sl1")),
                    event("b", 0, onset = QUARTER, duration = QUARTER, midi = 67, stringId = 1, fret = 3, slurIds = listOf("sl1")),
                ),
            ),
            slurs = listOf(Slur("sl1", "a", "b", SlurKind.HAMMER_ON)),
        )
        assertTrue(
            ScoreSemantics.validate(referenced).isEmpty(),
            "正常数据不应报任何问题；实际 ${ScoreSemantics.validate(referenced).map { it.code }}",
        )
    }

    // ── 指法字段与同弦冲突 ────────────────────────────────────────────────

    @Test
    fun twoDifferentFretsOnTheSameStringAtTheSameInstantConflict() {
        val score = scoreOf(
            measures = listOf(
                measureOf(
                    0,
                    listOf(
                        listOf(event("a", 0, voiceIndex = 0, stringId = 3, fret = 2)),
                        listOf(event("b", 0, voiceIndex = 1, stringId = 3, fret = 4)),
                    ),
                ),
            ),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.STRING_FRET_CONFLICT), issues.map { it.code })
        assertEquals("a", issues.single().note_id)
    }

    @Test
    fun fingeringFieldsMustBeInRange() {
        val score = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event(
                        "bad",
                        0,
                        stringId = 7,
                        fret = 20,
                        leftFinger = 5,
                        rightFinger = "x",
                    ),
                ),
            ),
        )
        val issues = ScoreSemantics.validate(score)
        assertEquals(
            listOf(
                IssueCodes.FRET_OUT_OF_RANGE,
                IssueCodes.LEFT_FINGER_OUT_OF_RANGE,
                IssueCodes.RIGHT_FINGER_INVALID,
                IssueCodes.STRING_OUT_OF_RANGE,
            ),
            issues.map { it.code },
        )
        assertAllErrors(issues)
    }

    // ── 顺序稳定性 ────────────────────────────────────────────────────────

    @Test
    fun issuesAreSortedByMeasureThenNoteThenCodeAndAreDeterministic() {
        val measures = listOf(
            // 0 号小节：时值错（2400 ≠ 1920）。
            monophonicMeasure(
                0,
                event("m0", 0, midi = 64, duration = 1920, tie = tie(true, false, "tg1")),
                duration = 2400,
            ),
            // 1 号小节：延音两端音高不同。
            monophonicMeasure(
                1,
                event("m1", 1, midi = 67, tie = tie(false, true, "tg1")),
            ),
        )
        val score = scoreOf(measures)

        val first = ScoreSemantics.validate(score)
        val second = ScoreSemantics.validate(score)

        assertEquals(first, second, "同一输入两次校验必须逐条相等")
        assertEquals(
            listOf(IssueCodes.MEASURE_DURATION_MISMATCH, IssueCodes.TIE_PITCH_MISMATCH),
            first.map { it.code },
        )
        assertEquals(listOf(0, 1), first.map { it.measure_index })
        assertTrue(first.map { it.measure_index ?: -1 }.zipWithNext().all { (a, b) -> a <= b })
    }

    // ── 工厂 ──────────────────────────────────────────────────────────────

    private fun slapSlurScore(
        targetRightFinger: String?,
        targetString: Int,
        kind: SlurKind = SlurKind.HAMMER_ON,
    ) = scoreOf(
        measures = listOf(
            monophonicMeasure(
                0,
                event(
                    "a",
                    0,
                    onset = 0,
                    duration = QUARTER,
                    midi = 64,
                    stringId = 1,
                    fret = 0,
                    rightFinger = "i",
                    slurIds = listOf("sl1"),
                ),
                event(
                    "b",
                    0,
                    onset = QUARTER,
                    duration = QUARTER,
                    midi = 67,
                    slurIds = listOf("sl1"),
                    stringId = targetString,
                    fret = 3,
                    rightFinger = targetRightFinger,
                ),
            ),
        ),
        slurs = listOf(Slur("sl1", "a", "b", kind)),
    )
}
