package com.guitarscore.core.theory

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 契约对齐测试：`contracts/idl/KnowledgeBase.kt` 的 `tuning` / `fretPitch` 语义。
 *
 * 120 位在这里再独立跑一遍（不读 [FretboardTable] 的内部期望表），确保知识库入口
 * 与生成器结果一致；同时验证未知定弦回退、越界异常、任意定弦建表。
 */
class StandardGuitarKnowledgeBaseTest {

    private val kb = StandardGuitarKnowledgeBase()

    @Test
    fun standardTuningMatchesContractOrderAndMidi() {
        val tuning = kb.tuning("standard")
        assertEquals(
            listOf(64, 59, 55, 50, 45, 40),
            (1..6).map { tuning.pitchOfString(it).midi },
            "契约顺序：1..6 弦（细→粗）",
        )
        assertEquals(
            listOf("E4", "B3", "G3", "D3", "A2", "E2"),
            (1..6).map { tuning.pitchOfString(it).fullName },
        )
        assertEquals(Tuning.Standard, tuning)
        assertTrue(kb.isKnownTuning("standard"))
    }

    @Test
    fun specialTuningsKeepSixStrings() {
        for (id in listOf("drop_d", "dadgad")) {
            val tuning = kb.tuning(id)
            assertEquals(6, tuning.stringCount, "$id 不得改变弦数（F-06）")
            assertEquals(6, tuning.pitches.size)
            assertTrue(kb.isKnownTuning(id))
        }
        assertEquals(38, kb.tuning("drop_d").pitchOfString(6).midi)
        assertEquals(62, kb.tuning("dadgad").pitchOfString(1).midi)
    }

    @Test
    fun unknownTuningFallsBackToStandardWithoutThrowing() {
        for (id in listOf("no_such_tuning", "", "bass_6", "  ")) {
            val tuning = runCatching { kb.tuning(id) }.getOrElse { error("tuning(\"$id\") 不应抛异常: $it") }
            assertEquals(Tuning.Standard, tuning, "未知 id \"$id\" 应回退 standard")
            assertFalse(kb.isKnownTuning(id))
        }
    }

    @Test
    fun fretPitchCoversAll120ContractPositions() {
        val openMidi = mapOf(1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40)
        var checked = 0
        for (stringId in 1..6) {
            for (fret in 0..19) {
                assertEquals(
                    openMidi.getValue(stringId) + fret,
                    kb.fretPitch(stringId, fret),
                    "fretPitch($stringId, $fret)",
                )
                checked++
            }
        }
        assertEquals(120, checked, "必须逐点检查全部 120 位")
        assertEquals(64, kb.fretPitch(1, 0))
        assertEquals(40, kb.fretPitch(6, 0))
    }

    @Test
    fun fretPitchRejectsOutOfRange() {
        assertFailsWith<IllegalArgumentException> { kb.fretPitch(0, 0) }
        assertFailsWith<IllegalArgumentException> { kb.fretPitch(7, 0) }
        assertFailsWith<IllegalArgumentException> { kb.fretPitch(1, -1) }
        assertFailsWith<IllegalArgumentException> { kb.fretPitch(1, 20) }
        assertFailsWith<IllegalArgumentException> { kb.fretPitch(6, 20) }
    }

    @Test
    fun fretboardForResolvesCatalogAndReusesInstances() {
        assertSame(kb.standardFretboard, kb.fretboardFor("standard"))
        assertSame(kb.standardFretboard, kb.fretboardFor("no_such_tuning"), "未知 id 回退标准表")
        assertSame(kb.standardFretboard, kb.fretboardFor(Tuning.Standard))
        assertSame(kb.fretboardFor("drop_d"), kb.fretboardFor(GuitarTunings.dropD))
        assertSame(kb.fretboardFor("dadgad"), kb.fretboardFor(GuitarTunings.dadgad))
        assertEquals(38, kb.fretboardFor("drop_d").midiAt(6, 0))
        assertEquals(62, kb.fretboardFor("dadgad").midiAt(1, 0))
    }

    @Test
    fun arbitraryTuningCanBeBuiltWithoutTouchingCatalog() {
        // Open G：D2–G2–D3–G3–B3–D4，38/43/50/55/59/62。
        val openG = Tuning(
            listOf(
                Pitch.fromName("D", 2),
                Pitch.fromName("G", 2),
                Pitch.fromName("D", 3),
                Pitch.fromName("G", 3),
                Pitch.fromName("B", 3),
                Pitch.fromName("D", 4),
            )
        )
        val board = kb.fretboardFor(openG)
        assertEquals(120, board.positions.size)
        assertEquals(38, board.midiAt(6, 0))
        assertEquals(62, board.midiAt(1, 0))
        assertEquals(43, board.midiAt(5, 0))
        assertEquals(69, board.midiAt(1, 7), "D4 + 7 = A4")
        assertFalse(kb.isKnownTuning("open_g"))
    }

    @Test
    fun tuningIdsExposeAllBuiltIns() {
        assertEquals(setOf("standard", "drop_d", "dadgad"), kb.tuningIds)
    }
}
