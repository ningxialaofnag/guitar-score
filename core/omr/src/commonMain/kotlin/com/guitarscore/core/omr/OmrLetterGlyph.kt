package com.guitarscore.core.omr

import kotlin.math.min
import kotlin.math.max

/**
 * 右手字母 p/i/m/a 的 20×12 模板分类（T-0507 第 21/23 批）。
 *
 * 从 [OmrRightHandFingeringDetector] 抽出，供两处共用：
 * - 右手字母检测（含贴符梁的贴顶归一化分类）；
 * - 未圈左手数字检测（第 29 批）：字形若被分到 p/i/m/a 就按右手字母拒绝，
 *   避免小写 p 被数字模板误判成 0（实测）。
 *
 * 模板与字体来自 [OmrRightHandLetterTemplates]；数字、罗马数字、f/l/t 是拒绝类，
 * 只有最高分类是 p/i/m/a 且分数过门限时返回结果。
 */
internal object OmrLetterGlyphClassifier {
    class Hit(val letter: String, val confidence: Double)

    /**
     * 等比缩放到 20×12 网格并累加覆盖率（与模板生成同一算法）。
     * [topAnchored] 时垂直方向贴顶（不再垂直居中），供被符梁削掉底部接触行的字形使用；
     * 返回的实际占用行数见 [gridRowsUsed]。
     */
    private fun normalizeGrid(mask: BooleanArray, w: Int, h: Int, topAnchored: Boolean = false): FloatArray {
        val scale = max(w.toDouble() / OmrRightHandLetterTemplates.GRID_W, h.toDouble() / OmrRightHandLetterTemplates.GRID_H)
        val offsetX = (OmrRightHandLetterTemplates.GRID_W - w / scale) / 2.0
        val offsetY = if (topAnchored) 0.0 else (OmrRightHandLetterTemplates.GRID_H - h / scale) / 2.0
        val grid = FloatArray(OmrRightHandLetterTemplates.GRID_W * OmrRightHandLetterTemplates.GRID_H)
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) continue
                val gx = (x / scale + offsetX).toInt().coerceIn(0, OmrRightHandLetterTemplates.GRID_W - 1)
                val gy = (y / scale + offsetY).toInt().coerceIn(0, OmrRightHandLetterTemplates.GRID_H - 1)
                grid[gy * OmrRightHandLetterTemplates.GRID_W + gx] += 1f
            }
        }
        val inv = 1.0 / (scale * scale)
        for (i in grid.indices) grid[i] = (grid[i] * inv).coerceIn(0.0, 1.0).toFloat()
        return grid
    }

    /**
     * 贴顶归一化时字形完整占用的网格行数（1..GRID_H）。用 floor：只比「整行都在」的
     * 顶部行，底部被符梁覆盖的不完整行不参与比对。
     */
    private fun gridRowsUsed(w: Int, h: Int): Int {
        val scale = max(w.toDouble() / OmrRightHandLetterTemplates.GRID_W, h.toDouble() / OmrRightHandLetterTemplates.GRID_H)
        return kotlin.math.floor(h / scale).toInt().coerceIn(1, OmrRightHandLetterTemplates.GRID_H)
    }

    fun classify(
        mask: BooleanArray,
        w: Int,
        h: Int,
        minConfidence: Double,
        topAnchored: Boolean = false,
    ): Hit? {
        if (w <= 0 || h <= 0 || w * h > mask.size) return null
        val grid = normalizeGrid(mask, w, h, topAnchored)
        // 贴符梁字形只比仍存在的顶部行，底部被符梁覆盖的行不与模板比较（否则必然扣分）。
        val rows = if (topAnchored) gridRowsUsed(w, h) else OmrRightHandLetterTemplates.GRID_H
        val cols = OmrRightHandLetterTemplates.GRID_W
        var bestLetter = ""
        var bestScore = 0.0
        for (t in OmrRightHandLetterTemplates.ALL) {
            var inter = 0.0
            var union = 0.0
            for (y in 0 until rows) {
                val off = y * cols
                for (x in 0 until cols) {
                    val i = off + x
                    val v = grid[i].toDouble()
                    val u = t.coverage[i].toDouble()
                    inter += min(v, u)
                    union += max(v, u)
                }
            }
            val score = if (union <= 0.0) 0.0 else inter / union
            if (score > bestScore) {
                bestScore = score
                bestLetter = t.letter
            }
        }
        if (bestScore < minConfidence) return null
        if (bestLetter != "p" && bestLetter != "i" && bestLetter != "m" && bestLetter != "a") return null
        return Hit(bestLetter, bestScore)
    }
}
