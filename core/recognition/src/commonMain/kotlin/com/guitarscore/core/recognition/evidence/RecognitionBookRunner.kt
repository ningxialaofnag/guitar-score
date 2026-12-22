package com.guitarscore.core.recognition.evidence

import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlinx.coroutines.CancellationException

/**
 * 一本谱的一页任务。`inputFingerprint` 由宿主对页原图/预处理版本/模型与参数等计算；
 * 断点键包含 runKey + 页序号/页 id + 输入指纹，输入变了不会误用旧页结果。
 */
data class BookPageSpec(
    val pageIndex: Int,
    val pageId: String,
    val inputFingerprint: String,
) {
    init {
        require(pageIndex >= 0) { "pageIndex 不能为负" }
        require(pageId.isNotBlank()) { "pageId 不能为空" }
        require(HEX64.matches(inputFingerprint)) { "inputFingerprint 应为 64 位小写 hex" }
    }

    private companion object { val HEX64 = Regex("^[0-9a-f]{64}$") }
}

data class PageRecognitionArtifact(
    val pageIndex: Int,
    val pageId: String,
    val resultJson: String,
    val evidence: RecognitionEvidence,
    val costUsd: Double?,
    val elapsedMs: Long,
) {
    init {
        require(resultJson.isNotBlank()) { "页结果 JSON 不能为空" }
        require(costUsd == null || (costUsd.isFinite() && costUsd >= 0.0)) { "非法 costUsd" }
        require(elapsedMs >= 0) { "elapsedMs 不能为负" }
    }
}

fun interface BookPageTask {
    suspend fun run(page: BookPageSpec): PageRecognitionArtifact
}

data class BookPageFailure(
    val pageIndex: Int,
    val pageId: String,
    val inputFingerprint: String,
    val errorType: String,
    val message: String,
)

data class BookCheckpoint(
    val runKey: String,
    /** key = [bookPageKey]。 */
    val completed: Map<String, PageRecognitionArtifact>,
    /** 失败页也写断点；下次续跑会重试失败页，不重跑已成功页。 */
    val failures: Map<String, BookPageFailure>,
    val updatedAt: String,
)

interface BookCheckpointStore {
    fun load(runKey: String): BookCheckpoint?
    fun save(checkpoint: BookCheckpoint)
}

class InMemoryBookCheckpointStore : BookCheckpointStore {
    private val data = LinkedHashMap<String, BookCheckpoint>()
    override fun load(runKey: String): BookCheckpoint? = data[runKey]?.let {
        it.copy(completed = it.completed.toMap(), failures = it.failures.toMap())
    }

    override fun save(checkpoint: BookCheckpoint) {
        data[checkpoint.runKey] = checkpoint.copy(completed = checkpoint.completed.toMap(), failures = checkpoint.failures.toMap())
    }

    val size: Int get() = data.size
}

object BookPageKeys {
    fun key(runKey: String, page: BookPageSpec): String {
        require(runKey.isNotBlank()) { "runKey 不能为空" }
        val material = buildString {
            append("recognition-book-page/1\n")
            append("run=").append(runKey.length).append(':').append(runKey).append('\n')
            append("page_index=").append(page.pageIndex).append('\n')
            append("page_id=").append(page.pageId.length).append(':').append(page.pageId).append('\n')
            append("input_fingerprint=").append(page.inputFingerprint).append('\n')
        }
        return Sha256.hex(material.encodeToByteArray())
    }
}

data class BookRunReport(
    val runKey: String,
    val completedPages: List<Int>,
    val failedPages: List<BookPageFailure>,
    val resumedPages: List<Int>,
    val ranPages: List<Int>,
    /** 全部页成功且每条结果/证据成对存在。 */
    val allCompleted: Boolean,
    /** 只有所有成功页都有费用且无失败页时才汇总，否则 null，不拿未知当 0。 */
    val totalCostUsd: Double?,
    val recordedElapsedMs: Long,
)

/**
 * 整本逐页 runner：
 * - 每页独立 try/catch；单页失败只进 failedPages，继续后面页；
 * - 每完成/失败一页立即保存断点；
 * - 续跑跳过同键已成功页，只重试失败/未跑页；
 * - 取消（CancellationException）先保存已得断点再向外抛，不把取消伪装成页失败。
 */
class RecognitionBookRunner(
    private val task: BookPageTask,
    private val store: BookCheckpointStore,
    private val clock: () -> String,
) {
    suspend fun run(runKey: String, pages: List<BookPageSpec>): BookRunReport {
        require(runKey.isNotBlank()) { "runKey 不能为空" }
        require(pages.map { it.pageIndex }.toSet().size == pages.size) { "pages 中 pageIndex 重复" }
        val keys = pages.map { BookPageKeys.key(runKey, it) }
        require(keys.toSet().size == pages.size) { "pages 中页键重复" }

        val loaded = store.load(runKey)
        val completed = LinkedHashMap<String, PageRecognitionArtifact>()
        val failures = LinkedHashMap<String, BookPageFailure>()
        if (loaded != null) {
            completed.putAll(loaded.completed)
            failures.putAll(loaded.failures)
        }

        fun save() {
            store.save(
                BookCheckpoint(
                    runKey = runKey,
                    completed = completed.toMap(),
                    failures = failures.toMap(),
                    updatedAt = clock(),
                ),
            )
        }

        val resumed = mutableListOf<Int>()
        val ran = mutableListOf<Int>()
        for ((i, page) in pages.withIndex()) {
            val key = keys[i]
            if (completed.containsKey(key)) {
                resumed += page.pageIndex
                // 该页此前若留下失败记录（例如先失败后外部补成功），以成功为准。
                failures.remove(key)
                continue
            }
            failures.remove(key)
            try {
                val artifact = task.run(page)
                require(artifact.pageIndex == page.pageIndex && artifact.pageId == page.pageId) {
                    "任务返回的页身份 ${artifact.pageIndex}/${artifact.pageId} 与请求 ${page.pageIndex}/${page.pageId} 不一致"
                }
                require(artifact.evidence.pageIndex == page.pageIndex) {
                    "任务返回的 Evidence 页序号 ${artifact.evidence.pageIndex} 与请求 ${page.pageIndex} 不一致"
                }
                completed[key] = artifact
                ran += page.pageIndex
            } catch (e: CancellationException) {
                save()
                throw e
            } catch (t: Throwable) {
                failures[key] = BookPageFailure(
                    pageIndex = page.pageIndex,
                    pageId = page.pageId,
                    inputFingerprint = page.inputFingerprint,
                    errorType = t::class.simpleName ?: "Throwable",
                    message = t.message?.take(500) ?: "",
                )
            }
            save()
        }

        val currentComplete = pages.mapNotNull { p ->
            completed[BookPageKeys.key(runKey, p)]
        }
        val successIndices = currentComplete.map { it.pageIndex }.toSet()
        val failureList = keys.mapNotNull { failures[it] }
        val hasFailure = failureList.isNotEmpty() || successIndices.size != pages.size
        val totalCost = if (!hasFailure && currentComplete.isNotEmpty() && currentComplete.all { it.costUsd != null }) {
            currentComplete.sumOf { it.costUsd!! }
        } else null
        return BookRunReport(
            runKey = runKey,
            completedPages = currentComplete.map { it.pageIndex },
            failedPages = failureList,
            resumedPages = resumed,
            ranPages = ran,
            allCompleted = !hasFailure,
            totalCostUsd = totalCost,
            recordedElapsedMs = currentComplete.sumOf { it.elapsedMs },
        )
    }
}
