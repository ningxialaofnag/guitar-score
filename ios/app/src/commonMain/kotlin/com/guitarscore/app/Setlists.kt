package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R22：曲目单（forScore 的 Setlists）。
 *
 * 曲库回答「我有什么谱」，曲目单回答「这次先练 / 先演哪几首、按什么顺序」。
 * 一份曲目单只保存曲谱 id 的顺序，不复制 MusicXML，也不改乐谱本身；删掉曲目单
 * 不会动曲库里的谱。这个名字由用户起，空/过长/同名在对话框里挡住。
 */
data class Setlist(
    val id: String,
    val name: String,
    val scoreIds: List<String> = emptyList(),
)

/**
 * R25：曲目单的成员从「只有指法谱」扩到「指法谱 + 原谱」。
 *
 * MusicXML 的 score_id 只允许字母、数字、点、下划线、连字符；原谱内容哈希 id
 * 也在这个白名单里，直接混放会撞 id。因此原谱成员用带冒号的前缀作为存储键，
 * 冒号不在任何合法 score_id 的字符集里。旧曲目单的成员键仍是纯 score_id，
 * 不需要迁移；名称沿用历史字段 `scoreIds`，但其中每一项都是一个成员键。
 */
internal const val SETLIST_ORIGINAL_MEMBER_PREFIX: String = "original:"

internal fun setlistOriginalMemberId(originalId: String): String =
    "$SETLIST_ORIGINAL_MEMBER_PREFIX$originalId"

/** 原谱成员 → 内容哈希 id；普通指法谱成员返回 null。 */
internal fun originalIdFromSetlistMember(memberId: String): String? =
    memberId.takeIf { it.startsWith(SETLIST_ORIGINAL_MEMBER_PREFIX) }
        ?.removePrefix(SETLIST_ORIGINAL_MEMBER_PREFIX)
        ?.takeIf { it.isNotEmpty() }

internal fun isOriginalSetlistMember(memberId: String): Boolean =
    originalIdFromSetlistMember(memberId) != null

const val SETLISTS_FORMAT: String = "GSSL1"
const val MAX_SETLIST_NAME_LENGTH: Int = 40
const val MAX_SETLIST_SCORE_COUNT: Int = 200

enum class SetlistNameError { EMPTY, TOO_LONG, DUPLICATE }

/** 曲目单名称的校验；编辑旧单时 [editingId] 让原名（及其大小写变体）不算重名。 */
fun validateSetlistName(
    raw: String,
    setlists: List<Setlist>,
    editingId: String? = null,
): SetlistNameError? {
    val name = cleanScoreMetadataText(raw)
    if (name.isEmpty()) return SetlistNameError.EMPTY
    if (name.length > MAX_SETLIST_NAME_LENGTH) return SetlistNameError.TOO_LONG
    if (setlists.any { it.id != editingId && it.name.trim().equals(name, ignoreCase = true) }) {
        return SetlistNameError.DUPLICATE
    }
    return null
}

val SetlistNameError.message: String
    get() = when (this) {
        SetlistNameError.EMPTY -> "请填写名称"
        SetlistNameError.TOO_LONG -> "名称最多 $MAX_SETLIST_NAME_LENGTH 个字"
        SetlistNameError.DUPLICATE -> "已经有同名的曲目单"
    }

internal fun cleanSetlistName(raw: String): String = cleanScoreMetadataText(raw)

internal fun isValidSetlistId(id: String): Boolean =
    id.isNotEmpty() && id.length <= 80 && id.all {
        it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_'
    }

/** 新建的 id 只在本地用：取已有 setlist-N 的最大序号 + 1，重开也能继续用。 */
internal fun newSetlistId(existing: List<Setlist>): String {
    val max = existing.mapNotNull { it.id.removePrefix("setlist-").toIntOrNull() }.maxOrNull() ?: 0
    var next = max + 1
    while (existing.any { it.id == "setlist-$next" }) next += 1
    return "setlist-$next"
}

internal fun renameSetlist(
    setlists: List<Setlist>,
    setlistId: String,
    rawName: String,
): List<Setlist> {
    val error = validateSetlistName(rawName, setlists, editingId = setlistId)
    if (error != null) return setlists
    val name = cleanSetlistName(rawName)
    return setlists.map { if (it.id == setlistId) it.copy(name = name) else it }
}

internal fun deleteSetlist(setlists: List<Setlist>, setlistId: String): List<Setlist> =
    setlists.filterNot { it.id == setlistId }

/** 把一首曲谱加进曲目单（追加在末尾）；已在单里或容量满时不改。 */
internal fun addScoreToSetlist(
    setlists: List<Setlist>,
    setlistId: String,
    scoreId: String,
): List<Setlist> {
    if (scoreId.isEmpty()) return setlists
    return setlists.map { setlist ->
        if (setlist.id != setlistId ||
            scoreId in setlist.scoreIds ||
            setlist.scoreIds.size >= MAX_SETLIST_SCORE_COUNT
        ) {
            setlist
        } else {
            setlist.copy(scoreIds = setlist.scoreIds + scoreId)
        }
    }
}

internal fun removeScoreFromSetlist(
    setlists: List<Setlist>,
    setlistId: String,
    scoreId: String,
): List<Setlist> = setlists.map { setlist ->
    if (setlist.id == setlistId) {
        setlist.copy(scoreIds = setlist.scoreIds.filterNot { it == scoreId })
    } else {
        setlist
    }
}

/**
 * R27：从曲库长按「加入曲目单…」时新建一张单并把这首歌排为第 1 首。
 * 名称仍走与曲目单页相同的校验；无效名称或空成员不改原表。
 */
internal fun addMemberToNewSetlist(
    setlists: List<Setlist>,
    rawName: String,
    memberId: String,
): List<Setlist> {
    if (memberId.isEmpty() || validateSetlistName(rawName, setlists) != null) return setlists
    val created = Setlist(
        id = newSetlistId(setlists),
        name = cleanSetlistName(rawName),
        scoreIds = listOf(memberId),
    )
    return setlists + created
}

/** 在曲目单内把 [index] 的曲谱移动 [delta] 位（-1 上移 / +1 下移）；越界不改。 */
internal fun moveSetlistScore(
    setlists: List<Setlist>,
    setlistId: String,
    index: Int,
    delta: Int,
): List<Setlist> = setlists.map { setlist ->
    if (setlist.id != setlistId) return@map setlist
    val to = index + delta
    if (index !in setlist.scoreIds.indices || to !in setlist.scoreIds.indices) {
        return@map setlist
    }
    val ids = setlist.scoreIds.toMutableList()
    val moved = ids.removeAt(index)
    ids.add(to, moved)
    setlist.copy(scoreIds = ids)
}

/** 曲谱被删掉后，曲目单里指向它的位置也清掉；返回原列表（没有变化可比较）。 */
internal fun pruneSetlistScores(
    setlists: List<Setlist>,
    existingScoreIds: Set<String>,
): List<Setlist> = setlists.map { setlist ->
    val kept = setlist.scoreIds.filter { it in existingScoreIds }
    if (kept == setlist.scoreIds) setlist else setlist.copy(scoreIds = kept)
}

/**
 * 存进 NSUserDefaults / SharedPreferences，也用于整库备份：
 *
 * ```
 * GSSL1
 * <base64 id> <base64 name> <base64 scoreId,base64 scoreId,… 或 ->
 * ```
 *
 * 任何一行不合法都整表退回空：宁可让用户重建曲目单，也不显示半张乱序列表。
 */
@OptIn(ExperimentalEncodingApi::class)
fun encodeSetlists(setlists: List<Setlist>): String = buildString {
    appendLine(SETLISTS_FORMAT)
    for (setlist in setlists) {
        if (!isValidSetlistId(setlist.id) || setlist.name.isBlank()) continue
        append(Base64.Default.encode(setlist.id.encodeToByteArray()))
        append(' ')
        append(Base64.Default.encode(setlist.name.encodeToByteArray()))
        append(' ')
        if (setlist.scoreIds.isEmpty()) {
            append('-')
        } else {
            append(setlist.scoreIds.joinToString(",") {
                Base64.Default.encode(it.encodeToByteArray())
            })
        }
        append('\n')
    }
}

@OptIn(ExperimentalEncodingApi::class)
internal fun decodeSetlistsStrict(text: String): List<Setlist>? = runCatching {
    val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
    require(lines.firstOrNull() == SETLISTS_FORMAT) { "bad setlists magic" }
    val result = ArrayList<Setlist>()
    val seen = HashSet<String>()
    for (line in lines.drop(1)) {
        val parts = line.split(' ')
        require(parts.size == 3) { "bad setlist record" }
        val id = Base64.Default.decode(parts[0]).decodeToString()
        val name = Base64.Default.decode(parts[1]).decodeToString()
        require(isValidSetlistId(id) && id !in seen) { "bad setlist id" }
        require(name.isNotBlank() && name.length <= MAX_SETLIST_NAME_LENGTH) { "bad setlist name" }
        val ids = if (parts[2] == "-") {
            emptyList()
        } else {
            parts[2].split(',').map { Base64.Default.decode(it).decodeToString() }
        }
        require(ids.size <= MAX_SETLIST_SCORE_COUNT && ids.all { it.isNotEmpty() } &&
            ids.distinct().size == ids.size) { "bad setlist members" }
        result.add(Setlist(id, name, ids))
        seen.add(id)
    }
    result
}.getOrNull()

/** 读本机偏好用：从没存过 / 损坏 → 空；不阻止曲库与看谱。 */
fun decodeSetlists(text: String?): List<Setlist> =
    if (text.isNullOrBlank()) emptyList() else decodeSetlistsStrict(text).orEmpty()
