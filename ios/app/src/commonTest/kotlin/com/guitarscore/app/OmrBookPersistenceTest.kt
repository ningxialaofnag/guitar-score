package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class BookMemoryStore : UserScoreStore {
    val files = linkedMapOf<String, ByteArray>()
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean {
        files[id] = bytes.copyOf()
        return true
    }
    override fun delete(id: String): Boolean {
        files.remove(id)
        return true
    }
}

private fun pageXml(pitch: String): String = """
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

private fun parsedPage(pitch: String) =
    MusicXmlScoreParser().parse(pageXml(pitch).encodeToByteArray(), ScoreFormat.MUSICXML)

private fun glissandoPageXml(startPitch: String, endPitch: String): String = """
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

private fun parsedGlissandoPage(startPitch: String, endPitch: String) =
    MusicXmlScoreParser().parse(
        glissandoPageXml(startPitch, endPitch).encodeToByteArray(), ScoreFormat.MUSICXML,
    )

/**
 * R118：校对写回隐藏页缓存后，用同一份 mx-book-<原谱id> 原地重合成。
 * 不再因为校对一页而生成第二首单页指法谱。
 */
class OmrBookPersistenceTest {
    private val originalId = "abcdef0123456789"

    @Test
    fun rebuildUsesCurrentPageCacheAndKeepsTheBookIdStable() {
        val store = BookMemoryStore()
        val library = UserLibrary(store)
        assertTrue(library.writeRecognitionPage(originalId, 0, parsedPage("E")))
        assertTrue(library.writeRecognitionPage(originalId, 1, parsedPage("A")))

        val first = assertNotNull(
            rebuildRecognitionBookInLibrary(library, originalId, 2, "两页书"),
        )
        assertEquals("mx-book-$originalId", first.id)
        val firstBytes = store.files[first.id]!!
        val firstBook = MusicXmlScoreParser().parse(firstBytes, ScoreFormat.MUSICXML)
        assertEquals("E4", firstBook.measures[0].voices[0].events[0].pitch_name)
        assertEquals(2, firstBook.measures.size)

        // 校对把第 1 页第一个音改掉，再写回页缓存：整本必须跟着变，
        // 但仍然是同一份曲目（id 不变、entries 仍只有 1 首）。
        assertTrue(library.writeRecognitionPage(originalId, 0, parsedPage("F")))
        val second = assertNotNull(
            rebuildRecognitionBookInLibrary(library, originalId, 2, "两页书"),
        )
        assertEquals(first.id, second.id)
        assertEquals(1, library.entries().size)
        assertTrue(!firstBytes.contentEquals(store.files[second.id]!!))
        val secondBook = MusicXmlScoreParser().parse(store.files[second.id]!!, ScoreFormat.MUSICXML)
        assertEquals("F4", secondBook.measures[0].voices[0].events[0].pitch_name)
        assertEquals("A4", secondBook.measures[1].voices[0].events[0].pitch_name)
    }

    @Test
    fun missingPagesNeverPublishAHalfBook() {
        val store = BookMemoryStore()
        val library = UserLibrary(store)
        assertTrue(library.writeRecognitionPage(originalId, 0, parsedPage("E")))

        assertNull(rebuildRecognitionBookInLibrary(library, originalId, 2, "两页书"))
        assertTrue(library.entries().isEmpty(), "缺第 2 页时不能先发半本书")

        assertTrue(library.writeRecognitionPage(originalId, 1, parsedPage("A")))
        val book = assertNotNull(rebuildRecognitionBookInLibrary(library, originalId, 2, "两页书"))
        assertEquals("mx-book-$originalId", book.id)
        assertEquals(1, library.entries().size)
        assertEquals(1, library.readRecognitionPage(originalId, 0)!!.measures.size)
        assertTrue(library.readRecognitionPage(originalId, 1) != null)
    }

    @Test
    fun clearingAnOriginalsRecognitionPagesLeavesOtherBooksGeneratedScoreAndNonPageFiles() {
        val store = BookMemoryStore()
        val library = UserLibrary(store)
        val other = "abcdef0123456789-other"
        assertTrue(library.writeRecognitionPage(originalId, 0, parsedPage("E")))
        assertTrue(library.writeRecognitionPage(originalId, 13, parsedPage("A")))
        assertTrue(library.writeRecognitionPage(other, 0, parsedPage("E")))
        assertTrue(store.write("mx-book-$originalId", byteArrayOf(1, 2, 3)))
        assertTrue(store.write("rqp-$originalId-not-a-page", byteArrayOf(4)))

        assertEquals(2, library.clearRecognitionPagesFor(originalId))
        assertNull(library.readRecognitionPage(originalId, 0))
        assertNull(library.readRecognitionPage(originalId, 13))
        assertNotNull(library.readRecognitionPage(other, 0), "同前缀的另一本原谱不能被误清")
        assertTrue(store.files.containsKey("mx-book-$originalId"), "已生成的整本指法谱保留")
        assertTrue(store.files.containsKey("rqp-$originalId-not-a-page"), "非纯数字页号不是页缓存")
        assertEquals(0, library.clearRecognitionPagesFor("../bad"))
    }

    @Test
    fun allRecognitionPagesRequiresEveryPageOfThisOriginalOnly() {
        val store = BookMemoryStore()
        val library = UserLibrary(store)
        assertFalse(library.hasAllRecognitionPagesFor(originalId, 3), "还没有页缓存时不能重建")

        assertTrue(library.writeRecognitionPage(originalId, 0, parsedPage("E")))
        assertTrue(library.writeRecognitionPage(originalId, 2, parsedPage("A")))
        assertFalse(library.hasAllRecognitionPagesFor(originalId, 3), "缺中间那一页时不能重建")

        assertTrue(library.writeRecognitionPage(originalId, 1, parsedPage("G")))
        assertTrue(library.hasAllRecognitionPagesFor(originalId, 3), "三页齐了才可给出重建入口")
        assertFalse(library.hasAllRecognitionPagesFor(originalId, 4), "多出来的未识别页仍要等识别")
        assertFalse(library.hasAllRecognitionPagesFor("abcdef0123456789-other", 1),
            "别的原谱的页缓存不能算给这本")
        assertFalse(library.hasAllRecognitionPagesFor("../bad", 1), "非法原谱 id 不访问存储")
        assertFalse(library.hasAllRecognitionPagesFor(originalId, 0), "没有页数时不能判定为齐")

        assertTrue(store.delete(recognitionPageScoreId(originalId, 1)))
        assertFalse(library.hasAllRecognitionPagesFor(originalId, 3), "删掉一页后必须重新等那一页")
    }

    @Test
    fun rebuiltBookKeepsGlissandosThroughMusicXmlPersistence() {
        val store = BookMemoryStore()
        val library = UserLibrary(store)
        assertTrue(library.writeRecognitionPage(originalId, 0, parsedGlissandoPage("E4", "A4")))
        assertTrue(library.writeRecognitionPage(originalId, 1, parsedGlissandoPage("C4", "G4")))
        assertEquals(1, library.readRecognitionPage(originalId, 0)!!.glissandos.size)
        assertEquals(1, library.readRecognitionPage(originalId, 1)!!.glissandos.size)

        val entry = assertNotNull(
            rebuildRecognitionBookInLibrary(library, originalId, 2, "两页滑音"),
        )
        val bytes = store.files[entry.id]!!
        val persistedXml = bytes.decodeToString()
        assertEquals(
            2, Regex("""<glissando [^>]*type="start"""").findAll(persistedXml).count(), persistedXml,
        )
        assertEquals(
            2, Regex("""<glissando [^>]*type="stop"""").findAll(persistedXml).count(), persistedXml,
        )

        val book = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        assertEquals(2, book.glissandos.size, "持久化整本 XML 读回的 Score.glissandos 不能是 0")
        val notes = book.measures.flatMap { it.voices }.flatMap { it.events }.associate { it.note_id to it.pitch_name }
        assertEquals(
            setOf("E4" to "A4", "C4" to "G4"),
            book.glissandos.map {
                notes[it.from_note_id]!! to notes[it.to_note_id]!!
            }.toSet(),
            "整本持久化后两条滑音仍指向各自页上的正确音符",
        )
    }
}
