package com.guitarscore.core.musicxml

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 真实样本：`omitted_accidentals.musicxml`（jvmTest：样本放在 `commonTest/resources/samples/`）。
 *
 * 这份谱面只在一个地方写了 `<accidental>`（m4 的提醒性升号），其余记谱者全部省略。
 * 导入层必须按「调号 + alter」补齐，且补出来的记号要能像写出来的一样导出、往返。
 */
class OmittedAccidentalSampleTest {

    private fun load(name: String): ByteArray {
        val stream = javaClass.getResourceAsStream("/samples/$name")
            ?: error("缺少测试资源 /samples/$name")
        return stream.use { it.readBytes() }
    }

    private fun parseSample(): Score =
        MusicXmlScoreParser().parse(load(SAMPLE_OMITTED_ACCIDENTALS), ScoreFormat.MUSICXML)

    private fun displays(score: Score, measureIndex: Int): List<AccidentalDisplay?> =
        score.measures.first { it.measure_index == measureIndex }
            .voices
            .flatMap { it.events }
            .map { it.accidental_display }

    @Test
    fun omitted_accidentals_are_filled_per_measure() {
        val score = parseSample()
        assertEquals(4, score.measures.size)

        // m1：C 大调。F♯ 补升号；第二个 F♯ 继承，不补。
        assertEquals(
            listOf(AccidentalDisplay.SHARP, null, null, null),
            displays(score, 0),
        )

        // m2：G 大调。F♮ 补还原号；F♯ 补升号；延音线起点不再补。
        assertEquals(
            listOf(AccidentalDisplay.NATURAL, AccidentalDisplay.SHARP, null, null),
            displays(score, 1),
        )

        // m3：延音线终点由链首延续，随后同音名同八度的音也不补。
        assertEquals(listOf(null, null, null, null), displays(score, 2))

        // m4：提醒性升号保留；G 重升补双升号；下一个 G 继承；休止没有记号。
        assertEquals(
            listOf(AccidentalDisplay.SHARP, AccidentalDisplay.DOUBLE_SHARP, null, null),
            displays(score, 3),
        )

        // 书写音高（step/alter/octave）不能被补记号改写，只有 accidental_display 被补。
        val m1 = score.measures[0].voices[0].events
        assertEquals(1, m1[0].alter)
        assertEquals(1, m1[1].alter)
        assertNull(m1[1].accidental_display)
    }

    @Test
    fun filled_accidentals_are_exported_and_round_trip() {
        val original = parseSample()
        val exported = MusicXmlWriter.write(original)

        // 补出来的记号必须写成显式的 <accidental>，否则再导入又会丢。
        assertTrue(exported.contains("<accidental>sharp</accidental>"), exported)
        assertTrue(exported.contains("<accidental>natural</accidental>"), exported)
        assertTrue(exported.contains("<accidental>double-sharp</accidental>"), exported)

        val reparsed = MusicXmlScoreParser().parse(exported.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertScoresEqual(original, reparsed, SAMPLE_OMITTED_ACCIDENTALS)
        assertEquals(
            original.unparsed_nodes.size,
            reparsed.unparsed_nodes.size,
            "补记号不应改变 unparsed_nodes",
        )

        // 幂等：再导出一次逐字节相同。
        assertEquals(exported, MusicXmlWriter.write(reparsed))
    }

    @Test
    fun filled_accidental_matches_the_scope_semantics() {
        // 补记号的判定与 core/semantic 的 R1–R5 同口径：这里用谱面事实做交叉检查。
        val score = parseSample()
        val all = score.measures.flatMap { it.voices }.flatMap { it.events }

        // m2 起点是 G 大调：那个 F♮ 必须是还原（alter=0 + 还原记号），否则会被奏成 F♯。
        val natural = all.first { it.accidental_display == AccidentalDisplay.NATURAL }
        assertEquals(0, natural.alter)
        assertEquals("F", natural.step?.wire)

        // 双升号的书写 alter 必须是 2，记号与书写一致。
        val doubleSharp = all.first { it.accidental_display == AccidentalDisplay.DOUBLE_SHARP }
        assertEquals(2, doubleSharp.alter)

        // 带记号的事件数量与源文件相比只多不少（源文件只有 1 个 <accidental>）。
        val written = all.count { it.accidental_display != null }
        assertTrue(written > 1, "补完之后带记号的事件应多于源文件写出的 1 个，实际 $written")
    }
}
