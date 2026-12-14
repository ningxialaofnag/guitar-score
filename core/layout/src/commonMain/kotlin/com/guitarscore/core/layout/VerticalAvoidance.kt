package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LinearIndex
import kotlin.math.abs

/*
 * 纵向避让（T-0301）：同一列（同一个 `event_x`）上的标记不得互相压住，且**只许改 y**。
 *
 * 横向坐标是 F-04 的唯一来源，分配器连读都不读 `x`（[GlyphDraft.x] 原样抄进 Glyph）；
 * 避让的输入只有「锚点 y + 字形盒高 + 优先级」，输出只有「新 y 或丢弃」。
 *
 * # 一、七级优先级
 *
 * 方案（`docs/architecture.md` 第 20 章「双谱表对齐」）只写了「按优先级避让；纵向分层」，
 * 没有给出七级的完整定义；`docs/handoff/layout-skeleton.md` §7.1 也只写到「圈号/字母会压
 * 品位数字」。所以这里的七级由本卡按**可读性损失的递增顺序**排定并写死
 * （[VerticalPriority]）：
 *
 * | 级 | 内容 | 为什么在这一级 |
 * |---|---|---|
 * | 1 | 符头、谱线、加线（含小节线） | 承载音高与弦位。动它 = 直接把音画错，任何避让都不许碰 |
 * | 2 | 临时记号、调号、拍号、谱号 | 决定「这个音怎么读」。它们与符头/谱线绑定（临时记号必须贴着符头、谱号必须落在 G 线上），一挪就改变读法 |
 * | 3 | 延音线、连音线 | 两个端点是已定位的符头；弧线只在两点之间，端点一动就指向别的音 |
 * | 4 | 品位数字 | 六线谱的核心信息。丢了读者不知道弹几品，而且它是「这个音在哪根弦」的唯一锚点，必须**居中在弦线上** |
 * | 5 | 左手手指圈号 ⓵⓶⓷⓸ | 重要但可省：教材/乐谱在拥挤处省略左手标记是通行做法，读者还能从把位与上下文推断 |
 * | 6 | 右手 pima | 演奏法提示，比左手更可省：大量版本根本不标右手；而且它远离弦线（在下方），挤占的是右手区 |
 * | 7 | 其他装饰（力度、速度、表情） | 与具体音高无关，可以挪到行外、可以省略 |
 *
 * 判据一句话：**越靠上，丢了越接近「弹错」；越靠下，丢了只是「信息少一点」。**
 * 低优先级给高优先级让路；同级之间按距离就近错开。
 *
 * 第 1–3 级在本卡里**不可移动**（`movable = false`），它们只作为「不许压到」的固定物；
 * 当前 [GlyphFactory] 也还没有产出 2、3、7 级的字形（临时记号/延音线/力度都没有），
 * 但映射表已经写死在 [VerticalPriority.of]，将来新增 kind 时按表登记即可，算法不用改。
 *
 * # 二、纵向方向约定（本卡按古典吉他谱惯例定下来）
 *
 * - **品位数字：居中在弦线上**（渲染层在数字背后断开弦线，见 `docs/handoff/renderer.md` §3.1）。
 *   不放在某一侧：它是弦的「属性」，离开弦线就读不出是哪根弦。
 * - **左手圈号：弦线之上**。左手在指板一侧，谱面上就是弦线上方；它的默认盒（中心在弦线上
 *   方 1.25 space）与自己的品位数字盒本来就重叠 0.05 space，所以每一次都会被错开一点点，
 *   一旦相邻弦也挤，它可以继续向上让。
 * - **右手 pima：弦线之下**。右手在音的「演奏侧」，谱面上是弦线下方；
 *   `LayoutRules.system_padding_bottom_spaces` 的注释本来就写着「用于右手标记/踏板」——
 *   这条方向不是本卡发明的，是 T-0207 已经留在规则里的约定（交接单 §7.1 同样写明
 *   「左手圈号画在弦线上方 1.25 space、右手字母在下方 1.25 space」），本卡沿用并把它变成
 *   可避让的约束。
 *
 * 于是同一根弦上三者的默认顺序是：**圈号（上）— 品位数字（中）— pima（下）**，
 * 与「左手在指板侧、右手在演奏侧」的物理直觉一致，也让左右手标记分居弦线两侧，
 * 不会同时抢同一块空白。
 *
 * # 三、算法：三段固定顺序，没有「差不多」的启发式
 *
 * 每一列（同一 `event_x` 上的全部事件字形）独立求解：
 *
 * 1. **定序**：按 `(优先级 rank 升序, 锚点 y 升序, 列内发射序号升序)` 排。高优先级先占位；
 *    同级里靠上的先占位（先到者不动，后来者错开）；发射序号保证完全同位置时也有确定顺序。
 * 2. **候选位置**：锚点本身，加上「每个已放置字形盒的正上方、正下方」。
 *    这些位置是**完备**的：一个盒子的纵坐标若要避开一组盒子，移动量只需小到刚好
 *    擦过其中某一个的边界，所以候选集就是这些边界点（不是贪心地一格格挪）。
 * 3. **选择**：在候选里挑「与锚点位移最小」的那个；位移相同（上下都空）时，
 *    pima 取下方、其余取上方（见 [VerticalAvoidance.prefersUpward]）——否则同一输入可能
 *    因比较顺序输出两个不同结果。没有候选可选时按第 5 节丢弃。
 *
 * 不重叠用**字形包围盒**判定：`A.top < B.bottom && B.top < A.bottom` 即相交，边界相接算不重叠。
 * 盒子的 `height` 就是字号（渲染层按它设字号），所以按盒算比按墨迹算更保守——宁可多留一点空。
 *
 * # 四、边界与上限
 *
 * 合法纵向带（每行固定）：
 *
 * ```
 * band_top    = staff_bottom + staff_line_thickness/2      ← 不许压到最后一条五线谱线
 * band_bottom = tab_bottom   + system_padding_bottom       ← 六线谱下方留白，本来就留给右手标记
 * ```
 *
 * 上界是「不许进五线谱区」：符头/谱线的优先级最高，标记可以在带内上下错开，
 * 但不许越过这条线挤进五线谱区。
 * 下界是 `LayoutRules.system_padding_bottom_spaces`（默认 2 space），落在这段留白里不会碰到
 * 下一行（下一行的内容还要再往下 3 space 的 `system_padding_top_spaces`）。
 *
 * 位移上限：[LayoutRules.marker_max_displacement_spaces]（默认 4 space ≈ 两根弦的间距）。
 * 它管的是「别为了避让跑到离自己的弦两丈远」——带只保证不出这一行，上限保证不出这一列。
 *
 * # 五、丢弃与记账
 *
 * 一个标记在「带内 + 位移上限内」找不到空位就**丢弃**（不是抛异常、不是硬挤），
 * 记进 [AvoidanceLedger]，最后汇总成 [AvoidanceReport]（`ScoreLayoutResult.avoidance`）。
 * 丢弃原因三选一：[AvoidanceDropReason.BAND_EXHAUSTED]（带内没有空位）、
 * [AvoidanceDropReason.DISPLACEMENT_LIMIT]（空位存在但超上限）、
 * [AvoidanceDropReason.PRIORITY_YIELD]（本列已有更高优先级标记没放下，它不再占位）。
 *
 * **丢弃顺序是严格按优先级的**：高优先级先放，放不下的先丢；一旦本列有某个优先级丢过，
 * 比它更低优先级的标记即使还有空位也不再放（记 `PRIORITY_YIELD`）。这样「同一列里
 * 不可能出现丢了高优先级、却印了低优先级」——这条不变式是测试钉的
 * （`LayoutAvoidanceTest.extreme_crowding_drops_lowest_priority_and_records_it` 断言
 * `kept.max(rank) <= dropped.min(rank)`）。
 * 代价是极端拥挤时（例如六音和弦每音都带圈号+pima）低优先级会被整类丢光；这是
 * 「低优先级给高优先级让路」的直接后果，比「信息多但优先级倒挂」更可解释。
 *
 * # 六、为什么只做列内避让，不做列间
 *
 * 相邻两列的 `event_x` 至少相差 `minimum_note_spacing_spaces`（2 space，断行与两端对齐
 * 只会把它变大），而字形宽度的上界是 `max(left_finger 盒宽 = 字号 1.3 space,
 * fret_number 宽 = 位数 × 0.62 space)`。3 位品位数字（≥100 品）也只有 1.86 space < 2 space，
 * 两个盒子的半宽之和小于列间距，所以**不同列的字形在横向上不可能相交**，
 * 列内求解就是全页无重叠的充分条件（测试用整 system 的两两相交断言钉住这条推理）。
 * 这条推理依赖 [LayoutRules.minimum_note_spacing_spaces] ≥ 字形最大宽度；缩小最小间距时
 * 必须重新评估。
 *
 * # 七、与相邻模块的交界（写清楚，免得下一个人猜）
 *
 * - **只改 y**：`x / width / text / event_linear_index / kind` 全部原样带出，
 *   所以「字形中心 = event_x」的断言不受影响（F-04）。
 * - **符头/休止符/加线当障碍（T-0303 起）**：它们属于第 1 级、绝不移动，但**落在标记带里时**
 *   必须当固定障碍，让标记绕开（[VerticalPriority.blocksMarkers]）。T-0301 当时把它们完全
 *   当空气，理由是「符头若因上游 bug 落进六线谱区，把品位数字推离弦线比让它们重叠更坏」，
 *   教训是「修上游、不是在排版层把字母挪开」。T-0303 的前提变了：八度已修（`91d5e5e`），
 *   低音区（C4/A3/G3）**按记谱本来就该**落在五线谱末线下方，那里正是标记带的上沿——
 *   不是 bug，是正常音域。此时让圈号压住符头/加线才是真的画错，所以改为让路。
 *   结构线（谱线/弦线/小节线/谱号）仍然不算障碍：品位数字必须**居中在弦线上**，
 *   把它推开就读不出是哪根弦（渲染层在数字背后断线，见 `renderer.md` §3.1）。
 * - **不改数量以外的结构**：除丢弃外，字形顺序与发射顺序一致，`glyph_id` 按最终顺序编号。
 */

/**
 * 七级纵向优先级。`rank` 越小越优先；[movable] 表示这类字形是否参与本卡的纵向分配。
 *
 * 依据与逐级理由见文件头 KDoc。级别 1–3 当前不可移动：它们是「已定位的锚」，
 * 低优先级只能绕着它们走；其中 2、3、7 级当前还没有产出。
 */
internal enum class VerticalPriority(
    val rank: Int,
    val movable: Boolean,
) {
    /** 第 1 级：符头、谱线、加线、小节线（休止符按符头同级处理）——绝对不能动。 */
    NOTEHEAD_AND_STAFF(1, movable = false),

    /** 第 2 级：临时记号、调号、拍号、谱号——与符头/谱线绑定，不能挪。 */
    ACCIDENTAL_AND_SIGNATURE(2, movable = false),

    /** 第 3 级：延音线、连音线——端点是已定位的符头，弧线不能独立移动。 */
    TIE_AND_SLUR(3, movable = false),

    /** 第 4 级：品位数字——六线谱核心信息，居中在弦线上。 */
    FRET_NUMBER(4, movable = true),

    /** 第 5 级：左手手指圈号——弦线之上。 */
    LEFT_FINGER(5, movable = true),

    /** 第 6 级：右手 pima——弦线之下。 */
    RIGHT_FINGER(6, movable = true),

    /** 第 7 级：其他装饰（力度、速度、表情）——可以挪可以省。 */
    DECORATION(7, movable = true),
    ;

    companion object {
        /**
         * 字形 kind → 优先级。只认契约 `Glyph.kind` 里已有的名字（渲染层也对这套名字开关），
         * 认不出的返回 null（分配器原样保留、不移动——宁可不动，也不要凭猜测挪一个未知字形）。
         */
        fun of(kind: String): VerticalPriority? = when (kind) {
            "notehead", "rest", "staff_line", "string_line", "barline", "ledger_line" -> NOTEHEAD_AND_STAFF
            "clef", "accidental" -> ACCIDENTAL_AND_SIGNATURE
            "tie", "slur" -> TIE_AND_SLUR
            "fret_number" -> FRET_NUMBER
            "left_finger" -> LEFT_FINGER
            "right_finger" -> RIGHT_FINGER
            "other" -> DECORATION
            else -> null
        }

        /**
         * 这个不可移动的字形是不是**标记必须让路的障碍**（T-0303）。
         *
         * - `notehead` / `rest` / `ledger_line`：落在谱面事件位置上的**实心小盒**。它们进了
         *   标记带（低音区就是这种情况）就必须当障碍——否则圈号会画在符头/加线上，
         *   低音区的音高反而更读不出来。这正是「第 1 级不可移动、其他标记给它让路」的落点。
         * - `staff_line` / `string_line` / `barline` / `clef`：**贯穿整行/整列的结构线**。
         *   品位数字本来就居中在弦线上（渲染层在数字背后断开弦线，`renderer.md` §3.1），
         *   小节线也不该把数字推开；把它们当障碍会把每一个标记都挤走。所以它们不算障碍。
         *
         * 判据按 kind 而不是按优先级：同属第 1 级的字形里，「实心盒」与「结构线」的
         * 避让语义相反，这一条无法用 rank 表达。
         */
        fun blocksMarkers(kind: String): Boolean = when (kind) {
            "notehead", "rest", "ledger_line" -> true
            else -> false
        }
    }
}

/** 丢弃原因。三个都记账，测试与排查都靠它。 */
internal enum class AvoidanceDropReason {
    /** 带内没有任何空位（上、下都放不下）。 */
    BAND_EXHAUSTED,

    /** 有空位，但位移超过 [LayoutRules.marker_max_displacement_spaces]。 */
    DISPLACEMENT_LIMIT,

    /** 本列已有更高优先级标记没放下，按「低优先级让路」不再占位。 */
    PRIORITY_YIELD,
}

/** 一条丢弃记录。字段够定位到「哪一行、哪一列、哪个字形」，不存多余信息。 */
internal data class DroppedMarker(
    val system_index: Int,
    /** 本列在该 system 内的下标（从 0 起）。 */
    val column_offset: Int,
    val kind: String,
    val priority: VerticalPriority,
    val text: String?,
    val event_linear_index: LinearIndex?,
    val reason: AvoidanceDropReason,
)

/**
 * 一次 `build` 的避让汇总（`ScoreLayoutResult.avoidance`）。**不是契约字段**，
 * 是给测试、诊断与「极端拥挤时丢了多少」的记账用。
 */
internal class AvoidanceReport(
    /** 成功放置的标记数（含不需要移动的）。 */
    val placed_count: Int,
    /** 被丢弃的标记，按丢弃顺序排列。 */
    val dropped_markers: List<DroppedMarker>,
    /** 本次 `build` 里单个标记的最大纵向位移（逻辑像素，0 表示一个都没动）。 */
    val max_displacement_px: Double,
    /**
     * 避让本身的耗时（纳秒）：含逐列求解与「留下的草稿并入字形表」，不含草稿发射。
     * 每行只在阶段二前后各取一次单调时钟，所以没有「每列两次时钟调用」的开销。
     * 诊断用，不是预算判据（预算判据是 `build_elapsed_nanos`）。
     */
    val elapsed_nanos: Long,
) {
    val dropped_count: Int get() = dropped_markers.size

    /** 丢弃数按优先级分组（排查「哪一类被丢得最多」）。 */
    val dropped_by_priority: Map<VerticalPriority, Int> =
        dropped_markers.groupingBy { it.priority }.eachCount()

    val elapsed_millis: Double get() = elapsed_nanos.toDouble() / 1_000_000.0
}

/**
 * 避让记账本：一次 `build` 一个实例，`GlyphFactory` 往里写，`ScoreLayoutEngine` 最后
 * `toReport()`。刻意做成可变对象——它是**单次构建的作用域**，不跨 build 复用。
 */
internal class AvoidanceLedger {
    private val dropped = ArrayList<DroppedMarker>()
    private var placed = 0
    private var maxDisplacement = 0.0
    private var elapsedNanos = 0L

    fun recordPlaced(displacement_px: Double) {
        placed++
        if (displacement_px > maxDisplacement) maxDisplacement = displacement_px
    }

    fun recordDropped(marker: DroppedMarker) {
        dropped.add(marker)
    }

    fun addElapsed(nanos: Long) {
        elapsedNanos += nanos
    }

    fun toReport(): AvoidanceReport = AvoidanceReport(
        placed_count = placed,
        dropped_markers = dropped.toList(),
        max_displacement_px = maxDisplacement,
        elapsed_nanos = elapsedNanos,
    )
}

/**
 * 事件字形草稿：发射阶段只算「它想待在哪」，id 由装配阶段按最终顺序给。
 *
 * 为什么要中间类型：避让会**丢弃**字形，id 必须按「留下之后」的顺序连续编号；
 * 先发 id 再丢弃会留下空洞，事后补号又要把整个 system 的字形 copy 一遍。
 * 草稿是可变 `y` 的普通类，避让直接改它，[toGlyph] 只在最后调用一次。
 */
internal class GlyphDraft(
    val kind: String,
    val x: Double,
    var y: Double,
    val width: Double,
    val height: Double,
    val text: String?,
    val event_linear_index: LinearIndex?,
) {
    fun toGlyph(glyphId: String): Glyph = Glyph(
        glyph_id = glyphId,
        kind = kind,
        x = x,
        y = y,
        width = maxOf(0.0, width),
        height = maxOf(0.0, height),
        text = text,
        event_linear_index = event_linear_index,
    )
}

/**
 * 单列纵向分配器。无状态（只持有规则），可被一次 `build` 里所有列共享。
 *
 * 算法、优先级、方向约定、上限与丢弃规则全部写在文件头 KDoc 里；
 * 这里只有执行细节。**不读 `x`、不改 `x`**。
 */
internal class VerticalAvoidance(private val rules: LayoutRules) {

    /**
     * 对一列的草稿做纵向分配，返回「保序、可能变短」的新列表。
     *
     * @param column 本列的全部事件字形草稿（含不可移动的符头/休止符）。
     * @param bandTop 合法纵向带上界（含）。
     * @param bandBottom 合法纵向带下界（含）。
     */
    fun resolve(
        column: List<GlyphDraft>,
        systemIndex: Int,
        columnOffset: Int,
        bandTop: Double,
        bandBottom: Double,
        ledger: AvoidanceLedger,
    ): List<GlyphDraft> {
        val capPx = rules.marker_max_displacement_spaces * rules.space_px
        val priorities = arrayOfNulls<VerticalPriority>(column.size)
        for (index in column.indices) {
            priorities[index] = VerticalPriority.of(column[index].kind)
        }

        val order = column.indices
            .filter { priorities[it]?.movable == true }
            .sortedWith(
                compareBy(
                    { priorities[it]!!.rank },
                    { column[it].y },
                    { it },
                ),
            )
        if (order.isEmpty()) return column

        // 先把「不可移动且是实心盒」的字形（符头/休止符/加线，T-0303）按固定障碍放进占位表：
        // 标记必须绕开它们。落在带外的不用登记——带内的候选位置不可能与带外的盒子相交。
        // 结构线（谱线/弦线/小节线/谱号）不登记，理由见 [VerticalPriority.blocksMarkers]。
        val placed = ArrayList<PlacedBox>(order.size + column.size)
        for (index in column.indices) {
            val priority = priorities[index] ?: continue
            if (priority.movable) continue
            val draft = column[index]
            if (!VerticalPriority.blocksMarkers(draft.kind)) continue
            val top = draft.y
            val bottom = top + draft.height
            if (bottom <= bandTop || top >= bandBottom) continue
            placed.add(PlacedBox(top = top, bottom = bottom))
        }

        val kept = BooleanArray(column.size) { true }
        // 本列「已经丢过的最小 rank」（= 丢过的最高优先级）。更低的标记不再占位。
        var yieldThreshold = Int.MAX_VALUE

        for (index in order) {
            val draft = column[index]
            val priority = priorities[index]!!
            if (priority.rank > yieldThreshold) {
                kept[index] = false
                ledger.recordDropped(
                    droppedMarker(systemIndex, columnOffset, draft, priority, AvoidanceDropReason.PRIORITY_YIELD),
                )
                continue
            }

            val slot = findSlot(
                anchorTop = draft.y,
                height = draft.height,
                prefersUpward = prefersUpward(priority),
                placed = placed,
                bandTop = bandTop,
                bandBottom = bandBottom,
                capPx = capPx,
            )
            val top = slot.top
            if (top == null) {
                kept[index] = false
                val reason = if (slot.freeInsideBand) {
                    AvoidanceDropReason.DISPLACEMENT_LIMIT
                } else {
                    AvoidanceDropReason.BAND_EXHAUSTED
                }
                ledger.recordDropped(droppedMarker(systemIndex, columnOffset, draft, priority, reason))
                yieldThreshold = minOf(yieldThreshold, priority.rank)
                continue
            }

            val displacement = abs(top - draft.y)
            draft.y = top
            placed.add(PlacedBox(top = top, bottom = top + draft.height))
            ledger.recordPlaced(displacement)
        }

        if (kept.all { it }) return column
        return column.filterIndexed { index, _ -> kept[index] }
    }

    /** 一次放置尝试的结果。`freeInsideBand` 用来区分「带内没空位」与「空位超了位移上限」。 */
    private class SlotResult(val top: Double?, val freeInsideBand: Boolean)

    private fun findSlot(
        anchorTop: Double,
        height: Double,
        prefersUpward: Boolean,
        placed: List<PlacedBox>,
        bandTop: Double,
        bandBottom: Double,
        capPx: Double,
    ): SlotResult {
        var best: Double? = null
        var bestDisplacement = Double.MAX_VALUE
        var freeInsideBand = false

        // 候选：锚点 + 每个已放置盒的正上方 / 正下方。完备性论证见文件头 KDoc 第 3 节。
        for (slot in 0..placed.size * 2) {
            val candidate = when {
                slot == 0 -> anchorTop
                slot % 2 == 1 -> placed[slot / 2].top - height
                else -> placed[slot / 2 - 1].bottom
            }
            if (candidate < bandTop - EPSILON || candidate + height > bandBottom + EPSILON) continue
            if (placed.any { overlaps(candidate, height, it) }) continue
            freeInsideBand = true
            val displacement = abs(candidate - anchorTop)
            if (displacement > capPx + EPSILON) continue
            if (displacement < bestDisplacement - EPSILON) {
                best = candidate
                bestDisplacement = displacement
            } else if (abs(displacement - bestDisplacement) <= EPSILON) {
                // 距离相同（上下都空）：按「偏好方向」定死，保证同输入同输出。
                val current = best
                if (current != null && (if (prefersUpward) candidate < current else candidate > current)) {
                    best = candidate
                }
            }
        }
        return SlotResult(best, freeInsideBand)
    }

    private fun droppedMarker(
        systemIndex: Int,
        columnOffset: Int,
        draft: GlyphDraft,
        priority: VerticalPriority,
        reason: AvoidanceDropReason,
    ): DroppedMarker = DroppedMarker(
        system_index = systemIndex,
        column_offset = columnOffset,
        kind = draft.kind,
        priority = priority,
        text = draft.text,
        event_linear_index = draft.event_linear_index,
        reason = reason,
    )

    private class PlacedBox(val top: Double, val bottom: Double)

    companion object {
        /**
         * 浮点比较容差。只用于「带边界 / 位移上限 / 距离相等」这类**允许恰好相等**的判断；
         * 重叠判断不用容差——边界相接必须算不重叠，否则「错开整整一个字高」会被判成冲突。
         */
        const val EPSILON: Double = 1e-9

        /**
         * 距离相同时的偏好方向：pima 继续向下，其余向上。
         *
         * 理由：pima 的本职区域在弦线下方，向下错开不会侵占品位数字；而左手圈号与品位数字
         * 的默认区域在弦线上方/弦线上，向上错开更符合「不挡品位数字」的读谱习惯。
         */
        fun prefersUpward(priority: VerticalPriority): Boolean =
            priority != VerticalPriority.RIGHT_FINGER

        private fun overlaps(top: Double, height: Double, box: PlacedBox): Boolean =
            top < box.bottom && box.top < top + height
    }
}
