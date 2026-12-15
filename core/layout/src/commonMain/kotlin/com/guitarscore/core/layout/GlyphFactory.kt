package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import kotlin.math.max
import kotlin.time.TimeSource

/*
 * 字形装配：把「列 + x + 纵向几何」翻译成契约的 Glyph 列表。
 *
 * 坐标约定（契约没写死，这里定下来并作为渲染层的唯一读法）：
 * - `Glyph.x / Glyph.y` 是**字形包围盒左上角**，页面逻辑坐标，左边缘为 0；
 * - 文本型字形的 `height` 就是字号，渲染层按它设 Skia Font 尺寸，**不要按 advance 判字号**
 *   （spike §2.3：fingering1 在 20 px em 下 advance 只有 7.6 px，但墨迹高 1.14 em）；
 * - `text` 只对文本型字形非空：品位数字 = "5"，左手圈号 = "2"（渲染层映射到 Bravura
 *   U+E880+n），右手 = "p"/"i"/"m"/"a"；
 * - `Glyph.kind` 用契约示例里的名字；五线谱线用 "staff_line"，六线谱线用 "string_line"，
 *   两者必须能被渲染层区分（线宽/抗锯齿一致，只是语义不同）；谱表外的加线用
 *   "ledger_line"（T-0303 新增，**契约 `Glyph.kind` 是开放字符串**，不需要加枚举值）。
 *
 * # 谱表外加线（`ledger_line`，T-0303）
 *
 * 五线谱的最下面一条线是 E4（[VerticalMapper.E4_DIATONIC_INDEX]），每个自然音级差半个
 * space。线位是**偶数步**（E4 = 0、C4 = −2、A3 = −4 …），空格是奇数步。于是「一个音要
 * 几条加线」有一条纯算术规则（[VerticalMapper.ledgerLineSteps]）：
 *
 * - 谱表下方：从 −2 起、每 −2 加一条，直到不高于本音（A3 = −4 → 2 条；G3 = −5 → 2 条；
 *   C4 = −2 → 1 条）；
 * - 谱表上方：从 +10 起、每 +2 加一条，直到不低于本音（A5 = +10 → 1 条）。
 *
 * 这些数字与本页实测的 7 个谱表外音（C4×3 / A3×1 / G3×3）逐一对得上，见
 * `docs/handoff/renderer.md` §6.5。加线是第 1 级（符头与谱线）字形：不可移动，
 * 其他标记（圈号/pima/品位数字）给它让路（[VerticalAvoidance]）。
 *
 * # 两阶段：先发射草稿，再纵向分配（T-0301）
 *
 * 1. **发射**（[emitEventGlyphs]）：只决定「这个字形想待在哪」——x 仍然只从 `event_x` 派生
 *    （`x ± 半宽`，中心 = event_x），y 是锚点（品位数字居中在弦线、左手圈号在其上、
 *    右手 pima 在其下）。不产生 `Glyph`，只产生 [GlyphDraft]。
 * 2. **纵向分配**（[VerticalAvoidance.resolve]）：逐列把同一 `event_x` 上的标记错开、
 *    或者按优先级丢弃（记账见 [AvoidanceLedger]）。**只改 y，不碰 x**（F-04）。
 * 3. **装配**：把留下的草稿按顺序转成 `Glyph`，`glyph_id` 在这里按最终下标编号，
 *    所以丢弃不会留下 id 空洞。
 *
 * 被丢弃的只会是第 4 级以下的标记（品位数字/圈号/pima），而且「低优先级先丢」由
 * [VerticalAvoidance] 保证；符头、谱线、小节线、谱号永远不参与分配。
 */

/** 纵向定位：把音高/弦号换算成页面逻辑 y。 */
internal class VerticalMapper(
    private val rules: LayoutRules,
    private val staff_top: Double,
) {
    private val space = rules.space_px
    val staff_bottom: Double = staff_top + rules.staff_height_spaces * space
    val tab_top: Double = staff_bottom + rules.staff_to_tab_gap_spaces * space
    val tab_bottom: Double = tab_top + rules.tab_height_spaces * space
    val content_bottom: Double get() = tab_bottom

    /** 五线谱最上面一条线的「半 space 步数」（E4 = 0 起算）：5 线 → 8。 */
    private val topLineStep: Int = (rules.staff_line_count - 1) * 2

    /** 五线谱上的 y：符头中心。基准是「最下面一条线 = E4（吉他谱写作谱面 E4）」。 */
    fun staffY(event: LayoutEvent): Double {
        if (event.is_rest) return staff_bottom - 2.0 * space // 休止符居中于第三线附近
        val steps = staffSteps(event) ?: return staff_bottom - 2.0 * space
        return staffStepsY(steps)
    }

    /** 半 space 步数 → 符头中心 y（E4 在最下面一条线上）。 */
    fun staffStepsY(steps: Int): Double = staff_bottom - steps * space / 2.0

    /**
     * 本音相对 E4 的半 space 步数：每升高一个自然音级 +1，所以线位是偶数步。
     * 没有可用的音高时返回 null（调用方退化到休止符位置）。
     */
    fun staffSteps(event: LayoutEvent): Int? {
        if (event.is_rest) return null
        val diatonic = diatonicIndexOf(event.source.pitch_name)
            ?: midiDiatonicIndex(event.source.pitch_midi)
            ?: return null
        return diatonic - E4_DIATONIC_INDEX
    }

    /**
     * 一个音需要的加线线位（半 space 步数，升序）。规则见文件头：
     *
     * - 谱表上方（steps > topLineStep）：从 topLineStep + 2 起，每 +2 一条，直到 ≤ steps；
     * - 谱表下方（steps < 0）：从 −2 起，每 −2 一条，直到 ≥ steps；
     * - 谱表内（0 ≤ steps ≤ topLineStep）：一条都不要。
     *
     * 判据是「线位 ≤ 本音」而不是「空格 ≤ 本音」：A3（−4）自己坐在第 2 条加线上，
     * 也要画第 2 条；G3（−5）在第 2 条加线下方的空格里，只画到第 2 条。
     */
    fun ledgerLineSteps(steps: Int): List<Int> {
        if (steps > topLineStep) {
            val out = ArrayList<Int>(2)
            var line = topLineStep + 2
            while (line <= steps) {
                out.add(line)
                line += 2
            }
            return out
        }
        if (steps >= 0) return emptyList()
        val out = ArrayList<Int>(2)
        var line = -2
        while (line >= steps) {
            out.add(line)
            line -= 2
        }
        return out
    }

    /** 六线谱上某根弦的线 y。第 1 弦（最细）在最上，第 6 弦在最下（制谱惯例）。 */
    fun tabLineY(stringId: Int): Double? {
        if (stringId !in 1..rules.tab_string_count) return null
        return tab_top + (stringId - 1) * rules.tab_string_spacing_px
    }

    /** 五线谱 5 条线的 y（首线到末线）。 */
    fun staffLineYs(): List<Double> = List(rules.staff_line_count) { index -> staff_top + index * space }

    /** 六线谱 6 条弦线的 y（1 弦到 6 弦）。 */
    fun tabLineYs(): List<Double> = List(rules.tab_string_count) { index -> tab_top + index * rules.tab_string_spacing_px }

    companion object {
        /** E4 的自然音级（八度 × 7 + 音名序号，C=0…B=6）。 */
        const val E4_DIATONIC_INDEX: Int = 4 * 7 + 2 /* E */

        private val LETTER_INDEX = mapOf(
            'C' to 0, 'D' to 1, 'E' to 2, 'F' to 3, 'G' to 4, 'A' to 5, 'B' to 6,
        )

        /** 每个半音对应的自然音级（升号拼写），用于 pitch_name 缺失时兜底。 */
        private val NATURAL_LETTER_BY_PITCH_CLASS = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)

        internal fun diatonicIndexOf(pitchName: String?): Int? {
            if (pitchName.isNullOrBlank()) return null
            val letter = LETTER_INDEX[pitchName.first().uppercaseChar()] ?: return null
            val octave = pitchName.last().digitToIntOrNull() ?: return null
            return octave * 7 + letter
        }

        internal fun midiDiatonicIndex(midi: Int?): Int? {
            if (midi == null || midi !in 0..127) return null
            val octave = midi / 12 - 1
            return octave * 7 + NATURAL_LETTER_BY_PITCH_CLASS[midi % 12]
        }
    }
}

/**
 * 生成一个 system 的全部字形。
 *
 * 排列顺序固定（先线、再谱号、再逐列事件、列间小节线、收尾小节线），因此同一输入的
 * `glyphs` 列表逐项相等（幂等断言依赖这一点）。纵向避让只在列内调整 y / 丢弃低优先级标记，
 * 不改变这个顺序。
 */
internal class GlyphFactory(
    private val rules: LayoutRules,
    /**
     * 标注密度四档（ADR-044 / 路线 §7.2）。由 [ScoreLayoutEngine] 的构造参数传入，
     * 只影响**发射哪些字形**，不影响列、x、断行、分页与 system 高。
     */
    private val annotation: AnnotationLevel = AnnotationLevel.FULL,
) {

    private val avoidance = VerticalAvoidance(rules)

    fun build(
        systemIndex: Int,
        slice: SystemSlice,
        xs: DoubleArray,
        justified: Boolean,
        leftMargin: Double,
        rightEdge: Double,
        yTop: Double,
        columns: List<LayoutColumn>,
        ledger: AvoidanceLedger,
    ): List<Glyph> {
        val space = rules.space_px
        val vertical = VerticalMapper(rules, staff_top = yTop)
        val drafts = ArrayList<GlyphDraft>()

        // 不拉满的末行：谱线画到最后一个音符之后一点，而不是硬撑到页宽。
        val contentRight = if (justified) {
            rightEdge
        } else {
            xs[xs.size - 1] + rules.trailing_barline_spaces * space
        }
        val lineWidth = max(0.0, contentRight - leftMargin)

        // 纵向避让的合法带：不许压最后一条五线谱线；下方可以用系统的下留白（留给右手标记）。
        val bandTop = vertical.staff_bottom + rules.staff_line_thickness_spaces * space / 2.0
        val bandBottom = vertical.tab_bottom + rules.system_padding_bottom_spaces * space

        // 1) 五线谱线
        vertical.staffLineYs().forEach { lineY ->
            drafts.addDraft(
                kind = "staff_line",
                x = leftMargin,
                y = lineY - rules.staff_line_thickness_spaces * space / 2.0,
                width = lineWidth,
                height = rules.staff_line_thickness_spaces * space,
                text = null,
                eventLinearIndex = null,
            )
        }
        // 2) 六线谱弦线：间距必须 = tab_string_spacing_spaces space（默认 2 space）。
        //    NONE（纯谱）隐藏整块六线谱，连弦线都不发射（路线 §7.2 表）。
        if (annotation.showsTab) {
            vertical.tabLineYs().forEach { lineY ->
                drafts.addDraft(
                    kind = "string_line",
                    x = leftMargin,
                    y = lineY - rules.staff_line_thickness_spaces * space / 2.0,
                    width = lineWidth,
                    height = rules.staff_line_thickness_spaces * space,
                    text = null,
                    eventLinearIndex = null,
                )
            }
        }
        // 3) 谱号占位（真正的 G 谱号由渲染层按 SMuFL 4 space 尺度画）
        //    占位宽 2.8 space 覆盖 Bravura 墨迹实宽 2.68 space；首列中心由排版放在
        //    `clef_inset + clef_width + clef_first_column_gap` 之后（LayoutRules），
        //    所以谱号与第一列音符不再重叠。
        drafts.addDraft(
            kind = "clef",
            x = leftMargin + rules.clef_inset_spaces * space,
            y = vertical.staffLineYs().first(),
            width = rules.clef_width_spaces * space,
            height = rules.staff_height_spaces * space,
            text = null,
            eventLinearIndex = null,
        )

        // 4) 阶段一：逐列发射草稿 + 列间小节线，按最终顺序攒成「块」。
        //    分两阶段只是为了**只计避让**：草稿发射不算进 5 ms 预算里，也避免每列两次
        //    单调时钟调用（800 列实测会吃掉构建时间的 7%）。
        val chunks = ArrayList<GlyphChunk>(slice.column_count * 2)
        for (offset in 0 until slice.column_count) {
            val column = columns[slice.first_column + offset]
            val x = xs[offset]

            if (offset > 0 && column.is_measure_start) {
                val barlineX = (xs[offset - 1] + x) / 2.0
                chunks.add(GlyphChunk(listOf(barlineDraft(barlineX, vertical)), GlyphChunk.NO_COLUMN))
            }

            val columnDrafts = ArrayList<GlyphDraft>(column.events.size * 4)
            for (event in column.events) {
                emitEventGlyphs(columnDrafts, event, x, vertical)
            }
            removeDuplicateLedgerLines(columnDrafts)
            if (columnDrafts.isNotEmpty()) {
                chunks.add(GlyphChunk(columnDrafts, offset))
            }
        }

        // 5) 收尾小节线
        chunks.add(GlyphChunk(listOf(barlineDraft(contentRight, vertical)), GlyphChunk.NO_COLUMN))

        // 6) 阶段二（计时）：逐列避让并装配。只改 y / 丢弃，x 原样带出。
        val started = TimeSource.Monotonic.markNow()
        for (chunk in chunks) {
            if (chunk.column_offset == GlyphChunk.NO_COLUMN) {
                drafts.addAll(chunk.drafts)
            } else {
                drafts.addAll(
                    avoidance.resolve(
                        column = chunk.drafts,
                        systemIndex = systemIndex,
                        columnOffset = chunk.column_offset,
                        bandTop = bandTop,
                        bandBottom = bandBottom,
                        ledger = ledger,
                    ),
                )
            }
        }
        ledger.addElapsed(started.elapsedNow().inWholeNanoseconds)

        // 7) 装配：id 按最终顺序编号（丢弃不产生空洞）
        return drafts.mapIndexed { index, draft -> draft.toGlyph("s$systemIndex-g$index") }
    }

    private fun emitEventGlyphs(
        columnDrafts: MutableList<GlyphDraft>,
        event: LayoutEvent,
        x: Double,
        vertical: VerticalMapper,
    ) {
        val space = rules.space_px

        if (event.is_rest) {
            val width = rules.notehead_width_spaces * space
            val height = rules.notehead_height_spaces * space
            columnDrafts.addDraft(
                kind = "rest",
                x = x - width / 2.0,
                y = vertical.staffY(event) - height / 2.0,
                width = width,
                height = height,
                text = null,
                eventLinearIndex = event.primary_linear_index,
            )
            return
        }

        // 谱表外加线（第 1 级，不可移动）：先加线、后符头，制谱惯例是线在符头之下。
        val steps = vertical.staffSteps(event)
        if (steps != null) {
            emitLedgerLines(columnDrafts, event, x, steps, vertical)
        }

        // 五线谱符头：x 由「列」唯一决定，左右各半宽，保证符头中心 = event_x。
        val noteheadWidth = rules.notehead_width_spaces * space
        val noteheadHeight = rules.notehead_height_spaces * space
        columnDrafts.addDraft(
            kind = "notehead",
            x = x - noteheadWidth / 2.0,
            y = vertical.staffY(event) - noteheadHeight / 2.0,
            width = noteheadWidth,
            height = noteheadHeight,
            text = null,
            eventLinearIndex = event.primary_linear_index,
        )

        // 六线谱：只有拿到弦号才画。品位数字压在弦线上；左手圈号在上、右手字母在下。
        val stringId = event.string_id ?: return
        val lineY = vertical.tabLineY(stringId) ?: return
        val textHeight = rules.text_font_height_spaces * space

        val fret = event.fret
        if (fret != null && annotation.showsFretLabel(event.needs_fret_label)) {
            val digits = fret.toString().length
            val textWidth = digits * rules.text_char_width_spaces * space
            columnDrafts.addDraft(
                kind = "fret_number",
                x = x - textWidth / 2.0,
                y = lineY - textHeight / 2.0,
                width = textWidth,
                height = textHeight,
                text = fret.toString(),
                eventLinearIndex = event.primary_linear_index,
            )
        }

        if (annotation.showsFingering) event.left_finger?.let { finger ->
            columnDrafts.addDraft(
                kind = "left_finger",
                x = x - textHeight / 2.0,
                y = lineY - 1.25 * space - textHeight / 2.0,
                width = textHeight,
                height = textHeight,
                text = finger.toString(),
                eventLinearIndex = event.primary_linear_index,
            )
        }

        if (annotation.showsPima) event.right_finger?.let { finger ->
            val width = textHeight * 0.8
            columnDrafts.addDraft(
                kind = "right_finger",
                x = x - width / 2.0,
                y = lineY + 1.25 * space - textHeight / 2.0,
                width = width,
                height = textHeight,
                text = finger,
                eventLinearIndex = event.primary_linear_index,
            )
        }
    }

    /**
     * 谱表外加线：每个需要的线位画一条短横线，**中心 = event_x**、宽
     * [LayoutRules.ledger_line_width_spaces] = 1.7 space（符头 1.18 + 每侧 0.26 出边，
     * 取 1.2 时符头会把线整条盖住——见该字段的 KDoc）。线粗与谱线同值，渲染层按
     * `height` 当线粗、按 `y + height/2` 当线心（与 `staff_line` 同一个画法）。
     */
    private fun emitLedgerLines(
        columnDrafts: MutableList<GlyphDraft>,
        event: LayoutEvent,
        x: Double,
        steps: Int,
        vertical: VerticalMapper,
    ) {
        val space = rules.space_px
        val width = rules.ledger_line_width_spaces * space
        val thickness = rules.staff_line_thickness_spaces * space
        val lineSteps = vertical.ledgerLineSteps(steps)
        for (lineStep in lineSteps) {
            columnDrafts.addDraft(
                kind = "ledger_line",
                x = x - width / 2.0,
                y = vertical.staffStepsY(lineStep) - thickness / 2.0,
                width = width,
                height = thickness,
                text = null,
                eventLinearIndex = event.primary_linear_index,
            )
        }
    }

    /**
     * 同一列里两个音可能共用同一条加线（和弦里的 C4 + A3 都要 C4 那条线），
     * 只保留最先发射的一条——否则同一条线会被画两遍（重叠处抗锯齿变黑）。
     * 普通列没有加线（数量 < 2 直接返回），不复制列表。
     */
    private fun removeDuplicateLedgerLines(columnDrafts: MutableList<GlyphDraft>) {
        if (columnDrafts.count { it.kind == LEDGER_LINE_KIND } < 2) return
        val kept = ArrayList<GlyphDraft>(columnDrafts.size)
        val keptLineYs = ArrayList<Double>(2)
        for (draft in columnDrafts) {
            if (draft.kind == LEDGER_LINE_KIND) {
                val sameLine = keptLineYs.any { kotlin.math.abs(it - draft.y) < LEDGER_LINE_SAME_Y_EPSILON }
                if (sameLine) continue
                keptLineYs.add(draft.y)
            }
            kept.add(draft)
        }
        columnDrafts.clear()
        columnDrafts.addAll(kept)
    }

    private fun barlineDraft(x: Double, vertical: VerticalMapper): GlyphDraft {
        // NONE 下六线谱隐藏，小节线只画到五线谱末线；否则贯穿到 TAB 末线。
        val bottom = if (annotation.showsTab) vertical.content_bottom else vertical.staff_bottom
        return GlyphDraft(
            kind = "barline",
            x = x,
            y = vertical.staffLineYs().first(),
            width = rules.barline_thickness_spaces * rules.space_px,
            height = bottom - vertical.staffLineYs().first(),
            text = null,
            event_linear_index = null,
        )
    }

    /**
     * 一张「块」= 一段同属的字形草稿。[column_offset] ≥ 0 表示某一列的标记（要走避让），
     * [NO_COLUMN] 表示非列块（小节线等固定字形，原样并入）。
     */
    private class GlyphChunk(
        val drafts: List<GlyphDraft>,
        val column_offset: Int,
    ) {
        companion object {
            const val NO_COLUMN: Int = -1
        }
    }

    @Suppress("LongParameterList")
    private fun MutableList<GlyphDraft>.addDraft(
        kind: String,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        text: String?,
        eventLinearIndex: Int?,
    ) {
        add(
            GlyphDraft(
                kind = kind,
                x = x,
                y = y,
                width = width,
                height = height,
                text = text,
                event_linear_index = eventLinearIndex,
            ),
        )
    }

    private companion object {
        /** 谱表外加线的 kind（契约 `Glyph.kind` 是开放字符串，见文件头）。 */
        const val LEDGER_LINE_KIND: String = "ledger_line"

        /** 两条加线「同一个线位」的判据（逻辑 px）：1e-9 远小于线距，只吃掉浮点噪声。 */
        const val LEDGER_LINE_SAME_Y_EPSILON: Double = 1e-9
    }
}
