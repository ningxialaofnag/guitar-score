package com.guitarscore.core.recognition.contracts

/**
 * v2.1 识别链路 wire 契约的 KMP DTO（V21-003）。
 * 字段与 contracts/recognition/schema 下的各 JSON Schema 逐字一致；不依赖序列化库，
 * JSON 编解码由宿主/后续 identify 层提供；本模块只固定类型、可空性与版本常量。
 */
object RecognitionSchemaVersions {
    const val PAGE_MANIFEST = "recognition.page_manifest/1.0"
    const val LINE_RESULT = "recognition.line_result/1.0"
    const val LINE_RESULT_1_1 = "recognition.line_result/1.1"
    const val VIOLATION = "recognition.violation/1.0"
    const val EVIDENCE = "recognition.evidence/1.0"
    val SUPPORTED_LINE_RESULTS = setOf(LINE_RESULT, LINE_RESULT_1_1)
}

/** [x0,y0,x1,y1]；页面坐标单位为 renderDpi 像素，行内坐标为裁图归一化 0..1。 */
data class BBox(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
    init {
        require(x0.isFinite() && y0.isFinite() && x1.isFinite() && y1.isFinite()) { "bbox 不能含非有限数" }
        require(x1 >= x0 && y1 >= y0) { "bbox 要求 x1>=x0 且 y1>=y0: $this" }
    }

    val width: Double get() = x1 - x0
    val height: Double get() = y1 - y0
    fun asList(): List<Double> = listOf(x0, y0, x1, y1)
}

data class Point(val x: Double, val y: Double)

data class SourceInfo(
    val fileHash: String,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Double?,
)

data class PageQualityCheck(
    val name: String,
    /** pass / warn / fail */
    val status: String,
    val actual: String?,
    val expected: String?,
    val message: String?,
)

data class PageQuality(val status: String, val checks: List<PageQualityCheck>) {
    init { require(status in setOf("pass", "reject", "skipped")) { "未知质量状态 $status" } }
}

data class StageVersion(val name: String, val version: String, val paramsHash: String?)

/**
 * 裁图坐标 → 原页坐标。perspective 为空时走 README 的仿射公式；非空时 9 个数按行优先
 * 组成 H，是唯一权威（offset/scale/rotation 只留作仿射近似/诊断）。
 */
data class Transform(
    val offsetX: Double,
    val offsetY: Double,
    val scaleX: Double,
    val scaleY: Double,
    val rotationDeg: Double,
    val perspective: List<Double>? = null,
) {
    init {
        require(scaleX > 0 && scaleY > 0) { "scale 必须为正" }
        require(perspective == null || perspective.size == 9) { "perspective 必须是 9 个数" }
    }
}

data class ManifestSystem(
    val systemId: String,
    val order: Int,
    val bboxInPage: BBox,
    val cropRef: String,
    val cropSha256: String,
    /** [width, height] */
    val cropSizePx: List<Int>,
    val transform: Transform,
    val lineSpacingPx: Double,
)

data class PageManifest(
    val pageIndex: Int,
    val pageId: String,
    val preprocessVersion: String,
    val renderDpi: Double,
    val source: SourceInfo,
    val systems: List<ManifestSystem>,
    val noStaff: Boolean,
    val quality: PageQuality,
    val warnings: List<String>,
    val stageVersions: List<StageVersion>,
    val schemaVersion: String = RecognitionSchemaVersions.PAGE_MANIFEST,
    val originalPreserved: Boolean = true,
)

data class Clef(val sign: String, val line: Int, val octaveChange: Int)
data class KeySignature(val fifths: Int, val mode: String?)
data class TimeSignature(val beats: Int, val beatType: Int)
data class LineAttributes(val clef: Clef, val key: KeySignature, val time: TimeSignature)
data class Tie(val start: Boolean, val stop: Boolean)
data class Slur(val start: Boolean, val stop: Boolean, val kind: String?)
data class Tuplet(val actual: Int, val normal: Int)

data class RecognitionEvent(
    val id: String,
    /** note / rest */
    val kind: String,
    val step: String?,
    val alter: Int?,
    val octave: Int?,
    /** 精确有理数（四分音符=1）字符串，如 "1/8"；未知为 null。 */
    val duration: String?,
    val type: String?,
    val dots: Int,
    val rest: Boolean,
    val grace: Boolean,
    val voice: String,
    val staff: Int,
    val onset: String?,
    val tie: Tie?,
    val slur: Slur?,
    val tuplet: Tuplet?,
    val notehead: String?,
    val fingerLeft: String?,
    val fingerRight: String?,
    val tech: String?,
    /** 行裁图归一化 [0,1] */
    val bbox: BBox,
    val confidence: Double,
)

data class RecognitionText(
    val id: String,
    val kind: String,
    val text: String,
    val bbox: BBox,
    val confidence: Double,
)

data class UnknownSymbol(
    val id: String,
    val bbox: BBox,
    val description: String?,
    val confidence: Double,
)

data class RecognitionMeasure(
    val number: Int,
    val barlineEnd: String,
    val attributes: LineAttributes?,
    val events: List<RecognitionEvent>,
    val texts: List<RecognitionText>,
    val unknownSymbols: List<UnknownSymbol>,
    val warnings: List<String>,
)

data class Uncertainty(
    val id: String,
    val measure: Int?,
    val eventId: String?,
    val bbox: BBox?,
    val reason: String,
    /** illegible / ambiguous / model_reported / missing_evidence */
    val kind: String,
)

/**
 * LineResult 1.1 的印刷观察证据（Q-01）。
 * 语义事件仍是权威；observations 只记录可见印刷对象及其引用，不代替音高/时值/声部，
 * 也不是全谱符号全集。id 全行唯一；event_ids 引用同一行事件。
 */
sealed interface LineObservation {
    val id: String
    val kind: String
    val bbox: BBox
    val confidence: Double
    val eventIds: List<String>

    /** 非空 event_ids 是否只能指向 note 事件（O-06）。volta/tuplet 可包含休止。 */
    val noteSubjectsOnly: Boolean
        get() = this !is VoltaObservation && this !is TupletGroupObservation

    /** 是否至少需要一个事件引用（barre/volta 允许空数组表示未关联）。 */
    val requiresEventReference: Boolean
        get() = this !is BarreObservation && this !is VoltaObservation
}

data class AccidentalObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val glyph: String,
) : LineObservation {
    override val kind: String get() = "accidental"
}

data class StemObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val direction: String,
) : LineObservation {
    override val kind: String get() = "stem"
}

data class FingerLeftObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val value: String,
) : LineObservation {
    override val kind: String get() = "finger_left"
}

data class FingerRightObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val value: String,
) : LineObservation {
    override val kind: String get() = "finger_right"
}

data class BarreObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val fret: Int?,
    val fromString: Int?,
    val toStringValue: Int?,
    val positionLabel: String?,
) : LineObservation {
    override val kind: String get() = "barre"
}

data class VoltaObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val endingNumber: Int,
) : LineObservation {
    override val kind: String get() = "volta"
}

data class TupletGroupObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val actual: Int,
    val normal: Int,
) : LineObservation {
    override val kind: String get() = "tuplet_group"
}

data class OctaveShiftObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    val direction: String,
    val octaves: Int,
) : LineObservation {
    override val kind: String get() = "octave_shift"
}

data class LineResult(
    val systemId: String,
    val cropSha256: String,
    val modelId: String,
    val modelVersion: String?,
    val promptVersion: String,
    val clef: Clef,
    val key: KeySignature,
    val time: TimeSignature,
    val measures: List<RecognitionMeasure>,
    val uncertainties: List<Uncertainty>,
    val schemaVersion: String = RecognitionSchemaVersions.LINE_RESULT,
    val coordinateSpace: String = "line_crop_normalized",
    val observations: List<LineObservation> = emptyList(),
)

data class ViolationEvidence(val expected: Any?, val actual: Any?, val details: String?)

data class Violation(
    val id: String,
    val code: String,
    val severity: String,
    val pageIndex: Int,
    val systemId: String,
    val measure: Int?,
    val bboxInPage: BBox?,
    val message: String,
    val evidence: ViolationEvidence,
    val schemaVersion: String = RecognitionSchemaVersions.VIOLATION,
)

data class EvidenceCall(
    val attemptId: String,
    val stage: String,
    val systemId: String?,
    val cropSha256: String?,
    val modelId: String,
    val modelVersion: String?,
    val promptVersion: String,
    val promptHash: String,
    val reasoningEffort: String,
    val paramsHash: String,
    val cacheKey: String,
    val cacheHit: Boolean,
    val startedAt: String,
    val latencyMs: Long,
    val tokenIn: Int,
    val tokenOut: Int,
    val costUsd: Double?,
    val rawResponseSha256: String,
    val stopReason: String?,
    val error: String?,
)

data class StageTiming(val stage: String, val latencyMs: Long)

data class CorrectionRecord(
    val correctionId: String,
    val round: Int,
    val trigger: String,
    val eventId: String?,
    val measure: Int?,
    val bboxInPage: BBox?,
    val before: Any?,
    val after: Any?,
    val reason: String,
    val evidenceCropSha256: String?,
    val modelId: String?,
    val reasoningEffort: String?,
    val appliedAt: String,
    val revalidationPassed: Boolean,
)

data class PendingItem(
    val id: String,
    val kind: String,
    val measure: Int?,
    val bboxInPage: BBox?,
    val reason: String,
    val detail: String?,
)

data class EvidenceTotals(
    val wallMs: Long,
    val calls: Int,
    val tokenIn: Int,
    val tokenOut: Int,
    val costUsd: Double?,
)

data class RecognitionEvidence(
    val pageIndex: Int,
    val pageId: String,
    val sourceHash: String,
    val preprocessVersion: String,
    val cachePolicyVersion: String,
    val calls: List<EvidenceCall>,
    val stageTimings: List<StageTiming>,
    val violations: List<Violation>,
    val corrections: List<CorrectionRecord>,
    val pendingList: List<PendingItem>,
    val totals: EvidenceTotals,
    val resultJsonSha256: String?,
    val schemaVersion: String = RecognitionSchemaVersions.EVIDENCE,
)
