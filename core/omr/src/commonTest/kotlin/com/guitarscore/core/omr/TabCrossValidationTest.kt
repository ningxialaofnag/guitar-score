package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TAB ↔ 五线谱交叉校验（T-0507B）。 */
class TabCrossValidationTest {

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

    private fun note(id: Int, systemIndex: Int, soundingMidi: Int?): OmrNotatedNote {
        val blob = OmrBlob(
            id = id,
            channel = OmrSegChannel.NOTEHEAD,
            rect = PixelRect(10 + id, 40, 14 + id, 44),
            area = 16,
            centroidX = 12.0 + id,
            centroidY = 42.0,
            meanProbability = 0.9,
            peakProbability = 0.95f,
        )
        return OmrNotatedNote(
            notehead = OmrNotehead(blob, systemIndex, 0),
            measureIndex = 0,
            pitch = null,
            soundingMidi = soundingMidi,
        )
    }

    private fun tabEvent(
        systemIndex: Int,
        string: Int,
        fret: Int?,
        midi: Int?,
        x: Double,
        digits: List<String> = listOf(fret?.toString() ?: "?"),
    ): TabFretEvent = TabFretEvent(
        systemIndex = systemIndex,
        string = string,
        fret = fret,
        midi = midi,
        rect = PixelRect(x.toInt(), 40, x.toInt() + 8, 52),
        x = x,
        confidence = 0.8,
        digits = digits,
    )

    private fun pageReading(
        sourceLayout: PageLayout,
        modelLayout: PageLayout,
        notes: List<OmrNotatedNote>,
    ): OmrPageReading = OmrPageReading(
        sourceLayout = sourceLayout,
        layout = modelLayout,
        unetShapes = UnetShapes(emptyList(), emptyList()),
        segShapes = SegShapes(emptyList(), emptyList(), emptyList()),
        barlines = emptyList(),
        measures = OmrMeasureMap(emptyList()),
        notes = notes,
        rhythms = emptyList(),
        rests = emptyList(),
        symbols = emptyList(),
        symbolReading = null,
        warnings = emptyList(),
    )

    private fun pairedLayouts(): Pair<PageLayout, PageLayout> {
        val source = PageLayout(
            pageWidth = 400,
            pageHeight = 400,
            systems = listOf(
                staff(0, StaffKind.NOTATION, 50.0, 10.0, 25, 120),
                staff(1, StaffKind.TAB, 150.0, 12.0, 125, 250),
            ),
            warnings = emptyList(),
        )
        val model = PageLayout(
            pageWidth = 400,
            pageHeight = 400,
            systems = listOf(staff(0, StaffKind.NOTATION, 50.0, 10.0, 25, 120)),
            warnings = emptyList(),
        )
        return source to model
    }

    @Test
    fun crossValidationMatchesPitchesAsMultiset() {
        val (source, model) = pairedLayouts()
        val reading = pageReading(source, model, listOf(note(0, 0, 64), note(1, 0, 60)))
        val tabSystem = TabSystemReading(
            systemIndex = 1,
            stringCount = 6,
            linePitchPx = 12.0,
            events = listOf(
                tabEvent(1, 1, 0, 64, 100.0),
                tabEvent(1, 2, 1, 60, 150.0),
            ),
            stringMarkers = emptyList(),
            pima = emptyList(),
            warnings = emptyList(),
        )
        val result = TabNotationCrossValidator().validate(reading, TabPageReading(400, 400, listOf(tabSystem), emptyList()))
        assertTrue(result.applicable)
        assertTrue(result.isConsistent, "完全一致不应有冲突：${result.conflicts}")
        val check = result.checks.single()
        assertEquals(2, check.matchedCount)
        assertEquals(0, check.notationUnpitchedCount)
        assertEquals(2, check.notationNoteCount)
        assertEquals(2, check.tabNoteCount)
    }

    @Test
    fun crossValidationReportsMissingExtraAndOctaveConflicts() {
        val (source, model) = pairedLayouts()
        val reading = pageReading(source, model, listOf(note(0, 0, 64), note(1, 0, 60), note(2, 0, 67)))
        val tabSystem = TabSystemReading(
            systemIndex = 1,
            stringCount = 6,
            linePitchPx = 12.0,
            events = listOf(
                tabEvent(1, 1, 0, 64, 100.0), // 对上
                tabEvent(1, 1, 5, 69, 150.0), // 多出来的（五线谱没有 69）
                tabEvent(1, 2, 7, 55, 200.0), // 与 67 整差一个八度
            ),
            stringMarkers = emptyList(),
            pima = emptyList(),
            warnings = emptyList(),
        )
        val result = TabNotationCrossValidator().validate(reading, TabPageReading(400, 400, listOf(tabSystem), emptyList()))
        assertTrue(result.applicable)
        assertTrue(!result.isConsistent)
        val kinds = result.conflicts.map { it.kind }.toSet()
        assertTrue(TabConflictKind.MISSING_IN_TAB in kinds, "应报五线谱有而 TAB 没有：${result.conflicts}")
        assertTrue(TabConflictKind.EXTRA_IN_TAB in kinds, "应报 TAB 有而五线谱没有：${result.conflicts}")
        assertTrue(TabConflictKind.OCTAVE_MISMATCH in kinds, "应报八度差：${result.conflicts}")
        val missing = result.conflicts.single { it.kind == TabConflictKind.MISSING_IN_TAB }
        assertEquals(60, missing.notationMidi)
        val extra = result.conflicts.single { it.kind == TabConflictKind.EXTRA_IN_TAB }
        assertEquals(69, extra.tabMidi)
        assertEquals(1, extra.tabString)
        assertEquals(5, extra.tabFret)
        val octave = result.conflicts.single { it.kind == TabConflictKind.OCTAVE_MISMATCH }
        assertEquals(67, octave.notationMidi)
        assertEquals(55, octave.tabMidi)
        assertEquals(1, result.checks.single().matchedCount)
    }

    @Test
    fun crossValidationReportsUnrecognizedFretAndUnpairedSystems() {
        val source = PageLayout(
            pageWidth = 400,
            pageHeight = 500,
            systems = listOf(
                staff(0, StaffKind.NOTATION, 50.0, 10.0, 25, 120),
                staff(1, StaffKind.NOTATION, 150.0, 10.0, 125, 220),
                staff(2, StaffKind.TAB, 280.0, 12.0, 250, 380),
            ),
            warnings = emptyList(),
        )
        val model = PageLayout(
            pageWidth = 400,
            pageHeight = 500,
            systems = listOf(
                staff(0, StaffKind.NOTATION, 50.0, 10.0, 25, 120),
                staff(1, StaffKind.NOTATION, 150.0, 10.0, 125, 220),
            ),
            warnings = emptyList(),
        )
        // 系统 2 的五线谱（模型页第 2 个记谱系统 index=1）有 64；TAB 系统 2 只有未认出的品位。
        val reading = pageReading(source, model, listOf(note(0, 1, 64)))
        val tabSystem = TabSystemReading(
            systemIndex = 2,
            stringCount = 6,
            linePitchPx = 12.0,
            events = listOf(tabEvent(2, 1, null, null, 100.0, digits = listOf("?"))),
            stringMarkers = emptyList(),
            pima = emptyList(),
            warnings = emptyList(),
        )
        val result = TabNotationCrossValidator().validate(
            reading,
            TabPageReading(400, 500, listOf(tabSystem), emptyList()),
        )
        val kinds = result.conflicts.map { it.kind }
        assertTrue(TabConflictKind.NOTATION_SYSTEM_WITHOUT_TAB in kinds, "第一个五线谱系统没有 TAB：$kinds")
        assertTrue(TabConflictKind.TAB_FRET_UNRECOGNIZED in kinds, "品位没认出应报冲突：$kinds")
        assertTrue(TabConflictKind.MISSING_IN_TAB in kinds, "五线谱 64 无法与 TAB 匹配：$kinds")

        // 单对校验：给出系统号与音符直接比。
        val check = TabNotationCrossValidator().crossCheck(
            tabSystemIndex = 2,
            notationSystemIndex = 1,
            notationNotes = listOf(note(0, 1, 64)),
            tabSystem = tabSystem,
        )
        assertTrue(check.conflicts.any { it.kind == TabConflictKind.TAB_FRET_UNRECOGNIZED })
        assertNull(check.conflicts.firstOrNull { it.kind == TabConflictKind.NOTATION_SYSTEM_WITHOUT_TAB })
        assertNotNull(check.conflicts.firstOrNull { it.kind == TabConflictKind.MISSING_IN_TAB })
    }

    @Test
    fun crossValidationIsNotApplicableWithoutTabSystems() {
        val source = PageLayout(
            pageWidth = 400,
            pageHeight = 400,
            systems = listOf(staff(0, StaffKind.NOTATION, 50.0, 10.0, 25, 120)),
            warnings = emptyList(),
        )
        val model = source
        val reading = pageReading(source, model, listOf(note(0, 0, 64)))
        val result = TabNotationCrossValidator().validate(reading, TabPageReading.EMPTY.copy(pageWidth = 400, pageHeight = 400))
        assertTrue(!result.applicable)
        assertTrue(result.isConsistent)
        assertTrue(result.checks.isEmpty())
        assertTrue(result.warnings.contains(TabNotationCrossValidator.WARN_NO_TAB_SYSTEMS))
    }
}
