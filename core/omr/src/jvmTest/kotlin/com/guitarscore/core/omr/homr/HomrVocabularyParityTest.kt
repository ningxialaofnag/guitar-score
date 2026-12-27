/*
 * Parity test for the homr vocabulary port; reads a fixture generated from
 * homr 1.0.0 `homr/transformer/vocabulary.py`.
 * AGPL-3.0-or-later with homr app permission (see core/omr/LICENSE-HOMR.md).
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.guitarscore.core.omr.homr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class HomrVocabularyParityTest {
    @Test
    fun matchesHomrReferenceVocabulary() {
        val expected = mutableMapOf<String, MutableMap<String, Int>>()
        val stream = assertNotNull(javaClass.getResourceAsStream("/homr/vocabulary.tsv"), "missing vocabulary fixture")
        stream.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isBlank() || line.startsWith("#")) continue
                val parts = line.split('\t')
                assertEquals(3, parts.size, "bad fixture line: $line")
                expected.getOrPut(parts[0]) { LinkedHashMap() }[parts[2]] = parts[1].toInt()
            }
        }
        val maps = HomrVocabularyMaps()
        assertEquals(expected.getValue("rhythm"), maps.rhythm)
        assertEquals(expected.getValue("lift"), maps.lift)
        assertEquals(expected.getValue("position"), maps.position)
        assertEquals(expected.getValue("articulation"), maps.articulation)
        assertEquals(expected.getValue("slur"), maps.slur)
        assertEquals(expected.getValue("pitch"), maps.pitch)
        // Sizes mirror homr 1.0.0 (guards against silent order/list changes).
        assertEquals(285, maps.rhythm.size)
        assertEquals(7, maps.lift.size)
        assertEquals(5, maps.position.size)
        assertEquals(96, maps.articulation.size)
        assertEquals(17, maps.slur.size)
        assertEquals(72, maps.pitch.size)
    }
}
