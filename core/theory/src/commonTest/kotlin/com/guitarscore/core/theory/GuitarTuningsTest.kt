package com.guitarscore.core.theory

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 内置定弦目录的 id、音高与不变式。 */
class GuitarTuningsTest {

    @Test
    fun standardIsTheModelAuthoritativeInstance() {
        assertSame(Tuning.Standard, GuitarTunings.standard)
        assertEquals(
            listOf(40, 45, 50, 55, 59, 64),
            GuitarTunings.standard.pitches.map { it.midi },
        )
    }

    @Test
    fun dropDAndDadgadHaveExpectedOpenStrings() {
        assertEquals(
            listOf(38, 45, 50, 55, 59, 64),
            GuitarTunings.dropD.pitches.map { it.midi },
        )
        assertEquals(
            listOf("D2", "A2", "D3", "G3", "B3", "E4"),
            GuitarTunings.dropD.pitches.map { it.fullName },
        )

        assertEquals(
            listOf(38, 45, 50, 55, 57, 62),
            GuitarTunings.dadgad.pitches.map { it.midi },
        )
        assertEquals(
            listOf("D2", "A2", "D3", "G3", "A3", "D4"),
            GuitarTunings.dadgad.pitches.map { it.fullName },
        )
    }

    @Test
    fun everyCatalogTuningHasSixStrictlyAscendingStrings() {
        for ((id, tuning) in GuitarTunings.all) {
            assertEquals(6, tuning.stringCount, "$id 必须恰好 6 根弦（F-06）")
            assertTrue(
                tuning.pitches.zipWithNext().all { (lower, higher) -> lower < higher },
                "$id 必须从低到高严格排列：${tuning.pitches.map { it.fullName }}",
            )
        }
        assertEquals(
            listOf(GuitarTunings.STANDARD_ID, GuitarTunings.DROP_D_ID, GuitarTunings.DADGAD_ID),
            GuitarTunings.all.keys.toList(),
        )
    }

    @Test
    fun idsAreCaseAndSeparatorInsensitive() {
        assertEquals(GuitarTunings.standard, GuitarTunings.byId("standard"))
        assertEquals(GuitarTunings.standard, GuitarTunings.byId("  STANDARD  "))
        assertEquals(GuitarTunings.dropD, GuitarTunings.byId("drop_d"))
        assertEquals(GuitarTunings.dropD, GuitarTunings.byId("Drop D"))
        assertEquals(GuitarTunings.dropD, GuitarTunings.byId("drop-d"))
        assertEquals(GuitarTunings.dadgad, GuitarTunings.byId("DADGAD"))
        assertEquals(GuitarTunings.dadgad, GuitarTunings.byId(" DadGad "))
        assertNull(GuitarTunings.byId("no_such_tuning"))
        assertNull(GuitarTunings.byId(""))
    }

    @Test
    fun normalizedIdsAreStable() {
        assertEquals("standard", GuitarTunings.normalizeId(" Standard "))
        assertEquals("drop_d", GuitarTunings.normalizeId("Drop-D"))
        assertEquals("drop_d", GuitarTunings.normalizeId("drop d"))
        assertEquals("dadgad", GuitarTunings.normalizeId("DADGAD"))
    }

    @Test
    fun specialTuningsDoNotAliasStandard() {
        assertFalse(GuitarTunings.dropD == Tuning.Standard)
        assertFalse(GuitarTunings.dadgad == Tuning.Standard)
        assertFalse(GuitarTunings.dropD == GuitarTunings.dadgad)
        // 6 弦都降到了 D2，这是 Drop D 与 DADGAD 的共同点。
        assertEquals(Pitch.fromName("D", 2).midi, GuitarTunings.dropD.pitchOfString(6).midi)
        assertEquals(Pitch.fromName("D", 2).midi, GuitarTunings.dadgad.pitchOfString(6).midi)
    }
}
