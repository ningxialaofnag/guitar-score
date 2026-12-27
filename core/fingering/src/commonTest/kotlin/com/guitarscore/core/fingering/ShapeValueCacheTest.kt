package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R127：束搜索手型缓存的物理键哈希表。 */
class ShapeValueCacheTest {

    @Test
    fun growsFromAnEmptyCacheAndKeepsEveryDistinctKey() {
        val cache = ShapeValueCache<Int>()
        for (key in 0L until 500L) {
            assertNull(cache.get(key * 1000003L + 7L))
            cache.put(key * 1000003L + 7L, key.toInt())
        }
        for (key in 0L until 500L) {
            assertEquals(key.toInt(), cache.get(key * 1000003L + 7L))
        }
        cache.put(42L, 99)
        assertEquals(99, cache.get(42L))
    }

    @Test
    fun clearDropsAllValuesAndAllowsReuse() {
        val cache = ShapeValueCache<String>()
        cache.put(1L, "one")
        val maxPhysicalKey = (1L shl 48) - 1L
        cache.put(maxPhysicalKey, "max")
        cache.clear()
        assertNull(cache.get(1L))
        assertNull(cache.get(maxPhysicalKey))
        cache.put(2L, "two")
        assertEquals("two", cache.get(2L))
    }
}
