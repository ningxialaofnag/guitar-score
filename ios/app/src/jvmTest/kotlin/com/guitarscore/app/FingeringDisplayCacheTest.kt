package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R115：30 秒原生束搜索的只读展示快照，只对带跳过音的整本 OMR 生效。 */
class FingeringDisplayCacheTest {
    private fun hardBytes(): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/r113/hard.musicxml")) { "缺夹具 hard.musicxml" }
            .use { it.readBytes() }

    private fun entry() = LibraryEntry(
        id = "r115-cache", title = "八首小品合集.叶进材", composer = "", summary = "",
        source = LibrarySource.USER,
    )

    private fun glyphSignature(doc: ScoreDocument): String =
        doc.layout.pages.joinToString("|") { page ->
            page.systems.joinToString(";") { system ->
                system.glyphs.joinToString(",") { g ->
                    "${g.kind}:${g.event_linear_index}:${g.text}:${g.x}:${g.y}:${g.width}:${g.height}"
                }
            }
        }

    @Test
    fun secondOpenUsesDisplayCacheAndKeepsTheSameReadOnlyLayout() {
        val bytes = hardBytes()
        var stored: ByteArray? = null
        var loads = 0
        var writes = 0
        val handle = FingeringCacheHandle(
            read = { loads++; stored },
            write = { stored = it; writes++; true },
        )

        val firstClock = kotlin.time.TimeSource.Monotonic.markNow()
        val first = ScoreDocumentBuilder.buildEditHost(entry(), bytes, fingeringCache = handle)
        val firstMs = firstClock.elapsedNow().inWholeMicroseconds / 1000.0
        assertEquals(1, writes, "首次求解后写一次只读展示快照")
        assertNotNull(stored)
        assertEquals(39, first.document.pageCount)
        assertEquals(3, first.document.candidateCount)
        assertEquals(74, first.document.partialFingeringNoteCount)
        assertFalse(first.canEdit)
        assertTrue(first.document.solveElapsedMs > 0, "第一次仍真的求解")

        val secondClock = kotlin.time.TimeSource.Monotonic.markNow()
        val second = ScoreDocumentBuilder.buildEditHost(entry(), bytes, fingeringCache = handle)
        val secondMs = secondClock.elapsedNow().inWholeMicroseconds / 1000.0
        println("R115CACHE firstMs=$firstMs secondMs=$secondMs bytes=${stored?.size} pages=${second.document.pageCount}")
        assertEquals(2, loads)
        assertEquals(1, writes, "命中缓存不应再写")
        assertEquals(0.0, second.document.solveElapsedMs, "缓存命中不应重新求解")
        assertEquals(first.document.pageCount, second.document.pageCount)
        assertEquals(first.document.measureCount, second.document.measureCount)
        assertEquals(first.document.timelineEventCount, second.document.timelineEventCount)
        assertEquals(first.document.noteCount, second.document.noteCount)
        assertEquals(first.document.candidateCount, second.document.candidateCount)
        assertEquals(first.document.partialFingeringNoteCount, second.document.partialFingeringNoteCount)
        assertEquals(
            first.document.originalPageToLayoutPage.toList(),
            second.document.originalPageToLayoutPage.toList(),
        )
        assertFalse(second.canEdit, "只读展示快照恢复出的部分解仍不得开放残缺指法编辑")
        assertEquals(glyphSignature(first.document), glyphSignature(second.document), "版面逐 glyph 相同")
    }

    @Test
    fun cacheIsRejectedOnInputTimelineVersionOrDamage() {
        val bytes = hardBytes()
        var stored: ByteArray? = null
        val handle = FingeringCacheHandle(read = { stored }, write = { stored = it; true })
        val host = ScoreDocumentBuilder.buildEditHost(entry(), bytes, fingeringCache = handle)
        val doc = host.document
        val snapshot = assertNotNull(stored)
        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)
        val sha = com.guitarscore.app.omr.sha256Hex(bytes)

        assertNotNull(
            decodeFingeringDisplayCache(snapshot, sha, timeline.score_revision, FingeringSolverImpl.ENGINE_VERSION),
        )
        assertNull(decodeFingeringDisplayCache(snapshot, "0".repeat(64), timeline.score_revision, FingeringSolverImpl.ENGINE_VERSION))
        assertNull(decodeFingeringDisplayCache(snapshot, sha, timeline.score_revision + 1, FingeringSolverImpl.ENGINE_VERSION))
        assertNull(decodeFingeringDisplayCache(snapshot, sha, timeline.score_revision, "fingering-beam/0.0.0"))
        assertNull(decodeFingeringDisplayCache(snapshot, sha, timeline.score_revision, FingeringSolverImpl.ENGINE_VERSION, formatVersion = 999))
        assertNull(decodeFingeringDisplayCache(snapshot.copyOf(snapshot.size / 2), sha, timeline.score_revision, FingeringSolverImpl.ENGINE_VERSION))
        val damaged = snapshot.copyOf(); damaged[damaged.lastIndex] = (damaged.last().toInt() xor 0x55).toByte()
        assertNull(decodeFingeringDisplayCache(damaged, sha, timeline.score_revision, FingeringSolverImpl.ENGINE_VERSION))
        assertEquals(74, doc.partialFingeringNoteCount)
    }

    @Test
    fun corruptCacheFallsBackToSolveAndRepairsTheFile() {
        val bytes = hardBytes()
        var stored: ByteArray = byteArrayOf(1, 2, 3, 4)
        var writes = 0
        val handle = FingeringCacheHandle(read = { stored }, write = { stored = it; writes++; true })
        val host = ScoreDocumentBuilder.buildEditHost(entry(), bytes, fingeringCache = handle)
        assertEquals(39, host.document.pageCount)
        assertEquals(1, writes, "坏缓存应被忽略并重写")
        assertTrue(stored.size > 1000)
        val timeline = ScoreSemantics.expand(MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML))
        assertNotNull(
            decodeFingeringDisplayCache(
                stored, com.guitarscore.app.omr.sha256Hex(bytes), timeline.score_revision,
                FingeringSolverImpl.ENGINE_VERSION,
            ),
            "重算后的新快照可按真实 revision 解码",
        )
    }

    @Test
    fun postRecognitionWarmupMakesTheFirstOpenUseTheSameSnapshot() {
        val bytes = hardBytes()
        var stored: ByteArray? = null
        var writes = 0
        val handle = FingeringCacheHandle(
            read = { stored },
            write = { stored = it; writes++; true },
        )

        // 相当于 R116 在整本识别收尾时（曲库卡出现之前）做的预热。
        val warm = ScoreDocumentBuilder.warmFingeringDisplayCache(entry(), bytes, handle)
        assertEquals(1, writes, "预热应写出只读展示快照")
        assertEquals(74, warm.partialFingeringNoteCount)
        assertNotNull(stored)

        // 第一次点开就是缓存命中，不再求解，也不需要第二次写文件。
        val firstOpen = ScoreDocumentBuilder.buildEditHost(entry(), bytes, fingeringCache = handle)
        assertEquals(0.0, firstOpen.document.solveElapsedMs)
        assertEquals(1, writes)
        assertFalse(firstOpen.canEdit)
        assertEquals(glyphSignature(warm), glyphSignature(firstOpen.document), "预热与首次打开版面逐 glyph 相同")
    }
}
