package com.guitarscore.app.omr

import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.RasterPage
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NewRecognitionAdapterTest {
    private fun event(
        id: String,
        step: String,
        octave: Int,
        bbox: BBox = BBox(0.1, 0.2, 0.2, 0.4),
        type: String = "quarter",
        duration: String = "1",
        onset: String = "0",
        voice: String = "1",
    ) =
        RecognitionEvent(
            id = id, kind = "note", step = step, alter = 0, octave = octave,
            duration = duration, type = type, dots = 0, rest = false, grace = false,
            voice = voice, staff = 1, onset = onset, tie = null, slur = null,
            tuplet = null, notehead = null, fingerLeft = null, fingerRight = null, tech = null,
            bbox = bbox, confidence = 0.9,
        )

    private fun rest(id: String, onset: String) = RecognitionEvent(
        id = id, kind = "rest", step = null, alter = null, octave = null,
        duration = "1", type = "quarter", dots = 0, rest = true, grace = false,
        voice = "1", staff = 1, onset = onset, tie = null, slur = null,
        tuplet = null, notehead = null, fingerLeft = null, fingerRight = null, tech = null,
        bbox = BBox(0.5, 0.5, 0.55, 0.55), confidence = 0.9,
    )

    private fun line(systemId: String, pitches: List<Pair<String, Int>>): LineResult {
        val chunks = if (pitches.isEmpty()) listOf(emptyList()) else pitches.chunked(4)
        val measures = chunks.mapIndexed { measureIndex, chunk ->
            val events = ArrayList<RecognitionEvent>()
            chunk.forEachIndexed { index, (step, octave) ->
                events += event(
                    "n${measureIndex * 4 + index + 1}", step, octave,
                    onset = index.toString(),
                )
            }
            for (index in chunk.size until 4) {
                events += rest("r${measureIndex * 4 + index + 1}", index.toString())
            }
            RecognitionMeasure(
                number = measureIndex + 1, barlineEnd = "single", attributes = null,
                events = events, texts = emptyList(), unknownSymbols = emptyList(),
                warnings = emptyList(),
            )
        }
        return LineResult(
            systemId = systemId,
            cropSha256 = "a".repeat(64),
            modelId = "copisteria/copista-28m+v12-geometry",
            modelVersion = "v12",
            promptVersion = "no-llm-prompt/v2.3-v12-s1-adapter",
            clef = Clef("G", 2, 0),
            key = KeySignature(0, null),
            time = TimeSignature(4, 4),
            measures = measures,
            uncertainties = emptyList(),
        )
    }

    private val raster = RasterPage(
        page_id = "fixed.png#p1", width_px = 1000, height_px = 2000, dpi = 600,
        format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
    )

    @Test
    fun fixedPitchLinesBecomeNonEmptyStructuralProofreadingPage() {
        val draft = NewRecognitionPageDraft(
            lines = listOf(
                line("p000-s01", listOf("D" to 6, "D" to 6, "D" to 6, "C" to 6, "A" to 5)),
                line("p000-s02", listOf("G" to 5, "F" to 5, "E" to 5)),
            ),
            warnings = listOf("fixture-warning"),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = draft, page = raster, pageIndex = 0, elapsedMs = 1234,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
            title = "固定输入",
        )
        val page = proof.page
        assertEquals(0, page.page_index)
        assertEquals(8, page.recognized_notes.size)
        assertEquals(8, page.recognized_notes.map { it.note_id }.toSet().size)
        assertEquals(1234, page.elapsed_ms)
        assertEquals("recognition-v21/copisteria/copista-28m+v12-geometry/v12", page.engine_version)
        assertTrue(page.score.measures.isNotEmpty())
        assertTrue(proofreadingIssues(page.score).none { it.severity == IssueSeverity.ERROR })
        assertTrue(page.recognized_notes.all { it.bbox.width in 0.001..1.0 && it.bbox.height in 0.001..1.0 })
        assertTrue(page.recognized_notes.all { it.bbox.x >= 0.0 && it.bbox.y >= 0.0 })
        assertTrue(page.recognized_notes.all { it.bbox.x + it.bbox.width <= 1.0000001 })
        assertTrue(page.recognized_notes.all { it.bbox.y + it.bbox.height <= 1.0000001 })
        assertTrue(page.warnings.contains("fixture-warning"))
        assertTrue(page.warnings.any { it.contains("时值、小节、声部、拍号/调号") })
        assertTrue(page.warnings.any { it.contains("不合成默认值") })
        assertTrue(page.unparsed_symbols.isEmpty())

        val scoreNoteIds = page.score.measures.flatMap { m ->
            m.voices.flatMap { v -> v.events.filter { !it.is_rest }.map { it.note_id } }
        }
        assertEquals(scoreNoteIds, page.recognized_notes.map { it.note_id })
    }

    @Test
    fun manifestSystemBoxMapsLocalEventIntoNormalizedPageBox() {
        val manifest = PageManifest(
            pageIndex = 1, pageId = "p001", preprocessVersion = "v21-s1-0.2",
            renderDpi = 600.0,
            source = SourceInfo("c".repeat(64), 1000, 2000, 600.0),
            systems = listOf(
                ManifestSystem(
                    systemId = "p001-s01", order = 1, bboxInPage = BBox(100.0, 200.0, 800.0, 600.0),
                    cropRef = "crop.png", cropSha256 = "a".repeat(64), cropSizePx = listOf(100, 50),
                    transform = Transform(1000.0, 2000.0, 6.0, 8.0, 0.0), lineSpacingPx = 10.0,
                )
            ),
            noStaff = false, quality = PageQuality("pass", emptyList()), warnings = emptyList(),
            stageVersions = emptyList(),
        )
        val source = line("p001-s01", listOf("D" to 6)).measures.single().events.first().copy(
            bbox = BBox(0.0, 0.0, 0.1, 0.5),
        )
        val line = line("p001-s01", listOf("D" to 6)).copy(
            measures = listOf(RecognitionMeasure(1, "unknown", null, listOf(source), emptyList(), emptyList(), emptyList())),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line), manifest), raster.copy(page_id = "p001#p2"),
            pageIndex = 1, elapsedMs = 1, rawAssetSha256 = "d".repeat(64), width = 1000, height = 2000,
        )
        val box = proof.page.recognized_notes.single().bbox
        assertEquals(0.1, box.x, 1e-9)
        assertEquals(0.17, box.x + box.width, 1e-9)
        assertEquals(0.1, box.y, 1e-9)
        assertEquals(0.2, box.y + box.height, 1e-9)
    }

    @Test
    fun emptyOrPitchlessNewRecognitionIsRejectedExplicitly() {
        val noLines = assertFailsWith<IllegalArgumentException> {
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(emptyList()), raster, 0, 0, "", 1000, 2000,
            )
        }
        assertTrue(noLines.message.orEmpty().contains("没有返回任何系统行"))
        val noNotes = assertFailsWith<IllegalArgumentException> {
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(line("p000-s01", emptyList()))),
                raster, 0, 0, "", 1000, 2000,
            )
        }
        assertTrue(noNotes.message.orEmpty().contains("没有可写入校对页的有音高音符"))
        val wrongPage = assertFailsWith<IllegalArgumentException> {
            val manifest = PageManifest(
                2, "p002", "v21-s1-0.2", 600.0, SourceInfo("e".repeat(64), 1000, 2000, null),
                emptyList(), false, PageQuality("pass", emptyList()), emptyList(), emptyList(),
            )
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(line("p000-s01", listOf("D" to 6))), manifest),
                raster, 0, 0, "", 1000, 2000,
            )
        }
        assertTrue(wrongPage.message.orEmpty().contains("页号不一致"))
    }
}
