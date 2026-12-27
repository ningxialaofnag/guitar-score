package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.Slur
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.Tuplet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class S4ProposalPatchMapperTest {
    private fun eventJson(id: String = "n1"): String = """
        {
          "id": "$id", "kind": "note", "step": "E", "alter": -1, "octave": 4,
          "duration": "1/8", "type": "eighth", "dots": 1, "rest": false, "grace": false,
          "voice": "1", "staff": 1, "onset": "1/8",
          "tie": {"start": true, "stop": false},
          "slur": {"start": true, "stop": false, "kind": "hammer"},
          "tuplet": {"actual": 3, "normal": 2},
          "notehead": "normal", "finger_left": "3", "finger_right": "i", "tech": "legato",
          "bbox": [0.1, 0.2, 0.3, 0.4], "confidence": 0.95
        }
    """.trimIndent()

    private fun acceptedProposal(patch: String, measure: Int = 12): S4ProposalV1 {
        val response = """{"protocol_version":"${S4OneShotProposalParser.RESPONSE_VERSION}","red_point_id":"rp-1","action":"CORRECTED","patch":${patch.replace("__MEASURE__", measure.toString())},"reason":"局部证据支持修正。"}"""
        val result = assertIs<S4ProposalParseResult.Accepted>(
            S4OneShotProposalParser.parse(response, "rp-1"),
        )
        assertEquals(VerificationAction.CORRECTED, result.proposal.action)
        return result.proposal
    }

    private fun observationJson(id: String = "o-acc", glyph: String = "natural"): String =
        """{"id":"$id","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.95,"event_ids":["n1"],"glyph":"$glyph"}"""

    @Test
    fun replaceEventMapsAllFieldsAndKeepsCompleteReplacementEvent() {
        val proposal = acceptedProposal(
            """{"kind":"replace_event","measure_number":__MEASURE__,"event_id":"n1","replacement":${eventJson()}}""",
        )
        val dto = assertIs<S4ProposalPatchV1.ReplaceEvent>(proposal.patch)
        val mapped = S4ProposalPatchMapper.map(dto)
        val expected = S4Patch.ReplaceEvent(
            measureNumber = 12,
            eventId = "n1",
            replacement = dto.replacement,
        )

        assertEquals(expected, mapped)
        val replace = assertIs<S4Patch.ReplaceEvent>(mapped)
        assertSame(dto.replacement, replace.replacement)
        assertEquals("E", replace.replacement.step)
        assertEquals(-1, replace.replacement.alter)
        assertEquals(4, replace.replacement.octave)
        assertEquals("1/8", replace.replacement.duration)
        assertEquals("eighth", replace.replacement.type)
        assertEquals(1, replace.replacement.dots)
        assertEquals("1/8", replace.replacement.onset)
        assertEquals(Tie(start = true, stop = false), replace.replacement.tie)
        assertEquals(Slur(start = true, stop = false, kind = "hammer"), replace.replacement.slur)
        assertEquals(Tuplet(actual = 3, normal = 2), replace.replacement.tuplet)
        assertEquals("hammer", replace.replacement.slur?.kind)
        assertEquals("normal", replace.replacement.notehead)
        assertEquals("3", replace.replacement.fingerLeft)
        assertEquals("i", replace.replacement.fingerRight)
        assertEquals("legato", replace.replacement.tech)
        assertEquals(BBox(0.1, 0.2, 0.3, 0.4), replace.replacement.bbox)
        assertEquals(0.95, replace.replacement.confidence)
    }

    @Test
    fun insertEventMapsMeasureIndexAndCompleteEventWithoutRenumbering() {
        val proposal = acceptedProposal(
            """{"kind":"insert_event","measure_number":__MEASURE__,"index":2,"event":${eventJson("new-note")}}""",
            measure = 0,
        )
        val dto = assertIs<S4ProposalPatchV1.InsertEvent>(proposal.patch)
        val mapped = S4ProposalPatchMapper.map(dto)

        assertEquals(S4Patch.InsertEvent(measureNumber = 0, index = 2, event = dto.event), mapped)
        val insert = assertIs<S4Patch.InsertEvent>(mapped)
        assertSame(dto.event, insert.event)
        assertEquals("new-note", insert.event.id)
    }

    @Test
    fun removeEventMapsMeasureAndEventIdOnly() {
        val proposal = acceptedProposal(
            """{"kind":"remove_event","measure_number":__MEASURE__,"event_id":"n1"}""",
        )
        val dto = assertIs<S4ProposalPatchV1.RemoveEvent>(proposal.patch)
        val mapped = S4ProposalPatchMapper.map(dto)

        assertEquals(S4Patch.RemoveEvent(measureNumber = 12, eventId = "n1"), mapped)
        assertEquals("n1", assertIs<S4Patch.RemoveEvent>(mapped).eventId)
    }

    @Test
    fun removeUnknownSymbolMapsMeasureAndSymbolIdOnly() {
        val proposal = acceptedProposal(
            """{"kind":"remove_unknown_symbol","measure_number":__MEASURE__,"symbol_id":"sym-1"}""",
            measure = 27,
        )
        val dto = assertIs<S4ProposalPatchV1.RemoveUnknownSymbol>(proposal.patch)
        val mapped = S4ProposalPatchMapper.map(dto)

        assertEquals(S4Patch.RemoveUnknownSymbol(measureNumber = 27, symbolId = "sym-1"), mapped)
        assertEquals("sym-1", assertIs<S4Patch.RemoveUnknownSymbol>(mapped).symbolId)
    }

    @Test
    fun accidentalObservationReplaceAndRemoveMapStrictlyWithoutChangingIdentity() {
        val replace = acceptedProposal(
            """{"kind":"replace_accidental_observation","measure_number":__MEASURE__,"observation_id":"o-acc","replacement":${observationJson()}}""",
            measure = 5,
        )
        val replaceDto = assertIs<S4ProposalPatchV1.ReplaceAccidentalObservation>(replace.patch)
        val replaceMapped = assertIs<S4Patch.ReplaceAccidentalObservation>(
            S4ProposalPatchMapper.map(replaceDto),
        )
        assertEquals(5, replaceMapped.measureNumber)
        assertEquals("o-acc", replaceMapped.observationId)
        assertSame(replaceDto.replacement, replaceMapped.replacement)
        assertEquals("natural", replaceMapped.replacement.glyph)
        assertEquals(listOf("n1"), replaceMapped.replacement.eventIds)

        val remove = acceptedProposal(
            """{"kind":"remove_accidental_observation","measure_number":__MEASURE__,"observation_id":"o-acc"}""",
            measure = 5,
        )
        val removeDto = assertIs<S4ProposalPatchV1.RemoveAccidentalObservation>(remove.patch)
        assertEquals(
            S4Patch.RemoveAccidentalObservation(5, "o-acc"),
            S4ProposalPatchMapper.map(removeDto),
        )
    }

    @Test
    fun mapperDoesNotRepairObservationIdentityOrNormalizeObservationIds() {
        val dto = S4ProposalPatchV1.ReplaceAccidentalObservation(
            measureNumber = -3,
            observationId = " ",
            replacement = AccidentalObservation("o-acc", BBox(0.1, 0.2, 0.3, 0.4), 0.95, listOf("n1"), "flat"),
        )
        assertEquals(
            S4Patch.ReplaceAccidentalObservation(-3, " ", dto.replacement),
            S4ProposalPatchMapper.map(dto),
        )
        assertEquals(
            S4Patch.RemoveAccidentalObservation(-3, " "),
            S4ProposalPatchMapper.map(S4ProposalPatchV1.RemoveAccidentalObservation(-3, " ")),
        )
    }

    @Test
    fun mapperOnlyMapsPatchAndDoesNotNormalizeZeroOrNegativeMeasure() {
        val event = RecognitionEvent(
            id = "new-note", kind = "note", step = "C", alter = 0, octave = 4,
            duration = "1/4", type = "quarter", dots = 0, rest = false, grace = false,
            voice = "1", staff = 1, onset = "0", tie = null, slur = null, tuplet = null,
            notehead = null, fingerLeft = null, fingerRight = null, tech = null,
            bbox = BBox(0.0, 0.0, 0.5, 0.5), confidence = 0.8,
        )
        val dto = S4ProposalPatchV1.InsertEvent(measureNumber = -3, index = 0, event = event)

        val mapped = S4ProposalPatchMapper.map(dto)

        assertEquals(S4Patch.InsertEvent(measureNumber = -3, index = 0, event = event), mapped)
    }

    @Test
    fun mappingIsRepeatableAndDoesNotCarryProposalBindingOrReason() {
        val proposal = acceptedProposal(
            """{"kind":"remove_unknown_symbol","measure_number":1,"symbol_id":"sym-9"}""",
            measure = 1,
        )
        val dto = assertIs<S4ProposalPatchV1.RemoveUnknownSymbol>(proposal.patch)

        val first = S4ProposalPatchMapper.map(dto)
        val second = S4ProposalPatchMapper.map(dto)

        assertEquals(first, second)
        assertEquals(S4Patch.RemoveUnknownSymbol(1, "sym-9"), first)
        assertEquals("rp-1", proposal.redPointId)
        assertEquals("局部证据支持修正。", proposal.reason)
    }
}
