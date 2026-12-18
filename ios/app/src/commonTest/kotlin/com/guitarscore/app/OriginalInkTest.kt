package com.guitarscore.app

import com.guitarscore.app.annotation.NormalizedInkPoint
import com.guitarscore.app.annotation.OriginalInkCodec
import com.guitarscore.app.annotation.OriginalInkDocument
import com.guitarscore.app.annotation.OriginalInkEditing
import com.guitarscore.app.annotation.OriginalInkHistory
import com.guitarscore.app.annotation.OriginalInkStore
import com.guitarscore.app.annotation.OriginalInkStroke
import com.guitarscore.app.annotation.OriginalInkStrokeBuilder
import com.guitarscore.app.annotation.nearestOriginalInkStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class TestOriginalInkStore(
    initial: Map<String, OriginalInkDocument> = emptyMap(),
) : OriginalInkStore {
    val docs: MutableMap<String, OriginalInkDocument> = initial.toMutableMap()
    var failSave = false

    override fun listIds(): List<String> = docs.keys.sorted()
    override fun load(originalId: String): OriginalInkDocument? = docs[originalId]
    override fun save(doc: OriginalInkDocument): Boolean {
        if (failSave) return false
        docs[doc.originalId] = doc
        return true
    }
    override fun clear(originalId: String): Boolean {
        docs.remove(originalId)
        return true
    }
}

class OriginalInkTest {
    private fun stroke(
        id: Long,
        page: Int = 0,
        vararg points: Pair<Double, Double>,
    ): OriginalInkStroke = OriginalInkStroke(
        id = id,
        pageIndex = page,
        points = points.map { NormalizedInkPoint(it.first, it.second) },
        colorArgb = 0xFF1D5FA8L,
        widthFraction = 0.003,
    )

    @Test
    fun builderClampsToPageAndBuildsNormalizedStroke() {
        val builder = OriginalInkStrokeBuilder(
            pageIndex = 1,
            strokeId = 7,
            colorArgb = 0xFFB3261EL,
            widthFraction = 0.004,
        )
        assertFalse(builder.begin(Double.NaN, 0.2))
        assertTrue(builder.begin(-0.2, 1.4))
        assertFalse(builder.append(0.0001, 1.0), "小于最小步长的抖动不增加点")
        assertTrue(builder.append(0.5, 0.5))
        assertFalse(builder.append(Double.POSITIVE_INFINITY, 0.5))
        val built = assertNotNull(builder.build())
        assertEquals(1, built.pageIndex)
        assertEquals(7, built.id)
        assertEquals(0.004, built.widthFraction)
        assertEquals(listOf(NormalizedInkPoint(0.0, 1.0), NormalizedInkPoint(0.5, 0.5)), built.points)
    }

    @Test
    fun codecRoundTripsAllPagesColorsAndWidths() {
        val doc = OriginalInkDocument(
            originalId = "original-abc",
            strokes = listOf(
                stroke(1, 0, 0.1 to 0.2, 0.3 to 0.4, 0.6 to 0.7),
                stroke(2, 2, 0.55 to 0.6),
                OriginalInkStroke(
                    id = 9,
                    pageIndex = 4,
                    points = listOf(NormalizedInkPoint(0.0, 1.0), NormalizedInkPoint(1.0, 0.0)),
                    colorArgb = 0xFF7A5C3EL,
                    widthFraction = 4.2 / 900.0,
                ),
            ),
        )
        val encoded = OriginalInkCodec.encode(doc)
        assertTrue(encoded.startsWith("GOI1\noriginal original-abc\n"))
        assertEquals(doc, OriginalInkCodec.decode(encoded))
    }

    @Test
    fun codecRejectsUnknownMalformedOutOfRangeAndTruncatedInk() {
        val good = OriginalInkCodec.encode(
            OriginalInkDocument("book", listOf(stroke(1, 0, 0.2 to 0.3, 0.4 to 0.5))),
        )
        assertNull(OriginalInkCodec.decode("GOI2\noriginal book\n"))
        assertNull(OriginalInkCodec.decode(good.replace("GOI1", "GOI2")))
        assertNull(OriginalInkCodec.decode(good.replace("p 0.2 0.3", "p 1.2 0.3")))
        assertNull(OriginalInkCodec.decode(good.replace("stroke 1 0", "stroke 1 -1")))
        assertNull(OriginalInkCodec.decode(good.replace("stroke 1 0", "stroke 1 0 1.5")))
        assertNull(OriginalInkCodec.decode(good.replace("endstroke\n", "")))
        assertNull(OriginalInkCodec.decode(good.replace("endstroke", "endstroke\np 0.1 0.1")))
        assertNull(OriginalInkCodec.decode(good.replace("original book", "original ")))
    }

    @Test
    fun editingAddsErasesAndClearsOnlyRequestedPages() {
        val a = stroke(1, 0, 0.1 to 0.1)
        val b = stroke(2, 0, 0.4 to 0.4)
        val c = stroke(3, 1, 0.2 to 0.2)
        var doc = OriginalInkDocument("book")
        doc = OriginalInkEditing.addStroke(doc, a)
        doc = OriginalInkEditing.addStroke(doc, b)
        doc = OriginalInkEditing.addStroke(doc, c)
        assertEquals(listOf(1L, 2L, 3L), doc.strokes.map { it.id })
        assertEquals(4L, doc.nextStrokeId())
        doc = OriginalInkEditing.eraseStroke(doc, 2)
        assertEquals(listOf(1L, 3L), doc.strokes.map { it.id })
        doc = OriginalInkEditing.clearPages(doc, setOf(0))
        assertEquals(listOf(3L), doc.strokes.map { it.id })
        assertEquals(doc, OriginalInkEditing.clearPages(doc, setOf(9)))
    }

    @Test
    fun historyUndoRedoAndNewEditDropsRedoBranch() {
        val a = OriginalInkDocument("book", listOf(stroke(1, 0, 0.1 to 0.1)))
        val b = OriginalInkEditing.addStroke(a, stroke(2, 0, 0.4 to 0.4))
        var history = OriginalInkHistory()
        assertFalse(history.canUndo)
        history = history.record(a)
        val undo1 = assertNotNull(history.undo(b))
        assertEquals(a, undo1.document)
        assertTrue(undo1.history.canRedo)
        val redo1 = assertNotNull(undo1.history.redo(a))
        assertEquals(b, redo1.document)
        assertTrue(redo1.history.canUndo, "重做后还能撤销")
        val fresh = OriginalInkEditing.addStroke(a, stroke(3, 0, 0.7 to 0.7))
        val freshHistory = undo1.history.record(a)
        assertTrue(freshHistory.canUndo, "撤销后落新笔，仍可撤销")
        assertFalse(freshHistory.canRedo, "撤销后落新笔会丢掉旧重做分支")
        assertEquals(a, freshHistory.undo(fresh)?.document)
        assertFalse(OriginalInkHistory().canUndo, "重开已有墨迹不把旧笔变成可撤销")
        assertFalse(OriginalInkHistory().canRedo)
    }

    @Test
    fun eraserHitsNearestStrokeOnCurrentPageWithinTolerance() {
        val doc = OriginalInkDocument(
            "book",
            listOf(
                stroke(1, 0, 0.2 to 0.2, 0.4 to 0.2, 0.5 to 0.3),
                stroke(2, 0, 0.7 to 0.7),
                stroke(3, 1, 0.3 to 0.2, 0.4 to 0.2),
            ),
        )
        assertEquals(1L, nearestOriginalInkStroke(doc, 0, 0.3, 0.205, 1000f, 1000f, 8f)?.id)
        assertEquals(2L, nearestOriginalInkStroke(doc, 0, 0.695, 0.7, 1000f, 1000f, 8f)?.id)
        assertEquals(1L, nearestOriginalInkStroke(doc, 0, 0.45, 0.255, 1000f, 1000f, 12f)?.id)
        assertNull(
            nearestOriginalInkStroke(doc, 0, 0.3, 0.23, 1000f, 1000f, 8f),
            "距离超过容差不应误擦；笔宽一半只加很小范围",
        )
        assertNull(nearestOriginalInkStroke(doc, 2, 0.3, 0.2, 1000f, 1000f, 12f))
        assertNull(nearestOriginalInkStroke(doc, 0, 0.3, 0.2, 0f, 1000f, 12f))
    }

    @Test
    fun pageEditKeepsInkOnSamePageAndRotatesWithPage() {
        val doc = OriginalInkDocument(
            originalId = "old",
            strokes = listOf(
                stroke(1, 0, 0.1 to 0.2),
                stroke(2, 1, 0.4 to 0.4),
                stroke(3, 2, 0.1 to 0.2),
            ),
        )
        // 旧第 3 页前移并右转 90°，旧第 1 页后移；旧第 2 页被移除；第 4 个来源是新补的页。
        val pages = listOf(
            OriginalPagePlacement(sourceIndex = 2, quarterTurns = 1),
            OriginalPagePlacement(sourceIndex = 0, quarterTurns = 0),
            OriginalPagePlacement(sourceIndex = 3, quarterTurns = 0),
        )
        val moved = assertNotNull(originalInkAfterPageEdit(doc, "old", "new", pages))
        assertEquals("new", moved.originalId)
        assertEquals(listOf(1L, 3L), moved.strokes.map { it.id })
        assertEquals(1, moved.strokes[0].pageIndex)
        assertEquals(listOf(NormalizedInkPoint(0.1, 0.2)), moved.strokes[0].points)
        assertEquals(0, moved.strokes[1].pageIndex)
        assertEquals(NormalizedInkPoint(0.8, 0.1), moved.strokes[1].points.single())
        assertNull(originalInkAfterPageEdit(doc, "someone-else", "new", pages))
        assertEquals(doc, originalInkAfterPageEdit(doc, "old", "old", pages))
    }

    @Test
    fun normalizedPointTurnsClockwiseAndMatchesPdfRotation() {
        val p = NormalizedInkPoint(0.1, 0.2)
        assertEquals(NormalizedInkPoint(0.8, 0.1), rotateNormalizedInkPoint(p, 1))
        assertEquals(NormalizedInkPoint(0.9, 0.8), rotateNormalizedInkPoint(p, 2))
        assertEquals(NormalizedInkPoint(0.2, 0.9), rotateNormalizedInkPoint(p, 3))
        assertEquals(p, rotateNormalizedInkPoint(p, 4))
    }

    @Test
    fun storeMigrationWritesNewIdThenClearsOldAndCanDropLastInk() {
        val oldDoc = OriginalInkDocument("old", listOf(stroke(1, 2, 0.1 to 0.2)))
        val store = TestOriginalInkStore(mapOf("old" to oldDoc))
        val pages = listOf(
            OriginalPagePlacement(sourceIndex = 2, quarterTurns = 0),
            OriginalPagePlacement(sourceIndex = 0),
        )
        assertTrue(migrateOriginalInkAfterPageEdit(store, "old", "new", pages))
        assertNull(store.docs["old"])
        assertEquals(0, assertNotNull(store.docs["new"]).strokes.single().pageIndex)
        assertEquals(NormalizedInkPoint(0.1, 0.2), store.docs["new"]?.strokes?.single()?.points?.single())

        // 唯一带笔迹的页被移除：新旧文件都不留空文档。
        val dropStore = TestOriginalInkStore(mapOf("old" to oldDoc))
        assertTrue(
            migrateOriginalInkAfterPageEdit(
                dropStore, "old", "new",
                listOf(OriginalPagePlacement(sourceIndex = 0)),
            ),
        )
        assertTrue(dropStore.docs.isEmpty())

        // 新 id 写失败时保留旧文件，不执行“先清旧”。
        val failing = TestOriginalInkStore(mapOf("old" to oldDoc)).also { it.failSave = true }
        assertFalse(migrateOriginalInkAfterPageEdit(failing, "old", "new", pages))
        assertNotNull(failing.docs["old"])
        assertNull(failing.docs["new"])
    }

    @Test
    fun deletingOriginalClearsItsInkFileButLeavesOtherOriginals() {
        val target = OriginalInkDocument("target", listOf(stroke(1, 0, 0.2 to 0.2)))
        val other = OriginalInkDocument("other", listOf(stroke(1, 0, 0.3 to 0.3)))
        val store = TestOriginalInkStore(mapOf("target" to target, "other" to other))
        purgeDeletedOriginalTraces("target", InMemoryScoreAnnotationSettings(), store)
        assertNull(store.docs["target"])
        assertEquals(other, store.docs["other"])
    }
}
