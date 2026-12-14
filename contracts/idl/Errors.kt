@file:Suppress("unused")

package com.guitarscore.contract

/*
 * 契约错误模型。所有异常都只用于“调用方缺陷”或“确实无法产出结果”的场景；
 * 配置不合法、可恢复的解析问题一律走回退/`unparsed_nodes`，不得抛到 UI 层。
 *
 * 错误码是契约的一部分：消费方按 code 分支，不解析 message。
 */

/** 契约层异常基类。KMP commonMain，零平台依赖。 */
open class ContractException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** solve/build/recognize 超过硬预算。超预算即失败，不是警告。 */
class BudgetExceededException(
    /** "solve" / "build" / "recognize" / "resolveLocal" / "calibrator.finish" */
    val contract: String,
    val budget_ms: Int,
    /** 实测耗时；实现不知道时可为 null。 */
    val elapsed_ms: Long? = null,
) : ContractException(
    "$contract exceeded its hard budget of ${budget_ms}ms" +
        if (elapsed_ms != null) " (elapsed ${elapsed_ms}ms)" else "",
)

/** 调用方通过 [CancellationToken] 取消，且实现已响应。 */
class ContractCancelledException(
    val contract: String,
) : ContractException("$contract was cancelled")

fun CancellationToken.throwIfCancelled(contract: String) {
    if (isCancelled()) throw ContractCancelledException(contract)
}

/** 解析器无法产出 Score 时的错误码。可恢复问题不得用异常，必须进 unparsed_nodes。 */
enum class ParseErrorCode(val wire: String) {
    /** 字节不是声明的格式。 */
    INVALID_FORMAT("invalid_format"),
    /** 文件被截断。 */
    TRUNCATED("truncated"),
    /** 格式版本不受支持。 */
    UNSUPPORTED_VERSION("unsupported_version"),
    /** 格式本身明确不支持（例如 .mxl 压缩包、MIDI）。与「版本不对」区分开。 */
    UNSUPPORTED_FORMAT("unsupported_format"),
    /** 文本编码无法解码。 */
    ENCODING("encoding"),
    /** 结构合法但没有可用的乐谱内容。 */
    NO_SCORE("no_score"),
    /** 输入超过硬上限（例如百 MB 的异常 XML）。 */
    TOO_LARGE("too_large"),
}

class ParseException(
    val code: ParseErrorCode,
    message: String,
    /** 出错字节偏移；未知为 null。 */
    val offset: Long? = null,
    cause: Throwable? = null,
) : ContractException("parse failed [${code.wire}] at ${offset ?: "?"}: $message", cause)

/**
 * 演奏顺序展开超过死循环防护上限。
 *
 * 上限定义：`4 * score 中 Event 总数`（谱面长度，不是小节数、不是展开后事件数）。
 * 达到上限时抛本异常，不允许静默截断。
 */
class ExpandLoopException(
    val limit: Int,
    val observed: Int,
    val last_measure_index: Int?,
) : ContractException(
    "expand loop guard exceeded: limit=$limit observed=$observed" +
        if (last_measure_index != null) " at measure=$last_measure_index" else "",
)

/** 求解器无法给出任何可行指法。不是异常：由 [FingeringResult.unsolvable] 表达。 */
class UnsolvableScoreException(
    val first_note_id: NoteId?,
    val reason: String,
) : ContractException("score is physically unsolvable at ${first_note_id ?: "?"}: $reason")

/** 契约前置条件被违反（调用方缺陷，例如越界弦号、空 timeline）。 */
class ContractPreconditionException(
    val contract: String,
    message: String,
) : ContractException("$contract precondition failed: $message")
