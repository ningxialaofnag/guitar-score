package com.guitarscore.app

/** 只用于测试的、未压缩 ZIP 构造器；可精确构造 `.mxl` 的容器与坏路径。 */
internal fun zipStoredForTest(entries: List<Pair<String, ByteArray>>): ByteArray {
    val out = ArrayList<Byte>()
    fun u16(value: Int) {
        out += (value and 0xFF).toByte()
        out += ((value ushr 8) and 0xFF).toByte()
    }
    fun u32(value: Long) {
        out += (value and 0xFF).toByte()
        out += ((value ushr 8) and 0xFF).toByte()
        out += ((value ushr 16) and 0xFF).toByte()
        out += ((value ushr 24) and 0xFF).toByte()
    }
    data class Record(val name: ByteArray, val data: ByteArray, val crc: Long, val offset: Int)
    val records = ArrayList<Record>()
    for ((name, data) in entries) {
        val nameBytes = name.encodeToByteArray()
        val crc = mxlTestCrc32(data)
        records += Record(nameBytes, data, crc, out.size)
        u32(0x04034b50L)
        u16(20); u16(0); u16(0); u16(0); u16(0)
        u32(crc); u32(data.size.toLong()); u32(data.size.toLong())
        u16(nameBytes.size); u16(0)
        nameBytes.forEach { out += it }
        data.forEach { out += it }
    }
    val centralOffset = out.size
    for (record in records) {
        u32(0x02014b50L)
        u16(20); u16(20); u16(0); u16(0); u16(0); u16(0)
        u32(record.crc); u32(record.data.size.toLong()); u32(record.data.size.toLong())
        u16(record.name.size); u16(0); u16(0); u16(0); u16(0)
        u32(0); u32(record.offset.toLong())
        record.name.forEach { out += it }
    }
    val centralSize = out.size - centralOffset
    u32(0x06054b50L)
    u16(0); u16(0); u16(records.size); u16(records.size)
    u32(centralSize.toLong()); u32(centralOffset.toLong()); u16(0)
    return out.toByteArray()
}

private fun mxlTestCrc32(bytes: ByteArray): Long {
    var crc = -1
    for (byte in bytes) {
        var value = (crc xor (byte.toInt() and 0xFF)) and 0xFF
        repeat(8) {
            value = if ((value and 1) != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1
        }
        crc = (crc ushr 8) xor value
    }
    return (crc xor -1).toLong() and 0xFFFFFFFFL
}
