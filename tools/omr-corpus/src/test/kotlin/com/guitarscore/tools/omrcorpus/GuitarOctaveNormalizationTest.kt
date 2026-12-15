package com.guitarscore.tools.omrcorpus

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.omr.homr.HomrEncodedSymbol
import com.guitarscore.core.omr.homr.HomrTimeSignature
import com.guitarscore.core.omr.homr.HomrXmlGeneratorArguments
import com.guitarscore.core.omr.homr.generateHomrMusicXml
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** P3 regression: guitar treble-8vb clefs must yield standard MusicXML semantics. */
class GuitarOctaveNormalizationTest {
    private fun voice(clef: String): List<HomrEncodedSymbol> = listOf(
        HomrEncodedSymbol(clef, position = "upper"),
        HomrEncodedSymbol("keySignature_0", position = "upper"),
        HomrEncodedSymbol("timeSignature4/4", position = "upper"),
        HomrEncodedSymbol("note_4", pitch = "C5", lift = "_", position = "upper"),
        HomrEncodedSymbol("note_4", pitch = "E5", lift = "_", position = "upper"),
        HomrEncodedSymbol("barline", position = "upper"),
        HomrEncodedSymbol("note_2", pitch = "G5", lift = "_", position = "upper"),
        HomrEncodedSymbol("note_2", pitch = "C5", lift = "_", position = "upper"),
    )

    @Test
    fun treble8vbWritesWrittenPitchAndParsesToSoundingOctave() {
        val tokens = listOf(voice("clef_G2_8vb"))
        val xml = generateHomrMusicXml(
            HomrXmlGeneratorArguments(), tokens, "guitar", null, normalizeClefOctaves = true,
        )
        assertTrue(xml.contains("<clef-octave-change>-1</clef-octave-change>"), "8vb clef preserved")
        // C5 is written; the clef lowers it to sounding C4 for the parser.
        assertTrue(xml.contains("<step>C</step><octave>5</octave>"), "written C5 expected")
        val score = MusicXmlScoreParser().parse(xml.toByteArray(), ScoreFormat.MUSICXML)
        val midis = score.measures.flatMap { m -> m.voices.flatMap { v -> v.events.filter { !it.is_rest } } }
            .map { it.pitch_midi }
        assertEquals(listOf(60, 64, 67, 60), midis, "sounding MIDI under 8vb clef")
    }

    @Test
    fun legacyHomrBehaviourRemainsAvailableForByteParity() {
        val tokens = listOf(voice("clef_G2_8vb"))
        val legacy = generateHomrMusicXml(HomrXmlGeneratorArguments(), tokens, "guitar", null)
        assertTrue(legacy.contains("<step>C</step><octave>4</octave>"), "homr legacy folds octave into pitch")
    }

    @Test
    fun plainGuitarTrebleClefGetsImplicit8vb() {
        val tokens = listOf(voice("clef_G2"))
        val xml = generateHomrMusicXml(
            HomrXmlGeneratorArguments(), tokens, "guitar", null,
            normalizeClefOctaves = true,
            assumeGuitarOctaveClef = true,
        )
        assertTrue(
            xml.contains("<clef-octave-change>-1</clef-octave-change>"),
            "plain G2 must be written as an explicit 8vb clef",
        )
        assertTrue(xml.contains("<step>C</step><octave>5</octave>"), "written C5 expected")
        val score = MusicXmlScoreParser().parse(xml.toByteArray(), ScoreFormat.MUSICXML)
        val midis = score.measures.flatMap { m -> m.voices.flatMap { v -> v.events.filter { !it.is_rest } } }
            .map { it.pitch_midi }
        assertEquals(listOf(60, 64, 67, 60), midis, "sounding MIDI under implicit guitar 8vb")
    }

    @Test
    fun implicitGuitarOctaveIsOptInAndLeavesPlainG2AloneWhenOff() {
        val tokens = listOf(voice("clef_G2"))
        val xml = generateHomrMusicXml(
            HomrXmlGeneratorArguments(), tokens, "guitar", null,
            normalizeClefOctaves = true,
        )
        assertTrue(
            !xml.contains("<clef-octave-change>"),
            "plain G2 must stay plain unless the guitar rule is enabled",
        )
    }
}
