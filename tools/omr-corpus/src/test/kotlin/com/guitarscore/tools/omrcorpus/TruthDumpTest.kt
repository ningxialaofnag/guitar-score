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
            assertEquals(8, cols.size, "8 列：$cols")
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
}
