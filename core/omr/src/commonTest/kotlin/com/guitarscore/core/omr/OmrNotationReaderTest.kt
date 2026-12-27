package com.guitarscore.core.omr

import com.guitarscore.contract.AccidentalDisplay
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
        assertEquals(3, secondTop.measureIndex, "系统 1 小节号接续系统 0 的 3 个小节")
        assertEquals(65, secondTop.soundingMidi, "系统 1 默认同样设定")

        val secondBottom = result.notes[5]
        assertEquals(4, secondBottom.measureIndex, "系统 1 本地的第 2 小节 = 页内第 4 小节")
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

    @Test
    fun accidentalScopeInheritsWithinMeasureAndResetsAtBarline() {
        val layout = layout()
        val notes = listOf(
            note(0, x = 40.0, y = 50.0),  // F5 显式升号
            note(1, x = 60.0, y = 50.0),  // F5 同小节继承升号
            note(2, x = 80.0, y = 85.0),  // F4 低八度不继承
            note(3, x = 120.0, y = 50.0), // 小节线后恢复调号（无升降）
            note(4, x = 140.0, y = 50.0), // 跨小节后不继承
        )

        val result = OmrNotationReader().readBlobs(
            layout = layout,
            noteheads = notes,
            seg = seg(),
            readings = mapOf(0 to OmrSystemReading(OmrClef.TREBLE_8VB, keyFifths = 0)),
            accidentals = mapOf(0 to AccidentalDisplay.SHARP),
        )
        val byId = result.notes.associateBy { it.notehead.blob.id }

        assertEquals(1, byId[0]!!.pitch?.alter)
        assertTrue(!byId[0]!!.accidentalInherited)
        assertEquals(AccidentalDisplay.SHARP, byId[0]!!.accidental)

        assertEquals(1, byId[1]!!.pitch?.alter, "同小节同音高 F5 继承升号")
        assertTrue(byId[1]!!.accidentalInherited)
        assertEquals(PitchStep.F, byId[1]!!.pitch?.step)
        assertEquals(5, byId[1]!!.pitch?.octave)

        assertEquals(0, byId[2]!!.pitch?.alter, "F4 是不同八度，不继承")
        assertNull(byId[2]!!.accidental)

        assertEquals(0, byId[3]!!.pitch?.alter, "小节线后迁移号取消")
        assertNull(byId[3]!!.accidental)
        assertTrue(!byId[3]!!.accidentalInherited)
        assertEquals(0, byId[4]!!.pitch?.alter)
    }

    @Test
    fun accidentalScopeHonorsKeySignatureAndLaterExplicitOverrides() {
        val layout = layout()
        val notes = listOf(
            note(0, x = 40.0, y = 50.0),  // F5 还原号覆盖一个升号调
            note(1, x = 60.0, y = 50.0),  // 继承还原号
            note(2, x = 120.0, y = 50.0), // 小节线后回到调号 F#
            note(3, x = 140.0, y = 60.0), // D5 显式升号
            note(4, x = 150.0, y = 60.0), // D5 继承升号
            note(5, x = 160.0, y = 60.0), // D5 显式降号覆盖
            note(6, x = 170.0, y = 60.0), // D5 继承降号
        )

        val result = OmrNotationReader().readBlobs(
            layout = layout,
            noteheads = notes,
            seg = seg(),
            readings = mapOf(0 to OmrSystemReading(OmrClef.TREBLE_8VB, keyFifths = 1)),
            accidentals = mapOf(
                0 to AccidentalDisplay.NATURAL,
                3 to AccidentalDisplay.SHARP,
                5 to AccidentalDisplay.FLAT,
            ),
        )
        val byId = result.notes.associateBy { it.notehead.blob.id }

        assertEquals(0, byId[0]!!.pitch?.alter)
        assertEquals(0, byId[1]!!.pitch?.alter)
        assertEquals(AccidentalDisplay.NATURAL, byId[1]!!.accidental)
        assertTrue(byId[1]!!.accidentalInherited)

        assertEquals(1, byId[2]!!.pitch?.alter, "小节线后 F 恢复调号升号")
        assertNull(byId[2]!!.accidental)
        assertTrue(!byId[2]!!.accidentalInherited)

        assertEquals(PitchStep.D, byId[3]!!.pitch?.step)
        assertEquals(1, byId[3]!!.pitch?.alter)
        assertEquals(1, byId[4]!!.pitch?.alter)
        assertTrue(byId[4]!!.accidentalInherited)
        assertEquals(-1, byId[5]!!.pitch?.alter, "新的显式降号覆盖前面的升号")
        assertTrue(!byId[5]!!.accidentalInherited)
        assertEquals(-1, byId[6]!!.pitch?.alter)
        assertEquals(AccidentalDisplay.FLAT, byId[6]!!.accidental)
        assertTrue(byId[6]!!.accidentalInherited)
    }

    @Test
    fun accidentalScopeDoesNotCrossSystemsAndPreservesInputOrder() {
        val layout = layout()
        // 故意乱序输入：系统 1 的音符在前，系统 0 的显式记号在后。
        val notes = listOf(
            note(10, x = 60.0, y = 200.0), // 系统 1 顶线，不应继承系统 0 的升号
            note(3, x = 60.0, y = 50.0),   // 系统 0 同小节继承
            note(11, x = 40.0, y = 200.0),
            note(2, x = 40.0, y = 50.0),   // 系统 0 显式升号
        )

        val result = OmrNotationReader().readBlobs(
            layout = layout,
            noteheads = notes,
            seg = seg(),
            readings = mapOf(
                0 to OmrSystemReading(OmrClef.TREBLE_8VB, keyFifths = 0),
                1 to OmrSystemReading(OmrClef.TREBLE_8VB, keyFifths = 0),
            ),
            accidentals = mapOf(2 to AccidentalDisplay.SHARP),
        )

        assertEquals(notes.map { it.id }, result.notes.map { it.notehead.blob.id }, "输出顺序与输入一致")
        val byId = result.notes.associateBy { it.notehead.blob.id }
        assertEquals(1, byId[2]!!.pitch?.alter)
        assertEquals(1, byId[3]!!.pitch?.alter, "同一系统同小节、即使输入乱序也按横向位置继承")
        assertTrue(byId[3]!!.accidentalInherited)
        assertEquals(0, byId[10]!!.pitch?.alter, "跨系统不继承")
        assertEquals(0, byId[11]!!.pitch?.alter)
        assertNull(byId[10]!!.accidental)
    }
}
