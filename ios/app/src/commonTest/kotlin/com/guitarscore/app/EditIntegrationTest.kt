package com.guitarscore.app

import com.guitarscore.app.annotation.buildDemoStroke
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.ui.edit.FingeringEditOptionView
import com.guitarscore.ui.edit.FingeringEditRow
import com.guitarscore.ui.scoreNoteHitOnPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * T-0305 集成（iPad 外壳）：指法编辑真的接进了看谱页，而不是只存在于 `:ui:preview`。
 *
 * 这里测的是**外壳装配**，不是重复 `core/fingering` 的单元测试：
 * - 内置曲目能建出编辑会话与行投影；
 * - 改指法后 `user_modified` + 新的 `FingeringResult` 会重建整页/演奏模式排版与 cursor 映射；
 * - 整段重算不覆盖用户改过的音；解锁后求解器能把它改回（非空洞证据）；
 * - `--edit` / `--edit-demo` 解析，以及编辑不会破坏原有装载/播放/批注/演奏装配。
 */
class EditIntegrationTest {

    private data class Alternative(
        val row: FingeringEditRow,
        val option: FingeringEditOptionView,
    )

    private fun entry() = BundledLibrary.entries.first()

    private fun loadHost(entry: LibraryEntry = entry()): ScoreEditHost {
        val bytes = assertNotNull(
            readBundledAsset(BundledLibrary.assetPath(entry)),
            "随包资源缺失：${entry.id}",
        )
        // 这里验证的是改指法后的字形内容，固定用全标层级（默认产品层级是 PERFORMANCE）。
        return ScoreDocumentBuilder.buildEditHost(entry, bytes, AnnotationLevel.FULL)
    }

    /** 找第一个「换弦换品」的替代按法：只改手指不足以证明页面真的重排了。 */
    private fun findAlternative(host: ScoreEditHost): Alternative {
        for (row in host.rows()) {
            val alternative = host.optionsFor(row.noteId).firstOrNull { option ->
                option.isCurrent.not() &&
                    (option.stringNumber != row.stringNumber || option.fret != row.fret)
            }
            if (alternative != null) return Alternative(row, alternative)
        }
        error("内置曲目 ${host.entry.id} 上找不到换弦换品的第二种可行按法")
    }

    /** R102：撤销/重做必须还原整份分配状态，不只比较被选中的一个音。 */
    private fun fingeringSnapshot(host: ScoreEditHost): Map<String, List<Any?>> =
        host.rows().associate { row ->
            row.noteId to listOf(
                row.stringNumber,
                row.fret,
                row.leftFinger,
                row.isUserModified,
                row.isLocked,
            )
        }

    @Test
    fun bundled_score_can_enter_edit_session_and_has_rows() {
        val host = loadHost()

        assertTrue(host.canEdit, "内置曲目必须能建出 FingeringEditSession")
        val rows = host.rows()
        assertTrue(rows.isNotEmpty(), "编辑面板不能没有可编辑音")
        assertEquals(rows.size, rows.map { it.noteId }.toSet().size, "note_id 不得重复")
        assertTrue(rows.all { it.pitchName.isNotBlank() }, "每行都要有可核对的音名")
        // 行来自真实结果：至少一个音有 assignment。
        assertNotNull(host.assignmentFor(rows.first().noteId))
    }

    @Test
    fun applying_alternative_rebuilds_layout_and_survives_reSolveAll() {
        val host = loadHost()
        val alternative = findAlternative(host)
        val noteId = alternative.row.noteId
        val beforeDocument = host.document
        val beforeAssignment = assertNotNull(host.assignmentFor(noteId))

        val outcome = host.applyFingering(
            noteId = noteId,
            stringNumber = alternative.option.stringNumber,
            fret = alternative.option.fret,
            leftFinger = alternative.option.leftFinger,
        )
        assertIs<FingeringEditResult.Applied>(outcome, "optionsFor 给出的按法必须能应用")

        // ① 数据面：逐字段是用户选的值，且标记 user_modified / 生效锁。
        val after = assertNotNull(host.assignmentFor(noteId))
        assertEquals(alternative.option.stringNumber, after.string_id)
        assertEquals(alternative.option.fret, after.fret)
        assertEquals(alternative.option.leftFinger, after.left_finger)
        assertTrue(after.user_modified, "用户改过的音必须标 user_modified")
        assertTrue(host.isLocked(noteId), "user_modified 必须构成隐式锁")
        assertNotEquals(beforeAssignment, after)

        val newRow = host.rows().first { it.noteId == noteId }
        assertEquals(alternative.option.stringNumber, newRow.stringNumber)
        assertEquals(alternative.option.fret, newRow.fret)
        assertEquals(alternative.option.leftFinger, newRow.leftFinger)
        assertTrue(newRow.isUserModified)
        assertTrue(newRow.isLocked)

        // ② 排版面：整页、演奏模式、cursor 映射都是新对象（不留旧排版引用）。
        val afterDocument = host.document
        assertNotSame(beforeDocument.layout, afterDocument.layout, "整页排版必须重建")
        assertNotSame(
            beforeDocument.performance.layout,
            afterDocument.performance.layout,
            "演奏模式排版必须跟着重建",
        )
        assertNotSame(beforeDocument.cursorPages, afterDocument.cursorPages, "cursor 页映射必须重建")
        assertNotSame(beforeDocument.cursorSystems, afterDocument.cursorSystems, "cursor 行映射必须重建")
        assertTrue(afterDocument.layout.pages.isNotEmpty())
        assertEquals(
            afterDocument.performance.rowCount,
            afterDocument.performance.rowTimings.size,
            "演奏模式行时间必须与新排版一致",
        )
        assertEquals(afterDocument.timelineEventCount, afterDocument.cursorPages.size)
        assertEquals(afterDocument.timelineEventCount, afterDocument.cursorSystems.size)

        // ③ 页面真的用了新指法：找到该事件在六线谱上的品/指字形。
        val glyphs = afterDocument.layout.pages
            .flatMap { it.systems }
            .flatMap { it.glyphs }
            .filter { it.event_linear_index == after.linear_index }
        assertTrue(
            glyphs.any { it.kind == "fret_number" && it.text == alternative.option.fret.toString() },
            "新排版里该事件必须显示新的品位 ${alternative.option.fret}",
        )
        if (alternative.option.leftFinger == null) {
            assertFalse(
                glyphs.any { it.kind == "left_finger" },
                "空弦不应再显示左手手指",
            )
        } else {
            assertTrue(
                glyphs.any {
                    it.kind == "left_finger" && it.text == alternative.option.leftFinger.toString()
                },
                "新排版里该事件必须显示新的左手手指 ${alternative.option.leftFinger}",
            )
        }

        // ④ 整段重算后逐字段保持修改值（冻结段原样保留）。
        host.reSolveAll()
        val afterResolve = assertNotNull(host.assignmentFor(noteId))
        assertEquals(after, afterResolve, "reSolveAll 不得覆盖用户改过的音（逐字段）")
        assertTrue(host.isLocked(noteId))
        assertTrue(afterResolve.user_modified)
    }

    @Test
    fun rejected_edit_returns_stable_code_and_leaves_state_untouched() {
        val host = loadHost()
        // 1 弦空弦发 E4；挑一个不是 E4 的音，改上去必定 WRONG_PITCH。
        val row = host.rows().first { it.pitchName != "E4" }
        val beforeDocument = host.document
        val beforeAssignment = assertNotNull(host.assignmentFor(row.noteId))

        val outcome = host.applyFingering(
            noteId = row.noteId,
            stringNumber = 1,
            fret = 0,
            leftFinger = null,
        )
        val rejected = assertIs<FingeringEditResult.Rejected>(outcome)
        assertEquals("WRONG_PITCH", rejected.code, "拒绝码必须是稳定标识，不能靠解析消息")
        assertTrue(rejected.message.isNotBlank(), "拒绝时必须有给人看的原因")
        assertSame(beforeDocument, host.document, "被拒的编辑不得替换派生排版")
        assertEquals(beforeAssignment, host.assignmentFor(row.noteId), "被拒的编辑不得改会话状态")
    }

    @Test
    fun unlock_lets_reSolve_change_the_note_back_non_vacuously() {
        val host = loadHost()
        val alternative = findAlternative(host)
        val noteId = alternative.row.noteId

        assertIs<FingeringEditResult.Applied>(
            host.applyFingering(
                noteId = noteId,
                stringNumber = alternative.option.stringNumber,
                fret = alternative.option.fret,
                leftFinger = alternative.option.leftFinger,
            ),
        )
        val pinned = assertNotNull(host.assignmentFor(noteId))
        assertTrue(host.isLocked(noteId))

        assertEquals(false, host.toggleLock(noteId), "已锁定的音点一次应变成未锁")
        assertFalse(host.isLocked(noteId), "解锁后不得再算作锁定")
        assertFalse(assertNotNull(host.assignmentFor(noteId)).user_modified, "解锁必须清掉 user_modified")

        host.reSolveAll()
        val reSolved = assertNotNull(host.assignmentFor(noteId))
        // 非空洞证据：求解器必须能把刚才手工固定的指法改掉，否则「锁定生效」无从谈起。
        assertNotEquals(
            Triple(pinned.string_id, pinned.fret, pinned.left_finger),
            Triple(reSolved.string_id, reSolved.fret, reSolved.left_finger),
            "解锁后整段重算必须能改掉这个音（否则锁定断言是空洞的）",
        )
        assertFalse(reSolved.user_modified)
    }

    @Test
    fun edit_and_demo_launch_flags_parse_without_breaking_existing_arguments() {
        val id = entry().id

        assertTrue(LaunchArguments.parseEdit(listOf("--open", id, "--edit")))
        assertFalse(LaunchArguments.parseEdit(listOf("--open", id)))
        assertFalse(LaunchArguments.parseEdit(emptyList()))

        assertTrue(LaunchArguments.parseEditDemo(listOf("--open", id, "--edit-demo")))
        assertFalse(LaunchArguments.parseEditDemo(listOf("--open", id, "--edit")))
        assertFalse(LaunchArguments.parseEditDemo(emptyList()))

        // 未知参数不改变已有解析结果，也不抛异常。
        assertEquals(id, LaunchArguments.parseOpenScoreId(listOf("--unknown", "--edit", "--open", id)))
        assertTrue(LaunchArguments.parseEdit(listOf("--unknown", "--edit")))
        assertTrue(LaunchArguments.parsePerformance(listOf("--edit", "--performance")))
        assertTrue(LaunchArguments.parseAnnotation(listOf("--edit", "--annotation")))
        assertTrue(LaunchArguments.parseAutoplay(listOf("--edit", "--autoplay")))
        assertNull(LaunchArguments.parseZoom(listOf("--edit", "--zoom", "nope")))
    }

    @Test
    fun editing_keeps_existing_load_playback_annotation_and_performance_assembly() {
        val host = loadHost()
        val before = host.document
        // 编辑之前原有装配都能用：批注锚点、演奏会话。
        assertNotNull(buildDemoStroke(before.layout), "批注演示笔画必须能从排版找到锚点")
        assertEquals(before.performance.rowCount, before.performance.newSession().row_count)

        val alternative = findAlternative(host)
        assertIs<FingeringEditResult.Applied>(
            host.applyFingering(
                noteId = alternative.row.noteId,
                stringNumber = alternative.option.stringNumber,
                fret = alternative.option.fret,
                leftFinger = alternative.option.leftFinger,
            ),
        )
        val after = host.document

        // 播放表按时间轴派生，与指法无关：复用同一个实例，外壳据此不重合成音频/不打断播放。
        assertSame(before.playback, after.playback, "改指法不应换播放表（否则播放会被重建）")
        assertEquals(before.entry, after.entry)
        assertEquals(before.measureCount, after.measureCount)
        assertEquals(before.timelineEventCount, after.timelineEventCount)
        assertEquals(before.noteCount, after.noteCount)

        // 批注与演奏模式仍能基于新排版建立。
        assertNotNull(buildDemoStroke(after.layout), "编辑后批注仍能锚到新排版")
        val performanceSession = after.performance.newSession()
        assertEquals(after.performance.rowCount, performanceSession.row_count)
        assertEquals(after.performance.rowCount, after.performance.layout.pages.size)
        assertTrue(after.cursorPages.all { it in 0 until after.pageCount })
        assertTrue(after.cursorSystems.all { it in 0 until after.systemCount })
    }

    @Test
    fun scoreTapLookupOnlyResolvesEditableEventsAndEveryRowHasAHittableNotehead() {
        val host = loadHost()
        val rows = host.rows()
        val editableIds = rows.map { it.noteId }.toSet()
        val timeline = host.practiceTimeline()
        var editableEvents = 0
        for (event in timeline.events) {
            val resolved = host.editableNoteIdAtLinearIndex(event.linear_index)
            assertEquals(
                event.note_id.takeIf { it in editableIds },
                resolved,
                "第 ${event.linear_index} 个展开事件只有在可编辑集合里时才应可被点谱选中",
            )
            if (resolved != null) editableEvents++
        }
        assertTrue(editableEvents >= rows.size, "至少每个可编辑音的一次出现应能查到")
        assertNull(host.editableNoteIdAtLinearIndex(-1))
        assertNull(host.editableNoteIdAtLinearIndex(timeline.events.size))

        for (row in rows) {
            val indices = host.linearIndicesForNote(row.noteId)
            assertTrue(indices.isNotEmpty(), "每个可编辑音都必须能拿到线性序号以高亮所点字形")
            assertTrue(indices.all { host.editableNoteIdAtLinearIndex(it) == row.noteId })

            var hitNoteId: String? = null
            for (page in host.document.layout.pages) {
                for (system in page.systems) {
                    for (glyph in system.glyphs) {
                        if (glyph.kind != "notehead" || glyph.event_linear_index !in indices) continue
                        val hit = scoreNoteHitOnPage(
                            page,
                            glyph.x + glyph.width / 2.0,
                            glyph.y + glyph.height / 2.0,
                            20.0,
                        )
                        if (hit != null) {
                            hitNoteId = host.editableNoteIdAtLinearIndex(hit.eventLinearIndex)
                            if (hitNoteId != null) break
                        }
                    }
                    if (hitNoteId != null) break
                }
                if (hitNoteId != null) break
            }
            assertEquals(row.noteId, hitNoteId, "每个可编辑音的音符头都应能被点中并回到同一行")
        }

        assertEquals(emptySet(), host.linearIndicesForNote("不存在这个音"))
    }

    @Test
    fun undoRedoRestoresApplyAndLockWithWholeAssignmentState() {
        val host = loadHost()
        val alternative = findAlternative(host)
        val noteId = alternative.row.noteId
        val initial = fingeringSnapshot(host)
        assertFalse(host.canUndo(), "刚打开还没有改动，不应能撤销")
        assertNull(host.undoLastEdit(), "没有历史时撤销应原样返回 null")

        assertIs<FingeringEditResult.Applied>(
            host.applyFingering(
                noteId = noteId,
                stringNumber = alternative.option.stringNumber,
                fret = alternative.option.fret,
                leftFinger = alternative.option.leftFinger,
            ),
        )
        val afterApply = fingeringSnapshot(host)
        assertNotEquals(initial, afterApply)
        assertTrue(host.canUndo())
        assertFalse(host.canRedo())
        assertTrue(host.isLocked(noteId), "改过的音立即可撤销，同时仍是锁定状态")

        val undoneApply = host.undoLastEdit()
        assertIs<FingeringEditOp.Apply>(undoneApply, "第一次撤销返还刚才的改指法")
        assertEquals(noteId, undoneApply.noteId)
        assertEquals(initial, fingeringSnapshot(host), "撤销改指法必须连同邻音一起回到改前")
        assertFalse(host.canUndo())
        assertTrue(host.canRedo())

        val redoneApply = host.redoLastEdit()
        assertEquals(undoneApply, redoneApply)
        assertEquals(afterApply, fingeringSnapshot(host), "重做必须回到改后的整份指法")
        assertTrue(host.canUndo())
        assertFalse(host.canRedo())

        assertEquals(false, host.toggleLock(noteId), "已改过的音是生效锁，点一次取消固定")
        val afterUnlock = fingeringSnapshot(host)
        assertFalse(host.isLocked(noteId))
        assertTrue(host.canUndo(), "取消固定也是一次可撤销的修改")

        assertIs<FingeringEditOp.Unlock>(host.undoLastEdit(), "第二次撤销返还取消固定")
        assertEquals(afterApply, fingeringSnapshot(host), "只撤销固定，不把弦品指法一起改掉")
        assertTrue(host.canRedo())
        assertIs<FingeringEditOp.Apply>(host.undoLastEdit())
        assertEquals(initial, fingeringSnapshot(host))
        assertTrue(host.canRedo())
        assertNull(host.undoLastEdit(), "已经没有更早的修改可撤销")
    }

    @Test
    fun newEditClearsRedoBranchAndSavedLogStillReplaysAsUndoable() {
        val source = loadHost()
        val alternative = findAlternative(source)
        val noteId = alternative.row.noteId
        val initial = fingeringSnapshot(source)
        assertIs<FingeringEditResult.Applied>(
            source.applyFingering(
                noteId = noteId,
                stringNumber = alternative.option.stringNumber,
                fret = alternative.option.fret,
                leftFinger = alternative.option.leftFinger,
            ),
        )
        val applied = fingeringSnapshot(source)
        val savedOps = source.editLog()
        assertTrue(source.undoLastEdit() != null)
        assertTrue(source.canRedo())

        // 撤销之后又做了一次新修改：旧重做分支作废，不能把两条历史混在一起。
        assertNotNull(source.toggleLock(noteId))
        assertTrue(source.canUndo())
        assertFalse(source.canRedo(), "产生新修改后应清掉旧的重做分支")
        assertNull(source.redoLastEdit())
        assertNotEquals(initial, fingeringSnapshot(source))

        // 保存记录重放到一份新会话仍是同一个状态，而且打开后也能撤销和重做。
        val restored = loadHost()
        assertEquals(savedOps.size, restored.restoreFingeringEditLog(savedOps))
        assertEquals(applied, fingeringSnapshot(restored))
        assertTrue(restored.canUndo(), "已保存的修改应可撤销（撤销后变成未保存）")
        assertFalse(restored.canRedo())
        assertNotNull(restored.undoLastEdit())
        assertEquals(initial, fingeringSnapshot(restored))
        assertFalse(restored.canUndo())
        assertTrue(restored.canRedo())
        assertNotNull(restored.redoLastEdit())
        assertEquals(applied, fingeringSnapshot(restored))

        // 保存提交当前历史时应明确清掉不再有效的重做分支。
        assertNotNull(restored.undoLastEdit())
        assertTrue(restored.canRedo())
        restored.discardRedoHistory()
        assertFalse(restored.canRedo())
        assertNull(restored.redoLastEdit())
        assertEquals(initial, fingeringSnapshot(restored))
    }

    @Test
    fun enteringEditPicksVisiblePageAndRememberedNoteOnlyOnThatPage() {
        val host = loadHost()
        val rows = host.rows()
        assertTrue(rows.size >= 4, "需要至少四个可编辑音来验证跨页选择")
        val firstPageEnd = rows.size / 2
        val pageByNote = rows.withIndex().associate {
            it.value.noteId to if (it.index < firstPageEnd) 0 else 1
        }
        val pageOf: (String) -> Int? = { pageByNote[it] }

        assertEquals(
            rows.first().noteId,
            editSelectionForPage(rows, rememberedNoteId = null, currentPage = 0, pageOf = pageOf),
            "第 1 页进入编辑应选本页第一个音，而不是碰巧的全曲第一项",
        )
        assertEquals(
            rows[firstPageEnd].noteId,
            editSelectionForPage(rows, rememberedNoteId = null, currentPage = 1, pageOf = pageOf),
            "从第 2 页进入编辑应选第 2 页第一个音",
        )
        assertEquals(
            rows[firstPageEnd + 1].noteId,
            editSelectionForPage(rows, rows[firstPageEnd + 1].noteId, currentPage = 1, pageOf = pageOf),
            "上次选过的音若仍在当前页，应保留它",
        )
        assertEquals(
            rows.first().noteId,
            editSelectionForPage(rows, rows[firstPageEnd + 1].noteId, currentPage = 0, pageOf = pageOf),
            "上次选过的音在别的页时不能把它硬拉过来，应改选本页第一个音",
        )
        assertEquals(
            rows.first().noteId,
            editSelectionForPage(rows, rememberedNoteId = null, currentPage = 99, pageOf = pageOf),
            "当前页没有可编辑音时回落到全曲第一个，不能空选",
        )
        assertNull(editSelectionForPage(emptyList(), null, 0, pageOf = pageOf))

        val last = rows.last()
        val linear = assertNotNull(host.preferredLinearIndexForNote(last.noteId))
        assertEquals(host.linearIndicesForNote(last.noteId).minOrNull(), linear)
        assertEquals(host.document.cursorPageOf(linear), host.pageForNote(last.noteId))
        assertNull(host.pageForNote("不存在这个音"))
    }
}
