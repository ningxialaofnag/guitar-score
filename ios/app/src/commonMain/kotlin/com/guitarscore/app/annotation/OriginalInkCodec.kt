package com.guitarscore.app.annotation

/**
 * R88：原谱批注文件（`GOI1` 文本）的纯 Kotlin 编解码。
 *
 * ```
 * GOI1
 * original <原谱 id>
 * stroke <id> <pageIndex> <argb> <widthFraction> <pointCount>
 * p <xNorm> <yNorm>
 * ...
 * endstroke
 * ```
 *
 * 坐标都是页面相对值（0..1），没有任何屏幕像素。文件损坏、版本不认识、
 * 点数不符或坐标越界都返回 null，由查看器按「还没有批注」处理，不崩。
 */
object OriginalInkCodec {
    const val HEADER = "GOI1"
    private const val END_STROKE = "endstroke"
    private const val MAX_POINTS_PER_STROKE = 50_000

    fun encode(doc: OriginalInkDocument): String = buildString {
        append(HEADER).append('\n')
        append("original ").append(doc.originalId).append('\n')
        for (stroke in doc.strokes) {
            append("stroke ")
                .append(stroke.id).append(' ')
                .append(stroke.pageIndex).append(' ')
                .append(stroke.colorArgb).append(' ')
                .append(stroke.widthFraction).append(' ')
                .append(stroke.points.size).append('\n')
            for (point in stroke.points) {
                append("p ").append(point.x).append(' ').append(point.y).append('\n')
            }
            append(END_STROKE).append('\n')
        }
    }

    fun decode(text: String): OriginalInkDocument? {
        val lines = text.split('\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2 || lines[0] != HEADER) return null
        val originalParts = lines[1].split(' ')
        if (originalParts.size != 2 || originalParts[0] != "original" || originalParts[1].isEmpty()) {
            return null
        }
        val originalId = originalParts[1]
        val strokes = ArrayList<OriginalInkStroke>()
        var i = 2
        while (i < lines.size) {
            val parts = lines[i].split(' ')
            if (parts.size != 6 || parts[0] != "stroke") return null
            val id = parts[1].toLongOrNull() ?: return null
            val page = parts[2].toIntOrNull() ?: return null
            val argb = parts[3].toLongOrNull() ?: return null
            val widthFraction = parts[4].toDoubleOrNull() ?: return null
            val pointCount = parts[5].toIntOrNull() ?: return null
            if (page < 0 || !widthFraction.isFinite() || widthFraction <= 0.0 || widthFraction > 1.0) {
                return null
            }
            if (pointCount !in 1..MAX_POINTS_PER_STROKE) return null
            if (strokes.any { it.id == id }) return null
            i += 1
            val points = ArrayList<NormalizedInkPoint>(pointCount)
            repeat(pointCount) {
                if (i >= lines.size) return null
                val pointParts = lines[i].split(' ')
                if (pointParts.size != 3 || pointParts[0] != "p") return null
                val x = pointParts[1].toDoubleOrNull() ?: return null
                val y = pointParts[2].toDoubleOrNull() ?: return null
                if (!x.isFinite() || !y.isFinite() || x !in 0.0..1.0 || y !in 0.0..1.0) return null
                points.add(NormalizedInkPoint(x, y))
                i += 1
            }
            if (i >= lines.size || lines[i] != END_STROKE) return null
            i += 1
            strokes.add(
                OriginalInkStroke(
                    id = id,
                    pageIndex = page,
                    points = points,
                    colorArgb = argb,
                    widthFraction = widthFraction,
                ),
            )
        }
        return OriginalInkDocument(originalId, strokes)
    }
}
