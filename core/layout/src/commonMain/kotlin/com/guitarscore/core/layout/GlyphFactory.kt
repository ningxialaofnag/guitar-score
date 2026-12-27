package com.guitarscore.core.layout

import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.ExpressionText
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Hairpin
import com.guitarscore.contract.TechniqueText
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.LinearIndex
import com.guitarscore.contract.StemDirection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round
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
 * # 临时记号（`accidental`，L-D6a）
 *
 * `Event.accidental_display` 非空时，在符头左侧发射一个 `accidental` 字形：文本是契约
 * 的 wire 值（sharp/flat/natural/double_sharp/double_flat），渲染层映射为 SMuFL 码位。
 * 宽度 = `accidental_width_spaces`、高度 = `accidental_height_spaces`；中心 y 与符头
 * 中心同高；右边缘与符头左边缘之间留 `accidental_gap_spaces`。x 仍派生自 `event_x`
 * （实际左包络见 [MinWidthModel.extentsSpaces]），不进纵向避让的移动集合。
 * 临时记号在所有标注层级（含 NONE）都发射：它决定音高，不是指法提示。
 * 它作为标记障碍参与 TAB 区的纵向避让（低音音符头伸进标记带时）。
 *
 * # 附点（`dot`，L-D6d）
 *
 * `Event.dots`（或旧数据按 duration 推断）非 0 时，在音符/休止符右侧发射 `dot`
 * 字形：半径、间隙与多个附点的间距来自 [LayoutRules.augmentation_dot_*]。符头在线上时
 * 点落在其上方的间里，在间里时点与该音同高；休止符居中于中线，点落在中线之上。
 * 和弦各音分别发射（第二度相邻音的附点可能落在同一 y，本批不横向错开，已知限制）。
 * 附点是节奏字形，NONE 层级仍发射；不改 x，只进入 [MinWidthModel] 的右包络。
 *
 * # 力度记号（`dynamic`，L-D6i）
 *
 * `Event.dynamics` 非空时，在六线谱下方（六线谱自身节奏之下，留
 * `dynamic_gap_below_markers_spaces`）发射一个 `dynamic` 字形：同一列里相同值的力度
 * 只发一次（MusicXML 解析把同 onset 的所有事件都写上同一力度），不同值各自一次。
 * x 仍以 `event_x` 为盒中心；文本是契约原值（`p`/`mf`/`ff`…），渲染层映射 SMuFL
 * 力度码位，未知文本按正文字体兜底。力度不是指法提示，四档标注层级都发射；它不参与
 * 纵向避让（不在 TAB 三区），而是排在**本行最低的 TAB 节奏字形之下**（没有节奏字形时
 * 贴六线谱下沿），再由 `SystemVerticalExtents.measure`
 * 的实际字形底边撑高本行下留白，因此不会压到下一行。宽度仅为估算，不参与 `event_x`/
 * 最小宽度；相邻列的长力度文本可能在横向上压到邻列（未做横向避让，记在限制里）。
 *
 * # 两阶段：先发射草稿，再纵向分配（T-0301）
 *
 * 1. **发射**（[emitEventGlyphs]）：只决定「这个字形想待在哪」——x 仍然只从 `event_x` 派生
 *    （`x ± 半宽`，中心 = event_x），y 是锚点（品位数字居中在弦线、左右手标记在其上、
 *    TAB 节奏在六线谱下方）。不产生 `Glyph`，只产生 [GlyphDraft]。
 * 2. **纵向分配**（[VerticalAvoidance.resolve]）：逐列把同一 `event_x` 上的标记错开、
 *    或者按优先级丢弃（记账见 [AvoidanceLedger]）。**只改 y，不碰 x**（F-04）。
 * 3. **装配**：把留下的草稿按顺序转成 `Glyph`，`glyph_id` 在这里按最终下标编号，
 *    所以丢弃不会留下 id 空洞。
 *
 * 被丢弃的只会是第 4 级以下的标记（品位数字/圈号/pima），而且「低优先级先丢」由
 * [VerticalAvoidance] 保证；符头、谱线、小节线、谱号永远不参与分配。
 *
 * # 把位号（`position`，L-D9）
 *
 * 由 [ScoreLayoutEngine] 的跨 system 换把检测（[PositionLabelPlanner]）给出「本 system
 * 哪些列、写什么罗马数字」；本类只负责几何：中心 = 该列 `event_x`，纵向在**五线谱之上**、
 * 且在本列及水平重叠的相邻列最高谱面字形（符头/休止/加线）之上留
 * [LayoutRules.position_label_gap_spaces]。它不走 [VerticalAvoidance]（那是 TAB 区的带），
 * 因此已排在「列块之前」、按 `NO_COLUMN` 原样并入；横向重叠的已放把位号也逐个上让，
 * 避免两个宽罗马数字（如「VIII」与「III」）在相邻列相撞。
 *
 * 已声明的限制：把位号在最极端的高音（如吉他记谱 E6 已在谱表上方 3 space）之上还要
 * 再叠一个字高时，会超出本 system 的顶部留白、进入上一行 TAB 下方的留白区；系统间距
 * 没有为「高音 + 把位号」一起预留空间（要改分页/视觉基线，另开批次）。这也意味着
 * 把位号不参与分页重算，`y_top/y_bottom` 不变。
 */

/** 纵向定位：把音高/弦号换算成页面逻辑 y。 */
internal class VerticalMapper(
    private val rules: LayoutRules,
    /** 五线谱首线的 y（system 顶）；把位号放在它上方，见 [GlyphFactory.positionLabelDrafts]。 */
    val staff_top: Double,
    /**
     * 整改 A-2：仅六线谱视图。五线谱不画，六线谱直接顶到 system 顶（不再先留
     * 五线谱高度与 gap），这样纯 TAB 的行高是六线谱自己的高度；其余字段口径不变。
     */
    private val pureTab: Boolean = false,
) {
    private val space = rules.space_px
    val staff_bottom: Double = staff_top + rules.staff_height_spaces * space
    val tab_top: Double = if (pureTab) staff_top else staff_bottom + rules.staff_to_tab_gap_spaces * space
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
    /** 每四分音符 tick 数，用于 L-D6b 从时值推导符干/符尾/符杠。 */
    private val ticksPerQuarter: Int = 480,
    /**
     * 引擎按全局列算好的节奏计划；null 时本类按传入的 [columns] 现算（单独构造
     * `GlyphFactory` 的测试用）。引擎复用同一份计划，避免每个 system 重扫全部列。
     */
    private val rhythmPlan: RhythmPlan? = null,
    /**
     * L-D15：本行六线谱上方为 TAB 延音/连音弧预留的带高（space）。0 = 没有 TAB 弧。
     * 有弧时把左右手指法整体上移这一段（TAB 首线下移由 gap 的同一份预算提供），
     * 让弧带真的空出来；没有弧时所有几何与 L-D14 逐位一致。
     */
    private val tabArcLaneSpaces: Double = 0.0,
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
        /**
         * 本 system 要画的把位号（列偏移相对 [slice]，按列偏移升序）。默认空列表 =
         * 不画；[AnnotationLevel.NONE] 由引擎/本类的 `annotation.showsPosition` 拦下。
         */
        positionLabels: List<PositionLabel> = emptyList(),
        /**
         * L-D6j：本 system 的调号/拍号（行首与小节中途变化）。默认 NONE = 不画。
         * 由引擎按 [SignatureContext] 生成；直接构造本类的测试可不传。
         */
        signatures: SystemSignatures = SystemSignatures.NONE,
        /**
         * 本行要画的和弦标记（契约 1.3.0 `Score.harmonies`）。默认空列表 = 不画；
         * 按小节过滤，只取 `slice` 覆盖的小节。标记放在五线谱之上，不参与 TAB 避让。
         */
        harmonies: List<HarmonyMark> = emptyList(),
        /**
         * RFC-2026-017 printed expression/performance text: left-aligned above the
         * staff at the first column of its measure, avoiding existing glyphs.
         */
        expressionTexts: List<ExpressionText> = emptyList(),
        /**
         * RFC-2026-021 printed section/rehearsal marks.  Placed left-aligned
         * above the staff at the first column of their measure through the same
         * obstacle-ceiling path as expression text.  Score.rehearsal_marks is
         * the frozen whole-score carrier.
         */
        rehearsalMarks: List<RehearsalMark> = emptyList(),
        /**
         * RFC-2026-018 printed metronome tempos: left-aligned above the staff at
         * the first column of their measure, sharing the expression-text
         * obstacle-ceiling placement path.  The Score.tempo_map is already the
         * frozen whole-score carrier.
         */
        tempoMarks: List<TempoMark> = emptyList(),
        /**
         * RFC-2026-019 printed crescendo/diminuendo hairpins: one glyph per
         * complete span, placed below the dynamics row; x is the tick→column
         * interpolation over this line's event columns.
         */
        hairpins: List<Hairpin> = emptyList(),
        /**
         * RFC-2026-023 printed technique text with its dashed continuation and
         * end tick, placed below the staff-side glyphs inside the staff↔TAB gap.
         * The required gap is measured by SystemVerticalExtents.
         */
        techniqueTexts: List<TechniqueText> = emptyList(),
    ): List<Glyph> {
        val space = rules.space_px
        val pureTab = !annotation.showsStaff
        val vertical = VerticalMapper(rules, staff_top = yTop, pureTab = pureTab)
        // L-D6b：节奏计划按全局列算（符杠组跨列），每个 system 只取本片的列。
        // 符杠组本身不允许跨 system（blockedBoundaries），但这里仍按「组是否完整落在
        // 本片内」决定成杠，防止数据异常时把组切一半却又不发符尾。
        val plan = rhythmPlan ?: RhythmPlan(columns, rules, ticksPerQuarter)
        val drafts = ArrayList<GlyphDraft>()

        // 不拉满的末行：谱线画到最后一个音符之后一点，而不是硬撑到页宽。
        val contentRight = if (justified) {
            rightEdge
        } else {
            xs[xs.size - 1] + rules.trailing_barline_spaces * space
        }
        val lineWidth = max(0.0, contentRight - leftMargin)

        // 纵向避让的合法带：不许压最后一条五线谱线；下方可以用系统的下留白（留给右手标记）。
        // A-2 仅六线谱：六线谱顶到 system 顶时，中间带仍在六线谱首线之上，给左手圈号 /
        // 右手 pima 留出与双谱表相同的空间；其余情况保持原来的「五线谱末线」边界。
        val bandTop = if (pureTab) {
            vertical.tab_top - rules.staff_to_tab_gap_spaces * space
        } else {
            vertical.staff_bottom + rules.staff_line_thickness_spaces * space / 2.0
        }
        val bandBottom = vertical.tab_bottom + rules.system_padding_bottom_spaces * space
        // L-D8/L-D14 三区：ABOVE_TAB（圈号 + pima）/ TAB（品位数字）/
        // BELOW_TAB（TAB 节奏，不进避让器），彼此不侵占。
        val textHeight = rules.text_font_height_spaces * space
        val markerGapPx = rules.tab_marker_gap_font_heights * textHeight
        val tabArcLanePx = tabArcLaneSpaces * space
        // TAB 自身节奏：挂在六线谱之下，从末弦数字盒下方起。符尾向上卷，所以符干
        // 必须让过缩小后的 TAB 符尾高度；TAB 节奏整体比五线谱符干短（用户反馈：
        // 六线谱下面那排节奏线太长），符尾也按 TAB_FLAG_SCALE 缩小以保持净空。
        val tabRhythmTopPx = vertical.tab_bottom + max(markerGapPx, textHeight / 2.0)
        val tabStemLengthPx = max(
            TAB_STEM_LENGTH_SPACES,
            rules.flag_height_spaces * TAB_FLAG_SCALE + TAB_FLAG_CLEARANCE_SPACES,
        ) * space
        // L-D6i：力度记号排在整行 TAB 节奏之下；行高由实测底边撑开。
        // L-D4：纯五线谱（NONE）没有六线谱，力度直接排在五线谱下方。
        val dynamicTopPx = if (annotation.showsTab) {
            vertical.tab_bottom + rules.dynamic_gap_below_markers_spaces * space
        } else {
            vertical.staff_bottom + rules.dynamic_gap_below_markers_spaces * space
        }
        val zones = TabVerticalZones(
            bandTop = bandTop,
            bandBottom = bandBottom,
            tabTop = vertical.tab_top,
            tabBottom = vertical.tab_bottom,
            markerGapPx = markerGapPx,
            tabArcLanePx = tabArcLanePx,
        )

        // R76：每个 system 最左端的起线（细）与系统括线（粗、只在五线谱+六线谱同时
        // 出现时画）。它们和普通小节线同高（五线谱首线 → TAB 末线）；forScore 的标准
        // 双谱表例子在左侧就有这两条竖道，且 TAB 竖标头从起线内侧开始。
        val systemTopBar = if (annotation.showsStaff) vertical.staff_top else vertical.tab_top
        val systemBottomBar = if (annotation.showsTab) vertical.content_bottom else vertical.staff_bottom
        drafts.addDraft(
            kind = "start_barline",
            x = leftMargin,
            y = systemTopBar,
            width = rules.barline_thickness_spaces * space,
            height = systemBottomBar - systemTopBar,
            text = null,
            eventLinearIndex = null,
        )
        if (annotation.showsStaff && annotation.showsTab) {
            val bracketWidth = rules.system_bracket_thickness_spaces * space
            val bracketX = leftMargin - rules.system_bracket_gap_spaces * space - bracketWidth
            if (bracketX >= 0.0) {
                drafts.addDraft(
                    kind = "system_bracket",
                    x = bracketX,
                    y = systemTopBar,
                    width = bracketWidth,
                    height = systemBottomBar - systemTopBar,
                    text = null,
                    eventLinearIndex = null,
                )
            }
        }

        // 1) 五线谱线。仅六线谱视图整块隐藏五线谱侧字形。
        if (annotation.showsStaff) {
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
        }
        // 2) 六线谱弦线：间距必须 = tab_string_spacing_spaces space（默认 1.0 = 五线谱线距，R76）。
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
            // A-2 / R76：六线谱左侧写竖排「TAB」标头（T 在上、A 在中、B 在下），
        // 不再逐弦写 E B G D A E。三个字母用粗衬线展示字、从首线铺到末线：
        // 墨迹高 = tab_label_font_height_spaces × text_ink_height_ratio，首字中心在
        // 首线 + 半个墨迹高，末字中心在末线 − 半个墨迹高，中字在六弦中点；右对齐
        // 在左起线内侧 tab_string_name_gap_spaces，不参与 event_x/横向断行。
        // 音符数字仍用正文无衬线字体（FontFace.TEXT），两者不混。
        val tabLines = vertical.tabLineYs()
        val tabLabelFontHeight = rules.tab_label_font_height_spaces * space
        val tabLabelInkHeight = tabLabelFontHeight * rules.text_ink_height_ratio
        val tabLabelWidth = rules.text_char_width_spaces * space *
            (rules.tab_label_font_height_spaces / rules.text_font_height_spaces)
        val tabLabelInset = rules.tab_string_name_gap_spaces * space
        val tabLabelCenters = listOf(
            tabLines.first() + tabLabelInkHeight / 2.0,
            (tabLines.first() + tabLines.last()) / 2.0,
            tabLines.last() - tabLabelInkHeight / 2.0,
        )
        "TAB".forEachIndexed { index, letter ->
            drafts.addDraft(
                kind = "string_name",
                x = leftMargin + tabLabelInset,
                y = tabLabelCenters[index] - tabLabelFontHeight / 2.0,
                width = tabLabelWidth,
                height = tabLabelFontHeight,
                text = letter.toString(),
                eventLinearIndex = null,
            )
        }
        }
        // A-2：每行左上角标本行第一个小节号。位置在谱号左侧、五线谱上方，
        // 不占 event_x，也不参与符头/标记避让；NONE 纯五线谱同样保留。
        val measureNumberText = (slice.measure_from + 1).toString()
        val measureNumberWidth = measureNumberText.length * rules.text_char_width_spaces * space
        drafts.addDraft(
            kind = "measure_number",
            x = leftMargin - measureNumberWidth - rules.measure_number_gap_spaces * space,
            y = vertical.staff_top - textHeight - rules.measure_number_top_gap_spaces * space,
            width = measureNumberWidth,
            height = textHeight,
            text = measureNumberText,
            eventLinearIndex = null,
        )
        // 3) 谱号占位（真正的 G 谱号由渲染层按 SMuFL 4 space 尺度画）
        //    占位宽 2.8 space 覆盖 Bravura 墨迹实宽 2.68 space；首列中心由排版放在
        //    `clef_inset + clef_width + clef_first_column_gap` 之后（LayoutRules），
        //    所以谱号与第一列音符不再重叠。
        if (annotation.showsStaff) {
            drafts.addDraft(
                kind = "clef",
                x = leftMargin + rules.clef_inset_spaces * space,
                y = vertical.staffLineYs().first(),
                width = rules.clef_width_spaces * space,
                height = rules.staff_height_spaces * space,
                text = null,
                eventLinearIndex = null,
            )
        }
        // L-D6j：行首调号（每行重复）/拍号（曲首与变化处），紧接谱号盒右侧。
        // 位置由引擎按同一套规则在首列前留好；本类不再另算内容左边界。
        if (annotation.showsStaff && (signatures.startKey != null || signatures.startTime != null)) {
            val startX = leftMargin + (
                rules.clef_inset_spaces + rules.clef_width_spaces +
                    rules.signature_gap_after_clef_spaces
                ) * space
            emitSignatureGroup(
                drafts = drafts,
                key = signatures.startKey,
                time = signatures.startTime,
                startX = startX,
                vertical = vertical,
            )
        }

        // 4) 阶段一：逐列发射草稿 + 列间小节线，按最终顺序攒成「块」。
        //    分两阶段只是为了**只计避让**：草稿发射不算进 5 ms 预算里，也避免每列两次
        //    单调时钟调用（800 列实测会吃掉构建时间的 7%）。
        val chunks = ArrayList<GlyphChunk>(slice.column_count * 2)
        // 力度字形不进 VerticalAvoidance（TAB 三区之外），先记下 (x, 文本, 锚点)，
        // 等本行 pima 全部落位后再统一放到它们下方。
        val pendingDynamics = ArrayList<PendingDynamic>(slice.column_count)
        for (offset in 0 until slice.column_count) {
            val column = columns[slice.first_column + offset]
            val x = xs[offset]

            if (offset > 0 && column.is_measure_start) {
                val barlineX = (xs[offset - 1] + x) / 2.0
                chunks.add(GlyphChunk(listOf(barlineDraft(barlineX, vertical)), GlyphChunk.NO_COLUMN))
            }
            // L-D6j：小节中途的调号/拍号变化，右对齐到首列左侧（引擎已把间距
            // 下限抬到 2 × (左包络 + 签名组宽 + 两侧间隙)，保证不会跨过小节线）。
            if (offset > 0 && annotation.showsStaff) {
                val midKey = signatures.midKey[offset]
                val midTime = signatures.midTime[offset]
                if (midKey != null || midTime != null) {
                    val columnLeftExtent = signatureWidthModelFor(columns)
                        .extentsSpaces(column)
                        .leftSpaces
                    val groupWidth = signatureGroupWidthSpaces(rules, midKey, midTime)
                    val groupEnd = x - (
                        columnLeftExtent + rules.signature_gap_to_first_column_spaces
                        ) * space
                    val groupStart = groupEnd - groupWidth * space
                    val midDrafts = ArrayList<GlyphDraft>(8)
                    emitSignatureGroup(
                        drafts = midDrafts,
                        key = midKey,
                        time = midTime,
                        startX = groupStart,
                        vertical = vertical,
                    )
                    chunks.add(GlyphChunk(midDrafts, GlyphChunk.NO_COLUMN))
                }
            }

            val columnDrafts = ArrayList<GlyphDraft>(column.events.size * 4)
            // L-D8：左手圈号锚点 = 首线 −（首弦品位数字半高 / 规则间距）− 字号。
            // 一列里所有圈号共用这一个锚点，再由避让依次向上叠；首弦有品位数字时
            // 先让开数字盒（其顶在首线之上 0.65 space），否则贴规则间距。
            val leftMarkerTop = vertical.tab_top -
                VerticalSpacing.leftMarkerReservePx(rules, VerticalSpacing.hasTopStringFret(column, rules)) -
                tabArcLanePx -
                rules.text_font_height_spaces * space
            // 左手圈号按指号去重：同一列多个音写同一个指号（横按）只画一次，见
            // VerticalSpacing.leftMarkerCount。
            val seenLeftFingers = HashSet<Int>()
            // L-D10：和弦里相邻二度的临时记号错开一列（低者不动，高者左移）。
            val accidentalShifts = AccidentalStagger.shiftsSpaces(column, rules, vertical::staffSteps)
            // L-D11：同 onset 的多声部按声部各自成组，各自发符干/符尾；单声部仍只有
            // 一组（与 L-D6b 逐位一致）。符杠组完整落在本行时，该声部的符干交给
            // emitBeamGlyphs 画，其余组仍走逐音符干/符尾。
            val stemGroups = plan.columnStemGroups[slice.first_column + offset]
            // L-D12：同向声部的整体右移量，按音逐项传给五线谱侧发射（TAB 不移动）。
            val voiceShiftByNoteId = buildMap {
                for (group in stemGroups) {
                    if (group.xOffsetSpaces == 0.0) continue
                    for (groupEvent in group.events) {
                        put(groupEvent.note_id, group.xOffsetSpaces)
                    }
                }
            }
            // L-D10b：和弦里相邻二度的符头左右错位（低音不动，奇数位右移一个符头宽）。
            // L-D12：已被同向声部整体移开的音不再叠加二度错位，避免同一音被移两次。
            val secondShifts = SecondNoteheadDisplacement.of(
                column,
                rules,
                vertical::staffSteps,
            ) { event -> voiceShiftByNoteId[event.note_id] ?: 0.0 }
            for (event in column.events) {
                emitEventGlyphs(
                    columnDrafts,
                    event,
                    x,
                    vertical,
                    leftMarkerTop,
                    seenLeftFingers,
                    accidentalShiftSpaces = accidentalShifts[event.source.note_id] ?: 0.0,
                    secondShifts = secondShifts,
                    voiceShiftSpaces = voiceShiftByNoteId[event.source.note_id] ?: 0.0,
                )
            }
            removeDuplicateLedgerLines(columnDrafts)
            if (column.is_grace) {
                for (group in stemGroups) {
                    if (annotation.showsStaff) {
                        emitGraceRhythmGlyphs(
                            columnDrafts = columnDrafts,
                            x = x,
                            vertical = vertical,
                            group = group,
                        )
                    }
                }
            } else {
                for (group in stemGroups) {
                    val beamGroup = group.beamGroupId?.let { id ->
                        // R123：这是每个音组一次的全表线性查找 + 字符串比较；同一
                        // RhythmPlan 在构造时已建好 id→组 的映射，直接查表。
                        plan.beamGroupById[id]
                    }
                    val beamedHere = beamGroup != null && beamGroup.columnIndices.all {
                        it in slice.first_column until slice.end_column
                    }
                    if (annotation.showsStaff) {
                        emitColumnRhythmGlyphs(
                            columnDrafts = columnDrafts,
                            group = group,
                            x = x,
                            vertical = vertical,
                            beamedHere = beamedHere,
                        )
                    }
                    if (annotation.showsTab) {
                        emitTabRhythmGlyphs(
                            columnDrafts = columnDrafts,
                            group = group,
                            x = x,
                            tabRhythmTopPx = tabRhythmTopPx,
                            tabStemLengthPx = tabStemLengthPx,
                            beamedHere = beamedHere,
                        )
                    }
                }
            }
            // L-D6i：同列同值的力度只发一次；不同声部在同 onset 写了不同力度时各自发。
            val dynamicValues = column.events
                .mapNotNull { it.source.dynamics?.trim()?.takeIf { value -> value.isNotEmpty() } }
                .distinct()
            for (value in dynamicValues) {
                val anchor = column.events.first { it.source.dynamics?.trim() == value }
                pendingDynamics.add(
                    PendingDynamic(x, value, anchor.primary_linear_index),
                )
            }
            if (columnDrafts.isNotEmpty()) {
                chunks.add(GlyphChunk(columnDrafts, offset))
            }
        }

        // 4b) 符杠：一个有效组画一次，落在组尾列块里（这样画在组内所有符干之后）。
        if (annotation.showsStaff) {
            emitBeamGlyphs(
                chunks = chunks,
                groups = plan.beamGroups,
                xs = xs,
                columns = columns,
                slice = slice,
                vertical = vertical,
                plan = plan,
            )
        }
        // TAB 自身的符杠：与五线谱同一批有效符杠组，但永远向下挂在六线谱下方。
        if (annotation.showsTab) {
            emitTabBeamGlyphs(
                chunks = chunks,
                groups = plan.beamGroups,
                xs = xs,
                columns = columns,
                slice = slice,
                plan = plan,
                tabRhythmTopPx = tabRhythmTopPx,
                tabStemLengthPx = tabStemLengthPx,
            )
        }
        // A-2 三连音 `3`：在五线谱与六线谱两侧各标一个；契约没有连音字段，按
        // `duration_tick` 推断（见 `TupletDetection`）。找不到/非三连音就不标。
        emitTripletMarkers(
            chunks = chunks,
            groups = plan.tripletGroups,
            xs = xs,
            columns = columns,
            slice = slice,
            vertical = vertical,
            annotations = annotation,
            plan = plan,
        )

        // 5) 收尾小节线
        chunks.add(GlyphChunk(listOf(barlineDraft(contentRight, vertical)), GlyphChunk.NO_COLUMN))

        // 5b) 把位号：只在换把处、五线谱之上；插在对应列块之前，且不进 TAB 纵向避让。
        val withPositionLabels = if (annotation.showsPosition && positionLabels.isNotEmpty()) {
            insertPositionLabels(chunks, positionLabels, xs, columns, slice, vertical)
        } else {
            chunks
        }
        // 5c) 和弦名（L-D16）：五线谱之上；同样插在对应列块之前，不进 TAB 避让。
        //     没有和弦标记时 orderedChunks 与旧版逐位相同。
        val withChords = if (harmonies.isNotEmpty()) {
            insertChordSymbols(withPositionLabels, harmonies, xs, columns, slice, vertical)
        } else {
            withPositionLabels
        }
        val withExpressions = if (expressionTexts.isNotEmpty()) {
            insertExpressionTexts(withChords, expressionTexts, xs, columns, slice, vertical)
        } else {
            withChords
        }
        // Printed section marks share the upper ceiling lane with expression
        // text; inserted before tempo so tempo stays on top at a shared column.
        val withRehearsals = if (rehearsalMarks.isNotEmpty()) {
            insertRehearsalMarks(withExpressions, rehearsalMarks, xs, columns, slice, vertical)
        } else {
            withExpressions
        }
        // Printed metronome marks sit above expression text at the same column.
        val orderedChunks = if (tempoMarks.isNotEmpty()) {
            insertTempoMarks(withRehearsals, tempoMarks, xs, columns, slice, vertical)
        } else {
            withRehearsals
        }

        // 6) 阶段二（计时）：逐列避让并装配。只改 y / 丢弃，x 原样带出。
        val started = TimeSource.Monotonic.markNow()
        for (chunk in orderedChunks) {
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
                        zones = zones,
                    ),
                )
            }
        }
        // RFC-2026-020 QA182-P1-01: the accent box sits below the notehead, which
        // for a note on a line means it can cross a staff line (or another box).
        // Nudge each accent glyph down below every overlapping draft box until
        // it clears them all (never changes x, never drops the glyph).
        fun clearAccentBoxes() {
            fun collides(accent: GlyphDraft): Boolean {
                for (other in drafts) {
                    if (other === accent) continue
                    if (other.x < accent.x + accent.width &&
                        accent.x < other.x + other.width &&
                        other.y < accent.y + accent.height &&
                        accent.y < other.y + other.height
                    ) return true
                }
                return false
            }
            for (accent in drafts) {
                if (accent.kind != ARTICULATION_KIND || accent.text != "accent") continue
                if (!collides(accent)) continue
                val baseY = accent.y
                val step = 0.1 * space
                var placed = false
                var k = 1
                while (k <= 200 && !placed) {
                    // Prefer the nearer of the free slots just above / below.
                    for (candidate in doubleArrayOf(baseY - k * step, baseY + k * step)) {
                        accent.y = candidate
                        if (!collides(accent)) {
                            placed = true
                            break
                        }
                    }
                    k++
                }
                if (!placed) accent.y = baseY
            }
        }
        clearAccentBoxes()
        // L-D6i：力度统一定位到整行最低的 TAB 节奏字形之下（没有节奏字形时贴六线谱下沿）；
        // 不进避让。pima 已移到五线谱与六线谱之间，不能再拿来当下方基准。
        // L-D4：纯五线谱没有 TAB，力度排在本行最低的五线谱侧字形（下符干/加线等）之下。
        val markerBottom = if (annotation.showsTab) {
            drafts.filter {
                it.kind == TAB_STEM_KIND || it.kind == TAB_FLAG_KIND ||
                    it.kind == TAB_BEAM_KIND || it.kind == TUPLET_KIND
            }.maxOfOrNull { it.y + it.height } ?: vertical.tab_bottom
        } else {
            drafts.filter {
                it.kind != "dynamic" && it.kind != "string_line" && it.kind != "fret_number" &&
                    it.kind != "left_finger" && it.kind != "right_finger" &&
                    it.kind != TAB_STEM_KIND && it.kind != TAB_FLAG_KIND && it.kind != TAB_BEAM_KIND
            }.maxOfOrNull { it.y + it.height } ?: vertical.staff_bottom
        }
        val dynamicY = maxOf(
            dynamicTopPx,
            markerBottom + rules.dynamic_gap_below_markers_spaces * space,
        )
        for (pending in pendingDynamics) {
            val width = rules.dynamic_width_per_char_spaces * pending.text.length * space
            drafts.addDraft(
                kind = "dynamic",
                x = pending.x - width / 2.0,
                y = dynamicY,
                width = width,
                height = rules.dynamic_height_spaces * space,
                text = pending.text,
                eventLinearIndex = pending.eventLinearIndex,
            )
        }
        // Dynamics were added after the first pass; clear any accent that would
        // now touch them, then keep the hairpin lane below the lowest accent.
        clearAccentBoxes()
        val columnsByMeasure = HashMap<Int, MutableList<Pair<Int, Long>>>()
        for (offset in 0 until slice.column_count) {
            val col = columns[slice.first_column + offset]
            columnsByMeasure.getOrPut(col.measure_index) { ArrayList() }.add(offset to col.onset_tick)
        }
        fun xForTick(measureIndex: Int, tick: Long): Double? {
            val cols = columnsByMeasure[measureIndex] ?: return null
            if (cols.isEmpty()) return null
            val sorted = cols.sortedBy { it.second }
            if (tick <= sorted.first().second) return xs[sorted.first().first]
            if (tick >= sorted.last().second) return xs[sorted.last().first]
            for (i in 0 until sorted.size - 1) {
                val a = sorted[i]
                val b = sorted[i + 1]
                if (tick >= a.second && tick <= b.second) {
                    if (b.second == a.second) return xs[a.first]
                    val fraction = (tick - a.second).toDouble() / (b.second - a.second).toDouble()
                    return xs[a.first] + fraction * (xs[b.first] - xs[a.first])
                }
            }
            return xs[sorted.last().first]
        }
        // RFC-2026-019: printed hairpins sit beneath the dynamics row.  Both x
        // ends are derived from the same event columns / ticks as the notes.
        if (hairpins.isNotEmpty()) {
            val accentBottom = drafts.filter { it.kind == ARTICULATION_KIND && it.text == "accent" }
                .maxOfOrNull { it.y + it.height }
            val hairpinTop = maxOf(
                dynamicY + rules.dynamic_height_spaces * space + 0.4 * space,
                (accentBottom ?: Double.NEGATIVE_INFINITY) + 0.2 * space,
            )
            for (hairpin in hairpins) {
                // QA181-P1-01: the default reader re-breaks measures into its
                // own layout systems, so a hairpin printed inside one source
                // line can cross a layout system boundary.  Emit a clipped
                // piece in EVERY slice it intersects: the piece starts at the
                // first column when the hairpin began in an earlier system and
                // runs to the content right edge when it continues into the
                // next one.  Nothing is dropped between systems.
                if (hairpin.to_measure_index < slice.measure_from ||
                    hairpin.from_measure_index > slice.measure_to
                ) continue
                val fromX = if (hairpin.from_measure_index < slice.measure_from) {
                    xs[0]
                } else {
                    xForTick(hairpin.from_measure_index, hairpin.from_tick_in_measure) ?: continue
                }
                val toX = if (hairpin.to_measure_index > slice.measure_to) {
                    contentRight
                } else {
                    xForTick(hairpin.to_measure_index, hairpin.to_tick_in_measure) ?: continue
                }
                if (toX <= fromX) continue
                drafts.add(
                    GlyphDraft(
                        kind = HAIRPIN_KIND,
                        x = fromX,
                        y = hairpinTop,
                        width = toX - fromX,
                        height = 1.5 * space,
                        text = hairpin.kind,
                        event_linear_index = null,
                    ),
                )
            }
        }
        // RFC-2026-023: printed technique text ("P.M.") with its dashed
        // continuation and right end tick.  A source line can be re-broken into
        // several layout systems, so like the hairpin we emit a clipped piece in
        // every slice the span intersects.  The text itself is printed only in
        // the slice that owns the from-measure.  Vertically it sits in the
        // staff↔TAB gap directly below every staff-side glyph of the span;
        // SystemVerticalExtents grows the gap as needed.
        if (techniqueTexts.isNotEmpty() && annotation.showsStaff && annotation.showsTab) {
            val textHeight = rules.text_font_height_spaces * space
            for (mark in techniqueTexts) {
                if (mark.to_measure_index < slice.measure_from ||
                    mark.from_measure_index > slice.measure_to
                ) continue
                val fromX = if (mark.from_measure_index < slice.measure_from) {
                    xs[0]
                } else {
                    xForTick(mark.from_measure_index, mark.from_tick_in_measure) ?: continue
                }
                val toX = if (mark.to_measure_index > slice.measure_to) {
                    contentRight
                } else {
                    xForTick(mark.to_measure_index, mark.to_tick_in_measure) ?: continue
                }
                if (toX <= fromX) continue
                var staffExtent = 0.0
                for (draft in drafts) {
                    if (draft.kind !in SystemVerticalExtents.STAFF_SIDE_KINDS) continue
                    if (draft.kind == TECHNIQUE_TEXT_KIND) continue
                    if (draft.x < toX && draft.x + draft.width > fromX) {
                        val bottom = draft.y + draft.height - vertical.staff_bottom
                        if (bottom > staffExtent) staffExtent = bottom
                    }
                }
                val hasText = mark.from_measure_index in slice.measure_from..slice.measure_to
                drafts.add(
                    GlyphDraft(
                        kind = TECHNIQUE_TEXT_KIND,
                        x = fromX,
                        y = vertical.staff_bottom + staffExtent + 0.15 * space,
                        width = toX - fromX,
                        height = textHeight,
                        text = if (hasText) mark.text else "",
                        event_linear_index = null,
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
        /** 本列左手圈号盒顶的锚点（ABOVE_TAB，已含首弦品位数字/规则间距的保留）。 */
        leftMarkerTop: Double,
        /** 本列已经发射过的左手指号；同一个指号只发射第一个圈号（横按去重）。 */
        seenLeftFingers: MutableSet<Int>,
        /** 本音临时记号额外左移量（space）；同列相邻二度由 [AccidentalStagger] 给出。 */
        accidentalShiftSpaces: Double = 0.0,
        /** 本列二度符头错位表（L-D10b）；空表时几何与之前逐位一致。 */
        secondShifts: SecondNoteheadShifts = SecondNoteheadShifts.NONE,
        /** L-D12：本音所属声部的整体右移量（space）；方向相反/单声部为 0。 */
        voiceShiftSpaces: Double = 0.0,
    ) {
        val space = rules.space_px

        if (event.is_rest) {
            // A-2 仅六线谱：五线谱休止符不属于六线谱视图；TAB 自身不画休止符字形。
            if (!annotation.showsStaff) return
            // L-D6e：休止符字形由时值决定（whole/half/quarter/...），`text` 是语义
            // token，渲染层映射 SMuFL。字形盒中心 = 休止符字形原点（SMuFL staff
            // position）：全休止符挂在线 4（中线以上 1 space），其余在中线。渲染层
            // 按原点落笔——全休止符向下悬挂、二分休止符坐在中线上，而不是把墨迹
            // 居中到中线。盒宽高沿用符头尺寸（旧数据保持兼容），宽度模型不另算。
            val restValue = Rhythm.restValueOf(event, ticksPerQuarter) ?: NoteValue.QUARTER
            val width = rules.notehead_width_spaces * space
            val height = rules.notehead_height_spaces * space
            val centerY = vertical.staffY(event) -
                Rhythm.restOriginAboveMiddleSpaces(restValue, rules) * space
            columnDrafts.addDraft(
                kind = "rest",
                x = x - width / 2.0,
                y = centerY - height / 2.0,
                width = width,
                height = height,
                text = restValue.wire,
                eventLinearIndex = event.primary_linear_index,
            )
            emitAugmentationDots(columnDrafts, event, x, vertical)
            return
        }

        // 谱表外加线（第 1 级，不可移动）：先加线、后符头，制谱惯例是线在符头之下。
        val steps = vertical.staffSteps(event)
        // L-D10b：被右移的符头，其加线、附点都跟着符头走；临时记号仍留在整列左侧。
        val headShiftSpaces = secondShifts.shiftSpaces(event)
        // L-D12：同向声部的整体右移也带着加线/附点/临时记号走，避免记号留在邻声部
        // 的符头旁。TAB 侧仍锚在 event_x（品位数/圈号/pima 不随五线谱横向错位）。
        val voiceShiftPx = voiceShiftSpaces * space
        val headShiftPx = headShiftSpaces * space
        if (annotation.showsStaff) {
            if (steps != null) {
                emitLedgerLines(
                    columnDrafts,
                    event,
                    x + voiceShiftPx + headShiftPx,
                    steps,
                    vertical,
                )
            }

            // L-D6a 临时记号：在画五线谱的层级都发射；x 在符头左侧，中心 y 与符头同高。
            event.source.accidental_display?.let { accidental ->
                emitAccidental(
                    columnDrafts,
                    event,
                    accidental,
                    x + voiceShiftPx,
                    vertical,
                    accidentalShiftSpaces,
                )
            }

        // 五线谱符头：x 由「列」唯一决定，左右各半宽；默认符头中心 = event_x。
        // L-D10b：同列相邻二度中，奇数位（从低到高）符头右移一个符头宽（放在符干另
        // 一侧）；`event_x` 仍是一列唯一的横向坐标来源，被移的符头只是在它之上的
        // 一个确定性偏移（见 [SecondNoteheadDisplacement]）。
        // L-D6g：装饰音用小符头，`text="grace:<千分比>"` 告诉渲染层按同一比例缩放
        // Bravura 黑符头；比例由排版规则给出，渲染层不自己决定大小。
        val grace = event.is_grace
        val noteheadWidth = (if (grace) rules.grace_notehead_width_spaces else rules.notehead_width_spaces) * space
        val noteheadHeight = (if (grace) rules.grace_notehead_height_spaces else rules.notehead_height_spaces) * space
        // L-D6b：二分/全音符用空心符头；text 记 "half"/"whole"（开放 kind 的语义文本，
        // 渲染层映射 Bravura 的 noteheadHalf；全音符也用二分符头，因为字体里的全音符
        // 符头宽 1.688 space，会超出排版盒 1.18 space）。
        val openHead = if (grace) {
            "$GRACE_SCALE_PREFIX${round(rules.grace_note_scale * 1000.0).toInt()}"
        } else {
            Rhythm.valueOf(event, ticksPerQuarter)?.takeIf { it.isOpenHead }?.wire
        }
            columnDrafts.addDraft(
                kind = "notehead",
                x = x + voiceShiftPx + headShiftPx - noteheadWidth / 2.0,
                y = vertical.staffY(event) - noteheadHeight / 2.0,
                width = noteheadWidth,
                height = noteheadHeight,
                text = openHead,
                eventLinearIndex = event.primary_linear_index,
            )
        // L-D6l：装饰音也可带附点（契约 1.1.0 `Event.dots` 打印机口径）；附点随
        // 小符头等比缩小，右侧从缩小后的符头边缘起算。旧数据 dots=null 时
        // `dotsOf` 对 0 tick 推断为 0，不会凭空多出附点。
            emitAugmentationDots(
                columnDrafts,
                event,
                x + voiceShiftPx,
                vertical,
                dotShiftSpaces = if (grace) 0.0 else secondShifts.dotShiftSpaces(event),
                dotDropSpaces = if (grace) 0.0 else secondShifts.dotDropSpaces(event),
                noteheadWidthSpaces = if (grace) {
                    rules.grace_notehead_width_spaces
                } else {
                    rules.notehead_width_spaces
                },
                scale = if (grace) rules.grace_note_scale else 1.0,
            )

            // RFC-2026-016 印刷演奏法（本轮只显示 tenuto）：符头正下方一条短实横线，
            // 中心跟随该音符头（含二度/声部水平位移），长度/厚度/间隙是排版常量；
            // 不改变 event_x，也不参与标记带避让（与加线/符头同属五线谱侧）。
            val articulationTop = vertical.staffY(event) + noteheadHeight / 2.0 + TENUTO_GAP_SPACES * space
            if ("tenuto" in event.source.articulations) {
                val tenutoWidth = TENUTO_WIDTH_SPACES * space
                val tenutoThickness = TENUTO_THICKNESS_SPACES * space
                columnDrafts.addDraft(
                    kind = ARTICULATION_KIND,
                    x = x + voiceShiftPx + headShiftPx - tenutoWidth / 2.0,
                    y = articulationTop,
                    width = tenutoWidth,
                    height = tenutoThickness,
                    text = "tenuto",
                    eventLinearIndex = event.primary_linear_index,
                )
            }
            // RFC-2026-020 printed accent (>) sits under the notehead in the same
            // articulation lane; stacked below a co-located tenuto.
            if ("accent" in event.source.articulations) {
                val accentWidth = ACCENT_WIDTH_SPACES * space
                val accentHeight = ACCENT_HEIGHT_SPACES * space
                val accentY = articulationTop +
                    (if ("tenuto" in event.source.articulations) {
                        TENUTO_THICKNESS_SPACES * space + 0.15 * space
                    } else {
                        0.0
                    })
                columnDrafts.addDraft(
                    kind = ARTICULATION_KIND,
                    x = x + voiceShiftPx + headShiftPx - accentWidth / 2.0,
                    y = accentY,
                    width = accentWidth,
                    height = accentHeight,
                    text = "accent",
                    eventLinearIndex = event.primary_linear_index,
                )
            }
        }

        // 六线谱：只有拿到弦号才画。品位数字压在弦线上（TAB 区）；左手圈号与右手 pima
        // 统一在五线谱与六线谱之间的中间带（ABOVE_TAB），见路线 §7.4 / L-D8。
        // 锚点仍是「同一列标记想待的最近位置」：圈号盒底 = 首线 − gap、pima 盒顶 = 末线 + gap；
        // 两者共用同一个 ABOVE_TAB 锚点，由 [VerticalAvoidance] 依次向上叠。
        val textHeight = rules.text_font_height_spaces * space
        val stringId = event.string_id
        // Fret numbers still require an assigned string. Printed right fingers
        // are standalone score facts (RFC-2026-014): they may display without a
        // fabricated string/fret assignment, at the same ABOVE_TAB anchor.
        if (stringId != null) {
            val lineY = vertical.tabLineY(stringId)
            val fret = event.fret
            if (lineY != null && fret != null && annotation.showsFretNumbers) {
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
        }

        if (annotation.showsFingering) event.left_finger?.let { finger ->
            if (seenLeftFingers.add(finger)) {
                columnDrafts.addDraft(
                    kind = "left_finger",
                    x = x - textHeight / 2.0,
                    y = leftMarkerTop,
                    width = textHeight,
                    height = textHeight,
                    text = finger.toString(),
                    eventLinearIndex = event.primary_linear_index,
                )
            }
        }

        if (annotation.showsPima(event.right_finger, event.string_id, event.source.techniques)) event.right_finger?.let { finger ->
            val width = textHeight * rules.pima_width_font_heights
            columnDrafts.addDraft(
                kind = "right_finger",
                x = x - width / 2.0,
                y = leftMarkerTop,
                width = width,
                height = textHeight,
                text = finger,
                eventLinearIndex = event.primary_linear_index,
            )
        }
    }

    /**
     * 附点字形（L-D6d）：只向右排在符头（或休止符）后面，几何与
     * [MinWidthModel] / [Rhythm.dotAdvanceSpaces] 同源。点中心取符头中心；
     * 符头在线上时上移半个 space（点要落在间里），在间里时不动。
     */
    private fun emitAugmentationDots(
        columnDrafts: MutableList<GlyphDraft>,
        event: LayoutEvent,
        x: Double,
        vertical: VerticalMapper,
        /** L-D10b：二度段里的音把附点排到本段最右符头的右侧。 */
        dotShiftSpaces: Double = 0.0,
        /** L-D10b：两音二度且低音在线上时，低音附点改放到线下方的间。 */
        dotDropSpaces: Double = 0.0,
        /** L-D6l：附点所依附符头的宽度（space）；装饰音传缩小后的符头宽。 */
        noteheadWidthSpaces: Double = rules.notehead_width_spaces,
        /** L-D6l：附点半径/间隙/中心距的缩放比（装饰音 = grace_note_scale）。 */
        scale: Double = 1.0,
    ) {
        val dots = Rhythm.dotsOf(event, ticksPerQuarter)
        if (dots <= 0) return
        val space = rules.space_px
        val radius = rules.augmentation_dot_radius_spaces * scale * space
        val gap = rules.augmentation_dot_gap_spaces * scale * space
        val spacing = rules.augmentation_dot_spacing_spaces * scale * space
        val onLine = if (event.is_rest) {
            true
        } else {
            vertical.staffSteps(event)?.let { it % 2 == 0 } ?: false
        }
        val centerY = vertical.staffY(event) -
            (if (onLine) space / 2.0 else 0.0) + dotDropSpaces * space
        val rightEdge = x + (noteheadWidthSpaces / 2.0 + dotShiftSpaces) * space
        for (index in 0 until dots) {
            val centerX = rightEdge + gap + radius + index * spacing
            columnDrafts.addDraft(
                kind = DOT_KIND,
                x = centerX - radius,
                y = centerY - radius,
                width = radius * 2.0,
                height = radius * 2.0,
                text = null,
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
     * 临时记号字形（L-D6a）：只占符头左侧，右边缘与符头左边缘留
     * [LayoutRules.accidental_gap_spaces]；宽度/高度来自 [LayoutRules]。
     * `text` 用契约 `AccidentalDisplay.wire`，由渲染层映射 SMuFL（排版层不持有字体）。
     */
    private fun emitAccidental(
        columnDrafts: MutableList<GlyphDraft>,
        event: LayoutEvent,
        accidental: AccidentalDisplay,
        x: Double,
        vertical: VerticalMapper,
        shiftSpaces: Double,
    ) {
        val space = rules.space_px
        val width = rules.accidental_width_spaces * space
        val height = rules.accidental_height_spaces * space
        val gap = rules.accidental_gap_spaces * space
        val noteheadHalf = rules.notehead_width_spaces * space / 2.0
        val centerY = vertical.staffY(event)
        columnDrafts.addDraft(
            kind = "accidental",
            x = x - noteheadHalf - gap - width - shiftSpaces * space,
            y = centerY - height / 2.0,
            width = width,
            height = height,
            text = accidental.wire,
            eventLinearIndex = event.primary_linear_index,
        )
    }

    /**
     * 一组同声部音符的符干与（逐音符尾时的）符尾（L-D6b/L-D11）。
     *
     * 符干锚点：
     * - 向上：贴在符头右缘，`x = event_x + 符头半宽 − 符干粗`；
     * - 向下：贴在符头左缘，`x = event_x − 符头半宽`；
     * - 一根符干从本组最远符头中心起再伸出 [LayoutRules.stem_length_spaces]。
     *
     * L-D11 之前，一列（同 onset 的和弦/多声部）共用这一组；现在多声部按
     * `voice_index` 拆成 [StemGroupInfo]，每个声部各自发符干/符尾。单声部列仍只有
     * 一组，几何与旧行为逐位相同。L-D12 起同向声部的符干随
     * [StemGroupInfo.xOffsetSpaces] 一起右移，与另一声部的符干/符头分开。
     *
     * 符尾只从符干右侧伸出，位置在符干端点：上符干在顶端（墨迹向下），下符干在底端
     * （墨迹向上）。`text` 是语义 token（如 `"eighth_up"`），渲染层映射 SMuFL 码位。
     *
     * 成杠的组不在本函数画符干/符尾：符干长度要由整组的符杠线决定，放在
     * [emitBeamGlyphs] 里一起画。本函数若 `beamedHere` 为真只跳过。
     */
    private fun emitColumnRhythmGlyphs(
        columnDrafts: MutableList<GlyphDraft>,
        group: StemGroupInfo,
        x: Double,
        vertical: VerticalMapper,
        beamedHere: Boolean,
    ) {
        val value = group.value ?: return
        if (!value.needsStem || beamedHere) return
        val notes = group.events
        if (notes.isEmpty()) return
        val direction = group.direction ?: return
        val space = rules.space_px
        val noteheadHalf = rules.notehead_width_spaces * space / 2.0
        val thickness = rules.stem_thickness_spaces * space
        val centers = notes.map { vertical.staffY(it) }
        val highest = centers.min()
        val lowest = centers.max()
        val anchorIndex = notes.first().primary_linear_index
        val voiceX = x + group.xOffsetSpaces * space
        val stemX = when (direction) {
            StemDirection.UP -> voiceX + noteheadHalf - thickness
            StemDirection.DOWN -> voiceX - noteheadHalf
        }
        val stemTop: Double
        val stemBottom: Double
        when (direction) {
            StemDirection.UP -> {
                stemTop = highest - rules.stem_length_spaces * space
                stemBottom = lowest
            }
            StemDirection.DOWN -> {
                stemTop = highest
                stemBottom = lowest + rules.stem_length_spaces * space
            }
        }
        columnDrafts.addDraft(
            kind = STEM_KIND,
            x = stemX,
            y = stemTop,
            width = thickness,
            height = stemBottom - stemTop,
            text = null,
            eventLinearIndex = anchorIndex,
        )
        // 成杠且在本 system 内时上面已经返回；能走到这里就是逐音符尾（包括符杠组被
        // 异常切开的兜底），所以用本组 value.flags。
        if (value.flags <= 0) return
        // 逐音符尾：上符干符尾盒从端点向下，下符干从端点向上（墨迹盒只是元数据，
        // 渲染层用真实字体墨迹对齐端点）。
        val flagWidth = rules.flag_width_spaces * space
        val flagHeight = rules.flag_height_spaces * space
        val flagX = stemX + thickness
        val flagY = when (direction) {
            StemDirection.UP -> stemTop
            StemDirection.DOWN -> stemBottom - flagHeight
        }
        val token = "${value.wire}_${direction.wire}"
        columnDrafts.addDraft(
            kind = FLAG_KIND,
            x = flagX,
            y = flagY,
            width = flagWidth,
            height = flagHeight,
            text = token,
            eventLinearIndex = anchorIndex,
        )
    }

    /**
     * 六线谱自身的节奏骨架：符干从末弦数字盒下方垂直向下，逐音符尾挂在杆端。
     *
     * 与五线谱共用 [RhythmPlan] 的 `StemGroupInfo`（同一批声部/时值/符杠组），所以两边的
     * 节奏读法一致。符干一律向下，起点在 `tab_bottom` 之下、让过末弦品位数字盒；符尾
     * 使用 `*_down` token。成杠组在本 system 内时这里不画，由 [emitTabBeamGlyphs] 统一画。
     */
    private fun emitTabRhythmGlyphs(
        columnDrafts: MutableList<GlyphDraft>,
        group: StemGroupInfo,
        x: Double,
        tabRhythmTopPx: Double,
        tabStemLengthPx: Double,
        beamedHere: Boolean,
    ) {
        val value = group.value ?: return
        if (!value.needsStem || beamedHere) return
        if (group.events.isEmpty()) return
        val space = rules.space_px
        val thickness = rules.stem_thickness_spaces * space
        val stemX = x + group.xOffsetSpaces * space - thickness / 2.0
        val anchor = group.events.first().primary_linear_index
        columnDrafts.addDraft(
            kind = TAB_STEM_KIND,
            x = stemX,
            y = tabRhythmTopPx,
            width = thickness,
            height = tabStemLengthPx,
            text = null,
            eventLinearIndex = anchor,
        )
        if (value.flags <= 0) return
        val flagWidth = rules.flag_width_spaces * space
        val flagHeight = rules.flag_height_spaces * TAB_FLAG_SCALE * space
        columnDrafts.addDraft(
            kind = TAB_FLAG_KIND,
            x = stemX + thickness,
            y = tabRhythmTopPx + tabStemLengthPx - flagHeight,
            width = flagWidth,
            height = flagHeight,
            text = "$FLAG_SCALE_PREFIX${round(TAB_FLAG_SCALE * 1000.0).toInt()}:${value.wire}_down",
            eventLinearIndex = anchor,
        )
    }

    /**
     * 六线谱侧的符杠组（与五线谱同一批有效组）。
     *
     * 几何比五线谱简单：所有符干从同一 `tabRhythmTop` 向下，符杠水平放在符干末端，
     * 次层符杠向上叠（朝六线谱方向），沿用与五线谱相同的多层 run 与短桩缺口规则。
     * 只处理完整落在本 system 的组；不完整的组在 [emitTabRhythmGlyphs] 退回逐音。
     */
    private fun emitTabBeamGlyphs(
        chunks: MutableList<GlyphChunk>,
        groups: List<BeamGroupPlan>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        plan: RhythmPlan,
        tabRhythmTopPx: Double,
        tabStemLengthPx: Double,
    ) {
        if (groups.isEmpty()) return
        val space = rules.space_px
        val thickness = rules.stem_thickness_spaces * space
        val beamThickness = rules.beam_thickness_spaces * space
        val beamGap = rules.beam_gap_spaces * space
        val outerY = tabRhythmTopPx + tabStemLengthPx
        val primaryTopY = outerY - beamThickness
        for (group in groups) {
            if (group.columnIndices.isEmpty()) continue
            if (group.columnIndices.any { it !in slice.first_column until slice.end_column }) continue
            val groupColumns = group.columnIndices.map { globalIndex ->
                val column = columns[globalIndex]
                val x = xs[globalIndex - slice.first_column]
                val voiceShift = plan.columnStemGroups[globalIndex]
                    .firstOrNull { it.voiceIndex == group.voiceIndex }
                    ?.xOffsetSpaces
                    ?: 0.0
                val groupEvents = column.events.filter {
                    !it.is_rest && !it.is_grace && it.source.voice_index == group.voiceIndex
                }.ifEmpty {
                    column.events.filter { !it.is_rest && !it.is_grace }
                }
                TabBeamColumn(
                    globalIndex = globalIndex,
                    stemX = x + voiceShift * space - thickness / 2.0,
                    flags = Rhythm.columnValue(groupEvents, ticksPerQuarter)?.flags ?: 0,
                    anchor = groupEvents.firstOrNull()?.primary_linear_index
                        ?: column.events.firstOrNull()?.primary_linear_index,
                )
            }
            val anchor = groupColumns.first().anchor
            for (col in groupColumns) {
                appendToColumnChunk(
                    chunks,
                    col.globalIndex - slice.first_column,
                    GlyphDraft(
                        kind = TAB_STEM_KIND,
                        x = col.stemX,
                        y = tabRhythmTopPx,
                        width = thickness,
                        height = primaryTopY - tabRhythmTopPx,
                        text = null,
                        event_linear_index = anchor,
                    ),
                )
            }
            val maxLevels = groupColumns.maxOf { it.flags }
            if (maxLevels <= 0) continue
            for (level in 0 until maxLevels) {
                if (level == 0) {
                    addBeamSegment(
                        chunks,
                        lastOffset = groupColumns.last().globalIndex - slice.first_column,
                        x0 = groupColumns.first().stemX,
                        x1 = groupColumns.last().stemX + thickness,
                        primaryTopY = primaryTopY,
                        slopeToken = null,
                        level = level,
                        direction = StemDirection.DOWN,
                        beamThickness = beamThickness,
                        beamGap = beamGap,
                        anchor = anchor,
                        kind = TAB_BEAM_KIND,
                    )
                    continue
                }
                if (groupColumns.none { it.flags > level }) continue
                val runs = ArrayList<IntRange>()
                var runStart = -1
                for (index in groupColumns.indices) {
                    if (groupColumns[index].flags > level) {
                        if (runStart < 0) runStart = index
                    } else if (runStart >= 0) {
                        runs.add(runStart until index)
                        runStart = -1
                    }
                }
                if (runStart >= 0) runs.add(runStart until groupColumns.size)
                for (thisRun in runs) {
                    val first = groupColumns[thisRun.first]
                    val last = groupColumns[thisRun.last]
                    val x0: Double
                    val x1: Double
                    if (thisRun.last > thisRun.first) {
                        x0 = first.stemX
                        x1 = last.stemX + thickness
                    } else {
                        val atGroupStart = thisRun.first == 0
                        val atGroupEnd = thisRun.first == groupColumns.lastIndex
                        val stub = rules.beam_stub_width_spaces * space
                        val gap = rules.beam_stub_gap_spaces * space
                        if (atGroupStart && !atGroupEnd) {
                            val nextStemX = groupColumns[thisRun.first + 1].stemX
                            x0 = first.stemX
                            x1 = minOf(first.stemX + stub, nextStemX - gap)
                        } else {
                            val previousStemX = if (thisRun.first > 0) {
                                groupColumns[thisRun.first - 1].stemX
                            } else {
                                first.stemX
                            }
                            x0 = maxOf(
                                first.stemX + thickness - stub,
                                previousStemX + thickness + gap,
                            )
                            x1 = first.stemX + thickness
                        }
                        if (x1 - x0 <= 0.0) continue
                    }
                    addBeamSegment(
                        chunks,
                        lastOffset = last.globalIndex - slice.first_column,
                        x0 = x0,
                        x1 = x1,
                        primaryTopY = primaryTopY,
                        slopeToken = null,
                        level = level,
                        direction = StemDirection.DOWN,
                        beamThickness = beamThickness,
                        beamGap = beamGap,
                        anchor = anchor,
                        kind = TAB_BEAM_KIND,
                    )
                }
            }
        }
    }

    private class TabBeamColumn(
        val globalIndex: Int,
        val stemX: Double,
        val flags: Int,
        val anchor: Int?,
    )

    /**
     * 装饰音的符干与斜杠（L-D6g）。
     *
     * 装饰音已在 [emitEventGlyphs] 画了小符头；本函数补节奏骨架：一根按
     * [LayoutRules.grace_note_scale] 缩短/缩细的符干、可选的符尾（L-D6l）与可选斜杠。
     * L-D13 起每个符干组（同一声部的装饰音和弦）各发一根符干；同向的多个声部按
     * L-D12 规则错位，符尾/斜杠也随声部走。
     *
     * L-D6l（契约 1.2.0）起：符尾数由 `Event.grace_type` 的 MusicXML `<type>` 决定
     * （eighth=1 … 1024th=8，quarter 及更长没有符尾），按 grace_note_scale 缩放；
     * `Event.grace_slash=false` 时**不画**斜杠（true/null 仍画，legacy 不变）。
     * 装饰音仍不参与符杠（组内不连杠），也不猜缺类型的时值。
     * 渲染层只按字形盒/开放 token 画，方向与长度都来自这里，不另算坐标。
     */
    private fun emitGraceRhythmGlyphs(
        columnDrafts: MutableList<GlyphDraft>,
        x: Double,
        vertical: VerticalMapper,
        group: StemGroupInfo,
    ) {
        val notes = group.events
        if (notes.isEmpty()) return
        val direction = group.direction
        if (direction == null) return
        val space = rules.space_px
        val headHalf = rules.grace_notehead_width_spaces * space / 2.0
        val thickness = rules.grace_stem_thickness_spaces * space
        val length = rules.grace_stem_length_spaces * space
        val voiceShiftPx = group.xOffsetSpaces * space
        val centers = notes.map { vertical.staffY(it) }
        val highest = centers.min()
        val lowest = centers.max()
        val anchor = notes.first().primary_linear_index
        val stemX = when (direction) {
            StemDirection.UP -> x + voiceShiftPx + headHalf - thickness
            StemDirection.DOWN -> x + voiceShiftPx - headHalf
        }
        val stemTop: Double
        val stemBottom: Double
        when (direction) {
            StemDirection.UP -> {
                stemTop = highest - length
                stemBottom = lowest
            }
            StemDirection.DOWN -> {
                stemTop = highest
                stemBottom = lowest + length
            }
        }
        columnDrafts.addDraft(
            kind = STEM_KIND,
            x = stemX,
            y = stemTop,
            width = thickness,
            height = stemBottom - stemTop,
            text = null,
            eventLinearIndex = anchor,
        )
        // L-D6l：装饰音符尾。类型来自契约 grace_type；scale 与符头/符干同源。
        // 渲染层 token 带 `grace:<千分比>:` 前缀，按缩放后的 em 画 SMuFL 符尾，
        // 杆端仍是 stemTop（上）/ stemBottom（下）。
        val shape = Rhythm.graceShapeOf(notes)
        if (shape != null && shape.flags > 0) {
            val scale = rules.grace_note_scale
            val flagWidth = rules.flag_width_spaces * scale * space
            val flagHeight = rules.flag_height_spaces * scale * space
            val flagX = stemX + thickness
            val flagY = when (direction) {
                StemDirection.UP -> stemTop
                StemDirection.DOWN -> stemBottom - flagHeight
            }
            val token = "$GRACE_SCALE_PREFIX${round(scale * 1000.0).toInt()}:${shape.wire}_${direction.wire}"
            columnDrafts.addDraft(
                kind = FLAG_KIND,
                x = flagX,
                y = flagY,
                width = flagWidth,
                height = flagHeight,
                text = token,
                eventLinearIndex = anchor,
            )
        }
        // 斜杠（L-D6l 起按契约 grace_slash 语义）：false 不画；true/null 仍画。
        // 盒中心在本列符头纵向中点；渲染层从盒左下画到右上。
        if (!Rhythm.drawsGraceSlash(notes)) return
        // 盒宽略大于符头、高约符头高的 3/4，因此它同时穿过小符头与符干。
        val slashWidth = rules.grace_slash_width_spaces * space
        val slashHeight = rules.grace_slash_height_spaces * space
        val slashCenterY = centers.sum() / centers.size
        columnDrafts.addDraft(
            kind = GRACE_SLASH_KIND,
            x = x + voiceShiftPx - slashWidth / 2.0,
            y = slashCenterY - slashHeight / 2.0,
            width = slashWidth,
            height = slashHeight,
            text = null,
            eventLinearIndex = anchor,
        )
    }

    /**
     * 有效符杠组的符干与符杠（L-D6b）。
     *
     * 组方向取整组的显式声明或按整组音符的离中线距离定；整组符杠高度由「组内最高/最低
     * 符头中心再伸出 stem_length」决定，因此最外侧音符的符干仍至少有标准长度，其余音符
     * 随音符位置自然伸长。多层符杠：第一层必跨全组；第二层及以后只连接该层所需的列，
     * 单列用短桩（stub），短桩在组首向右、组尾向左、孤立时向左。
     *
     * 只处理完整落在本 system 内的组；不完整的组在 [emitColumnRhythmGlyphs] 已退回逐音
     * 符尾。L-D6f：符杠沿首末列的外缘倾斜（限制在
     * [LayoutRules.beam_slope_limit_spaces_per_space] 内，零斜率仍是水平矩形）；倾斜时
     * 字形盒只记录左端外缘，`text="s:<千分比>"` 记录「每逻辑 px 横向的纵向位移」。
     * 内层符杠与符干端点都从同一条斜线派生，渲染层不重新决定斜度。
     * L-D6k：只连一根符干的次层短桩（组首右指、组尾/孤立左指）在自由端与目标方向的
     * 相邻符干之间保留 [LayoutRules.beam_stub_gap_spaces] 的缺口；短桩按缺口缩短，
     * 空间为 0 时省略。跨两根及以上符干的符杠两端本来就接在符干上，不受影响。
     */
    private fun emitBeamGlyphs(
        chunks: MutableList<GlyphChunk>,
        groups: List<BeamGroupPlan>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
        plan: RhythmPlan,
    ) {
        if (groups.isEmpty()) return
        val space = rules.space_px
        val noteheadHalf = rules.notehead_width_spaces * space / 2.0
        val thickness = rules.stem_thickness_spaces * space
        val beamThickness = rules.beam_thickness_spaces * space
        val beamGap = rules.beam_gap_spaces * space
        for (group in groups) {
            if (group.columnIndices.isEmpty()) continue
            if (group.columnIndices.any { it !in slice.first_column until slice.end_column }) continue
            val direction = group.direction
            val groupColumns = group.columnIndices.map { globalIndex ->
                val column = columns[globalIndex]
                val x = xs[globalIndex - slice.first_column]
                // L-D11：符干长度/符尾层数只看本符杠组所属声部；同 onset 另一声部
                // 的音不能把符干拉长或增加符杠层数。
                val groupEvents = column.events.filter {
                    !it.is_rest && !it.is_grace && it.source.voice_index == group.voiceIndex
                }.ifEmpty {
                    column.events.filter { !it.is_rest && !it.is_grace }
                }
                val centers = groupEvents.map { vertical.staffY(it) }
                // L-D12：本符杠组所在声部在该列的横向偏移（同向声部错位时非 0）。
                val voiceShift = plan.columnStemGroups[globalIndex]
                    .firstOrNull { it.voiceIndex == group.voiceIndex }
                    ?.xOffsetSpaces
                    ?: 0.0
                val voiceX = x + voiceShift * space
                val stemX = when (direction) {
                    StemDirection.UP -> voiceX + noteheadHalf - thickness
                    StemDirection.DOWN -> voiceX - noteheadHalf
                }
                BeamGroupColumn(
                    globalIndex = globalIndex,
                    topCenter = centers.minOrNull() ?: vertical.staffY(column.events.first()),
                    bottomCenter = centers.maxOrNull() ?: vertical.staffY(column.events.first()),
                    flags = Rhythm.columnValue(groupEvents, ticksPerQuarter)?.flags ?: 0,
                    anchor = groupEvents.firstOrNull()?.primary_linear_index,
                    stemX = stemX,
                )
            }
            // 外缘（UP 的顶边 / DOWN 的底边）：每个符干至少 3.5 space 的旧口径。
            val stemLength = rules.stem_length_spaces * space
            val desiredOuter = groupColumns.map { col ->
                when (direction) {
                    StemDirection.UP -> col.topCenter - stemLength
                    StemDirection.DOWN -> col.bottomCenter + stemLength
                }
            }
            val firstX = groupColumns.first().stemX
            val lastX = groupColumns.last().stemX
            val spanX = lastX - firstX
            val rawSlope = if (spanX > 0.0) {
                (desiredOuter.last() - desiredOuter.first()) / spanX
            } else {
                0.0
            }
            val slope = rawSlope.coerceIn(
                -rules.beam_slope_limit_spaces_per_space,
                rules.beam_slope_limit_spaces_per_space,
            )
            // 先按首末音决定斜线，再整体平移，保证组内每个音（尤其中间的高音/低音）
            // 的符干都不短于标准长度。UP：斜线必须不高于（y ≤）每个 desired；
            // DOWN：斜线必须不低于（y ≥）每个 desired。
            val unshifted = groupColumns.mapIndexed { index, col ->
                desiredOuter.first() + slope * (col.stemX - firstX)
            }
            val shift = when (direction) {
                StemDirection.UP -> groupColumns.indices
                    .maxOfOrNull { index -> unshifted[index] - desiredOuter[index] }
                    ?.coerceAtLeast(0.0) ?: 0.0
                StemDirection.DOWN -> groupColumns.indices
                    .maxOfOrNull { index -> desiredOuter[index] - unshifted[index] }
                    ?.coerceAtLeast(0.0) ?: 0.0
            }
            val baseOuter = when (direction) {
                StemDirection.UP -> desiredOuter.first() - shift
                StemDirection.DOWN -> desiredOuter.first() + shift
            }
            fun outerAt(x: Double): Double = baseOuter + slope * (x - firstX)
            fun primaryTopAt(x: Double): Double = when (direction) {
                StemDirection.UP -> outerAt(x)
                StemDirection.DOWN -> outerAt(x) - beamThickness
            }
            val slopeToken = beamSlopeToken(slope)
            // 符干：从最远符头中心到符杠的内缘；组内所有列共用组方向。
            for (col in groupColumns) {
                val top: Double
                val bottom: Double
                when (direction) {
                    StemDirection.UP -> {
                        top = outerAt(col.stemX) + beamThickness
                        bottom = col.bottomCenter
                    }
                    StemDirection.DOWN -> {
                        top = col.topCenter
                        bottom = outerAt(col.stemX) - beamThickness
                    }
                }
                appendToColumnChunk(
                    chunks,
                    col.globalIndex - slice.first_column,
                    GlyphDraft(
                        kind = STEM_KIND,
                        x = col.stemX,
                        y = top,
                        width = thickness,
                        height = bottom - top,
                        text = null,
                        event_linear_index = col.anchor,
                    ),
                )
            }
            val maxLevels = groupColumns.maxOf { it.flags }
            if (maxLevels <= 0) continue
            val anchor = groupColumns.first().anchor
            for (level in 0 until maxLevels) {
                // level=0 为主符杠，跨全组；更外层只覆盖 flags > level 的连续列。
                if (level == 0) {
                    addBeamSegment(
                        chunks,
                        lastOffset = groupColumns.last().globalIndex - slice.first_column,
                        x0 = groupColumns.first().stemX,
                        x1 = groupColumns.last().stemX + thickness,
                        primaryTopY = primaryTopAt(groupColumns.first().stemX),
                        slopeToken = slopeToken,
                        level = level,
                        direction = direction,
                        beamThickness = beamThickness,
                        beamGap = beamGap,
                        anchor = anchor,
                    )
                    continue
                }
                if (groupColumns.none { it.flags > level }) continue
                // 按组列序列切成连续 run（保留组内下标，短桩缺口要拿相邻列的符干）。
                val runs = ArrayList<IntRange>()
                var runStart = -1
                for (index in groupColumns.indices) {
                    if (groupColumns[index].flags > level) {
                        if (runStart < 0) runStart = index
                    } else if (runStart >= 0) {
                        runs.add(runStart until index)
                        runStart = -1
                    }
                }
                if (runStart >= 0) runs.add(runStart until groupColumns.size)
                for (thisRun in runs) {
                    val first = groupColumns[thisRun.first]
                    val last = groupColumns[thisRun.last]
                    val x0: Double
                    val x1: Double
                    if (thisRun.last > thisRun.first) {
                        x0 = first.stemX
                        x1 = last.stemX + thickness
                    } else {
                        // L-D6k：短桩（只连一根符干的次层符杠）自由端必须与目标方向的
                        // 相邻符干留缺口。组首向右指向下一列、组尾/孤立向左指向前一列。
                        // 缺口优先于短桩长度：放不下时缩短；连一根短桩都放不下则不画。
                        val atGroupStart = thisRun.first == 0
                        val atGroupEnd = thisRun.first == groupColumns.lastIndex
                        val stub = rules.beam_stub_width_spaces * space
                        val gap = rules.beam_stub_gap_spaces * space
                        if (atGroupStart && !atGroupEnd) {
                            val nextStemX = groupColumns[thisRun.first + 1].stemX
                            x0 = first.stemX
                            x1 = minOf(first.stemX + stub, nextStemX - gap)
                        } else {
                            val previousStemX = if (thisRun.first > 0) {
                                groupColumns[thisRun.first - 1].stemX
                            } else {
                                first.stemX
                            }
                            x0 = maxOf(first.stemX + thickness - stub, previousStemX + thickness + gap)
                            x1 = first.stemX + thickness
                        }
                        if (x1 - x0 <= 0.0) continue
                    }
                    addBeamSegment(
                        chunks,
                        lastOffset = last.globalIndex - slice.first_column,
                        x0 = x0,
                        x1 = x1,
                        primaryTopY = primaryTopAt(x0),
                        slopeToken = slopeToken,
                        level = level,
                        direction = direction,
                        beamThickness = beamThickness,
                        beamGap = beamGap,
                        anchor = anchor,
                    )
                }
            }
        }
    }

    /** 把一组符杠笔画追加到 [lastOffset] 列块；符杠画在组内符干之后。 */
    private fun addBeamSegment(
        chunks: MutableList<GlyphChunk>,
        lastOffset: Int,
        x0: Double,
        x1: Double,
        primaryTopY: Double,
        slopeToken: String?,
        level: Int,
        direction: StemDirection,
        beamThickness: Double,
        beamGap: Double,
        anchor: Int?,
        kind: String = BEAM_KIND,
    ) {
        val step = beamThickness + beamGap
        val y = when (direction) {
            StemDirection.UP -> primaryTopY + level * step
            StemDirection.DOWN -> primaryTopY - level * step
        }
        appendToColumnChunk(
            chunks,
            lastOffset,
            GlyphDraft(
                kind = kind,
                x = x0,
                y = y,
                width = x1 - x0,
                height = beamThickness,
                text = slopeToken,
                event_linear_index = anchor,
            ),
        )
    }

    /**
     * 整改 A-2：三连音 `3`。每个三连音组在五线谱侧（如有）和六线谱侧各标一个；
     * 五线谱侧的记号放在组内最高字形之上，六线谱侧的记号放在组内 TAB 节奏字形
     * 之下——与「六线谱下方让给节奏符号」的纵向分区一致。
     *
     * 只处理完整落在本 system 内的组；跨行的组不标（不会把记号画到别的行上）。
     */
    @Suppress("LongParameterList")
    private fun emitTripletMarkers(
        chunks: MutableList<GlyphChunk>,
        groups: List<TripletGroup>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
        annotations: AnnotationLevel,
        plan: RhythmPlan,
    ) {
        if (groups.isEmpty()) return
        val space = rules.space_px
        val width = rules.text_char_width_spaces * space
        val height = rules.text_font_height_spaces * space
        val gap = rules.tab_marker_gap_font_heights * height
        val staffKinds = setOf(
            STEM_KIND, FLAG_KIND, BEAM_KIND, NOTEHEAD_KIND, REST_KIND, DOT_KIND,
            ACCIDENTAL_KIND, LEDGER_LINE_KIND, GRACE_SLASH_KIND,
        )
        for (group in groups) {
            val offsets = group.columnIndices.map { it - slice.first_column }
            if (offsets.any { it !in 0 until slice.column_count }) continue
            val anchors = group.columnIndices.flatMap { index ->
                plan.columnStemGroups.getOrNull(index)
                    ?.firstOrNull { it.voiceIndex == group.voiceIndex }
                    ?.events
                    ?.mapNotNull { it.primary_linear_index }
                    ?: emptyList()
            }.toSet()
            if (anchors.isEmpty()) continue
            val centerX = (xs[offsets.first()] + xs[offsets.last()]) / 2.0
            val widthPx = width
            // 五线谱侧：组内最高字形之上。
            if (annotations.showsStaff) {
                var top = Double.POSITIVE_INFINITY
                for (chunk in chunks) {
                    for (draft in chunk.drafts) {
                        if (draft.kind !in staffKinds) continue
                        val anchor = draft.event_linear_index ?: continue
                        if (anchor in anchors && draft.y < top) top = draft.y
                    }
                }
                if (top.isFinite()) {
                    appendToColumnChunk(
                        chunks,
                        offsets[1],
                        GlyphDraft(
                            kind = TUPLET_KIND,
                            x = centerX - widthPx / 2.0,
                            y = top - gap - height,
                            width = widthPx,
                            height = height,
                            text = "3",
                            event_linear_index = anchors.first(),
                        ),
                    )
                }
            }
            // 六线谱侧：组内 TAB 节奏字形之下。
            if (annotations.showsTab) {
                var bottom = Double.NEGATIVE_INFINITY
                for (chunk in chunks) {
                    for (draft in chunk.drafts) {
                        if (
                            draft.kind != TAB_STEM_KIND &&
                            draft.kind != TAB_FLAG_KIND &&
                            draft.kind != TAB_BEAM_KIND
                        ) {
                            continue
                        }
                        val anchor = draft.event_linear_index ?: continue
                        if (anchor in anchors) {
                            bottom = maxOf(bottom, draft.y + draft.height)
                        }
                    }
                }
                if (bottom.isFinite()) {
                    appendToColumnChunk(
                        chunks,
                        offsets[1],
                        GlyphDraft(
                            kind = TUPLET_KIND,
                            x = centerX - widthPx / 2.0,
                            y = bottom + gap,
                            width = widthPx,
                            height = height,
                            text = "3",
                            event_linear_index = anchors.first(),
                        ),
                    )
                }
            }
        }
    }

    /**
     * 把符杠斜率编码为开放 `text` token：`"s:<千分比>"`。
     *
     * 斜率是「每逻辑 px 横向的纵向位移」（y 轴向下为正），千分比取整后最多 1 px
     * 对应 0.001 px 的误差；水平符杠仍用 null，与 L-D6b 的旧字形完全兼容。
     */
    private fun beamSlopeToken(slope: Double): String? {
        if (abs(slope) < BEAM_SLOPE_EPSILON) return null
        val milli = round(slope * 1000.0).toInt()
        if (milli == 0) return null
        return "s:$milli"
    }

    /** 向某一列块追加草稿；该列块一定存在（符杠组内的列都有符头）。 */
    private fun appendToColumnChunk(
        chunks: MutableList<GlyphChunk>,
        offset: Int,
        draft: GlyphDraft,
    ) {
        val index = chunks.indexOfFirst { it.column_offset == offset }
        if (index < 0) return
        val chunk = chunks[index]
        chunks[index] = GlyphChunk(chunk.drafts + draft, offset)
    }

    /**
     * 和弦名（`chord_symbol`，契约 1.3.0 / L-D16）。
     *
     * 横向锚到「该小节内 onset 不晚于和弦 tick 的最后一列」，并左对齐在列 x 上
     * （不是居中：和弦名往右延伸，避免与下一拍符头相撞）。tick 落在两列之间的
     * 没有单独 x（F-04：横向位置只由列决定），吸附到前一列；小节内没有更早列时
     * 吸附到首列。没有 onset 可吸附（空小节）的和弦不画，避免凭空占位。
     *
     * 纵向从五线谱首线起，扫描所有水平相交的既有字形（含符头、符杆、弧、把位号）
     * 与先前放下的和弦名，取最高者之上再留 [LayoutRules.chord_symbol_gap_spaces]。
     * 同一列/相邻拍重叠的多个和弦名因此向上叠层，不会压在一起。
     */
    private fun insertChordSymbols(
        chunks: List<GlyphChunk>,
        harmonies: List<HarmonyMark>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
    ): List<GlyphChunk> {
        val offsetsByMeasure = HashMap<Int, MutableList<Int>>()
        for (offset in 0 until slice.column_count) {
            val measure = columns[slice.first_column + offset].measure_index
            offsetsByMeasure.getOrPut(measure) { ArrayList() }.add(offset)
        }
        val anchored = harmonies
            .filter { it.measure_index in slice.measure_from..slice.measure_to }
            .mapNotNull { harmony ->
                val offsets = offsetsByMeasure[harmony.measure_index] ?: return@mapNotNull null
                val chosen = offsets.lastOrNull { offset ->
                    columns[slice.first_column + offset].onset_tick <= harmony.tick_in_measure
                } ?: offsets.first()
                harmony to chosen
            }
            .sortedWith(
                compareBy(
                    { it.second },
                    { it.first.tick_in_measure },
                    { it.first.text },
                ),
            )
        // 用户反馈「不是每一个都要出现」：同一行里连续的相同和弦名只保留第一个，
        // 避免每小节把同一个 C 再刷一遍；换了和弦之后再回到 C 仍会显示。显式
        // `<frame>` 的标记保留（源谱自己要求画图的地方），不替它去重。
        var previousText: String? = null
        val visible = ArrayList<Pair<HarmonyMark, Int>>(anchored.size)
        for (item in anchored) {
            val text = item.first.text.trim()
            if (item.first.frame == null && text == previousText) continue
            visible.add(item)
            previousText = text
        }
        if (visible.isEmpty()) return chunks

        val space = rules.space_px
        val height = rules.text_font_height_spaces * space
        val gap = rules.chord_symbol_gap_spaces * space
        val obstacles = ArrayList<GlyphDraft>()
        for (chunk in chunks) {
            for (draft in chunk.drafts) obstacles.add(draft)
        }
        val placed = ArrayList<GlyphDraft>(visible.size)
        val drafts = ArrayList<Pair<Int, GlyphDraft>>(visible.size)
        for ((harmony, offset) in visible) {
            val text = harmony.text.trim()
            if (text.isEmpty()) continue
            val width = text.length * rules.chord_symbol_char_width_spaces * space
            val left = xs[offset]
            val right = left + width
            var ceiling = vertical.staff_top
            for (draft in obstacles) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            for (draft in placed) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            val draft = GlyphDraft(
                kind = CHORD_SYMBOL_KIND,
                x = left,
                y = ceiling - gap - height,
                width = width,
                height = height,
                text = text,
                event_linear_index = null,
            )
            placed.add(draft)
            drafts.add(offset to draft)
        }
        if (drafts.isEmpty()) return chunks

        val ordered = ArrayList<GlyphChunk>(chunks.size + drafts.size)
        var next = 0
        for (chunk in chunks) {
            if (chunk.column_offset != GlyphChunk.NO_COLUMN) {
                while (next < drafts.size && drafts[next].first < chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
                while (next < drafts.size && drafts[next].first == chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
            }
            ordered.add(chunk)
        }
        while (next < drafts.size) {
            ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
            next++
        }
        return ordered
    }

    /**
     * RFC-2026-017 expression text. Each text is anchored to the first column of
     * its measure (measure assignment already happened in the recognition
     * producer from event x spans); no page/truth coordinate is consulted here.
     * Vertical placement uses the same obstacle ceiling as chord symbols.
     */
    private fun insertExpressionTexts(
        chunks: List<GlyphChunk>,
        expressions: List<ExpressionText>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
    ): List<GlyphChunk> {
        val offsetsByMeasure = HashMap<Int, MutableList<Int>>()
        for (offset in 0 until slice.column_count) {
            val measure = columns[slice.first_column + offset].measure_index
            offsetsByMeasure.getOrPut(measure) { ArrayList() }.add(offset)
        }
        val anchored = expressions
            .filter { it.measure_index in slice.measure_from..slice.measure_to }
            .mapNotNull { mark ->
                val offsets = offsetsByMeasure[mark.measure_index] ?: return@mapNotNull null
                val text = mark.text.trim()
                if (text.isEmpty()) return@mapNotNull null
                Triple(text, offsets.first(), mark.tick_in_measure)
            }
            .sortedWith(compareBy({ it.second }, { it.third }, { it.first }))
        if (anchored.isEmpty()) return chunks

        val space = rules.space_px
        val height = rules.text_font_height_spaces * space
        val gap = rules.chord_symbol_gap_spaces * space
        val obstacles = ArrayList<GlyphDraft>()
        for (chunk in chunks) obstacles.addAll(chunk.drafts)
        val placed = ArrayList<GlyphDraft>()
        val drafts = ArrayList<Pair<Int, GlyphDraft>>()
        for ((text, offset, _) in anchored) {
            val width = max(1.0, text.length * rules.chord_symbol_char_width_spaces * space)
            val left = xs[offset]
            val right = left + width
            var ceiling = vertical.staff_top
            for (draft in obstacles) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            for (draft in placed) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            val draft = GlyphDraft(
                kind = EXPRESSION_TEXT_KIND,
                x = left,
                y = ceiling - gap - height,
                width = width,
                height = height,
                text = text,
                event_linear_index = null,
            )
            placed.add(draft)
            drafts.add(offset to draft)
        }
        if (drafts.isEmpty()) return chunks
        val ordered = ArrayList<GlyphChunk>(chunks.size + drafts.size)
        var next = 0
        for (chunk in chunks) {
            if (chunk.column_offset != GlyphChunk.NO_COLUMN) {
                while (next < drafts.size && drafts[next].first < chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
                while (next < drafts.size && drafts[next].first == chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
            }
            ordered.add(chunk)
        }
        while (next < drafts.size) {
            ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
            next++
        }
        return ordered
    }

    /**
     * RFC-2026-018 printed metronome tempo: one left-aligned text box above the
     * staff at the first column of its measure.  Placement shares the same
     * obstacle-ceiling path as expression text; this function is only reached
     * when a tempo mark exists in this slice, so old layouts stay byte-identical.
     */
    /**
     * RFC-2026-021 section/rehearsal mark.  Anchored to the first column of its
     * measure (measure assignment already came from the OCR producer); the
     * vertical lane reuses the expression-text obstacle ceiling above the staff.
     */
    private fun insertRehearsalMarks(
        chunks: List<GlyphChunk>,
        rehearsals: List<RehearsalMark>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
    ): List<GlyphChunk> {
        val offsetsByMeasure = HashMap<Int, MutableList<Int>>()
        for (offset in 0 until slice.column_count) {
            val measure = columns[slice.first_column + offset].measure_index
            offsetsByMeasure.getOrPut(measure) { ArrayList() }.add(offset)
        }
        val anchored = rehearsals
            .filter { it.measure_index in slice.measure_from..slice.measure_to }
            .mapNotNull { mark ->
                val offsets = offsetsByMeasure[mark.measure_index] ?: return@mapNotNull null
                val text = mark.text.trim()
                if (text.isEmpty()) return@mapNotNull null
                text to offsets.first()
            }
            .sortedWith(compareBy({ it.second }, { it.first }))
        if (anchored.isEmpty()) return chunks

        val space = rules.space_px
        val height = rules.text_font_height_spaces * space
        val gap = rules.chord_symbol_gap_spaces * space
        val obstacles = ArrayList<GlyphDraft>()
        for (chunk in chunks) obstacles.addAll(chunk.drafts)
        val placed = ArrayList<GlyphDraft>()
        val drafts = ArrayList<Pair<Int, GlyphDraft>>()
        for ((text, offset) in anchored) {
            val width = max(1.0, text.length * rules.chord_symbol_char_width_spaces * space)
            val left = xs[offset]
            val right = left + width
            // The printed mark sits immediately left of the expression text on the
            // same line (truth 9/9).  When this measure already has an expression
            // text at the same first-column anchor, share its line: the mark takes
            // the left slot and the expression text shifts right by the mark width.
            fun overlapsDrafts(x0: Double, y0: Double, w0: Double, h0: Double): Boolean {
                for (other in obstacles) {
                    if (other.x < x0 + w0 && x0 < other.x + other.width &&
                        other.y < y0 + h0 && y0 < other.y + other.height
                    ) return true
                }
                for (other in placed) {
                    if (other.x < x0 + w0 && x0 < other.x + other.width &&
                        other.y < y0 + h0 && y0 < other.y + other.height
                    ) return true
                }
                return false
            }
            val host = obstacles.firstOrNull {
                it.kind == EXPRESSION_TEXT_KIND && kotlin.math.abs(it.x - left) < 0.5
            }
            var sharedLine = false
            if (host != null) {
                // The printed mark sits immediately left of the expression text on
                // the same line (truth 9/9).  Leave the expression text exactly
                // where it was and use the free slot to its left; if that slot
                // would leave the page or collide with a draft box, fall through
                // to the safe ceiling lane instead.
                val leftX = host.x - width - 0.25 * space
                if (leftX >= 0.0 && !overlapsDrafts(leftX, host.y, width, height)) {
                    val draft = GlyphDraft(
                        kind = REHEARSAL_MARK_KIND,
                        x = leftX,
                        y = host.y,
                        width = width,
                        height = height,
                        text = text,
                        event_linear_index = null,
                    )
                    placed.add(draft)
                    drafts.add(offset to draft)
                    sharedLine = true
                }
            }
            if (sharedLine) continue
            var ceiling = vertical.staff_top
            for (draft in obstacles) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            for (draft in placed) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            val draft = GlyphDraft(
                kind = REHEARSAL_MARK_KIND,
                x = left,
                y = ceiling - gap - height,
                width = width,
                height = height,
                text = text,
                event_linear_index = null,
            )
            placed.add(draft)
            drafts.add(offset to draft)
        }
        if (drafts.isEmpty()) return chunks
        val ordered = ArrayList<GlyphChunk>(chunks.size + drafts.size)
        var next = 0
        for (chunk in chunks) {
            if (chunk.column_offset != GlyphChunk.NO_COLUMN) {
                while (next < drafts.size && drafts[next].first < chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
                while (next < drafts.size && drafts[next].first == chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
            }
            ordered.add(chunk)
        }
        while (next < drafts.size) {
            ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
            next++
        }
        return ordered
    }

    private fun insertTempoMarks(
        chunks: List<GlyphChunk>,
        tempos: List<TempoMark>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
    ): List<GlyphChunk> {
        val offsetsByMeasure = HashMap<Int, MutableList<Int>>()
        for (offset in 0 until slice.column_count) {
            val measure = columns[slice.first_column + offset].measure_index
            offsetsByMeasure.getOrPut(measure) { ArrayList() }.add(offset)
        }
        val anchored = tempos
            .filter { it.measure_index in slice.measure_from..slice.measure_to }
            .mapNotNull { mark ->
                val offsets = offsetsByMeasure[mark.measure_index] ?: return@mapNotNull null
                val text = tempoGlyphText(mark)
                if (text.isEmpty()) return@mapNotNull null
                Triple(text, offsets.first(), mark.tick_in_measure)
            }
            .sortedWith(compareBy({ it.second }, { it.third }, { it.first }))
        if (anchored.isEmpty()) return chunks

        val space = rules.space_px
        val height = rules.text_font_height_spaces * space
        val gap = rules.chord_symbol_gap_spaces * space
        val obstacles = ArrayList<GlyphDraft>()
        for (chunk in chunks) obstacles.addAll(chunk.drafts)
        val placed = ArrayList<GlyphDraft>()
        val drafts = ArrayList<Pair<Int, GlyphDraft>>()
        for ((text, offset, _) in anchored) {
            val width = max(1.0, text.length * rules.chord_symbol_char_width_spaces * space)
            val left = xs[offset]
            val right = left + width
            var ceiling = vertical.staff_top
            for (draft in obstacles) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            for (draft in placed) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            val draft = GlyphDraft(
                kind = TEMPO_KIND,
                x = left,
                y = ceiling - gap - height,
                width = width,
                height = height,
                text = text,
                event_linear_index = null,
            )
            placed.add(draft)
            drafts.add(offset to draft)
        }
        if (drafts.isEmpty()) return chunks
        val ordered = ArrayList<GlyphChunk>(chunks.size + drafts.size)
        var next = 0
        for (chunk in chunks) {
            if (chunk.column_offset != GlyphChunk.NO_COLUMN) {
                while (next < drafts.size && drafts[next].first < chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
                while (next < drafts.size && drafts[next].first == chunk.column_offset) {
                    ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
                    next++
                }
            }
            ordered.add(chunk)
        }
        while (next < drafts.size) {
            ordered.add(GlyphChunk(listOf(drafts[next].second), GlyphChunk.NO_COLUMN))
            next++
        }
        return ordered
    }

    /** Semantic text shown for a Score.TempoMark: qualifier + printed quarter unit + value. */
    private fun tempoGlyphText(mark: TempoMark): String {
        val rounded = kotlin.math.round(mark.bpm)
        val value = if (kotlin.math.abs(mark.bpm - rounded) < 1e-9) rounded.toLong().toString() else mark.bpm.toString()
        val body = "♩ = $value"
        val qualifier = mark.text?.trim().orEmpty()
        return if (qualifier.isEmpty()) body else "$qualifier $body"
    }

    /**
     * 计算把位号草稿并插回「列块之前」的顺序（列块本身保持原顺序与避让资格）。
     *
     * 输入 [chunks] 已经含全部列块与收尾小节线；把位号按列偏移升序插入，返回新列表。
     */
    private fun insertPositionLabels(
        chunks: List<GlyphChunk>,
        labels: List<PositionLabel>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        vertical: VerticalMapper,
    ): List<GlyphChunk> {
        val labelDrafts = positionLabelDrafts(labels, xs, columns, slice, chunks, vertical)
        if (labelDrafts.isEmpty()) return chunks
        val ordered = ArrayList<GlyphChunk>(chunks.size + labelDrafts.size)
        var nextLabel = 0
        for (chunk in chunks) {
            if (chunk.column_offset != GlyphChunk.NO_COLUMN) {
                while (
                    nextLabel < labelDrafts.size &&
                    labelDrafts[nextLabel].column_offset < chunk.column_offset
                ) {
                    ordered.add(
                        GlyphChunk(listOf(labelDrafts[nextLabel].draft), GlyphChunk.NO_COLUMN),
                    )
                    nextLabel++
                }
                if (
                    nextLabel < labelDrafts.size &&
                    labelDrafts[nextLabel].column_offset == chunk.column_offset
                ) {
                    ordered.add(
                        GlyphChunk(listOf(labelDrafts[nextLabel].draft), GlyphChunk.NO_COLUMN),
                    )
                    nextLabel++
                }
            }
            ordered.add(chunk)
        }
        // 理论上不会走到这里（列偏移都对应某个列块）；防御性地把剩余把位号接在末尾。
        while (nextLabel < labelDrafts.size) {
            ordered.add(
                GlyphChunk(listOf(labelDrafts[nextLabel].draft), GlyphChunk.NO_COLUMN),
            )
            nextLabel++
        }
        return ordered
    }

    /** 一个把位号草稿及其列偏移（用于插回 chunk 顺序）。 */
    private class PositionLabelDraft(val column_offset: Int, val draft: GlyphDraft)

    /**
     * 把位号几何：
     * - 横向：`x = event_x`（与列内其余字形同源，中心 = event_x，F-04）；
     * - 纵向：底边 = `min(五线谱首线, 与把位号水平重叠的全部谱面字形顶) − gap`，
     *   顶边再减一个字高。谱面字形 = 符头/休止/加线（包括相邻列，因为罗马数字比
     *   品位数字宽）；已放下的把位号也作为障碍，宽标签相邻时向上错开。
     */
    private fun positionLabelDrafts(
        labels: List<PositionLabel>,
        xs: DoubleArray,
        columns: List<LayoutColumn>,
        slice: SystemSlice,
        chunks: List<GlyphChunk>,
        vertical: VerticalMapper,
    ): List<PositionLabelDraft> {
        val space = rules.space_px
        val height = rules.text_font_height_spaces * space
        val gap = rules.position_label_gap_spaces * space

        val obstacles = ArrayList<GlyphDraft>()
        for (chunk in chunks) {
            if (chunk.column_offset == GlyphChunk.NO_COLUMN) continue
            for (draft in chunk.drafts) {
                if (
                    draft.kind == NOTEHEAD_KIND || draft.kind == REST_KIND ||
                    draft.kind == LEDGER_LINE_KIND || draft.kind == ACCIDENTAL_KIND ||
                    draft.kind == TUPLET_KIND
                ) {
                    obstacles.add(draft)
                }
            }
        }

        val placed = ArrayList<GlyphDraft>(labels.size)
        val out = ArrayList<PositionLabelDraft>(labels.size)
        for (label in labels) {
            val column = columns[slice.first_column + label.column_offset]
            val x = xs[label.column_offset]
            val width = label.text.length * rules.text_char_width_spaces * space
            val left = x - width / 2.0
            val right = x + width / 2.0
            var ceiling = vertical.staff_top
            for (draft in obstacles) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            for (draft in placed) {
                if (draft.x < right && draft.x + draft.width > left) {
                    ceiling = minOf(ceiling, draft.y)
                }
            }
            val draft = GlyphDraft(
                kind = POSITION_KIND,
                x = left,
                y = ceiling - gap - height,
                width = width,
                height = height,
                text = label.text,
                event_linear_index = positionAnchorLinearIndex(column),
            )
            placed.add(draft)
            out.add(PositionLabelDraft(label.column_offset, draft))
        }
        return out
    }

    /**
     * 把位号挂在「第一个事件簇」上：优先取该列第一个非休止事件的谱面线性序号，
     * 全休止列退回第一个事件；两者都没有则 null。它与 `eventX` 同列，故中心仍 = event_x。
     */
    private fun positionAnchorLinearIndex(column: LayoutColumn): Int? =
        (column.events.firstOrNull { !it.is_rest } ?: column.events.firstOrNull())?.primary_linear_index

    /**
     * 同一列里同一线位的加线并成一条，横向取并集（L-D10b）。
     *
     * 同一列里两个音可能共用同一条加线（和弦里的 C4 + A3 都要 C4 那条线），
     * 合并后只画一条，避免重叠处抗锯齿变黑；普通列没有加线（数量 < 2 直接返回），
     * 不复制列表。
     *
     * 没有二度错位时各音共用 `event_x`，并集就是原来的 1.7 space 宽，行为与旧版
     * 「同 y 只保留第一条」逐位相同；二度符头右移后，上音符头需要更长的加线，
     * 只保留低音那条会让线在符头中间断掉，所以改为把同线位的所有段合并成一条
     * 覆盖两音（横向从最左到最右）的加线。`event_linear_index` 沿用首条（同一列内
     * 归列/避让/宽度记账都不依赖它区分多个音）。
     */
    private fun removeDuplicateLedgerLines(columnDrafts: MutableList<GlyphDraft>) {
        if (columnDrafts.count { it.kind == LEDGER_LINE_KIND } < 2) return
        val kept = ArrayList<GlyphDraft>(columnDrafts.size)
        val keptLineYs = ArrayList<Double>(2)
        val keptLineIndices = ArrayList<Int>(2)
        for (draft in columnDrafts) {
            if (draft.kind == LEDGER_LINE_KIND) {
                val sameLineIndex = keptLineYs.indexOfFirst {
                    kotlin.math.abs(it - draft.y) < LEDGER_LINE_SAME_Y_EPSILON
                }
                if (sameLineIndex >= 0) {
                    val keptIndex = keptLineIndices[sameLineIndex]
                    val old = kept[keptIndex]
                    val left = minOf(old.x, draft.x)
                    val right = maxOf(old.x + old.width, draft.x + draft.width)
                    kept[keptIndex] = GlyphDraft(
                        kind = old.kind,
                        x = left,
                        y = old.y,
                        width = right - left,
                        height = old.height,
                        text = old.text,
                        event_linear_index = old.event_linear_index,
                    )
                    continue
                }
                keptLineYs.add(draft.y)
                keptLineIndices.add(kept.size)
            }
            kept.add(draft)
        }
        columnDrafts.clear()
        columnDrafts.addAll(kept)
    }

    /**
     * L-D6j：发射一组调号+拍号字形。`startX` 是组左缘，顺序为 调号 → （间隙）→ 拍号；
     * 调号按 [KeySignatureSymbol.staffSteps] 放在五线谱线位上，拍号分子/分母分别
     * 居中在五线谱上、下半部。所有字形 `event_linear_index = null`（不属任何事件列），
     * x 是显式系统前缀坐标，不派生自 `event_x`。
     */
    private fun emitSignatureGroup(
        drafts: MutableList<GlyphDraft>,
        key: KeySignatureDisplay?,
        time: TimeSignatureDisplay?,
        startX: Double,
        vertical: VerticalMapper,
    ) {
        val space = rules.space_px
        var cursor = startX
        if (key != null) {
            val symbolWidth = rules.key_signature_symbol_width_spaces * space
            val symbolHeight = rules.accidental_height_spaces * space
            key.symbols.forEachIndexed { index, symbol ->
                val centerY = vertical.staffStepsY(symbol.staffSteps)
                drafts.addDraft(
                    kind = KEY_SIGNATURE_KIND,
                    x = cursor,
                    y = centerY - symbolHeight / 2.0,
                    width = symbolWidth,
                    height = symbolHeight,
                    text = symbol.wire,
                    eventLinearIndex = null,
                )
                cursor += symbolWidth
                if (index != key.symbols.lastIndex) {
                    cursor += rules.key_signature_symbol_gap_spaces * space
                }
            }
        }
        if (key != null && time != null) {
            cursor += rules.signature_gap_between_key_and_time_spaces * space
        }
        if (time != null) {
            val width = timeSignatureWidthSpaces(rules, time) * space
            val numberHeight = rules.time_signature_number_height_spaces * space
            // 五线谱 5 线：最下线 = 0 步、最上线 = 8 步；分子居中于上半部（6 步），
            // 分母居中于下半部（2 步）。用 staff_line_count 派生，默认 5 线时即 6/2。
            val topStep = (rules.staff_line_count - 1) * 2
            val numeratorCenter = vertical.staffStepsY(topStep * 3 / 4)
            val denominatorCenter = vertical.staffStepsY(topStep / 4)
            drafts.addDraft(
                kind = TIME_SIGNATURE_KIND,
                x = cursor,
                y = numeratorCenter - numberHeight / 2.0,
                width = width,
                height = numberHeight,
                text = time.numerator,
                eventLinearIndex = null,
            )
            drafts.addDraft(
                kind = TIME_SIGNATURE_KIND,
                x = cursor,
                y = denominatorCenter - numberHeight / 2.0,
                width = width,
                height = numberHeight,
                text = time.denominator,
                eventLinearIndex = null,
            )
        }
    }

    /**
     * L-D6j：按需构造宽度模型（只有本行含小节中途签名变化时才需要左包络）。
     * 与引擎 [SpacingModel]/[MinWidthModel] 用同一组参数，保证签名右对齐到
     * 真正的最小左包络，而不是另估一个值。
     */
    private fun signatureWidthModelFor(columns: List<LayoutColumn>): MinWidthModel =
        MinWidthModel(
            rules = rules,
            ticksPerQuarter = ticksPerQuarter,
            beamedGroups = Rhythm.validBeamGroupIds(columns, ticksPerQuarter),
            rhythmPlan = rhythmPlan,
        )

    private fun barlineDraft(x: Double, vertical: VerticalMapper): GlyphDraft {
        // NONE 下六线谱隐藏，小节线只画到五线谱末线；TAB_ONLY 从六线谱首线画到末线；
        // 双谱表贯穿五线谱首线到 TAB 末线。
        val bottom = when {
            !annotation.showsTab -> vertical.staff_bottom
            else -> vertical.content_bottom
        }
        val top = if (annotation.showsStaff) vertical.staffLineYs().first() else vertical.tab_top
        return GlyphDraft(
            kind = "barline",
            x = x,
            y = top,
            width = rules.barline_thickness_spaces * rules.space_px,
            height = bottom - top,
            text = null,
            event_linear_index = null,
        )
    }

    /** 符杠组内一列的计算结果（[emitBeamGlyphs] 内部用）。 */
    private data class BeamGroupColumn(
        val globalIndex: Int,
        val topCenter: Double,
        val bottomCenter: Double,
        val flags: Int,
        val anchor: Int?,
        val stemX: Double,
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

    private companion object {
        /** 谱表外加线的 kind（契约 `Glyph.kind` 是开放字符串，见文件头）。 */
        const val LEDGER_LINE_KIND: String = "ledger_line"

        /** 把位号的 kind（契约 `Glyph.kind` 是开放字符串；L-D9）。 */
        const val POSITION_KIND: String = "position"

        /** 和弦名的 kind（契约 `Glyph.kind` 是开放字符串；L-D16）。 */
        const val CHORD_SYMBOL_KIND: String = "chord_symbol"

        /** RFC-2026-017 printed expression/performance text. */
        const val EXPRESSION_TEXT_KIND: String = "expression_text"
        /** RFC-2026-021 printed section/rehearsal mark; text is e.g. 【一】. */
        const val REHEARSAL_MARK_KIND: String = "rehearsal_mark"

        /** RFC-2026-018 printed metronome tempo (Score.tempo_map). */
        const val TEMPO_KIND: String = "tempo"

        /** RFC-2026-019 printed crescendo/diminuendo hairpin (Score.hairpins). */
        const val HAIRPIN_KIND: String = "hairpin"

        /** RFC-2026-023 printed technique text + dashes + end tick (Score.technique_texts). */
        const val TECHNIQUE_TEXT_KIND: String = "technique_text"

        /** 调号/拍号的 kind（L-D6j；契约 `Glyph.kind` 是开放字符串）。 */
        const val KEY_SIGNATURE_KIND: String = "key_signature"
        const val TIME_SIGNATURE_KIND: String = "time_signature"

        /** 临时记号的 kind（契约 `Glyph.kind` 是开放字符串；L-D6a）。 */
        const val ACCIDENTAL_KIND: String = "accidental"

        /** 符干/符尾/符杠的 kind（契约 `Glyph.kind` 示例里已有；L-D6b）。 */
        const val STEM_KIND: String = "stem"
        const val FLAG_KIND: String = "flag"
        const val BEAM_KIND: String = "beam"

        /** 六线谱自身的节奏字形（开放 kind；与五线谱侧区分，避免被当成 staff-side 越界）。 */
        const val TAB_STEM_KIND: String = "tab_stem"
        const val TAB_FLAG_KIND: String = "tab_flag"
        const val TAB_BEAM_KIND: String = "tab_beam"

        /** TAB 节奏符干长度（space）：用户反馈六线谱下方的节奏线过长，固定为 2.6。 */
        const val TAB_STEM_LENGTH_SPACES: Double = 2.6

        /** TAB 符尾相对五线谱符尾字形的缩放比；同步缩短 TAB 节奏区的纵向覆盖。 */
        const val TAB_FLAG_SCALE: Double = 0.60

        /** TAB 符尾上卷时，回到末弦数字盒下方所需的额外净空（space）。 */
        const val TAB_FLAG_CLEARANCE_SPACES: Double = 0.25

        /** 通用符尾缩放前缀（`scale:<千分比>:<语义 token>`）；TAB 符尾使用。 */
        const val FLAG_SCALE_PREFIX: String = "scale:"

        /** 附点的 kind（L-D6d；契约 `Glyph.kind` 是开放字符串）。 */
        const val DOT_KIND: String = "dot"

        /** 三连音 `3` 的 kind（整改 A-2；契约 `Glyph.kind` 是开放字符串）。 */
        const val TUPLET_KIND: String = "tuplet"

        /** 符头/休止的 kind：把位号必须避开它们的包围盒。 */
        const val NOTEHEAD_KIND: String = "notehead"
        const val REST_KIND: String = "rest"

        /** 装饰音斜杠的 kind 与符头缩放 token 前缀（L-D6g）。 */
        const val GRACE_SLASH_KIND: String = "grace_slash"
        const val GRACE_SCALE_PREFIX: String = "grace:"

        /** 印刷演奏法 tenuto 的 kind 与几何常量（RFC-2026-016，单位 space）。 */
        const val ARTICULATION_KIND: String = "articulation"
        const val TENUTO_WIDTH_SPACES: Double = 1.70
        const val TENUTO_THICKNESS_SPACES: Double = 0.16
        const val TENUTO_GAP_SPACES: Double = 0.22

        /** RFC-2026-020 printed accent (>) glyph box, in spaces. */
        const val ACCENT_WIDTH_SPACES: Double = 1.00
        const val ACCENT_HEIGHT_SPACES: Double = 0.65

        /** 两条加线「同一个线位」的判据（逻辑 px）：1e-9 远小于线距，只吃掉浮点噪声。 */
        const val LEDGER_LINE_SAME_Y_EPSILON: Double = 1e-9

        /** 斜率小于 1/1000 px/px 时按水平处理，避免无意义的 token。 */
        const val BEAM_SLOPE_EPSILON: Double = 1e-3
    }
}

/** L-D6i：待定位的力度记号（x 中心、文本、锚定事件）；y 由整行 pima 的最低点决定。 */
private data class PendingDynamic(
    val x: Double,
    val text: String,
    val eventLinearIndex: LinearIndex?,
)
