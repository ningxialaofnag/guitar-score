package com.guitarscore.app

import android.content.Context
import android.content.SharedPreferences
import com.guitarscore.core.layout.AnnotationLevel

/**
 * Android：SharedPreferences（独立 display 文件，与 telemetry 分开）。
 * 未保存过 → null → 产品默认 PERFORMANCE。
 */
private class AndroidScoreAnnotationSettings(
    private val prefs: SharedPreferences,
) : ScoreAnnotationSettings {
    override fun load(): AnnotationLevel =
        annotationLevelFromWire(prefs.getString(KEY, null))

    override fun save(level: AnnotationLevel) {
        prefs.edit().putString(KEY, level.wire).apply()
    }

    private companion object {
        const val KEY: String = "score_annotation_level"
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings =
    AndroidScoreAnnotationSettings(
        AndroidHost.context().getSharedPreferences("display", Context.MODE_PRIVATE),
    )
