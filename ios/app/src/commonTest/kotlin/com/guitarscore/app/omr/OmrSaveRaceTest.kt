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
}
