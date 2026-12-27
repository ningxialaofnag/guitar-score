package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 握把（grip）窗口构造器测试（N-20）。
 *
 * 固定三个窗口口径：
 * 1. 同一小节内的分解和弦/和弦 + 低音是一个窗口（Am 分解和弦 4 个事件）；
 * 2. 两个任意相邻单音不构成握把（窗口长度 2 且没有多音事件）；
 * 3. 窗口不跨小节、同一事件里出现两个同音高时该窗口不可行。
 */
class GripShapeBuilderTest {

    private val builder = GripShapeBuilder()

    @Test
    fun amArpeggioIsOneWindow() {
        val chords = listOf(
            chord(0.0, 45), // A2
            chord(900.0, 52), // E3
            chord(1800.0, 57), // A3
            chord(2700.0, 60), // C4
        )
        val windows = builder.windows(chords, 0 until chords.size)
        assertEquals(1, windows.size, "Am 分解和弦应为一个窗口：$windows")
        assertEquals(0, windows[0].firstStep)
        assertEquals(3, windows[0].lastStep)
        assertEquals(listOf(45, 52, 57, 60), windows[0].pitches)
        assertTrue(windows[0].gripShapes.any { shape -> shape.stops.size == 3 && shape.fingerCount == 3 })
    }

    @Test
    fun twoArbitrarySingleNotesHaveNoWindow() {
        val chords = listOf(chord(0.0, 67), chord(900.0, 71))
        assertTrue(builder.windows(chords, 0 until chords.size).isEmpty())
    }

    @Test
    fun windowsDoNotCrossMeasureBoundary() {
        // 同一组音分成两个小节 → 每小节各自成窗口（或不成），绝不合成一个。
        val chords = listOf(
            chord(0.0, 45, measure = 0),
            chord(900.0, 52, measure = 0),
            chord(1800.0, 57, measure = 1),
            chord(2700.0, 60, measure = 1),
        )
        val windows = builder.windows(chords, 0 until chords.size)
        assertTrue(windows.all { w -> chords.subList(w.firstStep, w.lastStep + 1).map { it.measureIndex }.distinct().size == 1 })
    }

    @Test
    fun duplicatePitchInsideOneEventRejectsWindow() {
        val chords = listOf(
            chord(0.0, 45, 45), // 同一个音高在一个事件里出现两次，握把只能有一个落位 → 不可行
            chord(900.0, 52),
            chord(1800.0, 57),
            chord(2700.0, 60),
        )
        // 含同度重复音的事件不能进任何握把窗口；后面的单音事件仍可自成窗口。
        assertTrue(builder.windows(chords, 0 until chords.size).none { 0 in it.firstStep..it.lastStep })
    }

    @Test
    fun eventShapeCarriesSilentPlacements() {
        val chords = listOf(
            chord(0.0, 45),
            chord(900.0, 52),
            chord(1800.0, 57),
            chord(2700.0, 60),
        )
        val window = builder.windows(chords, 0 until chords.size).single()
        val grip = window.gripShapes.first { it.fingerCount == 3 && it.stops.size == 3 }
        val shape = builder.eventShape(chords[1], grip, window.pitches)
        assertTrue(shape != null, "E3 应在握把里")
        // 发声落位 noteIndex 0 是 E3（4 弦 2 品 ⓶）；静默按弦把其余 3 个落位补在后面。
        val sounding = shape.placementFor(0)
        assertTrue(sounding != null && sounding.fret == 2 && sounding.finger != null)
        assertTrue(shape.placements.size > 1, "事件手型应含静默按弦：$shape")
    }

    private fun chord(onsetMs: Double, vararg midi: Int, measure: Int = 0): FingeringChord = FingeringChord(
        onsetMs = onsetMs,
        durationMs = 500.0,
        measureIndex = measure,
        chordId = if (midi.size > 1) "n-${onsetMs.toInt()}-0" else null,
        notes = midi.mapIndexed { index, pitch ->
            FingeringNote(
                noteId = "n-${onsetMs.toInt()}-$index",
                linearIndex = index,
                midi = pitch,
            )
        },
    )
}
