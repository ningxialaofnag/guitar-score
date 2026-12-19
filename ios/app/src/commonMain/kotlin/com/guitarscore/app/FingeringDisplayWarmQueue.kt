package com.guitarscore.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async

/**
 * R120：校对保存之后在后台更新整本 OMR 的只读展示快照。
 *
 * 保存本身不再等整本束搜索（硬书约十秒），但同一首谱若已经排着一个预热任务，
 * 下一次必须等它结束后再算。两次计算的输入摘要不同，后写的旧任务若抢在前面
 * 可能把新快照覆盖成已失效的版本；按曲串行、并把最新任务交给马上要打开这首谱的
 * 看谱页等待，就能既不等旧摘要，也不重复解一次整本。
 */
internal class FingeringDisplayWarmQueue {
    private val jobs = mutableMapOf<String, Deferred<Unit>>()

    /**
     * 把 [block] 排到同曲当前任务的后面。调用方在 App 组合作用域里调用；任务本身
     * 走 [Dispatchers.Default]，失败只结束这次预热，不让打开/保存流程失败。
     */
    fun enqueue(
        scope: CoroutineScope,
        scoreId: String,
        block: suspend () -> Unit,
    ): Deferred<Unit> {
        val previous = jobs[scoreId]
        val next = scope.async(Dispatchers.Default) {
            previous?.join()
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 后台预热失败不能让保存或下一次打开失败；读谱会回到现场计算。
            }
        }
        jobs[scoreId] = next
        return next
    }

    /**
     * 看谱页装载前等这首谱**当前**的后台预热。没有排队任务时立即返回；若预热失败，
     * 后面照常走 [ScoreDocumentBuilder.buildEditHost] 的现场计算与写缓存路径。
     */
    suspend fun awaitCurrent(scoreId: String) {
        jobs[scoreId]?.join()
    }
}
