package com.guitarscore.tools.scorelint

import java.util.Locale

/**
 * 终端表格：等宽对齐 + 中文宽字符宽度 + 合计行。
 *
 * 为什么自己画：任务卡禁止第三方依赖，而 `String.padEnd` 按 UTF-16 长度算，
 * 中文（东亚宽字符）会占两个终端列，直接用会歪。这里先把每个字符串的**显示宽度**
 * 算出来再补空格，CJK/全角标点才对齐。
 */
internal enum class Align { LEFT, RIGHT }

internal class Column(val title: String, val align: Align = Align.LEFT)

/** 单字符终端显示宽度：东亚宽/全角记 2，其余记 1（组合符记 0，够用即可）。 */
internal fun charWidth(codePoint: Int): Int = when {
    codePoint == 0 -> 0
    // 组合用记号、零宽连接符
    codePoint in 0x0300..0x036F || codePoint == 0x200B || codePoint == 0x200D -> 0
    // 东亚宽字符（CJK 统一表意、假名、谚文、全角形式、CJK 标点等）
    codePoint in 0x1100..0x115F ||
        codePoint in 0x2E80..0x303E ||
        codePoint in 0x3041..0x33FF ||
        codePoint in 0x3400..0x4DBF ||
        codePoint in 0x4E00..0x9FFF ||
        codePoint in 0xA000..0xA4CF ||
        codePoint in 0xAC00..0xD7A3 ||
        codePoint in 0xF900..0xFAFF ||
        codePoint in 0xFE10..0xFE19 ||
        codePoint in 0xFE30..0xFE6F ||
        codePoint in 0xFF00..0xFF60 ||
        codePoint in 0xFFE0..0xFFE6 ||
        codePoint in 0x1F300..0x1F64F ||
        codePoint in 0x1F900..0x1F9FF ||
        codePoint in 0x20000..0x3FFFD -> 2
    else -> 1
}

internal fun displayWidth(text: String): Int {
    var width = 0
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        width += charWidth(codePoint)
        index += Character.charCount(codePoint)
    }
    return width
}

/** 按显示宽度截断（末尾加 …）；不用于表格主数据，只用于过长的说明列。 */
internal fun truncateToWidth(text: String, maxWidth: Int): String {
    if (displayWidth(text) <= maxWidth) return text
    val builder = StringBuilder()
    var width = 0
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        val w = charWidth(codePoint)
        if (width + w > maxWidth - 1) break
        builder.appendCodePoint(codePoint)
        width += w
        index += Character.charCount(codePoint)
    }
    return builder.append('…').toString()
}

private fun pad(text: String, width: Int, align: Align): String {
    val padding = (width - displayWidth(text)).coerceAtLeast(0)
    return if (align == Align.RIGHT) " ".repeat(padding) + text else text + " ".repeat(padding)
}

/**
 * 画一张带合计行的表。
 *
 * @param columns 列定义（标题 + 对齐）。
 * @param rows 数据行；每行长度必须与 [columns] 一致。
 * @param totalRow 合计行，可为 null；与数据行之间加一条分隔线。
 * @param indent 顶层缩进（便于嵌在报告里）。
 */
internal fun renderTable(
    columns: List<Column>,
    rows: List<List<String>>,
    totalRow: List<String>? = null,
    indent: String = "",
): String {
    require(rows.all { it.size == columns.size }) { "表格行列数与表头不一致" }
    require(totalRow == null || totalRow.size == columns.size) { "合计行列数与表头不一致" }

    val widths = IntArray(columns.size) { index ->
        var width = displayWidth(columns[index].title)
        rows.forEach { row -> width = maxOf(width, displayWidth(row[index])) }
        totalRow?.let { width = maxOf(width, displayWidth(it[index])) }
        width
    }

    val builder = StringBuilder()
    fun line(left: String, middle: String, right: String) {
        builder.append(indent)
        columns.indices.forEach { index ->
            if (index == 0) builder.append(left) else builder.append(middle)
            builder.append("─".repeat(widths[index] + 2))
        }
        builder.append(right).append('\n')
    }
    fun row(cells: List<String>) {
        builder.append(indent)
        columns.indices.forEach { index ->
            builder.append(if (index == 0) "│ " else " │ ")
            builder.append(pad(cells[index], widths[index], columns[index].align))
            if (index == columns.size - 1) builder.append(" │")
        }
        builder.append('\n')
    }

    line("┌", "┬", "┐")
    row(columns.map { it.title })
    line("├", "┼", "┤")
    rows.forEach { row(it) }
    if (totalRow != null) {
        line("├", "┼", "┤")
        row(totalRow)
    }
    line("└", "┴", "┘")
    return builder.toString()
}

/** 毫秒格式化：统一 2 位小数、小数点固定 `.`（不随 locale 变逗号）。 */
internal fun Double.ms(): String = String.format(Locale.US, "%.2f", this)

/** 代价格式化：3 位小数。 */
internal fun Double.cost(): String = String.format(Locale.US, "%.3f", this)

/** 百分比：输入为 0..1 的比例。 */
internal fun ratio(numerator: Int, denominator: Int): Double =
    if (denominator <= 0) 0.0 else numerator.toDouble() / denominator

internal fun Double.percent(): String = String.format(Locale.US, "%.1f%%", this * 100.0)

/** 中位数；空列表返回 0。 */
internal fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
}
