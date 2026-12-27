package com.guitarscore.core.omr

import kotlin.math.max
import kotlin.math.min

/**
 * 圈内数字 0–9 的 5×7 多字体软模板与分类（T-0507 第 20 批；第 24 批起与圈内右手字母共用）。
 *
 * 为什么保留 0 与 5–9：真实出版谱的圈号多是弦号 1–6（ADR-013），要先分到正确数字再按业务
 * 规则丢弃，不能让非 1–4 的形状以低分误撞进 1–4。圈内右手字母检测也用同一套分类做数字复核：
 * 粗体圈号 6/2 在 20×12 字母模板下可能像 a，但 5×7 数字模板能稳定分回数字。
 */
internal object OmrCircleDigits {
    const val GRID_W = 5
    const val GRID_H = 7

    class Hit(val digit: Int, val confidence: Double)

    /**
     * 把环内墨迹（绝对坐标 x,y 成对）归一化到 5×7 并与 0–9 模板做软 IoU。
     * [holeWidth] / [holeHeight] 是空洞（圈内空白）的包围盒尺寸；墨迹面积不足、形状太扁、
     * 或几乎顶着圈的都不算数字（返回 null）。只做形状分类，不套用「只产出 1–4」的业务过滤。
     */
    fun classify(pixels: IntArray, holeWidth: Int, holeHeight: Int, minArea: Int = 4): Hit? {
        val box = measure(pixels, minArea) ?: return null
        val dw = box.maxX - box.minX + 1
        val dh = box.maxY - box.minY + 1
        // 环里的数字要比空洞小一圈：几乎顶着圈/被圈切掉的不算。
        if (dw >= holeWidth * 0.92 || dh >= holeHeight * 0.92) return null
        return classifyBox(pixels, box, minArea)
    }

    /**
     * 对**未圈字形**做 0–9 分类（T-0507 第 29 批，未圈左手数字用）：像素就是字形本身的
     * 紧包围盒，不再有「比空洞小一圈」的约束；其余归一化与模板比对与 [classify] 完全一致。
     * 只做形状分类，0–9 都可能返回，业务过滤由调用方决定。
     */
    fun classifyGlyph(pixels: IntArray, minArea: Int = 4): Hit? {
        val box = measure(pixels, minArea) ?: return null
        return classifyBox(pixels, box, minArea)
    }

    private class Box(val minX: Int, val maxX: Int, val minY: Int, val maxY: Int)

    private fun measure(pixels: IntArray, minArea: Int): Box? {
        val digitArea = pixels.size / 2
        if (digitArea < minArea) return null
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (i in 0 until digitArea) {
            val x = pixels[2 * i]
            val y = pixels[2 * i + 1]
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        if (maxX < minX || maxY < minY) return null
        return Box(minX, maxX, minY, maxY)
    }

    private fun classifyBox(pixels: IntArray, box: Box, minArea: Int): Hit? {
        val digitArea = pixels.size / 2
        if (digitArea < minArea) return null
        val minX = box.minX
        val maxX = box.maxX
        val minY = box.minY
        val maxY = box.maxY
        val dw = maxX - minX + 1
        val dh = maxY - minY + 1
        if (dw <= 0 || dh <= 0) return null
        // 数字应是瘦高的；正方形/横躺的小黑块通常是噪点或符号残片。
        val aspect = dw.toDouble() / dh.toDouble()
        if (aspect > 1.1 || aspect < 0.18) return null

        val grid = DoubleArray(GRID_W * GRID_H)
        // 等比缩放并在网格内居中：不能用紧包围盒硬拉伸到 5×7，
        // 否则像「1」这样只占 3 列的窄数字会被横向拉宽、和模板对不上。
        val scale = max(dw.toDouble() / GRID_W, dh.toDouble() / GRID_H)
        val offsetX = (GRID_W - dw / scale) / 2.0
        val offsetY = (GRID_H - dh / scale) / 2.0
        for (i in 0 until digitArea) {
            val gx = ((pixels[2 * i] - minX) / scale + offsetX).toInt().coerceIn(0, GRID_W - 1)
            val gy = ((pixels[2 * i + 1] - minY) / scale + offsetY).toInt().coerceIn(0, GRID_H - 1)
            grid[gy * GRID_W + gx] += 1.0
        }
        for (i in grid.indices) grid[i] /= (scale * scale)

        var bestDigit = -1
        var bestScore = 0.0
        for ((digit, template) in TEMPLATES) {
            var inter = 0.0
            var union = 0.0
            for (i in grid.indices) {
                val v = grid[i].coerceIn(0.0, 1.0)
                val t = template[i].toDouble()
                inter += min(v, t)
                union += max(v, t)
            }
            val score = if (union <= 0.0) 0.0 else inter / union
            if (score > bestScore) {
                bestScore = score
                bestDigit = digit
            }
        }
        if (bestDigit < 0) return null
        return Hit(bestDigit, bestScore)
    }

    /**
     * 5×7 软模板：0–9 各三套，取自 Times New Roman / Georgia / Arial 的数字字形
     * （每套一个 35 位十六进制串，行优先；0–F 对应格内覆盖率 0.0–1.0）。
     * 实测：在 40 个真实圈号数字（doc12 p0030 与 doc21 p0021，含 0/5/6）上，
     * 5×7 多字体模板 40/40 分类正确；8×12 同字体模板只有 30/40（该字体的「4」会丢）。
     */
    private val TEMPLATES: List<Pair<Int, FloatArray>> = listOf(
        digitTemplate(0, "085804808495059A505A950694708407470"),
        digitTemplate(0, "0131059294D203CF101ED203C592A401310"),
        digitTemplate(0, "1BBB176067A202AB202BA203A760671BBB1"),
        digitTemplate(1, "04C0000D0000C0000C0000C0000C0002E30"),
        digitTemplate(1, "36D3035F2001F2001F2001F2001F204AFB4"),
        digitTemplate(1, "003B006CC0052C0001B0001C0001C0001B0"),
        digitTemplate(2, "1ACA0400B5000830009000610052016DBC7"),
        digitTemplate(2, "05740A40A7B308B001C406820B988876766"),
        digitTemplate(2, "1BBC38603B0004A002C204C303C100BEDDA"),
        digitTemplate(3, "08CA0100C100170018D100086000634A650"),
        digitTemplate(3, "286B287097001B3028920005BB305A57692"),
        digitTemplate(3, "2BBA174085003B3018B30003AA40592BBB2"),
        digitTemplate(4, "001C0007D0052C0240C0A88E7233D2000C0"),
        digitTemplate(4, "002E0018E0081E0620D0B99F9000E0000D0"),
        digitTemplate(4, "002E000BE0085D0390C0C87E6455E4000C0"),
        digitTemplate(5, "03DD4081001BE60002D300055000625B630"),
        digitTemplate(5, "0EDD72600047850341A70005BB306958691"),
        digitTemplate(5, "1FDD6480007BB91650880002CB40692BBA1"),
        digitTemplate(6, "00752093004B540981B5A50596705608570"),
        digitTemplate(6, "018601B10078650B72A7C304B9605919691"),
        digitTemplate(6, "1ABC276046B4860CA397B302B860491ABB2"),
        digitTemplate(7, "3DDD8300630009000180006300090001700"),
        digitTemplate(7, "CDCDA600630008000620018000720018000"),
        digitTemplate(7, "BDDEC000B30078001D1005900094000C200"),
        digitTemplate(8, "17481560742D58006D50372D36505618461"),
        digitTemplate(8, "296A2850596C2751ADC1B207BC202C49683"),
        digitTemplate(8, "2BBB1760774A3B44B8B3B203AA404A2BBB2"),
        digitTemplate(9, "1758074075A50595A188045B30048014600"),
        digitTemplate(9, "296A1A4069C303C7A28B04587002B106710"),
        digitTemplate(9, "2CBA1A4058B203B793AB0684A630762BB90"),
    )

    private fun digitTemplate(finger: Int, hex: String): Pair<Int, FloatArray> {
        require(hex.length == GRID_W * GRID_H) { "模板 $finger 长度应为 ${GRID_W * GRID_H}：${hex.length}" }
        val out = FloatArray(GRID_W * GRID_H) { i ->
            val v = when (val c = hex[i]) {
                in '0'..'9' -> c - '0'
                in 'A'..'F' -> c - 'A' + 10
                in 'a'..'f' -> c - 'a' + 10
                else -> error("模板 $finger 含非十六进制字符：$c")
            }
            v / 15f
        }
        return finger to out
    }
}
