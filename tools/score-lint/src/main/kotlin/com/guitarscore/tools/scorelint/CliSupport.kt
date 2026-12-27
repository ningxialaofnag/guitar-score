package com.guitarscore.tools.scorelint

import java.io.File
import java.io.IOException

/** 解析命令行里的输入文件；不存在就是输入错误（退出码 2）。 */
internal fun inputFile(argument: String): File {
    val file = Cli.resolvePath(argument)
    if (!file.isFile) throw InputError("文件不存在：${file.path}")
    return file
}

/**
 * 打印一行「标签 + 值」。标签统一 2 个汉字（4 个终端列），所以直接两空格分隔就能对齐；
 * 超过 2 个汉字的标签自己带好空格。
 */
internal fun printField(label: String, value: String) {
    println("  $label  $value")
}

internal fun printHeadline(title: String) {
    println()
    println(title)
    println("─".repeat(displayWidth(title).coerceAtMost(78)))
}

/** 写文件；失败是输入/环境错误（例如目录不存在、无写权限）。 */
internal fun writeFileOrFail(file: File, bytes: ByteArray) {
    try {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    } catch (e: IOException) {
        throw InputError("写不了文件 ${file.path}：${e.message}", e)
    }
}

/** 统计休止与纯延音终点，用于 solve/check 的概览行。 */
internal class EventStats(loaded: LoadedScore) {
    val total: Int = loaded.totalEvents
    val sounding: Int = loaded.soundingEvents.size
    val rests: Int = loaded.timeline.events.count { it.is_rest }
    val pureTieStops: Int = loaded.timeline.events.count { !it.is_rest && it.isPureTieStop() }
}
