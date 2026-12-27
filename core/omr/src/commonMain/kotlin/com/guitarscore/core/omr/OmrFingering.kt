package com.guitarscore.core.omr

import kotlin.math.abs

/**
 * 五线谱上手写的「圈号指法」（①–④，左手手指 1–4）候选（T-0507 指法标记识别）。
 *
 * 坐标与 [OmrPageRecognizer.recognize] 里 `modelPage` / [PageLayout] 一致（整页像素，非归一化）。
 * [noteIndex] 指向同一份 [OmrPageReading.notes] 的下标（按 x 距离最近且同系统的音符），
 * 未匹配到音符时为 null；它只是**候选**，最终用哪根弦/哪个品仍由指法算法决定。
 *
 * 只识别「圆圈包住数字 1–4」这一种写法；不识别无圈数字、右手 p/i/m/a 字母
 * （圈内与未圈的右手字母都由 [OmrRightHandFingeringDetector] 处理）。
 * 圈内 5–6 单独走 [OmrCircledStringNumber] 弦号通道（见 [detectCircled]），不与 1–4 混用。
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

/**
 * 圈内「弦号」候选（⑤/⑥，T-0507 第 28 批）。
 *
 * 按 ADR-013：真实出版谱的圈号多为弦号 1–6；5–6 不可能是左手指，因此单独成一条语义通道，
 * 由校对页提供「弦5 / 弦6」采用按钮。与 [OmrFingering] 一样只是候选，绝不自动写入音符。
 * 圈内 0/7–9 仍不产出（不是本项目的指法/弦号写法，通常是段落号或题号的一部分被误圈）。
 */
data class OmrCircledStringNumber(
    /** 弦号 5 或 6。 */
    val stringNumber: Int,
    val centerX: Double,
    val centerY: Double,
    /** 圆圈外接半径（像素）。 */
    val radius: Double,
    val confidence: Double,
    val bbox: PixelRect,
    val systemIndex: Int? = null,
    val noteIndex: Int? = null,
)

/** 一次圈号扫描得到的两个语义通道：左手 1–4 与弦号 5–6（同一次空洞扫描，不重复开销）。 */
data class OmrCircledNumbers(
    val fingerings: List<OmrFingering>,
    val stringNumbers: List<OmrCircledStringNumber>,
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
     * 1–4 的最低分为 0.504、其余数字都分到 0 或 5–9；取 0.45 留一点余量。
     * 第 28 批起 5–6 也作为弦号候选输出（仍须过此门限），0/7–9 才丢弃。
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
 * 环内有数字」的空洞 → 取空洞内不与环连通的墨迹当数字 → 归一化到 5×7 网格与 0–9 模板做软 IoU，
 * 1–4 进 [OmrFingering]，5–6 进 [OmrCircledStringNumber]，0/7–9 丢弃。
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

    /** 纯图像检测（左手 1–4）；给出 [layout] 时按所在五线谱系统的线距收紧尺寸范围。结果按阅读顺序（y 后 x）排序。 */
    fun detect(image: GrayImage, layout: PageLayout? = null): List<OmrFingering> =
        detectCircled(image, layout).fingerings

    /** 只取圈内弦号 5–6 候选；与 [detect] 共用同一次扫描，单独调用会再扫一遍整页。 */
    fun detectStringNumbers(image: GrayImage, layout: PageLayout? = null): List<OmrCircledStringNumber> =
        detectCircled(image, layout).stringNumbers

    /**
     * 纯图像圈号扫描：一次空洞扫描同时产出左手 1–4 与弦号 5–6 两条通道（不自动写入任何音符）。
     * 需要两条通道时用本方法，避免 [detect] 与 [detectStringNumbers] 各扫一遍。
     */
    fun detectCircled(image: GrayImage, layout: PageLayout? = null): OmrCircledNumbers {
        if (image.width == 0 || image.height == 0) return OmrCircledNumbers(emptyList(), emptyList())
        val ink = binarize(image)
        val w = image.width
        val h = image.height

        // 从页面边界泛洪所有「外部」空白；到不了的空白就是被墨迹封闭的内部空洞。
        // 圈号、字母 o/a、空心符头都会形成空洞，后续按尺寸/近方形/环内数字筛。
        // 这样不依赖「圈」是一个独立连通域：圈与谱线、延长线、音符粘在一起时也能找到它的内孔。
        // 空洞扫描抽到 OmrClosedHoleScanner，与圈内右手字母检测共用。
        val out = ArrayList<OmrFingering>()
        val outStrings = ArrayList<OmrCircledStringNumber>()
        for (hole in OmrClosedHoleScanner.holes(ink, w, h)) {
            val bx0 = hole.x0
            val by0 = hole.y0
            val bw = hole.width
            val bh = hole.height
            val area = hole.area
            if (bw < config.minDiameterPx || bh < config.minDiameterPx) continue
            if (bw > config.maxDiameterPx || bh > config.maxDiameterPx) continue
            val aspect = bw.toDouble() / bh.toDouble()
            if (aspect < config.minAspect || aspect > config.maxAspect) continue
            val fill = area.toDouble() / (bw.toDouble() * bh.toDouble())
            if (fill < config.minHoleRatio || fill > config.maxHoleFill) continue

            val cx = hole.centerX
            val cy = hole.centerY
            val system = nearestNotationSystem(cy, layout)
            if (system != null) {
                val pitch = system.linePitchPx
                if (pitch > 0.0) {
                    val diameter = (bw + bh) / 2.0
                    if (diameter < pitch * config.pitchDiameterMin || diameter > pitch * config.pitchDiameterMax) continue
                }
            }

            // 空洞范围内与 bbox 边界连通的墨迹属于圈/谱线等外部结构；
            // 连不到边界的墨迹才是环内数字（数字不碰圈）。
            val digit = OmrClosedHoleScanner.innerInk(ink, w, h, hole)
            if (digit.size / 2 < config.minDigitArea) continue
            val digitHit = classifyDigit(Hole(area, bw, bh, digit)) ?: continue
            if (digitHit.confidence < config.minDigitConfidence) continue

            // 洞的 bbox 是圈内沿；向外补 2 px 近似圈外沿（仅用于展示框/半径，不参与判定）。
            val grow = 2
            val left = (bx0 - grow).coerceAtLeast(0)
            val top = (by0 - grow).coerceAtLeast(0)
            val right = (hole.x1 + 1 + grow).coerceAtMost(w)
            val bottom = (hole.y1 + 1 + grow).coerceAtMost(h)
            val radius = ((right - left) + (bottom - top)) / 4.0
            val box = PixelRect(left, top, right, bottom)
            when (val digit = digitHit.digit) {
                in 1..4 -> out += OmrFingering(
                    finger = digit,
                    centerX = cx,
                    centerY = cy,
                    radius = radius,
                    confidence = digitHit.confidence,
                    bbox = box,
                    systemIndex = system?.index,
                )
                5, 6 -> outStrings += OmrCircledStringNumber(
                    stringNumber = digit,
                    centerX = cx,
                    centerY = cy,
                    radius = radius,
                    confidence = digitHit.confidence,
                    bbox = box,
                    systemIndex = system?.index,
                )
            }
        }
        out.sortWith(compareBy<OmrFingering>({ it.centerY }, { it.centerX }))
        outStrings.sortWith(compareBy<OmrCircledStringNumber>({ it.centerY }, { it.centerX }))
        return OmrCircledNumbers(out, outStrings)
    }

    /**
     * 检测并按位置把候选指法挂到最近的音符（同系统、水平距离 ≤ [OmrFingeringConfig.matchMaxPitchDistance]
     * × 线距）。[notes] 下标写入 [OmrFingering.noteIndex]；挂不上的保留为未匹配候选。
     */
    fun detectForReading(image: GrayImage, layout: PageLayout, notes: List<OmrNotatedNote>): List<OmrFingering> {
        return detectCircledForReading(image, layout, notes).fingerings
    }

    /**
     * 与 [detectForReading] 相同，但一次扫描同时挂接两条通道（左手 1–4 与弦号 5–6）。
     * 每类候选各自按「同系统、水平距离 ≤ [OmrFingeringConfig.matchMaxPitchDistance] × 线距」
     * 找最近音符；挂不上的保留为未匹配候选。
     */
    fun detectCircledForReading(
        image: GrayImage,
        layout: PageLayout,
        notes: List<OmrNotatedNote>,
    ): OmrCircledNumbers {
        val circled = detectCircled(image, layout)
        if (notes.isEmpty()) return circled
        fun nearestNoteIndex(c: Double): Int {
            var best = -1
            var bestDx = Double.MAX_VALUE
            for ((i, note) in notes.withIndex()) {
                val sysIndex = note.systemIndex ?: continue
                val sys = layout.systemAt(sysIndex) ?: continue
                if (sys.kind != StaffKind.NOTATION) continue
                val dx = abs(note.notehead.centroidX - c)
                if (dx > sys.linePitchPx * config.matchMaxPitchDistance) continue
                if (dx < bestDx) {
                    bestDx = dx
                    best = i
                }
            }
            return best
        }
        val fingerings = circled.fingerings.map { c ->
            val best = nearestNoteIndex(c.centerX)
            if (best >= 0) c.copy(systemIndex = notes[best].systemIndex, noteIndex = best) else c
        }
        val stringNumbers = circled.stringNumbers.map { c ->
            val best = nearestNoteIndex(c.centerX)
            if (best >= 0) c.copy(systemIndex = notes[best].systemIndex, noteIndex = best) else c
        }
        return OmrCircledNumbers(fingerings, stringNumbers)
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

    private data class Digit(val digit: Int, val confidence: Double)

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

    /**
     * 把空洞内暗像素归一化成 5×7 网格，与 0–9 模板做软 IoU（模板与分类在 [OmrCircleDigits]，
     * 与圈内右手字母的数字复核共用）；只产出 1–6（1–4 左手、5–6 弦号），0/7–9 分对后丢弃。
     */
    private fun classifyDigit(hole: Hole): Digit? {
        val hit = OmrCircleDigits.classify(hole.digitPixels, hole.holeWidth, hole.holeHeight, config.minDigitArea)
            ?: return null
        if (hit.digit !in 1..6) return null
        return Digit(hit.digit, hit.confidence)
    }
}
