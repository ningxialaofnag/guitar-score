package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.BarreTechnique
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.Glissando
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Measure
import com.guitarscore.contract.PercussiveTechnique
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RasgueadoTechnique
import com.guitarscore.contract.ReviewStatus
import com.guitarscore.contract.Score
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.TremoloTechnique
import com.guitarscore.contract.VibratoTechnique
import com.guitarscore.contract.Voice
import com.guitarscore.core.semantic.ScoreSemantics

/**
 * Complete explicit evidence bundle for a Phase-C candidate. Every list is nullable so absence stays
 * distinct from an explicitly verified list. Phase-B lists keep their v63/v64 contracts; Phase-C
 * adds per-event residual property facts and the unresolved queue that must be proven empty.
 */
data class S5ScoreEvidence(
    val measures: List<S5MeasureEvidence>? = null,
    val events: List<S5EventEvidence>? = null,
    val ties: List<S5TieEvidence>? = null,
    val slurs: List<S5SlurEvidence>? = null,
    val eventProperties: List<S5EventPropertyEvidence>? = null,
    val unresolvedItems: S5VerifiedList<S5UnresolvedEvidence>? = null,
    val glissandos: List<S5GlissandoEvidence>? = null,
    /** RFC-2026-017 printed instruction texts mapped from LineResult.texts. */
    val expressionTexts: List<S5ExpressionTextEvidence>? = null,
)

/**
 * Result of candidate assembly. [score] is non-null only after Phase-A/B gates, Phase-C field gates
 * and the unchanged [ScoreSemantics.validate] returned no ERROR. This is an internal candidate, not
 * product acceptance: frozen-schema validation is a separate external gate (see D-092 for the
 * pre-existing missing `$defs/pitch_step` that currently blocks that gate for harmony-bearing output).
 * `validationIssues` and `unresolvedItems` retain structured facts even on refusal.
 */
data class S5ScoreCandidateResult(
    val admitted: Boolean,
    val score: Score?,
    val rejections: List<ScoreAssemblyRejection>,
    val validationIssues: List<Issue>,
    val unresolvedItems: List<S5UnresolvedEvidence>,
)

/**
 * v65 Phase-C pure-KMP candidate assembler (S5-internal; does not replace the existing
 * ScoreAssembler, FailClosedScoreAssembler, CLI or product path).
 *
 * It never guesses absent facts: Phase A/B are reused unchanged, every residual Event field must
 * have explicit evidence, unresolved items are preserved and block, ties/slurs/chord/beam ids are
 * carried from the verified resolvers, and an existing-validator ERROR withholds the candidate.
 * Schema conformance is checked by a separate acceptance probe against the frozen JSON Schema
 * (not modified and not reimplemented here); internal field checks mirror its field/enum/range rules.
 * D-092 is a frozen-schema defect, not a producer rule to work around: harmony-bearing candidates
 * cannot complete that external gate until the contract defect is addressed.
 */
object S5CandidateScoreAssembler {
    private val SCHEMA_GRACE_TYPES = setOf(
        "1024th", "512th", "256th", "128th", "64th", "32nd", "16th", "eighth",
        "quarter", "half", "whole", "breve", "long", "maxima",
    )
    private val RIGHT_FINGERS = setOf("p", "i", "m", "a")

    private data class ResolvedEventProperties(
        val chordId: String?,
        val beamGroupId: String?,
        val dots: Int,
        val graceType: String?,
        val graceSlash: Boolean?,
        val graceStealTime: Double?,
        val articulations: List<String>,
        val ornaments: List<String>,
        val techniques: Techniques?,
        val dynamics: String?,
        val velocity: Int?,
        val stemDirection: StemDirection?,
        val stringId: Int?,
        val fret: Int?,
        val leftFinger: Int?,
        val rightFinger: String?,
        val fingeringConfidence: Double?,
        val fingeringSource: FingeringSource?,
        val reviewStatus: ReviewStatus?,
        val fingeringAssigned: Boolean,
    )

    fun assemble(
        context: S5ScoreAssemblyContext?,
        evidence: S5ScoreEvidence?,
    ): S5ScoreCandidateResult {
        val unresolvedView = evidence?.unresolvedItems?.items?.toList() ?: emptyList()
        fun refused(
            rejections: List<ScoreAssemblyRejection>,
            issues: List<Issue> = emptyList(),
        ): S5ScoreCandidateResult = S5ScoreCandidateResult(false, null, rejections, issues, unresolvedView)

        if (evidence == null) {
            return refused(
                listOf(ScoreAssemblyRejection("missing_score_evidence", "evidence", "缺少完整 S5 证据对象")),
            )
        }

        // First gate: Phase A admission + Phase B measure order/schedule (reused unchanged).
        val scope = S5ScopeSemantics.validate(context, evidence.measures)
        if (!scope.admitted) return refused(scope.rejections)

        // Second gate: event resolution + ties/slurs + Phase-A slur cross-check (unchanged v64).
        val relations = S5RelationSemantics.resolve(
            context, evidence.measures, evidence.events, evidence.ties, evidence.slurs,
        )
        if (!relations.admitted) return refused(relations.rejections)

        val ctx = context!!
        val schedule = S5PageSemantics.scheduleMeasures(ctx, evidence.measures)
        if (!schedule.admitted) return refused(schedule.rejections)
        val eventResolution = S5PageSemantics.resolveEvents(ctx, evidence.measures, evidence.events)
        if (!eventResolution.admitted) return refused(eventResolution.rejections)

        val rejections = mutableListOf<ScoreAssemblyRejection>()
        fun reject(code: String, field: String, detail: String) {
            rejections += ScoreAssemblyRejection(code, field, detail)
        }

        // Unresolved facts are never dropped: retain the original item objects/order and block each.
        val unresolved = evidence.unresolvedItems
        if (unresolved == null) {
            reject("missing_unresolved_evidence", "unresolved_items", "未决/pending/violation 证据缺失；确实没有时必须显式给空表并附凭据")
        } else {
            if (unresolved.items.isEmpty() && unresolved.emptyAttestation.isNullOrBlank()) {
                reject("empty_collection_unproven", "unresolved_items", "未决列表为空时必须附已核验凭据")
            }
            unresolved.items.forEachIndexed { i, item ->
                if (item.evidenceId.isBlank() || item.summary.isBlank()) {
                    reject("invalid_unresolved_item", "unresolved_items[$i]", "未决项必须保留非空编号与原因/消息")
                }
                reject(
                    "unresolved_items_present", "unresolved_items[$i]",
                    "存在未决事项 ${item.evidenceId}：${item.summary}；保留原对象并阻止正式 Score",
                )
            }
        }

        val eventById = eventResolution.events.associateBy { it.noteId }
        val propertiesByNote = LinkedHashMap<String, S5EventPropertyEvidence>()
        val rawProperties = evidence.eventProperties
        if (rawProperties == null) {
            reject("missing_event_property_evidence", "event_properties", "每个事件余下字段的证据缺失；空表也必须显式提供")
        } else {
            rawProperties.forEachIndexed { i, property ->
                val field = "event_properties[$i]"
                val ref = property.ref
                if (ref == null) {
                    reject("invalid_event_property_reference", "$field.ref", "事件属性证据必须引用具体局部事件")
                    return@forEachIndexed
                }
                if (ref.pageIndex < 0 || ref.systemIndex < 0 || ref.localEventId.isNullOrBlank()) {
                    reject("invalid_event_property_reference", "$field.ref", "页/系统下标必须非负且局部事件标识非空")
                    return@forEachIndexed
                }
                val noteId = S5StableIds.noteId(ref.pageIndex, ref.systemIndex, ref.localEventId)
                if (noteId !in eventById) {
                    reject("event_property_not_found", "$field.ref", "事件属性证据引用了不存在的事件 $noteId")
                } else if (propertiesByNote.put(noteId, property) != null) {
                    reject("duplicate_event_property_evidence", "$field.ref", "事件 $noteId 的属性证据重复；不静默覆盖")
                }
            }
        }

        val validatedProperties = LinkedHashMap<String, ResolvedEventProperties>()
        for (event in eventResolution.events) {
            val property = propertiesByNote[event.noteId]
            val field = "event_properties[${event.noteId}]"
            if (property == null) {
                if (rawProperties != null) {
                    reject("missing_event_property_evidence", field, "事件 ${event.noteId} 没有显式余下字段证据")
                }
                continue
            }
            val before = rejections.size

            fun invalidProperty(name: String, detail: String) {
                reject("invalid_event_property", "$field.$name", detail)
            }

            var resolvedChord: String? = null
            when (val fact = property.chordGroup) {
                null -> reject("missing_event_property", "$field.chord_group", "chord group 证据缺失")
                S5PrintedFact.Missing -> reject("unproven_event_property", "$field.chord_group", "chord group 证据未核验")
                S5PrintedFact.VerifiedNone -> if (event.chordId != null) {
                    reject("event_property_mismatch", "$field.chord_group", "已证单音但 Phase B 解析出 chord_id=${event.chordId}")
                }
                is S5PrintedFact.Present -> {
                    if (fact.value.isBlank()) invalidProperty("chord_group", "和弦局部标识不得为空")
                    else {
                        val global = S5StableIds.chordId(event.pageIndex, event.systemIndex, fact.value)
                        if (global != event.chordId) {
                            reject("event_property_mismatch", "$field.chord_group", "chord group '$global' 与 Phase B chord_id=${event.chordId} 不一致")
                        } else resolvedChord = global
                    }
                }
            }

            var resolvedBeam: String? = null
            when (val fact = property.beamGroup) {
                null -> reject("missing_event_property", "$field.beam_group", "beam group 证据缺失")
                S5PrintedFact.Missing -> reject("unproven_event_property", "$field.beam_group", "beam group 证据未核验")
                S5PrintedFact.VerifiedNone -> if (event.beamGroupId != null) {
                    reject("event_property_mismatch", "$field.beam_group", "已证无符尾组但 Phase B 解析出 beam_group_id=${event.beamGroupId}")
                }
                is S5PrintedFact.Present -> {
                    if (fact.value.isBlank()) invalidProperty("beam_group", "符尾组局部标识不得为空")
                    else {
                        val global = S5StableIds.beamGroupId(event.pageIndex, event.systemIndex, fact.value)
                        if (global != event.beamGroupId) {
                            reject("event_property_mismatch", "$field.beam_group", "beam group '$global' 与 Phase B beam_group_id=${event.beamGroupId} 不一致")
                        } else resolvedBeam = global
                    }
                }
            }

            val dots: Int = when (val fact = property.dots) {
                null -> { reject("missing_event_property", "$field.dots", "附点证据缺失"); 0 }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.dots", "附点证据未核验"); 0 }
                S5PrintedFact.VerifiedNone -> 0
                is S5PrintedFact.Present -> if (fact.value < 0) {
                    invalidProperty("dots", "附点个数不得为负"); 0
                } else fact.value
            }

            val graceType: String? = when (val fact = property.graceType) {
                null -> { reject("missing_event_property", "$field.grace_type", "grace_type 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.grace_type", "grace_type 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> when {
                    !event.isGrace -> { invalidProperty("grace_type", "非装饰音的 grace_type 必须为不适用(null)"); null }
                    fact.value !in SCHEMA_GRACE_TYPES -> { invalidProperty("grace_type", "grace_type '${fact.value}' 不在冻结枚举中"); null }
                    else -> fact.value
                }
            }

            val graceSlash: Boolean? = when (val fact = property.graceSlash) {
                null -> { reject("missing_event_property", "$field.grace_slash", "grace_slash 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.grace_slash", "grace_slash 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> if (!event.isGrace) {
                    invalidProperty("grace_slash", "非装饰音的 grace_slash 必须为不适用(null)"); null
                } else fact.value
            }

            val graceSteal: Double? = when (val fact = property.graceStealTime) {
                null -> { reject("missing_event_property", "$field.grace_steal_time", "grace_steal_time 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.grace_steal_time", "grace_steal_time 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> when {
                    !event.isGrace -> { invalidProperty("grace_steal_time", "非装饰音的 grace_steal_time 必须为不适用(null)"); null }
                    !fact.value.isFinite() || fact.value < 0.0 || fact.value > 1.0 -> {
                        invalidProperty("grace_steal_time", "grace_steal_time 必须为有限 0..1 数值"); null
                    }
                    else -> fact.value
                }
            }

            fun verifiedStringList(list: S5VerifiedList<String>?, name: String): List<String> {
                if (list == null) {
                    reject("missing_event_property", "$field.$name", "$name 证据缺失")
                    return emptyList()
                }
                if (list.items.isEmpty() && list.emptyAttestation.isNullOrBlank()) {
                    reject("empty_collection_unproven", "$field.$name", "$name 为空时必须附已核验凭据")
                }
                if (list.items.any { it.isBlank() }) invalidProperty(name, "$name 的条目不得为空")
                return list.items.toList()
            }
            val articulations = verifiedStringList(property.articulations, "articulations")
            val ornaments = verifiedStringList(property.ornaments, "ornaments")

            val techniques: Techniques? = when (val fact = property.techniques) {
                null -> { reject("missing_event_property", "$field.techniques", "techniques 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.techniques", "techniques 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> {
                    if (techniqueProblem(fact.value) == null) fact.value else {
                        invalidProperty("techniques", techniqueProblem(fact.value)!!); null
                    }
                }
            }

            val dynamics: String? = when (val fact = property.dynamics) {
                null -> { reject("missing_event_property", "$field.dynamics", "dynamics 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.dynamics", "dynamics 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> if (fact.value.isBlank()) {
                    invalidProperty("dynamics", "已印力度文字不得为空；没有标注必须是 VerifiedNone"); null
                } else fact.value
            }

            val printedRightFinger: String? = when (val fact = property.printedRightFinger) {
                null -> null
                S5PrintedFact.Missing -> {
                    reject("unproven_event_property", "$field.printed_right_finger", "printed_right_finger 证据未核验")
                    null
                }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> when {
                    event.isRest -> {
                        invalidProperty("printed_right_finger", "休止符不能带印刷右手指法")
                        null
                    }
                    fact.value !in RIGHT_FINGERS -> {
                        invalidProperty("printed_right_finger", "印刷右手指法必须为 p/i/m/a")
                        null
                    }
                    else -> fact.value
                }
            }

            val velocity: Int? = when (val fact = property.velocity) {
                null -> { reject("missing_event_property", "$field.velocity", "velocity 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.velocity", "velocity 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> if (fact.value !in 0..127) {
                    invalidProperty("velocity", "MIDI velocity 必须在 0..127"); null
                } else fact.value
            }

            val stem: StemDirection? = when (val fact = property.stemDirection) {
                null -> { reject("missing_event_property", "$field.stem_direction", "stem_direction 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.stem_direction", "stem_direction 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> fact.value
            }

            var stringId: Int? = null
            var fret: Int? = null
            var leftFinger: Int? = null
            var rightFinger: String? = null
            var confidence: Double? = null
            var source: FingeringSource? = null
            var assigned = false
            when (val fingering = property.fingering) {
                null -> reject("missing_event_property", "$field.fingering", "指法状态证据缺失：必须显式给 NotAssigned 或 Assigned")
                S5FingeringEvidence.NotAssigned -> Unit
                is S5FingeringEvidence.Assigned -> {
                    assigned = true
                    stringId = fingering.stringId
                    fret = fingering.fret
                    leftFinger = fingering.leftFinger
                    rightFinger = fingering.rightFinger
                    confidence = fingering.confidence
                    source = fingering.source
                    if (stringId !in 1..6) invalidProperty("fingering", "已分配指法的 string_id 必须在 1..6")
                    if (fret !in 0..19) invalidProperty("fingering", "已分配指法的 fret 必须在 0..19")
                    if (leftFinger != null && leftFinger !in 1..4) invalidProperty("fingering", "left_finger 必须在 1..4 或 null")
                    if (rightFinger != null && rightFinger !in RIGHT_FINGERS) invalidProperty("fingering", "right_finger 必须为 p/i/m/a 或 null")
                    if (confidence != null && (!confidence.isFinite() || confidence < 0.0 || confidence > 1.0)) {
                        invalidProperty("fingering", "fingering_confidence 必须为有限 0..1 或 null")
                    }
                }
            }

            if (printedRightFinger != null) {
                when {
                    assigned && rightFinger == null -> {
                        invalidProperty("printed_right_finger", "已分配指法声明无右手时不能另有印刷右手指法")
                    }
                    assigned && rightFinger != printedRightFinger -> {
                        invalidProperty("printed_right_finger", "印刷右手指法与已分配指法冲突")
                    }
                    !assigned -> {
                        rightFinger = printedRightFinger
                        source = FingeringSource.ORIGINAL_PRINT
                    }
                }
            }

            val review: ReviewStatus? = when (val fact = property.reviewStatus) {
                null -> { reject("missing_event_property", "$field.review_status", "review_status 证据缺失"); null }
                S5PrintedFact.Missing -> { reject("unproven_event_property", "$field.review_status", "review_status 证据未核验"); null }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> when (fact.value) {
                    ReviewStatus.PENDING -> {
                        reject("unresolved_items_present", "$field.review_status", "事件 ${event.noteId} 的 review_status=pending，不能伪装成已确认")
                        null
                    }
                    ReviewStatus.REJECTED -> {
                        reject("review_rejected", "$field.review_status", "事件 ${event.noteId} 的 review_status=rejected，不作为正式 Score")
                        null
                    }
                    ReviewStatus.CONFIRMED -> ReviewStatus.CONFIRMED
                }
            }

            if (rejections.size == before) {
                validatedProperties[event.noteId] = ResolvedEventProperties(
                    chordId = resolvedChord, beamGroupId = resolvedBeam, dots = dots,
                    graceType = graceType, graceSlash = graceSlash, graceStealTime = graceSteal,
                    articulations = articulations, ornaments = ornaments, techniques = techniques,
                    dynamics = dynamics, velocity = velocity, stemDirection = stem,
                    stringId = stringId, fret = fret, leftFinger = leftFinger, rightFinger = rightFinger,
                    fingeringConfidence = confidence, fingeringSource = source, reviewStatus = review,
                    fingeringAssigned = assigned,
                )
            }
        }

        // F-03 fingering consequences are checked before yielding any Score. The unchanged
        // ScoreValidator is still run as the second gate below.
        if (rejections.isEmpty()) {
            for (event in eventResolution.events) {
                val props = validatedProperties[event.noteId] ?: continue
                if (relationTieStop(relations, event.noteId) && props.rightFinger != null) {
                    reject("fingering_conflicts_with_tie", "event_properties[${event.noteId}].fingering", "延音终点 ${event.noteId} 的 right_finger 必须为 null")
                }
                if (props.rightFinger != null) {
                    for (slur in relations.slurs) {
                        if (slur.to_note_id == event.noteId && (slur.kind == SlurKind.HAMMER_ON || slur.kind == SlurKind.PULL_OFF)) {
                            reject("fingering_conflicts_with_slur", "event_properties[${event.noteId}].fingering", "hammer/pull 目标 ${event.noteId} 的 right_finger 必须为 null")
                            break
                        }
                    }
                }
            }
            for (slur in relations.slurs) {
                if (slur.kind != SlurKind.HAMMER_ON && slur.kind != SlurKind.PULL_OFF && slur.kind != SlurKind.SLIDE) continue
                val fromProps = validatedProperties[slur.from_note_id] ?: continue
                val toProps = validatedProperties[slur.to_note_id] ?: continue
                if (fromProps.stringId != null && toProps.stringId != null && fromProps.stringId != toProps.stringId) {
                    reject("fingering_conflicts_with_slur", "slurs[${slur.slur_id}]", "连音线 ${slur.slur_id} 两端已分配弦号不同（${fromProps.stringId}/${toProps.stringId}）")
                }
            }
        }

        if (rejections.isNotEmpty()) return refused(rejections)

        val measureModels = schedule.measures.map { timing ->
            val voices = timing.voices.map { binding ->
                val voiceEvents = eventResolution.events
                    .filter {
                        it.measureIndex == timing.measureIndex && it.partId == binding.partId &&
                            it.staffIndex == binding.staffIndex && it.voiceIndex == binding.voiceIndex
                    }
                    .map { resolved ->
                        val props = validatedProperties[resolved.noteId]
                        if (props == null) {
                            // Defensive: every resolved event was validated above.
                            throw IllegalStateException("missing validated properties for ${resolved.noteId}")
                        }
                        Event(
                            note_id = resolved.noteId,
                            measure_index = resolved.measureIndex,
                            voice_index = resolved.voiceIndex,
                            staff_index = resolved.staffIndex,
                            onset_tick = resolved.onsetTick,
                            duration_tick = resolved.durationTick,
                            pitch_midi = resolved.soundingMidi,
                            pitch_name = resolved.pitchName,
                            step = resolved.step,
                            alter = resolved.alter,
                            octave = resolved.octave,
                            accidental_display = resolved.accidentalDisplay,
                            is_rest = resolved.isRest,
                            is_grace = resolved.isGrace,
                            grace_steal_time = props.graceStealTime,
                            chord_id = props.chordId,
                            tie = relations.tieStates[resolved.noteId],
                            slur_ids = relations.slurIdsByNoteId[resolved.noteId] ?: emptyList(),
                            articulations = props.articulations,
                            ornaments = props.ornaments,
                            techniques = props.techniques,
                            dynamics = props.dynamics,
                            velocity = props.velocity,
                            stem_direction = props.stemDirection,
                            beam_group_id = props.beamGroupId,
                            string_id = props.stringId,
                            fret = props.fret,
                            left_finger = props.leftFinger,
                            right_finger = props.rightFinger,
                            fingering_confidence = props.fingeringConfidence,
                            fingering_source = props.fingeringSource,
                            review_status = props.reviewStatus,
                            dots = props.dots,
                            grace_type = props.graceType,
                            grace_slash = props.graceSlash,
                        )
                    }
                Voice(
                    voice_index = binding.voiceIndex,
                    part_id = binding.partId,
                    staff_index = binding.staffIndex,
                    events = voiceEvents,
                )
            }
            Measure(
                measure_index = timing.measureIndex,
                number = timing.number,
                start_tick = timing.startTick,
                duration_ticks = timing.durationTicks,
                voices = voices,
            )
        }

        val admission = S5ContextAdmission.check(ctx)
        if (!admission.admitted) return refused(admission.rejections)

        val harmonies = ctx.harmonies!!.items.toList()
        val harmonyProblems = validateHarmonies(harmonies)
        if (harmonyProblems.isNotEmpty()) return refused(harmonyProblems)

        // RFC-2026-015 printed glissando/slide spans: endpoints must be existing notes in
        // strict left-to-right (event) order. Their absence is the empty old payload.
        val orderByNote = eventResolution.events.withIndex().associate { it.value.noteId to it.index }
        val glissandos = ArrayList<Glissando>()
        val glissandoEvidence = evidence.glissandos.orEmpty()
        glissandoEvidence.forEachIndexed { index, item ->
            val from = item.from
            val to = item.to
            val fromId = from?.let { S5StableIds.noteId(it.pageIndex, it.systemIndex, it.localEventId ?: "") }
            val toId = to?.let { S5StableIds.noteId(it.pageIndex, it.systemIndex, it.localEventId ?: "") }
            when {
                fromId == null || toId == null || fromId !in eventById || toId !in eventById -> {
                    reject("glissando_endpoint_not_found", "glissandos[$index]", "印刷滑音线端点不存在")
                }
                fromId == toId -> {
                    reject("glissando_self_reference", "glissandos[$index]", "印刷滑音线两端不能是同一事件")
                }
                (orderByNote[fromId] ?: 0) >= (orderByNote[toId] ?: 0) -> {
                    reject("glissando_order_invalid", "glissandos[$index]", "印刷滑音线两端顺序非法")
                }
                else -> {
                    glissandos += Glissando(
                        glissando_id = item.glissandoId?.takeIf { it.isNotBlank() } ?: "g${index + 1}",
                        from_note_id = fromId,
                        to_note_id = toId,
                        direction = item.direction,
                    )
                }
            }
        }
        val expressionTexts = evidence.expressionTexts.orEmpty().mapIndexedNotNull { i, item ->
            val timing = schedule.measures.firstOrNull {
                it.pageIndex == item.pageIndex &&
                    it.systemIndex == item.systemIndex &&
                    it.measureInSystem == item.measureInSystem
            }
            if (timing == null) {
                reject("expression_text_measure_not_found", "expression_texts[$i]", "表情文字引用了不存在的小节")
                null
            } else if (item.text.isBlank() || item.tickInMeasure < 0 || item.tickInMeasure > timing.durationTicks) {
                reject("invalid_expression_text", "expression_texts[$i]", "表情文字为空或 tick 超出小节")
                null
            } else {
                com.guitarscore.contract.ExpressionText(
                    measure_index = timing.measureIndex,
                    tick_in_measure = item.tickInMeasure.toLong(),
                    text = item.text,
                )
            }
        }
        if (rejections.isNotEmpty()) return refused(rejections)

        val sourcePlayback = ctx.playbackMap!!.structure
        val score = Score(
            version = admission.derivedVersion!!,
            score_id = ctx.scoreId!!,
            score_revision = ctx.scoreRevision!!,
            meta = ctx.meta!!,
            source = ctx.source!!,
            tuning = admission.resolvedTuning!!,
            capo = ctx.capo!!,
            ticks_per_quarter = ctx.ticksPerQuarter!!,
            parts = ctx.parts!!.toList(),
            measures = measureModels,
            playback_map = PlaybackStructure(
                repeats = sourcePlayback.repeats.toList(),
                voltas = sourcePlayback.voltas.toList(),
                jumps = sourcePlayback.jumps.toList(),
            ),
            slurs = relations.slurs.toList(),
            glissandos = glissandos,
            tempo_map = ctx.tempoMap!!.items.toList(),
            key_signatures = ctx.keySignatures!!.items.toList(),
            time_signatures = ctx.timeSignatures!!.items.toList(),
            rehearsal_marks = ctx.rehearsalMarks!!.items.toList(),
            expression_texts = expressionTexts,
            revision_history = ctx.revisionHistory!!.items.toList(),
            unparsed_nodes = ctx.unparsedNodes!!.items.toList(),
            harmonies = harmonies,
        )

        // Third gate: the existing validator is used unchanged. Only ERROR blocks acceptance;
        // legitimate WARN/INFO issues are returned to the caller, not discarded.
        val issues = ScoreSemantics.validate(score)
        val errors = issues.filter { it.severity == IssueSeverity.ERROR }
        if (errors.isNotEmpty()) {
            return refused(
                errors.map { ScoreAssemblyRejection("score_validator_rejected", "score", "${it.code}: ${it.message}") },
                issues,
            )
        }
        return S5ScoreCandidateResult(true, score, emptyList(), issues, emptyList())
    }

    private fun relationTieStop(relations: S5RelationResolutionResult, noteId: String): Boolean =
        relations.tieStates[noteId]?.is_tie_stop == true

    private fun techniqueProblem(t: Techniques): String? {
        t.harmonic?.let { h: HarmonicTechnique ->
            if (h.node != null && h.node !in 1..24) return "harmonic.node 必须在 1..24 或 null"
            if (h.left_fret != null && h.left_fret !in 0..19) return "harmonic.left_fret 必须在 0..19 或 null"
            if (h.right_node != null && h.right_node !in 1..24) return "harmonic.right_node 必须在 1..24 或 null"
        }
        t.tremolo?.let { tr: TremoloTechnique ->
            if (tr.pattern.isBlank()) return "tremolo.pattern 不得为空"
            if (tr.count < 1) return "tremolo.count 必须 >=1"
        }
        t.vibrato?.let { v: VibratoTechnique ->
            if (!v.depth.isFinite() || v.depth < 0.0) return "vibrato.depth 必须为有限非负数"
            if (!v.rate.isFinite() || v.rate < 0.0) return "vibrato.rate 必须为有限非负数"
        }
        t.barre?.let { b: BarreTechnique ->
            if (b.finger !in 1..4) return "barre.finger 必须在 1..4"
            if (b.fret !in 0..19) return "barre.fret 必须在 0..19"
            if (b.from_string !in 1..6 || b.to_string !in 1..6) return "barre.from_string/to_string 必须在 1..6"
        }
        t.rasgueado?.let { r: RasgueadoTechnique -> if (r.pattern.isBlank()) return "rasgueado.pattern 不得为空" }
        t.percussive?.let { p: PercussiveTechnique -> if (p.type.isBlank()) return "percussive.type 不得为空" }
        return null
    }

    /** Frozen-schema ranges for the optional chord-frame extension; Phase B already checked its scope. */
    private fun validateHarmonies(items: List<HarmonyMark>): List<ScoreAssemblyRejection> {
        val out = mutableListOf<ScoreAssemblyRejection>()
        fun bad(field: String, detail: String) {
            out += ScoreAssemblyRejection("invalid_harmony_frame", field, detail)
        }
        items.forEachIndexed { i, h ->
            val frame = h.frame ?: return@forEachIndexed
            val field = "harmonies[$i].frame"
            if (frame.first_fret !in 1..24 || frame.fret_count !in 1..24) {
                bad("$field.first_fret", "first_fret/fret_count 必须在 1..24")
            }
            if (frame.strings.isEmpty() || frame.strings.size > 6) bad("$field.strings", "strings 必须为 1..6 项")
            val seen = HashSet<Int>()
            frame.strings.forEachIndexed { si, s ->
                if (s.string !in 1..6) bad("$field.strings[$si].string", "弦号必须在 1..6")
                else if (!seen.add(s.string)) bad("$field.strings[$si].string", "同一根弦不能重复出现")
                if (s.fret !in 0..24) bad("$field.strings[$si].fret", "品位必须在 0..24")
                if (s.finger != null && s.finger !in 1..5) bad("$field.strings[$si].finger", "手指必须在 1..5 或 null")
            }
            frame.barres.forEachIndexed { bi, b ->
                if (b.fret !in 1..24) bad("$field.barres[$bi].fret", "横按品位必须在 1..24")
                if (b.from_string !in 1..6 || b.to_string !in 1..6) bad("$field.barres[$bi]", "横按弦号必须在 1..6")
            }
        }
        return out
    }
}
