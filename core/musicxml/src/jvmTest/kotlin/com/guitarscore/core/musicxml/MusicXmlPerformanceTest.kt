package com.guitarscore.core.musicxml

import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * 解析性能基线（jvmTest）。
 *
 * 任务要求「解析一个 200 小节的谱面，测耗时并贴出来，让下一个人知道基线在哪」。
 * 这里不只是断言一个阈值，而是把 **规模 / min / median / max / 吞吐** 打到 stdout，
 * 供汇报与回归对账。契约 `ScoreParser` 写的是「单首 MusicXML 目标 < 300 ms」，
 * 本测试用 200 小节 × 2 声部 × 每声部 4 个音 = 1600 个事件来量。
 *
 * 阈值故意留很宽（median < 3000 ms）：慢机器/CI 上不该因为毫秒抖动变红，
 * 真正的性能回归由打印出来的数字人工对账。
 */
class MusicXmlPerformanceTest {

    @Test
    fun parses_two_hundred_measures_and_reports_baseline() {
        val xml = generateScore(measures = 200, voices = 2, quartersPerMeasure = 4)
        val bytes = xml.encodeToByteArray()

        // 预热：JVM JIT 与反射/类加载都不该计入基线
        repeat(3) { MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML) }

        val rounds = 7
        val times = ArrayList<Long>(rounds)
        var score: Score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        repeat(rounds) {
            val mark = TimeSource.Monotonic.markNow()
            score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
            times += mark.elapsedNow().inWholeMilliseconds
        }
        val sorted = times.sorted()
        val min = sorted.first()
        val median = sorted[sorted.size / 2]
        val max = sorted.last()
        val eventCount = score.measures.sumOf { measure -> measure.voices.sumOf { it.events.size } }

        println(
            "[musicxml-perf] measures=200 voices=2 events=$eventCount bytes=${bytes.size} " +
                "min=${min}ms median=${median}ms max=${max}ms " +
                "(all=${sorted.joinToString(",")})",
        )

        assertTrue(score.measures.size == 200, "应解析出 200 个小节")
        assertTrue(eventCount == 1600, "应为 1600 个事件，实际 $eventCount")
        assertTrue(median < 3000, "200 小节解析耗时中位数 $median ms 超出宽松上限 3000 ms")
    }

    @Test
    fun round_trip_of_two_hundred_measures_reports_baseline() {
        val xml = generateScore(measures = 200, voices = 2, quartersPerMeasure = 4)
        val score = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)

        val mark = TimeSource.Monotonic.markNow()
        val exported = MusicXmlWriter.write(score)
        val exportMs = mark.elapsedNow().inWholeMilliseconds

        val parseMark = TimeSource.Monotonic.markNow()
        val reparsed = MusicXmlScoreParser().parse(exported.encodeToByteArray(), ScoreFormat.MUSICXML)
        val reparseMs = parseMark.elapsedNow().inWholeMilliseconds

        println(
            "[musicxml-perf] round-trip 200 measures: export=${exportMs}ms reparse=${reparseMs}ms " +
                "xml=${exported.encodeToByteArray().size} bytes",
        )
        assertScoresEqual(score, reparsed, "200-measure round trip")
    }

    /**
     * 生成 N 小节、每小节 `voices` 个声部、每声部 `quartersPerMeasure` 个四分音符的谱面。
     * 使用 480 divisions（常见导出值）与 8vb 谱号（真实吉他谱）。
     */
    private fun generateScore(measures: Int, voices: Int, quartersPerMeasure: Int): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<score-partwise version="4.0">""")
        appendLine("  <part-list><score-part id=\"P1\"><part-name>Guitar</part-name></score-part></part-list>")
        appendLine("""  <part id="P1">""")
        for (m in 1..measures) {
            appendLine("""    <measure number="$m">""")
            if (m == 1) {
                appendLine("      <attributes>")
                appendLine("        <divisions>480</divisions>")
                appendLine("        <time><beats>4</beats><beat-type>4</beat-type></time>")
                appendLine("        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>")
                appendLine("      </attributes>")
            }
            for (voice in 1..voices) {
                for (q in 0 until quartersPerMeasure) {
                    val step = listOf("E", "F", "G", "A", "B", "C", "D")[(voice + q + m) % 7]
                    val octave = if (voice == 1) 5 else 4
                    appendLine("      <note>")
                    appendLine("        <pitch><step>$step</step><octave>$octave</octave></pitch>")
                    appendLine("        <duration>480</duration>")
                    appendLine("        <voice>$voice</voice>")
                    appendLine("        <type>quarter</type>")
                    appendLine("        <staff>1</staff>")
                    appendLine("      </note>")
                }
                if (voice != voices) {
                    appendLine("      <backup><duration>${480 * quartersPerMeasure}</duration></backup>")
                }
            }
            appendLine("    </measure>")
        }
        appendLine("  </part>")
        appendLine("</score-partwise>")
    }
}
