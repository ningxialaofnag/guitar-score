package com.guitarscore.tools.omrcorpus

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** T-0008 真值导出：印出音符（不按反复展开）、休止符跳过、小节/音高/时值列齐全。 */
class TruthDumpTest {

    private fun sample(name: String): File {
        val candidates = listOf(
            File("../../core/musicxml/src/commonTest/resources/samples/$name"),
            File("../core/musicxml/src/commonTest/resources/samples/$name"),
            File("core/musicxml/src/commonTest/resources/samples/$name"),
        )
        return candidates.firstOrNull { it.isFile } ?: error("找不到样例：$name（cwd=${File(".").absolutePath}）")
    }

    private fun rows(name: String): List<List<String>> =
        truthTsv(sample(name)).lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .drop(1)
            .map { it.split("\t") }

    @Test
    fun simpleMonophonicDumpsEveryPrintedNoteWithColumns() {
        val rows = rows("simple_monophonic.musicxml")
        assertEquals(16, rows.size, "simple_monophonic 印出 16 个音符")
        rows.forEach { cols ->
            assertEquals(11, cols.size, "11 列（8 列音符 + 左/右手指法 + 弦号）：$cols")
            val measure = cols[0].toInt()
            val quarter = cols[4].toDouble()
            val midi = cols[5].toInt()
            assertTrue(measure >= 0)
            assertTrue(quarter > 0.0)
            assertTrue(midi in 0..127)
        }
        // 顺序按 (小节, onset) 递增
        val keys = rows.map { it[0].toInt() to it[2].toLong() }
        assertEquals(keys.sortedWith(compareBy({ it.first }, { it.second })), keys)
    }

    @Test
    fun repeatsArePrintedOnceNotExpanded() {
        // 该样例展开后 105 个线性事件，谱面只印 65 个音（其余是休止符/反复重复）
        val tsv = truthTsv(sample("repeats_voltas_ds_al_coda.musicxml"))
        val rows = tsv.lines().filter { it.isNotBlank() && !it.startsWith("#") }.drop(1)
        assertEquals(65, rows.size)
        assertTrue(tsv.contains("measures=16"))
    }

    @Test
    fun fingeringColumnsAreExportedAndEmptyWhenAbsent() {
        // three_voices 的小节里有 <fingering>3</fingering>；没有指法的行三列都为空
        val rows = rows("three_voices.musicxml")
        val fingered = rows.filter { it[8] == "3" }
        assertTrue(fingered.isNotEmpty(), "应导出 left_finger=3")
        fingered.forEach { cols ->
            assertEquals("p", cols[9], "同一音符的 pluck 导出 right_finger")
            assertEquals("5", cols[10], "同一音符的 technical/string 导出 string_id")
        }
        val simple = rows("simple_monophonic.musicxml")
        simple.forEach { cols ->
            assertEquals("", cols[8], "无指法行的 left_finger 应为空")
        }
    }
}
