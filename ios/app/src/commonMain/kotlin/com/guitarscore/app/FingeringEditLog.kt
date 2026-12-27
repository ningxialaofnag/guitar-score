package com.guitarscore.app

import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.Score
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R49：指法编辑的**保存记录**。
 *
 * 指法编辑会话（FingeringEditSession）是纯内存的：换一首或杀进程后，用户改过的
 * 弦/品/左手就没了。这里把每一次**成功的**操作按顺序记下来（改一个音、固定、取消固定），
 * 存到本机偏好里；重开同一首谱时按原顺序重放，就能得到与离开前一样的指法。
 *
 * 为什么记操作序列而不是最终结果：`apply` 会顺带重解相邻的音，`lock/unlock` 还会
 * 改变「以后重算时谁可以动」。只存「哪些音被改过」会丢掉这些上下文。重放走的是
 * 同一个 [com.guitarscore.core.fingering.FingeringEditSession]，结果才与当时一致。
 *
 * 格式是最朴素的文本（`GSF1`）——不解码/序列化任何可执行内容；坏数据整段忽略，
 * 不影响看谱。note_id 用 Base64 编码，避免其中可能出现的分隔符。
 */
sealed interface FingeringEditOp {
    /** 一次成功的改指法：弦 1..6、品 0..19、左手 1..4（空弦为 null）。 */
    data class Apply(
        val noteId: String,
        val stringNumber: Int,
        val fret: Int,
        val leftFinger: Int?,
    ) : FingeringEditOp

    /** 显式固定/解锁一个音（`FingeringEditSession.lock` / `unlock`）。 */
    data class Lock(val noteId: String) : FingeringEditOp

    data class Unlock(val noteId: String) : FingeringEditOp

    /** R108：在「改指法」底栏点选的右手手指（p/i/m/a）。 */
    data class RightFinger(val noteId: String, val finger: String) : FingeringEditOp
}

const val FINGERING_EDIT_LOG_FORMAT: String = "GSF1"

@OptIn(ExperimentalEncodingApi::class)
fun encodeFingeringEditLog(ops: List<FingeringEditOp>): String = buildString {
    appendLine(FINGERING_EDIT_LOG_FORMAT)
    for (op in ops) {
        when (op) {
            is FingeringEditOp.Apply -> {
                append("A ")
                append(Base64.Default.encode(op.noteId.encodeToByteArray()))
                append(' ').append(op.stringNumber)
                append(' ').append(op.fret)
                append(' ').append(op.leftFinger?.toString() ?: "-")
                append('\n')
            }

            is FingeringEditOp.Lock -> {
                append("L ")
                append(Base64.Default.encode(op.noteId.encodeToByteArray()))
                append('\n')
            }

            is FingeringEditOp.Unlock -> {
                append("U ")
                append(Base64.Default.encode(op.noteId.encodeToByteArray()))
                append('\n')
            }

            is FingeringEditOp.RightFinger -> {
                append("R ")
                append(Base64.Default.encode(op.noteId.encodeToByteArray()))
                append(' ').append(op.finger)
                append('\n')
            }
        }
    }
}

/**
 * 严格解析：魔数不对、某行字段缺失/越界、Base64 坏，一律返回空表。
 * 宁可少一次恢复，也不把半截坏数据当作用户改过的指法套到谱上。
 */
@OptIn(ExperimentalEncodingApi::class)
fun decodeFingeringEditLog(text: String?): List<FingeringEditOp> {
    if (text.isNullOrBlank()) return emptyList()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == FINGERING_EDIT_LOG_FORMAT) { "bad fingering edit log magic" }
        val ops = ArrayList<FingeringEditOp>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            when (parts[0]) {
                "A" -> {
                    require(parts.size == 5) { "bad apply record" }
                    val noteId = Base64.Default.decode(parts[1]).decodeToString()
                    require(noteId.isNotEmpty()) { "empty note id" }
                    val stringNumber = parts[2].toInt()
                    val fret = parts[3].toInt()
                    val left = parts[4]
                    require(stringNumber in 1..6) { "bad string number" }
                    require(fret in 0..19) { "bad fret" }
                    val leftFinger = if (left == "-") {
                        null
                    } else {
                        left.toInt().also { require(it in 1..4) { "bad left finger" } }
                    }
                    // 空弦不能带左手、按弦必须有左手——与编辑会话的校验同口径，坏记录整段弃。
                    require((fret == 0) == (leftFinger == null)) { "open string finger mismatch" }
                    ops += FingeringEditOp.Apply(noteId, stringNumber, fret, leftFinger)
                }

                "L", "U" -> {
                    require(parts.size == 2) { "bad lock record" }
                    val noteId = Base64.Default.decode(parts[1]).decodeToString()
                    require(noteId.isNotEmpty()) { "empty note id" }
                    ops += if (parts[0] == "L") FingeringEditOp.Lock(noteId) else FingeringEditOp.Unlock(noteId)
                }

                "R" -> {
                    require(parts.size == 3) { "bad right finger record" }
                    val noteId = Base64.Default.decode(parts[1]).decodeToString()
                    require(noteId.isNotEmpty()) { "empty note id" }
                    require(parts[2] in setOf("p", "i", "m", "a")) { "bad right finger" }
                    ops += FingeringEditOp.RightFinger(noteId, parts[2])
                }

                else -> error("unknown fingering edit op")
            }
        }
        ops
    }.getOrElse { emptyList() }
}

/**
 * R133：校对保存之后，上一版主编辑日志里针对同一音的操作不能再回来覆盖它。
 *
 * 校对页保存的是整页新底稿，页面内已确认的按法优先级等同于「刚刚做过的手动改动」；
 * 但 R49 的 GSF1 日志按曲目 id 另存，在曲库重新载入时会被随后重放。若那一条日志
 * 恰好也改过同一个音，旧 Apply / RightFinger / Lock / Unlock 就会盖掉新校对稿。
 * 传入的是比对整本改前/改后、或从页内 USER 指法映射得到的**整本** note id
 * （如 `n1-317-3`），不是页缓存里的局部 id。只清掉这些音的操作，不动其它音。
 */
internal fun pruneFingeringEditOpsForProofreading(
    ops: List<FingeringEditOp>,
    changedBookNoteIds: Set<String>,
): List<FingeringEditOp> {
    if (ops.isEmpty() || changedBookNoteIds.isEmpty()) return ops
    return ops.filterNot { op ->
        when (op) {
            is FingeringEditOp.Apply -> op.noteId
            is FingeringEditOp.Lock -> op.noteId
            is FingeringEditOp.Unlock -> op.noteId
            is FingeringEditOp.RightFinger -> op.noteId
        } in changedBookNoteIds
    }
}

/**
 * 两份整本谱之间哪些音的指法字段变了（仅比较弦、品、左右手与来源五列）。
 *
 * 任一谱读不出时返回空集；宁可不判定变化，也不拿页内局部 id 冒险。
 */
internal fun changedFingeringNoteIds(before: Score?, after: Score?): Set<String> {
    if (after == null) return emptySet()
    val beforeNotes = before?.let { score ->
        HashMap<String, Event>().also { map ->
            for (measure in score.measures) for (voice in measure.voices) for (e in voice.events) {
                map[e.note_id] = e
            }
        }
    }
    val changed = HashSet<String>()
    for (measure in after.measures) for (voice in measure.voices) for (e in voice.events) {
        val old = beforeNotes?.get(e.note_id)
        if (beforeNotes == null || old == null ||
            old.string_id != e.string_id || old.fret != e.fret ||
            old.left_finger != e.left_finger || old.right_finger != e.right_finger ||
            old.fingering_source != e.fingering_source
        ) {
            changed += e.note_id
        }
    }
    return changed
}

/**
 * R133：把要失效的整本 note id 从该书 GSF1 日志中删去并写回；
 * 没有需要清的记录也算成功。只删这些音，别的音的操作原样保留。
 */
internal fun pruneProofreadingEditorLog(
    settings: ScoreAnnotationSettings,
    bookScoreId: String,
    changedBookNoteIds: Set<String>,
): Boolean {
    val stored = decodeFingeringEditLog(settings.loadFingeringEditLog(bookScoreId))
    val kept = pruneFingeringEditOpsForProofreading(stored, changedBookNoteIds)
    if (kept == stored) return true
    return settings.saveFingeringEditLog(
        bookScoreId,
        if (kept.isEmpty()) null else encodeFingeringEditLog(kept),
    )
}

/**
 * R133：把这一页里已确认的 USER 指法对应到整本解析后的 note id。
 *
 * 合并写读会按整本小节号与音符写出顺序重新生成 id（实测页内 `n1-0-2` 在整本里是
 * `n1-317-3`），不能加前缀猜。页内事件在所属 voice 里的顺序与整本合并后保序；
 * 用「页起始小节偏移 + 小节内同 voice 同序号 + 同音高」找到整本里的那个音，供升级前
 * 已保存过的校对稿再次保存时清掉旧主编辑日志。映射不上的音宁可不碰日志。
 */
internal fun bookNoteIdsForPageUserFingerings(
    page: Score,
    book: Score,
    pageStartMeasureIndex: Int,
): Set<String> {
    val result = HashSet<String>()
    for (measure in page.measures) for (voice in measure.voices) {
        for ((index, event) in voice.events.withIndex()) {
            if (event.fingering_source != FingeringSource.USER) continue
            if (event.string_id == null || event.fret == null) continue
            val bookMeasure = book.measures.firstOrNull {
                it.measure_index == pageStartMeasureIndex + measure.measure_index
            } ?: continue
            val bookVoice = bookMeasure.voices.firstOrNull {
                it.voice_index == voice.voice_index && it.part_id == voice.part_id &&
                    it.staff_index == voice.staff_index
            } ?: bookMeasure.voices.firstOrNull { it.voice_index == voice.voice_index } ?: continue
            val mapped = bookVoice.events.getOrNull(index) ?: continue
            if (mapped.is_rest == event.is_rest && mapped.pitch_midi == event.pitch_midi) {
                result += mapped.note_id
            }
        }
    }
    return result
}

/**
 * R134：整本/单页谱里由校对页手工确认（`FingeringSource.USER`）的按法数量。
 * 主编辑页的重置确认据实告诉用户还会清掉多少校对按法；非人工的印刷圈号/旧来源不算。
 */
internal fun countProofreadingUserFingerings(score: Score): Int =
    score.measures.sumOf { measure ->
        measure.voices.sumOf { voice ->
            voice.events.count { it.fingering_source == FingeringSource.USER }
        }
    }

/**
 * R134：去掉校对页保存的人工指法，只清 `FingeringSource.USER` 的音。弦/品/左右手、
 * 来源与置信度一起清掉，回到求解器可重新选择的未指定状态；印刷圈号（ORIGINAL_PRINT）
 * 与旧稿里没有来源标记的非人工值原样保留。没有可清的内容返回 null，不升修订号。
 */
internal fun withoutProofreadingUserFingerings(score: Score): Score? {
    var changed = false
    val measures = score.measures.map { measure ->
        measure.copy(
            voices = measure.voices.map { voice ->
                voice.copy(
                    events = voice.events.map { event ->
                        if (event.fingering_source == FingeringSource.USER) {
                            changed = true
                            event.copy(
                                string_id = null,
                                fret = null,
                                left_finger = null,
                                right_finger = null,
                                fingering_source = null,
                                fingering_confidence = null,
                            )
                        } else {
                            event
                        }
                    },
                )
            },
        )
    }
    return if (changed) score.copy(score_revision = score.score_revision + 1, measures = measures) else null
}
