package com.guitarscore.app.omr

import com.guitarscore.contract.Event
import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.RasterPage
import com.guitarscore.contract.Score
import com.guitarscore.contract.TieState
import com.guitarscore.core.omr.homr.HomrNoStaffDetectedException
import com.guitarscore.core.omr.homr.HomrRecognitionCancelledException
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** One decoded page + contract result + analyzer issues, ready for proofreading. */
class ProofreadingModel(
    val file: PickedRecognitionFile,
    val pageIndex: Int,
    val pageCount: Int,
    val decoded: DecodedPageImage,
    val proof: HomrProofreadingPage,
    val issues: List<Issue>,
    val elapsedMs: Long,
) {
    val score: Score get() = proof.page.score
    val errorCount: Int get() = issues.count { it.severity == IssueSeverity.ERROR }
    val warnCount: Int get() = issues.count { it.severity == IssueSeverity.WARN }
    val infoCount: Int get() = issues.count { it.severity == IssueSeverity.INFO }

    /** The proofreading page with an edited score and re-run analyzer. */
    fun withScore(newScore: Score): ProofreadingModel {
        val page = proof.page.copy(score = newScore, warnings = proof.page.warnings)
        return ProofreadingModel(
            file = file,
            pageIndex = pageIndex,
            pageCount = pageCount,
            decoded = decoded,
            proof = proof.copy(page = page),
            issues = ScoreSemantics.validate(newScore),
            elapsedMs = elapsedMs,
        )
    }
}

class OmrTimeoutException(val timeoutMs: Long) : Exception("识别超时（>${timeoutMs / 1000} 秒）")
class OmrCancelledException : Exception("已取消识别")

/** Recognition UI state machine. */
sealed interface OmrUiState {
    val fileName: String
    val pageIndex: Int
    val pageCount: Int

    data class Running(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val progress: String,
    ) : OmrUiState

    data class Failed(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val message: String,
    ) : OmrUiState

    data class Ready(
        override val fileName: String,
        override val pageIndex: Int,
        override val pageCount: Int,
        val model: ProofreadingModel,
        /** Issue key -> user explicitly accepted leaving it as is. */
        val acknowledged: Set<String> = emptySet(),
        val savedScoreId: String? = null,
        val saveError: String? = null,
    ) : OmrUiState
}

/** Stable identity of an analyzer issue across re-validation. */
fun issueKey(issue: Issue): String =
    "${issue.severity}:${issue.code}:${issue.measure_index}:${issue.note_id}:${issue.message}"

fun canFixSlurAsTie(issue: Issue): Boolean =
    issue.severity == IssueSeverity.ERROR && issue.code == IssueCodes.SLUR_PITCH_SAME && issue.note_id != null

/**
 * P3 manual proofreading action: reinterpret a same-pitch slur as a tie (F-03).
 *
 * Removes the offending slur object and its ids from both endpoints, then marks the
 * start/stop tie flags (and a shared tie group id). The caller re-runs validation.
 * Returns null when the note has no same-pitch slur to convert.
 */
object ProofreadingEdits {
    fun applySlurAsTie(score: Score, fromNoteId: String): Score? {
        val slur = score.slurs.firstOrNull { it.from_note_id == fromNoteId } ?: return null
        val from = findEvent(score, slur.from_note_id) ?: return null
        val to = findEvent(score, slur.to_note_id) ?: return null
        if (from.pitch_midi == null || from.pitch_midi != to.pitch_midi) return null
        val groupId = from.tie?.tie_group_id?.takeIf { it.isNotBlank() }
            ?: to.tie?.tie_group_id?.takeIf { it.isNotBlank() }
            ?: "tie-${slur.from_note_id}-${slur.to_note_id}"

        fun edit(event: Event): Event {
            if (event.note_id != from.note_id && event.note_id != to.note_id) return event
            val remainingSlurs = event.slur_ids.filter { it != slur.slur_id }
            val existing = event.tie
            val tie = when (event.note_id) {
                from.note_id -> TieState(
                    is_tie_start = true,
                    is_tie_stop = existing?.is_tie_stop ?: false,
                    tie_group_id = groupId,
                )
                else -> TieState(
                    is_tie_start = existing?.is_tie_start ?: false,
                    is_tie_stop = true,
                    tie_group_id = groupId,
                )
            }
            return event.copy(slur_ids = remainingSlurs, tie = tie)
        }

        return score.copy(
            score_revision = score.score_revision + 1,
            slurs = score.slurs.filter { it.slur_id != slur.slur_id },
            measures = score.measures.map { measure ->
                measure.copy(
                    voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map(::edit))
                    },
                )
            },
        )
    }

    private fun findEvent(score: Score, noteId: String): Event? {
        for (measure in score.measures) for (voice in measure.voices) for (event in voice.events) {
            if (event.note_id == noteId) return event
        }
        return null
    }
}

/**
 * Decode [file]'s [pageIndex] and run homr on device, then adapt to the contract + analyzer.
 *
 * Runs on [Dispatchers.Default]. [isCancelled] is polled by the pipeline and should also
 * respect the caller's timeout; this function adds its own [timeoutMs] budget.
 */
suspend fun recognizePickedFile(
    file: PickedRecognitionFile,
    pageIndex: Int,
    timeoutMs: Long = 60_000,
    isCancelled: () -> Boolean = { false },
    onProgress: (String) -> Unit = {},
): ProofreadingModel = withContext(Dispatchers.Default) {
    val started = TimeSource.Monotonic.markNow()
    var timeoutTriggered = false
    val cancelled: () -> Boolean = {
        if (isCancelled()) {
            true
        } else if (started.elapsedNow() >= timeoutMs.milliseconds) {
            timeoutTriggered = true
            true
        } else {
            false
        }
    }
    try {
        val pageCount = recognitionPageCount(file.bytes, file.name).coerceAtLeast(1)
        require(pageIndex in 0 until pageCount) { "页码超出范围：$pageIndex / $pageCount" }
        onProgress("解码页面")
        val decoded = decodeRecognitionPage(file.bytes, file.name, pageIndex)
        if (cancelled()) throw HomrRecognitionCancelledException()
        val recognized = recognizePageOnDevice(
            rgb = decoded.rgb,
            width = decoded.width,
            height = decoded.height,
            title = file.name.substringBeforeLast('.'),
            onProgress = onProgress,
            isCancelled = cancelled,
        )
        val elapsed = started.elapsedNow().inWholeMilliseconds
        val format = when {
            file.name.lowercase().endsWith(".jpg") || file.name.lowercase().endsWith(".jpeg") -> ImageFormat.JPEG
            else -> ImageFormat.PNG
        }
        val raster = RasterPage(
            page_id = "${file.name}#p${pageIndex + 1}",
            width_px = decoded.width,
            height_px = decoded.height,
            dpi = 300,
            format = format,
            bytes = file.bytes,
        )
        val proof = HomrOmrAdapter().toProofreadingPage(
            result = recognized,
            page = raster,
            pageIndex = pageIndex,
            elapsedMs = elapsed,
            rawAssetSha256 = sha256Hex(file.bytes),
        )
        onProgress("乐理校验")
        ProofreadingModel(
            file = file,
            pageIndex = pageIndex,
            pageCount = pageCount,
            decoded = decoded,
            proof = proof,
            issues = ScoreSemantics.validate(proof.page.score),
            elapsedMs = elapsed,
        )
    } catch (e: HomrNoStaffDetectedException) {
        throw IllegalStateException("未检测到五线谱：可能是封面/文字页、页面过小或全是 TAB（TAB 不识别）", e)
    } catch (e: HomrRecognitionCancelledException) {
        if (timeoutTriggered) throw OmrTimeoutException(timeoutMs) else throw OmrCancelledException()
    }
}
