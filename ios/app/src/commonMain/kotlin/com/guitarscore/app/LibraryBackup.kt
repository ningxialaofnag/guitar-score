package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationCodec
import com.guitarscore.app.annotation.AnnotationStore
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * G-1 整库备份（不含内置示范曲）：
 * - 指法谱：原始 MusicXML 字节；
 * - 原乐谱：PDF/图片字节 + 原文件名；
 * - SourceLink 链接表；
 * - 批注（原文 `.msa` 文本）与外壳偏好（标注层级、TAB 节奏开关、屏幕常亮）。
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
            appendLine("SETTINGS $level $tabRhythm $keepAwake")
        }
        for (score in bundle.scores) {
            appendLine("SCORE ${b64(score.id)} ${b64(score.bytes)}")
        }
        for (original in bundle.originals) {
            appendLine(
                "ORIGINAL ${b64(original.id)} ${b64(original.name)} ${b64(original.bytes)}",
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
    }.encodeToByteArray()

    /** 任何格式错误、截断、Base64 失败都返回 null，调用方提示“不是有效备份”而不是半恢复。 */
    @OptIn(ExperimentalEncodingApi::class)
    fun decode(bytes: ByteArray): BackupBundle? = runCatching {
        val lines = bytes.decodeToString().split('\n')
        require(lines.firstOrNull() == MAGIC) { "bad magic" }
        var settings = BackupSettings()
        val scores = ArrayList<BackupScore>()
        val originals = ArrayList<BackupOriginal>()
        val links = LinkedHashMap<String, String>()
        val annotations = ArrayList<BackupAnnotation>()
        for (raw in lines.drop(1)) {
            val line = raw.trimEnd('\r')
            if (line.isBlank()) continue
            val parts = line.split(' ')
            when (parts.firstOrNull()) {
                "SETTINGS" -> {
                    // 旧备份只有 3 个字段；第 4 个字段是 2026-12-16 新增的屏幕常亮。
                    require(parts.size in 3..4) { "bad SETTINGS" }
                    val level = parts[1].takeIf { it != NO_LEVEL } ?: return@runCatching null
                    settings = BackupSettings(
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
                else -> error("unknown record")
            }
        }
        BackupBundle(
            scores = scores,
            originals = originals,
            links = links,
            annotations = annotations,
            settings = settings,
        )
    }.getOrNull()

    /** 当前曲库 → 备份。读不到的文件跳过；不因一份坏文件让整份备份失败。 */
    fun collect(
        library: UserLibrary,
        originalLibrary: OriginalLibrary,
        annotationStore: AnnotationStore,
        settings: ScoreAnnotationSettings,
    ): BackupBundle {
        val scores = library.entries().mapNotNull { entry ->
            library.readBytes(entry)?.let { BackupScore(entry.id, it) }
        }
        val originals = originalLibrary.entries().mapNotNull { entry ->
            originalLibrary.readBytes(entry.id)?.let {
                BackupOriginal(entry.id, entry.name, it)
            }
        }
        val links = originalLibrary.entries().mapNotNull { entry ->
            entry.linkedScoreId?.let { entry.id to it }
        }.toMap()
        val annotations = annotationStore.listIds().mapNotNull { id ->
            annotationStore.load(id)?.let { doc ->
                BackupAnnotation(doc.scoreId, AnnotationCodec.encode(doc))
            }
        }
        return BackupBundle(
            scores = scores,
            originals = originals,
            links = links,
            annotations = annotations,
            settings = BackupSettings(
                annotationLevelWire = settings.load().wire,
                showTabRhythm = settings.loadTabRhythm(),
                keepScreenAwake = settings.loadKeepAwake(),
            ),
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
    ): BackupRestoreReport {
        val errors = ArrayList<String>()
        var importedScores = 0
        for (score in bundle.scores) {
            runCatching { library.importScore(score.bytes) }
                .onSuccess { importedScores += 1 }
                .onFailure { errors.add("指法谱 ${score.id}：${it.message ?: "导入失败"}") }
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
        var restoredLinks = 0
        for ((oldOriginalId, scoreId) in bundle.links) {
            val originalId = idMap[oldOriginalId] ?: oldOriginalId
            runCatching { originalLibrary.link(originalId, scoreId) }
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
            runCatching { annotationStore.save(doc) }
                .onSuccess { if (it) restoredAnnotations += 1 else errors.add("批注 ${doc.scoreId}：写入失败") }
                .onFailure { errors.add("批注 ${doc.scoreId}：${it.message ?: "写入失败"}") }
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
        return BackupRestoreReport(
            scores = importedScores,
            originals = importedOriginals,
            links = restoredLinks,
            annotations = restoredAnnotations,
            settings = settingsRestored,
            errors = errors,
        )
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

data class BackupAnnotation(val scoreId: String, val text: String)

data class BackupSettings(
    val annotationLevelWire: String? = null,
    val showTabRhythm: Boolean? = null,
    val keepScreenAwake: Boolean? = null,
)

data class BackupBundle(
    val scores: List<BackupScore> = emptyList(),
    val originals: List<BackupOriginal> = emptyList(),
    val links: Map<String, String> = emptyMap(),
    val annotations: List<BackupAnnotation> = emptyList(),
    val settings: BackupSettings = BackupSettings(),
)

data class BackupRestoreReport(
    val scores: Int,
    val originals: Int,
    val links: Int,
    val annotations: Int,
    val settings: Int,
    val errors: List<String>,
) {
    val ok: Boolean get() = errors.isEmpty()
}

/** 选择一份备份文件（不限于 MusicXML，iOS 选 public.data；Android 走 SAF * / *）。 */
expect fun pickBackupFile(onResult: (ByteArray?) -> Unit)
