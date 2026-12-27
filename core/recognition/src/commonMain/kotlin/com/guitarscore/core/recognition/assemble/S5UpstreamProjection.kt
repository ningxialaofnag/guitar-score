package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.PitchStep
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.page.PageBundleVerificationResult

/**
 * v66 Phase-D read-only projection from a verified page bundle into S5 working shapes.
 *
 * This is deliberately NOT an accepted [S5ScoreEvidence] or a Score producer. It copies only facts
 * that the upstream DTO states explicitly and records every missing or non-mappable S5 requirement
 * as a deterministic gap. In particular, a null semantic field is not upgraded to a verified
 * "printed none", and observations are never promoted into semantic event facts.
 */
data class S5UpstreamGap(
    val code: String,
    val path: String,
    val detail: String,
)

data class S5UpstreamPageProjection(
    val pageIndex: Int,
    val pageId: String,
    val sourceHash: String,
    val preprocessVersion: String,
    val manifestSha256: String,
    val manifestWarnings: List<String>,
    val systems: List<S5UpstreamSystemProjection>,
)

data class S5UpstreamSystemProjection(
    val systemIndex: Int,
    /** The manifest's retained order value; [systemIndex] is the verified list position. */
    val manifestOrder: Int,
    val systemId: String,
    val cropSha256: String,
    val measures: List<S5UpstreamMeasureProjection>,
)

/** One source measure kept verbatim beside its scheduled address; its DTO is never rewritten. */
data class S5UpstreamMeasureProjection(
    val measureInSystem: Int,
    val source: RecognitionMeasure,
)

/**
 * A partial projection: the mapped lists are safe to inspect, but they are not a complete S5 input.
 * Every element of [gaps] means at least one required fact is absent or not representable from the
 * verified page bundle alone. [contextNotEstablished] lists the whole-score context that still
 * needs explicit host evidence; none of it is derived here.
 */
data class S5UpstreamProjectionResult(
    val pages: List<S5UpstreamPageProjection>,
    val mappedMeasures: List<S5MeasureEvidence>,
    val mappedEvents: List<S5EventEvidence>,
    val partialEventProperties: List<S5EventPropertyEvidence>,
    val unresolvedItems: List<S5UnresolvedEvidence>,
    val gaps: List<S5UpstreamGap>,
    val contextNotEstablished: List<String>,
    /** RFC-2026-017 mapped printed instruction texts (expression_text). */
    val expressionTexts: List<S5ExpressionTextEvidence> = emptyList(),
)

/** Source-addressed printed expression text; no truth/page-coordinate lookup. */
data class S5ExpressionTextEvidence(
    val pageIndex: Int,
    val systemIndex: Int,
    val measureInSystem: Int,
    val tickInMeasure: Int,
    val text: String,
)

private sealed interface S5ParsedRational {
    data object Missing : S5ParsedRational
    data class Invalid(val detail: String) : S5ParsedRational
    data class Ok(val value: S5QuarterDuration) : S5ParsedRational
}

/**
 * Pure mapping/audit entry. Inputs are already verifier-verified page bundles; this object rechecks
 * the cross-page/order/identity fields it relies on but does not re-run file hashing, schema or S4.
 * It never reads a clock/file/network, never calls S4 or a model and never changes its inputs.
 */
object S5UpstreamProjection {
    private val RATIONAL = Regex("^(-?(?:0|[1-9][0-9]*))(?:/([1-9][0-9]*))?$")

    /** Whole-score context not established by page bundles (each needs explicit host evidence). */
    val CONTEXT_NOT_ESTABLISHED: List<String> = listOf(
        "score_id", "score_revision", "meta", "source", "revision_history", "tuning", "capo",
        "ticks_per_quarter", "parts", "written_to_sounding_semitones_by_part", "playback_map",
        "slurs", "tempo_map", "key_signatures", "time_signatures", "rehearsal_marks",
        "unparsed_nodes", "harmonies",
    )

    fun project(verifiedPages: List<PageBundleVerificationResult.Verified>?): S5UpstreamProjectionResult {
        val gaps = mutableListOf<S5UpstreamGap>()
        fun gap(code: String, path: String, detail: String) {
            gaps += S5UpstreamGap(code, path, detail)
        }
        fun empty(): S5UpstreamProjectionResult = S5UpstreamProjectionResult(
            pages = emptyList(), mappedMeasures = emptyList(), mappedEvents = emptyList(),
            partialEventProperties = emptyList(), unresolvedItems = emptyList(),
            gaps = gaps, contextNotEstablished = CONTEXT_NOT_ESTABLISHED,
            expressionTexts = emptyList(),
        )

        if (verifiedPages == null) {
            gap("missing_verified_pages", "pages", "没有已验证页包；缺输入不是已证空")
            return empty()
        }
        if (verifiedPages.isEmpty()) {
            gap("verified_pages_required", "pages", "至少要有一页已验证页包")
            return empty()
        }

        // Whole-input structural gate: fail closed before emitting any partial semantic object.
        var previousPage = -1L
        verifiedPages.forEachIndexed { pi, verified ->
            val m = verified.manifest
            val r = verified.result
            val e = verified.evidence
            val path = "pages[$pi]"
            if (m.pageIndex < 0 || m.pageIndex != r.pageIndex) {
                gap("page_identity_mismatch", "$path.page_index", "manifest/result 页号不一致或为负：${m.pageIndex}/${r.pageIndex}")
            }
            if (m.pageId != r.pageId || m.pageId.isBlank()) {
                gap("page_identity_mismatch", "$path.page_id", "manifest/result 页标识不一致或为空")
            }
            if (m.source.fileHash != r.sourceHash) {
                gap("page_identity_mismatch", "$path.source_hash", "manifest 来源哈希与页结果不一致")
            }
            if (m.preprocessVersion != r.preprocessVersion) {
                gap("page_identity_mismatch", "$path.preprocess_version", "manifest 与页结果预处理版本不一致")
            }
            if (r.manifestSha256.isBlank()) {
                gap("missing_manifest_sha256", "$path.manifest_sha256", "页结果未携带 manifest 字节哈希")
            }
            if (e.pageIndex != m.pageIndex || e.pageId != m.pageId) {
                gap("page_identity_mismatch", "$path.evidence", "证据页号/页标识与 manifest 不一致")
            }
            if (m.pageIndex.toLong() != previousPage + 1L) {
                gap("page_order_gap_or_duplicate", path, "页必须从 0 起连续且按原顺序提供；期望 ${previousPage + 1}，实际 ${m.pageIndex}")
            }
            previousPage = m.pageIndex.toLong()
            if (m.systems.isEmpty()) {
                gap("systems_required", "$path.systems", "成功页必须至少有一个系统；跳过页不能伪装为可演奏页")
            }
            if (r.lines.size != m.systems.size) {
                gap("manifest_result_line_count_mismatch", "$path.lines", "manifest systems=${m.systems.size}，result lines=${r.lines.size}")
            } else {
                m.systems.forEachIndexed { si, system ->
                    val line = r.lines[si]
                    if (line.systemId != system.systemId || line.cropSha256 != system.cropSha256) {
                        gap("manifest_result_line_mismatch", "$path.systems[$si]", "manifest 与 result 的系统身份/裁图哈希顺序不一致")
                    }
                }
            }
        }
        if (gaps.isNotEmpty()) return empty()

        val pages = mutableListOf<S5UpstreamPageProjection>()
        val mappedMeasures = mutableListOf<S5MeasureEvidence>()
        val mappedEvents = mutableListOf<S5EventEvidence>()
        val partialProperties = mutableListOf<S5EventPropertyEvidence>()
        val unresolved = mutableListOf<S5UnresolvedEvidence>()
        val expressionTexts = mutableListOf<S5ExpressionTextEvidence>()

        for (verified in verifiedPages) {
            val manifest = verified.manifest
            val result = verified.result
            val evidence = verified.evidence
            val pageIndex = manifest.pageIndex

            manifest.warnings.forEachIndexed { i, warning ->
                gap("manifest_warning_not_mapped", "p$pageIndex.warnings[$i]", warning)
            }
            val systemProjections = mutableListOf<S5UpstreamSystemProjection>()
            for ((systemIndex, system) in manifest.systems.withIndex()) {
                val line = result.lines[systemIndex]
                val systemPath = "p$pageIndex.s$systemIndex"
                line.observations.forEachIndexed { i, observation ->
                    gap(
                        "observation_not_mapped", "$systemPath.obs[${observation.id}]",
                        "观察 #$i 仅作辅助证据，不升级为 alter/accidental_display/fingering/stem 等语义值（kind=${observation.kind}）",
                    )
                }
                val measureProjections = mutableListOf<S5UpstreamMeasureProjection>()
                if (line.measures.isEmpty()) {
                    gap("measures_required", "$systemPath.measures", "来源系统没有任何小节；不补占位小节")
                }
                val seenEventIds = HashSet<String>()
                for ((measureInSystem, measure) in line.measures.withIndex()) {
                    val mpath = "$systemPath.m$measureInSystem"
                    measureProjections += S5UpstreamMeasureProjection(measureInSystem, measure)
                    mappedMeasures += S5MeasureEvidence(
                        pageIndex = pageIndex,
                        systemIndex = systemIndex,
                        measureInSystem = measureInSystem,
                        displayNumber = measure.number.toString(),
                        durationQuarters = null,
                        voices = null,
                    )
                    gap(
                        "missing_measure_duration", "$mpath.duration_quarters",
                        "LineResult 小节无名义时值字段；不从拍号、事件最长时值或固定 4/4 反推",
                    )
                    if (measure.events.isEmpty()) {
                        gap("missing_voice_bindings", "$mpath.voices", "该小节没有事件，也没有显式声部绑定证据")
                    }
                    val seenVoice = HashSet<Pair<Int, String>>()
                    measure.events.forEachIndexed { eventIndex, event ->
                        val epath = "$mpath.e:${event.id.ifBlank { "[$eventIndex]" }}"
                        if (event.id.isBlank()) gap("invalid_event_id", "$epath.id", "来源事件局部标识为空")
                        else if (!seenEventIds.add(event.id)) {
                            gap("duplicate_event_id", "$epath.id", "同一行事件局部标识 '${event.id}' 重复；不静默覆盖或改名")
                        }
                        val staffOk = event.staff in 1..8
                        if (!staffOk || event.voice.isBlank()) {
                            gap("invalid_voice_source", "$epath.voice", "来源 staff 须为 1..8，voice 须非空")
                        } else if (seenVoice.add(event.staff to event.voice)) {
                            gap(
                                "missing_voice_binding", "$epath.voice",
                                "来源 staff=${event.staff}/voice='${event.voice}'（staff 为 1 起）没有 partId/voiceIndex 绑定；不把字符串 voice 猜成整数",
                            )
                        }

                        val isRest = event.rest
                        if ((event.kind == "rest") != event.rest) {
                            gap("event_kind_rest_mismatch", "$epath.kind_rest", "kind='${event.kind}' 与 rest=${event.rest} 冲突；保留原值并阻塞")
                        }
                        val step = when (event.step) {
                            null -> null
                            "C" -> PitchStep.C; "D" -> PitchStep.D; "E" -> PitchStep.E; "F" -> PitchStep.F
                            "G" -> PitchStep.G; "A" -> PitchStep.A; "B" -> PitchStep.B
                            else -> {
                                gap("invalid_event_step", "$epath.step", "未知 step='${event.step}'")
                                null
                            }
                        }
                        if (isRest) {
                            if (event.step != null || event.alter != null || event.octave != null) {
                                gap("rest_has_pitch_fields", "$epath.pitch", "休止符来源同时带 step/alter/octave；不静默清除而不留账")
                            }
                        } else {
                            if (event.step == null) gap("missing_event_step", "$epath.step", "非休止符来源 step 为 null")
                            if (event.alter == null) gap("missing_event_alter", "$epath.alter", "非休止符来源 alter 为 null")
                            if (event.octave == null) gap("missing_event_octave", "$epath.octave", "非休止符来源 octave 为 null")
                        }

                        fun exact(raw: String?, missingCode: String, field: String): S5QuarterDuration? {
                            return when (val parsed = parseExact(raw)) {
                                S5ParsedRational.Missing -> {
                                    gap(missingCode, "$epath.$field", "来源 ${field.split('_')[0]} 为 null")
                                    null
                                }
                                is S5ParsedRational.Invalid -> {
                                    gap("invalid_upstream_rational", "$epath.$field", parsed.detail)
                                    null
                                }
                                is S5ParsedRational.Ok -> parsed.value
                            }
                        }
                        val onset = exact(event.onset, "missing_event_onset", "onset")
                        val duration = exact(event.duration, "missing_event_duration", "duration")

                        mappedEvents += S5EventEvidence(
                            pageIndex = pageIndex,
                            systemIndex = systemIndex,
                            measureInSystem = measureInSystem,
                            localEventId = event.id,
                            voice = null,
                            onsetQuarters = onset,
                            durationQuarters = duration,
                            isGrace = event.grace,
                            isRest = isRest,
                            step = step,
                            alter = event.alter,
                            octave = event.octave,
                            accidentalDisplay = null,
                            localChordId = null,
                            localBeamGroupId = null,
                        )
                        gap(
                            "missing_accidental_display", "$epath.accidental_display",
                            "LineResult 无事件级印刷临时记号结构字段；观察不填入 S5EventEvidence",
                        )

                        val dots = when {
                            event.dots < 0 -> {
                                gap("invalid_event_dots", "$epath.dots", "附点数 ${event.dots} 为负")
                                null
                            }
                            event.dots == 0 -> S5PrintedFact.VerifiedNone
                            else -> S5PrintedFact.Present(event.dots)
                        }
                        val graceType: S5PrintedFact<String>? = if (!event.grace) {
                            S5PrintedFact.VerifiedNone
                        } else if (event.type == null) {
                            gap("missing_grace_type", "$epath.grace_type", "装饰音 type 为 null；不反推类型")
                            null
                        } else {
                            S5PrintedFact.Present(event.type)
                        }
                        val graceSlash: S5PrintedFact<Boolean>? = if (!event.grace) {
                            S5PrintedFact.VerifiedNone
                        } else if (event.graceSlash == null) {
                            null
                        } else {
                            S5PrintedFact.Present(event.graceSlash)
                        }
                        val dynamics: S5PrintedFact<String>? = if (event.dynamic == null) {
                            null
                        } else {
                            S5PrintedFact.Present(event.dynamic)
                        }
                        val printedRightFinger: S5PrintedFact<String>? = if (event.fingerRight == null) {
                            null
                        } else {
                            S5PrintedFact.Present(event.fingerRight)
                        }
                        // RFC-2026-016: a supplied articulations list is the printed
                        // fact itself; an explicit empty list needs a verified-empty
                        // attestation, while an absent/null field stays "not supplied"
                        // and keeps the historical missing_articulations gap.
                        val articulations: S5VerifiedList<String>? = event.articulations?.let { values ->
                            S5VerifiedList(
                                values,
                                if (values.isEmpty()) "line_result_event_articulations_verified_none" else null,
                            )
                        }
                        partialProperties += S5EventPropertyEvidence(
                            ref = S5LocalNoteRef(pageIndex, systemIndex, event.id),
                            chordGroup = null,
                            beamGroup = null,
                            dots = dots,
                            graceType = graceType,
                            graceSlash = graceSlash,
                            graceStealTime = if (event.grace) null else S5PrintedFact.VerifiedNone,
                            articulations = articulations,
                            ornaments = null,
                            techniques = null,
                            dynamics = dynamics,
                            printedRightFinger = printedRightFinger,
                            velocity = null,
                            stemDirection = null,
                            fingering = null,
                            reviewStatus = null,
                        )

                        gap("missing_chord_group", "$epath.chord_group", "LineResult 无 chord_id/chord 组证据；不把同时发声音或 notehead 当和弦")
                        gap("missing_beam_group", "$epath.beam_group", "LineResult 无符尾组标识字段")
                        if (event.grace) {
                            if (event.graceSlash == null) {
                                gap("missing_grace_slash", "$epath.grace_slash", "装饰音来源无 slash 字段")
                            }
                            gap("missing_grace_steal_time", "$epath.grace_steal_time", "来源无装饰音抢时值字段")
                        }
                        if (event.articulations == null) {
                            gap("missing_articulations", "$epath.articulations", "来源无结构化演奏法列表字段")
                        }
                        gap("missing_ornaments", "$epath.ornaments", "来源无结构化装饰法列表字段")
                        gap("missing_techniques", "$epath.techniques", "来源 tech 为自由文本，未定义到冻结 Techniques 子结构的确定性映射")
                        if (event.dynamic == null) {
                            gap("missing_dynamics", "$epath.dynamics", "来源无事件级力度字段")
                        }
                        if (event.fingerRight == null) {
                            gap("missing_printed_right_finger", "$epath.printed_right_finger", "来源无经证实的印刷右手指法；不推测")
                        }
                        gap("missing_velocity", "$epath.velocity", "来源无事件级 MIDI 力度字段")
                        gap("missing_stem_direction", "$epath.stem_direction", "事件无语义符干方向字段；stem 观察不填入")
                        gap("missing_fingering", "$epath.fingering", "来源只有左手/右手指号文本，无弦/品/指法来源，无法形成 NotAssigned/Assigned")
                        gap("missing_review_status", "$epath.review_status", "LineResult 无每事件 review_status；pending 单独保留并阻断")

                        if (event.tech != null) {
                            gap("tech_text_not_structured", "$epath.tech", "未被 S5 采用的自由文本 tech='${event.tech}' 保留在来源投影中；未猜成 Techniques")
                        }
                        if (event.fingerLeft != null || event.fingerRight != null) {
                            gap("fingering_text_not_assignable", "$epath.finger", "来源指号 left=${event.fingerLeft}/right=${event.fingerRight} 保留；无弦品/来源，不拼成 Assigned 或 NotAssigned")
                        }
                        if (event.tuplet != null) {
                            gap("tuplet_not_mapped", "$epath.tuplet", "来源连音组信息未映射到冻结字段；时值仍只取来源精确 duration")
                        }
                        if (event.notehead != null) {
                            gap("notehead_not_mapped", "$epath.notehead", "来源 notehead='${event.notehead}' 保留在来源投影中，S5 候选 Score 无对应字段")
                        }
                        if (event.tie?.start == true || event.tie?.stop == true) {
                            gap("tie_group_and_pair_not_available", "$epath.tie", "来源只有逐端 start/stop 布尔值，无配对端点/同组标识；不自动匹配")
                        }
                        if (event.slur?.start == true || event.slur?.stop == true) {
                            gap("slur_group_and_pair_not_available", "$epath.slur", "来源只有逐端 start/stop/kind（kind 可空且未校验冻结枚举），无 slur_id/配对端点；不自动匹配")
                        }
                    }
                    measure.texts.forEachIndexed { i, text ->
                        if (text.kind == "instruction" && text.text.isNotBlank()) {
                            expressionTexts += S5ExpressionTextEvidence(
                                pageIndex = pageIndex,
                                systemIndex = systemIndex,
                                measureInSystem = measureInSystem,
                                tickInMeasure = 0,
                                text = text.text,
                            )
                        } else {
                            gap("upstream_text_not_mapped", "$mpath.texts[$i]", "文本 id='${text.id}' kind='${text.kind}' 原文保留在来源投影中；未映射到 meta/tempo/rehearsal/unparsed")
                        }
                    }
                    measure.unknownSymbols.forEachIndexed { i, symbol ->
                        gap("upstream_unknown_symbol_not_mapped", "$mpath.unknown_symbols[$i]", "未知符号 id='${symbol.id}' 保留在来源投影中；缺少 UnparsedNode 所需父路径/原始片段/来源格式，不伪造 raw_fragment")
                    }
                    measure.warnings.forEachIndexed { i, warning ->
                        gap("upstream_measure_warning_not_mapped", "$mpath.warnings[$i]", warning)
                    }
                }
                line.uncertainties.forEachIndexed { i, item ->
                    unresolved += S5UnresolvedEvidence.Uncertainty(item)
                    gap("upstream_uncertainty_present", "$systemPath.uncertainties[$i]", "未决 ${item.id} 原样保留并阻断")
                }
                systemProjections += S5UpstreamSystemProjection(
                    systemIndex = systemIndex,
                    manifestOrder = system.order,
                    systemId = system.systemId,
                    cropSha256 = system.cropSha256,
                    measures = measureProjections,
                )
            }
            evidence.pendingList.forEachIndexed { i, item ->
                unresolved += S5UnresolvedEvidence.Pending(item)
                gap("upstream_pending_present", "p$pageIndex.evidence.pending[$i]", "未决 ${item.id} 原样保留并阻断")
            }
            evidence.violations.forEachIndexed { i, item ->
                unresolved += S5UnresolvedEvidence.Violation(item)
                gap("upstream_violation_present", "p$pageIndex.evidence.violations[$i]", "违规 ${item.id} 原样保留并阻断")
            }
            pages += S5UpstreamPageProjection(
                pageIndex = pageIndex,
                pageId = manifest.pageId,
                sourceHash = result.sourceHash,
                preprocessVersion = result.preprocessVersion,
                manifestSha256 = result.manifestSha256,
                manifestWarnings = manifest.warnings,
                systems = systemProjections,
            )
        }

        return S5UpstreamProjectionResult(
            pages = pages,
            mappedMeasures = mappedMeasures,
            mappedEvents = mappedEvents,
            partialEventProperties = partialProperties,
            unresolvedItems = unresolved,
            gaps = gaps,
            contextNotEstablished = CONTEXT_NOT_ESTABLISHED,
            expressionTexts = expressionTexts,
        )
    }

    private fun parseExact(raw: String?): S5ParsedRational {
        if (raw == null) return S5ParsedRational.Missing
        val match = RATIONAL.matchEntire(raw) ?: return S5ParsedRational.Invalid("来源有理数字符串 '$raw' 非法")
        val numerator = match.groupValues[1].toLongOrNull()
            ?: return S5ParsedRational.Invalid("有理数分子 '$raw' 超出 Long")
        val denominator = if (match.groupValues[2].isEmpty()) 1L else match.groupValues[2].toLongOrNull()
            ?: return S5ParsedRational.Invalid("有理数分母 '$raw' 超出 Long")
        if (numerator < 0L) return S5ParsedRational.Invalid("来源时值/位置 '$raw' 为负；时间轴不接受负值")
        return S5ParsedRational.Ok(S5QuarterDuration(numerator, denominator))
    }
}
