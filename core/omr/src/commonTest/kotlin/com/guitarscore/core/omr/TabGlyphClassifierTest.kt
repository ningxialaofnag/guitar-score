package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals

/** TAB 字形模板分类器（T-0507B）：用合成 5×7 点阵数字验证模板匹配，不依赖真实字体文件。 */
class TabGlyphClassifierTest {

    private val digits: Map<Char, List<String>> = mapOf(
        '0' to listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
        '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
        '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
        '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
        '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
        '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
        '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
        '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
        '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
        '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
    )

    private fun glyphFor(ch: Char): TabGlyph {
        val pattern = digits.getValue(ch)
        val width = pattern.first().length * 2
        val height = pattern.size * 2
        val mask = BooleanArray(width * height)
        var area = 0
        for (row in pattern.indices) {
            for (col in pattern[row].indices) {
                if (pattern[row][col] != '1') continue
                for (dy in 0 until 2) {
                    for (dx in 0 until 2) {
                        mask[(row * 2 + dy) * width + col * 2 + dx] = true
                        area++
                    }
                }
            }
        }
        return TabGlyph(
            rect = PixelRect(0, 0, width, height),
            width = width,
            height = height,
            mask = mask,
            area = area,
            holeArea = 0,
            centroidX = width / 2.0,
            centroidY = height / 2.0,
        )
    }

    @Test
    fun templateClassifierRecognizesPixelFontDigits() {
        val classifier = TabGlyphTemplateClassifier()
        for (ch in "0123456789") {
            val prediction = classifier.classify(glyphFor(ch), TabGlyphAlphabet.DIGITS)
            assertEquals(ch.toString(), prediction.label, "点阵数字 $ch 分类错误：$prediction")
        }
    }

    @Test
    fun templateClassifierRejectsUnknownTemplateSet() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            TabGlyphTemplateClassifier(templates = mapOf("0" to listOf("00")))
        }
    }
}
