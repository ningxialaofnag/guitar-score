package com.guitarscore.core.omr

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.PitchStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrSymbolPlacementTest {

    private fun staff(
        index: Int,
        topLineY: Double,
        pitch: Double,
        bandTop: Int,
        bandBottom: Int,
    ): StaffSystem = StaffSystem(
        index = index,
        kind = StaffKind.NOTATION,
        lines = (0 until 5).map { StaffLine(topLineY + it * pitch, 1) },
        linePitchPx = pitch,
        band = PixelRect(0, bandTop, 400, bandBottom),
    )

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 400,
        pageHeight = 500,
        systems = listOf(
            staff(0, topLineY = 50.0, pitch = 10.0, bandTop = 25, bandBottom = 120),
            staff(1, topLineY = 200.0, pitch = 10.0, bandTop = 170, bandBottom = 260),
        ),
        warnings = emptyList(),
    )

    private fun blob(
        id: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        channel: Int,
    ): OmrBlob {
        val width = right - left
        val height = bottom - top
        return OmrBlob(
            id = id,
            channel = channel,
            rect = PixelRect(left, top, right, bottom),
            area = width * height,
            centroidX = (left + right) / 2.0,
            centroidY = (top + bottom) / 2.0,
            meanProbability = 0.9,
            peakProbability = 0.95f,
        )
    }

    private fun note(id: Int, x: Int, y: Int, layout: PageLayout): OmrNotehead {
        val raw = blob(
            id, x - 2, y - 2, x + 2, y + 2, OmrSegChannel.NOTEHEAD,
        )
        return OmrNoteAssigner().assign(listOf(raw), layout).single()
    }

    private fun symbol(
        id: Int,
        type: OmrSymbolType,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        layout: PageLayout,
    ): OmrClassifiedSymbol {
        val raw = blob(id, left, top, right, bottom, OmrSegChannel.CLEF_KEY_ACCIDENTAL)
        val placed = OmrSymbolAssigner().assign(listOf(raw), layout).single()
        assertTrue(placed.assigned, "测试符号必须能归属到系统")
        return OmrClassifiedSymbol(placed, type, null)
    }

    @Test
    fun placesKeySignaturesAndAccidentalsIntoNoteReadings() {
        val layout = layout()
        val notes = listOf(
            note(100, 150, 50, layout),   // 系统 0 顶线 F5，带还原号
            note(101, 250, 50, layout),   // 系统 0 顶线 F5，无临时记号（吃调号）
            note(102, 350, 60, layout),   // 系统 0 第二线 D5，带升号
            note(200, 150, 200, layout),  // 系统 1 顶线 A3
            note(201, 150, 230, layout),  // 系统 1 B2（吃降号调号）
            note(202, 250, 215, layout),  // 系统 1 E3，带降号
        )
        val symbols = listOf(
            symbol(0, OmrSymbolType.G_CLEF, 20, 35, 40, 75, layout),
            // 调号：两个升号，位于第一个符头左侧且不匹配任何符头。
            symbol(1, OmrSymbolType.SHARP, 50, 40, 60, 52, layout),
            symbol(2, OmrSymbolType.SHARP, 70, 38, 80, 50, layout),
            // 临时还原号，贴近 n100。
            symbol(3, OmrSymbolType.NATURAL, 133, 44, 143, 56, layout),
            // 临时升号，贴近 n102。
            symbol(4, OmrSymbolType.SHARP, 333, 54, 343, 66, layout),
            // 第一个符头右侧的孤立升号：既不是调号，也不在 n102 的搜索窗内 → 忽略。
            symbol(5, OmrSymbolType.SHARP, 300, 44, 310, 56, layout),
            symbol(6, OmrSymbolType.F_CLEF, 20, 185, 40, 225, layout),
            // 调号：一个降号。
            symbol(7, OmrSymbolType.FLAT, 50, 196, 60, 208, layout),
            // 临时降号，贴近 n202。
            symbol(8, OmrSymbolType.FLAT, 233, 209, 243, 221, layout),
        )

        val interpretation = OmrSymbolInterpreter().interpret(symbols, layout, notes)

        assertEquals(OmrClef.TREBLE_8VB, interpretation.readings[0]?.clef)
        assertEquals(2, interpretation.readings[0]?.keyFifths)
        assertEquals(OmrClef.BASS, interpretation.readings[1]?.clef)
        assertEquals(-1, interpretation.readings[1]?.keyFifths)

        val key0 = interpretation.keySignatures[0]!!
        assertTrue(key0.isExplicit)
        assertEquals(2, key0.keyFifths)
        assertEquals(2, key0.sharps)
        assertEquals(0, key0.flats)
        assertEquals(0, key0.naturals)
        val key1 = interpretation.keySignatures[1]!!
        assertEquals(-1, key1.keyFifths)
        assertEquals(1, key1.flats)

        assertEquals(
            mapOf(100 to AccidentalDisplay.NATURAL, 102 to AccidentalDisplay.SHARP, 202 to AccidentalDisplay.FLAT),
            interpretation.accidentalsByNoteId,
            "孤立升号 #5 不能误配到任何符头",
        )

        // 在 n100 与 n101 之间放一条小节线：n100 的还原号作用到小节线为止，
        // n101 属于下一小节，恢复调号 F#（临时记号作用域由 OmrNotationReader 展开）。
        val barline = blob(900, 195, 50, 197, 90, OmrSegChannel.STEM_REST_BARLINE)
        val result = OmrNotationReader().read(
            layout = layout,
            noteheads = notes,
            seg = SegShapes(listOf(barline), emptyList(), emptyList()),
            readings = interpretation.readings,
            accidentals = interpretation.accidentalsByNoteId,
        )

        val natural = result.notes.single { it.notehead.blob.id == 100 }
        assertEquals(PitchStep.F, natural.pitch?.step)
        assertEquals(5, natural.pitch?.octave)
        assertEquals(0, natural.pitch?.alter, "还原号覆盖调号的 F#")
        assertEquals(65, natural.soundingMidi)
        assertEquals(AccidentalDisplay.NATURAL, natural.accidental)

        val fromKey = result.notes.single { it.notehead.blob.id == 101 }
        assertEquals(1, fromKey.pitch?.alter, "无临时记号时吃 D 大调调号 F#")
        assertEquals(66, fromKey.soundingMidi)
        assertNull(fromKey.accidental)

        val sharp = result.notes.single { it.notehead.blob.id == 102 }
        assertEquals(PitchStep.D, sharp.pitch?.step)
        assertEquals(5, sharp.pitch?.octave)
        assertEquals(1, sharp.pitch?.alter)
        assertEquals(63, sharp.soundingMidi)
        assertEquals(AccidentalDisplay.SHARP, sharp.accidental)

        val bassTop = result.notes.single { it.notehead.blob.id == 200 }
        assertEquals(PitchStep.A, bassTop.pitch?.step)
        assertEquals(0, bassTop.pitch?.alter)
        assertEquals(57, bassTop.soundingMidi)

        val bassKey = result.notes.single { it.notehead.blob.id == 201 }
        assertEquals(PitchStep.B, bassKey.pitch?.step)
        assertEquals(2, bassKey.pitch?.octave)
        assertEquals(-1, bassKey.pitch?.alter, "降 B 调号作用于 B2")
        assertEquals(46, bassKey.soundingMidi)

        val flat = result.notes.single { it.notehead.blob.id == 202 }
        assertEquals(PitchStep.E, flat.pitch?.step)
        assertEquals(3, flat.pitch?.octave)
        assertEquals(-1, flat.pitch?.alter)
        assertEquals(51, flat.soundingMidi)
        assertEquals(AccidentalDisplay.FLAT, flat.accidental)
    }

    @Test
    fun inheritsReadingAcrossSystemsAndSupportsStandardTreble() {
        val layout = layout()
        val bassSymbols = listOf(
            symbol(0, OmrSymbolType.F_CLEF, 20, 35, 40, 75, layout),
            symbol(1, OmrSymbolType.FLAT, 50, 42, 60, 54, layout),
        )
        val inherited = OmrSymbolInterpreter().interpret(bassSymbols, layout, emptyList())
        assertEquals(OmrClef.BASS, inherited.readings[0]?.clef)
        assertEquals(-1, inherited.readings[0]?.keyFifths)
        assertEquals(OmrClef.BASS, inherited.readings[1]?.clef, "系统 1 未印谱号 → 沿用系统 0")
        assertEquals(-1, inherited.readings[1]?.keyFifths, "系统 1 未印调号 → 沿用系统 0")
        assertNull(inherited.keySignatures[1]?.keyFifths)
        assertFalse(inherited.keySignatures[1]?.isExplicit ?: true)

        // 完全没有符号时回到默认：吉他高音谱号 + 无升降号。
        val empty = OmrSymbolInterpreter().interpret(emptyList(), layout, emptyList())
        assertEquals(OmrSystemReading(), empty.readings[0])
        assertEquals(OmrSystemReading(), empty.readings[1])

        // G 谱号默认按吉他记谱读成 TREBLE_8VB，可显式切回普通高音谱号。
        val gClef = listOf(symbol(0, OmrSymbolType.G_CLEF, 20, 35, 40, 75, layout))
        assertEquals(OmrClef.TREBLE_8VB, OmrSymbolInterpreter().interpret(gClef, layout, emptyList()).readings[0]?.clef)
        assertEquals(
            OmrClef.TREBLE,
            OmrSymbolInterpreter(gClefReading = OmrClef.TREBLE).interpret(gClef, layout, emptyList()).readings[0]?.clef,
        )
    }

    @Test
    fun parsesCancellationAndRefusesAmbiguousKeySignatures() {
        val layout = layout()

        // 只有还原号 → 清空上一个调号，结论 0。
        val cancellation = listOf(
            symbol(0, OmrSymbolType.NATURAL, 50, 40, 60, 52, layout),
            symbol(1, OmrSymbolType.NATURAL, 70, 40, 80, 52, layout),
        )
        val cancelled = OmrSymbolInterpreter().interpret(cancellation, layout, emptyList())
        assertEquals(0, cancelled.readings[0]?.keyFifths)
        val sig = cancelled.keySignatures[0]!!
        assertTrue(sig.isExplicit)
        assertEquals(0, sig.keyFifths)
        assertEquals(2, sig.naturals)
        assertEquals(0, sig.sharps + sig.flats)

        // 系统 0 两个降号，系统 1 升降同时出现 → 结论为 null，读数沿用上一个系统。
        val ambiguous = listOf(
            symbol(0, OmrSymbolType.FLAT, 50, 40, 60, 52, layout),
            symbol(1, OmrSymbolType.FLAT, 70, 40, 80, 52, layout),
            symbol(2, OmrSymbolType.SHARP, 50, 190, 60, 202, layout),
            symbol(3, OmrSymbolType.FLAT, 70, 190, 80, 202, layout),
        )
        val mixed = OmrSymbolInterpreter().interpret(ambiguous, layout, emptyList())
        assertEquals(-2, mixed.readings[0]?.keyFifths)
        assertEquals(-2, mixed.readings[1]?.keyFifths, "无法判定时沿用上一个系统，不硬猜")
        assertNull(mixed.keySignatures[1]?.keyFifths)
        assertTrue(mixed.keySignatures[1]?.isExplicit ?: false)

        // 超过 7 个升号也不是合法调号 → null。
        val tooMany = (0 until 8).map { i ->
            symbol(i, OmrSymbolType.SHARP, 20 + i * 12, 40, 28 + i * 12, 52, layout)
        }
        val overflow = OmrSymbolInterpreter().interpret(tooMany, layout, emptyList())
        assertNull(overflow.keySignatures[0]?.keyFifths)
        assertEquals(8, overflow.keySignatures[0]?.sharps)
    }

    @Test
    fun ignoresSymbolsOutsideAccidentalSearchAndKeyRegion() {
        val layout = layout()
        // 第一个符头就在 x=20，第二个符头在 x=150；两者之间的孤立升号离第二个符头 38px（>1 行距），
        // 又不在第一个符头左侧 → 既不匹配符头，也不能算调号。
        val notes = listOf(
            note(0, 20, 50, layout),
            note(1, 150, 50, layout),
        )
        val symbols = listOf(symbol(0, OmrSymbolType.SHARP, 100, 44, 110, 56, layout))
        val result = OmrSymbolInterpreter().interpret(symbols, layout, notes)
        assertTrue(result.accidentals.isEmpty())
        assertEquals(0, result.readings[0]?.keyFifths)
        assertFalse(result.keySignatures[0]?.isExplicit ?: true)
        assertNull(result.keySignatures[0]?.keyFifths)
    }
}
