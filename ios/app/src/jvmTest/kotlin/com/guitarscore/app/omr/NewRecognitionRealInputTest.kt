package com.guitarscore.app.omr

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.guitarscore.app.recognition.v21.V21NewRecognitionEngine
import com.guitarscore.app.BoundaryCurveDirection
import com.guitarscore.app.BoundaryCurveNoteheadSide
import com.guitarscore.app.OmrCrossPageTieResolver
import com.guitarscore.app.OmrBookMerger
import com.guitarscore.app.UserLibrary
import com.guitarscore.app.UserScoreStore
import com.guitarscore.app.rebuildRecognitionBookInLibrary
import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.RasterPage
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Viewport
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.SlurKind
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.semantic.ScoreSemantics
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class NewRecognitionTestImageBitmap : ImageBitmap {
    override val width: Int = 1
    override val height: Int = 1
    override val colorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = false
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
    override fun readPixels(
        buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int,
        bufferOffset: Int, stride: Int,
    ) = Unit
    override fun prepareToDraw() = Unit
}

private class D053RealPersistenceStore : UserScoreStore {
    val files = linkedMapOf<String, ByteArray>()
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]?.copyOf()
    override fun write(id: String, bytes: ByteArray): Boolean {
        files[id] = bytes.copyOf()
        return true
    }
    override fun delete(id: String): Boolean {
        files.remove(id)
        return true
    }
}

class NewRecognitionRealInputTest {
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "docs/recognition-v2.1/REPLACEMENT-CLOSURE-PLAN.md").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根，无法读取新识别固定输入")
    }

    @Test
    fun realNewRecognitionPageProducesNonEmptyStructuralProofreadingData() {
        val lines = realNewRecognitionLines()
        assertEquals(42, lines.sumOf { line ->
            line.measures.sumOf { m -> m.events.count { it.kind == "note" && !it.rest } }
        })
        assertEquals(6, lines.sumOf { it.measures.size })
        assertEquals(setOf("1/2"), lines.flatMap { it.measures }.flatMap { it.events }.mapNotNull { it.duration }.toSet())
        val page = RasterPage(
            page_id = "p000#p1", width_px = 4958, height_px = 7016, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(lines), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "f".repeat(64), width = 4958, height = 7016, title = "p000",
        ).page
        assertEquals(42, proof.recognized_notes.size)
        assertEquals(6, proof.score.measures.size)
        val blockingIssues = proofreadingIssues(proof.score).filter { it.severity == IssueSeverity.ERROR }
        assertTrue(blockingIssues.isEmpty(), "新识别适配页不应产生结构性阻断：$blockingIssues")
        assertTrue(proof.engine_version.startsWith("recognition-v21/copisteria/"))
        assertTrue(proof.warnings.any { it.contains("新识别链路") })
        assertTrue(proof.warnings.any { it.contains("不合成默认值") })
        assertTrue(proof.warnings.none { it.contains("R213") || it.contains("程序化大模型链路") })
        assertTrue(proof.recognized_notes.all { it.bbox.x >= 0.0 && it.bbox.y >= 0.0 })
        assertTrue(proof.recognized_notes.all { it.bbox.x + it.bbox.width <= 1.0000001 })
        assertTrue(proof.recognized_notes.all { it.bbox.y + it.bbox.height <= 1.0000001 })
    }

    @Test
    fun realRecognizeEntryCallsInstalledNewRecognitionAndNeverOldPath() = runBlocking {
        val lines = realNewRecognitionLines()
        var engineCalls = 0
        var observedPageIndex = -1
        val engine = object : NewRecognitionEngine {
            override suspend fun recognize(
                file: PickedRecognitionFile,
                pageIndex: Int,
                pageCount: Int,
                decoded: DecodedPageImage,
                onProgress: (String) -> Unit,
            ): NewRecognitionPageDraft {
                engineCalls++
                observedPageIndex = pageIndex
                assertEquals(1, pageCount)
                assertEquals("p000.png", file.name)
                assertEquals(100, decoded.width)
                onProgress("新识别固定输入")
                return NewRecognitionPageDraft(lines, warnings = listOf("new-engine-marker"))
            }
        }
        NewRecognitionRuntime.install(engine)
        try {
            val file = PickedRecognitionFile("p000.png", byteArrayOf(1, 2, 3))
            val decoded = DecodedPageImage(
                NewRecognitionTestImageBitmap(), 100, 100, ByteArray(100 * 100 * 3),
            )
            val inspection = PageInspection(file, 0, 1, decoded, PageQualityReport.EMPTY)
            val progress = ArrayList<String>()
            val model = recognizePickedFile(
                file = file, pageIndex = 0, isCancelled = { false },
                onProgress = { progress += it }, inspection = inspection,
            )
            assertEquals(1, engineCalls)
            assertEquals(0, observedPageIndex)
            assertEquals(42, model.proof.page.recognized_notes.size)
            assertTrue(model.proof.page.engine_version.startsWith("recognition-v21/"))
            assertTrue(model.proof.page.warnings.contains("new-engine-marker"))
            assertTrue(progress.contains("新识别固定输入"))
            assertTrue(progress.none { it.contains("校正、裁切、分行") })
        } finally {
            NewRecognitionRuntime.install(V21NewRecognitionEngine())
        }
    }

    @Test
    fun realLagrimaTwoPagesCarryMeasuresRhythmAndVoicesIntoScore() {
        val lines = realR160Lines()
        assertEquals(8, lines.size)
        assertEquals(147, lines.sumOf { line ->
            line.measures.sumOf { m -> m.events.count { it.kind == "note" && !it.rest } }
        })
        assertEquals(32, lines.sumOf { it.measures.size })
        val page = RasterPage(
            page_id = "r160#p1", width_px = 4958, height_px = 7016, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(lines), page, pageIndex = 0, elapsedMs = 4321,
            rawAssetSha256 = "e".repeat(64), width = 4958, height = 7016, title = "Lagrima",
        ).page
        assertEquals(147, proof.recognized_notes.size)
        assertEquals(32, proof.score.measures.size)
        assertTrue(proof.score.time_signatures.isNotEmpty())
        assertTrue(proof.score.measures.all { m ->
            m.voices.flatMap { it.events }.all { it.duration_tick > 0 }
        })
        assertTrue(proof.score.measures.flatMap { it.voices }.flatMap { it.events }.any { it.onset_tick == 0L })
    }

    @Test
    fun realRestProjectionCarriesQuarterRestIntoProofreadingScore() {
        val line = realSorRestLine()
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(54, sourceEvents.size)
        assertEquals(53, sourceEvents.count { it.kind == "note" })
        val sourceRest = sourceEvents.single { it.kind == "rest" }
        assertEquals("quarter", sourceRest.type)
        assertEquals("1", sourceRest.duration)
        assertEquals("5/4", sourceRest.onset)
        assertEquals("2", sourceRest.voice)
        assertEquals(0.999, sourceRest.confidence, 0.0001)
        val page = RasterPage(
            page_id = "p004#p1", width_px = 4958, height_px = 7016, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 321,
            rawAssetSha256 = "d".repeat(64), width = 4958, height = 7016, title = "Sor p004",
        ).page
        assertEquals(53, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(54, scoreEvents.size)
        val rest = scoreEvents.single { it.is_rest }
        assertEquals(600, rest.onset_tick)
        assertEquals(480, rest.duration_tick)
        assertTrue(rest.pitch_name == null && rest.pitch_midi == null)
        val blocking = proofreadingIssues(proof.score).filter { it.severity == IssueSeverity.ERROR }
        // The real rest itself round-trips; only the still-unverified meter
        // fallback leaves measure 2 shorter than the retained 4/4 default.
        assertEquals(listOf("MEASURE_DURATION_MISMATCH"), blocking.map { it.code })
        assertEquals(listOf(1), blocking.map { it.measure_index })
    }

    @Test
    fun realProjectedSlursSurviveIntoProofreadingScore() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice11/p000/p000-s01.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(6, sourceEvents.count { it.slur?.start == true })
        assertEquals(6, sourceEvents.count { it.slur?.stop == true })
        assertEquals(12, sourceEvents.count { it.slur != null })

        val page = RasterPage(
            page_id = "p000#p1", width_px = 4885, height_px = 499, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "c".repeat(64), width = 4885, height = 499, title = "彝族舞曲 p000-s01",
        ).page
        assertEquals(6, proof.score.slurs.size)
        assertTrue(proof.score.slurs.all { it.kind == SlurKind.LEGATO })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(12, scoreEvents.count { it.slur_ids.isNotEmpty() })
        assertEquals(30, proof.recognized_notes.size)
    }

    @Test
    fun realHighBeamedPairSlursEnterProofreadingScore() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice22/results/p002-s01/p002-s01.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(45, sourceEvents.size)
        assertEquals(5, sourceEvents.count { it.slur?.start == true })
        assertEquals(5, sourceEvents.count { it.slur?.stop == true })
        assertEquals(10, sourceEvents.count { it.slur != null })
        assertTrue(sourceEvents.all { it.tie == null })
        val sourceById = sourceEvents.associateBy { it.id }
        for ((startId, stopId) in listOf(
            "n008" to "n009", "n018" to "n019", "n020" to "n021",
            "n041" to "n042", "n043" to "n044",
        )) {
            assertEquals("legato", sourceById.getValue(startId).slur?.kind)
            assertEquals("legato", sourceById.getValue(stopId).slur?.kind)
            assertEquals(true, sourceById.getValue(startId).slur?.start)
            assertTrue(sourceById.getValue(startId).slur?.stop == false)
            assertEquals(true, sourceById.getValue(stopId).slur?.stop)
            assertTrue(sourceById.getValue(stopId).slur?.start == false)
        }

        val page = RasterPage(
            page_id = "p002#p1", width_px = 4885, height_px = 589, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "f".repeat(64), width = 4885, height = 589,
            title = "彝族舞曲 p002-s01 high beamed slurs",
        ).page
        assertEquals(5, proof.score.slurs.size)
        assertTrue(proof.score.slurs.all { it.kind == SlurKind.LEGATO })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(10, scoreEvents.count { it.slur_ids.isNotEmpty() })
        assertEquals(45, proof.recognized_notes.size)
    }

    @Test
    fun realHighRawCurveOverThreeBeamedNotesEntersProofreadingAsOneOuterLegatoSlur() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice30/results/p005/p005-s04.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(29, sourceEvents.size)
        assertEquals(4, line.measures.size)
        assertEquals(1, sourceEvents.count { it.slur?.start == true })
        assertEquals(1, sourceEvents.count { it.slur?.stop == true })
        assertEquals(2, sourceEvents.count { it.slur != null })
        val sourceById = sourceEvents.associateBy { it.id }
        val start = sourceById.getValue("n017")
        val middle = sourceById.getValue("n018")
        val stop = sourceById.getValue("n019")
        assertEquals("A5", "${start.step}${start.octave}")
        assertEquals("B5", "${middle.step}${middle.octave}")
        assertEquals("A5", "${stop.step}${stop.octave}")
        assertEquals("legato", start.slur?.kind)
        assertEquals(true, start.slur?.start)
        assertTrue(start.slur?.stop == false)
        assertTrue(middle.slur == null)
        assertEquals("legato", stop.slur?.kind)
        assertEquals(true, stop.slur?.stop)
        assertTrue(stop.slur?.start == false)
        assertTrue(start.tie == null && middle.tie == null && stop.tie == null)

        val page = RasterPage(
            page_id = "p005#p1", width_px = 4885, height_px = 602, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "i".repeat(64), width = 4885, height = 602,
            title = "彝族舞曲 p005-s04 three-note high slur",
        ).page
        assertEquals(29, proof.recognized_notes.size)
        assertEquals(4, proof.score.measures.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(29, scoreEvents.size)
        assertEquals(1, proof.score.slurs.size)
        assertEquals(SlurKind.LEGATO, proof.score.slurs.single().kind)
        assertEquals(2, scoreEvents.count { it.slur_ids.isNotEmpty() })
    }

    @Test
    fun realShortHighPairSlursEnterProofreadingScore() {
        data class Case(
            val resultFile: String,
            val pageId: String,
            val heightPx: Int,
            val title: String,
            val eventCount: Int,
            val slurCount: Int,
            val startId: String,
            val stopId: String,
        )

        for (case in listOf(
            Case(
                "artifacts/after-slice31/results/p003/p003-s01.json",
                "p003#p1", 697, "彝族舞曲 p003-s01 short high first-pair slur",
                47, 4, "n031", "n032",
            ),
            Case(
                "artifacts/after-slice31/results/p004/p004-s04.json",
                "p004#p1", 586, "彝族舞曲 p004-s04 short high first-pair slur",
                46, 5, "n033", "n034",
            ),
        )) {
            val file = File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    case.resultFile,
            )
            val line = LineResultParser.parse(file.readText()) as LineResult
            val sourceEvents = line.measures.flatMap { it.events }
            assertEquals(case.eventCount, sourceEvents.size)
            assertEquals(4, line.measures.size)
            assertEquals(case.slurCount, sourceEvents.count { it.slur?.start == true })
            assertEquals(case.slurCount, sourceEvents.count { it.slur?.stop == true })
            assertEquals(case.slurCount * 2, sourceEvents.count { it.slur != null })
            assertTrue(sourceEvents.all { it.tie == null })
            val sourceById = sourceEvents.associateBy { it.id }
            val start = sourceById.getValue(case.startId)
            val stop = sourceById.getValue(case.stopId)
            assertEquals("legato", start.slur?.kind)
            assertEquals("legato", stop.slur?.kind)
            assertEquals(true, start.slur?.start)
            assertTrue(start.slur?.stop == false)
            assertEquals(true, stop.slur?.stop)
            assertTrue(stop.slur?.start == false)

            val page = RasterPage(
                page_id = case.pageId, width_px = 4885, height_px = case.heightPx,
                dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            )
            val proof = NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0,
                elapsedMs = 123, rawAssetSha256 = "j".repeat(64),
                width = 4885, height = case.heightPx, title = case.title,
            ).page
            assertEquals(case.eventCount, proof.recognized_notes.size)
            assertEquals(4, proof.score.measures.size)
            assertEquals(case.slurCount, proof.score.slurs.size)
            assertTrue(proof.score.slurs.all { it.kind == SlurKind.LEGATO })
            val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
            assertEquals(case.slurCount * 2, scoreEvents.count { it.slur_ids.isNotEmpty() })
        }
    }

    @Test
    fun realP004S04StemBothTwoBarLowNotesDeriveTwoFourForAllMeasures() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice36/results/p004/p004-s04.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(4, line.measures.size)
        val events = line.measures.flatMap { it.events }
        assertEquals(46, events.size)
        val byId = events.associateBy { it.id }
        for (id in listOf("n013", "n024", "n036")) {
            val corrected = byId.getValue(id)
            assertEquals("16th", corrected.type)
            assertEquals("1/4", corrected.duration)
        }
        assertTrue(line.measures.all { measure ->
            measure.warnings.any {
                it == "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd"
            }
        })
        assertTrue(line.measures.all { measure ->
            measure.warnings.any {
                it == "time_signature_derived_from_uniform_detected_durations_not_printed"
            } &&
                measure.warnings.none {
                    it == "time_signature_not_observed_in_this_crop_retained_line_default"
                }
        })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })

        val page = RasterPage(
            page_id = "p004#p1", width_px = 4885, height_px = 586,
            dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0,
            elapsedMs = 123, rawAssetSha256 = "k".repeat(64),
            width = 4885, height = 586,
            title = "彝族舞曲 p004-s04 derived 2/4 and stem-both two-bar corrections",
        ).page
        assertEquals(46, proof.recognized_notes.size)
        assertEquals(4, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(46, scoreEvents.size)
        assertEquals(35, scoreEvents.count { it.duration_tick == 120L })
        assertEquals(6, scoreEvents.count { it.duration_tick == 60L })
        assertEquals(5, scoreEvents.count { it.duration_tick == 240L })
    }

    @Test
    fun realP001S04BlankGapGhostDroppedAndWholeLineDerivesTwoFour() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice37/results/p001/p001-s04.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(4, line.measures.size)
        val events = line.measures.flatMap { it.events }
        assertEquals(59, events.size)
        assertTrue(events.none { it.id == "n006" })
        assertTrue(events.all {
            !it.type.isNullOrBlank() && !it.duration.isNullOrBlank() &&
                !it.onset.isNullOrBlank() && it.voice != "unspecified" &&
                it.voice != "unassigned"
        })
        assertEquals(
            "highres_only_blank_gap_candidate_not_asserted_as_note",
            line.measures[0].warnings.first {
                it.startsWith("highres_only_blank_gap_candidate")
            },
        )
        assertTrue(line.measures.all { measure ->
            measure.warnings.any {
                it == "time_signature_derived_from_uniform_detected_durations_not_printed"
            } &&
                measure.warnings.none {
                    it == "time_signature_not_observed_in_this_crop_retained_line_default"
                }
        })
        val dropped = line.uncertainties.single {
            it.id == "sem-dropped-highres-blank-gap-001"
        }
        assertEquals("n006", dropped.eventId)
        assertEquals(1, dropped.measure)
        assertTrue(line.uncertainties.none { it.id.startsWith("sem-missing-") })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })

        val page = RasterPage(
            page_id = "p001#p1", width_px = 4885, height_px = 589,
            dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 1,
            elapsedMs = 123, rawAssetSha256 = "k".repeat(64),
            width = 4885, height = 589,
            title = "彝族舞曲 p001-s04 highres blank-gap ghost dropped",
        )
        assertEquals(59, proof.page.recognized_notes.size)
        assertEquals(4, proof.page.score.measures.size)
        assertTrue(proof.page.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.page.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(59, scoreEvents.size)
        assertEquals(56, scoreEvents.count { it.duration_tick == 120L })
        assertEquals(2, scoreEvents.count { it.duration_tick == 240L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 960L })
        assertTrue(proof.page.unparsed_symbols.any {
            it.symbol_id == "new-p001-s04-sem-dropped-highres-blank-gap-001"
        })
        assertTrue(proof.page.warnings.any {
            it.contains("sem-dropped-highres-blank-gap-001") &&
                it.contains("no separate note is asserted")
        })
    }

    @Test
    fun realP001S04TwoHighCurvesResolveFromSeparatePartialRawOwners() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice47/results/p001/p001-s04.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(4, line.measures.size)
        assertEquals(listOf(16, 16, 16, 11), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(59, events.size)
        val byId = events.associateBy { it.id }
        for ((startId, stopId) in listOf("n057" to "n058", "n059" to "n060")) {
            val start = byId.getValue(startId)
            val stop = byId.getValue(stopId)
            assertEquals("legato", start.slur?.kind)
            assertEquals(true, start.slur?.start)
            assertTrue(start.slur?.stop == false)
            assertEquals("legato", stop.slur?.kind)
            assertEquals(true, stop.slur?.stop)
            assertTrue(stop.slur?.start == false)
        }
        assertTrue(events.count { it.slur != null } == 4)
        assertTrue(events.count { it.tie != null } == 0)
        assertTrue(
            "overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels" in
                line.measures[3].warnings,
        )
        assertTrue(
            "slur_endpoints_projected_from_isolated_raw_curve_geometry" in
                line.measures[3].warnings,
        )
        assertEquals(4, line.uncertainties.size)
        assertTrue(line.uncertainties.none { it.id == "sem-curve-ambiguous-001" })
        assertTrue(line.uncertainties.any { it.id == "sem-curve-unresolved-001" })
        assertTrue(line.uncertainties.any { it.id == "sem-key-fallback-001" })

        val page = RasterPage(
            page_id = "p001#p1", width_px = 4885, height_px = 589,
            dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 1,
            elapsedMs = 123, rawAssetSha256 = "q".repeat(64),
            width = 4885, height = 589,
            title = "彝族舞曲 p001-s04 two separated high curve owners",
        )
        assertEquals(59, proof.page.recognized_notes.size)
        assertEquals(4, proof.page.score.measures.size)
        assertTrue(proof.page.score.measures.all { it.duration_ticks == 960L })
        assertEquals(2, proof.page.score.slurs.size)
        assertTrue(proof.page.score.slurs.all { it.kind == SlurKind.LEGATO })
        val scoreEvents = proof.page.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(59, scoreEvents.size)
        assertEquals(4, scoreEvents.count { it.slur_ids.isNotEmpty() })
        assertTrue(scoreEvents.none { it.tie != null })
    }

    @Test
    fun realP005FourSystemsPairTwoSamePageBoundaryTiesWithoutLeakingInnerHints() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice32/results/p005",
        )
        val lines = listOf("p005-s01", "p005-s02", "p005-s03", "p005-s04").map {
            LineResultParser.parse(File(dir, "$it.json").readText()) as LineResult
        }
        assertEquals(listOf(46, 32, 35, 29), lines.map { line -> line.measures.sumOf { it.events.size } })
        val candidates = OmrCrossPageTieResolver.collectCandidates(lines)
        assertEquals(4, candidates.size)
        assertEquals(
            listOf(
                Triple(0, BoundaryCurveDirection.OUTGOING_TO_RIGHT, "n042"),
                Triple(1, BoundaryCurveDirection.INCOMING_FROM_LEFT, "n002"),
                Triple(2, BoundaryCurveDirection.OUTGOING_TO_RIGHT, "n031"),
                Triple(3, BoundaryCurveDirection.INCOMING_FROM_LEFT, "n002"),
            ),
            candidates.map { Triple(it.lineIndex, it.direction, it.eventId) },
        )
        assertTrue(candidates.all { it.sourceVoice == "2" })
        assertEquals(
            listOf(3, 0, 0, 1),
            lines.map { line ->
                line.measures.flatMap { it.events }.count { it.slur?.start == true }
            },
        )

        val page = RasterPage(
            page_id = "p005#p1", width_px = 4885, height_px = 7016, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(lines), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "k".repeat(64), width = 4885, height = 7016,
            title = "彝族舞曲 p005 eight cross-system boundary arcs",
        )
        assertTrue(
            proof.boundaryCurveHints.isEmpty(),
            "页内中间系统的边界 hint 不能留给仅处理物理页边界的跨页 resolver",
        )
        val result = proof.page
        assertEquals(142, result.recognized_notes.size)
        assertEquals(18, result.score.measures.size)
        assertEquals(4, result.score.slurs.size)
        val events = result.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(142, events.size)
        val starts = events.filter { it.tie?.is_tie_start == true }
        val stops = events.filter { it.tie?.is_tie_stop == true }
        assertEquals(6, starts.size)
        assertEquals(6, stops.size)
        for (group in listOf("xsys-tie-1-2", "xsys-tie-3-4")) {
            val start = starts.single { it.tie?.tie_group_id == group }
            val stop = stops.single { it.tie?.tie_group_id == group }
            assertEquals(PitchStep.A, start.step)
            assertEquals(PitchStep.A, stop.step)
            assertEquals(3, start.octave)
            assertEquals(3, stop.octave)
            assertEquals(start.tie?.tie_group_id, stop.tie?.tie_group_id)
            assertTrue(start.slur_ids.isEmpty() && stop.slur_ids.isEmpty())
        }
        assertEquals(
            setOf(3, 13),
            starts.filter { it.tie?.tie_group_id?.startsWith("xsys-tie-") == true }
                .map { start -> result.score.measures.indexOfFirst { m -> m.voices.any { v -> v.events.any { it.note_id == start.note_id } } } }
                .toSet(),
        )
        assertEquals(
            setOf(4, 14),
            stops.filter { it.tie?.tie_group_id?.startsWith("xsys-tie-") == true }
                .map { stop -> result.score.measures.indexOfFirst { m -> m.voices.any { v -> v.events.any { it.note_id == stop.note_id } } } }
                .toSet(),
        )
        assertTrue(
            proofreadingIssues(result.score).none {
                it.severity == IssueSeverity.ERROR && "TIE" in it.code
            },
            "两条真实同页跨系统延音线不应产生 TIE 校验错误",
        )
    }

    @Test
    fun realP005S04HighA5OutgoingPairsWithP006S01IncomingAcrossPageBoundary() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice33/results",
        )
        val leftLines = listOf("p005-s01", "p005-s02", "p005-s03", "p005-s04").map {
            LineResultParser.parse(File(dir, "p005/$it.json").readText()) as LineResult
        }
        val rightLines = listOf("p006-s01", "p006-s02", "p006-s03", "p006-s04").map {
            LineResultParser.parse(File(dir, "p006/$it.json").readText()) as LineResult
        }
        val leftCandidates = OmrCrossPageTieResolver.collectCandidates(leftLines)
        assertEquals(5, leftCandidates.size)
        val highOutgoing = leftCandidates.last()
        assertEquals(3, highOutgoing.lineIndex)
        assertEquals(BoundaryCurveDirection.OUTGOING_TO_RIGHT, highOutgoing.direction)
        assertEquals("n029", highOutgoing.eventId)
        assertEquals("1", highOutgoing.sourceVoice)
        assertEquals(BoundaryCurveNoteheadSide.BELOW, highOutgoing.noteheadSide)
        val rightCandidates = OmrCrossPageTieResolver.collectCandidates(rightLines)
        assertEquals(1, rightCandidates.size)
        assertEquals(0, rightCandidates.single().lineIndex)
        assertEquals(BoundaryCurveDirection.INCOMING_FROM_LEFT, rightCandidates.single().direction)
        assertEquals("n001", rightCandidates.single().eventId)
        assertEquals("2", rightCandidates.single().sourceVoice)
        assertEquals(BoundaryCurveNoteheadSide.ABOVE, rightCandidates.single().noteheadSide)

        fun page(lines: List<LineResult>, id: String) = RasterPage(
            page_id = id, width_px = 4885, height_px = 7016, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val left = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(leftLines), page(leftLines, "p005#p1"), pageIndex = 5,
            elapsedMs = 123, rawAssetSha256 = "l".repeat(64), width = 4885, height = 7016,
            title = "彝族舞曲 p005 to p006 boundary",
        )
        val right = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(rightLines), page(rightLines, "p006#p1"), pageIndex = 6,
            elapsedMs = 123, rawAssetSha256 = "r".repeat(64), width = 4885, height = 7016,
            title = "彝族舞曲 p006 after p005 boundary",
        )
        assertEquals(1, left.boundaryCurveHints.size)
        assertEquals(BoundaryCurveDirection.OUTGOING_TO_RIGHT, left.boundaryCurveHints.single().direction)
        assertEquals(BoundaryCurveNoteheadSide.BELOW, left.boundaryCurveHints.single().noteheadSide)
        assertEquals(1, right.boundaryCurveHints.size)
        assertEquals(BoundaryCurveDirection.INCOMING_FROM_LEFT, right.boundaryCurveHints.single().direction)
        assertEquals(BoundaryCurveNoteheadSide.ABOVE, right.boundaryCurveHints.single().noteheadSide)

        val resolved = OmrCrossPageTieResolver.resolve(
            listOf(left.page.score, right.page.score),
            mapOf(0 to left.boundaryCurveHints, 1 to right.boundaryCurveHints),
        )
        val leftEvents = resolved[0].measures.last().voices.flatMap { it.events }
        val rightEvents = resolved[1].measures.first().voices.flatMap { it.events }
        val start = leftEvents.single { it.tie?.is_tie_start == true && it.note_id == left.boundaryCurveHints.single().noteId }
        val stop = rightEvents.single { it.tie?.is_tie_stop == true && it.note_id == right.boundaryCurveHints.single().noteId }
        assertEquals("xpage-tie-1-2", start.tie?.tie_group_id)
        assertEquals(start.tie?.tie_group_id, stop.tie?.tie_group_id)
        assertEquals(PitchStep.A, start.step)
        assertEquals(5, start.octave)
        assertEquals(PitchStep.A, stop.step)
        assertEquals(5, stop.octave)
        assertTrue(start.slur_ids.isEmpty() && stop.slur_ids.isEmpty())
        assertEquals(7, resolved[0].measures.flatMap { it.voices }.flatMap { it.events }
            .count { it.tie?.is_tie_start == true })
        val merged = OmrBookMerger.merge("d053-p005-p006", resolved)!!
        assertTrue(
            proofreadingIssues(merged).none {
                it.severity == IssueSeverity.ERROR && "TIE" in it.code
            },
            "跨页配对后整本 Score 不应有 TIE 校验错误",
        )
    }

    @Test
    fun realR167MixedTpqSavedPagesMergeAt1440WithoutRoundingTicks() {
        // Actual R167 cache written after pages 1–15 were proofread: 14 pages
        // at 480 TPQ and page 12 at 1440 TPQ because of its printed 9:8 group.
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice69/raw-r167-cache",
        )
        val pages = (0 until 15).map { index ->
            val file = File(dir, "rqp-36f29a89b7d1cbfb-$index.musicxml")
            assertTrue(file.isFile, "缺少 R167 真实校对页缓存：${file.name}")
            MusicXmlScoreParser().parse(file.readBytes(), ScoreFormat.MUSICXML)
        }
        assertEquals(15, pages.size)
        assertEquals(
            List(15) { if (it == 11) 1440 else 480 },
            pages.map { it.ticks_per_quarter },
        )

        val merged = assertNotNull(
            OmrBookMerger.merge("36f29a89b7d1cbfb", pages, "彝族舞曲（杨雪霏版）"),
        )
        assertEquals(1440, merged.ticks_per_quarter)
        assertEquals(pages.sumOf { it.measures.size }, merged.measures.size)
        assertEquals(
            pages.sumOf { page -> page.measures.sumOf { m -> m.voices.sumOf { it.events.size } } },
            merged.measures.sumOf { m -> m.voices.sumOf { it.events.size } },
        )

        var measureOffset = 0
        var tickOffset = 0L
        for ((pageIndex, page) in pages.withIndex()) {
            val factor = 1440L / page.ticks_per_quarter
            val baseTick = page.measures.first().start_tick
            assertEquals(
                page.measures.map { tickOffset + (it.start_tick - baseTick) * factor },
                merged.measures.drop(measureOffset).take(page.measures.size).map { it.start_tick },
                "第 ${pageIndex + 1} 页小节起点须精确放大",
            )
            val expectedEvents = page.measures
                .flatMap { it.voices }
                .flatMap { it.events }
                .map { Triple(it.onset_tick * factor, it.duration_tick * factor, it.is_grace) }
            val actualEvents = merged.measures.drop(measureOffset).take(page.measures.size)
                .flatMap { it.voices }
                .flatMap { it.events }
                .map { Triple(it.onset_tick, it.duration_tick, it.is_grace) }
            assertEquals(expectedEvents, actualEvents, "第 ${pageIndex + 1} 页事件 onset/时值/倚音须精确放大")
            measureOffset += page.measures.size
            tickOffset += page.measures.maxOf { it.start_tick - baseTick + it.duration_ticks } * factor
        }

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(merged).encodeToByteArray(), ScoreFormat.MUSICXML,
        )
        assertEquals(1440, reparsed.ticks_per_quarter)
        assertEquals(merged.measures.size, reparsed.measures.size)
        fun eventMultiset(score: com.guitarscore.contract.Score): List<String> =
            score.measures.flatMap { it.voices }.flatMap { it.events }
                .map { "${it.onset_tick}:${it.duration_tick}:${it.is_grace}" }
                .sorted()
        assertEquals(
            eventMultiset(merged),
            eventMultiset(reparsed),
            "整本写回再解析后 onset/时值/倚音多重集须完全相同",
        )
    }

    @Test
    fun realP006S01VoiceTwoTieAcrossInterveningUpperVoiceEntersProofreadingScore() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice53/results/r5/p006-s01.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(40, sourceEvents.size)
        assertEquals(listOf(6, 13, 10, 11), line.measures.map { it.events.size })
        val byId = sourceEvents.associateBy { it.id }
        val start = byId.getValue("n002")
        val stop = byId.getValue("n006")
        assertEquals(1, sourceEvents.count { it.tie?.start == true })
        assertEquals(1, sourceEvents.count { it.tie?.stop == true })
        assertEquals(true, start.tie?.start)
        assertEquals(false, start.tie?.stop)
        assertEquals(false, stop.tie?.start)
        assertEquals(true, stop.tie?.stop)
        assertEquals("A", start.step)
        assertEquals("A", stop.step)
        assertEquals(3, start.octave)
        assertEquals(3, stop.octave)
        assertEquals("quarter", start.type)
        assertEquals("quarter", stop.type)
        assertEquals("1", start.duration)
        assertEquals("1", stop.duration)
        assertEquals("0", start.onset)
        assertEquals("1", stop.onset)
        assertEquals("2", start.voice)
        assertEquals("2", stop.voice)
        assertTrue(start.slur == null && stop.slur == null)
        assertEquals("1", byId.getValue("n005").voice)

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p006#p1", width_px = 4885, height_px = 598,
                dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "v".repeat(64),
            width = 4885, height = 598,
            title = "彝族舞曲 p006-s01 voice-two tie crosses upper-voice columns",
        )
        assertEquals(38, proof.page.recognized_notes.size)
        val score = proof.page.score
        assertEquals(4, score.measures.size)
        val scoreEvents = score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(40, scoreEvents.size)
        val starts = scoreEvents.filter { it.tie?.is_tie_start == true }
        val stops = scoreEvents.filter { it.tie?.is_tie_stop == true }
        assertEquals(1, starts.size)
        assertEquals(1, stops.size)
        assertEquals(starts.single().tie?.tie_group_id, stops.single().tie?.tie_group_id)
        assertEquals(PitchStep.A, starts.single().step)
        assertEquals(PitchStep.A, stops.single().step)
        assertEquals(3, starts.single().octave)
        assertEquals(3, stops.single().octave)
        assertTrue(starts.single().slur_ids.isEmpty() && stops.single().slur_ids.isEmpty())
        assertTrue(
            proofreadingIssues(score).none {
                it.severity == IssueSeverity.ERROR && "TIE" in it.code
            },
            "同一声音内跨过另一声部印刷列的延音线不应产生 TIE 校验错误",
        )
    }

    @Test
    fun realChordMemberTiesEnterProofreadingScoreAsTwoDistinctPairs() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice28/results/p004/p004-s03.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(55, sourceEvents.size)
        assertEquals(2, sourceEvents.count { it.tie?.start == true })
        assertEquals(2, sourceEvents.count { it.tie?.stop == true })
        assertEquals(4, sourceEvents.count { it.tie != null })
        val sourceById = sourceEvents.associateBy { it.id }
        for ((startId, stopId, step) in listOf(
            Triple("n052", "n054", "A"),
            Triple("n053", "n055", "E"),
        )) {
            assertEquals(step, sourceById.getValue(startId).step)
            assertEquals(step, sourceById.getValue(stopId).step)
            assertEquals(5, sourceById.getValue(startId).octave)
            assertEquals(5, sourceById.getValue(stopId).octave)
            assertEquals(true, sourceById.getValue(startId).tie?.start)
            assertTrue(sourceById.getValue(startId).tie?.stop == false)
            assertEquals(true, sourceById.getValue(stopId).tie?.stop)
            assertTrue(sourceById.getValue(stopId).tie?.start == false)
        }

        val page = RasterPage(
            page_id = "p004#p1", width_px = 4885, height_px = 520, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "g".repeat(64), width = 4885, height = 520,
            title = "彝族舞曲 p004-s03 chord member ties",
        ).page
        assertEquals(55, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(55, scoreEvents.size)
        val starts = scoreEvents.filter { it.tie?.is_tie_start == true }
        val stops = scoreEvents.filter { it.tie?.is_tie_stop == true }
        assertEquals(2, starts.size)
        assertEquals(2, stops.size)
        assertEquals(setOf(PitchStep.A, PitchStep.E), starts.map { it.step }.toSet())
        assertEquals(starts.map { it.step }.toSet(), stops.map { it.step }.toSet())
        val startGroups = starts.mapNotNull { it.tie?.tie_group_id }
        val stopGroups = stops.mapNotNull { it.tie?.tie_group_id }
        assertEquals(2, startGroups.toSet().size)
        assertEquals(startGroups.toSet(), stopGroups.toSet())
        assertTrue(
            proofreadingIssues(proof.score).none {
                it.severity == IssueSeverity.ERROR && "TIE" in it.code
            },
            "两条真实和弦成员延音线不应产生 TIE 校验错误",
        )
    }

    @Test
    fun realCrossBarlineTiesEnterProofreadingScoreAsAdjacentMeasurePairs() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice29/results/p005/p005-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(32, sourceEvents.size)
        assertEquals(5, line.measures.size)
        assertEquals(2, sourceEvents.count { it.tie?.start == true })
        assertEquals(2, sourceEvents.count { it.tie?.stop == true })
        assertEquals(4, sourceEvents.count { it.tie != null })
        val sourceById = sourceEvents.associateBy { it.id }
        for ((startId, stopId) in listOf(
            "n009" to "n015",
            "n022" to "n028",
        )) {
            val start = sourceById.getValue(startId)
            val stop = sourceById.getValue(stopId)
            assertEquals("A", start.step)
            assertEquals(3, start.octave)
            assertEquals(3, stop.octave)
            assertEquals("half", start.type)
            assertEquals("half", stop.type)
            assertEquals("0", start.onset)
            assertEquals("0", stop.onset)
            assertEquals("2", start.duration)
            assertEquals("2", stop.duration)
            assertEquals("2", start.voice)
            assertEquals("2", stop.voice)
            assertEquals(true, start.tie?.start)
            assertTrue(start.tie?.stop == false)
            assertEquals(true, stop.tie?.stop)
            assertTrue(stop.tie?.start == false)
        }

        val page = RasterPage(
            page_id = "p005#p1", width_px = 4885, height_px = 515, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "h".repeat(64), width = 4885, height = 515,
            title = "彝族舞曲 p005-s02 cross-barline ties",
        ).page
        assertEquals(32, proof.recognized_notes.size)
        assertEquals(5, proof.score.measures.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(32, scoreEvents.size)
        val starts = scoreEvents.filter { it.tie?.is_tie_start == true }
        val stops = scoreEvents.filter { it.tie?.is_tie_stop == true }
        assertEquals(2, starts.size)
        assertEquals(2, stops.size)
        assertEquals(setOf(1, 3), starts.map { it.measure_index }.toSet())
        assertEquals(setOf(2, 4), stops.map { it.measure_index }.toSet())
        assertEquals(setOf(PitchStep.A), starts.map { it.step }.toSet())
        assertEquals(setOf(PitchStep.A), stops.map { it.step }.toSet())
        val groupIds = starts.mapNotNull { it.tie?.tie_group_id }
        assertEquals(2, groupIds.toSet().size)
        assertEquals(groupIds.toSet(), stops.mapNotNull { it.tie?.tie_group_id }.toSet())
        for (start in starts) {
            val group = start.tie?.tie_group_id
            assertTrue(group?.isNotBlank() == true)
            val stop = stops.single { it.tie?.tie_group_id == group }
            assertEquals(start.measure_index + 1, stop.measure_index)
            assertEquals(start.pitch_midi, stop.pitch_midi)
        }
        assertTrue(
            proofreadingIssues(proof.score).none {
                it.severity == IssueSeverity.ERROR && "TIE" in it.code
            },
            "跨小节延音线不应产生 TIE 校验错误",
        )
    }

    @Test
    fun realDoubleFlagSixteenthsCompleteInheritedTwoFourMeasureInScore() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice15/p000/p000-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(34, line.measures.sumOf { it.events.size })
        val third = line.measures[2]
        val byId = third.events.associateBy { it.id }
        assertEquals("16th", byId.getValue("n025").type)
        assertEquals("1/4", byId.getValue("n025").duration)
        assertEquals("1/2", byId.getValue("n025").onset)
        assertEquals("16th", byId.getValue("n030").type)
        assertEquals("1/4", byId.getValue("n030").duration)
        assertEquals("5/4", byId.getValue("n030").onset)
        assertEquals("15/8", byId.getValue("n034").onset)

        val page = RasterPage(
            page_id = "p000#p1", width_px = 4885, height_px = 474, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "b".repeat(64), width = 4885, height = 474, title = "彝族舞曲 p000-s02",
        ).page
        assertEquals(34, proof.recognized_notes.size)
        assertEquals(3, proof.score.measures.size)
        val thirdScoreEvents = proof.score.measures[2].voices.flatMap { it.events }
        assertEquals(14, thirdScoreEvents.size)
        assertEquals(960, thirdScoreEvents.sumOf { it.duration_tick })
        val blockingIssues = proofreadingIssues(proof.score).filter { it.severity == IssueSeverity.ERROR }
        assertTrue(blockingIssues.isEmpty(), "双符尾16分音符应使三小节都合2/4：$blockingIssues")
    }

    @Test
    fun realUniquePixelResolvedSlurEntersProofreadingScore() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice16/p000/p000-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(34, line.measures.sumOf { it.events.size })
        val sourceEvents = line.measures.flatMap { it.events }
        assertEquals(7, sourceEvents.count { it.slur?.start == true })
        assertEquals(7, sourceEvents.count { it.slur?.stop == true })
        assertEquals(14, sourceEvents.count { it.slur != null })
        val thirdById = line.measures[2].events.associateBy { it.id }
        assertEquals("legato", thirdById.getValue("n023").slur?.kind)
        assertEquals("legato", thirdById.getValue("n024").slur?.kind)
        assertEquals(true, thirdById.getValue("n023").slur?.start)
        assertEquals(true, thirdById.getValue("n024").slur?.stop)

        val page = RasterPage(
            page_id = "p000#p1", width_px = 4885, height_px = 474, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 123,
            rawAssetSha256 = "e".repeat(64), width = 4885, height = 474,
            title = "彝族舞曲 p000-s02 pixel-resolved slur",
        ).page
        assertEquals(7, proof.score.slurs.size)
        assertTrue(proof.score.slurs.all { it.kind == SlurKind.LEGATO })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(14, scoreEvents.count { it.slur_ids.isNotEmpty() })
        assertTrue(proofreadingIssues(proof.score).filter { it.severity == IssueSeverity.ERROR }.isEmpty())
    }

    @Test
    fun d053ReplayPrintedRightFingersSurviveSaveReadBackAndLayout() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice176/replay-line-result",
        )
        val expected = linkedMapOf(
            "p006-s01" to listOf("i", "a", "m", "i", "i", "i", "i"),
            "p007-s02" to listOf("i", "a", "m", "i", "i"),
            "p007-s03" to listOf("i", "i"),
            "p009-s04" to listOf("i", "a", "m", "i", "i", "i", "i"),
        )
        for ((systemId, fingers) in expected) {
            val line = LineResultParser.parse(File(dir, "$systemId.json").readText()) as LineResult
            val page = RasterPage(
                page_id = "$systemId#p1", width_px = 2380, height_px = 3368, dpi = 288,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            )
            val proof = NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(line)), page, pageIndex = 0, elapsedMs = 1,
                rawAssetSha256 = "7".repeat(64), width = 2380, height = 3368, title = systemId,
            ).page
            val saved = MusicXmlWriter.write(proof.score)
            assertEquals(fingers.size, Regex("<pluck>").findAll(saved).count(), systemId)
            val parsed = MusicXmlScoreParser().parse(saved.encodeToByteArray(), ScoreFormat.MUSICXML)
            val parsedEvents = parsed.measures.flatMap { it.voices }.flatMap { it.events }
            val actual = parsedEvents.filter { !it.is_rest }.mapNotNull { it.right_finger }
            assertEquals(fingers, actual, "$systemId saved/read-back right_finger")
            assertTrue(parsedEvents.filter { !it.is_rest && it.right_finger != null }
                .all { it.string_id == null && it.fret == null }, "$systemId must not fabricate string/fret")

            val timeline = ScoreSemantics.expand(parsed)
            val fingering = FingeringResult(
                version = "1.4.0", timeline_revision = parsed.score_revision,
                algo_version = "test/empty", locked_note_ids = emptySet(),
                candidate_count = 0, selected_candidate_rank = 0,
                candidates = emptyList(), unsolvable = emptyList(),
            )
            val layout = ScoreLayoutEngine(LayoutRules(), AnnotationLevel.FULL).build(
                parsed, timeline, fingering,
                Viewport(1200.0, 1600.0, Orientation.PORTRAIT, 1.0),
                LayoutMode.PAGE, LayoutOptions(),
            )
            val glyphs = (0 until layout.system_count).flatMap { layout.system(it).glyphs }
                .filter { it.kind == "right_finger" }.map { it.text }
            assertEquals(fingers, glyphs, "$systemId layout right_finger glyphs")
        }
    }

    private fun realNewRecognitionLines(): List<LineResult> {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice",
        )
        return listOf("p002-s01.json").map { name ->
            LineResultParser.parse(File(dir, name).readText()) as LineResult
        }
    }

    @Test
    fun realAdjacentBoundaryCurvesExposeExactlyOneA3HintInEachDirection() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice17",
        )
        val leftLine = LineResultParser.parse(File(dir, "p000/p000-s04.json").readText()) as LineResult
        val rightLine = LineResultParser.parse(File(dir, "p001-s01-single/p001-s01.json").readText()) as LineResult
        val page = RasterPage(
            page_id = "p000#p1", width_px = 4885, height_px = 474, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val left = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(leftLine)), page, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "a".repeat(64), width = 4885, height = 474,
        )
        val leftHint = left.boundaryCurveHints.single()
        assertEquals(BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftHint.direction)
        assertEquals("2", leftHint.sourceVoice)
        // 右侧真实单页还有 m3 多个事件缺 onset，产品适配层按 fail-closed 拒绝整页；
        // 因此这里只独立复核语义层确实给 n001 一个入左开口候选，不冒充已生成整页 Score。
        val rightCandidates = OmrCrossPageTieResolver.collectCandidates(listOf(rightLine))
        val rightHint = rightCandidates.single()
        assertEquals(BoundaryCurveDirection.INCOMING_FROM_LEFT, rightHint.direction)
        assertEquals("n001", rightHint.eventId)
        assertEquals("2", rightHint.sourceVoice)
        assertEquals(leftHint.sourceVoice, rightHint.sourceVoice)
    }

    @Test
    fun realRecoveredP001PageEntersScoreAndPairsItsA3WithThePreviousPage() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice19",
        )
        val leftLine = LineResultParser.parse(File(dir, "p000/p000-s04.json").readText()) as LineResult
        val rightLine = LineResultParser.parse(File(dir, "r5-p001/p001-s01.json").readText()) as LineResult
        assertEquals(4, rightLine.measures.size)
        assertEquals(63, rightLine.measures.sumOf { it.events.size })
        assertEquals(62, rightLine.measures.sumOf { m -> m.events.count { it.kind == "note" } })
        assertTrue(rightLine.measures.flatMap { it.events }.none { it.id == "n019" })
        assertTrue(rightLine.measures.flatMap { it.events }.all {
            !it.type.isNullOrBlank() && !it.duration.isNullOrBlank() &&
                !it.onset.isNullOrBlank() && it.voice != "unspecified" && it.voice != "unassigned"
        })
        val dropped = rightLine.uncertainties.single { it.id == "sem-dropped-morph-accidental-001" }
        assertEquals("n019", dropped.eventId)
        assertEquals(3, dropped.measure)
        assertEquals(20, rightLine.measures[2].events.size)
        assertEquals(24, rightLine.measures[3].events.size)

        val leftPage = RasterPage(
            page_id = "p000#p1", width_px = 4885, height_px = 474, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val rightPage = RasterPage(
            page_id = "p001#p1", width_px = 4885, height_px = 551, dpi = 600,
            format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
        )
        val leftProof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(leftLine)), leftPage, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "a".repeat(64), width = 4885, height = 474,
        )
        val rightProof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(rightLine)), rightPage, pageIndex = 1, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 4885, height = 551,
        )
        assertEquals(62, rightProof.page.recognized_notes.size)
        assertEquals(4, rightProof.page.score.measures.size)
        assertEquals(960, rightProof.page.score.measures[2].duration_ticks)
        assertEquals(1440, rightProof.page.score.measures[3].duration_ticks)

        val leftHints = leftProof.boundaryCurveHints
        val rightHints = rightProof.boundaryCurveHints
        assertEquals(1, leftHints.size)
        assertEquals(1, rightHints.size)
        assertEquals(BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftHints.single().direction)
        assertEquals(BoundaryCurveDirection.INCOMING_FROM_LEFT, rightHints.single().direction)
        val resolved = OmrCrossPageTieResolver.resolve(
            listOf(leftProof.page.score, rightProof.page.score),
            mapOf(0 to leftHints, 1 to rightHints),
        )
        val leftTies = resolved[0].measures.flatMap { it.voices }.flatMap { it.events }
            .filter { it.tie?.is_tie_start == true }
        val rightTies = resolved[1].measures.flatMap { it.voices }.flatMap { it.events }
            .filter { it.tie?.is_tie_stop == true }
        assertEquals(1, leftTies.size)
        assertEquals(1, rightTies.size)
        assertEquals("xpage-tie-1-2", leftTies.single().tie?.tie_group_id)
        assertEquals(leftTies.single().tie?.tie_group_id, rightTies.single().tie?.tie_group_id)
    }

    @Test
    fun realP001CrossPageTieSurvivesWholeBookCacheWritebackColdRebuildAndReopen() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice19",
        )
        val leftLine = LineResultParser.parse(File(dir, "p000/p000-s04.json").readText()) as LineResult
        val rightLine = LineResultParser.parse(File(dir, "r5-p001/p001-s01.json").readText()) as LineResult
        val leftProof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(leftLine)),
            RasterPage(
                page_id = "p000#p1", width_px = 4885, height_px = 474, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 1, rawAssetSha256 = "a".repeat(64),
            width = 4885, height = 474,
        )
        val rightProof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(rightLine)),
            RasterPage(
                page_id = "p001#p1", width_px = 4885, height_px = 551, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 1, elapsedMs = 1, rawAssetSha256 = "b".repeat(64),
            width = 4885, height = 551,
        )
        val originalId = "d053realp000p001"
        val title = "Lágrima D-053 真实相邻页"
        val store = D053RealPersistenceStore()
        val library = UserLibrary(store)
        assertTrue(library.writeRecognitionPage(originalId, 0, leftProof.page.score))
        assertTrue(library.writeRecognitionPage(originalId, 1, rightProof.page.score))
        assertTrue(library.readRecognitionPage(originalId, 0)!!.measures
            .flatMap { it.voices }.flatMap { it.events }.none { it.tie != null })
        assertTrue(library.readRecognitionPage(originalId, 1)!!.measures
            .flatMap { it.voices }.flatMap { it.events }.none { it.tie != null })

        val hints = mapOf(0 to leftProof.boundaryCurveHints, 1 to rightProof.boundaryCurveHints)
        val built = assertNotNull(
            rebuildRecognitionBookInLibrary(
                library, originalId, 2, title, boundaryCurveHints = hints,
            ),
        )
        assertEquals("mx-book-$originalId", built.id)
        val book = assertNotNull(library.readScore(built.id))
        assertEquals(7, book.measures.size)
        val bookEvents = book.measures.flatMap { it.voices }.flatMap { it.events }
        val starts = bookEvents.filter { it.tie?.is_tie_start == true }
        val stops = bookEvents.filter { it.tie?.is_tie_stop == true }
        assertEquals(1, starts.size)
        assertEquals(1, stops.size)
        val start = starts.single()
        val stop = stops.single()
        assertTrue(start.tie?.tie_group_id?.isNotBlank() == true)
        assertEquals(start.tie?.tie_group_id, stop.tie?.tie_group_id)
        assertEquals(PitchStep.A, start.step)
        assertEquals(3, start.octave)
        assertEquals(start.pitch_midi, stop.pitch_midi)
        assertEquals(2, start.measure_index)
        assertEquals(3, stop.measure_index)
        assertTrue(
            ScoreSemantics.validate(book)
                .none { it.severity == IssueSeverity.ERROR && "TIE" in it.code },
        )

        val cacheTies = ArrayList<com.guitarscore.contract.Event>()
        for (pageIndex in 0..1) {
            val pageEvents = assertNotNull(library.readRecognitionPage(originalId, pageIndex)).measures
                .flatMap { it.voices }.flatMap { it.events }
            val tied = pageEvents.filter { it.tie != null }
            assertEquals(1, tied.size)
            cacheTies += tied.single()
        }
        assertEquals(true, cacheTies[0].tie?.is_tie_start)
        assertEquals(true, cacheTies[1].tie?.is_tie_stop)
        assertTrue(cacheTies[0].tie?.tie_group_id?.isNotBlank() == true)
        assertTrue(cacheTies[1].tie?.tie_group_id?.isNotBlank() == true)
        // MusicXML reads each page as its own Score and renames that Score's local
        // tie group. The cross-page relation is persisted by complementary start/stop
        // flags; after whole-book merge/reparse the final pair must share one group.

        // No in-memory hints after restart: the completed tie must already be in both
        // persisted page caches before the whole-book rebuild can use them again.
        val restartedStore = D053RealPersistenceStore().also {
            it.files.putAll(store.files.mapValues { (_, bytes) -> bytes.copyOf() })
        }
        val cold = UserLibrary(restartedStore)
        val rebuilt = assertNotNull(
            rebuildRecognitionBookInLibrary(cold, originalId, 2, title),
        )
        assertEquals(built.id, rebuilt.id)
        assertEquals(listOf(built.id), cold.entries().map { it.id })
        val reopenedScore = assertNotNull(cold.readScore(built.id))
        val reopened = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(reopenedScore).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val reopenedEvents = reopened.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(1, reopenedEvents.count { it.tie?.is_tie_start == true })
        assertEquals(1, reopenedEvents.count { it.tie?.is_tie_stop == true })
        val reopenedStart = reopenedEvents.single { it.tie?.is_tie_start == true }
        val reopenedStop = reopenedEvents.single { it.tie?.is_tie_stop == true }
        assertEquals(reopenedStart.tie?.tie_group_id, reopenedStop.tie?.tie_group_id)
    }

    @Test
    fun realP001BeamedChordTripletsEnterProofreadingAndP002S04SourceEndsInTwoTies() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice34/results",
        )
        val p002Line = LineResultParser.parse(
            File(dir, "p002/p002-s04.json").readText(),
        ) as LineResult
        assertEquals(2, p002Line.measures.size)
        assertEquals(75, p002Line.measures.sumOf { it.events.size })
        val p002Source = p002Line.measures.flatMap { it.events }
        assertEquals(24, p002Source.count { it.tuplet == Tuplet(3, 2) })
        assertEquals(24, p002Source.count { it.type == "32nd" && it.duration == "1/12" })
        for (group in listOf("E" to 6, "G" to 5)) {
            val start = p002Source.single {
                it.id == if (group.first == "E") "n072" else "n073"
            }
            val stop = p002Source.single {
                it.id == if (group.first == "E") "n074" else "n075"
            }
            assertEquals(group.first, start.step)
            assertEquals(group.first, stop.step)
            assertEquals(group.second, start.octave)
            assertEquals(group.second, stop.octave)
            assertEquals("11/12", start.onset)
            assertEquals("32nd", start.type)
            assertEquals("1/12", start.duration)
            assertEquals("1", stop.onset)
            assertEquals("quarter", stop.type)
            assertEquals("1", stop.duration)
            assertEquals(true, start.tie?.start)
            assertTrue(start.tie?.stop == false)
            assertEquals(true, stop.tie?.stop)
            assertTrue(stop.tie?.start == false)
        }

        // Only the right measure is complete; the left measure still has 45
        // null onsets from missing chord rows and low-confidence raw beams.
        // Keep the real proofreading input fail-closed until those are proven.
        assertEquals(45, p002Line.measures.first().events.count { it.onset == null })
        assertTrue(
            runCatching {
                NewRecognitionAdapter.toProofreadingPage(
                    NewRecognitionPageDraft(listOf(p002Line)),
                    RasterPage(
                        page_id = "p002#p1", width_px = 4885, height_px = 548, dpi = 600,
                        format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
                    ),
                    pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "t".repeat(64),
                    width = 4885, height = 548,
                    title = "彝族舞曲 p002-s04 beamed chord triplets",
                )
            }.exceptionOrNull()?.message?.contains("缺少可解析 onset") == true,
        )

        // The same complete chord-beam pattern was also present in the last
        // measure of p001-s01. Its older 16th/eighth-style values were wrong:
        // four printed triplet groups each contain three dyad columns.
        val p001Line = LineResultParser.parse(
            File(dir, "p001/p001-s01.json").readText(),
        ) as LineResult
        val p001Last = p001Line.measures.last()
        assertEquals(24, p001Last.events.size)
        assertTrue(p001Last.events.all {
            it.type == "16th" && it.duration == "1/6" && it.tuplet == Tuplet(3, 2)
        })
        val p001Proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(p001Line)),
            RasterPage(
                page_id = "p001#p1", width_px = 4885, height_px = 598, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "u".repeat(64),
            width = 4885, height = 598, title = "彝族舞曲 p001-s01 chord triplets",
        ).page
        assertEquals(62, p001Proof.recognized_notes.size)
        assertEquals(4, p001Proof.score.measures.size)
        val p001LastEvents = p001Proof.score.measures.last().voices.flatMap { it.events }
        assertEquals(24, p001LastEvents.size)
        assertEquals(24, p001LastEvents.count { it.duration_tick == 80L })
        assertTrue(p001LastEvents.none { it.tie != null || it.slur_ids.isNotEmpty() })
    }

    @Test
    fun realP002S04MissingChordMembersRecoverAndWholeLineEntersProofreadingScore() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice35/results",
        )
        val line = LineResultParser.parse(
            File(dir, "p002/p002-s04.json").readText(),
        ) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(75, line.measures.sumOf { it.events.size })
        val left = line.measures.first()
        assertEquals(49, left.events.size)
        assertTrue(left.events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned" && it.duration != "null"
        })
        assertEquals(48, left.events.count { it.tuplet == Tuplet(3, 2) })
        assertEquals(48, left.events.count { it.duration == "1/12" && it.voice == "1" })
        assertEquals(1, left.events.count { it.type == "half" && it.duration == "2" && it.voice == "2" })
        val missingRowIds = setOf("n005", "n011", "n029", "n035", "n041")
        for (id in missingRowIds) {
            val event = left.events.single { it.id == id }
            assertEquals("32nd", event.type)
            assertEquals("1/12", event.duration)
            assertEquals("1", event.voice)
            assertEquals(Tuplet(3, 2), event.tuplet)
            assertTrue(event.onset != null)
        }
        assertEquals(
            listOf("0", "1/12", "1/6", "1/4", "1/3", "5/12", "1/2", "7/12",
                "2/3", "3/4", "5/6", "11/12", "1", "13/12", "7/6", "5/4",
                "4/3", "17/12", "3/2", "19/12", "5/3", "7/4", "11/6", "23/12"),
            left.events.filter { it.voice == "1" }
                .map { it.onset!! }.distinct().sortedBy { parserRational(it) },
        )

        val page = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p002#p1", width_px = 4885, height_px = 548, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "v".repeat(64),
            width = 4885, height = 548,
            title = "彝族舞曲 p002-s04 eight chord-triplet groups",
        ).page
        assertEquals(75, page.recognized_notes.size)
        assertEquals(2, page.score.measures.size)
        val first = page.score.measures.first().voices.flatMap { it.events }
        assertEquals(49, first.size)
        assertEquals(48, first.count { it.duration_tick == 40L && it.slur_ids.isEmpty() })
        assertEquals(1, first.count { it.duration_tick == 960L })
        val allEvents = page.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(75, allEvents.size)
        assertEquals(72, allEvents.count { it.duration_tick == 40L })
        assertEquals(2, allEvents.count { it.duration_tick == 480L })
        assertEquals(1, allEvents.count { it.duration_tick == 960L })
        assertEquals(2, allEvents.count { it.tie?.is_tie_start == true })
        assertEquals(2, allEvents.count { it.tie?.is_tie_stop == true })
        assertTrue(
            ScoreSemantics.validate(page.score)
               .none { it.severity == IssueSeverity.ERROR && "TIE" in it.code },
        )
    }

    @Test
    fun realP003S02CrossedRawMeasureFramesFollowPrintedBarlineBoundaries() {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice38/results",
        )
        val line = LineResultParser.parse(
            File(dir, "p003/p003-s02.json").readText(),
        ) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(32, 32), line.measures.map { it.events.size })
        assertTrue(line.measures.all {
            "overlapping_raw_measure_frames_reclipped_to_printed_barlines" in it.warnings
        })
        assertEquals(0, line.measures[0].events.count { it.onset == null })
        assertEquals(17, line.measures[1].events.count { it.onset == null })
        val moved = line.measures[1].events.associateBy { it.id }
        assertEquals("0", moved.getValue("n033").onset)
        assertEquals("1/8", moved.getValue("n034").onset)
        assertEquals("32nd", moved.getValue("n033").type)
        assertEquals("64th", moved.getValue("n034").type)
        // The three raw-missing notes still block measure 2's clock.  This
        // boundary repair must not turn those unresolved fields into guesses.
        assertEquals(3, line.measures[1].events.count { it.type == null })
    }

    @Test
    fun realP003S02MissingHighres64thsUnblockWholeLineProofreading() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice39/results/p003/p003-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(32, 32), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(64, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned" && it.voice != "unspecified"
        })
        val second = line.measures[1].events.associateBy { it.id }
        for ((id, onset) in mapOf(
            "n048" to "17/16", "n055" to "13/8", "n064" to "9/4",
        )) {
            val recovered = second.getValue(id)
            assertEquals("64th", recovered.type)
            assertEquals("1/16", recovered.duration)
            assertEquals("1", recovered.voice)
            assertEquals(onset, recovered.onset)
        }
        assertTrue(
            "highres_only_missing_note_recovered_from_four_pixel_beam_bars_and_" +
                "raw_backed_same_height_64th_voice" in line.measures[1].warnings,
        )
        val missing = line.uncertainties.filter { it.id.startsWith("sem-missing-") }
        assertEquals(setOf("n048", "n055", "n064"), missing.map { it.eventId }.toSet())
        assertTrue(missing.all { it.reason.contains("four pixel-verified beam bars") })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-fallback-001" })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-derived-001" })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p003#p1", width_px = 4885, height_px = 710, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "w".repeat(64),
            width = 4885, height = 710,
            title = "彝族舞曲 p003-s02 recovered four-beam highres-only 64ths",
        ).page
        assertEquals(64, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(64, scoreEvents.size)
        assertEquals(51, scoreEvents.count { it.duration_tick == 30L })
        assertEquals(12, scoreEvents.count { it.duration_tick == 60L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 120L })
        assertTrue(proof.unparsed_symbols.any {
            it.symbol_id == "new-p003-s02-sem-missing-001"
        })
    }

    @Test
    fun realP003S02FourUpwardPixelBeamsReconcileAllSixtyFourNotesToTwoFour() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice40/results/p003/p003-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(32, 32), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(64, events.size)
        assertTrue(events.all {
            it.type == "64th" && it.duration == "1/16" &&
                it.voice == "1" && it.onset != null
        })
        assertTrue(line.measures.all {
            "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem" in it.warnings &&
                "time_signature_derived_from_uniform_detected_durations_not_printed" in it.warnings
        })
        val second = line.measures[1].events.associateBy { it.id }
        for ((id, onset) in mapOf(
            "n033" to "0", "n045" to "3/4", "n049" to "1", "n061" to "7/4",
        )) {
            assertEquals("64th", second.getValue(id).type)
            assertEquals("1/16", second.getValue(id).duration)
            assertEquals(onset, second.getValue(id).onset)
        }
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        val missing = line.uncertainties.filter { it.id.startsWith("sem-missing-") }
        assertEquals(setOf("n048", "n055", "n064"), missing.map { it.eventId }.toSet())

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p003#p1", width_px = 4885, height_px = 710, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "x".repeat(64),
            width = 4885, height = 710,
            title = "彝族舞曲 p003-s02 four upward pixel beams derive two-four",
        ).page
        assertEquals(64, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(64, scoreEvents.size)
        assertTrue(scoreEvents.all { it.duration_tick == 30L })
        assertTrue(proof.unparsed_symbols.any {
            it.symbol_id == "new-p003-s02-sem-missing-001"
        })
    }

    @Test
    fun realP003S02ThreeAgainstFour64thsSplitBothVoicesAndEnterProofreading() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice114/results/p003/p003-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(32, 32), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(64, events.size)
        val upper = events.filter { it.voice == "1" }
        val lower = events.filter { it.voice == "2" }
        assertEquals(48, upper.size)
        assertEquals(16, lower.size)
        assertTrue(upper.all {
            it.type == "64th" && it.duration == "1/12" &&
                it.tuplet == Tuplet(3, 4) && !it.rest
        })
        assertTrue(lower.all {
            it.type == "16th" && it.duration == "1/4" &&
                it.tuplet == null && !it.rest
        })
        for (measure in line.measures) {
            val upperEvents = measure.events.filter { it.voice == "1" }
            val lowerEvents = measure.events.filter { it.voice == "2" }
            assertEquals(24, upperEvents.size)
            assertEquals(8, lowerEvents.size)
            for ((index, event) in upperEvents.withIndex()) {
                assertEquals(index.toDouble(), parserRational(event.onset!!) * 12.0, 1e-9)
            }
            for ((index, event) in lowerEvents.withIndex()) {
                assertEquals(index.toDouble(), parserRational(event.onset!!) * 4.0, 1e-9)
            }
            assertTrue(
                "concurrent_three_against_four_64th_tuplets_and_two_beam_lower_16ths_" +
                    "reconciled_from_pixel_verified_up_and_down_stems" in measure.warnings,
            )
            assertTrue(
                "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem" !in
                    measure.warnings,
            )
        }
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p003#p1", width_px = 2380, height_px = 324, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "v".repeat(64),
            width = 2380, height = 324,
            title = "彝族舞曲 p003-s02 concurrent three-against-four 64th tuplets",
        ).page
        assertEquals(64, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        assertEquals(480, proof.score.ticks_per_quarter)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(64, scoreEvents.size)
        assertEquals(48, scoreEvents.count { it.duration_tick == 40L })
        assertEquals(16, scoreEvents.count { it.duration_tick == 120L })
        for (measureIndex in 0..1) {
            val measureEvents = proof.score.measures[measureIndex].voices.flatMap { it.events }
            val upperEvents = measureEvents.filter { it.duration_tick == 40L }
            val lowerEvents = measureEvents.filter { it.duration_tick == 120L }
            assertEquals(24, upperEvents.size)
            assertEquals(8, lowerEvents.size)
            assertEquals((0 until 24).map { it * 40L }, upperEvents.map { it.onset_tick })
            assertEquals((0 until 8).map { it * 120L }, lowerEvents.map { it.onset_tick })
        }
    }

    @Test
    fun realP003S03SharedHeadsAddSixteenLowerVoice16thsUnder32Upper64ths() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice116/results/p003/p003-s03.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(40, 40), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(80, events.size)
        val upper = events.filter { it.voice == "1" }
        val lower = events.filter { it.voice == "2" }
        assertEquals(64, upper.size)
        assertEquals(16, lower.size)
        assertTrue(upper.all { it.type == "64th" && it.duration == "1/16" && !it.rest })
        assertTrue(lower.all { it.type == "16th" && it.duration == "1/4" && !it.rest })
        for (measure in line.measures) {
            val upperEvents = measure.events.filter { it.voice == "1" }
            val lowerEvents = measure.events.filter { it.voice == "2" }
            assertEquals(32, upperEvents.size)
            assertEquals(8, lowerEvents.size)
            for ((index, event) in upperEvents.withIndex()) {
                assertEquals(index.toDouble(), parserRational(event.onset!!) * 16.0, 1e-9)
            }
            for ((index, event) in lowerEvents.withIndex()) {
                assertEquals(index.toDouble(), parserRational(event.onset!!) * 4.0, 1e-9)
            }
            assertTrue(
                "shared_notehead_two_bar_downward_stem_projected_as_second_voice_16th_" +
                    "under_repeated_four_bar_64th_stream" in measure.warnings,
            )
        }
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p003#p3", width_px = 2380, height_px = 324, dpi = 600,
                format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 2, elapsedMs = 123, rawAssetSha256 = "v".repeat(64),
            width = 2380, height = 324,
            title = "彝族舞曲 p003-s03 shared heads add lower 16th voice",
        ).page
        assertEquals(80, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        assertEquals(480, proof.score.ticks_per_quarter)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(80, scoreEvents.size)
        assertEquals(64, scoreEvents.count { it.duration_tick == 30L })
        assertEquals(16, scoreEvents.count { it.duration_tick == 120L })
        for (measureIndex in 0..1) {
            val measureEvents = proof.score.measures[measureIndex].voices.flatMap { it.events }
            val upperEvents = measureEvents.filter { it.duration_tick == 30L }
            val lowerEvents = measureEvents.filter { it.duration_tick == 120L }
            assertEquals(32, upperEvents.size)
            assertEquals(8, lowerEvents.size)
            assertEquals((0 until 32).map { it * 30L }, upperEvents.map { it.onset_tick })
            assertEquals((0 until 8).map { it * 120L }, lowerEvents.map { it.onset_tick })
        }
    }

    @Test
    fun realP004S01ThreeBar64thAndGrayBoundaryFourBar32ndReconcileWholeLineToTwoFour() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice41/results/p004/p004-s01.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(2, line.measures.size)
        val events = line.measures.flatMap { it.events }
        assertEquals(54, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null &&
                it.onset != null && it.voice != "unspecified"
        })
        val byId = events.associateBy { it.id }
        assertEquals("32nd", byId.getValue("n018").type)
        assertEquals("1/8", byId.getValue("n018").duration)
        assertEquals("5/4", byId.getValue("n018").onset)
        assertEquals("64th", byId.getValue("n037").type)
        assertEquals("1/16", byId.getValue("n037").duration)
        assertEquals("15/16", byId.getValue("n037").onset)
        assertEquals("1", byId.getValue("n038").onset)
        assertEquals("31/16", byId.getValue("n053").onset)
        assertTrue(
            "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_64th" in
                line.measures[0].warnings,
        )
        assertTrue(
            "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_64th" !in
                line.measures[1].warnings,
        )
        assertTrue(line.measures.all {
            "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem" in it.warnings &&
                "time_signature_derived_from_uniform_detected_durations_not_printed" in it.warnings
        })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-key-fallback-001" })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p004#p1", width_px = 4885, height_px = 586,
                dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "x".repeat(64),
            width = 4885, height = 586,
            title = "彝族舞曲 p004-s01 three-bar 64th and boundary-gray four-bar 32nd",
        ).page
        assertEquals(53, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(54, scoreEvents.size)
        assertEquals(48, scoreEvents.count { it.duration_tick == 30L })
        assertEquals(2, scoreEvents.count { it.duration_tick == 60L })
        assertEquals(3, scoreEvents.count { it.duration_tick == 120L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 480L })
    }

    @Test
    fun realP003S01SharedHeadUnflaggedDownStemAddsLowerVoiceQuarters() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice44/results/p003/p003-s01.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(listOf(13, 12, 13, 13), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(51, events.size)
        assertTrue(events.all {
            it.kind == "note" && !it.rest && it.type != null &&
                it.duration != null && it.onset != null && it.voice in setOf("1", "2")
        })
        assertEquals(47, events.count { it.voice == "1" })
        assertEquals(4, events.count { it.voice == "2" })
        val byId = events.associateBy { it.id }
        assertEquals("16th", byId.getValue("n008").type)
        assertEquals("1/4", byId.getValue("n008").duration)
        assertEquals("1", byId.getValue("n008").onset)
        assertEquals("5/4", byId.getValue("n009").onset)
        assertEquals("32nd", byId.getValue("n010").type)
        assertEquals("1/8", byId.getValue("n010").duration)
        assertEquals("3/2", byId.getValue("n010").onset)
        assertEquals("32nd", byId.getValue("n011").type)
        assertEquals("13/8", byId.getValue("n011").onset)
        assertEquals("16th", byId.getValue("n012").type)
        assertEquals("7/4", byId.getValue("n012").onset)
        assertEquals(40, events.count { it.type == "16th" })
        assertEquals(6, events.count { it.type == "32nd" })
        assertEquals(1, events.count { it.type == "eighth" })
        assertEquals(4, events.count { it.type == "quarter" })
        for ((lowerId, upperId) in listOf(
            "n048" to "n001", "n049" to "n013", "n050" to "n024", "n051" to "n036",
        )) {
            val lower = byId.getValue(lowerId)
            val upper = byId.getValue(upperId)
            assertEquals("A", lower.step)
            assertEquals(0, lower.alter)
            assertEquals(3, lower.octave)
            assertEquals("quarter", lower.type)
            assertEquals("1", lower.duration)
            assertEquals("0", lower.onset)
            assertEquals("2", lower.voice)
            assertEquals(upper.bbox, lower.bbox)
            assertEquals(upper.confidence, lower.confidence)
        }
        assertTrue(
            "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd" in
                line.measures[0].warnings,
        )
        assertTrue(line.measures.all {
            "shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter" in it.warnings
        })
        assertTrue(line.measures.all {
            "time_signature_derived_from_uniform_detected_durations_not_printed" in it.warnings
        })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-key-fallback-001" })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p003#p1", width_px = 4885, height_px = 680,
                dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "y".repeat(64),
            width = 4885, height = 680,
            title = "彝族舞曲 p003-s01 shared head unflagged lower stem",
        ).page
        assertEquals(51, proof.recognized_notes.size)
        assertEquals(4, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(51, scoreEvents.size)
        assertEquals(40, scoreEvents.count { it.duration_tick == 120L })
        assertEquals(6, scoreEvents.count { it.duration_tick == 60L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 240L })
        assertEquals(4, scoreEvents.count { it.duration_tick == 480L })
    }

    @Test
    fun realP002S03HighresChordTripletsAndSharedHeadLowerVoicesEnterWholeLineProofreading() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice50/results/r5/p002-s03.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(2, line.measures.size)
        assertEquals(listOf(50, 50), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(100, events.size)
        val upper = events.filter { it.voice == "1" }
        val lower = events.filter { it.voice == "2" }
        assertEquals(98, upper.size)
        assertEquals(2, lower.size)
        assertTrue(upper.all {
            it.kind == "note" && !it.rest && it.type == "32nd" &&
                it.duration == "1/12" && it.onset != null &&
                it.tuplet == Tuplet(3, 2)
        })
        assertTrue(lower.all {
            it.kind == "note" && !it.rest && it.type == "quarter" &&
                it.duration == "1" && it.onset == "0" &&
                it.dots == 0 && !it.grace && it.tuplet == null
        })
        val byId = events.associateBy { it.id }
        for ((lowerId, upperId) in listOf("n099" to "n003", "n100" to "n052")) {
            val low = byId.getValue(lowerId)
            val high = byId.getValue(upperId)
            assertEquals(low.bbox, high.bbox)
            assertEquals(low.confidence, high.confidence)
            assertEquals(low.step, high.step)
            assertEquals(low.alter, high.alter)
            assertEquals(low.octave, high.octave)
        }
        val missingRowIds = setOf(
            "n011", "n029", "n035", "n041", "n047", "n078", "n084", "n096",
        )
        for (id in missingRowIds) {
            val event = events.single { it.id == id }
            assertEquals("32nd", event.type)
            assertEquals("1/12", event.duration)
            assertEquals("1", event.voice)
            assertEquals(Tuplet(3, 2), event.tuplet)
            assertTrue(event.onset != null)
        }
        assertEquals("32nd", events.single { it.id == "n076" }.type)
        assertEquals("1/12", events.single { it.id == "n076" }.duration)
        line.measures.forEachIndexed { index, measure ->
            val upperEvents = measure.events.filter { it.voice == "1" }
            assertEquals(24, upperEvents.map { it.onset!! }.distinct().size)
            val first = upperEvents.filter { it.onset == "0" }
            assertEquals(3, first.size)
            assertEquals(
                if (index == 0) setOf("n001", "n002", "n003")
                else setOf("n050", "n051", "n052"),
                first.map { it.id }.toSet(),
            )
            assertEquals(
                if (index == 0) setOf("n099") else setOf("n100"),
                measure.events.filter { it.voice == "2" }.map { it.id }.toSet(),
            )
            assertTrue(
                "beamed_chord_triplets_and_missing_members_recovered_from_same_column_sibling_" +
                    "and_pixel_verified_three_bar_beams_with_printed_3" in measure.warnings,
            )
            assertTrue(
                "shared_notehead_with_pixel_verified_upward_beam_stem_and_plain_downward_stem_" +
                    "projected_as_second_voice_quarter" in measure.warnings,
            )
            assertTrue(
                "time_signature_derived_from_uniform_detected_durations_not_printed" in
                    measure.warnings,
            )
        }
        assertEquals(8, line.uncertainties.count {
            it.id.startsWith("sem-missing-") && "pixel-verified three-bar beam groups" in it.reason
        })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-key-fallback-001" })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p002#p1", width_px = 4885, height_px = 600,
                dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "z".repeat(64),
            width = 4885, height = 600,
            title = "彝族舞曲 p002-s03 eight chord triplets per measure",
        ).page
        assertEquals(100, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(100, scoreEvents.size)
        assertEquals(98, scoreEvents.count { it.duration_tick == 40L })
        assertEquals(2, scoreEvents.count { it.duration_tick == 480L })
        assertTrue(proof.score.measures.all { measure ->
            assertEquals(2, measure.voices.size)
            measure.voices.flatMap { it.events }
                .filter { it.duration_tick == 40L }
                .map { it.onset_tick }.distinct().size == 24
        })
    }

    @Test
    fun realP004S02TopClippedTripletsAndSharedHeadQuarterEnterWholeLineProofreading() {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice51/results/r5/p004-s02.json",
        )
        val line = LineResultParser.parse(file.readText()) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(2, line.measures.size)
        assertEquals(listOf(50, 49), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(99, events.size)
        val upper = events.filter { it.voice == "1" }
        val lower = events.filter { it.voice == "2" }
        assertEquals(97, upper.size)
        assertEquals(2, lower.size)
        assertTrue(upper.all {
            it.kind == "note" && !it.rest && it.type == "32nd" &&
                it.duration == "1/12" && it.onset != null &&
                it.tuplet == Tuplet(3, 2)
        })
        val byId = events.associateBy { it.id }
        for (id in listOf("n011", "n041", "n047", "n060", "n078")) {
            val recovered = byId.getValue(id)
            assertEquals("32nd", recovered.type)
            assertEquals("1/12", recovered.duration)
            assertEquals("1", recovered.voice)
            assertEquals(Tuplet(3, 2), recovered.tuplet)
            assertTrue(recovered.onset != null)
        }
        val lowQuarter = byId.getValue("n099")
        val sharedUpper = byId.getValue("n003")
        assertEquals("quarter", lowQuarter.type)
        assertEquals("1", lowQuarter.duration)
        assertEquals("2", lowQuarter.voice)
        assertEquals("0", lowQuarter.onset)
        assertEquals(0, lowQuarter.dots)
        assertEquals(false, lowQuarter.grace)
        assertNull(lowQuarter.tuplet)
        assertEquals(sharedUpper.bbox, lowQuarter.bbox)
        assertEquals(sharedUpper.confidence, lowQuarter.confidence)
        assertEquals(sharedUpper.step, lowQuarter.step)
        assertEquals(sharedUpper.alter, lowQuarter.alter)
        assertEquals(sharedUpper.octave, lowQuarter.octave)
        val bass = byId.getValue("n052")
        assertEquals(listOf("half", "2", "2", "0"), listOf(bass.type, bass.duration, bass.voice, bass.onset))
        assertNull(bass.tuplet)
        assertTrue(
            "beamed_chord_triplets_and_missing_members_recovered_from_same_column_sibling_" +
                "and_pixel_verified_three_bar_beams_with_printed_3" in line.measures[0].warnings,
        )
        assertTrue(
            "beamed_chord_triplet_labels_recovered_from_top_clipped_ink_backed_printed_3" in
                line.measures[0].warnings,
        )
        assertTrue(
            "beamed_chord_triplet_measure_all_seven_visible_printed_3_labels_top_clipped_" +
                "one_identical_unlabelled_three_bar_group_matched_to_independent_half_bass_clock" in
                line.measures[1].warnings,
        )
        assertTrue(
            "shared_notehead_with_pixel_verified_upward_beam_stem_and_plain_downward_stem_" +
                "projected_as_second_voice_quarter" in line.measures[0].warnings,
        )
        assertTrue(line.measures.all {
            "time_signature_derived_from_uniform_detected_durations_not_printed" in it.warnings
        })
        assertEquals(3, line.uncertainties.count {
            it.id.startsWith("sem-missing-") &&
                "one printed 3 each establish" in it.reason
        })
        assertEquals(2, line.uncertainties.count {
            it.id.startsWith("sem-missing-") &&
                "seven top-clipped ink-backed printed 3 labels" in it.reason
        })
        assertEquals(1, line.uncertainties.count { it.id == "sem-time-derived-001" })
        assertEquals(0, line.uncertainties.count { it.id == "sem-time-fallback-001" })
        assertEquals(1, line.uncertainties.count { it.id == "sem-key-fallback-001" })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p004#p1", width_px = 4885, height_px = 585,
                dpi = 600, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "x".repeat(64),
            width = 4885, height = 585,
            title = "彝族舞曲 p004-s02 top clipped chord triplets and shared head quarter",
        ).page
        assertEquals(99, proof.recognized_notes.size)
        assertEquals(2, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(99, scoreEvents.size)
        assertEquals(97, scoreEvents.count { it.duration_tick == 40L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 480L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 960L })
        assertEquals(2, proof.score.measures[0].voices.size)
        assertEquals(2, proof.score.measures[1].voices.size)
    }

    @Test
    fun realP000S03Compact2380TripletsAndDownStemBeamsEnterWholeLineProofreading() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice56/results/p000-s03.json",
            ).readText(),
        ) as LineResult
        assertEquals(3, line.measures.size)
        assertEquals(listOf(12, 19, 17), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(48, events.size)
        assertTrue(events.all {
            it.kind == "note" && !it.rest && it.type != null &&
                it.duration != null && it.onset != null && it.voice != "unassigned"
        })
        val measured = events.filter { it.tuplet != null }
        assertEquals(27, measured.size)
        assertTrue(measured.all {
            it.type == "16th" && it.duration == "1/6" &&
                it.voice == "1" && it.tuplet == Tuplet(3, 2)
        })
        assertEquals(20, events.count {
            it.type == "32nd" && it.duration == "1/8" && it.tuplet == null
        })
        val half = events.single { it.type == "half" }
        assertEquals("A", half.step.toString())
        assertEquals("3", half.octave.toString())
        assertEquals("2", half.voice)
        assertEquals("2", half.duration)
        assertEquals("0", half.onset)
        assertTrue(
            "triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter" in
                line.measures[0].warnings,
        )
        assertTrue(
            "triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter" in
                line.measures[1].warnings,
        )
        assertTrue(
            "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_16th" in
                line.measures[2].warnings,
        )
        assertTrue(line.measures.all {
            "three_overlapping_raw_measure_frames_reclipped_to_four_printed_barlines" in
                it.warnings
        })
        assertEquals(0, events.count { it.id in setOf(
            "n005", "n008", "n014", "n017", "n020", "n023",
        ) && it.duration == null })
        assertEquals(6, line.uncertainties.count {
            it.id.startsWith("sem-missing-") &&
                "triplet duration and voice derived" in it.reason
        })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p000#p1", width_px = 2380, height_px = 311,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "c".repeat(64),
            width = 2380, height = 311,
            title = "彝族舞曲 p000-s03 compact 2380 triplets and down-stem beams",
        ).page
        assertEquals(48, proof.recognized_notes.size)
        assertEquals(3, proof.score.measures.size)
        assertEquals(listOf(960L, 1440L, 960L), proof.score.measures.map { it.duration_ticks })
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(48, scoreEvents.size)
        assertEquals(27, scoreEvents.count { it.duration_tick == 80L })
        assertEquals(20, scoreEvents.count { it.duration_tick == 60L })
        assertEquals(1, scoreEvents.count { it.duration_tick == 960L })
    }

    @Test
    fun realP001S01Compact2380MissingUnisonMemberRecoversTripletsIntoProofreading() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice57/results-p001s01-recovered/p001-s01.json",
            ).readText(),
        ) as LineResult
        assertEquals(4, line.measures.size)
        assertEquals(listOf(3, 17, 20, 24), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(64, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned"
        })
        val missing = events.single { it.id == "n060" }
        assertEquals("A", missing.step.toString())
        assertEquals("3", missing.octave.toString())
        assertEquals("16th", missing.type)
        assertEquals("1/6", missing.duration)
        assertEquals("5/3", missing.onset)
        assertEquals("1", missing.voice)
        assertEquals(Tuplet(3, 2), missing.tuplet)
        val measured = events.filter { it.tuplet != null }
        assertEquals(24, measured.size)
        assertTrue(measured.all {
            it.type == "16th" && it.duration == "1/6" &&
                it.voice == "1" && it.tuplet == Tuplet(3, 2)
        })
        assertTrue(
            "beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams" in
                line.measures[3].warnings,
        )
        val missingUncertainty = line.uncertainties.single {
            it.id.startsWith("sem-missing-") && it.reason.contains("shares its detector chord group with a raw-backed sibling")
        }
        assertEquals("n060", missingUncertainty.eventId)

        // The next App-adapter blocker (rest r001 shares onset with the
        // half-note bass in voice 2) is intentionally not papered over here;
        // this regression covers the semantic producer recovery only.
        assertTrue(events.any { it.id == "r001" && it.onset == "0" })
    }

    @Test
    fun realP001S01OpeningRestsUseUpperVoiceAndEnterProofreadingScore() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice58/results-p001-s01-host/p001-s01.json",
            ).readText(),
        ) as LineResult
        assertEquals(4, line.measures.size)
        assertEquals(listOf(4, 17, 20, 24), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(65, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned"
        })
        val opening = line.measures[0].events.associateBy { it.id }
        assertEquals(listOf("r001", "n001", "r002", "r003"), line.measures[0].events.map { it.id })
        assertEquals(Triple("1", "32nd", "0"), opening.getValue("r001").let {
            Triple(it.voice, it.type, it.onset)
        })
        assertEquals("1/8", opening.getValue("r001").duration)
        assertEquals(Triple("2", "half", "0"), opening.getValue("n001").let {
            Triple(it.voice, it.type, it.onset)
        })
        assertEquals(Triple("1", "eighth", "1/8"), opening.getValue("r002").let {
            Triple(it.voice, it.type, it.onset)
        })
        assertEquals("1/2", opening.getValue("r002").duration)
        assertEquals(Triple("1", "16th", "5/8"), opening.getValue("r003").let {
            Triple(it.voice, it.type, it.onset)
        })
        assertEquals("3/8", opening.getValue("r003").duration)
        assertEquals(1, opening.getValue("r003").dots)
        assertTrue(line.uncertainties.none { it.id.startsWith("sem-rest-outside-") })
        assertTrue(line.uncertainties.any { it.id == "sem-rest-low-confidence-002" })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p001#p2", width_px = 2380, height_px = 242,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "c".repeat(64),
            width = 2380, height = 242,
            title = "彝族舞曲 p001-s01 opening rests in upper voice",
        ).page
        assertEquals(4, proof.score.measures.size)
        assertEquals(65, proof.score.measures.flatMap { it.voices }.flatMap { it.events }.size)
    }

    @Test
    fun realP002S03OvershotSingleFrameRecoversTwoTripletMeasuresIntoProofreading() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice59/results-p002/p002-s03.json",
            ).readText(),
        ) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(50, 50), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(100, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned"
        })
        val voiceOne = events.filter { it.voice == "1" }
        val voiceTwo = events.filter { it.voice == "2" }
        assertEquals(98, voiceOne.size)
        assertTrue(voiceOne.all {
            it.type == "32nd" && it.duration == "1/12" &&
                it.tuplet == Tuplet(3, 2) && it.dots == 0 && !it.grace
        })
        assertEquals(2, voiceTwo.size)
        assertTrue(voiceTwo.all {
            it.type == "quarter" && it.duration == "1" &&
                it.onset == "0" && it.tuplet == null
        })
        assertEquals(listOf("n099", "n100"), voiceTwo.map { it.id })
        val n095 = events.single { it.id == "n095" }
        assertEquals(Triple("32nd", "1/12", "11/6"), n095.let {
            Triple(it.type, it.duration, it.onset)
        })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p002#p3", width_px = 2380, height_px = 319,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "c".repeat(64),
            width = 2380, height = 319,
            title = "彝族舞曲 p002-s03 two measures of triplet chord columns",
        ).page
        assertEquals(2, proof.score.measures.size)
        assertEquals(100, proof.score.measures.flatMap { it.voices }.flatMap { it.events }.size)
    }

    @Test
    fun realP003S03TerminalHighres64thRecoversIntoProofreading() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice60/results-p003-final/p003-s03.json",
            ).readText(),
        ) as LineResult
        assertEquals(2, line.measures.size)
        assertEquals(listOf(32, 32), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(64, events.size)
        assertTrue(events.all {
            it.type == "64th" && it.duration == "1/16" &&
                it.voice == "1" && it.onset != null &&
                it.dots == 0 && !it.grace && it.tuplet == null
        })
        val n063 = events.single { it.id == "n063" }
        assertEquals(Triple("E5", "64th", "15/8"), n063.let {
            Triple("${it.step}${it.octave}", it.type, it.onset)
        })
        assertEquals("1/16", n063.duration)
        assertEquals(0.876, n063.confidence)
        val n064 = events.single { it.id == "n064" }
        assertEquals("31/16", n064.onset)
        assertEquals("1/16", n064.duration)
        assertTrue(line.measures[1].warnings.any {
            it == "highres_only_missing_note_recovered_from_four_pixel_beam_bars_and_raw_backed_same_height_64th_voice"
        })
        val recorded = line.uncertainties.filter { it.eventId == "n063" }
        assertEquals(1, recorded.size)
        assertTrue(recorded.single().reason.orEmpty().contains("four pixel-verified beam bars"))
        assertTrue(recorded.single().reason.orEmpty().contains("opposite-side adjacent raw-backed"))

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p003#p4", width_px = 2380, height_px = 291,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "c".repeat(64),
            width = 2380, height = 291,
            title = "彝族舞曲 p003-s03 terminal highres 64th",
        ).page
        assertEquals(2, proof.score.measures.size)
        assertEquals(64, proof.score.measures.flatMap { it.voices }.flatMap { it.events }.size)
        assertEquals(64, proof.recognized_notes.size)
    }

    @Test
    fun realP005S03SharedDownStemChordAndBeamsEnterWholeLineProofreading() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice63/results-p005-new/p005-s03.json",
            ).readText(),
        ) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(5, line.measures.size)
        assertEquals(listOf(8, 7, 8, 6, 8), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(37, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned"
        })
        val opening = line.measures[0].events
        assertTrue(opening.all {
            it.kind == "note" && !it.rest && it.voice == "1" &&
                it.dots == 0 && !it.grace && it.tuplet == null
        })
        val byId = opening.associateBy { it.id }
        for (id in listOf("n001", "n002", "n003", "n004")) {
            val chord = byId.getValue(id)
            assertEquals(Triple("eighth", "1/2", "0"), chord.let {
                Triple(it.type, it.duration, it.onset)
            })
        }
        assertEquals("E5", byId.getValue("n001").let { "${it.step}${it.octave}" })
        assertEquals("D5", byId.getValue("n002").let { "${it.step}${it.octave}" })
        assertEquals("A4", byId.getValue("n003").let { "${it.step}${it.octave}" })
        assertEquals("D4", byId.getValue("n004").let { "${it.step}${it.octave}" })
        assertEquals(0.0, byId.getValue("n004").confidence)
        assertEquals(
            listOf(
                Triple("n005", "16th", "1/2"),
                Triple("n006", "16th", "3/4"),
                Triple("n007", "eighth", "1"),
                Triple("n008", "eighth", "3/2"),
            ),
            opening.drop(4).map { Triple(it.id, it.type, it.onset) },
        )
        assertTrue(
            "shared_downward_stem_chord_members_and_pixel_verified_beam_layers_" +
                "reconciled_chord_and_other_down_stem_rhythm_and_voice" in
                line.measures[0].warnings,
        )
        val recorded = line.uncertainties.filter { it.eventId == "n004" }
        assertEquals(2, recorded.size)
        assertTrue(recorded.any {
            it.id == "sem-missing-001" &&
                it.reason.orEmpty().contains("shares its continuous downward stem with raw-backed chord members") &&
                it.reason.orEmpty().contains("eighth type, voice 1 and 1/2 duration")
        })
        assertTrue(recorded.any { it.id == "u004" && it.kind == "ambiguous" })
        val second = line.measures[1].events
        val lowerShared = second.single { it.id == "n037" }
        assertEquals(
            listOf("quarter", "1", "2", "0"),
            listOf(lowerShared.type, lowerShared.duration, lowerShared.voice, lowerShared.onset),
        )
        val upperShared = second.single { it.id == "n009" }
        assertEquals("eighth", upperShared.type)
        assertEquals("1", upperShared.voice)
        assertEquals("0", upperShared.onset)
        assertEquals(upperShared.bbox, lowerShared.bbox)
        assertEquals(upperShared.confidence, lowerShared.confidence)
        assertEquals(upperShared.step, lowerShared.step)
        assertEquals(upperShared.octave, lowerShared.octave)
        assertTrue(
            "shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter" in
                line.measures[1].warnings,
        )

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p005#p3", width_px = 2380, height_px = 294,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "x".repeat(64),
            width = 2380, height = 294,
            title = "彝族舞曲 p005-s03 shared down-stem chord and beamed voices",
        ).page
        assertEquals(5, proof.score.measures.size)
        assertEquals(37, proof.recognized_notes.size)
        assertEquals(37, proof.score.measures.flatMap { it.voices }.flatMap { it.events }.size)
    }

    @Test
    fun realP010S03LowHalfRestsReplaceMorphGhostsAndEnterProofreading() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice64/results-p010-new/p010-s03.json",
            ).readText(),
        ) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(6, line.measures.size)
        assertEquals(listOf(3, 4, 2, 7, 4, 7), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(27, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned" && !it.grace
        })
        val notes = events.filter { it.kind == "note" && !it.rest }
        val rests = events.filter { it.kind == "rest" && it.rest }
        assertEquals(24, notes.size)
        assertEquals(3, rests.size)
        assertEquals(listOf("r001", "r002", "r003"), rests.map { it.id })
        assertTrue(rests.all {
            it.voice == "2" && it.type == "half" &&
                it.duration == "2" && it.onset == "0" &&
                it.step == null && it.alter == null && it.octave == null
        })
        assertTrue(events.none { it.id in setOf("n011", "n018", "n022") })
        val dropped = line.uncertainties.filter { it.id.startsWith("sem-dropped-morph-rest-") }
        assertEquals(3, dropped.size)
        assertEquals(listOf("n011", "n018", "n022"), dropped.mapNotNull { it.eventId })
        assertEquals(listOf(4, 5, 6), dropped.mapNotNull { it.measure })
        assertTrue(dropped.all { it.reason.orEmpty().contains("high-confidence raw rest glyph") })
        assertTrue(line.uncertainties.none { it.id.startsWith("sem-rest-") })
        assertTrue(line.uncertainties.none { it.id.startsWith("sem-missing-") })
        assertEquals(
            listOf(
                Triple("n010", "1/2", "0"),
                Triple("n012", "1/2", "1/2"),
                Triple("n013", "1/4", "1"),
                Triple("n014", "1/4", "5/4"),
                Triple("n015", "1/4", "3/2"),
                Triple("n016", "1/4", "7/4"),
            ),
            line.measures[3].events.filter { it.voice == "1" }.map {
                Triple(it.id, it.duration, it.onset)
            },
        )
        assertEquals(
            listOf(
                "n017" to "0", "n019" to "3/4", "n020" to "1",
            ),
            line.measures[4].events.filter { it.voice == "1" }.map { it.id to it.onset },
        )
        assertEquals(
            listOf(
                "n021" to "0", "n023" to "1/2", "n024" to "1",
                "n025" to "5/4", "n026" to "3/2", "n027" to "7/4",
            ),
            line.measures[5].events.filter { it.voice == "1" }.map { it.id to it.onset },
        )

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p010#p11", width_px = 2380, height_px = 226,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "y".repeat(64),
            width = 2380, height = 226,
            title = "彝族舞曲 p010-s03 low half rests and upper-voice rhythm",
        ).page
        assertEquals(6, proof.score.measures.size)
        assertEquals(27, proof.score.measures.flatMap { it.voices }.flatMap { it.events }.size)
        assertEquals(24, proof.recognized_notes.size)
    }

    @Test
    fun realP011S04PrintedNineTupletsEnterProofreadingAtExact1440Tpq() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice65/results-p011-s04-host-r162/p011-s04.json",
            ).readText(),
        ) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(listOf(3, 18, 18, 18), line.measures.map { it.events.size })
        val lineEvents = line.measures.flatMap { it.events }
        assertEquals(57, lineEvents.size)
        assertTrue(lineEvents.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned" && !it.grace
        })
        val members = lineEvents.filter { it.tuplet == Tuplet(9, 8) }
        assertEquals(54, members.size)
        assertTrue(members.all {
            it.type == "32nd" && it.duration == "1/9" && it.voice == "1"
        })
        assertEquals("32nd", lineEvents.single { it.id == "n053" }.type)
        assertEquals("1/9", lineEvents.single { it.id == "n053" }.duration)
        assertEquals("13/9", lineEvents.single { it.id == "n053" }.onset)
        assertTrue(lineEvents.single { it.id == "n053" }.tuplet == Tuplet(9, 8))

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p011#p12", width_px = 2380, height_px = 254,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "z".repeat(64),
            width = 2380, height = 254,
            title = "彝族舞曲 p011-s04 printed nine tuplets",
        ).page
        assertEquals(1440, proof.score.ticks_per_quarter)
        assertEquals(4, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 2880L })
        assertEquals(57, proof.recognized_notes.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(57, scoreEvents.size)
        assertEquals(3, scoreEvents.count { it.duration_tick == 2880L && it.onset_tick == 0L })
        assertEquals(54, scoreEvents.count { it.duration_tick == 160L })
        for (measureIndex in 1..3) {
            val measured = proof.score.measures[measureIndex].voices.flatMap { it.events }
                .sortedBy { it.onset_tick }
            assertEquals(18, measured.size)
            assertEquals((0 until 18).map { it * 160L }, measured.map { it.onset_tick })
        }
    }

    @Test
    fun realP013S01LowHalfRestAndDyadTripletsEnterProofreadingScore() {
        val line = LineResultParser.parse(
            File(
                repoRoot(),
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                    "artifacts/after-slice67/results-p013-new/p013-s01.json",
            ).readText(),
        ) as LineResult
        assertEquals(2, line.time.beats)
        assertEquals(4, line.time.beatType)
        assertEquals(listOf(49, 49), line.measures.map { it.events.size })
        val events = line.measures.flatMap { it.events }
        assertEquals(98, events.size)
        assertTrue(events.all {
            it.type != null && it.duration != null && it.onset != null &&
                it.voice != "unassigned" && !it.grace
        })
        val chordNotes = events.filter { it.kind == "note" && it.voice == "1" }
        assertEquals(96, chordNotes.size)
        assertTrue(chordNotes.all {
            it.type == "32nd" && it.duration == "1/12" &&
                it.tuplet == Tuplet(3, 2) && !it.rest
        })
        // Every chord column has two notes sharing one onset: 24 columns per
        // measure at i/12, not 48 sequential attacks.
        for (measure in line.measures) {
            val upper = measure.events.filter { it.voice == "1" }
            assertEquals(48, upper.size)
            for (column in 0 until 24) {
                val divisor = java.math.BigInteger.valueOf(column.toLong())
                    .gcd(java.math.BigInteger.valueOf(12)).toInt()
                val onset = if (12 / divisor == 1) "${column / divisor}" else "${column / divisor}/${12 / divisor}"
                assertEquals(2, upper.count { it.onset == onset })
            }
        }
        assertEquals("half", events.single { it.id == "r001" }.type)
        assertEquals("2", events.single { it.id == "r001" }.duration)
        assertEquals("2", events.single { it.id == "r001" }.voice)
        assertEquals("0", events.single { it.id == "r001" }.onset)
        assertTrue(events.single { it.id == "r001" }.rest)
        assertTrue(events.single { it.id == "n003" }.let {
            it.kind == "note" && it.type == "half" && it.duration == "2" &&
                it.voice == "2" && it.onset == "0"
        })

        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(line)),
            RasterPage(
                page_id = "p013#p14", width_px = 2380, height_px = 314,
                dpi = 288, format = ImageFormat.PNG, bytes = byteArrayOf(1, 2, 3),
            ),
            pageIndex = 0, elapsedMs = 123, rawAssetSha256 = "q".repeat(64),
            width = 2380, height = 314,
            title = "彝族舞曲 p013-s01 dyad triplets and low half rest",
        ).page
        assertEquals(480, proof.score.ticks_per_quarter)
        assertEquals(2, proof.score.measures.size)
        assertTrue(proof.score.measures.all { it.duration_ticks == 960L })
        assertEquals(97, proof.recognized_notes.size)
        val scoreEvents = proof.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(98, scoreEvents.size)
        assertEquals(2, scoreEvents.count { it.duration_tick == 960L && it.onset_tick == 0L })
        assertEquals(96, scoreEvents.count { it.duration_tick == 40L })
        for (measureIndex in 0..1) {
            val upper = proof.score.measures[measureIndex].voices.flatMap { it.events }
                .filter { it.duration_tick == 40L }
            assertEquals(48, upper.size)
            assertEquals(24, upper.map { it.onset_tick }.distinct().size)
        }
    }

    private fun parserRational(value: String): Double {
        val parts = value.split("/")
        return if (parts.size == 1) parts[0].toDouble()
        else parts[0].toDouble() / parts[1].toDouble()
    }

    private fun realR160Lines(): List<LineResult> {
        val dir = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice-r160",
        )
        return listOf(
            "p000-s01.json", "p000-s02.json", "p000-s03.json", "p000-s04.json",
            "p001-s01.json", "p001-s02.json", "p001-s03.json", "p001-s04.json",
        ).map { name ->
            LineResultParser.parse(File(dir, name).readText()) as LineResult
        }
    }

    private fun realSorRestLine(): LineResult {
        val file = File(
            repoRoot(),
            "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/" +
                "artifacts/after-slice2/sor-p004/p004-s01.json",
        )
        return LineResultParser.parse(file.readText()) as LineResult
    }
}
