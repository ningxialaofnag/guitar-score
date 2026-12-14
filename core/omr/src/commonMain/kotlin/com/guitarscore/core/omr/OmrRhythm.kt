package com.guitarscore.core.omr

import kotlin.math.abs

/**
 * 符头实心/空心（T-0507 后处理：节奏层第一批）。
 *
 * 五线谱的时值由「符头空心/实心 + 有没有符干 + 符尾/符杠」共同决定：实心带符干是四分音符，
 * 空心带符干是二分，空心不带符干是全音符。这三个信号里符头填充方式是最基础的一个。
 */
enum class OmrNoteheadFill {
    /** 实心符头（四分及更短）。 */
    SOLID,

    /** 空心符头（全音符 / 二分音符）。 */
    HOLLOW,

    /** 证据不足（填充率在两条阈值之间，且没有检测到中空）。 */
    AMBIGUOUS,
}

/**
 * 由连通域几何判定符头实心/空心。
 *
 * 两个信号（顺序即优先级）：
 * 1. **中空面积**（[OmrBlob.enclosedHoleArea]）：被符头像素完全围住、不与包围盒外部连通的
 *    非本域像素。空心符头的中空部分会被完整围住，实心符头没有洞——这是最直接的判据，
 *    即使空心符头笔画很厚、填充率不低也能判对。
 * 2. **填充率**（[OmrBlob.fillRatio] = 域像素 / 包围盒面积）：没有中空时退回形态阈值：
 *    ≥ [solidMinFillRatio] 判实心，≤ [hollowMaxFillRatio] 判空心，之间判 [OmrNoteheadFill.AMBIGUOUS]。
 *
 * 阈值默认值只是几何初值（实心椭圆填充率约 0.6–0.8，粗笔画空心约 0.4–0.55），
 * **尚未在真实模型输出上标定**；接真实 seg_net 输出后应按样本校准并在文档记录。
 */
class OmrNoteheadFillClassifier(
    val solidMinFillRatio: Double = 0.62,
    val hollowMaxFillRatio: Double = 0.50,
    val holeMinFraction: Double = 0.08,
    val holeMinPixels: Int = 3,
) {
    init {
        require(solidMinFillRatio in 0.0..1.0) { "solidMinFillRatio 须在 [0, 1]：$solidMinFillRatio" }
        require(hollowMaxFillRatio in 0.0..1.0) { "hollowMaxFillRatio 须在 [0, 1]：$hollowMaxFillRatio" }
        require(hollowMaxFillRatio <= solidMinFillRatio) {
            "hollowMaxFillRatio 不能大于 solidMinFillRatio：$hollowMaxFillRatio / $solidMinFillRatio"
        }
        require(holeMinFraction in 0.0..1.0) { "holeMinFraction 须在 [0, 1]：$holeMinFraction" }
        require(holeMinPixels >= 1) { "holeMinPixels 至少 1：$holeMinPixels" }
    }

    fun classify(blob: OmrBlob): OmrNoteheadFill {
        val hole = blob.enclosedHoleArea
        if (hole >= holeMinPixels && hole >= holeMinFraction * blob.area) return OmrNoteheadFill.HOLLOW
        val fill = blob.fillRatio
        return when {
            fill >= solidMinFillRatio -> OmrNoteheadFill.SOLID
            fill <= hollowMaxFillRatio -> OmrNoteheadFill.HOLLOW
            else -> OmrNoteheadFill.AMBIGUOUS
        }
    }
}

/** 符干方向：符干从符头向上伸为 [UP]，向下伸为 [DOWN]。 */
enum class OmrStemDirection { UP, DOWN }

/**
 * 一个检出的符干候选（T-0507 后处理：节奏层）。
 *
 * [compound] 为 true 表示该连通域宽于纯符干：符尾（旗）或符杠与符干在 seg_net 的
 * 「符干/休止符/小节线」通道里同属一类且相连，会合并进同一个连通域。本轮只做到
 * 「检出复合符干 → 八分及更短」，**还不能数符尾/符杠层数**（八分、十六分、三十二分暂不区分）。
 */
data class OmrStem(
    val blob: OmrBlob,
    val systemIndex: Int,
    val compound: Boolean,
) {
    val topY: Double get() = blob.rect.top.toDouble()
    val bottomY: Double get() = blob.rect.bottom.toDouble()
    /** 符干竖向中点，用于和符头质心比较方向。 */
    val midY: Double get() = (topY + bottomY) / 2.0
}

/**
 * 从 seg_net 的「符干 / 休止符 / 小节线」通道挑符干候选。
 *
 * 判定（都在系统 [StaffSystem.linePitchPx] 上归一化）：
 * - 排除 [OmrBarlineDetector] 判出的小节线（否则同样细长的竖线会被当成符干）；
 * - 质心落在 [StaffKind.NOTATION] 系统内容带内（TAB/UNKNOWN 不参与，休止符留给后续分类器）；
 * - 高度 ≥ [minHeightInPitches] 个行距——真实符干长 3.5 行距，十分短的候选是噪点或休止符；
 * - 宽度 ≤ [maxWidthInPitches] 个行距——符尾/符杠与大宽度的**带杠组**连成一片，
 *   超过上限的宽块（例如连接多根符干的符杠）这轮不认作单个符干（见文档「仍未做」）；
 * - 高度 ≥ 2 × 宽度，确保是竖长条而不是扁的休止符块。
 *
 * 宽度大于 [plainMaxWidthInPitches] 且通过上限的候选标为 [OmrStem.compound]：
 * 它很可能是「符干 + 符尾（或连着一段符杠）」。结果按原 blob 顺序返回。
 */
class OmrStemDetector(
    val minHeightInPitches: Double = 2.0,
    val maxWidthInPitches: Double = 1.6,
    val plainMaxWidthInPitches: Double = 0.65,
    val barlineDetector: OmrBarlineDetector = OmrBarlineDetector(),
) {
    init {
        require(minHeightInPitches > 0.0) { "minHeightInPitches 必须为正：$minHeightInPitches" }
        require(maxWidthInPitches > 0.0) { "maxWidthInPitches 必须为正：$maxWidthInPitches" }
        require(plainMaxWidthInPitches > 0.0) { "plainMaxWidthInPitches 必须为正：$plainMaxWidthInPitches" }
        require(plainMaxWidthInPitches < maxWidthInPitches) {
            "plainMaxWidthInPitches 必须小于 maxWidthInPitches：$plainMaxWidthInPitches / $maxWidthInPitches"
        }
    }

    fun detect(seg: SegShapes, layout: PageLayout): List<OmrStem> {
        val barlineIds = barlineDetector.detect(seg, layout).map { it.blob.id }.toSet()
        val result = ArrayList<OmrStem>()
        for (system in layout.notationSystems()) {
            val pitch = system.linePitchPx
            require(pitch > 0.0) { "系统 #${system.index} 的行距必须为正：$pitch" }
            for (blob in seg.stemsRestsBarlines) {
                if (blob.id in barlineIds) continue
                if (blob.centroidY < system.band.top || blob.centroidY >= system.band.bottom) continue
                if (blob.height < minHeightInPitches * pitch) continue
                if (blob.width > maxWidthInPitches * pitch) continue
                if (blob.height < 2.0 * blob.width) continue
                result += OmrStem(
                    blob = blob,
                    systemIndex = system.index,
                    compound = blob.width > plainMaxWidthInPitches * pitch,
                )
            }
        }
        return result
    }
}

/**
 * 一个符头候选的节奏读数（T-0507 后处理：节奏层）。
 *
 * [value] 的口径：
 * - 空心 + 无符干 → [OmrNoteValue.WHOLE]；
 * - 空心 + 有符干 → [OmrNoteValue.HALF]（空心头上的符尾极少见，`compound` 不改变二分判定）；
 * - 实心 + 纯符干 → [OmrNoteValue.QUARTER]；
 * - 实心 + 复合符干（带符尾或连着符杠）→ [OmrNoteValue.EIGHTH_OR_SHORTER]（暂不区分八分/十六分/更短）；
 * - 实心 + 无符干 → [OmrNoteValue.UNKNOWN]（正常谱面不该出现；多半是符干没检出）；
 * - 填充率落在灰区（[OmrNoteheadFill.AMBIGUOUS]）→ [OmrNoteValue.UNKNOWN]；
 * - 符头不在任何五线谱系统内 → [OmrNoteValue.UNKNOWN]（TAB 区/页边）。
 *
 * [direction] 只在匹配到符干时有值：符干竖向中点高于符头质心判 [OmrStemDirection.UP]，
 * 否则 [OmrStemDirection.DOWN]。
 */
data class OmrNoteRhythm(
    val notehead: OmrNotehead,
    val fill: OmrNoteheadFill,
    val stem: OmrStem?,
    val direction: OmrStemDirection?,
    val value: OmrNoteValue,
)

/**
 * 音符时值（只列本轮能可靠给出的档位）。
 *
 * [quarterBeats] 以四分音符为 1 的拍数；[EIGHTH_OR_SHORTER] 与 [UNKNOWN] 无法给出确切拍数，
 * 因此为 null（**不要**把它当 0 去参与小节时长合计）。
 */
enum class OmrNoteValue(val quarterBeats: Double?) {
    WHOLE(4.0),
    HALF(2.0),
    QUARTER(1.0),
    EIGHTH_OR_SHORTER(null),
    UNKNOWN(null),
}

/**
 * 把「已定位符头 + seg 连通域」配成带时值的节奏读数（T-0507 后处理：节奏层）。
 *
 * 步骤：符头实心/空心分类（[OmrNoteheadFillClassifier]）→ 检出符干
 * （[OmrStemDetector]）→ 把符干配到符头并定时值。
 *
 * 符干配对规则（同一个五线谱系统内）：
 * - 竖向：符干包围盒必须在符头质心上下 [stemVerticalToleranceInPitches] 个行距内覆盖质心高度
 *   （符干从符头侧边出发，穿过符头中心高度）；
 * - 横向：符干 x 区间必须与符头包围盒左右各外扩 [stemHorizontalMarginInPitches] 个行距后的
 *   区间相交（符干贴在符头左/右侧）；多个候选时取质心 x 最近的一根，因此上下声部共用符头
 *   附近的另一根符干会按距离区分；
 * - 和弦（多个符头共用一根符干）允许：同一根符干可以匹配多个符头。
 *
 * 一根符干可配多个符头，不消耗候选；[extract] 的返回与输入符头**同顺序、同数量**，
 * 未定位的符头原样保留（`stem/direction` 为 null、`value` 为 UNKNOWN）。
 */
class OmrRhythmExtractor(
    val fillClassifier: OmrNoteheadFillClassifier = OmrNoteheadFillClassifier(),
    val stemDetector: OmrStemDetector = OmrStemDetector(),
    val stemHorizontalMarginInPitches: Double = 0.5,
    val stemVerticalToleranceInPitches: Double = 0.9,
    private val noteAssigner: OmrNoteAssigner = OmrNoteAssigner(),
) {
    init {
        require(stemHorizontalMarginInPitches >= 0.0) {
            "stemHorizontalMarginInPitches 不能为负：$stemHorizontalMarginInPitches"
        }
        require(stemVerticalToleranceInPitches >= 0.0) {
            "stemVerticalToleranceInPitches 不能为负：$stemVerticalToleranceInPitches"
        }
    }

    /** 输入已定位符头（[OmrNoteAssigner] 的输出或自带系统归属的符头）。 */
    fun extract(
        layout: PageLayout,
        noteheads: List<OmrNotehead>,
        seg: SegShapes,
    ): List<OmrNoteRhythm> {
        val stemsBySystem = stemDetector.detect(seg, layout).groupBy { it.systemIndex }
        val systemsByIndex = layout.systems.associateBy { it.index }
        return noteheads.map { notehead ->
            val fill = fillClassifier.classify(notehead.blob)
            val systemIndex = notehead.systemIndex
            val stem = if (systemIndex == null || notehead.staffStep == null) {
                null
            } else {
                val system = systemsByIndex[systemIndex]
                if (system == null || system.kind != StaffKind.NOTATION || system.linePitchPx <= 0.0) {
                    null
                } else {
                    matchStem(
                        notehead = notehead,
                        stems = stemsBySystem[systemIndex].orEmpty(),
                        pitch = system.linePitchPx,
                    )
                }
            }
            val direction = stem?.let { s ->
                if (s.midY < notehead.centroidY) OmrStemDirection.UP else OmrStemDirection.DOWN
            }
            val located = systemIndex != null && notehead.staffStep != null
            val value = when {
                !located -> OmrNoteValue.UNKNOWN
                fill == OmrNoteheadFill.AMBIGUOUS -> OmrNoteValue.UNKNOWN
                fill == OmrNoteheadFill.HOLLOW ->
                    if (stem == null) OmrNoteValue.WHOLE else OmrNoteValue.HALF
                else -> when {
                    stem == null -> OmrNoteValue.UNKNOWN
                    stem.compound -> OmrNoteValue.EIGHTH_OR_SHORTER
                    else -> OmrNoteValue.QUARTER
                }
            }
            OmrNoteRhythm(
                notehead = notehead,
                fill = fill,
                stem = stem,
                direction = direction,
                value = value,
            )
        }
    }

    /** 便捷重载：直接传原始符头 blob，内部先做 [OmrNoteAssigner] 归属。 */
    fun extractBlobs(
        layout: PageLayout,
        noteheads: List<OmrBlob>,
        seg: SegShapes,
    ): List<OmrNoteRhythm> = extract(layout, noteAssigner.assign(noteheads, layout), seg)

    private fun matchStem(notehead: OmrNotehead, stems: List<OmrStem>, pitch: Double): OmrStem? {
        if (stems.isEmpty()) return null
        val blob = notehead.blob
        val cy = blob.centroidY
        val verticalTolerance = stemVerticalToleranceInPitches * pitch
        val margin = stemHorizontalMarginInPitches * pitch
        val allowedLeft = blob.rect.left - margin
        val allowedRight = blob.rect.right + margin
        var best: OmrStem? = null
        var bestDistance = Double.MAX_VALUE
        for (stem in stems) {
            val rect = stem.blob.rect
            if (rect.top > cy + verticalTolerance) continue
            if (rect.bottom < cy - verticalTolerance) continue
            if (rect.left > allowedRight) continue
            if (rect.right < allowedLeft) continue
            val distance = abs(stem.blob.centroidX - blob.centroidX)
            if (distance < bestDistance) {
                bestDistance = distance
                best = stem
            }
        }
        return best
    }
}
