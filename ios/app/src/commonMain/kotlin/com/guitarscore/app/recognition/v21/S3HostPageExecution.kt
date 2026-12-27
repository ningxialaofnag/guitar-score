package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.validate.RuleCarry
import com.guitarscore.core.recognition.validate.RuleLineOutcome
import com.guitarscore.core.recognition.validate.RecognitionRuleValidator

/**
 * 一行 S3 校验所需的宿主预期事实，全部由调用方在运行前给出。
 *
 * 这些值不能从当前 [LineResult] 反填：`expectedStartMeasure` 决定 R-02 的期望，
 * `initialAttributes` 是 R-13 的独立预期，`previousLineEndAttributes` 只进入 R-13 诊断。
 * 无来源时调用方不应构造本对象，更不应猜默认值。
 */
internal data class S3HostLineSeed(
    val expectedStartMeasure: Int,
    val initialAttributes: LineAttributes,
    val previousLineEndAttributes: LineAttributes?,
    val isFinalLine: Boolean,
)

/**
 * 只有一次成功返回的非末页 S3 结果才能取得续页令牌；令牌保存该页最后的真实 carry。
 * [previousPageIndex] 强制续页必须紧邻，防止带着旧页 carry 跳过一页继续校验。
 */
internal class S3HostCarryContinuation private constructor(
    internal val carry: RuleCarry,
    internal val previousPageIndex: Int,
) {
    companion object {
        internal fun afterPage(carry: RuleCarry, previousPageIndex: Int): S3HostCarryContinuation =
            S3HostCarryContinuation(carry, previousPageIndex)
    }
}

/**
 * 本页如何接入 S3 连续序列。
 *
 * - [SequenceStart]：显式新起点，空 carry；首行仍可携带宿主已知的上一行末尾属性，
 *   它只进入 R-13 诊断，不代表有未闭合的 carry；
 * - [Continue]：只接上一次 [S3HostPageRun.Completed.continuation]，携带上次真实返回的 carry。
 */
internal sealed interface S3HostPageStart {
    data object SequenceStart : S3HostPageStart
    data class Continue(val continuation: S3HostCarryContinuation) : S3HostPageStart
}

/** 整页宿主 seed；每个物理系统各一份，不提供缺省行或默认属性。 */
internal data class S3HostPageSeed(
    val start: S3HostPageStart,
    val lines: List<S3HostLineSeed>,
)

/**
 * 页内一行通过 S3 的结果。`incomingCarry` 是实际交给未改动 `validateLine` 的 carry，
 * [outcome] 保留全部违规与输出 carry。即使有违规也是校验完成，不是页通过、AcceptedPage 或证据。
 */
internal data class S3HostValidatedLine(
    val seed: S3HostLineSeed,
    val validation: ValidationContext,
    val line: LineResult,
    val incomingCarry: RuleCarry,
    val outcome: RuleLineOutcome,
) {
    val violations: List<Violation> get() = outcome.violations
}

internal enum class S3HostBlockReason {
    INVALID_MANIFEST,
    QUALITY_NOT_PASS,
    NO_SYSTEMS,
    INVALID_MANIFEST_SYSTEMS,
    S2_NOT_COMPLETED,
    PAGE_IDENTITY_MISMATCH,
    SYSTEM_BINDING_MISMATCH,
    SEED_COUNT_MISMATCH,
    SEED_SEQUENCE_INVALID,
    SEED_LINE_INVALID,
}

/**
 * 一次 S3 宿主运行只有“整页逐行完成”或“零行校验的拒绝”。
 * 不是 S5 捕获页、页 finalizer 输入、`RecognitionEvidence`、Score 或 K1–K6 验收结果。
 */
internal sealed interface S3HostPageRun {
    data class Blocked(
        val pageIndex: Int,
        val pageId: String,
        val reason: S3HostBlockReason,
        val detail: String,
    ) : S3HostPageRun

    data class Completed(
        val pageIndex: Int,
        val pageId: String,
        val manifestSha256: String,
        val lines: List<S3HostValidatedLine>,
        val finalCarry: RuleCarry,
        /** 仅最后一行声明非终行时存在；整段序列结束则为 null。 */
        val continuation: S3HostCarryContinuation?,
    ) : S3HostPageRun
}

/**
 * V21-203 W-C 第二段：App 内部 S3 输入核验与逐行 carry runner。
 *
 * 在调用未改动 [RecognitionRuleValidator.validateLine] 前，先逐项绑定：
 * 1. S1 的唯一 manifest 原文、哈希、规范读回与 typed manifest；
 * 2. S2 必须同页、同 pageId、同 manifest 哈希，且每个系统的 ID/order/cropSha 与
 *    `manifest.systems`、最终 `LineResult` 全部一致；
 * 3. 宿主 seed 覆盖每个物理系统：显式起始小节/属性/上一行末尾属性/终行标志。
 *
 * 页内第 i>0 行只使用第 i-1 行未改动校验器真实返回的 carry；跨页只能通过
 * [S3HostCarryContinuation] 传递。所有核验都在第一次 `validateLine` 前完成，任一不符整页
 * [S3HostPageRun.Blocked]，零行校验。本对象不调用模型、S4、reviewer、页 finalizer、存储或
 * 产品入口，也不写页证据/Score。
 */
internal object S3HostPageExecutor {
    private val validator = RecognitionRuleValidator()

    fun validatePage(
        s1: S1RealPageOutput,
        s2: S2HostPageRun,
        seed: S3HostPageSeed,
    ): S3HostPageRun {
        val rawManifest = s1.outcome.manifest
        fun blocked(reason: S3HostBlockReason, detail: String): S3HostPageRun.Blocked =
            S3HostPageRun.Blocked(rawManifest.pageIndex, rawManifest.pageId, reason, detail)

        val manifest = try {
            val parsed = PageManifestJson.parse(s1.manifestJson)
            val canonical = PageManifestJson.encode(parsed)
            if (
                canonical != s1.manifestJson ||
                parsed != rawManifest ||
                Sha256.hex(s1.manifestJson.encodeToByteArray()) != s1.manifestSha256
            ) {
                return blocked(
                    S3HostBlockReason.INVALID_MANIFEST,
                    "S1 manifest 原文/哈希/typed 值不是同一份规范对象",
                )
            }
            parsed
        } catch (e: Exception) {
            return blocked(
                S3HostBlockReason.INVALID_MANIFEST,
                "S1 manifest 原文不能严格解析：${e.message ?: e::class.simpleName}",
            )
        }

        if (manifest.quality.status != "pass" || manifest.noStaff) {
            return blocked(
                S3HostBlockReason.QUALITY_NOT_PASS,
                "仅 quality.status=pass 且 noStaff=false 的页进入 S3；实际 ${manifest.quality.status}/noStaff=${manifest.noStaff}",
            )
        }
        if (manifest.systems.isEmpty()) {
            return blocked(S3HostBlockReason.NO_SYSTEMS, "manifest.systems 为空，不能构造零行合格页")
        }
        val manifestIds = mutableSetOf<String>()
        for ((index, system) in manifest.systems.withIndex()) {
            if (
                system.systemId.isBlank() ||
                !manifestIds.add(system.systemId) ||
                system.order != index + 1 ||
                system.cropSha256.length != 64 ||
                system.cropSha256.any { it !in "0123456789abcdef" }
            ) {
                return blocked(
                    S3HostBlockReason.INVALID_MANIFEST_SYSTEMS,
                    "manifest.systems[$index] 的 ID/order/cropSha 非法、重复或非原列表顺序",
                )
            }
        }

        if (s2 !is S2HostPageRun.Completed) {
            return blocked(
                S3HostBlockReason.S2_NOT_COMPLETED,
                "S2 未整页完成（${s2::class.simpleName}），不得把失败/未开始当成零违规输入",
            )
        }
        if (
            s2.pageIndex != manifest.pageIndex ||
            s2.pageId != manifest.pageId ||
            s2.manifestSha256 != s1.manifestSha256
        ) {
            return blocked(
                S3HostBlockReason.PAGE_IDENTITY_MISMATCH,
                "S2 的 pageIndex/pageId/manifestSha256 与当前 S1 不一致",
            )
        }
        if (s2.systems.size != manifest.systems.size) {
            return blocked(
                S3HostBlockReason.SYSTEM_BINDING_MISMATCH,
                "S2 系统数 ${s2.systems.size} 与 manifest ${manifest.systems.size} 不一致",
            )
        }
        for ((index, manifestSystem) in manifest.systems.withIndex()) {
            val recognized = s2.systems[index]
            val line = recognized.outcome.result
            if (
                recognized.systemId != manifestSystem.systemId ||
                recognized.order != manifestSystem.order ||
                recognized.cropSha256 != manifestSystem.cropSha256 ||
                line.systemId != manifestSystem.systemId ||
                line.cropSha256 != manifestSystem.cropSha256
            ) {
                return blocked(
                    S3HostBlockReason.SYSTEM_BINDING_MISMATCH,
                    "第 ${index + 1} 个系统的 ID/order/cropSha 在 manifest、S2 与 LineResult 间不一致",
                )
            }
        }

        if (seed.lines.size != manifest.systems.size) {
            return blocked(
                S3HostBlockReason.SEED_COUNT_MISMATCH,
                "seed.lines 数 ${seed.lines.size} 与系统数 ${manifest.systems.size} 不一致",
            )
        }
        val firstSeed = seed.lines.first()
        when (val start = seed.start) {
            S3HostPageStart.SequenceStart -> Unit
            is S3HostPageStart.Continue -> {
                if (firstSeed.previousLineEndAttributes == null) {
                    return blocked(
                        S3HostBlockReason.SEED_SEQUENCE_INVALID,
                        "续页首行必须显式给出上一行末尾有效属性",
                    )
                }
                if (start.continuation.previousPageIndex.toLong() + 1L != manifest.pageIndex.toLong()) {
                    return blocked(
                        S3HostBlockReason.SEED_SEQUENCE_INVALID,
                        "续页令牌来自 pageIndex=${start.continuation.previousPageIndex}，不能接到 pageIndex=${manifest.pageIndex}",
                    )
                }
            }
        }
        for ((index, lineSeed) in seed.lines.withIndex()) {
            if (lineSeed.expectedStartMeasure < 0) {
                return blocked(
                    S3HostBlockReason.SEED_LINE_INVALID,
                    "第 ${index + 1} 行 expectedStartMeasure 不能为负：${lineSeed.expectedStartMeasure}",
                )
            }
            if (index > 0 && lineSeed.previousLineEndAttributes == null) {
                return blocked(
                    S3HostBlockReason.SEED_LINE_INVALID,
                    "页内第 ${index + 1} 行必须显式给出上一行末尾有效属性",
                )
            }
            if (index < seed.lines.lastIndex && lineSeed.isFinalLine) {
                return blocked(
                    S3HostBlockReason.SEED_LINE_INVALID,
                    "第 ${index + 1} 行声明 isFinalLine=true，但后面还有物理系统；不能提前清空 carry",
                )
            }
        }

        val incomingAtStart = when (val start = seed.start) {
            S3HostPageStart.SequenceStart -> RuleCarry()
            is S3HostPageStart.Continue -> start.continuation.carry
        }
        var carry = incomingAtStart
        val validated = ArrayList<S3HostValidatedLine>(seed.lines.size)
        for (index in seed.lines.indices) {
            val lineSeed = seed.lines[index]
            val context = ValidationContext(
                pageIndex = manifest.pageIndex,
                expectedStartMeasure = lineSeed.expectedStartMeasure,
                initialAttributes = lineSeed.initialAttributes,
                previousLineEndAttributes = lineSeed.previousLineEndAttributes,
            )
            val outcome = validator.validateLine(
                result = s2.lines[index],
                context = context,
                carry = carry,
                isFinalLine = lineSeed.isFinalLine,
            )
            validated += S3HostValidatedLine(
                seed = lineSeed,
                validation = context,
                line = s2.lines[index],
                incomingCarry = carry,
                outcome = outcome,
            )
            // 下一行只能收到这一行未改动校验器实际返回的 carry。
            carry = outcome.carry
        }
        val lastSeed = seed.lines.last()
        return S3HostPageRun.Completed(
            pageIndex = manifest.pageIndex,
            pageId = manifest.pageId,
            manifestSha256 = s1.manifestSha256,
            lines = validated,
            finalCarry = carry,
            continuation = if (lastSeed.isFinalLine) {
                null
            } else {
                S3HostCarryContinuation.afterPage(carry, manifest.pageIndex)
            },
        )
    }
}
