package com.guitarscore.app

import com.guitarscore.app.omr.MAX_SCAN_PHOTO_PAGES
import kotlin.math.abs

/**
 * R86：保存过的原谱重新整理页面时，一页的「来自原文件第几页」与本次追加的
 * 顺时针 90° 次数。页序由列表顺序决定；sourceIndex 只在旧文件里有效。
 */
data class OriginalPagePlacement(
    val sourceIndex: Int,
    val quarterTurns: Int = 0,
)

internal data class RemovedOriginalPage(
    val index: Int,
    val placement: OriginalPagePlacement,
)

internal fun initialOriginalPagePlacements(pageCount: Int): List<OriginalPagePlacement> =
    (0 until pageCount.coerceAtLeast(0)).map { OriginalPagePlacement(it) }

/**
 * R87：已保存原谱还能从相册补几页。已载入这份工作 PDF 的来源页都占名额，
 * 即使当前草稿里移除了某一页也一样，避免反复移除再补页让临时 PDF 无限变大。
 */
internal fun remainingOriginalPhotoSlots(sourcePageCount: Int): Int =
    (MAX_SCAN_PHOTO_PAGES - sourcePageCount).coerceAtLeast(0)

internal data class AppendedOriginalPhotoPages(
    val pages: List<OriginalPagePlacement>,
    val addedCount: Int,
    val error: String? = null,
)

/**
 * R87：把刚从相册补的照片页接到当前整理草稿末尾。已有页序与转向原样保留；
 * 新照片的 source 是合并后工作 PDF 的后几页，补入时已裁边转正，所以转向为 0。
 * 超出上限时整批拒绝，不截断、不改变当前页序。
 */
internal fun appendOriginalPhotoPages(
    pages: List<OriginalPagePlacement>,
    sourcePageCount: Int,
    addedCount: Int,
): AppendedOriginalPhotoPages {
    if (addedCount <= 0) return AppendedOriginalPhotoPages(pages, addedCount = 0)
    val room = remainingOriginalPhotoSlots(sourcePageCount)
    if (addedCount > room) {
        return AppendedOriginalPhotoPages(
            pages = pages,
            addedCount = 0,
            error = "这次选了 $addedCount 张，当前还能再加 $room 张。一份原谱最多 $MAX_SCAN_PHOTO_PAGES 页，请减少选择后重试。",
        )
    }
    val added = (sourcePageCount until sourcePageCount + addedCount).map { OriginalPagePlacement(it) }
    return AppendedOriginalPhotoPages(pages = pages + added, addedCount = addedCount)
}

/** 和扫描确认页一样，转完四格回到原向；越界或净变化为 0 时列表对象不变。 */
internal fun rotateOriginalPage(
    pages: List<OriginalPagePlacement>,
    index: Int,
    clockwiseSteps: Int,
): List<OriginalPagePlacement> {
    if (index !in pages.indices) return pages
    val delta = normalizedScanQuarterTurns(clockwiseSteps)
    if (delta == 0) return pages
    val page = pages[index]
    val next = normalizedScanQuarterTurns(page.quarterTurns + delta)
    if (next == page.quarterTurns) return pages
    return pages.mapIndexed { at, item ->
        if (at == index) item.copy(quarterTurns = next) else item
    }
}

/** 恢复最近移除的一页，位置夹到当前范围内；转向随这一页一起回来。 */
internal fun restoreOriginalPage(
    pages: List<OriginalPagePlacement>,
    removed: RemovedOriginalPage,
): List<OriginalPagePlacement> {
    val at = removed.index.coerceIn(0, pages.size)
    return buildList(pages.size + 1) {
        addAll(pages.take(at))
        add(removed.placement)
        addAll(pages.drop(at))
    }
}

/**
 * 保存前检查：至少留一页，来源页都在旧文件范围内且不重复。只有这个条件成立时
 * 页面整理结果才能交给平台层改写 PDF，避免丢了页或把同一页复制两份。
 */
internal fun canSaveOriginalPageEdits(
    originalPageCount: Int,
    pages: List<OriginalPagePlacement>,
): Boolean {
    if (originalPageCount <= 0 || pages.isEmpty() || pages.size > originalPageCount) return false
    val sources = pages.map { it.sourceIndex }
    return sources.all { it in 0 until originalPageCount } && sources.toSet().size == sources.size
}

internal fun originalPageEditsChanged(
    originalPageCount: Int,
    pages: List<OriginalPagePlacement>,
    sourcePageCount: Int = originalPageCount,
): Boolean {
    if (!canSaveOriginalPageEdits(sourcePageCount, pages)) return false
    if (pages.size != originalPageCount) return true
    return pages.withIndex().any { (index, page) ->
        page.sourceIndex != index || normalizedScanQuarterTurns(page.quarterTurns) != 0
    }
}

/** 旧页号 → 新页号；被移除的旧页不在表里。 */
internal fun originalPageIndexMap(pages: List<OriginalPagePlacement>): Map<Int, Int> =
    pages.withIndex().associate { (newIndex, page) -> page.sourceIndex to newIndex }

/**
 * 整理后停在哪里：当前页还在就跟着它走；当前页被删了，就落到旧位置最近的一张
 * 保留页，不把读者丢到封面上。`originalPageCount` 只做范围保护。
 */
internal fun originalPageAfterEdit(
    originalPageCount: Int,
    pages: List<OriginalPagePlacement>,
    currentPage: Int,
): Int {
    if (pages.isEmpty()) return 0
    val current = currentPage.coerceIn(0, (originalPageCount - 1).coerceAtLeast(0))
    val map = originalPageIndexMap(pages)
    map[current]?.let { return it }
    val nearest = pages.map { it.sourceIndex }
        .minWithOrNull(compareBy<Int> { abs(it - current) }.thenBy { it })
        ?: return 0
    return map[nearest] ?: 0
}

/**
 * 书签按「内容还在哪一页」迁移，不把旧第 3 页的书签留在新第 3 页上；被移除页的
 * 书签随页一起丢掉。其它原谱、指法谱的书签原样保留。
 */
internal fun originalBookmarksAfterPageEdit(
    bookmarks: Map<String, Set<Int>>,
    oldId: String,
    newId: String,
    pages: List<OriginalPagePlacement>,
): Map<String, Set<Int>> {
    if (oldId == newId || oldId.isEmpty() || newId.isEmpty()) return bookmarks
    val oldKey = originalReaderBookmarkKey(oldId)
    val oldPages = bookmarks[oldKey] ?: return bookmarks
    val map = originalPageIndexMap(pages)
    val next = LinkedHashMap<String, Set<Int>>()
    for ((scoreId, marked) in bookmarks) {
        if (scoreId != oldKey) next[scoreId] = marked
    }
    val moved = oldPages.mapNotNull { map[it] }.toSet()
    if (moved.isNotEmpty()) {
        val newKey = originalReaderBookmarkKey(newId)
        next[newKey] = next[newKey].orEmpty() + moved
    }
    return next
}

/** 原谱页 → 指法谱的链接跟着同一张页面走；被移除页的链接才删。 */
internal fun originalLinksAfterPageEdit(
    links: Map<String, String>,
    oldId: String,
    newId: String,
    pages: List<OriginalPagePlacement>,
): Map<String, String> {
    if (oldId == newId) return links
    val map = originalPageIndexMap(pages)
    val next = LinkedHashMap<String, String>()
    for ((key, scoreId) in links) {
        val parsed = parseOriginalLinkKey(key)
        if (parsed == null || parsed.first != oldId) {
            next[key] = scoreId
            continue
        }
        val destination = map[parsed.second] ?: continue
        next[originalLinkKey(newId, destination)] = scoreId
    }
    return next
}

/**
 * 页内滚动只在不转向的页面保留；转向会改变页面宽高，旧坐标不能冒险套用。
 * 被删除的页整个丢掉。其它原谱的位置不动。
 */
internal fun originalScrollsAfterPageEdit(
    scrolls: Map<String, Map<Int, OriginalViewerScroll>>,
    oldId: String,
    newId: String,
    pages: List<OriginalPagePlacement>,
): Map<String, Map<Int, OriginalViewerScroll>> {
    if (oldId == newId) return scrolls
    val oldScrolls = scrolls[oldId] ?: return scrolls
    val map = originalPageIndexMap(pages)
    val turnsBySource = pages.associate { it.sourceIndex to normalizedScanQuarterTurns(it.quarterTurns) }
    val next = LinkedHashMap<String, Map<Int, OriginalViewerScroll>>()
    for ((id, value) in scrolls) if (id != oldId) next[id] = value
    val moved = LinkedHashMap<Int, OriginalViewerScroll>()
    for ((source, value) in oldScrolls) {
        val destination = map[source] ?: continue
        if (turnsBySource[source] != 0) continue
        moved[destination] = value
    }
    if (moved.isNotEmpty()) next[newId] = moved
    return next
}

internal fun originalZoomAfterPageEdit(
    zooms: Map<String, Float>,
    oldId: String,
    newId: String,
): Map<String, Float> {
    if (oldId == newId) return zooms
    val value = zooms[oldId] ?: return zooms
    return LinkedHashMap(zooms).apply {
        remove(oldId)
        this[newId] = value
    }
}

/** 曲目单里这份原谱的成员键换到新内容 id，位置不变，也不产生重复成员。 */
internal fun setlistsAfterOriginalPageEdit(
    setlists: List<Setlist>,
    oldId: String,
    newId: String,
): List<Setlist> {
    if (oldId == newId) return setlists
    val oldMember = setlistOriginalMemberId(oldId)
    val newMember = setlistOriginalMemberId(newId)
    return setlists.map { setlist ->
        if (oldMember !in setlist.scoreIds) {
            setlist
        } else {
            setlist.copy(scoreIds = setlist.scoreIds.map { if (it == oldMember) newMember else it }.distinct())
        }
    }
}

internal fun recentlyOpenedAfterOriginalPageEdit(
    keys: List<String>,
    oldId: String,
    newId: String,
): List<String> {
    if (oldId == newId) return keys
    val oldKey = recentOriginalKey(oldId)
    if (oldKey !in keys) return keys
    val newKey = recentOriginalKey(newId)
    return keys.map { if (it == oldKey) newKey else it }.distinct()
}

/**
 * R86：按 [pages] 重排 / 旋转 / 省略页面后交出一份新的 PDF 字节。平台层必须
 * 校验源页数与来源页；PDF 读不出、被加密或写不出时返回 null，不交出半份文件。
 */
expect fun rewriteOriginalPdfPages(
    bytes: ByteArray,
    pages: List<OriginalPagePlacement>,
): ByteArray?

/**
 * R87：把这次从相册选的谱面照片裁边、转正后，按给定顺序接到原 PDF 末尾。
 * 原 PDF 的既有页面保持原样（仍由随后一次 [rewriteOriginalPdfPages] 统一重排）。
 * 任一张照片读不出、原 PDF 读不出或合并失败都返回 null，不交出半份工作 PDF。
 */
expect fun appendScannedPhotosToOriginalPdf(
    originalPdfBytes: ByteArray,
    jpegPages: List<ByteArray>,
    quarterTurns: List<Int>,
): ByteArray?
