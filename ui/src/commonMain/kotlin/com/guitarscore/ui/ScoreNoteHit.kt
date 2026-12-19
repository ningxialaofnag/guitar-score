package com.guitarscore.ui

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.PageLayout

/**
 * 看谱页指法编辑时的「点谱选音」命中结果。
 *
 * @property eventLinearIndex 排版里被点中字形的线性事件序号；调用方再用它查
 *   对应、可编辑的 `note_id`。这里不猜音名或小节，命中只基于排版结果。
 * @property kind 被点中的字形种类（`notehead`、`rest` 或六线谱数字）。
 */
data class ScoreNoteHit(
    val eventLinearIndex: Int,
    val kind: String,
)

/**
 * 指法编辑时点谱选音可命中的字形。五线谱上优先点音符头；六线谱写品位数字、
 * 左右手指字也算点中同一个音。休止符也返回（宿主会说明它没有指法可改），
 * 不把「点了没反应」当作静默失败。符干、符梁、连线、谱线等不参与命中。
 */
private val SCORE_NOTE_HIT_KINDS = setOf(
    "notehead",
    "rest",
    "fret_number",
    "left_finger",
    "right_finger",
)

/**
 * 在 `PageLayout` 的逻辑坐标里找点击位置最近的可选字形。
 *
 * 只认命中半径 [radius]（逻辑像素，与 `PageLayout` 同一坐标）内、字形中心最近的
 * 一个。调用方负责把屏幕像素坐标按当前页宽换算成逻辑坐标，并按当前缩放换算出
 * 同一个屏幕触摸半径对应的逻辑半径。没有 `event_linear_index` 的装饰字形不会
 * 抢占音符命中。
 */
fun scoreNoteHitOnPage(
    page: PageLayout,
    x: Double,
    y: Double,
    radius: Double,
): ScoreNoteHit? {
    if (!(radius > 0.0)) return null
    val radiusSq = radius * radius
    var best: Glyph? = null
    var bestDistanceSq = radiusSq
    for (system in page.systems) {
        for (glyph in system.glyphs) {
            val linearIndex = glyph.event_linear_index ?: continue
            if (glyph.kind !in SCORE_NOTE_HIT_KINDS) continue
            if (glyph.width <= 0.0 || glyph.height <= 0.0) continue
            val dx = x - (glyph.x + glyph.width / 2.0)
            val dy = y - (glyph.y + glyph.height / 2.0)
            val distanceSq = dx * dx + dy * dy
            if (distanceSq > radiusSq) continue
            // 同距保留先出现的字形；五线谱系统在前，结果稳定。
            if (best == null || distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq
                best = glyph
            }
        }
    }
    val hit = best ?: return null
    return ScoreNoteHit(
        eventLinearIndex = hit.event_linear_index ?: return null,
        kind = hit.kind,
    )
}
