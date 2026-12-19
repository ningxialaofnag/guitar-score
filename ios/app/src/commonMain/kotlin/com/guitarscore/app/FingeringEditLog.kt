package com.guitarscore.app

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
