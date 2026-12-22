package com.guitarscore.app

import com.guitarscore.contract.Score
import com.guitarscore.core.musicxml.MusicXmlWriter

/**
 * R118：用当前 `rqp-` 页缓存重新合成整本谱并写进曲库。
 *
 * 每次校对保存都会先更新页缓存，再调用这里无条件重合成；合并结果通常沿用
 * `mx-book-<原谱 id>`，已有整本还可通过 [bookScoreId] 继续使用原来的 id，
 * 所以曲库卡片、书签、阅读位置、缩放与曲目单引用不会因内容或原谱 id 变了
 * 就丢状态（R135）。缺任何一页时返回 null，绝不发布半本书。
 */
internal fun rebuildRecognitionBookInLibrary(
    library: UserLibrary,
    originalId: String,
    pageCount: Int,
    title: String? = null,
    bookScoreId: String? = null,
    boundaryCurveHints: Map<Int, List<BoundaryCurveHint>> = emptyMap(),
): LibraryEntry? {
    if (!isSafeScoreId(originalId) || pageCount <= 0) return null
    if (bookScoreId != null && !isSafeScoreId(bookScoreId)) return null
    val pages = (0 until pageCount).map { page ->
        library.readRecognitionPage(originalId, page) ?: return null
    }
    val resolvedPages = OmrCrossPageTieResolver.resolve(pages, boundaryCurveHints)
    for (pageIndex in pages.indices) {
        if (resolvedPages[pageIndex] == pages[pageIndex]) continue
        // 成对证据一旦通过，先写回页缓存再发布整本：后续校对/重建与冷启动读到的
        // 都是同一对已解析延音线，不在每次 merge 时重新猜。
        if (!library.writeRecognitionPage(originalId, pageIndex, resolvedPages[pageIndex])) return null
    }
    val merged: Score = OmrBookMerger.merge(
        originalId = originalId,
        pages = resolvedPages,
        title = title,
    ) ?: return null
    // R135：整本曲目一旦建立，它的 score_id 就是曲库、书签、阅读位置、曲目单与
    // 指法日志共同引用的稳定键。原谱整理页面后内容哈希会变，但已存在的整本必须
    // 继续沿用原来的 id，只把重新合并后的谱面内容写进同一份曲目卡。
    val targetId = bookScoreId ?: OmrBookMerger.scoreIdForOriginal(originalId)
    val published = if (merged.score_id == targetId) merged else merged.copy(score_id = targetId)
    return library.importScore(MusicXmlWriter.write(published).encodeToByteArray())
}

/**
 * R134：把一首谱里校对页保存的 USER 指法从所有落盘处清掉，让主编辑页的「恢复自动指法」
 * 真的回到软件求出的按法，而不是一重开又读回校对稿。
 *
 * - 整本 OMR（`mx-book-<原谱 id>`）：先逐页清 `rqp-` 页缓存里的 USER 标记并重合成同一本；
 *   以后原谱点「识别」/翻邻页读到的也都是恢复后的底稿。
 * - 普通指法谱：直接清洗曲库里的 MusicXML。
 * - 印刷圈号/旧来源值不动；可写的页缺失时不发布半本，回退清洗当前整本。
 *
 * 返回是否改写了文件。读取不到当前谱时返回 null；任一步写入失败也返回 null，调用方把
 * 它当成失败提示，绝不假装已经恢复。
 */
internal fun clearProofreadingUserFingeringsInLibrary(
    library: UserLibrary,
    scoreId: String,
    originalId: String?,
    originalPageCount: Int,
    title: String? = null,
): Boolean? {
    var pageCleared = false
    if (originalId != null && isSafeScoreId(originalId) && originalPageCount > 0) {
        for (page in 0 until originalPageCount) {
            val pageScore = library.readRecognitionPage(originalId, page) ?: continue
            val cleaned = withoutProofreadingUserFingerings(pageScore) ?: continue
            if (!library.writeRecognitionPage(originalId, page, cleaned)) return null
            pageCleared = true
        }
        if (pageCleared) {
            val rebuilt = runCatching {
                rebuildRecognitionBookInLibrary(
                    library,
                    originalId,
                    originalPageCount,
                    title,
                    bookScoreId = scoreId,
                )
            }.getOrNull()
            if (rebuilt != null) return true
            // 页缓存缺页等使整本暂不能重组时，下面仍把当前这本曲库文件清洗掉。
        }
    }
    val book = library.readScore(scoreId) ?: return if (pageCleared) true else null
    val cleanedBook = withoutProofreadingUserFingerings(book)
    if (cleanedBook == null) return pageCleared
    val imported = runCatching {
        library.importScore(MusicXmlWriter.write(cleanedBook).encodeToByteArray())
    }.getOrNull() ?: return null
    return imported.id == scoreId || pageCleared
}
