package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.ui.edit.FingeringEditOptionView
import com.guitarscore.ui.edit.FingeringEditRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R49：指法编辑的「保存」——操作记录编解码、只记成功操作、重开重放得到同一份指法。
 *
 * 这里测的是外壳/保存这一层，不重复求解器的局部重算规则。
 */
class FingeringEditSaveTest {

    private fun loadHost(): ScoreEditHost {
        val entry = BundledLibrary.entries.first()
        val bytes = assertNotNull(
            readBundledAsset(BundledLibrary.assetPath(entry)),
            "随包资源缺失：${entry.id}",
        )
        return ScoreDocumentBuilder.buildEditHost(entry, bytes, AnnotationLevel.FULL)
    }

    private fun alternativeOf(host: ScoreEditHost): Pair<FingeringEditRow, FingeringEditOptionView> {
        for (row in host.rows()) {
            val alternative = host.optionsFor(row.noteId).firstOrNull { option ->
                option.isCurrent.not() &&
                    (option.stringNumber != row.stringNumber || option.fret != row.fret)
            }
            if (alternative != null) return row to alternative
        }
        error("内置曲目 ${host.entry.id} 上找不到换弦换品的第二种可行按法")
    }

    @Test
    fun edit_log_codec_round_trips_apply_lock_and_unlock() {
        val ops = listOf(
            FingeringEditOp.Apply("n1-0-1", 3, 4, 1),
            FingeringEditOp.Apply("n1-0-2", 6, 0, null),
            FingeringEditOp.Lock("n1-0-2"),
            FingeringEditOp.Unlock("n1-0-2"),
            FingeringEditOp.Apply("odd note id / with spaces", 2, 12, 4),
            FingeringEditOp.RightFinger("n1-0-1", "a"),
            FingeringEditOp.RightFinger("odd note id / with spaces", "i"),
        )
        val text = encodeFingeringEditLog(ops)
        assertTrue(text.startsWith(FINGERING_EDIT_LOG_FORMAT))
        assertEquals(ops, decodeFingeringEditLog(text))
    }

    @Test
    fun edit_log_empty_or_broken_text_is_ignored_not_crashed() {
        assertEquals(emptyList(), decodeFingeringEditLog(null))
        assertEquals(emptyList(), decodeFingeringEditLog(""))
        assertEquals(emptyList(), decodeFingeringEditLog("not a log"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nA !!! 1 2 3\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nA aWQ= 9 2 1\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nA aWQ= 2 2 5\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nA aWQ= 2 0 1\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nL aWQ= extra\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nX aWQ=\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nR aWQ= z\n"))
        assertEquals(emptyList(), decodeFingeringEditLog("GSF1\nR aWQ=\n"))
    }

    @Test
    fun right_hand_choice_is_recorded_undoable_and_replayed_on_reopen() {
        val first = loadHost()
        val row = first.rows().firstOrNull { it.rightFinger != null }
            ?: error("内置曲目应至少有一个带右手手指的音")
        val oldFinger = assertNotNull(row.rightFinger)
        val newFinger = listOf("p", "i", "m", "a").first { it != oldFinger }

        val applied = assertIs<FingeringEditResult.Applied>(
            first.applyRightFinger(row.noteId, newFinger),
        )
        assertFalse(applied.neighborsRecomputed, "点右手不应改弦品或重排左手")
        assertEquals(newFinger, first.rows().first { it.noteId == row.noteId }.rightFinger)
        assertTrue(first.rows().first { it.noteId == row.noteId }.isUserModified)
        assertEquals(FingeringEditOp.RightFinger(row.noteId, newFinger), first.editLog().last())

        assertIs<FingeringEditResult.Rejected>(first.applyRightFinger(row.noteId, newFinger))
        assertEquals(1, first.editLog().size, "同一个右手手指不能重复写操作日志")

        assertEquals(
            FingeringEditOp.RightFinger(row.noteId, newFinger),
            first.undoLastEdit(),
        )
        assertEquals(oldFinger, first.rows().first { it.noteId == row.noteId }.rightFinger)
        assertNotNull(first.redoLastEdit())
        assertEquals(newFinger, first.rows().first { it.noteId == row.noteId }.rightFinger)

        val saved = encodeFingeringEditLog(first.editLog())
        val decoded = decodeFingeringEditLog(saved)
        assertEquals(first.editLog(), decoded)
        val second = loadHost()
        assertEquals(decoded.size, second.restoreFingeringEditLog(decoded))
        assertEquals(first.rows(), second.rows(), "重开重放后右手手指与改动标记必须一致")
        assertEquals(newFinger, assertNotNull(second.assignmentFor(row.noteId)).right_finger)
        assertTrue(assertNotNull(second.assignmentFor(row.noteId)).user_modified)
        val exported = second.scoreForExport(metadataOverride = null)
            .measures.flatMap { it.voices }.flatMap { it.events }
            .first { it.note_id == row.noteId }
        assertEquals(newFinger, exported.right_finger, "单曲导出写回同一个右手字母")
    }

    @Test
    fun edit_log_records_only_successful_operations() {
        val host = loadHost()
        val (row, alternative) = alternativeOf(host)
        assertEquals(emptyList(), host.editLog())

        assertIs<FingeringEditResult.Applied>(
            host.applyFingering(
                noteId = row.noteId,
                stringNumber = alternative.stringNumber,
                fret = alternative.fret,
                leftFinger = alternative.leftFinger,
            ),
        )
        val afterApply = host.editLog()
        assertEquals(
            listOf(
                FingeringEditOp.Apply(
                    row.noteId,
                    alternative.stringNumber,
                    alternative.fret,
                    alternative.leftFinger,
                ),
            ),
            afterApply,
        )

        // 被拒的操作不进记录：1 弦空弦只发 E4，挑一个不是 E4 的音改上去必被拒。
        val other = host.rows().first { it.noteId != row.noteId && !it.isLocked && it.pitchName != "E4" }
        val rejected = host.applyFingering(other.noteId, 1, 0, null)
        assertIs<FingeringEditResult.Rejected>(rejected)
        assertEquals(afterApply, host.editLog(), "被拒的编辑不得写入保存记录")

        val locked = host.toggleLock(other.noteId)
        assertEquals(true, locked)
        assertEquals(FingeringEditOp.Lock(other.noteId), host.editLog().last())
        assertEquals(false, host.toggleLock(other.noteId))
        assertEquals(FingeringEditOp.Unlock(other.noteId), host.editLog().last())
        assertEquals(afterApply.size + 2, host.editLog().size)
    }

    @Test
    fun restore_replays_saved_log_into_a_fresh_host_and_gives_the_same_fingering() {
        val first = loadHost()
        val (row, alternative) = alternativeOf(first)
        assertIs<FingeringEditResult.Applied>(
            first.applyFingering(
                noteId = row.noteId,
                stringNumber = alternative.stringNumber,
                fret = alternative.fret,
                leftFinger = alternative.leftFinger,
            ),
        )
        val other = first.rows().first { it.noteId != row.noteId }
        assertEquals(true, first.toggleLock(other.noteId))
        val saved = encodeFingeringEditLog(first.editLog())
        val decoded = decodeFingeringEditLog(saved)
        assertEquals(first.editLog(), decoded)

        val second = loadHost()
        assertEquals(decoded.size, second.restoreFingeringEditLog(decoded))

        // 逐行对比：弦、品、左手、user_modified / 锁定标记都要与离开前一样。
        assertEquals(first.rows(), second.rows(), "重放后每一行的指法都要和保存前一致")
        assertEquals(first.userModifiedCount(), second.userModifiedCount())
        assertEquals(saved, encodeFingeringEditLog(second.editLog()))
        val restored = assertNotNull(second.assignmentFor(row.noteId))
        assertEquals(alternative.stringNumber, restored.string_id)
        assertEquals(alternative.fret, restored.fret)
        assertEquals(alternative.leftFinger, restored.left_finger)
        assertTrue(restored.user_modified)
    }

    @Test
    fun restore_skips_stale_or_impossible_ops_without_dropping_the_rest() {
        val first = loadHost()
        val (row, alternative) = alternativeOf(first)
        val stale = listOf(
            FingeringEditOp.Apply("no-such-note", 2, 2, 1),
            FingeringEditOp.Apply(row.noteId, alternative.stringNumber, alternative.fret, alternative.leftFinger),
            FingeringEditOp.Unlock("no-such-note"),
        )
        val second = loadHost()
        assertEquals(1, second.restoreFingeringEditLog(stale))
        assertEquals(
            listOf(
                FingeringEditOp.Apply(
                    row.noteId,
                    alternative.stringNumber,
                    alternative.fret,
                    alternative.leftFinger,
                ),
            ),
            second.editLog(),
            "无效操作跳过，有效的那一次仍重放；记录只留下真正生效的",
        )
        assertTrue(assertNotNull(second.assignmentFor(row.noteId)).user_modified)
    }

    @Test
    fun reset_restores_the_auto_fingering_and_clears_all_saved_effects() {
        val edited = loadHost()
        val pristine = loadHost()
        val (row, alternative) = alternativeOf(edited)
        assertIs<FingeringEditResult.Applied>(
            edited.applyFingering(
                noteId = row.noteId,
                stringNumber = alternative.stringNumber,
                fret = alternative.fret,
                leftFinger = alternative.leftFinger,
            ),
        )
        val other = edited.rows().first { it.noteId != row.noteId }
        assertEquals(true, edited.toggleLock(other.noteId))
        assertTrue(edited.editLog().isNotEmpty())
        assertTrue(edited.userModifiedCount() > 0)

        assertTrue(edited.resetFingeringEdits())

        // 改过的按法、显式固定、操作记录都不在了；逐行回到一份新开的自动指法。
        assertEquals(emptyList(), edited.editLog(), "恢复后不应再留下可保存或会重放的旧操作")
        assertEquals(0, edited.userModifiedCount())
        assertEquals(pristine.rows(), edited.rows(), "恢复后每个音的弦、品、手指与标记都要回到自动解")
        assertFalse(edited.isLocked(other.noteId), "手动固定也要被清掉")
        assertEquals(pristine.document.pageCount, edited.document.pageCount)

        // 不是「恢复后会话坏掉」：仍能继续改下一处，并从空记录重新开始。
        val (rowAgain, alternativeAgain) = alternativeOf(edited)
        assertIs<FingeringEditResult.Applied>(
            edited.applyFingering(
                noteId = rowAgain.noteId,
                stringNumber = alternativeAgain.stringNumber,
                fret = alternativeAgain.fret,
                leftFinger = alternativeAgain.leftFinger,
            ),
        )
        assertEquals(1, edited.editLog().size)
        assertTrue(edited.userModifiedCount() > 0)
    }

    @Test
    fun fingering_log_is_stored_per_score_and_can_be_cleared() {
        val settings = InMemoryScoreAnnotationSettings()
        assertNull(settings.loadFingeringEditLog("score-a"))
        val text = encodeFingeringEditLog(listOf(FingeringEditOp.Lock("n1-0-1")))
        assertTrue(settings.saveFingeringEditLog("score-a", text))
        assertTrue(settings.saveFingeringEditLog("score-b", "GSF1\n"))
        assertEquals(text, settings.loadFingeringEditLog("score-a"))
        assertEquals("GSF1\n", settings.loadFingeringEditLog("score-b"))
        assertTrue(settings.saveFingeringEditLog("score-a", null))
        assertNull(settings.loadFingeringEditLog("score-a"))
        assertEquals("GSF1\n", settings.loadFingeringEditLog("score-b"), "清一首不影响另一首")
    }
}
