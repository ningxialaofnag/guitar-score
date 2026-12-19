package com.guitarscore.core.fingering

/**
 * R127：束搜索的热路径按 [HandShape.physicalKey] 缓存由手型派生的值。
 *
 * 旧路径用 `HashMap<String, …>`，每次取缓存都要对物理签名字符串做哈希并比较内容；
 * JFR 里 String.hashCode / HashMap.getNode / String.equals 占了求解器约八分之一的
 * 执行采样。手型枚举本来就已经算出一个 6×8 位的物理键：每个字符串 0=没有落位、
 * 1=空弦、大于 1=品与手指。这里用开放寻址把它直接作为键，不再分配 String 键、
 * 不再装箱 Long，也不改变缓存口径。[V] 非空时用 null 表示未命中。
 */
internal class ShapeValueCache<V : Any>(initialCapacity: Int = 64) {
    private var keys: LongArray
    private var values: Array<Any?>
    private var mask: Int = 0
    private var threshold: Int = 0
    private var size: Int = 0

    init {
        var capacity = 16
        while (capacity < initialCapacity) capacity = capacity shl 1
        keys = LongArray(capacity) { EMPTY_KEY }
        values = arrayOfNulls(capacity)
        mask = capacity - 1
        threshold = capacity shr 1
    }

    @Suppress("UNCHECKED_CAST")
    fun get(key: Long): V? {
        var slot = slot(key)
        while (true) {
            val stored = keys[slot]
            if (stored == EMPTY_KEY) return null
            if (stored == key) return values[slot] as V
            slot = (slot + 1) and mask
        }
    }

    fun put(key: Long, value: V) {
        if (size + 1 > threshold) grow()
        var slot = slot(key)
        while (true) {
            val stored = keys[slot]
            if (stored == EMPTY_KEY) {
                keys[slot] = key
                values[slot] = value
                size += 1
                return
            }
            if (stored == key) {
                values[slot] = value
                return
            }
            slot = (slot + 1) and mask
        }
    }

    fun clear() {
        keys = LongArray(keys.size) { EMPTY_KEY }
        values = arrayOfNulls(keys.size)
        size = 0
    }

    private fun grow() {
        val oldKeys = keys
        val oldValues = values
        val capacity = oldKeys.size shl 1
        keys = LongArray(capacity) { EMPTY_KEY }
        values = arrayOfNulls(capacity)
        mask = capacity - 1
        threshold = capacity shr 1
        size = 0
        for (index in oldKeys.indices) {
            val key = oldKeys[index]
            if (key == EMPTY_KEY) continue
            @Suppress("UNCHECKED_CAST")
            put(key, oldValues[index] as V)
        }
    }

    private fun slot(key: Long): Int {
        // 同一物理键的分布足够散；再用一次 64 位混合，避免高弦位键的低位聚集。
        var mixed = key
        mixed = mixed xor (mixed ushr 33)
        mixed *= -49064778989728563L
        mixed = mixed xor (mixed ushr 33)
        return mixed.toInt() and mask
    }

    private companion object {
        /** 物理键最多占 48 位，最高位不可能置一；这只用于空槽。 */
        const val EMPTY_KEY: Long = Long.MIN_VALUE
    }
}
