package com.guitarscore.app

actual val scoreAudioPickSupported: Boolean = false

actual fun scoreAudioTrackPath(scoreId: String): String? = null

actual fun deleteScoreAudioTrackFile(scoreId: String) {}

actual fun pickScoreAudioTrack(scoreId: String, onPicked: (String?) -> Unit) {
    onPicked(null)
}
