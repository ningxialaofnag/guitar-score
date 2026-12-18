package com.guitarscore.app

import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException

/** 曲库「导入 MusicXML」失败时给用户看的两行白话，不携带异常类名或解析器错误码。 */
internal data class LibraryImportFailure(
    val title: String,
    val message: String,
    /** 「这次没有把任何…写进曲库」的据实说明；原谱走自己的入库链路。 */
    val footnote: String = "这次没有把任何乐谱写进曲库。",
    /** 点「重新选择」时应回到原谱文件选择器，而不是 MusicXML 选择器。 */
    val retryOriginal: Boolean = false,
)

/**
 * 把解析异常收窄为少量可行动的说明。原始异常只留在测试/日志里：用户不需要知道
 * `invalid_format`、偏移量或 `XmlSyntaxException`，只需要知道「哪里不对、下一步怎么办」。
 */
internal fun libraryImportFailureFor(error: Throwable): LibraryImportFailure =
    when ((error as? ParseException)?.code) {
        ParseErrorCode.INVALID_FORMAT -> LibraryImportFailure(
            title = "这不是可读取的 MusicXML",
            message = "请选择由打谱软件导出的 .mxl、.musicxml 或 .xml 文件。文件可能已损坏，可以在打谱软件里重新导出一份再试。",
        )
        ParseErrorCode.UNSUPPORTED_FORMAT -> LibraryImportFailure(
            title = "这份 MusicXML 暂不支持",
            message = "请用打谱软件重新导出未加密的标准 MusicXML（.mxl 或 .musicxml）再试。",
        )
        ParseErrorCode.UNSUPPORTED_VERSION -> LibraryImportFailure(
            title = "这份 MusicXML 的版本暂不支持",
            message = "请用打谱软件导出 MusicXML 3.1 或 4.0 格式再试。",
        )
        ParseErrorCode.TRUNCATED -> LibraryImportFailure(
            title = "文件不完整",
            message = "文件可能在保存或传输时被截断了。请重新从打谱软件导出一份再试。",
        )
        ParseErrorCode.ENCODING -> LibraryImportFailure(
            title = "文件编码无法读取",
            message = "请用打谱软件重新导出 UTF-8 编码的 MusicXML 再试。",
        )
        ParseErrorCode.TOO_LARGE -> LibraryImportFailure(
            title = "文件太大，无法导入",
            message = "这份乐谱超过了可导入的大小上限。请拆分或精简后再试。",
        )
        ParseErrorCode.NO_SCORE -> LibraryImportFailure(
            title = "这份文件里没有可用的乐谱",
            message = "请确认导出的是带音符的完整乐谱，而不是空白模板或样式文件。",
        )
        null -> when (error) {
            is IllegalArgumentException -> LibraryImportFailure(
                title = "这份乐谱的曲目信息无法保存",
                message = "请重新从打谱软件导出，去掉异常的内部曲目编号后再试。",
            )
            else -> LibraryImportFailure(
                title = "导入没有完成",
                message = "没有把任何半成品写进曲库。请再试一次；如果仍失败，可以换一份从打谱软件重新导出的 MusicXML。",
            )
        }
    }
