package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 休止符类型（T-0507 后处理：符号类别分类第二批）。
 *
 * 词表与 oemer==0.1.8 的 `RestType` 对齐；其中 [WHOLE_HALF] 来自 `rests.model` 的
 * `rest_whole` 类——oemer 把全休止符与二分休止符合为一类（两者形状相同，只差贴在谱线上还是
 * 挂在谱线下），所以这里也给不出确切拍数（[quarterBeats] 为 null）。
 *
 * [EIGHTH] 到 [SIXTY_FOURTH] 只在 `rests.model` 先判为八分休止符、再由
 * `rests_above8.model` 细分后给出。
 */
enum class OmrRestType(val quarterBeats: Double?) {
    /** 全休止符或二分休止符（形状相同，无法从模型区分）。 */
    WHOLE_HALF(null),
    QUARTER(1.0),
    EIGHTH(0.5),
    SIXTEENTH(0.25),
    THIRTY_SECOND(0.125),
    SIXTY_FOURTH(0.0625),

    /** 模型给了未知标签或几何上无法判定。 */
    UNKNOWN(null),
}

/**
 * `rests.model` 的 `rest_whole` 类只说明「全休止符或二分休止符」，两者形状相同，区别是
 * 贴线位置：全休止符**挂在谱线上**（块在线的下方，包围盒顶边贴近谱线），二分休止符
 * **坐在谱线上**（块在线的上方，包围盒底边贴近谱线）。
 *
 * 本枚举是几何判定结果（见 [OmrRestDetector] 的 `wholeHalfAttachmentToleranceInPitches`），
 * 不是模型输出；两者都无法贴近谱线时为 null，调用方不要把 null 当成 0 拍。
 */
enum class OmrWholeHalfRestKind {
    /** 全休止符：顶边贴近谱线，向下挂。 */
    WHOLE,

    /** 二分休止符：底边贴近谱线，向上坐。 */
    HALF,
}

/**
 * 一个检出的休止符（T-0507 后处理：符号类别分类第二批）。
 *
 * [rect] 是合并后的候选框（类别图坐标）；[sourceBlobs] 是合并进这个候选框的原始连通域。
 * [systemIndex]/[staffStep] 同 [OmrNotehead] 口径（谱表位置，顶线 0，半格单位）。
 *
 * [coarsePrediction] 是 `rests.model` 的判决；[finePrediction] 只在 `rests.model` 判为
 * `rest_8th` 后跑了 `rests_above8.model` 才非空（否则为 null）。
 *
 * [isDotted] 是「右侧附点」判定：null 表示调用方没有传入 unet 符号通道（未检查）；
 * false 表示检查过但没有附点。注意附点本身不在 [rect] 内（它在候选框右侧，由 unet
 * 的 symbols 通道确认），所以 [rect] 与 [sourceBlobs] 仍然只是休止符本体。
 *
 * [wholeHalfKind] 只在 [type] 为 [OmrRestType.WHOLE_HALF] 时可能非空，是贴线几何判定；
 * 不是模型输出。它只说明休止符本体，附点与否由 [isDotted] 单独给出。
 *
 * [quarterBeats] 把类型、全/二分与附点合成实际拍数（四分音符 = 1）：
 * 全休止符 4、二分 2、附点再 ×1.5；任一部分未知（[type] 为 WHOLE_HALF 但
 * [wholeHalfKind] 为 null，或 [isDotted] 为 null）时为 null。
 */
data class OmrRest(
    val rect: PixelRect,
    val systemIndex: Int?,
    val staffStep: Int?,
    val type: OmrRestType,
    val coarsePrediction: OmrSvmPrediction?,
    val finePrediction: OmrSvmPrediction?,
    val sourceBlobs: List<OmrBlob>,
    val isDotted: Boolean? = null,
    val wholeHalfKind: OmrWholeHalfRestKind? = null,
) {
    val systemAssigned: Boolean get() = systemIndex != null

    /** 合成后的实际拍数（四分音符 = 1）；全/二分或附点状态未知时为 null。 */
    val quarterBeats: Double?
        get() {
            val dotted = isDotted ?: return null
            val base = when (type) {
                OmrRestType.WHOLE_HALF -> when (wholeHalfKind) {
                    OmrWholeHalfRestKind.WHOLE -> 4.0
                    OmrWholeHalfRestKind.HALF -> 2.0
                    null -> return null
                }
                else -> type.quarterBeats ?: return null
            }
            return if (dotted) base * 1.5 else base
        }
}

/**
 * 休止符候选提取 + 两阶段 SVM 分类（T-0507 后处理；对应 oemer==0.1.8 的 `parse_rests`）。
 *
 * 处理流程（都在缩放后的模型页面坐标系，[layout] 与 [classMap] 必须同坐标系）：
 * 1. 从 `seg_net` 的「符干/休止符/小节线」通道取候选：
 *    - 排除 [OmrBarlineDetector] 判出的小节线；
 *    - 排除 [OmrStemDetector] 判出、且与某个符头匹配的符干（对应 oemer 的 `group_map`：
 *      把音符组的符干从通道里减掉，剩下的才是休止符）；
 *    - 只在 [StaffKind.NOTATION] 系统的内容带内取（TAB 区不参与）。
 * 2. 同一系统内按包围盒中心距离聚类（默认 1.2 个行距，并查集传递合并），把断成几块的
 *    休止符拼回一个候选框；候选框面积须大于 [minAreaRatio] × 行距²。
 * 3. 几何过滤照 oemer：高度 > [maxHeightInPitches] 行距或宽度 < [minWidthInPitches] 行距
 *    的框丢弃。
 * 4. 分类：`rests.model` 判 `rest_whole`/`rest_quarter`/`rest_8th`；判为 `rest_8th` 时
 *    再跑 `rests_above8.model` 细分为八分/十六分/三十二分/六十四分。
 * 裁剪区域取类别图该通道，并把同一系统的小节线与已匹配符头的符干包围盒涂黑
 * （见 [OmrGlyphClassifier.predict] 的 `excludeRects`）。
 *
 * 与 oemer 的已知差异：
 * - `group_map` 在 oemer 里是逐像素的音符组区域，这里用「与符头几何匹配的符干 blob」
 *   近似（同 [OmrRhythmExtractor] 的配对规则）；未匹配到符头的孤立符干仍会留在候选里，
 *   与 oemer 行为一致；
 * - oemer 的 `filter_out_of_range_bbox`（x 在 zones 内）这里用「质心在五线谱系统内容带内」
 *   代替；
 * - 合并聚类按系统行距归一化，而不是 oemer 的全局行距（变行距页面上更稳）；
 * - 附点（对应 oemer `gen_rests` 的 `has_dot`）需要额外传入 unet 的符号类别图
 *   `symbolClassMap`：在候选框右侧 `[rect.right+1, rect.right+dotSearchWidthInPitches)` 行距内、
 *   纵向取 `rect.top..rect.bottom` 统计 `SYMBOL` 像素数，`0 < 数量 < minArea` 即判为附点。
 *   不传时 `isDotted` 为 null（未检查），不会瞎猜；
 * - 全/二分休止符由贴线几何判定（oemer 不区分）：[classifyWholeHalf] 比较包围盒顶边与
 *   底边到最近谱线的距离，顶边明显更近判 WHOLE（挂在线上），底边明显更近判 HALF（坐在
 *   线上），否则 null。阈值是 `wholeHalfAttachmentToleranceInPitches` 倍行距。
 *
 * 模型由调用方提供（权重不进仓库）：`rests` 必须含 `rest_whole`/`rest_quarter`/`rest_8th`；
 * `rests_above8` 必须含 `rest_8th`/`rest_16th`/`rest_32nd`/`rest_64th`，否则构造时失败。
 */
class OmrRestDetector(
    val restsModel: OmrSvmModel,
    val restsAbove8Model: OmrSvmModel,
    val mergeDistanceInPitches: Double = 1.2,
    val minAreaRatio: Double = 0.7,
    val maxHeightInPitches: Double = 3.5,
    val minWidthInPitches: Double = 0.5,
    val stemHorizontalMarginInPitches: Double = 0.5,
    val stemVerticalToleranceInPitches: Double = 0.9,
    /** 附点搜索区（候选框右侧）的宽度上限，单位行距；照 oemer `unit_size`。 */
    val dotSearchWidthInPitches: Double = 1.0,
    /** 附点区域内 unet 符号像素数上限（行距² 的倍数）；照 oemer `unit_size² / 7`。 */
    val dotMaxAreaRatio: Double = 1.0 / 7.0,
    /** 全/二分休止符判定：贴近谱线的一侧须比另一侧至少近这么多倍行距，否则记为未知。 */
    val wholeHalfAttachmentToleranceInPitches: Double = 0.2,
    private val barlineDetector: OmrBarlineDetector = OmrBarlineDetector(),
    private val stemDetector: OmrStemDetector = OmrStemDetector(),
    private val assigner: OmrNoteAssigner = OmrNoteAssigner(),
) {
    init {
        require(mergeDistanceInPitches > 0.0) { "mergeDistanceInPitches 必须为正：$mergeDistanceInPitches" }
        require(minAreaRatio >= 0.0) { "minAreaRatio 不能为负：$minAreaRatio" }
        require(maxHeightInPitches > 0.0) { "maxHeightInPitches 必须为正：$maxHeightInPitches" }
        require(minWidthInPitches > 0.0) { "minWidthInPitches 必须为正：$minWidthInPitches" }
        require(stemHorizontalMarginInPitches >= 0.0) {
            "stemHorizontalMarginInPitches 不能为负：$stemHorizontalMarginInPitches"
        }
        require(stemVerticalToleranceInPitches >= 0.0) {
            "stemVerticalToleranceInPitches 不能为负：$stemVerticalToleranceInPitches"
        }
        require(dotSearchWidthInPitches > 0.0) {
            "dotSearchWidthInPitches 必须为正：$dotSearchWidthInPitches"
        }
        require(dotMaxAreaRatio > 0.0) { "dotMaxAreaRatio 必须为正：$dotMaxAreaRatio" }
        require(wholeHalfAttachmentToleranceInPitches >= 0.0) {
            "wholeHalfAttachmentToleranceInPitches 不能为负：$wholeHalfAttachmentToleranceInPitches"
        }
        require("rest_whole" in restsModel.classNames && "rest_quarter" in restsModel.classNames &&
            "rest_8th" in restsModel.classNames) {
            "rests 模型缺少 rest_whole/rest_quarter/rest_8th 类别：${restsModel.classNames}"
        }
        require("rest_8th" in restsAbove8Model.classNames && "rest_16th" in restsAbove8Model.classNames &&
            "rest_32nd" in restsAbove8Model.classNames && "rest_64th" in restsAbove8Model.classNames) {
            "rests_above8 模型缺少 rest_8th/rest_16th/rest_32nd/rest_64th 类别：${restsAbove8Model.classNames}"
        }
    }

    private val coarseClassifier = OmrGlyphClassifier(restsModel)
    private val fineClassifier = OmrGlyphClassifier(restsAbove8Model)

    /** 输入已定位符头（[OmrNoteAssigner] 的输出或自带系统归属的符头）。 */
    fun detect(
        seg: SegShapes,
        layout: PageLayout,
        noteheads: List<OmrNotehead>,
        classMap: OmrClassMap,
        /** unet 的符号类别图（3 通道，[OmrUnetChannel.SYMBOL] 通道用来确认休止符附点）。 */
        symbolClassMap: OmrClassMap? = null,
    ): List<OmrRest> {
        if (symbolClassMap != null) {
            require(symbolClassMap.width == classMap.width && symbolClassMap.height == classMap.height) {
                "symbolClassMap 尺寸 ${symbolClassMap.width}x${symbolClassMap.height} 与 classMap " +
                    "${classMap.width}x${classMap.height} 不一致"
            }
            require(symbolClassMap.channels > OmrUnetChannel.SYMBOL) {
                "symbolClassMap 至少需要 ${OmrUnetChannel.SYMBOL + 1} 个通道：${symbolClassMap.channels}"
            }
        }
        val barlines = barlineDetector.detect(seg, layout)
        val stems = stemDetector.detect(seg, layout)
        val systemsByIndex = layout.systems.associateBy { it.index }
        val placedNotes = noteheads.filter { it.systemIndex != null && it.staffStep != null }

        val attachedStemIds = HashSet<Int>()
        for (stem in stems) {
            if (stemAttachesToNotehead(stem, placedNotes, systemsByIndex)) attachedStemIds.add(stem.blob.id)
        }
        val barlineIds = barlines.map { it.blob.id }.toSet()
        val excludedIds = barlineIds + attachedStemIds

        val result = ArrayList<OmrRest>()
        for (system in layout.notationSystems()) {
            val pitch = system.linePitchPx
            require(pitch > 0.0) { "系统 #${system.index} 的行距必须为正：$pitch" }
            val band = system.band
            val candidates = seg.stemsRestsBarlines.filter { blob ->
                blob.id !in excludedIds && blob.centroidY >= band.top && blob.centroidY < band.bottom
            }
            if (candidates.isEmpty()) continue

            val excludeRects = ArrayList<PixelRect>()
            for (b in seg.stemsRestsBarlines) {
                if (b.id in excludedIds && b.centroidY >= band.top && b.centroidY < band.bottom) {
                    excludeRects += b.rect
                }
            }

            val clusters = clusterCandidates(candidates, pitch * mergeDistanceInPitches)
            for (cluster in clusters) {
                val rect = unionRect(cluster)
                val width = rect.width.toDouble()
                val height = rect.height.toDouble()
                if (width * height <= minAreaRatio * pitch * pitch) continue
                if (height > maxHeightInPitches * pitch) continue
                if (width < minWidthInPitches * pitch) continue

                val coarse = coarseClassifier.predict(
                    classMap = classMap,
                    rect = rect,
                    channel = OmrSegChannel.STEM_REST_BARLINE,
                    excludeRects = excludeRects,
                )
                val fine = if (coarse.label == "rest_8th") {
                    fineClassifier.predict(
                        classMap = classMap,
                        rect = rect,
                        channel = OmrSegChannel.STEM_REST_BARLINE,
                        excludeRects = excludeRects,
                    )
                } else {
                    null
                }
                val type = when (coarse.label) {
                    "rest_whole" -> OmrRestType.WHOLE_HALF
                    "rest_quarter" -> OmrRestType.QUARTER
                    "rest_8th" -> if (fine != null) mapAbove8(fine.label) else OmrRestType.UNKNOWN
                    else -> OmrRestType.UNKNOWN
                }
                val dotted = symbolClassMap?.let { detectDot(it, rect, pitch) }
                val wholeHalf = if (type == OmrRestType.WHOLE_HALF) classifyWholeHalf(rect, system) else null
                val centroidY = (rect.top + rect.bottom) / 2.0
                val systemAssigned = locateNotationSystem(centroidY, layout.notationSystems())
                result += OmrRest(
                    rect = rect,
                    systemIndex = systemAssigned?.index,
                    staffStep = systemAssigned?.let { staffStepAt(centroidY, it) },
                    type = type,
                    coarsePrediction = coarse,
                    finePrediction = fine,
                    sourceBlobs = cluster.sortedBy { it.id },
                    isDotted = dotted,
                    wholeHalfKind = wholeHalf,
                )
            }
        }
        return result.sortedWith(
            compareBy({ it.systemIndex ?: Int.MAX_VALUE }, { it.rect.top }, { it.rect.left }),
        )
    }

    /** 便捷重载：直接传原始符头 blob，内部先做 [OmrNoteAssigner] 归属。 */
    fun detectBlobs(
        seg: SegShapes,
        layout: PageLayout,
        noteheads: List<OmrBlob>,
        classMap: OmrClassMap,
        symbolClassMap: OmrClassMap? = null,
    ): List<OmrRest> = detect(seg, layout, assigner.assign(noteheads, layout), classMap, symbolClassMap)

    private fun stemAttachesToNotehead(
        stem: OmrStem,
        placedNotes: List<OmrNotehead>,
        systemsByIndex: Map<Int, StaffSystem>,
    ): Boolean {
        val system = systemsByIndex[stem.systemIndex] ?: return false
        if (system.kind != StaffKind.NOTATION || system.linePitchPx <= 0.0) return false
        val pitch = system.linePitchPx
        val margin = stemHorizontalMarginInPitches * pitch
        val verticalTolerance = stemVerticalToleranceInPitches * pitch
        val rect = stem.blob.rect
        for (note in placedNotes) {
            if (note.systemIndex != stem.systemIndex) continue
            val nb = note.blob
            if (rect.top > nb.centroidY + verticalTolerance) continue
            if (rect.bottom < nb.centroidY - verticalTolerance) continue
            if (rect.left > nb.rect.right + margin) continue
            if (rect.right < nb.rect.left - margin) continue
            return true
        }
        return false
    }

    private fun clusterCandidates(candidates: List<OmrBlob>, distance: Double): List<List<OmrBlob>> {
        val n = candidates.size
        if (n == 1) return listOf(candidates)
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var cur = x
            while (parent[cur] != cur) {
                val next = parent[cur]
                parent[cur] = root
                cur = next
            }
            return root
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }
        val maxDistanceSquared = distance * distance
        for (i in 0 until n) {
            val a = candidates[i]
            for (j in i + 1 until n) {
                val b = candidates[j]
                val dx = a.centroidX - b.centroidX
                val dy = a.centroidY - b.centroidY
                if (dx * dx + dy * dy <= maxDistanceSquared) union(i, j)
            }
        }
        val grouped = LinkedHashMap<Int, MutableList<OmrBlob>>()
        for (i in 0 until n) {
            grouped.getOrPut(find(i)) { ArrayList() }.add(candidates[i])
        }
        return grouped.values.toList()
    }

    private fun unionRect(blobs: List<OmrBlob>): PixelRect {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (blob in blobs) {
            val rect = blob.rect
            if (rect.left < left) left = rect.left
            if (rect.top < top) top = rect.top
            if (rect.right > right) right = rect.right
            if (rect.bottom > bottom) bottom = rect.bottom
        }
        return PixelRect(left, top, right, bottom)
    }

    /**
     * 附点判定：照 oemer `gen_rests` 在 unet 符号通道上统计候选框右侧区域的像素数。
     * 区域 x 从 `rect.right + 1` 起、宽 [dotSearchWidthInPitches] 行距（右边界不包含），
     * y 与候选框同高；像素数须大于 0 且小于 `行距² × dotMaxAreaRatio`。
     * 返回 false 表示检查过且没有附点（含区域越界）。
     */
    private fun detectDot(symbolClassMap: OmrClassMap, rect: PixelRect, pitch: Double): Boolean {
        val startX = rect.right + 1
        val endX = minOf(rect.right + (pitch * dotSearchWidthInPitches).roundToInt(), symbolClassMap.width - 1)
        if (startX >= endX) return false
        val top = rect.top.coerceAtLeast(0)
        val bottom = rect.bottom.coerceAtMost(symbolClassMap.height)
        if (top >= bottom) return false
        var count = 0
        for (y in top until bottom) {
            for (x in startX until endX) {
                if (symbolClassMap.classAt(x, y) == OmrUnetChannel.SYMBOL) count++
            }
        }
        return count > 0 && count < pitch * pitch * dotMaxAreaRatio
    }

    /**
     * 全/二分休止符的贴线几何判定：全休止符挂在线上（顶边近线），二分休止符坐在线上
     * （底边近线）。比较 [rect] 顶边、底边到最近谱线的距离，配合容差避免低分辨率下硬猜。
     */
    private fun classifyWholeHalf(rect: PixelRect, system: StaffSystem): OmrWholeHalfRestKind? {
        if (system.lines.size < 2 || system.linePitchPx <= 0.0) return null
        val topGap = system.lines.minOf { abs(it.y - rect.top) }
        val bottomGap = system.lines.minOf { abs(it.y - rect.bottom) }
        val tolerance = system.linePitchPx * wholeHalfAttachmentToleranceInPitches
        return when {
            topGap + tolerance < bottomGap -> OmrWholeHalfRestKind.WHOLE
            bottomGap + tolerance < topGap -> OmrWholeHalfRestKind.HALF
            else -> null
        }
    }

    private fun mapAbove8(label: String): OmrRestType = when (label) {
        "rest_8th" -> OmrRestType.EIGHTH
        "rest_16th" -> OmrRestType.SIXTEENTH
        "rest_32nd" -> OmrRestType.THIRTY_SECOND
        "rest_64th" -> OmrRestType.SIXTY_FOURTH
        else -> OmrRestType.UNKNOWN
    }
}
