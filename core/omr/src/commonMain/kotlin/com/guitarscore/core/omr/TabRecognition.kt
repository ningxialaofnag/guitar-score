package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * TAB 识别参数（T-0507B 首批）。长度量纲除特别说明外都以**谱线行距**为单位。
 */
data class TabRecognitionConfig(
    /** 字形质心到最近谱线的垂直距离 ≤ 该值时视为「压在线上」的品位数字。 */
    val onLineToleranceInPitches: Double = 0.4,
    /** 字形（或合并后字形）到最近谱线距离 ≤ 该值时参与 pima/圈号识别（带外缘装饰忽略）。 */
    val annotationMaxDistanceInPitches: Double = 1.8,
    /** 品位数字最小高度（行距）。真实出版谱数字约 0.87–0.93 行距，弦名文字约 0.53 行距。 */
    val minGlyphHeightInPitches: Double = 0.6,
    /** 字形（含合并后的 pima）最大高度。 */
    val maxGlyphHeightInPitches: Double = 1.8,
    /** 基础字形最大宽度；避免长横线/文字行被当成字形（圈号等候选仍按此上限）。 */
    val maxGlyphWidthInPitches: Double = 2.4,
    /** 压线品位数字宽度下限/上限（行距）；上限用来剔除弦名文字与 TAB 花体谱号碎片。 */
    val minFretGlyphWidthInPitches: Double = 0.3,
    val maxFretGlyphWidthInPitches: Double = 1.15,
    /** 压线品位数字最大高度（行距）；真实品位数字约 0.87–0.93，花体 TAB 谱号碎片约 1.4–1.5。 */
    val maxFretGlyphHeightInPitches: Double = 1.25,
    /** 线外标注（pima）合并后的宽度下限/上限（行距）。 */
    val minAnnotationWidthInPitches: Double = 0.2,
    val maxAnnotationWidthInPitches: Double = 0.9,
    /** 线外标注（pima）合并后的最小高度（行距）；pima 字母比品位数字矮。 */
    val minAnnotationHeightInPitches: Double = 0.35,
    /** 线外标注最大高宽比；小节线被谱线擦断后的 2–3px 细竖条（高宽比 ≥4）据此排除。 */
    val maxAnnotationAspectRatio: Double = 3.0,
    /**
     * TAB 识别自己用的自适应二值化偏移 C（`pixel < 窗口均值 - C`）。
     * 版面切分的默认 C=10 会把抗锯齿灰边也算成笔画（数字变粗，3/8 易混）；
     * 实测 C=40 时真实出版页的品位数字全部判对。传 0 表示跟随 [LayoutConfig.adaptiveC]。
     */
    val glyphBinarizationC: Int = 40,
    /** 单个字形最小面积（像素）。 */
    val minGlyphAreaPx: Int = 6,
    /** 删除谱线时，行内连续暗像素长度 ≥ 该值才算「谱线」（数字横笔画短于它）。 */
    val staffLineRunInPitches: Double = 0.9,
    /** 多位数品位：相邻数字包围盒间隙 ≤ 该值 × 两字较高者高度时合并。 */
    val maxDigitGapInGlyphHeights: Double = 0.45,
    /** 多位数品位：相邻数字垂直中心差 ≤ 该值（行距）时合并。 */
    val maxDigitVerticalDeltaInPitches: Double = 0.35,
    /** 圈号外环最小宽/高（行距）。 */
    val ringMinWidthInPitches: Double = 0.9,
    val ringMinHeightInPitches: Double = 0.9,
    /** 圈号外环的洞面积占包围盒比例下限。 */
    val ringMinHoleRatio: Double = 0.22,
    /** 可接受的最大品位；超过的两位数字不猜，记 warning。 */
    val maxFret: Int = 24,
    /** pima 字母吸附到最近品位事件的水平距离上限（行距）。 */
    val pimaAttachDistanceInPitches: Double = 2.0,
    /** pima 字母吸附到品位事件的垂直距离上限（行距）；防止把五线谱/文字里的字母吸到 TAB 上。 */
    val pimaAttachVerticalDistanceInPitches: Double = 1.3,
) {
    init {
        require(onLineToleranceInPitches > 0.0) { "onLineToleranceInPitches 必须为正：$onLineToleranceInPitches" }
        require(annotationMaxDistanceInPitches >= onLineToleranceInPitches) {
            "annotationMaxDistanceInPitches 不能小于 onLineToleranceInPitches"
        }
        require(minGlyphHeightInPitches > 0.0) { "minGlyphHeightInPitches 必须为正" }
        require(maxGlyphHeightInPitches > minGlyphHeightInPitches) { "maxGlyphHeightInPitches 必须大于最小高度" }
        require(maxGlyphWidthInPitches > 0.0) { "maxGlyphWidthInPitches 必须为正" }
        require(minFretGlyphWidthInPitches > 0.0 && maxFretGlyphWidthInPitches >= minFretGlyphWidthInPitches) {
            "品位数字宽度范围无效：$minFretGlyphWidthInPitches..$maxFretGlyphWidthInPitches"
        }
        require(maxFretGlyphWidthInPitches <= maxGlyphWidthInPitches) {
            "maxFretGlyphWidthInPitches 不能大于 maxGlyphWidthInPitches"
        }
        require(maxFretGlyphHeightInPitches >= minGlyphHeightInPitches && maxFretGlyphHeightInPitches <= maxGlyphHeightInPitches) {
            "maxFretGlyphHeightInPitches 须在最小/最大字形高度之间"
        }
        require(minAnnotationWidthInPitches > 0.0 && maxAnnotationWidthInPitches >= minAnnotationWidthInPitches) {
            "标注宽度范围无效：$minAnnotationWidthInPitches..$maxAnnotationWidthInPitches"
        }
        require(minAnnotationHeightInPitches > 0.0) { "minAnnotationHeightInPitches 必须为正" }
        require(maxAnnotationAspectRatio >= 1.0) { "maxAnnotationAspectRatio 至少 1：$maxAnnotationAspectRatio" }
        require(glyphBinarizationC >= 0) { "glyphBinarizationC 不能为负：$glyphBinarizationC" }
        require(minGlyphAreaPx >= 1) { "minGlyphAreaPx 至少 1" }
        require(staffLineRunInPitches > 0.0) { "staffLineRunInPitches 必须为正" }
        require(maxDigitGapInGlyphHeights >= 0.0) { "maxDigitGapInGlyphHeights 不能为负" }
        require(maxDigitVerticalDeltaInPitches >= 0.0) { "maxDigitVerticalDeltaInPitches 不能为负" }
        require(ringMinWidthInPitches > 0.0 && ringMinHeightInPitches > 0.0) { "圈号最小宽高必须为正" }
        require(ringMinHoleRatio in 0.0..1.0) { "ringMinHoleRatio 须在 [0,1]：$ringMinHoleRatio" }
        require(maxFret in 0..36) { "maxFret 须在 0..36：$maxFret" }
        require(pimaAttachDistanceInPitches >= 0.0) { "pimaAttachDistanceInPitches 不能为负" }
        require(pimaAttachVerticalDistanceInPitches >= 0.0) { "pimaAttachVerticalDistanceInPitches 不能为负" }
    }
}

/**
 * 一个品位事件（TAB 上的一个音；和弦是同一时刻多条弦上的多个事件）。
 *
 * [string] 为 1..6（1 = 最上面一条线）；[fret] 为 null 表示数字没认出来或超出 [TabRecognitionConfig.maxFret]，
 * 此时 [midi] 也为 null；[digits] 保留逐字形分类结果（未认出用 `"?"`），便于排查；
 * [confidence] 是各位数字置信度的最小值。坐标均为**原图像素**。
 */
data class TabFretEvent(
    val systemIndex: Int,
    val string: Int,
    val fret: Int?,
    val midi: Int?,
    val rect: PixelRect,
    val x: Double,
    val confidence: Double,
    val digits: List<String>,
)

/**
 * 圈号（带圆环的数字，如 ②）：古典吉他谱里用来指明「第几弦」。
 * [string] 为 1..6；内圈数字不是 1..6 或认不出时为 null。
 */
data class TabStringMarker(
    val systemIndex: Int,
    val string: Int?,
    val label: String?,
    val rect: PixelRect,
    val x: Double,
    val confidence: Double,
)

/** 右手指法 p/i/m/a 标注；[eventIndex] 指向 [TabSystemReading.events] 中水平距离最近的事件（找不到为 null）。 */
data class TabPima(
    val systemIndex: Int,
    val finger: String,
    val rect: PixelRect,
    val x: Double,
    val y: Double,
    val confidence: Double,
    val eventIndex: Int?,
)

/** 一个 TAB 系统的识别结果（事件按 x 从左到右、同 x 按弦号升序）。 */
data class TabSystemReading(
    val systemIndex: Int,
    val stringCount: Int,
    val linePitchPx: Double,
    val events: List<TabFretEvent>,
    val stringMarkers: List<TabStringMarker>,
    val pima: List<TabPima>,
    val warnings: List<String>,
)

/** 一页 TAB 的识别结果。只包含 [PageLayout] 里 [StaffKind.TAB] 的系统。 */
data class TabPageReading(
    val pageWidth: Int,
    val pageHeight: Int,
    val systems: List<TabSystemReading>,
    val warnings: List<String>,
) {
    val events: List<TabFretEvent> get() = systems.flatMap { it.events }

    companion object {
        val EMPTY = TabPageReading(0, 0, emptyList(), emptyList())
    }
}

/**
 * TAB 独立识别（T-0507B）：对原图里每个 [StaffKind.TAB] 系统做
 * 「二值化 → 去谱线 → 连通域 → 圈号/数字/pima 分类 → 多位数合并 → 弦与品位 → 发声音高」。
 *
 * 核心几何规则：
 * - 品位数字垂直居中压在六条谱线之一上：字形质心到最近线距离 ≤ [TabRecognitionConfig.onLineToleranceInPitches]
 *   行距即归属该线，线从上到下对应第 1..6 弦；
 * - 不压线的字形（线上方/下方）才进入 pima / 圈号候选；
 * - 同一弦上水平相邻、垂直对齐的字形合并成多位数品位（如 `12`）；
 * - 带圆环且洞面积够大的连通域判为圈号候选，环内再找数字 → 弦号标注；
 * - 品位与弦号用 [TabTuning] 换算发声音高（MIDI）。
 *
 * 坐标全部是原图像素（[PageLayout] 原图坐标系），与核心识别管线 `OmrPageReading.layout`
 * 的模型页坐标不同；交叉校验见 [TabNotationCrossValidator]。
 *
 * 已知前提与局限：谱线在数字处是断开的/有留白（制谱常规）；数字直接压在连续线上的页面
 * 可能连成一片而漏检。没有真实 TAB 页语料与准确率基线，阈值只在合成页验证。
 */
class TabRecognizer(
    val classifier: TabGlyphClassifier = TabGlyphTemplateClassifier(),
    val config: TabRecognitionConfig = TabRecognitionConfig(),
    val openMidi: List<Int> = TabTuning.STANDARD_OPEN_MIDI,
    layoutConfig: LayoutConfig = LayoutConfig.DEFAULT,
) {
    private val layoutConfig: LayoutConfig = layoutConfig

    init {
        require(openMidi.size == 6) { "调弦表须正好 6 根弦：${openMidi.size}" }
        require(openMidi.all { it in 0..127 }) { "空弦 MIDI 须在 0..127：$openMidi" }
    }

    /**
     * 识别一页里所有 TAB 系统。[layout] 必须是**原图坐标系**的版面切分（[detectPageLayout] 的结果）。
     */
    fun recognize(image: GrayImage, layout: PageLayout): TabPageReading {
        require(layout.pageWidth == image.width && layout.pageHeight == image.height) {
            "版面尺寸 ${layout.pageWidth}x${layout.pageHeight} 与原图 ${image.width}x${image.height} 不一致"
        }
        val tabSystems = layout.systems.filter { it.kind == StaffKind.TAB }
        if (tabSystems.isEmpty()) {
            return TabPageReading(image.width, image.height, emptyList(), listOf(WARN_NO_TAB_SYSTEMS))
        }
        val binary = OmrBinarizer.adaptiveMean(
            image,
            if (config.glyphBinarizationC > 0) layoutConfig.copy(adaptiveC = config.glyphBinarizationC) else layoutConfig,
        )
        val systems = tabSystems.map { readSystem(binary, image.width, image.height, it) }
        return TabPageReading(image.width, image.height, systems, emptyList())
    }

    private fun readSystem(
        binary: BooleanArray,
        pageWidth: Int,
        pageHeight: Int,
        system: StaffSystem,
    ): TabSystemReading {
        val pitch = system.linePitchPx
        require(pitch > 0.0) { "TAB 系统 #${system.index} 的行距必须为正：$pitch" }
        val lines = system.lines.sortedBy { it.y }
        val warnings = ArrayList<String>()
        if (lines.size != 6) {
            warnings += "${WARN_NOT_SIX_LINES}:${lines.size}"
        }
        val band = system.band.clampTo(pageWidth, pageHeight)
        if (band.isEmpty) {
            warnings += WARN_EMPTY_BAND
            return TabSystemReading(system.index, lines.size, pitch, emptyList(), emptyList(), emptyList(), warnings)
        }

        val glyphs = mergeAcrossLines(extractGlyphs(binary, pageWidth, band, lines, pitch), lines, pitch)
            .filter { passesBaseFilter(it, pitch) }

        val consumed = BooleanArray(glyphs.size)
        val markers = ArrayList<TabStringMarker>()
        var unrecognizedMarkers = 0

        // 1) 圈号：外环 + 环内数字。
        for (i in glyphs.indices) {
            if (consumed[i]) continue
            val ring = glyphs[i]
            if (!looksLikeRing(ring, pitch)) continue
            var innerIndex = -1
            var innerArea = 0
            for (j in glyphs.indices) {
                if (j == i || consumed[j]) continue
                val g = glyphs[j]
                val cx = g.centroidX
                val cy = g.centroidY
                val inside = cx >= ring.rect.left && cx <= ring.rect.right &&
                    cy >= ring.rect.top && cy <= ring.rect.bottom
                val within = g.rect.left >= ring.rect.left - 2 && g.rect.right <= ring.rect.right + 2 &&
                    g.rect.top >= ring.rect.top - 2 && g.rect.bottom <= ring.rect.bottom + 2
                if (inside && within && g.area > innerArea) {
                    innerArea = g.area
                    innerIndex = j
                }
            }
            if (innerIndex < 0) {
                unrecognizedMarkers++
                consumed[i] = true
                continue
            }
            val prediction = classifier.classify(glyphs[innerIndex], TabGlyphAlphabet.DIGITS)
            val label = prediction.label
            val string = label?.toIntOrNull()?.takeIf { it in 1..6 }
            if (string == null) unrecognizedMarkers++
            markers += TabStringMarker(
                systemIndex = system.index,
                string = string,
                label = label,
                rect = ring.rect,
                x = ring.centroidX,
                confidence = prediction.confidence,
            )
            consumed[i] = true
            consumed[innerIndex] = true
        }

        // 2) 剩余字形按到最近谱线的垂直距离分成「压线的品位数字」与「线外标注」。
        val fretGlyphs = ArrayList<FretGlyph>()
        val annotationGlyphs = ArrayList<TabGlyph>()
        for (i in glyphs.indices) {
            if (consumed[i]) continue
            val glyph = glyphs[i]
            var nearestIndex = 0
            var nearestDistance = Double.MAX_VALUE
            for (k in lines.indices) {
                val distance = abs(lines[k].y - glyph.centroidY)
                if (distance < nearestDistance) {
                    nearestDistance = distance
                    nearestIndex = k
                }
            }
            val heightInPitches = glyph.height / pitch
            val widthInPitches = glyph.width / pitch
            if (nearestDistance <= config.onLineToleranceInPitches * pitch) {
                if (heightInPitches in config.minGlyphHeightInPitches..config.maxFretGlyphHeightInPitches &&
                    widthInPitches in config.minFretGlyphWidthInPitches..config.maxFretGlyphWidthInPitches &&
                    glyph.area >= config.minGlyphAreaPx
                ) {
                    fretGlyphs += FretGlyph(glyph, string = nearestIndex + 1)
                }
                // 压在线上但太小/太宽（谱线残留、弦名文字、花体谱号碎片）不是数字也不是标注，丢弃。
            } else if (nearestDistance <= config.annotationMaxDistanceInPitches * pitch) {
                annotationGlyphs += glyph
            }
        }

        // 3) 品位：同弦相邻字形合并成多位数，逐位分类。
        val events = ArrayList<TabFretEvent>()
        var unrecognizedFrets = 0
        var outOfRangeFrets = 0
        for (string in 1..lines.size) {
            val onString = fretGlyphs.filter { it.string == string }.map { it.glyph }
                .sortedWith(compareBy({ it.rect.left }, { it.rect.top }))
            if (onString.isEmpty()) continue
            val groups = groupDigits(onString, pitch)
            for (group in groups) {
                val predictions = group.map { classifier.classify(it, TabGlyphAlphabet.DIGITS) }
                val digits = predictions.map { it.label ?: "?" }
                val allRecognized = predictions.all { it.label != null && it.label.length == 1 && it.label[0] in '0'..'9' }
                val text = predictions.joinToString("") { it.label ?: "?" }
                var fret: Int? = null
                if (allRecognized) {
                    val value = text.toIntOrNull()
                    val leadingZero = text.length > 1 && text[0] == '0'
                    if (value != null && !leadingZero && value <= config.maxFret) {
                        fret = value
                    } else {
                        outOfRangeFrets++
                    }
                } else {
                    unrecognizedFrets++
                }
                val rect = unionRect(group.map { it.rect })
                events += TabFretEvent(
                    systemIndex = system.index,
                    string = string,
                    fret = fret,
                    midi = fret?.let { TabTuning.soundingMidi(string, it, openMidi) },
                    rect = rect,
                    x = (rect.left + rect.right) / 2.0,
                    confidence = predictions.minOfOrNull { it.confidence } ?: 0.0,
                    digits = digits,
                )
            }
        }
        events.sortWith(compareBy({ it.rect.left }, { it.string }))
        if (unrecognizedFrets > 0) warnings += "$WARN_FRET_UNRECOGNIZED:$unrecognizedFrets"
        if (outOfRangeFrets > 0) warnings += "$WARN_FRET_OUT_OF_RANGE:$outOfRangeFrets"

        // 4) 线外标注：先竖向合并（i 的点与竖笔），再按 pima 分类并吸附最近事件。
        val mergedAnnotations = mergeVertical(annotationGlyphs, pitch)
        val pima = ArrayList<TabPima>()
        var unattachedPimas = 0
        for (glyph in mergedAnnotations) {
            val heightInPitches = glyph.height / pitch
            val widthInPitches = glyph.width / pitch
            if (heightInPitches < config.minAnnotationHeightInPitches || glyph.area < config.minGlyphAreaPx) continue
            if (widthInPitches !in config.minAnnotationWidthInPitches..config.maxAnnotationWidthInPitches) continue
            if (heightInPitches / widthInPitches > config.maxAnnotationAspectRatio) continue
            val prediction = classifier.classify(glyph, TabGlyphAlphabet.PIMA)
            val finger = prediction.label ?: continue
            if (finger !in PIMA_FINGERS) continue
            var nearestEvent: Int? = null
            var nearestDistance = Double.MAX_VALUE
            for (e in events.indices) {
                val event = events[e]
                val eventCenterY = (event.rect.top + event.rect.bottom) / 2.0
                if (abs(eventCenterY - glyph.centroidY) > config.pimaAttachVerticalDistanceInPitches * pitch) continue
                val distance = abs(event.x - glyph.centroidX)
                if (distance < nearestDistance) {
                    nearestDistance = distance
                    nearestEvent = e
                }
            }
            val attached = nearestEvent?.takeIf { nearestDistance <= config.pimaAttachDistanceInPitches * pitch }
            if (attached == null) {
                // 附近没有品位事件的字母候选多为标题/弦名/谱号文字，不当作右手指法输出，只记数量。
                unattachedPimas++
                continue
            }
            pima += TabPima(
                systemIndex = system.index,
                finger = finger,
                rect = glyph.rect,
                x = glyph.centroidX,
                y = glyph.centroidY,
                confidence = prediction.confidence,
                eventIndex = attached,
            )
        }
        markers.sortBy { it.x }
        pima.sortBy { it.x }
        if (unrecognizedMarkers > 0) warnings += "$WARN_STRING_MARKER_UNRECOGNIZED:$unrecognizedMarkers"
        if (unattachedPimas > 0) warnings += "$WARN_PIMA_UNATTACHED:$unattachedPimas"

        return TabSystemReading(
            systemIndex = system.index,
            stringCount = lines.size,
            linePitchPx = pitch,
            events = events,
            stringMarkers = markers,
            pima = pima,
            warnings = warnings,
        )
    }

    private data class FretGlyph(val glyph: TabGlyph, val string: Int)

    private fun passesBaseFilter(glyph: TabGlyph, pitch: Double): Boolean {
        if (glyph.area < MIN_FRAGMENT_AREA_PX) return false
        val heightInPitches = glyph.height / pitch
        val widthInPitches = glyph.width / pitch
        return heightInPitches >= MIN_FRAGMENT_HEIGHT_IN_PITCHES &&
            heightInPitches <= config.maxGlyphHeightInPitches &&
            widthInPitches >= MIN_FRAGMENT_WIDTH_IN_PITCHES &&
            widthInPitches <= config.maxGlyphWidthInPitches
    }

    private fun looksLikeRing(glyph: TabGlyph, pitch: Double): Boolean {
        val widthInPitches = glyph.width / pitch
        val heightInPitches = glyph.height / pitch
        if (widthInPitches < config.ringMinWidthInPitches || heightInPitches < config.ringMinHeightInPitches) return false
        val area = glyph.width.toLong() * glyph.height
        return glyph.holeArea.toDouble() / area >= config.ringMinHoleRatio
    }

    /** 同弦字形按「相邻间隙 ≤ gap 阈值且垂直中心接近」合并成多位数；返回每组的字形列表。 */
    private fun groupDigits(glyphs: List<TabGlyph>, pitch: Double): List<List<TabGlyph>> {
        val groups = ArrayList<List<TabGlyph>>()
        var current = ArrayList<TabGlyph>()
        for (glyph in glyphs) {
            if (current.isEmpty()) {
                current.add(glyph)
                continue
            }
            val previous = current.last()
            val gap = glyph.rect.left - previous.rect.right
            val centerDelta = abs(centerY(glyph) - centerY(previous))
            val maxGap = config.maxDigitGapInGlyphHeights * max(glyph.height, previous.height)
            if (gap <= maxGap && centerDelta <= config.maxDigitVerticalDeltaInPitches * pitch) {
                current.add(glyph)
            } else {
                groups.add(current)
                current = ArrayList()
                current.add(glyph)
            }
        }
        if (current.isNotEmpty()) groups.add(current)
        return groups
    }

    private fun centerY(glyph: TabGlyph): Double = (glyph.rect.top + glyph.rect.bottom) / 2.0

    /**
     * 修复「谱线擦除把压在连续谱线上的数字切成上下两半」：在每一条谱线上下各找
     * 「下沿贴着线」的上半块与「上沿贴着线」的下半块，横向重叠 ≥ 较窄者 60% 且合并后
     * 不超高就并回一个字形。只合并跨线的一对，避免把相邻两弦上的数字并成一个（它们的
     * 间隙在两条线中间，不贴任何线）。
     */
    private fun mergeAcrossLines(glyphs: List<TabGlyph>, lines: List<StaffLine>, pitch: Double): List<TabGlyph> {
        val remaining = glyphs.toMutableList()
        for (line in lines) {
            val tolerance = max(2.0, line.thickness / 2.0 + 1.5)
            var changed = true
            while (changed) {
                changed = false
                loop@ for (i in remaining.indices) {
                    val upper = remaining[i]
                    if (upper.rect.top >= line.y) continue
                    if (abs(upper.rect.bottom - line.y) > tolerance) continue
                    for (j in remaining.indices) {
                        if (i == j) continue
                        val lower = remaining[j]
                        if (lower.rect.bottom <= line.y) continue
                        if (abs(lower.rect.top - line.y) > tolerance) continue
                        val overlap = min(upper.rect.right, lower.rect.right) - max(upper.rect.left, lower.rect.left)
                        val minWidth = min(upper.width, lower.width)
                        if (minWidth <= 0 || overlap < 0.6 * minWidth) continue
                        val combinedHeight = max(upper.rect.bottom, lower.rect.bottom) - min(upper.rect.top, lower.rect.top)
                        if (combinedHeight > config.maxGlyphHeightInPitches * pitch) continue
                        remaining[i] = unionGlyphs(upper, lower)
                        remaining.removeAt(j)
                        changed = true
                        break@loop
                    }
                }
            }
        }
        return remaining
    }

    /** 线外标注的竖向合并：横向重叠 ≥ 较窄者一半、竖向间隙 ≤ 0.4 行距、合并后不超高。 */
    private fun mergeVertical(glyphs: List<TabGlyph>, pitch: Double): List<TabGlyph> {
        val remaining = glyphs.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            loop@ for (i in remaining.indices) {
                for (j in i + 1 until remaining.size) {
                    val a = remaining[i]
                    val b = remaining[j]
                    val overlap = min(a.rect.right, b.rect.right) - max(a.rect.left, b.rect.left)
                    val minWidth = min(a.width, b.width)
                    val gap = max(a.rect.top, b.rect.top) - min(a.rect.bottom, b.rect.bottom)
                    val combinedHeight = max(a.rect.bottom, b.rect.bottom) - min(a.rect.top, b.rect.top)
                    if (overlap >= 0.5 * minWidth &&
                        gap > 0 &&
                        gap <= 0.4 * pitch &&
                        combinedHeight <= config.maxGlyphHeightInPitches * pitch
                    ) {
                        remaining[i] = unionGlyphs(a, b)
                        remaining.removeAt(j)
                        changed = true
                        break@loop
                    }
                }
            }
        }
        return remaining
    }

    private fun unionGlyphs(a: TabGlyph, b: TabGlyph): TabGlyph {
        val left = min(a.rect.left, b.rect.left)
        val top = min(a.rect.top, b.rect.top)
        val right = max(a.rect.right, b.rect.right)
        val bottom = max(a.rect.bottom, b.rect.bottom)
        val width = right - left
        val height = bottom - top
        val mask = BooleanArray(width * height)
        copyMask(a, left, top, width, mask)
        copyMask(b, left, top, width, mask)
        val area = a.area + b.area
        val centroidX = (a.centroidX * a.area + b.centroidX * b.area) / area
        val centroidY = (a.centroidY * a.area + b.centroidY * b.area) / area
        return TabGlyph(
            rect = PixelRect(left, top, right, bottom),
            width = width,
            height = height,
            mask = mask,
            area = area,
            // 被谱线切开的环/数字合并后要重新统计封闭空洞，不能直接相加（两半各自没有完整洞）。
            holeArea = enclosedHoleArea(mask, width, height),
            centroidX = centroidX,
            centroidY = centroidY,
        )
    }

    private fun copyMask(source: TabGlyph, left: Int, top: Int, width: Int, target: BooleanArray) {
        val offsetX = source.rect.left - left
        val offsetY = source.rect.top - top
        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                if (source.mask[y * source.width + x]) {
                    target[(offsetY + y) * width + offsetX + x] = true
                }
            }
        }
    }

    private fun unionRect(rects: List<PixelRect>): PixelRect {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (r in rects) {
            if (r.left < left) left = r.left
            if (r.top < top) top = r.top
            if (r.right > right) right = r.right
            if (r.bottom > bottom) bottom = r.bottom
        }
        return PixelRect(left, top, right, bottom)
    }

    // ── 连通域提取 ──────────────────────────────────────────────────────────

    private fun extractGlyphs(
        binary: BooleanArray,
        pageWidth: Int,
        band: PixelRect,
        lines: List<StaffLine>,
        pitch: Double,
    ): List<TabGlyph> {
        val bw = band.width
        val bh = band.height
        val work = BooleanArray(bw * bh)
        for (y in 0 until bh) {
            val src = (band.top + y) * pageWidth + band.left
            for (x in 0 until bw) work[y * bw + x] = binary[src + x]
        }

        // 擦掉谱线：只在已知线心 ± 厚度范围内擦，且只擦「连续暗像素够长」的行段，
        // 这样压在线上/线上方的短横笔画不会丢（数字处谱线按制谱常规是断开的）。
        val minRun = max(2, (pitch * config.staffLineRunInPitches).roundToInt())
        for (line in lines) {
            val top = max(floor(line.y - line.thickness / 2.0).toInt(), band.top)
            val bottom = min(ceil(line.y + line.thickness / 2.0).toInt(), band.bottom - 1)
            for (y in top..bottom) {
                val offset = (y - band.top) * bw
                var x = 0
                while (x < bw) {
                    if (!work[offset + x]) {
                        x++
                        continue
                    }
                    var end = x
                    while (end < bw && work[offset + end]) end++
                    if (end - x >= minRun) {
                        for (k in x until end) work[offset + k] = false
                    }
                    x = end
                }
            }
        }

        val visited = BooleanArray(bw * bh)
        val stack = IntArray(bw * bh)
        val glyphs = ArrayList<TabGlyph>()
        for (start in work.indices) {
            if (!work[start] || visited[start]) continue
            var sp = 0
            stack[sp++] = start
            visited[start] = true
            val pixels = ArrayList<Int>()
            var minX = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var minY = Int.MAX_VALUE
            var maxY = Int.MIN_VALUE
            var area = 0
            var sumX = 0.0
            var sumY = 0.0
            while (sp > 0) {
                val index = stack[--sp]
                pixels.add(index)
                val x = index % bw
                val y = index / bw
                area++
                sumX += x
                sumY += y
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= bw || ny >= bh) continue
                        val ni = ny * bw + nx
                        if (work[ni] && !visited[ni]) {
                            visited[ni] = true
                            stack[sp++] = ni
                        }
                    }
                }
            }
            val width = maxX - minX + 1
            val height = maxY - minY + 1
            val mask = BooleanArray(width * height)
            for (index in pixels) {
                val x = index % bw - minX
                val y = index / bw - minY
                mask[y * width + x] = true
            }
            val hole = enclosedHoleArea(mask, width, height)
            glyphs += TabGlyph(
                rect = PixelRect(band.left + minX, band.top + minY, band.left + maxX + 1, band.top + maxY + 1),
                width = width,
                height = height,
                mask = mask,
                area = area,
                holeArea = hole,
                centroidX = band.left + sumX / area,
                centroidY = band.top + sumY / area,
            )
        }
        return glyphs
    }

    /** 统计被本字形完全围住的空格（4 邻接泛洪，从包围盒四边出发）。bbox 太大时不计算。 */
    private fun enclosedHoleArea(mask: BooleanArray, width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 0
        if (width.toLong() * height > MAX_HOLE_BBOX_PIXELS) return 0
        val outside = BooleanArray(width * height)
        val stack = IntArray(width * height)
        var sp = 0
        fun push(index: Int) {
            if (!mask[index] && !outside[index]) {
                outside[index] = true
                stack[sp++] = index
            }
        }
        for (x in 0 until width) {
            push(x)
            push((height - 1) * width + x)
        }
        for (y in 0 until height) {
            push(y * width)
            push(y * width + width - 1)
        }
        while (sp > 0) {
            val index = stack[--sp]
            val x = index % width
            val y = index / width
            if (x > 0) push(index - 1)
            if (x < width - 1) push(index + 1)
            if (y > 0) push(index - width)
            if (y < height - 1) push(index + width)
        }
        var holes = 0
        for (i in mask.indices) {
            if (!mask[i] && !outside[i]) holes++
        }
        return holes
    }

    companion object {
        const val WARN_NO_TAB_SYSTEMS = "no_tab_systems"
        const val WARN_NOT_SIX_LINES = "tab_not_six_lines"
        const val WARN_EMPTY_BAND = "tab_empty_band"
        const val WARN_FRET_UNRECOGNIZED = "fret_unrecognized"
        const val WARN_FRET_OUT_OF_RANGE = "fret_out_of_range"
        const val WARN_STRING_MARKER_UNRECOGNIZED = "string_marker_unrecognized"
        const val WARN_PIMA_UNATTACHED = "pima_unattached"

        private val PIMA_FINGERS = setOf("p", "i", "m", "a")

        /** 参与竖向合并（如 i 的点）的碎片下限：比完整字形宽松。 */
        private const val MIN_FRAGMENT_HEIGHT_IN_PITCHES = 0.10
        private const val MIN_FRAGMENT_WIDTH_IN_PITCHES = 0.04
        private const val MIN_FRAGMENT_AREA_PX = 2

        private const val MAX_HOLE_BBOX_PIXELS = 65_536L
    }
}
