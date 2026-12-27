package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.SystemLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * 延音线 / 连音线弧（L-D6c）。
 *
 * ## 为什么在引擎层追加字形
 *
 * 弧的端点要连到「两端的符头」，而且连音线允许跨 system（行尾/行首半弧）。
 * `GlyphFactory` 一次只看得见一个 system；要跨行连线，必须先拿到所有 system 的
 * 音符位置。于是引擎先完成逐 system 排版，再把全局收集到的音符锚点交给本文件，
 * 按 system 追加 `tie` / `slur` 字形。已有字形的顺序、id 与几何都不受影响。
 *
 * ## 几何编码
 *
 * 契约 `Glyph` 只有 x/y/width/height/text，没有曲线控制点字段。为了不改契约，
 * 弧仍用 glyph 盒表示：
 *
 * - `x/width`：弧的水平跨度（左右端点）；
 * - `y/height`：二次贝塞尔曲线的包围盒；
 * - `text`：`"u:<左端点分数>:<右端点分数>"` 或 `"d:..."`，分数是端点 y 在 glyph
 *   高度内的千分比（0..1000），`u` 表示向上拱、`d` 表示向下拱。
 *
 * 控制点固定在盒的水平中点，并在 `u` 时取盒顶、`d` 时取盒底。这样渲染层只读
 * 字形就能重建曲线，且排版层的纵坐标仍只有这一份（没有第二套 y 来源）。
 * 二次贝塞尔曲线在 t=0.5 处相对端点中点最多凸出 `bulge`；`u` 时控制点取
 * `min(端点) - 2*bulge`，因此同一个 `bulge` 就是视觉上的拱高。
 *
 * ## 方向
 *
 * 延音线与连音线的拱向默认「符干的反方向」：符干向上时弧在下面、符干向下时弧在
 * 上面；全音符没有符干，沿用所在列的默认方向（中线以下向上 → 弧在下面）。
 * 连音线整条按起点事件的符干方向取拱向，暂不按端点逐段换向。
 * 这是吉他谱的常用排法，也是本批避免与符干/符尾相撞的最小规则。
 *
 * ## 跨行
 *
 * 同一 system 内：从起点符头右缘连到终点符头左缘，端点 y 各加一个
 * [LayoutRules.arc_endpoint_offset_spaces] 的拱向偏移。
 * 不同 system：起点行从起点符头连到该行谱线右端，终点行从该行谱线左端连到终点
 * 符头，中间经过的行各画一条跨整行的弧。半弧的 y 使用本行谱表上的音符高度，
 * 中间行的相对高度在两端之间线性过渡。这样跨行连音线不会丢弧，也不需要让
 * 断行算法回头修改。
 *
 * 行尾的最后一个符头中心**正好在系统右边界上**（两端对齐强制最后列落到右边界），
 * 所以从最后一个符头右缘到行尾没有空间。本批用
 * [LayoutRules.arc_min_span_spaces] 给跨行半弧保底水平跨度，宁可让弧略微越出谱线，
 * 也不让起点半弧消失。
 *
 * ## 限制
 *
 * - 弧盒已参与 L-D6h 的上/下留白与 staff↔tab gap 实测（L-D6c 补记，ADR-067），
 *   但仍不进入 `VerticalAvoidance` 的避让搜索：不会移动把位号、pima、圈号或品位数字；
 * - 同侧（同为上拱或同为下拱）的弧重叠时，按**跨度从短到长**处理：较长的弧增大
 *   拱高、向拱向让开已经放好的较短弧，端点仍贴符头（L-D6c 补记二）。这是「按弧长
 *   排外面」的确定性规则，不是完整制谱避让：异侧弧互不影响；只为样本点上的净空
 *   负责；达到 [LayoutRules.arc_stack_max_shift_spaces] 后保留剩余重叠；
 * - 半弧用本端音符高度，跨行后的绝对屏幕高度不连续（本来分属不同 system）；
 * - 连音线按 `Score.slurs` 画；事件上的 `slur_ids` 只作为契约引用，不重复生成弧；
 * - 不画 S 形/波浪形连线，不按连音种类（击弦/勾弦/滑音）改变形状。
 */

internal const val TIE_ARC_KIND: String = "tie"
internal const val SLUR_ARC_KIND: String = "slur"
/** RFC-2026-015：印刷滑音/滑奏线的直线字形（不是弧）。 */
internal const val GLISSANDO_ARC_KIND: String = "glissando"

/** 一个可作弧端点的音符在页面上的位置。 */
internal data class ArcNoteAnchor(
    val systemIndex: Int,
    val x: Double,
    /** 符头中心 y（页面逻辑坐标，向下为正）。 */
    val centerY: Double,
    /** 本列符干方向；没有音符的列为 null。 */
    val direction: StemDirection?,
    val linearIndex: Int?,
    /**
     * 弧端点距离 x 中心的水平半径。五线谱弧用半个符头宽；六线谱弧用品位数字
     * 文本宽度的一半（L-D15）。null 时沿用五线谱的半个符头宽，保持旧行为。
     */
    val endpointHalfWidthPx: Double? = null,
)

/** 一个 system 的弧所需的横向边界与谱表顶。 */
internal data class ArcSystemGeometry(
    val staffTop: Double,
    /** 行首半弧的起点：谱线左端（谱号之前）。 */
    val leftBoundaryX: Double,
    /** 行尾半弧的终点：谱线实际结束处（末尾系统随 trailing barline 收缩）。 */
    val rightBoundaryX: Double,
)

/** 一条待画的弧（两端音符）。 */
internal data class ArcLink(
    val kind: String,
    val fromNoteId: String,
    val toNoteId: String,
    /** 六线谱侧的技术字母（H/P/sl.）；延音线或普通连音为 null。 */
    val label: String? = null,
)

/** 还没分配 glyph_id 的弧字形。 */
private data class ArcGlyphSpec(
    val kind: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val text: String,
    val eventLinearIndex: Int?,
)

/**
 * 错层前的弧：保留端点与当前拱高，供同 system 的重叠弧判断与加高使用。
 *
 * 与 [ArcGlyphSpec] 分开是因为弧盒已经丢掉了「拱高」这个参数（文本里只有端点分数），
 * 错层只能在这一步增大 `bulge`；端点 y 始终不变，所以弧仍然连在两侧符头上。
 */
private data class ArcDraft(
    val kind: String,
    val fromX: Double,
    val toX: Double,
    val fromY: Double,
    val toY: Double,
    val above: Boolean,
    val bulge: Double,
    val eventLinearIndex: Int?,
    /** 六线谱侧只画一次的技法字母；五线谱侧与非标技连音为 null。 */
    val label: String? = null,
) {
    val span: Double get() = toX - fromX

    /** 曲线在自身参数 t 处的高度。控制点 x 固定在两端中点，故 x(t) 对 t 线性。 */
    fun yAt(t: Double): Double {
        val controlY = arcControlY(fromY, toY, above, bulge)
        val inverse = 1.0 - t
        return inverse * inverse * fromY + 2.0 * t * inverse * controlY + t * t * toY
    }
}

/**
 * 从排版列里收集弧请求：
 *
 * - 延音线：同一 `tie_group_id` 的事件按印刷顺序排列，若相邻两项满足
 *   `a.is_tie_start` 且 `b.is_tie_stop`，则 a→b 一条弧；中间事件（同时是终点与
 *   起点）自然产生相邻两段；组内缺端点时不猜。
 * - 连音线：直接取 `Score.slurs`。端点 note_id 不存在的弧在几何阶段跳过。
 */
internal fun arcLinks(columns: List<LayoutColumn>, score: Score): List<ArcLink> {
    val links = ArrayList<ArcLink>()
    val tieMembers = LinkedHashMap<String, MutableList<LayoutEvent>>()
    for (column in columns) {
        for (event in column.events) {
            val group = event.tie_group_id ?: continue
            tieMembers.getOrPut(group) { ArrayList() }.add(event)
        }
    }
    for (members in tieMembers.values) {
        for (index in 0 until members.size - 1) {
            val start = members[index]
            val stop = members[index + 1]
            if (start.source.tie?.is_tie_start == true &&
                stop.source.tie?.is_tie_stop == true &&
                start.note_id != stop.note_id
            ) {
                links.add(ArcLink(TIE_ARC_KIND, start.note_id, stop.note_id))
            }
        }
    }
    for (glissando in score.glissandos) {
        if (glissando.from_note_id != glissando.to_note_id) {
            links.add(ArcLink(GLISSANDO_ARC_KIND, glissando.from_note_id, glissando.to_note_id))
        }
    }
    for (slur in score.slurs) {
        if (slur.from_note_id != slur.to_note_id) {
            val label = when (slur.kind) {
                SlurKind.HAMMER_ON -> "H"
                SlurKind.PULL_OFF -> "P"
                SlurKind.SLIDE -> "sl."
                SlurKind.LEGATO -> null
            }
            links.add(ArcLink(SLUR_ARC_KIND, slur.from_note_id, slur.to_note_id, label))
        }
    }
    return links
}

/**
 * 把所有弧追加到各 system 的字形末尾。返回的新列表在没有弧时原样返回 system，
 * 有弧时只复制受影响的 system；既有 glyph_id 不变。
 */
internal fun appendArcGlyphs(
    systems: List<SystemLayout>,
    score: Score,
    columns: List<LayoutColumn>,
    rules: LayoutRules,
    anchors: Map<String, ArcNoteAnchor>,
    geometries: List<ArcSystemGeometry>,
    /**
     * true = 六线谱自己的弧（L-D15）：输出 `tab_tie` / `tab_slur`，逐段画在
     * 六线谱上方的专用带里，并给 H/P/sl. 追加 `tab_technique` 字母。
     */
    tabSide: Boolean = false,
): List<SystemLayout> {
    val links = arcLinks(columns, score)
    if (links.isEmpty() || anchors.isEmpty()) return systems

    val space = rules.space_px
    val noteheadHalf = rules.notehead_width_spaces * space / 2.0
    val endpointOffset = rules.arc_endpoint_offset_spaces * space
    val draftsBySystem = HashMap<Int, MutableList<ArcDraft>>()

    fun add(systemIndex: Int, draft: ArcDraft) {
        // 与旧 arcSpec 的无效跨度判断保持一致：没有水平空间的弧不进入错层/字形。
        if (draft.toX <= draft.fromX) return
        draftsBySystem.getOrPut(systemIndex) { ArrayList() }.add(draft)
    }

    for (link in links) {
        val from = anchors[link.fromNoteId] ?: continue
        val to = anchors[link.toNoteId] ?: continue
        val fromGeometry = geometries.getOrNull(from.systemIndex) ?: continue
        val toGeometry = geometries.getOrNull(to.systemIndex) ?: continue
        val above = arcAbove(from, fromGeometry, rules, space)
        val bulge = (if (link.kind == TIE_ARC_KIND) {
            rules.tie_arc_bulge_spaces
        } else {
            rules.slur_arc_bulge_spaces
        }) * space
        val glissandoLine = link.kind == GLISSANDO_ARC_KIND
        val fromX = from.x + (from.endpointHalfWidthPx ?: noteheadHalf)
        val toX = to.x - (to.endpointHalfWidthPx ?: noteheadHalf)
        // 印刷滑音线连在两个符头中心之间，不按拱向偏移；其余弧仍按原规则。
        val fromY = if (glissandoLine) from.centerY else arcEndpointY(from, above, endpointOffset)
        val toY = if (glissandoLine) to.centerY else arcEndpointY(to, above, endpointOffset)

        if (from.systemIndex == to.systemIndex) {
            add(
                from.systemIndex,
                ArcDraft(
                    kind = if (tabSide) tabArcKind(link.kind) else link.kind,
                    fromX = fromX,
                    toX = toX,
                    fromY = fromY,
                    toY = toY,
                    above = above,
                    bulge = bulge,
                    eventLinearIndex = from.linearIndex,
                    label = if (tabSide) link.label else null,
                ),
            )
            continue
        }
        // 端点顺序异常（例如数据把 to 放在 from 之前）时不画，避免负宽度和错位弧。
        if (from.systemIndex > to.systemIndex) continue

        // 起点行：音符右缘 → 本行谱线右端。
        val minimumHalfWidth = rules.arc_min_span_spaces * space
        val startArcEndX = max(fromX + minimumHalfWidth, fromGeometry.rightBoundaryX)
        add(
            from.systemIndex,
            ArcDraft(
                kind = if (tabSide) tabArcKind(link.kind) else link.kind,
                fromX = fromX,
                toX = startArcEndX,
                fromY = fromY,
                toY = fromY,
                above = above,
                bulge = bulge,
                eventLinearIndex = from.linearIndex,
                label = if (tabSide) link.label else null,
            ),
        )
        // 中间行：整行左右边界。相对谱表高度在两端之间线性过渡。
        val relativeFrom = fromY - fromGeometry.staffTop
        val relativeTo = toY - toGeometry.staffTop
        val rowSpan = (to.systemIndex - from.systemIndex).coerceAtLeast(1)
        for (systemIndex in from.systemIndex + 1 until to.systemIndex) {
            val geometry = geometries.getOrNull(systemIndex) ?: continue
            val progress = (systemIndex - from.systemIndex).toDouble() / rowSpan
            val y = geometry.staffTop + relativeFrom + (relativeTo - relativeFrom) * progress
            add(
                systemIndex,
                ArcDraft(
                    if (tabSide) tabArcKind(link.kind) else link.kind,
                    geometry.leftBoundaryX,
                    geometry.rightBoundaryX,
                    y,
                    y,
                    above,
                    bulge,
                    null,
                ),
            )
        }
        // 终点行：行首（谱号后） → 目标符头左缘。
        add(
            to.systemIndex,
            ArcDraft(
                if (tabSide) tabArcKind(link.kind) else link.kind,
                toGeometry.leftBoundaryX,
                toX,
                toY,
                toY,
                above,
                bulge,
                to.linearIndex,
            ),
        )
    }

    if (draftsBySystem.isEmpty()) return systems
    return systems.map { system ->
        val drafts = draftsBySystem[system.system_index] ?: return@map system
        // 六线谱弧在专用带内不抬升：带高只按最大拱高留了一次，错层抬升会越出带。
        // 同侧重叠时保留重合，避免把六线谱上方的指法行/五线谱顶进去。
        val ordered = if (tabSide) drafts else staggerArcDrafts(drafts, rules, space)
        val extra = ArrayList<ArcGlyphSpec>(ordered.size)
        for (draft in ordered) {
            val spec = draft.toSpec() ?: continue
            extra.add(spec)
            if (tabSide) {
                val label = draft.label ?: continue
                val labelHeight = rules.tab_technique_label_height_spaces * space
                val labelWidth = label.length * rules.text_char_width_spaces * space
                val labelGap = rules.tab_marker_gap_font_heights * labelHeight
                val arcTop = if (draft.above) {
                    minOf(draft.fromY, draft.toY) - 2.0 * draft.bulge
                } else {
                    maxOf(draft.fromY, draft.toY) + 2.0 * draft.bulge
                }
                val centerX = (draft.fromX + draft.toX) / 2.0
                extra.add(
                    ArcGlyphSpec(
                        kind = TAB_TECHNIQUE_KIND,
                        x = centerX - labelWidth / 2.0,
                        y = arcTop + labelGap,
                        width = labelWidth,
                        height = labelHeight,
                        text = label,
                        eventLinearIndex = draft.eventLinearIndex,
                    ),
                )
            }
        }
        if (extra.isEmpty()) return@map system
        val glyphs = ArrayList<Glyph>(system.glyphs.size + extra.size)
        glyphs.addAll(system.glyphs)
        for (spec in extra) {
            glyphs.add(
                Glyph(
                    glyph_id = "s${system.system_index}-g${glyphs.size}",
                    kind = spec.kind,
                    x = spec.x,
                    y = spec.y,
                    width = spec.width,
                    height = spec.height,
                    text = spec.text,
                    event_linear_index = spec.eventLinearIndex,
                ),
            )
        }
        system.copy(glyphs = glyphs)
    }
}

/** 六线谱弧的开放 kind；五线谱仍用 [TIE_ARC_KIND] / [SLUR_ARC_KIND]。 */
internal fun tabArcKind(staffKind: String): String = when (staffKind) {
    TIE_ARC_KIND -> TAB_TIE_ARC_KIND
    else -> TAB_SLUR_ARC_KIND
}

/** 采样点数：用 17 个等距内点（跳过两端 5%）判断两条弧是否贴得太近。 */
private const val ARC_STACK_SAMPLE_COUNT: Int = 17

/** 端点附近 5% 不参与碰撞判断：两条弧在同一符头汇合是正常的，不能据此无限加高。 */
private const val ARC_STACK_ENDPOINT_MARGIN: Double = 0.05

/**
 * 同侧重叠弧错层。
 *
 * 处理顺序按水平跨度从短到长（等长时保持收集顺序），后来的弧视为更外侧的弧：
 * 如果它与已经放好的任意一条同侧弧在采样点上都不足 [LayoutRules.arc_stack_gap_spaces]，
 * 就增大自己的拱高，直到在那些采样点上往外让出净空。端点 `fromY/toY` 从不改动，
 * 所以弧仍然落在符头上；只改「拱多高」。最多额外增加
 * [LayoutRules.arc_stack_max_shift_spaces]；用尽后保留剩余重叠。
 *
 * 异侧弧、横向不相交的弧、无重叠的弧一律不参与，因此没有多条弧的谱面几何不变。
 */
private fun staggerArcDrafts(
    drafts: List<ArcDraft>,
    rules: LayoutRules,
    space: Double,
): List<ArcDraft> {
    if (drafts.size < 2) return drafts
    val gap = rules.arc_stack_gap_spaces * space
    val maxShift = rules.arc_stack_max_shift_spaces * space
    if (gap <= 0.0 || maxShift <= 0.0) return drafts

    val result = drafts.toMutableList()
    // 短弧先放、长弧后放：嵌套时长弧天然成为外侧；等长时按收集顺序，后者让路。
    val order = drafts.indices.sortedWith(compareBy({ drafts[it].span }, { it }))
    val placed = ArrayList<Int>(drafts.size)
    for (index in order) {
        var current = result[index]
        val baseBulge = current.bulge
        var passes = 0
        // 一次抬升后可能碰到另一条弧，因此反复检查已放好的弧直到稳定。
        while (passes <= placed.size) {
            var changed = false
            for (otherIndex in placed) {
                val needed = stackLiftNeeded(current, result[otherIndex], gap)
                if (needed <= 0.0) continue
                val remaining = maxShift - (current.bulge - baseBulge)
                if (remaining <= 1e-9) continue
                current = current.copy(bulge = current.bulge + min(needed, remaining))
                changed = true
            }
            if (!changed) break
            passes++
        }
        result[index] = current
        placed.add(index)
    }
    return result
}

/**
 * 如果 [current] 与 [other] 同侧且横向相交，并在任一采样点上间距小于 [gap]，
 * 返回把 [current] 向拱向抬到「在全部采样点上都比 [other] 外至少 gap」所需的
 * 最小拱高增量；否则返回 0。端点固定，只有控制点随拱高移动。
 */
private fun stackLiftNeeded(current: ArcDraft, other: ArcDraft, gap: Double): Double {
    if (current.above != other.above) return 0.0
    val left = maxOf(current.fromX, other.fromX)
    val right = minOf(current.toX, other.toX)
    if (right - left <= 1e-9) return 0.0

    var conflict = false
    var required = 0.0
    var samples = 0
    for (i in 1 until ARC_STACK_SAMPLE_COUNT) {
        val x = left + (right - left) * i / ARC_STACK_SAMPLE_COUNT
        val tCurrent = (x - current.fromX) / current.span
        val tOther = (x - other.fromX) / other.span
        if (tCurrent !in ARC_STACK_ENDPOINT_MARGIN..(1.0 - ARC_STACK_ENDPOINT_MARGIN)) continue
        if (tOther !in ARC_STACK_ENDPOINT_MARGIN..(1.0 - ARC_STACK_ENDPOINT_MARGIN)) continue
        val yCurrent = current.yAt(tCurrent)
        val yOther = other.yAt(tOther)
        if (abs(yCurrent - yOther) < gap) conflict = true
        val denominator = 4.0 * tCurrent * (1.0 - tCurrent)
        if (denominator <= 1e-9) continue
        val needed = if (current.above) {
            (yCurrent - yOther + gap) / denominator
        } else {
            (yOther - yCurrent + gap) / denominator
        }
        if (needed > required) required = needed
        samples++
    }
    if (!conflict || samples == 0) return 0.0
    return maxOf(0.0, required)
}

/**
 * 弧的拱向：符干的反方向；没有方向时按音符在谱表中的上下位置兜底
 * （中线以上取上面，类似默认符干向下）。
 */
private fun arcAbove(
    anchor: ArcNoteAnchor,
    geometry: ArcSystemGeometry,
    rules: LayoutRules,
    space: Double,
): Boolean = when (anchor.direction) {
    StemDirection.DOWN -> true
    StemDirection.UP -> false
    null -> anchor.centerY <= geometry.staffTop + rules.staff_height_spaces * space / 2.0
}

private fun arcEndpointY(anchor: ArcNoteAnchor, above: Boolean, offset: Double): Double =
    anchor.centerY + if (above) -offset else offset

private fun arcControlY(fromY: Double, toY: Double, above: Boolean, bulge: Double): Double =
    if (above) {
        min(fromY, toY) - 2.0 * bulge
    } else {
        max(fromY, toY) + 2.0 * bulge
    }

private fun ArcDraft.toSpec(): ArcGlyphSpec? {
    if (kind == GLISSANDO_ARC_KIND) {
        if (toX <= fromX) return null
        val top = minOf(fromY, toY)
        val height = maxOf(abs(toY - fromY), 1.0)
        val leftFraction = ((fromY - top) / height).coerceIn(0.0, 1.0)
        val rightFraction = ((toY - top) / height).coerceIn(0.0, 1.0)
        return ArcGlyphSpec(
            kind = kind,
            x = fromX,
            y = top,
            width = toX - fromX,
            height = height,
            text = "g:" + (leftFraction * 1000.0).roundToInt().coerceIn(0, 1000) +
                ":" + (rightFraction * 1000.0).roundToInt().coerceIn(0, 1000),
            eventLinearIndex = eventLinearIndex,
        )
    }
    return arcSpec(kind, fromX, fromY, toX, toY, above, bulge, eventLinearIndex)
}

/**
 * 把一个二次贝塞尔弧的几何压进 glyph 盒。`u` 时控制点 = 盒顶，`d` 时 = 盒底；
 * 端点 y 相对盒顶的千分比写进 `text`，供渲染层还原曲线。
 */
private fun arcSpec(
    kind: String,
    fromX: Double,
    fromY: Double,
    toX: Double,
    toY: Double,
    above: Boolean,
    bulge: Double,
    eventLinearIndex: Int?,
): ArcGlyphSpec? {
    if (toX <= fromX) return null
    // 控制点相对端点连线中点的偏移是拱高（sagitta）的两倍：二次曲线在 t=0.5
    // 处的 y 是两端点平均与控制点的平均，所以必须乘 2 才能得到视觉上的 bulge。
    val controlY = arcControlY(fromY, toY, above, bulge)
    val top = if (above) controlY else min(fromY, toY)
    val bottom = if (above) max(fromY, toY) else controlY
    val height = bottom - top
    if (height <= 0.0) return null
    val leftFraction = ((fromY - top) / height).coerceIn(0.0, 1.0)
    val rightFraction = ((toY - top) / height).coerceIn(0.0, 1.0)
    return ArcGlyphSpec(
        kind = kind,
        x = fromX,
        y = top,
        width = toX - fromX,
        height = height,
        text = arcToken(above, leftFraction, rightFraction),
        eventLinearIndex = eventLinearIndex,
    )
}

private fun arcToken(above: Boolean, leftFraction: Double, rightFraction: Double): String {
    val left = (leftFraction * 1000.0).roundToInt().coerceIn(0, 1000)
    val right = (rightFraction * 1000.0).roundToInt().coerceIn(0, 1000)
    return "${if (above) "u" else "d"}:$left:$right"
}
