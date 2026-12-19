package com.guitarscore.app.omr

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.readBundledAsset
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.PageQuality
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.omr.OmrPageQuality
import com.guitarscore.core.semantic.IssueCodes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JVM 单测没有注册 Compose Graphics，仅需一个不触碰像素的 ImageBitmap 占位。 */
private class StubImageBitmap : ImageBitmap {
    override val width: Int = 1
    override val height: Int = 1
    override val colorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = false
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit
    override fun prepareToDraw() = Unit
}

class OmrSaveRaceTest {

    private fun model(): ProofreadingModel {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        val score = MusicXmlScoreParser().parse(
            bytes,
            com.guitarscore.contract.ScoreFormat.MUSICXML,
        )
        val page = com.guitarscore.contract.OmrPageResult(
            version = CONTRACT_VERSION,
            page_index = 0,
            score = score,
            recognized_notes = emptyList(),
            unparsed_symbols = emptyList(),
            quality = PageQuality(1.0, emptyList()),
            warnings = emptyList(),
            elapsed_ms = 0,
            engine_version = "test",
        )
        return ProofreadingModel(
            file = PickedRecognitionFile("page.png", byteArrayOf(1, 2, 3)),
            pageIndex = 0,
            pageCount = 1,
            decoded = DecodedPageImage(StubImageBitmap(), 1, 1, ByteArray(3)),
            proof = HomrProofreadingPage(page = page, fingeringMatches = emptyList()),
            issues = emptyList(),
            elapsedMs = 0,
            quality = OmrPageQuality.EMPTY,
        )
    }

    @Test
    fun finishSaveComparesScoreContentNotObjectIdentity() {
        val savedModel = model()
        val ready = OmrUiState.Ready("page.png", 0, 1, savedModel).copy(saving = true)

        val same = ready.finishSave(savedModel, "mx-1")
        assertEquals("mx-1", same.savedScoreId)
        assertFalse(same.saving)
        assertNull(same.saveError)

        // R-5：保存期间改谱又撤销回原内容，模型/乐谱对象不同但 Score 内容相同——应标已保存。
        val sameContentNewObject = savedModel.withScore(savedModel.score.copy())
        assertTrue(sameContentNewObject !== savedModel)
        val undone = ready.copy(model = sameContentNewObject).finishSave(savedModel, "mx-1")
        assertEquals("mx-1", undone.savedScoreId)
        assertFalse(undone.saving)
        assertNull(undone.saveError)

        // 保存期间内容真的改了：不能把新修改误标为已保存。
        val changed = savedModel.withScore(
            savedModel.score.copy(score_revision = savedModel.score.score_revision + 1),
        )
        val edited = ready.copy(model = changed).finishSave(savedModel, "mx-1")
        assertNull(edited.savedScoreId)
        assertFalse(edited.saving)
        assertNotNull(edited.saveError)
    }

    @Test
    fun finishSavedToPageCacheCountsAsSavedUntilARealEdit() {
        val savedModel = model()
        val ready = OmrUiState.Ready(
            "page.png", 0, 2, savedModel,
            saving = true,
            sourceOriginalId = "original-book",
        )

        val saved = ready.finishSavedToPageCache(savedModel)
        assertTrue(saved.savedToPageCache)
        assertNull(saved.savedScoreId, "整本还没到齐时，不该给出一个打不开的曲谱 id")
        assertFalse(saved.saving)
        assertNull(saved.saveError)
        assertFalse(saved.hasUnsavedChanges, "本页已进隐藏缓存，离开时不该再提示未保存")

        // 保存期间改了内容：旧版本已写盘，当前修改仍要算未保存、可再次保存。
        val changed = savedModel.withScore(
            savedModel.score.copy(score_revision = savedModel.score.score_revision + 1),
        )
        val raced = ready.copy(model = changed).finishSavedToPageCache(savedModel)
        assertFalse(raced.savedToPageCache)
        assertNotNull(raced.saveError)
        assertTrue(raced.hasUnsavedChanges)

        // 再改一笔会让「已保存到页缓存」失效，保存按钮应回来。
        val edited = saved.withEditedScore(changed.score)
        assertFalse(edited.savedToPageCache)
        assertTrue(edited.hasUnsavedChanges)

        // 整本到齐后走 finishSave，要同时清掉页缓存标记。
        val withBook = saved.copy(savedToPageCache = true).finishSave(savedModel, "mx-book-original-book")
        assertEquals("mx-book-original-book", withBook.savedScoreId)
        assertFalse(withBook.savedToPageCache)
        assertFalse(withBook.hasUnsavedChanges)
    }

    @Test
    fun queuedPageReopensFromTheSavedPageCacheInsteadOfTheOriginalRecognition() {
        val original = model()
        val queued = original.withoutDecoded()
        val decoded = DecodedPageImage(StubImageBitmap(), 1, 1, ByteArray(3))
        val savedEdit = original.score.copy(score_revision = original.score.score_revision + 1)

        val reopened = queued.withDecoded(decoded).withScore(savedEdit)
        assertEquals(savedEdit, reopened.score, "再次校对必须看到上次保存的修改，而不是队列里的旧稿")
    }

    @Test
    fun queuedResultKeepsProofButRebuildsTheDecodedPageOnOpen() {
        val original = model()
        val queued = original.withoutDecoded()
        assertTrue(queued.file === original.file)
        assertTrue(queued.proof === original.proof)
        assertTrue(queued.issues === original.issues)
        assertTrue(queued.quality === original.quality)

        val decoded = DecodedPageImage(StubImageBitmap(), 1, 1, ByteArray(3))
        val reopened = queued.withDecoded(decoded)
        assertTrue(reopened.decoded === decoded)
        assertTrue(reopened.proof === original.proof)
        assertEquals(original.pageIndex, reopened.pageIndex)
        assertEquals(original.pageCount, reopened.pageCount)
    }

    @Test
    fun cachedAdjacentPageUsesTheSavedScoreAndThatPagesQueueMetadata() {
        val original = model()
        val queuedForSecondPage = QueuedProofreading(
            file = original.file,
            pageIndex = 1,
            pageCount = 2,
            proof = original.proof.copy(page = original.proof.page.copy(page_index = 1)),
            issues = original.issues,
            elapsedMs = original.elapsedMs,
            quality = original.quality,
        )
        val decoded = DecodedPageImage(StubImageBitmap(), 1, 1, ByteArray(3))
        val savedScore = original.score.copy(score_revision = original.score.score_revision + 1)

        val restored = cachedProofreadingModel(
            file = original.file,
            pageIndex = 1,
            pageCount = 2,
            decoded = decoded,
            cachedScore = savedScore,
            queued = queuedForSecondPage,
        )

        assertEquals(savedScore, restored.score, "邻页应读取已保存的 rqp- 谱面，而不是队列里的旧识别稿")
        assertEquals(proofreadingIssues(savedScore), restored.issues, "问题应跟保存后的谱面重新算")
        assertEquals(1, restored.pageIndex)
        assertEquals(2, restored.pageCount)
        assertTrue(restored.decoded === decoded)
        assertEquals(queuedForSecondPage.quality, restored.quality)
        assertEquals(queuedForSecondPage.elapsedMs, restored.elapsedMs)
    }

    @Test
    fun cachedAdjacentPageWithoutAQueueResultStillOpensWithoutRecognition() {
        val original = model()
        val decoded = DecodedPageImage(StubImageBitmap(), 1, 1, ByteArray(3))
        val savedScore = original.score.copy(score_revision = original.score.score_revision + 1)

        val restored = cachedProofreadingModel(
            file = original.file,
            pageIndex = 2,
            pageCount = 3,
            decoded = decoded,
            cachedScore = savedScore,
            queued = null,
        )

        assertEquals(savedScore, restored.score)
        assertEquals(proofreadingIssues(savedScore), restored.issues)
        assertEquals(2, restored.pageIndex)
        assertEquals(3, restored.pageCount)
        assertEquals(original.file, restored.file)
        assertTrue(restored.proof.page.recognized_notes.isEmpty())
        assertTrue(restored.proof.page.warnings.isEmpty())
        assertNull(restored.autoRepair)

        // 队列对象若误配到别的页，宁可不用它的元数据，也不能把别页的页号/警告带过来。
        val wrongPageQueued = original.withoutDecoded().let {
            QueuedProofreading(it.file, 0, 1, it.proof, it.issues, it.elapsedMs, it.quality, it.autoRepair)
        }
        val safe = cachedProofreadingModel(
            file = original.file,
            pageIndex = 2,
            pageCount = 3,
            decoded = decoded,
            cachedScore = savedScore,
            queued = wrongPageQueued,
        )
        assertEquals(2, safe.pageIndex)
        assertEquals(savedScore, safe.score)
    }

    /**
     * R107：确认保留只对「当时那一版谱面」有效。问题被改好以后就从乐谱里消失，
     * 确认也要随之失效；再把同一个音拖回同样的错误，必须重新确认、重新挡保存。
     */
    @Test
    fun acknowledgementDoesNotOutliveTheIssueItAccepted() {
        val baseModel = model()
        val base = OmrUiState.Ready("page.png", 0, 1, baseModel)
        val note = baseModel.score.measures.flatMap { it.voices }.flatMap { it.events }
            .first { !it.is_rest }

        // 把这首曲子的首音改成明显与五线谱不符的 1 弦 19 品，得到一条真实交叉校验问题。
        val wrongScore = assertNotNull(
            ProofreadingEdits.applyManualFingering(baseModel.score, note.note_id, null, 1, null, 19),
        )
        val wrong = base.withEditedScore(wrongScore)
        val mismatch = assertNotNull(
            wrong.model.issues.firstOrNull { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH },
            "1 弦 19 品应与五线谱原音高不符",
        )
        val key = issueKey(mismatch)

        val acknowledged = wrong.copy(acknowledged = setOf(key))
        assertEquals(setOf(key), acknowledged.acknowledged, "先确认这一处")

        // 改回原音高：问题消失，确认不能继续留着。
        val fixed = acknowledged.withEditedScore(baseModel.score)
        assertTrue(fixed.acknowledged.isEmpty(), "问题已经改好，旧确认必须一起失效")

        // 再拖回同样的错误：这是修改后的新谱面，不能沿用之前的确认。
        val again = fixed.withEditedScore(wrongScore)
        assertTrue(again.model.issues.any { issueKey(it) == key }, "同一处错误确实重现")
        assertTrue(again.acknowledged.isEmpty(), "错误重现后必须重新确认，不能自动放行")

        // 被改好后再撤销/重做回到同一处错误，也不能偷带旧确认。
        val undoFromFixed = acknowledged.withEditedScore(baseModel.score).undoEdit()
        assertTrue(undoFromFixed.model.issues.any { issueKey(it) == key })
        assertTrue(undoFromFixed.acknowledged.isEmpty(), "撤销回到旧错误也要重新确认")
        val redoAfterUndo = acknowledged.undoEdit().redoEdit()
        assertTrue(redoAfterUndo.model.issues.any { issueKey(it) == key })
        assertTrue(redoAfterUndo.acknowledged.isEmpty(), "重做后出现的问题同样要重新确认")
    }

    @Test
    fun acknowledgementStaysWhileTheSameIssueIsStillPresent() {
        val baseModel = model()
        val base = OmrUiState.Ready("page.png", 0, 1, baseModel)
        val note = baseModel.score.measures.flatMap { it.voices }.flatMap { it.events }
            .first { !it.is_rest }
        val wrongScore = assertNotNull(
            ProofreadingEdits.applyManualFingering(baseModel.score, note.note_id, null, 1, null, 19),
        )
        val wrong = base.withEditedScore(wrongScore)
        val key = issueKey(
            assertNotNull(
                wrong.model.issues.firstOrNull { it.code == IssueCodes.STRING_FRET_PITCH_MISMATCH },
            ),
        )
        val acknowledged = wrong.copy(acknowledged = setOf(key))

        // 只改一个与这条音高矛盾无关的修订号：问题原样仍在，确认不应该被清掉。
        val editedElsewhere = acknowledged.model.score.copy(
            score_revision = acknowledged.model.score.score_revision + 1,
        )
        val after = acknowledged.withEditedScore(editedElsewhere)
        assertTrue(after.model.issues.any { issueKey(it) == key }, "原本的问题仍原样存在")
        assertEquals(setOf(key), after.acknowledged, "没被改动的已确认问题继续有效，不打扰用户")
    }
}
