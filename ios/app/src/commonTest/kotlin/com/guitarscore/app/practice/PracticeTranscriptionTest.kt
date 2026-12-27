package com.guitarscore.app.practice

import com.guitarscore.app.UserLibrary
import com.guitarscore.app.UserScoreStore
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class TranscriptionMemoryStore : UserScoreStore {
    val files: MutableMap<String, ByteArray> = linkedMapOf()
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean {
        files[id] = bytes.copyOf()
        return true
    }
    override fun delete(id: String): Boolean {
        files.remove(id)
        return true
    }
}

class PracticeTranscriptionTest {

    private fun onset(index: Int, seconds: Double) = OnsetEvent(
        onset_id = "o$index",
        time_seconds = seconds,
        confidence = 0.9,
        strength = 0.8,
        frame_index = index.toLong(),
    )

    private fun pitch(seconds: Double, midi: Int, detected: Boolean = true) = PitchResult(
        detected = detected,
        midi_pitch = if (detected) midi else null,
        frequency_hz = if (detected) 440.0 else null,
        cents_offset = if (detected) 0.0 else null,
        confidence = if (detected) 0.9 else 0.0,
        time_seconds = seconds,
        algorithm = "test-yin",
    )

    @Test
    fun heard_performance_exports_reimportable_musicxml_into_library() {
        val store = TranscriptionMemoryStore()
        val library = UserLibrary(store)
        val onsets = listOf(onset(0, 0.0), onset(1, 0.5), onset(2, 1.0), onset(3, 1.5))
        val pitches = listOf(pitch(0.01, 60), pitch(0.51, 62), pitch(1.02, 64), pitch(1.51, 65))

        val export = PracticeTranscription.exportToLibrary(
            onsets = onsets,
            pitches = pitches,
            title = "转谱：测试",
            library = library,
        )

        assertEquals(4, export.transcription.report.acceptedNotes)
        assertTrue(export.transcription.report.measures >= 1)
        assertTrue(export.saved.id.startsWith("mx-"), "曲目 id 应为内容哈希：${export.saved.id}")
        assertEquals("转谱：测试", export.saved.title)
        assertTrue(store.files.containsKey(export.saved.id))
        assertEquals(listOf(export.saved.id), library.entries().map { it.id })

        // 写出的 MusicXML 必须能重新解析：不是只在自己代码里成立的数据。
        val reparsed = MusicXmlScoreParser().parse(export.musicXml, ScoreFormat.MUSICXML)
        assertNotNull(reparsed)
        val writtenNotes = reparsed.measures
            .flatMap { it.voices }.flatMap { it.events }
            .count { !it.is_rest }
        assertEquals(export.transcription.report.writtenEvents, writtenNotes)
    }

    @Test
    fun onsets_without_detected_pitch_are_not_guessed_into_notes() {
        val onsets = listOf(onset(0, 0.0), onset(1, 0.5))
        val pitches = listOf(pitch(0.0, 60, detected = false), pitch(0.5, 64, detected = false))
        val error = assertFailsWith<IllegalArgumentException> {
            PracticeTranscription.transcribe(onsets, pitches)
        }
        assertTrue(error.message?.contains("无法转谱") == true, error.message ?: "缺少原因")
    }

    @Test
    fun onsets_far_from_any_pitch_window_are_dropped_not_guessed() {
        val onsets = listOf(onset(0, 0.0))
        // 音高窗在 1.0 s 处，与起音相差 1 s，超过 0.25 s 配对容差。
        val pitches = listOf(pitch(1.0, 60))
        assertFailsWith<IllegalArgumentException> {
            PracticeTranscription.transcribe(onsets, pitches)
        }
    }
}
