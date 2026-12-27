package com.guitarscore.app.annotation

/**
 * 批注文件编解码（纯 Kotlin，平台无关）。
 *
 * 存的是一个独立的小文件，不写回 MusicXML：批注是用户数据，原谱是只读真相（ADR-006
 * 把「原始 MusicXML 即单曲文件」限定在曲库里；批注另存 `Annotations/<score_id>.msa`，
 * 互不污染）。格式是行文本，便于 `cat` 检查与坏文件容错：
 *
 * ```
 * MSA1
 * score <score_id>
 * stroke <id> <pageIndex> <systemIndex> <glyphId> <glyphKind> <eventIndex|-1> <argb> <widthLogical> <pointCount>
 * p <dx> <dy>
 * ...
 * endstroke
 * ```
 *
 * 所有坐标是「锚点字形左上角 + 相对偏移（逻辑像素）」，没有屏幕坐标字段——
 * 结构上就存不下屏幕绝对坐标。解析失败返回 null（调用方按「没有批注」处理，不崩）。
 */
object AnnotationCodec {

    const val HEADER = "MSA1"
    private const val END_STROKE = "endstroke"

    fun encode(doc: AnnotationDocument): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        sb.append("score ").append(doc.scoreId).append('\n')
        for (stroke in doc.strokes) {
            val a = stroke.anchor
            sb.append("stroke ")
                .append(stroke.id).append(' ')
                .append(a.pageIndex).append(' ')
                .append(a.systemIndex).append(' ')
                .append(a.glyphId).append(' ')
                .append(a.glyphKind).append(' ')
                .append(a.glyphEventIndex ?: -1).append(' ')
                .append(stroke.colorArgb).append(' ')
                .append(stroke.widthLogical).append(' ')
                .append(stroke.points.size).append('\n')
            for (point in stroke.points) {
                sb.append("p ").append(point.dx).append(' ').append(point.dy).append('\n')
            }
            sb.append(END_STROKE).append('\n')
        }
        return sb.toString()
    }

    /** 解析失败/版本未知/字段缺失/点数不符都返回 null（不抛异常）。 */
    fun decode(text: String): AnnotationDocument? {
        val lines = text.split('\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty() || lines[0] != HEADER) return null
        if (lines.size < 2) return null
        val scoreParts = lines[1].split(' ')
        if (scoreParts.size != 2 || scoreParts[0] != "score" || scoreParts[1].isEmpty()) return null
        val scoreId = scoreParts[1]

        val strokes = ArrayList<AnnotationStroke>()
        var i = 2
        while (i < lines.size) {
            val parts = lines[i].split(' ')
            if (parts.size != 10 || parts[0] != "stroke") return null
            val id = parts[1].toLongOrNull() ?: return null
            val page = parts[2].toIntOrNull() ?: return null
            val system = parts[3].toIntOrNull() ?: return null
            val glyphId = parts[4]
            val glyphKind = parts[5]
            val eventRaw = parts[6].toIntOrNull() ?: return null
            val eventIndex = if (eventRaw < 0) null else eventRaw
            val argb = parts[7].toLongOrNull() ?: return null
            val width = parts[8].toDoubleOrNull() ?: return null
            val pointCount = parts[9].toIntOrNull() ?: return null
            if (pointCount < 0) return null
            if (glyphId.isEmpty() || glyphKind.isEmpty()) return null
            if (!width.isFinite() || width <= 0.0) return null

            val points = ArrayList<AnnotationOffset>(pointCount)
            i += 1
            repeat(pointCount) {
                if (i >= lines.size) return null
                val pointParts = lines[i].split(' ')
                if (pointParts.size != 3 || pointParts[0] != "p") return null
                val dx = pointParts[1].toDoubleOrNull() ?: return null
                val dy = pointParts[2].toDoubleOrNull() ?: return null
                if (!dx.isFinite() || !dy.isFinite()) return null
                points.add(AnnotationOffset(dx, dy))
                i += 1
            }
            if (i >= lines.size || lines[i] != END_STROKE) return null
            i += 1
            strokes.add(
                AnnotationStroke(
                    id = id,
                    anchor = AnnotationAnchor(
                        pageIndex = page,
                        systemIndex = system,
                        glyphId = glyphId,
                        glyphKind = glyphKind,
                        glyphEventIndex = eventIndex,
                    ),
                    points = points,
                    colorArgb = argb,
                    widthLogical = width,
                ),
            )
        }
        return AnnotationDocument(scoreId = scoreId, strokes = strokes)
    }
}
