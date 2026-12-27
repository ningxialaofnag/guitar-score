package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay

/** Stable address of a projected source measure; never a list index or guessed measure number. */
data class S5UpstreamMeasureAddress(
    val pageIndex: Int,
    val systemIndex: Int,
    val measureInSystem: Int,
)

/**
 * Explicit host evidence for facts that the verified page DTO cannot carry. `null` means not
 * supplied; supplying a measure entry with a null field is still not a fact. The host must not use
 * this type to rewrite facts already present in the source projection.
 */
data class S5UpstreamMeasureSupplement(
    val durationQuarters: S5QuarterDuration? = null,
    val voices: List<S5VoiceBinding>? = null,
)

/**
 * Explicit per-event supplement. [property] uses the same S5 PrintedFact/VerifiedList semantics as
 * Phase C: VerifiedNone/Missing are facts about verification, never substitutes for "not supplied".
 * chordGroup/beamGroup values become the Phase-B local group labels when Present.
 */
data class S5UpstreamEventSupplement(
    val voice: S5VoiceBinding? = null,
    val accidentalDisplay: S5PrintedFact<AccidentalDisplay>? = null,
    val property: S5EventPropertyEvidence? = null,
)

/**
 * Host-supplied overlay for the gaps reported by v66. Maps are keyed by explicit stable source
 * addresses. There is no catch-all/default field and no way to silently replace a source fact.
 *
 * [ties]/[slurs] carry verified complete edges (the source only has per-endpoint booleans). An
 * explicitly empty list means verified no such relation. [unresolvedItems] must carry the S5 empty
 * attestation when, after adding source uncertainties/pending/violations, it is empty.
 */
data class S5UpstreamSupplements(
    val measures: Map<S5UpstreamMeasureAddress, S5UpstreamMeasureSupplement> = emptyMap(),
    val events: Map<S5LocalNoteRef, S5UpstreamEventSupplement> = emptyMap(),
    val ties: List<S5TieEvidence>? = null,
    val slurs: List<S5SlurEvidence>? = null,
    /** RFC-2026-015 optional printed glissando spans; null = none supplied (old payload). */
    val glissandos: List<S5GlissandoEvidence>? = null,
    val unresolvedItems: S5VerifiedList<S5UnresolvedEvidence>? = null,
)

/** Merged S5 evidence plus every residual host/source gap. Null evidence means the hard gate failed. */
data class S5UpstreamMergedEvidence(
    val evidence: S5ScoreEvidence?,
    val gaps: List<S5UpstreamGap>,
)

data class S5UpstreamAssemblyResult(
    val mergedEvidence: S5ScoreEvidence?,
    val candidate: S5ScoreCandidateResult,
    val gaps: List<S5UpstreamGap>,
)

/**
 * v67 Phase-D merger. It starts from the v66 read-only projection, applies only explicitly supplied
 * missing facts, checks overlap with source facts and finally hands the result to the unchanged
 * Phase-A/B/C pipeline through [S5CandidateScoreAssembler]. A projection gap is considered closed
 * only when the specific required S5 fact exists in the merged evidence with a valid supplied value;
 * every other gap remains blocking. Residual gaps force admitted=false even if a downstream gate
 * were to accept the partial evidence, so this entry can never return a Score with open symptoms.
 */
object S5UpstreamSupplementMerger {
    /**
     * Source-level contradictions that a host supplement must not repair: a null source pitch or
     * duration is missing source semantics, not a blank for the host to fill. Structural errors
     * already leave the v66 projection empty. Warnings/observations/free text are not hard here
     * because they are auxiliary and are not required S5 fields.
     */
    private val HARD_PROJECTION_CODES: Set<String> = setOf(
        "missing_verified_pages", "verified_pages_required", "page_identity_mismatch",
        "missing_manifest_sha256", "page_order_gap_or_duplicate", "systems_required",
        "manifest_result_line_count_mismatch", "manifest_result_line_mismatch", "measures_required",
        "invalid_event_id", "duplicate_event_id", "invalid_voice_source", "event_kind_rest_mismatch",
        "invalid_event_step", "rest_has_pitch_fields", "missing_event_step", "missing_event_alter",
        "missing_event_octave", "invalid_upstream_rational", "invalid_event_dots",
        "missing_event_onset", "missing_event_duration",
    )

    fun merge(
        projection: S5UpstreamProjectionResult?,
        supplements: S5UpstreamSupplements?,
    ): S5UpstreamMergedEvidence {
        val gaps = mutableListOf<S5UpstreamGap>()
        fun gap(code: String, path: String, detail: String) {
            gaps += S5UpstreamGap(code, path, detail)
        }
        fun refused(projectionGaps: List<S5UpstreamGap>): S5UpstreamMergedEvidence =
            S5UpstreamMergedEvidence(null, projectionGaps)

        if (projection == null) {
            gap("missing_projection", "projection", "没有 v66 上游只读投影")
            return refused(gaps)
        }
        if (projection.pages.isEmpty()) {
            val hard = projection.gaps.filter { it.code in HARD_PROJECTION_CODES }
            if (hard.isNotEmpty()) return refused(hard)
            gap("missing_projection_pages", "projection.pages", "投影没有任何页；不构造空 Score")
            return refused(gaps)
        }
        val hard = projection.gaps.filter { it.code in HARD_PROJECTION_CODES }
        if (hard.isNotEmpty()) return refused(hard)
        if (supplements == null) {
            gap("missing_host_supplements", "supplements", "没有显式宿主补充证据；缺输入不是已证事实")
            return refused(gaps)
        }

        fun mergeDisplay(
            path: String,
            base: S5PrintedFact<AccidentalDisplay>?,
            host: S5PrintedFact<AccidentalDisplay>?,
        ): S5PrintedFact<AccidentalDisplay>? {
            val field = "$path.accidental_display"
            if (base != null && host != null && base != host) {
                gap("host_event_accidental_display_conflict", field, "宿主临时记号证据与投影来源事实冲突；保留来源值")
                return base
            }
            val result = host ?: base
            if (result == null) gap("missing_host_accidental_display", field, "宿主未给显式印刷临时记号事实（含 VerifiedNone）")
            else if (result is S5PrintedFact.Missing) gap("unproven_host_accidental_display", field, "宿主给出 Missing，仍阻塞")
            return result
        }

        val sourceEvents = HashMap<S5LocalNoteRef, com.guitarscore.core.recognition.contracts.RecognitionEvent>()
        projection.pages.forEach { page ->
            page.systems.forEach { system ->
                system.measures.forEach { measure ->
                    measure.source.events.forEach { event ->
                        sourceEvents[S5LocalNoteRef(page.pageIndex, system.systemIndex, event.id)] = event
                    }
                }
            }
        }

        val baseMeasures = LinkedHashMap<S5UpstreamMeasureAddress, S5MeasureEvidence>()
        projection.mappedMeasures.forEach { measure ->
            val address = S5UpstreamMeasureAddress(measure.pageIndex, measure.systemIndex, measure.measureInSystem)
            if (baseMeasures.put(address, measure) != null) {
                gap("duplicate_projected_measure", "p${measure.pageIndex}.s${measure.systemIndex}.m${measure.measureInSystem}", "投影中小节地址重复")
            }
        }
        val mergedMeasures = mutableListOf<S5MeasureEvidence>()
        for ((address, base) in baseMeasures) {
            val path = "p${address.pageIndex}.s${address.systemIndex}.m${address.measureInSystem}"
            val supplied = supplements.measures[address]
            val duration = when {
                supplied?.durationQuarters == null -> {
                    if (base.durationQuarters == null) {
                        gap("missing_host_measure_duration", "$path.duration_quarters", "宿主未给已核小节名义时值")
                    }
                    base.durationQuarters
                }
                base.durationQuarters != null && base.durationQuarters != supplied.durationQuarters -> {
                    gap("host_measure_duration_conflict", "$path.duration_quarters", "宿主时值与投影中已有来源事实冲突")
                    base.durationQuarters
                }
                else -> supplied.durationQuarters
            }
            val voices = when {
                supplied?.voices == null -> {
                    if (base.voices == null) {
                        gap("missing_host_measure_voices", "$path.voices", "宿主未给该小节 voice↔part/staff/voiceIndex 绑定")
                    }
                    base.voices
                }
                base.voices != null && base.voices != supplied.voices -> {
                    gap("host_measure_voices_conflict", "$path.voices", "宿主声部绑定与投影中已有来源事实冲突")
                    base.voices
                }
                else -> supplied.voices
            }
            mergedMeasures += base.copy(durationQuarters = duration, voices = voices)
        }
        supplements.measures.keys.filter { it !in baseMeasures }.forEach { unknown ->
            gap("unknown_measure_supplement", "p${unknown.pageIndex}.s${unknown.systemIndex}.m${unknown.measureInSystem}", "补充证据引用了投影中不存在的小节")
        }
        val mergedByAddress = mergedMeasures.associateBy {
            S5UpstreamMeasureAddress(it.pageIndex, it.systemIndex, it.measureInSystem)
        }

        val baseProperties: Map<S5LocalNoteRef, S5EventPropertyEvidence> =
            projection.partialEventProperties.associateBy { it.ref ?: S5LocalNoteRef() }
        val matchedEventKeys = HashSet<S5LocalNoteRef>()
        val mergedEvents = mutableListOf<S5EventEvidence>()
        val mergedProperties = mutableListOf<S5EventPropertyEvidence>()

        for (baseEvent in projection.mappedEvents) {
            val localId = baseEvent.localEventId
            if (localId.isNullOrBlank()) {
                gap("invalid_event_id", "p${baseEvent.pageIndex}.s${baseEvent.systemIndex}.m${baseEvent.measureInSystem}", "投影事件没有可用局部标识")
                continue
            }
            val key = S5LocalNoteRef(baseEvent.pageIndex, baseEvent.systemIndex, localId)
            val eventPath = "p${baseEvent.pageIndex}.s${baseEvent.systemIndex}.m${baseEvent.measureInSystem}.e:$localId"
            val hostEvent = supplements.events[key]
            if (hostEvent != null) matchedEventKeys += key
            val baseProperty = baseProperties[key] ?: S5EventPropertyEvidence(ref = key)

            val mergedVoice = when {
                hostEvent?.voice == null -> baseEvent.voice
                baseEvent.voice != null && baseEvent.voice != hostEvent.voice -> {
                    gap("host_event_voice_conflict", "$eventPath.voice", "宿主事件声部绑定与投影已有事实冲突")
                    baseEvent.voice
                }
                else -> hostEvent.voice
            }
            if (mergedVoice == null) gap("missing_host_event_voice", "$eventPath.voice", "宿主未给事件到已核声部绑定的显式映射")

            val mergedDisplay = mergeDisplay(eventPath, baseEvent.accidentalDisplay, hostEvent?.accidentalDisplay)

            fun <T> mergeFact(
                name: String,
                base: S5PrintedFact<T>?,
                host: S5PrintedFact<T>?,
            ): S5PrintedFact<T>? {
                val field = "$eventPath.property.$name"
                if (base != null && host != null && base != host) {
                    gap("host_event_property_conflict", field, "宿主事实与投影来源事实不同；保留来源值并阻塞")
                    return base
                }
                val result = host ?: base
                if (result == null) {
                    gap("missing_host_event_property_field", field, "事件属性证据缺失；不补默认值")
                } else if (result is S5PrintedFact.Missing) {
                    gap("unproven_host_event_property_field", field, "宿主明确给出 Missing（未核验），仍阻塞")
                }
                return result
            }

            fun <T> mergeList(
                name: String,
                base: S5VerifiedList<T>?,
                host: S5VerifiedList<T>?,
            ): S5VerifiedList<T>? {
                val field = "$eventPath.property.$name"
                if (base != null && host != null && base != host) {
                    gap("host_event_property_conflict", field, "宿主列表证据与投影来源事实不同；保留来源值并阻塞")
                    return base
                }
                val result = host ?: base
                if (result == null) {
                    gap("missing_host_event_property_field", field, "事件列表属性证据缺失")
                } else if (result.items.isEmpty() && result.emptyAttestation.isNullOrBlank()) {
                    gap("unproven_host_empty_list", field, "空列表缺已核凭据；空不等于已证没有")
                }
                return result
            }

            val hostProperty = if (hostEvent?.property != null) {
                if (hostEvent.property.ref != key) {
                    gap("host_event_property_ref_mismatch", "$eventPath.property.ref", "补充属性 ref 与所在事件地址不一致")
                }
                hostEvent.property
            } else null

            val chordGroup = mergeFact("chordGroup", baseProperty.chordGroup, hostProperty?.chordGroup)
            val beamGroup = mergeFact("beamGroup", baseProperty.beamGroup, hostProperty?.beamGroup)
            val dots = mergeFact("dots", baseProperty.dots, hostProperty?.dots)
            val graceType = mergeFact("graceType", baseProperty.graceType, hostProperty?.graceType)
            val graceSlash = mergeFact("graceSlash", baseProperty.graceSlash, hostProperty?.graceSlash)
            val graceSteal = mergeFact("graceStealTime", baseProperty.graceStealTime, hostProperty?.graceStealTime)
            val articulations = mergeList("articulations", baseProperty.articulations, hostProperty?.articulations)
            val ornaments = mergeList("ornaments", baseProperty.ornaments, hostProperty?.ornaments)
            val techniques = mergeFact("techniques", baseProperty.techniques, hostProperty?.techniques)
            val dynamics = mergeFact("dynamics", baseProperty.dynamics, hostProperty?.dynamics)
            // Optional backward-compatible pure printed fact: absent on both sides
            // means "not supplied", not a missing required host field.
            val printedRightFinger = when {
                baseProperty.printedRightFinger != null && hostProperty?.printedRightFinger != null &&
                    baseProperty.printedRightFinger != hostProperty.printedRightFinger -> {
                    gap("host_event_property_conflict", "$eventPath.property.printedRightFinger", "宿主印刷右手指法证据与投影来源事实不同")
                    baseProperty.printedRightFinger
                }
                else -> hostProperty?.printedRightFinger ?: baseProperty.printedRightFinger
            }
            val velocity = mergeFact("velocity", baseProperty.velocity, hostProperty?.velocity)
            val stem = mergeFact("stemDirection", baseProperty.stemDirection, hostProperty?.stemDirection)
            val mergedFingering = when {
                hostProperty?.fingering == null -> baseProperty.fingering
                baseProperty.fingering != null && baseProperty.fingering != hostProperty.fingering -> {
                    gap("host_event_property_conflict", "$eventPath.property.fingering", "宿主指法证据与投影来源事实不同")
                    baseProperty.fingering
                }
                else -> hostProperty.fingering
            }
            if (mergedFingering == null) {
                gap("missing_host_event_property_field", "$eventPath.property.fingering", "无显式 NotAssigned/Assigned 指法证据")
            } else {
                val source = sourceEvents[key]
                if (source != null) {
                    val printedRight = (printedRightFinger as? S5PrintedFact.Present)?.value
                    when (mergedFingering) {
                        S5FingeringEvidence.NotAssigned -> if (
                            source.fingerLeft != null ||
                            (source.fingerRight != null && printedRight != source.fingerRight)
                        ) {
                            gap("host_event_fingering_source_conflict", "$eventPath.property.fingering", "来源有左右手指号却声明未分配指法（且右指号未被纯印刷事实承载）")
                        }
                        is S5FingeringEvidence.Assigned -> {
                            if (source.fingerLeft != null && mergedFingering.leftFinger?.toString() != source.fingerLeft) {
                                gap("host_event_fingering_source_conflict", "$eventPath.property.fingering.left", "宿主左手指法与来源 finger_left 不一致")
                            }
                            if (source.fingerRight != null && mergedFingering.rightFinger != source.fingerRight) {
                                gap("host_event_fingering_source_conflict", "$eventPath.property.fingering.right", "宿主右手指法与来源 finger_right 不一致")
                            }
                        }
                    }
                }
            }
            val reviewStatus = mergeFact("reviewStatus", baseProperty.reviewStatus, hostProperty?.reviewStatus)

            val chordLocal = when (val fact = chordGroup) {
                is S5PrintedFact.Present -> fact.value
                else -> null
            }
            val beamLocal = when (val fact = beamGroup) {
                is S5PrintedFact.Present -> fact.value
                else -> null
            }
            val finalChord = when {
                baseEvent.localChordId != null && baseEvent.localChordId != chordLocal -> {
                    gap("host_event_group_conflict", "$eventPath.chord_group", "宿主和弦组与投影已有局部标签冲突")
                    baseEvent.localChordId
                }
                else -> baseEvent.localChordId ?: chordLocal
            }
            val finalBeam = when {
                baseEvent.localBeamGroupId != null && baseEvent.localBeamGroupId != beamLocal -> {
                    gap("host_event_group_conflict", "$eventPath.beam_group", "宿主符尾组与投影已有局部标签冲突")
                    baseEvent.localBeamGroupId
                }
                else -> baseEvent.localBeamGroupId ?: beamLocal
            }

            val measureVoices = mergedByAddress[
                S5UpstreamMeasureAddress(baseEvent.pageIndex, baseEvent.systemIndex, baseEvent.measureInSystem)
            ]?.voices
            if (mergedVoice != null && (measureVoices == null || mergedVoice !in measureVoices)) {
                gap("host_event_voice_not_in_measure", "$eventPath.voice", "事件声部绑定不在该小节已给 voices 列表中")
            }

            mergedEvents += baseEvent.copy(
                voice = mergedVoice,
                accidentalDisplay = mergedDisplay,
                localChordId = finalChord,
                localBeamGroupId = finalBeam,
            )
            mergedProperties += S5EventPropertyEvidence(
                ref = key,
                chordGroup = chordGroup,
                beamGroup = beamGroup,
                dots = dots,
                graceType = graceType,
                graceSlash = graceSlash,
                graceStealTime = graceSteal,
                articulations = articulations,
                ornaments = ornaments,
                techniques = techniques,
                dynamics = dynamics,
                printedRightFinger = printedRightFinger,
                velocity = velocity,
                stemDirection = stem,
                fingering = mergedFingering,
                reviewStatus = reviewStatus,
            )
        }
        supplements.events.keys.filter { it !in matchedEventKeys }.forEach { unknown ->
            gap("unknown_event_supplement", "p${unknown.pageIndex}.s${unknown.systemIndex}.e:${unknown.localEventId}", "补充证据引用了投影中不存在的事件")
        }

        val ties = supplements.ties
        if (ties == null) gap("missing_host_tie_evidence", "ties", "宿主未给成对延音证据或显式空表")
        val slurs = supplements.slurs
        if (slurs == null) gap("missing_host_slur_evidence", "slurs", "宿主未给成对连音证据或显式空表")
        val glissandos = supplements.glissandos ?: emptyList()

        val unresolved = when (val hostUnresolved = supplements.unresolvedItems) {
            null -> {
                gap("missing_host_unresolved_evidence", "unresolved_items", "宿主未给最终未决/已证空凭据")
                null
            }
            else -> {
                val combined = projection.unresolvedItems + hostUnresolved.items
                val attestation = if (combined.isEmpty()) hostUnresolved.emptyAttestation else null
                if (combined.isEmpty() && attestation.isNullOrBlank()) {
                    gap("unproven_empty_host_unresolved", "unresolved_items", "合并后的未决列表为空但宿主未给已核凭据")
                }
                S5VerifiedList(combined, attestation)
            }
        }

        val evidence = S5ScoreEvidence(
            measures = mergedMeasures,
            events = mergedEvents,
            ties = ties,
            slurs = slurs,
            glissandos = glissandos,
            eventProperties = mergedProperties,
            unresolvedItems = unresolved,
            expressionTexts = projection.expressionTexts.takeIf { it.isNotEmpty() },
        )
        return S5UpstreamMergedEvidence(evidence, gaps)
    }
}

/**
 * v67 upstream candidate entry. Only a merged evidence object with no residual gaps is passed on as
 * a potential success; any such gap is also added to the refusal. The existing Phase-A/B/C gates and
 * the unchanged shared validator remain the final authority, so this does not replace or weaken S5.
 */
object S5UpstreamCandidateEntry {
    fun assemble(
        context: S5ScoreAssemblyContext?,
        projection: S5UpstreamProjectionResult?,
        supplements: S5UpstreamSupplements?,
    ): S5UpstreamAssemblyResult {
        val merged = S5UpstreamSupplementMerger.merge(projection, supplements)
        val evidence = merged.evidence
        if (evidence == null) {
            val rejections = merged.gaps.map {
                ScoreAssemblyRejection("upstream_merge_blocked", it.path, "${it.code}: ${it.detail}")
            }
            return S5UpstreamAssemblyResult(
                mergedEvidence = null,
                candidate = S5ScoreCandidateResult(
                    false, null, rejections, emptyList(),
                    projection?.unresolvedItems ?: emptyList(),
                ),
                gaps = merged.gaps,
            )
        }
        val raw = S5CandidateScoreAssembler.assemble(context, evidence)
        if (merged.gaps.isEmpty()) return S5UpstreamAssemblyResult(evidence, raw, emptyList())
        val gapRejections = merged.gaps.map {
            ScoreAssemblyRejection("upstream_supplement_gap", it.path, "${it.code}: ${it.detail}")
        }
        return S5UpstreamAssemblyResult(
            evidence,
            raw.copy(
                admitted = false,
                score = null,
                rejections = raw.rejections + gapRejections,
            ),
            merged.gaps,
        )
    }

    fun assemble(
        context: S5ScoreAssemblyContext?,
        verifiedPages: List<com.guitarscore.core.recognition.page.PageBundleVerificationResult.Verified>?,
        supplements: S5UpstreamSupplements?,
    ): S5UpstreamAssemblyResult = assemble(context, S5UpstreamProjection.project(verifiedPages), supplements)
}
