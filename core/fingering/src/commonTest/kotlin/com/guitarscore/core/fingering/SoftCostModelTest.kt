package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0202 六项软代价的验收测试。
 *
 * 每个分项都成对测「应该低」与「应该高」，并核对：
 * - 权重乘在原始值上（契约七键形状）；
 * - C 大调开放和弦的分项可人工判断；
 * - 同输入同输出；
 * - 换把直接复用 T-0201 的 ratio、伸展直接复用 TensionModel、横按压力来自 T-0201；
 * - 非法声部连接/错配的 ShiftAssessment 被拒绝。
 */
class SoftCostModelTest {

    private val model = SoftCostModel()

    // ── 1. 换把 ───────────────────────────────────────────────────────────

    @Test
    fun shiftIsFreeWithTimeAndRisesWithTensionAndLargeJump() {
        val from = t0201Step(cMajorShape(), onsetMs = 0.0)

        // 同一把位：距离 0，代价 0。
        val same = model.evaluateTransition(from, t0201Step(cMajorShape(), onsetMs = 500.0))
        assertEquals(0.0, same.raw.shift, 1e-12)

        // 4 品、250 ms：ratio = 178/250 = 0.712，超出 0.6 的 0.112^1.5。
        val mid = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 5), onsetMs = 250.0),
        )
        assertEquals(0.0375, mid.raw.shift, 1e-3)
        assertTrue(mid.raw.shift > 0.0)

        // 8 品、200 ms：ratio = 266/200 = 1.33（仍可行），另有 8 品大跳。
        val high = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 9), onsetMs = 200.0),
        )
        assertTrue(high.raw.shift > mid.raw.shift, "更紧的时间 + 更大距离应更贵")
        assertTrue(high.raw.details.any { it.subKind == "large_jump" })

        // 时间充裕时只有大跳部分：8 品 0.24，6 品 0。
        val jumpOnly = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 9), onsetMs = 1000.0),
        )
        val noJump = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 7), onsetMs = 1000.0),
        )
        assertEquals(0.24, jumpOnly.raw.shift, 1e-9)
        assertEquals(0.0, noJump.raw.shift, 1e-12)
        assertTrue(jumpOnly.raw.shift > noJump.raw.shift)

        // 换把明细必须能追到起止把位与时间窗口。
        assertTrue(high.raw.details.any { it.subKind == "time" && it.fromPosition == 1 })
    }

    // ── 2. 伸展 ───────────────────────────────────────────────────────────

    @Test
    fun stretchUsesTensionModelDirectly() {
        val openC = model.evaluateShape(cMajorShape())
        assertEquals(0.0, openC.raw.stretch, 1e-12)

        val wide = stretchShape(position = 1, lowFret = 1, highFret = 7)
        val tension = model.tensionModel.costOf(wide)
        val cost = model.evaluateShape(wide)
        assertEquals(tension.stretchCost, cost.raw.stretch, 1e-12)
        assertEquals(11.25, cost.raw.stretch, 1e-9, "⓵1 品 → ⓸7 品，超出舒适 3 品：9 × 1.25")
        assertTrue(cost.raw.stretch > openC.raw.stretch)
    }

    // ── 3. 空弦偏好（两方面都建模） ───────────────────────────────────────

    @Test
    fun openStringModelsBothEaseAndTone() {
        val openE4 = openStringShape(1)
        val stoppedE4 = singleNoteShape(2, 5)
        val bass = SoftCostEventContext(roles = listOf(VoiceRole.BASS))
        val melodyLong = SoftCostEventContext(
            roles = listOf(VoiceRole.MELODY),
            longNotes = setOf(0),
        )

        // 低音：空弦省左手、低音共鸣好 → 比按弦便宜。
        val openBass = model.evaluateShape(openE4, bass).raw.openString
        val stoppedBass = model.evaluateShape(stoppedE4, bass).raw.openString
        assertEquals(0.14, openBass, 1e-9)
        assertEquals(0.20, stoppedBass, 1e-9)
        assertTrue(openBass < stoppedBass, "低音空弦应比按弦便宜：$openBass vs $stoppedBass")

        // 旋律长音：空弦音色不统一、不能揉弦、衰减快 → 比按弦贵。
        val openMelody = model.evaluateShape(openE4, melodyLong).raw.openString
        val stoppedMelody = model.evaluateShape(stoppedE4, melodyLong).raw.openString
        assertEquals(0.69, openMelody, 1e-9)
        assertEquals(0.12, stoppedMelody, 1e-9)
        assertTrue(
            openMelody > stoppedMelody,
            "旋律长音的空弦应比按弦贵（音色/控制）：$openMelody vs $stoppedMelody",
        )
    }

    @Test
    fun stoppedNoteWithNoOpenAlternativeHasNoOpportunityCost() {
        // C4 在标准定弦下没有空弦同音位置，机会成本为 0。
        assertEquals(0.0, model.evaluateShape(singleNoteShape(2, 1)).raw.openString, 1e-12)
    }

    @Test
    fun openStringDampingIsChargedWhenTheSameStringGetsStopped() {
        val from = openStringShape(1)
        val to = singleNoteShape(1, 2)
        val cost = model.evaluateTransition(
            t0201Step(from, onsetMs = 0.0),
            t0201Step(to, onsetMs = 500.0),
        )
        assertEquals(0.10, cost.raw.openString, 1e-9)
        assertTrue(cost.raw.details.any { it.subKind == "damping.s1" })
    }

    @Test
    fun openStringDampingAlsoCoversABarreWithoutAnExplicitStop() {
        // 前一手型 5 弦空弦；后一手型用 1 品横按覆盖 5 弦，但 5 弦没有单独落位。
        val from = openStringShape(5)
        val barreOnly = t0201Shape(
            t0201Placement(0, 6, 1, LeftFinger.INDEX),
            t0201Placement(1, 1, 1, LeftFinger.INDEX),
        )
        val cost = model.evaluateTransition(
            t0201Step(from, onsetMs = 0.0),
            t0201Step(barreOnly, onsetMs = 500.0),
        )
        assertEquals(0.10, cost.raw.openString, 1e-9)
        assertTrue(cost.raw.details.any { it.subKind == "damping.s5" })
    }

    // ── 4. 声部连续性 ─────────────────────────────────────────────────────

    @Test
    fun voiceLeadingPenalizesStringChangesMoreThanSameStringMotion() {
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val sameString = t0201Step(singleNoteShape(1, 2), onsetMs = 500.0)
        val crossString = t0201Step(singleNoteShape(6, 1), onsetMs = 500.0)

        val low = model.evaluateTransition(from, sameString, listOf(VoiceLink(0, 0)))
        val high = model.evaluateTransition(from, crossString, listOf(VoiceLink(0, 0)))
        assertEquals(0.12, low.raw.voiceLeading, 1e-9)
        assertEquals(1.2, high.raw.voiceLeading, 1e-9)
        assertTrue(
            low.raw.voiceLeading < high.raw.voiceLeading,
            "同弦小移动应比跨 5 根弦便宜：${low.raw.voiceLeading} vs ${high.raw.voiceLeading}",
        )
    }

    @Test
    fun melodyVoiceIsProtectedMoreThanBass() {
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(6, 1), onsetMs = 500.0)
        val link = listOf(VoiceLink(0, 0))

        val melody = model.evaluateTransition(
            from,
            to,
            link,
            toContext = SoftCostEventContext(roles = listOf(VoiceRole.MELODY)),
        )
        val bass = model.evaluateTransition(
            from,
            to,
            link,
            toContext = SoftCostEventContext(roles = listOf(VoiceRole.BASS)),
        )
        assertEquals(1.5, melody.raw.voiceLeading, 1e-9)
        assertEquals(0.75, bass.raw.voiceLeading, 1e-9)
        assertTrue(melody.raw.voiceLeading > bass.raw.voiceLeading)
    }

    // ── 5. 常用指型（含横按） ─────────────────────────────────────────────

    @Test
    fun knownPatternsCostLessThanUnknownShapes() {
        val openC = model.evaluateShape(cMajorShape())
        val allOpen = model.evaluateShape(allOpenShape())
        assertEquals(0.02, openC.raw.commonPattern, 1e-12, "C 命中标准指型、无横按")
        assertEquals(0.65, allOpen.raw.commonPattern, 1e-12, "全空弦不在标准指型库")
        assertTrue(openC.raw.commonPattern < allOpen.raw.commonPattern)

        val fBarre = model.evaluateShape(fBarreShape())
        val fPartial = model.evaluateShape(fPartialShape())
        assertEquals(0.77, fBarre.raw.commonPattern, 1e-12, "标准 F 横按：0.75 压力 + 0.02 熟悉度")
        assertEquals(1.15, fPartial.raw.commonPattern, 1e-12, "非标准部分横按：0.5 压力 + 0.65 陌生")
        assertTrue(
            fBarre.raw.commonPattern < fPartial.raw.commonPattern,
            "标准横按应比同力度的陌生形状便宜：${fBarre.raw.commonPattern} vs " +
                "${fPartial.raw.commonPattern}",
        )
        // 物理压力仍然在：F 横按比开放 C 贵。
        assertTrue(fBarre.raw.commonPattern > openC.raw.commonPattern)
    }

    // ── 6. 保留指 ─────────────────────────────────────────────────────────

    @Test
    fun retentionPrefersFingersThatStay() {
        val from = t0201Step(cMajorShape(), onsetMs = 0.0)
        val toAm = model.evaluateTransition(from, t0201Step(aMinorShape(), onsetMs = 500.0))
        val toG = model.evaluateTransition(from, t0201Step(gMajorShape(), onsetMs = 500.0))

        // C→Am：⓵（2 弦 1 品）与 ⓶（4 弦 2 品）不动，只有 ⓷ 从 5:3 移到 3:2。
        assertEquals(0.37, toAm.raw.retention, 1e-9)
        // C→G：三根手指全部要动，且弦距大。
        assertEquals(1.24, toG.raw.retention, 1e-9)
        assertTrue(
            toAm.raw.retention < toG.raw.retention,
            "保留两根手指的换型应更便宜：${toAm.raw.retention} vs ${toG.raw.retention}",
        )
        assertTrue(toAm.raw.details.any { it.subKind.startsWith("retain.") })
        assertTrue(toG.raw.details.count { it.subKind.startsWith("move.") } == 3)
    }

    // ── 可解释：C 大调开放和弦 ────────────────────────────────────────────

    @Test
    fun cMajorOpenChordBreakdownIsExplainable() {
        val context = SoftCostEventContext(
            roles = listOf(
                VoiceRole.BASS, // 5 弦 3 品 C3
                VoiceRole.INNER, // 4 弦 2 品 E3
                VoiceRole.INNER, // 3 弦空弦 G3
                VoiceRole.INNER, // 2 弦 1 品 C4
                VoiceRole.MELODY, // 1 弦空弦 E4
            ),
        )
        val result = model.evaluateShape(cMajorShape(), context)

        println("[T-0202 demo] C 大调开放和弦（5:3⓷ / 4:2⓶ / 3:0 / 2:1⓵ / 1:0）")
        println(
            "  原始六项：shift=${result.raw.shift} stretch=${result.raw.stretch} " +
                "open_string=${result.raw.openString} " +
                "voice_leading=${result.raw.voiceLeading} " +
                "common_pattern=${result.raw.commonPattern} " +
                "retention=${result.raw.retention}",
        )
        println(
            "  加权七键：move=${result.weighted.move} stretch=${result.weighted.stretch} " +
                "hold=${result.weighted.hold} melody=${result.weighted.melody} " +
                "righthand=${result.weighted.righthand} barre=${result.weighted.barre} " +
                "position=${result.weighted.position} total=${result.weighted.total}",
        )
        println("  明细：")
        for (detail in result.raw.details) {
            println("    $detail")
        }

        assertEquals(0.0, result.raw.shift, 1e-12, "单事件没有换把")
        assertEquals(0.0, result.raw.stretch, 1e-12, "C 开放和弦在自然指距内")
        assertEquals(0.83, result.raw.openString, 1e-9, "3 弦空弦 0.29 + 1 弦空弦 0.54")
        assertEquals(0.02, result.raw.commonPattern, 1e-12, "命中 C 标准指型，无横按")
        assertEquals(0.0, result.raw.voiceLeading, 1e-12)
        assertEquals(0.0, result.raw.retention, 1e-12)

        // 加权：0.12×0.83 + 0.18×0.02 = 0.1032。
        assertEquals(0.0996, result.weighted.position, 1e-9)
        assertEquals(0.0036, result.weighted.barre, 1e-9)
        assertEquals(0.1032, result.weighted.total, 1e-9)
        assertEquals(
            result.weighted.total,
            result.weighted.move + result.weighted.stretch + result.weighted.hold +
                result.weighted.melody + result.weighted.righthand + result.weighted.barre +
                result.weighted.position,
            0.0,
        )

        assertTrue(result.raw.details.any { it.description.contains("C 大调开放和弦") })
        assertTrue(result.raw.details.any { it.subKind == "open.s3" })
        assertTrue(result.raw.details.any { it.subKind == "open.s1" })
    }

    // ── 序列聚合 / 确定性 ─────────────────────────────────────────────────

    @Test
    fun sequenceSumsStepsInFixedOrderAndTracksRulesVersion() {
        val sequence = FingerSequence(
            steps = listOf(
                t0201Step(cMajorShape(), onsetMs = 0.0),
                t0201Step(gMajorShape(), onsetMs = 500.0),
                t0201Step(cMajorShape(), onsetMs = 1000.0),
            ),
        )
        val result = model.evaluate(sequence)

        assertEquals(3, result.steps.size)
        assertEquals(0.0, result.steps[0].evaluation.raw.shift, 1e-12)
        assertTrue(result.steps[1].evaluation.raw.retention > 0.0)
        assertEquals("1.0.0", result.rulesVersion)
        assertFalse(result.isFallback)
        assertNull(result.fallbackReason)

        var expectedRawShift = 0.0
        var expectedTotal = 0.0
        for (step in result.steps) {
            expectedRawShift += step.evaluation.raw.shift
            expectedTotal += step.evaluation.weighted.total
        }
        assertEquals(expectedRawShift, result.raw.shift, 1e-12)
        assertEquals(expectedTotal, result.weighted.total, 1e-9)

        // 单事件序列也走同一入口；没有转移项。
        val single = model.evaluate(
            FingerSequence(listOf(t0201Step(cMajorShape(), onsetMs = 0.0))),
        )
        assertEquals(1, single.steps.size)
        assertEquals(0.0, single.steps.single().evaluation.raw.shift, 1e-12)
    }

    @Test
    fun sequenceContextWithOutOfRangeTransitionIsRejected() {
        val sequence = FingerSequence(
            steps = listOf(
                t0201Step(cMajorShape(), onsetMs = 0.0),
                t0201Step(gMajorShape(), onsetMs = 500.0),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            model.evaluate(
                sequence,
                SoftCostSequenceContext(
                    transitions = listOf(
                        SoftCostTransitionContext(
                            targetStep = 2,
                            voiceLinks = listOf(VoiceLink(0, 0)),
                        ),
                    ),
                ),
            )
        }
    }

    @Test
    fun sequenceContextCarriesVoiceLinksIntoTheMelodyItem() {
        val sequence = FingerSequence(
            steps = listOf(
                t0201Step(singleNoteShape(1, 1), onsetMs = 0.0),
                t0201Step(singleNoteShape(1, 2), onsetMs = 500.0),
            ),
        )
        val context = SoftCostSequenceContext(
            events = listOf(
                SoftCostEventContext(roles = listOf(VoiceRole.MELODY)),
                SoftCostEventContext(roles = listOf(VoiceRole.MELODY)),
            ),
            transitions = listOf(
                SoftCostTransitionContext(targetStep = 1, voiceLinks = listOf(VoiceLink(0, 0))),
            ),
        )
        val result = model.evaluate(sequence, context)
        assertEquals(0.15, result.steps[1].evaluation.raw.voiceLeading, 1e-9)
    }

    @Test
    fun sameInputSameOutput() {
        val sequence = FingerSequence(
            steps = listOf(
                t0201Step(cMajorShape(), onsetMs = 0.0),
                t0201Step(gMajorShape(), onsetMs = 500.0),
            ),
        )
        val first = model.evaluate(sequence)
        val second = model.evaluate(sequence)
        assertEquals(first, second)

        val other = SoftCostModel().evaluate(sequence)
        assertEquals(first, other)
    }

    // ── 非法输入 ──────────────────────────────────────────────────────────

    @Test
    fun invalidVoiceLinksAreRejected() {
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(1, 2), onsetMs = 500.0)
        assertFailsWith<IllegalArgumentException> {
            model.evaluateTransition(from, to, listOf(VoiceLink(1, 0)))
        }
        assertFailsWith<IllegalArgumentException> {
            model.evaluateTransition(
                from,
                to,
                listOf(VoiceLink(0, 0), VoiceLink(0, 0)),
            )
        }
    }

    @Test
    fun mismatchedShiftAssessmentIsRejected() {
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(1, 2), onsetMs = 500.0)
        val other = t0201Step(singleNoteShape(1, 5), onsetMs = 500.0)
        val assessment = model.hardConstraints.checkTransition(from, other).shift
        assertFailsWith<IllegalArgumentException> {
            model.evaluateTransition(from, to, assessment)
        }
    }

    @Test
    fun fallbackRulesStillProduceFiniteCosts() {
        val fallback = SoftCostRulesLoader.loadYaml("")
        assertTrue(fallback.isFallback)
        val fallbackModel = SoftCostModel(rules = fallback)
        val result = fallbackModel.evaluateShape(cMajorShape())
        assertTrue(result.weighted.total.isFinite())
        assertTrue(result.weighted.total > 0.0)
    }

    // ── 测试用和弦 ────────────────────────────────────────────────────────

    /** A 小调开放和弦 x02210：5:0 / 4:2⓶ / 3:2⓷ / 2:1⓵ / 1:0。 */
    private fun aMinorShape(): HandShape = t0201Shape(
        t0201Placement(0, 5, 0, null),
        t0201Placement(1, 4, 2, LeftFinger.MIDDLE),
        t0201Placement(2, 3, 2, LeftFinger.RING),
        t0201Placement(3, 2, 1, LeftFinger.INDEX),
        t0201Placement(4, 1, 0, null),
    )

    /** G 大调开放和弦 320003：6:3⓶ / 5:2⓵ / 4:0 / 3:0 / 2:0 / 1:3⓷。 */
    private fun gMajorShape(): HandShape = t0201Shape(
        t0201Placement(0, 6, 3, LeftFinger.MIDDLE),
        t0201Placement(1, 5, 2, LeftFinger.INDEX),
        t0201Placement(2, 4, 0, null),
        t0201Placement(3, 3, 0, null),
        t0201Placement(4, 2, 0, null),
        t0201Placement(5, 1, 3, LeftFinger.RING),
    )
}
