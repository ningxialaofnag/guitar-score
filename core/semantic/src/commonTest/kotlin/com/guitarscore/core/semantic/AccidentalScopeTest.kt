package com.guitarscore.core.semantic

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.AlterSource
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.ResolvedAlteration
import com.guitarscore.contract.Score
import com.guitarscore.contract.TieState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 变音作用域用例（T-0102）：契约 R1–R7 逐条 + 反复边界 + 多声部 + 调号/临时记号叠加 +
 * 一段完整片段的人工核对。
 *
 * 每个用例都同时断言 [AccidentalResolver] 的解析结果与 `validate` 的结论——解析对了但
 * 校验不报（或反过来）都算没做完。
 */
class AccidentalScopeTest {

    // ── R1：调号生效到下一调号 ─────────────────────────────────────────────

    @Test
    fun keySignatureAppliesUntilTheNextOneAndThenReleases() {
        // 0–1 小节 E 小调（1 个升号，F♯）；2 小节起换 A 小调（0 个升号）。
        val measures = listOf(
            monophonicMeasure(0, spelled("m0f", 0, PitchStep.F, 5, alter = 1)),
            monophonicMeasure(1, spelled("m1f", 1, PitchStep.F, 5, alter = 1)),
            monophonicMeasure(2, spelled("m2f", 2, PitchStep.F, 5, alter = 0)),
            monophonicMeasure(3, spelled("m3f", 3, PitchStep.F, 5, alter = 0)),
        )
        val score = scoreOf(
            measures = measures,
            keySignatures = listOf(keySignature(0, 1), keySignature(2, 0)),
        )

        val resolved = resolve(score)
        assertEquals(1, resolved.getValue("m0f").resolved_alter)
        assertEquals(AlterSource.KEY_SIGNATURE, resolved.getValue("m0f").source)
        assertEquals(1, resolved.getValue("m1f").resolved_alter)
        assertEquals(0, resolved.getValue("m2f").key_alter, "2 小节起 A 小调的 F 应为还原")
        assertEquals(0, resolved.getValue("m2f").resolved_alter)
        assertEquals(0, resolved.getValue("m3f").resolved_alter)

        assertTrue(ScoreSemantics.validate(score).isEmpty(), "这四个音的拼写与调号一致，不应有问题")
    }

    @Test
    fun everyFifthsValueAltersExactlyItsCircleOfFifthsSteps() {
        val sharpOrder = listOf(
            PitchStep.F, PitchStep.C, PitchStep.G, PitchStep.D, PitchStep.A, PitchStep.E, PitchStep.B,
        )
        val flatOrder = listOf(
            PitchStep.B, PitchStep.E, PitchStep.A, PitchStep.D, PitchStep.G, PitchStep.C, PitchStep.F,
        )
        val allSteps = listOf(
            PitchStep.C, PitchStep.D, PitchStep.E, PitchStep.F, PitchStep.G, PitchStep.A, PitchStep.B,
        )

        for (fifths in -7..7) {
            val expected = allSteps.associateWith { step ->
                when {
                    fifths > 0 && step in sharpOrder.take(fifths) -> 1
                    fifths < 0 && step in flatOrder.take(-fifths) -> -1
                    else -> 0
                }
            }
            val events = allSteps.map { step ->
                spelled("f${fifths}_$step", 0, step, 5, alter = expected.getValue(step), onset = 0, duration = QUARTER)
            }
            val score = scoreOf(
                measures = listOf(measureOf(0, listOf(events))),
                keySignatures = listOf(keySignature(0, fifths)),
            )

            val resolved = resolve(score)
            for (step in allSteps) {
                assertEquals(
                    expected.getValue(step),
                    resolved.getValue("f${fifths}_$step").resolved_alter,
                    "fifths=$fifths 时 $step 的 alter 不对",
                )
                assertEquals(keySignature(0, fifths).fifths, resolved.getValue("f${fifths}_$step").key_fifths)
            }
        }
    }

    // ── R2：本小节、同音名、同八度 ─────────────────────────────────────────

    @Test
    fun accidentalAppliesToFollowingNotesInTheSameMeasureAndOctave() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("f", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                spelled("f2", 0, PitchStep.F, 5, alter = 1, onset = QUARTER, duration = QUARTER),
            ),
        )
        val score = scoreOf(measures)

        val resolved = resolve(score)
        assertEquals(AlterSource.WRITTEN_ACCIDENTAL, resolved.getValue("f").source)
        assertEquals(1, resolved.getValue("f").resolved_alter)
        assertEquals(AlterSource.INHERITED_IN_MEASURE, resolved.getValue("f2").source)
        assertEquals("f", resolved.getValue("f2").inherited_from)
        assertEquals(1, resolved.getValue("f2").resolved_alter)

        assertTrue(ScoreSemantics.validate(score).isEmpty(), "第二个 F 继承 ♯，不需要再写记号")
    }

    @Test
    fun accidentalDoesNotApplyToTheNextMeasure() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("f", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP),
            ),
            monophonicMeasure(1, spelled("f2", 1, PitchStep.F, 5, alter = 0)),
        )
        val score = scoreOf(measures)

        val resolved = resolve(score)
        assertEquals(1, resolved.getValue("f").resolved_alter)
        assertEquals(0, resolved.getValue("f2").resolved_alter)
        assertEquals(AlterSource.KEY_SIGNATURE, resolved.getValue("f2").source)
        assertTrue(ScoreSemantics.validate(score).isEmpty(), "过小节线后 F 回到调号值，拼写没写错")
    }

    // ── R3：不影响其他八度 ─────────────────────────────────────────────────

    @Test
    fun accidentalDoesNotApplyToOtherOctaves() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("f5", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                spelled("f4", 0, PitchStep.F, 4, alter = 0, onset = QUARTER, duration = QUARTER),
            ),
        )
        val score = scoreOf(measures)

        val resolved = resolve(score)
        assertEquals(1, resolved.getValue("f5").resolved_alter)
        assertEquals(0, resolved.getValue("f4").resolved_alter, "F♯5 不影响 F4")
        assertEquals(AlterSource.KEY_SIGNATURE, resolved.getValue("f4").source)
        assertTrue(ScoreSemantics.validate(score).isEmpty())
    }

    @Test
    fun sharpInAnotherOctaveDoesNotJustifyAChromaticNote() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("f5", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                // F4 写成 ♯，但记号只在 F5 那个八度生效。
                spelled("f4", 0, PitchStep.F, 4, alter = 1, onset = QUARTER, duration = QUARTER),
            ),
        )
        val score = scoreOf(measures)

        assertEquals(0, resolve(score).getValue("f4").resolved_alter, "作用域里 F4 仍是还原")
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.ACCIDENTAL_REQUIRED), issues.map { it.code })
        assertAllErrors(issues)
    }

    // ── R4：临时记号优先于调号，且可被覆盖 ─────────────────────────────────

    @Test
    fun naturalClearsAKeySignatureSharpAndALaterSharpCanRestoreIt() {
        // D 大调（F♯、C♯）：F 本来就是 ♯；写还原号变 F♮，再写 ♯ 又变回 F♯。
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER),
                spelled("b", 0, PitchStep.F, 5, alter = 0, onset = QUARTER, duration = QUARTER, display = AccidentalDisplay.NATURAL),
                spelled("c", 0, PitchStep.F, 5, alter = 1, onset = 960, duration = QUARTER, display = AccidentalDisplay.SHARP),
                spelled("d", 0, PitchStep.F, 5, alter = 1, onset = 1440, duration = QUARTER),
            ),
        )
        val score = scoreOf(measures, keySignatures = listOf(keySignature(0, 2)))

        val resolved = resolve(score)
        assertEquals(listOf(1, 0, 1, 1), listOf("a", "b", "c", "d").map { resolved.getValue(it).resolved_alter })
        assertEquals(AlterSource.KEY_SIGNATURE, resolved.getValue("a").source)
        assertEquals(AlterSource.WRITTEN_ACCIDENTAL, resolved.getValue("b").source)
        assertEquals(1, resolved.getValue("b").prior_alter, "还原号之前作用域里是调号给的 ♯")
        assertEquals(AlterSource.WRITTEN_ACCIDENTAL, resolved.getValue("c").source)
        assertEquals(AlterSource.INHERITED_IN_MEASURE, resolved.getValue("d").source)

        assertTrue(ScoreSemantics.validate(score).isEmpty(), "调号 ♯ → 还原号 → ♯ 是合法序列，没有多余记号")
    }

    @Test
    fun doubleSharpAndDoubleFlatAreAbsoluteAlters() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("x", 0, PitchStep.F, 5, alter = 2, onset = 0, duration = QUARTER, display = AccidentalDisplay.DOUBLE_SHARP),
                spelled("x2", 0, PitchStep.F, 5, alter = 2, onset = QUARTER, duration = QUARTER),
                spelled("y", 0, PitchStep.B, 4, alter = -2, onset = 960, duration = QUARTER, display = AccidentalDisplay.DOUBLE_FLAT),
                spelled("y2", 0, PitchStep.B, 4, alter = -2, onset = 1440, duration = QUARTER),
            ),
        )
        val score = scoreOf(measures)

        val resolved = resolve(score)
        assertEquals(2, resolved.getValue("x").resolved_alter)
        assertEquals(-2, resolved.getValue("y").resolved_alter)
        assertEquals(AlterSource.INHERITED_IN_MEASURE, resolved.getValue("x2").source)
        assertEquals(AlterSource.INHERITED_IN_MEASURE, resolved.getValue("y2").source)
        assertTrue(ScoreSemantics.validate(score).isEmpty())
    }

    // ── R5：tie 跨小节延续状态 ─────────────────────────────────────────────

    @Test
    fun tieCarriesTheAccidentalAcrossTheBarline() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP, tie = tie(true, false, "t1")),
            ),
            monophonicMeasure(
                1,
                spelled("b", 1, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, tie = tie(false, true, "t1")),
                spelled("c", 1, PitchStep.F, 5, alter = 1, onset = QUARTER, duration = QUARTER),
            ),
        )
        val score = scoreOf(measures)

        val resolved = resolve(score)
        assertEquals(AlterSource.TIE_CARRIED, resolved.getValue("b").source)
        assertEquals("a", resolved.getValue("b").inherited_from)
        assertEquals(1, resolved.getValue("b").resolved_alter)
        assertEquals(AlterSource.TIE_CARRIED, resolved.getValue("c").source, "延音线带过来的状态对本小节后续音同样生效")
        assertEquals(1, resolved.getValue("c").resolved_alter)

        assertTrue(ScoreSemantics.validate(score).isEmpty())
    }

    @Test
    fun tieCarryoverAppliesFromTheStartOfTheMeasure() {
        // 延音线跨过小节线，本小节从第一个音起就处在“F♯”状态：
        // 想在 1 拍写 F♮ 必须写还原号，否则 F♯ 的写法是对的。
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP, tie = tie(true, false, "t1")),
            ),
            monophonicMeasure(
                1,
                spelled("early", 1, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER),
                spelled("stop", 1, PitchStep.F, 5, alter = 1, onset = 960, duration = QUARTER, tie = tie(false, true, "t1")),
            ),
        )
        val score = scoreOf(measures)

        val resolved = resolve(score)
        assertEquals(1, resolved.getValue("early").resolved_alter, "小节开头就在 F♯ 状态里")
        assertEquals(AlterSource.TIE_CARRIED, resolved.getValue("early").source)
        assertEquals(1, resolved.getValue("stop").resolved_alter)

        assertTrue(ScoreSemantics.validate(score).isEmpty())
    }

    @Test
    fun withoutTheTieTheCarryoverDoesNotHappen() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP),
            ),
            monophonicMeasure(1, spelled("b", 1, PitchStep.F, 5, alter = 1)),
        )
        val score = scoreOf(measures)

        assertEquals(0, resolve(score).getValue("b").resolved_alter)
        val issues = ScoreSemantics.validate(score)
        assertEquals(listOf(IssueCodes.ACCIDENTAL_REQUIRED), issues.map { it.code })
        assertTrue(issues.single().message.contains("调号"), "应指出调号下这是还原音：${issues.single().message}")
    }

    @Test
    fun tiedNoteWithADifferentAlterIsReported() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP, tie = tie(true, false, "t1")),
            ),
            // 数据写 F♮，但延音线把 F♯ 带过来、又没有还原号。
            monophonicMeasure(1, spelled("b", 1, PitchStep.F, 5, alter = 0, tie = tie(false, true, "t1"))),
        )
        val score = scoreOf(measures)

        assertEquals(1, resolve(score).getValue("b").resolved_alter, "解析按延音线带过来的 ♯")
        val issues = ScoreSemantics.validate(score)
        val codes = issues.map { it.code }
        // 数据自相矛盾，两条都该报：F♯5 → F♮5 是不同音高（延音线连错了），
        // 而且按延音线带过来的状态看，这个 F♮ 缺一个还原号。
        assertTrue(IssueCodes.ACCIDENTAL_REQUIRED in codes, "缺还原号要报：$codes")
        assertTrue(IssueCodes.TIE_PITCH_MISMATCH in codes, "延音线两端音高不同要报：$codes")
        assertTrue(
            issues.first { it.code == IssueCodes.ACCIDENTAL_REQUIRED }.message.contains("延音线"),
            "缺记号的消息应指出是延音线带过来的",
        )
    }

    @Test
    fun tieBetweenEnharmonicSpellingsIsReported() {
        // F♯5 与 G♭5 发声音高相同（78），但书写音高不同——延音线不能这么连。
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("fsharp", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP, tie = tie(true, false, "t1")),
            ),
            monophonicMeasure(
                1,
                spelled("gflat", 1, PitchStep.G, 5, alter = -1, display = AccidentalDisplay.FLAT, tie = tie(false, true, "t1")),
            ),
        )
        val score = scoreOf(measures)

        val codes = ScoreSemantics.validate(score).map { it.code }
        assertTrue(IssueCodes.TIE_SPELLING_MISMATCH in codes, "异名同音的延音线要单独报：$codes")
    }

    // ── R6/R7：谱号与 8va 不影响作用域 ─────────────────────────────────────

    @Test
    fun resolutionDoesNotDependOnSoundingPitch() {
        // R6/R7 的实质：作用域只按书写音名判定。同样的谱面，发声音高整体 +12
        // （移八度谱号/8va 的效果）后，解出来的 alter 必须完全一样。
        fun build(octaveShift: Int): Score {
            val measures = listOf(
                monophonicMeasure(
                    0,
                    spelled("a", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                    spelled("b", 0, PitchStep.F, 5, alter = 1, onset = QUARTER, duration = QUARTER)
                        .shiftSounding(octaveShift),
                    spelled("c", 0, PitchStep.F, 5, alter = 1, onset = 960, duration = QUARTER)
                        .shiftSounding(octaveShift),
                ),
            )
            return scoreOf(measures)
        }

        val plain = resolve(build(0))
        val shifted = resolve(build(12))
        for (noteId in listOf("a", "b", "c")) {
            assertEquals(plain.getValue(noteId).resolved_alter, shifted.getValue(noteId).resolved_alter)
            assertEquals(plain.getValue(noteId).source, shifted.getValue(noteId).source)
        }
        assertEquals(1, shifted.getValue("b").resolved_alter)
        assertTrue(ScoreSemantics.validate(build(12)).isEmpty(), "发声音高差 12 不是记谱错误")
    }

    @Test
    fun contractScopeIndexHasNoStaffDimensionEither() {
        // 契约 §5 写的是 `(小节, 八度, 音名)` 三元组：没有声部、也没有谱表。
        val measures = listOf(
            measureOf(
                0,
                listOf(
                    listOf(spelled("v0", 0, PitchStep.F, 5, alter = 1, voiceIndex = 0, display = AccidentalDisplay.SHARP)),
                    listOf(spelled("v1", 0, PitchStep.F, 5, alter = 1, voiceIndex = 1, staffIndex = 1)),
                ),
            ),
        )
        val resolved = resolve(scoreOf(measures))
        assertEquals(1, resolved.getValue("v1").resolved_alter, "另一声部/谱表的 F 共享这个 ♯")
        assertEquals(AlterSource.INHERITED_IN_MEASURE, resolved.getValue("v1").source)
    }

    // ── 反复边界 ───────────────────────────────────────────────────────────

    @Test
    fun accidentalsDoNotLeakAcrossARepeatBoundary() {
        // 0–1 小节反复两遍；1 小节里有 F♯，2 小节的 F 必须仍是还原。
        val measures = listOf(
            monophonicMeasure(0, spelled("m0", 0, PitchStep.E, 5, alter = 0)),
            monophonicMeasure(
                1,
                spelled("m1sh", 1, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                spelled("m1plain", 1, PitchStep.E, 5, alter = 0, onset = QUARTER, duration = QUARTER),
            ),
            monophonicMeasure(2, spelled("m2", 2, PitchStep.F, 5, alter = 0)),
        )
        val score = scoreOf(measures, repeats = listOf(Repeat(0, 1, 2)))

        val resolved = resolve(score)
        assertEquals(0, resolved.getValue("m2").resolved_alter, "反复段落里的 ♯ 不能污染后面的小节")
        assertEquals(1, resolved.getValue("m1sh").resolved_alter)

        val timeline = ScoreSemantics.expand(score)
        assertTrue(timeline.events.size > scoreEventCount(score), "这份谱面确实反复了")
        // 展开后每个线性事件都是“书写音”的一次出现：发声音高必须与书写音的解析值一致，
        // 与第几遍无关。
        for (linear in timeline.events) {
            val written = linear.source_event
            val expected = resolved.getValue(written.note_id)
            assertEquals(
                expected.resolved_alter,
                written.alter,
                "第 ${linear.pass_number} 遍的 ${written.note_id} 拼写与解析不一致",
            )
        }
    }

    // ── 多声部 ─────────────────────────────────────────────────────────────

    @Test
    fun accidentalScopeIsSharedAcrossVoicesByDefault() {
        val measures = listOf(
            measureOf(
                0,
                listOf(
                    listOf(
                        spelled("v0", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                    ),
                    listOf(
                        spelled("v1", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, voiceIndex = 1),
                    ),
                ),
            ),
        )
        val score = scoreOf(measures)

        assertEquals(1, resolve(score).getValue("v1").resolved_alter)
        assertTrue(ScoreSemantics.validate(score).isEmpty())
    }

    @Test
    fun perVoiceScopeOptionKeepsVoicesIndependent() {
        val measures = listOf(
            measureOf(
                0,
                listOf(
                    listOf(spelled("v0", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP)),
                    listOf(spelled("v1", 0, PitchStep.F, 5, alter = 1, voiceIndex = 1)),
                ),
            ),
        )
        val score = scoreOf(measures)

        val perVoice = AccidentalResolver(score, AccidentalScope.PER_VOICE).resolve()
            .alterations.associateBy { it.note_id }
        assertEquals(0, perVoice.getValue("v1").resolved_alter, "按声部独立时，另一个声部的 F 仍是还原")
        assertEquals(AlterSource.KEY_SIGNATURE, perVoice.getValue("v1").source)
    }

    // ── 常见错法的独立错误码 ───────────────────────────────────────────────

    @Test
    fun samePitchWithADifferentAlterNeedsANaturalSign() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER, display = AccidentalDisplay.SHARP),
                spelled("b", 0, PitchStep.F, 5, alter = 0, onset = QUARTER, duration = QUARTER),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.ACCIDENTAL_REQUIRED), issues.map { it.code })
        assertTrue(issues.single().message.contains("还原号"), issues.single().message)
    }

    @Test
    fun redundantNaturalIsAWarningNotAnError() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 0, display = AccidentalDisplay.NATURAL),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.ACCIDENTAL_REDUNDANT), issues.map { it.code })
        assertEquals(IssueSeverity.WARN, issues.single().severity, "提醒性质的记号合法，不能当错误")
    }

    @Test
    fun sharpThatChangesNothingIsAWarning() {
        // D 大调的 F 已经是 ♯，再写一个 ♯ 没有改变任何东西。
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("a", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.SHARP),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures, keySignatures = listOf(keySignature(0, 2))))
        assertEquals(listOf(IssueCodes.ACCIDENTAL_REDUNDANT), issues.map { it.code })
        assertEquals(IssueSeverity.WARN, issues.single().severity)
    }

    @Test
    fun writtenAccidentalThatContradictsTheAlterIsAnError() {
        val measures = listOf(
            monophonicMeasure(
                0,
                // 写着重升号，数据却只有 +1。
                spelled("a", 0, PitchStep.F, 5, alter = 1, display = AccidentalDisplay.DOUBLE_SHARP),
            ),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.ACCIDENTAL_ALTER_MISMATCH), issues.map { it.code })
        assertTrue(issues.single().message.contains("重升"), issues.single().message)
    }

    @Test
    fun alterBeyondDoubleAccidentalIsReported() {
        val measures = listOf(
            monophonicMeasure(0, spelled("a", 0, PitchStep.F, 5, alter = 3)),
        )
        val issues = ScoreSemantics.validate(scoreOf(measures))
        assertEquals(listOf(IssueCodes.ALTER_OUT_OF_RANGE), issues.map { it.code })
        assertAllErrors(issues)
    }

    @Test
    fun restWithSpellingIsReported() {
        val rest = event("r", 0, rest = true).copy(
            step = PitchStep.F,
            alter = 0,
            octave = 4,
        )
        val issues = ScoreSemantics.validate(scoreOf(listOf(monophonicMeasure(0, rest))))
        assertEquals(listOf(IssueCodes.REST_HAS_SPELLING), issues.map { it.code })
    }

    @Test
    fun keySignatureDeclarationsAreChecked() {
        val measures = listOf(
            monophonicMeasure(0, spelled("m0", 0, PitchStep.C, 4, alter = 0)),
            monophonicMeasure(1, spelled("m1", 1, PitchStep.C, 4, alter = 0)),
        )
        val keys = listOf(
            KeySignature(measure_index = 1, fifths = 1, mode = com.guitarscore.contract.KeyMode.MAJOR),
            // 同一小节再来一个，且 fifths 与上一个不同
            KeySignature(measure_index = 1, fifths = -1, mode = com.guitarscore.contract.KeyMode.MAJOR),
            // 顺序倒退
            KeySignature(measure_index = 0, fifths = 0, mode = com.guitarscore.contract.KeyMode.MAJOR),
            // fifths 越界 + 小节不存在
            KeySignature(measure_index = 9, fifths = 8, mode = com.guitarscore.contract.KeyMode.MAJOR),
        )
        val codes = ScoreSemantics.validate(scoreOf(measures, keySignatures = keys)).map { it.code }.toSet()

        assertTrue(IssueCodes.KEY_SIGNATURE_DUPLICATE in codes, "同小节两个调号要报：$codes")
        assertTrue(IssueCodes.KEY_SIGNATURE_OUT_OF_ORDER in codes, "调号顺序倒退要报：$codes")
        assertTrue(IssueCodes.KEY_SIGNATURE_OUT_OF_RANGE in codes, "fifths=8 要报：$codes")
        assertTrue(IssueCodes.KEY_SIGNATURE_MEASURE_INVALID in codes, "调号挂在不存在的小节要报：$codes")
    }

    @Test
    fun graceAccidentalCarriesToThePrincipalNote() {
        val measures = listOf(
            monophonicMeasure(
                0,
                spelled("grace", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = 0, display = AccidentalDisplay.SHARP, grace = true),
                spelled("main", 0, PitchStep.F, 5, alter = 1, onset = 0, duration = QUARTER),
            ),
        )
        val resolved = resolve(scoreOf(measures))
        assertEquals(1, resolved.getValue("main").resolved_alter)
        assertEquals(AlterSource.INHERITED_IN_MEASURE, resolved.getValue("main").source)
    }

    @Test
    fun eventsWithoutSpellingAreNotJudged() {
        // MIDI 导入只有发声音高、没有谱面拼写：不猜、不补、不报错。
        val noSpelling = event("m0", 0, midi = 61).copy(
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
        )
        val score = scoreOf(listOf(monophonicMeasure(0, noSpelling)))

        val resolution = AccidentalResolver(score).resolve()
        assertEquals(listOf("m0"), resolution.unresolved_note_ids)
        assertTrue(resolution.alterations.isEmpty())
        assertTrue(ScoreSemantics.validate(score).isEmpty(), "缺谱面拼写不是记谱错误")
    }

    @Test
    fun restsAreNotListedAsUnresolved() {
        val resolution = AccidentalResolver(
            scoreOf(listOf(monophonicMeasure(0, event("r", 0, rest = true)))),
        ).resolve()
        assertTrue(resolution.unresolved_note_ids.isEmpty(), "休止符不是“缺拼写”")
    }

    // ── 一段完整片段：人工核对 ─────────────────────────────────────────────

    /**
     * 4 小节、A 小调转 E 小调的吉他化片段（按 Sor 练习曲的语汇手写，不是某一首的
     * 逐音转录——不凭记忆编某首曲子的音；要真谱请用 MusicXML 导入后跑同一套断言）。
     *
     * 谱面（4/4）：
     * - m0（A 小调，0 个升号）：A4 C5 E5 A5 —— i 的分解和弦
     * - m1（A 小调）：F5 E5 D5 **G♯5**（临时 ♯，延音线起点）—— iv 下行到导音
     * - m2（A 小调）：**G♯5**（延音线终点，靠延音线延续 ♯）**G♮5**（显式还原号）
     *   A5 C5 —— 导音被延过来挂在小节头，再半音下行到 ♮7 解决到主音
     * - m3（E 小调，1 个升号，调号在此改变）：F♯5（调号给的 ♯，不写记号）
     *   **D♯5**（临时 ♯） E5 B4
     *
     * 这一段刚好把七条规则都走了一遍：R1（m3 换调号后 F 自动变 ♯）、R2（G♯ 只管
     * 本小节）、R3（没有跨八度的连带）、R4（♯ 被还原号覆盖）、R5（延音线跨小节
     * 延续 ♯）、R6/R7（解析只看书写音名）。
     *
     * 人工核对表（书写 alter / 调号给的值 / 套本音记号前的值 / 最终值 / 来源）：
     *
     * | 音 | 写 | 调号 | prior | 最终 | 来源 |
     * |---|---|---|---|---|---|
     * | m0.A4 | 0 | 0 | 0 | 0 | 调号 |
     * | m0.C5 | 0 | 0 | 0 | 0 | 调号 |
     * | m0.E5 | 0 | 0 | 0 | 0 | 调号 |
     * | m0.A5 | 0 | 0 | 0 | 0 | 调号 |
     * | m1.F5 | 0 | 0 | 0 | 0 | 调号 |
     * | m1.E5 | 0 | 0 | 0 | 0 | 调号 |
     * | m1.D5 | 0 | 0 | 0 | 0 | 调号 |
     * | m1.G♯5 | 1 | 0 | 0 | 1 | 临时记号 |
     * | m2.G♯5 | 1 | 0 | 1 | 1 | 延音线延续（来自 m1.G♯5） |
     * | m2.G♮5 | 0 | 0 | 1 | 0 | 临时记号（还原号） |
     * | m2.A5 | 0 | 0 | 0 | 0 | 调号 |
     * | m2.C5 | 0 | 0 | 0 | 0 | 调号 |
     * | m3.F♯5 | 1 | 1 | 1 | 1 | 调号 |
     * | m3.D♯5 | 1 | 0 | 0 | 1 | 临时记号 |
     * | m3.E5 | 0 | 0 | 0 | 0 | 调号 |
     * | m3.B4 | 0 | 0 | 0 | 0 | 调号 |
     */
    @Test
    fun sorStyleFragmentMatchesAHandCheckedTable() {
        fun n(
            id: String,
            m: Int,
            step: PitchStep,
            octave: Int,
            alter: Int,
            onset: Long,
            display: AccidentalDisplay? = null,
            tie: TieState? = null,
        ) = spelled(id, m, step, octave, alter = alter, onset = onset, duration = QUARTER, display = display, tie = tie)

        val measures = listOf(
            monophonicMeasure(
                0,
                n("m0a", 0, PitchStep.A, 4, 0, 0),
                n("m0c", 0, PitchStep.C, 5, 0, 480),
                n("m0e", 0, PitchStep.E, 5, 0, 960),
                n("m0a5", 0, PitchStep.A, 5, 0, 1440),
            ),
            monophonicMeasure(
                1,
                n("m1f", 1, PitchStep.F, 5, 0, 0),
                n("m1e", 1, PitchStep.E, 5, 0, 480),
                n("m1d", 1, PitchStep.D, 5, 0, 960),
                n("m1gs", 1, PitchStep.G, 5, 1, 1440, AccidentalDisplay.SHARP, tie(true, false, "t1")),
            ),
            monophonicMeasure(
                2,
                n("m2gs", 2, PitchStep.G, 5, 1, 0, tie = tie(false, true, "t1")),
                n("m2g", 2, PitchStep.G, 5, 0, 480, AccidentalDisplay.NATURAL),
                n("m2a", 2, PitchStep.A, 5, 0, 960),
                n("m2c", 2, PitchStep.C, 5, 0, 1440),
            ),
            monophonicMeasure(
                3,
                n("m3fs", 3, PitchStep.F, 5, 1, 0),
                n("m3ds", 3, PitchStep.D, 5, 1, 480, AccidentalDisplay.SHARP),
                n("m3e", 3, PitchStep.E, 5, 0, 960),
                n("m3b", 3, PitchStep.B, 4, 0, 1440),
            ),
        )
        val score = scoreOf(
            measures = measures,
            keySignatures = listOf(
                keySignature(0, 0, KeyMode.MINOR),
                keySignature(3, 1, KeyMode.MINOR),
            ),
        )

        val resolved = resolve(score)
        val expected = listOf(
            "m0a" to (0 to AlterSource.KEY_SIGNATURE),
            "m0c" to (0 to AlterSource.KEY_SIGNATURE),
            "m0e" to (0 to AlterSource.KEY_SIGNATURE),
            "m0a5" to (0 to AlterSource.KEY_SIGNATURE),
            "m1f" to (0 to AlterSource.KEY_SIGNATURE),
            "m1e" to (0 to AlterSource.KEY_SIGNATURE),
            "m1d" to (0 to AlterSource.KEY_SIGNATURE),
            "m1gs" to (1 to AlterSource.WRITTEN_ACCIDENTAL),
            "m2gs" to (1 to AlterSource.TIE_CARRIED),
            "m2g" to (0 to AlterSource.WRITTEN_ACCIDENTAL),
            "m2a" to (0 to AlterSource.KEY_SIGNATURE),
            "m2c" to (0 to AlterSource.KEY_SIGNATURE),
            "m3fs" to (1 to AlterSource.KEY_SIGNATURE),
            "m3ds" to (1 to AlterSource.WRITTEN_ACCIDENTAL),
            "m3e" to (0 to AlterSource.KEY_SIGNATURE),
            "m3b" to (0 to AlterSource.KEY_SIGNATURE),
        )
        assertEquals(expected.map { it.first }, resolved.keys.toList(), "解析顺序必须是书写顺序")
        for ((noteId, pair) in expected) {
            val (alter, source) = pair
            assertEquals(alter, resolved.getValue(noteId).resolved_alter, "$noteId 的最终 alter 不对")
            assertEquals(source, resolved.getValue(noteId).source, "$noteId 的来源不对")
        }

        assertEquals(1, resolved.getValue("m2gs").prior_alter, "m2 开头已被延音线带成 ♯")
        assertEquals("m1gs", resolved.getValue("m2gs").inherited_from)
        assertEquals(1, resolved.getValue("m2g").prior_alter, "还原号之前是延音线带来的 ♯")

        assertTrue(
            ScoreSemantics.validate(score).isEmpty(),
            "这段谱面完全合规；实际 ${ScoreSemantics.validate(score).map { it.code to it.message }}",
        )

        // 同一份解析也走契约出口：逐音的值与来源必须与内部解析一致，问题为空。
        val api = ScoreSemantics.resolveAccidentals(score)
        assertEquals(CONTRACT_VERSION, api.version)
        assertEquals(expected.map { it.first }, api.alterations.map { it.note_id }, "契约出口顺序 = 书写顺序")
        assertTrue(api.issues.isEmpty(), "这段谱面没有变音类问题；实际 ${api.issues.map { it.code }}")
        assertTrue(api.unresolved_note_ids.isEmpty(), "每个音都有拼写")
        for (item in api.alterations) {
            val internal = resolved.getValue(item.note_id)
            assertEquals(internal.resolved_alter, item.resolved_alter, "${item.note_id} 契约出口与内部解析不一致")
            assertEquals(internal.source, item.source, "${item.note_id} 来源不一致")
        }
    }

    // ── 契约出口：Semantics.resolveAccidentals ─────────────────────────────

    /**
     * `issues` 与 `validate` 的判定必须一致：它按 [IssueCodes.ACCIDENTAL_PIPELINE_CODES]
     * 过滤 `validate` 的输出，所以“值”和“问题”一次调用同时给出，且不会两边各判一套。
     */
    @Test
    fun resolveAccidentalsReturnsTheSameAccidentalIssuesAsValidate() {
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    // alter=3：越界，先报 ALTER_OUT_OF_RANGE（顺带挂一个非变音类的弦号错误）
                    spelled("m0a", 0, PitchStep.A, 5, alter = 3, onset = 0, duration = QUARTER, stringId = 7),
                    // 写 ♯ 但 alter=0：记号的“墨”与拼写冲突
                    spelled("m0b", 0, PitchStep.B, 4, alter = 0, onset = 480, duration = QUARTER, display = AccidentalDisplay.SHARP),
                    // C 大调里 F 写 alter=1 却没记号：缺记号
                    spelled("m0f", 0, PitchStep.F, 5, alter = 1, onset = 960, duration = QUARTER),
                    // 本来还原还写还原号：多记号（warn）
                    spelled("m0g", 0, PitchStep.G, 5, alter = 0, onset = 1440, duration = QUARTER, display = AccidentalDisplay.NATURAL),
                ),
            ),
        )

        val all = ScoreSemantics.validate(score)
        val resolution = ScoreSemantics.resolveAccidentals(score)

        // 一致性是构造性的：同序、逐字段相同。
        assertEquals(
            all.filter { it.code in IssueCodes.ACCIDENTAL_PIPELINE_CODES },
            resolution.issues,
        )
        assertEquals(
            listOf("ALTER_OUT_OF_RANGE", "ACCIDENTAL_ALTER_MISMATCH", "ACCIDENTAL_REQUIRED", "ACCIDENTAL_REDUNDANT"),
            resolution.issues.map { it.code },
            "排序必须是 measure_index → note_id → code；实际 ${resolution.issues.map { it.code to it.note_id }}",
        )

        // 非变音类的问题只出现在 validate 里，不能混进 issues。
        assertTrue(all.any { it.code == IssueCodes.STRING_OUT_OF_RANGE }, "这段谱面同时有一个非变音类错误")
        assertTrue(
            resolution.issues.none { it.code == IssueCodes.STRING_OUT_OF_RANGE },
            "issues 只放变音管线的问题；实际 ${resolution.issues.map { it.code }}",
        )
    }

    /** 缺拼写的音进 `unresolved_note_ids`：不猜、不补、不报错，也不混进 alterations。 */
    @Test
    fun resolveAccidentalsListsNotesWithoutSpellingAsUnresolved() {
        val midiOnly = event("m0midi", 0, midi = 61, onset = 0, duration = QUARTER).copy(
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
        )
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    midiOnly,
                    spelled("m0f", 0, PitchStep.F, 5, alter = 1, onset = QUARTER, duration = QUARTER, display = AccidentalDisplay.SHARP),
                ),
            ),
        )

        val resolution = ScoreSemantics.resolveAccidentals(score)
        assertEquals(listOf("m0midi"), resolution.unresolved_note_ids)
        assertEquals(listOf("m0f"), resolution.alterations.map { it.note_id })
        assertTrue(resolution.issues.isEmpty(), "缺谱面拼写不是记谱错误；实际 ${resolution.issues.map { it.code }}")
    }

    /** 契约字段口径：`version`、`step` 是线上值、`source` 用契约枚举的 wire。 */
    @Test
    fun resolveAccidentalsUsesContractFieldShapes() {
        val score = scoreOf(listOf(monophonicMeasure(0, spelled("x", 0, PitchStep.F, 5, alter = 0, duration = WHOLE_BAR))))
        val resolution = ScoreSemantics.resolveAccidentals(score)

        assertEquals(CONTRACT_VERSION, resolution.version, "version 必须与展开结果同源（契约版本）")
        val single = resolution.alterations.single()
        assertEquals("F", single.step, "契约的 step 是 C..B 的线上值，不是枚举")
        assertEquals(0, single.written_alter)
        assertEquals(5, single.octave)
        assertEquals(0, single.resolved_alter)
        assertEquals(AlterSource.KEY_SIGNATURE, single.source)
        assertEquals("key_signature", single.source.wire, "来源必须用契约枚举，不另建一套")
        assertEquals("tie_carried", AlterSource.TIE_CARRIED.wire)
    }

    /**
     * 覆盖性：每个可发声（非休止）音符恰好出现一次——要么在 `alterations` 里，要么在
     * `unresolved_note_ids` 里；装饰音算音符，休止符两者都不进。
     */
    @Test
    fun resolveAccidentalsCoversEveryPlayableNoteExactlyOnce() {
        val midiOnly = event("midi", 0, midi = 61, onset = 1440, duration = QUARTER).copy(
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
        )
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    spelled("g", 0, PitchStep.G, 4, alter = 0, onset = 0, duration = QUARTER),
                    event("r", 0, rest = true, onset = 480, duration = QUARTER),
                    spelled("grace", 0, PitchStep.A, 4, alter = 0, onset = 960, duration = 0, grace = true),
                    spelled("main", 0, PitchStep.A, 4, alter = 0, onset = 960, duration = QUARTER),
                    midiOnly,
                ),
            ),
        )

        val resolution = ScoreSemantics.resolveAccidentals(score)
        val playable = score.measures
            .flatMap { measure -> measure.voices.flatMap { voice -> voice.events } }
            .filter { !it.is_rest }
            .map { it.note_id }

        val reported = resolution.alterations.map { it.note_id } + resolution.unresolved_note_ids
        assertEquals(playable.toSet(), reported.toSet(), "alterations + unresolved 必须覆盖全部可发声音符")
        assertEquals(playable.size, reported.size, "同一音符不能既在 alterations 里又在 unresolved 里，也不能重复")
        assertTrue("r" !in reported, "休止符不是可发声音符")
    }

    // ── 辅助 ────────────────────────────────────────────────────────────────

    private fun resolve(score: Score, scope: AccidentalScope = AccidentalScope.SHARED): Map<String, ResolvedAlteration> =
        AccidentalResolver(score, scope).resolve().alterations.associateBy { it.note_id }

    /** 只改发声音高，不动书写拼写（模拟移八度谱号/8va 的效果）。 */
    private fun com.guitarscore.contract.Event.shiftSounding(semitones: Int): com.guitarscore.contract.Event {
        if (semitones == 0) return this
        val midi = (pitch_midi ?: return this) + semitones
        return copy(pitch_midi = midi, pitch_name = com.guitarscore.core.model.Pitch(midi).fullName)
    }
}
