package com.guitarscore.core.omr

import com.guitarscore.contract.PitchStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OmrNotationReaderTest {

    private fun staff(
        index: Int,
        kind: StaffKind,
        topLineY: Double,
        pitch: Double,
        bandTop: Int,
        bandBottom: Int,
    ): StaffSystem {
        val count = if (kind == StaffKind.TAB) 6 else 5
        return StaffSystem(
            index = index,
            kind = kind,
            lines = (0 until count).map { StaffLine(topLineY + it * pitch, 1) },
            linePitchPx = pitch,
            band = PixelRect(0, bandTop, 400, bandBottom),
        )
    }

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 400,
        pageHeight = 500,
        systems = listOf(
            staff(0, StaffKind.NOTATION, topLineY = 50.0, pitch = 10.0, bandTop = 25, bandBottom = 120),
            staff(1, StaffKind.NOTATION, topLineY = 200.0, pitch = 10.0, bandTop = 170, bandBottom = 260),
        ),
        warnings = emptyList(),
    )

    private fun note(id: Int, x: Double, y: Double): OmrBlob = OmrBlob(
        id = id,
        channel = OmrSegChannel.NOTEHEAD,
        rect = PixelRect(x.toInt() - 2, y.toInt() - 2, x.toInt() + 2, y.toInt() + 2),
        area = 16,
        centroidX = x,
        centroidY = y,
        meanProbability = 0.9,
        peakProbability = 0.95f,
    )

    private fun barline(id: Int, x: Int, top: Int): OmrBlob = OmrBlob(
        id = id,
        channel = OmrSegChannel.STEM_REST_BARLINE,
        rect = PixelRect(x, top, x + 2, top + 40),
        area = 80,
        centroidX = x + 1.0,
        centroidY = top + 20.0,
        meanProbability = 0.9,
        peakProbability = 0.95f,
    )

    private fun seg(): SegShapes = SegShapes(
        stemsRestsBarlines = listOf(
            barline(0, x = 100, top = 50),
            barline(1, x = 200, top = 50),
            barline(2, x = 150, top = 200),
        ),
        noteheads = emptyList(),
        clefsKeysAccidentals = emptyList(),
    )

    @Test
    fun readsMeasuresAndGuitarSoundingPitches() {
        val layout = layout()
        val notes = listOf(
            note(0, x = 40.0, y = 50.0),   // 系统 0：顶线 F5（书写），吉他实音 F4
            note(1, x = 120.0, y = 50.0),  // 第一条小节线之后 -> 小节 1
            note(2, x = 150.0, y = 70.0),  // 系统 0 中线 B4
            note(3, x = 220.0, y = 90.0),  // 系统 0 底线 E4，第二条小节线之后 -> 小节 2
            note(4, x = 50.0, y = 200.0),  // 系统 1 顶线
            note(5, x = 160.0, y = 240.0), // 系统 1 底线 E4，小节线 150 之后 -> 小节 1
            note(6, x = 50.0, y = 150.0),  // 两系统内容带之间：未归属
        )

        val result = OmrNotationReader().readBlobs(layout, notes, seg())

        assertEquals(3, result.barlines.size)
        assertEquals(3, result.measures.measureCount(0))
        assertEquals(2, result.measures.measureCount(1))
        assertEquals(notes.size, result.notes.size)

        val first = result.notes[0]
        assertEquals(0, first.systemIndex)
        assertEquals(0, first.measureIndex)
        assertEquals(PitchStep.F, first.pitch?.step)
        assertEquals(5, first.pitch?.octave)
        assertEquals(0, first.pitch?.alter)
        assertEquals(77, first.pitch?.writtenMidi)
        assertEquals(65, first.soundingMidi, "吉他高音谱号书写 F5 发 F4")

        assertEquals(1, result.notes[1].measureIndex)
        assertEquals(65, result.notes[1].soundingMidi)

        val middleLine = result.notes[2]
        assertEquals(1, middleLine.measureIndex)
        assertEquals(PitchStep.B, middleLine.pitch?.step)
        assertEquals(4, middleLine.pitch?.octave)
        assertEquals(59, middleLine.soundingMidi, "书写 B4 发 B3")

        val bottomLine = result.notes[3]
        assertEquals(2, bottomLine.measureIndex)
        assertEquals(PitchStep.E, bottomLine.pitch?.step)
        assertEquals(52, bottomLine.soundingMidi)

        val secondTop = result.notes[4]
        assertEquals(1, secondTop.systemIndex)
        assertEquals(0, secondTop.measureIndex)
        assertEquals(65, secondTop.soundingMidi, "系统 1 默认同样设定")

        val secondBottom = result.notes[5]
        assertEquals(1, secondBottom.measureIndex)
        assertEquals(52, secondBottom.soundingMidi)

        val unplaced = result.notes[6]
        assertNull(unplaced.systemIndex)
        assertNull(unplaced.measureIndex)
        assertNull(unplaced.pitch)
        assertNull(unplaced.soundingMidi)
    }

    @Test
    fun honorsPerSystemClefAndKeySignature() {
        val layout = layout()
        val notes = listOf(
            note(0, x = 40.0, y = 50.0),   // 系统 0 顶线 F5；D 大调（2 升）→ F#5
            note(1, x = 40.0, y = 200.0),  // 系统 1 顶线；低音谱号 → A3
            note(2, x = 70.0, y = 230.0),  // 系统 1 底线下方第一间；降 B 大调（2 降）→ B♭2
        )

        val result = OmrNotationReader().readBlobs(
            layout = layout,
            noteheads = notes,
            seg = SegShapes(emptyList(), emptyList(), emptyList()),
            readings = mapOf(
                0 to OmrSystemReading(OmrClef.TREBLE_8VB, keyFifths = 2),
                1 to OmrSystemReading(OmrClef.BASS, keyFifths = -2),
            ),
        )

        val first = result.notes[0]
        assertEquals(PitchStep.F, first.pitch?.step)
        assertEquals(1, first.pitch?.alter)
        assertEquals(78, first.pitch?.writtenMidi)
        assertEquals(66, first.soundingMidi)

        val bassTop = result.notes[1]
        assertEquals(PitchStep.A, bassTop.pitch?.step)
        assertEquals(3, bassTop.pitch?.octave)
        assertEquals(0, bassTop.pitch?.alter)
        assertEquals(57, bassTop.soundingMidi)

        val bassSpace = result.notes[2]
        assertEquals(PitchStep.B, bassSpace.pitch?.step)
        assertEquals(2, bassSpace.pitch?.octave)
        assertEquals(-1, bassSpace.pitch?.alter)
        assertEquals(46, bassSpace.soundingMidi, "B♭2 = 46")
    }

    @Test
    fun readAcceptsAlreadyAssignedNoteheadsAndPreservesOrder() {
        val layout = layout()
        val blobs = listOf(
            note(0, x = 40.0, y = 50.0),
            note(1, x = 60.0, y = 90.0),
            note(2, x = 40.0, y = 150.0),
        )
        val assigned = OmrNoteAssigner().assign(blobs, layout)

        val fromBlobs = OmrNotationReader().readBlobs(layout, blobs, seg())
        val fromNoteheads = OmrNotationReader().read(layout, assigned, seg())

        assertEquals(fromBlobs.notes, fromNoteheads.notes)
        assertEquals(blobs.map { it.id }, fromNoteheads.notes.map { it.notehead.blob.id })
        assertTrue(fromNoteheads.notes[2].systemIndex == null)
        assertEquals(PitchStep.E, fromNoteheads.notes[1].pitch?.step)
    }
}
