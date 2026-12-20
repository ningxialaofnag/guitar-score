package com.guitarscore.app

import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.core.musicxml.MusicXmlScoreParser

/**
 * R135：原谱整理页面后，原来按内容哈希 id 保存的逐页校对稿要跟着页面走。
 *
 * 原谱 id 是内容哈希，调序、转正、移除或补页后都会换成新 id；`rqp-<原谱 id>-<页>`
 * 的页保存稿仍挂在旧 id 下，于是原谱上点「识别」会重跑 OMR、备份会漏这些页，
 * 删除新原谱也清不到旧文件。
 *
 * [migratedPages] 按 [OriginalPagePlacement.sourceIndex] 把旧页的保存稿搬到新页号；
 * 被移除页的保存稿丢弃，新补入还没有识别结果的页保持空缺。整本曲目沿用原来的
 * score_id（不是内容哈希），所以书签、阅读位置、缩放、曲目单、指法日志等用户数据
 * 不因原谱换 id 而失去宿主；页缓存全部到齐时立刻按新页序重合成同一份曲目。
 */
internal data class OriginalRecognitionMigration(
    val migratedPages: Int,
    val droppedPages: Int,
    val allPagesSaved: Boolean,
    val bookScoreId: String?,
    val bookRebuilt: Boolean,
    /** R136：改前/改后整本的页与 note id 对应；只有真的重合成才有。 */
    val readerPageMap: BookPageReaderMap? = null,
    /** R137：改完页面还给不出新整本，已有的随页状态要等补页识别完再迁。 */
    val readerMigrationDeferred: Boolean = false,
    /** R137：改前整本与页来源表已成功落盘；false 时不能承诺会在以后自动同步。 */
    val readerMigrationDeferralSaved: Boolean = false,
)

/**
 * 把旧原谱 id 下保存的校对页搬到新 id，并按需重合成已有的整本曲目。
 *
 * 返回 null 只在写页缓存失败时；调用方应告知用户「页面已更新，但已保存的校对稿
 * 未能迁移」，不能假装成功。迁完确认无误后才删除旧 id 的缓存，避免写到一半先丢底稿。
 */
internal fun migrateRecognitionAfterOriginalPageEdit(
    library: UserLibrary,
    oldOriginalId: String,
    newOriginalId: String,
    oldPageCount: Int,
    newPageCount: Int,
    pages: List<OriginalPagePlacement>,
    existingBookScoreId: String? = null,
    title: String? = null,
    readerAnnotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    readerEditOps: List<FingeringEditOp> = emptyList(),
): OriginalRecognitionMigration? {
    if (oldOriginalId == newOriginalId || oldPageCount <= 0 || newPageCount <= 0) {
        return OriginalRecognitionMigration(
            migratedPages = 0,
            droppedPages = 0,
            allPagesSaved = false,
            bookScoreId = existingBookScoreId,
            bookRebuilt = false,
        )
    }
    val pageMap = originalPageIndexMap(pages)
    val moved = ArrayList<Pair<Int, Score>>()
    var dropped = 0
    for (oldPage in 0 until oldPageCount) {
        val score = library.readRecognitionPage(oldOriginalId, oldPage) ?: continue
        val newPage = pageMap[oldPage]
        if (newPage == null || newPage !in 0 until newPageCount) {
            dropped += 1
            continue
        }
        moved += newPage to score
    }

    var written = 0
    for ((newPage, score) in moved) {
        if (!library.writeRecognitionPage(newOriginalId, newPage, score)) {
            // 新 id 此前不存在；清掉已经写出的半份迁移，旧 id 的底稿仍原样保留。
            library.clearRecognitionPages(newOriginalId, newPageCount)
            return null
        }
        written += 1
    }
    // 迁移至少确认完所有读出的页后才清旧 id；从旧 id 读取失败/已删除的页不在计数内。
    library.clearRecognitionPagesFor(oldOriginalId)

    val allPagesSaved = library.hasAllRecognitionPagesFor(newOriginalId, newPageCount)
    val reusableBook = existingBookScoreId?.takeIf {
        it.startsWith(OmrBookMerger.BOOK_SCORE_PREFIX) && library.contains(it)
    }
    // R136：重合成会原地覆盖同一 id；先把改前读出来，才能在写回后对照出
    // 哪些排版页和 note id 是同一内容，供随页阅读状态迁移。
    val oldBookScore = reusableBook?.let { library.readScore(it) }
    // R137：上一次补页留下的待办以「更早的整本」为基线。这次再调序/补页后
    // 仍然没有全集时，只组合原谱页来源；等整本回来再一次性对比基线和最新整本。
    val previousPending = reusableBook?.let { readPendingBookReaderMigration(library, it) }
    val prior = previousPending?.takeIf {
        it.baselineSourceByCurrentPage.size == oldPageCount
    }
    var rebuiltId: String? = reusableBook
    var rebuilt = false
    var deferred = false
    var deferralSaved = false
    if (allPagesSaved) {
        val imported = rebuildRecognitionBookInLibrary(
            library = library,
            originalId = newOriginalId,
            pageCount = newPageCount,
            title = title,
            bookScoreId = reusableBook,
        )
        if (imported != null) {
            rebuiltId = imported.id
            rebuilt = true
        }
    } else if (oldBookScore != null) {
        val composedSources = when {
            previousPending == null -> pages.map { placement ->
                placement.sourceIndex.takeIf { it in 0 until oldPageCount }
            }
            prior == null -> null
            else -> pages.map { placement ->
                prior.baselineSourceByCurrentPage.getOrNull(placement.sourceIndex)
            }
        }
        val baselineXml = when {
            previousPending != null -> prior?.oldBookXml
            else -> library.readScoreMusicXml(reusableBook)
        }
        val baselinePageCount = prior?.oldPageCount ?: oldPageCount
        if (composedSources != null && baselineXml != null) {
            deferred = true
            val pending = PendingBookReaderMigration(
                bookScoreId = reusableBook,
                oldBookXml = baselineXml,
                oldPageCount = baselinePageCount,
                baselineSourceByCurrentPage = composedSources,
            )
            deferralSaved = library.writePendingBookMigration(
                reusableBook,
                encodePendingBookReaderMigration(pending).encodeToByteArray(),
            )
        }
    }
    var readerPageMap: BookPageReaderMap? = null
    if (rebuilt && rebuiltId != null) {
        val previousBaselineScore = if (previousPending == null) {
            oldBookScore
        } else {
            prior?.let { pending ->
                runCatching {
                    MusicXmlScoreParser().parse(
                        pending.oldBookXml.encodeToByteArray(),
                        ScoreFormat.MUSICXML,
                    )
                }.getOrNull()
            }
        }
        val mappingPlacements = if (previousPending == null) {
            pages
        } else {
            prior?.let { pending ->
                pendingBaselinePlacements(
                    pending.oldPageCount,
                    pages.map { placement ->
                        pending.baselineSourceByCurrentPage.getOrNull(placement.sourceIndex)
                    },
                )
            }
        }
        val newBookScore = library.readScore(rebuiltId)
        if (previousBaselineScore != null && mappingPlacements != null &&
            newBookScore != null && newBookScore.measures.isNotEmpty()
        ) {
            readerPageMap = runCatching {
                bookPageReaderMapAfterOriginalPageEdit(
                    previousBaselineScore,
                    newBookScore,
                    mappingPlacements,
                    annotation = readerAnnotation,
                    editOps = readerEditOps,
                )
            }.getOrNull()
        }
    }
    return OriginalRecognitionMigration(
        migratedPages = written,
        droppedPages = dropped,
        allPagesSaved = allPagesSaved,
        bookScoreId = rebuiltId,
        bookRebuilt = rebuilt,
        readerPageMap = readerPageMap,
        readerMigrationDeferred = deferred,
        readerMigrationDeferralSaved = deferralSaved,
    )
}

/**
 * R135：整本曲目重建时沿用当前原谱链接指向的旧整本 id（若有）。
 * 正在替换旧版单页成果时仍新建规范的 `mx-book-<原谱 id>`。
 */
internal fun reusableLinkedBookScoreId(links: List<String?>, contains: (String) -> Boolean): String? =
    links.filterNotNull().firstOrNull {
        it.startsWith(OmrBookMerger.BOOK_SCORE_PREFIX) && contains(it)
    }
