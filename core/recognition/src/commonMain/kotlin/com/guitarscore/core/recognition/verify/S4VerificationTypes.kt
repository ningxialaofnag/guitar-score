package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.StageTiming
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.validate.RuleCarry

/**
 * V21-402 配置。预算按一次引擎调用计；调用方需把一页的调用预算汇总后传入，
 * 超过 [maxCalls] 后未解决红点一律进 pendingList，不会继续调用或伪装通过。
 */
data class S4Config(
    /** 调用方按终审模型的真实最高档填写；引擎拒绝用更低档模型发起终审。 */
    val highestReasoningEffort: String,
    val maxCalls: Int = 8,
    val maxReviewRoundsBeforeFinal: Int = 2,
    val maxFinalRounds: Int = 1,
    val lowConfidenceBelow: Double = 0.6,
    val mergeIouRatio: Double = 0.5,
    val neighborMeasures: Int = 1,
    val horizontalPaddingLineSpacings: Double = 2.0,
    val verticalPaddingLineSpacings: Double = 2.0,
) {
    init {
        require(highestReasoningEffort.isNotBlank()) { "highestReasoningEffort 不能为空" }
        require(maxCalls >= 0) { "maxCalls 不能为负" }
        require(maxReviewRoundsBeforeFinal >= 0) { "maxReviewRoundsBeforeFinal 不能为负" }
        require(maxFinalRounds >= 0) { "maxFinalRounds 不能为负" }
        require(lowConfidenceBelow in 0.0..1.0) { "lowConfidenceBelow 必须在 0..1" }
        require(mergeIouRatio in 0.0..1.0) { "mergeIouRatio 必须在 0..1" }
        require(neighborMeasures >= 0) { "neighborMeasures 不能为负" }
        require(horizontalPaddingLineSpacings >= 0.0 && verticalPaddingLineSpacings >= 0.0) { "padding 不能为负" }
    }
}

enum class S4ReviewStage(val wire: String) {
    REVIEWER("s4_review"),
    FINAL_REVIEW("s4_final"),
}

/** 程序允许校核员/终审员提交的修正白名单。路径之外不能改。 */
sealed interface S4Patch {
    val measureNumber: Int

    /** 替换同一小节内指定事件的音乐字段；id 与 bbox 必须原样保留。 */
    data class ReplaceEvent(
        override val measureNumber: Int,
        val eventId: String,
        val replacement: RecognitionEvent,
    ) : S4Patch

    /** 在指定小节的 index 位置插入事件（修正漏认）；事件 id 必须全行唯一。 */
    data class InsertEvent(
        override val measureNumber: Int,
        val index: Int,
        val event: RecognitionEvent,
    ) : S4Patch

    /** 删除指定事件（修正多认）；原不确定性不会被删除，若因此悬空由 S3 R-09 拒绝。 */
    data class RemoveEvent(
        override val measureNumber: Int,
        val eventId: String,
    ) : S4Patch

    /** 只删除未知符号列表中的指定项（有原图依据的假未知符号）；不等于修正音符。 */
    data class RemoveUnknownSymbol(
        override val measureNumber: Int,
        val symbolId: String,
    ) : S4Patch

    /**
     * 仅用于 R-04 单引用 accidental observation 冲突：修正印刷字形，不扩到其它 observation。
     * id / bbox / event_ids 必须保持；替换后仍由未改的 S3 重验决定是否接受。
     */
    data class ReplaceAccidentalObservation(
        override val measureNumber: Int,
        val observationId: String,
        val replacement: AccidentalObservation,
    ) : S4Patch

    /** 仅用于 R-04 单引用 accidental observation 冲突：删除被证明为误检的印刷 observation。 */
    data class RemoveAccidentalObservation(
        override val measureNumber: Int,
        val observationId: String,
    ) : S4Patch
}

/** 单次模型调用实际发生的账目，由宿主适配器按真实请求/响应填写。 */
data class S4ReviewUsage(
    val startedAt: String,
    val latencyMs: Long,
    val tokenIn: Int,
    val tokenOut: Int,
    val costUsd: Double?,
    val rawResponseSha256: String,
    val stopReason: String?,
    val error: String? = null,
    /** 由缓存包装器在实际未调用模型时置 true；引擎据此写 EvidenceCall 且不重复计费。 */
    val cacheHit: Boolean = false,
) {
    init {
        require(startedAt.isNotBlank()) { "startedAt 不能为空" }
        require(latencyMs >= 0) { "latencyMs 不能为负" }
        require(tokenIn >= 0 && tokenOut >= 0) { "token 不能为负" }
        require(costUsd == null || (costUsd.isFinite() && costUsd >= 0.0)) { "非法 costUsd" }
        require(HEX64.matches(rawResponseSha256)) { "rawResponseSha256 应为 64 位小写 hex" }
    }

    companion object {
        private val HEX64 = Regex("^[0-9a-f]{64}$")
        val ZERO_SHA: String = "0".repeat(64)
    }
}

data class S4ReviewRequest(
    val redPoint: RedPoint,
    /** 当前工作稿（未提交的候选修改不会出现在这里）。 */
    val line: LineResult,
    val crop: EvidenceCrop,
    val round: Int,
    val stage: S4ReviewStage,
    /** S1 预处理版本，进入缓存键；不靠模型自报。 */
    val preprocessVersion: String,
    /** 程序实际发送的模型/提示词/参数档位；不由模型自报。 */
    val model: ModelProfile,
    val remainingBudgetCalls: Int,
)

data class S4ReviewResult(
    val action: VerificationAction,
    /** CORRECTED 必填且只可有一个；其他动作必须为 null。 */
    val patch: S4Patch? = null,
    val reason: String,
    /** 必须等于本次裁图 PNG 的字节哈希，证明提案看了哪张图。 */
    val evidenceCropSha256: String,
    val usage: S4ReviewUsage,
)

/**
 * 校核员/终审员边界。实现可以是模型调用，也可以是确定性测试替身；
 * 引擎只通过本接口取得提案，不信任模型给出的哈希/元数据。
 */
fun interface S4RedPointReviewer {
    suspend fun review(request: S4ReviewRequest): S4ReviewResult
}

data class S4AttemptRecord(
    val redPointId: String,
    val round: Int,
    val stage: S4ReviewStage,
    /** CORRECTED / RULE_FALSE_POSITIVE / UNCERTAIN；调用失败或非法响应为 null。 */
    val action: String?,
    val accepted: Boolean,
    /** resolved / reverted_revalidation_failed / rule_false_positive / unresolved / rejected_* / call_error */
    val outcome: String,
    val reason: String?,
    val rejection: String?,
    val correctionId: String?,
    /** 对应 [S4AuditLedger.calls] 的下标。 */
    val callIndex: Int,
)

data class S4AuditLedger(
    val attempts: List<S4AttemptRecord>,
    val corrections: List<CorrectionRecord>,
    val calls: List<EvidenceCall>,
    val resolvedRedPointIds: List<String>,
    /** 被有证据地认定为规则误报的 Violation id；原 Violation 仍在 raw S3 重验结果里，不静默删。 */
    val ruleFalsePositiveViolationIds: List<String>,
)

data class S4VerificationOutcome(
    val manifest: PageManifest,
    /** 经过程序接受的修正后的工作稿；旧 uncertainties 从未被删除。 */
    val line: LineResult,
    /** 传给下一行的跨行 tie/slur 状态。 */
    val carry: RuleCarry,
    /** 最新 S3 重验结果减去已记录为规则误报的项。 */
    val violations: List<Violation>,
    val pendingList: List<PendingItem>,
    val ledger: S4AuditLedger,
    val initialRedPoints: List<RedPoint>,
    /** true 表示预算内最终仍有红点未解决；与 pendingList 同真同假。 */
    val budgetExhausted: Boolean,
) {
    val fullyResolved: Boolean get() = pendingList.isEmpty()

    fun toRecognitionEvidence(
        cachePolicyVersion: String,
        wallMs: Long,
        stageTimings: List<StageTiming> = emptyList(),
        resultJsonSha256: String? = null,
    ): RecognitionEvidence {
        require(cachePolicyVersion.isNotBlank()) { "cachePolicyVersion 不能为空" }
        require(wallMs >= 0) { "wallMs 不能为负" }
        val calls = ledger.calls
        val cost = if (calls.isNotEmpty() && calls.all { it.costUsd != null }) {
            calls.sumOf { it.costUsd!! }
        } else null
        return RecognitionEvidence(
            pageIndex = manifest.pageIndex,
            pageId = manifest.pageId,
            sourceHash = manifest.source.fileHash,
            preprocessVersion = manifest.preprocessVersion,
            cachePolicyVersion = cachePolicyVersion,
            calls = calls,
            stageTimings = stageTimings,
            violations = violations,
            corrections = ledger.corrections,
            pendingList = pendingList,
            totals = EvidenceTotals(
                wallMs = wallMs,
                calls = calls.size,
                tokenIn = calls.sumOf { it.tokenIn },
                tokenOut = calls.sumOf { it.tokenOut },
                costUsd = cost,
            ),
            resultJsonSha256 = resultJsonSha256,
        )
    }
}
