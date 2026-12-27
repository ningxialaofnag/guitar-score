package com.guitarscore.core.semantic

import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.ExpandLoopException
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.Volta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 展开器用例：全部手工构造最小谱面，不依赖 MusicXML 导入。
 *
 * 每个用例都先跑 [assertTimelineInvariants]（线性序号连续、playback_map 同序、
 * onset 非降序、total_ticks 覆盖、4× 上限），再断言该用例特有的序列。
 */
class PlaybackExpanderTest {

    // ── 1. 单声部一次反复 ──────────────────────────────────────────────────

    @Test
    fun singleRepeatExpandsEachPassWithItsOwnLinearIndices() {
        val score = scoreOf(
            measures = singleVoiceFourBars(),
            repeats = listOf(Repeat(from_measure_index = 1, to_measure_index = 2, times = 2)),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 1, 2, 1, 2, 3), timeline.events.map { it.score_measure_index })
        assertEquals(listOf(1, 1, 1, 2, 2, 1), timeline.events.map { it.pass_number })
        assertEquals(listOf(0L, 1920L, 3840L, 5760L, 7680L, 9600L), timeline.events.map { it.onset_tick })
        assertEquals(11_520L, timeline.total_ticks)

        assertEquals(JumpReason.REPEAT_START, timeline.events[3].jump_reason)
        assertEquals(JumpReason.REPEAT_END, timeline.events[4].jump_reason)
        assertEquals(JumpReason.NORMAL, timeline.events[0].jump_reason)

        // F-02：同一个事件在两遍里是两个线性坐标，不是同一个。
        val firstPass = timeline.events[1]
        val secondPass = timeline.events[3]
        assertEquals(firstPass.note_id, secondPass.note_id)
        assertEquals(firstPass.source_event, secondPass.source_event)
        assertNotEquals(firstPass.linear_index, secondPass.linear_index)
        assertEquals(1, firstPass.pass_number)
        assertEquals(2, secondPass.pass_number)
        // 线性序号不是小节号（A 段第二遍从 16 开始那类错误的直接反例）。
        assertEquals(1, firstPass.score_measure_index)
        assertNotEquals(secondPass.linear_index, secondPass.score_measure_index)
    }

    @Test
    fun oneMeasureRepeatPlaysTheBarAsManyTimesAsDeclared() {
        val score = scoreOf(
            measures = listOf(monophonicMeasure(0, event("m0", measureIndex = 0))),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 0, times = 3)),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 0, 0), timeline.events.map { it.score_measure_index })
        assertEquals(listOf(1, 2, 3), timeline.events.map { it.pass_number })
        assertEquals(listOf(0L, 1920L, 3840L), timeline.events.map { it.onset_tick })
    }

    // ── 2. 反复 + 一二房 ───────────────────────────────────────────────────

    @Test
    fun firstAndSecondEndingsAreChosenByPass() {
        // 常见 MusicXML 形态：反复 0–5，一房 4–5（一房末尾带 :|），二房 6–7 接在后面。
        val score = scoreOf(
            measures = eightBarSkeleton(),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 5, times = 2)),
            voltas = listOf(
                Volta(volta_group_id = "g1", pass_number = 1, from_measure_index = 4, to_measure_index = 5),
                Volta(volta_group_id = "g1", pass_number = 2, from_measure_index = 6, to_measure_index = 7),
            ),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 6, 7), timeline.events.map { it.score_measure_index })
        assertEquals(listOf(1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2), timeline.events.map { it.pass_number })
        assertEquals(12 * 1920L, timeline.total_ticks)

        assertEquals(JumpReason.VOLTA, timeline.events[4].jump_reason)
        assertEquals(JumpReason.VOLTA, timeline.events[5].jump_reason)
        // 第二遍从反复起点重新进入。
        assertEquals(JumpReason.REPEAT_START, timeline.events[6].jump_reason)
        // 第二房虽然只奏一次，但它属于第二遍。
        assertEquals(2, timeline.events[10].pass_number)
        assertEquals(2, timeline.events[11].pass_number)
        assertEquals(JumpReason.VOLTA, timeline.events[10].jump_reason)
    }

    @Test
    fun secondEndingWrittenAfterTheRepeatEndIsStillSelectedByPass() {
        // 另一种记法：反复区间包含两房（0–7），一房 4–5，二房 6–7。
        // 行为必须与上一种记法一致；否则导入器写法一变，播放顺序就变了。
        val score = scoreOf(
            measures = eightBarSkeleton(),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 7, times = 2)),
            voltas = listOf(
                Volta(volta_group_id = "g1", pass_number = 1, from_measure_index = 4, to_measure_index = 5),
                Volta(volta_group_id = "g1", pass_number = 2, from_measure_index = 6, to_measure_index = 7),
            ),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 6, 7), timeline.events.map { it.score_measure_index })
        assertEquals(listOf(1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2), timeline.events.map { it.pass_number })
    }

    // ── 3. D.S. al Coda ────────────────────────────────────────────────────

    @Test
    fun dalSegnoAlCodaJumpsOnSecondPassOnly() {
        val score = scoreOf(
            measures = eightBarSkeleton(),
            jumps = listOf(
                jump(JumpKind.TO_CODA, from = 3, target = 6, coda = 6),
                jump(JumpKind.DS, from = 5, target = 1, coda = 6),
            ),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 1, 2, 3, 6, 7), timeline.events.map { it.score_measure_index })
        assertEquals(listOf(1, 1, 1, 1, 1, 1, 2, 2, 2, 1, 1), timeline.events.map { it.pass_number })
        assertEquals(11 * 1920L, timeline.total_ticks)

        // 第一遍经过 To Coda 不停，否则 D.S. al Coda 会在第一次就跳走。
        assertEquals(JumpReason.NORMAL, timeline.events[3].jump_reason)
        assertEquals(1, timeline.events[3].pass_number)
        // 第二遍同一小节才触发 To Coda；到达 coda 后标 CODA。
        assertEquals(JumpReason.DS, timeline.events[8].jump_reason)
        assertEquals(JumpReason.CODA, timeline.events[9].jump_reason)
        assertEquals(JumpReason.CODA, timeline.events[10].jump_reason)
        // D.S. 之后的再现部整体标 DS。
        assertEquals(listOf(JumpReason.DS, JumpReason.DS), timeline.events.slice(6..7).map { it.jump_reason })

        assertTrue(
            ScoreSemantics.validate(score).none { it.severity == com.guitarscore.contract.IssueSeverity.ERROR },
            "D.S. al Coda 样本不应有 error：${ScoreSemantics.validate(score)}",
        )
    }

    // ── 4. D.C. al Fine ────────────────────────────────────────────────────

    @Test
    fun daCapoAlFineStopsAtTheFineMeasureOnTheReplay() {
        val measures = eightBarSkeleton().take(6)
        val score = scoreOf(
            measures = measures,
            jumps = listOf(jump(JumpKind.DC, from = 5, target = 0, fine = 4)),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 4), timeline.events.map { it.score_measure_index })
        assertEquals(listOf(1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2), timeline.events.map { it.pass_number })
        assertEquals(11 * 1920L, timeline.total_ticks)

        // 第一遍的 Fine 不终止。
        assertEquals(JumpReason.NORMAL, timeline.events[4].jump_reason)
        // 重现部整段标 DC，最后一小节标 FINE 并停止。
        assertEquals(JumpReason.DC, timeline.events[6].jump_reason)
        assertEquals(JumpReason.FINE, timeline.events.last().jump_reason)
        assertEquals(4, timeline.events.last().score_measure_index)
        assertEquals("m4", timeline.events.last().note_id)
    }

    // ── 5. 三声部同时展开 ──────────────────────────────────────────────────

    @Test
    fun threeVoicesShareOnePlaybackSequenceAndOneLinearIndexSpace() {
        val score = scoreOf(
            measures = listOf(threeVoiceBar(0), threeVoiceBar(1)),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 1, times = 2)),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        // 2 小节 × 2 遍 × 3 声部 × 2 音 = 24 个线性事件。
        assertEquals(24, timeline.events.size)
        assertEquals(listOf(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2), timeline.events.map { it.pass_number })

        // 跳转是全局的：每个 (小节, 遍) 下三个声部都齐全，绝不会少一个声部。
        val slots = timeline.events.groupBy { it.score_measure_index to it.pass_number }
        assertEquals(4, slots.size)
        for ((key, slot) in slots) {
            // 每个槽位含两个 onset，各 3 个声部：v0/v1/v2 再 v0/v1/v2。
            assertEquals(listOf(0, 1, 2, 0, 1, 2), slot.sortedBy { it.linear_index }.map { it.voice_index }, "槽位 $key")
        }

        // 线性序号在三声部间一致：同一 (小节,遍) 内先 onset 0 的 v0/v1/v2，再 onset 480 的 v0/v1/v2。
        val ordered = timeline.events
        assertEquals(listOf(0, 1, 2, 0, 1, 2), ordered.slice(0..5).map { it.voice_index })
        assertEquals(listOf(0L, 0L, 0L, 480L, 480L, 480L), ordered.slice(0..5).map { it.onset_tick })

        // 每个声部的线性序号序列：三份长度相同、互不重叠、只差声部偏移。
        val byVoice = timeline.events.groupBy { it.voice_index }
        assertEquals(listOf(0, 3, 6, 9, 12, 15, 18, 21), byVoice.getValue(0).map { it.linear_index })
        assertEquals(listOf(1, 4, 7, 10, 13, 16, 19, 22), byVoice.getValue(1).map { it.linear_index })
        assertEquals(listOf(2, 5, 8, 11, 14, 17, 20, 23), byVoice.getValue(2).map { it.linear_index })

        // 同一小节第二遍的起始时间 = 第一遍结束（1920 tick/小节），三声部完全同步。
        assertEquals(
            listOf(0L, 480L, 1920L, 2400L, 3840L, 4320L, 5760L, 6240L),
            byVoice.getValue(0).map { it.onset_tick },
        )
    }

    @Test
    fun nestedRepeatsExpandTheInnerRepeatOnEveryOuterPass() {
        val score = scoreOf(
            measures = singleVoiceFourBars(),
            repeats = listOf(
                Repeat(from_measure_index = 0, to_measure_index = 3, times = 2),
                Repeat(from_measure_index = 1, to_measure_index = 2, times = 2),
            ),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(
            listOf(0, 1, 2, 1, 2, 3, 0, 1, 2, 1, 2, 3),
            timeline.events.map { it.score_measure_index },
            "内层反复要在外层每一遍里都重新展开",
        )
        val innerFirstPass = timeline.events.filter { it.score_measure_index == 1 }
        assertEquals(4, innerFirstPass.size, "内层反复 2 遍 × 外层 2 遍 = 1 号小节奏 4 次")
        // 嵌套反复下 pass_number 取“该小节第几次奏响”：4 次各不相同，比“内层第 1/2 遍”
        // 更不容易产生歧义（否则两次出现都会是第 1 遍）。
        assertEquals(listOf(1, 2, 3, 4), innerFirstPass.map { it.pass_number })
    }

    @Test
    fun dalCapoAlCodaAlsoUsesToCodaOnlyOnTheReplay() {
        val score = scoreOf(
            measures = eightBarSkeleton(),
            jumps = listOf(
                jump(JumpKind.TO_CODA, from = 3, target = 6, coda = 6),
                jump(JumpKind.DC, from = 5, target = 0, coda = 6),
            ),
        )
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 6, 7), timeline.events.map { it.score_measure_index })
        assertEquals(JumpReason.DC, timeline.events[6].jump_reason)
        assertEquals(JumpReason.CODA, timeline.events[10].jump_reason)
    }

    // ── 6. 死循环防护（H3） ────────────────────────────────────────────────

    @Test
    fun selfReferencingDalSegnoThrowsInsteadOfHanging() {
        val score = scoreOf(
            measures = listOf(monophonicMeasure(0, event("m0", measureIndex = 0))),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 0, times = 2)),
            jumps = listOf(jump(JumpKind.DS, from = 0, target = 0)),
        )

        val error = assertFailsWith<ExpandLoopException> { ScoreSemantics.expand(score) }

        // 上限按事件数算：1 个事件 → 4，不是按小节数（1）也不是按声部数。
        assertEquals(4, error.limit)
        assertEquals(5, error.observed)
        assertEquals(0, error.last_measure_index)
    }

    @Test
    fun loopBetweenEmptyMeasuresStillTerminatesViaTheStepGuard() {
        // 两个空小节 + 指向自己的 D.S.：事件计数永远是 0，只有步数保险能拦住。
        val score = scoreOf(
            measures = listOf(monophonicMeasure(0, duration = 0), monophonicMeasure(1, duration = 0)),
            jumps = listOf(jump(JumpKind.DS, from = 1, target = 0)),
        )
        val error = assertFailsWith<ExpandLoopException> { ScoreSemantics.expand(score) }
        assertEquals(0, error.observed)
        assertTrue(error.limit == 0, "空谱面的 H3 上限是 0（4×0）")
    }

    @Test
    fun expansionExactlyAtTheLimitIsAllowedButOneEventOverThrows() {
        val measures = singleVoiceFourBars()

        // 4 个事件 × 4 遍 = 16 = 4×上限，允许通过。
        val atLimit = scoreOf(
            measures = measures,
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 3, times = 4)),
        )
        val timeline = ScoreSemantics.expand(atLimit)
        assertTimelineInvariants(timeline, atLimit)
        assertEquals(16, timeline.events.size)

        // 5 遍 = 20，第 17 个事件越界。
        val overLimit = scoreOf(
            measures = measures,
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 3, times = 5)),
        )
        val error = assertFailsWith<ExpandLoopException> { ScoreSemantics.expand(overLimit) }
        assertEquals(16, error.limit)
        assertEquals(17, error.observed)
    }

    // ── 7. 延音线 / 连音线（F-03） ────────────────────────────────────────

    @Test
    fun tieAcrossBarlineAndSlurAcrossVoicesStayCorrectlyReferenced() {
        val score = tieAndSlurScore(includeRepeat = true)
        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        // 两遍 × (3 + 1) 个事件。
        assertEquals(8, timeline.events.size)
        assertEquals(listOf(0, 0, 0, 1), timeline.events.slice(0..3).map { it.score_measure_index })

        val tieStart = timeline.events.filter { it.note_id == "tieA" }
        val tieStop = timeline.events.filter { it.note_id == "tieB" }
        assertEquals(2, tieStart.size, "延音起点必须在两遍里各出现一次")
        assertEquals(2, tieStop.size)

        for (start in tieStart) {
            assertEquals("tg1", start.source_event.tie?.tie_group_id)
            assertTrue(start.source_event.tie?.is_tie_start == true)
        }
        for (stop in tieStop) {
            assertEquals("tg1", stop.source_event.tie?.tie_group_id)
            assertTrue(stop.source_event.tie?.is_tie_stop == true)
            assertNull(stop.source_event.right_finger, "延音终点右手必须为空（F-03）")
        }

        // 每一遍内部：延音终点紧接起点之后，时值合并关系成立（第一遍 960+960=1920，第二遍 4800+960=5760）。
        val starts = tieStart.sortedBy { it.linear_index }
        val stops = tieStop.sortedBy { it.linear_index }
        assertEquals(960L, starts[0].onset_tick)
        assertEquals(1920L, stops[0].onset_tick)
        assertEquals(starts[0].onset_tick + starts[0].duration_tick, stops[0].onset_tick)
        assertEquals(4800L, starts[1].onset_tick)
        assertEquals(5760L, stops[1].onset_tick)
        assertEquals(starts[1].onset_tick + starts[1].duration_tick, stops[1].onset_tick)

        // 同一个延音组会随遍数重复出现；靠 linear_index / pass_number 区分，而不是 group id。
        assertEquals(setOf(1, 2), starts.map { it.pass_number }.toSet())
        assertEquals(0, starts[0].source_event.measure_index)
        assertEquals(1, stops[0].source_event.measure_index)

        // 跨声部连音线：两端都在时间轴里，引用、弦号、右手约束都保留。
        val slur = score.slurs.single()
        assertEquals("sl1", slur.slur_id)
        val slurSource = timeline.events.filter { it.note_id == slur.from_note_id }
        val slurTarget = timeline.events.filter { it.note_id == slur.to_note_id }
        assertEquals(2, slurSource.size)
        assertEquals(2, slurTarget.size)
        assertEquals(0, slurSource.first().voice_index, "源音在 0 声部")
        assertEquals(1, slurTarget.first().voice_index, "目标音在 1 声部")
        for (target in slurTarget) {
            assertNull(target.source_event.right_finger, "hammer 目标右手必须为空（F-03）")
            assertEquals(
                slurSource.first().source_event.string_id,
                target.source_event.string_id,
                "hammer 两端必须同弦",
            )
        }
        assertTrue(slurSource.all { "sl1" in it.source_event.slur_ids })
        assertTrue(slurTarget.all { "sl1" in it.source_event.slur_ids })

        assertTrue(
            ScoreSemantics.validate(score).isEmpty(),
            "合法样本不应有问题：${ScoreSemantics.validate(score)}",
        )
    }

    /**
     * `slur_kinds`：连音起点的事件必须带出种类（种类只在 `Score.slurs` 里，不在 Event 上），
     * 终点按契约留空——空 map 的语义是“不是任何连音的起点”。
     */
    @Test
    fun startEventCarriesItsSlurKindAndTargetStaysEmpty() {
        val score = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = QUARTER, midi = 67, slurIds = listOf("sl1")),
                    event("b", 0, onset = QUARTER, duration = QUARTER, midi = 69, slurIds = listOf("sl1")),
                ),
            ),
            slurs = listOf(Slur("sl1", "a", "b", SlurKind.SLIDE)),
        )

        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        val start = timeline.events.single { it.note_id == "a" }
        val target = timeline.events.single { it.note_id == "b" }
        assertEquals(
            mapOf("sl1" to SlurKind.SLIDE),
            start.slur_kinds,
            "起点必须带出真实种类，而不是让消费方一律按 LEGATO 猜",
        )
        assertTrue(target.slur_kinds.isEmpty(), "终点不填种类（契约：空 map 表示不是起点）")
        assertEquals(listOf("sl1"), target.source_event.slur_ids, "终点的“我是终点”仍由 slur_ids 表达")
    }

    /** 反复时同一个 `note_id` 会出现多遍，**每一遍**都要带种类，不能只在第一遍填。 */
    @Test
    fun slurKindsAreFilledOnEveryPassNotJustTheFirst() {
        val score = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = QUARTER, midi = 64, slurIds = listOf("sl1")),
                    event("b", 0, onset = QUARTER, duration = QUARTER, midi = 66, slurIds = listOf("sl1")),
                ),
            ),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 0, times = 2)),
            slurs = listOf(Slur("sl1", "a", "b", SlurKind.PULL_OFF)),
        )

        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        val starts = timeline.events.filter { it.note_id == "a" }
        assertEquals(2, starts.size, "反复两遍 = 两个线性事件")
        assertEquals(listOf(1, 2), starts.map { it.pass_number })
        for (start in starts) {
            assertEquals(
                mapOf("sl1" to SlurKind.PULL_OFF),
                start.slur_kinds,
                "第 ${start.pass_number} 遍的 linear_index=${start.linear_index} 也要带种类",
            )
        }
        assertTrue(
            timeline.events.filter { it.note_id == "b" }.all { it.slur_kinds.isEmpty() },
            "两遍的终点都留空",
        )
    }

    /**
     * 悬挂引用（`slur_ids` 里有、`Score.slurs` 里没有）：没有种类可填，所以不填；
     * 原始 id 仍留在 `source_event.slur_ids` 上，由 `validate` 的 `SLUR_NOT_DECLARED`
     * 报错——不静默丢弃，也不把 id 从事件上抹掉。
     */
    @Test
    fun danglingSlurIdIsLeftUnfilledAndReportedByValidate() {
        val score = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, duration = WHOLE_BAR, midi = 67, slurIds = listOf("ghost")),
                ),
            ),
            slurs = emptyList(),
        )

        val timeline = ScoreSemantics.expand(score)
        assertTimelineInvariants(timeline, score)

        val only = timeline.events.single()
        assertTrue(only.slur_kinds.isEmpty(), "查不到种类的 id 不填")
        assertEquals(listOf("ghost"), only.source_event.slur_ids, "悬挂引用原样保留，不被静默改写")
        assertHasIssue(ScoreSemantics.validate(score), IssueCodes.SLUR_NOT_DECLARED)
    }

    // ── 8. 前置条件与空谱 ─────────────────────────────────────────────────

    @Test
    fun nonContiguousMeasureIndicesAreAPreconditionFailure() {
        val score = scoreOf(listOf(monophonicMeasure(1, event("m1", measureIndex = 1))))
        assertFailsWith<ContractPreconditionException> { ScoreSemantics.expand(score) }
    }

    @Test
    fun eventMeasureIndexMustMatchItsOuterMeasure() {
        val score = scoreOf(listOf(monophonicMeasure(0, event("m0", measureIndex = 3))))
        assertFailsWith<ContractPreconditionException> { ScoreSemantics.expand(score) }
    }

    @Test
    fun emptyScoreExpandsToAnEmptyTimeline() {
        val score = scoreOf(measures = emptyList())
        val timeline = ScoreSemantics.expand(score)
        assertTrue(timeline.events.isEmpty())
        assertTrue(timeline.playback_map.isEmpty())
        assertEquals(0L, timeline.total_ticks)
        assertEquals(7L, timeline.score_revision)
        assertTrue(ScoreSemantics.validate(score).isEmpty())
    }

    // ── 9. D.C./D.S. 之后是否还反复（惯例可配置） ─────────────────────────

    @Test
    fun repeatsAreNotObservedAfterDcByDefaultButOptionCanRestoreThem() {
        val score = scoreOf(
            measures = eightBarSkeleton().take(6),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 1, times = 2)),
            jumps = listOf(jump(JumpKind.DC, from = 5, target = 0, fine = 4)),
        )

        val conventional = ScoreSemantics.expand(score)
        assertTimelineInvariants(conventional, score)
        assertEquals(
            listOf(0, 1, 0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 4),
            conventional.events.map { it.score_measure_index },
            "默认按古典惯例：D.C. 之后不再反复",
        )
        assertEquals(JumpReason.FINE, conventional.events.last().jump_reason)

        val literal = ScoreSemantics.expand(score, ExpansionOptions(repeatsAfterJump = true))
        assertTimelineInvariants(literal, score)
        assertEquals(
            listOf(0, 1, 0, 1, 2, 3, 4, 5, 0, 1, 0, 1, 2, 3, 4),
            literal.events.map { it.score_measure_index },
            "打开选项后：D.C. 之后仍按反复记号反复",
        )
    }

    // ── 工厂 ──────────────────────────────────────────────────────────────

    private fun threeVoiceBar(measureIndex: Int): Measure = measureOf(
        measureIndex,
        listOf(
            listOf(
                event("m${measureIndex}v0a", measureIndex, voiceIndex = 0, onset = 0, duration = QUARTER, midi = 64),
                event("m${measureIndex}v0b", measureIndex, voiceIndex = 0, onset = QUARTER, duration = QUARTER, midi = 65),
            ),
            listOf(
                event("m${measureIndex}v1a", measureIndex, voiceIndex = 1, onset = 0, duration = QUARTER, midi = 60),
                event("m${measureIndex}v1b", measureIndex, voiceIndex = 1, onset = QUARTER, duration = QUARTER, midi = 62),
            ),
            listOf(
                event("m${measureIndex}v2a", measureIndex, voiceIndex = 2, onset = 0, duration = QUARTER, midi = 52),
                event("m${measureIndex}v2b", measureIndex, voiceIndex = 2, onset = QUARTER, duration = QUARTER, midi = 53),
            ),
        ),
    )

    private fun tieAndSlurScore(includeRepeat: Boolean): com.guitarscore.contract.Score {
        val first = measureOf(
            0,
            listOf(
                listOf(
                    event(
                        "lead",
                        measureIndex = 0,
                        voiceIndex = 0,
                        onset = 0,
                        duration = EIGHTH * 4,
                        midi = 67,
                        stringId = 2,
                        fret = 3,
                        rightFinger = "i",
                        slurIds = listOf("sl1"),
                    ),
                    event(
                        "tieA",
                        measureIndex = 0,
                        voiceIndex = 0,
                        onset = QUARTER * 2,
                        duration = QUARTER * 2,
                        midi = 64,
                        tie = tie(isStart = true, isStop = false, groupId = "tg1"),
                        stringId = 1,
                        fret = 0,
                        leftFinger = 1,
                        rightFinger = "p",
                    ),
                ),
                listOf(
                    event(
                        "slash",
                        measureIndex = 0,
                        voiceIndex = 1,
                        onset = QUARTER * 2,
                        duration = QUARTER * 2,
                        midi = 69,
                        stringId = 2,
                        fret = 5,
                        leftFinger = 3,
                        slurIds = listOf("sl1"),
                    ),
                ),
            ),
        )
        val second = measureOf(
            1,
            listOf(
                listOf(
                    event(
                        "tieB",
                        measureIndex = 1,
                        duration = WHOLE_BAR,
                        midi = 64,
                        tie = tie(isStart = false, isStop = true, groupId = "tg1"),
                        stringId = 1,
                        fret = 0,
                        leftFinger = 1,
                    ),
                ),
            ),
        )
        return scoreOf(
            measures = listOf(first, second),
            repeats = if (includeRepeat) {
                listOf(Repeat(from_measure_index = 0, to_measure_index = 1, times = 2))
            } else {
                emptyList()
            },
            slurs = listOf(Slur("sl1", "lead", "slash", SlurKind.HAMMER_ON)),
        )
    }
}
