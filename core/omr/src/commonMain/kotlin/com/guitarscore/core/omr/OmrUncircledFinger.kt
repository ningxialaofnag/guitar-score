package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 未圈数字 0–4 的左手手指候选（T-0507 第 29 批，ADR-016）。
 *
 * 真实出版吉他谱普遍用**未圈数字 0–4**标左手手指（0=空弦、1=食指…4=小指），
 * 与圈号 1–6 的弦号/指法语义相反（ADR-013）；项目排版规格 F-07 则把左手指写成圈号。
 * 本类只做「未圈数字」这一种字形，作为候选产出，**绝不自动写入音符**：
 * 最终是否采用由校对页人工确认（1–4 写 `left_finger`；0 代表空弦，契约里用 `left_finger = null` 表示）。
 *
 * 与 [OmrFingeringDetector] 的圈号通道互斥：落在圆圈空洞里的数字由圈号通道产出，
 * 这里跳过（[OmrUncircledFingerConfig.excludeCircledDigits]），避免同一标记出现两次。
 *
 * 坐标与 [OmrPageRecognizer.recognize] 里 `modelPage` / [PageLayout] 一致（整页像素，非归一化）。
 * [noteIndex] 指向同一份 [OmrPageReading.notes] 的下标（同系统、横向最近、纵向不超过门限的音符）；
 * 只是候选，最终用哪根弦/哪个品仍由指法算法决定。
 */
data class OmrUncircledFinger(
    /** 0=空弦，1=食指，2=中指，3=无名指，4=小指。 */
    val finger: Int,
    val centerX: Double,
    val centerY: Double,
    /** 与 5×7 数字模板的软 IoU，0..1；越高越像。 */
    val confidence: Double,
    val bbox: PixelRect,
    val systemIndex: Int? = null,
    val noteIndex: Int? = null,
)

/**
 * 一个音符列（第 34 批）：原图坐标里的音符中心 x/y，供相邻字形过滤判断「这个字形是否
 * 正排在某个音符上方」。
 *
 * 出版谱的密集十六分音符指法横向间隔只有约 0.3–1 倍线距，和多位数/小节号/页码/速度标记
 * 的字间间隙无法用间距区分；区别在上下文——真指法直接排在音符列上方（实测 GAPS 页
 * 横向偏差 ≤0.75 倍线距、与音符中心纵向相差 ≥2.5 倍线距），相邻字形也都是数字；小节号
 * 在系统/小节线旁且离音符列太近/太矮，速度与表情文字虽可能横跨音符列，相邻字形却是字母。
 */
data class OmrFingerNoteColumn(
    val x: Double,
    val y: Double,
)

/** 未圈左手数字识别参数；默认值按 300 dpi、线距约 20 px 的印刷谱标定。 */
data class OmrUncircledFingerConfig(
    /**
     * 字形高度相对线距的上下限。真实出版谱指法约 1.3–1.5 倍线距；OSMD/GAPS 渲染页的
     * 数字只有 1.0 倍线距（20 px 线距下高 20 px 的「1」「2」），旧下限 1.05 正好把
     * 所有 20 px 高的字形挡掉——数字 1 召回只有 49%（其余 96%+）的主因（第 32 批降到 0.9）。
     * 倚音的指法跟着小音符一起缩小到 0.85 倍（GAPS g15/g17 实测 17 px），第 33 批再降到 0.8。
     */
    val minHeightPitches: Double = 0.8,
    val maxHeightPitches: Double = 1.9,
    val minWidthPitches: Double = 0.15,
    val maxWidthPitches: Double = 1.15,
    val minGlyphArea: Int = 12,
    /** 5×7 多字体数字模板的最低接受值（只接受 0–4）。 */
    val minDigitConfidence: Double = 0.45,
    /** 平均笔画深度相对线距的上限：粗体拍号/页码会被挡在模板匹配之外（指法数字约 0.074–0.095）。 */
    val maxMeanStrokeDepthPitchRatio: Double = 0.11,
    /**
     * 字形若按 20×12 字母模板最高分是 p/i/m/a（右手字母），就按字母拒绝：小写 p 与数字 0
     * 在 5×7 数字模板下会误判（实测 p→0 0.52）。分数门限与右手字母检测的默认值一致。
     */
    val rejectRightHandLetters: Boolean = true,
    val minRightHandLetterConfidence: Double = 0.54,
    /** 字形离最近五线谱系统内容带之外最多多少倍线距内还考虑（高音符加线可远远超出谱表）。 */
    val systemSearchMarginPitches: Double = 11.0,
    /**
     * 与相邻字形（同为谱表外的字母/数字大小字形）的水平间隙上限（× 线距）。小于该值的
     * 「1」不是指法而是罗马数字/小节号/页码等一组文字的一部分（如 CIX、VII、XII），整组拒绝；
     * 真实指法数字之间横向间隔约 2.5–3 × 线距。设为 ≤0 关闭该门。
     */
    val neighborMaxGapPitches: Double = 1.2,
    /** 相邻字形与候选字形的高度比范围（排除长符干、细谱线、小点）。 */
    val neighborMinHeightRatio: Double = 0.6,
    val neighborMaxHeightRatio: Double = 1.6,
    /**
     * 第 34 批：相邻字形过滤的例外——候选若与某个音符列的水平偏差不超过该值（× 线距），
     * 且纵向偏差在 [neighborNoteColumnMinVerticalPitches]–[neighborNoteColumnMaxVerticalPitches]
     * 倍线距之间，并且相邻字形全是数字、自身置信度过关，就按真指法保留。
     * 设为 ≤0 时永远不做例外（退回第 33 批的整组拒绝）。
     */
    val neighborNoteColumnMaxOffsetPitches: Double = 0.8,
    val neighborNoteColumnMaxVerticalPitches: Double = 14.0,
    /**
     * 第 34 批：例外还要求候选自身与音符列至少相隔该值（× 线距）。小节号印在小节线正上方、
     * 与首个音符中心近乎同高（GAPS 实测 0.85–1.9 倍线距），真指法总在音符/符梁之上（≥2.5 倍）。
     */
    val neighborNoteColumnMinVerticalPitches: Double = 2.0,
    /** 第 34 批：例外候选自身的数字置信度下限（真密集指法实测 ≥0.60；文字误分类多为 0.47–0.55）。 */
    val neighborNoteColumnMinDigitConfidence: Double = 0.6,
    /**
     * 右手指字母小写 i 的点会与竖笔分成两个连通域，只剩竖笔时形似数字 1。打开后，
     * 字形正上方 [dotMaxGapPitches] × 线距内存在孤立小点（[dotMaxSizePitches] × 线距内）
     * 就按 i 拒绝。指法数字上方通常没有这种点。
     */
    val rejectDotAbove: Boolean = true,
    val dotMaxSizePitches: Double = 0.45,
    val dotMaxArea: Int = 80,
    val dotMaxGapPitches: Double = 0.6,
    val dotMaxOffsetPitches: Double = 0.35,
    /**
     * 反复记号的「1.」「2.」：数字右下紧跟一个句点。打开后，字形右侧同一基线附近有孤立
     * 小点就拒绝（真实指法数字不会被句点跟随）。
     */
    val rejectTrailingDot: Boolean = true,
    val trailingDotMaxGapPitches: Double = 0.7,
    /** 句点中心相对字形下沿的允许范围（正=伸到字形下方）。 */
    val trailingDotBelowPitches: Double = 0.2,
    /** 挂接音符的最大水平距离（× 线距），按横向最近归属。 */
    val matchMaxPitchDistance: Double = 2.5,
    /** 挂接音符的最大纵向距离（× 线距）。 */
    val matchMaxVerticalPitches: Double = 8.0,
    /** 圈内数字已由圈号通道产出；打开后跳过落在圆形空洞里的字形，避免重复。 */
    val excludeCircledDigits: Boolean = true,
    /** 圆空洞判定（与 [OmrFingeringConfig] 同一套尺寸/宽高比/填充率）。 */
    val circleMinDiameterPx: Int = 8,
    val circleMinAspect: Double = 0.72,
    val circleMaxAspect: Double = 1.38,
    val circleMinHoleFill: Double = 0.12,
    val circleMaxHoleFill: Double = 0.80,
    val circleDiameterMinPitches: Double = 0.65,
    val circleDiameterMaxPitches: Double = 2.8,
)

/**
 * 未圈左手数字检测器（T-0507 第 29 批）。
 *
 * 算法：Otsu 二值化 → 从页面边界泛洪得到圆形空洞（用于排除圈内数字）→ 整页 8 邻接连通域 →
 * 只保留五线谱系统五条谱线之外、字形尺寸/面积合理的连通域 → 5×7 多字体数字模板软 IoU
 * 取最高分数字（只接受 0–4）→ 平均笔画深度门限 → 上下文过滤（正上方孤立小点按字母 i 拒绝；
 * 水平紧邻同尺寸字形按罗马数字/多位数字拒绝）→ 按阅读顺序输出。结果都是候选，不写入任何音符。
 *
 * 已知取舍：
 * - 只找谱表外的数字（与 [OmrRightHandFingeringDetector] 同一范围）；排在谱表内（两线之间）的
 *   未圈指法不识别。真实出版谱的左手数字排在音符上方/下方的空白里，绝大多数在谱表外。
 * - 贴在符梁/符干/加线上的数字会与它们合成大连通域而被尺寸门限丢掉，本批不做擦除分离。
 * - 与页码/速度记号等粗体数字的区别靠字形高度、笔画深度、上下文过滤与「挂接音符时的横向/纵向
 *   距离」；没有音符可挂接时仍可能保留为未匹配候选，校对页只显示计数、不自动写入。
 * - 复杂度 O(宽×高)（空洞扫描与连通域各一遍）。
 */
class OmrUncircledFingerDetector(
    val config: OmrUncircledFingerConfig = OmrUncircledFingerConfig(),
) {
    init {
        require(config.minHeightPitches > 0.0) { "minHeightPitches 必须为正：${config.minHeightPitches}" }
        require(config.maxHeightPitches > config.minHeightPitches) { "maxHeightPitches 须大于 minHeightPitches" }
        require(config.minWidthPitches > 0.0) { "minWidthPitches 必须为正：${config.minWidthPitches}" }
        require(config.maxWidthPitches > config.minWidthPitches) { "maxWidthPitches 须大于 minWidthPitches" }
        require(config.minGlyphArea > 0) { "minGlyphArea 必须为正：${config.minGlyphArea}" }
        require(config.minDigitConfidence in 0.0..1.0) { "minDigitConfidence 须在 0..1：${config.minDigitConfidence}" }
        require(config.maxMeanStrokeDepthPitchRatio > 0.0) { "maxMeanStrokeDepthPitchRatio 必须为正" }
        require(config.minRightHandLetterConfidence in 0.0..1.0) {
            "minRightHandLetterConfidence 须在 0..1：${config.minRightHandLetterConfidence}"
        }
        require(config.systemSearchMarginPitches > 0.0) { "systemSearchMarginPitches 必须为正" }
        require(config.neighborMaxGapPitches >= 0.0) { "neighborMaxGapPitches 不能为负" }
        require(config.neighborMinHeightRatio > 0.0 && config.neighborMaxHeightRatio > config.neighborMinHeightRatio) {
            "neighborMinHeightRatio/neighborMaxHeightRatio 须为正且后者更大"
        }
        require(config.neighborNoteColumnMaxOffsetPitches >= 0.0) {
            "neighborNoteColumnMaxOffsetPitches 不能为负"
        }
        require(config.neighborNoteColumnMaxVerticalPitches > 0.0) {
            "neighborNoteColumnMaxVerticalPitches 必须为正"
        }
        require(config.neighborNoteColumnMinVerticalPitches >= 0.0) {
            "neighborNoteColumnMinVerticalPitches 不能为负"
        }
        require(config.neighborNoteColumnMinDigitConfidence in 0.0..1.0) {
            "neighborNoteColumnMinDigitConfidence 须在 0..1：${config.neighborNoteColumnMinDigitConfidence}"
        }
        require(config.dotMaxSizePitches > 0.0) { "dotMaxSizePitches 必须为正" }
        require(config.dotMaxArea > 0) { "dotMaxArea 必须为正" }
        require(config.dotMaxGapPitches >= 0.0) { "dotMaxGapPitches 不能为负" }
        require(config.dotMaxOffsetPitches >= 0.0) { "dotMaxOffsetPitches 不能为负" }
        require(config.trailingDotMaxGapPitches >= 0.0) { "trailingDotMaxGapPitches 不能为负" }
        require(config.trailingDotBelowPitches >= 0.0) { "trailingDotBelowPitches 不能为负" }
        require(config.matchMaxPitchDistance > 0.0) { "matchMaxPitchDistance 必须为正" }
        require(config.matchMaxVerticalPitches > 0.0) { "matchMaxVerticalPitches 必须为正" }
        require(config.circleMinDiameterPx >= 3) { "circleMinDiameterPx 至少为 3：${config.circleMinDiameterPx}" }
        require(config.circleDiameterMaxPitches > config.circleDiameterMinPitches) {
            "circleDiameterMaxPitches 须大于 circleDiameterMinPitches"
        }
        require(config.circleMinAspect > 0.0 && config.circleMaxAspect > config.circleMinAspect) {
            "circleMinAspect/circleMaxAspect 须为正且后者更大"
        }
        require(
            config.circleMinHoleFill in 0.0..1.0 && config.circleMaxHoleFill in config.circleMinHoleFill..1.0,
        ) { "circleMinHoleFill/circleMaxHoleFill 须在 0..1 且后者不小于前者" }
    }

    /**
     * 纯图像检测。结果按 (y, x) 阅读顺序排序；[OmrUncircledFinger.systemIndex] 是离字形
     * 最近的五线谱系统（仅按竖直距离），未经音符挂接时对高加线上的数字可能不准。
     */
    fun detect(
        image: GrayImage,
        layout: PageLayout,
        noteColumns: List<OmrFingerNoteColumn> = emptyList(),
    ): List<OmrUncircledFinger> {
        if (image.width == 0 || image.height == 0) return emptyList()
        val systems = layout.notationSystems()
        if (systems.isEmpty()) return emptyList()
        val ink = OmrGlyphMetrics.otsuInk(image)
        val w = image.width
        val h = image.height
        val total = w * h
        // 圈内数字由圈号通道产出；先记下所有圆形空洞的包围盒，字形落在里面就跳过。
        val circleBoxes = if (config.excludeCircledDigits) circleBoxes(ink, w, h, systems) else emptyList()

        val candidates = ArrayList<Candidate>()
        val neighborGlyphs = ArrayList<NeighborGlyph>() // 谱表外、字形大小的连通域（包围盒下/右开 + 像素）
        val dots = ArrayList<Dot>()
        var queue = IntArray(4096)
        var head = 0
        var tail = 0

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
                if (x > 0 && ink[p - 1]) {
                    ink[p - 1] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p - 1
                }
                if (x < w - 1 && ink[p + 1]) {
                    ink[p + 1] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p + 1
                }
                if (y > 0 && ink[p - w]) {
                    ink[p - w] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p - w
                }
                if (y < h - 1 && ink[p + w]) {
                    ink[p + w] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p + w
                }
                if (x > 0 && y > 0 && ink[p - w - 1]) {
                    ink[p - w - 1] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p - w - 1
                }
                if (x < w - 1 && y > 0 && ink[p - w + 1]) {
                    ink[p - w + 1] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p - w + 1
                }
                if (x > 0 && y < h - 1 && ink[p + w - 1]) {
                    ink[p + w - 1] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p + w - 1
                }
                if (x < w - 1 && y < h - 1 && ink[p + w + 1]) {
                    ink[p + w + 1] = false
                    if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[tail++] = p + w + 1
                }
            }
            val bw = x1 - x0 + 1
            val bh = y1 - y0 + 1
            val hit = nearestNotationSystem(y0, y1 + 1, systems) ?: continue
            val pitch = hit.system.linePitchPx
            if (pitch <= 0.0) continue
            val withinSearch = hit.distance <= pitch * config.systemSearchMarginPitches

            // 收集相邻字形（供上下文过滤）；都在谱表外、搜索边距内。
            if (withinSearch && bh >= config.minHeightPitches * 0.7 * pitch &&
                bh <= config.maxHeightPitches * 1.4 * pitch &&
                bw >= config.minWidthPitches * 0.7 * pitch && bw <= config.maxWidthPitches * 2.5 * pitch
            ) {
                neighborGlyphs += NeighborGlyph(
                    intArrayOf(x0, y0, x1 + 1, y1 + 1),
                    queue.copyOf(area), // 第 34 批：相邻字形要做数字/字母分类，需要像素
                )
            }
            // 孤立小点（字母 i 的点、反复记号「1.」的句点）：可能比候选略超出搜索边距，
            // 所以边距放宽 2.5 倍线距后再收。
            if (hit.distance <= pitch * (config.systemSearchMarginPitches + 2.5) &&
                bw <= config.dotMaxSizePitches * pitch && bh <= config.dotMaxSizePitches * pitch &&
                area <= config.dotMaxArea
            ) {
                dots += Dot(x0, x1 + 1, y0, y1 + 1, pitch)
                continue
            }
            if (!withinSearch) continue

            if (bh < config.minHeightPitches * pitch || bh > config.maxHeightPitches * pitch) continue
            if (bw < config.minWidthPitches * pitch || bw > config.maxWidthPitches * pitch) continue
            if (area < config.minGlyphArea) continue
            if (circleBoxes.isNotEmpty() && insideCircle(x0, y0, x1 + 1, y1 + 1, circleBoxes)) continue
            candidates += Candidate(x0, y0, x1 + 1, y1 + 1, area, pitch, hit.system.index, queue.copyOf(area))
        }

        val out = ArrayList<OmrUncircledFinger>()
        for (c in candidates) {
            val bw = c.x1 - c.x0
            val bh = c.y1 - c.y0
            if (config.rejectDotAbove && hasDotAbove(c, dots, config)) continue
            if (config.rejectTrailingDot && hasTrailingDot(c, dots, config)) continue
            val pairs = IntArray(c.area * 2)
            for (i in 0 until c.area) {
                val p = c.pixels[i]
                val y = p / w
                pairs[2 * i] = p - y * w
                pairs[2 * i + 1] = y
            }
            val mask = BooleanArray(bw * bh)
            for (i in 0 until c.area) {
                val p = c.pixels[i]
                val y = p / w
                val x = p - y * w
                mask[(y - c.y0) * bw + (x - c.x0)] = true
            }
            if (config.rejectRightHandLetters &&
                OmrLetterGlyphClassifier.classify(mask, bw, bh, config.minRightHandLetterConfidence) != null
            ) continue
            val digitHit = OmrCircleDigits.classifyGlyph(pairs, config.minGlyphArea) ?: continue
            if (digitHit.digit !in 0..4) continue
            if (digitHit.confidence < config.minDigitConfidence) continue
            if (OmrGlyphMetrics.meanStrokeDepth(mask, bw, bh) > config.maxMeanStrokeDepthPitchRatio * c.pitch) continue
            if (config.neighborMaxGapPitches > 0.0) {
                val adjacent = adjacentGlyphs(c, neighborGlyphs, config)
                if (adjacent.isNotEmpty()) {
                    // 第 34 批：密集十六分音符的指法横向也是紧挨着的；只有「直接排在音符列上方、
                    // 与音符拉开距离、自身数字置信度高、且相邻字形全是可分类的数字」才按真指法
                    // 放行。速度/表情文字（Andante mosso、con expresion、Brillante 等）的相邻
                    // 字形多半分类不成 0–4，小节号离音符列又太近/太矮，都会被留在这道门外。
                    val allDigits = adjacent.all {
                        isDigitLike(it, w, config.minGlyphArea, config.minDigitConfidence)
                    }
                    val confident = digitHit.confidence >= config.neighborNoteColumnMinDigitConfidence
                    if (!(allDigits && confident && isNearNoteColumn(c, noteColumns, config))) continue
                }
            }

            out += OmrUncircledFinger(
                finger = digitHit.digit,
                centerX = (c.x0 + c.x1) / 2.0,
                centerY = (c.y0 + c.y1) / 2.0,
                confidence = digitHit.confidence,
                bbox = PixelRect(c.x0, c.y0, c.x1, c.y1),
                systemIndex = c.systemIndex,
            )
        }
        out.sortWith(compareBy<OmrUncircledFinger>({ it.centerY }, { it.centerX }))
        return out
    }

    /**
     * 检测并挂到最近音符（与 [OmrRightHandFingeringDetector.detectForReading] 同一套规则：
     * 横向最近、纵向不超过 [OmrUncircledFingerConfig.matchMaxVerticalPitches] × 线距，
     * 且字形须在该音符所在系统的五条线之外）。挂不上的保留 [OmrUncircledFinger.noteIndex] 为 null。
     */
    fun detectForReading(
        image: GrayImage,
        layout: PageLayout,
        notes: List<OmrNotatedNote>,
    ): List<OmrUncircledFinger> {
        val noteColumns = notes.filter { note ->
            val si = note.systemIndex
            si != null && layout.systemAt(si)?.kind == StaffKind.NOTATION
        }.map { OmrFingerNoteColumn(it.notehead.centroidX, it.notehead.centroidY) }
        val candidates = detect(image, layout, noteColumns)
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

    private class Candidate(
        val x0: Int,
        val y0: Int,
        val x1: Int,
        val y1: Int,
        val area: Int,
        val pitch: Double,
        val systemIndex: Int,
        /** 形态分量的绝对像素下标（行优先）。 */
        val pixels: IntArray,
    )

    private class Dot(val x0: Int, val x1: Int, val y0: Int, val y1: Int, val pitch: Double) {
        val centerX: Double get() = (x0 + x1) / 2.0
    }

    /** 同排字形：包围盒（下/右开）+ 形态像素（行优先绝对下标）。 */
    private class NeighborGlyph(val box: IntArray, val pixels: IntArray)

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
        return SystemHit(chosen, bestDist)
    }

    /** 候选字形正上方是否有字母 i 的孤立小点（同一系统、水平偏差与间隙在门限内）。 */
    private fun hasDotAbove(c: Candidate, dots: List<Dot>, config: OmrUncircledFingerConfig): Boolean {
        if (dots.isEmpty()) return false
        val cx = (c.x0 + c.x1) / 2.0
        for (d in dots) {
            if (abs(d.pitch - c.pitch) > 0.5) continue
            if (abs(d.centerX - cx) > config.dotMaxOffsetPitches * c.pitch) continue
            val gap = (c.y0 - d.y1).toDouble()
            if (gap < 0.0 || gap > config.dotMaxGapPitches * c.pitch) continue
            return true
        }
        return false
    }

    /** 候选字形右下是否有反复记号的句点（「1.」「2.」）。 */
    private fun hasTrailingDot(c: Candidate, dots: List<Dot>, config: OmrUncircledFingerConfig): Boolean {
        if (dots.isEmpty()) return false
        val limit = config.trailingDotMaxGapPitches * c.pitch
        val lowY = c.y0 + 0.4 * (c.y1 - c.y0)
        val highY = c.y1 + config.trailingDotBelowPitches * c.pitch
        for (d in dots) {
            if (abs(d.pitch - c.pitch) > 0.5) continue
            val gap = (d.x0 - c.x1).toDouble()
            if (gap < 0.0 || gap > limit) continue
            val cy = (d.y0 + d.y1) / 2.0
            if (cy < lowY || cy > highY) continue
            return true
        }
        return false
    }

    /**
     * 候选字形左右是否紧邻另一个同尺寸字形（罗马数字 CIX/VII/XII、多位小节号/页码等）。
     * 只统计高度与候选相近（[neighborMinHeightRatio]–[neighborMaxHeightRatio] 倍）且与候选
     * 纵向重叠过半的字形；符干过高/谱线过扁的不算。
     */
    private fun adjacentGlyphs(
        c: Candidate,
        glyphs: List<NeighborGlyph>,
        config: OmrUncircledFingerConfig,
    ): List<NeighborGlyph> {
        if (glyphs.isEmpty()) return emptyList()
        val out = ArrayList<NeighborGlyph>()
        val h = c.y1 - c.y0
        val limit = config.neighborMaxGapPitches * c.pitch
        for (g in glyphs) {
            val box = g.box
            if (box[0] == c.x0 && box[1] == c.y0 && box[2] == c.x1 && box[3] == c.y1) continue
            val gh = box[3] - box[1]
            val ratio = gh.toDouble() / h
            if (ratio < config.neighborMinHeightRatio || ratio > config.neighborMaxHeightRatio) continue
            val overlap = min(c.y1, box[3]) - max(c.y0, box[1])
            if (overlap < 0.5 * min(h, gh)) continue
            val gap = when {
                box[2] <= c.x0 -> c.x0 - box[2]
                box[0] >= c.x1 -> box[0] - c.x1
                else -> 0
            }
            if (gap <= limit) out += g
        }
        return out
    }

    /** 相邻字形是否也能按 5×7 数字模板分成 0–4（真指法数字同排时都满足；文字字母大多不满足）。 */
    private fun isDigitLike(g: NeighborGlyph, w: Int, minArea: Int, minConfidence: Double): Boolean {
        val box = g.box
        val bw = box[2] - box[0]
        val bh = box[3] - box[1]
        if (bw <= 0 || bh <= 0 || g.pixels.size < minArea) return false
        val pairs = IntArray(g.pixels.size * 2)
        for (i in g.pixels.indices) {
            val p = g.pixels[i]
            val y = p / w
            pairs[2 * i] = p - y * w
            pairs[2 * i + 1] = y
        }
        val hit = OmrCircleDigits.classifyGlyph(pairs, minArea) ?: return false
        return hit.digit in 0..4 && hit.confidence >= minConfidence
    }

    /**
     * 第 34 批：候选是否直接排在某个音符列上方/下方（供相邻字形过滤的例外使用）。
     * 窗口取得很紧（横向 0.8、纵向至少 2.0 倍线距）：真指法（含十度以上的加线音）都在里面，
     * 而小节号与音符近乎同高、离得近或远都与真指法的窗口不同。
     */
    private fun isNearNoteColumn(
        c: Candidate,
        noteColumns: List<OmrFingerNoteColumn>,
        config: OmrUncircledFingerConfig,
    ): Boolean {
        if (noteColumns.isEmpty() || config.neighborNoteColumnMaxOffsetPitches <= 0.0) return false
        val cx = (c.x0 + c.x1) / 2.0
        val cy = (c.y0 + c.y1) / 2.0
        val dxLimit = config.neighborNoteColumnMaxOffsetPitches * c.pitch
        val dyLimit = config.neighborNoteColumnMaxVerticalPitches * c.pitch
        val dyMin = config.neighborNoteColumnMinVerticalPitches * c.pitch
        for (col in noteColumns) {
            if (abs(col.x - cx) > dxLimit) continue
            val dy = abs(col.y - cy)
            if (dy < dyMin || dy > dyLimit) continue
            return true
        }
        return false
    }

    /** 页面上所有「圆形空洞」的包围盒（下/右开）：与圈号检测同一套尺寸/宽高比/填充率。 */
    private fun circleBoxes(
        ink: BooleanArray,
        w: Int,
        h: Int,
        systems: List<StaffSystem>,
    ): List<IntArray> {
        val boxes = ArrayList<IntArray>()
        for (hole in OmrClosedHoleScanner.holes(ink, w, h)) {
            val bw = hole.width
            val bh = hole.height
            if (bw < config.circleMinDiameterPx || bh < config.circleMinDiameterPx) continue
            val aspect = bw.toDouble() / bh.toDouble()
            if (aspect < config.circleMinAspect || aspect > config.circleMaxAspect) continue
            val fill = hole.area.toDouble() / (bw.toDouble() * bh.toDouble())
            if (fill < config.circleMinHoleFill || fill > config.circleMaxHoleFill) continue
            val hit = nearestNotationSystem(hole.y0, hole.y1 + 1, systems) ?: continue
            val pitch = hit.system.linePitchPx
            if (pitch <= 0.0) continue
            val diameter = (bw + bh) / 2.0
            if (diameter < pitch * config.circleDiameterMinPitches ||
                diameter > pitch * config.circleDiameterMaxPitches
            ) continue
            boxes += intArrayOf(hole.x0, hole.y0, hole.x1 + 1, hole.y1 + 1)
        }
        return boxes
    }

    /** [x0,y0,x1,y1) 是否完整落在某个圆形空洞里（圈内数字的连通域）。 */
    private fun insideCircle(x0: Int, y0: Int, x1: Int, y1: Int, boxes: List<IntArray>): Boolean {
        for (b in boxes) {
            if (x0 >= b[0] && y0 >= b[1] && x1 <= b[2] && y1 <= b[3]) return true
        }
        return false
    }
}
