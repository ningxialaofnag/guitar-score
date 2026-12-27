package com.guitarscore.core.recognition.assemble

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** RFC-2026-015：S5 把纯印刷滑音跨度带进 Score.glissandos，不冒充连音线或指法约束。 */
class S5GlissandoEvidenceTest {

    private fun twoNotes() = listOf(
        S5Fixtures.event(id = "a", onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
        S5Fixtures.event(id = "b", onset = S5QuarterDuration(1), duration = S5QuarterDuration(1)),
    )

    private fun props() = listOf(
        S5Fixtures.properties(id = "a"),
        S5Fixtures.properties(id = "b"),
    )

    private val refA = S5LocalNoteRef(0, 0, "a")
    private val refB = S5LocalNoteRef(0, 0, "b")

    @Test
    fun glissando_evidence_becomes_score_glissando_without_slur_or_technique_claim() {
        val evidence = S5Fixtures.evidence(
            events = twoNotes(), eventProperties = props(),
            glissandos = listOf(S5GlissandoEvidence("g1", refA, refB, "ascending")),
        )
        val result = S5Fixtures.assemble(evidence = evidence)
        val score = assertNotNull(result.score, "${result.rejections} / ${result.validationIssues}")
        assertTrue(result.admitted)
        val span = score.glissandos.single()
        assertEquals("g1", span.glissando_id)
        assertEquals("ascending", span.direction)
        assertTrue(score.slurs.isEmpty(), "印刷滑音不能变成连音线")
        val ids = score.measures[0].voices[0].events.map { it.note_id }
        assertEquals(ids[0], span.from_note_id)
        assertEquals(ids[1], span.to_note_id)
        val target = score.measures[0].voices[0].events[1]
        assertTrue(target.techniques == null, "不声明技术语义")
    }

    @Test
    fun glissando_evidence_rejects_missing_and_reversed_endpoints() {
        val missing = S5Fixtures.assemble(
            evidence = S5Fixtures.evidence(
                events = twoNotes(), eventProperties = props(),
                glissandos = listOf(
                    S5GlissandoEvidence("g1", S5LocalNoteRef(0, 0, "zzz"), refB, "ascending"),
                ),
            ),
        )
        assertFalse(missing.admitted)
        assertTrue(missing.rejections.any { it.code == "glissando_endpoint_not_found" })

        val reversed = S5Fixtures.assemble(
            evidence = S5Fixtures.evidence(
                events = twoNotes(), eventProperties = props(),
                glissandos = listOf(S5GlissandoEvidence("g1", refB, refA, "ascending")),
            ),
        )
        assertFalse(reversed.admitted)
        assertTrue(reversed.rejections.any { it.code == "glissando_order_invalid" })
    }

    @Test
    fun absent_glissando_evidence_keeps_old_payload_empty() {
        val score = assertNotNull(S5Fixtures.assemble().score)
        assertTrue(score.glissandos.isEmpty())
    }
}
