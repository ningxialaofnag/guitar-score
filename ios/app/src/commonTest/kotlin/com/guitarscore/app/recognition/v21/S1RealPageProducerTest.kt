package com.guitarscore.app.recognition.v21

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.guitarscore.app.omr.DecodedPageImage
import com.guitarscore.app.omr.PageInspection
import com.guitarscore.app.omr.PageQualityReport
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.PreprocessConfig
import com.guitarscore.core.recognition.preprocess.S1PagePreprocessor
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JVM 单测没有注册 Compose Graphics，仅需一个不触碰像素的 ImageBitmap 占位。 */
private class S1TestImageBitmap : ImageBitmap {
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

class S1RealPageProducerTest {
    private val photoBytes = "original-image-file-bytes".encodeToByteArray()

    private fun inspection(
        name: String,
        bytes: ByteArray,
        width: Int,
        height: Int,
        rgb: ByteArray,
        pageIndex: Int = 0,
        pageCount: Int = 1,
    ): PageInspection = PageInspection(
        file = PickedRecognitionFile(name, bytes),
        pageIndex = pageIndex,
        pageCount = pageCount,
        decoded = DecodedPageImage(S1TestImageBitmap(), width, height, rgb),
        quality = PageQualityReport.EMPTY,
    )

    private fun blankRgb(width: Int, height: Int, value: Int = 255): ByteArray =
        ByteArray(width * height * 3) { value.toByte() }

    private fun ByteArray.setRgb(width: Int, x: Int, y: Int, value: Int) {
        val at = (y * width + x) * 3
        this[at] = value.toByte()
        this[at + 1] = value.toByte()
        this[at + 2] = value.toByte()
    }

    /** 五条谱线；slope 非零时画小角度斜线，用来暴露 S1 内存 Double 超过六位小数的真实情况。 */
    private fun drawStaff(
        rgb: ByteArray,
        width: Int,
        top: Int,
        spacing: Int,
        slope: Double = 0.0,
        ink: Int = 0,
    ) {
        val cx = width / 2.0
        for (k in 0 until 5) {
            val base = top + k * spacing
            for (x in 100..1100) {
                val cy = (base + slope * (x - cx)).roundToInt()
                rgb.setRgb(width, x, cy - 1, ink)
                rgb.setRgb(width, x, cy, ink)
            }
        }
    }

    private fun straightTwoStaffRgb(): ByteArray {
        val rgb = blankRgb(1200, 1600)
        drawStaff(rgb, 1200, top = 260, spacing = 16)
        drawStaff(rgb, 1200, top = 900, spacing = 16)
        return rgb
    }

    private fun skewedStaffRgb(): ByteArray {
        val rgb = blankRgb(1200, 1600)
        drawStaff(rgb, 1200, top = 260, spacing = 16, slope = tan(0.4 * PI / 180.0))
        return rgb
    }

    private fun referenceGray(width: Int, height: Int, rgb: ByteArray): GrayPage {
        val out = ByteArray(width * height)
        var s = 0
        for (d in out.indices) {
            val r = rgb[s].toInt() and 255
            val g = rgb[s + 1].toInt() and 255
            val b = rgb[s + 2].toInt() and 255
            out[d] = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255).toByte()
            s += 3
        }
        return GrayPage(width, height, out)
    }

    @Test
    fun decodedSingleImagePageProducesCanonicalManifestRealCropsAndNoInventedDpi() {
        val inspection = inspection(
            name = "photo.jpg", bytes = photoBytes, width = 1200, height = 1600,
            rgb = straightTwoStaffRgb(), pageIndex = 2, pageCount = 5,
        )
        val result = S1RealPageProducer.produce(inspection)
        val m = result.outcome.manifest
        assertEquals("pass", m.quality.status)
        assertEquals(2, m.pageIndex)
        assertEquals("p002", m.pageId)
        assertEquals(listOf("p002-s01", "p002-s02"), m.systems.map { it.systemId })
        assertEquals(listOf(1, 2), m.systems.map { it.order })
        assertEquals(2, result.outcome.crops.size)
        assertEquals(2, result.outcome.cropPngs.size)
        for (system in m.systems) {
            val crop = result.outcome.crops.getValue(system.systemId)
            val png = result.outcome.cropPngs.getValue(system.systemId)
            assertEquals(listOf(crop.width, crop.height), system.cropSizePx)
            assertEquals(system.cropSha256, Sha256.hex(png))
            assertContentEquals(GrayPng.encode(crop), png)
        }
        assertEquals(S1SourceByteBasis.ORIGINAL_PAGE_FILE, result.sourceByteBasis)
        assertEquals(Sha256.hex(photoBytes), m.source.fileHash)
        assertNull(m.source.dpi)
        assertEquals(600.0, m.renderDpi, "render_dpi 是 S1 目标尺度，不是实测 DPI")
        assertTrue(result.s1ElapsedMs >= 0)
        assertEquals(PageManifestJson.parse(result.manifestJson), m)
        assertEquals(result.manifestJson, PageManifestJson.encode(m))
        assertEquals(Sha256.hex(result.manifestJson.encodeToByteArray()), result.manifestSha256)

        val again = S1RealPageProducer.produce(inspection)
        assertEquals(result.manifestJson, again.manifestJson)
        assertEquals(result.manifestSha256, again.manifestSha256)
        assertEquals(m, again.outcome.manifest)
        for (system in m.systems) {
            assertContentEquals(
                result.outcome.cropPngs.getValue(system.systemId),
                again.outcome.cropPngs.getValue(system.systemId),
            )
        }
    }

    @Test
    fun pdfPageNeverHashesWholeContainerAndUsesCanonicalGrayPngPageHash() {
        val pdfBytes = "%PDF-1.7\nwhole-container-bytes-must-not-become-page-hash".encodeToByteArray()
        val rgb = straightTwoStaffRgb()
        val inspection = inspection(
            name = "book.pdf", bytes = pdfBytes, width = 1200, height = 1600,
            rgb = rgb, pageIndex = 3, pageCount = 10,
        )
        val result = S1RealPageProducer.produce(inspection)
        val m = result.outcome.manifest
        assertEquals("pass", m.quality.status)
        assertEquals(3, m.pageIndex)
        assertEquals("p003", m.pageId)
        assertEquals(listOf("p003-s01", "p003-s02"), m.systems.map { it.systemId })
        assertEquals(S1SourceByteBasis.CANONICAL_GRAY_PNG, result.sourceByteBasis)
        val canonicalGrayHash = Sha256.hex(GrayPng.encode(referenceGray(1200, 1600, rgb)))
        assertEquals(canonicalGrayHash, m.source.fileHash)
        assertNotEquals(Sha256.hex(pdfBytes), m.source.fileHash)
        assertNull(m.source.dpi)
        assertEquals(600.0, m.renderDpi)
        assertEquals(PageManifestJson.parse(result.manifestJson), m)
    }

    @Test
    fun rgbToGrayIsExactLegacyFormulaAndRejectsWrongByteCounts() {
        val rgb = byteArrayOf(
            255.toByte(), 0.toByte(), 0.toByte(),
            0.toByte(), 255.toByte(), 0.toByte(),
            0.toByte(), 0.toByte(), 255.toByte(),
            255.toByte(), 255.toByte(), 255.toByte(),
            1.toByte(), 2.toByte(), 3.toByte(),
            0.toByte(), 0.toByte(), 0.toByte(),
            100.toByte(), 150.toByte(), 200.toByte(),
        )
        val before = rgb.copyOf()
        val gray = S1RealPageProducer.toGrayPage(7, 1, rgb)
        assertContentEquals(
            byteArrayOf(76.toByte(), 149.toByte(), 28.toByte(), 255.toByte(), 1.toByte(), 0.toByte(), 140.toByte()),
            gray.pixels,
        )
        assertContentEquals(before, rgb)
        assertFailsWith<IllegalArgumentException> { S1RealPageProducer.toGrayPage(2, 2, ByteArray(11)) }
        assertFailsWith<IllegalArgumentException> { S1RealPageProducer.toGrayPage(2, 2, ByteArray(13)) }
        assertFailsWith<IllegalArgumentException> { S1RealPageProducer.toGrayPage(0, 1, ByteArray(0)) }
    }

    @Test
    fun skippedBlankPageStaysSkippedWithCanonicalManifestAndNoCrops() {
        val rgb = blankRgb(800, 1200)
        val result = S1RealPageProducer.produce(
            inspection("blank.png", photoBytes, 800, 1200, rgb, pageIndex = 0, pageCount = 1),
        )
        val m = result.outcome.manifest
        assertEquals("skipped", m.quality.status)
        assertTrue(m.noStaff)
        assertTrue(m.systems.isEmpty())
        assertTrue(result.outcome.crops.isEmpty())
        assertTrue(result.outcome.cropPngs.isEmpty())
        assertTrue(m.warnings.isNotEmpty())
        assertEquals("p000", m.pageId)
        assertEquals(Sha256.hex(photoBytes), m.source.fileHash)
        assertEquals(PageManifestJson.parse(result.manifestJson), m)
        assertEquals(result.manifestJson, PageManifestJson.encode(m))
        assertEquals(Sha256.hex(result.manifestJson.encodeToByteArray()), result.manifestSha256)
    }

    @Test
    fun rejectedDarkPageStaysRejectedWithRealReasonAndNoFakeSuccessPage() {
        val rgb = blankRgb(800, 1200, value = 20)
        val result = S1RealPageProducer.produce(
            inspection("dark.png", photoBytes, 800, 1200, rgb, pageIndex = 0, pageCount = 1),
        )
        val m = result.outcome.manifest
        assertEquals("reject", m.quality.status)
        assertEquals("fail", m.quality.checks.first { it.name == "exposure" }.status)
        assertTrue(m.systems.isEmpty())
        assertTrue(result.outcome.crops.isEmpty())
        assertTrue(result.outcome.cropPngs.isEmpty())
        assertTrue(m.warnings.any { it.contains("过暗") })
        assertEquals(PageManifestJson.parse(result.manifestJson), m)
        assertEquals(result.manifestJson, PageManifestJson.encode(m))
    }

    @Test
    fun s1InMemoryDoublePrecisionIsNormalizedToTheExactCanonicalManifestBytes() {
        val rgb = skewedStaffRgb()
        val inspection = inspection(
            "skewed.png", photoBytes, 1200, 1600, rgb, pageIndex = 0, pageCount = 1,
        )
        val result = S1RealPageProducer.produce(inspection)
        val directGray = S1RealPageProducer.toGrayPage(1200, 1600, rgb)
        val raw = S1PagePreprocessor().preprocess(
            raw = directGray, config = PreprocessConfig(), originalBytes = photoBytes,
            sourceDpi = null, pageIndex = 0,
        )
        assertEquals("pass", raw.manifest.quality.status)
        assertEquals("pass", result.outcome.manifest.quality.status)
        // 该倾斜页的 S1 内存数值超过六位小数；适配器必须读回规范字节，不能把未量化 DTO 交给下游。
        assertNotEquals(raw.manifest, result.outcome.manifest)
        assertEquals(PageManifestJson.parse(result.manifestJson), result.outcome.manifest)
        assertEquals(result.manifestJson, PageManifestJson.encode(result.outcome.manifest))
        assertTrue(result.outcome.manifest.systems.isNotEmpty())
        assertEquals(result.outcome.crops.keys, result.outcome.cropPngs.keys)
        for (system in result.outcome.manifest.systems) {
            assertEquals(Sha256.hex(result.outcome.cropPngs.getValue(system.systemId)), system.cropSha256)
        }
    }

    @Test
    fun invalidPageOrDecodedRgbIsRejectedBeforeAnyS1Result() {
        val onePixelWhite = ByteArray(3) { 255.toByte() }
        assertFailsWith<IllegalArgumentException> {
            S1RealPageProducer.produce(
                inspection("x.png", photoBytes, 1, 1, onePixelWhite, pageIndex = 3, pageCount = 3),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            S1RealPageProducer.produce(
                inspection("x.png", photoBytes, 1, 1, onePixelWhite, pageIndex = -1, pageCount = 1),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            S1RealPageProducer.produce(
                inspection("x.png", photoBytes, 1, 1, onePixelWhite, pageIndex = 0, pageCount = 0),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            S1RealPageProducer.produce(
                inspection("x.png", photoBytes, 1, 1, onePixelWhite, pageIndex = 1000, pageCount = 1001),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            S1RealPageProducer.produce(
                inspection("x.png", photoBytes, 2, 2, ByteArray(11), pageIndex = 0, pageCount = 1),
            )
        }
    }
}
