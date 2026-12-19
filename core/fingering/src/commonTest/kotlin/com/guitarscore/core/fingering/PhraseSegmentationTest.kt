package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 路线 §4.1 乐句切分（F-01）与 §4.4 趋势（F-03）的单元测试。
 *
 * 全部用合成事件手工构造，不依赖黄金集：切分规则（休止/长音/织体/长度/最少小节）
 * 与趋势方向（上行/下行/环绕/平缓）逐条断言。
 */
class PhraseSegmentationTest {

    private fun chord(
        onsetMs: Double,
        durationMs: Double = 500.0,
        measureIndex: Int = 0,
        vararg midi: Int,
    ): FingeringChord = FingeringChord(
        onsetMs = onsetMs,
        durationMs = durationMs,
        measureIndex = measureIndex,
        chordId = if (midi.size > 1) "c-${onsetMs.toInt()}" else null,
        notes = midi.mapIndexed { index, pitch ->
            FingeringNote("n-${onsetMs.toInt()}-$index", index, pitch)
        },
    )

    private fun problem(chords: List<FingeringChord>, quarterMs: Double = 500.0): FingeringProblem =
        FingeringProblem(chords = chords, quarterMs = quarterMs)

    // ── 切分规则 ──────────────────────────────────────────────────────────

    @Test
    fun restGapCutsEvenBeforeMinMeasures() {
        val problem = problem(
            listOf(
                chord(0.0, 500.0, 0, 60),
                // 上一事件 500 ms 结束，这一事件 2000 ms 起 → 1500 ms 空白（≥ 1 拍）
                chord(2000.0, 500.0, 0, 62),
                chord(2500.0, 500.0, 1, 64),
                chord(3000.0, 500.0, 1, 65),
            ),
        )
        val phrases = PhraseSegmenter().segment(problem)
        assertEquals(2, phrases.size)
        assertEquals(0 to 0, phrases[0].firstStep to phrases[0].lastStep)
        assertEquals(PhraseBoundaryReason.REST, phrases[0].boundaryAfter)
        assertEquals(1 to 3, phrases[1].firstStep to phrases[1].lastStep)
        assertEquals(PhraseBoundaryReason.END, phrases[1].boundaryAfter)
    }

    @Test
    fun restThresholdFollowsQuarterMs() {
        // 空白 450 ms：四分音符 250 ms（= 2 拍的倍速）时 ≥ 1 拍 → 切；四分音符 1000 ms 时 < 1 拍 → 不切。
        val chords = listOf(
            chord(0.0, 250.0, 0, 60),
            chord(700.0, 250.0, 0, 62),
            chord(950.0, 250.0, 0, 64),
        )
        assertEquals(2, PhraseSegmenter().segment(problem(chords, quarterMs = 250.0)).size)
        assertEquals(1, PhraseSegmenter().segment(problem(chords, quarterMs = 1000.0)).size)
    }

    @Test
    fun longNoteCutsOnlyAfterMinMeasures() {
        val chords = listOf(
            chord(0.0, 500.0, 0, 60),
            chord(500.0, 500.0, 0, 62),
            // 二分音符（2 拍）：前面已积 2 小节 → 切
            chord(1000.0, 1000.0, 1, 64),
            chord(2000.0, 500.0, 2, 65),
            chord(2500.0, 500.0, 2, 67),
            chord(3000.0, 500.0, 3, 69),
        )
        val phrases = PhraseSegmenter().segment(problem(chords))
        assertEquals(2, phrases.size, "长音后应切句：$phrases")
        assertEquals(0 to 2, phrases[0].firstStep to phrases[0].lastStep)
        assertEquals(PhraseBoundaryReason.LONG_NOTE, phrases[0].boundaryAfter)
        assertEquals(3 to 5, phrases[1].firstStep to phrases[1].lastStep)

        // 同一个长音若在第 1 小节（不足最少 2 小节）则先不切，攒到下一个软切点。
        val earlyLong = listOf(
            chord(0.0, 1000.0, 0, 60),
            chord(1000.0, 500.0, 0, 62),
            chord(1500.0, 500.0, 1, 64),
            chord(2000.0, 500.0, 2, 65),
        )
        val deferred = PhraseSegmenter().segment(problem(earlyLong))
        assertEquals(1, deferred.size, "不足最少小节数的长音切点应延后：$deferred")
    }

    @Test
    fun textureChangeCutsOnlyAfterMinMeasures() {
        val chords = listOf(
            chord(0.0, 500.0, 0, 60), // 单音
            chord(500.0, 500.0, 0, 62, 64), // 多音：第 1 小节里的织体变化，先不切
            chord(1000.0, 500.0, 1, 65), // 单音：第 2 小节，上一处（单→多）已可切但已过
            chord(1500.0, 500.0, 1, 67, 69), // 多音：此时积满 2 小节 → 在此切
            chord(2000.0, 500.0, 2, 71),
        )
        val phrases = PhraseSegmenter().segment(problem(chords))
        assertEquals(2, phrases.size, "织体变化应在积满 2 小节后切：$phrases")
        assertEquals(0 to 2, phrases[0].firstStep to phrases[0].lastStep)
        assertEquals(PhraseBoundaryReason.TEXTURE_CHANGE, phrases[0].boundaryAfter)
        assertEquals(3 to 4, phrases[1].firstStep to phrases[1].lastStep)

        // 关掉织体切分：只剩曲终一句。
        val off = PhraseSegmenter(PhraseSegmentationConfig(textureChangeCuts = false))
            .segment(problem(chords))
        assertEquals(1, off.size)
    }

    @Test
    fun lengthCapCutsAtEightMeasures() {
        val chords = (0..8).map { measure ->
            chord(measure * 500.0, 500.0, measure, 60 + measure)
        }
        val phrases = PhraseSegmenter().segment(problem(chords))
        assertEquals(2, phrases.size)
        assertEquals(0 to 7, phrases[0].firstStep to phrases[0].lastStep)
        assertEquals(0 to 7, phrases[0].startMeasure to phrases[0].endMeasure)
        assertEquals(PhraseBoundaryReason.MEASURE_LIMIT, phrases[0].boundaryAfter)
        assertEquals(8 to 8, phrases[1].firstStep to phrases[1].lastStep)
        assertEquals(PhraseBoundaryReason.END, phrases[1].boundaryAfter)
    }

    @Test
    fun singlePhraseWhenNoCutPoints() {
        val chords = listOf(
            chord(0.0, 500.0, 0, 60),
            chord(500.0, 500.0, 0, 62),
            chord(1000.0, 500.0, 1, 64),
            chord(1500.0, 500.0, 1, 65),
        )
        val phrases = PhraseSegmenter().segment(problem(chords))
        assertEquals(1, phrases.size)
        assertEquals(4, phrases.single().stepCount)
        assertEquals(PhraseBoundaryReason.END, phrases.single().boundaryAfter)
    }

    @Test
    fun configRejectsInvertedMeasureRange() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            PhraseSegmentationConfig(minMeasures = 4, maxMeasures = 3)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            PhraseSegmentationConfig(longNoteBeats = 0.0)
        }
    }

    // ── 趋势 ──────────────────────────────────────────────────────────────

    @Test
    fun risingPhraseHasUpTrendAndAmplitudeStrength() {
        // 首事件最高音 60，末事件最高音 67 → +7 半音（阈值）。
        val chords = listOf(
            chord(0.0, 500.0, 0, 60),
            chord(500.0, 500.0, 0, 64),
            chord(1000.0, 500.0, 1, 67),
        )
        val problem = problem(chords)
        val phrase = PhraseSegmenter().segment(problem).single()
        val trend = PhraseTrendPlanner.trend(problem, phrase)
        assertEquals(PhraseTrendKind.UP, trend.kind)
        assertEquals(7, trend.semitones)
        assertEquals(7.0 / 12.0, trend.strength, 1e-12)
        assertEquals(60 to 67, trend.firstPitch to trend.lastPitch)

        // 幅度定强弱：差 12 半音强度封顶 1.0。
        val octave = problem(
            listOf(
                chord(0.0, 500.0, 0, 60),
                chord(500.0, 500.0, 0, 64),
                chord(1000.0, 500.0, 1, 72),
            ),
        )
        val octaveTrend = PhraseTrendPlanner.trend(octave, PhraseSegmenter().segment(octave).single())
        assertEquals(PhraseTrendKind.UP, octaveTrend.kind)
        assertEquals(1.0, octaveTrend.strength, 1e-12)
    }

    @Test
    fun fallingPhraseHasDownTrend() {
        val problem = problem(
            listOf(
                chord(0.0, 500.0, 0, 67),
                chord(500.0, 500.0, 0, 64),
                chord(1000.0, 500.0, 1, 60),
            ),
        )
        val trend = PhraseTrendPlanner.trend(problem, PhraseSegmenter().segment(problem).single())
        assertEquals(PhraseTrendKind.DOWN, trend.kind)
        assertEquals(-7, trend.semitones)
        assertEquals(7.0 / 12.0, trend.strength, 1e-12)
    }

    @Test
    fun smallDifferenceIsFlat() {
        val problem = problem(
            listOf(
                chord(0.0, 500.0, 0, 60),
                chord(500.0, 500.0, 0, 63),
                chord(1000.0, 500.0, 1, 66),
            ),
        )
        val trend = PhraseTrendPlanner.trend(problem, PhraseSegmenter().segment(problem).single())
        assertEquals(PhraseTrendKind.FLAT, trend.kind)
        assertEquals(0.0, trend.strength, 1e-12)
        assertEquals(6, trend.semitones)
    }

    @Test
    fun endpointsInsideWideRangeIsArc() {
        // 首末都在 60，句内先上到 72、下到 48：音域 24 ≥ 12 且两端都向外伸展 → 环绕型。
        val problem = problem(
            listOf(
                chord(0.0, 500.0, 0, 60),
                chord(500.0, 500.0, 0, 72),
                chord(1000.0, 500.0, 1, 48),
                chord(1500.0, 500.0, 1, 60),
            ),
        )
        val trend = PhraseTrendPlanner.trend(problem, PhraseSegmenter().segment(problem).single())
        assertEquals(PhraseTrendKind.ARC, trend.kind)
        assertEquals(1.0, trend.strength, 1e-12)
        assertEquals(0, trend.semitones)
        assertEquals(24, trend.pitchSpan)
    }

    @Test
    fun arcStrengthIgnoresScaleButDirectionStrengthScales() {
        val arc = PhraseTrend(
            kind = PhraseTrendKind.ARC,
            firstPitch = 60,
            lastPitch = 60,
            minPitch = 48,
            maxPitch = 72,
            strength = 1.0,
        )
        val up = PhraseTrend(
            kind = PhraseTrendKind.UP,
            firstPitch = 60,
            lastPitch = 72,
            minPitch = 60,
            maxPitch = 72,
            strength = 1.0,
        )
        val arcContext = arc.contextAt(step = 1, firstStep = 0, lastStep = 2, scale = 0.25)
        assertEquals(1.0, arcContext.strength, 1e-12, "环绕型固定 ×3，不随缩放")
        val upContext = up.contextAt(step = 1, firstStep = 0, lastStep = 2, scale = 0.25)
        assertEquals(0.25, upContext.strength, 1e-12)
        assertEquals(0.5, upContext.progress, 1e-12)
    }

    @Test
    fun contextsCoverEveryStep() {
        val problem = problem(
            listOf(
                chord(0.0, 500.0, 0, 60),
                chord(500.0, 1000.0, 1, 64), // 长音切点（2 小节）
                chord(1500.0, 500.0, 2, 68),
                chord(2000.0, 500.0, 2, 72),
            ),
        )
        val phrases = PhraseSegmenter().segment(problem)
        assertEquals(2, phrases.size)
        val contexts = PhraseTrendPlanner.contexts(problem, phrases, scale = 1.0)
        assertEquals(problem.stepCount, contexts.size)
        for (step in 0 until problem.stepCount) {
            assertTrue(contexts.containsKey(step), "缺少 step $step 的趋势语境")
        }
        assertEquals(0.0, contexts.getValue(0).progress, 1e-12)
        assertEquals(1.0, contexts.getValue(1).progress, 1e-12)
        assertEquals(0.0, contexts.getValue(2).progress, 1e-12)
        assertEquals(1.0, contexts.getValue(3).progress, 1e-12)
    }

    @Test
    fun lengthCapPhraseCoverageIsContiguous() {
        val chords = (0..16).map { measure ->
            chord(measure * 500.0, 500.0, measure, 60 + (measure % 12))
        }
        val phrases = PhraseSegmenter().segment(problem(chords))
        assertEquals(3, phrases.size)
        assertEquals(0, phrases.first().firstStep)
        assertEquals(chords.lastIndex, phrases.last().lastStep)
        for (index in 1 until phrases.size) {
            assertEquals(phrases[index - 1].lastStep + 1, phrases[index].firstStep)
        }
        assertTrue(phrases.all { it.measureCount <= 8 }, "每句最多 8 小节：$phrases")
    }

    @Test
    fun repeatBackToEarlierMeasureCutsPhraseWithoutInvertingRange() {
        // R110 真机：反复展开后小节号从 23 回到 3，若无条件切句会构造
        // startMeasure=23/endMeasure=3 的 FingeringPhrase 并在 init 抛异常。
        val chords = listOf(
            chord(0.0, 500.0, 23, 60),
            chord(500.0, 500.0, 24, 62),
            chord(1000.0, 500.0, 25, 64),
            chord(1500.0, 500.0, 3, 65),
            chord(2000.0, 500.0, 4, 67),
        )
        val phrases = PhraseSegmenter(
            PhraseSegmentationConfig(
                minMeasures = 2,
                maxMeasures = 100,
                restGapBeats = 10.0,
                longNoteBeats = 10.0,
                textureChangeCuts = false,
            ),
        ).segment(problem(chords))
        assertEquals(2, phrases.size)
        assertEquals(0 to 2, phrases[0].firstStep to phrases[0].lastStep)
        assertEquals(23 to 25, phrases[0].startMeasure to phrases[0].endMeasure)
        assertEquals(PhraseBoundaryReason.REPEAT_BACK, phrases[0].boundaryAfter)
        assertEquals(3 to 4, phrases[1].firstStep to phrases[1].lastStep)
        assertEquals(3 to 4, phrases[1].startMeasure to phrases[1].endMeasure)
        assertEquals(PhraseBoundaryReason.END, phrases[1].boundaryAfter)
        assertTrue(phrases.all { it.endMeasure >= it.startMeasure })
    }
}
