package com.guitarscore.core.omr

import kotlin.math.max
import kotlin.math.min

/**
 * 自适应均值二值化的共享实现（版面切分与去倾斜共用，避免两份阈值规则漂移）。
 *
 * 暗像素条件 `pixel < 窗口均值 - C`，窗口为 min(宽,高)/除数（取奇数）。
 * 用「列和 + 横向滑动和」实现，避免整张积分图在 300dpi 页面上吃几十 MB。
 */
internal object OmrBinarizer {

    fun adaptiveMean(image: GrayImage, config: LayoutConfig): BooleanArray {
        val width = image.width
        val height = image.height
        val half = adaptiveWindow(width, height, config) / 2
        val px = image.pixels
        val mask = BooleanArray(width * height)
        if (width == 0 || height == 0) return mask

        val colSum = LongArray(width)
        var windowTop = 0
        var windowBottom = -1

        fun addRow(y: Int) {
            val offset = y * width
            for (x in 0 until width) colSum[x] += (px[offset + x].toInt() and 0xFF).toLong()
        }

        fun removeRow(y: Int) {
            val offset = y * width
            for (x in 0 until width) colSum[x] -= (px[offset + x].toInt() and 0xFF).toLong()
        }

        val c = config.adaptiveC.toLong()
        for (y in 0 until height) {
            val wantTop = max(0, y - half)
            val wantBottom = min(height - 1, y + half)
            while (windowBottom < wantBottom) {
                windowBottom++
                addRow(windowBottom)
            }
            while (windowTop < wantTop) {
                removeRow(windowTop)
                windowTop++
            }

            val areaRowFactor = (windowBottom - windowTop + 1).toLong()
            var horizontalSum = 0L
            var left = 0
            var right = -1
            val rowOffset = y * width
            for (x in 0 until width) {
                val wantLeft = max(0, x - half)
                val wantRight = min(width - 1, x + half)
                while (right < wantRight) {
                    right++
                    horizontalSum += colSum[right]
                }
                while (left < wantLeft) {
                    horizontalSum -= colSum[left]
                    left++
                }
                val area = areaRowFactor * (right - left + 1).toLong()
                val value = (px[rowOffset + x].toInt() and 0xFF).toLong()
                // value < sum/area - C  ⇔  value*area < sum - C*area（整数比较，无浮点误差）
                mask[rowOffset + x] = value * area < horizontalSum - c * area
            }
        }
        return mask
    }

    private fun adaptiveWindow(width: Int, height: Int, config: LayoutConfig): Int {
        val base = min(width, height) / config.adaptiveWindowDivisor
        var window = max(config.adaptiveWindowMin, base)
        if (window % 2 == 0) window += 1
        return window
    }
}
