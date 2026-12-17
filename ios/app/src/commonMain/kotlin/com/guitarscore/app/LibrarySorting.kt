package com.guitarscore.app

/**
 * R30：曲库排序按用户此刻**看得见**的标题 / 作曲家比较。
 *
 * 之前一直按隐藏的原文比较：切到「中英对照」或「只中文」后，卡片按中文显示，
 * 顺序却仍是西语原文顺序。现在标题与作曲家都取 card 上实际显示的那一段，
 * 再交给平台本地化比较（iOS 的 localizedStandardCompare / Android 与 JVM 的 Collator）。
 */
internal fun sortLibraryEntries(
    entries: List<LibraryEntry>,
    sort: LibrarySort,
    translationMode: MetadataTranslationMode,
    translations: Map<String, MetadataTranslation>,
    recentlyOpened: List<String>,
    compareText: (String, String) -> Int = ::libraryLocaleCompare,
): List<LibraryEntry> {
    val recentRank = recentlyOpened.withIndex().associate { it.value to it.index }

    fun byTitle(a: LibraryEntry, b: LibraryEntry): Int {
        val left = librarySortText(libraryCardTitle(a, translationMode, translations[a.id]))
        val right = librarySortText(libraryCardTitle(b, translationMode, translations[b.id]))
        val compared = compareText(left, right)
        return if (compared != 0) compared else a.id.compareTo(b.id)
    }

    fun byComposer(a: LibraryEntry, b: LibraryEntry): Int {
        val left = librarySortText(libraryCardComposer(a, translationMode, translations[a.id]))
        val right = librarySortText(libraryCardComposer(b, translationMode, translations[b.id]))
        val compared = compareText(left, right)
        return if (compared != 0) compared else byTitle(a, b)
    }

    return entries.sortedWith(Comparator { a, b ->
        when (sort) {
            LibrarySort.RECENT -> {
                val left = recentRank[recentScoreKey(a.id)] ?: Int.MAX_VALUE
                val right = recentRank[recentScoreKey(b.id)] ?: Int.MAX_VALUE
                if (left != right) left.compareTo(right) else byTitle(a, b)
            }
            LibrarySort.TITLE -> byTitle(a, b)
            LibrarySort.COMPOSER -> byComposer(a, b)
        }
    })
}

/** 原谱没有作曲家：按标题排与按作曲家排都按用户看到的名字排；最近打开优先。 */
internal fun sortOriginalEntries(
    originals: List<OriginalEntry>,
    sort: LibrarySort,
    recentlyOpened: List<String>,
    compareText: (String, String) -> Int = ::libraryLocaleCompare,
): List<OriginalEntry> {
    val recentRank = recentlyOpened.withIndex().associate { it.value to it.index }

    fun byName(a: OriginalEntry, b: OriginalEntry): Int {
        val left = librarySortText(originalCardTitle(a))
        val right = librarySortText(originalCardTitle(b))
        val compared = compareText(left, right)
        return if (compared != 0) compared else a.id.compareTo(b.id)
    }

    return originals.sortedWith(Comparator { a, b ->
        if (sort == LibrarySort.RECENT) {
            val left = recentRank[recentOriginalKey(a.id)] ?: Int.MAX_VALUE
            val right = recentRank[recentOriginalKey(b.id)] ?: Int.MAX_VALUE
            if (left != right) left.compareTo(right) else byName(a, b)
        } else {
            byName(a, b)
        }
    })
}

/** 去掉大小写与重音；比较本身尊重显示语言（中文按系统排序规则）。 */
private fun librarySortText(text: String): String = librarySearchText(text.trim())

/**
 * 平台本地化比较：iOS 与系统「文件」一样用 localizedStandardCompare，
 * Android / JVM 用中文 Collator。只在全 App 的中文界面上使用。
 */
internal expect fun libraryLocaleCompare(a: String, b: String): Int
