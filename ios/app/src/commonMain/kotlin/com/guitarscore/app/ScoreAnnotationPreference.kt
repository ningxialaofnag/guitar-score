package com.guitarscore.app

import com.guitarscore.contract.Strictness
import com.guitarscore.core.layout.AnnotationLevel

/**
 * 谱面标注层级的用户偏好（路线 §7.2、ADR-044）。
 *
 * 层级是排版输入（换层级要重排文档），所以界面切换必须走 [ScoreEditHost.setAnnotationLevel]，
 * 不能只改渲染参数。偏好只是「记住用户选过哪一档」，不参与排版计算。
 *
 * 默认 [AnnotationLevel.PERFORMANCE]：正常看谱只保留推不出来的例外与难处提示，
 * 不显示左手圈号、pima 只在关键处出现（2026-12-16 用户反馈：满屏指法太乱）；
 * 校对（编辑指法）时由外壳强制 [AnnotationLevel.FULL]，用户不会因为默认值丢掉全标。
 */
interface ScoreAnnotationSettings {
    /** 当前保存的层级；从未设置过时返回 [DEFAULT_ANNOTATION_LEVEL]。 */
    fun load(): AnnotationLevel

    /** 记住用户选的层级。 */
    fun save(level: AnnotationLevel)

    /**
     * 是否绘制六线谱自身的节奏（符干/符尾/符杠）。产品化 R1 起默认关：
     * 上方五线谱已经承载节奏，默认再画一排符干在屏幕上像孤立竖线；
     * 用户在设置里可重新打开。只是渲染开关，不改排版与页数。
     */
    fun loadTabRhythm(): Boolean = false

    /** 记住六线谱节奏开关。 */
    fun saveTabRhythm(enabled: Boolean) {}

    /** R58：手写批注上一支笔的墨色与笔宽；只影响之后的新笔迹，旧笔迹保留各自的值。R64 随整库备份。 */
    fun loadAnnotationInk(): String = AnnotationInk.BROWN.wire

    fun saveAnnotationInk(wire: String) {}

    fun loadAnnotationPenWidth(): String = AnnotationPenWidth.MEDIUM.wire

    fun saveAnnotationPenWidth(wire: String) {}

    /**
     * 屏幕常亮（整改 F-1）：打开后整个 App 可见期间不自动锁屏；默认关，
     * 按系统设置自动锁定。演奏模式本身仍保持常亮，与这个开关无关。
     */
    fun loadKeepAwake(): Boolean = false

    fun saveKeepAwake(enabled: Boolean) {}

    /**
     * 演奏设置（R3）：打开一首谱面时播放器的默认速度与循环。
     * 看谱中仍可在「工具」里临时调整，不改这里的默认值。
     */
    fun loadDefaultSpeed(): Double = 1.0

    fun saveDefaultSpeed(rate: Double) {}

    fun loadLoopPlayback(): Boolean = false

    fun saveLoopPlayback(enabled: Boolean) {}

    /**
     * R45：默认循环不再只有开/关，可以是看谱工具里的同一组三档。
     * 旧实现只实现了 Boolean 版；默认映射保证仍能读回「开 = 整曲、关 = 关」。
     */
    fun loadDefaultLoopMode(): ReaderLoopMode =
        if (loadLoopPlayback()) ReaderLoopMode.WHOLE else ReaderLoopMode.OFF

    fun saveDefaultLoopMode(mode: ReaderLoopMode) {
        saveLoopPlayback(mode != ReaderLoopMode.OFF)
    }

    /**
     * G-3：谱面信息翻译的显示模式。默认只看原文，避免未经同意把曲名发给在线服务；
     * 用户选「中英对照」或「只中文」后才开始翻译。
     */
    fun loadTranslationMode(): String = MetadataTranslationMode.ORIGINAL.wire

    fun saveTranslationMode(wire: String) {}

    /** G-3：译文缓存的纯文本编码（见 [encodeMetadataTranslationCache]）；空表示没有缓存。 */
    fun loadTranslationCache(): String? = null

    fun saveTranslationCache(text: String) {}

    /**
     * 原乐谱查看器上次看到的页（0 起，默认 0）。按原谱 id 记，跨重启保留；
     * 原谱来自内容哈希，同一 id 页数不变，调用方仍按当前页数夹紧。
     */
    fun loadOriginalPage(originalId: String): Int = 0

    fun saveOriginalPage(originalId: String, page: Int) {}

    /**
     * R70：原谱查看器按原谱记住的放大倍率（[encodeOriginalZoomPreferences] 文本）。
     * 没设置过或倍率回到整页适应时不含这份原谱；跨重启保留。
     */
    fun loadOriginalZoomPreferences(): String? = null

    fun saveOriginalZoomPreferences(text: String) {}

    /**
     * R73：原谱页内滚动位置（[encodeOriginalScrollPreferences] 文本）。只记
     * 用户真正滚动过的页，默认整页不写；跨重启保留，删原谱时清掉。
     */
    fun loadOriginalScrollPreferences(): String? = null

    fun saveOriginalScrollPreferences(text: String) {}

    /**
     * 删原谱时把它的上次页记录整个移除，而不是留下一个无意义的 0。
     * 默认实现仍回到第 1 页，平台实现可直接删除对应的偏好键。
     */
    fun clearOriginalPage(originalId: String) {
        saveOriginalPage(originalId, 0)
    }

    /**
     * R17：看谱页书签的 [encodeReaderBookmarks] 文本；从没加过时返回 null。
     * 只存书签本身（score id → 0 起页号），不改乐谱、不进排版。
     */
    fun loadReaderBookmarks(): String? = null

    fun saveReaderBookmarks(text: String) {}

    /**
     * R18：看谱页阅读位置（[encodeReaderPositions] 文本）；从没读过时返回 null。
     * 只存 progress 本身（score id → 0 起页号），不改乐谱。
     */
    fun loadReaderPositions(): String? = null

    fun saveReaderPositions(text: String) {}

    /**
     * R69：按曲记住的看谱缩放档位（[encodeReaderZoomPreferences] 文本）。
     * 没设置过或选了默认「按宽」时为空；只保存非默认选择，跨重启保留。
     */
    fun loadReaderZoomPreferences(): String? = null

    fun saveReaderZoomPreferences(text: String) {}

    /**
     * R75：指法谱按「曲 × 页」记住的页内滚动位置（[encodeReaderScrollPreferences] 文本）。
     * 只记非页首的位置；跨重启保留，删曲时清掉。
     */
    fun loadReaderScrollPreferences(): String? = null

    fun saveReaderScrollPreferences(text: String) {}

    /**
     * R49：这首谱保存下来的指法编辑记录（[encodeFingeringEditLog] 文本）。
     * 没保存过返回 null；读不出来时由 decode 退回空表，不影响看谱。
     *
     * 按谱 id 分开存：改的是「这首谱的指法」，不是整库设置。清空时传 null。
     */
    fun loadFingeringEditLog(scoreId: String): String? = null

    /** 保存 / 清除一首谱的指法编辑记录；返回是否写入成功。 */
    fun saveFingeringEditLog(scoreId: String, text: String?): Boolean = false

    /**
     * R50：全部已保存的指法编辑记录（score id → [encodeFingeringEditLog] 文本），
     * 供整库备份收集。与 [loadFingeringEditLog] 读的是同一份本机记录；没保存过时为空。
     */
    fun loadAllFingeringEditLogs(): Map<String, String> = emptyMap()

    /**
     * R21：用户重命名过的曲名 / 作曲家（[encodeScoreMetadataOverrides] 文本）。
     * 只覆盖曲库显示，不改原始 MusicXML；没有覆盖时返回 null。
     */
    fun loadScoreMetadataOverrides(): String? = null

    fun saveScoreMetadataOverrides(text: String) {}

    /** R22：用户建的曲目单（[encodeSetlists] 文本）；从未建过时返回 null。 */
    fun loadSetlists(): String? = null

    fun saveSetlists(text: String) {}

    /**
     * 产品化 R9：界面明暗。存 [AppAppearance.wire]；从未设置过时跟随系统，
     * 未知值同样回退跟随系统（设置存储被改坏也不应锁死外观）。
     */
    fun loadAppearance(): String = AppAppearance.SYSTEM.wire

    fun saveAppearance(wire: String) {}

    /** R30：曲库排序与视图；未知值回退「按标题 / 网格」。R64 随整库备份。 */
    fun loadLibrarySort(): String = LibrarySort.TITLE.wire

    fun saveLibrarySort(wire: String) {}

    fun loadLibraryView(): String = LibraryView.GRID.wire

    fun saveLibraryView(wire: String) {}

    /** R30：最近打开顺序（[encodeRecentlyOpened]）；只存本机，不进备份。 */
    fun loadRecentlyOpened(): String? = null

    fun saveRecentlyOpened(text: String) {}

    /**
     * R32：半页翻页（显示选项）。默认关，只影响看谱显示，不改乐谱；
     * R64 起随整库备份迁移，换机恢复显示设置。
     */
    fun loadHalfPageTurns(): Boolean = false

    fun saveHalfPageTurns(enabled: Boolean) {}

    /**
     * R33：半页分隔线位置（[encodeReaderHalfPageSplits] 文本），按谱 id 与锚点页记。
     * 只存显示偏好；从未拖动过时返回 null，全部页仍按 50% 分隔。
     * R64 起随整库备份迁移（按曲谱 id 与锚点页）。
     */
    fun loadHalfPageSplits(): String? = null

    fun saveHalfPageSplits(text: String) {}

    /**
     * R34：按曲谱 id 记的伴奏音频关联（[encodeScoreAudioTracks] 文本）。
     * 本机记录按曲谱 id 的伴奏关联；音频字节与翻页点由 R35 的 AUDIO 备份记录携带。
     */
    fun loadScoreAudioTracks(): String? = null

    fun saveScoreAudioTracks(text: String) {}

    /**
     * R37：节拍器上次用的速度、每小节拍数、细分与首拍重音（[encodeMetronomeSpec] 文本）。
     * 本机跨重启保留，R64 起随整库备份；正在响的状态不保存，下次打开仍由用户点「开始」。
     */
    fun loadMetronomeSpec(): String? = null

    fun saveMetronomeSpec(text: String) {}

    /**
     * R95：按曲谱 id 记的节拍器速度 / 拍号 / 细分 / 重音（[encodeMetronomeScoreSettings] 文本）。
     * 与上面「最近一次用」的全局规格分开：打开别的曲不会串掉已经分别记好的节拍器。
     * 未记过返回 null；删曲时只清该曲的项。
     */
    fun loadMetronomeScoreSettings(): String? = null

    fun saveMetronomeScoreSettings(text: String) {}

    /**
     * R38：调音器的本机偏好（[encodeTunerPreferences] 文本）：A4 参考音高与手动锁定弦。
     * 本机跨重启保留，R64 起随整库备份；没有保存过返回 null，由调用方用默认 440/自动。
     */
    fun loadTunerPreferences(): String? = null

    fun saveTunerPreferences(text: String) {}

    /**
     * R46：实时校准上一遍选的判定严格度（strict / standard / lenient）。
     * 跨重启保留，R64 起随整库备份；不认识的值由 [practiceStrictnessFromWire] 退回「标准」。
     */
    fun loadPracticeStrictness(): String = Strictness.STANDARD.wire

    fun savePracticeStrictness(wire: String) {}

    /**
     * R48：首次启动的上手速览是否已经看过。没看过时启动先给一页手势与入口速览，
     * 「开始使用」之后才进曲库；之后可在「设置 → 操作说明」再看。
     */
    fun loadWelcomeSeen(): Boolean = false

    fun saveWelcomeSeen(seen: Boolean) {}

    /**
     * R117：未完成的整本识别队列（[encodePendingRecognitionJobs] 文本）。
     * 只存本机：它引用的是本机 OriginalLibrary 的 id；null/空串表示没有待续任务。
     */
    fun loadPendingRecognitionJobs(): String? = null

    fun savePendingRecognitionJobs(text: String?) {}
}

/** 产品默认层级（路线 §7.2）。 */
val DEFAULT_ANNOTATION_LEVEL: AnnotationLevel = AnnotationLevel.PERFORMANCE

/**
 * 把持久化的字符串还原成层级。
 *
 * 未知值（旧版本写入、存储被改坏）退回产品默认，不崩；这是偏好存储的容错，不是排版行为。
 */
internal fun annotationLevelFromWire(value: String?): AnnotationLevel =
    AnnotationLevel.entries.firstOrNull { it.wire == value } ?: DEFAULT_ANNOTATION_LEVEL

/** 设置页与看谱工具栏共用的层级名称。 */
val AnnotationLevel.displayName: String
    get() = when (this) {
        AnnotationLevel.FULL -> "全部标注"
        AnnotationLevel.PERFORMANCE -> "演奏默认"
        AnnotationLevel.MINIMAL -> "极简"
        AnnotationLevel.NONE -> "仅五线谱"
        AnnotationLevel.TAB_ONLY -> "仅六线谱"
    }

/** 工具栏上的短名称（按钮宽度有限）。 */
val AnnotationLevel.shortName: String
    get() = when (this) {
        AnnotationLevel.FULL -> "全部"
        AnnotationLevel.PERFORMANCE -> "演奏"
        AnnotationLevel.MINIMAL -> "极简"
        AnnotationLevel.NONE -> "纯谱"
        AnnotationLevel.TAB_ONLY -> "六线"
    }

/** 设置页的一行说明（如实写出当前实现边界：把位号、纯五线谱重排都还没做）。 */
val AnnotationLevel.displayHint: String
    get() = when (this) {
        AnnotationLevel.FULL ->
            "显示全部指法：品位数字、左右手指法"
        AnnotationLevel.PERFORMANCE ->
            "显示品位数字；左右手指法只在必要时出现"
        AnnotationLevel.MINIMAL ->
            "只保留六线谱与换把提示"
        AnnotationLevel.NONE ->
            "只显示五线谱"
        AnnotationLevel.TAB_ONLY ->
            "只显示六线谱与品位数字"
    }

/**
 * 平台缝：偏好存各平台的轻量配置（iOS NSUserDefaults / Android SharedPreferences）。
 * `:ios:app` 是外壳模块，偏好属于外壳，不进 core。
 */
expect fun platformScoreAnnotationSettings(): ScoreAnnotationSettings

/** 内存实现：jvm 单元测试与回退用。 */
class InMemoryScoreAnnotationSettings(
    initial: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL,
    initialTabRhythm: Boolean = false,
    initialAnnotationInk: AnnotationInk = AnnotationInk.BROWN,
    initialAnnotationPenWidth: AnnotationPenWidth = AnnotationPenWidth.MEDIUM,
    initialKeepAwake: Boolean = false,
    initialTranslationMode: MetadataTranslationMode = MetadataTranslationMode.ORIGINAL,
    initialTranslationCache: Map<String, MetadataTranslation> = emptyMap(),
    initialDefaultSpeed: Double = 1.0,
    initialLoopPlayback: Boolean = false,
    initialAppearance: AppAppearance = AppAppearance.SYSTEM,
    initialReaderBookmarks: String? = null,
    initialReaderPositions: String? = null,
    initialReaderZoomPreferences: String? = null,
    initialReaderScrollPreferences: String? = null,
    initialScoreMetadataOverrides: String? = null,
    initialSetlists: List<Setlist> = emptyList(),
    initialLibrarySort: String = LibrarySort.TITLE.wire,
    initialLibraryView: String = LibraryView.GRID.wire,
    initialRecentlyOpened: String? = null,
    initialHalfPageTurns: Boolean = false,
    initialHalfPageSplits: String? = null,
    initialScoreAudioTracks: String? = null,
    initialMetronomeSpec: String? = null,
    initialTunerPreferences: String? = null,
    initialPracticeStrictness: String = Strictness.STANDARD.wire,
    initialWelcomeSeen: Boolean = false,
    initialFingeringEditLogs: Map<String, String> = emptyMap(),
    initialOriginalPages: Map<String, Int> = emptyMap(),
    initialOriginalZoomPreferences: String? = null,
    initialOriginalScrollPreferences: String? = null,
    initialMetronomeScoreSettings: String? = null,
    initialPendingRecognitionJobs: String? = null,
) : ScoreAnnotationSettings {
    private var level: AnnotationLevel = initial
    private var tabRhythm: Boolean = initialTabRhythm
    private var annotationInk: String = initialAnnotationInk.wire
    private var annotationPenWidth: String = initialAnnotationPenWidth.wire
    private var keepAwake: Boolean = initialKeepAwake
    private var defaultSpeed: Double = initialDefaultSpeed
    private var defaultLoopMode: ReaderLoopMode =
        if (initialLoopPlayback) ReaderLoopMode.WHOLE else ReaderLoopMode.OFF
    private var appearance: String = initialAppearance.wire
    private var translationMode: String = initialTranslationMode.wire
    private var translationCache: String? = run {
        val text = encodeMetadataTranslationCache(initialTranslationCache)
        if (initialTranslationCache.isEmpty()) null else text
    }
    private val originalPages: MutableMap<String, Int> = initialOriginalPages.toMutableMap()
    private var originalZoomPreferences: String? = initialOriginalZoomPreferences
    private var originalScrollPreferences: String? = initialOriginalScrollPreferences
    private var readerBookmarks: String? = initialReaderBookmarks
    private var readerPositions: String? = initialReaderPositions
    private var readerZoomPreferences: String? = initialReaderZoomPreferences
    private var readerScrollPreferences: String? = initialReaderScrollPreferences
    private var scoreMetadataOverrides: String? = initialScoreMetadataOverrides
    private var setlists: String? = if (initialSetlists.isEmpty()) null else encodeSetlists(initialSetlists)
    private var librarySort: String = initialLibrarySort
    private var libraryView: String = initialLibraryView
    private var recentlyOpened: String? = initialRecentlyOpened
    private var halfPageTurns: Boolean = initialHalfPageTurns
    private var halfPageSplits: String? = initialHalfPageSplits
    private var scoreAudioTracks: String? = initialScoreAudioTracks
    private var metronomeSpec: String? = initialMetronomeSpec
    private var metronomeScoreSettings: String? = initialMetronomeScoreSettings
    private var tunerPreferences: String? = initialTunerPreferences
    private var practiceStrictness: String = initialPracticeStrictness
    private var welcomeSeen: Boolean = initialWelcomeSeen
    private var pendingRecognitionJobs: String? = initialPendingRecognitionJobs
    private val fingeringEditLogs: MutableMap<String, String> =
        initialFingeringEditLogs.toMutableMap()

    override fun load(): AnnotationLevel = level

    override fun save(level: AnnotationLevel) {
        this.level = level
    }

    override fun loadTabRhythm(): Boolean = tabRhythm

    override fun saveTabRhythm(enabled: Boolean) {
        tabRhythm = enabled
    }

    override fun loadAnnotationInk(): String = annotationInk

    override fun saveAnnotationInk(wire: String) {
        annotationInk = wire
    }

    override fun loadAnnotationPenWidth(): String = annotationPenWidth

    override fun saveAnnotationPenWidth(wire: String) {
        annotationPenWidth = wire
    }

    override fun loadKeepAwake(): Boolean = keepAwake

    override fun saveKeepAwake(enabled: Boolean) {
        keepAwake = enabled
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

    override fun loadAppearance(): String = appearance

    override fun saveAppearance(wire: String) {
        appearance = wire
    }

    override fun loadTranslationMode(): String = translationMode

    override fun saveTranslationMode(wire: String) {
        translationMode = wire
    }

    override fun loadTranslationCache(): String? = translationCache

    override fun saveTranslationCache(text: String) {
        translationCache = text
    }

    override fun loadOriginalPage(originalId: String): Int =
        originalPages[originalId]?.coerceAtLeast(0) ?: 0

    override fun saveOriginalPage(originalId: String, page: Int) {
        originalPages[originalId] = page.coerceAtLeast(0)
    }

    override fun clearOriginalPage(originalId: String) {
        originalPages.remove(originalId)
    }

    /** 仅供单测确认「删除记录」而不是「写回 0」；不属于产品接口。 */
    internal fun originalPagesSnapshot(): Map<String, Int> = originalPages.toMap()

    override fun loadOriginalZoomPreferences(): String? = originalZoomPreferences

    override fun saveOriginalZoomPreferences(text: String) {
        originalZoomPreferences = text
    }

    override fun loadOriginalScrollPreferences(): String? = originalScrollPreferences

    override fun saveOriginalScrollPreferences(text: String) {
        originalScrollPreferences = text
    }

    override fun loadReaderBookmarks(): String? = readerBookmarks

    override fun saveReaderBookmarks(text: String) {
        readerBookmarks = text
    }

    override fun loadReaderPositions(): String? = readerPositions

    override fun saveReaderPositions(text: String) {
        readerPositions = text
    }

    override fun loadReaderZoomPreferences(): String? = readerZoomPreferences

    override fun saveReaderZoomPreferences(text: String) {
        readerZoomPreferences = text
    }

    override fun loadReaderScrollPreferences(): String? = readerScrollPreferences

    override fun saveReaderScrollPreferences(text: String) {
        readerScrollPreferences = text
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

    override fun loadPracticeStrictness(): String = practiceStrictness

    override fun savePracticeStrictness(wire: String) {
        practiceStrictness = wire
    }

    override fun loadWelcomeSeen(): Boolean = welcomeSeen

    override fun saveWelcomeSeen(seen: Boolean) {
        welcomeSeen = seen
    }

    override fun loadPendingRecognitionJobs(): String? = pendingRecognitionJobs

    override fun savePendingRecognitionJobs(text: String?) {
        pendingRecognitionJobs = text
    }
}
