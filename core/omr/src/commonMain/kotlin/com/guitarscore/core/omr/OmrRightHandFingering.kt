package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 五线谱上的**右手拨弦指字母候选**（p / i / m / a，T-0507 第 21 批）。
 *
 * 出版谱的右手字母通常是**未圈的小写字母**，排在谱表上方（高音/加线外）或下方
 * （低音/加线外）靠近对应音符的空白处；项目排版规格 F-07 同样是「右手只用小写 p i m a」。
 * 它们不是符头/符号词表的一部分，所以和圈号数字一样是单独的后处理。
 *
 * 坐标与 [OmrPageRecognizer.recognize] 里 `modelPage` / [PageLayout] 一致（整页像素）。
 * [noteIndex] 指向同一份 [OmrPageReading.notes] 的下标；[systemIndex] 在
 * [detectForReading] 挂到音符后会被改成该音符所在系统（纯 [detect] 里只是离该字形最近的
 * 五线谱系统，可能因高音符带很多加线而不准）。**只是候选，不写入自动识别结果**。
 *
 * 只识别未圈的小写字母；圈内的 p/i/m/a、圈内数字、未圈数字都不在本类输出范围内
 * （圈内 1–4 由 [OmrFingeringDetector] 处理）。它也不区分「指法 p」与「力度记号 p」：
 * 两者字形一样，必须由人在校对页确认。
 */
data class OmrRightHandFingering(
    /** p=拇指、i=食指、m=中指、a=无名指。 */
    val letter: String,
    val centerX: Double,
    val centerY: Double,
    /** 与字母模板的软 IoU，0..1；越高越像。 */
    val confidence: Double,
    /** 字形包围盒（页面像素）。 */
    val bbox: PixelRect,
    val systemIndex: Int? = null,
    val noteIndex: Int? = null,
)

/** 右手字母识别参数；默认值按 300 dpi、线距约 20 px 的印刷谱标定。 */
data class OmrRightHandFingeringConfig(
    /** 字形高度相对线距的上下限（'i' 含点、'p' 含下伸部，所以比 x 字高略高）。 */
    val minHeightPitches: Double = 0.3,
    val maxHeightPitches: Double = 2.9,
    val minWidthPitches: Double = 0.08,
    val maxWidthPitches: Double = 3.4,
    val minGlyphArea: Int = 3,
    /** 宽高比超过此值的连通域按符梁/谱线/加线排除（w > k × h）。 */
    val maxFlatAspect: Double = 4.5,
    /** 字形离最近五线谱系统的内容带之外最多多少倍线距内还考虑（高音符/加线会远远超出 2.5 倍带）。 */
    val systemSearchMarginPitches: Double = 11.0,
    /** 小点（'i' 的点）最大边长（× 线距）与最大面积。 */
    val dotMaxSizePitches: Double = 0.45,
    val dotMaxArea: Int = 40,
    /** 点与竖笔的最大垂直间隙、水平中心最大偏差（× 线距）。 */
    val dotMaxGapPitches: Double = 0.6,
    val dotMaxOffsetPitches: Double = 0.35,
    /** 字母模板软 IoU 的最低接受值。 */
    val minLetterConfidence: Double = 0.54,
    /**
     * 平均笔画深度（欧氏距离变换均值）相对线距的上限。常规印刷字母约 0.06–0.085；
     * 粗体动态记号/标题/实心符头约 0.09–0.25。用来把「p/m 动态记号、文字、符头」挡在
     * 模板匹配之外（模板对 'a' 与数字 2、'i' 与 1 的区分仍不够强，这一条必不可少）。
     */
    val maxMeanStrokeDepthPitchRatio: Double = 0.0875,
    /** 挂接音符的最大水平距离（× 线距），按「横向最近」归属。 */
    val matchMaxPitchDistance: Double = 2.5,
    /** 挂接音符的最大纵向距离（× 线距）；页脚页码、谱表上方标题等离音符太远会被排除。 */
    val matchMaxVerticalPitches: Double = 8.0,
)

/**
 * 右手字母检测器（T-0507 第 21 批）。
 *
 * 算法：Otsu 二值化 → 整页 8 邻接连通域 → 按最近的 NOTATION 系统线距筛掉与谱线重叠的
 * 连通域，保留谱表外、字形大小的连通域 → 把紧贴竖笔上方的小点并入（组成带点的 i）→
 * 把字形等比归一化到 20×12 网格与 168 个字体模板（p/i/m/a 与数字、罗马数字、f/l/t）做软 IoU
 * → 再用字形尺寸/宽高比与平均笔画深度门限收尾。结果按阅读顺序排序。
 *
 * 已知取舍：
 * - 字母与符干/符梁/加线**粘连**时会和它们合成大连通域而漏检（真实页里约 15%–20%，
 *   例如《Romance de Amor》第 60 小节的「m m i」贴着符梁）。不做长行程去除，因为那会把
 *   字母自身削断反而更糟。
 * - 只搜五条谱线之外；排在谱表内的字母（少见）不识别。也不检查字母是否与符干同侧。
 * - 模板只覆盖 Times New Roman / Georgia / Arial 的正体、斜体、粗斜体，字体风格差异大的
 *   版本召回会下降。
 * - 复杂度 O(宽×高)，连通域队列按需增长；候选数百个时分类是主要开销（每候选 168 个模板）。
 */

class OmrRightHandFingeringDetector(
    val config: OmrRightHandFingeringConfig = OmrRightHandFingeringConfig(),
) {
    init {
        require(config.minHeightPitches > 0.0) { "minHeightPitches 必须为正：${config.minHeightPitches}" }
        require(config.maxHeightPitches > config.minHeightPitches) { "maxHeightPitches 须大于 minHeightPitches" }
        require(config.minWidthPitches > 0.0) { "minWidthPitches 必须为正：${config.minWidthPitches}" }
        require(config.maxWidthPitches > config.minWidthPitches) { "maxWidthPitches 须大于 minWidthPitches" }
        require(config.minLetterConfidence in 0.0..1.0) { "minLetterConfidence 须在 0..1：${config.minLetterConfidence}" }
        require(config.maxMeanStrokeDepthPitchRatio > 0.0) { "maxMeanStrokeDepthPitchRatio 必须为正" }
        require(config.matchMaxPitchDistance > 0.0) { "matchMaxPitchDistance 必须为正" }
        require(config.matchMaxVerticalPitches > 0.0) { "matchMaxVerticalPitches 必须为正" }
    }

    /**
     * 纯图像检测。结果按 (y, x) 阅读顺序排序；[OmrRightHandFingering.systemIndex] 是
     * 离字形最近的五线谱系统（仅按竖直线距），未经音符挂接时可能对高加线上的字母不准。
     */
    fun detect(image: GrayImage, layout: PageLayout): List<OmrRightHandFingering> {
        if (image.width == 0 || image.height == 0) return emptyList()
        val systems = layout.notationSystems()
        if (systems.isEmpty()) return emptyList()
        val ink = otsuInk(image)
        val w = image.width
        val h = image.height
        val total = w * h

        val glyphs = ArrayList<Glyph>()
        val dots = ArrayList<Dot>()
        var queue = IntArray(4096)
        var head = 0
        var tail = 0

        // 8 邻接连通域；visited 直接复用 ink（访问过的置 false），省一份 O(宽×高) 布尔数组。
        for (start in 0 until total) {
            if (!ink[start]) continue
            head = 0
            tail = 0
            ink[start] = false
            queue[tail++] = start
            var x0 = w
            var y0 = h
            var x1 = -1
            var y1 = -1
            var area = 0
            while (head < tail) {
                val p = queue[head++]
                area++
                val y = p / w
                val x = p - y * w
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
                if (x > 0) {
                    val n = p - 1
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (x < w - 1) {
                    val n = p + 1
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (y > 0) {
                    val n = p - w
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (y < h - 1) {
                    val n = p + w
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (x > 0 && y > 0) {
                    val n = p - w - 1
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (x < w - 1 && y > 0) {
                    val n = p - w + 1
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (x > 0 && y < h - 1) {
                    val n = p + w - 1
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
                if (x < w - 1 && y < h - 1) {
                    val n = p + w + 1
                    if (ink[n]) {
                        ink[n] = false
                        if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[tail++] = n
                    }
                }
            }
            val bw = x1 - x0 + 1
            val bh = y1 - y0 + 1
            val hit = nearestNotationSystem(y0, y1 + 1, systems) ?: continue
            val pitch = hit.system.linePitchPx
            if (pitch <= 0.0) continue
            val smallDot = bw <= config.dotMaxSizePitches * pitch &&
                bh <= config.dotMaxSizePitches * pitch &&
                area <= config.dotMaxArea
            if (smallDot) {
                dots += Dot(x0, y0, x1 + 1, y1 + 1, area, queue.copyOf(tail))
                continue
            }
            if (bh < config.minHeightPitches * pitch || bh > config.maxHeightPitches * pitch) continue
            if (bw < config.minWidthPitches * pitch || bw > config.maxWidthPitches * pitch) continue
            if (area < config.minGlyphArea) continue
            if (bw > config.maxFlatAspect * max(bh, 1)) continue
            glyphs += Glyph(x0, y0, x1 + 1, y1 + 1, area, hit.system.index, pitch, queue.copyOf(tail), false)
        }

        // 把紧贴竖笔上方的小点并入：'i' 在二值图里天然拆成「竖笔 + 点」两个连通域。
        val usedDots = BooleanArray(dots.size)
        for (g in glyphs) {
            val gw = g.x1 - g.x0
            val gh = g.y1 - g.y0
            if (gw > 0.55 * g.pitch || gh < 0.5 * g.pitch) continue
            val gcx = (g.x0 + g.x1) / 2.0
            var bestIdx = -1
            var bestGap = Double.MAX_VALUE
            for (j in dots.indices) {
                if (usedDots[j]) continue
                val d = dots[j]
                if (abs(d.centerX - gcx) > config.dotMaxOffsetPitches * g.pitch) continue
                val gap = (g.y0 - d.y1).toDouble()
                if (gap < 0.0 || gap > config.dotMaxGapPitches * g.pitch) continue
                if (gap < bestGap) {
                    bestGap = gap
                    bestIdx = j
                }
            }
            if (bestIdx >= 0) {
                usedDots[bestIdx] = true
                val d = dots[bestIdx]
                g.x0 = min(g.x0, d.x0)
                g.y0 = min(g.y0, d.y0)
                g.x1 = max(g.x1, d.x1)
                g.y1 = max(g.y1, d.y1)
                g.area += d.area
                g.pixels = g.pixels + d.pixels
                g.hasDot = true
            }
        }

        val out = ArrayList<OmrRightHandFingering>()
        for (g in glyphs) {
            val gw = g.x1 - g.x0
            val gh = g.y1 - g.y0
            if (gw <= 0 || gh <= 0) continue
            val mask = BooleanArray(gw * gh)
            for (p in g.pixels) {
                val x = p % w - g.x0
                val y = p / w - g.y0
                if (x in 0 until gw && y in 0 until gh) mask[y * gw + x] = true
            }
            val letterHit = classifyLetter(mask, gw, gh) ?: continue
            if (letterHit.letter == "i" && !g.hasDot) continue
            if (!passesSizeGate(letterHit.letter, gw, gh, g.pitch)) continue
            if (meanStrokeDepth(mask, gw, gh) > config.maxMeanStrokeDepthPitchRatio * g.pitch) continue
            out += OmrRightHandFingering(
                letter = letterHit.letter,
                centerX = (g.x0 + g.x1) / 2.0,
                centerY = (g.y0 + g.y1) / 2.0,
                confidence = letterHit.confidence,
                bbox = PixelRect(g.x0, g.y0, g.x1, g.y1),
                systemIndex = g.systemIndex,
            )
        }
        out.sortWith(compareBy<OmrRightHandFingering>({ it.centerY }, { it.centerX }))
        return out
    }

    /**
     * 检测并挂到最近音符（同一份 [notes]、按横向最近、纵向不超过
     * [OmrRightHandFingeringConfig.matchMaxVerticalPitches] × 线距，且字形须在该音符
     * 所在系统的五条线之外）。挂不上的保留 [OmrRightHandFingering.noteIndex] 为 null。
     */
    fun detectForReading(
        image: GrayImage,
        layout: PageLayout,
        notes: List<OmrNotatedNote>,
    ): List<OmrRightHandFingering> {
        val candidates = detect(image, layout)
        if (candidates.isEmpty() || notes.isEmpty()) return candidates
        return candidates.map { c ->
            var best = -1
            var bestDx = Double.MAX_VALUE
            var bestDy = Double.MAX_VALUE
            for ((i, note) in notes.withIndex()) {
                val si = note.systemIndex ?: continue
                val sys = layout.systemAt(si) ?: continue
                if (sys.kind != StaffKind.NOTATION) continue
                val p = sys.linePitchPx
                if (p <= 0.0) continue
                val dx = abs(note.notehead.centroidX - c.centerX)
                if (dx > config.matchMaxPitchDistance * p) continue
                val dy = abs(note.notehead.centroidY - c.centerY)
                if (dy > config.matchMaxVerticalPitches * p) continue
                val outside = c.centerY < sys.topLineY - 0.3 * p || c.centerY > sys.bottomLineY + 0.3 * p
                if (!outside) continue
                if (dx < bestDx || (dx == bestDx && dy < bestDy)) {
                    best = i
                    bestDx = dx
                    bestDy = dy
                }
            }
            if (best >= 0) c.copy(systemIndex = notes[best].systemIndex, noteIndex = best) else c
        }
    }

    // ── 内部 ─────────────────────────────────────────────────────

    private class Glyph(
        var x0: Int,
        var y0: Int,
        var x1: Int,
        var y1: Int,
        var area: Int,
        val systemIndex: Int,
        val pitch: Double,
        var pixels: IntArray,
        var hasDot: Boolean,
    )

    private class Dot(
        val x0: Int,
        val y0: Int,
        val x1: Int,
        val y1: Int,
        val area: Int,
        val pixels: IntArray,
    ) {
        val centerX: Double get() = (x0 + x1) / 2.0
    }

    private class LetterHit(val letter: String, val confidence: Double)

    private class SystemHit(val system: StaffSystem, val distance: Double)

    private fun nearestNotationSystem(y0: Int, y1: Int, systems: List<StaffSystem>): SystemHit? {
        var best: StaffSystem? = null
        var bestDist = Double.MAX_VALUE
        for (s in systems) {
            val top = s.topLineY
            val bottom = s.bottomLineY
            val d = when {
                y1 <= top -> top - y1
                y0 >= bottom -> y0 - bottom
                else -> continue // 与五条谱线竖直重叠：不是谱表外字形
            }
            if (d < bestDist) {
                bestDist = d
                best = s
            }
        }
        val chosen = best ?: return null
        if (bestDist > chosen.linePitchPx * config.systemSearchMarginPitches) return null
        return SystemHit(chosen, bestDist)
    }

    private fun passesSizeGate(letter: String, w: Int, h: Int, pitch: Double): Boolean {
        val wf = w / pitch
        val hf = h / pitch
        val aspect = w.toDouble() / h.toDouble()
        return when (letter) {
            "i" -> wf in 0.18..0.62 && hf in 1.15..1.8
            "a" -> wf in 0.45..1.2 && hf in 0.75..1.35 && aspect in 0.5..1.05
            "m" -> wf in 0.85..1.75 && hf in 0.75..1.35 && aspect in 1.05..1.9
            "p" -> wf in 0.45..1.15 && hf in 1.0..1.8 && aspect in 0.4..0.95
            else -> false
        }
    }

    /** Otsu 全局阈值：返回「是墨迹」的布尔掩码（8 位灰度 0=黑，与圈号检测同一套规则）。 */
    private fun otsuInk(image: GrayImage): BooleanArray {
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
        if (bestVar <= 0.0) return BooleanArray(pixels.size)
        val limit = threshold.coerceIn(16, 235)
        val mask = BooleanArray(pixels.size)
        for (i in pixels.indices) {
            if ((pixels[i].toInt() and 0xFF) <= limit) mask[i] = true
        }
        return mask
    }

    /** 等比缩放到 20×12 网格并在网格内居中，累加覆盖率（与模板生成同一算法）。 */
    private fun normalizeGrid(mask: BooleanArray, w: Int, h: Int): FloatArray {
        val scale = max(w.toDouble() / OmrRightHandLetterTemplates.GRID_W, h.toDouble() / OmrRightHandLetterTemplates.GRID_H)
        val offsetX = (OmrRightHandLetterTemplates.GRID_W - w / scale) / 2.0
        val offsetY = (OmrRightHandLetterTemplates.GRID_H - h / scale) / 2.0
        val grid = FloatArray(OmrRightHandLetterTemplates.GRID_W * OmrRightHandLetterTemplates.GRID_H)
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) continue
                val gx = (x / scale + offsetX).toInt().coerceIn(0, OmrRightHandLetterTemplates.GRID_W - 1)
                val gy = (y / scale + offsetY).toInt().coerceIn(0, OmrRightHandLetterTemplates.GRID_H - 1)
                grid[gy * OmrRightHandLetterTemplates.GRID_W + gx] += 1f
            }
        }
        val inv = 1.0 / (scale * scale)
        for (i in grid.indices) grid[i] = (grid[i] * inv).coerceIn(0.0, 1.0).toFloat()
        return grid
    }

    private fun classifyLetter(mask: BooleanArray, w: Int, h: Int): LetterHit? {
        if (w <= 0 || h <= 0) return null
        val grid = normalizeGrid(mask, w, h)
        var bestLetter = ""
        var bestScore = 0.0
        for (t in OmrRightHandLetterTemplates.ALL) {
            var inter = 0.0
            var union = 0.0
            for (i in grid.indices) {
                val v = grid[i].toDouble()
                val u = t.coverage[i].toDouble()
                inter += min(v, u)
                union += max(v, u)
            }
            val score = if (union <= 0.0) 0.0 else inter / union
            if (score > bestScore) {
                bestScore = score
                bestLetter = t.letter
            }
        }
        if (bestScore < config.minLetterConfidence) return null
        if (bestLetter != "p" && bestLetter != "i" && bestLetter != "m" && bestLetter != "a") return null
        return LetterHit(bestLetter, bestScore)
    }

    /**
     * 字形内墨迹像素到最近背景的欧氏距离均值（精确 1D 距离变换两遍：先行后列）。
     * 常规印刷字母的笔画细（均值约 1.5–1.7 px @ 线距 20），粗体/实心符头显著更大，
     * 是模板形状之外最有效的抗误报特征。
     */
    private fun meanStrokeDepth(mask: BooleanArray, w: Int, h: Int): Double {
        val pw = w + 2
        val ph = h + 2
        val f = DoubleArray(pw * ph)
        val inf = 1e12
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                val isInk = x in 1..w && y in 1..h && mask[(y - 1) * w + (x - 1)]
                f[y * pw + x] = if (isInk) inf else 0.0
            }
        }
        val n = max(pw, ph)
        val v = IntArray(n)
        val z = DoubleArray(n + 1)
        val row = DoubleArray(n)
        val out = DoubleArray(n)
        for (y in 0 until ph) {
            edt1d(f, y * pw, pw, out, v, z)
            for (x in 0 until pw) f[y * pw + x] = out[x]
        }
        for (x in 0 until pw) {
            for (y in 0 until ph) row[y] = f[y * pw + x]
            edt1d(row, 0, ph, out, v, z)
            for (y in 0 until ph) f[y * pw + x] = out[y]
        }
        var sum = 0.0
        var count = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) continue
                sum += sqrt(f[(y + 1) * pw + (x + 1)])
                count++
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    private fun edt1d(f: DoubleArray, off: Int, n: Int, out: DoubleArray, v: IntArray, z: DoubleArray) {
        var k = 0
        v[0] = 0
        z[0] = Double.NEGATIVE_INFINITY
        z[1] = Double.POSITIVE_INFINITY
        for (q in 1 until n) {
            var s = 0.0
            while (true) {
                val p = v[k]
                s = ((f[off + q] + q.toDouble() * q) - (f[off + p] + p.toDouble() * p)) / (2.0 * q - 2.0 * p)
                if (s <= z[k]) {
                    k--
                } else break
            }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = Double.POSITIVE_INFINITY
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val p = v[k]
            out[q] = (q - p).toDouble() * (q - p) + f[off + p]
        }
    }
}
