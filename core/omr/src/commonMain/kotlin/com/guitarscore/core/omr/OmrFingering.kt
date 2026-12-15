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
    val minAspect: Double = 0.72,
    val maxAspect: Double = 1.38,
    /** 空洞（圈内空白，含环内数字占掉的空白）至少占其包围盒面积的比例；近圆环约 0.6–0.8。 */
    val minHoleRatio: Double = 0.12,
    /**
     * 空洞面积占其包围盒面积的上限。近圆环约 0.785（含数字后更低），
     * 由谱线/符干/符梁围出的矩形空白常接近 0.9，且里面也可能有未圈的数字
     * （如 0、4 指法），要在此排除。
     */
    val maxHoleFill: Double = 0.80,
    val minDigitArea: Int = 4,
    /**
     * 数字模板软 IoU 的最低接受值。5×7 多字体模板在 40 个真实圈号样本（含 0/5/6）上
     * 1–4 的最低分为 0.504、其余数字都分到 0 或 5–9 后被丢弃；取 0.45 留一点余量。
     */
    val minDigitConfidence: Double = 0.45,
    /** 有谱线线距时，圆直径应在 [pitchMin, pitchMax] × 线距内。 */
    val pitchDiameterMin: Double = 0.65,
    val pitchDiameterMax: Double = 2.8,
    /** 指法圆到音符符头的最大水平距离（× 线距）。 */
    val matchMaxPitchDistance: Double = 2.5,
    /**
     * 指法圆常排在五线谱上方/下方、低音加线之外，会落到系统内容带之外；
     * 允许圆中心在带上下各再多出这么多倍线距去找所属系统（带本身已含 marginSpaces 外扩）。
     * 只影响系统归属与挂接，不改变圆检测本身的尺寸门限。
     */
    val systemVerticalMarginPitches: Double = 2.0,
)

/**
 * 圈号指法检测器（T-0507）。
 *
 * 步骤：Otsu 二值化 → 从页面边界泛洪得到所有被墨迹封闭的内部空洞 → 挑「近方形、尺寸合适、
 * 环内有数字」的空洞 → 取空洞内不与环连通的墨迹当数字 → 归一化到 5×7 网格与 1–4 模板做软 IoU。
 *
 * 用空洞而不是「连通域是方环」的原因：真实出版谱里圈号常粘着谱线、延长线或音符，
 * 整块连通域可能是几千像素的谱表；它的内孔仍是封闭的，所以仍能检出。
 * 复杂度 O(宽×高)；页面很大时也只多占 O(宽×高) 的 visited 与队列。
 */
class OmrFingeringDetector(
    val config: OmrFingeringConfig = OmrFingeringConfig(),
) {
    init {
        require(config.minDiameterPx >= 3) { "minDiameterPx 至少为 3：${config.minDiameterPx}" }
        require(config.maxDiameterPx > config.minDiameterPx) { "maxDiameterPx 须大于 minDiameterPx" }
    }

    /** 纯图像检测；给出 [layout] 时按所在五线谱系统的线距收紧尺寸范围。结果按阅读顺序（y 后 x）排序。 */
    fun detect(image: GrayImage, layout: PageLayout? = null): List<OmrFingering> {
        if (image.width == 0 || image.height == 0) return emptyList()
        val ink = binarize(image)
        val w = image.width
        val h = image.height
        val total = w * h

        // 从页面边界泛洪所有「外部」空白；到不了的空白就是被墨迹封闭的内部空洞。
        // 圈号、字母 o/a、空心符头都会形成空洞，后续按尺寸/近方形/环内数字筛。
        // 这样不依赖「圈」是一个独立连通域：圈与谱线、延长线、音符粘在一起时也能找到它的内孔。
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0
        fun seed(p: Int) {
            if (!ink[p] && !visited[p]) {
                visited[p] = true
                queue[tail++] = p
            }
        }
        for (x in 0 until w) {
            seed(x)
            seed((h - 1) * w + x)
        }
        for (y in 0 until h) {
            seed(y * w)
            seed(y * w + w - 1)
        }
        while (head < tail) {
            val p = queue[head++]
            val y = p / w
            val x = p - y * w
            if (x > 0) seed(p - 1)
            if (x < w - 1) seed(p + 1)
            if (y > 0) seed(p - w)
            if (y < h - 1) seed(p + w)
        }

        val out = ArrayList<OmrFingering>()

        // 逐个内部空洞。
        for (start in 0 until total) {
            if (ink[start] || visited[start]) continue
            head = 0
            tail = 0
            queue[tail++] = start
            visited[start] = true
            var bx0 = w
            var bx1 = -1
            var by0 = h
            var by1 = -1
            var area = 0
            while (head < tail) {
                val p = queue[head++]
                area++
                val y = p / w
                val x = p - y * w
                if (x < bx0) bx0 = x
                if (x > bx1) bx1 = x
                if (y < by0) by0 = y
                if (y > by1) by1 = y
                fun grow(n: Int) {
                    if (!ink[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (x > 0) grow(p - 1)
                if (x < w - 1) grow(p + 1)
                if (y > 0) grow(p - w)
                if (y < h - 1) grow(p + w)
            }
            val bw = bx1 - bx0 + 1
            val bh = by1 - by0 + 1
            if (bw < config.minDiameterPx || bh < config.minDiameterPx) continue
            if (bw > config.maxDiameterPx || bh > config.maxDiameterPx) continue
            val aspect = bw.toDouble() / bh.toDouble()
            if (aspect < config.minAspect || aspect > config.maxAspect) continue
            val fill = area.toDouble() / (bw.toDouble() * bh.toDouble())
            if (fill < config.minHoleRatio || fill > config.maxHoleFill) continue

            val cx = bx0 + bw / 2.0
            val cy = by0 + bh / 2.0
            val system = nearestNotationSystem(cy, layout)
            if (system != null) {
                val pitch = system.linePitchPx
                if (pitch > 0.0) {
                    val diameter = (bw + bh) / 2.0
                    if (diameter < pitch * config.pitchDiameterMin || diameter > pitch * config.pitchDiameterMax) continue
                }
            }

            // 空洞范围内与 bbox 边界连通的墨迹属于圈/谱线等外部结构；
            // 连不到边界的墨迹才是环内数字（数字不碰圈）。用局部 8 邻接泛洪。
            val localInk = BooleanArray(bw * bh)
            for (y in 0 until bh) {
                for (x in 0 until bw) {
                    if (ink[(by0 + y) * w + (bx0 + x)]) localInk[y * bw + x] = true
                }
            }
            val reach = BooleanArray(bw * bh)
            val localQueue = IntArray(bw * bh)
            head = 0
            tail = 0
            fun seedInk(x: Int, y: Int) {
                val i = y * bw + x
                if (localInk[i] && !reach[i]) {
                    reach[i] = true
                    localQueue[tail++] = i
                }
            }
            for (x in 0 until bw) {
                seedInk(x, 0)
                seedInk(x, bh - 1)
            }
            for (y in 0 until bh) {
                seedInk(0, y)
                seedInk(bw - 1, y)
            }
            while (head < tail) {
                val p = localQueue[head++]
                val y = p / bw
                val x = p - y * bw
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until bh) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until bw) continue
                        val n = ny * bw + nx
                        if (localInk[n] && !reach[n]) {
                            reach[n] = true
                            localQueue[tail++] = n
                        }
                    }
                }
            }
            val digit = ArrayList<Int>()
            for (y in 0 until bh) {
                for (x in 0 until bw) {
                    val i = y * bw + x
                    if (localInk[i] && !reach[i]) {
                        digit += bx0 + x
                        digit += by0 + y
                    }
                }
            }
            if (digit.size / 2 < config.minDigitArea) continue
            val digitHit = classifyDigit(Hole(area, bw, bh, digit.toIntArray())) ?: continue
            if (digitHit.confidence < config.minDigitConfidence) continue

            // 洞的 bbox 是圈内沿；向外补 2 px 近似圈外沿（仅用于展示框/半径，不参与判定）。
            val grow = 2
            val left = (bx0 - grow).coerceAtLeast(0)
            val top = (by0 - grow).coerceAtLeast(0)
            val right = (bx1 + 1 + grow).coerceAtMost(w)
            val bottom = (by1 + 1 + grow).coerceAtMost(h)
            out += OmrFingering(
                finger = digitHit.finger,
                centerX = cx,
                centerY = cy,
                radius = ((right - left) + (bottom - top)) / 4.0,
                confidence = digitHit.confidence,
                bbox = PixelRect(left, top, right, bottom),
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

    /**
     * 找圆所属的五线谱系统：优先落在内容带内，否则在带上下 [systemVerticalMarginPitches]
     * 倍线距内取最近的一个（相邻系统不重叠，仍可能同时够到，取纵向距离最小）。
     */
    private fun nearestNotationSystem(cy: Double, layout: PageLayout?): StaffSystem? {
        if (layout == null) return null
        var best: StaffSystem? = null
        var bestDy = Double.MAX_VALUE
        for (s in layout.systems) {
            if (s.kind != StaffKind.NOTATION) continue
            val dy = when {
                cy < s.band.top -> s.band.top - cy
                cy >= s.band.bottom -> cy - s.band.bottom
                else -> 0.0
            }
            if (dy > s.linePitchPx * config.systemVerticalMarginPitches) continue
            if (dy < bestDy) {
                bestDy = dy
                best = s
            }
        }
        return best
    }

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
                val v = grid[i].coerceIn(0.0, 1.0)
                val t = template[i].toDouble()
                inter += min(v, t)
                union += max(v, t)
            }
            val score = if (union <= 0.0) 0.0 else inter / union
            if (score > bestScore) {
                bestScore = score
                bestFinger = finger
            }
        }
        if (bestFinger < 0) return null
        // 模板集含 0–9：5–9 与 0 只为把「不是 1–4」的形状正确分走，不产出候选。
        if (bestFinger !in 1..4) return null
        return Digit(bestFinger, bestScore)
    }

    private companion object {
        const val GRID_W = 5
        const val GRID_H = 7

        /**
         * 5×7 软模板：0–9 各三套，取自 Times New Roman / Georgia / Arial 的数字字形
         * （每套一个 35 位十六进制串，行优先；0–F 对应格内覆盖率 0.0–1.0）。
         * 保留 0 与 5–9 是为了把非 1–4 的圈号分到正确类别再丢弃，而不是让它们以低分误撞进 1–4。
         * 实测：在 40 个真实圈号数字（doc12 p0030 与 doc21 p0021，含 0/5/6）上，
         * 5×7 多字体模板 40/40 分类正确；8×12 同字体模板只有 30/40（该字体的「4」会丢）。
         */
        val TEMPLATES: List<Pair<Int, FloatArray>> = listOf(
            digitTemplate(0, "085804808495059A505A950694708407470"),
            digitTemplate(0, "0131059294D203CF101ED203C592A401310"),
            digitTemplate(0, "1BBB176067A202AB202BA203A760671BBB1"),
            digitTemplate(1, "04C0000D0000C0000C0000C0000C0002E30"),
            digitTemplate(1, "36D3035F2001F2001F2001F2001F204AFB4"),
            digitTemplate(1, "003B006CC0052C0001B0001C0001C0001B0"),
            digitTemplate(2, "1ACA0400B5000830009000610052016DBC7"),
            digitTemplate(2, "05740A40A7B308B001C406820B988876766"),
            digitTemplate(2, "1BBC38603B0004A002C204C303C100BEDDA"),
            digitTemplate(3, "08CA0100C100170018D100086000634A650"),
            digitTemplate(3, "286B287097001B3028920005BB305A57692"),
            digitTemplate(3, "2BBA174085003B3018B30003AA40592BBB2"),
            digitTemplate(4, "001C0007D0052C0240C0A88E7233D2000C0"),
            digitTemplate(4, "002E0018E0081E0620D0B99F9000E0000D0"),
            digitTemplate(4, "002E000BE0085D0390C0C87E6455E4000C0"),
            digitTemplate(5, "03DD4081001BE60002D300055000625B630"),
            digitTemplate(5, "0EDD72600047850341A70005BB306958691"),
            digitTemplate(5, "1FDD6480007BB91650880002CB40692BBA1"),
            digitTemplate(6, "00752093004B540981B5A50596705608570"),
            digitTemplate(6, "018601B10078650B72A7C304B9605919691"),
            digitTemplate(6, "1ABC276046B4860CA397B302B860491ABB2"),
            digitTemplate(7, "3DDD8300630009000180006300090001700"),
            digitTemplate(7, "CDCDA600630008000620018000720018000"),
            digitTemplate(7, "BDDEC000B30078001D1005900094000C200"),
            digitTemplate(8, "17481560742D58006D50372D36505618461"),
            digitTemplate(8, "296A2850596C2751ADC1B207BC202C49683"),
            digitTemplate(8, "2BBB1760774A3B44B8B3B203AA404A2BBB2"),
            digitTemplate(9, "1758074075A50595A188045B30048014600"),
            digitTemplate(9, "296A1A4069C303C7A28B04587002B106710"),
            digitTemplate(9, "2CBA1A4058B203B793AB0684A630762BB90"),
        )

        fun digitTemplate(finger: Int, hex: String): Pair<Int, FloatArray> {
            require(hex.length == GRID_W * GRID_H) { "模板 $finger 长度应为 ${GRID_W * GRID_H}：${hex.length}" }
            val out = FloatArray(GRID_W * GRID_H) { i ->
                val v = when (val c = hex[i]) {
                    in '0'..'9' -> c - '0'
                    in 'A'..'F' -> c - 'A' + 10
                    in 'a'..'f' -> c - 'a' + 10
                    else -> error("模板 $finger 含非十六进制字符：$c")
                }
                v / 15f
            }
            return finger to out
        }
    }
}
