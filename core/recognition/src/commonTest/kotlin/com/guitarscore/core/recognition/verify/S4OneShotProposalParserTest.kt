package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class S4OneShotProposalParserTest {
    private val version = S4OneShotProposalParser.RESPONSE_VERSION

    private fun eventJson(id: String = "n1"): String = """
        {
          "id": "$id", "kind": "note", "step": "E", "alter": -1, "octave": 4,
          "duration": "1/8", "type": "eighth", "dots": 0, "rest": false, "grace": false,
          "voice": "1", "staff": 1, "onset": "0",
          "tie": {"start": true, "stop": false},
          "slur": {"start": true, "stop": false, "kind": "hammer"},
          "tuplet": {"actual": 3, "normal": 2},
          "notehead": "normal", "finger_left": "3", "finger_right": "i", "tech": "legato",
          "bbox": [0.1, 0.2, 0.3, 0.4], "confidence": 0.95
        }
    """.trimIndent()

    private fun proposal(
        action: String = "UNCERTAIN",
        patch: String = "null",
        reason: String = "局部图无法确认，保留待核。",
        redPointId: String = "rp-1",
    ): String = """{"protocol_version":"$version","red_point_id":"$redPointId","action":"$action","patch":$patch,"reason":"$reason"}"""

    private fun accepted(json: String): S4ProposalV1 {
        val result = assertIs<S4ProposalParseResult.Accepted>(
            S4OneShotProposalParser.parse(json, "rp-1"),
            "expected accepted response",
        )
        return result.proposal
    }

    private fun rejected(json: String, maxChars: Int = StrictJson.DEFAULT_MAX_CHARS): S4ProposalRejected {
        val result = assertIs<S4ProposalParseResult.Rejected>(
            S4OneShotProposalParser.parse(json, "rp-1", maxChars = maxChars),
            "expected rejected response",
        )
        return result.rejection
    }

    @Test
    fun acceptedUncertainKeepsBindingAndReasonAndAllowsJsonWhitespace() {
        val text = " \n" + proposal(reason = "看不清符头") + "\n "
        val value = accepted(text)
        assertEquals(version, value.protocolVersion)
        assertEquals("rp-1", value.redPointId)
        assertEquals(VerificationAction.UNCERTAIN, value.action)
        assertEquals(null, value.patch)
        assertEquals("看不清符头", value.reason)
    }

    @Test
    fun ruleFalsePositiveIsOnlyParsedAsSyntaxNotAsExecutionPermission() {
        val value = accepted(proposal(action = "RULE_FALSE_POSITIVE"))
        assertEquals(VerificationAction.RULE_FALSE_POSITIVE, value.action)
        assertEquals(null, value.patch)
        assertEquals("rp-1", value.redPointId)

        val rej = rejected(proposal(action = "RULE_FALSE_POSITIVE", patch = replacePatch()))
        assertEquals(S4ProposalRejectionCode.ACTION_PATCH, rej.code)
        assertEquals("$.patch", rej.path)
    }

    private fun replacePatch(measure: String = "12"): String =
        """{"kind":"replace_event","measure_number":$measure,"event_id":"n1","replacement":${eventJson()}}"""

    private fun observationJson(
        id: String = "o-acc",
        glyph: String = "natural",
        eventIds: String = "\"n1\"",
    ): String = """{"id":"$id","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.95,"event_ids":[$eventIds],"glyph":"$glyph"}"""

    @Test
    fun acceptedReplaceEventUsesAllTwentyTwoFieldsFromFrozenDecoder() {
        val value = accepted(proposal(action = "CORRECTED", patch = replacePatch()))
        assertEquals(VerificationAction.CORRECTED, value.action)
        val patch = assertIs<S4ProposalPatchV1.ReplaceEvent>(value.patch)
        assertEquals(12, patch.measureNumber)
        assertEquals("n1", patch.eventId)
        val event = patch.replacement
        assertEquals("n1", event.id)
        assertEquals("note", event.kind)
        assertEquals("E", event.step)
        assertEquals(-1, event.alter)
        assertEquals(4, event.octave)
        assertEquals("1/8", event.duration)
        assertEquals("eighth", event.type)
        assertEquals(0, event.dots)
        assertEquals(false, event.rest)
        assertEquals(false, event.grace)
        assertEquals("1", event.voice)
        assertEquals(1, event.staff)
        assertEquals("0", event.onset)
        assertEquals(true, event.tie?.start)
        assertEquals("hammer", event.slur?.kind)
        assertEquals(3, event.tuplet?.actual)
        assertEquals("normal", event.notehead)
        assertEquals("3", event.fingerLeft)
        assertEquals("i", event.fingerRight)
        assertEquals("legato", event.tech)
        assertEquals(0.95, event.confidence)
    }

    @Test
    fun acceptedInsertRemoveAndRemoveUnknownSymbolAreClosedVariants() {
        val insert = proposal(
            action = "CORRECTED",
            patch = """{"kind":"insert_event","measure_number":2,"index":3,"event":${eventJson("n2")}}""",
        )
        val insertPatch = assertIs<S4ProposalPatchV1.InsertEvent>(accepted(insert).patch)
        assertEquals(2, insertPatch.measureNumber)
        assertEquals(3, insertPatch.index)
        assertEquals("n2", insertPatch.event.id)

        val remove = proposal(
            action = "CORRECTED",
            patch = """{"kind":"remove_event","measure_number":2,"event_id":"n2"}""",
        )
        val removePatch = assertIs<S4ProposalPatchV1.RemoveEvent>(accepted(remove).patch)
        assertEquals(2, removePatch.measureNumber)
        assertEquals("n2", removePatch.eventId)

        val unknown = proposal(
            action = "CORRECTED",
            patch = """{"kind":"remove_unknown_symbol","measure_number":5,"symbol_id":"u3"}""",
        )
        val unknownPatch = assertIs<S4ProposalPatchV1.RemoveUnknownSymbol>(accepted(unknown).patch)
        assertEquals(5, unknownPatch.measureNumber)
        assertEquals("u3", unknownPatch.symbolId)
    }

    @Test
    fun acceptedAccidentalObservationReplaceAndRemoveUseClosedStrictShapes() {
        val replace = proposal(
            action = "CORRECTED",
            patch = """{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":${observationJson()}}""",
        )
        val replacePatch = assertIs<S4ProposalPatchV1.ReplaceAccidentalObservation>(accepted(replace).patch)
        assertEquals(5, replacePatch.measureNumber)
        assertEquals("o-acc", replacePatch.observationId)
        assertEquals("natural", replacePatch.replacement.glyph)
        assertEquals(listOf("n1"), replacePatch.replacement.eventIds)

        val remove = proposal(
            action = "CORRECTED",
            patch = """{"kind":"remove_accidental_observation","measure_number":5,"observation_id":"o-acc"}""",
        )
        val removePatch = assertIs<S4ProposalPatchV1.RemoveAccidentalObservation>(accepted(remove).patch)
        assertEquals(5, removePatch.measureNumber)
        assertEquals("o-acc", removePatch.observationId)
    }

    @Test
    fun rejectsMalformedOrNonAccidentalObservationPatches() {
        val missingId = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_accidental_observation","measure_number":5,"replacement":${observationJson()}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.PATCH_KEYS, missingId.code)
        val extra = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"remove_accidental_observation","measure_number":5,"observation_id":"o-acc","glyph":"natural"}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.PATCH_KEYS, extra.code)
        val blankId = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"remove_accidental_observation","measure_number":5,"observation_id":" "}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_TYPE, blankId.code)
        val wrongKind = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":{"id":"o-acc","kind":"stem","bbox":[0.1,0.2,0.3,0.4],"confidence":0.95,"event_ids":["n1"],"direction":"up"}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.OBSERVATION_INVALID, wrongKind.code)
        assertEquals("$.patch.replacement.kind", wrongKind.path)
        val emptyRefs = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":${observationJson(eventIds = "")}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.OBSERVATION_INVALID, emptyRefs.code)
        assertEquals("$.patch.replacement.event_ids", emptyRefs.path)
        val duplicateRefs = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":${observationJson(eventIds = "\"n1\",\"n1\"")}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.OBSERVATION_INVALID, duplicateRefs.code)
        val unknownGlyph = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":${observationJson(glyph = "quarter_tone")}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.OBSERVATION_INVALID, unknownGlyph.code)
        val extraNested = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":{"id":"o-acc","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.95,"event_ids":["n1"],"glyph":"natural","extra":1}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.OBSERVATION_INVALID, extraNested.code)
    }

    @Test
    fun rejectsHostOwnedOrExtraRootFieldsInsteadOfTrustingThem() {
        val withUsage = proposal().dropLast(1) + ""","usage":{"tokenIn":0},"evidence_crop_sha256":"${"a".repeat(64)}"}"""
        val r1 = rejected(withUsage)
        assertEquals(S4ProposalRejectionCode.ROOT_KEYS, r1.code)
        assertEquals("$", r1.path)

        val withModel = proposal().dropLast(1) + ""","model_id":"self-reported"}"""
        assertEquals(S4ProposalRejectionCode.ROOT_KEYS, rejected(withModel).code)
    }

    @Test
    fun rejectsRootNotObjectAndMissingOrExtraRootKeys() {
        assertEquals(S4ProposalRejectionCode.ROOT_NOT_OBJECT, rejected("[]").code)
        assertEquals(S4ProposalRejectionCode.ROOT_NOT_OBJECT, rejected("null").code)
        val missingPatch = """{"protocol_version":"$version","red_point_id":"rp-1","action":"UNCERTAIN","reason":"x"}"""
        assertEquals(S4ProposalRejectionCode.ROOT_KEYS, rejected(missingPatch).code)
        assertEquals(S4ProposalRejectionCode.ROOT_KEYS, rejected(proposal().dropLast(1) + ""","extra":1}""").code)
    }

    @Test
    fun rejectsWrongVersionAndRedPointBinding() {
        val badVersion = proposal().replace(version, "guitar-score.recognition.s4-one-shot-response/1")
        val r1 = rejected(badVersion)
        assertEquals(S4ProposalRejectionCode.PROTOCOL_VERSION, r1.code)
        assertEquals("$.protocol_version", r1.path)

        val mismatch = rejected(proposal(redPointId = "rp-2"))
        assertEquals(S4ProposalRejectionCode.RED_POINT_ID, mismatch.code)
        assertEquals("$.red_point_id", mismatch.path)

        val blank = rejected(proposal(redPointId = " "))
        assertEquals(S4ProposalRejectionCode.RED_POINT_ID, blank.code)
    }

    @Test
    fun rejectsUnknownActionAndAllActionPatchMatrixViolations() {
        val unknown = rejected(proposal(action = "MAYBE"))
        assertEquals(S4ProposalRejectionCode.ACTION, unknown.code)
        assertEquals("$.action", unknown.path)

        val uncertainWithPatch = rejected(proposal(action = "UNCERTAIN", patch = replacePatch()))
        assertEquals(S4ProposalRejectionCode.ACTION_PATCH, uncertainWithPatch.code)
        assertEquals("$.patch", uncertainWithPatch.path)

        val correctedWithoutPatch = rejected(proposal(action = "CORRECTED"))
        assertEquals(S4ProposalRejectionCode.ACTION_PATCH, correctedWithoutPatch.code)
        assertEquals("$.patch", correctedWithoutPatch.path)

        val correctedWithString = rejected(proposal(action = "CORRECTED", patch = "\"not-an-object\""))
        assertEquals(S4ProposalRejectionCode.PATCH_NOT_OBJECT, correctedWithString.code)
        assertEquals("$.patch", correctedWithString.path)
    }

    @Test
    fun rejectsGenericOrUnknownObservationPatchAndUnknownPatchKind() {
        for (kind in listOf("replace_observation", "delete_observation", "observation", "replace_stem_observation", "REPLACE_EVENT")) {
            val r = rejected(
                proposal(
                    action = "CORRECTED",
                    patch = """{"kind":"$kind","measure_number":1,"event_id":"n1"}""",
                ),
            )
            assertEquals(S4ProposalRejectionCode.PATCH_KIND, r.code, "kind=$kind")
            assertEquals("$.patch.kind", r.path)
        }
    }

    @Test
    fun rejectsPatchKeysMissingOrExtraEvenWhenEventIsComplete() {
        val missing = """{"kind":"replace_event","measure_number":12,"replacement":${eventJson()}}"""
        val r1 = rejected(proposal(action = "CORRECTED", patch = missing))
        assertEquals(S4ProposalRejectionCode.PATCH_KEYS, r1.code)
        assertEquals("$.patch", r1.path)

        val extra = """{"kind":"remove_event","measure_number":12,"event_id":"n1","replacement":${eventJson()}}"""
        val r2 = rejected(proposal(action = "CORRECTED", patch = extra))
        assertEquals(S4ProposalRejectionCode.PATCH_KEYS, r2.code)
    }

    @Test
    fun rejectsDecimalExponentStringAndOutOfRangeProtocolIntegers() {
        val decimal = rejected(proposal(action = "CORRECTED", patch = replacePatch("12.0")))
        assertEquals(S4ProposalRejectionCode.FIELD_TYPE, decimal.code)
        assertEquals("$.patch.measure_number", decimal.path)

        val exponent = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"insert_event","measure_number":2,"index":1e0,"event":${eventJson("n2")}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_TYPE, exponent.code)
        assertEquals("$.patch.index", exponent.path)

        val stringNumber = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"remove_event","measure_number":"2","event_id":"n1"}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_TYPE, stringNumber.code)
        assertEquals("$.patch.measure_number", stringNumber.path)

        val negativeIndex = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"insert_event","measure_number":2,"index":-1,"event":${eventJson("n2")}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_RANGE, negativeIndex.code)
        assertEquals("$.patch.index", negativeIndex.path)

        val overflowIndex = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"insert_event","measure_number":2,"index":2147483648,"event":${eventJson("n2")}}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_RANGE, overflowIndex.code)

        val overflowMeasure = rejected(proposal(action = "CORRECTED", patch = replacePatch("2147483648")))
        assertEquals(S4ProposalRejectionCode.FIELD_RANGE, overflowMeasure.code)
    }

    @Test
    fun rejectsBlankReasonAndBlankIds() {
        val blankReason = rejected(proposal(reason = "   "))
        assertEquals(S4ProposalRejectionCode.REASON_BLANK, blankReason.code)
        assertEquals("$.reason", blankReason.path)

        val blankEvent = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"remove_event","measure_number":2,"event_id":" "}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_TYPE, blankEvent.code)
        assertEquals("$.patch.event_id", blankEvent.path)

        val blankSymbol = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"remove_unknown_symbol","measure_number":2,"symbol_id":""}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.FIELD_TYPE, blankSymbol.code)
        assertEquals("$.patch.symbol_id", blankSymbol.path)
    }

    @Test
    fun rejectsIncompleteExtraOrInvalidEventFields() {
        // Remove the last comma before the closing brace together with confidence.
        val missingFinal = eventJson().replace(""", "confidence": 0.95""", "")
        assertTrue(missingFinal != eventJson())
        val r1 = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_event","measure_number":12,"event_id":"n1","replacement":$missingFinal}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.EVENT_INVALID, r1.code)
        assertEquals("$.patch.replacement", r1.path)

        val extra = eventJson().replaceFirst("{", """{"extra":1,""")
        val r2 = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_event","measure_number":12,"event_id":"n1","replacement":$extra}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.EVENT_INVALID, r2.code)
        assertEquals("$.patch.replacement", r2.path)

        val badKind = eventJson().replaceFirst("\"kind\": \"note\"", "\"kind\": \"chord\"")
        val r3 = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_event","measure_number":12,"event_id":"n1","replacement":$badKind}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.EVENT_INVALID, r3.code)
        assertEquals("$.patch.replacement.kind", r3.path)

        val placeholder = rejected(
            proposal(
                action = "CORRECTED",
                patch = """{"kind":"replace_event","measure_number":12,"event_id":"n1","replacement":"<complete event>"}""",
            ),
        )
        assertEquals(S4ProposalRejectionCode.EVENT_INVALID, placeholder.code)
    }

    @Test
    fun rejectsMarkdownProseDuplicateKeysTrailingAndTruncatedJson() {
        val valid = proposal()
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, rejected("```json\n$valid\n```").code)
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, rejected("Note: $valid").code)
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, rejected("$valid trailing").code)
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, rejected(valid.dropLast(1)).code)

        val duplicate = valid.replaceFirst(
            "{\"protocol_version\":",
            "{\"protocol_version\":\"$version\",\"protocol_version\":",
        )
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, rejected(duplicate).code)
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, rejected("\uFEFF$valid").code)
    }

    @Test
    fun rejectsOversizedResponseBeforeJsonParsing() {
        val valid = proposal()
        assertEquals(S4ProposalRejectionCode.TOO_LARGE, rejected(valid, maxChars = valid.length - 1).code)
    }

    @Test
    fun rejectsBlankExpectedRedPointIdAsCallerError() {
        assertFailsWith<IllegalArgumentException> {
            S4OneShotProposalParser.parse(proposal(), " ")
        }
    }

    @Test
    fun strictJsonPreservesNumberLexemeForProtocolIntegerChecks() {
        val root = assertIs<RJson.Obj>(StrictJson.parse("""{"integer":12,"decimal":12.0,"exponent":1e2}"""))
        assertEquals("12", (root.fields.getValue("integer") as RJson.Num).raw)
        assertEquals("12.0", (root.fields.getValue("decimal") as RJson.Num).raw)
        assertEquals("1e2", (root.fields.getValue("exponent") as RJson.Num).raw)
    }
}
