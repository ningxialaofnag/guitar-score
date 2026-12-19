package com.guitarscore.app

import android.content.Context
import android.content.SharedPreferences
import com.guitarscore.contract.Strictness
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

    override fun loadTabRhythm(): Boolean = prefs.getBoolean(TAB_RHYTHM_KEY, false)

    override fun saveTabRhythm(enabled: Boolean) {
        prefs.edit().putBoolean(TAB_RHYTHM_KEY, enabled).apply()
    }

    override fun loadAnnotationInk(): String =
        prefs.getString(ANNOTATION_INK_KEY, null) ?: AnnotationInk.BROWN.wire

    override fun saveAnnotationInk(wire: String) {
        prefs.edit().putString(ANNOTATION_INK_KEY, wire).apply()
    }

    override fun loadAnnotationPenWidth(): String =
        prefs.getString(ANNOTATION_PEN_WIDTH_KEY, null) ?: AnnotationPenWidth.MEDIUM.wire

    override fun saveAnnotationPenWidth(wire: String) {
        prefs.edit().putString(ANNOTATION_PEN_WIDTH_KEY, wire).apply()
    }

    override fun loadKeepAwake(): Boolean = prefs.getBoolean(KEEP_AWAKE_KEY, false)

    override fun saveKeepAwake(enabled: Boolean) {
        prefs.edit().putBoolean(KEEP_AWAKE_KEY, enabled).apply()
    }

    override fun loadDefaultSpeed(): Double = prefs.getFloat(DEFAULT_SPEED_KEY, 1f).toDouble()

    override fun saveDefaultSpeed(rate: Double) {
        prefs.edit().putFloat(DEFAULT_SPEED_KEY, rate.toFloat()).apply()
    }

    override fun loadLoopPlayback(): Boolean = loadDefaultLoopMode() != ReaderLoopMode.OFF

    override fun saveLoopPlayback(enabled: Boolean) {
        prefs.edit()
            .putBoolean(LOOP_PLAYBACK_KEY, enabled)
            .remove(DEFAULT_LOOP_MODE_KEY)
            .apply()
    }

    override fun loadDefaultLoopMode(): ReaderLoopMode {
        val stored = prefs.getString(DEFAULT_LOOP_MODE_KEY, null)
        if (stored != null) return readerLoopModeFromWire(stored)
        return if (prefs.getBoolean(LOOP_PLAYBACK_KEY, false)) ReaderLoopMode.WHOLE else ReaderLoopMode.OFF
    }

    override fun saveDefaultLoopMode(mode: ReaderLoopMode) {
        prefs.edit()
            .putString(DEFAULT_LOOP_MODE_KEY, mode.wire)
            // 同步写旧 Boolean：旧版本回退或只认 Boolean 的导入仍能看懂「有没有循环」。
            .putBoolean(LOOP_PLAYBACK_KEY, mode != ReaderLoopMode.OFF)
            .apply()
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

    override fun clearOriginalPage(originalId: String) {
        prefs.edit().remove(ORIGINAL_PAGE_PREFIX + originalId).apply()
    }

    override fun loadOriginalZoomPreferences(): String? =
        prefs.getString(ORIGINAL_ZOOM_PREFERENCES_KEY, null)

    override fun saveOriginalZoomPreferences(text: String) {
        prefs.edit().putString(ORIGINAL_ZOOM_PREFERENCES_KEY, text).apply()
    }

    override fun loadOriginalScrollPreferences(): String? =
        prefs.getString(ORIGINAL_SCROLL_PREFERENCES_KEY, null)

    override fun saveOriginalScrollPreferences(text: String) {
        prefs.edit().putString(ORIGINAL_SCROLL_PREFERENCES_KEY, text).apply()
    }

    override fun loadReaderBookmarks(): String? = prefs.getString(READER_BOOKMARKS_KEY, null)

    override fun saveReaderBookmarks(text: String) {
        prefs.edit().putString(READER_BOOKMARKS_KEY, text).apply()
    }

    override fun loadReaderPositions(): String? = prefs.getString(READER_POSITIONS_KEY, null)

    override fun saveReaderPositions(text: String) {
        prefs.edit().putString(READER_POSITIONS_KEY, text).apply()
    }

    override fun loadReaderZoomPreferences(): String? =
        prefs.getString(READER_ZOOM_PREFERENCES_KEY, null)

    override fun saveReaderZoomPreferences(text: String) {
        prefs.edit().putString(READER_ZOOM_PREFERENCES_KEY, text).apply()
    }

    override fun loadReaderScrollPreferences(): String? =
        prefs.getString(READER_SCROLL_PREFERENCES_KEY, null)

    override fun saveReaderScrollPreferences(text: String) {
        prefs.edit().putString(READER_SCROLL_PREFERENCES_KEY, text).apply()
    }

    override fun loadFingeringEditLog(scoreId: String): String? =
        prefs.getString(FINGERING_EDIT_PREFIX + scoreId, null)

    override fun saveFingeringEditLog(scoreId: String, text: String?): Boolean {
        val key = FINGERING_EDIT_PREFIX + scoreId
        val editor = prefs.edit()
        if (text == null) editor.remove(key) else editor.putString(key, text)
        return editor.commit()
    }

    override fun loadAllFingeringEditLogs(): Map<String, String> =
        prefs.all.entries.mapNotNull { (key, value) ->
            if (!key.startsWith(FINGERING_EDIT_PREFIX)) return@mapNotNull null
            val text = value as? String ?: return@mapNotNull null
            key.removePrefix(FINGERING_EDIT_PREFIX) to text
        }.toMap()

    override fun loadScoreMetadataOverrides(): String? =
        prefs.getString(SCORE_METADATA_OVERRIDES_KEY, null)

    override fun saveScoreMetadataOverrides(text: String) {
        prefs.edit().putString(SCORE_METADATA_OVERRIDES_KEY, text).apply()
    }

    override fun loadSetlists(): String? = prefs.getString(SETLISTS_KEY, null)

    override fun saveSetlists(text: String) {
        prefs.edit().putString(SETLISTS_KEY, text).apply()
    }

    override fun loadLibrarySort(): String =
        prefs.getString(LIBRARY_SORT_KEY, null) ?: LibrarySort.TITLE.wire

    override fun saveLibrarySort(wire: String) {
        prefs.edit().putString(LIBRARY_SORT_KEY, wire).apply()
    }

    override fun loadLibraryView(): String =
        prefs.getString(LIBRARY_VIEW_KEY, null) ?: LibraryView.GRID.wire

    override fun saveLibraryView(wire: String) {
        prefs.edit().putString(LIBRARY_VIEW_KEY, wire).apply()
    }

    override fun loadRecentlyOpened(): String? = prefs.getString(RECENTLY_OPENED_KEY, null)

    override fun saveRecentlyOpened(text: String) {
        prefs.edit().putString(RECENTLY_OPENED_KEY, text).apply()
    }

    override fun loadHalfPageTurns(): Boolean = prefs.getBoolean(HALF_PAGE_TURNS_KEY, false)

    override fun saveHalfPageTurns(enabled: Boolean) {
        prefs.edit().putBoolean(HALF_PAGE_TURNS_KEY, enabled).apply()
    }

    override fun loadHalfPageSplits(): String? = prefs.getString(HALF_PAGE_SPLITS_KEY, null)

    override fun saveHalfPageSplits(text: String) {
        prefs.edit().putString(HALF_PAGE_SPLITS_KEY, text).apply()
    }

    override fun loadScoreAudioTracks(): String? = prefs.getString(AUDIO_TRACKS_KEY, null)

    override fun saveScoreAudioTracks(text: String) {
        prefs.edit().putString(AUDIO_TRACKS_KEY, text).apply()
    }

    override fun loadMetronomeSpec(): String? = prefs.getString(METRONOME_SPEC_KEY, null)

    override fun saveMetronomeSpec(text: String) {
        prefs.edit().putString(METRONOME_SPEC_KEY, text).apply()
    }

    override fun loadMetronomeScoreSettings(): String? =
        prefs.getString(METRONOME_SCORE_SETTINGS_KEY, null)

    override fun saveMetronomeScoreSettings(text: String) {
        prefs.edit().putString(METRONOME_SCORE_SETTINGS_KEY, text).apply()
    }

    override fun loadTunerPreferences(): String? = prefs.getString(TUNER_PREFERENCES_KEY, null)

    override fun saveTunerPreferences(text: String) {
        prefs.edit().putString(TUNER_PREFERENCES_KEY, text).apply()
    }

    override fun loadPracticeStrictness(): String =
        prefs.getString(PRACTICE_STRICTNESS_KEY, null) ?: Strictness.STANDARD.wire

    override fun savePracticeStrictness(wire: String) {
        prefs.edit().putString(PRACTICE_STRICTNESS_KEY, wire).apply()
    }

    override fun loadWelcomeSeen(): Boolean = prefs.getBoolean(WELCOME_SEEN_KEY, false)

    override fun saveWelcomeSeen(seen: Boolean) {
        prefs.edit().putBoolean(WELCOME_SEEN_KEY, seen).apply()
    }

    override fun loadPendingRecognitionJobs(): String? =
        prefs.getString(PENDING_RECOGNITION_JOBS_KEY, null)

    override fun savePendingRecognitionJobs(text: String?) {
        prefs.edit().apply {
            if (text == null) remove(PENDING_RECOGNITION_JOBS_KEY) else putString(PENDING_RECOGNITION_JOBS_KEY, text)
        }.apply()
    }

    private companion object {
        const val KEY: String = "score_annotation_level"
        const val TAB_RHYTHM_KEY: String = "score_tab_rhythm"
        const val ANNOTATION_INK_KEY: String = "score_annotation_ink"
        const val ANNOTATION_PEN_WIDTH_KEY: String = "score_annotation_pen_width"
        const val KEEP_AWAKE_KEY: String = "score_keep_awake"
        const val DEFAULT_SPEED_KEY: String = "score_default_speed"
        const val LOOP_PLAYBACK_KEY: String = "score_loop_playback"
        const val DEFAULT_LOOP_MODE_KEY: String = "score_default_loop_mode"
        const val TRANSLATION_MODE_KEY: String = "score_translation_mode"
        const val TRANSLATION_CACHE_KEY: String = "score_translation_cache"
        const val ORIGINAL_PAGE_PREFIX: String = "original_page_"
        const val READER_BOOKMARKS_KEY: String = "score_reader_bookmarks"
        const val READER_POSITIONS_KEY: String = "score_reader_positions"
        const val READER_ZOOM_PREFERENCES_KEY: String = "score_reader_zoom_preferences"
        const val READER_SCROLL_PREFERENCES_KEY: String = "score_reader_scroll_preferences"
        const val ORIGINAL_ZOOM_PREFERENCES_KEY: String = "score_original_zoom_preferences"
        const val ORIGINAL_SCROLL_PREFERENCES_KEY: String = "score_original_scroll_preferences"
        const val SCORE_METADATA_OVERRIDES_KEY: String = "score_metadata_overrides"
        const val SETLISTS_KEY: String = "score_setlists"
        const val LIBRARY_SORT_KEY: String = "score_library_sort"
        const val LIBRARY_VIEW_KEY: String = "score_library_view"
        const val RECENTLY_OPENED_KEY: String = "score_library_recent"
        const val HALF_PAGE_TURNS_KEY: String = "score_reader_half_page_turns"
        const val HALF_PAGE_SPLITS_KEY: String = "score_reader_half_page_splits"
        const val AUDIO_TRACKS_KEY: String = "score_reader_audio_tracks"
        const val METRONOME_SPEC_KEY: String = "score_metronome_spec"
        const val METRONOME_SCORE_SETTINGS_KEY: String = "score_metronome_scores"
        const val TUNER_PREFERENCES_KEY: String = "score_tuner_preferences"
        const val PRACTICE_STRICTNESS_KEY: String = "score_practice_strictness"
        const val WELCOME_SEEN_KEY: String = "score_welcome_seen"
        const val PENDING_RECOGNITION_JOBS_KEY: String = "score_recognition_pending"
        const val FINGERING_EDIT_PREFIX: String = "score_fingering_edit_"
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings =
    AndroidScoreAnnotationSettings(
        AndroidHost.context().getSharedPreferences("display", Context.MODE_PRIVATE),
    )
