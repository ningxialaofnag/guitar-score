package com.guitarscore.app

import com.guitarscore.app.omr.PickedRecognitionFile
import kotlin.io.encoding.Base64

/**
 * R117：可以跨进程恢复的识别任务。这里不存识别结果，也不存原谱字节——原谱已经
 * 归档在 OriginalLibrary，重启后按 originalId 重新取文件即可。
 *
 * 只保存「还没有真正结束」的页：排队中、识别中、失败待重试。已完成、已取消的页
 * 以及临时预览夹具不进这里。
 */
data class PendingRecognitionJob(
    val originalId: String,
    val fileName: String,
    val pageIndex: Int,
    val pageCount: Int,
    val failed: Boolean = false,
    val message: String? = null,
)

private const val RECOGNITION_QUEUE_HEADER = "GSQ1"
private const val MAX_PENDING_RECOGNITION_JOBS = 5000
private const val NO_MESSAGE = "-"

/**
 * 把队列里值得继续的原始页压成可写偏好存储的纯文本。没有可恢复项时返回 null，
 * 调用方据此删除旧的持久化记录，不留下「队列为空但重启又冒出来」的残留。
 */
internal fun encodePendingRecognitionJobs(queue: RecognitionQueue<*>): String? {
    val pending = queue.jobs.filter { job ->
        val active = job.status == RecognitionJobStatus.QUEUED ||
            job.status == RecognitionJobStatus.RUNNING
        (active || job.status == RecognitionJobStatus.FAILED) &&
            job.originalId != null &&
            job.file.bytes.isNotEmpty()
    }
    if (pending.isEmpty()) return null
    return buildString {
        append(RECOGNITION_QUEUE_HEADER)
        for (job in pending.take(MAX_PENDING_RECOGNITION_JOBS)) {
            append('\n')
            append(b64(job.originalId!!))
            append(' ')
            append(b64(job.file.name))
            append(' ')
            append(job.pageIndex)
            append(' ')
            append(job.pageCount)
            append(' ')
            append(
                when (job.status) {
                    RecognitionJobStatus.FAILED -> "F"
                    RecognitionJobStatus.RUNNING -> "R"
                    else -> "Q"
                },
            )
            append(' ')
            append(job.message?.takeIf { it.isNotBlank() }?.let(::b64) ?: NO_MESSAGE)
        }
    }
}

/**
 * 严格校验文件头、Base64、页号和状态；单行损坏只跳过这一行，保留其余可恢复任务。
 * 同一本原谱的同一页出现多次时只认第一条，避免坏数据让队列重复识别同页。
 */
internal fun decodePendingRecognitionJobs(text: String?): List<PendingRecognitionJob> {
    if (text.isNullOrBlank()) return emptyList()
    val lines = text.split('\n')
    if (lines.first().trimEnd('\r') != RECOGNITION_QUEUE_HEADER) return emptyList()
    val result = mutableListOf<PendingRecognitionJob>()
    val seen = mutableSetOf<Pair<String, Int>>()
    for (raw in lines.drop(1)) {
        if (result.size >= MAX_PENDING_RECOGNITION_JOBS) break
        val parts = raw.trimEnd('\r').split(' ')
        if (parts.size != 6) continue
        val originalId = decodeField(parts[0]) ?: continue
        val fileName = decodeField(parts[1]) ?: continue
        val pageIndex = parts[2].toIntOrNull() ?: continue
        val pageCount = parts[3].toIntOrNull() ?: continue
        if (originalId.isBlank() || fileName.isBlank()) continue
        if (pageCount !in 1..100_000 || pageIndex !in 0 until pageCount) continue
        val failed = when (parts[4]) {
            "F" -> true
            "Q", "R" -> false
            else -> continue
        }
        val message = if (parts[5] == NO_MESSAGE) {
            null
        } else {
            decodeField(parts[5]) ?: continue
        }
        if (!seen.add(originalId to pageIndex)) continue
        result += PendingRecognitionJob(
            originalId = originalId,
            fileName = fileName,
            pageIndex = pageIndex,
            pageCount = pageCount,
            failed = failed,
            message = message,
        )
    }
    return result
}

/** R117：把持久化的待续页与磁盘上现有的原谱、页缓存对齐后的结果。 */
data class RestoredRecognitionQueue<T>(
    val queue: RecognitionQueue<T>,
    val finalizedOriginalIds: List<String>,
)

/**
 * R117：只重建「还缺页」的任务。三种重启时机都要对：
 * - 页还没写缓存：回到排队，让 worker 自动续跑；
 * - 这一页已写缓存：跳过，不重复识别；
 * - 整本页缓存都齐了但还没来得及合并：补做整本合并。
 *
 * 原谱已不在（被删）或读不到字节时跳过该本，不能让坏记录卡住启动。
 */
internal fun <T> restorePendingRecognitionQueue(
    saved: List<PendingRecognitionJob>,
    originals: List<OriginalEntry>,
    base: RecognitionQueue<T> = RecognitionQueue(),
    pageAlreadyRecognized: (String, Int) -> Boolean,
    readOriginalBytes: (String) -> ByteArray?,
    finalizeBook: (String) -> String?,
): RestoredRecognitionQueue<T> {
    var queue = base
    val finalized = mutableListOf<String>()
    for ((originalId, tasks) in saved.groupBy { it.originalId }) {
        val original = originals.firstOrNull { it.id == originalId } ?: continue
        val pageCount = original.pageCount.coerceAtLeast(1)
        val allPagesReady = (0 until pageCount).all { page ->
            pageAlreadyRecognized(originalId, page)
        }
        if (allPagesReady) {
            if (finalizeBook(originalId) != null) finalized += originalId
            continue
        }
        val missing = tasks
            .filter { it.pageIndex in 0 until pageCount }
            .distinctBy { it.pageIndex }
            .filter { !pageAlreadyRecognized(originalId, it.pageIndex) }
        if (missing.isEmpty()) continue
        val bytes = readOriginalBytes(originalId) ?: continue
        val file = PickedRecognitionFile(original.name, bytes)
        for (task in missing) {
            val (next, job) = queue.enqueue(
                file = file,
                pageIndex = task.pageIndex,
                pageCount = pageCount,
                originalId = originalId,
            )
            queue = next
            if (task.failed) queue = queue.restoreFailed(job.id, task.message)
        }
    }
    return RestoredRecognitionQueue(queue, finalized)
}

private fun b64(text: String): String = Base64.Default.encode(text.encodeToByteArray())

private fun decodeField(token: String): String? = runCatching {
    Base64.Default.decode(token).decodeToString()
}.getOrNull()
