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
 * 识别未圈的小写字母，以及小圆圈里的 p/i/m/a（规格 §6.3.2，结果 `circled=true`，见
 * [OmrRightHandFingeringConfig.detectCircledLetters]）；圈内数字 1–4 由 [OmrFingeringDetector]
 * 处理，圈内其它数字与未圈数字不在本类输出范围内。
 * 它也不区分「指法 p」与「力度记号 p」：两者字形一样，必须由人在校对页确认。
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
    /** 是否画在小圆圈里（规格 §6.3.2「圆形区域内的字形识别为 1–4 或 p/i/m/a」）；未圈字母为 false。 */
    val circled: Boolean = false,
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
     * 贴着符梁（[detachBeamRuns] 分离出来）的字母被削掉了接触行，模板比对只比字形
     * 仍存在的顶部若干行（见 [classifyLetter]），分数与未削字形不可直接比较。
     */
    val minDetachedLetterConfidence: Double = 0.54,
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
    /**
     * 谱表外贴着符梁的字母会和符梁合成一个大连通域而被尺寸门限丢弃。打开后在连通域
     * 之前把谱表外、长度 ≥ [beamRunLengthPitches] × 线距的水平墨迹行程（符梁）擦掉，
     * 并上下各扩一行（接触行通常就是字母与符梁的接缝），让字母重新独立出来。
     * 加线实测约 1.7–1.8 × 线距，阈值取 2.0 不会误擦加线；谱线在五条线之间，不参与。
     */
    val detachBeamRuns: Boolean = true,
    val beamRunLengthPitches: Double = 2.0,
    /**
     * 贴着**符干**的字母同理：谱表外一根竖直符干（长度 ≥ [stemRunLengthPitches] × 线距）
     * 会和字母合成一个大连通域。打开后在连通域之前把谱表外、又细又长的竖直墨迹行程擦掉
     * 并记到 stemMask（只擦符干本身所在列，字母自己的竖笔最长约 1.8 × 线距，不会被擦）。
     * 与符梁不同，符干是竖着擦的，字母被削掉的是一侧的窄条而不是顶部整行，所以这类字形
     * 仍按完整字形分类（不套用 [minDetachedLetterConfidence] 与贴梁尺寸门限）。
     */
    val detachStemRuns: Boolean = true,
    /** 竖直符干的最短长度（× 线距）；必须大于字母自身的最大高度（实测 ≤1.8，默认取 2.2）。 */
    val stemRunLengthPitches: Double = 2.2,
    /**
     * 竖直符干的最大宽度（× 线距）。真实符干 1–4 px（约 0.05–0.2 × 线距）；
     * 更宽的竖块（边框、粗括号、大号标题竖笔）不擦，避免把它们切出假字形。
     */
    val stemRunMaxWidthPitches: Double = 0.35,
    /**
     * 规格 §6.3.2：圆形区域内的字形也要识别为数字 1–4 或字母 p/i/m/a。
     * 打开后先按封闭空洞找小圆圈（与 [OmrFingeringDetector] 同一套空洞法，圆圈沾着谱线也能找到内孔），
     * 再把环内墨迹与同一套 20×12 模板比对，只产出 p/i/m/a。模板里数字 0–9、罗马数字、f/l/t 是
     * 拒绝类，所以圈内弦号数字不会被认成字母。
     */
    val detectCircledLetters: Boolean = true,
    /**
     * 圈内字母的模板软 IoU 最低接受值。真实 138 页抽样里，粗体圈号数字 6/2 在字母模板下
     * 只得到 0.54/0.51，把默认值定在 0.55 可挡掉它们；0.45–0.50 只作调试。
     */
    val minCircledLetterConfidence: Double = 0.55,
    /** 圈空洞边长（px）下限；线距门限更紧时会先被线距门限拦下。 */
    val circleMinDiameterPx: Int = 8,
    /** 圈空洞边长相对线距的上下限，与 [OmrFingeringConfig.pitchDiameterMin] / [OmrFingeringConfig.pitchDiameterMax] 同值。 */
    val circleDiameterMinPitches: Double = 0.65,
    val circleDiameterMaxPitches: Double = 2.8,
    /** 圈空洞包围盒的宽高比范围（近方形才是圈）。 */
    val circleMinAspect: Double = 0.72,
    val circleMaxAspect: Double = 1.38,
    /** 圈空洞空白面积占其包围盒的比例范围（环内还要装字母，填充率更低些）。 */
    val circleMinHoleFill: Double = 0.12,
    val circleMaxHoleFill: Double = 0.80,
)

/**
 * 右手字母检测器（T-0507 第 21 批）。
 *
 * 算法：Otsu 二值化 → 谱表外擦掉水平长行程符梁、竖直长行程符干（贴符梁/贴符干字母分离出来）
 * → 整页 8 邻接连通域
 * → 封闭空洞里的圈内字母（规格 §6.3.2，`circled=true`）→
 * → 按最近的 NOTATION 系统线距筛掉与谱线重叠的连通域，保留谱表外、字形大小的连通域 →
 * 把紧贴竖笔上方的小点并入（组成带点的 i）→
 * 把字形等比归一化到 20×12 网格与 168 个字体模板（p/i/m/a 与数字、罗马数字、f/l/t）做软 IoU
 * → 再用字形尺寸/宽高比与平均笔画深度门限收尾。结果按阅读顺序排序。
 *
 * 已知取舍：
 * - 贴着**符梁**的字母由水平长行程擦除找回（第 23 批），贴**符干**的字母由竖直长行程
 *   擦除找回（第 25 批）；贴着加线的仍会漏。符梁擦除会把与符梁重叠的那一两行字母笔画
 *   一并去掉，所以这类字形的宽高比与高度门限放宽（[Glyph.detached]）；符干擦除削掉的
 *   是字母一侧的窄条，按完整字形门限分类。
 * - 圈内字母要求字形完整落在圈的内孔里；字母碰到圆圈（innerInk 会把它当成与圈连通的墨迹）
 *   或圆圈不是封闭的（圆环断口）时会漏。圈内弦号数字因模板拒绝类不会产出字母。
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
        require(config.minDetachedLetterConfidence in 0.0..1.0) {
            "minDetachedLetterConfidence 须在 0..1：${config.minDetachedLetterConfidence}"
        }
        require(config.maxMeanStrokeDepthPitchRatio > 0.0) { "maxMeanStrokeDepthPitchRatio 必须为正" }
        require(config.matchMaxPitchDistance > 0.0) { "matchMaxPitchDistance 必须为正" }
        require(config.matchMaxVerticalPitches > 0.0) { "matchMaxVerticalPitches 必须为正" }
        require(config.beamRunLengthPitches > 1.75) {
            "beamRunLengthPitches 须大于加线宽度（约 1.75 × 线距）：${config.beamRunLengthPitches}"
        }
        require(config.stemRunLengthPitches >= 2.0) {
            "stemRunLengthPitches 须不小于 2.0（大于字母自身高度约 1.8）：${config.stemRunLengthPitches}"
        }
        require(config.stemRunMaxWidthPitches > 0.0) {
            "stemRunMaxWidthPitches 必须为正：${config.stemRunMaxWidthPitches}"
        }
        require(config.minCircledLetterConfidence in 0.0..1.0) {
            "minCircledLetterConfidence 须在 0..1：${config.minCircledLetterConfidence}"
        }
        require(config.circleMinDiameterPx >= 3) { "circleMinDiameterPx 至少为 3：${config.circleMinDiameterPx}" }
        require(config.circleDiameterMaxPitches > config.circleDiameterMinPitches) {
            "circleDiameterMaxPitches 须大于 circleDiameterMinPitches"
        }
        require(config.circleMinAspect > 0.0 && config.circleMaxAspect > config.circleMinAspect) {
            "circleMinAspect/circleMaxAspect 须为正且后者更大"
        }
        require(config.circleMinHoleFill in 0.0..1.0 && config.circleMaxHoleFill in config.circleMinHoleFill..1.0) {
            "circleMinHoleFill/circleMaxHoleFill 须在 0..1 且后者不小于前者"
        }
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
        val exteriorPitch = exteriorRowPitch(h, systems)
        val beamMask = BooleanArray(total)
        if (config.detachBeamRuns) eraseBeamRuns(ink, beamMask, w, h, exteriorPitch)
        val stemMask = BooleanArray(total)
        if (config.detachStemRuns) eraseStemRuns(ink, stemMask, w, h, exteriorPitch)
        // 规格 §6.3.2 的「圆形区域内的字形」：先在封闭空洞里找圈内字母；这些圆圈与环内字形
        // 在后面的连通域扫描里不再重复产出（见 belongsToCircledMark）。
        val circled = if (config.detectCircledLetters) detectCircledLetters(ink, w, h, systems) else emptyList()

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
            if (circled.isNotEmpty() && belongsToCircledMark(x0, y0, x1 + 1, y1 + 1, circled)) continue
            val hit = nearestNotationSystem(y0, y1 + 1, systems) ?: continue
            val pitch = hit.system.linePitchPx
            if (pitch <= 0.0) continue
            val smallDot = bw <= config.dotMaxSizePitches * pitch &&
                bh <= config.dotMaxSizePitches * pitch &&
                area <= config.dotMaxArea
            if (smallDot) {
                // 贴着符梁的小点多半是符梁擦除后的残角（符梁端头），不是 i 的点，不能用来合并。
                // 贴着符干的点同理（断奏点/附点落在符干旁），也不能当 i 的点。
                val dotDetached = (config.detachBeamRuns && touchesMask(beamMask, w, h, x0, y0, x1 + 1, y1 + 1)) ||
                    (config.detachStemRuns && touchesMask(stemMask, w, h, x0, y0, x1 + 1, y1 + 1))
                dots += Dot(x0, y0, x1 + 1, y1 + 1, area, queue.copyOf(tail), dotDetached)
                continue
            }
            if (bh < config.minHeightPitches * pitch || bh > config.maxHeightPitches * pitch) continue
            if (bw < config.minWidthPitches * pitch || bw > config.maxWidthPitches * pitch) continue
            if (area < config.minGlyphArea) continue
            if (bw > config.maxFlatAspect * max(bh, 1)) continue
            val detached = config.detachBeamRuns && touchesMask(beamMask, w, h, x0, y0, x1 + 1, y1 + 1)
            val stemCut = config.detachStemRuns && touchesMask(stemMask, w, h, x0, y0, x1 + 1, y1 + 1)
            glyphs += Glyph(
                x0, y0, x1 + 1, y1 + 1, area, hit.system.index, pitch, queue.copyOf(tail), false, detached, stemCut,
            )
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
                if (d.detached) continue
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
        for (c in circled) out += c.result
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
            val letterHit = classifyLetter(
                mask, gw, gh,
                if (g.detached) config.minDetachedLetterConfidence else config.minLetterConfidence,
                g.detached,
            ) ?: continue
            if (letterHit.letter == "i" && !g.hasDot) continue
            if (!passesSizeGate(letterHit.letter, gw, gh, g.pitch, g.detached)) continue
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

    /** 圈内右手字母候选：结果本身 + 它所在空洞（用于在连通域扫描时排掉重复字形）。 */
    private class CircledLetter(val result: OmrRightHandFingering, val hole: OmrClosedHole)

    /**
     * 找「小圆圈 + 环内字母」（规格 §6.3.2「圆形区域内的字形识别为 1–4 或 p/i/m/a」）。
     *
     * 用与圈号数字相同的封闭空洞法：圆圈常沾着谱线/符干，整块连通域会很大，但内孔仍封闭。
     * 环内墨迹与未圈字母走同一套 20×12 模板与拒绝类（数字 0–9、罗马数字、f/l/t），所以圈内
     * 弦号数字不会被认成字母。内字形必须完整落在空洞里（碰到圈时 innerInk 取不到它，会漏）。
     */
    private fun detectCircledLetters(
        ink: BooleanArray,
        w: Int,
        h: Int,
        systems: List<StaffSystem>,
    ): List<CircledLetter> {
        val out = ArrayList<CircledLetter>()
        for (hole in OmrClosedHoleScanner.holes(ink, w, h)) {
            val bw = hole.width
            val bh = hole.height
            if (bw < config.circleMinDiameterPx || bh < config.circleMinDiameterPx) continue
            val aspect = bw.toDouble() / bh.toDouble()
            if (aspect < config.circleMinAspect || aspect > config.circleMaxAspect) continue
            val fill = hole.area.toDouble() / (bw.toDouble() * bh.toDouble())
            if (fill < config.circleMinHoleFill || fill > config.circleMaxHoleFill) continue
            // 圈内字母应排在谱表外（音符上方/下方）；与谱线竖直重叠的空洞不算。
            val hit = nearestNotationSystem(hole.y0, hole.y1 + 1, systems) ?: continue
            val pitch = hit.system.linePitchPx
            if (pitch <= 0.0) continue
            val diameter = (bw + bh) / 2.0
            if (diameter < pitch * config.circleDiameterMinPitches ||
                diameter > pitch * config.circleDiameterMaxPitches
            ) continue

            val pixels = OmrClosedHoleScanner.innerInk(ink, w, h, hole)
            val area = pixels.size / 2
            if (area < config.minGlyphArea) continue
            var minX = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var minY = Int.MAX_VALUE
            var maxY = Int.MIN_VALUE
            for (i in 0 until area) {
                val x = pixels[2 * i]
                val y = pixels[2 * i + 1]
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
            val gw = maxX - minX + 1
            val gh = maxY - minY + 1
            if (gw <= 0 || gh <= 0) continue
            // 内字形要比空洞小一圈：贴着圈/被圈切掉一截的不算。
            if (gw >= bw || gh >= bh) continue
            // 圈内字母比圈小，尺寸门限只做基本合理性检查（相对线距）。
            if (gh < 0.25 * pitch || gh > 1.8 * pitch) continue
            if (gw < 0.06 * pitch || gw > 2.3 * pitch) continue

            val mask = BooleanArray(gw * gh)
            for (i in 0 until area) {
                val x = pixels[2 * i] - minX
                val y = pixels[2 * i + 1] - minY
                if (x in 0 until gw && y in 0 until gh) mask[y * gw + x] = true
            }
            val letterHit = classifyLetter(
                mask, gw, gh,
                config.minCircledLetterConfidence,
                topAnchored = false,
            ) ?: continue
            // 'i' 必须有独立的点；只剩一根竖笔不算。
            if (letterHit.letter == "i" && countInkComponents(mask, gw, gh) < 2) continue
            if (meanStrokeDepth(mask, gw, gh) > config.maxMeanStrokeDepthPitchRatio * pitch) continue
            // 圈内数字复核：真实粗体圈号（弦号 1–6）在 20×12 字母模板下可能像 a
            // （实测 6→a 0.54、2→a 0.51），用 5×7 数字模板再分一次，数字得分不低于字母就按数字拒绝。
            // 'i' 例外：它必须有独立的点（两个连通域），而数字 1 是单连通域，两者不冲突。
            val digitHit = OmrCircleDigits.classify(pixels, bw, bh, config.minGlyphArea)
            if (digitHit != null && !(letterHit.letter == "i" && digitHit.digit == 1) &&
                digitHit.confidence >= letterHit.confidence
            ) continue

            // 展示框取圈外沿（洞 bbox 外扩 2 px），中心取圈心；挂接按中心。
            val grow = 2
            val left = (hole.x0 - grow).coerceAtLeast(0)
            val top = (hole.y0 - grow).coerceAtLeast(0)
            val right = (hole.x1 + 1 + grow).coerceAtMost(w)
            val bottom = (hole.y1 + 1 + grow).coerceAtMost(h)
            out += CircledLetter(
                OmrRightHandFingering(
                    letter = letterHit.letter,
                    centerX = hole.centerX,
                    centerY = hole.centerY,
                    confidence = letterHit.confidence,
                    bbox = PixelRect(left, top, right, bottom),
                    systemIndex = hit.system.index,
                    noteIndex = null,
                    circled = true,
                ),
                hole,
            )
        }
        return out
    }

    /**
     * 这个连通域是不是某个已检出圈内字母的一部分：
     * - 环内字形/点：包围盒落在空洞内；
     * - 圆圈本身：包围盒包住整个空洞。
     */
    private fun belongsToCircledMark(x0: Int, y0: Int, x1: Int, y1: Int, circled: List<CircledLetter>): Boolean {
        for (c in circled) {
            val hole = c.hole
            if (x0 >= hole.x0 && y0 >= hole.y0 && x1 <= hole.x1 + 1 && y1 <= hole.y1 + 1) return true
            if (x0 <= hole.x0 && y0 <= hole.y0 && x1 >= hole.x1 + 1 && y1 >= hole.y1 + 1) return true
        }
        return false
    }

    /** 掩码里的 8 邻接墨迹连通域个数（圈内 'i' 的点与竖笔应是两个）。 */
    private fun countInkComponents(mask: BooleanArray, w: Int, h: Int): Int {
        val seen = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        var components = 0
        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            components++
            var head = 0
            var tail = 0
            seen[start] = true
            queue[tail++] = start
            while (head < tail) {
                val p = queue[head++]
                val y = p / w
                val x = p - y * w
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until h) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until w) continue
                        val n = ny * w + nx
                        if (mask[n] && !seen[n]) {
                            seen[n] = true
                            queue[tail++] = n
                        }
                    }
                }
            }
        }
        return components
    }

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
        /** 是否贴着刚被擦掉的符梁；这类字形被削掉接触行，宽高/高度门限放宽。 */
        val detached: Boolean,
        /** 是否贴着刚被擦掉的符干（第 25 批）：削掉的是一侧窄条，仍按完整字形门限分类。 */
        val stemCut: Boolean,
    )

    private class Dot(
        val x0: Int,
        val y0: Int,
        val x1: Int,
        val y1: Int,
        val area: Int,
        val pixels: IntArray,
        val detached: Boolean,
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

    private fun passesSizeGate(letter: String, w: Int, h: Int, pitch: Double, cropped: Boolean): Boolean {
        val wf = w / pitch
        val hf = h / pitch
        val aspect = w.toDouble() / h.toDouble()
        return when (letter) {
            // 贴着符梁被擦掉接触行后：高度下限降到 0.55–0.85 × 线距，宽高比上限相应放宽。
            // 贴符梁的 i 如果又窄又高（宽 <0.32、高 >1.5 × 线距），多半是符干 + 上方点号，
            // 不是字母 i（真实字母 i 的点与竖笔加在一起宽 0.35–0.5、高 1.1–1.65）。
            "i" -> !(cropped && wf < 0.32 && hf > 1.5) &&
                wf in 0.18..0.62 && hf in (if (cropped) 0.85 else 1.15)..1.8
            "a" -> wf in 0.45..1.2 && hf in (if (cropped) 0.55 else 0.75)..1.35 &&
                aspect in 0.5..(if (cropped) 1.4 else 1.05)
            "m" -> wf in 0.85..1.75 && hf in (if (cropped) 0.55 else 0.75)..1.35 &&
                aspect in 1.05..(if (cropped) 2.6 else 1.9)
            "p" -> wf in 0.45..1.15 && hf in (if (cropped) 0.75 else 1.0)..1.8 &&
                aspect in 0.4..(if (cropped) 1.2 else 0.95)
            else -> false
        }
    }

    /**
     * 把谱表外、长度 ≥ [OmrRightHandFingeringConfig.beamRunLengthPitches] × 线距的
     * 水平墨迹行程（符梁）连同其上下各一行从 [ink] 里擦掉，并记到 [beamMask]。
     *
     * 只在「离最近 NOTATION 系统谱表外、且在搜索边距内」的行上做：谱表内的五条谱线、
     * 谱线之间的区域都不动，所以不会动到谱线本身。先扫完整页再统一擦，避免同一符梁的
     * 下一行被上一行扩行后切碎、残留断片。
     */
    private fun eraseBeamRuns(
        ink: BooleanArray,
        beamMask: BooleanArray,
        w: Int,
        h: Int,
        rowPitch: DoubleArray,
    ) {
        val runs = ArrayList<IntArray>() // y, x0, x1
        for (y in 0 until h) {
            val pitch = rowPitch[y]
            if (pitch <= 0.0) continue
            val limit = config.beamRunLengthPitches * pitch
            val row = y * w
            var x = 0
            while (x < w) {
                if (!ink[row + x]) {
                    x++
                    continue
                }
                var e = x + 1
                while (e < w && ink[row + e]) e++
                if (e - x > limit) runs.add(intArrayOf(y, x, e))
                x = e
            }
        }
        // 只擦「竖着连成至少 3 行」的水平长行程（符梁的厚度特征）。单行长行程常是斜体文字的
        // 连笔、重音/装饰横线（例如 "Tamulionis" 的连笔在 Otsu 图里恰好 41 px），
        // 若也擦掉会把文字切成片段、产生假字母（实测）。真实符梁厚 4–10 行且相邻行重叠。
        for (i in runs.indices) {
            val a = runs[i]
            var bandRows = 0
            val yLo = max(0, a[0] - 3)
            val yHi = min(h - 1, a[0] + 3)
            for (yy in yLo..yHi) {
                var hit = false
                for (j in runs.indices) {
                    val b = runs[j]
                    if (b[0] != yy) continue
                    val overlap = min(a[2], b[2]) - max(a[1], b[1])
                    val shorter = min(a[2] - a[1], b[2] - b[1])
                    if (overlap * 2 >= shorter) {
                        hit = true
                        break
                    }
                }
                if (hit) bandRows++
            }
            if (bandRows < 3) continue
            val y = a[0]
            val x0 = a[1]
            val x1 = a[2]
            for (yy in max(0, y - 1)..min(h - 1, y + 1)) {
                if (rowPitch[yy] <= 0.0) continue
                val row = yy * w
                for (x in x0 until x1) {
                    ink[row + x] = false
                    beamMask[row + x] = true
                }
            }
        }
    }

    /**
     * 谱表外每一行「离最近 NOTATION 系统」的线距（× 像素）；谱表内或超出搜索边距的行记 0。
     * 谱线有厚度：最上/最下一条谱线的墨迹（含 1 px 抗锯齿边）也算作谱表内，否则会把谱线
     * 最外一行当成长行程擦掉，把加线/变音记号从谱线上切下来。
     */
    private fun exteriorRowPitch(h: Int, systems: List<StaffSystem>): DoubleArray {
        val rowPitch = DoubleArray(h)
        for (y in 0 until h) {
            var best: StaffSystem? = null
            var bestDist = Double.MAX_VALUE
            for (s in systems) {
                val topEdge = s.topLineY - s.lines.first().thickness / 2.0 - 1.0
                val bottomEdge = s.bottomLineY + s.lines.last().thickness / 2.0 + 1.0
                val d = when {
                    y < topEdge -> topEdge - y
                    y > bottomEdge -> y - bottomEdge
                    else -> {
                        best = null
                        bestDist = -1.0
                        break
                    }
                }
                if (d < bestDist) {
                    bestDist = d
                    best = s
                }
            }
            if (bestDist < 0.0) continue
            val s = best ?: continue
            if (s.linePitchPx <= 0.0) continue
            if (bestDist > s.linePitchPx * config.systemSearchMarginPitches) continue
            rowPitch[y] = s.linePitchPx
        }
        return rowPitch
    }

    /**
     * 把谱表外、长度 ≥ [OmrRightHandFingeringConfig.stemRunLengthPitches] × 线距、
     * 宽度 ≤ [OmrRightHandFingeringConfig.stemRunMaxWidthPitches] × 线距的竖直墨迹行程
     * （符干）连同左右/上下各 1 px 从 [ink] 里擦掉，并记到 [stemMask]。
     *
     * 只按「同一列里连续墨迹」找：谱表内的行不参与，所以谱线（水平的）、加线（水平短行程）
     * 都不会被这套逻辑擦到。相邻列上竖直重叠的行程合并成一组，组宽超过门限的（粗括号、
     * 页面边框等）整组不擦。
     */
    private fun eraseStemRuns(
        ink: BooleanArray,
        stemMask: BooleanArray,
        w: Int,
        h: Int,
        rowPitch: DoubleArray,
    ) {
        val xs = ArrayList<Int>()
        val y0s = ArrayList<Int>()
        val y1s = ArrayList<Int>()
        val pitches = ArrayList<Double>()
        for (x in 0 until w) {
            var y = 0
            while (y < h) {
                val pitch = rowPitch[y]
                if (pitch <= 0.0 || !ink[y * w + x]) {
                    y++
                    continue
                }
                var e = y + 1
                while (e < h && rowPitch[e] > 0.0 && ink[e * w + x]) e++
                if (e - y >= config.stemRunLengthPitches * pitch) {
                    xs.add(x); y0s.add(y); y1s.add(e); pitches.add(pitch)
                }
                y = e
            }
        }
        if (xs.isEmpty()) return
        // 相邻列、竖直重叠的行程并成一组（同一根符干在多列上都有长行程）。
        val parent = IntArray(xs.size) { it }
        fun find(a: Int): Int {
            var r = a
            while (parent[r] != r) r = parent[r]
            var c = a
            while (parent[c] != c) {
                val n = parent[c]
                parent[c] = r
                c = n
            }
            return r
        }
        for (i in xs.indices) {
            for (j in i + 1 until xs.size) {
                if (xs[j] != xs[i] + 1) continue
                val overlap = min(y1s[i], y1s[j]) - max(y0s[i], y0s[j])
                val shorter = min(y1s[i] - y0s[i], y1s[j] - y0s[j])
                if (overlap * 2 >= shorter) {
                    val ri = find(i)
                    val rj = find(j)
                    if (ri != rj) parent[ri] = rj
                }
            }
        }
        val groupMinX = HashMap<Int, Int>()
        val groupMaxX = HashMap<Int, Int>()
        val groupPitch = HashMap<Int, Double>()
        for (i in xs.indices) {
            val r = find(i)
            groupMinX[r] = min(groupMinX[r] ?: xs[i], xs[i])
            groupMaxX[r] = max(groupMaxX[r] ?: xs[i], xs[i])
            if (!groupPitch.containsKey(r)) groupPitch[r] = pitches[i]
        }
        for (i in xs.indices) {
            val r = find(i)
            val pitch = groupPitch.getValue(r)
            val width = groupMaxX.getValue(r) - groupMinX.getValue(r) + 1
            if (width > config.stemRunMaxWidthPitches * pitch) continue
            val xa = max(0, xs[i] - 1)
            val xb = min(w - 1, xs[i] + 1)
            val ya = max(0, y0s[i] - 1)
            val yb = min(h - 1, y1s[i])
            for (yy in ya..yb) {
                if (rowPitch[yy] <= 0.0) continue
                val row = yy * w
                for (x in xa..xb) {
                    ink[row + x] = false
                    stemMask[row + x] = true
                }
            }
        }
    }

    /** 字形包围盒（[x0,x1) × [y0,y1)）四周一圈是否碰到被擦掉的符梁/符干。 */
    private fun touchesMask(mask: BooleanArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        val ya = max(0, y0 - 1)
        val yb = min(h - 1, y1)
        for (x in x0 until x1) {
            if (mask[ya * w + x]) return true
            if (mask[yb * w + x]) return true
        }
        val xa = max(0, x0 - 1)
        val xb = min(w - 1, x1)
        for (y in y0 until y1) {
            if (mask[y * w + xa]) return true
            if (mask[y * w + xb]) return true
        }
        return false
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

    /**
     * 等比缩放到 20×12 网格并累加覆盖率（与模板生成同一算法）。
     * [topAnchored] 时垂直方向贴顶（不再垂直居中），供被符梁削掉底部接触行的字形使用；
     * 返回的实际占用行数见 [gridRowsUsed]。
     */
    private fun normalizeGrid(mask: BooleanArray, w: Int, h: Int, topAnchored: Boolean = false): FloatArray {
        val scale = max(w.toDouble() / OmrRightHandLetterTemplates.GRID_W, h.toDouble() / OmrRightHandLetterTemplates.GRID_H)
        val offsetX = (OmrRightHandLetterTemplates.GRID_W - w / scale) / 2.0
        val offsetY = if (topAnchored) 0.0 else (OmrRightHandLetterTemplates.GRID_H - h / scale) / 2.0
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

    /**
     * 贴顶归一化时字形完整占用的网格行数（1..GRID_H）。用 floor：只比「整行都在」的
     * 顶部行，底部被符梁覆盖的不完整行不参与比对。
     */
    private fun gridRowsUsed(w: Int, h: Int): Int {
        val scale = max(w.toDouble() / OmrRightHandLetterTemplates.GRID_W, h.toDouble() / OmrRightHandLetterTemplates.GRID_H)
        return kotlin.math.floor(h / scale).toInt().coerceIn(1, OmrRightHandLetterTemplates.GRID_H)
    }

    private fun classifyLetter(
        mask: BooleanArray,
        w: Int,
        h: Int,
        minConfidence: Double,
        topAnchored: Boolean,
    ): LetterHit? {
        if (w <= 0 || h <= 0) return null
        val grid = normalizeGrid(mask, w, h, topAnchored)
        // 贴符梁字形只比仍存在的顶部行，底部被符梁覆盖的行不与模板比较（否则必然扣分）。
        val rows = if (topAnchored) gridRowsUsed(w, h) else OmrRightHandLetterTemplates.GRID_H
        val cols = OmrRightHandLetterTemplates.GRID_W
        var bestLetter = ""
        var bestScore = 0.0
        for (t in OmrRightHandLetterTemplates.ALL) {
            var inter = 0.0
            var union = 0.0
            for (y in 0 until rows) {
                val off = y * cols
                for (x in 0 until cols) {
                    val i = off + x
                    val v = grid[i].toDouble()
                    val u = t.coverage[i].toDouble()
                    inter += min(v, u)
                    union += max(v, u)
                }
            }
            val score = if (union <= 0.0) 0.0 else inter / union
            if (score > bestScore) {
                bestScore = score
                bestLetter = t.letter
            }
        }
        if (bestScore < minConfidence) return null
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
