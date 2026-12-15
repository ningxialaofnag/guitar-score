package com.guitarscore.app.practice

import com.guitarscore.app.LibraryEntry
import com.guitarscore.app.UserLibrary
import com.guitarscore.app.omr.sha256Hex
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PitchResult
import com.guitarscore.core.audio.ScoreTranscriber
import com.guitarscore.core.audio.TranscriptionConfig
import com.guitarscore.core.audio.TranscriptionResult
import com.guitarscore.core.musicxml.MusicXmlWriter

/**
 * T-0506 转谱出口的应用侧装配：一次练习听到的起音 + 音高 → 可编辑 MusicXML → 用户曲库。
 *
 * 校准与转谱共用同一套检测结果；转谱只做量化与拼谱，不重新开麦克风。
 * 产物是草稿：`review_status=pending`、固定 C 大调、不写指法；需要校对时由
 * [TranscriptionResult.report] 的 `needsReview/reviewReasons` 明示（发版硬规则：降级必须可见）。
 */
data class PracticeTranscriptionExport(
    val transcription: TranscriptionResult,
    val musicXml: ByteArray,
    val saved: LibraryEntry,
)

object PracticeTranscription {

    /** 纯函数：起音 + 音高配对后转成单声部谱面。没有可用音时抛出原因给界面显示。 */
    fun transcribe(
        onsets: List<OnsetEvent>,
        pitches: List<PitchResult>,
        title: String? = null,
    ): TranscriptionResult {
        val notes = ScoreTranscriber.pairDetections(onsets, pitches)
        require(notes.isNotEmpty()) { "这段练习没有可用的起音 + 音高，无法转谱" }
        // 曲库按 score_id 存文件（ADR-006）。转谱默认 score_id 恒为 "transcription"，
        // 不换掉会把每段录音都写成同一首；用检测结果的内容哈希派生，重复导出同一段仍幂等。
        return ScoreTranscriber.transcribe(
            notes,
            TranscriptionConfig(title = title, scoreId = contentScoreId(onsets, pitches, title)),
        )
    }

    private fun contentScoreId(
        onsets: List<OnsetEvent>,
        pitches: List<PitchResult>,
        title: String?,
    ): String {
        val payload = buildString {
            append(title ?: "")
            append('\n')
            onsets.forEach {
                append("O,").append(it.time_seconds).append(',').append(it.confidence)
                    .append(',').append(it.onset_id).append('\n')
            }
            pitches.forEach {
                append("P,").append(it.time_seconds).append(',')
                    .append(if (it.detected) it.midi_pitch?.toString() ?: "null" else "x")
                    .append(',').append(it.confidence).append('\n')
            }
        }
        return "mx-" + sha256Hex(payload.encodeToByteArray()).take(32)
    }

    /**
     * 转谱并保存为曲库条目。同一段演奏重复导出得到同一内容哈希，曲库写入幂等。
     */
    fun exportToLibrary(
        onsets: List<OnsetEvent>,
        pitches: List<PitchResult>,
        title: String?,
        library: UserLibrary,
    ): PracticeTranscriptionExport {
        val result = transcribe(onsets, pitches, title)
        val bytes = MusicXmlWriter.write(result.score).encodeToByteArray()
        val saved = library.importScore(bytes)
        return PracticeTranscriptionExport(result, bytes, saved)
    }
}
