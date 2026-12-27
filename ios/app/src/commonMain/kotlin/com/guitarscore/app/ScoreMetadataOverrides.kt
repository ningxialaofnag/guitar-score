package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R21：用户导入乐谱的曲名 / 作曲家覆盖。
 *
 * 导入文件的元数据经常是空、英文文件名或「识别乐谱」；识别流程又没有让用户命名。
 * 这里只覆盖**曲库显示用的元数据**，不改原始 MusicXML、不改 id，也不动排版。
 * 字段为 null 表示沿用原乐谱的值；空字符串是用户有意清空（作曲家可以为空）。
 */
data class ScoreMetadataOverride(
    val title: String? = null,
    val composer: String? = null,
) {
    val isEmpty: Boolean get() = title == null && composer == null
}

const val SCORE_METADATA_OVERRIDE_FORMAT: String = "GSMI1"
const val MAX_SCORE_METADATA_FIELD_LENGTH: Int = 120

/**
 * 用户输入 → 相对原乐谱的覆盖。曲名为空时返回 null（调用方应先拦住并提示）；
 * 与原值相同的字段不写入覆盖——保存后若两项都与原值一致，等于恢复原名。
 * 连续空白和首尾空白会折叠，避免卡面上出现意外换行或多重空格。
 */
fun scoreMetadataOverrideFor(
    entry: LibraryEntry,
    rawTitle: String,
    rawComposer: String,
): ScoreMetadataOverride? {
    val title = cleanScoreMetadataText(rawTitle)
    if (title.isEmpty()) return null
    val composer = cleanScoreMetadataText(rawComposer)
    val titleOverride = title.takeIf { it != entry.title }
    val composerOverride = composer.takeIf { it != entry.composer }
    if (titleOverride == null && composerOverride == null) return null
    return ScoreMetadataOverride(title = titleOverride, composer = composerOverride)
}

internal fun cleanScoreMetadataText(text: String): String =
    text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim().replace(Regex(" +"), " ")

/** 原始条目 → 用户看到的条目。不改入参；没有覆盖的条目原样返回。 */
fun applyScoreMetadataOverride(entry: LibraryEntry, override: ScoreMetadataOverride?): LibraryEntry {
    if (override == null) return entry
    return entry.copy(
        title = override.title ?: entry.title,
        composer = override.composer ?: entry.composer,
    )
}

fun applyScoreMetadataOverrides(
    entries: List<LibraryEntry>,
    overrides: Map<String, ScoreMetadataOverride>,
): List<LibraryEntry> {
    if (overrides.isEmpty()) return entries
    return entries.map { applyScoreMetadataOverride(it, overrides[it.id]) }
}

/**
 * 存进 NSUserDefaults / SharedPreferences 的轻量文本，同时用于整库备份：
 *
 * ```
 * GSMI1
 * <base64 scoreId> <title token> <composer token>
 * ```
 *
 * token `~` = 沿用原值，`=` = 明确为空，其余是 UTF-8 的 Base64。
 * 任意一行损坏都整表退回空：名字写错比藏一份半损坏的映射更可恢复。
 */
@OptIn(ExperimentalEncodingApi::class)
fun encodeScoreMetadataOverrides(overrides: Map<String, ScoreMetadataOverride>): String = buildString {
    appendLine(SCORE_METADATA_OVERRIDE_FORMAT)
    for ((id, override) in overrides.entries.sortedBy { it.key }) {
        if (id.isEmpty() || override.isEmpty) continue
        append(Base64.Default.encode(id.encodeToByteArray()))
        append(' ')
        append(scoreMetadataFieldToken(override.title))
        append(' ')
        append(scoreMetadataFieldToken(override.composer))
        append('\n')
    }
}

@OptIn(ExperimentalEncodingApi::class)
private fun scoreMetadataFieldToken(value: String?): String = when {
    value == null -> "~"
    value.isEmpty() -> "="
    else -> Base64.Default.encode(value.encodeToByteArray())
}

@OptIn(ExperimentalEncodingApi::class)
private fun scoreMetadataFieldFromToken(token: String): String? = when (token) {
    "~" -> null
    "=" -> ""
    else -> Base64.Default.decode(token).decodeToString()
}

@OptIn(ExperimentalEncodingApi::class)
internal fun decodeScoreMetadataOverridesStrict(text: String): Map<String, ScoreMetadataOverride>? =
    runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == SCORE_METADATA_OVERRIDE_FORMAT) { "bad metadata magic" }
        val result = LinkedHashMap<String, ScoreMetadataOverride>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 3) { "bad metadata record" }
            val id = Base64.Default.decode(parts[0]).decodeToString()
            require(id.isNotEmpty()) { "empty metadata score id" }
            val override = ScoreMetadataOverride(
                title = scoreMetadataFieldFromToken(parts[1]),
                composer = scoreMetadataFieldFromToken(parts[2]),
            )
            if (!override.isEmpty) result[id] = override
        }
        result
    }.getOrNull()

fun decodeScoreMetadataOverrides(text: String?): Map<String, ScoreMetadataOverride> {
    if (text.isNullOrBlank()) return emptyMap()
    return decodeScoreMetadataOverridesStrict(text) ?: emptyMap()
}
