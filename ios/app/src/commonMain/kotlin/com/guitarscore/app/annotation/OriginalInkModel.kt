package com.guitarscore.app.annotation

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * R88：原谱手写批注的坐标点，按整页显示区域的宽、高各自归一化到 0..1。
 *
 * 原谱是只能查看、不能重排的 PDF/图片，没有排版字形可锚定；因此这里存「页面的
 * 相对位置」而不是屏幕像素。换页、缩放、滚动、换设备后，墨迹仍跟着同一段谱。
 */
data class NormalizedInkPoint(val x: Double, val y: Double)

/**
 * 原谱上的一条笔迹。
 *
 * - [pageIndex]：原谱当前页序里的 0 起页号；
 * - [widthFraction]：笔宽相对页面较短边的比例（不是屏幕像素，缩放后仍等比）；
 * - [colorArgb]：用户的原始墨色，深色纸面只在绘制时提亮，不改用户数据。
 */
data class OriginalInkStroke(
    val id: Long,
    val pageIndex: Int,
    val points: List<NormalizedInkPoint>,
    val colorArgb: Long = DEFAULT_INK,
    val widthFraction: Double = DEFAULT_WIDTH_FRACTION,
) {
    companion object {
        const val DEFAULT_INK: Long = 0xFF7A5C3EL
        const val DEFAULT_WIDTH_FRACTION: Double = 2.6 / 900.0
    }
}

/** 一份原谱的全部手写批注（跨页）。随原谱 id 存放，原谱 id 变时按页面迁移。 */
data class OriginalInkDocument(
    val originalId: String,
    val strokes: List<OriginalInkStroke> = emptyList(),
) {
    fun strokesOnPage(pageIndex: Int): List<OriginalInkStroke> =
        strokes.filter { it.pageIndex == pageIndex }

    fun nextStrokeId(): Long = (strokes.maxOfOrNull { it.id } ?: 0L) + 1L
}

/** 一次落笔：输入是已换算到页面长方框内的归一化坐标；数值夹在 0..1，避免越出纸面。 */
class OriginalInkStrokeBuilder(
    private val pageIndex: Int,
    private val strokeId: Long,
    private val colorArgb: Long = OriginalInkStroke.DEFAULT_INK,
    private val widthFraction: Double = OriginalInkStroke.DEFAULT_WIDTH_FRACTION,
    private val minStep: Double = 0.0005,
) {
    private val points = ArrayList<NormalizedInkPoint>()

    val pointCount: Int get() = points.size

    fun begin(x: Double, y: Double): Boolean {
        if (!x.isFinite() || !y.isFinite()) return false
        points.clear()
        points.add(NormalizedInkPoint(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0)))
        return true
    }

    fun append(x: Double, y: Double): Boolean {
        if (points.isEmpty() || !x.isFinite() || !y.isFinite()) return false
        val next = NormalizedInkPoint(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0))
        val last = points.last()
        if (hypot(next.x - last.x, next.y - last.y) < minStep) return false
        points.add(next)
        return true
    }

    fun build(): OriginalInkStroke? =
        if (points.isEmpty()) null else OriginalInkStroke(
            id = strokeId,
            pageIndex = pageIndex,
            points = points.toList(),
            colorArgb = colorArgb,
            widthFraction = widthFraction,
        )
}

/** 原谱批注的纯状态编辑：不改原 PDF、不改屏幕坐标。 */
object OriginalInkEditing {
    fun addStroke(doc: OriginalInkDocument, stroke: OriginalInkStroke): OriginalInkDocument =
        if (stroke.points.isEmpty()) doc else doc.copy(strokes = doc.strokes + stroke)

    fun eraseStroke(doc: OriginalInkDocument, strokeId: Long): OriginalInkDocument =
        if (doc.strokes.none { it.id == strokeId }) doc
        else doc.copy(strokes = doc.strokes.filterNot { it.id == strokeId })

    fun clearPages(doc: OriginalInkDocument, pages: Set<Int>): OriginalInkDocument =
        if (pages.isEmpty()) doc
        else doc.copy(strokes = doc.strokes.filterNot { it.pageIndex in pages })
}

/**
 * 单笔橡皮命中：把归一化点换回本次页面显示像素，找中心线离触点最近且在
 * `tolerancePx + 笔宽一半` 内的一笔。只认当前页；没有命中返回 null。
 */
fun nearestOriginalInkStroke(
    doc: OriginalInkDocument,
    pageIndex: Int,
    xNorm: Double,
    yNorm: Double,
    pageWidthPx: Float,
    pageHeightPx: Float,
    tolerancePx: Float,
): OriginalInkStroke? {
    if (pageWidthPx <= 0f || pageHeightPx <= 0f || !xNorm.isFinite() || !yNorm.isFinite()) return null
    val px = xNorm * pageWidthPx
    val py = yNorm * pageHeightPx
    var best: OriginalInkStroke? = null
    var bestDistance = Double.POSITIVE_INFINITY
    for (stroke in doc.strokesOnPage(pageIndex)) {
        if (stroke.points.isEmpty()) continue
        val widthPx = max(1.0, stroke.widthFraction * min(pageWidthPx, pageHeightPx))
        val allowed = tolerancePx + widthPx / 2.0
        var distance = Double.POSITIVE_INFINITY
        if (stroke.points.size == 1) {
            val p = stroke.points[0]
            distance = hypot(px - p.x * pageWidthPx, py - p.y * pageHeightPx)
        } else {
            for (i in 1 until stroke.points.size) {
                val a = stroke.points[i - 1]
                val b = stroke.points[i]
                distance = min(
                    distance,
                    pointToSegmentDistance(
                        px, py,
                        a.x * pageWidthPx, a.y * pageHeightPx,
                        b.x * pageWidthPx, b.y * pageHeightPx,
                    ),
                )
            }
        }
        if (distance <= allowed && distance < bestDistance) {
            bestDistance = distance
            best = stroke
        }
    }
    return best
}

private fun pointToSegmentDistance(
    px: Double,
    py: Double,
    ax: Double,
    ay: Double,
    bx: Double,
    by: Double,
): Double {
    val dx = bx - ax
    val dy = by - ay
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared <= 1e-12) return hypot(px - ax, py - ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / lengthSquared).coerceIn(0.0, 1.0)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

/**
 * 原谱批注的会话内撤销/重做。和指法谱的规则一致：只记本次会话真正做过的
 * 编辑；打开已有墨迹时历史为空，不能把「撤销」变成删旧笔。
 */
data class OriginalInkHistory(
    val undo: List<OriginalInkDocument> = emptyList(),
    val redo: List<OriginalInkDocument> = emptyList(),
) {
    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    fun record(current: OriginalInkDocument): OriginalInkHistory =
        OriginalInkHistory(
            undo = (undo + current).takeLast(LIMIT),
            redo = emptyList(),
        )

    fun undo(current: OriginalInkDocument): OriginalInkHistoryStep? =
        undo.lastOrNull()?.let { previous ->
            OriginalInkHistoryStep(
                history = OriginalInkHistory(
                    undo = undo.dropLast(1),
                    redo = (redo + current).takeLast(LIMIT),
                ),
                document = previous,
            )
        }

    fun redo(current: OriginalInkDocument): OriginalInkHistoryStep? =
        redo.lastOrNull()?.let { next ->
            OriginalInkHistoryStep(
                history = OriginalInkHistory(
                    undo = (undo + current).takeLast(LIMIT),
                    redo = redo.dropLast(1),
                ),
                document = next,
            )
        }

    companion object {
        const val LIMIT = 64
    }
}

data class OriginalInkHistoryStep(
    val history: OriginalInkHistory,
    val document: OriginalInkDocument,
)
