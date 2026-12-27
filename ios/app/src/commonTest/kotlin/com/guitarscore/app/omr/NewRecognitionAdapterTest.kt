package com.guitarscore.app.omr

import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.RasterPage
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.GlissandoObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionHairpin
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionTempo
import com.guitarscore.core.recognition.contracts.RecognitionTechniqueText
import com.guitarscore.core.recognition.contracts.RecognitionText
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Viewport
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertEquals(480, page.score.ticks_per_quarter)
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
    fun printedNineTupletsSelectExactTpqAbove480WithoutRounding() {
        val base = line("p011-s04", listOf("G" to 5))
        val events = (0 until 9).map { index ->
            event(
                "n${index + 1}", "G", 5, type = "32nd", duration = "1/9",
                onset = "$index/9", voice = "1",
            ).copy(tuplet = Tuplet(9, 8))
        }
        val measure = RecognitionMeasure(
            number = 2, barlineEnd = "single", attributes = null, events = events,
            texts = emptyList(), unknownSymbols = emptyList(), warnings = emptyList(),
        )
        val realNine = base.copy(
            time = TimeSignature(2, 4), measures = listOf(measure),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(realNine)), raster, 0, 0,
            "9".repeat(64), 1000, 2000, title = "9:8 exact ticks",
        )
        assertEquals(1440, proof.page.score.ticks_per_quarter)
        // One printed nine group fills one quarter = 1440 ticks at 1440 TPQ.
        assertEquals(1440L, proof.page.score.measures.single().duration_ticks)
        val scoreEvents = proof.page.score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(9, scoreEvents.size)
        assertEquals(9, proof.page.recognized_notes.size)
        for ((index, scoreEvent) in scoreEvents.withIndex()) {
            assertEquals(160L, scoreEvent.duration_tick)
            assertEquals(index * 160L, scoreEvent.onset_tick)
        }
        val saved = MusicXmlWriter.write(proof.page.score)
        assertTrue(saved.contains("<divisions>1440</divisions>"))
        assertEquals(9, Regex("<actual-notes>9</actual-notes>").findAll(saved).count())
        assertEquals(9, Regex("<normal-notes>8</normal-notes>").findAll(saved).count())
        assertEquals(9, Regex("<type>32nd</type>").findAll(saved).count())
        assertEquals(1, Regex("<tuplet type=\"start\" number=\"1\"/>").findAll(saved).count())
        assertEquals(1, Regex("<tuplet type=\"stop\" number=\"1\"/>").findAll(saved).count())
    }

    @Test
    fun savedMusicXmlKeepsBracketedTupletNotation() {
        val base = line("p011-s04", listOf("G" to 5))
        val events = (0 until 3).map { index ->
            event(
                "n${index + 1}", "G", 5, type = "eighth", duration = "1/3",
                onset = "$index/3", voice = "1",
            ).copy(tuplet = Tuplet(3, 2, bracket = true))
        }
        val measure = RecognitionMeasure(
            number = 2, barlineEnd = "single", attributes = null, events = events,
            texts = emptyList(), unknownSymbols = emptyList(), warnings = emptyList(),
        )
        val realTriplet = base.copy(
            time = TimeSignature(2, 4), measures = listOf(measure),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(realTriplet)), raster, 0, 0,
            "8".repeat(64), 1000, 2000, title = "tuplet bracket",
        )
        val saved = MusicXmlWriter.write(proof.page.score)
        assertTrue(saved.contains("<tuplet type=\"start\" number=\"1\" bracket=\"yes\"/>"))
        assertTrue(saved.contains("<tuplet type=\"stop\" number=\"1\"/>"))
        assertEquals(1, Regex("<tuplet type=\"start\"").findAll(saved).count())
    }

    @Test
    fun savedMusicXmlKeepsUnbracketedTupletGroupAndSeparateGraceMembers() {
        val base = line("p011-s05", listOf("G" to 5))
        fun tripletEvents(prefix: String) = (0 until 3).map { index ->
            event(
                "${prefix}${index + 1}", "G", 5, type = "eighth", duration = "1/3",
                onset = "$index/3", voice = "1",
            ).copy(tuplet = Tuplet(3, 2, bracket = false))
        }
        val grouped = base.copy(
            time = TimeSignature(2, 4),
            measures = listOf(
                RecognitionMeasure(
                    number = 2, barlineEnd = "single", attributes = null,
                    events = tripletEvents("g"), texts = emptyList(),
                    unknownSymbols = emptyList(), warnings = emptyList(),
                ),
            ),
        )
        val groupedSaved = MusicXmlWriter.write(
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(grouped)), raster, 0, 0,
                "8".repeat(64), 1000, 2000, title = "bare triplet group",
            ).page.score,
        )
        assertEquals(1, Regex("<tuplet type=\"start\"[^>]*bracket=\"no\"").findAll(groupedSaved).count())
        assertEquals(1, Regex("<tuplet type=\"stop\"").findAll(groupedSaved).count())

        val separate = base.copy(
            time = TimeSignature(2, 4),
            measures = listOf(
                RecognitionMeasure(
                    number = 1, barlineEnd = "single", attributes = null,
                    events = tripletEvents("s").flatMapIndexed { index, main ->
                        listOf(
                            event(
                                "grace$index", "G", 5, type = "eighth", duration = "0",
                                onset = "$index/3",
                            ).copy(grace = true),
                            main,
                        )
                    },
                    texts = emptyList(), unknownSymbols = emptyList(), warnings = emptyList(),
                ),
            ),
        )
        val separateSaved = MusicXmlWriter.write(
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(separate)), raster, 0, 0,
                "9".repeat(64), 1000, 2000, title = "bare grace members",
            ).page.score,
        )
        assertEquals(3, Regex("<tuplet type=\"start\"[^>]*bracket=\"no\"").findAll(separateSaved).count())
        assertEquals(3, Regex("<tuplet type=\"stop\"").findAll(separateSaved).count())
    }

    @Test
    fun savedMusicXmlWritesGraceSlashYesNoAndKeepsLegacyGraceWithoutAttribute() {
        val base = line("p012-s01", listOf("G" to 5))
        val main = base.measures.single().events.first().copy(
            grace = false, graceSlash = null, type = "quarter", duration = "1", onset = "0",
        )
        val graces = listOf<Boolean?>(true, false, null).mapIndexed { index, slash ->
            event(
                "grace$index", "G", 5, type = "eighth", duration = "0", onset = "0",
            ).copy(grace = true, graceSlash = slash)
        }
        val withGraces = base.copy(
            measures = listOf(
                RecognitionMeasure(
                    number = 1, barlineEnd = "single", attributes = null,
                    events = graces + main, texts = emptyList(),
                    unknownSymbols = emptyList(), warnings = emptyList(),
                ),
            ),
        )
        val saved = MusicXmlWriter.write(
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(withGraces)), raster, 0, 0,
                "7".repeat(64), 1000, 2000, title = "grace slash",
            ).page.score,
        )
        // The adapter builds MusicXML (three tag forms), then parses it into
        // the Score; MusicXML's missing slash attribute means "no", so the bare
        // legacy grace reads back as false and is re-exported as slash="no".
        assertEquals("<grace slash=\"yes\"/>", musicXmlGraceTag(true))
        assertEquals("<grace slash=\"no\"/>", musicXmlGraceTag(false))
        assertEquals("<grace/>", musicXmlGraceTag(null))
        assertEquals(1, Regex("<grace slash=\"yes\"/>").findAll(saved).count())
        assertEquals(2, Regex("<grace slash=\"no\"/>").findAll(saved).count())
        assertEquals(0, Regex("<grace/>").findAll(saved).count())

        val readBack = MusicXmlScoreParser()
            .parse(saved.encodeToByteArray(), ScoreFormat.MUSICXML).measures
            .flatMap { measure -> measure.voices }
            .flatMap { voice -> voice.events }
            .filter { event -> event.is_grace }
            .map { event -> event.grace_slash }
        // MusicXML spec: a bare <grace/> reads back as slash=no; explicit yes/no keep their values.
        assertEquals(listOf(true, false, false), readBack)
    }

    @Test
    fun savedMusicXmlWritesDynamicOncePerColumnAndParsedScoreDrivesDynamicGlyph() {
        val base = line("p000-s01", listOf("G" to 5))
        val header = base.measures.single().events.first()
        val chordMain = header.copy(
            id = "n1", step = "G", octave = 5, onset = "0", duration = "1",
            type = "quarter", rest = false, dynamic = "mf",
        )
        val chordMember = header.copy(
            id = "n2", step = "E", octave = 4, onset = "0", duration = "1",
            type = "quarter", rest = false, dynamic = null,
        )
        val notes = listOf(
            chordMain, chordMember,
            header.copy(id = "n3", step = "B", octave = 4, onset = "1", duration = "1", type = "quarter", rest = false),
            rest("r4", "2"),
            rest("r5", "3"),
        )
        val withChord = base.copy(
            measures = listOf(
                RecognitionMeasure(
                    number = 1, barlineEnd = "single", attributes = null,
                    events = notes, texts = emptyList(),
                    unknownSymbols = emptyList(), warnings = emptyList(),
                ),
            ),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(withChord)), raster, 0, 0,
            "8".repeat(64), 1000, 2000, title = "dynamic",
        )
        val savedScore = proof.page.score
        val saved = MusicXmlWriter.write(savedScore)
        assertTrue(Regex("<direction placement=\"below\">\\s*<direction-type>\\s*<dynamics>\\s*<mf\\s*/>\\s*</dynamics>").findAll(saved).count() == 1, saved)
        assertEquals(1, Regex("<dynamics>").findAll(saved).count())
        assertTrue(saved.indexOf("<direction placement=\"below\">") < saved.indexOf("<note>"))

        val parsed = MusicXmlScoreParser().parse(saved.encodeToByteArray(), ScoreFormat.MUSICXML)
        val parsedEvents = parsed.measures.flatMap { measure -> measure.voices }.flatMap { voice -> voice.events }
        assertEquals(listOf("mf"), parsedEvents.mapNotNull { it.dynamics }.distinct())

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
        val dynamicGlyphs = layout.system(0).glyphs.filter { it.kind == "dynamic" }
        assertEquals(listOf("mf"), dynamicGlyphs.map { it.text })
    }

    @Test
    fun savedMusicXmlKeepsPrintedRightFingerOnItsChordMemberAndLayoutShowsIt() {
        val base = line("p000-s01", listOf("G" to 5))
        val header = base.measures.single().events.first()
        val chordMain = header.copy(
            id = "n1", step = "G", octave = 5, onset = "0", duration = "1",
            type = "quarter", rest = false, fingerRight = null,
        )
        // The printed i belongs to this offset chord member, not to the column's first note.
        val chordMember = header.copy(
            id = "n2", step = "E", octave = 4, onset = "0", duration = "1",
            type = "quarter", rest = false, fingerRight = "i",
        )
        val notes = listOf(
            chordMain, chordMember,
            header.copy(id = "n3", step = "B", octave = 4, onset = "1", duration = "1", type = "quarter", rest = false),
            rest("r4", "2"),
            rest("r5", "3"),
        )
        val withFinger = base.copy(
            measures = listOf(
                RecognitionMeasure(
                    number = 1, barlineEnd = "single", attributes = null,
                    events = notes, texts = emptyList(),
                    unknownSymbols = emptyList(), warnings = emptyList(),
                ),
            ),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            NewRecognitionPageDraft(listOf(withFinger)), raster, 0, 0,
            "9".repeat(64), 1000, 2000, title = "right finger",
        )
        val saved = MusicXmlWriter.write(proof.page.score)
        assertEquals(1, Regex("<pluck>i</pluck>").findAll(saved).count(), saved)
        assertEquals(1, Regex("<pluck>").findAll(saved).count(), saved)

        val parsed = MusicXmlScoreParser().parse(saved.encodeToByteArray(), ScoreFormat.MUSICXML)
        val parsedEvents = parsed.measures.flatMap { measure -> measure.voices }.flatMap { voice -> voice.events }
        val withFingerOnly = parsedEvents.filter { it.right_finger != null }
        assertEquals(1, withFingerOnly.size)
        assertEquals("i", withFingerOnly.single().right_finger)
        assertEquals(PitchStep.E, withFingerOnly.single().step)
        assertEquals(4, withFingerOnly.single().octave)
        assertTrue(withFingerOnly.single().string_id == null && withFingerOnly.single().fret == null)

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
        val fingerGlyphs = layout.system(0).glyphs.filter { it.kind == "right_finger" }
        assertEquals(listOf("i"), fingerGlyphs.map { it.text })
    }

    @Test
    fun rationalDurationBeyondExactContractResolutionIsRejectedNotRounded() {
        val base = line("p011-s04", listOf("G" to 5))
        val bad = base.copy(
            time = TimeSignature(2, 4),
            measures = base.measures.take(1).map { measure ->
                measure.copy(events = measure.events.take(1).map {
                    it.copy(type = "quarter", duration = "1/11", onset = "0")
                })
            },
        )
        val failure = assertFailsWith<IllegalArgumentException> {
            NewRecognitionAdapter.toProofreadingPage(
                NewRecognitionPageDraft(listOf(bad)), raster, 0, 0,
                "a".repeat(64), 1000, 2000,
            )
        }
        assertTrue(failure.message.orEmpty().contains("3840 TPQ"))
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


    @Test
    fun glissandoObservationIsSavedAsGlissandoAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("C" to 4, "D" to 4, "E" to 4, "F" to 4))
        val withGlissando = base.copy(
            observations = listOf(
                GlissandoObservation(
                    id = "obs-glissando-001", bbox = BBox(0.2, 0.2, 0.3, 0.3),
                    confidence = 0.8, eventIds = listOf("n1", "n2"),
                    direction = "ascending", attachment = "complete", slope = -0.3,
                ),
            ),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withGlissando)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val score = proof.page.score
        val span = score.glissandos.single()
        val noteIds = score.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }.map { it.note_id }
        assertEquals(noteIds[0], span.from_note_id)
        assertEquals(noteIds[1], span.to_note_id)
        assertTrue(score.slurs.isEmpty(), "纯印刷滑音线不能变成连音线")
        val written = MusicXmlWriter.write(score)
        assertTrue(written.contains("<glissando number=\"1\" type=\"start\"/>"))
        assertTrue(written.contains("<glissando number=\"1\" type=\"stop\"/>"))
        assertTrue(score.measures.flatMap { it.voices }.flatMap { it.events }
            .none { it.techniques?.barre != null })
    }

    @Test
    fun openGlissandoFragmentsPairAcrossSystemsButUnpairedFragmentsAreNotSaved() {
        val first = line("p000-s01", listOf("C" to 4, "D" to 4, "E" to 4, "F" to 4)).copy(
            observations = listOf(
                GlissandoObservation(
                    id = "obs-start", bbox = BBox(0.9, 0.2, 0.98, 0.3), confidence = 0.7,
                    eventIds = listOf("n4"), direction = "ascending", attachment = "start", slope = -0.45,
                ),
            ),
        )
        val second = line("p000-s02", listOf("G" to 4, "A" to 4, "B" to 4, "C" to 5)).copy(
            observations = listOf(
                GlissandoObservation(
                    id = "obs-stop", bbox = BBox(0.02, 0.2, 0.1, 0.3), confidence = 0.7,
                    eventIds = listOf("n1"), direction = "ascending", attachment = "stop", slope = -0.49,
                ),
            ),
        )
        val paired = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(first, second)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        assertEquals(1, paired.page.score.glissandos.size, "跨系统同一线必须是一条")
        assertTrue(paired.page.warnings.any { it.contains("印刷滑音/滑奏线：1 条") })
        val unpaired = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(first)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        assertTrue(unpaired.page.score.glissandos.isEmpty(), "未配对 fragment 不得当独立标记保存")
    }

    @Test
    fun tenutoArticulationIsSavedAsNotationsArticulationsAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("A" to 3, "E" to 4))
        val withTenuto = base.copy(
            measures = base.measures.map { measure ->
                measure.copy(events = measure.events.map { event ->
                    if (event.id == "n1") event.copy(articulations = listOf("tenuto")) else event
                })
            },
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withTenuto)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val events = proof.page.score.measures.flatMap { it.voices }.flatMap { it.events }
            .filter { !it.is_rest }
        assertEquals(listOf("tenuto"), events[0].articulations)
        assertTrue(events.drop(1).all { it.articulations.isEmpty() }, "tenuto 只属于被证明的那个音符")
        val written = MusicXmlWriter.write(proof.page.score)
        assertTrue(
            Regex("""<articulations>\s*<tenuto/>\s*</articulations>""").containsMatchIn(written),
            written,
        )
        assertTrue(written.contains("<notations>"))
        assertTrue(proof.page.score.slurs.isEmpty(), "tenuto 不能变成连音线")
        // Existing MusicXML parsing already maps the tag back; no new Score field.
        val reparsed = MusicXmlScoreParser().parse(
            written.encodeToByteArray(), com.guitarscore.contract.ScoreFormat.MUSICXML,
        )
        assertEquals(
            listOf("tenuto"),
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }
                .filter { !it.is_rest }.first { it.articulations.isNotEmpty() }.articulations,
        )
    }

    @Test
    fun expressionTextInstructionIsSavedAsStandaloneWordsAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("A" to 3, "E" to 4))
        val withText = base.copy(
            measures = base.measures.mapIndexed { index, measure ->
                if (index == 0) measure.copy(texts = listOf(
                    RecognitionText("expr-001", "instruction", "慢板 倾诉地 较自由", BBox(0.05, 0.0, 0.4, 0.05), 0.91),
                    RecognitionText("expr-002", "other", "不应写入", BBox(0.5, 0.0, 0.7, 0.05), 0.4),
                )) else measure
            },
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withText)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val score = proof.page.score
        assertEquals(listOf("慢板 倾诉地 较自由"), score.expression_texts.map { it.text })
        assertEquals(0, score.expression_texts.single().measure_index)
        assertEquals(0L, score.expression_texts.single().tick_in_measure)
        assertTrue(score.tempo_map.isEmpty(), "independent words must not become a tempo")
        assertTrue(score.rehearsal_marks.isEmpty(), "independent words must not become a rehearsal mark")
        val written = MusicXmlWriter.write(score)
        assertTrue(
            Regex("""<direction placement="above">\s*<direction-type><words>慢板 倾诉地 较自由</words></direction-type>\s*</direction>""").containsMatchIn(written),
            written,
        )
        assertFalse(written.contains("不应写入"), "only kind=instruction is saved as expression text")
        val reparsed = MusicXmlScoreParser().parse(
            written.encodeToByteArray(), ScoreFormat.MUSICXML,
        )
        assertEquals(listOf("慢板 倾诉地 较自由"), reparsed.expression_texts.map { it.text })
        assertEquals(0, reparsed.expression_texts.single().measure_index)
        assertEquals(0L, reparsed.expression_texts.single().tick_in_measure)
        assertTrue(reparsed.tempo_map.isEmpty())
        assertTrue(reparsed.unparsed_nodes.none { it.raw_fragment.contains("words") })
    }

    @Test
    fun printedSectionMarkIsSavedAsRehearsalDirectionAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("A" to 3, "E" to 4))
        val withText = base.copy(
            measures = base.measures.mapIndexed { index, measure ->
                if (index == 0) measure.copy(texts = listOf(
                    RecognitionText("section-001", "section_mark", "【一】", BBox(0.08, 0.0, 0.2, 0.06), 0.97),
                    RecognitionText("section-002", "other", "不应写入", BBox(0.5, 0.0, 0.7, 0.05), 0.4),
                )) else measure
            },
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withText)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val score = proof.page.score
        assertEquals(listOf("【一】"), score.rehearsal_marks.map { it.text })
        assertEquals(0, score.rehearsal_marks.single().measure_index)
        assertTrue(score.expression_texts.isEmpty(), "a section mark must not become instruction text")
        val written = MusicXmlWriter.write(score)
        assertTrue(
            Regex("""<direction placement="above">\s*<direction-type><rehearsal>【一】</rehearsal></direction-type>\s*</direction>""").containsMatchIn(written),
            written,
        )
        assertFalse(written.contains("不应写入"), "only kind=section_mark is saved as a rehearsal mark")
        val reparsed = MusicXmlScoreParser().parse(
            written.encodeToByteArray(), ScoreFormat.MUSICXML,
        )
        assertEquals(listOf("【一】"), reparsed.rehearsal_marks.map { it.text })
        assertEquals(0, reparsed.rehearsal_marks.single().measure_index)
        assertTrue(reparsed.unparsed_nodes.none { it.raw_fragment.contains("rehearsal") })
    }

    @Test
    fun printedTempoIsSavedAsMetronomeDirectionAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("A" to 3, "E" to 4, "A" to 3, "E" to 4, "A" to 3, "E" to 4, "A" to 3, "E" to 4))
        val withTempo = base.copy(
            measures = base.measures.mapIndexed { index, measure ->
                when (index) {
                    0 -> measure.copy(
                        tempo = RecognitionTempo(
                            "tempo-001", 60.0, "quarter", "Moderate",
                            BBox(0.05, 0.0, 0.4, 0.05), 0.95,
                        ),
                    )
                    1 -> measure.copy(
                        tempo = RecognitionTempo(
                            "tempo-002", 80.0, "quarter", null,
                            BBox(0.5, 0.0, 0.7, 0.05), 0.93,
                        ),
                    )
                    else -> measure
                }
            },
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withTempo)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val score = proof.page.score
        assertEquals(listOf(60.0, 80.0), score.tempo_map.map { it.bpm })
        assertEquals(listOf("Moderate", null), score.tempo_map.map { it.text })
        assertEquals(listOf(0, 1), score.tempo_map.map { it.measure_index })
        assertTrue(score.tempo_map.all { it.tick_in_measure == 0L })
        assertTrue(score.expression_texts.isEmpty(), "metronome marks must not become expression text")

        val exported = MusicXmlWriter.write(score)
        assertTrue(exported.contains("<words>Moderate</words>"), exported)
        assertTrue(exported.contains("<per-minute>60</per-minute>"), exported)
    }

    @Test
    fun printedHairpinIsSavedAsWedgeDirectionsAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("A" to 3, "E" to 4, "A" to 3, "E" to 4, "A" to 3, "E" to 4, "A" to 3, "E" to 4))
        val withHairpin = base.copy(
            hairpins = listOf(
                RecognitionHairpin(
                    "hairpin-001", "crescendo", 0, 0, 0.10, 0.20,
                    BBox(0.10, 0.90, 0.20, 0.99), 0.8,
                ),
            ),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withHairpin)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val score = proof.page.score
        val hairpin = score.hairpins.single()
        assertEquals("crescendo", hairpin.kind)
        assertEquals(0, hairpin.from_measure_index)
        assertEquals(0L, hairpin.from_tick_in_measure)
        assertEquals(0, hairpin.to_measure_index)
        assertTrue(hairpin.to_tick_in_measure > hairpin.from_tick_in_measure)

        val exported = MusicXmlWriter.write(score)
        assertTrue(exported.contains("<wedge type=\"crescendo\" number=\"1\"/>"), exported)
        assertTrue(exported.contains("<wedge type=\"stop\" number=\"1\"/>"), exported)
        val reparsed = MusicXmlScoreParser().parse(
            exported.encodeToByteArray(), com.guitarscore.contract.ScoreFormat.MUSICXML,
        )
        assertEquals(score.hairpins, reparsed.hairpins)
        assertTrue(reparsed.unparsed_nodes.none { it.raw_fragment.contains("wedge") })
    }

    @Test
    fun printedTechniqueTextIsSavedAsWordsDashesAndReadBackIntoScore() {
        val base = line("p000-s01", listOf("A" to 3, "E" to 4, "A" to 3, "E" to 4, "A" to 3, "E" to 4, "A" to 3, "E" to 4))
        val withText = base.copy(
            techniqueTexts = listOf(
                RecognitionTechniqueText(
                    "technique-001", "P.M.", 0, 0, 0.10, 0.20,
                    BBox(0.10, 0.90, 0.20, 0.99), 0.8,
                ),
            ),
        )
        val proof = NewRecognitionAdapter.toProofreadingPage(
            draft = NewRecognitionPageDraft(lines = listOf(withText)),
            page = raster, pageIndex = 0, elapsedMs = 1,
            rawAssetSha256 = "b".repeat(64), width = 1000, height = 2000,
        )
        val score = proof.page.score
        val mark = score.technique_texts.single()
        assertEquals("P.M.", mark.text)
        assertEquals(0, mark.from_measure_index)
        assertEquals(0, mark.to_measure_index)
        assertTrue(mark.to_tick_in_measure >= mark.from_tick_in_measure)
        assertTrue(score.expression_texts.isEmpty(), "the words part of a dashes span is not expression text")

        val exported = MusicXmlWriter.write(score)
        assertTrue(exported.contains("<words>P.M.</words><dashes type=\"start\" number=\"1\"/>"), exported)
        assertTrue(exported.contains("<dashes type=\"stop\" number=\"1\"/>"), exported)
        val reparsed = MusicXmlScoreParser().parse(
            exported.encodeToByteArray(), com.guitarscore.contract.ScoreFormat.MUSICXML,
        )
        assertEquals(score.technique_texts, reparsed.technique_texts)
        assertTrue(reparsed.unparsed_nodes.none { it.raw_fragment.contains("dashes") })
    }
}
