package com.guitarscore.core.righthand

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 轮指识别的测试（T-0204）。
 *
 * 重点是**负例**：轮指是「一拍三个以上、同一个音、中间只有更低的伴奏」，
 * 其它任何一种快速重复都不该被认成轮指。过度识别的代价比漏识别大——漏了只是少一个
 * 循环，多识别会让本来正确的交替被迫改掉。
 */
class TremoloDetectionTest {

    private fun detect(strokes: List<RightHandStroke>, tempoBpm: Double = 120.0) =
        TremoloDetector().detect(Fixtures.input(strokes, tempoBpm))

    @Test
    fun detectsSixteenthRepeatsAsOneSegment() {
        val strokes = (0 until 6).map {
            Fixtures.stroke(it * 125.0, 1, 0, durationMs = 120.0)
        }
        val detection = detect(strokes)
        assertEquals(1, detection.segments.size)
        assertEquals(6, detection.segments.first().repeatCount)
        assertEquals(6, detection.marks.size)
    }

    @Test
    fun doesNotDetectSlowRepeats() {
        // 四分音符重复（500 ms @ 120 BPM）：一拍一个音，是重复音不是轮指。
        val strokes = (0 until 5).map {
            Fixtures.stroke(it * 500.0, 1, 0, durationMs = 450.0)
        }
        assertTrue(detect(strokes).segments.isEmpty(), "慢速重复音不是轮指")
    }

    @Test
    fun doesNotDetectEighthRepeats() {
        // 八分音符重复（250 ms @ 120 BPM）：一拍两个音，是交替不是轮指。
        val strokes = (0 until 8).map {
            Fixtures.stroke(it * 250.0, 1, 0, durationMs = 240.0)
        }
        assertTrue(detect(strokes).segments.isEmpty(), "八分重复是交替，不是轮指")
    }

    @Test
    fun doesNotDetectATrill() {
        // 颤音：两个音高交替（1 弦 0 品 / 2 品），每 125 ms 一个。
        val strokes = (0 until 8).map { index ->
            Fixtures.stroke(index * 125.0, 1, if (index % 2 == 0) 0 else 2, durationMs = 120.0)
        }
        assertTrue(detect(strokes).segments.isEmpty(), "颤音是音高交替，不是轮指")
    }

    @Test
    fun doesNotDetectArpeggioPatterns() {
        // 1-2-3-2 的分解和弦往返：音高在变，没有同音反复。
        val pattern = listOf(1 to 0, 2 to 0, 3 to 0, 2 to 0)
        val strokes = (0 until 8).map { index ->
            val (string, fret) = pattern[index % pattern.size]
            Fixtures.stroke(index * 125.0, string, fret, durationMs = 120.0)
        }
        assertTrue(detect(strokes).segments.isEmpty(), "分解和弦不是轮指")
    }

    @Test
    fun doesNotDetectBassRepeats() {
        // 低音弦上的快速重复（6 弦空弦每 125 ms）：那是持续低音 ostinato。
        val strokes = (0 until 6).map {
            Fixtures.stroke(it * 125.0, 6, 0, durationMs = 120.0)
        }
        assertTrue(detect(strokes).segments.isEmpty(), "低音弦快速重复不是轮指")
    }

    @Test
    fun doesNotDetectRepeatedTwoNoteChords() {
        // 快速重复的双音和弦：旋律音从没单独响过，不是轮指织体。
        val strokes = (0 until 6).map {
            Fixtures.chord(it * 125.0, 6 to 0, 1 to 0, durationMs = 120.0)
        }
        assertTrue(detect(strokes).segments.isEmpty(), "重复的双音和弦不是轮指")
    }

    @Test
    fun detectsOnlyThreeOrMoreRepeats() {
        // 两个同音（一次交替）不能算轮指：下限是 3 个同音 = 一个完整 a-m-i 循环。
        val two = (0 until 2).map { Fixtures.stroke(it * 125.0, 1, 0, durationMs = 120.0) }
        assertTrue(detect(two).segments.isEmpty(), "两个同音是交替，不是轮指")
        val three = (0 until 3).map { Fixtures.stroke(it * 125.0, 1, 0, durationMs = 120.0) }
        assertEquals(1, detect(three).segments.size, "三个同音刚好一个 a-m-i 循环")
    }

    @Test
    fun tempoChangesTheVerdictOnTheSameMilliseconds() {
        // 同样是 250 ms 的重复：60 BPM 下是十六分（一拍四个音 → 轮指），
        // 120 BPM 下是八分（一拍两个音 → 交替）。判定用「每拍几个音」而不是毫秒。
        val strokes = (0 until 6).map { Fixtures.stroke(it * 250.0, 1, 0, durationMs = 240.0) }
        assertEquals(1, detect(strokes, tempoBpm = 60.0).segments.size, "60 BPM 的十六分是轮指")
        assertTrue(detect(strokes, tempoBpm = 120.0).segments.isEmpty(), "120 BPM 的八分不是轮指")
    }

    @Test
    fun segmentBreaksWhenAMelodyNoteInterrupts() {
        // 同音反复中间插进一个更高的音：旋律换了，段必须断开。
        val strokes = listOf(
            Fixtures.stroke(0.0, 1, 0, durationMs = 120.0),
            Fixtures.stroke(125.0, 1, 0, durationMs = 120.0),
            Fixtures.stroke(250.0, 1, 5, durationMs = 120.0), // 更高的音
            Fixtures.stroke(375.0, 1, 0, durationMs = 120.0),
            Fixtures.stroke(500.0, 1, 0, durationMs = 120.0),
            Fixtures.stroke(625.0, 1, 0, durationMs = 120.0),
        )
        val detection = detect(strokes)
        assertEquals(1, detection.segments.size)
        assertEquals(3, detection.segments.first().repeatCount, "插进来的高音把段切在它后面")
        assertEquals(listOf(3, 4, 5), detection.segments.first().melodyStrokeIndices)
    }

    @Test
    fun customCycleSupportsTheThumbLedTremolo() {
        // 19 世纪也流行拇指也弹旋律的 p-a-m-i：循环传 [p, a, m, i] 即可。
        val detector = TremoloDetector(
            TremoloSettings(
                melodyCycle = listOf(
                    RightHandFinger.P,
                    RightHandFinger.A,
                    RightHandFinger.M,
                    RightHandFinger.I,
                ),
            ),
        )
        val strokes = (0 until 5).map { Fixtures.stroke(it * 125.0, 1, 0, durationMs = 120.0) }
        val detection = detector.detect(Fixtures.input(strokes))
        assertEquals(4, detection.segments.first().cycle.size)
    }
}
