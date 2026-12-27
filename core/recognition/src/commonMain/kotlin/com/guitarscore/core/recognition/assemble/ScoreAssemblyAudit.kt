package com.guitarscore.core.recognition.assemble

import com.guitarscore.core.recognition.AcceptedPage
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.page.PageBundleVerificationResult

/** One concrete reason a page input cannot yet be treated as complete Score semantics. */
data class ScoreAssemblyGap(
    val code: String,
    val pageIndex: Int? = null,
    val pageId: String? = null,
    val systemId: String? = null,
    val measureNumber: Int? = null,
    val eventId: String? = null,
    val detail: String,
)

/** A required global decision/source that is not present in the recognition DTOs. */
data class ScoreAssemblyPolicyGap(
    val code: String,
    val fields: List<String>,
)

/**
 * S5/V21-501 read-only preflight. It never invents missing Score fields: [dataGaps] lists gaps visible in the
 * supplied pages and [policyGaps] lists the approved-output policies still unavailable to this pure function.
 * A page that passes the data checks is only structurally complete; it is not an accepted Score.
 */
data class ScoreAssemblyAuditReport(
    val pageCount: Int,
    val systemCount: Int,
    val measureCount: Int,
    val eventCount: Int,
    val noteCount: Int,
    val restCount: Int,
    val dataGaps: List<ScoreAssemblyGap>,
    val policyGaps: List<ScoreAssemblyPolicyGap>,
) {
    val dataChecksPassed: Boolean get() = pageCount > 0 && dataGaps.isEmpty()
    val scoreAssemblyBlocked: Boolean get() = !dataChecksPassed || policyGaps.isNotEmpty()
}

/**
 * Projects a result that the caller obtained as [PageBundleVerificationResult.Verified]. This convenience mapping
 * does not verify again and does not create a Score; the CLI only calls it after independently checking disk bytes.
 */
fun PageBundleVerificationResult.Verified.asAcceptedPage(): AcceptedPage =
    AcceptedPage(manifest = manifest, lines = result.lines, evidence = evidence)

/**
 * Pure S5/V21-501 input audit: validates page identity/coverage/evidence bindings and inventories missing
 * rhythm/pitch/voice semantics. It does not call a model, alter a line, resolve uncertainty, or produce a Score.
 * G1/G2 policies remain explicit in [POLICY_GAPS]; this object must not be used as their implicit default.
 */
object ScoreAssemblyAuditor {
    private val SHA256 = Regex("^[0-9a-f]{64}$")
    private val PAGE_ID = Regex("^p[0-9]{3}$")
    val POLICY_GAPS: List<ScoreAssemblyPolicyGap> = listOf(
        ScoreAssemblyPolicyGap(
            "score_identity_and_revision",
            listOf("version", "score_id", "score_revision", "meta", "source", "revision_history"),
        ),
        ScoreAssemblyPolicyGap(
            "instrument_setup_and_parts",
            listOf("tuning", "capo", "ticks_per_quarter", "parts"),
        ),
        ScoreAssemblyPolicyGap(
            "performance_and_notation_maps",
            listOf("playback_map", "slurs", "tempo_map", "key_signatures", "time_signatures", "rehearsal_marks", "unparsed_nodes"),
        ),
        ScoreAssemblyPolicyGap(
            "written_to_sounding_and_tick_conversion",
            listOf("pitch_midi", "pitch_name", "onset_tick", "duration_tick", "staff_index", "voice_index", "part_id"),
        ),
    )

    fun audit(pages: List<AcceptedPage>): ScoreAssemblyAuditReport {
        val gaps = ArrayList<ScoreAssemblyGap>()
        if (pages.isEmpty()) gaps += ScoreAssemblyGap("no_pages", detail = "没有可汇总的已接受页")

        var systemCount = 0
        var measureCount = 0
        var eventCount = 0
        var noteCount = 0
        var restCount = 0
        var previousPageIndex: Int? = null

        for (page in pages) {
            val m = page.manifest
            val pageIndex = m.pageIndex
            val pageId = m.pageId
            fun gap(
                code: String,
                systemId: String? = null,
                measureNumber: Int? = null,
                eventId: String? = null,
                detail: String,
            ) = gaps.add(ScoreAssemblyGap(code, pageIndex, pageId, systemId, measureNumber, eventId, detail))

            if (previousPageIndex != null && pageIndex <= previousPageIndex!!) {
                gap("page_index_not_increasing", detail = "page_index=$pageIndex 不大于上一页 $previousPageIndex")
            }
            previousPageIndex = pageIndex
            if (pageIndex < 0 || !PAGE_ID.matches(pageId)) gap("invalid_page_identity", detail = "page_index=$pageIndex page_id=$pageId")
            if (m.quality.status != "pass") gap("page_not_pass", detail = "quality.status=${m.quality.status}")
            if (m.noStaff) gap("no_staff_page", detail = "no_staff=true 不是可识别的已接受页")
            if (m.systems.isEmpty()) gap("empty_page", detail = "systems 为空")

            val e = page.evidence
            if (
                e.pageIndex != pageIndex || e.pageId != pageId || e.sourceHash != m.source.fileHash ||
                e.preprocessVersion != m.preprocessVersion
            ) {
                gap(
                    "evidence_page_mismatch",
                    detail = "证据页身份/来源/预处理版本与 manifest 不一致",
                )
            }
            val resultHash = e.resultJsonSha256
            if (resultHash == null || !SHA256.matches(resultHash)) {
                gap("evidence_result_hash_missing", detail = "页证据未携带合法的 result_json_sha256")
            }
            for (pending in e.pendingList) {
                gap(
                    "unresolved_pending",
                    measureNumber = pending.measure,
                    detail = "pending '${pending.id}' kind=${pending.kind}：${pending.reason}",
                )
            }

            if (page.lines.size != m.systems.size) {
                gap("line_coverage_mismatch", detail = "lines=${page.lines.size}，systems=${m.systems.size}")
            }

            val seenSystemIds = HashSet<String>()
            val seenOrders = HashSet<Int>()
            for (system in m.systems) {
                if (!seenSystemIds.add(system.systemId)) gap("duplicate_system_identity", systemId = system.systemId, detail = "重复 system_id")
                if (!seenOrders.add(system.order)) gap("duplicate_system_identity", systemId = system.systemId, detail = "重复 system.order=${system.order}")
            }

            val pairCount = minOf(page.lines.size, m.systems.size)
            for (i in 0 until pairCount) {
                val system = m.systems[i]
                val line = page.lines[i]
                systemCount++
                if (line.systemId != system.systemId || line.cropSha256 != system.cropSha256) {
                    gap(
                        "line_binding_mismatch",
                        systemId = line.systemId,
                        detail = "line[${line.systemId}/${line.cropSha256.take(8)}] 与 manifest[${system.systemId}/${system.cropSha256.take(8)}] 不符",
                    )
                }
                if (
                    line.schemaVersion != RecognitionSchemaVersions.LINE_RESULT &&
                    line.schemaVersion != RecognitionSchemaVersions.LINE_RESULT_1_1
                ) {
                    gap("unsupported_line_version", systemId = line.systemId, detail = "schema_version=${line.schemaVersion}")
                }
                for (uncertainty in line.uncertainties) {
                    gap(
                        "uncertain_event",
                        systemId = line.systemId,
                        measureNumber = uncertainty.measure,
                        eventId = uncertainty.eventId,
                        detail = "uncertainty '${uncertainty.id}' kind=${uncertainty.kind}：${uncertainty.reason}",
                    )
                }
                if (line.measures.isEmpty()) {
                    gap("no_measures", systemId = line.systemId, detail = "本系统没有任何小节")
                    continue
                }
                for (measure in line.measures) {
                    measureCount++
                    val measureNumber = measure.number
                    if (measure.barlineEnd == "unknown") {
                        gap("unknown_barline", line.systemId, measureNumber, detail = "barline_end=unknown，反复/跳转结构未被确定")
                    }
                    for (text in measure.texts) {
                        gap(
                            "unmapped_text",
                            line.systemId,
                            measureNumber,
                            detail = "text '${text.id}' kind=${text.kind} 尚无 Score 字段映射",
                        )
                    }
                    for (symbol in measure.unknownSymbols) {
                        gap(
                            "unknown_symbol",
                            line.systemId,
                            measureNumber,
                            detail = "unknown_symbol '${symbol.id}'：${symbol.description ?: "无描述"}",
                        )
                    }
                    for (event in measure.events) {
                        eventCount++
                        if (event.kind == "note") {
                            noteCount++
                            if (event.step == null || event.octave == null || event.alter == null) {
                                gap(
                                    "missing_pitch",
                                    line.systemId,
                                    measureNumber,
                                    event.id,
                                    "note 缺少 step/octave/alter（三者都是必要拼写信息）",
                                )
                            }
                        } else {
                            restCount++
                        }
                        if (event.duration == null) {
                            gap("missing_duration", line.systemId, measureNumber, event.id, "duration 为空")
                        }
                        if (event.type == null && !event.grace) {
                            gap("missing_type", line.systemId, measureNumber, event.id, "非装饰音缺少 type")
                        }
                        if (event.onset == null) {
                            gap("missing_onset", line.systemId, measureNumber, event.id, "onset 为空")
                        }
                        if (event.voice.isBlank() || event.voice.equals("unspecified", ignoreCase = true)) {
                            gap("unspecified_voice", line.systemId, measureNumber, event.id, "voice='${event.voice}' 不能作为确定声部")
                        }
                    }
                }
            }
        }

        return ScoreAssemblyAuditReport(
            pageCount = pages.size,
            systemCount = systemCount,
            measureCount = measureCount,
            eventCount = eventCount,
            noteCount = noteCount,
            restCount = restCount,
            dataGaps = gaps,
            policyGaps = POLICY_GAPS,
        )
    }
}
