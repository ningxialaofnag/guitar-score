package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.UnparsedNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The two planned supplements I-05 and I-14, exercised end-to-end through the real candidate. */
class S5AcceptanceSupplementsTest {
    private fun accepted(result: S5ScoreCandidateResult) = assertNotNull(result.score).also {
        assertTrue(result.admitted, "${result.rejections} / ${result.validationIssues}")
    }

    private fun blocked(result: S5ScoreCandidateResult, code: String) {
        assertFalse(result.admitted, "expected $code")
        assertNull(result.score)
        assertTrue(result.rejections.any { it.code == code }, "expected $code in ${result.rejections.map { it.code }}")
    }

    /** I-05: measure_index is a continuous address; display number is a verified printed fact. */
    @Test
    fun i05_measureNumbersComeFromPrintedEvidenceAndMayRepeatUnderAddresses() {
        val numbers = listOf("0", "1", "1", "12a", "13")
        val measures = S5Fixtures.measure(page = 0, system = 0, ordinal = 0, number = numbers[0]).let { first ->
            buildList {
                add(first)
                for (i in 1 until numbers.size) {
                    // Plenty of measure slots in a synthetic system for this naming-only acceptance.
                    add(S5Fixtures.measure(page = 0, system = 0, ordinal = i, number = numbers[i]))
                }
            }
        }
        val score = accepted(
            S5Fixtures.assemble(
                evidence = S5Fixtures.evidence(measures = measures, events = emptyList(), eventProperties = emptyList()),
            ),
        )
        assertEquals(listOf(0, 1, 2, 3, 4), score.measures.map { it.measure_index })
        assertEquals(numbers, score.measures.map { it.number })
        assertEquals(listOf(0L, 1920L, 3840L, 5760L, 7680L), score.measures.map { it.start_tick })
        // "1" appears twice and is kept as printed, not made unique by index rewriting.
        assertEquals(2, score.measures.count { it.number == "1" })

        blocked(
            S5Fixtures.assemble(
                evidence = S5Fixtures.evidence(
                    measures = listOf(S5Fixtures.measure(number = null)),
                    events = emptyList(), eventProperties = emptyList(),
                ),
            ),
            "missing_measure_number",
        )
    }

    /** I-14: optional harmonies omitted from a Score is not proof of none; mapped or lossless only. */
    @Test
    fun i14_harmoniesMissingIsNotVerifiedNoneAndUnmappedTextStaysLossless() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(harmonies = null)), "missing_or_unproven_context")
        blocked(
            S5Fixtures.assemble(context = S5Fixtures.context(harmonies = S5VerifiedList(emptyList(), null))),
            "empty_collection_unproven",
        )
        val none = accepted(S5Fixtures.assemble(context = S5Fixtures.context(harmonies = S5Fixtures.verified(emptyList()))))
        assertTrue(none.harmonies.isEmpty())

        val mapped = HarmonyMark(0, 0, "C", PitchStep.C, 0, "major")
        val present = accepted(
            S5Fixtures.assemble(context = S5Fixtures.context(harmonies = S5Fixtures.verified(listOf(mapped)))),
        )
        assertEquals(listOf(mapped), present.harmonies)

        // Upstream text that has no approved structured mapping is preserved in the lossless ledger,
        // not silently written as a guessed HarmonyMark and not dropped.
        val raw = UnparsedNode(
            node_id = "harmony-raw-1", parent_path = "/score/part[1]/measure[1]", order_index = 0,
            source_format = "musicxml", raw_fragment = "<harmony><text>Dm</text></harmony>",
            reason = "harmony without verified structured mapping",
        )
        val ctx = S5Fixtures.context(
            harmonies = S5Fixtures.verified(emptyList()),
            unparsedNodes = S5Fixtures.verified(listOf(raw)),
        )
        val lossless = accepted(S5Fixtures.assemble(context = ctx))
        assertTrue(lossless.harmonies.isEmpty())
        assertEquals(listOf(raw), lossless.unparsed_nodes)
        assertEquals("<harmony><text>Dm</text></harmony>", lossless.unparsed_nodes[0].raw_fragment)
    }
}
