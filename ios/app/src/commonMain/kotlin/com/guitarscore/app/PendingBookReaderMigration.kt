package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.io.encoding.Base64

/**
 * R137：原谱补页时新的一页还没识别结果，整本谱不能立刻重合成，R136 的页号/note_id
 * 迁移没有新整本可对照。先把「改前整本」和「当前每张原谱页来自改前第几页」存下来；
 * 等新页识别完、整本真正写回时再算同一份 [BookPageReaderMap] 并搬阅读状态。
 *
 * `baselineSourceByCurrentPage[i]` 是当前第 i 张原谱页在改前原谱里的页码；
 * null 表示这张页是改前之后补入的（它没有旧书签/旧指法可跟）。
 */
internal data class PendingBookReaderMigration(
    val bookScoreId: String,
    val oldBookXml: String,
    val oldPageCount: Int,
    val baselineSourceByCurrentPage: List<Int?>,
)

private const val PENDING_BOOK_MIGRATION_HEADER = "GBR1"

internal fun encodePendingBookReaderMigration(migration: PendingBookReaderMigration): String =
    buildString {
        appendLine(PENDING_BOOK_MIGRATION_HEADER)
        appendLine(Base64.UrlSafe.encode(migration.bookScoreId.encodeToByteArray()))
        appendLine(migration.oldPageCount)
        appendLine(migration.baselineSourceByCurrentPage.joinToString(",") { it?.toString() ?: "-" })
        append(Base64.UrlSafe.encode(migration.oldBookXml.encodeToByteArray()))
    }

/**
 * 只接受完整、自洽的本地待办：坏字节、坏页表或不完整的 XML 都当作没有待办，
 * 不让一个损坏的内部缓存挡住用户打开曲谱。
 */
internal fun decodePendingBookReaderMigration(text: String?): PendingBookReaderMigration? {
    if (text.isNullOrBlank()) return null
    val lines = text.split('\n').toMutableList()
    while (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
    if (lines.size != 5 || lines[0] != PENDING_BOOK_MIGRATION_HEADER) return null
    val bookScoreId = runCatching {
        Base64.UrlSafe.decode(lines[1]).decodeToString()
    }.getOrNull()?.takeIf { isSafeScoreId(it) } ?: return null
    val oldPageCount = lines[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
    val sourceTokens = lines[3].split(',')
    if (sourceTokens.isEmpty() || sourceTokens.any { it.isEmpty() }) return null
    val sources = ArrayList<Int?>(sourceTokens.size)
    val used = HashSet<Int>()
    for (token in sourceTokens) {
        if (token == "-") {
            sources += null
            continue
        }
        val source = token.toIntOrNull() ?: return null
        if (source !in 0 until oldPageCount || !used.add(source)) return null
        sources += source
    }
    val oldBookXml = runCatching {
        Base64.UrlSafe.decode(lines[4]).decodeToString()
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
    return PendingBookReaderMigration(
        bookScoreId = bookScoreId,
        oldBookXml = oldBookXml,
        oldPageCount = oldPageCount,
        baselineSourceByCurrentPage = sources,
    )
}

internal fun readPendingBookReaderMigration(
    library: UserLibrary,
    bookScoreId: String,
): PendingBookReaderMigration? = runCatching {
    library.readPendingBookMigration(bookScoreId)
        ?.decodeToString()
        ?.let(::decodePendingBookReaderMigration)
        ?.takeIf { it.bookScoreId == bookScoreId }
}.getOrNull()

/**
 * 交给 [bookPageReaderMapAfterOriginalPageEdit] 的改前→当前页表。补入页用旧页数之后
 * 的合成来源号占位，确保不会撞到任何旧页；它们不参与旧书签/旧音符的映射。
 */
internal fun pendingBaselinePlacements(
    oldPageCount: Int,
    baselineSourceByCurrentPage: List<Int?>,
): List<OriginalPagePlacement> {
    var nextAddedSource = oldPageCount
    return baselineSourceByCurrentPage.map { source ->
        OriginalPagePlacement(source ?: nextAddedSource++)
    }
}

/**
 * 整本真正重合成后，消费改前留下的待办：以改前整本和当前整本重新算页映射/note_id
 * 映射，搬书签、位置、滚动、半页和 GSF1，全部写好后才删待办，允许失败后下次重试。
 */
internal fun applyPendingBookReaderMigration(
    library: UserLibrary,
    settings: ScoreAnnotationSettings,
    bookScoreId: String,
): BookReaderStateMigrationReport? {
    val pending = readPendingBookReaderMigration(library, bookScoreId) ?: return null
    val oldScore = runCatching {
        MusicXmlScoreParser().parse(
            pending.oldBookXml.encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
    }.getOrNull() ?: return null
    val newScore = library.readScore(bookScoreId) ?: return null
    val map = runCatching {
        bookPageReaderMapAfterOriginalPageEdit(
            oldScore,
            newScore,
            pendingBaselinePlacements(pending.oldPageCount, pending.baselineSourceByCurrentPage),
            annotation = settings.load(),
            editOps = decodeFingeringEditLog(settings.loadFingeringEditLog(bookScoreId)),
        )
    }.getOrNull() ?: return null
    val report = migrateLinkedBookReaderStateAfterPageEdit(settings, bookScoreId, map)
    library.deletePendingBookMigration(bookScoreId)
    return report
}
