package com.guitarscore.app

import com.guitarscore.contract.Strictness
import com.guitarscore.core.layout.AnnotationLevel
import platform.Foundation.NSUserDefaults

/**
 * iOS：与匿名统计开关一样走 NSUserDefaults（键带 com.guitarscore 前缀，卸载即清）。
 * 没用过设置时 `stringForKey` 为 null → 产品默认 PERFORMANCE。
 */
private class IosScoreAnnotationSettings : ScoreAnnotationSettings {
    private val defaults: NSUserDefaults get() = NSUserDefaults.standardUserDefaults

    override fun load(): AnnotationLevel =
        annotationLevelFromWire(defaults.stringForKey(KEY))

    override fun save(level: AnnotationLevel) {
        defaults.setObject(level.wire, forKey = KEY)
    }

    override fun loadTabRhythm(): Boolean =
        if (defaults.objectForKey(TAB_RHYTHM_KEY) == null) {
            false
        } else {
            defaults.boolForKey(TAB_RHYTHM_KEY)
        }

    override fun saveTabRhythm(enabled: Boolean) {
        defaults.setBool(enabled, forKey = TAB_RHYTHM_KEY)
    }

    override fun loadAnnotationInk(): String =
        defaults.stringForKey(ANNOTATION_INK_KEY) ?: AnnotationInk.BROWN.wire

    override fun saveAnnotationInk(wire: String) {
        defaults.setObject(wire, forKey = ANNOTATION_INK_KEY)
    }

    override fun loadAnnotationPenWidth(): String =
        defaults.stringForKey(ANNOTATION_PEN_WIDTH_KEY) ?: AnnotationPenWidth.MEDIUM.wire

    override fun saveAnnotationPenWidth(wire: String) {
        defaults.setObject(wire, forKey = ANNOTATION_PEN_WIDTH_KEY)
    }

    override fun loadKeepAwake(): Boolean =
        if (defaults.objectForKey(KEEP_AWAKE_KEY) == null) {
            false
        } else {
            defaults.boolForKey(KEEP_AWAKE_KEY)
        }

    override fun saveKeepAwake(enabled: Boolean) {
        defaults.setBool(enabled, forKey = KEEP_AWAKE_KEY)
    }

    override fun loadDefaultSpeed(): Double =
        if (defaults.objectForKey(DEFAULT_SPEED_KEY) == null) {
            1.0
        } else {
            defaults.doubleForKey(DEFAULT_SPEED_KEY)
        }

    override fun saveDefaultSpeed(rate: Double) {
        defaults.setDouble(rate, forKey = DEFAULT_SPEED_KEY)
    }

    override fun loadLoopPlayback(): Boolean = loadDefaultLoopMode() != ReaderLoopMode.OFF

    override fun saveLoopPlayback(enabled: Boolean) {
        defaults.setBool(enabled, forKey = LOOP_PLAYBACK_KEY)
        defaults.removeObjectForKey(DEFAULT_LOOP_MODE_KEY)
    }

    override fun loadDefaultLoopMode(): ReaderLoopMode {
        val stored = defaults.stringForKey(DEFAULT_LOOP_MODE_KEY)
        if (stored != null) return readerLoopModeFromWire(stored)
        return if (defaults.boolForKey(LOOP_PLAYBACK_KEY)) ReaderLoopMode.WHOLE else ReaderLoopMode.OFF
    }

    override fun saveDefaultLoopMode(mode: ReaderLoopMode) {
        defaults.setObject(mode.wire, forKey = DEFAULT_LOOP_MODE_KEY)
        // 同步写旧 Boolean：旧版本回退或只认 Boolean 的导入仍能看懂「有没有循环」。
        defaults.setBool(mode != ReaderLoopMode.OFF, forKey = LOOP_PLAYBACK_KEY)
    }

    override fun loadTranslationMode(): String =
        defaults.stringForKey(TRANSLATION_MODE_KEY) ?: MetadataTranslationMode.ORIGINAL.wire

    override fun saveTranslationMode(wire: String) {
        defaults.setObject(wire, forKey = TRANSLATION_MODE_KEY)
    }

    override fun loadTranslationCache(): String? = defaults.stringForKey(TRANSLATION_CACHE_KEY)

    override fun saveTranslationCache(text: String) {
        defaults.setObject(text, forKey = TRANSLATION_CACHE_KEY)
    }

    override fun loadOriginalPage(originalId: String): Int =
        defaults.stringForKey(originalPageKey(originalId))?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    override fun saveOriginalPage(originalId: String, page: Int) {
        defaults.setObject(page.coerceAtLeast(0).toString(), forKey = originalPageKey(originalId))
    }

    override fun clearOriginalPage(originalId: String) {
        defaults.removeObjectForKey(originalPageKey(originalId))
    }

    override fun loadOriginalZoomPreferences(): String? =
        defaults.stringForKey(ORIGINAL_ZOOM_PREFERENCES_KEY)

    override fun saveOriginalZoomPreferences(text: String) {
        defaults.setObject(text, forKey = ORIGINAL_ZOOM_PREFERENCES_KEY)
    }

    override fun loadOriginalScrollPreferences(): String? =
        defaults.stringForKey(ORIGINAL_SCROLL_PREFERENCES_KEY)

    override fun saveOriginalScrollPreferences(text: String) {
        defaults.setObject(text, forKey = ORIGINAL_SCROLL_PREFERENCES_KEY)
    }

    override fun loadReaderBookmarks(): String? = defaults.stringForKey(READER_BOOKMARKS_KEY)

    override fun saveReaderBookmarks(text: String) {
        defaults.setObject(text, forKey = READER_BOOKMARKS_KEY)
    }

    override fun loadReaderPositions(): String? = defaults.stringForKey(READER_POSITIONS_KEY)

    override fun saveReaderPositions(text: String) {
        defaults.setObject(text, forKey = READER_POSITIONS_KEY)
    }

    override fun loadReaderZoomPreferences(): String? =
        defaults.stringForKey(READER_ZOOM_PREFERENCES_KEY)

    override fun saveReaderZoomPreferences(text: String) {
        defaults.setObject(text, forKey = READER_ZOOM_PREFERENCES_KEY)
    }

    override fun loadReaderScrollPreferences(): String? =
        defaults.stringForKey(READER_SCROLL_PREFERENCES_KEY)

    override fun saveReaderScrollPreferences(text: String) {
        defaults.setObject(text, forKey = READER_SCROLL_PREFERENCES_KEY)
    }

    override fun loadFingeringEditLog(scoreId: String): String? =
        defaults.stringForKey(FINGERING_EDIT_PREFIX + scoreId)

    override fun saveFingeringEditLog(scoreId: String, text: String?): Boolean {
        val key = FINGERING_EDIT_PREFIX + scoreId
        if (text == null) {
            defaults.removeObjectForKey(key)
        } else {
            defaults.setObject(text, forKey = key)
        }
        return true
    }

    override fun loadAllFingeringEditLogs(): Map<String, String> =
        defaults.dictionaryRepresentation().entries.mapNotNull { (key, value) ->
            val name = key as? String ?: return@mapNotNull null
            if (!name.startsWith(FINGERING_EDIT_PREFIX)) return@mapNotNull null
            val text = value as? String ?: return@mapNotNull null
            name.removePrefix(FINGERING_EDIT_PREFIX) to text
        }.toMap()

    override fun loadScoreMetadataOverrides(): String? =
        defaults.stringForKey(SCORE_METADATA_OVERRIDES_KEY)

    override fun saveScoreMetadataOverrides(text: String) {
        defaults.setObject(text, forKey = SCORE_METADATA_OVERRIDES_KEY)
    }

    override fun loadSetlists(): String? = defaults.stringForKey(SETLISTS_KEY)

    override fun saveSetlists(text: String) {
        defaults.setObject(text, forKey = SETLISTS_KEY)
    }

    override fun loadAppearance(): String =
        defaults.stringForKey(APPEARANCE_KEY) ?: AppAppearance.SYSTEM.wire

    override fun saveAppearance(wire: String) {
        defaults.setObject(wire, forKey = APPEARANCE_KEY)
    }

    override fun loadLibrarySort(): String =
        defaults.stringForKey(LIBRARY_SORT_KEY) ?: LibrarySort.TITLE.wire

    override fun saveLibrarySort(wire: String) {
        defaults.setObject(wire, forKey = LIBRARY_SORT_KEY)
    }

    override fun loadLibraryView(): String =
        defaults.stringForKey(LIBRARY_VIEW_KEY) ?: LibraryView.GRID.wire

    override fun saveLibraryView(wire: String) {
        defaults.setObject(wire, forKey = LIBRARY_VIEW_KEY)
    }

    override fun loadRecentlyOpened(): String? = defaults.stringForKey(RECENTLY_OPENED_KEY)

    override fun saveRecentlyOpened(text: String) {
        defaults.setObject(text, forKey = RECENTLY_OPENED_KEY)
    }

    override fun loadHalfPageTurns(): Boolean = defaults.boolForKey(HALF_PAGE_TURNS_KEY)

    override fun saveHalfPageTurns(enabled: Boolean) {
        defaults.setBool(enabled, forKey = HALF_PAGE_TURNS_KEY)
    }

    override fun loadHalfPageSplits(): String? = defaults.stringForKey(HALF_PAGE_SPLITS_KEY)

    override fun saveHalfPageSplits(text: String) {
        defaults.setObject(text, forKey = HALF_PAGE_SPLITS_KEY)
    }

    override fun loadScoreAudioTracks(): String? = defaults.stringForKey(AUDIO_TRACKS_KEY)

    override fun saveScoreAudioTracks(text: String) {
        defaults.setObject(text, forKey = AUDIO_TRACKS_KEY)
    }

    override fun loadMetronomeSpec(): String? = defaults.stringForKey(METRONOME_SPEC_KEY)

    override fun saveMetronomeSpec(text: String) {
        defaults.setObject(text, forKey = METRONOME_SPEC_KEY)
    }

    override fun loadMetronomeScoreSettings(): String? =
        defaults.stringForKey(METRONOME_SCORE_SETTINGS_KEY)

    override fun saveMetronomeScoreSettings(text: String) {
        defaults.setObject(text, forKey = METRONOME_SCORE_SETTINGS_KEY)
    }

    override fun loadTunerPreferences(): String? = defaults.stringForKey(TUNER_PREFERENCES_KEY)

    override fun saveTunerPreferences(text: String) {
        defaults.setObject(text, forKey = TUNER_PREFERENCES_KEY)
    }

    override fun loadPracticeStrictness(): String =
        defaults.stringForKey(PRACTICE_STRICTNESS_KEY) ?: Strictness.STANDARD.wire

    override fun savePracticeStrictness(wire: String) {
        defaults.setObject(wire, forKey = PRACTICE_STRICTNESS_KEY)
    }

    override fun loadWelcomeSeen(): Boolean = defaults.boolForKey(WELCOME_SEEN_KEY)

    override fun saveWelcomeSeen(seen: Boolean) {
        defaults.setBool(seen, forKey = WELCOME_SEEN_KEY)
    }

    override fun loadPendingRecognitionJobs(): String? =
        defaults.stringForKey(PENDING_RECOGNITION_JOBS_KEY)

    override fun savePendingRecognitionJobs(text: String?) {
        if (text == null) {
            defaults.removeObjectForKey(PENDING_RECOGNITION_JOBS_KEY)
        } else {
            defaults.setObject(text, forKey = PENDING_RECOGNITION_JOBS_KEY)
        }
    }

    private fun originalPageKey(originalId: String): String = ORIGINAL_PAGE_PREFIX + originalId

    private companion object {
        const val KEY: String = "com.guitarscore.annotation.level"
        const val TAB_RHYTHM_KEY: String = "com.guitarscore.tab.rhythm"
        const val ANNOTATION_INK_KEY: String = "com.guitarscore.annotation.ink"
        const val ANNOTATION_PEN_WIDTH_KEY: String = "com.guitarscore.annotation.penWidth"
        const val KEEP_AWAKE_KEY: String = "com.guitarscore.keep.awake"
        const val DEFAULT_SPEED_KEY: String = "com.guitarscore.playback.speed"
        const val LOOP_PLAYBACK_KEY: String = "com.guitarscore.playback.loop"
        const val DEFAULT_LOOP_MODE_KEY: String = "com.guitarscore.playback.loopMode"
        const val TRANSLATION_MODE_KEY: String = "com.guitarscore.translation.mode"
        const val TRANSLATION_CACHE_KEY: String = "com.guitarscore.translation.cache"
        const val APPEARANCE_KEY: String = "com.guitarscore.appearance"
        const val ORIGINAL_PAGE_PREFIX: String = "com.guitarscore.original.page."
        const val READER_BOOKMARKS_KEY: String = "com.guitarscore.reader.bookmarks"
        const val READER_POSITIONS_KEY: String = "com.guitarscore.reader.positions"
        const val READER_ZOOM_PREFERENCES_KEY: String = "com.guitarscore.reader.zoomPreferences"
        const val READER_SCROLL_PREFERENCES_KEY: String = "com.guitarscore.reader.scrollPreferences"
        const val ORIGINAL_ZOOM_PREFERENCES_KEY: String = "com.guitarscore.original.zoomPreferences"
        const val ORIGINAL_SCROLL_PREFERENCES_KEY: String = "com.guitarscore.original.scrollPreferences"
        const val SCORE_METADATA_OVERRIDES_KEY: String = "com.guitarscore.score.metadata"
        const val SETLISTS_KEY: String = "com.guitarscore.setlists"
        const val LIBRARY_SORT_KEY: String = "com.guitarscore.library.sort"
        const val LIBRARY_VIEW_KEY: String = "com.guitarscore.library.view"
        const val RECENTLY_OPENED_KEY: String = "com.guitarscore.library.recent"
        const val HALF_PAGE_TURNS_KEY: String = "com.guitarscore.reader.halfPageTurns"
        const val HALF_PAGE_SPLITS_KEY: String = "com.guitarscore.reader.halfPageSplits"
        const val AUDIO_TRACKS_KEY: String = "com.guitarscore.reader.audioTracks"
        const val METRONOME_SPEC_KEY: String = "com.guitarscore.metronome.spec"
        const val METRONOME_SCORE_SETTINGS_KEY: String = "com.guitarscore.metronome.scores"
        const val TUNER_PREFERENCES_KEY: String = "com.guitarscore.tuner.preferences"
        const val PRACTICE_STRICTNESS_KEY: String = "com.guitarscore.practice.strictness"
        const val WELCOME_SEEN_KEY: String = "com.guitarscore.welcome.seen"
        const val PENDING_RECOGNITION_JOBS_KEY: String = "com.guitarscore.recognition.pending"
        const val FINGERING_EDIT_PREFIX: String = "com.guitarscore.fingering.edit."
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings = IosScoreAnnotationSettings()
