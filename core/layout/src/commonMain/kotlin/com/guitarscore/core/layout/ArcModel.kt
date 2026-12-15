package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.SystemLayout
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
 * - 弧不进纵向避让、也不参与分页高度重算：高音弧可能超出 system 上留白，低音弧
 *   可能探入 TAB 上方的留白（与 L-D9 把位号的极限同类）；
 * - 多个连音线/延音线重叠时不做错层偏移；
 * - 半弧用本端音符高度，跨行后的绝对屏幕高度不连续（本来分属不同 system）；
 * - 连音线按 `Score.slurs` 画；事件上的 `slur_ids` 只作为契约引用，不重复生成弧；
 * - 不画 S 形/波浪形连线，不按连音种类（击弦/勾弦/滑音）改变形状。
 */

internal const val TIE_ARC_KIND: String = "tie"
internal const val SLUR_ARC_KIND: String = "slur"

/** 一个可作弧端点的音符在页面上的位置。 */
internal data class ArcNoteAnchor(
    val systemIndex: Int,
    val x: Double,
    /** 符头中心 y（页面逻辑坐标，向下为正）。 */
    val centerY: Double,
    /** 本列符干方向；没有音符的列为 null。 */
    val direction: StemDirection?,
    val linearIndex: Int?,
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
    for (slur in score.slurs) {
        if (slur.from_note_id != slur.to_note_id) {
            links.add(ArcLink(SLUR_ARC_KIND, slur.from_note_id, slur.to_note_id))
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
): List<SystemLayout> {
    val links = arcLinks(columns, score)
    if (links.isEmpty() || anchors.isEmpty()) return systems

    val space = rules.space_px
    val noteheadHalf = rules.notehead_width_spaces * space / 2.0
    val endpointOffset = rules.arc_endpoint_offset_spaces * space
    val specsBySystem = HashMap<Int, MutableList<ArcGlyphSpec>>()

    fun add(systemIndex: Int, spec: ArcGlyphSpec?) {
        if (spec == null) return
        specsBySystem.getOrPut(systemIndex) { ArrayList() }.add(spec)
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
        val fromX = from.x + noteheadHalf
        val toX = to.x - noteheadHalf
        val fromY = arcEndpointY(from, above, endpointOffset)
        val toY = arcEndpointY(to, above, endpointOffset)

        if (from.systemIndex == to.systemIndex) {
            add(
                from.systemIndex,
                arcSpec(link.kind, fromX, fromY, toX, toY, above, bulge, from.linearIndex),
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
            arcSpec(
                link.kind,
                fromX,
                fromY,
                startArcEndX,
                fromY,
                above,
                bulge,
                from.linearIndex,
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
                arcSpec(
                    link.kind,
                    geometry.leftBoundaryX,
                    y,
                    geometry.rightBoundaryX,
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
            arcSpec(
                link.kind,
                toGeometry.leftBoundaryX,
                toY,
                toX,
                toY,
                above,
                bulge,
                to.linearIndex,
            ),
        )
    }

    if (specsBySystem.isEmpty()) return systems
    return systems.map { system ->
        val extra = specsBySystem[system.system_index] ?: return@map system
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
    val controlY = if (above) {
        min(fromY, toY) - 2.0 * bulge
    } else {
        max(fromY, toY) + 2.0 * bulge
    }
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
