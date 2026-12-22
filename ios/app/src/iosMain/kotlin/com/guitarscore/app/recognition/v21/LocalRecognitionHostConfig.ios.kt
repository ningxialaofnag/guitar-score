package com.guitarscore.app.recognition.v21

import platform.Foundation.NSProcessInfo

actual fun localRecognitionHostBaseUrl(): String =
    (NSProcessInfo.processInfo.environment["GUITAR_SCORE_RECOGNITION_HOST"] as? String)?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "http://127.0.0.1:18788"
