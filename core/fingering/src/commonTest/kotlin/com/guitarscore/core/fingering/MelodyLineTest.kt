package com.guitarscore.core.fingering

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 路线 §4.2 阶段 B（旋律线独立求解）的测试。
 *
 * 锁住：旋律声部判定（声部顺序 / 每事件最高音 / 退化）、候选集合与连贯性排序、
 * 首选档、4b 破坏分、锁定音过滤、声部角色重建。
 */
class MelodyLineTest {

    private val planner = MelodyLinePlanner()

    private fun note(
        id: String,
        linearIndex: Int,
        midi: Int,
        voice: Int? = null,
        staff: Int? = null,
    ): FingeringNote = FingeringNote(
        noteId = id,
        linearIndex = linearIndex,
        midi = midi,
        voiceIndex = voice,
        staffIndex = staff,
    )

    private fun chord(
        step: Int,
        vararg notes: FingeringNote,
        durationMs: Double = 500.0,
    ): FingeringChord = FingeringChord(
        onsetMs = step * 500.0,
        durationMs = durationMs,
        measureIndex = 0,
        chordId = if (notes.size > 1) "c$step" else null,
        notes = notes.toList(),
    )

    private fun single(pitch: Int, step: Int): FingeringChord = chord(
        step,
        note("n$step-0", step, pitch),
    )

    @Test
    fun voiceOrderSelectsLowVoiceAsMelody() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(
                    0,
                    note("a0", 0, 64, voice = 0, staff = 0),
                    note("b0", 2, 48, voice = 1, staff = 0),
                ),
                chord(
                    1,
                    note("a1", 4, 67, voice = 0, staff = 0),
                    note("b1", 6, 43, voice = 1, staff = 0),
                ),
            ),
        )
        val line = planner.plan(problem)
        assertEquals(MelodySource.VOICE_ORDER, line.source)
        assertFalse(line.uncertain)
        assertEquals(2, line.voiceGroupCount)
        assertEquals(0, line.steps[0].melodyNoteIndex)
        assertEquals("a0", line.steps[0].noteId)
        assertEquals(64, line.steps[0].midi)
        assertEquals(67, line.steps[1].midi)
        assertEquals(listOf(VoiceRole.MELODY, VoiceRole.BASS), line.rolesByStep[0])
        assertEquals(listOf(VoiceRole.MELODY, VoiceRole.BASS), line.rolesByStep[1])
    }

    @Test
    fun melodyStaffWinsBeforeVoiceIndex() {
        // 双谱表：上谱表（staff 0）的 voice 1 是旋律，下谱表（staff 1）的 voice 0 是伴奏。
        val problem = FingeringProblem(
            chords = listOf(
                chord(
                    0,
                    note("low", 0, 45, voice = 0, staff = 1),
                    note("high", 1, 64, voice = 1, staff = 0),
                ),
            ),
        )
        val line = planner.plan(problem)
        assertEquals(MelodySource.VOICE_ORDER, line.source)
        assertEquals(1, line.steps[0].melodyNoteIndex)
        assertEquals("high", line.steps[0].noteId)
        assertEquals(listOf(VoiceRole.BASS, VoiceRole.MELODY), line.rolesByStep[0])
    }

    @Test
    fun singleVoiceUsesHighestNoteAndMarksRole() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(
                    0,
                    note("c", 0, 60, voice = 0, staff = 0),
                    note("e", 1, 64, voice = 0, staff = 0),
                    note("g", 2, 67, voice = 0, staff = 0),
                ),
            ),
        )
        val line = planner.plan(problem)
        assertEquals(MelodySource.EVENT_HIGHEST, line.source)
        assertFalse(line.uncertain)
        assertEquals(1, line.voiceGroupCount)
        assertEquals(2, line.steps[0].melodyNoteIndex)
        assertEquals(67, line.steps[0].midi)
        assertEquals(
            listOf(VoiceRole.BASS, VoiceRole.INNER, VoiceRole.MELODY),
            line.rolesByStep[0],
        )
    }

    @Test
    fun missingVoiceInfoFallsBackToHighestAndFlagsUncertaintyOnlyForChords() {
        val polyphonic = FingeringProblem(
            chords = listOf(
                chord(0, note("a", 0, 48), note("b", 1, 55)),
                single(60, 1),
            ),
        )
        val line = planner.plan(polyphonic)
        assertEquals(MelodySource.EVENT_HIGHEST, line.source)
        assertTrue(line.uncertain, "没有声部信息又要从和弦里猜旋律，必须标不确定")
        assertEquals(0, line.voiceGroupCount)
        assertEquals(1, line.steps[0].melodyNoteIndex, "和弦最高音是 55")
        assertEquals(0, line.steps[1].melodyNoteIndex)

        val monophonic = FingeringProblem(
            chords = listOf(single(48, 0), single(55, 1)),
        )
        val plain = planner.plan(monophonic)
        assertEquals(MelodySource.EVENT_HIGHEST, plain.source)
        assertFalse(plain.uncertain, "单音事件没有可猜的余地")
        assertEquals(0, plain.voiceGroupCount)
    }

    @Test
    fun threeOrMoreVoicesWithFrequentCrossingDegradeToHighest() {
        val crossed = FingeringProblem(
            chords = listOf(
                chord(
                    0,
                    note("v0", 0, 48, voice = 0, staff = 0),
                    note("v1", 1, 64, voice = 1, staff = 0),
                    note("v2", 2, 55, voice = 2, staff = 0),
                ),
                chord(
                    1,
                    note("v0", 3, 50, voice = 0, staff = 0),
                    note("v1", 4, 65, voice = 1, staff = 0),
                    note("v2", 5, 57, voice = 2, staff = 0),
                ),
            ),
        )
        val line = planner.plan(crossed)
        assertEquals(MelodySource.DEGRADED_EVENT_HIGHEST, line.source)
        assertTrue(line.uncertain)
        assertEquals(3, line.voiceGroupCount)
        assertEquals(64, line.steps[0].midi, "退化后取每事件最高音")
        assertEquals(65, line.steps[1].midi)

        val ordered = FingeringProblem(
            chords = listOf(
                chord(
                    0,
                    note("v0", 0, 64, voice = 0, staff = 0),
                    note("v1", 1, 55, voice = 1, staff = 0),
                    note("v2", 2, 48, voice = 2, staff = 0),
                ),
                chord(
                    1,
                    note("v0", 3, 65, voice = 0, staff = 0),
                    note("v1", 4, 57, voice = 1, staff = 0),
                    note("v2", 5, 50, voice = 2, staff = 0),
                ),
            ),
        )
        val kept = planner.plan(ordered)
        assertEquals(MelodySource.VOICE_ORDER, kept.source)
        assertFalse(kept.uncertain)
        assertEquals(64, kept.steps[0].midi)
        assertEquals(65, kept.steps[1].midi)
    }

    @Test
    fun candidatesIncludeAllPositionsAndPreferTheCoherentPath() {
        val problem = FingeringProblem(
            chords = listOf(single(52, 0), single(60, 1)), // E3 → C4，上行 8 半音
        )
        val line = planner.plan(problem)
        val first = line.steps[0]
        val second = line.steps[1]
        assertEquals(listOf(4 to 2, 5 to 7, 6 to 12), first.candidates.map { it.stringNumber to it.fret })
        assertEquals(
            listOf(2 to 1, 3 to 5, 4 to 10, 5 to 15),
            second.candidates.map { it.stringNumber to it.fret },
        )
        assertEquals(listOf(0, 1, 2), first.candidates.map { it.rank })
        assertEquals(listOf(0, 1, 2, 3), second.candidates.map { it.rank })
        // 首选档：4 弦 2 品 → 2 弦 1 品（换弦 2 根、同一把位），是连贯性最优路径。
        assertEquals(4 to 2, first.preferred?.let { it.stringNumber to it.fret })
        assertEquals(2 to 1, second.preferred?.let { it.stringNumber to it.fret })
        assertEquals(0.0, first.deviationAt(4, 2))
        assertEquals(0.0, second.deviationAt(2, 1))
        // 候选按路径代价升序；首选档的路径代价就是本事件的最小值。
        assertEquals(first.candidates.map { it.pathCost }.sorted(), first.candidates.map { it.pathCost })
        assertEquals(second.candidates.map { it.pathCost }.sorted(), second.candidates.map { it.pathCost })
        for (candidate in first.candidates) {
            if (candidate.isPreferred) {
                assertEquals(first.candidates[0].pathCost, candidate.pathCost, 1e-9)
            }
        }
        assertEquals(first.candidates[0].pathCost, first.candidates.minOf { it.pathCost }, 1e-9)
        assertEquals(second.candidates[0].pathCost, second.candidates.minOf { it.pathCost }, 1e-9)
        // 非首选档的破坏分：E3 的 5 弦 7 品（上行，与趋势一致；品距 5、换弦）→ 0.25*5 + 1。
        val alt = assertNotNull(first.candidateAt(5, 7))
        assertFalse(alt.isPreferred)
        assertEquals(2.25, alt.deviation, 1e-9)
        // C4 的 3 弦 5 品：上行一致、品距 4、换弦 1 → 0.25*4 + 1 = 2。
        val alt2 = assertNotNull(second.candidateAt(3, 5))
        assertEquals(2.0, alt2.deviation, 1e-9)
    }

    @Test
    fun oppositeTrendDirectionAddsTwoPointsOfDeviation() {
        // E4 → E3，下行 12 半音（DOWN）。旋律首选 1 弦空弦 → 4 弦 2 品；向上换位是逆趋势。
        val problem = FingeringProblem(
            chords = listOf(single(64, 0), single(52, 1)),
        )
        val line = planner.plan(problem)
        assertEquals(PhraseTrendKind.DOWN, line.steps[0].trendKind)
        val preferred = assertNotNull(line.steps[1].preferred)
        assertEquals(4, preferred.stringNumber)
        assertEquals(2, preferred.fret)
        val upward = line.candidatesAt(1).firstOrNull {
            it.fret > preferred.fret && it.deviation > 0.0
        }
        assertNotNull(upward, "E3 应有比首选更高的品位的候选")
        val expected = MelodyLinePlanner.DEV_OPPOSITE_TREND +
            MelodyLinePlanner.DEVIATION_PER_FRET * abs(upward.fret - preferred.fret) +
            if (upward.stringNumber != preferred.stringNumber) MelodyLinePlanner.DEV_STRING_CHANGE else 0.0
        assertEquals(expected, upward.deviation, 1e-9)
        assertEquals(4.25, line.deviationAt(1, 5, 7)!!, 1e-9)
        assertEquals(5.5, line.deviationAt(1, 6, 12)!!, 1e-9)
    }

    @Test
    fun openStringBonusPrefersOpenAndLongOpenPenaltyFallsBackToFretted() {
        // E4=64：1 弦空弦，或 2/5、3/9、4/14、5/19 按弦。
        val short = FingeringProblem(chords = listOf(chord(0, note("e", 0, 64), durationMs = 500.0)))
        val shortLine = planner.plan(short)
        assertEquals(
            1 to 0,
            shortLine.steps[0].preferred?.let { it.stringNumber to it.fret },
            "短音空弦有加分（−0.1），应排在按弦位置前面",
        )
        assertEquals(0.0, shortLine.steps[0].candidateAt(1, 0)?.deviation)
        assertTrue(shortLine.steps[0].candidateAt(2, 5)!!.deviation > 0.0)

        val long = FingeringProblem(
            chords = listOf(chord(0, note("e", 0, 64), durationMs = 2_000.0)),
            quarterMs = 500.0,
        )
        val longLine = planner.plan(long)
        assertEquals(
            2 to 5,
            longLine.steps[0].preferred?.let { it.stringNumber to it.fret },
            "长音空弦加价后（−0.1+0.2=+0.1）按弦位置（0.0）成为首选档",
        )
        // 空弦相对首选 2 弦 5 品：向低品移动（平缓乐句不记方向分）、品距 5、换弦。
        assertEquals(
            MelodyLinePlanner.DEVIATION_PER_FRET * 5 + MelodyLinePlanner.DEV_STRING_CHANGE,
            longLine.deviationAt(0, 1, 0)!!,
            1e-9,
        )
        assertTrue(longLine.candidatesAt(0).first { it.stringNumber == 1 && it.fret == 0 }.pathCost > 0.0)
    }

    @Test
    fun forcedPlacementRestrictsMelodyCandidates() {
        val problem = FingeringProblem(
            chords = listOf(
                single(52, 0),
                single(60, 1),
            ),
            forcedPlacements = mapOf(
                "n0-0" to ForcedPlacement(5, 7, LeftFinger.INDEX),
            ),
        )
        val line = planner.plan(problem)
        assertEquals(listOf(5 to 7), line.steps[0].candidates.map { it.stringNumber to it.fret })
        assertEquals(0, line.steps[0].candidates.single().rank)
        assertEquals(0.0, line.steps[0].candidates.single().deviation)
        assertNull(line.steps[0].candidateAt(4, 2), "锁定后其它落位不能出现在阶段 B 的候选集合里")
    }

    @Test
    fun everyStepHasRoleForEveryNoteAndOneMelody() {
        val problem = FingeringProblem(
            chords = listOf(
                chord(
                    0,
                    note("a", 0, 48, voice = 0),
                    note("b", 1, 55, voice = 0),
                    note("c", 2, 60, voice = 0),
                ),
                single(64, 1),
            ),
        )
        val line = planner.plan(problem)
        assertEquals(2, line.stepCount)
        for (step in 0 until line.stepCount) {
            val notes = problem.chords[step].notes
            val roles = line.rolesByStep[step]
            assertEquals(notes.size, roles.size)
            assertEquals(1, roles.count { it == VoiceRole.MELODY })
            if (notes.size > 1) {
                assertEquals(1, roles.count { it == VoiceRole.BASS })
            } else {
                assertEquals(0, roles.count { it == VoiceRole.BASS })
            }
        }
        assertEquals(0, line.steps[1].melodyNoteIndex)
        assertEquals(listOf(VoiceRole.MELODY), line.rolesByStep[1])
    }
}
