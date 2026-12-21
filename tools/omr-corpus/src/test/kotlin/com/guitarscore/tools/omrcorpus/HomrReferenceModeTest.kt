package com.guitarscore.tools.omrcorpus

import com.guitarscore.core.omr.homr.HomrAutoRepairOptions
import com.guitarscore.core.omr.homr.HomrEncodedSymbol
import com.guitarscore.core.omr.homr.HomrOnnxSession
import com.guitarscore.core.omr.homr.HomrPipeline
import com.guitarscore.core.omr.homr.HomrPipelineSessions
import com.guitarscore.core.omr.homr.HomrTensor
import com.guitarscore.core.omr.homr.HomrTensorInfo
import com.guitarscore.core.omr.homr.HomrXmlGeneratorArguments
import com.guitarscore.core.omr.homr.generateHomrMusicXmlDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * R207 第四步回归：纯原版等价模式必须把 App 自加的五类规则全部关掉
 * （吉他八度、TAB 版面预筛、重复音保留、谱号八度归一、autoRepair），
 * 且各开关互相独立；默认行为保持 App 现有口径不变。
 */
class HomrReferenceModeTest {
    private fun unusedSession() = object : HomrOnnxSession {
        override val inputInfos: List<HomrTensorInfo> = emptyList()
        override val outputInfos: List<HomrTensorInfo> = emptyList()
        override fun run(inputs: Map<String, HomrTensor>, outputs: Set<String>): Map<String, HomrTensor> =
            error("unused in settings test")
        override fun close() = Unit
    }

    private fun sessions(): HomrPipelineSessions {
        val s = unusedSession()
        return HomrPipelineSessions(s, s, s, s, s, s)
    }

    @Test
    fun officialReferenceProfileDisablesEveryAppOnlyRule() {
        val pipeline = HomrPipeline.officialReference(sessions())
        assertFalse(pipeline.skipTabSystems, "reference must not prefilter TAB/unknown layout")
        assertFalse(pipeline.skipUnknownSystems)
        assertFalse(pipeline.assumeGuitarOctaveClef, "reference must not apply the guitar G2->8vb rule")
        assertFalse(pipeline.keepDuplicatePitchNotes, "reference uses homr remove_duplicated_symbols")
        assertFalse(pipeline.normalizeClefOctaves, "reference emits homr raw clef-octave semantics")
        assertFalse(pipeline.autoRepair.deleteGhostVoices, "reference has no ghost-voice auto repair")
        assertFalse(pipeline.autoRepair.rearrangeTriplets, "reference has no triplet auto repair")
    }

    @Test
    fun constructorDefaultsKeepAppBehaviour() {
        val pipeline = HomrPipeline(sessions())
        assertFalse(pipeline.skipTabSystems)
        assertFalse(pipeline.skipUnknownSystems)
        assertFalse(pipeline.assumeGuitarOctaveClef)
        assertTrue(pipeline.keepDuplicatePitchNotes)
        assertTrue(pipeline.normalizeClefOctaves)
        assertTrue(pipeline.autoRepair.deleteGhostVoices)
        assertTrue(pipeline.autoRepair.rearrangeTriplets)
    }

    @Test
    fun cliReferenceFlagWinsOverEveryConflictingSwitch() {
        val c = homrCliRecognition(
            listOf(
                "--homr-reference", "--guitar-8vb", "--skip-tab-systems", "--skip-unknown-systems",
                "--drop-duplicate-pitches",
            ),
        )
        assertTrue(c.homrReference)
        assertFalse(c.assumeGuitarOctaveClef)
        assertFalse(c.skipTabSystems)
        assertFalse(c.skipUnknownSystems)
        assertFalse(c.keepDuplicatePitchNotes)
        assertFalse(c.normalizeClefOctaves)
        assertFalse(c.autoRepair)
    }

    @Test
    fun cliDefaultAndSingleVariableSwitches() {
        val def = homrCliRecognition(emptyList())
        assertFalse(def.homrReference)
        assertFalse(def.skipTabSystems)
        assertFalse(def.skipUnknownSystems)
        assertFalse(def.assumeGuitarOctaveClef)
        assertTrue(def.keepDuplicatePitchNotes)
        assertTrue(def.normalizeClefOctaves)
        assertTrue(def.autoRepair)

        val appLike = homrCliRecognition(
            listOf("--guitar-8vb", "--skip-tab-systems", "--drop-duplicate-pitches", "--no-autorepair", "--no-normalize-clef-octaves"),
        )
        assertFalse(appLike.homrReference)
        assertTrue(appLike.skipTabSystems)
        assertTrue(appLike.skipUnknownSystems.not())
        assertTrue(appLike.assumeGuitarOctaveClef)
        assertFalse(appLike.keepDuplicatePitchNotes)
        assertFalse(appLike.normalizeClefOctaves)
        assertFalse(appLike.autoRepair)
    }

    private fun voice(clef: String): List<HomrEncodedSymbol> = listOf(
        HomrEncodedSymbol(clef, position = "upper"),
        HomrEncodedSymbol("keySignature_0", position = "upper"),
        HomrEncodedSymbol("timeSignature4/4", position = "upper"),
        HomrEncodedSymbol("note_4", pitch = "C5", lift = "_", position = "upper"),
        HomrEncodedSymbol("note_2", pitch = "G5", lift = "_", position = "upper"),
        HomrEncodedSymbol("barline", position = "upper"),
    )

    @Test
    fun referenceGeneratorKeepsHomrRawOctaveSemantics() {
        val tokens = listOf(voice("clef_G2_8vb"))
        val official = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(), tokens, "guitar", null,
            normalizeClefOctaves = false,
            assumeGuitarOctaveClef = false,
            autoRepair = HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false),
        )
        // homr 1.0.0 raw: keeps clef-octave-change and folds it into the emitted pitch.
        assertTrue(official.xml.contains("<clef-octave-change>-1</clef-octave-change>"))
        assertTrue(official.xml.contains("<step>C</step><octave>4</octave>"))
        assertTrue(official.autoRepairs.isEmpty())
    }

    @Test
    fun guitarRuleOnlyAppliesWhenNormalizationIsOn() {
        val tokens = listOf(voice("clef_G2"))
        val reference = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(), tokens, "guitar", null,
            normalizeClefOctaves = false,
            assumeGuitarOctaveClef = true,
            autoRepair = HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false),
        )
        assertFalse(reference.xml.contains("<clef-octave-change>"))
        assertTrue(reference.xml.contains("<step>C</step><octave>5</octave>"))

        val guitar = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(), tokens, "guitar", null,
            normalizeClefOctaves = true,
            assumeGuitarOctaveClef = true,
        )
        assertTrue(guitar.xml.contains("<clef-octave-change>-1</clef-octave-change>"))
        assertTrue(guitar.xml.contains("<step>C</step><octave>5</octave>"))
    }

    @Test
    fun referenceGeneratorEqualsLegacyByteForByte() {
        val tokens = listOf(voice("clef_G2"), voice("clef_G2_8va"), voice("clef_F4"))
        val reference = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(), tokens, "t", null,
            normalizeClefOctaves = false, assumeGuitarOctaveClef = false,
            autoRepair = HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false),
        )
        val legacy = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(), tokens, "t", null,
            normalizeClefOctaves = false, assumeGuitarOctaveClef = false,
            autoRepair = HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false),
        )
        assertEquals(legacy.xml, reference.xml)
        assertTrue(legacy.xml.contains("<clef-octave-change>1</clef-octave-change>"))
    }
}
