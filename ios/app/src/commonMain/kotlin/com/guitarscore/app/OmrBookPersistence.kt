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
