package com.guitarscore.app

/**
 * 用户从 App 导出 MusicXML 的结果：系统的「保存到文件」面板取消与失败要分开处理，
 * 界面在取消时不提示、失败时给重试提示。回调在平台主线程触发。
 */
enum class ScoreExportResult { SAVED, CANCELLED, FAILED }

/**
 * 平台缝：把一份 MusicXML 交给系统的「保存到文件」面板。
 *
 * - iOS：先写临时文件，再弹 `UIDocumentPickerViewController(forExportingURLs:asCopy:)`，
 *   用户可存进「文件」App 的任意位置；
 * - Android：`ACTION_CREATE_DOCUMENT`（SAF，用户选目录与文件名，不需要存储权限）；
 * - jvm：只用于单元测试，写进临时目录当作已保存。
 *
 * 取消也会回调（[ScoreExportResult.CANCELLED]）。
 */
expect fun exportMusicXmlFile(
    fileName: String,
    bytes: ByteArray,
    onResult: (ScoreExportResult) -> Unit,
)

/** 文件名主体（不含 `.musicxml`）的最大字符数；过长在多数系统上会被截断或拒绝。 */
const val MAX_EXPORT_NAME_CHARS = 60

/**
 * 导出建议文件名：`<名字>.musicxml`。
 *
 * 名字依次取：乐谱标题（[title]）→ 来源文件名去扩展名（[sourceName]，如
 * `n24-app-p01.png` → `n24-app-p01`）→ [fallbackId]；前一个清洗后为空才用下一个。
 * 清洗规则：路径分隔符与 Windows 不能用的字符（`\ / : * ? " < > |`）以及控制字符
 * 换成 `_`，去掉首尾空白与首尾的点，超过 [MAX_EXPORT_NAME_CHARS] 截断（不劈开代理对）。
 * 任何输入都至少得到一个安全的 `guitar-score.musicxml`，不会产生空名、目录或隐藏文件。
 * 名字若已带 `.musicxml` / `.xml` 后缀则不重复添加。
 */
fun musicXmlExportFileName(title: String?, sourceName: String?, fallbackId: String?): String {
    val candidates = listOf(
        title?.let(::stripScoreExtension),
        sourceName?.let { stripFileExtension(stripScoreExtension(it)) },
        fallbackId,
    )
    for (candidate in candidates) {
        val cleaned = sanitizeExportBaseName(candidate.orEmpty())
        if (cleaned.isNotEmpty()) return "$cleaned.musicxml"
    }
    return "guitar-score.musicxml"
}

private val SCORE_EXTENSIONS = listOf(".musicxml", ".xml")

private fun stripScoreExtension(value: String?): String {
    val text = value?.trim().orEmpty()
    val lower = text.lowercase()
    val extension = SCORE_EXTENSIONS.firstOrNull { lower.endsWith(it) } ?: return text
    return text.dropLast(extension.length)
}

/** 只用来源文件名兜底时去掉任意一段短扩展名（`p01.png` → `p01`），标题不走这里。 */
private fun stripFileExtension(value: String): String {
    val text = value.trim()
    val dot = text.lastIndexOf('.')
    if (dot <= 0) return text
    val extension = text.substring(dot + 1)
    if (extension.isEmpty() || extension.length > 6) return text
    if (!extension.all { it.isLetterOrDigit() }) return text
    return text.substring(0, dot)
}

private fun sanitizeExportBaseName(raw: String): String {
    val replaced = buildString {
        for (ch in raw) {
            when {
                ch.code < 0x20 || ch.code == 0x7F -> append('_')
                ch in "\\/:*?\"<>|" -> append('_')
                else -> append(ch)
            }
        }
    }
    var name = replaced
    while (name.isNotEmpty() && (name.first().isWhitespace() || name.first() == '.')) name = name.drop(1)
    while (name.isNotEmpty() && (name.last().isWhitespace() || name.last() == '.')) name = name.dropLast(1)
    if (name.length > MAX_EXPORT_NAME_CHARS) {
        name = name.take(MAX_EXPORT_NAME_CHARS)
        if (name.isNotEmpty() && name.last().isHighSurrogate()) name = name.dropLast(1)
        while (name.isNotEmpty() && (name.last().isWhitespace() || name.last() == '.')) name = name.dropLast(1)
    }
    return name
}
