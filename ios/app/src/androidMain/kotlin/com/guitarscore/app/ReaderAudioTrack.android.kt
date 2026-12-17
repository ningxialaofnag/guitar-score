package com.guitarscore.app

import java.io.File

actual val scoreAudioPickSupported: Boolean = false

private fun androidAudioTrackFile(scoreId: String): File =
    File(File(AndroidHost.filesDir(), "AudioTracks"), scoreAudioFileName(scoreId))

actual fun scoreAudioTrackPath(scoreId: String): String? =
    androidAudioTrackFile(scoreId).takeIf { it.isFile }?.absolutePath

actual fun deleteScoreAudioTrackFile(scoreId: String) {
    androidAudioTrackFile(scoreId).delete()
}

actual fun readScoreAudioTrackBytes(scoreId: String): ByteArray? =
    runCatching { androidAudioTrackFile(scoreId).takeIf { it.isFile }?.readBytes() }.getOrNull()

actual fun writeScoreAudioTrackBytes(scoreId: String, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    val file = androidAudioTrackFile(scoreId)
    return runCatching {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.restoring")
        temp.writeBytes(bytes)
        if (file.exists()) file.delete()
        temp.renameTo(file)
    }.getOrDefault(false)
}

actual fun pickScoreAudioTrack(scoreId: String, onPicked: (String?) -> Unit) {
    // Android 的伴奏文件选择器尚未接入；当前只保证本机已存在的关联可读可删。
    onPicked(null)
}
