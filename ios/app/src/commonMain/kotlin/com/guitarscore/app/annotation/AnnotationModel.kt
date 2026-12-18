package com.guitarscore.app.annotation

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 手写笔批注的数据模型（T-0403）。
 *
 * 契约硬约束（Renderer.md §4 / 架构 §L7）：
 * - 批注**不存屏幕绝对坐标**，存「元素标识 + 相对偏移」；
 * - 覆盖层与渲染层使用同一套逻辑坐标（`event_x` + `y_baseline`）；
 * - 逻辑 ↔ 设备变换只来自渲染层回传的 [Transform]，覆盖层不得自行推算。
 *
 * 这里的「元素」取排版结果里的 [Glyph]：`system_index`（全局行号）+ `glyph_id`
 * （`s{system}-g{index}`，同输入同排版逐项相等）。`glyph_kind` 与 `glyph_event_index`
 * 作为布局规则升级后的回退匹配依据：万一 `glyph_id` 因避让丢弃而移位，还能按
 * 「同一事件、同一类字形」找回锚点；再找不到就判定为失锚（不画、不猜）。
 */
data class AnnotationOffset(val dx: Double, val dy: Double)

data class LogicalPoint(val x: Double, val y: Double)

/** 设备（画布）坐标点：只用于覆盖层这一次绘制，不落盘。 */
data class DevicePoint(val x: Double, val y: Double)

data class AnnotationAnchor(
    val pageIndex: Int,
    val systemIndex: Int,
    val glyphId: String,
    val glyphKind: String,
    val glyphEventIndex: Int?,
)

data class AnnotationStroke(
    val id: Long,
    val anchor: AnnotationAnchor,
    /** 相对锚点字形包围盒左上角的偏移，逻辑像素。 */
    val points: List<AnnotationOffset>,
    val colorArgb: Long = DEFAULT_INK,
    /** 笔宽，逻辑像素（随缩放一起变换，不能存屏幕像素）。 */
    val widthLogical: Double = DEFAULT_WIDTH,
) {
    companion object {
        /** 默认墨色：与外壳强调色一致的深棕；ARGB Long。 */
        const val DEFAULT_INK: Long = 0xFF7A5C3EL
        const val DEFAULT_WIDTH: Double = 2.6

        /**
         * 构造一条「以锚点逻辑位置为中心」的笔画（测试与演示用）。`points` 是相对锚点的
         * 偏移，直接成为 [AnnotationStroke.points]。
         */
        fun around(
            id: Long,
            anchor: AnnotationAnchor,
            points: List<AnnotationOffset>,
            colorArgb: Long = DEFAULT_INK,
            widthLogical: Double = DEFAULT_WIDTH,
        ): AnnotationStroke = AnnotationStroke(id, anchor, points, colorArgb, widthLogical)
    }
}

data class AnnotationDocument(
    val scoreId: String,
    val strokes: List<AnnotationStroke> = emptyList(),
) {
    /** 当前页的笔画（按创建顺序）。 */
    fun strokesOnPage(pageIndex: Int): List<AnnotationStroke> =
        strokes.filter { it.anchor.pageIndex == pageIndex }

    fun nextStrokeId(): Long = (strokes.maxOfOrNull { it.id } ?: 0L) + 1L
}

/** 逻辑坐标 ↔ 设备坐标。只接受渲染层 [Transform]，内部不做任何比例猜测。 */
object AnnotationCoordinates {

    fun toLogical(xform: Transform, deviceX: Double, deviceY: Double): LogicalPoint {
        require(xform.scale_x != 0.0 && xform.scale_y != 0.0) {
            "Transform 缩放为 0，无法把设备坐标换回逻辑坐标"
        }
        return LogicalPoint(
            x = (deviceX - xform.translate_x) / xform.scale_x,
            y = (deviceY - xform.translate_y) / xform.scale_y,
        )
    }

    fun toDevice(xform: Transform, logical: LogicalPoint): LogicalPoint = LogicalPoint(
        x = logical.x * xform.scale_x + xform.translate_x,
        y = logical.y * xform.scale_y + xform.translate_y,
    )
}

/** 一次落笔锚定到哪个字形、落在字形左上角哪个偏移。 */
data class AnchoredOffset(
    val anchor: AnnotationAnchor,
    val offset: AnnotationOffset,
    val glyphX: Double,
    val glyphY: Double,
)

/** 字形 ↔ 逻辑坐标的锚定与解析。 */
object AnnotationAnchors {

    /**
     * 在指定页里找离逻辑点最近的字形。
     *
     * 选择次序（全部确定性）：
     * 1. 点到字形包围盒的欧氏距离平方最小；
     * 2. 同距时按锚点优先级：`notehead`（音符本体）> `rest` > 其它关联线性事件的
     *    字形 > 非事件字形（谱线/小节线）。符头中心同时落在穿过它的加线（它也带
     *    `event_linear_index`）包围盒里时，锚到符头而不是更小的加线盒；
     * 3. 同一优先级再优先较小面积的字形；
     * 4. 最后按 `glyph_id` 字典序，取第一个。
     */
    fun nearest(layout: LayoutResult, pageIndex: Int, point: LogicalPoint): AnchoredOffset? {
        val page = layout.pages.getOrNull(pageIndex) ?: return null
        var bestSystem: Int = -1
        var bestGlyph: Glyph? = null
        var bestDistance = Double.POSITIVE_INFINITY
        var bestArea = Double.POSITIVE_INFINITY
        var bestRank = Int.MAX_VALUE
        for (system in page.systems) {
            for (glyph in system.glyphs) {
                val cx = glyph.x
                val cy = glyph.y
                val right = glyph.x + glyph.width
                val bottom = glyph.y + glyph.height
                val ox = max(max(cx - point.x, 0.0), point.x - right)
                val oy = max(max(cy - point.y, 0.0), point.y - bottom)
                val distance = ox * ox + oy * oy
                val area = max(glyph.width, 0.0) * max(glyph.height, 0.0)
                val rank = anchorRank(glyph)
                val better = when {
                    distance < bestDistance - 1e-12 -> true
                    abs(distance - bestDistance) <= 1e-12 -> {
                        when {
                            rank < bestRank -> true
                            rank > bestRank -> false
                            area < bestArea - 1e-12 -> true
                            abs(area - bestArea) <= 1e-12 ->
                                bestGlyph == null || glyph.glyph_id < bestGlyph.glyph_id
                            else -> false
                        }
                    }
                    else -> false
                }
                if (better) {
                    bestDistance = distance
                    bestArea = area
                    bestRank = rank
                    bestSystem = system.system_index
                    bestGlyph = glyph
                }
            }
        }
        val glyph = bestGlyph ?: return null
        return AnchoredOffset(
            anchor = AnnotationAnchor(
                pageIndex = pageIndex,
                systemIndex = bestSystem,
                glyphId = glyph.glyph_id,
                glyphKind = glyph.kind,
                glyphEventIndex = glyph.event_linear_index,
            ),
            offset = AnnotationOffset(point.x - glyph.x, point.y - glyph.y),
            glyphX = glyph.x,
            glyphY = glyph.y,
        )
    }

    /** 同距时的锚点优先级：越小越优先（见 [nearest] 第 2 条）。 */
    private fun anchorRank(glyph: Glyph): Int = when {
        glyph.kind == "notehead" -> 0
        glyph.kind == "rest" -> 1
        glyph.event_linear_index != null -> 2
        else -> 3
    }

    /**
     * 在当前排版里把锚点解析回字形。
     *
     * 1. 优先按 `glyph_id` + `glyph_kind` 精确命中（同输入同排版下必然命中）；
     * 2. 否则若锚点带事件序号，按「同事件 + 同 kind」找回（布局规则调整导致 id 移位时）；
     * 3. 都没有返回 null——调用方跳过绘制并计数失锚，不猜位置。
     */
    fun resolve(layout: LayoutResult, anchor: AnnotationAnchor): Glyph? {
        if (anchor.systemIndex !in 0 until layout.system_count) return null
        val system = runCatching { layout.system(anchor.systemIndex) }.getOrNull() ?: return null
        if (system.page_index != anchor.pageIndex) return null
        val exact = system.glyphs.firstOrNull {
            it.glyph_id == anchor.glyphId && it.kind == anchor.glyphKind
        }
        if (exact != null) return exact
        val event = anchor.glyphEventIndex ?: return null
        return system.glyphs.firstOrNull {
            it.kind == anchor.glyphKind && it.event_linear_index == event
        }
    }

    /** 一条笔画在当前排版下的逻辑坐标点；锚点丢失返回 null。 */
    fun logicalPoints(layout: LayoutResult, stroke: AnnotationStroke): List<LogicalPoint>? {
        val glyph = resolve(layout, stroke.anchor) ?: return null
        return stroke.points.map { LogicalPoint(glyph.x + it.dx, glyph.y + it.dy) }
    }

    /** 当前排版下能解析到锚点的笔画数 / 失锚数（诊断用）。 */
    fun countAnchorable(layout: LayoutResult, strokes: List<AnnotationStroke>): Pair<Int, Int> {
        var ok = 0
        var lost = 0
        for (stroke in strokes) {
            if (resolve(layout, stroke.anchor) != null) ok += 1 else lost += 1
        }
        return ok to lost
    }
}

/**
 * 一次笔画采集：把设备坐标（指针事件）经渲染层 [Transform] 逆变换成逻辑坐标，
 * 找锚点并累积相对偏移。交付的是与屏幕无关的 [AnnotationStroke]。
 *
 * 该对象只做纯计算，不碰 UI、不碰平台：单元测试可在 jvm 上逐条验证，Compose 覆盖层
 * 只负责把指针事件原样喂进来。
 */
class AnnotationStrokeBuilder(
    private val layout: LayoutResult,
    private val pageIndex: Int,
    private val strokeId: Long,
    private val colorArgb: Long = AnnotationStroke.DEFAULT_INK,
    private val widthLogical: Double = AnnotationStroke.DEFAULT_WIDTH,
    /** 相邻两点最小逻辑距离，小于它视为同一点（抖动过滤，默认 0.35 逻辑像素）。 */
    private val minStep: Double = 0.35,
) {
    private var anchor: AnnotationAnchor? = null
    private val offsets = ArrayList<AnnotationOffset>()

    val isActive: Boolean get() = anchor != null
    val pointCount: Int get() = offsets.size

    /** 落笔：设备坐标 → 逻辑坐标 → 最近字形锚定。没有字形（空页）返回 false。 */
    fun begin(deviceX: Double, deviceY: Double, xform: Transform): Boolean {
        val logical = AnnotationCoordinates.toLogical(xform, deviceX, deviceY)
        val anchored = AnnotationAnchors.nearest(layout, pageIndex, logical) ?: return false
        anchor = anchored.anchor
        offsets.clear()
        offsets.add(anchored.offset)
        return true
    }

    /** 落笔后的移动：保持同一锚点，只追加以逻辑像素计的相对偏移。 */
    fun append(deviceX: Double, deviceY: Double, xform: Transform): Boolean {
        val currentAnchor = anchor ?: return false
        // 锚点一旦选定，后续点用「同一锚点字形」的原点换算相对偏移，避免笔画中途换锚。
        val glyph = AnnotationAnchors.resolve(layout, currentAnchor) ?: return false
        val logical = AnnotationCoordinates.toLogical(xform, deviceX, deviceY)
        val offset = AnnotationOffset(logical.x - glyph.x, logical.y - glyph.y)
        val last = offsets.lastOrNull()
        if (last != null) {
            val ddx = offset.dx - last.dx
            val ddy = offset.dy - last.dy
            if (ddx * ddx + ddy * ddy < minStep * minStep) return true
        }
        offsets.add(offset)
        return true
    }

    fun cancel() {
        anchor = null
        offsets.clear()
    }

    /** 结束落笔并产出可存储的笔画；还没落笔或没有点时返回 null。 */
    fun build(): AnnotationStroke? {
        val current = anchor ?: return null
        if (offsets.isEmpty()) return null
        return AnnotationStroke(
            id = strokeId,
            anchor = current,
            points = offsets.toList(),
            colorArgb = colorArgb,
            widthLogical = widthLogical,
        )
    }
}

/** 锚点之外有没有问题的诊断计数（覆盖层每帧重算，不缓存旧坐标）。 */
data class AnnotationRenderSummary(
    val drawnStrokes: Int,
    val lostAnchors: Int,
    val skippedOtherPages: Int,
)

/**
 * 把当前页的笔画解析成设备坐标下的折线，供覆盖层直接绘制。
 *
 * 仅做「逻辑点 → Transform → 设备坐标」的线性换算：锚点取的是**当前帧排版**的
 * 字形坐标，不使用任何缓存或屏幕快照，因此缩放/滚动/翻页后不会漂移。
 */
fun buildAnnotationPaths(
    layout: LayoutResult,
    strokes: List<AnnotationStroke>,
    pageIndex: Int,
    xform: Transform,
): Pair<List<List<DevicePoint>>, AnnotationRenderSummary> {
    var drawn = 0
    var lost = 0
    var skipped = 0
    val paths = ArrayList<List<DevicePoint>>()
    for (stroke in strokes) {
        if (stroke.anchor.pageIndex != pageIndex) {
            skipped += 1
            continue
        }
        val logical = AnnotationAnchors.logicalPoints(layout, stroke)
        if (logical == null) {
            lost += 1
            continue
        }
        paths.add(
            logical.map {
                val device = AnnotationCoordinates.toDevice(xform, it)
                DevicePoint(device.x, device.y)
            },
        )
        drawn += 1
    }
    return paths to AnnotationRenderSummary(drawnStrokes = drawn, lostAnchors = lost, skippedOtherPages = skipped)
}

/** 批注编辑（纯函数，返回新文档；不修改入参）。 */
object AnnotationEditing {

    fun addStroke(doc: AnnotationDocument, stroke: AnnotationStroke): AnnotationDocument =
        doc.copy(strokes = doc.strokes + stroke)

    /** 橡皮点按的命中半径（逻辑像素）。与缩放无关，屏幕上的误差由渲染 Transform 换算。 */
    const val ERASER_HIT_TOLERANCE: Double = 18.0

    /**
     * R61：找出 [point] 附近最近的一笔。
     *
     * 距离按当前排版重锚后的逻辑折线算，不缓存旧的屏幕坐标；完全相同时取更晚画的那一笔
     * （画在最上面）。超过 [toleranceLogical] 或锚点已丢失的笔画不参与。
     */
    fun strokeNear(
        layout: LayoutResult,
        strokes: List<AnnotationStroke>,
        pageIndex: Int,
        point: LogicalPoint,
        toleranceLogical: Double = ERASER_HIT_TOLERANCE,
    ): AnnotationStroke? {
        if (!toleranceLogical.isFinite() || toleranceLogical <= 0.0) return null
        var best: AnnotationStroke? = null
        var bestDistance = Double.POSITIVE_INFINITY
        for (stroke in strokes.asReversed()) {
            if (stroke.anchor.pageIndex != pageIndex) continue
            val points = AnnotationAnchors.logicalPoints(layout, stroke) ?: continue
            if (points.isEmpty()) continue
            var distance = pointToPointDistance(point, points[0])
            for (i in 1 until points.size) {
                distance = minOf(distance, pointToSegmentDistance(point, points[i - 1], points[i]))
            }
            if (distance <= toleranceLogical && distance < bestDistance - 1e-9) {
                best = stroke
                bestDistance = distance
            }
        }
        return best
    }

    /** 按 id 删除一笔（橡皮）；找不到时原样返回。撤销历史由调用方保存。 */
    fun removeStroke(doc: AnnotationDocument, strokeId: Long): AnnotationDocument {
        if (doc.strokes.none { it.id == strokeId }) return doc
        return doc.copy(strokes = doc.strokes.filterNot { it.id == strokeId })
    }

    private fun pointToPointDistance(point: LogicalPoint, target: LogicalPoint): Double {
        val dx = point.x - target.x
        val dy = point.y - target.y
        return sqrt(dx * dx + dy * dy)
    }

    private fun pointToSegmentDistance(
        point: LogicalPoint,
        from: LogicalPoint,
        to: LogicalPoint,
    ): Double {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val lengthSquared = dx * dx + dy * dy
        val t = if (lengthSquared <= 1e-18) {
            0.0
        } else {
            (((point.x - from.x) * dx + (point.y - from.y) * dy) / lengthSquared).coerceIn(0.0, 1.0)
        }
        return pointToPointDistance(point, LogicalPoint(from.x + dx * t, from.y + dy * t))
    }

    /** 撤销本页最后一笔；本页没有笔画时原样返回。 */
    fun undoOnPage(doc: AnnotationDocument, pageIndex: Int): AnnotationDocument {
        val index = doc.strokes.indexOfLast { it.anchor.pageIndex == pageIndex }
        if (index < 0) return doc
        return doc.copy(strokes = doc.strokes.filterIndexed { i, _ -> i != index })
    }

    /** 清除本页全部笔画。 */
    fun clearPage(doc: AnnotationDocument, pageIndex: Int): AnnotationDocument =
        doc.copy(strokes = doc.strokes.filter { it.anchor.pageIndex != pageIndex })

    /**
     * 撤销这几页上的最后一笔（对开双页用：两页同时可见时，「撤销」应撤掉用户最近
     * 画的那一笔，不管它落在左页还是右页）；这些页上没有笔画时原样返回。
     */
    fun undoOnPages(doc: AnnotationDocument, pageIndexes: Collection<Int>): AnnotationDocument {
        if (pageIndexes.isEmpty()) return doc
        val index = doc.strokes.indexOfLast { it.anchor.pageIndex in pageIndexes }
        if (index < 0) return doc
        return doc.copy(strokes = doc.strokes.filterIndexed { i, _ -> i != index })
    }

    /** 清除这几页上的全部笔画（对开双页的「清除本页」= 清掉眼前这两页）。 */
    fun clearPages(doc: AnnotationDocument, pageIndexes: Collection<Int>): AnnotationDocument {
        if (pageIndexes.isEmpty()) return doc
        return doc.copy(strokes = doc.strokes.filter { it.anchor.pageIndex !in pageIndexes })
    }

    /** 清除整首曲子的批注。 */
    fun clearAll(doc: AnnotationDocument): AnnotationDocument = doc.copy(strokes = emptyList())
}

/**
 * 缩放/滚动/翻页/切模式四类事件的同步通道（契约 Renderer.md §4）。
 *
 * 两个方向互不合并：
 * - 视口层（渲染/滚动/页面容器）`notifyFromViewport(event)` → 覆盖层；
 * - 覆盖层 `notifyFromOverlay(event)` → 视口层。
 *
 * 覆盖层不自己推变换：每次绘制/指针事件都重新向渲染器要 `currentTransform()`，
 * 这个通道只负责把「发生了哪类变化」同步给另一边（例如翻页/切模式时丢弃半截笔画）。
 */
enum class AnnotationSyncEvent { ZOOM, SCROLL, PAGE_TURN, MODE_SWITCH }

class AnnotationSyncBridge {
    private var viewportListener: ((AnnotationSyncEvent) -> Unit)? = null
    private var overlayListener: ((AnnotationSyncEvent) -> Unit)? = null

    fun setViewportListener(listener: ((AnnotationSyncEvent) -> Unit)?) {
        viewportListener = listener
    }

    fun setOverlayListener(listener: ((AnnotationSyncEvent) -> Unit)?) {
        overlayListener = listener
    }

    fun notifyFromViewport(event: AnnotationSyncEvent) {
        overlayListener?.invoke(event)
    }

    fun notifyFromOverlay(event: AnnotationSyncEvent) {
        viewportListener?.invoke(event)
    }
}
