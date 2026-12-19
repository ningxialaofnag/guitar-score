package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel

/**
 * jvm：只用于单元测试，放在内存里，测试不写盘、不污染开发机。
 * 同一进程内保存的值对后续读取可见（与平台一致）。
 */
private object JvmScoreAnnotationSettings : ScoreAnnotationSettings {
    private var level: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL
    private var translationMode: String = MetadataTranslationMode.ORIGINAL.wire
    private var translationCache: String? = null
    private var annotationInk: String = AnnotationInk.BROWN.wire
    private var annotationPenWidth: String = AnnotationPenWidth.MEDIUM.wire
    private val originalPages = mutableMapOf<String, Int>()
    private var defaultSpeed: Double = 1.0
    private var defaultLoopMode: ReaderLoopMode = ReaderLoopMode.OFF
    private var readerBookmarks: String? = null
    private var scoreMetadataOverrides: String? = null
    private var setlists: String? = null
    private var librarySort: String = LibrarySort.TITLE.wire
    private var libraryView: String = LibraryView.GRID.wire
    private var recentlyOpened: String? = null
    private var halfPageTurns: Boolean = false
    private var halfPageSplits: String? = null
    private var scoreAudioTracks: String? = null
    private var metronomeSpec: String? = null
    private var metronomeScoreSettings: String? = null
    private var tunerPreferences: String? = null
    private var pendingRecognitionJobs: String? = null
    private val fingeringEditLogs = mutableMapOf<String, String>()

    override fun load(): AnnotationLevel = level

    override fun save(level: AnnotationLevel) {
        this.level = level
    }

    override fun loadTranslationMode(): String = translationMode

    override fun saveTranslationMode(wire: String) {
        translationMode = wire
    }

    override fun loadTranslationCache(): String? = translationCache

    override fun saveTranslationCache(text: String) {
        translationCache = text
    }

    override fun loadAnnotationInk(): String = annotationInk

    override fun saveAnnotationInk(wire: String) {
        annotationInk = wire
    }

    override fun loadAnnotationPenWidth(): String = annotationPenWidth

    override fun saveAnnotationPenWidth(wire: String) {
        annotationPenWidth = wire
    }

    override fun loadDefaultSpeed(): Double = defaultSpeed

    override fun saveDefaultSpeed(rate: Double) {
        defaultSpeed = rate
    }

    override fun loadLoopPlayback(): Boolean = loadDefaultLoopMode() != ReaderLoopMode.OFF

    override fun saveLoopPlayback(enabled: Boolean) {
        defaultLoopMode = if (enabled) ReaderLoopMode.WHOLE else ReaderLoopMode.OFF
    }

    override fun loadDefaultLoopMode(): ReaderLoopMode = defaultLoopMode

    override fun saveDefaultLoopMode(mode: ReaderLoopMode) {
        defaultLoopMode = mode
    }

    override fun loadOriginalPage(originalId: String): Int =
        originalPages[originalId]?.coerceAtLeast(0) ?: 0

    override fun saveOriginalPage(originalId: String, page: Int) {
        originalPages[originalId] = page.coerceAtLeast(0)
    }

    override fun clearOriginalPage(originalId: String) {
        originalPages.remove(originalId)
    }

    override fun loadReaderBookmarks(): String? = readerBookmarks

    override fun saveReaderBookmarks(text: String) {
        readerBookmarks = text
    }

    override fun loadFingeringEditLog(scoreId: String): String? = fingeringEditLogs[scoreId]

    override fun saveFingeringEditLog(scoreId: String, text: String?): Boolean {
        if (text == null) {
            fingeringEditLogs.remove(scoreId)
        } else {
            fingeringEditLogs[scoreId] = text
        }
        return true
    }

    override fun loadAllFingeringEditLogs(): Map<String, String> = fingeringEditLogs.toMap()

    override fun loadScoreMetadataOverrides(): String? = scoreMetadataOverrides

    override fun saveScoreMetadataOverrides(text: String) {
        scoreMetadataOverrides = text
    }

    override fun loadSetlists(): String? = setlists

    override fun saveSetlists(text: String) {
        setlists = text
    }

    override fun loadLibrarySort(): String = librarySort

    override fun saveLibrarySort(wire: String) {
        librarySort = wire
    }

    override fun loadLibraryView(): String = libraryView

    override fun saveLibraryView(wire: String) {
        libraryView = wire
    }

    override fun loadRecentlyOpened(): String? = recentlyOpened

    override fun saveRecentlyOpened(text: String) {
        recentlyOpened = text
    }

    override fun loadHalfPageTurns(): Boolean = halfPageTurns

    override fun saveHalfPageTurns(enabled: Boolean) {
        halfPageTurns = enabled
    }

    override fun loadHalfPageSplits(): String? = halfPageSplits

    override fun saveHalfPageSplits(text: String) {
        halfPageSplits = text
    }

    override fun loadScoreAudioTracks(): String? = scoreAudioTracks

    override fun saveScoreAudioTracks(text: String) {
        scoreAudioTracks = text
    }

    override fun loadMetronomeSpec(): String? = metronomeSpec

    override fun saveMetronomeSpec(text: String) {
        metronomeSpec = text
    }

    override fun loadMetronomeScoreSettings(): String? = metronomeScoreSettings

    override fun saveMetronomeScoreSettings(text: String) {
        metronomeScoreSettings = text
    }

    override fun loadTunerPreferences(): String? = tunerPreferences

    override fun saveTunerPreferences(text: String) {
        tunerPreferences = text
    }

    override fun loadPendingRecognitionJobs(): String? = pendingRecognitionJobs

    override fun savePendingRecognitionJobs(text: String?) {
        pendingRecognitionJobs = text
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings = JvmScoreAnnotationSettings
