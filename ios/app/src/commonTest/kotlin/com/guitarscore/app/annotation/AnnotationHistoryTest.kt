package com.guitarscore.app.annotation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R62：撤销 / 重做只认本次批注会话真实做过的编辑。打开旧批注时历史为空，不能退回
 * 删掉已保存的最后一笔；撤销后可重做，一旦有新编辑就丢掉重做分支。
 */
class AnnotationHistoryTest {
    private fun doc(vararg ids: Long): AnnotationDocument =
        AnnotationDocument(
            scoreId = "r62",
            strokes = ids.map { id ->
                AnnotationStroke(
                    id = id,
                    anchor = AnnotationAnchor(0, 0, "s0-g0", "notehead", 1),
                    points = listOf(AnnotationOffset(0.0, 0.0)),
                )
            },
        )

    @Test
    fun empty_session_history_never_deletes_existing_strokes() {
        val existing = doc(1, 2)
        val history = AnnotationHistory()

        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertNull(history.undo(existing))
        assertNull(history.redo(existing))
    }

    @Test
    fun undo_after_a_new_stroke_can_redo_that_stroke() {
        val before = doc()
        val after = doc(1)
        val recorded = AnnotationHistory().record(before)

        val undone = checkNotNull(recorded.undo(after))
        assertEquals(before, undone.document)
        assertFalse(undone.history.canUndo)
        assertTrue(undone.history.canRedo)

        val redone = checkNotNull(undone.history.redo(undone.document))
        assertEquals(after, redone.document)
        assertTrue(redone.history.canUndo)
        assertFalse(redone.history.canRedo)
    }

    @Test
    fun undo_after_erase_can_redo_back_to_the_erased_state() {
        val both = doc(1, 2)
        val erased = doc(2)
        val recorded = AnnotationHistory().record(both)

        val undone = checkNotNull(recorded.undo(erased))
        assertEquals(both, undone.document)
        val redone = checkNotNull(undone.history.redo(both))
        assertEquals(erased, redone.document)
    }

    @Test
    fun a_new_edit_after_undo_drops_the_redo_branch() {
        val empty = doc()
        val first = doc(1)
        val firstHistory = AnnotationHistory().record(empty)
        val undone = checkNotNull(firstHistory.undo(first))
        assertTrue(undone.history.canRedo)

        val branched = undone.history.record(undone.document)
        assertFalse(branched.canRedo)
        assertTrue(branched.canUndo)
        val editedAfterUndo = doc(2)
        val afterBranched = checkNotNull(branched.undo(editedAfterUndo))
        assertEquals(empty, afterBranched.document)
        assertFalse(afterBranched.history.canUndo)
    }

    @Test
    fun history_keeps_only_the_last_64_snapshots() {
        val snapshots = (0..69).map { doc(*LongArray(it) { id -> (id + 1).toLong() }) }.toList()
        var history = AnnotationHistory()
        for (snapshot in snapshots) history = history.record(snapshot)

        assertEquals(AnnotationHistory.LIMIT, history.undo.size)
        assertEquals(snapshots[6], history.undo.first())
        assertEquals(snapshots.last(), history.undo.last())

        var current = doc(70)
        var lastUndone: AnnotationDocument? = null
        repeat(AnnotationHistory.LIMIT) {
            val step = checkNotNull(history.undo(current))
            history = step.history
            current = step.document
            lastUndone = step.document
        }
        assertEquals(snapshots[6], lastUndone)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
    }
}
