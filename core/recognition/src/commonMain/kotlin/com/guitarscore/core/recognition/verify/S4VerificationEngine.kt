package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionText
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.Slur
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.evidence.S4ReviewCacheKeys
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.validate.RecognitionRuleValidator
import com.guitarscore.core.recognition.validate.RuleCarry
import kotlinx.coroutines.CancellationException

/**
 * Q-06 未裁定期间的保守入口守卫。
 *
 * v81 §6 要求：在 R-04 印刷观察一致性子例具备结构化身份和用户裁定前，所有含 R-04
 * 的红点组都不得进入真实校核或被自动结案。当前 [RedPointTrigger] 只有规则号，不能
 * 可靠地把该子例从同号旧规则中拆出，因此这里按整个 R-04 规则号保守阻断。
 *
 * 它不是 Q-06 的裁定，也不提供真实 S4 reviewer 或解锁任何真实模型调用。
 */
object S4AutomaticReviewGuard {
    const val R04_PENDING_REASON: String =
        "Q-06 待决：R-04 印刷观察一致性不自动校核或结案，保留人工复核"

    fun blocksAutomaticReview(violations: List<Violation>): Boolean =
        violations.any { it.code == "R-04" }
}

/**
 * V21-402 程序闭环：标红 → 局部裁图 → 校核提案 → 白名单校验/试行 → S3 重验 →
 * 预算内重试/最高档终审 → pendingList，并把每次调用、每次修改与每次拒绝留账。
 *
 * 安全收敛规则：一次 CORRECTED 若引入新的 S3 error，或原红点仍未解决，则**回滚工作稿**，
 * 但保留一条 revalidationPassed=false 的 CorrectionRecord 与 attempt 记录；不会让坏修改
 * 累积。旧 uncertainties 永远留在返回的 LineResult 中，只能由带证据的决定被标记解决。
 */
class S4VerificationEngine(
    private val reviewer: S4RedPointReviewer,
    private val config: S4Config,
    private val clock: () -> String,
    private val validator: RecognitionRuleValidator = RecognitionRuleValidator(),
    /**
     * 默认按当前 v81 一次性 S4 请求口径，把本次实际 prompt/params 摘要绑定到
     * reviewer 请求、证据账目和缓存键；离线替身可显式注入别的 binder。
     */
    private val modelBinder: S4ReviewModelBinder = S4OneShotReviewModelBinder(),
) {
    private val redPointConfig = RedPointConfig(
        lowConfidenceBelow = config.lowConfidenceBelow,
        mergeIouRatio = config.mergeIouRatio,
    )
    private val collector = RedPointCollector(redPointConfig)
    private val cropPlanner = EvidenceCropPlanner(
        EvidenceCropConfig(
            neighborMeasures = config.neighborMeasures,
            horizontalPaddingLineSpacings = config.horizontalPaddingLineSpacings,
            verticalPaddingLineSpacings = config.verticalPaddingLineSpacings,
        ),
    )

    suspend fun verify(
        page: GrayPage,
        manifest: PageManifest,
        line: LineResult,
        context: ValidationContext,
        carry: RuleCarry = RuleCarry(),
        isFinalLine: Boolean = true,
        reviewerModel: ModelProfile,
        finalModel: ModelProfile,
        missingRecall: List<ExternalRedPointSignal> = emptyList(),
        blindDifferences: List<ExternalRedPointSignal> = emptyList(),
        finalReviews: List<ExternalRedPointSignal> = emptyList(),
    ): S4VerificationOutcome {
        require(context.pageIndex == manifest.pageIndex) { "ValidationContext 页序号与 manifest 不一致" }
        require(line.systemId in manifest.systems.map { it.systemId }) { "line.systemId 不在 manifest 中" }
        require(reviewerModel.modelId.isNotBlank()) { "校核模型不能为空" }
        require(finalModel.modelId.isNotBlank()) { "终审模型不能为空" }
        require(finalModel.reasoningEffort == config.highestReasoningEffort) {
            "终审必须用真实最高推理档 ${config.highestReasoningEffort}，传入的是 ${finalModel.reasoningEffort}"
        }
        for (signal in missingRecall + blindDifferences + finalReviews) {
            require(signal.systemId == line.systemId) { "本引擎只处理单个系统，外部信号 systemId=${signal.systemId} 不属于 ${line.systemId}" }
        }

        var workingLine = line
        var workingCarry = carry
        val initialRules = validator.validateLine(workingLine, context, workingCarry, isFinalLine)
        var workingViolations = initialRules.violations
        workingCarry = initialRules.carry
        val initialRedPoints = collector.collect(
            RedPointInput(
                manifest = manifest,
                lines = listOf(workingLine),
                violations = workingViolations,
                missingRecall = missingRecall,
                blindDifferences = blindDifferences,
                finalReviews = finalReviews,
            ),
        )

        // Q-06 安全边界：初始 S3 中只要出现 R-04，整页不调用 reviewer/终审、
        // 不应用任何修正也不按粗粒度规则消音，原稿/违规原样保留，所有红点保持 pending。
        // 不能只拦某一个 reviewer 返回，因为引擎会在调用前按 code+measure 自动结案。
        if (S4AutomaticReviewGuard.blocksAutomaticReview(workingViolations)) {
            val guardedPending = initialRedPoints.map { redPoint ->
                PendingItem(
                    id = "pending-${redPoint.id}",
                    kind = when {
                        redPoint.triggers.any { it.source == RedPointSource.S3_VIOLATION } -> "violation"
                        redPoint.triggers.any { it.source == RedPointSource.UNKNOWN_SYMBOL } -> "unknown_symbol"
                        else -> "uncertain"
                    },
                    measure = redPoint.measure,
                    bboxInPage = redPoint.bboxInPage,
                    reason = S4AutomaticReviewGuard.R04_PENDING_REASON,
                    detail = "${redPoint.summary}；同页含 R-04，本次未调用模型、未修改工作稿，原红点保持待人工。",
                )
            }.ifEmpty {
                workingViolations.filter { it.code == "R-04" }.map { v ->
                    PendingItem(
                        id = "pending-q06-${v.id}",
                        kind = "violation",
                        measure = v.measure,
                        bboxInPage = v.bboxInPage,
                        reason = S4AutomaticReviewGuard.R04_PENDING_REASON,
                        detail = "${v.code} ${v.message}；同页含 R-04，本次未调用模型、未修改工作稿，原违规保持待人工。",
                    )
                }
            }
            return S4VerificationOutcome(
                manifest = manifest,
                line = workingLine,
                carry = workingCarry,
                violations = workingViolations,
                pendingList = guardedPending,
                ledger = S4AuditLedger(
                    attempts = emptyList(),
                    corrections = emptyList(),
                    calls = emptyList(),
                    resolvedRedPointIds = emptyList(),
                    ruleFalsePositiveViolationIds = emptyList(),
                ),
                initialRedPoints = initialRedPoints,
                budgetExhausted = false,
            )
        }

        val calls = mutableListOf<EvidenceCall>()
        val corrections = mutableListOf<CorrectionRecord>()
        val attempts = mutableListOf<S4AttemptRecord>()
        val pending = mutableListOf<PendingItem>()
        val resolvedIds = mutableListOf<String>()
        val falsePositiveIds = mutableListOf<String>()
        val falsePositiveFingerprints = mutableListOf<ViolationFingerprint>()

        for (redPoint in initialRedPoints) {
            // 前面的修正可能顺带解决了后面的纯机械红点；不能再为已消失的红点浪费调用或挂 pending。
            if (resolvedByCurrentState(redPoint, workingLine, workingViolations)) {
                resolvedIds += redPoint.id
                continue
            }
            var resolved = false
            var round = 0
            val crop = cropPlanner.crop(page, manifest, workingLine, redPoint)

            fun consume(outcome: AttemptOutcome) {
                calls += outcome.call
                attempts += outcome.attempt
                outcome.correction?.let { corrections += it }
                outcome.suppressedViolationIds.forEach { id ->
                    if (id !in falsePositiveIds) falsePositiveIds += id
                }
                outcome.suppressedFingerprints.forEach { fp ->
                    if (fp !in falsePositiveFingerprints) falsePositiveFingerprints += fp
                }
                if (outcome.newLine != null && outcome.newViolations != null && outcome.newCarry != null) {
                    workingLine = outcome.newLine
                    workingViolations = outcome.newViolations
                    workingCarry = outcome.newCarry
                }
                if (outcome.resolved) {
                    resolved = true
                    resolvedIds += redPoint.id
                }
            }

            for (i in 1..config.maxReviewRoundsBeforeFinal) {
                if (resolved || calls.size >= config.maxCalls) break
                round++
                consume(
                    attempt(
                        page = page,
                        manifest = manifest,
                        redPoint = redPoint,
                        crop = crop,
                        currentLine = workingLine,
                        currentViolations = workingViolations,
                        currentCarry = workingCarry,
                        context = context,
                        isFinalLine = isFinalLine,
                        stage = S4ReviewStage.REVIEWER,
                        model = reviewerModel,
                        round = round,
                        callIndex = calls.size,
                        correctionNumber = corrections.size + 1,
                    ),
                )
            }
            for (i in 1..config.maxFinalRounds) {
                if (resolved || calls.size >= config.maxCalls) break
                round++
                consume(
                    attempt(
                        page = page,
                        manifest = manifest,
                        redPoint = redPoint,
                        crop = crop,
                        currentLine = workingLine,
                        currentViolations = workingViolations,
                        currentCarry = workingCarry,
                        context = context,
                        isFinalLine = isFinalLine,
                        stage = S4ReviewStage.FINAL_REVIEW,
                        model = finalModel,
                        round = round,
                        callIndex = calls.size,
                        correctionNumber = corrections.size + 1,
                    ),
                )
            }
            if (!resolved) {
                pending += pendingItem(redPoint, attempts.filter { it.redPointId == redPoint.id }, config.maxCalls - calls.size)
            }
        }

        val activeViolations = workingViolations.filter { v ->
            val fp = fingerprint(v)
            fp !in falsePositiveFingerprints
        }
        return S4VerificationOutcome(
            manifest = manifest,
            line = workingLine,
            carry = workingCarry,
            violations = activeViolations,
            pendingList = pending,
            ledger = S4AuditLedger(
                attempts = attempts,
                corrections = corrections,
                calls = calls,
                resolvedRedPointIds = resolvedIds,
                ruleFalsePositiveViolationIds = falsePositiveIds,
            ),
            initialRedPoints = initialRedPoints,
            budgetExhausted = pending.isNotEmpty() && calls.size >= config.maxCalls,
        )
    }

    private suspend fun attempt(
        page: GrayPage,
        manifest: PageManifest,
        redPoint: RedPoint,
        crop: EvidenceCrop,
        currentLine: LineResult,
        currentViolations: List<Violation>,
        currentCarry: RuleCarry,
        context: ValidationContext,
        isFinalLine: Boolean,
        stage: S4ReviewStage,
        model: ModelProfile,
        round: Int,
        callIndex: Int,
        correctionNumber: Int,
    ): AttemptOutcome {
        val unboundRequest = S4ReviewRequest(
            redPoint = redPoint,
            line = currentLine,
            crop = crop,
            round = round,
            stage = stage,
            preprocessVersion = manifest.preprocessVersion,
            model = model,
            remainingBudgetCalls = config.maxCalls - callIndex,
        )
        val request = unboundRequest.copy(model = modelBinder.bind(unboundRequest))
        val result: S4ReviewResult = try {
            reviewer.review(request)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val call = buildCall(
                callIndex, request,
                S4ReviewUsage(
                    startedAt = clock(), latencyMs = 0, tokenIn = 0, tokenOut = 0, costUsd = null,
                    rawResponseSha256 = S4ReviewUsage.ZERO_SHA, stopReason = null,
                    error = "reviewer_error:${t::class.simpleName ?: "Throwable"}",
                ),
            )
            return AttemptOutcome(
                call = call,
                attempt = S4AttemptRecord(
                    redPointId = redPoint.id, round = round, stage = stage, action = null, accepted = false,
                    outcome = "call_error", reason = null,
                    rejection = "reviewer_error:${t::class.simpleName ?: "Throwable"}",
                    correctionId = null, callIndex = callIndex,
                ),
            )
        }
        val call = buildCall(callIndex, request, result.usage)
        if (result.usage.error != null) {
            return rejected(call, redPoint, round, stage, result, callIndex, "call_error", "模型调用报错：${result.usage.error}")
        }
        if (result.reason.isBlank()) {
            return rejected(call, redPoint, round, stage, result, callIndex, "rejected_response", "reason 不能为空")
        }
        if (result.evidenceCropSha256 != crop.pngSha256) {
            return rejected(
                call, redPoint, round, stage, result, callIndex, "rejected_evidence",
                "提案证据哈希 ${result.evidenceCropSha256} 不是本次裁图 ${crop.pngSha256}",
            )
        }
        when (result.action) {
            VerificationAction.UNCERTAIN -> {
                if (result.patch != null) {
                    return rejected(call, redPoint, round, stage, result, callIndex, "rejected_patch", "UNCERTAIN 不得携带修改")
                }
                return AttemptOutcome(
                    call = call,
                    attempt = S4AttemptRecord(
                        redPointId = redPoint.id, round = round, stage = stage, action = result.action.name,
                        accepted = true, outcome = "unresolved", reason = result.reason, rejection = null,
                        correctionId = null, callIndex = callIndex,
                    ),
                )
            }
            VerificationAction.RULE_FALSE_POSITIVE -> {
                if (result.patch != null) {
                    return rejected(call, redPoint, round, stage, result, callIndex, "rejected_patch", "RULE_FALSE_POSITIVE 不得携带修改")
                }
                if (redPoint.triggers.isEmpty() || redPoint.triggers.any { it.source != RedPointSource.S3_VIOLATION }) {
                    return rejected(
                        call, redPoint, round, stage, result, callIndex, "rejected_patch",
                        "RULE_FALSE_POSITIVE 只可用于纯 S3 违规红点；uncertain/漏认等不能按规则误报消掉",
                    )
                }
                if (redPoint.triggers.any { it.referenceId.isNullOrBlank() }) {
                    return rejected(call, redPoint, round, stage, result, callIndex, "rejected_patch", "S3 误报红点缺少 Violation id")
                }
                // Violation id 是每次 S3 重验按序号重新生成的；前面修正过后可能已重编号。
                // 必须以原触发语义（规则/小节/级别/消息）找到当前违规，不能拿旧 id 误删新违规。
                val matched = currentViolations.filter { v ->
                    redPoint.triggers.any { triggerMatchesViolation(it, v) }
                }
                if (matched.isEmpty()) {
                    return rejected(
                        call, redPoint, round, stage, result, callIndex, "rejected_patch",
                        "当前重验结果中已找不到该 S3 红点的对应违规，不能按规则误报消掉其他违规",
                    )
                }
                val ids = matched.map { it.id }.distinct()
                val fingerprints = matched.map { fingerprint(it) }.distinct()
                return AttemptOutcome(
                    call = call,
                    attempt = S4AttemptRecord(
                        redPointId = redPoint.id, round = round, stage = stage, action = result.action.name,
                        accepted = true, outcome = "rule_false_positive", reason = result.reason, rejection = null,
                        correctionId = null, callIndex = callIndex,
                    ),
                    resolved = true,
                    suppressedViolationIds = ids,
                    suppressedFingerprints = fingerprints,
                )
            }
            VerificationAction.CORRECTED -> {
                val patch = result.patch
                    ?: return rejected(call, redPoint, round, stage, result, callIndex, "rejected_patch", "CORRECTED 必须携带一个白名单修改")
                val applied = when (val p = applyPatch(currentLine, redPoint, patch)) {
                    is PatchApplication.Rejected -> return rejected(
                        call, redPoint, round, stage, result, callIndex, "rejected_patch", p.reason,
                    )
                    is PatchApplication.Applied -> p
                }
                val revalidation = try {
                    validator.validateLine(applied.line, context, currentCarry, isFinalLine)
                } catch (t: Throwable) {
                    return rejected(
                        call, redPoint, round, stage, result, callIndex, "rejected_patch",
                        "修改后的稿无法通过 S3（${t::class.simpleName ?: "Throwable"}），已回滚",
                    )
                }
                val oldErrors = currentViolations.filter { it.severity == "error" }.map(::violationKey).toSet()
                val newError = revalidation.violations.firstOrNull {
                    it.severity == "error" && violationKey(it) !in oldErrors
                }
                val targetGone = triggersResolved(redPoint, applied.line, revalidation.violations)
                val passed = newError == null && targetGone
                val correctionId = "corr-${redPoint.id}-r$round-$correctionNumber"
                val correction = CorrectionRecord(
                    correctionId = correctionId,
                    round = round,
                    trigger = correctionTrigger(redPoint),
                    eventId = applied.eventId ?: redPoint.eventId,
                    measure = applied.measureNumber,
                    bboxInPage = redPoint.bboxInPage,
                    before = applied.before,
                    after = applied.after,
                    reason = result.reason,
                    evidenceCropSha256 = crop.pngSha256,
                    modelId = model.modelId,
                    reasoningEffort = model.reasoningEffort,
                    appliedAt = clock(),
                    revalidationPassed = passed,
                )
                val rejection = buildString {
                    if (newError != null) append("重验出现新 error：${newError.code} 小节=${newError.measure}")
                    if (!targetGone) {
                        if (isNotEmpty()) append("；")
                        append("原红点仍有触发未解决")
                    }
                    if (isEmpty()) append("重验未通过，已回滚")
                }
                return AttemptOutcome(
                    call = call,
                    attempt = S4AttemptRecord(
                        redPointId = redPoint.id, round = round, stage = stage, action = result.action.name,
                        accepted = passed, outcome = if (passed) "resolved" else "reverted_revalidation_failed",
                        reason = result.reason, rejection = if (passed) null else rejection,
                        correctionId = correctionId, callIndex = callIndex,
                    ),
                    correction = correction,
                    newLine = if (passed) applied.line else null,
                    newViolations = if (passed) revalidation.violations else null,
                    newCarry = if (passed) revalidation.carry else null,
                    resolved = passed,
                )
            }
        }
    }

    private fun rejected(
        call: EvidenceCall,
        redPoint: RedPoint,
        round: Int,
        stage: S4ReviewStage,
        result: S4ReviewResult,
        callIndex: Int,
        outcome: String,
        rejection: String,
    ) = AttemptOutcome(
        call = call,
        attempt = S4AttemptRecord(
            redPointId = redPoint.id, round = round, stage = stage, action = result.action.name,
            accepted = false, outcome = outcome, reason = result.reason, rejection = rejection,
            correctionId = null, callIndex = callIndex,
        ),
    )

    private fun buildCall(
        callIndex: Int,
        request: S4ReviewRequest,
        usage: S4ReviewUsage,
    ): EvidenceCall {
        val cacheKey = S4ReviewCacheKeys.keyFor(request)
        return EvidenceCall(
            attemptId = "s4-${request.line.systemId}-${request.stage.wire}-${request.redPoint.id}-c${callIndex + 1}",
            stage = request.stage.wire,
            systemId = request.line.systemId,
            cropSha256 = request.crop.pngSha256,
            modelId = request.model.modelId,
            modelVersion = request.model.modelVersion,
            promptVersion = request.model.promptVersion,
            promptHash = request.model.promptHash,
            reasoningEffort = request.model.reasoningEffort,
            paramsHash = request.model.paramsHash,
            cacheKey = cacheKey,
            cacheHit = usage.cacheHit,
            startedAt = usage.startedAt,
            latencyMs = usage.latencyMs,
            tokenIn = usage.tokenIn,
            tokenOut = usage.tokenOut,
            costUsd = usage.costUsd,
            rawResponseSha256 = usage.rawResponseSha256,
            stopReason = usage.stopReason,
            error = usage.error,
        )
    }

    private fun resolvedByCurrentState(redPoint: RedPoint, line: LineResult, violations: List<Violation>): Boolean {
        if (redPoint.triggers.isEmpty()) return false
        for (t in redPoint.triggers) {
            when (t.source) {
                RedPointSource.S3_VIOLATION -> {
                    val code = t.ruleCode ?: return false
                    if (violations.any { it.code == code && (t.measure == null || it.measure == t.measure) }) return false
                }
                RedPointSource.LOW_CONFIDENCE -> {
                    val id = t.eventId ?: return false
                    if (line.measures.any { m -> m.events.any { it.id == id && it.confidence < config.lowConfidenceBelow } }) return false
                }
                RedPointSource.UNKNOWN_SYMBOL -> {
                    val id = t.referenceId ?: return false
                    if (line.measures.any { m -> m.unknownSymbols.any { it.id == id } }) return false
                }
                RedPointSource.UNCERTAIN,
                RedPointSource.MISSING_RECALL,
                RedPointSource.BLIND_DIFFERENCE,
                RedPointSource.FINAL_REVIEW -> return false
            }
        }
        return true
    }

    private fun triggersResolved(redPoint: RedPoint, line: LineResult, violations: List<Violation>): Boolean {
        for (t in redPoint.triggers) {
            when (t.source) {
                RedPointSource.S3_VIOLATION -> {
                    val code = t.ruleCode ?: return false
                    if (violations.any { it.code == code && (t.measure == null || it.measure == t.measure) }) return false
                }
                RedPointSource.LOW_CONFIDENCE -> {
                    val id = t.eventId ?: return false
                    if (line.measures.any { m -> m.events.any { it.id == id && it.confidence < config.lowConfidenceBelow } }) return false
                }
                RedPointSource.UNKNOWN_SYMBOL -> {
                    val id = t.referenceId ?: return false
                    if (line.measures.any { m -> m.unknownSymbols.any { it.id == id } }) return false
                }
                // 这三类及漏认不来自 S3 自动重算：只有本次带图校核/终审的明确修改决定才能结案；
                // 原始 Uncertainty/外部信号仍保留在各自来源，审计账留下决定与图哈希，不静默清零。
                RedPointSource.UNCERTAIN,
                RedPointSource.MISSING_RECALL,
                RedPointSource.BLIND_DIFFERENCE,
                RedPointSource.FINAL_REVIEW -> Unit
            }
        }
        return true
    }

    private fun applyPatch(line: LineResult, redPoint: RedPoint, patch: S4Patch): PatchApplication {
        if (redPoint.measure != null && redPoint.measure != patch.measureNumber) {
            return PatchApplication.Rejected("修改小节 ${patch.measureNumber} 超出红点小节 ${redPoint.measure}")
        }
        val measureIndex = line.measures.indexOfFirst { it.number == patch.measureNumber }
        if (measureIndex < 0) return PatchApplication.Rejected("小节 ${patch.measureNumber} 不存在")
        val measure = line.measures[measureIndex]
        val onlyUnknownSymbol = redPoint.triggers.isNotEmpty() &&
            redPoint.triggers.all { it.source == RedPointSource.UNKNOWN_SYMBOL }
        if (redPoint.triggers.any { it.source == RedPointSource.MISSING_RECALL } && patch !is S4Patch.InsertEvent) {
            return PatchApplication.Rejected("漏认红点只能用带依据的 InsertEvent 补回，其他修改类型不能替它结案")
        }

        return when (patch) {
            is S4Patch.ReplaceEvent -> {
                if (redPoint.eventId != null && redPoint.eventId != patch.eventId) {
                    return PatchApplication.Rejected("修改事件 ${patch.eventId} 超出红点事件 ${redPoint.eventId}")
                }
                if (onlyUnknownSymbol) return PatchApplication.Rejected("未知符号红点不能用改音符来结案")
                val matches = measure.events.withIndex().filter { it.value.id == patch.eventId }
                if (matches.size != 1) return PatchApplication.Rejected("目标事件不存在或 id 不唯一")
                val index = matches.single().index
                val original = matches.single().value
                val replacement = patch.replacement
                if (replacement.id != original.id) return PatchApplication.Rejected("白名单禁止修改事件 id")
                if (replacement.bbox != original.bbox) return PatchApplication.Rejected("白名单禁止移动原图 bbox；几何锚点必须保持")
                if (original.confidence >= config.lowConfidenceBelow && replacement.confidence < config.lowConfidenceBelow) {
                    return PatchApplication.Rejected("修正不能把高置信事件降成新的低置信红点；看不清应用 UNCERTAIN")
                }
                val observationBlocker = line.observations.firstOrNull {
                    patch.eventId in it.eventIds && it.noteSubjectsOnly && replacement.kind != "note"
                }
                if (observationBlocker != null) {
                    return PatchApplication.Rejected(
                        "事件 ${patch.eventId} 被 ${observationBlocker.kind} 观察项 ${observationBlocker.id} 引用，不能改为 ${replacement.kind}",
                    )
                }
                val beforeAll = eventFields(original)
                val afterAll = eventFields(replacement)
                val changed = beforeAll.keys.filter { beforeAll[it] != afterAll[it] }
                if (changed.isEmpty()) return PatchApplication.Rejected("修改没有改变任何字段")
                val events = measure.events.toMutableList()
                events[index] = replacement
                val newMeasures = line.measures.toMutableList()
                newMeasures[measureIndex] = measure.copy(events = events)
                PatchApplication.Applied(
                    line = line.copy(measures = newMeasures),
                    measureNumber = measure.number,
                    eventId = replacement.id,
                    before = changed.associateWith { beforeAll[it] },
                    after = changed.associateWith { afterAll[it] },
                )
            }
            is S4Patch.InsertEvent -> {
                if (redPoint.eventId != null) return PatchApplication.Rejected("事件级红点不能用插入另一个事件结案")
                if (onlyUnknownSymbol) return PatchApplication.Rejected("未知符号红点不能用插入音符结案")
                if (patch.index !in 0..measure.events.size) return PatchApplication.Rejected("插入位置 ${patch.index} 超出范围")
                if (patch.event.id.isBlank()) return PatchApplication.Rejected("插入事件必须带非空 id")
                if (line.measures.any { m -> m.events.any { it.id == patch.event.id } }) {
                    return PatchApplication.Rejected("插入事件 id ${patch.event.id} 与全行已有事件重复")
                }
                if (patch.event.confidence < config.lowConfidenceBelow) {
                    return PatchApplication.Rejected("插入新事件不得直接生成新的低置信红点")
                }
                val events = measure.events.toMutableList()
                events.add(patch.index, patch.event)
                val newMeasures = line.measures.toMutableList()
                newMeasures[measureIndex] = measure.copy(events = events)
                PatchApplication.Applied(
                    line = line.copy(measures = newMeasures),
                    measureNumber = measure.number,
                    eventId = patch.event.id,
                    before = null,
                    after = eventFields(patch.event),
                )
            }
            is S4Patch.RemoveEvent -> {
                if (redPoint.eventId != null && redPoint.eventId != patch.eventId) {
                    return PatchApplication.Rejected("删除事件 ${patch.eventId} 超出红点事件 ${redPoint.eventId}")
                }
                if (onlyUnknownSymbol) return PatchApplication.Rejected("未知符号红点不能用删除音符结案")
                val matches = measure.events.withIndex().filter { it.value.id == patch.eventId }
                if (matches.size != 1) return PatchApplication.Rejected("待删除事件不存在或 id 不唯一")
                val observationRefs = line.observations.filter { patch.eventId in it.eventIds }
                if (observationRefs.isNotEmpty()) {
                    return PatchApplication.Rejected(
                        "事件 ${patch.eventId} 仍被观察项 ${observationRefs.joinToString { it.id }} 引用，不能删除；需显式 observation 补丁",
                    )
                }
                val removed = matches.single().value
                val events = measure.events.toMutableList()
                events.removeAt(matches.single().index)
                val newMeasures = line.measures.toMutableList()
                newMeasures[measureIndex] = measure.copy(events = events)
                PatchApplication.Applied(
                    line = line.copy(measures = newMeasures),
                    measureNumber = measure.number,
                    eventId = removed.id,
                    before = eventFields(removed),
                    after = null,
                )
            }
            is S4Patch.RemoveUnknownSymbol -> {
                val isUnknownTarget = redPoint.triggers.any {
                    it.source == RedPointSource.UNKNOWN_SYMBOL && it.referenceId == patch.symbolId
                }
                val isR12Target = redPoint.triggers.any {
                    it.source == RedPointSource.S3_VIOLATION && it.ruleCode == "R-12"
                }
                if (!isUnknownTarget && !isR12Target) {
                    return PatchApplication.Rejected("删除符号 ${patch.symbolId} 不是该红点的未知符号或 R-12 目标")
                }
                val indices = measure.unknownSymbols.withIndex().filter { it.value.id == patch.symbolId }
                if (indices.size != 1) return PatchApplication.Rejected("未知符号不存在或 id 不唯一")
                val symbol = indices.single().value
                val symbols = measure.unknownSymbols.toMutableList()
                symbols.removeAt(indices.single().index)
                val newMeasures = line.measures.toMutableList()
                newMeasures[measureIndex] = measure.copy(unknownSymbols = symbols)
                PatchApplication.Applied(
                    line = line.copy(measures = newMeasures),
                    measureNumber = measure.number,
                    eventId = null,
                    before = symbolFields(symbol),
                    after = null,
                )
            }
        }
    }

    private fun pendingItem(redPoint: RedPoint, attempts: List<S4AttemptRecord>, remaining: Int): PendingItem {
        val kind = when {
            redPoint.triggers.any { it.source == RedPointSource.S3_VIOLATION } -> "violation"
            redPoint.triggers.any { it.source == RedPointSource.UNKNOWN_SYMBOL } -> "unknown_symbol"
            else -> "uncertain"
        }
        val last = attempts.lastOrNull()
        val reason = when {
            last == null -> if (remaining <= 0) "调用预算耗尽，未发起校核" else "预算内未发起校核"
            last.outcome == "call_error" -> "模型调用失败，未解决"
            last.outcome.startsWith("rejected_") -> "提案未通过程序校验，未解决"
            last.outcome == "reverted_revalidation_failed" -> "修正后 S3 重验未通过，回滚后仍未解决"
            last.outcome == "unresolved" -> "校核/终审仍报不确定，未解决"
            else -> "预算内未解决"
        }
        val detail = buildString {
            append(redPoint.summary)
            append("；尝试 ").append(attempts.size).append(" 次")
            attempts.mapNotNull { it.rejection }.lastOrNull()?.let { append("；最后问题：").append(it) }
            if (remaining <= 0) append("；调用预算已用尽")
        }
        return PendingItem(
            id = "pending-${redPoint.id}",
            kind = kind,
            measure = redPoint.measure,
            bboxInPage = redPoint.bboxInPage,
            reason = reason,
            detail = detail,
        )
    }

    private fun correctionTrigger(redPoint: RedPoint): String {
        val sources = redPoint.triggers.map { it.source }.toSet()
        return when {
            RedPointSource.S3_VIOLATION in sources -> "rule_violation"
            RedPointSource.UNCERTAIN in sources -> "uncertain"
            RedPointSource.LOW_CONFIDENCE in sources -> "low_confidence"
            RedPointSource.UNKNOWN_SYMBOL in sources -> "unknown_symbol"
            RedPointSource.FINAL_REVIEW in sources -> "final_audit"
            else -> "second_opinion"
        }
    }

    private fun violationKey(v: Violation): Triple<String, Int?, String> = Triple(v.code, v.measure, v.message)

    private data class ViolationFingerprint(
        val code: String,
        val measure: Int?,
        val severity: String,
        val message: String,
    )

    private fun fingerprint(v: Violation) = ViolationFingerprint(v.code, v.measure, v.severity, v.message)

    private fun triggerMatchesViolation(t: RedPointTrigger, v: Violation): Boolean =
        t.source == RedPointSource.S3_VIOLATION &&
            t.ruleCode == v.code &&
            t.measure == v.measure &&
            (t.severity == null || t.severity == v.severity) &&
            t.message == "${v.code} ${v.message}"

    private fun eventFields(e: RecognitionEvent): Map<String, Any?> = linkedMapOf(
        "id" to e.id,
        "kind" to e.kind,
        "step" to e.step,
        "alter" to e.alter,
        "octave" to e.octave,
        "duration" to e.duration,
        "type" to e.type,
        "dots" to e.dots,
        "rest" to e.rest,
        "grace" to e.grace,
        "voice" to e.voice,
        "staff" to e.staff,
        "onset" to e.onset,
        "tie" to e.tie?.let { tieFields(it) },
        "slur" to e.slur?.let { slurFields(it) },
        "tuplet" to e.tuplet?.let { tupletFields(it) },
        "notehead" to e.notehead,
        "fingerLeft" to e.fingerLeft,
        "fingerRight" to e.fingerRight,
        "tech" to e.tech,
        "bbox" to boxFields(e.bbox),
        "confidence" to e.confidence,
    )

    private fun tieFields(t: Tie): Map<String, Any?> = mapOf("start" to t.start, "stop" to t.stop)
    private fun slurFields(s: Slur): Map<String, Any?> = mapOf("start" to s.start, "stop" to s.stop, "kind" to s.kind)
    private fun tupletFields(t: Tuplet): Map<String, Any?> = mapOf("actual" to t.actual, "normal" to t.normal)
    private fun boxFields(b: BBox): List<Double> = listOf(b.x0, b.y0, b.x1, b.y1)
    private fun symbolFields(s: UnknownSymbol): Map<String, Any?> = mapOf(
        "id" to s.id, "bbox" to boxFields(s.bbox), "description" to s.description, "confidence" to s.confidence,
    )
    private fun textFields(t: RecognitionText): Map<String, Any?> = mapOf(
        "id" to t.id, "kind" to t.kind, "text" to t.text, "bbox" to boxFields(t.bbox), "confidence" to t.confidence,
    )

    private sealed interface PatchApplication {
        data class Rejected(val reason: String) : PatchApplication
        data class Applied(
            val line: LineResult,
            val measureNumber: Int,
            val eventId: String?,
            val before: Any?,
            val after: Any?,
        ) : PatchApplication
    }

    private data class AttemptOutcome(
        val call: EvidenceCall,
        val attempt: S4AttemptRecord,
        val correction: CorrectionRecord? = null,
        val newLine: LineResult? = null,
        val newViolations: List<Violation>? = null,
        val newCarry: RuleCarry? = null,
        val resolved: Boolean = false,
        val suppressedViolationIds: List<String> = emptyList(),
        val suppressedFingerprints: List<ViolationFingerprint> = emptyList(),
    )
}
