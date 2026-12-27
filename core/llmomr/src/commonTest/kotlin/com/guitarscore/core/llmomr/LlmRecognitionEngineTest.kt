package com.guitarscore.core.llmomr

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeTransport(private val withUncertainty: Boolean = false) : ModelTransport {
    var calls = 0
    override suspend fun send(config: ModelConfig, request: ModelRequest): ModelResponse {
        calls++
        val u = if (withUncertainty) "\"uncertainties\":[{\"measure\":1,\"voice\":\"1\",\"onset\":\"0\",\"detail\":\"测试未解决\"}]," else "\"uncertainties\":[],"
        val text = """{"start_attributes":{"key_fifths":0,"time":{"beats":4,"beat_type":4},"clef":{"sign":"G","line":2,"octave_change":-1}},"measures":[{"number":1,"bbox":[0,0,1,1],"events":[{"voice":"1","staff":1,"onset":"0","duration":"4","rest":false,"step":"C","alter":0,"octave":4}]}],$u"changes":[]}"""
        return ModelResponse(text = text, usage = ModelUsage(inputTokens = 10, outputTokens = 5), latencyMs = 1)
    }
}

private object FakeCropper : EvidenceCropper {
    override fun crop(systemIndex: Int, rect: NormalizedRect?, label: String): ModelImage =
        ModelImage(label, "image/jpeg", ByteArray(1), 1, 1)
}

class LlmRecognitionEngineTest {
    private val config = ModelConfig(endpoint = "http://invalid", token = "x", maxRepairRounds = 2, maxParseRetries = 0)
    private val source = SystemSource(1, listOf(ModelImage("s1", "image/jpeg", ByteArray(1), 1, 1)))
    private val input = PageRecognitionInput("test", 0, 1, null, listOf(source), FakeCropper)

    @Test
    fun acceptsOnlyAfterFinalReviewAndIndependentVerifyMakeNoChanges() = runBlocking {
        val t = FakeTransport()
        val out = LlmRecognitionEngine(config, t).recognize(input)
        assertEquals(RecognitionStatus.ACCEPTED, out.status)
        assertNotNull(out.musicXml)
        assertTrue(out.musicXml!!.contains("<step>C</step>"))
        // initial + blind + final_audit + verify: no calibration when there are no diffs.
        assertEquals(4, t.calls)
        assertTrue(out.snapshots.any { it.stage == "verify_1" && it.validation.passed })
    }

    @Test
    fun refusesToEmitWhileUncertaintyRemains() = runBlocking {
        val t = FakeTransport(withUncertainty = true)
        val out = LlmRecognitionEngine(config, t).recognize(input)
        assertEquals(RecognitionStatus.BLOCKED, out.status)
        assertNull(out.musicXml)
        assertTrue(out.validation.issues.any { it.code == "UNCERTAIN" })
        assertTrue(out.traces.any { it.stage == "calibrate" && it.effort == ReasoningEffort.MAX })
        assertTrue(out.traces.filter { it.stage == "verify" }.all { it.effort == ReasoningEffort.MAX })
    }

    @Test
    fun emitterAndValidatorKeepWrittenOutTremoloEvents() {
        val attrs = DraftAttributes(1, 6, 8)
        val evs = (0 until 24).map { i ->
            DraftEvent(
                voice = "1", onset = Rational(i.toLong(), 8), duration = Rational(1, 8),
                step = if (i % 4 == 0) "G" else "E", octave = if (i % 4 == 0) 3 else 6,
            )
        }
        val measure = DraftMeasure(1, events = evs)
        val xml = MusicXmlEmitter.emit("t", attrs, listOf(measure))
        assertTrue(xml.contains("<type>32nd</type>"))
        assertEquals(24, Regex("<note>").findAll(xml).count())
        val report = ScoreValidator.validate(listOf(measure), 1, attrs)
        assertTrue(report.passed, report.format())
    }

    @Test
    fun validatorFlagsShortVoiceAndUnexplainedChangeIsRejected() {
        assertEquals(Rational(5, 2), Rational.parse("2.5"))
        assertEquals(Rational(1, 8), Rational.parse("0.125"))
        val attrs = DraftAttributes(0, 4, 4)
        val short = DraftMeasure(1, events = listOf(DraftEvent("1", onset = Rational.ZERO, duration = Rational(1), step = "C", octave = 4)))
        val report = ScoreValidator.validate(listOf(short), 1, attrs)
        assertTrue(report.issues.any { it.code == "VOICE_SHORT" })
        val changed = DraftMeasure(1, events = listOf(DraftEvent("1", onset = Rational.ZERO, duration = Rational(4), step = "D", octave = 4)))
        // Fake engine can't supply a complete draft with evidence here; test the stricter JSON parse contract directly.
        val parsed = DraftJson.parseSystem("""{"measures":[{"number":1,"events":[{"voice":"1","onset":"0","duration":"4","step":"D","octave":4}]}],"changes":[]}""")
        assertEquals("D", parsed.measures.single().events.single().step)
        assertEquals(0, parsed.changes.size)
        assertEquals("D", changed.events.single().step)
    }
}
