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
 *   两者必须能被渲染层区分（线宽/抗锯齿一致，只是语义不同）。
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

    /** 五线谱上的 y：符头中心。基准是「最下面一条线 = E4（吉他谱写作谱面 E4）」。 */
    fun staffY(event: LayoutEvent): Double {
        if (event.is_rest) return staff_bottom - 2.0 * space // 休止符居中于第三线附近
        val diatonic = diatonicIndexOf(event.source.pitch_name)
            ?: midiDiatonicIndex(event.source.pitch_midi)
        if (diatonic == null) return staff_bottom - 2.0 * space
        val steps = diatonic - E4_DIATONIC_INDEX
        return staff_bottom - steps * space / 2.0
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
internal class GlyphFactory(private val rules: LayoutRules) {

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
        // 2) 六线谱弦线：间距必须 = tab_string_spacing_spaces space（默认 2 space）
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
        // 3) 谱号占位（真正的 G 谱号由渲染层按 SMuFL 4 space 尺度画）
        drafts.addDraft(
            kind = "clef",
            x = leftMargin + 0.3 * space,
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

            val columnDrafts = ArrayList<GlyphDraft>(column.events.size * 3)
            for (event in column.events) {
                emitEventGlyphs(columnDrafts, event, x, vertical)
            }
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
        if (fret != null) {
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

        event.left_finger?.let { finger ->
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

        event.right_finger?.let { finger ->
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

    private fun barlineDraft(x: Double, vertical: VerticalMapper): GlyphDraft = GlyphDraft(
        kind = "barline",
        x = x,
        y = vertical.staffLineYs().first(),
        width = rules.barline_thickness_spaces * rules.space_px,
        height = vertical.content_bottom - vertical.staffLineYs().first(),
        text = null,
        event_linear_index = null,
    )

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
}
