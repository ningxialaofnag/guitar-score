package com.guitarscore.app

actual val scoreAudioPickSupported: Boolean = false

actual fun scoreAudioTrackPath(scoreId: String): String? = null

actual fun deleteScoreAudioTrackFile(scoreId: String) {}

actual fun readScoreAudioTrackBytes(scoreId: String): ByteArray? = null

actual fun writeScoreAudioTrackBytes(scoreId: String, bytes: ByteArray): Boolean = false

actual fun pickScoreAudioTrack(scoreId: String, onPicked: (String?) -> Unit) {
    onPicked(null)
}
