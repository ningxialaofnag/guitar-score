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
data class Tie(val start: Boolean, val stop: Boolean, val direction: String? = null)
data class Slur(val start: Boolean, val stop: Boolean, val kind: String?, val direction: String? = null)
data class Tuplet(val actual: Int, val normal: Int, val bracket: Boolean? = null)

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
    /**
     * Printed slash of a grace note (RFC-2026-012): true=slashed, false=not
     * slashed, null=unknown/not applicable.  Non-grace events must keep null.
     */
    val graceSlash: Boolean? = null,
    /**
     * Printed dynamic marking attached to this event (RFC-2026-013): one of
     * p/pp/ppp/mp/mf/f/ff/fff, or null when no dynamic is proven.
     */
    val dynamic: String? = null,
    /**
     * Printed articulations on this event (RFC-2026-016): optional MusicXML
     * <notations><articulations> element names (tenuto/staccato/accent/
     * strong-accent/marcato/staccatissimo).  Null/omitted means no evidence was
     * supplied (old 1.1 payloads); the current pixel producer emits only
     * ["tenuto"]; RFC-2026-020 adds "accent" for printed accents.  This
     * reuses the frozen Score Event.articulations carrier.
     */
    val articulations: List<String>? = null,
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

/**
 * Printed metronome tempo (RFC-2026-018): optional per measure on the
 * published LineResult 1.1. [bpm] is the printed per-minute count for the
 * printed [beatUnit] (e.g. quarter=60); [qualifier] is a short printed Latin
 * words qualifier (e.g. "Moderate") or null.  Absent means no supported
 * metronome evidence for that measure; it is not a claim that none is printed.
 */
data class RecognitionTempo(
    val id: String,
    val bpm: Double,
    val beatUnit: String,
    val qualifier: String?,
    val bbox: BBox,
    val confidence: Double,
)

/**
 * Printed crescendo/diminuendo hairpin (RFC-2026-019): optional top-level
 * list on the published LineResult 1.1.  [fromMeasureIndex]/[toMeasureIndex]
 * index this line's `measures` array; [fromX]/[toX] are the printed span ends
 * in line_crop_normalized x.  Absent/empty means no supported hairpin
 * evidence, not that none is printed.  Only complete wedges are emitted.
 */
data class RecognitionHairpin(
    val id: String,
    val kind: String,
    val fromMeasureIndex: Int,
    val toMeasureIndex: Int,
    val fromX: Double,
    val toX: Double,
    val bbox: BBox,
    val confidence: Double,
)

/**
 * Printed guitar technique text with its dashed continuation (RFC-2026-023):
 * optional top-level list on the published LineResult 1.1.  [text] is the
 * exact printed token (e.g. "P.M."); [fromMeasureIndex]/[toMeasureIndex]
 * index this line's `measures` array; [fromX]/[toX] are the printed span
 * ends (text left edge to end tick) in line_crop_normalized x.  Absent/empty
 * means no supported technique-text evidence, not that none is printed.
 */
data class RecognitionTechniqueText(
    val id: String,
    val text: String,
    val fromMeasureIndex: Int,
    val toMeasureIndex: Int,
    val fromX: Double,
    val toX: Double,
    val bbox: BBox,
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
    /** RFC-2026-018 optional printed metronome mark; null/absent for old payloads. */
    val tempo: RecognitionTempo? = null,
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

/**
 * RFC-2026-015：一条印刷的短实直滑音/滑奏线（纯印刷事实，不声明弦/品或某种
 * 吉他演奏技法，也不是连音弧）。`attachment=complete` 时 [eventIds] 按左右顺序
 * 给出两个端点音符；`start`/`stop` 是跨系统同一条线的开口片段，只给出本行内
 * 附着的那个端点音符，必须由页面级证据配对（未配对不算一条独立标记）。
 */
data class GlissandoObservation(
    override val id: String,
    override val bbox: BBox,
    override val confidence: Double,
    override val eventIds: List<String>,
    /** ascending = 右端在页面上更高；descending = 右端更低。 */
    val direction: String,
    /** complete / start / stop */
    val attachment: String,
    /** 源裁图像素中的拟合斜率（dy/dx，向下为正），仅作跨系统配对证据。 */
    val slope: Double,
) : LineObservation {
    override val kind: String get() = "glissando"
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
    /** RFC-2026-019 optional printed crescendo/diminuendo hairpins (1.1 only). */
    val hairpins: List<RecognitionHairpin> = emptyList(),
    /** RFC-2026-023 optional printed technique text + dashed span (1.1 only). */
    val techniqueTexts: List<RecognitionTechniqueText> = emptyList(),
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
