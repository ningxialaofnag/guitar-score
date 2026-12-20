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
import kotlin.test.assertNull

/** JVM 单测没有注册 Compose Graphics，仅需一个不触碰像素的 ImageBitmap 占位。 */
private class HeadingStubImageBitmap : ImageBitmap {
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

class ProofreadingHeadingTest {
    private fun readyModel(): ProofreadingModel {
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
            decoded = DecodedPageImage(HeadingStubImageBitmap(), 1, 1, ByteArray(3)),
            proof = HomrProofreadingPage(page = page, fingeringMatches = emptyList()),
            issues = emptyList(),
            elapsedMs = 0,
            quality = OmrPageQuality.EMPTY,
        )
    }

    @Test
    fun headingFollowsTheActualRecognitionStage() {
        val decoded = DecodedPageImage(HeadingStubImageBitmap(), 1, 1, ByteArray(3))
        val gate = OmrUiState.QualityGate(
            fileName = "page.png",
            pageIndex = 0,
            pageCount = 1,
            inspection = PageInspection(
                file = PickedRecognitionFile("page.png", byteArrayOf(1, 2, 3)),
                pageIndex = 0,
                pageCount = 1,
                decoded = decoded,
                quality = OmrPageQuality.EMPTY,
            ),
        )
        assertEquals("识别前检查", proofreadingScreenTitle(gate))
        assertEquals(
            "正在识别",
            proofreadingScreenTitle(OmrUiState.Running("page.png", 0, 1, "分割谱表与符号")),
        )
        assertEquals(
            "正在载入校对页",
            proofreadingScreenTitle(OmrUiState.Running("page.png", 0, 1, "正在载入校对页…")),
        )
        assertEquals(
            "识别失败",
            proofreadingScreenTitle(OmrUiState.Failed("page.png", 0, 1, "未检测到五线谱")),
        )
        assertEquals(
            "校对乐谱",
            proofreadingScreenTitle(OmrUiState.Ready("page.png", 0, 1, readyModel())),
        )
    }

    @Test
    fun saveFailureShowsItsReasonOnTheReadyPageAndNowhereElse() {
        val ready = OmrUiState.Ready("page.png", 0, 1, readyModel())
        assertNull(proofreadingSaveError(ready), "普通校对页不应出现保存失败回执")
        assertEquals(
            "无法保存这一页的校对结果",
            proofreadingSaveError(ready.copy(saveError = "无法保存这一页的校对结果")),
        )
        assertEquals(
            "没有生成可打开的指法谱，请重试",
            proofreadingSaveError(ready.copy(saveError = "保存失败：没有生成可打开的指法谱，请重试")),
            "回执标题已写保存失败，不再重复前缀",
        )
        assertNull(
            proofreadingSaveError(ready.copy(saving = true, saveError = "无法保存这一页的校对结果")),
            "重试保存进行中不继续显示旧失败回执",
        )
        assertNull(
            proofreadingSaveError(OmrUiState.Running("page.png", 0, 1, "正在识别")),
            "非 Ready 状态不属于校对页保存回执",
        )
    }
}
