package com.guitarscore.core.recognition

import com.guitarscore.contract.Score
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.PreprocessConfig

/**
 * v2.1 五个边界函数（V21-003 契约签名）。实现按 V21-101…V21-502 逐卡落地；
 * 模型只经 [SystemRecognizer]/[ViolationVerifier] 边界进入，流程由程序持有。
 */
data class ModelProfile(
    val modelId: String,
    val modelVersion: String?,
    val promptVersion: String,
    val promptHash: String,
    /** 真实发送给 API 的推理强度档位，不是 UI 文案。 */
    val reasoningEffort: String,
    val paramsHash: String,
)

data class PreprocessOutcome(
    val manifest: PageManifest,
    /** key = systemId / cropRef; values are lossless derived crops. */
    val crops: Map<String, GrayPage>,
    /** key = systemId; value is exactly the PNG whose SHA-256 is manifest.cropSha256. */
    val cropPngs: Map<String, ByteArray> = emptyMap(),
    /**
     * RFC-2026-013 力度上下文带（只供动态像素识别，不进入模型检测输入）：
     * key = systemId，value 是紧接在原裁图下方、到已排除 TAB 标注簇之前的灰度 PNG。
     * 原 cropPngs 的像素/尺寸/哈希保持不变。
     */
    val dynamicsContextPngs: Map<String, ByteArray> = emptyMap(),
    /**
     * 独立的上方指法上下文带（只供语义像素识别，不进入模型检测输入）：
     * key = systemId，value 是紧接原裁图上方、宽同原裁图的灰度 PNG。它只用于读取
     * 原 S1 纵向扩展因空隙而截掉的印刷右手指法字母，原 cropPngs 保持不变。
     */
    val fingerContextPngs: Map<String, ByteArray> = emptyMap(),
    /**
     * RFC-2026-017 上方表情文字上下文带：key = systemId，value 是紧接原裁图上方的
     * 灰度 PNG（约 16 个线距高）。只供像素 OCR，不进入模型输入；原 cropPngs /
     * fingerContextPngs / dynamicsContextPngs 的像素、尺寸、哈希均保持不变。
     */
    val expressionContextPngs: Map<String, ByteArray> = emptyMap(),
)

/** S1：纯代码，不调模型。 */
interface PagePreprocessor {
    suspend fun preprocessPage(raw: GrayPage, config: PreprocessConfig): PreprocessOutcome
}

data class SystemRecognitionRequest(
    val manifest: PageManifest,
    val system: ManifestSystem,
    val crop: GrayPage,
    /** 上一系统末尾有效谱号/调号/拍号；首页首系统可为 null。 */
    val inherited: LineAttributes?,
    val model: ModelProfile,
    /** RFC-2026-013 独立力度上下文带 PNG（只供动态像素识别，不进入模型输入）。 */
    val dynamicsContextPngBytes: ByteArray? = null,
    /** 独立上方指法上下文带 PNG（只供右手指法像素识别，不进入模型输入）。 */
    val fingerContextPngBytes: ByteArray? = null,
    /** RFC-2026-017 上方表情文字上下文带 PNG（只供 OCR，不进入模型输入）。 */
    val expressionContextPngBytes: ByteArray? = null,
)

/** S2：一行一调；多轮工具白名单在实现内由程序驱动。 */
interface SystemRecognizer {
    suspend fun recognizeSystem(request: SystemRecognitionRequest): LineResult
}

data class ValidationContext(
    val pageIndex: Int,
    val expectedStartMeasure: Int,
    val initialAttributes: LineAttributes,
    val previousLineEndAttributes: LineAttributes? = null,
)

/** S3：确定性规则，只路由不改音高。 */
interface SystemValidator {
    fun validateSystem(result: LineResult, context: ValidationContext): List<Violation>
}

data class VerificationRequest(
    val violation: Violation,
    val candidate: LineResult,
    /** 程序按原页坐标裁出的局部高清图；不能由模型自报 bbox 生成。 */
    val evidenceCrop: GrayPage,
    val evidenceCropSha256: String,
    val model: ModelProfile,
    val round: Int,
    val remainingBudgetCalls: Int,
)

enum class VerificationAction { CORRECTED, RULE_FALSE_POSITIVE, UNCERTAIN }

/** 提案必须由程序检查依据/范围后再接受到审计账并重跑 S3，不能直接覆盖结果。 */
data class VerificationProposal(
    val action: VerificationAction,
    val measure: Int?,
    val eventId: String?,
    val before: String?,
    val after: String?,
    val reason: String,
    val evidenceCropSha256: String,
)

interface ViolationVerifier {
    suspend fun verifyViolation(request: VerificationRequest): VerificationProposal
}

data class AcceptedPage(
    val manifest: PageManifest,
    val lines: List<LineResult>,
    val evidence: RecognitionEvidence,
)

data class AssembledDraft(
    val score: Score?,
    val pendingList: List<PendingItem>,
    val evidence: List<RecognitionEvidence>,
    val warnings: List<String>,
)

/** S5：纯代码拼装；未通过/待人工项不能伪装成已通过。 */
interface ScoreAssembler {
    fun assembleScore(pages: List<AcceptedPage>): AssembledDraft
}
