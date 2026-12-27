package com.guitarscore.app.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExifOrientationTest {
    /** 3×2 的小图：A B C / D E F，每个字母用 RGB=(序号, 0x10+序号, 0x20+序号) 唯一编码。 */
    private val sourceWidth = 3
    private val sourceHeight = 2

    private fun pixel(label: Char): ByteArray {
        val index = label - 'A'
        return byteArrayOf(index.toByte(), (0x10 + index).toByte(), (0x20 + index).toByte())
    }

    private fun sourceRgb(): ByteArray {
        val labels = "ABCDEF"
        val rgb = ByteArray(labels.length * 3)
        labels.forEachIndexed { i, c ->
            val p = pixel(c)
            rgb[i * 3] = p[0]
            rgb[i * 3 + 1] = p[1]
            rgb[i * 3 + 2] = p[2]
        }
        return rgb
    }

    /** 把期望输出写成若干行字符串，每字符一个像素。 */
    private fun rowsOf(result: OrientedPagePixels): List<String> {
        require(result.rgb.size == result.width * result.height * 3)
        val labels = StringBuilder()
        var i = 0
        while (i < result.rgb.size) {
            val rgb = byteArrayOf(result.rgb[i], result.rgb[i + 1], result.rgb[i + 2])
            val label = ('A'..'F').first { pixel(it).contentEquals(rgb) }
            labels.append(label)
            i += 3
        }
        val text = labels.toString()
        return (0 until result.height).map { text.substring(it * result.width, (it + 1) * result.width) }
    }

    private fun oriented(orientation: ExifOrientation): OrientedPagePixels =
        applyExifOrientation(sourceRgb(), sourceWidth, sourceHeight, orientation)

    @Test
    fun normalKeepsPixelsAndDimensions() {
        val rgb = sourceRgb()
        val result = applyExifOrientation(rgb, sourceWidth, sourceHeight, ExifOrientation.NORMAL)
        assertSame(rgb, result.rgb)
        assertEquals(3, result.width)
        assertEquals(2, result.height)
    }

    @Test
    fun flipsAndRotate180KeepDimensions() {
        assertEquals(listOf("CBA", "FED"), rowsOf(oriented(ExifOrientation.FLIP_HORIZONTAL)))
        assertEquals(listOf("FED", "CBA"), rowsOf(oriented(ExifOrientation.ROTATE_180)))
        assertEquals(listOf("DEF", "ABC"), rowsOf(oriented(ExifOrientation.FLIP_VERTICAL)))
    }

    @Test
    fun rotationsSwapDimensions() {
        val rotate90 = oriented(ExifOrientation.ROTATE_90_CW)
        assertEquals(2, rotate90.width)
        assertEquals(3, rotate90.height)
        assertEquals(listOf("DA", "EB", "FC"), rowsOf(rotate90))

        val rotate270 = oriented(ExifOrientation.ROTATE_270_CW)
        assertEquals(2, rotate270.width)
        assertEquals(3, rotate270.height)
        assertEquals(listOf("CF", "BE", "AD"), rowsOf(rotate270))
    }

    @Test
    fun transposesMatchExifDefinitions() {
        val transpose = oriented(ExifOrientation.TRANSPOSE)
        assertEquals(2, transpose.width)
        assertEquals(3, transpose.height)
        assertEquals(listOf("AD", "BE", "CF"), rowsOf(transpose))

        val transverse = oriented(ExifOrientation.TRANSVERSE)
        assertEquals(2, transverse.width)
        assertEquals(3, transverse.height)
        assertEquals(listOf("FC", "EB", "DA"), rowsOf(transverse))
    }

    @Test
    fun rotate90TwiceEqualsRotate180() {
        val once = oriented(ExifOrientation.ROTATE_90_CW)
        val twice = applyExifOrientation(once.rgb, once.width, once.height, ExifOrientation.ROTATE_90_CW)
        assertEquals(listOf("FED", "CBA"), rowsOf(twice))
        assertEquals(listOf("FED", "CBA"), rowsOf(oriented(ExifOrientation.ROTATE_180)))
    }

    @Test
    fun rejectsMismatchedRgbLength() {
        assertFailsWith<IllegalArgumentException> {
            applyExifOrientation(ByteArray(5), 2, 1, ExifOrientation.ROTATE_90_CW)
        }
    }

    @Test
    fun nonJpegAndTruncatedBytesAreNormal() {
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(ByteArray(0)))
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        // SOI + 只有半个 APP1 长度字段
        assertEquals(
            ExifOrientation.NORMAL,
            JpegExifOrientationReader.read(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x00)),
        )
        // 声明长度超出字节数组
        assertEquals(
            ExifOrientation.NORMAL,
            JpegExifOrientationReader.read(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x7F, 0x00)),
        )
    }

    @Test
    fun readsOrientationFromLittleEndianExif() {
        assertEquals(
            ExifOrientation.ROTATE_90_CW,
            JpegExifOrientationReader.read(jpegWithExifOrientation(6, littleEndian = true)),
        )
    }

    @Test
    fun readsOrientationFromBigEndianExif() {
        assertEquals(
            ExifOrientation.ROTATE_270_CW,
            JpegExifOrientationReader.read(jpegWithExifOrientation(8, littleEndian = false)),
        )
    }

    @Test
    fun skipsNonExifApp1AndApp0BeforeExif() {
        val app0 = segment(0xE0, byteArrayOf('J'.code.toByte(), 'F'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0, 1, 1, 0, 0, 1, 0, 1, 0, 0))
        val xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x/>".encodeToByteArray())
        val exif = exifSegment(6, littleEndian = true)
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + app0 + xmp + exif + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        assertEquals(ExifOrientation.ROTATE_90_CW, JpegExifOrientationReader.read(bytes))
    }

    @Test
    fun unknownOrMissingOrientationStaysNormal() {
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(jpegWithExifOrientation(9, littleEndian = true)))
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(jpegWithExifOrientation(0, littleEndian = false)))
        // 没有 Orientation 标签的 IFD（只放一个 0x0100 ImageWidth 标签）
        val tiff = byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00) +
            byteArrayOf(0x01, 0x00, 0x00, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, 0x10, 0x00, 0x00, 0x00) +
            byteArrayOf(0x00, 0x00, 0x00, 0x00)
        val exif = segment(0xE1, "Exif\u0000\u0000".encodeToByteArray() + tiff)
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + exif + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(bytes))
    }

    @Test
    fun stopsScanningAtStartOfScan() {
        // SOS 之后即使跟着形似 APP1 的字节也不再解析（防把压缩数据当元数据）。
        val exif = exifSegment(6, littleEndian = true)
        val sos = segment(0xDA, byteArrayOf(0x01, 0x01, 0x00, 0x00, 0x3F, 0x00))
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + sos + exif
        assertEquals(ExifOrientation.NORMAL, JpegExifOrientationReader.read(bytes))
    }

    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val length = payload.size + 2
        return byteArrayOf(0xFF.toByte(), marker.toByte(), (length shr 8).toByte(), length.toByte()) + payload
    }

    private fun exifSegment(orientation: Int, littleEndian: Boolean): ByteArray {
        val tiff = if (littleEndian) {
            byteArrayOf(
                'I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00,
                0x08, 0x00, 0x00, 0x00,
                0x01, 0x00,
                0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00,
                orientation.toByte(), 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00,
            )
        } else {
            byteArrayOf(
                'M'.code.toByte(), 'M'.code.toByte(), 0x00, 0x2A,
                0x00, 0x00, 0x00, 0x08,
                0x00, 0x01,
                0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01,
                0x00, orientation.toByte(), 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00,
            )
        }
        return segment(0xE1, "Exif\u0000\u0000".encodeToByteArray() + tiff)
    }

    private fun jpegWithExifOrientation(orientation: Int, littleEndian: Boolean): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + exifSegment(orientation, littleEndian) +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())
}
