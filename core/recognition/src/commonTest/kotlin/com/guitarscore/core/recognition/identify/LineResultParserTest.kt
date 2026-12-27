package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.FingerRightObservation
import com.guitarscore.core.recognition.contracts.GlissandoObservation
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
    fun acceptsOptionalSlurDirectionWhileOldPayloadsStayValid() {
        val old = LineResultParser.parse(fullLineJson())
        assertEquals(Slur(true, false, "hammer", null), old.measures.single().events.single().slur)

        val directed = fullLineJson().replace(
            "\"slur\": {\"start\": true, \"stop\": false, \"kind\": \"hammer\"}",
            "\"slur\": {\"start\": true, \"stop\": false, \"kind\": \"hammer\", \"direction\": \"above\"}",
        )
        assertTrue(directed != fullLineJson())
        val parsed = LineResultParser.parse(directed)
        assertEquals("above", parsed.measures.single().events.single().slur!!.direction)

        val invalid = directed.replace("\"direction\": \"above\"", "\"direction\": \"sideways\"")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(invalid) }
    }

    @Test
    fun acceptsOptionalTieDirectionWhileOldPayloadsStayValid() {
        val old = LineResultParser.parse(fullLineJson())
        assertEquals(Tie(true, false, null), old.measures.single().events.single().tie)

        val directed = fullLineJson().replace(
            "\"tie\": {\"start\": true, \"stop\": false}",
            "\"tie\": {\"start\": true, \"stop\": false, \"direction\": \"below\"}",
        )
        assertTrue(directed != fullLineJson())
        val parsed = LineResultParser.parse(directed)
        assertEquals("below", parsed.measures.single().events.single().tie!!.direction)

        val invalid = directed.replace("\"direction\": \"below\"", "\"direction\": \"inside\"")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(invalid) }
    }

    @Test
    fun acceptsOptionalTupletBracketWhileOldPayloadsStayValid() {
        val old = LineResultParser.parse(fullLineJson())
        assertEquals(Tuplet(3, 2, null), old.measures.single().events.single().tuplet)

        val bracketed = fullLineJson().replace(
            "\"tuplet\": {\"actual\": 3, \"normal\": 2}",
            "\"tuplet\": {\"actual\": 3, \"normal\": 2, \"bracket\": false}",
        )
        assertTrue(bracketed != fullLineJson())
        val parsed = LineResultParser.parse(bracketed)
        assertEquals(false, parsed.measures.single().events.single().tuplet!!.bracket)

        val invalid = bracketed.replace("\"bracket\": false", "\"bracket\": \"yes\"")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(invalid) }
    }

    @Test
    fun acceptsOptionalGraceSlashWhileOldPayloadsStayValid() {
        // Old 1.1 payloads without grace_slash stay valid and parse as null.
        val old = LineResultParser.parse(fullLineJson())
        assertNull(old.measures.single().events.single().graceSlash)

        val graceTrue = fullLineJson().replace(
            "\"grace\": false,",
            "\"grace\": true, \"grace_slash\": true,",
        )
        assertTrue(graceTrue != fullLineJson())
        assertEquals(true, LineResultParser.parse(graceTrue).measures.single().events.single().graceSlash)

        val graceFalse = graceTrue.replace("\"grace_slash\": true", "\"grace_slash\": false")
        assertEquals(false, LineResultParser.parse(graceFalse).measures.single().events.single().graceSlash)

        val explicitNull = graceTrue.replace("\"grace_slash\": true", "\"grace_slash\": null")
        assertNull(LineResultParser.parse(explicitNull).measures.single().events.single().graceSlash)

        val invalidType = graceTrue.replace("\"grace_slash\": true", "\"grace_slash\": \"yes\"")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(invalidType) }

        // Non-grace events must not carry a non-null slash.
        val nonGrace = fullLineJson().replace(
            "\"grace\": false,",
            "\"grace\": false, \"grace_slash\": true,",
        )
        assertFailsWith<LineResultParseException> { LineResultParser.parse(nonGrace) }
    }

    @Test
    fun acceptsOptionalDynamicWhileOldPayloadsStayValid() {
        // Old 1.1 payloads without dynamic stay valid and parse as null.
        val old = LineResultParser.parse(fullLineJson())
        assertNull(old.measures.single().events.single().dynamic)

        val withDynamic = fullLineJson().replace("\"grace\": false,", "\"grace\": false, \"dynamic\": \"mf\",")
        assertTrue(withDynamic != fullLineJson())
        assertEquals("mf", LineResultParser.parse(withDynamic).measures.single().events.single().dynamic)

        val explicitNull = withDynamic.replace("\"dynamic\": \"mf\"", "\"dynamic\": null")
        assertNull(LineResultParser.parse(explicitNull).measures.single().events.single().dynamic)

        for (symbol in listOf("p", "pp", "ppp", "mp", "mf", "f", "ff", "fff")) {
            val text = withDynamic.replace("\"mf\"", "\"$symbol\"")
            assertEquals(symbol, LineResultParser.parse(text).measures.single().events.single().dynamic)
        }
        val unknown = withDynamic.replace("\"dynamic\": \"mf\"", "\"dynamic\": \"fffx\"")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(unknown) }
        val invalidType = withDynamic.replace("\"dynamic\": \"mf\"", "\"dynamic\": 3")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(invalidType) }
    }

    @Test
    fun acceptsOptionalArticulationsWhileOldPayloadsStayValid() {
        // Old 1.1 payloads without articulations stay valid and parse as null.
        val old = LineResultParser.parse(fullLineJson())
        assertNull(old.measures.single().events.single().articulations)

        val withTenuto = fullLineJson().replace(
            "\"grace\": false,",
            "\"grace\": false, \"articulations\": [\"tenuto\"],",
        )
        assertTrue(withTenuto != fullLineJson())
        assertEquals(
            listOf("tenuto"),
            LineResultParser.parse(withTenuto).measures.single().events.single().articulations,
        )
        val explicitNull = withTenuto.replace(
            "\"articulations\": [\"tenuto\"]", "\"articulations\": null",
        )
        assertNull(LineResultParser.parse(explicitNull).measures.single().events.single().articulations)
        val multi = withTenuto.replace(
            "\"articulations\": [\"tenuto\"]",
            "\"articulations\": [\"tenuto\", \"accent\"]",
        )
        assertEquals(
            listOf("tenuto", "accent"),
            LineResultParser.parse(multi).measures.single().events.single().articulations,
        )
        val unknown = withTenuto.replace("\"tenuto\"", "\"sforzando\"")
        assertFailsWith<LineResultParseException> { LineResultParser.parse(unknown) }
        val duplicate = withTenuto.replace(
            "\"articulations\": [\"tenuto\"]",
            "\"articulations\": [\"tenuto\", \"tenuto\"]",
        )
        assertFailsWith<LineResultParseException> { LineResultParser.parse(duplicate) }
        val invalidType = withTenuto.replace(
            "\"articulations\": [\"tenuto\"]", "\"articulations\": \"tenuto\"",
        )
        assertFailsWith<LineResultParseException> { LineResultParser.parse(invalidType) }
    }

    @Test
    fun acceptsOptionalTempoWhileOldPayloadsStayValid() {
        // Old 1.1 payloads without tempo stay valid and parse as null.
        val old = LineResultParser.parse(line11Json())
        assertNull(old.measures.single().tempo)

        val tempoJson = "\"tempo\": {\"id\":\"tempo-001\",\"bpm\":60,\"beat_unit\":\"quarter\"," +
            "\"qualifier\":\"Moderate\",\"bbox\":[0.1,0,0.4,0.05],\"confidence\":0.9}"
        val withTempo = line11Json(base = fullLineJson().replace(
            "\"warnings\": [\"sample warning\"]",
            "\"warnings\": [\"sample warning\"],\n              $tempoJson",
        ))
        val tempo = LineResultParser.parse(withTempo).measures.single().tempo!!
        assertEquals("tempo-001", tempo.id)
        assertEquals(60.0, tempo.bpm)
        assertEquals("quarter", tempo.beatUnit)
        assertEquals("Moderate", tempo.qualifier)
        assertEquals(0.1, tempo.bbox.x0)
        assertEquals(0.9, tempo.confidence)

        val nullQualifier = LineResultParser.parse(withTempo.replace("\"Moderate\"", "null"))
        assertNull(nullQualifier.measures.single().tempo!!.qualifier)

        // All printed beat units in the published enum are accepted.
        for (unit in listOf("whole", "half", "quarter", "eighth", "16th", "32nd", "64th")) {
            val parsed = LineResultParser.parse(withTempo.replace("\"quarter\"", "\"$unit\""))
            assertEquals(unit, parsed.measures.single().tempo!!.beatUnit)
        }

        val invalidUnit = withTempo.replace("\"quarter\"", "\"semiquaver\"")
        assertRejected(invalidUnit, "$.measures[0].tempo.beat_unit")
        val zeroBpm = withTempo.replace("\"bpm\":60", "\"bpm\":0")
        assertRejected(zeroBpm, "$.measures[0].tempo.bpm")
        val tooFast = withTempo.replace("\"bpm\":60", "\"bpm\":601")
        assertRejected(tooFast, "$.measures[0].tempo.bpm")
        val longQualifier = withTempo.replace("\"Moderate\"", "\"${"A".repeat(65)}\"")
        assertRejected(longQualifier, "$.measures[0].tempo.qualifier")
        val extraKey = withTempo.replace("\"confidence\":0.9", "\"confidence\":0.9,\"unexpected\":1")
        assertRejected(extraKey, "$.measures[0].tempo")
        val invalidType = line11Json(base = fullLineJson().replace(
            "\"warnings\": [\"sample warning\"]",
            "\"warnings\": [\"sample warning\"],\n              \"tempo\": []",
        ))
        assertRejected(invalidType, "$.measures[0].tempo")
        // Explicit null is accepted just like omission.
        val explicitNull = line11Json(base = fullLineJson().replace(
            "\"warnings\": [\"sample warning\"]",
            "\"warnings\": [\"sample warning\"],\n              \"tempo\": null",
        ))
        assertNull(LineResultParser.parse(explicitNull).measures.single().tempo)
    }

    @Test
    fun acceptsOptionalHairpinsWhileOldPayloadsStayValid() {
        // Old 1.1 payloads without hairpins stay valid and read as empty.
        assertTrue(LineResultParser.parse(line11Json()).hairpins.isEmpty())

        val hp = """{"id":"hairpin-001","kind":"crescendo","from_measure_index":0,"to_measure_index":0,"from_x":0.1,"to_x":0.4,"bbox":[0.1,0.9,0.4,1.0],"confidence":0.77}"""
        fun withHairpins(json: String): String = line11Json(base = fullLineJson().replace(
            "\"uncertainties\": [",
            "\"hairpins\": $json,\n          \"uncertainties\": [",
        ))
        val parsed = LineResultParser.parse(withHairpins("[$hp]"))
        val hairpin = parsed.hairpins.single()
        assertEquals("hairpin-001", hairpin.id)
        assertEquals("crescendo", hairpin.kind)
        assertEquals(0, hairpin.fromMeasureIndex)
        assertEquals(0, hairpin.toMeasureIndex)
        assertEquals(0.1, hairpin.fromX)
        assertEquals(0.4, hairpin.toX)
        assertEquals(0.77, hairpin.confidence)
        assertEquals(0.9, hairpin.bbox.y0)

        assertRejected(withHairpins("[$hp]").replace("\"crescendo\"", "\"sforzando\""), "$.hairpins[0].kind")
        assertRejected(withHairpins("[$hp]").replace("\"from_measure_index\":0", "\"from_measure_index\":5"), "$.hairpins[0].from_measure_index")
        assertRejected(withHairpins("[$hp]").replace("\"to_measure_index\":0", "\"to_measure_index\":1"), "$.hairpins[0].to_measure_index")
        assertRejected(withHairpins("[$hp]").replace("\"from_x\":0.1", "\"from_x\":0.5"), "$.hairpins[0].to_x")
        assertRejected(withHairpins("[$hp]").replace("\"confidence\":0.77", "\"confidence\":0.77,\"extra\":1"), "$.hairpins[0]")
        assertRejected(withHairpins("[$hp,$hp]"), "$.hairpins[1].id")
        assertRejected(withHairpins("{}"), "$.hairpins")
        // 1.0 has no hairpins property: adding one is an extra root field.
        val oneOh = fullLineJson().replace(
            "\"uncertainties\": [",
            "\"hairpins\": [$hp],\n          \"uncertainties\": [",
        )
        assertRejected(oneOh, "$")
    }

    @Test
    fun acceptsOptionalTechniqueTextsWhileOldPayloadsStayValid() {
        // Old 1.1 payloads without technique_texts stay valid and read as empty.
        assertTrue(LineResultParser.parse(line11Json()).techniqueTexts.isEmpty())

        val tt = """{"id":"technique-001","text":"P.M.","from_measure_index":0,"to_measure_index":0,"from_x":0.1,"to_x":0.4,"bbox":[0.1,0.9,0.4,1.0],"confidence":0.77}"""
        fun withTechniqueTexts(json: String): String = line11Json(base = fullLineJson().replace(
            "\"uncertainties\": [",
            "\"technique_texts\": $json,\n          \"uncertainties\": [",
        ))
        val parsed = LineResultParser.parse(withTechniqueTexts("[$tt]"))
        val mark = parsed.techniqueTexts.single()
        assertEquals("technique-001", mark.id)
        assertEquals("P.M.", mark.text)
        assertEquals(0, mark.fromMeasureIndex)
        assertEquals(0, mark.toMeasureIndex)
        assertEquals(0.1, mark.fromX)
        assertEquals(0.4, mark.toX)
        assertEquals(0.77, mark.confidence)
        assertEquals(0.9, mark.bbox.y0)

        assertRejected(withTechniqueTexts("[$tt]").replace("\"text\":\"P.M.\"", "\"text\":\"\""), "$.technique_texts[0].text")
        assertRejected(withTechniqueTexts("[$tt]").replace("\"from_measure_index\":0", "\"from_measure_index\":5"), "$.technique_texts[0].from_measure_index")
        assertRejected(withTechniqueTexts("[$tt]").replace("\"to_measure_index\":0", "\"to_measure_index\":5"), "$.technique_texts[0].to_measure_index")
        assertRejected(withTechniqueTexts("[$tt]").replace("\"to_x\":0.4", "\"to_x\":0.1"), "$.technique_texts[0].to_x")
        assertRejected(withTechniqueTexts("[$tt]").replace("\"confidence\":0.77", "\"confidence\":0.77,\"extra\":1"), "$.technique_texts[0]")
        assertRejected(withTechniqueTexts("[$tt,$tt]"), "$.technique_texts[1].id")
        assertRejected(withTechniqueTexts("{}"), "$.technique_texts")
        // 1.0 has no technique_texts property: adding one is an extra root field.
        val oneOh = fullLineJson().replace(
            "\"uncertainties\": [",
            "\"technique_texts\": [$tt],\n          \"uncertainties\": [",
        )
        assertRejected(oneOh, "$")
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


    private fun twoNoteLineJson(): String = fullLineJson().replace(
        """          "bbox": [0.1, 0.2, 0.3, 0.4], "confidence": 0.95
        }
      ],""",
        """          "bbox": [0.1, 0.2, 0.3, 0.4], "confidence": 0.95
        },
        {
          "id": "n2", "kind": "note", "step": "G", "alter": 0, "octave": 4,
          "duration": "1/8", "type": "eighth", "dots": 0, "rest": false, "grace": false,
          "voice": "1", "staff": 1, "onset": "1/8",
          "tie": null, "slur": null, "tuplet": null,
          "notehead": "normal", "finger_left": null, "finger_right": null, "tech": null,
          "bbox": [0.4, 0.2, 0.5, 0.4], "confidence": 0.95
        }
      ],""",
    )

    @Test
    fun parsesGlissandoObservationAndKeepsPurePrintedShape() {
        val complete = LineResultParser.parse(line11Json("""[
          {"id":"g1","kind":"glissando","bbox":[0.11,0.2,0.3,0.3],"confidence":0.82,
           "event_ids":["n1","n2"],"direction":"ascending","attachment":"complete","slope":-0.31}
        ]""", twoNoteLineJson()))
        val obs = assertIs<GlissandoObservation>(complete.observations.single())
        assertEquals(listOf("n1", "n2"), obs.eventIds)
        assertEquals("ascending", obs.direction)
        assertEquals("complete", obs.attachment)
        assertEquals(-0.31, obs.slope)
        val start = LineResultParser.parse(line11Json("""[
          {"id":"g2","kind":"glissando","bbox":[0.1,0.2,0.3,0.3],"confidence":0.8,
           "event_ids":["n1"],"direction":"descending","attachment":"start","slope":0.4}
        ]""", twoNoteLineJson()))
        assertEquals("start", assertIs<GlissandoObservation>(start.observations.single()).attachment)
    }

    @Test
    fun rejectsMalformedGlissandoEventCounts() {
        assertRejected(
            line11Json("""[
              {"id":"g","kind":"glissando","bbox":[0.1,0.2,0.3,0.3],"confidence":0.8,
               "event_ids":["n1"],"direction":"ascending","attachment":"complete","slope":-0.3}
            ]""", twoNoteLineJson()),
            "$.observations[0].event_ids",
            "complete 必须引用 2 个端点音符",
        )
        assertRejected(
            line11Json("""[
              {"id":"g","kind":"glissando","bbox":[0.1,0.2,0.3,0.3],"confidence":0.8,
               "event_ids":["n1","n2"],"direction":"ascending","attachment":"stop","slope":-0.3}
            ]""", twoNoteLineJson()),
            "$.observations[0].event_ids",
            "stop 必须引用唯一附着音符",
        )
        assertRejected(
            line11Json("""[
              {"id":"g","kind":"glissando","bbox":[0.1,0.2,0.3,0.3],"confidence":0.8,
               "event_ids":["n1","n2"],"direction":"sideways","attachment":"complete","slope":-0.3}
            ]""", twoNoteLineJson()),
            "$.observations[0].direction",
            "非法值",
        )
    }
}
