package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 五线谱上手写的「圈号指法」（①–④，左手手指 1–4）候选（T-0507 指法标记识别）。
 *
 * 坐标与 [OmrPageRecognizer.recognize] 里 `modelPage` / [PageLayout] 一致（整页像素，非归一化）。
 * [noteIndex] 指向同一份 [OmrPageReading.notes] 的下标（按 x 距离最近且同系统的音符），
 * 未匹配到音符时为 null；它只是**候选**，最终用哪根弦/哪个品仍由指法算法决定。
 *
 * 只识别「圆圈包住数字 1–4」这一种写法；不识别无圈数字、左手 0/5–9、右手 p/i/m/a 字母。
 * 识别是纯图像启发式（连通域 + 圆环空心 + 内嵌数字模板），不依赖 oemer 模型，因此
 * 不改变现有 4 类符号分类的输出。
 */
data class OmrFingering(
    /** 左手手指：1=食指，2=中指，3=无名指，4=小指。 */
    val finger: Int,
    val centerX: Double,
    val centerY: Double,
    /** 圆圈外接半径（像素）。 */
    val radius: Double,
    /** 内嵌数字与模板的软 IoU，0..1；越高越像。 */
    val confidence: Double,
    /** 圆环包围盒（页面像素）。 */
    val bbox: PixelRect,
    val systemIndex: Int? = null,
    val noteIndex: Int? = null,
)

/** 圈号指法识别参数；默认值按 300 dpi 五线谱线距约 10–20 px 标定。 */
data class OmrFingeringConfig(
    val minDiameterPx: Int = 8,
    val maxDiameterPx: Int = 160,
    /** 参与环分析的连通域包围盒最大边长；更大的直接跳过（谱线、段落涂黑等）。 */
    val maxBboxSide: Int = 160,
    val minAspect: Double = 0.72,
    val maxAspect: Double = 1.38,
    val minRingFill: Double = 0.18,
    val maxRingFill: Double = 0.72,
    /** 空心面积至少占包围盒面积的比例。 */
    val minHoleRatio: Double = 0.12,
    val minDigitArea: Int = 4,
    /** 数字模板软 IoU 的最低接受值。 */
    val minDigitConfidence: Double = 0.55,
    /** 有谱线线距时，圆直径应在 [pitchMin, pitchMax] × 线距内。 */
    val pitchDiameterMin: Double = 0.65,
    val pitchDiameterMax: Double = 2.8,
    /** 指法圆到音符符头的最大水平距离（× 线距）。 */
    val matchMaxPitchDistance: Double = 2.5,
)

/**
 * 圈号指法检测器（T-0507）。
 *
 * 步骤：Otsu 二值化 → 8 邻接连通域 → 挑「近方形、环状、中间有封闭空洞」的连通域 →
 * 取空洞内的暗像素当数字 → 归一化到 5×7 网格与 1–4 模板做软 IoU。
 * 复杂度 O(宽×高)；页面很大时也只多占 O(宽×高) 的 visited 与队列。
 */
class OmrFingeringDetector(
    val config: OmrFingeringConfig = OmrFingeringConfig(),
) {
    init {
        require(config.minDiameterPx >= 3) { "minDiameterPx 至少为 3：${config.minDiameterPx}" }
        require(config.maxDiameterPx > config.minDiameterPx) { "maxDiameterPx 须大于 minDiameterPx" }
        require(config.maxBboxSide >= config.maxDiameterPx) { "maxBboxSide 不能小于 maxDiameterPx" }
    }

    /** 纯图像检测；给出 [layout] 时按所在五线谱系统的线距收紧尺寸范围。结果按阅读顺序（y 后 x）排序。 */
    fun detect(image: GrayImage, layout: PageLayout? = null): List<OmrFingering> {
        if (image.width == 0 || image.height == 0) return emptyList()
        val ink = binarize(image)
        val components = connectedComponents(ink, image.width, image.height)
        val out = ArrayList<OmrFingering>()
        for (c in components) {
            val w = c.right - c.left
            val h = c.bottom - c.top
            if (w < config.minDiameterPx || h < config.minDiameterPx) continue
            if (w > config.maxDiameterPx || h > config.maxDiameterPx) continue
            if (w > config.maxBboxSide || h > config.maxBboxSide) continue
            val aspect = w.toDouble() / h.toDouble()
            if (aspect < config.minAspect || aspect > config.maxAspect) continue
            val fill = c.area.toDouble() / (w.toDouble() * h.toDouble())
            if (fill < config.minRingFill || fill > config.maxRingFill) continue

            val cx = c.left + w / 2.0
            val cy = c.top + h / 2.0
            val system = layout?.systems?.firstOrNull {
                it.kind == StaffKind.NOTATION && cy >= it.band.top && cy < it.band.bottom
            }
            if (system != null) {
                val pitch = system.linePitchPx
                if (pitch > 0.0) {
                    val diameter = (w + h) / 2.0
                    if (diameter < pitch * config.pitchDiameterMin || diameter > pitch * config.pitchDiameterMax) continue
                }
            }

            val hole = enclosedHole(ink, image.width, c)
            if (hole.holeArea < max(4, (w.toDouble() * h.toDouble() * config.minHoleRatio).toInt())) continue
            val digit = classifyDigit(hole)
            if (digit == null) continue
            if (digit.confidence < config.minDigitConfidence) continue
            out += OmrFingering(
                finger = digit.finger,
                centerX = cx,
                centerY = cy,
                radius = (w + h) / 4.0,
                confidence = digit.confidence,
                bbox = PixelRect(c.left, c.top, c.right, c.bottom),
                systemIndex = system?.index,
            )
        }
        out.sortWith(compareBy<OmrFingering>({ it.centerY }, { it.centerX }))
        return out
    }

    /**
     * 检测并按位置把候选指法挂到最近的音符（同系统、水平距离 ≤ [OmrFingeringConfig.matchMaxPitchDistance]
     * × 线距）。[notes] 下标写入 [OmrFingering.noteIndex]；挂不上的保留为未匹配候选。
     */
    fun detectForReading(image: GrayImage, layout: PageLayout, notes: List<OmrNotatedNote>): List<OmrFingering> {
        val candidates = detect(image, layout)
        if (candidates.isEmpty()) return candidates
        return candidates.map { c ->
            var best = -1
            var bestDx = Double.MAX_VALUE
            for ((i, note) in notes.withIndex()) {
                val sysIndex = note.systemIndex ?: continue
                val sys = layout.systemAt(sysIndex) ?: continue
                if (sys.kind != StaffKind.NOTATION) continue
                if (c.centerY < sys.band.top || c.centerY >= sys.band.bottom) continue
                val dx = abs(note.notehead.centroidX - c.centerX)
                if (dx > sys.linePitchPx * config.matchMaxPitchDistance) continue
                if (dx < bestDx) {
                    bestDx = dx
                    best = i
                }
            }
            if (best >= 0) c.copy(systemIndex = notes[best].systemIndex, noteIndex = best) else c
        }
    }

    // ── 内部 ─────────────────────────────────────────────────────

    private class Component(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val area: Int,
        /** 属于本连通域的页面像素下标；包围盒超限时为空。 */
        val pixels: IntArray,
    )

    private class Hole(
        val holeArea: Int,
        val holeWidth: Int,
        val holeHeight: Int,
        /** 空洞内的暗像素（绝对坐标 x,y 成对给出）。 */
        val digitPixels: IntArray,
    )

    private data class Digit(val finger: Int, val confidence: Double)

    /** Otsu 全局阈值：返回「是墨迹」的布尔掩码（8 位灰度 0=黑）。 */
    private fun binarize(image: GrayImage): BooleanArray {
        val pixels = image.pixels
        val hist = IntArray(256)
        for (p in pixels) hist[p.toInt() and 0xFF]++
        val total = pixels.size
        var sum = 0.0
        for (i in 0..255) sum += i.toDouble() * hist[i]
        var sumB = 0.0
        var weightB = 0L
        var bestVar = -1.0
        var threshold = 0
        for (t in 0..255) {
            weightB += hist[t]
            if (weightB == 0L) continue
            val weightF = total - weightB
            if (weightF == 0L) break
            sumB += t.toDouble() * hist[t]
            val meanB = sumB / weightB
            val meanF = (sum - sumB) / weightF
            val between = weightB.toDouble() * weightF.toDouble() * (meanB - meanF) * (meanB - meanF)
            if (between > bestVar) {
                bestVar = between
                threshold = t
            }
        }
        // 全白/全黑没有可分的两类：全幅单色时掩码为空。
        if (bestVar <= 0.0) return BooleanArray(pixels.size)
        val limit = threshold.coerceIn(16, 235)
        val mask = BooleanArray(pixels.size)
        for (i in pixels.indices) {
            if ((pixels[i].toInt() and 0xFF) <= limit) mask[i] = true
        }
        return mask
    }

    private fun connectedComponents(ink: BooleanArray, width: Int, height: Int): List<Component> {
        val total = ink.size
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val comps = ArrayList<Component>()
        for (start in 0 until total) {
            if (visited[start] || !ink[start]) continue
            var head = 0
            var tail = 1
            queue[0] = start
            visited[start] = true
            var minX = width
            var maxX = -1
            var minY = height
            var maxY = -1
            while (head < tail) {
                val p = queue[head++]
                val y = p / width
                val x = p - y * width
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until height) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until width) continue
                        val np = ny * width + nx
                        if (!visited[np] && ink[np]) {
                            visited[np] = true
                            queue[tail++] = np
                        }
                    }
                }
            }
            val bestX = maxX + 1
            val bestY = maxY + 1
            val small = (bestX - minX) <= config.maxBboxSide && (bestY - minY) <= config.maxBboxSide
            val area = tail
            val pixels = if (small) queue.copyOfRange(0, area) else IntArray(0)
            comps += Component(minX, minY, bestX, bestY, area, pixels)
        }
        return comps
    }

    /** 连通域包围盒内、与包围盒边界不连通的非本域像素即空洞；空洞里的暗像素是候选数字。 */
    private fun enclosedHole(ink: BooleanArray, pageWidth: Int, c: Component): Hole {
        val w = c.right - c.left
        val h = c.bottom - c.top
        if (c.pixels.isEmpty()) return Hole(0, 0, 0, IntArray(0))
        val own = BooleanArray(w * h)
        for (p in c.pixels) {
            val y = p / pageWidth
            val x = p - y * pageWidth
            own[(y - c.top) * w + (x - c.left)] = true
        }
        // 从包围盒边界向内做 4 邻接泛洪，能到的是外部；到不了的非本域像素就是空洞。
        val outside = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        fun seed(x: Int, y: Int) {
            val i = y * w + x
            if (!own[i] && !outside[i]) {
                outside[i] = true
                queue[tail++] = i
            }
        }
        for (x in 0 until w) {
            seed(x, 0)
            seed(x, h - 1)
        }
        for (y in 0 until h) {
            seed(0, y)
            seed(w - 1, y)
        }
        while (head < tail) {
            val p = queue[head++]
            val y = p / w
            val x = p - y * w
            if (x > 0) {
                val np = p - 1
                if (!own[np] && !outside[np]) {
                    outside[np] = true
                    queue[tail++] = np
                }
            }
            if (x < w - 1) {
                val np = p + 1
                if (!own[np] && !outside[np]) {
                    outside[np] = true
                    queue[tail++] = np
                }
            }
            if (y > 0) {
                val np = p - w
                if (!own[np] && !outside[np]) {
                    outside[np] = true
                    queue[tail++] = np
                }
            }
            if (y < h - 1) {
                val np = p + w
                if (!own[np] && !outside[np]) {
                    outside[np] = true
                    queue[tail++] = np
                }
            }
        }
        var holeArea = 0
        val digit = ArrayList<Int>()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val local = y * w + x
                if (own[local] || outside[local]) continue
                holeArea++
                val px = c.left + x
                val py = c.top + y
                if (ink[py * pageWidth + px]) {
                    digit += px
                    digit += py
                }
            }
        }
        return Hole(holeArea, w, h, digit.toIntArray())
    }

    /** 把空洞内暗像素归一化成 5×7 网格，与 1–4 模板做软 IoU。 */
    private fun classifyDigit(hole: Hole): Digit? {
        val pixels = hole.digitPixels
        val digitArea = pixels.size / 2
        if (digitArea < config.minDigitArea) return null
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (i in 0 until digitArea) {
            val x = pixels[2 * i]
            val y = pixels[2 * i + 1]
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        val dw = maxX - minX + 1
        val dh = maxY - minY + 1
        if (dw <= 0 || dh <= 0) return null
        // 数字在圆里应当是瘦高的；正方形/横躺的小黑块通常是环内噪点或符号残片。
        val aspect = dw.toDouble() / dh.toDouble()
        if (aspect > 1.1 || aspect < 0.18) return null
        if (dw >= hole.holeWidth * 0.92 || dh >= hole.holeHeight * 0.92) return null

        val grid = DoubleArray(GRID_W * GRID_H)
        // 等比缩放并在网格内居中：不能用紧包围盒硬拉伸到 5×7，
        // 否则像「1」这样只占 3 列的窄数字会被横向拉宽、和模板对不上。
        val scale = max(dw.toDouble() / GRID_W, dh.toDouble() / GRID_H)
        val offsetX = (GRID_W - dw / scale) / 2.0
        val offsetY = (GRID_H - dh / scale) / 2.0
        for (i in 0 until digitArea) {
            val gx = ((pixels[2 * i] - minX) / scale + offsetX).toInt().coerceIn(0, GRID_W - 1)
            val gy = ((pixels[2 * i + 1] - minY) / scale + offsetY).toInt().coerceIn(0, GRID_H - 1)
            grid[gy * GRID_W + gx] += 1.0
        }
        for (i in grid.indices) grid[i] /= (scale * scale)

        var bestFinger = -1
        var bestScore = 0.0
        for ((finger, template) in TEMPLATES) {
            var inter = 0.0
            var union = 0.0
            for (i in grid.indices) {
                val on = template[i]
                val v = grid[i].coerceIn(0.0, 1.0)
                if (on) {
                    inter += v
                    union += 1.0
                } else if (v > 0.0) {
                    union += v
                }
            }
            val score = if (union <= 0.0) 0.0 else inter / union
            if (score > bestScore) {
                bestScore = score
                bestFinger = finger
            }
        }
        if (bestFinger < 0) return null
        return Digit(bestFinger, bestScore)
    }

    private companion object {
        const val GRID_W = 5
        const val GRID_H = 7

        /** 5×7 经典点阵数字 1–4（手写/印刷圈号的初始模板，后续用真值样本扩）。 */
        val TEMPLATES: List<Pair<Int, BooleanArray>> = listOf(
            digitTemplate(
                1,
                "..#..",
                ".##..",
                "..#..",
                "..#..",
                "..#..",
                "..#..",
                ".###.",
            ),
            digitTemplate(
                2,
                ".###.",
                "#...#",
                "....#",
                "...#.",
                "..#..",
                ".#...",
                "#####",
            ),
            digitTemplate(
                3,
                ".###.",
                "#...#",
                "....#",
                "..##.",
                "....#",
                "#...#",
                ".###.",
            ),
            digitTemplate(
                4,
                "...#.",
                "..##.",
                ".#.#.",
                "#..#.",
                "#####",
                "...#.",
                "...#.",
            ),
        )

        fun digitTemplate(finger: Int, vararg rows: String): Pair<Int, BooleanArray> {
            require(rows.size == GRID_H) { "模板 $finger 行数应为 $GRID_H：${rows.size}" }
            val out = BooleanArray(GRID_W * GRID_H)
            for (y in 0 until GRID_H) {
                require(rows[y].length == GRID_W) { "模板 $finger 第 $y 行宽度应为 $GRID_W" }
                for (x in 0 until GRID_W) {
                    out[y * GRID_W + x] = rows[y][x] == '#'
                }
            }
            return finger to out
        }
    }
}
