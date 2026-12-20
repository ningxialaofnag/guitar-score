package com.guitarscore.app

import com.guitarscore.contract.Score
import com.guitarscore.core.musicxml.MusicXmlWriter

/**
 * R118：用当前 `rqp-` 页缓存重新合成整本谱并写进曲库。
 *
 * 每次校对保存都会先更新页缓存，再调用这里无条件重合成；合并结果沿用
 * `mx-book-<原谱 id>`，所以曲库卡片、书签、阅读位置、缩放与曲目单引用不会因
 * 内容变了一点点就换 id、丢状态。缺任何一页时返回 null，绝不发布半本书。
 */
internal fun rebuildRecognitionBookInLibrary(
    library: UserLibrary,
    originalId: String,
    pageCount: Int,
    title: String? = null,
): LibraryEntry? {
    if (!isSafeScoreId(originalId) || pageCount <= 0) return null
    val pages = (0 until pageCount).map { page ->
        library.readRecognitionPage(originalId, page) ?: return null
    }
    val merged: Score = OmrBookMerger.merge(
        originalId = originalId,
        pages = pages,
        title = title,
    ) ?: return null
    return library.importScore(MusicXmlWriter.write(merged).encodeToByteArray())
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
                rebuildRecognitionBookInLibrary(library, originalId, originalPageCount, title)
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
