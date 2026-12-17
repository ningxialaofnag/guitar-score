package com.guitarscore.app

/**
 * Android 导出：走 `ACTION_CREATE_DOCUMENT`（SAF），由用户在系统面板里选目录与文件名。
 * 不申请存储权限，也能写进公共目录；取消与失败分别回报。
 */
actual fun exportMusicXmlFile(
    fileName: String,
    bytes: ByteArray,
    onResult: (ScoreExportOutcome) -> Unit,
) {
    AndroidHost.saveDocument(
        requestCode = AndroidHost.REQUEST_EXPORT_MUSICXML,
        suggestedName = fileName.ifBlank { "guitar-score.musicxml" },
        bytes = bytes,
        onResult = onResult,
    )
}
