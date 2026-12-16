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

    override fun loadTranslationMode(): String =
        prefs.getString(TRANSLATION_MODE_KEY, null) ?: MetadataTranslationMode.ORIGINAL.wire

    override fun saveTranslationMode(wire: String) {
        prefs.edit().putString(TRANSLATION_MODE_KEY, wire).apply()
    }

    override fun loadTranslationCache(): String? = prefs.getString(TRANSLATION_CACHE_KEY, null)

    override fun saveTranslationCache(text: String) {
        prefs.edit().putString(TRANSLATION_CACHE_KEY, text).apply()
    }

    override fun loadOriginalPage(originalId: String): Int =
        prefs.getString(ORIGINAL_PAGE_PREFIX + originalId, null)?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    override fun saveOriginalPage(originalId: String, page: Int) {
        prefs.edit()
            .putString(ORIGINAL_PAGE_PREFIX + originalId, page.coerceAtLeast(0).toString())
            .apply()
    }

    private companion object {
        const val KEY: String = "score_annotation_level"
        const val TAB_RHYTHM_KEY: String = "score_tab_rhythm"
        const val KEEP_AWAKE_KEY: String = "score_keep_awake"
        const val TRANSLATION_MODE_KEY: String = "score_translation_mode"
        const val TRANSLATION_CACHE_KEY: String = "score_translation_cache"
        const val ORIGINAL_PAGE_PREFIX: String = "original_page_"
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings =
    AndroidScoreAnnotationSettings(
        AndroidHost.context().getSharedPreferences("display", Context.MODE_PRIVATE),
    )
