package com.guitarscore.app.omr

import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.NoteProvenance
import com.guitarscore.contract.RasterPage
import com.guitarscore.core.omr.OmrFingering
import com.guitarscore.core.omr.OmrRightHandFingering
import com.guitarscore.core.omr.OmrUncircledFinger
import com.guitarscore.core.omr.PixelRect
import com.guitarscore.core.omr.OmrCircledStringNumber
import com.guitarscore.core.omr.homr.HomrEncodedSymbol
import com.guitarscore.core.omr.homr.HomrFingeringMatch
import com.guitarscore.core.omr.homr.HomrImageBox
import com.guitarscore.core.omr.homr.HomrRecognitionResult
import com.guitarscore.core.omr.homr.HomrRightHandFingeringMatch
import com.guitarscore.core.omr.homr.HomrStringNumberMatch
import com.guitarscore.core.omr.homr.HomrUncircledFingerMatch
import com.guitarscore.core.omr.homr.HomrXmlGeneratorArguments
import com.guitarscore.core.omr.homr.generateHomrMusicXmlDocument
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomrOmrAdapterTest {
    private fun box(cx: Float, cy: Float, w: Float = 40f, h: Float = 60f) =
        HomrImageBox(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)

    private fun token(
        rhythm: String, pitch: String = ".", lift: String = "_", position: String = "upper",
        cx: Float, cy: Float,
    ) = HomrEncodedSymbol(
        rhythm = rhythm, pitch = pitch, lift = lift, position = position,
        coordinates = cx to cy, imageCoordinates = cx to cy, imageBox = box(cx, cy),
    )

    private fun result(
        circledRightHand: Boolean = false,
        withCircledString: Boolean = false,
        uncircledFinger: Int = 2,
        withUncircled: Boolean = false,
    ): HomrRecognitionResult {
        val tokens = listOf(
            token("clef_G2_8vb", position = "upper", cx = 100f, cy = 300f),
            token("keySignature_0", position = "upper", cx = 160f, cy = 300f),
            token("timeSignature4/4", position = "upper", cx = 220f, cy = 300f),
            token("note_4", pitch = "C5", cx = 300f, cy = 300f),
            token("note_4", pitch = "E5", cx = 400f, cy = 320f),
            token("barline", position = "upper", cx = 500f, cy = 300f),
            token("note_2", pitch = "G5", cx = 600f, cy = 300f),
            token("note_2", pitch = "C5", cx = 700f, cy = 300f),
        )
        val doc = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(), listOf(tokens), "test", null, normalizeClefOctaves = true,
        )
        val fingering = OmrFingering(
            finger = 1, centerX = 310.0, centerY = 290.0, radius = 8.0, confidence = 0.9,
            bbox = PixelRect(302, 282, 318, 298),
        )
        val rightHand = OmrRightHandFingering(
            letter = "m", centerX = 405.0, centerY = 280.0, confidence = 0.8,
            bbox = PixelRect(396, 266, 414, 294), circled = circledRightHand,
        )
        val circledString = OmrCircledStringNumber(
            stringNumber = 5, centerX = 310.0, centerY = 278.0, radius = 8.0, confidence = 0.9,
            bbox = PixelRect(302, 270, 318, 286),
        )
        val circledStringNoteId = doc.notes.firstOrNull { it.symbol === tokens[3] }?.noteId
        val uncircled = OmrUncircledFinger(
            finger = uncircledFinger, centerX = 312.0, centerY = 292.0, confidence = 0.8,
            bbox = PixelRect(302, 280, 322, 304),
        )
        return HomrRecognitionResult(
            musicXml = doc.xml,
            voices = listOf(tokens),
            staffCount = 1,
            systemStaffCounts = listOf(1),
            width = 1000,
            height = 1000,
            fingerings = listOf(fingering),
            fingeringMatches = listOf(HomrFingeringMatch(0, 3, 1, 0.9, 310.0, 290.0, 8.0)),
            circledStringNumbers = if (withCircledString) listOf(circledString) else emptyList(),
            stringNumberMatches = if (withCircledString) {
                listOf(HomrStringNumberMatch(0, 3, 5, 0.9, 310.0, 278.0, 8.0, noteId = circledStringNoteId))
            } else emptyList(),
            rightHandFingerings = listOf(rightHand),
            rightHandFingeringMatches = listOf(HomrRightHandFingeringMatch(0, 4, "m", 0.8, 405.0, 280.0)),
            uncircledFingers = if (withUncircled) listOf(uncircled) else emptyList(),
            uncircledFingerMatches = if (withUncircled) {
                listOf(HomrUncircledFingerMatch(0, 3, uncircledFinger, 0.8, 312.0, 292.0, noteId = circledStringNoteId))
            } else emptyList(),
            generatedNotes = doc.notes,
        )
    }

    @Test
    fun circledRightHandCandidateIsMentionedInWarning() {
        val page = RasterPage("p1", 1000, 1000, 300, ImageFormat.PNG, ByteArray(4))
        val proof = HomrOmrAdapter().toProofreadingPage(result(circledRightHand = true), page, 0, 123)
        val warnings = proof.page.warnings
        assertTrue(
            warnings.any { it.contains("右手字母候选 1 个") && it.contains("其中圈内 1 个") },
            "圈内字母要在警告里注明：$warnings",
        )
        assertEquals("m", proof.rightHandMatches.single().letter)
    }

    @Test
    fun circledStringNumberCandidateIsPropagatedAndNeverAppliedToScore() {
        val page = RasterPage("p1", 1000, 1000, 300, ImageFormat.PNG, ByteArray(4))
        val proof = HomrOmrAdapter().toProofreadingPage(result(withCircledString = true), page, 0, 123)
        assertTrue(
            proof.page.warnings.any { it.contains("圈内弦号候选 1 个") },
            "圈内弦号要在警告里注明：${proof.page.warnings}",
        )
        val match = proof.stringNumberMatches.single()
        assertEquals(5, match.stringNumber)
        assertTrue(!match.noteId.isNullOrEmpty(), "弦号候选要带 note_id 才能在校对页采用")
        val events = proof.page.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertTrue(events.all { it.string_id == null }, "弦号候选不得写入自动识别结果")
    }

    @Test
    fun uncircledLeftHandDigitIsPropagatedWithWarningAndNeverAppliedToScore() {
        val page = RasterPage("p1", 1000, 1000, 300, ImageFormat.PNG, ByteArray(4))
        val proof = HomrOmrAdapter().toProofreadingPage(
            result(withUncircled = true, uncircledFinger = 3), page, 0, 123,
        )
        assertTrue(
            proof.page.warnings.any { it.contains("未圈左手数字候选 1 个") },
            "未圈左手数字要在警告里注明：${proof.page.warnings}",
        )
        val match = proof.uncircledFingerMatches.single()
        assertEquals(3, match.finger)
        assertTrue(!match.noteId.isNullOrEmpty(), "未圈指法候选要带 note_id 才能在校对页采用")
        val events = proof.page.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertTrue(events.all { it.left_finger == null }, "未圈指法候选不得写入自动识别结果")
    }

    @Test
    fun everySoundingEventGetsNormalizedBboxAndNoHandwrittenFingeringInScore() {
        val page = RasterPage("p1", 1000, 1000, 300, ImageFormat.PNG, ByteArray(4))
        val proof = HomrOmrAdapter().toProofreadingPage(result(), page, 0, 123)
        val omr = proof.page
        val sounding = omr.score.measures.sumOf { m -> m.voices.sumOf { v -> v.events.count { !it.is_rest } } }
        assertEquals(sounding, omr.recognized_notes.size, "one recognized note per sounding event")
        for (n in omr.recognized_notes) {
            assertTrue(n.bbox.width > 0.0 && n.bbox.height > 0.0, "bbox for ${n.note_id}")
            assertTrue(n.bbox.x in 0.0..1.0 && n.bbox.y in 0.0..1.0)
            assertEquals(NoteProvenance.PRINTED, n.provenance)
            assertTrue(!n.is_handwritten_fingering)
        }
        // The handwritten fingering candidate is not applied to any automatic note field.
        val events = omr.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertTrue(events.all { it.string_id == null && it.fret == null && it.left_finger == null && it.right_finger == null })
        assertEquals(1, proof.fingeringMatches.size)
        assertEquals(1, proof.rightHandMatches.size)
        assertEquals("m", proof.rightHandMatches.single().letter)
        assertTrue(omr.warnings.any { it.contains("圈号候选") })
        assertTrue(omr.warnings.any { it.contains("右手字母候选") }, "pima 候选要提示可能包含力度记号：${omr.warnings}")
        // 8vb: written C5/E5/G5/C5 sound an octave lower (60, 64, 67, 60).
        val midis = events.filter { !it.is_rest }.sortedBy { it.onset_tick + it.measure_index * 1000 }.map { it.pitch_midi }
        assertTrue(midis.containsAll(listOf(60, 64, 67)))
        val issues = ScoreSemantics.validate(omr.score)
        assertTrue(issues.none { it.severity == IssueSeverity.ERROR }, "unexpected analyzer errors: $issues")
        // Save/export: Score -> MusicXML -> Score roundtrip keeps the sounding notes.
        val exported = MusicXmlWriter.write(omr.score)
        val reparsed = MusicXmlScoreParser().parse(exported.encodeToByteArray(), com.guitarscore.contract.ScoreFormat.MUSICXML)
        val a = omr.score.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
            .map { it.pitch_midi to it.duration_tick }.sortedBy { it.first ?: 0 }
        val b = reparsed.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
            .map { it.pitch_midi to it.duration_tick }.sortedBy { it.first ?: 0 }
        assertEquals(a, b, "exported MusicXML must preserve sounding notes")
    }
}
