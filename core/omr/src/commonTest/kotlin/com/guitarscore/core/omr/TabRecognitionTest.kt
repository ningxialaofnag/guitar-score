package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TabRecognitionTest {

    // ── 测试用 5×7 点阵字形（只用于画合成页；与模板字体无关）──────────────────

    private class Canvas(val width: Int, val height: Int) {
        val pixels = IntArray(width * height) { 255 }

        fun fillRect(left: Int, top: Int, right: Int, bottom: Int, value: Int) {
            for (y in maxOf(0, top) until minOf(height, bottom)) {
                for (x in maxOf(0, left) until minOf(width, right)) pixels[y * width + x] = value
            }
        }

        fun hline(y: Int, x0: Int, x1: Int, thickness: Int = 1, value: Int = 0) {
            fillRect(x0, y, x1 + 1, y + thickness, value)
        }

        fun glyph(pattern: List<String>, x: Int, top: Int, scale: Int, halo: Int = 2) {
            val glyphWidth = pattern.first().length * scale
            val glyphHeight = pattern.size * scale
            fillRect(x - halo, top - halo, x + glyphWidth + halo, top + glyphHeight + halo, 255)
            for (row in pattern.indices) {
                for (col in pattern[row].indices) {
                    if (pattern[row][col] != '1') continue
                    fillRect(
                        x + col * scale,
                        top + row * scale,
                        x + col * scale + scale,
                        top + row * scale + scale,
                        0,
                    )
                }
            }
        }

        fun text(text: String, x: Int, top: Int, scale: Int = 2): Int {
            var cursor = x
            for (ch in text) {
                glyph(TabTestGlyphs.digits.getValue(ch), cursor, top, scale)
                cursor += 6 * scale
            }
            return cursor
        }

        /** 圈号：白底 + 粗边框圆环（用方环近似），环心在 (cx, cy)。 */
        fun ringedDigit(ch: Char, cx: Int, cy: Int, size: Int = 20, thickness: Int = 2, scale: Int = 2) {
            val left = cx - size / 2
            val top = cy - size / 2
            fillRect(left - 2, top - 2, left + size + 2, top + size + 2, 255)
            fillRect(left, top, left + size, top + thickness, 0)
            fillRect(left, top + size - thickness, left + size, top + size, 0)
            fillRect(left, top, left + thickness, top + size, 0)
            fillRect(left + size - thickness, top, left + size, top + size, 0)
            val pattern = TabTestGlyphs.digits.getValue(ch)
            val glyphWidth = pattern.first().length * scale
            val glyphHeight = pattern.size * scale
            glyph(pattern, cx - glyphWidth / 2, cy - glyphHeight / 2, scale, halo = 0)
        }

        fun toImage(): GrayImage = GrayImage(width, height, ByteArray(pixels.size) { pixels[it].toByte() })
    }

    private fun tabStaffLines(topLineY: Double, pitch: Double): List<StaffLine> =
        (0 until 6).map { StaffLine(topLineY + it * pitch, thickness = 1) }

    private fun tabSystem(
        index: Int,
        topLineY: Double = 40.0,
        pitch: Double = 12.0,
        band: PixelRect = PixelRect(0, 10, 240, 130),
    ): StaffSystem = StaffSystem(
        index = index,
        kind = StaffKind.TAB,
        lines = tabStaffLines(topLineY, pitch),
        linePitchPx = pitch,
        band = band,
    )

    private fun tabLayout(
        width: Int,
        height: Int,
        systems: List<StaffSystem>,
    ): PageLayout = PageLayout(width, height, systems, emptyList())

    private fun drawTabPage(): Canvas {
        val canvas = Canvas(1240, 220)
        for (i in 0 until 6) canvas.hline(60 + i * 12, 80, 1160)
        return canvas
    }

    // ── 测试 ────────────────────────────────────────────────────────────────

    @Test
    fun tuningUsesStandardOpenStrings() {
        assertEquals(40, TabTuning.openMidi(6))
        assertEquals(64, TabTuning.openMidi(1))
        assertEquals(64, TabTuning.soundingMidi(1, 0))
        assertEquals(76, TabTuning.soundingMidi(1, 12))
        assertEquals(60, TabTuning.soundingMidi(3, 5))
        assertEquals(65, TabTuning.soundingMidi(3, 10))
        assertEquals(40, TabTuning.soundingMidi(6, 0))
        assertFailsWith<IllegalArgumentException> { TabTuning.openMidi(0) }
        assertFailsWith<IllegalArgumentException> { TabTuning.soundingMidi(1, 37) }
    }

    @Test
    fun recognizesSingleAndMultiDigitFretsOnStrings() {
        val canvas = drawTabPage()
        // 弦 1（顶线 y=60）：0、12
        canvas.glyph(TabTestGlyphs.digits.getValue('0'), 150, 53, 2)
        canvas.text("12", 220, 53, 2)
        // 弦 3（第 3 条线 y=84）：5、10
        canvas.glyph(TabTestGlyphs.digits.getValue('5'), 300, 77, 2)
        canvas.text("10", 400, 77, 2)
        // 弦 6（底线 y=120）：0
        canvas.glyph(TabTestGlyphs.digits.getValue('0'), 500, 113, 2)
        val layout = detectPageLayout(canvas.toImage())
        assertEquals(1, layout.systems.size)
        assertEquals(StaffKind.TAB, layout.systems.single().kind)

        val reading = TabRecognizer().recognize(canvas.toImage(), layout)
        assertEquals(1, reading.systems.size)
        val system = reading.systems.single()
        assertEquals(0, system.systemIndex)
        assertEquals(6, system.stringCount)
        assertEquals(5, system.events.size)
        val summary = system.events.map { Triple(it.string, it.fret, it.midi) }
        assertEquals(
            listOf(
                Triple(1, 0, 64),
                Triple(1, 12, 76),
                Triple(3, 5, 60),
                Triple(3, 10, 65),
                Triple(6, 0, 40),
            ),
            summary,
        )
        val twelve = system.events.first { it.fret == 12 }
        assertEquals(listOf("1", "2"), twelve.digits)
        assertTrue(twelve.confidence > 0.3, "两位品位置信度过低：${twelve.confidence}")
        assertTrue(system.warnings.isEmpty(), "干净页面不应有警告：${system.warnings}")
    }

    @Test
    fun recognizesCircledStringNumberAndPimaFinger() {
        val canvas = Canvas(1240, 220)
        for (i in 0 until 6) canvas.hline(60 + i * 12, 80, 1160)
        // 弦 1 上的 0 音（x=150），上方放右手指法 i。
        canvas.glyph(TabTestGlyphs.digits.getValue('0'), 150, 53, 2)
        canvas.glyph(TabTestGlyphs.letters.getValue('i'), 140, 38, 2)
        // 弦 2 线上放一个圈号 ③：圆环 + 环内 3，环内数字不得成为品位事件。
        canvas.ringedDigit('3', cx = 600, cy = 72)

        val layout = detectPageLayout(canvas.toImage())
        val reading = TabRecognizer().recognize(canvas.toImage(), layout)
        val system = reading.systems.single()
        assertEquals(1, system.events.size)
        val event = system.events.single()
        assertEquals(1, event.string)
        assertEquals(0, event.fret)
        assertEquals(64, event.midi)

        assertEquals(1, system.stringMarkers.size)
        val marker = system.stringMarkers.single()
        assertEquals(3, marker.string)
        assertEquals("3", marker.label)
        assertTrue(marker.confidence > 0.3)

        assertEquals(1, system.pima.size)
        val pima = system.pima.single()
        assertEquals("i", pima.finger)
        assertEquals(0, pima.eventIndex)
        assertTrue(pima.confidence > 0.3, "pima 置信度过低：${pima.confidence}")
    }

    @Test
    fun multiDigitFretIsNotSplitAndOutOfRangeFretIsReported() {
        val canvas = Canvas(240, 160)
        for (i in 0 until 6) canvas.hline(40 + i * 12, 10, 230)
        canvas.text("12", 80, 33, 2)
        canvas.text("99", 160, 33, 2)
        val layout = tabLayout(240, 160, listOf(tabSystem(0)))
        val reading = TabRecognizer().recognize(canvas.toImage(), layout)
        val events = reading.systems.single().events
        assertEquals(2, events.size)
        assertEquals(12, events[0].fret)
        assertNull(events[1].fret)
        assertNull(events[1].midi)
        assertEquals(listOf("9", "9"), events[1].digits)
        assertTrue(reading.systems.single().warnings.any { it.startsWith(TabRecognizer.WARN_FRET_OUT_OF_RANGE) })
    }

    @Test
    fun unrecognizedDigitKeepsEventWithoutPitch() {
        val canvas = Canvas(240, 160)
        for (i in 0 until 6) canvas.hline(40 + i * 12, 10, 230)
        canvas.text("12", 80, 33, 2)
        val layout = tabLayout(240, 160, listOf(tabSystem(0)))
        val fake = object : TabGlyphClassifier {
            override fun classify(glyph: TabGlyph, alphabet: TabGlyphAlphabet): TabGlyphPrediction =
                TabGlyphPrediction(null, 0.0)
        }
        val reading = TabRecognizer(classifier = fake).recognize(canvas.toImage(), layout)
        val event = reading.systems.single().events.single()
        assertNull(event.fret)
        assertNull(event.midi)
        assertEquals(listOf("?", "?"), event.digits)
        assertTrue(reading.systems.single().warnings.any { it.startsWith(TabRecognizer.WARN_FRET_UNRECOGNIZED) })
    }

    /** 干净的 0（无斜杠），用于压线修复/和弦用例；TabTestGlyphs 的 0 带内部斜笔画，被整行擦掉后会像 8。 */
    private val cleanZero = listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110")

    @Test
    fun digitOnContinuousStaffLineIsRepairedAfterLineErasure() {
        // 真实出版谱里数字压着的谱线不一定在数字处留白：长横线被整段擦掉时会把数字切成上下两半。
        val canvas = Canvas(240, 160)
        for (i in 0 until 6) canvas.hline(40 + i * 12, 10, 230)
        canvas.glyph(cleanZero, 80, 33, 2, halo = 0)
        val layout = tabLayout(240, 160, listOf(tabSystem(0)))
        val system = TabRecognizer().recognize(canvas.toImage(), layout).systems.single()
        assertEquals(1, system.events.size, "压线数字应合并回一个事件：${system.events.size}")
        val event = system.events.single()
        assertEquals(1, event.string)
        assertEquals(0, event.fret)
        assertEquals(64, event.midi)
        assertTrue(system.warnings.isEmpty(), "干净页面不应有警告：${system.warnings}")
    }

    @Test
    fun chordDigitsOnAdjacentStringsStaySeparate() {
        // 弦距 15px、数字高 14px：上下两个品位的数字只隔 1px，不能被竖向合并成一个。
        val canvas = Canvas(240, 200)
        for (i in 0 until 6) canvas.hline(40 + i * 15, 10, 230)
        canvas.glyph(cleanZero, 100, 48, 2, halo = 0)
        canvas.glyph(cleanZero, 100, 63, 2, halo = 0)
        val system = tabSystem(0, topLineY = 40.0, pitch = 15.0, band = PixelRect(0, 10, 240, 170))
        val layout = tabLayout(240, 200, listOf(system))
        val events = TabRecognizer().recognize(canvas.toImage(), layout).systems.single().events
        assertEquals(
            listOf(2 to 0, 3 to 0),
            events.map { it.string to it.fret }.sortedBy { it.first },
        )
    }

    @Test
    fun headerTextAndUnattachedPimaAreNotEmitted() {
        // 弦名/花体谱号文字：矮而宽（0.53 行距高 / 1.33 行距宽），不应成为品位事件或 pima。
        val canvas = Canvas(300, 200)
        for (i in 0 until 6) canvas.hline(40 + i * 15, 10, 290)
        canvas.fillRect(50, 49, 70, 60, 0) // 宽 20px=1.33 行距、高 11px 的“文字块”，压在弦 2 上
        canvas.fillRect(60, 64, 74, 72, 0) // 宽 14px、高 8px（0.53 行距）的文字块，压在弦 3 上
        // 真实品位数字：弦 4、x=200
        canvas.glyph(cleanZero, 200, 78, 2, halo = 0)
        // 远离任何事件的手指字母：只记警告，不输出 pima。
        canvas.glyph(TabTestGlyphs.letters.getValue('a'), 260, 84, 2, halo = 0)
        val system = tabSystem(0, topLineY = 40.0, pitch = 15.0, band = PixelRect(0, 10, 300, 170))
        val layout = tabLayout(300, 200, listOf(system))
        val reading = TabRecognizer().recognize(canvas.toImage(), layout).systems.single()
        assertEquals(1, reading.events.size, "文字块不应成为品位事件：" + reading.events.joinToString { "s${it.string}:${it.digits}@${it.x.toInt()}/${it.rect.top}" })
        assertEquals(4, reading.events.single().string)
        assertEquals(0, reading.events.single().fret)
        assertTrue(reading.pima.isEmpty(), "离事件太远的字母不应输出：${reading.pima.map { it.finger }}")
        assertTrue(
            reading.warnings.any { it.startsWith(TabRecognizer.WARN_PIMA_UNATTACHED) },
            "未吸附的字母候选应记警告：${reading.warnings}",
        )
    }

    @Test
    fun pageWithoutTabSystemsReturnsWarningAndNoSystems() {
        val canvas = Canvas(240, 160)
        val layout = tabLayout(240, 160, listOf(tabSystem(0)))
        val noTabLayout = PageLayout(
            pageWidth = 240,
            pageHeight = 160,
            systems = emptyList(),
            warnings = emptyList(),
        )
        val reading = TabRecognizer().recognize(canvas.toImage(), noTabLayout)
        assertTrue(reading.systems.isEmpty())
        assertTrue(reading.warnings.contains(TabRecognizer.WARN_NO_TAB_SYSTEMS))
    }

    @Test
    fun mismatchedLayoutSizeIsRejected() {
        val canvas = Canvas(240, 160)
        val layout = tabLayout(200, 160, listOf(tabSystem(0)))
        assertFailsWith<IllegalArgumentException> {
            TabRecognizer().recognize(canvas.toImage(), layout)
        }
    }

    @Test
    fun emptyBandReturnsReadingWithWarning() {
        val canvas = Canvas(240, 160)
        val system = tabSystem(0, band = PixelRect(0, 40, 240, 40))
        val layout = tabLayout(240, 160, listOf(system))
        val reading = TabRecognizer().recognize(canvas.toImage(), layout)
        val result = reading.systems.single()
        assertTrue(result.events.isEmpty())
        assertTrue(result.warnings.contains(TabRecognizer.WARN_EMPTY_BAND))
    }

}

private object TabTestGlyphs {

    val digits: Map<Char, List<String>> = mapOf(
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

    val letters: Map<Char, List<String>> = mapOf(
    'p' to listOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
    'i' to listOf("00100", "00000", "00100", "01100", "00100", "00100", "01110"),
    'm' to listOf("00000", "11010", "10101", "10101", "10101", "10101", "10101"),
    'a' to listOf("00000", "01110", "00001", "01111", "10001", "10001", "01111"),
)

}
