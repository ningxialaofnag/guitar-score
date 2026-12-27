package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationStore
import com.guitarscore.app.annotation.OriginalInkStore
import com.guitarscore.app.metronome.decodeMetronomeScoreSettings
import com.guitarscore.app.metronome.encodeMetronomeScoreSettings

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
    // R69：按曲记住的缩放也是该谱的用户数据；同 id 内容再导入不能复活旧缩放。
    val zooms = decodeReaderZoomPreferences(settings.loadReaderZoomPreferences())
    if (scoreId in zooms) {
        settings.saveReaderZoomPreferences(encodeReaderZoomPreferences(zooms - scoreId))
    }
    // R75：按「曲 × 页」记的页内滚动位置同理；同 id 内容再导入不能回到旧段落。
    val scrolls = decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())
    if (scoreId in scrolls) {
        settings.saveReaderScrollPreferences(encodeReaderScrollPreferences(scrolls - scoreId))
    }
    val splits = decodeReaderHalfPageSplits(settings.loadHalfPageSplits())
    if (scoreId in splits) {
        settings.saveHalfPageSplits(encodeReaderHalfPageSplits(splits - scoreId))
    }
    // R95：每首曲各自记住的节拍器速度与拍号也不是曲谱内容；同 id 的内容重新导入
    // 不能复活已经随删除清掉的旧练习速度。
    val metronomeByScore = decodeMetronomeScoreSettings(settings.loadMetronomeScoreSettings())
    if (scoreId in metronomeByScore) {
        settings.saveMetronomeScoreSettings(
            encodeMetronomeScoreSettings(metronomeByScore - scoreId),
        )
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

/**
 * R60：删除原谱时清掉只属于它的本机浏览痕迹。
 *
 * 原谱 id 来自内容哈希，同一份 PDF/图片删掉后再导入会得到同一个 id；若不清理，
 * 「最近打开」会把这个新条目按旧的打开顺序排（看起来像一导入就自动「打开过」），
 * 上次读到的页也还留着一个旧值。只删该原谱的键，其它谱与共享偏好不动。
 */
internal fun purgeDeletedOriginalTraces(
    originalId: String,
    settings: ScoreAnnotationSettings,
    originalInkStore: OriginalInkStore? = null,
) {
    // R67：书签以 `original:<id>` 与指法谱书签共用同一张表。原谱删掉后必须一并清掉；
    // 原谱 id 是内容哈希，同一份 PDF 再导入时不会带着已删除的旧书签复活。
    val bookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks())
    val bookmarkKey = originalReaderBookmarkKey(originalId)
    if (bookmarkKey in bookmarks) {
        settings.saveReaderBookmarks(encodeReaderBookmarks(bookmarks - bookmarkKey))
    }
    val recent = decodeRecentlyOpened(settings.loadRecentlyOpened())
    val recentAfter = recent.filterNot { it == recentOriginalKey(originalId) }
    if (recentAfter != recent) {
        settings.saveRecentlyOpened(encodeRecentlyOpened(recentAfter))
    }
    settings.clearOriginalPage(originalId)
    // R70：放大倍率也是这份原谱的用户状态；同内容 id 再导入不能复活旧倍率。
    val zooms = decodeOriginalZoomPreferences(settings.loadOriginalZoomPreferences())
    if (originalId in zooms) {
        settings.saveOriginalZoomPreferences(encodeOriginalZoomPreferences(zooms - originalId))
    }
    // R73：页内滚动位置同理；同内容原谱再导入不能回到已删除原谱的段落。
    val scrolls = decodeOriginalScrollPreferences(settings.loadOriginalScrollPreferences())
    if (originalId in scrolls) {
        settings.saveOriginalScrollPreferences(
            encodeOriginalScrollPreferences(scrolls - originalId),
        )
    }
    // R88：原谱手写批注文件也属于这份原谱；同内容重新导入不能复活已删除的旧墨迹。
    originalInkStore?.clear(originalId)
}
