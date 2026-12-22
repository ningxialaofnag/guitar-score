package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.BarreTechnique
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.PercussiveTechnique
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.RasgueadoTechnique
import com.guitarscore.contract.ReviewStatus
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.TremoloTechnique
import com.guitarscore.contract.VibratoTechnique
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * S5CTX-30 / schema integration: runs the actual frozen Draft-2020-12 schema with the reference
 * Python `jsonschema` validator on real candidate Scores from [S5CandidateScoreAssembler]. The
 * candidate JSON is also left under `core/recognition/build/s5-v65-schema-probe/` for the round's
 * independent audit. This is a JVM acceptance test only; it does not alter a product path.
 */
class S5SchemaValidationTest {
    private val repoRoot = File(System.getProperty("guitarScore.repoRoot") ?: error("guitarScore.repoRoot missing"))
    private val outDir = File(repoRoot, "core/recognition/build/s5-v65-schema-probe").apply { mkdirs() }

    private fun validateWithFrozenSchema(name: String, json: String) {
        val instance = File(outDir, "$name.json").apply { writeText(json) }
        val script = """
            import json, sys
            from jsonschema import Draft202012Validator
            from referencing import Registry, Resource
            from referencing.jsonschema import DRAFT202012

            score_path, event_path, instance_path = sys.argv[1:4]
            score = json.load(open(score_path, encoding='utf-8'))
            event = json.load(open(event_path, encoding='utf-8'))
            registry = Registry().with_resources([
                (score['${'$'}id'], Resource.from_contents(score, default_specification=DRAFT202012)),
                (event['${'$'}id'], Resource.from_contents(event, default_specification=DRAFT202012)),
            ])
            instance = json.load(open(instance_path, encoding='utf-8'))
            Draft202012Validator.check_schema(score)
            Draft202012Validator.check_schema(event)
            validator = Draft202012Validator(score, registry=registry)
            errors = sorted(validator.iter_errors(instance), key=lambda e: list(e.absolute_path))
            for e in errors[:30]:
                print('/'.join(map(str, e.absolute_path)) or '<root>', e.message)
            sys.exit(1 if errors else 0)
        """.trimIndent()
        val pb = ProcessBuilder(
            "python3", "-c", script,
            File(repoRoot, "contracts/schema/score.schema.json").absolutePath,
            File(repoRoot, "contracts/schema/event.schema.json").absolutePath,
            instance.absolutePath,
        ).redirectErrorStream(true)
        val env = pb.environment()
        val pythonPath = listOf(File("/tmp/gs-jsonschema").absolutePath, env["PYTHONPATH"].orEmpty())
            .filter { it.isNotBlank() }.joinToString(File.pathSeparator)
        env["PYTHONPATH"] = pythonPath
        val process = pb.start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        assertTrue(code == 0, "frozen score.schema.json rejected $name:\n$output")
    }

    /** S5CTX-30: both a minimal and an all-optional-fields candidate pass the frozen schema. */
    @Test
    fun s5ctx30_candidateJsonPassesTheFrozenScoreSchemaWithoutAddingFields() {
        val minimal = S5Fixtures.assemble()
        assertTrue(minimal.admitted, minimal.rejections.toString())
        val minimalScore = assertNotNull(minimal.score)
        val minimalJson = S5ScoreJson.encode(minimalScore)
        assertTrue(minimalJson == S5ScoreJson.encode(minimalScore.copy()))
        validateWithFrozenSchema("minimal-valid-candidate", minimalJson)

        val techniques = Techniques(
            harmonic = HarmonicTechnique(HarmonicKind.NATURAL, 12, null, null),
            tremolo = TremoloTechnique("pami", 4),
            vibrato = VibratoTechnique(0.25, 5.5),
            barre = BarreTechnique(1, 3, 6, 1, true),
            rasgueado = RasgueadoTechnique("a-m-i"),
            percussive = PercussiveTechnique("golpe"),
            pizzicato = false,
        )
        val regular = S5Fixtures.event(beam = "b1", chord = "c1")
        val grace = S5Fixtures.event(id = "g1", duration = S5QuarterDuration(0), grace = true, step = PitchStep.D)
        val regularProps = S5Fixtures.properties(
            chordGroup = S5PrintedFact.Present("c1"), beamGroup = S5PrintedFact.Present("b1"),
            dots = S5PrintedFact.Present(1), articulations = S5Fixtures.verified(listOf("accent", "staccato")),
            ornaments = S5Fixtures.verified(listOf("turn")), techniques = S5PrintedFact.Present(techniques),
            dynamics = S5PrintedFact.Present("mf"), velocity = S5PrintedFact.Present(96),
            stemDirection = S5PrintedFact.Present(StemDirection.DOWN),
            fingering = S5FingeringEvidence.Assigned(1, 3, leftFinger = 2, rightFinger = "i", confidence = 0.95, source = FingeringSource.USER),
            reviewStatus = S5PrintedFact.Present(ReviewStatus.CONFIRMED),
        )
        val graceProps = S5Fixtures.properties(
            id = "g1", dots = S5PrintedFact.Present(0),
            graceType = S5PrintedFact.Present("eighth"), graceSlash = S5PrintedFact.Present(true),
            graceStealTime = S5PrintedFact.Present(0.5),
        )
        // Harmony-bearing candidates cannot be schema-validated until D-092 (frozen schema's
        // missing $defs/pitch_step) is addressed; this rich event candidate keeps harmonies empty.
        val rich = S5Fixtures.assemble(
            context = S5Fixtures.context(),
            evidence = S5Fixtures.evidence(
                events = listOf(regular, grace),
                eventProperties = listOf(regularProps, graceProps),
            ),
        )
        assertTrue(rich.admitted, "rich candidate rejected: ${rich.rejections} / ${rich.validationIssues}")
        val richScore = assertNotNull(rich.score)
        val richJson = S5ScoreJson.encode(richScore)
        validateWithFrozenSchema("all-optional-fields-valid-candidate", richJson)
    }
}
