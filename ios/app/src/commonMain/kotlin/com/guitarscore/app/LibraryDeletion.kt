package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationStore

/**
 * 删除一首用户指法谱，并清理只属于它的派生记录：
 * 批注文件、指向它的 SourceLink，以及按谱保存的改名、书签、阅读进度、
 * 半页分隔线和「最近打开」。原乐谱本身保留（它是独立的只读归档）。
 *
 * 曲目文件删除成功却留下这些记录时，用户把同一份 MusicXML 再导入会得到同一个
 * 内容哈希 id，于是已删除曲目的旧书名、旧书签和旧进度会悄悄复活。因此这里和
 * 批注、伴奏、指法记录一样，按「删谱即清干净」处理。
 */
internal fun deleteScoreAndDependents(
    scoreId: String,
    library: UserLibrary,
    originalLibrary: OriginalLibrary,
    annotationStore: AnnotationStore,
    settings: ScoreAnnotationSettings,
): Boolean {
    val removed = library.delete(scoreId)
    annotationStore.clear(scoreId)
    originalLibrary.unlinkScore(scoreId)
    if (scoreId.isNotEmpty()) {
        purgeDeletedScoreTraces(scoreId, settings)
    }
    return removed
}

/**
 * 清掉只属于已删除指法谱的轻量记录；其它曲目的同名映射逐项保留。
 * 每类记录只在真的存在该谱时写回，因此从未有记录的删除不会凭空创建偏好。
 */
internal fun purgeDeletedScoreTraces(scoreId: String, settings: ScoreAnnotationSettings) {
    val bookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks())
    if (scoreId in bookmarks) {
        settings.saveReaderBookmarks(encodeReaderBookmarks(bookmarks - scoreId))
    }
    val positions = decodeReaderPositions(settings.loadReaderPositions())
    if (scoreId in positions) {
        settings.saveReaderPositions(encodeReaderPositions(positions - scoreId))
    }
    val splits = decodeReaderHalfPageSplits(settings.loadHalfPageSplits())
    if (scoreId in splits) {
        settings.saveHalfPageSplits(encodeReaderHalfPageSplits(splits - scoreId))
    }
    val metadata = decodeScoreMetadataOverrides(settings.loadScoreMetadataOverrides())
    if (scoreId in metadata) {
        settings.saveScoreMetadataOverrides(encodeScoreMetadataOverrides(metadata - scoreId))
    }
    val recent = decodeRecentlyOpened(settings.loadRecentlyOpened())
    val recentAfter = recent.filterNot { it == recentScoreKey(scoreId) }
    if (recentAfter != recent) {
        settings.saveRecentlyOpened(encodeRecentlyOpened(recentAfter))
    }
}
