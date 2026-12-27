package com.guitarscore.app

import com.guitarscore.app.omr.PickedRecognitionFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecognitionQueueTest {
    private fun file(name: String = "page.pdf") = PickedRecognitionFile(name, byteArrayOf(1, 2, 3))

    @Test
    fun enqueuesMultiplePagesAndRunsOneAtATime() {
        var queue = RecognitionQueue<String>()
        val first = file()
        queue = queue.enqueue(first, 0, 3, "original-1").first
        queue = queue.enqueue(first, 1, 3, "original-1").first
        queue = queue.enqueue(file("book2.pdf"), 0, 2, "original-2").first

        assertEquals(3, queue.jobs.size)
        assertEquals(3, queue.queuedCount)
        assertEquals("排队 3 页", queue.headline)
        assertEquals(listOf(0, 1, 0), queue.jobs.map { it.pageIndex })

        val (running1, job1) = queue.startNext()
        queue = running1
        assertEquals(0, job1?.pageIndex)
        assertEquals(RecognitionJobStatus.RUNNING, queue.jobs.first().status)
        assertEquals(3, queue.activeCount)

        // 第二个 startNext 不应并行开跑；每次只跑一页。
        val (stillRunning, job2) = queue.startNext()
        queue = stillRunning
        assertNull(job2)
        assertEquals(1, queue.jobs.count { it.status == RecognitionJobStatus.RUNNING })
    }

    @Test
    fun progressAndCompletionKeepResultAndScoreLink() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file(), 2, 4, "original-1").first
        val started = queue.startNext()
        val job = assertNotNull(started.second)
        queue = started.first.progress(job.id, "识别音符 3/10")

        assertEquals(51, recognitionProgressPercent("识别音符 3/10"))
        assertEquals(35, recognitionProgressPercent("检测到 4 个谱表，识别音符"))
        assertEquals(98, recognitionProgressPercent("乐理校验"))
        assertTrue(queue.headline.contains("1/1"))
        assertTrue(queue.headline.endsWith("51%"))

        queue = queue.complete(job.id, "model", "mx-1")
        val done = queue.jobs.single()
        assertEquals(RecognitionJobStatus.DONE, done.status)
        assertEquals("model", done.result)
        assertEquals("mx-1", done.scoreId)
        assertEquals(1, queue.doneCount)
        assertEquals("识别完成 1 页", queue.headline)

        // 已完成的页不重复识别。
        assertNull(queue.startNext().second)
    }

    @Test
    fun newLocalDetectorStagesHaveVisibleProgress() {
        assertEquals(3, recognitionProgressPercent("解码页面"))
        assertEquals(8, recognitionProgressPercent("页面质量检查"))
        assertEquals(10, recognitionProgressPercent("新识别"))
        assertEquals(12, recognitionProgressPercent("新识别：校正、裁切、分行"))
        assertEquals(20, recognitionProgressPercent("新识别：本地检测器逐行读取（6 行）"))
        assertEquals(55, recognitionProgressPercent("新识别：本地检测器读取第 3/6 行"))
        assertEquals(90, recognitionProgressPercent("新识别：本地检测器读取第 6/6 行"))
        assertEquals(94, recognitionProgressPercent("新识别完成：6 行 / 150 个音"))
        assertEquals(98, recognitionProgressPercent("乐理校验"))
        assertTrue(
            recognitionProgressPercent("新识别：本地检测器读取第 6/6 行") >
                recognitionProgressPercent("新识别：本地检测器读取第 1/6 行"),
        )
    }

    @Test
    fun failureKeepsOriginalIdAndRetryResetsIt() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file(), 0, 1, "original-1").first
        val started = queue.startNext()
        val job = assertNotNull(started.second)
        queue = started.first.fail(job.id, "未检测到五线谱")

        val failed = queue.jobs.single()
        assertEquals(RecognitionJobStatus.FAILED, failed.status)
        assertEquals("original-1", failed.originalId)
        assertNull(failed.result)
        assertEquals("未检测到五线谱", failed.message)
        assertEquals(1, queue.failedCount)

        queue = queue.retry(job.id)
        val retried = queue.jobs.single()
        assertEquals(RecognitionJobStatus.QUEUED, retried.status)
        assertEquals("original-1", retried.originalId)
        assertNull(retried.message)
        assertEquals(1, queue.queuedCount)
    }

    @Test
    fun cancelSupportsQueuedAndRunningPagesAndClearKeepsActive() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file(), 0, 2, "original-1").first
        queue = queue.enqueue(file(), 1, 2, "original-1").first
        val started = queue.startNext()
        val running = assertNotNull(started.second)
        queue = started.first.cancel(running.id)
        assertEquals(RecognitionJobStatus.CANCELLED, queue.jobs.first().status)

        // 取消运行项后可以继续下一项。
        val next = queue.startNext().second
        assertEquals(1, next?.pageIndex)

        queue = queue.cancel(queue.jobs[1].id)
        queue = queue.clearFinished()
        assertTrue(queue.jobs.isEmpty())

        var removeQueue = RecognitionQueue<String>()
        removeQueue = removeQueue.enqueue(file(), 0, 1).first
        val removeStarted = removeQueue.startNext()
        val removeJob = assertNotNull(removeStarted.second)
        removeQueue = removeStarted.first.remove(removeJob.id)
        // 运行中不允许移除，避免后台还在写一个已删除的任务。
        assertEquals(1, removeQueue.jobs.size)
        removeQueue = removeQueue.fail(removeJob.id, "x").remove(removeJob.id)
        assertTrue(removeQueue.jobs.isEmpty())
    }

    @Test
    fun staleAttemptCannotCancelOrCompleteARetriedJob() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file(), 0, 1, "original-1").first
        val started = queue.startNext()
        val firstAttempt = assertNotNull(started.second)
        queue = started.first
        assertEquals(1, firstAttempt.attempt)

        // 取消失败/取消后重试：attempt 递增，旧尝试的收尾不应再改状态。
        queue = queue.cancel(firstAttempt.id, firstAttempt.attempt)
        queue = queue.retry(firstAttempt.id)
        val retried = queue.jobs.single()
        assertEquals(RecognitionJobStatus.QUEUED, retried.status)
        assertTrue(retried.attempt > firstAttempt.attempt)

        queue = queue.cancel(firstAttempt.id, firstAttempt.attempt)
        assertEquals(RecognitionJobStatus.QUEUED, queue.jobs.single().status)

        val restarted = queue.startNext()
        val secondAttempt = assertNotNull(restarted.second)
        queue = restarted.first
        assertEquals(RecognitionJobStatus.RUNNING, queue.jobs.single().status)

        // 旧尝试的失败/完成/进度都不能覆盖新尝试。
        queue = queue.fail(firstAttempt.id, "旧尝试失败", firstAttempt.attempt)
        assertEquals(RecognitionJobStatus.RUNNING, queue.jobs.single().status)
        queue = queue.complete(firstAttempt.id, "旧结果", "mx-old", attempt = firstAttempt.attempt)
        assertEquals(RecognitionJobStatus.RUNNING, queue.jobs.single().status)
        queue = queue.progress(firstAttempt.id, "旧进度", firstAttempt.attempt)
        assertEquals("准备", queue.jobs.single().progress)

        queue = queue.progress(firstAttempt.id, "识别音符 5/10", secondAttempt.attempt)
        queue = queue.complete(firstAttempt.id, "新结果", "mx-new", attempt = secondAttempt.attempt)
        val done = queue.jobs.single()
        assertEquals(RecognitionJobStatus.DONE, done.status)
        assertEquals("新结果", done.result)
        assertEquals("mx-new", done.scoreId)
    }

    @Test
    fun terminalTransitionOnAQueuedJobIsIgnored() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file(), 0, 1, "original-1").first
        val job = queue.jobs.single()
        queue = queue.complete(job.id, "x", "mx-1")
        queue = queue.fail(job.id, "x")
        assertEquals(RecognitionJobStatus.QUEUED, queue.jobs.single().status)
        assertNull(queue.jobs.single().result)
    }

    @Test
    fun summaryOnlyNamesStagesThatActuallyHaveJobs() {
        var queue = RecognitionQueue<String>()
        assertEquals("", recognitionQueueSummary(queue))
        queue = queue.enqueue(file(), 0, 1).first
        assertEquals("等待 1 页", recognitionQueueSummary(queue))
        val started = queue.startNext()
        queue = started.first
        assertEquals("识别中 1 页", recognitionQueueSummary(queue))
        val running = assertNotNull(started.second)
        queue = queue.fail(running.id, "未检测到五线谱")
        assertEquals("失败 1 页", recognitionQueueSummary(queue))
        queue = queue.retry(running.id).startNext().first
        queue = queue.complete(running.id, "result", "mx-1")
        assertEquals("已完成 1 页", recognitionQueueSummary(queue))
    }

    @Test
    fun queuePreviewCoversAllUserVisibleStages() {
        val queue = recognitionQueuePreviewDemo()
        assertEquals(4, queue.jobs.size)
        assertEquals(1, queue.queuedCount)
        assertEquals(1, queue.doneCount)
        assertEquals(1, queue.failedCount)
        assertNotNull(queue.running)
        assertEquals("等待 1 页 · 识别中 1 页 · 已完成 1 页 · 失败 1 页", recognitionQueueSummary(queue))
        // 预览任务不带真实文件字节：只能走固定状态展示，不触发真实识别或写库。
        assertTrue(queue.jobs.all { it.result == null })
        assertTrue(queue.jobs.all { it.file.bytes.isEmpty() })
        assertTrue(queue.jobs.any { it.message?.contains("五线谱") == true })
    }

    @Test
    fun removingAnOriginalDropsEveryStageButKeepsOtherBooksAndStandaloneJobs() {
        var queue = RecognitionQueue<String>()
        queue = queue.enqueue(file(), 0, 2, "original-a").first
        queue = queue.enqueue(file(), 1, 2, "original-a").first
        queue = queue.enqueue(file("other.pdf"), 0, 1, "original-b").first
        queue = queue.enqueue(file("standalone.pdf"), 0, 1).first
        val started = queue.startNext()
        val job = assertNotNull(started.second)
        queue = started.first.complete(job.id, "result", "mx-book-original-a", attempt = job.attempt)

        val next = queue.withoutOriginal("original-a")
        assertEquals(2, next.jobs.size)
        assertTrue(next.jobs.none { it.originalId == "original-a" })
        assertEquals(setOf("other.pdf", "standalone.pdf"), next.jobs.map { it.file.name }.toSet())
        assertEquals(2, next.queuedCount)
        assertNull(next.running)
        assertEquals(next, next.withoutOriginal(""))
        assertEquals(next, next.withoutOriginal("not-present"))
    }
}
