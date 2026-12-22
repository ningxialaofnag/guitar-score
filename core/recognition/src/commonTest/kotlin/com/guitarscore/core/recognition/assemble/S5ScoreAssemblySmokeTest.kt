package com.guitarscore.core.recognition.assemble

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class S5ScoreAssemblySmokeTest {
    @Test
    fun minimalExplicitCandidatePassesUnchangedValidator() {
        val result = S5Fixtures.assemble()
        assertEquals(emptyList(), result.rejections, result.validationIssues.toString())
        assertTrue(result.admitted)
        val score = assertNotNull(result.score)
        assertEquals("1.4.0", score.version)
        assertEquals(0, score.measures[0].voices[0].events[0].dots)
        assertEquals(0, result.validationIssues.size)
    }
}
