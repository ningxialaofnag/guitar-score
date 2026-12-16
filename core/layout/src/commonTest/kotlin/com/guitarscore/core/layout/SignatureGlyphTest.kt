package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Score
import com.guitarscore.contract.TimeSignature
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6j：调号/拍号的系统前缀。
 *
 * 覆盖：行首拍号（曲首）与调号（每行重复）；线位顺序（高音谱号升/降号）；
 * 小节中途变化与小节线/首列之间的间距下限；取消调号画还原号；无签名谱面几何不变；
 * 四档标注层级都发射（签名决定音高/节拍，不是指法提示）。
 */
class SignatureGlyphTest {

    private val rules = LayoutRules.PAGE
    private val space = rules.space_px

    private fun layout(score: Score, annotation: AnnotationLevel = AnnotationLevel.FULL) =
        buildLayout(score, annotation = annotation)

    private fun Glyph.centerX(): Double = x + width / 2.0
    private fun Glyph.centerY(): Double = y + height / 2.0

    private fun staffBottomLineY(glyphs: List<Glyph>): Double =
        glyphs.filter { it.kind == "staff_line" }.maxOf { it.y + it.height / 2.0 }

    private fun stepOf(glyph: Glyph, glyphs: List<Glyph>): Double =
        (staffBottomLineY(glyphs) - glyph.centerY()) * 2.0 / space

    @Test
    fun timeSignatureIsDrawnAtTheStartAsTwoStackedDigits() {
        val result = layout(simpleScore(4))
        val glyphs = result.system(0).glyphs
        val times = glyphs.filter { it.kind == "time_signature" }
        assertEquals(2, times.size, "4/4 只需上下两个数字字形")
        assertEquals(listOf("4", "4"), times.map { it.text })

        val upper = times.minBy { it.y + it.height / 2.0 }
        val lower = times.maxBy { it.y + it.height / 2.0 }
        val staffBottom = staffBottomLineY(glyphs)
        assertEquals(staffBottom - 3.0 * space, upper.centerY(), 1e-9, "分子居中于五线谱上半部")
        assertEquals(staffBottom - 1.0 * space, lower.centerY(), 1e-9, "分母居中于五线谱下半部")
        assertEquals(upper.x, lower.x, 1e-9, "分子/分母上下对齐")
        assertEquals(rules.time_signature_digit_width_spaces * space, upper.width, 1e-9)
        assertEquals(rules.time_signature_number_height_spaces * space, upper.height, 1e-9)

        // 行首：谱号盒右缘之后、首列之前；首列让过签名。
        val clef = glyphs.single { it.kind == "clef" }
        assertTrue(times.all { it.x >= clef.x + clef.width }, "拍号不得压在谱号上")
        assertTrue(times.all { it.x + it.width < result.eventX(0) }, "拍号不得压到首列")
        assertEquals(
            rules.page_margin_px + (
                rules.system_indent_spaces +
                    rules.signature_gap_after_clef_spaces +
                    rules.time_signature_digit_width_spaces
                ) * space,
            result.eventX(0),
            1e-9,
            "首列中心 = 谱线起点 + 谱号占位 + 签名占位（默认规则）",
        )
    }

    @Test
    fun timeSignatureIsNotRepeatedOnEverySystem() {
        val result = layout(simpleScore(60))
        assertTrue(result.system_count > 1, "60 小节应产生多行")
        val total = (0 until result.system_count).sumOf { index ->
            result.system(index).glyphs.count { it.kind == "time_signature" }
        }
        assertEquals(2, total, "拍号只在曲首画一次（上下两个数字），后续行首不重复")
        assertTrue(
            result.system(0).glyphs.any { it.kind == "time_signature" },
            "曲首行应有拍号",
        )
        for (index in 1 until result.system_count) {
            assertTrue(
                result.system(index).glyphs.none { it.kind == "time_signature" },
                "system $index 行首不应重复拍号",
            )
        }
    }

    @Test
    fun keySignatureIsDrawnOnEverySystemStartWithTrebleSharpPositions() {
        val score = simpleScore(60).copy(
            key_signatures = listOf(KeySignature(measure_index = 0, fifths = 2, mode = KeyMode.MAJOR)),
        )
        val result = layout(score)
        assertTrue(result.system_count > 1)
        for (index in 0 until result.system_count) {
            val system = result.system(index)
            val keys = system.glyphs.filter { it.kind == "key_signature" }
            assertEquals(2, keys.size, "system $index 应重复 D 大调的两个升号")
            assertEquals(listOf("sharp", "sharp"), keys.map { it.text })
            assertEquals(8.0, stepOf(keys[0], system.glyphs), 1e-9, "高音谱号升号线位 F5")
            assertEquals(5.0, stepOf(keys[1], system.glyphs), 1e-9, "高音谱号升号线位 C5")
            // 行首：谱号右缘之后、首列之前（第一行还有拍号，调号在拍号之前）。
            val clef = system.glyphs.single { it.kind == "clef" }
            assertTrue(keys.all { it.x >= clef.x + clef.width })
            assertTrue(keys.all { it.x + it.width < system.event_x.first() })
        }
        val first = result.system(0).glyphs
        val keyEnd = first.filter { it.kind == "key_signature" }.maxOf { it.x + it.width }
        val timeStart = first.filter { it.kind == "time_signature" }.minOf { it.x }
        assertTrue(keyEnd < timeStart, "调号应在拍号之前")
    }

    @Test
    fun flatSignatureUsesTrebleFlatPositions() {
        val score = simpleScore(4).copy(
            key_signatures = listOf(KeySignature(measure_index = 0, fifths = -3, mode = KeyMode.MAJOR)),
            time_signatures = emptyList(),
        )
        val system = layout(score).system(0)
        val keys = system.glyphs.filter { it.kind == "key_signature" }
        assertEquals(listOf("flat", "flat", "flat"), keys.map { it.text })
        assertEquals(4.0, stepOf(keys[0], system.glyphs), 1e-9, "降号线位 B4")
        assertEquals(7.0, stepOf(keys[1], system.glyphs), 1e-9, "降号线位 E5")
        assertEquals(3.0, stepOf(keys[2], system.glyphs), 1e-9, "降号线位 A4")
        // 没有拍号时首列只需让过调号组。
        assertEquals(
            rules.page_margin_px + (
                rules.system_indent_spaces + rules.signature_gap_after_clef_spaces +
                    3 * rules.key_signature_symbol_width_spaces +
                    2 * rules.key_signature_symbol_gap_spaces
                ) * space,
            system.event_x.first(),
            1e-9,
        )
    }

    @Test
    fun keyChangeMidSystemDrawsNewSignatureAfterBarlineAndWidensTheGap() {
        val score = simpleScore(2).copy(
            key_signatures = listOf(
                KeySignature(measure_index = 0, fifths = 1, mode = KeyMode.MAJOR),
                KeySignature(measure_index = 1, fifths = 2, mode = KeyMode.MAJOR),
            ),
        )
        val result = layout(score)
        assertEquals(1, result.system_count, "两小节应同行，才能验证小节中途变化")
        val system = result.system(0)
        val keys = system.glyphs.filter { it.kind == "key_signature" }
        // 行首 1 个升号 + 第 2 小节 2 个升号。
        assertEquals(listOf("sharp", "sharp", "sharp"), keys.map { it.text })
        val firstColumnX = result.eventX(4)
        val midKeys = keys.filter { it.x > result.eventX(3) }
        assertEquals(2, midKeys.size, "第 2 小节应画两个新升号")
        val barline = system.glyphs.first { it.kind == "barline" }
        assertTrue(
            barline.x < midKeys.minOf { it.x },
            "小节中途的调号必须在小节线之后（barline=${barline.x}）",
        )
        assertTrue(
            midKeys.maxOf { it.x + it.width } < firstColumnX,
            "新调号必须在该小节首列之前",
        )
        assertTrue(
            firstColumnX - result.eventX(3) > 5.0 * space,
            "签名变化处间距应被抬高（实际 ${(firstColumnX - result.eventX(3)) / space} space）",
        )
    }

    @Test
    fun keyChangeToNoAccidentalsDrawsNaturalsToCancel() {
        val score = simpleScore(2).copy(
            key_signatures = listOf(
                KeySignature(measure_index = 0, fifths = 2, mode = KeyMode.MAJOR),
                KeySignature(measure_index = 1, fifths = 0, mode = KeyMode.MAJOR),
            ),
        )
        val system = layout(score).system(0)
        val keys = system.glyphs.filter { it.kind == "key_signature" }
        assertEquals(listOf("sharp", "sharp", "natural", "natural"), keys.map { it.text })
        val naturals = keys.filter { it.text == "natural" }
        assertEquals(8.0, stepOf(naturals[0], system.glyphs), 1e-9, "取消按旧升号线位 F5 画还原号")
        assertEquals(5.0, stepOf(naturals[1], system.glyphs), 1e-9, "取消按旧升号线位 C5 画还原号")
        // 新调号生效后没有升号，乐理上的事件仍按原样（本夹具不改 accidental_display）。
    }

    @Test
    fun timeChangeMidSystemDrawsNewTimeSignatureAndWidensTheGap() {
        val score = simpleScore(2).copy(
            time_signatures = listOf(
                TimeSignature(measure_index = 0, beats = 4, beat_type = 4),
                TimeSignature(measure_index = 1, beats = 3, beat_type = 4),
            ),
        )
        val result = layout(score)
        assertEquals(1, result.system_count, "两小节应同行")
        val system = result.system(0)
        val times = system.glyphs.filter { it.kind == "time_signature" }
        assertEquals(4, times.size, "行首 4/4 + 第 2 小节 3/4 各两个数字")
        val texts = times.map { it.text }.toSet()
        assertEquals(setOf("4", "3"), texts)
        val secondMeasureX = result.eventX(4)
        val midTimes = times.filter { it.x > result.eventX(3) }
        assertEquals(2, midTimes.size)
        assertEquals(setOf("3", "4"), midTimes.map { it.text }.toSet(), "第 2 小节应画 3/4")
        assertTrue(system.glyphs.first { it.kind == "barline" }.x < midTimes.minOf { it.x })
        assertTrue(midTimes.maxOf { it.x + it.width } < secondMeasureX)
        assertTrue(
            secondMeasureX - result.eventX(3) > 4.0 * space,
            "拍号变化处间距应被抬高（实际 ${(secondMeasureX - result.eventX(3)) / space} space）",
        )
    }

    @Test
    fun scoreWithoutSignaturesHasNoSignatureGlyphsAndKeepsClefOnlyIndent() {
        val score = simpleScore(4).copy(
            key_signatures = emptyList(),
            time_signatures = emptyList(),
        )
        val result = layout(score)
        val glyphs = result.system(0).glyphs
        assertTrue(glyphs.none { it.kind == "key_signature" || it.kind == "time_signature" })
        assertEquals(
            rules.page_margin_px + rules.system_indent_spaces * space,
            result.eventX(0),
            1e-9,
            "无签名时首列仍只让过谱号",
        )
    }

    @Test
    fun signaturesAreEmittedAtEveryAnnotationLevel() {
        val score = simpleScore(2).copy(
            key_signatures = listOf(KeySignature(measure_index = 0, fifths = 1, mode = KeyMode.MAJOR)),
        )
        // 仅六线谱不画五线谱侧的调号/拍号（整改 A-2）；其余档仍要画。
        for (level in AnnotationLevel.entries.filter { it.showsStaff }) {
            val glyphs = layout(score, annotation = level).system(0).glyphs
            assertEquals(1, glyphs.count { it.kind == "key_signature" }, "level=$level 仍要画调号")
            assertEquals(2, glyphs.count { it.kind == "time_signature" }, "level=$level 仍要画拍号")
        }
        val tabOnly = layout(score, annotation = AnnotationLevel.TAB_ONLY).system(0).glyphs
        assertEquals(0, tabOnly.count { it.kind == "key_signature" }, "仅六线谱不画五线谱调号")
        assertEquals(0, tabOnly.count { it.kind == "time_signature" }, "仅六线谱不画五线谱拍号")
    }

    @Test
    fun activeSignaturesFollowTheLastEntryAtOrBeforeEachMeasure() {
        val score = simpleScore(4).copy(
            key_signatures = listOf(
                KeySignature(measure_index = 2, fifths = -1, mode = KeyMode.MAJOR),
                KeySignature(measure_index = 0, fifths = 3, mode = KeyMode.MAJOR),
            ),
            time_signatures = listOf(
                TimeSignature(measure_index = 0, beats = 4, beat_type = 4),
                TimeSignature(measure_index = 2, beats = 6, beat_type = 8),
            ),
        )
        val context = SignatureContext(score, rules)
        assertEquals(3, context.activeKeyFifths(0))
        assertEquals(3, context.activeKeyFifths(1))
        assertEquals(-1, context.activeKeyFifths(2), "未排序的条目应按 measure_index 生效")
        assertEquals(4, context.activeTime(1)?.beats)
        assertEquals(6, context.activeTime(2)?.beats)
        assertNull(context.keyChangeAt(1), "没有变化条目的小节不画变化")
        assertNotNull(context.keyChangeAt(2))
        val flatKey = context.systemStartKey(2)
        assertEquals(1, flatKey?.symbols?.size ?: 0, "系统行首应重复生效的 1 个降号")
        assertEquals("flat", flatKey?.symbols?.first()?.wire)
    }
}
