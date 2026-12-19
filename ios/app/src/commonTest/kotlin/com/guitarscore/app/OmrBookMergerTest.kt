package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import kotlin.test.Test
import kotlin.test.assertEquals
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

private fun testEntry() = LibraryEntry(
    id = "test-book", title = "合计", composer = "", summary = "", source = LibrarySource.USER,
)

class OmrBookMergerTest {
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
    fun mergeDropsImpossibleNotesAboveTheSixStringsButKeepsSixPlayableNotes() {
        // 7 个同时发声的音才是合法上限；这里 8 个里有两个远超吉他 E6 的幽灵音。
        val bad = parse(chordPage(listOf("E4", "C4", "G4", "D4", "A3", "B3", "C7", "D8")))
        val merged = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(bad), "超六音"))
        assertEquals(6, merged.measures[0].voices[0].events.size)
        assertTrue(merged.measures[0].voices[0].events.none { it.pitch_name == "C7" || it.pitch_name == "D8" })
        assertEquals(6, parse(MusicXmlWriter.write(merged)).measures[0].voices[0].events.size)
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
}

private class MemoryUserScoreStore : UserScoreStore {
    private val files = linkedMapOf<String, ByteArray>()
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean { files[id] = bytes.copyOf(); return true }
    override fun delete(id: String): Boolean { files.remove(id); return true }
}
