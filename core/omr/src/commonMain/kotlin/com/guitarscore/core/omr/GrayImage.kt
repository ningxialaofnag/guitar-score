package com.guitarscore.core.omr

import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.RasterPage

/**
 * 8 位灰度栅格（0 = 黑，255 = 白）。
 *
 * core 模块零平台依赖：PNG/JPEG 的解码在平台侧完成，解出灰度后按 GRAY8 传进来；
 * 只有 [RasterPage.format] 为 [ImageFormat.GRAY8] 的页面能在这里直接转成栅格。
 */
class GrayImage(
    val width: Int,
    val height: Int,
    val pixels: ByteArray,
) {
    init {
        require(width >= 0 && height >= 0) { "尺寸不能为负：${width}x$height" }
        require(pixels.size == width * height) {
            "像素数 ${pixels.size} 与尺寸 ${width}x$height 不符"
        }
    }

    /** 取 (x, y) 的灰度 0..255；越界是调用方缺陷。 */
    fun luminance(x: Int, y: Int): Int {
        require(x in 0 until width && y in 0 until height) { "坐标越界：($x, $y) 不在 ${width}x$height 内" }
        return pixels[y * width + x].toInt() and 0xFF
    }

    /** 裁出一块。区域必须完整落在图像内且非空；版面切分用它把各系统切给识别引擎。 */
    fun crop(rect: PixelRect): GrayImage {
        require(!rect.isEmpty) { "裁剪区域为空：$rect" }
        require(rect.left >= 0 && rect.top >= 0 && rect.right <= width && rect.bottom <= height) {
            "裁剪区域越界：$rect 不在 ${width}x$height 内"
        }
        val out = ByteArray(rect.width * rect.height)
        for (row in 0 until rect.height) {
            val src = (rect.top + row) * width + rect.left
            pixels.copyInto(out, row * rect.width, src, src + rect.width)
        }
        return GrayImage(rect.width, rect.height, out)
    }

    companion object {
        /** 空图（0×0）。边界输入不应让版面切分抛异常。 */
        fun empty(): GrayImage = GrayImage(0, 0, ByteArray(0))

        /**
         * 契约 [RasterPage] → 栅格。只接受尚未压缩的 GRAY8：
         * PNG/JPEG 需要平台解码器，core 里不做，避免把 `java.*` / ImageIO 带进 iosArm64。
         */
        fun fromRasterPage(page: RasterPage): GrayImage {
            require(page.format == ImageFormat.GRAY8) {
                "只能直接转换 GRAY8 页面；${page.format.wire} 需平台侧解码"
            }
            require(page.width_px >= 0 && page.height_px >= 0) {
                "页面尺寸不能为负：${page.width_px}x${page.height_px}"
            }
            require(page.bytes.size == page.width_px * page.height_px) {
                "页面字节数 ${page.bytes.size} 与 ${page.width_px}x${page.height_px} 不符"
            }
            return GrayImage(page.width_px, page.height_px, page.bytes)
        }
    }
}

/**
 * 像素矩形，右下开区间（`left <= x < right`、`top <= y < bottom`）。
 * 与契约里的归一化 [com.guitarscore.contract.BoundingBox] 不同，这里就是原图像素坐标。
 */
data class PixelRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0
    val area: Long get() = if (isEmpty) 0L else width.toLong() * height.toLong()

    /** 把区域夹进图像边界；夹完可能为空。 */
    fun clampTo(pageWidth: Int, pageHeight: Int): PixelRect = PixelRect(
        left = left.coerceIn(0, pageWidth),
        top = top.coerceIn(0, pageHeight),
        right = right.coerceIn(0, pageWidth),
        bottom = bottom.coerceIn(0, pageHeight),
    )

    companion object {
        val EMPTY = PixelRect(0, 0, 0, 0)
    }
}
