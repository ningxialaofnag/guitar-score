package com.guitarscore.core.layout

import com.guitarscore.contract.StemDirection
import kotlin.math.max

/*
 * 六线谱侧自己的延音线/连音线（L-D15，T-0301）。
 *
 * 六线谱上方的左右手指法带把「谱表间」占满了。TAB 弧不塞进现有字里，而是单独
 * 在六线谱首线之上开一条弧带：
 *
 * ```
 *   ── 五线谱 ──
 *   （留白/指法由 VerticalSpacing 加高）
 *   弧带   tab_tie / tab_slur（向上拱）
 *   ── 六线谱首线 ──  ← 弧端点离首线 tab_marker_gap
 * ```
 *
 * 弧带高 = 2 × 本行最大拱高 + 端点偏移；延音线与连音线分别取自己的拱高，按本行
 * 实际出现的种类取最大值。H/P/sl. 字母画在弧内（弧顶下方），不额外占一行。
 *
 * 弧带只在 REALLY 有六线谱弧的行出现：先按 link 端点是否都有弦/品、且都落在
 * 六线谱区间来判断。没有弧的行几何与 L-D14 逐位一致。弧带的字（`tab_tie`/
 * `tab_slur`/`tab_technique`）由 [appendArcGlyphs] 在真实排版结束后追加，带高在
 * `VerticalSpacing` / `SystemVerticalExtents` / `GlyphFactory` 三处用同一份数据。
 */

internal const val TAB_TIE_ARC_KIND: String = "tab_tie"
internal const val TAB_SLUR_ARC_KIND: String = "tab_slur"
internal const val TAB_TECHNIQUE_KIND: String = "tab_technique"

/** 六线谱弧端点离首线的距离：与 TAB 标记的规则间距一致。 */
internal fun tabArcBaseOffsetPx(rules: LayoutRules): Double {
    val textHeight = rules.text_font_height_spaces * rules.space_px
    return rules.tab_marker_gap_font_heights * textHeight
}

/**
 * 每行六线谱弧带的高度（space）。0 表示本行没有可画的 TAB 弧。
 *
 * 只有端点都带有效弦号与品位（六线谱上真的有数字）的 link 才算；跨行连音线
 * 经过的每一行都要留带。这里同时给 `ArcLink` 的 H/P/sl. 标签留位（标签在弧内）。
 */
internal fun tabArcLaneSpacesBySystem(
    slices: List<SystemSlice>,
    columns: List<LayoutColumn>,
    links: List<ArcLink>,
    rules: LayoutRules,
): DoubleArray {
    val lanes = DoubleArray(slices.size)
    if (links.isEmpty()) return lanes

    val sliceByNote = HashMap<String, Int>()
    val eligible = HashSet<String>()
    for ((sliceIndex, slice) in slices.withIndex()) {
        for (globalColumn in slice.first_column until slice.end_column) {
            for (event in columns[globalColumn].events) {
                sliceByNote[event.note_id] = sliceIndex
                if (!event.is_rest && event.fret != null &&
                    event.string_id in 1..rules.tab_string_count
                ) {
                    eligible.add(event.note_id)
                }
            }
        }
    }

    val hasTie = BooleanArray(slices.size)
    val hasSlur = BooleanArray(slices.size)
    for (link in links) {
        if (link.fromNoteId !in eligible || link.toNoteId !in eligible) continue
        val from = sliceByNote[link.fromNoteId] ?: continue
        val to = sliceByNote[link.toNoteId] ?: continue
        if (from > to) continue
        val target = if (link.kind == TIE_ARC_KIND) hasTie else hasSlur
        for (index in from..to) target[index] = true
    }

    for (index in lanes.indices) {
        val bulge = max(
            if (hasTie[index]) rules.tie_arc_bulge_spaces else 0.0,
            if (hasSlur[index]) rules.slur_arc_bulge_spaces else 0.0,
        )
        if (bulge > 0.0) lanes[index] = 2.0 * bulge + rules.arc_endpoint_offset_spaces
    }
    return lanes
}

/**
 * 六线谱弧的锚点：x 用列中心与品位数字半宽，y 固定在本行弧带底线（首线之上
 * [tabArcBaseOffsetPx]），方向固定为向下符干（这样 [arcAbove] 取向上拱）。
 * 不按弦号取 y：TAB 的延音/连音画在六线谱上方的公共弧带里，弦位由数字本身表达，
 * 也避免弧线穿过中间带里不同弦上的数字。
 */
internal fun tabArcAnchor(
    systemIndex: Int,
    x: Double,
    tabTopY: Double,
    rules: LayoutRules,
    fretText: String,
    linearIndex: Int?,
): ArcNoteAnchor {
    val fretWidth = fretText.length * rules.text_char_width_spaces * rules.space_px
    return ArcNoteAnchor(
        systemIndex = systemIndex,
        x = x,
        centerY = tabTopY - tabArcBaseOffsetPx(rules),
        direction = StemDirection.DOWN,
        linearIndex = linearIndex,
        endpointHalfWidthPx = fretWidth / 2.0,
    )
}
