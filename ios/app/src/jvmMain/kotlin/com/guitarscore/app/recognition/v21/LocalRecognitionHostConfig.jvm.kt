package com.guitarscore.app.recognition.v21

actual fun localRecognitionHostBaseUrl(): String =
    System.getenv("GUITAR_SCORE_RECOGNITION_HOST")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "http://127.0.0.1:18788"
