package com.guitarscore.app

import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlMxl
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter

/**
 * 用户曲库的存储接口（ADR-006：**原始 MusicXML 即单曲文件**）。
 *
 * 目录语义只有一条：`Library/<score_id>.musicxml`。布局、指法、时间轴这些派生物
 * 一律不落盘——它们能从这份原文件重算（整页求解 105 ms + 排版 1.4 ms），缓存只会
 * 带来版本迁移和「缓存与文件不一致」两类问题。
 *
 * R115 的唯一例外：带跳过音的整本 OMR 要重算数秒到几十秒；才把版面所需的展示字段
 * 写到 `Library/Cache/<score_id>.fingering`，由
 * [FingeringDisplayCache] 严格复核输入 SHA、时间轴 revision、算法与校验和。它是
 * 可删的派生文件，不进曲库列表/备份，删谱或重导同 id 时清除。
 *
 * 为什么是接口而不是直接 expect 一组文件函数：曲库逻辑（解析元数据、导入去重、坏文件
 * 跳过）要能在 jvm 单元测试里用内存实现验证；平台差异被压到 list/read/write/delete
 * 这四个动作和一个暂存区（iOS 的 Inbox）上。
 */
interface UserScoreStore {
    /** 曲库里已有哪些 score_id（文件名主体，不含 `.musicxml`）。 */
    fun list(): List<String>

    /** 读一颗曲目的原始 MusicXML 字节；不存在或不可读返回 null。 */
    fun read(id: String): ByteArray?

    /** 原子写入（先临时文件再改名）；失败返回 false，不抛异常。 */
    fun write(id: String, bytes: ByteArray): Boolean

    /** 删除一首；不存在也返回 true（幂等）。 */
    fun delete(id: String): Boolean

    /**
     * 取走平台暂存区里的待导入文件（iOS：`Documents/Inbox` 与 `Documents` 根下的
     * `*.mxl` / `*.musicxml` / `*.xml`）。取走即移除原文件；读失败的文件留在原地。
     */
    fun takePendingImports(): List<ByteArray> = emptyList()

    /**
     * R115：带跳过音的整本 OMR 只读展示快照。它是可删除的派生物，不属于曲目内容：
     * 默认无缓存（单元测试的内存 store 无需实现），只有真机文件 store 读写。
     */
    fun readFingeringDisplayCache(id: String): ByteArray? = null
    fun writeFingeringDisplayCache(id: String, bytes: ByteArray): Boolean = false
    fun deleteFingeringDisplayCache(id: String) {}

    /**
     * R137：原谱补页时整本还不能立刻重合成，旧整本的页号/note_id 随页序迁移要等到
     * 新页识别完、整本真正写回时才知道。这份待办是本地内部状态，不是曲目：
     * 不进 [list]，也不进整库备份；由 [UserLibrary] 按整本 score_id 读写。
     */
    fun readPendingBookMigration(bookScoreId: String): ByteArray? = null

    fun writePendingBookMigration(bookScoreId: String, bytes: ByteArray): Boolean = false

    fun deletePendingBookMigration(bookScoreId: String) {}
}

/** 平台缝：本机曲库存根（iOS `Documents/Library`，jvm 测试用临时目录）。 */
expect fun platformUserScoreStore(): UserScoreStore

/**
 * 平台缝：让用户挑一个 MusicXML 文件（iOS 系统文档选择器；jvm 直接回 null）。
 *
 * 回调可能在主线程被调用——调用方不要在回调里直接跑解析/求解。
 * 取消选择也会回调 null。
 */
expect fun pickScoreFile(onResult: (ByteArray?) -> Unit)

/**
 * 用户曲库（T-0303）：在 [UserScoreStore] 上加「解析元数据、导入、删除」。
 *
 * 元数据（标题/作曲家/小节数）不另存副本，每次扫描从原文件解析出来——文件才是唯一真相。
 * 坏文件跳过而不是中断整次扫描：一个下载坏的 `.musicxml` 不该让整个曲库打不开。
 */
class UserLibrary(private val store: UserScoreStore) {

    /** 扫描当前用户曲目。解析失败的文件被跳过（不删、不崩）。 */
    fun entries(): List<LibraryEntry> =
        store.list()
            // R112：整本识别未完成前，逐页结果暂存在 Library 目录的隐藏前缀文件里；
            // 它们是中间产物，绝不能作为独立曲目出现在曲库。
            .filterNot { it.startsWith(RECOGNITION_PAGE_SCORE_PREFIX) }
            .mapNotNull { id -> entryOf(id) }
            .sortedWith(compareBy({ it.title.lowercase() }, { it.id }))

    /**
     * R112：暂存 OMR 一页的结果。用当前不可见的 `rqp-` id 写进同一个存储，重启后
     * 仍可续跑；同一本的所有页到齐后由 [OmrBookMerger] 合成一份，导入后再清掉。
     */
    fun writeRecognitionPage(originalId: String, pageIndex: Int, score: Score): Boolean {
        if (!isSafeScoreId(originalId) || pageIndex < 0) return false
        val id = recognitionPageScoreId(originalId, pageIndex)
        val bytes = MusicXmlWriter.write(score.copy(score_id = id)).encodeToByteArray()
        return store.write(id, bytes)
    }

    fun readRecognitionPage(originalId: String, pageIndex: Int): Score? {
        if (!isSafeScoreId(originalId) || pageIndex < 0) return null
        val bytes = store.read(recognitionPageScoreId(originalId, pageIndex)) ?: return null
        return runCatching { parse(bytes) }.getOrNull()
    }

    /**
     * R131：整库备份读取校对页的统一入口。`rqp-` 是内部 id，但 R118 之后保存页就是
     * 用户校对修改的唯一底稿，不能再像 R112 的临时中间产物那样随备份丢弃。
     * 只按严格 id 形状反解，坏文件名/其他原谱的缓存不会混进备份。
     */
    internal fun recognitionPageSnapshots(): List<RecognitionPageSnapshot> = buildList {
        for (id in store.list()) {
            if (!id.startsWith(RECOGNITION_PAGE_SCORE_PREFIX)) continue
            val rest = id.removePrefix(RECOGNITION_PAGE_SCORE_PREFIX)
            val dash = rest.lastIndexOf('-')
            if (dash <= 0) continue
            val originalId = rest.substring(0, dash)
            val pageIndex = rest.substring(dash + 1).toIntOrNull() ?: continue
            if (pageIndex < 0 || !isSafeScoreId(originalId)) continue
            if (recognitionPageScoreId(originalId, pageIndex) != id) continue
            val bytes = store.read(id) ?: continue
            if (bytes.isNotEmpty()) add(RecognitionPageSnapshot(originalId, pageIndex, bytes))
        }
    }.sortedWith(compareBy({ it.originalId }, { it.pageIndex }))

    /**
     * R131：从备份恢复一页校对稿。备份是用户文件，先解析校验，并保证页内
     * score_id 指向恢复后的原谱；坏页只报一项错误，不影响其它页或原谱。
     * 未提到的本机页不删除。
     *
     * R185：解析校验只用于防止坏页写回，不能让 MusicXmlWriter 成为恢复的中转站——
     * 写入器会有意重排元素/符杠，219 页里就有两页因此变化。页内 score_id 已指向
     * 目标位置时直接写回备份原字节；只有旧备份需要换页内 id 时才重新序列化。
     */
    internal fun restoreRecognitionPage(
        originalId: String,
        pageIndex: Int,
        bytes: ByteArray,
    ): Boolean {
        if (!isSafeScoreId(originalId) || pageIndex < 0 || bytes.isEmpty()) return false
        val score = runCatching { parse(bytes) }.getOrNull() ?: return false
        val pageId = recognitionPageScoreId(originalId, pageIndex)
        if (score.score_id == pageId) return store.write(pageId, bytes)
        return writeRecognitionPage(originalId, pageIndex, score)
    }

    fun clearRecognitionPages(originalId: String, pageCount: Int) {
        if (!isSafeScoreId(originalId) || pageCount <= 0) return
        for (page in 0 until pageCount) store.delete(recognitionPageScoreId(originalId, page))
    }

    /**
     * R129：删除原谱时清掉它的全部隐藏页缓存。这里按 id 的前缀扫描，不依赖页数：
     * 归档被整理/换页后旧页号可能比当前页数多，也可以把残留一次清干净。
     * 只认「rqp-<原谱 id>-<十进制页号>」，不会碰到同前缀的原谱或它生成的整本指法谱。
     */
    fun clearRecognitionPagesFor(originalId: String): Int {
        if (!isSafeScoreId(originalId)) return 0
        val prefix = "$RECOGNITION_PAGE_SCORE_PREFIX$originalId-"
        var removed = 0
        for (id in store.list()) {
            if (!id.startsWith(prefix)) continue
            val page = id.removePrefix(prefix)
            if (page.isEmpty() || page.any { it !in '0'..'9' }) continue
            if (store.delete(id)) removed += 1
        }
        return removed
    }

    /**
     * R130：这份原谱的 0..pageCount-1 是否每一页都已有保存过的识别页缓存。
     * 整本指法谱被删除后，页缓存仍是用户已保存的校对稿；从原谱回来时据此给出
     * 「生成整本指法谱」，让这些已保存页面能重新组装，而不是停在「本页已保存」
     * 的无路可走状态。只检查文件名是否存在，能否解析仍由重建时校验。
     */
    fun hasAllRecognitionPagesFor(originalId: String, pageCount: Int): Boolean {
        if (!isSafeScoreId(originalId) || pageCount <= 0) return false
        val ids = store.list().toSet()
        return (0 until pageCount).all { recognitionPageScoreId(originalId, it) in ids }
    }

    /**
     * 导入一份 MusicXML。先解析成功才写入——坏文件不占位置。
     * 同一份字节重复导入得到同一 score_id（内容哈希），覆盖写入（幂等）。
     * 解析失败抛 [com.guitarscore.contract.ParseException]；写不进去抛 [IllegalStateException]。
     */
    fun importScore(bytes: ByteArray): LibraryEntry {
        // .mxl 在曲库里规范化成它声明的根 MusicXML：`Library/<id>.musicxml` 的文件名
        // 不再依赖「压缩包也能解析」这一偶合，备份、导出与后续重开都只面对一份标准 XML。
        val musicXml = MusicXmlMxl.unwrapIfNeeded(bytes)
        val score = parse(musicXml)
        val id = score.score_id
        require(isSafeScoreId(id)) {
            "score_id 只允许字母、数字、点、下划线、连字符（1–80 字符）：$id"
        }
        // R-2：iOS/macOS/Android 的默认文件系统大小写不敏感，ABC 与 abc 会落到同一个
        // 文件名上，后导入的会静默覆盖先导入的。宁可拒绝并提示，也不能丢用户曲目。
        val conflicting = store.list().firstOrNull { it != id && it.equals(id, ignoreCase = true) }
        require(conflicting == null) {
            "score_id 与已有曲目仅大小写不同，无法同时保存：$conflicting / $id"
        }
        check(store.write(id, musicXml)) { "无法写入曲库文件：$id" }
        // R115：同 id 的原谱被重写后，旧展示快照必须失效（摘要之外的兜底）。
        store.deleteFingeringDisplayCache(id)
        return entryFromScore(score, id)
    }

    /** R133：按曲目 id 读并解析整本谱面；用于比较校对保存前后的指法变化。 */
    internal fun readScore(id: String): Score? =
        store.read(id)?.let { bytes -> runCatching { parse(bytes) }.getOrNull() }

    /** R137：读出整本曲目的原始 MusicXML，供延后迁移保留改前整本。 */
    internal fun readScoreMusicXml(id: String): String? =
        if (!isSafeScoreId(id)) null else store.read(id)?.decodeToString()

    internal fun readPendingBookMigration(bookScoreId: String): ByteArray? =
        if (isSafeScoreId(bookScoreId)) store.readPendingBookMigration(bookScoreId) else null

    internal fun writePendingBookMigration(bookScoreId: String, bytes: ByteArray): Boolean =
        isSafeScoreId(bookScoreId) && store.writePendingBookMigration(bookScoreId, bytes)

    internal fun deletePendingBookMigration(bookScoreId: String) {
        if (isSafeScoreId(bookScoreId)) store.deletePendingBookMigration(bookScoreId)
    }

    /** 取走平台暂存区并逐份导入；返回成功入库的数量（坏文件跳过）。 */
    fun adoptPendingImports(): Int {
        var adopted = 0
        for (bytes in store.takePendingImports()) {
            val ok = runCatching { importScore(bytes) }.isSuccess
            if (ok) adopted += 1
        }
        return adopted
    }

    /** 删除一首用户曲目；返回是否删除（不存在也算成功，见 [UserScoreStore.delete]）。 */
    fun delete(id: String): Boolean = store.delete(id).also {
        // 删谱连只读展示快照一起清，不让私有的“跳过音”留在设备上。
        store.deleteFingeringDisplayCache(id)
        store.deletePendingBookMigration(id)
    }

    /** R115：给 [ScoreDocumentBuilder.buildEditHost] 的按曲只读展示快照句柄。 */
    fun fingeringCacheHandle(id: String): FingeringCacheHandle = FingeringCacheHandle(
        read = { store.readFingeringDisplayCache(id) },
        // R120：快照预热已移到保存之后的后台；若预热途中用户删了这首谱，不能把
        // 私有派生缓存重新写回库里。当前曲目不在了就拒绝写入。
        write = { bytes -> contains(id) && store.writeFingeringDisplayCache(id, bytes) },
    )

    /** R75：轻量判断一首用户曲目是否仍在库中；不解析 MusicXML，供滚动回调做删谱保护。 */
    fun contains(id: String): Boolean = store.list().contains(id)

    /** 按条目来源读原始字节：内置走应用包资源，用户曲目走存储。 */
    fun readBytes(entry: LibraryEntry): ByteArray? =
        when (entry.source) {
            LibrarySource.BUNDLED -> readBundledAsset(BundledLibrary.assetPath(entry))
            LibrarySource.USER -> store.read(entry.id)
        }

    private fun entryOf(id: String): LibraryEntry? {
        val bytes = store.read(id) ?: return null
        val score = runCatching { parse(bytes) }.getOrNull() ?: return null
        return entryFromScore(score, id)
    }

    private fun parse(bytes: ByteArray): Score =
        MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)

    private fun entryFromScore(score: Score, id: String): LibraryEntry = LibraryEntry(
        id = id,
        title = libraryTitleFrom(score.meta.title, id),
        composer = score.meta.composer?.takeIf { it.isNotBlank() } ?: "未知作曲家",
        summary = "${score.measures.size} 小节",
        source = LibrarySource.USER,
    )
}

/** 识别流程把系统相册的临时文件名 `photo-<epoch>` 当曲名传下来；曲库不要显示这种内部名。 */
private fun libraryTitleFrom(rawTitle: String?, id: String): String {
    val title = rawTitle?.takeIf { it.isNotBlank() } ?: return id
    return if (title.startsWith("photo-")) "识别乐谱" else title
}

/**
 * 曲库文件名主体白名单。MusicXML 的 `guitarscore.score_id` 是不可信输入（导入文件、
 * G-1 备份都走这里）；含 `../`、斜杠或 Windows 特殊字符的 id 会被用来覆盖/污染曲库目录。
 * 只允许 ASCII 字母、数字、`.`、`_`、`-`，且不能是 `.` / `..` / 以点开头结尾。
 */
internal fun isSafeScoreId(id: String): Boolean {
    if (id.isEmpty() || id.length > 80) return false
    if (id == "." || id == ".." || id.startsWith(".") || id.endsWith(".")) return false
    return id.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' }
}


internal const val RECOGNITION_PAGE_SCORE_PREFIX = "rqp-"

internal fun recognitionPageScoreId(originalId: String, pageIndex: Int): String =
    "$RECOGNITION_PAGE_SCORE_PREFIX$originalId-$pageIndex"

/** R131：一页用户保存过的识别/校对稿，随整库备份走。 */
internal data class RecognitionPageSnapshot(
    val originalId: String,
    val pageIndex: Int,
    val bytes: ByteArray,
)
