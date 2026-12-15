/*
 * Parity tests for the Kotlin port of homr's EncodedSymbol/SymbolDuration helpers.
 * Expected values were produced by homr 1.0.0 (transformer/vocabulary.py).
 * Derivative of homr; AGPL-3.0-or-later with homr app permission
 * (core/omr/LICENSE-HOMR.md).
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.guitarscore.core.omr.homr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomrSymbolsTest {
    @Test
    fun kernDurationsMatchHomrReference() {
        // kern, baseNum, baseDen, dots, actual, normal, fracNum, fracDen, kernField
        val cases = listOf(
            listOf("4", 1, 4, 0, 1, 1, 1, 4, 4),
            listOf("8", 1, 8, 0, 1, 1, 1, 8, 8),
            listOf("4.", 1, 4, 1, 1, 1, 3, 8, 4),
            listOf("4..", 1, 4, 2, 1, 1, 7, 16, 4),
            listOf("16", 1, 16, 0, 1, 1, 1, 16, 16),
            listOf("0", 1, 1, 0, 1, 1, 1, 1, 0),
            listOf("4G", 0, 1, 0, 1, 1, 0, 1, 4),
            listOf("6", 1, 4, 0, 3, 2, 1, 6, 4),
            listOf("12", 1, 8, 0, 3, 2, 1, 12, 8),
            listOf("5", 1, 4, 0, 5, 4, 1, 5, 4),
            listOf("7", 1, 4, 0, 7, 4, 1, 7, 4),
            listOf("2m", 1, 1, 0, 1, 1, 1, 1, 4),
            listOf("128", 1, 128, 0, 1, 1, 1, 128, 128),
            listOf("24", 1, 16, 0, 3, 2, 1, 24, 16),
            listOf("96", 1, 64, 0, 3, 2, 1, 96, 64),
            listOf("4G.", 0, 1, 1, 1, 1, 0, 1, 4),
        )
        for (c in cases) {
            val kern = c[0] as String
            val d = kernToSymbolDuration(kern)
            assertEquals(listOf(c[1], c[2]), listOf(d.baseDuration.numerator.toInt(), d.baseDuration.denominator.toInt()), "base $kern")
            assertEquals(c[3], d.dots, "dots $kern")
            assertEquals(c[4], d.actualNotes, "actual $kern")
            assertEquals(c[5], d.normalNotes, "normal $kern")
            assertEquals(listOf(c[6], c[7]), listOf(d.fraction.numerator.toInt(), d.fraction.denominator.toInt()), "fraction $kern")
            assertEquals(c[8], d.kern, "kern $kern")
        }
    }

    @Test
    fun symbolOperationsMatchHomrReference() {
        assertTrue(HomrEncodedSymbol("note_6").removeTuplet().rhythm == "note_4")
        assertTrue(HomrEncodedSymbol("note_12").removeTuplet().rhythm == "note_8")
        assertTrue(HomrEncodedSymbol("rest_5").removeTuplet().rhythm == "rest_4")
        assertTrue(HomrEncodedSymbol("note_7").removeTuplet().rhythm == "note_4")
        assertTrue(HomrEncodedSymbol("note_4").isTuplet().not())
        assertTrue(HomrEncodedSymbol("rest_2m").isTuplet().not())

        val s = HomrEncodedSymbol(
            rhythm = "note_4", pitch = "E4", lift = "#", articulation = "accent_staccato",
            slur = "slurStart", position = "lower2",
        )
        assertTrue(s.isValid())
        assertEquals("accent_staccato_tenuto", s.addArticulations(listOf("tenuto")).articulation)
        assertEquals("beamStart_slurStart", s.addSlurs(listOf("beamStart")).slur)
        val (stripped, rest) = s.stripArticulations(listOf("accent"))
        assertEquals(listOf("accent"), stripped)
        assertEquals("note_4 E4 # staccato slurStart lower2", rest.toString())
        assertEquals("upper2", s.toUpperPosition().position)
        assertEquals("slurStart" to "beamStart", splitSlurAndBeam("beamStart_slurStart"))
        assertEquals("_" to "beamStop", splitSlurAndBeam("beamStop"))
        assertEquals(listOf("accent", "dynamic_dolce", "staccato"), splitArticulations("accent_dynamic_dolce_staccato"))
        assertEquals("1/4", s.getDuration().fraction.toString())
        assertEquals(4, s.getDuration().kern)

        val inert = HomrEncodedSymbol("note_4")
        assertFalse(inert.isValid())
        val (none, unchanged) = inert.stripArticulations(listOf("x"))
        assertTrue(none.isEmpty())
        assertEquals(inert.toString(), unchanged.toString())
    }

    @Test
    fun duplicatePitchNotesAreKeptOnlyWhenRequested() {
        // 多声部同度：同一和弦里两条同音高、同位置的 note token（GAPS 20 页缺音的
        // 主要来源，见 HomrSymbolCleanup.removeDuplicatedSymbols 第 37 批注释）。
        val symbols = listOf(
            HomrEncodedSymbol("note_8", pitch = "F3", position = "upper2"),
            HomrEncodedSymbol("chord"),
            HomrEncodedSymbol("note_2", pitch = "F3", position = "upper2"),
            HomrEncodedSymbol("barline"),
        )
        val reference = HomrSymbolCleanup.cleanUpVoice(symbols)
        assertEquals(1, reference.count { it.rhythm.startsWith("note") }, "homr reference keeps one note")
        val kept = HomrSymbolCleanup.cleanUpVoice(symbols, keepDuplicateNotes = true)
        val notes = kept.filter { it.rhythm.startsWith("note") }
        assertEquals(2, notes.size, "multi-voice unison keeps both notes")
        assertEquals(listOf("note_8", "note_2"), notes.map { it.rhythm })
        assertTrue(kept.any { it.rhythm == "barline" })
    }

    @Test
    fun duplicateRestsAreStillDroppedWhenKeepingDuplicateNotes() {
        // 休止符重复只是解码器重复预测，保留会改变小节时值，因此在两种模式下都去重。
        val symbols = listOf(
            HomrEncodedSymbol("rest_8", position = "upper"),
            HomrEncodedSymbol("chord"),
            HomrEncodedSymbol("rest_2", position = "upper"),
            HomrEncodedSymbol("barline"),
        )
        for (keep in listOf(false, true)) {
            val cleaned = HomrSymbolCleanup.cleanUpVoice(symbols, keepDuplicateNotes = keep)
            assertEquals(1, cleaned.count { it.rhythm.startsWith("rest") }, "rests deduplicated keep=$keep")
        }
    }
}
