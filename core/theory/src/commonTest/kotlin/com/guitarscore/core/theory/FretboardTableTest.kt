package com.guitarscore.core.theory

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0002 指板表测试。
 *
 * 关键点：120 位不是抽查——[all120StandardPositionsHaveExactMidiAndSharpName]
 * 用一张**手写的 120 行期望表**逐点断言 MIDI 与音名；其余用例分别验证空弦、
 * 12 品八度、逐品半音、跨弦同音、升号拼写、越界与不可达、capo、特殊调弦。
 */
class FretboardTableTest {

    private val table = FretboardTable(Tuning.Standard)

    private data class Expected(val midi: Int, val name: String)

    /**
     * 标准定弦的手写期望表，键为弦号（1 = 最细 E4，6 = 最粗 E2），
     * 每根弦 20 项，品 0..19。音名一律升号拼写。
     */
    private val expectedStandard: Map<Int, List<Expected>> = mapOf(
        1 to listOf(
            Expected(64, "E4"), Expected(65, "F4"), Expected(66, "F#4"), Expected(67, "G4"),
            Expected(68, "G#4"), Expected(69, "A4"), Expected(70, "A#4"), Expected(71, "B4"),
            Expected(72, "C5"), Expected(73, "C#5"), Expected(74, "D5"), Expected(75, "D#5"),
            Expected(76, "E5"), Expected(77, "F5"), Expected(78, "F#5"), Expected(79, "G5"),
            Expected(80, "G#5"), Expected(81, "A5"), Expected(82, "A#5"), Expected(83, "B5"),
        ),
        2 to listOf(
            Expected(59, "B3"), Expected(60, "C4"), Expected(61, "C#4"), Expected(62, "D4"),
            Expected(63, "D#4"), Expected(64, "E4"), Expected(65, "F4"), Expected(66, "F#4"),
            Expected(67, "G4"), Expected(68, "G#4"), Expected(69, "A4"), Expected(70, "A#4"),
            Expected(71, "B4"), Expected(72, "C5"), Expected(73, "C#5"), Expected(74, "D5"),
            Expected(75, "D#5"), Expected(76, "E5"), Expected(77, "F5"), Expected(78, "F#5"),
        ),
        3 to listOf(
            Expected(55, "G3"), Expected(56, "G#3"), Expected(57, "A3"), Expected(58, "A#3"),
            Expected(59, "B3"), Expected(60, "C4"), Expected(61, "C#4"), Expected(62, "D4"),
            Expected(63, "D#4"), Expected(64, "E4"), Expected(65, "F4"), Expected(66, "F#4"),
            Expected(67, "G4"), Expected(68, "G#4"), Expected(69, "A4"), Expected(70, "A#4"),
            Expected(71, "B4"), Expected(72, "C5"), Expected(73, "C#5"), Expected(74, "D5"),
        ),
        4 to listOf(
            Expected(50, "D3"), Expected(51, "D#3"), Expected(52, "E3"), Expected(53, "F3"),
            Expected(54, "F#3"), Expected(55, "G3"), Expected(56, "G#3"), Expected(57, "A3"),
            Expected(58, "A#3"), Expected(59, "B3"), Expected(60, "C4"), Expected(61, "C#4"),
            Expected(62, "D4"), Expected(63, "D#4"), Expected(64, "E4"), Expected(65, "F4"),
            Expected(66, "F#4"), Expected(67, "G4"), Expected(68, "G#4"), Expected(69, "A4"),
        ),
        5 to listOf(
            Expected(45, "A2"), Expected(46, "A#2"), Expected(47, "B2"), Expected(48, "C3"),
            Expected(49, "C#3"), Expected(50, "D3"), Expected(51, "D#3"), Expected(52, "E3"),
            Expected(53, "F3"), Expected(54, "F#3"), Expected(55, "G3"), Expected(56, "G#3"),
            Expected(57, "A3"), Expected(58, "A#3"), Expected(59, "B3"), Expected(60, "C4"),
            Expected(61, "C#4"), Expected(62, "D4"), Expected(63, "D#4"), Expected(64, "E4"),
        ),
        6 to listOf(
            Expected(40, "E2"), Expected(41, "F2"), Expected(42, "F#2"), Expected(43, "G2"),
            Expected(44, "G#2"), Expected(45, "A2"), Expected(46, "A#2"), Expected(47, "B2"),
            Expected(48, "C3"), Expected(49, "C#3"), Expected(50, "D3"), Expected(51, "D#3"),
            Expected(52, "E3"), Expected(53, "F3"), Expected(54, "F#3"), Expected(55, "G3"),
            Expected(56, "G#3"), Expected(57, "A3"), Expected(58, "A#3"), Expected(59, "B3"),
        ),
    )

    @Test
    fun standardTableHasExactly120UniquePositionsInCanonicalOrder() {
        assertEquals(120, table.positions.size)
        assertEquals(6, table.stringCount)
        assertEquals(120, table.positions.map { it.stringNumber to it.fret }.distinct().size)

        var index = 0
        for (stringNumber in 1..6) {
            for (fret in 0..19) {
                val position = table.positions[index]
                assertEquals(stringNumber, position.stringNumber, "positions[$index] 弦号")
                assertEquals(fret, position.fret, "positions[$index] 品位")
                assertEquals(index, table.indexOf(stringNumber, fret))
                index++
            }
        }
        assertEquals(120, index)
    }

    @Test
    fun all120StandardPositionsHaveExactMidiAndSharpName() {
        var checked = 0
        for (stringNumber in 1..6) {
            val expected = expectedStandard.getValue(stringNumber)
            assertEquals(20, expected.size, "期望表第 $stringNumber 弦必须有 20 项")
            expected.forEachIndexed { fret, want ->
                val actual = table.position(stringNumber, fret)
                assertEquals(want.midi, actual.midi, "弦 $stringNumber 品 $fret 的 MIDI")
                assertEquals(want.name, actual.pitchName, "弦 $stringNumber 品 $fret 的音名")
                assertEquals(want.name, actual.pitch.fullName, "弦 $stringNumber 品 $fret 的 Pitch.fullName")
                checked++
            }
        }
        assertEquals(120, checked, "必须逐点检查全部 120 位")
    }

    @Test
    fun openStringsAreE2A2D3G3B3E4() {
        assertEquals(64, table.position(1, 0).midi)
        assertEquals(59, table.position(2, 0).midi)
        assertEquals(55, table.position(3, 0).midi)
        assertEquals(50, table.position(4, 0).midi)
        assertEquals(45, table.position(5, 0).midi)
        assertEquals(40, table.position(6, 0).midi)

        assertEquals(
            listOf("E4", "B3", "G3", "D3", "A2", "E2"),
            (1..6).map { table.position(it, 0).pitchName },
        )
        assertEquals(40, table.lowestMidi)
        assertEquals(83, table.highestMidi)
    }

    @Test
    fun twelfthFretIsOctaveAboveOpenString() {
        for (stringNumber in 1..6) {
            val open = table.position(stringNumber, 0)
            val twelfth = table.position(stringNumber, 12)
            assertEquals(open.midi + 12, twelfth.midi, "弦 $stringNumber 第 12 品 MIDI")
            assertEquals(open.pitch.pitchClass, twelfth.pitch.pitchClass, "弦 $stringNumber 第 12 品音级")
            assertEquals(open.pitch.octave + 1, twelfth.pitch.octave, "弦 $stringNumber 第 12 品八度")
            assertEquals(
                open.pitch.name + (open.pitch.octave + 1),
                twelfth.pitchName,
                "弦 $stringNumber 第 12 品音名",
            )
        }
    }

    @Test
    fun everyStringRisesOneSemitonePerFret() {
        for (stringNumber in 1..6) {
            val positions = table.positionsOfString(stringNumber)
            assertEquals(20, positions.size, "弦 $stringNumber 应有 20 个位置")
            positions.forEachIndexed { fret, position ->
                assertEquals(stringNumber, position.stringNumber)
                assertEquals(fret, position.fret)
                assertEquals(
                    table.position(stringNumber, 0).midi + fret,
                    position.midi,
                    "弦 $stringNumber 品 $fret 必须等于空弦 + 品数",
                )
            }
            positions.zipWithNext().forEach { (lower, higher) ->
                assertTrue(higher.midi > lower.midi, "弦 $stringNumber 的 MIDI 必须严格递增")
                assertEquals(
                    lower.midi + 1,
                    higher.midi,
                    "弦 $stringNumber 品 ${lower.fret}→${higher.fret} 必须只升 1 个半音",
                )
            }
        }
    }

    @Test
    fun crossStringUnisonsAgree() {
        // 相邻弦的同音点（标准定弦：5 品 / 4 品），以及继续往高把位延伸的同音点。
        val unisonGroups: List<Pair<Int, List<Pair<Int, Int>>>> = listOf(
            45 to listOf(6 to 5, 5 to 0),
            50 to listOf(6 to 10, 5 to 5, 4 to 0),
            55 to listOf(6 to 15, 5 to 10, 4 to 5, 3 to 0),
            59 to listOf(6 to 19, 5 to 14, 4 to 9, 3 to 4, 2 to 0),
            64 to listOf(4 to 14, 3 to 9, 2 to 5, 1 to 0),
        )

        for ((expectedMidi, points) in unisonGroups) {
            val midis = points.map { (stringNumber, fret) -> table.midiAt(stringNumber, fret) }
            assertEquals(
                1,
                midis.distinct().size,
                "同一组跨弦音必须全部相等：$points → $midis",
            )
            assertEquals(expectedMidi, midis.first(), "跨弦组 $points 的音高")
            points.forEach { (stringNumber, fret) ->
                assertEquals(
                    Pitch(expectedMidi).fullName,
                    table.position(stringNumber, fret).pitchName,
                    "弦 $stringNumber 品 $fret 的音名",
                )
            }
        }

        // 任务卡点名的例子：第 6 弦第 5 品 = A2 = 第 5 弦空弦。
        assertEquals(45, table.midiAt(6, 5))
        assertEquals(45, table.midiAt(5, 0))
        assertEquals("A2", table.position(6, 5).pitchName)
        assertEquals("A2", table.position(5, 0).pitchName)
    }

    @Test
    fun sharpSpellingRuleIsConsistent() {
        val sharpName = Regex("[A-G]#?-?[0-9]+")
        table.positions.forEach { position ->
            assertTrue(
                sharpName.matches(position.pitchName),
                "音名必须是 A-G + 可选 # + 八度，实际 ${position.pitchName}",
            )
            assertFalse(position.pitchName.contains('b'), "不得出现降号拼写：${position.pitchName}")
            assertEquals(Pitch(position.midi).fullName, position.pitchName)
        }

        // 等音的固定选择：F#2 而非 Gb2，D#3 而非 Eb3，C#4 而非 Db4，A#3 而非 Bb3。
        assertEquals("F#2", table.position(6, 2).pitchName)
        assertEquals("D#3", table.position(4, 1).pitchName)
        assertEquals("C#4", table.position(2, 2).pitchName)
        assertEquals("A#3", table.position(6, 18).pitchName)
        assertNotEquals("Gb2", table.position(6, 2).pitchName)
        assertNotEquals("Eb3", table.position(4, 1).pitchName)
    }

    @Test
    fun stringOrFretOutOfRangeIsRejected() {
        assertFailsWith<IllegalArgumentException> { table.position(0, 0) }
        assertFailsWith<IllegalArgumentException> { table.position(7, 0) }
        assertFailsWith<IllegalArgumentException> { table.position(1, -1) }
        assertFailsWith<IllegalArgumentException> { table.position(1, 20) }
        assertFailsWith<IllegalArgumentException> { table.midiAt(6, 20) }
        assertFailsWith<IllegalArgumentException> { table.pitchAt(0, 0) }
        assertFailsWith<IllegalArgumentException> { table.indexOf(1, 20) }
        assertFailsWith<IllegalArgumentException> { table.positionsOfString(0) }
        assertFailsWith<IllegalArgumentException> { table.positionsOfString(7) }
        assertFailsWith<IllegalArgumentException> { table.positionsAtFret(-1) }
        assertFailsWith<IllegalArgumentException> { table.positionsAtFret(20) }
    }

    @Test
    fun positionsForReturnsEveryOccurrence() {
        // E4=64：1 弦空弦、2 弦 5 品、3 弦 9 品、4 弦 14 品、5 弦 19 品。
        assertEquals(
            listOf(1 to 0, 2 to 5, 3 to 9, 4 to 14, 5 to 19),
            table.positionsFor(64).map { it.stringNumber to it.fret },
        )
        // C4=60：2 弦 1 品、3 弦 5 品、4 弦 10 品、5 弦 15 品。
        assertEquals(
            listOf(2 to 1, 3 to 5, 4 to 10, 5 to 15),
            table.positionsFor(60).map { it.stringNumber to it.fret },
        )
        // E2=40 只有 6 弦空弦；6 弦第 20 品才是 60，超出 0..19，不应出现。
        assertEquals(listOf(6 to 0), table.positionsFor(40).map { it.stringNumber to it.fret })
        assertEquals(4, table.positionsFor(60).size)
    }

    @Test
    fun pitchesOutsideFretboardAreExplicitlyUnreachable() {
        assertTrue(table.isReachable(40))
        assertTrue(table.isReachable(83))
        assertFalse(table.isReachable(39), "低于最低空弦 E2 应不可达")
        assertFalse(table.isReachable(84), "高于 1 弦第 19 品 B5 应不可达")

        assertTrue(table.positionsFor(39).isEmpty())
        assertTrue(table.positionsFor(84).isEmpty())
        assertNotNull(table.unreachableReason(39))
        assertNotNull(table.unreachableReason(84))
        assertNull(table.unreachableReason(83))

        assertFailsWith<IllegalArgumentException> { table.requireReachable(84) }
        assertFailsWith<IllegalArgumentException> { table.positionsFor(-1) }
        assertFailsWith<IllegalArgumentException> { table.positionsFor(128) }
        assertFailsWith<IllegalArgumentException> { table.isReachable(128) }
        assertFailsWith<IllegalArgumentException> { table.unreachableReason(-1) }
    }

    @Test
    fun gapsInExoticTuningAreReportedAsUnreachable() {
        // 40/45/50/55/59 是连续覆盖到 78 品内，最后 1 弦跳到 90：
        // 79..89 落在音程空档里，合法 MIDI 但没有任何弦能发出。
        val gapped = Tuning(listOf(40, 45, 50, 55, 59, 90).map { Pitch(it) })
        val gappedTable = FretboardTable(gapped)
        assertEquals(120, gappedTable.positions.size)
        assertFalse(gappedTable.isReachable(85))
        assertTrue(gappedTable.positionsFor(85).isEmpty())
        val reason = gappedTable.unreachableReason(85)
        assertNotNull(reason)
        assertTrue(reason.contains("空档"), "应说明是定弦空档，而不是静默返回错音：$reason")
        assertFailsWith<IllegalArgumentException> { gappedTable.requireReachable(85) }
    }

    @Test
    fun capoRaisesSoundingPitchAndKeepsWrittenTable() {
        val capo2 = Capo(2)
        assertEquals(66, table.soundingMidi(1, 0, capo2), "E4 + 2 = F#4")
        assertEquals(47, table.soundingMidi(6, 5, capo2), "A2 + 2 = B2")
        assertEquals("F#4", table.soundingPosition(1, 0, capo2).pitchName)
        assertEquals(45, table.midiAt(6, 5), "主表不含 capo")
        assertEquals(45, table.soundingMidi(6, 5, Capo.None))
        assertEquals(45, table.soundingMidi(6, 5), "默认不夹 capo")
        assertEquals(table.midiAt(1, 12) + 5, table.soundingMidi(1, 12, Capo(5)))

        assertFailsWith<IllegalArgumentException> { Capo(-1) }
        assertFailsWith<IllegalArgumentException> { Capo(20) }
    }

    @Test
    fun capoOverflowBeyondMidi127IsRejected() {
        // 100..105 的定弦本身合法（最高 105 + 19 = 124），但再加 4 品 capo 就溢出。
        val highTuning = Tuning((100..105).map { Pitch(it) })
        val highTable = FretboardTable(highTuning)
        assertEquals(124, highTable.highestMidi)
        assertFailsWith<IllegalArgumentException> { highTable.soundingMidi(1, 19, Capo(4)) }
        assertFailsWith<IllegalArgumentException> { highTable.soundingMidi(1, 19, Capo(19)) }
    }

    @Test
    fun tuningTooHighForFretboardIsRejected() {
        // 110..115 的定弦：115 + 19 = 134，超过 MIDI 127，必须显式拒绝而不是回绕。
        val tooHigh = Tuning((110..115).map { Pitch(it) })
        val failure = assertFailsWith<IllegalArgumentException> { FretboardTable(tooHigh) }
        assertTrue(failure.message?.contains("127") == true, "异常消息应说明 MIDI 0..127：${failure.message}")
    }

    @Test
    fun dropDTuningProducesFullTable() {
        val dropD = FretboardTable(GuitarTunings.dropD)
        assertEquals(120, dropD.positions.size)
        // 1..6 弦（细→粗）：6 弦降到 D2，其余保持标准。
        assertEquals(listOf(64, 59, 55, 50, 45, 38), (1..6).map { dropD.position(it, 0).midi })
        assertEquals(
            listOf("E4", "B3", "G3", "D3", "A2", "D2"),
            (1..6).map { dropD.position(it, 0).pitchName },
        )
        assertEquals(40, dropD.position(6, 2).midi, "6 弦 2 品 = E2")
        assertEquals(45, dropD.position(6, 7).midi, "6 弦 7 品 = A2")
        assertEquals(dropD.midiAt(5, 0), dropD.midiAt(6, 7), "6 弦 7 品 = 5 弦空弦")
        assertEquals("A2", dropD.position(6, 7).pitchName)
        assertEquals(64, dropD.position(1, 0).midi, "1 弦保持标准 E4")

        for (stringNumber in 1..6) {
            for (fret in 0..19) {
                val position = dropD.position(stringNumber, fret)
                assertEquals(dropD.position(stringNumber, 0).midi + fret, position.midi)
                assertEquals(Pitch(position.midi).fullName, position.pitchName)
            }
        }
    }

    @Test
    fun dadgadTuningProducesFullTable() {
        val dadgad = FretboardTable(GuitarTunings.dadgad)
        assertEquals(120, dadgad.positions.size)
        // 1..6 弦（细→粗）：2 弦 A3、1 弦 D4，6 弦 D2。
        assertEquals(listOf(62, 57, 55, 50, 45, 38), (1..6).map { dadgad.position(it, 0).midi })
        assertEquals(
            listOf("D4", "A3", "G3", "D3", "A2", "D2"),
            (1..6).map { dadgad.position(it, 0).pitchName },
        )
        // 1 弦空弦 D4 = 2 弦 5 品 = 3 弦 7 品 = 4 弦 12 品 = 5 弦 17 品。
        assertEquals(62, dadgad.position(1, 0).midi)
        assertEquals(62, dadgad.position(2, 5).midi)
        assertEquals(62, dadgad.position(3, 7).midi)
        assertEquals(62, dadgad.position(4, 12).midi)
        assertEquals(62, dadgad.position(5, 17).midi)
        assertEquals(dadgad.midiAt(1, 0), dadgad.midiAt(2, 5))
        // 5 弦 5 品 = D3 = 4 弦空弦。
        assertEquals(50, dadgad.position(5, 5).midi)
        assertEquals(dadgad.midiAt(4, 0), dadgad.midiAt(5, 5))
        assertEquals(69, dadgad.position(1, 7).midi, "D4 + 7 = A4")
        assertEquals(dadgad.midiAt(1, 7), dadgad.midiAt(3, 14), "1 弦 7 品 = 3 弦 14 品 = A4")
        assertNotEquals(Tuning.Standard, GuitarTunings.dadgad)

        for (stringNumber in 1..6) {
            for (fret in 0..19) {
                val position = dadgad.position(stringNumber, fret)
                assertEquals(dadgad.position(stringNumber, 0).midi + fret, position.midi)
                assertEquals(Pitch(position.midi).fullName, position.pitchName)
            }
        }
    }
}
