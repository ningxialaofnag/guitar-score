package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationStore

/**
 * 删除一首用户指法谱，并清理只属于它的派生记录：
 * 批注文件与指向它的 SourceLink。原乐谱本身保留（它是独立的只读归档）。
 */
internal fun deleteScoreAndDependents(
    scoreId: String,
    library: UserLibrary,
    originalLibrary: OriginalLibrary,
    annotationStore: AnnotationStore,
): Boolean {
    val removed = library.delete(scoreId)
    annotationStore.clear(scoreId)
    originalLibrary.unlinkScore(scoreId)
    return removed
}
