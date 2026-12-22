package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.FingerRightObservation
import com.guitarscore.core.recognition.contracts.OctaveShiftObservation
import com.guitarscore.core.recognition.contracts.Slur
import com.guitarscore.core.recognition.contracts.StemObservation
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.contracts.TupletGroupObservation
import com.guitarscore.core.recognition.contracts.VoltaObservation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LineResultParserTest {
    private val cropHash = "a".repeat(64)

    private fun fullLineJson(): String = """
        {
          "schema_version": "recognition.line_result/1.0",
          "system_id": "p001-s01",
          "crop_sha256": "$cropHash",
          "model_id": "fake-vision",
          "model_version": "2026-12-22",
          "prompt_version": "v21-s2-test-1",
          "coordinate_space": "line_crop_normalized",
          "clef": {"sign": "G", "line": 2, "octave_change": -1},
          "key": {"fifths": -1, "mode": "minor"},
          "time": {"beats": 3, "beat_type": 4},
          "measures": [
            {
              "number": 1,
              "barline_end": "repeat_backward",
              "attributes": {
                "clef": {"sign": "F", "line": 4, "octave_change": 0},
                "key": {"fifths": 2, "mode": "major"},
                "time": {"beats": 6, "beat_type": 8}
              },
              "events": [
                {
                  "id": "n1", "kind": "note", "step": "E", "alter": -1, "octave": 4,
                  "duration": "1/8", "type": "eighth", "dots": 0, "rest": false, "grace": false,
                  "voice": "1", "staff": 1, "onset": "0",
                  "tie": {"start": true, "stop": false},
                  "slur": {"start": true, "stop": false, "kind": "hammer"},
                  "tuplet": {"actual": 3, "normal": 2},
                  "notehead": "normal", "finger_left": "3", "finger_right": "i", "tech": "legato",
                  "bbox": [0.1, 0.2, 0.3, 0.4], "confidence": 0.95
                }
              ],
              "texts": [
                {"id": "t1", "kind": "instruction", "text": "P.M.", "bbox": [0.2, 0.1, 0.4, 0.2], "confidence": 0.9}
              ],
              "unknown_symbols": [
                {"id": "u1", "bbox": [0.5, 0.5, 0.6, 0.6], "description": null, "confidence": 0.4}
              ],
              "warnings": ["sample warning"]
            }
          ],
          "uncertainties": [
            {
              "id": "q1", "measure": 1, "event_id": "n1", "bbox": [0.1, 0.2, 0.3, 0.4],
              "reason": "finger unclear", "kind": "illegible"
            }
          ]
        }
    """.trimIndent()

    private fun nullableLineJson(): String = """
        {
          "schema_version": "recognition.line_result/1.0",
          "system_id": "p001-s01",
          "crop_sha256": "$cropHash",
          "model_id": "fake-vision",
          "model_version": null,
          "prompt_version": "v21-s2-test-1",
          "coordinate_space": "line_crop_normalized",
          "clef": {"sign": "G", "line": 2, "octave_change": -1},
          "key": {"fifths": 0, "mode": null},
          "time": {"beats": 4, "beat_type": 4},
          "measures": [
            {
              "number": 0,
              "barline_end": "unknown",
              "attributes": null,
              "events": [
                {
                  "id": "e0", "kind": "rest", "step": null, "alter": null, "octave": null,
                  "duration": null, "type": null, "dots": 0, "rest": true, "grace": false,
                  "voice": "1", "staff": 1, "onset": null,
                  "tie": null, "slur": null, "tuplet": null,
                  "notehead": null, "finger_left": null, "finger_right": null, "tech": null,
                  "bbox": [0.0, 0.0, 1.0, 1.0], "confidence": 1
                }
              ],
              "texts": [],
              "unknown_symbols": [],
              "warnings": []
            }
          ],
          "uncertainties": [
            {"id": "q0", "measure": null, "event_id": null, "bbox": null, "reason": "unreadable", "kind": "missing_evidence"}
          ]
        }
    """.trimIndent()

    private val allObservations = """
        [
          {"id":"o1","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"glyph":"double_sharp","event_ids":["n1"]},
          {"id":"o2","kind":"stem","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"direction":"up","event_ids":["n1"]},
          {"id":"o3","kind":"finger_left","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"value":"2","event_ids":["n1"]},
          {"id":"o4","kind":"finger_right","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"value":"i","event_ids":["n1"]},
          {"id":"o5","kind":"barre","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"fret":null,"from_string":null,"to_string":null,"position_label":"II","event_ids":[]},
          {"id":"o6","kind":"volta","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"ending_number":1,"event_ids":[]},
          {"id":"o7","kind":"tuplet_group","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"actual":3,"normal":2,"event_ids":["n1"]},
          {"id":"o8","kind":"octave_shift","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"direction":"down","octaves":2,"event_ids":["n1"]}
        ]
    """.trimIndent()

    private fun line11Json(observations: String = allObservations, base: String = fullLineJson()): String =
        base.replaceFirst("\"recognition.line_result/1.0\"", "\"recognition.line_result/1.1\"")
            .replaceFirst("\"uncertainties\": [", "\"observations\": $observations,\n          \"uncertainties\": [")

    private fun assertRejected(
        json: String,
        expectedPath: String,
        expectedDetail: String? = null,
    ) {
        val e = assertFailsWith<LineResultParseException> { LineResultParser.parse(json) }
        assertEquals(expectedPath, e.path, "unexpected failure path: ${e.message}")
        if (expectedDetail != null) assertTrue(expectedDetail in e.message!!, e.message)
    }

    @Test
    fun parsesCompleteLineResultWithoutLosingFields() {
        val r = LineResultParser.parse(fullLineJson())
        assertEquals("p001-s01", r.systemId)
        assertEquals(cropHash, r.cropSha256)
        assertEquals("recognition.line_result/1.0", r.schemaVersion)
        assertEquals("line_crop_normalized", r.coordinateSpace)
        assertEquals("G", r.clef.sign)
        assertEquals(-1, r.clef.octaveChange)
        assertEquals(-1, r.key.fifths)
        assertEquals("minor", r.key.mode)
        assertEquals(3, r.time.beats)
        assertEquals(4, r.time.beatType)
        val m = r.measures.single()
        assertEquals(1, m.number)
        assertEquals("repeat_backward", m.barlineEnd)
        val attributes = m.attributes!!
        assertEquals("F", attributes.clef.sign)
        assertEquals(6, attributes.time.beats)
        val e = m.events.single()
        assertEquals("n1", e.id)
        assertEquals("E", e.step)
        assertEquals(-1, e.alter)
        assertEquals(4, e.octave)
        assertEquals("1/8", e.duration)
        assertEquals("eighth", e.type)
        assertEquals("0", e.onset)
        assertEquals(Tie(true, false), e.tie)
        assertEquals(Slur(true, false, "hammer"), e.slur)
        assertEquals(Tuplet(3, 2), e.tuplet)
        assertEquals("normal", e.notehead)
        assertEquals("3", e.fingerLeft)
        assertEquals("i", e.fingerRight)
        assertEquals("legato", e.tech)
        assertEquals(BBox(0.1, 0.2, 0.3, 0.4), e.bbox)
        assertEquals(0.95, e.confidence)
        assertEquals("P.M.", m.texts.single().text)
        assertEquals("u1", m.unknownSymbols.single().id)
        assertNull(m.unknownSymbols.single().description)
        assertEquals(listOf("sample warning"), m.warnings)
        assertEquals("q1", r.uncertainties.single().id)
        assertEquals("illegible", r.uncertainties.single().kind)
    }

    @Test
    fun distinguishesNullableFieldsFromMissingFields() {
        val r = LineResultParser.parse(nullableLineJson())
        assertNull(r.modelVersion)
        assertNull(r.key.mode)
        assertNull(r.measures.single().attributes)
        val e = r.measures.single().events.single()
        assertNull(e.step)
        assertNull(e.alter)
        assertNull(e.octave)
        assertNull(e.duration)
        assertNull(e.type)
        assertNull(e.onset)
        assertNull(e.tie)
        assertNull(e.slur)
        assertNull(e.tuplet)
        assertNull(e.notehead)
        assertNull(e.fingerLeft)
        assertNull(e.fingerRight)
        assertNull(e.tech)
        val u = r.uncertainties.single()
        assertNull(u.measure)
        assertNull(u.eventId)
        assertNull(u.bbox)
    }

    @Test
    fun rejectsMarkdownFenceAndTrailingProse() {
        val fenced = "```json\n${nullableLineJson()}\n```"
        val e1 = assertFailsWith<LineResultParseException> { LineResultParser.parse(fenced) }
        assertEquals("$", e1.path)
        val e2 = assertFailsWith<LineResultParseException> { LineResultParser.parse(nullableLineJson() + "\n以上是结果") }
        assertEquals("$", e2.path)
    }

    @Test
    fun rejectsMissingRequiredFieldsEvenWhenNullable() {
        val missingTech = nullableLineJson().replaceFirst("\"tech\": null,", "")
        assertRejected(
            missingTech,
            "$.measures[0].events[0]",
            "缺少必填字段 tech",
        )
    }

    @Test
    fun rejectsFieldsOutsideSchemaAtNestedLevels() {
        val extra = fullLineJson().replaceFirst("\"confidence\": 0.95", "\"confidence\": 0.95, \"unexpected\": 1")
        assertRejected(
            extra,
            "$.measures[0].events[0]",
            "多出字段 unexpected",
        )
        val extraUncertainty = fullLineJson().replaceFirst(
            "\"kind\": \"illegible\"",
            "\"kind\": \"illegible\", \"source\": \"model\"",
        )
        assertRejected(
            extraUncertainty,
            "$.uncertainties[0]",
            "多出字段 source",
        )
    }

    @Test
    fun rejectsDuplicateKeysAndMalformedJson() {
        val duplicate = fullLineJson().replaceFirst("{", "{\"model_id\": \"first\",")
        val e = assertFailsWith<LineResultParseException> { LineResultParser.parse(duplicate) }
        assertEquals("$", e.path)
        assertTrue("重复键 'model_id'" in e.message!!)

        val trailingComma = fullLineJson().replaceFirst("\"measures\": [", "\"measures\": [,")
        val e2 = assertFailsWith<LineResultParseException> { LineResultParser.parse(trailingComma) }
        assertEquals("$", e2.path)
        assertTrue("非法字符" in e2.message!! || "期待" in e2.message!!)

        val nan = fullLineJson().replaceFirst("\"confidence\": 0.95", "\"confidence\": NaN")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(nan) }
    }

    @Test
    fun rejectsInvalidEnumsAndSchemaVersion() {
        assertRejected(
            fullLineJson().replaceFirst("\"kind\": \"illegible\"", "\"kind\": \"guess\""),
            "$.uncertainties[0].kind",
            "非法值 'guess'",
        )
        assertRejected(
            fullLineJson().replaceFirst("recognition.line_result/1.0", "recognition.line_result/2.0"),
            "$.schema_version",
            "不支持的值",
        )
        assertRejected(
            fullLineJson().replaceFirst("\"kind\": \"instruction\"", "\"kind\": \"mystery\""),
            "$.measures[0].texts[0].kind",
            "非法值 'mystery'",
        )
    }

    @Test
    fun rejectsOutOfRangeAndNonIntegralNumbers() {
        assertRejected(
            fullLineJson().replaceFirst("\"confidence\": 0.95", "\"confidence\": 1.01"),
            "$.measures[0].events[0].confidence",
            "超出范围",
        )
        assertRejected(
            fullLineJson().replaceFirst("\"staff\": 1", "\"staff\": 1.5"),
            "$.measures[0].events[0].staff",
            "期待整数",
        )
        assertRejected(
            fullLineJson().replaceFirst("\"beats\": 3", "\"beats\": 0"),
            "$.time.beats",
            "超出范围",
        )
        assertRejected(
            fullLineJson().replaceFirst("\"octave\": 4", "\"octave\": 10"),
            "$.measures[0].events[0].octave",
            "超出范围",
        )
    }

    @Test
    fun rejectsInvalidPatternsAndBounds() {
        assertRejected(
            fullLineJson().replaceFirst("\"duration\": \"1/8\"", "\"duration\": \"1/0\""),
            "$.measures[0].events[0].duration",
            "有理数",
        )
        assertRejected(
            fullLineJson().replaceFirst(cropHash, cropHash.uppercase()),
            "$.crop_sha256",
            "64 位",
        )
        assertRejected(
            fullLineJson().replaceFirst("[0.1, 0.2, 0.3, 0.4]", "[0.5, 0.2, 0.3, 0.4]"),
            "$.measures[0].events[0].bbox",
            "x1>x0",
        )
        assertRejected(
            fullLineJson().replaceFirst("\"bbox\": [0.1, 0.2, 0.3, 0.4]", "\"bbox\": [0.1, 0.2, 0.3, 1.1]"),
            "$.measures[0].events[0].bbox[3]",
            "[0,1]",
        )
        assertRejected(
            fullLineJson().replaceFirst("\"finger_left\": \"3\"", "\"finger_left\": \"5\""),
            "$.measures[0].events[0].finger_left",
            "只允许",
        )
    }

    @Test
    fun rejectsInputOverConfiguredSizeBeforeParsing() {
        val e = assertFailsWith<LineResultParseException> {
            LineResultParser.parse(nullableLineJson(), maxChars = 10)
        }
        assertEquals("$", e.path)
        assertTrue("上限" in e.message!!)
    }

    @Test
    fun parsesLineResult11WithAllEightObservationKinds() {
        val r = LineResultParser.parse(line11Json())
        assertEquals("recognition.line_result/1.1", r.schemaVersion)
        assertEquals(8, r.observations.size)
        assertEquals("double_sharp", assertIs<AccidentalObservation>(r.observations[0]).glyph)
        assertEquals("up", assertIs<StemObservation>(r.observations[1]).direction)
        assertEquals("2", assertIs<FingerLeftObservation>(r.observations[2]).value)
        assertEquals("i", assertIs<FingerRightObservation>(r.observations[3]).value)
        val barre = assertIs<BarreObservation>(r.observations[4])
        assertEquals(null, barre.fret)
        assertEquals("II", barre.positionLabel)
        assertTrue(barre.eventIds.isEmpty())
        assertEquals(1, assertIs<VoltaObservation>(r.observations[5]).endingNumber)
        assertEquals(3, assertIs<TupletGroupObservation>(r.observations[6]).actual)
        assertEquals(2, assertIs<TupletGroupObservation>(r.observations[6]).normal)
        assertEquals("down", assertIs<OctaveShiftObservation>(r.observations[7]).direction)
    }

    @Test
    fun lineResult10RejectsObservationsAnd11RequiresObservations() {
        assertRejected(
            fullLineJson().replaceFirst("\"uncertainties\": [", "\"observations\": [],\n          \"uncertainties\": ["),
            "$",
            "多出字段 observations",
        )
        assertRejected(
            fullLineJson().replaceFirst("recognition.line_result/1.0", "recognition.line_result/1.1"),
            "$",
            "缺少必填字段 observations",
        )
    }

    @Test
    fun rejectsDuplicateObservationIdAndDanglingEventReference() {
        assertRejected(
            line11Json("""[
              {"id":"dup","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"glyph":"sharp","event_ids":["n1"]},
              {"id":"dup","kind":"stem","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"direction":"up","event_ids":["n1"]}
            ]"""),
            "$.observations[1].id",
            "重复",
        )
        assertRejected(
            line11Json("""[
              {"id":"dangling","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"glyph":"sharp","event_ids":["missing"]}
            ]"""),
            "$.observations[0].event_ids[0]",
            "不存在的事件",
        )
    }

    @Test
    fun noteOnlyObservationRejectsRestButTupletMayReferenceRest() {
        assertRejected(
            line11Json("""[
              {"id":"bad","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"glyph":"sharp","event_ids":["e0"]}
            ]""", nullableLineJson()),
            "$.observations[0].event_ids[0]",
            "只能引用 note",
        )
        val r = LineResultParser.parse(line11Json("""[
          {"id":"t","kind":"tuplet_group","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"actual":3,"normal":2,"event_ids":["e0"]}
        ]""", nullableLineJson()))
        assertEquals(1, r.observations.size)
        assertTrue("e0" in r.observations.single().eventIds)
    }

    @Test
    fun rejectsInvalidObservationEnumAndDuplicateEventIds() {
        assertRejected(
            line11Json("""[
              {"id":"s","kind":"stem","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"direction":"both","event_ids":["n1"]}
            ]"""),
            "$.observations[0].direction",
            "非法值",
        )
        assertRejected(
            line11Json("""[
              {"id":"o","kind":"accidental","bbox":[0.1,0.2,0.3,0.4],"confidence":0.8,"glyph":"sharp","event_ids":["n1","n1"]}
            ]"""),
            "$.observations[0].event_ids",
            "重复事件引用",
        )
    }
}
