package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.Score
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun oneMeasurePage(pitch: String): String = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note><pitch><step>$pitch</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private fun oneMeasurePageAtTicks(
    pitch: String,
    divisions: Int,
    duration: Int,
    type: String,
): String = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>$divisions</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note><pitch><step>$pitch</step><octave>4</octave></pitch><duration>$duration</duration><voice>1</voice><type>$type</type></note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()


private fun chordPage(pitches: List<String>, chords: Boolean = false): String {
    val notes = pitches.mapIndexed { index, name ->
        val step = name.first().toString()
        val octave = name.drop(1).toInt()
        val chord = if (index == 0) "" else "<chord/>"
        "<note>$chord<pitch><step>$step</step><octave>$octave</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>"
    }.joinToString("\n")
    return """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      $notes
    </measure>
  </part>
</score-partwise>
""".trimIndent()
}

private fun parse(xml: String) = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)

private fun twoNotePageWithGlissando(startPitch: String, endPitch: String): String = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note><pitch><step>${startPitch.first()}</step><octave>${startPitch.drop(1)}</octave></pitch><duration>2</duration><voice>1</voice><type>half</type><notations><glissando number="1" type="start"/></notations></note>
      <note><pitch><step>${endPitch.first()}</step><octave>${endPitch.drop(1)}</octave></pitch><duration>2</duration><voice>1</voice><type>half</type><notations><glissando number="1" type="stop"/></notations></note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private fun Score.allNoteIds(): Set<String> = measures
    .flatMap { it.voices }
    .flatMap { it.events }
    .map { it.note_id }
    .toSet()

private fun Score.pitchByNoteId(): Map<String, String> = measures
    .flatMap { it.voices }
    .flatMap { it.events }
    .associate { it.note_id to it.pitch_name.orEmpty() }

private fun testEntry() = LibraryEntry(
    id = "test-book", title = "合计", composer = "", summary = "", source = LibrarySource.USER,
)

class OmrBookMergerTest {
    @Test
    fun mergeScalesExactPageTicksToTheCommonTpqWithoutRounding() {
        // R167 real shape: ordinary pages at 480 TPQ, a printed 9:8 page at 1440.
        val ordinary = parse(oneMeasurePageAtTicks("E", divisions = 480, duration = 1920, type = "whole"))
        val nineTupletPage = parse(oneMeasurePageAtTicks("A", divisions = 1440, duration = 1440, type = "quarter"))
        assertEquals(480, ordinary.ticks_per_quarter)
        assertEquals(1440, nineTupletPage.ticks_per_quarter)

        val merged = assertNotNull(
            OmrBookMerger.merge("abcdef0123456789", listOf(ordinary, nineTupletPage), "混合 TPQ"),
        )
        assertEquals(1440, merged.ticks_per_quarter)
        assertEquals(listOf(0L, 5760L), merged.measures.map { it.start_tick })
        assertEquals(listOf(5760L, 1440L), merged.measures.map { it.duration_ticks })
        assertEquals(
            listOf(5760L, 1440L),
            merged.measures.flatMap { it.voices }.flatMap { it.events }.map { it.duration_tick },
        )

        val reparsed = parse(MusicXmlWriter.write(merged))
        assertEquals(1440, reparsed.ticks_per_quarter)
        assertEquals(listOf(0L, 5760L), reparsed.measures.map { it.start_tick })
        assertEquals(listOf(5760L, 1440L), reparsed.measures.map { it.duration_ticks })
        assertEquals(listOf("E4", "A4"), reparsed.measures.map { it.voices[0].events[0].pitch_name })
        assertEquals(
            listOf(5760L, 1440L),
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }.map { it.duration_tick },
        )
        assertEquals(listOf(0, 1), bookPageStartMeasures(reparsed))
    }

    @Test
    fun mergeRejectsCommonTpqAboveContractInsteadOfRounding() {
        val a = parse(oneMeasurePageAtTicks("E", divisions = 3840, duration = 15360, type = "whole"))
        val b = parse(oneMeasurePageAtTicks("A", divisions = 3360, duration = 13440, type = "whole"))
        val failure = assertFailsWith<IllegalArgumentException> {
            OmrBookMerger.merge("abcdef0123456789", listOf(a, b), "超限 TPQ")
        }
        assertTrue(failure.message.orEmpty().contains("3840"))
        assertTrue(failure.message.orEmpty().contains("拒绝量化失真"))
    }

    @Test
    fun mergeOffsetsMeasuresAndTicksAndWritesOnePageBreakPerSourcePage() {
        val a = parse(oneMeasurePage("E"))
        val b = parse(oneMeasurePage("A"))
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(a, b), "两页书"))

        assertEquals(2, merged.measures.size)
        assertEquals(listOf(0, 1), merged.measures.map { it.measure_index })
        assertEquals(a.measures[0].duration_ticks, merged.measures[1].start_tick)
        assertEquals("两页书", merged.meta.title)
        assertEquals("mx-book-abcdef0123456789", merged.score_id)
        assertEquals(listOf(0, 1), bookPageStartMeasures(merged))
        assertTrue(merged.measures[1].voices[0].events[0].note_id.startsWith("pg2-"))

        val reparsed = parse(MusicXmlWriter.write(merged))
        assertEquals(2, reparsed.measures.size)
        assertEquals(listOf(0, 1), bookPageStartMeasures(reparsed), "分页标记经过写盘再读仍存在")
        assertTrue(reparsed.unparsed_nodes.any {
            it.parent_path == "/score-partwise/part[1]/measure[2]" && it.raw_fragment.contains("new-page")
        })
    }

    @Test
    fun mergedBookLaysOutWithOneSynthesisPagePerSourcePage() {
        val a = parse(oneMeasurePage("E"))
        val b = parse(oneMeasurePage("A"))
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(a, b), "两页书"))
        val host = ScoreDocumentBuilder.buildEditHost(
            testEntry(), MusicXmlWriter.write(merged).encodeToByteArray(),
        )
        assertEquals(2, host.document.pageCount, "两页原谱应得到两页整本谱")
        assertEquals(
            a.measures.size,
            host.document.layout.pages[1].systems.first().measure_span.from,
            "第 2 页从原第 2 页的第一小节开始",
        )
        val withoutBreak = merged.copy(unparsed_nodes = merged.unparsed_nodes.filterNot {
            it.raw_fragment.contains("new-page")
        })
        val hostWithout = ScoreDocumentBuilder.buildEditHost(
            testEntry(), MusicXmlWriter.write(withoutBreak).encodeToByteArray(),
        )
        assertEquals(1, hostWithout.document.pageCount, "去掉分页标记后两小节本来同页，证明新页是页边界强制的")
    }

    @Test
    fun mergedBookKeepsTupletNotationFragmentsOnLaterPages() {
        fun tupletPage(pitch: String): String = oneMeasurePage(pitch).replace(
            "<type>whole</type></note>",
            "<type>whole</type><notations>" +
                "<tuplet type=\"start\" number=\"1\" bracket=\"no\"/>" +
                "<tuplet type=\"stop\" number=\"1\"/>" +
                "</notations></note>",
        )
        val first = parse(tupletPage("E"))
        val second = parse(tupletPage("A"))
        assertTrue(second.unparsed_nodes.any { it.raw_fragment.contains("<tuplet") })
        val merged = assertNotNull(
            OmrBookMerger.merge("abcdef0123456789", listOf(first, second), "连音记号跨页"),
        )
        val written = MusicXmlWriter.write(merged)
        assertEquals(4, Regex("<tuplet ").findAll(written).count(), written)
        val reparsed = parse(written)
        assertEquals(2, reparsed.unparsed_nodes.count {
            it.parent_path == "/score-partwise/part[1]/measure[1]/note[1]/notations"
        })
        assertEquals(2, reparsed.unparsed_nodes.count {
            it.parent_path == "/score-partwise/part[1]/measure[2]/note[1]/notations"
        })
    }

    @Test
    fun mergeDropsImpossibleNotesAboveTheSixStringsButKeepsSixPlayableNotes() {
        // 7 个同时发声的音才是合法上限；这里 8 个里有两个远超吉他 E6 的幽灵音。
        val bad = parse(chordPage(listOf("E4", "C4", "G4", "D4", "A3", "B3", "C7", "D8")))
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(bad), "超六音"))
        assertEquals(6, merged.measures[0].voices[0].events.size)
        assertTrue(merged.measures[0].voices[0].events.none { it.pitch_name == "C7" || it.pitch_name == "D8" })
        assertEquals(6, parse(MusicXmlWriter.write(merged)).measures[0].voices[0].events.size)
    }

    @Test
    fun mergedBookKeepsGlissandosFromEveryPageWithRemappedNoteIdsAndXmlRoundTrip() {
        val first = parse(twoNotePageWithGlissando("E4", "A4"))
        val second = parse(twoNotePageWithGlissando("C4", "G4"))
        assertEquals(1, first.glissandos.size)
        assertEquals(1, second.glissandos.size)
        assertEquals("g1", first.glissandos.single().glissando_id, "页内解析器每页都从 g1 开始编号")
        assertEquals("g1", second.glissandos.single().glissando_id)

        val merged = assertNotNull(
            OmrBookMerger.merge("abcdef0123456789", listOf(first, second), "两页滑音"),
        )
        assertEquals(2, merged.glissandos.size, "两页的印刷滑音都必须进入整本")
        assertEquals(2, merged.glissandos.map { it.glissando_id }.distinct().size, "跨页 glissando_id 必须唯一")
        val mergedNoteIds = merged.allNoteIds()
        for (glissando in merged.glissandos) {
            assertTrue(glissando.from_note_id in mergedNoteIds, "起点必须指向合并后真实音符: ${glissando.from_note_id}")
            assertTrue(glissando.to_note_id in mergedNoteIds, "终点必须指向合并后真实音符: ${glissando.to_note_id}")
        }
        val secondPageGlissando = merged.glissandos.single { it.glissando_id.startsWith("pg2-") }
        assertTrue(secondPageGlissando.from_note_id.startsWith("pg2-"))
        assertTrue(secondPageGlissando.to_note_id.startsWith("pg2-"))
        val mergedPitches = merged.pitchByNoteId()
        assertEquals(
            setOf("E4" to "A4", "C4" to "G4"),
            merged.glissandos.map {
                mergedPitches[it.from_note_id]!! to mergedPitches[it.to_note_id]!!
            }.toSet(),
        )

        val written = MusicXmlWriter.write(merged)
        assertEquals(2, Regex("""<glissando [^>]*type="start"""").findAll(written).count(), written)
        assertEquals(2, Regex("""<glissando [^>]*type="stop"""").findAll(written).count(), written)
        val reparsed = parse(written)
        assertEquals(2, reparsed.glissandos.size, "整本写盘再读回仍保留两条滑音")
        val reparsedNoteIds = reparsed.allNoteIds()
        val reparsedPitches = reparsed.pitchByNoteId()
        for (glissando in reparsed.glissandos) {
            assertTrue(glissando.from_note_id in reparsedNoteIds)
            assertTrue(glissando.to_note_id in reparsedNoteIds)
        }
        assertEquals(
            setOf("E4" to "A4", "C4" to "G4"),
            reparsed.glissandos.map {
                reparsedPitches[it.from_note_id]!! to reparsedPitches[it.to_note_id]!!
            }.toSet(),
            "音符经 MusicXML 重新编号后滑音两端仍落在原来那两个音上",
        )
    }

    @Test
    fun mergeDeduplicatesGlissandosAndKeepsIdsUniqueInsideOnePage() {
        val base = parse(twoNotePageWithGlissando("E4", "A4"))
        val (from, to) = base.measures[0].voices[0].events.map { it.note_id }
        val duplicated = base.copy(
            glissandos = listOf(
                base.glissandos.single(),
                base.glissandos.single(),
            ),
        )
        val once = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(duplicated), "重复滑音"))
        assertEquals(1, once.glissandos.size, "同一条印刷线不因重复 observation 写成两条")

        // 同页两条不同端点的滑音若都被解析器编号成 g1，合并后 id 必须仍唯一。
        val colliding = base.copy(
            glissandos = listOf(
                com.guitarscore.contract.Glissando("g1", from, to),
                com.guitarscore.contract.Glissando("g1", to, from),
            ),
        )
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(colliding), "同页冲突"))
        assertEquals(2, merged.glissandos.size)
        assertEquals(2, merged.glissandos.map { it.glissando_id }.distinct().size)
        assertEquals(setOf(from to to, to to from), merged.glissandos.map { it.from_note_id to it.to_note_id }.toSet())

        // 空列表页与有滑音的页混排时，不能把空列表写成整本结果。
        val plain = parse(oneMeasurePage("D"))
        val mixed = assertNotNull(
            OmrBookMerger.merge("abcdef0123456789", listOf(plain, base), "空列表页混排"),
        )
        assertEquals(1, mixed.glissandos.size)
        assertEquals(1, parse(MusicXmlWriter.write(mixed)).glissandos.size, "写盘后仍只有那一条")
    }

    @Test
    fun mergeDropsGlissandoWhoseEndpointWasRemovedAndKeepsSurvivingPairs() {
        val bad = parse(chordPage(listOf("E4", "C4", "G4", "D4", "A3", "B3", "C7", "D8")))
        val events = bad.measures[0].voices[0].events
        val droppedId = events.first { it.pitch_name == "C7" }.note_id
        val keptFrom = events.first { it.pitch_name == "E4" }.note_id
        val keptTo = events.first { it.pitch_name == "A3" }.note_id
        val withGlissandos = bad.copy(
            glissandos = listOf(
                com.guitarscore.contract.Glissando("g1", droppedId, keptTo),
                com.guitarscore.contract.Glissando("g2", keptFrom, keptTo),
            ),
        )
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(withGlissandos), "端点裁切"))
        assertEquals(listOf(keptFrom to keptTo), merged.glissandos.map { it.from_note_id to it.to_note_id })
        assertEquals(1, parse(MusicXmlWriter.write(merged)).glissandos.size)
    }

    @Test
    fun mergeRemapsCrossPageGlissandoEndpointsToTheOwningPages() {
        fun Score.withRawNoteIds(prefix: String): Score {
            val remap = HashMap<String, String>()
            measures.forEach { measure ->
                measure.voices.forEach { voice ->
                    voice.events.forEachIndexed { index, event ->
                        remap[event.note_id] = "$prefix$index"
                    }
                }
            }
            return copy(
                measures = measures.map { measure ->
                    measure.copy(
                        voices = measure.voices.map { voice ->
                            voice.copy(events = voice.events.map { event ->
                                event.copy(note_id = remap.getValue(event.note_id), chord_id = null)
                            })
                        },
                    )
                },
                glissandos = glissandos.map { glissando ->
                    glissando.copy(
                        from_note_id = remap.getValue(glissando.from_note_id),
                        to_note_id = remap.getValue(glissando.to_note_id),
                    )
                },
            )
        }
        val first = parse(twoNotePageWithGlissando("E4", "A4")).withRawNoteIds("a")
        val second = parse(twoNotePageWithGlissando("C4", "G4")).withRawNoteIds("b")
        val crossPage = first.copy(
            glissandos = first.glissandos + com.guitarscore.contract.Glissando("g-cross", "a1", "b1"),
        )
        assertTrue(second.glissandos.isNotEmpty())
        val merged = assertNotNull(
            OmrBookMerger.merge("abcdef0123456789", listOf(crossPage, second), "跨页端点"),
        )
        val notes = merged.allNoteIds()
        val pitches = merged.pitchByNoteId()
        val remapped = merged.glissandos.single { it.glissando_id.contains("g-cross") }
        assertTrue(remapped.from_note_id in notes && remapped.to_note_id in notes)
        assertEquals("A4", pitches[remapped.from_note_id], "起点仍落在第 1 页 a1")
        assertEquals("G4", pitches[remapped.to_note_id], "终点正确解析到第 2 页的 b1")
        assertTrue(remapped.to_note_id.startsWith("pg2-"))
        // 原页内滑音 a0→a1 与第 2 页自己的滑音也都保留。
        assertEquals(
            setOf("E4" to "A4", "A4" to "G4", "C4" to "G4"),
            merged.glissandos.map { pitches[it.from_note_id]!! to pitches[it.to_note_id]!! }.toSet(),
        )
    }

    @Test
    fun mergedBookKeepsTenutoArticulationOnEveryPage() {
        val pageXml = oneMeasurePage("A").replace(
            "</type></note>",
            "</type><notations><articulations><tenuto/></articulations></notations></note>",
        )
        val first = parse(pageXml)
        val second = parse(pageXml)
        assertEquals(listOf("tenuto"), first.measures[0].voices[0].events.single().articulations)
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(first, second), "tenuto"))
        val events = merged.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(2, events.size)
        assertTrue(events.all { it.articulations == listOf("tenuto") }, "整本合并必须保留每一页的 tenuto")
        val reparsed = parse(MusicXmlWriter.write(merged))
        val reparsedEvents = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
        assertTrue(reparsedEvents.all { it.articulations == listOf("tenuto") }, "整本写盘再读回仍保留 tenuto")
    }

    @Test
    fun mergedBookKeepsExpressionTextsFromEveryPageWithMeasureOffset() {
        val pageXml = oneMeasurePage("A").replace(
            "      <note>",
            "      <direction placement=\"above\"><direction-type><words>慢板 倾诉地 较自由</words></direction-type></direction>\n      <note>",
        )
        val first = parse(pageXml)
        val second = parse(pageXml)
        assertEquals(listOf("慢板 倾诉地 较自由"), first.expression_texts.map { it.text })
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(first, second), "expression-text"))
        assertEquals(2, merged.expression_texts.size)
        assertEquals(listOf(0, 1), merged.expression_texts.map { it.measure_index })
        assertTrue(merged.expression_texts.all { it.text == "慢板 倾诉地 较自由" })
        val reparsed = parse(MusicXmlWriter.write(merged))
        assertEquals(listOf(0, 1), reparsed.expression_texts.map { it.measure_index })
        assertEquals(
            listOf("慢板 倾诉地 较自由", "慢板 倾诉地 较自由"),
            reparsed.expression_texts.map { it.text },
        )
    }

    @Test
    fun hiddenRecognitionPageCacheIsNotListedAndSurvivesRead() {
        val store = MemoryUserScoreStore()
        val library = UserLibrary(store)
        val page = parse(oneMeasurePage("E"))
        assertTrue(library.writeRecognitionPage("abcdef0123456789", 0, page))
        assertTrue(library.entries().isEmpty(), "半成品页不能成为曲库卡片")
        val read = assertNotNull(library.readRecognitionPage("abcdef0123456789", 0))
        assertEquals(page.measures.size, read.measures.size)
        assertEquals(recognitionPageScoreId("abcdef0123456789", 0), read.score_id)
        library.clearRecognitionPages("abcdef0123456789", 1)
        assertEquals(null, library.readRecognitionPage("abcdef0123456789", 0))
    }
    @Test
    fun mergeOffsetsTechniqueTextMeasuresAndIdsAcrossPages() {
        fun pageWithTechniqueText(): String = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <direction placement="below"><direction-type><words>P.M.</words><dashes type="start" number="1"/></direction-type></direction>
      <note><pitch><step>E</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice><type>half</type></note>
      <direction placement="below"><direction-type><dashes type="stop" number="1"/></direction-type></direction>
      <note><pitch><step>A</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice><type>half</type></note>
    </measure>
  </part>
</score-partwise>
        """.trimIndent()
        val a = parse(pageWithTechniqueText())
        val b = parse(pageWithTechniqueText())
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(a, b), "两页 P.M."))
        assertEquals(2, merged.technique_texts.size)
        assertEquals(listOf(0, 1), merged.technique_texts.map { it.from_measure_index })
        assertEquals(listOf(0, 1), merged.technique_texts.map { it.to_measure_index })
        assertEquals(2, merged.technique_texts.map { it.technique_text_id }.distinct().size)
        assertTrue(merged.technique_texts[1].technique_text_id.startsWith("pg2-"))
        assertTrue(merged.technique_texts.all { it.text == "P.M." })
        val reparsed = parse(MusicXmlWriter.write(merged))
        assertEquals(
            merged.technique_texts.map { it.copy(technique_text_id = "") },
            reparsed.technique_texts.map { it.copy(technique_text_id = "") },
            "export/reparse preserves text, measures and ticks (parser renumbers ids)",
        )
    }
}

private class MemoryUserScoreStore : UserScoreStore {
    private val files = linkedMapOf<String, ByteArray>()
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean { files[id] = bytes.copyOf(); return true }
    override fun delete(id: String): Boolean { files.remove(id); return true }
}
