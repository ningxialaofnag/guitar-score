package com.guitarscore.core.recognition.preprocess

/**
 * 纯 KMP 的 8-bit 灰度无损 PNG 编码器。
 * 用固定 zlib stored blocks（不压缩但完全合法的 DEFLATE），确定性字节：
 * 相同像素 => 相同 PNG => 相同 SHA-256，使 common 核心自己能实现裁图哈希契约。
 * 后续宿主可用更强压缩重新编码，但必须同步重算 manifest 的 crop_sha256。
 */
object GrayPng {
    private val SIGNATURE = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)

    fun encode(page: GrayPage): ByteArray {
        val raw = ByteArray((page.width + 1) * page.height)
        var ri = 0
        val rowBytes = page.width
        for (y in 0 until page.height) {
            raw[ri++] = 0 // PNG filter: None
            page.pixels.copyInto(raw, ri, y * rowBytes, (y + 1) * rowBytes)
            ri += rowBytes
        }
        val zlib = zlibStored(raw)
        val ihdr = ByteArray(13)
        putInt(ihdr, 0, page.width)
        putInt(ihdr, 4, page.height)
        ihdr[8] = 8
        ihdr[9] = 0
        ihdr[10] = 0
        ihdr[11] = 0
        ihdr[12] = 0
        val total = SIGNATURE.size + (12 + ihdr.size) + (12 + zlib.size) + 12
        val out = ByteArray(total)
        SIGNATURE.copyInto(out, 0)
        var p = SIGNATURE.size
        p = writeChunk(out, p, "IHDR", ihdr)
        p = writeChunk(out, p, "IDAT", zlib)
        p = writeChunk(out, p, "IEND", ByteArray(0))
        check(p == total)
        return out
    }

    private fun zlibStored(raw: ByteArray): ByteArray {
        var blocks = raw.size / 65535
        if (raw.size % 65535 != 0) blocks++
        if (blocks == 0) blocks = 1
        val out = ByteArray(2 + raw.size + blocks * 5 + 4)
        out[0] = 0x78
        out[1] = 0x01
        var p = 2
        var off = 0
        do {
            val remaining = raw.size - off
            val len = minOf(65535, remaining)
            val last = off + len >= raw.size
            out[p++] = if (last) 1 else 0
            out[p++] = (len and 255).toByte()
            out[p++] = ((len ushr 8) and 255).toByte()
            val n = len.inv() and 0xffff
            out[p++] = (n and 255).toByte()
            out[p++] = ((n ushr 8) and 255).toByte()
            if (len > 0) raw.copyInto(out, p, off, off + len)
            p += len
            off += len
        } while (off < raw.size)
        var a = 1L
        var b = 0L
        for (byte in raw) {
            a = (a + (byte.toInt() and 255)) % 65521L
            b = (b + a) % 65521L
        }
        val adler = ((b shl 16) or a).toInt()
        putInt(out, p, adler)
        return out
    }

    private fun writeChunk(out: ByteArray, start: Int, type: String, data: ByteArray): Int {
        var p = start
        putInt(out, p, data.size)
        p += 4
        val typeBytes = type.encodeToByteArray()
        typeBytes.copyInto(out, p)
        p += 4
        data.copyInto(out, p)
        p += data.size
        var crc = -1
        for (i in 0 until 4) crc = crcByte(crc, typeBytes[i].toInt())
        for (byte in data) crc = crcByte(crc, byte.toInt())
        putInt(out, p, crc.inv())
        return p + 4
    }

    private var CRC_TABLE: IntArray = IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) 0xedb88320.toInt() xor (c ushr 1) else c ushr 1 }
        c
    }

    private fun crcByte(crc: Int, byte: Int): Int =
        CRC_TABLE[(crc xor byte) and 255] xor (crc ushr 8)

    private fun putInt(out: ByteArray, at: Int, v: Int) {
        out[at] = (v ushr 24).toByte()
        out[at + 1] = (v ushr 16).toByte()
        out[at + 2] = (v ushr 8).toByte()
        out[at + 3] = v.toByte()
    }
}
