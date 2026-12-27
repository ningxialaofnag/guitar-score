package com.guitarscore.app

import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.app.omr.QueuedProofreading

/** 应用内识别队列的任务状态。真后台（退到系统后台继续推理）不在本阶段范围。 */
enum class RecognitionJobStatus(val label: String) {
    QUEUED("排队中"),
    RUNNING("识别中"),
    DONE("已识别"),
    FAILED("失败"),
    CANCELLED("已取消"),
}

/** 队列中的一页。原乐谱在入队时已经归档，失败/取消都不会丢原文件。 */
data class RecognitionJob<T>(
    val id: String,
    val file: PickedRecognitionFile,
    val pageIndex: Int,
    val pageCount: Int,
    val originalId: String? = null,
    val status: RecognitionJobStatus = RecognitionJobStatus.QUEUED,
    /**
     * 第几次尝试（第 1 轮审计：旧尝试收尾不能覆盖「已重试」的新尝试）。
     * startNext / retry 递增；终态迁移只在 attempt 匹配时生效。
     */
    val attempt: Int = 0,
    val progress: String = "排队中",
    val message: String? = null,
    val result: T? = null,
    /** 识别完成后自动入库得到的指法谱 id；保存失败时可为 null。 */
    val scoreId: String? = null,
) {
    val pageLabel: String
        get() = if (pageCount > 1) "第 ${pageIndex + 1}/${pageCount} 页" else "单页"

    val displayTitle: String
        get() = "${file.name} · $pageLabel"
}

/**
 * 纯状态机：多页/多本排队，一次只跑一项；UI 层负责启动识别与保存。
 * 用泛型 [T] 保存结果，测试可以用轻量字符串跑状态迁移。
 */
data class RecognitionQueue<T>(
    val jobs: List<RecognitionJob<T>> = emptyList(),
    val nextId: Long = 1,
) {
    val running: RecognitionJob<T>?
        get() = jobs.firstOrNull { it.status == RecognitionJobStatus.RUNNING }

    val queuedCount: Int get() = jobs.count { it.status == RecognitionJobStatus.QUEUED }
    val doneCount: Int get() = jobs.count { it.status == RecognitionJobStatus.DONE }
    val failedCount: Int get() = jobs.count { it.status == RecognitionJobStatus.FAILED }
    val cancelledCount: Int get() = jobs.count { it.status == RecognitionJobStatus.CANCELLED }
    val activeCount: Int get() = queuedCount + if (running == null) 0 else 1
    val hasUnfinished: Boolean get() = activeCount > 0

    /** 顶部细条的摘要，例如「识别中 3/8 页 · 65%」。 */
    val headline: String
        get() {
            val current = running
            return when {
                current != null ->
                    "识别中 ${doneCount + 1}/${jobs.size} 页 · ${recognitionProgressPercent(current.progress)}%"
                queuedCount > 0 -> "排队 ${queuedCount} 页"
                doneCount > 0 -> "识别完成 ${doneCount} 页"
                failedCount > 0 -> "识别失败 ${failedCount} 页"
                cancelledCount > 0 -> "已取消 ${cancelledCount} 页"
                else -> ""
            }
        }

    fun enqueue(
        file: PickedRecognitionFile,
        pageIndex: Int,
        pageCount: Int,
        originalId: String? = null,
    ): Pair<RecognitionQueue<T>, RecognitionJob<T>> {
        val job = RecognitionJob<T>(
            id = "rq-$nextId",
            file = file,
            pageIndex = pageIndex,
            pageCount = pageCount.coerceAtLeast(1),
            originalId = originalId,
        )
        return copy(jobs = jobs + job, nextId = nextId + 1) to job
    }

    /** 没有运行中的任务时，取出最早一个排队项并标记为运行。 */
    fun startNext(): Pair<RecognitionQueue<T>, RecognitionJob<T>?> {
        if (running != null) return this to null
        val next = jobs.firstOrNull { it.status == RecognitionJobStatus.QUEUED } ?: return this to null
        val started = next.copy(
            status = RecognitionJobStatus.RUNNING,
            progress = "准备",
            attempt = next.attempt + 1,
        )
        return copy(jobs = jobs.map { if (it.id == next.id) started else it }) to started
    }

    fun progress(id: String, text: String, attempt: Int? = null): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.id == id && it.status == RecognitionJobStatus.RUNNING &&
                (attempt == null || it.attempt == attempt)
            ) {
                it.copy(progress = text)
            } else {
                it
            }
        })

    fun complete(
        id: String,
        result: T,
        scoreId: String?,
        message: String? = null,
        attempt: Int? = null,
    ): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.id == id && it.status == RecognitionJobStatus.RUNNING &&
                (attempt == null || it.attempt == attempt)
            ) {
                it.copy(
                    status = RecognitionJobStatus.DONE,
                    progress = "完成",
                    result = result,
                    scoreId = scoreId,
                    message = message,
                )
            } else {
                it
            }
        })

    /**
     * R112：一本书全部页识别完并合成一份指法谱后，把这份整本的 id 挂到本书所有
     * 已完成页上（此前它们只是中间页，scoreId 为 null）；不会动正在运行/失败的页。
     */
    fun attachBookScore(originalId: String, scoreId: String): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.originalId == originalId && it.status == RecognitionJobStatus.DONE && it.scoreId == null) {
                it.copy(scoreId = scoreId, message = "已并入整本指法谱")
            } else {
                it
            }
        })

    fun fail(id: String, message: String, attempt: Int? = null): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.id == id && it.status == RecognitionJobStatus.RUNNING &&
                (attempt == null || it.attempt == attempt)
            ) {
                it.copy(
                    status = RecognitionJobStatus.FAILED,
                    progress = "失败",
                    message = message,
                    result = null,
                    scoreId = null,
                )
            } else {
                it
            }
        })

    fun cancel(id: String, attempt: Int? = null): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.id == id && it.status in setOf(RecognitionJobStatus.QUEUED, RecognitionJobStatus.RUNNING) &&
                (attempt == null || it.attempt == attempt)
            ) {
                it.copy(
                    status = RecognitionJobStatus.CANCELLED,
                    progress = "已取消",
                    message = "已取消",
                    result = null,
                    scoreId = null,
                )
            } else {
                it
            }
        })

    /** 失败/取消的页可以重排；原乐谱 id 与页码保持不变，重新跑识别。 */
    fun retry(id: String): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.id == id && it.status in setOf(RecognitionJobStatus.FAILED, RecognitionJobStatus.CANCELLED)) {
                it.copy(
                    status = RecognitionJobStatus.QUEUED,
                    progress = "排队中",
                    message = null,
                    result = null,
                    scoreId = null,
                    // 让旧尝试的收尾（cancel/fail/complete/progress）失效。
                    attempt = it.attempt + 1,
                )
            } else {
                it
            }
        })

    /**
     * R117：从本机偏好恢复时，把上次还记得的失败页原样放回「失败，可重试」，
     * 不让它被默默丢成普通排队项再自动重跑。只允许作用在刚入队的排队项上。
     */
    fun restoreFailed(id: String, message: String?): RecognitionQueue<T> =
        copy(jobs = jobs.map {
            if (it.id == id && it.status == RecognitionJobStatus.QUEUED) {
                it.copy(
                    status = RecognitionJobStatus.FAILED,
                    progress = "失败",
                    message = message?.takeIf { text -> text.isNotBlank() }
                        ?: "上次识别未成功，可点重试。",
                )
            } else {
                it
            }
        })

    /** 运行中的任务要先取消；其余状态可以直接移除。 */
    fun remove(id: String): RecognitionQueue<T> =
        copy(jobs = jobs.filterNot { it.id == id && it.status != RecognitionJobStatus.RUNNING })

    fun clearFinished(): RecognitionQueue<T> = copy(
        jobs = jobs.filter {
            it.status == RecognitionJobStatus.QUEUED || it.status == RecognitionJobStatus.RUNNING
        },
    )

    /**
     * R129：原谱被删除时，把只属于它的排队、在跑、已完成和失败页都从队列拿掉。
     * 已完成任务仍带着已删除的 originalId / 整本 scoreId，不能继续留在队列页里当入口；
     * 其它原谱与未归属任何原谱的临时识别任务不受影响。
     */
    fun withoutOriginal(originalId: String): RecognitionQueue<T> {
        if (originalId.isEmpty()) return this
        val remaining = jobs.filterNot { it.originalId == originalId }
        return if (remaining.size == jobs.size) this else copy(jobs = remaining)
    }
}

private val noteProgress = Regex("识别音符\\s+(\\d+)/(\\d+)")
private val localDetectorLineProgress = Regex("新识别：本地检测器读取第\\s+(\\d+)/(\\d+)\\s+行")

/**
 * 把识别阶段文字换算成粗略百分比。只用于不碍事的细条，不参与任何识别判断。
 * 新识别（S1 + 已验证本地检测器）与保留的历史 homr 文案都要能看出真实阶段。
 */
fun recognitionProgressPercent(progress: String): Int {
    noteProgress.find(progress)?.let { match ->
        val done = match.groupValues[1].toIntOrNull() ?: 0
        val total = match.groupValues[2].toIntOrNull() ?: 0
        if (total > 0) return (35 + 55.0 * done / total).toInt().coerceIn(35, 90)
    }
    localDetectorLineProgress.find(progress)?.let { match ->
        val done = match.groupValues[1].toIntOrNull() ?: 0
        val total = match.groupValues[2].toIntOrNull() ?: 0
        if (total > 0) return (20 + 70.0 * done / total).toInt().coerceIn(20, 94)
    }
    return when {
        progress.startsWith("解码") -> 3
        progress.startsWith("页面质量") -> 8
        progress.startsWith("新识别：校正、裁切、分行") -> 12
        progress.startsWith("新识别：本地检测器逐行读取") -> 20
        progress.startsWith("新识别完成") -> 94
        progress.startsWith("新识别") -> 10
        progress.startsWith("加载模型") -> 15
        progress.startsWith("预处理") -> 22
        progress.startsWith("分割") -> 30
        progress.startsWith("检测到") -> 35
        progress.startsWith("生成 MusicXML") -> 94
        progress.startsWith("乐理校验") -> 98
        progress.startsWith("准备") -> 1
        else -> 5
    }
}

/**
 * 隐藏验收入口 `--queue-demo` 用的固定样本：覆盖运行中、等待、已完成、失败四种
 * 用户可见状态。只用于模拟器截图与无障碍走查，不会从用户界面进入，也不写入曲库。
 */
internal fun recognitionQueuePreviewDemo(): RecognitionQueue<QueuedProofreading> {
    fun picked(name: String) = PickedRecognitionFile(name, ByteArray(0))
    return RecognitionQueue(
        jobs = listOf(
            RecognitionJob(
                id = "rq-preview-1",
                file = picked("拉格玛（扫描）.pdf"),
                pageIndex = 1,
                pageCount = 3,
                originalId = "orig-preview-1",
                status = RecognitionJobStatus.RUNNING,
                attempt = 1,
                progress = "识别音符 12/30",
            ),
            RecognitionJob(
                id = "rq-preview-2",
                file = picked("拉格玛（扫描）.pdf"),
                pageIndex = 2,
                pageCount = 3,
                originalId = "orig-preview-1",
                status = RecognitionJobStatus.QUEUED,
            ),
            RecognitionJob(
                id = "rq-preview-3",
                file = picked("小步舞曲.pdf"),
                pageIndex = 0,
                pageCount = 1,
                originalId = "orig-preview-2",
                status = RecognitionJobStatus.DONE,
                attempt = 1,
                progress = "完成",
                scoreId = "score-preview-3",
            ),
            RecognitionJob(
                id = "rq-preview-4",
                file = picked("练习曲照片.jpg"),
                pageIndex = 0,
                pageCount = 1,
                originalId = "orig-preview-3",
                status = RecognitionJobStatus.FAILED,
                attempt = 1,
                progress = "失败",
                message = "没有找到五线谱。请换一张更清楚的照片再试。",
            ),
        ),
        nextId = 10,
    )
}
