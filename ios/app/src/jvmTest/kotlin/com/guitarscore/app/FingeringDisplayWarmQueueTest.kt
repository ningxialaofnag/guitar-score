package com.guitarscore.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R120：保存后后台预热按曲串行，读者只等当前那一轮。 */
class FingeringDisplayWarmQueueTest {
    @Test
    fun waitingReaderAwaitsTheNewestWarmAfterTheEarlierOneFinishes() = runBlocking {
        val queue = FingeringDisplayWarmQueue()
        val releaseFirst = CompletableDeferred<Unit>()
        val firstStarted = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val events = Collections.synchronizedList(mutableListOf<String>())

        queue.enqueue(this, "book") {
            events += "first-start"
            firstStarted.complete(Unit)
            releaseFirst.await()
            events += "first-end"
        }
        withTimeout(5_000) { firstStarted.await() }
        queue.enqueue(this, "book") {
            events += "second"
            secondStarted.complete(Unit)
        }

        val waiter = async { queue.awaitCurrent("book") }
        assertFalse(secondStarted.isCompleted, "第二次预热必须等第一次结束，避免旧快照后写覆盖")
        releaseFirst.complete(Unit)
        withTimeout(5_000) { waiter.await() }

        assertTrue(secondStarted.isCompleted)
        assertEquals(listOf("first-start", "first-end", "second"), events.toList())
    }

    @Test
    fun failedWarmDoesNotBlockTheNextOneAndMissingJobReturnsImmediately() = runBlocking {
        val queue = FingeringDisplayWarmQueue()
        withTimeout(1_000) { queue.awaitCurrent("nothing") }
        queue.enqueue(this, "book") { error("solver failed") }.join()

        var nextRan = false
        queue.enqueue(this, "book") { nextRan = true }.join()
        assertTrue(nextRan, "失败只结束这一轮预热，不能把队列永久卡住")
    }

    @Test
    fun lateWarmCannotWriteCacheBackAfterTheScoreWasDeleted() {
        val store = CacheGuardStore()
        store.files["book"] = byteArrayOf(1)
        val library = UserLibrary(store)
        val handle = library.fingeringCacheHandle("book")
        assertTrue(handle.write(byteArrayOf(7)))
        assertTrue(library.delete("book"))
        assertFalse(handle.write(byteArrayOf(8)), "删谱后后台预热不得把派生缓存写回")
        assertEquals(null, store.cache["book"], "删谱时已清掉的派生缓存不能被迟到的预热写回")
        assertFalse(store.cache.containsKey("other"))
    }
}

private class CacheGuardStore : UserScoreStore {
    val files = mutableMapOf<String, ByteArray>()
    val cache = mutableMapOf<String, ByteArray>()
    override fun list(): List<String> = files.keys.toList()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean {
        files[id] = bytes.copyOf()
        return true
    }
    override fun delete(id: String): Boolean {
        files.remove(id)
        cache.remove(id)
        return true
    }
    override fun readFingeringDisplayCache(id: String): ByteArray? = cache[id]
    override fun writeFingeringDisplayCache(id: String, bytes: ByteArray): Boolean {
        cache[id] = bytes.copyOf()
        return true
    }
    override fun deleteFingeringDisplayCache(id: String) {
        cache.remove(id)
    }
}
