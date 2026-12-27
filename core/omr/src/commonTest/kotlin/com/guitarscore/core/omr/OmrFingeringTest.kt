package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 圈号指法识别（T-0507）：合成页面上的①–④、无数字空环、实心圆点不误报、
 * 与最近音符的挂接以及目标外数字不产出候选。
 */
class OmrFingeringTest {

    private class Canvas(val w: Int, val h: Int) {
        val px = ByteArray(w * h) { 255.toByte() }

        fun ink(x: Int, y: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = 0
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

        fun disc(cx: Int, cy: Int, r: Int) {
            for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r) ink(x, y)
            }
        }

        fun digit(cx: Int, cy: Int, rows: Array<String>, scale: Int) {
            val dw = rows[0].length * scale
            val dh = rows.size * scale
            val left = cx - dw / 2
            val top = cy - dh / 2
            for (gy in rows.indices) for (gx in rows[gy].indices) {
                if (rows[gy][gx] != '#') continue
                for (sy in 0 until scale) for (sx in 0 until scale) {
                    ink(left + gx * scale + sx, top + gy * scale + sy)
                }
            }
        }

        fun circled(cx: Int, cy: Int, digitRows: Array<String>, r: Int = 13, stroke: Int = 2, scale: Int = 2) {
            ring(cx, cy, r, stroke)
            digit(cx, cy, digitRows, scale)
        }

        fun hLine(x0: Int, y: Int, x1: Int, thickness: Int = 2) {
            for (dy in 0 until thickness) for (x in x0..x1) ink(x, y + dy)
        }

        fun rect(x0: Int, y0: Int, x1: Int, y1: Int, thickness: Int = 3) {
            for (dx in 0 until thickness) {
                for (x in x0 + dx..x1 - dx) {
                    ink(x, y0 + dx)
                    ink(x, y1 - dx)
                }
            }
            for (dy in 0 until thickness) {
                for (y in y0 + dy..y1 - dy) {
                    ink(x0 + dy, y)
                    ink(x1 - dy, y)
                }
            }
        }

        fun image() = GrayImage(w, h, px)
    }

    private val d1 = arrayOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.")
    private val d2 = arrayOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####")
    private val d3 = arrayOf(".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###.")
    private val d4 = arrayOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.")
    private val d5 = arrayOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###.")
    private val d6 = arrayOf(".###.", "#....", "#....", "####.", "#...#", "#...#", ".###.")
    private val d0 = arrayOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.")
    private val d7 = arrayOf("#####", "....#", "...#.", "..#..", "..#..", "..#..", "..#..")
    private val d8 = arrayOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.")
    private val d9 = arrayOf(".###.", "#...#", "#...#", ".####", "....#", "....#", ".###.")

    private fun staffLayout(w: Int, h: Int, pitch: Double = 10.0): PageLayout = PageLayout(
        pageWidth = w,
        pageHeight = h,
        systems = listOf(
            StaffSystem(
                index = 0,
                kind = StaffKind.NOTATION,
                lines = (0 until 5).map { StaffLine(y = 20.0 + it * pitch, thickness = 1) },
                linePitchPx = pitch,
                band = PixelRect(0, 0, w, h),
            ),
        ),
        warnings = emptyList(),
    )

    @Test
    fun detectsCircledOneToFourInOrder() {
        val c = Canvas(220, 80)
        c.circled(28, 40, d1)
        c.circled(72, 40, d2)
        c.circled(116, 40, d3)
        c.circled(160, 40, d4)
        val detector = OmrFingeringDetector()
        val result = detector.detect(c.image(), staffLayout(220, 80))
        assertEquals(listOf(1, 2, 3, 4), result.map { it.finger })
        assertEquals(4, result.size)
        val xs = listOf(28.0, 72.0, 116.0, 160.0)
        for (i in result.indices) {
            assertEquals(xs[i], result[i].centerX, 1.5, "第 $i 个中心 x")
            assertEquals(40.0, result[i].centerY, 1.5, "第 $i 个中心 y")
            assertTrue(result[i].confidence >= detector.config.minDigitConfidence, "置信度应过门限：${result[i].confidence}")
            result[i].bbox.let { assertTrue(abs(it.width - it.height) <= 2) }
        }
    }

    @Test
    fun rejectsSolidDotsEmptyRingsAndOtherDigits() {
        val c = Canvas(260, 80)
        c.disc(25, 40, 10)      // 实心圆点：不是环
        c.ring(70, 40, 12, 2)   // 空环：没有数字
        // 数字 5：不在 1–4 目标内
        c.circled(175, 40, arrayOf("#####", "#....", "#####", "....#", "#####", "....#", "#####"))
        val result = OmrFingeringDetector().detect(c.image())
        assertTrue(result.none { it.finger !in 1..4 })
        assertTrue(result.none { abs(it.centerX - 25.0) < 3.0 || abs(it.centerX - 70.0) < 3.0 })
        assertTrue(result.none { abs(it.centerX - 175.0) < 3.0 }, "数字 5 不应被当成 1–4：$result")
    }

    @Test
    fun attachesToNearestNoteInSameSystem() {
        val c = Canvas(220, 80)
        c.circled(60, 40, d3)
        c.circled(180, 40, d1)
        val layout = staffLayout(220, 80)
        val detector = OmrFingeringDetector()
        val notes = listOf(note(38.0), note(67.0))
        val result = detector.detectForReading(c.image(), layout, notes)
        assertEquals(2, result.size)
        assertEquals(3, result[0].finger)
        assertEquals(1, result[0].noteIndex, "60 号圈离 x=67 的音符更近（且同系统）")
        assertEquals(0, result[0].systemIndex)
        assertEquals(1, result[1].finger)
        assertNull(result[1].noteIndex, "180 号圈离最近音符超过 2.5×线距，应为未匹配候选")
    }

    @Test
    fun doesNotAttachToTabSystemNotes() {
        val c = Canvas(120, 80)
        c.circled(60, 40, d2)
        val tabLayout = PageLayout(
            120, 80,
            listOf(
                StaffSystem(0, StaffKind.TAB, (0 until 6).map { StaffLine(10.0 + it * 8, 1) }, 8.0, PixelRect(0, 0, 120, 80)),
            ),
            emptyList(),
        )
        val tabNote = OmrNotatedNote(
            notehead = OmrNotehead(blob(60.0, 40.0), systemIndex = 0, staffStep = 0),
            measureIndex = 0,
            pitch = null,
            soundingMidi = null,
        )
        val result = OmrFingeringDetector().detectForReading(c.image(), tabLayout, listOf(tabNote))
        // detect 在没有 NOTATION 系统时不拒绝候选，但挂接阶段不把 TAB 音符算作目标。
        assertTrue(result.all { it.noteIndex == null })
    }

    @Test
    fun attachesCircledFingeringsBelowTheStaffBand() {
        // 真页上圆号常排在低音加线下方，会落在系统内容带之外（例：doc02 p0034 的 ④
        // 在带底下方约 1.2×线距）。带上下各多容忍 2×线距后仍应归到最近系统并挂到音符。
        val c = Canvas(220, 140)
        c.circled(60, 75, d3)   // 带底 60 下方 1.5×线距
        c.circled(180, 110, d1) // 带底下方 5×线距：超出容忍，不应挂接
        val layout = PageLayout(
            220, 140,
            listOf(
                StaffSystem(
                    index = 0,
                    kind = StaffKind.NOTATION,
                    lines = (0 until 5).map { StaffLine(y = 20.0 + it * 10.0, thickness = 1) },
                    linePitchPx = 10.0,
                    band = PixelRect(0, 0, 220, 60),
                ),
            ),
            warnings = emptyList(),
        )
        val result = OmrFingeringDetector().detectForReading(c.image(), layout, listOf(note(40.0)))
        assertEquals(2, result.size)
        assertEquals(0, result[0].systemIndex, "带下方的 ③ 仍应归到 system 0")
        assertEquals(0, result[0].noteIndex, "带下方的 ③ 应挂到最近的音符")
        assertNull(result[1].systemIndex, "离带底 5×线距的 ① 不应归到任何系统")
        assertNull(result[1].noteIndex)
    }

    @Test
    fun detectsCircleAttachedToHoldLine() {
        // 真实出版谱常见「③——」：圆环与水平延长线连成同一连通域，整体宽高比远大于方环。
        val c = Canvas(260, 80)
        c.ring(50, 30, 13, 2)
        c.digit(50, 30, d3, 2)
        c.hLine(62, 30, 150, 2)
        c.ring(210, 60, 13, 2)
        c.digit(210, 60, d2, 2)
        c.hLine(110, 60, 198, 2)
        val result = OmrFingeringDetector().detect(c.image())
        assertEquals(listOf(3, 2), result.map { it.finger }, "两个连线的圈都应在延长线两端被检出：$result")
        assertEquals(2, result.size, "相邻滑窗应去重")
        assertEquals(50.0, result[0].centerX, 2.5)
        assertEquals(30.0, result[0].centerY, 2.5)
        assertEquals(210.0, result[1].centerX, 2.5)
    }

    @Test
    fun rejectsUncircledDigitInsideEnclosedStaffWhitespace() {
        // 真实页上谱线/符干/符梁围出的矩形空白里会有未圈的数字（如 0、4 指法），
        // 不能把它当成「圈内数字」产出候选；空洞填充率接近 0.9，应被上限 0.80 排除。
        val c = Canvas(140, 120)
        c.rect(20, 15, 110, 105, 4)
        c.digit(65, 85, d1, 2)
        val result = OmrFingeringDetector().detect(c.image())
        assertTrue(
            result.none { it.centerX in 20.0..110.0 && it.centerY in 15.0..105.0 },
            "矩形空白里的未圈数字不应产出候选：$result",
        )
    }

    @Test
    fun detectsCircledFiveAndSixAsStringNumbers() {
        // 第 28 批：圈内 5–6 是弦号（ADR-013），走单独通道，不能混进左手 1–4。
        val c = Canvas(220, 80)
        c.circled(50, 40, d5)
        c.circled(150, 40, d6)
        val detector = OmrFingeringDetector()
        val circled = detector.detectCircled(c.image(), staffLayout(220, 80))
        assertTrue(circled.fingerings.isEmpty(), "5/6 不应出现在左手通道：${circled.fingerings}")
        assertEquals(listOf(5, 6), circled.stringNumbers.map { it.stringNumber })
        assertEquals(2, circled.stringNumbers.size)
        for ((i, x) in listOf(50.0, 150.0).withIndex()) {
            assertEquals(x, circled.stringNumbers[i].centerX, 1.5, "第 $i 个弦号中心 x")
            assertEquals(40.0, circled.stringNumbers[i].centerY, 1.5, "第 $i 个弦号中心 y")
            assertTrue(
                circled.stringNumbers[i].confidence >= detector.config.minDigitConfidence,
                "置信度应过门限：${circled.stringNumbers[i].confidence}",
            )
        }
        assertTrue(detector.detect(c.image(), staffLayout(220, 80)).isEmpty(), "detect() 仍只产出左手 1–4")
        assertEquals(2, detector.detectStringNumbers(c.image(), staffLayout(220, 80)).size)
    }

    @Test
    fun rejectsOtherCircledDigitsInBothChannels() {
        val c = Canvas(300, 80)
        c.circled(25, 40, d0)
        c.circled(65, 40, d5)
        c.circled(105, 40, d6)
        c.circled(145, 40, d7)
        c.circled(185, 40, d8)
        c.circled(225, 40, d9)
        val circled = OmrFingeringDetector().detectCircled(c.image())
        assertTrue(circled.fingerings.isEmpty(), "0/5–9 都不应进左手通道：${circled.fingerings}")
        assertEquals(listOf(5, 6), circled.stringNumbers.map { it.stringNumber }, "只保留 5/6：${circled.stringNumbers}")
        val xs = circled.stringNumbers.map { it.centerX }
        assertTrue(xs.none { abs(it - 25.0) < 3.0 || abs(it - 145.0) < 3.0 || abs(it - 185.0) < 3.0 || abs(it - 225.0) < 3.0 })
    }

    @Test
    fun attachesCircledStringNumbersToNearestNote() {
        val c = Canvas(220, 80)
        c.circled(60, 40, d5)
        c.circled(180, 40, d6)
        val layout = staffLayout(220, 80)
        val circled = OmrFingeringDetector()
            .detectCircledForReading(c.image(), layout, listOf(note(38.0), note(67.0)))
        assertEquals(listOf(5, 6), circled.stringNumbers.map { it.stringNumber })
        assertEquals(1, circled.stringNumbers[0].noteIndex, "60 号圈离 x=67 的音符更近（且同系统）")
        assertEquals(0, circled.stringNumbers[1].systemIndex)
        assertNull(circled.stringNumbers[1].noteIndex, "180 号圈离最近音符超过 2.5×线距，应为未匹配候选")
        assertTrue(circled.fingerings.isEmpty())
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
        notehead = OmrNotehead(blob(x, 40.0), systemIndex = 0, staffStep = 0),
        measureIndex = 0,
        pitch = null,
        soundingMidi = null,
    )
}
