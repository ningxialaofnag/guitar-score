package com.guitarscore.app.omr

/**
 * JPEG EXIF Orientation（1..8）：文件里存的像素要不要旋转/翻转才能正常显示。
 *
 * 相册/相机导入是手机竖拍最常见的来源。两端的解码器对 EXIF 方向行为不同：
 * - iOS 的 Skia `Image.makeFromEncoded` 已经按 EXIF 转正（2026-12-15 实测：EXIF=6 的
 *   2752×2064 JPEG 直接解出 2064×2752 正的页面，64 音 0 错；再手工转一次即「未检测到五线谱」），
 *   所以 iOS 解码器不要调用这里。
 * - Android `BitmapFactory.decodeByteArray` 不应用 EXIF（官方文档：返回像素未旋转），
 *   竖拍照片会横躺着进识别（质量评分误报、版面切不出谱表），必须由这里转正。
 *
 * 方向解析与像素变换放在 commonMain，可脱离平台在 JVM 单测里验证。
 */
enum class ExifOrientation(val exifValue: Int) {
    NORMAL(1),
    FLIP_HORIZONTAL(2),
    ROTATE_180(3),
    FLIP_VERTICAL(4),
    TRANSPOSE(5),
    ROTATE_90_CW(6),
    TRANSVERSE(7),
    ROTATE_270_CW(8),
    ;

    /** 5–8 会交换宽高（90°/270° 旋转与转置）。 */
    val swapsDimensions: Boolean
        get() = this == TRANSPOSE || this == ROTATE_90_CW || this == TRANSVERSE || this == ROTATE_270_CW

    companion object {
        fun fromValue(value: Int): ExifOrientation? = entries.firstOrNull { it.exifValue == value }
    }
}

/** 转正后的整页像素（交错 RGB）。[orientation] 为 [ExifOrientation.NORMAL] 时原样返回。 */
class OrientedPagePixels(
    val rgb: ByteArray,
    val width: Int,
    val height: Int,
    val orientation: ExifOrientation,
)

/**
 * 只读 JPEG 的 EXIF Orientation 标签；不是 JPEG、没有 EXIF、结构损坏或标签越界都按
 * [ExifOrientation.NORMAL] 处理（宁可按原图识别，也不猜一个方向把整页转坏）。
 */
object JpegExifOrientationReader {
    private const val TAG_ORIENTATION = 0x0112
    private const val TYPE_SHORT = 3

    fun read(bytes: ByteArray): ExifOrientation {
        if (bytes.size < 4) return ExifOrientation.NORMAL
        if (u8(bytes, 0) != 0xFF || u8(bytes, 1) != 0xD8) return ExifOrientation.NORMAL
        var pos = 2
        while (pos + 3 < bytes.size) {
            if (u8(bytes, pos) != 0xFF) {
                pos++
                continue
            }
            // 标记前允许若干 0xFF 填充字节。
            var markerPos = pos
            while (markerPos + 1 < bytes.size && u8(bytes, markerPos) == 0xFF && u8(bytes, markerPos + 1) == 0xFF) {
                markerPos++
            }
            if (markerPos + 3 >= bytes.size) break
            if (u8(bytes, markerPos) != 0xFF) {
                pos++
                continue
            }
            val marker = u8(bytes, markerPos + 1)
            // 无长度字段的标记：SOI、TEM、RSTn。
            if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) {
                pos = markerPos + 2
                continue
            }
            // 图像数据开始（SOS）或文件结束（EOI）之后不再有元数据段。
            if (marker == 0xDA || marker == 0xD9) break
            val lengthPos = markerPos + 2
            val length = (u8(bytes, lengthPos) shl 8) or u8(bytes, lengthPos + 1)
            if (length < 2) break
            val start = lengthPos + 2
            val end = lengthPos + length
            if (end > bytes.size) break
            if (marker == 0xE1) {
                val parsed = readApp1Exif(bytes, start, end)
                if (parsed != null) return parsed
            }
            pos = end
        }
        return ExifOrientation.NORMAL
    }

    /** APP1 段里是 "Exif\0\0" + TIFF 头；IFD0 中找 Orientation 标签。 */
    private fun readApp1Exif(bytes: ByteArray, start: Int, end: Int): ExifOrientation? {
        if (end - start < 14) return null
        if (u8(bytes, start) != 'E'.code || u8(bytes, start + 1) != 'x'.code ||
            u8(bytes, start + 2) != 'i'.code || u8(bytes, start + 3) != 'f'.code ||
            bytes[start + 4] != 0.toByte() || bytes[start + 5] != 0.toByte()
        ) {
            return null
        }
        val tiff = start + 6
        val littleEndian = when {
            bytes[tiff] == 'I'.code.toByte() && bytes[tiff + 1] == 'I'.code.toByte() -> true
            bytes[tiff] == 'M'.code.toByte() && bytes[tiff + 1] == 'M'.code.toByte() -> false
            else -> return null
        }
        if (u16(bytes, tiff + 2, littleEndian) != 42) return null
        val ifdOffset = u32(bytes, tiff + 4, littleEndian)
        val ifdLong = tiff.toLong() + ifdOffset
        if (ifdLong < tiff || ifdLong + 2 > end) return null
        val ifd = ifdLong.toInt()
        val count = u16(bytes, ifd, littleEndian)
        var entry = ifd + 2
        var i = 0
        while (i < count) {
            if (entry + 12 > end) break
            val tag = u16(bytes, entry, littleEndian)
            if (tag == TAG_ORIENTATION) {
                val type = u16(bytes, entry + 2, littleEndian)
                val valueCount = u32(bytes, entry + 4, littleEndian)
                if (type != TYPE_SHORT || valueCount < 1) return null
                // SHORT 的值直接放在 12 字节条目的后 4 字节里，按 TIFF 字节序取前 2 字节。
                return ExifOrientation.fromValue(u16(bytes, entry + 8, littleEndian))
            }
            entry += 12
            i++
        }
        return null
    }

    private fun u8(bytes: ByteArray, index: Int): Int = bytes[index].toInt() and 0xFF

    private fun u16(bytes: ByteArray, index: Int, littleEndian: Boolean): Int =
        if (littleEndian) {
            u8(bytes, index) or (u8(bytes, index + 1) shl 8)
        } else {
            (u8(bytes, index) shl 8) or u8(bytes, index + 1)
        }

    private fun u32(bytes: ByteArray, index: Int, littleEndian: Boolean): Long {
        val b0 = u8(bytes, index).toLong()
        val b1 = u8(bytes, index + 1).toLong()
        val b2 = u8(bytes, index + 2).toLong()
        val b3 = u8(bytes, index + 3).toLong()
        return if (littleEndian) {
            b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
    }
}

/**
 * 把原始交错 RGB 转成正常显示方向。返回的像素与宽高都是显示方向的；
 * 输入与输出尺寸不符时抛 [IllegalArgumentException]（调用方传错字节数要立即暴露）。
 */
fun applyExifOrientation(
    rgb: ByteArray,
    width: Int,
    height: Int,
    orientation: ExifOrientation,
): OrientedPagePixels {
    require(width >= 0 && height >= 0) { "页面宽高不能为负：${width}x$height" }
    require(rgb.size == width * height * 3) { "RGB 字节数 ${rgb.size} 与 ${width}x$height 不匹配" }
    if (orientation == ExifOrientation.NORMAL || width == 0 || height == 0) {
        return OrientedPagePixels(rgb, width, height, orientation)
    }
    val outWidth = if (orientation.swapsDimensions) height else width
    val outHeight = if (orientation.swapsDimensions) width else height
    val out = ByteArray(outWidth * outHeight * 3)
    var di = 0
    for (y in 0 until outHeight) {
        for (x in 0 until outWidth) {
            val sx: Int
            val sy: Int
            when (orientation) {
                ExifOrientation.NORMAL -> {
                    sx = x; sy = y
                }
                ExifOrientation.FLIP_HORIZONTAL -> {
                    sx = width - 1 - x; sy = y
                }
                ExifOrientation.ROTATE_180 -> {
                    sx = width - 1 - x; sy = height - 1 - y
                }
                ExifOrientation.FLIP_VERTICAL -> {
                    sx = x; sy = height - 1 - y
                }
                ExifOrientation.TRANSPOSE -> {
                    sx = y; sy = x
                }
                ExifOrientation.ROTATE_90_CW -> {
                    sx = y; sy = height - 1 - x
                }
                ExifOrientation.TRANSVERSE -> {
                    sx = width - 1 - y; sy = height - 1 - x
                }
                ExifOrientation.ROTATE_270_CW -> {
                    sx = width - 1 - y; sy = x
                }
            }
            val si = (sy * width + sx) * 3
            out[di] = rgb[si]
            out[di + 1] = rgb[si + 1]
            out[di + 2] = rgb[si + 2]
            di += 3
        }
    }
    return OrientedPagePixels(out, outWidth, outHeight, orientation)
}
