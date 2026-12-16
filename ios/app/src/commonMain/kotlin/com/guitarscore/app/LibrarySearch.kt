package com.guitarscore.app

/**
 * 乐谱库搜索归一化：忽略大小写与常见拉丁重音。
 *
 * 作曲家 `Tárrega` 用键盘输入 `Tarrega` 也要能搜到；中文、数字、下划线原样保留。
 */
internal fun librarySearchText(input: String): String = buildString {
    for (ch in input.lowercase()) {
        append(
            when (ch) {
                'á', 'à', 'â', 'ä', 'ã', 'å' -> 'a'
                'é', 'è', 'ê', 'ë' -> 'e'
                'í', 'ì', 'î', 'ï' -> 'i'
                'ó', 'ò', 'ô', 'ö', 'õ' -> 'o'
                'ú', 'ù', 'û', 'ü' -> 'u'
                'ñ' -> 'n'
                'ç' -> 'c'
                'ý', 'ÿ' -> 'y'
                'ß' -> 's'
                else -> ch
            },
        )
    }
}
