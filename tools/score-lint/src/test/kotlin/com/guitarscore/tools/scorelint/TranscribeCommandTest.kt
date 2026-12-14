package com.guitarscore.tools.scorelint

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.audio.HeardNote
import com.guitarscore.core.audio.ScoreTranscriber
import com.guitarscore.core.audio.TranscriptionConfig
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * T-0506 的可执行验收：转谱结果必须能落成**真实的 MusicXML**，再被真实的导入器读回来。
 *
 * core/audio 的用例只证明「内存里的 Score 对」；这里证明「可编辑谱面」这件事真的成立——
 * 一个能存进曲库、能被别的软件打开的 .musicxml 文件。
 */
class TranscribeCommandTest {

    private fun melody(): List<HeardNote> = listOf(
        HeardNote(0.0, 64),
        HeardNote(0.5, 66),
        HeardNote(1.0, 67),
        HeardNote(1.5, 69),
        HeardNote(2.0, 71),
        HeardNote(2.6, 72),
    )

    private fun tempDir(): File = kotlin.io.path.createTempDirectory("transcribe-test").toFile()

    @Test
    fun `转谱导出的 MusicXML 能被导入器读回同一串音高`() {
        val result = ScoreTranscriber.transcribe(melody(), TranscriptionConfig(bpm = 120.0, title = "练习"))
        val bytes = MusicXmlWriter.writeBytes(result.score)
        val reimported = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)

        val expected = result.score.measures.flatMap { measure ->
            measure.voices.flatMap { it.events }.filter { !it.is_rest }.map { it.pitch_midi }
        }
        val actual = reimported.measures.flatMap { measure ->
            measure.voices.flatMap { it.events }.filter { !it.is_rest }.map { it.pitch_midi }
        }
        assertEquals(expected, actual)
        assertEquals(result.score.measures.size, reimported.measures.size)
        assertEquals(1, reimported.parts.size)
        assertEquals(6, reimported.tuning.strings.size)
    }

    @Test
    fun `跨小节的延音在往返后仍是起止两段`() {
        val notes = listOf(HeardNote(0.0, 64), HeardNote(2.5, 65), HeardNote(2.6, 66))
        val score = ScoreTranscriber.transcribe(notes, TranscriptionConfig(bpm = 120.0)).score
        val bytes = MusicXmlWriter.writeBytes(score)
        val reimported = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)

        val ties = reimported.measures.flatMap { it.voices.flatMap { voice -> voice.events } }
            .mapNotNull { it.tie }
        assertEquals(2, ties.size)
        assertEquals(1, ties.count { it.is_tie_start && !it.is_tie_stop })
        assertEquals(1, ties.count { it.is_tie_stop && !it.is_tie_start })
    }

    @Test
    fun `命令行端到端写出可解析的谱面文件`() {
        val dir = tempDir()
        val json = File(dir, "practice.json")
        json.writeText(
            """
            {
              "title": "练习录音",
              "bpm": 120,
              "notes": [
                {"t": 0.0, "midi": 64, "conf": 0.9},
                {"t": 0.5, "midi": 66, "conf": 0.9},
                {"t": 1.0, "midi": 67, "conf": 0.9},
                {"t": 1.5, "midi": 69, "conf": 0.9}
              ]
            }
            """.trimIndent(),
        )
        val output = File(dir, "practice.musicxml")

        val code = Cli.run(arrayOf("transcribe", json.path, "-o", output.path))
        assertEquals(0, code)
        assertTrue(output.isFile, "应该真的写出了 ${output.path}")
        val parsed = MusicXmlScoreParser().parse(output.readBytes(), ScoreFormat.MUSICXML)
        assertEquals(
            listOf(64, 66, 67, 69),
            parsed.measures.flatMap { it.voices.flatMap { voice -> voice.events } }
                .filter { !it.is_rest }
                .map { it.pitch_midi },
        )
        assertEquals(1, parsed.measures.size)
    }

    @Test
    fun `缺少 notes 数组是输入错误`() {
        val dir = tempDir()
        val json = File(dir, "broken.json")
        json.writeText("""{"bpm": 120}""")
        val error = assertFailsWith<InputError> {
            Cli.run(arrayOf("transcribe", json.path))
        }
        assertTrue(error.message!!.contains("notes"), "错误信息要指明缺什么：${error.message}")
    }

    @Test
    fun `midi 越界是输入错误`() {
        val dir = tempDir()
        val json = File(dir, "bad-midi.json")
        json.writeText("""{"notes": [{"t": 0.0, "midi": 200}]}""")
        val error = assertFailsWith<InputError> { Cli.run(arrayOf("transcribe", json.path)) }
        assertTrue(error.message!!.contains("midi"), "错误信息要指明字段：${error.message}")
    }

    @Test
    fun `网格不整除每拍 tick 时明确报用法错误`() {
        val dir = tempDir()
        val json = File(dir, "notes.json")
        json.writeText("""{"notes": [{"t": 0.0, "midi": 64}]}""")
        val error = assertFailsWith<UsageError> {
            Cli.run(arrayOf("transcribe", json.path, "--grid", "7"))
        }
        assertTrue(error.message!!.contains("grid"), "错误信息要指明 --grid：${error.message}")
    }
}
