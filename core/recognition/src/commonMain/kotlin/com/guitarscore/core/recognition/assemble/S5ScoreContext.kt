package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.Part
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.RevisionEntry
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.UnparsedNode

/** One machine-readable refusal of the explicit S5 context; [field] is the context key that failed. */
data class ScoreAssemblyRejection(
    val code: String,
    val field: String,
    val detail: String,
)

/**
 * A host-supplied value plus the proof that an empty list means "verified none" rather than
 * "not recognized". Missing context is represented by the nullable field itself, never by an
 * empty list. Item-level semantic checks are added by later S5 gates, not by this context gate.
 */
data class S5VerifiedList<T>(
    val items: List<T>,
    val emptyAttestation: String? = null,
)

/** Playback structure with the same verified-none rule when repeats, voltas and jumps are all absent. */
data class S5VerifiedPlayback(
    val structure: PlaybackStructure,
    val emptyAttestation: String? = null,
)

/**
 * The user's tuning rule (2026-12-22): standard tuning is the default when the verified score does
 * not mark a non-standard tuning; when the score marks non-standard tuning, that marked snapshot is
 * used. There is no tuning-id whitelist here: a complete, self-consistent snapshot is the evidence.
 */
sealed interface S5TuningEvidence {
    data object NotMarkedInVerifiedScore : S5TuningEvidence
    data class Declared(val tuning: Tuning) : S5TuningEvidence
}

/**
 * Phase-A explicit inputs for an S5 assembly. Every field is nullable so "not supplied" and
 * "explicitly supplied empty/zero" stay distinguishable. This is NOT a frozen contract DTO and
 * does not replace the existing [com.guitarscore.core.recognition.ScoreAssembler] boundary.
 */
data class S5ScoreAssemblyContext(
    val scoreId: String? = null,
    val scoreRevision: Long? = null,
    val meta: ScoreMeta? = null,
    val source: ScoreSource? = null,
    val revisionHistory: S5VerifiedList<RevisionEntry>? = null,
    val tuning: S5TuningEvidence? = null,
    val capo: Int? = null,
    val ticksPerQuarter: Int? = null,
    val parts: List<Part>? = null,
    /** Per-part written→sounding semitone offset; it never includes capo. Keys must equal the part ids. */
    val writtenToSoundingSemitonesByPart: Map<String, Int>? = null,
    val playbackMap: S5VerifiedPlayback? = null,
    val slurs: S5VerifiedList<Slur>? = null,
    val tempoMap: S5VerifiedList<TempoMark>? = null,
    val keySignatures: S5VerifiedList<KeySignature>? = null,
    val timeSignatures: S5VerifiedList<TimeSignature>? = null,
    val rehearsalMarks: S5VerifiedList<RehearsalMark>? = null,
    val unparsedNodes: S5VerifiedList<UnparsedNode>? = null,
    /** Optional in frozen Score, but omission is not proof there are no harmony marks: explicit verified list required. */
    val harmonies: S5VerifiedList<HarmonyMark>? = null,
)

data class S5ContextAdmissionResult(
    val admitted: Boolean,
    val derivedVersion: String?,
    val resolvedTuning: Tuning?,
    val rejections: List<ScoreAssemblyRejection>,
) {
    fun codes(): List<String> = rejections.map { it.code }
}

/**
 * Pure commonMain admission gate for the explicit S5 context (v62 Phase A). It never produces a Score,
 * never reads a file/clock, and never changes input pages. It enforces only context-level provenance,
 * presence, domain constraints and the verified-empty rule; measure/tick/pitch/relations mapping is
 * handled by the next S5 stage.
 */
object S5ContextAdmission {
    private val SHA256 = Regex("^[0-9a-f]{64}$")
    private val PAGE_LIKE_SCORE_ID = Regex("^p[0-9]{3}$")
    private val RFC3339_UTC = Regex("^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})(?:\\.(\\d{1,9}))?Z$")
    private val PITCH_NAME = Regex("^([A-G])(bb|##|b|#)?(-?[0-9]{1,2})$")
    private val STEP_SEMITONES = mapOf(
        "C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11,
    )
    private val ALTER_SEMITONES = mapOf("bb" to -2, "b" to -1, "##" to 2, "#" to 1)

    /** Contract view of standard E–A–D–G–B–E; only the default selection is automatic, not a tuning value guess. */
    val standardTuning: Tuning = Tuning(
        version = MODEL_VERSION,
        tuning_id = "standard",
        name = "Standard",
        strings = listOf(
            StringTuning(1, 64, "E4", "1 E"),
            StringTuning(2, 59, "B3", "2 B"),
            StringTuning(3, 55, "G3", "3 G"),
            StringTuning(4, 50, "D3", "4 D"),
            StringTuning(5, 45, "A2", "5 A"),
            StringTuning(6, 40, "E2", "6 E"),
        ),
    )

    fun check(context: S5ScoreAssemblyContext?): S5ContextAdmissionResult {
        if (context == null) {
            return S5ContextAdmissionResult(
                admitted = false,
                derivedVersion = null,
                resolvedTuning = null,
                rejections = listOf(
                    ScoreAssemblyRejection(
                        code = "missing_context", field = "context",
                        detail = "没有显式 S5 上下文；不能从未提供的值推断 Score",
                    ),
                ),
            )
        }
        val rejections = mutableListOf<ScoreAssemblyRejection>()
        fun reject(code: String, field: String, detail: String) {
            rejections += ScoreAssemblyRejection(code, field, detail)
        }

        val scoreId = context.scoreId
        if (scoreId.isNullOrBlank()) {
            reject("missing_or_unproven_context", "score_id", "score_id 必须由宿主显式提供且非空")
        } else if (PAGE_LIKE_SCORE_ID.matches(scoreId)) {
            reject("unproven_score_id", "score_id", "页号形状 '$scoreId' 不能充当乐谱稳定标识")
        }

        val revision = context.scoreRevision
        if (revision == null || revision < 1) {
            reject("missing_or_unproven_context", "score_revision", "score_revision 必须显式给出且 ≥1")
        }

        if (context.meta == null) {
            reject("missing_or_unproven_context", "meta", "meta 整对象缺失；已提供字段可为 null")
        }

        val source = context.source
        if (source == null) {
            reject("missing_or_unproven_context", "source", "source 必须来自宿主真实导入事实")
        } else {
            if (source.provenance != SourceProvenance.OMR) {
                reject("unsupported_provenance_for_omr_path", "source.provenance", "本 OMR 路径只接受 provenance=omr")
            }
            if (source.type != SourceType.IMAGE && source.type != SourceType.PDF) {
                reject("unsupported_source_type_for_omr_path", "source.type", "本 OMR 路径只接受 image/pdf 源")
            }
            if (source.source_file_ref.isNullOrBlank()) {
                reject("unverified_source_asset", "source.source_file_ref", "图像/PDF 源必须有非空源文件引用")
            }
            if (source.raw_assets.isEmpty()) {
                reject("unverified_source_asset", "source.raw_assets", "OMR 源至少要有原始图资产，不得用空数组冒充")
            }
            source.raw_assets.forEachIndexed { i, asset ->
                val bad =
                    asset.asset_id.isBlank() || asset.file_ref.isBlank() ||
                        !SHA256.matches(asset.sha256) || asset.width_px <= 0 || asset.height_px <= 0
                if (bad) {
                    reject(
                        "unverified_source_asset", "source.raw_assets[$i]",
                        "asset_id/file_ref/sha256(64 位小写 hex)/正宽高必须完整",
                    )
                }
            }
        }

        val resolvedTuning: Tuning? = when (val evidence = context.tuning) {
            null -> {
                reject("missing_or_unproven_context", "tuning", "缺少定弦证据；谱面未标非标时要显式给 NotMarkedInVerifiedScore")
                null
            }
            S5TuningEvidence.NotMarkedInVerifiedScore -> standardTuning
            is S5TuningEvidence.Declared -> {
                val bad = tuningProblem(evidence.tuning)
                if (bad != null) {
                    reject("tuning_snapshot_inconsistent", "tuning", bad)
                    null
                } else {
                    evidence.tuning
                }
            }
        }

        val capo = context.capo
        if (capo == null) {
            reject("missing_or_unproven_context", "capo", "capo 必须显式给出；0 才表示无变调夹")
        } else if (capo !in 0..24) {
            reject("invalid_capo", "capo", "capo=$capo 越出 0..24")
        }

        val tpq = context.ticksPerQuarter
        if (tpq == null) {
            reject("missing_or_unproven_context", "ticks_per_quarter", "ticks_per_quarter 必须显式给出")
        } else if (tpq !in 24..3840) {
            reject("invalid_ticks_per_quarter", "ticks_per_quarter", "ticks_per_quarter=$tpq 越出 24..3840")
        }

        val parts = context.parts
        if (parts == null) {
            reject("missing_or_unproven_context", "parts", "parts 必须显式给出")
        } else if (parts.isEmpty()) {
            reject("parts_required", "parts", "至少一个声部")
        } else {
            val ids = parts.map { it.part_id }
            if (ids.any { it.isBlank() }) {
                reject("invalid_part_identity", "parts", "part_id 不得为空")
            }
            if (ids.toSet().size != ids.size) {
                reject("parts_duplicate_or_unproven", "parts", "part_id 必须唯一")
            }
            if (parts.any { it.staff_count !in 1..2 }) {
                reject("invalid_part_staff_count", "parts", "staff_count 必须为 1 或 2")
            }
        }

        val offsets = context.writtenToSoundingSemitonesByPart
        if (offsets == null) {
            reject(
                "missing_or_unproven_context", "writtenToSoundingSemitonesByPart",
                "书写→发声偏移必须按声部显式给出；不得默认古典吉他 -12",
            )
        } else if (parts != null) {
            val ids = parts.map { it.part_id }.filter { it.isNotBlank() }.toSet()
            if (ids != offsets.keys) {
                reject(
                    "missing_or_unproven_context", "writtenToSoundingSemitonesByPart",
                    "偏移表必须不多不少覆盖 parts 的 part_id",
                )
            }
        }

        val history = context.revisionHistory
        if (history == null) {
            reject("missing_or_unproven_context", "revision_history", "revision_history 必须显式给出")
        } else {
            if (history.items.isEmpty() && history.emptyAttestation.isNullOrBlank()) {
                reject(
                    "empty_collection_unproven", "revision_history",
                    "显式空历史必须附宿主的已核验凭据（尚无历史的新记录）",
                )
            }
            val seenRevisions = HashSet<Long>()
            history.items.forEachIndexed { i, entry ->
                val field = "revision_history[$i]"
                if (entry.revision < 1) reject("invalid_history_entry", field, "revision 必须 ≥1")
                if (!seenRevisions.add(entry.revision)) reject("invalid_history_entry", field, "revision 重复")
                if (entry.actor.isBlank() || entry.change_kind.isBlank()) {
                    reject("invalid_history_entry", field, "actor/change_kind 不得为空")
                }
                if (!isStrictRfc3339Utc(entry.timestamp_utc)) {
                    reject("invalid_history_timestamp", field, "timestamp_utc 必须是严格 RFC3339 UTC（...Z）")
                }
            }
        }

        val playback = context.playbackMap
        if (playback == null) {
            reject("missing_or_unproven_context", "playback_map", "playback_map 必须显式给出")
        } else if (playback.structure.repeats.isEmpty() &&
            playback.structure.voltas.isEmpty() && playback.structure.jumps.isEmpty() &&
            playback.emptyAttestation.isNullOrBlank()
        ) {
            reject("empty_collection_unproven", "playback_map", "repeats/voltas/jumps 全空时必须附已核验凭据")
        }

        fun requireVerifiedList(name: String, list: S5VerifiedList<*>?) {
            if (list == null) {
                reject("missing_or_unproven_context", name, "$name 必须显式给出")
            } else if (list.items.isEmpty() && list.emptyAttestation.isNullOrBlank()) {
                reject("empty_collection_unproven", name, "$name 为空时必须附已完成核验的凭据")
            }
        }
        requireVerifiedList("slurs", context.slurs)
        requireVerifiedList("tempo_map", context.tempoMap)
        requireVerifiedList("key_signatures", context.keySignatures)
        requireVerifiedList("time_signatures", context.timeSignatures)
        requireVerifiedList("rehearsal_marks", context.rehearsalMarks)
        requireVerifiedList("unparsed_nodes", context.unparsedNodes)
        requireVerifiedList("harmonies", context.harmonies)

        val admitted = rejections.isEmpty()
        return S5ContextAdmissionResult(
            admitted = admitted,
            derivedVersion = if (admitted) MODEL_VERSION else null,
            resolvedTuning = if (admitted) resolvedTuning else null,
            rejections = rejections,
        )
    }

    private fun tuningProblem(tuning: Tuning): String? {
        if (tuning.version.isBlank() || tuning.tuning_id.isBlank() || tuning.name.isBlank()) {
            return "version/tuning_id/name 不得为空"
        }
        if (tuning.strings.size != 6) return "必须恰好六根弦，按 1→6 弦排列"
        for ((index, string) in tuning.strings.withIndex()) {
            if (string.string_id != index + 1) return "strings[$index].string_id 必须为 ${index + 1}"
            if (string.open_pitch_midi !in 0..127) return "strings[$index].open_pitch_midi 越出 0..127"
            val namedMidi = pitchNameToMidi(string.open_pitch_name)
                ?: return "strings[$index].open_pitch_name 不是可解析的书写音名"
            if (namedMidi != string.open_pitch_midi) {
                return "strings[$index] 的 open_pitch_name 与 open_pitch_midi 不一致"
            }
            if (string.open_string_label.isBlank()) return "strings[$index].open_string_label 不得为空"
        }
        return null
    }

    private fun pitchNameToMidi(name: String): Int? {
        val match = PITCH_NAME.matchEntire(name) ?: return null
        val step = STEP_SEMITONES[match.groupValues[1]] ?: return null
        val alter = if (match.groupValues[2].isEmpty()) 0 else ALTER_SEMITONES[match.groupValues[2]] ?: return null
        val octave = match.groupValues[3].toIntOrNull() ?: return null
        val value = 12 * (octave + 1) + step + alter
        return value.takeIf { it in 0..127 }
    }

    private fun isStrictRfc3339Utc(text: String): Boolean {
        val m = RFC3339_UTC.matchEntire(text) ?: return false
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val hour = m.groupValues[4].toInt()
        val minute = m.groupValues[5].toInt()
        val second = m.groupValues[6].toInt()
        if (month !in 1..12) return false
        if (day !in 1..daysInMonth(year, month)) return false
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return false
        return true
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        else -> 0
    }
}
