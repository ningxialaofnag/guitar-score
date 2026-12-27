package com.guitarscore.app

import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException

/**
 * 整本文件在曲库目录里找不到时给用户看的原因。
 * 不拼接 entry.id：那是内部的 `mx-book-…` 资源名，用户无法据此做任何事。
 */
internal const val BOOK_LOAD_MISSING_FILE_REASON =
    "这份曲谱的文件已不在曲库里，可能已被移动或删除。请返回曲库，重新导入原文件。"

/**
 * 整本曲谱打不开时给用户看的原因。不要把它接到异常的 [Throwable.message]：
 * 解析异常的消息里带 `parse failed [invalid_format] at ?` 这类内部字段。
 */
internal fun bookLoadFailureReasonFor(error: Throwable): String =
    when ((error as? ParseException)?.code) {
        ParseErrorCode.INVALID_FORMAT ->
            "这份曲谱的文件内容无法读取，可能已损坏，或不是受支持的 MusicXML 格式。请返回曲库重新导入原文件。"
        ParseErrorCode.UNSUPPORTED_FORMAT ->
            "这份曲谱的格式暂时不受支持。请返回曲库，换一份未加密的标准 MusicXML 或由原谱重新生成后再试。"
        ParseErrorCode.UNSUPPORTED_VERSION ->
            "这份曲谱使用的 MusicXML 版本暂不支持。请返回曲库，用打谱软件导出 MusicXML 3.1 或 4.0 后再试。"
        ParseErrorCode.TRUNCATED ->
            "这份曲谱的文件不完整，可能在保存或传输时被截断。请返回曲库重新导入原文件。"
        ParseErrorCode.ENCODING ->
            "这份曲谱的文字编码无法读取。请返回曲库，重新导入 UTF-8 编码的原文件再试。"
        ParseErrorCode.TOO_LARGE ->
            "这份曲谱的文件太大，暂时无法打开。请返回曲库，换一份较小的乐谱再试。"
        ParseErrorCode.NO_SCORE ->
            "这份曲谱里没有可用的音符。请返回曲库，换一份完整的乐谱重新导入。"
        null ->
            "这份曲谱暂时没能打开。可以先点「重试」；如果仍打不开，请返回曲库重新导入原文件。"
    }
