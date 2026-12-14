package com.guitarscore.core.fingering

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning
import com.guitarscore.core.theory.FretboardTable
import com.guitarscore.core.theory.GuitarTunings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * T-0104 单音候选枚举测试。
 *
 * 覆盖任务卡的六条验收：
 * 1. 40..83 每个 MIDI 至少一个按法，域外/不可达确实为空；
 * 2. 与 [FretboardTable] **双向**一致（枚举 → 表、表 → 枚举、总数相等）；
 * 3. 同弦冲突检测（在 [ChordConstraintsTest] 里）；
 * 4. 伸展跨度（在 [ChordConstraintsTest] 里）；
 * 5. 空弦识别；
 * 6. 手指/横按/朴素代价的规则与边界。
 *
 * 期望值不是「跑出来再抄」：C4/E4/A2 等音的位置是按标准定弦 40/45/50/55/59/64 加
 * 品位手算的；代价用 [NaiveFingeringCost] 公式手算后写成常数，防止实现与断言一起错。
 */
class FretCandidateEnumeratorTest {

    private val table = FretboardTable.standard
    private val enumerator = FretCandidateEnumerator()

    // ── 1. 可达性：40..83 全覆盖，域外/不可达为空 ──────────────────────────

    @Test
    fun everyMidiInClassicalRangeHasAtLeastOneCandidate() {
        for (midi in 40..83) {
            val candidates = enumerator.enumerate(midi)
            assertTrue(
                candidates.isNotEmpty(),
                "MIDI $midi（${Pitch(midi).fullName}）在标准定弦 + 古典音域下必须至少有一个按法",
            )
            assertTrue(enumerator.isReachable(midi), "isReachable($midi) 应与枚举结果一致")
            assertNull(enumerator.unreachableReason(midi), "可达音不应有不可达原因：$midi")
        }
    }

    @Test
    fun everyMidiOutsideClassicalRangeIsEmptyAndHasUnreachableReason() {
        // 指板表本身覆盖 40..83；域外音直接为空。
        for (midi in 0..127) {
            if (midi in 40..83) continue
            val candidates = enumerator.enumerate(midi)
            assertTrue(candidates.isEmpty(), "MIDI $midi 在古典音域 40..83 之外，必须枚举为空")
            assertNotNullMessage(enumerator.unreachableReason(midi), midi)
        }
        // 明确写出边界。
        assertTrue(enumerator.enumerate(39).isEmpty())
        assertTrue(enumerator.enumerate(84).isEmpty())
        assertTrue(enumerator.enumerate(0).isEmpty())
        assertTrue(enumerator.enumerate(127).isEmpty())
        assertTrue(enumerator.unreachableReason(39)!!.contains("低于"))
        assertTrue(enumerator.unreachableReason(84)!!.contains("高于"))
    }

    private fun assertNotNullMessage(reason: String?, midi: Int) {
        assertTrue(reason != null && reason.isNotBlank(), "MIDI $midi 不可达时必须给出原因")
    }

    @Test
    fun invalidMidiIsRejectedNotSilentlyClamped() {
        assertFailsWith<IllegalArgumentException> { enumerator.enumerate(-1) }
        assertFailsWith<IllegalArgumentException> { enumerator.enumerate(128) }
        assertFailsWith<IllegalArgumentException> { enumerator.isReachable(128) }
        assertFailsWith<IllegalArgumentException> { enumerator.unreachableReason(-1) }
    }

    // ── 2. 枚举规则：同音多弦、精确期望值 ───────────────────────────────────

    @Test
    fun c4HasExactlyFourPositionsOnStandardTuning() {
        // C4 = 60：2 弦 1 品、3 弦 5 品、4 弦 10 品、5 弦 15 品。
        assertEquals(
            listOf(2 to 1, 3 to 5, 4 to 10, 5 to 15),
            enumerator.enumerate(60).positions(),
        )
        assertEquals("C4", enumerator.enumerate(60).first().pitchName)
        // Pitch 重载与 Int 重载必须完全等价。
        assertEquals(enumerator.enumerate(60), enumerator.enumerate(Pitch(60)))
    }

    @Test
    fun e4SpansFiveStringsIncludingOpenFirstString() {
        // E4 = 64：1 弦空弦、2 弦 5 品、3 弦 9 品、4 弦 14 品、5 弦 19 品。
        assertEquals(
            listOf(1 to 0, 2 to 5, 3 to 9, 4 to 14, 5 to 19),
            enumerator.enumerate(64).positions(),
        )
    }

    @Test
    fun boundariesHaveExactlyOnePosition() {
        // 最低音 E2(40) 只在 6 弦空弦；最高音 B5(83) 只在 1 弦 19 品。
        assertEquals(listOf(6 to 0), enumerator.enumerate(40).positions())
        assertEquals(listOf(1 to 19), enumerator.enumerate(83).positions())
    }

    @Test
    fun defaultConstructorSharesProcessWideStandardFretboard() {
        assertSame(FretboardTable.standard, FretCandidateEnumerator().table)
        // 按 Tuning 构造时，标准定弦也复用共享表，避免重复构建 120 个位置。
        assertSame(FretboardTable.standard, FretCandidateEnumerator(Tuning.Standard).table)
    }

    @Test
    fun tuningConstructorMatchesExplicitFretboardConstructor() {
        val byTuning = FretCandidateEnumerator(GuitarTunings.dropD)
        val byTable = FretCandidateEnumerator(FretboardTable(GuitarTunings.dropD))
        assertEquals(byTable.tuning, byTuning.tuning)
        for (midi in 0..127) {
            assertEquals(byTable.enumerate(midi), byTuning.enumerate(midi), "MIDI $midi")
        }
    }

    @Test
    fun everyPitchOnEachStringAppearsExactlyOncePerString() {
        // 同一根弦上，一个音高只能出现一次：120 个 (弦,品) 位置 → 每弦 20 个音各一次。
        for (stringNumber in 1..6) {
            for (fret in 0..FretboardTable.MAX_FRET) {
                val candidate = enumerator.requireCandidate(stringNumber, fret)
                val sameString = enumerator.enumerate(candidate.midi)
                    .filter { it.stringNumber == stringNumber }
                assertEquals(
                    1,
                    sameString.size,
                    "弦 $stringNumber 的 MIDI ${candidate.midi} 应恰好有一个按法",
                )
                assertEquals(fret, sameString.single().fret)
            }
        }
    }

    // ── 3. 与指板表双向一致 ────────────────────────────────────────────────

    @Test
    fun enumerationAndFretboardTableAgreeInBothDirections() {
        // 方向 A：枚举结果里的每个位置，都能在指板表里查到相同 MIDI。
        for (midi in 40..83) {
            for (candidate in enumerator.enumerate(midi)) {
                val position = table.position(candidate.stringNumber, candidate.fret)
                assertEquals(midi, position.midi, "枚举出的位置与指板表 MIDI 不一致：$candidate")
                assertEquals(position, candidate.position, "候选必须忠实持有指板表位置")
            }
        }

        // 方向 B：指板表里的每个位置，都能在枚举结果里找到（标准定弦 120 个全在 40..83）。
        var seen = 0
        for (position in table.positions) {
            val candidate = assertNotNull(
                enumerator.candidateAt(position.stringNumber, position.fret),
                "指板表位置 ${position.stringNumber}/$position.fret 反查不到候选",
            )
            assertEquals(position, candidate.position)
            assertTrue(
                candidate in enumerator.enumerate(position.midi),
                "反查候选必须出现在 enumerate(${position.midi}) 里",
            )
            seen++
        }
        assertEquals(120, seen, "标准定弦应恰好 120 个位置")

        // 总数也必须一致，防止「每边都少一个」的假一致。
        val enumeratedTotal = (40..83).sumOf { enumerator.enumerate(it).size }
        assertEquals(table.positions.size, enumeratedTotal)
        assertEquals(120, enumerator.allCandidates.size)
        // 集合层面也完全相同：没有漏、没有多、没有坐标被悄悄改掉。
        assertEquals(table.positions.toSet(), enumerator.allCandidates.map { it.position }.toSet())
    }

    @Test
    fun uniquePositionsPerPitchAndNoDuplicates() {
        for (midi in 40..83) {
            val candidates = enumerator.enumerate(midi)
            val keys = candidates.map { it.stringNumber to it.fret }
            assertEquals(keys.size, keys.distinct().size, "MIDI $midi 出现重复位置：$keys")
            assertEquals(
                candidates.map { it.stringNumber }.sorted(),
                candidates.map { it.stringNumber },
                "候选顺序必须按弦号升序：$keys",
            )
        }
    }

    @Test
    fun alternateTuningIsFilteredByProductRangeButWideningRestoresTableCoverage() {
        // Drop D：6 弦空弦 D2=38、1 品 D#2=39，指板表有，但默认古典音域 40..83 不含。
        val dropD = FretCandidateEnumerator.forTuning(GuitarTunings.dropD)
        assertTrue(dropD.enumerate(38).isEmpty(), "默认音域下 D2(38) 应不可达")
        assertTrue(dropD.enumerate(39).isEmpty(), "默认音域下 D#2(39) 应不可达")
        assertTrue(dropD.unreachableReason(38)!!.contains("低于"))

        // 显式放宽音域后，38/39 恢复，且总数与指板表一致。
        val wide = FretCandidateEnumerator.forTuning(
            GuitarTunings.dropD,
            playableRange = PlayablePitchRange(38, 83),
        )
        assertEquals(listOf(6 to 0), wide.enumerate(38).positions())
        assertEquals(listOf(6 to 1), wide.enumerate(39).positions())
        assertEquals(120, wide.allCandidates.size)

        // 放宽后仍与指板表双向一致。
        val dropDTable = FretboardTable(GuitarTunings.dropD)
        for (midi in 38..83) {
            assertEquals(
                dropDTable.positionsFor(midi).map { it.stringNumber to it.fret },
                wide.enumerate(midi).positions(),
                "Drop D 放宽音域后 MIDI $midi 与指板表不一致",
            )
        }
    }

    @Test
    fun dadgadGapIsReportedAsUnreachableWithinRange() {
        // DADGAD 的 1 弦降到 D4，最高音变成 81；81..83 在默认音域内但指板不可达。
        val dadgad = FretCandidateEnumerator.forTuning(GuitarTunings.dadgad)
        for (midi in 82..83) {
            assertTrue(dadgad.enumerate(midi).isEmpty(), "DADGAD 上 MIDI $midi 应不可达")
            assertNotNull(dadgad.unreachableReason(midi))
            assertFalse(dadgad.isReachable(midi))
        }
    }

    // ── 4. 空弦识别 ────────────────────────────────────────────────────────

    @Test
    fun fretZeroIsOpenStringAndHasNoLeftFinger() {
        for (stringNumber in 1..6) {
            val candidate = enumerator.requireCandidate(stringNumber, 0)
            assertTrue(candidate.isOpen, "弦 $stringNumber 0 品必须是空弦")
            assertNull(candidate.leftFinger, "空弦不得有左手手指")
            assertFalse(candidate.isBarreCandidate, "空弦不可能是横按候选")
            assertEquals(0, candidate.fret)
        }

        // 标准定弦的 6 个空弦音高，每个都恰好有一个空弦候选。
        val openMidis = listOf(64, 59, 55, 50, 45, 40)
        for (midi in openMidis) {
            val opens = enumerator.enumerate(midi).filter { it.isOpen }
            assertEquals(1, opens.size, "MIDI $midi 应只有一个空弦候选")
        }

        // 非空弦一律有手指。
        for (midi in 40..83) {
            for (candidate in enumerator.enumerate(midi)) {
                if (!candidate.isOpen) assertNotNull(candidate.leftFinger)
            }
        }
    }

    // ── 5. 手指初判 / 横按标记 / 朴素代价 ──────────────────────────────────

    @Test
    fun naturalFingerFollowsDocumentedFirstPositionRule() {
        assertEquals(null, LeftFinger.naturalForSingleNote(0))
        assertEquals(LeftFinger.INDEX, LeftFinger.naturalForSingleNote(1))
        assertEquals(LeftFinger.MIDDLE, LeftFinger.naturalForSingleNote(2))
        assertEquals(LeftFinger.RING, LeftFinger.naturalForSingleNote(3))
        assertEquals(LeftFinger.PINKY, LeftFinger.naturalForSingleNote(4))
        // 5 品及以上：单音没有手型上下文，初判为「把位 = 该品，用食指」。
        assertEquals(LeftFinger.INDEX, LeftFinger.naturalForSingleNote(5))
        assertEquals(LeftFinger.INDEX, LeftFinger.naturalForSingleNote(19))

        assertEquals(1, enumerator.requireCandidate(2, 1).leftFinger?.number)
        assertEquals(3, enumerator.requireCandidate(2, 3).leftFinger?.number)
        assertEquals(4, enumerator.requireCandidate(2, 4).leftFinger?.number)
        assertEquals(1, enumerator.requireCandidate(2, 5).leftFinger?.number)
    }

    @Test
    fun fingerNumberMappingAndOutOfRange() {
        assertEquals(1, LeftFinger.INDEX.number)
        assertEquals(4, LeftFinger.PINKY.number)
        assertEquals(LeftFinger.RING, LeftFinger.ofNumber(3))
        assertFailsWith<IllegalArgumentException> { LeftFinger.ofNumber(0) }
        assertFailsWith<IllegalArgumentException> { LeftFinger.ofNumber(5) }
        assertFailsWith<IllegalArgumentException> { LeftFinger.naturalForSingleNote(20) }
    }

    @Test
    fun barreCandidateIsFretOneToTwelveOnly() {
        assertFalse(enumerator.requireCandidate(1, 0).isBarreCandidate)
        assertTrue(enumerator.requireCandidate(1, 1).isBarreCandidate)
        assertTrue(enumerator.requireCandidate(1, 12).isBarreCandidate)
        assertFalse(enumerator.requireCandidate(1, 13).isBarreCandidate)
        assertFalse(enumerator.requireCandidate(1, 19).isBarreCandidate)
        // 阈值可配置：0 表示关闭横按候选标记。
        val noBarre = FretCandidateEnumerator(barreCandidateMaxFret = 0)
        assertTrue((0..19).all { !noBarre.requireCandidate(1, it).isBarreCandidate })
    }

    @Test
    fun naiveCostMatchesDocumentedFormulaExactly() {
        assertEquals(0, NaiveFingeringCost.milliOf(1, 0))
        assertEquals(250, NaiveFingeringCost.milliOf(6, 0))
        assertEquals(170, NaiveFingeringCost.milliOf(2, 1))
        assertEquals(300, NaiveFingeringCost.milliOf(3, 5))
        assertEquals(450, NaiveFingeringCost.milliOf(4, 10))
        assertEquals(600, NaiveFingeringCost.milliOf(5, 15))
        assertEquals(730, NaiveFingeringCost.milliOf(6, 19))
        assertEquals(NaiveFingeringCost.MAX_MILLI, NaiveFingeringCost.milliOf(6, 19))

        assertEquals(0.0, enumerator.requireCandidate(1, 0).naiveCost)
        assertEquals(0.17, enumerator.requireCandidate(2, 1).naiveCost)
        assertEquals(0.25, enumerator.requireCandidate(2, 5).naiveCost)
        assertEquals(0.48, enumerator.requireCandidate(1, 19).naiveCost)
        assertEquals(0.73, enumerator.requireCandidate(6, 19).naiveCost)
        assertEquals(
            enumerator.requireCandidate(3, 5).naiveCost,
            enumerator.requireCandidate(3, 5).baseCost,
        )
    }

    @Test
    fun naiveCostIsStrictlyMonotoneAsDocumented() {
        // 同弦：品位越高越贵。
        for (stringNumber in 1..6) {
            for (fret in 1..FretboardTable.MAX_FRET) {
                assertTrue(
                    NaiveFingeringCost.of(stringNumber, fret) >
                        NaiveFingeringCost.of(stringNumber, fret - 1),
                    "弦 $stringNumber：$fret 品应比 ${fret - 1} 品贵",
                )
            }
        }
        // 同品：弦号越大（越低音）越贵。
        for (fret in 0..FretboardTable.MAX_FRET) {
            for (stringNumber in 2..6) {
                assertTrue(
                    NaiveFingeringCost.of(stringNumber, fret) >
                        NaiveFingeringCost.of(stringNumber - 1, fret),
                    "弦 $stringNumber 在 $fret 品应比弦 ${stringNumber - 1} 贵",
                )
            }
        }
        // 同一音高：空弦候选严格最便宜。
        for (midi in 40..83) {
            val candidates = enumerator.enumerate(midi)
            val open = candidates.filter { it.isOpen }
            if (open.isEmpty()) continue
            assertEquals(1, open.size)
            val openCost = open.single().naiveCost
            assertTrue(
                candidates.filterNot { it.isOpen }.all { it.naiveCost > openCost },
                "MIDI $midi 的空弦代价 $openCost 应严格低于所有按弦候选",
            )
        }
    }

    @Test
    fun costRejectsOutOfRangeCoordinates() {
        assertFailsWith<IllegalArgumentException> { NaiveFingeringCost.of(0, 0) }
        assertFailsWith<IllegalArgumentException> { NaiveFingeringCost.of(7, 0) }
        assertFailsWith<IllegalArgumentException> { NaiveFingeringCost.of(1, -1) }
        assertFailsWith<IllegalArgumentException> { NaiveFingeringCost.of(1, 20) }
    }

    // ── 6. 值对象不变式与构造参数 ──────────────────────────────────────────

    @Test
    fun candidateRejectsInconsistentStates() {
        val open = table.position(1, 0)
        val stopped = table.position(2, 5)

        assertFailsWith<IllegalArgumentException> {
            FretCandidate(open, LeftFinger.INDEX, false, 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            FretCandidate(stopped, null, false, 0.25)
        }
        assertFailsWith<IllegalArgumentException> {
            FretCandidate(open, null, true, 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            FretCandidate(stopped, LeftFinger.MIDDLE, false, -0.01)
        }
        assertFailsWith<IllegalArgumentException> {
            FretCandidate(stopped, LeftFinger.MIDDLE, false, Double.NaN)
        }
    }

    @Test
    fun enumeratorValidatesConstructorArguments() {
        assertFailsWith<IllegalArgumentException> { FretCandidateEnumerator(barreCandidateMaxFret = 20) }
        assertFailsWith<IllegalArgumentException> { FretCandidateEnumerator(barreCandidateMaxFret = -1) }
        assertFailsWith<IllegalArgumentException> { PlayablePitchRange(84, 83) }
        assertFailsWith<IllegalArgumentException> { PlayablePitchRange(-1, 83) }
        assertFailsWith<IllegalArgumentException> { PlayablePitchRange(40, 128) }
        assertFailsWith<IllegalArgumentException> { FretCandidate.at(table.position(1, 1), 20) }
    }

    @Test
    fun candidateAtValidatesCoordinatesAndRespectsRange() {
        assertFailsWith<IllegalArgumentException> { enumerator.candidateAt(0, 0) }
        assertFailsWith<IllegalArgumentException> { enumerator.candidateAt(7, 0) }
        assertFailsWith<IllegalArgumentException> { enumerator.candidateAt(1, 20) }
        assertFalse(enumerator.requireCandidate(1, 0).isBarreCandidate)
        // 40 是音域下界；Drop D 的 38 在默认枚举器里反查为 null（位置存在但产品音域不含）。
        val dropD = FretCandidateEnumerator.forTuning(GuitarTunings.dropD)
        assertNull(dropD.candidateAt(6, 0)) // 38 在指板表上存在，但默认音域 40..83 不含
        assertNotNull(dropD.candidateAt(6, 2)) // 38 + 2 = 40，音域下界上
    }
}
