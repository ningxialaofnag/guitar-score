package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * G-3：外文谱面信息（标题 / 作曲家）翻译。
 *
 * 原文永远保存在 [LibraryEntry] 里；译文只进独立的缓存，不改 MusicXML、不改
 * `UserLibrary`。显示模式由用户决定：
 * - [ORIGINAL]：只看原文（默认）；
 * - [BILINGUAL]：原文在上、译文在下；
 * - [TRANSLATED]：只显示译文，没有译文或翻译失败时退回原文。
 *
 * 翻译是纯附加信息：网络不可用、服务限流或返回坏数据时只记录失败数，原始内容照常显示。
 */
enum class MetadataTranslationMode(val wire: String, val label: String) {
    ORIGINAL("original", "原文"),
    BILINGUAL("bilingual", "中英对照"),
    TRANSLATED("translated", "只中文"),
}

val MetadataTranslationMode.hint: String
    get() = when (this) {
        MetadataTranslationMode.ORIGINAL -> "只显示谱面原文，不联网"
        MetadataTranslationMode.BILINGUAL -> "标题与作曲家：原文在上、译文在下；首次会联网翻译"
        MetadataTranslationMode.TRANSLATED -> "标题与作曲家只显示译文；失败时保留原文"
    }

internal fun metadataTranslationModeFromWire(value: String?): MetadataTranslationMode =
    MetadataTranslationMode.entries.firstOrNull { it.wire == value }
        ?: MetadataTranslationMode.ORIGINAL

/** 一首曲子的译文。null 表示该字段不需要翻译或翻译失败。 */
data class MetadataTranslation(
    val title: String? = null,
    val composer: String? = null,
)

/**
 * 随包五首示范曲的人工核对译文。内置曲目离线可用，并且避免机器把
 * 「Si menor」（B 小调）误译成「降B小调」这类会误导演奏者的结果。
 * 用户导入的曲目不走这张表，仍由在线翻译补齐。
 */
internal val bundledMetadataTranslations: Map<String, MetadataTranslation> = mapOf(
    "sor-op60-no1-c-major" to MetadataTranslation(
        title = "C大调练习曲（作品60号第1首）",
        composer = "费尔南多·索尔（1778–1839）",
    ),
    "giuliani-op1-no1-c-major" to MetadataTranslation(
        title = "C大调琶音练习曲（作品1号）",
        composer = "毛罗·朱利亚尼（1781–1829）",
    ),
    "tarrega-lagrima-e" to MetadataTranslation(
        title = "泪（前奏曲）",
        composer = "弗朗西斯科·塔雷加（1852–1909）",
    ),
    "tarrega-adelita-e-minor" to MetadataTranslation(
        title = "阿德丽塔（马祖卡舞曲）",
        composer = "弗朗西斯科·塔雷加（1852–1909）",
    ),
    "sor-b-minor-study" to MetadataTranslation(
        title = "B小调练习曲（据索尔）",
        composer = "费尔南多·索尔（1778–1839）",
    ),
)

/** 返回 MyMemory 的原始 JSON；网络/HTTP 失败或被取消返回 null（由调用方退回原文）。 */
expect fun fetchMetadataTranslationJson(text: String, isActive: () -> Boolean): String?

/**
 * 生成 MyMemory 请求 URL。`langpair` 用 autodetect，让标题/作曲家中的西语、意大利语
 * 等也能译成中文；所有参数按 RFC 3986 做 UTF-8 百分号编码。
 */
internal fun metadataTranslationRequestUrl(text: String): String {
    val encoded = percentEncodeQuery(text)
    return "https://api.mymemory.translated.net/get" +
        "?q=$encoded&langpair=autodetect%7Czh-CN"
}

private const val HEX = "0123456789ABCDEF"

internal fun percentEncodeQuery(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val value = byte.toInt() and 0xFF
        val ch = value.toChar()
        if (ch.isLetterOrDigit() && value < 128 || ch in "-._~") {
            append(ch)
        } else {
            append('%')
            append(HEX[value shr 4])
            append(HEX[value and 0x0F])
        }
    }
}

/** 翻译器抽象：测试注入假实现，平台实现只负责网络 I/O 与 JSON 解析。 */
fun interface MetadataTranslator {
    /** 返回译文；失败返回 null。调用方在后台线程调用。 */
    fun translate(text: String): String?
}

/**
 * R-1：可取消的翻译器。`isActive` 为 false 时，平台网络请求应尽快中止
 * （Android 断开连接、iOS 取消 NSURLSessionDataTask），而不是等超时跑完。
 */
fun interface CancellableMetadataTranslator {
    fun translate(text: String, isActive: () -> Boolean): String?
}

private class HttpMetadataTranslator : CancellableMetadataTranslator {
    override fun translate(text: String, isActive: () -> Boolean): String? =
        parseMetadataTranslationJson(fetchMetadataTranslationJson(text, isActive))
}

expect fun platformMetadataTranslator(): CancellableMetadataTranslator

internal fun defaultMetadataTranslator(): CancellableMetadataTranslator = HttpMetadataTranslator()

/** 是否需要翻译：含拉丁字母才发请求；已是中文/日文的文字不重复翻译。 */
internal fun needsMetadataTranslation(text: String): Boolean =
    text.any { it in 'A'..'Z' || it in 'a'..'z' } && !containsCjk(text)

private fun containsCjk(text: String): Boolean = text.any { ch ->
    ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' || ch in '\u3040'..'\u30FF'
}

/**
 * 取真正发给翻译服务的文本：把「姓名（1778–1839）」这类生卒年括号保留在译文后面。
 * MyMemory 的自动语言识别对混合全角括号/数字的整串会返回 403
 * （`PLEASE SELECT TWO DISTINCT LANGUAGES`），所以只发姓名部分，成功后拼回年份。
 */
private const val DATES_SUFFIX =
    "([（(][^()（）]*[0-9]{4}[^()（）]*[)）])\\s*$"

private fun translationParts(text: String): Pair<String, String> {
    val match = Regex(DATES_SUFFIX).find(text)
    if (match != null && match.range.first > 0) {
        val core = text.substring(0, match.range.first).trim()
        if (core.isNotEmpty()) return core to match.value
    }
    return text to ""
}

private fun translateMetadataTextField(
    text: String,
    translator: CancellableMetadataTranslator,
    isActive: () -> Boolean,
): String? {
    val (core, suffix) = translationParts(text)
    val translated = translator.translate(core, isActive) ?: return null
    return translated.trim() + suffix
}

/**
 * 从 MyMemory 响应里取 `responseData.translatedText`。
 * 不依赖 JSON 库：只按字段名取第一个字符串，并做 JSON 字符串反转义；取不到返回 null。
 */
internal fun parseMetadataTranslationJson(json: String?): String? {
    if (json.isNullOrBlank()) return null
    val statusMarker = "\"responseStatus\":"
    val statusStart = json.indexOf(statusMarker)
    if (statusStart >= 0) {
        val status = json.substring(statusStart + statusMarker.length)
            .takeWhile { it.isDigit() }
            .toIntOrNull()
        if (status != 200) return null
    }
    val dataIndex = json.indexOf("\"responseData\"")
    if (dataIndex < 0) return null
    val marker = "\"translatedText\":\""
    val start = json.indexOf(marker, dataIndex)
    if (start < 0) return null
    val out = StringBuilder()
    var i = start + marker.length
    while (i < json.length) {
        val ch = json[i]
        if (ch == '"') break
        if (ch == '\\' && i + 1 < json.length) {
            i += 1
            when (val esc = json[i]) {
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'u' -> {
                    if (i + 4 < json.length) {
                        val hex = json.substring(i + 1, i + 5)
                        val code = hex.toIntOrNull(16)
                        if (code != null) out.append(code.toChar())
                        i += 4
                    }
                }
                else -> out.append(esc)
            }
        } else {
            out.append(ch)
        }
        i += 1
    }
    val translated = out.toString().trim()
    if (translated.isEmpty()) return null
    val upper = translated.uppercase()
    if (upper.contains("PLEASE SELECT TWO DISTINCT LANGUAGES") ||
        upper.contains("INVALID LANGUAGE PAIR") ||
        upper.contains("QUERY LENGTH LIMIT EXCEEDED") ||
        upper.contains("MYMEMORY WARNING")
    ) {
        return null
    }
    return translated
}

data class MetadataTranslationBatch(
    val cache: Map<String, MetadataTranslation>,
    val attempted: Int,
    val failed: Int,
    /** 本批成功写入缓存的曲目数（只计真正补到译文的条目）。 */
    val translatedEntries: Int = 0,
)

/** 需要联网翻译且缓存里还没有的条目。纯中文/已有译文的条目不算缺口。 */
internal fun entriesNeedingMetadataTranslation(
    entries: List<LibraryEntry>,
    cache: Map<String, MetadataTranslation>,
): List<LibraryEntry> = entries.filter { entry ->
    entry.id !in cache &&
        (needsMetadataTranslation(entry.title) || needsMetadataTranslation(entry.composer))
}

/**
 * 逐首补齐缺失译文。每首最多调用 2 次（标题、作曲家）；同文复用本次结果。
 * 失败的字段保持 null，下一次进入非原文模式时会重试。
 */
internal fun translateMissingMetadata(
    entries: List<LibraryEntry>,
    cache: Map<String, MetadataTranslation>,
    translator: MetadataTranslator,
    onBatch: ((MetadataTranslationBatch) -> Unit)? = null,
): MetadataTranslationBatch =
    translateMissingMetadataCancellable(entries, cache, translator.asCancellable(), { true }, onBatch)

internal fun translateMissingMetadata(
    entries: List<LibraryEntry>,
    cache: Map<String, MetadataTranslation>,
    translator: MetadataTranslator,
    isActive: () -> Boolean,
    /**
     * 每完成一首就回传一个快照。调用方用它把已成功条目立即写入偏好存储；
     * 这样即使随后被取消/切回原文，已完成的译文也不会随这一批结果一起丢掉。
     */
    onBatch: ((MetadataTranslationBatch) -> Unit)? = null,
): MetadataTranslationBatch =
    translateMissingMetadataCancellable(entries, cache, translator.asCancellable(), isActive, onBatch)

/** 测试/非联网调用方的同步翻译器适配：不提供在途取消，只在请求之间检查 isActive。 */
private fun MetadataTranslator.asCancellable(): CancellableMetadataTranslator =
    CancellableMetadataTranslator { text, _ -> translate(text) }

internal fun translateMissingMetadataCancellable(
    entries: List<LibraryEntry>,
    cache: Map<String, MetadataTranslation>,
    translator: CancellableMetadataTranslator,
    isActive: () -> Boolean = { true },
    /**
     * 每完成一首就回传一个快照。调用方用它把已成功条目立即写入偏好存储；
     * 这样即使随后被取消/切回原文，已完成的译文也不会随这一批结果一起丢掉。
     */
    onBatch: ((MetadataTranslationBatch) -> Unit)? = null,
): MetadataTranslationBatch {
    val updated = cache.toMutableMap()
    var attempted = 0
    var failed = 0
    var translatedEntries = 0
    val seen = HashMap<String, String?>()
    for (entry in entries) {
        if (!isActive()) break
        if (updated.containsKey(entry.id)) continue
        var title: String? = null
        var composer: String? = null
        var entryFailed = false
        if (needsMetadataTranslation(entry.title)) {
            if (!isActive()) break
            attempted += 1
            title = seen.getOrPut("title:${entry.title}") {
                translateMetadataTextField(entry.title, translator, isActive)
            }
            if (title.isNullOrBlank()) {
                failed += 1
                entryFailed = true
                title = null
            } else {
                title = title.trim()
            }
        }
        if (needsMetadataTranslation(entry.composer)) {
            if (!isActive()) break
            attempted += 1
            composer = seen.getOrPut("composer:${entry.composer}") {
                translateMetadataTextField(entry.composer, translator, isActive)
            }
            if (composer.isNullOrBlank()) {
                failed += 1
                entryFailed = true
                composer = null
            } else {
                composer = composer.trim()
            }
        }
        // 任一需要的字段失败就不写缓存：本首全部按原文显示，下次进入非原文模式时重试。
        // 两个字段都不需要翻译时不写缓存，避免为纯中文条目占空间。
        if (!entryFailed && (title != null || composer != null)) {
            updated[entry.id] = MetadataTranslation(title = title, composer = composer)
            translatedEntries += 1
            onBatch?.invoke(
                MetadataTranslationBatch(
                    cache = updated.toMap(),
                    attempted = attempted,
                    failed = failed,
                    translatedEntries = translatedEntries,
                ),
            )
        }
    }
    return MetadataTranslationBatch(updated, attempted, failed, translatedEntries)
}

/** 按显示模式拼出标题：中英对照用换行分隔，原文永远在译文之前。 */
internal fun displayTranslatedTitle(
    entry: LibraryEntry,
    mode: MetadataTranslationMode,
    translation: MetadataTranslation?,
): String {
    val translated = translation?.title?.takeIf { it.isNotBlank() && it != entry.title }
    return when (mode) {
    MetadataTranslationMode.ORIGINAL -> entry.title
    MetadataTranslationMode.BILINGUAL ->
        translated?.let { "${entry.title}\n$it" } ?: entry.title
    MetadataTranslationMode.TRANSLATED ->
        translated ?: entry.title
    }
}

internal fun displayTranslatedComposer(
    entry: LibraryEntry,
    mode: MetadataTranslationMode,
    translation: MetadataTranslation?,
): String {
    val translated = translation?.composer?.takeIf { it.isNotBlank() && it != entry.composer }
    return when (mode) {
    MetadataTranslationMode.ORIGINAL -> entry.composer
    MetadataTranslationMode.BILINGUAL ->
        translated?.let { "${entry.composer}\n$it" } ?: entry.composer
    MetadataTranslationMode.TRANSLATED ->
        translated ?: entry.composer
    }
}

private const val CACHE_MAGIC = "MTR2"
private const val EMPTY_FIELD = "~"

/** 缓存是纯文本 TSV：`MTR1` 头，之后每行 `base64(id) base64(title) base64(composer)`。 */
@OptIn(ExperimentalEncodingApi::class)
internal fun encodeMetadataTranslationCache(cache: Map<String, MetadataTranslation>): String = buildString {
    appendLine(CACHE_MAGIC)
    for (id in cache.keys.sorted()) {
        val tr = cache.getValue(id)
        val titleBytes: ByteArray? = tr.title?.encodeToByteArray()
        val composerBytes: ByteArray? = tr.composer?.encodeToByteArray()
        val t: String = if (titleBytes == null) EMPTY_FIELD else Base64.Default.encode(titleBytes)
        val c: String = if (composerBytes == null) EMPTY_FIELD else Base64.Default.encode(composerBytes)
        appendLine("${Base64.Default.encode(id.encodeToByteArray())}\t$t\t$c")
    }
}

@OptIn(ExperimentalEncodingApi::class)
internal fun decodeMetadataTranslationCache(text: String?): Map<String, MetadataTranslation> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }
        require(lines.firstOrNull() == CACHE_MAGIC)
        val result = LinkedHashMap<String, MetadataTranslation>()
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            require(parts.size == 3)
            val id = Base64.Default.decode(parts[0]).decodeToString()
            val title = parts[1].takeIf { it != EMPTY_FIELD }
                ?.let { Base64.Default.decode(it).decodeToString() }
            val composer = parts[2].takeIf { it != EMPTY_FIELD }
                ?.let { Base64.Default.decode(it).decodeToString() }
            result[id] = MetadataTranslation(title = title, composer = composer)
        }
        result
    }.getOrDefault(emptyMap())
}
