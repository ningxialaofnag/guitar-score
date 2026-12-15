package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 未圈左手数字 0–4 识别（T-0507 第 29 批）：合成页面上的数字、5–9 与圈内数字不产出、
 * 右手字母（p、带点 i）与反复记号句点拒绝、相邻字形（罗马数字/多位数字）拒绝、挂接最近音符。
 */
class OmrUncircledFingerTest {

    private class Canvas(val w: Int, val h: Int) {
        val px = ByteArray(w * h) { 255.toByte() }

        fun ink(x: Int, y: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = 0
        }

        fun glyph(left: Int, top: Int, rows: Array<String>, scale: Int = 1) {
            for (gy in rows.indices) for (gx in rows[gy].indices) {
                if (rows[gy][gx] != '#') continue
                for (sy in 0 until scale) for (sx in 0 until scale) {
                    ink(left + gx * scale + sx, top + gy * scale + sy)
                }
            }
        }

        fun digit(cx: Int, cy: Int, rows: Array<String>, scale: Int) {
            val dw = rows[0].length * scale
            val dh = rows.size * scale
            val left = cx - dw / 2
            val top = cy - dh / 2
            glyph(left, top, rows, scale)
        }

        fun ring(cx: Int, cy: Int, rOuter: Int, stroke: Int) {
            for (y in cy - rOuter - 1..cy + rOuter + 1) {
                for (x in cx - rOuter - 1..cx + rOuter + 1) {
                    val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                    val rOut = rOuter.toDouble()
                    val rIn = (rOuter - stroke).toDouble()
                    if (d <= rOut * rOut && d >= rIn * rIn) ink(x, y)
                }
            }
        }

        fun image() = GrayImage(w, h, px)
    }

    private val d0 = arrayOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.")
    private val d1 = arrayOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.")
    private val d2 = arrayOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####")
    private val d3 = arrayOf(".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###.")
    private val d4 = arrayOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.")
    private val d5 = arrayOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###.")
    private val d6 = arrayOf(".###.", "#....", "#....", "####.", "#...#", "#...#", ".###.")
    private val d7 = arrayOf("#####", "....#", "...#.", "..#..", "..#..", "..#..", "..#..")
    private val d8 = arrayOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.")
    private val d9 = arrayOf(".###.", "#...#", "#...#", ".####", "....#", "....#", ".###.")

    // Times New Roman 38 pt 的 p 栅格（与 OmrRightHandFingeringTest 同形）。
    private val glyphP = arrayOf(
        "....##...#####....", ".#####..#######...", "######.#....####..", "...####......####.",
        "...###.......####.", "...###........###.", "...###........####", "...###........####",
        "...###........####", "...###........####", "...###........####", "...###........###.",
        "...###........###.", "...###........###.", "...###.......###..", "...####......##...",
        "...#####....##....", "...###.######.....", "...###............", "...###............",
        "...###............", "...###............", "...###............", "...###............",
        "..#####...........", "#########.........",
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

    @Test
    fun detectsUncircledZeroToFourAboveStaffInOrder() {
        val c = Canvas(720, 300)
        val xs = listOf(60, 200, 340, 480, 620)
        val digits = listOf(d0, d1, d2, d3, d4)
        for (i in xs.indices) c.digit(xs[i], 54, digits[i], 4)
        val detector = OmrUncircledFingerDetector()
        val result = detector.detect(c.image(), staffLayout(720, 300))
        assertEquals(listOf(0, 1, 2, 3, 4), result.map { it.finger }, "应按阅读顺序检出 0–4：$result")
        assertEquals(5, result.size)
        for (i in xs.indices) {
            assertEquals(xs[i].toDouble(), result[i].centerX, 2.5, "第 $i 个中心 x")
            assertEquals(54.0, result[i].centerY, 2.5, "第 $i 个中心 y")
            assertTrue(
                result[i].confidence >= detector.config.minDigitConfidence,
                "置信度应过门限：${result[i].confidence}",
            )
            assertEquals(0, result[i].systemIndex)
        }
    }

    @Test
    fun acceptsDigitOnlyOnePitchTall() {
        // OSMD/GAPS 渲染页的数字高 20 px、线距 20 px（恰好 1.0 倍线距）：旧下限 1.05 正好
        // 把所有 20 px 高的「1」「2」挡在门外（数字 1 召回只有 49% 的主因，第 32 批）。
        val canvas = Canvas(640, 400)
        for (line in 0 until 5) {
            for (x in 40 until 600) {
                canvas.ink(x, 120 + line * 20)
                canvas.ink(x, 121 + line * 20)
            }
        }
        // 与 GAPS g04 实测字形同高同粗的 Times 风格「1」（7×20 px，线距 20 px，恰好 1.0 倍）。
        val one = arrayOf(
            "..###..", "#####..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..",
            "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..",
            "..###..", "..###..", "..###..", "#######",
        )
        canvas.glyph(300, 60, one, scale = 1)

        val found = OmrUncircledFingerDetector().detect(canvas.image(), staffLayout(640, 400))

        assertEquals(listOf(1), found.map { it.finger }, "1.0 倍线距高的 1 应被接受：$found")
    }

    @Test
    fun rejectsFiveToNine() {
        val c = Canvas(720, 300)
        val xs = listOf(60, 200, 340, 480, 620)
        val digits = listOf(d5, d6, d7, d8, d9)
        for (i in xs.indices) c.digit(xs[i], 54, digits[i], 4)
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(720, 300))
        assertTrue(result.isEmpty(), "5–9 不是左手手指，不应产出候选：$result")
    }

    @Test
    fun circledDigitsAreNotDuplicatedIntoUncircledChannel() {
        // 圈内 ⑤ 的数字本身落在圆形空洞里；未圈通道要跳过它，避免同一标记出现两次。
        val c = Canvas(400, 300)
        c.ring(100, 50, 13, 2)
        c.digit(100, 50, d2, 3)
        c.digit(280, 54, d4, 4)
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(400, 300))
        assertEquals(listOf(4), result.map { it.finger }, "只应留下未圈的 4：$result")
        assertTrue(abs(result.single().centerX - 280.0) < 2.5)
    }

    @Test
    fun rejectsRightHandLetterP() {
        val c = Canvas(500, 300)
        c.glyph(60, 30, glyphP)
        c.digit(300, 54, d2, 4)
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(500, 300))
        assertEquals(listOf(2), result.map { it.finger }, "小写 p 是右手字母，不能当数字 0：$result")
        assertTrue(abs(result.single().centerX - 300.0) < 2.5)
    }

    @Test
    fun rejectsDigitWithDotAboveAsLetterI() {
        val c = Canvas(500, 300)
        c.digit(100, 54, d1, 4)
        // 正上方间隔约 0.35×线距的小点 → 带点的字母 i。
        c.glyph(97, 24, arrayOf("####", "####", "####", "####"), 1)
        c.digit(300, 54, d1, 4)
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(500, 300))
        assertEquals(1, result.size, "带点的 1 应被当成字母 i 拒绝：$result")
        assertTrue(abs(result.single().centerX - 300.0) < 2.5)
    }

    @Test
    fun rejectsDigitFollowedByRepeatEndingPeriod() {
        val c = Canvas(500, 300)
        c.digit(100, 54, d1, 4)
        // 右下角句点：反复记号的「1.」，不是指法。
        c.glyph(114, 58, arrayOf("####", "####", "####", "####"), 1)
        c.digit(300, 54, d3, 4)
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(500, 300))
        assertEquals(listOf(3), result.map { it.finger }, "「1.」是反复记号，不应产出候选：$result")
        assertTrue(abs(result.single().centerX - 300.0) < 2.5)
    }

    @Test
    fun rejectsDigitHorizontallyAdjacentToAnotherGlyph() {
        // 罗马数字「VII」/多位小节号的「1」与相邻字形贴得很近；真实指法数字间隔约 2.5–3×线距。
        val c = Canvas(600, 300)
        c.digit(100, 54, d1, 4)
        c.digit(122, 54, d1, 4) // 间隙 2 px ≈ 0.1×线距
        c.digit(420, 54, d2, 4)
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(600, 300))
        assertEquals(listOf(2), result.map { it.finger }, "紧邻字形应整组拒绝，只留独立的 2：$result")
        assertTrue(abs(result.single().centerX - 420.0) < 2.5)
    }

    @Test
    fun keepsAdjacentDigitsDirectlyAboveNoteColumns() {
        // 第 34 批：密集十六分音符的指法横向也紧挨着（间隙 0.1–1 倍线距），和多位小节号
        // 无法靠间距区分；直接排在音符列上方（横向 ≤0.8 倍线距）的保留，其余仍整组拒绝。
        val c = Canvas(600, 300)
        c.digit(100, 54, d1, 4)
        c.digit(122, 54, d1, 4) // 间隙 2 px ≈ 0.1×线距
        c.digit(300, 54, d3, 4)
        c.digit(322, 54, d4, 4)
        val columns = listOf(
            OmrFingerNoteColumn(104.0, 130.0),
            OmrFingerNoteColumn(126.0, 130.0),
        )
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(600, 300), columns)
        assertEquals(
            listOf(1, 1),
            result.map { it.finger },
            "只有音符列上方的相邻 1/1 保留，x=300 那组小节号仍应拒绝：$result",
        )
    }

    @Test
    fun rejectsDigitNextToANonDigitGlyphEvenAboveNoteColumn() {
        // 第 34 批：速度/表情文字落在音符列上方时，相邻字形是字母而不是数字；
        // 相邻字形不能全部分类成 0–4 的，仍按词语拒绝。
        val c = Canvas(600, 300)
        c.digit(100, 54, d1, 4)
        val xShape = arrayOf(
            "#.....#", "##...##", ".##.##.", "..###..", "..###..", ".##.##.", "##...##", "#.....#",
        )
        c.glyph(112, 42, xShape, 3)
        val columns = listOf(OmrFingerNoteColumn(104.0, 130.0))
        val result = OmrUncircledFingerDetector().detect(c.image(), staffLayout(600, 300), columns)
        assertTrue(result.isEmpty(), "相邻的非数字字形应让这组字形被拒绝：$result")
    }

    @Test
    fun attachesToNearestNoteOfSameSystem() {
        val c = Canvas(600, 300)
        c.digit(300, 54, d2, 4)
        val layout = staffLayout(600, 300)
        val result = OmrUncircledFingerDetector()
            .detectForReading(c.image(), layout, listOf(note(292.0), note(420.0)))
        assertEquals(1, result.size)
        assertEquals(0, result[0].noteIndex, "应挂到 x=292 的最近音符")
        assertEquals(0, result[0].systemIndex)
    }

    @Test
    fun unmatchedCandidateKeepsNullNoteIndex() {
        val c = Canvas(600, 300)
        c.digit(300, 54, d2, 4)
        val layout = staffLayout(600, 300)
        val result = OmrUncircledFingerDetector()
            .detectForReading(c.image(), layout, listOf(note(420.0)))
        assertEquals(1, result.size)
        assertNull(result[0].noteIndex, "水平距离超过 2.5×线距的候选应为未匹配")
        assertNotNull(result[0].systemIndex, "纯字形仍应归到最近的五线谱系统")
    }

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

    private fun note(x: Double) = OmrNotatedNote(
        notehead = OmrNotehead(blob(x, 150.0), systemIndex = 0, staffStep = 0),
        measureIndex = 0,
        pitch = null,
        soundingMidi = null,
    )
}
