package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.verify.S4OneShotProposalParser
import com.guitarscore.core.recognition.verify.S4OneShotRequestConfig
import com.guitarscore.core.recognition.verify.S4OneShotRequestFactory
import com.guitarscore.core.recognition.verify.S4ProposalParseResult
import com.guitarscore.core.recognition.verify.S4ProposalPatchMapper
import com.guitarscore.core.recognition.verify.S4ProposalRejected
import com.guitarscore.core.recognition.verify.S4ProposalRejectionCode
import com.guitarscore.core.recognition.verify.S4RedPointReviewer
import com.guitarscore.core.recognition.verify.S4ReviewRequest
import com.guitarscore.core.recognition.verify.S4ReviewResult
import com.guitarscore.core.recognition.verify.S4ReviewUsage
import kotlinx.coroutines.CancellationException

/**
 * 一次性 S4 reviewer 的拒绝分类。它只用于失败隔离，不是可写入正式证据的调用账目；
 * W-G05 未解决前，调用方不得把这些异常转成 ZERO_SHA/0 token 的 EvidenceCall。
 */
internal class S4OneShotReviewException(
    val code: String,
    val rejectionCode: S4ProposalRejectionCode? = null,
    val rejectionPath: String? = null,
    cause: Throwable? = null,
) : Exception(code, cause)

/**
 * W-C 的有界宿主 reviewer 适配器：把引擎已绑定有效 profile 的 [S4ReviewRequest]
 * 交给一次性无工具协议，再经严格响应解析和纯映射返回 [S4ReviewResult]。
 *
 * 只在离线测试中注入假 transport，不接真实模型/产品。硬边界：
 * - 必须与引擎 binder 使用同一 [S4OneShotRequestConfig]；准备出的有效 profile 与
 *   request.model 不一致立即拒绝、零调用；
 * - 只调用一次注入的 [RecognitionModelTransport]；工具调用、非成功 stop、空 raw、
 *   零/未知 usage、文本协议拒绝均抛出，不把坏响应包装成 UNCERTAIN 或成功；
 * - usage/raw hash/时间/费用/cacheHit 由宿主本次观察填写，模型响应只提供 text；
 * - 未确认可信费用来源时 costUsd 恒为 null；真实模型仍受 W-G05/W-G07 等门禁约束。
 */
internal class S4OneShotReviewer(
    private val transport: RecognitionModelTransport,
    private val clock: S2HostUtcClock,
    private val config: S4OneShotRequestConfig = S4OneShotRequestConfig(),
    private val acceptedStopReasons: Set<String> = DEFAULT_ACCEPTED_STOP_REASONS,
    private val maxResponseChars: Int = 4_000_000,
) : S4RedPointReviewer {
    init {
        require(acceptedStopReasons.isNotEmpty()) { "acceptedStopReasons 不能为空" }
        require(maxResponseChars > 0) { "maxResponseChars 必须为正" }
    }

    override suspend fun review(request: S4ReviewRequest): S4ReviewResult {
        val prepared = S4OneShotRequestFactory.prepare(request, config)
        if (prepared.request.model != request.model) {
            throw S4OneShotReviewException("profile_mismatch")
        }
        val startedAt = clock.nowUtc()
        if (!S2HostUtcFormat.isValid(startedAt)) {
            throw S4OneShotReviewException("invalid_clock")
        }
        val response = try {
            transport.complete(prepared.request)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw S4OneShotReviewException("transport_failed", cause = t)
        }
        if (response.toolCalls.isNotEmpty()) {
            throw S4OneShotReviewException("tool_calls")
        }
        val stopReason = response.stopReason
        if (stopReason == null || stopReason !in acceptedStopReasons) {
            throw S4OneShotReviewException("stop_reason")
        }
        if (response.rawResponse.isEmpty()) {
            throw S4OneShotReviewException("raw_response_empty")
        }
        // RecognitionModelResponse 的默认 0 无法区分“真 0”与“上传方没填”；按未知拒绝，绝不冒充真实用量。
        if (response.inputTokens <= 0 || response.outputTokens <= 0) {
            throw S4OneShotReviewException("usage_unknown")
        }
        val parsed = S4OneShotProposalParser.parse(
            text = response.text,
            expectedRedPointId = request.redPoint.id,
            maxChars = maxResponseChars,
        )
        val proposal = when (parsed) {
            is S4ProposalParseResult.Rejected -> throw S4OneShotReviewException(
                code = "proposal_rejected",
                rejectionCode = parsed.rejection.code,
                rejectionPath = parsed.rejection.path,
            )
            is S4ProposalParseResult.Accepted -> parsed.proposal
        }
        return S4ReviewResult(
            action = proposal.action,
            patch = proposal.patch?.let(S4ProposalPatchMapper::map),
            reason = proposal.reason,
            evidenceCropSha256 = request.crop.pngSha256,
            usage = S4ReviewUsage(
                startedAt = startedAt,
                latencyMs = response.latencyMs,
                tokenIn = response.inputTokens,
                tokenOut = response.outputTokens,
                costUsd = null,
                rawResponseSha256 = Sha256.hex(response.rawResponse.encodeToByteArray()),
                stopReason = stopReason,
                error = null,
                cacheHit = false,
            ),
        )
    }

    companion object {
        /** 明确的正常完成 stop；工具调用、截断、拒答/内容过滤等不在集合内。 */
        val DEFAULT_ACCEPTED_STOP_REASONS: Set<String> = setOf("stop", "end_turn", "stop_sequence")
    }
}
