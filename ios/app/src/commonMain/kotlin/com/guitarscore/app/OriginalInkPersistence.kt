package com.guitarscore.app

import com.guitarscore.app.annotation.NormalizedInkPoint
import com.guitarscore.app.annotation.OriginalInkDocument
import com.guitarscore.app.annotation.OriginalInkStore
import com.guitarscore.app.annotation.OriginalInkStroke

/**
 * R88：保存原谱的页序/转向改变后，把旧页上的笔迹带到「同一张页面」的新页号。
 *
 * - 前移/后移：只换 pageIndex；笔迹在该页上的相对位置不变；
 * - 左转/右转/转 180°：把归一化点按同一顺时针方向转过同样角度，墨迹继续贴在
 *   原来的谱线上，而不是留在屏幕左上角；
 * - 被移除的页：该页笔迹随页一起丢掉；新补的页（sourceIndex >= 旧页数）没有旧笔迹。
 *
 * 这里只做纯变换；迁移读写由 [migrateOriginalInkAfterPageEdit] 负责。
 */
internal fun originalInkAfterPageEdit(
    doc: OriginalInkDocument,
    oldId: String,
    newId: String,
    pages: List<OriginalPagePlacement>,
): OriginalInkDocument? {
    if (oldId == newId) return doc
    if (doc.originalId != oldId) return null
    val map = originalPageIndexMap(pages)
    val turnsBySource = pages.associate {
        it.sourceIndex to normalizedScanQuarterTurns(it.quarterTurns)
    }
    val moved = doc.strokes.mapNotNull { stroke ->
        val destination = map[stroke.pageIndex] ?: return@mapNotNull null
        val turns = turnsBySource[stroke.pageIndex] ?: 0
        stroke.copy(
            pageIndex = destination,
            points = stroke.points.map { rotateNormalizedInkPoint(it, turns) },
        )
    }
    return OriginalInkDocument(originalId = newId, strokes = moved)
}

/** 把归一化点绕页面中心顺时针转 [quarterTurns] 个 90°；输入输出仍是 0..1。 */
internal fun rotateNormalizedInkPoint(
    point: NormalizedInkPoint,
    quarterTurns: Int,
): NormalizedInkPoint = when (normalizedScanQuarterTurns(quarterTurns)) {
    1 -> NormalizedInkPoint((1.0 - point.y).coerceIn(0.0, 1.0), point.x.coerceIn(0.0, 1.0))
    2 -> NormalizedInkPoint((1.0 - point.x).coerceIn(0.0, 1.0), (1.0 - point.y).coerceIn(0.0, 1.0))
    3 -> NormalizedInkPoint(point.y.coerceIn(0.0, 1.0), (1.0 - point.x).coerceIn(0.0, 1.0))
    else -> point
}

/**
 * 在页面改写成功后迁移原谱批注文件：先成功写入新 id 的文档，才清掉旧 id；
 * 旧文件读不出或保存失败时不动用户的原文件（保留旧文件，不让半截迁移覆盖）。
 */
internal fun migrateOriginalInkAfterPageEdit(
    store: OriginalInkStore,
    oldId: String,
    newId: String,
    pages: List<OriginalPagePlacement>,
): Boolean {
    if (oldId == newId) return true
    val before = store.load(oldId) ?: return true
    val after = originalInkAfterPageEdit(before, oldId, newId, pages) ?: return false
    if (after.strokes.isEmpty()) {
        return store.clear(oldId) && store.clear(newId)
    }
    val saved = store.save(after)
    if (!saved) return false
    store.clear(oldId)
    return true
}
