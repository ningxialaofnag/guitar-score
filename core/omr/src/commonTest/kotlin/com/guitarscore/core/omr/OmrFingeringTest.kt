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

        fun image() = GrayImage(w, h, px)
    }

    private val d1 = arrayOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.")
    private val d2 = arrayOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####")
    private val d3 = arrayOf(".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###.")
    private val d4 = arrayOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.")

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
        val result = OmrFingeringDetector().detect(c.image(), staffLayout(220, 80))
        assertEquals(listOf(1, 2, 3, 4), result.map { it.finger })
        assertEquals(4, result.size)
        val xs = listOf(28.0, 72.0, 116.0, 160.0)
        for (i in result.indices) {
            assertEquals(xs[i], result[i].centerX, 1.5, "第 $i 个中心 x")
            assertEquals(40.0, result[i].centerY, 1.5, "第 $i 个中心 y")
            assertTrue(result[i].confidence >= 0.55, "置信度应过门限：${result[i].confidence}")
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
