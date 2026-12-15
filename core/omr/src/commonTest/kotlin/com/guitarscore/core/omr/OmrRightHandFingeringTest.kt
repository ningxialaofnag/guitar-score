package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 右手字母候选识别（T-0507 第 21 批）：合成页面上的 p/i/m/a、带点 i 的点合并、
 * 数字/实心符头/无点竖笔不误报，以及横向最近挂接。
 *
 * 字形点阵取自 Times New Roman 38 pt 的低分辨率栅格（与真实页上的印刷字形同形），
 * 这样既不依赖平台字体库，也能覆盖模板分类与尺寸/笔画门限。
 */
class OmrRightHandFingeringTest {

    private class Canvas(val w: Int, val h: Int) {
        val px = ByteArray(w * h) { 255.toByte() }

        fun ink(x: Int, y: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = 0
        }

        fun glyph(left: Int, top: Int, rows: Array<String>) {
            for (gy in rows.indices) for (gx in rows[gy].indices) {
                if (rows[gy][gx] == '#') ink(left + gx, top + gy)
            }
        }

        fun scaled(left: Int, top: Int, rows: Array<String>, scale: Int) {
            for (gy in rows.indices) for (gx in rows[gy].indices) {
                if (rows[gy][gx] != '#') continue
                for (sy in 0 until scale) for (sx in 0 until scale) {
                    ink(left + gx * scale + sx, top + gy * scale + sy)
                }
            }
        }

        fun hLine(x0: Int, x1: Int, y: Int) {
            for (x in x0..x1) ink(x, y)
        }

        fun image() = GrayImage(w, h, px)
    }

    // Times New Roman 38 pt 的 p / i / m / a 栅格（pitch=20 px 时高度约 0.9–1.35× 线距）。
    private val glyphP = arrayOf(
        "....##...#####....", ".#####..#######...", "######.#....####..", "...####......####.",
        "...###.......####.", "...###........###.", "...###........####", "...###........####",
        "...###........####", "...###........####", "...###........####", "...###........###.",
        "...###........###.", "...###........###.", "...###.......###..", "...####......##...",
        "...#####....##....", "...###.######.....", "...###............", "...###............",
        "...###............", "...###............", "...###............", "...###............",
        "..#####...........", "#########.........",
    )

    private val glyphI = arrayOf(
        "...###...", "...###...", "...###...", ".........", ".........", ".........",
        ".........", ".........", ".........", "....##...", ".#####...", "######...",
        "...###...", "...###...", "...###...", "...###...", "...###...", "...###...",
        "...###...", "...###...", "...###...", "...###...", "...###...", "...###...",
        "...###...", "..#####..", "#########",
    )

    private val glyphM = arrayOf(
        "....##....####......####.....", "..####..#######...########...", "######.##...####.##....###...",
        "...####......#####.....####..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "..#####......####......#####.", ".########..########..########",
    )

    private val glyphA = arrayOf(
        "....######......", "..###...####....", "..##.....###....", ".###......###...",
        ".###......###...", "..##......###...", ".........####...", "......###.###...",
        "....###...###...", "...##.....###...", ".###......###...", ".###......###...",
        "####......###...", "####......###...", "####.....####...", ".####...#####..#",
        ".#######..#####.", "..#####....###..",
    )

    // 5×7 手绘数字 2 / 1（放大 3 倍后与字母同高），用来验证数字不会被当字母。
    private val digit2 = arrayOf(
        ".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####",
    )
    private val digit1 = arrayOf(
        "..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.",
    )
    private val bareIStem = arrayOf(
        "....##...", ".#####...", "######...", "...###...", "...###...", "...###...",
        "...###...", "...###...", "...###...", "...###...", "...###...", "...###...",
        "...###...", "...###...", "...###...", "..#####..", "#########",
    )

    private fun staffLayout(w: Int, h: Int, pitch: Double = 20.0): PageLayout = PageLayout(
        pageWidth = w,
        pageHeight = h,
        systems = listOf(
            StaffSystem(
                index = 0,
                kind = StaffKind.NOTATION,
                lines = (0 until 5).map { StaffLine(y = 120.0 + it * pitch, thickness = 1) },
                linePitchPx = pitch,
                band = PixelRect(0, 0, w, h),
            ),
        ),
        warnings = emptyList(),
    )

    private fun blob(x: Double, y: Double) = OmrBlob(
        id = 0,
        channel = OmrSegChannel.NOTEHEAD,
        rect = PixelRect((x - 3).toInt(), (y - 3).toInt(), (x + 3).toInt(), (y + 3).toInt()),
        area = 20,
        centroidX = x,
        centroidY = y,
        meanProbability = 0.9,
        peakProbability = 0.95f,
    )

    private fun note(x: Double, y: Double = 140.0) = OmrNotatedNote(
        notehead = OmrNotehead(blob(x, y), systemIndex = 0, staffStep = 0),
        measureIndex = 0,
        pitch = null,
        soundingMidi = null,
    )

    private fun staffCanvas(): Canvas {
        val c = Canvas(300, 260)
        for (y in 120..200 step 20) c.hLine(0, 299, y)
        return c
    }

    @Test
    fun detectsPimaLettersAboveAndBelowStaff() {
        val c = staffCanvas()
        c.glyph(40, 62, glyphM)
        c.glyph(90, 51, glyphI)
        c.glyph(130, 60, glyphA)
        c.glyph(175, 52, glyphP)
        c.glyph(40, 210, glyphP)
        c.glyph(95, 218, glyphA)

        val layout = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        val result = detector.detect(c.image(), layout)
        assertEquals(6, result.size, "应在上/下两侧各检出 3 个字母：$result")
        val expected = listOf(
            Triple("m", 54.0, true), Triple("i", 94.0, true), Triple("a", 138.0, true), Triple("p", 184.0, true),
            Triple("p", 49.0, false), Triple("a", 103.0, false),
        )
        for ((letter, cx, above) in expected) {
            val hit = result.minByOrNull { kotlin.math.abs(it.centerX - cx) }
            assertTrue(hit != null && kotlin.math.abs(hit.centerX - cx) <= 3.0, "x≈$cx 应有候选：$result")
            assertEquals(letter, hit.letter, "x≈$cx 应识别为 $letter")
            if (above) assertTrue(hit.centerY < 120.0, "x≈$cx 应在谱表上方：${hit.centerY}")
            else assertTrue(hit.centerY > 200.0, "x≈$cx 应在谱表下方：${hit.centerY}")
            assertTrue(hit.confidence >= detector.config.minLetterConfidence, "置信度应过门限：${hit.confidence}")
            assertNull(hit.noteIndex, "纯 detect 不挂接音符")
            assertTrue(hit.bbox.left >= 0 && hit.bbox.right <= 300 && hit.bbox.top >= 0 && hit.bbox.bottom <= 260)
        }
    }

    @Test
    fun rejectsDigitsSolidBlobsAndUndottedStem() {
        val c = staffCanvas()
        c.scaled(40, 60, digit2, 3)         // 数字 2：分类为拒绝类
        c.scaled(90, 60, digit1, 3)         // 数字 1
        c.glyph(150, 60, bareIStem)         // 没有点的竖笔：不是 i
        // 实心符头（18×13 椭圆）：笔画太粗，应被平均笔画深度门限排除
        for (y in 0 until 13) for (x in 0 until 18) {
            val nx = (x - 8.5) / 9.0
            val ny = (y - 6.0) / 6.5
            if (nx * nx + ny * ny <= 1.0) c.ink(200 + x, 60 + y)
        }
        val detector = OmrRightHandFingeringDetector()
        val result = detector.detect(c.image(), staffLayout(300, 260))
        assertTrue(result.isEmpty(), "数字、实心符头与无点竖笔都不应产出右手字母：$result")
    }

    @Test
    fun attachesToNearestNoteOutsideStaff() {
        val c = staffCanvas()
        c.glyph(50, 62, glyphM)
        c.glyph(170, 210, glyphP)
        val layout = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        val notes = listOf(note(67.0), note(180.0))
        val result = detector.detectForReading(c.image(), layout, notes)
        assertEquals(2, result.size)
        val above = result.first { it.centerY < 120.0 }
        val below = result.first { it.centerY > 200.0 }
        assertEquals("m", above.letter)
        assertEquals(0, above.noteIndex, "谱表上方的 m 离 x=67 的音符最近")
        assertEquals("p", below.letter)
        assertEquals(1, below.noteIndex, "谱表下方的 p 离 x=180 的音符最近")
        assertEquals(0, above.systemIndex)
        assertEquals(0, below.systemIndex)
    }

    @Test
    fun doesNotAttachToTabNotesOrNonNotationLayouts() {
        val c = staffCanvas()
        c.glyph(50, 62, glyphM)
        val notation = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        // 只有 TAB 系统时 detect 返回空（不识别非五线谱系统）
        val tabLayout = PageLayout(
            300, 260,
            listOf(
                StaffSystem(0, StaffKind.TAB, (0 until 6).map { StaffLine(120.0 + it * 16.0, 1) }, 16.0, PixelRect(0, 0, 300, 260)),
            ),
            emptyList(),
        )
        assertTrue(detector.detect(c.image(), tabLayout).isEmpty())
        // 有 NOTATION 系统的版面里，挂接阶段不会把 TAB 音符当目标
        val mixed = PageLayout(
            300, 260,
            listOf(
                StaffSystem(0, StaffKind.NOTATION, (0 until 5).map { StaffLine(120.0 + it * 20.0, 1) }, 20.0, PixelRect(0, 0, 300, 260)),
                StaffSystem(1, StaffKind.TAB, (0 until 6).map { StaffLine(220.0 + it * 6.0, 1) }, 6.0, PixelRect(0, 200, 300, 260)),
            ),
            emptyList(),
        )
        val tabNote = OmrNotatedNote(
            notehead = OmrNotehead(blob(54.0, 140.0), systemIndex = 1, staffStep = 0),
            measureIndex = 0,
            pitch = null,
            soundingMidi = null,
        )
        val result = detector.detectForReading(c.image(), mixed, listOf(tabNote))
        assertTrue(result.isNotEmpty(), "NOTATION 版面应有 m 候选")
        assertTrue(result.all { it.noteIndex == null }, "TAB 音符不参与挂接：$result")
        // 同时也验证纯 NOTATION 版面能正常挂接
        val ok = detector.detectForReading(c.image(), notation, listOf(note(54.0)))
        assertTrue(ok.isNotEmpty() && ok.first().noteIndex == 0)
    }
}
