package com.guitarscore.app

/**
 * 用户从 App 把文件导出到系统「保存到文件」面板的结果：取消与失败要分开处理，
 * 界面在取消时不提示、失败时给重试提示。回调在平台主线程触发。
 */
enum class ScoreExportResult { SAVED, CANCELLED, FAILED }

/**
 * 一次系统「保存到文件」的回执。
 *
 * [savedName] 是系统回调里最终落盘的文件名。用户可以在保存面板里改名，系统也可能
 * 自动调整扩展名；不能拿调用方请求的建议文件名冒充实际文件名。只有保存成功时才有值。
 */
data class ScoreExportOutcome(
    val result: ScoreExportResult,
    val savedName: String? = null,
)

/**
 * 平台缝：把一份文件交给系统的「保存到文件」面板（MusicXML、原谱 PDF、整库备份共用）。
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
    onResult: (ScoreExportOutcome) -> Unit,
)

/**
 * 成功回执里展示的实际文件名：优先用系统回来的名字；旧平台实现或异常空值回退到
 * 建议名。只用于界面文案，不参与任何路径拼接。
 */
fun exportedFileName(outcome: ScoreExportOutcome, suggestedName: String): String =
    outcome.savedName?.trim()?.takeIf { it.isNotEmpty() } ?: suggestedName

/** 曲库/原谱查看器共用的导出成功回执。 */
fun exportedFileSavedMessage(outcome: ScoreExportOutcome, suggestedName: String): String =
    "已导出 ${exportedFileName(outcome, suggestedName)}；可在「文件」App 里查看。"

/**
 * 带批注 PDF 副本的默认文件名：原谱是中性的「名.pdf」或相册图片「名.jpg / 名.png」
 * 都先去掉自己的扩展名，再加「-批注」并输出 `.pdf`；不是已知原谱扩展名的点（如
 * `Op. 10`）保留原名。结果始终以 `.pdf` 结尾。
 */
fun annotatedOriginalPdfExportFileName(originalName: String): String {
    val leaf = originalName.substringAfterLast('/').substringAfterLast('\\').trim()
    val dot = leaf.lastIndexOf('.')
    val extension = if (dot >= 0) leaf.substring(dot + 1).lowercase() else ""
    val withoutOriginalExtension =
        if (extension in ANNOTATED_EXPORT_SOURCE_EXTENSIONS) leaf.substring(0, dot) else leaf
    val suffix = "-批注"
    var stem = sanitizeExportBaseName(withoutOriginalExtension).ifBlank { "原谱" }
    val maxStem = MAX_EXPORT_NAME_CHARS - suffix.length
    if (stem.length > maxStem) {
        stem = stem.take(maxStem)
        if (stem.isNotEmpty() && stem.last().isHighSurrogate()) stem = stem.dropLast(1)
        while (stem.isNotEmpty() && (stem.last().isWhitespace() || stem.last() == '.')) {
            stem = stem.dropLast(1)
        }
    }
    return "${stem.ifBlank { "原谱" }}$suffix.pdf"
}

/** 原谱可能的扩展名：PDF 或系统导入的图片；只剥这些，不把名字里普通的点当扩展名。 */
private val ANNOTATED_EXPORT_SOURCE_EXTENSIONS = setOf(
    "pdf", "png", "jpg", "jpeg", "webp", "heic", "heif", "tif", "tiff", "bmp", "gif",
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
