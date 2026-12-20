package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationCodec
import com.guitarscore.app.annotation.AnnotationStore
import com.guitarscore.app.annotation.OriginalInkCodec
import com.guitarscore.app.annotation.OriginalInkStore
import com.guitarscore.app.metronome.MetronomeSpec
import com.guitarscore.app.metronome.decodeMetronomeSpec
import com.guitarscore.app.metronome.decodeMetronomeScoreSettings
import com.guitarscore.app.metronome.encodeMetronomeSpec
import com.guitarscore.app.metronome.encodeMetronomeScoreSettings
import com.guitarscore.app.omr.sha256Hex
import com.guitarscore.app.tuner.TunerPreferences
import com.guitarscore.app.tuner.decodeTunerPreferences
import com.guitarscore.app.tuner.encodeTunerPreferences
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * G-1 整库备份（不含内置示范曲）：
 * - 指法谱：原始 MusicXML 字节；
 * - 原乐谱：PDF/图片字节 + 原文件名；
 * - SourceLink 链接表；
 * - 批注（原文 `.msa` 文本）与用户偏好（显示、演奏、主题与曲名语言）。
 * - R35：用户伴奏音频的原始字节、显示名与翻页点（旧备份没有 AUDIO 记录）。
 * - R50：R49 保存的指法编辑操作序列（旧备份没有 FINGERING 记录）。
 * - R64：补齐后续加入的设置（笔色笔粗、校准严格度、曲库排序/视图、半页翻页与
 *   分隔位置、节拍器、调音器）；旧备份缺这些偏好时保持本机当前值不动。
 * - R66：原乐谱查看器的上次读到页（ORIGPOSITION）；旧备份缺这项时保留本机进度。
 * - R69：指法谱按曲记住的缩放档位（ZOOM）；旧备份缺这项时保留本机显示偏好。
 * - R70：原谱按份记住的放大倍率（ORIGZOOM）；旧备份缺这项时保留本机原谱倍率。
 * - R74：原谱按页记住的页内段落（ORIGSCROLL）；旧备份缺这项时保留本机原谱段落。
 * - R93：指法谱按页记住的页内段落（READSCROLL）；旧备份缺这项时保留本机指法谱段落。
 * - R95：按曲分别记住的节拍器速度与拍号（METROSCORE）；旧备份缺这项时保留本机记录。
 * - R131：原谱名下已保存的校对页（PROOFREADPAGE）。R118 后它是校对修改的底稿，
 *   不再是可丢的临时缓存；旧备份缺这项时保留本机页缓存。
 *
 * 文件是 UTF-8 文本，二进制统一 Base64，便于系统「文件」App/iCloud Drive 直接流转，
 * 也方便用 cat 检查是否被截断。`contracts/`、`UserLibrary` 与 `OriginalLibrary` 的
 * 现有语义均不改。
 */
@OptIn(ExperimentalEncodingApi::class)
object LibraryBackup {
    const val MAGIC: String = "GSBK1"
    private const val NO_LEVEL = "~"

    fun encode(bundle: BackupBundle): ByteArray = buildString {
        appendLine(MAGIC)
        val level = bundle.settings.annotationLevelWire
        if (level != null) {
            val tabRhythm = if (bundle.settings.showTabRhythm == true) "1" else "0"
            val keepAwake = when (bundle.settings.keepScreenAwake) {
                true -> "1"
                false -> "0"
                null -> "~"
            }
            val appearance = bundle.settings.appearanceWire ?: "~"
            val translation = bundle.settings.translationModeWire ?: "~"
            val defaultSpeed = bundle.settings.defaultSpeed?.toString() ?: "~"
            val loop = when (bundle.settings.loopPlayback) {
                true -> "1"
                false -> "0"
                null -> "~"
            }
            val loopMode = bundle.settings.loopModeWire?.let { " $it" }.orEmpty()
            appendLine(
                "SETTINGS $level $tabRhythm $keepAwake $appearance $translation " +
                    "$defaultSpeed $loop$loopMode",
            )
        }
        // R64：新增设置各自一条 PREF，值不含空格；旧读取器不认识也只影响更新 backups，
        // 旧备份（没有这些行）仍由当前读取器正常读入。
        bundle.settings.annotationInkWire?.let { appendLine("PREF ink $it") }
        bundle.settings.annotationPenWidthWire?.let { appendLine("PREF inkWidth $it") }
        bundle.settings.practiceStrictnessWire?.let { appendLine("PREF strictness $it") }
        bundle.settings.librarySortWire?.let { appendLine("PREF sort $it") }
        bundle.settings.libraryViewWire?.let { appendLine("PREF view $it") }
        bundle.settings.halfPageTurns?.let {
            appendLine("PREF halfPage ${if (it) "1" else "0"}")
        }
        bundle.settings.metronomeWire?.let { appendLine("PREF metronome $it") }
        bundle.settings.tunerWire?.let { appendLine("PREF tuner $it") }
        // R95：每首谱各自的节拍器设置。全局 PREF metronome 仍只记最近一次用。
        for ((scoreId, spec) in bundle.metronomeByScore.entries.sortedBy { it.key }) {
            if (scoreId.isEmpty()) continue
            appendLine("METROSCORE ${b64(scoreId)} ${encodeMetronomeSpec(spec)}")
        }
        for (score in bundle.scores) {
            appendLine("SCORE ${b64(score.id)} ${b64(score.bytes)}")
        }
        for (original in bundle.originals) {
            appendLine(
                "ORIGINAL ${b64(original.id)} ${b64(original.name)} ${b64(original.bytes)}",
            )
        }
        // R131：校对保存页是用户修改过的谱面底稿，不再是可丢的临时中间产物。
        for (page in bundle.proofreadingPages) {
            if (!isSafeScoreId(page.originalId) || page.pageIndex < 0 || page.bytes.isEmpty()) continue
            appendLine(
                "PROOFREADPAGE ${b64(page.originalId)} ${page.pageIndex} ${b64(page.bytes)}",
            )
        }
        for ((originalId, scoreId) in bundle.links) {
            appendLine("LINK ${b64(originalId)} ${b64(scoreId)}")
        }
        for (annotation in bundle.annotations) {
            appendLine(
                "ANNOTATION ${b64(annotation.scoreId)} ${b64(annotation.text.encodeToByteArray())}",
            )
        }
        for (ink in bundle.originalInks) {
            appendLine(
                "ORIGINK ${b64(ink.originalId)} ${b64(ink.text.encodeToByteArray())}",
            )
        }
        for ((scoreId, pages) in bundle.bookmarks.entries.sortedBy { it.key }) {
            val valid = pages.filter { it >= 0 }.distinct().sorted()
            if (scoreId.isEmpty() || valid.isEmpty()) continue
            appendLine("BOOKMARK ${b64(scoreId)} ${valid.joinToString(",")}")
        }
        for ((scoreId, page) in bundle.positions.entries.sortedBy { it.key }) {
            if (scoreId.isEmpty() || page < 0) continue
            appendLine("POSITION ${b64(scoreId)} $page")
        }
        // R69：按曲的缩放档也跟谱走；默认「按宽」不写记录，只有用户明选过的档位才备份。
        for ((scoreId, pref) in bundle.readerZooms.entries.sortedBy { it.key }) {
            if (scoreId.isEmpty() || pref.mode == ReaderZoomMode.FIT_WIDTH) continue
            append("ZOOM ${b64(scoreId)} ${readerZoomModeWire(pref.mode)}")
            if (pref.mode == ReaderZoomMode.CUSTOM) {
                val zoom = pref.customZoom
                if (zoom == null || !zoom.isFinite() || zoom !in READER_MIN_ZOOM..READER_MAX_ZOOM) continue
                append(" $zoom")
            }
            append('\n')
        }
        for ((originalId, page) in bundle.originalPositions.entries.sortedBy { it.key }) {
            if (originalId.isEmpty() || page < 0) continue
            appendLine("ORIGPOSITION ${b64(originalId)} $page")
        }
        for ((originalId, zoom) in bundle.originalZooms.entries.sortedBy { it.key }) {
            if (originalId.isEmpty() || !zoom.isFinite()) continue
            val safe = originalZoomClamp(zoom)
            if (safe == ORIGINAL_DEFAULT_ZOOM) continue
            appendLine("ORIGZOOM ${b64(originalId)} $safe")
        }
        for ((originalId, pages) in bundle.originalScrolls.entries.sortedBy { it.key }) {
            if (originalId.isEmpty()) continue
            for ((page, scroll) in pages.entries.sortedBy { it.key }) {
                val x = scroll.x.coerceAtLeast(0)
                val y = scroll.y.coerceAtLeast(0)
                if (page < 0 || (x == 0 && y == 0)) continue
                appendLine("ORIGSCROLL ${b64(originalId)} $page $x $y")
            }
        }
        // R93：指法谱按「曲 × 页」的滚动段落也随整库备份走；页首 (0,0) 不写记录。
        for ((scoreId, pages) in bundle.readerScrolls.entries.sortedBy { it.key }) {
            if (scoreId.isEmpty()) continue
            for ((page, scroll) in pages.entries.sortedBy { it.key }) {
                val x = scroll.x.coerceAtLeast(0)
                val y = scroll.y.coerceAtLeast(0)
                if (page < 0 || (x == 0 && y == 0)) continue
                appendLine("READSCROLL ${b64(scoreId)} $page $x $y")
            }
        }
        for ((scoreId, text) in bundle.fingeringEdits.entries.sortedBy { it.key }) {
            if (scoreId.isEmpty() || text.isBlank()) continue
            appendLine("FINGERING ${b64(scoreId)} ${b64(text.encodeToByteArray())}")
        }
        if (bundle.metadata.isNotEmpty()) {
            appendLine("METADATA ${b64(encodeScoreMetadataOverrides(bundle.metadata).encodeToByteArray())}")
        }
        for (setlist in bundle.setlists) {
            val ids = if (setlist.scoreIds.isEmpty()) {
                "-"
            } else {
                setlist.scoreIds.joinToString(",") { b64(it) }
            }
            appendLine("SETLIST ${b64(setlist.id)} ${b64(setlist.name)} $ids")
        }
        for (audio in bundle.audioTracks) {
            appendLine(
                "AUDIO ${b64(audio.scoreId)} ${b64(audio.displayName)} " +
                    "${encodeAudioTurnPointsForBackup(audio.turnPoints)} ${b64(audio.bytes)}",
            )
        }
        for ((scoreId, pages) in bundle.halfPageSplits.entries.sortedBy { it.key }) {
            if (scoreId.isEmpty()) continue
            for ((page, raw) in pages.entries.sortedBy { it.key }) {
                val split = readerHalfTurnSplit(raw)
                if (page < 0 || split == HALF_TURN_DEFAULT_SPLIT) continue
                appendLine("HALFSPLIT ${b64(scoreId)} $page $split")
            }
        }
    }.encodeToByteArray()

    /** 任何格式错误、截断、Base64 失败都返回 null，调用方提示“不是有效备份”而不是半恢复。 */
    @OptIn(ExperimentalEncodingApi::class)
    fun decode(bytes: ByteArray): BackupBundle? = runCatching {
        val lines = bytes.decodeToString().split('\n')
        require(lines.firstOrNull() == MAGIC) { "bad magic" }
        var settings = BackupSettings()
        val scores = ArrayList<BackupScore>()
        val originals = ArrayList<BackupOriginal>()
        val proofreadingPages = ArrayList<BackupProofreadingPage>()
        val links = LinkedHashMap<String, String>()
        val annotations = ArrayList<BackupAnnotation>()
        val originalInks = ArrayList<BackupOriginalInk>()
        val bookmarks = LinkedHashMap<String, Set<Int>>()
        val positions = LinkedHashMap<String, Int>()
        val readerZooms = LinkedHashMap<String, ReaderZoomPreference>()
        val originalPositions = LinkedHashMap<String, Int>()
        val originalZooms = LinkedHashMap<String, Float>()
        val originalScrolls = LinkedHashMap<String, MutableMap<Int, OriginalViewerScroll>>()
        val readerScrolls = LinkedHashMap<String, MutableMap<Int, ReaderPageScroll>>()
        val fingeringEdits = LinkedHashMap<String, String>()
        var metadata: Map<String, ScoreMetadataOverride> = emptyMap()
        val setlists = ArrayList<Setlist>()
        val audioTracks = ArrayList<BackupAudioTrack>()
        val halfPageSplits = LinkedHashMap<String, MutableMap<Int, Float>>()
        val metronomeByScore = LinkedHashMap<String, MetronomeSpec>()
        for (raw in lines.drop(1)) {
            val line = raw.trimEnd('\r')
            if (line.isBlank()) continue
            val parts = line.split(' ')
            when (parts.firstOrNull()) {
                "SETTINGS" -> {
                    // 旧备份依次只有 3 / 4 个字段；后面的主题、曲名语言、默认速度、循环
                    // 是 R13 追加的，R45 又追加了默认循环的具体档位；缺省时保持用户当前偏好不动。
                    require(parts.size in 3..9) { "bad SETTINGS" }
                    val level = parts[1].takeIf { it != NO_LEVEL } ?: return@runCatching null
                    settings = settings.copy(
                        annotationLevelWire = level,
                        showTabRhythm = when (parts[2]) {
                            "1" -> true
                            "0" -> false
                            else -> error("bad tab rhythm")
                        },
                        keepScreenAwake = when (parts.getOrNull(3)) {
                            "1" -> true
                            "0" -> false
                            null, "~" -> null
                            else -> error("bad keep awake")
                        },
                        appearanceWire = parts.getOrNull(4)?.takeIf { it != NO_LEVEL }?.also {
                            require(appAppearanceFromWire(it).wire == it) { "bad appearance" }
                        },
                        translationModeWire = parts.getOrNull(5)?.takeIf { it != NO_LEVEL }?.also {
                            require(MetadataTranslationMode.entries.any { mode -> mode.wire == it }) {
                                "bad translation mode"
                            }
                        },
                        defaultSpeed = parts.getOrNull(6)?.takeIf { it != NO_LEVEL }?.let {
                            it.toDoubleOrNull()?.takeIf { rate -> rate.isFinite() && rate > 0.0 }
                                ?: error("bad default speed")
                        },
                        loopPlayback = parts.getOrNull(7)?.let {
                            when (it) {
                                "1" -> true
                                "0" -> false
                                "~" -> null
                                else -> error("bad loop playback")
                            }
                        },
                        loopModeWire = parts.getOrNull(8)?.takeIf { it != NO_LEVEL }?.also {
                            require(readerLoopModeFromWire(it).wire == it) { "bad loop mode" }
                        },
                    )
                }
                "SCORE" -> {
                    require(parts.size == 3) { "bad SCORE" }
                    scores.add(BackupScore(unb64Text(parts[1]), unb64(parts[2])))
                }
                "ORIGINAL" -> {
                    require(parts.size == 4) { "bad ORIGINAL" }
                    originals.add(
                        BackupOriginal(
                            id = unb64Text(parts[1]),
                            name = unb64(parts[2]).decodeToString(),
                            bytes = unb64(parts[3]),
                        ),
                    )
                }
                "PROOFREADPAGE" -> {
                    require(parts.size == 4) { "bad PROOFREADPAGE" }
                    val originalId = unb64Text(parts[1])
                    val page = parts[2].toIntOrNull() ?: error("bad proofreading page")
                    require(isSafeScoreId(originalId) && page >= 0) { "bad proofreading page key" }
                    val pageBytes = unb64(parts[3])
                    require(pageBytes.isNotEmpty()) { "empty proofreading page" }
                    require(proofreadingPages.none { it.originalId == originalId && it.pageIndex == page }) {
                        "duplicate proofreading page"
                    }
                    proofreadingPages.add(BackupProofreadingPage(originalId, page, pageBytes))
                }
                "LINK" -> {
                    require(parts.size == 3) { "bad LINK" }
                    links[unb64Text(parts[1])] = unb64Text(parts[2])
                }
                "ANNOTATION" -> {
                    require(parts.size == 3) { "bad ANNOTATION" }
                    annotations.add(
                        BackupAnnotation(
                            scoreId = unb64Text(parts[1]),
                            text = unb64(parts[2]).decodeToString(),
                        ),
                    )
                }
                "ORIGINK" -> {
                    require(parts.size == 3) { "bad ORIGINK" }
                    val originalId = unb64Text(parts[1])
                    require(originalId.isNotEmpty()) { "empty original ink id" }
                    val text = unb64(parts[2]).decodeToString()
                    val doc = OriginalInkCodec.decode(text) ?: error("bad original ink")
                    require(doc.originalId == originalId && doc.strokes.isNotEmpty()) {
                        "bad original ink identity"
                    }
                    originalInks.add(BackupOriginalInk(originalId, text))
                }
                "BOOKMARK" -> {
                    require(parts.size == 3) { "bad BOOKMARK" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty bookmark score id" }
                    val pages = parts[2].split(',').map { it.toInt() }
                    require(pages.isNotEmpty() && pages.all { it >= 0 }) { "bad bookmark page" }
                    bookmarks[scoreId] = bookmarks[scoreId].orEmpty() + pages
                }
                "POSITION" -> {
                    require(parts.size == 3) { "bad POSITION" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty position score id" }
                    val page = parts[2].toInt()
                    require(page >= 0) { "bad position page" }
                    positions[scoreId] = page
                }
                "ZOOM" -> {
                    require(parts.size == 3 || parts.size == 4) { "bad ZOOM" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty zoom score id" }
                    require(scoreId !in readerZooms) { "duplicate zoom score id" }
                    val mode = readerZoomModeFromWire(parts[2]) ?: error("bad zoom mode")
                    require(mode != ReaderZoomMode.FIT_WIDTH) { "default zoom is not recorded" }
                    val custom = if (mode == ReaderZoomMode.CUSTOM) {
                        require(parts.size == 4) { "missing custom zoom" }
                        val raw = parts[3].toFloatOrNull() ?: error("bad custom zoom")
                        require(raw.isFinite() && raw in READER_MIN_ZOOM..READER_MAX_ZOOM) {
                            "out of range custom zoom"
                        }
                        raw
                    } else {
                        require(parts.size == 3) { "extra zoom value" }
                        null
                    }
                    readerZooms[scoreId] = ReaderZoomPreference(mode, custom)
                }
                "ORIGPOSITION" -> {
                    require(parts.size == 3) { "bad ORIGPOSITION" }
                    val originalId = unb64Text(parts[1])
                    require(originalId.isNotEmpty()) { "empty original position id" }
                    val page = parts[2].toInt()
                    require(page >= 0) { "bad original position page" }
                    originalPositions[originalId] = page
                }
                "ORIGZOOM" -> {
                    require(parts.size == 3) { "bad ORIGZOOM" }
                    val originalId = unb64Text(parts[1])
                    require(originalId.isNotEmpty()) { "empty original zoom id" }
                    require(originalId !in originalZooms) { "duplicate original zoom id" }
                    val raw = parts[2].toFloatOrNull() ?: error("bad original zoom")
                    require(raw.isFinite() && raw in ORIGINAL_MIN_ZOOM..ORIGINAL_MAX_ZOOM) {
                        "out of range original zoom"
                    }
                    if (raw != ORIGINAL_DEFAULT_ZOOM) originalZooms[originalId] = raw
                }
                "ORIGSCROLL" -> {
                    require(parts.size == 5) { "bad ORIGSCROLL" }
                    val originalId = unb64Text(parts[1])
                    require(originalId.isNotEmpty()) { "empty original scroll id" }
                    val page = parts[2].toIntOrNull() ?: error("bad original scroll page")
                    val x = parts[3].toIntOrNull() ?: error("bad original scroll x")
                    val y = parts[4].toIntOrNull() ?: error("bad original scroll y")
                    require(page >= 0 && x >= 0 && y >= 0 && (x != 0 || y != 0)) {
                        "bad original scroll range or default"
                    }
                    val pages = originalScrolls.getOrPut(originalId) { LinkedHashMap() }
                    require(page !in pages) { "duplicate original scroll page" }
                    pages[page] = OriginalViewerScroll(x, y)
                }
                "READSCROLL" -> {
                    require(parts.size == 5) { "bad READSCROLL" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty reader scroll id" }
                    val page = parts[2].toIntOrNull() ?: error("bad reader scroll page")
                    val x = parts[3].toIntOrNull() ?: error("bad reader scroll x")
                    val y = parts[4].toIntOrNull() ?: error("bad reader scroll y")
                    require(page >= 0 && x >= 0 && y >= 0 && (x != 0 || y != 0)) {
                        "bad reader scroll range or default"
                    }
                    val pages = readerScrolls.getOrPut(scoreId) { LinkedHashMap() }
                    require(page !in pages) { "duplicate reader scroll page" }
                    pages[page] = ReaderPageScroll(x, y)
                }
                "FINGERING" -> {
                    require(parts.size == 3) { "bad FINGERING" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty fingering score id" }
                    val text = unb64(parts[2]).decodeToString()
                    val ops = decodeFingeringEditLog(text)
                    require(ops.isNotEmpty()) { "bad fingering edit log" }
                    fingeringEdits[scoreId] = encodeFingeringEditLog(ops)
                }
                "METADATA" -> {
                    require(parts.size == 2) { "bad METADATA" }
                    metadata = decodeScoreMetadataOverridesStrict(
                        unb64(parts[1]).decodeToString(),
                    ) ?: error("bad metadata overrides")
                }
                "SETLIST" -> {
                    require(parts.size == 4) { "bad SETLIST" }
                    val id = unb64Text(parts[1])
                    val name = unb64Text(parts[2])
                    require(isValidSetlistId(id) && setlists.none { it.id == id }) {
                        "bad setlist id"
                    }
                    require(name.isNotBlank() && name.length <= MAX_SETLIST_NAME_LENGTH) {
                        "bad setlist name"
                    }
                    val ids = if (parts[3] == "-") {
                        emptyList()
                    } else {
                        parts[3].split(',').map { unb64Text(it) }
                    }
                    require(ids.size <= MAX_SETLIST_SCORE_COUNT && ids.all { it.isNotEmpty() } &&
                        ids.distinct().size == ids.size) { "bad setlist members" }
                    setlists.add(Setlist(id, name, ids))
                }
                "AUDIO" -> {
                    require(parts.size == 5) { "bad AUDIO" }
                    val scoreId = unb64Text(parts[1])
                    val displayName = unb64Text(parts[2])
                    val points = decodeAudioTurnPointsForBackup(parts[3])
                        ?: error("bad audio turn points")
                    val bytes = unb64(parts[4])
                    require(scoreId.isNotBlank() && displayName.isNotBlank() && bytes.isNotEmpty()) {
                        "empty audio record"
                    }
                    require(audioTracks.none { it.scoreId == scoreId }) { "duplicate audio record" }
                    audioTracks.add(
                        BackupAudioTrack(
                            scoreId = scoreId,
                            displayName = displayName,
                            turnPoints = points,
                            bytes = bytes,
                        ),
                    )
                }
                "PREF" -> {
                    require(parts.size == 3) { "bad PREF" }
                    val value = parts[2]
                    when (parts[1]) {
                        "ink" -> {
                            require(settings.annotationInkWire == null) { "duplicate ink" }
                            require(annotationInkFromWire(value).wire == value) { "bad ink" }
                            settings = settings.copy(annotationInkWire = value)
                        }
                        "inkWidth" -> {
                            require(settings.annotationPenWidthWire == null) { "duplicate ink width" }
                            require(annotationPenWidthFromWire(value).wire == value) { "bad ink width" }
                            settings = settings.copy(annotationPenWidthWire = value)
                        }
                        "strictness" -> {
                            require(settings.practiceStrictnessWire == null) { "duplicate strictness" }
                            require(practiceStrictnessFromWire(value).wire == value) { "bad strictness" }
                            settings = settings.copy(practiceStrictnessWire = value)
                        }
                        "sort" -> {
                            require(settings.librarySortWire == null) { "duplicate sort" }
                            require(librarySortFromWire(value).wire == value) { "bad sort" }
                            settings = settings.copy(librarySortWire = value)
                        }
                        "view" -> {
                            require(settings.libraryViewWire == null) { "duplicate view" }
                            require(libraryViewFromWire(value).wire == value) { "bad view" }
                            settings = settings.copy(libraryViewWire = value)
                        }
                        "halfPage" -> {
                            require(settings.halfPageTurns == null) { "duplicate half page" }
                            settings = settings.copy(
                                halfPageTurns = when (value) {
                                    "1" -> true
                                    "0" -> false
                                    else -> error("bad half page")
                                },
                            )
                        }
                        "metronome" -> {
                            require(settings.metronomeWire == null) { "duplicate metronome" }
                            val spec = decodeMetronomeSpec(value) ?: error("bad metronome")
                            settings = settings.copy(metronomeWire = encodeMetronomeSpec(spec))
                        }
                        "tuner" -> {
                            require(settings.tunerWire == null) { "duplicate tuner" }
                            val tuner = decodeTunerPreferences(value) ?: error("bad tuner")
                            settings = settings.copy(tunerWire = encodeTunerPreferences(tuner))
                        }
                        else -> error("unknown preference")
                    }
                }
                "METROSCORE" -> {
                    require(parts.size == 3) { "bad METROSCORE" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty metronome score id" }
                    require(scoreId !in metronomeByScore) { "duplicate metronome score id" }
                    val spec = decodeMetronomeSpec(parts[2]) ?: error("bad metronome score")
                    require(encodeMetronomeSpec(spec) == parts[2]) { "non-canonical metronome score" }
                    metronomeByScore[scoreId] = spec
                }
                "HALFSPLIT" -> {
                    require(parts.size == 4) { "bad HALFSPLIT" }
                    val scoreId = unb64Text(parts[1])
                    require(scoreId.isNotEmpty()) { "empty half split score id" }
                    val page = parts[2].toInt()
                    val rawSplit = parts[3].toFloatOrNull()
                    require(page >= 0 && rawSplit != null && rawSplit.isFinite()) { "bad half split" }
                    val split = rawSplit
                    require(split in HALF_TURN_MIN_SPLIT..HALF_TURN_MAX_SPLIT) { "bad half split value" }
                    val pages = halfPageSplits.getOrPut(scoreId) { LinkedHashMap() }
                    require(page !in pages) { "duplicate half split page" }
                    pages[page] = split
                }
                else -> error("unknown record")
            }
        }
        BackupBundle(
            scores = scores,
            originals = originals,
            proofreadingPages = proofreadingPages,
            links = links,
            annotations = annotations,
            originalInks = originalInks,
            settings = settings,
            bookmarks = bookmarks,
            positions = positions,
            readerZooms = readerZooms,
            originalPositions = originalPositions,
            originalZooms = originalZooms,
            originalScrolls = originalScrolls.mapValues { it.value.toMap() },
            readerScrolls = readerScrolls.mapValues { it.value.toMap() },
            fingeringEdits = fingeringEdits,
            metadata = metadata,
            setlists = setlists,
            audioTracks = audioTracks,
            halfPageSplits = halfPageSplits.mapValues { it.value.toMap() },
            metronomeByScore = metronomeByScore,
        )
    }.getOrNull()

    /** 当前曲库 → 备份。读不到的文件跳过；不因一份坏文件让整份备份失败。 */
    fun collect(
        library: UserLibrary,
        originalLibrary: OriginalLibrary,
        annotationStore: AnnotationStore,
        settings: ScoreAnnotationSettings,
        audioTracks: Map<String, ScoreAudioTrack> = emptyMap(),
        readAudioBytes: (String) -> ByteArray? = { null },
        originalInkStore: OriginalInkStore? = null,
    ): BackupBundle {
        val scores = library.entries().mapNotNull { entry ->
            library.readBytes(entry)?.let { BackupScore(entry.id, it) }
        }
        val originals = originalLibrary.entries().mapNotNull { entry ->
            originalLibrary.readBytes(entry.id)?.let {
                BackupOriginal(entry.id, entry.name, it)
            }
        }
        // P2-9：按当前原谱逐页展开链接，既包含多页复合键，也不会导出已删除原谱的残链。
        val links = originalLibrary.entries().flatMap { entry ->
            entry.pageLinks.map { (page, scoreId) ->
                originalLinkKey(entry.id, page) to scoreId
            }
        }.toMap()
        val annotations = annotationStore.listIds().mapNotNull { id ->
            annotationStore.load(id)?.let { doc ->
                BackupAnnotation(doc.scoreId, AnnotationCodec.encode(doc))
            }
        }
        val currentOriginalIds = originals.map { it.id }.toSet()
        // R131：只备份仍存在的原谱的校对保存页；还没合并的页也保留，恢复后可接着校对。
        val proofreadingPages = library.recognitionPageSnapshots()
            .filter { it.originalId in currentOriginalIds }
            .map { BackupProofreadingPage(it.originalId, it.pageIndex, it.bytes) }
        val originalInks = originalInkStore?.listIds().orEmpty().mapNotNull { id ->
            val doc = originalInkStore?.load(id) ?: return@mapNotNull null
            if (doc.originalId !in currentOriginalIds || doc.strokes.isEmpty()) return@mapNotNull null
            BackupOriginalInk(doc.originalId, OriginalInkCodec.encode(doc))
        }
        return BackupBundle(
            scores = scores,
            originals = originals,
            proofreadingPages = proofreadingPages,
            links = links,
            annotations = annotations,
            originalInks = originalInks,
            settings = BackupSettings(
                annotationLevelWire = settings.load().wire,
                showTabRhythm = settings.loadTabRhythm(),
                keepScreenAwake = settings.loadKeepAwake(),
                appearanceWire = settings.loadAppearance(),
                translationModeWire = settings.loadTranslationMode(),
                defaultSpeed = settings.loadDefaultSpeed(),
                loopPlayback = settings.loadLoopPlayback(),
                loopModeWire = settings.loadDefaultLoopMode().wire,
                annotationInkWire = annotationInkFromWire(settings.loadAnnotationInk()).wire,
                annotationPenWidthWire =
                    annotationPenWidthFromWire(settings.loadAnnotationPenWidth()).wire,
                practiceStrictnessWire =
                    practiceStrictnessFromWire(settings.loadPracticeStrictness()).wire,
                librarySortWire = librarySortFromWire(settings.loadLibrarySort()).wire,
                libraryViewWire = libraryViewFromWire(settings.loadLibraryView()).wire,
                halfPageTurns = settings.loadHalfPageTurns(),
                metronomeWire = encodeMetronomeSpec(
                    decodeMetronomeSpec(settings.loadMetronomeSpec()) ?: MetronomeSpec(),
                ),
                tunerWire = encodeTunerPreferences(
                    decodeTunerPreferences(settings.loadTunerPreferences()) ?: TunerPreferences(),
                ),
            ),
            bookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks()),
            positions = decodeReaderPositions(settings.loadReaderPositions()),
            readerZooms = decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()),
            originalPositions = originals.associate { it.id to settings.loadOriginalPage(it.id) },
            originalZooms = decodeOriginalZoomPreferences(settings.loadOriginalZoomPreferences())
                .filterKeys { id -> originals.any { it.id == id } }
                .filterValues { it != ORIGINAL_DEFAULT_ZOOM },
            originalScrolls = decodeOriginalScrollPreferences(settings.loadOriginalScrollPreferences())
                .filterKeys { id -> originals.any { it.id == id } }
                .mapValues { (_, pages) ->
                    pages.filterValues { it.x > 0 || it.y > 0 }
                }
                .filterValues { it.isNotEmpty() },
            readerScrolls = decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())
                .mapValues { (_, pages) ->
                    pages.filterValues { it.x > 0 || it.y > 0 }
                }
                .filterValues { it.isNotEmpty() },
            fingeringEdits = settings.loadAllFingeringEditLogs().entries.mapNotNull { (scoreId, text) ->
                if (scoreId.isBlank()) return@mapNotNull null
                val ops = decodeFingeringEditLog(text)
                if (ops.isEmpty()) return@mapNotNull null
                scoreId to encodeFingeringEditLog(ops)
            }.toMap(),
            metadata = decodeScoreMetadataOverrides(settings.loadScoreMetadataOverrides()),
            setlists = decodeSetlists(settings.loadSetlists()),
            audioTracks = audioTracks.entries.sortedBy { it.key }.mapNotNull { (scoreId, track) ->
                if (scoreId.isBlank() || track.displayName.isBlank()) return@mapNotNull null
                val bytes = readAudioBytes(scoreId)?.takeIf { it.isNotEmpty() }
                    ?: return@mapNotNull null
                BackupAudioTrack(scoreId, track.displayName, track.turnPoints, bytes)
            },
            halfPageSplits = decodeReaderHalfPageSplits(settings.loadHalfPageSplits()),
            metronomeByScore = decodeMetronomeScoreSettings(settings.loadMetronomeScoreSettings()),
        )
    }

    /**
     * 恢复：逐份幂等导入（same id overwrite），不删除当前库中备份未包含的文件。
     * 单份失败继续，最后汇报成功/失败数；设置仅在备份里有该字段时覆盖。
     */
    fun restore(
        bundle: BackupBundle,
        library: UserLibrary,
        originalLibrary: OriginalLibrary,
        annotationStore: AnnotationStore,
        settings: ScoreAnnotationSettings,
        writeAudioBytes: (String, ByteArray) -> Boolean = { _, _ -> false },
        originalInkStore: OriginalInkStore? = null,
    ): BackupRestoreReport {
        val errors = ArrayList<String>()
        var importedScores = 0
        var migratedScores = 0
        // R-2：旧备份里可能带非白名单 score_id，或仅大小写不同的两个 ID。能安全解析的
        // 旧谱改写成内容绑定的 legacy 安全 ID；本映射同时用于重写 SourceLink 与批注的 scoreId。
        val scoreIdMap = HashMap<String, String>()
        for (score in bundle.scores) {
            runCatching { library.importScore(score.bytes) }
                .onSuccess { entry ->
                    importedScores += 1
                    scoreIdMap[score.id] = entry.id
                }
                .onFailure { failure ->
                    val migrated = runCatching { migrateLegacyScore(score.bytes, library) }.getOrNull()
                    if (migrated != null) {
                        importedScores += 1
                        migratedScores += 1
                        scoreIdMap[score.id] = migrated.id
                    } else {
                        errors.add("指法谱 ${score.id}：${failure.message ?: "导入失败"}")
                    }
                }
        }
        var importedOriginals = 0
        val idMap = HashMap<String, String>()
        for (original in bundle.originals) {
            runCatching { originalLibrary.import(original.name, original.bytes) }
                .onSuccess {
                    importedOriginals += 1
                    idMap[original.id] = it.id
                }
                .onFailure { errors.add("原乐谱 ${original.name}：${it.message ?: "导入失败"}") }
        }
        // R131：把用户保存的校对页放回原谱名下；先于查询恢复的页会重新参与
        // 「识别」与「生成整本指法谱」。备份未提到的本机页不删除，坏页只报一项。
        var restoredProofreadingPages = 0
        for (page in bundle.proofreadingPages) {
            val mappedOriginalId = idMap[page.originalId] ?: page.originalId
            val restoredOriginal = originalLibrary.entry(mappedOriginalId)
            if (restoredOriginal == null) {
                errors.add(
                    "一份原谱的第 ${page.pageIndex + 1} 页校对保存稿未能恢复：备份中没有这份原谱",
                )
                continue
            }
            val ok = runCatching {
                library.restoreRecognitionPage(mappedOriginalId, page.pageIndex, page.bytes)
            }.getOrDefault(false)
            if (ok) {
                restoredProofreadingPages += 1
            } else {
                errors.add(
                    "原谱「${restoredOriginal.name}」第 ${page.pageIndex + 1} 页的校对保存稿未能恢复：格式损坏或写入失败",
                )
            }
        }
        var restoredLinks = 0
        for ((linkKey, scoreId) in bundle.links) {
            val parsed = parseOriginalLinkKey(linkKey)
            if (parsed == null) {
                errors.add("原乐谱链接 ${linkKey}：ID 或页号不允许")
                continue
            }
            val (oldOriginalId, pageIndex) = parsed
            val originalId = idMap[oldOriginalId] ?: oldOriginalId
            val mappedScoreId = scoreIdMap[scoreId] ?: scoreId
            runCatching { originalLibrary.link(originalId, mappedScoreId, pageIndex) }
                .onSuccess {
                    if (it) {
                        restoredLinks += 1
                    } else {
                        errors.add("原乐谱链接 ${oldOriginalId}：ID 含不允许的字符")
                    }
                }
                .onFailure { errors.add("原乐谱链接 ${oldOriginalId}：${it.message ?: "链接失败"}") }
        }
        var restoredAnnotations = 0
        for (annotation in bundle.annotations) {
            val doc = AnnotationCodec.decode(annotation.text)
            if (doc == null) {
                errors.add("批注 ${annotation.scoreId}：格式损坏")
                continue
            }
            val mappedDoc = scoreIdMap[doc.scoreId]?.let { doc.copy(scoreId = it) } ?: doc
            runCatching { annotationStore.save(mappedDoc) }
                .onSuccess { if (it) restoredAnnotations += 1 else errors.add("批注 ${doc.scoreId}：写入失败") }
                .onFailure { errors.add("批注 ${doc.scoreId}：${it.message ?: "写入失败"}") }
        }
        // R88：原谱手写批注也跟原谱 id 走（旧 id → 导入后的新 id）。
        if (originalInkStore != null) {
            for (ink in bundle.originalInks) {
                val doc = OriginalInkCodec.decode(ink.text)
                if (doc == null) {
                    errors.add("原谱批注 ${ink.originalId}：格式损坏")
                    continue
                }
                val mappedDoc = doc.copy(originalId = idMap[doc.originalId] ?: doc.originalId)
                runCatching { originalInkStore.save(mappedDoc) }
                    .onSuccess {
                        if (it) restoredAnnotations += 1
                        else errors.add("原谱批注 ${doc.originalId}：写入失败")
                    }
                    .onFailure { errors.add("原谱批注 ${doc.originalId}：${it.message ?: "写入失败"}") }
            }
        }
        // R17：书签也是用户数据，跟谱走；迁移过的 score_id 同样重指向。
        var restoredBookmarks = 0
        val mergedBookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks()).toMutableMap()
        for ((oldScoreId, pages) in bundle.bookmarks) {
            // R67：原谱书签与指法谱书签共用同一张表，键形状是 `original:<原谱 id>`。
            // 备份恢复时同样按导入得到的原谱 id 重指向，不能把它当未知指法谱 id 原样留下。
            val mappedScoreId = if (isOriginalReaderBookmarkKey(oldScoreId)) {
                val oldOriginalId = oldScoreId.removePrefix(READER_ORIGINAL_BOOKMARK_PREFIX)
                originalReaderBookmarkKey(idMap[oldOriginalId] ?: oldOriginalId)
            } else {
                scoreIdMap[oldScoreId] ?: oldScoreId
            }
            val existing = mergedBookmarks[mappedScoreId].orEmpty()
            val merged = existing + pages.filter { it >= 0 }
            if (merged.isNotEmpty()) {
                mergedBookmarks[mappedScoreId] = merged
                restoredBookmarks += pages.count { it >= 0 }
            }
        }
        if (restoredBookmarks > 0) {
            runCatching { settings.saveReaderBookmarks(encodeReaderBookmarks(mergedBookmarks)) }
                .onFailure { errors.add("书签：${it.message ?: "保存失败"}") }
        }
        // R64：半页分隔线按谱与页记，跟书签一样随旧 score_id 迁移；备份里的页覆盖同名页，
        // 备份未提到的本机页保留。
        var restoredHalfPageSplits = 0
        if (bundle.halfPageSplits.isNotEmpty()) {
            val mergedSplits = decodeReaderHalfPageSplits(settings.loadHalfPageSplits())
                .mapValues { it.value.toMutableMap() }
                .toMutableMap()
            for ((oldScoreId, pages) in bundle.halfPageSplits) {
                val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
                val mergedPages = mergedSplits.getOrPut(mappedScoreId) { LinkedHashMap() }
                for ((page, split) in pages) {
                    if (page < 0) continue
                    val canonical = readerHalfTurnSplit(split)
                    if (canonical == HALF_TURN_DEFAULT_SPLIT) {
                        if (mergedPages.remove(page) != null) restoredHalfPageSplits += 1
                    } else {
                        mergedPages[page] = canonical
                        restoredHalfPageSplits += 1
                    }
                }
                if (mergedPages.isEmpty()) mergedSplits.remove(mappedScoreId)
            }
            if (restoredHalfPageSplits > 0) {
                runCatching {
                    settings.saveHalfPageSplits(encodeReaderHalfPageSplits(mergedSplits))
                }.onFailure {
                    restoredHalfPageSplits = 0
                    errors.add("半页分隔：${it.message ?: "保存失败"}")
                }
            }
        }
        // R50：R49 保存的指法操作序列也跟谱走。备份明确带到的覆盖本机同名记录；
        // 备份没提到的曲目保留本机原记录。旧 score id 迁移过的记录改写到新 id。
        var restoredFingeringEdits = 0
        for ((oldScoreId, text) in bundle.fingeringEdits) {
            val ops = decodeFingeringEditLog(text)
            if (oldScoreId.isBlank() || ops.isEmpty()) {
                errors.add("指法修改 ${oldScoreId.ifBlank { "（无曲目）" }}：格式损坏")
                continue
            }
            val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
            runCatching { settings.saveFingeringEditLog(mappedScoreId, encodeFingeringEditLog(ops)) }
                .onSuccess {
                    if (it) restoredFingeringEdits += 1 else errors.add("指法修改 ${oldScoreId}：写入失败")
                }
                .onFailure { errors.add("指法修改 ${oldScoreId}：${it.message ?: "写入失败"}") }
        }
        // R18：阅读位置跟谱走。备份里明确带到的位置覆盖本地；未提到的曲目保持原进度。
        var restoredPositions = 0
        if (bundle.positions.isNotEmpty()) {
            val mergedPositions = decodeReaderPositions(settings.loadReaderPositions()).toMutableMap()
            for ((oldScoreId, page) in bundle.positions) {
                if (page < 0) continue
                val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
                mergedPositions[mappedScoreId] = page
                restoredPositions += 1
            }
            if (restoredPositions > 0) {
                runCatching {
                    settings.saveReaderPositions(encodeReaderPositions(mergedPositions))
                }.onFailure { errors.add("阅读位置：${it.message ?: "保存失败"}") }
            }
        }
        // R66：原谱查看器的上次读到页也只在该原谱存在时才有意义；内容哈希 id 在恢复
        // 同一份文件时不变，仍按 idMap 重指向。没有行的旧备份保留本机原谱进度。
        var restoredOriginalPositions = 0
        for ((oldOriginalId, page) in bundle.originalPositions) {
            if (page < 0) continue
            val mappedOriginalId = idMap[oldOriginalId] ?: oldOriginalId
            runCatching { settings.saveOriginalPage(mappedOriginalId, page) }
                .onSuccess { restoredOriginalPositions += 1 }
                .onFailure { errors.add("原谱阅读位置：${it.message ?: "保存失败"}") }
        }
        restoredPositions += restoredOriginalPositions
        // R70：原谱的放大倍率按恢复后的原谱 id 写回；备份未提到的本机原谱倍率保留。
        var restoredOriginalZooms = 0
        if (bundle.originalZooms.isNotEmpty()) {
            val mergedOriginalZooms = decodeOriginalZoomPreferences(
                settings.loadOriginalZoomPreferences(),
            ).toMutableMap()
            for ((oldOriginalId, zoom) in bundle.originalZooms) {
                if (!zoom.isFinite() || zoom !in ORIGINAL_MIN_ZOOM..ORIGINAL_MAX_ZOOM) continue
                val mappedOriginalId = idMap[oldOriginalId] ?: oldOriginalId
                if (mappedOriginalId.isEmpty()) continue
                if (zoom == ORIGINAL_DEFAULT_ZOOM) {
                    mergedOriginalZooms.remove(mappedOriginalId)
                } else {
                    mergedOriginalZooms[mappedOriginalId] = zoom
                }
                restoredOriginalZooms += 1
            }
            if (restoredOriginalZooms > 0) {
                runCatching {
                    settings.saveOriginalZoomPreferences(
                        encodeOriginalZoomPreferences(mergedOriginalZooms),
                    )
                }.onFailure {
                    restoredOriginalZooms = 0
                    errors.add("原谱缩放：${it.message ?: "保存失败"}")
                }
            }
        }
        // R74：原谱页内段落跟原谱 id 与页号走，备份明确带到的页覆盖本机该页，未提到的保留。
        // 不能把原始 GSOS1 文本整份覆盖，否则一次部分恢复会抹掉别的原谱段落。
        var restoredOriginalScrolls = 0
        if (bundle.originalScrolls.isNotEmpty()) {
            val mergedOriginalScrolls = decodeOriginalScrollPreferences(
                settings.loadOriginalScrollPreferences(),
            ).mapValues { (_, pages) -> LinkedHashMap(pages) }.toMutableMap()
            for ((oldOriginalId, pages) in bundle.originalScrolls) {
                val mappedOriginalId = idMap[oldOriginalId] ?: oldOriginalId
                if (mappedOriginalId.isEmpty()) continue
                val mergedPages = mergedOriginalScrolls.getOrPut(mappedOriginalId) { LinkedHashMap() }
                for ((page, scroll) in pages) {
                    if (page < 0 || scroll.x < 0 || scroll.y < 0) continue
                    if (scroll.x == 0 && scroll.y == 0) continue
                    mergedPages[page] = OriginalViewerScroll(scroll.x, scroll.y)
                    restoredOriginalScrolls += 1
                }
                if (mergedPages.isEmpty()) mergedOriginalScrolls.remove(mappedOriginalId)
            }
            if (restoredOriginalScrolls > 0) {
                runCatching {
                    settings.saveOriginalScrollPreferences(
                        encodeOriginalScrollPreferences(mergedOriginalScrolls),
                    )
                }.onFailure {
                    restoredOriginalScrolls = 0
                    errors.add("原谱页内位置：${it.message ?: "保存失败"}")
                }
            }
        }
        // R93：指法谱按页段落只记非页首位置，跟 score id（含旧备份迁移后的新 id）走。
        // 备份明确带到的页覆盖本机该页，未提到的本机段落保留，不能整份覆盖 GSRS1。
        var restoredReaderScrolls = 0
        if (bundle.readerScrolls.isNotEmpty()) {
            val mergedReaderScrolls = decodeReaderScrollPreferences(
                settings.loadReaderScrollPreferences(),
            ).mapValues { (_, pages) -> LinkedHashMap(pages) }.toMutableMap()
            for ((oldScoreId, pages) in bundle.readerScrolls) {
                val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
                if (mappedScoreId.isEmpty()) continue
                val mergedPages = mergedReaderScrolls.getOrPut(mappedScoreId) { LinkedHashMap() }
                for ((page, scroll) in pages) {
                    if (page < 0 || scroll.x < 0 || scroll.y < 0) continue
                    if (scroll.x == 0 && scroll.y == 0) continue
                    mergedPages[page] = ReaderPageScroll(scroll.x, scroll.y)
                    restoredReaderScrolls += 1
                }
                if (mergedPages.isEmpty()) mergedReaderScrolls.remove(mappedScoreId)
            }
            if (restoredReaderScrolls > 0) {
                runCatching {
                    settings.saveReaderScrollPreferences(
                        encodeReaderScrollPreferences(mergedReaderScrolls),
                    )
                }.onFailure {
                    restoredReaderScrolls = 0
                    errors.add("指法谱页内位置：${it.message ?: "保存失败"}")
                }
            }
        }
        // R95：每首曲各自的节拍器速度 / 拍号也跟 score id 走；备份明确带到的曲覆盖本机同名项，
        // 未提到的曲保留本机。旧备份没有 METROSCORE 记录时不清本机已有记录。
        var restoredMetronomeScores = 0
        if (bundle.metronomeByScore.isNotEmpty()) {
            val mergedMetronome = decodeMetronomeScoreSettings(
                settings.loadMetronomeScoreSettings(),
            ).toMutableMap()
            for ((oldScoreId, spec) in bundle.metronomeByScore) {
                val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
                if (mappedScoreId.isEmpty()) continue
                mergedMetronome[mappedScoreId] = spec
                restoredMetronomeScores += 1
            }
            if (restoredMetronomeScores > 0) {
                runCatching {
                    settings.saveMetronomeScoreSettings(
                        encodeMetronomeScoreSettings(mergedMetronome),
                    )
                }.onFailure {
                    restoredMetronomeScores = 0
                    errors.add("按曲节拍器设置：${it.message ?: "保存失败"}")
                }
            }
        }
        // R69：缩放档跟谱走。备份带到的覆盖本机同名曲，未提到的保留本机；
        // 迁移过旧 score_id 的曲改写键。只有明选过的非默认档才会出现在这里。
        var restoredReaderZooms = 0
        if (bundle.readerZooms.isNotEmpty()) {
            val mergedZooms = decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()).toMutableMap()
            for ((oldScoreId, pref) in bundle.readerZooms) {
                val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
                if (mappedScoreId.isEmpty()) continue
                if (pref.mode == ReaderZoomMode.FIT_WIDTH) {
                    mergedZooms.remove(mappedScoreId)
                } else {
                    mergedZooms[mappedScoreId] = pref
                }
                restoredReaderZooms += 1
            }
            if (restoredReaderZooms > 0) {
                runCatching {
                    settings.saveReaderZoomPreferences(encodeReaderZoomPreferences(mergedZooms))
                }.onFailure {
                    restoredReaderZooms = 0
                    errors.add("缩放偏好：${it.message ?: "保存失败"}")
                }
            }
        }
        // R21：用户给导入谱起的曲名 / 作曲家也跟谱走。被旧备份迁移过 id 的谱用新 id。
        var restoredMetadata = 0
        if (bundle.metadata.isNotEmpty()) {
            val mergedMetadata = decodeScoreMetadataOverrides(
                settings.loadScoreMetadataOverrides(),
            ).toMutableMap()
            for ((oldScoreId, override) in bundle.metadata) {
                if (override.isEmpty) continue
                val mappedScoreId = scoreIdMap[oldScoreId] ?: oldScoreId
                mergedMetadata[mappedScoreId] = override
                restoredMetadata += 1
            }
            if (restoredMetadata > 0) {
                runCatching {
                    settings.saveScoreMetadataOverrides(encodeScoreMetadataOverrides(mergedMetadata))
                }.onFailure { errors.add("乐谱信息：${it.message ?: "保存失败"}") }
            }
        }
        // R35：伴奏文件与显示名、翻页点一起备份。写入失败只报告这一条，不覆盖原有
        // 本机关联；旧备份没有 AUDIO 记录时不动本机已有伴奏。
        var restoredAudioTracks = 0
        if (bundle.audioTracks.isNotEmpty()) {
            val mergedAudio = decodeScoreAudioTracks(settings.loadScoreAudioTracks()).toMutableMap()
            for (audio in bundle.audioTracks) {
                val mappedScoreId = scoreIdMap[audio.scoreId] ?: audio.scoreId
                val written = runCatching {
                    writeAudioBytes(mappedScoreId, audio.bytes)
                }.getOrDefault(false)
                if (written) {
                    mergedAudio[mappedScoreId] = ScoreAudioTrack(
                        displayName = audio.displayName,
                        turnPoints = audio.turnPoints,
                    )
                    restoredAudioTracks += 1
                } else {
                    errors.add("伴奏 ${audio.displayName}：音频写入失败")
                }
            }
            if (restoredAudioTracks > 0) {
                runCatching {
                    settings.saveScoreAudioTracks(encodeScoreAudioTracks(mergedAudio))
                }.onFailure { errors.add("伴奏：${it.message ?: "保存失败"}") }
            }
        }
        // R22：曲目单也是用户数据，跟谱走。旧备份里没有 SETLIST 记录就是没有曲目单。
        // 按 id 合并（同一份备份再恢复不会多出一份单）；备份里被迁移过的 score_id 改指新 id。
        var restoredSetlists = 0
        if (bundle.setlists.isNotEmpty()) {
            val mergedSetlists = LinkedHashMap<String, Setlist>()
            for (setlist in decodeSetlists(settings.loadSetlists())) mergedSetlists[setlist.id] = setlist
            for (setlist in bundle.setlists) {
                val mappedIds = setlist.scoreIds
                    .map { old ->
                        val oldOriginalId = originalIdFromSetlistMember(old)
                        if (oldOriginalId != null) {
                            idMap[oldOriginalId]?.let { setlistOriginalMemberId(it) } ?: old
                        } else {
                            scoreIdMap[old] ?: old
                        }
                    }
                    .distinct()
                mergedSetlists[setlist.id] = setlist.copy(scoreIds = mappedIds)
                restoredSetlists += 1
            }
            if (restoredSetlists > 0) {
                runCatching {
                    settings.saveSetlists(encodeSetlists(mergedSetlists.values.toList()))
                }.onFailure { errors.add("曲目单：${it.message ?: "保存失败"}") }
            }
        }
        var settingsRestored = 0
        bundle.settings.annotationLevelWire?.let { wire ->
            runCatching { settings.save(annotationLevelFromWire(wire)) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("标注层级设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.showTabRhythm?.let { enabled ->
            runCatching { settings.saveTabRhythm(enabled) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("TAB 节奏设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.keepScreenAwake?.let { enabled ->
            runCatching { settings.saveKeepAwake(enabled) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("屏幕常亮设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.appearanceWire?.let { wire ->
            runCatching { settings.saveAppearance(appAppearanceFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("外观设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.translationModeWire?.let { wire ->
            runCatching { settings.saveTranslationMode(metadataTranslationModeFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("曲名语言设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.defaultSpeed?.let { rate ->
            runCatching { settings.saveDefaultSpeed(rate) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("默认速度设置：${it.message ?: "保存失败"}") }
        }
        if (bundle.settings.loopModeWire != null) {
            runCatching { settings.saveDefaultLoopMode(readerLoopModeFromWire(bundle.settings.loopModeWire)) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("默认循环设置：${it.message ?: "保存失败"}") }
        } else {
            bundle.settings.loopPlayback?.let { enabled ->
                runCatching { settings.saveLoopPlayback(enabled) }
                    .onSuccess { settingsRestored += 1 }
                    .onFailure { errors.add("默认循环设置：${it.message ?: "保存失败"}") }
            }
        }
        // R64：后续版本加入的设置也随整库备份走；旧备份没有这些 PREF 行时保持本机当前值。
        bundle.settings.annotationInkWire?.let { wire ->
            runCatching { settings.saveAnnotationInk(annotationInkFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("批注墨色设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.annotationPenWidthWire?.let { wire ->
            runCatching { settings.saveAnnotationPenWidth(annotationPenWidthFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("批注笔粗设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.practiceStrictnessWire?.let { wire ->
            runCatching { settings.savePracticeStrictness(practiceStrictnessFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("校准严格度设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.librarySortWire?.let { wire ->
            runCatching { settings.saveLibrarySort(librarySortFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("曲库排序设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.libraryViewWire?.let { wire ->
            runCatching { settings.saveLibraryView(libraryViewFromWire(wire).wire) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("曲库视图设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.halfPageTurns?.let { enabled ->
            runCatching { settings.saveHalfPageTurns(enabled) }
                .onSuccess { settingsRestored += 1 }
                .onFailure { errors.add("半页翻页设置：${it.message ?: "保存失败"}") }
        }
        bundle.settings.metronomeWire?.let { wire ->
            val spec = decodeMetronomeSpec(wire)
            if (spec == null) {
                errors.add("节拍器设置：格式损坏")
            } else {
                runCatching { settings.saveMetronomeSpec(encodeMetronomeSpec(spec)) }
                    .onSuccess { settingsRestored += 1 }
                    .onFailure { errors.add("节拍器设置：${it.message ?: "保存失败"}") }
            }
        }
        bundle.settings.tunerWire?.let { wire ->
            val tuner = decodeTunerPreferences(wire)
            if (tuner == null) {
                errors.add("调音器设置：格式损坏")
            } else {
                runCatching { settings.saveTunerPreferences(encodeTunerPreferences(tuner)) }
                    .onSuccess { settingsRestored += 1 }
                    .onFailure { errors.add("调音器设置：${it.message ?: "保存失败"}") }
            }
        }
        return BackupRestoreReport(
            scores = importedScores,
            originals = importedOriginals,
            proofreadingPages = restoredProofreadingPages,
            links = restoredLinks,
            annotations = restoredAnnotations,
            settings = settingsRestored,
            migratedScores = migratedScores,
            errors = errors,
            bookmarks = restoredBookmarks,
            positions = restoredPositions,
            fingeringEdits = restoredFingeringEdits,
            metadata = restoredMetadata,
            setlists = restoredSetlists,
            audioTracks = restoredAudioTracks,
            halfPageSplits = restoredHalfPageSplits,
            readerZooms = restoredReaderZooms,
            originalZooms = restoredOriginalZooms,
            originalScrolls = restoredOriginalScrolls,
            readerScrolls = restoredReaderScrolls,
            metronomeScores = restoredMetronomeScores,
        )
    }

    /**
     * R-2：只迁移能正常解析的旧谱。新 id 由备份里的原始字节哈希决定，重复恢复得到
     * 同一个安全 id；把 id 写回 MusicXML 后再走正常导入，链接与批注按映射重指向。
     * 解析不了的坏文件仍按原错误上报，不会被伪装成迁移成功。
     */
    private fun migrateLegacyScore(bytes: ByteArray, library: UserLibrary): LibraryEntry? {
        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val legacyId = "legacy-" + sha256Hex(bytes).take(24)
        val rewritten = MusicXmlWriter.writeBytes(score.copy(score_id = legacyId))
        return library.importScore(rewritten)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun b64(bytes: ByteArray): String = Base64.Default.encode(bytes)

    @OptIn(ExperimentalEncodingApi::class)
    private fun b64(text: String): String = b64(text.encodeToByteArray())

    @OptIn(ExperimentalEncodingApi::class)
    private fun unb64(text: String): ByteArray = Base64.Default.decode(text)

    private fun unb64Text(text: String): String = unb64(text).decodeToString()
}

data class BackupScore(val id: String, val bytes: ByteArray)

data class BackupOriginal(val id: String, val name: String, val bytes: ByteArray)

/** R131：原谱某页经过用户校对并保存的 MusicXML 底稿；页码从 0 起。 */
data class BackupProofreadingPage(
    val originalId: String,
    val pageIndex: Int,
    val bytes: ByteArray,
)

data class BackupAnnotation(val scoreId: String, val text: String)

/** R88：原谱手写批注原文；恢复时按导入后的原谱 id 重指向。 */
data class BackupOriginalInk(val originalId: String, val text: String)

/** R35：用户自己的伴奏音频，连同显示名与翻页点一起进整库备份。 */
data class BackupAudioTrack(
    val scoreId: String,
    val displayName: String,
    val turnPoints: List<AudioTurnPoint>,
    val bytes: ByteArray,
)

data class BackupSettings(
    val annotationLevelWire: String? = null,
    val showTabRhythm: Boolean? = null,
    val keepScreenAwake: Boolean? = null,
    val appearanceWire: String? = null,
    val translationModeWire: String? = null,
    val defaultSpeed: Double? = null,
    val loopPlayback: Boolean? = null,
    /** R45：新备份用 off / whole / page 写具体默认循环；旧备份只有上一行的 Boolean。 */
    val loopModeWire: String? = null,
    /** R64：新加入的设置；旧备份缺这些字段时保持本机当前值。 */
    val annotationInkWire: String? = null,
    val annotationPenWidthWire: String? = null,
    val practiceStrictnessWire: String? = null,
    val librarySortWire: String? = null,
    val libraryViewWire: String? = null,
    val halfPageTurns: Boolean? = null,
    val metronomeWire: String? = null,
    val tunerWire: String? = null,
)

data class BackupBundle(
    val scores: List<BackupScore> = emptyList(),
    val originals: List<BackupOriginal> = emptyList(),
    val links: Map<String, String> = emptyMap(),
    val annotations: List<BackupAnnotation> = emptyList(),
    /** R88：原谱手写批注原文（GOI1 文本）；旧备份没有这些记录时为空。 */
    val originalInks: List<BackupOriginalInk> = emptyList(),
    val settings: BackupSettings = BackupSettings(),
    /** R17：score id → 0 起书签页号；旧备份没有这些记录时为空。 */
    val bookmarks: Map<String, Set<Int>> = emptyMap(),
    /** R18：score id → 0 起上次阅读页号；旧备份没有这些记录时为空。 */
    val positions: Map<String, Int> = emptyMap(),
    /** R69：score id → 按曲记住的看谱缩放档；旧备份没有这些记录时为空。 */
    val readerZooms: Map<String, ReaderZoomPreference> = emptyMap(),
    /** R66：原谱 id → 0 起上次阅读页号；旧备份没有这些记录时为空。 */
    val originalPositions: Map<String, Int> = emptyMap(),
    /** R70：原谱 id → 相对「适应」的放大倍率；默认 1 不记，旧备份没有时为空。 */
    val originalZooms: Map<String, Float> = emptyMap(),
    /** R74：原谱 id → 页号 → 页内滚动段落；只记非页首的位置，旧备份没有时为空。 */
    val originalScrolls: Map<String, Map<Int, OriginalViewerScroll>> = emptyMap(),
    /** R93：指法谱 score id → 页号 → 页内滚动段落；旧备份没有时为空。 */
    val readerScrolls: Map<String, Map<Int, ReaderPageScroll>> = emptyMap(),
    /** R50：score id → R49 指法编辑操作序列；旧备份没有这些记录时为空。 */
    val fingeringEdits: Map<String, String> = emptyMap(),
    /** R21：score id → 用户改过的曲名 / 作曲家；旧备份没有此记录时为空。 */
    val metadata: Map<String, ScoreMetadataOverride> = emptyMap(),
    /** R22：用户建的曲目单；旧备份没有 SETLIST 记录时为空。 */
    val setlists: List<Setlist> = emptyList(),
    /** R35：用户伴奏音频；旧备份没有 AUDIO 记录时为空。 */
    val audioTracks: List<BackupAudioTrack> = emptyList(),
    /** R64：按谱与页记的半页分隔线；旧备份没有 HALFSPLIT 记录时为空。 */
    val halfPageSplits: Map<String, Map<Int, Float>> = emptyMap(),
    /** R95：score id → 每首谱各自的节拍器速度与拍号；旧备份没有这项时为空。 */
    val metronomeByScore: Map<String, MetronomeSpec> = emptyMap(),
    /** R131：原谱名下的校对保存页（含尚未合并的页）；旧备份没有这项时为空。 */
    val proofreadingPages: List<BackupProofreadingPage> = emptyList(),
)

data class BackupRestoreReport(
    val scores: Int,
    val originals: Int,
    val links: Int,
    val annotations: Int,
    val settings: Int,
    val errors: List<String>,
    /** R-2：旧备份中非白名单/大小写冲突的 score_id 已改写成安全 id 的曲目数。 */
    val migratedScores: Int = 0,
    /** R17：从备份写回的书签页数（与已有书签合并，不删除本地其它书签）。 */
    val bookmarks: Int = 0,
    /** R18/R66：从备份覆盖写回的阅读位置条数（指法谱与原谱）。 */
    val positions: Int = 0,
    /** R50：从备份写入的指法修改记录条数（按曲目计）。 */
    val fingeringEdits: Int = 0,
    /** R21：从备份写回的乐谱信息（曲名 / 作曲家）条数。 */
    val metadata: Int = 0,
    /** R22：从备份写回的曲目单条数。 */
    val setlists: Int = 0,
    /** R35：从备份写回并保存了显示名/翻页点的伴奏条数。 */
    val audioTracks: Int = 0,
    /** R64：从备份写回或覆盖的半页分隔页面数。 */
    val halfPageSplits: Int = 0,
    /** R69：从备份写回的按曲缩放档位数。 */
    val readerZooms: Int = 0,
    /** R70：从备份写回的原谱放大倍率份数。 */
    val originalZooms: Int = 0,
    /** R74：从备份写回的原谱页内位置条数（按原谱与页计）。 */
    val originalScrolls: Int = 0,
    /** R93：从备份写回的指法谱页内位置条数（按曲目与页计）。 */
    val readerScrolls: Int = 0,
    /** R95：从备份写回的按曲节拍器设置条数（每首一首）。 */
    val metronomeScores: Int = 0,
    /** R131：从备份写回并覆盖本机的校对保存页数（按原谱与页计）。 */
    val proofreadingPages: Int = 0,
) {
    val ok: Boolean get() = errors.isEmpty()
}

/** 选择一份备份文件（不限于 MusicXML，iOS 选 public.data；Android 走 SAF * / *）。 */
expect fun pickBackupFile(onResult: (ByteArray?) -> Unit)
