package com.guitarscore.app.annotation

import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.ScoreDocument
import com.guitarscore.app.ScoreDocumentBuilder
import com.guitarscore.app.readBundledAsset
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * R61：批注单笔橡皮的纯逻辑。命中按当前排版重锚后的逻辑折线算，不读屏幕缓存；
 * 点空白不删，重叠时取最上面（更晚画）的一笔，撤销/删除不碰别的页。
 */
class AnnotationEraserTest {
    private val layout: LayoutResult by lazy {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        ScoreDocumentBuilder.build(entry, bytes).layout
    }

    private fun firstNotehead(): Glyph =
        layout.pages.first().systems.first().glyphs.firstOrNull {
            it.kind == "notehead" && it.event_linear_index != null
        } ?: error("黄金集第一页第一行没有 notehead")

    private fun build(id: Long, points: List<LogicalPoint>, width: Double = 2.6): AnnotationStroke {
        val identity = Transform(scale_x = 1.0, scale_y = 1.0, translate_x = 0.0, translate_y = 0.0)
        val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = id, widthLogical = width)
        check(builder.begin(points.first().x, points.first().y, identity))
        for (point in points.drop(1)) check(builder.append(point.x, point.y, identity))
        return checkNotNull(builder.build())
    }

    @Test
    fun tap_on_a_stroke_erases_only_that_stroke_even_with_another_stroke_present() {
        val glyph = firstNotehead()
        val cx = glyph.x + glyph.width / 2.0
        val cy = glyph.y + glyph.height / 2.0
        val top = build(1, listOf(LogicalPoint(cx, cy), LogicalPoint(cx + 120.0, cy)))
        val bottom = build(2, listOf(LogicalPoint(cx, cy + 140.0), LogicalPoint(cx + 120.0, cy + 140.0)))
        val doc = AnnotationDocument("r61", listOf(top, bottom))

        val hitTop = AnnotationEditing.strokeNear(layout, doc.strokes, 0, LogicalPoint(cx + 60.0, cy + 5.0))
        assertEquals(1L, hitTop?.id)
        val hitBottom = AnnotationEditing.strokeNear(layout, doc.strokes, 0, LogicalPoint(cx + 80.0, cy + 136.0))
        assertEquals(2L, hitBottom?.id)

        val erasedTop = AnnotationEditing.removeStroke(doc, checkNotNull(hitTop).id)
        assertEquals(listOf(2L), erasedTop.strokes.map { it.id })
        assertEquals(listOf(1L, 2L), AnnotationEditing.removeStroke(doc, 404L).strokes.map { it.id })
    }

    @Test
    fun hit_uses_distance_to_segments_and_ignores_blank_points() {
        val glyph = firstNotehead()
        val cx = glyph.x + glyph.width / 2.0
        val cy = glyph.y + glyph.height / 2.0
        val stroke = build(7, listOf(LogicalPoint(cx, cy), LogicalPoint(cx + 100.0, cy)))

        val nearEdge = LogicalPoint(cx + 50.0, cy + AnnotationEditing.ERASER_HIT_TOLERANCE - 0.5)
        val justOutside = LogicalPoint(cx + 50.0, cy + AnnotationEditing.ERASER_HIT_TOLERANCE + 1.0)
        assertEquals(7L, AnnotationEditing.strokeNear(layout, listOf(stroke), 0, nearEdge)?.id)
        assertNull(AnnotationEditing.strokeNear(layout, listOf(stroke), 0, justOutside))
        assertNull(AnnotationEditing.strokeNear(layout, listOf(stroke), 0, LogicalPoint(cx + 150.0, cy)))

        // 点在折线延长线上、但已经超过线段末端，也必须按最近端点距离判断。
        assertNull(
            AnnotationEditing.strokeNear(
                layout,
                listOf(stroke),
                0,
                LogicalPoint(cx + 140.0, cy),
            ),
        )
        // 单点笔迹（点一下）也有命中范围。
        val dot = stroke.copy(id = 8, points = listOf(stroke.points.first()))
        assertEquals(8L, AnnotationEditing.strokeNear(layout, listOf(dot), 0, LogicalPoint(cx + 6.0, cy))?.id)
    }

    @Test
    fun overlapping_strokes_pick_the_later_topmost_and_unresolvable_or_other_page_are_skipped() {
        val glyph = firstNotehead()
        val cx = glyph.x + glyph.width / 2.0
        val cy = glyph.y + glyph.height / 2.0
        val under = build(1, listOf(LogicalPoint(cx, cy), LogicalPoint(cx + 100.0, cy)))
        val over = build(2, listOf(LogicalPoint(cx, cy), LogicalPoint(cx + 100.0, cy)))
        val lost = under.copy(
            id = 3,
            anchor = under.anchor.copy(glyphId = "missing-glyph", glyphEventIndex = null),
        )
        val otherPage = under.copy(id = 4, anchor = under.anchor.copy(pageIndex = 1))
        val all = listOf(lost, under, otherPage, over)

        val hit = AnnotationEditing.strokeNear(layout, all, 0, LogicalPoint(cx + 50.0, cy))
        assertEquals(2L, hit?.id)
        assertNull(AnnotationEditing.strokeNear(layout, listOf(lost, otherPage), 0, LogicalPoint(cx + 50.0, cy)))
    }

    @Test
    fun remove_stroke_keeps_other_pages_and_is_noop_for_unknown_or_missing_id() {
        fun stroke(id: Long, page: Int) = AnnotationStroke(
            id = id,
            anchor = AnnotationAnchor(page, page, "s${page}-g1", "notehead", id.toInt()),
            points = listOf(AnnotationOffset(0.0, 0.0)),
        )

        val doc = AnnotationDocument("r61", listOf(stroke(1, 0), stroke(2, 0), stroke(3, 1)))
        val removed = AnnotationEditing.removeStroke(doc, 2)
        assertEquals(listOf(1L, 3L), removed.strokes.map { it.id })
        assertSame(doc, AnnotationEditing.removeStroke(doc, 999))
    }
}
