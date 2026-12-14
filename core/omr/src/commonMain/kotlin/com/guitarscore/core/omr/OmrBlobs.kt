package com.guitarscore.core.omr

/** unet_big 输出通道语义（oemer `constant_min.py` 的三类 + 背景）。 */
object OmrUnetChannel {
    const val BACKGROUND = 0
    const val STAFFLINE = 1
    const val SYMBOL = 2
}

/** seg_net 输出通道语义（oemer `constant_min.py` 的四类）。 */
object OmrSegChannel {
    const val BACKGROUND = 0
    const val STEM_REST_BARLINE = 1
    const val NOTEHEAD = 2
    const val CLEF_KEY_ACCIDENTAL = 3
}

/**
 * 类别图上一个 8 邻接连通域。
 *
 * [rect] 是包围盒（右下开区间、缩放后页面像素坐标），[area] 是域内像素数，
 * [centroidX]/[centroidY] 是像素质心；[meanProbability] 是域内各像素「所属通道概率」
 * 的平均值，[peakProbability] 是其中最大值。后处理（谱线/符头/符号）先用它做候选，
 * 再按尺寸、形状与相对谱线位置做精分类；本类型不做任何语义判断。
 */
data class OmrBlob(
    /** 提取结果内的稳定编号（过滤后按行优先扫描顺序从 0 开始）。 */
    val id: Int,
    val channel: Int,
    val rect: PixelRect,
    val area: Int,
    val centroidX: Double,
    val centroidY: Double,
    val meanProbability: Double,
    val peakProbability: Float,
    /**
     * 包围盒内被本域像素完全围住、与包围盒外部不连通的非本域像素数（即空心符头的中空部分）。
     * 只有包围盒不超过 [OmrShapeExtractor.MAX_HOLE_BBOX_PIXELS] 时计算，否则保守记为 0。
     */
    val enclosedHoleArea: Int = 0,
) {
    val width: Int get() = rect.width
    val height: Int get() = rect.height

    /** 域像素占包围盒面积的比例（用于区分实心符头/空心符头、细长符干等形状特征）。 */
    val fillRatio: Double get() = area.toDouble() / rect.area.toDouble()
}

/** unet_big 三个通道的后处理候选。 */
data class UnetShapes(
    val staffLines: List<OmrBlob>,
    val symbols: List<OmrBlob>,
)

/** seg_net 三个非背景通道的后处理候选。 */
data class SegShapes(
    val stemsRestsBarlines: List<OmrBlob>,
    val noteheads: List<OmrBlob>,
    val clefsKeysAccidentals: List<OmrBlob>,
)

/**
 * 从 [OmrClassMap] 提取 8 邻接连通域（T-0507 后处理第一批）。
 *
 * 这是「谱线/音符/符号提取」的公共底座：模型只给逐像素类别，后续要先把同类的相邻像素
 * 聚成连通域，才能得到 bbox、面积、质心、置信度这些符号级事实。这里刻意只做几何提取，
 * 不做任何语义分类（实心/空心、谱号/休止符、符干/小节线等留给后续分类器）。
 *
 * - 连通性固定 8 邻接：斜着的符头碎片、扫倾斜的谱线不会被拆成两个域；
 * - 过滤只发生在完整 BFS 之后，不会因为过滤掉的小域把大域切碎；
 * - 结果按行优先扫描顺序（先遇到的最上行、最左像素）编号，过滤后重新从 0 编号。
 * - 时间复杂度 O(宽×高)，额外内存 O(宽×高)（visited + 队列）；1612×2280 页约 22 MB。
 */
class OmrShapeExtractor(
    /** 小于该像素数的连通域丢弃（噪点过滤）。默认 1 表示不过滤。 */
    val minArea: Int = 1,
    /** 域内平均类别概率低于该值的丢弃；默认 0.0 表示不过滤。 */
    val minMeanProbability: Double = 0.0,
) {
    init {
        require(minArea >= 1) { "minArea 至少为 1：$minArea" }
        require(minMeanProbability >= 0.0 && minMeanProbability <= 1.0) {
            "minMeanProbability 须在 [0, 1]：$minMeanProbability"
        }
    }

    /** 提取类别 [channel] 的全部连通域；[channel] 必须落在类别图的通道范围内。 */
    fun extractBlobs(classMap: OmrClassMap, channel: Int): List<OmrBlob> {
        require(channel in 0 until classMap.channels) { "通道越界：$channel / ${classMap.channels}" }
        val width = classMap.width
        val height = classMap.height
        val total = width * height
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val result = ArrayList<OmrBlob>()

        for (start in 0 until total) {
            if (visited[start] || classMap.classIdAtIndex(start) != channel) continue
            var head = 0
            var tail = 1
            queue[0] = start
            visited[start] = true
            var area = 0
            var minX = width
            var maxX = -1
            var minY = height
            var maxY = -1
            var sumX = 0.0
            var sumY = 0.0
            var sumProbability = 0.0
            var peakProbability = 0f

            while (head < tail) {
                val pixel = queue[head++]
                val y = pixel / width
                val x = pixel - y * width
                area++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                sumX += x
                sumY += y
                val probability = classMap.probabilityAtIndex(pixel, channel)
                sumProbability += probability
                if (probability > peakProbability) peakProbability = probability

                val y0 = if (y > 0) y - 1 else 0
                val y1 = if (y + 1 < height) y + 1 else height - 1
                val x0 = if (x > 0) x - 1 else 0
                val x1 = if (x + 1 < width) x + 1 else width - 1
                for (ny in y0..y1) {
                    val row = ny * width
                    for (nx in x0..x1) {
                        val neighbor = row + nx
                        if (!visited[neighbor] && classMap.classIdAtIndex(neighbor) == channel) {
                            visited[neighbor] = true
                            queue[tail++] = neighbor
                        }
                    }
                }
            }

            val meanProbability = sumProbability / area
            if (area < minArea || meanProbability < minMeanProbability) continue
            val rect = PixelRect(minX, minY, maxX + 1, maxY + 1)
            val holeArea = if (rect.area <= MAX_HOLE_BBOX_PIXELS) {
                enclosedHoleArea(rect, queue, tail, width)
            } else {
                0
            }
            result += OmrBlob(
                id = result.size,
                channel = channel,
                rect = rect,
                area = area,
                centroidX = sumX / area,
                centroidY = sumY / area,
                meanProbability = meanProbability,
                peakProbability = peakProbability,
                enclosedHoleArea = holeArea,
            )
        }
        return result
    }

    /** 按 oemer unet_big 的通道语义提取：谱线候选 + 符号候选。类别图必须是 3 通道。 */
    fun extractUnet(classMap: OmrClassMap): UnetShapes {
        require(classMap.channels == 3) { "unet_big 类别图应为 3 通道，实际 ${classMap.channels}" }
        return UnetShapes(
            staffLines = extractBlobs(classMap, OmrUnetChannel.STAFFLINE),
            symbols = extractBlobs(classMap, OmrUnetChannel.SYMBOL),
        )
    }

    /** 按 oemer seg_net 的通道语义提取：符干/休止/小节线、符头、谱号/调号/变音记号。4 通道。 */
    fun extractSeg(classMap: OmrClassMap): SegShapes {
        require(classMap.channels == 4) { "seg_net 类别图应为 4 通道，实际 ${classMap.channels}" }
        return SegShapes(
            stemsRestsBarlines = extractBlobs(classMap, OmrSegChannel.STEM_REST_BARLINE),
            noteheads = extractBlobs(classMap, OmrSegChannel.NOTEHEAD),
            clefsKeysAccidentals = extractBlobs(classMap, OmrSegChannel.CLEF_KEY_ACCIDENTAL),
        )
    }

    /**
     * 统计 [bbox] 内被本域围住的空格数：从包围盒四条边泛洪所有与外部连通的空格，
     * 剩下未被外部触达的非本域像素就是「洞」。这是空心/实心符头判定的关键信号——
     * 实心符头没有洞，空心符头的中空部分（背景或穿过其中的谱线像素）会被完整围住。
     *
     * 只需要本域的像素下标（[pixels] 的前 [pixelCount] 项，来自刚刚完成的 BFS 队列）。
     * 复杂度 O(包围盒面积)，因此只对小包围盒（≤ [MAX_HOLE_BBOX_PIXELS]）调用。
     */
    internal fun enclosedHoleArea(
        bbox: PixelRect,
        pixels: IntArray,
        pixelCount: Int,
        pageWidth: Int,
    ): Int {
        val w = bbox.width
        val h = bbox.height
        val area = w * h
        val blobMask = BooleanArray(area)
        for (i in 0 until pixelCount) {
            val pixel = pixels[i]
            val x = pixel % pageWidth - bbox.left
            val y = pixel / pageWidth - bbox.top
            blobMask[y * w + x] = true
        }
        val outside = BooleanArray(area)
        val queue = IntArray(area)
        var head = 0
        var tail = 0
        fun push(cell: Int) {
            if (!blobMask[cell] && !outside[cell]) {
                outside[cell] = true
                queue[tail++] = cell
            }
        }
        for (x in 0 until w) {
            push(x)
            push((h - 1) * w + x)
        }
        for (y in 0 until h) {
            push(y * w)
            push(y * w + w - 1)
        }
        while (head < tail) {
            val cell = queue[head++]
            val x = cell % w
            val y = cell / w
            if (x > 0) push(cell - 1)
            if (x + 1 < w) push(cell + 1)
            if (y > 0) push(cell - w)
            if (y + 1 < h) push(cell + w)
        }
        var hole = 0
        for (i in 0 until area) {
            if (!blobMask[i] && !outside[i]) hole++
        }
        return hole
    }

    companion object {
        /** 只在包围盒不超过该像素数时做洞检测（空心/实心符头的包围盒通常远小于此值）。 */
        const val MAX_HOLE_BBOX_PIXELS: Long = 262_144L
    }
}
