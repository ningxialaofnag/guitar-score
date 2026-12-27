package com.guitarscore.app

import com.guitarscore.contract.Event
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Score
import com.guitarscore.core.layout.AnnotationLevel

/**
 * R136：原谱「整理页面」后，整本指法谱沿用同一 score_id（R135），但它的内容、
 * 分页与音符编号都随新页序变了。按页号记的书签 / 续读页 / 页内滚动 / 半页分隔
 * 和按 note id 记的 GSF1 指法日志不能继续停在旧数值上：
 * - [retained] 把旧排版页映射到新排版页（内容同一页）；
 * - [fallback] 给被移除页的续读位置一个还在的落点；
 * - [noteIds] 把旧整本里的音符 id 对应到新整本里的同一音。
 *
 * 一张原谱页可能自然溢出成多张排版页，所以映射按「原谱页内相对小节」找新页，
 * 不是按原谱页号直接套。
 */
internal data class BookPageReaderMap(
    val oldLayoutPageCount: Int,
    val newLayoutPageCount: Int,
    val retained: Map<Int, Int>,
    val fallback: Map<Int, Int>,
    val noteIds: Map<String, String>,
    val noteIdsComplete: Boolean,
)

/**
 * 从改前/改后两份已解析整本谱和页面来源表算出阅读数据映射。
 * 读不出可比较的排版或小节时返回 null，调用方不改任何用户状态。
 */
internal fun bookPageReaderMapAfterOriginalPageEdit(
    oldBook: Score,
    newBook: Score,
    pages: List<OriginalPagePlacement>,
    annotation: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    editOps: List<FingeringEditOp> = emptyList(),
): BookPageReaderMap? {
    val oldStarts = bookPageStartMeasures(oldBook)
    val newStarts = bookPageStartMeasures(newBook)
    if (oldStarts.isEmpty() || newStarts.isEmpty()) return null
    val oldLayout = runCatching {
        ScoreDocumentBuilder.pageMappingLayout(oldBook, annotation, editOps)
    }.getOrNull()
        ?: return null
    val newLayout = runCatching {
        ScoreDocumentBuilder.pageMappingLayout(newBook, annotation, editOps)
    }.getOrNull()
        ?: return null
    val oldLayoutCount = oldLayout.pages.size
    val newLayoutCount = newLayout.pages.size
    if (oldLayoutCount <= 0 || newLayoutCount <= 0) return null

    val oldPageStarts = layoutStartsForOriginalPages(oldBook, oldLayout, oldStarts) ?: return null
    val newPageStarts = layoutStartsForOriginalPages(newBook, newLayout, newStarts) ?: return null
    val newIndexBySource = pages.withIndex().associate { (index, page) -> page.sourceIndex to index }
    val retained = LinkedHashMap<Int, Int>()
    val fallback = LinkedHashMap<Int, Int>()

    for (oldOriginalPage in oldStarts.indices) {
        val oldRangeStart = oldPageStarts[oldOriginalPage].coerceIn(0, oldLayoutCount)
        val oldRangeEnd = oldPageStarts
            .getOrElse(oldOriginalPage + 1) { oldLayoutCount }
            .coerceIn(oldRangeStart, oldLayoutCount)
        if (oldRangeStart >= oldRangeEnd) continue

        val newIndex = newIndexBySource[oldOriginalPage]
        val newRangeStart = newIndex?.let { newPageStarts.getOrNull(it) }?.coerceIn(0, newLayoutCount)
        val newRangeEnd = newIndex?.let {
            newPageStarts.getOrElse(it + 1) { newLayoutCount }.coerceIn(newRangeStart ?: 0, newLayoutCount)
        }
        if (newIndex == null || newRangeStart == null || newRangeEnd == null ||
            newRangeStart >= newRangeEnd
        ) {
            // 这张原谱页被移除了：续读位置落到最近一张保留谱面的起始排版页，其余页状态丢弃。
            val nearestNewOriginal = originalPageAfterEdit(oldStarts.size, pages, oldOriginalPage)
            val destination = newPageStarts.getOrNull(nearestNewOriginal)?.coerceIn(0, newLayoutCount - 1) ?: 0
            for (oldPage in oldRangeStart until oldRangeEnd) fallback[oldPage] = destination
            continue
        }

        val destination = newStarts[newIndex]
        for (oldPage in oldRangeStart until oldRangeEnd) {
            val firstMeasure = oldLayout.pages.getOrNull(oldPage)
                ?.systems?.firstOrNull()?.measure_span?.from
            val relativeMeasure = firstMeasure?.minus(oldStarts[oldOriginalPage])
            val targetMeasure = relativeMeasure?.plus(destination)
            val mapped = if (targetMeasure != null) {
                newLayout.pages.indexOfFirst { page ->
                    page.systems.any { system ->
                        system.measure_span.from <= targetMeasure && targetMeasure <= system.measure_span.to
                    }
                }.takeIf { it >= 0 && it in newRangeStart until newRangeEnd }
            } else {
                null
            }
            if (mapped != null) {
                retained[oldPage] = mapped
            } else {
                // 无法按小节辨认时只给续读位置一个保守落点，书签/滚动不套到不确定的页。
                fallback[oldPage] = newRangeStart
            }
        }
    }

    val notePair = mapBookNoteIds(oldStarts, newStarts, oldBook, newBook, newIndexBySource)
    return BookPageReaderMap(
        oldLayoutPageCount = oldLayoutCount,
        newLayoutPageCount = newLayoutCount,
        retained = retained,
        fallback = fallback,
        noteIds = notePair.first,
        noteIdsComplete = notePair.second,
    )
}

/** 每一张原谱页在真实排版里的起始页。与 `originalPageToLayoutPage` 的旧行为一致。 */
private fun layoutStartsForOriginalPages(
    score: Score,
    layout: LayoutResult,
    starts: List<Int>,
): IntArray? {
    if (starts.size <= 1) return IntArray(starts.size)
    val result = originalPageToLayoutPage(score, layout)
    return result.takeIf { it.size == starts.size }
}

/**
 * 以「原谱页 → 页内小节 → voice → 音符内容」对照改前/改后整本。
 * 两份谱都来自同一个 MusicXmlWriter 的读回结果。MusicXML 重排会让同一 onset 的和弦
 * 成员按新的 note_id 次序排列（R162：n1-3-10 与 n1-3-9 交换），所以不能按数组下标
 * 比较事件；用 onset、时值、音高与休止属性作内容键，组内按出现次数一一对应。
 * 任何一处内容对不上（或数量不同）都把整份标成不完整，调用方不拿半份映射去改指法日志。
 */
private fun mapBookNoteIds(
    oldStarts: List<Int>,
    newStarts: List<Int>,
    oldBook: Score,
    newBook: Score,
    newIndexBySource: Map<Int, Int>,
): Pair<Map<String, String>, Boolean> {
    val result = LinkedHashMap<String, String>()
    var complete = true
    for (oldOriginal in oldStarts.indices) {
        val newOriginal = newIndexBySource[oldOriginal] ?: continue
        val oldFrom = oldStarts[oldOriginal]
        val oldTo = oldStarts.getOrElse(oldOriginal + 1) { oldBook.measures.size }
        val newFrom = newStarts.getOrNull(newOriginal) ?: run {
            complete = false
            continue
        }
        val newTo = newStarts.getOrElse(newOriginal + 1) { newBook.measures.size }
        val oldMeasures = oldBook.measures.subList(oldFrom, oldTo.coerceAtMost(oldBook.measures.size))
        val newMeasures = newBook.measures.subList(newFrom, newTo.coerceAtMost(newBook.measures.size))
        if (oldMeasures.size != newMeasures.size) {
            complete = false
            continue
        }
        for ((oldMeasure, newMeasure) in oldMeasures.zip(newMeasures)) {
            if (oldMeasure.voices.size != newMeasure.voices.size) {
                complete = false
                continue
            }
            for (oldVoice in oldMeasure.voices) {
                val newVoice = newMeasure.voices.singleOrNull { voice ->
                    voice.voice_index == oldVoice.voice_index &&
                        voice.part_id == oldVoice.part_id &&
                        voice.staff_index == oldVoice.staff_index
                }
                if (newVoice == null || oldVoice.events.size != newVoice.events.size) {
                    complete = false
                    continue
                }
                val candidatesByContent = newVoice.events
                    .groupBy { it.bookNoteIdentity() }
                    .mapValues { (_, events) -> events.toMutableList() }
                val nextCandidate = HashMap<BookNoteIdentity, Int>()
                for (before in oldVoice.events) {
                    val key = before.bookNoteIdentity()
                    val candidateIndex = nextCandidate[key] ?: 0
                    val after = candidatesByContent[key]?.getOrNull(candidateIndex)
                    if (after == null) {
                        complete = false
                    } else {
                        nextCandidate[key] = candidateIndex + 1
                        result[before.note_id] = after.note_id
                    }
                }
            }
        }
    }
    return result to complete
}

/**
 * D-004：小节换序、整体平移后仍保持同一音乐含义的字段。note_id、小节下标、和弦/连音线
 * 引用和符尾分组会随重新编号变化，不能当身份；onset 与音高、时值、休止、装饰音
 * 及延音起止才能说明是同一个演奏事件。内容键相同的多个事件按原顺序一一配对，不重复使用新音。
 */
private data class BookNoteIdentity(
    val onsetTick: Long,
    val durationTick: Long,
    val pitchMidi: Int?,
    val isRest: Boolean,
    val isGrace: Boolean,
    val isTieStart: Boolean,
    val isTieStop: Boolean,
    val isChordMember: Boolean,
)

private fun Event.bookNoteIdentity() = BookNoteIdentity(
    onsetTick = onset_tick,
    durationTick = duration_tick,
    pitchMidi = pitch_midi,
    isRest = is_rest,
    isGrace = is_grace,
    isTieStart = tie?.is_tie_start == true,
    isTieStop = tie?.is_tie_stop == true,
    isChordMember = chord_id != null,
)

// ── 四张按页记的阅读表和一张按 note id 记的指法日志 ─────────────────────────

internal fun readerBookmarksAfterBookPageEdit(
    all: Map<String, Set<Int>>,
    bookScoreId: String,
    map: BookPageReaderMap,
): Map<String, Set<Int>> {
    val before = all[bookScoreId] ?: return all
    val moved = before.mapNotNull { page -> map.retained[page] }.toSet()
    val next = LinkedHashMap(all)
    if (moved.isEmpty()) next.remove(bookScoreId) else next[bookScoreId] = moved
    return if (next == all) all else next
}

internal fun readerPositionsAfterBookPageEdit(
    all: Map<String, Int>,
    bookScoreId: String,
    map: BookPageReaderMap,
): Map<String, Int> {
    val before = all[bookScoreId] ?: return all
    val moved = map.retained[before] ?: map.fallback[before] ?: return all
    if (moved == before) return all
    return LinkedHashMap(all).apply { this[bookScoreId] = moved }
}

internal fun readerScrollsAfterBookPageEdit(
    all: Map<String, Map<Int, ReaderPageScroll>>,
    bookScoreId: String,
    map: BookPageReaderMap,
): Map<String, Map<Int, ReaderPageScroll>> {
    val before = all[bookScoreId] ?: return all
    val moved = LinkedHashMap<Int, ReaderPageScroll>()
    for ((page, value) in before) {
        val destination = map.retained[page] ?: continue
        moved[destination] = value
    }
    val next = LinkedHashMap(all)
    if (moved.isEmpty()) next.remove(bookScoreId) else next[bookScoreId] = moved
    return if (next == all) all else next
}

internal fun readerHalfPageSplitsAfterBookPageEdit(
    all: Map<String, Map<Int, Float>>,
    bookScoreId: String,
    map: BookPageReaderMap,
): Map<String, Map<Int, Float>> {
    val before = all[bookScoreId] ?: return all
    val moved = LinkedHashMap<Int, Float>()
    for ((page, value) in before) {
        val destination = map.retained[page] ?: continue
        // 分隔线描述「这一页 → 它的下一页」。只有这两张仍然相邻，原分隔才有意义。
        val oldNext = map.retained[page + 1] ?: continue
        if (oldNext != destination + 1) continue
        moved[destination] = value
    }
    val next = LinkedHashMap(all)
    if (moved.isEmpty()) next.remove(bookScoreId) else next[bookScoreId] = moved
    return if (next == all) all else next
}

internal fun fingeringOpsAfterBookPageEdit(
    ops: List<FingeringEditOp>,
    map: BookPageReaderMap,
): List<FingeringEditOp> {
    if (ops.isEmpty() || !map.noteIdsComplete || map.noteIds.isEmpty()) return ops
    val moved = ArrayList<FingeringEditOp>(ops.size)
    for (op in ops) {
        val newId = map.noteIds[op.noteId] ?: continue
        if (newId == op.noteId) {
            moved += op
            continue
        }
        moved += when (op) {
            is FingeringEditOp.Apply -> op.copy(noteId = newId)
            is FingeringEditOp.Lock -> op.copy(noteId = newId)
            is FingeringEditOp.Unlock -> op.copy(noteId = newId)
            is FingeringEditOp.RightFinger -> op.copy(noteId = newId)
        }
    }
    return moved
}

private val FingeringEditOp.noteId: String
    get() = when (this) {
        is FingeringEditOp.Apply -> noteId
        is FingeringEditOp.Lock -> noteId
        is FingeringEditOp.Unlock -> noteId
        is FingeringEditOp.RightFinger -> noteId
    }

internal data class BookReaderStateMigrationReport(
    val bookmarks: Boolean = false,
    val position: Boolean = false,
    val scrolls: Boolean = false,
    val halfPageSplits: Boolean = false,
    val fingeringOps: Boolean = false,
    /** D-004：结构不够一一对应时整份旧日志原样保留，回执必须说明这次没有迁移它。 */
    val fingeringOpsNotMigrated: Boolean = false,
) {
    val any: Boolean get() = bookmarks || position || scrolls || halfPageSplits || fingeringOps
}

/**
 * 把一份整本 id 下的五类随页用户数据按 [map] 重写。只动这一本，其它曲目、原谱的
 * 表项原样保留；没有旧表项或没有变化就不写。返回哪几类真的改过，给保存回执用。
 */
internal fun migrateLinkedBookReaderStateAfterPageEdit(
    settings: ScoreAnnotationSettings,
    bookScoreId: String,
    map: BookPageReaderMap,
): BookReaderStateMigrationReport {
    val beforeBookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks())
    val afterBookmarks = readerBookmarksAfterBookPageEdit(beforeBookmarks, bookScoreId, map)
    if (afterBookmarks != beforeBookmarks) {
        settings.saveReaderBookmarks(encodeReaderBookmarks(afterBookmarks))
    }

    val beforePositions = decodeReaderPositions(settings.loadReaderPositions())
    val afterPositions = readerPositionsAfterBookPageEdit(beforePositions, bookScoreId, map)
    if (afterPositions != beforePositions) settings.saveReaderPositions(encodeReaderPositions(afterPositions))

    val beforeScrolls = decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())
    val afterScrolls = readerScrollsAfterBookPageEdit(beforeScrolls, bookScoreId, map)
    if (afterScrolls != beforeScrolls) {
        settings.saveReaderScrollPreferences(encodeReaderScrollPreferences(afterScrolls))
    }

    val beforeSplits = decodeReaderHalfPageSplits(settings.loadHalfPageSplits())
    val afterSplits = readerHalfPageSplitsAfterBookPageEdit(beforeSplits, bookScoreId, map)
    if (afterSplits != beforeSplits) {
        settings.saveHalfPageSplits(encodeReaderHalfPageSplits(afterSplits))
    }

    val beforeOps = decodeFingeringEditLog(settings.loadFingeringEditLog(bookScoreId))
    val fingeringCanMap = map.noteIdsComplete && map.noteIds.isNotEmpty()
    val afterOps = fingeringOpsAfterBookPageEdit(beforeOps, map)
    var fingeringSaved = false
    if (afterOps != beforeOps) {
        val nextText = if (afterOps.isEmpty()) null else encodeFingeringEditLog(afterOps)
        fingeringSaved = settings.saveFingeringEditLog(bookScoreId, nextText)
    }
    return BookReaderStateMigrationReport(
        bookmarks = afterBookmarks != beforeBookmarks,
        position = afterPositions != beforePositions,
        scrolls = afterScrolls != beforeScrolls,
        halfPageSplits = afterSplits != beforeSplits,
        fingeringOps = fingeringSaved,
        fingeringOpsNotMigrated = beforeOps.isNotEmpty() && !fingeringCanMap,
    )
}
