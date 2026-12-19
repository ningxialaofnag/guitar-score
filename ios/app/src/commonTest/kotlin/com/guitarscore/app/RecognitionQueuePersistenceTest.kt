package com.guitarscore.app

import com.guitarscore.app.omr.PickedRecognitionFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecognitionQueuePersistenceTest {
    private fun file(name: String, byte: Byte = 1) =
        PickedRecognitionFile(name, byteArrayOf(byte))

    @Test
    fun roundTripKeepsOnlyUnfinishedOriginalBackedJobs() {
        val a = file("巴赫 无伴奏.pdf", 1)
        val b = file("泰雷加·泪.pdf", 2)
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(a, 0, 3, "orig-a").first
        queue = queue.enqueue(a, 1, 3, "orig-a").first
        queue = queue.enqueue(a, 2, 3, "orig-a").first
        queue = queue.enqueue(b, 0, 2, "orig-b").first
        queue = queue.enqueue(b, 1, 2, "orig-b").first
        queue = queue.enqueue(file("没有原谱.pdf"), 0, 1, null).first
        queue = queue.enqueue(PickedRecognitionFile("预览", ByteArray(0)), 0, 1, "orig-preview").first

        val firstStart = queue.startNext()
        val first = assertNotNull(firstStart.second)
        queue = firstStart.first
        queue = queue.complete(first.id, "m0", "mx-1", attempt = first.attempt)
        val secondStart = queue.startNext()
        val second = assertNotNull(secondStart.second)
        queue = secondStart.first
        queue = queue.fail(second.id, "未检测到五线谱", attempt = second.attempt)
        val thirdStart = queue.startNext()
        val third = assertNotNull(thirdStart.second)
        queue = thirdStart.first
        queue = queue.cancel(third.id, attempt = third.attempt)
        val fourthStart = queue.startNext()
        val fourth = assertNotNull(fourthStart.second)
        queue = fourthStart.first
        // fourth (orig-b 第 0 页) 保持「识别中」，第五页排队中；模拟此刻杀进程。
        assertEquals(0, fourth.pageIndex)

        val text = assertNotNull(encodePendingRecognitionJobs(queue))
        assertTrue(text.startsWith("GSQ1\n"))
        val decoded = decodePendingRecognitionJobs(text)
        assertEquals(
            listOf(
                PendingRecognitionJob("orig-a", "巴赫 无伴奏.pdf", 1, 3, failed = true, message = "未检测到五线谱"),
                PendingRecognitionJob("orig-b", "泰雷加·泪.pdf", 0, 2, failed = false, message = null),
                PendingRecognitionJob("orig-b", "泰雷加·泪.pdf", 1, 2, failed = false, message = null),
            ),
            decoded,
        )
        assertFalse(decoded.any { it.pageIndex == 0 && it.originalId == "orig-a" })
        assertFalse(decoded.any { it.originalId == "orig-preview" })
    }

    @Test
    fun settledQueueClearsStoredWire() {
        var queue = RecognitionQueue<String>()
        assertNull(encodePendingRecognitionJobs(queue))
        queue = queue.enqueue(file("a.pdf"), 0, 1, "orig-a").first
        val started = queue.startNext()
        val running = assertNotNull(started.second)
        queue = started.first
        queue = queue.complete(running.id, "m", "mx-1", attempt = running.attempt)
        assertNull(encodePendingRecognitionJobs(queue))
        queue = queue.enqueue(file("b.pdf"), 1, 2, "orig-b").first
        val cancelledStart = queue.startNext()
        val cancelled = assertNotNull(cancelledStart.second)
        queue = cancelledStart.first
        queue = queue.cancel(cancelled.id, attempt = cancelled.attempt)
        assertNull(encodePendingRecognitionJobs(queue))
        queue = queue.clearFinished()
        assertNull(encodePendingRecognitionJobs(queue))
    }

    @Test
    fun damagedLinesAreSkippedWithoutLosingValidJobs() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file("甲.pdf"), 0, 2, "orig-a").first
        queue = queue.enqueue(file("乙.pdf"), 1, 3, "orig-b").first
        val wire = assertNotNull(encodePendingRecognitionJobs(queue))
        val lines = wire.split('\n').toMutableList()
        val validSecond = lines[2]
        lines[1] = "not base64 !"
        lines += validSecond // 重复的乙第 2 页只认一次
        lines += "%%%%"
        val decoded = decodePendingRecognitionJobs(lines.joinToString("\n"))
        assertEquals(listOf("orig-b"), decoded.map { it.originalId })
        assertEquals(1, decoded.size)

        assertTrue(decodePendingRecognitionJobs("GSQ2\n" + wire.dropAfterHeader()).isEmpty())
        assertTrue(decodePendingRecognitionJobs("").isEmpty())
        assertTrue(decodePendingRecognitionJobs(null).isEmpty())
    }

    @Test
    fun restoredFailureStaysRetryableAndIsNotSilentlyRerun() {
        var queue = RecognitionQueue<String>()
        val (next, job) = queue.enqueue(file("a.pdf"), 1, 2, "orig-a")
        queue = next.restoreFailed(job.id, "上次识别未成功")
        val failed = queue.jobs.single()
        assertEquals(RecognitionJobStatus.FAILED, failed.status)
        assertEquals("失败", failed.progress)
        assertEquals("上次识别未成功", failed.message)
        assertNull(queue.startNext().second)
        queue = queue.retry(job.id)
        assertEquals(RecognitionJobStatus.QUEUED, queue.jobs.single().status)
        val again = assertNotNull(queue.startNext().second)
        assertEquals(2, again.attempt)
    }

    @Test
    fun restoreSkipsCachedPagesRetriesOnlyMissingAndFinalizesReadyBook() {
        val a = OriginalEntry("orig-a", "甲（归档名）.pdf", "PDF", 3)
        val b = OriginalEntry("orig-b", "乙（归档名）.pdf", "PDF", 2)
        val c = OriginalEntry("orig-c", "丙（读不到）.pdf", "PDF", 1)
        val saved = listOf(
            // 第 1 页已有页缓存；第 2 页上次失败待重试；第 3 页还在排队。
            PendingRecognitionJob("orig-a", "旧名.pdf", 0, 3),
            PendingRecognitionJob("orig-a", "旧名.pdf", 1, 3, failed = true, message = "上次失败"),
            PendingRecognitionJob("orig-a", "旧名.pdf", 2, 3),
            // 两页都已写缓存，只差整本合并。
            PendingRecognitionJob("orig-b", "乙.pdf", 0, 2),
            PendingRecognitionJob("orig-b", "乙.pdf", 1, 2),
            // 原谱已不在：不能挡住别的书续跑。
            PendingRecognitionJob("deleted-original", "删了.pdf", 0, 1),
            // 原谱在但字节读不出来：这一本跳过。
            PendingRecognitionJob("orig-c", "丙.pdf", 0, 1),
        )
        val cached = setOf("orig-a" to 0, "orig-b" to 0, "orig-b" to 1)
        val reads = mutableListOf<String>()
        val finalized = mutableListOf<String>()
        val restored = restorePendingRecognitionQueue<String>(
            saved = saved,
            originals = listOf(a, b, c),
            pageAlreadyRecognized = { id, page -> (id to page) in cached },
            readOriginalBytes = { id ->
                reads += id
                if (id == "orig-a") byteArrayOf(1) else null
            },
            finalizeBook = { id ->
                finalized += id
                "mx-$id"
            },
        )
        assertEquals(listOf("orig-a", "orig-c"), reads)
        assertEquals(listOf("orig-b"), finalized)
        assertEquals(listOf("orig-b"), restored.finalizedOriginalIds)
        assertEquals(listOf(1, 2), restored.queue.jobs.map { it.pageIndex })
        assertEquals(listOf("甲（归档名）.pdf"), restored.queue.jobs.map { it.file.name }.distinct())
        assertEquals(3, restored.queue.jobs.first().pageCount)
        assertEquals(RecognitionJobStatus.FAILED, restored.queue.jobs.first().status)
        assertEquals("上次失败", restored.queue.jobs.first().message)
        assertEquals(RecognitionJobStatus.QUEUED, restored.queue.jobs.last().status)
        // 失败的页仍需手动重试；自动 worker 只拿下一页。
        val next = assertNotNull(restored.queue.startNext().second)
        assertEquals(2, next.pageIndex)
        assertEquals(1, restored.queue.failedCount)
    }

    @Test
    fun restoreWithoutPendingWorkIsANoOp() {
        val restored = restorePendingRecognitionQueue<String>(
            saved = emptyList(),
            originals = listOf(OriginalEntry("a", "a.pdf", "PDF", 1)),
            pageAlreadyRecognized = { _, _ -> false },
            readOriginalBytes = { null },
            finalizeBook = { null },
        )
        assertTrue(restored.queue.jobs.isEmpty())
        assertTrue(restored.finalizedOriginalIds.isEmpty())
    }

    private fun String.dropAfterHeader(): String =
        substringAfter('\n', missingDelimiterValue = "")
}
