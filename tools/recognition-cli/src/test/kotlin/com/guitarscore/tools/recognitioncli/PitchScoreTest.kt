package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.pitch.PrintedPitch
import com.guitarscore.core.recognition.pitch.PitchTruthParser
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 固定清晰页真值自检。这里构造的是“按真值原样回填”的测试夹具，
 * 只验证真值文件与评分器口径自洽，绝不代表真实模型的准确率。
 */
class PitchScoreTest {
    private val root = Path.of(System.getProperty("guitarScore.repoRoot") ?: error("缺少 guitarScore.repoRoot"))
    private val truthPath = root.resolve("docs/recognition-v2.1/evidence/v21-202/truth-p001.json")

    @Test fun fixedTruthPageOneHasFourSystemsAnd173Notes() {
        val d = PitchTruthParser.parse(truthPath.readText())
        assertEquals("f106c86ed48bf1bc1ded39d8e27a9b48aad2cdef4cb69d9d0b3181868eb7049c", d.referenceSha256)
        assertEquals(listOf("p000-s01", "p000-s02", "p000-s03", "p000-s04"), d.systems.map { it.systemId })
        assertEquals(listOf(30, 34, 48, 61), d.systems.map { it.pitches.size })
        assertEquals(173, d.systems.sumOf { it.pitches.size })
        assertEquals((1..4).toList(), d.systems.map { it.orderInPage })
        assertTrue(d.systems.all { it.pageNumber == 1 })
    }

    @Test fun perfectHarnessSelfCheckScoresAll173() {
        val tmp = Files.createTempDirectory("v21-202-selfcheck-")
        try {
            val d = PitchTruthParser.parse(truthPath.readText())
            for (s in d.systems) {
                tmp.resolve("${s.systemId}.json").writeText(lineResultJson(s.systemId, s.pitches.map { it.token() }))
            }
            val bytes = truthPath.readBytes()
            val report = scorePitchReport(
                truthPath.readText(), tmp, java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }, "truth-p001.json",
            )
            assertContains(report, "\"systems_total\": 4")
            assertContains(report, "\"systems_scored\": 4")
            assertContains(report, "\"systems_not_run\": 0")
            assertContains(report, "\"invalid_results\": 0")
            assertContains(report, "\"reference_notes_total\": 173")
            assertContains(report, "\"matched\": 173")
            assertContains(report, "\"missing\": 0")
            assertContains(report, "\"extra\": 0")
            assertContains(report, "\"wrong\": 0")
            assertContains(report, "\"uncertain\": 0")
            assertContains(report, "\"exact_definite_systems\": 4")
            assertContains(report, "\"complete\": true")
            assertContains(report, "\"k1_claim\": false")
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }

    @Test fun absentResultIsNotRunNotMissingNotes() {
        val tmp = Files.createTempDirectory("v21-202-notrun-")
        try {
            val report = scorePitchReport(truthPath.readText(), tmp, "0".repeat(64), "truth-p001.json")
            assertContains(report, "\"systems_scored\": 0")
            assertContains(report, "\"systems_not_run\": 4")
            assertContains(report, "\"reference_notes_total\": 173")
            assertContains(report, "\"reference_notes_in_scored_systems\": 0")
            assertContains(report, "\"missing\": 0")
            assertContains(report, "\"complete\": false")
            assertContains(report, "\"not_run_system_ids\": [\"p000-s01\", \"p000-s02\", \"p000-s03\", \"p000-s04\"]")
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }

    private fun eventJson(i: Int, token: String): String {
        val p = PrintedPitch.parseToken(token) ?: error("bad token $token")
        val alter = when {
            p.alter > 0 -> "#".repeat(p.alter)
            p.alter < 0 -> "b".repeat(-p.alter)
            else -> ""
        }
        return """
            {"id":"n${i.toString().padStart(3, '0')}","kind":"note","step":"${p.step}","alter":${p.alter},
             "octave":${p.octave},"duration":null,"type":null,"dots":0,"rest":false,"grace":false,
             "voice":"unspecified","staff":1,"onset":null,"tie":null,"slur":null,"tuplet":null,
             "notehead":null,"finger_left":null,"finger_right":null,"tech":null,
             "bbox":[0.1,0.1,0.2,0.2],"confidence":0.99}
        """.trimIndent().replace("\n", "")
    }

    private fun lineResultJson(sid: String, tokens: List<String>): String {
        val events = tokens.mapIndexed { i, t -> eventJson(i + 1, t) }.joinToString(",")
        return """
            {"schema_version":"recognition.line_result/1.0","system_id":"$sid",
             "crop_sha256":"${"b".repeat(64)}","model_id":"fixture-harness-selfcheck",
             "model_version":null,"prompt_version":"v21-s2-pitch-1.0.0",
             "coordinate_space":"line_crop_normalized",
             "clef":{"sign":"G","line":2,"octave_change":0},
             "key":{"fifths":0,"mode":"major"},"time":{"beats":4,"beat_type":4},
             "measures":[{"number":0,"barline_end":"unknown","attributes":null,
             "events":[$events],"texts":[],"unknown_symbols":[],"warnings":["milestone_pitch_only"]}],
             "uncertainties":[]}
        """.trimIndent().replace("\n", "")
    }
}
