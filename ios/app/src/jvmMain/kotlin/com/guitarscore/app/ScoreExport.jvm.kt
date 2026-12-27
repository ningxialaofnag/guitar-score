package com.guitarscore.app

import java.io.File

/**
 * jvm 只用于单元测试与桌面预检：没有系统保存面板，直接写进临时目录
 * `guitar-score-export/<name>` 当作已保存。
 */
actual fun exportMusicXmlFile(
    fileName: String,
    bytes: ByteArray,
    onResult: (ScoreExportOutcome) -> Unit,
) {
    val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
        .ifBlank { "guitar-score.musicxml" }
    val ok = runCatching {
        val dir = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "guitar-score-export")
        dir.mkdirs()
        File(dir, safeName).writeBytes(bytes)
    }.isSuccess
    onResult(
        if (ok) {
            ScoreExportOutcome(ScoreExportResult.SAVED, safeName)
        } else {
            ScoreExportOutcome(ScoreExportResult.FAILED)
        },
    )
}
