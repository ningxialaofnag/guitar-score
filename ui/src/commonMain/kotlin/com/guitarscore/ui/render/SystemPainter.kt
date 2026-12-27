package com.guitarscore.ui.render

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.SystemLayout
import com.guitarscore.contract.Transform

/** 一次绘制里各 kind 的落笔统计。**只用于诊断与报告，不参与绘制决策。** */
data class RenderStats(
    val glyph_total: Int,
    val drawn_by_kind: Map<String, Int>,
    val skipped_by_kind: Map<String, Int>,
    val unknown_kinds: Set<String>,
) {
    companion object {
        val EMPTY: RenderStats = RenderStats(0, emptyMap(), emptyMap(), emptySet())
    }
}

/**
 * 把逻辑坐标换成目标坐标。[Transform] 由视口层给出，渲染层不得修改它。
 *
 * 横纵分别映射：非等比缩放（宽高比不同的窗口）下位置仍然正确；字号取纵向比例，
 * 因为字形的 em 是「高度」语义。
 */
private class Frame(xform: Transform, private val minStroke: Double) {
    private val sx: Double = xform.scale_x
    private val sy: Double = xform.scale_y
    private val tx: Double = xform.translate_x
    private val ty: Double = xform.translate_y

    fun px(v: Double): Double = v * sx + tx
    fun py(v: Double): Double = v * sy + ty

    /** 逻辑长度（横向），例如矩形宽。 */
    fun dx(v: Double): Double = v * sx

    /** 逻辑长度（纵向），例如字号、线粗、矩形高。 */
    fun dy(v: Double): Double = v * sy

    fun stroke(logicalWidth: Double): Double = kotlin.math.max(dy(logicalWidth), minStroke)
}

/**
 * 一个 system 的绘制器：只读 `sys`，把每个 `Glyph` 落到画布上。
 *
 * 三条不可谈判的规矩（契约 H5 / F-04）：
 * 1. 横向位置只来自 `glyph.x` 与 `glyph.width`（它们本身由 `event_x` 派生）；
 * 2. 不使用时间轴、不使用事件序号、不知道 `LayoutResult.eventX` 之外还有别的 x 来源——
 *    本类连 `LinearTimeline` 都 import 不到（`:ui` 不依赖 `:core:semantic`）；
 * 3. 不改 `sys`：`Glyph` 是只读 data class，本类也不持有它的可变引用。
 */
internal class SystemPainter(
    private val rules: RenderRules,
    private val font: MusicFont,
) {

    fun paint(sys: SystemLayout, xform: Transform, target: RenderTarget): RenderStats {
        val frame = Frame(xform, rules.min_stroke_device_px)
        val geometry = SystemGeometry.from(sys)
        val space = geometry.space ?: rules.fallback_space_px

        val startBarlineX = sys.glyphs.firstOrNull { it.kind == KIND_START_BARLINE }?.x
        val drawn = HashMap<String, Int>()
        val skipped = HashMap<String, Int>()
        val unknown = LinkedHashSet<String>()

        for (glyph in sys.glyphs) {
            val ok = when (glyph.kind) {
                // 加线与谱线同一种画法（横线，线心 = y + height/2，线粗 = height）：
                // 排版层给的就是这三个数，渲染层没有第二套线位置。
                KIND_STAFF_LINE, KIND_STRING_LINE, KIND_LEDGER_LINE -> {
                    drawLine(glyph, frame, target)
                    true
                }
                KIND_BARLINE, KIND_START_BARLINE -> {
                    drawBarline(glyph, frame, target)
                    true
                }
                KIND_SYSTEM_BRACKET -> {
                    drawSystemBracket(glyph, space, frame, target, startBarlineX)
                    true
                }
                KIND_CLEF -> drawClef(glyph, geometry, space, frame, target)
                KIND_NOTEHEAD -> drawNotehead(glyph, space, frame, target)
                KIND_REST -> drawRest(glyph, space, frame, target)
                KIND_FRET_NUMBER -> drawFretNumber(glyph, space, frame, target)
                KIND_LEFT_FINGER -> drawLeftFinger(glyph, space, frame, target)
                KIND_RIGHT_FINGER -> drawRightFinger(glyph, frame, target)
                KIND_POSITION -> drawPosition(glyph, frame, target)
                KIND_DYNAMIC -> drawDynamic(glyph, space, frame, target)
                KIND_ACCIDENTAL -> drawAccidental(glyph, space, frame, target)
                // L-D6j：调号临时记号与临时记号共用墨迹居中/降级绘制；拍号数字单独画。
                KIND_KEY_SIGNATURE -> drawAccidental(glyph, space, frame, target)
                KIND_TIME_SIGNATURE -> drawTimeSignature(glyph, space, frame, target)
                KIND_STEM -> drawStem(glyph, frame, target)
                KIND_FLAG -> drawFlag(glyph, space, frame, target)
                KIND_BEAM -> drawBeam(glyph, frame, target)
                // 六线谱自身的节奏字形；绘制口径与五线谱侧完全相同，只是排版层
                // 把它们挂在六线谱下方，并且不参与五线谱侧的纵向越界测量。
                // 整改 A-2：TAB 节奏开关（默认开）；关闭时这些字形留在排版里但不落笔。
                KIND_TAB_STEM -> if (rules.show_tab_rhythm) drawStem(glyph, frame, target) else false
                KIND_TAB_FLAG -> if (rules.show_tab_rhythm) drawFlag(glyph, space, frame, target) else false
                KIND_TAB_BEAM -> if (rules.show_tab_rhythm) drawBeam(glyph, frame, target) else false
                KIND_GRACE_SLASH -> drawGraceSlash(glyph, space, frame, target)
                KIND_DOT -> drawDot(glyph, frame, target)
                KIND_TIE, KIND_SLUR -> drawArc(glyph, space, frame, target)
                // L-D15：六线谱自己的延音/连音弧与弧内技法字母。绘制方式与五线谱
                // 弧/文字相同，差别都由排版层给出的坐标和字形种类表达。
                KIND_TAB_TIE, KIND_TAB_SLUR -> drawArc(glyph, space, frame, target)
                KIND_TAB_TECHNIQUE -> drawPosition(glyph, frame, target)
                KIND_GLISSANDO -> drawGlissando(glyph, space, frame, target)
                KIND_ARTICULATION -> drawArticulation(glyph, frame, target, space)
                // L-D16：和弦名左对齐在 event_x；盒宽只用于重叠检测/叠层。
                KIND_CHORD_SYMBOL -> drawChordSymbol(glyph, frame, target)
                // RFC-2026-017: printed expression text shares the left-aligned
                // text-box baseline/advance path used by chord symbols.
                KIND_EXPRESSION_TEXT -> drawChordSymbol(glyph, frame, target)
                // RFC-2026-018 printed metronome tempo: same left-aligned text
                // box path as expression text (Helvetica has U+2669 for ♩).
                KIND_TEMPO -> drawChordSymbol(glyph, frame, target)
                // RFC-2026-021 printed section/rehearsal mark: same left-aligned
                // text-box path as expression text.
                KIND_REHEARSAL_MARK -> drawChordSymbol(glyph, frame, target)
                // RFC-2026-019 printed crescendo/diminuendo hairpin: two thin
                // wedge lines inside the layout-provided box.
                KIND_HAIRPIN -> drawHairpin(glyph, space, frame, target)
                // RFC-2026-023 printed technique text + dashed continuation +
                // right end tick, all inside the layout-provided box.
                KIND_TECHNIQUE_TEXT -> drawTechniqueText(glyph, space, frame, target)
                // R76：六线谱左侧竖排 TAB 标头用大号粗衬线展示字（每字一盒，右对齐）。
                KIND_STRING_NAME -> drawTabLabel(glyph, frame, target)
                // A-2：行首小节号；排版层给盒，渲染层只按盒右缘对齐。
                KIND_MEASURE_NUMBER -> drawRightAlignedText(glyph, frame, target)
                // 整改 A-2：三连音 `3`，与把位号一样按盒中心居中排文字。
                KIND_TUPLET -> drawPosition(glyph, frame, target)
                else -> {
                    // 契约里还有 other 等 kind，排版层尚未产出。
                    // 不认识的 kind 一律跳过并记账——不猜、不抛，保证排版层新增字形时渲染不会崩。
                    unknown.add(glyph.kind)
                    false
                }
            }
            val bucket = if (ok) drawn else skipped
            bucket[glyph.kind] = (bucket[glyph.kind] ?: 0) + 1
        }

        return RenderStats(
            glyph_total = sys.glyphs.size,
            drawn_by_kind = drawn,
            skipped_by_kind = skipped,
            unknown_kinds = unknown,
        )
    }

    // ── 线类 ────────────────────────────────────────────────────────────────

    /** 五线谱线与六线谱弦线：同一个画法，语义差异由 `kind` 记账（线宽/抗锯齿一致）。 */
    private fun drawLine(glyph: Glyph, frame: Frame, target: RenderTarget) {
        val y = frame.py(glyph.y + glyph.height / 2.0)
        target.line(
            x0 = frame.px(glyph.x),
            y0 = y,
            x1 = frame.px(glyph.x + glyph.width),
            y1 = y,
            width = frame.stroke(glyph.height),
            color = rules.ink,
        )
    }

    private fun drawBarline(glyph: Glyph, frame: Frame, target: RenderTarget) {
        target.fillRect(
            x = frame.px(glyph.x),
            y = frame.py(glyph.y),
            width = frame.dx(glyph.width),
            height = frame.dy(glyph.height),
            color = rules.ink,
        )
    }

    /**
     * R77：左侧系统括线 = 粗竖条 + 上下两条斜导角。
     *
     * 参照 forScore 截图：左线宽约 3 个起线宽；顶端的斜导角从粗线右上角向
     * 右上方走到起线顶，底端镜像向右下。导角比竖条细，rise 取 0.22 space
     * （给上方的小节号让出 0.25 space 的留白，避免斜角顶到数字）。
     * 只画已有坐标，不在渲染层重算排版，也不改 x 对齐：endX 直接用同 system
     * 的 start_barline.x（由排版层给出）。
     */
    private fun drawSystemBracket(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
        startBarlineX: Double?,
    ) {
        drawBarline(glyph, frame, target)
        val innerX = startBarlineX ?: return
        val outerX = glyph.x + glyph.width
        if (innerX <= outerX) return
        val rise = 0.22 * space
        val stroke = frame.stroke(0.11 * space)
        val top = glyph.y
        val bottom = glyph.y + glyph.height
        target.line(
            frame.px(outerX), frame.py(top),
            frame.px(innerX), frame.py(top - rise),
            stroke, rules.ink,
        )
        target.line(
            frame.px(outerX), frame.py(bottom),
            frame.px(innerX), frame.py(bottom + rise),
            stroke, rules.ink,
        )
    }

    // ── 谱表级字形（SMuFL，1 em = 4 space）───────────────────────────────────

    /**
     * 谱号：排版层只给了占位盒（`clef` 字形，高 = 谱表高），真正的字形由渲染层按
     * SMuFL 4 space 尺度画，基线与谱线对齐（高音谱号落在第二线 = G 线）。
     */
    private fun drawClef(
        glyph: Glyph,
        geometry: SystemGeometry,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        if (!font.hasMusicFace) return false
        val baselineY = geometry.clefBaselineY(rules.clef_baseline_line_from_bottom) ?: return false
        val em = frame.dy(rules.music_em_spaces * space)
        val ink = font.inkBounds(Smufl.G_CLEF, em, FontFace.MUSIC)
        // 横向以占位盒左边缘为准（排版层给的 x 就是谱号该占的起始位置），
        // 用墨迹左缘对齐，避免字体的 left side bearing 把谱号推歪。
        val penX = frame.px(glyph.x) - ink.left
        target.text(Smufl.G_CLEF, penX, frame.py(baselineY), em, FontFace.MUSIC, rules.ink)
        return true
    }

    /**
     * 符头：把 SMuFL 符头的**墨迹中心**对到字形盒中心。
     *
     * 盒中心 = 排版的 `event_x`（`GlyphFactory` 按 `x ± 字宽/2` 装配），所以这一步
     * 既画得准，也不会制造第二套横向坐标。没有音乐字体时画椭圆，不用豆腐块。
     * L-D6b：`text` 为 "half"/"whole" 时用二分符头（空心）；全音符也复用二分符头
     * （字体里 noteheadWhole 宽 1.688 space，会超出排版盒 1.18 space；有没有符干
     * 已经区分二分与全音符）。
     */
    private fun drawNotehead(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        // L-D6g：`grace:<千分比>` 是装饰音小符头（L-D6g）。比例来自排版层的 token，
        // 渲染层不自己决定字号；没有 token 时走原来的 half/whole/black 映射。
        val graceScale = glyph.text
            ?.takeIf { it.startsWith(GRACE_SCALE_PREFIX) }
            ?.removePrefix(GRACE_SCALE_PREFIX)
            ?.toIntOrNull()
            ?.let { milli -> if (milli > 0) milli / 1000.0 else null }
        val symbol = if (graceScale != null) Smufl.NOTEHEAD_BLACK else Smufl.notehead(glyph.text)
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        if (!font.hasMusicFace) {
            target.oval(
                cx = centerX,
                cy = centerY,
                radiusX = frame.dx(glyph.width) / 2.0,
                radiusY = frame.dy(glyph.height) / 2.0,
                color = rules.ink,
            )
            return true
        }
        val em = frame.dy(rules.music_em_spaces * space * (graceScale ?: 1.0))
        val ink = font.inkBounds(symbol, em, FontFace.MUSIC)
        target.text(
            text = symbol,
            x = centerX - ink.centerX,
            baselineY = centerY - ink.centerY,
            em = em,
            face = FontFace.MUSIC,
            color = rules.ink,
        )
        return true
    }

    /**
     * 装饰音斜杠（L-D6g）：字形盒的竖向范围就是斜杠的两端，渲染层从盒左下画到
     * 右上。线宽来自渲染规则；位置/长度由排版层的盒决定，不按音符重算。
     */
    private fun drawGraceSlash(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        target.line(
            x0 = frame.px(glyph.x),
            y0 = frame.py(glyph.y + glyph.height),
            x1 = frame.px(glyph.x + glyph.width),
            y1 = frame.py(glyph.y),
            width = frame.dy(rules.grace_slash_stroke_spaces * space),
            color = rules.ink,
        )
        return true
    }

    /**
     * 附点（L-D6d）：字形盒本身就是圆的外接方框（排版层按半径算好），
     * 渲染层只在盒心画一个实心圆。和临时记号/符头一样，几何不从字形文本推。
     */
    private fun drawDot(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val cx = frame.px(glyph.x + glyph.width / 2.0)
        val cy = frame.py(glyph.y + glyph.height / 2.0)
        val radius = kotlin.math.min(frame.dx(glyph.width), frame.dy(glyph.height)) / 2.0
        target.oval(cx, cy, radius, radius, rules.ink)
        return true
    }

    // ── 节奏字形（L-D6b）────────────────────────────────────────────────────

    /**
     * 符干：实心矩形。排版层已按符头中心与规则算好 x/y/width/height；渲染层不再
     * 决定方向或长度（那是排版层的事），只按盒子落笔。
     */
    private fun drawStem(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        target.fillRect(
            x = frame.px(glyph.x),
            y = frame.py(glyph.y),
            width = frame.dx(glyph.width),
            height = frame.dy(glyph.height),
            color = rules.ink,
        )
        return true
    }

    /**
     * 符杠：水平时画矩形；L-D6f 的斜符杠用 `text="s:<千分比>"` 标记，按同一条
     * 中心线画一条「粗线」（Skia/Compose 默认 butt 端帽），得到两端垂直于斜带的
     * 实心四边形。斜度由排版层给出，渲染层不按音符重算。
     */
    private fun drawBeam(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val token = glyph.text
        if (token != null) {
            if (!token.startsWith(SLOPE_PREFIX)) return false
            val milli = token.removePrefix(SLOPE_PREFIX).toIntOrNull() ?: return false
            val slope = milli / 1000.0
            val leftCenter = glyph.y + glyph.height / 2.0
            val rightCenter = leftCenter + slope * glyph.width
            target.line(
                x0 = frame.px(glyph.x),
                y0 = frame.py(leftCenter),
                x1 = frame.px(glyph.x + glyph.width),
                y1 = frame.py(rightCenter),
                width = frame.dy(glyph.height),
                color = rules.ink,
            )
            return true
        }
        target.fillRect(
            x = frame.px(glyph.x),
            y = frame.py(glyph.y),
            width = frame.dx(glyph.width),
            height = frame.dy(glyph.height),
            color = rules.ink,
        )
        return true
    }

    /**
     * 延音线/连音线弧（`tie` / `slur`，L-D6c）。
     *
     * 排版层用二次贝塞尔曲线表示一条弧：`glyph.text` 是
     * `"u:<左端点千分比>:<右端点千分比>"` 或 `"d:..."`，控制点在盒的水平中点，
     * `u` 时在盒顶、`d` 时在盒底。渲染层据此重建曲线，用短折线逼近。
     *
     * 折线是**渲染层的笔法**，不是第二套坐标：端点、拱高、方向全部来自字形盒和
     * text；没有按事件序号或总宽重新定位。24 段对 1.5 mm 线距的弧已经足够平滑，
     * 也不依赖 Skia/Compose 的 Path API（三端共用同一套图元）。
     */
    private fun drawArc(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        val token = glyph.text ?: return false
        val parts = token.split(':')
        if (parts.size != 3) return false
        val above = when (parts[0]) {
            "u" -> true
            "d" -> false
            else -> return false
        }
        val left = parts[1].toIntOrNull()?.takeIf { it in 0..1000 } ?: return false
        val right = parts[2].toIntOrNull()?.takeIf { it in 0..1000 } ?: return false
        if (glyph.width <= 0.0 || glyph.height <= 0.0) return false

        val x0 = frame.px(glyph.x)
        val x1 = frame.px(glyph.x + glyph.width)
        val y0 = frame.py(glyph.y + glyph.height * (left / 1000.0))
        val y1 = frame.py(glyph.y + glyph.height * (right / 1000.0))
        val controlX = (x0 + x1) / 2.0
        val controlY = frame.py(if (above) glyph.y else glyph.y + glyph.height)
        val stroke = frame.stroke(rules.arc_stroke_spaces * space)

        var prevX = x0
        var prevY = y0
        for (step in 1..ARC_SEGMENTS) {
            val t = step.toDouble() / ARC_SEGMENTS
            val inverse = 1.0 - t
            val x = inverse * inverse * x0 + 2.0 * inverse * t * controlX + t * t * x1
            val y = inverse * inverse * y0 + 2.0 * inverse * t * controlY + t * t * y1
            target.line(prevX, prevY, x, y, stroke, rules.ink)
            prevX = x
            prevY = y
        }
        return true
    }

    /**
     * 印刷滑音/滑奏线（`glissando` 字形，RFC-2026-015）。
     *
     * 排版层把直线的两个端点压进字形盒：`text` 是 `g:<左端点千分比>:<右端点千分比>`，
     * 分数是端点 y 在盒高内的位置。渲染层只按这两个端点画一条直线——没有拱高、
     * 没有自定义曲线，也不是第二套坐标。
     */
    private fun drawGlissando(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        val token = glyph.text ?: return false
        val parts = token.split(':')
        if (parts.size != 3 || parts[0] != "g") return false
        val left = parts[1].toIntOrNull()?.takeIf { it in 0..1000 } ?: return false
        val right = parts[2].toIntOrNull()?.takeIf { it in 0..1000 } ?: return false
        if (glyph.width <= 0.0 || glyph.height <= 0.0) return false
        val x0 = frame.px(glyph.x)
        val x1 = frame.px(glyph.x + glyph.width)
        val y0 = frame.py(glyph.y + glyph.height * (left / 1000.0))
        val y1 = frame.py(glyph.y + glyph.height * (right / 1000.0))
        val stroke = frame.stroke(rules.arc_stroke_spaces * space)
        target.line(x0, y0, x1, y1, stroke, rules.ink)
        return true
    }

    /**
     * RFC-2026-019 printed hairpin.  `text` is the opening direction:
     * crescendo opens to the right (thin at left, full height at right);
     * diminuendo closes to the right.  Both ends are the layout box's own
     * x/y — the renderer does not recompute any second coordinate.
     */
    private fun drawHairpin(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        val kind = glyph.text ?: return false
        if (kind != "crescendo" && kind != "diminuendo") return false
        if (glyph.width <= 0.0 || glyph.height <= 0.0) return false
        val left = frame.px(glyph.x)
        val right = frame.px(glyph.x + glyph.width)
        val top = frame.py(glyph.y)
        val bottom = frame.py(glyph.y + glyph.height)
        val mid = frame.py(glyph.y + glyph.height / 2.0)
        val stroke = frame.stroke(rules.arc_stroke_spaces * space)
        if (kind == "crescendo") {
            target.line(left, mid, right, top, stroke, rules.ink)
            target.line(left, mid, right, bottom, stroke, rules.ink)
        } else {
            target.line(left, top, right, mid, stroke, rules.ink)
            target.line(left, bottom, right, mid, stroke, rules.ink)
        }
        return true
    }

    /**
     * RFC-2026-023 printed technique text ("P.M.") with its dashed continuation
     * and right end tick.  Text and dashes share the single layout box: the
     * text is left-aligned at the box left; the dashed line runs from the text
     * advance to the end tick at the box right.  A continuation piece (span
     * started in an earlier layout system) carries empty text and only dashes.
     */
    private fun drawTechniqueText(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        if (glyph.width <= 0.0 || glyph.height <= 0.0) return false
        val text = glyph.text?.trim().orEmpty()
        val em = frame.dy(emFor(glyph))
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        var cursor = frame.px(glyph.x)
        if (text.isNotEmpty()) {
            val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
            target.text(text, cursor, baselineY, em, FontFace.TEXT, rules.ink)
            cursor += font.advance(text, em, FontFace.TEXT) + frame.dx(0.2 * space)
        }
        val right = frame.px(glyph.x + glyph.width)
        val stroke = frame.stroke(rules.arc_stroke_spaces * space)
        val top = frame.py(glyph.y)
        val bottom = frame.py(glyph.y + glyph.height)
        // Right end tick: inside the box's right edge (half stroke padding).
        val tickX = right - stroke / 2.0
        target.line(tickX, top, tickX, bottom, stroke, rules.ink)
        // Dashed continuation between the text and the end tick.
        val dash = frame.dx(0.55 * space).coerceAtLeast(1.0)
        val gap = frame.dx(0.45 * space).coerceAtLeast(1.0)
        var x = cursor
        while (x + dash <= tickX - gap * 0.5) {
            target.line(x, centerY, x + dash, centerY, stroke, rules.ink)
            x += dash + gap
        }
        return true
    }

    /**
     * 印刷演奏法（`articulation` 字形，RFC-2026-016）。本轮只消费 `tenuto`：
     * 排版层把短横压进字形盒，渲染层只按盒中心画一条水平实线（线粗 = 盒高），
     * 没有第二套坐标。未知/未支持的 token 返回 false，由调用方计入 skipped。
     */
    private fun drawArticulation(glyph: Glyph, frame: Frame, target: RenderTarget, space: Double): Boolean {
        if (glyph.width <= 0.0 || glyph.height <= 0.0) return false
        when (glyph.text) {
            "tenuto" -> {
                drawLine(glyph, frame, target)
                return true
            }
            // RFC-2026-020: printed accent (>) is two thin lines meeting at the
            // right midpoint of the layout-provided box.
            "accent" -> {
                val left = frame.px(glyph.x)
                val right = frame.px(glyph.x + glyph.width)
                val top = frame.py(glyph.y)
                val bottom = frame.py(glyph.y + glyph.height)
                val mid = frame.py(glyph.y + glyph.height / 2.0)
                val stroke = frame.stroke(rules.arc_stroke_spaces * space)
                target.line(left, top, right, mid, stroke, rules.ink)
                target.line(left, bottom, right, mid, stroke, rules.ink)
                return true
            }
            else -> return false
        }
    }

    /**
     * 符尾（`flag` 字形，L-D6b）：排版层的 `text` 是 "eighth_up" 等语义 token，
     * `x` = 符干右缘，`y` 是符尾盒顶。L-D6l 起装饰音符尾另带 "grace:<千分比>:" 前缀，
     * 以缩放后的 em 画同一套 SMuFL 符尾。
     *
     * 关键约定：**上符干的符尾墨迹从符干端点向下伸，下符干向上伸**（SMuFL flag
     * 的 origin 在符干端点）。所以不能按盒中心对齐，必须把墨迹的顶/底边对到杆端：
     * 上符干端点 = 盒顶（`glyph.y`），下符干端点 = 盒底（`glyph.y + height`）。
     * 这样多旗符尾（16/32/64 分）的旗尖也不会跑到符干端点之外。
     */
    private fun drawFlag(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        // L-D6l：装饰音符尾的 token 形如 "grace:750:sixteenth_up"；TAB 符尾用通用
        // "scale:600:eighth_down"。前缀里的千分比是排版层给的缩放。
        val raw = glyph.text ?: return false
        var scale = 1.0
        var token = raw
        val scalePrefix = when {
            raw.startsWith(GRACE_SCALE_PREFIX) -> GRACE_SCALE_PREFIX
            raw.startsWith(SCALE_PREFIX) -> SCALE_PREFIX
            else -> null
        }
        if (scalePrefix != null) {
            val rest = raw.removePrefix(scalePrefix)
            val sep = rest.indexOf(':')
            if (sep <= 0) return false
            val milli = rest.substring(0, sep).toIntOrNull() ?: return false
            if (milli <= 0) return false
            scale = milli / 1000.0
            token = rest.substring(sep + 1)
        }
        val symbol = Smufl.flag(token) ?: return false
        val up = token.endsWith("_up")
        val stemX = frame.px(glyph.x)
        val tipY = if (up) frame.py(glyph.y) else frame.py(glyph.y + glyph.height)
        if (!font.hasMusicFace) {
            // 降级：从杆端向右甩一条短斜线，至少能看出这里有符尾。
            val reach = frame.dx(space * 0.9 * scale)
            val drop = frame.dy(space * (if (up) 1.1 else -1.1) * scale)
            target.line(stemX, tipY, stemX + reach, tipY + drop, frame.stroke(space * 0.22), rules.ink)
            return true
        }
        val em = frame.dy(rules.music_em_spaces * space * scale)
        val ink = font.inkBounds(symbol, em, FontFace.MUSIC)
        val baselineY = if (up) tipY - ink.top else tipY - ink.bottom
        target.text(
            text = symbol,
            x = stemX - ink.left,
            baselineY = baselineY,
            em = em,
            face = FontFace.MUSIC,
            color = rules.ink,
        )
        return true
    }

    private fun drawRest(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        if (!font.hasMusicFace) {
            // 降级：小实心方块，至少让人看出这里有个休止符。
            target.fillRect(
                x = frame.px(glyph.x),
                y = frame.py(glyph.y),
                width = frame.dx(glyph.width) * 0.5,
                height = frame.dy(glyph.height),
                color = rules.ink,
            )
            return true
        }
        val em = frame.dy(rules.music_em_spaces * space)
        val symbol = Smufl.rest(glyph.text)
        val ink = font.inkBounds(symbol, em, FontFace.MUSIC)
        // 字形盒中心是 SMuFL 原点（布局层已按休止符种类放到中线/第四线），不是墨迹
        // 中心：全休止符从原点向下悬挂、二分休止符从原点向上坐，其他休止符以原点
        // 为基准上下伸展。横向仍按墨迹居中到事件 x。
        val originY = frame.py(glyph.y + glyph.height / 2.0)
        target.text(
            text = symbol,
            x = frame.px(glyph.x + glyph.width / 2.0) - ink.centerX,
            baselineY = originY,
            em = em,
            face = FontFace.MUSIC,
            color = rules.ink,
        )
        return true
    }

    // ── 文字级字形（字号 = Glyph.height，契约 T-0207 约定）───────────────────

    /**
     * 品位数字：压在弦线上，并把弦线在数字背后断开（制谱惯例）。
     *
     * 字号**必须**取 `glyph.height`（契约：文本字形 height 就是字号），不能按 advance
     * 反推——spike 在 20 px em 下量到 `fingering1` 的 advance 只有 7.6 px，按 advance
     * 判字号会把数字画小一半。
     */
    private fun drawFretNumber(glyph: Glyph, space: Double, frame: Frame, target: RenderTarget): Boolean {
        val text = glyph.text ?: return false
        val em = frame.dy(emFor(glyph))
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val ink = font.inkBounds(text, em, FontFace.TEXT)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        val penX = centerX - font.advance(text, em, FontFace.TEXT) / 2.0

        if (rules.cut_string_line_under_fret) {
            val pad = frame.dy(rules.fret_hole_padding_spaces * space)
            val holeX = penX + ink.left - pad
            val holeY = baselineY + ink.top - pad
            val holeWidth = ink.width + 2 * pad
            val holeHeight = ink.height + 2 * pad
            target.fillRect(
                x = holeX,
                y = holeY,
                width = holeWidth,
                height = holeHeight,
                color = rules.paper,
            )
            if (rules.fret_digit_outline) {
                val stroke = frame.stroke(rules.fret_digit_outline_stroke_spaces * space)
                target.fillRect(holeX, holeY, holeWidth, stroke, rules.ink)
                target.fillRect(holeX, holeY + holeHeight - stroke, holeWidth, stroke, rules.ink)
                target.fillRect(holeX, holeY, stroke, holeHeight, rules.ink)
                target.fillRect(holeX + holeWidth - stroke, holeY, stroke, holeHeight, rules.ink)
            }
        }
        target.text(text, penX, baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    /**
     * 左手圈号：圆环由渲染层画，数字用 SMuFL fingering 码位（U+E880+n）。
     *
     * 二者都用**字形盒中心**定位（= 排版层给的 event_x 与纵向留白），渲染层不另算坐标。
     * 圈号是合成的：Bravura 的 fingering 块是斜体数字而不是圈号，U+2460 那套圈号在正文
     * 字体里是 .notdef，所以圈只能自己画（见 [RenderRules.finger_ring] 的说明）。
     */
    private fun drawLeftFinger(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        val finger = glyph.text?.trim()?.toIntOrNull()
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val boxEm = emFor(glyph, forced = rules.text_em_spaces * space)
        val em = frame.dy(boxEm)

        val musicGlyph = finger?.let { Smufl.fingering(it) }
        val digitText = musicGlyph?.takeIf { font.hasMusicFace } ?: finger?.toString() ?: return false
        val digitFace = if (musicGlyph != null && font.hasMusicFace) FontFace.MUSIC else FontFace.TEXT
        val digitEm = if (rules.finger_ring) {
            val ratio = if (digitFace == FontFace.MUSIC) {
                // Bravura 的 fingering 数字墨迹只有约 0.383 em，需要放大字号才能填满圈。
                rules.finger_ring_digit_em_ratio
            } else {
                // 正文字体数字的大写高度约 0.7 em，沿用旧比例，避免撑出圆环。
                rules.finger_ring_fallback_digit_em_ratio
            }
            em * ratio
        } else {
            em
        }

        if (rules.finger_ring) {
            val boxSize = minOf(frame.dx(glyph.width), frame.dy(glyph.height))
            val stroke = frame.stroke(rules.finger_ring_stroke_spaces * space)
            val radius = (boxSize - stroke) / 2.0
            if (radius > 0.0) target.strokeCircle(centerX, centerY, radius, stroke, rules.ink)
        }

        val ink = font.inkBounds(digitText, digitEm, digitFace)
        val baselineY = if (digitFace == FontFace.TEXT) {
            centerY + font.capHeight(digitEm, FontFace.TEXT) / 2.0
        } else {
            centerY - ink.centerY
        }
        target.text(digitText, centerX - ink.centerX, baselineY, digitEm, digitFace, rules.ink)
        return true
    }

    /**
     * 把位号（L-D9，`position` 字形）：大写罗马数字，正文字体。
     *
     * 与品位数字同样的文字通路：字号 = `glyph.height`（契约），中心 = 字形盒中心，
     * 纵向按大写高度居中；横向位置只来自 `glyph.x / width`（它们由 `event_x` 派生）。
     * 排版层已经把 y 放到五线谱之上并避开高音，渲染层不再算第二套纵向位置。
     */
    /**
     * L-D16：和弦名（`chord_symbol`）。与把位号同一套文字高度/基线，但**左对齐**在
     * 字形盒左边缘（= 排版层使用的 event_x），不按盒宽居中；盒宽是按字符数估算的
     * 重叠检测宽度，不能拿来反推落笔点。
     */
    private fun drawChordSymbol(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val text = glyph.text?.trim() ?: return false
        if (text.isEmpty()) return false
        val em = frame.dy(emFor(glyph))
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        target.text(text, frame.px(glyph.x), baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    /** A-2 行首/弦名类文本：排版盒的右缘是锚点，按实际 advance 右对齐。 */
    private fun drawRightAlignedText(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val text = glyph.text?.trim() ?: return false
        if (text.isEmpty()) return false
        val em = frame.dy(emFor(glyph))
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        val right = frame.px(glyph.x + glyph.width)
        target.text(
            text = text,
            x = right - font.advance(text, em, FontFace.TEXT),
            baselineY = baselineY,
            em = em,
            face = FontFace.TEXT,
            color = rules.ink,
        )
        return true
    }

    /** R76：竖排 TAB 的 T/A/B 单字，使用粗衬线展示字体（区别于品位数字的正文字体）。 */
    private fun drawTabLabel(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val text = glyph.text?.trim() ?: return false
        if (text.isEmpty()) return false
        val em = frame.dy(emFor(glyph))
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val baselineY = centerY + font.capHeight(em, FontFace.SERIF_BOLD) / 2.0
        val right = frame.px(glyph.x + glyph.width)
        target.text(
            text = text,
            x = right - font.advance(text, em, FontFace.SERIF_BOLD),
            baselineY = baselineY,
            em = em,
            face = FontFace.SERIF_BOLD,
            color = rules.ink,
        )
        return true
    }

    private fun drawPosition(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val text = glyph.text ?: return false
        if (text.isEmpty()) return false
        val em = frame.dy(emFor(glyph))
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        val penX = centerX - font.advance(text, em, FontFace.TEXT) / 2.0
        target.text(text, penX, baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    /**
     * 力度记号（L-D6i，`dynamic` 字形）：排版层把盒中心放在 `event_x`、盒顶放在
     * 六线谱下方；这里按盒中心把 SMuFL 力度字形墨迹居中。已知 token（p/pp/mf/ff…）
     * 映射 Bravura Dynamics 区；未知自由文本（如 "cresc."）退回正文字体，不丢内容。
     */
    private fun drawDynamic(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        val wire = glyph.text?.trim() ?: return false
        if (wire.isEmpty()) return false
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val symbol = Smufl.dynamic(wire)
        if (symbol != null && font.hasMusicFace) {
            val em = frame.dy(rules.music_em_spaces * space)
            val ink = font.inkBounds(symbol, em, FontFace.MUSIC)
            target.text(
                text = symbol,
                x = centerX - ink.centerX,
                baselineY = centerY - ink.centerY,
                em = em,
                face = FontFace.MUSIC,
                color = rules.ink,
            )
            return true
        }
        val em = frame.dy(rules.text_em_spaces * space)
        val advance = font.advance(wire, em, FontFace.TEXT)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        target.text(wire, centerX - advance / 2.0, baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    /**
     * 临时记号（L-D6a，`accidental` 字形）：排版层给的是符头左侧的盒（x/width）与
     * 字形盒中心 y；这里只按盒中心与 SMuFL 墨迹中心落笔，不再算横向偏移。
     * 文本是契约 wire 值（sharp/flat/...）；无音乐字体时降级为正文字符 ♯/♭/♮。
     */
    private fun drawAccidental(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        val wire = glyph.text ?: return false
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val symbol = Smufl.accidental(wire)
        if (symbol != null && font.hasMusicFace) {
            val em = frame.dy(rules.music_em_spaces * space)
            val ink = font.inkBounds(symbol, em, FontFace.MUSIC)
            target.text(
                text = symbol,
                x = centerX - ink.centerX,
                baselineY = centerY - ink.centerY,
                em = em,
                face = FontFace.MUSIC,
                color = rules.ink,
            )
            return true
        }
        val fallback = Smufl.accidentalFallback(wire) ?: return false
        val em = frame.dy(emFor(glyph))
        val advance = font.advance(fallback, em, FontFace.TEXT)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        target.text(fallback, centerX - advance / 2.0, baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    /**
     * 拍号数字（L-D6j，`time_signature` 字形）：排版层一个分子/分母各给一个字形盒，
     * 盒中心就是数字组的墨迹中心；这里按 SMuFL time signature 区逐字排。12/8 的
     * 两位分子按数字组的总墨迹包围盒水平居中，垂直按数字包围盒中心对齐。无音乐
     * 字体时退回正文字体画整个数字串。
     */
    private fun drawTimeSignature(
        glyph: Glyph,
        space: Double,
        frame: Frame,
        target: RenderTarget,
    ): Boolean {
        val text = glyph.text?.trim().orEmpty()
        if (text.isEmpty() || text.any { it !in '0'..'9' }) return false
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        if (font.hasMusicFace) {
            val em = frame.dy(rules.music_em_spaces * space)
            val symbols = text.mapNotNull { Smufl.timeSignatureDigit(it) }
            if (symbols.size != text.length) return false
            val inks = symbols.map { font.inkBounds(it, em, FontFace.MUSIC) }
            val advances = symbols.map { font.advance(it, em, FontFace.MUSIC) }
            var cursor = 0.0
            var left = Double.MAX_VALUE
            var right = -Double.MAX_VALUE
            var top = Double.MAX_VALUE
            var bottom = -Double.MAX_VALUE
            for (index in symbols.indices) {
                val ink = inks[index]
                left = minOf(left, cursor + ink.left)
                right = maxOf(right, cursor + ink.right)
                top = minOf(top, ink.top)
                bottom = maxOf(bottom, ink.bottom)
                cursor += advances[index]
            }
            val penX = centerX - (left + right) / 2.0
            val baselineY = centerY - (top + bottom) / 2.0
            cursor = penX
            for (index in symbols.indices) {
                target.text(symbols[index], cursor, baselineY, em, FontFace.MUSIC, rules.ink)
                cursor += advances[index]
            }
            return true
        }
        val em = frame.dy(rules.text_em_spaces * space)
        val advance = font.advance(text, em, FontFace.TEXT)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        target.text(text, centerX - advance / 2.0, baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    /** 右手字母 p/i/m/a：正文字体，按大写高度视觉居中。 */
    private fun drawRightFinger(glyph: Glyph, frame: Frame, target: RenderTarget): Boolean {
        val raw = glyph.text ?: return false
        val text = Smufl.rightHand(raw)
        if (text.isEmpty()) return false
        val em = frame.dy(emFor(glyph))
        val centerX = frame.px(glyph.x + glyph.width / 2.0)
        val centerY = frame.py(glyph.y + glyph.height / 2.0)
        val baselineY = centerY + font.capHeight(em, FontFace.TEXT) / 2.0
        val penX = centerX - font.advance(text, em, FontFace.TEXT) / 2.0
        target.text(text, penX, baselineY, em, FontFace.TEXT, rules.ink)
        return true
    }

    // ── 小工具 ──────────────────────────────────────────────────────────────

    /** 契约约定：文本型字形的 `height` 就是字号（逻辑 px）。 */
    private fun emFor(glyph: Glyph, forced: Double? = null): Double {
        val fromGlyph = glyph.height.takeIf { it > 0.0 }
        return fromGlyph ?: forced ?: (rules.fallback_glyph_em_spaces * rules.fallback_space_px)
    }

    private companion object {
        const val KIND_LEDGER_LINE = "ledger_line"
        const val KIND_STAFF_LINE = "staff_line"
        const val KIND_STRING_LINE = "string_line"
        const val KIND_BARLINE = "barline"
        /** R76：system 左端起线与连接五线谱/六线谱的粗系统括线。 */
        const val KIND_START_BARLINE = "start_barline"
        const val KIND_SYSTEM_BRACKET = "system_bracket"
        const val KIND_CLEF = "clef"
        const val KIND_NOTEHEAD = "notehead"
        const val KIND_REST = "rest"
        const val KIND_FRET_NUMBER = "fret_number"
        const val KIND_LEFT_FINGER = "left_finger"
        const val KIND_RIGHT_FINGER = "right_finger"
        const val KIND_POSITION = "position"
        const val KIND_DYNAMIC = "dynamic"
        const val KIND_ACCIDENTAL = "accidental"
        const val KIND_KEY_SIGNATURE = "key_signature"
        const val KIND_TIME_SIGNATURE = "time_signature"
        const val KIND_STEM = "stem"
        const val KIND_FLAG = "flag"
        const val KIND_BEAM = "beam"
        const val KIND_TAB_STEM = "tab_stem"
        const val KIND_TAB_FLAG = "tab_flag"
        const val KIND_TAB_BEAM = "tab_beam"
        const val KIND_GRACE_SLASH = "grace_slash"
        const val GRACE_SCALE_PREFIX = "grace:"
        /** TAB 符尾的通用缩放前缀：`scale:<千分比>:<wire>_down`。 */
        const val SCALE_PREFIX = "scale:"
        const val KIND_DOT = "dot"
        const val KIND_TIE = "tie"
        const val KIND_SLUR = "slur"
        const val KIND_TAB_TIE = "tab_tie"
        const val KIND_TAB_SLUR = "tab_slur"
        const val KIND_TAB_TECHNIQUE = "tab_technique"
        const val KIND_GLISSANDO = "glissando"
        const val KIND_ARTICULATION = "articulation"
        const val KIND_CHORD_SYMBOL = "chord_symbol"
        const val KIND_EXPRESSION_TEXT = "expression_text"
        const val KIND_TEMPO = "tempo"
        const val KIND_REHEARSAL_MARK = "rehearsal_mark"
        const val KIND_HAIRPIN = "hairpin"
        const val KIND_TECHNIQUE_TEXT = "technique_text"
        const val KIND_STRING_NAME = "string_name"
        const val KIND_MEASURE_NUMBER = "measure_number"
        /** 整改 A-2：三连音数字 `3`（五线谱侧在组顶上方、六线谱侧在 TAB 节奏下方）。 */
        const val KIND_TUPLET = "tuplet"

        /** L-D6f 斜符杠的 `Glyph.text` 前缀：后跟每 px 横向位移的千分比。 */
        const val SLOPE_PREFIX = "s:"

        /** 二次贝塞尔曲线的折线段数；只影响曲线平滑度，不参与坐标决定。 */
        const val ARC_SEGMENTS: Int = 24
    }
}
