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

    override fun loadTabRhythm(): Boolean = prefs.getBoolean(TAB_RHYTHM_KEY, true)

    override fun saveTabRhythm(enabled: Boolean) {
        prefs.edit().putBoolean(TAB_RHYTHM_KEY, enabled).apply()
    }

    override fun loadKeepAwake(): Boolean = prefs.getBoolean(KEEP_AWAKE_KEY, false)

    override fun saveKeepAwake(enabled: Boolean) {
        prefs.edit().putBoolean(KEEP_AWAKE_KEY, enabled).apply()
    }

    private companion object {
        const val KEY: String = "score_annotation_level"
        const val TAB_RHYTHM_KEY: String = "score_tab_rhythm"
        const val KEEP_AWAKE_KEY: String = "score_keep_awake"
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings =
    AndroidScoreAnnotationSettings(
        AndroidHost.context().getSharedPreferences("display", Context.MODE_PRIVATE),
    )
