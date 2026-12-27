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
        // T-0202 返工：换把 = **基础换把位成本（按品距、恒定）** + 时间项 + 大跳项。
        // 旧断言只拟合时间项（4 品 0.0375、6 品 0）正是「单声部时间轴下换把免费」的来源，
        // 属于旧模型产物，这里按新公式更新；时间项本身的数值没有变。
        val basePositionCost = model.rules.shift.basePositionCost
        val from = t0201Step(cMajorShape(), onsetMs = 0.0)

        // 同一把位：距离 0，代价 0。
        val same = model.evaluateTransition(from, t0201Step(cMajorShape(), onsetMs = 500.0))
        assertEquals(0.0, same.raw.shift, 1e-12)

        // 4 品、250 ms：基础 4 × 0.15 = 0.60；时间项 ratio = 178/250 = 0.712，超出 0.6 的
        // 0.112^1.5 = 0.0375。
        val mid = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 5), onsetMs = 250.0),
        )
        // 0.112^1.5 = 0.03748（旧测试用 1e-3 容差，这里沿用）。
        assertEquals(4 * basePositionCost + 0.03748, mid.raw.shift, 1e-3)
        assertTrue(mid.raw.shift > 0.0)

        // 8 品、200 ms：ratio = 266/200 = 1.33，另计 8 品大跳加价。H-23 下这条转移
        // 本身已是硬违反（>7 品无中间落脚）；软代价模型只算代价、不判可行性。
        val high = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 9), onsetMs = 200.0),
        )
        assertTrue(high.raw.shift > mid.raw.shift, "更紧的时间 + 更大距离应更贵")
        assertTrue(high.raw.details.any { it.subKind == "large_jump" })
        assertTrue(high.raw.details.any { it.subKind == "base" }, "基础换把成本必须可解释")

        // 时间充裕时：基础项 + 大跳项。8 品 = 1.20 + 0.24；6 品 = 0.90。
        val jumpOnly = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 9), onsetMs = 1000.0),
        )
        val noJump = model.evaluateTransition(
            from,
            t0201Step(singleNoteShape(1, 7), onsetMs = 1000.0),
        )
        assertEquals(8 * basePositionCost + 0.24, jumpOnly.raw.shift, 1e-9)
        assertEquals(6 * basePositionCost, noJump.raw.shift, 1e-9)
        assertTrue(jumpOnly.raw.shift > noJump.raw.shift)

        // 换把明细必须能追到起止把位与时间窗口。
        assertTrue(high.raw.details.any { it.subKind == "time" && it.fromPosition == 1 })
    }

    @Test
    fun baseShiftCostIsChargedWithoutVoiceLinks() {
        // 单声部时间轴（LinearTimeline）给不出 VoiceLink；换把位成本必须照样计费。
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val near = model.evaluateTransition(from, t0201Step(singleNoteShape(1, 2), onsetMs = 5000.0))
        val far = model.evaluateTransition(from, t0201Step(singleNoteShape(1, 6), onsetMs = 5000.0))
        assertEquals(
            model.rules.shift.basePositionCost,
            near.raw.shift,
            1e-9,
            "时间再充裕，移一品也要付基础换把成本",
        )
        assertEquals(model.rules.shift.basePositionCost * 5, far.raw.shift, 1e-9)
        assertTrue(far.raw.shift > near.raw.shift)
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
        // T-0202 返工：方向反了——同音替代上空弦**默认严格优于按弦**。
        // 旧断言（空弦 0.29 > 按弦 0.20）是旧模型的产物，保留它等于保留「能按就不空」。
        val openE4 = openStringShape(1)
        val stoppedE4 = singleNoteShape(2, 5)
        val bass = SoftCostEventContext(roles = listOf(VoiceRole.BASS))
        val melodyShort = SoftCostEventContext(roles = listOf(VoiceRole.MELODY))
        val melodyLong = SoftCostEventContext(
            roles = listOf(VoiceRole.MELODY),
            longNotes = setOf(0),
        )

        // 中性音（没有声部/长音语境）：空弦 = timbre 0.06 + control 0.04 + 高音弦 0.02 = 0.12，
        // 按弦机会成本 = 0.30。
        val openNeutral = model.evaluateShape(openE4).raw.openString
        val stoppedNeutral = model.evaluateShape(stoppedE4).raw.openString
        assertEquals(0.12, openNeutral, 1e-9)
        assertEquals(0.30, stoppedNeutral, 1e-9)
        assertTrue(
            openNeutral < stoppedNeutral,
            "中性音上同音替代必须选空弦（省力/共鸣）：$openNeutral vs $stoppedNeutral",
        )

        // 低音：空弦省左手、低音共鸣好 → 比按弦便宜（低音抵扣把空弦压到 0）。
        val openBass = model.evaluateShape(openE4, bass).raw.openString
        val stoppedBass = model.evaluateShape(stoppedE4, bass).raw.openString
        assertEquals(0.0, openBass, 1e-9)
        assertEquals(0.30, stoppedBass, 1e-9)
        assertTrue(openBass < stoppedBass, "低音空弦应比按弦便宜：$openBass vs $stoppedBass")

        // 短旋律音：空弦仍然便宜（0.22 < 0.30）——旋律本身不是放弃空弦的理由。
        val openMelodyShort = model.evaluateShape(openE4, melodyShort).raw.openString
        val stoppedMelodyShort = model.evaluateShape(stoppedE4, melodyShort).raw.openString
        assertEquals(0.22, openMelodyShort, 1e-9)
        assertEquals(0.30, stoppedMelodyShort, 1e-9)
        assertTrue(
            openMelodyShort < stoppedMelodyShort,
            "短旋律音上空弦仍应更便宜：$openMelodyShort vs $stoppedMelodyShort",
        )

        // 旋律长音：空弦不能揉弦、衰减快 → 唯一能让按弦反超的明确音乐理由。
        val openMelody = model.evaluateShape(openE4, melodyLong).raw.openString
        val stoppedMelody = model.evaluateShape(stoppedE4, melodyLong).raw.openString
        assertEquals(0.52, openMelody, 1e-9)
        assertEquals(0.18, stoppedMelody, 1e-9)
        assertTrue(
            openMelody > stoppedMelody,
            "旋律长音的空弦应比按弦贵（不能揉弦/衰减）：$openMelody vs $stoppedMelody",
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
        // T-0202 返工：声部项只计换弦；换把位成本移到 SHIFT 项（不依赖 VoiceLink）。
        // 旧断言把 1 品换把算进 melody（0.12），与换把项重复计费，属于旧模型产物。
        assertEquals(0.0, low.raw.voiceLeading, 1e-9)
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

        // C→Am：⓵（2 弦 1 品）与 ⓶（4 弦 2 品）不动，只有 ⓷ 从 5:3 移到 3:2
        // （1 品 + 2 根弦 = 0.10 + 0.02 + 0.20）。
        assertEquals(0.35, toAm.raw.retention, 1e-9)
        // C→G：三根手指全部要动，且弦距大。
        assertEquals(1.30, toG.raw.retention, 1e-9)
        assertTrue(
            toAm.raw.retention < toG.raw.retention,
            "保留两根手指的换型应更便宜：${toAm.raw.retention} vs ${toG.raw.retention}",
        )
        assertTrue(toAm.raw.details.any { it.subKind.startsWith("retain.") })
        assertTrue(toG.raw.details.count { it.subKind.startsWith("move.") } == 3)
    }

    @Test
    fun retentionOrderingIsKeepThenMoveThenReleaseAndPress() {
        // T-0202 返工的硬不变式：保持手指 < 同指局部移动 < 松开再换另一根手指。
        // 旧模型 per_move(0.20) > per_release(0.12) + per_new_press(0.08) = 0.20 打平，
        // 让「换一根手指」至少和「同指移动」一样便宜——这是手指走路的直接来源。
        val keep = model.evaluateTransition(
            t0201Step(singleNoteShape(2, 1), onsetMs = 0.0),
            t0201Step(samePositionWithFinger(LeftFinger.INDEX), onsetMs = 500.0),
        ).raw.retention
        // 同指局部移动：2 弦 1 品 → 3 弦 2 品（1 品 + 1 根弦）。
        val move = model.evaluateTransition(
            t0201Step(samePositionWithFinger(LeftFinger.INDEX), onsetMs = 0.0),
            t0201Step(t0201Shape(t0201Placement(0, 3, 2, LeftFinger.INDEX)), onsetMs = 500.0),
        ).raw.retention
        // 松开 ⓵、换 ⓶ 按同一个位置（同一弦品，只是换了手指）。
        val pressOther = model.evaluateTransition(
            t0201Step(samePositionWithFinger(LeftFinger.INDEX), onsetMs = 0.0),
            t0201Step(samePositionWithFinger(LeftFinger.MIDDLE), onsetMs = 500.0),
        ).raw.retention

        // 同弦 3 品：仍在局部范围内。
        val slide = model.evaluateTransition(
            t0201Step(samePositionWithFinger(LeftFinger.INDEX), onsetMs = 0.0),
            t0201Step(t0201Shape(t0201Placement(0, 2, 4, LeftFinger.INDEX)), onsetMs = 500.0),
        ).raw.retention
        // 跨两根弦（同品）：已经不是局部动作，换手型/换手指更自然。
        val wideReach = model.evaluateTransition(
            t0201Step(samePositionWithFinger(LeftFinger.INDEX), onsetMs = 0.0),
            t0201Step(t0201Shape(t0201Placement(0, 4, 1, LeftFinger.INDEX)), onsetMs = 500.0),
        ).raw.retention

        val p = model.rules.retention
        assertEquals(0.0, keep, 1e-12, "保持不动必须为 0")
        assertEquals(
            p.perMove + p.perFretMove + p.perStringMove,
            move,
            1e-9,
            "同指局部移动 = per_move + 1 品 + 1 弦",
        )
        assertEquals(p.perRelease + p.perNewPress, pressOther, 1e-9, "换手指 = 释放 + 新按")
        assertTrue(keep < move, "保持（$keep）必须严格便宜于移动（$move）")
        assertTrue(
            move < pressOther,
            "同指局部移动（$move）必须严格便宜于松开再换手指（$pressOther）",
        )
        assertTrue(slide < pressOther, "同弦 3 品滑移（$slide）仍应便宜于换手指（$pressOther）")
        assertTrue(
            wideReach > pressOther,
            "跨两根弦的同指大够（$wideReach）应贵于换手指（$pressOther）：手型已经变了",
        )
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
        // T-0202 返工：3 弦空弦 0.12（含高音弦 0.02）+ 1 弦旋律空弦 0.22（再加旋律 0.10）。
        assertEquals(0.34, result.raw.openString, 1e-9, "3 弦空弦 0.12 + 1 弦空弦 0.22")
        assertEquals(0.02, result.raw.commonPattern, 1e-12, "命中 C 标准指型，无横按")
        assertEquals(0.0, result.raw.voiceLeading, 1e-12)
        assertEquals(0.0, result.raw.retention, 1e-12)

        // 加权：0.12×0.34 + 0.18×0.02 = 0.0444。
        assertEquals(0.0408, result.weighted.position, 1e-9)
        assertEquals(0.0036, result.weighted.barre, 1e-9)
        assertEquals(0.0444, result.weighted.total, 1e-9)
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
        // 用**换弦**的转移来验证链接确实被传进 melody 项：换把位已经不属于声部项
        // （T-0202 返工），同弦/同把位的转移在 melody 上是 0，用它验证不了这件事。
        val sequence = FingerSequence(
            steps = listOf(
                t0201Step(singleNoteShape(1, 1), onsetMs = 0.0),
                t0201Step(singleNoteShape(6, 1), onsetMs = 500.0),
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
        // 5 根弦 × 0.30 × 旋律系数 1.0 = 1.5。
        assertEquals(1.5, result.steps[1].evaluation.raw.voiceLeading, 1e-9)
        // 同一转移的换把位成本在 SHIFT 项里（位置 1→1，距离 0）。
        assertEquals(0.0, result.steps[1].evaluation.raw.shift, 1e-12)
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
    fun reusableShiftScoutMatchesTheImmutableTransitionPath() {
        // R127：束搜索快路用同一个 ShiftScout 填换把数值，不能再建 136 万个
        // ShiftAssessment；必须与公开路径逐字段、逐位相同（含趋势代价）。
        val from = t0201Step(singleNoteShape(2, 1), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(2, 4), onsetMs = 500.0)
        val assessment = model.hardConstraints.assessTransition(
            from.shape, from.onsetMs, to.shape, to.onsetMs,
        )
        val scout = ShiftScout()
        model.hardConstraints.assessTransitionInto(
            from.shape, from.onsetMs, to.shape, to.onsetMs, scout,
        )
        assertEquals(assessment.fromPosition, scout.fromPosition)
        assertEquals(assessment.toPosition, scout.toPosition)
        assertEquals(assessment.effectiveFromFret, scout.effectiveFromFret)
        assertEquals(assessment.effectiveToFret, scout.effectiveToFret)
        assertEquals(assessment.fretDistance, scout.fretDistance)
        assertEquals(assessment.availableMs, scout.availableMs)
        assertEquals(assessment.requiredMs, scout.requiredMs)
        assertEquals(assessment.ratio, scout.ratio)
        assertEquals(assessment.maxAllowedRatio, scout.maxAllowedRatio)
        assertEquals(assessment.barreInvolved, scout.barreInvolved)
        assertEquals(assessment.isFeasible, scout.isFeasible)
        assertEquals(assessment.isLargeJump, scout.isLargeJump)
        assertEquals(assessment.largeJumpFrets, scout.largeJumpFrets)
        assertEquals(assessment.exceedsMaxJump, scout.exceedsMaxJump)
        assertEquals(assessment.handAnchored, scout.handAnchored)

        val trend = PhraseTrendContext(PhraseTrendKind.UP, 0.8, 1.0)
        val immutable = model.evaluateTransitionTotalShapes(
            from.shape, from.onsetMs, to.shape, to.onsetMs, assessment, trend = trend,
        )
        val reusable = model.evaluateTransitionTotalShapesWithScout(
            from.shape, to.shape, scout, trend = trend,
        )
        assertEquals(immutable, reusable, 0.0)

        val infeasible = t0201Step(singleNoteShape(2, 12), onsetMs = 1.0)
        model.hardConstraints.assessTransitionInto(
            from.shape, from.onsetMs, infeasible.shape, infeasible.onsetMs, scout,
        )
        assertFalse(scout.isFeasible)
        assertTrue(scout.exceedsMaxJump)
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

    // ── 7. 乐句趋势（路线 §4.4/F-03） ──────────────────────────────────────

    @Test
    fun trajectoryCostIsZeroWithoutTrendAndWithNoShift() {
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val up = t0201Step(singleNoteShape(1, 5), onsetMs = 1000.0)
        val baseline = model.evaluateTransition(from, up)
        val withNull = model.evaluateTransition(from, up, trend = null)
        assertEquals(baseline.total, withNull.total, 0.0, "trend=null 必须与旧结果逐位相同")

        // 同一把位：没有换把，趋势不加价。
        val same = t0201Step(singleNoteShape(1, 1), onsetMs = 1000.0)
        val sameWithTrend = model.evaluateTransition(
            from,
            same,
            trend = PhraseTrendContext(PhraseTrendKind.UP, 1.0, 1.0),
        )
        assertEquals(0.0, sameWithTrend.raw.shift, 1e-12)

        // 平缓或强度 0：不加价，也不产生明细。
        val flat = model.evaluateTransition(
            from,
            up,
            trend = PhraseTrendContext(PhraseTrendKind.FLAT, 0.0, 1.0),
        )
        assertEquals(baseline.raw.shift, flat.raw.shift, 1e-12)
        assertTrue(flat.raw.details.none { it.subKind == "phrase_trend" })
    }

    @Test
    fun trendPenalizesMovesByDirectionAndProgress() {
        val low = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val high = t0201Step(singleNoteShape(1, 5), onsetMs = 1000.0)
        // 向下换把要用时间递增的一对事件（高把位在前、低把位在后）。
        val highFirst = t0201Step(singleNoteShape(1, 5), onsetMs = 0.0)
        val lowAfter = t0201Step(singleNoteShape(1, 1), onsetMs = 1000.0)
        val upBase = model.evaluateTransition(low, high).raw.shift
        val downBase = model.evaluateTransition(highFirst, lowAfter).raw.shift
        assertTrue(upBase > 0.0 && downBase > 0.0)

        // 上行乐句：向上换把在末事件（progress=1）加 1×base；首事件（progress=0）不加。
        val upLate = model.evaluateTransition(
            low,
            high,
            trend = PhraseTrendContext(PhraseTrendKind.UP, 1.0, 1.0),
        )
        val upEarly = model.evaluateTransition(
            low,
            high,
            trend = PhraseTrendContext(PhraseTrendKind.UP, 1.0, 0.0),
        )
        assertEquals(upBase * 2.0, upLate.raw.shift, 1e-9)
        assertEquals(upBase, upEarly.raw.shift, 1e-9)
        // 上行乐句里向下换把：恒定加价（与趋势相反）。
        val against = model.evaluateTransition(
            highFirst,
            lowAfter,
            trend = PhraseTrendContext(PhraseTrendKind.UP, 1.0, 0.0),
        )
        assertEquals(downBase * 2.0, against.raw.shift, 1e-9)

        // 下行乐句：向下换把越早越贵，越晚越省。
        val downEarly = model.evaluateTransition(
            highFirst,
            lowAfter,
            trend = PhraseTrendContext(PhraseTrendKind.DOWN, 1.0, 0.0),
        )
        val downLate = model.evaluateTransition(
            highFirst,
            lowAfter,
            trend = PhraseTrendContext(PhraseTrendKind.DOWN, 1.0, 1.0),
        )
        assertEquals(downBase * 2.0, downEarly.raw.shift, 1e-9)
        assertEquals(downBase, downLate.raw.shift, 1e-9)

        // 强度缩放：strength=0.5 只加 0.5×base。
        val half = model.evaluateTransition(
            low,
            high,
            trend = PhraseTrendContext(PhraseTrendKind.UP, 0.5, 1.0),
        )
        assertEquals(upBase * 1.5, half.raw.shift, 1e-9)
    }

    @Test
    fun arcTrendMultipliesShiftPenaltyByThree() {
        val low = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val high = t0201Step(singleNoteShape(1, 5), onsetMs = 1000.0)
        val base = model.evaluateTransition(low, high).raw.shift
        val arc = model.evaluateTransition(
            low,
            high,
            trend = PhraseTrendContext(PhraseTrendKind.ARC, 1.0, 0.5),
        )
        assertEquals(base * 3.0, arc.raw.shift, 1e-9, "环绕型换把惩罚 ×3")
        assertTrue(arc.raw.details.any { it.subKind == "phrase_trend" && it.value == base * 2.0 })
    }

    @Test
    fun trendDetailMatchesFastTotalPath() {
        val from = t0201Step(singleNoteShape(1, 1), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(1, 5), onsetMs = 1000.0)
        val trend = PhraseTrendContext(PhraseTrendKind.UP, 0.6, 0.75)
        val assessment = model.hardConstraints.checkTransition(from, to).shift
        val detailed = model.evaluateTransition(from, to, assessment, trend = trend)
        val fast = model.evaluateTransitionTotal(from, to, assessment, trend = trend)
        assertEquals(detailed.total, fast, 0.0, "排序用快路径必须与明细逐位相同")
        val trendDetail = detailed.raw.details.single { it.subKind == "phrase_trend" }
        val baseShift = model.evaluateTransition(from, to, assessment).raw.shift
        assertEquals(detailed.raw.shift - baseShift, trendDetail.value, 1e-9)
        // 契约 move 项（加权后的 shift）必须包含趋势代价。
        assertTrue(detailed.weighted.move > model.evaluateTransition(from, to, assessment).weighted.move)
    }

    // ── 3b. 路线 §6.4 空弦乐句语境（T-0203） ────────────────────────────────

    @Test
    fun sameStringHighNeighbourRewardsOpenStringMelody() {
        val to = t0201Step(openStringShape(1), onsetMs = 2_000.0)
        val route = OpenStringRouteContext(
            fromMelodyNoteIndex = 0,
            toMelodyNoteIndex = 0,
        )

        // 邻音 1 弦 3 品（低把位）：不相邻、不高把位 → 只有基础空弦代价 0.12。
        val lowNeighbour = t0201Step(singleNoteShape(1, 3), onsetMs = 0.0)
        val low = model.evaluateTransition(
            from = lowNeighbour,
            to = to,
            openStringContext = route,
        )
        assertEquals(0.12, low.raw.openString, 1e-9)
        assertFalse(low.raw.details.any { it.subKind.startsWith("open.route64") })

        // 邻音 1 弦 7 品（>= highPositionFret=5）：同弦高把位 → 加分 0.12 → 0.0（夹到非负）。
        val highNeighbour = t0201Step(singleNoteShape(1, 7), onsetMs = 0.0)
        val high = model.evaluateTransition(
            from = highNeighbour,
            to = to,
            openStringContext = route,
        )
        assertEquals(0.0, high.raw.openString, 1e-9)
        val bonus = high.raw.details.single { it.subKind == "open.route64.same_string_high" }
        assertEquals(-0.12, bonus.value, 1e-9)
        assertTrue(high.raw.openString < low.raw.openString, "同弦高把位邻音应让空弦更便宜")
    }

    @Test
    fun adjacentStringMelodyNeighbourPenalisesOpenString() {
        val to = t0201Step(openStringShape(1), onsetMs = 2_000.0)
        val route = OpenStringRouteContext(
            fromMelodyNoteIndex = 0,
            toMelodyNoteIndex = 0,
            samePhrase = false,
        )

        // 邻音在 2 弦（与 1 弦相邻）的按弦音：音色跳变 +0.06。
        val adjacent = model.evaluateTransition(
            from = t0201Step(singleNoteShape(2, 3), onsetMs = 0.0),
            to = to,
            openStringContext = route,
        )
        assertEquals(0.18, adjacent.raw.openString, 1e-9)
        assertEquals(
            0.06,
            adjacent.raw.details.single { it.subKind == "open.route64.adjacent_string" }.value,
            1e-9,
        )

        // 邻音在 4 弦（不相邻）：不加价，回到 0.12。
        val far = model.evaluateTransition(
            from = t0201Step(singleNoteShape(4, 2), onsetMs = 0.0),
            to = to,
            openStringContext = route,
        )
        assertEquals(0.12, far.raw.openString, 1e-9)
        assertFalse(far.raw.details.any { it.subKind == "open.route64.adjacent_string" })
    }

    @Test
    fun consecutiveOpenStringsPenaliseWithinAPhraseOnly() {
        val from = t0201Step(openStringShape(5), onsetMs = 0.0)
        val to = t0201Step(openStringShape(1), onsetMs = 500.0)

        val samePhrase = model.evaluateTransition(
            from = from,
            to = to,
            openStringContext = OpenStringRouteContext(samePhrase = true),
        )
        assertEquals(0.12 + 0.25, samePhrase.raw.openString, 1e-9)
        assertEquals(
            0.25,
            samePhrase.raw.details.single { it.subKind == "open.route64.consecutive" }.value,
            1e-9,
        )
        // 乐句边界两侧各起一句：连续空弦不计。
        val acrossPhrase = model.evaluateTransition(
            from = from,
            to = to,
            openStringContext = OpenStringRouteContext(samePhrase = false),
        )
        assertEquals(0.12, acrossPhrase.raw.openString, 1e-9)
        assertFalse(acrossPhrase.raw.details.any { it.subKind == "open.route64.consecutive" })
        // 没有语境（旧行为）时不加减。
        assertEquals(0.12, model.evaluateTransition(from, to).raw.openString, 1e-9)
        assertTrue(samePhrase.raw.openString > acrossPhrase.raw.openString)
    }

    @Test
    fun routeOpenStringContextMatchesFastTotalPath() {
        val from = t0201Step(singleNoteShape(1, 7), onsetMs = 0.0)
        val to = t0201Step(openStringShape(1), onsetMs = 2_000.0)
        val route = OpenStringRouteContext(
            fromMelodyNoteIndex = 0,
            toMelodyNoteIndex = 0,
        )
        val assessment = model.hardConstraints.checkTransition(from, to).shift
        val detailed = model.evaluateTransition(from, to, assessment, openStringContext = route)
        val fast = model.evaluateTransitionTotal(from, to, assessment, openStringContext = route)
        assertEquals(detailed.total, fast, 0.0, "排序用快路径与明细必须逐位相同")
        assertEquals(0.0, detailed.raw.openString, 1e-9)
    }

    @Test
    fun sequenceEvaluationAcceptsOpenStringRouteContexts() {
        val sequence = FingerSequence(
            listOf(
                HandShapeStep(openStringShape(5), 0.0, 500.0),
                HandShapeStep(openStringShape(1), 500.0, 500.0),
            ),
        )
        val contexts = listOf(
            OpenStringRouteContext(),
            OpenStringRouteContext(samePhrase = false),
        )
        val evaluated = model.evaluate(sequence, openStringContexts = contexts)
        assertEquals(0.10, evaluated.steps[0].evaluation.raw.openString, 1e-9)
        assertEquals(0.12, evaluated.steps[1].evaluation.raw.openString, 1e-9)
    }

    @Test
    fun repeatedEvaluationsReuseShapeFactsWithoutLeakingContext() {
        // R121：张力/手指状态按物理手型缓存，不能把上一次的声部或长音语境也缓存进去。
        val shared = SoftCostModel()
        val shapes = listOf(openStringShape(1), singleNoteShape(2, 5), cMajorShape())
        val contexts = listOf(
            SoftCostEventContext.NONE,
            SoftCostEventContext(roles = listOf(VoiceRole.MELODY)),
            SoftCostEventContext(roles = listOf(VoiceRole.BASS)),
            SoftCostEventContext(
                roles = listOf(VoiceRole.MELODY),
                longNotes = setOf(0),
            ),
        )
        for (shape in shapes) {
            for (context in contexts) {
                val fresh = SoftCostModel().evaluateShape(shape, context).weighted.total
                val first = shared.evaluateShape(shape, context).weighted.total
                val afterOtherContext = shared.evaluateShape(shape, SoftCostEventContext.NONE).weighted.total
                val repeated = shared.evaluateShape(shape, context).weighted.total
                assertEquals(fresh, first, 0.0)
                assertEquals(fresh, repeated, 0.0)
                assertEquals(
                    SoftCostModel().evaluateShape(shape, SoftCostEventContext.NONE).weighted.total,
                    afterOtherContext,
                    0.0,
                )
            }
        }
        val from = t0201Step(cMajorShape(), onsetMs = 0.0)
        val to = t0201Step(singleNoteShape(1, 3), onsetMs = 500.0)
        val assessment = shared.hardConstraints.checkTransition(from, to).shift
        assertEquals(
            SoftCostModel().evaluateTransitionTotal(from, to, assessment),
            shared.evaluateTransitionTotal(from, to, assessment),
            0.0,
        )
    }

    @Test
    fun cachedOpenStringCostsMatchFreshModelsAcrossContextsAndRoutes() {
        // R122：按目标手型+当前语境缓存的无明细空弦总价，不能在换语境、换路线或
        // 换前后手型后复用旧结果；与新建模型的完整快路径逐位比对。
        val shared = SoftCostModel()
        val from = t0201Step(singleNoteShape(1, 7), onsetMs = 0.0)
        val targets = listOf(
            t0201Step(openStringShape(1), onsetMs = 2_000.0),
            t0201Step(openStringShape(5), onsetMs = 2_000.0),
            t0201Step(cMajorShape(), onsetMs = 2_000.0),
        )
        val contexts = listOf(
            SoftCostEventContext.NONE,
            SoftCostEventContext(roles = listOf(VoiceRole.MELODY)),
            SoftCostEventContext(roles = listOf(VoiceRole.BASS)),
            SoftCostEventContext(roles = listOf(VoiceRole.MELODY), longNotes = setOf(0)),
        )
        val routes = listOf(
            null,
            OpenStringRouteContext(fromMelodyNoteIndex = 0, toMelodyNoteIndex = 0),
            OpenStringRouteContext(
                fromMelodyNoteIndex = 0,
                toMelodyNoteIndex = 0,
                samePhrase = false,
            ),
        )
        var sawDifferentContexts = false
        for (target in targets) {
            val assessment = shared.hardConstraints.checkTransition(from, target).shift
            var previous: Double? = null
            for (context in contexts) {
                for (route in routes) {
                    val fresh = SoftCostModel().evaluateTransitionTotal(
                        from, target, assessment,
                        toContext = context,
                        openStringContext = route,
                    )
                    val cached = shared.evaluateTransitionTotal(
                        from, target, assessment,
                        toContext = context,
                        openStringContext = route,
                    )
                    assertEquals(fresh, cached, 0.0)
                    val detailed = shared.evaluateTransition(
                        from, target, assessment,
                        toContext = context,
                        openStringContext = route,
                    )
                    assertEquals(detailed.total, cached, 0.0)
                    if (previous != null && previous != cached) sawDifferentContexts = true
                    previous = cached
                }
            }
        }
        assertTrue(sawDifferentContexts, "测试语境必须真的改变空弦代价，否则没有验证到缓存隔离")
    }

    @Test
    fun shapeOnlyFastPathMatchesStepOverloadWithAllContexts() {
        // R124：束搜索不再为每个转移建 HandShapeStep。新入口只在参数形状上不同，
        // 换把评估与全部语境下的过渡总价必须与旧入口逐位相同（含趋势、声部、
        // 换把和乐句空弦语境）。
        val from = t0201Step(openStringShape(1), onsetMs = 0.0)
        val to = t0201Step(openStringShape(5), onsetMs = 2_000.0)
        val trend = PhraseTrendContext(PhraseTrendKind.UP, 0.6, 0.75)
        val route = OpenStringRouteContext(
            fromMelodyNoteIndex = 0,
            toMelodyNoteIndex = 0,
        )
        val context = SoftCostEventContext(
            roles = listOf(VoiceRole.MELODY),
            longNotes = setOf(0),
        )
        val links = listOf(VoiceLink(0, 0))

        val stepShift = model.hardConstraints.checkTransition(from, to).shift
        val shapeShift = model.hardConstraints.assessTransition(
            from.shape, from.onsetMs, to.shape, to.onsetMs,
        )
        assertEquals(stepShift, shapeShift)

        val stepTotal = model.evaluateTransitionTotal(
            from = from,
            to = to,
            assessment = stepShift,
            voiceLinks = links,
            fromContext = context,
            toContext = context,
            trend = trend,
            openStringContext = route,
        )
        val shapeTotal = model.evaluateTransitionTotalShapes(
            fromShape = from.shape,
            fromOnsetMs = from.onsetMs,
            toShape = to.shape,
            toOnsetMs = to.onsetMs,
            assessment = shapeShift,
            voiceLinks = links,
            fromContext = context,
            toContext = context,
            trend = trend,
            openStringContext = route,
        )
        assertEquals(stepTotal, shapeTotal, 0.0)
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
