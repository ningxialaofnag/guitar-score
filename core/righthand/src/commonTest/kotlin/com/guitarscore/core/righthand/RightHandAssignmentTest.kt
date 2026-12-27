package com.guitarscore.core.righthand

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 右手分配的行为测试（T-0204）。
 *
 * 每个用例都对着一条演奏法依据，并且**尽量把结论写成性质而不是写死某根手指**——
 * 例如「同一根弦上连续两音不许同指连击」，而不是「第二个音必须是 m」：不同演奏家
 * 对具体手指有偏好，写死会把个人习惯固化成正确性。
 *
 * 需要写死的地方只有几处，且都有硬依据：
 * - 和弦里 i/m/a 不得重复（契约 H12）；
 * - 低音弦（4–6）以 p 为主（古典吉他右手分工的共识）；
 * - 轮指走 a-m-i 循环（轮指的定义）。
 */
class RightHandAssignmentTest {

    private fun RightHandSolution.fingers(): List<String> = Fixtures.fingerSequence(this)

    // ── 音阶 ──────────────────────────────────────────────────────────────

    @Test
    fun singleStringScaleAlternatesInsteadOfRepeatingOneFinger() {
        // 3 弦上的 G A B C（0/2/4/5 品），慢速（无轮指）。
        val input = Fixtures.input(
            Fixtures.sequence(3 to 0, 3 to 2, 3 to 4, 3 to 5, stepMs = 400.0),
        )
        val solution = Fixtures.assigner().assign(input)

        assertEquals(listOf("i", "m", "i", "m"), solution.fingers(), "3 弦音阶应当 i-m 交替")
        assertEquals(0, solution.stats.sameFingerRepeatCount, "同一根弦上不许同指连击")
        assertTrue(solution.violations.isEmpty(), "不应有违规：${solution.violations}")
    }

    @Test
    fun crossStringScaleUsesTheBasicDivisionOfLabour() {
        // C 大调音阶的一段：5 弦 3 品 → 4 弦 2 品 → 3 弦 0 品 → 2 弦 1 品 → 1 弦 0 品
        val input = Fixtures.input(
            Fixtures.sequence(5 to 3, 4 to 2, 3 to 0, 2 to 1, 1 to 0, stepMs = 400.0),
        )
        val solution = Fixtures.assigner().assign(input)
        val fingers = solution.fingers()

        assertEquals("p", fingers[0], "5 弦低音必须由 p 承担")
        assertEquals("p", fingers[1], "4 弦低音必须由 p 承担")
        assertEquals("i", fingers[2], "3 弦用 i")
        assertEquals("m", fingers[3], "2 弦用 m")
        assertEquals("a", fingers[4], "1 弦用 a")
        assertEquals(1.0, solution.stats.bassThumbRatio, "低音弦 100% 由拇指承担")
    }

    // ── 交替与同音重复 ────────────────────────────────────────────────────

    @Test
    fun fastRepeatedNoteAlternates() {
        // 1 弦空弦 E4，每 250 ms 一次（120 BPM 的八分），反复 4 次。
        val input = Fixtures.input(
            Fixtures.sequence(1 to 0, 1 to 0, 1 to 0, 1 to 0, stepMs = 250.0),
        )
        val solution = Fixtures.assigner().assign(input)
        val fingers = solution.fingers()

        assertEquals(4, fingers.size)
        for (index in 1 until fingers.size) {
            assertTrue(
                fingers[index] != fingers[index - 1],
                "同一根弦上的重复音必须换指（同音重复允许，但交替更省）：$fingers",
            )
        }
        assertEquals(0, solution.stats.sameFingerRepeatCount)
        assertEquals(0, solution.tremoloSegments.size, "八分重复不是轮指")
    }

    @Test
    fun samePitchRepeatIsPermittedButNeverPreferred() {
        val input = Fixtures.input(Fixtures.sequence(2 to 0, 2 to 0, stepMs = 800.0))
        val solution = Fixtures.assigner().assign(input)
        val fingers = solution.fingers()
        assertEquals(2, fingers.size)
        assertTrue(fingers[0] != fingers[1], "同音重复允许，但交替代价更低，应当换指：$fingers")
    }

    @Test
    fun bassOstinatoKeepsTheThumb() {
        // 5 弦空弦 A2 连续 4 次，慢速：拇指连击低音是标准手法，不应为了交替改成 i。
        val input = Fixtures.input(
            Fixtures.sequence(5 to 0, 5 to 0, 5 to 0, 5 to 0, stepMs = 500.0),
        )
        val solution = Fixtures.assigner().assign(input)
        val fingers = solution.fingers()

        assertTrue(fingers.all { it == "p" }, "低音持续音应当一直用 p：$fingers")
        assertEquals(3, solution.stats.sameFingerRepeatCount, "拇指低音连击是允许的")
    }

    @Test
    fun movingLineOnOneFreeStringDoesNotUseTheSameFingerTwice() {
        // 自由指（i/m/a）在同一根弦上换音高：必须换指，否则就是连击。
        val input = Fixtures.input(Fixtures.sequence(3 to 0, 3 to 2, 3 to 4, stepMs = 300.0))
        val solution = Fixtures.assigner().assign(input)
        val fingers = solution.fingers()
        for (index in 1 until fingers.size) {
            assertTrue(fingers[index] != fingers[index - 1], "同弦换音高必须换指：$fingers")
        }
    }

    @Test
    fun movingBassLineMayStayOnTheThumb() {
        // 拇指在低音弦上走音高（4 弦 2 品 → 4 品）是标准手法：低音线条本来就归 p。
        // 这与「自由指不许连击」不矛盾——拇指是独立机构，古典吉他低音线用 p 连奏。
        val input = Fixtures.input(Fixtures.sequence(4 to 2, 4 to 4, stepMs = 300.0))
        val solution = Fixtures.assigner().assign(input)
        assertTrue(
            solution.fingers().all { it == "p" },
            "低音弦上的走音应当继续用 p：${solution.fingers()}",
        )
    }

    // ── 轮指 ──────────────────────────────────────────────────────────────

    @Test
    fun tremoloPassageBecomesAnAmICycle() {
        // 1 弦空弦 E4，每 125 ms 一次（120 BPM 的十六分），反复 6 次。
        val strokes = (0 until 6).map { index ->
            Fixtures.stroke(onsetMs = index * 125.0, string = 1, fret = 0, durationMs = 120.0)
        }
        val solution = Fixtures.assigner().assign(Fixtures.input(strokes))

        assertEquals(1, solution.tremoloSegments.size, "应当识别出一段轮指")
        val segment = solution.tremoloSegments.first()
        assertEquals(6, segment.repeatCount)
        assertEquals(1, segment.melodyString)
        assertEquals(
            listOf(RightHandFinger.A, RightHandFinger.M, RightHandFinger.I),
            segment.cycle,
        )
        assertEquals(listOf("a", "m", "i", "a", "m", "i"), solution.fingers(), "轮指必须是 a-m-i 循环")
    }

    @Test
    fun tremoloWithBassOnTheBeatKeepsTheCycleAcrossTheBassStroke() {
        // 真正的轮指织体：拍点低音（p）+ 旋律弦 a-m-i，一拍四个十六分。
        val strokes = ArrayList<RightHandStroke>()
        for (beat in 0 until 2) {
            val base = beat * 500.0
            strokes += Fixtures.stroke(base, 6, 0, durationMs = 450.0) // 低音
            strokes += Fixtures.stroke(base + 125.0, 1, 0, durationMs = 120.0)
            strokes += Fixtures.stroke(base + 250.0, 1, 0, durationMs = 120.0)
            strokes += Fixtures.stroke(base + 375.0, 1, 0, durationMs = 120.0)
        }
        val solution = Fixtures.assigner().assign(Fixtures.input(strokes))

        assertTrue(solution.tremoloSegments.isNotEmpty(), "拍点低音 + 同音反复应当被识别成轮指")
        val melody = solution.strokes.filter { it.fingers.size == 1 && it.strokeIndex % 4 != 0 }
            .map { it.fingers.values.first().wire }
        assertEquals(6, melody.size)
        assertEquals(
            listOf("a", "m", "i", "a", "m", "i"),
            melody,
            "低音插在旋律音之间也不能打乱 a-m-i 的相位",
        )
        val bass = solution.strokes.filter { it.strokeIndex % 4 == 0 }
            .map { it.fingers.values.first().wire }
        assertTrue(bass.all { it == "p" }, "拍点低音必须由 p 承担：$bass")
    }

    // ── 和弦 ──────────────────────────────────────────────────────────────

    @Test
    fun threeNoteChordUsesPmAWhenTheBassIsOnStringFour() {
        // 4 弦 + 2 弦 + 1 弦：p 弹低音，m 弹 2 弦，a 弹 1 弦——最常用的三音手型。
        val input = Fixtures.input(listOf(Fixtures.chord(0.0, 4 to 0, 2 to 0, 1 to 0)))
        val solution = Fixtures.assigner().assign(input)
        assertEquals(listOf("p", "m", "a"), solution.fingers(), "4+2+1 的三音手型应当是 p-m-a")
    }

    @Test
    fun fourNoteChordNeverRepeatsFreeFingers() {
        val input = Fixtures.input(listOf(Fixtures.chord(0.0, 6 to 0, 4 to 0, 3 to 0, 2 to 0)))
        val solution = Fixtures.assigner().assign(input)
        val free = solution.assignments.mapNotNull { it.finger }.filter { !it.isThumb }
        assertEquals(free.size, free.toSet().size, "同一和弦内 i/m/a 不得重复（契约 H12）：$free")
        assertEquals(4, solution.assignments.size)
        assertTrue(solution.violations.isEmpty(), "不应有违规：${solution.violations}")
    }

    @Test
    fun twoBassNotesCanBothUseTheThumbWhenAdjacent() {
        // 6 弦 + 5 弦（相邻）：拇指扫过两根低音弦是真实手法，比 6-p + 5-i 更省。
        val input = Fixtures.input(listOf(Fixtures.chord(0.0, 6 to 0, 5 to 0, 2 to 0, 1 to 0)))
        val solution = Fixtures.assigner().assign(input)
        val fingers = solution.assignments.mapNotNull { it.wire }
        assertEquals(2, fingers.count { it == "p" }, "相邻双低音应当由拇指扫过：$fingers")
    }

    @Test
    fun chordOnTrebleStringsUsesFreeFingersOnly() {
        // 3+2+1 的三音和弦：i-m-a，没有低音，不应该拉 p 上来。
        val input = Fixtures.input(listOf(Fixtures.chord(0.0, 3 to 0, 2 to 0, 1 to 0)))
        val solution = Fixtures.assigner().assign(input)
        assertEquals(listOf("i", "m", "a"), solution.fingers())
    }

    // ── 确定性与可复现 ────────────────────────────────────────────────────

    @Test
    fun assignmentIsDeterministic() {
        val strokes = Fixtures.sequence(
            5 to 3, 4 to 2, 3 to 0, 2 to 1, 1 to 0, 1 to 0, 2 to 1, 3 to 0,
            stepMs = 250.0,
        )
        val first = Fixtures.assigner().assign(Fixtures.input(strokes))
        val second = Fixtures.assigner().assign(Fixtures.input(strokes))
        assertEquals(
            first.assignments.map { it.wire },
            second.assignments.map { it.wire },
            "同输入必须同输出（契约幂等）",
        )
        assertEquals(first.totalCost, second.totalCost, 1e-12)
    }

    @Test
    fun everyStrokeHasAnExplanationAndARecomputableCost() {
        val input = Fixtures.input(Fixtures.sequence(3 to 0, 3 to 2, 3 to 4, stepMs = 300.0))
        val solution = Fixtures.assigner().assign(input)
        val weights = RightHandWeights.default()
        for (stroke in solution.strokes) {
            assertTrue(stroke.explanation.isNotBlank(), "每个事件都要有人话解释")
            assertEquals(
                stroke.cost.weighted(weights),
                stroke.costTotal,
                1e-9,
                "costTotal 必须等于六项加权和（可复算）",
            )
        }
        val total = solution.strokes.sumOf { it.costTotal }
        assertEquals(total, solution.totalCost, 1e-9, "全曲总代价必须是逐事件代价之和")
        assertTrue(
            solution.strokes.any { it.cost.details.isNotEmpty() },
            "跨事件代价必须留下可解释明细",
        )
    }

    /** 只给基础分工权重时，结果应当退化成「弦号 → 手指」的固定映射。 */
    @Test
    fun affinityOnlyWeightsDegradeToTheFixedMapping() {
        val input = Fixtures.input(
            Fixtures.sequence(3 to 0, 3 to 2, 3 to 4, 2 to 1, 1 to 0, stepMs = 250.0),
        )
        val solution = Fixtures.assigner(weights = RightHandWeights.affinityOnly()).assign(input)
        assertEquals(
            listOf("i", "i", "i", "m", "a"),
            solution.fingers(),
            "纯分工权重下会退化成固定映射（这正是本卡要修的问题）",
        )
    }
}
